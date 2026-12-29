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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks the animated reading of {@link GLTFReader} with the sample models of Khronos, described in
 * {@code gltf/gltf-samples.md}. The expected bounding boxes and colours are independent of this library.
 */
class GLTFKhronosSamplesTest {

    /**
     * Folder of the files.
     */
    private static final String FOLDER = "gltf";

    /**
     * Name of the file that describes the files of the folder.
     */
    private static final String DESCRIPTION = "gltf-samples.md";

    /**
     * Extension of the text variant.
     */
    private static final String GLTF = ".gltf";

    /**
     * Extension of the binary variant.
     */
    private static final String GLB = ".glb";

    /**
     * Models that have both variants.
     */
    private static final List<String> BINARY_MODELS = List.of("AnimatedColorsCube", "AnimatedMorphCube",
            "BoxAnimated", "CubeVisibility", "InterpolationTest", "RiggedFigure", "RiggedSimple");

    /**
     * Models that only have the text variant.
     */
    private static final List<String> TEXT_MODELS = List.of("AnimatedTriangle", "SimpleMorph", "SimpleSkin");

    /**
     * Files of the models that are licensed with CC BY 4.0.
     */
    private static final List<String> ATTRIBUTED_FILES = List.of("BoxAnimated.gltf", "BoxAnimated0.bin",
            "BoxAnimated.glb", "RiggedSimple.gltf", "RiggedSimple0.bin", "RiggedSimple.glb", "RiggedFigure.gltf",
            "RiggedFigure0.bin", "RiggedFigure.glb");

    /**
     * Relative tolerance of positions and boxes, as a fraction of the size of a model.
     */
    private static final double RELATIVE_TOLERANCE = 1e-5;

    /**
     * Tolerance of normals and colours.
     */
    private static final float DELTA = 1e-5f;

    /**
     * Fractions of the duration at which animations are sampled.
     */
    private static final double[] FRACTIONS = {0.1, 0.25, 0.37, 0.5, 0.63, 0.75, 0.9};

    /**
     * Number of values of a point or vector.
     */
    private static final int XYZ = 3;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Number of values of a bounding box.
     */
    private static final int BOX_LENGTH = 6;

    /**
     * Number of values of a colour with opacity.
     */
    private static final int RGBA = 4;

    /**
     * Base colour of the animated material of AnimatedColorsCube in its file, which is also that of the last keyframe.
     */
    private static final float[] FILE_BASE_COLOR = {0.8f, 0.02f, 0.02f, 1.0f};

    /**
     * Times at which the colour of AnimatedColorsCube is checked.
     */
    private static final double[] COLOR_TIMES = {0.3, 1.1, 2.0, 2.5, 2.75, 3.0};

    /**
     * Expected colours at {@link #COLOR_TIMES}.
     */
    private static final float[][] COLORS = {
        {0.29456f, 0.52544f, 0.02f, 1.0f},
        {0.02f, 0.71888f, 0.10112f, 1.0f},
        {0.02f, 0.02f, 0.8f, 1.0f},
        {0.8f, 0.02f, 0.02f, 1.0f},
        {0.8f, 0.02f, 0.02f, 1.0f},
        {0.8f, 0.02f, 0.02f, 1.0f}
    };

    /**
     * Nodes of CubeVisibility that are never visible.
     */
    private static final List<String> HIDDEN_NODES = List.of("InvisibleCube", "ChildOfInvisibleShouldBeInvisible",
            "DescendantOfInvisibleShouldBeInvisible");

    /**
     * Times of CubeVisibility that are checked, with whether the blinking cube is visible: it changes every half
     * second.
     */
    private static final double[] VISIBILITY_TIMES = {0.0, 0.25, 0.499, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.25, 2.75,
        3.25, 3.75, 4.25, 4.75, 4.999};

    /**
     * Seconds during which the blinking cube of CubeVisibility does not change.
     */
    private static final double BLINK_PERIOD = 0.5;

    /**
     * Number of joints of RiggedFigure.
     */
    private static final int FIGURE_JOINTS = 19;

    /**
     * Number of nodes of RiggedFigure.
     */
    private static final int FIGURE_NODES = 22;

    /**
     * Number of channels of RiggedFigure.
     */
    private static final int FIGURE_CHANNELS = 57;

    /**
     * Limit of joints of a chunk of RiggedFigure.
     */
    private static final int FIGURE_JOINT_LIMIT = 12;

    /**
     * Limit of vertices of a chunk of RiggedFigure.
     */
    private static final int FIGURE_VERTEX_LIMIT = 60;

