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

package ru.arifolth.terrain;

import com.jme3.asset.AssetManager;
import com.jme3.bullet.BulletAppState;
import com.jme3.bullet.collision.shapes.HeightfieldCollisionShape;
import com.jme3.bullet.control.RigidBodyControl;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.AppSettings;
import com.jme3.terrain.geomipmap.*;
import com.jme3.terrain.geomipmap.grid.FractalTileLoader;
import com.jme3.terrain.geomipmap.lodcalc.DistanceLodCalculator;
import com.jme3.terrain.heightmap.AbstractHeightMap;
import com.jme3.terrain.heightmap.ImageBasedHeightMap;
import com.jme3.terrain.noise.ShaderUtils;
import com.jme3.terrain.noise.basis.FilteredBasis;
import com.jme3.terrain.noise.filter.IterativeFilter;
import com.jme3.terrain.noise.filter.OptimizedErode;
import com.jme3.terrain.noise.filter.PerturbFilter;
import com.jme3.terrain.noise.filter.SmoothFilter;
import com.jme3.terrain.noise.fractal.FractalSum;
import com.jme3.terrain.noise.modulator.NoiseModulator;
import com.jme3.texture.Texture;
import ru.arifolth.anjrpg.TileTextureCapturer;
import ru.arifolth.anjrpg.interfaces.*;
import ru.arifolth.anjrpg.menu.SettingsUtils;
import ru.arifolth.terrain.grass.GpuGrassMaterial;
import ru.arifolth.terrain.grass.GrassTextureFactory;

import java.util.logging.Level;
import java.util.logging.Logger;

public class FractalTerrainGrid implements FractalTerrainGridInterface {
    final private static Logger LOGGER = Logger.getLogger(FractalTerrainGrid.class.getName());
    private ViewDistanceSettings viewDistanceSettings;
    private TerrainQuad terrain;
    //The distant mountains ring: unreachable scenery generated from the
    //horizon.png heightmap that follows the player every frame (see
    //generateMountains/updateDistantMountains), like the sky and the clouds
    private TerrainQuad distantTerrain;
    //the ring's material: the sun direction and day/night brightness are
    //pushed into it every frame (see updateDistantMountainsLight)
    private Material distantMountainsMaterial;
    //The distant foothills: the low green mid-ground between the playfield
    //edge and the mountains ring, generated from the foothills.png annulus
    //(see generateFoothills) - follows the player exactly like the ring
    private TerrainQuad distantFoothills;
    //the foothills' material: fed with the same live sun/brightness values
    //as the ring's material every frame (see updateDistantMountainsLight)
    private Material distantFoothillsMaterial;
    //one-shot flag for the (purely defensive) distant mountains failure log
    private boolean distantMountainsFailureLogged = false;
    private TileTextureCapturer tileCapturer;
    private final AssetManager assetManager;
    private final BulletAppState bulletAppState;
    private final RolePlayingGameInterface app;
    private GpuGrassMaterial gpuGrassMaterial;
    private int gpuGrassUpdateFailures = 0;
    private long gpuGrassLastFailureLogNanos = 0L;
    //GPU grass death-camera anchor: when the player dies, the corpse node is
    //detached from the scene right after the death animation, while the death
    //camera keeps observing the place of death from above. The grass circle
    //must stay rendered there, so the last valid player position is remembered
    //and fed to the material until the player respawns (spawn() re-attaches
    //the node, possibly at a different place - tracking then resumes
    //automatically from there).
    private final Vector3f gpuGrassLastValidAnchor = new Vector3f();
    private boolean gpuGrassHasValidAnchor = false;
    private boolean gpuGrassAnchorHolding = false;

    private final int rigidBodiesSize = Constants.RIGID_BODIES_SIZE;

    private FractalSum base;
    private PerturbFilter perturb;
    private OptimizedErode therm;
    private SmoothFilter smooth;
    private IterativeFilter iterate;

    private final float grassScale = 64;
    private final float dirtScale = 16;
    private final float rockScale = 128;
    VegetationInitialization initializationDelegate = new VegetationInitialization();

    public FractalTerrainGrid(AssetManager assetManager, BulletAppState bulletAppState, RolePlayingGameInterface app) {
        this.assetManager = assetManager;
        this.bulletAppState = bulletAppState;
        this.app = app;
    }

    @Override
    public void initialize() {
        this.tileCapturer = new TileTextureCapturer(app);
        viewDistanceSettings = SettingsUtils.getViewDistanceSettings(app.getContext().getSettings());
    }

