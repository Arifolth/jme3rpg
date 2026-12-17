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

import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The known model families: resolves the {@link ModelAdapter} of a
 * character from its model path (the player's knight body picks the knight
 * adapter, an NPC template with a skeleton-warrior body the skeleton
 * adapter). Unknown bodies fall back to the knight/Mixamo bindings, so a
 * new model degrades gracefully instead of spawning weaponless or
 * throwing - pin a new family by adding it to {@link #ADAPTERS} (or
 * overriding AnimatedCharacter#resolveModelAdapter).
 */
public final class ModelAdapters {
    final private static Logger LOGGER = Logger.getLogger(ModelAdapters.class.getName());

    /**
     * Families in match order - the knight is also the fallback for
     * unknown bodies, all Mixamo-rigged bodies share its joint layout.
     */
    private final static List<ModelAdapter> ADAPTERS = Arrays.asList(
            new StechhelmKnightAdapter(),
            new SkeletonWarriorAdapter());

    /** Fallback for models no adapter claims (the player's family). */
    public final static ModelAdapter DEFAULT_ADAPTER = ADAPTERS.get(0);

    private ModelAdapters() {
    }

    /**
     * @param modelPath the character model asset path (may be null)
     * @return the adapter claiming that model, or the default knight
     *         adapter (never null)
     */
    public static ModelAdapter forModel(String modelPath) {
        if (modelPath != null) {
            for (ModelAdapter adapter : ADAPTERS) {
                if (adapter.matches(modelPath)) {
                    return adapter;
                }
            }
            LOGGER.log(Level.WARNING,
                    "No model adapter matches ''{0}'' - binding equipment with the default (knight/Mixamo) offsets",
                    modelPath);
        }
        return DEFAULT_ADAPTER;
    }
}
