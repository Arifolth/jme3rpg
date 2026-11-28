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

package ru.arifolth.anjrpg.models.anim;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.Armature;
import com.jme3.anim.tween.action.Action;
import com.jme3.anim.tween.action.BlendableAction;

import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_ATTACK;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_DEATH;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_IDLE;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_JUMP;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_PARRY;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_RUN;

/**
 * Layered animation controller for GLB characters (spec sections 2 and 3).
 *
 * <h2>Layers</h2>
 * <ul>
 * <li><b>Default</b> (base layer, no mask): the current locomotion clip
 * (idle/walk/run) at blend weight 1, plus the full-body one-shots jump and
 * death.</li>
 * <li><b>LocomotionBlend</b> (no mask): the <i>incoming</i> locomotion clip
 * during a crossfade. jME 3.9.0-stable allows one action per layer and has no
 * layer weight, so the fade runs the incoming clip on this second layer with
 * a ramped action weight (see {@link PoseBlendSink}) while the outgoing clip
 * keeps playing untouched on Default. Because the composer updates layers in
 * creation order, the incoming layer writes after the base layer each frame
 * and blends from the pose the base layer just produced - an exact
 * crossfade.</li>
 * <li><b>AttackLayer</b> (masked by {@link UpperBodyMask}): attack / parry /
 * block actions. Created last so it writes after both locomotion layers and
 * blends over whatever pose locomotion produced this frame. The mask
 * restricts it to the configured joint set (default: the two arm chains,
 * see {@link UpperMaskMode}) - the spine chain, neck/head, hips and legs
 * stay owned by the locomotion layer, so full-body Meshy.ai clips cannot
 * stomp locomotion.</li>
 * </ul>
 *
 * <h2>Crossfades and phase</h2>
 * Every locomotion state change is a crossfade of configurable duration
 * (spec 2.4). Walk/run are phase-matched
 * ({@code t_in = (t_out / len_out) * len_in}) before the fade starts; idle is
 * not phase-matched (stationary clip). The incoming action is committed to
 * the base layer at the end of the fade with its phase preserved. Rapid state
 * flapping is coalesced by retargeting: the running fade is finished
 * instantly, then the new fade starts from there - never more than one fade
 * at a time.
 *
 * <h2>Upper state machine</h2>
 * NONE / PARRY / BLOCK / ATTACK per spec 2.2, with press-duration
 * semantics: a <i>short</i> RMB press (&lt; block.longPressThreshold) is a
 * parry - the one-shot always plays to completion, whether the button was
 * released or not. A <i>long</i> press cuts the parry at the threshold and
 * engages the held block immediately (instead of waiting for the parry clip
 * to finish first): with a dedicated block clip it plays from its start and
 * freezes at the guard phase, without one the parry clip seeks to the guard
 * phase - forward from the cut, rewinding from its end when the parry was
 * allowed to complete - and freezes there. The block holds for as long as
 * RMB stays down. Upper actions never restart or rewind the locomotion
 * action.
 *
 * <h2>Upper mask modes</h2>
 * Combat clips are authored full-body, so the upper layer is masked to the
 * joints it may drive (key {@code upper.mask}, see
 * {@link UpperMaskMode}). With the default {@code arms} mode only the two
 * arm chains (shoulder -> hand) are masked in - the spine chain, neck and
 * head keep following the current locomotion clip (idle / walk / run)
 * during swings, parries and the held guard: the head rides the shoulders
 * naturally and never bows or turns to a combat clip's pose (or a held
 * bind pose). {@code arms+spine} adds the torso twist back while the head
 * still follows locomotion; {@code upper} restores the legacy whole upper
 * body including the head chain (not recommended - the combat clips' head
 * keys and the locomotion look-around underneath bleed through).
 *
 * <h2>Completion detection</h2>
 * The game loop calls {@link #update(float)} from simpleUpdate, which runs
 * before the scene graph's control updates in the same frame; therefore the
 * controller pre-empts the exact frame in which a looping one-shot would wrap
 * and transitions before any pose jump becomes visible. Full-body one-shots
 * (jump/death) instead use loop=false and are detected by the layer dropping
 * them ({@link #isActionFinished}) - the legacy polling style.
 *
 * <h2>Allocation</h2>
 * The per-frame path allocates nothing: weights are floats, the fade/upper
 * records are pre-allocated fields, and actions are cached at construction.
 */
