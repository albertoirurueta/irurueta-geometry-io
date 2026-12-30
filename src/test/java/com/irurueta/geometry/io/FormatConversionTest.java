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

import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import com.irurueta.geometry.io.internal.threeds.ThreeDSTestFileBuilder;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * Tests the conversion between every pair of formats: each source file has every feature that its format can hold and
 * is written in every target format. The features reported as lost are compared with {@link #EXPECTED_LOST}, which is
 * the table of {@code conversion.adoc}: one row for each source format and one column for each target format. A cell
 * lists the features that the target cannot hold and the writer must report, and {@link #UNSUPPORTED} marks the
 * pairs that fail with a {@link GeometryDataException}.
 * <p>
 * Notes on the sources: the transform of the binary source is the identity, so the triangles can be compared without
 * applying it. Textures of the binary sources have an image but no file name. A source with a material library is
 * converted to binary or JSON with a listener that provides the library and the images, because those writers ignore
 * the materials of a source without a listener, and then report only {@link GeometryFeature#MATERIALS}. Targets that
 * hold nothing about an unreadable texture map (an OBJ or PLY file written from a texture without file name) do not
 * report {@link GeometryFeature#TEXTURE_SAMPLING} for that map, because the whole map is lost.
 * <p>
 * The emissive colour of a COLLADA or VRML material is a PBR field of {@link Material}, so those sources lose
 * {@link GeometryFeature#PBR_MATERIALS} only when that colour is not black (the default of VRML, which is not stored).
 * The colour of a DXF entity is the diffuse colour of a material, not a vertex colour. An OFF file written by
 * {@link OFFWriter} holds no texture coordinates or attributes and, when the source has faces, no points.
 */
class FormatConversionTest {

    /**
     * Number of times, evenly spaced, at which the vertices of an animation are compared.
     */
    private static final int SCENE_TIME_SAMPLES = 500;

    /**
     * Largest distance between the vertices of a scene and those of the same scene after storing it in other formats,
     * relative to the size of the scene, when no keyframe has to be resampled.
     */
    private static final double EXACT_SCENE_ERROR = 1e-6;

    /**
     * Largest distance between the world positions of the points of a scene and those of the same scene once
     * {@link GLTFWriter} has converted what glTF cannot express directly, relative to the size of the scene. The writer
     * adds keyframes until the error of each channel is at most 1e-4 of its range (1e-4 rad for rotations), and these
     * errors add up along the hierarchy of nodes.
     */
    private static final double GLTF_RESAMPLING_ERROR = 2e-4;

    /**
     * Number of elements of a homogeneous matrix.
     */
    private static final int MATRIX_ELEMENTS = 16;

    /**
     * Points that are placed by every node of a scene without geometry: the origin and one along each axis.
     */
    private static final float[] NODE_POINTS = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f};

    /**
     * Red component of the diffuse colour of the wood material of the 3DS source.
     */
    private static final int WOOD_RED = 200;

    /**
     * Green component of the diffuse colour of the wood material of the 3DS source.
     */
    private static final int WOOD_GREEN = 100;

    /**
     * Blue component of the diffuse colour of the wood material of the 3DS source.
     */
    private static final int WOOD_BLUE = 50;

    /**
     * Red component of the diffuse colour of the metal material of the 3DS source.
     */
    private static final int METAL_RED = 100;

    /**
     * Green component of the diffuse colour of the metal material of the 3DS source.
     */
    private static final int METAL_GREEN = 100;

    /**
     * Blue component of the diffuse colour of the metal material of the 3DS source.
     */
    private static final int METAL_BLUE = 120;

    /**
     * Tolerance to compare floats.
     */
    private static final float ABSOLUTE_ERROR = 1e-5f;

    /**
     * Tolerance to compare colour components, which are rounded differently by some formats.
     */
    private static final int COLOR_ERROR = 1;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of coordinates of a texture position.
     */
    private static final int UV = 2;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Name of the image used by the sources.
     */
    private static final String IMAGE_NAME = "image.png";

    /**
     * Name of the material library of the OBJ source.
     */
    private static final String LIBRARY_NAME = "source.mtl";

    /**
     * Files that the fixture {@code potro.obj} needs.
     */
    private static final String[] POTRO_FILES = {"obj/potro.obj", "obj/potro.mtl", "obj/projection1-pCube1.jpg",
            "obj/projection2-pCube2.jpg", "obj/projection2-pCube3.jpg", "obj/projection2-pCube4.jpg",
            "obj/projection2-pCube5.jpg"};

    /**
     * Size of an STL header and facet count.
     */
    private static final int STL_PREAMBLE_SIZE = 84;

    /**
     * Offset of the facet count of a binary STL file.
     */
    private static final int STL_COUNT_OFFSET = 80;

    /**
     * Size of a facet of a binary STL file.
     */
    private static final int STL_FACET_SIZE = 50;

    /**
     * Bit of the attribute of a binary STL facet that marks a colour.
     */
    private static final int STL_COLOR_BIT = 0x8000;

    /**
     * Maximum value of a channel of the colour of a binary STL facet.
     */
    private static final int STL_MAX_CHANNEL = 31;

    /**
     * Position of the red channel in the attribute of a binary STL facet.
     */
    private static final int STL_RED_SHIFT = 10;

    /**
     * Attribute of a binary STL facet: VisCAM bit and red 31.
     */
    private static final short STL_RED_ATTRIBUTE = (short) (STL_COLOR_BIT | STL_MAX_CHANNEL << STL_RED_SHIFT);

    /**
     * Size of the image of the texture of the binary sources.
     */
    private static final int IMAGE_SIZE = 2;

    /**
     * Value of the ambient colour channels of the material of the binary source.
     */
    private static final int AMBIENT = 25;

    /**
     * Red channel of the diffuse colour of the material of the binary source.
     */
    private static final int DIFFUSE_RED = 200;

    /**
     * Green and blue channels of the diffuse colour of the material of the binary source.
     */
    private static final int DIFFUSE_OTHER = 50;

    /**
     * Value of the specular colour channels and of the transparency of the material of the binary source.
     */
    private static final int HALF = 128;

    /**
     * Specular coefficient of the material of the binary source.
     */
    private static final float SPECULAR_COEFFICIENT = 10.0f;

    /**
     * Metallic factor of the material of the binary source.
     */
    private static final float METALLIC = 0.3f;

    /**
     * Roughness factor of the material of the binary source.
     */
    private static final float ROUGHNESS = 0.6f;

    /**
     * Id of the texture of the binary source.
     */
    private static final int TEXTURE_ID = 7;

    /**
     * Components of the colours of the binary source.
     */
    private static final int COLOR_COMPONENTS = 4;

    /**
     * Colours of the binary source: red, green, blue and white vertices, all with alpha 128.
     */
    private static final int[] V3_COLORS = {255, 0, 0, 128, 0, 255, 0, 128, 0, 0, 255, 128, 255, 255, 255, 128};

    /**
     * Float colours of the binary source.
     */
    private static final float[] V3_FLOAT_COLORS = {1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 1, 1, 1, 1, 1};

    /**
     * Extra attribute of the binary source.
     */
    private static final float[] V3_CONFIDENCE = {0.5f, 0.5f, 0.5f, 0.5f};

    /**
     * Indices of the two triangles of the binary source.
     */
    private static final int[] V3_INDICES = {0, 1, 2, 1, 3, 2};

    /**
     * Identity of the transform of the binary source.
     */
    private static final double[] IDENTITY = {1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0,
            0.0, 1.0};

    /**
     * Normalised transform with a translation, in column-major order.
     */
    private static final double[] TRANSLATION = {1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 1.0, 2.0,
            3.0, 1.0};

    /**
     * Number of triangles of the chunk of the round trip that needs 32-bit indices (more than 65535 vertices).
     */
    private static final int WIDE_TRIANGLES = 22000;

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
            + "<library_images><image id=\"img\"><init_from>" + IMAGE_NAME + "</init_from></image></library_images>"
            + "<library_effects><effect id=\"fx\"><profile_COMMON><newparam sid=\"s\"><sampler2D>"
            + "<instance_image url=\"#img\"/></sampler2D></newparam><technique sid=\"t\"><lambert><diffuse>"
            + "<texture texture=\"s\" texcoord=\"UV\"/></diffuse></lambert></technique></profile_COMMON>"
            + "</effect></library_effects><library_materials><material id=\"mat\"><instance_effect url=\"#fx\"/>"
            + "</material></library_materials>"
            + "<library_geometries><geometry id=\"g\" name=\"Square\"><mesh>"
            + colladaSource("pos", "0 0 0 1 0 0 1 1 0 0 1 0", 3, 4)
            + colladaSource("nor", "0 0 1 0 0 1 0 0 1 0 0 1", 3, 4)
            + colladaSource("uv", "0 0 1 0 1 1 0 1", 2, 4)
            + colladaSource("col", "1 0 0 0 1 0 0 0 1 1 1 1", 3, 4)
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
                texture ImageTexture { url "%s" }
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
            """.formatted(IMAGE_NAME);

    /**
     * 3DGS PLY source of degree 0.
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
     * Committed {@code .splat} sample.
     */
    private static final String SPLAT_FIXTURE = "splat/spz-hornedlizard-150.splat";

    /**
     * Committed SPZ sample, with harmonics.
     */
    private static final String SPZ_FIXTURE = "splat/spz-hornedlizard-150.spz";

    /**
     * Marks a pair of formats that cannot be converted, because the target cannot hold lines.
     */
    private static final Set<GeometryFeature> UNSUPPORTED = EnumSet.noneOf(GeometryFeature.class);

    /**
     * Features that the writers must report as lost, by source and target. The columns follow the order of
     * {@link Target}, and are those of the table of {@code conversion.adoc}.
     */
    private static final Map<Source, List<Set<GeometryFeature>>> EXPECTED_LOST = new EnumMap<>(Map.ofEntries(
            Map.entry(Source.OBJ, List.of(
                    lost(GeometryFeature.VERTEX_COLORS),
                    lost(GeometryFeature.POINTS, GeometryFeature.NAMES, GeometryFeature.MATERIALS,
                            GeometryFeature.MATERIAL_NAMES, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS, GeometryFeature.POINTS,
                            GeometryFeature.LINES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS, GeometryFeature.POINTS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.MATERIALS,
                            GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.MATERIAL_NAMES),
                    UNSUPPORTED,
                    lost(GeometryFeature.MATERIAL_NAMES),
                    lost(GeometryFeature.MATERIAL_NAMES),
                    lost(GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS, GeometryFeature.POINTS,
                            GeometryFeature.LINES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.POINTS, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES))),
            Map.entry(Source.PLY, List.of(
                    lost(GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS,
                            GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS,
                            GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TEXTURES),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NORMALS, GeometryFeature.MATERIALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES))),
            Map.entry(Source.STL_ASCII, List.of(
                    lost(),
                    lost(GeometryFeature.NAMES),
                    lost(),
                    lost(GeometryFeature.NAMES),
                    lost(),
                    lost(GeometryFeature.NAMES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.NAMES, GeometryFeature.TRIANGLES))),
            Map.entry(Source.STL_BINARY, List.of(
                    lost(GeometryFeature.VERTEX_COLORS),
                    lost(),
                    lost(GeometryFeature.VERTEX_COLORS),
                    lost(GeometryFeature.VERTEX_COLORS),
                    lost(),
                    lost(),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TRIANGLES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TRIANGLES))),
            Map.entry(Source.BINARY_V3, List.of(
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.VERTEX_COLORS, GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.VERTEX_COLORS, GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.POINTS, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES))),
            Map.entry(Source.BINARY_V2, List.of(
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES))),
            Map.entry(Source.JSON_V2, List.of(
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.VERTEX_COLORS, GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.VERTEX_COLORS, GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.POINTS, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES))),
            Map.entry(Source.JSON_V1, List.of(
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.VERTEX_COLORS, GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.VERTEX_COLORS, GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.POINTS, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.MATERIALS,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TEXTURES, GeometryFeature.TEXTURE_SAMPLING),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TEXTURE_SAMPLING, GeometryFeature.TRIANGLES))),
            Map.entry(Source.GLTF, List.of(
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS, GeometryFeature.NAMES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.POINTS, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.POINTS, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.PBR_MATERIALS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.POINTS, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES))),
            Map.entry(Source.THREE_MF, List.of(
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.NAMES),
                    lost(),
                    lost(GeometryFeature.NAMES),
                    lost(),
                    lost(),
                    lost(),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.COLOR_ALPHA, GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.COLOR_ALPHA, GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.COLOR_ALPHA, GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.TRIANGLES))),
            Map.entry(Source.THREE_DS, List.of(
                    lost(),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.MATERIAL_NAMES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIAL_NAMES),
                    lost(GeometryFeature.MATERIAL_NAMES),
                    lost(GeometryFeature.MATERIAL_NAMES),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES, GeometryFeature.MATERIALS,
                            GeometryFeature.MATERIAL_NAMES, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES))),
            Map.entry(Source.USDZ, List.of(
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS, GeometryFeature.NAMES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.POINTS, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.POINTS, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.PBR_MATERIALS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                            GeometryFeature.FLOAT_COLORS, GeometryFeature.POINTS, GeometryFeature.NAMES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.NAMES, GeometryFeature.PBR_MATERIALS),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.PBR_MATERIALS, GeometryFeature.TRIANGLES))),
            Map.entry(Source.XYZ, List.of(
                    lost(GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.POINTS),
                    lost(),
                    lost(),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES))),
            Map.entry(Source.PCD, List.of(
                    lost(GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA,
                            GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.COLOR_ALPHA, GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.COLOR_ALPHA, GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.POINTS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES))),
            Map.entry(Source.LAS, List.of(
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.POINTS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES))),
            Map.entry(Source.E57, List.of(
                    lost(GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.POINTS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.NAMES, GeometryFeature.EXTRA_ATTRIBUTES))),
            Map.entry(Source.OFF, List.of(
                    lost(GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA),
                    lost(),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES),
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.LINES),
                    lost(GeometryFeature.NORMALS),
                    lost(GeometryFeature.NORMALS),
                    lost(GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.LINES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.LINES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.COLOR_ALPHA, GeometryFeature.LINES, GeometryFeature.TRIANGLES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.LINES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.LINES, GeometryFeature.TRIANGLES))),
            Map.entry(Source.VTK_LEGACY, List.of(
                    lost(GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.NORMALS),
                    lost(GeometryFeature.NORMALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES))),
            Map.entry(Source.VTK_XML, List.of(
                    lost(GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.NORMALS),
                    lost(GeometryFeature.NORMALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRIANGLES))),
            Map.entry(Source.COLLADA, List.of(
                    lost(GeometryFeature.VERTEX_COLORS),
                    lost(GeometryFeature.NAMES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS,
                            GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS, GeometryFeature.NAMES,
                            GeometryFeature.TEXTURES),
                    lost(),
                    lost(GeometryFeature.NAMES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NAMES, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NAMES, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.NAMES,
                            GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES))),
            Map.entry(Source.DXF, List.of(
                    lost(),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS),
                    lost(),
                    lost(GeometryFeature.NAMES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.MATERIALS),
                    lost(),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TRIANGLES))),
            Map.entry(Source.X3D, List.of(
                    lost(GeometryFeature.VERTEX_COLORS),
                    lost(GeometryFeature.POINTS, GeometryFeature.NAMES, GeometryFeature.MATERIALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS, GeometryFeature.POINTS,
                            GeometryFeature.LINES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.VERTEX_COLORS, GeometryFeature.POINTS,
                            GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.MATERIALS,
                            GeometryFeature.TEXTURES),
                    lost(),
                    UNSUPPORTED,
                    lost(),
                    lost(),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS, GeometryFeature.POINTS,
                            GeometryFeature.LINES, GeometryFeature.MATERIALS),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.MATERIALS),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.POINTS, GeometryFeature.NAMES,
                            GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES),
                    lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.LINES,
                            GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.TEXTURES,
                            GeometryFeature.TRIANGLES))),
            Map.entry(Source.SPLAT, List.of(
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.POINTS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost())),
            Map.entry(Source.SPZ, List.of(
                    lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.POINTS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost())),
            Map.entry(Source.PLY_3DGS, List.of(
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost(GeometryFeature.POINTS),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(GeometryFeature.EXTRA_ATTRIBUTES),
                    lost(),
                    lost(),
                    lost(),
                    lost()))));

    /**
     * Features lost when converting to binary version 2 a source without lines, which the pairs of
     * {@link #UNSUPPORTED} do not allow.
     */
    private static final Map<TriangleSource, Set<GeometryFeature>> EXPECTED_LOST_TO_VERSION_2 = new EnumMap<>(Map.of(
            TriangleSource.OBJ, lost(GeometryFeature.NAMES, GeometryFeature.MATERIAL_NAMES,
            GeometryFeature.PBR_MATERIALS),
            TriangleSource.PLY, lost(GeometryFeature.EXTRA_ATTRIBUTES),
            TriangleSource.BINARY_V3, lost(GeometryFeature.NAMES, GeometryFeature.SECOND_TEXTURE_COORDINATES,
                    GeometryFeature.FLOAT_COLORS, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRANSFORMS,
                    GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURE_SAMPLING)));

    /**
     * Tolerance to compare coordinates read back from a format that stores them as integers (LAS, 1 mm).
     */
    private static final float POINT_ERROR = 1e-3f;

    /**
     * Tolerance to compare coordinates that include an origin of the order of millions of metres, which is added as a
     * {@code double} to values that are {@code float}.
     */
    private static final double GLOBAL_ERROR = 1e-4;

    /**
     * Reprojection error of the first point of the COLMAP binary source.
     */
    private static final double SFM_FIRST_ERROR = 0.5;

    /**
     * Reprojection error of the second point of the COLMAP binary source.
     */
    private static final double SFM_SECOND_ERROR = 0.25;

    /**
     * Origin of the cloud with UTM coordinates: easting, northing and height.
     */
    private static final double[] UTM_ORIGIN = {500000.0, 4500000.0, 100.0};

    /**
     * Positions of the point cloud sources.
     */
    private static final float[] CLOUD_POSITIONS = {0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 2};

    /**
     * Normals of the point cloud sources.
     */
    private static final float[] CLOUD_NORMALS = {0, 0, 1, 0, 1, 0, 1, 0, 0, 0, 0, -1};

    /**
     * Intensity of the point cloud sources.
     */
    private static final float[] CLOUD_INTENSITY = {10, 20, 30, 40};

    /**
     * Number of points of the point cloud sources.
     */
    private static final int CLOUD_POINTS = 4;

    /**
     * Features that the writers must report as lost when they write a structure-from-motion source, in the order of
     * the columns of {@link Target}. Every source holds the same kinds of data (cameras, images, coloured points with
     * the attributes {@code error} and {@code track_length}), so the row is the same for all of them: the cameras are
     * lost by every target, which only COLMAP can hold, and the colours and attributes depend on the target.
     */
    private static final List<Set<GeometryFeature>> SFM_LOST = List.of(
            lost(GeometryFeature.VERTEX_COLORS, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS),
            lost(GeometryFeature.POINTS, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.POINTS, GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS),
            lost(GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS),
            lost(GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.CAMERAS),
            lost(GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS),
            lost(GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.CAMERAS));

    /**
     * Features that the writers must report as lost when they write a structure-from-motion source, by source and
     * target. The columns follow the order of {@link Target}.
     */
    private static final Map<SfMSource, List<Set<GeometryFeature>>> EXPECTED_LOST_SFM = new EnumMap<>(Map.of(
            SfMSource.COLMAP_TEXT, SFM_LOST, SfMSource.COLMAP_BINARY, SFM_LOST, SfMSource.NVM, SFM_LOST,
            SfMSource.BUNDLER, SFM_LOST, SfMSource.MESHROOM, SFM_LOST));

    /**
     * Features that {@link COLMAPWriter} must report as lost when it writes a structure-from-motion source. COLMAP
     * holds cameras, images and tracks, so only the inverse distortion of NVM, which it cannot hold, is approximated
     * and reported.
     */
    private static final Map<SfMSource, Set<GeometryFeature>> EXPECTED_LOST_TO_COLMAP = new EnumMap<>(Map.of(
            SfMSource.COLMAP_TEXT, lost(), SfMSource.COLMAP_BINARY, lost(),
            SfMSource.NVM, lost(GeometryFeature.LENS_DISTORTION),
            SfMSource.BUNDLER, lost(), SfMSource.MESHROOM, lost()));

    /**
     * Number of cameras, images and points of the structure-from-motion sources.
     */
    private static final int SFM_COUNT = 2;

    /**
     * Width of the images of the structure-from-motion sources.
     */
    private static final int SFM_WIDTH = 64;

    /**
     * Height of the images of the structure-from-motion sources.
     */
    private static final int SFM_HEIGHT = 48;

    /**
     * Name of the first image of the structure-from-motion sources.
     */
    private static final String SFM_FIRST_IMAGE = "a.png";

    /**
     * Name of the second image of the structure-from-motion sources.
     */
    private static final String SFM_SECOND_IMAGE = "b.png";

    /**
     * Name of the folder of the files of the structure-from-motion sources.
     */
    private static final String SFM_FOLDER = "sfm";

    /**
     * Name of the folder where the COLMAP models are written.
     */
    private static final String COLMAP_OUTPUT_FOLDER = "colmap-out";

    /**
     * Id of the camera model {@code SIMPLE_RADIAL} of COLMAP.
     */
    private static final int COLMAP_SIMPLE_RADIAL_ID = 2;

    /**
     * Size of the buffers of the binary COLMAP sources.
     */
    private static final int COLMAP_BUFFER_SIZE = 1024;

    /**
     * Document of a Meshroom source. It has two views that share a pinhole intrinsic, two poses and two landmarks.
     */
    private static final String MESHROOM_DOCUMENT = """
            {"version":["1","2","0"],
            "views":[
            {"viewId":"1001","poseId":"2001","intrinsicId":"3001","path":"/photos/a.png","width":"64","height":"48"},
            {"viewId":"1002","poseId":"2002","intrinsicId":"3001","path":"/photos/b.png","width":"64","height":"48"}],
            "intrinsics":[{"intrinsicId":"3001","width":"64","height":"48","sensorWidth":"36","type":"pinhole",
            "pxFocalLength":"50","principalPoint":["0","0"],"distortionParams":[]}],
            "poses":[
            {"poseId":"2001","pose":{"transform":{"rotation":["1","0","0","0","1","0","0","0","1"],
            "center":["0","0","0"]}}},
            {"poseId":"2002","pose":{"transform":{"rotation":["1","0","0","0","1","0","0","0","1"],
            "center":["1","0","0"]}}}],
            "structure":[
            {"landmarkId":"1","color":["255","0","0"],"X":["0","0","5"],"observations":[
            {"observationId":"1001","featureId":"0","x":["32","24"]},
            {"observationId":"1002","featureId":"1","x":["22","24"]}]},
            {"landmarkId":"2","color":["0","255","0"],"X":["1","1","6"],"observations":[
            {"observationId":"1001","featureId":"2","x":["40","32"]},
            {"observationId":"1002","featureId":"3","x":["32","32"]}]}]}
            """;

    /**
     * glTF document with node animation, a skin, a morph target, a camera, an animated colour and an animated
     * visibility. Its buffer is inserted as a data URI.
     */
    private static final String ANIMATED_GLTF = """
            {"asset":{"version":"2.0"},
            "extensionsUsed":["KHR_animation_pointer","KHR_node_visibility"],
            "scene":0,"scenes":[{"nodes":[0,1,3]}],
            "nodes":[
            {"name":"body","mesh":0,"skin":0,"extensions":{"KHR_node_visibility":{"visible":true}}},
            {"name":"hip","children":[2],"translation":[0.1,0.2,0.3],"rotation":[0.0,0.6,0.0,0.8]},
            {"name":"knee","translation":[0.0,1.0,0.0],"scale":[1.0,2.0,1.0]},
            {"name":"eye","camera":0,"translation":[0.0,0.0,5.0]}],
            "cameras":[{"type":"perspective","perspective":{"yfov":0.8,"aspectRatio":1.5,"znear":0.1,"zfar":50.0}}],
            "skins":[{"joints":[1,2]}],
            "materials":[{"name":"paint","pbrMetallicRoughness":{"baseColorFactor":[1.0,0.5,0.25,1.0]}}],
            "meshes":[{"weights":[0.25],"primitives":[{"material":0,"indices":4,
            "attributes":{"POSITION":0,"JOINTS_0":1,"WEIGHTS_0":2},"targets":[{"POSITION":3}]}]}],
            "animations":[{"name":"walk",
            "samplers":[{"input":5,"output":6},{"input":5,"output":7},{"input":5,"output":8},
            {"input":5,"output":9,"interpolation":"STEP"}],
            "channels":[
            {"sampler":0,"target":{"node":2,"path":"translation"}},
            {"sampler":1,"target":{"node":0,"path":"weights"}},
            {"sampler":2,"target":{"path":"pointer","extensions":{"KHR_animation_pointer":
            {"pointer":"/materials/0/pbrMetallicRoughness/baseColorFactor"}}}},
            {"sampler":3,"target":{"path":"pointer","extensions":{"KHR_animation_pointer":
            {"pointer":"/nodes/0/extensions/KHR_node_visibility/visible"}}}}]}],
            "accessors":[
            {"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]},
            {"bufferView":1,"componentType":5121,"count":3,"type":"VEC4"},
            {"bufferView":2,"componentType":5126,"count":3,"type":"VEC4"},
            {"bufferView":3,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[0,0,1]},
            {"bufferView":4,"componentType":5123,"count":3,"type":"SCALAR"},
            {"bufferView":5,"componentType":5126,"count":2,"type":"SCALAR","min":[0],"max":[1]},
            {"bufferView":6,"componentType":5126,"count":2,"type":"VEC3"},
            {"bufferView":7,"componentType":5126,"count":2,"type":"SCALAR"},
            {"bufferView":8,"componentType":5126,"count":2,"type":"VEC4"},
            {"bufferView":9,"componentType":5121,"count":2,"type":"SCALAR"}],
            "bufferViews":[
            {"buffer":0,"byteOffset":0,"byteLength":36},
            {"buffer":0,"byteOffset":36,"byteLength":12},
            {"buffer":0,"byteOffset":48,"byteLength":48},
            {"buffer":0,"byteOffset":96,"byteLength":36},
            {"buffer":0,"byteOffset":132,"byteLength":6},
            {"buffer":0,"byteOffset":140,"byteLength":8},
            {"buffer":0,"byteOffset":148,"byteLength":24},
            {"buffer":0,"byteOffset":172,"byteLength":8},
            {"buffer":0,"byteOffset":180,"byteLength":32},
            {"buffer":0,"byteOffset":212,"byteLength":2}],
            "buffers":[{"byteLength":216,"uri":"data:application/octet-stream;base64,%s"}]}
            """;

    /**
     * Size of the buffer of {@link #ANIMATED_GLTF}.
     */
    private static final int ANIMATED_GLTF_BUFFER_SIZE = 216;

    /**
     * Name of the file of {@link #ANIMATED_GLTF}.
     */
    private static final String ANIMATED_GLTF_NAME = "animated.gltf";

    /**
     * Positions of the three vertices of {@link #ANIMATED_GLTF}.
     */
    private static final float[] ANIMATED_POSITIONS = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f};

    /**
     * Joints of the three vertices of {@link #ANIMATED_GLTF}.
     */
    private static final byte[] ANIMATED_JOINTS = {0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 0, 0};

    /**
     * Weights of the three vertices of {@link #ANIMATED_GLTF}.
     */
    private static final float[] ANIMATED_WEIGHTS = {1.0f, 0.0f, 0.0f, 0.0f, 0.25f, 0.75f, 0.0f, 0.0f, 1.0f, 0.0f,
            0.0f, 0.0f};

    /**
     * Position deltas of the morph target of {@link #ANIMATED_GLTF}.
     */
    private static final float[] ANIMATED_DELTAS = {0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.5f, 0.0f, 0.0f, 0.0f};

    /**
     * Indices of the triangle of {@link #ANIMATED_GLTF}, padded to 4 bytes.
     */
    private static final short[] ANIMATED_INDICES = {0, 1, 2, 0};

    /**
     * Keyframes of {@link #ANIMATED_GLTF}: two times, two translations, two morph weights and two colours.
     */
    private static final float[] ANIMATED_KEYFRAMES = {
            0.0f, 1.0f,
            0.0f, 1.0f, 0.0f, 0.5f, 1.5f, 0.25f,
            0.0f, 1.0f,
            1.0f, 0.5f, 0.25f, 1.0f, 0.0f, 0.25f, 1.0f, 0.5f};

    /**
     * Visibility keyframes of {@link #ANIMATED_GLTF}, visible and then hidden, padded to 4 bytes.
     */
    private static final byte[] ANIMATED_VISIBILITY = {1, 0, 0, 0};

    /**
     * Folder where the files are created.
     */
    @TempDir
    Path folder;

    /**
     * Formats that are read.
     */
    enum Source {
        /**
         * OBJ with a material library and an image, names, vertex colours, lines and points.
         */
        OBJ,

        /**
         * ASCII PLY with normals, texture coordinates, colours with alpha, an extra attribute, an edge and a
         * texture.
         */
        PLY,

        /**
         * ASCII STL with two solids.
         */
        STL_ASCII,

        /**
         * Binary STL with facet colours.
         */
        STL_BINARY,

        /**
         * Binary version 3 with every kind of data.
         */
        BINARY_V3,

        /**
         * Binary version 2 with a material and a texture.
         */
        BINARY_V2,

        /**
         * JSON version 2 written from the binary version 3 source, with every kind of data.
         */
        JSON_V2,

        /**
         * JSON version 1 written from the binary version 3 source.
         */
        JSON_V1,

        /**
         * glTF binary (.glb) written from the binary version 3 source, with every kind of data.
         */
        GLTF,

        /**
         * 3MF written from the binary version 3 source, with every kind of data that 3MF holds.
         */
        THREE_MF,

        /**
         * 3DS with two named objects, smoothing groups, texture coordinates and two named materials, one of them
         * with a texture map whose image is next to the file.
         */
        THREE_DS,

        /**
         * USDZ package with a USDA layer, written from the binary version 3 source and read by {@link USDZReader}.
         */
        USDZ,

        /**
         * XYZ text file with colours, normals and intensity, written from a binary version 3 point cloud.
         */
        XYZ,

        /**
         * PCD with normals, colours with alpha and two attributes, written from a binary version 3 point cloud.
         */
        PCD,

        /**
         * LAS with colours and intensity, written from a binary version 3 point cloud.
         */
        LAS,

        /**
         * E57 with normals, colours and intensity, written from a binary version 3 point cloud.
         */
        E57,

        /**
         * OFF with normals, colours with alpha, two triangles and a line.
         */
        OFF,

        /**
         * Legacy VTK with normals, texture coordinates, an extra attribute, two triangles and a line.
         */
        VTK_LEGACY,

        /**
         * XML VTK written from the legacy source.
         */
        VTK_XML,

        /**
         * COLLADA with normals, texture coordinates, colours, a named node and a textured material.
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
     * Formats that are written, in the order of the columns of the table.
     */
    enum Target {
        /**
         * OBJ.
         */
        OBJ,

        /**
         * PLY, binary little-endian.
         */
        PLY,

        /**
         * ASCII STL.
         */
        STL_ASCII,

        /**
         * Binary STL.
         */
        STL_BINARY,

        /**
         * Binary version 3.
         */
        BINARY_V3,

        /**
         * Binary version 2.
         */
        BINARY_V2,

        /**
         * JSON version 2.
         */
        JSON,

        /**
         * JSON version 1.
         */
        JSON_V1,

        /**
         * glTF binary (.glb).
         */
        GLTF,

        /**
         * 3MF.
         */
        THREE_MF,

        /**
         * USDZ package with a USDC layer.
         */
        USDZ_USDC,

        /**
         * USDZ package with a USDA layer.
         */
        USDZ_USDA,

        /**
         * XYZ text file.
         */
        XYZ,

        /**
         * PCD with ASCII data.
         */
        PCD_ASCII,

        /**
         * PCD with binary data.
         */
        PCD_BINARY,

        /**
         * LAS.
         */
        LAS,

        /**
         * E57.
         */
        E57,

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
     * Structure-from-motion formats that are read, each one with cameras, two images, two coloured points and their
     * tracks.
     */
    enum SfMSource {
        /**
         * COLMAP text model, with a radial lens distortion.
         */
        COLMAP_TEXT,

        /**
         * COLMAP binary model, with a radial lens distortion.
         */
        COLMAP_BINARY,

        /**
         * VisualSfM NVM file, with a radial distortion that COLMAP cannot hold.
         */
        NVM,

        /**
         * Bundler file with its list of images.
         */
        BUNDLER,

        /**
         * Meshroom file with a pinhole camera.
         */
        MESHROOM
    }

    /**
     * Sources whose lines can be left out.
     */
    enum TriangleSource {
        /**
         * OBJ read without lines and points.
         */
        OBJ,

        /**
         * PLY read without edges.
         */
        PLY,

        /**
         * Binary version 3 without chunks of lines and points.
         */
        BINARY_V3
    }

    /**
     * Fixtures converted in the tests of real files.
     */
    enum Fixture {
        /**
         * OBJ with several materials.
         */
        POTRO("obj/potro.obj"),

        /**
         * PLY with colours.
         */
        PILAR("ply/pilarLittleEndian.ply"),

        /**
         * Binary STL.
         */
        PITCHER("stl/pitcher-bin.stl");

        /**
         * Name of the file.
         */
        private final String fileName;

        /**
         * Constructor.
         *
         * @param fileName name of the file.
         */
        Fixture(final String fileName) {
            this.fileName = fileName;
        }
    }

    /**
     * Checks that the features reported as lost are exactly the expected ones for every source and target.
     *
     * @param source format that is read.
     * @param target format that is written.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("pairs")
    void write_whenSourceAndTarget_reportsExpectedLostFeatures(final Source source, final Target target)
            throws Exception {
        final var expected = EXPECTED_LOST.get(source).get(target.ordinal());
        final var file = createSource(folder, source);

        if (expected == UNSUPPORTED) {
            assertThrows(GeometryDataException.class, () -> convert(file, target, true));
        } else {
            assertEquals(expected, convert(file, target, true).lost());
        }
    }

    /**
     * Checks that every row of the matrix has one cell for each target, and that the USDC and the USDA package lose
     * the same features, because both are written through the same description of the scene.
     *
     * @param source format that is read.
     */
    @ParameterizedTest
    @EnumSource(Source.class)
    void expectedLost_whenSource_hasSameCellsForUsdcAndUsdaTargets(final Source source) {
        final var row = EXPECTED_LOST.get(source);

        assertEquals(Target.values().length, row.size());
        assertEquals(row.get(Target.USDZ_USDC.ordinal()), row.get(Target.USDZ_USDA.ordinal()));
    }

    /**
     * Checks that a strict writer throws for a feature that the matrix marks as lost, and writes without failure
     * when nothing is lost.
     *
     * @param source format that is read.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @EnumSource(Source.class)
    void write_whenStrictAndSourceToAsciiStl_throwsOnlyIfSomethingIsLost(final Source source) throws Exception {
        final var file = createSource(folder, source);
        final var expected = EXPECTED_LOST.get(source).get(Target.STL_ASCII.ordinal());
        try (var reader = openSource(file, true)) {
            final var writer = new STLWriter(reader, folder.resolve("strict.stl").toFile());
            writer.setAsciiEnabled(true);
            writer.setStrict(true);

            if (expected.isEmpty()) {
                writer.write();
                assertTrue(writer.getLostFeatures().isEmpty());
            } else {
                final var exception = assertThrows(LostDataException.class, writer::write);
                assertTrue(expected.contains(exception.getFeature()));
            }
        }
    }

    /**
     * Checks the features lost by binary version 2 when the source has no lines.
     *
     * @param source format that is read.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @EnumSource(TriangleSource.class)
    void write_whenSourceWithoutLinesAndVersion2_reportsExpectedLostFeatures(final TriangleSource source)
            throws Exception {
        final var file = switch (source) {
            case OBJ -> createObj(folder);
            case PLY -> createPly(folder);
            case BINARY_V3 -> createV3(folder, false);
        };

        assertEquals(EXPECTED_LOST_TO_VERSION_2.get(source), convert(file, Target.BINARY_V2, false).lost());
    }

    /**
     * Checks that the triangles of the source are read back from the output within a tolerance, with the normals,
     * colours and texture coordinates that the target holds. When the source or the target is a point cloud format,
     * which holds no triangles (Gaussian splats included), the vertices of all the chunks are compared instead.
     *
     * @param source format that is read.
     * @param target format that is written.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("readablePairs")
    void write_whenSourceAndTarget_readsBackTheGeometry(final Source source, final Target target) throws Exception {
        final var file = createSource(folder, source);
        if (isPointCloud(source) || isPointCloud(target)) {
            assertVerticesKept(source, target, file);
            return;
        }
        final var expected = corners(file);

        final var result = convert(file, target, true);

        final var actual = corners(result.output());
        assertFalse(expected.isEmpty());
        assertEquals(expected.size(), actual.size());
        for (var i = 0; i < expected.size(); i++) {
            assertCornerEquals(expected.get(i), actual.get(i));
        }
    }

    /**
     * Checks that the triangle count and the bounding box of real files are kept by OBJ, PLY and STL.
     *
     * @param fixture file that is converted.
     * @param target  format that is written.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("fixtureConversions")
    void write_whenFixture_keepsTriangleCountAndBoundingBox(final Fixture fixture, final Target target)
            throws Exception {
        for (final var name : POTRO_FILES) {
            final var source = TestFiles.get(name);
            Files.copy(source.toPath(), folder.resolve(source.getName()), StandardCopyOption.REPLACE_EXISTING);
        }
        final var source = TestFiles.get(fixture.fileName);
        final var copy = folder.resolve(source.getName());
        final var file = fixture == Fixture.POTRO ? copy
                : Files.copy(source.toPath(), copy, StandardCopyOption.REPLACE_EXISTING);
        final var expected = Summary.of(file.toFile());

        final var result = convert(file.toFile(), target, true);

        final var actual = Summary.of(result.output());
        assertTrue(expected.triangles > 0);
        if (isPointCloud(target)) {
            assertEquals(expected.vertices, actual.vertices);
            assertArrayEquals(expected.box, actual.box, POINT_ERROR);
        } else {
            assertEquals(expected.triangles, actual.triangles);
            assertArrayEquals(expected.box, actual.box, ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks that a binary version 3 point cloud converted to a point cloud format and back to binary version 3 keeps
     * its coordinates, except what the mapping of the format changes: LAS holds no normals, only PCD keeps the alpha
     * of the colours and the attribute that is not the intensity, and the name of the chunk is lost.
     *
     * @param target point cloud format.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @EnumSource(value = Target.class, names = {"XYZ", "PCD_ASCII", "PCD_BINARY", "LAS", "E57"})
    void write_whenBinaryToPointCloudToBinary_keepsDataExceptWhatTheMappingChanges(final Target target)
            throws Exception {
        final var source = createPointsV3(folder);
        final var cloud = convert(source, target, true).output();
        final var back = folder.resolve("back.bin").toFile();

        writeBinary(cloud, back, listener(folder.toFile()));

        final var expected = readPoints(source);
        final var actual = readPoints(back);
        assertEquals(CLOUD_POINTS, expected.size());
        assertEquals(expected.size(), actual.size());
        final var pcd = target == Target.PCD_ASCII || target == Target.PCD_BINARY;
        for (var i = 0; i < expected.size(); i++) {
            final var e = expected.get(i);
            final var a = actual.get(i);
            assertArrayEquals(e.position(), a.position(), POINT_ERROR);
            if (target == Target.LAS) {
                assertNull(a.normal());
            } else {
                assertArrayEquals(e.normal(), a.normal(), ABSOLUTE_ERROR);
            }
            assertArrayEquals(e.color(), a.color());
            assertEquals(pcd ? COLOR_COMPONENTS : XYZ, a.colorComponents());
            if (pcd) {
                assertEquals(e.alpha(), a.alpha());
            }
            assertEquals(e.intensity(), a.intensity(), ABSOLUTE_ERROR);
            if (pcd) {
                assertEquals(e.confidence(), a.confidence(), ABSOLUTE_ERROR);
            } else {
                assertTrue(Float.isNaN(a.confidence()));
            }
        }
    }

    /**
     * Checks that a point cloud with coordinates of a UTM zone, which a {@code float} cannot hold, keeps its
     * precision through every point cloud format: the coordinates read back plus the origin of the reader are the
     * global coordinates that were written.
     *
     * @param target point cloud format.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @EnumSource(value = Target.class, names = {"XYZ", "PCD_ASCII", "PCD_BINARY", "LAS", "E57"})
    void write_whenBinaryWithUtmOriginToPointCloud_readsBackValuePlusOrigin(final Target target) throws Exception {
        final var source = createPointsV3(folder);
        final var utm = folder.resolve("utm.las").toFile();
        try (var reader = openSource(source, true)) {
            final var writer = new LASWriter(reader, utm);
            writer.setOrigin(UTM_ORIGIN[0], UTM_ORIGIN[1], UTM_ORIGIN[2]);
            writer.write();
        }

        final var cloud = convert(utm, target, true).output();

        final var expected = readGlobalPoints(source, new double[XYZ]);
        final var actual = readGlobalPoints(cloud, null);
        assertEquals(CLOUD_POINTS, actual.size());
        for (var i = 0; i < CLOUD_POINTS; i++) {
            for (var j = 0; j < XYZ; j++) {
                assertEquals(expected.get(i)[j] + UTM_ORIGIN[j], actual.get(i)[j], GLOBAL_ERROR);
            }
        }
    }

    /**
     * Checks that a point cloud with UTM coordinates read by a reader has an origin with the easting and northing, so
     * the coordinates of its chunks keep their resolution.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenUtmPointCloud_hasNonZeroOrigin() throws Exception {
        final var source = createPointsV3(folder);
        final var utm = folder.resolve("utm.las").toFile();
        try (var reader = openSource(source, true)) {
            final var writer = new LASWriter(reader, utm);
            writer.setOrigin(UTM_ORIGIN[0], UTM_ORIGIN[1], UTM_ORIGIN[2]);
            writer.write();
        }

        try (var reader = (PointCloudReader) openSource(utm, true)) {
            final var iterator = reader.read();
            assertTrue(iterator.hasNext());
            iterator.next();
            final var origin = reader.getOrigin();
            assertEquals(UTM_ORIGIN[0], origin[0], 1.0);
            assertEquals(UTM_ORIGIN[1], origin[1], 1.0);
            // the height is below 10 000 m, where a float still resolves 1 mm, so it is not shifted
            assertEquals(0.0, origin[2], 0.0);
        }
    }

    /**
     * Checks that a binary version 3 file converted to JSON version 2 and back to binary version 3 gives the same bytes
     * as the conversion of the original, with several chunks, shared materials, textures, names, attributes, a
     * transform, and 16 and 32-bit indices, with numbers in plain text and in base64.
     *
     * @param base64 true to write the arrays in base64.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void write_whenBinaryToJsonToBinary_givesSameBytes(final boolean base64) throws Exception {
        final var source = createRichV3(folder, false);
        final var direct = folder.resolve("direct.bin").toFile();
        final var json = folder.resolve("round.json").toFile();
        final var back = folder.resolve("back.bin").toFile();
        final var listener = listener(folder.toFile());

        writeBinary(source, direct, listener);
        try (var reader = openSource(source, true); var stream = new FileOutputStream(json)) {
            final var writer = new JsonWriter(reader, stream, listener);
            writer.setBase64ArraysEnabled(base64);
            writer.write();
            assertTrue(writer.getLostFeatures().isEmpty());
        }
        writeBinary(json, back, listener);

        assertArrayEquals(Files.readAllBytes(direct.toPath()), Files.readAllBytes(back.toPath()));
    }

    /**
     * Checks that infinite values, which are written as {@code null} in plain text and kept in base64, survive the
     * round trip to JSON with base64 arrays.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenBinaryWithInfiniteValuesToJsonBase64ToBinary_givesSameBytes() throws Exception {
        final var source = createRichV3(folder, true);
        final var direct = folder.resolve("direct.bin").toFile();
        final var json = folder.resolve("round.json").toFile();
        final var back = folder.resolve("back.bin").toFile();
        final var listener = listener(folder.toFile());

        writeBinary(source, direct, listener);
        try (var reader = openSource(source, true); var stream = new FileOutputStream(json)) {
            final var writer = new JsonWriter(reader, stream, listener);
            writer.setBase64ArraysEnabled(true);
            writer.write();
        }
        writeBinary(json, back, listener);

        assertArrayEquals(Files.readAllBytes(direct.toPath()), Files.readAllBytes(back.toPath()));
    }

    /**
     * Checks that a binary version 3 file converted to glTF and back to binary version 3 keeps its data, except what
     * the mapping of glTF changes: the transform is applied to the coordinates and normals, only one set of colours
     * is written (the float one, which replaces the one from 0 to 255), and V is flipped twice, so it is equal within
     * the precision of {@code float}.
     *
     * @param mode storage mode of the glTF file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @EnumSource(GLTFStorageMode.class)
    void write_whenBinaryToGltfToBinary_keepsDataExceptWhatTheMappingChanges(final GLTFStorageMode mode)
            throws Exception {
        final var source = createRichV3(folder, false);
        final var gltf = folder.resolve("round" + (mode == GLTFStorageMode.GLB ? ".glb" : ".gltf")).toFile();
        final var back = folder.resolve("back.bin").toFile();
        final var listener = listener(folder.toFile());

        try (var reader = openSource(source, true)) {
            final var writer = new GLTFWriter(reader, gltf, listener);
            writer.setStorageMode(mode);
            writer.write();
            assertEquals(lost(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.VERTEX_COLORS),
                    writer.getLostFeatures());
        }
        writeBinary(gltf, back, listener);

        final var expected = readChunks(source);
        final var actual = readChunks(back);
        assertEquals(expected.size(), actual.size());
        for (var i = 0; i < expected.size(); i++) {
            assertChunkKeptThroughGltf(expected.get(i), actual.get(i));
        }
    }

    /**
     * Checks that a binary version 3 file converted to 3MF and back to binary version 3 keeps its triangles, names and
     * 8-bit colours, except what the mapping of 3MF changes: the transform is applied to the coordinates (the reader
     * applies the transforms), normals, extra attributes, lines, points and the second set of texture coordinates are
     * not written, the textures of the source are not images that 3MF can hold, so their coordinates are lost with
     * them, and the colours with float components are written as 8-bit ones, which are those that the source has.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenBinaryToThreeMfToBinary_keepsDataExceptWhatTheMappingChanges() throws Exception {
        final var source = createRichV3(folder, false);
        final var threeMf = folder.resolve("round.3mf").toFile();
        final var back = folder.resolve("back.bin").toFile();
        final var listener = listener(folder.toFile());

        try (var reader = openSource(source, true)) {
            final var writer = new ThreeMFWriter(reader, threeMf, listener);
            writer.write();
            assertEquals(lost(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                            GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                            GeometryFeature.POINTS, GeometryFeature.LINES, GeometryFeature.EXTRA_ATTRIBUTES,
                            GeometryFeature.MATERIALS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                    writer.getLostFeatures());
        }
        writeBinary(threeMf, back, listener);

        final var expected = readChunks(source).stream()
                .filter(chunk -> chunk.getPrimitiveType() == PrimitiveType.TRIANGLES).toList();
        final var actual = readChunks(back);
        assertFalse(actual.isEmpty());
        for (final var chunk : actual) {
            assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
            assertFalse(chunk.isTransformAvailable());
            assertFalse(chunk.isNormalsDataAvailable());
            assertFalse(chunk.isTextureCoordinatesDataAvailable());
            assertFalse(chunk.isSecondTextureCoordinatesDataAvailable());
            assertFalse(chunk.isFloatColorDataAvailable());
            assertTrue(chunk.getVertexAttributes().isEmpty());
        }
        assertEquals(names(expected), names(actual));
        for (final var name : names(expected)) {
            final var expectedCorners = cornersOf(expected, name);
            final var actualCorners = cornersOf(actual, name);
            assertEquals(expectedCorners.size(), actualCorners.size());
            for (var i = 0; i < expectedCorners.size(); i++) {
                assertCornerEquals(expectedCorners.get(i), actualCorners.get(i));
                assertEquals(expectedCorners.get(i).color() != null, actualCorners.get(i).color() != null);
            }
        }
    }

    /**
     * Checks that a binary version 3 file converted to USDA and back to binary version 3 keeps its data, except what
     * the mapping of USD changes: the transform is applied to the coordinates by the reader, the source has no normals
     * in chunks of lines, and Phong materials are converted to physically based ones and reported as lost.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenBinaryToUsdaToBinary_keepsDataExceptWhatTheMappingChanges() throws Exception {
        final var source = createRichV3(folder, false);
        final var usdz = folder.resolve("round.usdz").toFile();
        final var back = folder.resolve("back.bin").toFile();
        final var listener = listener(folder.toFile());

        try (var reader = openSource(source, true)) {
            final var writer = new USDZWriter(reader, usdz, listener);
            writer.setLayerEncoding(USDLayerEncoding.USDA);
            writer.write();
            assertEquals(lost(GeometryFeature.MATERIALS, GeometryFeature.TEXTURES, GeometryFeature.VERTEX_COLORS),
                    writer.getLostFeatures());
        }
        writeBinary(usdz, back, listener);

        final var expected = readChunks(source);
        final var actual = readChunks(back);
        final var wideExpected = expected.stream().filter(chunk -> "wide".equals(nameOf(chunk))).toList();
        final var wideActual = actual.stream().filter(chunk -> "wide".equals(nameOf(chunk))).toList();
        final var otherExpected = expected.stream().filter(chunk -> !"wide".equals(nameOf(chunk))).toList();
        final var otherActual = actual.stream().filter(chunk -> !"wide".equals(nameOf(chunk))).toList();
        assertEquals(otherExpected.size(), otherActual.size());
        for (var i = 0; i < otherExpected.size(); i++) {
            assertChunkKeptThroughUsda(otherExpected.get(i), otherActual.get(i));
        }
        // the chunk with more vertices than the reader keeps in one chunk is read back in several ones
        assertEquals(1, wideExpected.size());
        assertTrue(wideActual.size() > 1);
        assertEquals(wideExpected.get(0).getVerticesCoordinatesData().length,
                wideActual.stream().mapToInt(chunk -> chunk.getVerticesCoordinatesData().length).sum());
    }

    /**
     * Checks that every structure-from-motion source is converted to every other target format, and that the
     * cameras are always reported as lost, because those formats cannot hold them.
     *
     * @param source format that is read.
     * @param target format that is written.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("sfmPairs")
    void write_whenSfMSourceAndTarget_reportsExpectedLostFeatures(final SfMSource source, final Target target)
            throws Exception {
        final var expected = EXPECTED_LOST_SFM.get(source).get(target.ordinal());
        final var file = createSfMSource(folder.resolve(SFM_FOLDER), source);

        assertEquals(expected, convert(file, target, true).lost());
    }

    /**
     * Checks that every row of the structure-from-motion matrix has one cell for each target.
     *
     * @param source format that is read.
     */
    @ParameterizedTest
    @EnumSource(SfMSource.class)
    void expectedLostSfM_whenSource_hasOneCellForEachTarget(final SfMSource source) {
        assertEquals(Target.values().length, EXPECTED_LOST_SFM.get(source).size());
    }

    /**
     * Checks the features that the COLMAP writer reports as lost for every structure-from-motion source and storage
     * mode.
     *
     * @param source format that is read.
     * @param mode   storage mode of the model that is written.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("sfmColmapPairs")
    void write_whenSfMSourceToColmap_reportsExpectedLostFeatures(final SfMSource source,
                                                                  final COLMAPStorageMode mode) throws Exception {
        final var file = createSfMSource(folder.resolve(SFM_FOLDER), source);

        assertEquals(EXPECTED_LOST_TO_COLMAP.get(source), convertToColmap(file, mode).lost());
    }

    /**
     * Checks that the model written by the COLMAP writer holds the cameras, the images and the points of every
     * structure-from-motion source, and that COLMAP storage modes can be read back.
     *
     * @param source format that is read.
     * @param mode   storage mode of the model that is written.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("sfmColmapPairs")
    void write_whenSfMSourceToColmap_readsBackCamerasImagesAndPoints(final SfMSource source,
                                                                      final COLMAPStorageMode mode)
            throws Exception {
        final var file = createSfMSource(folder.resolve(SFM_FOLDER), source);

        final var result = convertToColmap(file, mode);

        try (var reader = new COLMAPReader(new File(result.output(), "cameras" + mode.getExtension()))) {
            assertEquals(SFM_COUNT, reader.getImageCount());
            assertEquals(SFM_COUNT, reader.getPointCount());
            assertFalse(reader.getCameras().isEmpty());
            try (var images = reader.images()) {
                assertEquals(SFM_FIRST_IMAGE, new File(images.next().getName()).getName());
            }
        }
    }

    /**
     * Checks that a strict COLMAP writer fails with a {@link LostDataException} when the source has a lens distortion
     * that COLMAP cannot hold, and not otherwise.
     *
     * @param source format that is read.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @EnumSource(SfMSource.class)
    void write_whenStrictSfMSourceToColmap_throwsOnlyIfSomethingIsLost(final SfMSource source) throws Exception {
        final var file = createSfMSource(folder.resolve(SFM_FOLDER), source);

        try (var reader = GeometryReader.create(file)) {
            final var writer = new COLMAPWriter((SfMReader) reader, folder.resolve(COLMAP_OUTPUT_FOLDER).toFile());
            writer.setStrict(true);
            if (EXPECTED_LOST_TO_COLMAP.get(source).isEmpty()) {
                writer.write();
                assertTrue(writer.getLostFeatures().isEmpty());
            } else {
                assertThrows(LostDataException.class, writer::write);
            }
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
        final var source = createSource(folder, Source.X3D);
        final var sourceFolder = source.getParentFile();
        final var listener = listener(sourceFolder);
        final var gltf = folder.resolve("out.gltf").toFile();

        try (var reader = GeometryReader.create(source)) {
            final var writer = new GLTFWriter(reader, gltf, listener);
            writer.write();

            assertFalse(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }

        final var json = Files.readString(gltf.toPath(), StandardCharsets.UTF_8);
        assertTrue(json.contains("\"images\""));
        assertTrue(json.contains(IMAGE_NAME));
    }

    /**
     * Checks that a scene with node animation, a skin, a morph target, a camera, an animated colour and an animated
     * visibility gives the same poses at several times after converting glTF to binary, to JSON and to binary again.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenAnimatedGltfGoesThroughBinaryAndJson_keepsScenePoses() throws Exception {
        final var source = createAnimatedGltf(folder);

        assertSceneKeptThroughBinaryAndJson(source);
    }

    /**
     * Checks that the scenes of glTF samples give the same poses at several times after converting glTF to binary, to
     * JSON and to binary again.
     *
     * @param name sample to be converted.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"gltf/RiggedSimple.glb", "gltf/RiggedFigure.glb", "gltf/SimpleSkin.gltf",
        "gltf/AnimatedMorphCube.glb", "gltf/SimpleMorph.gltf", "gltf/BoxAnimated.glb",
        "gltf/InterpolationTest.glb", "gltf/AnimatedColorsCube.glb", "gltf/CubeVisibility.glb"})
    void write_whenGltfSampleGoesThroughBinaryAndJson_keepsScenePoses(final String name) throws Exception {
        final var source = TestFiles.get(name);

        assertSceneKeptThroughBinaryAndJson(source);
    }

    /**
     * Checks that a scene with node animation, a skin, a morph target, a camera, an animated colour and an animated
     * visibility, stored in glTF, binary version 3 and JSON version 2 in any order, has the same poses, and the same
     * skinned and morphed vertices, at several times.
     *
     * @param order order of the formats.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("sceneStorageOrders")
    void write_whenAnimatedGltfGoesThroughGltfBinaryAndJson_keepsScene(final List<SceneStorage> order)
            throws Exception {
        final var source = createAnimatedGltf(folder);

        assertSceneKeptThrough(source, order);
    }

    /**
     * Checks that the scenes of glTF samples, stored in glTF, binary version 3 and JSON version 2 in any order, have
     * the same poses, and the same skinned and morphed vertices, at several times.
     *
     * @param name  sample to be converted.
     * @param order order of the formats.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("gltfSamplesAndSceneStorageOrders")
    void write_whenGltfSampleGoesThroughGltfBinaryAndJson_keepsScene(final String name,
                                                                     final List<SceneStorage> order)
            throws Exception {
        assertSceneKeptThrough(TestFiles.get(name), order);
    }

    /**
     * Checks that a scene that has every kind of element, stored in glTF, binary version 3 and JSON version 2 in any
     * order, keeps the world positions of its vertices at several times of each animation. glTF does not hold names of
     * chunks, lists of operations or every animated property, so only the positions of the vertices, which it holds,
     * are compared. Chunks are matched by their material, skin and morph targets.
     *
     * @param order order of the formats.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("sceneStorageOrders")
    void write_whenSceneSamplesGoesThroughGltfBinaryAndJson_keepsVertexPositions(final List<SceneStorage> order)
            throws Exception {
        final var scene = SceneSamples.scene();
        final var chunks = SceneSamples.chunks(scene);
        var reader = SceneTestSources.source(scene, chunks);
        var readScene = scene;
        File file = null;
        for (final var storage : order) {
            file = folder.resolve("samples-" + storage.ordinal() + storage.extension).toFile();
            try (final var input = reader) {
                storage.write(input, readScene, file);
            }
            reader = animatedReader(storage, file);
            SceneTestSources.readAll(reader);
            readScene = ((AnimatableReader) reader).getScene();
        }

        final List<DataChunk> actual;
        try (final var input = reader) {
            actual = SceneTestSources.readAll(input);
            readScene = ((AnimatableReader) input).getScene();
        }
        assertEquals(chunks.size(), actual.size());
        // the last animation has no channels, and glTF needs one
        assertEquals(scene.getAnimations().size() - 1, readScene.getAnimations().size());
        var largest = 0.0;
        for (var animation = 0; animation < readScene.getAnimations().size(); animation++) {
            final var duration = scene.getAnimations().get(animation).getDuration();
            for (var i = 0; i <= SCENE_TIME_SAMPLES; i++) {
                final var time = duration * i / SCENE_TIME_SAMPLES;
                final var expected = worldVertices(scene, chunks, animation, time);
                final var found = worldVertices(readScene, actual, animation, time);
                final var size = sizeOf(expected);
                for (var c = 0; c < actual.size(); c++) {
                    final var key = chunkKey(readScene, actual.get(c));
                    var error = Double.POSITIVE_INFINITY;
                    for (var e = 0; e < chunks.size(); e++) {
                        if (key.equals(chunkKey(scene, chunks.get(e)))) {
                            error = Math.min(error, distance(expected.get(e), found.get(c)));
                        }
                    }
                    largest = Math.max(largest, error / size);
                }
            }
        }
        assertTrue(largest <= GLTF_RESAMPLING_ERROR, "measured relative error " + largest);
    }

    /**
     * Checks that a COLLADA file with operation lists and channels of every interpolation, written as glTF, evaluates
     * to the same world positions of its vertices (of points placed by its nodes if it has no geometry) within {@link #GLTF_RESAMPLING_ERROR}. The vertices of a node with shear are not
     * compared, because glTF cannot hold shear and it is reported as {@link GeometryFeature#SCENE_HIERARCHY}.
     *
     * @param name     file to be converted.
     * @param shear    name of the node with shear, or an empty string.
     * @param expected features that the writer must report, separated by spaces.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"collada/authored-animated-hierarchy.dae, skewed, NAMES SCENE_HIERARCHY",
        "collada/authored-animated-scene.dae, '', ''", "collada/authored-animation-targets.dae, '', ''",
        "collada/authored-skeleton.dae, '', ''", "collada/authored-skinned-morphed.dae, '', ''"})
    void write_whenColladaSceneToGltf_keepsWorldPositions(final String name, final String shear,
                                                          final String expected) throws Exception {
        final var source = TestFiles.get(name);
        final var output = folder.resolve("collada.glb").toFile();
        try (final var reader = SceneTestSources.animatedReader(source)) {
            SceneTestSources.readAll(reader);
            final var writer = new GLTFWriter(reader, output);
            writer.setStorageMode(GLTFStorageMode.GLB);
            writer.setScene(((AnimatableReader) reader).getScene());
            writer.write();

            final var lost = EnumSet.noneOf(GeometryFeature.class);
            Stream.of(expected.split(" ")).filter(value -> !value.isEmpty()).map(GeometryFeature::valueOf)
                    .forEach(lost::add);
            assertEquals(lost, writer.getLostFeatures());
        }

        final Scene scene;
        final List<DataChunk> chunks;
        try (final var reader = SceneTestSources.animatedReader(source)) {
            chunks = SceneTestSources.readAll(reader);
            scene = ((AnimatableReader) reader).getScene();
        }
        final Scene readScene;
        final List<DataChunk> actual;
        try (final var reader = SceneTestSources.animatedReader(output)) {
            actual = SceneTestSources.readAll(reader);
            readScene = ((AnimatableReader) reader).getScene();
        }

        assertEquals(chunks.size(), actual.size());
        assertEquals(scene.getAnimations().size(), readScene.getAnimations().size());
        var error = 0.0;
        var size = 0.0;
        for (var animation = 0; animation < scene.getAnimations().size(); animation++) {
            for (final var time : sampleTimes(scene.getAnimations().get(animation))) {
                final var positions = chunks.isEmpty() ? worldNodePoints(scene, animation, time)
                        : worldVertices(scene, chunks, animation, time);
                final var found = chunks.isEmpty() ? worldNodePoints(readScene, animation, time)
                        : worldVertices(readScene, actual, animation, time);
                size = Math.max(size, sizeOf(positions));
                assertEquals(positions.size(), found.size());
                for (var i = 0; i < positions.size(); i++) {
                    final var node = chunks.isEmpty() ? scene.getNode(i) : chunks.get(i).getNode();
                    final var path = pathOf(node);
                    assertEquals(path, pathOf(chunks.isEmpty() ? readScene.getNode(i) : actual.get(i).getNode()));
                    if (shear.isEmpty() || !path.endsWith(shear)) {
                        error = Math.max(error, distance(positions.get(i), found.get(i)));
                    }
                }
            }
        }
        assertTrue(error / size <= GLTF_RESAMPLING_ERROR, "measured relative error " + error / size);
    }

    /**
     * Gets every order of the formats that store scenes.
     *
     * @return the six orders.
     */
    private static Stream<List<SceneStorage>> sceneStorageOrders() {
        final var formats = SceneStorage.values();
        return Stream.of(formats).flatMap(first -> Stream.of(formats).filter(second -> second != first)
                .flatMap(second -> Stream.of(formats).filter(third -> third != first && third != second)
                        .map(third -> List.of(first, second, third))));
    }

    /**
     * Gets every animated glTF sample with every order of the formats that store scenes.
     *
     * @return arguments of the test.
     */
    private static Stream<Arguments> gltfSamplesAndSceneStorageOrders() {
        return Stream.of("gltf/RiggedSimple.glb", "gltf/RiggedFigure.glb", "gltf/SimpleSkin.gltf",
                        "gltf/AnimatedMorphCube.glb", "gltf/SimpleMorph.gltf", "gltf/BoxAnimated.glb",
                        "gltf/InterpolationTest.glb", "gltf/AnimatedColorsCube.glb", "gltf/CubeVisibility.glb")
                .flatMap(name -> sceneStorageOrders().map(order -> Arguments.of(name, order)));
    }

    /**
     * Converts an animated glTF file to each format in turn and checks the poses of the last one, and the positions of
     * its vertices at several times, against those of the source.
     *
     * @param source animated file.
     * @param order  formats in which the scene is stored.
     * @throws Exception if something fails.
     */
    private void assertSceneKeptThrough(final File source, final List<SceneStorage> order) throws Exception {
        final Scene scene;
        final List<DataChunk> chunks;
        try (final var reader = SceneTestSources.animatedReader(source)) {
            chunks = SceneTestSources.readAll(reader);
            scene = ((AnimatableReader) reader).getScene();
        }

        var file = source;
        var reader = SceneTestSources.animatedReader(source);
        for (final var storage : order) {
            file = folder.resolve("scene-" + storage.ordinal() + storage.extension).toFile();
            try (final var input = reader) {
                SceneTestSources.readAll(input);
                storage.write(input, ((AnimatableReader) input).getScene(), file);
            }
            reader = animatedReader(storage, file);
        }

        try (final var input = reader) {
            final var actual = SceneTestSources.readAll(input);
            final var actualScene = ((AnimatableReader) input).getScene();

            // glTF gives a material to the chunks that have none, to replace its metallic default
            final var added = chunks.stream().anyMatch(chunk -> chunk.getMaterial() == null) ? 1 : 0;
            SceneSamples.assertSamePosesWithAddedMaterials(scene, actualScene, added);
            assertEquals(chunks.size(), actual.size());
            for (var animation = 0; animation < scene.getAnimations().size(); animation++) {
                for (final var time : sampleTimes(scene.getAnimations().get(animation))) {
                    final var expected = worldVertices(scene, chunks, animation, time);
                    final var found = worldVertices(actualScene, actual, animation, time);
                    final var size = sizeOf(expected);
                    for (var i = 0; i < actual.size(); i++) {
                        final var error = distance(expected.get(i), found.get(i)) / size;
                        assertTrue(error <= EXACT_SCENE_ERROR, "relative error " + error + " at " + time);
                    }
                }
            }
        }
    }

    /**
     * Gets the times at which an animation is compared: evenly spaced ones and those of its keyframes.
     *
     * @param animation animation.
     * @return times in seconds.
     */
    private static List<Double> sampleTimes(final Animation animation) {
        final var result = new ArrayList<Double>();
        for (var i = 0; i <= SCENE_TIME_SAMPLES; i++) {
            result.add(animation.getDuration() * i / SCENE_TIME_SAMPLES);
        }
        for (final var channel : animation.getChannels()) {
            for (final var time : channel.getTimes()) {
                result.add(time);
            }
        }
        return result;
    }

    /**
     * Gets the world positions of the vertices of each chunk at a time of an animation, morphed and skinned on the CPU.
     *
     * @param scene     scene of the chunks.
     * @param chunks    chunks with their nodes.
     * @param animation index of the animation.
     * @param time      time in seconds.
     * @return positions of each chunk.
     * @throws Exception if the vertices cannot be deformed.
     */
    private static List<float[]> worldVertices(final Scene scene, final List<DataChunk> chunks, final int animation,
                                               final double time) throws Exception {
        final var pose = new ScenePose(scene);
        new AnimationSampler(scene, scene.getAnimations().get(animation)).sample(time, pose);
        final var result = new ArrayList<float[]>();
        final var matrix = new float[MATRIX_ELEMENTS];
        for (final var chunk : chunks) {
            var positions = chunk.getVerticesCoordinatesData().clone();
            if (chunk.getSkin() != null) {
                new ChunkSkinner().skin(chunk, pose, positions, 0, null, 0);
            } else {
                if (chunk.areMorphTargetsAvailable()) {
                    new ChunkMorpher().morph(chunk, pose, positions, 0, null, 0);
                }
                pose.getGlobalMatrix(chunk.getNode().getIndex(), matrix, 0);
                positions = placed(matrix, positions);
            }
            result.add(positions);
        }
        return result;
    }

    /**
     * Gets the world positions of {@link #NODE_POINTS} placed by each node at a time of an animation.
     *
     * @param scene     scene.
     * @param animation index of the animation.
     * @param time      time in seconds.
     * @return positions for each node.
     */
    private static List<float[]> worldNodePoints(final Scene scene, final int animation, final double time) {
        final var pose = new ScenePose(scene);
        new AnimationSampler(scene, scene.getAnimations().get(animation)).sample(time, pose);
        final var result = new ArrayList<float[]>();
        final var matrix = new float[MATRIX_ELEMENTS];
        for (var i = 0; i < scene.getNodeCount(); i++) {
            pose.getGlobalMatrix(i, matrix, 0);
            result.add(placed(matrix, NODE_POINTS));
        }
        return result;
    }

    /**
     * Transforms points with a matrix.
     *
     * @param matrix    affine matrix in column-major order.
     * @param positions coordinates of the points.
     * @return transformed coordinates.
     */
    private static float[] placed(final float[] matrix, final float[] positions) {
        final var result = new float[positions.length];
        for (var i = 0; i < positions.length; i += XYZ) {
            for (var row = 0; row < XYZ; row++) {
                var value = matrix[(XYZ + 1) * XYZ + row];
                for (var column = 0; column < XYZ; column++) {
                    value += matrix[(XYZ + 1) * column + row] * positions[i + column];
                }
                result[i + row] = value;
            }
        }
        return result;
    }

    /**
     * Gets the diagonal of the bounding box of the vertices of every chunk.
     *
     * @param chunks positions of each chunk.
     * @return size of the scene.
     */
    private static double sizeOf(final List<float[]> chunks) {
        final var min = new double[XYZ];
        final var max = new double[XYZ];
        Arrays.fill(min, Double.POSITIVE_INFINITY);
        Arrays.fill(max, Double.NEGATIVE_INFINITY);
        for (final var positions : chunks) {
            for (var i = 0; i < positions.length; i++) {
                min[i % XYZ] = Math.min(min[i % XYZ], positions[i]);
                max[i % XYZ] = Math.max(max[i % XYZ], positions[i]);
            }
        }
        return Math.sqrt(Math.pow(max[0] - min[0], 2) + Math.pow(max[1] - min[1], 2)
                + Math.pow(max[2] - min[2], 2));
    }

    /**
     * Gets the largest distance between the vertices with the same index of two arrays of positions.
     *
     * @param first  positions.
     * @param second other positions.
     * @return largest distance, or infinity if the arrays have different lengths.
     */
    private static double distance(final float[] first, final float[] second) {
        if (first.length != second.length) {
            return Double.POSITIVE_INFINITY;
        }
        var result = 0.0;
        for (var i = 0; i < first.length; i += XYZ) {
            result = Math.max(result, Math.sqrt(Math.pow(first[i] - second[i], 2)
                    + Math.pow(first[i + 1] - second[i + 1], 2) + Math.pow(first[i + 2] - second[i + 2], 2)));
        }
        return result;
    }

    /**
     * Gets what identifies a chunk of the sample scene when its name is lost.
     *
     * @param scene scene of the chunk.
     * @param chunk chunk.
     * @return material, skin and morph targets of the chunk.
     */
    private static String chunkKey(final Scene scene, final DataChunk chunk) {
        return scene.getMaterialIndex(chunk.getMaterial()) + " " + (chunk.getSkin() != null) + " "
                + chunk.areMorphTargetsAvailable();
    }

    /**
     * Gets the names of a node and of its ancestors.
     *
     * @param node node.
     * @return path of the node.
     */
    private static String pathOf(final SceneNode node) {
        return node.getParent() == null ? String.valueOf(node.getName())
                : pathOf(node.getParent()) + "/" + node.getName();
    }

    /**
     * Creates a reader of a file that stores a scene, with animated reading enabled.
     *
     * @param storage format of the file.
     * @param file    file to be read.
     * @return the reader.
     * @throws Exception if the reader cannot be created.
     */
    private static GeometryReader animatedReader(final SceneStorage storage, final File file) throws Exception {
        final var reader = switch (storage) {
            case GLTF -> new GLTFReader(file);
            case BINARY_V3 -> new BinaryReader(file);
            case JSON_V2 -> new JsonReader(file);
        };
        ((AnimatableReader) reader).setAnimationEnabled(true);
        return reader;
    }

    /**
     * Gets the name of a chunk.
     *
     * @param chunk chunk to be read.
     * @return name, or null when it has none.
     */
    private static String nameOf(final DataChunk chunk) {
        return chunk.isNameAvailable() ? chunk.getName() : null;
    }

    /**
     * Gets the names of the chunks.
     *
     * @param chunks chunks to be read.
     * @return names of the chunks.
     */
    private static Set<String> names(final List<DataChunk> chunks) {
        final var result = new HashSet<String>();
        for (final var chunk : chunks) {
            result.add(chunk.isNameAvailable() ? chunk.getName() : "");
        }
        return result;
    }

    /**
     * Reads, in order, the corners of the triangles of the chunks with a name, with their transforms applied.
     *
     * @param chunks chunks to be read.
     * @param name   name of the chunks.
     * @return corners of the triangles.
     */
    private static List<Corner> cornersOf(final List<DataChunk> chunks, final String name) {
        final var result = new ArrayList<Corner>();
        for (final var original : chunks) {
            if (!name.equals(original.isNameAvailable() ? original.getName() : "")) {
                continue;
            }
            final var chunk = original.isTransformAvailable() ? original.withTransformApplied() : original;
            final var count = chunk.isIndicesDataAvailable() ? chunk.getIndicesData().length
                    : chunk.getVerticesCoordinatesData().length / XYZ;
            for (var i = 0; i < count; i++) {
                result.add(cornerOf(chunk, chunk.isIndicesDataAvailable() ? chunk.getIndicesData()[i] : i));
            }
        }
        return result;
    }

    /**
     * Writes a glTF file with the features of {@link #ANIMATED_GLTF}.
     *
     * @param dir folder of the file.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private static File createAnimatedGltf(final Path dir) throws IOException {
        final var buffer = ByteBuffer.allocate(ANIMATED_GLTF_BUFFER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        putFloats(buffer, ANIMATED_POSITIONS);
        buffer.put(ANIMATED_JOINTS);
        putFloats(buffer, ANIMATED_WEIGHTS);
        putFloats(buffer, ANIMATED_DELTAS);
        for (final var index : ANIMATED_INDICES) {
            buffer.putShort(index);
        }
        putFloats(buffer, ANIMATED_KEYFRAMES);
        buffer.put(ANIMATED_VISIBILITY);

        return writeText(dir, ANIMATED_GLTF_NAME,
                String.format(ANIMATED_GLTF, Base64.getEncoder().encodeToString(buffer.array())));
    }

    /**
     * Puts floats in a buffer.
     *
     * @param buffer buffer.
     * @param values values.
     */
    private static void putFloats(final ByteBuffer buffer, final float... values) {
        for (final var value : values) {
            buffer.putFloat(value);
        }
    }

    /**
     * Reads every chunk of a file.
     *
     * @param file file to be read.
     * @return chunks of the file.
     * @throws Exception if any unexpected error occurs.
     */
    private static List<DataChunk> readChunks(final File file) throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (var reader = openSource(file, true)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
        }
        return result;
    }

    /**
     * Checks that a chunk read back after a conversion to glTF has the data of the original one, once the transform
     * has been applied to it.
     *
     * @param original chunk of the source.
     * @param actual   chunk read back.
     */
    private static void assertChunkKeptThroughGltf(final DataChunk original, final DataChunk actual) {
        final var expected = original.isTransformAvailable() ? original.withTransformApplied() : original;
        assertFalse(actual.isTransformAvailable());
        assertEquals(expected.getPrimitiveType(), actual.getPrimitiveType());
        assertEquals(expected.isNameAvailable() ? expected.getName() : null,
                actual.isNameAvailable() ? actual.getName() : null);
        assertArrayEquals(expected.getVerticesCoordinatesData(), actual.getVerticesCoordinatesData(),
                ABSOLUTE_ERROR);
        assertEquals(expected.isIndicesDataAvailable(), actual.isIndicesDataAvailable());
        if (expected.isIndicesDataAvailable()) {
            assertArrayEquals(expected.getIndicesData(), actual.getIndicesData());
        }
        assertEquals(expected.isNormalsDataAvailable(), actual.isNormalsDataAvailable());
        if (expected.isNormalsDataAvailable()) {
            assertArrayEquals(expected.getNormalsData(), actual.getNormalsData(), ABSOLUTE_ERROR);
        }
        assertEquals(expected.isTextureCoordinatesDataAvailable(), actual.isTextureCoordinatesDataAvailable());
        if (expected.isTextureCoordinatesDataAvailable()) {
            assertArrayEquals(expected.getTextureCoordinatesData(), actual.getTextureCoordinatesData(),
                    ABSOLUTE_ERROR);
        }
        assertEquals(expected.isSecondTextureCoordinatesDataAvailable(),
                actual.isSecondTextureCoordinatesDataAvailable());
        if (expected.isSecondTextureCoordinatesDataAvailable()) {
            assertArrayEquals(expected.getSecondTextureCoordinatesData(), actual.getSecondTextureCoordinatesData(),
                    ABSOLUTE_ERROR);
        }
        assertEquals(expected.isFloatColorDataAvailable() || expected.isColorDataAvailable(),
                actual.isFloatColorDataAvailable() || actual.isColorDataAvailable());
        if (expected.isFloatColorDataAvailable()) {
            assertFalse(actual.isColorDataAvailable());
            assertArrayEquals(expected.getFloatColorData(), actual.getFloatColorData(), ABSOLUTE_ERROR);
        }
        assertEquals(expected.getVertexAttributes().size(), actual.getVertexAttributes().size());
        for (final var attribute : expected.getVertexAttributes()) {
            final var read = actual.getVertexAttribute(attribute.getName());
            assertNotNull(read);
            assertEquals(attribute.getComponents(), read.getComponents());
            assertArrayEquals(attribute.getValues(), read.getValues(), ABSOLUTE_ERROR);
        }
        // a chunk without a material gets the one that replaces the metallic default of glTF
        assertTrue(actual.isMaterialAvailable());
    }

    /**
     * Checks that a chunk read back after a conversion to USDA has the data of the original one, once the transform
     * has been applied to both. The names that the source lacks are given by the writer. The 8-bit colours of the
     * source are lost, because the same chunk has float colours, which the mapping writes instead, multiplied by the
     * base colour.
     *
     * @param original chunk of the source.
     * @param actual   chunk read back.
     */
    private static void assertChunkKeptThroughUsda(final DataChunk original, final DataChunk actual) {
        final var expected = original.isTransformAvailable() ? original.withTransformApplied() : original;
        final var read = actual.isTransformAvailable() ? actual.withTransformApplied() : actual;
        assertEquals(expected.getPrimitiveType(), read.getPrimitiveType());
        // chunks without a name get the one that the writer gives to its prim
        assertTrue(expected.isNameAvailable() ? expected.getName().equals(read.getName()) : read.isNameAvailable());
        assertArrayEquals(expected.getVerticesCoordinatesData(), read.getVerticesCoordinatesData(), ABSOLUTE_ERROR);
        // the indices of points and lines are resolved when writing them, as the mapping gathers the points
        if (expected.getPrimitiveType() == PrimitiveType.TRIANGLES) {
            assertEquals(expected.isIndicesDataAvailable(), read.isIndicesDataAvailable());
            if (expected.isIndicesDataAvailable()) {
                assertArrayEquals(expected.getIndicesData(), read.getIndicesData());
            }
        }
        assertEquals(expected.isNormalsDataAvailable(), read.isNormalsDataAvailable());
        if (expected.isNormalsDataAvailable()) {
            assertArrayEquals(expected.getNormalsData(), read.getNormalsData(), ABSOLUTE_ERROR);
        }
        assertEquals(expected.isTextureCoordinatesDataAvailable(), read.isTextureCoordinatesDataAvailable());
        if (expected.isTextureCoordinatesDataAvailable()) {
            assertArrayEquals(expected.getTextureCoordinatesData(), read.getTextureCoordinatesData(),
                    ABSOLUTE_ERROR);
        }
        assertEquals(expected.isSecondTextureCoordinatesDataAvailable(),
                read.isSecondTextureCoordinatesDataAvailable());
        if (expected.isSecondTextureCoordinatesDataAvailable()) {
            assertArrayEquals(expected.getSecondTextureCoordinatesData(), read.getSecondTextureCoordinatesData(),
                    ABSOLUTE_ERROR);
        }
        assertEquals(expected.isFloatColorDataAvailable() || expected.isColorDataAvailable(),
                read.isFloatColorDataAvailable() || read.isColorDataAvailable());
        if (expected.isFloatColorDataAvailable()) {
            assertArrayEquals(colorsTimesDiffuse(expected), read.getFloatColorData(), ABSOLUTE_ERROR);
        }
        assertEquals(expected.getVertexAttributes().size(), read.getVertexAttributes().size());
        for (final var attribute : expected.getVertexAttributes()) {
            final var attributeRead = read.getVertexAttribute(attribute.getName());
            assertNotNull(attributeRead);
            assertEquals(attribute.getComponents(), attributeRead.getComponents());
            assertArrayEquals(attribute.getValues(), attributeRead.getValues(), ABSOLUTE_ERROR);
        }
    }

    /**
     * Gets the float colours of a chunk multiplied by the linear diffuse colour of its material, if it has one.
     *
     * @param chunk chunk with float colours.
     * @return expected colours.
     */
    private static float[] colorsTimesDiffuse(final DataChunk chunk) {
        final var result = chunk.getFloatColorData().clone();
        final var material = chunk.getMaterial();
        if (material == null || !material.isDiffuseColorAvailable()) {
            return result;
        }
        final var factor = new float[]{
                SRGBColors.toLinear(material.getDiffuseRedColor()),
                SRGBColors.toLinear(material.getDiffuseGreenColor()),
                SRGBColors.toLinear(material.getDiffuseBlueColor())
        };
        final var components = chunk.getColorComponents();
        for (var i = 0; i < result.length; i++) {
            if (i % components < factor.length) {
                result[i] *= factor[i % components];
            }
        }
        return result;
    }

    /**
     * Writes a file in binary version 3.
     *
     * @param file     file to be read.
     * @param out      file to be written.
     * @param listener listener that provides the images.
     * @throws Exception if any unexpected error occurs.
     */
    private static void writeBinary(final File file, final File out, final GeometryWriterListener listener)
            throws Exception {
        try (var reader = openSource(file, true)) {
            new BinaryWriter(reader, out, listener).write();
        }
    }

    /**
     * Creates a binary version 3 file with several chunks that share materials, two textures, names, an extra
     * attribute, a normalised transform, a chunk with 16-bit indices and another one with 32-bit indices, lines and
     * points.
     *
     * @param dir      folder of the file.
     * @param infinite true to put infinite values in the extra attribute.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createRichV3(final Path dir, final boolean infinite) throws IOException {
        final var order = ByteOrder.LITTLE_ENDIAN;
        final var first = new BinaryV3TestFileBuilder.Material(1)
                .ambient(AMBIENT, AMBIENT, AMBIENT).diffuse(DIFFUSE_RED, DIFFUSE_OTHER, DIFFUSE_OTHER)
                .specular(HALF, HALF, HALF).specularCoefficient(SPECULAR_COEFFICIENT, order).transparency(HALF)
                .floats(BinaryV3TestFileBuilder.TAG_METALLIC, order, METALLIC)
                .floats(BinaryV3TestFileBuilder.TAG_ROUGHNESS, order, ROUGHNESS)
                .texture(BinaryV3TestFileBuilder.TAG_DIFFUSE_TEXTURE, TEXTURE_ID, IMAGE_SIZE, IMAGE_SIZE, order);
        final var second = new BinaryV3TestFileBuilder.Material(2)
                .ambient(AMBIENT, AMBIENT, AMBIENT).diffuse(DIFFUSE_OTHER, DIFFUSE_RED, DIFFUSE_OTHER)
                .texture(BinaryV3TestFileBuilder.TAG_DIFFUSE_TEXTURE, TEXTURE_ID + 1, IMAGE_SIZE, IMAGE_SIZE, order)
                .wrap(BinaryV3TestFileBuilder.TAG_DIFFUSE_TEXTURE, order, 1, 0, 0);
        final var attribute = infinite ? new float[]{Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0.5f, 0.25f}
                : V3_CONFIDENCE;
        final var rich = new BinaryV3TestFileBuilder.Chunk()
                .positions(0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0)
                .normals(0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1)
                .textureCoordinates(0, 0, 1, 0, 0, 1, 1, 1)
                .colors(COLOR_COMPONENTS, V3_COLORS)
                .name("rich")
                .secondTextureCoordinates(0, 0, 1, 0, 0, 1, 1, 1)
                .floatColors(COLOR_COMPONENTS, V3_FLOAT_COLORS)
                .transform(TRANSLATION)
                .namedAttribute("confidence", 1, attribute)
                .indices(V3_INDICES).materialIndex(0);
        final var shared = new BinaryV3TestFileBuilder.Chunk()
                .positions(0, 0, 1, 1, 0, 1, 0, 1, 1).name("shared").indices(0, 1, 2).materialIndex(0);
        final var wide = BinaryV3TestFileBuilder.Chunk.triangles(WIDE_TRIANGLES).name("wide").materialIndex(1);
        final var builder = new BinaryV3TestFileBuilder().addMaterial(first).addMaterial(second)
                .addTexture(new BinaryV3TestFileBuilder.Texture(TEXTURE_ID, IMAGE_SIZE, IMAGE_SIZE, new byte[16]))
                .addTexture(new BinaryV3TestFileBuilder.Texture(TEXTURE_ID + 1, IMAGE_SIZE, IMAGE_SIZE, new byte[16]))
                .addChunk(rich).addChunk(shared).addChunk(wide)
                .addChunk(new BinaryV3TestFileBuilder.Chunk().positions(0, 0, 0, 1, 1, 0).indices(0, 1)
                        .primitiveType(BinaryV3TestFileBuilder.PRIMITIVE_LINES))
                .addChunk(new BinaryV3TestFileBuilder.Chunk().positions(0, 1, 0)
                        .primitiveType(BinaryV3TestFileBuilder.PRIMITIVE_POINTS));
        return builder.write(dir.resolve("source-rich.bin").toFile());
    }

    /**
     * Indicates whether a source holds only points, as the point cloud and Gaussian splat formats.
     *
     * @param source source to check.
     * @return true for the point cloud and Gaussian splat formats.
     */
    private static boolean isPointCloud(final Source source) {
        return source == Source.XYZ || source == Source.PCD || source == Source.LAS || source == Source.E57
                || source == Source.SPLAT || source == Source.SPZ || source == Source.PLY_3DGS;
    }

    /**
     * Indicates whether a target holds only points, as the point cloud and Gaussian splat formats.
     *
     * @param target target to check.
     * @return true for the point cloud and Gaussian splat formats.
     */
    private static boolean isPointCloud(final Target target) {
        return target == Target.XYZ || target == Target.PCD_ASCII || target == Target.PCD_BINARY
                || target == Target.LAS || target == Target.E57 || target == Target.SPLAT || target == Target.SPZ;
    }

    /**
     * Converts an animated file to binary, the result to JSON and the result to binary again, and checks the scene and
     * the chunks of both binary files against those of the source, with matrices compared within 1e-12, and that both
     * files have the same length.
     *
     * @param source animated file.
     * @throws Exception if something fails.
     */
    private void assertSceneKeptThroughBinaryAndJson(final File source) throws Exception {
        final var first = folder.resolve("first.bin").toFile();
        final var json = folder.resolve("middle.json").toFile();
        final var second = folder.resolve("second.bin").toFile();
        final Scene scene;
        final List<DataChunk> chunks;
        try (final var reader = SceneTestSources.animatedReader(source)) {
            chunks = SceneTestSources.readAll(reader);
            scene = ((AnimatableReader) reader).getScene();
        }

        try (final var reader = SceneTestSources.animatedReader(source)) {
            final var writer = new BinaryWriter(reader, first);
            writer.setScene(scene);
            writer.write();
        }
        try (final var reader = new BinaryReader(first); final var out = new FileOutputStream(json)) {
            reader.setAnimationEnabled(true);
            SceneTestSources.readAll(reader);
            final var readScene = reader.getScene();
            final var writer = new JsonWriter(reader, out);
            writer.setScene(readScene);
            writer.write();
        }
        try (final var reader = new JsonReader(json)) {
            reader.setAnimationEnabled(true);
            SceneTestSources.readAll(reader);
            final var readScene = reader.getScene();
            final var writer = new BinaryWriter(reader, second);
            writer.setScene(readScene);
            writer.write();
        }

        for (final var file : List.of(first, second)) {
            try (final var reader = new BinaryReader(file)) {
                reader.setAnimationEnabled(true);
                final var actual = SceneTestSources.readAll(reader);
                final var actualScene = reader.getScene();

                SceneSamples.assertSameScene(scene, actualScene);
                SceneSamples.assertSamePoses(scene, actualScene);
                assertEquals(chunks.size(), actual.size());
                for (var i = 0; i < actual.size(); i++) {
                    SceneTestSources.assertAnimatedChunk(scene, chunks.get(i), actualScene, actual.get(i));
                }
            }
        }
        // the bytes can differ in the last bit of transforms, which are normalized again each time they are read
        assertEquals(first.length(), second.length());
    }

    /**
     * Converts a source and checks that the vertices of all its chunks are found in the output, when the output holds
     * points. A target that reports points as lost holds no vertices of a point cloud source.
     *
     * @param source format that is read.
     * @param target format that is written.
     * @param file   source file.
     * @throws Exception if any unexpected error occurs.
     */
    private void assertVerticesKept(final Source source, final Target target, final File file) throws Exception {
        final var expectedPoints = readPoints(file);

        final var result = convert(file, target, true);

        assertFalse(expectedPoints.isEmpty());
        if (result.lost().contains(GeometryFeature.POINTS)) {
            return;
        }
        final var actualPoints = readPoints(result.output());
        assertEquals(expectedPoints.size(), actualPoints.size());
        // LAS stores millimetres and SPZ fixed point numbers, so they do not keep the exact values
        final var tolerance = target == Target.LAS || target == Target.SPZ ? POINT_ERROR : ABSOLUTE_ERROR;
        // points are matched by distance, because rounding can change their order when they are sorted
        final var remaining = new ArrayList<>(actualPoints);
        for (final var expected : expectedPoints) {
            var found = false;
            for (var i = 0; i < remaining.size() && !found; i++) {
                if (isNear(expected.position(), remaining.get(i).position(), tolerance)) {
                    remaining.remove(i);
                    found = true;
                }
            }
            assertTrue(found);
        }
    }

    /**
     * Reads the vertices of every chunk of a file, with the transforms applied and sorted by position.
     *
     * @param file file to be read.
     * @return vertices.
     * @throws Exception if any unexpected error occurs.
     */
    private static List<CloudPoint> readPoints(final File file) throws Exception {
        final var result = new ArrayList<CloudPoint>();
        try (var reader = openSource(file, true)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                final var original = iterator.next();
                final var chunk = original.isTransformAvailable() ? original.withTransformApplied() : original;
                final var count = chunk.getVerticesCoordinatesData().length / XYZ;
                for (var i = 0; i < count; i++) {
                    result.add(pointOf(chunk, i));
                }
            }
        }
        result.sort((a, b) -> {
            for (var i = 0; i < XYZ; i++) {
                final var compare = Float.compare(a.position()[i], b.position()[i]);
                if (compare != 0) {
                    return compare;
                }
            }
            return 0;
        });
        return result;
    }

    /**
     * Gets the data of a vertex of a chunk of points.
     *
     * @param chunk  chunk of the vertex.
     * @param vertex index of the vertex.
     * @return point.
     */
    private static CloudPoint pointOf(final DataChunk chunk, final int vertex) {
        final var position = slice(chunk.getVerticesCoordinatesData(), vertex, XYZ);
        final var normal = chunk.isNormalsDataAvailable() ? slice(chunk.getNormalsData(), vertex, XYZ) : null;
        short[] color = null;
        var components = 0;
        var alpha = (short) -1;
        if (chunk.isColorDataAvailable()) {
            components = chunk.getColorComponents();
            color = new short[XYZ];
            System.arraycopy(chunk.getColorData(), vertex * components, color, 0, XYZ);
            if (components == COLOR_COMPONENTS) {
                alpha = chunk.getColorData()[vertex * components + XYZ];
            }
        }
        var intensity = Float.NaN;
        var confidence = Float.NaN;
        for (final var attribute : chunk.getVertexAttributes()) {
            if ("intensity".equals(attribute.getName())) {
                intensity = attribute.getValues()[vertex];
            } else if ("confidence".equals(attribute.getName())) {
                confidence = attribute.getValues()[vertex];
            }
        }
        return new CloudPoint(position, normal, color, components, alpha, intensity, confidence);
    }

    /**
     * Reads the vertices of a file as global coordinates: the coordinates of the chunks plus the origin of the reader
     * when it is a point cloud reader, or plus a given origin.
     *
     * @param file   file to be read.
     * @param origin origin to add, or null to use the one of the reader.
     * @return global coordinates sorted by position.
     * @throws Exception if any unexpected error occurs.
     */
    private static List<double[]> readGlobalPoints(final File file, final double[] origin) throws Exception {
        final var result = new ArrayList<double[]>();
        try (var reader = openSource(file, true)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                final var chunk = iterator.next();
                final var offset = origin != null ? origin : ((PointCloudReader) reader).getOrigin();
                final var values = chunk.getVerticesCoordinatesData();
                for (var i = 0; i < values.length; i += XYZ) {
                    result.add(new double[]{(double) values[i] + offset[0], (double) values[i + 1] + offset[1],
                            (double) values[i + 2] + offset[2]});
                }
            }
        }
        result.sort((a, b) -> {
            for (var i = 0; i < XYZ; i++) {
                final var compare = Double.compare(a[i], b[i]);
                if (compare != 0) {
                    return compare;
                }
            }
            return 0;
        });
        return result;
    }

    /**
     * Creates a binary version 3 file with a point cloud with normals, colours with alpha, an intensity and another
     * attribute.
     *
     * @param dir folder of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createPointsV3(final Path dir) throws IOException {
        final var cloud = BinaryV3TestFileBuilder.Chunk.pointCloud(CLOUD_POSITIONS)
                .normals(CLOUD_NORMALS)
                .colors(COLOR_COMPONENTS, V3_COLORS)
                .name("cloud")
                .namedAttribute("intensity", 1, CLOUD_INTENSITY)
                .namedAttribute("confidence", 1, V3_CONFIDENCE);
        return new BinaryV3TestFileBuilder().addChunk(cloud).write(dir.resolve("source-points.bin").toFile());
    }

    /**
     * Creates a point cloud file from the binary version 3 point cloud.
     *
     * @param dir    folder of the files.
     * @param target point cloud format of the file.
     * @return created file.
     * @throws Exception if any unexpected error occurs.
     */
    private static File createPointCloud(final Path dir, final Target target) throws Exception {
        final var binary = createPointsV3(dir);
        final var file = dir.resolve("source-cloud." + switch (target) {
            case XYZ -> "xyz";
            case LAS -> "las";
            case E57 -> "e57";
            default -> "pcd";
        }).toFile();
        try (var reader = openSource(binary, true)) {
            final GeometryWriter writer = switch (target) {
                case XYZ -> new XYZWriter(reader, file);
                case LAS -> new LASWriter(reader, file);
                case E57 -> new E57Writer(reader, file);
                default -> new PCDWriter(reader, file);
            };
            writer.write();
        }
        return file;
    }

    /**
     * Provides every source and target.
     *
     * @return pairs of source and target.
     */
    private static Stream<Arguments> pairs() {
        return Stream.of(Source.values()).flatMap(source -> Stream.of(Target.values())
                .map(target -> Arguments.of(source, target)));
    }

    /**
     * Provides every source and target that can be converted and read back. The USDC package is not readable, as
     * {@link USDZReader} reads only USDA.
     *
     * @return pairs of source and target.
     */
    private static Stream<Arguments> readablePairs() {
        return pairs().filter(arguments -> {
            final var source = (Source) arguments.get()[0];
            final var target = (Target) arguments.get()[1];
            return EXPECTED_LOST.get(source).get(target.ordinal()) != UNSUPPORTED && target != Target.USDZ_USDC;
        });
    }

    /**
     * Provides every fixture and the targets that are compared.
     *
     * @return pairs of fixture and target.
     */
    private static Stream<Arguments> fixtureConversions() {
        return Stream.of(Fixture.values()).flatMap(fixture -> Stream.of(Target.OBJ, Target.PLY,
                Target.STL_BINARY, Target.JSON, Target.JSON_V1, Target.GLTF, Target.THREE_MF,
                Target.USDZ_USDA, Target.XYZ, Target.PCD_ASCII, Target.PCD_BINARY, Target.LAS, Target.E57)
                .map(target -> Arguments.of(fixture, target)));
    }

    /**
     * Indicates whether two positions are equal within a tolerance.
     *
     * @param first     first position.
     * @param second    second position.
     * @param tolerance maximum difference of each coordinate.
     * @return true if every coordinate is within the tolerance.
     */
    private static boolean isNear(final float[] first, final float[] second, final float tolerance) {
        for (var i = 0; i < XYZ; i++) {
            if (Math.abs(first[i] - second[i]) > tolerance) {
                return false;
            }
        }
        return true;
    }

    /**
     * Creates a set of features.
     *
     * @param features features of the set.
     * @return the set.
     */
    private static Set<GeometryFeature> lost(final GeometryFeature... features) {
        final var result = EnumSet.noneOf(GeometryFeature.class);
        result.addAll(List.of(features));
        return result;
    }

    /**
     * Opens a source file with the opt-in settings of its reader.
     *
     * @param file  file to be read.
     * @param lines true to read lines, points and edges.
     * @return reader.
     * @throws Exception if any unexpected error occurs.
     */
    private static GeometryReader openSource(final File file, final boolean lines) throws Exception {
        final var reader = GeometryReader.create(file);
        if (reader instanceof OBJReader obj) {
            obj.setSplitByNameEnabled(true);
            obj.setLinesAndPointsEnabled(lines);
        } else if (reader instanceof PLYReader ply) {
            ply.setEdgesEnabled(lines);
            ply.setExtraAttributesEnabled(true);
        }
        return reader;
    }

    /**
     * Converts a file to a target format.
     *
     * @param file   source file.
     * @param target target format.
     * @param lines  true to read the lines of the source.
     * @return lost features and output.
     * @throws Exception if any unexpected error occurs.
     */
    private Result convert(final File file, final Target target, final boolean lines) throws Exception {
        final var out = folder.resolve("out." + switch (target) {
            case OBJ -> "obj";
            case PLY -> "ply";
            case STL_ASCII, STL_BINARY -> "stl";
            case BINARY_V3, BINARY_V2 -> "bin";
            case JSON, JSON_V1 -> "json";
            case GLTF -> "glb";
            case THREE_MF -> "3mf";
            case USDZ_USDC, USDZ_USDA -> "usdz";
            case XYZ -> "xyz";
            case PCD_ASCII, PCD_BINARY -> "pcd";
            case LAS -> "las";
            case E57 -> "e57";
            case OFF -> "off";
            case VTK_LEGACY -> "vtk";
            case VTK_XML -> "vtp";
            case SPLAT -> "splat";
            case SPZ -> "spz";
        }).toFile();
        final var listener = listener(file.getParentFile());
        final var isJson = target == Target.JSON || target == Target.JSON_V1;
        try (var reader = openSource(file, lines); OutputStream stream = isJson ? new FileOutputStream(out) : null) {
            final GeometryWriter writer;
            switch (target) {
                case OBJ -> writer = new OBJWriter(reader, out);
                case PLY -> writer = new PLYWriter(reader, out);
                case STL_ASCII -> {
                    final var stl = new STLWriter(reader, out);
                    stl.setAsciiEnabled(true);
                    writer = stl;
                }
                case STL_BINARY -> writer = new STLWriter(reader, out);
                case BINARY_V3 -> writer = new BinaryWriter(reader, out, listener);
                case BINARY_V2 -> {
                    final var binary = new BinaryWriter(reader, out, listener);
                    binary.setVersion(BinaryWriter.VERSION_2);
                    writer = binary;
                }
                case JSON -> writer = new JsonWriter(reader, stream, listener);
                case GLTF -> writer = new GLTFWriter(reader, out, listener);
                case THREE_MF -> writer = new ThreeMFWriter(reader, out, listener);
                case USDZ_USDC, USDZ_USDA -> {
                    final var usdz = new USDZWriter(reader, out, listener);
                    usdz.setPackaged(true);
                    usdz.setLayerEncoding(target == Target.USDZ_USDA ? USDLayerEncoding.USDA : USDLayerEncoding.USDC);
                    writer = usdz;
                }
                case XYZ -> writer = new XYZWriter(reader, out, listener);
                case PCD_ASCII, PCD_BINARY -> {
                    final var pcd = new PCDWriter(reader, out, listener);
                    pcd.setStorageMode(target == Target.PCD_ASCII ? PCDStorageMode.ASCII : PCDStorageMode.BINARY);
                    writer = pcd;
                }
                case LAS -> writer = new LASWriter(reader, out, listener);
                case E57 -> writer = new E57Writer(reader, out, listener);
                case OFF -> writer = new OFFWriter(reader, out, listener);
                case VTK_LEGACY, VTK_XML -> {
                    final var vtk = new VTKWriter(reader, out, listener);
                    vtk.setStorageMode(target == Target.VTK_XML ? VTKStorageMode.XML_RAW
                            : VTKStorageMode.LEGACY_BINARY);
                    writer = vtk;
                }
                case SPLAT -> writer = new SPLATWriter(reader, out, listener);
                case SPZ -> writer = new SPZWriter(reader, out, listener);
                default -> {
                    final var json = new JsonWriter(reader, stream, listener);
                    json.setVersion(JsonWriter.VERSION_1);
                    writer = json;
                }
            }
            writer.write();
            return new Result(writer.getLostFeatures(), out);
        }
    }

    /**
     * Creates a listener that provides the material library and the images found next to the source.
     *
     * @param sourceFolder folder of the source.
     * @return listener.
     */
    private static GeometryWriterListener listener(final File sourceFolder) {
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> new File(sourceFolder, new File(invocation.<String>getArgument(1)).getName()))
                .when(listener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return new File(sourceFolder, new File(texture.getFileName()).getName());
        }).when(listener).onValidateTexture(any(), any());
        return listener;
    }

    /**
     * Reads every corner of the triangles of a file.
     *
     * @param file file to be read.
     * @return corners of the triangles, in order.
     * @throws Exception if any unexpected error occurs.
     */
    private static List<Corner> corners(final File file) throws Exception {
        final var result = new ArrayList<Corner>();
        try (var reader = openSource(file, true)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                final var chunk = iterator.next();
                if (chunk.getPrimitiveType() != PrimitiveType.TRIANGLES) {
                    continue;
                }
                final var positions = chunk.getVerticesCoordinatesData();
                final var count = chunk.isIndicesDataAvailable() ? chunk.getIndicesData().length
                        : positions.length / XYZ;
                for (var i = 0; i < count; i++) {
                    result.add(cornerOf(chunk, chunk.isIndicesDataAvailable() ? chunk.getIndicesData()[i] : i));
                }
            }
        }
        return result;
    }

    /**
     * Gets the data of a vertex of a chunk.
     *
     * @param chunk  chunk of the vertex.
     * @param vertex index of the vertex.
     * @return corner of a triangle.
     */
    private static Corner cornerOf(final DataChunk chunk, final int vertex) {
        final var position = slice(chunk.getVerticesCoordinatesData(), vertex, XYZ);
        final var normal = chunk.isNormalsDataAvailable() ? slice(chunk.getNormalsData(), vertex, XYZ) : null;
        final var uv = chunk.isTextureCoordinatesDataAvailable()
                ? slice(chunk.getTextureCoordinatesData(), vertex, UV) : null;
        short[] color = null;
        if (chunk.isColorDataAvailable()) {
            final var components = chunk.getColorComponents();
            color = new short[XYZ];
            System.arraycopy(chunk.getColorData(), vertex * components, color, 0, XYZ);
        }
        return new Corner(position, normal, uv, color);
    }

    /**
     * Copies the values of an element of an array.
     *
     * @param values     array of values.
     * @param index      index of the element.
     * @param components number of values of each element.
     * @return values of the element.
     */
    private static float[] slice(final float[] values, final int index, final int components) {
        final var result = new float[components];
        System.arraycopy(values, index * components, result, 0, components);
        return result;
    }

    /**
     * Compares two corners. Normals, texture coordinates and colours are compared when both have them.
     *
     * @param expected corner of the source.
     * @param actual   corner read back from the output.
     */
    private static void assertCornerEquals(final Corner expected, final Corner actual) {
        assertArrayEquals(expected.position, actual.position, ABSOLUTE_ERROR);
        if (expected.normal != null && actual.normal != null) {
            assertArrayEquals(expected.normal, actual.normal, ABSOLUTE_ERROR);
        }
        if (expected.uv != null && actual.uv != null) {
            assertArrayEquals(expected.uv, actual.uv, ABSOLUTE_ERROR);
        }
        if (expected.color != null && actual.color != null) {
            for (var i = 0; i < XYZ; i++) {
                assertTrue(Math.abs(expected.color[i] - actual.color[i]) <= COLOR_ERROR);
            }
        }
    }

    /**
     * Creates the source of a format in a folder.
     *
     * @param dir    folder of the source.
     * @param source format of the source.
     * @return created file.
     * @throws Exception if any unexpected error occurs.
     */
    private static File createSource(final Path dir, final Source source) throws Exception {
        return switch (source) {
            case OBJ -> createObj(dir);
            case PLY -> createPly(dir);
            case STL_ASCII -> createAsciiStl(dir);
            case STL_BINARY -> createBinaryStl(dir);
            case BINARY_V3 -> createV3(dir, true);
            case BINARY_V2 -> createV2(dir);
            case JSON_V2 -> createJson(dir, JsonWriter.VERSION_2);
            case JSON_V1 -> createJson(dir, JsonWriter.VERSION_1);
            case GLTF -> createGltf(dir);
            case THREE_MF -> createThreeMf(dir);
            case THREE_DS -> createThreeDS(dir);
            case USDZ -> createUsdz(dir);
            case XYZ -> createPointCloud(dir, Target.XYZ);
            case PCD -> createPointCloud(dir, Target.PCD_BINARY);
            case LAS -> createPointCloud(dir, Target.LAS);
            case E57 -> createPointCloud(dir, Target.E57);
            case OFF -> writeText(dir, "source.off", OFF_SOURCE);
            case VTK_LEGACY -> writeText(dir, "source.vtk", VTK_SOURCE);
            case VTK_XML -> createXmlVtk(dir);
            case COLLADA -> createTextured(dir, "source.dae", COLLADA_SOURCE);
            case DXF -> writeText(dir, "source.dxf", DXF_SOURCE);
            case X3D -> createTextured(dir, "source.wrl", X3D_SOURCE);
            case SPLAT -> copyFixture(dir, SPLAT_FIXTURE);
            case SPZ -> copyFixture(dir, SPZ_FIXTURE);
            case PLY_3DGS -> writeText(dir, "source-splats.ply", PLY_SOURCE);
        };
    }

    /**
     * Writes the image used by the OBJ and PLY sources.
     *
     * @param dir folder of the image.
     * @throws IOException if an I/O error occurs.
     */
    private static void createImage(final Path dir) throws IOException {
        final var image = new BufferedImage(IMAGE_SIZE, IMAGE_SIZE, BufferedImage.TYPE_INT_RGB);
        assertTrue(ImageIO.write(image, "png", dir.resolve(IMAGE_NAME).toFile()));
    }

    /**
     * Creates an OBJ with a material library and an image, names, normals, texture coordinates, vertex colours, two
     * triangles, a line and a point.
     *
     * @param dir folder of the files.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createObj(final Path dir) throws IOException {
        createImage(dir);
        Files.writeString(dir.resolve(LIBRARY_NAME), "newmtl mat\nKa 0.1 0.1 0.1\nKd 0.8 0.2 0.2\nKs 0.5 0.5 0.5\n"
                + "Ns 10\nd 0.5\nillum 2\nPm 0.3\nPr 0.6\nmap_Kd " + IMAGE_NAME + "\n");
        final var file = dir.resolve("source.obj");
        Files.writeString(file, "mtllib " + LIBRARY_NAME + "\no tri\nusemtl mat\nv 0 0 0 1 0 0\nv 1 0 0 0 1 0\n"
                + "v 0 1 0 0 0 1\nv 1 1 0 1 1 1\nvt 0 0\nvt 1 0\nvt 0 1\nvt 1 1\nvn 0 0 1\n"
                + "f 1/1/1 2/2/1 3/3/1\nf 2/2/1 4/4/1 3/3/1\no lines\nl 1 4\no points\np 3\n");
        return file.toFile();
    }

    /**
     * Creates an ASCII PLY with normals, texture coordinates, colours with alpha, an extra attribute, two triangles,
     * an edge and a texture.
     *
     * @param dir folder of the files.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createPly(final Path dir) throws IOException {
        createImage(dir);
        final var file = dir.resolve("source.ply");
        Files.writeString(file, "ply\nformat ascii 1.0\ncomment TextureFile " + IMAGE_NAME + "\nelement vertex 4\n"
                + "property float x\nproperty float y\nproperty float z\nproperty float nx\nproperty float ny\n"
                + "property float nz\nproperty float s\nproperty float t\nproperty uchar red\nproperty uchar green\n"
                + "property uchar blue\nproperty uchar alpha\nproperty float confidence\nelement face 2\n"
                + "property list uchar int vertex_indices\nelement edge 1\nproperty int vertex1\nproperty int vertex2\n"
                + "end_header\n0 0 0 0 0 1 0 0 255 0 0 128 0.5\n1 0 0 0 0 1 1 0 0 255 0 128 0.5\n"
                + "0 1 0 0 0 1 0 1 0 0 255 128 0.5\n1 1 0 0 0 1 1 1 255 255 255 128 0.5\n3 0 1 2\n3 1 3 2\n0 3\n");
        return file.toFile();
    }

    /**
     * Creates a 3DS with two named objects, smoothing groups, texture coordinates and two named materials, one with a
     * texture map and its image next to the file.
     *
     * @param dir folder of the files.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createThreeDS(final Path dir) throws IOException {
        createImage(dir);
        final var file = dir.resolve("source.3ds");
        new ThreeDSTestFileBuilder()
                .material(new ThreeDSTestFileBuilder.MaterialSpec("Wood")
                        .color24(ThreeDSChunk.MAT_DIFFUSE, ThreeDSChunk.COLOR_24, WOOD_RED, WOOD_GREEN, WOOD_BLUE)
                        .textureMap(IMAGE_NAME))
                .material(new ThreeDSTestFileBuilder.MaterialSpec("Metal")
                        .color24(ThreeDSChunk.MAT_DIFFUSE, ThreeDSChunk.COLOR_24, METAL_RED, METAL_GREEN, METAL_BLUE))
                .object(new ThreeDSTestFileBuilder.ObjectSpec("Quad",
                        new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0}, new int[]{0, 1, 2, 1, 3, 2})
                        .texCoords(0, 0, 1, 0, 0, 1, 1, 1)
                        .smoothGroups(1L, 1L)
                        .materialGroup("Wood", 0, 1))
                .object(new ThreeDSTestFileBuilder.ObjectSpec("Triangle",
                        new float[]{2, 0, 0, 3, 0, 0, 2, 1, 0}, new int[]{0, 1, 2})
                        .texCoords(0, 0, 1, 0, 0, 1)
                        .smoothGroups(2L)
                        .materialGroup("Metal", 0))
                .write(file);
        return file.toFile();
    }

    /**
     * Creates an ASCII STL with two named solids.
     *
     * @param dir folder of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createAsciiStl(final Path dir) throws IOException {
        final var file = dir.resolve("source.stl");
        Files.writeString(file, "solid first\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\n"
                + "vertex 0 1 0\nendloop\nendfacet\nendsolid first\nsolid second\nfacet normal 0 0 1\n"
                + "outer loop\nvertex 1 0 0\nvertex 1 1 0\nvertex 0 1 0\nendloop\nendfacet\nendsolid second\n");
        return file.toFile();
    }

    /**
     * Creates a binary STL with two red facets.
     *
     * @param dir folder of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createBinaryStl(final Path dir) throws IOException {
        final var buffer = ByteBuffer.allocate(STL_PREAMBLE_SIZE + 2 * STL_FACET_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(STL_COUNT_OFFSET);
        buffer.putInt(2);
        final var triangles = new float[][]{{0, 0, 0, 1, 0, 0, 0, 1, 0}, {1, 0, 0, 1, 1, 0, 0, 1, 0}};
        for (final var triangle : triangles) {
            buffer.putFloat(0.0f).putFloat(0.0f).putFloat(1.0f);
            for (final var value : triangle) {
                buffer.putFloat(value);
            }
            buffer.putShort(STL_RED_ATTRIBUTE);
        }
        final var file = dir.resolve("source-binary.stl");
        Files.write(file, buffer.array());
        return file.toFile();
    }

    /**
     * Creates a binary version 3 file with a chunk that has every kind of data, a material with Phong and PBR
     * properties, and a texture with wrap modes that are not the default ones.
     *
     * @param dir   folder of the file.
     * @param lines true to add a chunk of lines and another of points.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createV3(final Path dir, final boolean lines) throws IOException {
        final var order = ByteOrder.LITTLE_ENDIAN;
        final var material = new BinaryV3TestFileBuilder.Material(1)
                .ambient(AMBIENT, AMBIENT, AMBIENT).diffuse(DIFFUSE_RED, DIFFUSE_OTHER, DIFFUSE_OTHER)
                .specular(HALF, HALF, HALF)
                .specularCoefficient(SPECULAR_COEFFICIENT, order).transparency(HALF).illumination(2, order)
                .floats(BinaryV3TestFileBuilder.TAG_METALLIC, order, METALLIC)
                .floats(BinaryV3TestFileBuilder.TAG_ROUGHNESS, order, ROUGHNESS)
                .texture(BinaryV3TestFileBuilder.TAG_DIFFUSE_TEXTURE, TEXTURE_ID, IMAGE_SIZE, IMAGE_SIZE, order)
                .wrap(BinaryV3TestFileBuilder.TAG_DIFFUSE_TEXTURE, order, 1, 0, 0);
        final var triangles = new BinaryV3TestFileBuilder.Chunk()
                .positions(0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0)
                .normals(0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1)
                .textureCoordinates(0, 0, 1, 0, 0, 1, 1, 1)
                .colors(COLOR_COMPONENTS, V3_COLORS)
                .name("tri")
                .secondTextureCoordinates(0, 0, 1, 0, 0, 1, 1, 1)
                .floatColors(COLOR_COMPONENTS, V3_FLOAT_COLORS)
                .transform(IDENTITY)
                .namedAttribute("confidence", 1, V3_CONFIDENCE)
                .indices(V3_INDICES).materialIndex(0);
        final var builder = new BinaryV3TestFileBuilder().addMaterial(material)
                .addTexture(new BinaryV3TestFileBuilder.Texture(TEXTURE_ID, IMAGE_SIZE, IMAGE_SIZE, new byte[16]))
                .addChunk(triangles);
        if (lines) {
            builder.addChunk(new BinaryV3TestFileBuilder.Chunk().positions(0, 0, 0, 1, 1, 0).indices(0, 1)
                    .primitiveType(BinaryV3TestFileBuilder.PRIMITIVE_LINES));
            builder.addChunk(new BinaryV3TestFileBuilder.Chunk().positions(0, 1, 0)
                    .primitiveType(BinaryV3TestFileBuilder.PRIMITIVE_POINTS));
        }
        return builder.write(dir.resolve("source-v3.bin").toFile());
    }

    /**
     * Creates a binary version 2 file from the OBJ source, with its material and texture and without lines.
     *
     * @param dir folder of the files.
     * @return created file.
     * @throws Exception if any unexpected error occurs.
     */
    private static File createV2(final Path dir) throws Exception {
        final var obj = createObj(dir);
        final var file = dir.resolve("source-v2.bin").toFile();
        try (var reader = openSource(obj, false)) {
            final var writer = new BinaryWriter(reader, file, listener(dir.toFile()));
            writer.setVersion(BinaryWriter.VERSION_2);
            writer.write();
        }
        return file;
    }

    /**
     * Creates a JSON file from the binary version 3 source with its lines and points.
     *
     * @param dir     folder of the files.
     * @param version version of the JSON format.
     * @return created file.
     * @throws Exception if any unexpected error occurs.
     */
    private static File createJson(final Path dir, final int version) throws Exception {
        final var binary = createV3(dir, true);
        final var file = dir.resolve("source-v" + version + ".json").toFile();
        try (var reader = openSource(binary, true); var stream = new FileOutputStream(file)) {
            final var writer = new JsonWriter(reader, stream, listener(dir.toFile()));
            writer.setVersion(version);
            writer.write();
        }
        return file;
    }

    /**
     * Creates a glTF binary file from the binary version 3 source with its lines and points.
     *
     * @param dir folder of the files.
     * @return created file.
     * @throws Exception if any unexpected error occurs.
     */
    private static File createGltf(final Path dir) throws Exception {
        final var binary = createV3(dir, true);
        final var file = dir.resolve("source.glb").toFile();
        try (var reader = openSource(binary, true)) {
            new GLTFWriter(reader, file, listener(dir.toFile())).write();
        }
        return file;
    }

    /**
     * Creates a 3MF file from the binary version 3 source. Its lines and points are not written by 3MF.
     *
     * @param dir folder of the files.
     * @return created file.
     * @throws Exception if any unexpected error occurs.
     */
    private static File createThreeMf(final Path dir) throws Exception {
        final var binary = createV3(dir, true);
        final var file = dir.resolve("source.3mf").toFile();
        try (var reader = openSource(binary, true)) {
            new ThreeMFWriter(reader, file, listener(dir.toFile())).write();
        }
        return file;
    }

    /**
     * Creates a USDZ package with a USDA layer from the binary version 3 source.
     *
     * @param dir folder of the files.
     * @return created file.
     * @throws Exception if any unexpected error occurs.
     */
    private static File createUsdz(final Path dir) throws Exception {
        final var binary = createV3(dir, true);
        final var file = dir.resolve("source.usdz").toFile();
        try (var reader = openSource(binary, true)) {
            final var writer = new USDZWriter(reader, file, listener(dir.toFile()));
            writer.setPackaged(true);
            writer.setLayerEncoding(USDLayerEncoding.USDA);
            writer.write();
        }
        return file;
    }

    /**
     * Creates an XML VTK file from the legacy VTK source.
     *
     * @param dir folder of the files.
     * @return created file.
     * @throws Exception if any unexpected error occurs.
     */
    private static File createXmlVtk(final Path dir) throws Exception {
        final var legacy = writeText(dir, "source-legacy.vtk", VTK_SOURCE);
        final var file = dir.resolve("source.vtp").toFile();
        try (var reader = openSource(legacy, true)) {
            final var writer = new VTKWriter(reader, file);
            writer.setStorageMode(VTKStorageMode.XML_RAW);
            writer.write();
        }
        return file;
    }

    /**
     * Creates a text source that refers to a texture, with its image next to it.
     *
     * @param dir     folder of the files.
     * @param name    file name.
     * @param content content of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createTextured(final Path dir, final String name, final String content) throws IOException {
        createImage(dir);
        return writeText(dir, name, content);
    }

    /**
     * Writes a text file.
     *
     * @param dir     folder of the file.
     * @param name    file name.
     * @param content content of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private static File writeText(final Path dir, final String name, final String content) throws IOException {
        final var file = dir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file.toFile();
    }

    /**
     * Copies a committed test file.
     *
     * @param dir  folder of the copy.
     * @param name file name.
     * @return copied file.
     * @throws IOException if an I/O error occurs.
     */
    private static File copyFixture(final Path dir, final String name) throws IOException {
        final var source = TestFiles.get(name);
        return Files.copy(source.toPath(), dir.resolve(source.getName()), StandardCopyOption.REPLACE_EXISTING)
                .toFile();
    }

    /**
     * Creates the markup of a source element of COLLADA.
     *
     * @param id     id of the element.
     * @param values values of the array.
     * @param stride components of each element.
     * @param count  number of elements.
     * @return markup.
     */
    private static String colladaSource(final String id, final String values, final int stride, final int count) {
        return "<source id=\"" + id + "\"><float_array id=\"" + id + "-array\" count=\"" + stride * count + "\">"
                + values + "</float_array><technique_common><accessor source=\"#" + id + "-array\" count=\"" + count
                + "\" stride=\"" + stride + "\">" + "<param name=\"A\" type=\"float\"/>".repeat(stride)
                + "</accessor></technique_common></source>";
    }

    /**
     * Converts a structure-from-motion source to a COLMAP model.
     *
     * @param file source file.
     * @param mode storage mode of the model.
     * @return lost features and directory of the model.
     * @throws Exception if any unexpected error occurs.
     */
    private Result convertToColmap(final File file, final COLMAPStorageMode mode) throws Exception {
        final var out = folder.resolve(COLMAP_OUTPUT_FOLDER).toFile();
        try (var reader = GeometryReader.create(file)) {
            final var writer = new COLMAPWriter((SfMReader) reader, out);
            writer.setStorageMode(mode);
            writer.write();
            return new Result(writer.getLostFeatures(), out);
        }
    }

    /**
     * Provides every structure-from-motion source and every target that is not a COLMAP model.
     *
     * @return pairs of source and target.
     */
    private static Stream<Arguments> sfmPairs() {
        return Stream.of(SfMSource.values()).flatMap(source -> Stream.of(Target.values())
                .map(target -> Arguments.of(source, target)));
    }

    /**
     * Provides every structure-from-motion source and every storage mode of COLMAP.
     *
     * @return pairs of source and storage mode.
     */
    private static Stream<Arguments> sfmColmapPairs() {
        return Stream.of(SfMSource.values()).flatMap(source -> Stream.of(COLMAPStorageMode.values())
                .map(mode -> Arguments.of(source, mode)));
    }

    /**
     * Creates the source of a structure-from-motion format in a folder. The images are written, so that the size of
     * the cameras is known.
     *
     * @param dir    folder of the source, which is created.
     * @param source format of the source.
     * @return file to be read.
     * @throws IOException if an I/O error occurs.
     */
    private static File createSfMSource(final Path dir, final SfMSource source) throws IOException {
        Files.createDirectories(dir);
        final var image = new BufferedImage(SFM_WIDTH, SFM_HEIGHT, BufferedImage.TYPE_INT_RGB);
        assertTrue(ImageIO.write(image, "png", dir.resolve(SFM_FIRST_IMAGE).toFile()));
        assertTrue(ImageIO.write(image, "png", dir.resolve(SFM_SECOND_IMAGE).toFile()));
        return switch (source) {
            case COLMAP_TEXT -> createColmapText(dir);
            case COLMAP_BINARY -> createColmapBinary(dir);
            case NVM -> createNvm(dir);
            case BUNDLER -> createBundler(dir);
            case MESHROOM -> createMeshroom(dir);
        };
    }

    /**
     * Creates a COLMAP text model with a {@code SIMPLE_RADIAL} camera, two images and two points.
     *
     * @param dir folder of the model.
     * @return {@code cameras.txt}.
     * @throws IOException if an I/O error occurs.
     */
    private static File createColmapText(final Path dir) throws IOException {
        final var cameras = dir.resolve("cameras.txt");
        Files.writeString(cameras, "# cameras\n1 SIMPLE_RADIAL 64 48 50 32 24 0.01\n");
        Files.writeString(dir.resolve("images.txt"), "# images\n"
                + "1 1 0 0 0 0 0 0 1 a.png\n32 24 1 40 32 2\n"
                + "2 1 0 0 0 -1 0 0 1 b.png\n22 24 1 32 32 2\n");
        Files.writeString(dir.resolve("points3D.txt"), "# points\n"
                + "1 0 0 5 255 0 0 0.5 1 0 2 0\n"
                + "2 1 1 6 0 255 0 0.25 1 1 2 1\n");
        return cameras.toFile();
    }

    /**
     * Creates a COLMAP binary model with the same content as {@link #createColmapText(Path)}.
     *
     * @param dir folder of the model.
     * @return {@code cameras.bin}.
     * @throws IOException if an I/O error occurs.
     */
    private static File createColmapBinary(final Path dir) throws IOException {
        final var cameras = ByteBuffer.allocate(COLMAP_BUFFER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        cameras.putLong(1).putInt(1).putInt(COLMAP_SIMPLE_RADIAL_ID).putLong(SFM_WIDTH).putLong(SFM_HEIGHT);
        for (final var parameter : new double[]{50.0, 32.0, 24.0, 0.01}) {
            cameras.putDouble(parameter);
        }
        final var file = dir.resolve("cameras.bin");
        saveBuffer(file, cameras);

        final var images = ByteBuffer.allocate(COLMAP_BUFFER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        images.putLong(SFM_COUNT);
        putColmapImage(images, 1, 0.0, SFM_FIRST_IMAGE, new double[]{32, 24, 1, 40, 32, 2});
        putColmapImage(images, 2, -1.0, SFM_SECOND_IMAGE, new double[]{22, 24, 1, 32, 32, 2});
        saveBuffer(dir.resolve("images.bin"), images);

        final var points = ByteBuffer.allocate(COLMAP_BUFFER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        points.putLong(SFM_COUNT);
        putColmapPoint(points, 1, new double[]{0, 0, 5}, new int[]{255, 0, 0}, SFM_FIRST_ERROR);
        putColmapPoint(points, 2, new double[]{1, 1, 6}, new int[]{0, 255, 0}, SFM_SECOND_ERROR);
        saveBuffer(dir.resolve("points3D.bin"), points);
        return file.toFile();
    }

    /**
     * Writes an image of a binary COLMAP model, with the identity rotation, one camera and two observations.
     *
     * @param buffer       destination.
     * @param id           id of the image.
     * @param translationX x component of the translation.
     * @param name         name of the image.
     * @param observations x, y and point id of each observation.
     */
    private static void putColmapImage(final ByteBuffer buffer, final int id, final double translationX,
                                       final String name, final double[] observations) {
        buffer.putInt(id).putDouble(1.0).putDouble(0.0).putDouble(0.0).putDouble(0.0).putDouble(translationX)
                .putDouble(0.0).putDouble(0.0).putInt(1).put(name.getBytes(StandardCharsets.UTF_8)).put((byte) 0)
                .putLong(SFM_COUNT);
        for (var i = 0; i < SFM_COUNT; i++) {
            buffer.putDouble(observations[3 * i]).putDouble(observations[3 * i + 1])
                    .putLong((long) observations[3 * i + 2]);
        }
    }

    /**
     * Writes a point of a binary COLMAP model seen by the two images.
     *
     * @param buffer   destination.
     * @param id       id of the point.
     * @param position coordinates of the point.
     * @param color    colour of the point.
     * @param error    reprojection error.
     */
    private static void putColmapPoint(final ByteBuffer buffer, final long id, final double[] position,
                                       final int[] color, final double error) {
        buffer.putLong(id);
        for (final var value : position) {
            buffer.putDouble(value);
        }
        for (final var value : color) {
            buffer.put((byte) value);
        }
        buffer.putDouble(error).putLong(SFM_COUNT);
        for (var i = 1; i <= SFM_COUNT; i++) {
            buffer.putInt(i).putInt((int) id - 1);
        }
    }

    /**
     * Writes the filled part of a buffer to a file.
     *
     * @param file   destination.
     * @param buffer buffer.
     * @throws IOException if an I/O error occurs.
     */
    private static void saveBuffer(final Path file, final ByteBuffer buffer) throws IOException {
        Files.write(file, Arrays.copyOf(buffer.array(), buffer.position()));
    }

    /**
     * Creates an NVM file with two cameras and two points.
     *
     * @param dir folder of the file.
     * @return the file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createNvm(final Path dir) throws IOException {
        final var file = dir.resolve("model.nvm");
        Files.writeString(file, "NVM_V3\n\n2\n"
                + "a.png 50 1 0 0 0 0 0 0 0.01 0\n"
                + "b.png 50 1 0 0 0 1 0 0 0.01 0\n\n2\n"
                + "0 0 5 255 0 0 2 0 0 0 0 1 1 -10 0\n"
                + "1 1 6 0 255 0 2 0 2 8 8 1 3 -2 8\n\n0\n\n0\n");
        return file.toFile();
    }

    /**
     * Creates a Bundler file with two cameras and two points, and its list of images.
     *
     * @param dir folder of the file.
     * @return the file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createBundler(final Path dir) throws IOException {
        final var file = dir.resolve("bundle.out");
        Files.writeString(file, "# Bundle file v0.3\n2 2\n"
                + "50 0.01 0\n1 0 0\n0 -1 0\n0 0 -1\n0 0 0\n"
                + "50 0.01 0\n1 0 0\n0 -1 0\n0 0 -1\n-1 0 0\n"
                + "0 0 -5\n255 0 0\n2 0 0 0 0 1 1 -10 0\n"
                + "1 1 -6\n0 255 0\n2 0 2 8 -8 1 3 -2 -8\n");
        Files.writeString(dir.resolve("list.txt"), "a.png\nb.png\n");
        return file.toFile();
    }

    /**
     * Creates a Meshroom file with two views, a pinhole camera and two landmarks.
     *
     * @param dir folder of the file.
     * @return the file.
     * @throws IOException if an I/O error occurs.
     */
    private static File createMeshroom(final Path dir) throws IOException {
        final var file = dir.resolve("cameras.sfm");
        Files.writeString(file, MESHROOM_DOCUMENT);
        return file.toFile();
    }

    /**
     * Data of a vertex of a triangle.
     *
     * @param position position.
     * @param normal   normal, or null.
     * @param uv       texture coordinates, or null.
     * @param color    red, green and blue, or null.
     */
    private record Corner(float[] position, float[] normal, float[] uv, short[] color) {
    }

    /**
     * Data of a vertex of a point cloud.
     *
     * @param position         position.
     * @param normal           normal, or null.
     * @param color            red, green and blue, or null.
     * @param colorComponents  number of components of the colours of the chunk, or 0 when it has none.
     * @param alpha            alpha, or -1.
     * @param intensity        intensity, or NaN.
     * @param confidence       value of the attribute named confidence, or NaN.
     */
    private record CloudPoint(float[] position, float[] normal, short[] color, int colorComponents, short alpha,
                              float intensity, float confidence) {
    }

    /**
     * Result of a conversion.
     *
     * @param lost   features reported as lost.
     * @param output written file.
     */
    private record Result(Set<GeometryFeature> lost, File output) {
    }

    /**
     * Number of triangles and bounding box of a file.
     */
    private static final class Summary {

        /**
         * Number of triangles.
         */
        private long triangles;

        /**
         * Number of vertices.
         */
        private long vertices;

        /**
         * Minimum and maximum coordinates: min x, y, z and max x, y, z.
         */
        private final float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE,
                -Float.MAX_VALUE, -Float.MAX_VALUE};

        /**
         * Reads a file.
         *
         * @param file file to be read.
         * @return summary of the file.
         * @throws Exception if any unexpected error occurs.
         */
        static Summary of(final File file) throws Exception {
            assertNotNull(file);
            final var summary = new Summary();
            try (var reader = openSource(file, true)) {
                final var iterator = reader.read();
                while (iterator.hasNext()) {
                    final var chunk = iterator.next();
                    final var positions = chunk.getVerticesCoordinatesData();
                    if (chunk.getPrimitiveType() == PrimitiveType.TRIANGLES) {
                        summary.triangles += (chunk.isIndicesDataAvailable() ? chunk.getIndicesData().length
                                : positions.length / XYZ) / TRIANGLE_VERTICES;
                    }
                    summary.vertices += positions.length / XYZ;
                    for (var i = 0; i < positions.length; i++) {
                        summary.box[i % XYZ] = Math.min(summary.box[i % XYZ], positions[i]);
                        summary.box[XYZ + i % XYZ] = Math.max(summary.box[XYZ + i % XYZ], positions[i]);
                    }
                }
            }
            return summary;
        }
    }

    /**
     * Formats that store scenes.
     */
    private enum SceneStorage {
        /**
         * glTF binary.
         */
        GLTF(".glb"),

        /**
         * Binary version 3.
         */
        BINARY_V3(".bin"),

        /**
         * JSON version 2.
         */
        JSON_V2(".json");

        /**
         * Extension of the files of the format.
         */
        private final String extension;

        /**
         * Constructor.
         *
         * @param extension extension of the files.
         */
        SceneStorage(final String extension) {
            this.extension = extension;
        }

        /**
         * Writes a file of the format with a scene.
         *
         * @param reader reader of the chunks.
         * @param scene  scene of the chunks.
         * @param file   file to be written.
         * @throws Exception if writing fails.
         */
        private void write(final GeometryReader reader, final Scene scene, final File file) throws Exception {
            try (final var stream = new FileOutputStream(file)) {
                final var writer = switch (this) {
                    case GLTF -> new GLTFWriter(reader, stream);
                    case BINARY_V3 -> new BinaryWriter(reader, file);
                    case JSON_V2 -> new JsonWriter(reader, stream);
                };
                if (writer instanceof final GLTFWriter gltf) {
                    gltf.setStorageMode(GLTFStorageMode.GLB);
                }
                writer.setScene(scene);
                writer.write();
            }
        }
    }
}
