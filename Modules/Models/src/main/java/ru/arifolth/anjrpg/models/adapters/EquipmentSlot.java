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

/**
 * The equipment items a character model can carry bound to its rig, see
 * {@link ModelAdapter}. SWORD and SHIELD are live (the Mixamo knight and
 * the skeleton warrior of the current setup both carry them); the other
 * slots exist so that new item kinds (scabbard, two-handed sword, axe and
 * so on) plug in without touching the binding code - each model family
 * only has to provide an {@link AttachmentSpec} for the new slot.
 *
 * <p>The name doubles as the properties key in the per-model settings file
 * ({@code assets/Anim/masks/<model>.properties}): {@code attach.<name>.*}.
 * {@link #getOffsetNodeName()} keeps the legacy scene node names
 * ("SwordOffset"/"ShieldOffset") so dumps and debug tooling stay comparable
 * with the standalone TestGltfLoading experiments.
 */
public enum EquipmentSlot {
    SWORD("SwordOffset"),
    SHIELD("ShieldOffset"),
    SCABBARD("ScabbardOffset"),
    TWO_HANDED_SWORD("TwoHandedSwordOffset"),
    AXE("AxeOffset");

    private final String offsetNodeName;

    EquipmentSlot(String offsetNodeName) {
        this.offsetNodeName = offsetNodeName;
    }

    /**
     * @return the scene node name of the offset node this slot binds items
     *         with (child of the joint attachments node)
     */
    public String getOffsetNodeName() {
        return offsetNodeName;
    }
}
