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

package ru.arifolth.anjrpg.interfaces;

import com.jme3.math.FastMath;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.ssao.SSAOFilter;

import java.util.logging.Level;

public class Constants {
    public static final Vector3f PLAYER_START_LOCATION = new Vector3f(0, 150, 0);

    public static final float DAMAGE = 25f;

    public static final int NPC_AMOUNT = 1;
    public static final int NPC_LOCATION_RANGE = 250;

    public static final int WATER_LEVEL_HEIGHT = -70;

    // dimensions of the character physics capsule (see BaseCharacter),
    // also used to scale/align the character model with the capsule
    public static final float CAPSULE_HEIGHT = 12f;
    public static final float MODEL_ADJUSTMENT = 6f;
    public static final float CAPSULE_RADIUS = MODEL_ADJUSTMENT / 2f;

    // Vertical offset of the character model inside its physics capsule:
    // while the capsule center floats MODEL_ADJUSTMENT above the terrain
    // (see InitializationDelegate), the scaled model sits this far below the
    // capsule center, so its feet rest on the ground. Hand-tuned for the
    // stechhelm knight (the generic fit of fitModelToCharacterCapsule gets
    // close, this lands the feet exactly).
    public static final float MODEL_RENDERING_OFFSET_Y = -9f;

    // Radius of the global LightProbe's area of effect. The probe travels
    // with the player (see LightProbeFollowControl), so this is the distance
    // FROM THE PLAYER within which PBR materials (the knight, NPCs, glTF
    // props) receive image-based lighting - not a world size limit. Phong
    // materials (terrain, trees, mushrooms) are not affected by the probe.
    public static final float LIGHT_PROBE_RADIUS = 5000f;

    public static final float SOUND_VOLUME = 0.5f;
    public static final float MUSIC_VOLUME_MULTIPLIER = 0.225f;

    public static final float SOUND_PITCH = 0.5f;
    public static final SSAOFilter SSAO_FILTER_BASIC = new SSAOFilter(1f, 1.5f, 5.8f, 0.9f);
    public static final String DEBUG = "Debug";
    // Advanced Video panel toggles (in-game System -> Advanced Video and main
    // menu Options -> Advanced Video). Flat, dot-free setting keys, following
    // the convention of every other persisted setting (see applyViewDistance()
    // in VideoPanel, or "VSync"/"Fullscreen"): AppSettings.save(String)
    // stores each key as ONE entry with a type prefix (e.g. "B_FilmGrainEnabled")
    // inside a single preferences node, and a dotted name reads like a nested
    // path in that store (HKEY_CURRENT_USER\Software\JavaSoft\Prefs\... on
    // Windows). An ABSENT key means the default (on): read them through
    // SettingsUtils.readToggle, never getBoolean directly, which returns
    // false for a missing key. FilterManager applies the values when it
    // creates the filters, so toggles made in the main menu (before the
    // world is loaded) hold after Start Game.
    public static final String ADVANCED_VIDEO_FILM_GRAIN = "FilmGrainEnabled";
    public static final String ADVANCED_VIDEO_FSR_CAS = "FsrCASEnabled";
    // FSR 1 upscaling (Advanced Video -> "FSR Upscaling" + "Upscaling
    // Preset"). Boolean toggle with default OFF (unlike the two keys above,
    // whose absent key means ON - upscaling changes the whole render path,
    // so existing players keep native rendering until they opt in). The
    // preset is stored as a ResolutionPreset name (default Quality) and is
    // RELATIVE to the current display resolution - see ResolutionPreset.
    public static final String ADVANCED_VIDEO_UPSCALING = "UpscalingEnabled";
    public static final String ADVANCED_VIDEO_UPSCALING_PRESET = "UpscalingPreset";
    public static final String ROOT_LOGGER = "";
    public static final Level LOGGING_LEVEL = Level.INFO;
    public static final int MIN_FRAME_RATE = 30;
    public static final int HEIGHT_OFFSET = -250;
    public static final int MOUNTAINS_HEIGHT_OFFSET = -4000;
    public static final Vector3f INITIAL_MOUNTAINS_DIRECTION = new Vector3f(MOUNTAINS_HEIGHT_OFFSET, 0f, 0f);

