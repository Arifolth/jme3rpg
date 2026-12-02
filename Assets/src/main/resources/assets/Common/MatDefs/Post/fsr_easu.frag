/*
This file is part of the FSR 1 (EASU) integration for ANJRpg.

This work is a derivative of AMD FidelityFX SDK FSR 1 shader code:
ffx_fsr1.h (FSR_EASU_F, 32-bit float path) from
https://github.com/GPUOpen-Effects/FidelityFX-FSR,
which is licensed under the MIT License (see below).

Port notes (deviations from the AMD reference, all mathematically equivalent):
 - The AMD reference computes the EASU constants (FsrEasuCon) on the CPU and
   packs them as bit-cast uint4 values. This port computes the identical
   constants from the InputSize/OutputSize uniforms directly in the shader,
   in plain floats.
 - The reference fetches the 12 input taps with 4 textureGather operations.
   textureGather requires GLSL 4.0, while this material targets GLSL 3.3
   (like fsr_cas.frag), so the taps are fetched with 12 plain texture()
   lookups at exact texel centers instead. Gather ordering is therefore not
   a concern.
 - APrxLoRcpF1 (bit-hack approximate reciprocal) is replaced by an exact
   1.0/x division, guarded against division by zero exactly like the
   reference's approximation (which returns 0 for 0). APrxLoRsqF1 is
   replaced by exact inversesqrt().
 - The deringing, direction analysis, kernel shaping and lanczos-like
   weights are ported verbatim from the reference.

Modifications and adaptations for jMonkeyEngine 3 compatibility by Alexander Nilov, 2026.
Licensed under the GNU GPLv3 License.

The GPLv3 license applies to modifications and additions made by Alexander Nilov.
The original code remains under the MIT License.
*/

/*
This file is part of the FidelityFX SDK.

Copyright (C) 2024 Advanced Micro Devices, Inc.

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
THE SOFTWARE.
*/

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


in vec2 texCoord;
out vec4 fragColor;

// jME3 uniform naming rules (see film_grain.frag for the in-repo
// documentation): MaterialParameters of the .j3md bind to GLSL uniforms
// named m_<Name>; unprefixed uniforms are never written by the engine.
//   MaterialParameters { Texture2D Texture; Vector2 InputSize; Vector2 OutputSize }
uniform sampler2D m_Texture;  // low-resolution scene texture fed by the filter chain
uniform vec2 m_InputSize;     // internal (low) render resolution, e.g. 2560x1440
uniform vec2 m_OutputSize;    // display (output) resolution, e.g. 3840x2160

precision highp float;

// Reference reciprocal: APrxLoRcpF1(x) returns ~0 for x == 0; an exact
// division must guard against 0/0 -> NaN the same way.
float rcp(float x) {
    return x > 0.0 ? 1.0 / x : 0.0;
}

// Fetch one input texel by its integer texel coordinate (top-left of the
// tap 'f' plus an integer offset), at the exact texel center so that the
// sampler filtering mode is irrelevant.
vec3 fetchTap(vec2 inputInvSize, vec2 t) {
    return texture(m_Texture, (t + vec2(0.5)) * inputInvSize).rgb;
}

//------------------------------------------------------------------------------------------------------------------------------
// Filtering for a given tap for the scalar.
// Ported verbatim from AMD ffx_fsr1.h, FsrEasuTapF.
void FsrEasuTapF(
 inout vec3 aC, // Accumulated color, with negative lobe.
 inout float aW, // Accumulated weight.
 vec2 off, // Pixel offset from resolve position to tap.
 vec2 dir, // Gradient direction.
 vec2 len, // Length.
 float lob, // Negative lobe strength.
 float clp, // Clipping point.
 vec3 c){ // Tap color.
  // Rotate offset by direction.
  vec2 v;
  v.x=(off.x*( dir.x))+(off.y*dir.y);
  v.y=(off.x*(-dir.y))+(off.y*dir.x);
  // Anisotropy.
  v*=len;
  // Compute distance^2.
  float d2=v.x*v.x+v.y*v.y;
  // Limit to the window as at corner, 2 taps can easily be outside.
  d2=min(d2,clp);
  // Approximation of lancos2 without sin() or rcp(), or sqrt() to get x.
  //  (25/16 * (2/5 * x^2 - 1)^2 - (25/16 - 1)) * (1/4 * x^2 - 1)^2
  //  |_______________________________________|   |_______________|
  //                   base                             window
  // The general form of the 'base' is,
  //  (a*(b*x^2-1)^2-(a-1))
  // Where 'a=1/(2*b-b^2)' and 'b' moves around the negative lobe.
  float wB=2.0/5.0*d2-1.0;
  float wA=lob*d2-1.0;
  wB*=wB;
  wA*=wA;
  wB=25.0/16.0*wB+(-(25.0/16.0-1.0));
  float w=wB*wA;
  // Do weighted average.
  aC+=c*w;aW+=w;}

