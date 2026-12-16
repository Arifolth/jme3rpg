/**
 * ANJRpg - an open source Role Playing Game written in Java.
 * Copyright (C) 2014 - 2026 Alexander Nilov
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package ru.arifolth.anjrpg;

import com.jme3.app.Application;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.texture.Texture;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.util.BufferUtils;
import com.jme3.bounding.BoundingBox;
import com.jme3.light.DirectionalLight;
import com.jme3.light.AmbientLight;
import com.jme3.water.WaterFilter;
import ru.arifolth.anjrpg.interfaces.ANJRpgInterface;
import ru.arifolth.anjrpg.interfaces.GameLogicCoreInterface;
import ru.arifolth.anjrpg.interfaces.camera.FollowCameraInterface;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Captures terrain tiles as textures for world map display.
 *
 * <p><b>How a sub-tile is captured.</b> The TerrainGrid tile quad passed to
 * {@link #syncCaptureTileTextures(Spatial, String)} lives INSIDE the grid:
 * its world footprint is {@code ((terrainSize+1)/2 - 1) * TERRAIN_SCALE}
 * world units (jME TerrainGrid: quadSize = (terrainSize+1)/2, cell span =
 * (quadSize-1) * grid scale) - e.g. MED: 256*2 = 512 world units, split
 * into four 256x256 sub-tile quadrants. The tile is cloned
 * into an isolated scene <b>together with its full world transform</b>
 * (translation, rotation, scale) - the clone therefore occupies exactly the
 * same world rectangle as the live tile - and an orthographic camera frames
 * the requested sub-tile quadrant of the tile's WORLD bounding box. The
 * readback needs no cropping: the GL readback (bottom-up rows) is converted
 * to an AWT image with one well-defined column mirror, which stores every
 * sub-tile texture in the CANONICAL map orientation (GL-verified with
 * compass-colored ground markers):
 * <b>Image row 0 = world -Z (North) edge, Image column 0 = world -X
 * (West) edge</b>
 * (buffer row 0 is the GL readback row that carries world -Z - verified
 * against the real capture artifacts by pixel analysis; in jME, buffer
 * row 0 = texture V=0 = the quad BOTTOM, so the world map flips the
 * quad V once to stand the tiles North-up).
 * WorldMapState then draws that image with plain U + flipped V - so
 * the final map shows the TRUE game-compass layout (North = world -Z
 * on top, East = world +X on the right), verified against
 * CompassState.calculateCompassOffset and the compass_brass_wheel.png
 * strip layout (N@U0, E@U.25, S@U.5, W@U.75).</p>
 *
 * <p><b>Grass-free tiles without touching the live grass.</b> The capture
 * renders the CLONE with the plain terrain material (no GPU grass shell
 * passes) - see {@link #setBareTerrainMaterial(Material)}. The live
 * terrain, its grass material and whatever the player camera sees are
 * never modified; there is no global grass on/off switching anywhere.</p>
 *
 * <p><b>What was wrong before (the bugs this rewrite fixes).</b></p>
 * <ul>
 *   <li><b>Wrong proportions / broken water:</b> the clone was attached to
 *   the isolated scene WITHOUT the grid's world transform, so it rendered
 *   half-size, half-offset and 100 units high in Y (the grid's local scale
 *   and Y translation were lost) while the camera was framed in world
 *   units - camera and scene lived in two different coordinate systems, and
 *   the water plane missed the cloned terrain entirely.</li>
 *   <li><b>Double crop:</b> the camera already framed the sub-tile
 *   quadrant, then a leftover quadrant-crop plus a 2x upscale threw away
 *   three quarters of the correct image (the old "capture whole tile, crop
 *   quadrant" approach's remains).</li>
 *   <li><b>Gray map tiles:</b> any exception in a capture left the tile
 *   without a texture at all (null follow-camera or water filter during
 *   loading, transient GL errors from the nested renderViewPort passes).
 *   The capture now survives a missing water filter (renders without it),
 *   a missing follow-camera, and retries itself once before giving up.</li>
 *   <li><b>Frame stalls (lags when new regions load):</b> every capture
 *   re-created its FilterPostProcessor and WaterFilter and rendered the
 *   viewport FIVE times (4 warm-ups + 1). The offscreen pipeline (viewport,
 *   FPP, water filter, framebuffer) is now created once and reused, so a
 *   capture costs a single render pass (plus the water reflection pass).
 *   Tiles that already have their four sub-tiles cached (the TerrainGrid
 *   re-attaches cached tiles when the player moves back) are skipped
 *   entirely.</li>
 * </ul>
 */
