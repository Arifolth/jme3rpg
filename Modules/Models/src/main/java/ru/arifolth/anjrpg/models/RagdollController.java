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
import com.jme3.bullet.animation.DynamicAnimControl;
import com.jme3.bullet.animation.PhysicsLink;
import com.jme3.bullet.animation.RangeOfMotion;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import ru.arifolth.anjrpg.interfaces.Constants;
import ru.arifolth.anjrpg.interfaces.GameLogicCoreInterface;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Turns a dying character's model into a physics ragdoll and keeps the
 * corpse on the battlefield: the model (weapons included) stays in the
 * scene graph and is driven by bullet rigid bodies instead of the
 * animation, long after the character itself has retired from the game
 * loops.
 *
 * <p>The engine's {@link DynamicAnimControl} does the heavy lifting - this
 * class adds the plumbing the stock control leaves to the caller:</p>
 * <ul>
 * <li>the Mixamo joint layout (link masses + ranges of motion), shared by
 * every Mixamo-rigged body the game uses;</li>
 * <li>no scale plumbing needed: the engine sizes the hull shapes from
 * the model's world transform itself (PhysicsLink#preTick carries the
 * mesh scale of the pose into the collision shapes), so the
 * world-scaled knight (~6.7x to fit its 12-unit capsule) works out of
 * the box;</li>
 * <li>a delayed handover: {@code setRagdollMode()} is illegal until the
 * physics space has stepped the freshly created (still kinematic) bodies,
 * so a self-unregistering tick listener flips the bodies to ragdoll mode on
 * the first stepped tick and applies the killing-blow impulse. No
 * per-frame update is needed afterwards and the dying NPC may leave the
 * update loop right away;</li>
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
    // form the single torso body.
    private static final float HEAD_MASS = 1.0f;
    private static final float UPPER_ARM_MASS = 0.7f;
    private static final float FORE_ARM_MASS = 0.5f;
    private static final float UPPER_LEG_MASS = 1.2f;
    private static final float LOWER_LEG_MASS = 0.8f;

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
    private Vector3f knockbackImpulse;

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

            // the killing blow carries over: an impulse on the torso sends
            // the corpse in the swing direction instead of just collapsing
            if (knockbackImpulse != null) {
                control.getTorsoLink().getRigidBody()
                        .applyImpulse(knockbackImpulse, new Vector3f());
                knockbackImpulse = null;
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
     * the animation left it.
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

        ragdollControl = new DynamicAnimControl();
        ragdollControl.setDamping(Constants.RAGDOLL_DAMPING);
        ragdollControl.setGravity(ragdollGravity(skinningSpatial));
        linkJoints(ragdollControl, character.getSkinningControl().getArmature());

        // Creates the links (bodies in kinematic mode, hull shapes sized
        // from the model's world transform) but does NOT touch the physics
        // space yet - the bodies are added further down, see the class
        // comment.
        skinningSpatial.addControl(ragdollControl);

        knockbackImpulse = knockback(blowDirection);
        pendingRagdollMode = true;

        gameLogicCore.getBulletAppState().getPhysicsSpace().add(ragdollControl);
        gameLogicCore.getBulletAppState().getPhysicsSpace().addTickListener(handoverListener);

        LOGGER.log(Level.INFO, "Corpse handed over to the physics ragdoll");
        return true;
    }

    /**
     * Tears the ragdoll down again (world teardown): removes the rigid
     * bodies and joints from the physics space and the control from the
     * model. Safe to call in any state, also before the handover.
     */
    public void dispose() {
        if (ragdollControl == null) {
            return;
        }

        pendingRagdollMode = false;
        knockbackImpulse = null;

        DynamicAnimControl control = ragdollControl;
        ragdollControl = null;

        // removes every rigid body + joint and the tick/collision listeners
        gameLogicCore.getBulletAppState().getPhysicsSpace().remove(control);
        gameLogicCore.getBulletAppState().getPhysicsSpace().removeTickListener(handoverListener);

        // scene-graph side; skips the physics teardown, which the
        // space.remove above has already done
        if (skinningSpatial != null) {
            skinningSpatial.removeControl(control);
        }
        skinningSpatial = null;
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

    /**
     * The killing-blow impulse for the ragdoll torso: horizontal in the
     * blow direction with a slight upward lift (see Constants).
     */
    private static Vector3f knockback(Vector3f blowDirection) {
        if (blowDirection == null) {
            return null;
        }

        Vector3f impulse = blowDirection.mult(Constants.DEATH_RAGDOLL_KNOCKBACK_IMPULSE);
        impulse.y = Constants.DEATH_RAGDOLL_KNOCKBACK_IMPULSE
                * Constants.DEATH_RAGDOLL_KNOCKBACK_LIFT;
        return impulse;
    }
}
