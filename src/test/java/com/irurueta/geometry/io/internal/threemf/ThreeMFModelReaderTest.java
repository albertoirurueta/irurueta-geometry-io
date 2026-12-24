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
package com.irurueta.geometry.io.internal.threemf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.ThreeMFUnit;
import com.irurueta.geometry.io.internal.core.TriangleBlocks;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.ObjectKey;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.BaseMaterials;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.ColorGroup;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.MultiProperties;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.TextureGroup;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.TriangleGroup;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ThreeMFModelReader}, with literal models.
 */
class ThreeMFModelReaderTest {

    /**
     * Part of the root model.
     */
    private static final String ROOT_PART = ThreeMFFormat.ENTRY_MODEL;

    /**
     * Part of a second model.
     */
    private static final String OTHER_PART = "3D/other.model";

    /**
     * Namespace of the beam lattice extension, which is not supported.
     */
    private static final String NS_BEAM_LATTICE = "http://schemas.microsoft.com/3dmanufacturing/beamlattice/2017/02";

    /**
     * Namespace of an unknown extension.
     */
    private static final String NS_OTHER = "urn:example:other";

    /**
     * Name of the file written by the tests.
     */
    private static final String FILE_NAME = "test.3mf";

    /**
     * Name of an image part.
     */
    private static final String IMAGE_PART = "3D/Textures/a.png";

    /**
     * Content of an image part, which the reader does not decode.
     */
    private static final byte[] IMAGE_CONTENT = {1, 2, 3};

    /**
     * XML declaration.
     */
    private static final String XML_DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>";

    /**
     * Four vertices.
     */
    private static final String VERTICES = "<vertices><vertex x=\"0\" y=\"0\" z=\"0\"/>"
            + "<vertex x=\"1\" y=\"0\" z=\"0\"/>"
            + "<vertex x=\"0\" y=\"1\" z=\"0\"/><vertex x=\"0\" y=\"0\" z=\"1\"/></vertices>";

    /**
     * Triangle without properties.
     */
    private static final String PLAIN_TRIANGLE = "<triangle v1=\"0\" v2=\"1\" v3=\"2\"/>";

    /**
     * Value of the staged number of a missing property.
     */
    private static final int NONE = ThreeMFModel.NO_PROPERTY;

    /**
     * Number of vertices of the test meshes.
     */
    private static final int VERTEX_COUNT = 4;

    /**
     * Number of materials of the interleaved test.
     */
    private static final int MATERIALS = 1000;

    /**
     * Number of triangles of each material of the interleaved test.
     */
    private static final int TRIANGLES_PER_MATERIAL = 5;

    /**
     * Limit of memory that forces the blocks to be written very often.
     */
    private static final long TINY_BUDGET = 200;

    /**
     * Number of entries of the multiproperties that need several windows.
     */
    private static final int MULTI_ENTRIES = 2500;

    /**
     * Number of base materials of the multiproperties with many entries.
     */
    private static final int MULTI_BASES = 3;

    /**
     * Triangles of the test with many blocks.
     */
    private static final int MANY_TRIANGLES = TriangleBlocks.MAX_BLOCK_TRIANGLES * 3 + 5;

    /**
     * Number of base materials of some tests.
     */
    private static final int BASE_COUNT = 3;

    /**
     * Number of floats of the first two texture coordinates.
     */
    private static final int COORDINATE_FLOATS = 4;

    /**
     * Number of bytes of the first two colors.
     */
    private static final int COLOR_BYTES = 8;

    /**
     * Number of integers of the first two entries of multiproperties.
     */
    private static final int MULTI_INTS = 6;

    /**
     * Number of blocks that more than 3 full blocks of triangles need.
     */
    private static final int MIN_BLOCKS = 4;

    /**
     * Value of a color component that is full.
     */
    private static final int FULL = 255;

    /**
     * Value of an alpha of 50%.
     */
    private static final int HALF_ALPHA = 128;

    /**
     * Translation along x of the transform of the test items.
     */
    private static final double TRANSLATION_X = 5.0;

    /**
     * Translation along z of the transform of the test items.
     */
    private static final double TRANSLATION_Z = 3.0;

    /**
     * Index of the translation along x in a matrix of 16 values.
     */
    private static final int X_INDEX = 12;

    /**
     * Index of the translation along z in a matrix of 16 values.
     */
    private static final int Z_INDEX = 14;

    /**
     * Property index that no resource of the tests has.
     */
    private static final int FAR_INDEX = 7;

    /**
     * Identifier of a resource that does not exist.
     */
    private static final int MISSING_ID = 9;

    /**
     * Tolerance of the comparison of floats.
     */
    private static final float FLOAT_ERROR = 1e-6f;

    /**
     * Temporary folder.
     */
    @TempDir
    private File tempDir;

    /**
     * Checks vertices, triangles without properties, the default unit, and the item.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenTrianglesHaveNoProperty_stagesVerticesAndOneGroup() throws IOException, GeometryDataException {
        final var xml = model("", "<resources>" + object(1, "name=\"cube\"", PLAIN_TRIANGLE
                + "<triangle v1=\"0\" v2=\"1\" v3=\"3\"/>") + "</resources><build><item objectid=\"1\" "
                + "transform=\"1 0 0 0 1 0 0 0 1 5 6 7\"/></build>");

        try (var staged = read(xml)) {
            assertEquals(ThreeMFUnit.MILLIMETER, staged.getUnit());
            final var instances = new ArrayList<ThreeMFScene.Instance>();
            staged.getScene().forEach(instances::add);
            assertEquals(1, instances.size());
            final var instance = instances.getFirst();
            assertEquals(new ObjectKey(ROOT_PART, 1), instance.object());
            assertEquals("cube", instance.name());
            assertEquals(TRANSLATION_X, instance.transform()[X_INDEX], 0.0);
            assertEquals(2.0, staged.getScene().getTotalTriangles(), 0.0);
            assertEquals(VERTEX_COUNT, instance.mesh().vertexCount());
            assertEquals(2, instance.mesh().triangleCount());
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1},
                    vertices(staged, instance.mesh().vertexPosition(), VERTEX_COUNT * BASE_COUNT), 0.0f);
            final var groups = staged.getTriangleGroups(instance.object());
            assertEquals(1, groups.size());
            assertNull(groups.getFirst().getProperty());
            assertEquals(NONE, groups.getFirst().getBaseIndex());
            assertEquals(2, groups.getFirst().getTriangleCount());
            assertArrayEquals(new int[]{0, 1, 2, NONE, NONE, NONE, 0, 1, 3, NONE, NONE, NONE},
                    triangles(staged, groups.getFirst()));
        }
    }

    /**
     * Checks that an unknown key has no groups, and that a mesh without triangles has none either.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void getTriangleGroups_whenNoTriangles_returnsEmpty() throws IOException, GeometryDataException {
        final var xml = model("", "<resources>" + object(1, "", "") + "</resources>");

        try (var staged = read(xml)) {
            assertTrue(staged.getTriangleGroups(new ObjectKey(ROOT_PART, 1)).isEmpty());
            assertTrue(staged.getTriangleGroups(new ObjectKey(ROOT_PART, 2)).isEmpty());
            assertTrue(staged.getTextureResources().isEmpty());
        }
    }

    /**
     * Checks a unit.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenUnitIsInch_returnsInch() throws IOException, GeometryDataException {
        try (var staged = read(model("unit=\"inch\"", "<resources>" + object(1, "", PLAIN_TRIANGLE)
                + "</resources>"))) {
            assertEquals(ThreeMFUnit.INCH, staged.getUnit());
        }
    }

    /**
     * Checks an unknown unit.
     *
     * @throws IOException if the model cannot be written.
     */
    @Test
    void read_whenUnitIsUnknown_throwsGeometryDataExceptionWithLine() throws IOException {
        final var xml = model("unit=\"furlong\"", "");

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertTrue(e.getMessage().contains("furlong"), e.getMessage());
        assertTrue(e.getMessage().contains("line 2"), e.getMessage());
    }

