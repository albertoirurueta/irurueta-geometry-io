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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.MeshData;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.ObjectKey;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ThreeMFChunkBuilder}.
 */
class ThreeMFChunkBuilderTest {

    /**
     * Seed of the random numbers.
     */
    private static final long SEED = 20260101L;

    /**
     * Name of the root part.
     */
    private static final String ROOT_PART = ThreeMFFormat.ENTRY_MODEL;

    /**
     * Name of the part with the image.
     */
    private static final String IMAGE_PART = "3D/Textures/a.png";

    /**
     * Content of the image, which is not decoded.
     */
    private static final byte[] IMAGE_CONTENT = {1, 2, 3};

    /**
     * Default limit of vertices of a chunk.
     */
    private static final int MAX_VERTICES = 65535;

    /**
     * Smallest limit of vertices of a chunk.
     */
    private static final int MIN_VERTICES = 3;

    /**
     * Limit of vertices of a chunk that splits meshes with many triangles.
     */
    private static final int SMALL_LIMIT = 100;

    /**
     * Number of vertices of the random meshes, which is far over the size of a window.
     */
    private static final int RANDOM_VERTICES = 40000;

    /**
     * Number of triangles of the random meshes.
     */
    private static final int RANDOM_TRIANGLES = 2000;

    /**
     * Number of colors of the random meshes.
     */
    private static final int RANDOM_COLORS = 5;

    /**
     * Number of materials of the interleaved mesh.
     */
    private static final int MATERIALS = 4;

    /**
     * Number of triangles of each material of the interleaved mesh.
     */
    private static final int TRIANGLES_PER_MATERIAL = 3;

    /**
     * Number of vertices of the triangles that do not share any.
     */
    private static final int DISTINCT_VERTICES = 9;

    /**
     * Number of values of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Maximum value of a color component.
     */
    private static final int OPAQUE = 255;

    /**
     * Transparency of a color with alpha 128.
     */
    private static final int HALF_TRANSPARENCY = 50;

    /**
     * Number of components of a color with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Maximum Z coordinate of the test mesh.
     */
    private static final float MAX_Z = 3.0f;

    /**
     * Period of the Y coordinate of the random meshes.
     */
    private static final int Y_PERIOD = 7;

    /**
     * Period of the Z coordinate of the random meshes.
     */
    private static final int Z_PERIOD = 11;

    /**
     * Four vertices.
     */
    private static final String VERTICES = "<vertices><vertex x=\"0\" y=\"0\" z=\"0\"/>"
            + "<vertex x=\"1\" y=\"0\" z=\"0\"/><vertex x=\"0\" y=\"2\" z=\"0\"/>"
            + "<vertex x=\"0\" y=\"0\" z=\"3\"/></vertices>";

    /**
     * Resources with two base materials (the second one transparent), two colors, an image and two coordinates.
     */
    private static final String RESOURCES = "<basematerials id=\"1\"><base name=\"a\" displaycolor=\"#FF0000\"/>"
            + "<base name=\"b\" displaycolor=\"#00FF0080\"/></basematerials>"
            + "<m:colorgroup id=\"2\"><m:color color=\"#102030\"/><m:color color=\"#40506070\"/></m:colorgroup>"
            + "<m:texture2d id=\"3\" path=\"/3D/Textures/a.png\" contenttype=\"image/png\" tilestyleu=\"mirror\"/>"
            + "<m:texture2dgroup id=\"4\" texid=\"3\"><m:tex2coord u=\"0.25\" v=\"0.5\"/>"
            + "<m:tex2coord u=\"1\" v=\"0\"/></m:texture2dgroup>"
            + "<m:multiproperties id=\"5\" pids=\"1 2 4\"><m:multi pindices=\"1 1 1\"/><m:multi pindices=\"0 0 0\"/>"
            + "</m:multiproperties>";

    /**
     * Temporary folder.
     */
    @TempDir
    private File tempDir;

