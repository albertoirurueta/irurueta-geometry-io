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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.USDUpAxis;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link USDCLayerWriter}: every method of {@link USDLayerWriter} is written to a file and decoded back
 * with {@link USDCTestReader}, which follows {@code crateFile.cpp}. The files of {@code usdcat} were compared with
 * these while developing (see the plan of the task), but no external tool is needed here.
 */
class USDCLayerWriterTest {

    /**
     * Seed of the randomisers.
     */
    private static final long SEED = 20260101L;

    /**
     * Name of the default prim of the layers.
     */
    private static final String ROOT = "Root";

    /**
     * Path of the mesh written by {@link #inMesh(Scene)}.
     */
    private static final String MESH_PATH = "/Root/m";

    /**
     * Number of meters of a unit that is not exact as a float.
     */
    private static final double SMALL_UNIT = 0.01;

    /**
     * Number of meters of a unit.
     */
    private static final double UNIT = 1.0;

    /**
     * Size of the block of the writer when the buffer has to be refilled many times.
     */
    private static final int SMALL_BUFFER = 64;

    /**
     * Size of the block that is too small.
     */
    private static final int TOO_SMALL_BUFFER = 8;

    /**
     * Number of faces of the mesh of the large arrays.
     */
    private static final int LARGE_FACES = 40000;

    /**
     * Number of floats of the array that is over 64 KB.
     */
    private static final int LARGE_FLOATS = 30000;

    /**
     * Number of prims of the test of many prims.
     */
    private static final int MANY_PRIMS = 10000;

    /**
     * Number of elements that are compressed by OpenUSD.
     */
    private static final int COMPRESSED_COUNT = 16;

    /**
     * Number of elements that are not compressed by OpenUSD.
     */
    private static final int UNCOMPRESSED_COUNT = 15;

    /**
     * Largest size of a compressed array that the tests allow.
     */
    private static final int COMPRESSED_LIMIT = 100000;

    /**
     * Number of sections of the file.
     */
    private static final int SECTIONS = 6;

    /**
     * Number of bytes of the entry of a section in the table of contents.
     */
    private static final int SECTION_ENTRY_BYTES = 32;

    /**
     * Number of bytes of the count of the table of contents.
     */
    private static final int COUNT_BYTES = 8;

    /**
     * Position in the header of the position of the table of contents.
     */
    private static final int TOC_OFFSET_POSITION = 16;

    /**
     * Alignment of the arrays.
     */
    private static final int ALIGNMENT = 8;

    /**
     * Number of tuples of 3 floats of an array that is over 1024 bytes.
     */
    private static final int OVER_DEDUP_FLOATS = 275;

    /**
     * Number of fields that the prims of the test of many prims share.
     */
    private static final int FEW_FIELDS = 50;

    /**
     * Number of consecutive values of an array.
     */
    private static final int RANGE = 5;

    /**
     * Integer that does not fit 32 bits.
     */
    private static final long BIG_INTEGER = 5_000_000_000L;

    /**
     * Double that is not exact as a float.
     */
    private static final double TENTH = 0.1;

    /**
     * Double that is exact as a float.
     */
    private static final double HALF = 0.5;

    /**
     * Float that is not exact in binary.
     */
    private static final float FLOAT_TENTH = 0.1f;

    /**
     * Integer value used in tests.
     */
    private static final int NEGATIVE = -5;

    /**
     * Value of an unsigned byte.
     */
    private static final int UCHAR_VALUE = 200;

    /**
     * Value that does not fit an unsigned byte.
     */
    private static final int UCHAR_OVERFLOW = 256;

    /**
     * Value of an unsigned integer that does not fit a signed one.
     */
    private static final long UINT_VALUE = 3_000_000_000L;

    /**
     * Number of floats of a matrix of 4 by 4.
     */
    private static final int MATRIX = 16;

    /**
     * Number of components of a vector, also used as a small count of values.
     */
    private static final int VECTOR_SIZE = 3;

    /**
     * Number of bits of the schemas integer.
     */
    private static final int SCHEMA_BITS = 32;

    /**
     * Number of bits of an index of the connections.
     */
    private static final int BIT_WIDTH = 3;

    /**
     * Count that exceeds the values of the array.
     */
    private static final int OVER_COUNT = 4;

    /**
     * Count that exceeds the values of the array, not multiple of the components.
     */
    private static final int LARGE_COUNT = 6;

    /**
     * Negative count of values.
     */
    private static final int NEGATIVE_COUNT = -3;

    /**
     * Index of the mesh whose index is checked.
     */
    private static final int MESH_INDEX = 5;

    /**
     * Fractional double that cannot be stored as an integer.
     */
    private static final double DOUBLE_VALUE = 1.5;

    /**
     * Fractional float that cannot be stored as an integer.
     */
    private static final float FLOAT_VALUE = 1.5f;

    /**
     * Roughness of the material.
     */
    private static final float ROUGHNESS = 0.4f;

    /**
     * Number of indices of the two triangles.
     */
    private static final int INDEX_COUNT = 6;

    /**
     * Number of floats of four vertices.
     */
    private static final int FLOAT_COUNT = 12;

    /**
     * Number of floats of four texture coordinates.
     */
    private static final int TEX_COORD_FLOATS = 8;

    /**
     * Temporary folder.
     */
    @TempDir
    private File tempDir;

    /**
     * Checks the header, the table of contents and the order of the sections of an empty layer.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void end_whenLayerIsEmpty_writesHeaderAndSixSections() throws Exception {
        final var bytes = write(w -> {
            w.begin(ROOT, UNIT, USDUpAxis.Y);
            w.end();
        });
        final var reader = new USDCTestReader(bytes);
        final var view = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);

        assertEquals("PXR-USDC", new String(bytes, 0, ALIGNMENT, StandardCharsets.US_ASCII));
        assertArrayEquals(new int[]{0, 8, 0}, reader.getVersion());
        assertEquals(List.of("TOKENS", "STRINGS", "FIELDS", "FIELDSETS", "PATHS", "SPECS"),
                reader.getSectionNames());
        assertEquals(USDFormat.USDC_HEADER_SIZE, reader.getSectionStart("TOKENS"));
        final var tocOffset = (int) view.getLong(TOC_OFFSET_POSITION);
        assertEquals(tocOffset + COUNT_BYTES + SECTIONS * SECTION_ENTRY_BYTES, bytes.length);
        assertEquals(SECTIONS, view.getLong(tocOffset));
        var previousEnd = (long) USDFormat.USDC_HEADER_SIZE;
        for (final var name : reader.getSectionNames()) {
            assertEquals(previousEnd, reader.getSectionStart(name));
            previousEnd += reader.getSectionSize(name);
        }
        assertEquals(tocOffset, previousEnd);
        assertEquals(";-)", reader.getTokens().get(0));
        assertEquals(List.of("/"), reader.getPaths());
        final var root = reader.find("/");
        assertEquals(USDCTestReader.SPEC_PSEUDO_ROOT, root.type());
        assertEquals(ROOT, root.get("defaultPrim"));
        assertEquals(UNIT, root.get("metersPerUnit"));
        assertEquals("Y", root.get("upAxis"));
        assertNull(root.get("primChildren"));
    }

    /**
     * Checks that a number of meters that is not exact as a float is written out of line, and one that is exact is
     * inlined.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void begin_whenUnitIsNotExactAsFloat_writesDoubleOutOfLine() throws Exception {
        final var reader = read(w -> {
            w.begin(ROOT, SMALL_UNIT, USDUpAxis.Z);
            w.end();
        });

        final var root = reader.find("/");
        assertEquals(SMALL_UNIT, root.get("metersPerUnit"));
        assertFalse(USDCTestReader.isInlined(root.reps().get("metersPerUnit")));
        assertEquals("Z", root.get("upAxis"));
    }

    /**
     * Checks that a layer cannot be started twice.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void begin_whenCalledTwice_throwsIllegalStateException() throws Exception {
        final var file = newFile();
        try (var writer = new USDCLayerWriter(file)) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);

            assertThrows(IllegalStateException.class, () -> writer.begin(ROOT, UNIT, USDUpAxis.Y));
        }
    }

    /**
     * Checks that the name of the default prim must be a valid identifier.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void begin_whenDefaultPrimIsInvalid_throwsIllegalArgumentException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            assertThrows(IllegalArgumentException.class, () -> writer.begin("1x", UNIT, USDUpAxis.Y));
        }
    }

    /**
     * Checks that the number of meters of a unit must be positive.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void begin_whenUnitIsNotPositive_throwsIllegalArgumentException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            assertThrows(IllegalArgumentException.class, () -> writer.begin(ROOT, 0.0, USDUpAxis.Y));
        }
    }

    /**
     * Checks that the number of meters of a unit must be finite.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void begin_whenUnitIsNotFinite_throwsGeometryDataException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            assertThrows(GeometryDataException.class, () -> writer.begin(ROOT, Double.NaN, USDUpAxis.Y));
        }
    }

    /**
     * Checks that the block of the writer has a minimum size.
     */
    @Test
    void constructor_whenBufferIsTooSmall_throwsIllegalArgumentException() {
        final var file = newFile();

        assertThrows(IllegalArgumentException.class, () -> new USDCLayerWriter(file, TOO_SMALL_BUFFER));
    }