    // ===== Distant mountains (terrain ring, ported from the old codebase) =====
    // The distant mountains are a TerrainQuad ring generated from the
    // horizon.png heightmap (see FractalTerrainGrid#generateMountains). The
    // ring travels with the player, like the sky and the clouds, and this is
    // the fixed world-space height of its base. The old codebase sat the ring
    // 50 units below the playfield base (playfield at -200, ring at -250);
    // the playfield base is now -100 (see ViewDistanceSettings), so the ring
    // keeps the same 50-unit drop underneath it.
    public static final int DISTANT_MOUNTAINS_HEIGHT_OFFSET = -150;

    // Compass alignment of the horseshoe's open arc, as a jME yaw around +Y:
    // the world map's sea body sits on the WEST side of the continent (the
    // landscape runs higher toward East/North-East), so the ring must gate
    // that sea with its open side facing due West. horizon.png's open arc
    // lives in the image's south-east quadrant (image angle 292.5..337.5
    // deg), and jME's heightmap convention maps the image onto world XZ
    // directly (image top = world North, image right = world East), so the
    // un-rotated ring shows its gap to the SOUTH-EAST. Yawing both player-
    // following quads by -135 deg moves the gap from SE (bearing 135) to
    // W (bearing 270): the 45-deg open arc then spans WSW..WNW and the sea
    // runs into the horseshoe from the west exactly like on the world map.
    // The foothills quad (whose open arc is derived from horizon.png itself)
    // gets the same rotation, so gap and hills always stay aligned. Tweak
    // this single constant to bias the gap if the map's sea is not exactly
    // due West (e.g. -0.625*PI for a WNW bias, -0.875*PI for WSW).
    public static final float DISTANT_MOUNTAINS_RING_YAW = -0.75f * FastMath.PI;

    // ===== Distant mountains natural look (see FractalTerrainGrid#generateMountains
    // and MatDefs/Terrain/HorizonTerrain.j3md) =====
    // The ring is rendered through a custom unlit terrain material with aerial
    // perspective: the slopes fade toward the sky color with camera distance,
    // the foot of the ring dissolves into ground haze below eye level, and the
    // faces are shaded by the sun direction so the ring reads as 3D scenery
    // instead of a flat untextured band.

    // aerial perspective: distant slopes fade into this haze color (a soft
    // desaturated blue that matches a clear-day horizon)
    public static final ColorRGBA DISTANT_MOUNTAINS_HAZE_COLOR =
            new ColorRGBA(0.63f, 0.70f, 0.79f, 1f);
    // camera distance (world units) where the fade begins / saturates. The
    // ring band spans roughly 1.2-6.9 km around the player, so this window
    // leaves the near arc crisp while the far arc dissolves into the sky.
    public static final float DISTANT_MOUNTAINS_HAZE_START = 2500f;
    public static final float DISTANT_MOUNTAINS_HAZE_END = 7000f;
    // maximum fade strength (0 = no haze, 1 = the ring fully dissolves).
    // Kept below 0.7: a stronger blend erases the ridge silhouettes, snow
    // bands and sun shading - the mountains must stay readable scenery.
    public static final float DISTANT_MOUNTAINS_HAZE_AMOUNT = 0.68f;

    // ground haze at the horizon: below eye level + BASE_FADE_OFFSET the ring
    // fades into the haze color over the next BASE_FADE_RANGE world units,
    // which hides the junction between the ring's flat apron and the playfield
    public static final float DISTANT_MOUNTAINS_BASE_FADE_OFFSET = 20f;
    public static final float DISTANT_MOUNTAINS_BASE_FADE_RANGE = 90f;

    // sun shading: AMBIENT is the shadow-side floor of the lambert term,
    // the sun direction itself comes live from DynamicSky every frame
    public static final float DISTANT_MOUNTAINS_AMBIENT = 0.38f;
    // night floor of the overall brightness: the ring dims with the sun
    // elevation (see FractalTerrainGrid#updateDistantMountainsLight) but
    // never below this, keeping a moonlit silhouette after dusk
    public static final float DISTANT_MOUNTAINS_MIN_BRIGHTNESS = 0.22f;
    // sun elevation window over which the dusk ramp fades in/out
    public static final float DISTANT_MOUNTAINS_DUSK_ELEVATION = 0.30f;

