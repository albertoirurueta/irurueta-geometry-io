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

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.threemf.ThreeMFFormat;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ThreeMFChunkWriter}.
 */
class ThreeMFChunkWriterTest {

    /**
     * Namespace of the core specification.
     */
    private static final String CORE = ThreeMFFormat.NS_CORE;

    /**
     * Namespace of the materials extension.
     */
    private static final String MATERIALS = ThreeMFFormat.NS_MATERIALS;

    /**
     * Part name of the first image.
     */
    private static final String PART_A = "/3D/Textures/a.png";

    /**
     * Part name of the second image.
     */
    private static final String PART_B = "/3D/Textures/b.jpeg";

    /**
     * File name of the first image.
     */
    private static final String IMAGE_A = "a.png";

    /**
     * File name of the second image.
     */
    private static final String IMAGE_B = "b.jpg";

    /**
     * Identifier of the first texture.
     */
    private static final int ID_A = 1;

    /**
     * Identifier of the second texture.
     */
    private static final int ID_B = 2;

    /**
     * Number of floats of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of triangles that fill more than the buffer of the writer.
     */
    private static final int MANY_TRIANGLES = 6000;

    /**
     * Number of components of an RGB colour.
     */
    private static final int RGB = 3;

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA = 4;

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX = 4;

    /**
     * Number of objects of an assembly of two chunks.
     */
    private static final int ASSEMBLY_OBJECTS = 3;

    /**
     * Number of colours of two chunks of grey colours.
     */
    private static final int GREY_COLORS = 4;

    /**
     * Level of a colour.
     */
    private static final short FULL = 255;

    /**
     * Level of a colour.
     */
    private static final short LOW = 16;

    /**
     * Transparency of a material, in percent.
     */
    private static final short HALF_TRANSPARENT = 50;

    /**
     * Level of a colour.
     */
    private static final short LEVEL_ONE = 1;

    /**
     * Level of a colour.
     */
    private static final short LEVEL_TWO = 2;

    /**
     * Level of a colour.
     */
    private static final short LEVEL_THREE = 3;

    /**
     * Level of a colour.
     */
    private static final short LEVEL_TEN = 10;

    /**
     * Level of a colour.
     */
    private static final short LEVEL_ELEVEN = 11;

    /**
     * Level of a colour.
     */
    private static final short LEVEL_TWENTY = 20;

    /**
     * Level of a colour.
     */
    private static final short LEVEL_THIRTY = 30;

    /**
     * Linear alpha of a colour.
     */
    private static final float HALF = 0.5f;

    /**
     * Number of kinds of maps that are lost one by one.
     */
    private static final int MAP_KINDS = 8;

    /**
     * Scale along Y of a transform.
     */
    private static final double SCALE_Y = 3.0;

    /**
     * Scale along Z of a transform.
     */
    private static final double SCALE_Z = 4.0;

    /**
     * Coordinate that needs an exponent.
     */
    private static final float LARGE = 1.0e10f;

    /**
     * Coordinate that needs a negative exponent.
     */
    private static final float SMALL = 1.0e-7f;

    /**
     * Negative coordinate with a fraction.
     */
    private static final float NEGATIVE = -1.5f;

    /**
     * Error allowed when comparing doubles.
     */
    private static final double ERROR = 1e-9;

    /**
     * Translation along X.
     */
    private static final double TRANSLATION_X = 5.0;

    /**
     * Translation along Y.
     */
    private static final double TRANSLATION_Y = -2.0;

    /**
     * Scale of the texture.
     */
    private static final float TEXTURE_SCALE = 2.0f;

    /**
     * Offset of the texture.
     */
    private static final float TEXTURE_OFFSET = 0.25f;

    /**
     * Triangle with positions in the plane Z = 0.
     */
    private static final float[] TRIANGLE = {0, 0, 0, 1, 0, 0, 0, 1, 0};

    /**
     * Quad of two triangles with four vertices.
     */
    private static final float[] QUAD = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Indices of the two triangles of the quad.
     */
    private static final int[] QUAD_INDICES = {0, 1, 2, 0, 2, 3};