public class AnimationChannelController {
    private static final Logger LOGGER = Logger.getLogger(AnimationChannelController.class.getName());

    /** "ready" logs at INFO once per process; NPCs log at FINE. */
    private static volatile boolean loggedOnce = false;

    /** Blend layer for the incoming locomotion clip during a crossfade. */
    public static final String LOCOMOTION_BLEND_LAYER = "LocomotionBlend";

    /** Upper-body action layer (kept under the legacy name). */
    public static final String UPPER_LAYER = "AttackLayer";

    private final AnimComposer composer;
    private final AnimationTuning tuning;
    private final ClipMapping clips;
    private final PoseBlendSink sink = new PoseBlendSink();
    private final boolean upperEnabled;

    // ---- locomotion crossfade state ----
    private LocomotionState locomotionState = LocomotionState.IDLE;
    private String currentClip;             // current action name on the base layer
    private boolean fadeActive;
    private LocomotionState fadeTargetState;
    private String fadeIncomingClip;
    private BlendableAction fadeIncomingAction;
    private float fadeElapsed;
    private float fadeDuration;

    // ---- full-body one-shot (jump / death) on the base layer ----
    private boolean oneShotInProgress;
    private String oneShotClip;

    // ---- upper-body state machine ----
    private UpperActionState upperState = UpperActionState.NONE;
    private boolean blockHeld;
    private float blockHeldTime;            // seconds since the RMB press
    private String upperClip;               // current action name on the upper layer
    private BlendableAction upperAction;
    private float upperWeight;              // applied blend weight of the upper action
    private float upperWeightRate;          // +1/fadeIn, -1/fadeOut, 0 = stable
    private float upperElapsed;             // seconds into the current one-shot
    private float upperClipLength;
    private int blockSeekDir;               // BLOCK: +1 seek forward to the guard, -1 rewind, 0 frozen

    private AnimationChannelController(AnimComposer composer, Armature armature,
                                       AnimationTuning tuning, ClipMapping clips) {
        this.composer = composer;
        this.tuning = tuning;
        this.clips = clips;

        // Layers must be created in update order: base, blend, upper. The
        // base layer always exists; recreate the others if a previous setup
        // created them in the wrong order.
        Set<String> layerNames = composer.getLayerNames();
        boolean upperExists = layerNames.contains(UPPER_LAYER);
        boolean blendExists = layerNames.contains(LOCOMOTION_BLEND_LAYER);
        if (upperExists && !blendExists) {
            // AttackLayer exists without the blend layer (legacy setup):
            // drop it so it is re-created after the blend layer.
            composer.removeLayer(UPPER_LAYER);
            upperExists = false;
        }

        UpperBodyMask upperMask = null;
        if (armature != null) {
            // Which joints the combat layer may drive (upper.mask): the
            // default arms mode keeps spine/neck/head on the locomotion
            // layer, which keeps playing underneath the whole time.
            BoneClassifier classification = BoneClassifier.classify(armature,
                    tuning.forceUpper(), tuning.forceLower(), tuning.upperMaskMode());
            upperMask = new UpperBodyMask(classification.getUpperJoints());
        }
        if (!blendExists) {
            composer.makeLayer(LOCOMOTION_BLEND_LAYER, null);
        }
        if (!upperExists) {
            composer.makeLayer(UPPER_LAYER, upperMask);
        }
        // upperEnabled is false only for models without a usable rig - the
        // documented single-channel legacy fallback (spec 4 step 7).
        this.upperEnabled = upperMask != null;
        if (!upperEnabled) {
            LOGGER.log(Level.WARNING,
                    "No armature/mask for this model - upper-body layering disabled, using single-channel behaviour");
        }

        // Pre-create the actions and hand every one of them the blend sink so
        // the controller owns their weights from the first frame.
        ensureSink(clip(CLIP_IDLE));
        ensureSink(clip(AnimationTuning.CLIP_WALK));
        ensureSink(clip(AnimationTuning.CLIP_RUN));
        ensureSink(clip(CLIP_ATTACK));
        ensureSink(clip(AnimationTuning.CLIP_BLOCK));
        ensureSink(clip(CLIP_PARRY));
        ensureSink(clip(CLIP_JUMP));
        ensureSink(clip(CLIP_DEATH));

        // Adopt whatever is already running on the base layer (the model
        // starts with the idle stance) so the first setLocomotion is a no-op.
        String current = composer.getLayer(AnimComposer.DEFAULT_LAYER).getCurrentActionName();
        if (current != null) {
            this.currentClip = current;
            if (clips.hasRunClip() && current.equals(clip(CLIP_RUN))) {
                this.locomotionState = LocomotionState.RUN;
            } else if (current.equals(clip(AnimationTuning.CLIP_WALK))) {
                this.locomotionState = LocomotionState.WALK;
            } else {
                this.locomotionState = LocomotionState.IDLE;
            }
        } else {
            this.currentClip = clip(CLIP_IDLE);
        }
        LOGGER.log(loggedOnce ? Level.FINE : Level.INFO,
                "AnimationChannelController ready: locomotion clip=''{0}'' (state {1}), upperEnabled={2}",
                new Object[]{this.currentClip, this.locomotionState, upperEnabled});
        loggedOnce = true;
    }

