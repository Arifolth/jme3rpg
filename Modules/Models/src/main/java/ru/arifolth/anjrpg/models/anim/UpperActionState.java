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

package ru.arifolth.anjrpg.models.anim;

/**
 * States of the upper-body action layer (spec section 2.2).
 *
 * NONE  - no upper action, the masked joints show the locomotion pose.
 * PARRY - timed one-shot; plays to completion even if RMB is released early.
 * BLOCK - held pose for as long as RMB is held (frozen guard when the model
 *         has no dedicated block clip, looping clip when it has one).
 * ATTACK- one-shot sword swing; on completion falls back to BLOCK if RMB is
 *         still held, otherwise the layer fades out to NONE.
 */
public enum UpperActionState {
    NONE,
    PARRY,
    BLOCK,
    ATTACK
}
