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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.USDUpAxis;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.IndexedChunkBuilder;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link USDAMeshStager}. Layers are read with {@link USDASceneReader} and the staged meshes are checked
 * through the chunks of an {@link IndexedChunkBuilder}.
 */
class USDAMeshStagerTest {

    /**
     * Prefix of the temporary files.
     */
    private static final String TEMPORARY_PREFIX = "irurueta-json-";

    /**
     * Maximum number of vertices of the chunks, larger than any mesh of the tests.
     */
    private static final int MAX_VERTICES = 100000;

    /**
     * Number of points of a row of the two quads.
     */
    private static final int ROW = 3;

    /**
     * Points of two quads that share an edge, numbered by {@code x + ROW * y}.
     */
    private static final String POINTS =
            "point3f[] points = [(0, 0, 0), (1, 0, 0), (2, 0, 0), (0, 1, 0), (1, 1, 0), (2, 1, 0)]\n";

    /**
     * Two quads that share an edge.
     */
    private static final String TWO_QUADS = "int[] faceVertexCounts = [4, 4]\n"
            + "int[] faceVertexIndices = [0, 1, 4, 3, 1, 2, 5, 4]\n" + POINTS;

    /**
     * Point and number of each corner of the two quads.
     */
    private static final List<String> CORNERS =
            List.of("0:0", "1:1", "1:4", "2:5", "3:3", "4:2", "4:7", "5:6");

    /**
     * Number of vertices of the two quads when corners share the points.
     */
    private static final int SHARED_VERTICES = 6;

    /**
     * Number of vertices of the two quads when no corner is shared.
     */
    private static final int UNSHARED_VERTICES = 8;

    /**
     * Number of triangles of the two quads.
     */
    private static final int TWO_QUADS_TRIANGLES = 4;

    /**
     * Number of vertices of a quad.
     */
    private static final int QUAD_VERTICES = 4;

    /**
     * Area of each of the triangles of a unit quad.
     */
    private static final double HALF = 0.5;

    /**
     * Number of floats of a position.
     */
    private static final int XYZ = 3;

    /**
     * Number of floats of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Number of floats of a color with opacity.
     */
    private static final int RGBA = 4;

    /**
     * Area of the concave polygon.
     */
    private static final double CONCAVE_AREA = 10.0;

    /**
     * Number of triangles of the concave polygon.
     */
    private static final int CONCAVE_TRIANGLES = 3;

    /**
     * Number of triangles of a triangle, a quad and a pentagon.
     */
    private static final int MIXED_TRIANGLES = 6;

    /**
     * Number of triangles of the material of the first subset, a quad and a triangle.
     */
    private static final int SECOND_FACES = 3;

    /**
     * Number of quads of the long strip, whose corners and points do not fit in one window.
     */
    private static final int STRIP = 5000;

    /**
     * Number of indexed primvars that need more indices for each corner than allowed.
     */
    private static final int TOO_MANY = 32;

    /**
     * A number of elements that cannot be numbered with an {@code int}.
     */
    private static final long HUGE = Integer.MAX_VALUE * 4L;

    /**
     * Tolerance of the areas.
     */
    private static final double TOLERANCE = 1e-6;

    /**
     * Objects to close when a test ends.
     */
    private final List<AutoCloseable> resources = new ArrayList<>();

    /**
     * Closes the meshes and models.
     *
     * @throws Exception if a resource cannot be closed.
     */
    @AfterEach
    void afterEach() throws Exception {
        for (var i = resources.size() - 1; i >= 0; i--) {
            resources.get(i).close();
        }
    }

    /**
     * A quad gives two counterclockwise triangles that share its vertices.
     */
    @Test
    void stage_whenQuad_returnsTwoTriangles() throws Exception {
        final var chunk = chunk(mesh("int[] faceVertexCounts = [4]\nint[] faceVertexIndices = [0, 1, 4, 3]\n"
                + POINTS));

        assertEquals(QUAD_VERTICES, vertices(chunk));
        assertEquals(List.of(HALF, HALF), areas(chunk));
    }

    /**
     * The mesh is named as the prim and a prim without material has a null key.
     */
    @Test
    void stage_whenNoMaterial_namesMeshWithNullKey() throws Exception {
        final var staged = stage(mesh(TWO_QUADS));

        assertEquals("p", staged.getName());
        assertNull(staged.getGroups().getFirst().key());
    }

