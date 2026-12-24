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
package com.irurueta.geometry.io.internal.dxf;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.TestFiles;
import com.irurueta.geometry.io.internal.core.IndexedChunkBuilder;
import com.irurueta.geometry.io.internal.core.StagedScene;
import com.irurueta.geometry.io.internal.dxf.DXFTestFile.Encoding;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleConsumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link DXFEntityReader}.
 */
class DXFEntityReaderTest {

    /**
     * Tolerance used to compare coordinates.
     */
    private static final float ABSOLUTE_ERROR = 1e-4f;

    /**
     * Maximum number of vertices of a chunk, high enough not to split any.
     */
    private static final int MAX_VERTICES = 1_000_000;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDS = 3;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Number of triangles of a quad and a triangle.
     */
    private static final int THREE_TRIANGLES = 3;

    /**
     * Number of triangles of a polygon of 6 corners.
     */
    private static final int HEXAGON_TRIANGLES = 4;

    /**
     * Number of triangles of two quads.
     */
    private static final int FOUR_TRIANGLES = 4;

    /**
     * Number of vertices of two quads that share an edge, once joined.
     */
    private static final int JOINED_VERTICES = 6;

    /**
     * Number of triangles of the 3DFACE quads of the sample {@code assimp-PinkEggFromLW.dxf}.
     */
    private static final int PINK_EGG_TRIANGLES = 576;

    /**
     * Number of nested blocks that exceed the limit.
     */
    private static final int TOO_DEEP = DXFEntityReader.MAX_DEPTH + 6;

    /**
     * Number of nested blocks that are within the limit.
     */
    private static final int DEEP_ENOUGH = 20;

    /**
     * Number of faces that make the progress be notified.
     */
    private static final int MANY_FACES = 1000;

    /**
     * Number of bytes between the lengths of the truncated files.
     */
    private static final int CUT_STEP = 7;

    /**
     * Number of chunks of three entities.
     */
    private static final int THREE_CHUNKS = 3;

    /**
     * Number of chunks of the file with an array.
     */
    private static final int ARRAY_CHUNKS = 8;

    /**
     * Number of chunks of the file with nested inserts.
     */
    private static final int NESTED_CHUNKS = 7;

    /**
     * Number of layers whose faces are interleaved.
     */
    private static final int MANY_LAYERS = 40;

    /**
     * Number of faces of each of the interleaved layers.
     */
    private static final int FACES_PER_LAYER = 60;

    /**
     * Small limit of the memory of the buffers, exceeded many times by the interleaved layers.
     */
    private static final long SMALL_LIMIT = 4096L;

    /**
     * Limit of the memory of the buffers that is exceeded by every value.
     */
    private static final long TINY_LIMIT = 1L;

    /**
     * Red colour.
     */
    private static final int RED = 0xFF0000;

    /**
     * Green colour.
     */
    private static final int GREEN = 0x00FF00;

    /**
     * Blue colour.
     */
    private static final int BLUE = 0x0000FF;

    /**
     * White colour.
     */
    private static final int WHITE = 0xFFFFFF;

    /**
     * Colour of a layer given as true colour.
     */
    private static final int LAYER_TRUE_COLOR = 0x102030;

    /**
     * Colour of an entity given as true colour.
     */
    private static final int ENTITY_TRUE_COLOR = 0x112233;

    /**
     * Value that stands for no material.
     */
    private static final int NONE = -1;

    /**
     * A triangle.
     */
    private static final double[] TRIANGLE = {0, 0, 0, 1, 0, 0, 0, 1, 0};