//------------------------------------------------------------------------------------------------------------------------------
// Accumulate direction and length.
// Ported verbatim from AMD ffx_fsr1.h, FsrEasuSetF.
void FsrEasuSetF(
 inout vec2 dir,
 inout float len,
 vec2 pp,
 bool biS,bool biT,bool biU,bool biV,
 float lA,float lB,float lC,float lD,float lE){
  // Compute bilinear weight, branches factor out as predicates are compiler time immediates.
  //  s t
  //  u v
  float w = 0.0;
  if(biS)w=(1.0-pp.x)*(1.0-pp.y);
  if(biT)w=       pp.x *(1.0-pp.y);
  if(biU)w=(1.0-pp.x)*       pp.y ;
  if(biV)w=       pp.x *       pp.y ;
  // Direction is the '+' diff.
  //    a
  //  b c d
  //    e
  // Then takes magnitude from abs average of both sides of 'c'.
  // Length converts gradient reversal to 0, smoothly to non-reversal at 1, shaped, then adding horz and vert terms.
  float dc=lD-lC;
  float cb=lC-lB;
  float lenX=max(abs(dc),abs(cb));
  lenX=rcp(lenX);
  float dirX=lD-lB;
  dir.x+=dirX*w;
  lenX=clamp(abs(dirX)*lenX,0.0,1.0);
  lenX*=lenX;
  len+=lenX*w;
  // Repeat for the y axis.
  float ec=lE-lC;
  float ca=lC-lA;
  float lenY=max(abs(ec),abs(ca));
  lenY=rcp(lenY);
  float dirY=lE-lA;
  dir.y+=dirY*w;
  lenY=clamp(abs(dirY)*lenY,0.0,1.0);
  lenY*=lenY;
  len+=lenY*w;}