    // splat texture scale for the ring: with tri-planar mapping the texture
    // coordinate is localPosition * scale, so this is one texture tile per
    // 16 local units (= 96 world units with the ring's 6:19:6 scale). The
    // ported value of 64 tiled the textures far below one pixel at mountain
    // distance, which averaged them into flat color bands - this scale keeps
    // the low-frequency rock/snow variation visible on the distant slopes.
    public static final float DISTANT_MOUNTAINS_TEXTURE_SCALE = 0.0625f;

    // ===== Distant foothills (the green mid-ground between the playfield
    // edge and the distant mountains ring) =====
    // A second player-following scenery quad generated from the
    // foothills.png annulus (see FractalTerrainGrid#generateFoothills and
    // generate_foothills_textures.py, delivered with this change): rolling
    // baked treeline close the water gap on the horseshoe's mountain arcs,
    // while the open arc keeps its sea view. The quad shares the ring's
    // image space (same 1500px heightmap, same 6-unit XZ scale, same base
    // height), so the painted arcs align with the mountains by
    // construction; the annulus starts submerged (hidden under the
    // playfield/ocean floor) and rises through the waterline at roughly
    // 1.5-1.6 km, meeting the mountain roots at ~4.5 km.
    public static final int DISTANT_FOOTHILLS_HEIGHT_OFFSET = -150;

    // The foothills keep the ring's world span (XZ scale 6: 1 px = 6 world
    // units, the quad reaches ~4.5 km, right to the mountain roots) but use
    // a gentle Y scale of their own: the full heightmap range then spans
    // only ~0-330 units of rolling hills (up to ~110 m over the water)
    // instead of ring-scale peaks, and the authored grays are not squashed
    // by the ring's flatten(2) treatment.
    public static final float DISTANT_FOOTHILLS_SCALE_XZ = 6f;
    public static final float DISTANT_FOOTHILLS_SCALE_Y = 2f;

    // splat texture scale: identical to the ring's so the shared grass
    // texture tiles at the same rate where the two quads meet
    public static final float DISTANT_FOOTHILLS_TEXTURE_SCALE = 0.0625f;

    // ground haze at the foothills' shore. Unlike the ring (whose bulk
    // towers hundreds of meters over the eye and only needs its foot
    // dissolved), the foothills' ENTIRE relief is 0-200 m over the sea, so
    // the ring's fade window (20/90: full haze below eye+20, clear above
    // eye+110) washed out the whole hill band - the first GL render read
    // the hills as a pale strip with no green at all. This window instead:
    // full haze below eye-30, clear above eye+20 - only the
    // shore-emergence zone (the lowest ~50 m of the hills, everything
    // within 30 m of the waterline) dissolves into shore mist, the hills
    // themselves stay green. (The haze color/window/amount are
    // deliberately NOT duplicated: both quads share the ring's haze
    // constants - one atmosphere.)
    public static final float DISTANT_FOOTHILLS_BASE_FADE_OFFSET = -30f;
    public static final float DISTANT_FOOTHILLS_BASE_FADE_RANGE = 50f;

    // ===== Distant scenery LOD (see DistantTerrainLodCalculator and
    // FractalTerrainGrid#generateMountains / #generateFoothills) =====
    // Both distant quads used to be built from 65-vertex patches (1024
    // patches per quad) and silently ran TerrainLodControl's fallback
    // calculator DistanceLodCalculator(65, 2.7f), which is tuned for
    // walkable terrain: it kept the invisible underwater interior under
    // the player at LOD 0-1 (about 330k dead triangles per quad) and put
    // roughly a thousand geometries on the render list whenever the
    // horizon is in view - the sluggishness reported after the foothills
    // were added (they doubled all of it).
    //
    // The quads are horizon-only scenery: nothing of the ring emerges
    // closer than ~2.25 km, the foothills keep everything visible beyond
    // ~1.3 km, and both quads are glued to the player so their LOD levels
    // never actually change while playing. That allows two structural
    // cuts, applied by the code behind these constants:
    //
    // 1) patch granularity 65 -> 257: 64 patches per quad instead of 1024
    //    (16x fewer draw calls, frustum culls and LOD updates) while the
    //    per-vertex LOD ladder stays the same and the mesh data is
    //    identical - only the grouping of the same 2049x2049 grid into
    //    geometries changes.
    // 2) DistantTerrainLodCalculator: the distance ladder of the old
    //    default plus two content rules (flat patches and patches that
    //    never emerge drop to the coarsest LOD) - see its class comment
    //    for why the stock PerspectiveLodCalculator was researched and
    //    rejected for these quads.