    /**
     * Factory used by the model loader / delegate.
     *
     * @param composer the model's AnimComposer (not null)
     * @param armature the model's armature, or null when the model has no
     *                 usable rig (single-channel fallback)
     * @param modelName the model file name, used for per-model mask overrides
     * @param tuning    the tuning configuration
     * @return the initialized controller
     */
    public static AnimationChannelController create(AnimComposer composer, Armature armature,
                                                    String modelName, AnimationTuning tuning) {
        // Work on a copy: per-model mask overrides must not leak into the
        // shared cached tuning of other characters.
        AnimationTuning effective = tuning.copy();
        effective.applyModelOverrides(modelName);
        ClipMapping clips = ClipMapping.resolve(composer, effective);
        return new AnimationChannelController(composer, armature, effective, clips);
    }

    //
    // ------------------------------------------------------------------
    // Locomotion
    // ------------------------------------------------------------------
    //

    /**
     * Switches the base-layer locomotion state with a crossfade. Cheap and
     * idempotent - safe to call every frame. Never restarts the outgoing
     * clip, never resets the incoming clip's time to 0 except on the first
     * play of a state, and never stacks fades (rapid toggling retargets the
     * running fade).
     */
    public void setLocomotion(LocomotionState target) {
        if (oneShotInProgress) {
            // Jump/death owns the base layer; locomotion resumes via the
            // post-one-shot path below once the clip is over.
            return;
        }
        String targetClip = clips.locomotionClip(target);
        if (targetClip == null) {
            LOGGER.log(Level.WARNING, "No locomotion clip for state {0} - ignored", target);
            return;
        }

        // Post-jump/death gap: the base layer is empty (the one-shot was
        // dropped by the layer), so there is nothing to fade from - resume
        // with a direct set. This matches the "first play of a state" case
        // of spec 2.4.3.
        if (composer.getLayer(AnimComposer.DEFAULT_LAYER).getCurrentAction() == null) {
            hardSetLocomotion(target, targetClip);
            return;
        }

        if (fadeActive) {
            if (target == fadeTargetState || targetClip.equals(fadeIncomingClip)) {
                return; // already fading there
            }
            // Retarget (spec 3.6.4): finish the running fade instantly, then
            // start the new fade from the committed pose. Never two fades.
            commitFade();
        }

        if (targetClip.equals(currentClip)) {
            // Same clip for both states (RUN falls back to the walk clip):
            // no fade, just the cadence change and the state bookkeeping.
            locomotionState = target;
            applyLocomotionSpeed(target);
            return;
        }

        startFade(target, targetClip);
    }