public class TileTextureCapturer {
    private static final Logger LOGGER = Logger.getLogger(TileTextureCapturer.class.getName());

    /** Output resolution of one sub-tile texture (pixels per edge). */
    private static final int SUBTILE_RESOLUTION = 512;

    /**
     * Extra renders for the very first capture through the (freshly
     * initialized) post-processor: frame 1 initializes the FPP's buffers,
     * frame 2 gives the WaterFilter its reflection pass - only then is the
     * composite complete. Reused afterwards for every following capture.
     */
    private static final int FIRST_CAPTURE_WARMUP_RENDERS = 2;

    /** One retry per sub-tile before the tile is left to the gray fallback. */
    private static final int MAX_ATTEMPTS = 2;

    private final Application app;
    private final GameLogicCoreInterface gameLogicCore;
    /**
     * The player's follow camera - it is disabled while the capture borrows
     * the render thread, so it must not react to the offscreen viewport
     * camera. May be null during early loading; the capture is null-safe.
     */
    private final FollowCameraInterface camera;

    private WaterFilter mainWaterFilter; // Reference to the main water filter

    //The plain terrain material (without the GPU grass shell passes) the
    //tiles are captured with. It is swapped onto the CAPTURE CLONE only:
    //the live terrain, its grass material and whatever the player camera
    //sees are never touched - no global grass on/off switching involved.
    private Material bareTerrainMaterial;

    // ===== reusable offscreen pipeline (created lazily, ONE per capturer) =====
    private ViewPort offscreenView;
    private FilterPostProcessor offscreenFpp;
    private WaterFilter offscreenWaterFilter;
    private FrameBuffer offscreenFb;
    private Texture2D offscreenTexture;
    /** Water reflection holder: the per-capture isolated scene is attached under it. */
    private Node reflectionHolder;
    private boolean pipelineCreated;
    private boolean pipelineInitialized;
    private boolean firstCaptureDone;

    // Add a new queue for sub‑tile capture tasks
    private final Queue<SubTileCaptureTask> subTileCaptureQueue = new ConcurrentLinkedQueue<>();

    // Task definition
    private static class SubTileCaptureTask {
        final Spatial spatial;
        final int subX;
        final int subZ;
        final String subTileId;
        int attempts;

        SubTileCaptureTask(Spatial spatial, int subX, int subZ, String subTileId) {
            this.spatial = spatial;
            this.subX = subX;
            this.subZ = subZ;
            this.subTileId = subTileId;
        }
    }

    /**
     * Lag‑free synchronous capture: enqueues four sub‑tile tasks to be processed
     * one per frame on the render thread. Re-attached cached tiles whose four
     * sub-tiles are already in the texture cache are skipped (the TerrainGrid
     * re-attaches tiles when the player moves back into a cell).
     */
    public void syncCaptureTileTextures(Spatial spatial, String baseTileId) {
        if (spatial == null || baseTileId == null || baseTileId.isEmpty()) {
            LOGGER.warning("Invalid spatial or baseTileId for texture capture");
            return;
        }

        String[] parts = baseTileId.replace("tile_", "").split("_");
        if (parts.length != 2) {
            LOGGER.warning("Invalid base tile ID format: " + baseTileId);
            return;
        }

        try {
            int baseX = Integer.parseInt(parts[0]);
            int baseZ = Integer.parseInt(parts[1]);

            for (int subX = 0; subX < 2; subX++) {
                for (int subZ = 0; subZ < 2; subZ++) {
                    String subTileId = String.format("tile_%d_%d_sub_%d_%d", baseX, baseZ, subX, subZ);
                    if (gameLogicCore.getTextureCache().getTexture(subTileId).isPresent()) {
                        continue; // already captured - content is deterministic per cell
                    }
                    subTileCaptureQueue.offer(new SubTileCaptureTask(spatial, subX, subZ, subTileId));
                }
            }

        } catch (NumberFormatException e) {
            LOGGER.log(Level.SEVERE, "Failed to parse tile coordinates: " + baseTileId, e);
        }
    }

