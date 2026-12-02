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
import com.jme3.material.Material;
import com.jme3.math.Vector2f;
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;

/**
 * FSR 1 EASU (Edge Adaptive Spatial Upsampling): the spatial upscaling stage
 * of AMD FidelityFX Super Resolution 1. Renders the low-resolution scene
 * produced by the FilterPostProcessor chain (everything before this filter:
 * SSAO, depth of field, translucent bucket, cartoon edge, bloom, tone map,
 * FXAA, gamma correction, light scattering and water) up to the display
 * resolution.
 *
 * <p>The RCAS sharpening stage is the existing {@link FSRCASFilter}, which
 * must be added IMMEDIATELY after this filter - no other filter may run in
 * between (FSR 1 pipeline requirement; RCAS expects an upscaled image as
 * input). Film grain stays last, after RCAS.</p>
 *
 * <p>Because this filter runs at the display resolution while the FPP
 * renders the scene at the internal resolution, it swaps its default render
 * pass for a display-resolution one (see {@link DisplayRenderPass}); the
 * FPP's render loop then resizes the filter camera to the pass size, which
 * is exactly what the full-screen upscaling pass needs.</p>
 *
 * <p>Shader: fsr_easu.frag, a GLSL 3.3 port of AMD's MIT-licensed FSR 1
 * EASU reference (see the license headers in the shader file). Based on AMD
 * FidelityFX FSR 1 technology; not endorsed by or affiliated with AMD.</p>
 */
public class FSREASUFilter extends Filter {
    /** Internal (low) render resolution; 0 = "use whatever the FPP passes" (native). */
    private int inputWidth, inputHeight;
    /** Display (output) resolution; 0 = fall back to the viewport camera size. */
    private int outputWidth, outputHeight;

    private final DisplayRenderPass displayRenderPass = new DisplayRenderPass("FSR EASU display pass");

    public FSREASUFilter() {
        super("FSR EASU Filter");
    }

    /**
     * Internal render resolution (the low-resolution size the scene is
     * rendered at, e.g. 2560x1440 for the Quality preset at 4K).
     */
    public void setInputSize(int width, int height) {
        this.inputWidth = width;
        this.inputHeight = height;
        if (material != null) {
            material.setVector2("InputSize", new Vector2f(Math.max(width, 1), Math.max(height, 1)));
        }
    }

    /**
     * Display resolution the image is upscaled to (e.g. 3840x2160).
     */
    public void setOutputSize(int width, int height) {
        this.outputWidth = width;
        this.outputHeight = height;
        if (material != null) {
            material.setVector2("OutputSize", new Vector2f(Math.max(width, 1), Math.max(height, 1)));
        }
    }

    public int getInputWidth() {
        return inputWidth;
    }

    public int getInputHeight() {
        return inputHeight;
    }

    public int getOutputWidth() {
        return outputWidth;
    }

    public int getOutputHeight() {
        return outputHeight;
    }

    @Override
    protected void initFilter(AssetManager assetManager,
                              RenderManager renderManager,
                              ViewPort vp,
                              int w, int h) {
        material = new Material(assetManager, "Common/MatDefs/Post/FSREASUFilter.j3md");

        Texture2D tex = processor.getFilterTexture();
        // Ensure proper HDR texture handling, as in FSRCASFilter. EASU only
        // samples exact texel centers, so the bilinear filtering mode is
        // irrelevant for correctness; clamp prevents edge bleed.
        tex.setWrap(Texture.WrapMode.Clamp);
        tex.setMagFilter(Texture.MagFilter.Bilinear);
        tex.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);

        material.setTexture("Texture", tex);
        material.setInt("NumSamples", tex.getImage().getMultiSamples());

        // Effective sizes. The constructor-time setters (called by
        // FilterManager, which tracks the display resolution) win; the
        // FPP pass size (w, h) is the fallback when upscaling is off, and
        // the viewport camera is the last resort for standalone use.
        int inW = inputWidth > 0 ? inputWidth : w;
        int inH = inputHeight > 0 ? inputHeight : h;
        int outW = outputWidth > 0 ? outputWidth : vp.getCamera().getWidth();
        int outH = outputHeight > 0 ? outputHeight : vp.getCamera().getHeight();

        material.setVector2("InputSize", new Vector2f(Math.max(inW, 1), Math.max(inH, 1)));
        material.setVector2("OutputSize", new Vector2f(Math.max(outW, 1), Math.max(outH, 1)));

        // EASU outputs at the DISPLAY resolution: replace the default pass
        // (created by the engine at the FPP/internal size) with the
        // display-resolution pass. The stock buffers of this init cycle
        // would leak otherwise.
        if (displayRenderPass.isActive(w, h, outW, outH, processor.getDefaultPassTextureFormat())) {
            getRenderFrameBuffer().dispose();
            getRenderedTexture().getImage().dispose();
            setRenderFrameBuffer(displayRenderPass.getFrameBuffer());
            setRenderedTexture(displayRenderPass.getTexture());
        }
    }

    @Override
    protected Material getMaterial() {
        return material;
    }

    @Override
    protected void cleanUpFilter(com.jme3.renderer.Renderer r) {
        // The base Filter.cleanup has already disposed the pair installed in
        // the default pass (the display-res pair when upscaling was active).
        displayRenderPass.release();
    }
}
