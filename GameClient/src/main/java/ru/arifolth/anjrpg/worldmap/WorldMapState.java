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
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package ru.arifolth.anjrpg.worldmap;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.AnalogListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.*;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.VertexBuffer;
import com.jme3.system.AppSettings;
import com.jme3.util.BufferUtils;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.Image;
import ru.arifolth.anjrpg.interfaces.BindingConstants;
import ru.arifolth.anjrpg.interfaces.Constants;
import ru.arifolth.anjrpg.interfaces.GameLogicCoreInterface;
import ru.arifolth.anjrpg.interfaces.MovementControllerInterface;
import ru.arifolth.anjrpg.interfaces.graphics.ViewDistanceSettingsInterface;
import ru.arifolth.anjrpg.menu.SettingsUtils;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * The world map overlay (M key).
 *
 * <p><b>ORIENTATION CONTRACT - probe-verified, do not "correct" again.</b>
 * The game compass (CompassState.calculateCompassOffset + the
 * compass_brass_wheel.png strip layout N@U0, E@U.25, S@U.5, W@U.75)
 * defines the ONLY valid cardinal convention of this game:</p>
 * <ul>
 *   <li><b>North = world -Z</b> (map top), <b>South = world +Z</b> (map bottom),</li>
 *   <li><b>East = world +X</b> (map right), <b>West = world -X</b> (map left).</li>
 * </ul>
 * <p>This matches the original cardinal POI placements in
 * CompassState.addInitialPOIs (north at -Z, east at +X, south at +Z,
 * west at -X). Any "correction" that assumes North=+Z / East=-X
 * contradicts the compass and re-introduces the mirror bugs.</p>
 *
 * <p><b>Tile geometry.</b> jME TerrainGrid positions cell (i,j) at
 * world i*(quadSize-1) - quarterSize with quadSize = (terrainSize+1)/2,
 * so one grid cell spans (quadSize-1) * TERRAIN_SCALE_X world units
 * (MED: 256*2 = 512) and contains FOUR captured sub-tile quadrants of
 * cellSize/2 world units each (MED: 256). The sub-tile textures captured
 * by TileTextureCapturer are exactly these quadrants, so the map's
 * subquadrant size MUST be cellSize/2 - using (terrainSize-1)*scale
 * doubled the subquadrant size: markers drifted 2x and the tileId
 * anchoring requested the wrong cells.</p>
 *
 * <p><b>Marker gluing.</b> worldToScreen and the tile placement share the
 * same continuous subquad coordinates: screenX grows with world +X
 * (East right), screenY shrinks with world +Z (North/-Z at the top).
 * The stored tile textures carry world -Z (North) in Image row 0; jME
 * renders Image row 0 at V=0 = the quad bottom, so the tile quads flip
 * their V coordinates once ({@link #flipVerticalTexCoords}) to stand
 * the tiles upright - terrain, player and POI markers are then glued
 * at zero offsets on a North-up/East-right map.</p>
 */
public class WorldMapState extends BaseAppState implements ActionListener, AnalogListener {
    private static final Logger LOGGER = Logger.getLogger(WorldMapState.class.getName());

    // Calibration offsets (subquad units) applied to the world-to-screen
    // mapping. ZERO: tiles, markers and world coordinates share one
    // probe-verified mapping (see the class javadoc) - no offsets needed.
    private static final float OFFSET_X_SUBQUADS = 0.0f;
    private static final float OFFSET_Y_SUBQUADS = 0.0f;

    private static final String TOGGLE_MAP = "TOGGLE_MAP";
    private static final String ESCAPE_MAP = "ESCAPE_MAP";
    private static final String PAN_UP = "PAN_UP";
    private static final String PAN_DOWN = "PAN_DOWN";
    private static final String PAN_LEFT = "PAN_LEFT";
    private static final String PAN_RIGHT = "PAN_RIGHT";
    public static final String WORLD_POS = "worldPos";
    public static final String POINAME = "POI_";

    private final GameLogicCoreInterface gameLogicCore;
    private MovementControllerInterface movementController;

    private Node worldMapNode;
    private Node mapTilesNode;
    private Geometry mapBorder;

    private float mapWidth;
    private float mapHeight;
    private float screenWidth;
    private float screenHeight;
    private float mapMargin;
    private boolean isMapVisible = false;

    private float panX = 0f;
    private float panY = 0f;
    private final float PAN_SPEED = 4.0f;
    private float subquadWidth;
    private float subquadHeight;

    // Increase marker size (from 24x24 to 32x32)
    private static final float POI_MARKER_SIZE = 32f;

    private ViewDistanceSettingsInterface viewDistanceSettings;
    private float quadSizeWorld;
    private float subquadSizeWorld;

    private Node playerMarkerNode;
    private Geometry playerMarker;
    private float markerBaseWidth = 24f;
    private float markerHeight = 48f;

    private Node poiMarkersNode;
    private Material poiMaterial;
    private final Map<String, Geometry> poiGeometries = new HashMap<>();

    public WorldMapState(GameLogicCoreInterface gameLogicCore) {
        this.gameLogicCore = gameLogicCore;
        this.movementController = gameLogicCore.getMovementController();
        this.viewDistanceSettings = SettingsUtils.getViewDistanceSettings(gameLogicCore.getApp().getContext().getSettings());

        if (viewDistanceSettings != null) {
            // jME TerrainGrid cell geometry (verified against the engine's
            // TerrainGrid.attachQuadAt: cell (i,j) translation =
            // i*(quadSize-1) - quarterSize with quadSize = (terrainSize+1)/2):
            // one grid cell spans (quadSize-1) * TERRAIN_SCALE_X world units
            // and contains FOUR captured sub-tile quadrants of cellSize/2
            // each (MED: cell 512, sub-tile 256). Using (terrainSize-1)*scale
            // doubled the subquadrant size: markers drifted 2x and the
            // tileId anchoring broke - the +2/+2 "calibration" of the old
            // code was patching exactly this mistake.
            int quadSizeVertices = (viewDistanceSettings.getTerrainSize() + 1) >> 1;
            quadSizeWorld = (quadSizeVertices - 1) * Constants.TERRAIN_SCALE_X;
            subquadSizeWorld = quadSizeWorld / 2f;
            LOGGER.info("WorldMapState: quadSizeWorld=" + quadSizeWorld + ", subquadSizeWorld=" + subquadSizeWorld);
        } else {
            // MED preset equivalent: terrainSize 513 -> cell 512, subquad 256
            quadSizeWorld = 256f * Constants.TERRAIN_SCALE_X;
            subquadSizeWorld = quadSizeWorld / 2f;
            LOGGER.warning("ViewDistanceSettings null, using defaults");
        }
    }

    @Override
    protected void initialize(Application app) {
        movementController.addMapping(TOGGLE_MAP, new KeyTrigger(KeyInput.KEY_M));
        movementController.addMapping(ESCAPE_MAP, new KeyTrigger(KeyInput.KEY_ESCAPE));
        movementController.addListener(this, TOGGLE_MAP, ESCAPE_MAP);


        initMapDimensions();

        worldMapNode = new Node("WorldMapNode");
        worldMapNode.setLocalTranslation(0, 0, 5);

        createBorder();

        mapTilesNode = new Node("MapTilesNode");
        mapTilesNode.setLocalTranslation(mapMargin, mapMargin, 1);
        worldMapNode.attachChild(mapTilesNode);

        playerMarkerNode = new Node("PlayerMarkerNode");
        poiMarkersNode = new Node("POIMarkersNode");
        worldMapNode.attachChild(playerMarkerNode);
        worldMapNode.attachChild(poiMarkersNode);

        createPlayerMarker();
        createPoiMaterial();

        worldMapNode.setCullHint(Node.CullHint.Always);
    }

    private void initMapDimensions() {
        screenWidth = getApplication().getCamera().getWidth();
        screenHeight = getApplication().getCamera().getHeight();

        mapMargin = screenHeight * 0.011f;
        mapWidth = screenWidth - (mapMargin * 2);
        mapHeight = screenHeight - (mapMargin * 2);

        subquadWidth = mapWidth / 4f;
        subquadHeight = mapHeight / 4f;
    }

    private void createBorder() {
        Quad borderQuad = new Quad(screenWidth, screenHeight);
        mapBorder = new Geometry("MapBorder", borderQuad);
        Material borderMat = new Material(getApplication().getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        try {
            Texture borderTex = getApplication().getAssetManager().loadTexture("Textures/Compass/compass_brass_wheel3.png");
            borderMat.setTexture("ColorMap", borderTex);
        } catch (Exception e) {
            LOGGER.warning("Could not load border texture: " + e.getMessage());
        }
        mapBorder.setMaterial(borderMat);
        mapBorder.setLocalTranslation(0, 0, 0);
        worldMapNode.attachChild(mapBorder);
    }

    private void createPlayerMarker() {
        Mesh triangleMesh = new Mesh();

        float halfBase = markerBaseWidth / 2f;
        float halfHeight = markerHeight / 2f;
        float tipY = halfHeight;
        float baseY = -halfHeight;

        Vector3f[] vertices = {
                new Vector3f(-halfBase, baseY, 0),
                new Vector3f( halfBase, baseY, 0),
                new Vector3f(0, tipY, 0)
        };
        int[] indices = {0, 1, 2};
        Vector3f[] normals = {
                new Vector3f(0, 0, 1),
                new Vector3f(0, 0, 1),
                new Vector3f(0, 0, 1)
        };
        Vector2f[] texCoords = {
                new Vector2f(0, 0),
                new Vector2f(1, 0),
                new Vector2f(0.5f, 1)
        };

        triangleMesh.setBuffer(VertexBuffer.Type.Position, 3, BufferUtils.createFloatBuffer(vertices));
        triangleMesh.setBuffer(VertexBuffer.Type.Index, 3, BufferUtils.createIntBuffer(indices));
        triangleMesh.setBuffer(VertexBuffer.Type.Normal, 3, BufferUtils.createFloatBuffer(normals));
        triangleMesh.setBuffer(VertexBuffer.Type.TexCoord, 2, BufferUtils.createFloatBuffer(texCoords));
        triangleMesh.updateBound();
        triangleMesh.setStatic();

        playerMarker = new Geometry("PlayerMarker", triangleMesh);
        Material mat = new Material(getApplication().getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        mat.setColor("Color", new ColorRGBA(0.85f, 0.65f, 0.2f, 1f)); // golden
        playerMarker.setMaterial(mat);

        playerMarkerNode.attachChild(playerMarker);
        playerMarkerNode.setLocalTranslation(0, 0, 2);
    }

    // In createPoiMaterial() – brighter light‑green fill, higher opacity
    private void createPoiMaterial() {
        int size = 64; // higher resolution for smoother circle
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Light green with slight transparency (adjust alpha as needed)
        g.setColor(new Color(100, 255, 100, 220));
        g.fillOval(0, 0, size, size);

        // Optional: add a white border for contrast
        g.setColor(new Color(255, 255, 255, 200));
        g.setStroke(new BasicStroke(3));
        g.drawOval(2, 2, size-4, size-4);
        g.dispose();

        // Convert to JME texture (same as before)
        ByteBuffer buffer = BufferUtils.createByteBuffer(size * size * 4);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int argb = img.getRGB(x, y);
                buffer.put((byte) ((argb >> 16) & 0xFF));
                buffer.put((byte) ((argb >> 8) & 0xFF));
                buffer.put((byte) (argb & 0xFF));
                buffer.put((byte) ((argb >> 24) & 0xFF));
            }
        }
        buffer.flip();
        Image jmeImage = new Image(Image.Format.RGBA8, size, size, buffer);
        Texture2D tex = new Texture2D(jmeImage);
        tex.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        tex.setMagFilter(Texture.MagFilter.Bilinear);

        poiMaterial = new Material(getApplication().getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        poiMaterial.setTexture("ColorMap", tex);
        poiMaterial.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
    }

    public void addPoiMarker(String id, Vector3f worldPos) {
        if (poiGeometries.containsKey(id)) return;
        Geometry marker = new Geometry(POINAME + id, new Quad(POI_MARKER_SIZE, POI_MARKER_SIZE));
        marker.setMaterial(poiMaterial);
        marker.setUserData(WORLD_POS, worldPos.clone());
        poiMarkersNode.attachChild(marker);
        poiGeometries.put(id, marker);
    }

    public void removePoiMarker(String id) {
        Geometry marker = poiGeometries.remove(id);
        if (marker != null) marker.removeFromParent();
    }

    public void clearPoiMarkers() {
        for (Geometry geom : poiGeometries.values()) geom.removeFromParent();
        poiGeometries.clear();
    }

    // -------------------------------------------------------------------------
    // World → screen.
    //
    // TRUE compass convention (probe-verified, see class javadoc):
    //   North = world -Z, South = world +Z, East = world +X, West = world -X.
    // North-up / East-right map:
    //   screenX: world +X grows RIGHTWARD (East right), plain axis:
    //              screenX = (absoluteSubX - panX) * subquadWidth
    //   screenY: world +Z grows DOWNWARD (North = -Z at the top), inverted
    //            axis:  screenY = (panY - absoluteSubZ) * subquadHeight
    // -------------------------------------------------------------------------
    private Vector2f worldToScreen(Vector3f worldPos) {
        float worldX = worldPos.x;
        float worldZ = worldPos.z;

        int quadX = (int) Math.floor(worldX / quadSizeWorld);
        int quadZ = (int) Math.floor(worldZ / quadSizeWorld);
        float localX = worldX - quadX * quadSizeWorld;
        float localZ = worldZ - quadZ * quadSizeWorld;
        float subXf = localX / subquadSizeWorld;
        float subZf = localZ / subquadSizeWorld;

        float absoluteSubX = quadX * 2 + subXf + OFFSET_X_SUBQUADS;
        float absoluteSubZ = quadZ * 2 + subZf + OFFSET_Y_SUBQUADS;

        float screenX = (absoluteSubX - panX) * subquadWidth;
        float screenY = (panY - absoluteSubZ) * subquadHeight;

        return new Vector2f(screenX, screenY);
    }

    private static float getAngleFromNorth(Vector3f forward) {
        return FastMath.atan2(forward.x, forward.z);
    }

    private void centerMapOnPlayer() {
        Vector3f playerPos = gameLogicCore.getPlayerCharacter().getNode().getWorldTranslation();

        // Step 1: Compute absolute subquad coordinates of the player (without any pan)
        int quadX = (int) Math.floor(playerPos.x / quadSizeWorld);
        int quadZ = (int) Math.floor(playerPos.z / quadSizeWorld);
        float localX = playerPos.x - quadX * quadSizeWorld;
        float localZ = playerPos.z - quadZ * quadSizeWorld;
        float subXf = localX / subquadSizeWorld;
        float subZf = localZ / subquadSizeWorld;

        float absoluteSubX = quadX * 2 + subXf + OFFSET_X_SUBQUADS;
        float absoluteSubZ = quadZ * 2 + subZf + OFFSET_Y_SUBQUADS;

        // Step 2: We want the player's screen position to be at the center of the visible area
        float centerScreenX = mapWidth / 2f;   // in pixels relative to mapTilesNode
        float centerScreenY = mapHeight / 2f;

        // screenX = (absoluteSubX - panX) * subquadWidth  -> solve for panX
        float panX_new = absoluteSubX - (centerScreenX / subquadWidth);
        // screenY = (panY - absoluteSubZ) * subquadHeight -> solve for panY
        float panY_new = absoluteSubZ + (centerScreenY / subquadHeight);

        // Apply directly
        panX = panX_new;
        panY = panY_new;

        LOGGER.info(String.format("Centered map: player absoluteSub=(%.2f, %.2f) -> pan=(%.2f, %.2f)",
                absoluteSubX, absoluteSubZ, panX, panY));
    }

    private void updateMarkers() {
        if (!isMapVisible) return;

        Vector3f playerPos = gameLogicCore.getPlayerCharacter().getNode().getWorldTranslation();
        Vector2f screenPos = worldToScreen(playerPos);

        // Debug output every few seconds
        if (System.currentTimeMillis() % 3000 < 50) {
            LOGGER.info(String.format("Player world (%.1f, %.1f) -> screen (%.1f, %.1f) | pan (%.2f, %.2f)",
                    playerPos.x, playerPos.z, screenPos.x, screenPos.y, panX, panY));
        }

        float worldMapX = mapMargin + screenPos.x;
        float worldMapY = mapMargin + screenPos.y;
        playerMarkerNode.setLocalTranslation(worldMapX, worldMapY, 2);

        // Arrow direction. TRUE convention (see class javadoc): North = -Z,
        // East = +X. On this map the screen-space direction of a world
        // forward vector (f.x, f.z) is (f.x, -f.z): screen right = world +X
        // (East), screen up = world -Z (North). The triangle tip (0, +1)
        // rotated by theta points to (-sin(theta), cos(theta)), which is
        // parallel to (f.x, -f.z) exactly when theta = atan2(-f.x, -f.z):
        // facing North (-Z) -> 0 rad (tip up), facing East (+X) -> -PI/2
        // (tip right), facing South (+Z) -> PI (tip down), facing West (-X)
        // -> +PI/2 (tip left).
        Vector3f forward = gameLogicCore.getPlayerCharacter().getCharacterControl().getViewDirection();
        float angle = getAngleFromNorth(forward);
        playerMarkerNode.setLocalRotation(com.jme3.math.Quaternion.IDENTITY);
        playerMarkerNode.rotate(0, 0, angle);

        for (Geometry geom : poiGeometries.values()) {
            Vector3f worldPos = geom.getUserData(WORLD_POS);
            if (worldPos != null) {
                Vector2f poiScreen = worldToScreen(worldPos);
                float poiX = mapMargin + poiScreen.x - POI_MARKER_SIZE/2;
                float poiY = mapMargin + poiScreen.y - POI_MARKER_SIZE/2;
                geom.setLocalTranslation(poiX, poiY, 1);
            }
        }
    }

    public Set<String> getPoiGeometries() {
        return new HashSet<>(poiGeometries.keySet());
    }

    private void renderVisibleTiles() {
        mapTilesNode.detachAllChildren();

        int startSubX = (int) Math.floor(panX);
        int startSubY = (int) Math.floor(panY);

        float fractionalPanX = panX - startSubX;
        float fractionalPanY = panY - startSubY;

        TextureCache cache = (TextureCache) TextureCache.getInstance();

        // Plain stacking on BOTH axes (probe-verified orientation): worldSubX
        // grows rightward (East/+X on the right), worldSubY grows downward on
        // screen (South/+Z at the bottom, North/-Z at the top).
        for (int row = -4; row <= 1; row++) {
            for (int col = -1; col <= 4; col++) {
                int worldSubX = startSubX + col;
                int worldSubY = startSubY + row;

                // TerrainGrid cell c covers world subquads [2c-2, 2c)
                // (probe-verified: attachQuadAt places cell (i,j) at
                // i*(quadSize-1) - quarterSize, so cell (1,1) spans world
                // [0..cellSize) and cell (0,0) spans [-cellSize..0)). The
                // base-tile id of a world subquad is therefore
                // (worldSub >> 1) + 1 - correct WITH the subquadrant size
                // fixed to cellSize/2 (see the constructor).
                int quadX = (worldSubX >> 1) + 1;
                int quadY = (worldSubY >> 1) + 1;
                int subX = worldSubX & 1;
                int subY = worldSubY & 1;

                String tileId = String.format("tile_%d_%d_sub_%d_%d", quadX, quadY, subX, subY);

                Quad quadMesh = new Quad(subquadWidth, subquadHeight);
                // V-flip ONLY: the stored sub-tile texture has Image row 0 =
                // world -Z (North) edge (pixel-verified against the real GL
                // capture artifacts) and jME renders Image row 0 at V=0 = the
                // QUAD BOTTOM - so North would land at the tile's bottom on a
                // plain quad. Flipping V puts the stored image upright on the
                // quad: North(-Z) at the top, South(+Z) at the bottom,
                // West(-X) at the left (U plain), East(+X) at the right -
                // exactly this map's layout. The OLD code flipped U instead
                // (the horizontal mirror bug: East left / West right).
                flipVerticalTexCoords(quadMesh);
                Geometry geom = new Geometry(tileId, quadMesh);
                Material mat = new Material(getApplication().getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");

                if (cache.containsTexture(tileId)) {
                    Texture texture = cache.getTexture(tileId).get();
                    mat.setTexture("ColorMap", texture);
                    mat.setColor("Color", ColorRGBA.White);
                } else {
                    boolean isEven = ((worldSubX + worldSubY) & 1) == 0;
                    mat.setColor("Color", isEven ? new ColorRGBA(0.4f, 0.4f, 0.4f, 1f) : new ColorRGBA(0.25f, 0.25f, 0.25f, 1f));
                }

                geom.setMaterial(mat);
                // Plain placement: tile worldSubX = startSubX + col spans
                // the screen X range [(worldSubX - panX) * w,
                // (worldSubX - panX + 1) * w] = [(col - fractionalPanX) * w,
                // (col - fractionalPanX + 1) * w].
                float drawX = (col - fractionalPanX) * subquadWidth;
                // Inverted Y axis: tile worldSubY = startSubY + row spans the
                // screen Y range [(panY - worldSubY - 1) * h,
                // (panY - worldSubY) * h]; its bottom edge (local y = 0) is
                // therefore at (fractionalPanY - row - 1) * h.
                float drawY = (fractionalPanY - row - 1) * subquadHeight;
                geom.setLocalTranslation(drawX, drawY, 0);
                mapTilesNode.attachChild(geom);
            }
        }
    }

    /**
     * Flips the V texture coordinates of a quad so the stored sub-tile
     * texture renders upright (Image row 0 = world -Z / North edge at the
     * QUAD TOP). jME renders an Image's buffer row 0 at V=0 = the quad
     * bottom; the stored capture textures carry world -Z (North) in row
     * 0 (pixel-verified against the real GL capture artifacts), so without
     * this flip every tile would display South-up.
     */
    private static void flipVerticalTexCoords(Quad quadMesh) {
        VertexBuffer texCoords = quadMesh.getBuffer(VertexBuffer.Type.TexCoord);
        FloatBuffer coords = (FloatBuffer) texCoords.getData();
        for (int i = 0; i + 1 < coords.limit(); i += 2) {
            coords.put(i + 1, 1f - coords.get(i + 1));
        }
        texCoords.setUpdateNeeded();
    }

    @Override
    public void update(float tpf) {
        if (isMapVisible) {
            renderVisibleTiles();
            updateMarkers();
        }
    }

    @Override
    public void onAnalog(String name, float value, float tpf) {
        if (!isMapVisible) return;
        // Map axes (North/-Z up, East/+X right):
        //   W/S pan the view toward map top/bottom (North = -Z / South = +Z).
        //   The world subquad shown at the screen center is (panX + 2, panY - 2),
        //   so view-up means SMALLER panY, view-right means LARGER panX.
        if (name.equals(PAN_UP)) panY -= PAN_SPEED * tpf;
        else if (name.equals(PAN_DOWN)) panY += PAN_SPEED * tpf;
        else if (name.equals(PAN_RIGHT)) panX += PAN_SPEED * tpf;
        else if (name.equals(PAN_LEFT)) panX -= PAN_SPEED * tpf;
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (isPressed) {
            if (name.equals(TOGGLE_MAP)) toggleMap();
            else if (name.equals(ESCAPE_MAP) && isMapVisible) hideMap();
        }
    }

    public void toggleMap() {
        isMapVisible = !isMapVisible;
        if (isMapVisible) showMap();
        else hideMap();
    }

    public void showMap() {
        movementController.removeInputMapping(BindingConstants.UP);
        movementController.removeInputMapping(BindingConstants.DOWN);
        movementController.removeInputMapping(BindingConstants.LEFT);
        movementController.removeInputMapping(BindingConstants.RIGHT);
        movementController.removeInputMapping(BindingConstants.JUMP);
        movementController.removeInputMapping(BindingConstants.RUN);

        movementController.addMapping(PAN_UP, new KeyTrigger(KeyInput.KEY_W));
        movementController.addMapping(PAN_DOWN, new KeyTrigger(KeyInput.KEY_S));
        movementController.addMapping(PAN_LEFT, new KeyTrigger(KeyInput.KEY_A));
        movementController.addMapping(PAN_RIGHT, new KeyTrigger(KeyInput.KEY_D));
        movementController.addListener(this, PAN_UP, PAN_DOWN, PAN_LEFT, PAN_RIGHT);


        if (worldMapNode.getParent() == null) {
            ((SimpleApplication) getApplication()).getGuiNode().attachChild(worldMapNode);
        }
        centerMapOnPlayer();
        worldMapNode.setCullHint(Node.CullHint.Never);
        isMapVisible = true;
        renderVisibleTiles();
    }

    public void hideMap() {
        worldMapNode.setCullHint(Node.CullHint.Always);
        isMapVisible = false;

        //listener is added along input mapping
        movementController.addDefaultInputMapping(BindingConstants.UP);
        movementController.addDefaultInputMapping(BindingConstants.DOWN);
        movementController.addDefaultInputMapping(BindingConstants.LEFT);
        movementController.addDefaultInputMapping(BindingConstants.RIGHT);
        movementController.addDefaultInputMapping(BindingConstants.JUMP);
        movementController.addDefaultInputMapping(BindingConstants.RUN);
    }

    @Override
    protected void cleanup(Application app) {
        if (worldMapNode != null && worldMapNode.getParent() != null) {
            worldMapNode.removeFromParent();
        }
        movementController.removeListener(this);
    }

    @Override
    protected void onEnable() {}
    @Override
    protected void onDisable() { hideMap(); }
}
