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

import com.jme3.app.SimpleApplication;
import com.jme3.math.*;
import com.jme3.renderer.Camera;
import com.jme3.ui.Picture;
import ru.arifolth.anjrpg.events.PlayerDiedEvent;
import ru.arifolth.anjrpg.interfaces.*;
import ru.arifolth.anjrpg.interfaces.bars.ManaBarInterface;
import ru.arifolth.anjrpg.interfaces.bars.StaminaBarInterface;
import ru.arifolth.anjrpg.interfaces.camera.DeathAwareCameraInterface;
import ru.arifolth.anjrpg.models.bars.PlayerHealthBar;
import ru.arifolth.anjrpg.models.bars.PlayerManaBar;
import ru.arifolth.anjrpg.models.bars.PlayerStaminaBar;
import ru.arifolth.anjrpg.interfaces.stats.CharacterStats;
import ru.arifolth.anjrpg.models.templates.CharacterTemplate;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

public class PlayerCharacter extends AnimatedCharacter {
    final private static Logger LOGGER = Logger.getLogger(PlayerCharacter.class.getName());

    public static final String PLAYER_CHARACTER_MODEL = "Models/Characters/stechhelmkn/Meshy_AI_stechhelm_knight_remesh_20261123_animated_mixamo_All_animation_202.j3o";
    // concrete type: the delegate also exposes clip state queries (isPlaying)
    // that the character logic needs but that do not belong to the interface
    protected final AnimationDelegate animationDelegate = new AnimationDelegate(this);
    private final float walkingRange;
    protected float shootDelay;
    protected float shootRate;
    protected float turnRate;
    protected Vector3f viewDirection;

    private boolean left = false, right = false, up = false, down = false,
        attacking = false, capture_mouse = true, running = false, blocking = false, block_pressed = false,
        jumping = false, jump_pressed = false, attack_pressed = false;
    private Vector3f walkDirection = Constants.ZERO_VECTOR3F;
    private float airTime = 0;
    private Camera cam;
    private static final float MAX_DAMAGED_TIME = Constants.SHOOT_DELAY;
    private float playerDamaged = 0f;
    private float jumpCooldown = 0f;
    private Picture damageIndicator;
    protected float firingRange;
    protected boolean dead = false;
    protected boolean initializing = true;

    // one-shot combat animation tracking, replaces the legacy AnimChannel
    // name checks (a finished clip no longer stays on an AnimComposer layer)
    private boolean attackAnimationPlayed = false;
    private boolean blockAnimationPlayed = false;
    protected boolean deathAnimationProcessed = false;
    // non-final so NPC kinds (see NpcTemplate) can install their own stats
    // after super() built the player defaults
    protected CharacterStats stats;

    // the character currently locked on, or null. This used to be a live
    // map iterator + target pair retained ACROSS frames - the iterator
    // went stale (or threw ConcurrentModificationException) the moment a
    // locked character died and unregistered itself. The lock is a plain
    // character reference now; lockOnTarget() re-resolves it against a
    // fresh registry snapshot on every call.
    private CharacterInterface lockedOnCharacter = null;

    public PlayerCharacter() {
        this.setModel(PLAYER_CHARACTER_MODEL);
        this.setName(this.getClass().getName());
        this.walkingRange = Constants.WALKING_RANGE;
        this.firingRange = Constants.MELEE_DISTANCE_LIMIT;
        this.shootDelay = Constants.SHOOT_DELAY;
        this.shootRate = Constants.SHOOT_RATE;
        this.turnRate = Constants.TURN_RATE;

        this.stats = CharacterTemplate.PLAYER.createStats();
    }

    @Override
    protected void initializeCharacterModel() {
        super.initializeCharacterModel();

        alignModelFacing();
    }

    /**
     * Turns the freshly loaded model so that its visual facing matches the
     * movement direction: the Mixamo knight faces its local +Z, while the
     * player's physics CharacterControl points the node +Z along the view
     * direction which TRAILS the movement direction
     * (setViewDirection(walkDirection.negate())), so the player model needs
     * the extra half turn (the legacy ninja with its NEGATIVE_UNIT_Z facing
     * did before).
     *
     * The NPC cancels this turn - its view direction (and walk direction,
     * see turningTo/walkForward) points AT its target, so the +Z-facing
     * model already faces it out of the box (see
     * NonPlayerCharacter#alignModelFacing).
     */
    protected void alignModelFacing() {
        characterModel.rotate(0, FastMath.PI, 0);
    }

