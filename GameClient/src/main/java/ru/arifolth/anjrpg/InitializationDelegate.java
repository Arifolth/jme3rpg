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

import com.jme3.bullet.animation.DynamicAnimControl;
import com.jme3.bullet.control.RigidBodyControl;
import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.math.*;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.Picture;
import ru.arifolth.anjrpg.camera.DeathAwareCamera;
import ru.arifolth.anjrpg.camera.EnhancedFreeFollowCamera;
import ru.arifolth.anjrpg.interfaces.*;
import ru.arifolth.anjrpg.models.NonPlayerCharacter;
import ru.arifolth.anjrpg.models.PlayerCharacter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.IntStream;

import static ru.arifolth.anjrpg.interfaces.Constants.RAY_DOWN;

public class InitializationDelegate implements InitializationDelegateInterface {
    private final GameLogicCore gameLogicCore;
    final private static Logger LOGGER = Logger.getLogger(InitializationDelegate.class.getName());
    private DeathAwareCamera freeFollowCamera;

    public InitializationDelegate(GameLogicCore gameLogicCore) {
        this.gameLogicCore = gameLogicCore;
    }

    void setupDamageIndicator() {
        Picture damageIndicator = new Picture("DamageIndicator");
        damageIndicator.setImage(gameLogicCore.getAssetManager(), "Textures/damageIndicator.png", true);
        damageIndicator.setWidth(((ANJRpg)gameLogicCore.getApp()).getSettings().getWidth());
        damageIndicator.setHeight(((ANJRpg)gameLogicCore.getApp()).getSettings().getHeight());
        damageIndicator.setPosition(0, 0);

        gameLogicCore.setDamageIndicator(damageIndicator);
    }

    void setupNPCs() {
        IntStream.range(gameLogicCore.getCharacterRegistry().size(), Constants.NPC_AMOUNT).forEach(i -> setupNPC());
    }

    void setupNPC() {
        NonPlayerCharacter nonPlayerCharacter = (NonPlayerCharacter) gameLogicCore.getCharacterFactory().createCharacter(NonPlayerCharacter.class);
        nonPlayerCharacter.setPlayerCharacter(gameLogicCore.getPlayerCharacter());
        gameLogicCore.getCharacterRegistry().register(nonPlayerCharacter);
    }

    void setupLightProbe() {
        // 1. Load the probe. The j3o is only a carrier: the LightProbe itself
        // (with both environment maps) is a light inside that node's light list.
        Node probeNode = (Node) gameLogicCore.getAssetManager().loadModel("assets/Scenes/defaultProbe.j3o");
        LightProbe probe = (LightProbe) probeNode.getLocalLightList().get(0);

        // 2. Register the LIGHT on the ROOT node's light list. Lights only
        // propagate DOWN the scene graph: attached to the player node, the
        // probe could never reach the knight model (a SIBLING of the probe
        // node), the NPCs or anything else outside that subtree. On the root
        // node every PBR spatial in the scene inherits it.
        gameLogicCore.getRootNode().addLight(probe);

        // 3. Make the sphere of influence travel with the player. The world
        // is procedurally generated and unbounded, so a statically placed
        // probe is eventually left behind and PBR models go black (they only
        // receive image-based lighting INSIDE the probe's area). The engine
        // never moves a probe on its own - the follow control re-centers it
        // on the player character node every frame.
        probe.getArea().setRadius(Constants.LIGHT_PROBE_RADIUS);
        gameLogicCore.getPlayerCharacter().getNode().addControl(new LightProbeFollowControl(probe));
    }