    private void hardSetLocomotion(LocomotionState target, String targetClip) {
        composer.removeCurrentAction(LOCOMOTION_BLEND_LAYER);
        fadeActive = false;
        composer.setCurrentAction(targetClip, AnimComposer.DEFAULT_LAYER, true);
        BlendableAction action = (BlendableAction) composer.action(targetClip);
        action.setWeight(1f);
        currentClip = targetClip;
        locomotionState = target;
        applyLocomotionSpeed(target);
    }

    private void startFade(LocomotionState target, String targetClip) {
        fadeIncomingAction = (BlendableAction) composer.action(targetClip);
        fadeIncomingAction.setCollectTransformDelegate(sink);
        fadeIncomingAction.setWeight(0f);
        // The clip keeps advancing at its own cadence during the fade.
        fadeIncomingAction.setSpeed(speedFor(target));

        // Loop=true so the layer never drops it mid-fade.
        composer.setCurrentAction(targetClip, LOCOMOTION_BLEND_LAYER, true);

        // Phase matching (spec 2.4.4): walk <-> run must continue the stride
        // phase; idle is not phase-matched (stationary clip). Applied before
        // the fade starts so both clips are aligned at w=0.
        if (tuning.isSynced(locomotionState, target)) {
            double tOut = composer.getTime(AnimComposer.DEFAULT_LAYER);
            double lenOut = clipLength(currentClip);
            double lenIn = fadeIncomingAction.getLength();
            if (lenOut > 0.0 && lenIn > 0.0) {
                composer.setTime(LOCOMOTION_BLEND_LAYER, (tOut / lenOut) * lenIn);
            }
        }

        fadeActive = true;
        fadeTargetState = target;
        fadeIncomingClip = targetClip;
        fadeElapsed = 0f;
        fadeDuration = Math.max(tuning.fadeDuration(locomotionState, target), 0.001f);
        if (LOGGER.isLoggable(Level.FINE)) {
            LOGGER.log(Level.FINE, "Locomotion fade {0} -> {1} over {2}s", new Object[]{locomotionState, target, fadeDuration});
        }
    }

    /** Finishes the running fade instantly (commit the incoming clip). */
    private void commitFade() {
        if (!fadeActive) {
            return;
        }
        double t = composer.getTime(LOCOMOTION_BLEND_LAYER); // preserve the phase
        fadeIncomingAction.setWeight(1f);
        composer.setCurrentAction(fadeIncomingClip, AnimComposer.DEFAULT_LAYER, true);
        double len = fadeIncomingAction.getLength();
        if (len > 0.0) {
            composer.setTime(AnimComposer.DEFAULT_LAYER, t % len);
        }
        composer.removeCurrentAction(LOCOMOTION_BLEND_LAYER);
        currentClip = fadeIncomingClip;
        locomotionState = fadeTargetState;
        applyLocomotionSpeed(locomotionState);
        fadeActive = false;
        fadeIncomingClip = null;
        fadeIncomingAction = null;
    }

    private void applyLocomotionSpeed(LocomotionState state) {
        String clipName = clips.locomotionClip(state);
        if (clipName != null) {
            composer.action(clipName).setSpeed(speedFor(state));
        }
    }

    private float speedFor(LocomotionState state) {
        switch (state) {
            case WALK:
                return tuning.walkClipSpeed();
            case RUN:
                return clips.hasRunClip() ? tuning.runClipSpeed() : tuning.runWalkSpeed();
            default:
                return 1f;
        }
    }

    private double clipLength(String clipName) {
        Action action = composer.getAction(clipName);
        return action != null ? action.getLength() : 0.0;
    }

    //
    // ------------------------------------------------------------------
    // Full-body one-shots (jump / death)
    // ------------------------------------------------------------------
    //

