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

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Illumination;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.SceneSamples;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link JsonV2Writer}.
 */
class JsonV2WriterTest {

    /**
     * Seed of the random generator.
     */
    private static final long SEED = 20260101L;

    /**
     * Start of every document.
     */
    private static final String HEADER = "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"textures\":[";

    /**
     * Separator between the textures and the chunks.
     */
    private static final String CHUNKS_OPEN = "],\"chunks\":[";

    /**
     * Number of vertices that still fit 16-bit indices.
     */
    private static final int MAX_16_BIT_VERTICES = 65535;

    /**
     * Number of vertices that need 32-bit indices.
     */
    private static final int MIN_32_BIT_VERTICES = 65536;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Id of the textures of the tests.
     */
    private static final int TEXTURE_ID = 3;

    /**
     * Width of the textures of the tests.
     */
    private static final int TEXTURE_WIDTH = 512;

    /**
     * Height of the textures of the tests.
     */
    private static final int TEXTURE_HEIGHT = 256;

    /**
     * Id of the materials of the tests.
     */
    private static final int MATERIAL_ID = 7;

    /**
     * Size of an image bigger than the encoding block.
     */
    private static final int LARGE_IMAGE_SIZE = 50001;

    /**
     * Size of a small image.
     */
    private static final int SMALL_IMAGE_SIZE = 10;

    /**
     * Length declared by an image that is shorter than it says.
     */
    private static final long WRONG_IMAGE_LENGTH = 100L;

    /**
     * Number of values of a transform.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Value of an element of the translation of the transform.
     */
    private static final double TRANSLATION = 2.0;

    /**
     * Ambient colour of the full material.
     */
    private static final short[] AMBIENT_COLOR = {1, 2, 3};

    /**
     * Diffuse colour of the full material.
     */
    private static final short[] DIFFUSE_COLOR = {4, 5, 6};

    /**
     * Specular colour of the full material.
     */
    private static final short[] SPECULAR_COLOR = {7, 8, 9};

    /**
     * Diffuse colour of the simple material.
     */
    private static final short[] SIMPLE_COLOR = {10, 20, 30};

    /**
     * Base colour, also used as emissive colour.
     */
    private static final float[] BASE_COLOR = {0.1f, 0.2f, 0.3f, 0.4f};

    /**
     * Index of the fourth value of an array.
     */
    private static final int THIRD_INDEX = 3;

    /**
     * Value used for several factors.
     */
    private static final float HALF = 0.5f;

    /**
     * Scale used in the sampling of a texture.
     */
    private static final float TRANSLATION_FLOAT = 2.0f;

    /**
     * Transparency of a fully opaque material.
     */
    private static final short OPAQUE = 255;

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR_VALUE = 255;

    /**
     * Number of components of colours with alpha.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Maximum z of a chunk that extends the global box.
     */
    private static final float OTHER_MAX_Z = 5.0f;

    /**
     * Number of chunks of the sample scene.
     */
    private static final int SAMPLE_CHUNKS = 6;

    /**
     * Joint that does not fit in 16 bits.
     */
    private static final int HUGE_JOINT = 65536;

    /**
     * Members of animation data that a chunk can have.
     */
    private static final String[] ANIMATION_MEMBERS = {"\"node\":", "\"skin\":", "\"influencesPerVertex\":",
            "\"jointPalette\":", "\"jointIndices\":", "\"jointWeights\":", "\"morphTargets\":"};

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Output of the writer.
     */
    private ByteArrayOutputStream output;

    /**
     * Writer under test, with numbers.
     */
    private JsonV2Writer writer;

    /**
     * Creates the writer.
     */
    @BeforeEach
    void setUp() {
        output = new ByteArrayOutputStream();
        writer = new JsonV2Writer(output, false);
    }

