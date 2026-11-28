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

package ru.arifolth.anjrpg.utils.convert;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.ModelKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class InMemoryFileLocatorTest {
    @TempDir
    Path tempDir;

    @Test
    @DisplayName("in-memory locator: serves bytes without keeping the file open")
    void servesBytesFromMemory() throws IOException {
        Path file = tempDir.resolve("asset.bin");
        Files.write(file, new byte[]{1, 2, 3});
        InMemoryFileLocator locator = new InMemoryFileLocator();
        locator.setRootPath(tempDir.toString());

        AssetInfo info = locator.locate(null, new ModelKey("asset.bin"));

        assertNotNull(info);
        try (InputStream input = info.openStream()) {
            assertInstanceOf(ByteArrayInputStream.class, input);
            assertArrayEquals(new byte[]{1, 2, 3}, input.readAllBytes());
        }
        try (InputStream second = info.openStream()) {
            assertEquals(1, second.read(), "every openStream() call starts at the beginning");
        }
    }

    @Test
    @DisplayName("in-memory locator: missing and escaping paths are not located")
    void rejectsMissingAndEscapingPaths() throws IOException {
        Files.write(tempDir.resolve("inside.bin"), new byte[]{1});
        InMemoryFileLocator locator = new InMemoryFileLocator();
        locator.setRootPath(tempDir.toString());

        assertNull(locator.locate(null, new ModelKey("missing.bin")));

        AssetKey escaping = new AssetKey() {
            @Override
            public String getName() {
                return "../outside.bin";
            }
        };
        assertNull(locator.locate(null, escaping));
    }
}
