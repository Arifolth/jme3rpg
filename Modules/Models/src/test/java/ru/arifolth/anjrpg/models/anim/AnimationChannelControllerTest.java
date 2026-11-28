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
import com.jme3.anim.Joint;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AnimationChannelController behaviour on the headless rig (spec 4 step 9
 * and acceptance items 3-11): locomotion crossfades with monotonic weights,
 * phase matching, retargeting without stacked fades, the upper-body state
 * machine (short press = parry plays out, long press = guard engages at the
 * threshold and holds, attack -> block), run fallback, jump/death one-shots,
 * the masking guarantee and the upper mask modes (arms / arms+spine /
 * legacy upper).
 */
class AnimationChannelControllerTest {

    //
    // ------------------------------------------------------------------
    // Locomotion crossfade (acceptance 3 and 4)
    // ------------------------------------------------------------------
    //

    @Test
    void walkIdleTransitionIsACrossfadeWithMonotonicWeights() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.setLocomotion(LocomotionState.WALK);

        assertTrue(rig.controller.isFading(), "IDLE -> WALK must start a fade");
        assertEquals(rig.idleClip(), rig.defaultAction(), "outgoing clip keeps playing on the base layer");
        assertEquals(rig.walkClip(), rig.blendAction(), "incoming clip runs on the blend layer");

        float previous = -1f;
        boolean sawPartial = false;
        for (int i = 0; i < 30; i++) {
            rig.step(1);
            float w = rig.controller.getFadeWeight();
            assertTrue(w >= previous - 1e-6f, "fade weight must be monotonic non-decreasing");
            if (w > 0f && w < 1f) {
                sawPartial = true;
            }
            previous = w;
            if (!rig.controller.isFading()) {
                break;
            }
        }