    /**
     * A concave polygon is triangulated inside its outline.
     */
    @Test
    void stage_whenConcavePolygon_coversItsArea() throws Exception {
        final var chunk = chunk(mesh("int[] faceVertexCounts = [5]\nint[] faceVertexIndices = [0, 1, 2, 3, 4]\n"
                + "point3f[] points = [(0, 0, 0), (4, 0, 0), (4, 4, 0), (2, 1, 0), (0, 4, 0)]\n"));

        final var areas = areas(chunk);
        assertEquals(CONCAVE_TRIANGLES, areas.size());
        assertTrue(areas.stream().allMatch(area -> area > 0.0));
        assertEquals(CONCAVE_AREA, areas.stream().mapToDouble(Double::doubleValue).sum(), TOLERANCE);
    }

    /**
     * Faces of different sizes give the triangles of each one.
     */
    @Test
    void stage_whenMixedCounts_triangulatesEachFace() throws Exception {
        final var chunk = chunk(mesh("int[] faceVertexCounts = [3, 4, 5]\n"
                + "int[] faceVertexIndices = [0, 1, 3, 1, 2, 5, 4, 0, 1, 2, 5, 3]\n" + POINTS));

        assertEquals(MIXED_TRIANGLES, areas(chunk).size());
        assertTrue(areas(chunk).stream().allMatch(area -> area >= 0.0));
    }

    /**
     * Faces with fewer than 3 corners are skipped, but their corners, faces and indices are counted.
     */
    @Test
    void stage_whenDegenerateFaces_countsTheirCorners() throws Exception {
        final var chunk = chunk(mesh("int[] faceVertexCounts = [2, 3, 0, 1]\n"
                + "int[] faceVertexIndices = [5, 5, 0, 1, 3, 5]\n" + POINTS
                + "float[] primvars:a = [0, 1, 2, 3, 4, 5] (interpolation = \"faceVarying\")\n"
                + "float[] primvars:b = [0, 1, 2, 3] (interpolation = \"uniform\")\n"
                + "float[] primvars:c = [7, 8] (interpolation = \"faceVarying\")\n"
                + "int[] primvars:c:indices = [0, 0, 1, 1, 1, 0]\n"));

        assertEquals(List.of("0:2", "1:3", "3:4"), pairs(chunk, attribute(chunk, "a"), 1));
        assertEquals(List.of("0:1", "1:1", "3:1"), pairs(chunk, attribute(chunk, "b"), 1));
        assertEquals(List.of("0:8", "1:8", "3:8"), pairs(chunk, attribute(chunk, "c"), 1));
    }

    /**
     * A mesh whose faces are all degenerate has no primitives.
     */
    @Test
    void stage_whenOnlyDegenerateFaces_returnsNoGroups() throws Exception {
        final var staged = stage(mesh("int[] faceVertexCounts = [2]\nint[] faceVertexIndices = [0, 1]\n" + POINTS));

        assertTrue(staged.getGroups().isEmpty());
    }

    /**
     * A vertex array without indices is read by point.
     */
    @Test
    void stage_whenVertexArray_usesPointIndices() throws Exception {
        final var chunk = chunk(mesh(TWO_QUADS + "texCoord2f[] primvars:st = "
                + "[(0, 0), (1, 0), (2, 0), (3, 0), (4, 0), (5, 0)] (interpolation = \"vertex\")\n"));

        assertEquals(SHARED_VERTICES, vertices(chunk));
        assertEquals(List.of("0:0", "1:1", "2:2", "3:3", "4:4", "5:5"),
                pairs(chunk, chunk.getTextureCoordinatesData(), UV));
    }

