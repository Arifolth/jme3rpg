/**
 *     ANJRpg - an open source Role Playing Game written in Java.
 *     Copyright (C) 2014 - 2026 Alexander Nilov
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package ru.arifolth.anjrpg.models;

import com.jme3.anim.Armature;
import com.jme3.bullet.PhysicsSpace;
import com.jme3.bullet.PhysicsTickListener;
import com.jme3.bullet.animation.DacConfiguration;
import com.jme3.bullet.animation.DynamicAnimControl;
import com.jme3.bullet.animation.PhysicsLink;
import com.jme3.bullet.animation.RangeOfMotion;
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.bullet.collision.PhysicsRayTestResult;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.control.RigidBodyControl;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.bullet.util.CollisionShapeFactory;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import ru.arifolth.anjrpg.interfaces.Constants;
import ru.arifolth.anjrpg.interfaces.GameLogicCoreInterface;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Turns a dying character's model into a physics ragdoll and keeps the
 * corpse on the battlefield: the model stays in the scene graph and is
 * driven by bullet rigid bodies instead of the animation, long after the
 * character itself has retired from the game loops. Sword and shield leave
 * the dying hands at the same moment and drop as separate weighted
 * bodies that also stay where they land.
 *
 * <p>The engine's {@link DynamicAnimControl} does the heavy lifting - this
 * class adds the plumbing the stock control leaves to the caller:</p>
 * <ul>
 * <li>the Mixamo joint layout (link masses + ranges of motion), shared by
 * every Mixamo-rigged body the game uses;</li>
 * <li>a HEAVY, steady corpse: limb masses ~3x the stock preset plus a real
 * torso mass (the engine default of 1.0 left the biggest body the
 * lightest one), every corpse body tuned with ground friction and zero
 * restitution (see Constants.RAGDOLL_*), and - the definitive anti-jitter
 * move - a freeze: this engine build keeps ragdoll bodies awake forever
 * ({@code PhysicsLink#postTick} re-activates every link body on every
 * physics tick) and a weapon resting on kinematic hulls cannot fall
 * asleep either, so a settled battlefield would micro-jitter from solver
 * noise for all eternity; after {@code RAGDOLL_FREEZE_DELAY} dynamic
 * seconds the corpse is blended to a FROZEN (kinematic) pose and each
 * at-rest dropped weapon turns kinematic in place - frozen bodies cannot
 * jitter;</li>
 * <li>a bug of this engine build worked around: {@code
 * DynamicAnimControl#setDamping} only reaches rigid bodies that already
 * exist, so calling it before the control was added to the model (the
 * obvious order) silently left the corpse with ZERO damping - here the
 * damping is applied AFTER {@code addControl} created the kinematic
 * bodies;</li>
 * <li>the weapon drop: the sword/shield attachment subtrees are taken off
 * the armature joints the moment the ragdoll workflow starts, re-parented
 * to the enemies node with their world transform preserved, and handed
 * their own rigid bodies (hull shapes in world units, weighted, tossed
 * along the killing blow with a tumble) - the killed character visibly
 * drops his weapons, and they stay on the ground. Because the weapons
 * spawn inside the dying body's hulls, they start as ghosts (no contact
 * response) and fall through it; the contact comes back once they hang
 * above something that is not the corpse (see aboveForeignGround), so
 * they can never pop out of a hull they interpenetrate;</li>
 * <li>no scale plumbing needed: the engine sizes the hull shapes from
 * the model's world transform itself, so the world-scaled knight (~6.7x
 * to fit its 12-unit capsule) works out of the box;</li>
 * <li>a delayed handover: {@code setRagdollMode()} is illegal until the
 * physics space has stepped the freshly created (still kinematic) bodies,
 * so a self-unregistering tick listener flips the bodies to ragdoll mode on
 * the first stepped tick and applies the killing-blow impulse (a velocity
 * times the ragdoll's TOTAL mass, so heavier NPC kinds are knocked just
 * as far as light ones). No per-frame update is needed afterwards and the
 * dying NPC may leave the update loop right away;</li>
 * <li>threading: the game runs its BulletAppState with PARALLEL threading.
 * The engine's {@link PhysicsSpace#enqueue} is broken in jme3-jbullet
 * 3.10.0-stable (the pre-tick callback silently discards the first queued
 * task per tick, see PhysicsSpace#setTickCallback), so - like the rest of
 * this game (BaseCharacter#addPhysixControl / removePhysixControl) -
 * physics objects are added and removed directly from the calling
 * thread.</li>
 * </ul>
 */
