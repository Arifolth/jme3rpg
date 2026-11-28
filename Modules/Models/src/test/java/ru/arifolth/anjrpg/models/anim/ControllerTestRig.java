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
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.TransformTrack;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_ATTACK;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_DEATH;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_IDLE;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_JUMP;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_PARRY;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_RUN;
import static ru.arifolth.anjrpg.models.anim.AnimationTuning.CLIP_WALK;

/**
 * Headless fixture for the controller tests: a synthetic Mixamo-like
 * armature plus an AnimComposer with knight-like clips. No GLB required.
 *
 * <p>The frame loop mirrors the real game: the controller update (from
 * simpleUpdate) runs before the composer update (from the scene graph) of
 * the same frame.
 */
public final class ControllerTestRig {
    public static final float DT = 1f / 60f;

    // knight-like clip names
    public static final String IDLE_CLIP = "Combat_Stance";
    public static final String WALK_CLIP = "Spear_Walk";
    public static final String RUN_CLIP = "Fast_Run";
    public static final String ATTACK_CLIP = "Right_Hand_Sword_Slash";
    public static final String PARRY_CLIP = "Sword_Parry_Backward_1";
    public static final String BLOCK_CLIP = "Shield_Guard";
    public static final String JUMP_CLIP = "Jump";
    public static final String DEATH_CLIP = "Dead";

    public final Armature armature;
    public final AnimComposer composer;
    public final AnimationChannelController controller;

    public final Joint hips;
    public final Joint spine;
    public final Joint neck;
    public final Joint head;
    public final Joint rightShoulder;
    public final Joint rightArm;
    public final Joint rightHand;
    public final Joint leftUpLeg;

    private final List<Joint> allJoints = new ArrayList<>();

    private ControllerTestRig(boolean withRunClip, Properties tuningProps) {
        hips = joint("mixamorig:Hips");
        spine = joint("mixamorig:Spine");
        Joint spine1 = joint("mixamorig:Spine1");
        neck = joint("mixamorig:Neck");
        head = joint("mixamorig:Head");
        Joint headTopEnd = joint("mixamorig:HeadTop_End");
        Joint leftShoulder = joint("mixamorig:LeftShoulder");
        Joint leftArm = joint("mixamorig:LeftArm");
        Joint leftForeArm = joint("mixamorig:LeftForeArm");
        Joint leftHand = joint("mixamorig:LeftHand");
        rightShoulder = joint("mixamorig:RightShoulder");
        rightArm = joint("mixamorig:RightArm");
        Joint rightForeArm = joint("mixamorig:RightForeArm");
        rightHand = joint("mixamorig:RightHand");
        leftUpLeg = joint("mixamorig:LeftUpLeg");
        Joint leftLeg = joint("mixamorig:LeftLeg");
        Joint leftFoot = joint("mixamorig:LeftFoot");
        Joint leftToe = joint("mixamorig:LeftToeBase");
        Joint rightUpLeg = joint("mixamorig:RightUpLeg");
        Joint rightLeg = joint("mixamorig:RightLeg");
        Joint rightFoot = joint("mixamorig:RightFoot");
        Joint rightToe = joint("mixamorig:RightToeBase");

        hips.addChild(spine);
        spine.addChild(spine1);
        spine1.addChild(neck);
        neck.addChild(head);
        head.addChild(headTopEnd);
        spine1.addChild(leftShoulder);
        leftShoulder.addChild(leftArm);
        leftArm.addChild(leftForeArm);
        leftForeArm.addChild(leftHand);
        spine1.addChild(rightShoulder);
        rightShoulder.addChild(rightArm);
        rightArm.addChild(rightForeArm);
        rightForeArm.addChild(rightHand);
        hips.addChild(leftUpLeg);
        leftUpLeg.addChild(leftLeg);
        leftLeg.addChild(leftFoot);
        leftFoot.addChild(leftToe);
        hips.addChild(rightUpLeg);
        rightUpLeg.addChild(rightLeg);
        rightLeg.addChild(rightFoot);
        rightFoot.addChild(rightToe);

        armature = new Armature(allJoints.toArray(new Joint[0]));

        composer = new AnimComposer();
        composer.addAnimClip(clip(IDLE_CLIP, 2.0f));
        composer.addAnimClip(clip(WALK_CLIP, 1.6f));
        if (withRunClip) {
            composer.addAnimClip(clip(RUN_CLIP, 1.2f));
        }
        composer.addAnimClip(clip(ATTACK_CLIP, 1.0f));
        composer.addAnimClip(clip(PARRY_CLIP, 1.0f));
        if (tuningProps.getProperty("clip.block", "").equals(BLOCK_CLIP)) {
            composer.addAnimClip(clip(BLOCK_CLIP, 1.2f));
        }
        composer.addAnimClip(clip(JUMP_CLIP, 0.8f));
        composer.addAnimClip(clip(DEATH_CLIP, 1.5f));

        AnimationTuning tuning = AnimationTuning.fromProperties(tuningProps);
        controller = AnimationChannelController.create(composer, armature, "knight", tuning);

        // start settled on idle, like the game does after model init
        controller.setLocomotion(LocomotionState.IDLE);
        stepSeconds(0.5f);
    }