    @Override
    public void initializeModelLod() {
        //NO LODs FOR THE MODELS, TOO AGGRESSIVE
    }

    public void setCam(Camera cam) {
        this.cam = cam;
    }

    public void block() {
        // RMB down: the upper-body state machine starts the parry one-shot
        // and engages the held block for as long as the button stays down
        animationDelegate.blockPressed();

        playSound(getSwordSwingNode());
    }

    public void attack() {
        animationDelegate.attackAnimation();
        playSound(getSwordSwingNode());

        CharacterInterface lockedTarget = getLockedOnCharacter();
        if(lockedTarget != null && !lockedTarget.isDead()) {
            Vector3f playerForward = characterControl.getViewDirection().negate().normalize();
            Vector3f playerPos = characterControl.getPhysicsLocation().clone();
            CharacterInterface npc = lockedTarget;
            Vector3f npcPos = npc.getNode().getWorldTranslation();

            // Distance check before collision test
            float distance = characterControl.getPhysicsLocation().distance(npcPos);
            if (distance > Constants.MELEE_DISTANCE_LIMIT * 1.5f)
                return;

            Vector3f toNpc = npcPos.subtract(playerPos).normalize();
            float angleBetween = playerForward.angleBetween(toNpc) * FastMath.RAD_TO_DEG;

            if (angleBetween <= Constants.CONE_DEGREES / 2.0f) {
                boolean blocked = Utils.getRandom(Constants.HIT_PROBABILITY);
                if(!blocked) {
                    npc.getHealthBar().applyDamage(Constants.DAMAGE);
                    playSound(getSwordHitNode());
                } else {
                    npc.getAnimationDelegate().blockAnimation();
                    npc.resetShootCounterByQuarter();
                    playSound(getSwordBlockNode());
                }
            }
        } else {
            // No locked target - area attack
            Vector3f playerForward = characterControl.getViewDirection().negate().normalize();
            Vector3f playerPos = characterControl.getPhysicsLocation().clone();

            // thread safe: an immutable registry snapshot, so a character
            // dying (and unregistering itself) elsewhere at the same
            // moment cannot break this loop
            for (CharacterInterface npc : gameLogicCore.getCharacterRegistry().getCharacters()) {
                // Skip dead characters and the player itself
                if (npc.isDead() || npc == this) {
                    continue;
                }

                Vector3f characterPos = npc.getNode().getWorldTranslation();

                // Distance check - must be reachable
                float distance = playerPos.distance(characterPos);
                if (distance > Constants.MELEE_DISTANCE_LIMIT * 1.5f) {
                    continue;
                }

                // Angle check - must be within 45-degree cone (22.5 degrees on each side)
                Vector3f toCharacter = characterPos.subtract(playerPos).normalize();
                float angleBetween = playerForward.angleBetween(toCharacter) * FastMath.RAD_TO_DEG;

                if (angleBetween <= Constants.CONE_DEGREES / 2.0f) {
                    // NPC is within attack cone and range
                    boolean blocked = Utils.getRandom(Constants.HIT_PROBABILITY);
                    if(!blocked) {
                        npc.getHealthBar().applyDamage(Constants.DAMAGE);
                        playSound(getSwordHitNode());
                    } else {
                        npc.getAnimationDelegate().blockAnimation();
                        npc.resetShootCounterByQuarter();
                        playSound(getSwordBlockNode());
                    }
                }
            }
        }
    }