    /**
     * Process one sub‑tile capture per frame (called from simpleUpdate).
     * This spreads the workload and keeps the UI responsive.
     */
    public void processPendingSubTileCaptures() {
        SubTileCaptureTask task = subTileCaptureQueue.poll();
        if (task != null) {
            captureSingleSubTile(task);
        }
    }

    public TileTextureCapturer(Application app) {
        this.app = app;
        this.gameLogicCore = ((ANJRpgInterface) app).getGameLogicCore();
        this.camera = gameLogicCore != null ? gameLogicCore.getFreeFollowCamera() : null;

        mkWorldMapDir();
    }

    private void mkWorldMapDir() {
        try {
            Files.createDirectories(Paths.get("./WorldMap"));
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Failed to create WorldMap directory", e);
        }
    }

    // =====================================================================
    // capture
    // =====================================================================

    private void captureSingleSubTile(SubTileCaptureTask task) {
        String subTileId = task.subTileId;
        try {
            if (camera != null) {
                camera.setEnabled(false);
            }

            BoundingBox parentBounds = (BoundingBox) task.spatial.getWorldBound();
            if (parentBounds == null) {
                LOGGER.warning("Spatial has no valid bounds: " + subTileId + ", skipping capture");
                return;
            }

            // Sub-tile quadrant in WORLD units: half of the base tile.
            Vector3f parentCenter = parentBounds.getCenter(new Vector3f());
            Vector3f parentExtent = parentBounds.getExtent(new Vector3f());
            float subHalfX = parentExtent.x / 2.0f;
            float subHalfZ = parentExtent.z / 2.0f;

            // sub 0 = the negative half (west / north), sub 1 = the positive
            // half - matches the world map's worldSubX & 1 convention.
            float subCenterX = parentCenter.x + (task.subX == 0 ? -subHalfX : subHalfX);
            float subCenterZ = parentCenter.z + (task.subZ == 0 ? -subHalfZ : subHalfZ);
            Vector3f subTileCenter = new Vector3f(subCenterX, parentCenter.y, subCenterZ);

            // Isolated scene: the clone keeps the tile's WORLD transform, so
            // it occupies exactly the world rectangle the camera frames and
            // sits at the right height for the water plane.
            Node isolatedScene = buildIsolatedScene(task.spatial);

            ensureOffscreenPipeline(isolatedScene);

            Camera subTileCam = createCameraForSubTile(subTileCenter, subHalfX, subHalfZ,
                    parentCenter, parentExtent);

            renderOffscreenView(subTileCam);

            // Read framebuffer and store the sub-tile texture
            ByteBuffer byteBuffer = BufferUtils.createByteBuffer(
                    SUBTILE_RESOLUTION * SUBTILE_RESOLUTION * 4);
            app.getRenderManager().getRenderer().readFrameBuffer(offscreenFb, byteBuffer);

            Image image = new Image(Image.Format.RGBA8, SUBTILE_RESOLUTION,
                    SUBTILE_RESOLUTION, byteBuffer);
            Texture2D subTileTexture = toNorthUpTexture(image, subTileId);

            gameLogicCore.getTextureCache().storeTexture(subTileId, subTileTexture);
            firstCaptureDone = true;

        } catch (Exception e) {
            task.attempts++;
            if (task.attempts < MAX_ATTEMPTS) {
                // transient failure (GL state hiccups from the nested render
                // passes, loading-phase races): retry on a later frame
                LOGGER.log(Level.WARNING, "Retrying sub-tile capture " + subTileId
                        + " after failure", e);
                subTileCaptureQueue.offer(task);
            } else {
                LOGGER.log(Level.SEVERE, "Failed to capture sub-tile " + subTileId
                        + " (giving up after " + task.attempts + " attempts)", e);
            }
        } finally {
            if (camera != null) {
                camera.setEnabled(true);
            }
        }
    }

