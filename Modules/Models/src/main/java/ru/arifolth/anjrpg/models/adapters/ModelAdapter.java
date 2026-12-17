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

/**
 * Binds equipment (sword, shield, later scabbard / two-handed sword /
 * axe ...) to the rig of ONE model family. Humanoid bodies differ in
 * proportions and rig naming - long hands, taller stances, Mixamo or
 * custom joints - so each family carries its own binding data: which joint
 * an item hangs on and with which translation/rotation/scale (the values
 * tuned in the standalone TestGltfLoading experiments).
 *
 * <p>Character classes do not hardwire attachments any more: the
 * PlayerCharacter resolves the adapter of its knight model, a
 * NonPlayerCharacter the adapter of the body its NpcTemplate carries (and
 * either class can pin one by overriding
 * AnimatedCharacter#resolveModelAdapter, which is where the adapter is
 * looked up).
 *
 * <p>Resolution: {@link ModelAdapters#forModel(String)} picks the adapter
 * whose {@link #matches(String)} accepts the model path (knight ->
 * StechhelmKnightAdapter, skeleton warrior -> SkeletonWarriorAdapter, with
 * the knight/Mixamo adapter as the fallback for unknown bodies).
 */
public interface ModelAdapter {

    /**
     * @param modelPath the model asset path of the character (may be null)
     * @return true when this adapter carries the binding data of that model
     */
    boolean matches(String modelPath);

    /**
     * The binding data of one equipment slot for a concrete model.
     * Resolution order: the per-model settings file
     * {@code assets/Anim/masks/<model>.properties} ({@code attach.<slot>.*}
     * keys, so offsets are tunable without recompiling - the same file
     * that overrides the animation settings) over the adapter's built-in
     * values.
     *
     * @param slot      the equipment slot
     * @param modelPath the concrete model path (families share an adapter
     *                  but a specific body may carry its own file)
     * @return the spec or null when the family carries no such item
     */
    AttachmentSpec attachment(EquipmentSlot slot, String modelPath);

    /**
     * Loads the item model, builds the offset node (joint child, see
     * {@link AttachmentSpec#bind}) and hangs it on the joint - one call
     * replaces the per-model attach code that used to live in
     * AnimatedCharacter/TestGltfLoading.
     *
     * @param skinningControl the character's skinning control
     * @param slot           the slot being bound
     * @param item           the freshly loaded item model
     * @param modelPath      the character model path (per-model settings
     *                       lookup)
     * @return the offset node hanging on the joint (null when the family
     *         has no such item or the model has no such joint)
     */
    Node attach(SkinningControl skinningControl, EquipmentSlot slot, Spatial item, String modelPath);

    /**
     * @return human readable family name (logs)
     */
    String getName();
}