    // patch size of both distant scenery quads (power of two + 1)
    public static final int DISTANT_TERRAIN_PATCH_SIZE = 257;

    // distance ladder multipliers: chosen so the ring's ladder matches
    // the old default DistanceLodCalculator(65, 2.7f) exactly - its first
    // LOD step ends at patchSize*multiplier*(world XZ scale of 6) world
    // units, i.e. the ring keeps the distance-to-LOD mapping its
    // silhouette was approved with. The foothills' gentler multiplier
    // shifts their smooth rolling hills one to two levels coarser, which
    // their low curvature and the baked treeline make invisible.
    public static final float DISTANT_MOUNTAINS_LOD_MULTIPLIER = 0.0683f;
    public static final float DISTANT_FOOTHILLS_LOD_MULTIPLIER = 0.034f;

    // highest LOD level (inclusive) either ladder may select: the ring's
    // far band keeps the 192-world-unit vertex spacing it was approved
    // with even beyond the haze end, instead of dropping the two extra
    // levels a 257 patch ladder would allow
    public static final int DISTANT_TERRAIN_MAX_APPLIED_LOD = 5;

    // tallest LOCAL height of a patch under which it can never emerge:
    // with the base at DISTANT_MOUNTAINS_HEIGHT_OFFSET (-150) and the sea
    // at WATER_LEVEL_HEIGHT (-70), a patch peaks above water only if its
    // tallest sample clears 80 world units - 80/19 ~ 4.2 local units for
    // the ring's Y scale, 80/2 = 40 for the foothills'. The constants sit
    // a hair under those bounds so borderline patches stay on the ladder.
    public static final float DISTANT_MOUNTAINS_LOD_UNDERWATER_HEIGHT = 4.0f;
    public static final float DISTANT_FOOTHILLS_LOD_UNDERWATER_HEIGHT = 39.5f;

    public static final float TERRAIN_SCALE_X = 2f;
    public static final float TERRAIN_SCALE_Y = 1f;
    public static final float TERRAIN_SCALE_Z = 2f;
    public static final Vector3f RAY_DOWN = new Vector3f(0, -1, 0);
    public static final int HIT_PROBABILITY = 50;
    public static final float SHOOT_DELAY = 3f;
    public static final float SHOOT_RATE = 3.5f;
    public static final int STARS_COUNT = 500;
    public static final int DISTANCE_TO_STARS = 9000;
    public static final String VERSION_PROPERTIES = "version.properties";
    public static final int STENCIL_BITS = 8;
    public static final int RIGID_BODIES_SIZE = 4;
    public static final String QUAD_GRASS = "quadGrass";
    public static final String QUAD_BUSHES = "quadBushes";
    public static final String QUAD_FOREST = "quadForest";
    public static final String QUAD_MUSHROOMS = "quadMushrooms";
    public static final float FIRING_RANGE = 5f;
    public static final float WALKING_RANGE = 500f;
    public static final float LOCATION_FOUND_RANGE = 10f;
    public static final float WALK_SPEED = .3f;
    public static final String GRASS_NODE = "Grass";
    public static final String MUSHROOMS_NODE = "Mushrooms";
    public static final String BUSHES_NODE = "Bushes";
    public static final String FOREST_NODE = "Forest";
    public static final String ENEMIES_NODE = "Enemies";
    public static final float CHANGE_GAME_STATE_TPF = 0.3f;
    public static final Vector3f ZERO_VECTOR3F = new Vector3f();
    public static final float JUMP_COOLDOWN = 1.0f;
    public static final int TREE_PLANTING_RANGE = 1500;
    public static final int TREE_PLANTING_HEIGHT = 70;
    public static final float UI_PADDING = 20f;
    public static final float FRAME_BORDER_WIDTH = 8f;
    public static final float TURN_RATE = FastMath.QUARTER_PI / 0.75f;
    // Full cone angle
    public static final float CONE_DEGREES = 45.0f;
    public static float MELEE_DISTANCE_LIMIT = 5.5f;

