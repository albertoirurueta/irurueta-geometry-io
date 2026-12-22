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

import com.irurueta.geometry.io.internal.splat.GaussianSplats;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link AbstractSplatWriter}, through a mock whose abstract methods record what the base class gives them.
 */
class AbstractSplatWriterTest {

    /**
     * Tolerance of float comparisons.
     */
    private static final float DELTA = 1e-5f;

    /**
     * Tolerance of double comparisons.
     */
    private static final double DOUBLE_DELTA = 1e-9;

    /**
     * Default scale used by the tests that set one.
     */
    private static final float SCALE = 0.05f;

    /**
     * Number of points of the chunks of tests.
     */
    private static final int POINTS = 2;

    /**
     * Origin of the point cloud source.
     */
    private static final double SOURCE_ORIGIN = 500000.5;

    /**
     * Origin that is set.
     */
    private static final double SET_ORIGIN = 3.0;

    /**
     * Number of harmonics of degree 1.
     */
    private static final int DEGREE_ONE_HARMONICS = 9;

    /**
     * Number of harmonics that is not valid.
     */
    private static final int WRONG_HARMONICS = 8;

    /**
     * Number of components of colors with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of components of colors without alpha.
     */
    private static final int RGB = 3;

    /**
     * Number of coordinates of an origin.
     */
    private static final int ORIGIN_AXES = 3;

    /**
     * Value of the first splat of the {@code f_dc} attributes.
     */
    private static final float DC_VALUE = 0.1f;

    /**
     * Value of the first splat of the opacity.
     */
    private static final float OPACITY_VALUE = 0.2f;

    /**
     * Value of the first splat of the scales.
     */
    private static final float SCALE_VALUE = 0.3f;

    /**
     * Value of the first splat of the rotations.
     */
    private static final float ROTATION_VALUE = 0.4f;

    /**
     * Number of scale attributes.
     */
    private static final int SCALE_COMPONENTS = 3;

    /**
     * Number of rotation attributes.
     */
    private static final int ROTATION_COMPONENTS = 4;

    /**
     * Index of the harmonic that is checked.
     */
    private static final int HARMONIC_INDEX = 5;

    /**
     * Green of the first color of tests.
     */
    private static final short GREEN_1 = 20;

    /**
     * Blue of the first color of tests.
     */
    private static final short BLUE_1 = 30;

    /**
     * Blue of the second color of tests.
     */
    private static final short BLUE_2 = 60;

    /**
     * Alpha of the first color of tests.
     */
    private static final short HALF_ALPHA = 128;

    /**
     * Opaque 8-bit alpha.
     */
    private static final short OPAQUE = 255;

    /**
     * Summary recorded by the mocked header.
     */
    private final AtomicReference<PointCloudWriter.Summary> summaryReference = new AtomicReference<>();

    /**
     * Chunks recorded by the mocked second step.
     */
    private final List<DataChunk> written = new ArrayList<>();

    /**
     * Clears the recorded data.
     */
    @BeforeEach
    void setUp() {
        summaryReference.set(null);
        written.clear();
    }