    /**
     * @return a rig with a dedicated run clip and default-like (but fast)
     * fade times so tests need few frames
     */
    public static ControllerTestRig create() {
        return new ControllerTestRig(true, defaultProps());
    }

    /** Rig without a run clip: RUN must alias the walk clip. */
    public static ControllerTestRig createNoRunClip() {
        return new ControllerTestRig(false, new Properties());
    }

    /** Rig with fully custom tuning properties. */
    public static ControllerTestRig createWith(Properties props) {
        return new ControllerTestRig(true, props);
    }

    /**
     * Rig with a dedicated block clip mapped (clip.block=Shield_Guard): the
     * long-press guard must use it instead of seeking the parry clip.
     */
    public static ControllerTestRig createWithBlockClip() {
        Properties props = defaultProps();
        props.setProperty("clip.block", BLOCK_CLIP);
        return new ControllerTestRig(true, props);
    }

    /** Rig whose upper mask includes the spine chain (upper.mask=arms+spine). */
    public static ControllerTestRig createArmsWithSpine() {
        Properties props = defaultProps();
        props.setProperty("upper.mask", "arms+spine");
        return new ControllerTestRig(true, props);
    }

    /** Rig with the legacy whole-upper-body mask (upper.mask=upper). */
    public static ControllerTestRig createUpperBodyMask() {
        Properties props = defaultProps();
        props.setProperty("upper.mask", "upper");
        return new ControllerTestRig(true, props);
    }

    private static Properties defaultProps() {
        Properties props = new Properties();
        props.setProperty("upperFadeIn", "0.05");
        props.setProperty("upperFadeOut", "0.05");
        props.setProperty("fade.IDLE->WALK", "0.10");
        props.setProperty("fade.WALK->IDLE", "0.10");
        props.setProperty("fade.WALK->RUN", "0.10");
        props.setProperty("fade.RUN->WALK", "0.10");
        props.setProperty("fade.IDLE->RUN", "0.10");
        props.setProperty("fade.RUN->IDLE", "0.10");
        return props;
    }

    /**
     * Steps the rig for the given number of frames at 60 fps, running the
     * controller before the composer each frame (game order).
     */
    public void step(int frames) {
        for (int i = 0; i < frames; i++) {
            controller.update(DT);
            composer.update(DT);
        }
    }

    public void stepSeconds(float seconds) {
        step(Math.round(seconds / DT));
    }

    public String defaultAction() {
        return composer.getLayer(AnimComposer.DEFAULT_LAYER).getCurrentActionName();
    }

    public String blendAction() {
        return composer.getLayer(AnimationChannelController.LOCOMOTION_BLEND_LAYER).getCurrentActionName();
    }

    public String upperAction() {
        return composer.getLayer(AnimationChannelController.UPPER_LAYER).getCurrentActionName();
    }

    public double defaultTime() {
        return composer.getTime(AnimComposer.DEFAULT_LAYER);
    }

    public double blendTime() {
        return composer.getTime(AnimationChannelController.LOCOMOTION_BLEND_LAYER);
    }

    public double upperTime() {
        return composer.getTime(AnimationChannelController.UPPER_LAYER);
    }

    private Joint joint(String name) {
        Joint j = new Joint(name);
        allJoints.add(j);
        return j;
    }

    /**
     * Builds a clip with a two-keyframe track per rig joint. Each clip uses
     * a constant-in-time but clip- and joint-specific translation offset, so
     * a clip that writes a joint it should not (mask violation) is
     * detectable: the joint's local translation changes to that clip's
     * offset.
     */
    private AnimClip clip(String name, float length) {
        int magic = Math.abs(name.hashCode()) % 97 + 1;
        List<AnimTrack> tracks = new ArrayList<>();
        for (int i = 0; i < allJoints.size(); i++) {
            Joint target = allJoints.get(i);
            float[] times = {0f, length};
            float offset = 0.001f * magic + 0.0001f * i;
            Vector3f constant = new Vector3f(offset, 0f, 0f);
            Vector3f[] translations = {constant, constant.clone()};
            Quaternion[] rotations = {Quaternion.IDENTITY, Quaternion.IDENTITY.clone()};
            Vector3f[] scales = {Vector3f.UNIT_XYZ, Vector3f.UNIT_XYZ.clone()};
            tracks.add(new TransformTrack(target, times, translations, rotations, scales));
        }
        AnimClip result = new AnimClip(name);
        result.setTracks(tracks.toArray(new AnimTrack[0]));
        return result;
    }

    /**
     * Resolves a clip name via the controller's mapping (so the tests use
     * the same names the controller resolved).
     */
    public String clip(String logical) {
        return controller.clips().clip(logical);
    }

    public String idleClip() {
        return clip(CLIP_IDLE);
    }

    public String walkClip() {
        return clip(CLIP_WALK);
    }

    public String runClip() {
        return clip(CLIP_RUN);
    }

    public String attackClip() {
        return clip(CLIP_ATTACK);
    }

    public String parryClip() {
        return clip(CLIP_PARRY);
    }

    public String blockClip() {
        return clip(AnimationTuning.CLIP_BLOCK);
    }

    public String jumpClipName() {
        return clip(CLIP_JUMP);
    }

    public String deathClipName() {
        return clip(CLIP_DEATH);
    }
}