    /**
     * Checks the document of an empty mesh.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void finish_whenNothingWritten_writesEmptyDocument() throws IOException {
        writer.finish();

        assertEquals(document("", "", "", 0, 0, 0, ""), text());
    }

    /**
     * Checks that beginning the textures and chunks explicitly gives the same document.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void beginChunks_whenTexturesBegan_writesEmptyDocument() throws IOException {
        writer.beginTextures();
        writer.beginChunks();
        writer.finish();

        assertEquals(document("", "", "", 0, 0, 0, ""), text());
    }

    /**
     * Checks that {@code footerOffset} is the byte position of the key of the materials, also with non-ASCII text
     * before it.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void finish_whenNonAsciiName_footerOffsetIsTheBytePositionOfMaterials() throws IOException, GeometryDataException {
        final var chunk = triangle();
        chunk.setName("caf\u00e9 \"\u65e5\u672c\" \\ \n");
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        final var latin = new String(output.toByteArray(), StandardCharsets.ISO_8859_1);
        final var expectedOffset = latin.indexOf("\"materials\"");
        final var offsetText = "\"footerOffset\":" + expectedOffset + "}";
        assertTrue(latin.endsWith(offsetText));
        assertTrue(text().contains("\"name\":\"caf\u00e9 \\\"\u65e5\u672c\\\" \\\\ \\n\""));
    }

    /**
     * Checks the exact text of a triangle written with numbers.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenTriangleWithNumbers_writesExactText() throws IOException, GeometryDataException {
        writer.beginChunks();
        writer.writeChunk(triangle());
        writer.finish();

        final var chunk = "{\"primitiveType\":\"TRIANGLES\",\"vertexCount\":3,\"indexCount\":3,"
                + "\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0],\"indices\":[0,1,2],"
                + "\"positions\":[0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0,0.0]}";
        assertEquals(document("", chunk, "", 1, 0, 0, ",\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0]"),
                text());
    }

    /**
     * Checks the exact text of a triangle written as base64.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenTriangleWithBase64_writesExactText() throws IOException, GeometryDataException {
        writer = new JsonV2Writer(output, true);
        final var chunk = triangle();
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        final var expectedChunk = "{\"primitiveType\":\"TRIANGLES\",\"vertexCount\":3,\"indexCount\":3,"
                + "\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0],\"indexComponentType\":5123,"
                + "\"indices\":\"" + base64Shorts(0, 1, 2) + "\",\"positions\":\""
                + base64Floats(chunk.getVerticesCoordinatesData()) + "\"}";
        assertEquals(document("", expectedChunk, "", 1, 0, 0,
                ",\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0]"), text());
    }

    /**
     * Checks that non-finite values are written as null with numbers.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenNonFiniteValuesWithNumbers_writesNull() throws IOException, GeometryDataException {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY});
        chunk.setMinX(0.0f);
        chunk.setMinY(0.0f);
        chunk.setMinZ(0.0f);
        chunk.setMaxX(1.0f);
        chunk.setMaxY(1.0f);
        chunk.setMaxZ(1.0f);
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        assertTrue(text().contains("\"positions\":[null,null,null]"));
    }

    /**
     * Checks that non-finite values are kept exactly with base64.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenNonFiniteValuesWithBase64_keepsThem() throws IOException, GeometryDataException {
        writer = new JsonV2Writer(output, true);
        final var values = new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(values);
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        assertTrue(text().contains("\"positions\":\"" + base64Floats(values) + "\""));
    }

    /**
     * Checks that 65535 vertices use 16-bit indices in base64.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenMaximumVerticesOf16BitIndices_uses16BitIndices() throws IOException, GeometryDataException {
        writer = new JsonV2Writer(output, true);
        writer.beginChunks();
        writer.writeChunk(chunkWithVertices(MAX_16_BIT_VERTICES));
        writer.finish();

        final var text = text();
        assertTrue(text.contains("\"indexComponentType\":5123,"));
        assertTrue(text.contains("\"indices\":\"" + base64Shorts(0, 1, MAX_16_BIT_VERTICES - 1) + "\""));
    }

    /**
     * Checks that 65536 vertices use 32-bit indices in base64.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenOneMoreVertexThan16BitIndices_uses32BitIndices() throws IOException, GeometryDataException {
        writer = new JsonV2Writer(output, true);
        writer.beginChunks();
        writer.writeChunk(chunkWithVertices(MIN_32_BIT_VERTICES));
        writer.finish();

        final var text = text();
        assertTrue(text.contains("\"indexComponentType\":5125,"));
        assertTrue(text.contains("\"indices\":\"" + base64Ints(0, 1, MIN_32_BIT_VERTICES - 1) + "\""));
    }

    /**
     * Checks that arrays bigger than a block of base64 are encoded exactly as a whole.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenLargeArraysWithBase64_equalsEncodingOfWholeArrays() throws IOException, GeometryDataException {
        writer = new JsonV2Writer(output, true);
        final var random = new Random(SEED);
        final var vertices = MIN_32_BIT_VERTICES;
        final var coords = new float[vertices * XYZ];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = random.nextFloat();
        }
        final var colors = new short[vertices * XYZ];
        for (var i = 0; i < colors.length; i++) {
            colors[i] = (short) random.nextInt(MAX_COLOR_VALUE + 1);
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords);
        chunk.setColorData(colors);
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        final var colorBytes = new byte[colors.length];
        for (var i = 0; i < colors.length; i++) {
            colorBytes[i] = (byte) colors[i];
        }
        final var text = text();
        assertTrue(text.contains("\"positions\":\"" + base64Floats(coords) + "\""));
        assertTrue(text.contains("\"colorComponents\":3,\"colors\":\""
                + Base64.getEncoder().encodeToString(colorBytes) + "\""));
    }

    /**
     * Checks the exact text of a chunk with every field and numbers.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenEveryFieldWithNumbers_writesExactText() throws IOException, GeometryDataException {
        final var chunk = fullChunk();
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        final var expectedChunk = "{\"primitiveType\":\"LINES\",\"name\":\"roof\",\"vertexCount\":2,"
                + "\"indexCount\":2,\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,1.0],"
                + "\"transform\":" + transformText(chunk) + ","
                + "\"indices\":[0,1],\"positions\":[0.0,0.0,0.0,1.0,1.0,1.0],\"normals\":[0.0,0.0,1.0,0.0,0.0,1.0],"
                + "\"textureCoords\":[0.0,0.0,1.0,1.0],\"colorComponents\":3,\"colors\":[1,2,3,4,5,6],"
                + "\"textureCoords2\":[0.5,0.5,0.25,0.25],\"floatColors\":[0.1,0.2,0.3,0.4,0.5,0.6],"
                + "\"attributes\":[{\"name\":\"confidence\",\"componentType\":5126,\"components\":1,"
                + "\"values\":[0.5,null]}]}";
        assertEquals(document("", expectedChunk, "", 1, 0, 0,
                ",\"minCorner\":[2.0,0.0,0.0],\"maxCorner\":[3.0,1.0,1.0]"), text());
    }

    /**
     * Checks the text of a chunk with every field and base64.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenEveryFieldWithBase64_writesBase64OfEveryArray() throws IOException, GeometryDataException {
        writer = new JsonV2Writer(output, true);
        final var chunk = fullChunk();
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        final var text = text();
        assertTrue(text.contains("\"indexComponentType\":5123,\"indices\":\"" + base64Shorts(0, 1) + "\""));
        assertTrue(text.contains("\"normals\":\"" + base64Floats(chunk.getNormalsData()) + "\""));
        assertTrue(text.contains("\"textureCoords\":\"" + base64Floats(chunk.getTextureCoordinatesData()) + "\""));
        assertTrue(text.contains("\"colorComponents\":3,\"colors\":\"AQIDBAUG\""));
        assertTrue(text.contains("\"textureCoords2\":\"" + base64Floats(chunk.getSecondTextureCoordinatesData())
                + "\""));
        assertTrue(text.contains("\"floatColors\":\"" + base64Floats(chunk.getFloatColorData()) + "\""));
        assertTrue(text.contains("\"componentType\":5126,\"components\":1,\"values\":\""
                + base64Floats(HALF, Float.NaN) + "\""));
        assertTrue(text.contains("\"transform\":" + transformText(chunk) + ","));
    }

    /**
     * Checks that colour components are written before float colours when there are no byte colours.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenOnlyFloatColors_writesColorComponentsBeforeThem() throws IOException, GeometryDataException {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        chunk.setColorComponents(RGBA_COMPONENTS);
        chunk.setFloatColorData(new float[]{0.25f, 0.5f, 0.75f, 1.0f});
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        assertTrue(text().contains("\"colorComponents\":4,\"floatColors\":[0.25,0.5,0.75,1.0]}"));
    }

    /**
     * Checks that points are derived without indices and that the explicit type wins.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenPrimitiveTypeNotAvailable_derivesItFromIndices() throws IOException, GeometryDataException {
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        writer.beginChunks();
        writer.writeChunk(points);
        writer.writeChunk(triangle());
        final var explicit = new DataChunk();
        explicit.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        explicit.setPrimitiveType(PrimitiveType.POINTS);
        writer.writeChunk(explicit);
        writer.finish();

        final var text = text();
        assertTrue(text.contains("{\"primitiveType\":\"POINTS\",\"vertexCount\":1,\"minCorner\""));
        assertTrue(text.contains(",{\"primitiveType\":\"TRIANGLES\","));
        assertTrue(text.contains("],\"chunkCount\":3,"));
    }

    /**
     * Checks that a chunk without vertices has no corners and does not give corners to the document.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenNoVertices_writesNoCorners() throws IOException, GeometryDataException {
        writer.beginChunks();
        writer.writeChunk(new DataChunk());
        writer.finish();

        assertEquals(document("", "{\"primitiveType\":\"POINTS\",\"vertexCount\":0}", "", 1, 0, 0, ""), text());
    }

    /**
     * Checks that the global bounding box covers every chunk.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void finish_whenSeveralChunks_writesGlobalBoundingBox() throws IOException, GeometryDataException {
        final var other = triangle();
        other.setMinX(-1.0f);
        other.setMaxZ(OTHER_MAX_Z);
        writer.beginChunks();
        writer.writeChunk(triangle());
        writer.writeChunk(other);
        writer.finish();

        assertTrue(text().contains(",\"minCorner\":[-1.0,0.0,0.0],\"maxCorner\":[1.0,1.0,5.0],\"footerOffset\":"));
    }

    /**
     * Checks that a material shared by chunks is stored once.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenMaterialSharedByChunks_storesItOnce() throws IOException, GeometryDataException {
        final var first = triangle();
        first.setMaterial(simpleMaterial());
        final var second = triangle();
        second.setMaterial(simpleMaterial());
        writer.beginChunks();
        writer.writeChunk(first);
        writer.writeChunk(second);
        writer.finish();

        final var text = text();
        assertTrue(text.contains("\"materials\":[{\"id\":7,\"diffuseColor\":[10,20,30]}],\"chunkCount\":2,"
                + "\"materialCount\":1,"));
        assertEquals(2, count(text, "\"materialIndex\":0"));
    }

    /**
     * Checks that a material that differs only in the size of a texture is stored twice.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenMaterialsDifferInTextureSize_storesBoth() throws IOException, GeometryDataException {
        final var first = triangle();
        first.setMaterial(textureMaterial(TEXTURE_WIDTH));
        final var second = triangle();
        second.setMaterial(textureMaterial(TEXTURE_WIDTH + 1));
        writer.beginChunks();
        writer.writeChunk(first);
        writer.writeChunk(second);
        writer.finish();

        final var text = text();
        assertTrue(text.contains("\"materialIndex\":0"));
        assertTrue(text.contains("\"materialIndex\":1"));
        assertTrue(text.contains("\"materialCount\":2,"));
    }

    /**
     * Checks the exact text of a material with every property.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenFullMaterial_writesExactMaterial() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setAmbientColor(AMBIENT_COLOR[0], AMBIENT_COLOR[1], AMBIENT_COLOR[2]);
        material.setDiffuseColor(DIFFUSE_COLOR[0], DIFFUSE_COLOR[1], DIFFUSE_COLOR[2]);
        material.setSpecularColor(SPECULAR_COLOR[0], SPECULAR_COLOR[1], SPECULAR_COLOR[2]);
        material.setSpecularCoefficient(HALF);
        material.setTransparency(OPAQUE);
        material.setIllumination(Illumination.HIGHLIGHT_ON);
        material.setBaseColor(BASE_COLOR[0], BASE_COLOR[1], BASE_COLOR[2], BASE_COLOR[THIRD_INDEX]);
        material.setMetallicFactor(HALF);
        material.setRoughnessFactor(Float.POSITIVE_INFINITY);
        material.setEmissiveColor(BASE_COLOR[0], BASE_COLOR[1], BASE_COLOR[2]);
        material.setAlphaMode(AlphaMode.MASK);
        material.setAlphaCutoff(HALF);
        material.setDoubleSided(true);
        material.setAmbientTextureMap(texture(TEXTURE_ID));
        material.setDiffuseTextureMap(texture(TEXTURE_ID));
        material.setSpecularTextureMap(texture(TEXTURE_ID));
        material.setAlphaTextureMap(texture(TEXTURE_ID));
        material.setBumpTextureMap(texture(TEXTURE_ID));
        final var sampled = texture(TEXTURE_ID);
        sampled.setScaleU(TRANSLATION_FLOAT);
        sampled.setOffsetV(HALF);
        sampled.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        sampled.setWrapModeV(TextureWrapMode.MIRRORED_REPEAT);
        sampled.setTextureCoordinatesSet(1);
        material.setBaseColorTextureMap(sampled);
        material.setMetallicTextureMap(texture(TEXTURE_ID));
        material.setRoughnessTextureMap(texture(TEXTURE_ID));
        material.setEmissiveTextureMap(texture(TEXTURE_ID));
        material.setNormalTextureMap(texture(TEXTURE_ID));
        material.setOcclusionTextureMap(texture(TEXTURE_ID));
        final var chunk = triangle();
        chunk.setMaterial(material);
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        final var reference = "{\"id\":3,\"width\":512,\"height\":256}";
        final var expectedMaterial = "{\"id\":7,\"ambientColor\":[1,2,3],\"diffuseColor\":[4,5,6],"
                + "\"specularColor\":[7,8,9],\"specularCoefficient\":0.5,\"transparency\":255,"
                + "\"illumination\":\"HIGHLIGHT_ON\",\"baseColor\":[0.1,0.2,0.3,0.4],\"metallic\":0.5,"
                + "\"roughness\":null,\"emissiveColor\":[0.1,0.2,0.3],\"alphaMode\":\"MASK\",\"alphaCutoff\":0.5,"
                + "\"doubleSided\":true,\"textures\":{\"ambient\":" + reference + ",\"diffuse\":" + reference
                + ",\"specular\":" + reference + ",\"alpha\":" + reference + ",\"bump\":" + reference
                + ",\"baseColor\":{\"id\":3,\"width\":512,\"height\":256,\"scale\":[2.0,1.0],"
                + "\"offset\":[0.0,0.5],\"wrap\":[\"CLAMP_TO_EDGE\",\"MIRRORED_REPEAT\"],"
                + "\"textureCoordinatesSet\":1},\"metallic\":" + reference + ",\"roughness\":" + reference
                + ",\"emissive\":" + reference + ",\"normal\":" + reference + ",\"occlusion\":" + reference + "}}";
        final var expectedChunk = "{\"primitiveType\":\"TRIANGLES\",\"materialIndex\":0,\"vertexCount\":3,"
                + "\"indexCount\":3,\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0],\"indices\":[0,1,2],"
                + "\"positions\":[0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0,0.0]}";
        assertEquals(document("", expectedChunk, expectedMaterial, 1, 1, 0,
                ",\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0]"), text());
    }

    /**
     * Checks that wrap modes are written when only the coordinates set is not the default.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenOnlyCoordinatesSetDiffers_writesWrapAndSet() throws IOException, GeometryDataException {
        final var material = new Material();
        material.setId(MATERIAL_ID);
        final var sampled = texture(TEXTURE_ID);
        sampled.setTextureCoordinatesSet(1);
        material.setNormalTextureMap(sampled);
        final var chunk = triangle();
        chunk.setMaterial(material);
        writer.beginChunks();
        writer.writeChunk(chunk);
        writer.finish();

        assertTrue(text().contains("{\"id\":7,\"textures\":{\"normal\":{\"id\":3,\"width\":512,\"height\":256,"
                + "\"wrap\":[\"REPEAT\",\"REPEAT\"],\"textureCoordinatesSet\":1}}}"));
    }

    /**
     * Checks a texture without image and a texture with every field.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void writeTexture_whenWithAndWithoutImage_writesExactText() throws IOException {
        final var image = writeFile(SMALL_IMAGE_SIZE);
        writer.beginTextures();
        writer.writeTexture(texture(1), null, null, null);
        writer.writeTexture(texture(TEXTURE_ID), "http://x/\"y\"", "r\u00e9", image);
        writer.finish();

        final var first = "{\"id\":1,\"width\":512,\"height\":256}";
        final var second = "{\"id\":3,\"width\":512,\"height\":256,\"remoteUrl\":\"http://x/\\\"y\\\"\","
                + "\"remoteId\":\"r\u00e9\",\"data\":\"" + Base64.getEncoder().encodeToString(bytes(image)) + "\"}";
        assertEquals(document(first + "," + second, "", "", 0, 0, 2, ""), text());
    }

    /**
     * Checks that the size of a texture is omitted when it is not known.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void writeTexture_whenSizeIsUnknown_omitsSize() throws IOException {
        final var unknown = new Texture(1);
        final var onlyHeight = new Texture(2);
        onlyHeight.setHeight(TEXTURE_HEIGHT);
        writer.beginTextures();
        writer.writeTexture(unknown, null, null, null);
        writer.writeTexture(onlyHeight, null, null, null);
        writer.finish();

        final var expected = "{\"id\":1},{\"id\":2,\"height\":256}";
        assertEquals(document(expected, "", "", 0, 0, 2, ""), text());
    }

    /**
     * Checks that an image bigger than a block is encoded exactly.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void writeTexture_whenLargeImage_equalsEncodingOfWholeFile() throws IOException {
        final var image = writeFile(LARGE_IMAGE_SIZE);
        writer.beginTextures();
        writer.writeTexture(texture(TEXTURE_ID), null, null, image);
        writer.finish();

        assertTrue(text().contains("\"data\":\"" + Base64.getEncoder().encodeToString(bytes(image)) + "\"}"));
    }

    /**
     * Checks that an image whose copied bytes differ from its length throws.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void writeTexture_whenImageLengthDiffers_throwsIOException() throws IOException {
        final var image = spy(writeFile(SMALL_IMAGE_SIZE));
        doReturn(WRONG_IMAGE_LENGTH).when(image).length();
        writer.beginTextures();
        final var texture = texture(TEXTURE_ID);

        assertThrows(IOException.class, () -> writer.writeTexture(texture, null, null, image));
    }

    /**
     * Checks that an empty image gives an empty string.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void writeTexture_whenEmptyImage_writesEmptyData() throws IOException {
        final var image = writeFile(0);
        writer.beginTextures();
        writer.writeTexture(texture(TEXTURE_ID), null, null, image);
        writer.finish();

        assertTrue(text().contains("\"data\":\"\"}"));
    }

    /**
     * Checks that an inconsistent chunk is rejected and nothing of it is written.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void writeChunk_whenInconsistentChunk_throwsGeometryDataExceptionAndWritesNothing()
            throws IOException, GeometryDataException {
        final var chunk = triangle();
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 1.0f});
        writer.beginChunks();

        assertThrows(GeometryDataException.class, () -> writer.writeChunk(chunk));
        writer.writeChunk(triangle());
        writer.finish();

        assertEquals(1, count(text(), "\"primitiveType\""));
    }

    /**
     * Checks that colours out of 0 to 255 are rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void writeChunk_whenColorOutOfRange_throwsGeometryDataException() throws IOException {
        writer.beginChunks();
        final var high = colored((short) 256);
        final var low = colored((short) -1);

        assertThrows(GeometryDataException.class, () -> writer.writeChunk(high));
        assertThrows(GeometryDataException.class, () -> writer.writeChunk(low));
    }

    /**
     * Checks that a transform with a value that is not finite is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void writeChunk_whenTransformNotFinite_throwsGeometryDataException() throws IOException {
        final var matrix = identity();
        matrix.setElementAt(0, 0, Double.NaN);
        final var chunk = triangle();
        chunk.setTransform(spyTransform(matrix));
        writer.beginChunks();

        assertThrows(GeometryDataException.class, () -> writer.writeChunk(chunk));
    }

    /**
     * Checks that parts cannot be written in the wrong order.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void writeChunk_whenChunksNotBegan_throwsIllegalStateException() throws IOException {
        final var chunk = triangle();
        final var texture = texture(1);
        assertThrows(IllegalStateException.class, () -> writer.writeChunk(chunk));
        assertThrows(IllegalStateException.class, () -> writer.writeTexture(texture, null, null, null));
        writer.beginChunks();
        assertThrows(IllegalStateException.class, () -> writer.beginTextures());
        assertThrows(IllegalStateException.class, () -> writer.writeTexture(texture, null, null, null));
        writer.finish();
        assertThrows(IllegalStateException.class, () -> writer.finish());
    }

    /**
     * Checks that finishing flushes the stream and never closes it.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void finish_whenCalled_flushesButDoesNotCloseStream() throws IOException {
        final var stream = mock(OutputStream.class);
        final var other = new JsonV2Writer(stream, false);

        other.finish();

        verify(stream).flush();
        verify(stream, never()).close();
    }

    /**
     * Checks that a name that the reader would reject is not written, and nothing of its chunk is.
     *
     * @param attribute true to use the long name in an attribute, false to use it in the chunk.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void writeChunk_whenNameIsTooLong_throwsGeometryDataExceptionAndWritesNothing(final boolean attribute)
            throws Exception {
        writer.beginChunks();
        final var name = "n".repeat(BinaryV3Format.MAX_NAME_LENGTH + 1);
        final var chunk = triangle();
        if (attribute) {
            chunk.addVertexAttribute(new VertexAttribute(name, AbstractJsonGeometryParser.XYZ,
                    chunk.getVerticesCoordinatesData()));
        } else {
            chunk.setName(name);
        }

        assertThrows(GeometryDataException.class, () -> writer.writeChunk(chunk));

        writer.finish();
        assertTrue(text().contains("\"chunks\":[]"));
    }

    /**
     * Checks that without a scene no member of animation data is written, even if chunks have it.
     *
     * @throws Exception if something fails.
     */
    @Test
    void writeChunk_whenThereIsNoScene_omitsAnimationData() throws Exception {
        final var scene = SceneSamples.scene();
        writer.beginChunks();
        for (final var chunk : SceneSamples.chunks(scene)) {
            writer.writeChunk(chunk);
        }
        writer.finish();

        final var text = text();
        for (final var member : ANIMATION_MEMBERS) {
            assertEquals(0, count(text, member), member);
        }
    }