        assertTrue(sawPartial, "the fade must pass through partial weights, not snap");
        assertFalse(rig.controller.isFading(), "the fade must complete");
        assertEquals(rig.walkClip(), rig.defaultAction(), "incoming clip must be committed to the base layer");
        assertNull(rig.blendAction(), "blend layer must be cleared after the commit");
        assertTrue(rig.defaultTime() > 0.0, "committed clip must not restart at t=0");
    }

    @Test
    void alreadyInTargetStateIsANoOp() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.setLocomotion(LocomotionState.IDLE);
        rig.step(30);

        assertFalse(rig.controller.isFading());
        assertEquals(rig.idleClip(), rig.defaultAction());
        double timeBefore = rig.defaultTime();

        rig.controller.setLocomotion(LocomotionState.IDLE); // idempotent
        rig.step(5);

        assertFalse(rig.controller.isFading());
        assertEquals(rig.idleClip(), rig.defaultAction());
        assertTrue(rig.defaultTime() >= timeBefore, "the idle action must not be restarted");
    }

    //
    // ------------------------------------------------------------------
    // Phase matching (acceptance 4: no double step on walk <-> run)
    // ------------------------------------------------------------------
    //

    @Test
    void walkToRunIsPhaseMatched() {
        ControllerTestRig rig = ControllerTestRig.create();
        // settle into WALK first
        rig.controller.setLocomotion(LocomotionState.WALK);
        rig.step(60); // 1.0s: fade committed, walk time advanced
        assertEquals(rig.walkClip(), rig.defaultAction());

        double walkLength = rig.composer.getAction(rig.walkClip()).getLength();
        double runLength = rig.composer.getAction(rig.runClip()).getLength();
        double tOut = rig.defaultTime();

        rig.controller.setLocomotion(LocomotionState.RUN);
        assertTrue(rig.controller.isFading());

        double expectedIncoming = (tOut / walkLength) * runLength;
        double actualIncoming = rig.blendTime() % runLength;
        assertEquals(expectedIncoming, actualIncoming, 0.02,
                "incoming run clip must start at the phase-matched time");
    }

    @Test
    void idleTransitionIsNotPhaseMatched() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.setLocomotion(LocomotionState.WALK);
        rig.step(60);
        rig.controller.setLocomotion(LocomotionState.IDLE);

        // idle is stationary: no phase sync, incoming starts at 0
        assertEquals(0.0, rig.blendTime(), 1e-9);
    }

    //
    // ------------------------------------------------------------------
    // Retargeting (acceptance 11: no stacked fades)
    // ------------------------------------------------------------------
    //

    @Test
    void retargetCommitsRunningFadeAndStartsASingleNewOne() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.setLocomotion(LocomotionState.WALK); // 0.10s fade
        rig.step(3); // partial fade (~0.3)
        assertTrue(rig.controller.isFading());

        rig.controller.setLocomotion(LocomotionState.RUN); // retarget mid-fade

        assertTrue(rig.controller.isFading(), "a new fade must run");
        assertEquals(rig.walkClip(), rig.defaultAction(), "previous fade was committed instantly");
        assertEquals(rig.runClip(), rig.blendAction(), "new fade targets the run clip");
        assertTrue(rig.controller.getFadeWeight() < 1f, "new fade starts fresh");

        // finish and verify a clean end state with exactly one committed clip
        rig.step(30);
        assertFalse(rig.controller.isFading());
        assertEquals(rig.runClip(), rig.defaultAction());
        assertNull(rig.blendAction());
    }

    @Test
    void rapidFlappingProducesNoStackedFadesOrGlitches() {
        ControllerTestRig rig = ControllerTestRig.create();
        LocomotionState[] flapping = {
                LocomotionState.WALK, LocomotionState.RUN, LocomotionState.IDLE,
                LocomotionState.RUN, LocomotionState.WALK, LocomotionState.IDLE};

        for (int round = 0; round < 6; round++) {
            for (LocomotionState state : flapping) {
                rig.controller.setLocomotion(state);
                rig.step(2); // < 0.3s per state: flapping window
                // invariant: at most one blend action, at most one fade
                if (rig.controller.isFading()) {
                    assertNotNull(rig.blendAction());
                }
            }
        }

        // settle on walk and let any fade finish
        rig.controller.setLocomotion(LocomotionState.WALK);
        rig.step(60);
        assertFalse(rig.controller.isFading());
        assertEquals(rig.walkClip(), rig.defaultAction());
        assertNull(rig.blendAction());
    }

    //
    // ------------------------------------------------------------------
    // RUN fallback (no dedicated run clip)
    // ------------------------------------------------------------------
    //

    @Test
    void runWithoutDedicatedClipAliasesWalkAtRunSpeed() {
        ControllerTestRig rig = ControllerTestRig.createNoRunClip();
        rig.controller.setLocomotion(LocomotionState.WALK);
        rig.step(30);
        assertEquals(rig.walkClip(), rig.defaultAction());

        rig.controller.setLocomotion(LocomotionState.RUN);

        assertFalse(rig.controller.isFading(), "same clip: no fade, just the cadence change");
        assertEquals(rig.walkClip(), rig.defaultAction());
        assertEquals(1.75f, rig.composer.getAction(rig.walkClip()).getSpeed(), 1e-4f,
                "run cadence must be applied to the walk clip");

        // and back to walk speed
        rig.controller.setLocomotion(LocomotionState.WALK);
        assertEquals(1.0f, rig.composer.getAction(rig.walkClip()).getSpeed(), 1e-4f);
    }

    //
    // ------------------------------------------------------------------
    // Upper state machine (acceptance 5-10)
    // ------------------------------------------------------------------
    //

    @Test
    void longPressCutsTheParryIntoTheHeldBlock() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.onBlockPressed();

        assertTrue(rig.controller.isBlockActive());
        assertEquals(rig.parryClip(), rig.upperAction(), "RMB down starts the parry one-shot");

        // 0.217s: past the 0.20s long-press threshold - the block engages
        // NOW, it no longer waits for the parry clip to finish
        rig.step(13);
        assertTrue(rig.controller.isBlockActive(), "RMB still held: block must engage");
        assertEquals(rig.parryClip(), rig.upperAction(), "fallback block uses the parry clip");
        assertTrue(rig.upperTime() < 0.4,
                "the parry was cut well before its end (a full parry is 1.0s)");
        assertEquals(1f, rig.composer.getAction(rig.parryClip()).getSpeed(), 1e-4f,
                "the cut parry continues forward into the guard pose");

        // the forward seek settles at the guard phase (0.5 of 1.0s) and freezes
        rig.step(30);
        assertEquals(0f, rig.composer.getAction(rig.parryClip()).getSpeed(), 1e-4f,
                "guard must freeze after the seek");
        assertEquals(0.5, rig.upperTime(), 0.05, "guard freezes at blockHoldPhase");

        // release: the block fades out and the layer empties
        rig.controller.onBlockReleased();
        rig.step(10);
        assertFalse(rig.controller.isBlockActive());
        assertFalse(rig.controller.isUpperActionActive());
        assertNull(rig.upperAction());
    }

    @Test
    void longPressUsesTheDedicatedBlockClipAndFreezesAtItsGuardPhase() {
        ControllerTestRig rig = ControllerTestRig.createWithBlockClip();
        rig.controller.onBlockPressed();
        assertEquals(rig.parryClip(), rig.upperAction(), "RMB down still starts with the parry");

        rig.step(13); // past the 0.20s threshold
        assertTrue(rig.controller.isBlockActive());
        assertEquals(rig.blockClip(), rig.upperAction(),
                "long press: the dedicated guard clip replaces the parry");
        assertEquals(1f, rig.composer.getAction(rig.blockClip()).getSpeed(), 1e-4f,
                "the guard raises forward from the clip's start");

        // block clip is 1.2s, guard phase 0.5 -> freezes at 0.6s
        rig.step(40);
        assertEquals(0f, rig.composer.getAction(rig.blockClip()).getSpeed(), 1e-4f,
                "guard must freeze at the hold phase");
        assertEquals(0.6, rig.upperTime(), 0.02, "guard freezes at blockHoldPhase of the block clip");

        // still holding: the guard stays frozen (block until released)
        rig.step(30);
        assertEquals(0.6, rig.upperTime(), 1e-6, "the guard must hold while RMB stays down");

        rig.controller.onBlockReleased();
        rig.step(10);
        assertFalse(rig.controller.isBlockActive());
        assertNull(rig.upperAction());
    }

    @Test
    void shortPressBelowTheThresholdPlaysTheParryToCompletion() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.onBlockPressed();
        rig.step(6); // 0.10s < 0.20s threshold

        rig.controller.onBlockReleased(); // short press

        assertEquals(rig.parryClip(), rig.upperAction(), "the parry must not be cut off mid-swing");
        assertTrue(rig.controller.isBlockActive());

        rig.step(70); // past the parry end (frame ~60) + fade-out (3 frames)
        assertFalse(rig.controller.isBlockActive(), "no hold: block must not engage");
        assertNull(rig.upperAction(), "upper layer must be empty after the fade-out");
    }

    @Test
    void attackWhileBlockingReplacesGuardAndBlockResumesAfter() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.onBlockPressed();
        rig.step(140); // threshold cut + forward seek: frozen in the guard
        assertEquals(0f, rig.composer.getAction(rig.parryClip()).getSpeed(), 1e-4f);

        rig.controller.requestAttack(); // LMB while blocking

        assertEquals(rig.attackClip(), rig.upperAction(), "attack replaces the guard");
        assertTrue(rig.controller.isUpperActionActive());

        rig.step(80); // attack (1.0s) completes, RMB still held
        assertEquals(rig.parryClip(), rig.upperAction(), "block resumes after the swing");
        assertTrue(rig.controller.isBlockActive());
    }

    @Test
    void attackWithoutHoldFadesBackToLocomotion() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.requestAttack();

        assertEquals(rig.attackClip(), rig.upperAction());
        assertTrue(rig.controller.isUpperActionActive());

        rig.step(80); // 1.0s swing + 0.05 fade-out + margin
        assertFalse(rig.controller.isUpperActionActive());
        assertNull(rig.upperAction());
        assertFalse(rig.controller.isBlockActive());
    }

    @Test
    void blockPressedDuringAttackDefersBlockUntilSwingEnds() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.requestAttack();
        rig.step(20); // mid-swing

        rig.controller.onBlockPressed(); // RMB during the swing

        assertEquals(rig.attackClip(), rig.upperAction(), "the swing must not be interrupted by RMB");
        rig.step(60); // past the swing end with RMB held

        assertEquals(rig.parryClip(), rig.upperAction(), "block engages after the swing completes");
        assertTrue(rig.controller.isBlockActive());
    }

    @Test
    void npcParryIsOneShotWithoutHold() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.playParryOnce();

        rig.step(80); // past the parry end, no hold was ever registered

        assertNull(rig.upperAction(), "NPC parry must not turn into a held block");
        assertFalse(rig.controller.isBlockActive());
    }

    @Test
    void upperActionsKeepSpineAndHeadOnLocomotion() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.step(10); // idle playing: poses the spine/neck/head with idle offsets

        float idleSpineX = rig.spine.getLocalTranslation().x;
        float idleNeckX = rig.neck.getLocalTranslation().x;
        float idleHeadX = rig.head.getLocalTranslation().x;
        float idleShoulderX = rig.rightShoulder.getLocalTranslation().x;
        assertTrue(Math.abs(idleSpineX) > 1e-4f, "fixture: the idle clip must pose the spine");
        assertTrue(Math.abs(idleHeadX) > 1e-4f, "fixture: the idle clip must pose the head");

        rig.controller.requestAttack();
        rig.step(10); // fade-in (0.05s) done, swing at full weight

        // The attack clip contains spine/neck/head tracks (authored
        // full-body), but the default arms-only mask keeps those joints on
        // the locomotion clip, which keeps playing underneath: neither the
        // combat clip's keys nor a held pose may change them.
        assertEquals(idleSpineX, rig.spine.getLocalTranslation().x, 1e-4f,
                "the spine must keep following the locomotion clip during the swing");
        assertEquals(idleNeckX, rig.neck.getLocalTranslation().x, 1e-4f,
                "the neck must keep following the locomotion clip during the swing");
        assertEquals(idleHeadX, rig.head.getLocalTranslation().x, 1e-4f,
                "the head must keep following the locomotion clip during the swing");
        assertTrue(Math.abs(rig.rightShoulder.getLocalTranslation().x - idleShoulderX) > 1e-4f,
                "the arm chain IS driven by the attack clip");

        rig.step(80); // swing finished and faded out
        assertEquals(idleHeadX, rig.head.getLocalTranslation().x, 1e-4f,
                "the head keeps following locomotion after the action");
        assertEquals(idleSpineX, rig.spine.getLocalTranslation().x, 1e-4f,
                "the spine keeps following locomotion after the action");
    }

    @Test
    void armsWithSpineMaskDrivesTheSpineButNotTheHead() {
        ControllerTestRig rig = ControllerTestRig.createArmsWithSpine();
        rig.step(10);
        float idleSpineX = rig.spine.getLocalTranslation().x;
        float idleHeadX = rig.head.getLocalTranslation().x;

        rig.controller.requestAttack();
        rig.step(10); // swing at full weight

        assertTrue(Math.abs(rig.spine.getLocalTranslation().x - idleSpineX) > 1e-4f,
                "arms+spine: the attack clip drives the spine chain (torso twist)");
        assertEquals(idleHeadX, rig.head.getLocalTranslation().x, 1e-4f,
                "arms+spine: the head still follows the locomotion clip");
    }

    @Test
    void legacyUpperBodyMaskLetsTheCombatClipOwnTheHead() {
        ControllerTestRig rig = ControllerTestRig.createUpperBodyMask();
        rig.step(10);
        float idleHeadX = rig.head.getLocalTranslation().x;

        rig.controller.requestAttack();
        rig.step(10); // swing at full weight

        assertTrue(Math.abs(rig.head.getLocalTranslation().x - idleHeadX) > 1e-4f,
                "upper.mask=upper: the attack clip's head track drives the head (legacy behaviour)");
    }

    @Test
    void upperActionNeverTouchesLowerJoints() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.step(10); // idle playing

        Vector3f hipsBefore = rig.hips.getLocalTranslation().clone();
        Vector3f leftUpLegBefore = rig.leftUpLeg.getLocalTranslation().clone();

        rig.controller.requestAttack();
        rig.step(20); // attack at (nearly) full weight, mid-swing

        // The attack clip contains hip and leg tracks with different values
        // (the fixture gives each clip distinct offsets): a broken mask would
        // overwrite these joints.
        assertEquals(hipsBefore.x, rig.hips.getLocalTranslation().x, 1e-4f,
                "the masked upper layer must never write the hips");
        assertEquals(leftUpLegBefore.x, rig.leftUpLeg.getLocalTranslation().x, 1e-4f,
                "the masked upper layer must never write the legs");
    }

    @Test
    void upperActionDoesNotDisturbLocomotionOrItsFade() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.setLocomotion(LocomotionState.WALK); // fade running

        rig.controller.requestAttack(); // upper action during the fade

        assertTrue(rig.controller.isFading(), "the locomotion fade must keep running");
        rig.step(30);

        assertFalse(rig.controller.isFading(), "locomotion fade finished normally");
        assertEquals(rig.walkClip(), rig.defaultAction(), "locomotion was never restarted by the upper action");
    }

    //
    // ------------------------------------------------------------------
    // Full-body one-shots (jump / death)
    // ------------------------------------------------------------------
    //

    @Test
    void jumpCancelsTheFadeAndLocomotionResumesAfterLanding() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.setLocomotion(LocomotionState.WALK);
        assertTrue(rig.controller.isFading());

        assertTrue(rig.controller.jumpAnimation());

        assertFalse(rig.controller.isFading(), "a jump must cancel the locomotion fade");
        assertNull(rig.blendAction());
        assertEquals(rig.jumpClipName(), rig.defaultAction());
        assertTrue(rig.controller.isPlaying(rig.jumpClipName()));

        rig.step(60); // 1.0s > jump length (0.8s): the layer drops the clip
        assertFalse(rig.controller.isPlaying(rig.jumpClipName()));

        // locomotion resumes after the one-shot (post-one-shot gap path)
        rig.controller.setLocomotion(LocomotionState.WALK);
        assertEquals(rig.walkClip(), rig.defaultAction(), "locomotion must resume after the jump");
    }

    @Test
    void deathClearsTheUpperLayerAndFades() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.requestAttack();
        rig.step(5);
        assertNotNull(rig.upperAction());

        rig.controller.deathAnimation();

        assertNull(rig.upperAction(), "death owns the full body: the upper layer must be cleared");
        assertEquals(rig.deathClipName(), rig.defaultAction());
        rig.step(120); // 2.0s > death length: dropped by the layer
        assertFalse(rig.controller.isPlaying(rig.deathClipName()));
    }

    //
    // ------------------------------------------------------------------
    // Mask-less fallback (legacy single-channel behaviour)
    // ------------------------------------------------------------------
    //

    @Test
    void withoutArmatureUpperActionsPlayFullBodyOnTheBaseLayer() {
        // spec 4 step 7: mask == null -> previous single-channel behaviour
        com.jme3.anim.AnimComposer composer = new com.jme3.anim.AnimComposer();
        composer.addAnimClip(new com.jme3.anim.AnimClip(ControllerTestRig.ATTACK_CLIP));
        composer.addAnimClip(new com.jme3.anim.AnimClip(ControllerTestRig.IDLE_CLIP));

        AnimationChannelController controller = AnimationChannelController.create(
                composer, null, null, AnimationTuning.fromProperties(new Properties()));

        controller.requestAttack();

        assertEquals(ControllerTestRig.ATTACK_CLIP,
                composer.getLayer(AnimComposer.DEFAULT_LAYER).getCurrentActionName(),
                "legacy fallback plays the attack on the base layer");
        assertFalse(controller.isUpperActionActive());
    }

    //
    // ------------------------------------------------------------------
    // Per-frame allocation guard (acceptance 15)
    // ------------------------------------------------------------------
    //

    @Test
    void steadyStateUpdateAllocatesNothing() {
        ControllerTestRig rig = ControllerTestRig.create();
        rig.controller.setLocomotion(LocomotionState.WALK);
        rig.controller.requestAttack();
        rig.step(120); // warm up: fades done, steady walk + swing finished

        com.sun.management.ThreadMXBean threads = threadBean();
        if (threads == null) {
            return; // JVM without allocation counters: skip rather than fake
        }
        long tid = Thread.currentThread().getId();

        long before = threads.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 600; i++) { // 10 seconds of frames
            rig.controller.update(ControllerTestRig.DT);
        }
        long after = threads.getThreadAllocatedBytes(tid);

        assertTrue(after - before <= 1024,
                "controller.update must not allocate in the steady state, allocated "
                        + (after - before) + " bytes over 600 frames");
    }

    private static com.sun.management.ThreadMXBean threadBean() {
        try {
            java.lang.management.ThreadMXBean bean = java.lang.management.ManagementFactory.getThreadMXBean();
            if (bean instanceof com.sun.management.ThreadMXBean
                    && ((com.sun.management.ThreadMXBean) bean).isThreadAllocatedMemorySupported()) {
                ((com.sun.management.ThreadMXBean) bean).setThreadAllocatedMemoryEnabled(true);
                return (com.sun.management.ThreadMXBean) bean;
            }
        } catch (RuntimeException ignored) {
            // unsupported on this JVM
        }
        return null;
    }
}
