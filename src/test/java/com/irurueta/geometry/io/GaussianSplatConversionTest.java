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

import com.irurueta.geometry.io.internal.splat.GaussianSplats;
import com.irurueta.statistics.UniformRandomizer;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that a 3DGS PLY (Gaussian splats, 62 properties of degree 3) survives {@link PLYReader} and
 * {@link PLYWriter}, and its conversion to SPZ and {@code .splat} and back, within the precision of each encoding.
 */
class GaussianSplatConversionTest {

    /**
     * Seed of the random values.
     */
    private static final long SEED = 20260101L;

    /**
     * Number of components of a position, a colour or a scale.
     */
    private static final int XYZ = 3;

    /**
     * Number of components of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * Largest magnitude of a position.
     */
    private static final float POSITION_RANGE = 2.0f;

    /**
     * Largest magnitude of a DC colour coefficient.
     */
    private static final float COLOR_RANGE = 1.0f;

    /**
     * Largest magnitude of a harmonic.
     */
    private static final float HARMONIC_RANGE = 0.5f;

    /**
     * Largest magnitude of an opacity (logit).
     */
    private static final float LOGIT_RANGE = 4.0f;

    /**
     * Smallest logarithm of a scale.
     */
    private static final float MIN_LOG_SCALE = -7.0f;

    /**
     * Largest logarithm of a scale.
     */
    private static final float MAX_LOG_SCALE = -2.0f;

    /**
     * Tolerance of a scale that is stored as a float.
     */
    private static final float EXACT_ERROR = 1e-5f;

    /**
     * Number of splats.
     */
    private static final int SPLATS = 40;

    /**
     * Number of properties of a 3DGS PLY of degree 3: position, normal, 3 DC colours, 45 harmonics, opacity, 3
     * scales and 4 rotation components.
     */
    private static final int PROPERTIES = 62;

    /**
     * Number of harmonics of degree 3 (all of red, then green, then blue).
     */
    private static final int HARMONICS = 45;

    /**
     * Tolerance of the positions of SPZ (step of 24-bit fixed point numbers with 12 fractional bits).
     */
    private static final float SPZ_POSITION_ERROR = 1.0f / 4096.0f;

    /**
     * Tolerance of the logarithm of the scales of SPZ (a step of 1/16).
     */
    private static final float SPZ_SCALE_ERROR = 1.0f / 32.0f + 1e-4f;

    /**
     * Tolerance of the colour coefficients of SPZ (half a step of 1/255 over 0.15).
     */
    private static final float SPZ_COLOR_ERROR = 0.5f / 255.0f / 0.15f + 1e-4f;

    /**
     * Tolerance of the harmonics of SPZ (half of the bucket of 4 bits, 16 of 128, plus half a step of the rounding to a
     * byte).
     */
    private static final float SPZ_HARMONIC_ERROR = 8.5f / 128.0f + 1e-4f;

    /**
     * Tolerance of an opacity once converted with the sigmoid (one step of a byte).
     */
    private static final float ALPHA_ERROR = 1.0f / 255.0f;

    /**
     * Tolerance of the colour coefficients of {@code .splat} (half a step of 1/255 over the constant of the
     * harmonics).
     */
    private static final float SPLAT_COLOR_ERROR = 0.5f / 255.0f / (float) GaussianSplats.C0 + 1e-4f;

    /**
     * Minimum dot product of the unit quaternions before and after the conversion.
     */
    private static final float MIN_QUATERNION_DOT = 0.999f;

    /**
     * Names of the properties in the usual order.
     */
    private static final List<String> USUAL_ORDER = usualOrder();

    /**
     * Temporary folder.
     */
    @TempDir
    Path folder;

