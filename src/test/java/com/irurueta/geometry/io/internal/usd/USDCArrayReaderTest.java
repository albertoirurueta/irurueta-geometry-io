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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.TestFiles;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for {@link USDCArrayReader}. Arrays of the fixtures are compared with {@link USDCTestReader} and with the text
 * that they were converted from, and other arrays are built byte by byte.
 */
class USDCArrayReaderTest {

    /**
     * Fixture with one or more values of each type.
     */
    private static final String VALUE_TYPES = "usd/usdcat-value-types.usdc";

    /**
     * Fixture with arrays of each numeric type.
     */
    private static final String ARRAY_TYPES = "usd/usdcat-array-types.usdc";

    /**
     * Text of the fixture with arrays of each numeric type.
     */
    private static final String ARRAY_TYPES_TEXT = "usd/authored-array-types.usda";

    /**
     * Number of bytes before the data of a built layer.
     */
    private static final int PADDING = 8;

    /**
     * Number of elements of the compressed arrays of the tests.
     */
    private static final int COUNT = 20;

    /**
     * Number of elements of an array that is too short to be compressed.
     */
    private static final int SHORT_COUNT = 15;

    /**
     * Number of types whose arrays can be read.
     */
    private static final int SUPPORTED_TYPES = 27;

    /**
     * Number of half values.
     */
    private static final int HALVES = 1 << Short.SIZE;

    /**
     * Largest unsigned 32-bit integer.
     */
    private static final long LARGE_UINT = 4_294_967_295L;

    /**
     * Integer that needs 64 bits.
     */
    private static final long WIDE_VALUE = 10_000_000_000L;

    /**
     * Integer that does not fit in a signed 32-bit integer.
     */
    private static final long LARGE_VALUE = 4_000_000_000L;

    /**
     * Position or size over the end of a built layer.
     */
    private static final long OUT_OF_LAYER = 1000L;

    /**
     * Number of elements that the compressed data cannot hold.
     */
    private static final int HUGE_COUNT = 1_000_000;

    /**
     * Largest number of significant digits of a half in text.
     */
    private static final int HALF_PRECISION = 6;

    /**
     * Number of integers whose codes share a byte.
     */
    private static final int CODES_PER_BYTE = 4;

    /**
     * Number of elements that is one more than those of a built array.
     */
    private static final long WRONG_COUNT = 3L;

    /**
     * Flag of a parameter that sets the bit of array edits.
     */
    private static final int ARRAY_EDIT_FLAG = 8;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path directory;

