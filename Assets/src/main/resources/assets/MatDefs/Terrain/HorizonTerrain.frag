#import "Common/ShaderLib/GLSLCompat.glsllib"
uniform sampler2D m_Alpha;
uniform sampler2D m_Tex1;
uniform sampler2D m_Tex2;
uniform sampler2D m_Tex3;
uniform float m_Tex1Scale;
uniform float m_Tex2Scale;
uniform float m_Tex3Scale;

// natural-look extensions
// Color parameters are bound by jME as Vector4 - a vec3 here
// silently fails and renders black
uniform vec4 m_HazeColor;
uniform float m_HazeStart;
uniform float m_HazeEnd;
uniform float m_HazeAmount;
uniform float m_BaseFadeOffset;
uniform float m_BaseFadeRange;
uniform vec3 m_LightDirection;
uniform float m_Ambient;
uniform float m_DayBrightness;

uniform vec3 g_CameraPosition;

varying vec2 texCoord;
varying vec3 vWorldPos;
// world-space normal (see HorizonTerrain.vert: the engine's normal matrix
// carries the rig's scale and yaw rotation)
varying vec3 vNormal;

#ifdef TRI_PLANAR_MAPPING
  varying vec4 vVertex;
  varying vec3 vLocalNormal;
#endif

void main(void)
{
    // get the alpha value at this 2D texture coord
    vec4 alpha = texture2D( m_Alpha, texCoord.xy );

#ifdef TRI_PLANAR_MAPPING
    // tri-planar texture bending factor for this fragment's object-space
    // normal (object space on purpose - same frame as the coordinates
    // below, so the pattern never swims when the rig moves with the player)
    vec3 blending = abs( vLocalNormal );
    blending = (blending - 0.2) * 0.7;
    blending = normalize(max(blending, 0.00001)); // Force weights to sum to 1.0
    float b = (blending.x + blending.y + blending.z);
    blending /= vec3(b, b, b);

    // texture coords
    vec4 coords = vVertex;

    vec4 col1 = texture2D( m_Tex1, coords.yz * m_Tex1Scale );
    vec4 col2 = texture2D( m_Tex1, coords.xz * m_Tex1Scale );
    vec4 col3 = texture2D( m_Tex1, coords.xy * m_Tex1Scale );
    vec4 tex1 = col1 * blending.x + col2 * blending.y + col3 * blending.z;

    col1 = texture2D( m_Tex2, coords.yz * m_Tex2Scale );
    col2 = texture2D( m_Tex2, coords.xz * m_Tex2Scale );
    col3 = texture2D( m_Tex2, coords.xy * m_Tex2Scale );
    vec4 tex2 = col1 * blending.x + col2 * blending.y + col3 * blending.z;

    col1 = texture2D( m_Tex3, coords.yz * m_Tex3Scale );
    col2 = texture2D( m_Tex3, coords.xz * m_Tex3Scale );
    col3 = texture2D( m_Tex3, coords.xy * m_Tex3Scale );
    vec4 tex3 = col1 * blending.x + col2 * blending.y + col3 * blending.z;

#else
    vec4 tex1 = texture2D( m_Tex1, texCoord.xy * m_Tex1Scale ); // Tile
    vec4 tex2 = texture2D( m_Tex2, texCoord.xy * m_Tex2Scale ); // Tile
    vec4 tex3 = texture2D( m_Tex3, texCoord.xy * m_Tex3Scale ); // Tile
#endif

    vec4 outColor = tex1 * alpha.r;                          // Red channel
    outColor = mix( outColor, tex2, alpha.g );               // Green channel
    outColor = mix( outColor, tex3, alpha.b );                // Blue channel

    // sun shading: the ring is sky-like scenery rendered without scene
    // lights, so shade it here with a lambert term. vNormal arrives in
    // world space already correct for the rig's non-uniform scale and its
    // yaw rotation (see HorizonTerrain.vert)
    vec3 n = normalize( vNormal );
    float ndl = clamp( dot( n, normalize( m_LightDirection ) ), 0.0, 1.0 );
    float shade = m_Ambient + (1.0 - m_Ambient) * ndl;
    outColor.rgb *= shade * m_DayBrightness;

    // aerial perspective: with the camera distance from the ring band
    // (~3.5-4.6 km) the haze blends the slopes into the sky color, and the
    // haze itself dims with the day cycle (no glowing blue ridge at night)
    vec3 haze = m_HazeColor.rgb * m_DayBrightness;

    float dist = distance( vWorldPos, g_CameraPosition );
    float aerial = clamp( (dist - m_HazeStart) / (m_HazeEnd - m_HazeStart), 0.0, 1.0 );
    aerial = m_HazeAmount * aerial;

    // ground haze at the horizon: everything below eye level + offset fades
    // into the haze, which dissolves the junction between the ring's flat
    // apron and the playfield - the mountains appear to rise out of the haze
    float base = clamp( (vWorldPos.y - (g_CameraPosition.y + m_BaseFadeOffset))
                        / m_BaseFadeRange, 0.0, 1.0 );
    float ground = m_HazeAmount * (1.0 - base);

    outColor.rgb = mix( outColor.rgb, haze, max(aerial, ground) );

    gl_FragColor = vec4(outColor.rgb, 1.0);
}
