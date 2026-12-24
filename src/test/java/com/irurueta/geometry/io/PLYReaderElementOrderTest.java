/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that PLY files are loaded whatever the order of their elements is, in every storage mode.
 */
class PLYReaderElementOrderTest {

    /**
     * Name of the element containing vertices.
     */
    private static final String VERTEX = "vertex";

    /**
     * Name of the element containing faces.
     */
    private static final String FACE = "face";

    /**
     * Name of the element containing edges.
     */
    private static final String EDGE = "edge";

    /**
     * Name of an unknown element whose instances have all the same size.
     */
    private static final String SCALARS = "scalars";

    /**
     * Name of an unknown element containing lists of different lengths.
     */
    private static final String LISTS = "lists";

    /**
     * Storage formats.
     */
    private static final List<String> FORMATS = List.of("ascii", "binary_little_endian", "binary_big_endian");

    /**
     * Coordinates of the vertices of the file.
     */
    private static final float[][] VERTICES = {{0, 0, 0}, {1, 0, 0}, {0, 1, 0}, {1, 1, 5}};

    /**
     * Vertex indices of the faces of the file.
     */
    private static final int[][] FACES = {{0, 1, 2}, {1, 3, 2}};

    /**
     * Vertex indices of the edges of the file. Their third property is dropped by the loader.
     */
    private static final int[][] EDGES = {{0, 1, 5}, {1, 3, 5}, {3, 2, 5}};

    /**
     * Coordinates of the vertices of the chunk of lines, in the order in which edges use them.
     */
    private static final float[] EXPECTED_EDGE_COORDINATES = {0, 0, 0, 1, 0, 0, 1, 1, 5, 0, 1, 0};

    /**
     * Indices of the chunk of lines.
     */
    private static final int[] EXPECTED_EDGE_INDICES = {0, 1, 1, 2, 2, 3};

    /**
     * Coordinates of the loaded vertices.
     */
    private static final float[] EXPECTED_COORDINATES = {0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 5};

    /**
     * Loaded indices.
     */
    private static final int[] EXPECTED_INDICES = {0, 1, 2, 1, 3, 2};

    /**
     * Values of the instances of the unknown element containing lists.
     */
    private static final int[][] LIST_VALUES = {{7}, {}, {8, 9, 10}};

    /**
     * Values of the instances of the unknown element without lists.
     */
    private static final int[][] SCALAR_VALUES = {{1, 2}, {3, 4}, {5, 6}};

    /**
     * Size of the buffer to write a value.
     */
    private static final int VALUE_SIZE = 4;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that vertices and faces are the expected ones, also when the same loader loads the file again.
     *
     * @param format   storage format.
     * @param elements elements of the file, in order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndOrders")
    void next_whenAnyElementOrder_returnsExpectedMesh(final String format, final List<String> elements)
            throws Exception {
        final var file = writeFile(format, elements);

        try (var reader = new PLYReader()) {
            for (var i = 0; i < 2; i++) {
                reader.setFile(file);
                final var iterator = reader.read();
                final var chunk = iterator.next();

                assertFalse(iterator.hasNext());
                assertArrayEquals(EXPECTED_COORDINATES, chunk.getVerticesCoordinatesData());
                assertArrayEquals(EXPECTED_INDICES, chunk.getIndicesData());
            }
        }
    }

