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

import com.jme3.bullet.control.CharacterControl;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.Picture;
import ru.arifolth.anjrpg.interfaces.bars.BarInterface;
import ru.arifolth.anjrpg.interfaces.bars.HealthBarInterface;
import ru.arifolth.anjrpg.interfaces.bars.ManaBarInterface;
import ru.arifolth.anjrpg.interfaces.bars.StaminaBarInterface;
import ru.arifolth.anjrpg.interfaces.stats.CharacterStats;

public interface CharacterInterface {

    void removeCharacter();

    void update(float tpf);
    Spatial getCharacterModel();
    CharacterControl getCharacterControl();
    Node getNode();

    void initializeSounds();

    void setCam(Camera cam);

    void setLeft(boolean pressed);

    void setRight(boolean pressed);

    void setUp(boolean pressed);

    void setDown(boolean pressed);

    void setJump_pressed(boolean b);

    boolean isJump_pressed();

    void setRunning(boolean pressed);

    boolean isCapture_mouse();

    boolean isJumping();

    void setJumping(boolean jumping);

    void setBlock_pressed(boolean pressed);

    boolean isBlock_pressed();

    void setBlocking(boolean b);

    void setAttacking(boolean b);

    boolean isAttack_pressed();

    void setAttack_pressed(boolean pressed);

    void initialize(GameLogicCoreInterface gameLogicCore);

    void setDamageIndicator(Picture damageIndicator);

    void resetShootCounter();

    void resetShootCounterByQuarter();

    void shootUpdate(float tpf);

    boolean isReady();

    void spawn();

    void die();

    AnimationDelegateInterface getAnimationDelegate();

    boolean isAttacking();

    boolean isBlocking();

    void initializeModelLod();

    HealthBarInterface getHealthBar();
    StaminaBarInterface getStaminaBar();
    ManaBarInterface getManaBar();
    CharacterStats getStats();
    void setInitializing(boolean initializing);

    boolean isDead();

    boolean isInitializing();

    boolean isInCombat();

    void lockOnTarget();

    /**
     * The character currently locked on, or {@code null}. This used to
     * return a live map iterator alongside the target (the lock-on
     * "cursor"), which went stale - or threw - the moment a locked
     * character died and unregistered itself; an iterator can never be
     * part of a thread safe API, so the lock is a plain character
     * reference now (resolved against a registry snapshot).
     */
    CharacterInterface getLockedOnCharacter();
}