    /**
     * Checks the members of a skinned and morphed chunk written as numbers.
     *
     * @throws Exception if something fails.
     */
    @Test
    void writeChunk_whenThereIsSceneAndNumbers_writesAnimationDataAsNumbers() throws Exception {
        final var scene = SceneSamples.scene();
        writer.setScene(scene, new SceneReferences(scene, null));
        writer.beginChunks();

        writer.writeChunk(SceneSamples.skinnedMorphedChunk(scene, true));

        writer.finish();
        final var text = text();
        for (final var member : ANIMATION_MEMBERS) {
            assertEquals(1, count(text.substring(0, text.indexOf("\"materials\":")), member), member);
        }
        assertTrue(text.contains("\"influencesPerVertex\":4,\"jointPalette\":[2,1],\"jointIndices\":[0,0,0,0,0,1,"));
        assertTrue(text.contains(
                "\"morphTargets\":[{\"name\":\"smile \u263a\",\"defaultWeight\":0.25,\"positions\":["));
        assertTrue(text.contains("{\"defaultWeight\":-0.5,\"positions\":["));
        assertTrue(text.contains("{\"name\":\"normals\",\"defaultWeight\":1.0,\"normals\":["));
    }

    /**
     * Checks that joints are written as base64 of 16-bit values.
     *
     * @throws Exception if something fails.
     */
    @Test
    void writeChunk_whenThereIsSceneAndBase64_writesAnimationDataAsBase64() throws Exception {
        final var scene = SceneSamples.scene();
        final var other = new JsonV2Writer(output, true);
        other.setScene(scene, new SceneReferences(scene, null));
        other.beginChunks();

        other.writeChunk(SceneSamples.skinnedChunk(scene, true));

        other.finish();
        assertTrue(text().contains("\"jointPalette\":\"" + base64Shorts(2, 1) + "\",\"jointIndices\":\""));
        assertTrue(text().contains("\"jointWeights\":\""));
    }

