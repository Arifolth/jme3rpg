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

package ru.arifolth.anjrpg.models;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.SkinningControl;
import com.jme3.audio.AudioNode;
import com.jme3.bounding.BoundingBox;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.Control;
import com.jme3.scene.debug.custom.ArmatureDebugAppState;
import com.jme3.scene.plugins.gltf.GltfModelKey;
import com.jme3.system.AppSettings;
import ru.arifolth.anjrpg.interfaces.Constants;
import ru.arifolth.anjrpg.interfaces.Debug;
import ru.arifolth.anjrpg.interfaces.SoundTypeEnum;
import ru.arifolth.anjrpg.models.adapters.EquipmentSlot;
import ru.arifolth.anjrpg.models.adapters.ModelAdapter;
import ru.arifolth.anjrpg.models.adapters.ModelAdapters;

import java.util.logging.Logger;

/*
 *  Character model: Meshy humanoid bodies (Mixamo rig, GLB) with sword and
 *  shield. All attachment tuning (which joint an item hangs on and with
 *  which offset/rotation/scale) lives in the per-model adapter, see
 *  ModelAdapters - the values were tuned per family in TestGltfLoading
 *  (GameClient tests); the attachment nodes live inside the scaled model
 *  space, so weapons keep their relative position/size automatically.
 */
public abstract class AnimatedCharacter extends BaseCharacter {
    final private static Logger LOGGER = Logger.getLogger(AnimatedCharacter.class.getName());

    // Default weapon models of the knight (loaded per character and
    // attached to the armature, see attachWeapons()). Instance level so NPC
    // kinds (see NpcTemplate) can carry different weapons - a null model
    // leaves that hand empty.
    public static final String SHIELD_MODEL = "Models/Characters/stechhelmkn/Meshy_AI_jousting_targe_lowpoly_game_asset_20261126_texture.j3o";
    public static final String SWORD_MODEL = "Models/Characters/stechhelmkn/Meshy_AI_Boden_Knight_Sword_Upward_Low_Poly_20261125_texture.j3o";

    protected String model;
    protected String swordModel = SWORD_MODEL;
    protected String shieldModel = SHIELD_MODEL;
    // the per-model adapter of THIS body: joint names + attachment tuning
    // of every equipment slot (sword, shield, later scabbard/two-handed
    // sword/axe ...), resolved from the model path at init - see
    // ModelAdapters and resolveModelAdapter()
    protected ModelAdapter modelAdapter;
    private AnimComposer animComposer;
    // protected (not private) so test rigs (see VerifyRagdoll) can build
    // the model synthetically instead of loading it from an asset
    protected SkinningControl skinningControl;
    // the sword/shield attachment subtrees (SwordOffset/ShieldOffset with
    // the weapon model inside), set while they hang on the armature
    // joints - the death ragdoll takes them OFF the bones (see
    // RagdollController) so the weapons drop as separate weighted bodies
    // instead of riding the corpse
    protected Spatial swordAttachment;
    protected Spatial shieldAttachment;
    // the spatial that DIRECTLY carries the SkinningControl - the GLTF
    // loader may place it on an inner scene node, but controls like the
    // death ragdoll (see RagdollController) must be added exactly there
    protected Spatial skinningSpatial;

    protected void initializeCharacterModel() {
        // resolve the per-model adapter first: the weapon binding below (and
        // the tunable per-model settings) hang off it
        modelAdapter = resolveModelAdapter();

        // GLTF loader - the same way as validated in TestGltfLoading
        characterModel = gameLogicCore.getAssetManager().loadModel(new GltfModelKey(model));
        characterModel.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);

        // The GLTF loader puts AnimComposer/SkinningControl on the scene root
        // of the model, search for them recursively
        skinningControl = findControl(characterModel, SkinningControl.class);
        if (null != skinningControl) {
            skinningControl.setHardwareSkinningPreferred(true);
        }
        animComposer = findControl(characterModel, AnimComposer.class);
        if (null == animComposer) {
            LOGGER.warning("No AnimComposer found in " + model + ", animations will not play!");
        }
        skinningSpatial = findSpatialWithControl(characterModel, SkinningControl.class);

        fitModelToCharacterCapsule();

