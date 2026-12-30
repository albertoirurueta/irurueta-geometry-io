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

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneSamples;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link JsonV2SceneParser} and the reading of scenes by {@link JsonV2Parser}.
 */
class JsonV2SceneParserTest {

    /**
     * Start of every document.
     */
    private static final String HEAD = "{\"format\":\"irurueta-geometry-io\",\"version\":2,";

    /**
     * A material.
     */
    private static final String MATERIALS = "\"materials\":[{\"id\":1}]";

    /**
     * A scene with one node and one material.
     */
    private static final String SCENE = "\"scene\":{\"materialCount\":1,\"nodes\":[{\"name\":\"n\"}]}";

    /**
     * Empty chunks.
     */
    private static final String CHUNKS = "\"chunks\":[]";

    /**
     * A byte that never appears in UTF-8.
     */
    private static final int INVALID_UTF8_BYTE = 0xff;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * File accesses opened by a test, closed afterwards.
     */
    private final List<AbstractFileAccess> fileAccesses = new ArrayList<>();

    /**
     * Closes the file accesses.
     *
     * @throws IOException if a file access cannot be closed.
     */
    @AfterEach
    void closeFileAccesses() throws IOException {
        for (final var fileAccess : fileAccesses) {
            fileAccess.close();
        }
        fileAccesses.clear();
    }