    // ===== NPC death ragdoll (see RagdollController / NonPlayerCharacter#becomeRagdoll) =====
    // How long the death clip keeps playing before the corpse is handed over
    // to the physics ragdoll: long enough for the collapse to build up
    // momentum, short enough that the ragdoll still finishes the fall. If
    // the clip ends earlier (or is missing), the takeover is immediate.
    public static final float DEATH_RAGDOLL_DELAY = 1.85f;
    // Speed the killing blow throws the whole corpse at: the torso
    // impulse is this velocity times the ragdoll's TOTAL mass, so heavier
    // NPC kinds (see NpcTemplate) are knocked just as far as light ones.
    public static final float DEATH_RAGDOLL_KNOCKBACK_VELOCITY = 4f;
    // Upward share of the killing-blow impulse (0 = purely horizontal) - a
    // slight lift reads as the body being knocked off its feet.
    public static final float DEATH_RAGDOLL_KNOCKBACK_LIFT = 0.15f;
    // Viscous damping ratio (0..1) of the corpse rigid bodies: bleeds off
    // joint/limit shiver so the ragdoll settles instead of twitching.
    public static final float RAGDOLL_DAMPING = 0.7f;
    // Ground behaviour of the corpse bodies: high friction stops the limbs
    // from sliding/twitching on the terrain.
    public static final float RAGDOLL_FRICTION = 1.2f;
    // The engine keeps ragdoll bodies awake forever (PhysicsLink#postTick
    // re-activates every body on every physics tick), and a weapon resting
    // on kinematic hulls cannot fall asleep either - a settled battlefield
    // would micro-jitter from solver noise for all eternity: after this
    // many DYNAMIC seconds to fall and settle, the corpse is blended to a
    // frozen (kinematic) pose and each at-rest dropped weapon turns
    // kinematic in place. Frozen bodies cannot jitter.
    public static final float RAGDOLL_FREEZE_DELAY = 3.5f;
    // Length of that dynamic -> frozen blend (seconds).
    public static final float RAGDOLL_FREEZE_BLEND = 0.4f;

    // ===== weapons dropped by the dying character (see RagdollController) =====
    // Weight of the sword / the shield once they became separate rigid
    // bodies (the corpse totals ~34 mass units for comparison).
    public static final float DEATH_DROP_SWORD_MASS = 4f;
    public static final float DEATH_DROP_SHIELD_MASS = 6f;
    // How the weapons leave the dying hand: tossed along the killing blow
    // (or away in a random direction), lifted a little, tumbling as they
    // fall. Ground friction of a dropped weapon (they should not skate
    // away over the battlefield).
    public static final float DEATH_DROP_VELOCITY = 2.5f;
    public static final float DEATH_DROP_LIFT = 1.5f;
    public static final float DEATH_DROP_TUMBLE = 1.5f;
    public static final float WEAPON_FRICTION = 0.9f;
    // The weapons spawn INSIDE the dying body's hulls and start as ghosts
    // (no contact response): the ghost ends when something that is NOT
    // the corpse itself lies within this many units straight below the
    // weapon - it then still hangs above every settled corpse hull and
    // can never switch its contact on inside one.
    public static final float DEATH_DROP_GHOST_RAY = 3f;

    public static final float MAXIMUM_HEALTH = 100f;
    public static final float MAXIMUM_MANA = 100f;
    public static final float MAXIMUM_STAMINA = 100f;

    // Player bars positioning
    public static final float PLAYER_BARS_SPACING = 8f;
    public static final float PLAYER_BARS_LEFT_MARGIN = 20f;
    public static final float PLAYER_BARS_TOP_MARGIN = 20f;