    @Override
    public TerrainQuad generateTerrain() {
        // TERRAIN TEXTURE material
        Material matTerrain = new Material(this.assetManager, "Common/MatDefs/Terrain/HeightBasedTerrain.j3md");

        AppSettings settings = app.getContext().getSettings();
        matTerrain.getAdditionalRenderState().setWireframe(settings.getBoolean(Constants.DEBUG));

        // Parameters to material:
        // regionXColorMap: X = 1..4 the texture that should be appliad to state X
        // regionX: a Vector3f containing the following information:
        //      regionX.x: the start height of the region
        //      regionX.y: the end height of the region
        //      regionX.z: the texture scale for the region
        //  it might not be the most elegant way for storing these 3 values, but it packs the data nicely :)
        // slopeColorMap: the texture to be used for cliffs, and steep mountain sites
        // slopeTileFactor: the texture scale for slopes
        // terrainSize: the total size of the terrain (used for scaling the texture)
        // GRASS texture
        Texture grass = this.assetManager.loadTexture("Textures/Terrain/splat/grass.jpg");
        grass.setWrap(Texture.WrapMode.Repeat);
        matTerrain.setTexture("region1ColorMap", grass);
        matTerrain.setVector3("region1", new Vector3f(15, 200, this.grassScale));

        // DIRT texture
        Texture dirt = this.assetManager.loadTexture("Textures/Terrain/splat/dirt.jpg");
        dirt.setWrap(Texture.WrapMode.Repeat);
        matTerrain.setTexture("region2ColorMap", dirt);
        matTerrain.setVector3("region2", new Vector3f(0, 20, this.dirtScale));

        // ROCK texture
        Texture rock = this.assetManager.loadTexture("Textures/Terrain/Rock2/rock.jpg");
        rock.setWrap(Texture.WrapMode.Repeat);
        matTerrain.setTexture("region3ColorMap", rock);
        matTerrain.setVector3("region3", new Vector3f(198, 260, this.rockScale));

        matTerrain.setTexture("region4ColorMap", rock);
        matTerrain.setVector3("region4", new Vector3f(198, 260, this.rockScale));

        matTerrain.setTexture("slopeColorMap", rock);
        matTerrain.setFloat("slopeTileFactor", 32);

        matTerrain.setFloat("terrainSize", viewDistanceSettings.getTerrainSize());

        //GPU grass: wrap the terrain material with the layered grass material
        //so the terrain is rendered once as the base and once per grass layer
        Material terrainMaterial = matTerrain;
        if (Constants.GPU_GRASS_ENABLED) {
            try {
                gpuGrassMaterial = new GpuGrassMaterial(assetManager, Constants.GPU_GRASS_LAYERS, Constants.GPU_GRASS_DISTANCE);
                gpuGrassMaterial.setBaseMaterial(matTerrain);
                gpuGrassMaterial.setGrassTexture(GrassTextureFactory.loadGrassTexture(assetManager));
                gpuGrassMaterial.setThreeDTexture(GrassTextureFactory.createThreeDLayerMask(Constants.GPU_GRASS_LAYERS));
                terrainMaterial = gpuGrassMaterial;
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "GPU grass material setup failed, falling back to plain terrain material", e);
                gpuGrassMaterial = null;
                terrainMaterial = matTerrain;
            }
        }

        this.base = new FractalSum();
        this.base.setRoughness(0.82f);
        this.base.setFrequency(1.2f);
        this.base.setAmplitude(1.1f);
        this.base.setLacunarity(2.12f);
        this.base.setOctaves(8);
        this.base.setScale(0.02125f);
        this.base.addModulator(new NoiseModulator() {

            @Override
            public float value(float... in) {
                return ShaderUtils.clamp(in[0] * 0.5f + 0.5f, 0, 1);
            }
        });

        FilteredBasis ground = new FilteredBasis(this.base);

        this.perturb = new PerturbFilter();
        this.perturb.setMagnitude(0.219f);

        this.therm = new OptimizedErode();
        this.therm.setRadius(1);
        this.therm.setTalus(0.711f);

        this.smooth = new SmoothFilter();
        this.smooth.setRadius(1);
        this.smooth.setEffect(0.7f);

        this.iterate = new IterativeFilter();
        this.iterate.addPreFilter(this.perturb);
        this.iterate.addPostFilter(this.smooth);
        this.iterate.setFilter(this.therm);
        this.iterate.setIterations(1);

        ground.addPreFilter(this.iterate);

        this.terrain = new TerrainGrid("Terrain", viewDistanceSettings.getPatchSize(), viewDistanceSettings.getTerrainSize(), new FractalTileLoader(ground, 128f));

        this.terrain.setMaterial(terrainMaterial);

        setupPosition();

        setupScale();

        setUpLODControl();

        setUpCollision();

