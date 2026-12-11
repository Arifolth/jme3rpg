#import "Common/ShaderLib/GLSLCompat.glsllib"
uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldMatrix;

attribute vec3 inPosition;
attribute vec3 inNormal;
attribute vec2 inTexCoord;

varying vec2 texCoord;
// world-space position and raw mesh normal: the fragment shader derives the
// aerial perspective (distance to camera) and the ground haze (world height
// vs. eye level) from the position, and shades by the sun with the normal
varying vec3 vWorldPos;
varying vec3 vNormal;

#ifdef TRI_PLANAR_MAPPING
  varying vec4 vVertex;
#endif

void main(){
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
    texCoord = inTexCoord;

    vWorldPos = (g_WorldMatrix * vec4(inPosition, 1.0)).xyz;
    vNormal = inNormal;

#ifdef TRI_PLANAR_MAPPING
    vVertex = vec4(inPosition, 0.0);
#endif

}