    // Stamina and mana regeneration rates
    public static final float STAMINA_REGENERATION_RATE = 25f; // per second
    public static final float MANA_REGENERATION_RATE = 15f; // per second
    public static final float STAMINA_CONSUMPTION_RUN = 20f; // per second when running
    public static final float STAMINA_CONSUMPTION_JUMP = 15f; // per jump

    // GPU grass (layered shell technique, ported from jme3-grass-shader)
    // Master switch: renders GPU grass shells on top of the terrain
    public static final boolean GPU_GRASS_ENABLED = true;
    // When true, the billboard grass builder is skipped for new terrain tiles
    public static final boolean GPU_GRASS_REPLACES_BILLBOARD_GRASS = true;
    // Number of grass layers (shells). More layers = denser/longer grass but slower
    public static final int GPU_GRASS_LAYERS = 45;
    // Grass is rendered within this radius around the player (~500 feet)
    public static final float GPU_GRASS_DISTANCE = 275f;
    // Grass starts to thin out at this fraction of the grass distance
    public static final float GPU_GRASS_FADE_START_RATIO = 0.85f;
    // Adaptive layer LOD: full layers within this fraction of the radius...
    public static final float GPU_GRASS_FULL_LAYERS_RATIO = 0.25f;
    // grass v2: wind sway dies out AT the full-layers border. The sway
    // amplitude is full up to (GPU_GRASS_FULL_LAYERS_RATIO -
    // GPU_GRASS_SWAY_FADE_RATIO) of the grass distance, then fades
    // smoothly to EXACTLY zero at GPU_GRASS_FULL_LAYERS_RATIO - every
    // shell beyond the inner circle stands perfectly still (no
    // wind-driven "moving dots" at high distance).
    public static final float GPU_GRASS_SWAY_FADE_RATIO = 0.05f;
    // ...down to this fraction of layers at the edge, never fewer than MIN
    public static final float GPU_GRASS_MIN_LAYERS_RATIO = 0.125f;
    public static final int GPU_GRASS_MIN_LAYERS = 1;
    // Maximum grass height in world units (blade length). The original demo
    // used 0.4 on an unscaled terrain; 0.8 reads well in this world (2x scale)
    public static final float GPU_GRASS_LENGTH = 1.125f;
    // Wind sway tuning
    public static final float GPU_GRASS_WAVE_SPEED = 3.78f;
    public static final float GPU_GRASS_WAVE_SIZE = 0.5f;
    // Mask pattern frequency per terrain patch (blade density)
    public static final float GPU_GRASS_MASK_SCALE = 64f;
    // World size of ONE mask tile (the 200x200 texel random point pattern).
    // 8 world units -> one mask texel = 4 cm -> a full-radius mask dot
    // (radius 1.6 texels, drawn by GrassTextureFactory) is ~13 cm wide,
    // which is wider than the vertical shell spacing (Length / layers =
    // 10 cm): neighbouring shell dots overlap and every blade reads as ONE
    // continuous straight stroke instead of a stack of detached dashes.
    // The mask is sampled through WORLD-space coordinates (see the
    // maskUV varying), so blade width and shape are independent of the
    // terrain patch size and of the view distance settings.
    public static final float GPU_GRASS_MASK_WORLD_SPAN = 8.0f;
    // World-space Y safety cap above which grass never grows. The REAL
    // grass/dirt/rock placement is decided by the texture-dominance gate
    // below, which replicates the HeightBasedTerrain region blending - this
    // cap only guards against pathological cases. Terrain heights top out
    // around 128, so 150 keeps the cap out of the way while still catching
    // extreme terrain setups.
    public static final float GPU_GRASS_MAX_HEIGHT = 250f;
    // Minimum world-space up component of the ground normal (1 = flat);
    // ground tilted more than this is considered a cliff and gets no grass.
    // Secondary safety net - the texture-share gate already removes grass on
    // slopes steep enough for the rock slope texture to win.
    public static final float GPU_GRASS_MIN_GROUND_UP = 0.72f;
    // Smooth shoreline transition margin above the water level
    public static final float GPU_GRASS_SHORE_MARGIN = 0.5f;
    // Height above the water level that stays (almost) bare: blades fade in
    // smoothly from zero at the waterline to full density at this height -
    // a Morrowind-style wet shoreline without grass. 0 = grass right up to
    // the water.
    public static final float GPU_GRASS_SHORE_BAND = 10f;
    // ===== Field shape tweak =====
    // Blades start sinking into the ground at this fraction of the grass
    // radius and are fully sunken at the edge: the grass field melts into
    // the ground texture at the circle border instead of ending abruptly.
    // (A noise-patch height variation was tried and REVERTED - it made the
    // field look like a rugged carpet. Blade lengths are uniform.)
    public static final float GPU_GRASS_EDGE_HEIGHT_START_RATIO = 0.45f;
    // ===== Phase 3: texture-aware placement =====
    // The grass shader replicates the exact region weights of the stock
    // HeightBasedTerrain shader (grass/dirt/rock height ranges + slope blend)
    // and grows grass wherever NO other texture outweighs the grass texture:
    //   - dirt region weight > grass weight  -> dirt/sand band: no grass
    //   - rock region weight > grass weight  -> rock band: no grass
    //   - slope-rock share  > grass weight   -> cliffs: no grass
    // BEWARE with THIS game's region setup: region1 = (15, 200) makes the
    // stock formula paint the grass texture only ABOVE height 15 (rising
    // towards 200), region2 = (0, 20) paints dirt only in the 0..40 band and
    // region3/4 = (198, 260) are unreachable. Below height 0 - the shoreline
    // and lowlands the player walks on - the stock shader paints NO region
    // texture at all. The next switch decides whether grass may grow there.
    public static final boolean GPU_GRASS_ALLOW_ON_UNTEXTURED = true;
    // Width of the smooth transition band of the texture-dominance tests:
    // blades thin out gradually over this range while another texture takes
    // over the ground. Higher = softer borders between grass and dirt/rock.
    public static final float GPU_GRASS_TEXTURE_SHARE_FADE = 0.15f;
    // ALPHA CUTOUT threshold (0..1). The grass renders WITHOUT blending and
    // WITH depth write: fragments whose mask alpha is below this value are
    // discarded, everything else is drawn opaque and occupies real depth
    // buffer space. This makes the player, trees and other objects interleave
    // correctly with the grass (some blades in front of the player's legs,
    // some behind). Higher = thinner/harder blades, lower = denser/softer.
    public static final float GPU_GRASS_ALPHA_CUTOFF = 0.35f;
    // Texture used to color the grass shells. DEFAULT = the terrain's own
    // grass region texture (Textures/Terrain/splat/grass.jpg), sampled with
    // the exact UV mapping of the terrain shader - the blade palette is then
    // pixel-identical to the landscape palette. An empty string falls back
    // to the procedural green noise of the original example project.
    public static final String GPU_GRASS_TEXTURE_PATH = "Textures/Terrain/splat/grass.jpg";