    /**
     * Indexed vertex arrays of every kind are expanded to one element for each point.
     */
    @Test
    void stage_whenIndexedVertexArrays_expandsThem() throws Exception {
        final var chunk = chunk(mesh(TWO_QUADS
                + "normal3f[] primvars:normals = [(0, 0, 1), (1, 0, 0)] (interpolation = \"vertex\")\n"
                + "int[] primvars:normals:indices = [1, 0, 1, 0, 1, 0]\n"
                + "texCoord2f[] primvars:st = [(3, 0), (4, 0)] (interpolation = \"vertex\")\n"
                + "int[] primvars:st:indices = [0, 1, 0, 1, 0, 1]\n"
                + "texCoord2f[] primvars:st1 = [(5, 0), (6, 0)] (interpolation = \"vertex\")\n"
                + "int[] primvars:st1:indices = [1, 1, 1, 0, 0, 0]\n"
                + "color3f[] primvars:displayColor = [(7, 0, 0), (8, 0, 0)] (interpolation = \"vertex\")\n"
                + "int[] primvars:displayColor:indices = [0, 0, 0, 1, 1, 1]\n"
                + "float[] primvars:displayOpacity = [0.25, 0.5] (interpolation = \"varying\")\n"
                + "int[] primvars:displayOpacity:indices = [0, 1, 1, 1, 1, 0]\n"
                + "float2[] primvars:w = [(9, 0), (10, 0)] (interpolation = \"vertex\")\n"
                + "int[] primvars:w:indices = [1, 1, 0, 0, 1, 1]\n"));

        assertEquals(SHARED_VERTICES, vertices(chunk));
        assertEquals(List.of("0:1", "1:0", "2:1", "3:0", "4:1", "5:0"), pairs(chunk, chunk.getNormalsData(), XYZ));
        assertEquals(List.of("0:3", "1:4", "2:3", "3:4", "4:3", "5:4"),
                pairs(chunk, chunk.getTextureCoordinatesData(), UV));
        assertEquals(List.of("0:6", "1:6", "2:6", "3:5", "4:5", "5:5"),
                pairs(chunk, chunk.getSecondTextureCoordinatesData(), UV));
        assertEquals(List.of("0:7", "1:7", "2:7", "3:8", "4:8", "5:8"), pairs(chunk, chunk.getFloatColorData(), RGBA));
        assertEquals(List.of("0:0.25", "1:0.5", "2:0.5", "3:0.5", "4:0.5", "5:0.25"),
                opacities(chunk));
        assertEquals(List.of("0:10", "1:10", "2:9", "3:9", "4:10", "5:10"), pairs(chunk, attribute(chunk, "w"), UV));
    }

    /**
     * Constant arrays of every kind give their element to all the vertices.
     */
    @Test
    void stage_whenConstantArrays_repeatsTheirElement() throws Exception {
        final var chunk = chunk(mesh(TWO_QUADS
                + "normal3f[] normals = [(1, 0, 0)] (interpolation = \"constant\")\n"
                + "texCoord2f[] primvars:st = [(2, 0)]\n"
                + "texCoord2f[] primvars:st1 = [(3, 0)]\n"
                + "color3f[] primvars:displayColor = [(4, 0, 0)]\n"
                + "float[] primvars:displayOpacity = [0.5]\n"
                + "float[] primvars:w = [6]\n"));

        assertEquals(SHARED_VERTICES, vertices(chunk));
        assertEquals(all(SHARED_VERTICES, "1"), pairs(chunk, chunk.getNormalsData(), XYZ).stream()
                .map(USDAMeshStagerTest::valueOf).toList());
        assertEquals(all(SHARED_VERTICES, "2"), values(chunk.getTextureCoordinatesData(), UV));
        assertEquals(all(SHARED_VERTICES, "3"), values(chunk.getSecondTextureCoordinatesData(), UV));
        assertEquals(all(SHARED_VERTICES, "4"), values(chunk.getFloatColorData(), RGBA));
        assertEquals(all(SHARED_VERTICES, "6"), values(attribute(chunk, "w"), 1));
    }

    /**
     * A faceVarying array without indices has one element for each corner, so no corner is shared.
     */
    @Test
    void stage_whenFaceVaryingArray_doesNotShareCorners() throws Exception {
        final var chunk = chunk(mesh(TWO_QUADS + "texCoord2f[] primvars:st = "
                + "[(0, 0), (1, 0), (2, 0), (3, 0), (4, 0), (5, 0), (6, 0), (7, 0)] "
                + "(interpolation = \"faceVarying\")\n"));

        assertEquals(UNSHARED_VERTICES, vertices(chunk));
        assertEquals(CORNERS, pairs(chunk, chunk.getTextureCoordinatesData(), UV));
    }

