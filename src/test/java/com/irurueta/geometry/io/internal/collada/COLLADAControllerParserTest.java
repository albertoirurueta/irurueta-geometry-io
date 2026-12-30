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
package com.irurueta.geometry.io.internal.collada;

import com.irurueta.geometry.io.internal.collada.COLLADAModel.MorphWeightSource;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Skin;
import com.irurueta.geometry.io.internal.core.XmlReaders;
import com.irurueta.statistics.UniformRandomizer;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link COLLADAControllerParser}.
 */
class COLLADAControllerParserTest {

    /**
     * Seed of the random numbers.
     */
    private static final long SEED = 97L;

    /**
     * Number of influences kept by default in the tests.
     */
    private static final int TWO_INFLUENCES = 2;

    /**
     * Tolerance of the weights.
     */
    private static final float TOLERANCE = 1e-6f;

    /**
     * Tolerance of the values of matrices and morph weights.
     */
    private static final double EXACT = 0.0;

    /**
     * Number of positions of the test with many positions, more than two blocks.
     */
    private static final int MANY_POSITIONS = 3 * COLLADAControllerParser.BLOCK_POSITIONS;

    /**
     * Number of different weights of the test with many positions.
     */
    private static final int MANY_WEIGHTS = 20_000;

    /**
     * Number of influences of the positions that do not fit together in a block.
     */
    private static final int LARGE_POSITION = 30_000;

    /**
     * Number of positions with many influences.
     */
    private static final int LARGE_POSITIONS = 3;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Position of the x translation in a matrix by columns.
     */
    private static final int TRANSLATION_X = 12;

    /**
     * Number of positions of the test of positions without weight.
     */
    private static final int FOUR_POSITIONS = 4;

    /**
     * Number of distinct values of the weights of the test with many positions.
     */
    private static final int WEIGHT_VALUES = 100;

    /**
     * Divisor of the values of the weights of the test with many positions.
     */
    private static final float WEIGHT_DIVISOR = 128.0f;

    /**
     * Number of joints of the samples.
     */
    private static final int JOINTS = 3;

    /**
     * Weights 0.1, 0.2, 0.3 and 0.4 of the samples.
     */
    private static final String WEIGHTS = floats("w", "0.1 0.2 0.3 0.4", 4, 1, 0);

    /**
     * Two inputs of {@code vertex_weights}, joints first.
     */
    private static final String INPUTS = input("JOINT", "j", 0) + input("WEIGHT", "w", 1);

    /**
     * Joints by SID.
     */
    private static final String NAMES = names("j", "Name_array", "a b c", JOINTS);

    /**
     * Element {@code joints} without matrices.
     */
    private static final String PLAIN_JOINTS = "<joints>" + input("JOINT", "j") + "</joints>";