    /**
     * Expected bounding boxes, computed by an independent evaluator: model, index of the animation, time in seconds and
     * minimum and maximum coordinates.
     */
    private static final List<Arguments> BOXES = List.of(
        arguments("AnimatedTriangle", 0, 0.1, -0.587785, 0, 0, 0.809017, 0.809017, 0),
        arguments("AnimatedTriangle", 0, 0.37, -0.728969, -0.684547, 0, 0, 0.728969, 0),
        arguments("AnimatedTriangle", 0, 0.75, 0, -1, 0, 1, 0, 0),
        arguments("BoxAnimated", 0, 0.5, -0.5, -0.5, -0.5, 0.5, 1.508, 0.5),
        arguments("BoxAnimated", 0, 1.8, -0.5, -0.5, -0.553362, 0.5, 2.942234, 0.553362),
        arguments("BoxAnimated", 0, 2.2, -0.5, -0.5, -0.584454, 0.5, 3.111781, 0.584454),
        arguments("BoxAnimated", 0, 3.0, -0.5, -0.5, -0.5, 0.5, 1.977238, 0.5),
        arguments("SimpleSkin", 0, 0.55, -1.085249, 0, 0, 0.551226, 2.029458, 0),
        arguments("SimpleSkin", 0, 1.25, -1, 0, 0, 0.5, 1.5, 0),
        arguments("SimpleSkin", 0, 2.0, -1.060834, 0, 0, 0.551777, 2.060486, 0),
        arguments("SimpleSkin", 0, 3.5, -0.551777, 0, 0, 1.060834, 2.060486, 0),
        arguments("RiggedSimple", 0, 0.5, -1, -4.575077, -1, 1.67319, 4.533519, 1),
        arguments("RiggedSimple", 0, 1.0, -1, -4.575077, -1, 2.866495, 4.100509, 1),
        arguments("RiggedSimple", 0, 1.7, -1, -4.575077, -1, 1.437315, 4.569239, 1),
        arguments("RiggedFigure", 0, 0, -0.277028, 0, -0.112358, 0.274803, 1.476142, 0.239955),
        arguments("RiggedFigure", 0, 0.4, -0.395082, 0, -0.11925, 0.383732, 1.471299, 0.225712),
        arguments("RiggedFigure", 0, 0.9, -0.522675, 0, -0.12662, 0.516897, 1.460511, 0.207374),
        arguments("RiggedFigure", 0, 1.25, -0.589461, 0, -0.13092, 0.589463, 1.44992, 0.194981),
        arguments("SimpleMorph", 0, 0.5, 0, 0, 0, 1, 1, 0),
        arguments("SimpleMorph", 0, 1.5, 0, 0, 0, 1, 2, 0),
        arguments("SimpleMorph", 0, 2.0, 0, 0, 0, 1, 2.5, 0),
        arguments("SimpleMorph", 0, 3.0, -0.5, 0, 0, 1, 1.5, 0),
        arguments("AnimatedMorphCube", 0, 0.4, -1, -1, -1, 1, 1, 0.70418),
        arguments("AnimatedMorphCube", 0, 1.0, -1, -1, -1, 1, 1, -0.294215),
        arguments("AnimatedMorphCube", 0, 2.0, -1, -1, -1, 1, 1, -0.525121),
        arguments("AnimatedMorphCube", 0, 3.0, -1, -1, -1, 1, 1, 0.767761),
        arguments("AnimatedColorsCube", 0, 0.3, -4, -1, -1.376169, 4, 4, 1.376169),
        arguments("AnimatedColorsCube", 0, 1.1, -4, -1, -1.149323, 4, 4, 1.149323),
        // step scale
        arguments("InterpolationTest", 0, 0.2, -1, -1, -1, 1, 1, 1),
        arguments("InterpolationTest", 0, 0.74, 0, 0, 0, 0, 0, 0),
        arguments("InterpolationTest", 0, 1.26, -1, -1, -1, 1, 1, 1),
        // linear scale
        arguments("InterpolationTest", 1, 0.2, -4, -0.6, -0.6, -2.8, 0.6, 0.6),
        arguments("InterpolationTest", 1, 0.74, -3.88, -0.48, -0.48, -2.92, 0.48, 0.48),
        arguments("InterpolationTest", 1, 1.26, -3.88, -0.48, -0.48, -2.92, 0.48, 0.48),
        // cubic scale
        arguments("InterpolationTest", 2, 0.2, 2.752, -0.648, -0.648, 4.048, 0.648, 0.648),
        arguments("InterpolationTest", 2, 0.74, 2.929984, -0.470016, -0.470016, 3.870016, 0.470016,
                0.470016),
        arguments("InterpolationTest", 2, 1.26, 2.929984, -0.470016, -0.470016, 3.870016, 0.470016,
                0.470016),
        // step rotation
        arguments("InterpolationTest", 3, 0.2, -1, 2.4, -1, 1, 4.4, 1),
        arguments("InterpolationTest", 3, 0.74, -1.414214, 1.985786, -1, 1.414214, 4.814214, 1),
        arguments("InterpolationTest", 3, 1.26, -1, 2.4, -1, 1, 4.4, 1),
        // cubic rotation
        arguments("InterpolationTest", 4, 0.2, 2.170518, 2.170518, -1, 4.629482, 4.629482, 1),
        arguments("InterpolationTest", 4, 0.74, 2.0781, 2.0781, -1, 4.7219, 4.7219, 1),
        arguments("InterpolationTest", 4, 1.26, 2.076586, 2.076586, -1, 4.723414, 4.723414, 1),
        // linear rotation
        arguments("InterpolationTest", 5, 0.2, -4.660074, 2.139926, -1, -2.139926, 4.660074, 1),
        arguments("InterpolationTest", 5, 0.74, -4.714903, 2.085097, -1, -2.085097, 4.714903, 1),
        arguments("InterpolationTest", 5, 1.26, -4.714903, 2.085097, -1, -2.085097, 4.714903, 1),
        // step translation
        arguments("InterpolationTest", 6, 0.2, -1, 5.8, -1, 1, 7.8, 1),
        arguments("InterpolationTest", 6, 0.74, -1, 9.8, -1, 1, 11.8, 1),
        arguments("InterpolationTest", 6, 1.26, -1, 5.8, -1, 1, 7.8, 1),
        // cubic translation
        arguments("InterpolationTest", 7, 0.2, 2.4, 7.208, -1, 4.4, 9.208, 1),
        arguments("InterpolationTest", 7, 0.74, 2.4, 7.919936, -1, 4.4, 9.919936, 1),
        arguments("InterpolationTest", 7, 1.26, 2.4, 7.919936, -1, 4.4, 9.919936, 1),
        // linear translation
        arguments("InterpolationTest", 8, 0.2, -4.4, 7.4, -1, -2.4, 9.4, 1),
        arguments("InterpolationTest", 8, 0.74, -4.4, 7.88, -1, -2.4, 9.88, 1),
        arguments("InterpolationTest", 8, 1.26, -4.4, 7.88, -1, -2.4, 9.88, 1));