    void setupPlayer() {
        //create player
        PlayerCharacter playerCharacter = (PlayerCharacter) gameLogicCore.getCharacterFactory().createCharacter(PlayerCharacter.class);
        playerCharacter.setCam(gameLogicCore.getCam());
        playerCharacter.setDamageIndicator(gameLogicCore.getDamageIndicator());

        playerCharacter.getNode().setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y));

        gameLogicCore.setPlayerCharacter(playerCharacter);
        gameLogicCore.getMovementController().setPlayerCharacter(playerCharacter);
    }

    void setupGameOverIndicator() {
        Picture gameOverIndicator = new Picture("GameOverIndicator");
        gameOverIndicator.setImage(gameLogicCore.getAssetManager(), "Interface/gameover.png", true);
        gameOverIndicator.setWidth(((ANJRpgInterface)gameLogicCore.getApp()).getSettings().getWidth());
        gameOverIndicator.setHeight(((ANJRpgInterface)gameLogicCore.getApp()).getSettings().getHeight());
        gameOverIndicator.setPosition(0, 0);
        gameOverIndicator.getMaterial().setColor("Color", new ColorRGBA(1f, 0f, 0f, .5f));

        gameLogicCore.setGameOverIndicator(gameOverIndicator);
    }

    @Override
    public void initialize(boolean positionCharacters) {
        setupGameOverIndicator();

        //put player at the start location
        initializePlayer(positionCharacters);

        //position NPCs around the Player
        initializeNPCs(positionCharacters);
    }

    @Override
    public void setupCamera() {
        // Create enhanced camera control with smoothing
        freeFollowCamera = new DeathAwareCamera(
                gameLogicCore.getCam(),
                gameLogicCore.getPlayerCharacter().getCharacterModel(),
                gameLogicCore.getInputManager()
        );

        // Configure camera for smooth movement
        freeFollowCamera.setOffset(new Vector3f(2.0f, 10f, 10f)); // Right shoulder position
        freeFollowCamera.setDragToRotate(false); // Free mouse look
        freeFollowCamera.setRotationSpeed(2.0f);
        freeFollowCamera.setEnabled(true);
        gameLogicCore.setFreeFollowCamera(freeFollowCamera);

        // exponential smoothing for best results
        freeFollowCamera.setSmoothingType(EnhancedFreeFollowCamera.SmoothingType.EXPONENTIAL_SMOOTHING);
        freeFollowCamera.setSmoothingFactor(0.0001f); // Lower = smoother but more lag

        // Enable terrain collision detection
        freeFollowCamera.setUseTerrainCollision(true);
        freeFollowCamera.setTerrainSpatial(gameLogicCore.getTerrainManager().getTerrain());

        // Attach to scene
        Node cameraControlNode = new Node("CameraControl");
        cameraControlNode.addControl(freeFollowCamera);
        gameLogicCore.getRootNode().attachChild(cameraControlNode);

        gameLogicCore.getCam().setFrustumFar(20000);
        gameLogicCore.getInputManager().setCursorVisible(false);
    }


    @Override
    public void initializePlayer(boolean positionCharacters) {
        this.attachPlayer();
        this.enablePlayerPhysics();
        if(positionCharacters) {
            this.initPlayerComplete();
        }
    }

    @Override
    public void update() {

    }

    @Override
    public void positionPlayer() {
        CollisionResults results = new CollisionResults();

        Vector3f start = Constants.PLAYER_START_LOCATION;
        Ray ray = new Ray(start, RAY_DOWN);

        gameLogicCore.getTerrainManager().getTerrain().collideWith(ray, results);
        CollisionResult hit = results.getClosestCollision();

        Vector3f playerStartLoc = new Vector3f(hit.getContactPoint().x, hit.getContactPoint().y + Constants.MODEL_ADJUSTMENT, hit.getContactPoint().z);
        gameLogicCore.getPlayerCharacter().getCharacterControl().setPhysicsLocation(playerStartLoc);

        //adjust model rendering location in the world
        adjustModelRenderingLocation(gameLogicCore.getPlayerCharacter());
    }

    /**
     * Drops the model below the capsule center so the (already scaled)
     * knight stands on the ground: the same hand-tuned rendering offset for
     * the player and the NPCs alike - without it the NPCs ride high above
     * the terrain with their feet at the player's torso level.
     */
    private void adjustModelRenderingLocation(CharacterInterface character) {
        character.getCharacterModel().setLocalTranslation(0f, Constants.MODEL_RENDERING_OFFSET_Y, 0f);
    }

    @Override
    public void initializeNPCs(boolean positionCharacters) {
        this.setupNPCs();
        this.attachInitialNPCs();
        if(positionCharacters) {
            this.positionNPCs(gameLogicCore.getCharacterMap());
        }
        this.enableNPCsPhysics();
        if(positionCharacters) {
            this.initNPCsComplete();
        }
    }

    @Override
    public void positionNPCs(Map<Node, CharacterInterface> characterMap) {
        CharacterInterface playerCharacter = gameLogicCore.getPlayerCharacter();
        Vector3f playerPos = playerCharacter.getCharacterControl().getPhysicsLocation();
        playerPos.y = playerPos.y + 150;
        for(CharacterInterface character: characterMap.values()) {
            if(character.isInitializing()) {
                CollisionResults results = new CollisionResults();
                Vector3f adjustedPos = new Vector3f(playerPos.x + Utils.getRandomNumberInRange(-Constants.NPC_LOCATION_RANGE, Constants.NPC_LOCATION_RANGE), playerPos.y + 150, playerPos.z + Utils.getRandomNumberInRange(-Constants.NPC_LOCATION_RANGE, Constants.NPC_LOCATION_RANGE));

                Ray ray = new Ray(adjustedPos, RAY_DOWN);

                gameLogicCore.getTerrainManager().getTerrain().collideWith(ray, results);
                CollisionResult hit = results.getClosestCollision();
                if (hit != null) {
                    Vector3f npcStartLoc = new Vector3f(hit.getContactPoint().x, hit.getContactPoint().y + Constants.MODEL_ADJUSTMENT, hit.getContactPoint().z);

                    character.getCharacterControl().setPhysicsLocation(npcStartLoc);

                    //adjust model rendering location in the world - the
                    //same offset the player gets
                    adjustModelRenderingLocation(character);
                }
            }
        }
    }

    public void enablePlayerPhysics() {
        CharacterInterface character = gameLogicCore.getPlayerCharacter();
        if(character.isInitializing()) {
            Utils.enableEntityPhysics(character);
        }
    }

    public void enableNPCsPhysics() {
        for(CharacterInterface character: gameLogicCore.getCharacterRegistry().getCharacters()) {
            if(character.isInitializing()) {
                Utils.enableEntityPhysics(character);
            }
        }
    }

    public void attachPlayer() {
        gameLogicCore.getPlayerCharacter().spawn();
    }

    @Override
    public void detachNPCs() {
        Node enemies = gameLogicCore.getEnemies();
        gameLogicCore.getApp().enqueue(() -> {
            gameLogicCore.getRootNode().detachChild(enemies);
        });
        // Ragdolled corpses dropped out of the character map when they were
        // handed to the physics (see NonPlayerCharacter#becomeRagdoll) -
        // sweep their ragdolls AND the weapon bodies they dropped off the
        // scene graph so no physics stays behind when the world is torn
        // down
        List<DynamicAnimControl> ragdolls = new ArrayList<>();
        List<RigidBodyControl> droppedWeapons = new ArrayList<>();
        enemies.depthFirstTraversal(spatial -> {
            DynamicAnimControl ragdoll = spatial.getControl(DynamicAnimControl.class);
            if (ragdoll != null) {
                ragdolls.add(ragdoll);
            }
            RigidBodyControl weaponBody = spatial.getControl(RigidBodyControl.class);
            if (weaponBody != null) {
                droppedWeapons.add(weaponBody);
            }
        });
        for (DynamicAnimControl ragdoll : ragdolls) {
            gameLogicCore.getBulletAppState().getPhysicsSpace().remove(ragdoll);
            ragdoll.getSpatial().removeControl(ragdoll);
        }
        for (RigidBodyControl weaponBody : droppedWeapons) {
            gameLogicCore.getBulletAppState().getPhysicsSpace().remove(weaponBody);
            weaponBody.getSpatial().removeControl(weaponBody);
        }
        // snapshot: removeCharacter() unregisters each NPC from the very
        // registry this loop is walking
        for(CharacterInterface character: gameLogicCore.getCharacterRegistry().getCharacters()) {
            character.removeCharacter();
        }
    }

    public void attachInitialNPCs() {
        Node enemies = gameLogicCore.getEnemies();
        gameLogicCore.getApp().enqueue(() -> {
            gameLogicCore.getRootNode().attachChild(enemies);
        });
        attachNPCs();
    }

    @Override
    public void initPlayerComplete() {
        gameLogicCore.getPlayerCharacter().setInitializing(false);
    }

    @Override
    public void initNPCsComplete() {
        for(CharacterInterface character: gameLogicCore.getCharacterRegistry().getCharacters()) {
            if(character.isInitializing()) {
                character.setInitializing(false);
                LOGGER.log(Level.INFO, "NPC init COMPLETED");
            }
        }
    }

    public void attachNPCs() {
        for(CharacterInterface character: gameLogicCore.getCharacterRegistry().getCharacters()) {
            if(character.isInitializing()) {
                character.spawn();
            }
        }
    }
}