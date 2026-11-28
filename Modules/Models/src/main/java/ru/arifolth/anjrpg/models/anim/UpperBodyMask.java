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

import com.jme3.anim.AnimationMask;
import com.jme3.anim.Joint;

import java.util.Set;

/**
 * {@link AnimationMask} that admits exactly the joints of the classified
 * upper-body set. Used by the upper action layer of the
 * {@link AnimationChannelController} so that attack/parry/block clips -
 * which are authored full-body - only ever write the joints the configured
 * {@link UpperMaskMode} allows (default: the two arm chains). The spine
 * chain, neck/head, hips, root and legs return {@code false} and stay owned
 * by the locomotion layer, which keeps playing underneath the whole time.
 */
public final class UpperBodyMask implements AnimationMask {
    private final Set<String> upperJointNames;

    /**
     * @param upperJointNames the resolved upper-body joint names (not null)
     */
    public UpperBodyMask(Set<String> upperJointNames) {
        this.upperJointNames = upperJointNames;
    }

    @Override
    public boolean contains(Object target) {
        if (target instanceof Joint) {
            return upperJointNames.contains(((Joint) target).getName());
        }
        return target instanceof String && upperJointNames.contains(target);
    }
}