    /**
     * Checks that a rigid chunk only has its node, and a chunk without node has no member of animation data.
     *
     * @throws Exception if something fails.
     */
    @Test
    void writeChunk_whenChunkIsNotDeformed_writesOnlyItsNode() throws Exception {
        final var scene = SceneSamples.scene();
        writer.setScene(scene, new SceneReferences(scene, null));
        writer.beginChunks();
        writer.writeChunk(SceneSamples.rigidChunk(scene));
        writer.writeChunk(triangle());
        writer.finish();

        final var text = text();
        final var chunks = text.substring(0, text.indexOf("\"materials\":"));
        assertEquals(1, count(chunks, ANIMATION_MEMBERS[0]));
        for (var i = 1; i < ANIMATION_MEMBERS.length; i++) {
            assertEquals(0, count(chunks, ANIMATION_MEMBERS[i]), ANIMATION_MEMBERS[i]);
        }
    }

    /**
     * Checks that a joint of the palette that does not fit in 16 bits is not written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void writeChunk_whenPaletteHasHugeJoint_throwsGeometryDataException() throws Exception {
        final var scene = SceneSamples.scene();
        writer.setScene(scene, new SceneReferences(scene, null));
        writer.beginChunks();
        final var chunk = SceneSamples.skinnedChunk(scene, true);
        chunk.setSkin(null);
        chunk.setJointPalette(new int[]{2, HUGE_JOINT});

        assertThrows(GeometryDataException.class, () -> writer.writeChunk(chunk));
    }

    /**
     * Checks that a name of a morph target that the reader would reject is not written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void writeChunk_whenMorphTargetNameIsTooLong_throwsGeometryDataException() throws Exception {
        final var scene = SceneSamples.scene();
        writer.setScene(scene, new SceneReferences(scene, null));
        writer.beginChunks();
        final var chunk = SceneSamples.morphedChunk(scene);
        final var name = "n".repeat(BinaryV3Format.MAX_NAME_LENGTH + 1);
        chunk.setMorphTargets(List.of(new MorphTarget(name, 0.0, null, null)));

        assertThrows(GeometryDataException.class, () -> writer.writeChunk(chunk));
    }

    /**
     * Checks that every chunk of the sample scene is read back with the same animation data.
     *
     * @param base64 true to write arrays as base64.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void writeChunk_whenSampleChunks_theyAreReadBack(final boolean base64) throws Exception {
        final var scene = SceneSamples.scene();
        final var other = new JsonV2Writer(output, base64);
        other.setScene(scene, new SceneReferences(scene, null));
        other.beginChunks();
        final var chunks = SceneSamples.chunks(scene);
        for (final var chunk : chunks) {
            other.writeChunk(chunk);
        }
        other.finish();

        final var file = Files.createTempFile(folder, "scene", ".json");
        Files.write(file, output.toByteArray());
        try (var fileAccess = new FileAccess(file.toFile(), FileChannel.MapMode.READ_ONLY)) {
            final var parser = new JsonV2Parser(fileAccess, 0, output.size());
            parser.setAnimationEnabled(true);
            parser.readStructure();
            parser.readMaterials();
            var index = 0;
            while (parser.hasNextChunk()) {
                final var expected = chunks.get(index++);
                final var result = parser.readChunk(Integer.MAX_VALUE, null);
                assertEquals(expected.getNode().getIndex(), result.animation().node());
                assertEquals(expected.getSkin() != null ? 0 : -1, result.animation().skin());
                assertAnimationData(expected, result.chunk());
            }
            assertEquals(SAMPLE_CHUNKS, index);
        }
    }

    /**
     * Returns the text written so far.
     *
     * @return UTF-8 text of the output.
     */
    private String text() {
        return output.toString(StandardCharsets.UTF_8);
    }

