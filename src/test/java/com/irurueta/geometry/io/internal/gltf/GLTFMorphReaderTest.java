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

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests of {@link GLTFMorphReader}.
 */
class GLTFMorphReaderTest {

    /**
     * Weights of the mesh.
     */
    private static final String MESH_WEIGHTS = "\"weights\":[0.25,0.5],";

    /**
     * A primitive with two targets, the second one without deltas of positions nor normals.
     */
    private static final String PRIMITIVE = "{\"attributes\":{\"POSITION\":0},"
            + "\"targets\":[{\"POSITION\":0,\"NORMAL\":0,\"TANGENT\":0},{\"TANGENT\":0}]}";

    /**
     * A primitive without targets.
     */
    private static final String PLAIN = "{\"attributes\":{\"POSITION\":0}}";

    /**
     * A node with the first mesh.
     */
    private static final String NODE = "{\"mesh\":0}";

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * JSON of the meshes.
     */
    private final List<String> meshes = new ArrayList<>();

    /**
     * JSON of the nodes.
     */
    private final List<String> nodes = new ArrayList<>();

    /**
     * File access of the document.
     */
    private MappedFileAccess fileAccess;

    /**
     * Closes what the test has opened.
     *
     * @throws IOException if the file access cannot be closed.
     */
    @AfterEach
    void close() throws IOException {
        if (fileAccess != null) {
            fileAccess.close();
        }
    }

