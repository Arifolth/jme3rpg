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

import com.jme3.anim.Armature;
import com.jme3.anim.Joint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Data-driven classification of an armature's joints into an UPPER set
 * (per the configured {@link UpperMaskMode}: the arm chains, optionally the
 * spine chain, legacy the whole upper body) and a LOWER set (everything the
 * locomotion layer exclusively owns: root, hips/pelvis, both leg chains -
 * plus, in the arm modes, the spine chain and the neck/head chain), per the
 * animation layering spec section 3.2.
 *
 * <p>Hips and root are deliberately LOWER-body and exclusively owned by the
 * locomotion layer: upper-body clips authored full-body (Meshy.ai exports
 * contain hip and leg tracks) must never rotate or translate them. In the
 * default {@link UpperMaskMode#ARMS} mode the spine and neck/head chains are
 * locomotion-owned too, so the torso and head keep following the current
 * idle/walk/run clip during combat actions. Masking is applied by the
 * animation system at runtime - the loaded {@link com.jme3.anim.AnimClip}s
 * are never mutated.
 *
 * <p>Bone names differ per model, so nothing is hard-coded: the spine root is
 * located by name pattern (spine / spine_01 / spine1 / torso / chest, with a
 * walk-up fallback for exotic rigs), the upper set is its subtree minus leg
 * subtrees, the mode then strips the spine and/or head chains, and
 * {@code forceUpper}/{@code forceLower} override lists from the tuning
 * configuration are applied last.
 */
public final class BoneClassifier {
    private static final Logger LOGGER = Logger.getLogger(BoneClassifier.class.getName());

    /**
     * INFO logging happens once per process (the first character); further
     * characters (NPCs share the rig) log at FINE to avoid spawn spam.
     */
    private static volatile boolean loggedOnce = false;

    /**
     * Joint whose subtree roots the upper body. Names are compared after
     * trimming any namespace prefix (e.g. "mixamorig:").
     */
    private static final Pattern SPINE_ROOT = Pattern.compile("(?i)^(spine|spine1|spine2|spine_01|spine_02|torso|chest)$");

    /** Anything matching these (as a substring of the trimmed name) is a leg joint. */
    private static final Pattern LEG = Pattern.compile("(?i)(thigh|leg|shin|calf|foot|toe)");

    /** Lower-body roots: hips / pelvis / root. */
    private static final Pattern LOWER_ROOT = Pattern.compile("(?i)^(hips|pelvis|root)$");

    /** Spine-chain joint names (spine / spine_01 / chest / torso). */
    private static final Pattern SPINE_NAME = Pattern.compile("(?i)^(spine.*|chest.*|torso.*)$");

    /** Used by the walk-up fallback to find upper-body joints. */
    private static final Pattern UPPER_HINT = Pattern.compile("(?i)(head|neck|arm|hand|shoulder|clavicle)");

    private final Set<String> upperJoints = new LinkedHashSet<>();
    private final Set<String> lowerJoints = new LinkedHashSet<>();

    private BoneClassifier() {
    }

    /**
     * Classifies the given armature with the legacy whole-upper-body mask
     * (spine chain, arms, neck/head).
     *
     * @param armature    the model's armature (not null)
     * @param forceUpper  joint names forced into the upper set (may be null)
     * @param forceLower  joint names forced into the lower set (may be null)
     * @return the classification
     */
    public static BoneClassifier classify(Armature armature, List<String> forceUpper, List<String> forceLower) {
        return classify(armature, forceUpper, forceLower, UpperMaskMode.UPPER_BODY);
    }

    /**
     * Classifies the given armature.
     *
     * @param armature    the model's armature (not null)
     * @param forceUpper  joint names forced into the upper set (may be null)
     * @param forceLower  joint names forced into the lower set (may be null)
     * @param mode        which joints the upper layer may drive
     * @return the classification
     */
    public static BoneClassifier classify(Armature armature, List<String> forceUpper, List<String> forceLower,
                                          UpperMaskMode mode) {
        BoneClassifier result = new BoneClassifier();
        List<Joint> joints = armature.getJointList();

        Joint spineRoot = findSpineRoot(joints);

        Set<String> upper = new LinkedHashSet<>();
        if (spineRoot != null) {
            collectSubtree(spineRoot, upper);
        } else {
            // Fallback: seed from upper-hint joints, then walk each up to
            // (excluding) the hips/pelvis/root that owns it.
            for (Joint joint : joints) {
                if (UPPER_HINT.matcher(trim(joint.getName())).find()) {
                    Joint stop = walkUpToLowRoot(joint);
                    for (Joint j = joint; j != null && j != stop; j = j.getParent()) {
                        upper.add(j.getName());
                    }
                }
            }
        }

        // Strip leg subtrees (e.g. if a rig parents arms under a spine joint
        // that also parents legs, or the walk-up fallback over-collected).
        for (Joint joint : joints) {
            if (LEG.matcher(trim(joint.getName())).find()) {
                Set<String> legSubtree = new LinkedHashSet<>();
                collectSubtree(joint, legSubtree);
                upper.removeAll(legSubtree);
            }
        }

        // The mask mode then decides how much of the torso the combat layer
        // may drive. The head chain (neck -> head -> everything below) always
        // leaves the upper set except in the legacy mode, so the head keeps
        // following the locomotion clip; ARMS additionally hands the spine
        // chain back to locomotion.
        if (mode != UpperMaskMode.UPPER_BODY) {
            upper.removeAll(headChain(joints));
            if (mode == UpperMaskMode.ARMS) {
                for (Joint joint : joints) {
                    if (SPINE_NAME.matcher(trim(joint.getName())).matches()) {
                        upper.remove(joint.getName());
                    }
                }
            }
        }

        // Overrides come last and are flat: exactly the named joints move.
        if (forceUpper != null) {
            upper.addAll(forceUpper);
        }
        if (forceLower != null) {
            upper.removeAll(forceLower);
        }

        for (Joint joint : joints) {
            if (upper.contains(joint.getName())) {
                result.upperJoints.add(joint.getName());
            } else {
                result.lowerJoints.add(joint.getName());
            }
        }

        Level level = loggedOnce ? Level.FINE : Level.INFO;
        loggedOnce = true;
        LOGGER.log(level, "Bone classification (upper.mask=" + mode + "): upper=" + result.upperJoints.size()
                + " joints, lower=" + result.lowerJoints.size() + " joints (spineRoot="
                + (spineRoot != null ? spineRoot.getName() : "<walk-up fallback>") + ")");
        LOGGER.fine("Upper joints: " + result.upperJoints);
        LOGGER.fine("Lower joints: " + result.lowerJoints);

        return result;
    }

    /**
     * @return an unmodifiable view of the upper-body joint names
     */
    public Set<String> getUpperJoints() {
        return Collections.unmodifiableSet(upperJoints);
    }

    /**
     * @return an unmodifiable view of the lower-body joint names
     *         (root, hips/pelvis and both leg chains)
     */
    public Set<String> getLowerJoints() {
        return Collections.unmodifiableSet(lowerJoints);
    }

    private static Joint findSpineRoot(List<Joint> joints) {
        for (Joint joint : joints) {
            if (SPINE_ROOT.matcher(trim(joint.getName())).matches()) {
                return joint;
            }
        }
        return null;
    }

    /**
     * @return the names of the head chain: every topmost neck/head joint
     *         plus its whole subtree (so anything skinned to the head - the
     *         helmet - follows the head too)
     */
    static Set<String> headChain(List<Joint> joints) {
        Set<String> chain = new LinkedHashSet<>();
        for (Joint joint : joints) {
            if (isHeadChainRoot(joint)) {
                collectSubtree(joint, chain);
            }
        }
        return chain;
    }

    /** True for the topmost joint of a neck/head chain (not one nested in it). */
    private static boolean isHeadChainRoot(Joint joint) {
        if (!isHeadChainName(joint.getName())) {
            return false;
        }
        for (Joint parent = joint.getParent(); parent != null; parent = parent.getParent()) {
            if (isHeadChainName(parent.getName())) {
                return false; // a parent already starts the chain
            }
        }
        return true;
    }

    private static boolean isHeadChainName(String jointName) {
        String trimmed = trim(jointName).toLowerCase();
        return trimmed.startsWith("neck") || trimmed.startsWith("head");
    }

    /** Parent of {@code start} that matches hips/pelvis/root, or null. */
    private static Joint walkUpToLowRoot(Joint start) {
        for (Joint j = start.getParent(); j != null; j = j.getParent()) {
            if (LOWER_ROOT.matcher(trim(j.getName())).matches() || LEG.matcher(trim(j.getName())).find()) {
                return j;
            }
        }
        return null;
    }

    private static void collectSubtree(Joint root, Set<String> out) {
        out.add(root.getName());
        for (Joint child : root.getChildren()) {
            collectSubtree(child, out);
        }
    }

    /** Trims a namespace prefix such as "mixamorig:" from a joint name. */
    static String trim(String jointName) {
        if (jointName == null) {
            return "";
        }
        int colon = jointName.indexOf(':');
        return colon >= 0 ? jointName.substring(colon + 1) : jointName;
    }
}
