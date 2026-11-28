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

import ru.arifolth.anjrpg.models.anim.AnimationChannelController;

public class AnimConstants {
    // Animation clips of the knight GLB model (Mixamo rig, see
    // TestGltfLoading in the GameClient tests for the full clip list)
    public static final String ATTACK = "Right_Hand_Sword_Slash";
    public static final String BLOCK = "Sword_Parry_Backward_1";
    public static final String IDLE = "Idle_5";
    public static final String WALK = "Spear_Walk";
    public static final String JUMP = "Jump";
    public static final String DEATH = "Dead";

    // AnimComposer layers (see AnimationChannelController):
    // - Default: locomotion (idle/walk/run) + full-body one-shots (jump/death)
    // - LocomotionBlend: the incoming locomotion clip during a crossfade
    // - AttackLayer: upper-body actions (attack/block/parry), masked to the
    //   upper bones so full-body Meshy.ai clips cannot stomp locomotion.
    // The layer names double as the update order: the composer updates
    // layers in creation order, so the upper layer writes after both
    // locomotion layers and blends over the current locomotion pose.
    public static final String ATTACK_LAYER = AnimationChannelController.UPPER_LAYER;
    public static final String LOCOMOTION_BLEND_LAYER = AnimationChannelController.LOCOMOTION_BLEND_LAYER;

    // Mixamo rig joints used for weapon attachment
    public static final String RIGHT_HAND_JOINT = "mixamorig:RightHand";
    public static final String LEFT_FOREARM_JOINT = "mixamorig:LeftForeArm";

    private AnimConstants() {
    }
}
