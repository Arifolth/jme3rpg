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
import com.jme3.asset.ModelKey;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.export.binary.BinaryLoader;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamTexture;
import com.jme3.material.Material;
import com.jme3.material.plugins.J3MLoader;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.plugins.MTLLoader;
import com.jme3.scene.plugins.OBJLoader;
import com.jme3.scene.plugins.fbx.FbxLoader;
import com.jme3.scene.plugins.gltf.BinLoader;
import com.jme3.scene.plugins.gltf.GlbLoader;
import com.jme3.scene.plugins.gltf.GltfLoader;
import com.jme3.scene.plugins.gltf.GltfModelKey;
import com.jme3.texture.Texture;
import com.jme3.texture.plugins.AWTLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * Loads a model through jMonkeyEngine's asset system and stores it as a
 * self-contained {@code .j3o} file.
 *
 * <p>The converter is independent of the game client: it builds its own
 * {@link AssetManager}, registers only the loaders needed for model conversion
 * and uses jME's {@link BinaryExporter}. No OpenGL context is created, so the
 * conversion works in a headless build or server environment.</p>
 */
public class ModelConverter {
    private static final Set<String> GLTF_EXTENSIONS = Set.of("glb", "gltf");

    /**
     * Converts the supplied model into a {@code .j3o} file.
     *
     * @param input     the source model, in any format supported by the
     *                  registered jME loaders
     * @param output    the destination {@code .j3o} file
     * @param overwrite whether an existing output file may be replaced
     * @return the absolute path of the written file
     * @throws IOException if the input cannot be read or the output cannot be written
     */
    public Path convert(Path input, Path output, boolean overwrite) throws IOException {
        Path source = input.toAbsolutePath().normalize();
        Path target = output.toAbsolutePath().normalize();

        if (!Files.isRegularFile(source)) {
            throw new IOException("Input file does not exist or is not a regular file: " + source);
        }
        if (source.equals(target)
                || (Files.exists(target) && Files.isSameFile(source, target))) {
            throw new IOException("Input and output must be different files: " + source);
        }
        if (Files.exists(target) && !overwrite) {
            throw new IOException("Output file already exists: " + target + " (use --force to overwrite)");
        }

        Path folder = source.getParent();
        if (folder == null) {
            throw new IOException("Input file has no parent folder: " + source);
        }

        AssetManager assetManager = createAssetManager();
        assetManager.registerLocator(folder.toString(), InMemoryFileLocator.class);
        Spatial model = assetManager.loadModel(modelKey(source.getFileName().toString()));
        embedTextures(model);
        BinaryExporter.getInstance().save(model, target.toFile(), true);
        return target;
    }

    /**
     * Detaches textures from their source files so that {@link BinaryExporter}
     * writes the pixel data into the {@code .j3o} instead of a file reference.
     * This keeps the exported model self-contained when the source model used
     * external images.
     *
     * @param model the loaded scene graph
     */
    private static void embedTextures(Spatial model) {
        model.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry geometry) {
                Material material = geometry.getMaterial();
                if (material == null) {
                    return;
                }
                for (MatParam param : material.getParams()) {
                    if (param instanceof MatParamTexture textureParam) {
                        Texture texture = textureParam.getTextureValue();
                        if (texture != null) {
                            texture.setKey(null);
                        }
                    }
                }
            }
        });
    }

    private static AssetManager createAssetManager() {
        DesktopAssetManager assetManager = new DesktopAssetManager();
        assetManager.registerLocator("/", ClasspathLocator.class);
        assetManager.registerLoader(J3MLoader.class, "j3m", "j3md");
        assetManager.registerLoader(AWTLoader.class, "jpg", "jpeg", "png", "bmp", "gif");
        assetManager.registerLoader(BinaryLoader.class, "j3o", "j3f");
        assetManager.registerLoader(GltfLoader.class, "gltf");
        assetManager.registerLoader(GlbLoader.class, "glb");
        assetManager.registerLoader(BinLoader.class, "bin");
        assetManager.registerLoader(OBJLoader.class, "obj");
        assetManager.registerLoader(MTLLoader.class, "mtl");
        assetManager.registerLoader(FbxLoader.class, "fbx");
        return assetManager;
    }

    private static ModelKey modelKey(String fileName) {
        String extension = extensionOf(fileName);
        return GLTF_EXTENSIONS.contains(extension)
                ? new GltfModelKey(fileName)
                : new ModelKey(fileName);
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
