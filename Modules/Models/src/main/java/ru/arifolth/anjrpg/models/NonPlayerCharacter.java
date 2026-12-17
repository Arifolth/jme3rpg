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

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.system.AppSettings;
import ru.arifolth.anjrpg.events.CombatDisengagedEvent;
import ru.arifolth.anjrpg.events.CombatEngagedEvent;
import ru.arifolth.anjrpg.events.NpcKilledEvent;
import ru.arifolth.anjrpg.interfaces.CharacterInterface;
import ru.arifolth.anjrpg.interfaces.Constants;
import ru.arifolth.anjrpg.interfaces.Debug;
import ru.arifolth.anjrpg.interfaces.GameLogicCoreInterface;
import ru.arifolth.anjrpg.models.bars.HealthBar;
import ru.arifolth.anjrpg.models.templates.NpcTemplate;

import java.util.logging.Level;
import java.util.logging.Logger;

public class NonPlayerCharacter extends PlayerCharacter {
    final private static Logger LOGGER = Logger.getLogger(NonPlayerCharacter.class.getName());
    public static final String NPC_CHARACTER_MODEL = "Models/Characters/skeleton/Meshy_AI_skeleton_warrior_remesh_10k_20261216_animate(1).j3o";
    public static final String SHIELD_MODEL = "Models/Characters/skeleton/Meshy_AI_rusty_battered_shield_lowpoly_3k_20261209_texture_remesh_tri(1).j3o";
    public static final String SWORD_MODEL = "Models/Characters/skeleton/Meshy_AI_rusty_kilij_saber_lowpoly_3k_20261209_texture_remesh_tri(1).j3o";

    protected float firingRange;
    protected float walkingRange;
    protected float walkSpeed;
    protected Vector3f walkDirection;
    protected CharacterInterface playerCharacter;
    private boolean engagedInCombat = false;

    // per-kind settings (body model, weapons, stats, adjustments, death
    // behaviour), see NpcTemplate
    private final NpcTemplate template;
    private RagdollController ragdollController;
    private float deathAnimationCountdown;

    public NonPlayerCharacter() {
        this(NpcTemplate.REGULAR);
    }

    /**
     * NPC kinds (regulars, elites, field bosses, bosses, neutral NPCs - see
     * NpcTemplate) plug in through this constructor; the factory path above
     * keeps spawning the default test NPC.
     */
    public NonPlayerCharacter(NpcTemplate template) {
        super();
        this.template = template;
        this.setName(this.getClass().getName());

        setModel(template.getModel());
        setSwordModel(template.getSwordModel());
        setShieldModel(template.getShieldModel());

        this.walkingRange = template.getWalkingRange();
        this.firingRange = template.getFiringRange();
        this.walkSpeed = template.getWalkSpeed();

        this.turnRate = FastMath.QUARTER_PI / template.getFiringRange();

        this.stats = template.createStats();
    }

    @Override
    public void initialize(GameLogicCoreInterface gameLogicCore) {
        super.initialize(gameLogicCore);

        initBars();
    }

    // The physics view direction of an NPC points at its target (see
    // turningTo below) and walkForward() moves along it, so the Mixamo
    // knight - facing its local +Z - already walks/faces the player out of
    // the box (the legacy ninja with its NEGATIVE_UNIT_Z facing needed the
    // extra PI). Cancel the player's half turn inherited from
    // PlayerCharacter, otherwise the NPC walks with its back turned to the
    // player.
    @Override
    protected void alignModelFacing() {
        // no model rotation needed
    }

    public void setPlayerCharacter(CharacterInterface playerCharacter) {
        this.playerCharacter = playerCharacter;
    }

    @Override
    public void update(float tpf) {
        // drive the animation crossfades / upper-body state machine first:
        // this runs from simpleUpdate, i.e. before the scene graph control
        // updates (AnimComposer) of the same frame - without it the NPC
        // locomotion fades stick at weight 0 and NPC one-shots never
        // complete or fade out (the layering regression: only the player
        // drove the delegate)
        animationDelegate.update(tpf);

        if(isDead()) {
            // The death clip plays the collapse for DEATH_RAGDOLL_DELAY
            // seconds (or to its end), then the corpse is handed to the
            // physics ragdoll and STAYS on the battlefield - it used to be
            // removed entirely at this point. The ragdoll drives itself from
            // then on, see becomeRagdoll().
            if (!deathAnimationProcessed) {
                deathAnimationCountdown -= tpf;
                if (deathAnimationCountdown <= 0f
                        || !animationDelegate.isPlaying(AnimConstants.DEATH)) {
                    deathAnimationProcessed = true;
                    becomeRagdoll();
                }
            }
            return;
        }

        if(playerCharacter.isDead()) {
            disengageIfNeeded();
            return;
        }

        shootUpdate(tpf);

        if (withinRange(walkingRange, playerCharacter)) {
            turningTo(playerCharacter.getCharacterControl().getPhysicsLocation());

            if (withinRange(firingRange, playerCharacter)) {
                stop();
                attack();
            } else {
                walkForward();
                disengageIfNeeded();
            }
        } else {
            stop();
            disengageIfNeeded();
        }

        barsUpdate(tpf);
    }

    protected void initBars() {
        healthBar = new HealthBar(gameLogicCore.getAssetManager(), this);
        healthBar.create();
    }

    @Override
    protected void barsUpdate(float k) {
        healthBar.update();
    }

    public void jump() {
        characterControl.jump();
    }

    @Override
    public void attack() {
        if (isReady()) {
            if (!engagedInCombat) {
                engagedInCombat = true;
                gameLogicCore.getEventBus().publish(new CombatEngagedEvent(this));
            }
            useWeapon();
            resetShootCounter();
        }
    }