public class RagdollController {
    final private static Logger LOGGER = Logger.getLogger(RagdollController.class.getName());

    // Mixamo joint layout of the ragdoll: one rigid body per linked joint
    // (the ranges of motion follow the engine's HumanoidRagdollPreset), the
    // UNLINKED root-side joints (hips, spine chain, neck, hands, feet...)
    // form the single torso body. Masses ~3x the stock preset: the world is
    // built around 12-unit knights, and a heavy corpse reads as one - the
    // killing-blow impulse scales with the total mass (see activate), so
    // heavier bodies still get knocked away.
    private static final float TORSO_MASS = 12.0f;
    private static final float HEAD_MASS = 3.0f;
    private static final float UPPER_ARM_MASS = 2.1f;
    private static final float FORE_ARM_MASS = 1.5f;
    private static final float UPPER_LEG_MASS = 3.6f;
    private static final float LOWER_LEG_MASS = 2.4f;

    private static final RangeOfMotion HEAD_ROM = new RangeOfMotion(
            FastMath.QUARTER_PI, -FastMath.QUARTER_PI,
            FastMath.QUARTER_PI, -FastMath.QUARTER_PI,
            FastMath.QUARTER_PI, -FastMath.QUARTER_PI);
    private static final RangeOfMotion UPPER_ARM_ROM = new RangeOfMotion(
            FastMath.HALF_PI, -FastMath.QUARTER_PI,
            0f, 0f,
            FastMath.HALF_PI, -FastMath.QUARTER_PI);
    private static final RangeOfMotion FORE_ARM_ROM = new RangeOfMotion(
            FastMath.HALF_PI, 0f, 0f, 0f, 0f, 0f);
    private static final RangeOfMotion UPPER_LEG_ROM = new RangeOfMotion(
            FastMath.PI, -FastMath.QUARTER_PI,
            FastMath.QUARTER_PI, -FastMath.QUARTER_PI,
            FastMath.QUARTER_PI, -FastMath.QUARTER_PI);
    private static final RangeOfMotion LOWER_LEG_ROM = new RangeOfMotion(
            0f, -FastMath.PI, 0f, 0f, 0f, 0f);

    private final GameLogicCoreInterface gameLogicCore;

    // null until activate() succeeded
    private DynamicAnimControl ragdollControl;
    private Spatial skinningSpatial;

    // true between activate() and the first stepped physics tick
    private boolean pendingRagdollMode;
    // normalized horizontal direction of the killing blow (player -> NPC),
    // or null for a plain collapse; the impulse itself is built at handover
    // time, scaled with the ragdoll's total mass
    private Vector3f knockbackDirection;

    // the weapon bodies that left the dying hands (see dropWeapons);
    // disposed together with the ragdoll
    private final List<RigidBodyControl> droppedWeapons = new ArrayList<>(2);

    // the hulls of THIS corpse (torso + limbs), so the ghost ray of a
    // dropped weapon can tell "the body I fell out of" apart from the
    // ground below (see aboveForeignGround)
    private final Set<PhysicsCollisionObject> corpseBodies = new HashSet<>();

