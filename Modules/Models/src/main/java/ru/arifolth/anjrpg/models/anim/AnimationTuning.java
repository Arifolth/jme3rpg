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

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * All animation transition tunables in one place (spec section 3.7), loaded
 * from {@code assets/Anim/animation-tuning.properties} (project convention:
 * classpath properties file, cf. PropertiesReader). A designer can change a
 * fade time, a clip mapping or a mask override without touching code; every
 * missing key falls back to the defaults of the spec tables, and the resolved
 * values are logged at startup.
 *
 * <p>A per-model override file {@code assets/Anim/masks/<model>.properties}
 * is merged on top, per spec section 3.2.6: mask overrides (forceUpper /
 * forceLower), but also any OTHER tuning key of the global file (clip
 * mappings of that model, fades, upper.mask ...) and the equipment
 * attachment keys ({@code attach.*}, read by the model adapters) - so ONE
 * file per model carries all of its model-specific settings. See
 * {@link #loadModelProperties(String)}.
 */
public final class AnimationTuning {
    private static final Logger LOGGER = Logger.getLogger(AnimationTuning.class.getName());

    /** Classpath location of the global tuning file. */
    public static final String TUNING_RESOURCE = "assets/Anim/animation-tuning.properties";

    /** Classpath folder of the optional per-model mask override files. */
    public static final String MASK_RESOURCE_FOLDER = "assets/Anim/masks/";

    /** Cached global tuning: the file is read once per process. */
    private static volatile AnimationTuning cached;

    /** Cached per-model settings files (loadModelProperties), by model path. */
    private static final Map<String, Optional<Properties>> MODEL_PROPERTIES_CACHE = new ConcurrentHashMap<>();

    // Logical clip slots
    public static final String CLIP_IDLE = "idle";
    public static final String CLIP_WALK = "walk";
    public static final String CLIP_RUN = "run";
    public static final String CLIP_ATTACK = "attack";
    public static final String CLIP_BLOCK = "block";
    public static final String CLIP_PARRY = "parry";
    public static final String CLIP_JUMP = "jump";
    public static final String CLIP_DEATH = "death";

    private final Properties values = new Properties();

    private AnimationTuning() {
    }

    /**
     * Loads the tuning properties (cached after the first call). Missing
     * file or read error is not fatal: the built-in defaults apply and a
     * warning is logged once.
     *
     * @return the tuning (never null)
     */
    public static AnimationTuning load() {
        AnimationTuning result = cached;
        if (result != null) {
            return result;
        }
        synchronized (AnimationTuning.class) {
            if (cached == null) {
                AnimationTuning tuning = new AnimationTuning();
                tuning.load(TUNING_RESOURCE);
                cached = tuning;
            }
            return cached;
        }
    }

    private void load(String resource) {
        try (InputStream is = AnimationTuning.class.getClassLoader().getResourceAsStream(resource)) {
            if (is == null) {
                LOGGER.log(Level.WARNING, "Animation tuning file {0} not found on the classpath, using defaults", resource);
                return;
            }
            values.load(is);
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "Could not read " + resource + ", using defaults", e);
        }
    }

    /**
     * Creates a tuning from raw properties (same keys as the properties
     * file). Intended for tests and tools; the game itself uses
     * {@link #load()}.
     *
     * @param properties the raw values (not null)
     * @return the tuning
     */
    public static AnimationTuning fromProperties(Properties properties) {
        AnimationTuning tuning = new AnimationTuning();
        for (String name : properties.stringPropertyNames()) {
            tuning.values.setProperty(name, properties.getProperty(name));
        }
        return tuning;
    }

    /**
     * @return a copy of this tuning (model overrides applied to a copy never
     * leak into the shared cached instance)
     */
    public AnimationTuning copy() {
        AnimationTuning result = new AnimationTuning();
        result.values.putAll(this.values);
        return result;
    }

    /**
     * Loads the per-model settings file of a model: the first match of
     * {@code assets/Anim/masks/<name>.properties} for the model file name
     * (full base name, then shorter prefixes, then the individual words of
     * the name - see {@link #maskFileCandidates(String)}). The file carries
     * anything model-specific: animation overrides (mask.forceUpper,
     * clip.*, fades ...) merged over the global tuning by
     * {@link #applyModelOverrides(String)}, AND equipment attachment
     * settings ({@code attach.<slot>.joint / .translation /
     * .offsetRotation / .scale}) read by the model adapters.
     *
     * <p>Cached per model path. Returns null when no file matches - callers
     * fall back to their built-in values.
     *
     * @param modelPath the model asset path (may be null)
     * @return the model's properties or null
     */
    public static Properties loadModelProperties(String modelPath) {
        if (modelPath == null || modelPath.isEmpty()) {
            return null;
        }
        Optional<Properties> cached = MODEL_PROPERTIES_CACHE.get(modelPath);
        if (cached != null) {
            return cached.orElse(null);
        }
        Properties loaded = loadModelPropertiesUncached(modelPath);
        // negative lookups are cached too (Optional.empty) so unknown models
        // don't rescan the classpath on every character spawn
        MODEL_PROPERTIES_CACHE.put(modelPath, Optional.ofNullable(loaded));
        return loaded;
    }

    private static Properties loadModelPropertiesUncached(String modelPath) {
        for (String candidate : maskFileCandidates(modelPath)) {
            String resource = MASK_RESOURCE_FOLDER + candidate + ".properties";
            InputStream is = AnimationTuning.class.getClassLoader().getResourceAsStream(resource);
            if (is == null) {
                continue;
            }
            try (InputStream in = is) {
                Properties properties = new Properties();
                properties.load(in);
                LOGGER.log(Level.INFO, "Loaded per-model settings from {0}", resource);
                return properties;
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "Could not read " + resource, e);
                return null;
            }
        }
        return null;
    }

    /**
     * The per-model settings file candidates of a model name, most specific
     * first: the full base name (extension stripped), then progressively
     * shorter word prefixes ("Meshy_AI_stechhelm_knight_remesh_..._202" ->
     * ... -> "Meshy_AI_stechhelm_knight"), then the individual words - so
     * a short hand-written file like "knight.properties" or
     * "skeleton.properties" is found too.
     *
     * @param modelName the model file name or path (may be null)
     * @return the candidate base names, never null
     */
    public static List<String> maskFileCandidates(String modelName) {
        if (modelName == null || modelName.isEmpty()) {
            return Collections.emptyList();
        }
        String base = modelName;
        int slash = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (slash >= 0) {
            base = base.substring(slash + 1);
        }
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        List<String> candidates = new ArrayList<>();
        candidates.add(base);
        String[] words = base.split("[_\\-]");
        for (int take = words.length - 1; take >= 1; take--) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < take; i++) {
                if (i > 0) {
                    b.append('_');
                }
                b.append(words[i]);
            }
            if (!candidates.contains(b.toString())) {
                candidates.add(b.toString());
            }
        }
        for (String word : words) {
            if (!candidates.contains(word)) {
                candidates.add(word);
            }
        }
        return candidates;
    }

    /**
     * Merges a per-model settings file on top of the global values, if
     * such a file exists ({@code assets/Anim/masks/<modelName>.properties},
     * with or without the model file extension) - mask overrides and every
     * other tuning key the file carries (see {@link #loadModelProperties}).
     *
     * @param modelName the model file name (e.g. the GLB path or base name)
     */
    public void applyModelOverrides(String modelName) {
        if (modelName == null || modelName.isEmpty()) {
            return;
        }
        Properties overrides = loadModelProperties(modelName);
        if (overrides != null && !overrides.isEmpty()) {
            values.putAll(overrides);
        }
    }

    //
    // Crossfade durations
    //

    /**
     * Duration of a locomotion crossfade. Resolution order: exact
     * {@code fade.<FROM>-><TO>} key, then {@code fade.ANY->STOP} when the
     * target is IDLE (STOP == the idle state entered when movement ceases),
     * then the spec defaults.
     */
    public float fadeDuration(LocomotionState from, LocomotionState to) {
        String exact = "fade." + from.name() + "->" + to.name();
        String value = values.getProperty(exact);
        if (value != null) {
            return parseFloat(value, defaultFade(from, to), exact);
        }
        if (to == LocomotionState.IDLE) {
            String any = values.getProperty("fade.ANY->STOP");
            if (any != null) {
                return parseFloat(any, defaultFade(from, to), "fade.ANY->STOP");
            }
        }
        return defaultFade(from, to);
    }

    private static float defaultFade(LocomotionState from, LocomotionState to) {
        switch (from) {
            case IDLE:
                return to == LocomotionState.WALK ? 0.25f : 0.30f;   // -> RUN
            case WALK:
                return to == LocomotionState.IDLE ? 0.25f : 0.15f;   // -> RUN
            case RUN:
                return to == LocomotionState.IDLE ? 0.30f : 0.15f;   // -> WALK
            default:
                return 0.25f;
        }
    }

    //
    // Upper-layer fades
    //

    /**
     * @return upper action fade-in duration in seconds (default 0.20)
     */
    public float upperFadeIn() {
        return parseFloat(values.getProperty("upperFadeIn"), 0.20f, "upperFadeIn");
    }

    /**
     * @return upper action fade-out duration in seconds (default 0.20)
     */
    public float upperFadeOut() {
        return parseFloat(values.getProperty("upperFadeOut"), 0.20f, "upperFadeOut");
    }

    /**
     * Which joints the upper-body action layer (attack / parry / block) may
     * drive, key {@code upper.mask} (default {@code arms}): {@code arms} =
     * the two arm chains only, so the spine chain, neck and head keep
     * following the current locomotion clip during combat actions;
     * {@code arms+spine} adds the torso twist while the head still follows
     * locomotion; {@code upper} is the legacy whole upper body including the
     * neck/head chain (combat clips own the head - not recommended).
     */
    public UpperMaskMode upperMaskMode() {
        String raw = values.getProperty("upper.mask");
        UpperMaskMode mode = UpperMaskMode.parse(raw);
        if (mode == null) {
            if (raw != null && !raw.trim().isEmpty()) {
                LOGGER.log(Level.WARNING, "Bad value for upper.mask: ''{0}'' - using arms", raw);
            }
            return UpperMaskMode.ARMS;
        }
        return mode;
    }

    //
    // Block / run behaviour
    //

    /**
     * Phase (0..1) of the guard clip at which the held block freezes
     * (default 0.5). With a dedicated block clip it plays from its start
     * forward up to this phase; without one the parry clip seeks to this
     * phase - forward from an early cut, rewinding from its end after a
     * completed parry - and freezes there.
     */
    public float blockHoldPhase() {
        return clamp01(parseFloat(values.getProperty("blockHoldPhase"), 0.5f, "blockHoldPhase"));
    }

    /**
     * How long RMB must be held before the press counts as a block hold
     * instead of a parry, in seconds (default 0.20). Released earlier: the
     * parry one-shot simply plays to completion. Held longer: the parry is
     * cut at the threshold and the guard engages immediately - the block no
     * longer waits for the whole parry clip to finish.
     */
    public float blockLongPressThreshold() {
        return Math.max(0f, parseFloat(values.getProperty("block.longPressThreshold"), 0.20f,
                "block.longPressThreshold"));
    }

    /**
     * Speed applied to the WALK clip when RUN falls back to it because no
     * dedicated run clip is mapped (default 1.75, the legacy running cadence).
     */
    public float runWalkSpeed() {
        return parseFloat(values.getProperty("runWalkSpeed"), 1.75f, "runWalkSpeed");
    }

    /**
     * Speed of a mapped run clip (default 1.0 = authored cadence).
     */
    public float runClipSpeed() {
        return parseFloat(values.getProperty("runClipSpeed"), 1.0f, "runClipSpeed");
    }

    /**
     * Speed of the walk clip (default 1.0 = authored cadence).
     */
    public float walkClipSpeed() {
        return parseFloat(values.getProperty("walkClipSpeed"), 1.0f, "walkClipSpeed");
    }

    //
    // Sync groups (phase matching, spec 2.4.4)
    //

    /**
     * @return true when both locomotion states belong to the same sync group
     * (default group "locomotion": walk, run) and the incoming clip must be
     * phase-matched to the outgoing one.
     */
    public boolean isSynced(LocomotionState a, LocomotionState b) {
        if (a == b) {
            return false;
        }
        String group = values.getProperty("sync.locomotion", "walk,run");
        List<String> members = Arrays.asList(group.trim().toLowerCase().split("\\s*,\\s*"));
        return members.contains(a.name().toLowerCase()) && members.contains(b.name().toLowerCase());
    }

    //
    // Clip mapping + mask overrides
    //

    /**
     * Explicit clip override for a logical slot, or null when the ClipMapping
     * heuristics should apply.
     */
    public String clipOverride(String logical) {
        String value = values.getProperty("clip." + logical, "").trim();
        return value.isEmpty() ? null : value;
    }

    /**
     * @return joint names forced into the upper mask (may be empty, never null)
     */
    public List<String> forceUpper() {
        return nameList("mask.forceUpper");
    }

    /**
     * @return joint names forced into the lower mask (may be empty, never null)
     */
    public List<String> forceLower() {
        return nameList("mask.forceLower");
    }

    private List<String> nameList(String key) {
        String raw = values.getProperty(key, "").trim();
        if (raw.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        for (String name : raw.split("\\s*,\\s*")) {
            if (!name.isEmpty()) {
                result.add(name);
            }
        }
        return result;
    }

    private static float parseFloat(String raw, float fallback, String key) {
        if (raw == null) {
            return fallback;
        }
        try {
            return Float.parseFloat(raw.trim());
        } catch (NumberFormatException e) {
            LOGGER.log(Level.WARNING, "Bad number for {0}: ''{1}'' - using {2}", new Object[]{key, raw, fallback});
            return fallback;
        }
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