    /**
     * Checks read: gives the numbers of an independent decoder, when arrays of the fixtures.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenArraysOfTheFixtures_givesTheNumbersOfAnIndependentDecoder() throws Exception {
        final var types = new HashSet<Integer>();
        for (final var fixture : List.of(VALUE_TYPES, ARRAY_TYPES)) {
            final var file = TestFiles.get(fixture);
            final var decoder = new USDCTestReader(Files.readAllBytes(file.toPath()));
            try (var input = open(file)) {
                final var reader = new USDCArrayReader(input);
                for (final var spec : decoder.getSpecs()) {
                    for (final var entry : spec.reps().entrySet()) {
                        final var rep = entry.getValue();
                        final var type = USDCValueRep.type(rep);
                        if (!USDCValueRep.isArray(rep) || !USDCArrayReader.isSupported(type)) {
                            continue;
                        }
                        types.add(type);
                        final var sink = new Recorder();
                        reader.read(rep, sink);

                        final var expected = expected(type, spec.fields().get(entry.getKey()));
                        assertArrayEquals(expected, sink.array(), spec.path());
                        assertEquals(expected.length,
                                reader.count(rep) * USDCArrayReader.components(type), spec.path());
                    }
                }
            }
        }
        assertEquals(SUPPORTED_TYPES, types.size());
    }

    /**
     * Checks read: gives the numbers of the text, when arrays of a converted text.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenArraysOfAConvertedText_givesTheNumbersOfTheText() throws Exception {
        final var text = new TextArrays();
        new USDAParser(new ByteArrayInputStream(Files.readAllBytes(TestFiles.get(ARRAY_TYPES_TEXT).toPath())), text)
                .parse();
        final var file = TestFiles.get(ARRAY_TYPES);
        try (var input = open(file)) {
            final var structure = USDCStructure.read(input);
            final var reader = new USDCArrayReader(input);
            for (final var entry : text.arrays.entrySet()) {
                final var sink = new Recorder();
                reader.read(rep(structure, "/Root." + entry.getKey()), sink);

                assertArrayEquals(entry.getValue().array(), sink.array(), entry.getKey());
            }
        }
        assertFalse(text.arrays.isEmpty());
    }

    /**
     * Checks read: calls the method of each type, when integers and floats.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenIntegersAndFloats_callsTheMethodOfEachType() throws Exception {
        final var file = TestFiles.get(ARRAY_TYPES);
        try (var input = open(file)) {
            final var structure = USDCStructure.read(input);
            final var reader = new USDCArrayReader(input);
            final var integers = new Recorder();
            reader.read(rep(structure, "/Root.uintsShort"), integers);
            final var floats = new Recorder();
            reader.read(rep(structure, "/Root.float3s"), floats);
            final var doubles = new Recorder();
            reader.read(rep(structure, "/Root.double3s"), doubles);

            assertEquals(List.of(1L, 2L, LARGE_UINT), integers.values);
            assertTrue(floats.values.stream().allMatch(Float.class::isInstance));
            assertTrue(doubles.values.stream().allMatch(Double.class::isInstance));
        }
    }

    /**
     * Checks read: gives no numbers, when payload is zero.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenPayloadIsZero_givesNoNumbers() throws Exception {
        try (var input = layer(new Data())) {
            final var reader = new USDCArrayReader(input);
            final var sink = new Recorder();
            final var rep = USDCValueRep.of(USDCValueRep.TYPE_INT, USDCValueRep.ARRAY_BIT, 0);

            reader.read(rep, sink);

            assertTrue(sink.values.isEmpty());
            assertEquals(0, reader.count(rep));
        }
    }

    /**
     * Checks read: only checks the arrays, when sink is null.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenSinkIsNull_onlyChecksTheArrays() throws Exception {
        final var file = TestFiles.get(ARRAY_TYPES);
        try (var input = open(file)) {
            final var reader = new USDCArrayReader(input);
            for (final var spec : new USDCTestReader(Files.readAllBytes(file.toPath())).getSpecs()) {
                for (final var rep : spec.reps().values()) {
                    if (USDCValueRep.isArray(rep) && USDCArrayReader.isSupported(USDCValueRep.type(rep))) {
                        assertDoesNotThrow(() -> reader.read(rep, null));
                    }
                }
            }
        }
    }

    /**
     * Checks read: gives them, when numbers compressed as integers.
     *
     * @param type code of the type of the value.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(ints = {USDCValueRep.TYPE_HALF, USDCValueRep.TYPE_FLOAT, USDCValueRep.TYPE_DOUBLE})
    void read_whenNumbersCompressedAsIntegers_givesThem(final int type) throws Exception {
        final var values = new long[COUNT];
        for (var i = 0; i < COUNT; i++) {
            values[i] = i - SHORT_COUNT;
        }
        final var data = new Data().putLong(COUNT).put((byte) 'i').block(values, false);
        try (var input = layer(data)) {
            final var sink = new Recorder();
            new USDCArrayReader(input).read(compressed(type), sink);

            assertArrayEquals(Arrays.stream(values).asDoubleStream().toArray(), sink.array());
            assertDoesNotThrow(() -> new USDCArrayReader(input).read(compressed(type), null));
        }
    }

    /**
     * Checks read: gives them, when numbers compressed with a table.
     *
     * @param type code of the type of the value.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(ints = {USDCValueRep.TYPE_HALF, USDCValueRep.TYPE_FLOAT, USDCValueRep.TYPE_DOUBLE})
    void read_whenNumbersCompressedWithATable_givesThem(final int type) throws Exception {
        final var indexes = new long[COUNT];
        final var expected = new double[COUNT];
        final var table = new double[] {0.5, -1.5, 4.0};
        for (var i = 0; i < COUNT; i++) {
            indexes[i] = i % table.length;
            expected[i] = table[i % table.length];
        }
        final var data = new Data().putLong(COUNT).put((byte) 't').putInt(table.length);
        for (final var value : table) {
            data.putNumber(type, value);
        }
        data.block(indexes, false);
        try (var input = layer(data)) {
            final var sink = new Recorder();
            new USDCArrayReader(input).read(compressed(type), sink);

            assertArrayEquals(expected, sink.array());
            assertDoesNotThrow(() -> new USDCArrayReader(input).read(compressed(type), null));
        }
    }

    /**
     * Checks read: gives them, when compressed integers.
     *
     * @param type code of the type of the value.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(ints = {USDCValueRep.TYPE_INT, USDCValueRep.TYPE_UINT, USDCValueRep.TYPE_INT64,
            USDCValueRep.TYPE_UINT64})
    void read_whenCompressedIntegers_givesThem(final int type) throws Exception {
        final var wide = type == USDCValueRep.TYPE_INT64 || type == USDCValueRep.TYPE_UINT64;
        final var large = wide ? WIDE_VALUE : LARGE_VALUE;
        final var values = new long[COUNT];
        for (var i = 0; i < COUNT; i++) {
            values[i] = i + large;
        }
        final var data = new Data().putLong(COUNT).block(values, wide);
        try (var input = layer(data)) {
            final var sink = new Recorder();
            new USDCArrayReader(input).read(compressed(type), sink);

            final var expected = Arrays.stream(values)
                    .map(v -> type == USDCValueRep.TYPE_INT ? (int) v : v).boxed().toList();
            assertEquals(expected, sink.values);
        }
    }

    /**
     * Checks read: reads raw elements, when compressed bit with few elements.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenCompressedBitWithFewElements_readsRawElements() throws Exception {
        final var data = new Data().putLong(SHORT_COUNT);
        for (var i = 0; i < SHORT_COUNT; i++) {
            data.putInt(i);
        }
        try (var input = layer(data)) {
            final var sink = new Recorder();
            new USDCArrayReader(input).read(compressed(USDCValueRep.TYPE_INT), sink);

            assertEquals(SHORT_COUNT, sink.values.size());
            assertEquals((long) SHORT_COUNT - 1, sink.values.get(SHORT_COUNT - 1));
        }
    }

    /**
     * Checks read: fails, when unsigned integer does not fit.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenUnsignedIntegerDoesNotFit_fails() throws Exception {
        final var raw = new Data().putLong(1).putLong(-1);
        assertReadFails(raw, USDCValueRep.of(USDCValueRep.TYPE_UINT64, USDCValueRep.ARRAY_BIT, PADDING));

        final var values = new long[COUNT];
        values[0] = -1;
        assertReadFails(new Data().putLong(COUNT).block(values, true), compressed(USDCValueRep.TYPE_UINT64));
    }

    /**
     * Checks read: fails, when count is wrong.
     *
     * @param count wrong number of elements.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(longs = {-1L, Long.MAX_VALUE, Long.MIN_VALUE, WRONG_COUNT})
    void read_whenCountIsWrong_fails(final long count) throws Exception {
        assertReadFails(new Data().putLong(count).putInt(1).putInt(2),
                USDCValueRep.of(USDCValueRep.TYPE_INT, USDCValueRep.ARRAY_BIT, PADDING));
    }

    /**
     * Checks read: fails, when payload is out of the layer.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenPayloadIsOutOfTheLayer_fails() throws Exception {
        assertReadFails(new Data(), USDCValueRep.of(USDCValueRep.TYPE_INT, USDCValueRep.ARRAY_BIT, OUT_OF_LAYER));
    }

    /**
     * Checks read: fails, when compressed size is wrong.
     *
     * @param size wrong size.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(longs = {-1L, Long.MAX_VALUE, OUT_OF_LAYER})
    void read_whenCompressedSizeIsWrong_fails(final long size) throws Exception {
        assertReadFails(new Data().putLong(COUNT).putLong(size).putInt(0), compressed(USDCValueRep.TYPE_INT));
    }

    /**
     * Checks read: fails, when compressed data cannot hold the count.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenCompressedDataCannotHoldTheCount_fails() throws Exception {
        final var data = new Data().putLong(HUGE_COUNT).putLong(Integer.BYTES).putInt(0);

        assertReadFails(data, compressed(USDCValueRep.TYPE_INT));
        try (var input = layer(data)) {
            final var reader = new USDCArrayReader(input);
            assertThrows(GeometryDataException.class, () -> reader.read(compressed(USDCValueRep.TYPE_INT), null));
        }
    }

    /**
     * Checks read: fails, when unknown compression code.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenUnknownCompressionCode_fails() throws Exception {
        assertReadFails(new Data().putLong(COUNT).put((byte) 'x'), compressed(USDCValueRep.TYPE_FLOAT));
    }

    /**
     * Checks read: fails, when size of table is wrong.
     *
     * @param size wrong size.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, COUNT + 1, SHORT_COUNT})
    void read_whenSizeOfTableIsWrong_fails(final int size) throws Exception {
        assertReadFails(new Data().putLong(COUNT).put((byte) 't').putInt(size).putInt(0),
                compressed(USDCValueRep.TYPE_FLOAT));
    }

    /**
     * Checks read: fails, when table is over the limit.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void read_whenTableIsOverTheLimit_fails() throws Exception {
        final var size = USDAParser.MAX_IN_MEMORY_ELEMENTS + 1;
        final var data = new Data().putLong(size).put((byte) 't').putInt(size);
        for (var i = 0; i < size; i++) {
            data.putInt(i);
        }

        assertReadFails(data, compressed(USDCValueRep.TYPE_FLOAT));
    }

    /**
     * Checks read: fails, when index of table is wrong.
     *
     * @param index wrong index.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(longs = {1L, -1L})
    void read_whenIndexOfTableIsWrong_fails(final long index) throws Exception {
        final var indexes = new long[COUNT];
        indexes[COUNT - 1] = index;

        assertReadFails(new Data().putLong(COUNT).put((byte) 't').putInt(1).putInt(0).block(indexes, false),
                compressed(USDCValueRep.TYPE_FLOAT));
    }

    /**
     * Checks read: fails, when representation is wrong.
     *
     * @param type code of the type of the value.
     * @param array 1 for an array.
     * @param flags bits of the representation to set.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @CsvSource({
            // not an array
            "3, 0, 0",
            // inlined
            "3, 1, 1",
            // array edit
            "3, 1, 8",
            // types that cannot be read
            "1, 1, 0", "11, 1, 0", "63, 1, 0",
            // types that are never compressed
            "2, 1, 2", "24, 1, 2", "56, 1, 2"})
    void read_whenRepresentationIsWrong_fails(final int type, final int array, final int flags) throws Exception {
        final var bits = (array == 1 ? USDCValueRep.ARRAY_BIT : 0L)
                | ((flags & 1) != 0 ? USDCValueRep.INLINED_BIT : 0L)
                | ((flags & 2) != 0 ? USDCValueRep.COMPRESSED_BIT : 0L)
                | ((flags & ARRAY_EDIT_FLAG) != 0 ? USDCValueRep.ARRAY_EDIT_BIT : 0L);

        assertReadFails(new Data().putLong(0), USDCValueRep.of(type, bits, PADDING));
    }

    /**
     * Checks halfValue: gives the same half with at most six digits, when any finite half.
     */
    @Test
    void halfValue_whenAnyFiniteHalf_givesTheSameHalfWithAtMostSixDigits() {
        for (var bits = 0; bits < HALVES; bits++) {
            final var value = Float.float16ToFloat((short) bits);
            final var result = USDCArrayReader.halfValue((short) bits);
            if (Float.isNaN(value)) {
                assertTrue(Float.isNaN(result));
            } else if (Float.isInfinite(value) || value == 0.0f) {
                assertEquals(Float.floatToIntBits(value), Float.floatToIntBits(result));
            } else {
                assertEquals((short) bits, Float.floatToFloat16(result));
                assertTrue(new BigDecimal(Float.toString(result)).stripTrailingZeros().precision() <= HALF_PRECISION);
            }
        }
    }

