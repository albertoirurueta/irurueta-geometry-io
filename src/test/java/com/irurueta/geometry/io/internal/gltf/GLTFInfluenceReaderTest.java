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

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.internal.core.InfluenceSelector;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests of {@link GLTFInfluenceReader}.
 */
class GLTFInfluenceReaderTest {

    /**
     * Component type of unsigned bytes.
     */
    private static final int BYTE = GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE;

    /**
     * Component type of unsigned shorts.
     */
    private static final int SHORT = GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT;

    /**
     * Component type of unsigned integers.
     */
    private static final int INT = GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT;

    /**
     * Component type of floats.
     */
    private static final int FLOAT = GLTFFormat.COMPONENT_TYPE_FLOAT;

    /**
     * Number of joints of the skin of the tests.
     */
    private static final int JOINT_COUNT = 20;

    /**
     * Number of influences of a pair of attributes.
     */
    private static final int PAIR = 4;

    /**
     * Number of influences of the targets of most tests.
     */
    private static final int INFLUENCES = 4;

    /**
     * Number of vertices of the test with several blocks.
     */
    private static final int MANY_VERTICES = 2 * GLTFInfluenceReader.BLOCK_ELEMENTS + 3;

    /**
     * Tolerance of the weights.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Joints of the first pair of attributes.
     */
    private static final double[] FIRST_JOINTS = {1, 2, 3, 4};

    /**
     * Joints of the second pair of attributes.
     */
    private static final double[] SECOND_JOINTS = {5, 6, 7, 8};

    /**
     * Weights of the first pair of attributes, different from those of the second one.
     */
    private static final double[] FIRST_WEIGHTS = {0.05, 0.2, 0.06, 0.13};

    /**
     * Weights of the second pair of attributes.
     */
    private static final double[] SECOND_WEIGHTS = {0.07, 0.3, 0.17, 0.02};

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * File accesses to be closed after each test.
     */
    private final List<AbstractFileAccess> fileAccesses = new ArrayList<>();

