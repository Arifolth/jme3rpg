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
 * The skeleton warrior family ({@code Models/Characters/skeleton/...} -
 * the second humanoid body, with the rusty kilij saber and the battered
 * shield). Same Mixamo joints as the knight but different proportions
 * (longer arms, other grip pose), so the tuned offsets differ - the exact
 * values of the modified TestGltfLoading copy for this model.
 *
 * <p>Live-tunable without a recompile in
 * {@code assets/Anim/masks/skeleton.properties} ({@code attach.*} keys).
 */
public class SkeletonWarriorAdapter extends AbstractModelAdapter {

    @Override
    public boolean matches(String modelPath) {
        return modelPath != null && modelPath.toLowerCase().contains("skeleton");
    }

    @Override
    protected AttachmentSpec builtIn(EquipmentSlot slot) {
        switch (slot) {
            case SWORD:
                // right hand: saber scaled to 0.5, grip deeper in the
                // hand, offset node swung around Z so the blade hangs down
                // and outward along the side
                return new AttachmentSpec(
                        AnimConstants.RIGHT_HAND_JOINT,
                        new Vector3f(-0.125f, 0.36f, 0.0165f),
                        0.25f, 0.035f, -1.8f,
                        new Vector3f(0.5f, 0.5f, 0.5f));
            case SHIELD:
                // left forearm: upright with a quarter turn and an inward
                // twist to lie flat on the slimmer bones
                return new AttachmentSpec(
                        AnimConstants.LEFT_FOREARM_JOINT,
                        new Vector3f(-0.05f, -0.175f, 0.115f),
                        -FastMath.PI, -FastMath.QUARTER_PI, -0.355f,
                        new Vector3f(0.4f, 0.45f, 0.4f));
            default:
                return null;
        }
    }

    @Override
    public String getName() {
        return "skeleton warrior";
    }
}