    /**
     * Checks the line of an error.
     *
     * @throws IOException if the model cannot be written.
     */
    @Test
    void read_whenVertexIndexIsOutOfRange_reportsTheLine() throws IOException {
        final var xml = model("", String.join("\n", "<resources>", "<object id=\"1\">", "<mesh>", VERTICES,
                "<triangles>", PLAIN_TRIANGLE, "<triangle v1=\"0\" v2=\"1\" v3=\"9\"/>", "</triangles>", "</mesh>",
                "</object>", "</resources>"));

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertTrue(e.getMessage().contains("out of range"), e.getMessage());
        assertTrue(e.getMessage().contains("line 9"), e.getMessage());
        assertTrue(e.getMessage().contains(ROOT_PART), e.getMessage());
    }

    /**
     * Checks that a base material uses p1, the part of the object, and that the default of the object is used.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenBaseMaterials_usesP1AndDefaultsOfTheObject() throws IOException, GeometryDataException {
        final var xml = model("", "<resources>" + "<basematerials id=\"2\">"
                + "<base name=\"red\" displaycolor=\"#FF0000\"/><base name=\"green\" displaycolor=\"#00FF0080\"/>"
                + "<base displaycolor=\"#0000FF\"/></basematerials>"
                + object(1, "pid=\"2\" pindex=\"2\"", PLAIN_TRIANGLE
                + "<triangle v1=\"0\" v2=\"1\" v3=\"3\" p1=\"1\" p2=\"0\" p3=\"2\"/>"
                + "<triangle v1=\"1\" v2=\"2\" v3=\"3\" pid=\"2\"/>") + "</resources>");

        try (var staged = read(xml)) {
            final var key = new ObjectKey(ROOT_PART, 1);
            final var base = assertInstanceOf(BaseMaterials.class,
                    staged.getProperties().get(new ObjectKey(ROOT_PART, 2)));
            assertEquals(BASE_COUNT, base.materials().size());
            assertEquals("green", base.materials().get(1).name());
            assertEquals(0, base.materials().get(1).red());
            assertEquals(FULL, base.materials().get(1).green());
            assertEquals(HALF_ALPHA, base.materials().get(1).alpha());
            assertEquals("", base.materials().get(2).name());
            assertEquals(FULL, base.materials().get(2).alpha());

            final var groups = staged.getTriangleGroups(key);
            assertEquals(2, groups.size());
            assertEquals(new ObjectKey(ROOT_PART, 2), groups.get(0).getProperty());
            assertEquals(2, groups.get(0).getBaseIndex());
            assertArrayEquals(new int[]{0, 1, 2, 2, 2, 2, 1, 2, 3, 2, 2, 2}, triangles(staged, groups.get(0)));
            assertEquals(1, groups.get(1).getBaseIndex());
            assertArrayEquals(new int[]{0, 1, 3, 1, 1, 1}, triangles(staged, groups.get(1)));
        }
    }

    /**
     * Checks base materials in the namespace of the materials extension.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenBaseMaterialsHaveMaterialsNamespace_areRead() throws IOException, GeometryDataException {
        final var xml = model("", "<resources><m:basematerials id=\"2\"><m:base name=\"a\" displaycolor=\"#010203\"/>"
                + "</m:basematerials></resources>");

        try (var staged = read(xml)) {
            final var base = assertInstanceOf(BaseMaterials.class,
                    staged.getProperties().get(new ObjectKey(ROOT_PART, 2)));
            assertEquals(1, base.materials().size());
            assertEquals(BASE_COUNT, base.materials().getFirst().blue());
        }
    }

    /**
     * Checks color groups, and that p2 and p3 default to p1.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenColorGroup_stagesColorsAndIndices() throws IOException, GeometryDataException {
        final var xml = model("", "<resources><m:colorgroup id=\"3\"><m:color color=\"#FF000080\"/>"
                + "<m:color color=\"#0000FF\"/></m:colorgroup>"
                + object(1, "", "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"3\" p1=\"1\"/>"
                + "<triangle v1=\"0\" v2=\"1\" v3=\"3\" pid=\"3\" p1=\"0\" p2=\"1\" p3=\"0\"/>"
                + "<triangle v1=\"1\" v2=\"2\" v3=\"3\" pid=\"3\"/>") + "</resources>");

        try (var staged = read(xml)) {
            final var color = assertInstanceOf(ColorGroup.class,
                    staged.getProperties().get(new ObjectKey(ROOT_PART, 3)));
            assertEquals(2, color.count());
            assertEquals(0, color.position());
            staged.getColors().openFileAccess();
            assertArrayEquals(new short[]{255, 0, 0, 128, 0, 0, 255, 255},
                    staged.getColors().readBytes(0, COLOR_BYTES));

            final var groups = staged.getTriangleGroups(new ObjectKey(ROOT_PART, 1));
            assertEquals(1, groups.size());
            assertEquals(new ObjectKey(ROOT_PART, 3), groups.getFirst().getProperty());
            assertEquals(NONE, groups.getFirst().getBaseIndex());
            assertArrayEquals(new int[]{0, 1, 2, 1, 1, 1, 0, 1, 3, 0, 1, 0, 1, 2, 3, 0, 0, 0},
                    triangles(staged, groups.getFirst()));
        }
    }

    /**
     * Checks textures, texture coordinates and their default sampling.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenTextureGroup_stagesCoordinatesAndResource() throws IOException, GeometryDataException {
        final var xml = model("", "<resources><m:texture2d id=\"4\" path=\"/3D/Textures/a.png\" "
                + "contenttype=\"image/png\" tilestyleu=\"mirror\"/>"
                + "<m:texture2dgroup id=\"5\" texid=\"4\"><m:tex2coord u=\"0.25\" v=\"0.5\"/>"
                + "<m:tex2coord u=\"1\" v=\"0\"/></m:texture2dgroup>"
                + object(1, "", "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"5\" p1=\"0\" p2=\"1\" p3=\"1\"/>")
                + "</resources>");

        try (var staged = read(xml, Map.of(IMAGE_PART, IMAGE_CONTENT))) {
            final var group = assertInstanceOf(TextureGroup.class,
                    staged.getProperties().get(new ObjectKey(ROOT_PART, 5)));
            assertEquals(new ObjectKey(ROOT_PART, 4), group.texture());
            assertEquals(2, group.count());
            staged.getTextureCoordinates().openFileAccess();
            assertArrayEquals(new float[]{0.25f, 0.5f, 1, 0},
                    staged.getTextureCoordinates().readFloats(0, COORDINATE_FLOATS), FLOAT_ERROR);

            final var textures = staged.getTextureResources();
            assertEquals(1, textures.size());
            final var texture = textures.iterator().next();
            assertEquals(IMAGE_PART, texture.path());
            assertEquals("image/png", texture.contentType());
            assertEquals(ThreeMFFormat.TILE_MIRROR, texture.tileStyleU());
            assertEquals(ThreeMFFormat.TILE_WRAP, texture.tileStyleV());
            assertEquals(ThreeMFFormat.FILTER_AUTO, texture.filter());

            final var groups = staged.getTriangleGroups(new ObjectKey(ROOT_PART, 1));
            assertEquals(new ObjectKey(ROOT_PART, 5), groups.getFirst().getProperty());
            assertArrayEquals(new int[]{0, 1, 2, 0, 1, 1}, triangles(staged, groups.getFirst()));
        }
    }

    /**
     * Checks that multiproperties give the base material, the first texture and the first colors, and that the other
     * layers are reported.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenMultiProperties_keepsFirstLayersAndReportsTheRest() throws IOException, GeometryDataException {
        final var xml = model("", "<resources>" + basesAndTextures()
                + "<m:multiproperties id=\"5\" pids=\"1 2 4 1 2 4\">"
                + "<m:multi pindices=\"1 0 1 0 0 0\"/><m:multi pindices=\"0 1 0 0 0 0\"/></m:multiproperties>"
                + object(6, "", "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"5\" p1=\"0\" p2=\"1\" p3=\"0\"/>"
                + "<triangle v1=\"0\" v2=\"1\" v3=\"3\" pid=\"5\" p1=\"1\"/>") + "</resources>");

        try (var staged = read(xml, Map.of(IMAGE_PART, IMAGE_CONTENT))) {
            assertEquals(EnumSet.of(GeometryFeature.MATERIALS, GeometryFeature.VERTEX_COLORS,
                    GeometryFeature.TEXTURES), staged.getRepairedFeatures());
            staged.getRepairedFeatures().clear();
            assertEquals(MULTI_BASES, staged.getRepairedFeatures().size());

            final var multi = assertInstanceOf(MultiProperties.class,
                    staged.getProperties().get(new ObjectKey(ROOT_PART, 5)));
            assertEquals(new ObjectKey(ROOT_PART, 1), multi.baseMaterials());
            assertEquals(new ObjectKey(ROOT_PART, 4), multi.textureGroup());
            assertEquals(new ObjectKey(ROOT_PART, 2), multi.colorGroup());
            assertEquals(2, multi.count());
            multi.staging().openFileAccess();
            assertArrayEquals(new int[]{1, 1, 0, 0, 0, 1}, multi.staging().readInts(0, Integer.BYTES, MULTI_INTS));

            final var groups = staged.getTriangleGroups(new ObjectKey(ROOT_PART, 6));
            assertEquals(2, groups.size());
            assertEquals(new ObjectKey(ROOT_PART, 5), groups.get(0).getProperty());
            assertEquals(1, groups.get(0).getBaseIndex());
            assertEquals(0, groups.get(1).getBaseIndex());
            assertArrayEquals(new int[]{0, 1, 3, 1, 1, 1}, triangles(staged, groups.get(1)));
        }
    }

    /**
     * Checks that the entries of multiproperties written in the core namespace, as the samples of the 3MF Consortium
     * do, are read like those of the materials namespace.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenMultiEntriesAreInTheCoreNamespace_readsThem() throws IOException, GeometryDataException {
        final var xml = model("", "<resources>" + basesAndTextures()
                + "<m:multiproperties id=\"5\" pids=\"1 2 4 1 2 4\">"
                + "<multi pindices=\"1 0 1 0 0 0\"/><multi pindices=\"0 1 0 0 0 0\"/></m:multiproperties>"
                + object(6, "", "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"5\" p1=\"0\" p2=\"1\" p3=\"0\"/>")
                + "</resources>");

        try (var staged = read(xml, Map.of(IMAGE_PART, IMAGE_CONTENT))) {
            final var multi = assertInstanceOf(MultiProperties.class,
                    staged.getProperties().get(new ObjectKey(ROOT_PART, 5)));
            assertEquals(2, multi.count());
        }
    }

    /**
     * Checks that the missing indices of a multiproperties entry are zero and that the extra ones are ignored.
     *
     * @throws IOException           if the package cannot be written or the data cannot be staged.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenMultiEntriesHaveFewerOrMoreIndices_usesZeroAndIgnoresTheRest()
            throws IOException, GeometryDataException {
        final var xml = model("", "<resources>" + basesAndTextures()
                + "<m:multiproperties id=\"5\" pids=\"1 2\"><m:multi pindices=\"1\"/>"
                + "<m:multi pindices=\"0 1 9\"/></m:multiproperties>" + object(6, "", "") + "</resources>");

        try (var staged = read(xml, Map.of(IMAGE_PART, IMAGE_CONTENT))) {
            final var multi = assertInstanceOf(MultiProperties.class,
                    staged.getProperties().get(new ObjectKey(ROOT_PART, 5)));
            assertEquals(2, multi.count());
            multi.staging().openFileAccess();
            assertArrayEquals(new int[]{1, NONE, 0, 0, NONE, 1},
                    multi.staging().readInts(0, Integer.BYTES, 2 * ThreeMFStagedModel.MULTI_INTS));
        }
    }

    /**
     * Checks that a triangle without p1 has the default property of its object, whatever its pid, and that p1 is used
     * for the whole triangle when p2 or p3 are missing.
     *
     * @throws IOException           if the package cannot be written or the data cannot be staged.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenTriangleLacksIndices_usesDefaultsOfTheSpecification() throws IOException, GeometryDataException {
        final var xml = model("", "<resources>" + basesAndTextures()
                + object(6, "pid=\"2\" pindex=\"1\"", "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"2\"/>"
                + "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"1\"/>"
                + "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"2\" p1=\"0\" p2=\"1\"/>") + "</resources>");

        try (var staged = read(xml, Map.of(IMAGE_PART, IMAGE_CONTENT))) {
            final var groups = staged.getTriangleGroups(new ObjectKey(ROOT_PART, 6));
            assertEquals(1, groups.size());
            assertEquals(new ObjectKey(ROOT_PART, 2), groups.getFirst().getProperty());
            assertArrayEquals(new int[]{0, 1, 2, 1, 1, 1, 0, 1, 2, 1, 1, 1, 0, 1, 2, 0, 0, 0},
                    triangles(staged, groups.getFirst()));
        }
    }

    /**
     * Checks multiproperties that have no layers of some kinds, and many entries read by windows.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenMultiPropertiesHaveManyEntries_resolvesBaseMaterialsAcrossWindows()
            throws IOException, GeometryDataException {
        final var entries = new StringBuilder();
        for (var i = 0; i < MULTI_ENTRIES; i++) {
            entries.append("<m:multi pindices=\"").append(i % MULTI_BASES).append("\"/>");
        }
        final var xml = model("", "<resources><basematerials id=\"1\"><base name=\"a\" displaycolor=\"#000000\"/>"
                + "<base name=\"b\" displaycolor=\"#000000\"/><base name=\"c\" displaycolor=\"#000000\"/>"
                + "</basematerials><m:multiproperties id=\"2\" pids=\"1\">" + entries + "</m:multiproperties>"
                + object(3, "", "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"2\" p1=\"5\"/>"
                + "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"2\" p1=\"1030\"/>"
                + "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"2\" p1=\"2499\"/>"
                + "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"2\" p1=\"7\"/>") + "</resources>");

        try (var staged = read(xml)) {
            final var groups = staged.getTriangleGroups(new ObjectKey(ROOT_PART, 3));
            assertEquals(MULTI_BASES, groups.size());
            assertEquals(2, groups.get(0).getBaseIndex());
            assertEquals(1, groups.get(1).getBaseIndex());
            assertEquals(2, groups.get(1).getTriangleCount());
            assertEquals(0, groups.get(2).getBaseIndex());
        }
    }

    /**
     * Checks that composite materials use the first of their base materials, alone or inside multiproperties.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenCompositeMaterials_useFirstBaseMaterial() throws IOException, GeometryDataException {
        final var xml = model("", "<resources><basematerials id=\"1\"><base name=\"a\" displaycolor=\"#000000\"/>"
                + "<base name=\"b\" displaycolor=\"#000000\"/><base name=\"c\" displaycolor=\"#000000\"/>"
                + "</basematerials><m:compositematerials id=\"2\" matid=\"1\" matindices=\"2 0\">"
                + "<m:composite values=\"0.5 0.5\"/><m:composite values=\"1 0\"/></m:compositematerials>"
                + "<m:multiproperties id=\"3\" pids=\"2\"><m:multi pindices=\"1\"/></m:multiproperties>"
                + "<m:multiproperties id=\"4\" pids=\"1 2\"><m:multi pindices=\"1 0\"/></m:multiproperties>"
                + object(5, "", "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"2\" p1=\"1\"/>"
                + "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"3\" p1=\"0\"/>"
                + "<triangle v1=\"0\" v2=\"1\" v3=\"3\" pid=\"4\" p1=\"0\"/>") + "</resources>");

        try (var staged = read(xml)) {
            final var groups = staged.getTriangleGroups(new ObjectKey(ROOT_PART, 5));
            assertEquals(BASE_COUNT, groups.size());
            assertEquals(new ObjectKey(ROOT_PART, 1), groups.get(0).getProperty());
            assertEquals(2, groups.get(0).getBaseIndex());
            assertEquals(new ObjectKey(ROOT_PART, 3), groups.get(1).getProperty());
            assertEquals(2, groups.get(1).getBaseIndex());
            assertEquals(new ObjectKey(ROOT_PART, 4), groups.get(2).getProperty());
            assertEquals(1, groups.get(2).getBaseIndex());
            assertEquals(EnumSet.of(GeometryFeature.MATERIALS), staged.getRepairedFeatures());
        }
    }

    /**
     * Checks that the supported extensions can be required, with any prefix.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenSupportedExtensionsAreRequired_isRead() throws IOException, GeometryDataException {
        final var xml = model("requiredextensions=\"m p t\" xmlns:t=\"" + ThreeMFModelReader.NS_TRIANGLE_SETS + "\"",
                "<resources>" + object(1, "p:UUID=\"abc\"", PLAIN_TRIANGLE) + "</resources>");

        try (var staged = read(xml)) {
            assertEquals(1, staged.getScene().getTotalTriangles(), 0.0);
        }
    }

    /**
     * Checks that an unsupported required extension is named with its namespace.
     *
     * @throws IOException if the model cannot be written.
     */
    @Test
    void read_whenUnsupportedExtensionIsRequired_throwsGeometryDataExceptionWithNameAndNamespace() throws IOException {
        final var xml = model("requiredextensions=\"m b\"", "");

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertTrue(e.getMessage().contains("'b'"), e.getMessage());
        assertTrue(e.getMessage().contains(NS_BEAM_LATTICE), e.getMessage());
    }