    /**
     * Checks the constructors.
     *
     * @param folder temporary folder.
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenFileAndStream_isReady(@TempDir final Path folder) throws Exception {
        final var out = new ByteArrayOutputStream();
        final var file = folder.resolve("splat.bin").toFile();
        final var listener = mock(GeometryWriterListener.class);

        final var stream = mock(AbstractSplatWriter.class,
                withSettings().useConstructor(loader(), out).defaultAnswer(CALLS_REAL_METHODS));
        final var streamAndListener = mock(AbstractSplatWriter.class,
                withSettings().useConstructor(loader(), out, listener).defaultAnswer(CALLS_REAL_METHODS));
        final var onFile = mock(AbstractSplatWriter.class,
                withSettings().useConstructor(loader(), file).defaultAnswer(CALLS_REAL_METHODS));
        final var onFileAndListener = mock(AbstractSplatWriter.class,
                withSettings().useConstructor(loader(), file, listener).defaultAnswer(CALLS_REAL_METHODS));

        assertTrue(stream.isReady());
        assertEquals(listener, streamAndListener.getListener());
        assertEquals(file, onFile.getFile());
        assertEquals(listener, onFileAndListener.getListener());
        assertEquals(AbstractSplatWriter.DEFAULT_SCALE, stream.getDefaultScale());
    }

    /**
     * Checks that the default scale can be set.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setDefaultScale_whenPositiveAndFinite_isReturned() throws Exception {
        final var writer = createWriter(loader());

        writer.setDefaultScale(SCALE);

        assertEquals(SCALE, writer.getDefaultScale());
    }

    /**
     * Checks that invalid scales are rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setDefaultScale_whenNotPositiveOrNotFinite_throwsIllegalArgumentException() throws Exception {
        final var writer = createWriter(loader());

        assertThrows(IllegalArgumentException.class, () -> writer.setDefaultScale(0.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.setDefaultScale(-1.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.setDefaultScale(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> writer.setDefaultScale(Float.POSITIVE_INFINITY));
        assertEquals(AbstractSplatWriter.DEFAULT_SCALE, writer.getDefaultScale());
    }

    /**
     * Checks that the scale cannot be set while writing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setDefaultScale_whenLocked_throwsLockedException() throws Exception {
        final var writer = createWriter(loader());
        writer.locked = true;

        assertThrows(LockedException.class, () -> writer.setDefaultScale(SCALE));
    }

    /**
     * Checks that the origin of a point cloud source is ignored, but one that is set is used.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getOrigin_whenSourceHasOrigin_ignoresItUnlessSet() throws Exception {
        final var source = mock(PointCloudLoader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(source).isReady();
        source.resolveOrigin(SOURCE_ORIGIN, SOURCE_ORIGIN, SOURCE_ORIGIN);
        final var writer = createWriter(source);

        assertArrayEquals(new double[ORIGIN_AXES], writer.getOrigin(), DOUBLE_DELTA);

        writer.setOrigin(SET_ORIGIN, SET_ORIGIN, SET_ORIGIN);
        assertArrayEquals(new double[]{SET_ORIGIN, SET_ORIGIN, SET_ORIGIN}, writer.getOrigin(), DOUBLE_DELTA);
    }

    /**
     * Checks the held features.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getHeldFeatures_whenCalled_holdsColorsAlphaAndAttributes() throws Exception {
        final var held = createWriter(loader()).getHeldFeatures();

        assertTrue(held.contains(GeometryFeature.VERTEX_COLORS));
        assertTrue(held.contains(GeometryFeature.COLOR_ALPHA));
        assertTrue(held.contains(GeometryFeature.EXTRA_ATTRIBUTES));
        assertFalse(held.contains(GeometryFeature.NORMALS));
    }

    /**
     * Checks which attributes are held.
     *
     * @throws Exception if something fails.
     */
    @Test
    void holdsAttribute_whenName_isTrueOnlyForSplatAttributes() throws Exception {
        final var writer = createWriter(loader());

        for (final var name : new String[]{"f_dc_0", "f_dc_2", "opacity", "scale_0", "scale_2", "rot_0", "rot_3",
                "f_rest_0", "f_rest_71"}) {
            assertTrue(writer.holdsAttribute(name), name);
        }
        for (final var name : new String[]{"f_dc_3", "scale_3", "rot_4", "f_rest_72", "intensity", "x", ""}) {
            assertFalse(writer.holdsAttribute(name), name);
        }
    }

    /**
     * Checks that harmonics are not held when the format does not hold them.
     *
     * @throws Exception if something fails.
     */
    @Test
    void holdsAttribute_whenNoHarmonics_isFalseForRest() throws Exception {
        final var writer = createWriter(loader());
        doReturn(false).when(writer).holdsHarmonics();

        assertFalse(writer.holdsAttribute("f_rest_0"));
        assertTrue(writer.holdsAttribute("f_dc_0"));
        assertFalse(writer.holdsHarmonics());
    }

    /**
     * Checks that harmonics are held by default.
     *
     * @throws Exception if something fails.
     */
    @Test
    void holdsHarmonics_whenDefault_isTrue() throws Exception {
        assertTrue(createWriter(loader()).holdsHarmonics());
    }

