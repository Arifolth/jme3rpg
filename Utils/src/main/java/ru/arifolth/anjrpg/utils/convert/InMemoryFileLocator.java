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
import com.jme3.asset.AssetLoadException;
import com.jme3.asset.AssetLocator;
import com.jme3.asset.AssetManager;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A read-only file locator that loads assets fully into memory before serving
 * them through {@link ByteArrayInputStream}.
 *
 * <p>jME's {@code GlbLoader} does not close the stream returned by
 * {@link AssetInfo#openStream()}. With the stock {@code FileLocator} that
 * stream is backed by a {@code FileInputStream}, which keeps the source file
 * locked on Windows until the JVM exits and prevents temporary directories
 * from being deleted. Serving in-memory bytes keeps the converter's file
 * handles closed while remaining transparent to the asset system.</p>
 *
 * <p>This class is public only because jME instantiates asset locators
 * reflectively; it is not part of the converter's public API.</p>
 */
public final class InMemoryFileLocator implements AssetLocator {
    private Path root;

    @Override
    public void setRootPath(String rootPath) {
        Path path = Path.of(rootPath).toAbsolutePath().normalize();
        if (!Files.isDirectory(path)) {
            throw new IllegalArgumentException("Given root path \"" + rootPath + "\" is not a directory");
        }
        root = path;
    }

    @Override
    public AssetInfo locate(AssetManager manager, AssetKey key) {
        Path file = root.resolve(key.getName()).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            return null;
        }

        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            throw new AssetLoadException("Failed to read " + file, e);
        }

        return new AssetInfo(manager, key) {
            @Override
            public InputStream openStream() {
                return new ByteArrayInputStream(bytes);
            }
        };
    }
}