    /**
     * Checks that a required extension with an undeclared prefix is an error.
     *
     * @throws IOException if the model cannot be written.
     */
    @Test
    void read_whenRequiredPrefixIsNotDeclared_throwsGeometryDataException() throws IOException {
        final var xml = model("requiredextensions=\"zz\"", "");

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertTrue(e.getMessage().contains("zz"), e.getMessage());
        assertTrue(e.getMessage().contains("not declared"), e.getMessage());
    }

    /**
     * Checks that elements of other namespaces are skipped, at any level.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenElementsOfOtherNamespaces_skipsThem() throws IOException, GeometryDataException {
        final var xml = model("", "<metadata name=\"Title\">x</metadata><x:extra><x:child/></x:extra>"
                + "<resources><x:resource id=\"1\"><object id=\"9\"/></x:resource>"
                + "<object id=\"1\"><x:info a=\"b\"/><mesh>" + VERTICES + "<b:beamlattice minlength=\"1\">"
                + "<b:beams><b:beam v1=\"0\" v2=\"1\"/></b:beams></b:beamlattice>"
                + "<triangles>" + PLAIN_TRIANGLE + "<x:ignored/></triangles></mesh></object>"
                + "</resources><build><x:other/><item objectid=\"1\"/></build>");

        try (var staged = read(xml)) {
            assertEquals(1, staged.getScene().getTotalTriangles(), 0.0);
        }
    }

    /**
     * Checks an object with only a beam lattice, which is an empty mesh.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenObjectHasNoMesh_returnsEmptyMesh() throws IOException, GeometryDataException {
        final var xml = model("", "<resources><object id=\"1\"><b:beamlattice/></object></resources>"
                + "<build><item objectid=\"1\"/></build>");

        try (var staged = read(xml)) {
            final var instance = staged.getScene().iterator().next();
            assertEquals(0, instance.mesh().vertexCount());
            assertEquals(0, instance.mesh().triangleCount());
        }
    }

    /**
     * Checks a model that uses other prefixes for the core and the materials namespaces.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenOtherPrefixes_isRead() throws IOException, GeometryDataException {
        final var xml = XML_DECLARATION + "\n<c:model xmlns:c=\"" + ThreeMFFormat.NS_CORE + "\" xmlns:mat=\""
                + ThreeMFFormat.NS_MATERIALS + "\" unit=\"micron\"><c:resources>"
                + "<mat:colorgroup id=\"2\"><mat:color color=\"#102030\"/></mat:colorgroup>"
                + "<c:object id=\"1\" pid=\"2\" pindex=\"0\"><c:mesh><c:vertices>"
                + "<c:vertex x=\"0\" y=\"0\" z=\"0\"/><c:vertex x=\"1\" y=\"0\" z=\"0\"/>"
                + "<c:vertex x=\"0\" y=\"1\" z=\"0\"/></c:vertices><c:triangles>"
                + "<c:triangle v1=\"0\" v2=\"1\" v3=\"2\"/></c:triangles></c:mesh></c:object></c:resources>"
                + "<c:build><c:item objectid=\"1\"/></c:build></c:model>";

        try (var staged = read(xml)) {
            assertEquals(ThreeMFUnit.MICRON, staged.getUnit());
            final var groups = staged.getTriangleGroups(new ObjectKey(ROOT_PART, 1));
            assertEquals(new ObjectKey(ROOT_PART, 2), groups.getFirst().getProperty());
            assertArrayEquals(new int[]{0, 1, 2, 0, 0, 0}, triangles(staged, groups.getFirst()));
        }
    }

    /**
     * Checks a model in UTF-16, with non-ASCII names.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenModelIsUtf16_decodesNames() throws IOException, GeometryDataException {
        final var name = "\u00dcn\u00ef \u2603 \uD83D\uDE00";
        final var xml = model("", "<resources>" + object(1, "name=\"" + name + "\"", PLAIN_TRIANGLE)
                + "</resources><build><item objectid=\"1\"/></build>").replace("UTF-8", "UTF-16");

        try (var staged = read(xml.getBytes(StandardCharsets.UTF_16), Map.of())) {
            assertEquals(name, staged.getScene().iterator().next().name());
        }
    }

    /**
     * Checks components that refer to another part, which is read once even when referred to with other case.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenComponentsReferToOtherPart_readsItOnce() throws IOException, GeometryDataException {
        final var root = model("", "<resources>" + object(1, "", PLAIN_TRIANGLE)
                + "<object id=\"3\" name=\"assembly\"><components>"
                + "<component objectid=\"1\" p:path=\"/3D/other.model\" transform=\"1 0 0 0 1 0 0 0 1 1 2 3\"/>"
                + "<component objectid=\"1\" p:path=\"other.MODEL\"/><component objectid=\"1\"/>"
                + "</components></object></resources><build><item objectid=\"3\" p:UUID=\"u\"/></build>");
        final var other = model("requiredextensions=\"p\"", "<resources>" + object(1, "", PLAIN_TRIANGLE
                + "<triangle v1=\"1\" v2=\"2\" v3=\"3\"/>") + "</resources><build><item objectid=\"1\"/></build>");

        try (var staged = read(root, Map.of(OTHER_PART, other.getBytes(StandardCharsets.UTF_8)))) {
            final var instances = new ArrayList<ThreeMFScene.Instance>();
            staged.getScene().forEach(instances::add);
            assertEquals(MULTI_BASES, instances.size());
            assertEquals(new ObjectKey(OTHER_PART, 1), instances.get(0).object());
            assertEquals(new ObjectKey(OTHER_PART, 1), instances.get(1).object());
            assertEquals(new ObjectKey(ROOT_PART, 1), instances.get(2).object());
            assertEquals("assembly", instances.get(0).name());
            assertEquals(TRANSLATION_Z, instances.get(0).transform()[Z_INDEX], 0.0);
            assertEquals((VERTEX_COUNT * 2) * ThreeMFStagedModel.VERTEX_BYTES, staged.getVertices().position());
            assertEquals(2, staged.getTriangleGroups(new ObjectKey(OTHER_PART, 1)).getFirst().getTriangleCount());
        }
    }

    /**
     * Checks 1000 materials whose triangles are interleaved, with a memory limit so small that blocks are written all
     * the time.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenManyMaterialsAreInterleavedWithTinyBudget_groupsEachMaterial()
            throws IOException, GeometryDataException {
        final var xml = interleaved();

        try (var staged = read(xml.getBytes(StandardCharsets.UTF_8), Map.of(), TINY_BUDGET)) {
            assertInterleaved(staged);
            assertTrue(staged.getTriangleGroups(new ObjectKey(ROOT_PART, 2)).getFirst().getBlockCount() > 1);
        }
    }

    /**
     * Checks 1000 materials whose triangles are interleaved, with the default memory limit.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenManyMaterialsAreInterleaved_groupsEachMaterial() throws IOException, GeometryDataException {
        try (var staged = read(interleaved())) {
            assertInterleaved(staged);
        }
    }

    /**
     * Checks that a mesh with a single material is written in blocks of a bounded size, in order.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void read_whenManyTrianglesOfOneMaterial_writesBoundedBlocksInOrder() throws IOException, GeometryDataException {
        final var triangles = new StringBuilder();
        for (var i = 0; i < MANY_TRIANGLES; i++) {
            triangles.append("<triangle v1=\"").append(i % VERTEX_COUNT).append("\" v2=\"")
                    .append((i + 1) % VERTEX_COUNT).append("\" v3=\"").append((i + 2) % VERTEX_COUNT).append("\"/>");
        }
        final var xml = model("", "<resources>" + object(1, "", triangles.toString()) + "</resources>");

        try (var staged = read(xml)) {
            final var group = staged.getTriangleGroups(new ObjectKey(ROOT_PART, 1)).getFirst();
            assertEquals(MANY_TRIANGLES, group.getTriangleCount());
            assertTrue(group.getBlockCount() >= MIN_BLOCKS);
            for (var b = 0; b < group.getBlockCount(); b++) {
                assertTrue(group.getBlockTriangles(b) <= TriangleBlocks.MAX_BLOCK_TRIANGLES);
                if (b > 0) {
                    assertEquals(group.getBlockPosition(b - 1) + (long) group.getBlockTriangles(b - 1)
                            * ThreeMFStagedModel.TRIANGLE_BYTES, group.getBlockPosition(b));
                }
            }
            final var values = triangles(staged, group);
            for (var i = 0; i < MANY_TRIANGLES; i++) {
                assertEquals(i % VERTEX_COUNT, values[i * ThreeMFStagedModel.TRIANGLE_INTS]);
                assertEquals((i + 2) % VERTEX_COUNT, values[i * ThreeMFStagedModel.TRIANGLE_INTS + 2]);
            }
        }
    }

    /**
     * Checks that the limit of memory must be positive.
     *
     * @throws IOException if the model cannot be written.
     */
    @Test
    void read_whenBudgetIsNotPositive_throwsIllegalArgumentException() throws IOException {
        final var bytes = model("", "").getBytes(StandardCharsets.UTF_8);

        assertThrows(IllegalArgumentException.class, () -> read(bytes, Map.of(), 0));
    }