    // ===== GPU grass diagnostics (temporary - switch off once grass is confirmed working) =====
    // Throttled INFO logging from GpuGrassMaterial: one summary line per interval,
    // never per frame. Reports exactly which guard skips the grass (if any).
    public static final boolean GPU_GRASS_DEBUG = false;
    // Bypass the ENVIRONMENT gates in the shader (water level, altitude, slope,
    // texture share) - grass renders everywhere inside the player radius,
    // exactly like the original example project. The 3D blade mask is always
    // applied (it is what shapes individual blades; skipping it renders solid
    // walls instead). Leave FALSE for normal play; set to true only to verify
    // the shader pipeline without any environment filtering.
    public static final boolean GPU_GRASS_DEBUG_FORCE_ALL = false;
    // Brightness multiplier applied to the grass shells.
    // 1.0 = EXACTLY the terrain texture palette (recommended now that the
    // shells sample the terrain grass texture anyway). Raise it (e.g. 1.3)
    // only if the grass should stay visible on very dark nights.
    public static final float GPU_GRASS_DEBUG_BRIGHTNESS = 1.0f;

    // ===== GPU grass tone pairing + distance density (grass v1) =====
    // Global multiplier that pairs the rendered grass tone with the
    // distant landscape grass texture. The distant terrain reads darker
    // than its raw texels (slope-rock blending + shadows), while the
    // shells rendered the raw texel brightness (tips up to 1.22x + glow),
    // which made the near field look brighter than the landscape around
    // it. 0.85 pulls the blade tone down into the landscape tone while
    // the base terrain pass (the ground between the blades) stays
    // pixel-identical to the plain HeightBasedTerrain render.
    public static final float GPU_GRASS_TONE_MATCH = 0.85f;
    // Grass density distance falloff: blades are culled WHOLE (per mask
    // column, stable hash - no flicker) beyond DensityStart world units
    // from the player, thinning smoothly down to DensityMin of the blade
    // count at DensityEnd and staying that sparse to the grass edge.
    // Fixes the "ocean of floating dots" look of the 50..200 band; the
    // near field (<= 50) keeps full density.
    public static final float GPU_GRASS_DENSITY_START = 30f;
    // Distance (as a fraction of GrassDistance) where the thinning ends.
    public static final float GPU_GRASS_DENSITY_END_RATIO = 0.75f;
    // Fraction of blades kept in the sparse zone (0.3 = 70% culled).
    public static final float GPU_GRASS_DENSITY_MIN = 0.3f;
    // Minimal interval between two GPU grass debug log lines (milliseconds)
    public static final long GPU_GRASS_DEBUG_LOG_INTERVAL_MS = 5000;

