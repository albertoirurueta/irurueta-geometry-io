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
package com.irurueta.geometry.io;

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.binary.BinaryV3Writer;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link PointCloudWriter}, through a mock whose abstract methods record what the base class gives them.
 */
class PointCloudWriterTest {

    /**
     * Name of the output file.
     */
    private static final String OUTPUT_NAME = "output.cloud";

    /**
     * Name of the source file.
     */
    private static final String SOURCE_NAME = "source.bin";

    /**
     * Tolerance of double comparisons.
     */
    private static final double DELTA = 1e-9;

    /**
     * Tolerance of float comparisons.
     */
    private static final float FLOAT_DELTA = 1e-6f;

    /**
     * Name of the intensity attribute.
     */
    private static final String INTENSITY = "intensity";

    /**
     * Name of another attribute.
     */
    private static final String SCALAR = "scalar_0";

    /**
     * Size of a transformation matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Translation applied by the transform of tests.
     */
    private static final double TRANSLATION_X = 10.0;

    /**
     * UTM-like origin.
     */
    private static final double ORIGIN_X = 500000.0;

    /**
     * UTM-like origin.
     */
    private static final double ORIGIN_Y = 4500000.0;

    /**
     * UTM-like origin.
     */
    private static final double ORIGIN_Z = 25000.0;

    /**
     * Number of vertices of the mesh of tests, of which one is not used by any face.
     */
    private static final int MESH_VERTICES = 4;

    /**
     * Coordinates of three points.
     */
    private static final float[] THREE_POINTS = {0.0f, 1.0f, 2.0f, 3.0f, 4.0f, 5.0f, -1.0f, -2.0f, -3.0f};

