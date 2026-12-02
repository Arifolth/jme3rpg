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

package ru.arifolth.anjrpg.menu;

import com.jme3.system.AppSettings;
import com.simsilica.lemur.core.VersionedReference;
import ru.arifolth.anjrpg.interfaces.ResolutionPreset;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Dropdown for the FSR 1 upscaling quality preset (Advanced Video Settings).
 * The entries are the preset LABELS ("Ultra Quality", "Quality",
 * "Balanced", "Performance"); the selection is persisted by enum NAME
 * through SettingsUtils.writeUpscalingPreset. Presets are ratios of the
 * current display resolution, never absolute sizes - see
 * {@link ResolutionPreset}.
 *
 * <p>Modeled on {@link ViewDistanceDropDown}; adds a selection-change
 * callback so the panel can update its live computed-resolution label
 * (spec 11.2: the label updates when the preset or display resolution
 * changes).</p>
 */
public class UpscalingPresetDropDown extends Dropdown {

    private final VersionedReference<Set<Integer>> presetSelectionRef;
    private Runnable onSelectionChange;

    public UpscalingPresetDropDown() {
        // Extra reference next to the one the base Dropdown creates: ours
        // survives as a field so updateLogicalState can poll it and fire the
        // change callback.
        super();
        presetSelectionRef = listBox.getSelectionModel().createReference();
    }

    /** Callback fired whenever the user picks another preset. */
    public void setOnSelectionChange(Runnable onSelectionChange) {
        this.onSelectionChange = onSelectionChange;
    }

    @Override
    public void updateLogicalState(float tpf) {
        super.updateLogicalState(tpf);
        if (presetSelectionRef.update() && onSelectionChange != null) {
            onSelectionChange.run();
        }
    }

    /** The currently selected preset (default Quality for a missing selection). */
    public ResolutionPreset getSelectedPreset() {
        return ResolutionPreset.fromLabel(getSelectedValue(), ResolutionPreset.QUALITY);
    }

    @Override
    public String getSelectedValue() {
        Integer selectionItem = getSelectionModel().getSelection();
        if (null == selectionItem)
            selectionItem = getDefaultSelection(chosenElement.getText());
        return getModel().get(selectionItem);
    }

    @Override
    protected void initialize(AppSettings settings) {
        this.settings = settings;
        listBox.getModel().addAll(getPresets());

        setCurrentValue();

        // Select the persisted preset's entry up front. Without this the
        // first getSelectedValue() call would install the selection lazily
        // through getDefaultSelection() - a state mutation that the base
        // Dropdown must not misread as a user pick (the base class now
        // ignores selection changes made while the popup is closed, but an
        // explicit selection is still cleaner: getSelectedValue() then never
        // mutates the selection model).
        getDefaultSelection(SettingsUtils.readUpscalingPreset(settings).getLabel());
    }

    @Override
    protected void setCurrentValue() {
        chosenElement.setText(SettingsUtils.readUpscalingPreset(settings).getLabel());
    }

    private Collection<String> getPresets() {
        List<String> presets = new ArrayList<>();

        for (ResolutionPreset preset : ResolutionPreset.values()) {
            presets.add(preset.getLabel());
        }

        return presets;
    }
}
