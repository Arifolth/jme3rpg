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
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;

/**
 * The terminal pass of the FSR 1 upscaling chain: a plain 1:1 copy whose
 * MATERIAL carries the final display-resolution image of the chain, and
 * whose fullscreen presentation is drawn by the FilterManager's PRESENT
 * viewport.
 *
 * <p><b>Why this filter exists.</b> While FSR upscaling is active, the
 * {@link com.jme3.post.FilterPostProcessor} of the main viewport renders
 * the scene and the whole filter chain at the INTERNAL resolution (the
 * engine derives that size from the camera's fractional viewport rect -
 * its built-in "multiView" support). The engine's own final pass for the
 * chain's last filter reuses the SAME fractional rect on a display-sized
 * camera, so the chain's output can only ever land in the internal-size
 * bottom-left sub-rectangle of the screen: the stock FPP has no code path
 * that stretches a small buffer to a bigger screen.</p>
 *
 * <p><b>How the image actually reaches the screen.</b> This filter is the
 * LAST filter of the main chain whenever upscaling is enabled. The FPP
 * feeds every scene-texture filter's material its input each frame, so
 * this filter's material ("Texture") always holds the final chain image -
 * the output of the runtime fog, film grain, RCAS or EASU, whichever ends
 * the effect chain. The FilterManager's dedicated PRESENT viewport (a
 * second main view rendering after the main one, before the GUI) draws a
 * single full-screen quad WITH EXACTLY THIS MATERIAL through a completely
 * ordinary scene render: no fractional rect, no multiView, no manual GL
 * state - the same code path that renders every non-upscaled jME scene.
 * Revision 3 replaced the earlier design (which drew the composite
 * manually from the FPP's {@code postFilter} hook) with this
 * stock-path presentation because the hook-based draw proved unreliable
 * on some GPU/driver stacks.</p>
 *
 * <p><b>Wiring contract.</b> The {@code FilterManager} adds this filter
 * to the end of the MAIN chain exactly while upscaling is enabled (the
 * runtime fog is inserted before it - see
 * {@code FilterManager.addFog()}), and the present viewport re-renders
 * {@link #getPresentMaterial()} full-screen every frame. The filter's own
 * regular FPP pass is never read by anyone - the FPP renders the last
 * filter straight to the output framebuffer - so the engine-allocated
 * pass pair is replaced with a negligible 1x1 dummy (a null pair would
 * break the engine's {@code Pass.cleanup()}).</p>
 *
 * <p>Shader: fsr_composite.vert/.frag - a full-screen NDC quad and an
 * exact texel-center-aligned 1:1 copy of the bound texture.</p>
 */
public class FSRCompositeFilter extends Filter {

    /**
     * The 1x1 dummy pair installed into the default pass (never rendered
     * into; exists only so the engine's unconditional Pass cleanup finds
     * valid objects). Owned here, recreated after each cleanup.
     */
    private FrameBuffer dummyFrameBuffer;
    private Texture2D dummyTexture;

    public FSRCompositeFilter() {
        super("FSR Composite Filter");
    }

    /**
     * The filter's material - the one the FPP keeps fed with the final
     * chain image every frame. The FilterManager's present viewport
     * renders a full-screen quad with exactly this material; null before
     * the first initialization.
     */
    public Material getPresentMaterial() {
        return material;
    }

    @Override
    protected void initFilter(AssetManager assetManager,
                              RenderManager renderManager,
                              ViewPort vp,
                              int w, int h) {
        material = new Material(assetManager, "Common/MatDefs/Post/FSRCompositeFilter.j3md");

        // Being the terminal filter, this filter's default pass is never
        // rendered into or read by anyone (the FPP renders the last filter
        // straight to the output framebuffer). The engine nevertheless
        // allocates the pass pair on every init cycle and requires a
        // non-null pair at cleanup, so dispose the freshly allocated stock
        // pair and install a 1x1 dummy instead.
        getRenderFrameBuffer().dispose();
        getRenderedTexture().getImage().dispose();
        if (dummyFrameBuffer == null) {
            dummyFrameBuffer = new FrameBuffer(1, 1, 1);
            dummyTexture = new Texture2D(1, 1, processor.getDefaultPassTextureFormat());
            dummyFrameBuffer.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth));
            dummyFrameBuffer.addColorTarget(FrameBufferTarget.newTarget(dummyTexture));
            dummyFrameBuffer.setName("FSR composite dummy pass");
        }
        setRenderFrameBuffer(dummyFrameBuffer);
        setRenderedTexture(dummyTexture);
    }

    @Override
    protected Material getMaterial() {
        return material;
    }

    @Override
    protected void cleanUpFilter(com.jme3.renderer.Renderer r) {
        // The base Filter.cleanup has already disposed the dummy pair
        // installed in the default pass; drop the references so the next
        // initialization recreates them.
        dummyFrameBuffer = null;
        dummyTexture = null;
    }
}