    /**
     * A scene written by the writer is read back equal and posed in the same way.
     *
     * @param base64 true to write the arrays of chunks as base64.
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readScene_whenWrittenByTheWriter_readsTheSameScene(final boolean base64)
            throws IOException, GeometryDataException {
        final var scene = SceneSamples.scene();
        final var output = new ByteArrayOutputStream();
        final var writer = new JsonV2Writer(output, base64);
        writer.setScene(scene, new SceneReferences(scene, null));
        writer.finish();

        final var parser = open(output.toString(StandardCharsets.UTF_8));
        parser.readStructure();
        parser.readMaterials();
        final var result = parser.readScene();

        assertTrue(parser.isFooterUsed());
        SceneSamples.assertSameScene(scene, result);
        SceneSamples.assertSamePoses(scene, result);
        assertFalse(parser.hasNextChunk());
    }

    /**
     * A document without scene gives null.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void readScene_whenThereIsNoScene_returnsNull() throws IOException, GeometryDataException {
        assertNull(read(HEAD + CHUNKS + "," + MATERIALS + "}"));
    }

    /**
     * The scene can be before the materials and the chunks, in a document without footer.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void readScene_whenSceneIsBeforeMaterialsAndChunks_readsIt() throws IOException, GeometryDataException {
        final var scene = read(HEAD + SCENE + "," + CHUNKS + "," + MATERIALS + "}");

        assertEquals("n", scene.getNode(0).getName());
        assertEquals(1, scene.getMaterials().size());
    }

    /**
     * The scene between the chunks and the materials is read in a document without footer.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void readScene_whenDocumentHasNoFooter_readsIt() throws IOException, GeometryDataException {
        final var scene = read(HEAD + CHUNKS + "," + SCENE + "," + MATERIALS + "}");

        assertEquals(1, scene.getNodeCount());
    }

    /**
     * Members can be in any order and unknown members are skipped.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void readScene_whenMembersAreInAnotherOrderAndUnknown_readsThem() throws IOException, GeometryDataException {
        final var scene = readScene("{\"extra\":{\"a\":[1]},\"animations\":[{\"channels\":["
                + "{\"values\":[1,2,3],\"times\":[0],\"other\":1,\"interpolation\":\"STEP\",\"index\":1,"
                + "\"property\":\"TRANSLATION\"}],\"name\":\"a\"}],\"skins\":[{\"skeletonRoot\":0,\"x\":null,"
                + "\"joints\":[1]}],\"nodes\":[{\"other\":true},{\"camera\":0,\"parent\":0,"
                + "\"matrix\":[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1]}],\"cameras\":[{\"far\":2,\"near\":1,"
                + "\"halfHeight\":1,\"halfWidth\":1,\"foo\":\"bar\",\"type\":\"ORTHOGRAPHIC\"}],"
                + "\"materialCount\":1}");

        assertEquals(SceneCamera.Type.ORTHOGRAPHIC, scene.getCameras().getFirst().getType());
        assertEquals(NodeTransform.Type.MATRIX, scene.getNode(1).getLocalTransform().getType());
        assertEquals(1, scene.getSkins().size());
        assertEquals(AnimationChannel.Property.TRANSLATION,
                scene.getAnimations().getFirst().getChannels().getFirst().getTarget().getProperty());
    }

    /**
     * Omitted members take their defaults.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void readScene_whenOptionalMembersAreMissing_usesDefaults() throws IOException, GeometryDataException {
        final var scene = readScene("{\"cameras\":[{\"type\":\"PERSPECTIVE\",\"verticalFieldOfView\":1,"
                + "\"near\":1}],\"nodes\":[{}]}");

        final var node = scene.getNode(0);
        assertNull(node.getName());
        assertNull(node.getParent());
        assertTrue(node.isVisible());
        assertArrayEquals(NodeTransform.IDENTITY.getRotation(), node.getLocalTransform().getRotation());
        assertEquals(Double.POSITIVE_INFINITY, scene.getCameras().getFirst().getFar());
        assertFalse(scene.getCameras().getFirst().isAspectRatioAvailable());
        assertTrue(scene.getMaterials().isEmpty());
    }

    /**
     * Invalid scenes are reported.
     *
     * @param scene value of the scene.
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "null",
        "[]",
        "{\"nodes\":[],\"nodes\":[]}",
        "{\"nodes\":[{\"name\":\"a\",\"name\":\"b\"}]}",
        "{\"materialCount\":2}",
        "{\"materialCount\":-1}",
        "{\"cameras\":[{\"verticalFieldOfView\":1,\"near\":1}]}",
        "{\"cameras\":[{\"type\":\"OTHER\"}]}",
        "{\"cameras\":[{\"type\":\"PERSPECTIVE\",\"near\":1}]}",
        "{\"cameras\":[{\"type\":\"PERSPECTIVE\",\"verticalFieldOfView\":1}]}",
        "{\"cameras\":[{\"type\":\"PERSPECTIVE\",\"verticalFieldOfView\":1,\"horizontalFieldOfView\":1,\"near\":1}]}",
        "{\"cameras\":[{\"type\":\"PERSPECTIVE\",\"verticalFieldOfView\":-1,\"near\":1}]}",
        "{\"cameras\":[{\"type\":\"ORTHOGRAPHIC\",\"halfWidth\":1,\"halfHeight\":1,\"near\":1}]}",
        "{\"nodes\":[{\"parent\":0}]}",
        "{\"nodes\":[{\"camera\":0}]}",
        "{\"nodes\":[{\"matrix\":[1]}]}",
        "{\"nodes\":[{\"matrix\":[],\"scale\":[1,1,1]}]}",
        "{\"nodes\":[{\"translation\":[1,null,1]}]}",
        "{\"nodes\":[{\"operations\":[{\"values\":[1,2,3]}]}]}",
        "{\"nodes\":[{\"operations\":[{\"type\":\"SCALE\",\"values\":[1]}]}]}",
        "{\"skins\":[{}]}",
        "{\"skins\":[{\"joints\":[0]}]}",
        "{\"animations\":[{\"duration\":-1}]}",
        "{\"animations\":[{\"channels\":[{\"index\":0,\"interpolation\":\"STEP\"}]}]}",
        "{\"animations\":[{\"channels\":[{\"property\":\"TRANSLATION\",\"interpolation\":\"STEP\"}]}]}",
        "{\"animations\":[{\"channels\":[{\"property\":\"TRANSLATION\",\"index\":0}]}]}",
        "{\"nodes\":[{}],\"animations\":[{\"channels\":[{\"property\":\"TRANSLATION\",\"index\":0,"
                + "\"interpolation\":\"STEP\",\"times\":[0]}]}]}",
        "{\"animations\":[{\"channels\":[{\"property\":\"TRANSLATION\",\"index\":0,\"interpolation\":\"STEP\","
                + "\"times\":[0],\"values\":[1,2,3]}]}]}",
        "{\"animations\":[{\"channels\":[{\"property\":\"BASE_COLOR\",\"index\":5,\"interpolation\":\"STEP\","
                + "\"times\":[0],\"values\":[1,2,3,4]}]}]}",
    })
    void readScene_whenSceneIsNotValid_throwsGeometryDataException(final String scene) {
        assertThrows(GeometryDataException.class, () -> readScene(scene));
    }

    /**
     * A repeated scene is an error.
     */
    @Test
    void readScene_whenSceneIsRepeated_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> read(HEAD + SCENE + "," + SCENE + "," + CHUNKS + "," + MATERIALS + "}"));
    }

    /**
     * Malformed UTF-8 in a name of the scene is an error.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readScene_whenNameHasMalformedUtf8_throwsGeometryDataException() throws IOException {
        final var bytes = (HEAD + SCENE + "}").getBytes(StandardCharsets.UTF_8);
        for (var i = 0; i < bytes.length - 1; i++) {
            if (bytes[i] == '"' && bytes[i + 1] == 'n' && bytes[i + 2] == '"' && bytes[i + 3] == '}') {
                bytes[i + 1] = (byte) INVALID_UTF8_BYTE;
            }
        }
        final var parser = open(bytes);

        assertThrows(GeometryDataException.class, parser::readStructure);
    }

    /**
     * The materials must have been read.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void readScene_whenMaterialsHaveNotBeenRead_throwsIllegalStateException()
            throws IOException, GeometryDataException {
        final var parser = open(HEAD + SCENE + "}");
        parser.readStructure();

        assertThrows(IllegalStateException.class, parser::readScene);
    }

    /**
     * Version 1 has no scene.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    @Test
    void readScene_whenVersionIsOne_returnsNull() throws IOException, GeometryDataException {
        final var bytes = "{}".getBytes(StandardCharsets.UTF_8);
        final var file = write(bytes);
        final var fileAccess = new FileAccess(file.toFile(), FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);

        assertNull(new JsonV1Parser(fileAccess, 0, bytes.length).readScene());
    }

    /**
     * Reads the scene of a document with a material.
     *
     * @param scene value of the scene.
     * @return the scene.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    private Scene readScene(final String scene) throws IOException, GeometryDataException {
        return read(HEAD + CHUNKS + "," + MATERIALS + ",\"scene\":" + scene + "}");
    }

    /**
     * Reads the scene of a document.
     *
     * @param text document.
     * @return the scene, or null.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    private Scene read(final String text) throws IOException, GeometryDataException {
        final var parser = open(text);
        parser.readStructure();
        parser.readMaterials();
        return parser.readScene();
    }

    /**
     * Opens a parser over a text.
     *
     * @param text document.
     * @return parser.
     * @throws IOException if the file cannot be created.
     */
    private JsonV2Parser open(final String text) throws IOException {
        return open(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Opens a parser over some bytes.
     *
     * @param bytes document.
     * @return parser.
     * @throws IOException if the file cannot be created.
     */
    private JsonV2Parser open(final byte[] bytes) throws IOException {
        final var fileAccess = new FileAccess(write(bytes).toFile(), FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        return new JsonV2Parser(fileAccess, 0, bytes.length);
    }

    /**
     * Writes bytes to a temporary file.
     *
     * @param bytes content.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private Path write(final byte[] bytes) throws IOException {
        return Files.write(Files.createTempFile(tempDir, "scene", ".json"), bytes);
    }
}
