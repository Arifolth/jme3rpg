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

package ru.arifolth.anjrpg.models.adapters;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Per-model equipment binding (see the adapters): the registry picks the
 * family by model path (player knight / skeleton warrior / unknown ->
 * knight fallback), the built-in specs carry the values tuned in the two
 * TestGltfLoading variants, the per-model settings file overrides win, and
 * malformed file data falls back to the built-ins instead of breaking the
 * character spawn.
 */
class ModelAdapterTest {

    private static final String KNIGHT_MODEL =
            "Models/Characters/stechhelmkn/Meshy_AI_stechhelm_knight_remesh_20261123_animated_mixamo_All_animation_202.j3o";
    private static final String SKELETON_MODEL =
            "Models/Characters/skeleton/Meshy_AI_skeleton_warrior_remesh_10k_20261216_animate(1).j3o";
    private static final String UNKNOWN_MODEL = "Models/Characters/some_other_body.glb";

    //
    // Registry resolution
    //

    @Test
    void registryPicksTheKnightFamily() {
        ModelAdapter adapter = ModelAdapters.forModel(KNIGHT_MODEL);
        assertTrue(adapter instanceof StechhelmKnightAdapter, "knight model -> knight adapter");
        assertTrue(adapter.matches(KNIGHT_MODEL));
        assertTrue(ModelAdapters.forModel(null) == ModelAdapters.DEFAULT_ADAPTER);
    }

    @Test
    void registryPicksTheSkeletonFamily() {
        ModelAdapter adapter = ModelAdapters.forModel(SKELETON_MODEL);
        assertTrue(adapter instanceof SkeletonWarriorAdapter, "skeleton model -> skeleton adapter");
        assertTrue(adapter.matches(SKELETON_MODEL));
    }

    @Test
    void unknownModelFallsBackToTheKnightBindings() {
        ModelAdapter adapter = ModelAdapters.forModel(UNKNOWN_MODEL);
        assertTrue(adapter == ModelAdapters.DEFAULT_ADAPTER, "unknown -> knight/Mixamo fallback");
        // the fallback still binds sword + shield (never null: the
        // character would spawn unarmed otherwise)
        assertNotNull(adapter.attachment(EquipmentSlot.SWORD, "no/such/model.j3o"));
        assertNotNull(adapter.attachment(EquipmentSlot.SHIELD, "no/such/model.j3o"));
    }

    //
    // Built-in specs = the values tuned in TestGltfLoading (the legacy
    // hardwired ones of AnimatedCharacter)
    //

    @Test
    void knightSwordMatchesTheLegacyHardwiredValues() {
        StechhelmKnightAdapter knight = new StechhelmKnightAdapter();
        AttachmentSpec sword = knight.attachment(EquipmentSlot.SWORD, "unmatched/path.j3o");
        assertNotNull(sword);
        assertEquals("mixamorig:RightHand", sword.getJointName());
        assertEquals(new Vector3f(-0.060f, 0.34f, 0.0125f), sword.getItemTranslation());
        assertEquals(0f, sword.getRotationX(), 1e-6f);
        assertEquals(-0.75f, sword.getRotationY(), 1e-6f);
        assertEquals(-FastMath.HALF_PI, sword.getRotationZ(), 1e-6f);
        assertNull(sword.getItemScale(), "knight sword is not rescaled");
    }

    @Test
    void knightShieldMatchesTheLegacyHardwiredValues() {
        StechhelmKnightAdapter knight = new StechhelmKnightAdapter();
        AttachmentSpec shield = knight.attachment(EquipmentSlot.SHIELD, "unmatched/path.j3o");
        assertNotNull(shield);
        assertEquals("mixamorig:LeftForeArm", shield.getJointName());
        assertEquals(new Vector3f(-0.05f, -0.15f, 0.05f), shield.getItemTranslation());
        assertEquals(-FastMath.PI, shield.getRotationX(), 1e-6f);
        assertEquals(0f, shield.getRotationY(), 1e-6f);
        assertEquals(0f, shield.getRotationZ(), 1e-6f);
        assertEquals(new Vector3f(0.6f, 0.6f, 0.6f), shield.getItemScale());
    }

