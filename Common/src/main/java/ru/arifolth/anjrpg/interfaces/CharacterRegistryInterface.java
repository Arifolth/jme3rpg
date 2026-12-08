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

import com.jme3.scene.Node;

import java.util.List;

/**
 * Thread safe access to every NON-PLAYER character that is currently
 * part of the game world (the player is managed separately through
 * {@link GameLogicCoreInterface#getPlayerCharacter()} and never enters
 * this registry).
 *
 * <p>Characters die, ragdoll and spawn from several threads at once: the
 * render/update loop ticks them and unregisters the dead ones
 * ({@code NonPlayerCharacter#becomeRagdoll}), the menu/loading paths
 * spawn and tear down whole waves, and event bus listeners run on their
 * own dispatcher thread. Every method below may therefore be called
 * from any thread, concurrently, without external locking - structural
 * changes are atomic and iteration is based on point-in-time snapshots,
 * so a character unregistering itself while someone else iterates can
 * never throw a {@link java.util.ConcurrentModificationException}.</p>
 *
 * <p>Registering/unregistering is pure bookkeeping: it only decides
 * whether a character is still ticked, targeted and swept up by the
 * game loops. It does NOT tear down a character - that remains the
 * character's own {@link CharacterInterface#removeCharacter()} job,
 * which calls {@link #unregister(CharacterInterface)} as one of its
 * last steps.</p>
 */
public interface CharacterRegistryInterface {
    /**
     * Adds a character to the world, keyed by its own node
     * ({@link CharacterInterface#getNode()}). Re-registering the same
     * node replaces the previous entry.
     *
     * @throws IllegalArgumentException if the character or its node is null
     */
    void register(CharacterInterface character);

    /** Returns the character bound to that node, or {@code null}. */
    CharacterInterface getCharacter(Node node);

    /**
     * Unregisters the character bound to that node (bookkeeping only -
     * see the class javadoc) and returns it, or {@code null} if absent.
     */
    CharacterInterface unregister(Node node);

    /**
     * Unregisters exactly this character, and only if the node key still
     * maps to this very instance (no accidental removal of a replacement
     * registered under the same node).
     *
     * @return {@code true} if the registry entry was removed
     */
    boolean unregister(CharacterInterface character);

    /**
     * Whether this exact character instance is currently registered
     * under its own node.
     */
    boolean containsCharacter(CharacterInterface character);

    /**
     * A point-in-time snapshot of all registered characters. The list
     * is immutable and owned by the caller's frame: characters that
     * unregister or register while the caller iterates it are simply
     * not (or no longer) part of that snapshot - iteration can never
     * fail. The registry itself should be asked again when fresh state
     * matters.
     */
    List<CharacterInterface> getCharacters();

    /** Current number of registered characters. */
    int size();

    /** Whether no character is registered. */
    boolean isEmpty();

    /** Removes every registered character (bookkeeping only). */
    void clear();
}
