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
import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Illumination;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.MaterialColors;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link JsonV2Parser}. Documents are literal texts, not written by {@link JsonV2Writer}.
 */
class JsonV2ParserTest {

    /**
     * Start of every document.
     */
    private static final String HEAD = "{\"format\":\"irurueta-geometry-io\",\"version\":2,";

    /**
     * Placeholder of the value of {@code footerOffset}.
     */
    private static final String FOOTER = "$FOOTER$";

    /**
     * Key of the materials, as it must be found at the footer position.
     */
    private static final String MATERIALS_KEY = "\"materials\":";

    /**
     * Texture with every member.
     */
    private static final String TEXTURE = "{\"id\":3,\"width\":512,\"height\":256,"
            + "\"remoteUrl\":\"http://example.com/t.png\",\"remoteId\":\"abc\",\"data\":\"AQID\"}";

    /**
     * Material with every member.
     */
    private static final String MATERIAL = "{\"id\":7,\"ambientColor\":[1,2,3],\"diffuseColor\":[4,5,6],"
            + "\"specularColor\":[7,8,9],\"specularCoefficient\":0.5,\"transparency\":200,"
            + "\"illumination\":\"HIGHLIGHT_ON\",\"baseColor\":[0.1,0.2,0.3,0.4],\"metallic\":0.25,"
            + "\"roughness\":0.75,\"emissiveColor\":[0.5,0.25,0.125],\"alphaMode\":\"MASK\",\"alphaCutoff\":0.5,"
            + "\"doubleSided\":true,\"textures\":{\"diffuse\":{\"id\":3,\"width\":512,\"height\":256,"
            + "\"scale\":[2.0,3.0],\"offset\":[0.5,0.25],\"wrap\":[\"CLAMP_TO_EDGE\",\"MIRRORED_REPEAT\"],"
            + "\"textureCoordinatesSet\":1},\"normal\":{\"id\":4,\"width\":8,\"height\":9}}}";

    /**
     * Chunk with every member.
     */
    private static final String CHUNK = "{\"primitiveType\":\"TRIANGLES\",\"name\":\"roof\",\"materialIndex\":0,"
            + "\"vertexCount\":3,\"indexCount\":3,\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0],"
            + "\"transform\":[1,0,0,0,0,1,0,0,0,0,1,0,5,6,7,1],\"indices\":[0,1,2],"
            + "\"positions\":[0,0,0,1,0,0,0,1,0],\"normals\":[0,0,1,0,0,1,0,0,1],"
            + "\"textureCoords\":[0,0,1,0,0,1],\"colorComponents\":3,\"colors\":[255,0,0,0,255,0,0,0,255],"
            + "\"textureCoords2\":[0.5,0.5,0.25,0.25,0.75,0.75],"
            + "\"floatColors\":[1,0,0,0,1,0,0,0,1],"
            + "\"attributes\":[{\"name\":\"confidence\",\"componentType\":5126,\"components\":1,"
            + "\"values\":[0.5,0.25,null]}]}";

    /**
     * Minimal chunk of three points.
     */
    private static final String POINTS = "{\"vertexCount\":3,\"positions\":[0,0,0,1,0,0,0,1,0]}";

    /**
     * Coordinates of the triangle used by several chunks.
     */
    private static final float[] TRIANGLE = {0, 0, 0, 1, 0, 0, 0, 1, 0};

    /**
     * Identifier of the texture.
     */
    private static final int TEXTURE_ID = 3;

    /**
     * Width of the texture.
     */
    private static final int TEXTURE_WIDTH = 512;

    /**
     * Height of the texture.
     */
    private static final int TEXTURE_HEIGHT = 256;

    /**
     * Identifier of the material.
     */
    private static final int MATERIAL_ID = 7;

    /**
     * Number of vertices of the chunks.
     */
    private static final int VERTICES = 3;

    /**
     * Number of values of a colour.
     */
    private static final int RGB = 3;

    /**
     * Number of values of the transform.
     */
    private static final int TRANSFORM_VALUES = 16;

    /**
     * Value of the tolerance of comparisons of floats.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Number of chunks of the document with several chunks.
     */
    private static final int SEVERAL_CHUNKS = 5;

    /**
     * Number of bytes of the junk before and after a document embedded in a file.
     */
    private static final int JUNK = 17;

    /**
     * Identifier of a texture that only has an id.
     */
    private static final int ONLY_ID = 9;

    /**
     * Identifier of a texture found after the materials.
     */
    private static final int AFTER_ID = 4;

    /**
     * Width of the first texture whose members are in another order.
     */
    private static final int FIRST_WIDTH = 5;

    /**
     * Height of the first texture whose members are in another order.
     */
    private static final int FIRST_HEIGHT = 6;

    /**
     * Length of the image of the second texture whose members are in another order.
     */
    private static final long SECOND_IMAGE_LENGTH = 2L;

    /**
     * Red component of the diffuse colour of the material.
     */
    private static final int DIFFUSE_RED = 4;

    /**
     * Green component of the diffuse colour of the material.
     */
    private static final int DIFFUSE_GREEN = 5;

    /**
     * Blue component of the diffuse colour of the material.
     */
    private static final int DIFFUSE_BLUE = 6;

    /**
     * Red component of the specular colour of the material.
     */
    private static final int SPECULAR_RED = 7;

    /**
     * Green component of the specular colour of the material.
     */
    private static final int SPECULAR_GREEN = 8;

    /**
     * Blue component of the specular colour of the material.
     */
    private static final int SPECULAR_BLUE = 9;

    /**
     * Transparency of the material.
     */
    private static final int TRANSPARENCY = 200;

    /**
     * One half.
     */
    private static final float HALF = 0.5f;

    /**
     * One quarter.
     */
    private static final float QUARTER = 0.25f;

    /**
     * Three quarters.
     */
    private static final float THREE_QUARTERS = 0.75f;

    /**
     * Identifier of the normal texture of the material.
     */
    private static final int NORMAL_ID = 4;

    /**
     * Width of the normal texture of the material.
     */
    private static final int NORMAL_WIDTH = 8;

    /**
     * Height of the normal texture of the material.
     */
    private static final int NORMAL_HEIGHT = 9;

    /**
     * Identifier of the bump texture.
     */
    private static final int FOURTH_MAP = 4;

    /**
     * Identifier of the base colour texture.
     */
    private static final int FIFTH_MAP = 5;

    /**
     * Identifier of the metallic texture.
     */
    private static final int SIXTH_MAP = 6;

    /**
     * Identifier of the roughness texture.
     */
    private static final int SEVENTH_MAP = 7;

    /**
     * Identifier of the emissive texture.
     */
    private static final int EIGHTH_MAP = 8;

    /**
     * Identifier of the normal texture.
     */
    private static final int NINTH_MAP = 9;

    /**
     * Identifier of the occlusion texture.
     */
    private static final int TENTH_MAP = 10;

    /**
     * Identifier of the material with unknown members.
     */
    private static final int UNKNOWN_MEMBERS_ID = 5;

    /**
     * X component of the translation of the transform.
     */
    private static final double TRANSLATION_X = 5.0;

    /**
     * Y component of the translation of the transform.
     */
    private static final double TRANSLATION_Y = 6.0;

    /**
     * Z component of the translation of the transform.
     */
    private static final double TRANSLATION_Z = 7.0;

    /**
     * Last value of the base64 attribute.
     */
    private static final float LAST_VALUE = 9f;

    /**
     * Component type of unsigned bytes.
     */
    private static final int TYPE_BYTE = 5121;

    /**
     * Component type of unsigned shorts.
     */
    private static final int TYPE_SHORT = 5123;

    /**
     * Component type of unsigned ints.
     */
    private static final int TYPE_INT = 5125;

    /**
     * Number of components of the largest colours.
     */
    private static final int MAX_COMPONENTS = 4;

    /**
     * Smallest Z of the chunk whose corners are computed.
     */
    private static final float MIN_Z = -8f;

    /**
     * Largest Z of the chunk whose corners are computed.
     */
    private static final float COMPUTED_MAX_Z = 3f;

    /**
     * Largest Y of the chunk whose corners are computed.
     */
    private static final float MAX_Y = 7f;

    /**
     * Largest X of the triangle that is used when only the minimum corner is given.
     */
    private static final float MAX_X_OF_TRIANGLE = 4f;

    /**
     * Maximum Z given when only the maximum corner is given.
     */
    private static final float MAX_CORNER_Z = 30f;

    /**
     * Maximum Z given with the minimum corner.
     */
    private static final float GIVEN_MAX_Z = 7f;

    /**
     * Length of the text that follows a chunk to make the document longer than its base64 data.
     */
    private static final int PADDING = 200;

    /**
     * Bytes of the image of the texture ({@code AQID}).
     */
    private static final byte[] IMAGE = {1, 2, 3};

    /**
     * Start of a skinned and morphed chunk without the number of vertices.
     */
    private static final String SKINNED_HEAD =
            "{\"positions\":[0,0,0,1,0,0,0,1,0],\"node\":1,\"skin\":0,";

    /**
     * Arrays of animation data written before the number of influences.
     */
    private static final String ANIMATION_ARRAYS =
            "\"jointIndices\":[0,1,1,0,1,0],\"jointWeights\":[1,0,0.5,0.5,0.25,0.75],"
            + "\"jointPalette\":[4,7],\"morphTargets\":[{\"positions\":[1,2,3,4,5,6,7,8,9],\"extra\":1,"
            + "\"defaultWeight\":0.5,\"name\":\"a\"},{\"normals\":[9,8,7,6,5,4,3,2,1]}],"
            + "\"influencesPerVertex\":2}";

    /**
     * Joint indices of the sample chunk.
     */
    private static final short[] JOINTS = {0, 1, 1, 0, 1, 0};

    /**
     * Joint weights of the sample chunk.
     */
    private static final float[] WEIGHTS = {1.0f, 0.0f, 0.5f, 0.5f, 0.25f, 0.75f};