    @Test
    void skeletonSpecsMatchTheTunedTestGltfValues() {
        SkeletonWarriorAdapter skeleton = new SkeletonWarriorAdapter();
        AttachmentSpec sword = skeleton.attachment(EquipmentSlot.SWORD, "unmatched/path.j3o");
        assertNotNull(sword);
        assertEquals("mixamorig:RightHand", sword.getJointName());
        assertEquals(new Vector3f(-0.125f, 0.36f, 0.0165f), sword.getItemTranslation());
        assertEquals(0.25f, sword.getRotationX(), 1e-6f);
        assertEquals(0.035f, sword.getRotationY(), 1e-6f);
        assertEquals(-1.8f, sword.getRotationZ(), 1e-6f);
        assertEquals(new Vector3f(0.5f, 0.5f, 0.5f), sword.getItemScale());

        AttachmentSpec shield = skeleton.attachment(EquipmentSlot.SHIELD, "unmatched/path.j3o");
        assertNotNull(shield);
        assertEquals("mixamorig:LeftForeArm", shield.getJointName());
        assertEquals(new Vector3f(-0.05f, -0.175f, 0.115f), shield.getItemTranslation());
        assertEquals(-FastMath.PI, shield.getRotationX(), 1e-6f);
        assertEquals(-FastMath.QUARTER_PI, shield.getRotationY(), 1e-6f);
        assertEquals(-0.355f, shield.getRotationZ(), 1e-6f);
        assertEquals(new Vector3f(0.4f, 0.45f, 0.4f), shield.getItemScale());
    }