    /**
     * Corners of an indexed faceVarying array share a vertex when their indices are equal.
     */
    @Test
    void stage_whenIndexedFaceVaryingArray_sharesCornersWithEqualIndices() throws Exception {
        final var chunk = chunk(mesh(TWO_QUADS
                + "texCoord2f[] primvars:st = [(8, 0), (9, 0)] (interpolation = \"faceVarying\")\n"
                + "int[] primvars:st:indices = [0, 1, 1, 0, 1, 0, 0, 1]\n"));

        assertEquals(SHARED_VERTICES, vertices(chunk));
        assertEquals(List.of("0:8", "1:9", "2:8", "3:8", "4:9", "5:8"),
                pairs(chunk, chunk.getTextureCoordinatesData(), UV));
    }

    /**
     * Two arrays without indices and one indexed one are used at the same time.
     */
    @Test
    void stage_whenSeveralCornerArrays_readsEachOne() throws Exception {
        final var chunk = chunk(mesh(TWO_QUADS
                + "float[] primvars:a = [0, 1, 2, 3, 4, 5, 6, 7] (interpolation = \"faceVarying\")\n"
                + "float[] primvars:b = [0, 1, 2, 3, 4, 5, 6, 7] (interpolation = \"faceVarying\")\n"
                + "float[] primvars:c = [8, 9] (interpolation = \"faceVarying\")\n"
                + "int[] primvars:c:indices = [0, 0, 0, 0, 1, 1, 1, 1]\n"));

        assertEquals(CORNERS, pairs(chunk, attribute(chunk, "a"), 1));
        assertEquals(CORNERS, pairs(chunk, attribute(chunk, "b"), 1));
        assertEquals(List.of("0:8", "1:8", "1:9", "2:9", "3:8", "4:8", "4:9", "5:9"),
                pairs(chunk, attribute(chunk, "c"), 1));
    }

    /**
     * A uniform array without indices has one element for each face.
     */
    @Test
    void stage_whenUniformArray_usesFaceNumbers() throws Exception {
        final var chunk = chunk(mesh(TWO_QUADS
                + "color3f[] primvars:displayColor = [(1, 0, 0), (2, 0, 0)] (interpolation = \"uniform\")\n"));

        assertEquals(UNSHARED_VERTICES, vertices(chunk));
        assertEquals(List.of("0:1", "1:1", "1:2", "2:2", "3:1", "4:1", "4:2", "5:2"),
                pairs(chunk, chunk.getFloatColorData(), XYZ));
    }

    /**
     * Faces with the same index of a uniform array share their vertices.
     */
    @Test
    void stage_whenIndexedUniformArray_sharesCornersWithEqualIndices() throws Exception {
        final var chunk = chunk(mesh(TWO_QUADS
                + "color3f[] primvars:displayColor = [(1, 0, 0), (2, 0, 0)] (interpolation = \"uniform\")\n"
                + "int[] primvars:displayColor:indices = [1, 1]\n"));

        assertEquals(SHARED_VERTICES, vertices(chunk));
        assertEquals(all(SHARED_VERTICES, "2"), values(chunk.getFloatColorData(), XYZ));
    }

    /**
     * The faces of a right-handed mesh keep their order, even when they are clockwise.
     */
    @Test
    void stage_whenRightHanded_keepsOrder() throws Exception {
        final var chunk = chunk(mesh("int[] faceVertexCounts = [4]\nint[] faceVertexIndices = [0, 3, 4, 1]\n"
                + POINTS));

        assertEquals(List.of(-HALF, -HALF), areas(chunk));
    }

    /**
     * The faces of a left-handed mesh are reversed with all their indices, and normals are not changed.
     */
    @Test
    void stage_whenLeftHanded_reversesCornersWithTheirIndices() throws Exception {
        final var chunk = chunk(mesh("uniform token orientation = \"leftHanded\"\n"
                + "int[] faceVertexCounts = [4]\nint[] faceVertexIndices = [0, 3, 4, 1]\n" + POINTS
                + "normal3f[] normals = [(0, 0, -1)] (interpolation = \"constant\")\n"
                + "float[] primvars:a = [0, 1, 2, 3] (interpolation = \"faceVarying\")\n"
                + "float[] primvars:b = [10, 11, 12, 13] (interpolation = \"faceVarying\")\n"
                + "int[] primvars:b:indices = [3, 2, 1, 0]\n"));

        assertEquals(List.of(HALF, HALF), areas(chunk));
        assertEquals(List.of("0:0", "1:3", "3:1", "4:2"), pairs(chunk, attribute(chunk, "a"), 1));
        assertEquals(List.of("0:13", "1:10", "3:12", "4:11"), pairs(chunk, attribute(chunk, "b"), 1));
        assertEquals(-1.0f, chunk.getNormalsData()[2], 0.0f);
    }

