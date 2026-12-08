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

package ru.arifolth.anjrpg;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.bullet.BulletAppState;
import com.jme3.input.FlyByCamera;
import com.jme3.input.InputManager;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.ui.Picture;
import ru.arifolth.anjrpg.events.EventBus;
import ru.arifolth.anjrpg.interfaces.camera.FollowCameraInterface;
import ru.arifolth.anjrpg.interfaces.*;
import ru.arifolth.anjrpg.interfaces.quest.JournalServiceInterface;
import ru.arifolth.anjrpg.interfaces.quest.QuestInitializationInterface;
import ru.arifolth.anjrpg.interfaces.quest.QuestServiceInterface;
import ru.arifolth.anjrpg.interfaces.worldmap.ITextureCache;
import ru.arifolth.anjrpg.weather.WeatherManager;
import ru.arifolth.anjrpg.worldmap.TextureCache;

import java.util.Map;
import java.util.logging.Logger;

public class GameLogicCore implements GameLogicCoreInterface {
    final private static Logger LOGGER = Logger.getLogger(GameLogicCore.class.getName());

    private final CharacterFactory characterFactory = new CharacterFactory(this);
    private TrackerInterface locationTracker = new LocationTracker(this);
    private final InitializationDelegate initializationDelegate = new InitializationDelegate(this);
    private final Node enemies = new Node(Constants.ENEMIES_NODE);
    private Node forestNode = new Node(Constants.FOREST_NODE);
    private Node grassNode = new Node(Constants.GRASS_NODE);
    private Node mushroomsNode = new Node(Constants.MUSHROOMS_NODE);

    private final ITextureCache textureCache;
    private boolean worldMapVisible = false;

    private Node bushesNode = new Node(Constants.BUSHES_NODE);

    private MovementControllerInterface movementController;
    private TerrainManagerInterface terrainManager;
    private Application app;
    private Camera cam;
    private FlyByCamera flyCam;
    private InputManager inputManager;
    private BulletAppState bulletAppState;
    private AssetManager assetManager;
    private Node rootNode;
    private SoundManagerInterface soundManager;
    private SkyInterface sky;
    private Picture gameOverIndicator;
    private WeatherManagerInterface weatherManager;
    private KillTracker killTracker;
    private GameDirectorInterface gameDirector;

    private CharacterInterface playerCharacter = null;
    private Picture damageIndicator = null;
    // every NON-PLAYER character alive in the world; the only collection
    // characters are ticked/targeted from. Thread safe, see
    // CharacterRegistry - getCharacterMap() below hands out the very same
    // registry through the legacy Map contract for old callers.
    private final CharacterRegistry characterRegistry = new CharacterRegistry();
    private GameStateManagerInterface gameStateManager = new GameStateManager(this);
    private FollowCameraInterface freeFollowCamera;

    public GameLogicCore(Application app, Camera cam, FlyByCamera flyCam, InputManager inputManager, BulletAppState bulletAppState, AssetManager assetManager, SoundManagerInterface soundManager, TerrainManagerInterface terrainManager, Node rootNode) {
        this.movementController = new MovementController(app, inputManager);
        this.app = app;
        this.cam = cam;
        this.flyCam = flyCam;
        this.inputManager = inputManager;
        this.bulletAppState = bulletAppState;
        this.assetManager = assetManager;
        this.soundManager = soundManager;
        this.terrainManager = terrainManager;
        this.rootNode = rootNode;

        this.textureCache = TextureCache.getInstance();
    }

    public void initialize() {
        weatherManager = new WeatherManager(this);
        killTracker = new KillTracker(getEventBus());
        gameDirector = new GameDirector(this);
        /*
         * Initialization order is important: first we create Player Entity and Camera, later we initialize other stuff
         * */
        initializationDelegate.setupDamageIndicator();
        initializationDelegate.setupPlayer();
        initializationDelegate.setupLightProbe();
        initializationDelegate.setupCamera();

        movementController.setUpKeys();

        app.enqueue(() -> {
            rootNode.attachChild(forestNode);
        });
        app.enqueue(() -> {
            rootNode.attachChild(grassNode);
        });
        app.enqueue(() -> {
            rootNode.attachChild(bushesNode);
        });
        app.enqueue(() -> {
            rootNode.attachChild(mushroomsNode);
        });
    }

    @Override
    public Node getForestNode() {
        return forestNode;
    }

    @Override
    public Node getGrassNode() {
        return grassNode;
    }

    @Override
    public Node getMushroomsNode() {
        return mushroomsNode;
    }

    @Override
    public Node getBushesNode() {
        return bushesNode;
    }

    public void reInitialize() {
        getPlayerCharacter().initializeSounds();

        // snapshot: this runs from the audio menu while the update loop
        // keeps ticking (and killing) characters in parallel
        for(CharacterInterface character: characterRegistry.getCharacters()) {
            character.initializeSounds();
        }
    }

