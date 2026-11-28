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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes minimal glTF 2.0 binary assets used by the converter tests.
 */
final class GlbTestAsset {
    private static final int GLB_MAGIC = 0x46546C67;
    private static final int JSON_CHUNK_TYPE = 0x4E4F534A;
    private static final int BIN_CHUNK_TYPE = 0x004E4942;

    private static final int POSITION_BYTES = 36;
    private static final int INDEX_BYTES = 6;
    private static final int UV_OFFSET = 44;
    private static final int IMAGE_OFFSET = 68;

    private static final byte[] POSITIONS = positions();
    private static final byte[] INDICES = indices();
    private static final byte[] TEXTURE_COORDINATES = textureCoordinates();

    private GlbTestAsset() {
    }

    static void writeTriangle(Path file) throws IOException {
        String json = """
                {
                  "asset": {"version": "2.0"},
                  "scene": 0,
                  "scenes": [{"nodes": [0]}],
                  "nodes": [{"mesh": 0}],
                  "meshes": [{"primitives": [{"attributes": {"POSITION": 0}}]}],
                  "accessors": [{"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3",
                                 "min": [0.0, 0.0, 0.0], "max": [1.0, 1.0, 0.0]}],
                  "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 36, "target": 34962}],
                  "buffers": [{"byteLength": 36}]
                }
                """;
        Files.write(file, glb(json, POSITIONS));
    }

    static void writeTexturedTriangle(Path file) throws IOException {
        byte[] image = onePixelPng();
        byte[] buffer = new byte[IMAGE_OFFSET + image.length];
        System.arraycopy(POSITIONS, 0, buffer, 0, POSITION_BYTES);
        System.arraycopy(INDICES, 0, buffer, POSITION_BYTES, INDEX_BYTES);
        System.arraycopy(TEXTURE_COORDINATES, 0, buffer, UV_OFFSET, TEXTURE_COORDINATES.length);
        System.arraycopy(image, 0, buffer, IMAGE_OFFSET, image.length);

        String json = String.format("""
                {
                  "asset": {"version": "2.0"},
                  "scene": 0,
                  "scenes": [{"nodes": [0]}],
                  "nodes": [{"mesh": 0}],
                  "meshes": [{"primitives": [{"attributes": {"POSITION": 0, "TEXCOORD_0": 2},
                                             "indices": 1, "material": 0}]}],
                  "materials": [{"pbrMetallicRoughness": {"baseColorTexture": {"index": 0}}}],
                  "textures": [{"source": 0}],
                  "images": [{"bufferView": 3, "mimeType": "image/png"}],
                  "accessors": [
                    {"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3",
                     "min": [0.0, 0.0, 0.0], "max": [1.0, 1.0, 0.0]},
                    {"bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR",
                     "min": [0], "max": [2]},
                    {"bufferView": 2, "componentType": 5126, "count": 3, "type": "VEC2",
                     "min": [0.0, 0.0], "max": [1.0, 1.0]}
                  ],
                  "bufferViews": [
                    {"buffer": 0, "byteOffset": 0, "byteLength": 36, "target": 34962},
                    {"buffer": 0, "byteOffset": 36, "byteLength": 6, "target": 34963},
                    {"buffer": 0, "byteOffset": 44, "byteLength": 24, "target": 34962},
                    {"buffer": 0, "byteOffset": 68, "byteLength": %d}
                  ],
                  "buffers": [{"byteLength": %d}]
                }
                """, image.length, buffer.length);

        Files.write(file, glb(json, buffer));
    }

    static void writeExternalTexturedTriangle(Path file) throws IOException {
        byte[] buffer = new byte[68];
        System.arraycopy(POSITIONS, 0, buffer, 0, POSITION_BYTES);
        System.arraycopy(INDICES, 0, buffer, POSITION_BYTES, INDEX_BYTES);
        System.arraycopy(TEXTURE_COORDINATES, 0, buffer, UV_OFFSET, TEXTURE_COORDINATES.length);
        Files.write(file.resolveSibling("triangle.bin"), buffer);
        Files.write(file.resolveSibling("texture.png"), onePixelPng());

        String json = """
                {
                  "asset": {"version": "2.0"},
                  "scene": 0,
                  "scenes": [{"nodes": [0]}],
                  "nodes": [{"mesh": 0}],
                  "meshes": [{"primitives": [{"attributes": {"POSITION": 0, "TEXCOORD_0": 2},
                                             "indices": 1, "material": 0}]}],
                  "materials": [{"pbrMetallicRoughness": {"baseColorTexture": {"index": 0}}}],
                  "textures": [{"source": 0}],
                  "images": [{"uri": "texture.png"}],
                  "accessors": [
                    {"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3",
                     "min": [0.0, 0.0, 0.0], "max": [1.0, 1.0, 0.0]},
                    {"bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR",
                     "min": [0], "max": [2]},
                    {"bufferView": 2, "componentType": 5126, "count": 3, "type": "VEC2",
                     "min": [0.0, 0.0], "max": [1.0, 1.0]}
                  ],
                  "bufferViews": [
                    {"buffer": 0, "byteOffset": 0, "byteLength": 36, "target": 34962},
                    {"buffer": 0, "byteOffset": 36, "byteLength": 6, "target": 34963},
                    {"buffer": 0, "byteOffset": 44, "byteLength": 24, "target": 34962}
                  ],
                  "buffers": [{"uri": "triangle.bin", "byteLength": 68}]
                }
                """;
        Files.writeString(file, json);
    }

    private static byte[] glb(String json, byte[] buffer) {
        byte[] jsonBytes = json.getBytes(StandardCharsets.UTF_8);
        int jsonLength = align4(jsonBytes.length);
        int binLength = align4(buffer.length);
        int totalLength = 12 + 8 + jsonLength + 8 + binLength;

        ByteBuffer glb = ByteBuffer.allocate(totalLength).order(ByteOrder.LITTLE_ENDIAN);
        glb.putInt(GLB_MAGIC);
        glb.putInt(2);
        glb.putInt(totalLength);
        glb.putInt(jsonLength);
        glb.putInt(JSON_CHUNK_TYPE);
        glb.put(jsonBytes);
        pad(glb, jsonBytes.length, jsonLength, (byte) 0x20);
        glb.putInt(binLength);
        glb.putInt(BIN_CHUNK_TYPE);
        glb.put(buffer);
        pad(glb, buffer.length, binLength, (byte) 0);
        return glb.array();
    }

    private static int align4(int length) {
        return (length + 3) & ~3;
    }

    private static void pad(ByteBuffer target, int written, int targetLength, byte fill) {
        for (int i = written; i < targetLength; i++) {
            target.put(fill);
        }
    }

    private static byte[] positions() {
        return ByteBuffer.allocate(POSITION_BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .putFloat(0f).putFloat(0f).putFloat(0f)
                .putFloat(1f).putFloat(0f).putFloat(0f)
                .putFloat(0f).putFloat(1f).putFloat(0f)
                .array();
    }

    private static byte[] indices() {
        return ByteBuffer.allocate(INDEX_BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 0).putShort((short) 1).putShort((short) 2)
                .array();
    }

    private static byte[] textureCoordinates() {
        return ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
                .putFloat(0f).putFloat(0f)
                .putFloat(1f).putFloat(0f)
                .putFloat(0f).putFloat(1f)
                .array();
    }

    private static byte[] onePixelPng() throws IOException {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0xFF0000);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
