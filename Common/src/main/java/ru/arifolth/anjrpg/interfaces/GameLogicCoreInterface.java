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

import com.jme3.app.Application;
import com.jme3.asset.AssetManager;
import com.jme3.bullet.BulletAppState;
import com.jme3.input.FlyByCamera;
import com.jme3.input.InputManager;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.ui.Picture;
import ru.arifolth.anjrpg.events.EventBus;
import ru.arifolth.anjrpg.interfaces.camera.FollowCameraInterface;
import ru.arifolth.anjrpg.interfaces.quest.JournalServiceInterface;
import ru.arifolth.anjrpg.interfaces.quest.QuestInitializationInterface;
import ru.arifolth.anjrpg.interfaces.quest.QuestServiceInterface;
import ru.arifolth.anjrpg.interfaces.worldmap.ITextureCache;

import java.util.Map;

public interface GameLogicCoreInterface {
    CharacterInterface getPlayerCharacter();

    EventBus getEventBus();

    int getKillCount();

    CombatTrackerInterface getCombatTracker();

    QuestServiceInterface getQuestService();

    QuestInitializationInterface getQuestInitialization();

    JournalServiceInterface getJournalService();

    GameDirectorInterface getGameDirector();

    GameStateManagerInterface getGameStateManager();

    Node getForestNode();

    Node getGrassNode();

    Node getMushroomsNode();

    Node getBushesNode();

    void reInitialize();

    CharacterRegistryInterface getCharacterRegistry();

    /**
     * Legacy accessor kept for backwards compatibility: the live
     * registry in its {@link java.util.Map} shape, keyed by the
     * character's node. The registry is thread safe, so code that still
     * talks to this Map (put/remove/iterate) keeps working and never
     * throws a ConcurrentModificationException. New code should use
     * {@link #getCharacterRegistry()} instead.
     */
    Map<Node,CharacterInterface> getCharacterMap();

    MovementControllerInterface getMovementController();

    void initialize();

    Picture getDamageIndicator();

    void setDamageIndicator(Picture damageIndicator);

    void update(float tpf);

    BulletAppState getBulletAppState();

    Node getRootNode();

    AssetManager getAssetManager();

    SoundManagerInterface getSoundManager();

    Camera getCam();

    FlyByCamera getFlyCam();

    Application getApp();

    InputManager getInputManager();

    FilterManagerInterface getFilterManager();

    Node getEnemies();

    void attachGameOverIndicator();

    void detachGameOverIndicator();

    InitializationDelegateInterface getInitializationDelegate();

    SkyInterface getSky();

    void setSky(SkyInterface sky);

    void setFreeFollowCamera(FollowCameraInterface freeFollowCamera);

    FollowCameraInterface getFreeFollowCamera();

    ITextureCache getTextureCache();
    void toggleWorldMap();
    boolean isWorldMapVisible();
}
