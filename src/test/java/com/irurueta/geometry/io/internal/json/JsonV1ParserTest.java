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
import com.irurueta.geometry.io.JsonWriter;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.TextureWrapMode;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link JsonV1Parser}. Documents are literal texts, in the layout that {@link JsonWriter} writes with
 * {@link JsonWriter#VERSION_1}, not written by it.
 */
class JsonV1ParserTest {

    /**
     * Document of three points.
     */
    private static final String POINTS = "{\"vertexPositions\":[0,0,0,1,0,0,0,1,0]}";

    /**
     * Document of a texture with its size.
     */
    private static final String TEXTURE = "{\"id\":3,\"width\":512,\"height\":256,\"remoteUrl\":\"http://a/b.png\","
            + "\"remoteId\":\"abc\",\"data\":\"AQID\\/A==\"}";

    /**
     * Sampling of a texture that is not the default one.
     */
    private static final String SAMPLING = "{\"scale\":[2.0,3.0],\"offset\":[0.5,0.25],"
            + "\"wrap\":[\"CLAMP_TO_EDGE\",\"MIRRORED_REPEAT\"],\"textureCoordinatesSet\":1}";

    /**
     * Material with every common property and a texture map with sampling.
     */
    private static final String MATERIAL = "{\"id\":7,\"ambientColor\":[1,2,3],\"diffuseColor\":[4,5,6],"
            + "\"specularColor\":[7,8,9],\"specularCoefficient\":0.5,\"diffuseTextureId\":3,"
            + "\"diffuseTextureSampling\":" + SAMPLING + ",\"transparency\":200,"
            + "\"illumination\":\"HIGHLIGHT_ON\",\"baseColor\":[0.1,0.2,0.3,0.4],\"metallic\":0.6,"
            + "\"roughness\":0.7,\"emissiveColor\":[0.8,0.9,1.0],\"alphaMode\":\"MASK\",\"alphaCutoff\":0.25,"
            + "\"doubleSided\":true,\"normalTextureId\":3}";

    /**
     * Document that contains a material and a texture.
     */
    private static final String WITH_MATERIAL = "{\"textures\":[" + TEXTURE + "],\"chunks\":[{\"material\":"
            + MATERIAL + "," + "\"vertexPositions\":[0,0,0]}]}";

    /**
     * Id of the texture.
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
     * Id of the bump texture of the test with a sampling that goes first.
     */
    private static final int BUMP_ID = 4;

    /**
     * Number of components of the colours of a vertex.
     */
    private static final int RGB = 3;

    /**
     * Number of components of the colours with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Distance between the elements of the diagonal of a 4x4 matrix in column-major order.
     */
    private static final int DIAGONAL_STEP = 5;

    /**
     * Id of the material.
     */
    private static final int MATERIAL_ID = 7;

    /**
     * Number of vertices of the points.
     */
    private static final int VERTICES = 3;

    /**
     * Number of values of the transform.
     */
    private static final int TRANSFORM_VALUES = 16;

    /**
     * Transparency of the material.
     */
    private static final int TRANSPARENCY = 200;

    /**
     * Tolerance to compare floats.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Number of chunks of the documents with several chunks.
     */
    private static final int SEVERAL_CHUNKS = 3;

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
     * Checks that a null file access is rejected.
     */
    @Test
    void constructor_whenNullReader_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new JsonV1Parser(null, 0, 1));
    }

    /**
     * Checks that the chunks are not scanned when the textures come first, so no footer is needed.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenTexturesComeFirst_doesNotScanTheChunks() throws IOException, GeometryDataException {
        final var text = "{\"textures\":[],\"chunks\":[" + POINTS + "]}";
        final var parser = open(text, true);

        parser.readStructure();

        assertFalse(parser.isFooterUsed());
        assertEquals(text.indexOf("\"chunks\":") + "\"chunks\":".length(), parser.getPosition());
        assertEquals(-1, parser.getChunkCount());
        assertEquals(-1, parser.getMaterialCount());
        assertEquals(-1, parser.getTextureCount());
    }

    /**
     * Checks that the bounding box that follows the chunks is read at their end, for both kinds of file accesses.
     *
     * @param mapped true to use a memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void hasNextChunk_whenLastChunkRead_readsGlobalBoundingBox(final boolean mapped)
            throws IOException, GeometryDataException {
        final var parser = open("{\"textures\":[],\"chunks\":[" + POINTS + "," + POINTS
                + "],\"minCorner\":[0,0,0],\"maxCorner\":[1,1,0]}", mapped);
        parser.readStructure();
        parser.readMaterials();

        assertNull(parser.getMinCorner());
        assertNull(parser.getMaxCorner());
        assertEquals(2, readAll(parser).size());
        assertArrayEquals(new float[]{0, 0, 0}, parser.getMinCorner());
        assertArrayEquals(new float[]{1, 1, 0}, parser.getMaxCorner());
        assertFalse(parser.hasNextChunk());
    }

    /**
     * Checks that a document where the chunks go first is read, skipping them to find the textures.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenChunksComeBeforeTextures_readsTheWholeDocument() throws IOException, GeometryDataException {
        final var text = "{\"chunks\":[{\"material\":{\"id\":1,\"normalTextureId\":3},\"vertexPositions\":[0,0,0]}],"
                + "\"minCorner\":[0,0,0],\"textures\":[" + TEXTURE + "],\"maxCorner\":[0,0,0]}";
        final var parser = open(text, true);
        parser.readStructure();
        final var handler = mock(JsonGeometryParser.TextureHandler.class);
        parser.readTextures(handler);
        parser.readMaterials();

        final var chunks = readAll(parser);

        assertEquals(1, chunks.size());
        assertEquals(TEXTURE_WIDTH, chunks.getFirst().getMaterial().getNormalTextureMap().getWidth());
        assertArrayEquals(new float[]{0, 0, 0}, parser.getMaxCorner());
    }

    /**
     * Checks that documents that cannot be read are rejected.
     *
     * @param text content of the document.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"textures\":[]}",
            "{}",
            "[]",
            "{\"textures\":[],\"textures\":[],\"chunks\":[]}",
            "{\"textures\":[],\"chunks\":[],\"chunks\":[]}",
            "{\"textures\":[],\"chunks\":[],\"minCorner\":[0,0]}",
            "{\"textures\":[],\"chunks\":[] x}",
            "{\"chunks\":[],\"textures\":[],"
    })
    void readStructure_whenDocumentIsNotValid_throwsGeometryDataException(final String text) throws IOException {
        final var parser = open(text, true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readTextures(mock(JsonGeometryParser.TextureHandler.class));
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that the end of the document is validated after the last chunk: repeated keys and trailing content.
     *
     * @param text content of the document.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"textures\":[],\"chunks\":[],\"chunks\":[]}",
            "{\"textures\":[],\"chunks\":[],\"minCorner\":[0,0,0],\"minCorner\":[0,0,0]}",
            "{\"textures\":[],\"chunks\":[],\"textures\":[]}",
            "{\"textures\":[],\"chunks\":[],\"maxCorner\":[0,0,0]} 1"
    })
    void hasNextChunk_whenEndOfDocumentIsNotValid_throwsGeometryDataException(final String text) throws IOException {
        final var parser = open(text, true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that unknown keys and white space are accepted.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenUnknownKeysAndWhiteSpace_readsTheChunk() throws IOException, GeometryDataException {
        final var text = " {\n \"x\" : {\"a\":[1]} , \"textures\" : [ ] , \"chunks\" : [ { \"unknown\" : null , "
                + "\"vertexPositions\" : [ 0 , 0 , 0 ] , \"positions\" : [1,2,3] , \"vertexCount\" : 7 } ] ,"
                + " \"y\" : 1 }\n";
        final var parser = open(text, false);
        parser.readStructure();
        parser.readMaterials();

        final var chunks = readAll(parser);

        assertEquals(1, chunks.size());
        assertArrayEquals(new float[]{0, 0, 0}, chunks.getFirst().getVerticesCoordinatesData());
    }

    /**
     * Checks that the texture table is read as in version 2.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readTextures_whenTextureHasEverything_givesItsDataAndImage() throws IOException, GeometryDataException {
        final var parser = open(WITH_MATERIAL, true);
        parser.readStructure();
        final var handler = mock(JsonGeometryParser.TextureHandler.class);
        final var image = new ByteArrayOutputStream();
        doAnswer(invocation -> {
            final JsonGeometryParser.ImageSource source = invocation.getArgument(5);
            source.copyTo((block, length) -> image.write(block, 0, length));
            return null;
        }).when(handler).onTexture(anyInt(), anyInt(), anyInt(), any(), any(), any());

        parser.readTextures(handler);

        verify(handler).onTexture(eq(TEXTURE_ID), eq(TEXTURE_WIDTH), eq(TEXTURE_HEIGHT), eq("http://a/b.png"),
                eq("abc"), any());
        assertArrayEquals(new byte[]{1, 2, 3, (byte) 0xFC}, image.toByteArray());
    }

    /**
     * Checks that a negative size of a texture is read as unknown, because version 1 writes -1.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readTextures_whenSizeIsNegative_readsItAsUnknown() throws IOException, GeometryDataException {
        final var parser = open("{\"textures\":[{\"id\":1,\"width\":-5,\"height\":-1}],\"chunks\":[]}", true);
        parser.readStructure();
        final var handler = mock(JsonGeometryParser.TextureHandler.class);

        parser.readTextures(handler);

        verify(handler).onTexture(eq(1), eq(-1), eq(-1), isNull(), isNull(), isNull());
    }

    /**
     * Checks that a document without textures has no textures to read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readTextures_whenNoTexturesMember_readsNothing() throws IOException, GeometryDataException {
        final var parser = open("{\"chunks\":[" + POINTS + "]}", true);
        parser.readStructure();
        final var handler = mock(JsonGeometryParser.TextureHandler.class);

        parser.readTextures(handler);
        parser.readMaterials();

        verify(handler, never()).onTexture(anyInt(), anyInt(), anyInt(), any(), any(), any());
        assertEquals(1, readAll(parser).size());
    }

    /**
     * Checks every property of the material of a chunk, and the size of the textures taken from the table.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenChunkHasMaterial_readsEveryPropertyAndTextureSizes() throws IOException, GeometryDataException {
        final var material = readFirst(WITH_MATERIAL, true).getMaterial();

        assertEquals(MATERIAL_ID, material.getId());
        assertArrayEquals(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9}, new short[]{material.getAmbientRedColor(),
                material.getAmbientGreenColor(), material.getAmbientBlueColor(), material.getDiffuseRedColor(),
                material.getDiffuseGreenColor(), material.getDiffuseBlueColor(), material.getSpecularRedColor(),
                material.getSpecularGreenColor(), material.getSpecularBlueColor()});
        assertEquals(TRANSPARENCY, material.getTransparency());
        assertEquals(Illumination.HIGHLIGHT_ON, material.getIllumination());
        assertArrayEquals(new float[]{0.5f, 0.1f, 0.4f, 0.6f, 0.7f, 0.8f, 0.25f}, new float[]{
                material.getSpecularCoefficient(), material.getBaseColorRed(), material.getBaseColorAlpha(),
                material.getMetallicFactor(), material.getRoughnessFactor(), material.getEmissiveColorRed(),
                material.getAlphaCutoff()}, DELTA);
        assertEquals(AlphaMode.MASK, material.getAlphaMode());
        assertTrue(material.isDoubleSided());

        final var diffuse = material.getDiffuseTextureMap();
        assertEquals(TEXTURE_ID, diffuse.getId());
        assertEquals(TEXTURE_WIDTH, diffuse.getWidth());
        assertEquals(TEXTURE_HEIGHT, diffuse.getHeight());
        assertArrayEquals(new float[]{2.0f, 3.0f, 0.5f, 0.25f}, new float[]{diffuse.getScaleU(),
                diffuse.getScaleV(), diffuse.getOffsetU(), diffuse.getOffsetV()}, DELTA);
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, diffuse.getWrapModeU());
        assertEquals(TextureWrapMode.MIRRORED_REPEAT, diffuse.getWrapModeV());
        assertEquals(1, diffuse.getTextureCoordinatesSet());

        final var normal = material.getNormalTextureMap();
        assertEquals(TEXTURE_ID, normal.getId());
        assertEquals(TEXTURE_WIDTH, normal.getWidth());
        assertTrue(normal.isSamplingDefault());
    }

    /**
     * Checks that each map of a material is read, with its id and no size when the texture is not in the table.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenEveryMapHasTexture_setsEveryMap() throws IOException, GeometryDataException {
        final var text = "{\"textures\":[],\"chunks\":[{\"material\":{\"id\":1,\"ambientTextureId\":1,"
                + "\"diffuseTextureId\":2,\"specularTextureId\":3,\"alphaTextureId\":4,\"bumpTextureId\":5,"
                + "\"baseColorTextureId\":6,\"metallicTextureId\":7,\"roughnessTextureId\":8,"
                + "\"emissiveTextureId\":9,\"normalTextureId\":10,\"occlusionTextureId\":11}}]}";

        final var material = readFirst(text, true).getMaterial();

        assertArrayEquals(new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11}, new int[]{
                material.getAmbientTextureMap().getId(), material.getDiffuseTextureMap().getId(),
                material.getSpecularTextureMap().getId(), material.getAlphaTextureMap().getId(),
                material.getBumpTextureMap().getId(), material.getBaseColorTextureMap().getId(),
                material.getMetallicTextureMap().getId(), material.getRoughnessTextureMap().getId(),
                material.getEmissiveTextureMap().getId(), material.getNormalTextureMap().getId(),
                material.getOcclusionTextureMap().getId()});
        assertEquals(-1, material.getOcclusionTextureMap().getWidth());
        assertEquals(-1, material.getOcclusionTextureMap().getHeight());
    }

    /**
     * Checks that the sampling can go before the id of the texture, and that other members are skipped.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenSamplingGoesBeforeIdAndHasOtherMembers_readsTheTexture()
            throws IOException, GeometryDataException {
        final var text = "{\"textures\":[],\"chunks\":[{\"material\":{\"bumpTextureSampling\":{\"id\":99,"
                + "\"width\":1,\"extra\":[1],\"scale\":[2,2]},\"unknown\":1,\"fooTextureId\":5,"
                + "\"TextureId\":6,\"bumpTextureId\":4,\"fooTextureSampling\":{}}}]}";

        final var bump = readFirst(text, true).getMaterial().getBumpTextureMap();

        assertEquals(BUMP_ID, bump.getId());
        assertEquals(-1, bump.getWidth());
        assertEquals(2.0f, bump.getScaleU(), DELTA);
    }

    /**
     * Checks that a chunk without a material has none, and that chunks do not share materials.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenSeveralChunks_eachOneHasItsOwnMaterial() throws IOException, GeometryDataException {
        final var chunk = "{\"material\":{\"id\":1,\"diffuseColor\":[1,2,3]},\"vertexPositions\":[0,0,0]}";
        final var parser = open("{\"textures\":[],\"chunks\":[" + chunk + "," + chunk + "," + POINTS + "]}", true);
        parser.readStructure();
        parser.readMaterials();

        final var chunks = readAll(parser);

        assertEquals(SEVERAL_CHUNKS, chunks.size());
        assertNotNull(chunks.get(0).getMaterial());
        assertNotNull(chunks.get(1).getMaterial());
        assertNotSame(chunks.get(0).getMaterial(), chunks.get(1).getMaterial());
        assertNull(chunks.get(2).getMaterial());
    }

    /**
     * Checks that materials that are not valid are rejected.
     *
     * @param material text of the material.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"id\":1,\"id\":2}",
            "{\"diffuseTextureId\":1,\"diffuseTextureId\":2}",
            "{\"diffuseTextureSampling\":{},\"diffuseTextureSampling\":{}}",
            "{\"diffuseTextureSampling\":{\"scale\":[1,1]}}",
            "{\"diffuseTextureId\":1,\"diffuseTextureSampling\":{\"textureCoordinatesSet\":2}}",
            "{\"diffuseTextureId\":1,\"diffuseTextureSampling\":{\"scale\":[1]}}",
            "{\"diffuseTextureId\":1,\"diffuseTextureSampling\":{\"scale\":[1,1],\"scale\":[1,1]}}",
            "{\"diffuseTextureId\":1,\"diffuseTextureSampling\":{\"wrap\":[\"REPEAT\"]}}",
            "{\"diffuseTextureId\":1,\"diffuseTextureSampling\":{\"wrap\":[\"REPEAT\",\"NONE\"]}}",
            "{\"diffuseTextureId\":\"1\"}",
            "{\"diffuseColor\":[1,2]}",
            "{\"diffuseColor\":[1,2,1.5]}",
            "{\"transparency\":256}",
            "{\"illumination\":\"NONE\"}",
            "{\"alphaMode\":1}"
    })
    void readChunk_whenMaterialIsNotValid_throwsGeometryDataException(final String material) throws IOException {
        final var parser = open("{\"textures\":[],\"chunks\":[{\"material\":" + material + "}]}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks every key of a chunk of version 1.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenChunkHasEveryKey_readsEveryKey() throws IOException, GeometryDataException {
        final var text = "{\"textures\":[],\"chunks\":[{\"indices\":[0,1,2],\"vertexNormals\":[0,0,1,0,0,1,0,0,1],"
                + "\"vertexPositions\":[0,0,0,1,0,0,0,1,0],\"vertexTextureCoords\":[0,0,1,0,0,1],"
                + "\"minCorner\":[0,0,0],\"maxCorner\":[1,1,0],\"vertexColors\":[10,20,30,40,50,60,70,80,90],"
                + "\"colorComponents\":3,\"name\":\"roof\",\"primitiveType\":\"TRIANGLES\","
                + "\"vertexTextureCoords2\":[1,1,0,0,1,0],\"attributes\":[{\"name\":\"w\",\"components\":1,"
                + "\"values\":[1.5,2.5,3.5]}],\"transform\":" + identity() + "}]}";

        final var chunk = readFirst(text, true);

        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1}, chunk.getNormalsData());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunk.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1}, chunk.getTextureCoordinatesData());
        assertArrayEquals(new short[]{10, 20, 30, 40, 50, 60, 70, 80, 90}, chunk.getColorData());
        assertEquals(RGB, chunk.getColorComponents());
        assertEquals("roof", chunk.getName());
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
        assertArrayEquals(new float[]{1, 1, 0, 0, 1, 0}, chunk.getSecondTextureCoordinatesData());
        assertEquals(1, chunk.getVertexAttributes().size());
        assertEquals("w", chunk.getVertexAttributes().getFirst().getName());
        assertArrayEquals(new float[]{1.5f, 2.5f, 3.5f}, chunk.getVertexAttributes().getFirst().getValues());
        assertTrue(chunk.isTransformAvailable());
        assertEquals(0.0f, chunk.getMinX());
        assertEquals(1.0f, chunk.getMaxX());
        assertEquals(1.0f, chunk.getMaxY());
    }

    /**
     * Checks that float colours with their number of components, written after them, are read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenFloatColors_readsThemWithTheirComponents() throws IOException, GeometryDataException {
        final var text = "{\"textures\":[],\"chunks\":[{\"vertexPositions\":[0,0,0,1,0,0],"
                + "\"vertexFloatColors\":[0.5,0.25,0.125,1,0,0.75,0.5,0.25],\"colorComponents\":4}]}";

        final var chunk = readFirst(text, true);

        assertEquals(RGBA, chunk.getColorComponents());
        assertArrayEquals(new float[]{0.5f, 0.25f, 0.125f, 1, 0, 0.75f, 0.5f, 0.25f}, chunk.getFloatColorData());
    }

    /**
     * Checks that the type of the primitives is deduced when it is not written.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readChunk_whenNoPrimitiveType_deducesIt() throws IOException, GeometryDataException {
        assertEquals(PrimitiveType.POINTS, readFirst("{\"textures\":[],\"chunks\":[" + POINTS + "]}", true)
                .getPrimitiveType());
        assertEquals(PrimitiveType.TRIANGLES, readFirst("{\"textures\":[],\"chunks\":[{\"indices\":[0,1,2],"
                + "\"vertexPositions\":[0,0,0,1,0,0,0,1,0]}]}", true).getPrimitiveType());
        assertEquals(VERTICES * 3, readFirst("{\"textures\":[],\"chunks\":[" + POINTS + "]}", true)
                .getVerticesCoordinatesData().length);
    }

    /**
     * Checks that chunks that are not valid are rejected, including base64 arrays and keys that only exist in
     * version 2.
     *
     * @param chunk text of the chunk.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"vertexPositions\":[0,0]}",
            "{\"vertexPositions\":\"AAAAAAAAAAAAAAAA\"}",
            "{\"vertexPositions\":[0,0,0],\"vertexPositions\":[0,0,0]}",
            "{\"vertexPositions\":[0,0,0],\"vertexColors\":\"AAAA\",\"colorComponents\":3}",
            "{\"vertexPositions\":[0,0,0],\"indices\":\"AAAA\"}",
            "{\"vertexPositions\":[0,0,0],\"indices\":[0,1,2]}",
            "{\"vertexPositions\":[0,0,0],\"vertexColors\":[1,2,3],\"colorComponents\":5}",
            "{\"vertexPositions\":[0,0,0],\"primitiveType\":\"QUADS\"}",
            "{\"vertexPositions\":[0,0,0],\"transform\":[1,2]}",
            "{\"vertexPositions\":[0,0,0],\"material\":1}",
            "{\"vertexPositions\":[0,0,0],\"attributes\":[{\"name\":\"w\",\"components\":1,\"values\":[1,2]}]}"
    })
    void readChunk_whenChunkIsNotValid_throwsGeometryDataException(final String chunk) throws IOException {
        final var parser = open("{\"textures\":[],\"chunks\":[" + chunk + "]}", true);

        assertThrows(GeometryDataException.class, () -> {
            parser.readStructure();
            parser.readMaterials();
            readAll(parser);
        });
    }

    /**
     * Checks that the chunks cannot be read before the structure and the materials.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void hasNextChunk_whenStructureOrMaterialsNotRead_throwsIllegalStateException() throws IOException {
        final var parser = open("{\"textures\":[],\"chunks\":[" + POINTS + "]}", true);

        assertThrows(IllegalStateException.class, parser::hasNextChunk);
        assertThrows(IllegalStateException.class,
                () -> parser.readTextures(mock(JsonGeometryParser.TextureHandler.class)));
        assertThrows(IllegalStateException.class, parser::readMaterials);
    }

    /**
     * Checks that the materials of a version 1 document are always empty and that the parser can read again a
     * document after reading its structure twice.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is rejected unexpectedly.
     */
    @Test
    void readStructure_whenCalledTwice_readsTheDocumentAgain() throws IOException, GeometryDataException {
        final var parser = open(WITH_MATERIAL, true);
        parser.readStructure();
        parser.readStructure();
        parser.readTextures(mock(JsonGeometryParser.TextureHandler.class));
        parser.readMaterials();

        final var chunks = readAll(parser);

        assertEquals(1, chunks.size());
        assertEquals(TEXTURE_WIDTH, chunks.getFirst().getMaterial().getDiffuseTextureMap().getWidth());
        assertEquals(-1, parser.getMaterialCount());
        assertNull(parser.getMinCorner());
    }

    /**
     * Checks that the version of a document that starts like version 1 is found from its members.
     *
     * @param text     document.
     * @param expected true if the document has version 2.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{\"textures\":[],\"chunks\":[{\"indices\":[0],\"positions\":[1,2,3]}]}|true",
            "{\"textures\":[],\"chunks\":[{\"indices\":[0],\"vertexPositions\":[1,2,3]}]}|false",
            "{\"textures\":[],\"chunks\":[{}],\"a\":1,\"format\":\"irurueta-geometry-io\"}|true",
            "{\"textures\":[],\"chunks\":[],\"a\":1,\"format\":\"other\"}|false",
            "{\"textures\":[],\"format\":2,\"chunks\":[]}|false",
            "{\"textures\":[],\"format\":\"irurueta-geometry-io\",\"chunks\":[]}|true",
            "{\"textures\":[],\"chunks\":[]}|false",
            "{\"textures\":[],\"chunks\":[{\"indices\":[}|false"
    })
    void isVersion2_whenDocumentStartsLikeVersion1_dependsOnMembers(final String text, final boolean expected)
            throws Exception {
        final var parser = open(text, true);

        parser.readStructure();

        assertEquals(expected, parser.isVersion2());
    }

    /**
     * Checks that the colours of a material out of 0 to 255, which previous releases could write, are limited.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readChunk_whenMaterialColorIsOutOfRange_limitsIt() throws Exception {
        final var material = readFirst("{\"textures\":[],\"chunks\":[{\"material\":{\"id\":0,"
                + "\"specularColor\":[382,-5,1]}}]}", true).getMaterial();

        assertEquals(JsonText.MAX_UNSIGNED_BYTE, material.getSpecularRedColor());
        assertEquals(0, material.getSpecularGreenColor());
        assertEquals(1, material.getSpecularBlueColor());
    }

    /**
     * Checks that the members of animation data of version 2 are ignored in version 1.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readChunk_whenAnimationMembersInVersion1_ignoresThem() throws Exception {
        final var parser = open("{\"version\":1,\"chunks\":[{\"coords\":[0,0,0],\"node\":1,\"skin\":0,"
                + "\"jointIndices\":[0],\"morphTargets\":[]}]}", true);
        parser.setAnimationEnabled(true);
        parser.readStructure();
        parser.readTextures(mock(JsonGeometryParser.TextureHandler.class));
        parser.readMaterials();
        assertTrue(parser.hasNextChunk());

        final var result = parser.readChunk(Integer.MAX_VALUE, null);

        assertNull(result.animation());
        assertNull(result.chunk().getJointIndicesData());
    }

    /**
     * Identity transform in column-major order.
     *
     * @return text of the transform.
     */
    private static String identity() {
        final var values = new String[TRANSFORM_VALUES];
        for (var i = 0; i < TRANSFORM_VALUES; i++) {
            values[i] = i % DIAGONAL_STEP == 0 ? "1.0" : "0.0";
        }
        return "[" + String.join(",", values) + "]";
    }

    /**
     * Opens a parser over a text.
     *
     * @param text   content of the document.
     * @param mapped true to use a memory mapped file access.
     * @return parser of the document.
     * @throws IOException if the file cannot be created.
     */
    private JsonV1Parser open(final String text, final boolean mapped) throws IOException {
        final var bytes = text.getBytes(StandardCharsets.UTF_8);
        final var file = Files.createTempFile(tempDir, "v1", ".json").toFile();
        Files.write(file.toPath(), bytes);
        final AbstractFileAccess fileAccess = mapped
                ? new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)
                : new FileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        return new JsonV1Parser(fileAccess, 0, bytes.length);
    }

    /**
     * Reads every chunk.
     *
     * @param parser parser whose structure and materials have been read.
     * @return the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a chunk is not valid.
     */
    private static List<DataChunk> readAll(final JsonV1Parser parser) throws IOException, GeometryDataException {
        final var result = new ArrayList<DataChunk>();
        while (parser.hasNextChunk()) {
            result.add(parser.readChunk());
        }
        return result;
    }

    /**
     * Reads the first chunk of a document, after reading its textures and materials.
     *
     * @param text   content of the document.
     * @param mapped true to use a memory mapped file access.
     * @return the first chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    private DataChunk readFirst(final String text, final boolean mapped) throws IOException, GeometryDataException {
        final var parser = open(text, mapped);
        parser.readStructure();
        parser.readTextures(mock(JsonGeometryParser.TextureHandler.class));
        parser.readMaterials();
        final var chunks = readAll(parser);
        assertEquals(1, chunks.size());
        return chunks.getFirst();
    }
}