    /**
     * Checks a package without a model.
     *
     * @throws IOException           if the package cannot be written.
     * @throws GeometryDataException if the package cannot be opened.
     */
    @Test
    void read_whenPackageHasNoModel_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var file = new File(tempDir, FILE_NAME);
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            out.putNextEntry(new ZipEntry("other.txt"));
            out.closeEntry();
        }

        try (var pkg = new ThreeMFPackage(file)) {
            assertThrows(GeometryDataException.class, () -> ThreeMFModelReader.read(pkg));
        }
    }

    /**
     * Checks documents that are not models.
     *
     * @param content content of the part.
     * @throws IOException if the model cannot be written.
     */
    @ParameterizedTest
    @MethodSource("invalidDocuments")
    void read_whenDocumentIsNotAModel_throwsGeometryDataException(final String content) throws IOException {
        assertThrows(GeometryDataException.class, () -> read(content));
    }

    /**
     * Checks invalid bodies of a model, which are rejected with the line.
     *
     * @param body     content of the model element.
     * @param expected text that the message must contain.
     * @throws IOException if the model cannot be written.
     */
    @ParameterizedTest
    @MethodSource("invalidBodies")
    void read_whenBodyIsInvalid_throwsGeometryDataExceptionWithLine(final String body, final String expected)
            throws IOException {
        final var xml = model("", body);

        final var e = assertThrows(GeometryDataException.class, () -> read(xml, Map.of(IMAGE_PART, IMAGE_CONTENT)));

        assertTrue(e.getMessage().contains(expected), e.getMessage());
        assertTrue(e.getMessage().contains("line "), e.getMessage());
    }

    /**
     * Checks that an item that refers to a missing object is rejected.
     *
     * @throws IOException if the model cannot be written.
     */
    @Test
    void read_whenItemRefersToMissingObject_throwsGeometryDataException() throws IOException {
        final var xml = model("", "<resources>" + object(1, "", PLAIN_TRIANGLE)
                + "</resources><build><item objectid=\"2\"/></build>");

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertTrue(e.getMessage().contains("Build item"), e.getMessage());
    }

    /**
     * Gets documents that are not models.
     *
     * @return contents.
     */
    private static Stream<String> invalidDocuments() {
        return Stream.of("", "<model", XML_DECLARATION + "<other/>",
                "<!DOCTYPE model [<!ENTITY x \"y\">]><model xmlns=\"" + ThreeMFFormat.NS_CORE + "\"/>",
                "<model/>");
    }

    /**
     * Gets invalid bodies and a text of their messages.
     *
     * @return pairs of body and expected text.
     */
    private static Stream<Arguments> invalidBodies() {
        final var bad = "<triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"%d\" p1=\"%d\"/>";
        return Stream.of(
                Arguments.of("<resources>" + object(1, "", "<triangle v2=\"1\" v3=\"2\"/>") + "</resources>",
                        "Missing"),
                Arguments.of("<resources>" + object(1, "", "<triangle v1=\"x\" v2=\"1\" v3=\"2\"/>")
                        + "</resources>", "not an integer"),
                Arguments.of("<resources>" + object(1, "", "<triangle v1=\"-1\" v2=\"1\" v3=\"2\"/>")
                        + "</resources>", "out of range"),
                Arguments.of(vertex("x=\"NaN\" y=\"0\" z=\"0\""), "not finite"),
                Arguments.of(vertex("x=\"0\" y=\"1e999\" z=\"0\""), "not finite"),
                Arguments.of(vertex("x=\"0\" y=\"0\" z=\"-1e60\""), "not finite"),
                Arguments.of(vertex("x=\"abc\" y=\"0\" z=\"0\""), "not a number"),
                Arguments.of(vertex("x=\"0\" z=\"0\""), "Missing"),
                Arguments.of("<resources>" + object(1, "", "") + object(1, "", "") + "</resources>",
                        "Repeated identifier"),
                Arguments.of("<resources><m:colorgroup id=\"1\"/>" + object(1, "", "") + "</resources>",
                        "Repeated identifier"),
                Arguments.of("<resources>" + object(-1, "", "") + "</resources>", "negative"),
                Arguments.of("<resources><object><mesh/></object></resources>", "Missing"),
                Arguments.of("<resources><object id=\"1\"><mesh/><components/><mesh/></object></resources>"
                        .replace("<components/>", "<components><component objectid=\"1\"/></components>"),
                        "has a mesh and components"),
                Arguments.of("<resources><basematerials id=\"2\"><base displaycolor=\"#000000\"/></basematerials>"
                        + object(1, "", String.format(bad, 2, FAR_INDEX)) + "</resources>", "out of range"),
                Arguments.of("<resources><m:colorgroup id=\"2\"><m:color color=\"#000000\"/></m:colorgroup>"
                        + object(1, "", String.format(bad, 2, 1)) + "</resources>", "out of range"),
                Arguments.of("<resources>" + object(1, "", String.format(bad, MISSING_ID, 0)) + "</resources>",
                        "missing resource"),
                Arguments.of("<resources><m:texture2d id=\"2\" path=\"/3D/Textures/a.png\" contenttype=\"image/png\"/>"
                        + object(1, "", String.format(bad, 2, 0)) + "</resources>", "not a group"),
                Arguments.of("<resources><m:texture2d id=\"2\" path=\"/3D/Textures/none.png\" "
                        + "contenttype=\"image/png\"/></resources>", "Missing image part"),
                Arguments.of("<resources><m:texture2d id=\"2\" contenttype=\"image/png\"/></resources>", "Missing"),
                Arguments.of("<resources><m:texture2dgroup id=\"2\" texid=\"7\"/></resources>", "does not exist"),
                Arguments.of("<resources><m:colorgroup id=\"2\"><m:color color=\"#12\"/></m:colorgroup></resources>",
                        "Invalid color"),
                Arguments.of("<resources><m:colorgroup id=\"2\"><m:color color=\"#GGGGGG\"/></m:colorgroup>"
                        + "</resources>", "Invalid color"),
                Arguments.of("<resources><m:colorgroup id=\"2\"><m:color/></m:colorgroup></resources>", "Missing"),
                Arguments.of("<resources><m:multiproperties id=\"2\" pids=\"\"/></resources>", "no layers"),
                Arguments.of("<resources><m:multiproperties id=\"2\" pids=\"7\"/></resources>", "does not exist"),
                Arguments.of("<resources><m:texture2d id=\"2\" path=\"/3D/Textures/a.png\" contenttype=\"image/png\"/>"
                        + "<m:multiproperties id=\"3\" pids=\"2\"/></resources>", "not a property group"),
                Arguments.of("<resources><m:colorgroup id=\"2\"><m:color color=\"#000000\"/></m:colorgroup>"
                        + "<m:multiproperties id=\"3\" pids=\"2\"><m:multi pindices=\"4\"/></m:multiproperties>"
                        + "</resources>", "out of range"),
                Arguments.of("<resources><m:compositematerials id=\"2\" matid=\"1\" matindices=\"0\"/></resources>",
                        "do not exist"),
                Arguments.of("<resources><basematerials id=\"1\"><base displaycolor=\"#000000\"/></basematerials>"
                        + "<m:compositematerials id=\"2\" matid=\"1\" matindices=\"3\"/></resources>", "out of range"),
                Arguments.of("<resources><basematerials id=\"1\"><base displaycolor=\"#000000\"/></basematerials>"
                        + "<m:compositematerials id=\"2\" matid=\"1\" matindices=\"\"/></resources>", "out of range"),
                Arguments.of("<resources><object id=\"1\"><components><component objectid=\"1\" "
                        + "p:path=\"/3D/none.model\"/></components></object></resources>", "Missing part"),
                Arguments.of("<resources>" + object(1, "", PLAIN_TRIANGLE) + "</resources>"
                        + "<build><item objectid=\"1\" transform=\"1 2 3\"/></build>", "Invalid transform"),
                Arguments.of("<resources><object id=\"1\"></resources>", "Malformed XML")
        );
    }

    /**
     * Gets a body with a vertex.
     *
     * @param attributes attributes of the vertex.
     * @return body of the model.
     */
    private static String vertex(final String attributes) {
        return "<resources><object id=\"1\"><mesh><vertices><vertex " + attributes + "/></vertices></mesh></object>"
                + "</resources>";
    }

    /**
     * Gets 1000 materials and triangles that use them in turn.
     *
     * @return model.
     */
    private static String interleaved() {
        final var xml = new StringBuilder("<resources><basematerials id=\"1\">");
        for (var i = 0; i < MATERIALS; i++) {
            xml.append("<base name=\"m").append(i).append("\" displaycolor=\"#0000FF\"/>");
        }
        xml.append("</basematerials>");
        final var triangles = new StringBuilder();
        for (var i = 0; i < MATERIALS * TRIANGLES_PER_MATERIAL; i++) {
            triangles.append("<triangle v1=\"").append(i % VERTEX_COUNT).append("\" v2=\"")
                    .append((i + 1) % VERTEX_COUNT).append("\" v3=\"").append((i + 2) % VERTEX_COUNT)
                    .append("\" pid=\"1\" p1=\"").append(i % MATERIALS).append("\"/>");
        }
        xml.append(object(2, "", triangles.toString())).append("</resources>");
        return model("", xml.toString());
    }

    /**
     * Checks the groups of the interleaved model.
     *
     * @param staged staged model.
     * @throws IOException           if the staging cannot be read.
     * @throws GeometryDataException if the staging is truncated.
     */
    private static void assertInterleaved(final ThreeMFStagedModel staged) throws IOException, GeometryDataException {
        final var groups = staged.getTriangleGroups(new ObjectKey(ROOT_PART, 2));
        assertEquals(MATERIALS, groups.size());
        for (var k = 0; k < MATERIALS; k++) {
            final var group = groups.get(k);
            assertEquals(k, group.getBaseIndex());
            assertEquals(new ObjectKey(ROOT_PART, 1), group.getProperty());
            assertEquals(TRIANGLES_PER_MATERIAL, group.getTriangleCount());
            final var values = triangles(staged, group);
            for (var t = 0; t < TRIANGLES_PER_MATERIAL; t++) {
                final var i = k + t * MATERIALS;
                final var offset = t * ThreeMFStagedModel.TRIANGLE_INTS;
                assertArrayEquals(new int[]{i % VERTEX_COUNT, (i + 1) % VERTEX_COUNT, (i + 2) % VERTEX_COUNT, k, k, k},
                        java.util.Arrays.copyOfRange(values, offset, offset + ThreeMFStagedModel.TRIANGLE_INTS));
            }
        }
    }

    /**
     * Gets base materials, an image, and texture coordinates and colors, with identifiers 1 to 4.
     *
     * @return resources.
     */
    private static String basesAndTextures() {
        return "<basematerials id=\"1\"><base name=\"a\" displaycolor=\"#000000\"/>"
                + "<base name=\"b\" displaycolor=\"#FFFFFF\"/></basematerials>"
                + "<m:colorgroup id=\"2\"><m:color color=\"#000000\"/><m:color color=\"#FFFFFF\"/></m:colorgroup>"
                + "<m:texture2d id=\"3\" path=\"/3D/Textures/a.png\" contenttype=\"image/png\"/>"
                + "<m:texture2dgroup id=\"4\" texid=\"3\"><m:tex2coord u=\"0\" v=\"0\"/><m:tex2coord u=\"1\" v=\"1\"/>"
                + "</m:texture2dgroup>";
    }

    /**
     * Gets an object with a mesh of {@link #VERTICES}.
     *
     * @param id         identifier.
     * @param attributes other attributes of the object.
     * @param triangles  triangles.
     * @return XML of the object.
     */
    private static String object(final int id, final String attributes, final String triangles) {
        return "<object id=\"" + id + "\" " + attributes + "><mesh>" + VERTICES + "<triangles>" + triangles
                + "</triangles></mesh></object>";
    }

    /**
     * Gets a model with the namespaces used by the tests: {@code m} for materials, {@code p} for production and
     * {@code b} for beam lattices, and {@code x} for an unknown one.
     *
     * @param attributes attributes of the model element.
     * @param body       content of the model.
     * @return XML of the model, where the element starts at line 2 and its content at line 3.
     */
    private static String model(final String attributes, final String body) {
        return XML_DECLARATION + "\n<model xmlns=\"" + ThreeMFFormat.NS_CORE + "\" xmlns:m=\""
                + ThreeMFFormat.NS_MATERIALS + "\" xmlns:p=\"" + ThreeMFFormat.NS_PRODUCTION + "\" xmlns:b=\""
                + NS_BEAM_LATTICE + "\" xmlns:x=\"" + NS_OTHER + "\" " + attributes + ">\n" + body + "</model>";
    }

    /**
     * Writes a package with a model and reads it.
     *
     * @param model text of the model.
     * @return staged model.
     * @throws IOException           if the package cannot be written or the data cannot be staged.
     * @throws GeometryDataException if the model is rejected.
     */
    private ThreeMFStagedModel read(final String model) throws IOException, GeometryDataException {
        return read(model, Map.of());
    }

    /**
     * Writes a package with a model and other parts, and reads it.
     *
     * @param model  text of the model.
     * @param others other parts by name.
     * @return staged model.
     * @throws IOException           if the package cannot be written or the data cannot be staged.
     * @throws GeometryDataException if the model is rejected.
     */
    private ThreeMFStagedModel read(final String model, final Map<String, byte[]> others)
            throws IOException, GeometryDataException {
        return read(model.getBytes(StandardCharsets.UTF_8), others);
    }

    /**
     * Writes a package with a model and other parts, and reads it.
     *
     * @param model  bytes of the model.
     * @param others other parts by name.
     * @return staged model.
     * @throws IOException           if the package cannot be written or the data cannot be staged.
     * @throws GeometryDataException if the model is rejected.
     */
    private ThreeMFStagedModel read(final byte[] model, final Map<String, byte[]> others)
            throws IOException, GeometryDataException {
        return read(model, others, ThreeMFModelReader.DEFAULT_MAX_BUFFERED_INTS);
    }

    /**
     * Writes a package with a model and other parts, and reads it.
     *
     * @param model  bytes of the model.
     * @param others other parts by name.
     * @param budget limit of the memory of the blocks, in integers.
     * @return staged model.
     * @throws IOException           if the package cannot be written or the data cannot be staged.
     * @throws GeometryDataException if the model is rejected.
     */
    private ThreeMFStagedModel read(final byte[] model, final Map<String, byte[]> others, final long budget)
            throws IOException, GeometryDataException {
        final var entries = new LinkedHashMap<String, byte[]>();
        entries.put(ThreeMFFormat.ENTRY_ROOT_RELS, ("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\""
                + ThreeMFFormat.NS_RELATIONSHIPS + "\"><Relationship Target=\"/" + ThreeMFFormat.ENTRY_MODEL
                + "\" Id=\"rel0\" Type=\"" + ThreeMFFormat.REL_TYPE_MODEL + "\"/></Relationships>")
                .getBytes(StandardCharsets.UTF_8));
        entries.put(ThreeMFFormat.ENTRY_MODEL, model);
        entries.putAll(others);
        final var file = new File(tempDir, FILE_NAME);
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            for (final var entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        try (var pkg = new ThreeMFPackage(file)) {
            return ThreeMFModelReader.read(pkg, budget);
        }
    }

    /**
     * Reads the vertices that were staged.
     *
     * @param staged   staged model.
     * @param position position of the first value, in bytes.
     * @param count    number of floats.
     * @return values.
     * @throws IOException           if the staging cannot be read.
     * @throws GeometryDataException if the staging is truncated.
     */
    private static float[] vertices(final ThreeMFStagedModel staged, final long position, final int count)
            throws IOException, GeometryDataException {
        staged.getVertices().openFileAccess();
        return staged.getVertices().readFloats(position, count);
    }

    /**
     * Reads all the triangles of a group, in order.
     *
     * @param staged staged model.
     * @param group  group.
     * @return values, 6 for each triangle.
     * @throws IOException           if the staging cannot be read.
     * @throws GeometryDataException if the staging is truncated.
     */
    private static int[] triangles(final ThreeMFStagedModel staged, final TriangleGroup group)
            throws IOException, GeometryDataException {
        staged.getTriangles().openFileAccess();
        final var result = new int[(int) group.getTriangleCount() * ThreeMFStagedModel.TRIANGLE_INTS];
        var done = 0;
        for (var b = 0; b < group.getBlockCount(); b++) {
            final var values = staged.getTriangles().readInts(group.getBlockPosition(b), Integer.BYTES,
                    group.getBlockTriangles(b) * ThreeMFStagedModel.TRIANGLE_INTS);
            System.arraycopy(values, 0, result, done, values.length);
            done += values.length;
        }
        return result;
    }
}
