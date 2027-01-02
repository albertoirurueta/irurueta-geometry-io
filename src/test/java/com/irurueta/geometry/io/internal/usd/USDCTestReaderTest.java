/*
 * Copyright (C) 2027 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.TestFiles;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the decoder of crate files that the tests use, which is the prototype of the study of reading USDC.
 * Files named {@code usdcat-*.usdc} were converted with {@code usdcat} from the {@code authored-*.usda} file with
 * the rest of the same name.
 */
class USDCTestReaderTest {

    /**
     * Layer of a single triangle written by this library.
     */
    private static final String TRIANGLE = "usd/usdz-triangle.usdc";

    /**
     * Animated scene converted with {@code usdcat}.
     */
    private static final String ANIMATED_SCENE = "usd/usdcat-animated-scene.usdc";

    /**
     * Value types converted with {@code usdcat}.
     */
    private static final String VALUE_TYPES = "usd/usdcat-value-types.usdc";

    /**
     * Names of the sections of a layer.
     */
    private static final List<String> SECTIONS =
            List.of("TOKENS", "STRINGS", "FIELDS", "FIELDSETS", "PATHS", "SPECS");

    /**
     * Number of elements of the longer arrays of the value types file.
     */
    private static final int MANY = 20;

    /**
     * Number of elements of the arrays with a lookup table.
     */
    private static final int LOOKUP = 16;

    /**
     * Number of components of a matrix of 4 by 4.
     */
    private static final int MATRIX_SIZE = 16;

    /**
     * Type that the format does not have.
     */
    private static final int UNKNOWN_TYPE = 99;

    /**
     * Header of a list operation that is explicit and has items.
     */
    private static final byte EXPLICIT_ITEMS = 3;

    /**
     * Position of the minor version in the header.
     */
    private static final int MINOR_VERSION_POSITION = 9;

    /**
     * Shift of the type in a value representation.
     */
    private static final int TYPE_SHIFT = 48;

    /**
     * Bit of a value representation that marks an array.
     */
    private static final long ARRAY_BIT = 1L << Long.SIZE - 1;

    /**
     * Bit of a value representation that marks a compressed array.
     */
    private static final long COMPRESSED_BIT = 1L << Long.SIZE - 3;

    /**
     * Minor version of the layers that this library and {@code usdcat} write by default.
     */
    private static final int DEFAULT_MINOR = 8;

    /**
     * Minor version of a layer with a timecode.
     */
    private static final int TIMECODE_MINOR = 9;

    /**
     * Oldest minor version that is accepted.
     */
    private static final int OLD_MINOR = 4;

    /**
     * Oldest minor version whose arrays are decoded.
     */
    private static final int ARRAYS_MINOR = 7;

    /**
     * First minor version that is too new.
     */
    private static final int TOO_NEW_MINOR = 13;

    /**
     * Number of time samples of the translation.
     */
    private static final int SAMPLES = 3;

    /**
     * Unsigned char of the value types file.
     */
    private static final int UCHAR = 200;

    /**
     * Largest unsigned char.
     */
    private static final int LARGEST_UCHAR = 255;

    /**
     * Unsigned integer larger than the largest signed one.
     */
    private static final long LARGE_UINT = 4000000000L;

    /**
     * The bits of -1 as an unsigned integer.
     */
    private static final long UNSIGNED_MINUS_ONE = 4294967295L;

    /**
     * A 64-bit integer that fits in 32 bits.
     */
    private static final long SMALL_INT64 = -5L;

    /**
     * A 64-bit integer that does not fit in 32 bits.
     */
    private static final long LARGE_INT64 = 100000000000L;

    /**
     * Item of a list of 64-bit integers that does not fit in 32 bits.
     */
    private static final long BIG = 10000000000L;

    /**
     * Half of the value types file, also the first time sample.
     */
    private static final float HALF = 1.5f;

