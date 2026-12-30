/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.irurueta.geometry.io.internal.binary;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneSamples;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.zip.CRC32;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link BinaryV3SceneWriter}, through {@link BinaryV3Writer}.
 */
class BinaryV3SceneWriterTest {

    /**
     * Identifier of a material that is not in the scene.
     */
    private static final int OTHER_MATERIAL_ID = 33;

    /**
     * Folder where generated files are stored.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that every section is aligned, has the CRC32 of its content and has its type, in the expected order.
     *
     * @param bigEndian true to write the file in big-endian order.
     * @param crc       true to write CRC32 of the sections.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void writeScene_whenSceneIsSet_writesAlignedSectionsAfterTheTextures(final boolean bigEndian, final boolean crc)
            throws Exception {
        final var scene = SceneSamples.scene();
        final var order = bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;

        final var content = ByteBuffer.wrap(write(scene, order, crc)).order(order);

        final var entryCount = content.getInt(BinaryV3Format.HEADER_ENTRY_COUNT_OFFSET);
        final var tocOffset = (int) content.getLong(BinaryV3Format.HEADER_TOC_OFFSET_OFFSET);
        final var types = new ArrayList<Integer>();
        for (var i = 0; i < entryCount; i++) {
            final var entry = tocOffset + i * BinaryV3Format.ENTRY_SIZE;
            types.add(content.getInt(entry));
            final var offset = (int) content.getLong(entry + BinaryV3Format.ENTRY_OFFSET_OFFSET);
            final var size = (int) content.getLong(entry + BinaryV3Format.ENTRY_SIZE_OFFSET);
            assertEquals(0, offset % BinaryV3Format.ALIGNMENT);
            final var computed = new CRC32();
            computed.update(content.array(), offset, size);
            assertEquals(crc ? (int) computed.getValue() : 0,
                    content.getInt(entry + BinaryV3Format.ENTRY_CRC_OFFSET));
            if (types.get(i) >= BinaryV3Format.SECTION_SCENE) {
                assertEquals(0, size % BinaryV3Format.ALIGNMENT);
            }
        }
        final var expected = new ArrayList<Integer>();
        SceneSamples.chunks(scene).forEach(chunk -> expected.add(BinaryV3Format.SECTION_CHUNK));
        scene.getMaterials().forEach(material -> expected.add(BinaryV3Format.SECTION_MATERIAL));
        expected.add(BinaryV3Format.SECTION_SCENE);
        scene.getAnimations().forEach(animation -> expected.add(BinaryV3Format.SECTION_ANIMATION));
        assertEquals(expected, types);
    }

    /**
     * Checks that materials of the scene are not merged even with the same content, and that other materials are
     * merged among themselves but not with those of the scene.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setScene_whenMaterialsHaveTheSameContent_keepsThoseOfTheSceneApart() throws Exception {
        final var scene = SceneSamples.scene();
        final var chunks = new ArrayList<DataChunk>();
        chunks.add(SceneSamples.rigidChunk(scene));
        final var second = SceneSamples.rigidChunk(scene);
        second.setMaterial(scene.getMaterials().get(1));
        chunks.add(second);
        for (var i = 0; i < 2; i++) {
            final var other = SceneSamples.rigidChunk(scene);
            final var material = new Material();
            material.setId(OTHER_MATERIAL_ID);
            other.setMaterial(material);
            chunks.add(other);
        }
        final var file = tempDir.resolve("materials.bin").toFile();

        try (final var writer = new BinaryV3Writer(file, ByteOrder.LITTLE_ENDIAN, false)) {
            writer.setScene(scene, new SceneReferences(scene, null));
            for (final var chunk : chunks) {
                writer.writeChunk(chunk);
            }
            writer.finish();
        }

        final var content = ByteBuffer.wrap(Files.readAllBytes(file.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(scene.getMaterials().size() + 1,
                content.getInt(BinaryV3Format.HEADER_MATERIAL_COUNT_OFFSET));
        final var indices = new int[chunks.size()];
        final var tocOffset = (int) content.getLong(BinaryV3Format.HEADER_TOC_OFFSET_OFFSET);
        for (var i = 0; i < indices.length; i++) {
            final var offset = (int) content.getLong(tocOffset + i * BinaryV3Format.ENTRY_SIZE
                    + BinaryV3Format.ENTRY_OFFSET_OFFSET);
            // the material index is the fourth integer of a chunk section
            indices[i] = content.getInt(offset + 3 * Integer.BYTES);
        }
        assertArrayEquals(new int[]{0, 1, scene.getMaterials().size(), scene.getMaterials().size()}, indices);
    }

    /**
     * Checks that the materials that are stored are those of the source scene, and that chunks referring to those of
     * the scene that was set get the same position.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setScene_whenSourceSceneMatches_acceptsMaterialsOfBothScenes() throws Exception {
        final var scene = SceneSamples.scene();
        final var source = SceneSamples.scene();
        final var file = tempDir.resolve("source.bin").toFile();

        try (final var writer = new BinaryV3Writer(file, ByteOrder.LITTLE_ENDIAN, false)) {
            writer.setScene(scene, new SceneReferences(scene, source));
            writer.writeChunk(SceneSamples.rigidChunk(scene));
            writer.writeChunk(SceneSamples.rigidChunk(source));
            writer.finish();
        }

        final var content = ByteBuffer.wrap(Files.readAllBytes(file.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(scene.getMaterials().size(), content.getInt(BinaryV3Format.HEADER_MATERIAL_COUNT_OFFSET));
    }

    /**
     * Checks that a scene cannot be set twice.
     *
     * @throws IOException if any unexpected error occurs.
     */
    @Test
    void setScene_whenSceneWasSet_throwsIllegalStateException() throws IOException {
        final var scene = new Scene.Builder().build();
        final var references = new SceneReferences(scene, null);

        try (final var writer = new BinaryV3Writer(tempDir.resolve("twice.bin").toFile(), ByteOrder.LITTLE_ENDIAN,
                false)) {
            writer.setScene(scene, references);

            assertThrows(IllegalStateException.class, () -> writer.setScene(scene, references));
        }
    }