    /**
     * Each face goes to the group of the material of its first subset, or of the prim if it is in none.
     */
    @Test
    void stage_whenSubsets_groupsFacesByMaterial() throws Exception {
        final var staged = stage(mesh("int[] faceVertexCounts = [3, 4, 3, 3]\n"
                + "int[] faceVertexIndices = [0, 1, 3, 1, 2, 5, 4, 0, 1, 4, 0, 1, 3]\n" + POINTS
                + "rel material:binding = </a>\n"
                + subset("s", "[2, 1]", "/b") + subset("t", "[1, 3]", "/c")));

        final var faces = staged.getGroups().stream()
                .collect(Collectors.toMap(StagedMesh.PrimitiveGroup::key,
                        group -> IntStream.of(group.counts()).sum()));
        assertEquals(Map.of("/a", 1, "/b", SECOND_FACES, "/c", 1), faces);
    }

    /**
     * Meshes longer than the windows, left-handed and with indexed arrays, keep each index with its corner.
     */
    @Test
    void stage_whenMeshIsLongerThanWindows_readsItAll() throws Exception {
        final var points = IntStream.range(0, 2 * (STRIP + 1))
                .mapToObj(i -> "(" + i / 2 + ", " + i % 2 + ", 0)").collect(Collectors.joining(", "));
        final var indices = IntStream.range(0, STRIP)
                .mapToObj(i -> join(2 * i, 2 * i + 1, 2 * i + 3, 2 * i + 2)).collect(Collectors.joining(", "));
        final var vertexIndices = IntStream.range(0, 2 * (STRIP + 1))
                .mapToObj(i -> Integer.toString(i % 2)).collect(Collectors.joining(", "));
        final var chunk = chunk(mesh("uniform token orientation = \"leftHanded\"\n"
                + "int[] faceVertexCounts = [" + String.join(", ", Collections.nCopies(STRIP, "4")) + "]\n"
                + "int[] faceVertexIndices = [" + indices + "]\npoint3f[] points = [" + points + "]\n"
                + "float[] primvars:v = [0, 1] (interpolation = \"vertex\")\n"
                + "int[] primvars:v:indices = [" + vertexIndices + "]\n"
                + "float[] primvars:f = [0, 1] (interpolation = \"faceVarying\")\n"
                + "int[] primvars:f:indices = [" + String.join(", ", Collections.nCopies(STRIP, "0, 1, 1, 0"))
                + "]\n"));

        assertEquals(2 * (STRIP + 1), vertices(chunk));
        assertEquals(2 * STRIP, areas(chunk).stream().filter(area -> area > 0.0).count());
        final var coords = chunk.getVerticesCoordinatesData();
        for (var v = 0; v < vertices(chunk); v++) {
            final var y = coords[v * XYZ + 1];
            assertEquals(y, attribute(chunk, "v")[v], 0.0f);
            assertEquals(y, attribute(chunk, "f")[v], 0.0f);
        }
    }

    /**
     * Each point is a point with the values of its interpolation.
     */
    @Test
    void stage_whenPoints_addsEachPoint() throws Exception {
        final var chunk = chunk(prim("Points", POINTS
                + "float[] primvars:v = [7, 8] (interpolation = \"faceVarying\")\n"
                + "int[] primvars:v:indices = [0, 1, 0, 1, 0, 1]\n"
                + "float[] widths = [1]\n"));

        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertEquals(List.of("0:7", "1:8", "2:7", "3:8", "4:7", "5:8"), pairs(chunk, attribute(chunk, "v"), 1));
    }