    /**
     * Checks that no call is accepted before the layer is started.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void beginPrim_whenLayerIsNotStarted_throwsIllegalStateException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            assertThrows(IllegalStateException.class,
                    () -> writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE));
        }
    }

    /**
     * Checks the fields of a prim with metadata, and that its parent lists it.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void beginPrim_whenOptionsAreGiven_writesTheFieldsOfThePrim() throws Exception {
        final var reader = read(w -> {
            w.begin(ROOT, UNIT, USDUpAxis.Y);
            w.beginPrim("Xform", ROOT, new USDLayerWriter.PrimOptions("component", "My root", List.of("A", "B")));
            w.endPrim();
            w.end();
        });

        final var prim = reader.find("/Root");
        assertEquals(USDCTestReader.SPEC_PRIM, prim.type());
        assertEquals(List.of("specifier", "typeName", "kind", "displayName", "apiSchemas"),
                new ArrayList<>(prim.fields().keySet()));
        assertEquals("def", prim.get("specifier"));
        assertEquals("Xform", prim.get("typeName"));
        assertEquals("component", prim.get("kind"));
        assertEquals("My root", prim.get("displayName"));
        final var schemas = (USDCTestReader.ListOp) prim.get("apiSchemas");
        assertEquals(SCHEMA_BITS, schemas.bits());
        assertEquals(List.of("A", "B"), schemas.items());
        assertEquals(List.of(ROOT), reader.find("/").get("primChildren"));
    }

    /**
     * Checks that a prim without options only has its specifier and type, and that {@code null} options are the
     * same as none.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void beginPrim_whenOptionsAreNullOrNone_writesOnlySpecifierAndType() throws Exception {
        final var reader = read(w -> {
            w.begin(ROOT, UNIT, USDUpAxis.Y);
            w.beginPrim("Scope", "a", null);
            w.endPrim();
            w.beginPrim("Scope", "b", USDLayerWriter.PrimOptions.NONE);
            w.endPrim();
            w.end();
        });

        assertEquals(List.of("specifier", "typeName"), new ArrayList<>(reader.find("/a").fields().keySet()));
        assertEquals(reader.find("/a").fields(), reader.find("/b").fields());
        assertEquals(List.of("a", "b"), reader.find("/").get("primChildren"));
    }

    /**
     * Checks nested prims, the paths, and the lists of children and properties in the order of the calls.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void beginPrim_whenPrimsAreNested_writesPathsChildrenAndProperties() throws Exception {
        final var reader = read(w -> {
            w.begin(ROOT, UNIT, USDUpAxis.Y);
            w.beginPrim("Xform", ROOT, USDLayerWriter.PrimOptions.NONE);
            w.beginPrim("Scope", "b", USDLayerWriter.PrimOptions.NONE);
            w.endPrim();
            w.attribute("int", "x", false, 1);
            w.beginPrim("Scope", "a", USDLayerWriter.PrimOptions.NONE);
            w.beginPrim("Mesh", "deep", USDLayerWriter.PrimOptions.NONE);
            w.endPrim();
            w.endPrim();
            w.attribute("int", "y", false, 2);
            w.endPrim();
            w.end();
        });

        assertEquals(List.of("b", "a"), reader.find("/Root").get("primChildren"));
        assertEquals(List.of("x", "y"), reader.find("/Root").get("properties"));
        assertEquals(List.of("deep"), reader.find("/Root/a").get("primChildren"));
        assertNotNull(reader.find("/Root/a/deep"));
        assertNotNull(reader.find("/Root.y"));
        assertEquals(new TreeSet<>(List.of("/", "/Root", "/Root/b", "/Root/a", "/Root/a/deep", "/Root.x",
                "/Root.y")), new TreeSet<>(reader.getPaths()));
    }

    /**
     * Checks that a sibling prim cannot repeat a name.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void beginPrim_whenNameRepeatsAmongSiblings_throwsIllegalArgumentException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Xform", ROOT, USDLayerWriter.PrimOptions.NONE);
            writer.beginPrim("Scope", "a", USDLayerWriter.PrimOptions.NONE);
            writer.endPrim();

            assertThrows(IllegalArgumentException.class,
                    () -> writer.beginPrim("Scope", "a", USDLayerWriter.PrimOptions.NONE));
        }
    }

    /**
     * Checks that the name of a prim and of its type must be identifiers, and the same for its API schemas.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void beginPrim_whenNamesAreInvalid_throwsIllegalArgumentException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);

            assertThrows(IllegalArgumentException.class,
                    () -> writer.beginPrim("Mesh", "a b", USDLayerWriter.PrimOptions.NONE));
            assertThrows(IllegalArgumentException.class,
                    () -> writer.beginPrim("Me sh", "a", USDLayerWriter.PrimOptions.NONE));
            assertThrows(IllegalArgumentException.class, () -> writer.beginPrim("Mesh", "a",
                    new USDLayerWriter.PrimOptions(null, null, List.of("not valid"))));
        }
    }

    /**
     * Checks that there must be a prim to end.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void endPrim_whenNoPrimIsOpen_throwsIllegalStateException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);

            assertThrows(IllegalStateException.class, writer::endPrim);
        }
    }

    /**
     * Checks that properties need an open prim.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenNoPrimIsOpen_throwsIllegalStateException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);

            assertThrows(IllegalStateException.class, () -> writer.attribute("int", "x", false, 1));
        }
    }

    /**
     * Checks the fields of an attribute: custom, type, variability, value and interpolation, in that order.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenUniform_writesVariabilityAndFieldsInOrder() throws Exception {
        final var reader = readMesh(w -> {
            w.attribute("token", "subdivisionScheme", true, "none");
            w.attribute("token", "other", false, "x");
        });

        final var uniform = reader.find(MESH_PATH + ".subdivisionScheme");
        assertEquals(USDCTestReader.SPEC_ATTRIBUTE, uniform.type());
        assertEquals(List.of("custom", "typeName", "variability", "default"),
                new ArrayList<>(uniform.fields().keySet()));
        assertEquals(false, uniform.get("custom"));
        assertEquals("token", uniform.get("typeName"));
        assertEquals("uniform", uniform.get("variability"));
        assertEquals("none", uniform.get("default"));
        assertEquals("varying", reader.find(MESH_PATH + ".other").get("variability"));
    }

    /**
     * Checks scalars of the types that are always inlined.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenScalarsAreInlinedTypes_writesInlinedValues() throws Exception {
        final var reader = readMesh(w -> {
            w.attribute("bool", "b", false, true);
            w.attribute("int", "i", false, NEGATIVE);
            w.attribute("uchar", "c", false, UCHAR_VALUE);
            w.attribute("uint", "u", false, UINT_VALUE);
            w.attribute("float", "f", false, FLOAT_TENTH);
            w.attribute("string", "s", false, "hello");
            w.attribute("token", "t", false, "tok");
            w.attribute("asset", "a", false, "textures/a b.png");
        });

        assertDefault(reader, "b", true, true);
        assertDefault(reader, "i", NEGATIVE, true);
        assertDefault(reader, "c", UCHAR_VALUE, true);
        assertDefault(reader, "u", UINT_VALUE, true);
        assertDefault(reader, "f", FLOAT_TENTH, true);
        assertDefault(reader, "s", "hello", true);
        assertDefault(reader, "t", "tok", true);
        assertDefault(reader, "a", "textures/a b.png", true);
        assertEquals(USDCTestReader.TYPE_STRING, USDCTestReader.typeOf(rep(reader, "s")));
        assertEquals(USDCTestReader.TYPE_ASSET, USDCTestReader.typeOf(rep(reader, "a")));
        assertEquals(1, reader.getStringCount());
    }

    /**
     * Checks that 64-bit integers are inlined only when they fit 32 bits, and doubles when they are exact floats.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenWideNumbers_inlinesOnlyTheOnesThatFit() throws Exception {
        final var reader = readMesh(w -> {
            w.attribute("int64", "small", false, (long) NEGATIVE);
            w.attribute("int64", "big", false, BIG_INTEGER);
            w.attribute("uint64", "usmall", false, 1L);
            w.attribute("uint64", "ubig", false, BIG_INTEGER);
            w.attribute("double", "exact", false, HALF);
            w.attribute("double", "inexact", false, TENTH);
            w.attribute("double", "fromInteger", false, 2);
        });

        assertDefault(reader, "small", (long) NEGATIVE, true);
        assertDefault(reader, "big", BIG_INTEGER, false);
        assertDefault(reader, "usmall", 1L, true);
        assertDefault(reader, "ubig", BIG_INTEGER, false);
        assertDefault(reader, "exact", HALF, true);
        assertDefault(reader, "inexact", TENTH, false);
        assertDefault(reader, "fromInteger", 2.0, true);
    }

    /**
     * Checks vectors: inlined when all the components are small integers, else written out of line, and that
     * doubles and floats are accepted for each type.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenTuples_inlinesSmallIntegersOnly() throws Exception {
        final var reader = readMesh(w -> {
            w.attribute("float3", "small", false, new float[]{-3, 100, 127});
            w.attribute("float3", "large", false, new float[]{-3, 100, 128});
            w.attribute("float3", "fraction", false, new float[]{0.5f, 0, 0});
            w.attribute("color3f", "color", false, new double[]{1, 2, 3});
            w.attribute("float2", "pair", false, new float[]{1, 1});
            w.attribute("float4", "quad", false, new float[]{0, 0, 0, 1});
            w.attribute("double3", "wide", false, new double[]{1.5, 2, 3});
            w.attribute("double3", "wideSmall", false, new float[]{1, 2, 3});
            w.attribute("texCoord2f", "uv", false, new float[]{0, 1});
        });

        assertDefault(reader, "small", new float[]{-3, 100, 127}, true);
        assertDefault(reader, "large", new float[]{-3, 100, 128}, false);
        assertDefault(reader, "fraction", new float[]{0.5f, 0, 0}, false);
        assertDefault(reader, "color", new float[]{1, 2, 3}, true);
        assertDefault(reader, "pair", new float[]{1, 1}, true);
        assertDefault(reader, "quad", new float[]{0, 0, 0, 1}, true);
        assertDefault(reader, "wide", new double[]{1.5, 2, 3}, false);
        assertDefault(reader, "wideSmall", new double[]{1, 2, 3}, true);
        assertDefault(reader, "uv", new float[]{0, 1}, true);
    }

    /**
     * Checks matrices: inlined only when they are diagonal with small integers.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenMatrices_inlinesDiagonalOnes() throws Exception {
        final var identity = new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        final var translation = new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 3, 1};
        final var reader = readMesh(w -> {
            w.attribute("matrix4d", "identity", false, identity);
            w.attribute("matrix4d", "translation", false, translation);
            w.attribute("matrix4d", "scale", false, new double[]{HALF, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1});
            w.attribute("matrix3d", "three", false, new double[]{2, 0, 0, 0, 3, 0, 0, 0, 4});
            w.attribute("matrix2d", "two", false, new double[]{1, 2, 0, 1});
        });

        assertDefault(reader, "identity", identity, true);
        assertDefault(reader, "translation", translation, false);
        assertDefault(reader, "scale", new double[]{HALF, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}, false);
        assertDefault(reader, "three", new double[]{2, 0, 0, 0, 3, 0, 0, 0, 4}, true);
        assertDefault(reader, "two", new double[]{1, 2, 0, 1}, false);
        assertEquals(MATRIX, ((double[]) reader.find(MESH_PATH + ".translation").get("default")).length);
    }

    /**
     * Checks small arrays of every supported kind, empty ones and arrays of tokens, strings and assets.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenSmallArrays_writesThemRawAndAligned() throws Exception {
        final var reader = readMesh(w -> {
            w.attribute("int[]", "ints", false, new int[]{1, 2, 3});
            w.attribute("uint[]", "uints", false, new int[]{1, 2});
            w.attribute("float[]", "floats", false, new float[]{FLOAT_TENTH, 2});
            w.attribute("double[]", "doubles", false, new double[]{1, 2.5});
            w.attribute("float3[]", "vectors", false, new float[]{1, 2, 3, 4, 5, 6});
            w.attribute("point3d[]", "wide", false, new double[]{1, 2, 3});
            w.attribute("int2[]", "pairs", false, new int[]{1, 2, 3, 4});
            w.attribute("token[]", "tokens", true, new String[]{"a", "b", "a"});
            w.attribute("string[]", "strings", false, new String[]{"x", "y"});
            w.attribute("asset[]", "assets", false, new String[]{"x y.png", "b"});
            w.attribute("int[]", "none", false, new int[0]);
            w.attribute("float3[]", "noVectors", false, new float[0]);
            w.attribute("token[]", "noTokens", false, new String[0]);
            w.attribute("double[]", "noDoubles", false, new double[0]);
        });

        assertDefaultArray(reader, "ints", new int[]{1, 2, 3});
        assertDefaultArray(reader, "uints", new int[]{1, 2});
        assertDefaultArray(reader, "floats", new float[]{FLOAT_TENTH, 2});
        assertDefaultArray(reader, "doubles", new double[]{1, 2.5});
        assertDefaultArray(reader, "vectors", new float[]{1, 2, 3, 4, 5, 6});
        assertDefaultArray(reader, "wide", new double[]{1, 2, 3});
        assertDefaultArray(reader, "pairs", new int[]{1, 2, 3, 4});
        assertDefaultArray(reader, "tokens", new String[]{"a", "b", "a"});
        assertDefaultArray(reader, "strings", new String[]{"x", "y"});
        assertDefaultArray(reader, "assets", new String[]{"x y.png", "b"});
        assertDefaultArray(reader, "none", new int[0]);
        assertDefaultArray(reader, "noVectors", new float[0]);
        assertDefaultArray(reader, "noTokens", new String[0]);
        assertDefaultArray(reader, "noDoubles", new double[0]);
        assertEquals(0, USDCTestReader.payloadOf(rep(reader, "none")));
        assertFalse(USDCTestReader.isInlined(rep(reader, "none")));
    }

    /**
     * Checks that equal small values and arrays are written once.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenEqualValuesRepeat_writesThemOnce() throws Exception {
        final var reader = readMesh(w -> {
            w.attribute("double", "a", false, TENTH);
            w.attribute("double", "b", false, TENTH);
            w.attribute("float3[]", "c", false, new float[]{1, 2, 3});
            w.attribute("float3[]", "d", false, new float[]{1, 2, 3});
            w.attribute("float3[]", "e", false, new float[]{1, 2, 4});
        });

        assertEquals(rep(reader, "a"), rep(reader, "b"));
        assertEquals(rep(reader, "c"), rep(reader, "d"));
        assertTrue(rep(reader, "c") != rep(reader, "e"));
    }

    /**
     * Checks an array that is too large to be compared with the others: it is aligned and read back.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenArrayIsOverTheComparisonLimit_writesItAligned() throws Exception {
        final var values = new float[OVER_DEDUP_FLOATS * 3];
        for (var i = 0; i < values.length; i++) {
            values[i] = i;
        }
        final var reader = readMesh(w -> {
            w.attribute("int", "x", false, 1);
            w.attribute("float3[]", "large", false, values);
        });

        assertDefaultArray(reader, "large", values);
        assertEquals(0, USDCTestReader.payloadOf(rep(reader, "large")) % ALIGNMENT);
    }

    /**
     * Checks that values that do not fit their type are rejected.
     *
     * @param type  USD type.
     * @param value value that does not fit.
     * @throws Exception if an error occurs.
     */
    @ParameterizedTest
    @MethodSource("invalidValues")
    void attribute_whenValueDoesNotFitTheType_throwsIllegalArgumentException(final String type, final Object value)
            throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