    /**
     * Plays the jump clip as a full-body one-shot on the base layer. Any
     * locomotion fade is committed first so the blend layer cannot override
     * the jump. The upper layer keeps running (a sword swing started before
     * the jump completes on its own).
     *
     * @return false when a one-shot already runs or no jump clip is mapped
     */
    public boolean jumpAnimation() {
        String clip = clip(CLIP_JUMP);
        if (clip == null) {
            return false;
        }
        if (oneShotInProgress) {
            return false;
        }
        commitFade();
        composer.setCurrentAction(clip, AnimComposer.DEFAULT_LAYER, false);
        oneShotInProgress = true;
        oneShotClip = clip;
        return true;
    }

    /**
     * Plays the death clip as a full-body one-shot on the base layer and
     * clears the upper layer: the corpse must be posed by the death clip
     * alone (including its head keys). Fades are cancelled.
     */
    public void deathAnimation() {
        String clip = clip(CLIP_DEATH);
        if (clip == null) {
            return;
        }
        commitFade();
        clearUpper();
        blockHeld = false;
        blockHeldTime = 0f;
        composer.setCurrentAction(clip, AnimComposer.DEFAULT_LAYER, false);
        oneShotInProgress = true;
        oneShotClip = clip;
    }

    //
    // ------------------------------------------------------------------
    // Upper-body action layer
    // ------------------------------------------------------------------
    //

    /**
     * RMB down. From NONE: starts the parry one-shot. Whether this press
     * becomes a parry or a block is decided by how long the button stays
     * down: released before block.longPressThreshold it is a parry (the
     * one-shot plays to completion), held longer the parry is cut at the
     * threshold and the guard engages immediately. From ATTACK: only
     * registers the hold (the attack completes first, then block engages).
     */
    public void onBlockPressed() {
        blockHeld = true;
        blockHeldTime = 0f;
        switch (upperState) {
            case NONE:
                startUpper(CLIP_PARRY);
                break;
            case ATTACK:
                // Held; the attack completion handler engages the block.
                break;
            case PARRY:
            case BLOCK:
                // Already engaged.
                break;
        }
    }

    /**
     * RMB up. A parry that has not reached the long-press threshold still
     * plays to completion (short press = parry, it must not be cut off
     * mid-swing); a held block fades out over upperFadeOut.
     */
    public void onBlockReleased() {
        blockHeld = false;
        if (upperState == UpperActionState.BLOCK) {
            fadeOutUpper();
        }
    }

    /**
     * One-shot parry without any hold semantics - the NPC "blocked a hit"
     * reaction. Plays to completion, then the layer fades out.
     */
    public void playParryOnce() {
        startUpper(CLIP_PARRY);
    }

    /**
     * LMB attack: one-shot on the upper layer. Interrupts a parry; from
     * BLOCK it replaces the guard with the swing; a second press restarts
     * the swing (existing combat rules: one swing per press).
     */
    public void requestAttack() {
        startUpper(CLIP_ATTACK);
    }

    private void startUpper(String logicalClip) {
        if (!upperEnabled) {
            // Legacy single-channel fallback: play on the base layer, full
            // body, exactly like the pre-layering behaviour.
            String name = clip(logicalClip);
            if (name != null) {
                commitFade();
                composer.setCurrentAction(name, AnimComposer.DEFAULT_LAYER, false);
            }
            return;
        }
        String clipName = clip(logicalClip);
        if (clipName == null) {
            LOGGER.log(Level.WARNING, "No clip for upper action ''{0}'' - ignored", logicalClip);
            return;
        }

        upperAction = (BlendableAction) composer.action(clipName);
        upperAction.setCollectTransformDelegate(sink);
        upperAction.setSpeed(1f);
        upperClip = clipName;
        upperWeight = 0f;
        upperWeightRate = 1f / Math.max(tuning.upperFadeIn(), 0.001f);
        upperElapsed = 0f;
        upperClipLength = (float) upperAction.getLength();
        blockSeekDir = 0;

        // loop=true: the layer must keep the action while the controller
        // fades it out after completion (a loop=false action would be
        // dropped and the fade would be impossible).
        composer.setCurrentAction(clipName, UPPER_LAYER, true);
        upperState = CLIP_ATTACK.equals(logicalClip) ? UpperActionState.ATTACK : UpperActionState.PARRY;
        if (LOGGER.isLoggable(Level.FINE)) {
            LOGGER.log(Level.FINE, "Upper action start: {0} ({1})", new Object[]{upperState, clipName});
        }
    }