    /**
     * Checks that a limit that cannot hold a triangle is rejected.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void constructor_whenLimitCannotHoldATriangle_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var xml = model(RESOURCES + object(10, "", triangle(0, 1, 2, "")));
        final var staged = read(xml);
        try (staged) {
            final var instance = staged.getScene().iterator().next();
            final var resources = new ThreeMFChunkBuilder.Resources();
            assertThrows(GeometryDataException.class, () -> new ThreeMFChunkBuilder(staged, instance.object(),
                    instance.mesh(), MIN_VERTICES - 1, resources));
        }
    }

    /**
     * Checks a mesh without properties: positions, indices, bounding box, name and no material.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenNoProperties_buildsChunkWithBoundingBox() throws IOException, GeometryDataException {
        final var xml = model(RESOURCES + object(10, "name=\"cube\"", triangle(0, 1, 2, "") + triangle(0, 1, 3, "")));

        final var chunks = chunks(xml, MAX_VERTICES);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals("cube", chunk.getName());
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 2, 0, 0, 0, 3}, chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(new int[]{0, 1, 2, 0, 1, 3}, chunk.getIndicesData());
        assertNull(chunk.getMaterial());
        assertNull(chunk.getColorData());
        assertNull(chunk.getTextureCoordinatesData());
        assertEquals(0.0f, chunk.getMinX(), 0.0f);
        assertEquals(1.0f, chunk.getMaxX(), 0.0f);
        assertEquals(2.0f, chunk.getMaxY(), 0.0f);
        assertEquals(MAX_Z, chunk.getMaxZ(), 0.0f);
        assertEquals(0.0f, chunk.getMinZ(), 0.0f);
    }

    /**
     * Checks that a limit of three vertices makes a chunk for each triangle that shares no vertex.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenLimitIsThreeVertices_buildsOneChunkForEachTriangle() throws IOException, GeometryDataException {
        final var xml = model(RESOURCES + object(10, "", triangle(0, 1, 2, "") + triangle(0, 1, 3, "")
                + triangle(1, 2, 3, "")));

        final var chunks = chunks(xml, MIN_VERTICES);

        assertEquals(XYZ, chunks.size());
        for (final var chunk : chunks) {
            assertEquals(XYZ * XYZ, chunk.getVerticesCoordinatesData().length);
            assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
        }
        assertArrayEquals(new float[]{1, 0, 0, 0, 2, 0, 0, 0, 3}, chunks.get(2).getVerticesCoordinatesData(), 0.0f);
        assertEquals(1.0f, chunks.get(2).getMaxX(), 0.0f);
    }

    /**
     * Checks that triangles that share vertices stay together while their new vertices fit.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenLimitIsFourVertices_joinsTrianglesThatShareVertices() throws IOException, GeometryDataException {
        final var xml = model(RESOURCES + object(10, "", triangle(0, 1, 2, "") + triangle(0, 1, 3, "")
                + triangle(1, 2, 3, "")));

        final var chunks = chunks(xml, MIN_VERTICES + 1);

        assertEquals(1, chunks.size());
        assertArrayEquals(new int[]{0, 1, 2, 0, 1, 3, 1, 2, 3}, chunks.getFirst().getIndicesData());
    }

    /**
     * Checks the diffuse color and the transparency of base materials, and that chunks of a material share it.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenBaseMaterials_setsDiffuseColorAndTransparencyAndSharesMaterial()
            throws IOException, GeometryDataException {
        final var xml = model(RESOURCES + object(10, "pid=\"1\" pindex=\"0\"", triangle(0, 1, 2, "")
                + triangle(0, 1, 3, "pid=\"1\" p1=\"1\"") + triangle(1, 2, 3, "") + triangle(1, 3, 2, "")));

        final var chunks = chunks(xml, MIN_VERTICES);

        assertEquals(XYZ, chunks.size());
        final var red = chunks.get(0).getMaterial();
        assertEquals(OPAQUE, red.getDiffuseRedColor());
        assertEquals(0, red.getDiffuseGreenColor());
        assertEquals(0, red.getDiffuseBlueColor());
        assertFalse(red.isTransparencyAvailable());
        assertSame(red, chunks.get(1).getMaterial());
        final var green = chunks.get(2).getMaterial();
        assertEquals(OPAQUE, green.getDiffuseGreenColor());
        assertEquals(HALF_TRANSPARENCY, green.getTransparency());
        assertNull(red.getDiffuseTextureMap());
        assertNull(chunks.get(0).getColorData());
    }

    /**
     * Checks that a position with several colors becomes several vertices, and that colors have 3 components when
     * all are opaque.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenVertexHasSeveralOpaqueColors_splitsVertexAndKeepsThreeComponents()
            throws IOException, GeometryDataException {
        final var xml = model("<resources><m:colorgroup id=\"2\"><m:color color=\"#102030\"/>"
                + "<m:color color=\"#405060\"/></m:colorgroup>" + object(10, "pid=\"2\"",
                triangle(0, 1, 2, "p1=\"0\" p2=\"0\" p3=\"0\"") + triangle(0, 1, 3, "p1=\"1\" p2=\"0\" p3=\"0\""))
                + "</resources>");

        final var chunks = chunks(xml, MAX_VERTICES);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 3}, chunk.getVerticesCoordinatesData(),
                0.0f);
        assertArrayEquals(new int[]{0, 1, 2, 3, 1, 4}, chunk.getIndicesData());
        assertEquals(XYZ, chunk.getColorComponents());
        assertArrayEquals(new short[]{0x10, 0x20, 0x30, 0x10, 0x20, 0x30, 0x10, 0x20, 0x30, 0x40, 0x50, 0x60,
                0x10, 0x20, 0x30}, chunk.getColorData());
        assertNull(chunk.getMaterial());
    }

    /**
     * Checks that colors with a translucent one have 4 components.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenAnyColorIsTranslucent_buildsFourComponents() throws IOException, GeometryDataException {
        final var xml = model(RESOURCES + object(10, "pid=\"2\"", triangle(0, 1, 2, "p1=\"0\" p2=\"1\" p3=\"0\"")));

        final var chunks = chunks(xml, MAX_VERTICES);

        final var chunk = chunks.getFirst();
        assertEquals(RGBA, chunk.getColorComponents());
        assertArrayEquals(new short[]{0x10, 0x20, 0x30, 0xFF, 0x40, 0x50, 0x60, 0x70, 0x10, 0x20, 0x30, 0xFF},
                chunk.getColorData());
    }

    /**
     * Checks the coordinates, the diffuse map and the wrap modes of a texture.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenTexture_setsCoordinatesAndDiffuseMapWithWrapModes() throws IOException, GeometryDataException {
        final var xml = model(RESOURCES + object(10, "pid=\"4\"", triangle(0, 1, 2, "p1=\"0\" p2=\"1\" p3=\"0\"")
                + triangle(0, 1, 3, "p1=\"1\"")));

        final var chunks = chunks(xml, MIN_VERTICES);

        assertEquals(2, chunks.size());
        assertArrayEquals(new float[]{0.25f, 0.5f, 1, 0, 0.25f, 0.5f}, chunks.get(0).getTextureCoordinatesData(),
                0.0f);
        assertArrayEquals(new float[]{1, 0, 1, 0, 1, 0}, chunks.get(1).getTextureCoordinatesData(), 0.0f);
        final var material = chunks.get(0).getMaterial();
        assertSame(material, chunks.get(1).getMaterial());
        final var texture = material.getDiffuseTextureMap();
        assertEquals(IMAGE_PART, texture.getFileName());
        assertEquals(TextureWrapMode.MIRRORED_REPEAT, texture.getWrapModeU());
        assertEquals(TextureWrapMode.REPEAT, texture.getWrapModeV());
        assertFalse(material.isDiffuseColorAvailable());
        assertNull(chunks.get(0).getColorData());
    }

    /**
     * Checks that wrap, mirror, clamp and none map to the wrap modes.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenTileStylesVary_mapsWrapModes() throws IOException, GeometryDataException {
        final var xml = model("<m:texture2d id=\"3\" path=\"/3D/Textures/a.png\" contenttype=\"image/png\" "
                + "tilestyleu=\"wrap\" tilestylev=\"none\"/><m:texture2dgroup id=\"4\" texid=\"3\">"
                + "<m:tex2coord u=\"0\" v=\"0\"/></m:texture2dgroup>" + object(10, "pid=\"4\" pindex=\"0\"",
                triangle(0, 1, 2, "")));

        final var texture = chunks(xml, MAX_VERTICES).getFirst().getMaterial().getDiffuseTextureMap();

        assertEquals(TextureWrapMode.REPEAT, texture.getWrapModeU());
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, texture.getWrapModeV());
    }

    /**
     * Checks that multiproperties give the base material, the texture and the colors.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenMultiProperties_setsMaterialTextureAndColors() throws IOException, GeometryDataException {
        final var xml = model(RESOURCES + object(10, "pid=\"5\"", triangle(0, 1, 2, "p1=\"0\" p2=\"1\" p3=\"0\"")));

        final var chunks = chunks(xml, MAX_VERTICES);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(OPAQUE, chunk.getMaterial().getDiffuseGreenColor());
        assertEquals(HALF_TRANSPARENCY, chunk.getMaterial().getTransparency());
        assertNotNull(chunk.getMaterial().getDiffuseTextureMap());
        assertEquals(RGBA, chunk.getColorComponents());
        assertArrayEquals(new short[]{0x40, 0x50, 0x60, 0x70, 0x10, 0x20, 0x30, 0xFF, 0x40, 0x50, 0x60, 0x70},
                chunk.getColorData());
        assertArrayEquals(new float[]{1, 0, 0.25f, 0.5f, 1, 0}, chunk.getTextureCoordinatesData(), 0.0f);
    }

    /**
     * Checks that multiproperties that only have a base material give a material and nothing per vertex.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenMultiPropertiesOnlyHaveBaseMaterial_buildsMaterialWithoutVertexData()
            throws IOException, GeometryDataException {
        final var xml = model("<basematerials id=\"1\"><base name=\"a\" displaycolor=\"#0000FF\"/></basematerials>"
                + "<m:colorgroup id=\"2\"><m:color color=\"#000000\"/></m:colorgroup>"
                + "<m:multiproperties id=\"5\" pids=\"1\"><m:multi pindices=\"0\"/></m:multiproperties>"
                + object(10, "pid=\"5\" pindex=\"0\"", triangle(0, 1, 2, "")));

        final var chunk = chunks(xml, MAX_VERTICES).getFirst();

        assertEquals(OPAQUE, chunk.getMaterial().getDiffuseBlueColor());
        assertNull(chunk.getColorData());
        assertNull(chunk.getTextureCoordinatesData());
        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
    }

    /**
     * Checks that multiproperties with a texture and colors, but no base material, give both per vertex.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenMultiPropertiesHaveTextureAndColorOnly_buildsBothWithoutDiffuseColor()
            throws IOException, GeometryDataException {
        final var xml = model("<m:colorgroup id=\"2\"><m:color color=\"#102030\"/></m:colorgroup>"
                + "<m:texture2d id=\"3\" path=\"/3D/Textures/a.png\" contenttype=\"image/png\"/>"
                + "<m:texture2dgroup id=\"4\" texid=\"3\"><m:tex2coord u=\"1\" v=\"1\"/></m:texture2dgroup>"
                + "<m:multiproperties id=\"5\" pids=\"4 2\"><m:multi pindices=\"0 0\"/></m:multiproperties>"
                + object(10, "pid=\"5\" pindex=\"0\"", triangle(0, 1, 2, "")));

        final var chunk = chunks(xml, MAX_VERTICES).getFirst();

        assertArrayEquals(new short[]{0x10, 0x20, 0x30, 0x10, 0x20, 0x30, 0x10, 0x20, 0x30}, chunk.getColorData());
        assertArrayEquals(new float[]{1, 1, 1, 1, 1, 1}, chunk.getTextureCoordinatesData(), 0.0f);
        assertFalse(chunk.getMaterial().isDiffuseColorAvailable());
    }

    /**
     * Checks that interleaved materials give chunks of one material each.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenMaterialsAreInterleaved_buildsChunksOfOneMaterial() throws IOException, GeometryDataException {
        final var bases = new StringBuilder("<basematerials id=\"1\">");
        for (var m = 0; m < MATERIALS; m++) {
            bases.append("<base name=\"m").append(m).append("\" displaycolor=\"#0000").append("%02X".formatted(m))
                    .append("\"/>");
        }
        bases.append("</basematerials>");
        final var triangles = new StringBuilder();
        for (var t = 0; t < TRIANGLES_PER_MATERIAL; t++) {
            for (var m = 0; m < MATERIALS; m++) {
                triangles.append(triangle(0, 1, 2, "pid=\"1\" p1=\"" + m + "\""));
            }
        }

        final var chunks = chunks(model(bases + object(10, "", triangles.toString())), MAX_VERTICES);

        assertEquals(MATERIALS, chunks.size());
        for (var m = 0; m < MATERIALS; m++) {
            assertEquals(m, chunks.get(m).getMaterial().getDiffuseBlueColor());
            assertEquals(TRIANGLES_PER_MATERIAL * XYZ, chunks.get(m).getIndicesData().length);
            assertEquals(XYZ, chunks.get(m).getVerticesCoordinatesData().length / XYZ);
        }
    }

    /**
     * Checks that the same material is shared by chunks of different meshes that use the same resources.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenResourcesAreShared_sharesMaterialBetweenMeshes() throws IOException, GeometryDataException {
        final var xml = model(RESOURCES + object(10, "pid=\"4\" pindex=\"0\"", triangle(0, 1, 2, ""))
                + object(11, "pid=\"4\" pindex=\"1\"", triangle(0, 1, 3, "")));

        try (var staged = read(xml)) {
            final var resources = new ThreeMFChunkBuilder.Resources();
            final var materials = new ArrayList<Material>();
            for (final var instance : staged.getScene()) {
                final var builder = new ThreeMFChunkBuilder(staged, instance.object(), instance.mesh(),
                        MAX_VERTICES, resources);
                assertTrue(builder.hasNext());
                materials.add(builder.next().getMaterial());
                assertFalse(builder.hasNext());
            }
            assertEquals(2, materials.size());
            assertSame(materials.get(0), materials.get(1));
        }
    }

    /**
     * Checks that asking for a chunk when there are none is rejected, and that a mesh without triangles has none.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenNoMoreChunks_throwsNoSuchElementException() throws IOException, GeometryDataException {
        final var xml = model(object(10, "", triangle(0, 1, 2, "")));

        try (var staged = read(xml)) {
            final var instance = staged.getScene().iterator().next();
            final var builder = new ThreeMFChunkBuilder(staged, instance.object(), instance.mesh(), MAX_VERTICES,
                    new ThreeMFChunkBuilder.Resources());
            builder.next();
            assertFalse(builder.hasNext());
            assertThrows(NoSuchElementException.class, builder::next);

            final var empty = new ThreeMFChunkBuilder(staged, new ObjectKey(ROOT_PART, 99), instance.mesh(),
                    MAX_VERTICES, new ThreeMFChunkBuilder.Resources());
            assertFalse(empty.hasNext());
        }
    }

    /**
     * Checks that a triangle that refers to a vertex outside the mesh is rejected.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenVertexIsOutOfRange_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var xml = model(object(10, "", triangle(0, 1, 2, "")));

        try (var staged = read(xml)) {
            final var instance = staged.getScene().iterator().next();
            final var mesh = instance.mesh();
            final var shorter = new MeshData(mesh.name(), 2, mesh.vertexPosition(), mesh.triangleCount(),
                    mesh.trianglePosition(), mesh.pid(), mesh.pindex());
            final var builder = new ThreeMFChunkBuilder(staged, instance.object(), shorter, MAX_VERTICES,
                    new ThreeMFChunkBuilder.Resources());
            assertThrows(GeometryDataException.class, builder::next);
        }
    }

    /**
     * Checks that faces in random order, with vertices far from each other, give the same triangles as the same
     * faces in order, in chunks over the limit, whatever the limit is.
     *
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    @Test
    void next_whenFacesAreInRandomOrder_buildsSameTrianglesAsFacesInOrder() throws IOException, GeometryDataException {
        final var random = new Random(SEED);
        final var faces = new ArrayList<int[]>();
        for (var t = 0; t < RANDOM_TRIANGLES; t++) {
            final var a = random.nextInt(RANDOM_VERTICES);
            final var b = (a + 1 + random.nextInt(RANDOM_VERTICES - 1)) % RANDOM_VERTICES;
            var c = random.nextInt(RANDOM_VERTICES);
            while (c == a || c == b) {
                c = random.nextInt(RANDOM_VERTICES);
            }
            faces.add(new int[]{a, b, c, random.nextInt(RANDOM_COLORS), random.nextInt(RANDOM_COLORS),
                    random.nextInt(RANDOM_COLORS)});
        }
        faces.sort((f1, f2) -> Integer.compare(f1[0], f2[0]));
        final var shuffled = new ArrayList<>(faces);
        Collections.shuffle(shuffled, new Random(SEED));

        final var expected = describe(faces, null);
        for (final var limit : new int[]{MIN_VERTICES, SMALL_LIMIT, MAX_VERTICES}) {
            final var ordered = chunks(randomModel(faces), limit);
            final var random2 = chunks(randomModel(shuffled), limit);
            for (final var chunk : random2) {
                assertTrue(chunk.getVerticesCoordinatesData().length / XYZ <= limit);
            }
            assertEquals(expected, describe(null, ordered));
            assertEquals(expected, describe(null, random2));
        }
    }

    /**
     * Gets a model of the random mesh, with {@link #RANDOM_COLORS} colors.
     *
     * @param faces faces: 3 vertices and 3 colors.
     * @return XML of the model.
     */
    private static String randomModel(final List<int[]> faces) {
        final var xml = new StringBuilder("<resources><m:colorgroup id=\"2\">");
        for (var c = 0; c < RANDOM_COLORS; c++) {
            xml.append("<m:color color=\"#").append("%02X".formatted(c * RANDOM_COLORS)).append("0000\"/>");
        }
        xml.append("</m:colorgroup><object id=\"1\" pid=\"2\"><mesh><vertices>");
        for (var v = 0; v < RANDOM_VERTICES; v++) {
            xml.append("<vertex x=\"").append(v).append("\" y=\"").append(v % Y_PERIOD).append("\" z=\"")
                    .append(v % Z_PERIOD).append("\"/>");
        }
        xml.append("</vertices><triangles>");
        for (final var face : faces) {
            xml.append("<triangle v1=\"").append(face[0]).append("\" v2=\"").append(face[1]).append("\" v3=\"")
                    .append(face[2]).append("\" p1=\"").append(face[3]).append("\" p2=\"").append(face[4])
                    .append("\" p3=\"").append(face[5]).append("\"/>");
        }
        xml.append("</triangles></mesh></object></resources>");
        return model(xml.toString());
    }