    /**
     * Checks that a static reading of a sample has no hierarchy, and that each chunk of an animated reading placed by
     * the rest matrix of its node gives the positions of the static chunk.
     *
     * @param name name of the file.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @MethodSource("files")
    void next_whenAnimationEnabledAndDisabled_restPoseMatchesFlattenedResult(final String name) throws Exception {
        final var flat = read(name, false, null, null);
        final var animated = read(name, true, null, null);

        assertNull(flat.scene());
        for (final var chunk : flat.chunks()) {
            assertNull(chunk.getNode());
            assertNull(chunk.getSkin());
        }
        assertNotNull(animated.scene());
        assertEquals(flat.chunks().size(), animated.chunks().size());
        final var tolerance = RELATIVE_TOLERANCE * size(flat.chunks());
        final var pose = new ScenePose(animated.scene());
        final var matrix = new float[MATRIX_LENGTH];
        for (var i = 0; i < flat.chunks().size(); i++) {
            final var chunk = animated.chunks().get(i);
            pose.getGlobalMatrix(chunk.getNode().getIndex(), matrix, 0);
            final var coordinates = chunk.getVerticesCoordinatesData();
            final var placed = new float[coordinates.length];
            for (var offset = 0; offset < coordinates.length; offset += XYZ) {
                transformPoint(matrix, coordinates, placed, offset);
            }
            assertClose(flat.chunks().get(i).getVerticesCoordinatesData(), placed, tolerance, "chunk " + i);
        }
    }

    /**
     * Checks that the positions and normals that the CPU utilities give at several times of every animation match those
     * computed as a vertex shader does.
     *
     * @param name name of the file.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @MethodSource("files")
    void sample_whenSeveralTimes_cpuUtilitiesMatchShaderMaths(final String name) throws Exception {
        final var tolerance = RELATIVE_TOLERANCE * size(read(name, false, null, null).chunks());
        final var reading = read(name, true, null, null);

        assertFalse(reading.scene().getAnimations().isEmpty());
        for (final var animation : reading.scene().getAnimations()) {
            final var sampler = new AnimationSampler(reading.scene(), animation);
            final var pose = new ScenePose(reading.scene());
            for (final var time : times(animation)) {
                sampler.sample(time, pose);
                for (final var chunk : reading.chunks()) {
                    final var expected = shader(chunk, pose);
                    final var actual = deform(chunk, pose);
                    final var message = animation.getName() + " at " + time;
                    assertClose(expected.positions(), actual.positions(), tolerance, message);
                    if (chunk.getNormalsData() != null) {
                        assertArrayEquals(expected.normals(), actual.normals(), DELTA, message);
                    }
                }
            }
        }
    }

    /**
     * Checks the bounding box of an animated model at a time.
     *
     * @param model     name of the model.
     * @param animation index of the animation.
     * @param time      time in seconds.
     * @param box       expected box.
     * @throws Exception never happens.
     */
    @ParameterizedTest(name = "{0} animation {1} at {2}")
    @MethodSource("boxes")
    void sample_whenAnimatedModel_givesExpectedBoundingBox(
            final String model, final int animation, final double time, final double[] box) throws Exception {
        for (final var name : variants(model)) {
            final var tolerance = RELATIVE_TOLERANCE * size(read(name, false, null, null).chunks());
            final var reading = read(name, true, null, null);
            final var sampler = new AnimationSampler(reading.scene(),
                    reading.scene().getAnimations().get(animation));
            final var pose = new ScenePose(reading.scene());

            sampler.sample(time, pose);

            // each animation of InterpolationTest moves one cube, the one of the node with its index
            final var chunks = "InterpolationTest".equals(model)
                    ? reading.chunks().stream().filter(c -> c.getNode().getIndex() == animation).toList()
                    : reading.chunks();
            assertFalse(chunks.isEmpty());
            assertArrayEquals(box, box(chunks, pose), tolerance, name);
        }
    }

