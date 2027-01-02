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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.TestFiles;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for {@link USDCValueReader}. Values of the fixtures are compared with those of the text that they were
 * converted from, and other values are added after the bytes of a fixture, so that its tokens, strings and paths can
 * be used.
 */
class USDCValueReaderTest {

    /**
     * Fixture with one or more values of each type.
     */
    private static final String VALUE_TYPES = "usd/usdcat-value-types.usdc";

    /**
     * Fixture with arrays and other values.
     */
    private static final String ARRAY_TYPES = "usd/usdcat-array-types.usdc";

    /**
     * Text of the fixture with arrays and other values.
     */
    private static final String ARRAY_TYPES_TEXT = "usd/authored-array-types.usda";

    /**
     * Index that no token, string or path has.
     */
    private static final int MISSING = 100_000;

    /**
     * Number of elements of a list that is over the limit.
     */
    private static final int TOO_MANY = USDAParser.MAX_IN_MEMORY_ELEMENTS + 1;

    /**
     * Number of nested dictionaries that share their data.
     */
    private static final int SHARED_LEVELS = 25;

    /**
     * Value of the uchar of the fixture.
     */
    private static final long UCHAR = 200L;

    /**
     * Value of the unsigned integers of the fixture.
     */
    private static final long UINT = 4_000_000_000L;

    /**
     * Value of the int64 of the fixture.
     */
    private static final long NEGATIVE = -5L;

    /**
     * Value of the large integers of the fixture.
     */
    private static final long WIDE = 100_000_000_000L;

    /**
     * Value of the half and the double of the fixture.
     */
    private static final double HALF = 1.5;

    /**
     * One tenth.
     */
    private static final double TENTH = 0.1;

    /**
     * Value of the timecode of the fixture.
     */
    private static final double TIMECODE = 2.5;

    /**
     * Time of the last sample.
     */
    private static final double LAST_TIME = 2.5;

    /**
     * Meters per unit of the fixture.
     */
    private static final double METERS_PER_UNIT = 0.01;

    /**
     * Number of time samples.
     */
    private static final long SAMPLES = 3;

    /**
     * Numbers from one to three.
     */
    private static final List<Double> ONE_TO_THREE = List.of(1.0, 2.0, 3.0);

    /**
     * Numbers from one to four.
     */
    private static final List<Double> ONE_TO_FOUR = List.of(1.0, 2.0, 3.0, 4.0);

    /**
     * Quaternions of the fixture.
     */
    private static final List<List<Double>> QUATERNIONS = List.of(ONE_TO_FOUR, List.of(0.5, 0.0, 0.0, 0.0));

    /**
     * Vectors of halves of the fixture.
     */
    private static final List<List<Double>> HALF_VECTORS = List.of(ONE_TO_THREE, List.of(1.5, -1.0, 0.0));

    /**
     * Vector of two components.
     */
    private static final List<Double> VECTOR2 = List.of(1.5, -2.0);

    /**
     * Vector of three components.
     */
    private static final List<Double> VECTOR3 = List.of(1.5, 2.0, 3.0);

    /**
     * Vector of four components.
     */
    private static final List<Double> VECTOR4 = List.of(1.5, 2.0, 3.0, 4.0);

    /**
     * Vector of integers.
     */
    private static final List<Long> INT_VECTOR = List.of(-1L, 2L);

    /**
     * Inlined bits of the vector of integers.
     */
    private static final int INT_VECTOR_BITS = 0x02ff;

    /**
     * Inlined bits of a diagonal matrix.
     */
    private static final int DIAGONAL_BITS = 0xff01;

    /**
     * Header of a list operation that only has an order.
     */
    private static final int ORDERED_HEADER = 0x10;

    /**
     * Header of a list operation with an unknown bit.
     */
    private static final int UNKNOWN_HEADER = 0x80;

    /**
     * Relative offset that points inside itself.
     */
    private static final long SHORT_OFFSET = 7L;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path directory;

