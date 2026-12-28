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
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFSkinReader}.
 */
class GLTFSkinReaderTest {

    /**
     * Number of values of a 4x4 matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Number of joints whose matrices need more than one block to be read.
     */
    private static final int MANY_JOINTS = 1500;

    /**
     * Name of the skins.
     */
    private static final String NAME = "skin";

    /**
     * A node without mesh.
     */
    private static final String JOINT = "{}";

    /**
     * A node with a mesh and the first skin.
     */
    private static final String SKINNED = "{\"mesh\":0,\"skin\":0}";

    /**
     * Number of elements of the accessor that is not of matrices.
     */
    private static final int VEC4_COUNT = 4;

    /**
     * Index of the skin that no node refers to.
     */
    private static final int UNREFERENCED_SKIN = 3;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Data of the buffer of the document that is being written.
     */
    private byte[] data = new byte[0];

    /**
     * JSON of the buffer views.
     */
    private final List<String> views = new ArrayList<>();

    /**
     * JSON of the accessors. The first one is that of the positions of the mesh.
     */
    private final List<String> accessors = new ArrayList<>(List.of(
            "{\"componentType\":" + GLTFFormat.COMPONENT_TYPE_FLOAT + ",\"count\":3,\"type\":\"VEC3\"}"));

    /**
     * JSON of the nodes.
     */
    private final List<String> nodes = new ArrayList<>();

    /**
     * JSON of the skins.
     */
    private final List<String> skins = new ArrayList<>();

    /**
     * File accesses to be closed after each test.
     */
    private final List<AbstractFileAccess> fileAccesses = new ArrayList<>();

    /**
     * Buffers to be closed after each test.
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
        for (final var fileAccess : fileAccesses) {
            fileAccess.close();
        }
    }

    /**
     * Checks that the document, the buffers and the hierarchy are needed.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void constructor_whenArgumentIsNull_throwsIllegalArgumentException() throws Exception {
        nodes.add(JOINT);
        final var hierarchy = open(0);

        assertThrows(IllegalArgumentException.class, () -> new GLTFSkinReader(null, buffers, hierarchy));
        assertThrows(IllegalArgumentException.class, () -> new GLTFSkinReader(document, null, hierarchy));
        assertThrows(IllegalArgumentException.class, () -> new GLTFSkinReader(document, buffers, null));
    }

    /**
     * Checks that a document without skins gives an empty list.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenNoSkins_returnsEmptyList() throws Exception {
        nodes.add(JOINT);

        assertTrue(read(0).isEmpty());
    }

    /**
     * Checks that joints and root are indices of the scene when the order of its nodes differs from that of the
     * document, and that absent matrices are identities.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenSceneOrderDiffersFromDocument_returnsIndicesOfTheScene() throws Exception {
        nodes.add(JOINT);
        nodes.add("{\"children\":[0]}");
        nodes.add(SKINNED);
        skins.add("{\"name\":\"" + NAME + "\",\"joints\":[0,1],\"skeleton\":1}");

        final var result = read(2, 1);

        assertEquals(1, result.size());
        final var skin = result.get(0);
        assertEquals(NAME, skin.getName());
        assertEquals(2, skin.getJointCount());
        assertEquals(2, skin.getJoint(0));
        assertEquals(1, skin.getJoint(1));
        assertEquals(1, skin.getSkeletonRoot());
        assertArrayEquals(translation(0), matrix(skin, 0));
        assertArrayEquals(translation(0), matrix(skin, 1));
    }

    /**
     * Checks that each joint gets its matrix and that the matrices after them are ignored, even if they are not
     * finite.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenMoreMatricesThanJoints_ignoresTheRest() throws Exception {
        final var values = matrices(3);
        values[2 * MATRIX_LENGTH] = Float.NaN;
        addSkinnedJoint(floatMatrices(values));

        final var skin = read(0, 1).get(0);

        assertEquals(1, skin.getJointCount());
        assertArrayEquals(translation(1), matrix(skin, 0));
        assertEquals(SceneSkin.NO_SKELETON_ROOT, skin.getSkeletonRoot());
    }

    /**
     * Checks that matrices that need several blocks are read.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenMatricesNeedSeveralBlocks_readsAllOfThem() throws Exception {
        final var accessor = floatMatrices(matrices(MANY_JOINTS));
        nodes.add(JOINT);
        nodes.add(SKINNED);
        skins.add("{\"joints\":[" + String.join(",", Collections.nCopies(MANY_JOINTS, "0"))
                + "],\"inverseBindMatrices\":" + accessor + "}");

        final var skin = read(0, 1).get(0);

        assertEquals(MANY_JOINTS, skin.getJointCount());
        for (var joint = 0; joint < MANY_JOINTS; joint++) {
            assertArrayEquals(translation(joint + 1), matrix(skin, joint));
        }
    }

    /**
     * Checks that fewer matrices than joints are rejected.
     */
    @Test
    void read_whenFewerMatricesThanJoints_throwsGeometryDataException() {
        final var accessor = floatMatrices(matrices(1));
        nodes.add(JOINT);
        nodes.add(SKINNED);
        skins.add("{\"joints\":[0,0],\"inverseBindMatrices\":" + accessor + "}");

        assertError("skins[0]: the accessor 1 has 1 inverse bind matrices for 2 joints", 0, 1);
    }