    /**
     * Checks the colour of the animated material of AnimatedColorsCube, which does not change the material.
     *
     * @param extension variant of the model.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(strings = {GLTF, GLB})
    void sample_whenAnimatedColorsCube_givesExpectedColors(final String extension) throws Exception {
        final var reading = read("AnimatedColorsCube" + extension, true, null, null);
        final var scene = reading.scene();
        final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
        final var pose = new ScenePose(scene);
        final var material = scene.getMaterials().getFirst();
        final var color = new float[RGBA];

        for (var i = 0; i < COLOR_TIMES.length; i++) {
            sampler.sample(COLOR_TIMES[i], pose);

            assertTrue(pose.getMaterialColor(0, AnimationChannel.Property.BASE_COLOR, color, 0));
            assertArrayEquals(COLORS[i], color, DELTA, "at " + COLOR_TIMES[i]);
            assertArrayEquals(FILE_BASE_COLOR, new float[]{material.getBaseColorRed(), material.getBaseColorGreen(),
                material.getBaseColorBlue(), material.getBaseColorAlpha()}, DELTA, "at " + COLOR_TIMES[i]);
        }
        assertSame(material, scene.getMaterials().getFirst());
    }

    /**
     * Checks the visibility of the nodes of CubeVisibility, whose hidden nodes still give their chunks.
     *
     * @param extension variant of the model.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(strings = {GLTF, GLB})
    void sample_whenCubeVisibility_givesExpectedVisibility(final String extension) throws Exception {
        final var reading = read("CubeVisibility" + extension, true, null, null);
        final var scene = reading.scene();
        final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
        final var pose = new ScenePose(scene);

        for (final var time : VISIBILITY_TIMES) {
            sampler.sample(time, pose);

            for (final var name : HIDDEN_NODES) {
                assertFalse(pose.isGlobalVisible(node(scene, name)), name + " at " + time);
            }
            assertTrue(pose.isGlobalVisible(node(scene, "VisibleCube")), "at " + time);
            assertEquals((int) Math.floor(time / BLINK_PERIOD) % 2 == 0,
                    pose.isGlobalVisible(node(scene, "AnimatedVisibility")), "at " + time);
        }
        final var withChunks = new HashSet<String>();
        reading.chunks().forEach(c -> withChunks.add(c.getNode().getName()));
        assertTrue(withChunks.containsAll(HIDDEN_NODES));
        assertTrue(withChunks.contains("AnimatedVisibility"));
    }

    /**
     * Checks the joints, nodes and channels of RiggedFigure.
     *
     * @param extension variant of the model.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(strings = {GLTF, GLB})
    void next_whenRiggedFigure_givesExpectedHierarchy(final String extension) throws Exception {
        final var scene = read("RiggedFigure" + extension, true, null, null).scene();

        assertEquals(1, scene.getSkins().size());
        assertEquals(FIGURE_JOINTS, scene.getSkins().getFirst().getJointCount());
        assertEquals(FIGURE_NODES, scene.getNodeCount());
        assertEquals(1, scene.getAnimations().size());
        assertEquals(FIGURE_CHANNELS, scene.getAnimations().getFirst().getChannels().size());
    }

    /**
     * Checks that RiggedFigure read with a limit of joints per chunk gives several chunks within the limit, whose boxes
     * are those of the whole model.
     *
     * @param extension variant of the model.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(strings = {GLTF, GLB})
    void next_whenRiggedFigureWithJointLimit_givesExpectedBoundingBoxes(final String extension) throws Exception {
        final var reading = read("RiggedFigure" + extension, true, FIGURE_JOINT_LIMIT, null);

        assertTrue(reading.chunks().size() > 1);
        for (final var chunk : reading.chunks()) {
            assertTrue(chunk.getJointCount() <= FIGURE_JOINT_LIMIT);
        }
        assertFigureBoxes("RiggedFigure" + extension, reading);
    }

    /**
     * Checks that RiggedFigure read with a limit of vertices per chunk gives several chunks within the limit, whose
     * boxes are those of the whole model.
     *
     * @param extension variant of the model.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(strings = {GLTF, GLB})
    void next_whenRiggedFigureWithVertexLimit_givesExpectedBoundingBoxes(final String extension) throws Exception {
        final var reading = read("RiggedFigure" + extension, true, null, FIGURE_VERTEX_LIMIT);

        assertTrue(reading.chunks().size() > 1);
        for (final var chunk : reading.chunks()) {
            assertTrue(chunk.getVerticesCoordinatesData().length / XYZ <= FIGURE_VERTEX_LIMIT);
        }
        assertFigureBoxes("RiggedFigure" + extension, reading);
    }

    /**
     * Checks that both variants of a model give the same chunks, and the same positions and normals at every time.
     *
     * @param model name of the model.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @MethodSource("binaryModels")
    void next_whenTextAndBinaryVariants_givesSameResult(final String model) throws Exception {
        final var text = read(model + GLTF, true, null, null);
        final var binary = read(model + GLB, true, null, null);

        assertEquals(text.chunks().size(), binary.chunks().size());
        for (var i = 0; i < text.chunks().size(); i++) {
            assertSameChunk(text.chunks().get(i), binary.chunks().get(i));
        }
        final var animations = text.scene().getAnimations();
        assertEquals(animations.size(), binary.scene().getAnimations().size());
        for (var a = 0; a < animations.size(); a++) {
            final var textSampler = new AnimationSampler(text.scene(), animations.get(a));
            final var binarySampler = new AnimationSampler(binary.scene(), binary.scene().getAnimations().get(a));
            final var textPose = new ScenePose(text.scene());
            final var binaryPose = new ScenePose(binary.scene());
            for (final var time : times(animations.get(a))) {
                textSampler.sample(time, textPose);
                binarySampler.sample(time, binaryPose);
                for (var i = 0; i < text.chunks().size(); i++) {
                    final var expected = deform(text.chunks().get(i), textPose);
                    final var actual = deform(binary.chunks().get(i), binaryPose);
                    assertArrayEquals(expected.positions(), actual.positions(), 0.0f, "at " + time);
                    assertArrayEquals(expected.normals(), actual.normals(), 0.0f, "at " + time);
                }
            }
        }
    }

    /**
     * Checks that every file of the folder of samples is named in its description.
     *
     * @throws IOException if the description cannot be read.
     */
    @Test
    void description_whenAnyFileOfFolder_namesIt() throws IOException {
        final var description = description();
        final var files = TestFiles.get(FOLDER).listFiles(f -> !f.getName().startsWith("."));

        assertNotNull(files);
        assertTrue(files.length > 1);
        for (final var file : files) {
            if (!DESCRIPTION.equals(file.getName())) {
                assertTrue(description.contains("`" + file.getName() + "`"), file.getName());
            }
        }
    }