    // armed by the handover listener once the corpse went dynamic; the
    // countdowns and flags below orchestrate the settle, see settleListener
    private boolean settleArmed;
    private float freezeCountdown = -1f;
    private boolean corpseFrozen;

    // the battlefield's exit from physics noise, in phases (all after the
    // handover put the corpse into ragdoll mode):
    //  1. the ghosted weapons spawn INSIDE the dying body's hulls and fall
    //     through it - contact solving there would eject them violently and
    //     shove the corpse around; each gets its contact response back once
    //     it hangs above something that is NOT this corpse (see
    //     aboveForeignGround);
    //  2. this engine build keeps ragdoll bodies awake forever
    //     (PhysicsLink#postTick calls rigidBody.activate() on every link
    //     body on every tick), so a settled ragdoll never falls asleep and
    //     would micro-jitter from solver noise for all eternity - after
    //     RAGDOLL_FREEZE_DELAY dynamic seconds (and once the torso has
    //     come to rest) the corpse is blended to a frozen kinematic pose;
    //  3. a weapon resting on the then-kinematic corpse hulls cannot fall
    //     asleep either (bullet keeps islands with kinematic bodies awake)
    //     - each at-rest dropped weapon therefore turns kinematic in
    //     place. Frozen bodies are perfectly still by definition; ones
    //     that are still flying/tumbling stay dynamic until they settle.
    private final PhysicsTickListener settleListener = new PhysicsTickListener() {
        @Override
        public void prePhysicsTick(PhysicsSpace space, float timeStep) {
            // nothing to do before the step
        }

        @Override
        public void physicsTick(PhysicsSpace space, float timeStep) {
            if (!settleArmed) {
                // not armed: dispose() ran before the ragdoll went dynamic
                space.removeTickListener(this);
                return;
            }
            // local snapshot: dispose() (render thread) may null the field
            // while this callback runs on the physics thread
            DynamicAnimControl control = ragdollControl;
            if (control == null || !control.isReady()) {
                settleArmed = false;
                space.removeTickListener(this);
                return;
            }

            // phase 1: release the ghosted weapons once they hang above
            // something that is not this corpse
            for (RigidBodyControl weaponBody : droppedWeapons) {
                if (weaponBody.isContactResponse()) {
                    continue;
                }
                if (aboveForeignGround(space, weaponBody.getPhysicsLocation(new Vector3f()))) {
                    weaponBody.setContactResponse(true);
                }
            }

            // phase 2: never freeze a corpse that is still flying or
            // sliding - wait for the torso to (roughly) come to rest, then
            // freeze wherever it is
            if (!corpseFrozen) {
                freezeCountdown -= timeStep;
                if (freezeCountdown > 0f) {
                    return;
                }
                // NB: the store-parameter variant of getLinearVelocity
                // returns void in this engine build (it fills the vector)
                Vector3f torsoVelocity = new Vector3f();
                control.getTorsoLink().getRigidBody().getLinearVelocity(torsoVelocity);
                if (torsoVelocity.lengthSquared() > 1f) {
                    return;
                }

                corpseFrozen = true;
                control.blendToKinematicMode(Constants.RAGDOLL_FREEZE_BLEND, null);
            }

            // phase 3: freeze the dropped weapons that have come to rest;
            // ones that are still flying/tumbling stay dynamic until they
            // do - this listener keeps ticking until everything is frozen
            boolean allDone = true;
            for (RigidBodyControl weaponBody : droppedWeapons) {
                if (weaponBody.isKinematic()) {
                    continue;
                }
                Vector3f velocity = new Vector3f();
                weaponBody.getLinearVelocity(velocity);
                if (velocity.lengthSquared() < 1f) {
                    weaponBody.setKinematic(true);
                } else {
                    allDone = false;
                }
            }

            if (allDone) {
                space.removeTickListener(this);
                LOGGER.log(Level.INFO,
                        "Corpse and dropped weapons froze in their settled poses (no more jitter)");
            }
        }
    };

