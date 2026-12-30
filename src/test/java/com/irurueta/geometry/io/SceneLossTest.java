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

import com.irurueta.geometry.io.internal.splat.GaussianSplats;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Checks, for every writer that cannot hold a scene, that it reports the features of the scene that it loses, that it
 * fails in strict mode, and that its output has the vertices of the rest pose, which are those of a static reading of
 * the source.
 * <p>
 * The source is a glTF file with a rotated and translated node that has a rotated and translated child, a skin, a
 * morph target, a camera and an animation. Gaussian splat writers get chunks with the attributes of splats, and the
 * COLMAP writer gets the chunks from a structure-from-motion source.
 */
class SceneLossTest {

    /**
     * Features of a scene that writers which cannot hold it must report.
     */
    private static final EnumSet<GeometryFeature> SCENE_FEATURES = EnumSet.of(GeometryFeature.SCENE_HIERARCHY,
            GeometryFeature.ANIMATIONS, GeometryFeature.SKINNING, GeometryFeature.MORPH_TARGETS,
            GeometryFeature.SCENE_CAMERAS, GeometryFeature.VERTEX_ANIMATIONS);

    /**
     * Features that the scene of the source has.
     */
    private static final EnumSet<GeometryFeature> EXPECTED = EnumSet.of(GeometryFeature.SCENE_HIERARCHY,
            GeometryFeature.ANIMATIONS, GeometryFeature.SKINNING, GeometryFeature.MORPH_TARGETS,
            GeometryFeature.SCENE_CAMERAS);

    /**
     * Largest difference between coordinates, which covers the quantization of the formats that round them.
     */
    private static final float TOLERANCE = 1e-3f;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of influences of each skinned vertex.
     */
    private static final int INFLUENCES = 4;

    /**
     * Translation of the parent node in the source.
     */
    private static final double[] PARENT_TRANSLATION = {1.0, 2.0, 3.0};

    /**
     * Translation of the parent node in the edited scene.
     */
    private static final double[] EDITED_TRANSLATION = {-4.0, 0.5, 2.0};

    /**
     * Rotation of the parent node, a quarter turn around the z-axis as (a, b, c, d).
     */
    private static final double[] PARENT_ROTATION = {Math.sqrt(0.5), 0.0, 0.0, Math.sqrt(0.5)};

    /**
     * Translation of the child node.
     */
    private static final double[] CHILD_TRANSLATION = {0.0, 0.0, 5.0};

    /**
     * Rotation of the child node around the x-axis as (a, b, c, d).
     */
    private static final double[] CHILD_ROTATION = {0.8, 0.6, 0.0, 0.0};

