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

import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;

/**
 * Package-private render-pass bookkeeping shared by the FSR 1 chain filters
 * ({@link FSREASUFilter}, {@link FSRCASFilter}, {@link FilmGrainFilter}).
 *
 * <p>When FSR 1 upscaling is active, the {@link com.jme3.post.FilterPostProcessor}
 * renders the scene and all pre-upscale filters into framebuffers sized at
 * the INTERNAL resolution. Filters positioned AFTER the EASU upscaler
 * (RCAS, and film grain when fog is active) must instead render at the
 * DISPLAY resolution. jME sizes a filter's default pass from the FPP
 * dimensions, so those filters swap their default-pass buffer/texture for a
 * display-resolution pair created here (via the protected
 * {@code Filter.setRenderFrameBuffer/setRenderedTexture} hooks, the one
 * legitimate per-filter escape hatch the engine offers).</p>
 *
 * <p>Lifecycle: {@link #isActive} is called from every
 * {@code Filter.initFilter} invocation (FPP initialization, every reshape
 * and every re-add). Buffers are created on demand and recreated when the
 * display resolution changes. {@link #release()} is called from
 * {@code Filter.cleanUpFilter} AFTER the base {@code Filter.cleanup} has
 * disposed the pair currently installed in the default pass, so the fields
 * are only nulled, never double-disposed.</p>
 */
final class DisplayRenderPass {
    private FrameBuffer frameBuffer;
    private Texture2D texture;
    private final String name;

    DisplayRenderPass(String name) {
        this.name = name;
    }

    FrameBuffer getFrameBuffer() {
        return frameBuffer;
    }

    Texture2D getTexture() {
        return texture;
    }

    /**
     * Ensures the display-resolution pass buffers exist when upscaling is
     * active (display size differs from the FPP pass size).
     *
     * @param fppWidth     the width passed by the FPP to initFilter (internal
     *                     resolution, or display resolution when upscaling is off)
     * @param fppHeight    the height passed by the FPP to initFilter
     * @param displayWidth the target display width
     * @param displayHeight the target display height
     * @param colorFormat  the FPP's default pass color format
     *                     ({@code processor.getDefaultPassTextureFormat()})
     * @return true when upscaling is active and the caller must install the
     *         display-res buffers into its default pass; false when the
     *         FPP-sized stock pass is already correct (native rendering)
     */
    boolean isActive(int fppWidth, int fppHeight, int displayWidth, int displayHeight, Image.Format colorFormat) {
        if (displayWidth <= 0 || displayHeight <= 0
                || (displayWidth == fppWidth && displayHeight == fppHeight)) {
            // Native path: the FPP already sized the stock default pass
            // correctly. Drop buffers left over from a different display
            // size so they do not leak.
            if (frameBuffer != null
                    && (frameBuffer.getWidth() != displayWidth || frameBuffer.getHeight() != displayHeight)) {
                dispose();
            }
            return false;
        }

        if (frameBuffer == null
                || frameBuffer.getWidth() != displayWidth
                || frameBuffer.getHeight() != displayHeight) {
            dispose();
            frameBuffer = new FrameBuffer(displayWidth, displayHeight, 1);
            texture = new Texture2D(displayWidth, displayHeight, colorFormat);
            frameBuffer.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth));
            frameBuffer.addColorTarget(FrameBufferTarget.newTarget(texture));
            frameBuffer.setName(name);
        }
        return true;
    }

    /** Disposes the managed buffers (dimension change / permanent teardown). */
    void dispose() {
        if (frameBuffer != null) {
            frameBuffer.dispose();
            frameBuffer = null;
        }
        if (texture != null) {
            texture.getImage().dispose();
            texture = null;
        }
    }

    /**
     * Called from {@code Filter.cleanUpFilter}: the base class has already
     * disposed the pair installed in the default pass, so only the
     * references are dropped; the next initialization recreates them.
     */
    void release() {
        frameBuffer = null;
        texture = null;
    }
}