    /**
     * Checks read: gives the values of text, when scalars of all types.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenScalarsOfAllTypes_givesTheValuesOfText() throws Exception {
        try (var layer = fixture(VALUE_TYPES)) {
            assertEquals(1L, layer.value("/Root.b"));
            assertEquals(UCHAR, layer.value("/Root.uc"));
            assertEquals(UINT, layer.value("/Root.ui"));
            assertEquals(NEGATIVE, layer.value("/Root.i64"));
            assertEquals(WIDE, layer.value("/Root.i64big"));
            assertEquals(UINT, layer.value("/Root.u64"));
            assertEquals(WIDE, layer.value("/Root.u64big"));
            assertEquals(HALF, layer.value("/Root.h"));
            assertEquals(HALF, layer.value("/Root.d"));
            assertEquals(TENTH, layer.value("/Root.dbig"));
            assertEquals(TIMECODE, layer.value("/Root.tc"));
            assertEquals(new USDAParser.AssetPath("file.png"), layer.value("/Root.as"));
            assertEquals(1L, layer.value("/Root.withData"));
            assertNull(layer.value("/Root.blocked"));
        }
    }

    /**
     * Checks read: gives lists, when arrays kept in memory.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenArraysKeptInMemory_givesLists() throws Exception {
        try (var layer = fixture(VALUE_TYPES)) {
            assertEquals(List.of(new USDAParser.AssetPath("x.png"), new USDAParser.AssetPath("y.png")),
                    layer.value("/Root.ass"));
            assertEquals(List.of("a", "b"), layer.value("/Root.ss"));
            assertEquals(List.of(1L, 0L, 1L), layer.value("/Root.bools"));
            assertEquals(QUATERNIONS,
                    layer.value("/Root.qds"));
            assertEquals(HALF_VECTORS, layer.value("/Root.v3hs"));
        }
    }

    /**
     * Checks read: gives lists, when tuples of the fixture.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenTuplesOfTheFixture_givesLists() throws Exception {
        try (var layer = fixture(VALUE_TYPES)) {
            assertEquals(ONE_TO_FOUR, layer.value("/Root.qd"));
            assertEquals(ONE_TO_FOUR, layer.value("/Root.qf"));
            assertEquals(ONE_TO_FOUR, layer.value("/Root.qh"));
            assertEquals(VECTOR2, layer.value("/Root.v2h"));
            assertEquals(ONE_TO_THREE, layer.value("/Root.v3h"));
            assertEquals(VECTOR3, layer.value("/Root.v3hx"));
            assertEquals(VECTOR4, layer.value("/Root.v4h"));
        }
    }

    /**
     * Checks read: gives those of the text, when values of a converted text.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenValuesOfAConvertedText_givesThoseOfTheText() throws Exception {
        final var text = new TextValues();
        new USDAParser(new ByteArrayInputStream(Files.readAllBytes(TestFiles.get(ARRAY_TYPES_TEXT).toPath())), text)
                .parse();
        try (var layer = fixture(ARRAY_TYPES)) {
            // a metadata that no schema registers has its own type in a crate layer, which is not decoded
            text.values.remove("/Root.meta#myNumber");
            assertEquals(new USDCValueReader.Unsupported(USDCValueRep.TYPE_UNREGISTERED_VALUE, false),
                    layer.value("/Root.meta", "myNumber"));
            for (final var entry : text.values.entrySet()) {
                final var path = entry.getKey().substring(0, entry.getKey().indexOf('#'));
                final var field = entry.getKey().substring(path.length() + 1);

                assertEquals(normalize(entry.getValue()), normalize(layer.value(path, field)), entry.getKey());
            }
        }
    }

    /**
     * Checks read: gives their values, when prim and property fields.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenPrimAndPropertyFields_givesTheirValues() throws Exception {
        try (var layer = fixture(VALUE_TYPES)) {
            assertEquals("def", layer.value("/Root", "specifier"));
            assertEquals("Xform", layer.value("/Root", "typeName"));
            assertEquals(List.of("SkelBindingAPI"), layer.value("/Root", "apiSchemas"));
            assertEquals("Y", layer.value("/", "upAxis"));
            assertEquals(METERS_PER_UNIT, layer.value("/", "metersPerUnit"));
            assertEquals("n", ((Map<?, ?>) layer.value("/", "customLayerData")).get("note"));
            assertEquals(Map.of(), ((Map<?, ?>) layer.value("/", "customLayerData")).get("empty"));
            assertEquals(List.of("a.usda"), ((List<?>) layer.value("/", "subLayers")).stream().map(Object::toString)
                    .toList());
        }
    }

    /**
     * Checks read: gives a marker, when type is not decoded.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenTypeIsNotDecoded_givesAMarker() throws Exception {
        try (var layer = fixture(VALUE_TYPES)) {
            assertEquals(new USDCValueReader.Unsupported(USDCValueRep.TYPE_LAYER_OFFSET_VECTOR, false),
                    layer.value("/", "subLayerOffsets"));
            assertEquals(new USDCValueReader.Unsupported(USDCValueRep.TYPE_VARIANT_SELECTION_MAP, false),
                    layer.value("/Root", "variantSelection"));
            assertEquals(new USDCValueReader.Unsupported(USDCValueRep.TYPE_INT, true), layer.reader.read(
                    USDCValueRep.of(USDCValueRep.TYPE_INT, USDCValueRep.ARRAY_BIT | USDCValueRep.ARRAY_EDIT_BIT, 0)));
            assertEquals(new USDCValueReader.Unsupported(USDCValueRep.TYPE_PATH_EXPRESSION, false), layer.reader
                    .read(USDCValueRep.of(USDCValueRep.TYPE_PATH_EXPRESSION, USDCValueRep.ARRAY_BIT, 0)));
            assertEquals(new USDCValueReader.Unsupported(USDCValueRep.TYPE_SPLINE, false),
                    layer.reader.read(USDCValueRep.of(USDCValueRep.TYPE_SPLINE, 0, 1)));
        }
    }

    /**
     * Checks read: gives its string, when a path expression that {@code usdcat} writes outside its representation.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenPathExpression_givesItsString() throws Exception {
        try (var layer = fixture("usd/usdcat-version-path-expression.usdc")) {
            assertEquals("/m//", layer.value("/m.where", "default"));
        }
    }

    /**
     * Checks read: reads each sample alone, when time samples.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenTimeSamples_readsEachSampleAlone() throws Exception {
        try (var layer = fixture(ARRAY_TYPES)) {
            final var samples = assertInstanceOf(USDCValueReader.TimeSamples.class,
                    layer.value("/Root.sampled", "timeSamples"));

            assertEquals(SAMPLES, samples.size());
            assertEquals(LAST_TIME, samples.time(2));
            assertEquals(0.0, samples.time(0));
            assertEquals(List.of(TENTH), layer.reader.read(samples.valueRep(2)));
            assertNull(layer.reader.read(samples.valueRep(1)));
            assertEquals(List.of(1.0, 2.0), layer.reader.read(samples.valueRep(0)));
            assertThrows(IndexOutOfBoundsException.class, () -> samples.time(SAMPLES));
            assertThrows(IndexOutOfBoundsException.class, () -> samples.valueRep(-1));

            final var empty = (USDCValueReader.TimeSamples) layer.value("/Root.noSamples", "timeSamples");
            assertEquals(0, empty.size());
        }
    }

    /**
     * Checks listOperations: gives them in the order of text, when several operations.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void listOperations_whenSeveralOperations_givesThemInTheOrderOfText() throws Exception {
        try (var layer = fixture(ARRAY_TYPES)) {
            final var operations = layer.reader.listOperations(layer.rep("/Root.listed", "targetPaths"));

            assertEquals(List.of(USDCValueReader.ListOperationKind.DELETED, USDCValueReader.ListOperationKind.ADDED,
                            USDCValueReader.ListOperationKind.PREPENDED, USDCValueReader.ListOperationKind.APPENDED),
                    operations.stream().map(USDCValueReader.ListOperation::kind).toList());
            assertEquals(List.of(new USDAParser.PrimPath("/Root.tk")), operations.get(0).items());
            assertEquals(List.of(new USDAParser.PrimPath("/Root/Child")), operations.get(2).items());
            assertEquals(List.of("A"), layer.value("/Root/Child", "apiSchemas"));
            assertNull(layer.value("/Root.none", "targetPaths"));
            assertEquals(List.of(), layer.reader.listOperations(layer.rep("/Root.none", "targetPaths")).get(0)
                    .items());
        }
    }

    /**
     * Checks listOperations: gives them, when string list with order or without operations.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void listOperations_whenStringListWithOrderOrWithoutOperations_givesThem() throws Exception {
        final var data = new Data();
        final var ordered = data.position();
        data.put(ORDERED_HEADER).putLong(1).putInt(0);
        final var none = data.position();
        data.put(0);
        try (var layer = built(data)) {
            final var operations = layer.reader.listOperations(
                    USDCValueRep.of(USDCValueRep.TYPE_STRING_LIST_OP, 0, ordered));

            assertEquals(USDCValueReader.ListOperationKind.ORDERED, operations.get(0).kind());
            assertEquals(layer.structure.string(0), operations.get(0).items().get(0));
            assertEquals(List.of(), layer.reader.read(USDCValueRep.of(USDCValueRep.TYPE_TOKEN_LIST_OP, 0, none)));
        }
    }

    /**
     * Checks names: gives them, when token vector.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void names_whenTokenVector_givesThem() throws Exception {
        try (var layer = fixture(VALUE_TYPES)) {
            final var rep = layer.rep("/Root", "primChildren");

            assertEquals(List.of("Child"), layer.reader.names(rep));
            assertEquals(List.of("Child"), layer.reader.read(rep));
        }
    }

    /**
     * Checks read: gives them, when enumerations vectors and inlined values.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenEnumerationsVectorsAndInlinedValues_givesThem() throws Exception {
        final var data = new Data();
        final var doubles = data.position();
        data.putLong(2).putDouble(VECTOR2.get(0)).putDouble(VECTOR2.get(1));
        final var strings = data.position();
        data.putLong(1).putInt(0);
        final var paths = data.position();
        data.putLong(1).putInt(0);
        try (var layer = built(data)) {
            assertEquals("class", layer.inlined(USDCValueRep.TYPE_SPECIFIER, 2));
            assertEquals("private", layer.inlined(USDCValueRep.TYPE_PERMISSION, 1));
            assertEquals("uniform", layer.inlined(USDCValueRep.TYPE_VARIABILITY, 2));
            assertEquals(VECTOR2, layer.outOfLine(USDCValueRep.TYPE_DOUBLE_VECTOR, doubles));
            assertEquals(List.of(layer.structure.string(0)),
                    layer.outOfLine(USDCValueRep.TYPE_STRING_VECTOR, strings));
            assertEquals(List.of(new USDAParser.PrimPath(layer.structure.path(0))),
                    layer.outOfLine(USDCValueRep.TYPE_PATH_VECTOR, paths));
            assertEquals(INT_VECTOR, layer.inlined(USDCValueRep.TYPE_VEC2I, INT_VECTOR_BITS));
            assertEquals(List.of(List.of(1.0, 0.0), List.of(0.0, -1.0)),
                    layer.inlined(USDCValueRep.TYPE_MATRIX2D, DIAGONAL_BITS));
            assertEquals(List.of(), layer.reader.read(
                    USDCValueRep.of(USDCValueRep.TYPE_TOKEN, USDCValueRep.ARRAY_BIT, 0)));
        }
    }

    /**
     * Checks read: fails, when representation is wrong.
     *
     * @param type code of the type of the value.
     * @param flags bits of the representation to set.
     * @param payload payload of the representation.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @CsvSource({
            // unknown types
            "0, 0, 0", "62, 0, 0",
            // wrong flags: not inlined, inlined or compressed
            "1, 0, 0", "3, 0, 0", "11, 0, 0", "9, 2, 0", "56, 1, 0", "34, 1, 0", "46, 1, 0", "31, 1, 5",
            // wrong values of enumerations and quaternions
            "42, 1, 3", "43, 1, 2", "44, 1, 3", "17, 1, 0",
            // missing tokens and strings
            "10, 1, 100000", "11, 1, 100000", "12, 1, 100000",
            // positions out of the layer
            "5, 0, 1000000000", "31, 0, 1000000000", "48, 0, 1000000000"})
    void read_whenRepresentationIsWrong_fails(final int type, final int flags, final long payload)
            throws Exception {
        try (var layer = fixture(VALUE_TYPES)) {
            final var bits = (flags == 1 ? USDCValueRep.INLINED_BIT : 0L)
                    | (flags == 2 ? USDCValueRep.COMPRESSED_BIT : 0L);
            final var rep = USDCValueRep.of(type, bits, payload);

            assertThrows(GeometryDataException.class, () -> layer.reader.read(rep));
        }
    }

    /**
     * Checks listOperationsAndNames: fail, when another type.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void listOperationsAndNames_whenAnotherType_fail() throws Exception {
        try (var layer = fixture(VALUE_TYPES)) {
            final var rep = USDCValueRep.of(USDCValueRep.TYPE_INT, USDCValueRep.INLINED_BIT, 0);

            assertThrows(GeometryDataException.class, () -> layer.reader.listOperations(rep));
            assertThrows(GeometryDataException.class, () -> layer.reader.names(rep));
        }
    }

    /**
     * Checks read: fails, when unsigned long does not fit.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenUnsignedLongDoesNotFit_fails() throws Exception {
        final var data = new Data();
        final var position = data.position();
        data.putLong(-1);

        assertFails(data, USDCValueRep.of(USDCValueRep.TYPE_UINT64, 0, position));
    }

    /**
     * Checks read: fails, when count is wrong.
     *
     * @param type code of the type of the value.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(ints = {USDCValueRep.TYPE_TOKEN_VECTOR, USDCValueRep.TYPE_STRING_VECTOR,
            USDCValueRep.TYPE_PATH_VECTOR, USDCValueRep.TYPE_DOUBLE_VECTOR, USDCValueRep.TYPE_DICTIONARY})
    void read_whenCountIsWrong_fails(final int type) throws Exception {
        for (final var count : new long[] {-1, Long.MAX_VALUE, 5}) {
            final var data = new Data();
            final var position = data.position();
            data.putLong(count).putInt(0);

            assertFails(data, USDCValueRep.of(type, 0, position));
        }
    }

    /**
     * Checks read: fails, when index is wrong.
     *
     * @param type code of the type of the value.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(ints = {USDCValueRep.TYPE_TOKEN_VECTOR, USDCValueRep.TYPE_STRING_VECTOR,
            USDCValueRep.TYPE_PATH_VECTOR})
    void read_whenIndexIsWrong_fails(final int type) throws Exception {
        for (final var index : new int[] {MISSING, -1}) {
            final var data = new Data();
            final var position = data.position();
            data.putLong(1).putInt(index);

            assertFails(data, USDCValueRep.of(type, 0, position));
        }
    }

    /**
     * Checks read: fails, when list is over the limit.
     *
     * @param type code of the type of the value.
     * @param elementBytes number of bytes of each element.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @CsvSource({"1, 1", "11, 4", "40, 4", "3, 4", "24, 12"})
    void read_whenListIsOverTheLimit_fails(final int type, final int elementBytes) throws Exception {
        final var array = type == USDCValueRep.TYPE_BOOL || type == USDCValueRep.TYPE_TOKEN
                || type == USDCValueRep.TYPE_INT || type == USDCValueRep.TYPE_VEC3F;
        final var data = new Data();
        final var position = data.position();
        data.putLong(TOO_MANY).zeros(TOO_MANY * elementBytes);

        assertFails(data, USDCValueRep.of(type, array ? USDCValueRep.ARRAY_BIT : 0, position));
    }

    /**
     * Checks read: fails, when array of values is inlined or compressed.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenArrayOfValuesIsInlinedOrCompressed_fails() throws Exception {
        try (var layer = fixture(VALUE_TYPES)) {
            for (final var flag : new long[] {USDCValueRep.INLINED_BIT, USDCValueRep.COMPRESSED_BIT}) {
                final var rep = USDCValueRep.of(USDCValueRep.TYPE_TOKEN, USDCValueRep.ARRAY_BIT | flag, 0);

                assertThrows(GeometryDataException.class, () -> layer.reader.read(rep));
            }
        }
    }

    /**
     * Checks read: fails, when list operation header is unknown.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenListOperationHeaderIsUnknown_fails() throws Exception {
        final var data = new Data();
        final var position = data.position();
        data.put(UNKNOWN_HEADER);

        assertFails(data, USDCValueRep.of(USDCValueRep.TYPE_TOKEN_LIST_OP, 0, position));
    }

    /**
     * Checks read: fails, when relative offset is wrong.
     *
     * @param offset wrong offset.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(longs = {0L, SHORT_OFFSET, -SHORT_OFFSET, Long.MAX_VALUE, Long.MIN_VALUE})
    void read_whenRelativeOffsetIsWrong_fails(final long offset) throws Exception {
        final var data = new Data();
        final var dictionary = data.position();
        data.putLong(1).putInt(0).putLong(offset).putLong(0);
        assertFails(data, USDCValueRep.of(USDCValueRep.TYPE_DICTIONARY, 0, dictionary));

        final var samples = new Data();
        final var position = samples.position();
        samples.putLong(offset).putLong(0).putLong(0).putLong(0);
        assertFails(samples, USDCValueRep.of(USDCValueRep.TYPE_TIME_SAMPLES, 0, position));
    }

    /**
     * Checks read: fails, when dictionary contains itself.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenDictionaryContainsItself_fails() throws Exception {
        final var data = new Data();
        final var position = data.position();
        data.putLong(1).putInt(0).putLong(Long.BYTES)
                .putLong(USDCValueRep.of(USDCValueRep.TYPE_DICTIONARY, 0, position));

        assertFails(data, USDCValueRep.of(USDCValueRep.TYPE_DICTIONARY, 0, position));
    }

    /**
     * Checks read: fails before reading all of them, when nested dictionaries share data.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenNestedDictionariesShareData_failsBeforeReadingAllOfThem() throws Exception {
        final var data = new Data();
        var rep = USDCValueRep.of(USDCValueRep.TYPE_DICTIONARY, USDCValueRep.INLINED_BIT, 0);
        for (var level = 0; level < SHARED_LEVELS; level++) {
            final var position = data.position();
            data.putLong(2);
            for (var i = 0; i < 2; i++) {
                data.putInt(0).putLong(Long.BYTES).putLong(rep);
            }
            rep = USDCValueRep.of(USDCValueRep.TYPE_DICTIONARY, 0, position);
        }

        assertFails(data, rep);
    }

    /**
     * Checks read: fails and counts each dictionary apart, when entries share a large array.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenEntriesShareALargeArray_failsAndCountsEachDictionaryApart() throws Exception {
        final var data = new Data();
        final var array = data.position();
        data.putLong(USDAParser.MAX_IN_MEMORY_ELEMENTS).zeros(USDAParser.MAX_IN_MEMORY_ELEMENTS * Integer.BYTES);
        final var arrayRep = USDCValueRep.of(USDCValueRep.TYPE_INT, USDCValueRep.ARRAY_BIT, array);
        final var entries = USDCValueReader.MAX_DICTIONARY_VALUES / USDAParser.MAX_IN_MEMORY_ELEMENTS;
        final var large = data.position();
        data.putLong(entries);
        for (var i = 0; i < entries; i++) {
            data.putInt(0).putLong(Long.BYTES).putLong(arrayRep);
        }
        final var small = data.position();
        data.putLong(1).putInt(0).putLong(Long.BYTES).putLong(arrayRep);
        try (var layer = built(data)) {
            final var rep = USDCValueRep.of(USDCValueRep.TYPE_DICTIONARY, 0, large);
            assertThrows(GeometryDataException.class, () -> layer.reader.read(rep));

            final var result = (Map<?, ?>) layer.outOfLine(USDCValueRep.TYPE_DICTIONARY, small);
            assertEquals(1, result.size());
        }
    }

    /**
     * Checks read: fails, when time samples are wrong.
     *
     * @param timesType code of the type of the times.
     * @param timeCount number of times.
     * @param valueCount number of values.
     * @param time time of the sample.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @CsvSource({
            // times that are not a double vector
            "9, 1, 1, 0.0",
            // different counts
            "48, 1, 2, 0.0",
            // counts over the layer
            "48, -1, -1, 0.0", "48, 100, 100, 0.0",
            // times that are not finite
            "48, 1, 1, NaN", "48, 1, 1, Infinity"})
    void read_whenTimeSamplesAreWrong_fails(final int timesType, final long timeCount, final long valueCount,
                                            final double time) throws Exception {
        final var data = new Data();
        final var times = data.position();
        data.putLong(timeCount).putDouble(time);
        final var position = data.position();
        data.putLong(Long.BYTES).putLong(USDCValueRep.of(timesType, 0, times)).putLong(Long.BYTES)
                .putLong(valueCount).putLong(0);

        assertFails(data, USDCValueRep.of(USDCValueRep.TYPE_TIME_SAMPLES, 0, position));
    }

    /**
     * Checks that reading a value of a built layer fails.
     *
     * @param data bytes added to the fixture.
     * @param rep  value representation.
     * @throws Exception if the layer cannot be built.
     */
    private void assertFails(final Data data, final long rep) throws Exception {
        try (var layer = built(data)) {
            assertThrows(GeometryDataException.class, () -> layer.reader.read(rep));
        }
    }