//------------------------------------------------------------------------------------------------------------------------------
// EASU: Edge Adaptive Spatial Upsampling.
// Ported from AMD ffx_fsr1.h, FsrEasuF (32-bit float path).
void FsrEasuF(
 out vec3 pix,
 vec2 ip, // Integer pixel position in output.
 vec2 inputViewportInPixels, // The rendered image resolution being upscaled.
 vec2 outputSizeInPixels){ // The display resolution.
//------------------------------------------------------------------------------------------------------------------------------
  // Constants equivalent to the reference FsrEasuCon (computed in plain
  // floats; the reference packs the same values into uint4 bit patterns).
  // Output integer position to a pixel position in viewport.
  vec2 con0XY=inputViewportInPixels/outputSizeInPixels;
  vec2 con0ZW=con0XY*0.5-0.5;
  // Viewport pixel position to normalized image space.
  vec2 inputInv=1.0/inputViewportInPixels;
//------------------------------------------------------------------------------------------------------------------------------
  // Get position of 'f'.
  vec2 pp=ip*con0XY+con0ZW;
  vec2 fp=floor(pp);
  pp-=fp;
//------------------------------------------------------------------------------------------------------------------------------
  // 12-tap kernel.
  //    b c
  //  e f g h
  //  i j k l
  //    n o
  // The reference gathers 4 texels at a time (p0..p3); this port fetches
  // each of the 12 taps directly at its texel center, relative to the
  // upper-left of 'f' (fp).
  vec3 b =fetchTap(inputInv,fp+vec2( 0.0,-1.0));
  vec3 c =fetchTap(inputInv,fp+vec2( 1.0,-1.0));
  vec3 e =fetchTap(inputInv,fp+vec2(-1.0, 0.0));
  vec3 f =fetchTap(inputInv,fp+vec2( 0.0, 0.0));
  vec3 g =fetchTap(inputInv,fp+vec2( 1.0, 0.0));
  vec3 h =fetchTap(inputInv,fp+vec2( 2.0, 0.0));
  vec3 i =fetchTap(inputInv,fp+vec2(-1.0, 1.0));
  vec3 j =fetchTap(inputInv,fp+vec2( 0.0, 1.0));
  vec3 k =fetchTap(inputInv,fp+vec2( 1.0, 1.0));
  vec3 l =fetchTap(inputInv,fp+vec2( 2.0, 1.0));
  vec3 n =fetchTap(inputInv,fp+vec2( 0.0, 2.0));
  vec3 o =fetchTap(inputInv,fp+vec2( 1.0, 2.0));
//------------------------------------------------------------------------------------------------------------------------------
  // Simplest multi-channel approximate luma possible (luma times 2, in 2 FMA/MAD).
  float bL=b.b*0.5+(b.r*0.5+b.g);
  float cL=c.b*0.5+(c.r*0.5+c.g);
  float eL=e.b*0.5+(e.r*0.5+e.g);
  float fL=f.b*0.5+(f.r*0.5+f.g);
  float gL=g.b*0.5+(g.r*0.5+g.g);
  float hL=h.b*0.5+(h.r*0.5+h.g);
  float iL=i.b*0.5+(i.r*0.5+i.g);
  float jL=j.b*0.5+(j.r*0.5+j.g);
  float kL=k.b*0.5+(k.r*0.5+k.g);
  float lL=l.b*0.5+(l.r*0.5+l.g);
  float nL=n.b*0.5+(n.r*0.5+n.g);
  float oL=o.b*0.5+(o.r*0.5+o.g);
//------------------------------------------------------------------------------------------------------------------------------
  // Accumulate for bilinear interpolation.
  vec2 dir=vec2(0.0);
  float len=0.0;
  FsrEasuSetF(dir,len,pp,true, false,false,false,bL,eL,fL,gL,jL);
  FsrEasuSetF(dir,len,pp,false,true ,false,false,cL,fL,gL,hL,kL);
  FsrEasuSetF(dir,len,pp,false,false,true ,false,fL,iL,jL,kL,nL);
  FsrEasuSetF(dir,len,pp,false,false,false,true ,gL,jL,kL,lL,oL);
//------------------------------------------------------------------------------------------------------------------------------
  // Normalize with approximation, and cleanup close to zero.
  vec2 dir2=dir*dir;
  float dirR=dir2.x+dir2.y;
  bool zro=dirR<(1.0/32768.0);
  dirR=inversesqrt(dirR);
  dirR=zro?1.0:dirR;
  dir.x=zro?1.0:dir.x;
  dir*=dirR;
  // Transform from {0 to 2} to {0 to 1} range, and shape with square.
  len=len*0.5;
  len*=len;
  // Stretch kernel {1.0 vert|horz, to sqrt(2.0) on diagonal}.
  float stretch=(dir.x*dir.x+dir.y*dir.y)*rcp(max(abs(dir.x),abs(dir.y)));
  // Anisotropic length after rotation,
  //  x := 1.0 lerp to 'stretch' on edges
  //  y := 1.0 lerp to 2x on edges
  vec2 len2=vec2(1.0+(stretch-1.0)*len,1.0-0.5*len);
  // Based on the amount of 'edge',
  // the window shifts from +/-{sqrt(2.0) to slightly beyond 2.0}.
  float lob=0.5+((1.0/4.0-0.04)-0.5)*len;
  // Set distance^2 clipping point to the end of the adjustable window.
  float clp=rcp(lob);
//------------------------------------------------------------------------------------------------------------------------------
  // Accumulation mixed with min/max of 4 nearest.
  //    b c
  //  e f g h
  //  i j k l
  //    n o
  vec3 min4=min(min(min(f,g),j),k);
  vec3 max4=max(max(max(f,g),j),k);
  // Accumulation.
  vec3 aC=vec3(0.0);
  float aW=0.0;
  FsrEasuTapF(aC,aW,vec2( 0.0,-1.0)-pp,dir,len2,lob,clp,b);
  FsrEasuTapF(aC,aW,vec2( 1.0,-1.0)-pp,dir,len2,lob,clp,c);
  FsrEasuTapF(aC,aW,vec2(-1.0, 1.0)-pp,dir,len2,lob,clp,i);
  FsrEasuTapF(aC,aW,vec2( 0.0, 1.0)-pp,dir,len2,lob,clp,j);
  FsrEasuTapF(aC,aW,vec2( 0.0, 0.0)-pp,dir,len2,lob,clp,f);
  FsrEasuTapF(aC,aW,vec2(-1.0, 0.0)-pp,dir,len2,lob,clp,e);
  FsrEasuTapF(aC,aW,vec2( 1.0, 1.0)-pp,dir,len2,lob,clp,k);
  FsrEasuTapF(aC,aW,vec2( 2.0, 1.0)-pp,dir,len2,lob,clp,l);
  FsrEasuTapF(aC,aW,vec2( 2.0, 0.0)-pp,dir,len2,lob,clp,h);
  FsrEasuTapF(aC,aW,vec2( 1.0, 0.0)-pp,dir,len2,lob,clp,g);
  FsrEasuTapF(aC,aW,vec2( 1.0, 2.0)-pp,dir,len2,lob,clp,o);
  FsrEasuTapF(aC,aW,vec2( 0.0, 2.0)-pp,dir,len2,lob,clp,n);
//------------------------------------------------------------------------------------------------------------------------------
  // Normalize and dering.
  pix=min(max4,max(min4,aC*(1.0/aW)));}

void main() {
    // Integer output pixel position derived from the interpolated full-screen
    // quad texcoord (pixel-center aligned, matching the reference's
    // gl_FragCoord-based integer position but orientation-agnostic).
    vec2 ip = texCoord * m_OutputSize;
    vec3 color;
    FsrEasuF(color, ip, m_InputSize, m_OutputSize);
    fragColor = vec4(color, 1.0);
}