    /**
     * Last time sample of the attribute that has a blocked one.
     */
    private static final float SECOND_SAMPLE = 2.0f;

    /**
     * Double that a float holds exactly.
     */
    private static final double SMALL_DOUBLE = 1.5;

    /**
     * Double that a float does not hold exactly.
     */
    private static final double LARGE_DOUBLE = 0.1;

    /**
     * Timecode of the value types file.
     */
    private static final double TIMECODE = 2.5;

    /**
     * Number of elements of the array of timecodes.
     */
    private static final int TIMECODES = 18;

    /**
     * Last float of the array that is stored as integers.
     */
    private static final float LAST_FLOAT = -19.0f;

    /**
     * First value of the lookup tables.
     */
    private static final float FIRST_LOOKUP = 0.5f;

    /**
     * Second value of the lookup tables.
     */
    private static final float SECOND_LOOKUP = 1.5f;

    /**
     * Last element of the raw array of floats.
     */
    private static final float LAST_RAW = 15.25f;

    /**
     * Integer of the dictionary of the layer.
     */
    private static final int DICTIONARY_INT = 3;

    /**
     * Element of the short array.
     */
    private static final int ELEMENT = 7;

    /**
     * Number of bytes of the block with an overlapping match.
     */
    private static final int REPEATED = 8;

    /**
     * Token of LZ4 of a sequence of one literal.
     */
    private static final byte ONE_LITERAL = 0x10;

    /**
     * Reads the structure of a layer written by this library.
     */
    @Test
    void constructor_whenFileOfThisLibrary_readsStructure() throws IOException {
        final var reader = read("usd/usdz-triangle.usdc");

        assertArrayEquals(new int[]{0, DEFAULT_MINOR, 0}, reader.getVersion());
        assertEquals(SECTIONS, reader.getSectionNames());
        assertEquals(List.of("/Root/triangle.faceVertexCounts:1", "/Root/triangle.faceVertexIndices:1",
                "/Root/triangle.subdivisionScheme:1", "/Root/triangle.points:1", "/Root/triangle.extent:1",
                "/Root/triangle.normals:1", "/Root/triangle:6", "/Root:6", "/:7"), pathsAndTypes(reader));
    }

    /**
     * Reads the structure of a layer written by {@code usdcat}.
     */
    @Test
    void constructor_whenFileOfUsdcat_readsStructure() throws IOException {
        final var reader = read(ANIMATED_SCENE);

        assertArrayEquals(new int[]{0, DEFAULT_MINOR, 0}, reader.getVersion());
        assertEquals(SECTIONS, reader.getSectionNames());
        final var prims = reader.getSpecs().stream().filter(spec -> spec.type() == USDCTestReader.SPEC_PRIM)
                .map(USDCTestReader.Spec::path).collect(Collectors.toSet());
        assertEquals(Set.of("/root", "/root/spinner", "/root/spinner/panel", "/root/blinker", "/root/blinker/lamp",
                "/root/early", "/root/early/marker", "/root/camera", "/root/materials", "/root/materials/pulse",
                "/root/materials/pulse/surface"), prims);
        assertEquals("Mesh", reader.find("/root/spinner/panel").get("typeName"));
        assertTrue(reader.getSpecs().stream().flatMap(spec -> spec.fields().values().stream())
                .noneMatch(value -> value instanceof USDCTestReader.Unsupported));
    }