            assertThrows(IllegalArgumentException.class, () -> writer.attribute(type, "x", false, value));
        }
    }

    /**
     * Checks that numbers that are not finite are rejected.
     *
     * @param type  USD type.
     * @param value value that is not finite.
     * @throws Exception if an error occurs.
     */
    @ParameterizedTest
    @MethodSource("notFiniteValues")
    void attribute_whenNumberIsNotFinite_throwsGeometryDataException(final String type, final Object value)
            throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

            assertThrows(GeometryDataException.class, () -> writer.attribute(type, "x", false, value));
        }
    }

    /**
     * Checks that a property cannot be repeated in a prim, and that names with brackets are rejected.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenPropertyRepeatsOrNameHasBrackets_throwsIllegalArgumentException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);
            writer.attribute("int", "x", false, 1);

            assertThrows(IllegalArgumentException.class, () -> writer.attribute("int", "x", false, 2));
            assertThrows(IllegalArgumentException.class, () -> writer.attribute("int", "y[]", false, 2));
        }
    }

    /**
     * Checks that a text with a NUL character, which a crate token cannot hold, is rejected.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenTextHasNul_throwsIllegalArgumentException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

            assertThrows(IllegalArgumentException.class, () -> writer.attribute("string", "x", false, "a\0b"));
        }
    }

    /**
     * Checks that texts are written as UTF-8, and that an unpaired surrogate becomes U+FFFD as in the text layer.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void attribute_whenTextHasNonAsciiCharacters_writesUtf8() throws Exception {
        final var text = "caf\u00e9 \u20ac \ud83d\ude00 \ud800";
        final var reader = readMesh(w -> w.attribute("string", "s", false, text));

        assertEquals("caf\u00e9 \u20ac \ud83d\ude00 \ufffd", reader.find(MESH_PATH + ".s").get("default"));
    }

    /**
     * Checks an array of floats: the value, the interpolation and the alignment, even after other data.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void floatArray_whenInterpolationIsGiven_writesRawAlignedArray() throws Exception {
        final var points = new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 1.5f, 1, FLOAT_TENTH};
        final var reader = readMesh(w -> {
            w.attribute("bool", "flag", false, true);
            w.floatArray("point3f[]", "points", VECTOR_SIZE, points, points.length, null);
            w.floatArray("normal3f[]", "normals", VECTOR_SIZE, points, points.length - VECTOR_SIZE, "vertex");
            w.floatArray("float[]", "widths", 1, points, 2, "constant");
        });

        assertEquals(List.of("custom", "typeName", "variability", "default"),
                new ArrayList<>(reader.find(MESH_PATH + ".points").fields().keySet()));
        assertDefaultArray(reader, "points", points);
        assertDefaultArray(reader, "normals", Arrays.copyOf(points, points.length - 3));
        assertDefaultArray(reader, "widths", new float[]{0, 0});
        assertEquals(List.of("custom", "typeName", "variability", "default", "interpolation"),
                new ArrayList<>(reader.find(MESH_PATH + ".normals").fields().keySet()));
        assertEquals("vertex", reader.find(MESH_PATH + ".normals").get("interpolation"));
        assertEquals("point3f[]", reader.find(MESH_PATH + ".points").get("typeName"));
        assertEquals(USDCTestReader.TYPE_FLOAT, USDCTestReader.typeOf(rep(reader, "widths")));
        assertTrue(USDCTestReader.isArray(rep(reader, "points")));
        assertFalse(USDCTestReader.isCompressed(rep(reader, "points")));
        assertEquals(0, USDCTestReader.payloadOf(rep(reader, "points")) % ALIGNMENT);
        assertEquals(0, USDCTestReader.payloadOf(rep(reader, "normals")) % ALIGNMENT);
        assertEquals(0, USDCTestReader.payloadOf(rep(reader, "widths")) % ALIGNMENT);
    }

    /**
     * Checks an array of floats larger than 64 KB written through a very small block, and that the array of the
     * caller is not kept.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void floatArray_whenArrayIsOver64KbAndBlockIsSmall_readsBackEveryValue() throws Exception {
        final var random = new Random(SEED);
        final var values = new float[LARGE_FLOATS * 3];
        for (var i = 0; i < values.length; i++) {
            values[i] = random.nextFloat();
        }
        final var reader = new USDCTestReader(write(SMALL_BUFFER,
                inMesh(w -> w.floatArray("point3f[]", "points", 3, values, values.length, null))));

        assertDefaultArray(reader, "points", values);
    }

    /**
     * Checks that an empty array of floats is inlined as empty.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void floatArray_whenCountIsZero_writesEmptyArray() throws Exception {
        final var reader = readMesh(w -> w.floatArray("point3f[]", "points", VECTOR_SIZE, new float[0], 0, null));

        assertDefaultArray(reader, "points", new float[0]);
    }

    /**
     * Checks the arguments of {@code floatArray}.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void floatArray_whenArgumentsAreInvalid_throwsIllegalArgumentException() throws Exception {
        final var values = new float[]{1, 2, 3, 4};
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

            assertThrows(IllegalArgumentException.class,
                    () -> writer.floatArray("point3f[]", "a", VECTOR_SIZE, values, OVER_COUNT, null));
            assertThrows(IllegalArgumentException.class,
                    () -> writer.floatArray("point3f[]", "a", VECTOR_SIZE, values, LARGE_COUNT, null));
            assertThrows(IllegalArgumentException.class,
                    () -> writer.floatArray("point3f[]", "a", VECTOR_SIZE, values, NEGATIVE_COUNT, null));
            assertThrows(IllegalArgumentException.class,
                    () -> writer.floatArray("point3f[]", "a", 0, values, 0, null));
            assertThrows(IllegalArgumentException.class,
                    () -> writer.floatArray("point3f", "a", VECTOR_SIZE, values, VECTOR_SIZE, null));
            assertThrows(IllegalArgumentException.class,
                    () -> writer.floatArray("point3f[]", "a", 2, values, 2, null));
            assertThrows(IllegalArgumentException.class,
                    () -> writer.floatArray("point3d[]", "a", VECTOR_SIZE, values, VECTOR_SIZE, null));
            assertThrows(IllegalArgumentException.class,
                    () -> writer.floatArray("nonsense[]", "a", VECTOR_SIZE, values, VECTOR_SIZE, null));
        }
    }

    /**
     * Checks that a float array with a value that is not finite is rejected.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void floatArray_whenValueIsNotFinite_throwsGeometryDataException() throws Exception {
        final var values = new float[]{1, Float.POSITIVE_INFINITY, 3};
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

            assertThrows(GeometryDataException.class,
                    () -> writer.floatArray("point3f[]", "a", VECTOR_SIZE, values, VECTOR_SIZE, null));
        }
    }

    /**
     * Checks that only the first {@code count} values of an array of floats are used.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void floatArray_whenArrayIsLongerThanCount_ignoresTheRest() throws Exception {
        final var values = new float[]{1, 2, 3, Float.NaN, Float.NaN, Float.NaN};
        final var reader = readMesh(w -> w.floatArray("point3f[]", "points", VECTOR_SIZE, values, VECTOR_SIZE, null));

        assertDefaultArray(reader, "points", new float[]{1, 2, 3});
    }

    /**
     * Checks that integer arrays are raw by default, even when they are long.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void intArray_whenCompressionIsNotEnabled_writesRawIntegers() throws Exception {
        final var values = range(COMPRESSED_COUNT * RANGE);
        final var reader = readMesh(w -> w.intArray("faceVertexIndices", values, values.length));

        assertEquals(USDFormat.TYPE_INT_ARRAY, reader.find(MESH_PATH + ".faceVertexIndices").get("typeName"));
        assertEquals(List.of("custom", "typeName", "variability", "default"),
                new ArrayList<>(reader.find(MESH_PATH + ".faceVertexIndices").fields().keySet()));
        assertArrayEquals(values, (int[]) reader.find(MESH_PATH + ".faceVertexIndices").get("default"));
        assertFalse(USDCTestReader.isCompressed(rep(reader, "faceVertexIndices")));
        assertEquals(0, USDCTestReader.payloadOf(rep(reader, "faceVertexIndices")) % ALIGNMENT);
    }

    /**
     * Checks that integer arrays of 16 elements or more are compressed when it is enabled and the array is under
     * the limit, and that shorter ones, and those over the limit, are raw.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void intArray_whenCompressionIsEnabled_compressesOnlyAcceptedArrays() throws Exception {
        final var compressed = range(COMPRESSED_COUNT);
        final var shorter = range(UNCOMPRESSED_COUNT);
        final var over = range(COMPRESSED_COUNT + 1);
        final var reader = new USDCTestReader(write(USDCLayerWriter.DEFAULT_BUFFER_SIZE, COMPRESSED_COUNT, inMesh(w -> {
            w.intArray("a", compressed, compressed.length);
            w.intArray("b", shorter, shorter.length);
            w.intArray("c", over, over.length);
            w.intArray("d", new int[0], 0);
        })));

        assertTrue(USDCTestReader.isCompressed(rep(reader, "a")));
        assertArrayEquals(compressed, (int[]) reader.find(MESH_PATH + ".a").get("default"));
        assertFalse(USDCTestReader.isCompressed(rep(reader, "b")));
        assertArrayEquals(shorter, (int[]) reader.find(MESH_PATH + ".b").get("default"));
        assertFalse(USDCTestReader.isCompressed(rep(reader, "c")));
        assertArrayEquals(over, (int[]) reader.find(MESH_PATH + ".c").get("default"));
        assertEquals(0, ((int[]) reader.find(MESH_PATH + ".d").get("default")).length);
    }

    /**
     * Checks a large compressed array of integers, written through a small block.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void intArray_whenLargeArrayIsCompressed_readsBackEveryValue() throws Exception {
        final var random = new Random(SEED);
        final var values = new int[LARGE_FACES * 3];
        for (var i = 0; i < values.length; i++) {
            values[i] = random.nextInt(LARGE_FACES);
        }
        final var reader = new USDCTestReader(write(SMALL_BUFFER, COMPRESSED_LIMIT * 2,
                inMesh(w -> w.intArray("faceVertexIndices", values, values.length))));

        assertTrue(USDCTestReader.isCompressed(rep(reader, "faceVertexIndices")));
        assertArrayEquals(values, (int[]) reader.find(MESH_PATH + ".faceVertexIndices").get("default"));
    }

    /**
     * Checks that only the first {@code count} integers are written.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void intArray_whenCountIsInvalid_throwsIllegalArgumentException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

            assertThrows(IllegalArgumentException.class, () -> writer.intArray("a", new int[]{1, 2}, VECTOR_SIZE));
            assertThrows(IllegalArgumentException.class, () -> writer.intArray("a", new int[]{1, 2}, -1));
        }
    }

    /**
     * Checks arrays of equal integers: raw under 16 elements, compressed from 16 on without building the array.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void constantIntArray_whenCountIsAroundTheCompressionLimit_writesRawOrCompressed() throws Exception {
        final var reader = readMesh(w -> {
            w.constantIntArray("raw", VECTOR_SIZE, UNCOMPRESSED_COUNT);
            w.constantIntArray("compressed", VECTOR_SIZE, COMPRESSED_COUNT);
            w.constantIntArray("empty", VECTOR_SIZE, 0);
            w.constantIntArray("one", 2, 1);
        });

        assertFalse(USDCTestReader.isCompressed(rep(reader, "raw")));
        assertArrayEquals(constant(VECTOR_SIZE, UNCOMPRESSED_COUNT),
                (int[]) reader.find(MESH_PATH + ".raw").get("default"));
        assertTrue(USDCTestReader.isCompressed(rep(reader, "compressed")));
        assertArrayEquals(constant(VECTOR_SIZE, COMPRESSED_COUNT),
                (int[]) reader.find(MESH_PATH + ".compressed").get("default"));
        assertEquals(0, ((int[]) reader.find(MESH_PATH + ".empty").get("default")).length);
        assertArrayEquals(new int[]{2}, (int[]) reader.find(MESH_PATH + ".one").get("default"));
    }

    /**
     * Checks a very large constant array: it is written compressed without an array in the heap.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void constantIntArray_whenCountIsLarge_readsBackEveryValue() throws Exception {
        final var reader = new USDCTestReader(write(SMALL_BUFFER,
                inMesh(w -> w.constantIntArray("faceVertexCounts", 3, LARGE_FACES))));

        assertTrue(USDCTestReader.isCompressed(rep(reader, "faceVertexCounts")));
        assertArrayEquals(constant(VECTOR_SIZE, LARGE_FACES),
                (int[]) reader.find(MESH_PATH + ".faceVertexCounts").get("default"));
    }

    /**
     * Checks that the count of a constant array cannot be negative.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void constantIntArray_whenCountIsNegative_throwsIllegalArgumentException() throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

            assertThrows(IllegalArgumentException.class, () -> writer.constantIntArray("a", 1, -1));
        }
    }

    /**
     * Checks a connection, including a target that does not exist as a prim in the layer.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void connection_whenTargetIsGiven_writesConnectionPaths() throws Exception {
        final var reader = readMesh(w -> {
            w.connection("token", "outputs:surface", "/Root/Mat/Shader.outputs:surface");
            w.connection("float", "inputs:x", "/Root/m.other");
        });

        final var spec = reader.find(MESH_PATH + ".outputs:surface");
        assertEquals(List.of("custom", "typeName", "variability", "connectionPaths"),
                new ArrayList<>(spec.fields().keySet()));
        final var connections = (USDCTestReader.ListOp) spec.get("connectionPaths");
        assertEquals(BIT_WIDTH, connections.bits());
        assertEquals(List.of("/Root/Mat/Shader.outputs:surface"), connections.items());
        assertFalse(USDCTestReader.isInlined(spec.reps().get("connectionPaths")));
        assertEquals(USDCTestReader.TYPE_PATH_LIST_OP, USDCTestReader.typeOf(spec.reps().get("connectionPaths")));
        assertTrue(reader.getPaths().contains("/Root/Mat"));
        assertTrue(reader.getPaths().contains("/Root/Mat/Shader.outputs:surface"));
        assertNull(reader.find("/Root/Mat"));
        assertNull(reader.find("/Root/Mat/Shader.outputs:surface"));
        assertEquals(List.of("outputs:surface", "inputs:x"), reader.find(MESH_PATH).get("properties"));
    }

    /**
     * Checks an attribute declared without value.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void declaration_whenTypeAndName_writesAttributeWithoutDefault() throws Exception {
        final var reader = readMesh(w -> w.declaration("float3", "outputs:rgb"));

        final var spec = reader.find(MESH_PATH + ".outputs:rgb");
        assertEquals(List.of("custom", "typeName", "variability"), new ArrayList<>(spec.fields().keySet()));
        assertEquals("float3", spec.get("typeName"));
        assertEquals(List.of("outputs:rgb"), reader.find(MESH_PATH).get("properties"));
    }

    /**
     * Checks a relationship.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void relationship_whenTargetIsGiven_writesTargetPaths() throws Exception {
        final var reader = readMesh(w -> w.relationship("material:binding", "/Root/Mat"));

        final var spec = reader.find(MESH_PATH + ".material:binding");
        assertEquals(USDCTestReader.SPEC_RELATIONSHIP, spec.type());
        assertEquals(List.of("variability", "targetPaths"), new ArrayList<>(spec.fields().keySet()));
        assertEquals("uniform", spec.get("variability"));
        final var targets = (USDCTestReader.ListOp) spec.get("targetPaths");
        assertEquals(BIT_WIDTH, targets.bits());
        assertEquals(List.of("/Root/Mat"), targets.items());
        assertEquals(List.of("material:binding"), reader.find(MESH_PATH).get("properties"));
    }

    /**
     * Checks that a target defined later as a prim reuses the path that was already added for it.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void relationship_whenTargetIsDefinedLater_reusesItsPath() throws Exception {
        final var reader = read(w -> {
            w.begin(ROOT, UNIT, USDUpAxis.Y);
            w.beginPrim("Xform", ROOT, USDLayerWriter.PrimOptions.NONE);
            w.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);
            w.relationship("material:binding", "/Root/Mat");
            w.connection("token", "outputs:surface", "/Root/m.later");
            w.attribute("int", "other", false, 1);
            w.attribute("int", "later", false, 1);
            w.endPrim();
            w.beginPrim("Scope", "n", USDLayerWriter.PrimOptions.NONE);
            w.endPrim();
            w.beginPrim("Material", "Mat", USDLayerWriter.PrimOptions.NONE);
            w.endPrim();
            w.endPrim();
            w.end();
        });

        assertEquals(List.of("m", "n", "Mat"), reader.find("/Root").get("primChildren"));
        assertEquals(List.of("material:binding", "outputs:surface", "other", "later"),
                reader.find("/Root/m").get("properties"));
        assertEquals(1, reader.getPaths().stream().filter("/Root/Mat"::equals).count());
        assertNotNull(reader.find("/Root/Mat"));
    }

    /**
     * Checks that the paths of the targets must be absolute and made of valid names.
     *
     * @param path invalid path.
     * @throws Exception if an error occurs.
     */
    @ParameterizedTest
    @MethodSource("invalidPaths")
    void relationship_whenPathIsInvalid_throwsIllegalArgumentException(final String path) throws Exception {
        try (var writer = new USDCLayerWriter(newFile())) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

            assertThrows(IllegalArgumentException.class, () -> writer.relationship("r", path));
            assertThrows(IllegalArgumentException.class, () -> writer.connection("token", "c", path));
        }
    }

    /**
     * Checks that the layer cannot end while a prim is open, nor be used after it ends or is closed.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void end_whenPrimIsOpenOrLayerHasEnded_throwsIllegalStateException() throws Exception {
        final var writer = new USDCLayerWriter(newFile());
        writer.begin(ROOT, UNIT, USDUpAxis.Y);
        writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

        assertThrows(IllegalStateException.class, writer::end);

        writer.endPrim();
        writer.end();

        assertThrows(IllegalStateException.class, writer::end);
        assertThrows(IllegalStateException.class,
                () -> writer.beginPrim("Mesh", "n", USDLayerWriter.PrimOptions.NONE));

        writer.close();
        writer.close();

        assertThrows(IllegalStateException.class, writer::endPrim);
    }

    /**
     * Checks that the length is that of the file, before and after it is closed.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void getLength_whenLayerHasEnded_isTheSizeOfTheFile() throws Exception {
        final var file = newFile();
        final long length;
        try (var writer = new USDCLayerWriter(file, SMALL_BUFFER)) {
            assertEquals(0, writer.getLength());
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
            assertEquals(USDFormat.USDC_HEADER_SIZE, writer.getLength());
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);
            writer.floatArray("point3f[]", "points", VECTOR_SIZE, new float[]{1, 2, 3}, VECTOR_SIZE, null);
            writer.endPrim();
            writer.end();
            length = writer.getLength();
        }

        assertEquals(file.length(), length);
    }

    /**
     * Checks that closing a layer that did not end still closes the file, and that an existing file is truncated.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void close_whenLayerDidNotEnd_closesTheFileAndTruncatesIt() throws Exception {
        final var file = newFile();
        Files.write(file.toPath(), new byte[LARGE_FACES]);

        try (var writer = new USDCLayerWriter(file)) {
            writer.begin(ROOT, UNIT, USDUpAxis.Y);
        }

        assertEquals(USDFormat.USDC_HEADER_SIZE, file.length());
    }

    /**
     * Checks that the same calls give the same bytes, whatever the size of the block of the writer.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void end_whenSameCallsAreWrittenTwice_givesEqualBytes() throws Exception {
        final var first = write(USDCLayerWriter.DEFAULT_BUFFER_SIZE, USDCLayerWriterTest::everything);
        final var second = write(SMALL_BUFFER, USDCLayerWriterTest::everything);
        final var third = write(USDCLayerWriter.DEFAULT_BUFFER_SIZE, USDCLayerWriterTest::everything);

        assertArrayEquals(first, second);
        assertArrayEquals(first, third);
    }

    /**
     * Checks 10000 prims, each with properties: nothing is lost or mixed up.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void end_whenThereAreManyPrims_readsBackEverySpec() throws Exception {
        final var reader = read(w -> {
            w.begin(ROOT, UNIT, USDUpAxis.Y);
            w.beginPrim("Xform", ROOT, USDLayerWriter.PrimOptions.NONE);
            for (var i = 0; i < MANY_PRIMS; i++) {
                w.beginPrim("Mesh", "m" + i, USDLayerWriter.PrimOptions.NONE);
                w.constantIntArray("faceVertexCounts", VECTOR_SIZE, 1);
                w.attribute("int", "index", false, i);
                w.endPrim();
            }
            w.endPrim();
            w.end();
        });

        assertEquals(1 + 1 + MANY_PRIMS * 3, reader.getSpecs().size());
        assertEquals(1 + 1 + MANY_PRIMS * 3, reader.getPaths().size());
        final var children = (List<?>) reader.find("/Root").get("primChildren");
        assertEquals(MANY_PRIMS, children.size());
        assertEquals("m0", children.get(0));
        assertEquals("m" + (MANY_PRIMS - 1), children.get(MANY_PRIMS - 1));
        assertEquals(MANY_PRIMS - 1, reader.find("/Root/m" + (MANY_PRIMS - 1) + ".index").get("default"));
        assertEquals(MESH_INDEX, reader.find("/Root/m5.index").get("default"));
        assertTrue(reader.getFieldCount() < MANY_PRIMS + FEW_FIELDS);
    }

    /**
     * Checks that the same calls give, in the layer of crate and in the text layer, the same prims and properties
     * with the same types.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void end_whenSameCallsAreWrittenAsText_givesTheSamePrimsAndProperties() throws Exception {
        final var reader = read(USDCLayerWriterTest::everything);
        final var out = new ByteArrayOutputStream();
        try (var text = new USDALayerWriter(out)) {
            everything(text);
        }

        final var expected = textSpecs(out.toString(StandardCharsets.UTF_8));
        final var actual = new ArrayList<String>();
        for (final var spec : reader.getSpecs()) {
            if (spec.type() == USDCTestReader.SPEC_PRIM) {
                actual.add(spec.path() + " " + spec.get("typeName"));
            } else if (spec.type() == USDCTestReader.SPEC_ATTRIBUTE) {
                actual.add(spec.path() + " " + (spec.get("variability").equals("uniform") ? "uniform " : "")
                        + spec.get("typeName"));
            } else if (spec.type() == USDCTestReader.SPEC_RELATIONSHIP) {
                actual.add(spec.path() + " rel");
            }
        }
        assertEquals(new TreeSet<>(expected), new TreeSet<>(actual));
        assertEquals(expected.size(), actual.size());
        assertTrue(expected.contains("/Root/m.points point3f[]"));
    }

    /**
     * Makes arguments of values that do not fit their type.
     *
     * @return arguments: type and value.
     */
    private static Stream<Arguments> invalidValues() {
        return Stream.of(
                Arguments.of("bool", 1),
                Arguments.of("int", "1"),
                Arguments.of("int", DOUBLE_VALUE),
                Arguments.of("int", BIG_INTEGER),
                Arguments.of("uchar", UCHAR_OVERFLOW),
                Arguments.of("uchar", -1),
                Arguments.of("uint", -1),
                Arguments.of("uint", BIG_INTEGER),
                Arguments.of("uint64", -1L),
                Arguments.of("int64", FLOAT_VALUE),
                Arguments.of("float", "x"),
                Arguments.of("double", "x"),
                Arguments.of("string", 1),
                Arguments.of("token", 1),
                Arguments.of("asset", 1),
                Arguments.of("float3", new float[]{1, 2}),
                Arguments.of("float3", new int[]{1, 2, 3}),
                Arguments.of("float3", 1),
                Arguments.of("matrix4d", new double[]{1, 2}),
                Arguments.of("int3", new int[]{1, 2, 3}),
                Arguments.of("half", 1),
                Arguments.of("unknown", 1),
                Arguments.of("int[]", new float[]{1}),
                Arguments.of("int[]", "x"),
                Arguments.of("int2[]", new int[]{1, 2, 3}),
                Arguments.of("float3[]", new float[]{1, 2}),
                Arguments.of("float3[]", new int[]{1, 2, 3}),
                Arguments.of("token[]", new int[]{1}),
                Arguments.of("bool[]", new int[]{1}),
                Arguments.of("int64[]", new int[]{1}));
    }

    /**
     * Makes arguments of values that are not finite.
     *
     * @return arguments: type and value.
     */
    private static Stream<Arguments> notFiniteValues() {
        return Stream.of(
                Arguments.of("float", Float.NaN),
                Arguments.of("double", Double.POSITIVE_INFINITY),
                Arguments.of("float3", new float[]{1, Float.NaN, 3}),
                Arguments.of("double3", new double[]{1, 2, Double.NEGATIVE_INFINITY}),
                Arguments.of("float[]", new float[]{1, Float.NaN}),
                Arguments.of("double[]", new double[]{Double.NaN}));
    }

    /**
     * Makes arguments of paths that are not valid.
     *
     * @return paths.
     */
    private static Stream<Arguments> invalidPaths() {
        return Stream.of(Arguments.of((String) null), Arguments.of(""), Arguments.of("/"), Arguments.of("Root/a"),
                Arguments.of("/Root//a"), Arguments.of("/Root/a b"), Arguments.of("/Root/1a"),
                Arguments.of("/Root.a b"), Arguments.of("/Root."), Arguments.of("/Root/a."));
    }

    /**
     * Writes the calls of a scene to a file with the default block and without compression of integer arrays.
     *
     * @param scene calls.
     * @return the bytes of the file.
     * @throws Exception if an error occurs.
     */
    private byte[] write(final Scene scene) throws Exception {
        return write(USDCLayerWriter.DEFAULT_BUFFER_SIZE, scene);
    }

    /**
     * Writes the calls of a scene to a file.
     *
     * @param bufferSize size of the block of the writer.
     * @param scene      calls.
     * @return the bytes of the file.
     * @throws Exception if an error occurs.
     */
    private byte[] write(final int bufferSize, final Scene scene) throws Exception {
        return write(bufferSize, 0, scene);
    }

    /**
     * Writes the calls of a scene to a file.
     *
     * @param bufferSize size of the block of the writer.
     * @param limit      largest array of integers that is compressed.
     * @param scene      calls.
     * @return the bytes of the file.
     * @throws Exception if an error occurs.
     */
    private byte[] write(final int bufferSize, final int limit, final Scene scene) throws Exception {
        final var file = newFile();
        try (var writer = new USDCLayerWriter(file, bufferSize)) {
            writer.setCompressedIntArrayLimit(limit);
            scene.apply(writer);
        }
        return Files.readAllBytes(file.toPath());
    }

    /**
     * Writes the calls of a scene and decodes the file.
     *
     * @param scene calls.
     * @return the reader of the file.
     * @throws Exception if an error occurs.
     */
    private USDCTestReader read(final Scene scene) throws Exception {
        return new USDCTestReader(write(scene));
    }

    /**
     * Writes the calls of a scene inside the mesh {@code /Root/m} and decodes the file.
     *
     * @param scene calls of the properties.
     * @return the reader of the file.
     * @throws Exception if an error occurs.
     */
    private USDCTestReader readMesh(final Scene scene) throws Exception {
        return read(inMesh(scene));
    }

    /**
     * Makes a scene that wraps another in the layer, the root prim and the mesh {@code /Root/m}.
     *
     * @param body calls of the properties.
     * @return the scene.
     */
    private static Scene inMesh(final Scene body) {
        return w -> {
            w.begin(ROOT, UNIT, USDUpAxis.Y);
            w.beginPrim("Xform", ROOT, USDLayerWriter.PrimOptions.NONE);
            w.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);
            body.apply(w);
            w.endPrim();
            w.endPrim();
            w.end();
        };
    }

    /**
     * Creates the path of a new file in the temporary folder.
     *
     * @return a file that does not exist yet.
     */
    private File newFile() {
        try {
            return Files.createTempFile(tempDir.toPath(), "layer", ".usdc").toFile();
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Gets the value representation of the default of a property of the mesh.
     *
     * @param reader reader of the file.
     * @param name   name of the property.
     * @return value representation.
     */
    private static long rep(final USDCTestReader reader, final String name) {
        return reader.find(MESH_PATH + "." + name).reps().get("default");
    }

    /**
     * Checks the default value of a property of the mesh and whether it is inlined.
     *
     * @param reader   reader of the file.
     * @param name     name of the property.
     * @param expected expected value.
     * @param inlined  true if it must be inlined.
     */
    private static void assertDefault(final USDCTestReader reader, final String name, final Object expected,
                                      final boolean inlined) {
        final var spec = reader.find(MESH_PATH + "." + name);
        final var actual = spec.get("default");
        switch (expected) {
            case float[] floats -> assertArrayEquals(floats, (float[]) actual);
            case double[] doubles -> assertArrayEquals(doubles, (double[]) actual);
            default -> assertEquals(expected, actual);
        }
        assertEquals(inlined, USDCTestReader.isInlined(spec.reps().get("default")), name);
        assertFalse(USDCTestReader.isArray(spec.reps().get("default")), name);
    }

    /**
     * Checks the default value of an array property of the mesh.
     *
     * @param reader   reader of the file.
     * @param name     name of the property.
     * @param expected expected elements.
     */
    private static void assertDefaultArray(final USDCTestReader reader, final String name, final Object expected) {
        final var spec = reader.find(MESH_PATH + "." + name);
        final var actual = spec.get("default");
        switch (expected) {
            case float[] floats -> assertArrayEquals(floats, (float[]) actual, name);
            case double[] doubles -> assertArrayEquals(doubles, (double[]) actual, name);
            case int[] ints -> assertArrayEquals(ints, (int[]) actual, name);
            default -> assertArrayEquals((String[]) expected, (String[]) actual, name);
        }
        assertTrue(USDCTestReader.isArray(spec.reps().get("default")), name);
    }

    /**
     * Makes consecutive integers.
     *
     * @param count number of integers.
     * @return 0, 1, 2...
     */
    private static int[] range(final int count) {
        final var result = new int[count];
        for (var i = 0; i < count; i++) {
            result[i] = i;
        }
        return result;
    }

    /**
     * Makes an array of equal integers.
     *
     * @param value value.
     * @param count number of integers.
     * @return the array.
     */
    private static int[] constant(final int value, final int count) {
        final var result = new int[count];
        Arrays.fill(result, value);
        return result;
    }

    /**
     * Makes the calls that use every method of the writer.
     *
     * @param w writer.
     * @throws IOException           if an error occurs.
     * @throws GeometryDataException if an error occurs.
     */
    private static void everything(final USDLayerWriter w) throws IOException, GeometryDataException {
        w.begin(ROOT, SMALL_UNIT, USDUpAxis.Z);
        w.beginPrim("Xform", ROOT, new USDLayerWriter.PrimOptions("component", null, null));
        w.beginPrim("Material", "Mat", USDLayerWriter.PrimOptions.NONE);
        w.connection("token", "outputs:surface", "/Root/Mat/Shader.outputs:surface");
        w.beginPrim("Shader", "Shader", USDLayerWriter.PrimOptions.NONE);
        w.attribute("token", "info:id", true, "UsdPreviewSurface");
        w.attribute("color3f", "inputs:diffuseColor", false, new float[]{0.8f, 0.5f, 0.25f});
        w.attribute("float", "inputs:roughness", false, ROUGHNESS);
        w.attribute("asset", "inputs:file", false, "textures/a b.png");
        w.attribute("float2", "inputs:scale", false, new float[]{1, 1});
        w.endPrim();
        w.endPrim();
        w.beginPrim("Mesh", "m", new USDLayerWriter.PrimOptions(null, "my mesh", List.of("MaterialBindingAPI")));
        w.constantIntArray("faceVertexCounts", VECTOR_SIZE, 2);
        w.intArray("faceVertexIndices", new int[]{0, 1, 2, 2, 1, 3}, INDEX_COUNT);
        w.floatArray("point3f[]", "points", VECTOR_SIZE, new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 1.5f, 1, 0.1f},
                FLOAT_COUNT, null);
        w.floatArray("normal3f[]", "normals", VECTOR_SIZE, new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1},
                FLOAT_COUNT, "vertex");
        w.floatArray("texCoord2f[]", "primvars:st", 2, new float[]{0, 0, 1, 0, 0, 1, 1, 1}, TEX_COORD_FLOATS, "vertex");
        w.attribute("token", "subdivisionScheme", true, "none");
        w.attribute("bool", "doubleSided", false, true);
        w.attribute("double3", "xformOp:translate", false, new double[]{1.5, 2, 3});
        w.attribute("matrix4d", "xformOp:transform", false,
                new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 3, 1});
        w.attribute("token[]", "xformOpOrder", true, new String[]{"xformOp:transform"});
        w.attribute("float3[]", "extent", false, new float[]{0, 0, 0, 1.5f, 1, 0.1f});
        w.relationship("material:binding", "/Root/Mat");
        w.attribute("string", "note", false, "hello");
        w.attribute("int64", "big", false, BIG_INTEGER);
        w.attribute("double", "d", false, TENTH);
        w.endPrim();
        w.endPrim();
        w.end();
    }

    /**
     * Lists the prims and properties of a layer in text form (the layout written by {@link USDALayerWriter}), each
     * as its path, followed by its type for the properties.
     *
     * @param text text of the layer.
     * @return entries such as {@code /Root/m Mesh} or {@code /Root/m.points point3f[]}.
     */
    private static List<String> textSpecs(final String text) {
        final var result = new ArrayList<String>();
        final var names = new ArrayList<String>();
        final var types = new ArrayList<String>();
        var metadata = false;
        for (final var raw : text.split("\n")) {
            final var line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.equals("(")) {
                metadata = true;
            } else if (line.equals(")")) {
                metadata = false;
            } else if (line.startsWith("def ")) {
                final var parts = line.split(" ", 3);
                names.add(line.split("\"")[1]);
                types.add(parts[1]);
                metadata = line.endsWith("(");
                result.add(path(names) + " " + parts[1]);
            } else if (line.equals("}")) {
                names.remove(names.size() - 1);
                types.remove(types.size() - 1);
            } else if (!metadata && !line.equals("{")) {
                result.add(propertyEntry(path(names), line));
            }
        }
        return result;
    }

    /**
     * Makes the path of the prim that is open.
     *
     * @param names names of the open prims.
     * @return path.
     */
    private static String path(final List<String> names) {
        return "/" + String.join("/", names);
    }

    /**
     * Makes the entry of a property line.
     *
     * @param prim path of the prim.
     * @param line text of the line.
     * @return entry with the path and the type of the property.
     */
    private static String propertyEntry(final String prim, final String line) {
        final var words = line.split(" ");
        if (words[0].equals("rel")) {
            return prim + "." + words[1] + " rel";
        }
        final var uniform = words[0].equals("uniform");
        final var type = words[uniform ? 1 : 0];
        final var name = words[uniform ? 2 : 1].replace(".connect", "");
        return prim + "." + name + " " + (uniform ? "uniform " : "") + type;
    }

    /**
     * Calls of a writer.
     */
    @FunctionalInterface
    private interface Scene {

        /**
         * Calls the writer.
         *
         * @param writer writer.
         * @throws IOException           if an error occurs.
         * @throws GeometryDataException if an error occurs.
         */
        void apply(USDLayerWriter writer) throws IOException, GeometryDataException;
    }
}