    /**
     * A skin keeps the SIDs of its joints and gives its matrices by columns.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenNameArrayAndMatrices_keepsSidsAndMatricesByColumns() throws Exception {
        final var matrices = "1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16";
        final var repeated = (matrices + " ").repeat(JOINTS);
        final var content = NAMES + WEIGHTS + floats("m", repeated, JOINTS, MATRIX_VALUES, 0)
                + "<joints>" + input("JOINT", "j") + input("INV_BIND_MATRIX", "m") + "</joints>"
                + vertexWeights(1, INPUTS, "1", "1 3");
        try (var skin = skin(content, TWO_INFLUENCES)) {
            assertEquals(List.of("a", "b", "c"), skin.joints());
            assertFalse(skin.byId());
            assertFalse(skin.usesBindShape());
            assertEquals(1, skin.positionCount());
            assertEquals(JOINTS * MATRIX_VALUES, skin.inverseBindMatrices().length);
            assertArrayEquals(new double[]{1, 5, 9, 13, 2, 6, 10, 14, 3, 7, 11, 15, 4, 8, 12, 16},
                    Arrays.copyOfRange(skin.inverseBindMatrices(), MATRIX_VALUES, 2 * MATRIX_VALUES), EXACT);
        }
    }

    /**
     * Joints of an {@code IDREF_array} are identifiers, and a skin without matrices has none.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenIdrefArrayWithoutMatrices_byIdAndNullMatrices() throws Exception {
        final var content = names("j", "IDREF_array", "a b c", JOINTS) + WEIGHTS + PLAIN_JOINTS
                + vertexWeights(1, INPUTS, "1", "2 0");
        try (var skin = skin(content, TWO_INFLUENCES)) {
            assertTrue(skin.byId());
            assertNull(skin.inverseBindMatrices());
        }
    }

    /**
     * Offsets of the inputs and other inputs are honoured.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenInputsInOtherOrderWithExtraOne_readsInfluences() throws Exception {
        final var inputs = input("WEIGHT", "w", 0) + input("JOINT", "j", 2) + input("OTHER", "w", 1);
        final var content = NAMES + WEIGHTS + PLAIN_JOINTS + vertexWeights(2, inputs, "1 1", "3 9 1 0 9 2");
        try (var skin = skin(content, TWO_INFLUENCES)) {
            assertArrayEquals(new int[]{1, 0, 2, 0}, joints(skin));
            assertArrayEquals(new float[]{1, 0, 1, 0}, weights(skin), TOLERANCE);
        }
    }

    /**
     * Weights shared by many positions, in any order, with an accessor with offset and stride, are read for each
     * influence, through several blocks.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenSharedWeightsInRandomOrder_readsEachWeight() throws Exception {
        final var random = new UniformRandomizer(new Random(SEED));
        final var values = new StringBuilder("0");
        final var expectedValues = new float[MANY_WEIGHTS];
        for (var i = 0; i < MANY_WEIGHTS; i++) {
            expectedValues[i] = (i % WEIGHT_VALUES + 1) / WEIGHT_DIVISOR;
            values.append(' ').append(expectedValues[i]).append(" 0");
        }
        final var v = new StringBuilder();
        final var counts = new StringBuilder();
        final var expectedJoints = new int[MANY_POSITIONS * TWO_INFLUENCES];
        final var expectedWeights = new float[MANY_POSITIONS * TWO_INFLUENCES];
        for (var i = 0; i < MANY_POSITIONS; i++) {
            final var first = random.nextInt(0, MANY_WEIGHTS);
            final var second = random.nextInt(0, MANY_WEIGHTS);
            counts.append("2 ");
            v.append("0 ").append(first).append(" 2 ").append(second).append(' ');
            expectedJoints[i * TWO_INFLUENCES + 1] = 2;
            final var sum = (double) expectedValues[first] + expectedValues[second];
            expectedWeights[i * TWO_INFLUENCES] = (float) (expectedValues[first] / sum);
            expectedWeights[i * TWO_INFLUENCES + 1] = (float) (expectedValues[second] / sum);
        }
        final var content = NAMES + floats("w", values.toString(), MANY_WEIGHTS, 2, 1) + PLAIN_JOINTS
                + vertexWeights(MANY_POSITIONS, INPUTS, counts.toString(), v.toString());
        try (var skin = skin(content, TWO_INFLUENCES)) {
            assertEquals(MANY_POSITIONS, skin.positionCount());
            assertArrayEquals(expectedJoints, joints(skin));
            assertArrayEquals(expectedWeights, weights(skin), TOLERANCE);
        }
    }

    /**
     * Positions whose influences do not fit together in a block are read in several blocks.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenPositionsDoNotFitInABlock_readsAll() throws Exception {
        final var counts = (LARGE_POSITION + " ").repeat(LARGE_POSITIONS);
        final var v = "1 3 ".repeat(LARGE_POSITION * LARGE_POSITIONS);
        final var content = NAMES + WEIGHTS + PLAIN_JOINTS
                + vertexWeights(LARGE_POSITIONS, INPUTS, counts, v);
        try (var skin = skin(content, 1)) {
            assertArrayEquals(new int[]{1, 1, 1}, joints(skin));
            assertArrayEquals(new float[]{1, 1, 1}, weights(skin), TOLERANCE);
        }
    }

    /**
     * The joint index -1 is one more joint after the last one.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenBindShapeIndex_usesJointAfterLast() throws Exception {
        final var content = NAMES + WEIGHTS + PLAIN_JOINTS + vertexWeights(1, INPUTS, "2", "-1 2 0 0");
        try (var skin = skin(content, TWO_INFLUENCES)) {
            assertTrue(skin.usesBindShape());
            assertArrayEquals(new int[]{JOINTS, 0}, joints(skin));
            assertArrayEquals(new float[]{0.75f, 0.25f}, weights(skin), TOLERANCE);
        }
    }

    /**
     * Positions without influences, or without positive weights, follow the bind shape.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenPositionWithoutPositiveWeight_getsBindShape() throws Exception {
        final var content = NAMES + floats("w", "0 -1 1", 3, 1, 0) + PLAIN_JOINTS
                + vertexWeights(FOUR_POSITIONS, INPUTS, "0 2 1 0", "1 0 2 1 2 2");
        try (var skin = skin(content, TWO_INFLUENCES)) {
            assertTrue(skin.usesBindShape());
            assertEquals(FOUR_POSITIONS, skin.positionCount());
            assertArrayEquals(new int[]{JOINTS, 0, JOINTS, 0, 2, 0, JOINTS, 0}, joints(skin));
            assertArrayEquals(new float[]{1, 0, 1, 0, 1, 0, 1, 0}, weights(skin), TOLERANCE);
        }
    }

    /**
     * Only the largest weights are kept, normalised, and a bind shape that is dropped is not used.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenMoreInfluencesThanLimit_keepsLargestNormalised() throws Exception {
        final var content = NAMES + WEIGHTS + PLAIN_JOINTS + vertexWeights(1, INPUTS, "3", "-1 0 1 2 2 3");
        try (var skin = skin(content, TWO_INFLUENCES)) {
            assertFalse(skin.usesBindShape());
            assertArrayEquals(new int[]{2, 1}, joints(skin));
            assertArrayEquals(new float[]{4.0f / 7.0f, 3.0f / 7.0f}, weights(skin), TOLERANCE);
        }
    }

    /**
     * Matrices whose joints are in another source are matched by name.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenJointsUseAnotherSource_matchesMatricesByName() throws Exception {
        final var first = "1 0 0 1 0 1 0 0 0 0 1 0 0 0 0 1";
        final var second = "1 0 0 2 0 1 0 0 0 0 1 0 0 0 0 1";
        final var third = "1 0 0 3 0 1 0 0 0 0 1 0 0 0 0 1";
        final var content = NAMES + names("k", "Name_array", "c a b", JOINTS) + WEIGHTS
                + floats("m", third + " " + first + " " + second, JOINTS, MATRIX_VALUES, 0)
                + "<joints>" + input("JOINT", "k") + input("INV_BIND_MATRIX", "m") + "</joints>"
                + vertexWeights(1, INPUTS, "1", "0 0");
        try (var skin = skin(content, TWO_INFLUENCES)) {
            for (var joint = 0; joint < JOINTS; joint++) {
                assertEquals(joint + 1, skin.inverseBindMatrices()[joint * MATRIX_VALUES + TRANSLATION_X], EXACT);
            }
        }
    }

    /**
     * A skin without {@code joints} and {@code vertex_weights} does not deform.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenNoJointsNorWeights_returnsNull() throws Exception {
        assertNull(skin(NAMES, TWO_INFLUENCES));
    }

    /**
     * Closing a skin deletes the files of its influences, which the parser no longer owns.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void skin_whenClosed_deletesInfluenceFiles() throws Exception {
        final var content = NAMES + WEIGHTS + PLAIN_JOINTS + vertexWeights(1, INPUTS, "1", "1 1");
        final var skin = skin(content, TWO_INFLUENCES);
        final var jointPath = skin.influences().joints().getPath();
        final var weightPath = skin.influences().weights().getPath();
        assertTrue(Files.exists(jointPath));

        skin.close();

        assertFalse(Files.exists(jointPath));
        assertFalse(Files.exists(weightPath));
    }

    /**
     * A morph is normalised by default, and records where its weights are by the ids of the source and its array.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void morph_whenNoMethod_isNormalizedAndRecordsWeightSource() throws Exception {
        final var content = names("t", "IDREF_array", "g1 g2", 2) + floats("mw", "9 0.5 9 0.25", 2, 2, 1) + targets();
        final var model = new COLLADAModel();
        try (var parser = parse("morph", content, TWO_INFLUENCES)) {
            final var morph = parser.parser().morph("c", null, model);

            assertFalse(morph.relative());
            assertEquals(List.of("g1", "g2"), morph.targets());
            assertArrayEquals(new double[]{0.5, 0.25}, morph.weights(), EXACT);
        }
        final var expected = new MorphWeightSource("c", 1, 2, 2);
        assertEquals(expected, model.getMorphWeightSources().get("mw"));
        assertEquals(expected, model.getMorphWeightSources().get("mw-array"));
    }

    /**
     * A morph of the relative method, whose targets are in a {@code Name_array}.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void morph_whenRelativeAndNameArray_isRelative() throws Exception {
        final var content = names("t", "Name_array", "g1", 1) + floats("mw", "1", 1, 1, 0) + targets();
        try (var parser = parse("morph", content, TWO_INFLUENCES)) {
            final var morph = parser.parser().morph("c", " RELATIVE ", new COLLADAModel());

            assertTrue(morph.relative());
            assertEquals(List.of("g1"), morph.targets());
        }
    }

    /**
     * A morph without {@code targets} or without any target does not deform.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void morph_whenNoTargets_returnsNull() throws Exception {
        final var model = new COLLADAModel();
        try (var parser = parse("morph", "<extra/>", TWO_INFLUENCES)) {
            assertNull(parser.parser().morph("c", null, model));
        }
        final var content = names("t", "IDREF_array", " ", 0) + floats("mw", "1", 0, 1, 0) + targets();
        try (var parser = parse("morph", content, TWO_INFLUENCES)) {
            assertNull(parser.parser().morph("c", null, model));
        }
        assertTrue(model.getMorphWeightSources().isEmpty());
    }

    /**
     * Creates the element with the targets of a morph.
     *
     * @return XML.
     */
    private static String targets() {
        return "<targets>" + input("MORPH_TARGET", "t") + input("MORPH_WEIGHT", "mw") + "</targets>";
    }