    /**
     * Reads the times and values of an animated attribute.
     */
    @Test
    void value_whenTimeSamples_returnsTimesAndValues() throws IOException {
        final var reader = read(ANIMATED_SCENE);

        final var samples = (USDCTestReader.TimeSamples) reader.find("/root/spinner.xformOp:translate")
                .get("timeSamples");

        assertArrayEquals(new double[]{15.0, 20.0, 30.0}, samples.times());
        assertEquals(SAMPLES, samples.values().size());
        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, (double[]) samples.values().get(0));
        assertArrayEquals(new double[]{10.0, 0.0, 0.0}, (double[]) samples.values().get(1));
        assertArrayEquals(new double[]{10.0, 20.0, 0.0}, (double[]) samples.values().get(2));
    }

    /**
     * Reads the quaternions, halves and unsigned arrays of a skinned and morphed layer.
     */
    @Test
    void value_whenSkinnedAndMorphedFile_returnsQuaternionsAndHalves() throws IOException {
        final var reader = read("usd/usdcat-skinned-morphed.usdc");

        final var rotations = (USDCTestReader.TimeSamples) reader.find("/root/animation.rotations")
                .get("timeSamples");

        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f}, (float[]) rotations.values().get(0));
        assertArrayEquals(new float[]{1.0f, 1.0f, 1.0f},
                (float[]) reader.find("/root/animation.scales").get("default"));
        assertArrayEquals(new int[]{4, 5},
                (int[]) reader.find("/root/sheet/bulge.pointIndices").get("default"));
        assertEquals(2 * MATRIX_SIZE,
                ((double[]) reader.find("/root/skeleton.bindTransforms").get("default")).length);
    }

    /**
     * Reads the version of a file with a timecode.
     */
    @Test
    void constructor_whenTimecodeFile_readsVersion090() throws IOException {
        assertArrayEquals(new int[]{0, TIMECODE_MINOR, 0}, read(VALUE_TYPES).getVersion());
    }

    /**
     * Reads booleans, unsigned chars and unsigned integers.
     */
    @Test
    void value_whenBoolUcharOrUint_returnsValue() throws IOException {
        final var root = read(VALUE_TYPES);

        assertEquals(Boolean.TRUE, attribute(root, "b"));
        assertEquals(UCHAR, attribute(root, "uc"));
        assertEquals(LARGE_UINT, attribute(root, "ui"));
        assertArrayEquals(new boolean[]{true, false, true}, (boolean[]) attribute(root, "bools"));
    }

    /**
     * Reads unsigned char arrays.
     */
    @Test
    void value_whenUcharArray_returnsUnsignedValues() throws IOException {
        final var root = read(VALUE_TYPES);

        final var expected = IntStream.range(0, MANY).toArray();
        expected[MANY - 1] = LARGEST_UCHAR;

        assertArrayEquals(expected, (int[]) attribute(root, "manyUChar"));
    }

    /**
     * Reads 64-bit integers, inlined or not.
     */
    @Test
    void value_whenInt64_returnsLong() throws IOException {
        final var root = read(VALUE_TYPES);

        assertEquals(SMALL_INT64, attribute(root, "i64"));
        assertEquals(LARGE_INT64, attribute(root, "i64big"));
        assertEquals(LARGE_UINT, attribute(root, "u64"));
        assertEquals(LARGE_INT64, attribute(root, "u64big"));
    }

    /**
     * Reads compressed 64-bit integers with differences of every size.
     */
    @Test
    void value_whenCompressedInt64Array_returnsLongs() throws IOException {
        final var root = read(VALUE_TYPES);

        assertTrue(USDCTestReader.isCompressed(rep(root, "manyInt64")));
        assertArrayEquals(new long[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 1000, 100000, 10000000000L, -5,
                -4, -3}, (long[]) attribute(root, "manyInt64"));
        assertArrayEquals(LongStream.range(0, MANY).toArray(), (long[]) attribute(root, "manyUInt64"));
    }

    /**
     * Reads compressed integers with differences of every size.
     */
    @Test
    void value_whenCompressedIntArray_returnsInts() throws IOException {
        final var root = read(VALUE_TYPES);

        assertTrue(USDCTestReader.isCompressed(rep(root, "manyInts")));
        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 1000, 100000, -5, -4, -3, -2},
                (int[]) attribute(root, "manyInts"));
    }

    /**
     * Reads a half and a double.
     */
    @Test
    void value_whenHalfOrDouble_returnsValue() throws IOException {
        final var root = read(VALUE_TYPES);

        assertEquals(HALF, attribute(root, "h"));
        assertEquals(SMALL_DOUBLE, attribute(root, "d"));
        assertEquals(LARGE_DOUBLE, attribute(root, "dbig"));
    }

    /**
     * Reads vectors of halves, inlined or not.
     */
    @Test
    void value_whenHalfVector_returnsFloats() throws IOException {
        final var root = read(VALUE_TYPES);

        assertArrayEquals(new float[]{1.5f, -2.0f}, (float[]) attribute(root, "v2h"));
        assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f}, (float[]) attribute(root, "v3h"));
        assertArrayEquals(new float[]{1.5f, 2.0f, 3.0f}, (float[]) attribute(root, "v3hx"));
        assertArrayEquals(new float[]{1.5f, 2.0f, 3.0f, 4.0f}, (float[]) attribute(root, "v4h"));
        assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f, 1.5f, -1.0f, 0.0f},
                (float[]) attribute(root, "v3hs"));
    }

    /**
     * Reads quaternions as i, j, k and real part.
     */
    @Test
    void value_whenQuaternion_returnsImaginaryPartsFirst() throws IOException {
        final var root = read(VALUE_TYPES);

        assertArrayEquals(new double[]{2.0, 3.0, 4.0, 1.0}, (double[]) attribute(root, "qd"));
        assertArrayEquals(new float[]{2.0f, 3.0f, 4.0f, 1.0f}, (float[]) attribute(root, "qf"));
        assertArrayEquals(new float[]{2.0f, 3.0f, 4.0f, 1.0f}, (float[]) attribute(root, "qh"));
        assertArrayEquals(new double[]{2.0, 3.0, 4.0, 1.0, 0.0, 0.0, 0.0, 0.5}, (double[]) attribute(root, "qds"));
        assertArrayEquals(new float[]{2.0f, 3.0f, 4.0f, 1.0f}, (float[]) attribute(root, "qhs"));
    }

    /**
     * Reads a timecode and an array of them, which is never compressed.
     */
    @Test
    void value_whenTimecode_returnsDoubles() throws IOException {
        final var root = read(VALUE_TYPES);

        assertEquals(TIMECODE, attribute(root, "tc"));
        assertFalse(USDCTestReader.isCompressed(rep(root, "tcs")));
        assertArrayEquals(IntStream.rangeClosed(1, TIMECODES).asDoubleStream().toArray(),
                (double[]) attribute(root, "tcs"));
    }

    /**
     * Reads compressed arrays stored as integers.
     */
    @Test
    void value_whenCompressedAsIntegers_returnsNumbers() throws IOException {
        final var root = read(VALUE_TYPES);

        final var floats = new float[MANY];
        final var doubles = new double[MANY];
        for (var i = 0; i < MANY; i++) {
            floats[i] = i;
            doubles[i] = i;
        }

        assertTrue(USDCTestReader.isCompressed(rep(root, "hInt")));
        assertArrayEquals(floats, (float[]) attribute(root, "hInt"));
        assertArrayEquals(doubles, (double[]) attribute(root, "dInt"));
        floats[MANY - 1] = LAST_FLOAT;
        assertArrayEquals(floats, (float[]) attribute(root, "fInt"));
    }

    /**
     * Reads compressed arrays stored with a lookup table.
     */
    @Test
    void value_whenCompressedWithLookupTable_returnsNumbers() throws IOException {
        final var root = read(VALUE_TYPES);

        final var floats = new float[LOOKUP];
        final var doubles = new double[LOOKUP];
        for (var i = 0; i < LOOKUP; i++) {
            floats[i] = i % 2 == 0 ? FIRST_LOOKUP : SECOND_LOOKUP;
            doubles[i] = floats[i];
        }

        assertTrue(USDCTestReader.isCompressed(rep(root, "fLut")));
        assertArrayEquals(floats, (float[]) attribute(root, "hLut"));
        assertArrayEquals(floats, (float[]) attribute(root, "fLut"));
        assertArrayEquals(doubles, (double[]) attribute(root, "dLut"));
    }

    /**
     * Reads an array of floats that is not compressed.
     */
    @Test
    void value_whenRawFloatArray_returnsFloats() throws IOException {
        final var root = read(VALUE_TYPES);

        final var values = (float[]) attribute(root, "fRaw");

        assertFalse(USDCTestReader.isCompressed(rep(root, "fRaw")));
        assertEquals(LOOKUP, values.length);
        assertEquals(LAST_RAW, values[LOOKUP - 1]);
    }

    /**
     * Reads arrays of asset paths and strings.
     */
    @Test
    void value_whenAssetOrStringArray_returnsNames() throws IOException {
        final var root = read(VALUE_TYPES);

        assertEquals("file.png", attribute(root, "as"));
        assertArrayEquals(new String[]{"x.png", "y.png"}, (String[]) attribute(root, "ass"));
        assertArrayEquals(new String[]{"a", "b"}, (String[]) attribute(root, "ss"));
    }

    /**
     * Reads a blocked value.
     */
    @Test
    void value_whenBlocked_returnsValueBlock() throws IOException {
        final var root = read(VALUE_TYPES);

        assertEquals(new USDCTestReader.ValueBlock(), attribute(root, "blocked"));
        final var samples = (USDCTestReader.TimeSamples) root.find("/Root.anim").get("timeSamples");
        assertEquals(List.of(HALF, new USDCTestReader.ValueBlock(), SECOND_SAMPLE), samples.values());
    }

    /**
     * Reads dictionaries, nested and empty ones too.
     */
    @Test
    void value_whenDictionary_returnsMap() throws IOException {
        final var root = read(VALUE_TYPES);

        final var data = (Map<?, ?>) root.find("/").get("customLayerData");

        assertEquals("n", data.get("note"));
        assertEquals(DICTIONARY_INT, data.get("n"));
        assertEquals(Map.of("a", "tex.png"), data.get("inner"));
        assertEquals(Map.of(), data.get("empty"));
        final var custom = (Map<?, ?>) root.find("/Root.withData").get("customData");
        assertArrayEquals(new String[]{"z"}, (String[]) custom.get("l"));
    }

    /**
     * Reads a vector of strings.
     */
    @Test
    void value_whenStringVector_returnsStrings() throws IOException {
        final var root = read(VALUE_TYPES);

        assertEquals(List.of("a.usda"), root.find("/").get("subLayers"));
    }

    /**
     * Reads lists of strings and the added, deleted and ordered lists of paths.
     */
    @Test
    void value_whenListOp_returnsLists() throws IOException {
        final var root = read(VALUE_TYPES);

        final var variantSets = (USDCTestReader.ListOp) root.find("/Root").get("variantSetNames");

        assertEquals(List.of("v"), variantSets.items());
        for (final var name : List.of("added", "deleted", "ordered")) {
            final var targets = (USDCTestReader.ListOp) root.find("/Root." + name).get("targetPaths");
            assertEquals(List.of("/Root/Child"), targets.items());
        }
    }

    /**
     * Gives the paths of a variant without a separator, as {@code usdcat} writes them.
     */
    @Test
    void getPaths_whenVariant_joinsSelectionToPrim() throws IOException {
        final var root = read(VALUE_TYPES);

        assertTrue(root.getPaths().containsAll(List.of("/Root{v=x}", "/Root{v=x}InVariant",
                "/Root{v=x}InVariant.y")));
    }

    /**
     * Keeps values of types that are not decoded, and reads the rest of the file.
     */
    @Test
    void value_whenTypeNotDecoded_returnsUnsupported() throws IOException {
        final var root = read(VALUE_TYPES);

        assertInstanceOf(USDCTestReader.Unsupported.class, root.find("/").get("subLayerOffsets"));
        assertInstanceOf(USDCTestReader.Unsupported.class, root.find("/Root").get("references"));
        assertInstanceOf(USDCTestReader.Unsupported.class, root.find("/Root").get("payload"));
        assertInstanceOf(USDCTestReader.Unsupported.class, root.find("/Root").get("variantSelection"));
        assertNotNull(root.find("/Root/Child.x"));
    }

    /**
     * Reads a list of {@code int} values.
     */
    @Test
    void value_whenIntListOp_returnsNumbers() throws IOException {
        final var value = ByteBuffer.allocate(1 + Long.BYTES + 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
                .put(EXPLICIT_ITEMS).putLong(2).putInt(-1).putInt(2).array();

        final var list = (USDCTestReader.ListOp) valueOf(USDCTestReader.TYPE_INT_LIST_OP, value);

        assertEquals(List.of(-1, 2), list.items());
    }

    /**
     * Reads a list of {@code int64} values.
     */
    @Test
    void value_whenInt64ListOp_returnsNumbers() throws IOException {
        final var value = ByteBuffer.allocate(1 + Long.BYTES + 2 * 8).order(ByteOrder.LITTLE_ENDIAN)
                .put(EXPLICIT_ITEMS).putLong(2).putLong(-1L).putLong(BIG).array();

        final var list = (USDCTestReader.ListOp) valueOf(USDCTestReader.TYPE_INT64_LIST_OP, value);

        assertEquals(List.of(-1L, BIG), list.items());
    }

    /**
     * Reads a list of {@code uint} values.
     */
    @Test
    void value_whenUintListOp_returnsNumbers() throws IOException {
        final var value = ByteBuffer.allocate(1 + Long.BYTES + 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
                .put(EXPLICIT_ITEMS).putLong(2).putInt(-1).putInt(2).array();

        final var list = (USDCTestReader.ListOp) valueOf(USDCTestReader.TYPE_UINT_LIST_OP, value);

        assertEquals(List.of(UNSIGNED_MINUS_ONE, 2L), list.items());
    }

    /**
     * Reads a list of {@code uint64} values.
     */
    @Test
    void value_whenUint64ListOp_returnsNumbers() throws IOException {
        final var value = ByteBuffer.allocate(1 + Long.BYTES + 2 * 8).order(ByteOrder.LITTLE_ENDIAN)
                .put(EXPLICIT_ITEMS).putLong(2).putLong(1L).putLong(BIG).array();

        final var list = (USDCTestReader.ListOp) valueOf(USDCTestReader.TYPE_UINT64_LIST_OP, value);

        assertEquals(List.of(1L, BIG), list.items());
    }

    /**
     * Reads a vector of paths.
     */
    @Test
    void value_whenPathVector_returnsPaths() throws IOException {
        final var value = ByteBuffer.allocate(Long.BYTES + Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(1).putInt(0).array();

        assertEquals(List.of("/"), valueOf(USDCTestReader.TYPE_PATH_VECTOR, value));
    }

    /**
     * Reads a vector of doubles.
     */
    @Test
    void value_whenDoubleVector_returnsDoubles() throws IOException {
        final var value = ByteBuffer.allocate(Long.BYTES + Double.BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(1).putDouble(TIMECODE).array();

        assertArrayEquals(new double[]{TIMECODE}, (double[]) valueOf(USDCTestReader.TYPE_DOUBLE_VECTOR, value));
    }

    /**
     * An unknown type does not stop the decoder.
     */
    @Test
    void value_whenUnknownType_returnsUnsupported() throws IOException {
        assertEquals(new USDCTestReader.Unsupported(UNKNOWN_TYPE), valueOf(UNKNOWN_TYPE, new byte[1]));
    }

    /**
     * A dictionary that contains itself fails instead of overflowing the stack.
     */
    @Test
    void value_whenDictionaryLoop_fails() throws IOException {
        final var original = bytes(VALUE_TYPES);
        final var start = original.length;
        // one entry: a key, an offset of 8 bytes to the representation, which points back to the dictionary
        final var value = ByteBuffer.allocate(3 * Long.BYTES + Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(1).putInt(0).putLong(Long.BYTES).putLong(rep(USDCTestReader.TYPE_DICTIONARY, start))
                .array();
        final var reader = new USDCTestReader(append(original, value));

        assertThrows(IllegalArgumentException.class,
                () -> reader.value(rep(USDCTestReader.TYPE_DICTIONARY, start)));
    }

    /**
     * A marked but short array is raw.
     */
    @Test
    void value_whenShortArrayMarkedCompressed_readsRawElements() throws IOException {
        final var value = ByteBuffer.allocate(Long.BYTES + Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(1).putInt(ELEMENT).array();
        final var original = bytes(TRIANGLE);
        final var reader = new USDCTestReader(append(original, value));

        assertArrayEquals(new int[]{ELEMENT}, (int[]) reader.value(
                rep(USDCTestReader.TYPE_INT, original.length) | ARRAY_BIT | COMPRESSED_BIT));
    }

    /**
     * Reads the structure of the older versions that have a sample.
     */
    @Test
    void constructor_whenVersionWithSample_readsStructure() throws IOException {
        for (final var minor : new int[]{OLD_MINOR, ARRAYS_MINOR}) {
            final var reader = new USDCTestReader(withMinorVersion(minor));

            assertArrayEquals(new int[]{0, minor, 0}, reader.getVersion());
            assertNotNull(reader.find("/Root/triangle.points"));
        }
    }

    /**
     * Arrays of the version without a sample of them are not decoded.
     */
    @Test
    void value_whenArrayOfVersion040_returnsUnsupported() throws IOException {
        final var reader = new USDCTestReader(withMinorVersion(OLD_MINOR));

        assertInstanceOf(USDCTestReader.Unsupported.class,
                reader.find("/Root/triangle.points").get("default"));
    }

    /**
     * Rejects versions that cannot be checked, naming them.
     */
    @Test
    void constructor_whenVersionNotSupported_failsWithVersion() throws IOException {
        for (final var minor : new int[]{0, OLD_MINOR + 1, ARRAYS_MINOR - 1, TOO_NEW_MINOR}) {
            final var data = withMinorVersion(minor);

            final var error = assertThrows(IllegalArgumentException.class, () -> new USDCTestReader(data));

            assertEquals("Unsupported crate version 0." + minor + ".0", error.getMessage());
        }
    }

    /**
     * A match that overlaps its own output repeats it.
     */
    @Test
    void decompress_whenOverlappingMatch_repeatsBytes() {
        // one chunk: two literals "ab", then a match of 6 bytes at distance 2
        final var framed = new byte[]{0, 0x22, 'a', 'b', 2, 0};

        final var result = USDCTestReader.decompress(framed, 0, framed.length, REPEATED);

        assertEquals("abababab", new String(result, StandardCharsets.US_ASCII));
    }

    /**
     * A match cannot have a distance of zero or before the start of its block.
     */
    @Test
    void decompress_whenWrongOffset_fails() {
        final var zero = new byte[]{0, 0x22, 'a', 'b', 0, 0};
        final var before = new byte[]{0, 0x22, 'a', 'b', 3, 0};

        assertThrows(IllegalArgumentException.class, () -> USDCTestReader.decompress(zero, 0, zero.length, REPEATED));
        assertThrows(IllegalArgumentException.class,
                () -> USDCTestReader.decompress(before, 0, before.length, REPEATED));
    }

    /**
     * Each chunk is a block of its own.
     */
    @Test
    void decompress_whenTwoChunks_concatenatesThem() {
        final var framed = ByteBuffer.allocate(1 + 2 * (Integer.BYTES + 2)).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) 2).putInt(2).put(ONE_LITERAL).put((byte) 'a').putInt(2).put(ONE_LITERAL)
                .put((byte) 'b').array();

        final var result = USDCTestReader.decompress(framed, 0, framed.length, 4);

        assertEquals("ab", new String(result, StandardCharsets.US_ASCII));
    }

    /**
     * A block that does not fit in the expected size fails.
     */
    @Test
    void decompress_whenLargerThanBound_fails() {
        final var literals = new byte[]{0, 0x20, 'a', 'b'};
        final var match = new byte[]{0, 0x22, 'a', 'b', 2, 0};

        assertThrows(IllegalArgumentException.class,
                () -> USDCTestReader.decompress(literals, 0, literals.length, 1));
        assertThrows(IllegalArgumentException.class,
                () -> USDCTestReader.decompress(match, 0, match.length, REPEATED - 1));
    }

    /**
     * Reads the bytes of a test file.
     *
     * @param name name of the file.
     * @return its bytes.
     * @throws IOException if the file cannot be read.
     */
    private static byte[] bytes(final String name) throws IOException {
        return Files.readAllBytes(TestFiles.get(name).toPath());
    }

    /**
     * Decodes a test file.
     *
     * @param name name of the file.
     * @return the decoder.
     * @throws IOException if the file cannot be read.
     */
    private static USDCTestReader read(final String name) throws IOException {
        return new USDCTestReader(bytes(name));
    }

    /**
     * Gets the default value of an attribute of the root prim.
     *
     * @param reader decoder.
     * @param name   name of the attribute.
     * @return the value.
     */
    private static Object attribute(final USDCTestReader reader, final String name) {
        return reader.find("/Root." + name).get("default");
    }

    /**
     * Gets the representation of the default value of an attribute of the root prim.
     *
     * @param reader decoder.
     * @param name   name of the attribute.
     * @return the representation.
     */
    private static long rep(final USDCTestReader reader, final String name) {
        return reader.find("/Root." + name).reps().get("default");
    }

    /**
     * Makes the representation of a value that is not inlined.
     *
     * @param type     type of the value.
     * @param position position of the value.
     * @return the representation.
     */
    private static long rep(final int type, final int position) {
        return (long) type << TYPE_SHIFT | position;
    }

    /**
     * Gets the path and type of each spec.
     *
     * @param reader decoder.
     * @return texts {@code path:type}, in the order of the file.
     */
    private static List<String> pathsAndTypes(final USDCTestReader reader) {
        return reader.getSpecs().stream().map(spec -> spec.path() + ":" + spec.type()).toList();
    }

    /**
     * Adds bytes at the end of a file, which does not change what the file has.
     *
     * @param file  bytes of the file.
     * @param extra bytes to add.
     * @return the longer file.
     */
    private static byte[] append(final byte[] file, final byte[] extra) {
        final var result = Arrays.copyOf(file, file.length + extra.length);
        System.arraycopy(extra, 0, result, file.length, extra.length);
        return result;
    }

    /**
     * Decodes a value written by hand after the end of a file.
     *
     * @param type  type of the value.
     * @param value bytes of the value.
     * @return the decoded value.
     * @throws IOException if the file cannot be read.
     */
    private static Object valueOf(final int type, final byte[] value) throws IOException {
        final var original = bytes(TRIANGLE);
        return new USDCTestReader(append(original, value)).value(rep(type, original.length));
    }

    /**
     * Gets the triangle layer with another minor version.
     *
     * @param minor minor version.
     * @return bytes of the file.
     * @throws IOException if the file cannot be read.
     */
    private static byte[] withMinorVersion(final int minor) throws IOException {
        final var result = bytes(TRIANGLE);
        result[MINOR_VERSION_POSITION] = (byte) minor;
        return result;
    }
}
