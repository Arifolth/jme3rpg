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

package ru.arifolth.anjrpg.interfaces;

/**
 * FSR 1 upscaling quality presets, expressed as a RATIO of the current
 * display resolution - never as absolute pixel sizes (see the FSR 1
 * upscaling specification, section 3.3: a fixed list of absolute internal
 * resolutions breaks whenever the game runs at a lower or equal resolution;
 * ratios adapt automatically to windowed mode, monitor changes and resizes).
 *
 * <p>The ratios follow AMD's FSR 1 quality tiers: Ultra Quality ~1.3x,
 * Quality ~1.5x, Balanced ~1.7x and Performance ~2x scaling per axis.
 * Because every preset is strictly below 1.0, the computed internal
 * resolution is always smaller than the display resolution and always stays
 * inside FSR 1's supported upscale range (up to 4x pixel count).</p>
 *
 * <p>Lives in Common so the Menu module (the settings UI), GameClient
 * (FilterManager) and the tests all share one source of truth.</p>
 */
public enum ResolutionPreset {
    ULTRA_QUALITY(0.77f, "Ultra Quality"),
    QUALITY(0.67f, "Quality"),
    BALANCED(0.59f, "Balanced"),
    PERFORMANCE(0.50f, "Performance");

    private final float ratio;
    private final String label;

    ResolutionPreset(float ratio, String label) {
        this.ratio = ratio;
        this.label = label;
    }

    /**
     * The internal-resolution ratio relative to the current display
     * resolution (e.g. 0.67 for Quality). Always in (0, 1).
     */
    public float getRatio() {
        return ratio;
    }

    /** Human-readable preset name for the settings UI. */
    public String getLabel() {
        return label;
    }

    /**
     * Internal render width for the given display width:
     * {@code round(displayWidth * ratio)}.
     */
    public int computeWidth(int displayWidth) {
        return Math.round(displayWidth * ratio);
    }

    /**
     * Internal render height for the given display height:
     * {@code round(displayHeight * ratio)}.
     */
    public int computeHeight(int displayHeight) {
        return Math.round(displayHeight * ratio);
    }

    /**
     * Strict validation per the specification (section 11.2, rule 3): the
     * computed internal resolution must be strictly smaller than the display
     * resolution on BOTH axes. Ratio presets satisfy this for every
     * practical display size; only degenerate resolutions (1-2 pixels) can
     * fail, in which case the caller must fall back or disable upscaling.
     */
    public boolean isValidFor(int displayWidth, int displayHeight) {
        if (displayWidth <= 0 || displayHeight <= 0) {
            return false;
        }
        int internalWidth = computeWidth(displayWidth);
        int internalHeight = computeHeight(displayHeight);
        return internalWidth > 0 && internalHeight > 0
                && internalWidth < displayWidth
                && internalHeight < displayHeight;
    }

    /**
     * UI helper, e.g. {@code "Quality - 2560x1440 -> 3840x2160"}
     * (section 5, step 6; ASCII-only so any UI font renders it). Falls back
     * to a "not available" note when the preset is invalid for the given
     * display size.
     */
    public String describe(int displayWidth, int displayHeight) {
        if (!isValidFor(displayWidth, displayHeight)) {
            return getLabel() + " - not available at " + displayWidth + "x" + displayHeight;
        }
        return getLabel() + " - " + computeWidth(displayWidth) + "x" + computeHeight(displayHeight)
                + " -> " + displayWidth + "x" + displayHeight;
    }

    /**
     * The smallest valid preset for the given display resolution (the
     * fallback tier of specification section 11.2, rule 3), or null when no
     * preset is valid at all (the caller must then disable upscaling).
     * Iterates from the lowest ratio up so the first hit is the cheapest.
     */
    public static ResolutionPreset smallestValidFor(int displayWidth, int displayHeight) {
        ResolutionPreset[] values = values();
        for (int i = values.length - 1; i >= 0; i--) {
            if (values[i].isValidFor(displayWidth, displayHeight)) {
                return values[i];
            }
        }
        return null;
    }

    /**
     * Parses a persisted preset name (section 11.2, rule 6), falling back to
     * the given default for unknown or missing values.
     */
    public static ResolutionPreset fromName(String name, ResolutionPreset fallback) {
        if (name != null) {
            for (ResolutionPreset preset : values()) {
                if (preset.name().equalsIgnoreCase(name.trim())) {
                    return preset;
                }
            }
        }
        return fallback;
    }

    /**
     * Parses a preset from its human-readable label (used by the settings
     * dropdown, whose model entries are labels), falling back to the given
     * default for unknown values.
     */
    public static ResolutionPreset fromLabel(String label, ResolutionPreset fallback) {
        if (label != null) {
            for (ResolutionPreset preset : values()) {
                if (preset.label.equalsIgnoreCase(label.trim())) {
                    return preset;
                }
            }
        }
        return fallback;
    }
}