    /**
     * Checks halfValue: gives the number that text has, when known half.
     *
     * @param bits bits of the half.
     * @param text number that text has.
     */
    @ParameterizedTest
    // bits of a half and what usdcat writes for it
    @CsvSource({"0x1400, 0.000976562", "0x2e66, 0.0999756", "0x3555, 0.333252", "0x3e00, 1.5", "0x7bff, 65504",
            "0x0001, 5.96046e-08", "0xae66, -0.0999756"})
    void halfValue_whenKnownHalf_givesTheNumberThatTextHas(final String bits, final String text) {
        assertEquals(Float.parseFloat(text), USDCArrayReader.halfValue((short) Integer.decode(bits).intValue()));
    }

    /**
     * Checks that reading an array of a built layer fails.
     *
     * @param data bytes of the layer after its padding.
     * @param rep  value representation.
     * @throws IOException           if the file cannot be used.
     * @throws GeometryDataException if the layer cannot be opened.
     */
    private void assertReadFails(final Data data, final long rep) throws IOException, GeometryDataException {
        try (var input = layer(data)) {
            final var reader = new USDCArrayReader(input);
            final var sink = new Recorder();
            assertThrows(GeometryDataException.class, () -> reader.read(rep, sink));
        }
    }

    /**
     * Writes a built layer and opens it.
     *
     * @param data bytes after the padding.
     * @return the layer.
     * @throws IOException           if the file cannot be used.
     * @throws GeometryDataException if the layer cannot be opened.
     */
    private USDCInput layer(final Data data) throws IOException, GeometryDataException {
        final var path = Files.createTempFile(directory, "layer", ".usdc");
        final var out = new ByteArrayOutputStream();
        out.write(new byte[PADDING]);
        out.write(data.bytes.toByteArray());
        Files.write(path, out.toByteArray());
        return open(path.toFile());
    }