    private void disengageIfNeeded() {
        if (engagedInCombat) {
            engagedInCombat = false;
            gameLogicCore.getEventBus().publish(new CombatDisengagedEvent(this));
        }
    }

    //TODO: Rewrite as a Melee/Ranged class later
    public void useWeapon() {
//        gameLogicCore
        animationDelegate.attackAnimation();
        LOGGER.log(Level.INFO, "NPC ATTACK!");
        playSound(getSwordSwingNode());

        if(!playerCharacter.isBlocking()) {
            playerCharacter.getHealthBar().applyDamage(Constants.DAMAGE);
            LOGGER.log(Level.INFO, "HIT!");
            playSound(getSwordHitNode());
        } else {
            LOGGER.log(Level.INFO, "BLOCKED!");
            playerCharacter.getStaminaBar().consumeStamina(Constants.MAXIMUM_STAMINA);
            playSound(getSwordBlockNode());
        }
    }

    @Override
    public void turningTo(Vector3f target) {
        Quaternion diff1 = new Quaternion();
        Quaternion diff2 = new Quaternion();

        Vector3f newOrient = target.subtract(characterControl.getPhysicsLocation());
        Vector3f curOrient = characterControl.getViewDirection();

        diff1.lookAt(newOrient, Vector3f.UNIT_Y);
        diff2.lookAt(curOrient, Vector3f.UNIT_Y);
        Quaternion diff3 = diff1.subtract(diff2);

        float ydiff = diff3.getY();

        if (FastMath.abs(ydiff) > turnRate) {
            if (ydiff < 0) {
                turnRight();
            } else {
                turnLeft();
            }
        } else {
            characterControl.setViewDirection(newOrient);
        }
    }

    public void walkForward() {
        walkDirection = viewDirection = characterControl.getViewDirection().normalize().mult(walkSpeed);
        characterControl.setWalkDirection(walkDirection);
        this.getPlayerStepsNode(this.isRunning()).play();
        animationDelegate.walkingAnimation();
    }

    @Override
    public void stop() {
        if(walkDirection != null) {
            walkDirection.set(0f, 0f, 0f);
            characterControl.setWalkDirection(walkDirection);
        }
        this.getPlayerStepsNode(this.isRunning()).pause();
        animationDelegate.idleAnimation();
    }

    @Override
    protected void initializeSkeletonDebug() {
        AppSettings settings = gameLogicCore.getApp().getContext().getSettings();
        boolean debug = settings.getBoolean(Constants.DEBUG);
        if(debug) {
            Debug.showNodeAxes(gameLogicCore.getAssetManager(), this.getNode(), 5);
        }
    }

    @Override
    public void spawn() {
        Node enemies = gameLogicCore.getEnemies();
        enemies.attachChild(this.getNode());
    }

    @Override
    public void removeCharacter() {
        if (ragdollController != null) {
            ragdollController.dispose();
            ragdollController = null;
        }

        this.getNode().removeControl(characterControl);
        this.getNode().detachChild(characterModel);

        this.getPlayerStepsNode(false).pause();

        gameLogicCore.getApp().enqueue(() -> {
            gameLogicCore.getRootNode().detachChild(this.getNode());
        });

        // thread safe bookkeeping: unregistering from the live registry
        // can no longer break an iteration in progress on any thread
        gameLogicCore.getCharacterRegistry().unregister(this);
        this.getHealthBar().destroy();

        removePhysixControl();
    }

    @Override
    public void die() {
        animationDelegate.deathAnimation();

        setDead(true);

        // let the death clip build up the collapse for this long before the
        // physics ragdoll takes over (see update above), so the fall keeps
        // its momentum
        deathAnimationCountdown = Constants.DEATH_RAGDOLL_DELAY;

        gameLogicCore.getEventBus().publish(
                new NpcKilledEvent(this, characterControl.getPhysicsLocation())
        );
    }

    /**
     * Ends the live phase of the NPC and turns the corpse into a physics
     * ragdoll that stays on the battlefield: the model is handed to the
     * RagdollController and keeps rendering where it fell, while the
     * character itself retires from the update/attack loops - the ragdoll
     * is self-driving. Sword and shield detach at that moment as well
     * and drop as separate weighted bodies (see RagdollController). A
     * model without a skinned armature simply freezes in its final death
     * pose instead.
     */
    private void becomeRagdoll() {
        this.getPlayerStepsNode(false).pause();

        this.getHealthBar().destroy();

        // the killing blow knocks the corpse away from the player: capture
        // the direction before the physics capsule is retired
        Vector3f blowDirection = null;
        if (playerCharacter != null) {
            blowDirection = characterControl.getPhysicsLocation()
                    .subtract(playerCharacter.getCharacterControl().getPhysicsLocation());
            blowDirection.setY(0f);
            if (blowDirection.lengthSquared() > FastMath.ZERO_TOLERANCE) {
                blowDirection.normalizeLocal();
            } else {
                blowDirection = null;
            }
        }

        // retire from the game loops - the corpse needs no updates and no
        // attacks any more; fresh NPCs spawn on the next world (re)start.
        // Thread safe bookkeeping: this fires while the update loop walks
        // its per-frame snapshot of the registry - the old WeakHashMap
        // iterator threw a ConcurrentModificationException here from the
        // second NPC upwards
        gameLogicCore.getCharacterRegistry().unregister(this);

        // drop the kinematic capsule so the ragdoll does not collide with
        // the (invisible) hull of the former character
        this.getNode().removeControl(characterControl);
        removePhysixControl();

        if (template.isRagdollOnDeath()) {
            ragdollController = new RagdollController(gameLogicCore);
            ragdollController.activate(this, blowDirection);
        }
    }
}
