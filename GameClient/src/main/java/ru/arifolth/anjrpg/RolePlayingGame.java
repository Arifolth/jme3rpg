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

import com.idflood.sky.DynamicSky;
import com.jme3.app.FlyCamAppState;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.ScreenshotAppState;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.audio.AudioListenerState;
import com.jme3.bullet.BulletAppState;
import com.jme3.scene.Node;
import com.jme3.system.AppSettings;
import com.simsilica.lemur.OptionPanelState;
import com.simsilica.lemur.event.PopupState;
import ru.arifolth.anjrpg.events.EventBus;
import ru.arifolth.anjrpg.interfaces.*;
import ru.arifolth.anjrpg.menu.PressAnyKeyState;
import ru.arifolth.sound.SoundManager;
import ru.arifolth.terrain.TerrainManager;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

public abstract class RolePlayingGame extends SimpleApplication implements RolePlayingGameInterface {
    protected String version;
    private volatile float progress;
    private LoadingProgressSink progressSink;
    final private static Logger LOGGER = Logger.getLogger(RolePlayingGame.class.getName());
    protected SkyInterface sky;
    private TerrainManagerInterface terrainManager;
    private SoundManagerInterface soundManager;
    private FilterManagerInterface filterManager;
    protected BulletAppState bulletAppState;
    protected GameLogicCoreInterface gameLogicCore;
    private final Node terrainNode = new Node("Terrain");
    private ThrottledSceneGraphQueue throttledQueue;
    protected EventBus eventBus;

    public RolePlayingGame() {
        super(new FlyCamAppState(),
                new AudioListenerState(),
                new PopupState(),
                new OptionPanelState(),
                new PressAnyKeyState()
        );

        try {
            PropertiesReader reader = new PropertiesReader(Constants.VERSION_PROPERTIES);
            version = reader.getProperty("version");
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Unable to read version info!", e);
        }
    }

    @Override
    public void simpleInitApp() {
        /* Game stuff */
        setupEventBus();

        setupAssetManager();

        setupThrottledQueue();
    }

    /**
     * Creates and attaches the {@link EventBus}. This must run before any
     * subsystem that might publish or subscribe is constructed - in
     * particular before {@link #setupSound()}, which wires {@code
     * SoundManager} to it directly. There is no {@code initialize()}
     * override in this class, so {@code simpleInitApp()} - and specifically
     * its very first line - is that point.
     */
    private void setupEventBus() {
        eventBus = new EventBus();
        stateManager.attach(eventBus);
    }

    private void setupThrottledQueue() {
        throttledQueue = new ThrottledSceneGraphQueue(this);
    }

    @Override
    public void loadResources() {
        setupScreenCapture();

        attachTerrain();

        initializeEntities();

        setupSky();

        setupFilters();

        filterManager.initialize();
        sky.initialize();
    }

    private void initializeEntities() {
        gameLogicCore.getInitializationDelegate().initialize(false);
    }

    protected void setupGameLogic() {
        gameLogicCore = new GameLogicCore(this, cam, flyCam, inputManager, bulletAppState, assetManager, soundManager, terrainManager, getRootNode());
        gameLogicCore.initialize();
    }

    protected void initTerrain() {
        terrainManager.initialize();
    }

    private void setupAssetManager() {
        assetManager.registerLocator("assets", ClasspathLocator.class);
    }

    /**
     * This is the main event loop--walking happens here.
     * We check in which direction the playerControl is walking by interpreting
     * the camera direction forward (camDir) and to the side (camLeft).
     * The setWalkDirection() command is what lets a physics-controlled playerControl walk.
     * We also make sure here that the camera moves with playerControl.
     */
    @Override
    public void simpleUpdate(float tpf) {
        throttledQueue.processOneEveryNFrames();

        gameLogicCore.update(tpf);

        terrainManager.update(tpf);

        sky.update(tpf);

        filterManager.update(tpf);

        soundManager.update(tpf);
    }

    void setupFilters() {
        filterManager = new FilterManager(this, assetManager, rootNode, viewPort, sky, renderer, terrainManager);

        setProgress(new Object(){}.getClass().getEnclosingMethod().getName());
    }

    void setupSky() {
        // load sky
        sky = new DynamicSky(assetManager, viewPort, gameLogicCore);
        setProgress(new Object(){}.getClass().getEnclosingMethod().getName());
    }

    protected void attachTerrain() {
        if(getRootNode().getChild(terrainNode.getName()) == null) {
            terrainNode.attachChild(terrainManager.getTerrain());

            //distant mountains ring: unreachable scenery that follows the
            //player like the sky (ported from the old codebase)
            if(terrainManager.getMountains() != null) {
                terrainNode.attachChild(terrainManager.getMountains());
            }

            //distant foothills: the green mid-ground between the playfield
            //edge and the mountains ring - same unreachable player-following
            //scenery as the ring above
            if(terrainManager.getFoothills() != null) {
                terrainNode.attachChild(terrainManager.getFoothills());
            }

            enqueue(() -> {
                // execute in the jME3 rendering thread.
                getRootNode().attachChild(terrainNode);
            });
        }
    }

    @Override
    public GameLogicCoreInterface getGameLogicCore() {
        return gameLogicCore;
    }

    @Override
    public Node getRootNode() {
        return this.rootNode;
    }

    void setupPhysix() {
        /** Set up Physics */
        bulletAppState = new BulletAppState();
        bulletAppState.setThreadingType(BulletAppState.ThreadingType.PARALLEL);
        stateManager.attach(bulletAppState);
        bulletAppState.setEnabled(true);
        //collision capsule shape is visible in debug mode
        AppSettings settings = this.getContext().getSettings();
        boolean debug = settings.getBoolean(Constants.DEBUG);
        if(debug) {
            bulletAppState.setDebugEnabled(true);
        }
//        setProgress(new Object() {}.getClass().getEnclosingMethod().getName());
    }

    void setupTerrain() {
        terrainManager = new TerrainManager(assetManager, bulletAppState, this);
//        setProgress(new Object(){}.getClass().getEnclosingMethod().getName());
    }

    void setupSound() {
        soundManager = new SoundManager(assetManager);
        soundManager.attachEventBus(eventBus);
        soundManager.initialize();
//        setProgress(new Object(){}.getClass().getEnclosingMethod().getName());
    }

    void setupScreenCapture() {
        ScreenshotAppState screenShotState = new ScreenshotAppState();
        stateManager.attach(screenShotState);
        setProgress(new Object(){}.getClass().getEnclosingMethod().getName());
    }

    public void setProgress(final String loadingText) {
        if (loadingText.equals("Loading complete"))
            progress = 1f;
        else
            progress += 0.1f;

        if (progressSink != null) {
            progressSink.onProgress(progress, loadingText);
        }
    }

    @Override
    public FilterManagerInterface getFilterManager() {
        return filterManager;
    }

    @Override
    public SoundManagerInterface getSoundManager() {
        return soundManager;
    }

    @Override
    public TerrainManagerInterface getTerrainManager() {
        return terrainManager;
    }

    @Override
    public String getVersion() {
        return version;
    }

    @Override
    public ThrottledSceneGraphQueueInterface getThrottledQueue() {
        return throttledQueue;
    }

    @Override
    public EventBus getEventBus() {
        return eventBus;
    }

    @Override
    public BulletAppState getBulletAppState() {
        return bulletAppState;
    }

    @Override
    public void setProgressSink(LoadingProgressSink sink) {
        this.progressSink = sink;
    }
}