    /**
     * Creates an input.
     *
     * @param semantic semantic.
     * @param source   identifier of the source.
     * @return XML.
     */
    private static String input(final String semantic, final String source) {
        return "<input semantic=\"" + semantic + "\" source=\"#" + source + "\"/>";
    }

    /**
     * Creates an input with an offset.
     *
     * @param semantic semantic.
     * @param source   identifier of the source.
     * @param offset   offset.
     * @return XML.
     */
    private static String input(final String semantic, final String source, final int offset) {
        return "<input semantic=\"" + semantic + "\" source=\"#" + source + "\" offset=\"" + offset + "\"/>";
    }

    /**
     * Creates a source of names.
     *
     * @param id      identifier.
     * @param element name of the array element.
     * @param values  names.
     * @param count   count of the accessor.
     * @return XML.
     */
    private static String names(final String id, final String element, final String values, final int count) {
        return "<source id=\"" + id + "\"><" + element + ">" + values + "</" + element + "><technique_common>"
                + "<accessor count=\"" + count + "\"/></technique_common></source>";
    }

    /**
     * Creates a source of numbers.
     *
     * @param id     identifier.
     * @param values numbers.
     * @param count  count of the accessor.
     * @param stride stride of the accessor.
     * @param offset offset of the accessor.
     * @return XML.
     */
    private static String floats(final String id, final String values, final int count, final int stride,
                                 final int offset) {
        return "<source id=\"" + id + "\"><float_array id=\"" + id + "-array\">" + values + "</float_array>"
                + "<technique_common><accessor count=\"" + count + "\" stride=\"" + stride + "\" offset=\"" + offset
                + "\"/></technique_common></source>";
    }

