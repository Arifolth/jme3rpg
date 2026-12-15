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

package ru.arifolth.terrain;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Vector3f;
import com.jme3.terrain.geomipmap.TerrainPatch;
import com.jme3.terrain.geomipmap.UpdatedTerrainPatch;
import com.jme3.terrain.geomipmap.lodcalc.DistanceLodCalculator;

import java.io.IOException;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * LOD calculator for the two player-following distant scenery quads (the
 * mountains ring and the foothills annulus, see
 * FractalTerrainGrid#generateMountains / #generateFoothills).
 *
 * It keeps DistanceLodCalculator's pure distance ladder as its backbone -
 * cheap, thread-safe (it only reads the cached transforms the engine
 * refreshes before each LOD task) and, with the right multiplier, a
 * one-to-one match of the distance-to-LOD mapping the ring was tuned and
 * verified with - and adds two content rules that collapse patches that can
 * never be seen, which a distance-only metric cannot express:
 *
 * 1) <b>flat patches</b> (height range below ~half a local unit): a flat
 *    patch is geometrically a plane, so its mesh is pixel-identical at the
 *    coarsest LOD - normals and per-fragment tri-planar texturing do not
 *    depend on vertex density. The ring's and the annulus' huge underwater
 *    interiors, their zero aprons and every calm shoulder drop to the
 *    coarsest LOD allowed.
 *
 * 2) <b>patches that never emerge</b> (tallest point below the sea plane):
 *    with the ring at DISTANT_MOUNTAINS_HEIGHT_OFFSET and scaled by its Y
 *    scale, a patch whose tallest sample stays under
 *    DISTANT_MOUNTAINS_LOD_UNDERWATER_HEIGHT local units never breaks the
 *    WATER_LEVEL_HEIGHT surface and is dead geometry underwater.
 *
 * Both rules need nothing more than a min/max scan of the patch's own
 * heightmap block (done once per patch and cached - the blocks are immutable
 * after construction), so they give the content awareness that makes
 * PerspectiveLodCalculator attractive - flat terrain collapses to the
 * coarsest LOD, ragged ridges keep their detail - at none of its cost.
 *
 * The ladder itself is capped at maxAppliedLod levels above the coarsest
 * step, so far-away scenery never drops below the vertex spacing the
 * horizon's silhouette was approved with, no matter how deep the engine's
 * per-patch LOD ladder reaches.
 *
 * Why not the stock PerspectiveLodCalculator on these quads (researched
 * against the 3.10.0-stable sources): it needs per-patch LOD "entropies"
 * that are ray-cast against every vertex of every LOD level of every patch
 * (TerrainPatch#generateLodEntropies - "this calculation is slow"), which
 * for two 2049x2049 quads is tens of millions of ray casts computed lazily
 * on the shared single-thread TerrainExecutorService - the same thread that
 * also serves the playfield TerrainGrid's LOD updates, so the game would
 * stall its terrain LODs for minutes on startup. It is also blind to world
 * scale: both its patch-center offset and its entropies are computed in
 * local units, so on quads stretched to 6:19:6 and 6:2:6 its results are
 * biased, and it can never select LOD 0 at all. PerspectiveLodCalculator is
 * the right tool for a single, uniformly scaled terrain quad that is
 * walked on and whose entropies can be baked once up front; for horizon
 * scenery this calculator delivers the same screen-space outcome for
 * about forty fewer orders of patience.
 */
public class DistantTerrainLodCalculator extends DistanceLodCalculator {

    /** Height range (local units) under which a patch counts as flat. */
    public static final float FLAT_RELIEF = 0.5f;

    // tallest local height of a patch under which it can never emerge
    // (mutable for the JmeImporter read() path, see #read)
    private float underwaterHeightLocal;

    // coarsest LOD level (inclusive) the ladder may hand out; the engine's
    // own fallback level is the patch's maxLod, which for 257 patches goes
    // two levels below the horizon's approved silhouette spacing
    private int maxAppliedLod;

    // min/max of each patch's heightmap block, computed once; the map is
    // only ever touched from the TerrainExecutorService thread, which is
    // the only thread that runs calculateLod
    private final Map<TerrainPatch, float[]> patchExtents = new IdentityHashMap<>();

    /**
     * @param patchSize             size of one terrain patch in vertices,
     *                              e.g. Constants#DISTANT_TERRAIN_PATCH_SIZE
     * @param multiplier            distance ladder strength: the first LOD
     *                              step ends at patchSize*multiplier*(world
     *                              XZ scale) world units
     * @param underwaterHeightLocal tallest local height (in heightmap
     *                              units) that still stays below the sea
     *                              plane with this quad's Y scale and base
     *                              offset
     * @param maxAppliedLod         highest LOD level (inclusive) the
     *                              ladder may select; must be >= 1
     */
    public DistantTerrainLodCalculator(int patchSize, float multiplier,
                                       float underwaterHeightLocal, int maxAppliedLod) {
        super(patchSize, multiplier);
        this.underwaterHeightLocal = underwaterHeightLocal;
        this.maxAppliedLod = Math.max(1, maxAppliedLod);
    }

    @Override
    public boolean calculateLod(TerrainPatch terrainPatch, List<Vector3f> locations,
                                 HashMap<String, UpdatedTerrainPatch> updates) {
        if (locations == null || locations.isEmpty()) {
            return false; // no camera yet
        }

        int previousLod = terrainPatch.getLod();
        int newLod;

        if (isLodOff()) {
            // same contract as DistanceLodCalculator: LOD off means full
            // detail everywhere
            newLod = 0;
        } else {
            float[] extent = patchExtent(terrainPatch);
            int capLod = Math.min(terrainPatch.getMaxLod(), maxAppliedLod);

            if (extent[1] - extent[0] < FLAT_RELIEF || extent[1] < underwaterHeightLocal) {
                // flat as a board, or forever underwater: the coarsest
                // level allowed renders it identically (flat) or renders
                // nothing anyone can see (underwater)
                newLod = capLod;
            } else {
                // the stock distance ladder, just capped: first level i
                // whose threshold patchSize*multiplier*(i+1)*worldScaleX
                // passes the camera distance wins, the capped maxLod is
                // the fallback
                float distance = getCenterLocation(terrainPatch).distance(locations.get(0));
                newLod = capLod;
                for (int i = 0; i <= capLod; i++) {
                    if (distance < getLodDistanceThreshold() * (i + 1)
                            * terrainPatch.getWorldScaleCached().x) {
                        newLod = i;
                        break;
                    }
                }
            }
        }

        // record the decision exactly the way DistanceLodCalculator does
        boolean reIndexNeeded = newLod != previousLod;
        UpdatedTerrainPatch utp = updates.get(terrainPatch.getName());
        if (utp == null) {
            utp = new UpdatedTerrainPatch(terrainPatch);
            updates.put(utp.getName(), utp);
        }
        utp.setNewLod(newLod);
        utp.setPreviousLod(previousLod);

        return reIndexNeeded;
    }

    /**
     * Min/max of the patch's heightmap block, cached. The blocks are
     * immutable once the terrain is built, and calculateLod runs only on
     * the engine's single terrain executor thread, so no locking is
     * needed.
     */
    private float[] patchExtent(TerrainPatch terrainPatch) {
        return patchExtents.computeIfAbsent(terrainPatch, patch -> {
            float min = Float.MAX_VALUE;
            float max = -Float.MAX_VALUE;
            for (float v : patch.getHeightMap()) {
                min = Math.min(min, v);
                max = Math.max(max, v);
            }
            return new float[]{min, max};
        });
    }

    /**
     * Neighbouring patches of these quads can sit more than one LOD level
     * apart (a flat/underwater patch collapses straight to the cap while
     * its ragged neighbour keeps its ladder level), so the terrain must
     * stitch variable LOD differences - the same contract
     * PerspectiveLodCalculator runs under.
     */
    @Override
    public boolean usesVariableLod() {
        return true;
    }

    @Override
    public DistantTerrainLodCalculator clone() {
        return new DistantTerrainLodCalculator(
                getSize(), getLodMultiplier(), underwaterHeightLocal, maxAppliedLod);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(underwaterHeightLocal, "underwaterHeightLocal", 0f);
        oc.write(maxAppliedLod, "maxAppliedLod", 5);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        underwaterHeightLocal = ic.readFloat("underwaterHeightLocal", 0f);
        maxAppliedLod = ic.readInt("maxAppliedLod", 5);
    }
}