    /**
     * Engages the held block. Reached in two ways: RMB is still held and
     * either the long-press threshold cut the parry short, or the running
     * one-shot (parry/attack) completed. With a dedicated block clip it is
     * installed from its start and played forward to the guard phase
     * (blockHoldPhase), where it freezes until RMB is released. Without one
     * the parry clip seeks to the guard phase - forward from an early cut,
     * rewinding from its end after a completed parry (the original
     * settle-into-guard motion) - and freezes there.
     */
    private void engageBlock() {
        String blockClip = clip(AnimationTuning.CLIP_BLOCK);
        if (blockClip != null) {
            // Dedicated block clip: raise the guard from the clip's start and
            // freeze at the guard phase.
            if (!blockClip.equals(upperClip)) {
                upperAction = (BlendableAction) composer.action(blockClip);
                upperAction.setCollectTransformDelegate(sink);
                upperClip = blockClip;
                upperClipLength = (float) upperAction.getLength();
                composer.setCurrentAction(blockClip, UPPER_LAYER, true);
            }
            upperAction.setSpeed(1f);
            composer.setTime(UPPER_LAYER, 0.0);
            blockSeekDir = upperClipLength > 0f ? 1 : 0;
        } else {
            // No dedicated block clip: settle into the guard with the parry
            // clip - a smooth "settle into guard" instead of the legacy
            // mid-pose jump.
            String parryClip = clip(CLIP_PARRY);
            if (parryClip == null) {
                // No parry clip either: nothing to hold, fade out.
                upperState = UpperActionState.NONE;
                fadeOutUpper();
                return;
            }
            if (!parryClip.equals(upperClip)) {
                upperAction = (BlendableAction) composer.action(parryClip);
                upperAction.setCollectTransformDelegate(sink);
                upperClip = parryClip;
                upperClipLength = (float) upperAction.getLength();
                composer.setCurrentAction(parryClip, UPPER_LAYER, true);
            }
            if (upperClipLength <= 0f) {
                // Degenerate clip: nothing to seek, just stop.
                upperAction.setSpeed(0f);
                blockSeekDir = 0;
            } else {
                double holdTime = blockHoldTime();
                double now = composer.getTime(UPPER_LAYER);
                if (holdTime <= 0.0) {
                    // Guard phase 0: freeze on the clip's first frame.
                    upperAction.setSpeed(0f);
                    composer.setTime(UPPER_LAYER, 0.0);
                    blockSeekDir = 0;
                } else if (now < holdTime - 1e-4) {
                    // Cut early by the threshold: continue forward into the
                    // guard pose - no visible discontinuity at all.
                    upperAction.setSpeed(1f);
                    blockSeekDir = 1;
                } else if (now > holdTime + 1e-4) {
                    // Parry completed first: settle back into the guard.
                    upperAction.setSpeed(-1f);
                    blockSeekDir = -1;
                } else {
                    upperAction.setSpeed(0f);
                    composer.setTime(UPPER_LAYER, holdTime);
                    blockSeekDir = 0;
                }
            }
        }
        // The guard continues (or finishes) the fade-in: it must never be
        // left at a partial blend weight when engaged mid-fade by the
        // long-press threshold.
        if (upperWeight < 1f) {
            upperWeightRate = 1f / Math.max(tuning.upperFadeIn(), 0.001f);
        } else {
            upperWeightRate = 0f;
        }
        upperState = UpperActionState.BLOCK;
        if (LOGGER.isLoggable(Level.FINE)) {
            LOGGER.log(Level.FINE, "Block engaged (clip={0}, seek={1})", new Object[]{upperClip, blockSeekDir});
        }
    }