    public CharacterInterface getPlayerCharacter() {
        return playerCharacter;
    }

    @Override
    public Picture getDamageIndicator() {
        return damageIndicator;
    }

    @Override
    public void setDamageIndicator(Picture damageIndicator) {
        this.damageIndicator = damageIndicator;
    }

    public CharacterFactory getCharacterFactory() {
        return characterFactory;
    }

    public void setPlayerCharacter(CharacterInterface playerCharacter) {
        this.playerCharacter = playerCharacter;
    }

    public void update(float tpf) {
        playerCharacter.update(tpf);

        locationTracker.update(tpf);

        // thread safe: the registry hands out an immutable per-frame
        // snapshot, so an NPC that dies and unregisters itself mid-loop
        // (NonPlayerCharacter#becomeRagdoll) cannot break this iteration
        // any more - no matter which thread unregisters it
        for(CharacterInterface character : characterRegistry.getCharacters()) {
            character.update(tpf);
        }

        weatherManager.update(tpf);

        gameStateManager.update(tpf);
    }

    @Override
    public GameStateManagerInterface getGameStateManager() {
        return gameStateManager;
    }

    @Override
    public CharacterRegistryInterface getCharacterRegistry() {
        return characterRegistry;
    }

    /**
     * Backwards compatibility bridge: the live registry exposed through
     * its legacy Map shape - the very same object getCharacterRegistry()
     * returns. It is thread safe (iteration is weakly consistent, never
     * throws ConcurrentModificationException); new code should prefer
     * {@link #getCharacterRegistry()}.
     */
    @Override
    public Map<Node,CharacterInterface> getCharacterMap() {
        return characterRegistry;
    }

    public MovementControllerInterface getMovementController() {
        return movementController;
    }

    @Override
    public BulletAppState getBulletAppState() {
        return bulletAppState;
    }

    @Override
    public Node getRootNode() {
        return rootNode;
    }

    @Override
    public AssetManager getAssetManager() {
        return assetManager;
    }

    @Override
    public SoundManagerInterface getSoundManager() {
        return soundManager;
    }

    @Override
    public Camera getCam() {
        return cam;
    }

    @Override
    public FlyByCamera getFlyCam() {
        return flyCam;
    }

    @Override
    public Application getApp() {
        return app;
    }

    @Override
    public EventBus getEventBus() {
        return ((RolePlayingGameInterface) app).getEventBus();
    }

    @Override
    public FilterManagerInterface getFilterManager() {
        return ((RolePlayingGameInterface) app).getFilterManager();
    }

    @Override
    public int getKillCount() {
        return killTracker.getKillCount();
    }

    @Override
    public CombatTrackerInterface getCombatTracker() {
        return gameDirector.getCombatTracker();
    }

    @Override
    public QuestServiceInterface getQuestService() {
        return gameDirector.getQuestService();
    }

    @Override
    public QuestInitializationInterface getQuestInitialization() {
        return gameDirector.getQuestInitialization();
    }

    @Override
    public JournalServiceInterface getJournalService() {
        return gameDirector.getJournalService();
    }

    @Override
    public GameDirectorInterface getGameDirector() {
        return gameDirector;
    }

    @Override
    public InputManager getInputManager() {
        return inputManager;
    }

    @Override
    public Node getEnemies() {
        return enemies;
    }

    @Override
    public void attachGameOverIndicator() {
        ((SimpleApplication) app).getGuiNode().attachChild(gameOverIndicator);
    }

    @Override
    public void detachGameOverIndicator() {
        ((SimpleApplication) app).getGuiNode().detachChild(gameOverIndicator);
    }

    public void setGameOverIndicator(Picture gameOverIndicator) {
        this.gameOverIndicator = gameOverIndicator;
    }

    @Override
    public InitializationDelegateInterface getInitializationDelegate() {
        return initializationDelegate;
    }

    public TerrainManagerInterface getTerrainManager() {
        return terrainManager;
    }

    @Override
    public SkyInterface getSky() {
        return sky;
    }

    @Override
    public void setSky(SkyInterface sky) {
        this.sky = sky;
    }

    @Override
    public void setFreeFollowCamera(FollowCameraInterface freeFollowCamera) {
        this.freeFollowCamera = freeFollowCamera;
    }

    @Override
    public FollowCameraInterface getFreeFollowCamera() {
        return freeFollowCamera;
    }

    @Override
    public ITextureCache getTextureCache() {
        return textureCache;
    }

    @Override
    public void toggleWorldMap() {
        worldMapVisible = !worldMapVisible;
    }

    @Override
    public boolean isWorldMapVisible() {
        return worldMapVisible;
    }
}
