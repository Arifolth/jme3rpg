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

package ru.arifolth.anjrpg;

import com.jme3.light.LightProbe;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.control.AbstractControl;

/**
 * Keeps the global environment LightProbe centered on the spatial this
 * control is attached to (the player character node).
 *
 * A PBR material only receives image-based lighting while its geometry stays
 * INSIDE the probe's area of effect (a sphere of LIGHT_PROBE_RADIUS). The
 * world is procedurally generated and unbounded, so a statically placed
 * probe is left behind as soon as the player walks far enough, and every PBR
 * model (knight, NPCs, glTF props) turns black. Re-centering the probe every
 * frame solves this and has no visual side effects: the probe's environment
 * map is treated as infinitely distant (sky-style IBL), so its position only
 * decides WHICH objects pick it up, never HOW they are lit.
 *
 * Note that merely attaching the probe's j3o node under a moving parent does
 * nothing: a LightProbe is plain data on a light list, the engine never moves
 * it with the node it was loaded in. Only setPosition() moves it - and it
 * conveniently also re-centers the area of effect.
 */
public class LightProbeFollowControl extends AbstractControl {

    private final LightProbe probe;

    public LightProbeFollowControl(LightProbe probe) {
        this.probe = probe;
    }

    @Override
    protected void controlUpdate(float tpf) {
        // setPosition() also re-centers the probe's area of effect
        // (see LightProbe#setPosition) - the whole fix is this one call.
        probe.setPosition(spatial.getWorldTranslation());
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
        // no-op
    }
}
