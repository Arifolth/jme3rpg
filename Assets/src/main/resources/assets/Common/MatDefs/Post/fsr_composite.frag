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

// Full-screen composite fragment shader for the FSR 1 upscaling chain
// (FSRCompositeFilter): a plain 1:1 copy of the display-resolution image
// produced by the chain (EASU -> RCAS -> film grain -> fog), drawn over
// the WHOLE screen by the filter's postFilter takeover.
//
// This is original engine-glue code, not a derivative of the AMD
// FidelityFX FSR shaders - hence the plain GPLv3 header above.
//
// jME3 uniform naming rules (see film_grain.frag for the in-repo
// documentation): MaterialParameters of the .j3md bind to GLSL uniforms
// named m_<Name>; unprefixed uniforms are never written by the engine.
//   MaterialParameters { Texture2D Texture }
uniform sampler2D m_Texture;  // display-resolution image fed by the filter chain

in vec2 texCoord;
out vec4 fragColor;

void main() {
    // Exact texel-center-aligned 1:1 copy: the quad's interpolated
    // texCoord equals (pixel + 0.5) / size at every output pixel, and the
    // input texture is the same size as the output, so this lands on
    // exact texel centers regardless of the sampler's filtering mode.
    fragColor = texture(m_Texture, texCoord);
}