    /**
     * Segments of curves are lines, and uniform arrays have one element for each segment.
     */
    @Test
    void stage_whenCurves_addsEachSegment() throws Exception {
        final var chunk = chunk(prim("BasisCurves", "uniform token type = \"linear\"\n"
                + "int[] curveVertexCounts = [2, 2, 2]\n" + POINTS
                + "float[] primvars:u = [1, 2, 3] (interpolation = \"uniform\")\n"
                + "float[] primvars:i = [4, 5] (interpolation = \"uniform\")\n"
                + "int[] primvars:i:indices = [1, 0, 1]\n"));

        assertEquals(PrimitiveType.LINES, chunk.getPrimitiveType());
        assertEquals(List.of("0:1", "1:1", "2:2", "3:2", "4:3", "5:3"), pairs(chunk, attribute(chunk, "u"), 1));
        assertEquals(List.of("0:5", "1:5", "2:4", "3:4", "4:5", "5:5"), pairs(chunk, attribute(chunk, "i"), 1));
    }

    /**
     * Closing the mesh leaves only the temporary file of the model.
     */
    @Test
    void stage_whenMeshIsClosed_deletesItsTemporaryFiles() throws Exception {
        final var model = read(mesh(TWO_QUADS
                + "float[] primvars:v = [1] (interpolation = \"vertex\")\n"
                + "int[] primvars:v:indices = [0, 0, 0, 0, 0, 0]\n"
                + subset("s", "[1, 0]", "/a")));
        final var before = temporaryFiles();

        USDAMeshStager.stage(model, model.getPrimitives().getFirst()).close();

        assertEquals(before, temporaryFiles());
    }

    /**
     * A failure after temporary files were created deletes them and tells the path of the prim.
     */
    @Test
    void stage_whenDataIsNotValid_deletesTemporaryFiles() throws Exception {
        final var staging = new ChunkStaging();
        resources.add(staging::close);
        staging.begin();
        for (var i = 0; i < XYZ * XYZ; i++) {
            staging.putFloat(i);
        }
        final var counts = staging.position();
        staging.putInt(XYZ);
        final var indices = staging.position();
        for (var i = 0; i < XYZ; i++) {
            staging.putInt(XYZ);
        }
        staging.end();
        final var model = model(staging, primitive(new USDAModel.StagedArray(indices, XYZ, 1, false),
                new USDAModel.Topology(counts, 1, XYZ, 1, false, List.of()), List.of()));
        final var before = temporaryFiles();

        final var primitive = model.getPrimitives().getFirst();
        final var exception = assertThrows(GeometryDataException.class,
                () -> USDAMeshStager.stage(model, primitive));

        assertTrue(exception.getMessage().startsWith("Prim /p: "));
        assertEquals(before, temporaryFiles());
    }

    /**
     * A prim without general topology is rejected.
     */
    @Test
    void stage_whenNoTopology_throwsIllegalArgumentException() throws Exception {
        final var model = read(mesh("int[] faceVertexCounts = [3]\nint[] faceVertexIndices = [0, 1, 3]\n"
                + POINTS));

        final var primitive = model.getPrimitives().getFirst();
        assertThrows(IllegalArgumentException.class, () -> USDAMeshStager.stage(model, primitive));
    }

    /**
     * A mesh, segments and points without general topology can be staged with any of them.
     */
    @Test
    void stageAny_whenNoTopology_stagesEveryPrimitive() throws Exception {
        final var layers = Map.of(
                mesh("int[] faceVertexCounts = [3]\nint[] faceVertexIndices = [0, 1, 3]\n" + POINTS), 1,
                prim("BasisCurves", "uniform token type = \"linear\"\nint[] curveVertexCounts = [2, 2, 2]\n"
                        + POINTS), 3,
                prim("Points", POINTS), 6);

        for (final var entry : layers.entrySet()) {
            try (final var model = read(entry.getKey())) {
                final var primitive = model.getPrimitives().getFirst();
                assertNull(primitive.topology());

                try (final var mesh = USDAMeshStager.stageAny(model, primitive)) {
                    final var group = mesh.getGroups().getFirst();

                    assertEquals(entry.getValue().intValue(), Arrays.stream(group.counts()).sum());
                }
            }
        }
    }

