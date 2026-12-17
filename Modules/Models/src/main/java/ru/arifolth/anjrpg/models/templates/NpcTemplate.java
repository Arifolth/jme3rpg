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

package ru.arifolth.anjrpg.models.templates;

import ru.arifolth.anjrpg.interfaces.Constants;
import ru.arifolth.anjrpg.interfaces.stats.CharacterStats;
import ru.arifolth.anjrpg.models.AnimatedCharacter;
import ru.arifolth.anjrpg.models.NonPlayerCharacter;
import ru.arifolth.anjrpg.models.PlayerCharacter;

/**
 * Per-kind settings of the {@link ru.arifolth.anjrpg.models.NonPlayerCharacter}.
 * The REGULAR knight below is the single test NPC of the current setup;
 * future kinds (elites, field bosses, bosses, neutral NPCs - see the
 * GameDirector notes) plug in as new constants here, each with
 *  - its own body model and weapons (any GLB/j3o the asset pipeline
 *    produces; a null weapon model leaves that hand empty),
 *  - its own stats (base health/mana/stamina) and
 *  - its own adjustments (damage, firing/walking ranges, walk speed),
 *  - its death behaviour (physics ragdoll or the plain death clip),
 * without touching the NPC logic itself. All Mixamo-rigged bodies share the
 * joint layout, so the ragdoll (see RagdollController) needs no per-kind
 * setup either.
 */
public enum NpcTemplate {
    // The stechhelm knight with sword and shield - for now it reuses the
    // player's body and weapon models, exactly like the single test NPC
    // it replaces.
    REGULAR(
            NonPlayerCharacter.NPC_CHARACTER_MODEL,
            NonPlayerCharacter.SWORD_MODEL,
            NonPlayerCharacter.SHIELD_MODEL,
            Constants.MAXIMUM_HEALTH, Constants.MAXIMUM_MANA, Constants.MAXIMUM_STAMINA,
            Constants.DAMAGE,
            Constants.FIRING_RANGE, Constants.WALKING_RANGE, Constants.WALK_SPEED,
            true);

    private final String model;
    private final String swordModel;
    private final String shieldModel;
    private final float baseHealth;
    private final float baseMana;
    private final float baseStamina;
    private final float damage;
    private final float firingRange;
    private final float walkingRange;
    private final float walkSpeed;
    private final boolean ragdollOnDeath;

    NpcTemplate(String model, String swordModel, String shieldModel,
                float baseHealth, float baseMana, float baseStamina,
                float damage, float firingRange, float walkingRange,
                float walkSpeed, boolean ragdollOnDeath) {
        this.model = model;
        this.swordModel = swordModel;
        this.shieldModel = shieldModel;
        this.baseHealth = baseHealth;
        this.baseMana = baseMana;
        this.baseStamina = baseStamina;
        this.damage = damage;
        this.firingRange = firingRange;
        this.walkingRange = walkingRange;
        this.walkSpeed = walkSpeed;
        this.ragdollOnDeath = ragdollOnDeath;
    }

    public String getModel() {
        return model;
    }

    public String getSwordModel() {
        return swordModel;
    }

    public String getShieldModel() {
        return shieldModel;
    }

    public float getDamage() {
        return damage;
    }

    public float getFiringRange() {
        return firingRange;
    }

    public float getWalkingRange() {
        return walkingRange;
    }

    public float getWalkSpeed() {
        return walkSpeed;
    }

    public boolean isRagdollOnDeath() {
        return ragdollOnDeath;
    }

    public CharacterStats createStats() {
        return new CharacterStats(baseHealth, baseMana, baseStamina, 1);
    }
}