    /**
     * A quadrilateral.
     */
    private static final double[] QUAD = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * A quadrilateral that shares an edge with {@link #QUAD}.
     */
    private static final double[] NEXT_QUAD = {1, 0, 0, 2, 0, 0, 2, 1, 0, 1, 1, 0};

    /**
     * A quadrilateral whose last two corners are equal, so it is a triangle.
     */
    private static final double[] DEGENERATE_QUAD = {0, 0, 1, 1, 0, 1, 0, 1, 1, 0, 1, 1};

    /**
     * Point of the origin.
     */
    private static final double[] ORIGIN = {0, 0, 0};

    /**
     * Start of the section of entities.
     */
    private static final String ENTITIES = "0 SECTION\n2 ENTITIES\n";

    /**
     * Start of the section of blocks.
     */
    private static final String BLOCKS = "0 SECTION\n2 BLOCKS\n";

    /**
     * End of a section.
     */
    private static final String END = "0 ENDSEC\n";

    /**
     * End of the file.
     */
    private static final String EOF = "0 EOF\n";

    /**
     * Table of layers with the layer {@code L}, in red.
     */
    private static final String LAYER_L = "0 SECTION\n2 TABLES\n0 TABLE\n2 LAYER\n0 LAYER\n2 L\n62 1\n0 ENDTAB\n"
            + END;

    /**
     * A polyface mesh, up to its vertices.
     */
    private static final String POLYFACE = "0 POLYLINE\n8 P\n66 1\n70 64\n";

    /**
     * Table of layers with every kind of colour.
     */
    private static final String LAYERS = """
            0 SECTION
            2 TABLES
            0 TABLE
            2 LTYPE
            0 LTYPE
            2 CONTINUOUS
            0 ENDTAB
            0 TABLE
            2 LAYER
            0 LAYER
            2 Red
            70 0
            62 1
            0 LAYER
            2 Off
            62 -5
            0 LAYER
            2 Rich
            62 3
            420 1056816
            0 LAYER
            2 Plain
            0 LAYER
            2 Weird
            62 0
            0 ENDTAB
            0 ENDSEC
            """;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Checks a triangle with all the encodings: it has the name of the layer and no material.
     *
     * @param encoding encoding.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void read_whenTriangle_returnsOneTriangle(final Encoding encoding) throws IOException, GeometryDataException {
        final var chunks = read(entities(DXFTestFile.face("L1", TRIANGLE)), encoding);

        assertEquals(1, chunks.size());
        assertEquals("L1", chunks.get(0).getName());
        assertEquals(1, triangles(chunks));
        assertEquals(TRIANGLE_VERTICES, chunks.get(0).getVerticesCoordinatesData().length / COORDS);
        assertNull(chunks.get(0).getMaterial());
    }

    /**
     * Checks a quad and a triangle written as a quad whose last corners are equal, with all the encodings.
     *
     * @param encoding encoding.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void read_whenQuadAndDegenerateQuad_returnsThreeTriangles(final Encoding encoding)
            throws IOException, GeometryDataException {
        final var chunks = read(entities(DXFTestFile.face("0", QUAD) + DXFTestFile.face("0", DEGENERATE_QUAD)),
                encoding);

        assertEquals(1, chunks.size());
        assertEquals(THREE_TRIANGLES, triangles(chunks));
    }

    /**
     * Checks that the equal corners of consecutive faces are joined.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenConsecutiveQuadsShareAnEdge_joinsTheirVertices() throws IOException, GeometryDataException {
        final var chunks = read(entities(DXFTestFile.face("0", QUAD) + DXFTestFile.face("0", NEXT_QUAD)),
                Encoding.TEXT);

        assertEquals(FOUR_TRIANGLES, triangles(chunks));
        assertEquals(JOINED_VERTICES, chunks.get(0).getVerticesCoordinatesData().length / COORDS);
    }

    /**
     * Checks that faces of several layers give a chunk for each one, however they are interleaved.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenInterleavedLayers_returnsOneChunkForEachLayer() throws IOException, GeometryDataException {
        final var chunks = read(entities(DXFTestFile.face("A", TRIANGLE) + DXFTestFile.face("B", TRIANGLE)
                + DXFTestFile.face("A", TRIANGLE)), Encoding.TEXT);

        assertEquals(2, chunks.size());
        assertEquals("A", chunks.get(0).getName());
        assertEquals(2, triangles(List.of(chunks.get(0))));
        assertEquals("B", chunks.get(1).getName());
        assertEquals(1, triangles(List.of(chunks.get(1))));
    }

    /**
     * Checks that releasing the buffers of many interleaved layers, again and again, gives the same chunks as
     * keeping them: every face is there and each layer is still one chunk.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenManyInterleavedLayersExceedTheLimit_returnsAllTheirFaces() throws IOException, GeometryDataException {
        final var body = new StringBuilder();
        for (var i = 0; i < FACES_PER_LAYER; i++) {
            for (var layer = 0; layer < MANY_LAYERS; layer++) {
                body.append(DXFTestFile.face("L" + layer, QUAD)).append(DXFTestFile.face("L" + layer, NEXT_QUAD));
            }
        }
        final var file = entities(body.toString()).write(folder, "layers.dxf", Encoding.TEXT);
        final var expected = readFile(file, true);

        for (final var limit : new long[]{SMALL_LIMIT, TINY_LIMIT}) {
            final var chunks = readFile(file, limit);

            assertEquals(MANY_LAYERS, chunks.size());
            for (var layer = 0; layer < MANY_LAYERS; layer++) {
                final var chunk = chunks.get(layer);
                assertEquals("L" + layer, chunk.getName());
                assertEquals(FOUR_TRIANGLES * FACES_PER_LAYER, triangles(List.of(chunk)));
                assertEquals(JOINED_VERTICES, chunk.getVerticesCoordinatesData().length / COORDS);
                assertArrayEquals(expected.get(layer).getVerticesCoordinatesData(),
                        chunk.getVerticesCoordinatesData());
                assertArrayEquals(expected.get(layer).getIndicesData(), chunk.getIndicesData());
            }
        }
    }

    /**
     * Checks the colours of the layers, with names that ignore the case.
     *
     * @param encoding encoding.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void read_whenLayersAreDefined_usesTheirColors(final Encoding encoding) throws IOException, GeometryDataException {
        final var content = DXFTestFile.of(LAYERS, ENTITIES, DXFTestFile.face("RED", TRIANGLE),
                DXFTestFile.face("off", TRIANGLE), DXFTestFile.face("rich", TRIANGLE),
                DXFTestFile.face("Plain", TRIANGLE), DXFTestFile.face("Weird", TRIANGLE),
                DXFTestFile.face("Missing", TRIANGLE), END, EOF);
        final var chunks = read(content, encoding);

        assertColors(chunks, new int[]{RED, BLUE, LAYER_TRUE_COLOR, WHITE, WHITE, NONE});
    }

    /**
     * Checks that the colour of an entity wins over the one of its layer, and the true colour over both.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenEntityHasColor_usesItInsteadOfTheLayer() throws IOException, GeometryDataException {
        final var content = DXFTestFile.of(LAYER_L, ENTITIES,
                DXFTestFile.face("L", TRIANGLE), "62 3",
                DXFTestFile.face("L", TRIANGLE), "62 256",
                DXFTestFile.face("L", TRIANGLE), "62 3", "420 1122867",
                DXFTestFile.face("L", TRIANGLE), "62 999",
                END, EOF);
        final var chunks = read(content, Encoding.BINARY_NARROW);

        assertColors(chunks, new int[]{GREEN, RED, ENTITY_TRUE_COLOR});
        assertEquals(2, triangles(List.of(chunks.get(1))));
    }

    /**
     * Checks a polyface mesh with an invisible edge, a line and a point, with all the encodings.
     *
     * @param encoding encoding.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void read_whenPolyfaceMesh_returnsItsFaces(final Encoding encoding) throws IOException, GeometryDataException {
        final var body = POLYFACE + vertex(new double[]{0, 0, 0}) + vertex(new double[]{1, 0, 0})
                + vertex(new double[]{1, 1, 0}) + vertex(new double[]{0, 1, 0})
                + faceVertex(new int[]{1, 2, 3, 4}) + faceVertex(new int[]{-1, 3, 4, 0})
                + faceVertex(new int[]{1, -2, 0, 0}) + faceVertex(new int[]{4, 0, 0, 0})
                + faceVertex(new int[]{0, 0, 0, 0}) + "0 SEQEND\n";
        final var chunks = read(entities(body), encoding);

        assertEquals("P", chunks.get(0).getName());
        assertEquals(THREE_TRIANGLES, triangles(chunks));
        assertEquals(List.of(PrimitiveType.TRIANGLES, PrimitiveType.LINES, PrimitiveType.POINTS), types(chunks));
    }

    /**
     * Checks that polylines that are not polyface meshes are skipped, and that a polyface mesh without
     * {@code SEQEND} is ended by the next entity.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenPolylineIsNotPolyfaceOrHasNoSeqend_skipsItOrEndsIt() throws IOException, GeometryDataException {
        final var body = "0 POLYLINE\n8 0\n70 8\n0 VERTEX\n10 1.0\n20 1.0\n30 1.0\n70 32\n0 SEQEND\n"
                + "0 POLYLINE\n8 0\n70 64\n" + vertex(new double[]{0, 0, 0}) + vertex(new double[]{1, 0, 0})
                + vertex(new double[]{0, 1, 0}) + faceVertex(new int[]{1, 2, 3, 0})
                + DXFTestFile.face("F", TRIANGLE);
        final var chunks = read(entities(body), Encoding.TEXT);

        assertEquals(2, chunks.size());
        assertEquals(2, triangles(chunks));
    }

    /**
     * Checks the wrong indices of polyface meshes.
     */
    @Test
    void read_whenPolyfaceIndexIsOutOfRange_throwsGeometryDataException() {
        final var content = entities("0 POLYLINE\n8 0\n70 64\n" + vertex(new double[]{0, 0, 0})
                + vertex(new double[]{1, 0, 0}) + vertex(new double[]{0, 1, 0})
                + faceVertex(new int[]{1, 2, 4, 0}));

        assertThrows(GeometryDataException.class, () -> read(content, Encoding.TEXT));
    }

    /**
     * Checks a {@code MESH} with triangles, a quad, a line and a point, with all the encodings.
     *
     * @param encoding encoding.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void read_whenMesh_returnsItsFaces(final Encoding encoding) throws IOException, GeometryDataException {
        final var content = entities(mesh(new int[]{4, 15}, new int[]{4, 0, 1, 2, 3, 3, 0, 2, 3, 2, 0, 1, 1, 2, 0}));
        final var chunks = read(content, encoding);

        assertEquals("M", chunks.get(0).getName());
        assertEquals(THREE_TRIANGLES, triangles(chunks));
        assertEquals(List.of(PrimitiveType.TRIANGLES, PrimitiveType.LINES, PrimitiveType.POINTS), types(chunks));
    }

    /**
     * Checks a {@code MESH} with a face of 6 corners, more than the array of corners starts with.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenMeshFaceHasManyCorners_triangulatesIt() throws IOException, GeometryDataException {
        final var content = entities(mesh(new int[]{6, 7}, new int[]{6, 0, 1, 3, 5, 4, 2}));
        final var chunks = read(content, Encoding.TEXT);

        assertEquals(HEXAGON_TRIANGLES, triangles(chunks));
    }

    /**
     * Checks that the groups that follow the list of faces of a {@code MESH} (edges, creases and overrides) are
     * ignored, as is a {@code MESH} of the paper space.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenMeshHasEdgesAndOverrides_ignoresThem() throws IOException, GeometryDataException {
        final var content = entities(mesh(new int[]{3, 4}, new int[]{3, 0, 1, 2})
                + "94 1\n90 0\n90 1\n95 1\n140 1.0\n90 1\n91 1\n92 2\n90 0\n"
                + "0 MESH\n8 M\n67 1\n92 3\n10 0.0\n20 0.0\n30 0.0\n93 4\n90 3\n90 0\n90 0\n90 0\n");
        final var chunks = read(content, Encoding.TEXT);

        assertEquals(1, chunks.size());
        assertEquals(1, triangles(chunks));
    }

    /**
     * Checks the errors of a {@code MESH}.
     */
    @Test
    void read_whenMeshIsWrong_throwsGeometryDataException() {
        final var sizes = new int[]{3, 4};
        final var indexTooHigh = entities(mesh(sizes, new int[]{3, 0, 1, 3}));
        final var negativeIndex = entities(mesh(sizes, new int[]{3, 0, 1, -1}));
        final var truncatedList = entities(mesh(new int[]{3, 8}, new int[]{3, 0, 1, 2}));
        final var negativeCorners = entities(mesh(new int[]{3, 1}, new int[]{-1}));
        final var negativeVertices = entities(mesh(new int[]{-1, 0}, new int[0]));

        assertThrows(GeometryDataException.class, () -> read(indexTooHigh, Encoding.TEXT));
        assertThrows(GeometryDataException.class, () -> read(negativeIndex, Encoding.TEXT));
        assertThrows(GeometryDataException.class, () -> read(truncatedList, Encoding.TEXT));
        assertThrows(GeometryDataException.class, () -> read(negativeCorners, Encoding.TEXT));
        assertThrows(GeometryDataException.class, () -> read(negativeVertices, Encoding.TEXT));
    }

    /**
     * Checks the translation, scale, rotation and base point of an insert, with all the encodings.
     *
     * @param encoding encoding.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void read_whenInsert_appliesItsTransform(final Encoding encoding) throws IOException, GeometryDataException {
        final var content = DXFTestFile.of(BLOCKS,
                DXFTestFile.block("B", new double[]{1, 0, 0}, DXFTestFile.face("0", TRIANGLE)), END,
                ENTITIES,
                DXFTestFile.insert("B", new double[]{10, 20, 30}),
                DXFTestFile.insert("b", ORIGIN, "41 2.0", "42 3.0", "43 4.0"),
                DXFTestFile.insert("B", ORIGIN, "50 90.0"),
                END, EOF);
        final var chunks = read(content, encoding);

        assertBounds(chunks, new float[][]{{9, 20, 30, 10, 21, 30}, {-2, 0, 0, 0, 3, 0}, {-1, -1, 0, 0, 0, 0}});
    }

    /**
     * Checks that a negative scale mirrors the block and keeps the winding of its faces.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenInsertIsMirrored_keepsTheOrientationOfTheFaces() throws IOException, GeometryDataException {
        final var content = DXFTestFile.of(BLOCKS, DXFTestFile.block("B", ORIGIN, DXFTestFile.face("0", TRIANGLE)),
                END, ENTITIES, DXFTestFile.insert("B", ORIGIN, "41 -1.0"), END, EOF);
        final var chunks = read(content, Encoding.TEXT);

        assertBounds(chunks, new float[][]{{-1, 0, 0, 0, 1, 0}});
        assertTrue(signedAreaZ(chunks.get(0)) > 0.0f);
    }

    /**
     * Checks an array of an insert, and another one that is rotated.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenInsertIsAnArray_returnsAnInstanceForEachCell() throws IOException, GeometryDataException {
        final var content = DXFTestFile.of(BLOCKS, DXFTestFile.block("B", ORIGIN, DXFTestFile.face("0", TRIANGLE)),
                END, ENTITIES,
                DXFTestFile.insert("B", ORIGIN, "70 2", "71 3", "44 5.0", "45 7.0"),
                DXFTestFile.insert("B", ORIGIN, "70 2", "44 5.0", "50 90.0"),
                END, EOF);
        final var chunks = read(content, Encoding.BINARY_WIDE);

        assertEquals(ARRAY_CHUNKS, chunks.size());
        assertBounds(chunks, new float[][]{
            {0, 0, 0, 1, 1, 0}, {5, 0, 0, 6, 1, 0}, {0, 7, 0, 1, 8, 0}, {5, 7, 0, 6, 8, 0}, {0, 14, 0, 1, 15, 0},
            {5, 14, 0, 6, 15, 0}, {-1, 0, 0, 0, 1, 0}, {-1, 5, 0, 0, 6, 0}});
    }

    /**
     * Checks the extrusion of an insert, with both branches of the arbitrary axis algorithm and a null vector.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenInsertHasExtrusion_usesTheArbitraryAxisAlgorithm() throws IOException, GeometryDataException {
        final var content = DXFTestFile.of(BLOCKS, DXFTestFile.block("B", ORIGIN, DXFTestFile.face("0", TRIANGLE)),
                END, ENTITIES,
                DXFTestFile.insert("B", new double[]{1, 2, 3}, "210 0.0", "220 0.0", "230 -1.0"),
                DXFTestFile.insert("B", ORIGIN, "210 1.0", "220 0.0", "230 0.0"),
                DXFTestFile.insert("B", ORIGIN, "210 0.0", "220 0.0", "230 0.0"),
                END, EOF);
        final var chunks = read(content, Encoding.TEXT);

        assertEquals(THREE_CHUNKS, chunks.size());
        assertBounds(chunks, new float[][]{{-2, 2, -3, -1, 3, -3}, {0, 0, 0, 0, 1, 1}, {0, 0, 0, 1, 1, 0}});
    }

    /**
     * Checks nested inserts, whose transforms compose, and the colour of the entities that take the one of their
     * block.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenInsertsAreNested_composesTransformsAndColors() throws IOException, GeometryDataException {
        final var byBlockFace = DXFTestFile.face("0", TRIANGLE) + "62 0\n";
        final var content = DXFTestFile.of(LAYER_L, BLOCKS,
                DXFTestFile.block("INNER", ORIGIN, byBlockFace),
                DXFTestFile.block("OUTER", ORIGIN, DXFTestFile.insert("INNER", new double[]{1, 0, 0}, "62 0",
                        "41 2.0") + byBlockFace),
                END, ENTITIES,
                DXFTestFile.insert("OUTER", new double[]{0, 10, 0}, "62 3"),
                DXFTestFile.insert("OUTER", new double[]{0, 20, 0}, "62 256", "8 L"),
                DXFTestFile.insert("OUTER", new double[]{0, 30, 0}),
                byBlockFace,
                END, EOF);
        final var chunks = read(content, Encoding.TEXT);

        assertEquals(NESTED_CHUNKS, chunks.size());
        assertColors(chunks, new int[]{NONE, GREEN, GREEN, RED, RED, NONE, NONE});
        assertBounds(chunks, new float[][]{
            {0, 0, 0, 1, 1, 0}, {0, 10, 0, 1, 11, 0}, {1, 10, 0, 3, 11, 0}, {0, 20, 0, 1, 21, 0},
            {1, 20, 0, 3, 21, 0}, {0, 30, 0, 1, 31, 0}, {1, 30, 0, 3, 31, 0}});
    }

    /**
     * Checks that an insert of a block that does not exist, and a block that is never inserted, give nothing.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenBlockIsMissingOrUnused_returnsNothing() throws IOException, GeometryDataException {
        final var content = DXFTestFile.of(BLOCKS,
                DXFTestFile.block("UNUSED", ORIGIN, DXFTestFile.face("0", TRIANGLE)),
                DXFTestFile.block("EMPTY", ORIGIN, ""), END,
                ENTITIES, DXFTestFile.insert("NOPE", ORIGIN), DXFTestFile.insert("EMPTY", ORIGIN), END, EOF);

        assertEquals(0, read(content, Encoding.TEXT).size());
    }

    /**
     * Checks that a cycle of inserts is an error.
     */
    @Test
    void read_whenInsertsHaveACycle_throwsGeometryDataException() {
        final var content = DXFTestFile.of(BLOCKS,
                DXFTestFile.block("A", ORIGIN, DXFTestFile.insert("B", ORIGIN) + DXFTestFile.face("0", TRIANGLE)),
                DXFTestFile.block("B", ORIGIN, DXFTestFile.insert("A", ORIGIN)), END,
                ENTITIES, DXFTestFile.insert("A", ORIGIN), END, EOF);
        final var self = DXFTestFile.of(BLOCKS, DXFTestFile.block("S", ORIGIN, DXFTestFile.insert("S", ORIGIN)), END,
                ENTITIES, DXFTestFile.insert("S", ORIGIN), END, EOF);

        assertThrows(GeometryDataException.class, () -> read(content, Encoding.TEXT));
        assertThrows(GeometryDataException.class, () -> read(self, Encoding.TEXT));
    }

    /**
     * Checks the limit of the depth of nested inserts.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenInsertsAreNestedTooDeeply_throwsGeometryDataException() throws IOException, GeometryDataException {
        assertEquals(1, read(chain(DEEP_ENOUGH), Encoding.TEXT).size());
        assertThrows(GeometryDataException.class, () -> read(chain(TOO_DEEP), Encoding.TEXT));
    }

    /**
     * Checks the limit of the number of instances, even if the block that is inserted is empty.
     */
    @Test
    void read_whenArrayHasTooManyCells_throwsGeometryDataException() {
        final var content = DXFTestFile.of(BLOCKS, DXFTestFile.block("E", ORIGIN, ""), END, ENTITIES,
                DXFTestFile.insert("E", ORIGIN, "70 2000", "71 1000"), END, EOF);

        assertThrows(GeometryDataException.class, () -> read(content, Encoding.TEXT));
    }

    /**
     * Checks that unknown entities, comments, other sections and the paper space are skipped.
     *
     * @param encoding encoding.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void read_whenUnknownEntitiesAndComments_skipsThem(final Encoding encoding)
            throws IOException, GeometryDataException {
        final var content = DXFTestFile.of("999 comment", "0 SECTION", "2 HEADER", "9 $ACADVER", "1 AC1009", END,
                "999 another comment", ENTITIES,
                "0 LINE", "8 0", "10 5.0", "20 5.0", "30 5.0", "11 6.0", "21 6.0", "31 6.0",
                "0 CIRCLE", "10 1.0", "40 2.0",
                "999 comment in an entity",
                DXFTestFile.face("0", TRIANGLE),
                DXFTestFile.face("PAPER", TRIANGLE), "67 1",
                "0 INSERT", "2 X", "67 1",
                "0 TEXT", "1 hello",
                END, "0 SECTION", "2 OBJECTS", "0 DICTIONARY", END, EOF);
        final var chunks = read(content, encoding);

        assertEquals(1, chunks.size());
        assertEquals(1, triangles(chunks));
    }

    /**
     * Checks that a file that does not have {@code EOF} but closes its sections is read, and one that does not
     * close them is truncated.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenSectionIsNotClosed_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var closed = DXFTestFile.of(ENTITIES, DXFTestFile.face("0", TRIANGLE), END);
        final var open = DXFTestFile.of(ENTITIES, DXFTestFile.face("0", TRIANGLE));

        assertEquals(1, read(closed, Encoding.TEXT).size());
        assertThrows(GeometryDataException.class, () -> read(open, Encoding.TEXT));
        assertThrows(GeometryDataException.class, () -> read(open, Encoding.BINARY_WIDE));
    }

    /**
     * Checks that files cut anywhere are either read or a {@link GeometryDataException}, and some are errors.
     *
     * @param encoding encoding.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void read_whenFileIsTruncated_throwsGeometryDataException(final Encoding encoding) throws IOException {
        final var bytes = entities(DXFTestFile.face("0", QUAD) + "62 3\n" + DXFTestFile.face("1", TRIANGLE))
                .encode(encoding);
        var failures = 0;
        for (var length = 0; length < bytes.length; length += CUT_STEP) {
            final var file = folder.resolve("cut-" + encoding + "-" + length + ".dxf");
            Files.write(file, Arrays.copyOf(bytes, length));
            try {
                readFile(file.toFile(), false);
            } catch (final GeometryDataException e) {
                failures++;
            }
        }
        assertTrue(failures > 0);
    }

    /**
     * Checks the errors of a face.
     */
    @Test
    void read_whenFaceHasTwoCorners_throwsGeometryDataException() {
        final var content = entities(DXFTestFile.face("0", new double[]{0, 0, 0, 1, 0, 0}));

        assertThrows(GeometryDataException.class, () -> read(content, Encoding.TEXT));
    }

    /**
     * Checks that the progress is notified, and that it is optional.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenManyGroups_notifiesProgress() throws IOException, GeometryDataException {
        final var body = new StringBuilder();
        for (var i = 0; i < MANY_FACES; i++) {
            body.append(DXFTestFile.face("0", TRIANGLE));
        }
        final var listener = mock(DoubleConsumer.class);
        final var file = entities(body.toString()).write(folder, "many.dxf", Encoding.TEXT);

        assertEquals(1, readFile(file, true, listener).size());
        verify(listener, atLeastOnce()).accept(anyDouble());
        assertEquals(1, readFile(file, false, null).size());
    }

    /**
     * Checks the sample with a quad, a triangle and a line, with both file accesses.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenLineTestSample_returnsItsThreeTriangles() throws IOException, GeometryDataException {
        final var file = TestFiles.get("dxf/assimp-lineTest.dxf");

        assertEquals(THREE_TRIANGLES, triangles(readFile(file, false)));
        assertEquals(THREE_TRIANGLES, triangles(readFile(file, true)));
    }

    /**
     * Checks the sample of 288 quads that share vertices.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void read_whenPinkEggSample_returnsItsTriangles() throws IOException, GeometryDataException {
        final var chunks = readFile(TestFiles.get("dxf/assimp-PinkEggFromLW.dxf"), true);

        assertEquals(PINK_EGG_TRIANGLES, triangles(chunks));
        var vertices = 0;
        for (final var chunk : chunks) {
            vertices += chunk.getVerticesCoordinatesData().length / COORDS;
        }
        assertTrue(vertices < PINK_EGG_TRIANGLES * COORDS);
    }

    /**
     * Wraps entities in the section of entities, and ends the file.
     *
     * @param body entities, as text.
     * @return the file.
     */
    private static DXFTestFile entities(final String body) {
        return DXFTestFile.of(ENTITIES, body, END, EOF);
    }

    /**
     * Builds a position vertex of a polyface mesh.
     *
     * @param p position.
     * @return the groups, as text.
     */
    private static String vertex(final double[] p) {
        return "0 VERTEX\n8 0\n10 " + p[0] + "\n20 " + p[1] + "\n30 " + p[2] + "\n70 192\n";
    }

    /**
     * Builds a face vertex of a polyface mesh.
     *
     * @param indices the 4 indices.
     * @return the groups, as text.
     */
    private static String faceVertex(final int[] indices) {
        final var text = new StringBuilder("0 VERTEX\n8 0\n10 0.0\n20 0.0\n30 0.0\n70 128\n");
        for (var i = 0; i < indices.length; i++) {
            text.append(71 + i).append(' ').append(indices[i]).append('\n');
        }
        return text.toString();
    }

    /**
     * Builds a {@code MESH} of the layer {@code M} whose vertices are the corners of a square.
     *
     * @param sizes number of vertices and declared size of the list of faces.
     * @param faces values of the list of faces.
     * @return the groups, as text.
     */
    private static String mesh(final int[] sizes, final int[] faces) {
        final var text = new StringBuilder("0 MESH\n8 M\n71 2\n72 0\n91 0\n92 ").append(sizes[0]).append('\n');
        for (var i = 0; i < sizes[0]; i++) {
            text.append("10 ").append(i % 2).append(".0\n20 ").append(i / 2).append(".0\n30 0.0\n");
        }
        text.append("93 ").append(sizes[1]).append('\n');
        for (final var value : faces) {
            text.append("90 ").append(value).append('\n');
        }
        return text.toString();
    }

    /**
     * Builds a chain of blocks that insert the next one, the last of which has a triangle.
     *
     * @param levels number of blocks.
     * @return the file.
     */
    private static DXFTestFile chain(final int levels) {
        final var blocks = new StringBuilder();
        for (var i = 0; i < levels; i++) {
            final var body = i + 1 < levels ? DXFTestFile.insert("B" + (i + 1), ORIGIN)
                    : DXFTestFile.face("0", TRIANGLE);
            blocks.append(DXFTestFile.block("B" + i, ORIGIN, body));
        }
        return DXFTestFile.of(BLOCKS, blocks.toString(), END, ENTITIES, DXFTestFile.insert("B0", ORIGIN), END, EOF);
    }

    /**
     * Checks the diffuse colour of the materials of the chunks.
     *
     * @param chunks   chunks.
     * @param expected colour of each chunk as 0xRRGGBB, or {@link #NONE} if it has no material.
     */
    private static void assertColors(final List<DataChunk> chunks, final int[] expected) {
        assertEquals(expected.length, chunks.size());
        for (var i = 0; i < expected.length; i++) {
            final var material = chunks.get(i).getMaterial();
            if (expected[i] == NONE) {
                assertNull(material, "chunk " + i);
            } else {
                assertEquals(expected[i], (material.getDiffuseRedColor() << Short.SIZE)
                        | (material.getDiffuseGreenColor() << Byte.SIZE) | material.getDiffuseBlueColor(),
                        "chunk " + i);
            }
        }
    }

    /**
     * Counts the triangles of the chunks.
     *
     * @param chunks chunks.
     * @return number of triangles.
     */
    private static int triangles(final List<DataChunk> chunks) {
        var count = 0;
        for (final var chunk : chunks) {
            if (chunk.getPrimitiveType() == PrimitiveType.TRIANGLES) {
                count += chunk.getIndicesData().length / COORDS;
            }
        }
        return count;
    }

    /**
     * Gets the primitive types of the chunks.
     *
     * @param chunks chunks.
     * @return types.
     */
    private static List<PrimitiveType> types(final List<DataChunk> chunks) {
        final var result = new ArrayList<PrimitiveType>();
        for (final var chunk : chunks) {
            result.add(chunk.getPrimitiveType());
        }
        return result;
    }

    /**
     * Gets twice the signed area of the first triangle of a chunk, in the plane z = 0.
     *
     * @param chunk chunk.
     * @return twice the signed area.
     */
    private static float signedAreaZ(final DataChunk chunk) {
        final var c = chunk.getVerticesCoordinatesData();
        final var i = chunk.getIndicesData();
        final var ax = c[COORDS * i[1]] - c[COORDS * i[0]];
        final var ay = c[COORDS * i[1] + 1] - c[COORDS * i[0] + 1];
        final var bx = c[COORDS * i[2]] - c[COORDS * i[0]];
        final var by = c[COORDS * i[2] + 1] - c[COORDS * i[0] + 1];
        return ax * by - ay * bx;
    }

    /**
     * Checks the bounding boxes of the coordinates of the chunks.
     *
     * @param chunks   chunks.
     * @param expected for each chunk, the minimum x, y and z and the maximum x, y and z, in this order.
     */
    private static void assertBounds(final List<DataChunk> chunks, final float[][] expected) {
        assertEquals(expected.length, chunks.size());
        for (var k = 0; k < expected.length; k++) {
            final var c = chunks.get(k).getVerticesCoordinatesData();
            final var min = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            final var max = new float[]{-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (var i = 0; i < c.length; i++) {
                min[i % COORDS] = Math.min(min[i % COORDS], c[i]);
                max[i % COORDS] = Math.max(max[i % COORDS], c[i]);
            }
            for (var j = 0; j < COORDS; j++) {
                assertEquals(expected[k][j], min[j], ABSOLUTE_ERROR, "chunk " + k + " min " + j);
                assertEquals(expected[k][j + COORDS], max[j], ABSOLUTE_ERROR, "chunk " + k + " max " + j);
            }
        }
    }

    /**
     * Encodes a file and reads it with both file accesses, which must give the same chunks.
     *
     * @param content  content.
     * @param encoding encoding.
     * @return chunks, with the transforms of their instances applied.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private List<DataChunk> read(final DXFTestFile content, final Encoding encoding)
            throws IOException, GeometryDataException {
        final var file = content.write(folder, "test-" + System.nanoTime() + ".dxf", encoding);
        final var streamed = readFile(file, false);
        final var mapped = readFile(file, true);
        assertEquals(streamed.size(), mapped.size());
        assertEquals(triangles(streamed), triangles(mapped));
        return mapped;
    }

    /**
     * Reads a file.
     *
     * @param file   file.
     * @param mapped whether to map the file.
     * @return chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private static List<DataChunk> readFile(final File file, final boolean mapped)
            throws IOException, GeometryDataException {
        return readFile(file, mapped, null);
    }

    /**
     * Reads a file.
     *
     * @param file     file.
     * @param mapped   whether to map the file.
     * @param listener receives the progress, or {@code null}.
     * @return chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private static List<DataChunk> readFile(final File file, final boolean mapped, final DoubleConsumer listener)
            throws IOException, GeometryDataException {
        try (var scene = new StagedScene();
             AbstractFileAccess fileAccess = mapped
                     ? new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)
                     : new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            new DXFEntityReader(new DXFGroupReader(fileAccess), file.length(), listener).read(scene);
            final var result = new ArrayList<DataChunk>();
            for (final var instance : scene.getInstances()) {
                collect(instance, result);
            }
            return result;
        }
    }

    /**
     * Reads a file with a limit of the memory of the buffers.
     *
     * @param file  file.
     * @param limit limit in bytes.
     * @return chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private static List<DataChunk> readFile(final File file, final long limit)
            throws IOException, GeometryDataException {
        try (var scene = new StagedScene();
             var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            new DXFEntityReader(new DXFGroupReader(fileAccess), file.length(), null, limit).read(scene);
            final var result = new ArrayList<DataChunk>();
            for (final var instance : scene.getInstances()) {
                collect(instance, result);
            }
            return result;
        }
    }

    /**
     * Builds the chunks of an instance.
     *
     * @param instance instance.
     * @param result   receives the chunks.
     * @param <K>      type of the keys of the groups.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private static <K> void collect(final StagedScene.Instance<K> instance, final List<DataChunk> result)
            throws IOException, GeometryDataException {
        final var builder = new IndexedChunkBuilder<>(instance.mesh(), instance.materials(), MAX_VERTICES);
        while (builder.hasNext()) {
            final var chunk = builder.next();
            if (instance.transform() != null) {
                chunk.setTransform(GLTFScene.transformOf(instance.transform()));
                chunk.applyTransform();
            }
            result.add(chunk);
        }
    }
}
