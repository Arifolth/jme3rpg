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

import com.jme3.anim.Armature;
import com.jme3.anim.SkinningControl;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;

import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * How ONE item hangs on ONE model: the armature joint it is attached to,
 * and the local transforms of the attachment. Immutable value class, see
 * {@link ModelAdapter} for the per-model resolution.
 *
 * <p>The bind builds exactly the scene structure the knight experiments
 * settled on in TestGltfLoading (and that the game used to hardwire for the
 * knight only):
 *
 * <pre>
 *   joint attachments node (created by SkinningControl#getAttachmentsNode)
 *     +- offset node ("SwordOffset"/"ShieldOffset"/..., rotation below)
 *          +- item model (translation, optional scale, identity rotation)
 * </pre>
 *
 * so the offsets live inside the scaled model space and the weapons keep
 * their relative position/size when the model is fitted to the capsule
 * (see AnimatedCharacter#fitModelToCharacterCapsule).
 */
public final class AttachmentSpec {
    final private static Logger LOGGER = Logger.getLogger(AttachmentSpec.class.getName());

    /** Key prefix in the per-model settings file: {@code attach.<slot>.}. */
    final static String KEY_PREFIX = "attach.";

    private final String jointName;
    // local translation of the ITEM inside the offset node
    private final Vector3f itemTranslation;
    // XYZ Euler angles (radians) of the OFFSET node
    private final float rotationX;
    private final float rotationY;
    private final float rotationZ;
    // local scale of the ITEM (uniform or per-axis), null = no scaling
    private final Vector3f itemScale;

    /**
     * @param jointName      the armature joint the item hangs on (e.g.
     *                       {@code mixamorig:RightHand} for the sword)
     * @param itemTranslation translation of the item inside the offset node
     * @param rotationX      X angle (radians) of the offset node, Euler XYZ
     * @param rotationY      Y angle (radians) of the offset node
     * @param rotationZ      Z angle (radians) of the offset node
     * @param itemScale      item scale (null = leave the authored scale)
     */
    public AttachmentSpec(String jointName, Vector3f itemTranslation,
                           float rotationX, float rotationY, float rotationZ,
                           Vector3f itemScale) {
        this.jointName = jointName;
        this.itemTranslation = itemTranslation;
        this.rotationX = rotationX;
        this.rotationY = rotationY;
        this.rotationZ = rotationZ;
        this.itemScale = itemScale;
    }

    public String getJointName() {
        return jointName;
    }

    public Vector3f getItemTranslation() {
        return itemTranslation;
    }

    public float getRotationX() {
        return rotationX;
    }

    public float getRotationY() {
        return rotationY;
    }

    public float getRotationZ() {
        return rotationZ;
    }

    public Vector3f getItemScale() {
        return itemScale;
    }

    @Override
    public String toString() {
        return "joint=" + jointName
                + ", offsetRotation=[" + rotationX + ", " + rotationY + ", " + rotationZ + "]"
                + ", itemTranslation=" + itemTranslation
                + (itemScale == null ? "" : ", itemScale=" + itemScale);
    }

    /**
     * Builds and attaches the offset node for {@code item} on the joint of
     * the given skinning control: the same node structure the knight
     * experiments produced (see the class comment).
     *
     * @param skinningControl the character's skinning control
     * @param slot            the slot the item is bound for (names the
     *                        offset node)
     * @param item            the freshly loaded item model
     * @return the offset node hanging on the joint (or null when the model
     *         has no such joint)
     */
    public Node bind(SkinningControl skinningControl, EquipmentSlot slot, Spatial item) {
        if (skinningControl == null || item == null) {
            return null;
        }

        // getAttachmentsNode throws on an unknown joint - check the
        // armature first so a typo degrades into a warning instead of an
        // exception during character spawn
        Armature armature = skinningControl.getArmature();
        if (armature == null || armature.getJoint(jointName) == null) {
            LOGGER.log(Level.WARNING, "Armature has no joint ''{0}'' - {1} cannot be bound",
                    new Object[]{jointName, slot});
            return null;
        }

        Node jointNode = skinningControl.getAttachmentsNode(jointName);

        Node offset = new Node(slot.getOffsetNodeName());
        offset.setLocalRotation(new Quaternion().fromAngles(rotationX, rotationY, rotationZ));

        item.setLocalRotation(Quaternion.IDENTITY);
        item.setLocalTranslation(itemTranslation);
        if (itemScale != null) {
            item.setLocalScale(itemScale.clone());
        }
        offset.attachChild(item);

        jointNode.attachChild(offset);
        return offset;
    }

    /**
     * Parses an attachment spec from the per-model settings file
     * ({@code assets/Anim/masks/<model>.properties}), keys
     * {@code attach.<slot>.joint / .translation / .offsetRotation / .scale}
     * (scale optional, one uniform number or three per-axis numbers,
     * empty = none). Returns null when the file carries no complete
     * attachment for the slot, so the adapter falls back to its built-in
     * values; malformed values are logged and dropped the same way.
     *
     * @param slot       the slot to read
     * @param properties the per-model properties (may be null/empty)
     * @return the parsed spec or null
     */
    public static AttachmentSpec fromProperties(EquipmentSlot slot, Properties properties) {
        if (properties == null || properties.isEmpty()) {
            return null;
        }

        String prefix = KEY_PREFIX + slot.name().toLowerCase() + ".";
        String joint = trimmed(properties.getProperty(prefix + "joint"));
        if (joint == null) {
            // no attachment data at all for this slot in the file
            return null;
        }

        Vector3f translation = parseVector(prefix + "translation",
                properties.getProperty(prefix + "translation"));
        float[] rotation = parseAngles(prefix + "offsetRotation",
                properties.getProperty(prefix + "offsetRotation"));
        if (translation == null || rotation == null) {
            LOGGER.log(Level.WARNING,
                    "Incomplete attachment {0} (joint without translation/offsetRotation) - using the adapter built-ins",
                    slot);
            return null;
        }

        Vector3f scale = parseScale(prefix + "scale", properties.getProperty(prefix + "scale"));
        return new AttachmentSpec(joint, translation, rotation[0], rotation[1], rotation[2], scale);
    }

    private static String trimmed(String raw) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim();
        return t.isEmpty() ? null : t;
    }

    private static Vector3f parseVector(String key, String raw) {
        if (trimmed(raw) == null) {
            return null;
        }
        String[] parts = raw.trim().split("\\s*,\\s*");
        if (parts.length != 3) {
            LOGGER.log(Level.WARNING, "Bad value for {0}: ''{1}'' (expected x, y, z)", new Object[]{key, raw});
            return null;
        }
        try {
            return new Vector3f(
                    Float.parseFloat(parts[0]),
                    Float.parseFloat(parts[1]),
                    Float.parseFloat(parts[2]));
        } catch (NumberFormatException e) {
            LOGGER.log(Level.WARNING, "Bad number in {0}: ''{1}''", new Object[]{key, raw});
            return null;
        }
    }

    private static float[] parseAngles(String key, String raw) {
        Vector3f angles = parseVector(key, raw);
        return angles == null ? null : new float[]{angles.x, angles.y, angles.z};
    }

    private static Vector3f parseScale(String key, String raw) {
        if (trimmed(raw) == null) {
            return null;
        }
        String[] parts = raw.trim().split("\\s*,\\s*");
        try {
            if (parts.length == 1) {
                // uniform scale, e.g. "0.6"
                float v = Float.parseFloat(parts[0]);
                return new Vector3f(v, v, v);
            }
            if (parts.length == 3) {
                // per-axis scale, e.g. "0.4, 0.45, 0.4"
                return new Vector3f(
                        Float.parseFloat(parts[0]),
                        Float.parseFloat(parts[1]),
                        Float.parseFloat(parts[2]));
            }
        } catch (NumberFormatException e) {
            LOGGER.log(Level.WARNING, "Bad scale for {0}: ''{1}'' - no scaling", new Object[]{key, raw});
            return null;
        }
        LOGGER.log(Level.WARNING, "Bad scale for {0}: ''{1}'' (1 or 3 numbers) - no scaling", new Object[]{key, raw});
        return null;
    }
}