    @Test
    void futureSlotsAreSimplyUnbound() {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.SCABBARD, EquipmentSlot.TWO_HANDED_SWORD, EquipmentSlot.AXE}) {
            assertNull(new StechhelmKnightAdapter().attachment(slot, "unmatched/path.j3o"),
                    slot + " is not bound yet - documented, not an error");
            assertNull(new SkeletonWarriorAdapter().attachment(slot, "unmatched/path.j3o"));
        }
    }

    //
    // Per-model settings file: overrides win, bad data falls back
    //

    @Test
    void perModelFileOverridesTheBuiltIns() {
        StechhelmKnightAdapter knight = new StechhelmKnightAdapter();

        Properties overrides = new Properties();
        overrides.setProperty("attach.sword.joint", "mixamorig:RightHandMiddle1");
        overrides.setProperty("attach.sword.translation", "0.1, 0.2, 0.3");
        overrides.setProperty("attach.sword.offsetRotation", "1, 2, 3");
        overrides.setProperty("attach.sword.scale", "0.7");

        AttachmentSpec sword = knight.attachment(EquipmentSlot.SWORD, overrides);
        assertNotNull(sword);
        assertEquals("mixamorig:RightHandMiddle1", sword.getJointName());
        assertEquals(new Vector3f(0.1f, 0.2f, 0.3f), sword.getItemTranslation());
        assertEquals(1f, sword.getRotationX(), 1e-6f);
        assertEquals(2f, sword.getRotationY(), 1e-6f);
        assertEquals(3f, sword.getRotationZ(), 1e-6f);
        assertEquals(new Vector3f(0.7f, 0.7f, 0.7f), sword.getItemScale());

        // a slot the file says nothing about keeps the built-in
        AttachmentSpec shield = knight.attachment(EquipmentSlot.SHIELD, overrides);
        assertNotNull(shield);
        assertEquals("mixamorig:LeftForeArm", shield.getJointName());
    }

    @Test
    void perAxisScaleParsing() {
        Properties overrides = new Properties();
        overrides.setProperty("attach.shield.joint", "mixamorig:LeftForeArm");
        overrides.setProperty("attach.shield.translation", "-0.05, -0.175, 0.115");
        overrides.setProperty("attach.shield.offsetRotation", "-3.1415927, -0.7853982, -0.355");
        overrides.setProperty("attach.shield.scale", "0.4, 0.45, 0.4");

        AttachmentSpec shield = new SkeletonWarriorAdapter().attachment(EquipmentSlot.SHIELD, overrides);
        assertNotNull(shield);
        assertEquals(new Vector3f(0.4f, 0.45f, 0.4f), shield.getItemScale());
    }

    @Test
    void malformedFileDataFallsBackToTheBuiltIns() {
        StechhelmKnightAdapter knight = new StechhelmKnightAdapter();

        // translation is not a 3-vector -> the whole slot falls back
        Properties bad = new Properties();
        bad.setProperty("attach.sword.joint", "mixamorig:RightHand");
        bad.setProperty("attach.sword.translation", "junk");
        bad.setProperty("attach.sword.offsetRotation", "0, 0, 0");

        AttachmentSpec sword = knight.attachment(EquipmentSlot.SWORD, bad);
        assertNotNull(sword, "malformed data must not break the spawn");
        assertEquals("mixamorig:RightHand", sword.getJointName());
        assertEquals(new Vector3f(-0.060f, 0.34f, 0.0125f), sword.getItemTranslation(),
                "the adapter's built-in wins when the file is bad");

        // a joint-only entry (no translation/rotation) falls back too
        Properties partial = new Properties();
        partial.setProperty("attach.sword.joint", "mixamorig:RightHand");
        AttachmentSpec partialSword = knight.attachment(EquipmentSlot.SWORD, partial);
        assertNotNull(partialSword);
        assertEquals(new Vector3f(-0.060f, 0.34f, 0.0125f), partialSword.getItemTranslation());
    }

    @Test
    void emptyScaleMeansNoScaling() {
        Properties overrides = new Properties();
        overrides.setProperty("attach.sword.joint", "mixamorig:RightHand");
        overrides.setProperty("attach.sword.translation", "0, 0, 0");
        overrides.setProperty("attach.sword.offsetRotation", "0, 0, 0");
        overrides.setProperty("attach.sword.scale", "");

        AttachmentSpec sword = new StechhelmKnightAdapter().attachment(EquipmentSlot.SWORD, overrides);
        assertNotNull(sword);
        assertNull(sword.getItemScale());
    }

    //
    // Per-model settings file resolution (the same file the animation
    // overrides come from): the knight body finds knight.properties when
    // the Assets resources are on the classpath (they are at game
    // runtime, through the GameClient dependency; a bare Models-module
    // test run skips this) - an unknown body always finds nothing
    //

    @Test
    void perModelSettingsFileResolution() {
        Properties knightProps = AnimationTuningHolder.load(KNIGHT_MODEL);
        assumeTrue(knightProps != null, "Assets resources not on this classpath (bare Models test run)");
        assertEquals("mixamorig:RightHand", knightProps.getProperty("attach.sword.joint"),
                "knight.properties carries the knight attachment data");
        assertEquals("0.6", knightProps.getProperty("attach.shield.scale"));

        // and the attachment resolution through that real file equals the
        // tuned built-ins (file and built-ins are in sync)
        AttachmentSpec sword = new StechhelmKnightAdapter().attachment(EquipmentSlot.SWORD, KNIGHT_MODEL);
        assertNotNull(sword);
        assertEquals(new Vector3f(-0.060f, 0.34f, 0.0125f), sword.getItemTranslation());
        assertEquals(-FastMath.HALF_PI, sword.getRotationZ(), 1e-6f);

        assertNull(AnimationTuningHolder.load("no/such/model.glb"),
                "no per-model file for an unknown body");
    }

    /** Indirection so the test does not import the anim package twice. */
    private static final class AnimationTuningHolder {
        static Properties load(String modelPath) {
            return ru.arifolth.anjrpg.models.anim.AnimationTuning.loadModelProperties(modelPath);
        }
    }
}