    /**
     * True when something that is NOT this corpse's own hulls (the terrain,
     * an older corpse, the player...) lies within DEATH_DROP_GHOST_RAY
     * units straight below the given spot: that is the moment a ghosted
     * weapon gets its contact response back. At that altitude it still
     * hangs above every settled corpse hull (a lying body is only a couple
     * of units tall), so its contact can never switch on inside a hull it
     * would be ejected from.
     */
    private boolean aboveForeignGround(PhysicsSpace space, Vector3f location) {
        Vector3f rayEnd = location.subtract(
                new Vector3f(0f, Constants.DEATH_DROP_GHOST_RAY, 0f));
        for (PhysicsRayTestResult hit : space.rayTest(location, rayEnd)) {
            if (!corpseBodies.contains(hit.getCollisionObject())) {
                return true;
            }
        }
        return false;
    }

    // flips the freshly added bodies to ragdoll mode once they have been
    // stepped (see the class comment), then unregisters itself
    private final PhysicsTickListener handoverListener = new PhysicsTickListener() {
        @Override
        public void prePhysicsTick(PhysicsSpace space, float timeStep) {
            // nothing to do before the step - the bodies follow the
            // (frozen) death pose in kinematic mode
        }

        @Override
        public void physicsTick(PhysicsSpace space, float timeStep) {
            if (!pendingRagdollMode) {
                space.removeTickListener(this);
                return;
            }
            // local snapshot: dispose() (render thread) may null the field
            // while this callback runs on the physics thread
            DynamicAnimControl control = ragdollControl;
            if (control == null || !control.isReady()) {
                // the physics space has not stepped the ragdoll yet
                return;
            }

            pendingRagdollMode = false;
            space.removeTickListener(this);

            control.setRagdollMode();

            // arm the settle: ghost release, then this many dynamic seconds
            // for the fall, the knock slide and the rest (see settleListener)
            settleArmed = true;
            freezeCountdown = Constants.RAGDOLL_FREEZE_DELAY;

            // the killing blow carries over: an impulse on the torso sends
            // the corpse in the swing direction instead of just collapsing -
            // the impulse is the knockback VELOCITY times the ragdoll's
            // total mass, so heavier NPC kinds are knocked away the same
            if (knockbackDirection != null) {
                float impulse = control.totalMass()
                        * Constants.DEATH_RAGDOLL_KNOCKBACK_VELOCITY;
                Vector3f knock = knockbackDirection.mult(impulse);
                knock.y = impulse * Constants.DEATH_RAGDOLL_KNOCKBACK_LIFT;
                control.getTorsoLink().getRigidBody()
                        .applyImpulse(knock, new Vector3f());
                knockbackDirection = null;
            }
        }
    };

    public RagdollController(GameLogicCoreInterface gameLogicCore) {
        this.gameLogicCore = gameLogicCore;
    }

    /**
     * True while the corpse is (or is about to be) driven by physics.
     */
    public boolean isActive() {
        return ragdollControl != null;
    }