    /**
     * This is the main event loop--walking happens here.
     * We check in which direction the playerControl is walking by interpreting
     * the camera direction forward (camDir) and to the side (camLeft).
     * The setWalkDirection() command is what lets a physics-controlled playerControl walk.
     * We also make sure here that the camera moves with playerControl.
     */
    @Override
    public void update(float k) {
        // drive the animation crossfades / upper-body state machine first:
        // this runs from simpleUpdate, i.e. before the scene graph control
        // updates (AnimComposer) of the same frame
        animationDelegate.update(k);

        if(dead) {
            // Legacy onAnimCycleDone(DEATH): once the death clip is over, the
            // corpse keeps the final pose (a finished non-loop action stays
            // where it stopped) and the node is released from the scene
            if (!deathAnimationProcessed && !animationDelegate.isPlaying(AnimConstants.DEATH)) {
                deathAnimationProcessed = true;

                gameLogicCore.getApp().enqueue(() -> {
                    gameLogicCore.getRootNode().detachChild(this.getNode());
                });
            }

            return;
        }

        barsUpdate(k);

        damageIndicatorUpdate(k);

        movementUpdate(k);
    }

    public void stop() {
        if(walkDirection != null) {
            walkDirection.set(0f, 0f, 0f);
            characterControl.setWalkDirection(walkDirection);
        }
        this.getPlayerStepsNode(this.isRunning()).pause();
        animationDelegate.idleAnimation();
    }