    /**
     * Gets the representation of a compressed array at the start of the data of a built layer.
     *
     * @param type code of the type.
     * @return representation.
     */
    private static long compressed(final int type) {
        return USDCValueRep.of(type, USDCValueRep.ARRAY_BIT | USDCValueRep.COMPRESSED_BIT, PADDING);
    }

    /**
     * Opens a layer.
     *
     * @param file file.
     * @return the layer.
     * @throws IOException           if the file cannot be used.
     * @throws GeometryDataException if the layer cannot be opened.
     */
    private static USDCInput open(final File file) throws IOException, GeometryDataException {
        final var channel = FileChannel.open(file.toPath(), StandardOpenOption.READ);
        return new USDCInput(channel, 0, channel.size());
    }

    /**
     * Gets the representation of the default value of an attribute.
     *
     * @param structure structure of the layer.
     * @param path      path of the attribute.
     * @return representation.
     * @throws GeometryDataException if the structure is not valid.
     */
    private static long rep(final USDCStructure structure, final String path) throws GeometryDataException {
        for (var i = 0; i < structure.pathCount(); i++) {
            if (structure.hasPath(i) && structure.hasSpec(i) && path.equals(structure.path(i))) {
                for (final var field : structure.fields(i)) {
                    if ("default".equals(structure.fieldName(field))) {
                        return structure.fieldValue(field);
                    }
                }
            }
        }
        throw new GeometryDataException("No value: " + path);
    }