    /**
     * Builds the expected document.
     *
     * @param textures      text of the textures.
     * @param chunks        text of the chunks.
     * @param materials     text of the materials.
     * @param chunkCount    number of chunks.
     * @param materialCount number of materials.
     * @param textureCount  number of textures.
     * @param corners       global corners, with their leading comma, or empty.
     * @return expected document, with the position of the materials computed from its own bytes.
     */
    private static String document(final String textures, final String chunks, final String materials,
                                   final int chunkCount, final int materialCount, final int textureCount,
                                   final String corners) {
        final var before = HEADER + textures + CHUNKS_OPEN + chunks + "],";
        final var offset = before.getBytes(StandardCharsets.UTF_8).length;
        return before + "\"materials\":[" + materials + "],\"chunkCount\":" + chunkCount + ",\"materialCount\":"
                + materialCount + ",\"textureCount\":" + textureCount + corners + ",\"footerOffset\":" + offset + "}";
    }

    /**
     * Counts the occurrences of a text.
     *
     * @param text    text to search in.
     * @param pattern text to count.
     * @return number of occurrences.
     */
    private static int count(final String text, final String pattern) {
        var result = 0;
        var index = text.indexOf(pattern);
        while (index >= 0) {
            result++;
            index = text.indexOf(pattern, index + pattern.length());
        }
        return result;
    }