    /**
     * Checks that a scene cannot be set after a chunk has been written.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setScene_whenChunkWasWritten_throwsIllegalStateException() throws Exception {
        final var scene = SceneSamples.scene();
        final var references = new SceneReferences(scene, null);
        final var chunk = SceneSamples.rigidChunk(scene);
        chunk.setMaterial(null);

        try (final var writer = new BinaryV3Writer(tempDir.resolve("late.bin").toFile(), ByteOrder.LITTLE_ENDIAN,
                false)) {
            writer.writeChunk(chunk);

            assertThrows(IllegalStateException.class, () -> writer.setScene(scene, references));
        }
    }

    /**
     * Checks that a scene cannot be set after a material has been added.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setScene_whenOnlyMaterialIsPending_throwsIllegalStateException() throws Exception {
        final var scene = SceneSamples.scene();
        final var references = new SceneReferences(scene, null);
        final var chunk = SceneSamples.rigidChunk(scene);
        chunk.setIndicesData(new int[]{-1});

        try (final var writer = new BinaryV3Writer(tempDir.resolve("pending.bin").toFile(), ByteOrder.LITTLE_ENDIAN,
                false)) {
            assertThrows(GeometryDataException.class, () -> writer.writeChunk(chunk));
            writer.writeChunk(SceneSamples.rigidChunk(scene));

            assertThrows(IllegalStateException.class, () -> writer.setScene(scene, references));
        }
    }

    /**
     * Writes a file with the chunks of the sample scene.
     *
     * @param scene scene.
     * @param order byte order.
     * @param crc   true to write CRC32.
     * @return content of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a chunk is not valid.
     */
    private byte[] write(final Scene scene, final ByteOrder order, final boolean crc)
            throws IOException, GeometryDataException {
        final File file = tempDir.resolve("scene.bin").toFile();
        try (final var writer = new BinaryV3Writer(file, order, crc)) {
            writer.setScene(scene, new SceneReferences(scene, null));
            for (final var chunk : SceneSamples.chunks(scene)) {
                writer.writeChunk(chunk);
            }
            writer.finish();
        }
        return Files.readAllBytes(file.toPath());
    }
}