    /**
     * Builds the ragdoll around the character's CURRENT pose (the death
     * clip's collapse, see NonPlayerCharacter#die): the rigid bodies are
     * created in kinematic mode, so the corpse takes over exactly where
     * the animation left it. The sword and shield leave the hands at this
     * very moment and drop as separate weighted bodies (see dropWeapons).
     *
     * @param character the dying character (model initialized)
     * @param blowDirection normalized horizontal direction of the killing
     *                      blow (player -&gt; NPC) or null for a plain
     *                      collapse
     * @return true if the ragdoll was created; false if the model has no
     *         skinned armature (the corpse then simply keeps its final
     *         death pose instead)
     */
    public boolean activate(AnimatedCharacter character, Vector3f blowDirection) {
        if (ragdollControl != null) {
            return true;
        }

        skinningSpatial = character.getSkinningSpatial();
        if (skinningSpatial == null || character.getSkinningControl() == null) {
            LOGGER.log(Level.WARNING,
                    "No skinned armature in {0}, the corpse keeps its death pose instead of becoming a ragdoll",
                    character.getModel());
            return false;
        }

        // the weapons leave the dying hands first, while their world
        // transforms still say "in hand" - the ragdoll takes over the
        // (bare-handed) corpse right after
        dropWeapons(character, blowDirection);

        ragdollControl = new DynamicAnimControl();
        ragdollControl.setGravity(ragdollGravity(skinningSpatial));
        // the torso body mass must be configured BEFORE the links are
        // created (addControl below) - the engine's own torso-mass default
        // is a mere 1.0, which left the biggest body of the corpse the
        // lightest one
        ragdollControl.setMass(DacConfiguration.torsoName, TORSO_MASS);
        linkJoints(ragdollControl, character.getSkinningControl().getArmature());

        // Creates the links (bodies in kinematic mode, hull shapes sized
        // from the model's world transform) but does NOT touch the physics
        // space yet - the bodies are added further down, see the class
        // comment.
        skinningSpatial.addControl(ragdollControl);

        // AFTER the bodies exist: this engine build applies
        // DynamicAnimControl#setDamping only to rigid bodies that already
        // exist, so the damping must be set here or the corpse jitters
        // forever with the default of zero damping
        ragdollControl.setDamping(Constants.RAGDOLL_DAMPING);
        tuneCorpseBodies(ragdollControl);

        // remember the corpse's own hulls for the ghost ray of the dropped
        // weapons (see aboveForeignGround)
        corpseBodies.clear();
        for (PhysicsLink link : ragdollControl.listLinks(PhysicsLink.class)) {
            corpseBodies.add(link.getRigidBody());
        }

        knockbackDirection = blowDirection;
        pendingRagdollMode = true;

        gameLogicCore.getBulletAppState().getPhysicsSpace().add(ragdollControl);
        gameLogicCore.getBulletAppState().getPhysicsSpace().addTickListener(handoverListener);
        // registered after the handover listener: it only ever acts once
        // the handover armed it (settleArmed), and listener callbacks run
        // in registration order
        gameLogicCore.getBulletAppState().getPhysicsSpace().addTickListener(settleListener);

        LOGGER.log(Level.INFO, "Corpse handed over to the physics ragdoll");
        return true;
    }

    /**
     * Tears the ragdoll down again (world teardown): removes the rigid
     * bodies and joints from the physics space and the control from the
     * model, plus the physics of any weapons that were dropped. Safe to
     * call in any state, also before the handover.
     */
    public void dispose() {
        pendingRagdollMode = false;
        knockbackDirection = null;
        settleArmed = false;
        freezeCountdown = -1f;
        corpseFrozen = false;
        corpseBodies.clear();

        for (RigidBodyControl weaponBody : droppedWeapons) {
            gameLogicCore.getBulletAppState().getPhysicsSpace().remove(weaponBody);
            if (weaponBody.getSpatial() != null) {
                weaponBody.getSpatial().removeControl(weaponBody);
            }
        }
        droppedWeapons.clear();

        if (ragdollControl == null) {
            return;
        }

        DynamicAnimControl control = ragdollControl;
        ragdollControl = null;

        // removes every rigid body + joint and the tick/collision listeners
        gameLogicCore.getBulletAppState().getPhysicsSpace().remove(control);
        gameLogicCore.getBulletAppState().getPhysicsSpace().removeTickListener(handoverListener);
        gameLogicCore.getBulletAppState().getPhysicsSpace().removeTickListener(settleListener);

        // scene-graph side; skips the physics teardown, which the
        // space.remove above has already done
        if (skinningSpatial != null) {
            skinningSpatial.removeControl(control);
        }
        skinningSpatial = null;
    }