    /**
     * Gets the numbers that are expected for an array, from the value that the independent decoder gives.
     *
     * @param type  code of the type.
     * @param value decoded value.
     * @return numbers as text has them.
     */
    private static double[] expected(final int type, final Object value) {
        final double[] result;
        if (value instanceof double[] doubles) {
            result = doubles.clone();
        } else if (value instanceof int[] ints) {
            result = Arrays.stream(ints)
                    .mapToDouble(v -> type == USDCValueRep.TYPE_UINT ? Integer.toUnsignedLong(v) : v).toArray();
        } else if (value instanceof long[] longs) {
            result = Arrays.stream(longs).asDoubleStream().toArray();
        } else {
            final var floats = (float[]) value;
            result = new double[floats.length];
            final var half = type == USDCValueRep.TYPE_HALF || type == USDCValueRep.TYPE_QUATH
                    || type == USDCValueRep.TYPE_VEC2H || type == USDCValueRep.TYPE_VEC3H
                    || type == USDCValueRep.TYPE_VEC4H;
            for (var i = 0; i < floats.length; i++) {
                final var text = half ? String.format(java.util.Locale.ROOT, "%.6g", floats[i])
                        : Float.toString(floats[i]);
                result[i] = Double.parseDouble(text);
            }
        }
        if (type == USDCValueRep.TYPE_QUATD || type == USDCValueRep.TYPE_QUATF || type == USDCValueRep.TYPE_QUATH) {
            final var components = USDCArrayReader.components(type);
            final var reordered = new double[result.length];
            for (var i = 0; i < result.length; i++) {
                final var index = i % components;
                reordered[i] = result[i - index + (index + components - 1) % components];
            }
            return reordered;
        }
        return result;
    }