    public void movementUpdate(float k) {
        if (dead)
            return; // Early exit for dead characters

        float movement_amount = 0.3f;

        if (this.isRunning()) {
            // Consume stamina when running
            staminaBar.consumeStamina(Constants.STAMINA_CONSUMPTION_RUN * k);
            if(!staminaBar.isExhausted()) {
                movement_amount *= 1.75;
            } else {
                setRunning(false);
            }
        }

        // Gets forward direction and moves it forward
        Vector3f camDir = this.getCam().getDirection().clone().multLocal(movement_amount);
        // Gets left direction and moves it to the left
        Vector3f camLeft = this.getCam().getLeft().clone().multLocal(movement_amount * 0.75f);

        // We don't want to fly or go underground
        camDir.y = 0;
        camLeft.y = 0;

        this.getWalkDirection().set(0, 0, 0); // The walk direction is initially null

        if (lockedOnCharacter != null) {
            CharacterInterface targetCharacter = lockedOnCharacter;
            // release the lock when the target died (and unregistered
            // itself from the registry) or walked out of reach
            if(!targetCharacter.isDead() && withinRange(walkingRange, targetCharacter)) {
                turningTo(targetCharacter.getCharacterControl().getPhysicsLocation());

                if (withinRange(firingRange, targetCharacter)) {
                    stop();
                    this.getWalkDirection().set(walkDirection.getX(), 0, 0);
                 }
            } else {
                lockedOnCharacter = null;
            }
        }


        if (this.isUp()) {
            this.getWalkDirection().addLocal(camDir);

            if (this.isLeft()) {
                this.getWalkDirection().addLocal(camLeft);
            } else if (this.isRight()) {
                this.getWalkDirection().addLocal(camLeft.negate());
            }
        } else if (this.isDown()) {
            this.getWalkDirection().addLocal(camDir.negate());

            if (this.isLeft()) {
                this.getWalkDirection().addLocal(camLeft);
            } else if (this.isRight()) {
                this.getWalkDirection().addLocal(camLeft.negate());
            }
        } else if (this.isLeft()) {
            this.getWalkDirection().addLocal(camLeft);
        } else if (this.isRight()) {
            this.getWalkDirection().addLocal(camLeft.negate());
        }

        // Turn character to face movement direction when moving left/right
        if (lockedOnCharacter == null) {
            if (this.isLeft() && !this.isUp() && !this.isDown()) {
                // Pure left movement - turn to face left direction
                Vector3f leftDir = this.getCam().getLeft().clone();
                leftDir.y = 0;
                leftDir.normalizeLocal();
                characterControl.setViewDirection(leftDir);
            } else if (this.isRight() && !this.isUp() && !this.isDown()) {
                // Pure right movement - turn to face right direction
                Vector3f rightDir = this.getCam().getLeft().clone().negate();
                rightDir.y = 0;
                rightDir.normalizeLocal();
                characterControl.setViewDirection(rightDir);
            }
        }

        if(this.isJumping()) {
            LOGGER.log(Level.INFO, "JUMP PRESSED");

            if (this.getCharacterControl().onGround() && !animationDelegate.isPlaying(AnimConstants.JUMP)) {
                LOGGER.log(Level.INFO, "JUMP ANIMATION");

                // JUMP plays once on the default layer and is dropped from it
                // when finished (legacy: HighJump + JumpNoHeight channels)
                animationDelegate.jumpAnimation();
            }

            // Legacy implementation kept calling jump() while the channel
            // stayed on the jump clip (a finished DontLoop clip kept its name),
            // so drive the jump physics until the air time runs out as well
            if (this.getAirTime() <= 1f) {
                LOGGER.log(Level.INFO, "JUMPING");
                staminaBar.consumeStamina(Constants.STAMINA_CONSUMPTION_JUMP);
                characterControl.getControllerId().setJumpSpeed(15f);
                this.getCharacterControl().jump();
            }

            if(this.getAirTime() > 1f ) {
                LOGGER.log(Level.INFO, "GROUNDING");

                this.setJumping(false);
                characterControl.getControllerId().setJumpSpeed(-1f);
                characterControl.setWalkDirection(Constants.RAY_DOWN);
            } else {
                this.setAirTime(this.getAirTime() + k);

                LOGGER.log(Level.INFO, "IN AIR: " + k);
            }
        }

        // Legacy onAnimCycleDone(JUMP): when the jump clip finished, drop the key state
        if (this.isJump_pressed() && this.getAirTime() > 0f && !animationDelegate.isPlaying(AnimConstants.JUMP)) {
            this.setJump_pressed(false);
        }

        if(this.getCharacterControl().onGround() && jumpCooldown > 0)
            jumpCooldown -= k;

        if (!this.isJumping() && this.getCharacterControl().onGround()) {
            if(this.getAirTime() > 0) {
                this.setAirTime(0);
                jumpCooldown = Constants.JUMP_COOLDOWN;
                playSound(getJumpNode());
            }

            if ((this.isUp() || this.isDown() || this.isLeft() || this.isRight())) {
                animationDelegate.walkingAnimation();
                this.getPlayerStepsNode(this.isRunning()).play();
            } else if (this.getWalkDirection().length() == 0) {
                animationDelegate.idleAnimation();
                this.getPlayerStepsNode(false).pause();
            }
        } else {
            this.getPlayerStepsNode(false).pause();
        }

        // Combat animations: one parry per RMB press, one swing per LMB
        // press. The upper-body state machine (AnimationChannelController)
        // owns the pacing from here: parry and attack always play to
        // completion, the block holds while RMB is held - including while
        // an attack swing finishes, and attack works while blocking.
        if (this.isBlocking()) {
            if (!this.isBlockAnimationPlayed()) {
                this.block();
                this.setBlockAnimationPlayed(true);
            }
            if (!this.isBlock_pressed()) {
                // RMB released: a held block fades out, a running parry
                // still completes on its own
                animationDelegate.blockReleased();
                this.setBlocking(false);
            }
        }

        if (this.isAttacking()) {
            if (!this.isAttackAnimationPlayed()) {
                this.attack();
                this.setAttackAnimationPlayed(true);
            }
            if (!this.isAttack_pressed()) {
                // LMB released: the swing still completes, the upper layer
                // then returns to block (RMB held) or locomotion
                this.setAttacking(false);
            }
        }

        characterControl.setWalkDirection(this.getWalkDirection());

        if (lockedOnCharacter == null) {
            // Rotate model to point walk direction if moving
            if ((this.getWalkDirection().length() != 0) && (this.isUp() || this.isLeft() || this.isRight()))
                characterControl.setViewDirection(this.getWalkDirection().negate());

            //walk backwards
            if ((this.getWalkDirection().length() != 0) && this.isDown())
                characterControl.setViewDirection(this.getWalkDirection());
        }
    }

    public void setPlayerDamaged() {
        playerDamaged = MAX_DAMAGED_TIME;
    }

    @Override
    public void setDamageIndicator(Picture damageIndicator) {
        this.damageIndicator = damageIndicator;
    }

    protected void damageIndicatorUpdate(float k) {
        if (playerDamaged > 0) {
            ((SimpleApplication) gameLogicCore.getApp()).getGuiNode().attachChild(gameLogicCore.getDamageIndicator());

            damageIndicator.getMaterial().setColor("Color",
                    new ColorRGBA(1f, 0f, 0f, .5f - (MAX_DAMAGED_TIME - playerDamaged) / (2*MAX_DAMAGED_TIME)));

            playerDamaged -= k;
        } else if (playerDamaged < 0) {
            ((SimpleApplication) gameLogicCore.getApp()).getGuiNode().detachChild(gameLogicCore.getDamageIndicator());
            playerDamaged = 0;
        }
    }

