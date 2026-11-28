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

import com.jme3.anim.AnimComposer;
import ru.arifolth.anjrpg.interfaces.AnimationDelegateInterface;
import ru.arifolth.anjrpg.models.anim.AnimationChannelController;
import ru.arifolth.anjrpg.models.anim.AnimationTuning;
import ru.arifolth.anjrpg.models.anim.LocomotionState;

/**
 * Facade over the {@link AnimationChannelController} that keeps the legacy
 * {@link AnimationDelegateInterface} intact, so neither the combat code nor
 * the NPC logic change (spec section 3.5: the existing animation-controller
 * methods delegate to the new controller).
 *
 * <p>Mapping of the legacy calls:
 * <ul>
 * <li>{@link #idleAnimation()} / {@link #walkingAnimation()} -
 * {@code setLocomotion(IDLE / WALK|RUN)}: full-body base layer, smoothly
 * crossfaded (walking uses the RUN state while the character is running).</li>
 * <li>{@link #attackAnimation()} - {@code requestAttack()}: one-shot on the
 * masked upper layer.</li>
 * <li>{@link #blockAnimation()} - NPC "blocked a hit" reaction: a one-shot
 * parry that plays to completion. The player's held block uses
 * {@link #blockPressed()} / {@link #blockReleased()}.</li>
 * <li>{@link #stopAnimation()} - legacy alias of {@link #blockReleased()}.</li>
 * <li>{@link #jumpAnimation()} / {@link #deathAnimation()} - full-body
 * one-shots on the base layer (as before, not part of the interface).</li>
 * </ul>
 *
 * <p>The controller is created lazily on the first use after the model (and
 * its AnimComposer) has been initialized.
 */
public class AnimationDelegate implements AnimationDelegateInterface {
    private final PlayerCharacter playerCharacter;

    private AnimationChannelController controller;

    public AnimationDelegate(PlayerCharacter playerCharacter) {
        this.playerCharacter = playerCharacter;
    }

    @Override
    public void attackAnimation() {
        AnimationChannelController c = controller();
        if (c != null) {
            c.requestAttack();
        }
    }

    /**
     * Legacy release hook. The upper state machine decides what actually
     * stops: a running parry/attack still completes, a held block fades out.
     */
    @Override
    public void stopAnimation() {
        blockReleased();
    }

    @Override
    public void idleAnimation() {
        AnimationChannelController c = controller();
        if (c != null) {
            c.setLocomotion(LocomotionState.IDLE);
        }
    }

    @Override
    public void walkingAnimation() {
        AnimationChannelController c = controller();
        if (c != null) {
            c.setLocomotion(playerCharacter.isRunning() ? LocomotionState.RUN : LocomotionState.WALK);
        }
    }

    /**
     * Player RMB down: starts the parry one-shot; if RMB is still held when
     * it completes, the held block engages (see the state machine in
     * AnimationChannelController, spec section 2.2).
     */
    public void blockPressed() {
        AnimationChannelController c = controller();
        if (c != null) {
            c.onBlockPressed();
        }
    }

    /**
     * Player RMB up: a running parry still plays to completion, a held block
     * fades out over upperFadeOut.
     */
    public void blockReleased() {
        AnimationChannelController c = controller();
        if (c != null) {
            c.onBlockReleased();
        }
    }

    /**
     * NPC "blocked a hit" reaction: a parry one-shot without hold semantics.
     */
    @Override
    public void blockAnimation() {
        AnimationChannelController c = controller();
        if (c != null) {
            c.playParryOnce();
        }
    }

    /**
     * JUMP clip as a one-shot on the base layer (legacy: HighJump on the
     * animation channel + JumpNoHeight on the attack channel). Not part of
     * AnimationDelegateInterface, exposed for the character logic.
     */
    public void jumpAnimation() {
        AnimationChannelController c = controller();
        if (c != null) {
            c.jumpAnimation();
        }
    }

    @Override
    public void deathAnimation() {
        AnimationChannelController c = controller();
        if (c != null) {
            c.deathAnimation();
        }
    }

    /**
     * Frame update driving the crossfades and the upper-body state machine.
     * Called from PlayerCharacter.update() - i.e. from simpleUpdate, which
     * runs before the scene graph control updates in the same frame.
     */
    public void update(float tpf) {
        AnimationChannelController c = controller();
        if (c != null) {
            c.update(tpf);
        }
    }

    /**
     * True while the named clip is the current action of one of the layers.
     * Once a non-loop clip finishes it is dropped from its layer, so
     * isPlaying() returns false exactly when onAnimCycleDone fired in the
     * legacy implementation.
     */
    public boolean isPlaying(String clipName) {
        AnimationChannelController c = controller();
        return c != null && c.isPlaying(clipName);
    }

    /**
     * @return true while a parry or block is engaged on the upper layer
     *         (reporting hook; combat keeps using PlayerCharacter#isBlocking)
     */
    public boolean isBlockActive() {
        AnimationChannelController c = controller();
        return c != null && c.isBlockActive();
    }

    /**
     * @return true while any upper-body action is active or fading out
     */
    public boolean isUpperActionActive() {
        AnimationChannelController c = controller();
        return c != null && c.isUpperActionActive();
    }

    /**
     * Lazily creates the controller once the model (AnimComposer + armature)
     * is available. Returns null before the character has been initialized -
     * all facade calls then degrade to no-ops, exactly like before.
     */
    private AnimationChannelController controller() {
        if (controller != null) {
            return controller;
        }
        AnimComposer composer = playerCharacter.getAnimComposer();
        if (composer == null) {
            return null;
        }
        controller = AnimationChannelController.create(
                composer,
                playerCharacter.getSkinningControl() != null ? playerCharacter.getSkinningControl().getArmature() : null,
                playerCharacter.getModel(),
                AnimationTuning.load());
        return controller;
    }
}