    /**
     * Clones the tile into a fresh scene, carrying the tile's WORLD
     * transform onto the clone (the old code attached the raw clone, which
     * dropped the TerrainGrid's scale and Y translation - the root cause of
     * the wrong proportions and the missing water).
     */
    private Node buildIsolatedScene(Spatial spatial) {
        Spatial clonedSpatial = spatial.clone(false);
        clonedSpatial.removeFromParent();
        clonedSpatial.setLocalTranslation(spatial.getWorldTranslation());
        clonedSpatial.setLocalRotation(spatial.getWorldRotation());
        clonedSpatial.setLocalScale(spatial.getWorldScale());
        clonedSpatial.updateGeometricState();

        //capture the bare terrain: swap the (possibly grass-wrapped)
        //terrain material for the plain material on the CLONE only - the
        //clone lives in its own offscreen scene, so the live tile, its
        //grass rendering, the grass shader state and everything the
        //player camera sees stay untouched
        applyBareTerrainMaterial(clonedSpatial);

        Node isolatedScene = new Node("IsolatedSubTileScene");
        isolatedScene.attachChild(clonedSpatial);

        // Lighting: the terrain material is height-based but the water
        // reflection needs a sun, keep the same light rig as before.
        DirectionalLight sun = new DirectionalLight();
        sun.setDirection(new Vector3f(-0.5f, -1.0f, -0.5f).normalizeLocal());
        sun.setColor(ColorRGBA.White.mult(1.0f));
        isolatedScene.addLight(sun);

        AmbientLight ambient = new AmbientLight();
        ambient.setColor(ColorRGBA.White.mult(0.6f));
        isolatedScene.addLight(ambient);

        isolatedScene.updateLogicalState(0.016f);
        isolatedScene.updateGeometricState();
        return isolatedScene;
    }

    /**
     * Creates the reusable offscreen pipeline once: viewport, framebuffer,
     * post-processor and water filter. Later captures only swap the isolated
     * scene and re-aim the camera - no per-capture FPP re-initialization.
     */
    private void ensureOffscreenPipeline(Node isolatedScene) {
        RenderManager renderManager = app.getRenderManager();

        if (!pipelineCreated) {
            offscreenTexture = new Texture2D(SUBTILE_RESOLUTION, SUBTILE_RESOLUTION, Image.Format.RGBA8);
            offscreenTexture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
            offscreenTexture.setMagFilter(Texture.MagFilter.Bilinear);

            offscreenFb = new FrameBuffer(SUBTILE_RESOLUTION, SUBTILE_RESOLUTION, 1);
            offscreenFb.setDepthBuffer(Image.Format.Depth);
            offscreenFb.addColorTexture(offscreenTexture);

            offscreenView = renderManager.createMainView("CaptureViewPort",
                    new Camera(SUBTILE_RESOLUTION, SUBTILE_RESOLUTION));
            offscreenView.setClearFlags(true, true, true);
            offscreenView.setBackgroundColor(new ColorRGBA(0.15f, 0.15f, 0.15f, 1.0f));
            offscreenView.setOutputFrameBuffer(offscreenFb);

            // The water filter renders the isolated scene's reflection; it is
            // fed with the main filter's look parameters when available.
            reflectionHolder = new Node("CaptureReflectionHolder");
            if (mainWaterFilter != null) {
                offscreenFpp = new FilterPostProcessor(app.getAssetManager());
                offscreenWaterFilter = new WaterFilter();
                offscreenWaterFilter.setReflectionScene(reflectionHolder);
                offscreenWaterFilter.setWaterHeight(mainWaterFilter.getWaterHeight());
                offscreenWaterFilter.setCausticsTexture(mainWaterFilter.getCausticsTexture());
                offscreenWaterFilter.setLightDirection(mainWaterFilter.getLightDirection());
                offscreenWaterFilter.setWaterColor(mainWaterFilter.getWaterColor());
                offscreenWaterFilter.setDeepWaterColor(mainWaterFilter.getDeepWaterColor());
                offscreenFpp.addFilter(offscreenWaterFilter);
                offscreenView.addProcessor(offscreenFpp);
            }
            pipelineCreated = true;
        }

        // swap the per-capture scene under both the viewport and the
        // water reflection holder (a previous scene may still be attached)
        if (offscreenView.getScenes().size() > 0) {
            for (Spatial old : offscreenView.getScenes()) {
                offscreenView.detachScene(old);
            }
        }
        offscreenView.attachScene(isolatedScene);
        if (offscreenWaterFilter != null) {
            offscreenWaterFilter.setReflectionScene(reflectionHolder);
            reflectionHolder.attachChild(isolatedScene);
            reflectionHolder.updateGeometricState();
        }

        if (!pipelineInitialized && offscreenFpp != null) {
            // Explicitly initialize the FPP (after the scene is attached:
            // WaterFilter.initFilter reads vp.getScenes().get(0)): jME 3.10's
            // render pipeline initializes processors lazily during a full
            // RenderManager.render() pass, and these captures render the
            // viewport MANUALLY mid-frame - without this call the FPP never
            // activates and the captures come out without water.
            offscreenFpp.initialize(renderManager, offscreenView);
            pipelineInitialized = true;
        }
    }