        attachWeapons();
    }

    @Override
    public void initializeModelLod() {
        //NO LOD, override if necessary
    }

    /**
     * The knight GLB is exported in meters (~1.8 units tall) while the game
     * world (terrain, vegetation, physics capsule) is built around the old
     * ninja model of about CAPSULE_HEIGHT units. Scale the model to the
     * capsule height and place its feet on the capsule bottom, the way
     * MODEL_ADJUSTMENT positions the capsule above the terrain.
     */
    private void fitModelToCharacterCapsule() {
        if (!(characterModel.getWorldBound() instanceof BoundingBox)) {
            LOGGER.warning("No bounding box on " + model + ", model fit skipped");
            return;
        }

        BoundingBox box = (BoundingBox) characterModel.getWorldBound();
        float rawHeight = box.getYExtent() * 2f;
        if (rawHeight <= 0f) {
            return;
        }

        float scale = Constants.CAPSULE_HEIGHT / rawHeight;
        // bind pose feet position (usually at/near the origin for Mixamo exports)
        float scaledFeetY = (box.getCenter().y - box.getYExtent()) * scale;

        characterModel.scale(scale);
        // put the feet on the bottom of the physics capsule
        characterModel.move(0f, -Constants.CAPSULE_HEIGHT / 2f - scaledFeetY, 0f);
    }

    /**
     * The adapter of this character's model family: which joints equipment
     * binds to and with which transforms (ModelAdapters picks it from the
     * model path - the player's knight body the knight adapter, an NPC
     * template with a skeleton-warrior body the skeleton adapter). A
     * character class that must pin one specific adapter overrides this.
     */
    protected ModelAdapter resolveModelAdapter() {
        return ModelAdapters.forModel(model);
    }

    /**
     * Attaches sword and shield to the armature joints through the
     * per-model adapter (the offsets are tuned per family in
     * TestGltfLoading and live in the adapters, overridable from
     * assets/Anim/masks/<model>.properties). The attachment nodes are
     * children of the joints, so the weapons follow the hand/forearm
     * motion during animations.
     */
    private void attachWeapons() {
        if (null == skinningControl) {
            return;
        }

        swordAttachment = bindEquipment(EquipmentSlot.SWORD, swordModel);
        shieldAttachment = bindEquipment(EquipmentSlot.SHIELD, shieldModel);
    }

    /**
     * Loads one equipment item and binds it to its slot through the
     * per-model adapter - the single call that used to be the hardcoded
     * attachSword/attachShield of the knight.
     *
     * @param slot           the equipment slot (SWORD, SHIELD, later
     *                       scabbard/two-handed/axe ...)
     * @param equipmentModel the item model path (null leaves that hand
     *                       empty)
     * @return the offset node hanging on the joint (kept for the death
     *         ragdoll, see RagdollController), or null when unbound
     */
    protected Spatial bindEquipment(EquipmentSlot slot, String equipmentModel) {
        if (equipmentModel == null || modelAdapter == null) {
            return null;
        }

        Spatial item = gameLogicCore.getAssetManager().loadModel(new GltfModelKey(equipmentModel));
        item.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);

        Node offset = modelAdapter.attach(skinningControl, slot, item, model);
        if (offset == null) {
            LOGGER.warning("Could not bind " + slot + " of " + model
                    + " (the model adapter has no attachment for it)");
        }
        return offset;
    }

    @Override
    protected void initializeAnimation() {
        if (null == animComposer || null == skinningControl) {
            return;
        }

        // Layer setup (upper-body mask, blend layer) moved into
        // AnimationChannelController, created lazily by the AnimationDelegate
        // on first use. The controller adopts whatever runs on the base
        // layer, so starting with the idle stance here is enough (loops by
        // default).
        animComposer.setCurrentAction(AnimConstants.IDLE);
    }

    @Override
    protected void initializeSkeletonDebug() {
        AppSettings settings = gameLogicCore.getApp().getContext().getSettings();
        boolean debug = settings.getBoolean(Constants.DEBUG);
        if(debug) {
            //debug armature - replaces the legacy SkeletonDebugger
            ArmatureDebugAppState armatureDebugAppState = gameLogicCore.getApp().getStateManager().getState(ArmatureDebugAppState.class);
            if (null == armatureDebugAppState) {
                armatureDebugAppState = new ArmatureDebugAppState();
                gameLogicCore.getApp().getStateManager().attach(armatureDebugAppState);
            }
            if (null != skinningControl) {
                armatureDebugAppState.addArmatureFrom(skinningControl);
            }

            Debug.showNodeAxes(gameLogicCore.getAssetManager(), this.getNode(), 5);
        }
    }

    @Override
    public void initializeSounds() {
        getNode().detachChildNamed(SoundTypeEnum.FOOTSTEPS.name());

        AudioNode audioNode = gameLogicCore.getSoundManager().getSoundNode(SoundTypeEnum.FOOTSTEPS);
        audioNode.setName(SoundTypeEnum.FOOTSTEPS.name());

        getNode().attachChild(audioNode);
    }

    protected void playSound(AudioNode swordSoundNode) {
        getNode().attachChild(swordSoundNode);
        swordSoundNode.play();
        getNode().detachChildNamed(swordSoundNode.getName());
    }

    protected AudioNode getSwordBlockNode() {
        AudioNode audioNode = gameLogicCore.getSoundManager().getSoundNode(SoundTypeEnum.SWORD_BLOCK);
        audioNode.setName(SoundTypeEnum.SWORD_BLOCK.name());
        return audioNode;
    }

    protected AudioNode getSwordSwingNode() {
        AudioNode audioNode = gameLogicCore.getSoundManager().getSoundNode(SoundTypeEnum.SWORD_SWING);
        audioNode.setName(SoundTypeEnum.SWORD_SWING.name());
        return audioNode;
    }

    protected AudioNode getJumpNode() {
        AudioNode audioNode = gameLogicCore.getSoundManager().getSoundNode(SoundTypeEnum.JUMP);
        audioNode.setName(SoundTypeEnum.JUMP.name());
        return audioNode;
    }

    protected AudioNode getSwordHitNode() {
        AudioNode audioNode = gameLogicCore.getSoundManager().getSoundNode(SoundTypeEnum.SWORD_HIT);
        audioNode.setName(SoundTypeEnum.SWORD_HIT.name());
        return audioNode;
    }

    protected AudioNode getPlayerStepsNode(boolean running) {
        AudioNode playerStepsNode = (AudioNode) (getNode().getChild(SoundTypeEnum.FOOTSTEPS.name()));
        if (!running) {
            playerStepsNode.setPitch(0.65f);
        } else {
            playerStepsNode.setPitch(1.05f);
        }
        return playerStepsNode;
    }

    public AnimComposer getAnimComposer() {
        return animComposer;
    }

    public SkinningControl getSkinningControl() {
        return skinningControl;
    }

    /**
     * The spatial that DIRECTLY carries the SkinningControl - the death
     * ragdoll (see RagdollController) must be added there, not to the model
     * root, or the control finds no armature.
     */
    public Spatial getSkinningSpatial() {
        return skinningSpatial;
    }

    /**
     * The subtree that hangs the sword on the right-hand joint, or null if
     * this character kind carries no sword. The death ragdoll detaches it
     * from the bone (see RagdollController) so the sword drops as its own
     * weighted body - null also means "already dropped".
     */
    public Spatial getSwordAttachment() {
        return swordAttachment;
    }

    /**
     * The subtree that hangs the shield on the left-forearm joint, or null
     * if this character kind carries no shield - see
     * {@link #getSwordAttachment()}.
     */
    public Spatial getShieldAttachment() {
        return shieldAttachment;
    }

    protected void setSwordModel(String swordModel) {
        this.swordModel = swordModel;
    }

    protected void setShieldModel(String shieldModel) {
        this.shieldModel = shieldModel;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    /**
     * The spatial that DIRECTLY carries the given control (the GLTF loader
     * may place it on an inner scene node), or null if the subtree has none.
     */
    private Spatial findSpatialWithControl(Spatial s, Class<? extends Control> controlClass) {
        if (s.getControl(controlClass) != null) {
            return s;
        }
        if (s instanceof Node) {
            Node n = (Node) s;
            for (Spatial spatial : n.getChildren()) {
                Spatial found = findSpatialWithControl(spatial, controlClass);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * The GLTF loader may place the controls on an inner scene node of the
     * model (the same helper as in TestGltfLoading).
     */
    private <T extends Control> T findControl(Spatial s, Class<T> controlClass) {
        T ctrl = s.getControl(controlClass);
        if (ctrl != null) {
            return ctrl;
        }
        if (s instanceof Node) {
            Node n = (Node) s;
            for (Spatial spatial : n.getChildren()) {
                ctrl = findControl(spatial, controlClass);
                if (ctrl != null) {
                    return ctrl;
                }
            }
        }
        return null;
    }
}