    /** Guard phase (in seconds) of the current upper clip. */
    private double blockHoldTime() {
        if (upperClipLength <= 0f) {
            return 0.0;
        }
        return Math.min(tuning.blockHoldPhase() * upperClipLength, upperClipLength - 0.001f);
    }

    /** Freezes the guard at the given clip time. */
    private void freezeBlockAt(double holdTime) {
        upperAction.setSpeed(0f);
        composer.setTime(UPPER_LAYER, holdTime);
        blockSeekDir = 0;
    }

    private void fadeOutUpper() {
        upperWeightRate = -1f / Math.max(tuning.upperFadeOut(), 0.001f);
        if (LOGGER.isLoggable(Level.FINE)) {
            LOGGER.log(Level.FINE, "Upper layer fading out ({0})", upperClip);
        }
    }

    /** Removes the upper action immediately (no fade) - used by death. */
    private void clearUpper() {
        if (composer.getLayerNames().contains(UPPER_LAYER)) {
            composer.removeCurrentAction(UPPER_LAYER);
        }
        upperState = UpperActionState.NONE;
        upperClip = null;
        upperAction = null;
        upperWeight = 0f;
        upperWeightRate = 0f;
        blockSeekDir = 0;
    }

    private void updateUpper(float tpf) {
        if (!upperEnabled) {
            // Legacy single-channel fallback: no upper layer, nothing to do.
            return;
        }

        // (b) advance the upper state machine
        switch (upperState) {
            case PARRY:
                upperElapsed += tpf;
                if (blockHeld) {
                    blockHeldTime += tpf;
                    if (blockHeldTime >= tuning.blockLongPressThreshold()) {
                        // Long press: cut the parry and engage the guard now -
                        // the block no longer waits for the parry to finish.
                        engageBlock();
                        break;
                    }
                }
                // Pre-empt the frame in which the looping clip would wrap:
                // this update runs before the composer's control update.
                if (upperElapsed + tpf >= upperClipLength) {
                    onUpperOneShotFinished();
                }
                break;
            case ATTACK:
                upperElapsed += tpf;
                if (upperElapsed + tpf >= upperClipLength) {
                    onUpperOneShotFinished();
                }
                break;
            case BLOCK:
                if (blockSeekDir != 0) {
                    double holdTime = blockHoldTime();
                    // Pre-empt the frame that would overshoot the guard phase
                    // (a forward overshoot plays past the guard pose; a
                    // negative layer time would wrap to the clip end and
                    // restart the rewind forever).
                    if (blockSeekDir > 0) {
                        if (composer.getTime(UPPER_LAYER) + tpf >= holdTime) {
                            freezeBlockAt(holdTime);
                        }
                    } else {
                        if (composer.getTime(UPPER_LAYER) - tpf <= holdTime + 1e-4) {
                            freezeBlockAt(holdTime);
                        }
                    }
                }
                break;
            case NONE:
            default:
                break;
        }

        // (d) apply the fade weights
        if (upperAction != null && upperWeightRate != 0f) {
            upperWeight += upperWeightRate * tpf;
            if (upperWeight <= 0f) {
                upperWeight = 0f;
                upperAction.setWeight(0f);
                composer.removeCurrentAction(UPPER_LAYER);
                upperState = UpperActionState.NONE;
                upperClip = null;
                upperAction = null;
                upperWeightRate = 0f;
            } else if (upperWeight >= 1f) {
                upperWeight = 1f;
                upperAction.setWeight(1f);
                upperWeightRate = 0f;
            } else {
                upperAction.setWeight(upperWeight);
            }
        }
    }