    /**
     * Checks a view of a chunk that has every set of attributes.
     *
     * @throws Exception if something fails.
     */
    @Test
    void splat_whenEverySet_readsAttributes() throws Exception {
        final var chunk = points();
        add(chunk, "f_dc_", RGB, DC_VALUE);
        add(chunk, "opacity", 1, OPACITY_VALUE);
        add(chunk, "scale_", SCALE_COMPONENTS, SCALE_VALUE);
        add(chunk, "rot_", ROTATION_COMPONENTS, ROTATION_VALUE);
        for (var i = 0; i < DEGREE_ONE_HARMONICS; i++) {
            chunk.addVertexAttribute(new VertexAttribute("f_rest_" + i, 1, new float[]{i, -i}));
        }

        final var view = view(chunk);

        assertEquals(1, view.getDegree());
        assertEquals(DEGREE_ONE_HARMONICS, view.getHarmonicsCount());
        assertEquals(POINTS, view.getCount());
        assertEquals(1.0f, view.getPosition(1, 0), DELTA);
        assertEquals(2.0f, view.getPosition(1, 1), DELTA);
        assertEquals(2 * DC_VALUE, view.getDc(1, 1), DELTA);
        assertEquals(2 * OPACITY_VALUE, view.getOpacity(1), DELTA);
        assertEquals(2 * SCALE_VALUE, view.getScale(1, 2), DELTA);
        assertEquals(2 * ROTATION_VALUE, view.getRotation(1, ROTATION_COMPONENTS - 1), DELTA);
        assertEquals(-HARMONIC_INDEX, view.getHarmonic(1, HARMONIC_INDEX), DELTA);
    }

    /**
     * Checks the defaults of a source without splat attributes and without colors: white, opaque, round and
     * not rotated.
     *
     * @throws Exception if something fails.
     */
    @Test
    void splat_whenNoAttributesAndNoColors_givesWhiteOpaqueDefaults() throws Exception {
        final var view = view(points());

        assertEquals(0, view.getDegree());
        assertEquals(GaussianSplats.splatColorToDc(OPAQUE), view.getDc(0, 0), DELTA);
        assertEquals(GaussianSplats.alphaToLogit(OPAQUE), view.getOpacity(0), DELTA);
        assertEquals(GaussianSplats.scaleToLog(SCALE), view.getScale(0, 1), DELTA);
        assertEquals(1.0f, view.getRotation(0, 0), DELTA);
        assertEquals(0.0f, view.getRotation(0, 1), DELTA);
    }

    /**
     * Checks that colors of the vertices give the color and the opacity.
     *
     * @throws Exception if something fails.
     */
    @Test
    void splat_whenVertexColorsWithAlpha_usesThemForColorAndOpacity() throws Exception {
        final var chunk = points();
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{10, GREEN_1, BLUE_1, HALF_ALPHA, 40, 50, BLUE_2, OPAQUE});

        final var view = view(chunk);