    /**
     * Positions of the vertices of each chunk in mesh space.
     */
    private static final float[] POSITIONS = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f};

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Checks that a writer reports exactly the features of the scene, and that its output has the vertices of the
     * static reading of the source.
     *
     * @param output writer to be checked.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(Output.class)
    void write_whenSceneIsSet_reportsSceneFeaturesAndWritesRestPose(final Output output) throws Exception {
        final var source = createSource("source.glb", PARENT_TRANSLATION);

        assertRestPoseWritten(output, source, source);
    }

    /**
     * Checks that a writer places the vertices with the scene that is set, when its rest transforms have been edited.
     *
     * @param output writer to be checked.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(Output.class)
    void write_whenRestTransformWasEdited_writesEditedRestPose(final Output output) throws Exception {
        final var source = createSource("source.glb", PARENT_TRANSLATION);
        final var edited = createSource("edited.glb", EDITED_TRANSLATION);

        assertRestPoseWritten(output, source, edited);
    }

    /**
     * Checks that a strict writer fails when it is given a scene.
     *
     * @param output writer to be checked.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(Output.class)
    void write_whenStrictAndSceneIsSet_throwsLostDataException(final Output output) throws Exception {
        final var source = createSource("source.glb", PARENT_TRANSLATION);
        final var file = folder.resolve("strict" + output.extension).toFile();

        try (final var reader = sourceOf(output, source); final var stream = output.open(file)) {
            final var writer = output.create(reader, file, stream);
            writer.setScene(sceneOf(source));
            writer.setStrict(true);

            final var exception = assertThrows(LostDataException.class, writer::write);
            assertEquals(GeometryFeature.SCENE_HIERARCHY, exception.getFeature());
        }
    }

    /**
     * Checks that editing the rest transform changes the static reading, so that the check of the edited scene is
     * meaningful.
     *
     * @throws Exception if something fails.
     */
    @Test
    void createSource_whenRestTransformIsEdited_changesStaticReading() throws Exception {
        final var first = staticVertices(createSource("source.glb", PARENT_TRANSLATION));
        final var second = staticVertices(createSource("edited.glb", EDITED_TRANSLATION));

        assertFalse(contains(first, second.getFirst()));
    }

    /**
     * Writes the source with the scene of a file and checks the lost features and the vertices of the output.
     *
     * @param output    writer.
     * @param source    file that is read.
     * @param sceneFile file whose scene is set to the writer and whose static reading is expected.
     * @throws Exception if something fails.
     */
    private void assertRestPoseWritten(final Output output, final File source, final File sceneFile)
            throws Exception {
        final var file = folder.resolve("output" + output.extension).toFile();
        try (final var reader = sourceOf(output, source); final var stream = output.open(file)) {
            final var writer = output.create(reader, file, stream);
            writer.setScene(sceneOf(sceneFile));
            writer.write();

            final var lost = EnumSet.noneOf(GeometryFeature.class);
            lost.addAll(writer.getLostFeatures());
            lost.retainAll(SCENE_FEATURES);
            assertEquals(EXPECTED, lost);
        }

        final var expected = staticVertices(sceneFile);
        final var actual = output.read(file);
        for (final var vertex : expected) {
            assertTrue(contains(actual, vertex), () -> "missing vertex " + List.of(vertex[0], vertex[1], vertex[2]));
        }
        for (final var vertex : actual) {
            assertTrue(contains(expected, vertex),
                    () -> "unexpected vertex " + List.of(vertex[0], vertex[1], vertex[2]));
        }
    }

    /**
     * Writes a glTF file with the scene and chunks of the source.
     *
     * @param name        name of the file.
     * @param translation translation of the parent node.
     * @return the file.
     * @throws Exception if the file cannot be written.
     */
    private File createSource(final String name, final double[] translation) throws Exception {
        final var builder = new Scene.Builder();
        final var parent = builder.addNode("parent", Scene.NO_PARENT,
                NodeTransform.ofTranslationRotationScale(translation.clone(), PARENT_ROTATION.clone(), null));
        final var child = builder.addNode("child", parent, NodeTransform.ofTranslationRotationScale(
                CHILD_TRANSLATION.clone(), CHILD_ROTATION.clone(), null));
        final var body = builder.addNode("body", parent, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(body, new double[]{0.0});
        final var joint = builder.addNode("joint", parent, NodeTransform.IDENTITY);
        builder.addSkin(new SceneSkin("skin", new int[]{joint}, null, SceneSkin.NO_SKELETON_ROOT));
        builder.addCamera(SceneCamera.perspective("eye", 1.0, 1.0, 1.0, 2.0));
        final var camera = builder.addNode("camera", parent, NodeTransform.IDENTITY);
        builder.setNodeCamera(camera, 0);
        builder.addAnimation(new Animation("move", List.of(AnimationChannel.linear(
                AnimationTarget.of(AnimationChannel.Property.TRANSLATION, child), new double[]{0.0, 1.0},
                new double[]{0.0, 0.0, 5.0, 1.0, 0.0, 5.0}))));
        final var scene = builder.build();

        final var rigid = chunk(scene.getNode(child));
        final var deformed = chunk(scene.getNode(body));
        deformed.setSkin(scene.getSkins().getFirst());
        final var vertices = POSITIONS.length / XYZ;
        deformed.setInfluencesPerVertex(INFLUENCES);
        deformed.setJointIndicesData(new short[vertices * INFLUENCES]);
        final var weights = new float[vertices * INFLUENCES];
        for (var i = 0; i < vertices; i++) {
            weights[i * INFLUENCES] = 1.0f;
        }
        deformed.setJointWeightsData(weights);
        final var deltas = new float[POSITIONS.length];
        deltas[0] = 1.0f;
        deformed.setMorphTargets(List.of(new MorphTarget("move", 0.0, deltas, null)));

        final var file = folder.resolve(name).toFile();
        try (final var reader = SceneTestSources.source(scene, List.of(rigid, deformed))) {
            final var writer = new GLTFWriter(reader, file);
            writer.setStorageMode(GLTFStorageMode.GLB);
            writer.setScene(scene);
            writer.write();
        }
        return file;
    }

    /**
     * Creates the reader that a writer reads: the animated reader of the glTF file, or, for the writers that need
     * other data, a mock that gives its chunks.
     *
     * @param output writer.
     * @param file   glTF file.
     * @return the reader.
     * @throws Exception if the reader cannot be created.
     */
    private static GeometryReader sourceOf(final Output output, final File file) throws Exception {
        if (output != Output.COLMAP && !output.isSplat()) {
            return SceneTestSources.animatedReader(file);
        }
        final List<DataChunk> chunks;
        final Scene scene;
        try (final var reader = SceneTestSources.animatedReader(file)) {
            chunks = SceneTestSources.readAll(reader);
            scene = ((AnimatableReader) reader).getScene();
        }
        if (output.isSplat()) {
            chunks.forEach(SceneLossTest::addSplatAttributes);
            return SceneTestSources.source(scene, chunks);
        }
        final var reader = mock(SfMReader.class, withSettings().extraInterfaces(AnimatableReader.class));
        when(((AnimatableReader) reader).getScene()).thenReturn(scene);
        when(reader.isReady()).thenReturn(true);
        when(reader.getCameras()).thenReturn(List.of());
        when(reader.images()).thenReturn(mock(SfMImageIterator.class));
        when(reader.getPointCount()).thenReturn((long) chunks.size() * POSITIONS.length / XYZ);
        when(reader.getOrigin()).thenReturn(new double[XYZ]);
        doAnswer(invocation -> {
            final var values = chunks.iterator();
            final var iterator = mock(DataChunkIterator.class);
            when(iterator.hasNext()).thenAnswer(call -> values.hasNext());
            when(iterator.next()).thenAnswer(call -> values.next());
            return iterator;
        }).when(reader).read();
        return reader;
    }

    /**
     * Reads the scene of a glTF file.
     *
     * @param file glTF file.
     * @return its scene.
     * @throws Exception if the file cannot be read.
     */
    private static Scene sceneOf(final File file) throws Exception {
        try (final var reader = SceneTestSources.animatedReader(file)) {
            SceneTestSources.readAll(reader);
            return ((AnimatableReader) reader).getScene();
        }
    }

    /**
     * Reads the vertices of a glTF file as a static reading gives them.
     *
     * @param file glTF file.
     * @return vertices of the file.
     * @throws Exception if the file cannot be read.
     */
    private static List<float[]> staticVertices(final File file) throws Exception {
        try (final var reader = new GLTFReader(file)) {
            return vertices(reader);
        }
    }

    /**
     * Reads the vertices of every chunk, with its transform applied and the origin of point clouds added.
     *
     * @param reader reader.
     * @return the vertices.
     * @throws Exception if the file cannot be read.
     */
    private static List<float[]> vertices(final GeometryReader reader) throws Exception {
        final var result = new ArrayList<float[]>();
        for (final var original : SceneTestSources.readAll(reader)) {
            final var chunk = original.isTransformAvailable() ? original.withTransformApplied() : original;
            final var positions = chunk.getVerticesCoordinatesData();
            final var origin = reader instanceof final PointCloudReader points ? points.getOrigin()
                    : new double[XYZ];
            for (var i = 0; i < positions.length; i += XYZ) {
                result.add(new float[]{(float) (positions[i] + origin[0]), (float) (positions[i + 1] + origin[1]),
                        (float) (positions[i + 2] + origin[2])});
            }
        }
        return result;
    }

    /**
     * Indicates whether a list has a vertex.
     *
     * @param vertices list of vertices.
     * @param vertex   vertex that is searched.
     * @return true if one of them is equal within {@link #TOLERANCE}.
     */
    private static boolean contains(final List<float[]> vertices, final float[] vertex) {
        return vertices.stream().anyMatch(other -> Math.abs(other[0] - vertex[0]) <= TOLERANCE
                && Math.abs(other[1] - vertex[1]) <= TOLERANCE && Math.abs(other[2] - vertex[2]) <= TOLERANCE);
    }

    /**
     * Creates a chunk with one triangle.
     *
     * @param node node of the chunk.
     * @return a new chunk.
     */
    private static DataChunk chunk(final SceneNode node) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(POSITIONS.clone());
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setMaxX(1.0f);
        chunk.setMaxY(1.0f);
        chunk.setNode(node);
        return chunk;
    }

    /**
     * Adds to a chunk the attributes of Gaussian splats.
     *
     * @param chunk chunk to be modified.
     */
    private static void addSplatAttributes(final DataChunk chunk) {
        final var count = chunk.getVerticesCoordinatesData().length / XYZ;
        for (var i = 0; i < GaussianSplats.CHANNELS; i++) {
            chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.dcName(i), 1, new float[count]));
        }
        for (var i = 0; i < GaussianSplats.SCALE_COMPONENTS; i++) {
            chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.scaleName(i), 1, new float[count]));
        }
        for (var i = 0; i < GaussianSplats.QUATERNION_COMPONENTS; i++) {
            final var values = new float[count];
            if (i == 0) {
                Arrays.fill(values, 1.0f);
            }
            chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.rotName(i), 1, values));
        }
        chunk.addVertexAttribute(new VertexAttribute(GaussianSplats.OPACITY, 1, new float[count]));
    }

    /**
     * Writers that cannot hold a scene.
     */
    private enum Output {
        /**
         * STL.
         */
        STL(".stl"),

        /**
         * Wavefront OBJ.
         */
        OBJ(".obj"),

        /**
         * PLY.
         */
        PLY(".ply"),

        /**
         * OFF.
         */
        OFF(".off"),

        /**
         * VTK.
         */
        VTK(".vtk"),

        /**
         * 3MF.
         */
        THREE_MF(".3mf"),

        /**
         * USD.
         */
        USD(".usdz"),

        /**
         * XYZ.
         */
        XYZ_POINTS(".xyz"),

        /**
         * PCD.
         */
        PCD(".pcd"),

        /**
         * LAS.
         */
        LAS(".las"),

        /**
         * E57.
         */
        E57(".e57"),

        /**
         * PLY of Gaussian splats.
         */
        SPLAT_PLY(".ply"),

        /**
         * Splat.
         */
        SPLAT(".splat"),

        /**
         * SPZ.
         */
        SPZ(".spz"),

        /**
         * COLMAP model, which is a folder.
         */
        COLMAP(""),

        /**
         * Binary version 2.
         */
        BINARY_V2(".bin"),

        /**
         * JSON version 1.
         */
        JSON_V1(".json");

        /**
         * Extension of the output.
         */
        private final String extension;

        /**
         * Constructor.
         *
         * @param extension extension of the output.
         */
        Output(final String extension) {
            this.extension = extension;
        }

        /**
         * Indicates whether the output holds Gaussian splats.
         *
         * @return true for the splat formats.
         */
        private boolean isSplat() {
            return this == SPLAT_PLY || this == SPLAT || this == SPZ;
        }

        /**
         * Opens the stream of the writers that write into one.
         *
         * @param file output.
         * @return stream, or null.
         * @throws Exception if the file cannot be opened.
         */
        private FileOutputStream open(final File file) throws Exception {
            return this == JSON_V1 ? new FileOutputStream(file) : null;
        }

        /**
         * Creates the writer.
         *
         * @param reader reader of the source.
         * @param file   output.
         * @param stream stream of the output, only for JSON.
         * @return the writer.
         * @throws Exception if the writer cannot be configured.
         */
        private GeometryWriter create(final GeometryReader reader, final File file, final FileOutputStream stream)
                throws Exception {
            return switch (this) {
                case STL -> new STLWriter(reader, file);
                case OBJ -> new OBJWriter(reader, file);
                case PLY, SPLAT_PLY -> new PLYWriter(reader, file);
                case OFF -> new OFFWriter(reader, file);
                case VTK -> new VTKWriter(reader, file);
                case THREE_MF -> new ThreeMFWriter(reader, file);
                case USD -> {
                    final var writer = new USDZWriter(reader, file);
                    // binary layers cannot be read back
                    writer.setLayerEncoding(USDLayerEncoding.USDA);
                    yield writer;
                }
                case XYZ_POINTS -> new XYZWriter(reader, file);
                case PCD -> new PCDWriter(reader, file);
                case LAS -> new LASWriter(reader, file);
                case E57 -> new E57Writer(reader, file);
                case SPLAT -> new SPLATWriter(reader, file);
                case SPZ -> new SPZWriter(reader, file);
                case COLMAP -> new COLMAPWriter((SfMReader) reader, file);
                case BINARY_V2 -> {
                    final var writer = new BinaryWriter(reader, file);
                    writer.setVersion((byte) 2);
                    yield writer;
                }
                case JSON_V1 -> {
                    final var writer = new JsonWriter(reader, stream);
                    writer.setVersion(1);
                    yield writer;
                }
            };
        }

        /**
         * Reads the vertices of an output.
         *
         * @param file output.
         * @return vertices.
         * @throws Exception if the output cannot be read.
         */
        private List<float[]> read(final File file) throws Exception {
            try (final var reader = this == COLMAP ? new COLMAPReader(file) : GeometryReader.create(file)) {
                return vertices(reader);
            }
        }
    }
}
