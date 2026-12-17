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

import com.jme3.anim.SkinningControl;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import ru.arifolth.anjrpg.models.anim.AnimationTuning;

import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shared mechanics of the model adapters: the attachment resolution
 * (per-model settings file over the family's built-in values) and the
 * bind itself. Concrete families only implement {@link #builtIn} and
 * {@link #matches}.
 */
public abstract class AbstractModelAdapter implements ModelAdapter {
    final private static Logger LOGGER = Logger.getLogger(AbstractModelAdapter.class.getName());

    @Override
    public final AttachmentSpec attachment(EquipmentSlot slot, String modelPath) {
        // the per-model file (same file that overrides the animation
        // settings) wins over the built-in values so offsets are tunable
        // without a recompile
        return attachment(slot, AnimationTuning.loadModelProperties(modelPath));
    }

    /**
     * Resolution with explicit overrides - the injection point of the unit
     * tests, the game itself goes through
     * {@link #attachment(EquipmentSlot, String)}.
     *
     * @param slot      the equipment slot
     * @param overrides per-model settings (may be null/empty)
     * @return the file spec, or the built-in spec, or null when the family
     *         carries no such item
     */
    public final AttachmentSpec attachment(EquipmentSlot slot, Properties overrides) {
        AttachmentSpec fromFile = AttachmentSpec.fromProperties(slot, overrides);
        if (fromFile != null) {
            return fromFile;
        }
        return builtIn(slot);
    }

    /**
     * @return the family's built-in attachment for the slot (the values
     *         tuned in TestGltfLoading), or null when the family carries
     *         no such item
     */
    protected abstract AttachmentSpec builtIn(EquipmentSlot slot);

    @Override
    public Node attach(SkinningControl skinningControl, EquipmentSlot slot, Spatial item, String modelPath) {
        AttachmentSpec spec = attachment(slot, modelPath);
        if (spec == null) {
            LOGGER.log(Level.WARNING, "Model adapter ''{0}'' has no {1} attachment - item not bound",
                    new Object[]{getName(), slot});
            return null;
        }
        return spec.bind(skinningControl, slot, item);
    }
}