        terrain.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
        terrain.setQueueBucket(RenderQueue.Bucket.Opaque);
        matTerrain.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Back);
        terrain.setCullHint(Spatial.CullHint.Dynamic);

        //the world map captures the bare terrain: hand the capturer the
        //plain HeightBasedTerrain material (green terrain textures are the
        //map's grass) so it can swap it onto the capture CLONE. With GPU
        //grass enabled the live terrain keeps rendering through the
        //GpuGrassMaterial wrapper; with it disabled the tiles carry a clone
        //of this very material anyway, so nothing changes for the player.
        if (tileCapturer != null) {
            tileCapturer.setBareTerrainMaterial(matTerrain);
        }

        return terrain;
    }

    private void setupScale() {
        terrain.setLocalScale(Constants.TERRAIN_SCALE_X, Constants.TERRAIN_SCALE_Y, Constants.TERRAIN_SCALE_Z);
    }

    private void setupPosition() {
        //terrain postion
        terrain.setLocalTranslation(0, viewDistanceSettings.getLocalTranslation(), 0);
    }

    private void setUpLODControl() {
        /** 5. The LOD (level of detail) depends on were the camera is: */
        TerrainGridLodControl control = new TerrainGridLodControl(this.terrain, app.getCamera());
        control.setLodCalculator(new DistanceLodCalculator(viewDistanceSettings.getPatchSize(), viewDistanceSettings.getLodMultiplier())); // patch size, and a multiplier
        this.terrain.addControl(control);
    }

    private static String generateBaseTileId(Vector3f cell) {
        return String.format("tile_%d_%d", (int)cell.x, (int)cell.z);
    }

    private void setUpCollision() {
        ((TerrainGrid)terrain).addListener(new TerrainGridListener() {
            @Override
            public void gridMoved(Vector3f newCenter) {
            }

            @Override
            public void tileAttached(Vector3f cell, TerrainQuad quad) {
                try {
                    while (quad.getControl(RigidBodyControl.class) != null) {
                        quad.removeControl(RigidBodyControl.class);
                    }
                    quad.addControl(new RigidBodyControl(new HeightfieldCollisionShape(quad.getHeightMap(), terrain.getLocalScale()), 0));
                    quad.setLocked(true);
                    bulletAppState.getPhysicsSpace().add(quad);

                    initializationDelegate.setGameLogicCore(app.getGameLogicCore());
                    //plant trees
                    initializationDelegate.positionTrees(quad);
                    //plant grass (skipped when the GPU grass shader renders it)
                    if (!Constants.GPU_GRASS_ENABLED || !Constants.GPU_GRASS_REPLACES_BILLBOARD_GRASS) {
                        initializationDelegate.positionGrass(quad);
                    }
                    //plant bushes
                    initializationDelegate.positionBushes(quad);
                    //plant bushes
                    initializationDelegate.positionMushrooms(quad);
                } finally {
                    if (tileCapturer != null) {
                        String baseTileId = generateBaseTileId(cell);
                        tileCapturer.syncCaptureTileTextures(quad, baseTileId);
                    }
                }
            }

            @Override
            public void tileDetached(Vector3f cell, TerrainQuad quad) {
                if (quad.getControl(RigidBodyControl.class) != null) {
                    bulletAppState.getPhysicsSpace().remove(quad);
                    quad.removeControl(RigidBodyControl.class);
                }
                detachTrees(quad);
                detachGrass(quad);
                detachBushes(quad);
                detachMushrooms(quad);
            }

        });
    }

    private void detachGrass(TerrainQuad quad) {
        Node quadGrass = quad.getUserData(Constants.QUAD_GRASS);
        if(quadGrass != null) {
            app.getThrottledQueue().enqueue(() -> {
                app.getGameLogicCore().getGrassNode().detachChild(quadGrass);
            });
        }
    }

    private void detachTrees(TerrainQuad quad) {
        Node quadForest = quad.getUserData(Constants.QUAD_FOREST);
        if(quadForest != null) {
            app.getThrottledQueue().enqueue(() -> {
                app.getGameLogicCore().getForestNode().detachChild(quadForest);
            });
        }
    }

    private void detachMushrooms(TerrainQuad quad) {
        Node quadMushrooms = quad.getUserData(Constants.QUAD_MUSHROOMS);
        if(quadMushrooms != null) {
            app.getThrottledQueue().enqueue(() -> {
                app.getGameLogicCore().getMushroomsNode().detachChild(quadMushrooms);
            });
        }
    }

    private void detachBushes(TerrainQuad quad) {
        Node quadBushes = quad.getUserData(Constants.QUAD_BUSHES);
        if(quadBushes != null) {
            app.getThrottledQueue().enqueue(() -> {
                app.getGameLogicCore().getBushesNode().detachChild(quadBushes);
            });
        }
    }

    @Override
    public void update() {
        //keep the distant mountains ring glued to the player (and its
        //material glued to the sun)
        updateDistantMountains();
        updateDistantMountainsLight();

        processPendingTileCaptures();
        updateGpuGrass();
    }

    /**
     * Moves the distant mountains ring with the player: the ring (and its
     * flat interior) is glued to the player's XZ position at a fixed world
     * height, exactly like the sky/clouds billboards, which makes the ring
     * impossible to ever reach - it only ever sits on the horizon. The old
     * codebase read the physics location of the player capsule; the
     * player's node world translation is the same position in this
     * codebase (see DynamicSky#updateCloudsLocation).
     */
    private void updateDistantMountains() {
        if (distantTerrain == null) {
            return;
        }

        try {
            CharacterInterface playerCharacter = app.getGameLogicCore().getPlayerCharacter();
            if (playerCharacter == null || playerCharacter.getNode() == null) {
                //player is not available yet (loading phase) - the ring
                //simply stays where it was until the player exists
                return;
            }

            Vector3f playerLocation = playerCharacter.getNode().getWorldTranslation();
            distantTerrain.setLocalTranslation(
                    playerLocation.x,
                    Constants.DISTANT_MOUNTAINS_HEIGHT_OFFSET,
                    playerLocation.z);

            if (distantFoothills != null) {
                //same glue for the foothills quad: it shares the ring's
                //image space, so the two move as one scenery rig and can
                //never drift apart relative to the mountains
                distantFoothills.setLocalTranslation(
                        playerLocation.x,
                        Constants.DISTANT_FOOTHILLS_HEIGHT_OFFSET,
                        playerLocation.z);
            }
        } catch (Exception e) {
            //defensive: the ring must never break the frame loop. The null
            //guards above already cover the loading phase; anything reaching
            //this point is a structural problem - log it once and keep the
            //ring where it last was instead of spamming the log every frame.
            if (!distantMountainsFailureLogged) {
                distantMountainsFailureLogged = true;
                LOGGER.log(Level.SEVERE, "Unable to update distant mountains location!", e);
            }
        }
    }

    /**
     * Feeds the live sun into the ring's material every frame: the lambert
     * term shades the slopes (see HorizonTerrain.frag) and the sun elevation
     * drives an overall brightness ramp so the ring follows the sky's day
     * cycle - bright at noon, a moonlit silhouette at night. The ring is
     * rendered without scene lights, so this is the only light input it gets.
     */
    private void updateDistantMountainsLight() {
        if (distantMountainsMaterial == null) {
            return;
        }

        try {
            SkyInterface sky = app.getGameLogicCore().getSky();
            if (sky == null || sky.getSunDirection() == null) {
                //sky is not there yet (loading phase) - keep the last light
                return;
            }

            //normalize(): getSunDirection() returns the sun's position at the
            //sky-dome scale (thousands of units) and must not be mutated
            Vector3f sunDirection = sky.getSunDirection().normalize();

            distantMountainsMaterial.setVector3("LightDirection", sunDirection);

            //day ramp: full brightness a bit above the horizon line, dimming
            //to the moonlit floor through dusk
            float elevation = FastMath.clamp(
                    (sunDirection.y + 0.05f) / Constants.DISTANT_MOUNTAINS_DUSK_ELEVATION,
                    0f, 1f);
            float brightness = Constants.DISTANT_MOUNTAINS_MIN_BRIGHTNESS
                    + (1f - Constants.DISTANT_MOUNTAINS_MIN_BRIGHTNESS) * elevation;

            distantMountainsMaterial.setFloat("DayBrightness", brightness);

            if (distantFoothillsMaterial != null) {
                //the foothills ride the same sun and day/night ramp as the
                //ring - one atmosphere, one light
                distantFoothillsMaterial.setVector3("LightDirection", sunDirection);
                distantFoothillsMaterial.setFloat("DayBrightness", brightness);
            }
        } catch (Exception e) {
            //defensive, same policy as updateDistantMountains: log once, never
            //break the frame loop
            if (!distantMountainsFailureLogged) {
                distantMountainsFailureLogged = true;
                LOGGER.log(Level.SEVERE, "Unable to update distant mountains light!", e);
            }
        }
    }

    private void updateGpuGrass() {
        if (gpuGrassMaterial == null) {
            return;
        }
        try {
            Spatial playerNode = app.getGameLogicCore().getPlayerCharacter().getNode();
            Vector3f playerPosition = playerNode.getWorldTranslation();
            boolean playerAttached = playerNode.getParent() != null;
            boolean positionFinite = isFinite(playerPosition);

            if (playerAttached && positionFinite) {
                //Normal tracking: the grass circle follows the player and the
                //last valid position is remembered for the death-camera hold.
                gpuGrassLastValidAnchor.set(playerPosition);
                gpuGrassHasValidAnchor = true;
                if (gpuGrassAnchorHolding) {
                    gpuGrassAnchorHolding = false;
                    //fires once per respawn (including a respawn at a different place)
                    LOGGER.info("GPU grass anchor tracking the player again at ("
                            + formatPosition(playerPosition) + ")");
                }
                gpuGrassMaterial.update(app.getTimer().getTimeInSeconds(), playerPosition);
            } else if (gpuGrassHasValidAnchor) {
                //Player node detached (death: the corpse node leaves the scene
                //after the death animation while the death camera observes the
                //spot from above) or the position is not usable (NaN/Infinity
                //would poison every grass vertex). Hold the grass circle at the
                //place of death: the field stays rendered for the death camera,
                //and tracking resumes automatically on respawn.
                if (!gpuGrassAnchorHolding) {
                    gpuGrassAnchorHolding = true;
                    LOGGER.info("GPU grass anchor HOLDING at (" + formatPosition(gpuGrassLastValidAnchor)
                            + ") - " + (playerAttached ? "player position invalid" : "player node detached")
                            + ", grass stays at the place of death");
                }
                gpuGrassMaterial.update(app.getTimer().getTimeInSeconds(), gpuGrassLastValidAnchor);
            }
            //else: no valid anchor yet (loading phase) - keep the shared state
            //untouched instead of feeding (0,0,0) or an invalid position.
            gpuGrassUpdateFailures = 0;
        } catch (Exception e) {
            //player is not available yet (loading phase) - keep last known values,
            //but do not stay fully silent: grass silently not appearing is exactly
            //the class of bug that is impossible to diagnose from the outside
            gpuGrassUpdateFailures++;
            long now = System.nanoTime();
            if (gpuGrassUpdateFailures == 1) {
                LOGGER.log(Level.SEVERE, "GPU grass update failed - grass will not appear while this persists", e);
            } else if (now - gpuGrassLastFailureLogNanos > Constants.GPU_GRASS_DEBUG_LOG_INTERVAL_MS * 1_000_000L) {
                LOGGER.warning("GPU grass update still failing (" + gpuGrassUpdateFailures + " failures): " + e);
            }
            if (gpuGrassUpdateFailures == 1
                    || now - gpuGrassLastFailureLogNanos > Constants.GPU_GRASS_DEBUG_LOG_INTERVAL_MS * 1_000_000L) {
                gpuGrassLastFailureLogNanos = now;
            }
        }
    }

    private static boolean isFinite(Vector3f v) {
        return !Float.isNaN(v.x) && !Float.isNaN(v.y) && !Float.isNaN(v.z)
                && !Float.isInfinite(v.x) && !Float.isInfinite(v.y) && !Float.isInfinite(v.z);
    }

    private static String formatPosition(Vector3f v) {
        return String.format(java.util.Locale.ROOT, "%.1f, %.1f, %.1f", v.x, v.y, v.z);
    }

    private void processPendingTileCaptures() {
        if (tileCapturer != null) {
            //the world map must capture the bare terrain - no grass blades.
            //This happens WITHOUT any global grass on/off switching: the
            //capturer swaps the plain HeightBasedTerrain material onto its
            //isolated CLONE of the tile (see TileTextureCapturer
            //setBareTerrainMaterial / applyBareTerrainMaterial), so the
            //live grass shader state and the player camera are untouched.
            tileCapturer.processPendingSubTileCaptures();  // Process one queued tile per frame
        }
    }
    
    /**
     * Generates the distant mountains (ported from the old codebase): a huge
     * TerrainQuad ring shaped by the horizon.png heightmap texture and
     * splatted through alphamap_horizon.png (snow on the peaks, rock on the
     * slopes, grass at the foot). The ring is unreachable scenery - it
     * follows the player every frame (see #update()), exactly like the sky
     * and the clouds, so it always stays on the horizon. It replaces the
     * billboard approach (@deprecated HorizonBillboardItem).
     *
     * Natural-look treatment (on top of the port): the ring is rendered
     * through the custom MatDefs/Terrain/HorizonTerrain material - the
     * stock Terrain.j3md is fully unlit, which made the old ring read as a
     * flat color band. The material adds aerial perspective (slopes fade
     * toward the haze color with distance), ground haze below eye level
     * (the foot dissolves into the horizon), lambert sun shading with the
     * live sun direction and a dusk-to-night brightness ramp. Slopes also
     * get visible low-frequency rock/snow variation (see
     * Constants#DISTANT_MOUNTAINS_TEXTURE_SCALE), and the splat textures
     * use anisotropic filtering to stay crisp at grazing view angles.
     */
    @Override
    public TerrainQuad generateMountains() {
        Material matTerrain;

        /** 1. Create distantTerrain material and load four textures into it.
         * Same splat pipeline as the old codebase (Alpha map + tri-planar
         * mapping), but through the custom HorizonTerrain material that
         * adds the natural-look shading - see the method comment above. */
        matTerrain = new Material(assetManager, "MatDefs/Terrain/HorizonTerrain.j3md");
        distantMountainsMaterial = matTerrain;

        /** 1.1) Add ALPHA map (for red-blue-green coded splat textures) */
        matTerrain.setTexture("Alpha", assetManager.loadTexture(
                "Textures/Terrain/splat/alphamap_horizon.png"));
        matTerrain.setBoolean("useTriPlanarMapping", true);

        /** 1.2) Add GRASS texture into the red layer (Tex1). Anisotropic
         * filtering keeps the splat textures crisp at the grazing view
         * angles the ring is always seen under. */
        Texture grass = assetManager.loadTexture(
                "Textures/Terrain/splat/grass.jpg");
        grass.setWrap(Texture.WrapMode.Repeat);
        grass.setAnisotropicFilter(8);
        matTerrain.setTexture("Tex1", grass);
        matTerrain.setFloat("Tex1Scale", Constants.DISTANT_MOUNTAINS_TEXTURE_SCALE);

        /** 1.3) Add SNOW texture into the green layer (Tex2) */
        Texture snow = assetManager.loadTexture(
                "Textures/Terrain/splat/snow.jpg");
        snow.setWrap(Texture.WrapMode.Repeat);
        snow.setAnisotropicFilter(8);
        matTerrain.setTexture("Tex2", snow);
        matTerrain.setFloat("Tex2Scale", Constants.DISTANT_MOUNTAINS_TEXTURE_SCALE);

        /** 1.4) Add ROCK texture into the blue layer (Tex3) */
        Texture rock = assetManager.loadTexture(
                "Textures/Terrain/splat/rock.jpg");
        rock.setWrap(Texture.WrapMode.Repeat);
        rock.setAnisotropicFilter(8);
        matTerrain.setTexture("Tex3", rock);
        matTerrain.setFloat("Tex3Scale", Constants.DISTANT_MOUNTAINS_TEXTURE_SCALE);

        /** 1.5) Natural-look parameters of the HorizonTerrain material:
         * aerial perspective toward the haze color, ground haze below eye
         * level, lambert sun shading with its initial light direction and
         * the dusk ramp (both refreshed every frame from DynamicSky, see
         * updateDistantMountainsLight). */
        matTerrain.setColor("HazeColor", Constants.DISTANT_MOUNTAINS_HAZE_COLOR);
        matTerrain.setFloat("HazeStart", Constants.DISTANT_MOUNTAINS_HAZE_START);
        matTerrain.setFloat("HazeEnd", Constants.DISTANT_MOUNTAINS_HAZE_END);
        matTerrain.setFloat("HazeAmount", Constants.DISTANT_MOUNTAINS_HAZE_AMOUNT);
        matTerrain.setFloat("BaseFadeOffset", Constants.DISTANT_MOUNTAINS_BASE_FADE_OFFSET);
        matTerrain.setFloat("BaseFadeRange", Constants.DISTANT_MOUNTAINS_BASE_FADE_RANGE);
        matTerrain.setFloat("Ambient", Constants.DISTANT_MOUNTAINS_AMBIENT);
        matTerrain.setFloat("DayBrightness", 1f);
        //initial direction: late-afternoon sun, replaced by the live value
        //on the first update after the sky is up
        matTerrain.setVector3("LightDirection",
                new Vector3f(0.4f, 0.6f, 0.4f).normalizeLocal());

        /** 2. Create the height map from the horizon ring texture.
         * smooth() softens the texel stair-steps of the image and flatten
         * squares the normalized heights, which keeps the sharp peaks but
         * swallows the foothills - distant ridges instead of a noisy halo. */
        AbstractHeightMap heightmap = null;
        Texture heightMapImage = assetManager.loadTexture(
                "Textures/Terrain/splat/horizon.png");
        heightmap = new ImageBasedHeightMap(heightMapImage.getImage());
        heightmap.load();
        heightmap.smooth(0.65f, 1);
        heightmap.flatten((byte) 2);

        /** 3. Create the actual distantTerrain:
         * 3.1) a TerrainQuad named "Distant Terrain"
         * 3.2) patch size 256+1=257 - horizon-only scenery does not
         *      need walkable-patch granularity: 64 patches per quad
         *      instead of 1024 means 16x fewer draw calls, frustum
         *      culls and LOD updates, while the vertex grid (and with
         *      it the look) is unchanged - only its grouping into
         *      geometries changes
         * 3.3) total size 2048+1=2049 - the 1500x1500 source heightmap
         *      leaves the outer border of the quad at height zero, giving
         *      the ring a flat apron that hides the horizon seam
         * 3.4) the prepared heightmap itself */
        int patchSize = Constants.DISTANT_TERRAIN_PATCH_SIZE;
        distantTerrain = new TerrainQuad(
                "Distant Terrain",
                patchSize,
                2049,
                heightmap.getHeightMap());

        /** 4. We give the distantTerrain its material, position & scale it,
         * rotate it and attach it. The 6:19:6 scale stretches the ring wide:
         * ~12km across and up to ~1.2km tall peaks. The rotation yaws the
         * horseshoe so its open arc faces WEST (the world map's sea body -
         * see Constants#DISTANT_MOUNTAINS_RING_YAW); it rides on the quad
         * itself and is never touched again - updateDistantMountains()
         * only ever sets the translation - so the gap keeps its compass
         * bearing for the whole session. The non-uniform scale no longer
         * needs to be fed to the material: the lambert term now uses the
         * engine's normal matrix, which carries the scale AND this
         * rotation automatically (see HorizonTerrain.vert). */
        float ringScaleXZ = 6f;
        float ringScaleY = 19f;

        distantTerrain.setMaterial(matTerrain);
        distantTerrain.setLocalTranslation(0, Constants.DISTANT_MOUNTAINS_HEIGHT_OFFSET, 0);
        distantTerrain.setLocalScale(ringScaleXZ, ringScaleY, ringScaleXZ);
        distantTerrain.setLocalRotation(
                new Quaternion().fromAngles(0f, Constants.DISTANT_MOUNTAINS_RING_YAW, 0f));

        /** 5. The LOD (level of detail) depends on where the camera is:
         * a DistantTerrainLodCalculator keeps the distance-to-LOD mapping
         * the ring was verified with (its ladder matches the old implicit
         * default DistanceLodCalculator(65, 2.7f)) but collapses flat
         * patches and patches that never emerge to the coarsest LOD, so
         * the underwater interior and the zero apron stop rendering at
         * full detail under the player's feet - see its class comment for
         * why the stock PerspectiveLodCalculator does not fit these
         * quads. */
        TerrainLodControl control = new TerrainLodControl(distantTerrain, app.getCamera());
        control.setLodCalculator(new DistantTerrainLodCalculator(
                Constants.DISTANT_TERRAIN_PATCH_SIZE,
                Constants.DISTANT_MOUNTAINS_LOD_MULTIPLIER,
                Constants.DISTANT_MOUNTAINS_LOD_UNDERWATER_HEIGHT,
                Constants.DISTANT_TERRAIN_MAX_APPLIED_LOD));
        distantTerrain.addControl(control);
        distantTerrain.setLocked(true);

        /** 6. The ring never takes part in the shadow pass: it is sky-like
         * scenery, the unlit material cannot receive shadows anyway, and a
         * 12km shadow caster only wastes shadow-map texels while risking
         * acne bands smeared over the playfield. Sun shading is done in
         * the material itself (see updateDistantMountainsLight). */
        distantTerrain.setShadowMode(RenderQueue.ShadowMode.Off);

        return distantTerrain;
    }

    /**
     * Generates the distant foothills: a second player-following TerrainQuad
     * with low rolling green hills and a baked treeline, closing the water
     * gap between the playfield edge and the distant mountains on the
     * horseshoe's mountain arcs. The open sea arc of the horseshoe stays
     * open - its wedge of the heightmap is painted at height zero, so it
     * stays 80 units below the water plane and never shows.
     *
     * It shares the ring's image space and pipeline (same 1500px heightmap
     * laid out with the same 6-unit XZ scale, so the painted arcs align
     * with the mountains by construction), but keeps its own gentle Y
     * scale (see Constants#DISTANT_FOOTHILLS_SCALE_Y): the full heightmap
     * range then spans ~0-110m of rolling hills instead of ring-scale
     * peaks, and the annulus needs no flatten() - the heights are
     * authored directly in the texture (see
     * generate_foothills_textures.py (delivered with this change),
     * which derives the
     * mountain-arc mask from horizon.png itself, so re-running it
     * re-aligns the hills with any horizon.png edits).
     *
     * The same HorizonTerrain material shades the hills (aerial
     * perspective, ground haze at the shore, sun shading, day/night ramp).
     * The haze color/window/amount are deliberately the ring's constants:
     * it is the same air, and the shared values make the two quads blend
     * where they meet at the roots.
     */
    @Override
    public TerrainQuad generateFoothills() {
        /** 1. Same splat pipeline as the ring, through the same
         * HorizonTerrain material so the hills get the identical
         * haze/sun/day-night treatment. */
        Material matTerrain = new Material(assetManager, "MatDefs/Terrain/HorizonTerrain.j3md");
        distantFoothillsMaterial = matTerrain;

        /** 1.1) Add ALPHA map: grass base, forest band toward the mountain
         * roots (the baked treeline), rock accents on the highest
         * shoulders. */
        matTerrain.setTexture("Alpha", assetManager.loadTexture(
                "Textures/Terrain/splat/alphamap_foothills.png"));
        matTerrain.setBoolean("useTriPlanarMapping", true);

        /** 1.2) Add GRASS texture into the red layer (Tex1) - the very
         * texture the ring splats at its foot, so both quads tile the
         * same grass where they meet at the roots. */
        Texture grass = assetManager.loadTexture(
                "Textures/Terrain/splat/grass.jpg");
        grass.setWrap(Texture.WrapMode.Repeat);
        grass.setAnisotropicFilter(8);
        matTerrain.setTexture("Tex1", grass);
        matTerrain.setFloat("Tex1Scale", Constants.DISTANT_FOOTHILLS_TEXTURE_SCALE);

        /** 1.3) Add FOREST canopy texture into the green layer (Tex2):
         * the baked treeline - dark distant forest on the hills toward
         * the mountain roots (see generate_foothills_textures.py
         * for how the alpha channel places it). */
        Texture forest = assetManager.loadTexture(
                "Textures/Terrain/splat/forest.png");
        forest.setWrap(Texture.WrapMode.Repeat);
        forest.setAnisotropicFilter(8);
        matTerrain.setTexture("Tex2", forest);
        matTerrain.setFloat("Tex2Scale", Constants.DISTANT_FOOTHILLS_TEXTURE_SCALE);

        /** 1.4) Add ROCK texture into the blue layer (Tex3) for the
         * occasional shoulder poking through the green. */
        Texture rock = assetManager.loadTexture(
                "Textures/Terrain/splat/rock.jpg");
        rock.setWrap(Texture.WrapMode.Repeat);
        rock.setAnisotropicFilter(8);
        matTerrain.setTexture("Tex3", rock);
        matTerrain.setFloat("Tex3Scale", Constants.DISTANT_FOOTHILLS_TEXTURE_SCALE);

        /** 1.5) Natural-look parameters: the haze color, window and
         * amount are the ring's constants on purpose (one atmosphere for
         * both quads - see the method comment); only the ground haze at
         * the shore uses the foothills' own constants. The live sun and
         * brightness values are refreshed every frame (see
         * updateDistantMountainsLight). */
        matTerrain.setColor("HazeColor", Constants.DISTANT_MOUNTAINS_HAZE_COLOR);
        matTerrain.setFloat("HazeStart", Constants.DISTANT_MOUNTAINS_HAZE_START);
        matTerrain.setFloat("HazeEnd", Constants.DISTANT_MOUNTAINS_HAZE_END);
        matTerrain.setFloat("HazeAmount", Constants.DISTANT_MOUNTAINS_HAZE_AMOUNT);
        matTerrain.setFloat("BaseFadeOffset", Constants.DISTANT_FOOTHILLS_BASE_FADE_OFFSET);
        matTerrain.setFloat("BaseFadeRange", Constants.DISTANT_FOOTHILLS_BASE_FADE_RANGE);
        matTerrain.setFloat("Ambient", Constants.DISTANT_MOUNTAINS_AMBIENT);
        matTerrain.setFloat("DayBrightness", 1f);
        //initial direction: late-afternoon sun, replaced by the live value
        //on the first update after the sky is up
        matTerrain.setVector3("LightDirection",
                new Vector3f(0.4f, 0.6f, 0.4f).normalizeLocal());

        /** 2. Create the height map from the foothills annulus texture.
         * Only smooth() runs here: unlike the ring there is no flatten()
         * to square the heights - the annulus is authored directly at hill
         * scale, and squaring would swallow exactly the gentle relief it
         * exists to provide. */
        AbstractHeightMap heightmap = null;
        Texture heightMapImage = assetManager.loadTexture(
                "Textures/Terrain/splat/foothills.png");
        heightmap = new ImageBasedHeightMap(heightMapImage.getImage());
        heightmap.load();
        heightmap.smooth(0.65f, 1);

        /** 3. Create the actual foothills quad: same patch size and the
         * same 2049/1500px arrangement as the ring, so the two heightmaps
         * map onto identical world footprints and the annulus aligns with
         * the mountain frame by construction. The 256+1 patch size
         * matches the ring's horizon-only granularity (64 patches, 16x
         * fewer geometries than the old 65-vertex patch grid). */
        int patchSize = Constants.DISTANT_TERRAIN_PATCH_SIZE;
        distantFoothills = new TerrainQuad(
                "Distant Foothills",
                patchSize,
                2049,
                heightmap.getHeightMap());

        /** 4. We give the foothills their material, position, scale and
         * rotation: the 6-unit XZ scale matches the ring (same world span,
         * 1 px = 6 units), while the gentle 2-unit Y scale keeps the annulus
         * rolling hills. The rotation is the ring's own yaw
         * (DISTANT_MOUNTAINS_RING_YAW): the foothills annulus is derived
         * from horizon.png's mountain arcs, so rotating both quads by the
         * same angle keeps the hills glued to the mountain sides and the
         * open arc aligned with the ring's sea gap - both quads always
         * pivot together as one scenery rig. */
        float hillScaleXZ = Constants.DISTANT_FOOTHILLS_SCALE_XZ;
        float hillScaleY = Constants.DISTANT_FOOTHILLS_SCALE_Y;

        distantFoothills.setMaterial(matTerrain);
        distantFoothills.setLocalTranslation(0, Constants.DISTANT_FOOTHILLS_HEIGHT_OFFSET, 0);
        distantFoothills.setLocalScale(hillScaleXZ, hillScaleY, hillScaleXZ);
        distantFoothills.setLocalRotation(
                new Quaternion().fromAngles(0f, Constants.DISTANT_MOUNTAINS_RING_YAW, 0f));

        /** 5. The LOD (level of detail) depends on where the camera is:
         * the same DistantTerrainLodCalculator scheme as the ring (see
         * #generateMountains) with the foothills' own gentler ladder
         * multiplier and underwater threshold: the smooth low-curvature
         * hills and the submerged annulus interior collapse to the
         * coarsest LOD levels where they are invisible. */
        TerrainLodControl control = new TerrainLodControl(distantFoothills, app.getCamera());
        control.setLodCalculator(new DistantTerrainLodCalculator(
                Constants.DISTANT_TERRAIN_PATCH_SIZE,
                Constants.DISTANT_FOOTHILLS_LOD_MULTIPLIER,
                Constants.DISTANT_FOOTHILLS_LOD_UNDERWATER_HEIGHT,
                Constants.DISTANT_TERRAIN_MAX_APPLIED_LOD));
        distantFoothills.addControl(control);
        distantTerrain.setLocked(true);

        /** 6. No shadow pass, same policy as the ring: sky-like scenery,
         * the unlit material cannot receive shadows anyway, and sun
         * shading happens in the material itself. */
        distantFoothills.setShadowMode(RenderQueue.ShadowMode.Off);

        return distantFoothills;
    }

    @Override
    public int getRigidBodiesSize() {
        return rigidBodiesSize;
    }

    @Override
    public TileTextureCapturer getTileCapturer() {
        return tileCapturer;
    }
}