    /**
     * Detaches the sword and the shield from the armature joints and turns
     * each into a separate weighted rigid body that drops, tumbles and
     * stays on the ground where it lands - like a weapon falling from a
     * dying hand. Character kinds without a weapon in a hand simply have
     * no attachment there (see NpcTemplate), and so does a corpse whose
     * weapons were already dropped.
     */
    private void dropWeapons(AnimatedCharacter character, Vector3f blowDirection) {
        dropWeapon(character.getSwordAttachment(), Constants.DEATH_DROP_SWORD_MASS, blowDirection);
        dropWeapon(character.getShieldAttachment(), Constants.DEATH_DROP_SHIELD_MASS, blowDirection);
    }

    /**
     * One weapon leaving one hand: the attachment subtree (offset node +
     * weapon model, see AnimatedCharacter#attachSword/attachShield) is
     * taken off the bone, re-parented into the enemies node with its
     * world transform preserved (the enemies node keeps the corpse and its
     * gear together on the battlefield), and driven by its own rigid body
     * - a dynamic hull shape built in WORLD units while the weapon still
     * hangs inside the world-scaled model, so the drop works at any model
     * scale.
     */
    private void dropWeapon(Spatial weapon, float mass, Vector3f blowDirection) {
        if (weapon == null || weapon.getParent() == null) {
            // this hand carries no weapon, or it was already dropped
            return;
        }

        Node enemies = gameLogicCore.getEnemies();

        // hull in world units - must be captured while the weapon still
        // rides the (scaled) model
        CollisionShape shape = CollisionShapeFactory.createDynamicMeshShape(weapon);
        Transform world = weapon.getWorldTransform().clone();

        weapon.removeFromParent();
        enemies.attachChild(weapon);
        keepWorldTransform(weapon, world, enemies);

        // picks the preserved world transform up as the body's initial
        // pose (RigidBodyControl#setSpatial), then physics drives the
        // spatial from the world-space body
        RigidBodyControl weaponBody = new RigidBodyControl(shape, mass);
        weapon.addControl(weaponBody);
        weaponBody.setFriction(Constants.WEAPON_FRICTION);
        // the weapon is an ordinary rigid body: once it has settled it
        // falls asleep on the default thresholds, all on its own

        // the weapon spawns inside the dying body's hulls - with contact
        // response on, the solver would eject it violently (and shove the
        // corpse around): let it fall THROUGH the collapsing body for a
        // moment (ghost); the settle listener gives the contact back once
        // the weapon hangs above anything that is not the corpse itself
        weaponBody.setContactResponse(false);

        gameLogicCore.getBulletAppState().getPhysicsSpace().add(weaponBody);
        droppedWeapons.add(weaponBody);

        // the weapon leaves the dying hand with a bit of the blow's
        // momentum plus a tumble, and then has to find its own resting
        // place on the ground
        Vector3f toss;
        if (blowDirection != null) {
            toss = blowDirection.mult(Constants.DEATH_DROP_VELOCITY);
        } else {
            toss = new Vector3f(FastMath.nextRandomFloat() - 0.5f, 0f,
                    FastMath.nextRandomFloat() - 0.5f).multLocal(Constants.DEATH_DROP_VELOCITY);
        }
        toss.y = Constants.DEATH_DROP_LIFT;
        weaponBody.setLinearVelocity(toss);
        weaponBody.setAngularVelocity(new Vector3f(
                (FastMath.nextRandomFloat() - 0.5f) * 2f * Constants.DEATH_DROP_TUMBLE,
                (FastMath.nextRandomFloat() - 0.5f) * 2f * Constants.DEATH_DROP_TUMBLE,
                (FastMath.nextRandomFloat() - 0.5f) * 2f * Constants.DEATH_DROP_TUMBLE));

        LOGGER.log(Level.INFO, "Dropped weapon {0} ({1} mass units) from the dying hand",
                new Object[]{weapon.getName(), mass});
    }