    /**
     * Checks that arguments are needed.
     */
    @Test
    void constructor_whenArgumentIsNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new GLTFMorphReader(null, List.of(), List.of()));
    }

    /**
     * Checks that the weights of a node replace those of its mesh, and that each node that places a mesh has its own.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void read_whenMeshIsPlacedByTwoNodes_givesTheWeightsOfEachOne() throws Exception {
        meshes.add(mesh(MESH_WEIGHTS, PRIMITIVE));
        nodes.add(NODE);
        nodes.add("{\"mesh\":0,\"weights\":[1,2]}");

        final var result = read(0, 1);

        assertArrayEquals(new double[] {0.25, 0.5}, result.weights().get(0));
        assertArrayEquals(new double[] {1.0, 2.0}, result.weights().get(1));
        assertEquals(new GLTFMorphReader.Target(null, 0.5, -1, -1), result.morphing(0, 0).targets().get(1));
        assertEquals(new GLTFMorphReader.Target(null, 1.0, 0, 0), result.morphing(1, 0).targets().get(0));
    }

    /**
     * Checks that the weights are zeros when neither the node nor the mesh have them.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void read_whenNoWeights_givesZeros() throws Exception {
        meshes.add(mesh("", PRIMITIVE));
        nodes.add(NODE);

        assertArrayEquals(new double[2], read(0).weights().get(0));
    }

    /**
     * Checks that there is one element for each mesh when there are no nodes.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void read_whenNoNodes_givesTheWeightsOfEachMesh() throws Exception {
        meshes.add(mesh("", PLAIN));
        meshes.add(mesh(MESH_WEIGHTS, PRIMITIVE));

        final var result = read(0, 1);

        assertNull(result.weights().get(0));
        assertNull(result.morphing(0, 0));
        assertArrayEquals(new double[] {0.25, 0.5}, result.weights().get(1));
    }

    /**
     * Checks that nodes that are not reached or have no mesh have nothing, and that their meshes are not validated.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void read_whenNodeIsNotReachedOrHasNoMesh_givesNothing() throws Exception {
        meshes.add(mesh("\"weights\":[1],", PRIMITIVE));
        nodes.add(NODE);
        nodes.add("{\"weights\":[1]}");

        final var result = read(GLTFScene.NONE, 0);

        assertNull(result.weights().get(0));
        assertNull(result.weights().get(1));
        assertEquals(List.of(), result.morphings().get(0));
        assertEquals(List.of(), result.morphings().get(1));
    }

    /**
     * Checks that names are given to the targets when there is one for each of them.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void read_whenOneNameForEachTarget_givesTheNames() throws Exception {
        meshes.add(mesh("\"extras\":{\"targetNames\":[\"a\",\"b\"]},", PRIMITIVE));

        final var targets = read(0).morphing(0, 0).targets();

        assertEquals("a", targets.get(0).name());
        assertEquals("b", targets.get(1).name());
    }

    /**
     * Checks that names are ignored when their number is not that of the targets.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void read_whenNumberOfNamesDiffers_ignoresTheNames() throws Exception {
        meshes.add(mesh("\"extras\":{\"targetNames\":[\"a\"]},", PRIMITIVE));

        assertNull(read(0).morphing(0, 0).targets().get(0).name());
    }

    /**
     * Checks that primitives with different numbers of targets are rejected.
     */
    @Test
    void read_whenPrimitivesHaveDifferentTargets_throwsGeometryDataException() {
        meshes.add(mesh("", PRIMITIVE + "," + PLAIN));

        assertError("meshes[0] has primitives with different numbers of targets", 0);
    }

    /**
     * Checks that a wrong number of weights of the mesh is rejected.
     */
    @Test
    void read_whenMeshWeightsDoNotMatch_throwsGeometryDataException() {
        meshes.add(mesh("\"weights\":[1],", PRIMITIVE));

        assertError("meshes[0] has 1 weights for 2 targets", 0);
    }

    /**
     * Checks that a wrong number of weights of a node is rejected.
     */
    @Test
    void read_whenNodeWeightsDoNotMatch_throwsGeometryDataException() {
        meshes.add(mesh("", PLAIN));
        nodes.add("{\"mesh\":0,\"weights\":[1]}");

        assertError("nodes[0] of meshes[0] has 1 weights for 0 targets", 0);
    }

    /**
     * Checks that a weight that is not finite is rejected.
     */
    @Test
    void read_whenWeightIsNotFinite_throwsGeometryDataException() {
        meshes.add(mesh("\"weights\":[1e999,0],", PRIMITIVE));

        assertThrows(GeometryDataException.class, () -> read(0));
    }

    /**
     * Checks that reading is rejected with a message.
     *
     * @param message    expected message.
     * @param sceneNodes index in the scene of each node.
     */
    private void assertError(final String message, final int... sceneNodes) {
        final var e = assertThrows(GeometryDataException.class, () -> read(sceneNodes));

        assertEquals(message, e.getMessage());
    }

    /**
     * Creates the JSON of a mesh.
     *
     * @param members    members of the mesh, each one followed by a comma.
     * @param primitives primitives.
     * @return the JSON.
     */
    private static String mesh(final String members, final String primitives) {
        return "{" + members + "\"primitives\":[" + primitives + "]}";
    }

    /**
     * Writes the document and reads its morph data.
     *
     * @param sceneNodes index in the scene of each node, or of each mesh without nodes.
     * @return the morph data.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the data is not valid.
     */
    private GLTFMorphReader.Result read(final int... sceneNodes) throws IOException, GeometryDataException {
        final var json = "{\"asset\":{\"version\":\"2.0\"},"
                + "\"accessors\":[{\"componentType\":" + GLTFFormat.COMPONENT_TYPE_FLOAT
                + ",\"count\":3,\"type\":\"VEC3\"}],"
                + (nodes.isEmpty() ? "" : "\"nodes\":[" + String.join(",", nodes) + "],")
                + "\"meshes\":[" + String.join(",", meshes) + "]}";
        final File file = tempDir.resolve("model.gltf").toFile();
        Files.writeString(file.toPath(), json);
        close();
        fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        final var document = GLTFDocument.open(fileAccess, file.length());
        return new GLTFMorphReader(document, document.readMeshMorphs(), document.readNodeAttributes())
                .read(sceneNodes);
    }
}
