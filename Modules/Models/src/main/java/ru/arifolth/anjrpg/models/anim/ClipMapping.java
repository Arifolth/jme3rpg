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

import com.jme3.anim.AnimComposer;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import static ru.arifolth.anjrpg.models.anim.AnimationTuning.*;

/**
 * Maps logical animation slots (idle / walk / run / attack / block / parry /
 * jump / death) to the concrete clip names of a loaded model (spec section
 * 3.3). Meshy.ai clip names are not stable across exports, so the resolution
 * order per slot is:
 *
 * <ol>
 * <li>explicit {@code clip.<slot>} override from the tuning properties,</li>
 * <li>heuristic pattern scan over the composer's clip names (aliases such as
 * Idle, Walking, Running, Attack1, Block_Idle, Parry resolve here),</li>
 * <li>null - the caller applies its documented fallback (e.g. RUN falls back
 * to the WALK clip at run speed, BLOCK falls back to freezing the parry
 * clip at its guard phase).</li>
 * </ol>
 *
 * The resolved table is logged at INFO so a human can verify it against the
 * rig; unmapped slots log a warning naming the heuristic that failed.
 */
public final class ClipMapping {
    private static final Logger LOGGER = Logger.getLogger(ClipMapping.class.getName());

    /**
     * The resolved table logs at INFO once per process; further characters
     * (NPCs) log at FINE to avoid spawn spam.
     */
    private static volatile boolean loggedOnce = false;

    private static final class Slot {
        final String logical;
        final Pattern pattern;

        Slot(String logical, String regex) {
            this.logical = logical;
            this.pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        }
    }

    /**
     * Slots in resolution priority: specific combat slots claim their clips
     * before the broad locomotion patterns can steal them (a "Block_Idle"
     * clip must not become the idle clip just because it contains "idle").
     * Each clip is claimed by at most one slot.
     */
    private static final Slot[] SLOTS = {
            new Slot(CLIP_PARRY, "parry"),
            new Slot(CLIP_BLOCK, "block|guard|shield"),
            new Slot(CLIP_ATTACK, "attack|slash|strike|swing|punch"),
            new Slot(CLIP_DEATH, "dead|death|die"),
            new Slot(CLIP_JUMP, "jump"),
            new Slot(CLIP_RUN, "run|sprint|jog"),
            new Slot(CLIP_WALK, "walk"),
            new Slot(CLIP_IDLE, "idle|stance"),
    };

    private final Map<String, String> resolved = new HashMap<>();

    private ClipMapping() {
    }

    /**
     * Resolves every logical slot against the clips available on the
     * composer. Slots are matched in priority order and each clip is claimed
     * by at most one slot. Slots that resolve to nothing are simply absent
     * from the result; the controller applies per-slot fallbacks and logs
     * them.
     *
     * @param composer the model's animation composer (not null)
     * @param tuning   the tuning configuration carrying the overrides
     * @return the mapping (never null)
     */
    public static ClipMapping resolve(AnimComposer composer, AnimationTuning tuning) {
        ClipMapping mapping = new ClipMapping();
        Set<String> clipNames = new TreeSet<>(composer.getAnimClipsNames());

        for (Slot slot : SLOTS) {
            String clip = tuning.clipOverride(slot.logical);
            if (clip != null) {
                if (composer.hasAnimClip(clip)) {
                    mapping.resolved.put(slot.logical, clip);
                    clipNames.remove(clip);
                    continue;
                }
                LOGGER.log(Level.WARNING, "Configured clip ''{0}'' for slot ''{1}'' not found on the model, falling back to heuristics",
                        new Object[]{clip, slot.logical});
            }
            String heuristic = null;
            for (String name : clipNames) {
                if (slot.pattern.matcher(name).find()) {
                    heuristic = name;
                    break;
                }
            }
            if (heuristic != null) {
                mapping.resolved.put(slot.logical, heuristic);
                clipNames.remove(heuristic); // claimed: no double booking
            } else {
                LOGGER.log(Level.WARNING, "No clip found for animation slot ''{0}'' (pattern ''{1}'') - documented fallbacks will apply",
                        new Object[]{slot.logical, slot.pattern.pattern()});
            }
        }

        LOGGER.log(loggedOnce ? Level.FINE : Level.INFO, "Clip mapping resolved: {0}", mapping.resolved);
        loggedOnce = true;
        return mapping;
    }

    /**
     * @param logical the logical slot (one of the CLIP_* constants)
     * @return the concrete clip name, or null when the slot is unmapped
     */
    public String clip(String logical) {
        return resolved.get(logical);
    }

    /**
     * Convenience: the locomotion clip for a state, with the RUN-fallback to
     * the walk clip already applied.
     *
     * @return the clip name or null when not even the fallback exists
     */
    public String locomotionClip(LocomotionState state) {
        switch (state) {
            case IDLE:
                return clip(CLIP_IDLE);
            case WALK:
                return clip(CLIP_WALK);
            case RUN:
                String run = clip(CLIP_RUN);
                return run != null ? run : clip(CLIP_WALK);
            default:
                return null;
        }
    }

    /**
     * @return true when a dedicated run clip is mapped (RUN does not alias WALK)
     */
    public boolean hasRunClip() {
        return clip(CLIP_RUN) != null;
    }

    /**
     * @return true when a dedicated block clip is mapped (BLOCK does not
     * freeze the parry clip)
     */
    public boolean hasBlockClip() {
        return clip(CLIP_BLOCK) != null;
    }

    Map<String, String> resolved() {
        return resolved;
    }
}