    /**
     * Bytes of a built layer.
     */
    private static final class Data {

        /**
         * Bytes.
         */
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        /**
         * Adds a byte.
         *
         * @param value byte.
         * @return this.
         */
        private Data put(final byte value) {
            bytes.write(value);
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
         * Adds a floating point number.
         *
         * @param type  code of its type.
         * @param value number.
         * @return this.
         */
        private Data putNumber(final int type, final double value) {
            if (type == USDCValueRep.TYPE_DOUBLE) {
                return putLong(Double.doubleToLongBits(value));
            }
            if (type == USDCValueRep.TYPE_FLOAT) {
                return putInt(Float.floatToIntBits((float) value));
            }
            final var half = Float.floatToFloat16((float) value);
            return put((byte) half).put((byte) (half >> Byte.SIZE));
        }

        /**
         * Adds a block of compressed integers, whose differences are all stored with their whole size.
         *
         * @param values integers.
         * @param wide   true for 64-bit integers.
         * @return this.
         */
        private Data block(final long[] values, final boolean wide) {
            final var width = wide ? Long.BYTES : Integer.BYTES;
            final var codesSize = (values.length + CODES_PER_BYTE - 1) / CODES_PER_BYTE;
            final var data = ByteBuffer.allocate(width + codesSize + values.length * width)
                    .order(ByteOrder.LITTLE_ENDIAN);
            data.position(width);
            for (var i = 0; i < codesSize; i++) {
                final var codes = Math.min(CODES_PER_BYTE, values.length - CODES_PER_BYTE * i);
                data.put((byte) ((1 << 2 * codes) - 1));
            }
            var previous = 0L;
            for (final var value : values) {
                if (wide) {
                    data.putLong(value - previous);
                } else {
                    data.putInt((int) (value - previous));
                }
                previous = value;
            }
            final var compressed = USDCCompression.compress(data.array(), 0, data.capacity());
            putLong(compressed.length);
            bytes.writeBytes(compressed);
            return this;
        }
    }

    /**
     * Sink that records the numbers with their Java types.
     */
    private static final class Recorder implements USDAParser.ArraySink {

        /**
         * Numbers.
         */
        private final List<Object> values = new ArrayList<>();

        @Override
        public void integer(final long value) {
            values.add(value);
        }

        @Override
        public void number(final double value) {
            values.add(value);
        }

        @Override
        public void number(final float value) {
            values.add(value);
        }

        @Override
        public void end(final Map<String, Object> metadata) {
            // not used
        }

        /**
         * Gets the numbers as a heap sink has them.
         *
         * @return numbers.
         */
        private double[] array() {
            return values.stream().mapToDouble(value -> value instanceof Float
                    ? Double.parseDouble(value.toString()) : ((Number) value).doubleValue()).toArray();
        }
    }

    /**
     * Handler of a text layer that records its numeric arrays.
     */
    private static final class TextArrays implements USDAParser.Handler {

        /**
         * Numbers of each array.
         */
        private final Map<String, Recorder> arrays = new LinkedHashMap<>();

        @Override
        public void layerMetadata(final String name, final Object value) {
            // not used
        }

        @Override
        public void beginPrim(final String specifier, final String typeName, final String name,
                              final Map<String, Object> metadata) {
            // not used
        }

        @Override
        public void attribute(final String type, final String name, final boolean uniform, final Object value,
                              final Map<String, Object> metadata) {
            // not used
        }

        @Override
        public USDAParser.ArraySink arrayAttribute(final String type, final String name, final boolean uniform) {
            final var result = new Recorder();
            arrays.put(name, result);
            return result;
        }

        @Override
        public USDAParser.TimeSampleSink timeSamples(final String type, final String name, final boolean uniform) {
            return USDAParser.SKIPPED_SAMPLES;
        }

        @Override
        public void connection(final String name, final String targetPath) {
            // not used
        }

        @Override
        public void relationship(final String name, final List<String> targets) {
            // not used
        }

        @Override
        public void endPrim() {
            // not used
        }
    }
}
