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
import ru.arifolth.anjrpg.models.AnimConstants;

/**
 * The stechhelm knight family (the player's body and the REGULAR NPC,
 * {@code Models/Characters/stechhelmkn/...}). Bind data as tuned for this
 * model in the original TestGltfLoading - the exact values the game used
 * to hardwire for it in AnimatedCharacter (attachSword/attachShield).
 *
 * <p>Live-tunable without a recompile in
 * {@code assets/Anim/masks/knight.properties} ({@code attach.*} keys).
 */
public class StechhelmKnightAdapter extends AbstractModelAdapter {

    @Override
    public boolean matches(String modelPath) {
        return modelPath != null && modelPath.toLowerCase().contains("stechhelm");
    }

    @Override
    protected AttachmentSpec builtIn(EquipmentSlot slot) {
        switch (slot) {
            case SWORD:
                // right hand, blade along the hand: item slightly off the
                // joint, offset node quarter-turned around Y and Z
                return new AttachmentSpec(
                        AnimConstants.RIGHT_HAND_JOINT,
                        new Vector3f(-0.060f, 0.34f, 0.0125f),
                        0f, -0.75f, -FastMath.HALF_PI,
                        null);
            case SHIELD:
                // left forearm: upright, strapped flat along the arm
                return new AttachmentSpec(
                        AnimConstants.LEFT_FOREARM_JOINT,
                        new Vector3f(-0.05f, -0.15f, 0.05f),
                        -FastMath.PI, 0f, 0f,
                        new Vector3f(0.6f, 0.6f, 0.6f));
            default:
                return null;
        }
    }

    @Override
    public String getName() {
        return "stechhelm knight";
    }
}