    /**
     * Creates a {@code vertex_weights} element.
     *
     * @param count  count.
     * @param inputs inputs.
     * @param vcount values of {@code vcount}.
     * @param v      values of {@code v}.
     * @return XML.
     */
    private static String vertexWeights(final int count, final String inputs, final String vcount, final String v) {
        return "<vertex_weights count=\"" + count + "\">" + inputs + "<vcount>" + vcount + "</vcount><v>" + v
                + "</v></vertex_weights>";
    }

    /**
     * Reads the children of a deformer.
     *
     * @param element              name of the element.
     * @param content              its content.
     * @param influencesPerVertex  number of influences.
     * @return parser that has read the content.
     * @throws Exception if the content cannot be read.
     */
    private static Parsing parse(final String element, final String content, final int influencesPerVertex)
            throws Exception {
        final var xml = XmlReaders.newReader(new ByteArrayInputStream(
                ("<" + element + ">" + content + "</" + element + ">").getBytes(StandardCharsets.UTF_8)));
        final var helpers = new COLLADAXml(xml);
        final var parser = new COLLADAControllerParser(xml, helpers, new COLLADASources(xml, helpers),
                influencesPerVertex);
        xml.nextTag();
        while (helpers.nextChild()) {
            parser.readChild();
        }
        return new Parsing(parser);
    }

    /**
     * Reads a skin.
     *
     * @param content             content of the skin.
     * @param influencesPerVertex number of influences.
     * @return skin, which the caller closes, or null.
     * @throws Exception if the content cannot be read.
     */
    private static Skin skin(final String content, final int influencesPerVertex) throws Exception {
        try (var parsing = parse("skin", content, influencesPerVertex)) {
            return parsing.parser().skin();
        }
    }

    /**
     * Reads the joints of the influences of a skin.
     *
     * @param skin skin.
     * @return joints.
     * @throws Exception if the file cannot be read.
     */
    private static int[] joints(final Skin skin) throws Exception {
        final var staging = skin.influences().joints();
        staging.openFileAccess();
        try {
            return staging.readInts(0, Short.BYTES,
                    (int) skin.positionCount() * skin.influences().influencesPerVertex());
        } finally {
            staging.closeFileAccess();
        }
    }

    /**
     * Reads the weights of the influences of a skin.
     *
     * @param skin skin.
     * @return weights.
     * @throws Exception if the file cannot be read.
     */
    private static float[] weights(final Skin skin) throws Exception {
        final var staging = skin.influences().weights();
        staging.openFileAccess();
        try {
            return staging.readFloats(0, (int) skin.positionCount() * skin.influences().influencesPerVertex());
        } finally {
            staging.closeFileAccess();
        }
    }

    /**
     * Parser that has read the content of a deformer.
     *
     * @param parser parser.
     */
    private record Parsing(COLLADAControllerParser parser) implements AutoCloseable {

        @Override
        public void close() {
            parser.close();
        }
    }
}
