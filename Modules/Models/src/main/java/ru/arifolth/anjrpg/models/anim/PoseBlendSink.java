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

import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.anim.util.HasLocalTransform;
import com.jme3.math.Transform;

import java.util.Collection;
import java.util.Collections;

/**
 * Weight-carrying sink registered as the collectTransform delegate of every
 * {@link com.jme3.anim.tween.action.ClipAction} this controller plays.
 *
 * <p>jME 3.9.0-stable has no per-layer blend weight: {@code AnimLayer} runs
 * one action at a time and {@code ClipAction} applies its clip-time-driven
 * {@code transitionWeight}, which cannot be driven from outside. However,
 * when an action has a {@code collectTransformDelegate},
 * {@code ClipAction.interpolateTransformTrack()} passes the action's own
 * {@code weight} (settable via {@code BlendableAction.setWeight()}) to the
 * delegate instead, and {@code BlendableAction.interpolate()} skips its
 * built-in transition ramp (see the jME sources of
 * {@code BlendableAction#interpolate} and {@code ClipAction#interpolateTransformTrack}).
 *
 * <p>Registering one shared instance of this sink on an action therefore
 * hands the controller full, frame-accurate control over that action's blend
 * weight. That is the building block for both the locomotion crossfade
 * (incoming clip on a blend layer, weight 0 to 1) and the upper-body fade
 * in/out implemented by {@link AnimationChannelController}. It relies on the
 * documented layer update order: the composer updates layers in creation
 * order, so the incoming/upper layers write <i>after</i> the base layer and
 * blend from the pose the base layer wrote this very frame - an exact
 * crossfade with no pose-memory feedback.
 *
 * <p>This class never allocates in the per-frame path.
 */
final class PoseBlendSink extends BlendableAction {

    PoseBlendSink() {
        super();
    }

    /**
     * Never interpolated itself - it exists purely as a delegate target.
     */
    @Override
    public boolean interpolate(double t) {
        return true;
    }

    @Override
    protected void doInterpolate(double t) {
    }

    @Override
    public Collection<HasLocalTransform> getTargets() {
        return Collections.emptyList();
    }

    /**
     * Applies the given weight to a joint:
     * <ul>
     * <li>weight {@code >= 1}: exact clip pose (byte-for-byte identical to
     * jME's own no-delegate {@code ClipAction} path),</li>
     * <li>weight {@code <= 0}: joint untouched,</li>
     * <li>otherwise: first-order blend of the current joint transform toward
     * the sampled clip pose - the same semantics jME's own
     * {@code ClipAction}/{@code BlendAction} blending uses.</li>
     * </ul>
     * The passed-in sampled pose {@code t} is the terminal consumer
     * of this callback and is reused by the caller afterwards, so it is
     * applied in place - no allocation.
     */
    @Override
    public void collectTransform(HasLocalTransform target, Transform t, float weight, BlendableAction source) {
        if (weight >= 1f) {
            target.setLocalTransform(t);
        } else if (weight > 0f) {
            Transform tr = target.getLocalTransform();
            tr.interpolateTransforms(tr, t, weight);
            target.setLocalTransform(tr);
        }
    }
}