    protected void barsUpdate(float k) {
        if (initializing)
            return;

        healthBar.update();
        manaBar.update();
        staminaBar.update();
    }

    @Override
    public void resetShootCounter() {
        shootDelay = shootRate;
    }

    @Override
    public void resetShootCounterByQuarter() {
        shootDelay = shootRate / 4;
    }

    @Override
    public void shootUpdate(float tpf) {
        if (shootDelay > 0f) {
            shootDelay -= tpf;
        }
    }

    @Override
    public boolean isReady() {
        return shootDelay < 0f;
    }

    @Override
    public void removeCharacter() {
    }

    public void turningTo(Vector3f target) {
        Quaternion diff1 = new Quaternion();
        Quaternion diff2 = new Quaternion();

        Vector3f newOrient = target.subtract(characterControl.getPhysicsLocation()).negate();
        newOrient.setY(0f);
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

    public void turnLeft() {
        viewDirection = characterControl.getViewDirection();
        Vector3f temp = viewDirection.normalize();
        Quaternion turn = new Quaternion();
        turn.fromAngleAxis(turnRate, Vector3f.UNIT_Y);
        temp = turn.mult(temp);
        characterControl.setViewDirection(temp);
    }

    public void turnRight() {
        viewDirection = characterControl.getViewDirection();
        Vector3f temp = viewDirection.normalize();
        Quaternion turn = new Quaternion();
        turn.fromAngleAxis(-turnRate, Vector3f.UNIT_Y);
        temp = turn.mult(temp);
        characterControl.setViewDirection(temp);
    }

    @Override
    public void spawn() {
        gameLogicCore.getGameStateManager().setGameState(GameState.CALM);
        gameLogicCore.detachGameOverIndicator();

        // Reset camera to normal mode before respawning
        DeathAwareCameraInterface camera = (DeathAwareCameraInterface) gameLogicCore.getFreeFollowCamera();
        camera.deactivateDeathCamera();

        gameLogicCore.getApp().enqueue(() -> {
            gameLogicCore.getRootNode().attachChild(this.getNode());
        });

        dead = false;
        deathAnimationProcessed = false;
    }

    @Override
    public void die() {
        dead = true;
        gameLogicCore.getEventBus().publish(new PlayerDiedEvent(this));
        gameLogicCore.getGameStateManager().setGameState(GameState.DEATH);

        Vector3f deathPosition = characterControl.getPhysicsLocation().clone();

        DeathAwareCameraInterface camera = (DeathAwareCameraInterface) gameLogicCore.getFreeFollowCamera();
        camera.activateDeathCamera(deathPosition);

        animationDelegate.deathAnimation();

        this.getPlayerStepsNode(false).pause();
        gameLogicCore.attachGameOverIndicator();

        lockedOnCharacter = null;
    }

    @Override
    public AnimationDelegateInterface getAnimationDelegate() {
        return animationDelegate;
    }

    @Override
    public boolean isAttacking() {
        return attacking;
    }

    @Override
    public boolean isBlocking() {
        return blocking;
    }

    public Vector3f getWalkDirection() {
        return walkDirection;
    }

    public boolean isLeft() {
        return left;
    }

    public boolean isRight() {
        return right;
    }

    public boolean isUp() {
        return up;
    }

    public boolean isDown() {
        return down;
    }

    public boolean isCapture_mouse() {
        return capture_mouse;
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isBlock_pressed() {
        return block_pressed;
    }

    public boolean isJumping() {
        return jumping;
    }

    public boolean isJump_pressed() {
        return jump_pressed;
    }

    public boolean isAttack_pressed() {
        return attack_pressed;
    }

    public float getAirTime() {
        return airTime;
    }

    public Camera getCam() {
        return cam;
    }

    public void setAttacking(boolean attacking) {
        this.attacking = attacking;
    }

    public void setBlocking(boolean blocking) {
        this.blocking = blocking;
    }

    public void setAttack_pressed(boolean attack_pressed) {
        if (attack_pressed) {
            // a fresh press may trigger a fresh swing
            this.attackAnimationPlayed = false;
        }
        this.attack_pressed = attack_pressed;
    }

    public void setLeft(boolean left) {
        this.left = left;
    }

    public void setRight(boolean right) {
        this.right = right;
    }

    public void setUp(boolean up) {
        this.up = up;
    }

    public void setDown(boolean down) {
        this.down = down;
    }

    public void setJumping(boolean jumping) {
        this.jumping = jumping;
    }

    public void setBlock_pressed(boolean block_pressed) {
        if (block_pressed) {
            // a fresh press may trigger a fresh parry
            this.blockAnimationPlayed = false;
        }
        this.block_pressed = block_pressed;
    }

    public void setJump_pressed(boolean jump_pressed) {
        this.jump_pressed = ((jumpCooldown <= 0) && jump_pressed);
    }

    public void setRunning(boolean running) {
        this.running = running;
    }

    public void setAirTime(float airTime) {
        this.airTime = airTime;
    }

    public boolean isAttackAnimationPlayed() {
        return attackAnimationPlayed;
    }

    public void setAttackAnimationPlayed(boolean attackAnimationPlayed) {
        this.attackAnimationPlayed = attackAnimationPlayed;
    }

    public boolean isBlockAnimationPlayed() {
        return blockAnimationPlayed;
    }

    public void setBlockAnimationPlayed(boolean blockAnimationPlayed) {
        this.blockAnimationPlayed = blockAnimationPlayed;
    }

    @Override
    public boolean isInitializing() {
        return initializing;
    }

    @Override
    public void setInitializing(boolean initializing) {
        this.initializing = initializing;
    }

    @Override
    public boolean isDead() {
        return dead;
    }

    public void setDead(boolean dead) {
        this.dead = dead;
    }

    @Override
    public CharacterStats getStats() {
        return stats;
    }

    @Override
    public ManaBarInterface getManaBar() {
        return manaBar;
    }

    @Override
    public StaminaBarInterface getStaminaBar() {
        return staminaBar;
    }

    /**
     * Cycles the lock to the next in-range character (wrapping around
     * once) and drops it if no candidate is left. Works on an immutable
     * registry snapshot: the old implementation retained a live map
     * iterator ACROSS frames as the cycling cursor, which went stale -
     * or threw ConcurrentModificationException - the moment a locked
     * character died and unregistered itself.
     */
    @Override
    public void lockOnTarget() {
        List<CharacterInterface> characters = gameLogicCore.getCharacterRegistry().getCharacters();

        if (characters.isEmpty()) {
            lockedOnCharacter = null;
            return;
        }

        // resume cycling right after the still-valid current target
        int startIndex = 0;
        if (lockedOnCharacter != null) {
            if (lockedOnCharacter.isDead()) {
                lockedOnCharacter = null;
            } else {
                for (int i = 0; i < characters.size(); i++) {
                    if (characters.get(i) == lockedOnCharacter) {
                        startIndex = i + 1;
                        break;
                    }
                }
            }
        }

        for (int offset = 0; offset < characters.size(); offset++) {
            CharacterInterface candidate = characters.get((startIndex + offset) % characters.size());
            if (candidate != this && !candidate.isDead() && withinRange(walkingRange, candidate)) {
                lockedOnCharacter = candidate;
                return; //fast exit
            }
        }

        lockedOnCharacter = null;
    }

    @Override
    public CharacterInterface getLockedOnCharacter() {
        return lockedOnCharacter;
    }

    public void setHealthBar(PlayerHealthBar healthBar) {
        this.healthBar = healthBar;
    }

    public void setManaBar(PlayerManaBar manaBar) {
        this.manaBar = manaBar;
    }

    public void setStaminaBar(PlayerStaminaBar staminaBar) {
        this.staminaBar = staminaBar;
    }

    public float getHealth() {
        return stats.getHealth();
    }

    public void setHealth(float health) {
        stats.setHealth(health);
    }

    public float getMana() {
        return stats.getMana();
    }

    public void setMana(float newMana) {
        stats.setMana(newMana);
    }

    public float getStamina() {
        return stats.getStamina();
    }

    public void setStamina(float stamina) {
        stats.setStamina(stamina);
    }
}
