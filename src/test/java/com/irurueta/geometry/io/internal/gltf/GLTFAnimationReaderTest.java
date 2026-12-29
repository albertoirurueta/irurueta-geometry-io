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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFAnimationReader}.
 */
class GLTFAnimationReaderTest {

    /**
     * Component type of signed bytes.
     */
    private static final int BYTE = GLTFFormat.COMPONENT_TYPE_BYTE;

    /**
     * Component type of unsigned bytes.
     */
    private static final int UBYTE = GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE;

    /**
     * Component type of signed shorts.
     */
    private static final int SHORT = GLTFFormat.COMPONENT_TYPE_SHORT;

    /**
     * Component type of unsigned shorts.
     */
    private static final int USHORT = GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT;

    /**
     * Component type of unsigned integers.
     */
    private static final int UINT = GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT;

    /**
     * Component type of floats.
     */
    private static final int FLOAT = GLTFFormat.COMPONENT_TYPE_FLOAT;

    /**
     * Type of scalars.
     */
    private static final String SCALAR = GLTFFormat.TYPE_SCALAR;

    /**
     * Type of vectors of 3 components.
     */
    private static final String VEC3 = GLTFFormat.TYPE_VEC3;

    /**
     * Type of vectors of 4 components.
     */
    private static final String VEC4 = GLTFFormat.TYPE_VEC4;

    /**
     * Times of two keyframes.
     */
    private static final float[] TIMES = {0.0f, 1.5f};

    /**
     * Translations or scales of two keyframes.
     */
    private static final float[] VECTORS = {1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f};

