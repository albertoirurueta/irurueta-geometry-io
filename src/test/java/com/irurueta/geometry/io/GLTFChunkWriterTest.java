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
package com.irurueta.geometry.io;

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import com.irurueta.geometry.io.internal.core.TestTransformations;
import com.irurueta.geometry.io.internal.gltf.GLTFBufferOutput;
import com.irurueta.geometry.io.internal.gltf.GLTFMaterialWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link GLTFChunkWriter}.
 */
class GLTFChunkWriterTest {

    /**
     * Morph weights of a node with two targets.
     */
    private static final double[] NODE_WEIGHTS = {0.75, -0.5};

    /**
     * Translation along X of a georeferenced mesh, which a float cannot hold.
     */
    private static final double EASTING = 4500000.37;

    /**
     * Translation along Y of a georeferenced mesh, which a float cannot hold.
     */
    private static final double NORTHING = 431234.567;

    /**
     * Number of floats of the coordinates of a vertex.
     */
    private static final int VERTEX_FLOATS = 3;

    /**
     * Error allowed when comparing floats.
     */
    private static final float ERROR = 1e-6f;

    /**
     * Mask that gets an unsigned short from a short.
     */
    private static final int USHORT_MASK = 0xFFFF;

    /**
     * Largest value of an unsigned short.
     */
    private static final int MAX_USHORT = 65535;

    /**
     * Value of six.
     */
    private static final float SIX = 6.0f;

    /**
     * Index of the sixth float of the positions.
     */
    private static final int SIXTH = 5;

    /**
     * Number of floats of the texture coordinates of a triangle.
     */
    private static final int UV_FLOATS = 6;

    /**
     * Number of floats of the colours of a triangle with alpha.
     */
    private static final int COLOR_FLOATS = 12;

    /**
     * Number of components of an RGB colour.
     */
    private static final int RGB = 3;

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA = 4;

    /**
     * Level of a colour.
     */
    private static final int LEVEL_A = 10;

    /**
     * Level of a colour.
     */
    private static final int LEVEL_B = 30;

    /**
     * Step between the indices that are checked.
     */
    private static final int STEP = 1000;

    /**
     * One half.
     */
    private static final float HALF = 0.5f;

    /**
     * One quarter.
     */
    private static final float QUARTER = 0.25f;

    /**
     * Number of bytes of a float.
     */
    private static final int FLOAT_BYTES = 4;

    /**
     * Number of bytes of the positions of {@link #TRIANGLE}.
     */
    private static final int TRIANGLE_BYTES = 36;

    /**
     * Number of vertices that fit short indices.
     */
    private static final int SHORT_VERTICES = 65535;

    /**
     * Number of vertices that need integer indices.
     */
    private static final int INT_VERTICES = 65536;

    /**
     * Number of triangles that cross several blocks of indices.
     */
    private static final int MANY_TRIANGLES = 14000;

    /**
     * Number of vertices that cross a block of conversion.
     */
    private static final int MANY_VERTICES = 5000;

    /**
     * Number of levels of an 8-bit colour.
     */
    private static final int LEVELS = 256;

    /**
     * Largest value of an unsigned short.
     */
    private static final float MAX_UNSIGNED_SHORT = 65535.0f;

    /**
     * Value of an 8-bit alpha of one half.
     */
    private static final short HALF_ALPHA = 128;

    /**
     * Name of the chunk with quotes.
     */
    private static final String QUOTED_NAME = "wall \"north\"";

    /**
     * Limit in bytes of the buffers of the test with several buffers.
     */
    private static final long SMALL_LIMIT = 40;