    /**
     * Too many indices for each corner fail, naming the prim.
     */
    @Test
    void stage_whenTooManyCornerIndices_throwsGeometryDataException() throws Exception {
        final var primvars = IntStream.range(0, TOO_MANY)
                .mapToObj(i -> "float[] primvars:a" + i + " = [1] (interpolation = \"uniform\")\n"
                        + "int[] primvars:a" + i + ":indices = [0, 0]\n")
                .collect(Collectors.joining());
        final var model = read(mesh(TWO_QUADS + primvars));

        final var primitive = model.getPrimitives().getFirst();
        final var exception = assertThrows(GeometryDataException.class,
                () -> USDAMeshStager.stage(model, primitive));

        assertTrue(exception.getMessage().startsWith("Prim /p: Each corner needs"));
    }

    /**
     * Corners that cannot be numbered with an int fail before reading anything.
     */
    @Test
    void stage_whenCornersCannotBeNumbered_throwsGeometryDataException() {
        final var array = new USDAModel.StagedArray(0, HUGE, 1, USDAModel.Interpolation.FACE_VARYING, null);
        final var model = model(new ChunkStaging(), primitive(new USDAModel.StagedArray(0, HUGE, 1, false),
                new USDAModel.Topology(0, 1, HUGE, 1, false, List.of()),
                List.of(new USDAModel.NamedArray("a", array))));

        final var primitive = model.getPrimitives().getFirst();
        final var exception = assertThrows(GeometryDataException.class,
                () -> USDAMeshStager.stage(model, primitive));

        assertTrue(exception.getMessage().contains("cannot be numbered"));
    }

    /**
     * Stages the first prim of a layer.
     *
     * @param text text of the layer.
     * @return the mesh, which is closed when the test ends.
     * @throws Exception if the layer cannot be read or staged.
     */
    private StagedMesh<String> stage(final String text) throws Exception {
        final var model = read(text);
        final var mesh = USDAMeshStager.stage(model, model.getPrimitives().getFirst());
        resources.add(mesh);
        return mesh;
    }