    /**
     * Rotations of two keyframes as glTF stores them (x, y, z, w).
     */
    private static final float[] ROTATIONS = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f};

    /**
     * The same rotations as the model gives them (a, b, c, d).
     */
    private static final double[] EXPECTED_ROTATIONS = {1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0};

    /**
     * Largest signed byte, which is 1 when normalised.
     */
    private static final int MAX_BYTE = 127;

    /**
     * Largest unsigned byte, which is 1 when normalised.
     */
    private static final int MAX_UBYTE = 255;

    /**
     * Largest signed short, which is 1 when normalised.
     */
    private static final int MAX_SHORT = 32767;

    /**
     * Largest unsigned short, which is 1 when normalised.
     */
    private static final int MAX_USHORT = 65535;

    /**
     * Values that substitute a sparse element.
     */
    private static final float[] SPARSE_VALUES = {7.0f, 8.0f, 9.0f};

    /**
     * Vectors of two keyframes with a value that is not finite.
     */
    private static final float[] NOT_FINITE_VECTORS = {1.0f, 2.0f, Float.NaN, 4.0f, 5.0f, 6.0f};

    /**
     * Number of values of two vectors of 3 components.
     */
    private static final int TWO_VECTORS_LENGTH = 6;

    /**
     * Number of channels that share samplers or times.
     */
    private static final int SHARED_CHANNELS = 3;

    /**
     * Number of bytes of two vectors of 4 unsigned integers.
     */
    private static final int TWO_UINT_VECTORS_BYTES = 32;

    /**
     * Number of components of a vector of 3 components.
     */
    private static final int VEC3_COMPONENTS = 3;

    /**
     * Number of components of a vector of 4 components.
     */
    private static final int VEC4_COMPONENTS = 4;

    /**
     * Length of an array of 3 elements of 4 components.
     */
    private static final int THREE_ROTATIONS_LENGTH = 12;

    /**
     * A node without transform.
     */
    private static final String PLAIN_NODE = "{}";

    /**
     * A node whose matrix has shear, so it cannot be decomposed.
     */
    private static final String SHEARED_NODE = "{\"matrix\":[1,0,0,0,1,1,0,0,0,0,1,0,0,0,0,1]}";

    /**
     * A node whose matrix is a translation.
     */
    private static final String MATRIX_NODE = "{\"matrix\":[1,0,0,0,0,1,0,0,0,0,1,0,1,2,3,1]}";

    /**
     * Number of keyframes that need more than one block to be read.
     */
    private static final int MANY_KEYFRAMES = 4097;

    /**
     * Tolerance of the comparisons of normalised values.
     */
    private static final double TOLERANCE = 1e-6;

    /**
     * Component type of signed integers, which glTF does not have.
     */
    private static final int INT = GLTFFormat.COMPONENT_TYPE_INT;

    /**
     * A material without properties.
     */
    private static final String PLAIN_MATERIAL = "{}";

    /**
     * A material with an emissive strength of 2.
     */
    private static final String STRONG_MATERIAL = "{\"emissiveFactor\":[1,1,1],\"extensions\":"
            + "{\"KHR_materials_emissive_strength\":{\"emissiveStrength\":2}}}";

    /**
     * A perspective camera with all its values.
     */
    private static final String PERSPECTIVE_CAMERA = "{\"type\":\"perspective\",\"perspective\":"
            + "{\"yfov\":1,\"aspectRatio\":1.5,\"znear\":0.5,\"zfar\":10}}";

    /**
     * Base colours of two keyframes.
     */
    private static final float[] COLORS = {0.0f, 0.25f, 0.5f, 1.0f, 1.0f, 0.5f, 0.25f, 0.0f};

    /**
     * Values of a scalar property in two keyframes.
     */
    private static final float[] SCALARS = {0.5f, 1.0f};

    /**
     * Pointer to the translation of the first node.
     */
    private static final String TRANSLATION_POINTER = "/nodes/0/translation";

    /**
     * Pointer to the visibility of the first node.
     */
    private static final String VISIBILITY_POINTER = "/nodes/0/extensions/KHR_node_visibility/visible";

    /**
     * Pointer to the base colour of the first material.
     */
    private static final String BASE_COLOR_POINTER = "/materials/0/pbrMetallicRoughness/baseColorFactor";

    /**
     * Pointer to the emissive colour of the first material.
     */
    private static final String EMISSIVE_POINTER = "/materials/0/emissiveFactor";

    /**
     * Pointer to the field of view of the first camera.
     */
    private static final String FIELD_OF_VIEW_POINTER = "/cameras/0/perspective/yfov";

    /**
     * Number of morph targets of the node of the tests of morph weights.
     */
    private static final int TARGETS = 2;

    /**
     * Number of morph targets with which the keyframes need more than one block to be read.
     */
    private static final int MANY_TARGETS = 3;

    /**
     * Number of morph weight keyframes that, with several targets, need more than one block.
     */
    private static final int MANY_WEIGHT_KEYFRAMES = 1500;

    /**
     * Morph weights of two keyframes of two targets.
     */
    private static final float[] WEIGHTS = {0.0f, 0.25f, 0.5f, 1.0f};

    /**
     * Outputs of a cubic spline of two keyframes of two targets.
     */
    private static final float[] CUBIC_WEIGHTS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};

    /**
     * Path of the channels of morph weights.
     */
    private static final String WEIGHTS_PATH = "weights";

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Data of the buffer of the document that is being written.
     */
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();

    /**
     * JSON of the buffer views.
     */
    private final List<String> views = new ArrayList<>();

    /**
     * JSON of the accessors.
     */
    private final List<String> accessors = new ArrayList<>();

    /**
     * JSON of the nodes.
     */
    private final List<String> nodes = new ArrayList<>();

    /**
     * JSON of the animations.
     */
    private final List<String> animations = new ArrayList<>();

    /**
     * JSON of the materials.
     */
    private final List<String> materials = new ArrayList<>();

    /**
     * JSON of the cameras.
     */
    private final List<String> cameras = new ArrayList<>();

    /**
     * File accesses to be closed after each test.
     */
    private final List<AbstractFileAccess> fileAccesses = new ArrayList<>();

    /**
     * Buffers to be closed after each test.
     */
    private GLTFBuffers buffers;

    /**
     * Closes what the test has opened.
     *
     * @throws IOException if a file access cannot be closed.
     */
    @AfterEach
    void close() throws IOException {
        if (buffers != null) {
            buffers.close();
        }
        for (final var fileAccess : fileAccesses) {
            fileAccess.close();
        }
    }

    /**
     * Checks that the document, the buffers and the hierarchy are needed.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void constructor_whenArgumentIsNull_throwsIllegalArgumentException() throws Exception {
        nodes.add(PLAIN_NODE);
        final var document = open();
        final var hierarchy = hierarchy(document);

        assertThrows(IllegalArgumentException.class, () -> new GLTFAnimationReader(null, buffers, hierarchy));
        assertThrows(IllegalArgumentException.class, () -> new GLTFAnimationReader(document, null, hierarchy));
        assertThrows(IllegalArgumentException.class, () -> new GLTFAnimationReader(document, buffers, null));
    }

    /**
     * Checks that a document without animations gives none.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenNoAnimations_returnsEmptyList() throws Exception {
        nodes.add(PLAIN_NODE);

        assertTrue(read().isEmpty());
    }

    /**
     * Checks that animations are given in order, with their names, even without channels.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenAnimationsHaveNoChannels_returnsThemInOrderWithNames() throws Exception {
        nodes.add(PLAIN_NODE);
        animations.add("{\"name\":\"first\",\"samplers\":[],\"channels\":[]}");
        animations.add("{}");

        final var result = read();

        assertEquals(2, result.size());
        assertEquals("first", result.get(0).getName());
        assertNull(result.get(1).getName());
        assertTrue(result.get(0).getChannels().isEmpty());
    }

    /**
     * Checks a translation with step interpolation.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenStepTranslation_returnsStepChannel() throws Exception {
        final var channel = singleChannel("translation", "STEP", floats(SCALAR, TIMES), floats(VEC3, VECTORS));

        assertEquals(AnimationChannel.Property.TRANSLATION, channel.getProperty());
        assertEquals(AnimationChannel.Interpolation.STEP, channel.getInterpolation());
        assertArrayEquals(doubles(TIMES), channel.getTimes());
        assertArrayEquals(doubles(VECTORS), channel.getValues());
    }

    /**
     * Checks a scale with linear interpolation, which is the default one.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenNoInterpolation_returnsLinearChannel() throws Exception {
        nodes.add(PLAIN_NODE);
        final var times = floats(SCALAR, TIMES);
        final var values = floats(VEC3, VECTORS);
        animations.add("{\"samplers\":[{\"input\":" + times + ",\"output\":" + values + "}],"
                + "\"channels\":[" + channel(0, 0, "scale") + "]}");

        final var channel = read().get(0).getChannels().get(0);

        assertEquals(AnimationChannel.Property.SCALE, channel.getProperty());
        assertEquals(AnimationChannel.Interpolation.LINEAR, channel.getInterpolation());
        assertArrayEquals(doubles(VECTORS), channel.getValues());
    }

    /**
     * Checks that quaternions are reordered to have the scalar part first.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenLinearRotation_reordersQuaternions() throws Exception {
        final var channel = singleChannel("rotation", "LINEAR", floats(SCALAR, TIMES), floats(VEC4, ROTATIONS));

        assertEquals(AnimationChannel.Property.ROTATION, channel.getProperty());
        assertArrayEquals(EXPECTED_ROTATIONS, channel.getValues());
    }

    /**
     * Checks that the elements of a cubic spline are split into values and tangents.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenCubicSplineTranslation_splitsTangentsAndValues() throws Exception {
        final var output = floats(VEC3, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18);

        final var channel = singleChannel("translation", "CUBICSPLINE", floats(SCALAR, TIMES), output);

        assertEquals(AnimationChannel.Interpolation.CUBICSPLINE, channel.getInterpolation());
        assertArrayEquals(new double[]{1, 2, 3, 10, 11, 12}, channel.getInTangents());
        assertArrayEquals(new double[]{4, 5, 6, 13, 14, 15}, channel.getValues());
        assertArrayEquals(new double[]{7, 8, 9, 16, 17, 18}, channel.getOutTangents());
    }

    /**
     * Checks that the tangents of rotations are reordered as their values.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenCubicSplineRotation_reordersTangents() throws Exception {
        final var output = floats(VEC4, 1, 2, 3, 4, 0, 0, 0, 1, 5, 6, 7, 8, 9, 10, 11, 12, 0, 0, 1, 0, 13, 14, 15, 16);

        final var channel = singleChannel("rotation", "CUBICSPLINE", floats(SCALAR, TIMES), output);

        assertArrayEquals(new double[]{4, 1, 2, 3, 12, 9, 10, 11}, channel.getInTangents());
        assertArrayEquals(EXPECTED_ROTATIONS, channel.getValues());
        assertArrayEquals(new double[]{8, 5, 6, 7, 16, 13, 14, 15}, channel.getOutTangents());
    }

    /**
     * Checks rotations of normalised signed bytes.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenRotationIsNormalizedByte_returnsValues() throws Exception {
        assertNormalizedRotation(BYTE, bytes(0, 0, 0, MAX_BYTE, 0, 0, -MAX_BYTE, 0), -1.0);
    }

    /**
     * Checks rotations of normalised unsigned bytes.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenRotationIsNormalizedUnsignedByte_returnsValues() throws Exception {
        assertNormalizedRotation(UBYTE, bytes(0, 0, 0, MAX_UBYTE, 0, 0, MAX_UBYTE, 0), 1.0);
    }

    /**
     * Checks rotations of normalised signed shorts.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenRotationIsNormalizedShort_returnsValues() throws Exception {
        assertNormalizedRotation(SHORT, shorts(0, 0, 0, MAX_SHORT, 0, 0, -MAX_SHORT, 0), -1.0);
    }

    /**
     * Checks rotations of normalised unsigned shorts.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenRotationIsNormalizedUnsignedShort_returnsValues() throws Exception {
        assertNormalizedRotation(USHORT, shorts(0, 0, 0, MAX_USHORT, 0, 0, MAX_USHORT, 0), 1.0);
    }

    /**
     * Checks that the sparse substitution of times and values is applied, with and without buffer view.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenSparse_appliesSubstitution() throws Exception {
        final var times = accessor(-1, FLOAT, SCALAR, 2, false);
        sparse(times, 1, view(shorts(1)), view(floatBytes(2.0f)));
        final var values = floats(VEC3, VECTORS);
        sparse(values, 1, view(shorts(0)), view(floatBytes(SPARSE_VALUES)));

        final var channel = singleChannel("translation", "LINEAR", times, values);

        assertArrayEquals(new double[]{0.0, 2.0}, channel.getTimes());
        assertArrayEquals(new double[]{7, 8, 9, 4, 5, 6}, channel.getValues());
    }

    /**
     * Checks that values without buffer view are zeros.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenOutputHasNoBufferView_returnsZeros() throws Exception {
        final var values = accessor(-1, FLOAT, VEC3, 2, false);

        final var channel = singleChannel("scale", "LINEAR", floats(SCALAR, TIMES), values);

        assertArrayEquals(new double[TWO_VECTORS_LENGTH], channel.getValues());
    }

    /**
     * Checks that a single time without buffer view is valid.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenSingleTimeHasNoBufferView_returnsZeroTime() throws Exception {
        final var times = accessor(-1, FLOAT, SCALAR, 1, false);

        final var channel = singleChannel("translation", "LINEAR", times, floats(VEC3, 1, 2, 3));

        assertArrayEquals(new double[]{0.0}, channel.getTimes());
    }

    /**
     * Checks that values with a stride are read.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenOutputHasStride_skipsPadding() throws Exception {
        final var view = view(floatBytes(1, 2, 3, -1, 4, 5, 6, -1));
        views.set(view, views.get(view).replace("}", ",\"byteStride\":16}"));
        final var values = accessor(view, FLOAT, VEC3, 2, false);

        final var channel = singleChannel("translation", "LINEAR", floats(SCALAR, TIMES), values);

        assertArrayEquals(doubles(VECTORS), channel.getValues());
    }

    /**
     * Checks that channels that share a sampler or its times get the same keyframes.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenSamplersAreShared_returnsSameKeyframes() throws Exception {
        nodes.add(PLAIN_NODE);
        nodes.add(PLAIN_NODE);
        final var times = floats(SCALAR, TIMES);
        final var values = floats(VEC3, VECTORS);
        animations.add("{\"samplers\":[" + sampler(times, values, "LINEAR") + ","
                + sampler(times, values, "STEP") + "],\"channels\":[" + channel(0, 0, "translation") + ","
                + channel(0, 1, "translation") + "," + channel(1, 0, "scale") + "]}");

        final var channels = read().get(0).getChannels();

        assertEquals(SHARED_CHANNELS, channels.size());
        for (final var channel : channels) {
            assertArrayEquals(doubles(TIMES), channel.getTimes());
            assertArrayEquals(doubles(VECTORS), channel.getValues());
        }
        assertEquals(1, channels.get(1).getTargetIndex());
        assertEquals(AnimationChannel.Interpolation.STEP, channels.get(2).getInterpolation());
    }

    /**
     * Checks that keyframes that need several blocks are read.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenManyKeyframes_readsAllOfThem() throws Exception {
        final var times = new float[MANY_KEYFRAMES];
        for (var i = 0; i < MANY_KEYFRAMES; i++) {
            times[i] = i;
        }
        final var output = new float[MANY_KEYFRAMES * 9];
        for (var i = 0; i < output.length; i++) {
            output[i] = i;
        }

        final var channel = singleChannel("translation", "CUBICSPLINE", floats(SCALAR, times),
                floats(VEC3, output));

        assertEquals(MANY_KEYFRAMES, channel.getKeyframeCount());
        final var last = MANY_KEYFRAMES * 3 - 1;
        assertEquals(MANY_KEYFRAMES - 1, channel.getLastTime());
        assertEquals(output.length - 4, channel.getValues()[last]);
        assertEquals(output.length - 1, channel.getOutTangents()[last]);
    }

    /**
     * Checks that channels use the index of the node in the scene.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenNodeOrderDiffers_usesSceneIndex() throws Exception {
        nodes.add(PLAIN_NODE);
        nodes.add("{\"children\":[0]}");
        animations.add(animation(floats(SCALAR, TIMES), floats(VEC3, VECTORS), channel(0, 0, "translation")));

        final var document = open(1);
        final var result = new GLTFAnimationReader(document, buffers, hierarchy(document)).read();

        assertEquals(1, result.get(0).getChannels().get(0).getTargetIndex());
    }

    /**
     * Checks that a channel without node is skipped without reading its data.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenChannelHasNoNode_skipsIt() throws Exception {
        assertSkipped("{\"sampler\":0,\"target\":{\"path\":\"translation\"}}");
    }

    /**
     * Checks that a channel of weights is skipped.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenPathIsWeights_skipsChannel() throws Exception {
        assertSkipped(channel(0, 0, "weights"));
    }

    /**
     * Checks morph weights with step interpolation.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenStepWeights_returnsStepChannel() throws Exception {
        final var channel = weightsChannel("STEP", floats(SCALAR, WEIGHTS));

        assertEquals(AnimationChannel.Property.MORPH_WEIGHTS, channel.getProperty());
        assertEquals(AnimationChannel.Interpolation.STEP, channel.getInterpolation());
        assertEquals(TARGETS, channel.getComponentCount());
        assertArrayEquals(doubles(TIMES), channel.getTimes());
        assertArrayEquals(doubles(WEIGHTS), channel.getValues());
    }

    /**
     * Checks morph weights with linear interpolation.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenLinearWeights_returnsLinearChannel() throws Exception {
        final var channel = weightsChannel("LINEAR", floats(SCALAR, WEIGHTS));

        assertEquals(AnimationChannel.Interpolation.LINEAR, channel.getInterpolation());
        assertEquals(TARGETS, channel.getComponentCount());
        assertArrayEquals(doubles(WEIGHTS), channel.getValues());
    }

    /**
     * Checks that each keyframe of a cubic spline of morph weights has all the incoming tangents, all the values and
     * all the outgoing tangents.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenCubicSplineWeights_splitsTangentsAndValues() throws Exception {
        final var channel = weightsChannel("CUBICSPLINE", floats(SCALAR, CUBIC_WEIGHTS));

        assertEquals(AnimationChannel.Interpolation.CUBICSPLINE, channel.getInterpolation());
        assertEquals(TARGETS, channel.getComponentCount());
        assertArrayEquals(new double[]{1, 2, 7, 8}, channel.getInTangents());
        assertArrayEquals(new double[]{3, 4, 9, 10}, channel.getValues());
        assertArrayEquals(new double[]{5, 6, 11, 12}, channel.getOutTangents());
    }

    /**
     * Checks that morph weights that need several blocks are read.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenManyWeights_readsAllOfThem() throws Exception {
        final var times = new float[MANY_WEIGHT_KEYFRAMES];
        for (var i = 0; i < times.length; i++) {
            times[i] = i;
        }
        final var output = new float[MANY_WEIGHT_KEYFRAMES * MANY_TARGETS * 3];
        for (var i = 0; i < output.length; i++) {
            output[i] = i;
        }
        nodes.add(PLAIN_NODE);
        animations.add("{\"samplers\":[" + sampler(floats(SCALAR, times), floats(SCALAR, output), "CUBICSPLINE")
                + "],\"channels\":[" + channel(0, 0, WEIGHTS_PATH) + "]}");

        final var channel = readMorphed(MANY_TARGETS).get(0).getChannels().get(0);

        assertEquals(MANY_WEIGHT_KEYFRAMES, channel.getKeyframeCount());
        final var last = MANY_WEIGHT_KEYFRAMES * MANY_TARGETS - 1;
        assertEquals(output.length - 2 * MANY_TARGETS - 1, channel.getInTangents()[last]);
        assertEquals(output.length - MANY_TARGETS - 1, channel.getValues()[last]);
        assertEquals(output.length - 1, channel.getOutTangents()[last]);
    }

    /**
     * Checks morph weights of normalised signed bytes.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenWeightsAreNormalizedByte_returnsValues() throws Exception {
        assertNormalizedWeights(BYTE, bytes(0, MAX_BYTE, -MAX_BYTE, 0), -1.0);
    }

    /**
     * Checks morph weights of normalised unsigned bytes.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenWeightsAreNormalizedUnsignedByte_returnsValues() throws Exception {
        assertNormalizedWeights(UBYTE, bytes(0, MAX_UBYTE, MAX_UBYTE, 0), 1.0);
    }

    /**
     * Checks morph weights of normalised signed shorts.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenWeightsAreNormalizedShort_returnsValues() throws Exception {
        assertNormalizedWeights(SHORT, shorts(0, MAX_SHORT, -MAX_SHORT, 0), -1.0);
    }

    /**
     * Checks morph weights of normalised unsigned shorts.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenWeightsAreNormalizedUnsignedShort_returnsValues() throws Exception {
        assertNormalizedWeights(USHORT, shorts(0, MAX_USHORT, MAX_USHORT, 0), 1.0);
    }

    /**
     * Checks that morph weights of vectors are rejected.
     */
    @Test
    void read_whenWeightsAreNotScalar_throwsGeometryDataException() {
        final var output = floats(VEC4, WEIGHTS);

        final var e = assertWeightsError(output);

        assertTrue(e.getMessage().startsWith("animations[0].channels[0]: "), e.getMessage());
        assertTrue(e.getMessage().contains(SCALAR), e.getMessage());
    }

    /**
     * Checks that a number of morph weights other than one for each keyframe and target is rejected.
     */
    @Test
    void read_whenWeightCountDiffers_throwsGeometryDataException() {
        final var output = floats(SCALAR, TIMES);

        final var e = assertWeightsError(output);

        assertTrue(e.getMessage().startsWith("animations[0].channels[0]: "), e.getMessage());
    }

    /**
     * Checks that morph weights of integers that are not normalised are rejected.
     */
    @Test
    void read_whenWeightsAreNotNormalized_throwsGeometryDataException() {
        final var output = accessor(view(bytes(0, 1, 1, 0)), UBYTE, SCALAR, WEIGHTS.length, false);

        final var e = assertWeightsError(output);

        assertEquals("animations[0].channels[0]: The accessor " + output
                + " has a component type that is not valid for morph weights", e.getMessage());
    }

    /**
     * Checks that morph weights of unsigned integers are rejected.
     */
    @Test
    void read_whenWeightsAreUnsignedInt_throwsGeometryDataException() {
        final var output = accessor(view(new byte[WEIGHTS.length * Integer.BYTES]), UINT, SCALAR, WEIGHTS.length,
                true);

        final var e = assertWeightsError(output);

        assertEquals("animations[0].channels[0]: The accessor " + output
                + " has a component type that is not valid for morph weights", e.getMessage());
    }

    /**
     * Checks that two channels cannot animate the morph weights of a node.
     */
    @Test
    void read_whenWeightsAreAnimatedTwice_throwsGeometryDataException() {
        nodes.add(PLAIN_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(SCALAR, WEIGHTS),
                channel(0, 0, WEIGHTS_PATH) + "," + channel(0, 0, WEIGHTS_PATH)));

        final var e = assertThrows(GeometryDataException.class, () -> readMorphed(TARGETS));

        assertEquals("animations[0].channels[1]: another channel animates the weights of node 0", e.getMessage());
    }

    /**
     * Checks that the morph weights of a sheared node can be animated, and that nodes without targets are skipped.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenOnlyOneNodeHasTargets_readsItsWeights() throws Exception {
        nodes.add(SHEARED_NODE);
        nodes.add(PLAIN_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(SCALAR, WEIGHTS),
                channel(0, 1, WEIGHTS_PATH) + "," + channel(0, 0, WEIGHTS_PATH)));

        final var channels = readMorphed(TARGETS).get(0).getChannels();

        assertEquals(1, channels.size());
        assertEquals(0, channels.get(0).getTargetIndex());
    }

    /**
     * Checks that a channel of a pointer is skipped.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenPathIsPointer_skipsChannel() throws Exception {
        assertSkipped(channel(0, 0, "pointer"));
    }

    /**
     * Checks that a channel of a node that the scene does not reach is skipped.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenNodeIsNotReached_skipsChannel() throws Exception {
        nodes.add(PLAIN_NODE);
        nodes.add(PLAIN_NODE);
        // the accessors are wrong, so they must not be read
        animations.add(animation(floats(VEC3, VECTORS), floats(SCALAR, TIMES), channel(0, 1, "translation")));

        final var document = open(0);
        final var result = new GLTFAnimationReader(document, buffers, hierarchy(document)).read();

        assertEquals(1, result.size());
        assertTrue(result.get(0).getChannels().isEmpty());
    }

    /**
     * Checks that an unknown path is rejected.
     */
    @Test
    void read_whenPathIsUnknown_throwsGeometryDataException() {
        nodes.add(PLAIN_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(VEC3, VECTORS), channel(0, 0, "color")));

        assertError("animations[0].channels[0]: path color is not supported");
    }

    /**
     * Checks that two channels cannot animate the same property of a node.
     */
    @Test
    void read_whenPropertyIsAnimatedTwice_throwsGeometryDataException() {
        nodes.add(PLAIN_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(VEC3, VECTORS),
                channel(0, 0, "translation") + "," + channel(0, 0, "translation")));

        assertError("animations[0].channels[1]: another channel animates the translation of node 0");
    }

    /**
     * Checks that a node whose rest matrix cannot be decomposed needs all its properties.
     */
    @Test
    void read_whenRestMatrixCannotBeDecomposed_throwsGeometryDataException() {
        nodes.add(SHEARED_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(VEC3, VECTORS), channel(0, 0, "translation")));

        assertError("animations[0].channels[0]: the rest matrix of the node cannot be decomposed, so its "
                + "translation, rotation and scale need a channel each");
    }

    /**
     * Checks that a node with a matrix that can be decomposed can be partially animated.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenRestMatrixCanBeDecomposed_returnsChannel() throws Exception {
        nodes.add(MATRIX_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(VEC3, VECTORS), channel(0, 0, "translation")));

        assertEquals(1, read().get(0).getChannels().size());
    }

    /**
     * Checks that a node with any rest matrix can have all its properties animated.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenAllPropertiesOfShearedNodeAreAnimated_returnsChannels() throws Exception {
        nodes.add(SHEARED_NODE);
        final var times = floats(SCALAR, TIMES);
        final var vectors = floats(VEC3, VECTORS);
        final var rotations = floats(VEC4, ROTATIONS);
        animations.add("{\"samplers\":[" + sampler(times, vectors, "LINEAR") + ","
                + sampler(times, rotations, "LINEAR") + "],\"channels\":[" + channel(0, 0, "translation") + ","
                + channel(1, 0, "rotation") + "," + channel(0, 0, "scale") + "]}");

        assertEquals(SHARED_CHANNELS, read().get(0).getChannels().size());
    }

    /**
     * Checks that times must be scalars.
     */
    @Test
    void read_whenTimesAreNotScalar_throwsGeometryDataException() {
        final var times = floats(VEC3, VECTORS);

        assertChannelError("translation", times, floats(VEC3, VECTORS),
                "The accessor " + times + " has type VEC3 instead of SCALAR");
    }

    /**
     * Checks that times must be floats.
     */
    @Test
    void read_whenTimesAreNotFloats_throwsGeometryDataException() {
        final var times = accessor(view(shorts(0, 1)), USHORT, SCALAR, 2, false);

        assertChannelError("translation", times, floats(VEC3, VECTORS),
                "The accessor " + times + " of times is not of floats");
    }

    /**
     * Checks that there must be a keyframe.
     */
    @Test
    void read_whenNoTimes_throwsGeometryDataException() {
        final var times = accessor(-1, FLOAT, SCALAR, 0, false);

        assertChannelError("translation", times, floats(VEC3, VECTORS),
                "The accessor " + times + " of times is empty");
    }

    /**
     * Checks that times cannot be negative.
     */
    @Test
    void read_whenTimeIsNegative_throwsGeometryDataException() {
        assertTimesError(-1.0f, 0.0f);
    }

    /**
     * Checks that times cannot be NaN.
     */
    @Test
    void read_whenTimeIsNaN_throwsGeometryDataException() {
        assertTimesError(0.0f, Float.NaN);
    }

    /**
     * Checks that times cannot be infinite.
     */
    @Test
    void read_whenTimeIsInfinite_throwsGeometryDataException() {
        assertTimesError(0.0f, Float.POSITIVE_INFINITY);
    }

    /**
     * Checks that times must be strictly increasing.
     */
    @Test
    void read_whenTimesDoNotIncrease_throwsGeometryDataException() {
        assertTimesError(1.0f, 1.0f);
    }

    /**
     * Checks that many times without buffer view are rejected before they are allocated.
     */
    @Test
    void read_whenManyTimesHaveNoBufferView_throwsGeometryDataException() {
        final var times = accessor(-1, FLOAT, SCALAR, Integer.MAX_VALUE, false);

        assertChannelError("translation", times, floats(VEC3, VECTORS),
                "The accessor " + times + " of times does not increase");
    }

    /**
     * Checks that sparse times without buffer view cannot have more elements than substitutions plus one.
     */
    @Test
    void read_whenSparseTimesWithoutBufferViewAreTooMany_throwsGeometryDataException() {
        final var times = accessor(-1, FLOAT, SCALAR, 3, false);
        sparse(times, 1, view(shorts(1)), view(floatBytes(2.0f)));

        assertChannelError("translation", times, floats(VEC3, VECTORS),
                "The accessor " + times + " of times does not increase");
    }

    /**
     * Checks that translations cannot be integers.
     */
    @Test
    void read_whenTranslationIsNotFloat_throwsGeometryDataException() {
        final var values = accessor(view(shorts(0, 0, 0, 0, 0, 0)), SHORT, VEC3, 2, true);

        assertChannelError("translation", floats(SCALAR, TIMES), values,
                "The accessor " + values + " has a component type that is not valid for translations and scales");
    }

    /**
     * Checks that integer rotations must be normalised.
     */
    @Test
    void read_whenRotationIsNotNormalized_throwsGeometryDataException() {
        final var values = accessor(view(shorts(0, 0, 0, 1, 0, 0, 0, 1)), SHORT, VEC4, 2, false);

        assertChannelError("rotation", floats(SCALAR, TIMES), values,
                "The accessor " + values + " has a component type that is not valid for rotations");
    }

    /**
     * Checks that rotations cannot be unsigned integers.
     */
    @Test
    void read_whenRotationIsUnsignedInt_throwsGeometryDataException() {
        final var values = accessor(view(new byte[TWO_UINT_VECTORS_BYTES]), UINT, VEC4, 2, false);

        assertChannelError("rotation", floats(SCALAR, TIMES), values,
                "The accessor " + values + " has a component type that is not valid for rotations");
    }

    /**
     * Checks that rotations must have 4 components.
     */
    @Test
    void read_whenRotationIsVec3_throwsGeometryDataException() {
        final var values = floats(VEC3, VECTORS);

        assertChannelError("rotation", floats(SCALAR, TIMES), values,
                "The accessor " + values + " has type VEC3 instead of VEC4");
    }

    /**
     * Checks that there must be a value for each keyframe.
     */
    @Test
    void read_whenOutputCountDiffers_throwsGeometryDataException() {
        final var values = floats(VEC3, 1, 2, 3);

        assertChannelError("translation", floats(SCALAR, TIMES), values,
                "The accessor " + values + " has 1 elements instead of 2");
    }

    /**
     * Checks that what the model rejects names the channel.
     */
    @Test
    void read_whenQuaternionIsZero_throwsGeometryDataException() {
        nodes.add(PLAIN_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(VEC4, 0, 0, 0, 0, 0, 0, 0, 1),
                channel(0, 0, "rotation")));

        final var e = assertThrows(GeometryDataException.class, this::read);

        assertTrue(e.getMessage().startsWith("animations[0].channels[0]: "), e.getMessage());
        assertEquals(IllegalArgumentException.class, e.getCause().getClass());
    }

    /**
     * Checks that values that are not finite are rejected.
     */
    @Test
    void read_whenValueIsNotFinite_throwsGeometryDataException() {
        assertChannelError("translation", floats(SCALAR, TIMES), floats(VEC3, NOT_FINITE_VECTORS),
                "values must be finite");
    }

    /**
     * Checks the length of the arrays of keyframes.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void arrayLength_whenValuesFit_returnsLength() throws GeometryDataException {
        assertEquals(THREE_ROTATIONS_LENGTH,
                GLTFAnimationReader.arrayLength(VEC3_COMPONENTS, VEC4_COMPONENTS));
    }

    /**
     * Checks that keyframes that do not fit in an array are rejected.
     */
    @Test
    void arrayLength_whenValuesDoNotFit_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> GLTFAnimationReader.arrayLength(Integer.MAX_VALUE / 2, VEC4_COMPONENTS));
        assertThrows(GeometryDataException.class,
                () -> GLTFAnimationReader.arrayLength(Long.MAX_VALUE, VEC3_COMPONENTS));
    }

    /**
     * Checks that a pointer with step interpolation animates the node of the pointer and ignores the one of the target.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenStepPointer_usesNodeOfPointer() throws Exception {
        nodes.add(PLAIN_NODE);
        nodes.add(PLAIN_NODE);
        final var channel = "{\"sampler\":0,\"target\":{\"node\":1,\"path\":\"pointer\",\"extensions\":"
                + "{\"KHR_animation_pointer\":{\"pointer\":\"" + TRANSLATION_POINTER + "\"}}}}";
        animations.add("{\"samplers\":[" + sampler(floats(SCALAR, TIMES), floats(VEC3, VECTORS), "STEP")
                + "],\"channels\":[" + channel + "]}");

        final var result = readContents().get(0).getChannels().get(0);

        assertEquals(AnimationChannel.Property.TRANSLATION, result.getProperty());
        assertEquals(AnimationChannel.Interpolation.STEP, result.getInterpolation());
        assertEquals(0, result.getTargetIndex());
        assertArrayEquals(doubles(VECTORS), result.getValues());
    }

    /**
     * Checks that a base colour is read from vectors of 4 components with linear interpolation.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenLinearBaseColorPointer_returnsMaterialChannel() throws Exception {
        materials.add(PLAIN_MATERIAL);

        final var channel = pointerChannel(BASE_COLOR_POINTER, "LINEAR", floats(VEC4, COLORS));

        assertEquals(AnimationChannel.Property.BASE_COLOR, channel.getProperty());
        assertEquals(AnimationChannel.TargetType.MATERIAL, channel.getTargetType());
        assertArrayEquals(doubles(COLORS), channel.getValues());
    }

    /**
     * Checks that values and tangents of emissive colours are multiplied by the emissive strength.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenCubicSplineEmissivePointer_multipliesByStrength() throws Exception {
        materials.add(STRONG_MATERIAL);
        final var output = floats(VEC3, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18);

        final var channel = pointerChannel(EMISSIVE_POINTER, "CUBICSPLINE", output);

        assertEquals(AnimationChannel.Property.EMISSIVE_COLOR, channel.getProperty());
        assertArrayEquals(new double[]{2, 4, 6, 20, 22, 24}, channel.getInTangents());
        assertArrayEquals(new double[]{8, 10, 12, 26, 28, 30}, channel.getValues());
        assertArrayEquals(new double[]{14, 16, 18, 32, 34, 36}, channel.getOutTangents());
    }

    /**
     * Checks that a scalar property of a camera is read with cubic splines.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenCubicSplineCameraPointer_returnsCameraChannel() throws Exception {
        cameras.add(PERSPECTIVE_CAMERA);

        final var channel = pointerChannel(FIELD_OF_VIEW_POINTER, "CUBICSPLINE",
                floats(SCALAR, 0, 0.5f, 1, 2, 1.5f, 3));

        assertEquals(AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW, channel.getProperty());
        assertEquals(AnimationChannel.TargetType.CAMERA, channel.getTargetType());
        assertArrayEquals(new double[]{0, 2}, channel.getInTangents());
        assertArrayEquals(new double[]{0.5, 1.5}, channel.getValues());
        assertArrayEquals(new double[]{1, 3}, channel.getOutTangents());
    }

    /**
     * Checks that the values of a pointer can be normalised unsigned bytes.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenPointerValuesAreNormalizedUnsignedBytes_returnsNormalizedValues() throws Exception {
        materials.add(PLAIN_MATERIAL);
        final var values = accessor(view(bytes(0, MAX_UBYTE, 0, MAX_UBYTE, MAX_UBYTE, 0, MAX_UBYTE, 0)), UBYTE,
                VEC4, 2, true);

        final var channel = pointerChannel(BASE_COLOR_POINTER, "LINEAR", values);

        assertArrayEquals(new double[]{0, 1, 0, 1, 1, 0, 1, 0}, channel.getValues(), TOLERANCE);
    }

    /**
     * Checks that the values of a pointer can be integers that are not normalised.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenPointerValuesAreNotNormalizedShorts_returnsIntegerValues() throws Exception {
        final var values = accessor(view(shorts(1, -2, 3, 4, -5, 6)), SHORT, VEC3, 2, false);

        final var channel = pointerChannel(TRANSLATION_POINTER, "LINEAR", values);

        assertArrayEquals(new double[]{1, -2, 3, 4, -5, 6}, channel.getValues());
    }

    /**
     * Checks that signed integers are rejected, because glTF does not have them.
     */
    @Test
    void read_whenPointerValuesAreSignedIntegers_throwsGeometryDataException() {
        cameras.add(PERSPECTIVE_CAMERA);
        nodes.add(PLAIN_NODE);
        final var values = accessor(view(new byte[2 * Integer.BYTES]), INT, SCALAR, 2, false);
        animations.add(animation(floats(SCALAR, TIMES), values, pointer(0, FIELD_OF_VIEW_POINTER)));

        final var e = assertThrows(GeometryDataException.class, this::readContents);

        assertTrue(e.getMessage().contains("component type"), e.getMessage());
    }

    /**
     * Checks that visibilities of 0, 1 and 255 are read, and any value but 0 is visible.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenVisibilityPointer_returnsZerosAndOnes() throws Exception {
        nodes.add(PLAIN_NODE);
        final var times = floats(SCALAR, 0, 1, 2);
        final var values = accessor(view(bytes(0, 1, MAX_UBYTE)), UBYTE, SCALAR, 3, false);
        animations.add("{\"samplers\":[" + sampler(times, values, "STEP") + "],\"channels\":["
                + pointer(0, VISIBILITY_POINTER) + "]}");

        final var channel = readContents().get(0).getChannels().get(0);

        assertEquals(AnimationChannel.Property.VISIBILITY, channel.getProperty());
        assertArrayEquals(new double[]{0, 1, 1}, channel.getValues());
    }

    /**
     * Checks that visibilities must be unsigned bytes.
     */
    @Test
    void read_whenVisibilityIsNotUnsignedByte_throwsGeometryDataException() {
        nodes.add(PLAIN_NODE);
        final var values = floats(SCALAR, SCALARS);
        animations.add("{\"samplers\":[" + sampler(floats(SCALAR, TIMES), values, "STEP") + "],\"channels\":["
                + pointer(0, VISIBILITY_POINTER) + "]}");

        final var e = assertThrows(GeometryDataException.class, this::readContents);

        assertEquals("animations[0].channels[0]: The accessor " + values
                + " has a component type that is not valid for visibility", e.getMessage());
    }

    /**
     * Checks that visibilities must use step interpolation.
     */
    @Test
    void read_whenVisibilityIsLinear_throwsGeometryDataException() {
        nodes.add(PLAIN_NODE);
        final var values = accessor(view(bytes(0, 1)), UBYTE, SCALAR, 2, false);
        animations.add(animation(floats(SCALAR, TIMES), values, pointer(0, VISIBILITY_POINTER)));

        final var e = assertThrows(GeometryDataException.class, this::readContents);

        assertTrue(e.getMessage().startsWith("animations[0].channels[0]: visibility"), e.getMessage());
    }

    /**
     * Checks that the type of the accessor of a pointer depends on its property.
     */
    @Test
    void read_whenBaseColorIsVec3_throwsGeometryDataException() {
        nodes.add(PLAIN_NODE);
        materials.add(PLAIN_MATERIAL);
        final var values = floats(VEC3, VECTORS);
        animations.add(animation(floats(SCALAR, TIMES), values, pointer(0, BASE_COLOR_POINTER)));

        final var e = assertThrows(GeometryDataException.class, this::readContents);

        assertEquals("animations[0].channels[0]: The accessor " + values + " has type VEC3 instead of VEC4",
                e.getMessage());
    }

    /**
     * Checks that a pointer cannot animate a property that a path animates.
     */
    @Test
    void read_whenPointerRepeatsPropertyOfPath_throwsGeometryDataException() {
        nodes.add(PLAIN_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(VEC3, VECTORS),
                channel(0, 0, "translation") + "," + pointer(0, TRANSLATION_POINTER)));

        final var e = assertThrows(GeometryDataException.class, this::readContents);

        assertEquals("animations[0].channels[1]: another channel animates " + TRANSLATION_POINTER, e.getMessage());
    }

    /**
     * Checks that a path cannot animate a property that a pointer animates.
     */
    @Test
    void read_whenPathRepeatsPropertyOfPointer_throwsGeometryDataException() {
        nodes.add(PLAIN_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(VEC3, VECTORS),
                pointer(0, TRANSLATION_POINTER) + "," + channel(0, 0, "translation")));

        final var e = assertThrows(GeometryDataException.class, this::readContents);

        assertEquals("animations[0].channels[1]: another channel animates the translation of node 0",
                e.getMessage());
    }

    /**
     * Checks that skipped pointers, whose data is not read, do not prevent reading the other channels.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenPointerIsNotSupported_readsOtherChannels() throws Exception {
        nodes.add(PLAIN_NODE);
        final var times = floats(SCALAR, TIMES);
        final var values = floats(VEC3, VECTORS);
        // the accessors of the second sampler are wrong, so they must not be read
        animations.add("{\"samplers\":[" + sampler(times, values, "LINEAR") + ","
                + sampler(values, times, "LINEAR") + "],\"channels\":[" + pointer(1, "/nodes/0/weights") + ","
                + channel(0, 0, "translation") + "," + pointer(1, "/materials/0/emissiveFactor") + "]}");

        final var channels = readContents().get(0).getChannels();

        assertEquals(1, channels.size());
        assertEquals(AnimationChannel.Property.TRANSLATION, channels.get(0).getProperty());
    }

    /**
     * Checks that a pointer to the transform of a node whose rest matrix cannot be decomposed needs all of it.
     */
    @Test
    void read_whenPointerAnimatesShearedNode_throwsGeometryDataException() {
        nodes.add(SHEARED_NODE);
        animations.add(animation(floats(SCALAR, TIMES), floats(VEC3, VECTORS), pointer(0, TRANSLATION_POINTER)));

        final var e = assertThrows(GeometryDataException.class, this::readContents);

        assertTrue(e.getMessage().startsWith("animations[0].channels[0]: the rest matrix"), e.getMessage());
    }

    /**
     * Checks that the visibility of a node whose rest matrix cannot be decomposed can be animated.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void read_whenVisibilityOfShearedNodeIsAnimated_returnsChannel() throws Exception {
        nodes.add(SHEARED_NODE);
        final var values = accessor(view(bytes(0, 1)), UBYTE, SCALAR, 2, false);
        animations.add("{\"samplers\":[" + sampler(floats(SCALAR, TIMES), values, "STEP") + "],\"channels\":["
                + pointer(0, VISIBILITY_POINTER) + "]}");

        assertEquals(1, readContents().get(0).getChannels().size());
    }

    /**
     * Checks that a channel is skipped and its data is not read.
     *
     * @param channel JSON of the channel.
     * @throws Exception if the files cannot be read.
     */
    private void assertSkipped(final String channel) throws Exception {
        nodes.add(PLAIN_NODE);
        // the accessors are wrong, so they must not be read
        animations.add(animation(floats(VEC3, VECTORS), floats(SCALAR, TIMES), channel));

        final var result = read();

        assertEquals(1, result.size());
        assertTrue(result.get(0).getChannels().isEmpty());
    }

    /**
     * Checks that a rotation of normalised integers is read.
     *
     * @param componentType component type.
     * @param bytes         two quaternions (x, y, z, w): the identity and one with only z.
     * @param z             value of z of the second one.
     * @throws Exception if the files cannot be read.
     */
    private void assertNormalizedRotation(final int componentType, final byte[] bytes, final double z)
            throws Exception {
        final var values = accessor(view(bytes), componentType, VEC4, 2, true);

        final var channel = singleChannel("rotation", "LINEAR", floats(SCALAR, TIMES), values);

        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 0, 0, z}, channel.getValues(), TOLERANCE);
    }

    /**
     * Checks that morph weights of normalised integers are read.
     *
     * @param componentType component type.
     * @param bytes         two keyframes of two weights: 0 and 1, and then z and 0.
     * @param z             first weight of the second keyframe.
     * @throws Exception if the files cannot be read.
     */
    private void assertNormalizedWeights(final int componentType, final byte[] bytes, final double z)
            throws Exception {
        final var values = accessor(view(bytes), componentType, SCALAR, WEIGHTS.length, true);

        final var channel = weightsChannel("LINEAR", values);

        assertArrayEquals(new double[]{0, 1, z, 0}, channel.getValues(), TOLERANCE);
    }

    /**
     * Checks that reading the morph weights of two keyframes and two targets fails.
     *
     * @param output accessor of the values.
     * @return the exception.
     */
    private GeometryDataException assertWeightsError(final int output) {
        nodes.add(PLAIN_NODE);
        animations.add(animation(floats(SCALAR, TIMES), output, channel(0, 0, WEIGHTS_PATH)));

        return assertThrows(GeometryDataException.class, () -> readMorphed(TARGETS));
    }

    /**
     * Reads the only channel of morph weights of an animation of one node with two targets and two keyframes.
     *
     * @param interpolation interpolation of its sampler.
     * @param output        accessor of the values.
     * @return channel.
     * @throws Exception if the files cannot be read.
     */
    private AnimationChannel weightsChannel(final String interpolation, final int output) throws Exception {
        nodes.add(PLAIN_NODE);
        animations.add("{\"samplers\":[" + sampler(floats(SCALAR, TIMES), output, interpolation)
                + "],\"channels\":[" + channel(0, 0, WEIGHTS_PATH) + "]}");
        return readMorphed(TARGETS).get(0).getChannels().get(0);
    }

    /**
     * Writes the document with all its nodes as roots, gives morph targets to the first node and reads its
     * animations.
     *
     * @param targets number of morph targets of the first node.
     * @return animations.
     * @throws IOException           if the files cannot be read.
     * @throws GeometryDataException if the document is not valid.
     */
    private List<Animation> readMorphed(final int targets) throws IOException, GeometryDataException {
        final var document = open();
        final var weights = new ArrayList<double[]>(Collections.nCopies(nodes.size(), null));
        weights.set(0, new double[targets]);
        return new GLTFAnimationReader(document, buffers, hierarchy(document).withMorphWeights(weights)).read();
    }

    /**
     * Checks that two times are rejected.
     *
     * @param first  first time.
     * @param second second time.
     */
    private void assertTimesError(final float first, final float second) {
        final var times = floats(SCALAR, first, second);

        assertChannelError("translation", times, floats(VEC3, VECTORS),
                "The accessor " + times + " of times is not finite, not negative and strictly increasing");
    }

    /**
     * Checks the error of an animation with a channel.
     *
     * @param path    path of the channel.
     * @param input   accessor of the times.
     * @param output  accessor of the values.
     * @param message expected message, after the name of the channel.
     */
    private void assertChannelError(final String path, final int input, final int output, final String message) {
        nodes.add(PLAIN_NODE);
        animations.add(animation(input, output, channel(0, 0, path)));

        assertError("animations[0].channels[0]: " + message);
    }

    /**
     * Checks that reading fails.
     *
     * @param message expected message.
     */
    private void assertError(final String message) {
        final var e = assertThrows(GeometryDataException.class, this::read);

        assertEquals(message, e.getMessage());
    }

    /**
     * Reads the only channel of an animation of one node.
     *
     * @param path          path of the channel.
     * @param interpolation interpolation of its sampler.
     * @param input         accessor of the times.
     * @param output        accessor of the values.
     * @return channel.
     * @throws Exception if the files cannot be read.
     */
    private AnimationChannel singleChannel(final String path, final String interpolation, final int input,
                                           final int output) throws Exception {
        nodes.add(PLAIN_NODE);
        animations.add("{\"samplers\":[" + sampler(input, output, interpolation) + "],\"channels\":["
                + channel(0, 0, path) + "]}");
        return read().get(0).getChannels().get(0);
    }

    /**
     * Writes the document with all its nodes as roots and reads its animations.
     *
     * @return animations.
     * @throws IOException           if the files cannot be read.
     * @throws GeometryDataException if the document is not valid.
     */
    private List<Animation> read() throws IOException, GeometryDataException {
        final var document = open();
        return new GLTFAnimationReader(document, buffers, hierarchy(document)).read();
    }

    /**
     * Reads the only channel of an animation of a pointer, with one node and the times of two keyframes.
     *
     * @param pointer       pointer of the channel.
     * @param interpolation interpolation of its sampler.
     * @param output        accessor of the values.
     * @return channel.
     * @throws Exception if the files cannot be read.
     */
    private AnimationChannel pointerChannel(final String pointer, final String interpolation, final int output)
            throws Exception {
        nodes.add(PLAIN_NODE);
        animations.add("{\"samplers\":[" + sampler(floats(SCALAR, TIMES), output, interpolation)
                + "],\"channels\":[" + pointer(0, pointer) + "]}");
        return readContents().get(0).getChannels().get(0);
    }

    /**
     * Writes the document with its materials, cameras and all its nodes as roots, and reads its animations.
     *
     * @return animations.
     * @throws IOException           if the files cannot be written or read.
     * @throws GeometryDataException if the document is not valid.
     */
    private List<Animation> readContents() throws IOException, GeometryDataException {
        final var roots = new ArrayList<String>();
        for (var i = 0; i < nodes.size(); i++) {
            roots.add(Integer.toString(i));
        }
        final var bytes = data.toByteArray();
        Files.write(tempDir.resolve("data.bin"), bytes);
        final var json = "{\"asset\":{\"version\":\"2.0\"},"
                + "\"buffers\":[{\"uri\":\"data.bin\",\"byteLength\":" + bytes.length + "}],"
                + "\"bufferViews\":[" + String.join(",", views) + "],"
                + "\"accessors\":[" + String.join(",", accessors) + "],"
                + "\"materials\":[" + String.join(",", materials) + "],"
                + "\"cameras\":[" + String.join(",", cameras) + "],"
                + "\"nodes\":[" + String.join(",", nodes) + "],"
                + "\"scenes\":[{\"nodes\":[" + String.join(",", roots) + "]}],"
                + "\"animations\":[" + String.join(",", animations) + "]}";
        final var file = tempDir.resolve("contents.gltf").toFile();
        Files.writeString(file.toPath(), json);
        final var document = GLTFDocument.open(fileAccess(file), file.length());
        buffers = new GLTFBuffers(document, file, this::fileAccess);
        return new GLTFAnimationReader(document, buffers, hierarchy(document)).read();
    }

    /**
     * Writes and opens the document with all its nodes as roots.
     *
     * @return document.
     * @throws IOException           if the files cannot be written.
     * @throws GeometryDataException if the document is not valid.
     */
    private GLTFDocument open() throws IOException, GeometryDataException {
        final var roots = new int[nodes.size()];
        for (var i = 0; i < roots.length; i++) {
            roots[i] = i;
        }
        return open(roots);
    }

    /**
     * Writes and opens the document, and creates its buffers.
     *
     * @param roots root nodes of its scene.
     * @return document.
     * @throws IOException           if the files cannot be written.
     * @throws GeometryDataException if the document is not valid.
     */
    private GLTFDocument open(final int... roots) throws IOException, GeometryDataException {
        final var scene = new StringBuilder();
        for (final var root : roots) {
            scene.append(scene.isEmpty() ? "" : ",").append(root);
        }
        final var bytes = data.toByteArray();
        Files.write(tempDir.resolve("data.bin"), bytes);
        final var json = "{\"asset\":{\"version\":\"2.0\"},"
                + (bytes.length == 0 ? "" : "\"buffers\":[{\"uri\":\"data.bin\",\"byteLength\":" + bytes.length
                + "}],\"bufferViews\":[" + String.join(",", views) + "],")
                + "\"accessors\":[" + String.join(",", accessors) + "],"
                + "\"nodes\":[" + String.join(",", nodes) + "],"
                + "\"scenes\":[{\"nodes\":[" + scene + "]}],"
                + "\"animations\":[" + String.join(",", animations) + "]}";
        final var file = tempDir.resolve("model.gltf").toFile();
        Files.writeString(file.toPath(), json);
        final var document = GLTFDocument.open(fileAccess(file), file.length());
        buffers = new GLTFBuffers(document, file, this::fileAccess);
        return document;
    }

    /**
     * Creates a file access that is closed after the test.
     *
     * @param file file to be read.
     * @return file access.
     * @throws IOException if the file access cannot be created.
     */
    private AbstractFileAccess fileAccess(final File file) throws IOException {
        final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        return fileAccess;
    }

    /**
     * Adds a buffer view.
     *
     * @param bytes data.
     * @return index of the buffer view.
     */
    private int view(final byte[] bytes) {
        while (data.size() % Float.BYTES != 0) {
            data.write(0);
        }
        views.add("{\"buffer\":0,\"byteOffset\":" + data.size() + ",\"byteLength\":" + bytes.length + "}");
        data.writeBytes(bytes);
        return views.size() - 1;
    }

    /**
     * Adds an accessor.
     *
     * @param view          buffer view, or -1 for none.
     * @param componentType component type.
     * @param type          type.
     * @param count         number of elements.
     * @param normalized    whether integers are normalised.
     * @return index of the accessor.
     */
    private int accessor(final int view, final int componentType, final String type, final int count,
                         final boolean normalized) {
        accessors.add("{" + (view < 0 ? "" : "\"bufferView\":" + view + ",") + "\"componentType\":" + componentType
                + ",\"count\":" + count + ",\"type\":\"" + type + "\",\"normalized\":" + normalized + "}");
        return accessors.size() - 1;
    }

    /**
     * Adds an accessor of floats with its own buffer view.
     *
     * @param type   type.
     * @param values values.
     * @return index of the accessor.
     */
    private int floats(final String type, final float... values) {
        final var components = switch (type) {
            case GLTFFormat.TYPE_VEC3 -> VEC3_COMPONENTS;
            case GLTFFormat.TYPE_VEC4 -> VEC4_COMPONENTS;
            default -> 1;
        };
        return accessor(view(floatBytes(values)), FLOAT, type, values.length / components, false);
    }

    /**
     * Makes an accessor sparse, with indices of unsigned shorts.
     *
     * @param accessor index of the accessor.
     * @param count    number of substituted elements.
     * @param indices  buffer view of the indices.
     * @param values   buffer view of the values.
     */
    private void sparse(final int accessor, final int count, final int indices, final int values) {
        final var json = accessors.get(accessor);
        accessors.set(accessor, json.substring(0, json.length() - 1) + ",\"sparse\":{\"count\":" + count
                + ",\"indices\":{\"bufferView\":" + indices + ",\"componentType\":" + USHORT + "},"
                + "\"values\":{\"bufferView\":" + values + "}}}");
    }

    /**
     * Creates the hierarchy of a document whose nodes have no mesh.
     *
     * @param document document.
     * @return hierarchy.
     * @throws GeometryDataException if the hierarchy is not valid.
     */
    private static GLTFScene.Hierarchy hierarchy(final GLTFDocument document) throws GeometryDataException {
        final var result = document.getNodes().stream()
                .map(node -> new GLTFScene.Node(node.name(), GLTFScene.NONE, node.children(), node.matrix(),
                        node.translation(), node.rotation(), node.scale()))
                .toList();
        final var roots = document.getScenes().stream().map(GLTFDocument.Scene::nodes).toList();
        return GLTFScene.hierarchy(result, List.of(), roots, document.getDefaultScene());
    }

    /**
     * Creates the JSON of a sampler.
     *
     * @param input         accessor of the times.
     * @param output        accessor of the values.
     * @param interpolation interpolation.
     * @return JSON.
     */
    private static String sampler(final int input, final int output, final String interpolation) {
        return "{\"input\":" + input + ",\"output\":" + output + ",\"interpolation\":\"" + interpolation + "\"}";
    }

    /**
     * Creates the JSON of a channel.
     *
     * @param sampler sampler.
     * @param node    node.
     * @param path    path.
     * @return JSON.
     */
    private static String channel(final int sampler, final int node, final String path) {
        return "{\"sampler\":" + sampler + ",\"target\":{\"node\":" + node + ",\"path\":\"" + path + "\"}}";
    }

    /**
     * Creates the JSON of a channel of a pointer.
     *
     * @param sampler sampler.
     * @param pointer pointer.
     * @return JSON.
     */
    private static String pointer(final int sampler, final String pointer) {
        return "{\"sampler\":" + sampler + ",\"target\":{\"path\":\"pointer\",\"extensions\":"
                + "{\"KHR_animation_pointer\":{\"pointer\":\"" + pointer + "\"}}}}";
    }

    /**
     * Creates the JSON of an animation with one linear sampler.
     *
     * @param input    accessor of the times.
     * @param output   accessor of the values.
     * @param channels JSON of the channels.
     * @return JSON.
     */
    private static String animation(final int input, final int output, final String channels) {
        return "{\"samplers\":[" + sampler(input, output, "LINEAR") + "],\"channels\":[" + channels + "]}";
    }

    /**
     * Encodes floats.
     *
     * @param values values.
     * @return bytes.
     */
    private static byte[] floatBytes(final float... values) {
        final var result = ByteBuffer.allocate(values.length * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            result.putFloat(value);
        }
        return result.array();
    }

    /**
     * Encodes shorts.
     *
     * @param values values, of which the lower 16 bits are kept.
     * @return bytes.
     */
    private static byte[] shorts(final int... values) {
        final var result = ByteBuffer.allocate(values.length * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            result.putShort((short) value);
        }
        return result.array();
    }

    /**
     * Encodes bytes.
     *
     * @param values values, of which the lower 8 bits are kept.
     * @return bytes.
     */
    private static byte[] bytes(final int... values) {
        final var result = new byte[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    /**
     * Converts floats to doubles.
     *
     * @param values values.
     * @return the same values.
     */
    private static double[] doubles(final float[] values) {
        final var result = new double[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = values[i];
        }
        return result;
    }
}