    /**
     * Checks that a 3DGS PLY keeps every value and name through {@link PLYReader} and {@link PLYWriter}, and that
     * the properties are written in the usual order.
     *
     * @throws Exception if something fails.
     */
    @Test
    void ply_whenGaussianSplatsOfDegreeThree_keepsEveryValueAndName() throws Exception {
        final var source = createPly();
        final var out = folder.resolve("out.ply").toFile();

        try (var reader = openPly(source)) {
            new PLYWriter(reader, out).write();
        }

        assertEquals(USUAL_ORDER, headerProperties(out));
        assertEquals(PROPERTIES, USUAL_ORDER.size());
        final var original = Splats.of(source);
        final var written = Splats.of(out);
        assertEquals(original.count, written.count);
        assertArrayEquals(original.positions, written.positions, 0.0f);
        assertEquals(original.attributes.keySet(), written.attributes.keySet());
        for (final var entry : original.attributes.entrySet()) {
            assertArrayEquals(entry.getValue(), written.attributes.get(entry.getKey()), 0.0f, entry.getKey());
        }
        assertTrue(original.attributes.containsKey("opacity"));
        assertTrue(original.attributes.containsKey("f_rest_44"));
    }

    /**
     * Checks PLY to SPZ to PLY, within the precision of SPZ.
     *
     * @throws Exception if something fails.
     */
    @Test
    void spz_whenGaussianSplatsOfDegreeThree_keepsValuesWithinPrecision() throws Exception {
        final var source = createPly();
        final var spz = folder.resolve("splats.spz").toFile();
        final var out = folder.resolve("back.ply").toFile();

        try (var reader = openPly(source)) {
            final var writer = new SPZWriter(reader, spz);
            writer.write();
            // the splat attributes and the three degrees of harmonics are all held
            assertEquals(EnumSet.of(GeometryFeature.NORMALS), writer.getLostFeatures());
        }
        try (var reader = GeometryReader.create(spz)) {
            assertEquals(GeometryFormat.SPZ, reader.getGeometryFormat());
            new PLYWriter(reader, out).write();
        }

        final var original = Splats.of(source);
        final var back = Splats.of(out);
        assertEquals(original.count, back.count);
        assertArrayEquals(original.positions, back.positions, SPZ_POSITION_ERROR);
        assertAttributes(original, back, "f_dc_", XYZ, SPZ_COLOR_ERROR);
        assertAttributes(original, back, "scale_", XYZ, SPZ_SCALE_ERROR);
        assertAttributes(original, back, "f_rest_", HARMONICS, SPZ_HARMONIC_ERROR);
        assertOpacity(original, back);
        assertRotations(original, back);
        // same order, without the normals that SPZ does not hold
        final var withoutNormals = new ArrayList<>(USUAL_ORDER);
        withoutNormals.removeAll(List.of("nx", "ny", "nz"));
        assertEquals(withoutNormals, headerProperties(out));
    }

    /**
     * Checks PLY to {@code .splat} to PLY: the harmonics are lost and the rest is kept within the precision.
     *
     * @throws Exception if something fails.
     */
    @Test
    void splat_whenGaussianSplatsOfDegreeThree_losesHarmonicsAndKeepsTheRest() throws Exception {
        final var source = createPly();
        final var splat = folder.resolve("splats.splat").toFile();
        final var out = folder.resolve("back.ply").toFile();

        try (var reader = openPly(source)) {
            final var writer = new SPLATWriter(reader, splat);
            writer.write();
            // the normals of the PLY are lost too, because a splat has none
            assertEquals(EnumSet.of(GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES),
                    writer.getLostFeatures());
        }
        assertEquals(0L, splat.length() % SPLATReader.RECORD_BYTES);
        assertEquals((long) SPLATS * SPLATReader.RECORD_BYTES, splat.length());
        try (var reader = GeometryReader.create(splat)) {
            assertEquals(GeometryFormat.SPLAT, reader.getGeometryFormat());
            new PLYWriter(reader, out).write();
        }

        final var original = Splats.of(source);
        final var back = Splats.of(out);
        assertEquals(original.count, back.count);
        assertArrayEquals(original.positions, back.positions, 0.0f);
        assertAttributes(original, back, "f_dc_", XYZ, SPLAT_COLOR_ERROR);
        assertAttributes(original, back, "scale_", XYZ, EXACT_ERROR);
        assertOpacity(original, back);
        assertRotations(original, back);
        assertFalse(back.attributes.containsKey("f_rest_0"));
        assertFalse(headerProperties(out).contains("f_rest_0"));
    }

