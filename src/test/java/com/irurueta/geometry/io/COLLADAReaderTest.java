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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link COLLADAReader}.
 */
class COLLADAReaderTest {

    /**
     * Tolerance used to compare floats.
     */
    private static final double ABSOLUTE_ERROR = 1e-9;

    /**
     * Number of indices of a triangle.
     */
    private static final int CORNERS = 3;

    /**
     * Number of triangles of the committed samples.
     */
    private static final int SAMPLE_TRIANGLES = 12;

    /**
     * Maximum number of vertices of a chunk used to split chunks.
     */
    private static final int SMALL_CHUNK = 3;

    /**
     * Meters in a centimeter.
     */
    private static final double CENTIMETER = 0.01;

    /**
     * Meters in an inch.
     */
    private static final double INCH = 0.0254;

    /**
     * Meters per unit declared by the generated document.
     */
    private static final double GENERATED_UNIT = 0.5;

    /**
     * Texture file names of the sample with textures.
     */
    private static final List<String> SAMPLE_TEXTURES = List.of("top.tga", "bottom.tga", "updown.tga");

    /**
     * Texture file name of the generated document.
     */
    private static final String TEXTURE = "wood.png";

    /**
     * Minimal PNG image (a signature and an empty header), enough to be recognised by its signature.
     */
    private static final byte[] PNG_IMAGE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 0};

    /**
     * Document with a square made of two triangles, in meters 0.5 and with Z up.
     */
    private static final String SQUARE = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<COLLADA xmlns=\"http://www.collada.org/2005/11/COLLADASchema\" version=\"1.4.1\">"
            + "<asset><unit name=\"half\" meter=\"0.5\"/><up_axis>Z_UP</up_axis></asset>"
            + "<library_images><image id=\"img\"><init_from>wood.png</init_from></image></library_images>"
            + "<library_effects><effect id=\"fx\"><profile_COMMON><newparam sid=\"s\"><sampler2D>"
            + "<instance_image url=\"#img\"/></sampler2D></newparam><technique sid=\"t\"><lambert><diffuse>"
            + "<texture texture=\"s\" texcoord=\"UV\"/></diffuse></lambert></technique></profile_COMMON>"
            + "</effect></library_effects><library_materials><material id=\"mat\"><instance_effect url=\"#fx\"/>"
            + "</material></library_materials>"
            + "<library_geometries><geometry id=\"g\" name=\"Square\"><mesh><source id=\"pos\">"
            + "<float_array id=\"pos-array\" count=\"12\">0 0 0 1 0 0 1 1 0 0 1 0</float_array>"
            + "<technique_common><accessor source=\"#pos-array\" count=\"4\" stride=\"3\">"
            + "<param name=\"X\" type=\"float\"/><param name=\"Y\" type=\"float\"/><param name=\"Z\" type=\"float\"/>"
            + "</accessor></technique_common></source><source id=\"uv\">"
            + "<float_array id=\"uv-array\" count=\"8\">0 0 1 0 1 1 0 1</float_array>"
            + "<technique_common><accessor source=\"#uv-array\" count=\"4\" stride=\"2\">"
            + "<param name=\"S\" type=\"float\"/><param name=\"T\" type=\"float\"/>"
            + "</accessor></technique_common></source><vertices id=\"vtx\"><input semantic=\"POSITION\" "
            + "source=\"#pos\"/></vertices><triangles count=\"2\" material=\"m\">"
            + "<input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
            + "<input semantic=\"TEXCOORD\" source=\"#uv\" offset=\"0\" set=\"0\"/>"
            + "<p>0 1 2 0 2 3</p></triangles></mesh>"
            + "</geometry></library_geometries><library_visual_scenes><visual_scene id=\"vs\">"
            + "<node id=\"n\" name=\"N\"><instance_geometry url=\"#g\"><bind_material><technique_common>"
            + "<instance_material symbol=\"m\" target=\"#mat\"/></technique_common></bind_material>"
            + "</instance_geometry></node></visual_scene></library_visual_scenes>"
            + "<scene><instance_visual_scene url=\"#vs\"/></scene></COLLADA>";

    /**
     * Animated file with nested, instanced, look at, mirrored, skewed and controller nodes.
     */
    private static final String HIERARCHY_FILE = "collada/authored-animated-hierarchy.dae";

    /**
     * File with an animated node for each kind of target and interpolation.
     */
    private static final String TARGETS_FILE = "collada/authored-animation-targets.dae";

    /**
     * File with two clips.
     */
    private static final String CLIPS_FILE = "collada/authored-animation-clips.dae";

    /**
     * File with an animated material.
     */
    private static final String MATERIAL_FILE = "collada/authored-animated-material.dae";

    /**
     * File of version 1.5 with cameras under animated look at elements.
     */
    private static final String CAMERAS_FILE = "collada/authored-animated-cameras.dae";

    /**
     * Animated scene in centimeters with Z up.
     */
    private static final String SCENE_COLLADA_FILE = "collada/authored-animated-scene.dae";

    /**
     * The same animated scene as glTF, in meters with Y up.
     */
    private static final String SCENE_GLTF_FILE = "collada/authored-animated-scene.gltf";

    /**
     * Relative tolerance of positions, with respect to the size of the model.
     */
    private static final double POSITION_TOLERANCE = 1e-5;

    /**
     * Tolerance of values computed in floats.
     */
    private static final double FLOAT_TOLERANCE = 1e-4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Times of the keyframes of the file of targets.
     */
    private static final double[] KEY_TIMES = {1.0, 3.0, 5.0};

    /**
     * Values of the keyframes of the file of targets.
     */
    private static final double[] KEY_VALUES = {10.0, 40.0, 20.0};

    /**
     * First control value of each Bezier segment.
     */
    private static final double[] FIRST_CONTROLS = {35.0, 70.0};

    /**
     * Second control value of each Bezier segment.
     */
    private static final double[] SECOND_CONTROLS = {15.0, 0.0};

    /**
     * Derivative over each Hermite segment at its start.
     */
    private static final double[] START_TANGENTS = {60.0, 15.0};

    /**
     * Derivative over each Hermite segment at its end.
     */
    private static final double[] END_TANGENTS = {-30.0, 90.0};

    /**
     * Times at which targets are sampled: before, at, between and after the keyframes.
     */
    private static final double[] TARGET_TIMES = {0.0, 1.0, 1.5, 2.0, 3.0, 4.5, 5.0, 6.0};

    /**
     * Times at which the COLLADA and glTF scenes are compared.
     */
    private static final double[] SCENE_TIMES = {0.0, 0.25, 0.5, 1.0, 1.3, 2.0, 3.0};

    /**
     * Unsupported number of joints for the default number of influences.
     */
    private static final int TOO_FEW_JOINTS = 11;

    /**
     * Duration of the first clip.
     */
    private static final double WALK_DURATION = 1.0;

    /**
     * Duration of the second clip.
     */
    private static final double RUN_DURATION = 1.5;

    /**
     * Duration of the animation of the file of clips without them.
     */
    private static final double WHOLE_DURATION = 4.0;

    /**
     * Translation at the start of the first clip.
     */
    private static final double WALK_START = 10.0;

    /**
     * Translation at the end of the first clip.
     */
    private static final double WALK_END = 20.0;

    /**
     * Translation at the start of the second clip.
     */
    private static final double RUN_START = 25.0;

    /**
     * Translation at the end of the second clip.
     */
    private static final double RUN_END = 40.0;

    /**
     * Time in the middle of the animations of materials.
     */
    private static final double HALF_TIME = 0.5;

    /**
     * Time of the end of the animations of materials, or of the middle of those of cameras.
     */
    private static final double END_TIME = 1.0;

    /**
     * Ambient color in the middle of the animation.
     */
    private static final float[] MIDDLE_AMBIENT = {0.5f, 0.25f, 0.125f};

    /**
     * Diffuse color in the middle of the animation.
     */
    private static final float[] MIDDLE_DIFFUSE = {0.8f, 0.6f, 0.4f};

    /**
     * Specular color in the middle of the animation.
     */
    private static final float[] MIDDLE_SPECULAR = {0.25f, 0.25f, 0.25f};

    /**
     * Emissive color in the middle of the animation.
     */
    private static final float[] MIDDLE_EMISSION = {0.1f, 0.2f, 0.5f};

    /**
     * Opacity in the middle of the animation.
     */
    private static final float[] MIDDLE_OPACITY = {0.5f};

    /**
     * Ambient color at the end of the animation.
     */
    private static final float[] END_AMBIENT = {1.0f, 0.5f, 0.25f};

    /**
     * Diffuse color at the end of the animation.
     */
    private static final float[] END_DIFFUSE = {0.8f, 1.0f, 0.4f};

    /**
     * Specular color at the end of the animation.
     */
    private static final float[] END_SPECULAR = {0.0f, 0.0f, 0.0f};

    /**
     * Emissive color at the end of the animation.
     */
    private static final float[] END_EMISSION = {0.1f, 0.2f, 1.0f};

    /**
     * Opacity at the end of the animation.
     */
    private static final float[] END_OPACITY = {0.0f};

    /**
     * Position of the perspective camera in the middle of the animation.
     */
    private static final double[] PERSPECTIVE_EYE = {3.0, 0.0, 10.0};

    /**
     * Point that the perspective camera looks at in the middle.
     */
    private static final double[] PERSPECTIVE_INTEREST = {0.0, 1.0, 0.0};

    /**
     * Position of the orthographic camera in the middle of the animation.
     */
    private static final double[] ORTHOGRAPHIC_EYE = {7.0, 0.0, 0.0};

    /**
     * Point that the orthographic camera looks at.
     */
    private static final double[] ORTHOGRAPHIC_INTEREST = {0.0, 0.0, 0.0};

    /**
     * Horizontal field of view in degrees in the middle.
     */
    private static final double MIDDLE_HORIZONTAL_FIELD_OF_VIEW = 80.0;

    /**
     * Half width of the orthographic camera in the middle.
     */
    private static final double MIDDLE_HALF_WIDTH = 6.0;

    /**
     * Half height of the orthographic camera.
     */
    private static final double HALF_HEIGHT = 3.0;

    /**
     * Channels of the second animation of the file with a hierarchy.
     */
    private static final int SHARED_CHANNELS = 6;

    /**
     * Y translation of the matrix with an animated element.
     */
    private static final double ELEMENT_Y = 8.0;

    /**
     * Z translation of the matrix with an animated element.
     */
    private static final double ELEMENT_Z = 9.0;

    /**
     * Skinned file whose joints are found by their scoped identifier.
     */
    private static final String SKINNED_SID_FILE = "collada/authored-skinned-sid.dae";

    /**
     * Skinned file whose joints are found by their identifier.
     */
    private static final String SKINNED_ID_FILE = "collada/authored-skinned-id.dae";

    /**
     * File with a morph of each method.
     */
    private static final String MORPHED_FILE = "collada/authored-morphed.dae";

    /**
     * File with a skin of a morph.
     */
    private static final String SKINNED_MORPHED_FILE = "collada/authored-skinned-morphed.dae";

    /**
     * Skinned file in centimeters with Z up.
     */
    private static final String SKELETON_COLLADA_FILE = "collada/authored-skeleton.dae";

    /**
     * The same skinned scene as glTF, in meters with Y up.
     */
    private static final String SKELETON_GLTF_FILE = "collada/authored-skeleton.gltf";

    /**
     * Times at which the skinned strip is sampled: at its three keyframes and between them.
     */
    private static final double[] SKIN_TIMES = {0.0, 0.5, 1.0, 1.5, 2.0};

    /**
     * Angle in degrees of the tip joint of the strip at each of the times.
     */
    private static final double[] SKIN_ANGLES = {0.0, 45.0, 90.0, 0.0, -90.0};

    /**
     * First influences of the skinned strip, as they are in its file.
     */
    private static final String FIRST_INFLUENCES = "<v>0 0 0 0";

    /**
     * First influences of the skinned strip with its first position bound to the bind shape.
     */
    private static final String BIND_SHAPE_INFLUENCES = "<v>-1 0 0 0";

    /**
     * End of the library of geometries of a document.
     */
    private static final String END_OF_GEOMETRIES = "</library_geometries>";

    /**
     * Geometry without primitives whose positions have two values each, so they cannot be read as positions.
     */
    private static final String FLAT_GEOMETRY = "<geometry id=\"flat\"><mesh><source id=\"flat-positions\">"
            + "<float_array id=\"flat-array\" count=\"4\">0 0 1 1</float_array><technique_common>"
            + "<accessor source=\"#flat-array\" count=\"2\" stride=\"2\"><param type=\"float\"/>"
            + "<param type=\"float\"/></accessor></technique_common></source><vertices id=\"flat-vertices\">"
            + "<input semantic=\"POSITION\" source=\"#flat-positions\"/></vertices></mesh></geometry>";

    /**
     * Number of positions of the skinned strip.
     */
    private static final int STRIP_VERTICES = 6;

    /**
     * Times at which the morphs are sampled.
     */
    private static final double[] MORPH_TIMES = {0.0, 0.5, 1.0, 2.0, 2.5, 3.0};

    /**
     * Rest weights of the first and second target of the morphs.
     */
    private static final double[] REST_WEIGHTS = {0.25, 0.5};

    /**
     * Rest weight of the target of the skinned morph.
     */
    private static final double SKINNED_MORPH_REST_WEIGHT = 0.5;

    /**
     * Times at which the skeleton is compared with its glTF file.
     */
    private static final double[] SKELETON_TIMES = {0.0, 0.25, 0.5, 1.0, 1.5, 2.0, 3.0};

    /**
     * Position of the last vertex of the skeleton, in glTF coordinates, one second after the start.
     */
    private static final float[] SKELETON_TIP_AT_ONE = {-0.5f, 2.0f, 0.45f};

    /**
     * Columns of the generated grid.
     */
    private static final int GRID_COLUMNS = 200;

    /**
     * Rows of the generated grid, which with the columns gives more than 65535 vertices.
     */
    private static final int GRID_ROWS = 400;

    /**
     * Number of joints of the generated grid.
     */
    private static final int GRID_JOINTS = 40;

    /**
     * Distance between rows and between columns of the generated grid.
     */
    private static final double GRID_SPACING = 0.01;

    /**
     * Translation along X of the joint {@code j} of the grid at the end, divided by {@code j}.
     */
    private static final double GRID_JOINT_STEP = 0.1;

    /**
     * Weights in the file of the 6 joints of each vertex of the grid.
     */
    private static final double[] GRID_WEIGHTS = {0.05, 0.1, 0.35, 0.3, 0.15, 0.05};

    /**
     * Mean position, after the first joint of a vertex, of the 6 weights of the grid.
     */
    private static final double SIX_WEIGHTS_MEAN = 2.55;

    /**
     * The same mean when only the 4 largest weights are kept and normalised.
     */
    private static final double FOUR_WEIGHTS_MEAN = 2.3 / 0.9;

    /**
     * Limit of joints of the chunks of the grid.
     */
    private static final int GRID_JOINT_LIMIT = 20;

    /**
     * Times at which the grid is sampled.
     */
    private static final double[] GRID_TIMES = {0.0, 0.35, 1.0};

    /**
     * Tolerance of the sum of the weights of a vertex.
     */
    private static final double WEIGHT_SUM_TOLERANCE = 1e-6;

    /**
     * Translation along X of the node of the instances of the skinned strips.
     */
    private static final float STRIP_NODE_X = 5.0f;

    /**
     * Translation of the nodes of the morphs, along X the first one and along Y the second one.
     */
    private static final float SQUARE_NODE_OFFSET = 10.0f;

    /**
     * Translation along X of the node of the instance of the skeleton.
     */
    private static final float SKELETON_NODE_X = 7.0f;

    /**
     * Temporary folder.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that the default constructor makes a reader that is not ready.
     */
    @Test
    void constructor_whenDefault_isNotReady() {
        final var reader = new COLLADAReader();

        assertFalse(reader.isReady());
        assertFalse(reader.hasFile());
        assertEquals(GeometryFormat.COLLADA, reader.getGeometryFormat());
        assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());
        assertTrue(reader.getTextureMaterials().isEmpty());
        assertEquals(1.0, reader.getMetersPerUnit(), 0.0);
        assertEquals(COLLADAUpAxis.Y, reader.getUpAxis());
    }

    /**
     * Checks that every constructor stores its arguments.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenArguments_storesThem() throws IOException {
        final var f = write("square.dae", SQUARE);
        final var listener = mock(GeometryReaderListener.class);

        try (final var a = new COLLADAReader(SMALL_CHUNK);
             final var b = new COLLADAReader(f);
             final var c = new COLLADAReader(f, SMALL_CHUNK);
             final var d = new COLLADAReader(listener);
             final var e = new COLLADAReader(listener, SMALL_CHUNK);
             final var g = new COLLADAReader(f, listener);
             final var h = new COLLADAReader(f, listener, SMALL_CHUNK)) {
            assertEquals(SMALL_CHUNK, a.getMaxVerticesInChunk());
            assertFalse(a.isReady());
            assertTrue(b.isReady());
            assertEquals(SMALL_CHUNK, c.getMaxVerticesInChunk());
            assertTrue(c.isReady());
            assertSame(listener, d.getListener());
            assertEquals(SMALL_CHUNK, e.getMaxVerticesInChunk());
            assertSame(listener, e.getListener());
            assertTrue(g.isReady());
            assertSame(listener, g.getListener());
            assertEquals(SMALL_CHUNK, h.getMaxVerticesInChunk());
            assertSame(listener, h.getListener());
        }
    }

    /**
     * Checks that a non positive maximum number of vertices is rejected.
     */
    @Test
    void constructor_whenInvalidMaxVertices_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new COLLADAReader(0));
    }

    /**
     * Checks that a COLLADA file is valid and can be read after being validated.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenColladaFile_returnsTrueAndKeepsFileReadable() throws Exception {
        final var f = write("square.dae", SQUARE);

        try (final var reader = new COLLADAReader(f)) {
            assertTrue(reader.isValidFile());
            assertTrue(reader.isValidFile());
            assertEquals(2, countTriangles(readAll(reader)));
        }
    }

    /**
     * Checks that files that are not COLLADA documents are not valid.
     *
     * @param name    name of the case.
     * @param content content of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidFiles")
    void isValidFile_whenNotCollada_returnsFalse(final String name, final String content) throws Exception {
        final var f = write("invalid.dae", content);

        try (final var reader = new COLLADAReader(f)) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that validating without a file fails.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var reader = new COLLADAReader();

        assertThrows(IOException.class, reader::isValidFile);
    }

    /**
     * Checks that reading without a file fails.
     */
    @Test
    void read_whenNoFile_throwsNotReadyException() {
        final var reader = new COLLADAReader();

        assertThrows(NotReadyException.class, reader::read);
    }

    /**
     * Checks that units, up axis, names and texture materials are exposed once read, and that the coordinates are
     * returned as stored.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenDocumentWithAsset_exposesUnitsUpAxisAndTextures() throws Exception {
        final var f = write("square.dae", SQUARE);

        try (final var reader = new COLLADAReader(f)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertEquals("N", chunks.getFirst().getName());
            assertEquals(2 * CORNERS, chunks.getFirst().getIndicesData().length);
            assertEquals(4 * CORNERS, chunks.getFirst().getVerticesCoordinatesData().length);
            assertEquals(GENERATED_UNIT, reader.getMetersPerUnit(), ABSOLUTE_ERROR);
            assertEquals(COLLADAUpAxis.Z, reader.getUpAxis());
            assertEquals(1, reader.getTextureMaterials().size());
            assertEquals(TEXTURE,
                    reader.getTextureMaterials().getFirst().getDiffuseTextureMap().getFileName());
        }
    }

    /**
     * Checks that a small maximum number of vertices splits the chunks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenSmallChunk_splitsChunks() throws Exception {
        final var f = write("square.dae", SQUARE);

        try (final var reader = new COLLADAReader(f, SMALL_CHUNK)) {
            final var chunks = readAll(reader);

            assertTrue(chunks.size() > 1);
            assertEquals(2, countTriangles(chunks));
        }
    }

    /**
     * Checks that progress is notified and the iteration finishes.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenListener_notifiesProgress() throws Exception {
        final var f = write("square.dae", SQUARE);
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new COLLADAReader(f, listener)) {
            readAll(reader);

            verify(listener).onReadStart(reader);
            verify(listener, atLeastOnce()).onReadProgressChange(eq(reader), anyFloat());
            verify(listener).onReadEnd(reader);
        }
    }

    /**
     * Checks that asking for a chunk after the last one fails.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException() throws Exception {
        final var f = write("square.dae", SQUARE);

        try (final var reader = new COLLADAReader(f)) {
            final var iterator = reader.read();
            iterator.next();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
        }
    }

    /**
     * Checks that a malformed document is a {@link GeometryDataException} and leaves the reader usable.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenMalformedDocument_throwsGeometryDataException() throws Exception {
        final var f = write("bad.dae", "<COLLADA><library_geometries><geometry id=\"g\"><mesh>");

        try (final var reader = new COLLADAReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that the units and up axis of a new read do not keep those of a previous one.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenDocumentWithoutAsset_returnsDefaults() throws Exception {
        final var f = write("square.dae", SQUARE.replaceAll("<asset>.*</asset>", ""));

        try (final var reader = new COLLADAReader(f)) {
            readAll(reader);

            assertEquals(1.0, reader.getMetersPerUnit(), 0.0);
            assertEquals(COLLADAUpAxis.Y, reader.getUpAxis());
        }
    }

    /**
     * Checks that the committed samples have the triangle counts of MeshLab, their units, up axis and the
     * texture file names of {@code scientific-samples.md}.
     *
     * @param fileName name of the sample.
     * @param unit     meters per unit.
     * @param upAxis   up axis.
     * @param textures texture file names.
     * @throws Exception if something fails.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("samples")
    void read_whenSample_matchesMeshLab(final String fileName, final double unit, final COLLADAUpAxis upAxis,
                                        final List<String> textures) throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(fileName))) {
            assertTrue(reader.isValidFile());
            final var chunks = readAll(reader);

            assertEquals(SAMPLE_TRIANGLES, countTriangles(chunks));
            assertEquals(unit, reader.getMetersPerUnit(), ABSOLUTE_ERROR);
            assertEquals(upAxis, reader.getUpAxis());
            final var names = reader.getTextureMaterials().stream()
                    .map(m -> m.getDiffuseTextureMap().getFileName()).toList();
            for (final var texture : textures) {
                assertTrue(names.stream().anyMatch(n -> n.endsWith(texture)), texture);
            }
            assertEquals(textures.isEmpty(), names.isEmpty());
        }
    }

    /**
     * Checks that a texture of a COLLADA file reaches the glTF file written from it. glTF only holds PNG and JPEG
     * images, so the textured sample (TGA) is not used.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTexturedDocumentToGltf_declaresTextureFileName() throws Exception {
        final var source = write("square.dae", SQUARE);
        final var sourceFolder = Files.createDirectory(tempDir.resolve("images"));
        Files.write(sourceFolder.resolve(TEXTURE), PNG_IMAGE);
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> new File(sourceFolder.toFile(),
                new File(invocation.<String>getArgument(1)).getName()))
                .when(listener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return new File(sourceFolder.toFile(), new File(texture.getFileName()).getName());
        }).when(listener).onValidateTexture(any(), any());
        final var gltf = tempDir.resolve("out.gltf").toFile();

        try (final var reader = new COLLADAReader(source)) {
            new GLTFWriter(reader, gltf, listener).write();
        }

        final var json = Files.readString(gltf.toPath(), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"images\""));
        assertTrue(json.contains(TEXTURE));
    }

    /**
     * Checks that a static reading does not depend on the animations, clips and cameras of the file.
     *
     * @param fileName name of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {HIERARCHY_FILE, "collada/assimp-cube_triangulate.dae",
            "collada/assimp-kwxport_test_vcolors.dae"})
    void read_whenAnimationsAreRemoved_givesTheSameStaticChunks(final String fileName) throws Exception {
        final var file = TestFiles.get(fileName);
        final var stripped = write("stripped.dae", Files.readString(file.toPath(), StandardCharsets.UTF_8)
                .replaceAll("(?s)<library_(animations|animation_clips|cameras)>.*?</library_\\1>", "")
                .replaceAll("<instance_camera [^>]*/>", ""));

        try (final var reader = new COLLADAReader(file);
             final var other = new COLLADAReader(stripped)) {
            final var chunks = readAll(reader);
            final var expected = readAll(other);

            assertNull(reader.getScene());
            assertEquals(expected.size(), chunks.size());
            for (var i = 0; i < chunks.size(); i++) {
                final var chunk = chunks.get(i);
                assertNull(chunk.getNode());
                assertNull(chunk.getTransform());
                assertEquals(expected.get(i).getName(), chunk.getName());
                assertArrayEquals(expected.get(i).getVerticesCoordinatesData(),
                        chunk.getVerticesCoordinatesData());
                assertArrayEquals(expected.get(i).getNormalsData(), chunk.getNormalsData());
                assertArrayEquals(expected.get(i).getIndicesData(), chunk.getIndicesData());
            }
        }
    }

    /**
     * Checks that an animated reading in the rest pose gives the positions of a static one.
     *
     * @param fileName name of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {HIERARCHY_FILE, "collada/assimp-cube_triangulate.dae",
            "collada/assimp-kwxport_test_vcolors.dae"})
    void read_whenAnimatedInRestPose_givesTheStaticPositions(final String fileName) throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(fileName));
             final var animated = new COLLADAReader(TestFiles.get(fileName))) {
            animated.setAnimationEnabled(true);
            final var expected = readAll(reader);
            final var chunks = readAll(animated);
            final var pose = new ScenePose(animated.getScene());

            assertEquals(expected.size(), chunks.size());
            final var tolerance = POSITION_TOLERANCE * sizeOf(expected);
            for (var i = 0; i < chunks.size(); i++) {
                final var chunk = chunks.get(i);
                assertNotNull(chunk.getNode());
                assertEquals(expected.get(i).getName(), chunk.getName());
                assertEquals(expected.get(i).getIndicesData().length, chunk.getIndicesData().length);
                assertPositions(expected.get(i).getVerticesCoordinatesData(), positionsOf(pose, chunk), tolerance);
            }
        }
    }

    /**
     * Checks that the hierarchy has a node for each visit, with the copies of the instanced nodes and their cameras.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenAnimatedHierarchy_givesNodesAnimationsAndCameras() throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(HIERARCHY_FILE))) {
            reader.setAnimationEnabled(true);
            readAll(reader);
            final var scene = reader.getScene();

            assertEquals(2, scene.getNodes().stream().filter(n -> "Shared".equals(n.getName())).count());
            assertEquals(2, scene.getNodes().stream().filter(n -> "leaf".equals(n.getName())).count());
            assertEquals(1, scene.getCameras().size());
            assertEquals(2, scene.getAnimations().size());
            assertEquals("c", scene.getAnimations().getFirst().getName());
            // the animation of the shared node has a channel for each copy
            assertEquals(SHARED_CHANNELS, scene.getAnimations().get(1).getChannels().size());
        }
    }

    /**
     * Checks each kind of target with each interpolation at, between and outside keyframes.
     *
     * @param kind          kind of target.
     * @param interpolation interpolation.
     * @throws Exception if something fails.
     */
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("targets")
    void sample_whenTargetAndInterpolation_givesExpectedMatrix(final String kind, final String interpolation)
            throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(TARGETS_FILE))) {
            reader.setAnimationEnabled(true);
            readAll(reader);
            final var scene = reader.getScene();
            final var name = kind + "-" + interpolation.toLowerCase(Locale.ROOT);
            final var node = scene.getNodes().stream().filter(n -> name.equals(n.getName())).findFirst()
                    .orElseThrow().getIndex();
            final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
            final var pose = new ScenePose(scene);
            final var matrix = new float[MATRIX_VALUES];

            for (final var time : TARGET_TIMES) {
                sampler.sample(time, pose);
                pose.getGlobalMatrix(node, matrix, 0);

                final var expected = expectedMatrix(kind, curve(interpolation, time));
                for (var i = 0; i < MATRIX_VALUES; i++) {
                    assertEquals(expected[i], matrix[i], FLOAT_TOLERANCE, "time " + time + " value " + i);
                }
            }
        }
    }

    /**
     * Checks that each clip gives an animation with its duration, whose times start at 0.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenTwoClips_givesTwoAnimations() throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(CLIPS_FILE))) {
            reader.setAnimationEnabled(true);
            readAll(reader);
            final var scene = reader.getScene();

            assertEquals(2, scene.getAnimations().size());
            final var walk = scene.getAnimations().get(0);
            final var run = scene.getAnimations().get(1);
            assertEquals("walk", walk.getName());
            assertEquals("run", run.getName());
            assertEquals(WALK_DURATION, walk.getDuration(), ABSOLUTE_ERROR);
            assertEquals(RUN_DURATION, run.getDuration(), ABSOLUTE_ERROR);
            assertEquals(WALK_START, translationX(scene, walk, 0.0), FLOAT_TOLERANCE);
            assertEquals(WALK_END, translationX(scene, walk, walk.getDuration()), FLOAT_TOLERANCE);
            assertEquals(RUN_START, translationX(scene, run, 0.0), FLOAT_TOLERANCE);
            assertEquals(RUN_END, translationX(scene, run, run.getDuration()), FLOAT_TOLERANCE);
        }
    }

    /**
     * Checks that a file without clips gives a single animation.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenNoClips_givesOneAnimation() throws Exception {
        final var file = write("noclips.dae", Files.readString(TestFiles.get(CLIPS_FILE).toPath())
                .replaceAll("(?s)<library_animation_clips>.*</library_animation_clips>", ""));

        try (final var reader = new COLLADAReader(file)) {
            reader.setAnimationEnabled(true);
            readAll(reader);
            final var scene = reader.getScene();

            assertEquals(1, scene.getAnimations().size());
            final var animation = scene.getAnimations().getFirst();
            assertNull(animation.getName());
            assertEquals(WHOLE_DURATION, animation.getDuration(), ABSOLUTE_ERROR);
            assertEquals(RUN_END, translationX(scene, animation, animation.getDuration()), FLOAT_TOLERANCE);
        }
    }

    /**
     * Checks that the colors and the opacity of a material are animated, and that the material of the chunks does not
     * change.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenAnimatedMaterial_samplesColorsAndKeepsMaterial() throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(MATERIAL_FILE));
             final var animated = new COLLADAReader(TestFiles.get(MATERIAL_FILE))) {
            animated.setAnimationEnabled(true);
            final var expected = readAll(reader).getFirst().getMaterial();
            final var material = readAll(animated).getFirst().getMaterial();
            final var scene = animated.getScene();

            assertSameMaterial(expected, material);
            assertEquals(0, scene.getMaterialIndex(material));
            final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
            final var pose = new ScenePose(scene);
            sampler.sample(HALF_TIME, pose);
            assertColor(pose, AnimationChannel.Property.AMBIENT_COLOR, MIDDLE_AMBIENT);
            assertColor(pose, AnimationChannel.Property.DIFFUSE_COLOR, MIDDLE_DIFFUSE);
            assertColor(pose, AnimationChannel.Property.SPECULAR_COLOR, MIDDLE_SPECULAR);
            assertColor(pose, AnimationChannel.Property.EMISSIVE_COLOR, MIDDLE_EMISSION);
            assertColor(pose, AnimationChannel.Property.OPACITY, MIDDLE_OPACITY);
            sampler.sample(END_TIME, pose);
            assertColor(pose, AnimationChannel.Property.AMBIENT_COLOR, END_AMBIENT);
            assertColor(pose, AnimationChannel.Property.DIFFUSE_COLOR, END_DIFFUSE);
            assertColor(pose, AnimationChannel.Property.SPECULAR_COLOR, END_SPECULAR);
            assertColor(pose, AnimationChannel.Property.EMISSIVE_COLOR, END_EMISSION);
            assertColor(pose, AnimationChannel.Property.OPACITY, END_OPACITY);
            assertSameMaterial(expected, material);
        }
    }

    /**
     * Checks that a COLLADA scene in centimeters with Z up and the same scene in glTF evaluate to the same positions.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenSameSceneAsGltf_evaluatesToSamePositions() throws Exception {
        try (final var collada = new COLLADAReader(TestFiles.get(SCENE_COLLADA_FILE));
             final var gltf = new GLTFReader(TestFiles.get(SCENE_GLTF_FILE))) {
            collada.setAnimationEnabled(true);
            gltf.setAnimationEnabled(true);
            final var chunks = readAll(collada);
            final var expected = new ArrayList<DataChunk>();
            final var iterator = gltf.read();
            while (iterator.hasNext()) {
                expected.add(iterator.next());
            }
            assertEquals(COLLADAUpAxis.Z, collada.getUpAxis());
            final var unit = (float) collada.getMetersPerUnit();
            final var sampler = new AnimationSampler(collada.getScene(),
                    collada.getScene().getAnimations().getFirst());
            final var gltfSampler = new AnimationSampler(gltf.getScene(),
                    gltf.getScene().getAnimations().getFirst());
            final var pose = new ScenePose(collada.getScene());
            final var gltfPose = new ScenePose(gltf.getScene());

            assertEquals(2, chunks.size());
            assertEquals(expected.size(), chunks.size());
            for (final var time : SCENE_TIMES) {
                sampler.sample(time, pose);
                gltfSampler.sample(time, gltfPose);
                for (var i = 0; i < chunks.size(); i++) {
                    final var positions = positionsOf(pose, chunks.get(i));
                    for (var j = 0; j < positions.length; j += CORNERS) {
                        final var y = positions[j + 1];
                        positions[j] *= unit;
                        positions[j + 1] = positions[j + 2] * unit;
                        positions[j + 2] = -y * unit;
                    }
                    // the order of the vertices of the chunks differs, so corners of triangles are compared
                    assertPositions(cornersOf(expected.get(i), positionsOf(gltfPose, expected.get(i))),
                            cornersOf(chunks.get(i), positions), FLOAT_TOLERANCE);
                }
            }
        }
    }

    /**
     * Checks that an unsupported interpolation fails with its name, and leaves no scene nor lock.
     *
     * @param interpolation unsupported interpolation.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"BSPLINE", "CARDINAL"})
    void read_whenUnsupportedInterpolation_throwsGeometryDataException(final String interpolation)
            throws Exception {
        final var content = Files.readString(TestFiles.get(CLIPS_FILE).toPath());
        final var file = write("unsupported.dae", content.replace("LINEAR", interpolation));

        try (final var reader = new COLLADAReader(TestFiles.get(CLIPS_FILE))) {
            reader.setAnimationEnabled(true);
            readAll(reader);
            reader.setFile(file);

            final var error = assertThrows(GeometryDataException.class, reader::read);

            assertTrue(error.getMessage().contains(interpolation), error.getMessage());
            assertNull(reader.getScene());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a static reading skips wrong animations and cameras without parsing them, which an animated one
     * rejects.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenWrongAnimationsAndStatic_skipsThem() throws Exception {
        final var file = write("wrong.dae", SQUARE.replace("<library_images>",
                "<library_animations><animation><source id=\"s\"><float_array count=\"x\">y</float_array></source>"
                        + "</animation></library_animations><library_animation_clips><animation_clip start=\"z\"/>"
                        + "</library_animation_clips><library_images>"));

        try (final var reader = new COLLADAReader(file)) {
            assertEquals(2, countTriangles(readAll(reader)));

            reader.setAnimationEnabled(true);
            assertThrows(GeometryDataException.class, reader::read);
            assertNull(reader.getScene());
        }
    }

    /**
     * Checks that cameras of both types follow their animated look at.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenCamerasUnderAnimatedLookAt_followTheTarget() throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(CAMERAS_FILE))) {
            reader.setAnimationEnabled(true);
            assertTrue(readAll(reader).isEmpty());
            final var scene = reader.getScene();

            assertEquals(2, scene.getCameras().size());
            final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
            final var pose = new ScenePose(scene);
            sampler.sample(END_TIME, pose);

            // the eye of the first camera goes from (0, 0, 10) to (6, 0, 10), and its interest to (0, 2, 0)
            assertLooksAt(pose, 0, PERSPECTIVE_EYE, PERSPECTIVE_INTEREST);
            // the X of the eye of the second one goes from 5 to 9
            assertLooksAt(pose, 1, ORTHOGRAPHIC_EYE, ORTHOGRAPHIC_INTEREST);
            assertTrue(scene.getCameras().getFirst().isHorizontal());
            assertEquals(Math.toRadians(MIDDLE_HORIZONTAL_FIELD_OF_VIEW), pose.getCameraParameter(0,
                    AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW), FLOAT_TOLERANCE);
            assertEquals(MIDDLE_HALF_WIDTH, pose.getCameraParameter(1, AnimationChannel.Property.HALF_WIDTH),
                    FLOAT_TOLERANCE);
            assertEquals(HALF_HEIGHT, pose.getCameraParameter(1, AnimationChannel.Property.HALF_HEIGHT),
                    FLOAT_TOLERANCE);
        }
    }

    /**
     * Checks that the scene is available after reading and closing, and that a later reading without animation
     * discards it.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getScene_whenReadAgainWithoutAnimation_isNull() throws Exception {
        final var reader = new COLLADAReader(TestFiles.get(CLIPS_FILE));
        assertFalse(reader.isAnimationEnabled());
        reader.setAnimationEnabled(true);
        assertTrue(reader.isAnimationEnabled());
        assertNull(reader.getScene());

        readAll(reader);
        assertNotNull(reader.getScene());
        reader.setAnimationEnabled(false);
        assertNull(reader.getScene());

        reader.setFile(TestFiles.get(CLIPS_FILE));
        final var chunks = readAll(reader);
        assertNull(reader.getScene());
        assertNull(chunks.getFirst().getNode());

        reader.setAnimationEnabled(true);
        reader.setFile(TestFiles.get(CLIPS_FILE));
        readAll(reader);
        reader.close();
        assertNotNull(reader.getScene());
    }

    /**
     * Checks that the settings cannot change while reading, and that there is a scene as soon as it starts.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setAnimationEnabled_whenReading_throwsLockedException() throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(CLIPS_FILE))) {
            reader.setAnimationEnabled(true);
            final var iterator = reader.read();

            assertNotNull(reader.getScene());
            assertThrows(LockedException.class, () -> reader.setAnimationEnabled(false));
            assertThrows(LockedException.class, () -> reader.setInfluencesPerVertex(1));
            assertThrows(LockedException.class, () -> reader.setMaxJointsInChunk(TOO_FEW_JOINTS));
            assertThrows(LockedException.class, reader::read);
            assertNotNull(reader.getScene());
            iterator.next();
        }
    }

    /**
     * Checks that the influences and the limit of joints are kept.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setMaxJointsInChunk_whenValid_isKept() throws LockedException {
        final var reader = new COLLADAReader();
        assertEquals(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX, reader.getInfluencesPerVertex());
        assertEquals(AnimatableReader.UNLIMITED_JOINTS, reader.getMaxJointsInChunk());

        reader.setInfluencesPerVertex(2);
        reader.setMaxJointsInChunk(TOO_FEW_JOINTS);

        assertEquals(2, reader.getInfluencesPerVertex());
        assertEquals(TOO_FEW_JOINTS, reader.getMaxJointsInChunk());
    }

    /**
     * Checks that wrong influences and limits of joints are rejected.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setInfluencesPerVertex_whenInvalid_throwsIllegalArgumentException() throws LockedException {
        final var reader = new COLLADAReader();

        assertThrows(IllegalArgumentException.class, () -> reader.setInfluencesPerVertex(0));
        assertThrows(IllegalArgumentException.class, () -> reader.setMaxJointsInChunk(TOO_FEW_JOINTS));
        reader.setMaxJointsInChunk(TOO_FEW_JOINTS + 1);
        assertThrows(IllegalArgumentException.class,
                () -> reader.setInfluencesPerVertex(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX + 1));
    }

    /**
     * Checks that the skinned strip is posed as computed by hand, with joints found by scoped identifier or by
     * identifier, and that the node of the instance does not move it.
     *
     * @param name  name of the file.
     * @param root  name of the root joint.
     * @param tip   name of the joint of the tip.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({SKINNED_SID_FILE + ",root,tip", SKINNED_ID_FILE + ",bone-root,bone-tip"})
    void read_whenSkinned_givesPositionsComputedByHand(final String name, final String root, final String tip)
            throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(name))) {
            reader.setAnimationEnabled(true);
            final var chunks = readAll(reader);
            final var scene = reader.getScene();
            assertEquals(1, chunks.size());
            final var chunk = chunks.getFirst();
            final var rest = chunk.getVerticesCoordinatesData();
            assertEquals(STRIP_VERTICES * CORNERS, rest.length);
            final var skin = chunk.getSkin();
            assertSame(scene.getSkins().getFirst(), skin);
            assertEquals(2, skin.getJointCount());
            assertEquals(root, scene.getNode(skin.getJoint(0)).getName());
            assertEquals(tip, scene.getNode(skin.getJoint(1)).getName());

            final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
            final var pose = new ScenePose(scene);
            final var skinner = new ChunkSkinner();
            final var positions = new float[rest.length];
            skinner.skin(chunk, pose, positions, 0, null, 0);
            assertPositions(rest, positions, FLOAT_TOLERANCE);
            for (var t = 0; t < SKIN_TIMES.length; t++) {
                sampler.sample(SKIN_TIMES[t], pose);
                skinner.skin(chunk, pose, positions, 0, null, 0);
                assertPositions(bentStrip(rest, Math.toRadians(SKIN_ANGLES[t]), 0.0), positions, FLOAT_TOLERANCE);
            }
        }
    }

    /**
     * Checks that both methods of morphs give the positions computed by hand with the rest weights and with weights
     * that are animated at different times.
     *
     * @param node  name of the node of the morph.
     * @param scale factor of the deltas of the first target with respect to the base position.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"normalized,1", "relative,2"})
    void read_whenMorphed_givesPositionsComputedByHand(final String node, final double scale) throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(MORPHED_FILE))) {
            reader.setAnimationEnabled(true);
            final var chunk = readAll(reader).stream().filter(c -> node.equals(c.getName())).findFirst()
                    .orElseThrow();
            final var scene = reader.getScene();
            final var rest = chunk.getVerticesCoordinatesData();
            assertEquals(2, chunk.getMorphTargets().size());
            assertNull(chunk.getMorphTargets().getFirst().getNormalDeltas());
            assertNull(chunk.getSkin());

            final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
            final var pose = new ScenePose(scene);
            final var morpher = new ChunkMorpher();
            final var positions = new float[rest.length];
            morpher.morph(chunk, pose, positions, 0, null, 0);
            assertPositions(morphedSquare(rest, scale, REST_WEIGHTS[0], REST_WEIGHTS[1]), positions,
                    FLOAT_TOLERANCE);
            for (final var time : MORPH_TIMES) {
                sampler.sample(time, pose);
                morpher.morph(chunk, pose, positions, 0, null, 0);
                final var first = Math.min(time / 2.0, 1.0);
                final var second = Math.max(0.0, Math.min(1.0, (3.0 - time) / 2.0));
                assertPositions(morphedSquare(rest, scale, first, second), positions, FLOAT_TOLERANCE);
            }
        }
    }

    /**
     * Checks that a skin of a morph is morphed before being skinned, with both animations, and that the bind shape
     * also applies to the deltas.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenSkinOfMorph_givesPositionsComputedByHand() throws Exception {
        try (final var reader = new COLLADAReader(TestFiles.get(SKINNED_MORPHED_FILE))) {
            reader.setAnimationEnabled(true);
            final var chunk = readAll(reader).getFirst();
            final var scene = reader.getScene();
            final var rest = chunk.getVerticesCoordinatesData();
            assertEquals(1, chunk.getMorphTargets().size());
            assertNotNull(chunk.getSkin());

            final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
            final var pose = new ScenePose(scene);
            final var skinner = new ChunkSkinner();
            final var positions = new float[rest.length];
            skinner.skin(chunk, pose, positions, 0, null, 0);
            assertPositions(bentStrip(rest, 0.0, SKINNED_MORPH_REST_WEIGHT), positions, FLOAT_TOLERANCE);
            for (var t = 0; t < SKIN_TIMES.length; t++) {
                sampler.sample(SKIN_TIMES[t], pose);
                skinner.skin(chunk, pose, positions, 0, null, 0);
                final var weight = Math.min(SKIN_TIMES[t] / 2.0, 1.0);
                assertPositions(bentStrip(rest, Math.toRadians(SKIN_ANGLES[t]), weight), positions,
                        FLOAT_TOLERANCE);
            }
        }
    }

    /**
     * Checks that a skinned grid of more than 65535 vertices with 6 influences per position is divided into chunks
     * whose weights add up to 1 and whose shared vertices stay together, with and without a limit of joints.
     *
     * @param influences influences kept for each vertex.
     * @param maxJoints  limit of joints of a chunk.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"6," + Integer.MAX_VALUE, "4," + Integer.MAX_VALUE, "6," + GRID_JOINT_LIMIT})
    void read_whenLargeSkinnedGrid_givesChunksWithoutGaps(final int influences, final int maxJoints)
            throws Exception {
        final var file = write("grid.dae", grid());
        final var mean = influences == GRID_WEIGHTS.length ? SIX_WEIGHTS_MEAN : FOUR_WEIGHTS_MEAN;
        try (final var reader = new COLLADAReader(file)) {
            reader.setAnimationEnabled(true);
            reader.setInfluencesPerVertex(influences);
            reader.setMaxJointsInChunk(maxJoints);
            final var chunks = readAll(reader);
            final var scene = reader.getScene();
            final var sampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
            final var pose = new ScenePose(scene);
            final var skinner = new ChunkSkinner();

            assertTrue(chunks.size() > 1);
            assertEquals(2 * (GRID_COLUMNS - 1) * (GRID_ROWS - 1), countTriangles(chunks));
            for (final var chunk : chunks) {
                assertGridInfluences(chunk, influences, maxJoints);
            }
            for (final var time : GRID_TIMES) {
                sampler.sample(time, pose);
                final var posed = new HashMap<Integer, float[]>();
                var shared = 0;
                for (final var chunk : chunks) {
                    final var rest = chunk.getVerticesCoordinatesData();
                    final var positions = new float[rest.length];
                    skinner.skin(chunk, pose, positions, 0, null, 0);
                    for (var i = 0; i < rest.length; i += CORNERS) {
                        final var column = (int) Math.round(rest[i] / GRID_SPACING);
                        final var row = (int) Math.round(rest[i + 1] / GRID_SPACING);
                        final var joint = firstGridJoint(row) + mean;
                        final var x = rest[i] + time * GRID_JOINT_STEP * joint;
                        assertEquals(x, positions[i], FLOAT_TOLERANCE);
                        assertEquals(rest[i + 1], positions[i + 1], FLOAT_TOLERANCE);
                        assertEquals(0.0, positions[i + 2], FLOAT_TOLERANCE);
                        final var position = Arrays.copyOfRange(positions, i, i + CORNERS);
                        final var previous = posed.putIfAbsent(row * GRID_COLUMNS + column, position);
                        if (previous != null) {
                            shared++;
                            assertPositions(previous, position, WEIGHT_SUM_TOLERANCE);
                        }
                    }
                }
                assertEquals(GRID_COLUMNS * GRID_ROWS, posed.size());
                assertTrue(shared > 0);
            }
        }
    }

    /**
     * Checks that a COLLADA skeleton in centimeters with Z up and a bind shape matrix, and the same skeleton in glTF,
     * are posed at the same positions.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenSameSkeletonAsGltf_evaluatesToSamePositions() throws Exception {
        try (final var collada = new COLLADAReader(TestFiles.get(SKELETON_COLLADA_FILE));
             final var gltf = new GLTFReader(TestFiles.get(SKELETON_GLTF_FILE))) {
            collada.setAnimationEnabled(true);
            gltf.setAnimationEnabled(true);
            final var chunk = readAll(collada).getFirst();
            final var expected = gltf.read().next();
            assertEquals(COLLADAUpAxis.Z, collada.getUpAxis());
            final var unit = (float) collada.getMetersPerUnit();
            final var sampler = new AnimationSampler(collada.getScene(),
                    collada.getScene().getAnimations().getFirst());
            final var gltfSampler = new AnimationSampler(gltf.getScene(),
                    gltf.getScene().getAnimations().getFirst());
            final var pose = new ScenePose(collada.getScene());
            final var gltfPose = new ScenePose(gltf.getScene());
            final var skinner = new ChunkSkinner();

            for (final var time : SKELETON_TIMES) {
                sampler.sample(time, pose);
                gltfSampler.sample(time, gltfPose);
                final var positions = new float[chunk.getVerticesCoordinatesData().length];
                skinner.skin(chunk, pose, positions, 0, null, 0);
                toGltfCoordinates(positions, unit);
                final var gltfPositions = new float[expected.getVerticesCoordinatesData().length];
                skinner.skin(expected, gltfPose, gltfPositions, 0, null, 0);
                assertPositions(cornersOf(expected, gltfPositions), cornersOf(chunk, positions), FLOAT_TOLERANCE);
            }

            sampler.sample(1.0, pose);
            final var positions = new float[chunk.getVerticesCoordinatesData().length];
            skinner.skin(chunk, pose, positions, 0, null, 0);
            toGltfCoordinates(positions, unit);
            assertTrue(IntStream.range(0, STRIP_VERTICES).anyMatch(v -> IntStream.range(0, CORNERS).allMatch(
                    i -> Math.abs(positions[v * CORNERS + i] - SKELETON_TIP_AT_ONE[i]) < FLOAT_TOLERANCE)));
        }
    }

    /**
     * Checks that a vertex bound to the bind shape (joint index -1) stays where the bind shape puts it in the scene,
     * as its neighbours do, although the node of the instance is translated.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenVertexIsBoundToBindShape_doesNotFollowTheNodeOfTheInstance() throws Exception {
        final var content = Files.readString(TestFiles.get(SKINNED_SID_FILE).toPath());
        final var bound = content.replace(FIRST_INFLUENCES, BIND_SHAPE_INFLUENCES);
        assertFalse(content.equals(bound));
        final var file = write("bound.dae", bound);

        try (final var reader = new COLLADAReader(file)) {
            reader.setAnimationEnabled(true);
            final var chunk = readAll(reader).getFirst();
            final var scene = reader.getScene();
            final var skin = chunk.getSkin();
            final var rest = chunk.getVerticesCoordinatesData();
            final var positions = new float[rest.length];

            new ChunkSkinner().skin(chunk, new ScenePose(scene), positions, 0, null, 0);

            final var bindShape = scene.getNode(skin.getJoint(skin.getJointCount() - 1));
            assertEquals(CORNERS, skin.getJointCount());
            assertNull(bindShape.getParent());
            assertNull(bindShape.getName());
            assertPositions(rest, positions, FLOAT_TOLERANCE);
        }
    }

    /**
     * Checks that an animated reading does not fail because of a geometry without primitives whose positions cannot
     * be read, which no controller uses, as a static reading does not.
     *
     * @param animationEnabled true for an animated reading.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenUnusedGeometryHasPositionsThatCannotBeRead_ignoresIt(final boolean animationEnabled)
            throws Exception {
        final var content = Files.readString(TestFiles.get(SCENE_COLLADA_FILE).toPath());
        final var file = write("flat.dae", content.replace(END_OF_GEOMETRIES, FLAT_GEOMETRY + END_OF_GEOMETRIES));

        try (final var reader = new COLLADAReader(file)) {
            reader.setAnimationEnabled(animationEnabled);

            assertEquals(2, readAll(reader).size());
        }
    }

    /**
     * Checks that a static reading of a skinned or morphed file gives the same chunks as the file without joints,
     * weights, targets and animations, which are those of the bind shape placed by the node.
     *
     * @param name name of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {SKINNED_SID_FILE, SKINNED_ID_FILE, MORPHED_FILE, SKINNED_MORPHED_FILE,
            SKELETON_COLLADA_FILE})
    void read_whenDeformedFileAndStatic_givesBindShape(final String name) throws Exception {
        final var content = Files.readString(TestFiles.get(name).toPath());
        final var stripped = withoutDeformations(content);
        assertFalse(content.equals(stripped));
        final var file = write("rigid.dae", stripped);

        try (final var reader = new COLLADAReader(TestFiles.get(name));
             final var rigid = new COLLADAReader(file)) {
            final var chunks = readAll(reader);
            final var expected = readAll(rigid);

            assertEquals(expected.size(), chunks.size());
            final var bindShapes = bindShapes(name);
            assertEquals(bindShapes.size(), chunks.size());
            for (var i = 0; i < chunks.size(); i++) {
                final var chunk = chunks.get(i);
                assertArrayEquals(expected.get(i).getVerticesCoordinatesData(), chunk.getVerticesCoordinatesData());
                assertArrayEquals(expected.get(i).getIndicesData(), chunk.getIndicesData());
                assertArrayEquals(expected.get(i).getNormalsData(), chunk.getNormalsData());
                assertNull(chunk.getNode());
                assertNull(chunk.getTransform());
                assertNull(chunk.getSkin());
                assertNull(chunk.getJointIndicesData());
                assertNull(chunk.getJointWeightsData());
                assertTrue(chunk.getMorphTargets().isEmpty());
                assertPositions(bindShapes.get(i), cornersOf(chunk, chunk.getVerticesCoordinatesData()),
                        FLOAT_TOLERANCE);
            }
        }
    }

    /**
     * Provides each kind of target with each interpolation.
     *
     * @return kinds and interpolations.
     */
    private static Stream<Arguments> targets() {
        return Stream.of("whole", "member", "element", "matrix").flatMap(kind ->
                Stream.of("LINEAR", "STEP", "BEZIER", "HERMITE").map(i -> Arguments.of(kind, i)));
    }

    /**
     * Evaluates by hand the curve of the file of targets.
     *
     * @param interpolation interpolation.
     * @param time          time.
     * @return value.
     */
    private static double curve(final String interpolation, final double time) {
        if (time <= KEY_TIMES[0]) {
            return KEY_VALUES[0];
        }
        if (time >= KEY_TIMES[2]) {
            return KEY_VALUES[2];
        }
        final var segment = time < KEY_TIMES[1] ? 0 : 1;
        final var u = (time - KEY_TIMES[segment]) / (KEY_TIMES[segment + 1] - KEY_TIMES[segment]);
        final var v = 1.0 - u;
        final var start = KEY_VALUES[segment];
        final var end = KEY_VALUES[segment + 1];
        return switch (interpolation) {
            case "LINEAR" -> v * start + u * end;
            case "STEP" -> start;
            case "BEZIER" -> v * v * v * start + 3.0 * v * v * u * FIRST_CONTROLS[segment]
                    + 3.0 * v * u * u * SECOND_CONTROLS[segment] + u * u * u * end;
            default -> (2.0 * u * u * u - 3.0 * u * u + 1.0) * start
                    + (u * u * u - 2.0 * u * u + u) * START_TANGENTS[segment]
                    + (-2.0 * u * u * u + 3.0 * u * u) * end
                    + (u * u * u - u * u) * END_TANGENTS[segment];
        };
    }

    /**
     * Computes by hand the matrix of a node of the file of targets.
     *
     * @param kind  kind of target.
     * @param value value of the curve.
     * @return matrix in column-major order.
     */
    private static double[] expectedMatrix(final String kind, final double value) {
        final var result = new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        switch (kind) {
            case "member" -> {
                // a rotation around Z whose angle, in degrees, is animated
                final var angle = Math.toRadians(value);
                result[0] = Math.cos(angle);
                result[1] = Math.sin(angle);
                result[4] = -Math.sin(angle);
                result[5] = Math.cos(angle);
            }
            case "element" -> {
                result[12] = value;
                result[13] = ELEMENT_Y;
                result[14] = ELEMENT_Z;
            }
            default -> {
                result[12] = value;
                result[13] = value + 1.0;
                result[14] = value + 2.0;
            }
        }
        return result;
    }

    /**
     * Samples an animation and gets the X translation of the first node.
     *
     * @param scene     scene.
     * @param animation animation.
     * @param time      time.
     * @return translation.
     */
    private static double translationX(final Scene scene, final Animation animation, final double time) {
        final var pose = new ScenePose(scene);
        new AnimationSampler(scene, animation).sample(time, pose);
        final var matrix = new float[MATRIX_VALUES];
        pose.getGlobalMatrix(0, matrix, 0);
        return matrix[12];
    }

    /**
     * Gets the positions of a chunk of an animated reading in a pose.
     *
     * @param pose  pose.
     * @param chunk chunk.
     * @return positions in the space of the scene.
     */
    private static float[] positionsOf(final ScenePose pose, final DataChunk chunk) {
        final var m = new float[MATRIX_VALUES];
        pose.getGlobalMatrix(chunk.getNode().getIndex(), m, 0);
        final var source = chunk.getVerticesCoordinatesData();
        final var result = new float[source.length];
        for (var i = 0; i < source.length; i += CORNERS) {
            for (var row = 0; row < CORNERS; row++) {
                result[i + row] = m[row] * source[i] + m[row + 4] * source[i + 1] + m[row + 8] * source[i + 2]
                        + m[row + 12];
            }
        }
        return result;
    }

    /**
     * Gets the positions of the corners of the triangles of a chunk.
     *
     * @param chunk     chunk.
     * @param positions positions of its vertices.
     * @return positions of the corners, in the order of the indices.
     */
    private static float[] cornersOf(final DataChunk chunk, final float[] positions) {
        final var indices = chunk.getIndicesData();
        final var result = new float[indices.length * CORNERS];
        for (var i = 0; i < indices.length; i++) {
            System.arraycopy(positions, indices[i] * CORNERS, result, i * CORNERS, CORNERS);
        }
        return result;
    }

    /**
     * Gets the largest side of the bounding box of some chunks.
     *
     * @param chunks chunks.
     * @return size.
     */
    private static double sizeOf(final List<DataChunk> chunks) {
        var result = 0.0;
        for (var axis = 0; axis < CORNERS; axis++) {
            var min = Double.MAX_VALUE;
            var max = -Double.MAX_VALUE;
            for (final var chunk : chunks) {
                final var values = chunk.getVerticesCoordinatesData();
                for (var i = axis; i < values.length; i += CORNERS) {
                    min = Math.min(min, values[i]);
                    max = Math.max(max, values[i]);
                }
            }
            result = Math.max(result, max - min);
        }
        return result;
    }

    /**
     * Compares positions.
     *
     * @param expected  expected positions.
     * @param actual    actual positions.
     * @param tolerance tolerance.
     */
    private static void assertPositions(final float[] expected, final float[] actual, final double tolerance) {
        assertEquals(expected.length, actual.length);
        for (var i = 0; i < expected.length; i++) {
            assertEquals(expected[i], actual[i], tolerance, "coordinate " + i);
        }
    }

    /**
     * Checks a color or the opacity of the first material in a pose.
     *
     * @param pose     pose.
     * @param property property.
     * @param expected expected values.
     */
    private static void assertColor(final ScenePose pose, final AnimationChannel.Property property,
                                    final float... expected) {
        final var result = new float[expected.length];
        assertTrue(pose.getMaterialColor(0, property, result, 0));
        assertArrayEquals(expected, result, (float) FLOAT_TOLERANCE, property.name());
    }

    /**
     * Checks that two materials have the same values.
     *
     * @param expected expected material.
     * @param actual   actual material.
     */
    private static void assertSameMaterial(final Material expected, final Material actual) {
        assertEquals(expected.getAmbientRedColor(), actual.getAmbientRedColor());
        assertEquals(expected.getAmbientGreenColor(), actual.getAmbientGreenColor());
        assertEquals(expected.getAmbientBlueColor(), actual.getAmbientBlueColor());
        assertEquals(expected.getDiffuseRedColor(), actual.getDiffuseRedColor());
        assertEquals(expected.getDiffuseGreenColor(), actual.getDiffuseGreenColor());
        assertEquals(expected.getDiffuseBlueColor(), actual.getDiffuseBlueColor());
        assertEquals(expected.getSpecularRedColor(), actual.getSpecularRedColor());
        assertEquals(expected.getSpecularGreenColor(), actual.getSpecularGreenColor());
        assertEquals(expected.getSpecularBlueColor(), actual.getSpecularBlueColor());
        assertEquals(expected.getSpecularCoefficient(), actual.getSpecularCoefficient());
        assertEquals(expected.getTransparency(), actual.getTransparency());
    }

    /**
     * Checks that the camera of a node is at a position and looks at a point.
     *
     * @param pose     pose.
     * @param node     index of the node.
     * @param eye      position of the camera.
     * @param interest point that the camera looks at.
     */
    private static void assertLooksAt(final ScenePose pose, final int node, final double[] eye,
                                      final double[] interest) {
        final var view = new float[MATRIX_VALUES];
        assertTrue(pose.getViewMatrix(node, view, 0));
        var distance = 0.0;
        for (var i = 0; i < CORNERS; i++) {
            distance += (interest[i] - eye[i]) * (interest[i] - eye[i]);
        }
        for (var row = 0; row < CORNERS; row++) {
            final var origin = view[row] * eye[0] + view[row + 4] * eye[1] + view[row + 8] * eye[2] + view[row + 12];
            final var target = view[row] * interest[0] + view[row + 4] * interest[1] + view[row + 8] * interest[2]
                    + view[row + 12];
            assertEquals(0.0, origin, FLOAT_TOLERANCE);
            assertEquals(row == 2 ? -Math.sqrt(distance) : 0.0, target, FLOAT_TOLERANCE);
        }
    }

    /**
     * Provides files that are not COLLADA documents.
     *
     * @return names and contents.
     */
    private static Stream<Arguments> invalidFiles() {
        return Stream.of(
                Arguments.of("empty", ""),
                Arguments.of("text", "OFF\n0 0 0\n"),
                Arguments.of("other xml", "<?xml version=\"1.0\"?><X3D/>"),
                Arguments.of("binary", "\u0001\u0002\u0003"));
    }

    /**
     * Provides the committed samples.
     *
     * @return names, units, up axes and texture file names.
     */
    private static Stream<Arguments> samples() {
        return Stream.of(
                Arguments.of("collada/assimp-cube_triangulate.dae", CENTIMETER, COLLADAUpAxis.Y, List.<String>of()),
                Arguments.of("collada/assimp-kwxport_test_vcolors.dae", INCH, COLLADAUpAxis.Z, SAMPLE_TEXTURES));
    }

    /**
     * Reads every chunk of a reader.
     *
     * @param reader reader with a file.
     * @return chunks read.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> readAll(final COLLADAReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Counts the triangles of some chunks.
     *
     * @param chunks chunks to count.
     * @return number of triangles.
     */
    private static int countTriangles(final List<DataChunk> chunks) {
        return chunks.stream().mapToInt(c -> c.getIndicesData().length / CORNERS).sum();
    }

    /**
     * Writes a text file in the temporary folder.
     *
     * @param name    name of the file.
     * @param content content of the file.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File write(final String name, final String content) throws IOException {
        final var f = tempDir.resolve(name).toFile();
        Files.writeString(f.toPath(), content, StandardCharsets.UTF_8);
        return f;
    }

    /**
     * Computes by hand the posed positions of the strip: its vertices at height 0 follow the root joint, those at
     * height 2 the tip joint, which turns around (0, 1, 0), and those at height 1 both with the same weight. The
     * morph displaces each vertex along X half its height times the weight, before skinning.
     *
     * @param rest   rest positions of the vertices.
     * @param angle  angle of the tip joint in radians.
     * @param weight weight of the morph target.
     * @return posed positions.
     */
    private static float[] bentStrip(final float[] rest, final double angle, final double weight) {
        final var result = new float[rest.length];
        final var cos = Math.cos(angle);
        final var sin = Math.sin(angle);
        for (var i = 0; i < rest.length; i += CORNERS) {
            final var height = Math.round(rest[i + 1]);
            final var x = rest[i] + 0.5 * weight * height;
            final var turnedX = x * cos - (height - 1) * sin;
            final var turnedY = x * sin + (height - 1) * cos + 1.0;
            final var tipWeight = height / 2.0;
            result[i] = (float) ((1.0 - tipWeight) * x + tipWeight * turnedX);
            result[i + 1] = (float) ((1.0 - tipWeight) * height + tipWeight * turnedY);
        }
        return result;
    }

    /**
     * Computes by hand the morphed positions of the square: the first target adds the base position in the XY plane
     * multiplied by a factor, and the second one raises it by 1.
     *
     * @param rest   rest positions of the vertices.
     * @param scale  factor of the first target.
     * @param first  weight of the first target.
     * @param second weight of the second target.
     * @return morphed positions.
     */
    private static float[] morphedSquare(final float[] rest, final double scale, final double first,
                                         final double second) {
        final var result = new float[rest.length];
        for (var i = 0; i < rest.length; i += CORNERS) {
            result[i] = (float) (rest[i] * (1.0 + scale * first));
            result[i + 1] = (float) (rest[i + 1] * (1.0 + scale * first));
            result[i + 2] = (float) second;
        }
        return result;
    }

    /**
     * Changes positions of the COLLADA skeleton, in centimeters with Z up, into those of glTF.
     *
     * @param positions positions, which are replaced.
     * @param unit      meters per unit.
     */
    private static void toGltfCoordinates(final float[] positions, final float unit) {
        for (var i = 0; i < positions.length; i += CORNERS) {
            final var y = positions[i + 1];
            positions[i] *= unit;
            positions[i + 1] = positions[i + 2] * unit;
            positions[i + 2] = -y * unit;
        }
    }

    /**
     * Gets the first of the 6 joints of a row of the grid.
     *
     * @param row row.
     * @return joint.
     */
    private static int firstGridJoint(final int row) {
        return row * (GRID_JOINTS - GRID_WEIGHTS.length) / (GRID_ROWS - 1);
    }

    /**
     * Checks the influences and palette of a chunk of the grid.
     *
     * @param chunk      chunk.
     * @param influences expected influences per vertex.
     * @param maxJoints  limit of joints.
     */
    private static void assertGridInfluences(final DataChunk chunk, final int influences, final int maxJoints) {
        final var vertices = chunk.getVerticesCoordinatesData().length / CORNERS;
        assertTrue(vertices <= GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK);
        assertEquals(influences, chunk.getInfluencesPerVertex());
        final var weights = chunk.getJointWeightsData();
        assertEquals(vertices * influences, weights.length);
        for (var vertex = 0; vertex < vertices; vertex++) {
            var sum = 0.0;
            for (var i = 0; i < influences; i++) {
                sum += weights[vertex * influences + i];
            }
            assertEquals(1.0, sum, WEIGHT_SUM_TOLERANCE);
        }
        final var palette = chunk.getJointPalette();
        if (maxJoints == AnimatableReader.UNLIMITED_JOINTS) {
            assertNull(palette);
        } else {
            assertNotNull(palette);
            assertTrue(palette.length <= maxJoints, "palette of " + palette.length);
        }
    }

    /**
     * Writes a skinned grid in the XY plane whose joint {@code j} moves {@code j} tenths along X in one second. Each
     * vertex has 6 joints that depend on its row.
     *
     * @return document.
     */
    private static String grid() {
        final var positions = new StringBuilder();
        final var counts = new StringBuilder();
        final var influences = new StringBuilder();
        final var triangles = new StringBuilder();
        for (var row = 0; row < GRID_ROWS; row++) {
            for (var column = 0; column < GRID_COLUMNS; column++) {
                positions.append(column * GRID_SPACING).append(' ').append(row * GRID_SPACING).append(" 0 ");
                counts.append(GRID_WEIGHTS.length).append(' ');
                for (var i = 0; i < GRID_WEIGHTS.length; i++) {
                    influences.append(firstGridJoint(row) + i).append(' ').append(i).append(' ');
                }
                if (row + 1 < GRID_ROWS && column + 1 < GRID_COLUMNS) {
                    final var a = row * GRID_COLUMNS + column;
                    final var b = a + GRID_COLUMNS;
                    triangles.append(a).append(' ').append(a + 1).append(' ').append(b + 1).append(' ')
                            .append(a).append(' ').append(b + 1).append(' ').append(b).append(' ');
                }
            }
        }
        final var names = new StringBuilder();
        final var weights = new StringBuilder();
        final var joints = new StringBuilder();
        final var animations = new StringBuilder();
        for (var j = 0; j < GRID_JOINTS; j++) {
            names.append("j").append(j).append(' ');
            joints.append("<node id=\"j").append(j).append("\" sid=\"j").append(j)
                    .append("\" type=\"JOINT\"><translate sid=\"t\">0 0 0</translate></node>");
            animations.append("<animation>")
                    .append(colladaSource("in" + j, "float_array", "0 1", 2, 1))
                    .append(colladaSource("out" + j, "float_array", "0 0 0 " + j * GRID_JOINT_STEP + " 0 0",
                            2 * CORNERS, CORNERS))
                    .append(colladaSource("mode" + j, "Name_array", "LINEAR LINEAR", 2, 1))
                    .append("<sampler id=\"sampler").append(j).append("\"><input semantic=\"INPUT\" source=\"#in")
                    .append(j).append("\"/><input semantic=\"OUTPUT\" source=\"#out").append(j)
                    .append("\"/><input semantic=\"INTERPOLATION\" source=\"#mode").append(j)
                    .append("\"/></sampler><channel source=\"#sampler").append(j).append("\" target=\"j").append(j)
                    .append("/t\"/></animation>");
        }
        for (final var weight : GRID_WEIGHTS) {
            weights.append(weight).append(' ');
        }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<COLLADA xmlns=\"http://www.collada.org/2005/11/COLLADASchema\" version=\"1.4.1\">"
                + "<library_geometries><geometry id=\"g\"><mesh>"
                + colladaSource("p", "float_array", positions.toString(), GRID_COLUMNS * GRID_ROWS * CORNERS, CORNERS)
                + "<vertices id=\"v\"><input semantic=\"POSITION\" source=\"#p\"/></vertices><triangles count=\""
                + 2 * (GRID_COLUMNS - 1) * (GRID_ROWS - 1) + "\">"
                + "<input semantic=\"VERTEX\" source=\"#v\" offset=\"0\"/>"
                + "<p>" + triangles + "</p></triangles></mesh></geometry></library_geometries>"
                + "<library_controllers><controller id=\"skin\"><skin source=\"#g\">"
                + colladaSource("names", "Name_array", names.toString(), GRID_JOINTS, 1)
                + colladaSource("weights", "float_array", weights.toString(), GRID_WEIGHTS.length, 1)
                + "<joints><input semantic=\"JOINT\" source=\"#names\"/></joints><vertex_weights count=\""
                + GRID_COLUMNS * GRID_ROWS + "\"><input semantic=\"JOINT\" source=\"#names\" offset=\"0\"/>"
                + "<input semantic=\"WEIGHT\" source=\"#weights\" offset=\"1\"/><vcount>" + counts + "</vcount><v>"
                + influences + "</v></vertex_weights></skin></controller></library_controllers>"
                + "<library_animations>" + animations + "</library_animations>"
                + "<library_visual_scenes><visual_scene id=\"s\">" + joints
                + "<node id=\"body\"><instance_controller url=\"#skin\"/></node></visual_scene>"
                + "</library_visual_scenes><scene><instance_visual_scene url=\"#s\"/></scene></COLLADA>";
    }

    /**
     * Writes a source of a document.
     *
     * @param id     identifier.
     * @param type   name of the array element.
     * @param values values of the array.
     * @param count  number of values.
     * @param stride stride of the accessor.
     * @return source element.
     */
    private static String colladaSource(final String id, final String type, final String values, final int count,
                                        final int stride) {
        return "<source id=\"" + id + "\"><" + type + " id=\"" + id + "-a\" count=\"" + count + "\">" + values + "</"
                + type + "><technique_common><accessor source=\"#" + id + "-a\" count=\"" + count / stride
                + "\" stride=\"" + stride + "\"/></technique_common></source>";
    }

    /**
     * Removes the animations, joints, weights, targets and sources of the controllers of a document.
     *
     * @param content document.
     * @return document without them.
     */
    private static String withoutDeformations(final String content) {
        final var result = content.replaceAll("(?s)<library_animations>.*?</library_animations>", "")
                .replaceAll("(?s)<joints>.*?</joints>", "")
                .replaceAll("(?s)<vertex_weights.*?</vertex_weights>", "")
                .replaceAll("(?s)<targets>.*?</targets>", "");
        final var start = result.indexOf("<library_controllers>");
        final var end = result.indexOf("</library_controllers>");
        return result.substring(0, start)
                + result.substring(start, end).replaceAll("(?s)<source id=.*?</source>", "")
                + result.substring(end);
    }

    /**
     * Gives the corners of the triangles of the bind shape of each instance of a file, placed by its node, computed by
     * hand.
     *
     * @param name name of the file.
     * @return positions of the corners of each chunk.
     */
    private static List<float[]> bindShapes(final String name) {
        final float[][] strip = {{0, 0, 0}, {1, 0, 0}, {0, 1, 0}, {1, 1, 0}, {0, 2, 0}, {1, 2, 0}};
        final var stripCorners = new int[]{0, 1, 3, 0, 3, 2, 2, 3, 5, 2, 5, 4};
        final var squareCorners = new int[]{0, 1, 2, 0, 2, 3};
        return switch (name) {
            case SKINNED_SID_FILE, SKINNED_ID_FILE, SKINNED_MORPHED_FILE ->
                    List.of(corners(strip, stripCorners, STRIP_NODE_X, 0, 0));
            case MORPHED_FILE -> {
                final float[][] square = {{0, 0, 0}, {1, 0, 0}, {1, 1, 0}, {0, 1, 0}};
                yield List.of(corners(square, squareCorners, SQUARE_NODE_OFFSET, 0, 0),
                        corners(square, squareCorners, 0, SQUARE_NODE_OFFSET, 0));
            }
            default -> {
                final float[][] skeleton = {{0, 0, 0}, {100, -20, 0}, {0, 0, 100}, {100, -20, 100}, {0, 0, 200},
                        {100, -20, 200}};
                yield List.of(corners(skeleton, stripCorners, SKELETON_NODE_X, 0, 0));
            }
        };
    }

    /**
     * Gets the translated positions of the corners of some triangles.
     *
     * @param positions positions.
     * @param indices   indices of the corners.
     * @param x         translation along X.
     * @param y         translation along Y.
     * @param z         translation along Z.
     * @return 3 values for each corner.
     */
    private static float[] corners(final float[][] positions, final int[] indices, final float x, final float y,
                                   final float z) {
        final var result = new float[indices.length * CORNERS];
        for (var i = 0; i < indices.length; i++) {
            result[i * CORNERS] = positions[indices[i]][0] + x;
            result[i * CORNERS + 1] = positions[indices[i]][1] + y;
            result[i * CORNERS + 2] = positions[indices[i]][2] + z;
        }
        return result;
    }
}