    // ===== GPU grass backlight translucency (sun through the blade tips) =====
    // Master switch for the additive backlight glow on the upper blade shells
    // (Layered.frag). The term is view-dependent (strongest looking towards
    // the sun), concentrated on the blade tips by the shell-height mask and
    // scaled by the terrain texel color (thin/light parts transmit more
    // light). It respects PSSM shadows for free: the glow is added in the
    // main pass and the shadow post pass modulates the whole pixel after.
    // Cost: ~15 ALU per surviving blade fragment, no new texture fetches,
    // no new passes, no new geometry.
    public static final boolean GPU_GRASS_TRANSLUCENCY = true;
    // Overall glow strength (0 = off). 0.35 = subtle reference-image look;
    // the term is additionally scaled by (1 - texel color) and concentrated
    // on the tips, so even 1.0 must not wash the field out.
    public static final float GPU_GRASS_TRANSLUCENCY_STRENGTH = 0.35f;
    // Sharpness of the view alignment response. 1.0 = soft half-field glow,
    // 2.0 = clear hotspot towards the sun (recommended), 3.0+ = narrow beam
    // (that narrowness - plus the noon sun killing the alignment - is why
    // power 3.0 looked like "nothing" before the tip mask and the elevation
    // floor existed).
    public static final float GPU_GRASS_TRANSLUCENCY_POWER = 0.5f;
    // Vertical bias added to the glow axis (pulls the response away from the
    // pure sun direction towards the zenith).
    public static final float GPU_GRASS_TRANSLUCENCY_DISTORTION = 0.35f;
    // Shell height (0 = ground shell, 1 = top shell) where the tip glow
    // starts to fade in. 0.55 = only the upper ~45% of every blade lights up.
    // THE "tops of the blades are lit" dial: lower it to light more of each
    // blade, raise it to keep only the very tips glowing.
    public static final float GPU_GRASS_TRANSLUCENCY_TIP_START = 0.55f;
    // Floor for the sun elevation used by the GLOW AXIS ONLY (the true sun
    // keeps driving shadows/sky/water). Keeps the view alignment alive
    // around noon, when the real sun is too high to ever give a backlit
    // response. Must be >= 0 and < 1.
    public static final float GPU_GRASS_TRANSLUCENCY_SUN_ELEVATION_FLOOR = 0.45f;
    // Warm sun tint of the glow (late-afternoon sunlight through grass).
    public static final com.jme3.math.Vector3f GPU_GRASS_TRANSLUCENCY_COLOR =
            new com.jme3.math.Vector3f(1.0f, 0.86f, 0.62f);

    //HKEY_CURRENT_USER\Software\JavaSoft\Prefs\

    private Constants() {
        //NO OP CTOR
    }

}
