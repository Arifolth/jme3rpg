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
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Bone classification on synthetic armatures (spec 4 step 9): the upper set
 * is the spine-root subtree minus leg subtrees, restricted by the
 * {@link UpperMaskMode}; hips/root/legs are lower and exclusively owned by
 * locomotion; force overrides apply after the heuristic and the mode.
 */
class BoneClassifierTest {

    /** Builds a Mixamo-like rig: hips -> spine chain + arms, hips -> legs. */
    private Joint[] mixamoRig(List<Joint> sink) {
        Joint hips = j("mixamorig:Hips", sink);
        Joint spine = j("mixamorig:Spine", sink);
        Joint spine1 = j("mixamorig:Spine1", sink);
        Joint neck = j("mixamorig:Neck", sink);
        Joint head = j("mixamorig:Head", sink);
        Joint lArm = j("mixamorig:LeftArm", sink);
        Joint lHand = j("mixamorig:LeftHand", sink);
        Joint rArm = j("mixamorig:RightArm", sink);
        Joint rHand = j("mixamorig:RightHand", sink);
        Joint lUpLeg = j("mixamorig:LeftUpLeg", sink);
        Joint lLeg = j("mixamorig:LeftLeg", sink);
        Joint lFoot = j("mixamorig:LeftFoot", sink);
        Joint lToe = j("mixamorig:LeftToeBase", sink);
        Joint rUpLeg = j("mixamorig:RightUpLeg", sink);
        Joint rLeg = j("mixamorig:RightLeg", sink);

        hips.addChild(spine);
        spine.addChild(spine1);
        spine1.addChild(neck);
        neck.addChild(head);
        spine1.addChild(lArm);
        lArm.addChild(lHand);
        spine1.addChild(rArm);
        rArm.addChild(rHand);
        hips.addChild(lUpLeg);
        lUpLeg.addChild(lLeg);
        lLeg.addChild(lFoot);
        lFoot.addChild(lToe);
        hips.addChild(rUpLeg);
        rUpLeg.addChild(rLeg);

        return sink.toArray(new Joint[0]);
    }

    private static Joint j(String name, List<Joint> sink) {
        Joint joint = new Joint(name);
        sink.add(joint);
        return joint;
    }

    @Test
    void mixamoRigClassifiesSpineArmsHeadAsUpper() {
        List<Joint> sink = new java.util.ArrayList<>();
        mixamoRig(sink);
        com.jme3.anim.Armature armature = new com.jme3.anim.Armature(sink.toArray(new Joint[0]));

        BoneClassifier result = BoneClassifier.classify(armature, null, null);

        // spine chain, neck/head and both arm chains are upper
        for (String name : Arrays.asList("mixamorig:Spine", "mixamorig:Spine1", "mixamorig:Neck",
                "mixamorig:Head", "mixamorig:LeftArm", "mixamorig:LeftHand",
                "mixamorig:RightArm", "mixamorig:RightHand")) {
            assertTrue(result.getUpperJoints().contains(name), name + " must be upper");
        }

        // hips and the whole leg chains are lower (spec 2.1 rule 4: hips and
        // root belong exclusively to locomotion)
        for (String name : Arrays.asList("mixamorig:Hips", "mixamorig:LeftUpLeg", "mixamorig:LeftLeg",
                "mixamorig:LeftFoot", "mixamorig:LeftToeBase", "mixamorig:RightUpLeg", "mixamorig:RightLeg")) {
            assertFalse(result.getUpperJoints().contains(name), name + " must NOT be upper");
            assertTrue(result.getLowerJoints().contains(name), name + " must be lower");
        }
    }

    @Test
    void exoticRigUsesWalkUpFallback() {
        // No spine/torso/chest name: the walk-up fallback must still find the
        // arms and exclude root/pelvis/legs.
        List<Joint> sink = new java.util.ArrayList<>();
        Joint root = j("root", sink);
        Joint pelvis = j("pelvis", sink);
        Joint chestBone = j("body_upper", sink);
        Joint armL = j("arm_L", sink);
        Joint handL = j("hand_L", sink);
        Joint legL = j("leg_L", sink);
        root.addChild(pelvis);
        pelvis.addChild(chestBone);
        chestBone.addChild(armL);
        armL.addChild(handL);
        pelvis.addChild(legL);
        com.jme3.anim.Armature armature = new com.jme3.anim.Armature(sink.toArray(new Joint[0]));

        BoneClassifier result = BoneClassifier.classify(armature, null, null);

        assertTrue(result.getUpperJoints().contains("arm_L"));
        assertTrue(result.getUpperJoints().contains("hand_L"));
        assertFalse(result.getUpperJoints().contains("root"));
        assertFalse(result.getUpperJoints().contains("pelvis"));
        assertFalse(result.getUpperJoints().contains("leg_L"));
    }