    /**
     * Renders the offscreen viewport. The very first capture after the FPP
     * was created needs the warm-up renders (FPP buffer initialization +
     * water reflection pass); reused-pipeline captures need exactly one.
     */
    private void renderOffscreenView(Camera cam) {
        RenderManager renderManager = app.getRenderManager();
        offscreenView.getCamera().copyFrom(cam);

        int warmups = firstCaptureDone ? 0 : FIRST_CAPTURE_WARMUP_RENDERS;
        try {
            for (int i = 0; i < warmups; i++) {
                renderManager.renderViewPort(offscreenView, 0.016f);
            }
            renderManager.renderViewPort(offscreenView, 0.016f);
        } finally {
            // keep FPP/FB/viewport alive for reuse - only unregister the view
            // so it does not render every frame from now on
            renderManager.removeMainView(offscreenView);
        }
    }

    /**
     * Orthographic top-down camera for one sub-tile quadrant.
     *
     * <p>The rotation is set EXPLICITLY (pitch +90 degrees) instead of
     * lookAt() with UNIT_Y up: lookAt straight down is the degenerate
     * direction-parallel-to-up case whose fallback axes are
     * driver-of-luck. With fromAngles(+90deg, 0, 0) (camera-probe
     * verified): forward = -Y (straight down), image top = world +Z
     * (South), image bottom = world -Z (North), image left = world +X
     * (East), image right = world -X (West) - i.e. the RAW render is
     * South-up/East-left, 180 degrees off the desired map. The bottom-up
     * GL readback then stores the world -Z (North) edge in buffer row 0
     * (pixel-verified on the real capture artifacts), and
     * toNorthUpTexture's single column mirror fixes the X axis.</p>
     */
    private Camera createCameraForSubTile(Vector3f subTileCenter, float subHalfX, float subHalfZ,
                                           Vector3f parentCenter, Vector3f parentExtent) {
        Camera cam = new Camera(SUBTILE_RESOLUTION, SUBTILE_RESOLUTION);

        // Above every terrain height of the tile, with a margin
        float height = parentCenter.y + parentExtent.y + Math.max(subHalfX, subHalfZ) * 0.5f + 64f;
        cam.setLocation(new Vector3f(subTileCenter.x, height, subTileCenter.z));
        cam.setRotation(new Quaternion().fromAngles(FastMath.HALF_PI, 0f, 0f));

        cam.setParallelProjection(true);
        // near/far must span the water plane and the seabed below the camera
        float near = 0.1f;
        float far = height - (parentCenter.y - parentExtent.y) + 512f;
        cam.setFrustum(near, far, -subHalfX, subHalfX, subHalfZ, -subHalfZ);

        return cam;
    }

    // =====================================================================
    // image conversion
    // =====================================================================