    /**
     * Checks that matrices of another type are rejected.
     */
    @Test
    void read_whenAccessorIsNotMat4_throwsGeometryDataException() {
        addSkinnedJoint(accessor(floatBytes(matrices(1)), GLTFFormat.COMPONENT_TYPE_FLOAT, "VEC4", VEC4_COUNT));

        assertError("skins[0]: the accessor 1 of inverse bind matrices must be of type MAT4 of floats", 0, 1);
    }

    /**
     * Checks that matrices that are not floats are rejected.
     */
    @Test
    void read_whenAccessorIsNotFloat_throwsGeometryDataException() {
        addSkinnedJoint(accessor(new byte[MATRIX_LENGTH * Short.BYTES], GLTFFormat.COMPONENT_TYPE_SHORT,
                GLTFFormat.TYPE_MAT4, 1));

        assertError("skins[0]: the accessor 1 of inverse bind matrices must be of type MAT4 of floats", 0, 1);
    }

    /**
     * Checks that matrices with a value that is not a number are rejected.
     */
    @Test
    void read_whenMatrixHasNaN_throwsGeometryDataException() {
        final var values = matrices(1);
        values[1] = Float.NaN;
        addSkinnedJoint(floatMatrices(values));

        assertError("skins[0]: the accessor 1 has values that are not finite", 0, 1);
    }

    /**
     * Checks that matrices with an infinite value are rejected.
     */
    @Test
    void read_whenMatrixHasInfinity_throwsGeometryDataException() {
        final var values = matrices(1);
        values[MATRIX_LENGTH - 1] = Float.POSITIVE_INFINITY;
        addSkinnedJoint(floatMatrices(values));

        assertError("skins[0]: the accessor 1 has values that are not finite", 0, 1);
    }

    /**
     * Checks that a joint that the scene does not reach is rejected.
     */
    @Test
    void read_whenJointIsNotReached_throwsGeometryDataException() {
        nodes.add(JOINT);
        nodes.add(SKINNED);
        skins.add("{\"joints\":[0]}");

        assertError("skins[0]: the joint node 0 is not in the scene", 1);
    }

    /**
     * Checks that a skeleton root that the scene does not reach is left out.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenRootIsNotReached_returnsNoSkeletonRoot() throws Exception {
        nodes.add(JOINT);
        nodes.add(SKINNED);
        nodes.add(JOINT);
        skins.add("{\"joints\":[0],\"skeleton\":2}");

        assertEquals(SceneSkin.NO_SKELETON_ROOT, read(0, 1).get(0).getSkeletonRoot());
    }

    /**
     * Checks that skins of nodes that are not reached, of nodes without mesh or of no node are not read, even if they
     * are wrong for the scene.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenSkinIsNotUsedByTheScene_returnsNull() throws Exception {
        nodes.add(JOINT);
        nodes.add(SKINNED);
        nodes.add("{\"mesh\":0,\"skin\":1}");
        nodes.add("{\"skin\":2}");
        skins.add("{\"joints\":[0]}");
        skins.add("{\"joints\":[2]}");
        skins.add("{\"joints\":[2]}");
        skins.add("{\"joints\":[2]}");

        final var result = read(0, 1, 3);

        assertEquals(skins.size(), result.size());
        assertNotNull(result.get(0));
        assertNull(result.get(1));
        assertNull(result.get(2));
        assertNull(result.get(UNREFERENCED_SKIN));
    }

    /**
     * Checks that a skin used by two nodes is given once.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenSkinIsSharedByTwoNodes_returnsItOnce() throws Exception {
        nodes.add(JOINT);
        nodes.add(SKINNED);
        nodes.add(SKINNED);
        skins.add("{\"joints\":[0]}");

        final var result = read(0, 1, 2);

        assertEquals(1, result.size());
        assertEquals(0, result.get(0).getJoint(0));
    }

    /**
     * Checks that a skin with more joints than the model allows is rejected.
     */
    @Test
    void read_whenTooManyJoints_throwsGeometryDataException() {
        nodes.add(JOINT);
        nodes.add(SKINNED);
        skins.add("{\"joints\":[" + String.join(",", Collections.nCopies(SceneSkin.MAX_JOINTS + 1, "0")) + "]}");

        assertError("skins[0] has more than " + SceneSkin.MAX_JOINTS + " joints", 0, 1);
    }

    /**
     * Adds a joint node, a skinned node and a skin of that joint with some matrices.
     *
     * @param accessor accessor of the inverse bind matrices.
     */
    private void addSkinnedJoint(final int accessor) {
        nodes.add(JOINT);
        nodes.add(SKINNED);
        skins.add("{\"joints\":[0],\"inverseBindMatrices\":" + accessor + "}");
    }