    /**
     * Coordinates of the mesh of tests.
     */
    private static final float[] MESH = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 5.0f, 5.0f, 5.0f};

    /**
     * Number of points of the chunks of tests.
     */
    private static final long POINT_COUNT = 3L;

    /**
     * Number of points of the chunks of tests, as an int.
     */
    private static final int POINT_COUNT_INT = 3;

    /**
     * Number of points of the union of three chunks.
     */
    private static final long FIVE_POINTS = 5L;

    /**
     * X of an origin that is set.
     */
    private static final double SET_X = 1.0;

    /**
     * Y of an origin that is set.
     */
    private static final double SET_Y = 2.0;

    /**
     * Z of an origin that is set.
     */
    private static final double SET_Z = 3.0;

    /**
     * Maximum X of {@link #THREE_POINTS}.
     */
    private static final double MAX_X = 3.0;

    /**
     * Minimum Y of {@link #THREE_POINTS}.
     */
    private static final double MIN_Y = -2.0;

    /**
     * Maximum Y of {@link #THREE_POINTS}.
     */
    private static final double MAX_Y = 4.0;

    /**
     * Minimum Z of {@link #THREE_POINTS}.
     */
    private static final double MIN_Z = -3.0;

    /**
     * Maximum Z of {@link #THREE_POINTS}.
     */
    private static final double MAX_Z = 5.0;

    /**
     * Maximum coordinate of {@link #MESH}.
     */
    private static final double MESH_MAX = 5.0;

    /**
     * Number of components of colors with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of texture coordinates of three points.
     */
    private static final int TEXTURE_VALUES = 6;

    /**
     * Number of color values of three points without alpha.
     */
    private static final int COLOR_VALUES = 9;

    /**
     * Number of color values of three points with alpha.
     */
    private static final int ALPHA_COLOR_VALUES = 12;

    /**
     * Number of components of the widest attribute of tests.
     */
    private static final int SCALAR_COMPONENTS = 3;

    /**
     * Number of chunks of tests.
     */
    private static final int CHUNKS = 3;

    /**
     * Opaque 8-bit component.
     */
    private static final short OPAQUE = 255;

    /**
     * Diffuse red of a material.
     */
    private static final short DIFFUSE_RED = 10;

    /**
     * Linear component of a half.
     */
    private static final float HALF = 0.5f;

    /**
     * Linear component of a dark grey.
     */
    private static final float DARK = 0.2f;

    /**
     * Number of bytes of the output file that must be kept.
     */
    private static final int EXISTING_BYTES = 3;

    /**
     * Recorded summary.
     */
    private final AtomicReference<PointCloudWriter.Summary> summaryReference = new AtomicReference<>();

    /**
     * Recorded chunks.
     */
    private final List<DataChunk> written = new ArrayList<>();

    /**
     * Recorded calls to the abstract methods.
     */
    private final List<String> calls = new ArrayList<>();

    /**
     * Indicates whether the mocked header writes a byte into the output.
     */
    private boolean headerWritesByte;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Clears the recorded data.
     */
    @BeforeEach
    void setUp() {
        summaryReference.set(null);
        written.clear();
        calls.clear();
        headerWritesByte = false;
    }

    /**
     * Checks the constructors with a file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenFile_isReadyAndHasFile() throws Exception {
        final var file = folder.resolve(OUTPUT_NAME).toFile();
        final var listener = mock(GeometryWriterListener.class);

        final var first = createWriter(createReader(), file, null, null, noFeatures());
        final var second = mock(PointCloudWriter.class,
                withSettings().useConstructor(createReader(), file, listener).defaultAnswer(CALLS_REAL_METHODS));

        assertEquals(file, first.getFile());
        assertTrue(first.isReady());
        assertNull(first.getListener());
        assertEquals(file, second.getFile());
        assertEquals(listener, second.getListener());
        assertTrue(second.isReady());
    }

    /**
     * Checks the constructors with a stream.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenStream_isReadyAndHasNoFile() throws Exception {
        final var out = new ByteArrayOutputStream();
        final var listener = mock(GeometryWriterListener.class);

        final var first = createWriter(createReader(), out, null, EnumSet.noneOf(GeometryFeature.class));
        final var second = mock(PointCloudWriter.class,
                withSettings().useConstructor(createReader(), out, listener).defaultAnswer(CALLS_REAL_METHODS));

        assertNull(first.getFile());
        assertEquals(out, first.getStream());
        assertTrue(first.isReady());
        assertEquals(listener, second.getListener());
        assertTrue(second.isReady());
    }

    /**
     * Checks that a writer without a reader is not ready.
     */
    @Test
    void isReady_whenNoReader_returnsFalse() {
        final var writer = createWriter(null, new ByteArrayOutputStream(), null, EnumSet.noneOf(GeometryFeature.class));

        assertFalse(writer.isReady());
    }

    /**
     * Checks that writing without a reader fails.
     */
    @Test
    void write_whenNotReady_throwsNotReadyException() {
        final var writer = createWriter(null, new ByteArrayOutputStream(), null, EnumSet.noneOf(GeometryFeature.class));

        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks that writing while locked fails.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenLocked_throwsLockedException() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, noFeatures());
        writer.locked = true;

        assertThrows(LockedException.class, writer::write);
    }

    /**
     * Checks the default state of the origin.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getOrigin_whenNotSetAndSourceIsNotPointCloudReader_returnsZeros() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, noFeatures());

        assertFalse(writer.isOriginSet());
        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, writer.getOrigin(), DELTA);
    }

    /**
     * Checks that the origin can be set and cleared.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setOrigin_whenFinite_isReturnedUntilCleared() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, noFeatures());

        writer.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);

        assertTrue(writer.isOriginSet());
        assertArrayEquals(new double[]{ORIGIN_X, ORIGIN_Y, ORIGIN_Z}, writer.getOrigin(), DELTA);

        writer.clearOrigin();

        assertFalse(writer.isOriginSet());
        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, writer.getOrigin(), DELTA);
    }

    /**
     * Checks that the returned origin is a copy.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getOrigin_whenModified_doesNotChangeOrigin() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, noFeatures());
        writer.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);

        writer.getOrigin()[0] = 0.0;

        assertEquals(ORIGIN_X, writer.getOrigin()[0], DELTA);
    }

    /**
     * Checks that origins that are not finite are rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setOrigin_whenNotFinite_throwsIllegalArgumentException() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, noFeatures());

        assertThrows(IllegalArgumentException.class, () -> writer.setOrigin(Double.NaN, 0.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> writer.setOrigin(0.0, Double.POSITIVE_INFINITY, 0.0));
        assertThrows(IllegalArgumentException.class, () -> writer.setOrigin(0.0, 0.0, Double.NEGATIVE_INFINITY));
        assertFalse(writer.isOriginSet());
    }

    /**
     * Checks that the origin and the temporary folder cannot change while locked.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, noFeatures());
        writer.locked = true;
        final var temporary = folder.toFile();

        assertThrows(LockedException.class, () -> writer.setOrigin(SET_X, SET_Y, SET_Z));
        assertThrows(LockedException.class, writer::clearOrigin);
        assertThrows(LockedException.class, () -> writer.setTemporaryFolder(temporary));
    }

    /**
     * Checks that the origin of a point cloud reader source is used by default, after its first chunk.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getOrigin_whenSourceIsPointCloudReader_returnsOriginOfSource() throws Exception {
        final var chunk = points(THREE_POINTS);
        final var reader = createPointCloudReader(chunk);
        final var writer = createWriter(reader, new ByteArrayOutputStream(), null, noFeatures());

        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, writer.getOrigin(), DELTA);

        writer.write();

        assertArrayEquals(new double[]{ORIGIN_X, ORIGIN_Y, ORIGIN_Z}, writer.getOrigin(), DELTA);
        final var summary = summaryReference.get();
        assertArrayEquals(new double[]{ORIGIN_X, ORIGIN_Y, ORIGIN_Z}, summary.getOrigin(), DELTA);
        assertEquals(ORIGIN_X - 1.0, summary.getMinX(), DELTA);
        assertEquals(ORIGIN_X + 3.0, summary.getMaxX(), DELTA);
        assertEquals(ORIGIN_Y - 2.0, summary.getMinY(), DELTA);
        assertEquals(ORIGIN_Y + 4.0, summary.getMaxY(), DELTA);
        assertEquals(ORIGIN_Z - 3.0, summary.getMinZ(), DELTA);
        assertEquals(ORIGIN_Z + 5.0, summary.getMaxZ(), DELTA);
    }

    /**
     * Checks that an origin that is set overrides the one of the source.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOriginIsSet_overridesOriginOfSource() throws Exception {
        final var reader = createPointCloudReader(points(THREE_POINTS));
        final var writer = createWriter(reader, new ByteArrayOutputStream(), null, noFeatures());
        writer.setOrigin(SET_X, SET_Y, SET_Z);

        writer.write();

        final var summary = summaryReference.get();
        assertArrayEquals(new double[]{1.0, 2.0, 3.0}, summary.getOrigin(), DELTA);
        assertEquals(0.0, summary.getMinX(), DELTA);
        assertEquals(SET_X + MAX_X, summary.getMaxX(), DELTA);
    }

    /**
     * Checks that the summary returns a copy of the origin.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getOrigin_whenSummaryOriginIsModified_doesNotChangeSummary() throws Exception {
        final var writer = createWriter(createReader(points(THREE_POINTS)), new ByteArrayOutputStream(), null,
                noFeatures());
        writer.setOrigin(SET_X, SET_Y, SET_Z);
        writer.write();

        final var summary = summaryReference.get();
        summary.getOrigin()[0] = 0.0;

        assertEquals(1.0, summary.getOrigin()[0], DELTA);
    }

    /**
     * Checks the header, the points and the end of a plain point cloud.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPoints_writesHeaderPointsAndEndInOrder() throws Exception {
        final var writer = createWriter(createReader(points(THREE_POINTS)), new ByteArrayOutputStream(), null,
                noFeatures());

        writer.write();

        assertEquals(List.of("header", "points", "end"), calls);
        final var summary = summaryReference.get();
        assertEquals(POINT_COUNT, summary.getPointCount());
        assertFalse(summary.hasNormals());
        assertFalse(summary.hasColors());
        assertFalse(summary.hasAlpha());
        assertTrue(summary.getAttributes().isEmpty());
        assertEquals(-1.0, summary.getMinX(), DELTA);
        assertEquals(MAX_X, summary.getMaxX(), DELTA);
        assertEquals(MIN_Y, summary.getMinY(), DELTA);
        assertEquals(MAX_Y, summary.getMaxY(), DELTA);
        assertEquals(MIN_Z, summary.getMinZ(), DELTA);
        assertEquals(MAX_Z, summary.getMaxZ(), DELTA);
        assertEquals(1, written.size());
        assertArrayEquals(THREE_POINTS, written.getFirst().getVerticesCoordinatesData(), FLOAT_DELTA);
        assertEquals(PrimitiveType.POINTS, written.getFirst().getPrimitiveType());
        assertTrue(writer.getLostFeatures().isEmpty());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that nothing that the format holds is lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFormatHoldsEverything_reportsNothing() throws Exception {
        final var chunk = points(THREE_POINTS);
        chunk.setNormalsData(new float[THREE_POINTS.length]);
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{1, 2, 3, 100, 4, 5, 6, 255, 7, 8, 9, 255});
        chunk.addVertexAttribute(new VertexAttribute(INTENSITY, 1, new float[]{1.0f, 2.0f, 3.0f}));
        final var held = EnumSet.of(GeometryFeature.NORMALS, GeometryFeature.COLOR_ALPHA,
                GeometryFeature.EXTRA_ATTRIBUTES);
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), Set.of(INTENSITY), held);

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var summary = summaryReference.get();
        assertTrue(summary.hasNormals());
        assertTrue(summary.hasColors());
        assertTrue(summary.hasAlpha());
        assertEquals(List.of(INTENSITY), List.copyOf(summary.getAttributes().keySet()));
        final var result = written.getFirst();
        assertArrayEquals(new short[]{1, 2, 3, 100, 4, 5, 6, 255, 7, 8, 9, 255}, result.getColorData());
        assertEquals(RGBA, result.getColorComponents());
        assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f}, result.getVertexAttribute(INTENSITY).getValues(),
                FLOAT_DELTA);
    }

    /**
     * Checks that each feature that the format does not hold is reported, and the points are still written.
     *
     * @param feature feature that is lost.
     * @param chunk   supplier of a chunk that has the feature.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("lostFeatures")
    void write_whenFeatureIsNotHeld_reportsItAndWritesPoints(final GeometryFeature feature,
            final Supplier<DataChunk> chunk) throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var writer = createWriter(createReader(chunk.get()), new ByteArrayOutputStream(), listener, null,
                noFeatures());

        writer.write();

        assertTrue(writer.getLostFeatures().contains(feature));
        verify(listener, times(1)).onFeatureLost(writer, feature);
        assertEquals(POINT_COUNT, summaryReference.get().getPointCount());
        assertFalse(summaryReference.get().hasNormals());
        assertTrue(summaryReference.get().getAttributes().isEmpty());
    }

    /**
     * Checks that in strict mode each feature that the format does not hold fails writing.
     *
     * @param feature feature that is lost.
     * @param chunk   supplier of a chunk that has the feature.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("lostFeatures")
    void write_whenStrictAndFeatureIsNotHeld_throwsLostDataException(final GeometryFeature feature,
            final Supplier<DataChunk> chunk) throws Exception {
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(createReader(chunk.get()), output, null, null, noFeatures());
        writer.setStrict(true);

        final var error = assertThrows(LostDataException.class, writer::write);

        assertEquals(feature, error.getFeature());
        assertFalse(writer.isLocked());
        assertFalse(output.exists());
        assertEquals(0, countFiles(folder.resolve(".").toFile(), "pointcloud-staging-"));
    }

    /**
     * Checks that attributes that the format does not hold are lost, while the others are kept.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSomeAttributesAreNotHeld_keepsHeldOnesAndReportsLoss() throws Exception {
        final var chunk = points(THREE_POINTS);
        chunk.addVertexAttribute(new VertexAttribute(INTENSITY, 1, new float[]{1.0f, 2.0f, 3.0f}));
        chunk.addVertexAttribute(new VertexAttribute(SCALAR, 1, new float[3]));
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), Set.of(INTENSITY),
                EnumSet.of(GeometryFeature.EXTRA_ATTRIBUTES));

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.EXTRA_ATTRIBUTES), writer.getLostFeatures());
        assertEquals(List.of(INTENSITY), List.copyOf(summaryReference.get().getAttributes().keySet()));
        assertEquals(1, written.getFirst().getVertexAttributes().size());
    }

    /**
     * Checks that normals that the format holds are written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNormalsAreHeld_writesThem() throws Exception {
        final var chunk = points(THREE_POINTS);
        final var normals = new float[]{0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f};
        chunk.setNormalsData(normals);
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null,
                EnumSet.of(GeometryFeature.NORMALS));

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        assertTrue(summaryReference.get().hasNormals());
        assertArrayEquals(normals, written.getFirst().getNormalsData(), FLOAT_DELTA);
    }

    /**
     * Checks that only the vertices of a mesh are written, including those that no face uses, and that its triangles
     * are lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenMesh_writesAllVerticesAndReportsTriangles() throws Exception {
        final var chunk = points(MESH);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setIndicesData(new int[]{0, 1, 2});
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null, noFeatures());

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TRIANGLES), writer.getLostFeatures());
        assertEquals((long) MESH_VERTICES, summaryReference.get().getPointCount());
        assertArrayEquals(MESH, written.getFirst().getVerticesCoordinatesData(), FLOAT_DELTA);
        assertFalse(written.getFirst().isIndicesDataAvailable());
        assertEquals(MESH_MAX, summaryReference.get().getMaxX(), DELTA);
    }

    /**
     * Checks that the vertices of lines are written and the lines are lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenLines_writesVerticesAndReportsLines() throws Exception {
        final var chunk = points(THREE_POINTS);
        chunk.setPrimitiveType(PrimitiveType.LINES);
        chunk.setIndicesData(new int[]{0, 1});
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null, noFeatures());

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.LINES), writer.getLostFeatures());
        assertEquals(POINT_COUNT, summaryReference.get().getPointCount());
        assertArrayEquals(THREE_POINTS, written.getFirst().getVerticesCoordinatesData(), FLOAT_DELTA);
    }

    /**
     * Checks that transforms are applied, and are not reported as lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunkHasTransform_appliesItWithoutReportingIt() throws Exception {
        final var chunk = points(THREE_POINTS);
        final var matrix = Matrix.identity(MATRIX_SIZE, MATRIX_SIZE);
        matrix.setElementAt(0, MATRIX_SIZE - 1, TRANSLATION_X);
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null, noFeatures());

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var coords = written.getFirst().getVerticesCoordinatesData();
        assertEquals(0.0f + TRANSLATION_X, coords[0], FLOAT_DELTA);
        assertEquals(3.0f + TRANSLATION_X, coords[3], FLOAT_DELTA);
        assertEquals(1.0f, coords[1], FLOAT_DELTA);
        assertEquals(TRANSLATION_X + 3.0, summaryReference.get().getMaxX(), DELTA);
        assertEquals(TRANSLATION_X - 1.0, summaryReference.get().getMinX(), DELTA);
    }

    /**
     * Checks that float colors are written as 8-bit sRGB colors when there are no other colors, and are reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFloatColors_writesSrgbColorsAndReportsFloatColors() throws Exception {
        final var chunk = points(THREE_POINTS);
        chunk.setFloatColorData(new float[]{0.0f, 1.0f, 0.5f, 1.0f, 0.0f, 0.0f, 0.2f, 0.2f, 0.2f});
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null, noFeatures());

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.FLOAT_COLORS), writer.getLostFeatures());
        assertTrue(summaryReference.get().hasColors());
        assertFalse(summaryReference.get().hasAlpha());
        final var colors = written.getFirst().getColorData();
        assertEquals(COLOR_VALUES, colors.length);
        assertEquals(0, colors[0]);
        assertEquals(OPAQUE, colors[1]);
        assertEquals(SRGBColors.toSrgb(HALF), colors[2]);
        assertEquals(OPAQUE, colors[3]);
        assertEquals(SRGBColors.toSrgb(DARK), colors[6]);
    }

    /**
     * Checks that float colors with alpha are written with alpha when the format holds it, and lost otherwise.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFloatColorsHaveAlpha_keepsAlphaOnlyWhenHeld() throws Exception {
        final var floats = new float[]{0.0f, 0.0f, 0.0f, 0.5f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f};
        final var first = points(THREE_POINTS);
        first.setColorComponents(RGBA);
        first.setFloatColorData(floats);
        final var holding = createWriter(createReader(first), new ByteArrayOutputStream(), null,
                EnumSet.of(GeometryFeature.COLOR_ALPHA));
        holding.write();

        assertEquals(EnumSet.of(GeometryFeature.FLOAT_COLORS), holding.getLostFeatures());
        assertTrue(summaryReference.get().hasAlpha());
        final var colors = written.getFirst().getColorData();
        assertEquals(ALPHA_COLOR_VALUES, colors.length);
        assertEquals(Math.round(0.5f * 255), colors[3]);
        assertEquals(OPAQUE, colors[7]);

        written.clear();
        final var second = points(THREE_POINTS);
        second.setColorComponents(RGBA);
        second.setFloatColorData(floats);
        final var dropping = createWriter(createReader(second), new ByteArrayOutputStream(), null, noFeatures());
        dropping.write();

        assertEquals(EnumSet.of(GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA),
                dropping.getLostFeatures());
        assertFalse(summaryReference.get().hasAlpha());
        assertEquals(COLOR_VALUES, written.getFirst().getColorData().length);
    }

    /**
     * Checks that float colors are ignored when the chunk has other colors.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenColorsAndFloatColors_writesColors() throws Exception {
        final var chunk = points(THREE_POINTS);
        final var colors = new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9};
        chunk.setColorData(colors);
        chunk.setFloatColorData(new float[THREE_POINTS.length]);
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null, noFeatures());

        writer.write();

        assertArrayEquals(colors, written.getFirst().getColorData());
    }

    /**
     * Checks that the data of several chunks is joined, completing the chunks that lack it.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunksHaveDifferentData_usesUnionAndCompletesMissingData() throws Exception {
        final var first = points(THREE_POINTS);
        first.setNormalsData(new float[]{1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f});
        first.addVertexAttribute(new VertexAttribute(INTENSITY, 1, new float[]{1.0f, 2.0f, 3.0f}));
        final var second = points(new float[]{7.0f, 8.0f, 9.0f});
        second.setColorComponents(RGBA);
        second.setColorData(new short[]{10, 20, 30, 40});
        second.addVertexAttribute(new VertexAttribute(SCALAR, 2, new float[]{4.0f, 5.0f}));
        final var third = points(new float[]{-7.0f, -8.0f, -9.0f});
        third.setColorData(new short[]{11, 12, 13});
        third.addVertexAttribute(new VertexAttribute(SCALAR, 3, new float[]{6.0f, 7.0f, 8.0f}));
        final var held = EnumSet.of(GeometryFeature.NORMALS, GeometryFeature.COLOR_ALPHA,
                GeometryFeature.EXTRA_ATTRIBUTES);
        final var writer = createWriter(createReader(first, second, third), new ByteArrayOutputStream(),
                Set.of(INTENSITY, SCALAR), held);

        writer.write();

        final var summary = summaryReference.get();
        assertEquals(FIVE_POINTS, summary.getPointCount());
        assertTrue(summary.hasNormals());
        assertTrue(summary.hasColors());
        assertTrue(summary.hasAlpha());
        assertEquals(List.of(INTENSITY, SCALAR), List.copyOf(summary.getAttributes().keySet()));
        assertEquals(SCALAR_COMPONENTS, summary.getAttributes().get(SCALAR));
        assertEquals(CHUNKS, written.size());

        final var a = written.get(0);
        assertEquals(RGBA, a.getColorComponents());
        final var white = new short[ALPHA_COLOR_VALUES];
        Arrays.fill(white, OPAQUE);
        assertArrayEquals(white, a.getColorData());
        assertArrayEquals(new float[COLOR_VALUES], a.getVertexAttribute(SCALAR).getValues(), FLOAT_DELTA);

        final var b = written.get(1);
        assertArrayEquals(new float[POINT_COUNT_INT], b.getNormalsData(), FLOAT_DELTA);
        assertArrayEquals(new short[]{10, 20, 30, 40}, b.getColorData());
        assertArrayEquals(new float[]{4.0f, 5.0f, 0.0f}, b.getVertexAttribute(SCALAR).getValues(), FLOAT_DELTA);
        assertArrayEquals(new float[]{0.0f}, b.getVertexAttribute(INTENSITY).getValues(), FLOAT_DELTA);

        final var c = written.get(2);
        assertArrayEquals(new short[]{11, 12, 13, 255}, c.getColorData());
        assertArrayEquals(new float[]{6.0f, 7.0f, 8.0f}, c.getVertexAttribute(SCALAR).getValues(), FLOAT_DELTA);
    }

    /**
     * Checks that a source without points writes a header and an end.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceIsEmpty_writesHeaderAndEndWithoutPoints() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, noFeatures());
        writer.setOrigin(SET_X, SET_Y, SET_Z);

        writer.write();

        assertEquals(List.of("header", "end"), calls);
        final var summary = summaryReference.get();
        assertEquals(0L, summary.getPointCount());
        assertEquals(0.0, summary.getMinX(), DELTA);
        assertEquals(0.0, summary.getMaxZ(), DELTA);
        assertArrayEquals(new double[]{1.0, 2.0, 3.0}, summary.getOrigin(), DELTA);
        assertTrue(written.isEmpty());
    }

    /**
     * Checks that a chunk without vertices is skipped.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunkHasNoVertices_skipsIt() throws Exception {
        final var writer = createWriter(createReader(new DataChunk(), points(THREE_POINTS)),
                new ByteArrayOutputStream(), null, noFeatures());

        writer.write();

        assertEquals(1, written.size());
        assertEquals(POINT_COUNT, summaryReference.get().getPointCount());
    }

    /**
     * Checks the notifications of the listener.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenListener_notifiesStartChunksProgressAndEnd() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var first = points(THREE_POINTS);
        final var second = points(THREE_POINTS);
        final var writer = createWriter(createReader(first, second), new ByteArrayOutputStream(), listener, null,
                noFeatures());

        writer.write();

        verify(listener, times(1)).onWriteStart(writer);
        verify(listener, times(1)).onChunkAvailable(writer, first);
        verify(listener, times(1)).onChunkAvailable(writer, second);
        verify(listener, times(1)).onWriteProgressChange(writer, HALF);
        verify(listener, times(1)).onWriteProgressChange(writer, 1.0f);
        verify(listener, times(1)).onWriteEnd(writer);
        verify(listener, never()).onFeatureLost(any(), any());
    }

    /**
     * Checks that progress is not notified when there are no points.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenListenerAndNoPoints_doesNotNotifyProgress() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), listener, null, noFeatures());

        writer.write();

        verify(listener, never()).onWriteProgressChange(any(), anyFloat());
        verify(listener, atLeastOnce()).onWriteEnd(writer);
    }

    /**
     * Checks that the output file is written and the temporary file is deleted.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFile_writesToFileAndDeletesTemporaryFile() throws Exception {
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        headerWritesByte = true;
        final var writer = createWriter(createReader(points(THREE_POINTS)), output, null, null, noFeatures());

        writer.write();

        assertTrue(output.exists());
        assertEquals(1, Files.readAllBytes(output.toPath()).length);
        assertEquals(0, countFiles(folder.toFile(), "pointcloud-staging-"));
    }

    /**
     * Checks that the temporary file is created in the given folder, and the stream is not closed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTemporaryFolderAndStream_usesFolderAndDoesNotCloseStream() throws Exception {
        final var temporary = Files.createDirectory(folder.resolve("temporary"));
        final var out = mock(OutputStream.class);
        final var writer = createWriter(createReader(points(THREE_POINTS)), out, null, noFeatures());
        writer.setTemporaryFolder(temporary.toFile());
        doAnswer(invocation -> {
            try (var files = Files.list(temporary)) {
                assertEquals(1L, files.count());
            }
            return null;
        }).when(writer).writeHeader(any(), any());

        assertEquals(temporary.toFile(), writer.getTemporaryFolder());
        writer.write();

        verify(out, never()).close();
        verify(out, atLeastOnce()).flush();
        try (var files = Files.list(temporary)) {
            assertEquals(0L, files.count());
        }
    }

    /**
     * Checks that a failure writing deletes the temporary file and the partly written output file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenWritingFails_deletesTemporaryAndOutputFiles() throws Exception {
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(createReader(points(THREE_POINTS)), output, null, null, noFeatures());
        doThrow(new IOException("failure")).when(writer).writePoints(any(), any(), any());

        assertThrows(IOException.class, writer::write);

        assertFalse(output.exists());
        assertEquals(0, countFiles(folder.toFile(), "pointcloud-staging-"));
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a failure reading keeps an existing output file and deletes the temporary file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenReadingFails_keepsExistingOutputAndDeletesTemporaryFile() throws Exception {
        final var output = Files.write(folder.resolve(OUTPUT_NAME), new byte[]{1, 2, 3}).toFile();
        final var reader = createReader();
        doThrow(new GeometryDataException("failure")).when(reader).read();
        final var writer = createWriter(reader, output, null, null, noFeatures());

        assertThrows(GeometryDataException.class, writer::write);

        assertEquals(EXISTING_BYTES, Files.readAllBytes(output.toPath()).length);
        assertEquals(0, countFiles(folder.toFile(), "pointcloud-staging-"));
    }

    /**
     * Checks that a corrupted chunk fails writing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunkIsNotValid_throwsGeometryDataException() throws Exception {
        final var chunk = points(THREE_POINTS);
        chunk.setNormalsData(new float[1]);
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null,
                EnumSet.of(GeometryFeature.NORMALS));

        assertThrows(GeometryDataException.class, writer::write);
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that the output cannot be the file read by the reader.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOutputIsReaderFile_throwsIOException() throws Exception {
        final var source = folder.resolve(SOURCE_NAME).toFile();
        try (var writer = new BinaryV3Writer(source, ByteOrder.LITTLE_ENDIAN, false)) {
            writer.writeChunk(points(THREE_POINTS));
            writer.finish();
        }
        final var length = source.length();

        try (var reader = new BinaryReader(source)) {
            final var writer = createWriter(reader, source, null, null, noFeatures());

            assertThrows(IOException.class, writer::write);
            assertFalse(writer.isLocked());
        }
        assertEquals(length, source.length());
    }

    /**
     * Checks that a real binary source is written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceIsBinaryFile_writesItsPoints() throws Exception {
        final var source = folder.resolve(SOURCE_NAME).toFile();
        try (var writer = new BinaryV3Writer(source, ByteOrder.LITTLE_ENDIAN, false)) {
            writer.writeChunk(points(THREE_POINTS));
            writer.finish();
        }

        try (var reader = new BinaryReader(source)) {
            final var writer = createWriter(reader, new ByteArrayOutputStream(), null, noFeatures());
            writer.write();
        }

        assertEquals(POINT_COUNT, summaryReference.get().getPointCount());
        assertArrayEquals(THREE_POINTS, written.getFirst().getVerticesCoordinatesData(), FLOAT_DELTA);
    }

    /**
     * Checks that processing a texture does nothing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void processTextureFile_whenCalled_doesNothing() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, noFeatures());
        final var textureFile = Files.createFile(folder.resolve("texture.png")).toFile();

        writer.processTextureFile(new Texture(1), textureFile);

        assertTrue(textureFile.exists());
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Provides features that the format does not hold with a chunk that has each of them.
     *
     * @return arguments with the feature and a supplier of the chunk.
     */
    private static Stream<Arguments> lostFeatures() {
        return Stream.of(
                lost(GeometryFeature.NORMALS, () -> {
                    final var chunk = points(THREE_POINTS);
                    chunk.setNormalsData(new float[THREE_POINTS.length]);
                    return chunk;
                }),
                lost(GeometryFeature.TEXTURE_COORDINATES, () -> {
                    final var chunk = points(THREE_POINTS);
                    chunk.setTextureCoordinatesData(new float[TEXTURE_VALUES]);
                    return chunk;
                }),
                lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, () -> {
                    final var chunk = points(THREE_POINTS);
                    chunk.setSecondTextureCoordinatesData(new float[TEXTURE_VALUES]);
                    return chunk;
                }),
                lost(GeometryFeature.FLOAT_COLORS, () -> {
                    final var chunk = points(THREE_POINTS);
                    chunk.setFloatColorData(new float[THREE_POINTS.length]);
                    return chunk;
                }),
                lost(GeometryFeature.COLOR_ALPHA, () -> {
                    final var chunk = points(THREE_POINTS);
                    chunk.setColorComponents(RGBA);
                    chunk.setColorData(new short[]{1, 2, 3, 100, 4, 5, 6, 100, 7, 8, 9, 100});
                    return chunk;
                }),
                lost(GeometryFeature.LINES, () -> {
                    final var chunk = points(THREE_POINTS);
                    chunk.setPrimitiveType(PrimitiveType.LINES);
                    chunk.setIndicesData(new int[]{0, 1, 1, 2});
                    return chunk;
                }),
                lost(GeometryFeature.TRIANGLES, () -> {
                    final var chunk = points(THREE_POINTS);
                    chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
                    chunk.setIndicesData(new int[]{0, 1, 2});
                    return chunk;
                }),
                lost(GeometryFeature.NAMES, () -> {
                    final var chunk = points(THREE_POINTS);
                    chunk.setName("scan");
                    return chunk;
                }),
                lost(GeometryFeature.EXTRA_ATTRIBUTES, () -> {
                    final var chunk = points(THREE_POINTS);
                    chunk.addVertexAttribute(new VertexAttribute(SCALAR, 1, new float[3]));
                    return chunk;
                }),
                lost(GeometryFeature.MATERIALS, () -> {
                    final var chunk = points(THREE_POINTS);
                    final var material = new Material();
                    material.setDiffuseRedColor(DIFFUSE_RED);
                    chunk.setMaterial(material);
                    return chunk;
                }),
                lost(GeometryFeature.TEXTURES, () -> {
                    final var chunk = points(THREE_POINTS);
                    final var material = new Material();
                    material.setDiffuseTextureMap(new Texture(THREE_POINTS.length));
                    chunk.setMaterial(material);
                    return chunk;
                }));
    }

    /**
     * Creates the arguments of a lost feature.
     *
     * @param feature feature that is lost.
     * @param chunk   supplier of a chunk that has the feature.
     * @return arguments.
     */
    private static Arguments lost(final GeometryFeature feature, final Supplier<DataChunk> chunk) {
        return Arguments.of(feature, chunk);
    }

    /**
     * Creates a chunk of points.
     *
     * @param coordinates coordinates of the points.
     * @return chunk.
     */
    private static DataChunk points(final float[] coordinates) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coordinates.clone());
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        return chunk;
    }

    /**
     * Gets an empty set of features.
     *
     * @return empty set.
     */
    private static Set<GeometryFeature> noFeatures() {
        return EnumSet.noneOf(GeometryFeature.class);
    }

    /**
     * Counts the files of a folder whose name starts with a prefix.
     *
     * @param directory folder.
     * @param prefix    prefix of the names.
     * @return number of files.
     * @throws IOException if the folder cannot be listed.
     */
    private static long countFiles(final File directory, final String prefix) throws IOException {
        try (var files = Files.list(directory.toPath())) {
            return files.filter(path -> path.getFileName().toString().startsWith(prefix)).count();
        }
    }

    /**
     * Creates a reader that returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     * @throws Exception if something fails.
     */
    private static GeometryReader createReader(final DataChunk... chunks) throws Exception {
        final var reader = mock(GeometryReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(reader).isReady();
        doReturn(iteratorOf(chunks)).when(reader).read();
        return reader;
    }

    /**
     * Creates a point cloud reader that resolves an origin and returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     * @throws Exception if something fails.
     */
    private static PointCloudReader createPointCloudReader(final DataChunk... chunks) throws Exception {
        final var reader = mock(PointCloudReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(reader).isReady();
        doAnswer(invocation -> {
            reader.resolveOrigin(ORIGIN_X + 0.5, ORIGIN_Y + 0.5, ORIGIN_Z + 0.5);
            return iteratorOf(chunks);
        }).when(reader).read();
        return reader;
    }

    /**
     * Creates an iterator over chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked iterator.
     * @throws Exception if something fails.
     */
    private static DataChunkIterator iteratorOf(final DataChunk... chunks) throws Exception {
        final var iterator = mock(DataChunkIterator.class);
        final var index = new int[1];
        when(iterator.hasNext()).thenAnswer(invocation -> index[0] < chunks.length);
        when(iterator.next()).thenAnswer(invocation -> chunks[index[0]++]);
        return iterator;
    }

    /**
     * Creates a mocked writer to a stream.
     *
     * @param reader     reader of the source.
     * @param out        output stream.
     * @param attributes names of the attributes that the format holds, or null for none.
     * @param held       features that the format holds.
     * @return mocked writer.
     */
    private PointCloudWriter createWriter(final GeometryReader reader, final OutputStream out,
            final Set<String> attributes, final Set<GeometryFeature> held) {
        return createWriter(reader, out, null, attributes, held);
    }

    /**
     * Creates a mocked writer to a stream.
     *
     * @param reader     reader of the source.
     * @param out        output stream.
     * @param listener   listener, or null.
     * @param attributes names of the attributes that the format holds, or null for none.
     * @param held       features that the format holds.
     * @return mocked writer.
     */
    private PointCloudWriter createWriter(final GeometryReader reader, final OutputStream out,
            final GeometryWriterListener listener, final Set<String> attributes, final Set<GeometryFeature> held) {
        final var writer = listener != null
                ? mock(PointCloudWriter.class,
                withSettings().useConstructor(reader, out, listener).defaultAnswer(CALLS_REAL_METHODS))
                : mock(PointCloudWriter.class,
                withSettings().useConstructor(reader, out).defaultAnswer(CALLS_REAL_METHODS));
        return record(writer, attributes, held);
    }

    /**
     * Creates a mocked writer to a file.
     *
     * @param reader     reader of the source.
     * @param output     output file.
     * @param listener   listener, or null.
     * @param attributes names of the attributes that the format holds, or null for none.
     * @param held       features that the format holds.
     * @return mocked writer.
     */
    private PointCloudWriter createWriter(final GeometryReader reader, final File output,
            final GeometryWriterListener listener, final Set<String> attributes, final Set<GeometryFeature> held) {
        final var writer = listener != null
                ? mock(PointCloudWriter.class,
                withSettings().useConstructor(reader, output, listener).defaultAnswer(CALLS_REAL_METHODS))
                : mock(PointCloudWriter.class,
                withSettings().useConstructor(reader, output).defaultAnswer(CALLS_REAL_METHODS));
        return record(writer, attributes, held);
    }

    /**
     * Stubs the abstract methods of a writer so that they record what the base class gives them.
     *
     * @param writer     mocked writer.
     * @param attributes names of the attributes that the format holds, or null for none.
     * @param held       features that the format holds.
     * @return the same writer.
     */
    private PointCloudWriter record(final PointCloudWriter writer, final Set<String> attributes,
            final Set<GeometryFeature> held) {
        try {
            doReturn(held).when(writer).getHeldFeatures();
            doAnswer(invocation -> attributes != null && attributes.contains(invocation.<String>getArgument(0)))
                    .when(writer).holdsAttribute(any());
            doAnswer(invocation -> {
                calls.add("header");
                summaryReference.set(invocation.getArgument(1));
                if (headerWritesByte) {
                    invocation.<OutputStream>getArgument(0).write(1);
                }
                return null;
            }).when(writer).writeHeader(any(), any());
            doAnswer(invocation -> {
                calls.add("points");
                written.add(invocation.getArgument(2));
                return null;
            }).when(writer).writePoints(any(), any(), any());
            doAnswer(invocation -> {
                calls.add("end");
                return null;
            }).when(writer).writeEnd(any(), any());
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
        return writer;
    }
}
