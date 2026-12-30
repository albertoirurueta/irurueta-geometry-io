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
package com.irurueta.geometry.io.internal.json;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneSamples;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link JsonV2SceneWriter} and the writing of scenes by {@link JsonV2Writer}.
 */
class JsonV2SceneWriterTest {

    /**
     * Identifier of a material that is not in the scene.
     */
    private static final int OTHER_ID = 100;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Number of materials of the sample scene.
     */
    private static final int SCENE_MATERIALS = 3;

    /**
     * Vertical field of view of the camera.
     */
    private static final double FIELD_OF_VIEW = 0.8;

    /**
     * Near plane of the camera.
     */
    private static final double NEAR = 0.1;

    /**
     * A scene without elements has its empty arrays.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenSceneIsEmpty_writesEmptyArrays() throws IOException {
        assertEquals("{\"materialCount\":0,\"cameras\":[],\"nodes\":[],\"skins\":[],\"animations\":[]}",
                write(new Scene.Builder().build()));
    }

    /**
     * Values that have their default are omitted.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenValuesAreDefaults_omitsThem() throws IOException {
        final var builder = new Scene.Builder();
        builder.addCamera(SceneCamera.perspective(null, FIELD_OF_VIEW, NEAR, Double.POSITIVE_INFINITY));
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.ofOperations(List.of()));

        assertEquals("{\"materialCount\":0,\"cameras\":[{\"type\":\"PERSPECTIVE\",\"verticalFieldOfView\":0.8,"
                + "\"near\":0.1}],\"nodes\":[{\"operations\":[]}],\"skins\":[],\"animations\":[]}",
                write(builder.build()));
    }

    /**
     * Hidden nodes, cameras and parents are written.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenSampleScene_writesTheOptionalMembers() throws IOException {
        final var text = write(SceneSamples.scene());

        assertTrue(text.contains("\"visible\":false"));
        assertTrue(text.contains("\"parent\":0"));
        assertTrue(text.contains("\"skeletonRoot\":4"));
        assertTrue(text.contains("\"horizontalFieldOfView\""));
        assertTrue(text.contains("\"halfWidth\""));
        assertFalse(text.contains("Infinity"));
        assertFalse(text.contains("NaN"));
    }

    /**
     * A scene that can be written passes the checks.
     */
    @Test
    void check_whenNameIsTooLong_throwsGeometryDataException() {
        final var builder = new Scene.Builder();
        builder.addNode("a".repeat(BinaryV3Format.MAX_NAME_LENGTH + 1), Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var scene = builder.build();

        assertThrows(GeometryDataException.class, () -> JsonV2SceneWriter.check(scene));
    }

    /**
     * Translations that are not finite cannot be written.
     */
    @Test
    void check_whenTranslationIsNotFinite_throwsGeometryDataException() {
        assertNotWritable(NodeTransform.ofTranslationRotationScale(new double[]{Double.NaN, 0.0, 0.0}, null, null));
    }

    /**
     * Matrices that are not finite cannot be written.
     */
    @Test
    void check_whenMatrixIsNotFinite_throwsGeometryDataException() {
        final var matrix = new double[MATRIX_LENGTH];
        matrix[0] = Double.POSITIVE_INFINITY;

        assertNotWritable(NodeTransform.ofMatrix(matrix));
    }

    /**
     * Operations that are not finite cannot be written.
     */
    @Test
    void check_whenOperationIsNotFinite_throwsGeometryDataException() {
        assertNotWritable(NodeTransform.ofOperations(List.of(
                TransformOperation.translation(null, 0.0, Double.NaN, 0.0))));
    }

    /**
     * The scene is written after the materials and before the counts, and the footer stays last.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void finish_whenSceneIsSet_writesItAfterTheMaterials() throws IOException, GeometryDataException {
        final var scene = SceneSamples.scene();
        final var output = new ByteArrayOutputStream();
        final var writer = new JsonV2Writer(output, false);
        writer.setScene(scene, new SceneReferences(scene, null));
        writer.finish();
        final var text = output.toString(StandardCharsets.UTF_8);

        final var materials = text.indexOf("\"materials\":[");
        final var sceneStart = text.indexOf("\"scene\":{\"materialCount\":3,");
        assertTrue(materials > 0);
        assertTrue(sceneStart > materials);
        assertTrue(text.indexOf("\"chunkCount\":0") > sceneStart);
        assertTrue(text.endsWith("\"footerOffset\":" + materials + "}"));
    }

    /**
     * Materials of the scene keep their position even when they are equal, and other materials are not merged with
     * them.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void writeChunk_whenSceneIsSet_usesTheIndicesOfTheSceneMaterials() throws IOException, GeometryDataException {
        final var scene = SceneSamples.scene();
        final var source = SceneSamples.scene();
        final var output = new ByteArrayOutputStream();
        final var writer = new JsonV2Writer(output, false);
        writer.setScene(scene, new SceneReferences(scene, source));
        writer.beginChunks();

        writer.writeChunk(chunk(source.getMaterials().get(1)));
        writer.writeChunk(chunk(scene.getMaterials().get(1)));
        final var other = new Material();
        other.setId(OTHER_ID);
        writer.writeChunk(chunk(other));
        writer.finish();
        final var text = output.toString(StandardCharsets.UTF_8);

        assertTrue(text.contains("\"materialIndex\":1"));
        assertFalse(text.contains("\"materialIndex\":0"));
        assertTrue(text.contains("\"materialIndex\":" + SCENE_MATERIALS));
        assertTrue(text.contains("\"materialCount\":4"));
    }

    /**
     * The scene cannot be set twice.
     *
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void setScene_whenAlreadySet_throwsIllegalStateException() throws GeometryDataException {
        final var scene = SceneSamples.scene();
        final var references = new SceneReferences(scene, null);
        final var writer = new JsonV2Writer(new ByteArrayOutputStream(), false);
        writer.setScene(scene, references);

        assertThrows(IllegalStateException.class, () -> writer.setScene(scene, references));
    }

    /**
     * The scene cannot be set once chunks have been started.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setScene_whenChunksHaveStarted_throwsIllegalStateException() throws IOException {
        final var scene = SceneSamples.scene();
        final var references = new SceneReferences(scene, null);
        final var writer = new JsonV2Writer(new ByteArrayOutputStream(), false);
        writer.beginChunks();

        assertThrows(IllegalStateException.class, () -> writer.setScene(scene, references));
    }

    /**
     * Checks that a scene with a transform cannot be written.
     *
     * @param transform transform of its node.
     */
    private static void assertNotWritable(final NodeTransform transform) {
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT, transform);
        final var scene = builder.build();

        assertThrows(GeometryDataException.class, () -> JsonV2SceneWriter.check(scene));
    }

    /**
     * Writes a scene.
     *
     * @param scene scene.
     * @return the text written.
     * @throws IOException if an I/O error occurs.
     */
    private static String write(final Scene scene) throws IOException {
        final var builder = new StringBuilder();
        new JsonV2SceneWriter(builder::append).write(scene, scene.getMaterials().size());
        return builder.toString();
    }

    /**
     * Creates a chunk of one point.
     *
     * @param material material of the chunk.
     * @return a new chunk.
     */
    private static DataChunk chunk(final Material material) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        chunk.setMaterial(material);
        return chunk;
    }
}