    /**
     * Converts the GL readback into the stored texture.
     *
     * <p>The fromAngles(+90deg) top-down camera renders with image left =
     * world +X (East) and image right = world -X (West) - verified with
     * the jME camera projection probe and pixel analysis of the real
     * capture artifacts. GL readbacks are bottom-up, so the raw buffer has
     * row 0 = world -Z edge (North edge, the GL bottom row) and column 0
     * = world +X edge (East edge, the raw left column). Mirroring the
     * columns once yields the stored orientation the world map composites
     * coherently
     * with (verified 0.95 correlation against the ground
     * truth): U=0 = world -X (West) at the quad left, U=1 = world +X
     * (East) at the quad right, buffer row 0 = world -Z (North) - jME
     * renders buffer row 0 at V=0 = the quad bottom, so the world map
     * flips the quad's V coordinates ONCE to stand the image upright
     * (North at the top). No quadrant cropping, no row flip, no U-flip
     * in the world map.</p>
     */
    private Texture2D toNorthUpTexture(Image jmeImage, String subTileId) {
        ByteBuffer buffer = jmeImage.getData(0);
        int width = jmeImage.getWidth();
        int height = jmeImage.getHeight();
        buffer.rewind();

        java.awt.image.BufferedImage bufferedImage =
                new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                // column mirror: stored column 0 = buffer's LAST column
                int srcX = width - 1 - x;
                int i = (y * width + srcX) * 4;
                int r = buffer.get(i) & 0xFF;
                int g = buffer.get(i + 1) & 0xFF;
                int b = buffer.get(i + 2) & 0xFF;
                int a = buffer.get(i + 3) & 0xFF;
                bufferedImage.setRGB(x, y, (a << 24) | (r << 16) | (g << 8) | b);
            }
        }

        int w = bufferedImage.getWidth();
        int h = bufferedImage.getHeight();
        ByteBuffer newBuffer = BufferUtils.createByteBuffer(w * h * 4);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = bufferedImage.getRGB(x, y);
                newBuffer.put((byte) ((argb >> 16) & 0xFF)); // R
                newBuffer.put((byte) ((argb >> 8) & 0xFF));  // G
                newBuffer.put((byte) (argb & 0xFF));         // B
                newBuffer.put((byte) ((argb >> 24) & 0xFF)); // A
            }
        }
        newBuffer.flip();

        Image finalImage = new Image(Image.Format.RGBA8, w, h, newBuffer);
        return new Texture2D(finalImage);
    }

    /**
     * Supplies the plain terrain material used for the tile captures (the
     * material WITHOUT the GPU grass shell passes) - see
     * {@link #applyBareTerrainMaterial(Spatial)}.
     */
    public void setBareTerrainMaterial(Material bareTerrainMaterial) {
        this.bareTerrainMaterial = bareTerrainMaterial;
    }

    /**
     * Replaces the material of every geometry under the given spatial with
     * the bare terrain material (the plain HeightBasedTerrain material - no
     * GPU grass shell passes, so no grass blades end up in the world map
     * tiles; the terrain textures themselves already paint the green that
     * represents grass on the map).
     *
     * MUST only ever be called on a CLONED capture spatial: the clone is
     * rendered detached in its own isolated offscreen scene, while the
     * original tile keeps its (possibly grass-wrapped) material and keeps
     * rendering for the player camera exactly as before.
     */
    private void applyBareTerrainMaterial(Spatial spatial) {
        if (bareTerrainMaterial == null) {
            //no bare material supplied (terrain built without one) -
            //capture whatever the tile carries, as before
            return;
        }
        applyMaterialRecursively(spatial, bareTerrainMaterial);
    }

    private void applyMaterialRecursively(Spatial spatial, Material material) {
        if (spatial instanceof Geometry) {
            spatial.setMaterial(material);
        } else if (spatial instanceof Node) {
            for (Spatial child : ((Node) spatial).getChildren()) {
                applyMaterialRecursively(child, material);
            }
        }
    }

    public void setMainWaterFilter(WaterFilter waterFilter) {
        this.mainWaterFilter = waterFilter;
    }
}