    /**
     * Buffers to be closed after each test.
     */
    private GLTFBuffers buffers;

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
        for (final var fileAccess : fileAccesses) {
            fileAccess.close();
        }
        fileAccesses.clear();
    }

    /**
     * Checks that there is no reader without joints nor weights.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenNoPairs_returnsNull() throws Exception {
        assertNull(open(1, Map.of()));
    }

    /**
     * Checks that there is no reader when the pair 0 is absent.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenOnlyPairOneExists_returnsNull() throws Exception {
        assertNull(open(1, Map.of("JOINTS_1", joints(BYTE, FIRST_JOINTS), "WEIGHTS_1", weights(FLOAT, 1, 0, 0, 0))));
    }

    /**
     * Checks that joints of unsigned bytes are read, keeping the order of the influences that fit.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenJointsAreBytes_writesThem() throws Exception {
        final var reader = open(2, Map.of(
                "JOINTS_0", joints(BYTE, 1, 2, 3, 4, 19, 6, 7, 8),
                "WEIGHTS_0", weights(FLOAT, 0.25, 0.75, 0, 0, 0.5, 0.125, 0.25, 0.125)));

        final var target = target(2, INFLUENCES);
        reader.readBlock(0, 2, target);

        assertArrayEquals(new short[]{1, 2, 0, 0, 19, 6, 7, 8}, target.joints());
        assertArrayEquals(new float[]{0.25f, 0.75f, 0.0f, 0.0f, 0.5f, 0.125f, 0.25f, 0.125f}, target.weights(),
                DELTA);
    }

    /**
     * Checks that joints of unsigned shorts over 32767 are read as unsigned values.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenJointsAreShorts_writesThemUnsigned() throws Exception {
        final var reader = open(1, Map.of(
                "JOINTS_0", joints(SHORT, 300, 40000, 65535, 2),
                "WEIGHTS_0", weights(FLOAT, 0.25, 0.25, 0.25, 0.25)), SceneSkin.MAX_JOINTS);

        final var target = target(1, INFLUENCES);
        reader.readBlock(0, 1, target);

        assertArrayEquals(new short[]{300, (short) 40000, (short) 65535, 2}, target.joints());
    }

    /**
     * Checks that weights of normalised unsigned bytes are converted to floats.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenWeightsAreNormalisedBytes_convertsThem() throws Exception {
        final var reader = open(1, Map.of(
                "JOINTS_0", joints(BYTE, FIRST_JOINTS),
                "WEIGHTS_0", normalised(BYTE, 51, 102, 102, 0)));

        final var target = target(1, INFLUENCES);
        reader.readBlock(0, 1, target);

        assertArrayEquals(new float[]{0.2f, 0.4f, 0.4f, 0.0f}, target.weights(), DELTA);
    }

    /**
     * Checks that weights of normalised unsigned shorts are converted to floats.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenWeightsAreNormalisedShorts_convertsThem() throws Exception {
        final var reader = open(1, Map.of(
                "JOINTS_0", joints(SHORT, 1, 2, 3, 4),
                "WEIGHTS_0", normalised(SHORT, 13107, 26214, 26214, 0)));

        final var target = target(1, INFLUENCES);
        reader.readBlock(0, 1, target);

        assertArrayEquals(new float[]{0.2f, 0.4f, 0.4f, 0.0f}, target.weights(), DELTA);
    }

    /**
     * Checks that with one influence only the largest weight of a pair is kept.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenOneInfluence_keepsLargest() throws Exception {
        final var reader = open(1, twoPairs());

        final var target = target(1, 1);
        reader.readBlock(0, 1, target);

        assertArrayEquals(new short[]{6}, target.joints());
        assertArrayEquals(new float[]{1.0f}, target.weights(), DELTA);
    }

    /**
     * Checks that with two influences the two largest weights of two pairs are kept and normalised.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenTwoInfluences_keepsTwoLargest() throws Exception {
        final var reader = open(1, twoPairs());

        final var target = target(1, 2);
        reader.readBlock(0, 1, target);

        assertArrayEquals(new short[]{6, 2}, target.joints());
        assertArrayEquals(new float[]{0.3f / 0.5f, 0.2f / 0.5f}, target.weights(), DELTA);
    }

    /**
     * Checks that with four influences the four largest weights of two pairs are kept and normalised.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenTwoPairsAndFourInfluences_keepsFourLargest() throws Exception {
        final var reader = open(1, twoPairs());

        final var target = target(1, INFLUENCES);
        reader.readBlock(0, 1, target);

        assertArrayEquals(new short[]{6, 2, 7, 4}, target.joints());
        assertArrayEquals(new float[]{0.3f / 0.8f, 0.2f / 0.8f, 0.17f / 0.8f, 0.13f / 0.8f}, target.weights(),
                DELTA);
    }

    /**
     * Checks that with eight influences all those of two pairs are kept in order.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenEightInfluences_keepsAll() throws Exception {
        final var reader = open(1, twoPairs());

        final var target = target(1, 2 * PAIR);
        reader.readBlock(0, 1, target);

        assertArrayEquals(new short[]{1, 2, 3, 4, 5, 6, 7, 8}, target.joints());
        assertArrayEquals(new float[]{0.05f, 0.2f, 0.06f, 0.13f, 0.07f, 0.3f, 0.17f, 0.02f}, target.weights(), DELTA);
    }

    /**
     * Checks that the influences of the third pair are candidates too, and that the vertices keep their own.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenThreePairs_usesAllOfThem() throws Exception {
        final var reader = open(2, Map.of(
                "JOINTS_0", joints(BYTE, 1, 2, 3, 4, 1, 2, 3, 4),
                "WEIGHTS_0", weights(FLOAT, 0.1, 0, 0, 0, 0.5, 0, 0, 0),
                "JOINTS_1", joints(SHORT, 5, 6, 7, 8, 5, 6, 7, 8),
                "WEIGHTS_1", weights(FLOAT, 0, 0.2, 0, 0, 0, 0, 0, 0),
                "JOINTS_2", joints(BYTE, 9, 10, 11, 12, 9, 10, 11, 12),
                "WEIGHTS_2", weights(FLOAT, 0, 0, 0, 0.7, 0, 0, 0.5, 0)));

        final var target = target(2, 2);
        reader.readBlock(0, 2, target);

        assertArrayEquals(new short[]{12, 6, 1, 11}, target.joints());
        assertArrayEquals(new float[]{0.7f / 0.9f, 0.2f / 0.9f, 0.5f, 0.5f}, target.weights(), DELTA);
    }

    /**
     * Checks that the pairs after the first absent number are ignored.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenNumberIsSkipped_ignoresLaterPairs() throws Exception {
        final var reader = open(1, Map.of(
                "JOINTS_0", joints(BYTE, FIRST_JOINTS),
                "WEIGHTS_0", weights(FLOAT, 1, 0, 0, 0),
                "JOINTS_2", joints(BYTE, SECOND_JOINTS),
                "WEIGHTS_2", weights(FLOAT, 1, 1, 1, 1)));

        final var target = target(1, INFLUENCES);
        reader.readBlock(0, 1, target);

        assertArrayEquals(new short[]{1, 0, 0, 0}, target.joints());
    }

    /**
     * Checks that the vertices of each block are written from the first vertex of the target.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenSeveralBlocks_writesEachFromStartOfTarget() throws Exception {
        final var jointValues = new double[MANY_VERTICES * PAIR];
        final var weightValues = new double[MANY_VERTICES * PAIR];
        for (var i = 0; i < MANY_VERTICES; i++) {
            jointValues[i * PAIR] = i % JOINT_COUNT;
            weightValues[i * PAIR] = 1.0;
        }
        final var reader = open(MANY_VERTICES, Map.of(
                "JOINTS_0", joints(BYTE, jointValues),
                "WEIGHTS_0", weights(FLOAT, weightValues)));
        final var target = target(GLTFInfluenceReader.BLOCK_ELEMENTS, 1);

        var read = 0;
        for (var start = 0; start < MANY_VERTICES; start += GLTFInfluenceReader.BLOCK_ELEMENTS) {
            final var n = Math.min(GLTFInfluenceReader.BLOCK_ELEMENTS, MANY_VERTICES - start);
            reader.readBlock(start, n, target);
            for (var i = 0; i < n; i++) {
                assertEquals((start + i) % JOINT_COUNT, target.joints()[i]);
                assertEquals(1.0f, target.weights()[i]);
                read++;
            }
        }

        assertEquals(MANY_VERTICES, read);
    }

    /**
     * Checks that a joint that is not in the skin is ignored when its weight is 0.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenJointOutOfSkinHasNoWeight_ignoresIt() throws Exception {
        final var reader = open(1, Map.of(
                "JOINTS_0", joints(BYTE, 1, JOINT_COUNT, 200, 2),
                "WEIGHTS_0", weights(FLOAT, 0.5, 0, 0, 0.5)));

        final var target = target(1, INFLUENCES);
        reader.readBlock(0, 1, target);

        assertArrayEquals(new short[]{1, 2, 0, 0}, target.joints());
    }

    /**
     * Checks that a joint that is not in the skin and has a weight is rejected.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenJointOutOfSkinHasWeight_throwsGeometryDataException() throws Exception {
        final var reader = open(1, Map.of(
                "JOINTS_0", joints(BYTE, FIRST_JOINTS),
                "WEIGHTS_0", weights(FLOAT, 1, 0, 0, 0),
                "JOINTS_1", joints(BYTE, 1, JOINT_COUNT, 3, 4),
                "WEIGHTS_1", weights(FLOAT, 0, 0.5, 0, 0)));
        final var target = target(1, INFLUENCES);

        final var e = assertThrows(GeometryDataException.class, () -> reader.readBlock(0, 1, target));

        assertEquals("JOINTS_1 has the joint 20 and the skin has 20 joints", e.getMessage());
    }

    /**
     * Checks that a block larger than the maximum is rejected.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenBlockIsTooLarge_throwsIllegalArgumentException() throws Exception {
        final var reader = open(1, onePair());
        final var target = target(1, INFLUENCES);

        assertThrows(IllegalArgumentException.class,
                () -> reader.readBlock(0, GLTFInfluenceReader.BLOCK_ELEMENTS + 1, target));
    }

    /**
     * Checks that vertices out of the accessors are rejected.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void readBlock_whenRangeIsOutOfAccessors_throwsGeometryDataException() throws Exception {
        final var reader = open(1, onePair());
        final var target = target(2, INFLUENCES);

        assertThrows(GeometryDataException.class, () -> reader.readBlock(0, 2, target));
    }

    /**
     * Checks that joints without weights are rejected.
     */
    @Test
    void open_whenWeightsAreMissing_throwsGeometryDataException() {
        final var e = assertThrows(GeometryDataException.class,
                () -> open(1, Map.of("JOINTS_0", joints(BYTE, FIRST_JOINTS))));

        assertEquals("A primitive has JOINTS_0 without WEIGHTS_0", e.getMessage());
    }

    /**
     * Checks that weights without joints are rejected, also in a pair other than the first one.
     */
    @Test
    void open_whenJointsOfSecondPairAreMissing_throwsGeometryDataException() {
        final var attributes = new LinkedHashMap<>(onePair());
        attributes.put("WEIGHTS_1", weights(FLOAT, 1, 0, 0, 0));

        final var e = assertThrows(GeometryDataException.class, () -> open(1, attributes));

        assertEquals("A primitive has WEIGHTS_1 without JOINTS_1", e.getMessage());
    }

    /**
     * Checks that joints of floats are rejected.
     */
    @Test
    void open_whenJointsAreFloats_throwsGeometryDataException() {
        assertInvalid(joints(FLOAT, FIRST_JOINTS), weights(FLOAT, 1, 0, 0, 0));
    }

    /**
     * Checks that joints of unsigned integers are rejected.
     */
    @Test
    void open_whenJointsAreUnsignedInts_throwsGeometryDataException() {
        assertInvalid(joints(INT, FIRST_JOINTS), weights(FLOAT, 1, 0, 0, 0));
    }

    /**
     * Checks that normalised joints are rejected.
     */
    @Test
    void open_whenJointsAreNormalised_throwsGeometryDataException() {
        assertInvalid(normalised(BYTE, FIRST_JOINTS), weights(FLOAT, 1, 0, 0, 0));
    }

    /**
     * Checks that joints that are not VEC4 are rejected.
     */
    @Test
    void open_whenJointsAreNotVec4_throwsGeometryDataException() {
        assertInvalid(new Values(BYTE, false, GLTFFormat.TYPE_VEC3, 1, 2, 3), weights(FLOAT, 1, 0, 0, 0));
    }

    /**
     * Checks that weights of bytes that are not normalised are rejected.
     */
    @Test
    void open_whenWeightsAreNotNormalisedBytes_throwsGeometryDataException() {
        assertInvalid(joints(BYTE, FIRST_JOINTS), weights(BYTE, 1, 0, 0, 0));
    }

    /**
     * Checks that weights of unsigned integers are rejected.
     */
    @Test
    void open_whenWeightsAreUnsignedInts_throwsGeometryDataException() {
        assertInvalid(joints(BYTE, FIRST_JOINTS), weights(INT, 1, 0, 0, 0));
    }

    /**
     * Checks that weights of floats that claim to be normalised are rejected.
     */
    @Test
    void open_whenWeightsAreNormalisedFloats_throwsGeometryDataException() {
        assertInvalid(joints(BYTE, FIRST_JOINTS), normalised(FLOAT, 1, 0, 0, 0));
    }

    /**
     * Checks that weights that are not VEC4 are rejected.
     */
    @Test
    void open_whenWeightsAreNotVec4_throwsGeometryDataException() {
        assertInvalid(joints(BYTE, FIRST_JOINTS), new Values(FLOAT, false, GLTFFormat.TYPE_VEC3, 1, 0, 0));
    }

    /**
     * Checks that accessors with another number of elements than the vertices are rejected.
     */
    @Test
    void open_whenCountDiffers_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> open(2, onePair()));
    }

    /**
     * Checks that valid attributes give a reader.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenOnePair_returnsReader() throws Exception {
        assertNotNull(open(1, onePair()));
    }

    /**
     * Checks that a pair of accessors of one vertex is rejected.
     *
     * @param joints  joints.
     * @param weights weights.
     */
    private void assertInvalid(final Values joints, final Values weights) {
        assertThrows(GeometryDataException.class,
                () -> open(1, Map.of("JOINTS_0", joints, "WEIGHTS_0", weights)));
    }

    /**
     * Writes a document with one accessor for each attribute and opens its influences for the skin of the tests.
     *
     * @param count      number of vertices.
     * @param attributes values of each attribute.
     * @return reader of the influences, or null.
     * @throws IOException           if the files cannot be written or read.
     * @throws GeometryDataException if the data is not valid.
     */
    private GLTFInfluenceReader open(final int count, final Map<String, Values> attributes)
            throws IOException, GeometryDataException {
        return open(count, attributes, JOINT_COUNT);
    }

    /**
     * Writes a document with one accessor for each attribute and opens its influences.
     *
     * @param count      number of vertices.
     * @param attributes values of each attribute.
     * @param jointCount number of joints of the skin.
     * @return reader of the influences, or null.
     * @throws IOException           if the files cannot be written or read.
     * @throws GeometryDataException if the data is not valid.
     */
    private GLTFInfluenceReader open(final int count, final Map<String, Values> attributes, final int jointCount)
            throws IOException, GeometryDataException {
        final var data = new ByteArrayOutputStream();
        final var views = new ArrayList<String>();
        final var accessors = new ArrayList<String>();
        final var indices = new LinkedHashMap<String, Integer>();
        for (final var entry : attributes.entrySet()) {
            final var values = entry.getValue();
            final var bytes = values.bytes();
            final var index = accessors.size();
            views.add("{\"buffer\":0,\"byteOffset\":" + data.size() + ",\"byteLength\":" + bytes.length + "}");
            accessors.add("{\"bufferView\":" + index + ",\"componentType\":" + values.componentType()
                    + ",\"normalized\":" + values.normalized() + ",\"count\":" + values.count() + ",\"type\":\""
                    + values.type() + "\"}");
            indices.put(entry.getKey(), index);
            data.write(bytes);
            // accessors start at multiples of 4 bytes
            data.write(new byte[(Float.BYTES - bytes.length % Float.BYTES) % Float.BYTES]);
        }

        var json = "{\"asset\":{\"version\":\"2.0\"}";
        if (!attributes.isEmpty()) {
            Files.write(tempDir.resolve("data.bin"), data.toByteArray());
            json += ",\"buffers\":[{\"uri\":\"data.bin\",\"byteLength\":" + data.size() + "}],\"bufferViews\":["
                    + String.join(",", views) + "],\"accessors\":[" + String.join(",", accessors) + "]";
        }
        final var file = tempDir.resolve("model.gltf").toFile();
        Files.writeString(file.toPath(), json + "}");
        final var document = GLTFDocument.open(fileAccess(file), file.length());
        buffers = new GLTFBuffers(document, file, this::fileAccess);
        return GLTFInfluenceReader.open(document, new GLTFAccessors(document, buffers), indices, count, jointCount);
    }

    /**
     * Creates a file access that is closed after the test.
     *
     * @param file file to be read.
     * @return file access.
     * @throws IOException if the file access cannot be created.
     */
    private AbstractFileAccess fileAccess(final File file) throws IOException {
        final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        return fileAccess;
    }

    /**
     * Gets the attributes of one vertex with one pair.
     *
     * @return attributes.
     */
    private static Map<String, Values> onePair() {
        return Map.of("JOINTS_0", joints(BYTE, FIRST_JOINTS), "WEIGHTS_0", weights(FLOAT, 1, 0, 0, 0));
    }

    /**
     * Gets the attributes of one vertex with two pairs, whose eight weights are all different.
     *
     * @return attributes.
     */
    private static Map<String, Values> twoPairs() {
        return Map.of(
                "JOINTS_0", joints(BYTE, FIRST_JOINTS),
                "WEIGHTS_0", weights(FLOAT, FIRST_WEIGHTS),
                "JOINTS_1", joints(BYTE, SECOND_JOINTS),
                "WEIGHTS_1", weights(FLOAT, SECOND_WEIGHTS));
    }

    /**
     * Creates the values of an accessor of joints.
     *
     * @param componentType component type.
     * @param values        four values for each vertex.
     * @return accessor.
     */
    private static Values joints(final int componentType, final double... values) {
        return new Values(componentType, false, GLTFFormat.TYPE_VEC4, values);
    }

    /**
     * Creates the values of an accessor of weights that is not normalised.
     *
     * @param componentType component type.
     * @param values        four values for each vertex.
     * @return accessor.
     */
    private static Values weights(final int componentType, final double... values) {
        return new Values(componentType, false, GLTFFormat.TYPE_VEC4, values);
    }

    /**
     * Creates the values of a normalised accessor.
     *
     * @param componentType component type.
     * @param values        four stored values for each vertex.
     * @return accessor.
     */
    private static Values normalised(final int componentType, final double... values) {
        return new Values(componentType, true, GLTFFormat.TYPE_VEC4, values);
    }

    /**
     * Creates a target with room for some vertices.
     *
     * @param vertices   number of vertices.
     * @param influences influences of each vertex.
     * @return target.
     */
    private static InfluenceSelector.Target target(final int vertices, final int influences) {
        return new InfluenceSelector.Target(new short[vertices * influences], new float[vertices * influences],
                influences);
    }

    /**
     * Values of an accessor.
     *
     * @param componentType component type.
     * @param normalized    whether it is normalised.
     * @param type          type of the elements.
     * @param values        stored values.
     */
    private record Values(int componentType, boolean normalized, String type, double... values) {

        /**
         * Gets the number of elements.
         *
         * @return number of elements.
         */
        int count() {
            return values.length / (GLTFFormat.TYPE_VEC3.equals(type) ? PAIR - 1 : PAIR);
        }

        /**
         * Encodes the values.
         *
         * @return bytes, little-endian.
         */
        byte[] bytes() {
            final var size = switch (componentType) {
                case GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE -> Byte.BYTES;
                case GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT -> Short.BYTES;
                default -> Integer.BYTES;
            };
            final var result = ByteBuffer.allocate(values.length * size).order(ByteOrder.LITTLE_ENDIAN);
            for (final var value : values) {
                switch (componentType) {
                    case GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE -> result.put((byte) value);
                    case GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT -> result.putShort((short) (int) value);
                    case GLTFFormat.COMPONENT_TYPE_FLOAT -> result.putFloat((float) value);
                    default -> result.putInt((int) value);
                }
            }
            return result.array();
        }
    }
}
