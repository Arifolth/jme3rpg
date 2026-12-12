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

import com.jme3.terrain.geomipmap.TerrainQuad;

public interface TerrainManagerInterface {
    void initialize();

    /**
     * The distant mountains ring that surrounds the player (follows the
     * player like the sky, unreachable scenery), or null when distant
     * mountains are disabled.
     */
    TerrainQuad getMountains();

    /**
     * The distant foothills ring that surrounds the player between the
     * playfield edge and the mountains (follows the player like the sky,
     * unreachable scenery), or null when distant mountains are disabled.
     */
    TerrainQuad getFoothills();

    void update(float tpf);

    TerrainQuad getTerrain();

    int getRigidBodiesSize();

    FractalTerrainGridInterface getTerrainBuilder();
}
