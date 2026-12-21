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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static com.irurueta.geometry.io.GeometryFeature.EXTRA_ATTRIBUTES;
import static com.irurueta.geometry.io.GeometryFeature.LINES;
import static com.irurueta.geometry.io.GeometryFeature.MATERIALS;
import static com.irurueta.geometry.io.GeometryFeature.NAMES;
import static com.irurueta.geometry.io.GeometryFeature.NORMALS;
import static com.irurueta.geometry.io.GeometryFeature.POINTS;
import static com.irurueta.geometry.io.GeometryFeature.TEXTURES;
import static com.irurueta.geometry.io.GeometryFeature.TEXTURE_COORDINATES;
import static com.irurueta.geometry.io.GeometryFeature.TRIANGLES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * Tests the conversion from the scientific and legacy formats (OFF, VTK, COLLADA, DXF, VRML / X3D, {@code .splat},
 * SPZ and 3DGS PLY) to OFF, VTK (legacy and XML), {@code .splat} and SPZ. Each source has the features that its
 * format can hold, and the features that a writer reports as lost are compared with {@link #EXPECTED_LOST}. Every
 * cell follows from the features that the writers hold:
 * <ul>
 *     <li>{@link OFFWriter} holds triangles, lines, normals, colours with alpha and, if the source has nothing else,
 *     points.</li>
 *     <li>{@link VTKWriter} holds the same, points always, texture coordinates and extra attributes.</li>
 *     <li>{@link SPLATWriter} and {@link SPZWriter} are point cloud writers: they hold colours and the splat
 *     attributes ({@code .splat} not the harmonics {@code f_rest_*}) and nothing else.</li>
 * </ul>
 * Names, materials and textures are held by none of them.
 */
class ScientificFormatConversionTest {

    /**
     * Folder of the test files.
     */
    private static final String INPUT_FOLDER = "./src/test/java/com/irurueta/geometry/io/";

    /**
     * Name of the texture of the COLLADA and VRML sources.
     */
    private static final String TEXTURE = "wood.png";

    /**
     * Header of a PNG file, which is enough to be accepted as an image by the writers that copy it.
     */
    private static final byte[] PNG_IMAGE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 0};

    /**
     * Tolerance to compare the bounding boxes, which is the step of the positions of SPZ (2^-12) with some margin.
     */
    private static final float BOUNDS_ERROR = 1e-3f;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * OFF source: normals, colours with alpha, two triangles and a line.
     */
    private static final String OFF_SOURCE = """
            CNOFF
            4 3 0
            0 0 0 0 0 1 255 0 0 255
            1 0 0 0 0 1 0 255 0 255
            0 1 0 0 0 1 0 0 255 128
            1 1 0 0 0 1 255 255 255 255
            3 0 1 2
            3 1 3 2
            2 0 3
            """;

    /**
     * Legacy VTK source: normals, texture coordinates, an extra attribute, triangles and a line.
     */
    private static final String VTK_SOURCE = """
            # vtk DataFile Version 3.0
            source
            ASCII
            DATASET POLYDATA
            POINTS 4 float
            0 0 0 1 0 0 0 1 0 1 1 0
            POLYGONS 2 8
            3 0 1 2
            3 1 3 2
            LINES 1 3
            2 0 3
            POINT_DATA 4
            NORMALS normals float
            0 0 1 0 0 1 0 0 1 0 0 1
            TEXTURE_COORDINATES uv 2 float
            0 0 1 0 0 1 1 1
            SCALARS temperature float 1
            LOOKUP_TABLE default
            1 2 3 4
            """;

    /**
     * COLLADA source: normals, texture coordinates, colours, a named node, a material with a texture.
     */
    private static final String COLLADA_SOURCE = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<COLLADA xmlns=\"http://www.collada.org/2005/11/COLLADASchema\" version=\"1.4.1\">"
            + "<asset><up_axis>Z_UP</up_axis></asset>"
            + "<library_images><image id=\"img\"><init_from>" + TEXTURE + "</init_from></image></library_images>"
            + "<library_effects><effect id=\"fx\"><profile_COMMON><newparam sid=\"s\"><sampler2D>"
            + "<instance_image url=\"#img\"/></sampler2D></newparam><technique sid=\"t\"><lambert><diffuse>"
            + "<texture texture=\"s\" texcoord=\"UV\"/></diffuse></lambert></technique></profile_COMMON>"
            + "</effect></library_effects><library_materials><material id=\"mat\"><instance_effect url=\"#fx\"/>"
            + "</material></library_materials>"
            + "<library_geometries><geometry id=\"g\" name=\"Square\"><mesh>"
            + source("pos", "0 0 0 1 0 0 1 1 0 0 1 0", 3, 4)
            + source("nor", "0 0 1 0 0 1 0 0 1 0 0 1", 3, 4)
            + source("uv", "0 0 1 0 1 1 0 1", 2, 4)
            + source("col", "1 0 0 0 1 0 0 0 1 1 1 1", 3, 4)
            + "<vertices id=\"vtx\"><input semantic=\"POSITION\" source=\"#pos\"/></vertices>"
            + "<triangles count=\"2\" material=\"m\">"
            + "<input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
            + "<input semantic=\"NORMAL\" source=\"#nor\" offset=\"0\"/>"
            + "<input semantic=\"TEXCOORD\" source=\"#uv\" offset=\"0\" set=\"0\"/>"
            + "<input semantic=\"COLOR\" source=\"#col\" offset=\"0\" set=\"0\"/>"
            + "<p>0 1 2 0 2 3</p></triangles></mesh>"
            + "</geometry></library_geometries><library_visual_scenes><visual_scene id=\"vs\">"
            + "<node id=\"n\" name=\"N\"><instance_geometry url=\"#g\"><bind_material><technique_common>"
            + "<instance_material symbol=\"m\" target=\"#mat\"/></technique_common></bind_material>"
            + "</instance_geometry></node></visual_scene></library_visual_scenes>"
            + "<scene><instance_visual_scene url=\"#vs\"/></scene></COLLADA>";

    /**
     * DXF source: two 3D faces in a layer, with the colour red.
     */
    private static final String DXF_SOURCE = """
            0
            SECTION
            2
            ENTITIES
            0
            3DFACE
            8
            Layer
            62
            1
            10
            0
            20
            0
            30
            0
            11
            1
            21
            0
            31
            0
            12
            1
            22
            1
            32
            0
            13
            1
            23
            1
            33
            0
            0
            3DFACE
            8
            Layer
            62
            1
            10
            0
            20
            0
            30
            1
            11
            1
            21
            0
            31
            1
            12
            1
            22
            1
            32
            1
            13
            1
            23
            1
            33
            1
            0
            ENDSEC
            0
            EOF
            """;

    /**
     * VRML source: a named shape with normals, texture coordinates, colours, a material and a texture; a line set and
     * a point set.
     */
    private static final String X3D_SOURCE = """
            #VRML V2.0 utf8
            DEF Face Shape {
              appearance Appearance {
                material Material { diffuseColor 1 0 0 }
                texture ImageTexture { url "wood.png" }
              }
              geometry IndexedFaceSet {
                coord Coordinate { point [ 0 0 0, 1 0 0, 0 1 0 ] }
                normal Normal { vector [ 0 0 1, 0 0 1, 0 0 1 ] }
                texCoord TextureCoordinate { point [ 0 0, 1 0, 0 1 ] }
                color Color { color [ 1 0 0, 0 1 0, 0 0 1 ] }
                coordIndex [ 0 1 2 -1 ]
              }
            }
            Shape { geometry IndexedLineSet {
              coord Coordinate { point [ 0 0 0, 1 1 1 ] } coordIndex [ 0 1 -1 ] } }
            Shape { geometry PointSet { coord Coordinate { point [ 2 2 2, 3 3 3 ] } } }
            """;

    /**
     * Ordered properties of a 3DGS PLY of degree 0.
     */
    private static final String PLY_SOURCE = """
            ply
            format ascii 1.0
            element vertex 2
            property float x
            property float y
            property float z
            property float f_dc_0
            property float f_dc_1
            property float f_dc_2
            property float opacity
            property float scale_0
            property float scale_1
            property float scale_2
            property float rot_0
            property float rot_1
            property float rot_2
            property float rot_3
            end_header
            0 0 0 0.5 -0.5 0.25 1 -3 -3 -3 1 0 0 0
            1 2 3 -0.5 0.5 0.0 -1 -2 -2 -2 0.7071068 0.7071068 0 0
            """;

    /**
     * Features that the writers must report as lost, by source and target (in the order of {@link Target}). Each cell
     * is derived from the features of the source and those held by the writer (see the description of the class).
     * Notes: names, materials and textures are held by no target; the emissive colour of a COLLADA or VRML material
     * is a PBR field of {@link Material}, so a source loses {@link GeometryFeature#PBR_MATERIALS} only when that
     * colour is not black (the default of VRML, which is not stored); the colour of a DXF entity is the diffuse colour of a material, not a
     * vertex colour; an OFF file does not hold texture coordinates or attributes and, if a source has faces,
     * it does not hold its points.
     */
    private static final Map<Source, List<Set<GeometryFeature>>> EXPECTED_LOST = new EnumMap<>(Map.of(
            Source.OFF, List.of(lost(), lost(), lost(),
                    lost(NORMALS, LINES, TRIANGLES), lost(NORMALS, LINES, TRIANGLES)),
            Source.VTK_LEGACY, List.of(lost(TEXTURE_COORDINATES, EXTRA_ATTRIBUTES), lost(), lost(),
                    lost(NORMALS, TEXTURE_COORDINATES, LINES, EXTRA_ATTRIBUTES, TRIANGLES),
                    lost(NORMALS, TEXTURE_COORDINATES, LINES, EXTRA_ATTRIBUTES, TRIANGLES)),
            Source.VTK_XML, List.of(lost(TEXTURE_COORDINATES, EXTRA_ATTRIBUTES), lost(), lost(),
                    lost(NORMALS, TEXTURE_COORDINATES, LINES, EXTRA_ATTRIBUTES, TRIANGLES),
                    lost(NORMALS, TEXTURE_COORDINATES, LINES, EXTRA_ATTRIBUTES, TRIANGLES)),
            Source.COLLADA, List.of(lost(TEXTURE_COORDINATES, NAMES, TEXTURES), lost(NAMES, TEXTURES),
                    lost(NAMES, TEXTURES),
                    lost(NORMALS, TEXTURE_COORDINATES, NAMES, TEXTURES, TRIANGLES),
                    lost(NORMALS, TEXTURE_COORDINATES, NAMES, TEXTURES, TRIANGLES)),
            Source.DXF, List.of(lost(NAMES, MATERIALS), lost(NAMES, MATERIALS), lost(NAMES, MATERIALS),
                    lost(NAMES, MATERIALS, TRIANGLES), lost(NAMES, MATERIALS, TRIANGLES)),
            Source.X3D, List.of(
                    lost(TEXTURE_COORDINATES, POINTS, NAMES, MATERIALS, TEXTURES),
                    lost(NAMES, MATERIALS, TEXTURES),
                    lost(NAMES, MATERIALS, TEXTURES),
                    lost(NORMALS, TEXTURE_COORDINATES, LINES, NAMES, MATERIALS, TEXTURES, TRIANGLES),
                    lost(NORMALS, TEXTURE_COORDINATES, LINES, NAMES, MATERIALS, TEXTURES,
                            TRIANGLES)),
            Source.SPLAT, List.of(lost(EXTRA_ATTRIBUTES), lost(), lost(), lost(), lost()),
            Source.SPZ, List.of(lost(EXTRA_ATTRIBUTES), lost(), lost(), lost(EXTRA_ATTRIBUTES), lost()),
            Source.PLY_3DGS, List.of(lost(EXTRA_ATTRIBUTES), lost(), lost(), lost(), lost())));

    /**
     * Temporary folder.
     */
    @TempDir
    Path folder;

    /**
     * Formats that are read.
     */
    enum Source {
        /**
         * OFF with normals, colours with alpha and a line.
         */
        OFF,

        /**
         * Legacy VTK with normals, texture coordinates, an attribute and a line.
         */
        VTK_LEGACY,

        /**
         * XML VTK written from the legacy source.
         */
        VTK_XML,

        /**
         * COLLADA with normals, texture coordinates, colours and a textured material.
         */
        COLLADA,

        /**
         * DXF with two coloured faces in a layer.
         */
        DXF,

        /**
         * VRML with a textured and coloured shape, a line set and a point set.
         */
        X3D,

        /**
         * Committed {@code .splat} sample.
         */
        SPLAT,

        /**
         * Committed SPZ sample, with harmonics.
         */
        SPZ,

        /**
         * 3DGS PLY of degree 0.
         */
        PLY_3DGS
    }

    /**
     * Formats that are written.
     */
    enum Target {
        /**
         * OFF.
         */
        OFF,

        /**
         * Legacy binary VTK.
         */
        VTK_LEGACY,

        /**
         * XML VTK with raw data.
         */
        VTK_XML,

        /**
         * {@code .splat}.
         */
        SPLAT,

        /**
         * SPZ version 3.
         */
        SPZ
    }

    /**
     * Checks that the writers report the expected lost features.
     *
     * @param source source format.
     * @param target target format.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("pairs")
    void write_whenSourceAndTarget_reportsExpectedLostFeatures(final Source source, final Target target)
            throws Exception {
        final var result = convert(createSource(source), target);

        assertEquals(EXPECTED_LOST.get(source).get(target.ordinal()), result.lost());
    }

    /**
     * Checks that every source has one cell for each target.
     *
     * @param source source format.
     */
    @ParameterizedTest
    @MethodSource("sources")
    void expectedLost_whenSource_hasOneCellForEachTarget(final Source source) {
        assertEquals(Target.values().length, EXPECTED_LOST.get(source).size());
    }

    /**
     * Checks that the file written can be read back, with the bounding box of the source and, if the target holds
     * triangles, with the same number of them.
     *
     * @param source source format.
     * @param target target format.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("pairs")
    void write_whenSourceAndTarget_readsBackTheGeometry(final Source source, final Target target) throws Exception {
        final var file = createSource(source);
        final var original = Geometry.of(file);
        final var result = convert(file, target);

        final var written = Geometry.of(result.output());

        assertEquals(original.vertices > 0, written.vertices > 0);
        // a file that loses the points of a source with faces does not keep them in its bounding box
        if (!result.lost().contains(GeometryFeature.POINTS)) {
            for (var i = 0; i < original.bounds.length; i++) {
                assertEquals(original.bounds[i], written.bounds[i], BOUNDS_ERROR);
            }
        }
        if (target != Target.SPLAT && target != Target.SPZ) {
            assertEquals(original.triangles, written.triangles);
        } else {
            assertEquals(0, written.triangles);
            assertTrue(written.vertices >= original.vertices || original.triangles > 0);
        }
    }

    /**
     * Checks that the texture of a VRML file reaches the glTF file written from it, because glTF holds the textures
     * that the other targets lose.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTexturedVrmlToGltf_declaresTextureFileName() throws Exception {
        final var source = createSource(Source.X3D);
        final var sourceFolder = source.getParentFile();
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> new File(sourceFolder, new File(invocation.<String>getArgument(1)).getName()))
                .when(listener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return new File(sourceFolder, new File(texture.getFileName()).getName());
        }).when(listener).onValidateTexture(any(), any());
        final var gltf = folder.resolve("out.gltf").toFile();

        try (var loader = GeometryLoader.create(source)) {
            final var writer = new GLTFWriter(loader, gltf, listener);
            writer.write();

            assertFalse(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }

        final var json = Files.readString(gltf.toPath(), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"images\""));
        assertTrue(json.contains(TEXTURE));
    }

    /**
     * Provides every source.
     *
     * @return sources.
     */
    private static Stream<Source> sources() {
        return Stream.of(Source.values());
    }

    /**
     * Provides every pair.
     *
     * @return pairs.
     */
    private static Stream<Arguments> pairs() {
        final var list = new ArrayList<Arguments>();
        for (final var s : Source.values()) {
            for (final var t : Target.values()) {
                list.add(Arguments.of(s, t));
            }
        }
        return list.stream();
    }

    /**
     * Creates the source file.
     *
     * @param source source format.
     * @return file.
     * @throws Exception if something fails.
     */
    private File createSource(final Source source) throws Exception {
        final var dir = Files.createDirectories(folder.resolve("src-" + source));
        Files.write(dir.resolve(TEXTURE), PNG_IMAGE);
        return switch (source) {
            case OFF -> text(dir, "source.off", OFF_SOURCE);
            case VTK_LEGACY -> text(dir, "source.vtk", VTK_SOURCE);
            case VTK_XML -> {
                final var legacy = text(dir, "legacy.vtk", VTK_SOURCE);
                final var out = dir.resolve("source.vtp").toFile();
                try (var loader = GeometryLoader.create(legacy)) {
                    final var writer = new VTKWriter(loader, out);
                    writer.setStorageMode(VTKStorageMode.XML_RAW);
                    writer.write();
                }
                yield out;
            }
            case COLLADA -> text(dir, "source.dae", COLLADA_SOURCE);
            case DXF -> text(dir, "source.dxf", DXF_SOURCE);
            case X3D -> text(dir, "source.wrl", X3D_SOURCE);
            case SPLAT -> copy(dir, "spz-hornedlizard-150.splat");
            case SPZ -> copy(dir, "spz-hornedlizard-150.spz");
            case PLY_3DGS -> text(dir, "source.ply", PLY_SOURCE);
        };
    }

    /**
     * Writes a text file.
     *
     * @param dir     folder.
     * @param name    file name.
     * @param content content.
     * @return file.
     * @throws IOException if an I/O error occurs.
     */
    private static File text(final Path dir, final String name, final String content) throws IOException {
        final var file = dir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file.toFile();
    }

    /**
     * Copies a fixture.
     *
     * @param dir  folder.
     * @param name file name.
     * @return file.
     * @throws IOException if an I/O error occurs.
     */
    private static File copy(final Path dir, final String name) throws IOException {
        final var file = dir.resolve(name);
        Files.copy(new File(INPUT_FOLDER + name).toPath(), file, StandardCopyOption.REPLACE_EXISTING);
        return file.toFile();
    }

    /**
     * Converts a file.
     *
     * @param file   source.
     * @param target target format.
     * @return lost features and output.
     * @throws Exception if something fails.
     */
    private Result convert(final File file, final Target target) throws Exception {
        final var out = folder.resolve("out" + switch (target) {
            case OFF -> ".off";
            case VTK_LEGACY -> ".vtk";
            case VTK_XML -> ".vtp";
            case SPLAT -> ".splat";
            case SPZ -> ".spz";
        }).toFile();
        try (var loader = openSource(file)) {
            final GeometryWriter writer;
            switch (target) {
                case OFF -> writer = new OFFWriter(loader, out);
                case VTK_LEGACY -> {
                    final var vtk = new VTKWriter(loader, out);
                    vtk.setStorageMode(VTKStorageMode.LEGACY_BINARY);
                    writer = vtk;
                }
                case VTK_XML -> {
                    final var vtk = new VTKWriter(loader, out);
                    vtk.setStorageMode(VTKStorageMode.XML_RAW);
                    writer = vtk;
                }
                case SPLAT -> writer = new SPLATWriter(loader, out);
                default -> writer = new SPZWriter(loader, out);
            }
            writer.write();
            return new Result(writer.getLostFeatures(), out);
        }
    }

    /**
     * Opens a source with every optional feature enabled.
     *
     * @param file source file.
     * @return loader.
     * @throws Exception if something fails.
     */
    private static GeometryLoader openSource(final File file) throws Exception {
        final var loader = GeometryLoader.create(file);
        if (loader instanceof PLYLoader ply) {
            ply.setExtraAttributesEnabled(true);
        }
        return loader;
    }

    /**
     * Creates the markup of a COLLADA source.
     *
     * @param id     id.
     * @param values values.
     * @param stride components of each element.
     * @param count  number of elements.
     * @return markup.
     */
    private static String source(final String id, final String values, final int stride, final int count) {
        return "<source id=\"" + id + "\"><float_array id=\"" + id + "-array\" count=\"" + stride * count + "\">"
                + values + "</float_array><technique_common><accessor source=\"#" + id + "-array\" count=\"" + count
                + "\" stride=\"" + stride + "\">" + "<param name=\"A\" type=\"float\"/>".repeat(stride)
                + "</accessor></technique_common></source>";
    }

    /**
     * Creates a set of features.
     *
     * @param features features.
     * @return set.
     */
    private static Set<GeometryFeature> lost(final GeometryFeature... features) {
        final var set = EnumSet.noneOf(GeometryFeature.class);
        set.addAll(List.of(features));
        return set;
    }

    /**
     * Summary of the geometry of a file.
     *
     * @param vertices  number of vertices.
     * @param triangles number of triangles.
     * @param bounds    minimum and maximum of each coordinate (minimums first).
     */
    private record Geometry(long vertices, long triangles, float[] bounds) {

        /**
         * Reads the geometry of a file.
         *
         * @param file file to be read.
         * @return summary.
         * @throws Exception if something fails.
         */
        static Geometry of(final File file) throws Exception {
            var vertices = 0L;
            var triangles = 0L;
            final var bounds = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE,
                    -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            try (var loader = openSource(file)) {
                final var iterator = loader.load();
                while (iterator.hasNext()) {
                    final var chunk = iterator.next();
                    final var coordinates = chunk.getVerticesCoordinatesData();
                    vertices += coordinates.length / XYZ;
                    for (var i = 0; i + XYZ - 1 < coordinates.length; i += XYZ) {
                        for (var axis = 0; axis < XYZ; axis++) {
                            bounds[axis] = Math.min(bounds[axis], coordinates[i + axis]);
                            bounds[axis + XYZ] = Math.max(bounds[axis + XYZ], coordinates[i + axis]);
                        }
                    }
                    if (chunk.getPrimitiveType() == PrimitiveType.TRIANGLES) {
                        final var indices = chunk.getIndicesData();
                        triangles += (indices != null ? indices.length : coordinates.length / XYZ) / XYZ;
                    }
                }
            }
            return new Geometry(vertices, triangles, bounds);
        }
    }

    /**
     * Result of a conversion.
     *
     * @param lost   lost features.
     * @param output written file.
     */
    private record Result(Set<GeometryFeature> lost, File output) {
    }
}
