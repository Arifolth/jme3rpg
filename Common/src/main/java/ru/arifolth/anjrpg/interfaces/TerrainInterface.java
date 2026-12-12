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

import com.jme3.scene.Node;
import com.jme3.terrain.geomipmap.TerrainQuad;

public interface TerrainInterface {
    TerrainQuad generateTerrain();

    /**
     * Generates the distant mountains: a huge TerrainQuad ring shaped by the
     * horizon heightmap texture (see Textures/Terrain/splat/horizon.png in
     * the Assets module). The ring is NOT part of the walkable world - it
     * moves with the player every frame (see #update()), exactly like the
     * sky and the clouds, so it can never be reached. Returns the built
     * ring, or null when the game runs without distant mountains.
     */
    TerrainQuad generateMountains();

    /**
     * Generates the distant foothills: the low green mid-ground ring that
     * closes the water gap between the playfield edge and the distant
     * mountains on the horseshoe's mountain arcs (the open sea arc stays
     * open). Follows the player like the ring (see #update()); built from
     * the foothills.png annulus (see Textures/Terrain/splat/foothills.png
     * in the Assets module). Returns the built quad, or null when the game
     * runs without distant mountains.
     */
    TerrainQuad generateFoothills();

    void update();

    int getRigidBodiesSize();

    default void initialize() {
        //NO OP
    }
}