    /**
     * Checks that every file licensed with CC BY 4.0 has its author and licence in the description.
     *
     * @throws IOException if the description cannot be read.
     */
    @Test
    void description_whenAttributionLicence_namesAuthor() throws IOException {
        final var rows = description().lines().filter(line -> line.startsWith("| `")).toList();

        for (final var name : ATTRIBUTED_FILES) {
            assertTrue(rows.stream().anyMatch(row -> row.startsWith("| `" + name + "` |")
                    && row.contains("| Cesium, 2017 | Cesium |") && row.contains("CC BY 4.0")), name);
        }
        for (final var row : rows) {
            assertTrue(!row.contains("CC BY 4.0") || row.contains("| Cesium, 2017 |"), row);
        }
    }

    /**
     * Provides the names of the sample files.
     *
     * @return names.
     */
    private static Stream<String> files() {
        return Stream.concat(TEXT_MODELS.stream(), BINARY_MODELS.stream()).flatMap(m -> variants(m).stream());
    }

    /**
     * Provides the models that have both variants.
     *
     * @return names of the models.
     */
    private static Stream<String> binaryModels() {
        return BINARY_MODELS.stream();
    }

    /**
     * Provides the expected bounding boxes, computed by an independent evaluator.
     *
     * @return model, animation, time and box.
     */
    private static Stream<Arguments> boxes() {
        return BOXES.stream();
    }

    /**
     * Creates the arguments of an expected bounding box.
     *
     * @param model     name of the model.
     * @param animation index of the animation.
     * @param time      time in seconds.
     * @param box       minimum and maximum coordinates.
     * @return arguments.
     */
    private static Arguments arguments(
            final String model, final int animation, final double time, final double... box) {
        return Arguments.of(model, animation, time, box);
    }

    /**
     * Gets the names of the files of a model.
     *
     * @param model name of the model.
     * @return names of its variants.
     */
    private static List<String> variants(final String model) {
        return BINARY_MODELS.contains(model) ? List.of(model + GLTF, model + GLB) : List.of(model + GLTF);
    }