        assertEquals(GaussianSplats.splatColorToDc(GREEN_1), view.getDc(0, 1), DELTA);
        assertEquals(GaussianSplats.splatColorToDc(BLUE_2), view.getDc(1, 2), DELTA);
        assertEquals(GaussianSplats.alphaToLogit(HALF_ALPHA), view.getOpacity(0), DELTA);
        assertEquals(GaussianSplats.alphaToLogit(OPAQUE), view.getOpacity(1), DELTA);
    }

    /**
     * Checks that colors without alpha give an opaque splat.
     *
     * @throws Exception if something fails.
     */
    @Test
    void splat_whenVertexColorsWithoutAlpha_isOpaque() throws Exception {
        final var chunk = points();
        chunk.setColorComponents(RGB);
        chunk.setColorData(new short[]{10, GREEN_1, BLUE_1, 40, 50, BLUE_2});

        final var view = view(chunk);

        assertEquals(GaussianSplats.splatColorToDc(BLUE_1), view.getDc(0, 2), DELTA);
        assertEquals(GaussianSplats.alphaToLogit(OPAQUE), view.getOpacity(0), DELTA);
    }

    /**
     * Checks that an incomplete set of attributes is not used, and that a wrong number of harmonics gives none.
     *
     * @throws Exception if something fails.
     */
    @Test
    void splat_whenSetsAreIncomplete_usesDefaults() throws Exception {
        final var chunk = points();
        chunk.addVertexAttribute(new VertexAttribute("f_dc_0", 1, new float[]{5, 5}));
        chunk.addVertexAttribute(new VertexAttribute("scale_0", 1, new float[]{5, 5}));
        chunk.addVertexAttribute(new VertexAttribute("scale_1", 1, new float[]{5, 5}));
        chunk.addVertexAttribute(new VertexAttribute("scale_2", 2, new float[]{5, 5, 5, 5}));
        chunk.addVertexAttribute(new VertexAttribute("opacity", 2, new float[]{5, 5, 5, 5}));
        for (var i = 0; i < WRONG_HARMONICS; i++) {
            chunk.addVertexAttribute(new VertexAttribute("f_rest_" + i, 1, new float[]{1, 1}));
        }

        final var view = view(chunk);

        assertEquals(0, view.getDegree());
        assertEquals(GaussianSplats.splatColorToDc(OPAQUE), view.getDc(0, 0), DELTA);
        assertEquals(GaussianSplats.scaleToLog(SCALE), view.getScale(0, 0), DELTA);
        assertEquals(GaussianSplats.alphaToLogit(OPAQUE), view.getOpacity(0), DELTA);
    }

    /**
     * Adds attributes whose value for the first splat is the multiplier times the index of the attribute plus one, and
     * for the second one twice the multiplier.
     *
     * @param chunk      chunk.
     * @param name       name, or prefix when there are several.
     * @param count      number of attributes.
     * @param multiplier value of the first splat.
     */
    private static void add(final DataChunk chunk, final String name, final int count, final float multiplier) {
        for (var i = 0; i < count; i++) {
            final var attributeName = count == 1 ? name : name + i;
            chunk.addVertexAttribute(new VertexAttribute(attributeName, 1,
                    new float[]{multiplier * (i + 1), 2 * multiplier}));
        }
    }

    /**
     * Creates a chunk of two points.
     *
     * @return chunk.
     */
    private static DataChunk points() {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 2, 3});
        return chunk;
    }

    /**
     * Writes a chunk and gets the view of the chunk that the writer gives.
     *
     * @param chunk chunk to be written.
     * @return view bound to the written chunk.
     * @throws Exception if something fails.
     */
    private AbstractSplatWriter.Splat view(final DataChunk chunk) throws Exception {
        final var writer = createWriter(loader(chunk));

        writer.write();

        final var result = new AbstractSplatWriter.Splat(summaryReference.get(), SCALE);
        result.bind(written.getFirst());
        return result;
    }

    /**
     * Creates a loader that returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked loader.
     * @throws Exception if something fails.
     */
    private static GeometryLoader loader(final DataChunk... chunks) throws Exception {
        final var loader = mock(GeometryLoader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(loader).isReady();
        final var iterator = mock(GeometryLoaderIterator.class);
        final var index = new int[1];
        when(iterator.hasNext()).thenAnswer(invocation -> index[0] < chunks.length);
        when(iterator.next()).thenAnswer(invocation -> chunks[index[0]++]);
        doReturn(iterator).when(loader).load();
        return loader;
    }

    /**
     * Creates a mocked writer to a stream, whose abstract methods record what the base class gives them.
     *
     * @param loader loader of the source.
     * @return mocked writer.
     * @throws Exception if something fails.
     */
    private AbstractSplatWriter createWriter(final GeometryLoader loader) throws Exception {
        final var writer = mock(AbstractSplatWriter.class,
                withSettings().useConstructor(loader, new ByteArrayOutputStream()).defaultAnswer(CALLS_REAL_METHODS));
        doAnswer(invocation -> {
            summaryReference.set(invocation.getArgument(1));
            return null;
        }).when(writer).writeHeader(any(), any());
        doAnswer(invocation -> {
            written.add(invocation.getArgument(2));
            return null;
        }).when(writer).writePoints(any(), any(), any());
        doAnswer(invocation -> null).when(writer).writeEnd(any(), any());
        return writer;
    }
}