    /**
     * Coordinates of a triangle.
     */
    private static final float[] TRIANGLE = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f};

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Distance between the elements of the diagonal of a matrix.
     */
    private static final int DIAGONAL_STEP = 5;

    /**
     * Error allowed when comparing matrices and weights read back.
     */
    private static final double SCENE_ERROR = 1e-6;

    /**
     * Name of the JSON file of a document that is read back.
     */
    private static final String SCENE_FILE = "scene.gltf";

    /**
     * Number of nodes and chunks of some scenes, and of influences of a test.
     */
    private static final int FOUR = 4;

    /**
     * Number of joints of the skins of the influences tests.
     */
    private static final int INFLUENCE_JOINTS = 8;

    /**
     * Offset of the mesh nodes used in tests.
     */
    private static final double OFFSET = 2.0;

    /**
     * Folder of the documents that are read back.
     */
    @TempDir
    private File folder;

    /**
     * Verifies the positions, their exact bounds, the indices and the mode of a triangle with indices.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTriangleWithIndices_writesPositionsIndicesAndMode() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{-1.0f, 2.0f, 3.0f, 4.0f, -5.0f, 6.0f, 0.0f, 0.0f, 0.0f});
        chunk.setIndicesData(new int[]{0, 1, 2});

        final var lost = fixture.writer.writeChunk(chunk);
        final var json = fixture.json();
        final var bin = fixture.bin();

        assertTrue(lost.isEmpty());
        assertTrue(json.contains("\"min\":[-1.0,-5.0,0.0],\"max\":[4.0,2.0,6.0]"), json);
        assertTrue(json.contains("\"attributes\":{\"POSITION\":0},\"indices\":1,\"mode\":4"), json);
        assertTrue(json.contains("{\"bufferView\":1,\"componentType\":5123,\"count\":3,\"type\":\"SCALAR\"}"), json);
        assertTrue(json.contains("\"target\":34962"), json);
        assertTrue(json.contains("\"target\":34963"), json);
        assertEquals(-1.0f, bin.getFloat(0), ERROR);
        assertEquals(SIX, bin.getFloat(FLOAT_BYTES * SIXTH), ERROR);
        assertEquals(0, bin.getShort(TRIANGLE_BYTES));
        assertEquals(1, bin.getShort(TRIANGLE_BYTES + 2));
        assertEquals(2, bin.getShort(TRIANGLE_BYTES + 4));
        assertTrue(json.contains("\"nodes\":[{\"mesh\":0}]"), json);
        assertTrue(json.contains("\"meshes\":[{\"primitives\":["), json);
        assertTrue(json.contains("\"buffers\":[{\"byteLength\":42}]"), json);
    }

    /**
     * Verifies the modes of points and lines, and that without indices there is no accessor of indices.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenPointsAndLinesWithoutIndices_writesModesWithoutIndices() throws Exception {
        final var fixture = new Fixture();
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(TRIANGLE);
        points.setPrimitiveType(PrimitiveType.POINTS);
        final var lines = new DataChunk();
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 1, 1});
        lines.setPrimitiveType(PrimitiveType.LINES);

        fixture.writer.writeChunk(points);
        fixture.writer.writeChunk(lines);
        final var json = fixture.json();

        assertTrue(json.contains("\"mode\":0"), json);
        assertTrue(json.contains("\"mode\":1"), json);
        assertFalse(json.contains("\"indices\""), json);
        assertTrue(json.contains("\"nodes\":[0,1]"), json);
    }

    /**
     * Verifies that 65535 vertices use short indices.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenShortVertexCount_usesUnsignedShortIndices() throws Exception {
        final var fixture = new Fixture();
        final var chunk = manyTriangles(SHORT_VERTICES);

        fixture.writer.writeChunk(chunk);
        final var json = fixture.json();
        final var bin = fixture.bin();
        final var indicesOffset = SHORT_VERTICES * 3 * FLOAT_BYTES;

        assertTrue(json.contains("\"componentType\":5123,\"count\":" + MANY_TRIANGLES * 3), json);
        for (var i = 0; i < MANY_TRIANGLES * 3 - 1; i += STEP) {
            assertEquals(i % SHORT_VERTICES, ushort(bin, indicesOffset + 2 * i));
        }
        final var last = MANY_TRIANGLES * 3 - 1;
        assertEquals(SHORT_VERTICES - 1, ushort(bin, indicesOffset + 2 * last));
    }

    /**
     * Verifies that 65536 vertices use integer indices.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenIntVertexCount_usesUnsignedIntIndices() throws Exception {
        final var fixture = new Fixture();
        final var chunk = manyTriangles(INT_VERTICES);

        fixture.writer.writeChunk(chunk);
        final var json = fixture.json();
        final var bin = fixture.bin();
        final var indicesOffset = INT_VERTICES * 3 * FLOAT_BYTES;

        assertTrue(json.contains("\"componentType\":5125,\"count\":" + MANY_TRIANGLES * 3), json);
        assertEquals(INT_VERTICES - 1, bin.getInt(indicesOffset + FLOAT_BYTES * (MANY_TRIANGLES * 3 - 1)));
    }

    /**
     * Verifies that normals get unit length, a zero normal is +Z and non finite values are zero.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNormals_writesUnitNormals() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 5.0f, 0.0f, 0.0f, 0.0f, Float.NaN, 3.0f, 4.0f});

        fixture.writer.writeChunk(chunk);
        final var json = fixture.json();
        final var bin = fixture.bin();

        assertTrue(json.contains("\"NORMAL\":1"), json);
        assertTrue(json.contains("{\"bufferView\":1,\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"}"), json);
        assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.6f, 0.8f},
                floats(bin, TRIANGLE_BYTES, TRIANGLE.length), ERROR);
    }

    /**
     * Verifies that V is flipped in both sets of texture coordinates.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTwoSetsOfTextureCoordinates_flipsV() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setTextureCoordinatesData(new float[]{0.0f, 0.25f, 1.0f, 1.0f, 0.5f, Float.POSITIVE_INFINITY});
        chunk.setSecondTextureCoordinatesData(new float[]{0.0f, 0.0f, 1.0f, 0.5f, 0.5f, 0.75f});

        fixture.writer.writeChunk(chunk);
        final var json = fixture.json();
        final var bin = fixture.bin();

        assertTrue(json.contains("\"TEXCOORD_0\":1,\"TEXCOORD_1\":2"), json);
        assertArrayEquals(new float[]{0.0f, 0.75f, 1.0f, 0.0f, 0.5f, 1.0f},
                floats(bin, TRIANGLE_BYTES, UV_FLOATS), ERROR);
        assertArrayEquals(new float[]{0.0f, 1.0f, 1.0f, 0.5f, 0.5f, 0.25f},
                floats(bin, TRIANGLE_BYTES + 24, UV_FLOATS), ERROR);
    }

    /**
     * Verifies that with only the second set, the first one is an accessor without data.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenOnlySecondTextureCoordinates_writesEmptyFirstSet() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setSecondTextureCoordinatesData(new float[]{0.0f, 0.0f, 1.0f, 0.5f, 0.5f, 0.75f});

        fixture.writer.writeChunk(chunk);
        final var json = fixture.json();

        assertTrue(json.contains("\"TEXCOORD_0\":1,\"TEXCOORD_1\":2"), json);
        assertTrue(json.contains("{\"componentType\":5126,\"count\":3,\"type\":\"VEC2\"}"), json);
        assertEquals(TRIANGLE_BYTES + 24, fixture.out.getPosition());
    }

    /**
     * Verifies that colours with 3 components are written linear with a stride of 8 bytes and no alpha.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenRgbColors_writesLinearColorsWithStride() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setColorComponents(RGB);
        chunk.setColorData(new short[]{0, 255, 128, 255, 0, 1, 300, -5, 255});

        fixture.writer.writeChunk(chunk);
        final var json = fixture.json();
        final var bin = fixture.bin();

        assertTrue(json.contains("\"byteStride\":8"), json);
        assertTrue(json.contains("\"componentType\":5123,\"count\":3,\"type\":\"VEC3\",\"normalized\":true"), json);
        assertEquals(0, bin.getShort(TRIANGLE_BYTES));
        assertEquals(MAX_USHORT, ushort(bin, TRIANGLE_BYTES + 2));
        assertEquals(linear(HALF_ALPHA), ushort(bin, TRIANGLE_BYTES + 4));
        assertEquals(0, bin.getShort(TRIANGLE_BYTES + 6));
        assertEquals(MAX_USHORT, ushort(bin, TRIANGLE_BYTES + 16));
        assertEquals(0, bin.getShort(TRIANGLE_BYTES + 18));
        assertEquals(MAX_USHORT, ushort(bin, TRIANGLE_BYTES + 20));
        assertEquals(TRIANGLE_BYTES + 24, fixture.out.getPosition());
    }

    /**
     * Verifies that the alpha of colours with 4 components is linear.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenRgbaColors_writesLinearAlpha() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{10, 20, 30, HALF_ALPHA, 0, 0, 0, 255, 255, 255, 255, 0});

        fixture.writer.writeChunk(chunk);
        final var json = fixture.json();
        final var bin = fixture.bin();

        assertTrue(json.contains("\"count\":3,\"type\":\"VEC4\",\"normalized\":true"), json);
        assertEquals(linear(LEVEL_A), ushort(bin, TRIANGLE_BYTES));
        assertEquals(linear(LEVEL_B), ushort(bin, TRIANGLE_BYTES + 4));
        assertEquals(HALF_ALPHA * 257, ushort(bin, TRIANGLE_BYTES + 6));
        assertEquals(MAX_USHORT, ushort(bin, TRIANGLE_BYTES + 14));
        assertEquals(0, bin.getShort(TRIANGLE_BYTES + 22));
    }

    /**
     * Verifies that the 256 levels of a colour are read back exactly after the conversion to linear.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenAllColorLevels_readBackExactly() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        final var coords = new float[LEVELS * 3];
        final var colors = new short[LEVELS * 3];
        for (var i = 0; i < LEVELS; i++) {
            coords[i * 3] = i;
            colors[i * 3] = (short) i;
            colors[i * 3 + 1] = (short) i;
            colors[i * 3 + 2] = (short) i;
        }
        chunk.setVerticesCoordinatesData(coords);
        chunk.setColorData(colors);
        chunk.setPrimitiveType(PrimitiveType.POINTS);

        fixture.writer.writeChunk(chunk);
        final var bin = fixture.bin();
        final var start = LEVELS * 3 * FLOAT_BYTES;

        for (var i = 0; i < LEVELS; i++) {
            for (var c = 0; c < RGB; c++) {
                final var value = ushort(bin, start + i * 8 + c * 2);
                assertEquals(i, SRGBColors.toSrgb(value / MAX_UNSIGNED_SHORT));
            }
        }
    }

    /**
     * Verifies that colours with 1 and 2 components are grey, the second one with alpha, across several blocks.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenGreyColorsAcrossBlocks_writesGrey() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[MANY_VERTICES * 3]);
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setColorComponents(2);
        final var colors = new short[MANY_VERTICES * 2];
        for (var i = 0; i < MANY_VERTICES; i++) {
            colors[i * 2] = (short) (i % LEVELS);
            colors[i * 2 + 1] = HALF_ALPHA;
        }
        chunk.setColorData(colors);

        fixture.writer.writeChunk(chunk);
        final var bin = fixture.bin();
        final var start = MANY_VERTICES * 3 * FLOAT_BYTES;
        final var last = MANY_VERTICES - 1;

        assertEquals(linear(last % LEVELS), ushort(bin, start + last * 8));
        assertEquals(linear(last % LEVELS), ushort(bin, start + last * 8 + 4));
        assertEquals(HALF_ALPHA * 257, ushort(bin, start + last * 8 + 6));

        final var single = new Fixture();
        final var one = new DataChunk();
        one.setVerticesCoordinatesData(TRIANGLE);
        one.setColorComponents(1);
        one.setColorData(new short[]{255, 0, 255});
        single.writer.writeChunk(one);
        assertTrue(single.json().contains("\"type\":\"VEC3\",\"normalized\":true"));
        assertEquals(MAX_USHORT, ushort(single.bin(), TRIANGLE_BYTES + 4));
    }

    /**
     * Verifies that floating point colours are written as floats clamped to 0 to 1, and preferred over short ones,
     * which are reported as lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenFloatColors_writesFloatColors() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setColorComponents(RGBA);
        chunk.setFloatColorData(new float[]{0.5f, 2.0f, -1.0f, 1.0f, 0.0f, 0.25f, Float.NaN, 0.5f,
                1.0f, 1.0f, 1.0f, 0.0f});
        chunk.setColorData(new short[]{1, 2, 3, 4, 1, 2, 3, 4, 1, 2, 3, 4});

        final var lost = fixture.writer.writeChunk(chunk);
        final var json = fixture.json();
        final var bin = fixture.bin();

        assertEquals(Set.of(GeometryFeature.VERTEX_COLORS, GeometryFeature.FLOAT_COLORS), lost);
        assertTrue(json.contains("\"COLOR_0\":1"), json);
        assertTrue(json.contains("{\"bufferView\":1,\"componentType\":5126,\"count\":3,\"type\":\"VEC4\"}"), json);
        assertArrayEquals(new float[]{0.5f, 1.0f, 0.0f, 1.0f, 0.0f, 0.25f, 0.0f, 0.5f, 1.0f, 1.0f, 1.0f, 0.0f},
                floats(bin, TRIANGLE_BYTES, COLOR_FLOATS), ERROR);
    }

    /**
     * Verifies that float colours with 3 components have no alpha.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenFloatRgbColors_writesVec3() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setFloatColorData(new float[]{0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f});

        fixture.writer.writeChunk(chunk);

        assertTrue(fixture.json().contains("\"count\":3,\"type\":\"VEC3\"}"));
        assertEquals(TRIANGLE_BYTES + 36, fixture.out.getPosition());
    }

    /**
     * Verifies that extra attributes of 1 to 4 components are written with an underscore and larger ones are lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenExtraAttributes_writesUpToFourComponentsAndLosesTheRest() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.addVertexAttribute(new VertexAttribute("TEMP", 1, new float[]{1.0f, 2.0f, 3.0f}));
        chunk.addVertexAttribute(new VertexAttribute("UV2", 2, new float[6]));
        chunk.addVertexAttribute(new VertexAttribute("VEC", 3, new float[9]));
        chunk.addVertexAttribute(new VertexAttribute("QUAD", 4, new float[12]));
        chunk.addVertexAttribute(new VertexAttribute("FIVE", 5, new float[15]));

        final var lost = fixture.writer.writeChunk(chunk);
        final var json = fixture.json();

        assertEquals(Set.of(GeometryFeature.EXTRA_ATTRIBUTES), lost);
        assertTrue(json.contains("\"_TEMP\":1,\"_UV2\":2,\"_VEC\":3,\"_QUAD\":4}"), json);
        assertFalse(json.contains("_FIVE"), json);
        assertTrue(json.contains("\"type\":\"SCALAR\""), json);
        assertEquals(1.0f, fixture.bin().getFloat(TRIANGLE_BYTES), ERROR);
    }

    /**
     * Verifies that a coordinate that is not finite is an error, and nothing is written.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNonFiniteCoordinates_throwsGeometryDataException() throws Exception {
        for (final var value : new float[]{Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY}) {
            final var fixture = new Fixture();
            final var chunk = new DataChunk();
            final var coordinates = TRIANGLE.clone();
            coordinates[coordinates.length - 1] = value;
            chunk.setVerticesCoordinatesData(coordinates);

            final var ex = assertThrows(GeometryDataException.class, () -> fixture.writer.writeChunk(chunk));

            assertTrue(ex.getMessage().contains("vertex 2"), ex.getMessage());
            assertEquals(0, fixture.bin().capacity());
        }
    }

    /**
     * Verifies that values that are not finite in other attributes are written as valid values and reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNonFiniteAttributes_reportsLostFeatures() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        final var normals = new float[TRIANGLE.length];
        Arrays.fill(normals, Float.NaN);
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setNormalsData(normals);
        chunk.setTextureCoordinatesData(new float[]{Float.NaN, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f});
        chunk.setSecondTextureCoordinatesData(new float[]{0.0f, Float.POSITIVE_INFINITY, 0.0f, 0.0f, 0.0f, 0.0f});
        chunk.addVertexAttribute(new VertexAttribute("TEMP", 1, new float[]{1.0f, Float.NEGATIVE_INFINITY, 3.0f}));

        final var lost = fixture.writer.writeChunk(chunk);

        assertEquals(Set.of(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.EXTRA_ATTRIBUTES), lost);
        final var bin = fixture.bin();
        for (var i = 0; i < bin.capacity(); i += FLOAT_BYTES) {
            assertTrue(Float.isFinite(bin.getFloat(i)));
        }
    }

    /**
     * Verifies that the chunks without a material share one that is not metallic.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNoMaterial_writesSharedMaterialThatIsNotMetallic() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);

        fixture.writer.writeChunk(chunk);
        fixture.writer.writeChunk(chunk);
        final var json = fixture.json();

        assertTrue(json.contains("\"materials\":[{\"pbrMetallicRoughness\":{\"metallicFactor\":0.0,"
                + "\"roughnessFactor\":1.0}}]"), json);
        assertEquals(2, json.split("\"material\":0}", -1).length - 1, json);
    }

    /**
     * Verifies that the matrix keeps the precision of a translation of a georeferenced mesh.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenLargeTranslation_keepsDoublePrecision() throws Exception {
        final var json = writeWithTransform(TestTransformations.transformation(new double[]{
                1, 0, 0, EASTING,
                0, 1, 0, NORTHING,
                0, 0, 1, 0,
                0, 0, 0, 1}));

        assertTrue(json.contains(EASTING + "," + NORTHING + ",0.0,1.0]"), json);
    }

    /**
     * Verifies that chunks without vertices, with empty indices, or inconsistent are skipped or rejected.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenChunkWithoutVerticesOrPrimitives_skipsIt() throws Exception {
        final var fixture = new Fixture();
        final var empty = new DataChunk();
        final var withoutIndices = new DataChunk();
        withoutIndices.setVerticesCoordinatesData(TRIANGLE);
        withoutIndices.setIndicesData(new int[0]);
        final var inconsistent = new DataChunk();
        inconsistent.setVerticesCoordinatesData(new float[]{1.0f, 2.0f});

        assertTrue(fixture.writer.writeChunk(empty).isEmpty());
        assertTrue(fixture.writer.writeChunk(withoutIndices).isEmpty());
        assertThrows(GeometryDataException.class, () -> fixture.writer.writeChunk(inconsistent));
        assertEquals("{\"asset\":{\"version\":\"2.0\",\"generator\":\"irurueta-geometry-io\"},\"scene\":0,"
                + "\"scenes\":[{}]}", fixture.json());
    }

    /**
     * Verifies the name in the node and the mesh, escaped.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNamed_writesEscapedNameInNodeAndMesh() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setName(QUOTED_NAME);

        fixture.writer.writeChunk(chunk);
        final var json = fixture.json();

        assertTrue(json.contains("\"nodes\":[{\"name\":\"wall \\\"north\\\"\",\"mesh\":0}]"), json);
        assertTrue(json.contains("\"meshes\":[{\"name\":\"wall \\\"north\\\"\",\"primitives\""), json);
    }

    /**
     * Verifies that the material is registered, nothing is lost for a PBR material and the extensions are listed.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenMaterial_registersMaterial() throws Exception {
        final var fixture = new Fixture();
        final var material = new Material();
        material.setBaseColor(1.0f, HALF, QUARTER, 1.0f);
        material.setEmissiveColor(2.0f, 1.0f, 0.0f);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setMaterial(material);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);

        final var lost = fixture.writer.writeChunk(chunk);
        final var json = fixture.json();

        assertTrue(lost.isEmpty());
        assertTrue(json.contains(",\"mode\":4,\"material\":0}"), json);
        assertTrue(json.contains("\"materials\":[{"), json);
        assertTrue(json.contains("\"extensionsUsed\":[\"KHR_materials_emissive_strength\"]"), json);
    }

    /**
     * Verifies that rigid transforms, scales and reflections are kept as the matrix of the node, in column-major
     * order, and that a matrix divided by its last element is the same one.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenOrthogonalTransforms_keepsMatrix() throws Exception {
        final var rigid = writeWithTransform(TestTransformations.rotationZ());
        final var scale = writeWithTransform(TestTransformations.scale());
        final var reflection = writeWithTransform(TestTransformations.transformation(new double[]{
                -1, 0, 0, 5,
                0, 1, 0, 6,
                0, 0, 1, 7,
                0, 0, 0, 1}));
        final var projective = writeWithTransform(TestTransformations.transformation(new double[]{
                0, -2, 0, 0,
                2, 0, 0, 0,
                0, 0, 2, 0,
                0, 0, 0, 2}));

        assertTrue(rigid.contains("\"matrix\":[0.0,1.0,0.0,0.0,-1.0,0.0,0.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,0.0,1.0]"),
                rigid);
        assertTrue(scale.contains("\"matrix\":[2.0,0.0,0.0,0.0,0.0,3.0,0.0,0.0,0.0,0.0,0.5,0.0,0.0,0.0,0.0,1.0]"),
                scale);
        assertTrue(reflection.contains("\"matrix\":[-1.0,0.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,0.0,1.0,0.0,5.0,6.0,7.0,"
                + "1.0]"), reflection);
        assertTrue(projective.contains("\"matrix\":[0.0,1.0,0.0,0.0,-1.0,0.0,0.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,0.0,"
                + "1.0]"), projective);
        assertTrue(rigid.contains("\"max\":[1.0,1.0,0.0]"), rigid);
    }

    /**
     * Verifies that the identity, also when it has a negative last element, is omitted.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenIdentityTransform_omitsMatrix() throws Exception {
        final var identity = writeWithTransform(TestTransformations.transformation(new double[]{
                1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}));
        final var negated = writeWithTransform(TestTransformations.transformation(new double[]{
                -1, 0, 0, 0, 0, -1, 0, 0, 0, 0, -1, 0, 0, 0, 0, -1}));

        assertFalse(identity.contains("\"matrix\""), identity);
        assertFalse(negated.contains("\"matrix\""), negated);
    }

    /**
     * Verifies that a shear and a perspective transformation are applied to the coordinates.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenShearOrPerspective_appliesTransform() throws Exception {
        final var shear = writeWithTransform(TestTransformations.transformation(new double[]{
                1, 2, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}));
        final var perspective = writeWithTransform(TestTransformations.transformation(new double[]{
                1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0.5, 1}));

        assertFalse(shear.contains("\"matrix\""), shear);
        assertTrue(shear.contains("\"max\":[2.0,1.0,0.0]"), shear);
        assertFalse(perspective.contains("\"matrix\""), perspective);
    }

    /**
     * Verifies that a degenerate transformation is applied and the normals, which cannot be transformed, are lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenDegenerateTransform_appliesItAndLosesNormals() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setTransform(TestTransformations.transformation(new double[]{
                1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1}));

        final var lost = fixture.writer.writeChunk(chunk);
        final var json = fixture.json();

        assertEquals(Set.of(GeometryFeature.NORMALS), lost);
        assertFalse(json.contains("\"matrix\""), json);
        assertFalse(json.contains("NORMAL"), json);
    }

    /**
     * Verifies that a transformation with a zero last element is applied, and fails if it sends a vertex to infinity.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTransformWithZeroLastElement_appliesTransform() throws Exception {
        final var transformation = new double[]{
                1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 1, 0};
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{2.0f, 4.0f, 2.0f});
        chunk.setTransform(TestTransformations.transformation(transformation));

        fixture.writer.writeChunk(chunk);

        assertFalse(fixture.json().contains("\"matrix\""));
        assertArrayEquals(new float[]{1.0f, 2.0f, 1.0f}, floats(fixture.bin(), 0, VERTEX_FLOATS), ERROR);
        assertThrows(GeometryDataException.class,
                () -> writeWithTransform(TestTransformations.transformation(transformation)));
    }

    /**
     * Verifies that a reflection applied to triangles keeps their winding, by writing the indices of the copy.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTransformAppliedToIndexedTriangles_writesFlippedIndices() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setTransform(TestTransformations.transformation(new double[]{
                -1, 1, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}));

        fixture.writer.writeChunk(chunk);
        final var bin = fixture.bin();

        assertEquals(0, bin.getShort(TRIANGLE_BYTES));
        assertEquals(2, bin.getShort(TRIANGLE_BYTES + 2));
        assertEquals(1, bin.getShort(TRIANGLE_BYTES + 4));
        assertEquals(TRIANGLE.length / RGB, chunk.getIndicesData().length);
        assertEquals(1, chunk.getIndicesData()[1]);
    }

    /**
     * Verifies that buffers are listed with their URIs and that a new buffer is started over the limit.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeDocument_whenSeveralBuffersWithUris_listsEveryBuffer() throws Exception {
        final var streams = new ArrayList<ByteArrayOutputStream>();
        final var output = new GLTFBufferOutput.SeparateOutput(index -> {
            final var stream = new ByteArrayOutputStream();
            streams.add(stream);
            return stream;
        }, SMALL_LIMIT);
        final var writer = new GLTFChunkWriter(output, new GLTFMaterialWriter());
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        writer.writeChunk(chunk);
        writer.writeChunk(chunk);
        final var out = new ByteArrayOutputStream();

        writer.writeDocument(out, new GLTFChunkWriter.BufferUris() {
            /**
             * Gives a URI to every buffer.
             *
             * @param bufferIndex index of the buffer.
             * @return always true.
             */
            @Override
            public boolean hasUri(final int bufferIndex) {
                return true;
            }

            /**
             * Writes the name of the file.
             *
             * @param bufferIndex index of the buffer.
             * @param stream      destination.
             * @throws IOException if it cannot be written.
             */
            @Override
            public void writeUri(final int bufferIndex, final OutputStream stream) throws IOException {
                stream.write(("b" + bufferIndex + ".bin").getBytes(StandardCharsets.UTF_8));
            }
        });
        final var json = out.toString(StandardCharsets.UTF_8);

        assertEquals(2, streams.size());
        assertTrue(json.contains("\"buffers\":[{\"byteLength\":36,\"uri\":\"b0.bin\"},"
                + "{\"byteLength\":36,\"uri\":\"b1.bin\"}]"), json);
        assertTrue(json.contains("\"buffer\":1,\"byteOffset\":0"), json);
    }

    /**
     * Verifies that the declared length of a buffer is rounded up to the aligned size of its data.
     *
     * @throws Exception never happens.
     */
    @Test
    void alignBufferLengths_whenDataIsNotAligned_roundsUpLengths() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        fixture.writer.writeChunk(chunk);
        final var image = new byte[]{1, 2, 3};
        fixture.writer.registerBufferView(fixture.out.writeBytes(image, 0, image.length));

        fixture.writer.alignBufferLengths();

        assertTrue(fixture.json().contains("\"buffers\":[{\"byteLength\":40}]"));
    }

    /**
     * Verifies that data written directly to the output, such as an image, can be given a buffer view.
     *
     * @throws Exception never happens.
     */
    @Test
    void registerBufferView_whenImageWritten_returnsIndexOfViewWithoutTarget() throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        fixture.writer.writeChunk(chunk);
        final var location = fixture.out.writeBytes(new byte[]{1, 2, 3}, 0, 3);

        final var view = fixture.writer.registerBufferView(location);
        final var json = fixture.json();

        assertEquals(1, view);
        assertTrue(json.contains("{\"buffer\":0,\"byteOffset\":36,\"byteLength\":3}"), json);
        assertTrue(json.contains("\"buffers\":[{\"byteLength\":39}]"), json);
    }

    /**
     * Verifies that the buffers without URIs, as in a glb, have nothing to write.
     *
     * @throws IOException never happens.
     */
    @Test
    void noUris_whenAsked_hasNoUri() throws IOException {
        final var out = new ByteArrayOutputStream();

        assertFalse(GLTFChunkWriter.NO_URIS.hasUri(0));
        GLTFChunkWriter.NO_URIS.writeUri(0, out);
        assertEquals(0, out.size());
    }

    /**
     * Verifies that the nodes, their names, hierarchy, transforms, visibility and cameras are those of the scene, and
     * that chunks keep their node, when the sample scene is read back.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSceneSample_readsBackNodesCamerasAndVisibility() throws Exception {
        final var scene = SceneSamples.scene();
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var file = write(scene, SceneSamples.chunks(scene), lost);

        final var reader = SceneTestSources.animatedReader(file);
        final var chunks = SceneTestSources.readAll(reader);
        final var read = ((AnimatableReader) reader).getScene();

        assertEquals(SceneSamples.chunks(scene).size(), chunks.size());
        assertEquals(scene.getCameras().size(), read.getCameras().size());
        for (final var node : scene.getNodes()) {
            final var actual = node.getName() == null ? null : read.getNodes().stream()
                    .filter(n -> node.getName().equals(n.getName())).findFirst().orElseThrow();
            if (actual == null) {
                continue;
            }
            assertEquals(node.isVisible(), actual.isVisible(), node.getName());
            assertEquals(node.getCamera() == null ? null : node.getCamera().getType(),
                    actual.getCamera() == null ? null : actual.getCamera().getType(), node.getName());
            final var expectedMatrix = new double[MATRIX_VALUES];
            final var actualMatrix = new double[MATRIX_VALUES];
            node.getLocalTransform().getMatrix(expectedMatrix, 0);
            actual.getLocalTransform().getMatrix(actualMatrix, 0);
            if (node.getIndex() != SceneSamples.OPERATIONS_NODE) {
                assertArrayEquals(expectedMatrix, actualMatrix, SCENE_ERROR, node.getName());
            }
        }
        // the operations of one node have shear, and one skeleton root is not an ancestor of all the joints
        assertTrue(lost.contains(GeometryFeature.SCENE_HIERARCHY), lost.toString());
        assertTrue(lost.contains(GeometryFeature.SKINNING), lost.toString());
        // chunks of the sample do not have the names of their nodes
        assertTrue(lost.contains(GeometryFeature.NAMES), lost.toString());
    }

    /**
     * Verifies that chunks of a node with the same skin are primitives of one mesh, and that other ones are placed in
     * extra child nodes with the identity, after the nodes of the scene.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSeveralChunksAndSkinsInANode_groupsThemInMeshes() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("body", Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(
                new double[]{OFFSET, 0.0, 0.0}, null, null));
        builder.addNode("joint", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addSkin(new SceneSkin("one", new int[]{1}, null, SceneSkin.NO_SKELETON_ROOT));
        builder.addSkin(new SceneSkin("two", new int[]{1}, null, 1));
        final var scene = builder.build();
        final var rigid = nodeChunk(scene, "body");
        final var skinned = skinnedChunk(scene, "body", 0);
        final var other = skinnedChunk(scene, "body", 1);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var file = write(scene, List.of(rigid, nodeChunk(scene, "body"), skinned, other), lost);
        final var json = Files.readString(file.toPath());
        final var reader = SceneTestSources.animatedReader(file);
        final var chunks = SceneTestSources.readAll(reader);
        final var read = ((AnimatableReader) reader).getScene();

        assertTrue(lost.isEmpty(), lost.toString());
        assertEquals(FOUR, chunks.size());
        assertEquals(FOUR, read.getNodeCount());
        assertEquals(2, read.getSkins().size());
        assertTrue(json.contains("{\"name\":\"body\",\"children\":[2,3],\"mesh\":0,"
                + "\"translation\":[2.0,0.0,0.0]}"), json);
        assertTrue(json.contains("{\"mesh\":1,\"skin\":0}"), json);
        assertTrue(json.contains("{\"mesh\":2,\"skin\":1}"), json);
        assertTrue(json.contains("\"skeleton\":1"), json);
        assertEquals(2, chunks.stream().filter(DataChunk::isSkinAvailable).count());
    }

    /**
     * Verifies that a chunk without a node is an extra root node, which keeps its transform.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenChunkWithoutNodeInScene_addsRootNodeWithMatrix() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("a", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var scene = builder.build();
        final var chunk = new DataChunk();
        chunk.setName("loose");
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setTransform(TestTransformations.transformation(translation()));
        final var moved = nodeChunk(scene, "a");
        moved.setTransform(TestTransformations.transformation(translation()));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var file = write(scene, List.of(chunk, moved), lost);
        final var json = Files.readString(file.toPath());

        assertTrue(lost.isEmpty(), lost.toString());
        assertTrue(json.contains("\"scenes\":[{\"nodes\":[0,1]}]"), json);
        assertTrue(json.contains("{\"name\":\"loose\",\"mesh\":0,\"matrix\":[1.0,0.0,0.0,0.0,"
                + "0.0,1.0,0.0,0.0,0.0,0.0,1.0,0.0,2.0,0.0,0.0,1.0]}"), json);
        // the transform of a chunk with a node is not used
        assertTrue(json.contains("{\"name\":\"a\",\"mesh\":1}"), json);
    }

    /**
     * Verifies that 1, 4 and 8 influences per vertex, with and without a joint palette, are read back with the joints
     * of the skin.
     *
     * @param influences influences per vertex.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, FOUR, INFLUENCE_JOINTS})
    void writeChunk_whenSkinnedWithPalette_readsBackJointsOfSkin(final int influences) throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("body", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var joints = new int[INFLUENCE_JOINTS];
        final var palette = new int[INFLUENCE_JOINTS];
        for (var i = 0; i < INFLUENCE_JOINTS; i++) {
            joints[i] = builder.addNode("joint" + i, 0, NodeTransform.IDENTITY);
            palette[i] = INFLUENCE_JOINTS - 1 - i;
        }
        builder.addSkin(new SceneSkin("skin", joints, null, 0));
        final var scene = builder.build();
        final var chunk = nodeChunk(scene, "body");
        chunk.setSkin(scene.getSkins().getFirst());
        chunk.setInfluencesPerVertex(influences);
        final var vertices = TRIANGLE.length / VERTEX_FLOATS;
        final var indices = new short[vertices * influences];
        final var weights = new float[vertices * influences];
        for (var i = 0; i < indices.length; i++) {
            indices[i] = (short) (i % influences);
            weights[i] = 1.0f / influences;
        }
        chunk.setJointIndicesData(indices);
        chunk.setJointWeightsData(weights);
        chunk.setJointPalette(palette);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var reader = new GLTFReader(write(scene, List.of(chunk), lost));
        reader.setAnimationEnabled(true);
        reader.setInfluencesPerVertex(influences);
        final var read = SceneTestSources.readAll(reader).getFirst();

        assertTrue(lost.isEmpty(), lost.toString());
        final var actualJoints = read.getJointIndicesData();
        final var actualWeights = read.getJointWeightsData();
        assertEquals(vertices * influences, actualJoints.length);
        for (var v = 0; v < vertices; v++) {
            final var found = new HashSet<Integer>();
            for (var i = v * influences; i < (v + 1) * influences; i++) {
                found.add(read.getJointPalette() == null ? actualJoints[i]
                        : read.getJointPalette()[actualJoints[i]]);
                assertEquals(1.0f / influences, actualWeights[i], SCENE_ERROR);
            }
            assertEquals(IntStream.range(0, influences).mapToObj(i -> palette[i]).collect(Collectors.toSet()), found);
        }
    }

    /**
     * Verifies that joints without a common root get one, and that the inverse bind matrices are read back.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeSkins_whenJointsWithoutCommonRoot_addsNodeOverTheirRoots() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("body", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("left", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("right", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var matrices = new double[2 * MATRIX_VALUES];
        for (var i = 0; i < matrices.length; i++) {
            matrices[i] = i % MATRIX_VALUES % DIAGONAL_STEP == 0 ? 1.0 : 0.0;
        }
        matrices[12] = OFFSET;
        builder.addSkin(new SceneSkin("skin", new int[]{1, 2}, matrices, SceneSkin.NO_SKELETON_ROOT));
        final var scene = builder.build();
        final var chunk = skinnedChunk(scene, "body", 0);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var file = write(scene, List.of(chunk), lost);
        final var reader = SceneTestSources.animatedReader(file);
        SceneTestSources.readAll(reader);
        final var read = ((AnimatableReader) reader).getScene();

        assertTrue(lost.isEmpty(), lost.toString());
        assertEquals(FOUR, read.getNodeCount());
        assertEquals(2, read.getRootNodes().size());
        final var matrix = new double[MATRIX_VALUES];
        read.getSkins().getFirst().getInverseBindMatrix(0, matrix, 0);
        assertEquals(OFFSET, matrix[12], SCENE_ERROR);
    }

    /**
     * Verifies that names that a reader would not give to a chunk are reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNameDiffersFromNodeAndMeshName_reportsNames() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("named", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var scene = builder.build();
        final var writer = new Fixture().writer;
        writer.setScene(scene, new SceneReferences(scene, null));

        final var sameAsNode = writer.writeChunk(nodeChunk(scene, "named"));
        final var other = nodeChunk(scene, "named");
        other.setName("other");
        final var differsFromNode = writer.writeChunk(other);
        final var first = nodeChunk(scene, null);
        first.setName("mesh");
        final var meshName = writer.writeChunk(first);
        final var second = nodeChunk(scene, null);
        second.setName("another");
        final var differsFromMesh = writer.writeChunk(second);
        final var third = nodeChunk(scene, null);
        third.setName(null);
        final var unnamed = writer.writeChunk(third);

        assertTrue(sameAsNode.isEmpty());
        assertEquals(Set.of(GeometryFeature.NAMES), differsFromNode);
        assertTrue(meshName.isEmpty());
        assertEquals(Set.of(GeometryFeature.NAMES), differsFromMesh);
        assertTrue(unnamed.isEmpty());
    }

    /**
     * Verifies that skins and joints that cannot be written are reported, and the chunk is written rigid.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenJointsWithoutSkinOrSkinWithoutJoints_reportsSkinning() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("body", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addSkin(new SceneSkin("skin", new int[]{0}, null, SceneSkin.NO_SKELETON_ROOT));
        final var scene = builder.build();
        final var fixture = new Fixture();
        fixture.writer.setScene(scene, new SceneReferences(scene, null));
        final var noSkin = skinnedChunk(scene, "body", 0);
        noSkin.setSkin(null);
        final var noJoints = nodeChunk(scene, "body");
        noJoints.setSkin(scene.getSkins().getFirst());

        final var first = fixture.writer.writeChunk(noSkin);
        final var second = fixture.writer.writeChunk(noJoints);
        final var json = fixture.json();

        assertEquals(Set.of(GeometryFeature.SKINNING), first);
        assertEquals(Set.of(GeometryFeature.SKINNING), second);
        assertFalse(json.contains("JOINTS_0"), json);
    }

    /**
     * Verifies that the nodes with morphed meshes are those of the groups with targets.
     *
     * @throws Exception never happens.
     */
    @Test
    void morphedNodesOf_whenSeveralGroups_returnsNodesWithTargets() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("body", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var scene = builder.build();
        final var writer = new Fixture().writer;
        writer.setScene(scene, new SceneReferences(scene, null));
        final var morphed = nodeChunk(scene, "body");
        morphed.setMorphTargets(List.of(new MorphTarget("a", 0.0, null, null)));
        final var other = nodeChunk(scene, "body");
        other.setMorphTargets(List.of(new MorphTarget("b", 0.0, null, null)));

        writer.writeChunk(morphed);
        writer.writeChunk(nodeChunk(scene, "body"));
        writer.writeChunk(other);

        assertEquals(List.of(0, 2), writer.morphedNodesOf(0));
    }

    /**
     * Verifies that a scene is set only once and before the chunks.
     *
     * @throws Exception never happens.
     */
    @Test
    void setScene_whenSetTwiceOrAfterChunks_throwsIllegalStateException() throws Exception {
        final var scene = new Scene.Builder().build();
        final var references = new SceneReferences(scene, null);
        final var set = new Fixture().writer;
        set.setScene(scene, references);
        final var written = new Fixture().writer;
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        written.writeChunk(chunk);

        assertThrows(IllegalStateException.class, () -> set.setScene(scene, references));
        assertThrows(IllegalStateException.class, () -> written.setScene(scene, references));
    }

    /**
     * Verifies that without a scene there are no skins to write nor nodes to get.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeSkins_whenNoScene_writesNothing() throws Exception {
        final var fixture = new Fixture();

        assertTrue(fixture.writer.writeSkins().isEmpty());
        assertThrows(IllegalStateException.class, () -> fixture.writer.morphedNodesOf(0));
        assertFalse(fixture.json().contains("skins"));
    }

    /**
     * Verifies that morph targets are read back with their deltas and names, and that the rest weights are those of
     * the node, which replace those of the chunk.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenMorphTargets_readsBackDeltasNamesAndNodeWeights() throws Exception {
        final var scene = morphScene(NODE_WEIGHTS);
        final var chunk = morphedChunk(scene, new MorphTarget("a", 0.0, deltas(1.0f), deltas(2.0f)),
                new MorphTarget("b", 0.0, deltas(-1.0f), null));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var file = write(scene, List.of(chunk), lost);
        final var json = Files.readString(file.toPath());
        final var reader = SceneTestSources.animatedReader(file);
        final var read = SceneTestSources.readAll(reader).getFirst();
        final var readScene = ((AnimatableReader) reader).getScene();

        assertTrue(lost.isEmpty(), lost.toString());
        assertArrayEquals(NODE_WEIGHTS, readScene.getNode(0).getMorphWeights());
        assertTrue(json.contains("\"extras\":{\"targetNames\":[\"a\",\"b\"]}"), json);
        assertTrue(json.contains("\"min\":[1.0,2.0,3.0],\"max\":[7.0,8.0,9.0]"), json);
        final var targets = read.getMorphTargets();
        assertEquals(List.of("a", "b"), targets.stream().map(MorphTarget::getName).toList());
        assertArrayEquals(deltas(1.0f), targets.getFirst().getPositionDeltas());
        assertArrayEquals(deltas(2.0f), targets.getFirst().getNormalDeltas());
        assertArrayEquals(deltas(-1.0f), targets.get(1).getPositionDeltas());
    }

    /**
     * Verifies that targets with only normals share one accessor of positions without data, and that without names
     * there are no extras.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTargetsWithOnlyNormals_writesPositionsWithoutData() throws Exception {
        final var scene = morphScene(null);
        final var chunk = morphedChunk(scene, new MorphTarget(null, HALF, null, deltas(1.0f)),
                new MorphTarget(null, QUARTER, null, deltas(2.0f)));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var file = write(scene, List.of(chunk), lost);
        final var json = Files.readString(file.toPath());
        final var reader = SceneTestSources.animatedReader(file);
        final var read = SceneTestSources.readAll(reader).getFirst();
        final var readScene = ((AnimatableReader) reader).getScene();

        assertTrue(lost.isEmpty(), lost.toString());
        assertFalse(json.contains("targetNames"), json);
        assertTrue(json.contains("{\"componentType\":5126,\"count\":3,\"type\":\"VEC3\","
                + "\"min\":[0.0,0.0,0.0],\"max\":[0.0,0.0,0.0]}"), json);
        assertTrue(json.contains("\"targets\":[{\"POSITION\":3,\"NORMAL\":4},{\"POSITION\":3,\"NORMAL\":5}]"),
                json);
        assertArrayEquals(new double[]{HALF, QUARTER}, readScene.getNode(0).getMorphWeights());
        assertArrayEquals(new float[TRIANGLE.length], read.getMorphTargets().getFirst().getPositionDeltas());
        assertArrayEquals(deltas(2.0f), read.getMorphTargets().get(1).getNormalDeltas());
    }

    /**
     * Verifies that targets with only some names are written with empty names, which is reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSomeTargetsWithoutName_reportsNames() throws Exception {
        final var scene = morphScene(null);
        final var chunk = morphedChunk(scene, new MorphTarget("a", 0.0, null, null),
                new MorphTarget(null, 0.0, null, null));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = Files.readString(write(scene, List.of(chunk), lost).toPath());

        assertEquals(Set.of(GeometryFeature.NAMES), lost);
        assertTrue(json.contains("\"targetNames\":[\"a\",\"\"]"), json);
    }

    /**
     * Verifies that several primitives of a mesh have their own targets and share the weights of its node, and that
     * default weights of a chunk that differ from those of the mesh are reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSeveralMorphedPrimitives_sharesWeightsOfMesh() throws Exception {
        final var scene = morphScene(null);
        final var first = morphedChunk(scene, new MorphTarget("a", HALF, deltas(1.0f), null));
        final var second = morphedChunk(scene, new MorphTarget("a", HALF, deltas(2.0f), null));
        final var third = morphedChunk(scene, new MorphTarget("a", QUARTER, deltas(3.0f), null));
        final var same = EnumSet.noneOf(GeometryFeature.class);
        final var different = EnumSet.noneOf(GeometryFeature.class);

        final var reader = SceneTestSources.animatedReader(write(scene, List.of(first, second), same));
        final var chunks = SceneTestSources.readAll(reader);
        write(scene, List.of(first, third), different);

        assertTrue(same.isEmpty(), same.toString());
        assertEquals(1, ((AnimatableReader) reader).getScene().getNodeCount());
        assertArrayEquals(deltas(2.0f), chunks.get(1).getMorphTargets().getFirst().getPositionDeltas());
        assertEquals(Set.of(GeometryFeature.MORPH_TARGETS), different);
    }

    /**
     * Verifies that a skinned and morphed chunk keeps its skin and its targets.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSkinnedAndMorphed_readsBackBoth() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("body", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(0, new double[]{HALF});
        builder.addSkin(new SceneSkin("skin", new int[]{0}, null, 0));
        final var scene = builder.build();
        final var chunk = skinnedChunk(scene, "body", 0);
        chunk.setMorphTargets(List.of(new MorphTarget("a", 0.0, deltas(1.0f), null)));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var reader = SceneTestSources.animatedReader(write(scene, List.of(chunk), lost));
        final var read = SceneTestSources.readAll(reader).getFirst();

        assertTrue(lost.isEmpty(), lost.toString());
        assertTrue(read.isSkinAvailable());
        assertArrayEquals(deltas(1.0f), read.getMorphTargets().getFirst().getPositionDeltas());
        assertArrayEquals(new double[]{HALF},
                ((AnimatableReader) reader).getScene().getNode(0).getMorphWeights());
    }

    /**
     * Verifies that a morphed chunk without node writes its targets, with their default weights in its root node.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenMorphedChunkWithoutNode_writesWeightsOfChunk() throws Exception {
        final var scene = new Scene.Builder().build();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setMorphTargets(List.of(new MorphTarget("a", QUARTER, deltas(1.0f), null)));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var file = write(scene, List.of(chunk), lost);
        final var json = Files.readString(file.toPath());
        final var reader = SceneTestSources.animatedReader(file);
        final var read = SceneTestSources.readAll(reader).getFirst();

        assertTrue(lost.isEmpty(), lost.toString());
        assertTrue(json.contains("{\"mesh\":0,\"weights\":[0.25]}"), json);
        assertArrayEquals(deltas(1.0f), read.getMorphTargets().getFirst().getPositionDeltas());
    }

    /**
     * Verifies that deltas that are not finite are written as zero and reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNonFiniteDeltas_writesZeroAndReportsMorphTargets() throws Exception {
        final var scene = morphScene(null);
        final var positions = deltas(1.0f);
        positions[0] = Float.NaN;
        final var normals = deltas(2.0f);
        normals[1] = Float.POSITIVE_INFINITY;
        final var chunk = morphedChunk(scene, new MorphTarget("a", 0.0, positions, normals));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var reader = SceneTestSources.animatedReader(write(scene, List.of(chunk), lost));
        final var target = SceneTestSources.readAll(reader).getFirst().getMorphTargets().getFirst();

        assertEquals(Set.of(GeometryFeature.MORPH_TARGETS), lost);
        assertEquals(0.0f, target.getPositionDeltas()[0]);
        assertEquals(0.0f, target.getNormalDeltas()[1]);
    }

    /**
     * Verifies that deltas of normals are not written for a chunk without normals, which is reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNormalDeltasWithoutNormals_reportsMorphTargets() throws Exception {
        final var scene = morphScene(null);
        final var chunk = morphedChunk(scene, new MorphTarget("a", 0.0, deltas(1.0f), deltas(2.0f)));
        chunk.setNormalsData(null);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = Files.readString(write(scene, List.of(chunk), lost).toPath());

        assertEquals(Set.of(GeometryFeature.MORPH_TARGETS), lost);
        assertFalse(json.contains("NORMAL"), json);
    }

    /**
     * Verifies that the targets of a chunk without node whose transform has to be applied are lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTransformAppliedToMorphedChunk_reportsMorphTargets() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setMorphTargets(List.of(new MorphTarget("a", 0.0, deltas(1.0f), null)));
        final var shear = new double[]{1, 1, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        chunk.setTransform(TestTransformations.transformation(shear));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = Files.readString(write(new Scene.Builder().build(), List.of(chunk), lost).toPath());

        assertEquals(Set.of(GeometryFeature.MORPH_TARGETS), lost);
        assertFalse(json.contains("targets"), json);
    }

    /**
     * Verifies that a chunk with a number of targets other than the number of weights of its node is rejected.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTargetsAreNotAsManyAsWeights_throwsGeometryDataException() throws Exception {
        final var scene = morphScene(NODE_WEIGHTS);
        final var chunk = morphedChunk(scene, new MorphTarget("a", 0.0, null, null));
        final var writer = new Fixture().writer;
        writer.setScene(scene, new SceneReferences(scene, null));

        assertThrows(GeometryDataException.class, () -> writer.writeChunk(chunk));
    }

    /**
     * Verifies that the weights of a node whose chunks do not have targets are not written, which is reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeSkins_whenNodeWeightsWithoutMorphTargets_reportsMorphTargets() throws Exception {
        final var scene = morphScene(NODE_WEIGHTS);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var json = Files.readString(write(scene, List.of(nodeChunk(scene, "body")), lost).toPath());

        assertEquals(Set.of(GeometryFeature.MORPH_TARGETS), lost);
        assertFalse(json.contains("weights"), json);
    }

    /**
     * Verifies that without a scene the morph targets of a chunk do not change the document.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenMorphTargetsWithoutScene_ignoresThem() throws Exception {
        final var plain = new Fixture();
        final var morphed = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        plain.writer.writeChunk(chunk);
        chunk.setMorphTargets(List.of(new MorphTarget("a", HALF, deltas(1.0f), null)));
        morphed.writer.writeChunk(chunk);

        assertEquals(plain.json(), morphed.json());
        assertArrayEquals(plain.data.toByteArray(), morphed.data.toByteArray());
    }

    /**
     * Writes a chunk with a transform and gets the JSON.
     *
     * @param transformation transform of the chunk.
     * @return JSON of the document.
     * @throws Exception never happens.
     */
    private static String writeWithTransform(final ProjectiveTransformation3D transformation)
            throws Exception {
        final var fixture = new Fixture();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setTransform(transformation);
        fixture.writer.writeChunk(chunk);
        return fixture.json();
    }

    /**
     * Gets the values of a translation along X.
     *
     * @return 16 values in row-major order.
     */
    private static double[] translation() {
        return new double[]{1, 0, 0, OFFSET, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    /**
     * Creates a triangle placed by the node of a scene with a name, or the node without name.
     *
     * @param scene scene.
     * @param name  name of the node, which is also that of the chunk, or null.
     * @return a new chunk.
     */
    private static DataChunk nodeChunk(final Scene scene, final String name) {
        final var chunk = new DataChunk();
        chunk.setName(name);
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setNode(scene.getNodes().stream().filter(n -> Objects.equals(name, n.getName())).findFirst()
                .orElseThrow());
        return chunk;
    }

    /**
     * Creates a triangle deformed by the first joint of a skin.
     *
     * @param scene scene.
     * @param name  name of the node and of the chunk.
     * @param skin  index of the skin.
     * @return a new chunk.
     */
    private static DataChunk skinnedChunk(final Scene scene, final String name, final int skin) {
        final var chunk = nodeChunk(scene, name);
        chunk.setSkin(scene.getSkins().get(skin));
        chunk.setInfluencesPerVertex(1);
        chunk.setJointIndicesData(new short[]{0, 0, 0});
        chunk.setJointWeightsData(new float[]{1.0f, 1.0f, 1.0f});
        return chunk;
    }

    /**
     * Creates a scene with one node called "body".
     *
     * @param weights morph weights of the node, or null.
     * @return a new scene.
     */
    private static Scene morphScene(final double[] weights) {
        final var builder = new Scene.Builder();
        builder.addNode("body", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(0, weights);
        return builder.build();
    }

    /**
     * Creates a triangle with normals and morph targets placed by the node of a {@link #morphScene(double[])}.
     *
     * @param scene   scene.
     * @param targets morph targets.
     * @return a new chunk.
     */
    private static DataChunk morphedChunk(final Scene scene, final MorphTarget... targets) {
        final var chunk = nodeChunk(scene, "body");
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setMorphTargets(List.of(targets));
        return chunk;
    }

    /**
     * Creates the deltas of the three vertices of a triangle: 1 to 9 times a factor.
     *
     * @param factor factor.
     * @return deltas.
     */
    private static float[] deltas(final float factor) {
        final var result = new float[TRIANGLE.length];
        for (var i = 0; i < result.length; i++) {
            result[i] = factor * (i + 1);
        }
        return result;
    }

    /**
     * Writes a document with a scene to a file and its buffers.
     *
     * @param scene  scene.
     * @param chunks chunks.
     * @param lost   receives the lost features.
     * @return the JSON file.
     * @throws Exception if it cannot be written.
     */
    private File write(final Scene scene, final List<DataChunk> chunks, final Set<GeometryFeature> lost)
            throws Exception {
        final var streams = new ArrayList<OutputStream>();
        final var output = new GLTFBufferOutput.SeparateOutput(index -> {
            final var stream = new FileOutputStream(new File(folder, "b" + index + ".bin"));
            streams.add(stream);
            return stream;
        }, Integer.MAX_VALUE);
        final var writer = new GLTFChunkWriter(output, new GLTFMaterialWriter());
        lost.addAll(writer.setScene(scene, new SceneReferences(scene, null)));
        for (final var chunk : chunks) {
            lost.addAll(writer.writeChunk(chunk));
        }
        lost.addAll(writer.writeSkins());
        output.align();
        writer.alignBufferLengths();
        for (final var stream : streams) {
            stream.close();
        }
        final var file = new File(folder, SCENE_FILE);
        try (final var out = new FileOutputStream(file)) {
            writer.writeDocument(out, new GLTFChunkWriter.BufferUris() {
                /**
                 * Gives a URI to every buffer.
                 *
                 * @param bufferIndex index of the buffer.
                 * @return always true.
                 */
                @Override
                public boolean hasUri(final int bufferIndex) {
                    return true;
                }

                /**
                 * Writes the name of the file.
                 *
                 * @param bufferIndex index of the buffer.
                 * @param stream      destination.
                 * @throws IOException if it cannot be written.
                 */
                @Override
                public void writeUri(final int bufferIndex, final OutputStream stream) throws IOException {
                    stream.write(("b" + bufferIndex + ".bin").getBytes(StandardCharsets.UTF_8));
                }
            });
        }
        return file;
    }

    /**
     * Creates a chunk of triangles with a number of vertices and many indices.
     *
     * @param vertices number of vertices.
     * @return a new chunk.
     */
    private static DataChunk manyTriangles(final int vertices) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[vertices * 3]);
        final var indices = new int[MANY_TRIANGLES * 3];
        for (var i = 0; i < indices.length; i++) {
            indices[i] = i % vertices;
        }
        indices[indices.length - 1] = vertices - 1;
        chunk.setIndicesData(indices);
        return chunk;
    }

    /**
     * Reads an unsigned short.
     *
     * @param bin    buffer.
     * @param offset offset in bytes.
     * @return value from 0 to 65535.
     */
    private static int ushort(final ByteBuffer bin, final int offset) {
        return bin.getShort(offset) & USHORT_MASK;
    }

    /**
     * Gets the linear value of an 8-bit sRGB level as an unsigned short.
     *
     * @param level level from 0 to 255.
     * @return value from 0 to 65535.
     */
    private static int linear(final int level) {
        return Math.round(SRGBColors.toLinear((short) level) * MAX_UNSIGNED_SHORT);
    }

    /**
     * Reads floats.
     *
     * @param bin    buffer.
     * @param offset offset in bytes.
     * @param count  number of floats.
     * @return values.
     */
    private static float[] floats(final ByteBuffer bin, final int offset, final int count) {
        final var result = new float[count];
        for (var i = 0; i < count; i++) {
            result[i] = bin.getFloat(offset + i * FLOAT_BYTES);
        }
        return result;
    }

    /**
     * Writer over an in-memory buffer.
     */
    private static final class Fixture {

        /**
         * Destination of the binary data.
         */
        private final ByteArrayOutputStream data = new ByteArrayOutputStream();

        /**
         * Output over {@link #data}.
         */
        private final GLTFBufferOutput.FileOutput out = new GLTFBufferOutput.FileOutput(data);

        /**
         * Writer of the chunks.
         */
        private final GLTFChunkWriter writer = new GLTFChunkWriter(out, new GLTFMaterialWriter());

        /**
         * Gets the JSON of the document.
         *
         * @return JSON text.
         * @throws IOException never happens.
         */
        String json() throws IOException {
            final var stream = new ByteArrayOutputStream();
            writer.writeDocument(stream);
            return stream.toString(StandardCharsets.UTF_8);
        }

        /**
         * Gets the binary data written so far.
         *
         * @return little-endian view of the data.
         */
        ByteBuffer bin() {
            return ByteBuffer.wrap(data.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        }
    }
}
