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

package ru.arifolth.anjrpg.filters;

import com.jme3.asset.AssetManager;
import com.jme3.post.filters.FogFilter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;

/**
 * The game's fog filter: the stock jME {@link FogFilter} extended with a
 * display-resolution render pass for the FSR 1 upscaling chain.
 *
 * <p>The weather appends the fog at RUNTIME, after the FSR chain (spec
 * section 6: fog must blend over the upscaled image, so it runs after
 * EASU/RCAS). While upscaling is active the filter therefore renders at
 * the DISPLAY resolution like the rest of the post-EASU chain (RCAS, film
 * grain) - but being a stock engine filter it would otherwise keep the
 * FPP-sized pass, which is the INTERNAL resolution: the fog pass would
 * downsample the upscaled image to the internal size, throwing away the
 * whole EASU upscale before the final composite stretches it back
 * (visible as a blurred, unsharpened picture whenever fog is active).
 * This subclass swaps in a display-resolution pass instead - exactly the
 * mechanism {@link FSRCASFilter}, {@link FSREASUFilter} and
 * {@link FilmGrainFilter} use (see {@link DisplayRenderPass}).</p>
 *
 * <p>While upscaling is active, {@code FilterManager.addFog()} inserts
 * this filter BEFORE the terminal {@link FSRCompositeFilter} (the FPP
 * only appends, so the composite is temporarily removed and re-added):
 * the fog composites over the upscaled image, and the composite's
 * material - which the present viewport renders full-screen - then
 * carries the FOGGED image. When upscaling is off the swap is inactive
 * ({@code DisplayRenderPass.isActive} returns false because the display
 * size equals the FPP size) and the filter behaves exactly like the
 * stock FogFilter.</p>
 */
public class DisplayResolutionFogFilter extends FogFilter {

    /**
     * Display resolution the fog renders at while FSR upscaling is active.
     * 0 = fall back to the viewport camera size (native rendering).
     */
    private int displayWidth, displayHeight;

    private final DisplayRenderPass displayRenderPass = new DisplayRenderPass("Fog display pass");

    public DisplayResolutionFogFilter() {
        super();
    }

    /**
     * The display resolution (the fog composites over the upscaled image,
     * so it must run at the output size). Called by the FilterManager when
     * FSR upscaling is enabled; safe to call before initialization and on
     * every display-resolution change.
     */
    public void setDisplayResolution(int width, int height) {
        this.displayWidth = width;
        this.displayHeight = height;
    }

    public int getDisplayWidth() {
        return displayWidth;
    }

    public int getDisplayHeight() {
        return displayHeight;
    }

    @Override
    protected void initFilter(AssetManager manager, RenderManager renderManager, ViewPort vp, int w, int h) {
        super.initFilter(manager, renderManager, vp, w, h);

        // While FSR upscaling is active, swap the FPP-sized (internal
        // resolution) default pass for a display-resolution one - the fog
        // runs after the EASU upscaler and must not downsample the
        // upscaled image. See DisplayRenderPass for the buffer lifecycle.
        int outW = displayWidth > 0 ? displayWidth : vp.getCamera().getWidth();
        int outH = displayHeight > 0 ? displayHeight : vp.getCamera().getHeight();
        if (displayRenderPass.isActive(w, h, outW, outH, processor.getDefaultPassTextureFormat())) {
            getRenderFrameBuffer().dispose();
            getRenderedTexture().getImage().dispose();
            setRenderFrameBuffer(displayRenderPass.getFrameBuffer());
            setRenderedTexture(displayRenderPass.getTexture());
        }
    }

    @Override
    protected void cleanUpFilter(com.jme3.renderer.Renderer r) {
        super.cleanUpFilter(r);
        // The base Filter.cleanup has already disposed the pair installed
        // in the default pass (the display-res pair when upscaling was
        // active); drop the reference so the next initialization recreates it.
        displayRenderPass.release();
    }
}
