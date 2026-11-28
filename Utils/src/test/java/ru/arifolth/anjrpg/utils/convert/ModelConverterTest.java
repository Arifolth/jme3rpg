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

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.export.binary.BinaryLoader;
import com.jme3.material.MatParamTexture;
import com.jme3.material.plugins.J3MLoader;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ModelConverterTest {
    @TempDir
    Path tempDir;

    @Test
    @DisplayName("glb: a minimal binary glTF is converted into a loadable j3o")
    void convertsGlb() throws IOException {
        Path input = tempDir.resolve("triangle.glb");
        GlbTestAsset.writeTriangle(input);
        Path output = tempDir.resolve("triangle.j3o");

        new ModelConverter().convert(input, output, false);

        assertTrue(Files.isRegularFile(output));
        assertTrue(Files.size(output) > 0);
        assertEquals(1, countGeometries(loadJ3o(output)));
    }

    @Test
    @DisplayName("glb: the source file is not left open after conversion")
    void doesNotKeepSourceFileOpen() throws IOException {
        assumeTrue(Files.isDirectory(Path.of("/proc/self/fd")),
                "file descriptor inspection is only available on Linux");
        Path input = tempDir.resolve("leak.glb");
        GlbTestAsset.writeTriangle(input);

        try (InputStream ignored = Files.newInputStream(input)) {
            assertTrue(isFileOpen(input.toRealPath()), "descriptor check must detect an open file");
        }

        new ModelConverter().convert(input, tempDir.resolve("leak.j3o"), false);

        assertFalse(isFileOpen(input.toRealPath()), "input file is still open after conversion");
    }

    @Test
    @DisplayName("glb: an embedded base color texture survives conversion")
    void convertsTexturedGlb() throws IOException {
        Path input = tempDir.resolve("textured.glb");
        GlbTestAsset.writeTexturedTriangle(input);
        Path output = tempDir.resolve("textured.j3o");

        new ModelConverter().convert(input, output, false);

        Spatial loaded = loadJ3o(output);
        assertEquals(1, countGeometries(loaded));
        Geometry geometry = firstGeometry(loaded);
        assertNotNull(geometry);
        assertNotNull(geometry.getMaterial());
        assertNotNull(geometry.getMaterial().getTextureParam("BaseColorMap"));
    }

    @Test
    @DisplayName("gltf: external textures are embedded into the j3o")
    void embedsExternalTextures() throws IOException {
        Path input = tempDir.resolve("external.gltf");
        GlbTestAsset.writeExternalTexturedTriangle(input);
        Path output = tempDir.resolve("external.j3o");

        new ModelConverter().convert(input, output, false);

        AssetManager assetManager = new DesktopAssetManager();
        assetManager.registerLocator("/", ClasspathLocator.class);
        assetManager.registerLocator(tempDir.toString(), InMemoryFileLocator.class);
        assetManager.registerLoader(J3MLoader.class, "j3m", "j3md");
        assetManager.registerLoader(BinaryLoader.class, "j3o");
        Geometry geometry = firstGeometry(assetManager.loadModel(output.getFileName().toString()));
        assertNotNull(geometry);
        assertNotNull(geometry.getMaterial());
        MatParamTexture textureParam = geometry.getMaterial().getTextureParam("BaseColorMap");
        assertNotNull(textureParam);
        assertNotNull(textureParam.getTextureValue());
        assertNotNull(textureParam.getTextureValue().getImage());
        assertNull(textureParam.getTextureValue().getKey());
    }

    @Test
    @DisplayName("obj: a wavefront file is converted into a loadable j3o")
    void convertsObj() throws IOException {
        Path input = tempDir.resolve("triangle.obj");
        Files.writeString(input, """
                v 0 0 0
                v 1 0 0
                v 0 1 0
                f 1 2 3
                """);
        Path output = tempDir.resolve("triangle.j3o");

        new ModelConverter().convert(input, output, false);

        assertEquals(1, countGeometries(loadJ3o(output)));
    }

    @Test
    @DisplayName("j3o: a native model can be re-exported")
    void convertsJ3o() throws IOException {
        Path input = tempDir.resolve("triangle.glb");
        GlbTestAsset.writeTriangle(input);
        Path first = tempDir.resolve("first.j3o");
        Path second = tempDir.resolve("second.j3o");
        new ModelConverter().convert(input, first, false);

        new ModelConverter().convert(first, second, false);

        assertEquals(1, countGeometries(loadJ3o(second)));
    }

    @Test
    @DisplayName("output: an existing file is kept unless overwrite is requested")
    void doesNotOverwriteExistingOutput() throws IOException {
        Path input = tempDir.resolve("triangle.glb");
        GlbTestAsset.writeTriangle(input);
        Path output = tempDir.resolve("triangle.j3o");
        Files.writeString(output, "existing");

        IOException e = assertThrows(IOException.class,
                () -> new ModelConverter().convert(input, output, false));
        assertTrue(e.getMessage().contains("already exists"));

        new ModelConverter().convert(input, output, true);
        assertTrue(Files.size(output) > "existing".length());
    }

    @Test
    @DisplayName("input: a missing source model is reported")
    void rejectsMissingInput() {
        Path missing = tempDir.resolve("missing.glb");

        IOException e = assertThrows(IOException.class,
                () -> new ModelConverter().convert(missing, tempDir.resolve("missing.j3o"), false));
        assertTrue(e.getMessage().contains("does not exist"));
    }

    @Test
    @DisplayName("output: identical input and output paths are reported")
    void rejectsSameInputAndOutput() throws IOException {
        Path input = tempDir.resolve("triangle.glb");
        GlbTestAsset.writeTriangle(input);

        IOException e = assertThrows(IOException.class,
                () -> new ModelConverter().convert(input, input, true));
        assertTrue(e.getMessage().contains("different files"));
    }

    @Test
    @DisplayName("converter: the same file name in different folders is resolved independently")
    void convertsSameFileNameFromDifferentFolders() throws IOException {
        Path firstDir = Files.createDirectory(tempDir.resolve("first"));
        Path secondDir = Files.createDirectory(tempDir.resolve("second"));
        GlbTestAsset.writeTriangle(firstDir.resolve("triangle.glb"));
        GlbTestAsset.writeTexturedTriangle(secondDir.resolve("triangle.glb"));
        Path firstOutput = tempDir.resolve("first.j3o");
        Path secondOutput = tempDir.resolve("second.j3o");

        ModelConverter converter = new ModelConverter();
        converter.convert(firstDir.resolve("triangle.glb"), firstOutput, false);
        converter.convert(secondDir.resolve("triangle.glb"), secondOutput, false);

        Geometry first = firstGeometry(loadJ3o(firstOutput));
        Geometry second = firstGeometry(loadJ3o(secondOutput));
        assertNotNull(first);
        assertNotNull(second);
        assertNull(first.getMaterial().getTextureParam("BaseColorMap"));
        assertNotNull(second.getMaterial().getTextureParam("BaseColorMap"));
    }

    private Spatial loadJ3o(Path file) {
        AssetManager assetManager = new DesktopAssetManager();
        assetManager.registerLocator("/", ClasspathLocator.class);
        assetManager.registerLocator(file.getParent().toString(), InMemoryFileLocator.class);
        assetManager.registerLoader(J3MLoader.class, "j3m", "j3md");
        assetManager.registerLoader(BinaryLoader.class, "j3o");
        return assetManager.loadModel(file.getFileName().toString());
    }

    private static boolean isFileOpen(Path file) throws IOException {
        Path descriptors = Path.of("/proc/self/fd");
        if (!Files.isDirectory(descriptors)) {
            return false;
        }
        try (Stream<Path> stream = Files.list(descriptors)) {
            for (Path descriptor : (Iterable<Path>) stream::iterator) {
                try {
                    if (Files.readSymbolicLink(descriptor).equals(file)) {
                        return true;
                    }
                } catch (IOException ignored) {
                    // The descriptor was closed while iterating.
                }
            }
        }
        return false;
    }

    private static int countGeometries(Spatial spatial) {
        int count = spatial instanceof Geometry ? 1 : 0;
        if (spatial instanceof Node node) {
            for (Spatial child : node.getChildren()) {
                count += countGeometries(child);
            }
        }
        return count;
    }

    private static Geometry firstGeometry(Spatial spatial) {
        if (spatial instanceof Geometry geometry) {
            return geometry;
        }
        if (spatial instanceof Node node) {
            for (Spatial child : node.getChildren()) {
                Geometry geometry = firstGeometry(child);
                if (geometry != null) {
                    return geometry;
                }
            }
        }
        return null;
    }
}