    /**
     * Reads a layer.
     *
     * @param text text of the layer.
     * @return the model, which is closed when the test ends.
     * @throws Exception if the layer cannot be read.
     */
    private USDAModel read(final String text) throws Exception {
        final var model = new USDASceneReader().read(
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        resources.add(model);
        return model;
    }

    /**
     * Stages the first prim of a layer and builds its only chunk.
     *
     * @param text text of the layer.
     * @return the chunk.
     * @throws Exception if the layer cannot be read or staged.
     */
    private DataChunk chunk(final String text) throws Exception {
        final var builder = new IndexedChunkBuilder<>(stage(text), key -> null, MAX_VERTICES);
        final var chunk = builder.next();
        assertFalse(builder.hasNext());
        return chunk;
    }

    /**
     * Creates a layer with a mesh.
     *
     * @param lines lines of the mesh.
     * @return text of the layer.
     */
    private static String mesh(final String lines) {
        return prim("Mesh", lines) + "def Material \"a\"\n{\n}\ndef Material \"b\"\n{\n}\n"
                + "def Material \"c\"\n{\n}\n";
    }

    /**
     * Creates a layer with a prim.
     *
     * @param type  type of the prim.
     * @param lines lines of the prim.
     * @return text of the layer.
     */
    private static String prim(final String type, final String lines) {
        return "#usda 1.0\ndef " + type + " \"p\"\n{\n" + lines + "}\n";
    }

    /**
     * Creates a material subset.
     *
     * @param name     name of the subset.
     * @param faces    faces of the subset.
     * @param material path of its material.
     * @return text of the subset.
     */
    private static String subset(final String name, final String faces, final String material) {
        return "def GeomSubset \"" + name + "\"\n{\nuniform token familyName = \"materialBind\"\n"
                + "int[] indices = " + faces + "\nrel material:binding = <" + material + ">\n}\n";
    }

    /**
     * Creates a model with one prim.
     *
     * @param staging   staging of the arrays.
     * @param primitive prim.
     * @return the model.
     */
    private static USDAModel model(final ChunkStaging staging, final USDAModel.Primitive primitive) {
        return new USDAModel(1.0, USDUpAxis.Y, List.of(primitive), List.of(), Map.of(), List.of(), staging);
    }

    /**
     * Creates a mesh prim of 3 points at the start of the staging.
     *
     * @param indices    indices of the faces.
     * @param topology   topology.
     * @param attributes extra attributes.
     * @return the prim.
     */
    private static USDAModel.Primitive primitive(final USDAModel.StagedArray indices,
                                                 final USDAModel.Topology topology,
                                                 final List<USDAModel.NamedArray> attributes) {
        return new USDAModel.Primitive(PrimitiveType.TRIANGLES, "/p", "p", null,
                new USDAModel.StagedArray(0, (long) XYZ * XYZ, XYZ, false), null, null, null, null, null, indices,
                attributes, null, false, topology);
    }

    /**
     * Joins numbers with commas.
     *
     * @param numbers numbers.
     * @return the text.
     */
    private static String join(final int... numbers) {
        return IntStream.of(numbers).mapToObj(Integer::toString).collect(Collectors.joining(", "));
    }

    /**
     * Gets the number of vertices of a chunk.
     *
     * @param chunk chunk.
     * @return number of vertices.
     */
    private static int vertices(final DataChunk chunk) {
        return chunk.getVerticesCoordinatesData().length / XYZ;
    }

    /**
     * Gets the signed areas, seen from +Z, of the triangles of a chunk.
     *
     * @param chunk chunk.
     * @return areas.
     */
    private static List<Double> areas(final DataChunk chunk) {
        final var coords = chunk.getVerticesCoordinatesData();
        final var indices = chunk.getIndicesData();
        final var result = new ArrayList<Double>();
        for (var i = 0; i < indices.length; i += XYZ) {
            final var a = indices[i] * XYZ;
            final var b = indices[i + 1] * XYZ;
            final var c = indices[i + 2] * XYZ;
            result.add(0.5 * ((double) (coords[b] - coords[a]) * (coords[c + 1] - coords[a + 1])
                    - (double) (coords[c] - coords[a]) * (coords[b + 1] - coords[a + 1])));
        }
        return result;
    }

    /**
     * Gets the values of an attribute.
     *
     * @param chunk chunk.
     * @param name  name of the attribute.
     * @return values.
     */
    private static float[] attribute(final DataChunk chunk, final String name) {
        return chunk.getVertexAttribute(name).getValues();
    }

    /**
     * Gets, for each vertex, the number of its point in the two quads and the first value of its element.
     *
     * @param chunk      chunk.
     * @param data       values of the vertices.
     * @param components number of values of each vertex.
     * @return texts {@code point:value}, sorted.
     */
    private static List<String> pairs(final DataChunk chunk, final float[] data, final int components) {
        final var coords = chunk.getVerticesCoordinatesData();
        final var values = values(data, components);
        return IntStream.range(0, vertices(chunk))
                .mapToObj(v -> (int) (coords[v * XYZ] + ROW * coords[v * XYZ + 1]) + ":" + values.get(v))
                .sorted().toList();
    }

    /**
     * Gets, for each vertex, the number of its point and its opacity.
     *
     * @param chunk chunk with float colors and opacities.
     * @return texts {@code point:opacity}, sorted.
     */
    private static List<String> opacities(final DataChunk chunk) {
        final var data = chunk.getFloatColorData();
        final var alphas = new float[vertices(chunk)];
        for (var v = 0; v < alphas.length; v++) {
            alphas[v] = data[v * RGBA + XYZ];
        }
        return pairs(chunk, alphas, 1);
    }

    /**
     * Gets the first value of each element, without decimals when it is an integer.
     *
     * @param data       values.
     * @param components number of values of each element.
     * @return texts.
     */
    private static List<String> values(final float[] data, final int components) {
        return IntStream.range(0, data.length / components).mapToObj(i -> {
            final var value = data[i * components];
            return value == (int) value ? Integer.toString((int) value) : Float.toString(value);
        }).toList();
    }

    /**
     * Gets the value of a text {@code point:value}.
     *
     * @param pair text.
     * @return value.
     */
    private static String valueOf(final String pair) {
        return pair.substring(pair.indexOf(':') + 1);
    }

    /**
     * Creates a list that repeats a text.
     *
     * @param count number of times.
     * @param value text.
     * @return the list.
     */
    private static List<String> all(final int count, final String value) {
        return Collections.nCopies(count, value);
    }

    /**
     * Gets the temporary files of the library that exist.
     *
     * @return paths, sorted.
     */
    private static List<Path> temporaryFiles() {
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(file -> file.getFileName().toString().startsWith(TEMPORARY_PREFIX))
                    .sorted().toList();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