    /**
     * Checks that a point cloud is loaded when unknown elements are located before the vertices.
     *
     * @param format storage format.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenUnknownElementsBeforePointCloud_returnsVertices(final String format) throws Exception {
        final var file = writeFile(format, List.of(SCALARS, LISTS, VERTEX));

        try (var reader = new PLYReader(file)) {
            final var chunk = reader.read().next();

            assertArrayEquals(EXPECTED_COORDINATES, chunk.getVerticesCoordinatesData());
            assertNull(chunk.getIndicesData());
        }
    }

    /**
     * Checks that, when edges are enabled, faces are followed by a chunk of lines whatever the order of the
     * elements is.
     *
     * @param format   storage format.
     * @param elements elements of the file, in order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndEdgeOrders")
    void next_whenEdgesEnabledAndAnyElementOrder_returnsTrianglesThenLines(final String format,
                                                                          final List<String> elements)
            throws Exception {
        final var file = writeFile(format, elements);

        try (var reader = new PLYReader()) {
            reader.setEdgesEnabled(true);
            for (var i = 0; i < 2; i++) {
                reader.setFile(file);
                final var iterator = reader.read();
                final var triangles = iterator.next();

                assertTrue(iterator.hasNext());
                assertArrayEquals(EXPECTED_COORDINATES, triangles.getVerticesCoordinatesData());
                assertArrayEquals(EXPECTED_INDICES, triangles.getIndicesData());
                assertEquals(PrimitiveType.TRIANGLES, triangles.getPrimitiveType());

                final var lines = iterator.next();

                assertFalse(iterator.hasNext());
                assertArrayEquals(EXPECTED_EDGE_COORDINATES, lines.getVerticesCoordinatesData());
                assertArrayEquals(EXPECTED_EDGE_INDICES, lines.getIndicesData());
                assertEquals(PrimitiveType.LINES, lines.getPrimitiveType());
            }
        }
    }

    /**
     * Checks that, when edges are enabled in a point cloud, points are followed by a chunk of lines.
     *
     * @param format   storage format.
     * @param elements elements of the file, in order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndPointCloudEdgeOrders")
    void next_whenEdgesEnabledInPointCloud_returnsPointsThenLines(final String format, final List<String> elements)
            throws Exception {
        final var file = writeFile(format, elements);

        try (var reader = new PLYReader(file)) {
            reader.setEdgesEnabled(true);
            final var iterator = reader.read();
            final var points = iterator.next();

            assertTrue(iterator.hasNext());
            assertArrayEquals(EXPECTED_COORDINATES, points.getVerticesCoordinatesData());
            assertNull(points.getIndicesData());
            assertEquals(PrimitiveType.POINTS, points.getPrimitiveType());

            final var lines = iterator.next();

            assertFalse(iterator.hasNext());
            assertArrayEquals(EXPECTED_EDGE_COORDINATES, lines.getVerticesCoordinatesData());
            assertArrayEquals(EXPECTED_EDGE_INDICES, lines.getIndicesData());
            assertEquals(PrimitiveType.LINES, lines.getPrimitiveType());
        }
    }

    /**
     * Checks that edges are skipped by default, whatever the order of the elements is.
     *
     * @param format   storage format.
     * @param elements elements of the file, in order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndEdgeOrders")
    void next_whenEdgesNotEnabled_skipsEdges(final String format, final List<String> elements) throws Exception {
        final var file = writeFile(format, elements);

        try (var reader = new PLYReader(file)) {
            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertFalse(iterator.hasNext());
            assertArrayEquals(EXPECTED_COORDINATES, chunk.getVerticesCoordinatesData());
            assertArrayEquals(EXPECTED_INDICES, chunk.getIndicesData());
            assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
        }
    }

    /**
     * Checks that a binary file that does not contain all the declared edges is rejected when edges are enabled.
     *
     * @param format storage format.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("binaryFormats")
    void read_whenEdgesAreTruncated_throwsGeometryDataException(final String format) throws Exception {
        final var path = writeFile(format, List.of(VERTEX, FACE, EDGE)).toPath();
        final var contents = Files.readAllBytes(path);
        Files.write(path, Arrays.copyOf(contents, contents.length - 1));

        try (var reader = new PLYReader(path.toFile())) {
            reader.setEdgesEnabled(true);
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a binary file that does not contain all the declared vertices is rejected.
     *
     * @param format storage format.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("binaryFormats")
    void read_whenVerticesAfterFacesAreTruncated_throwsGeometryDataException(final String format) throws Exception {
        final var path = writeFile(format, List.of(FACE, VERTEX)).toPath();
        final var contents = Files.readAllBytes(path);
        Files.write(path, Arrays.copyOf(contents, contents.length - 1));

        try (var reader = new PLYReader(path.toFile())) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Provides binary storage formats.
     *
     * @return binary storage formats.
     */
    private static Stream<String> binaryFormats() {
        return FORMATS.stream().skip(1);
    }

    /**
     * Provides storage formats.
     *
     * @return storage formats.
     */
    private static Stream<String> formats() {
        return FORMATS.stream();
    }

    /**
     * Provides storage formats combined with orders of elements.
     *
     * @return storage formats and elements.
     */
    private static Stream<Arguments> formatsAndOrders() {
        final var orders = List.of(
                List.of(VERTEX, FACE),
                List.of(FACE, VERTEX),
                List.of(SCALARS, VERTEX, FACE),
                List.of(LISTS, VERTEX, FACE),
                List.of(VERTEX, SCALARS, FACE),
                List.of(VERTEX, LISTS, FACE),
                List.of(SCALARS, FACE, LISTS, VERTEX),
                List.of(VERTEX, FACE, SCALARS, LISTS));
        return FORMATS.stream().flatMap(format -> orders.stream().map(order -> Arguments.of(format, order)));
    }