    /**
     * Writes a chunk of one triangle and checks the core of the document.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenOneTriangle_writesObjectAndItem() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var lost = fixture.writer.writeChunk(triangle());
        final var document = fixture.finish();

        assertTrue(lost.isEmpty());
        final var model = document.getDocumentElement();
        assertEquals("model", model.getLocalName());
        assertEquals(CORE, model.getNamespaceURI());
        assertEquals("millimeter", model.getAttribute("unit"));
        assertEquals("en-US", model.getAttributeNS(XMLConstants.XML_NS_URI, "lang"));
        assertEquals(1, elements(document, CORE, "object").size());
        assertEquals(0, elements(document, CORE, "component").size());
        assertEquals(XYZ, elements(document, CORE, "vertex").size());
        final var triangle = elements(document, CORE, "triangle").get(0);
        assertEquals("0", triangle.getAttribute("v1"));
        assertEquals("1", triangle.getAttribute("v2"));
        assertEquals("2", triangle.getAttribute("v3"));
        assertFalse(triangle.hasAttribute("p1"));
        final var object = elements(document, CORE, "object").get(0);
        assertEquals("model", object.getAttribute("type"));
        assertFalse(object.hasAttribute("pid"));
        final var item = elements(document, CORE, "item").get(0);
        assertEquals(object.getAttribute("id"), item.getAttribute("objectid"));
        assertFalse(item.hasAttribute("transform"));
    }

    /**
     * Writes the unit that is given.
     *
     * @throws Exception never happens.
     */
    @Test
    void begin_whenUnitIsInch_writesInch() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.INCH);
        final var document = fixture.finish();

        assertEquals("inch", document.getDocumentElement().getAttribute("unit"));
    }

    /**
     * Writes a document without chunks.
     *
     * @throws Exception never happens.
     */
    @Test
    void end_whenNoChunks_writesEmptyResourcesAndBuild() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var document = fixture.finish();

        assertEquals(1, elements(document, CORE, "resources").size());
        assertEquals(1, elements(document, CORE, "build").size());
        assertEquals(0, elements(document, CORE, "item").size());
        assertEquals(0, elements(document, CORE, "object").size());
    }

    /**
     * Several chunks make an assembly with a single item.
     *
     * @throws Exception never happens.
     */
    @Test
    void end_whenSeveralChunks_writesAssemblyWithOneItem() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var first = triangle();
        first.setName("first");
        final var second = triangle();
        second.setName("second");
        fixture.writer.writeChunk(first);
        fixture.writer.writeChunk(second);
        final var document = fixture.finish();

        final var objects = elements(document, CORE, "object");
        assertEquals(ASSEMBLY_OBJECTS, objects.size());
        assertEquals("first", objects.get(0).getAttribute("name"));
        assertEquals("second", objects.get(1).getAttribute("name"));
        assertFalse(objects.get(2).hasAttribute("name"));
        final var components = elements(document, CORE, "component");
        assertEquals(2, components.size());
        assertEquals(objects.get(0).getAttribute("id"), components.get(0).getAttribute("objectid"));
        assertEquals(objects.get(1).getAttribute("id"), components.get(1).getAttribute("objectid"));
        final var items = elements(document, CORE, "item");
        assertEquals(1, items.size());
        assertEquals(objects.get(2).getAttribute("id"), items.get(0).getAttribute("objectid"));
        for (final var component : components) {
            assertFalse(component.hasAttribute("transform"));
        }
    }

    /**
     * Equal positions are joined, with negative zero equal to zero.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenPositionsAreEqual_joinsThem() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, -0.0f, 0, 0, 1, 0, 0, 1, 1, 0});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(RGB + 1, elements(document, CORE, "vertex").size());
        final var triangles = elements(document, CORE, "triangle");
        assertEquals(2, triangles.size());
        assertEquals("0", triangles.get(1).getAttribute("v1"));
        assertEquals("1", triangles.get(1).getAttribute("v2"));
        assertEquals("3", triangles.get(1).getAttribute("v3"));
        for (final var vertex : elements(document, CORE, "vertex")) {
            assertFalse(vertex.getAttribute("x").startsWith("-"));
        }
    }

    /**
     * Triangles that repeat a vertex are dropped.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTriangleRepeatsAVertex_dropsIt() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(QUAD);
        chunk.setIndicesData(new int[]{0, 1, 2, 0, 0, 3});
        fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(1, elements(document, CORE, "triangle").size());
    }

    /**
     * A chunk whose triangles all repeat a vertex is skipped, with nothing written for it.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNoTriangleIsLeft_skipsChunk() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setIndicesData(new int[]{0, 1, 1});
        chunk.setName("skipped");
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertTrue(lost.isEmpty());
        assertEquals(0, elements(document, CORE, "object").size());
        assertEquals(0, elements(document, CORE, "item").size());
    }

    /**
     * A chunk with empty indices is skipped.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenIndicesAreEmpty_skipsChunk() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setIndicesData(new int[0]);
        fixture.writer.writeChunk(chunk);

        assertEquals(0, elements(fixture.finish(), CORE, "object").size());
    }

    /**
     * A chunk without vertices is skipped.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNoVertices_skipsChunk() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var lost = fixture.writer.writeChunk(new DataChunk());

        assertTrue(lost.isEmpty());
        assertEquals(0, elements(fixture.finish(), CORE, "object").size());
    }

    /**
     * Points are skipped and reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenPoints_skipsChunkAndReportsPoints() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        final var lost = fixture.writer.writeChunk(chunk);

        assertEquals(Set.of(GeometryFeature.POINTS), lost);
        assertEquals(0, elements(fixture.finish(), CORE, "object").size());
    }

    /**
     * Lines are skipped and reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenLines_skipsChunkAndReportsLines() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE);
        chunk.setPrimitiveType(PrimitiveType.LINES);
        chunk.setIndicesData(new int[]{0, 1, 1, 2});
        final var lost = fixture.writer.writeChunk(chunk);

        assertEquals(Set.of(GeometryFeature.LINES), lost);
        assertEquals(0, elements(fixture.finish(), CORE, "object").size());
    }

    /**
     * A coordinate that is not finite is an error.
     */
    @Test
    void writeChunk_whenCoordinateIsNotFinite_throwsGeometryDataException() {
        for (final var value : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
            final var chunk = triangle();
            chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, value, 0, 0, 1, 0});

            assertThrows(GeometryDataException.class, () -> fixture.writer.writeChunk(chunk));
        }
    }

    /**
     * Arrays that are not consistent are an error.
     */
    @Test
    void writeChunk_whenArraysAreInconsistent_throwsGeometryDataException() {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setNormalsData(new float[]{0, 0, 1});

        assertThrows(GeometryDataException.class, () -> fixture.writer.writeChunk(chunk));
    }

    /**
     * Writing before beginning is an error.
     */
    @Test
    void writeChunk_whenNotBegun_throwsIllegalStateException() {
        final var writer = new ThreeMFChunkWriter(new ByteArrayOutputStream());
        final var chunk = triangle();

        assertThrows(IllegalStateException.class, () -> writer.writeChunk(chunk));
    }

    /**
     * Writing after the end is an error.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenEnded_throwsIllegalStateException() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.end();
        final var chunk = triangle();

        assertThrows(IllegalStateException.class, () -> fixture.writer.writeChunk(chunk));
    }

    /**
     * Beginning twice is an error.
     *
     * @throws Exception never happens.
     */
    @Test
    void begin_whenAlreadyBegun_throwsIllegalStateException() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);

        assertThrows(IllegalStateException.class, () -> fixture.writer.begin(ThreeMFUnit.MILLIMETER));
    }

    /**
     * Ending before beginning is an error.
     */
    @Test
    void end_whenNotBegun_throwsIllegalStateException() {
        final var writer = new ThreeMFChunkWriter(new ByteArrayOutputStream());

        assertThrows(IllegalStateException.class, writer::end);
    }

    /**
     * Ending twice is an error.
     *
     * @throws Exception never happens.
     */
    @Test
    void end_whenAlreadyEnded_throwsIllegalStateException() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.end();

        assertThrows(IllegalStateException.class, () -> fixture.writer.end());
    }

    /**
     * More triangles than fit in the buffer and in the table of positions are written correctly.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenManyTriangles_writesAllOfThem() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var coords = new float[MANY_TRIANGLES * 3 * XYZ];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = i;
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords);
        chunk.setIndicesData(consecutive(MANY_TRIANGLES * 3));
        fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(MANY_TRIANGLES * 3, elements(document, CORE, "vertex").size());
        assertEquals(MANY_TRIANGLES, elements(document, CORE, "triangle").size());
    }

    /**
     * Colours are written as a group with the distinct values and the corners of each triangle.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenColors_writesColorGroup() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = quad();
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{255, 0, 0, 255, 0, 255, 0, 255, 255, 0, 0, 255, 0, 0, 255, 128});
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertTrue(lost.isEmpty());
        final var colors = elements(document, MATERIALS, "color");
        assertEquals(RGB, colors.size());
        assertEquals("#FF0000FF", colors.get(0).getAttribute("color"));
        assertEquals("#00FF00FF", colors.get(1).getAttribute("color"));
        assertEquals("#0000FF80", colors.get(2).getAttribute("color"));
        final var group = elements(document, MATERIALS, "colorgroup").get(0);
        final var object = elements(document, CORE, "object").get(0);
        assertEquals(group.getAttribute("id"), object.getAttribute("pid"));
        assertEquals("0", object.getAttribute("pindex"));
        final var triangles = elements(document, CORE, "triangle");
        assertEquals("0", triangles.get(0).getAttribute("p1"));
        assertEquals("1", triangles.get(0).getAttribute("p2"));
        assertEquals("0", triangles.get(0).getAttribute("p3"));
        assertEquals("2", triangles.get(1).getAttribute("p3"));
    }

    /**
     * Each triangle with properties repeats the pid of its object, because some readers (lib3mf) ignore the indices of
     * a triangle that has no pid of its own.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenColors_writesPidInEveryTriangle() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = quad();
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{255, 0, 0, 255, 0, 255, 0, 255, 255, 0, 0, 255, 0, 0, 255, 128});
        fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        final var group = elements(document, MATERIALS, "colorgroup").get(0);
        final var triangles = elements(document, CORE, "triangle");
        assertEquals(2, triangles.size());
        for (final var triangle : triangles) {
            assertEquals(group.getAttribute("id"), triangle.getAttribute("pid"));
        }
    }

    /**
     * Grey colours with and without alpha, and RGB, are expanded.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenGreyColors_expandsThem() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var grey = triangle();
        grey.setColorComponents(1);
        grey.setColorData(new short[]{16, 32, 48});
        final var greyAlpha = triangle();
        greyAlpha.setColorComponents(2);
        greyAlpha.setColorData(new short[]{16, 64, 16, 64, 16, 64});
        fixture.writer.writeChunk(grey);
        fixture.writer.writeChunk(greyAlpha);
        final var document = fixture.finish();

        final var colors = elements(document, MATERIALS, "color");
        assertEquals("#101010FF", colors.get(0).getAttribute("color"));
        assertEquals("#202020FF", colors.get(1).getAttribute("color"));
        assertEquals("#303030FF", colors.get(2).getAttribute("color"));
        assertEquals("#10101040", colors.get(RGB).getAttribute("color"));
        assertEquals(GREY_COLORS, colors.size());
    }

    /**
     * Floating point colours are written as 8-bit colours and reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenFloatColors_writesEightBitAndReportsFloatColors() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setColorComponents(RGB);
        chunk.setFloatColorData(new float[]{1, 0, 0, 0, 1.5f, -1, Float.NaN, 0.5f, 0});
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(Set.of(GeometryFeature.FLOAT_COLORS), lost);
        final var colors = elements(document, MATERIALS, "color");
        assertEquals("#FF0000FF", colors.get(0).getAttribute("color"));
        assertEquals("#00FF00FF", colors.get(1).getAttribute("color"));
        assertEquals("#008000FF", colors.get(2).getAttribute("color"));
    }

    /**
     * Float colours with alpha are written with it.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenFloatColorsHaveAlpha_writesAlpha() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setColorComponents(RGBA);
        chunk.setFloatColorData(new float[]{1, 0, 0, 0.5f, 1, 0, 0, 0.5f, 1, 0, 0, 0.5f});
        fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals("#FF000080", elements(document, MATERIALS, "color").get(0).getAttribute("color"));
        assertEquals(1, elements(document, MATERIALS, "color").size());
    }

    /**
     * When there are 8-bit and floating point colours the 8-bit ones are written.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenBothKindsOfColors_writesEightBitColors() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setColorComponents(RGB);
        chunk.setColorData(new short[]{1, 2, 3, 1, 2, 3, 1, 2, 3});
        chunk.setFloatColorData(new float[]{1, 0, 0, 1, 0, 0, 1, 0, 0});
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(Set.of(GeometryFeature.FLOAT_COLORS), lost);
        assertEquals("#010203FF", elements(document, MATERIALS, "color").get(0).getAttribute("color"));
    }

    /**
     * A base material is written from the diffuse colour and the transparency, with the name of the material.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenDiffuseMaterial_writesBaseMaterial() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        final var material = new OBJMaterial("red & \"shiny\"");
        material.setDiffuseColor(FULL, LOW, (short) 0);
        material.setTransparency(HALF_TRANSPARENT);
        chunk.setMaterial(material);
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertTrue(lost.isEmpty());
        final var base = elements(document, CORE, "base").get(0);
        assertEquals("red & \"shiny\"", base.getAttribute("name"));
        assertEquals("#FF100080", base.getAttribute("displaycolor"));
        final var object = elements(document, CORE, "object").get(0);
        assertEquals(elements(document, CORE, "basematerials").get(0).getAttribute("id"),
                object.getAttribute("pid"));
        assertEquals("0", object.getAttribute("pindex"));
        assertFalse(elements(document, CORE, "triangle").get(0).hasAttribute("p1"));
    }

    /**
     * A 3DS material gives its name.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenThreeDSMaterial_usesItsName() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        final var material = new ThreeDSMaterial("steel");
        material.setDiffuseColor(LEVEL_ONE, LEVEL_TWO, LEVEL_THREE);
        chunk.setMaterial(material);
        fixture.writer.writeChunk(chunk);

        assertEquals("steel", elements(fixture.finish(), CORE, "base").get(0).getAttribute("name"));
    }

    /**
     * A material without a name gets a generated one, and an equal base material is written once.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenEqualMaterials_writesBaseMaterialOnce() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var first = triangle();
        first.setMaterial(diffuse(LEVEL_TEN, LEVEL_TWENTY, LEVEL_THIRTY));
        final var second = triangle();
        second.setMaterial(diffuse(LEVEL_TEN, LEVEL_TWENTY, LEVEL_THIRTY));
        final var third = triangle();
        third.setMaterial(diffuse(LEVEL_ELEVEN, LEVEL_TWENTY, LEVEL_THIRTY));
        fixture.writer.writeChunk(first);
        fixture.writer.writeChunk(second);
        fixture.writer.writeChunk(third);
        final var document = fixture.finish();

        final var bases = elements(document, CORE, "base");
        assertEquals(2, bases.size());
        assertEquals("Material 1", bases.get(0).getAttribute("name"));
        assertEquals("Material 2", bases.get(1).getAttribute("name"));
        final var objects = elements(document, CORE, "object");
        assertEquals(objects.get(0).getAttribute("pid"), objects.get(1).getAttribute("pid"));
        assertFalse(objects.get(0).getAttribute("pid").equals(objects.get(2).getAttribute("pid")));
    }

    /**
     * The base colour (linear) is used when there is no diffuse colour, with its alpha.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenBaseColor_writesItAsSrgb() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        final var material = new Material();
        material.setBaseColor(1.0f, 0.0f, 0.0f, HALF);
        chunk.setMaterial(material);
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(Set.of(GeometryFeature.PBR_MATERIALS), lost);
        assertEquals("#FF000080", elements(document, CORE, "base").get(0).getAttribute("displaycolor"));
    }

    /**
     * A material with only a name is written as a white base material.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenOnlyName_writesWhiteBaseMaterial() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setMaterial(new OBJMaterial("plain"));
        final var lost = fixture.writer.writeChunk(chunk);

        assertTrue(lost.isEmpty());
        final var base = elements(fixture.finish(), CORE, "base").get(0);
        assertEquals("plain", base.getAttribute("name"));
        assertEquals("#FFFFFFFF", base.getAttribute("displaycolor"));
    }

    /**
     * A material without any data for a base material writes no property.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenEmptyMaterial_writesNoProperty() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setMaterial(new Material());
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertTrue(lost.isEmpty());
        assertEquals(0, elements(document, CORE, "basematerials").size());
        assertFalse(elements(document, CORE, "object").get(0).hasAttribute("pid"));
    }

    /**
     * Phong data other than the diffuse colour and the transparency is lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenOtherPhongData_reportsMaterials() throws Exception {
        for (final var kind : new int[]{0, 1, 2, 3}) {
            final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
            final var chunk = triangle();
            final var material = diffuse(LEVEL_ONE, LEVEL_TWO, LEVEL_THREE);
            switch (kind) {
                case 0 -> material.setAmbientColor((short) 1, (short) 1, (short) 1);
                case 1 -> material.setSpecularColor((short) 1, (short) 1, (short) 1);
                case 2 -> material.setSpecularCoefficient(1.0f);
                default -> material.setIllumination(Illumination.HIGHLIGHT_ON);
            }
            chunk.setMaterial(material);

            assertEquals(Set.of(GeometryFeature.MATERIALS), fixture.writer.writeChunk(chunk));
        }
    }

    /**
     * When colours are written instead of the base material, the material and its name are lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenColorsAndMaterial_reportsMaterialsAndNames() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setColorData(new short[]{1, 2, 3, 1, 2, 3, 1, 2, 3});
        final var material = new OBJMaterial("named");
        material.setDiffuseColor(LEVEL_ONE, LEVEL_TWO, LEVEL_THREE);
        chunk.setMaterial(material);
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(Set.of(GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES), lost);
        assertEquals(0, elements(document, CORE, "basematerials").size());
        assertEquals(1, elements(document, MATERIALS, "colorgroup").size());
    }

    /**
     * A texture is written with its image, its tile styles and its coordinates, with scale and offset applied.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTexture_writesTextureAndCoordinates() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var chunk = textured(new Texture(IMAGE_A, ID_A));
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        chunk.getMaterial().getDiffuseTextureMap().setScaleU(TEXTURE_SCALE);
        chunk.getMaterial().getDiffuseTextureMap().setOffsetV(TEXTURE_OFFSET);
        chunk.getMaterial().getDiffuseTextureMap().setWrapModeU(TextureWrapMode.MIRRORED_REPEAT);
        chunk.getMaterial().getDiffuseTextureMap().setWrapModeV(TextureWrapMode.CLAMP_TO_EDGE);
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertTrue(lost.isEmpty());
        final var texture = elements(document, MATERIALS, "texture2d").get(0);
        assertEquals(PART_A, texture.getAttribute("path"));
        assertEquals("image/png", texture.getAttribute("contenttype"));
        assertEquals("mirror", texture.getAttribute("tilestyleu"));
        assertEquals("clamp", texture.getAttribute("tilestylev"));
        final var group = elements(document, MATERIALS, "texture2dgroup").get(0);
        assertEquals(texture.getAttribute("id"), group.getAttribute("texid"));
        final var coords = elements(document, MATERIALS, "tex2coord");
        assertEquals(RGB, coords.size());
        assertEquals(0.0f, Float.parseFloat(coords.get(0).getAttribute("u")));
        assertEquals(TEXTURE_OFFSET, Float.parseFloat(coords.get(0).getAttribute("v")));
        assertEquals(TEXTURE_SCALE, Float.parseFloat(coords.get(1).getAttribute("u")));
        assertEquals(1.0f + TEXTURE_OFFSET, Float.parseFloat(coords.get(2).getAttribute("v")));
        final var object = elements(document, CORE, "object").get(0);
        assertEquals(group.getAttribute("id"), object.getAttribute("pid"));
        assertEquals("0", elements(document, CORE, "triangle").get(0).getAttribute("p1"));
        assertEquals("2", elements(document, CORE, "triangle").get(0).getAttribute("p3"));
    }

    /**
     * Wrap modes of repeat are written as wrap.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenRepeat_writesWrap() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        fixture.writer.writeChunk(textured(new Texture(IMAGE_A, ID_A)));
        final var texture = elements(fixture.finish(), MATERIALS, "texture2d").get(0);

        assertEquals("wrap", texture.getAttribute("tilestyleu"));
        assertEquals("wrap", texture.getAttribute("tilestylev"));
    }

    /**
     * The texture of the second set uses the second coordinates, and the first set is lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTextureUsesSecondSet_writesSecondCoordinates() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var texture = new Texture(IMAGE_A, ID_A);
        texture.setTextureCoordinatesSet(1);
        final var chunk = textured(texture);
        chunk.setTextureCoordinatesData(new float[]{0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f});
        chunk.setSecondTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(Set.of(GeometryFeature.TEXTURE_COORDINATES), lost);
        assertEquals(RGB, elements(document, MATERIALS, "tex2coord").size());
    }

    /**
     * The second set is lost when the texture uses the first one.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSecondSetNotUsed_reportsIt() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var chunk = textured(new Texture(IMAGE_A, ID_A));
        chunk.setSecondTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});

        assertEquals(Set.of(GeometryFeature.SECOND_TEXTURE_COORDINATES), fixture.writer.writeChunk(chunk));
    }

    /**
     * Colours are lost, with their alpha, when a texture is written.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTextureAndColors_reportsColors() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var chunk = textured(new Texture(IMAGE_A, ID_A));
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{1, 2, 3, 4, 1, 2, 3, 4, 1, 2, 3, 4});
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(Set.of(GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA), lost);
        assertEquals(0, elements(document, MATERIALS, "colorgroup").size());
    }

    /**
     * The base colour map is written when there is no diffuse map.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenBaseColorMap_writesTexture() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var chunk = triangle();
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        final var material = new Material();
        material.setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));
        chunk.setMaterial(material);
        final var lost = fixture.writer.writeChunk(chunk);

        assertEquals(Set.of(GeometryFeature.PBR_MATERIALS), lost);
        assertEquals(1, elements(fixture.finish(), MATERIALS, "texture2d").size());
    }

    /**
     * The same diffuse and base colour image is written once and is not lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenDiffuseAndBaseColorShareImage_losesNothingMore() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var chunk = textured(new Texture(IMAGE_A, ID_A));
        chunk.getMaterial().setBaseColorTextureMap(new Texture(IMAGE_A, ID_A));
        chunk.getMaterial().setAlphaTextureMap(new Texture(IMAGE_A, ID_A));
        final var lost = fixture.writer.writeChunk(chunk);

        assertEquals(Set.of(GeometryFeature.PBR_MATERIALS), lost);
        assertEquals(1, elements(fixture.finish(), MATERIALS, "texture2d").size());
    }

    /**
     * Textures with the same image and tile styles are written once, and others are not shared.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSeveralTextures_writesEachOnceByContent() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        fixture.writer.registerImage(IMAGE_B, PART_B, ThreeMFFormat.CONTENT_TYPE_JPEG);
        fixture.writer.registerImage(IMAGE_B, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        fixture.writer.writeChunk(textured(new Texture(IMAGE_A, ID_A)));
        fixture.writer.writeChunk(textured(new Texture(IMAGE_A, ID_A)));
        fixture.writer.writeChunk(textured(new Texture(IMAGE_B, ID_B)));
        final var wrapped = new Texture(IMAGE_A, ID_A);
        wrapped.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        fixture.writer.writeChunk(textured(wrapped));
        final var document = fixture.finish();

        final var textures = elements(document, MATERIALS, "texture2d");
        assertEquals(RGB, textures.size());
        assertEquals(PART_B, textures.get(1).getAttribute("path"));
        assertEquals("image/jpeg", textures.get(1).getAttribute("contenttype"));
        assertEquals(RGBA, elements(document, MATERIALS, "texture2dgroup").size());
    }

    /**
     * An image that is not registered and a missing set of coordinates lose the texture, and the
     * chunk falls back to colours.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTextureCannotBeWritten_reportsTextures() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var notRegistered = textured(new Texture(IMAGE_B, ID_B));
        final var noCoordinates = triangle();
        noCoordinates.setMaterial(new Material());
        noCoordinates.getMaterial().setDiffuseTextureMap(new Texture(IMAGE_A, ID_A));
        final var secondSetMissing = textured(new Texture(IMAGE_A, ID_A));
        secondSetMissing.getMaterial().getDiffuseTextureMap().setTextureCoordinatesSet(1);

        for (final var chunk : List.of(notRegistered, noCoordinates, secondSetMissing)) {
            assertTrue(fixture.writer.writeChunk(chunk).contains(GeometryFeature.TEXTURES));
        }
        assertEquals(0, elements(fixture.finish(), MATERIALS, "texture2d").size());
    }

    /**
     * Maps that are not written are lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenOtherMaps_reportsTextures() throws Exception {
        for (var kind = 0; kind < MAP_KINDS; kind++) {
            final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
            final var chunk = triangle();
            final var material = new Material();
            final var other = new Texture(IMAGE_B, ID_B);
            switch (kind) {
                case 0 -> material.setAmbientTextureMap(other);
                case 1 -> material.setSpecularTextureMap(other);
                case 2 -> material.setBumpTextureMap(other);
                case RGB -> material.setAlphaTextureMap(other);
                case RGBA -> material.setMetallicTextureMap(other);
                case RGBA + 1 -> material.setRoughnessTextureMap(other);
                case RGBA + 2 -> material.setEmissiveTextureMap(other);
                default -> material.setNormalTextureMap(other);
            }
            chunk.setMaterial(material);

            assertTrue(fixture.writer.writeChunk(chunk).contains(GeometryFeature.TEXTURES));
        }
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setMaterial(new Material());
        chunk.getMaterial().setOcclusionTextureMap(new Texture(IMAGE_B, ID_B));
        assertTrue(fixture.writer.writeChunk(chunk).contains(GeometryFeature.TEXTURES));
    }

    /**
     * Texture coordinates that are not finite are written as zero and reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTextureCoordinateIsNotFinite_writesZeroAndReports() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var chunk = textured(new Texture(IMAGE_A, ID_A));
        chunk.setTextureCoordinatesData(new float[]{Float.NaN, 0, 1, Float.POSITIVE_INFINITY, 0, 1});
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(Set.of(GeometryFeature.TEXTURE_COORDINATES), lost);
        assertEquals("0.0", elements(document, MATERIALS, "tex2coord").get(0).getAttribute("u"));
    }

    /**
     * The second coordinates that are not finite are reported as the second set.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSecondCoordinateIsNotFinite_reportsSecondSet() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var texture = new Texture(IMAGE_A, ID_A);
        texture.setTextureCoordinatesSet(1);
        final var chunk = textured(texture);
        chunk.setTextureCoordinatesData(null);
        chunk.setSecondTextureCoordinatesData(new float[]{Float.NaN, 0, 1, 0, 0, 1});

        assertEquals(Set.of(GeometryFeature.SECOND_TEXTURE_COORDINATES), fixture.writer.writeChunk(chunk));
    }

    /**
     * Normals, extra attributes and PBR materials are always lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNormalsAndExtras_reportsThem() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.addVertexAttribute(new VertexAttribute("extra", 1, new float[]{1, 2, 3}));
        final var material = new Material();
        material.setMetallicFactor(1.0f);
        chunk.setMaterial(material);
        final var lost = fixture.writer.writeChunk(chunk);

        assertEquals(EnumSet.of(GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES,
                GeometryFeature.PBR_MATERIALS), lost);
    }

    /**
     * Texture sampling and names are never lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSamplingAndName_losesNothing() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        final var texture = new Texture(IMAGE_A, ID_A);
        texture.setScaleV(TEXTURE_SCALE);
        texture.setTextureCoordinatesSet(1);
        final var chunk = textured(texture);
        chunk.setTextureCoordinatesData(null);
        chunk.setSecondTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        chunk.setName("named");

        assertTrue(fixture.writer.writeChunk(chunk).isEmpty());
    }

    /**
     * An affine transform with positive determinant is kept in the item of a single chunk.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenAffineTransform_keepsItInTheItem() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setTransform(transformation(2.0, SCALE_Y, SCALE_Z, TRANSLATION_X, TRANSLATION_Y, 1.0));
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertTrue(lost.isEmpty());
        final var values = values(elements(document, CORE, "item").get(0).getAttribute("transform"));
        assertArrayEquals(new double[]{2, 0, 0, 0, SCALE_Y, 0, 0, 0, SCALE_Z, TRANSLATION_X, TRANSLATION_Y, 1},
                values, ERROR);
        assertEquals("0.0", elements(document, CORE, "vertex").get(0).getAttribute("x"));
        assertEquals("1.0", elements(document, CORE, "vertex").get(1).getAttribute("x"));
    }

    /**
     * A rotation is written in rows with the translation last.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenRotation_writesRowVectors() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var matrix = Matrix.identity(MATRIX, MATRIX);
        matrix.setElementAt(0, 0, 0.0);
        matrix.setElementAt(0, 1, -1.0);
        matrix.setElementAt(1, 0, 1.0);
        matrix.setElementAt(1, 1, 0.0);
        matrix.setElementAt(0, MATRIX - 1, TRANSLATION_X);
        final var chunk = triangle();
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        fixture.writer.writeChunk(chunk);
        final var values = values(elements(fixture.finish(), CORE, "item").get(0).getAttribute("transform"));

        assertArrayEquals(new double[]{0, 1, 0, -1, 0, 0, 0, 0, 1, TRANSLATION_X, 0, 0}, values, ERROR);
    }

    /**
     * The identity is omitted.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenIdentityTransform_omitsIt() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setTransform(new ProjectiveTransformation3D());
        fixture.writer.writeChunk(chunk);

        assertFalse(elements(fixture.finish(), CORE, "item").get(0).hasAttribute("transform"));
    }

    /**
     * A matrix that is not normalised is divided by its last element.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenMatrixScaleIsNotOne_normalisesIt() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var matrix = Matrix.identity(MATRIX, MATRIX).multiplyByScalarAndReturnNew(2.0);
        final var chunk = triangle();
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        fixture.writer.writeChunk(chunk);

        assertFalse(elements(fixture.finish(), CORE, "item").get(0).hasAttribute("transform"));
    }

    /**
     * Transforms of several chunks are kept in their components.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSeveralChunksWithTransforms_keepsThemInComponents() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var first = triangle();
        first.setTransform(transformation(1.0, 1.0, 1.0, TRANSLATION_X, 0.0, 0.0));
        final var second = triangle();
        fixture.writer.writeChunk(first);
        fixture.writer.writeChunk(second);
        final var document = fixture.finish();

        final var components = elements(document, CORE, "component");
        assertArrayEquals(new double[]{1, 0, 0, 0, 1, 0, 0, 0, 1, TRANSLATION_X, 0, 0},
                values(components.get(0).getAttribute("transform")), ERROR);
        assertFalse(components.get(1).hasAttribute("transform"));
        assertFalse(elements(document, CORE, "item").get(0).hasAttribute("transform"));
    }

    /**
     * A reflection is applied to the coordinates, flipping the winding of the triangles.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenReflection_appliesItToCoordinates() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setTransform(transformation(-1.0, 1.0, 1.0, 0.0, 0.0, 0.0));
        final var lost = fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertTrue(lost.isEmpty());
        assertFalse(elements(document, CORE, "item").get(0).hasAttribute("transform"));
        assertEquals("-1.0", elements(document, CORE, "vertex").get(1).getAttribute("x"));
        final var triangle = elements(document, CORE, "triangle").get(0);
        assertEquals("0", triangle.getAttribute("v1"));
        assertEquals("2", triangle.getAttribute("v2"));
        assertEquals("1", triangle.getAttribute("v3"));
    }

    /**
     * A projective transform is applied to the coordinates.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenPerspectiveTransform_appliesItToCoordinates() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var matrix = Matrix.identity(MATRIX, MATRIX);
        matrix.setElementAt(MATRIX - 1, 0, 1.0);
        final var chunk = triangle();
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertFalse(elements(document, CORE, "item").get(0).hasAttribute("transform"));
        assertEquals("0.5", elements(document, CORE, "vertex").get(1).getAttribute("x"));
    }

    /**
     * A transform with a matrix whose last element is zero, or that is not finite, is applied or fails, never kept.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenDegenerateTransform_appliesItAndDropsCollapsedTriangles() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setTransform(transformation(0.0, 1.0, 1.0, 0.0, 0.0, 0.0));
        final var lost = fixture.writer.writeChunk(chunk);

        assertTrue(lost.isEmpty());
        assertEquals(0, elements(fixture.finish(), CORE, "object").size());
    }

    /**
     * A transform whose elements are not finite is applied, giving coordinates that are not finite.
     */
    @Test
    void writeChunk_whenTransformIsNotFinite_throwsGeometryDataException() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var matrix = Matrix.identity(MATRIX, MATRIX);
        matrix.setElementAt(0, 0, Double.POSITIVE_INFINITY);
        final var chunk = triangle();
        chunk.setTransform(new ProjectiveTransformation3D(matrix));

        assertThrows(GeometryDataException.class, () -> fixture.writer.writeChunk(chunk));
    }

    /**
     * A transform with a last element of zero is applied.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenLastElementIsZero_appliesTransform() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var matrix = Matrix.identity(MATRIX, MATRIX);
        matrix.setElementAt(MATRIX - 1, MATRIX - 1, 0.0);
        matrix.setElementAt(MATRIX - 1, 2, 1.0);
        final var chunk = triangle();
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        try {
            fixture.writer.writeChunk(chunk);
        } catch (final GeometryDataException e) {
            assertTrue(e.getMessage().contains("not finite"));
        }
        assertFalse(fixture.output.toString("UTF-8").contains("transform="));
    }

    /**
     * Names with quotes, ampersands, brackets, control characters, line breaks and emoji are escaped, and what XML
     * forbids is replaced.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNameHasSpecialCharacters_escapesIt() throws Exception {
        final var name = "a\"b'c&d<e>f\tg\nh\ri\u0001j\u0000k\ufffel\uffffm\ud83d\ude00n\ud800o\udc00p\u00e9\u20ac";
        final var expected = "a\"b'c&d<e>f\tg\nh\ri\ufffdj\ufffdk\ufffdl\ufffdm\ud83d\ude00n\ufffdo\ufffdp\u00e9\u20ac";
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setName(name);
        fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals(expected, elements(document, CORE, "object").get(0).getAttribute("name"));
    }

    /**
     * Names of every length of UTF-8 sequence are written.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNameHasMultibyteCharacters_writesUtf8() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = triangle();
        chunk.setName("\u007f\u0080\u07ff\u0800\u2603\ud800\udc00\udbff\udfff");
        fixture.writer.writeChunk(chunk);
        final var document = fixture.finish();

        assertEquals("\u007f\u0080\u07ff\u0800\u2603\ud800\udc00\udbff\udfff",
                elements(document, CORE, "object").get(0).getAttribute("name"));
    }

    /**
     * Numbers with several digits, and negative ones, are written.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenCoordinatesAreLargeAndNegative_writesThem() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{NEGATIVE, LARGE, SMALL, 0, 0, 0, 1, 1, 1});
        fixture.writer.writeChunk(withTriangle(chunk));
        final var vertex = elements(fixture.finish(), CORE, "vertex").get(0);

        assertEquals(NEGATIVE, Float.parseFloat(vertex.getAttribute("x")));
        assertEquals(LARGE, Float.parseFloat(vertex.getAttribute("y")));
        assertEquals(SMALL, Float.parseFloat(vertex.getAttribute("z")));
    }

    /**
     * Writing a registered image twice keeps the first.
     *
     * @throws Exception never happens.
     */
    @Test
    void registerImage_whenRegisteredTwice_keepsTheFirst() throws Exception {
        final var fixture = new Fixture(ThreeMFUnit.MILLIMETER);
        fixture.writer.registerImage(IMAGE_A, PART_A, ThreeMFFormat.CONTENT_TYPE_PNG);
        fixture.writer.registerImage(IMAGE_A, PART_B, ThreeMFFormat.CONTENT_TYPE_JPEG);
        fixture.writer.writeChunk(textured(new Texture(IMAGE_A, ID_A)));

        assertEquals(PART_A, elements(fixture.finish(), MATERIALS, "texture2d").get(0).getAttribute("path"));
    }

    /**
     * Gets the elements of a namespace and local name.
     *
     * @param document document.
     * @param ns       namespace.
     * @param name     local name.
     * @return elements in document order.
     */
    private static List<Element> elements(final Document document, final String ns, final String name) {
        final var nodes = document.getElementsByTagNameNS(ns, name);
        final var result = new ArrayList<Element>();
        for (var i = 0; i < nodes.getLength(); i++) {
            result.add((Element) nodes.item(i));
        }
        return result;
    }

    /**
     * Parses the values of a transform.
     *
     * @param text value of the attribute.
     * @return values.
     */
    private static double[] values(final String text) {
        assertFalse(text.isEmpty());
        final var tokens = text.split(" ");
        final var result = new double[tokens.length];
        for (var i = 0; i < tokens.length; i++) {
            result[i] = Double.parseDouble(tokens[i]);
        }
        assertEquals(ThreeMFFormat.TRANSFORM_VALUES, result.length);
        return result;
    }

    /**
     * Creates the numbers 0 to n - 1.
     *
     * @param count number of values.
     * @return values.
     */
    private static int[] consecutive(final int count) {
        final var result = new int[count];
        for (var i = 0; i < count; i++) {
            result[i] = i;
        }
        return result;
    }

    /**
     * Creates a chunk with a single triangle.
     *
     * @return a new chunk.
     */
    private static DataChunk triangle() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(TRIANGLE.clone());
        chunk.setIndicesData(new int[]{0, 1, 2});
        return chunk;
    }

    /**
     * Gives indices to a chunk of three vertices.
     *
     * @param chunk chunk with coordinates.
     * @return the same chunk.
     */
    private static DataChunk withTriangle(final DataChunk chunk) {
        chunk.setIndicesData(new int[]{0, 1, 2});
        return chunk;
    }

    /**
     * Creates a chunk with a quad of two triangles.
     *
     * @return a new chunk.
     */
    private static DataChunk quad() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(QUAD.clone());
        chunk.setIndicesData(QUAD_INDICES.clone());
        return chunk;
    }

    /**
     * Creates a material with a diffuse colour.
     *
     * @param red   red.
     * @param green green.
     * @param blue  blue.
     * @return a new material.
     */
    private static Material diffuse(final short red, final short green, final short blue) {
        final var material = new Material();
        material.setDiffuseColor(red, green, blue);
        return material;
    }

    /**
     * Creates a triangle with texture coordinates and a diffuse map.
     *
     * @param texture diffuse map.
     * @return a new chunk.
     */
    private static DataChunk textured(final Texture texture) {
        final var chunk = triangle();
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        final var material = new Material();
        material.setDiffuseTextureMap(texture);
        chunk.setMaterial(material);
        return chunk;
    }

    /**
     * Creates a transformation that scales and translates.
     *
     * @param sx scale along X.
     * @param sy scale along Y.
     * @param sz scale along Z.
     * @param tx translation along X.
     * @param ty translation along Y.
     * @param tz translation along Z.
     * @return the transformation.
     * @throws Exception never happens.
     */
    private static ProjectiveTransformation3D transformation(final double sx, final double sy, final double sz,
                                                             final double tx, final double ty, final double tz)
            throws Exception {
        final var matrix = Matrix.identity(MATRIX, MATRIX);
        matrix.setElementAt(0, 0, sx);
        matrix.setElementAt(1, 1, sy);
        matrix.setElementAt(2, 2, sz);
        matrix.setElementAt(0, MATRIX - 1, tx);
        matrix.setElementAt(1, MATRIX - 1, ty);
        matrix.setElementAt(2, MATRIX - 1, tz);
        return new ProjectiveTransformation3D(matrix);
    }

    /**
     * Writer under test with its output.
     */
    private static final class Fixture {

        /**
         * Output of the writer.
         */
        private final ByteArrayOutputStream output = new ByteArrayOutputStream();

        /**
         * Writer under test, already begun.
         */
        private final ThreeMFChunkWriter writer = new ThreeMFChunkWriter(output);

        /**
         * Constructor, which begins the document.
         *
         * @param unit unit of the model.
         */
        Fixture(final ThreeMFUnit unit) {
            try {
                writer.begin(unit);
            } catch (final java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        }

        /**
         * Ends the document and parses it with a namespace-aware parser.
         *
         * @return the document.
         * @throws Exception if the document is not well formed.
         */
        Document finish() throws Exception {
            writer.end();
            final var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            return factory.newDocumentBuilder().parse(new ByteArrayInputStream(output.toByteArray()));
        }
    }
}