    /**
     * Reads a sample file.
     *
     * @param name        name of the file.
     * @param animated    whether animation is enabled.
     * @param maxJoints   limit of joints of a chunk, or null to use the default one.
     * @param maxVertices limit of vertices of a chunk, or null to use the default one.
     * @return chunks and scene.
     * @throws Exception never happens.
     */
    private static Reading read(final String name, final boolean animated, final Integer maxJoints,
                                final Integer maxVertices) throws Exception {
        final var file = TestFiles.get(FOLDER + File.separator + name);
        try (var reader = new GLTFReader(file)) {
            reader.setAnimationEnabled(animated);
            if (maxJoints != null) {
                reader.setMaxJointsInChunk(maxJoints);
            }
            if (maxVertices != null) {
                reader.setMaxVerticesInChunk(maxVertices);
            }
            final var chunks = new ArrayList<DataChunk>();
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                chunks.add(iterator.next());
            }
            return new Reading(chunks, reader.getScene());
        }
    }

    /**
     * Reads the description of the files of the folder.
     *
     * @return contents of the description.
     * @throws IOException if it cannot be read.
     */
    private static String description() throws IOException {
        return Files.readString(TestFiles.get(FOLDER + File.separator + DESCRIPTION).toPath(),
                StandardCharsets.UTF_8);
    }

    /**
     * Gets the times at which an animation is sampled: before its start, at its start, at several fractions of its
     * duration, at its end and after it.
     *
     * @param animation animation.
     * @return times in seconds.
     */
    private static double[] times(final Animation animation) {
        final var start = animation.getChannels().stream().mapToDouble(AnimationChannel::getFirstTime).min()
                .orElse(0.0);
        final var duration = animation.getDuration();
        final var result = new double[FRACTIONS.length + 4];
        result[0] = start - 1.0;
        result[1] = start;
        for (var i = 0; i < FRACTIONS.length; i++) {
            result[i + 2] = FRACTIONS[i] * duration;
        }
        result[FRACTIONS.length + 2] = duration;
        result[FRACTIONS.length + 3] = duration + 1.0;
        return result;
    }

    /**
     * Gets the diagonal of the bounding box of the vertices of some chunks.
     *
     * @param chunks chunks.
     * @return length of the diagonal.
     */
    private static double size(final List<DataChunk> chunks) {
        final var box = emptyBox();
        chunks.forEach(c -> include(box, c.getVerticesCoordinatesData()));
        var sum = 0.0;
        for (var i = 0; i < XYZ; i++) {
            sum += (box[XYZ + i] - box[i]) * (box[XYZ + i] - box[i]);
        }
        return Math.sqrt(sum);
    }

    /**
     * Creates a bounding box without points.
     *
     * @return box.
     */
    private static double[] emptyBox() {
        final var box = new double[BOX_LENGTH];
        Arrays.fill(box, 0, XYZ, Double.MAX_VALUE);
        Arrays.fill(box, XYZ, BOX_LENGTH, -Double.MAX_VALUE);
        return box;
    }

    /**
     * Grows a bounding box with some points.
     *
     * @param box       minimum and maximum coordinates.
     * @param positions coordinates of the points.
     */
    private static void include(final double[] box, final float[] positions) {
        for (var i = 0; i < positions.length; i++) {
            box[i % XYZ] = Math.min(box[i % XYZ], positions[i]);
            box[XYZ + i % XYZ] = Math.max(box[XYZ + i % XYZ], positions[i]);
        }
    }

    /**
     * Gets the bounding box of some chunks deformed by the CPU utilities with a pose.
     *
     * @param chunks chunks.
     * @param pose   pose.
     * @return minimum and maximum coordinates.
     */
    private static double[] box(final List<DataChunk> chunks, final ScenePose pose) {
        final var box = emptyBox();
        chunks.forEach(c -> include(box, deform(c, pose).positions()));
        return box;
    }

    /**
     * Checks the boxes of RiggedFigure read in several chunks.
     *
     * @param name    name of the file.
     * @param reading chunks and scene.
     * @throws Exception never happens.
     */
    private static void assertFigureBoxes(final String name, final Reading reading) throws Exception {
        final var tolerance = RELATIVE_TOLERANCE * size(read(name, false, null, null).chunks());
        final var sampler = new AnimationSampler(reading.scene(), reading.scene().getAnimations().getFirst());
        final var pose = new ScenePose(reading.scene());
        final var expected = boxes().map(Arguments::get).filter(a -> "RiggedFigure".equals(a[0])).toList();

        assertFalse(expected.isEmpty());
        for (final var arguments : expected) {
            sampler.sample((double) arguments[2], pose);

            assertArrayEquals((double[]) arguments[3], box(reading.chunks(), pose), tolerance,
                    "at " + arguments[2]);
        }
    }

    /**
     * Deforms a chunk in the space of the scene with the CPU utilities: {@link ChunkSkinner} for a skinned chunk, and
     * otherwise {@link ChunkMorpher} followed by the matrices of its node.
     *
     * @param chunk chunk.
     * @param pose  pose.
     * @return positions and normals. Normals are zeros if the chunk has none.
     */
    private static Geometry deform(final DataChunk chunk, final ScenePose pose) {
        final var length = chunk.getVerticesCoordinatesData().length;
        final var hasNormals = chunk.getNormalsData() != null;
        final var positions = new float[length];
        final var normals = new float[length];
        if (chunk.getSkin() != null) {
            new ChunkSkinner().skin(chunk, pose, positions, 0, hasNormals ? normals : null, 0);
            return new Geometry(positions, normals);
        }
        final var morphed = new float[length];
        final var morphedNormals = new float[length];
        new ChunkMorpher().morph(chunk, pose, morphed, 0, hasNormals ? morphedNormals : null, 0);
        final var matrix = new float[MATRIX_LENGTH];
        pose.getGlobalMatrix(chunk.getNode().getIndex(), matrix, 0);
        final var normalMatrix = new float[XYZ * XYZ];
        pose.getNormalMatrix(chunk.getNode().getIndex(), normalMatrix, 0);
        for (var offset = 0; offset < length; offset += XYZ) {
            transformPoint(matrix, morphed, positions, offset);
            if (hasNormals) {
                for (var row = 0; row < XYZ; row++) {
                    normals[offset + row] = normalMatrix[row] * morphedNormals[offset]
                            + normalMatrix[XYZ + row] * morphedNormals[offset + 1]
                            + normalMatrix[2 * XYZ + row] * morphedNormals[offset + 2];
                }
                normalize(normals, offset);
            }
        }
        return new Geometry(positions, normals);
    }

    /**
     * Deforms a chunk in the space of the scene as a vertex shader does, only with the public data of the chunk and the
     * matrices and weights of the pose: morph targets first, then the skin or the matrix of the node.
     *
     * @param chunk chunk.
     * @param pose  pose.
     * @return positions and normals. Normals are zeros if the chunk has none.
     */
    private static Geometry shader(final DataChunk chunk, final ScenePose pose) {
        final var morphed = shaderMorph(chunk, pose);
        final var skinned = chunk.getSkin() != null;
        final var matrices = new float[skinned ? chunk.getJointCount() * MATRIX_LENGTH : MATRIX_LENGTH];
        if (skinned) {
            pose.getChunkJointMatrices(chunk, matrices, 0);
        } else {
            pose.getGlobalMatrix(chunk.getNode().getIndex(), matrices, 0);
        }
        final var positions = new float[morphed.positions().length];
        final var normals = new float[positions.length];
        final var matrix = new float[MATRIX_LENGTH];
        for (var offset = 0; offset < positions.length; offset += XYZ) {
            if (skinned) {
                blend(chunk, offset / XYZ, matrices, matrix);
            } else {
                System.arraycopy(matrices, 0, matrix, 0, MATRIX_LENGTH);
            }
            transformPoint(matrix, morphed.positions(), positions, offset);
            if (chunk.getNormalsData() != null) {
                transformNormal(matrix, morphed.normals(), normals, offset);
            }
        }
        return new Geometry(positions, normals);
    }

    /**
     * Adds to the positions and normals of a chunk the deltas of its targets, multiplied by the weights of its node.
     *
     * @param chunk chunk.
     * @param pose  pose.
     * @return morphed positions and normals, not yet normalised.
     */
    private static Geometry shaderMorph(final DataChunk chunk, final ScenePose pose) {
        final var positions = chunk.getVerticesCoordinatesData().clone();
        final var normals = chunk.getNormalsData() != null ? chunk.getNormalsData().clone()
                : new float[positions.length];
        final var targets = chunk.getMorphTargets();
        if (targets.isEmpty()) {
            return new Geometry(positions, normals);
        }
        final var weights = new float[targets.size()];
        pose.getMorphWeights(chunk.getNode().getIndex(), weights, 0);
        for (var t = 0; t < weights.length; t++) {
            final var positionDeltas = targets.get(t).getPositionDeltas();
            final var normalDeltas = targets.get(t).getNormalDeltas();
            for (var i = 0; i < positions.length; i++) {
                if (positionDeltas != null) {
                    positions[i] += weights[t] * positionDeltas[i];
                }
                if (normalDeltas != null) {
                    normals[i] += weights[t] * normalDeltas[i];
                }
            }
        }
        return new Geometry(positions, normals);
    }

    /**
     * Computes the weighted sum of the joint matrices of a vertex.
     *
     * @param chunk    skinned chunk.
     * @param vertex   index of the vertex.
     * @param matrices joint matrices of the chunk.
     * @param result   matrix where the sum is stored.
     */
    private static void blend(final DataChunk chunk, final int vertex, final float[] matrices, final float[] result) {
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        final var influences = chunk.getInfluencesPerVertex();
        Arrays.fill(result, 0.0f);
        for (var i = vertex * influences; i < (vertex + 1) * influences; i++) {
            if (weights[i] != 0.0f) {
                final var first = Short.toUnsignedInt(joints[i]) * MATRIX_LENGTH;
                for (var k = 0; k < MATRIX_LENGTH; k++) {
                    result[k] += weights[i] * matrices[first + k];
                }
            }
        }
    }

    /**
     * Transforms a point with a matrix.
     *
     * @param matrix matrix in column-major order.
     * @param source points.
     * @param result transformed points.
     * @param offset position of the point.
     */
    private static void transformPoint(final float[] matrix, final float[] source, final float[] result,
                                       final int offset) {
        for (var row = 0; row < XYZ; row++) {
            result[offset + row] = matrix[row] * source[offset] + matrix[4 + row] * source[offset + 1]
                    + matrix[8 + row] * source[offset + 2] + matrix[12 + row];
        }
    }

    /**
     * Transforms a normal with the inverse transpose of the upper 3x3 part of a matrix, computed with its cofactors, and
     * normalises it. It is zero if the matrix flattens the space to a point.
     *
     * @param matrix matrix in column-major order.
     * @param source normals.
     * @param result transformed normals.
     * @param offset position of the normal.
     */
    private static void transformNormal(final float[] matrix, final float[] source, final float[] result,
                                        final int offset) {
        var determinant = 0.0;
        for (var row = 0; row < XYZ; row++) {
            final var a = (row + 1) % XYZ;
            final var b = (row + 2) % XYZ;
            var value = 0.0;
            for (var column = 0; column < XYZ; column++) {
                final var c = (column + 1) % XYZ;
                final var d = (column + 2) % XYZ;
                final var cofactor = (double) matrix[4 * c + a] * matrix[4 * d + b]
                        - (double) matrix[4 * d + a] * matrix[4 * c + b];
                value += cofactor * source[offset + column];
                if (column == 0) {
                    determinant += matrix[row] * cofactor;
                }
            }
            result[offset + row] = (float) value;
        }
        if (determinant < 0.0) {
            for (var row = 0; row < XYZ; row++) {
                result[offset + row] = -result[offset + row];
            }
        }
        normalize(result, offset);
    }

    /**
     * Normalises a vector stored in an array, unless it is zero.
     *
     * @param values array.
     * @param offset position of the first value of the vector.
     */
    private static void normalize(final float[] values, final int offset) {
        final var norm = (float) Math.sqrt(values[offset] * values[offset] + values[offset + 1] * values[offset + 1]
                + values[offset + 2] * values[offset + 2]);
        if (norm > 0.0f) {
            for (var i = offset; i < offset + XYZ; i++) {
                values[i] /= norm;
            }
        }
    }

    /**
     * Checks that the distance between each pair of points is within a tolerance.
     *
     * @param expected  expected points.
     * @param actual    actual points.
     * @param tolerance largest distance.
     * @param message   message of a failure.
     */
    private static void assertClose(final float[] expected, final float[] actual, final double tolerance,
                                    final String message) {
        assertEquals(expected.length, actual.length, message);
        for (var i = 0; i < expected.length; i += XYZ) {
            var sum = 0.0;
            for (var k = i; k < i + XYZ; k++) {
                sum += (double) (expected[k] - actual[k]) * (expected[k] - actual[k]);
            }
            assertTrue(Math.sqrt(sum) <= tolerance,
                    message + ": vertex " + i / XYZ + " is at a distance of " + Math.sqrt(sum));
        }
    }

    /**
     * Checks that two chunks have the same data.
     *
     * @param expected chunk of the text variant.
     * @param actual   chunk of the binary variant.
     */
    private static void assertSameChunk(final DataChunk expected, final DataChunk actual) {
        assertArrayEquals(expected.getVerticesCoordinatesData(), actual.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(expected.getNormalsData(), actual.getNormalsData(), 0.0f);
        assertArrayEquals(expected.getTextureCoordinatesData(), actual.getTextureCoordinatesData(), 0.0f);
        assertArrayEquals(expected.getSecondTextureCoordinatesData(), actual.getSecondTextureCoordinatesData(), 0.0f);
        assertArrayEquals(expected.getColorData(), actual.getColorData());
        assertArrayEquals(expected.getFloatColorData(), actual.getFloatColorData(), 0.0f);
        assertArrayEquals(expected.getIndicesData(), actual.getIndicesData());
        assertArrayEquals(expected.getJointIndicesData(), actual.getJointIndicesData());
        assertArrayEquals(expected.getJointWeightsData(), actual.getJointWeightsData(), 0.0f);
        assertArrayEquals(expected.getJointPalette(), actual.getJointPalette());
        assertEquals(expected.getPrimitiveType(), actual.getPrimitiveType());
        assertEquals(expected.getName(), actual.getName());
        assertEquals(expected.getNode().getIndex(), actual.getNode().getIndex());
        assertEquals(expected.getSkin() == null, actual.getSkin() == null);
        assertEquals(expected.getMorphTargets().size(), actual.getMorphTargets().size());
        for (var t = 0; t < expected.getMorphTargets().size(); t++) {
            final var first = expected.getMorphTargets().get(t);
            final var second = actual.getMorphTargets().get(t);
            assertEquals(first.getName(), second.getName());
            assertArrayEquals(first.getPositionDeltas(), second.getPositionDeltas(), 0.0f);
            assertArrayEquals(first.getNormalDeltas(), second.getNormalDeltas(), 0.0f);
        }
    }

    /**
     * Gets the index of the node with a name.
     *
     * @param scene scene.
     * @param name  name of the node.
     * @return index of the node.
     */
    private static int node(final Scene scene, final String name) {
        return scene.getNodes().stream().filter(n -> name.equals(n.getName())).findFirst().orElseThrow().getIndex();
    }

    /**
     * Result of reading a file.
     *
     * @param chunks chunks.
     * @param scene  scene, null for a static reading.
     */
    private record Reading(List<DataChunk> chunks, Scene scene) {
    }

    /**
     * Positions and normals of the vertices of a chunk.
     *
     * @param positions coordinates of the positions.
     * @param normals   coordinates of the normals.
     */
    private record Geometry(float[] positions, float[] normals) {
    }
}