    /**
     * Creates a triangle with indices and its corners.
     *
     * @return created chunk.
     */
    private static DataChunk triangle() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setMinX(0.0f);
        chunk.setMinY(0.0f);
        chunk.setMinZ(0.0f);
        chunk.setMaxX(1.0f);
        chunk.setMaxY(1.0f);
        chunk.setMaxZ(0.0f);
        return chunk;
    }

    /**
     * Creates a chunk of lines with every kind of data.
     *
     * @return created chunk.
     */
    private static DataChunk fullChunk() {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.LINES);
        chunk.setName("roof");
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f});
        chunk.setIndicesData(new int[]{0, 1});
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        chunk.setTextureCoordinatesData(new float[]{0.0f, 0.0f, 1.0f, 1.0f});
        chunk.setColorComponents(XYZ);
        chunk.setColorData(new short[]{1, 2, 3, 4, 5, 6});
        chunk.setSecondTextureCoordinatesData(new float[]{0.5f, 0.5f, 0.25f, 0.25f});
        chunk.setFloatColorData(new float[]{0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f});
        chunk.addVertexAttribute(new VertexAttribute("confidence", 1, new float[]{0.5f, Float.NaN}));
        chunk.setMinX(0.0f);
        chunk.setMinY(0.0f);
        chunk.setMinZ(0.0f);
        chunk.setMaxX(1.0f);
        chunk.setMaxY(1.0f);
        chunk.setMaxZ(1.0f);
        final var matrix = identity();
        matrix.setElementAt(0, MATRIX_SIZE - 1, TRANSLATION);
        chunk.setTransform(realTransform(matrix));
        return chunk;
    }

    /**
     * Writes the transform of a chunk as JSON, column-major. The transform normalises its matrix, so the expected
     * values are read from it.
     *
     * @param chunk chunk with a transform.
     * @return JSON array of 16 numbers.
     */
    private static String transformText(final DataChunk chunk) {
        final var matrix = chunk.getTransform().asMatrix();
        final var builder = new StringBuilder("[");
        for (var column = 0; column < MATRIX_SIZE; column++) {
            for (var row = 0; row < MATRIX_SIZE; row++) {
                if (column > 0 || row > 0) {
                    builder.append(',');
                }
                builder.append(matrix.getElementAt(row, column));
            }
        }
        return builder.append(']').toString();
    }

    /**
     * Creates a 4x4 identity matrix.
     *
     * @return identity matrix.
     */
    private static Matrix identity() {
        try {
            return Matrix.identity(MATRIX_SIZE, MATRIX_SIZE);
        } catch (final WrongSizeException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Creates a real transform whose matrix is the given one.
     *
     * @param matrix matrix of the transform.
     * @return created transform.
     */
    private static ProjectiveTransformation3D realTransform(final Matrix matrix) {
        try {
            return new ProjectiveTransformation3D(matrix);
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Creates a mocked transform whose matrix is the given one.
     *
     * @param matrix matrix of the transform.
     * @return created transform.
     */
    private static ProjectiveTransformation3D spyTransform(final Matrix matrix) {
        final var transform = mock(ProjectiveTransformation3D.class);
        try {
            doReturn(matrix).when(transform).asMatrix();
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
        return transform;
    }

    /**
     * Creates a chunk with many vertices and three indices, the last one being the last vertex.
     *
     * @param vertices number of vertices.
     * @return created chunk.
     */
    private static DataChunk chunkWithVertices(final int vertices) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[vertices * XYZ]);
        chunk.setIndicesData(new int[]{0, 1, vertices - 1});
        return chunk;
    }

    /**
     * Creates a chunk with one colour value.
     *
     * @param color value of the first colour component.
     * @return created chunk.
     */
    private static DataChunk colored(final short color) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        chunk.setColorData(new short[]{color, 0, 0});
        return chunk;
    }

    /**
     * Creates a material with only a diffuse colour.
     *
     * @return created material.
     */
    private static Material simpleMaterial() {
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setDiffuseColor(SIMPLE_COLOR[0], SIMPLE_COLOR[1], SIMPLE_COLOR[2]);
        return material;
    }

    /**
     * Creates a material with a diffuse texture of a given width.
     *
     * @param width width of the texture.
     * @return created material.
     */
    private static Material textureMaterial(final int width) {
        final var texture = texture(TEXTURE_ID);
        texture.setWidth(width);
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setDiffuseTextureMap(texture);
        return material;
    }

    /**
     * Creates a texture of the default size of the tests.
     *
     * @param id id of the texture.
     * @return created texture.
     */
    private static Texture texture(final int id) {
        final var texture = new Texture(id);
        texture.setWidth(TEXTURE_WIDTH);
        texture.setHeight(TEXTURE_HEIGHT);
        return texture;
    }

    /**
     * Writes a file of seeded random bytes.
     *
     * @param size number of bytes.
     * @return created file.
     * @throws IOException if the file cannot be written.
     */
    private File writeFile(final int size) throws IOException {
        final var data = new byte[size];
        new Random(SEED).nextBytes(data);
        final var file = Files.createTempFile(folder, "image", ".bin");
        Files.write(file, data);
        return file.toFile();
    }

    /**
     * Reads a file.
     *
     * @param file file to read.
     * @return bytes of the file.
     * @throws IOException if the file cannot be read.
     */
    private static byte[] bytes(final File file) throws IOException {
        return Files.readAllBytes(file.toPath());
    }

    /**
     * Encodes floats as little-endian base64.
     *
     * @param values values to encode.
     * @return base64 text.
     */
    private static String base64Floats(final float... values) {
        final var buffer = ByteBuffer.allocate(values.length * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        buffer.asFloatBuffer().put(values);
        return Base64.getEncoder().encodeToString(buffer.array());
    }

    /**
     * Encodes 16-bit values as little-endian base64.
     *
     * @param values values to encode.
     * @return base64 text.
     */
    private static String base64Shorts(final int... values) {
        final var buffer = ByteBuffer.allocate(values.length * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            buffer.putShort((short) value);
        }
        return Base64.getEncoder().encodeToString(buffer.array());
    }

    /**
     * Encodes 32-bit values as little-endian base64.
     *
     * @param values values to encode.
     * @return base64 text.
     */
    private static String base64Ints(final int... values) {
        final var buffer = ByteBuffer.allocate(values.length * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            buffer.putInt(value);
        }
        return Base64.getEncoder().encodeToString(buffer.array());
    }

    /**
     * Checks the influences, palette and morph targets of a chunk.
     *
     * @param expected expected chunk.
     * @param actual   actual chunk.
     */
    private static void assertAnimationData(final DataChunk expected, final DataChunk actual) {
        assertEquals(expected.getInfluencesPerVertex(), actual.getInfluencesPerVertex());
        assertArrayEquals(expected.getJointPalette(), actual.getJointPalette());
        assertArrayEquals(expected.getJointIndicesData(), actual.getJointIndicesData());
        assertArrayEquals(expected.getJointWeightsData(), actual.getJointWeightsData());
        assertEquals(expected.getMorphTargets().size(), actual.getMorphTargets().size());
        for (var i = 0; i < expected.getMorphTargets().size(); i++) {
            final var first = expected.getMorphTargets().get(i);
            final var second = actual.getMorphTargets().get(i);
            assertEquals(first.getName(), second.getName());
            assertEquals(first.getDefaultWeight(), second.getDefaultWeight());
            assertArrayEquals(first.getPositionDeltas(), second.getPositionDeltas());
            assertArrayEquals(first.getNormalDeltas(), second.getNormalDeltas());
        }
    }
}