    /**
     * Re-establishes the given world transform after a re-parent: computes
     * the local translation/rotation/scale relative to the new parent so
     * the spatial does not jump in the one frame before the physics
     * takes it over (and the hull above was built from the very same
     * world transform).
     */
    private static void keepWorldTransform(Spatial weapon, Transform world, Node parent) {
        Transform parentWorld = parent.getWorldTransform();

        Quaternion inverseParentRotation = parentWorld.getRotation().inverse();
        Vector3f translation = world.getTranslation().subtract(parentWorld.getTranslation());
        inverseParentRotation.multLocal(translation);
        translation.divideLocal(parentWorld.getScale());

        Quaternion rotation = inverseParentRotation.mult(world.getRotation());
        Vector3f scale = world.getScale().divide(parentWorld.getScale());

        weapon.setLocalTranslation(translation);
        weapon.setLocalRotation(rotation);
        weapon.setLocalScale(scale);
    }

    /**
     * Ground behaviour of the corpse while it is dynamic: high friction
     * (limbs must not slide or twitch around on the terrain) and no
     * bouncing. The lasting stillness afterwards comes from the freeze,
     * not from any of this (see freezeListener).
     */
    private static void tuneCorpseBodies(DynamicAnimControl ragdoll) {
        for (PhysicsLink link : ragdoll.listLinks(PhysicsLink.class)) {
            PhysicsRigidBody body = link.getRigidBody();
            body.setFriction(Constants.RAGDOLL_FRICTION);
            body.setRestitution(0f);
        }
    }

    /**
     * Links the Mixamo joints that get their own rigid body; everything
     * left unlinked (hips, spine chain, neck...) forms the torso body.
     * Joints missing from the particular rig are skipped, so a slightly
     * different Mixamo export still produces a working ragdoll.
     */
    private static void linkJoints(DynamicAnimControl ragdoll, Armature armature) {
        link(ragdoll, armature, "mixamorig:Head", HEAD_MASS, HEAD_ROM);
        link(ragdoll, armature, "mixamorig:LeftArm", UPPER_ARM_MASS, UPPER_ARM_ROM);
        link(ragdoll, armature, "mixamorig:RightArm", UPPER_ARM_MASS, UPPER_ARM_ROM);
        link(ragdoll, armature, "mixamorig:LeftForeArm", FORE_ARM_MASS, FORE_ARM_ROM);
        link(ragdoll, armature, "mixamorig:RightForeArm", FORE_ARM_MASS, FORE_ARM_ROM);
        link(ragdoll, armature, "mixamorig:LeftUpLeg", UPPER_LEG_MASS, UPPER_LEG_ROM);
        link(ragdoll, armature, "mixamorig:RightUpLeg", UPPER_LEG_MASS, UPPER_LEG_ROM);
        link(ragdoll, armature, "mixamorig:LeftLeg", LOWER_LEG_MASS, LOWER_LEG_ROM);
        link(ragdoll, armature, "mixamorig:RightLeg", LOWER_LEG_MASS, LOWER_LEG_ROM);
    }

    private static void link(DynamicAnimControl ragdoll, Armature armature,
                             String jointName, float mass, RangeOfMotion rom) {
        if (armature.getJoint(jointName) != null) {
            ragdoll.link(jointName, mass, rom);
        } else {
            LOGGER.log(Level.WARNING,
                    "No {0} joint in the armature, that limb stays part of the torso",
                    jointName);
        }
    }

    /**
     * Ragdoll gravity in WORLD units: the world is built around 12-unit
     * knights (~6.7x human size), so gravity scales with the model for a
     * natural-looking fall speed - the stock 9.81 would let the oversized
     * corpse float down lazily.
     */
    private static Vector3f ragdollGravity(Spatial skinningSpatial) {
        return new Vector3f(0f, -9.81f * skinningSpatial.getWorldScale().y, 0f);
    }
}
