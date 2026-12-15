#import "Common/ShaderLib/GLSLCompat.glsllib"
uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldMatrix;
uniform mat3 g_WorldNormalMatrix;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;

varying vec2 texCoord;
// world-space position and world-space normal: the fragment shader derives
// the aerial perspective (distance to camera) and the ground haze (world
// height vs. eye level) from the position, and shades by the sun with the
// normal. The normal matrix (inverse transpose of the world matrix) carries
// the rig's non-uniform scale (6:19:6 / 6:2:6) AND its yaw rotation (see
// Constants#DISTANT_MOUNTAINS_RING_YAW) automatically, so the lambert term
// keeps shading the slopes where they really face after the ring is rotated
varying vec3 vWorldPos;
varying vec3 vNormal;

#ifdef TRI_PLANAR_MAPPING
  varying vec4 vVertex;
  varying vec3 vLocalNormal;
#endif

void main(){
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
    texCoord = inTexCoord;

    vWorldPos = (g_WorldMatrix * vec4(inPosition, 1.0)).xyz;
    vNormal = g_WorldNormalMatrix * inNormal;

#ifdef TRI_PLANAR_MAPPING
    // tri-planar mapping stays fully in object space: the sampled texture
    // pattern must not swim when updateDistantMountains() translates the
    // rig every frame, so the blending weights use the object-space normal
    // of the same frame as the object-space coordinates below
    vVertex = vec4(inPosition, 0.0);
    vLocalNormal = inNormal;
#endif

}