    /**
     * Describes the triangles of faces or chunks as sorted text with the coordinates and the color of each corner.
     *
     * @param faces  faces, or {@code null} to describe the chunks.
     * @param chunks chunks, or {@code null} to describe the faces.
     * @return sorted descriptions of the triangles.
     */
    private static List<String> describe(final List<int[]> faces, final List<DataChunk> chunks) {
        final var result = new ArrayList<String>();
        if (faces != null) {
            for (final var face : faces) {
                final var text = new StringBuilder();
                for (var k = 0; k < XYZ; k++) {
                    text.append(face[k]).append(' ').append(face[k] % Y_PERIOD).append(' ').append(face[k] % Z_PERIOD)
                            .append(" c").append(face[XYZ + k] * RANDOM_COLORS).append(';');
                }
                result.add(text.toString());
            }
        } else {
            for (final var chunk : chunks) {
                final var coordinates = chunk.getVerticesCoordinatesData();
                final var colors = chunk.getColorData();
                final var indices = chunk.getIndicesData();
                for (var i = 0; i < indices.length; i += XYZ) {
                    final var text = new StringBuilder();
                    for (var k = 0; k < XYZ; k++) {
                        final var v = indices[i + k];
                        text.append((int) coordinates[v * XYZ]).append(' ').append((int) coordinates[v * XYZ + 1])
                                .append(' ').append((int) coordinates[v * XYZ + 2]).append(" c")
                                .append(colors[v * XYZ]).append(';');
                    }
                    result.add(text.toString());
                }
            }
        }
        Collections.sort(result);
        return result;
    }