    @Test
    void forceOverridesAppliedAfterHeuristic() {
        List<Joint> sink = new java.util.ArrayList<>();
        mixamoRig(sink);
        com.jme3.anim.Armature armature = new com.jme3.anim.Armature(sink.toArray(new Joint[0]));

        // force a leg joint up and an arm joint down
        BoneClassifier result = BoneClassifier.classify(armature,
                java.util.Collections.singletonList("mixamorig:LeftLeg"),
                java.util.Collections.singletonList("mixamorig:LeftHand"));

        assertTrue(result.getUpperJoints().contains("mixamorig:LeftLeg"), "forced upper must win");
        assertFalse(result.getUpperJoints().contains("mixamorig:LeftHand"), "forced lower must win");
    }

    @Test
    void armsModeRestrictsTheUpperSetToTheArmChains() {
        List<Joint> sink = new java.util.ArrayList<>();
        mixamoRig(sink);
        com.jme3.anim.Armature armature = new com.jme3.anim.Armature(sink.toArray(new Joint[0]));

        BoneClassifier result = BoneClassifier.classify(armature, null, null, UpperMaskMode.ARMS);

        // the arm chains stay combat-owned
        for (String name : Arrays.asList("mixamorig:LeftArm", "mixamorig:LeftHand",
                "mixamorig:RightArm", "mixamorig:RightHand")) {
            assertTrue(result.getUpperJoints().contains(name), name + " must stay upper in arms mode");
        }

        // spine chain and neck/head are handed back to the locomotion layer
        for (String name : Arrays.asList("mixamorig:Spine", "mixamorig:Spine1",
                "mixamorig:Neck", "mixamorig:Head", "mixamorig:Hips", "mixamorig:LeftUpLeg")) {
            assertFalse(result.getUpperJoints().contains(name), name + " must leave the upper set in arms mode");
            assertTrue(result.getLowerJoints().contains(name), name + " must be locomotion-owned in arms mode");
        }
    }

    @Test
    void armsWithSpineModeKeepsTheSpineChainButNotTheHead() {
        List<Joint> sink = new java.util.ArrayList<>();
        mixamoRig(sink);
        com.jme3.anim.Armature armature = new com.jme3.anim.Armature(sink.toArray(new Joint[0]));

        BoneClassifier result = BoneClassifier.classify(armature, null, null, UpperMaskMode.ARMS_WITH_SPINE);

        for (String name : Arrays.asList("mixamorig:Spine", "mixamorig:Spine1",
                "mixamorig:LeftArm", "mixamorig:RightHand")) {
            assertTrue(result.getUpperJoints().contains(name), name + " must stay upper in arms+spine mode");
        }
        for (String name : Arrays.asList("mixamorig:Neck", "mixamorig:Head")) {
            assertFalse(result.getUpperJoints().contains(name), name + " must leave the upper set in arms+spine mode");
        }
    }

    @Test
    void modeOverridesStillApplyAfterTheHeuristic() {
        List<Joint> sink = new java.util.ArrayList<>();
        mixamoRig(sink);
        com.jme3.anim.Armature armature = new com.jme3.anim.Armature(sink.toArray(new Joint[0]));

        // forceUpper re-adds a spine joint even in arms mode; forceLower
        // still removes an arm joint
        BoneClassifier result = BoneClassifier.classify(armature,
                java.util.Collections.singletonList("mixamorig:Spine"),
                java.util.Collections.singletonList("mixamorig:LeftHand"),
                UpperMaskMode.ARMS);

        assertTrue(result.getUpperJoints().contains("mixamorig:Spine"), "forced upper must win over the mode");
        assertFalse(result.getUpperJoints().contains("mixamorig:LeftHand"), "forced lower must win over the mode");
    }

    @Test
    void upperMaskAdmitsOnlyUpperJoints() {
        List<Joint> sink = new java.util.ArrayList<>();
        mixamoRig(sink);
        com.jme3.anim.Armature armature = new com.jme3.anim.Armature(sink.toArray(new Joint[0]));
        BoneClassifier result = BoneClassifier.classify(armature, null, null);
        UpperBodyMask mask = new UpperBodyMask(result.getUpperJoints());

        for (Joint joint : armature.getJointList()) {
            assertEquals(result.getUpperJoints().contains(joint.getName()), mask.contains(joint),
                    "mask/joint mismatch for " + joint.getName());
        }
        // non-joint targets are never admitted
        assertFalse(mask.contains("mixamorig:Hips"));
        assertFalse(mask.contains(new Object()));
    }
}