    /**
     * Provides storage formats combined with orders of elements, one of which contains edges.
     *
     * @return storage formats and elements.
     */
    private static Stream<Arguments> formatsAndEdgeOrders() {
        final var orders = List.of(
                List.of(VERTEX, FACE, EDGE),
                List.of(EDGE, VERTEX, FACE),
                List.of(VERTEX, EDGE, FACE),
                List.of(FACE, EDGE, VERTEX),
                List.of(EDGE, FACE, VERTEX),
                List.of(SCALARS, FACE, LISTS, EDGE, VERTEX),
                List.of(VERTEX, FACE, SCALARS, EDGE, LISTS));
        return FORMATS.stream().flatMap(format -> orders.stream().map(order -> Arguments.of(format, order)));
    }

    /**
     * Provides storage formats combined with orders of elements of a point cloud having edges.
     *
     * @return storage formats and elements.
     */
    private static Stream<Arguments> formatsAndPointCloudEdgeOrders() {
        final var orders = List.of(
                List.of(VERTEX, EDGE),
                List.of(EDGE, VERTEX),
                List.of(LISTS, VERTEX, SCALARS, EDGE));
        return FORMATS.stream().flatMap(format -> orders.stream().map(order -> Arguments.of(format, order)));
    }

    /**
     * Writes a PLY file.
     *
     * @param format   storage format.
     * @param elements elements of the file, in order.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeFile(final String format, final List<String> elements) throws IOException {
        final var header = new StringBuilder("ply\nformat ").append(format).append(" 1.0\n");
        final var body = new ByteArrayOutputStream();
        for (final var element : elements) {
            switch (element) {
                case VERTEX -> {
                    header.append("element vertex ").append(VERTICES.length)
                            .append("\nproperty float x\nproperty float y\nproperty float z\n");
                    for (final var vertex : VERTICES) {
                        for (final var value : vertex) {
                            body.write(encode(format, value));
                        }
                    }
                }
                case FACE -> {
                    header.append("element face ").append(FACES.length)
                            .append("\nproperty list uchar int vertex_indices\n");
                    writeLists(body, format, FACES);
                }
                case EDGE -> {
                    header.append("element edge ").append(EDGES.length)
                            .append("\nproperty int vertex1\nproperty int vertex2\nproperty uchar flag\n");
                    for (final var edge : EDGES) {
                        body.write(encode(format, edge[0]));
                        body.write(encode(format, edge[1]));
                        body.write(encode(format, (byte) edge[2]));
                    }
                }
                case LISTS -> {
                    header.append("element lists ").append(LIST_VALUES.length)
                            .append("\nproperty list uchar int values\n");
                    writeLists(body, format, LIST_VALUES);
                }
                default -> {
                    header.append("element scalars ").append(SCALAR_VALUES.length)
                            .append("\nproperty uchar a\nproperty int b\n");
                    for (final var values : SCALAR_VALUES) {
                        body.write(encode(format, (byte) values[0]));
                        body.write(encode(format, values[1]));
                    }
                }
            }
        }
        header.append("end_header\n");

        final var path = tempDir.resolve("mesh.ply");
        try (var stream = Files.newOutputStream(path)) {
            stream.write(header.toString().getBytes(StandardCharsets.US_ASCII));
            body.writeTo(stream);
        }
        return path.toFile();
    }

    /**
     * Writes lists of integers preceded by their length.
     *
     * @param body   stream to write to.
     * @param format storage format.
     * @param lists  lists to be written.
     * @throws IOException if an I/O error occurs.
     */
    private static void writeLists(final ByteArrayOutputStream body, final String format, final int[][] lists)
            throws IOException {
        for (final var list : lists) {
            body.write(encode(format, (byte) list.length));
            for (final var value : list) {
                body.write(encode(format, value));
            }
        }
    }

    /**
     * Encodes a value.
     *
     * @param format storage format.
     * @param value  value to be encoded (a byte, an integer or a float).
     * @return encoded value.
     */
    private static byte[] encode(final String format, final Number value) {
        if (format.equals(FORMATS.getFirst())) {
            return (value + "\n").getBytes(StandardCharsets.US_ASCII);
        }
        if (value instanceof Byte) {
            return new byte[]{value.byteValue()};
        }
        final var buffer = ByteBuffer.allocate(VALUE_SIZE)
                .order(format.equals(FORMATS.getLast()) ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        if (value instanceof Float) {
            buffer.putFloat(value.floatValue());
        } else {
            buffer.putInt(value.intValue());
        }
        return buffer.array();
    }
}