    /**
     * Opens a fixture.
     *
     * @param name name of the file.
     * @return the layer.
     * @throws IOException           if the file cannot be used.
     * @throws GeometryDataException if the layer is not valid.
     */
    private static Layer fixture(final String name) throws IOException, GeometryDataException {
        return new Layer(TestFiles.get(name));
    }

    /**
     * Writes a fixture followed by other bytes and opens it.
     *
     * @param data bytes to add.
     * @return the layer.
     * @throws IOException           if the file cannot be used.
     * @throws GeometryDataException if the layer is not valid.
     */
    private Layer built(final Data data) throws IOException, GeometryDataException {
        final var path = Files.createTempFile(directory, "layer", ".usdc");
        final var out = new ByteArrayOutputStream();
        out.write(data.base);
        out.write(data.bytes.toByteArray());
        Files.write(path, out.toByteArray());
        return new Layer(path.toFile());
    }

    /**
     * Makes equal the values that only differ in the Java type of their numbers, as text gives integers for whole
     * numbers of any type.
     *
     * @param value value.
     * @return value with all its numbers as doubles.
     */
    private static Object normalize(final Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof List<?> list) {
            return list.stream().map(USDCValueReaderTest::normalize).toList();
        }
        if (value instanceof Map<?, ?> map) {
            final var result = new LinkedHashMap<Object, Object>();
            map.forEach((key, element) -> result.put(key, normalize(element)));
            return result;
        }
        return value;
    }

    /**
     * An open layer.
     */
    private static final class Layer implements AutoCloseable {

        /**
         * Bytes of the layer.
         */
        private final USDCInput input;

        /**
         * Structure of the layer.
         */
        private final USDCStructure structure;

        /**
         * Reader of values.
         */
        private final USDCValueReader reader;

        /**
         * Constructor.
         *
         * @param file file of the layer.
         * @throws IOException           if the file cannot be used.
         * @throws GeometryDataException if the layer is not valid.
         */
        private Layer(final File file) throws IOException, GeometryDataException {
            final var channel = FileChannel.open(file.toPath(), StandardOpenOption.READ);
            input = new USDCInput(channel, 0, channel.size());
            structure = USDCStructure.read(input);
            reader = new USDCValueReader(input, structure, characters -> {
            });
        }

        @Override
        public void close() throws IOException {
            input.close();
        }

        /**
         * Gets the representation of a field.
         *
         * @param path  path of the spec.
         * @param field name of the field.
         * @return representation.
         * @throws GeometryDataException if there is no such field.
         */
        private long rep(final String path, final String field) throws GeometryDataException {
            for (var i = 0; i < structure.pathCount(); i++) {
                if (structure.hasPath(i) && structure.hasSpec(i) && path.equals(structure.path(i))) {
                    for (final var index : structure.fields(i)) {
                        if (field.equals(structure.fieldName(index))) {
                            return structure.fieldValue(index);
                        }
                    }
                }
            }
            throw new GeometryDataException("No field " + field + " at " + path);
        }

        /**
         * Gets the default value of an attribute.
         *
         * @param path path of the attribute.
         * @return value.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the value is not valid.
         */
        private Object value(final String path) throws IOException, GeometryDataException {
            return value(path, "default");
        }

        /**
         * Gets the value of a field.
         *
         * @param path  path of the spec.
         * @param field name of the field.
         * @return value.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the value is not valid.
         */
        private Object value(final String path, final String field) throws IOException, GeometryDataException {
            return reader.read(rep(path, field));
        }

        /**
         * Decodes an inlined value.
         *
         * @param type    code of the type.
         * @param payload bits of the value.
         * @return value.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the value is not valid.
         */
        private Object inlined(final int type, final long payload) throws IOException, GeometryDataException {
            return reader.read(USDCValueRep.of(type, USDCValueRep.INLINED_BIT, payload));
        }

        /**
         * Decodes a value at a position.
         *
         * @param type     code of the type.
         * @param position position of the value.
         * @return value.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the value is not valid.
         */
        private Object outOfLine(final int type, final long position) throws IOException, GeometryDataException {
            return reader.read(USDCValueRep.of(type, 0, position));
        }
    }

    /**
     * Bytes added after those of the fixture with one or more values of each type.
     */
    private static final class Data {

        /**
         * Bytes of the fixture.
         */
        private final byte[] base;

        /**
         * Added bytes.
         */
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        /**
         * Constructor.
         *
         * @throws IOException if the fixture cannot be read.
         */
        private Data() throws IOException {
            base = Files.readAllBytes(TestFiles.get(VALUE_TYPES).toPath());
        }

        /**
         * Gets the position of the next byte.
         *
         * @return position in the layer.
         */
        private long position() {
            return (long) base.length + bytes.size();
        }

        /**
         * Adds a byte.
         *
         * @param value byte.
         * @return this.
         */
        private Data put(final int value) {
            bytes.write(value);
            return this;
        }

        /**
         * Adds zeros.
         *
         * @param count number of bytes.
         * @return this.
         */
        private Data zeros(final int count) {
            bytes.writeBytes(new byte[count]);
            return this;
        }

        /**
         * Adds an integer.
         *
         * @param value integer.
         * @return this.
         */
        private Data putInt(final int value) {
            bytes.writeBytes(ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array());
            return this;
        }

        /**
         * Adds a long.
         *
         * @param value long.
         * @return this.
         */
        private Data putLong(final long value) {
            bytes.writeBytes(ByteBuffer.allocate(Long.BYTES).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array());
            return this;
        }

        /**
         * Adds a double.
         *
         * @param value double.
         * @return this.
         */
        private Data putDouble(final double value) {
            return putLong(Double.doubleToLongBits(value));
        }
    }

    /**
     * Handler of a text layer that records the values that it keeps in memory, by the path of the spec and the name of
     * the field that has them in a crate layer.
     */
    private static final class TextValues implements USDAParser.Handler {

        /**
         * Values.
         */
        private final Map<String, Object> values = new LinkedHashMap<>();

        /**
         * Paths of the open prims.
         */
        private final List<String> prims = new ArrayList<>();

        @Override
        public void layerMetadata(final String name, final Object value) {
            values.put("/#" + ("doc".equals(name) ? "documentation" : name), value);
        }

        @Override
        public void beginPrim(final String specifier, final String typeName, final String name,
                              final Map<String, Object> metadata) {
            prims.add(prims.isEmpty() ? "/" + name : prims.get(prims.size() - 1) + "/" + name);
            put("", metadata);
        }

        @Override
        public void attribute(final String type, final String name, final boolean uniform, final Object value,
                              final Map<String, Object> metadata) {
            values.put(prims.get(prims.size() - 1) + "." + name + "#default", value);
            put("." + name, metadata);
        }

        @Override
        public USDAParser.ArraySink arrayAttribute(final String type, final String name, final boolean uniform) {
            // compared by the tests of the reader of arrays
            return null;
        }

        @Override
        public USDAParser.TimeSampleSink timeSamples(final String type, final String name, final boolean uniform) {
            // compared by the test of time samples
            return USDAParser.SKIPPED_SAMPLES;
        }

        @Override
        public void connection(final String name, final String targetPath) {
            values.put(prims.get(prims.size() - 1) + "." + name + "#connectionPaths",
                    List.of(new USDAParser.PrimPath(targetPath)));
        }

        @Override
        public void relationship(final String name, final List<String> targets) {
            // the last operation, which is the one that a crate layer is read as for a single value
            values.put(prims.get(prims.size() - 1) + "." + name + "#targetPaths",
                    targets.isEmpty() ? null : targets.stream().map(USDAParser.PrimPath::new).toList());
        }

        @Override
        public void endPrim() {
            prims.remove(prims.size() - 1);
        }

        /**
         * Records the metadata of a prim or a property.
         *
         * @param suffix   what follows the path of the prim.
         * @param metadata metadata.
         */
        private void put(final String suffix, final Map<String, Object> metadata) {
            metadata.forEach((key, value) -> values.put(prims.get(prims.size() - 1) + suffix + "#" + key, value));
        }
    }
}