    /**
     * Compares the components of an attribute of two sets of splats.
     *
     * @param original  original splats.
     * @param back      splats after the conversion.
     * @param prefix    prefix of the names.
     * @param count     number of attributes.
     * @param tolerance maximum absolute difference.
     */
    private static void assertAttributes(final Splats original, final Splats back, final String prefix,
                                         final int count, final float tolerance) {
        for (var i = 0; i < count; i++) {
            final var name = prefix + i;
            assertNotNull(back.attributes.get(name), name);
            assertArrayEquals(original.attributes.get(name), back.attributes.get(name), tolerance, name);
        }
    }

    /**
     * Compares the opacities through the sigmoid, because they are stored as bytes.
     *
     * @param original original splats.
     * @param back     splats after the conversion.
     */
    private static void assertOpacity(final Splats original, final Splats back) {
        final var a = original.attributes.get("opacity");
        final var b = back.attributes.get("opacity");
        for (var i = 0; i < a.length; i++) {
            assertEquals(GaussianSplats.sigmoid(a[i]), GaussianSplats.sigmoid(b[i]), ALPHA_ERROR);
        }
    }

    /**
     * Compares the rotations as unit quaternions, ignoring the sign.
     *
     * @param original original splats.
     * @param back     splats after the conversion.
     */
    private static void assertRotations(final Splats original, final Splats back) {
        for (var i = 0; i < original.count; i++) {
            var dot = 0.0f;
            var normA = 0.0f;
            var normB = 0.0f;
            for (var c = 0; c < QUATERNION; c++) {
                final var a = original.attributes.get("rot_" + c)[i];
                final var b = back.attributes.get("rot_" + c)[i];
                dot += a * b;
                normA += a * a;
                normB += b * b;
            }
            assertTrue(Math.abs(dot) / Math.sqrt(normA * normB) > MIN_QUATERNION_DOT, "rotation " + i);
        }
    }

    /**
     * Opens a PLY with its extra attributes.
     *
     * @param file file.
     * @return loader.
     * @throws Exception if something fails.
     */
    private static PLYReader openPly(final File file) throws Exception {
        final var reader = new PLYReader(file);
        reader.setExtraAttributesEnabled(true);
        return reader;
    }

    /**
     * Gets the names of the properties of the vertices of a PLY file, in the order of its header.
     *
     * @param file PLY file.
     * @return names.
     * @throws IOException if an I/O error occurs.
     */
    private static List<String> headerProperties(final File file) throws IOException {
        final var bytes = Files.readAllBytes(file.toPath());
        final var text = new String(bytes, 0, Math.min(bytes.length, 8192), StandardCharsets.ISO_8859_1);
        final var header = text.substring(0, text.indexOf("end_header"));
        final var names = new ArrayList<String>();
        for (final var line : header.split("\r?\n")) {
            if (line.startsWith("property float ")) {
                names.add(line.substring("property float ".length()).trim());
            }
        }
        return names;
    }

    /**
     * Names of the properties of a 3DGS PLY of degree 3 in the usual order.
     *
     * @return names.
     */
    private static List<String> usualOrder() {
        final var names = new ArrayList<>(List.of("x", "y", "z", "nx", "ny", "nz"));
        for (var i = 0; i < XYZ; i++) {
            names.add("f_dc_" + i);
        }
        for (var i = 0; i < HARMONICS; i++) {
            names.add("f_rest_" + i);
        }
        names.add("opacity");
        for (var i = 0; i < XYZ; i++) {
            names.add("scale_" + i);
        }
        for (var i = 0; i < QUATERNION; i++) {
            names.add("rot_" + i);
        }
        return names;
    }

