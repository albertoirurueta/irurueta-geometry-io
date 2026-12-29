/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests of the morph targets read by {@link GLTFPrimitiveReader}.
 */
class GLTFPrimitiveReaderTest {

    /**
     * Number of vertices of the primitive.
     */
    private static final int VERTICES = 3;

    /**
     * Weight of the target.
     */
    private static final double WEIGHT = 0.5;

    /**
     * Name of the target.
     */
    private static final String NAME = "target";

    /**
     * Positions of the primitive, which are also its normals.
     */
    private static final float[] BASE = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    /**
     * Deltas of the positions.
     */
    private static final float[] POSITION_DELTAS = {2, 0, 0, 0, 3, 0, 0, 0, 4};

    /**
     * Deltas of the normals, with values that are not finite.
     */
    private static final float[] NORMAL_DELTAS = {5, 0, 0, Float.NaN, 0, 0, 0, 0, Float.POSITIVE_INFINITY};

    /**
     * Deltas of the normals once repaired.
     */
    private static final float[] REPAIRED_NORMAL_DELTAS = {5, 0, 0, 0, 0, 0, 0, 0, 0};

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Features that have been repaired.
     */
    private final Set<GeometryFeature> repaired = EnumSet.noneOf(GeometryFeature.class);

    /**
     * File access of the document.
     */
    private MappedFileAccess fileAccess;

    /**
     * Source of the data of the buffers.
     */
    private GLTFBuffers buffers;

    /**
     * Document that has been opened.
     */
    private GLTFDocument document;

    /**
     * Closes what the test has opened.
     *
     * @throws IOException if a file access cannot be closed.
     */
    @AfterEach
    void close() throws IOException {
        if (buffers != null) {
            buffers.close();
        }
        if (fileAccess != null) {
            fileAccess.close();
        }
    }

    /**
     * Checks that deltas are read into the heap as they are, but for the non-finite ones of the normals.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenMorphing_setsTheMorphTargets() throws Exception {
        final var reader = open(true, POSITION_DELTAS);

        final var chunk = reader.read(primitive(), null, null, null, null, morphing());

        assertTarget(chunk);
    }

    /**
     * Checks that deltas of normals are ignored in a primitive without normals.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenPrimitiveHasNoNormals_ignoresNormalDeltas() throws Exception {
        final var reader = open(false, POSITION_DELTAS);

        final var chunk = reader.read(primitive(), null, null, null, null, morphing());

        assertNull(chunk.getMorphTargets().get(0).getNormalDeltas());
        assertEquals(Set.of(), repaired);
    }

    /**
     * Checks that a delta of a position that is not finite is rejected.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenPositionDeltaIsNotFinite_throwsGeometryDataException() throws Exception {
        final var reader = open(true, NORMAL_DELTAS);

        assertThrows(GeometryDataException.class,
                () -> reader.read(primitive(), null, null, null, null, morphing()));
    }

    /**
     * Checks that staged deltas are those that the splitter gives.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void stage_whenMorphing_stagesTheMorphTargets() throws Exception {
        final var reader = open(true, POSITION_DELTAS);

        final var staging = new ChunkStaging();
        try {
            final var staged = reader.stage(primitive(), staging, null, null, null, null, morphing());
            final var splitter = new ChunkSplitter(staging.openFileAccess(), staged.chunk(), VERTICES);
            splitter.setMorphTargets(staged.morphTargets());

            assertTarget(splitter.next());
        } finally {
            staging.close();
        }
    }

    /**
     * Checks the morph target of a chunk.
     *
     * @param chunk chunk to be checked.
     */
    private void assertTarget(final DataChunk chunk) {
        assertEquals(1, chunk.getMorphTargets().size());
        final var target = chunk.getMorphTargets().get(0);
        assertEquals(NAME, target.getName());
        assertEquals(WEIGHT, target.getDefaultWeight());
        assertArrayEquals(POSITION_DELTAS, target.getPositionDeltas());
        assertArrayEquals(REPAIRED_NORMAL_DELTAS, target.getNormalDeltas());
        assertEquals(Set.of(GeometryFeature.NORMALS), repaired);
    }

    /**
     * Gets the primitive of the document.
     *
     * @return primitive.
     */
    private GLTFDocument.Primitive primitive() {
        return document.getMeshes().get(0).primitives().get(0);
    }

    /**
     * Creates the morph targets of the primitive.
     *
     * @return morph targets.
     */
    private static GLTFMorphReader.Morphing morphing() {
        return new GLTFMorphReader.Morphing(List.of(new GLTFMorphReader.Target(NAME, WEIGHT, 1, 2)));
    }

    /**
     * Writes a document with a primitive and opens it.
     *
     * @param normals        true if the primitive has normals.
     * @param positionDeltas deltas of the positions.
     * @return reader of its primitives.
     * @throws IOException           if the files cannot be read.
     * @throws GeometryDataException if the document is not valid.
     */
    private GLTFPrimitiveReader open(final boolean normals, final float[] positionDeltas)
            throws IOException, GeometryDataException {
        final var arrays = List.of(BASE, positionDeltas, NORMAL_DELTAS);
        final var length = VERTICES * VERTICES * Float.BYTES;
        final var data = ByteBuffer.allocate(arrays.size() * length).order(ByteOrder.LITTLE_ENDIAN);
        final var views = new StringBuilder();
        final var accessors = new StringBuilder();
        for (var i = 0; i < arrays.size(); i++) {
            for (final var value : arrays.get(i)) {
                data.putFloat(value);
            }
            final var separator = i == 0 ? "" : ",";
            views.append(separator).append("{\"buffer\":0,\"byteOffset\":").append(i * length)
                    .append(",\"byteLength\":").append(length).append('}');
            accessors.append(separator).append("{\"bufferView\":").append(i)
                    .append(",\"componentType\":").append(GLTFFormat.COMPONENT_TYPE_FLOAT)
                    .append(",\"count\":").append(VERTICES).append(",\"type\":\"VEC3\"}");
        }
        Files.write(tempDir.resolve("data.bin"), data.array());
        final var json = "{\"asset\":{\"version\":\"2.0\"},\"buffers\":[{\"uri\":\"data.bin\",\"byteLength\":"
                + data.capacity() + "}],\"bufferViews\":[" + views + "],\"accessors\":[" + accessors + "],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0"
                + (normals ? ",\"NORMAL\":0" : "") + "}}]}]}";
        final var file = tempDir.resolve("model.gltf").toFile();
        Files.writeString(file.toPath(), json);
        fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        document = GLTFDocument.open(fileAccess, file.length());
        buffers = new GLTFBuffers(document, file, this::fileAccess);
        return new GLTFPrimitiveReader(document, buffers, repaired);
    }

    /**
     * Creates a file access of a file of the buffers, which the buffers close.
     *
     * @param file file to be read.
     * @return file access.
     * @throws IOException if the file access cannot be created.
     */
    private MappedFileAccess fileAccess(final File file) throws IOException {
        return new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
    }
}