    /**
     * Builds the chunks of the first mesh of a model.
     *
     * @param xml         text of the model.
     * @param maxVertices limit of vertices of a chunk.
     * @return chunks.
     * @throws IOException           if the model cannot be written or read.
     * @throws GeometryDataException if the model is rejected.
     */
    private List<DataChunk> chunks(final String xml, final int maxVertices) throws IOException, GeometryDataException {
        try (var staged = read(xml)) {
            final var instance = staged.getScene().iterator().next();
            final var builder = new ThreeMFChunkBuilder(staged, instance.object(), instance.mesh(), maxVertices,
                    new ThreeMFChunkBuilder.Resources());
            final var result = new ArrayList<DataChunk>();
            while (builder.hasNext()) {
                result.add(builder.next());
            }
            return result;
        }
    }

    /**
     * Gets a triangle.
     *
     * @param v1         first vertex.
     * @param v2         second vertex.
     * @param v3         third vertex.
     * @param attributes other attributes.
     * @return XML of the triangle.
     */
    private static String triangle(final int v1, final int v2, final int v3, final String attributes) {
        return "<triangle v1=\"" + v1 + "\" v2=\"" + v2 + "\" v3=\"" + v3 + "\" " + attributes + "/>";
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
     * Gets a model with the materials namespace as {@code m}.
     *
     * @param body content of the resources: if it does not start with {@code <resources>} it is wrapped.
     * @return XML of the model.
     */
    private static String model(final String body) {
        final var content = body.startsWith("<resources>") ? body : "<resources>" + body + "</resources>";
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<model xmlns=\"" + ThreeMFFormat.NS_CORE + "\" xmlns:m=\""
                + ThreeMFFormat.NS_MATERIALS + "\">\n" + content + "</model>";
    }

    /**
     * Writes a package with a model and an image, and reads it.
     *
     * @param model text of the model.
     * @return staged model.
     * @throws IOException           if the package cannot be written or the data cannot be staged.
     * @throws GeometryDataException if the model is rejected.
     */
    private ThreeMFStagedModel read(final String model) throws IOException, GeometryDataException {
        final var entries = new LinkedHashMap<String, byte[]>();
        entries.put(ThreeMFFormat.ENTRY_ROOT_RELS, ("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\""
                + ThreeMFFormat.NS_RELATIONSHIPS + "\"><Relationship Target=\"/" + ThreeMFFormat.ENTRY_MODEL
                + "\" Id=\"rel0\" Type=\"" + ThreeMFFormat.REL_TYPE_MODEL + "\"/></Relationships>")
                .getBytes(StandardCharsets.UTF_8));
        entries.put(ThreeMFFormat.ENTRY_MODEL, model.getBytes(StandardCharsets.UTF_8));
        entries.put(IMAGE_PART, IMAGE_CONTENT);
        final var file = new File(tempDir, "test.3mf");
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            for (final var entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        try (var pkg = new ThreeMFPackage(file)) {
            return ThreeMFModelReader.read(pkg);
        }
    }
}
