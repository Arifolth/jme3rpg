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

package ru.arifolth.sound;

import com.jme3.asset.AssetManager;
import com.jme3.audio.AudioNode;
import com.jme3.audio.AudioSource;
import ru.arifolth.anjrpg.events.EventBus;
import ru.arifolth.anjrpg.events.GameEventListener;
import ru.arifolth.anjrpg.events.GameStateChangedEvent;
import ru.arifolth.anjrpg.interfaces.*;

import java.util.EnumSet;
import java.util.logging.Level;
import java.util.logging.Logger;

public class SoundManager implements SoundManagerInterface {
    final private static Logger LOGGER = Logger.getLogger(SoundManager.class.getName());
    private float soundVolume = Constants.SOUND_VOLUME;

    private float musicVolume = soundVolume * Constants.MUSIC_VOLUME_MULTIPLIER;
    private AudioNode currentMusicNode;

    private AudioNode currentAmbientSound;
    private MusicTypeEnum nextMusicType;

    private SoundTypeEnum nextAmbientSoundType;

    private float fadeOut;

    private EventBus eventBus;

    // Field-held listener (Pattern A): required so it can be unsubscribed
    // via attachEventBus() if this SoundManager is ever re-wired to a
    // different bus. An inline lambda passed straight to subscribe() could
    // not be unsubscribed later.
    private final GameEventListener<GameStateChangedEvent> stateListener =
            this::onGameStateChanged;

    @Override
    public AudioNode getCurrentMusicNode() {
        return currentMusicNode;
    }

    @Override
    public void fadeMusicOut(float tpf, MusicTypeEnum nextMusicType) {
        if(fadeOut == 0) {
            fadeOut = tpf / 2;
        }
        this.nextMusicType = nextMusicType;
    }

    @Override
    public void changeAmbientSound(float tpf, SoundTypeEnum nextAmbientSound) {
        if(null != nextAmbientSound) {
            this.nextAmbientSoundType = nextAmbientSound;
        }
    }

    @Override
    public void attachEventBus(EventBus eventBus) {
        if(this.eventBus != null) {
            this.eventBus.unsubscribe(GameStateChangedEvent.class, stateListener);
        }
        this.eventBus = eventBus;
        eventBus.subscribe(GameStateChangedEvent.class, stateListener);
    }

    /**
     * Reacts to a committed {@link GameStateChangedEvent}. This is the same
     * fade-decision logic and the same two calls that used to live directly
     * in {@code GameStateManager.changeState(float)}; only the trigger
     * changed, from a direct method call to a subscribed event.
     */
    private void onGameStateChanged(GameStateChangedEvent event) {
        GameState to = event.getTo();

        boolean shouldFade =
                AudioSource.Status.Stopped.equals(currentMusicNode != null ? currentMusicNode.getStatus() : null)
                || to.equals(GameState.BATTLE)
                || to.equals(GameState.CALM)
                || to.equals(GameState.DEATH);

        if(shouldFade) {
            fadeMusicOut(Constants.CHANGE_GAME_STATE_TPF, to.getMusicType());
        }
        changeAmbientSound(Constants.CHANGE_GAME_STATE_TPF, to.getAmbientSound());
    }

    public SoundManager(AssetManager assetManager) {
        SoundTypeEnum.setAssetManager(assetManager);
        MusicTypeEnum.setAssetManager(assetManager);
    }

    @Override
    public void initialize() {
        EnumSet.allOf(SoundTypeEnum.class).forEach(SoundTypeEnum::init);
        EnumSet.allOf(MusicTypeEnum.class).forEach(MusicTypeEnum::init);
    }

    public AudioNode getSoundNode(AudioType soundType) {
        return SoundTypeEnum.getClone(soundType);
    }

    public AudioNode getMusicNode(AudioType musicType) {
        return MusicTypeEnum.getOriginal(musicType);
    }

    @Override
    public AudioNode getMenuNode() {
        return SoundTypeEnum.getOriginal(SoundTypeEnum.MENU);
    }

    @Override
    public void update(float tpf) {
        handleMusic();
        handleAmbientSoundChange();
    }

    private void handleAmbientSoundChange() {
        if(nextAmbientSoundType != null) {
            LOGGER.log(Level.INFO, "nextAmbientSoundType == " + nextAmbientSoundType.name());

            if(currentAmbientSound != null)
                currentAmbientSound.stop();
            currentAmbientSound = getSoundNode(nextAmbientSoundType);
            nextAmbientSoundType = null;
            currentAmbientSound.play();
        }
    }

    private void handleMusic() {
        if((fadeOut > 0) && (currentMusicNode.getVolume() > 0)) {
            float volume = currentMusicNode.getVolume() - fadeOut;
            currentMusicNode.setVolume(Math.max(volume, 0f));
        } else if(nextMusicType != null){
            fadeOut = 0;
            if(currentMusicNode != null)
                currentMusicNode.stop();
            currentMusicNode = getMusicNode(nextMusicType);
            nextMusicType = null;
            currentMusicNode.setVolume(musicVolume);
            currentMusicNode.play();
        }
    }

    @Override
    public void setNextMusicType(MusicTypeEnum nextMusicType) {
        this.nextMusicType = nextMusicType;
    }

    public void setVolume(float volume) {
        this.soundVolume = volume;
        this.musicVolume = soundVolume * Constants.MUSIC_VOLUME_MULTIPLIER;
    }

    public void reInitialize(GameLogicCoreInterface gameLogicCore) {
        {
            //iterate over sound nodes. For now we have only Foot Steps
            String soundName = SoundTypeEnum.FOOTSTEPS.name();
            ((AudioNode) gameLogicCore.getPlayerCharacter().getNode().getChild(soundName)).setVolume(soundVolume);
            // snapshot: this runs from the audio menu while the update
            // loop keeps ticking (and killing) characters in parallel
            gameLogicCore.getCharacterRegistry().getCharacters().forEach(
                character -> ((AudioNode) character.getNode().getChild(soundName)).setVolume(soundVolume)
            );

            SoundTypeEnum.reInitialize(soundVolume);
        }
        {
            currentMusicNode.setVolume(musicVolume);
            MusicTypeEnum.reInitialize(musicVolume);
        }
    }
}