    /**
     * Joint palette of the sample chunk.
     */
    private static final int[] PALETTE = {4, 7};

    /**
     * Position deltas of the sample chunk.
     */
    private static final float[] POSITION_DELTAS = {1, 2, 3, 4, 5, 6, 7, 8, 9};

    /**
     * Normal deltas of the sample chunk.
     */
    private static final float[] NORMAL_DELTAS = {9, 8, 7, 6, 5, 4, 3, 2, 1};

    /**
     * Number of influences of the sample chunk.
     */
    private static final int INFLUENCES = 2;

    /**
     * Limit of vertices that forces a chunk to be staged.
     */
    private static final int SMALL_LIMIT = 2;

    /**
     * Default weight of the first morph target of the sample chunk.
     */
    private static final double DEFAULT_WEIGHT = 0.5;

    /**
     * Folder for the files.
     */
    @TempDir
    private Path tempDir;

    /**
     * File accesses opened by a test, closed afterwards.
     */
    private final List<AbstractFileAccess> fileAccesses = new ArrayList<>();

    /**
     * Closes the file accesses opened by the test.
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
     * Checks that constructor throws illegal argument exception when when null file access.
     */
    @Test
    void constructor_whenNullReader_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new JsonV2Parser(null, 0, 1));
    }

    /**
     * Checks that readStructure uses footer and reads all members when when footer is valid.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenFooterIsValid_usesFooterAndReadsAllMembers() throws IOException, GeometryDataException {
        final var parser = open(fullDocument(), true);

        parser.readStructure();

        assertTrue(parser.isFooterUsed());
        assertEquals(1, parser.getChunkCount());
        assertEquals(1, parser.getMaterialCount());
        assertEquals(1, parser.getTextureCount());
        assertArrayEquals(new float[]{0, 0, 0}, parser.getMinCorner());
        assertArrayEquals(new float[]{1, 1, 0}, parser.getMaxCorner());
        assertTrue(parser.getPosition() > 0);
    }

    /**
     * Checks that readStructure uses footer when when streamed parser and footer is valid.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenStreamedReaderAndFooterIsValid_usesFooter() throws IOException, GeometryDataException {
        final var parser = open(fullDocument(), false);

        parser.readStructure();

        assertTrue(parser.isFooterUsed());
    }

    /**
     * Checks that readStructure scans chunks and keeps members when when footer is missing.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenFooterIsMissing_scansChunksAndKeepsMembers() throws IOException, GeometryDataException {
        final var text = fullBody().replace(",\"footerOffset\":" + FOOTER, "");
        final var parser = open(text, true);

        parser.readStructure();
        parser.readMaterials();

        assertFalse(parser.isFooterUsed());
        assertEquals(1, parser.getMaterialCount());
        assertEquals(1, countChunks(parser));
    }

    /**
     * Checks that readStructure scans chunks instead when when footer is wrong.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     * @param footer value of the footer.
     */
    @ParameterizedTest
    @ValueSource(strings = {"-5", "999999999", "10", "0", "1.5", "\"12\"", "1e3", "null"})
    void readStructure_whenFooterIsWrong_scansChunksInstead(final String footer)
            throws IOException, GeometryDataException {
        final var parser = open(fullBody().replace(FOOTER, footer), true);

        parser.readStructure();
        parser.readMaterials();

        assertFalse(parser.isFooterUsed());
        assertEquals(1, parser.getMaterialCount());
        assertEquals(1, countChunks(parser));
    }

    /**
     * Checks that readStructure scans chunks instead when when footer points into a string.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenFooterPointsIntoAString_scansChunksInstead() throws IOException, GeometryDataException {
        final var body = HEAD + "\"textures\":[],\"chunks\":[{\"name\":\"a materials: b\","
                + "\"vertexCount\":0}],\"materials\":[],\"footerOffset\":";
        final var text = body + (body.indexOf("materials: b") - 1) + "}";
        final var parser = open(text, true);

        parser.readStructure();

        assertFalse(parser.isFooterUsed());
    }

    /**
     * Checks that readStructure scans chunks instead when when footer points to a key before the chunks.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenFooterPointsToAKeyBeforeTheChunks_scansChunksInstead()
            throws IOException, GeometryDataException {
        final var body = HEAD + "\"materials\":[],\"chunks\":[],\"footerOffset\":";
        final var parser = open(body + body.indexOf(MATERIALS_KEY) + "}", true);

        parser.readStructure();

        assertFalse(parser.isFooterUsed());
    }

    /**
     * Checks that readStructure scans chunks instead when when footer points to a nested key after the chunks.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenFooterPointsToANestedKeyAfterTheChunks_scansChunksInstead()
            throws IOException, GeometryDataException {
        final var body = HEAD + "\"chunks\":[],\"other\":{\"materials\":[]},\"materials\":[" + MATERIAL
                + "],\"footerOffset\":";
        final var parser = open(body + body.indexOf(MATERIALS_KEY) + "}", true);

        parser.readStructure();
        parser.readMaterials();

        assertFalse(parser.isFooterUsed());
        assertFalse(parser.hasNextChunk());
    }

    /**
     * Checks that readStructure uses offsets relative to its start when when document is embedded in a larger file.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenDocumentIsEmbeddedInALargerFile_usesOffsetsRelativeToItsStart()
            throws IOException, GeometryDataException {
        final var text = fullDocument();
        final var bytes = text.getBytes(StandardCharsets.UTF_8);
        final var data = new byte[JUNK + bytes.length + JUNK];
        Arrays.fill(data, (byte) 'x');
        System.arraycopy(bytes, 0, data, JUNK, bytes.length);
        final var file = Files.createTempFile(tempDir, "embedded", ".json").toFile();
        Files.write(file.toPath(), data);
        final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        final var parser = new JsonV2Parser(fileAccess, JUNK, JUNK + bytes.length);

        parser.readStructure();
        parser.readMaterials();

        assertTrue(parser.isFooterUsed());
        assertEquals(1, countChunks(parser));
    }

    /**
     * Checks that readStructure reads the document when when keys are in any order with white space and unknown keys.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenKeysAreInAnyOrderWithWhiteSpaceAndUnknownKeys_readsTheDocument()
            throws IOException, GeometryDataException {
        final var text = " \n{ \"unknown\" : [1, {\"a\": null}] , \"footerOffset\" : 5 ,\r\n\"textureCount\" : 0,"
                + "\"materials\" : [ ] , \"chunks\" : [ " + POINTS + " ] , \"unknown\" : 2, \"textures\" : [ ],"
                + "\"version\" : 2 , \"chunkCount\" : 1 , \"materialCount\" : 0,"
                + "\"format\" : \"irurueta-geometry-io\" }\n";
        final var parser = open(text, true);

        parser.readStructure();
        parser.readMaterials();

        assertFalse(parser.isFooterUsed());
        assertEquals(1, countChunks(parser));
    }

    /**
     * Checks that readStructure reads an empty document when when only format and version.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenOnlyFormatAndVersion_readsAnEmptyDocument() throws IOException, GeometryDataException {
        final var parser = open(HEAD.substring(0, HEAD.length() - 1) + "}", true);

        parser.readStructure();
        parser.readMaterials();
        parser.readTextures(mock(JsonV2Parser.TextureHandler.class));

        assertFalse(parser.hasNextChunk());
        assertNull(parser.getMinCorner());
        assertNull(parser.getMaxCorner());
        assertEquals(-1, parser.getChunkCount());
        assertEquals(-1, parser.getMaterialCount());
        assertEquals(-1, parser.getTextureCount());
    }

    /**
     * Checks that readStructure throws geometry data exception when when document is invalid.
     *
     * @throws IOException if an I/O error occurs.
     * @param text text of the document.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"format\":\"other\",\"version\":2}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":1}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2.5}",
            "{\"format\":\"irurueta-geometry-io\"}",
            "{\"version\":2}",
            "{}",
            "{\"format\":5,\"version\":2}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":\"2\"}",
            "[]",
            "",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2} 1",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2",
            "{\"format\":\"irurueta-geometry-io\",\"format\":\"irurueta-geometry-io\",\"version\":2}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"version\":2}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"chunks\":[],\"chunks\":[]}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"textures\":[],\"textures\":[]}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"materials\":[],\"materials\":[]}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"chunkCount\":0,\"chunkCount\":0}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"chunkCount\":-1}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"materialCount\":-1}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"textureCount\":1.5}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"minCorner\":[0,0]}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"maxCorner\":[0,0,0,0]}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"minCorner\":\"abc\"}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"chunks\":[{]}"})
    void readStructure_whenDocumentIsInvalid_throwsGeometryDataException(final String text) throws IOException {
        final var parser = open(text, true);

        assertThrows(GeometryDataException.class, parser::readStructure);
    }

    /**
     * Checks that readStructure throws the error of the scan when when footer is used and the tail is invalid.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readStructure_whenFooterIsUsedAndTheTailIsInvalid_throwsTheErrorOfTheScan() throws IOException {
        final var text = fullDocument().replace("\"textureCount\":1", "\"textureCount\":1,\"chunkCount\":1");
        final var parser = open(text, true);

        assertThrows(GeometryDataException.class, parser::readStructure);
    }

    /**
     * Checks that readTextures gives its values and image when when texture has every member.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readTextures_whenTextureHasEveryMember_givesItsValuesAndImage() throws IOException, GeometryDataException {
        final var parser = open(fullDocument(), true);
        parser.readStructure();
        final var handler = mock(JsonV2Parser.TextureHandler.class);
        final var image = new ByteArrayOutputStream();
        doAnswer(invocation -> {
            final JsonV2Parser.ImageSource source = invocation.getArgument(5);
            assertNotNull(source);
            final var total = source.copyTo((block, length) -> image.write(block, 0, length));
            assertEquals(IMAGE.length, total);
            return null;
        }).when(handler).onTexture(anyInt(), anyInt(), anyInt(), any(), any(), any());

        parser.readTextures(handler);

        verify(handler).onTexture(eq(TEXTURE_ID), eq(TEXTURE_WIDTH), eq(TEXTURE_HEIGHT),
                eq("http://example.com/t.png"), eq("abc"), any());
        assertArrayEquals(IMAGE, image.toByteArray());
    }

    /**
     * Checks that readTextures gives defaults and no image when when texture has only an id.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readTextures_whenTextureHasOnlyAnId_givesDefaultsAndNoImage() throws IOException, GeometryDataException {
        final var parser = open(HEAD + "\"textures\":[{\"id\":9,\"extra\":[1]}]}", true);
        parser.readStructure();
        final var handler = mock(JsonV2Parser.TextureHandler.class);

        parser.readTextures(handler);

        verify(handler).onTexture(ONLY_ID, -1, -1, null, null, null);
    }

    /**
     * Checks that readTextures copies the image and keeps reading when when data goes before the other members.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readTextures_whenDataGoesBeforeTheOtherMembers_copiesTheImageAndKeepsReading()
            throws IOException, GeometryDataException {
        final var text = HEAD + "\"textures\":[{\"data\":\"AQID\",\"height\":6,\"width\":5,\"id\":1},"
                + "{\"data\":\"BAU=\",\"id\":2}],\"chunks\":[" + POINTS + "]}";
        final var parser = open(text, false);
        parser.readStructure();
        final var handler = mock(JsonV2Parser.TextureHandler.class);
        final var sizes = new ArrayList<Long>();
        doAnswer(invocation -> {
            final JsonV2Parser.ImageSource source = invocation.getArgument(5);
            sizes.add(source.copyTo((block, length) -> {
            }));
            return null;
        }).when(handler).onTexture(anyInt(), anyInt(), anyInt(), any(), any(), any());

        parser.readTextures(handler);
        parser.readMaterials();

        verify(handler).onTexture(eq(1), eq(FIRST_WIDTH), eq(FIRST_HEIGHT), any(), any(), any());
        verify(handler).onTexture(eq(2), eq(-1), eq(-1), any(), any(), any());
        assertEquals(List.of((long) IMAGE.length, SECOND_IMAGE_LENGTH), sizes);
        assertEquals(1, countChunks(parser));
    }

    /**
     * Checks that readTextures does not call the handler when when no textures.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readTextures_whenNoTextures_doesNotCallTheHandler() throws IOException, GeometryDataException {
        final var parser = open(HEAD + "\"textures\":[],\"chunks\":[]}", true);
        parser.readStructure();
        final var handler = mock(JsonV2Parser.TextureHandler.class);

        parser.readTextures(handler);

        verify(handler, times(0)).onTexture(anyInt(), anyInt(), anyInt(), any(), any(), any());
    }

    /**
     * Checks that readTextures throws geometry data exception when when texture is invalid.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     * @param member members of the document.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "\"textures\":[{\"width\":1}]",
            "\"textures\":[{\"id\":1,\"id\":1}]",
            "\"textures\":[{\"id\":1.5}]",
            "\"textures\":[{\"id\":null}]",
            "\"textures\":[{\"id\":1,\"width\":-1}]",
            "\"textures\":[{\"id\":1,\"height\":-1}]",
            "\"textures\":[{\"id\":1,\"data\":5}]",
            "\"textures\":[{\"id\":1,\"data\":null}]",
            "\"textures\":[{\"id\":1,\"remoteUrl\":5}]",
            "\"textures\":[{\"id\":1,\"remoteId\":[]}]",
            "\"textures\":[1]",
            "\"textures\":{}",
            "\"textures\":[{\"id\":1}],\"textureCount\":2",
            "\"textures\":[],\"textureCount\":1",
            "\"textureCount\":1"})
    void readTextures_whenTextureIsInvalid_throwsGeometryDataException(final String member)
            throws IOException, GeometryDataException {
        final var parser = open(HEAD + member + "}", true);
        parser.readStructure();
        final var handler = mock(JsonV2Parser.TextureHandler.class);

        assertThrows(GeometryDataException.class, () -> parser.readTextures(handler));
    }

    /**
     * Checks that readTextures throws geometry data exception from the image source when when image is not base64.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readTextures_whenImageIsNotBase64_throwsGeometryDataExceptionFromTheImageSource()
            throws IOException, GeometryDataException {
        final var parser = open(HEAD + "\"textures\":[{\"id\":1,\"data\":\"AQ\"}]}", true);
        parser.readStructure();
        final var handler = mock(JsonV2Parser.TextureHandler.class);
        doAnswer(invocation -> {
            final JsonV2Parser.ImageSource source = invocation.getArgument(5);
            return source.copyTo((block, length) -> {
            });
        }).when(handler).onTexture(anyInt(), anyInt(), anyInt(), any(), any(), any());

        assertThrows(GeometryDataException.class, () -> parser.readTextures(handler));
    }

    /**
     * Checks that readTextures throws illegal state exception when when structure not read.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readTextures_whenStructureNotRead_throwsIllegalStateException() throws IOException {
        final var parser = open(fullDocument(), true);
        final var handler = mock(JsonV2Parser.TextureHandler.class);

        assertThrows(IllegalStateException.class, () -> parser.readTextures(handler));
        assertThrows(IllegalStateException.class, parser::readMaterials);
    }

    /**
     * Checks that readMaterials reads every property when when material has every member.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readMaterials_whenMaterialHasEveryMember_readsEveryProperty() throws IOException, GeometryDataException {
        final var parser = open(fullDocument(), true);
        parser.readStructure();
        parser.readMaterials();

        final var chunks = readAll(parser);
        final var material = chunks.get(0).getMaterial();

        assertEquals(MATERIAL_ID, material.getId());
        assertEquals(1, material.getAmbientRedColor());
        assertEquals(2, material.getAmbientGreenColor());
        assertEquals(RGB, material.getAmbientBlueColor());
        assertEquals(DIFFUSE_RED, material.getDiffuseRedColor());
        assertEquals(DIFFUSE_GREEN, material.getDiffuseGreenColor());
        assertEquals(DIFFUSE_BLUE, material.getDiffuseBlueColor());
        assertEquals(SPECULAR_RED, material.getSpecularRedColor());
        assertEquals(SPECULAR_GREEN, material.getSpecularGreenColor());
        assertEquals(SPECULAR_BLUE, material.getSpecularBlueColor());
        assertEquals(HALF, material.getSpecularCoefficient(), DELTA);
        assertEquals(TRANSPARENCY, material.getTransparency());
        assertEquals(Illumination.HIGHLIGHT_ON, material.getIllumination());
        assertArrayEquals(new float[]{0.1f, 0.2f, 0.3f, 0.4f}, MaterialColors.baseColorToWrite(material), DELTA);
        assertEquals(QUARTER, material.getMetallicFactor(), DELTA);
        assertEquals(THREE_QUARTERS, material.getRoughnessFactor(), DELTA);
        assertArrayEquals(new float[]{0.5f, 0.25f, 0.125f}, MaterialColors.emissiveColorToWrite(material), DELTA);
        assertEquals(AlphaMode.MASK, material.getAlphaMode());
        assertEquals(HALF, material.getAlphaCutoff(), DELTA);
        assertTrue(material.isDoubleSided());
        final var diffuse = material.getDiffuseTextureMap();
        assertEquals(TEXTURE_ID, diffuse.getId());
        assertEquals(TEXTURE_WIDTH, diffuse.getWidth());
        assertEquals(TEXTURE_HEIGHT, diffuse.getHeight());
        assertEquals(2.0f, diffuse.getScaleU(), DELTA);
        assertEquals(RGB, diffuse.getScaleV(), DELTA);
        assertEquals(HALF, diffuse.getOffsetU(), DELTA);
        assertEquals(QUARTER, diffuse.getOffsetV(), DELTA);
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, diffuse.getWrapModeU());
        assertEquals(TextureWrapMode.MIRRORED_REPEAT, diffuse.getWrapModeV());
        assertEquals(1, diffuse.getTextureCoordinatesSet());
        final var normal = material.getNormalTextureMap();
        assertEquals(NORMAL_ID, normal.getId());
        assertEquals(NORMAL_WIDTH, normal.getWidth());
        assertEquals(NORMAL_HEIGHT, normal.getHeight());
        assertTrue(normal.isSamplingDefault());
        assertNull(material.getAmbientTextureMap());
    }

    /**
     * Checks that readMaterials reads each map when when every texture map.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readMaterials_whenEveryTextureMap_readsEachMap() throws IOException, GeometryDataException {
        final var maps = new String[]{"ambient", "diffuse", "specular", "alpha", "bump", "baseColor", "metallic",
                "roughness", "emissive", "normal", "occlusion"};
        final var builder = new StringBuilder(HEAD + "\"materials\":[{\"textures\":{");
        for (var i = 0; i < maps.length; i++) {
            builder.append(i > 0 ? "," : "").append('"').append(maps[i]).append("\":{\"id\":").append(i).append('}');
        }
        builder.append("}}]}");
        final var parser = open(builder.toString(), true);
        parser.readStructure();
        parser.readMaterials();
        final var chunk = openChunkWithMaterial(builder.toString());

        final var material = chunk.getMaterial();
        assertEquals(0, material.getAmbientTextureMap().getId());
        assertEquals(1, material.getDiffuseTextureMap().getId());
        assertEquals(2, material.getSpecularTextureMap().getId());
        assertEquals(RGB, material.getAlphaTextureMap().getId());
        assertEquals(FOURTH_MAP, material.getBumpTextureMap().getId());
        assertEquals(FIFTH_MAP, material.getBaseColorTextureMap().getId());
        assertEquals(SIXTH_MAP, material.getMetallicTextureMap().getId());
        assertEquals(SEVENTH_MAP, material.getRoughnessTextureMap().getId());
        assertEquals(EIGHTH_MAP, material.getEmissiveTextureMap().getId());
        assertEquals(NINTH_MAP, material.getNormalTextureMap().getId());
        assertEquals(TENTH_MAP, material.getOcclusionTextureMap().getId());
    }

    /**
     * Checks that readMaterials reads na n when when float properties are null.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readMaterials_whenFloatPropertiesAreNull_readsNaN() throws IOException, GeometryDataException {
        final var text = "{\"specularCoefficient\":null,\"metallic\":null,\"roughness\":null,\"alphaCutoff\":null,"
                + "\"baseColor\":[null,0.5,null,1],\"emissiveColor\":[null,null,null],"
                + "\"textures\":{\"diffuse\":{\"id\":1,\"scale\":[null,1],\"offset\":[0,null]}}}";

        final var material = chunkWithMaterial(text).getMaterial();

        assertTrue(Float.isNaN(material.getSpecularCoefficient()));
        assertTrue(Float.isNaN(material.getMetallicFactor()));
        assertTrue(Float.isNaN(material.getRoughnessFactor()));
        assertTrue(Float.isNaN(material.getAlphaCutoff()));
        assertEquals(1.0f, MaterialColors.baseColorToWrite(material)[0], DELTA);
        assertEquals(HALF, MaterialColors.baseColorToWrite(material)[1], DELTA);
        assertNull(MaterialColors.emissiveColorToWrite(material));
        assertTrue(Float.isNaN(material.getDiffuseTextureMap().getScaleU()));
        assertTrue(Float.isNaN(material.getDiffuseTextureMap().getOffsetV()));
    }

    /**
     * Checks that readMaterials skips them when when unknown members and maps.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readMaterials_whenUnknownMembersAndMaps_skipsThem() throws IOException, GeometryDataException {
        final var text = "{\"name\":\"ignored\",\"id\":5,\"textures\":{\"unknown\":{\"id\":1},"
                + "\"diffuse\":{\"id\":2,\"other\":[1,2]}}}";

        final var material = chunkWithMaterial(text).getMaterial();

        assertEquals(UNKNOWN_MEMBERS_ID, material.getId());
        assertEquals(2, material.getDiffuseTextureMap().getId());
    }

    /**
     * Checks that readMaterials throws geometry data exception when when material is invalid.
     *
     * @throws IOException if an I/O error occurs.
     * @param material text of the material.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"ambientColor\":[1,2]}",
            "{\"ambientColor\":[1,2,3,4]}",
            "{\"ambientColor\":[1,2,256]}",
            "{\"ambientColor\":[1,2,-1]}",
            "{\"diffuseColor\":[1,2,null]}",
            "{\"specularColor\":\"abc\"}",
            "{\"specularCoefficient\":\"1\"}",
            "{\"transparency\":256}",
            "{\"transparency\":-1}",
            "{\"transparency\":null}",
            "{\"illumination\":\"NOT_AN_ILLUMINATION\"}",
            "{\"illumination\":3}",
            "{\"baseColor\":[1,2,3]}",
            "{\"emissiveColor\":[1,2,3,4]}",
            "{\"metallic\":\"a\"}",
            "{\"alphaMode\":\"mask\"}",
            "{\"alphaCutoff\":true}",
            "{\"doubleSided\":1}",
            "{\"id\":1.5}",
            "{\"id\":1,\"id\":1}",
            "{\"ambientColor\":[1,2,3],\"ambientColor\":[1,2,3]}",
            "{\"textures\":[]}",
            "{\"textures\":{\"diffuse\":{\"id\":1},\"diffuse\":{\"id\":1}}}",
            "{\"textures\":{\"diffuse\":{}}}",
            "{\"textures\":{\"diffuse\":{\"id\":1,\"width\":-1}}}",
            "{\"textures\":{\"diffuse\":{\"id\":1,\"height\":-1}}}",
            "{\"textures\":{\"diffuse\":{\"id\":1,\"scale\":[1]}}}",
            "{\"textures\":{\"diffuse\":{\"id\":1,\"offset\":[1,2,3]}}}",
            "{\"textures\":{\"diffuse\":{\"id\":1,\"wrap\":[\"REPEAT\"]}}}",
            "{\"textures\":{\"diffuse\":{\"id\":1,\"wrap\":[\"REPEAT\",\"REPEAT\",\"REPEAT\"]}}}",
            "{\"textures\":{\"diffuse\":{\"id\":1,\"wrap\":[\"REPEAT\",\"WRONG\"]}}}",
            "{\"textures\":{\"diffuse\":{\"id\":1,\"textureCoordinatesSet\":2}}}",
            "{\"textures\":{\"diffuse\":{\"id\":1,\"id\":1}}}",
            "{\"textures\":{\"diffuse\":5}}",
            "5"})
    void readMaterials_whenMaterialIsInvalid_throwsGeometryDataException(final String material) throws IOException {
        final var parser = open(HEAD + "\"materials\":[" + material + "]}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
        });
    }

    /**
     * Checks that readMaterials throws geometry data exception when when count is not the declared one.
     *
     * @throws IOException if an I/O error occurs.
     * @param members members of the chunk.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "\"materials\":[{}],\"materialCount\":2",
            "\"materials\":[],\"materialCount\":1",
            "\"materialCount\":1",
            "\"materials\":{}"})
    void readMaterials_whenCountIsNotTheDeclaredOne_throwsGeometryDataException(final String members)
            throws IOException {
        final var parser = open(HEAD + members + "}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
        });
    }

    /**
     * Checks that readChunk reads every array when when chunk has every member.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenChunkHasEveryMember_readsEveryArray() throws IOException, GeometryDataException {
        final var parser = open(fullDocument(), true);
        parser.readStructure();
        parser.readMaterials();

        final var chunks = readAll(parser);

        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
        assertEquals("roof", chunk.getName());
        assertNotNull(chunk.getMaterial());
        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
        assertArrayEquals(TRIANGLE, chunk.getVerticesCoordinatesData(), DELTA);
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1}, chunk.getNormalsData(), DELTA);
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1}, chunk.getTextureCoordinatesData(), DELTA);
        assertEquals(RGB, chunk.getColorComponents());
        assertArrayEquals(new short[]{255, 0, 0, 0, 255, 0, 0, 0, 255}, chunk.getColorData());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.25f, 0.25f, 0.75f, 0.75f},
                chunk.getSecondTextureCoordinatesData(), DELTA);
        assertArrayEquals(new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1}, chunk.getFloatColorData(), DELTA);
        assertEquals(0f, chunk.getMinX(), DELTA);
        assertEquals(1f, chunk.getMaxY(), DELTA);
        assertEquals(0f, chunk.getMaxZ(), DELTA);
        assertEquals(1, chunk.getVertexAttributes().size());
        final var attribute = chunk.getVertexAttributes().get(0);
        assertEquals("confidence", attribute.getName());
        assertEquals(1, attribute.getComponents());
        assertEquals(HALF, attribute.getValues()[0], DELTA);
        assertTrue(Float.isNaN(attribute.getValues()[2]));
        assertTrue(chunk.isTransformAvailable());
        final var matrix = chunk.getTransform().asMatrix();
        final var scale = matrix.getElementAt(RGB, RGB);
        assertEquals(TRANSLATION_X, matrix.getElementAt(0, RGB) / scale, DELTA);
        assertEquals(TRANSLATION_Y, matrix.getElementAt(1, RGB) / scale, DELTA);
        assertEquals(TRANSLATION_Z, matrix.getElementAt(2, RGB) / scale, DELTA);
        assertEquals(TRANSFORM_VALUES, matrix.getRows() * matrix.getColumns());
    }

    /**
     * Checks that readChunk give the same chunks when when both file accesses are used.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     * @param mapped true to use the mapped parser.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readChunk_whenBothReadersAreUsed_giveTheSameChunks(final boolean mapped)
            throws IOException, GeometryDataException {
        final var parser = open(fullDocument(), mapped);
        parser.readStructure();
        parser.readMaterials();

        assertEquals(1, readAll(parser).size());
    }

    /**
     * Checks that readChunk reads the same values when when arrays are base64.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenArraysAreBase64_readsTheSameValues() throws IOException, GeometryDataException {
        final var text = "{\"primitiveType\":\"TRIANGLES\",\"vertexCount\":3,\"indexCount\":3,"
                + "\"indexComponentType\":5123,\"indices\":\"" + shorts(0, 1, 2) + "\","
                + "\"positions\":\"" + floats(TRIANGLE) + "\",\"normals\":\"" + floats(0, 0, 1, 0, 0, 1, 0, 0, 1)
                + "\",\"textureCoords\":\"" + floats(0, 0, 1, 0, 0, 1) + "\",\"colorComponents\":3,"
                + "\"colors\":\"" + bytes(1, 2, 3, 4, 5, 6, 7, 8, 255) + "\",\"textureCoords2\":\""
                + floats(1, 2, 3, 4, 5, 6) + "\",\"floatColors\":\"" + floats(1, 2, 3, 4, 5, 6, 7, 8, 9)
                + "\",\"attributes\":[{\"name\":\"a\",\"componentType\":5126,\"components\":3,\"values\":\""
                + floats(1, 2, 3, 4, 5, 6, 7, 8, 9) + "\"}]}";

        final var chunk = singleChunk(text);

        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
        assertArrayEquals(TRIANGLE, chunk.getVerticesCoordinatesData(), DELTA);
        assertArrayEquals(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 255}, chunk.getColorData());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getSecondTextureCoordinatesData(), DELTA);
        assertEquals(RGB, chunk.getVertexAttributes().get(0).getComponents());
        assertEquals(LAST_VALUE, chunk.getVertexAttributes().get(0).getValues()[8], DELTA);
    }

    /**
     * Checks that readChunk reads them when when base64 indices have any component type.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     * @param type component type of the indices.
     */
    @ParameterizedTest
    @ValueSource(ints = {TYPE_BYTE, TYPE_SHORT, TYPE_INT})
    void readChunk_whenBase64IndicesHaveAnyComponentType_readsThem(final int type)
            throws IOException, GeometryDataException {
        final var data = switch (type) {
            case TYPE_BYTE -> bytes(0, 1, 2);
            case TYPE_SHORT -> shorts(0, 1, 2);
            default -> ints(0, 1, 2);
        };
        final var text = "{\"vertexCount\":3,\"indexComponentType\":" + type + ",\"indices\":\"" + data
                + "\",\"positions\":[0,0,0,1,0,0,0,1,0]}";

        assertArrayEquals(new int[]{0, 1, 2}, singleChunk(text).getIndicesData());
    }

    /**
     * Checks that readChunk deduces the lengths when when base64 has no declared counts.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenBase64HasNoDeclaredCounts_deducesTheLengths() throws IOException, GeometryDataException {
        final var text = "{\"indexComponentType\":5125,\"indices\":\"" + ints(0, 1, 2) + "\",\"colors\":\""
                + bytes(1, 2, 3, 4, 5, 6, 7, 8, 9) + "\",\"positions\":\"" + floats(TRIANGLE)
                + "\",\"attributes\":[{\"values\":\"" + floats(1, 2, 3) + "\",\"components\":1,\"name\":\"n\"}]}";

        final var chunk = singleChunk(text);

        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
        assertEquals(VERTICES * VERTICES, chunk.getColorData().length);
        assertEquals(VERTICES, chunk.getVertexAttributes().get(0).getValues().length);
    }

    /**
     * Checks that readChunk reads all the values when when base64 is larger than the blocks.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenBase64IsLargerThanTheBlocks_readsAllTheValues() throws IOException, GeometryDataException {
        final var count = 20000;
        final var coords = new float[count * RGB];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = i;
        }
        final var text = "{\"vertexCount\":" + count + ",\"positions\":\"" + floats(coords) + "\"}";

        assertArrayEquals(coords, singleChunk(text).getVerticesCoordinatesData(), 0.0f);
    }

    /**
     * Checks that readChunk grows the arrays when when base64 is larger than the blocks and counts are missing.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenBase64IsLargerThanTheBlocksAndCountsAreMissing_growsTheArrays()
            throws IOException, GeometryDataException {
        final var count = 20000;
        final var coords = new float[count * RGB];
        final var indices = new int[count];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = i;
        }
        for (var i = 0; i < count; i++) {
            indices[i] = i;
        }
        final var text = "{\"positions\":\"" + floats(coords) + "\",\"primitiveType\":\"POINTS\","
                + "\"indexComponentType\":5125,\"indices\":\"" + ints(indices) + "\"}";

        final var chunk = singleChunk(text);

        assertArrayEquals(coords, chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(indices, chunk.getIndicesData());
    }

    /**
     * Checks that readStructure uses footer when when white space follows the footer.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenWhiteSpaceFollowsTheFooter_usesFooter() throws IOException, GeometryDataException {
        final var parser = open(fullDocument() + " \t\r\n ", true);

        parser.readStructure();

        assertTrue(parser.isFooterUsed());
    }

    /**
     * Checks that readChunk reads empty arrays when when base64 is empty.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenBase64IsEmpty_readsEmptyArrays() throws IOException, GeometryDataException {
        final var chunk = singleChunk("{\"positions\":\"\",\"colors\":\"\",\"indexComponentType\":5123,"
                + "\"indices\":\"\",\"normals\":\"\"}");

        assertEquals(0, chunk.getVerticesCoordinatesData().length);
        assertEquals(0, chunk.getColorData().length);
        assertEquals(0, chunk.getIndicesData().length);
        assertEquals(0, chunk.getNormalsData().length);
    }

    /**
     * Checks that readChunk throws geometry data exception when when base64 has fewer values than expected in a large
     * document.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readChunk_whenBase64HasFewerValuesThanExpectedInALargeDocument_throwsGeometryDataException()
            throws IOException {
        final var padding = "x".repeat(PADDING);
        final var text = HEAD + "\"chunks\":[{\"vertexCount\":3,\"positions\":\"AAAAAAAAAAAA\"}],\"padding\":\""
                + padding + "\"}";
        final var parser = open(text, true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that readChunk skips them when when attribute has unknown members.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenAttributeHasUnknownMembers_skipsThem() throws IOException, GeometryDataException {
        final var chunk = singleChunk("{\"positions\":[0,0,0,1,1,1],"
                + "\"attributes\":[{\"other\":{\"a\":[1]},\"name\":\"a\",\"components\":1,"
                + "\"values\":[1,2]}]}");

        assertEquals(2, chunk.getVertexAttributes().get(0).getValues().length);
    }

    /**
     * Checks that readChunk deduces the lengths when when numbers are not declared.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenNumbersAreNotDeclared_deducesTheLengths() throws IOException, GeometryDataException {
        final var text = "{\"positions\":[0,0,0,1,0,0,0,1,0],\"normals\":[0,0,1,0,0,1,0,0,1],"
                + "\"indices\":[0,1,2],\"colors\":[1,2,3,4,5,6,7,8,9],\"colorComponents\":3}";

        final var chunk = singleChunk(text);

        assertArrayEquals(TRIANGLE, chunk.getVerticesCoordinatesData(), DELTA);
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
    }

    /**
     * Checks that readChunk checks them at the end when when colors come before their components.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenColorsComeBeforeTheirComponents_checksThemAtTheEnd() throws IOException, GeometryDataException {
        final var text = "{\"vertexCount\":3,\"positions\":[0,0,0,1,0,0,0,1,0],\"colors\":[1,2,3,4,5,6,7,8,9,"
                + "10,11,12],\"colorComponents\":4}";

        assertEquals(MAX_COMPONENTS, singleChunk(text).getColorComponents());
    }

    /**
     * Checks that readChunk uses the default when when color components are missing.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenColorComponentsAreMissing_usesTheDefault() throws IOException, GeometryDataException {
        final var text = "{\"vertexCount\":3,\"positions\":[0,0,0,1,0,0,0,1,0],\"colors\":[1,2,3,4,5,6,7,8,9]}";

        assertEquals(DataChunk.DEFAULT_COLOR_COMPONENTS, singleChunk(text).getColorComponents());
    }

    /**
     * Checks that readChunk derives it from the indices when when primitive type is missing.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenPrimitiveTypeIsMissing_derivesItFromTheIndices() throws IOException, GeometryDataException {
        assertEquals(PrimitiveType.POINTS, singleChunk(POINTS).getPrimitiveType());
        assertEquals(PrimitiveType.TRIANGLES, singleChunk(
                "{\"positions\":[0,0,0,1,0,0,0,1,0],\"indices\":[0,1,2]}").getPrimitiveType());
    }

    /**
     * Checks that readChunk reads it when when every primitive type.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenEveryPrimitiveType_readsIt() throws IOException, GeometryDataException {
        for (final var type : PrimitiveType.values()) {
            final var text = "{\"primitiveType\":\"" + type.name() + "\"}";
            assertEquals(type, singleChunk(text).getPrimitiveType());
        }
    }

    /**
     * Checks that readChunk computes them from the positions when when corners are missing.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenCornersAreMissing_computesThemFromThePositions() throws IOException, GeometryDataException {
        final var text = "{\"positions\":[1,2,3,-1,5,0,null,7,-8]}";

        final var chunk = singleChunk(text);

        assertEquals(-1f, chunk.getMinX(), DELTA);
        assertEquals(2f, chunk.getMinY(), DELTA);
        assertEquals(MIN_Z, chunk.getMinZ(), DELTA);
        assertEquals(1f, chunk.getMaxX(), DELTA);
        assertEquals(MAX_Y, chunk.getMaxY(), DELTA);
        assertEquals(COMPUTED_MAX_Z, chunk.getMaxZ(), DELTA);
    }

    /**
     * Checks that readChunk computes the other when when only one corner is given.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenOnlyOneCornerIsGiven_computesTheOther() throws IOException, GeometryDataException {
        final var min = singleChunk("{\"positions\":[1,2,3,4,5,6],\"minCorner\":[-1,-2,-3]}");
        final var max = singleChunk("{\"positions\":[1,2,3,4,5,6],\"maxCorner\":[10,20,30]}");

        assertEquals(-1f, min.getMinX(), DELTA);
        assertEquals(MAX_X_OF_TRIANGLE, min.getMaxX(), DELTA);
        assertEquals(1f, max.getMinX(), DELTA);
        assertEquals(MAX_CORNER_Z, max.getMaxZ(), DELTA);
    }

    /**
     * Checks that readChunk does not compute them when when corners are given.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenCornersAreGiven_doesNotComputeThem() throws IOException, GeometryDataException {
        final var chunk = singleChunk("{\"positions\":[1,2,3],\"minCorner\":[-1,-2,-3],\"maxCorner\":[9,8,7]}");

        assertEquals(-1f, chunk.getMinX(), DELTA);
        assertEquals(GIVEN_MAX_Z, chunk.getMaxZ(), DELTA);
    }

    /**
     * Checks that readChunk has no computed corners when when chunk has no vertices.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenChunkHasNoVertices_hasNoComputedCorners() throws IOException, GeometryDataException {
        final var chunk = singleChunk("{\"vertexCount\":0}");

        assertNull(chunk.getVerticesCoordinatesData());
        assertEquals(0, chunk.getVertexAttributes().size());
    }

    /**
     * Checks that readChunk returns the same instance when when chunks share a material.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenChunksShareAMaterial_returnsTheSameInstance() throws IOException, GeometryDataException {
        final var text = HEAD + "\"chunks\":[{\"materialIndex\":1},{\"materialIndex\":1},{\"materialIndex\":0},"
                + "{}],\"materials\":[{\"id\":1},{\"id\":2}],\"chunkCount\":4}";
        final var parser = open(text, true);
        parser.readStructure();
        parser.readMaterials();

        final var chunks = readAll(parser);

        assertSame(chunks.get(0).getMaterial(), chunks.get(1).getMaterial());
        assertEquals(1, chunks.get(2).getMaterial().getId());
        assertEquals(2, chunks.get(0).getMaterial().getId());
        assertNull(chunks.get(RGB).getMaterial());
    }

    /**
     * Checks that readChunk reads the chunk when when keys are in any order and unknown keys exist.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenKeysAreInAnyOrderAndUnknownKeysExist_readsTheChunk() throws IOException, GeometryDataException {
        final var text = " { \"zzz\" : { \"a\" : [ 1 ] } , \"positions\" : [ 0 , 0 , 0 ] , \"zzz\" : 1 ,"
                + " \"name\" : \"n\\u00e9\" , \"vertexCount\" : 1 } ";

        final var chunk = singleChunk(text);

        assertEquals("n\u00e9", chunk.getName());
        assertEquals(RGB, chunk.getVerticesCoordinatesData().length);
    }

    /**
     * Checks that readChunk throws geometry data exception when when chunk is invalid.
     *
     * @throws IOException if an I/O error occurs.
     * @param chunk text of the chunk.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"primitiveType\":\"BAD\"}",
            "{\"primitiveType\":\"triangles\"}",
            "{\"primitiveType\":1}",
            "{\"name\":5}",
            "{\"materialIndex\":1}",
            "{\"materialIndex\":-1}",
            "{\"materialIndex\":0.5}",
            "{\"materialIndex\":null}",
            "{\"vertexCount\":-1}",
            "{\"vertexCount\":1.5}",
            "{\"vertexCount\":null}",
            "{\"indexCount\":-1}",
            "{\"vertexCount\":2,\"positions\":[0,0,0]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0,1,1,1]}",
            "{\"vertexCount\":1}",
            "{\"positions\":[0,0]}",
            "{\"vertexCount\":1,\"positions\":[0,0,\"a\"]}",
            "{\"vertexCount\":1,\"positions\":null}",
            "{\"vertexCount\":1,\"positions\":5}",
            "{\"vertexCount\":1,\"positions\":{}}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"positions\":[0,0,0]}",
            "{\"positions\":[0,0,0],\"normals\":[0,0,1,0,0,1]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"normals\":[0,0]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"textureCoords\":[0]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"textureCoords2\":[0,0,0]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":3,\"colors\":[0,0]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":3,\"floatColors\":[0,0]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":0}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":5}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":1.5}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":3,\"colors\":[0,0,256]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":3,\"colors\":[0,0,-1]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":3,\"colors\":[0,0,null]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":3,\"colors\":[0,0,0.5]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"colorComponents\":3,\"colors\":[0,0,1e5]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"indices\":[0,1,2]}",
            "{\"vertexCount\":3,\"positions\":[0,0,0,1,1,1,2,2,2],\"indices\":[0,1,3]}",
            "{\"vertexCount\":3,\"positions\":[0,0,0,1,1,1,2,2,2],\"indices\":[0,1,-1]}",
            "{\"vertexCount\":3,\"positions\":[0,0,0,1,1,1,2,2,2],\"indices\":[0,1,null]}",
            "{\"vertexCount\":3,\"positions\":[0,0,0,1,1,1,2,2,2],\"indices\":[0,1,1.5]}",
            "{\"vertexCount\":3,\"positions\":[0,0,0,1,1,1,2,2,2],\"indices\":[0,1]}",
            "{\"vertexCount\":3,\"indexCount\":2,\"positions\":[0,0,0,1,1,1,2,2,2],\"indices\":[0,1,2]}",
            "{\"vertexCount\":3,\"indexCount\":3,\"positions\":[0,0,0,1,1,1,2,2,2]}",
            "{\"vertexCount\":3,\"indexCount\":1,\"positions\":[0,0,0,1,1,1,2,2,2],\"indices\":[0,1,2]}",
            "{\"vertexCount\":3,\"positions\":[0,0,0,1,1,1,2,2,2],\"indices\":\"AAAA\"}",
            "{\"indexComponentType\":5122}",
            "{\"indexComponentType\":5126}",
            "{\"indexComponentType\":null}",
            "{\"indices\":\"AAA=\",\"indexComponentType\":5123,\"vertexCount\":3,"
                    + "\"positions\":[0,0,0,1,1,1,2,2,2],\"indices\":[0,1,2]}",
            "{\"transform\":[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0]}",
            "{\"transform\":[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1,1]}",
            "{\"transform\":[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,null]}",
            "{\"transform\":[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,\"a\"]}",
            "{\"transform\":[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1e999]}",
            "{\"transform\":\"AAAA\"}",
            "{\"transform\":5}",
            "{\"minCorner\":[0,0]}",
            "{\"maxCorner\":[0,0,0,0]}",
            "{\"minCorner\":null}",
            "{\"attributes\":{}}",
            "{\"attributes\":[5]}",
            "{\"attributes\":[{\"components\":1,\"values\":[0]}]}",
            "{\"attributes\":[{\"name\":\"\",\"components\":1,\"values\":[0]}]}",
            "{\"attributes\":[{\"name\":\"a\",\"values\":[0]}]}",
            "{\"attributes\":[{\"name\":\"a\",\"components\":1}]}",
            "{\"attributes\":[{\"name\":\"a\",\"components\":0,\"values\":[]}]}",
            "{\"attributes\":[{\"name\":\"a\",\"components\":-1,\"values\":[]}]}",
            "{\"attributes\":[{\"name\":\"a\",\"components\":2,\"values\":[0]}]}",
            "{\"attributes\":[{\"name\":\"a\",\"componentType\":5121,\"components\":1,\"values\":[0]}]}",
            "{\"attributes\":[{\"name\":\"a\",\"componentType\":null,\"components\":1,\"values\":[0]}]}",
            "{\"attributes\":[{\"name\":\"a\",\"components\":1,\"values\":[0]},"
                    + "{\"name\":\"a\",\"components\":1,\"values\":[0]}]}",
            "{\"attributes\":[{\"name\":\"a\",\"name\":\"b\",\"components\":1,\"values\":[0]}]}",
            "{\"vertexCount\":2,\"attributes\":[{\"name\":\"a\",\"components\":1,\"values\":[0]}]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"attributes\":[{\"values\":[0,1],\"components\":1,"
                    + "\"name\":\"a\"}]}",
            "{\"vertexCount\":1,\"positions\":[0,0,0],\"attributes\":[{\"values\":[0,1,2],\"components\":2,"
                    + "\"name\":\"a\"}]}",
            "5",
            "[]"})
    void readChunk_whenChunkIsInvalid_throwsGeometryDataException(final String chunk) throws IOException {
        final var parser = open(HEAD + "\"chunks\":[" + chunk + "],\"materials\":[]}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that readChunk throws geometry data exception when when base64 is invalid.
     *
     * @throws IOException if an I/O error occurs.
     * @param members members of the chunk.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "\"positions\":\"AAAA\"",
            "\"positions\":\"AAAAAAAAAAAAAAAA\"",
            "\"positions\":\"AAAAAAAAAAAAAAAAAAAAAAAA\"",
            "\"positions\":\"AAA\"",
            "\"positions\":\"AAA=\"",
            "\"positions\":\"A=AA\"",
            "\"positions\":\"A$AA\"",
            "\"normals\":\"AAAAAAAA\"",
            "\"colors\":\"AAAA\"",
            "\"colorComponents\":3,\"colors\":\"AAAAAAAAAAAA\"",
            "\"colors\":\"AAAA\",\"colorComponents\":3",
            "\"indices\":\"AAAA\"",
            "\"indexComponentType\":5123,\"indices\":\"AAAA\"",
            "\"indexComponentType\":5125,\"indices\":\"AAAA\"",
            "\"indexComponentType\":5125,\"indices\":\"AAAAAAAAAAAAAAAA\"",
            "\"indices\":\"AAAAAAAAAAAA\",\"indexComponentType\":5121",
            "\"indexComponentType\":5121,\"indices\":\"AAAAAAAAAAAA\"",
            "\"indexComponentType\":5121,\"indices\":\"AAAAAAAA\"",
            "\"indexComponentType\":5121,\"indices\":\"AAAAAAAAAAAAAAAA\"",
            "\"indexComponentType\":5121,\"indices\":\"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA\""})
    void readChunk_whenBase64IsInvalid_throwsGeometryDataException(final String members) throws IOException {
        final var chunk = "{\"vertexCount\":3,\"indexCount\":3," + members + "}";
        final var parser = open(HEAD + "\"chunks\":[" + chunk + "],\"materials\":[]}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that readChunk throws geometry data exception before allocating when when counts are far larger than the
     * document.
     *
     * @throws IOException if an I/O error occurs.
     * @param chunk text of the chunk.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"vertexCount\":2000000000,\"positions\":[0,1]}",
            "{\"vertexCount\":2147483647,\"positions\":[0,1]}",
            "{\"vertexCount\":1000000000,\"positions\":[0,1]}",
            "{\"vertexCount\":1000000000,\"positions\":\"AAAA\"}",
            "{\"vertexCount\":2000000000,\"positions\":\"AAAA\"}",
            "{\"vertexCount\":1,\"indexCount\":2000000000,\"indices\":[0],\"positions\":[0,0,0]}",
            "{\"vertexCount\":1,\"indexCount\":2000000000,\"indexComponentType\":5125,\"indices\":\"AAAA\","
                    + "\"positions\":[0,0,0]}",
            "{\"vertexCount\":1000000000,\"colorComponents\":4,\"colors\":\"AAAA\"}",
            "{\"vertexCount\":1000000000,\"colorComponents\":4,\"floatColors\":[1]}",
            "{\"vertexCount\":1000000000,\"attributes\":[{\"name\":\"a\",\"components\":2,\"values\":[1]}]}"})
    void readChunk_whenCountsAreFarLargerThanTheDocument_throwsGeometryDataExceptionBeforeAllocating(final String chunk)
            throws IOException {
        final var parser = open(HEAD + "\"chunks\":[" + chunk + "],\"materials\":[]}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that readChunk throws geometry data exception when when name is too long.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readChunk_whenNameIsTooLong_throwsGeometryDataException() throws IOException {
        final var name = "a".repeat(BinaryV3Format.MAX_NAME_LENGTH + 1);
        final var parser = open(HEAD + "\"chunks\":[{\"name\":\"" + name + "\"}],\"materials\":[]}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that hasNextChunk throws geometry data exception when when there are more chunks than declared.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void hasNextChunk_whenThereAreMoreChunksThanDeclared_throwsGeometryDataException() throws IOException {
        final var parser = open(HEAD + "\"chunks\":[{},{}],\"materials\":[],\"chunkCount\":1}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that hasNextChunk throws geometry data exception when when there are fewer chunks than declared.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void hasNextChunk_whenThereAreFewerChunksThanDeclared_throwsGeometryDataException() throws IOException {
        final var parser = open(HEAD + "\"chunks\":[{}],\"materials\":[],\"chunkCount\":2}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that hasNextChunk throws geometry data exception when when chunks are missing but declared.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void hasNextChunk_whenChunksAreMissingButDeclared_throwsGeometryDataException() throws IOException {
        final var parser = open(HEAD + "\"chunkCount\":1}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that hasNextChunk throws geometry data exception when when chunks are not an array.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void hasNextChunk_whenChunksAreNotAnArray_throwsGeometryDataException() throws IOException {
        final var parser = open(HEAD + "\"chunks\":{}}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that hasNextChunk returns false after the last one and keeps returning false when when several chunks.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void hasNextChunk_whenSeveralChunks_returnsFalseAfterTheLastOneAndKeepsReturningFalse()
            throws IOException, GeometryDataException {
        final var chunks = new StringBuilder();
        for (var i = 0; i < SEVERAL_CHUNKS; i++) {
            chunks.append(i > 0 ? "," : "").append(POINTS);
        }
        final var parser = open(HEAD + "\"chunks\":[" + chunks + "],\"chunkCount\":" + SEVERAL_CHUNKS + "}", true);
        parser.readStructure();
        parser.readMaterials();

        assertEquals(SEVERAL_CHUNKS, readAll(parser).size());
        assertFalse(parser.hasNextChunk());
    }

    /**
     * Checks that hasNextChunk throws illegal state exception when when materials not read.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void hasNextChunk_whenMaterialsNotRead_throwsIllegalStateException() throws IOException, GeometryDataException {
        final var parser = open(fullDocument(), true);
        parser.readStructure();

        assertThrows(IllegalStateException.class, parser::hasNextChunk);
    }

    /**
     * Checks that readTextures throws illegal state exception when when chunks are being iterated.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readTextures_whenChunksAreBeingIterated_throwsIllegalStateException()
            throws IOException, GeometryDataException {
        final var parser = open(fullDocument(), true);
        parser.readStructure();
        parser.readMaterials();
        assertTrue(parser.hasNextChunk());
        final var handler = mock(JsonV2Parser.TextureHandler.class);

        assertThrows(IllegalStateException.class, () -> parser.readTextures(handler));
        assertThrows(IllegalStateException.class, parser::readMaterials);
    }

    /**
     * Checks that hasNextChunk throws geometry data exception when when footer is used and members follow the chunks.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void hasNextChunk_whenFooterIsUsedAndMembersFollowTheChunks_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var body = HEAD + "\"textures\":[],\"chunks\":[" + POINTS + "],\"other\":1,\"materials\":[],"
                + "\"footerOffset\":";
        final var parser = open(body + body.indexOf(MATERIALS_KEY) + "}", true);
        parser.readStructure();
        parser.readMaterials();

        assertTrue(parser.isFooterUsed());
        assertThrows(GeometryDataException.class, () -> readAll(parser));
    }

    /**
     * Checks that a scene between the chunks and the materials of a document with a footer is not read, and that the
     * document is rejected when its chunks end, because with a footer the materials must follow the chunks.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void hasNextChunk_whenFooterIsUsedAndSceneIsBeforeTheMaterials_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var body = HEAD + "\"textures\":[],\"chunks\":[" + POINTS + "],\"scene\":{},\"materials\":[],"
                + "\"footerOffset\":";
        final var parser = open(body + body.indexOf(MATERIALS_KEY) + "}", true);
        parser.readStructure();
        parser.readMaterials();

        assertTrue(parser.isFooterUsed());
        assertNull(parser.readScene());
        assertThrows(GeometryDataException.class, () -> readAll(parser));
    }

    /**
     * Checks that readChunk reads the chunks when when footer is used and the materials follow the chunks.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenFooterIsUsedAndTheMaterialsFollowTheChunks_readsTheChunks()
            throws IOException, GeometryDataException {
        final var body = HEAD + "\"textures\":[],\"chunks\":[" + POINTS + "],\"materials\":[],\"footerOffset\":";
        final var text = body + body.indexOf(MATERIALS_KEY) + "}";
        final var parser = open(text, true);
        parser.readStructure();
        parser.readMaterials();

        assertTrue(parser.isFooterUsed());
        assertEquals(1, readAll(parser).size());
    }

    /**
     * Checks that readChunk still finds them when when textures are after the materials in a footer document.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenTexturesAreAfterTheMaterialsInAFooterDocument_stillFindsThem()
            throws IOException, GeometryDataException {
        final var body = HEAD + "\"chunks\":[" + POINTS + "],\"materials\":[],\"textures\":[{\"id\":4}],"
                + "\"footerOffset\":";
        final var parser = open(body + body.indexOf(MATERIALS_KEY) + "}", true);
        parser.readStructure();
        final var handler = mock(JsonV2Parser.TextureHandler.class);

        parser.readTextures(handler);

        assertTrue(parser.isFooterUsed());
        verify(handler).onTexture(AFTER_ID, -1, -1, null, null, null);
    }

    /**
     * Checks that animation data is skipped, and not validated, when animated reading is disabled.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readChunk_whenAnimationIsDisabled_skipsAnimationData() throws Exception {
        final var parser = openChunk(SKINNED_HEAD + "\"jointIndices\":\"wrong\",\"node\":-3,\"morphTargets\":7}");

        final var result = parser.readChunk(Integer.MAX_VALUE, null);

        assertNull(result.animation());
        assertNull(result.chunk().getJointIndicesData());
        assertTrue(result.chunk().getMorphTargets().isEmpty());
    }

    /**
     * Checks a chunk in the heap whose members are in an unusual order.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readChunk_whenAnimationMembersAreInAnyOrder_readsThem() throws Exception {
        final var parser = openChunk(SKINNED_HEAD + ANIMATION_ARRAYS);
        parser.setAnimationEnabled(true);

        final var result = parser.readChunk(Integer.MAX_VALUE, null);

        assertEquals(1, result.animation().node());
        assertEquals(0, result.animation().skin());
        assertNull(result.animation().joints());
        assertSampleAnimation(result.chunk());
    }

    /**
     * Checks that a chunk without animation data has none.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readChunk_whenThereIsNoAnimationData_returnsNullAnimation() throws Exception {
        final var parser = openChunk(POINTS);
        parser.setAnimationEnabled(true);

        assertNull(parser.readChunk(Integer.MAX_VALUE, null).animation());
    }

    /**
     * Checks that a staged chunk that fits in the limit is read back with its animation data.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readChunk_whenStagedChunkFits_readsAnimationData() throws Exception {
        final var parser = openChunk(SKINNED_HEAD + ANIMATION_ARRAYS);
        parser.setAnimationEnabled(true);

        final var staging = new ChunkStaging();
        try {
            final var result = parser.readChunk(Integer.MAX_VALUE, staging);

            assertEquals(1, result.animation().node());
            assertSampleAnimation(result.chunk());
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that a staged chunk that does not fit is described with the locations of its animation arrays.
     *
     * @param base64 true to write arrays as base64.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readChunk_whenChunkDoesNotFit_describesAnimationData(final boolean base64) throws Exception {
        final var text = base64 ? "{\"influencesPerVertex\":2,\"vertexCount\":3,\"positions\":[0,0,0,1,0,0,0,1,0],"
                + "\"jointPalette\":\"" + shorts(PALETTE) + "\",\"jointIndices\":\"" + shorts(0, 1, 1, 0, 1, 0)
                + "\",\"jointWeights\":\"" + floats(WEIGHTS) + "\",\"morphTargets\":[{\"name\":\"a\","
                + "\"defaultWeight\":0.5,\"positions\":\"" + floats(POSITION_DELTAS) + "\"},{\"normals\":\""
                + floats(NORMAL_DELTAS) + "\"}]}" : SKINNED_HEAD + ANIMATION_ARRAYS;
        final var parser = openChunk(text);
        parser.setAnimationEnabled(true);

        final var staging = new ChunkStaging();
        try {
            final var result = parser.readChunk(SMALL_LIMIT, staging);

            assertNull(result.chunk());
            final var animation = result.animation();
            assertArrayEquals(PALETTE, animation.palette());
            assertEquals(INFLUENCES, animation.joints().components());
            assertEquals(INFLUENCES, animation.weights().components());
            assertEquals(INFLUENCES, animation.morphTargets().size());
            final var first = animation.morphTargets().getFirst();
            final var last = animation.morphTargets().getLast();
            assertEquals("a", first.name());
            assertEquals(DEFAULT_WEIGHT, first.defaultWeight());
            assertNull(first.normals());
            assertNull(last.name());
            assertNull(last.positions());
            staging.openFileAccess();
            assertArrayEquals(new int[]{0, 1, 1, 0, 1, 0}, staging.readInts(animation.joints().offset(),
                    animation.joints().componentSize(), animation.joints().length()));
            assertArrayEquals(WEIGHTS, staging.readFloats(animation.weights().offset(), animation.weights().length()));
            assertArrayEquals(POSITION_DELTAS,
                    staging.readFloats(first.positions().offset(), first.positions().length()));
            assertArrayEquals(NORMAL_DELTAS,
                    staging.readFloats(last.normals().offset(), last.normals().length()));
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that wrong lengths and values are rejected in chunks in the heap and in staged chunks.
     *
     * @param members members of animation data of a chunk with 3 vertices.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "\"node\":-1",
        "\"skin\":-1",
        "\"influencesPerVertex\":0",
        "\"jointIndices\":[0,0,0],\"influencesPerVertex\":1",
        "\"jointWeights\":[1,1,1],\"influencesPerVertex\":1",
        "\"influencesPerVertex\":1,\"jointIndices\":[0,0],\"jointWeights\":[1,1,1]",
        "\"jointIndices\":[0,0,0],\"jointWeights\":[1,1,1],\"influencesPerVertex\":2",
        "\"influencesPerVertex\":1,\"jointIndices\":[0,0,65536],\"jointWeights\":[1,1,1]",
        "\"influencesPerVertex\":1,\"jointIndices\":[0,0,-1],\"jointWeights\":[1,1,1]",
        "\"influencesPerVertex\":1,\"jointIndices\":\"AAA=\",\"jointWeights\":[1,1,1]",
        "\"influencesPerVertex\":1,\"jointIndices\":\"AAAA\",\"jointWeights\":[1,1,1]",
        "\"jointPalette\":[65536]",
        "\"morphTargets\":[{\"positions\":[1,2,3]}]",
        "\"morphTargets\":[{\"normals\":[1,2]}]",
        "\"morphTargets\":[{\"defaultWeight\":1e999}]",
        "\"morphTargets\":[{\"name\":\"a\",\"name\":\"b\"}]",
        "\"node\":1,\"node\":2"})
    void readChunk_whenAnimationDataIsWrong_throwsGeometryDataException(final String members) throws Exception {
        final var text = "{\"positions\":[0,0,0,1,0,0,0,1,0]," + members + "}";
        for (final var limit : new int[]{Integer.MAX_VALUE, SMALL_LIMIT}) {
            final var parser = openChunk(text);
            parser.setAnimationEnabled(true);
            final var staging = new ChunkStaging();
            try {
                assertThrows(GeometryDataException.class, () -> parser.readChunk(limit, staging));
            } finally {
                staging.close();
            }
        }
    }

    /**
     * Checks that the name of a morph target that is too long is rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readChunk_whenMorphTargetNameIsTooLong_throwsGeometryDataException() throws Exception {
        final var name = "n".repeat(BinaryV3Format.MAX_NAME_LENGTH + 1);
        final var parser = openChunk("{\"morphTargets\":[{\"name\":\"" + name + "\"}]}");
        parser.setAnimationEnabled(true);

        assertThrows(GeometryDataException.class, parser::readChunk);
    }

    /**
     * Gets a document with a texture, a chunk, a material, counts, a global box and a valid footer.
     *
     * @return text of the document.
     */
    private static String fullDocument() {
        return withFooter(fullBody());
    }

    /**
     * Gets the text of {@link #fullDocument()} with the placeholder of the footer.
     *
     * @return text of the document.
     */
    private static String fullBody() {
        return (HEAD + "\"textures\":[" + TEXTURE + "],\"chunks\":[" + CHUNK + "],\"materials\":["
                + MATERIAL + "],\"chunkCount\":1,\"materialCount\":1,\"textureCount\":1,"
                + "\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0],\"footerOffset\":" + FOOTER + "}");
    }

    /**
     * Replaces the placeholder of the footer with the byte position of the key of the materials.
     *
     * @param body text with the placeholder.
     * @return text with the position.
     */
    private static String withFooter(final String body) {
        return body.replace(FOOTER, footerValue(body));
    }

    /**
     * Gets the byte position of the key of the materials.
     *
     * @param body text of the document.
     * @return position, as text.
     */
    private static String footerValue(final String body) {
        final var prefix = body.substring(0, body.indexOf(MATERIALS_KEY));
        return Integer.toString(prefix.getBytes(StandardCharsets.UTF_8).length);
    }

    /**
     * Opens a parser over a text.
     *
     * @param text   content of the document.
     * @param mapped true to use the mapped file access, false to use the streamed one.
     * @return parser of the document.
     * @throws IOException if the file cannot be created.
     */
    private JsonV2Parser open(final String text, final boolean mapped) throws IOException {
        final var bytes = text.getBytes(StandardCharsets.UTF_8);
        final var file = Files.createTempFile(tempDir, "v2", ".json").toFile();
        Files.write(file.toPath(), bytes);
        final AbstractFileAccess fileAccess = mapped
                ? new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)
                : new FileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        return new JsonV2Parser(fileAccess, 0, bytes.length);
    }

    /**
     * Reads every chunk.
     *
     * @param parser parser whose structure and materials have been read.
     * @return the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a chunk is not valid.
     */
    private static List<DataChunk> readAll(final JsonV2Parser parser) throws IOException, GeometryDataException {
        final var result = new ArrayList<DataChunk>();
        while (parser.hasNextChunk()) {
            result.add(parser.readChunk());
        }
        return result;
    }

    /**
     * Counts the chunks of a parser whose materials have been read.
     *
     * @param parser parser whose structure and materials have been read.
     * @return number of chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a chunk is not valid.
     */
    private static int countChunks(final JsonV2Parser parser) throws IOException, GeometryDataException {
        return readAll(parser).size();
    }

    /**
     * Reads the only chunk of a document made with a chunk.
     *
     * @param chunk text of the chunk.
     * @return the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    private DataChunk singleChunk(final String chunk) throws IOException, GeometryDataException {
        final var parser = open(HEAD + "\"chunks\":[" + chunk + "],\"materials\":[],\"chunkCount\":1}", true);
        parser.readStructure();
        parser.readMaterials();
        final var chunks = readAll(parser);
        assertEquals(1, chunks.size());
        return chunks.get(0);
    }

    /**
     * Reads a chunk that uses the first material of a document.
     *
     * @param document text of the whole document, with materials.
     * @return the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    private DataChunk openChunkWithMaterial(final String document) throws IOException, GeometryDataException {
        final var text = document.substring(0, document.length() - 1) + ",\"chunks\":[{\"materialIndex\":0}]}";
        final var parser = open(text, true);
        parser.readStructure();
        parser.readMaterials();
        return readAll(parser).get(0);
    }

    /**
     * Reads a chunk that uses a material.
     *
     * @param material text of the material.
     * @return the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    private DataChunk chunkWithMaterial(final String material) throws IOException, GeometryDataException {
        final var parser = open(HEAD + "\"chunks\":[{\"materialIndex\":0}],\"materials\":[" + material + "]}",
                true);
        parser.readStructure();
        parser.readMaterials();
        return readAll(parser).get(0);
    }

    /**
     * Encodes floats as base64 of little-endian values.
     *
     * @param values values to encode.
     * @return base64 text.
     */
    private static String floats(final float... values) {
        final var buffer = ByteBuffer.allocate(values.length * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            buffer.putFloat(value);
        }
        return Base64.getEncoder().encodeToString(buffer.array());
    }

    /**
     * Encodes integers as base64 of little-endian 32-bit values.
     *
     * @param values values to encode.
     * @return base64 text.
     */
    private static String ints(final int... values) {
        final var buffer = ByteBuffer.allocate(values.length * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            buffer.putInt(value);
        }
        return Base64.getEncoder().encodeToString(buffer.array());
    }

    /**
     * Encodes integers as base64 of little-endian 16-bit values.
     *
     * @param values values to encode.
     * @return base64 text.
     */
    private static String shorts(final int... values) {
        final var buffer = ByteBuffer.allocate(values.length * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            buffer.putShort((short) value);
        }
        return Base64.getEncoder().encodeToString(buffer.array());
    }

    /**
     * Encodes integers as base64 of bytes.
     *
     * @param values values to encode, between 0 and 255.
     * @return base64 text.
     */
    private static String bytes(final int... values) {
        final var data = new byte[values.length];
        for (var i = 0; i < data.length; i++) {
            data[i] = (byte) values[i];
        }
        return Base64.getEncoder().encodeToString(data);
    }

    /**
     * Opens a parser over a document with one chunk, ready to read it.
     *
     * @param chunk text of the chunk.
     * @return the parser, at the first chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    private JsonV2Parser openChunk(final String chunk) throws IOException, GeometryDataException {
        final var parser = open(HEAD + "\"chunks\":[" + chunk + "],\"materials\":[]}", true);
        parser.readStructure();
        parser.readMaterials();
        assertTrue(parser.hasNextChunk());
        return parser;
    }

    /**
     * Checks the animation data of the sample chunk.
     *
     * @param chunk chunk that has been read.
     */
    private static void assertSampleAnimation(final DataChunk chunk) {
        assertEquals(INFLUENCES, chunk.getInfluencesPerVertex());
        assertArrayEquals(JOINTS, chunk.getJointIndicesData());
        assertArrayEquals(WEIGHTS, chunk.getJointWeightsData());
        assertArrayEquals(PALETTE, chunk.getJointPalette());
        final var targets = chunk.getMorphTargets();
        assertEquals(INFLUENCES, targets.size());
        assertEquals("a", targets.getFirst().getName());
        assertEquals(DEFAULT_WEIGHT, targets.getFirst().getDefaultWeight());
        assertArrayEquals(POSITION_DELTAS, targets.getFirst().getPositionDeltas());
        assertNull(targets.getFirst().getNormalDeltas());
        assertNull(targets.getLast().getName());
        assertNull(targets.getLast().getPositionDeltas());
        assertArrayEquals(NORMAL_DELTAS, targets.getLast().getNormalDeltas());
    }
}