    /**
     * Creates a binary little endian 3DGS PLY of degree 3 with random values.
     *
     * @return file.
     * @throws IOException if an I/O error occurs.
     */
    private File createPly() throws IOException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var header = new StringBuilder("ply\nformat binary_little_endian 1.0\nelement vertex ")
                .append(SPLATS).append('\n');
        for (final var name : USUAL_ORDER) {
            header.append("property float ").append(name).append('\n');
        }
        header.append("end_header\n");
        final var head = header.toString().getBytes(StandardCharsets.US_ASCII);
        final var buffer = ByteBuffer.allocate(head.length + SPLATS * PROPERTIES * Float.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(head);
        for (var i = 0; i < SPLATS; i++) {
            for (var p = 0; p < XYZ; p++) {
                buffer.putFloat(randomizer.nextFloat(-POSITION_RANGE, POSITION_RANGE));
            }
            for (var p = 0; p < XYZ; p++) {
                buffer.putFloat(0.0f);
            }
            for (var p = 0; p < XYZ; p++) {
                buffer.putFloat(randomizer.nextFloat(-COLOR_RANGE, COLOR_RANGE));
            }
            for (var p = 0; p < HARMONICS; p++) {
                buffer.putFloat(randomizer.nextFloat(-HARMONIC_RANGE, HARMONIC_RANGE));
            }
            buffer.putFloat(randomizer.nextFloat(-LOGIT_RANGE, LOGIT_RANGE));
            for (var p = 0; p < XYZ; p++) {
                buffer.putFloat(randomizer.nextFloat(MIN_LOG_SCALE, MAX_LOG_SCALE));
            }
            final var q = new float[QUATERNION];
            var norm = 0.0f;
            for (var p = 0; p < QUATERNION; p++) {
                q[p] = randomizer.nextFloat(-COLOR_RANGE, COLOR_RANGE);
                norm += q[p] * q[p];
            }
            norm = (float) Math.sqrt(norm);
            for (var p = 0; p < QUATERNION; p++) {
                buffer.putFloat(q[p] / norm);
            }
        }
        final var file = folder.resolve("splats.ply");
        Files.write(file, buffer.array());
        return file.toFile();
    }

    /**
     * Values of a file of splats.
     *
     * @param count      number of splats.
     * @param positions  positions of all the splats.
     * @param attributes values of each attribute, by name.
     */
    private record Splats(int count, float[] positions, Map<String, float[]> attributes) {

        /**
         * Reads a file of splats.
         *
         * @param file file to be read.
         * @return values.
         * @throws Exception if something fails.
         */
        static Splats of(final File file) throws Exception {
            final var positions = new ArrayList<Float>();
            final var attributes = new LinkedHashMap<String, List<Float>>();
            try (var reader = openAny(file)) {
                final var iterator = reader.read();
                while (iterator.hasNext()) {
                    final var chunk = iterator.next();
                    for (final var value : chunk.getVerticesCoordinatesData()) {
                        positions.add(value);
                    }
                    for (final var attribute : chunk.getVertexAttributes()) {
                        final var list = attributes.computeIfAbsent(attribute.getName(), k -> new ArrayList<>());
                        for (final var value : attribute.getValues()) {
                            list.add(value);
                        }
                    }
                }
            }
            final var result = new LinkedHashMap<String, float[]>();
            attributes.forEach((name, list) -> result.put(name, toArray(list)));
            final var all = toArray(positions);
            return new Splats(all.length / 3, all, result);
        }

        /**
         * Opens a file with the extra attributes enabled if it is a PLY.
         *
         * @param file file.
         * @return loader.
         * @throws Exception if something fails.
         */
        private static GeometryReader openAny(final File file) throws Exception {
            final var reader = GeometryReader.create(file);
            if (reader instanceof PLYReader ply) {
                ply.setExtraAttributesEnabled(true);
            }
            return reader;
        }

        /**
         * Converts a list to an array.
         *
         * @param list list.
         * @return array.
         */
        private static float[] toArray(final List<Float> list) {
            final var array = new float[list.size()];
            for (var i = 0; i < array.length; i++) {
                array[i] = list.get(i);
            }
            return array;
        }
    }
}
