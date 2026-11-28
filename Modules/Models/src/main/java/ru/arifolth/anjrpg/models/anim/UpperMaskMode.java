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

/**
 * Which joints the upper-body action layer (attack / parry / block) may
 * drive. Configured through the {@code upper.mask} key of
 * {@code assets/Anim/animation-tuning.properties}.
 *
 * <p>Combat clips are authored full-body (Meshy.ai exports contain spine,
 * neck and head tracks), but the torso and head should keep following the
 * current locomotion clip (idle / walk / run) during swings, parries and the
 * held guard: the head rides the shoulders naturally and never bows or turns
 * to a combat pose (or a held bind pose). {@link #ARMS} - the default - buys
 * exactly that by masking the upper layer down to the two arm chains.
 */
public enum UpperMaskMode {
    /**
     * Arm chains only (shoulder -> hand, fingers included). The spine
     * chain, neck and head keep following the locomotion clip during
     * combat actions. Recommended default.
     */
    ARMS,

    /**
     * Arm chains plus the spine chain (torso twist during swings), while
     * the neck and head still follow the locomotion clip.
     */
    ARMS_WITH_SPINE,

    /**
     * Legacy behaviour: the whole upper body including the neck/head chain,
     * so the combat clips' own head keys (or whatever the locomotion clip
     * writes underneath them) show through. Not recommended.
     */
    UPPER_BODY;

    /**
     * Parses a tuning value. Accepted (case-insensitive, surrounding
     * whitespace tolerated): {@code arms}, {@code arms+spine},
     * {@code upper}.
     *
     * @param raw the raw property value, or null
     * @return the mode, or null when the value is not recognized
     */
    public static UpperMaskMode parse(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim().toLowerCase();
        switch (value) {
            case "arms":
                return ARMS;
            case "arms+spine":
            case "arms + spine":
                return ARMS_WITH_SPINE;
            case "upper":
            case "legacy":
                return UPPER_BODY;
            default:
                return null;
        }
    }
}