    /**
     * Checks that reading the skins fails.
     *
     * @param message expected message.
     * @param roots   root nodes of the scene.
     */
    private void assertError(final String message, final int... roots) {
        final var e = assertThrows(GeometryDataException.class, () -> read(roots));
        assertEquals(message, e.getMessage());
    }

    /**
     * Writes, opens and reads the skins of the document.
     *
     * @param roots root nodes of its scene.
     * @return skins.
     * @throws IOException           if the files cannot be written.
     * @throws GeometryDataException if the document is not valid.
     */
    private List<SceneSkin> read(final int... roots) throws IOException, GeometryDataException {
        final var hierarchy = open(roots);
        return new GLTFSkinReader(document, buffers, hierarchy).read(document.readNodeAttributes());
    }

    /**
     * Writes and opens the document, creates its buffers and gets the hierarchy of its scene.
     *
     * @param roots root nodes of its scene.
     * @return hierarchy.
     * @throws IOException           if the files cannot be written.
     * @throws GeometryDataException if the document is not valid.
     */
    private GLTFScene.Hierarchy open(final int... roots) throws IOException, GeometryDataException {
        Files.write(tempDir.resolve("data.bin"), data);
        final var json = "{\"asset\":{\"version\":\"2.0\"},"
                + (data.length == 0 ? "" : "\"buffers\":[{\"uri\":\"data.bin\",\"byteLength\":" + data.length
                + "}],\"bufferViews\":[" + String.join(",", views) + "],")
                + "\"accessors\":[" + String.join(",", accessors) + "],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0}}]}],"
                + "\"nodes\":[" + String.join(",", nodes) + "],"
                + "\"scenes\":[{\"nodes\":" + Arrays.toString(roots) + "}],"
                + "\"skins\":[" + String.join(",", skins) + "]}";
        final var file = tempDir.resolve("model.gltf").toFile();
        Files.writeString(file.toPath(), json);
        document = GLTFDocument.open(fileAccess(file), file.length());
        buffers = new GLTFBuffers(document, file, this::fileAccess);

        final var sceneNodes = document.getNodes().stream()
                .map(node -> new GLTFScene.Node(node.name(), node.mesh(), node.children(), node.matrix(),
                        node.translation(), node.rotation(), node.scale()))
                .toList();
        return GLTFScene.hierarchy(sceneNodes, List.of(new GLTFScene.Mesh(null, 1)), List.of(roots), 0);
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
     * Adds an accessor with its own buffer view.
     *
     * @param bytes         data.
     * @param componentType component type.
     * @param type          type.
     * @param count         number of elements.
     * @return index of the accessor.
     */
    private int accessor(final byte[] bytes, final int componentType, final String type, final int count) {
        views.add("{\"buffer\":0,\"byteOffset\":" + data.length + ",\"byteLength\":" + bytes.length + "}");
        final var start = data.length;
        data = Arrays.copyOf(data, start + bytes.length);
        System.arraycopy(bytes, 0, data, start, bytes.length);
        accessors.add("{\"bufferView\":" + (views.size() - 1) + ",\"componentType\":" + componentType
                + ",\"count\":" + count + ",\"type\":\"" + type + "\"}");
        return accessors.size() - 1;
    }

    /**
     * Adds an accessor of matrices of floats.
     *
     * @param values 16 values for each matrix.
     * @return index of the accessor.
     */
    private int floatMatrices(final float[] values) {
        return accessor(floatBytes(values), GLTFFormat.COMPONENT_TYPE_FLOAT, GLTFFormat.TYPE_MAT4,
                values.length / MATRIX_LENGTH);
    }

    /**
     * Creates translation matrices, the one at position i moving i + 1 along x.
     *
     * @param count number of matrices.
     * @return their values, in column-major order.
     */
    private static float[] matrices(final int count) {
        final var result = new float[count * MATRIX_LENGTH];
        for (var m = 0; m < count; m++) {
            final var values = translation(m + 1);
            for (var i = 0; i < MATRIX_LENGTH; i++) {
                result[m * MATRIX_LENGTH + i] = (float) values[i];
            }
        }
        return result;
    }

    /**
     * Creates the matrix of a translation along x, which is the identity for 0.
     *
     * @param x translation.
     * @return 16 values in column-major order.
     */
    private static double[] translation(final double x) {
        return new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x, 0, 0, 1};
    }

    /**
     * Gets the inverse bind matrix of a joint.
     *
     * @param skin  skin.
     * @param joint joint.
     * @return 16 values in column-major order.
     */
    private static double[] matrix(final SceneSkin skin, final int joint) {
        final var result = new double[MATRIX_LENGTH];
        skin.getInverseBindMatrix(joint, result, 0);
        return result;
    }

    /**
     * Encodes floats.
     *
     * @param values values.
     * @return bytes.
     */
    private static byte[] floatBytes(final float[] values) {
        final var result = ByteBuffer.allocate(values.length * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            result.putFloat(value);
        }
        return result.array();
    }
}