    private void onUpperOneShotFinished() {
        if (blockHeld) {
            engageBlock();
        } else {
            // Freeze on the final pose and fade the layer back to the
            // locomotion pose (which kept playing underneath all along).
            upperAction.setSpeed(0f);
            if (upperClipLength > 0f) {
                composer.setTime(UPPER_LAYER, upperClipLength - 0.001f);
            }
            fadeOutUpper();
        }
    }

    //
    // ------------------------------------------------------------------
    // Frame update
    // ------------------------------------------------------------------
    //

    /**
     * Drives the crossfades, the upper state machine and the completion
     * detection. Must be called once per frame from the game update (before
     * the scene graph updates, which simpleUpdate guarantees).
     */
    public void update(float tpf) {
        // (a) locomotion crossfade
        if (fadeActive) {
            fadeElapsed += tpf;
            float w = Math.min(fadeElapsed / fadeDuration, 1f);
            fadeIncomingAction.setWeight(w);
            if (w >= 1f) {
                commitFade();
            }
        }

        // full-body one-shot bookkeeping
        if (oneShotInProgress) {
            if (isActionFinished(oneShotClip, AnimComposer.DEFAULT_LAYER)) {
                oneShotInProgress = false;
                oneShotClip = null;
            }
        }

        // (b) + (c) + (d)
        updateUpper(tpf);
    }

    //
    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------
    //

    /**
     * True while the named clip is the current action of one of the layers.
     * Once a non-loop clip finishes it is dropped from its layer, so this
     * returns false exactly when the legacy onAnimCycleDone fired.
     */
    public boolean isPlaying(String clipName) {
        if (clipName == null) {
            return false;
        }
        if (clipName.equals(composer.getLayer(AnimComposer.DEFAULT_LAYER).getCurrentActionName())) {
            return true;
        }
        if (composer.getLayerNames().contains(UPPER_LAYER)) {
            return clipName.equals(composer.getLayer(UPPER_LAYER).getCurrentActionName());
        }
        return false;
    }

    /**
     * Completion check for non-loop one-shots: true when the named clip is
     * no longer current on the given layer (the layer dropped it when it
     * finished). Encapsulated per spec 3.1 so the detection can be swapped.
     */
    public boolean isActionFinished(String clipName, String layerName) {
        if (!composer.getLayerNames().contains(layerName)) {
            return true;
        }
        com.jme3.anim.AnimLayer layer = composer.getLayer(layerName);
        return layer.getCurrentAction() == null || !clipName.equals(layer.getCurrentActionName());
    }

    /**
     * @return true while a parry or block is engaged on the upper layer
     *         (reporting hook for combat, spec 3.5)
     */
    public boolean isBlockActive() {
        return upperState == UpperActionState.PARRY || upperState == UpperActionState.BLOCK;
    }

    /**
     * @return true while any upper-body action is active or fading out
     */
    public boolean isUpperActionActive() {
        return upperState != UpperActionState.NONE;
    }

    /**
     * @return the current locomotion state
     */
    public LocomotionState getLocomotionState() {
        return locomotionState;
    }

    /**
     * @return true while a locomotion crossfade is in progress
     */
    public boolean isFading() {
        return fadeActive;
    }

    /**
     * @return the current blend weight of the incoming locomotion clip
     *         (0..1 while fading, 1 once settled; used by tests and
     *         diagnostics)
     */
    public float getFadeWeight() {
        return fadeActive ? Math.min(fadeElapsed / fadeDuration, 1f) : 1f;
    }

    /**
     * @return the current blend weight of the upper action (0..1)
     */
    public float getUpperWeight() {
        return upperWeight;
    }

    //
    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------
    //

    private String clip(String logical) {
        return clips.clip(logical);
    }

    private void ensureSink(String clipName) {
        if (clipName == null) {
            return;
        }
        if (!composer.hasAnimClip(clipName)) {
            return;
        }
        BlendableAction action = (BlendableAction) composer.action(clipName);
        action.setCollectTransformDelegate(sink);
        action.setWeight(1f);
    }

    ClipMapping clips() {
        return clips;
    }
}
