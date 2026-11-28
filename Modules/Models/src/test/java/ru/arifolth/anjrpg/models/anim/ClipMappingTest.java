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

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_ATTACK;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_BLOCK;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_DEATH;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_IDLE;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_JUMP;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_PARRY;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_RUN;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_WALK;

/**
 * Clip-to-slot mapping (spec 3.3): explicit overrides win, aliases resolve
 * through the heuristic scan, unmapped slots are null and the documented
 * fallbacks apply.
 */
class ClipMappingTest {

    private static AnimComposer composerWith(String... clipNames) {
        AnimComposer composer = new AnimComposer();
        for (String name : clipNames) {
            composer.addAnimClip(new AnimClip(name));
        }
        return composer;
    }

    @Test
    void knightClipNamesResolveThroughHeuristics() {
        AnimComposer composer = composerWith("Combat_Stance", "Spear_Walk", "Right_Hand_Sword_Slash",
                "Sword_Parry_Backward_1", "Jump", "Dead");

        ClipMapping mapping = ClipMapping.resolve(composer, AnimationTuning.fromProperties(new Properties()));

        assertEquals("Combat_Stance", mapping.clip(CLIP_IDLE), "idle resolves via 'stance'");
        assertEquals("Spear_Walk", mapping.clip(CLIP_WALK));
        assertEquals("Right_Hand_Sword_Slash", mapping.clip(CLIP_ATTACK), "attack resolves via 'slash'");
        assertEquals("Sword_Parry_Backward_1", mapping.clip(CLIP_PARRY));
        assertEquals("Jump", mapping.clip(CLIP_JUMP));
        assertEquals("Dead", mapping.clip(CLIP_DEATH));
        assertNull(mapping.clip(CLIP_BLOCK), "no block clip exists in this composer");
        assertFalse(mapping.hasBlockClip());
        assertFalse(mapping.hasRunClip());
    }

    @Test
    void aliasNamesResolveThroughHeuristics() {
        AnimComposer composer = composerWith("Idle_4", "Walking", "Running", "Attack1", "Block_Idle", "Parry");

        ClipMapping mapping = ClipMapping.resolve(composer, AnimationTuning.fromProperties(new Properties()));

        assertEquals("Idle_4", mapping.clip(CLIP_IDLE));
        assertEquals("Walking", mapping.clip(CLIP_WALK));
        assertEquals("Running", mapping.clip(CLIP_RUN));
        assertEquals("Attack1", mapping.clip(CLIP_ATTACK));
        assertEquals("Block_Idle", mapping.clip(CLIP_BLOCK));
        assertEquals("Parry", mapping.clip(CLIP_PARRY));
        assertTrue(mapping.hasRunClip());
        assertTrue(mapping.hasBlockClip());
    }

    @Test
    void explicitOverrideWinsOverHeuristic() {
        AnimComposer composer = composerWith("Idle", "Combat_Stance");
        Properties props = new Properties();
        props.setProperty("clip.idle", "Combat_Stance");

        ClipMapping mapping = ClipMapping.resolve(composer, AnimationTuning.fromProperties(props));

        assertEquals("Combat_Stance", mapping.clip(CLIP_IDLE), "the explicit pin must win over 'Idle'");
    }

    @Test
    void overrideForMissingClipFallsBackToHeuristic() {
        AnimComposer composer = composerWith("Idle");
        Properties props = new Properties();
        props.setProperty("clip.idle", "Does_Not_Exist");

        ClipMapping mapping = ClipMapping.resolve(composer, AnimationTuning.fromProperties(props));

        assertEquals("Idle", mapping.clip(CLIP_IDLE), "bad pin must fall back to the heuristic");
    }

    @Test
    void runFallsBackToWalkClip() {
        AnimComposer composer = composerWith("Idle", "Walk");

        ClipMapping mapping = ClipMapping.resolve(composer, AnimationTuning.fromProperties(new Properties()));

        assertNull(mapping.clip(CLIP_RUN));
        assertFalse(mapping.hasRunClip());
        assertEquals("Walk", mapping.locomotionClip(LocomotionState.RUN), "RUN aliases the walk clip");
        assertEquals("Walk", mapping.locomotionClip(LocomotionState.WALK));
        assertEquals("Idle", mapping.locomotionClip(LocomotionState.IDLE));
    }

    @Test
    void tuningDefaultsMatchTheSpecTables() {
        AnimationTuning tuning = AnimationTuning.fromProperties(new Properties());

        assertEquals(0.25f, tuning.fadeDuration(LocomotionState.IDLE, LocomotionState.WALK), 1e-6f);
        assertEquals(0.25f, tuning.fadeDuration(LocomotionState.WALK, LocomotionState.IDLE), 1e-6f);
        assertEquals(0.15f, tuning.fadeDuration(LocomotionState.WALK, LocomotionState.RUN), 1e-6f);
        assertEquals(0.15f, tuning.fadeDuration(LocomotionState.RUN, LocomotionState.WALK), 1e-6f);
        assertEquals(0.30f, tuning.fadeDuration(LocomotionState.IDLE, LocomotionState.RUN), 1e-6f);
        assertEquals(0.30f, tuning.fadeDuration(LocomotionState.RUN, LocomotionState.IDLE), 1e-6f);
        assertEquals(0.20f, tuning.upperFadeIn(), 1e-6f);
        assertEquals(0.20f, tuning.upperFadeOut(), 1e-6f);
        assertEquals(0.5f, tuning.blockHoldPhase(), 1e-6f);
        assertEquals(1.75f, tuning.runWalkSpeed(), 1e-6f);

        // walk and run share the sync group; idle does not
        assertTrue(tuning.isSynced(LocomotionState.WALK, LocomotionState.RUN));
        assertFalse(tuning.isSynced(LocomotionState.IDLE, LocomotionState.WALK));
    }

    @Test
    void tuningPropertiesOverrideDefaults() {
        Properties props = new Properties();
        props.setProperty("fade.WALK->IDLE", "0.42");
        props.setProperty("upperFadeIn", "0.11");
        props.setProperty("clip.walk", "My_Walk");
        props.setProperty("mask.forceUpper", "SomeJoint, OtherJoint");

        AnimationTuning tuning = AnimationTuning.fromProperties(props);

        assertEquals(0.42f, tuning.fadeDuration(LocomotionState.WALK, LocomotionState.IDLE), 1e-6f);
        assertEquals(0.11f, tuning.upperFadeIn(), 1e-6f);
        assertEquals("My_Walk", tuning.clipOverride(CLIP_WALK));
        assertEquals(2, tuning.forceUpper().size());
        assertEquals(0, tuning.forceLower().size());
    }
}
