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

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The single source of truth for "which non-player characters are in the
 * world right now", see {@link CharacterRegistryInterface}.
 *
 * <p><b>Why a {@link ConcurrentHashMap} and not the old {@code WeakHashMap}:</b>
 * the legacy map relied on weak keys, but its values (the characters)
 * each hold a strong reference to their own node - the very key of their
 * entry - so no entry could ever be garbage-collected while registered;
 * the weak semantics were dead weight that only added the
 * non-thread-safe iterator that threw
 * {@link java.util.ConcurrentModificationException} the moment a dying
 * NPC (2nd and up - with a single one the removal always hit the last
 * entry, so {@code hasNext()} just returned false) unregistered itself
 * while the update loop was still walking the map. The registry makes
 * the same lifecycle explicit and thread safe: register on spawn,
 * unregister on ragdoll/teardown.</p>
 *
 * <p><b>The legacy {@link Map} contract:</b> this class also implements
 * {@link Map}&lt;Node, CharacterInterface&gt; so that the legacy
 * {@link GameLogicCoreInterface#getCharacterMap()} accessor can hand it
 * out unchanged - existing code keeps compiling and keeps working, but
 * every door into it (put/remove/iterate, from any thread) is now
 * safe: {@code ConcurrentHashMap} iterators are weakly consistent,
 * they never throw on concurrent modification. New code must use the
 * domain API above instead.</p>
 */
public class CharacterRegistry implements CharacterRegistryInterface, Map<Node, CharacterInterface> {

    private final ConcurrentHashMap<Node, CharacterInterface> characters = new ConcurrentHashMap<>();

    // ------------------------------------------------------------ domain API

    @Override
    public void register(CharacterInterface character) {
        if (character == null || character.getNode() == null) {
            throw new IllegalArgumentException("character and its node must be non-null");
        }
        characters.put(character.getNode(), character);
    }

    @Override
    public CharacterInterface getCharacter(Node node) {
        return node == null ? null : characters.get(node);
    }

    @Override
    public CharacterInterface unregister(Node node) {
        return node == null ? null : characters.remove(node);
    }

    @Override
    public boolean unregister(CharacterInterface character) {
        return character != null && characters.remove(character.getNode(), character);
    }

    @Override
    public boolean containsCharacter(CharacterInterface character) {
        return character != null && characters.get(character.getNode()) == character;
    }

    @Override
    public List<CharacterInterface> getCharacters() {
        // immutable point-in-time copy: iterating it can never fail, no
        // matter who registers/unregisters concurrently
        return List.copyOf(characters.values());
    }

    @Override
    public int size() {
        return characters.size();
    }

    @Override
    public boolean isEmpty() {
        return characters.isEmpty();
    }

    @Override
    public void clear() {
        characters.clear();
    }

    // ------------------------------------------------- legacy Map bridge API

    /**
     * Legacy {@link Map} door - same as {@link #register(CharacterInterface)}.
     * The key must be the character's own node, so a stale key can never
     * desynchronize the registry.
     */
    @Override
    public CharacterInterface put(Node key, CharacterInterface value) {
        if (key == null || value == null || key != value.getNode()) {
            throw new IllegalArgumentException("key must be value.getNode()");
        }
        return characters.put(key, value);
    }

    @Override
    public CharacterInterface get(Object key) {
        return characters.get(key);
    }

    @Override
    public CharacterInterface remove(Object key) {
        return characters.remove(key);
    }

    @Override
    public boolean containsKey(Object key) {
        return characters.containsKey(key);
    }

    @Override
    public boolean containsValue(Object value) {
        return characters.containsValue(value);
    }

    @Override
    public void putAll(Map<? extends Node, ? extends CharacterInterface> m) {
        for (Entry<? extends Node, ? extends CharacterInterface> e : m.entrySet()) {
            put(e.getKey(), e.getValue());
        }
    }

    @Override
    public Set<Node> keySet() {
        return characters.keySet();
    }

    @Override
    public Collection<CharacterInterface> values() {
        return characters.values();
    }

    @Override
    public Set<Entry<Node, CharacterInterface>> entrySet() {
        return characters.entrySet();
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof Map && characters.equals(o));
    }

    @Override
    public int hashCode() {
        return characters.hashCode();
    }

    @Override
    public String toString() {
        return "CharacterRegistry" + characters;
    }
}
