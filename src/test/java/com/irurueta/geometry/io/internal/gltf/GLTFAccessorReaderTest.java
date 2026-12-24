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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link GLTFAccessorReader}.
 */
class GLTFAccessorReaderTest {

    /**
     * Number of elements whose data is larger than a block.
     */
    private static final int MANY_ELEMENTS = 20000;

    /**
     * Distance between interleaved elements, which does not divide the size of a block.
     */
    private static final int WIDE_STRIDE = 20;

    /**
     * Number of bytes of the indices and values of three sparse entries.
     */
    private static final int SPARSE_DATA_BYTES = 20;

    /**
     * Seed of the randomiser.
     */
    private static final long SEED = 987654L;

    /**
     * Number of random elements.
     */
    private static final int ELEMENTS = 500;

    /**
     * Allowed error when comparing floats.
     */
    private static final float ERROR = 1e-6f;

    /**
     * Bytes of padding at the start of the buffer, to test offsets.
     */
    private static final int PREFIX = 8;

    /**
     * Size of the blocks in which data is read.
     */
    private static final int BLOCK = 64;

    /**
     * Bytes that precede the buffer in the file.
     */
    private static final int BUFFER_START = 16;

    /**
     * Number of components of a {@code VEC3}.
     */
    private static final int VEC3_COMPONENTS = 3;

    /**
     * Number of one-byte scalars that are read.
     */
    private static final int SCALAR_BYTE_COUNT = 4;

    /**
     * Number of bytes of three shorts.
     */
    private static final int THREE_SHORTS_BYTES = 6;

    /**
     * Lowest value of a signed short.
     */
    private static final int MIN_SHORT = -32768;

    /**
     * Highest value of a signed short.
     */
    private static final int MAX_SHORT = 32767;

    /**
     * Number of two-byte scalars that are read.
     */
    private static final int SHORT_COUNT = 3;

    /**
     * Number of bytes of two integers.
     */
    private static final int TWO_INTS_BYTES = 8;

    /**
     * Integer that is written to the test data.
     */
    private static final int INT_SAMPLE = 7;

    /**
     * Number of interleaved elements.
     */
    private static final int STRIDED_ELEMENTS = 3;

    /**
     * Number of components of a {@code MAT3}.
     */
    private static final int MAT3_COMPONENTS = 9;

    /**
     * Number of bytes of two shorts.
     */
    private static final int TWO_SHORTS_BYTES = 4;

    /**
     * Highest value of an unsigned short.
     */
    private static final int MAX_UNSIGNED_SHORT = 65535;

    /**
     * Short that is written to the test data.
     */
    private static final int SHORT_SAMPLE = 3;

    /**
     * Number of bytes of one integer.
     */
    private static final int ONE_INT_BYTES = 4;

    /**
     * Number of bytes of one float.
     */
    private static final int ONE_FLOAT_BYTES = 4;

    /**
     * Number of bytes of the buffer of an accessor that has no buffer view.
     */
    private static final int ZEROS_BUFFER_BYTES = 4;

    /**
     * Number of values of the accessor that has no buffer view.
     */
    private static final int ZEROS_VALUES = 6;

    /**
     * Value that fills the destination before it is overwritten.
     */
    private static final float FILL_VALUE = 5.0f;

    /**
     * Number of elements of the accessor that has no buffer view.
     */
    private static final int ZEROS_ELEMENTS = 3;

    /**
     * Index of the first sparse substitution of the large accessor.
     */
    private static final int SPARSE_FIRST_INDEX = 70;

    /**
     * Index of the second sparse substitution of the large accessor.
     */
    private static final int SPARSE_SECOND_INDEX = 199;

    /**
     * Value of the first sparse substitution of the large accessor.
     */
    private static final int SPARSE_FIRST_VALUE = -2;

    /**
     * Value of the second sparse substitution of the large accessor.
     */
    private static final int SPARSE_SECOND_VALUE = -3;

    /**
     * Number of elements of the block that is read around a sparse substitution.
     */
    private static final int READ_BLOCK_SIZE = 3;

    /**
     * First element of the block that is read around a sparse substitution.
     */
    private static final int READ_START = 69;

    /**
     * Number of bytes of the buffer of the integer sparse accessor.
     */
    private static final int SPARSE_BUFFER_BYTES = 16;

    /**
     * Index of the second sparse substitution of the integer accessor.
     */
    private static final int SPARSE_INT_INDEX = 4;

    /**
     * First integer value of the sparse substitution.
     */
    private static final int SPARSE_FIRST_INT = 11;

    /**
     * Second integer value of the sparse substitution.
     */
    private static final int SPARSE_SECOND_INT = 22;

    /**
     * Number of elements of the integer sparse accessor.
     */
    private static final int SPARSE_INT_COUNT = 6;

    /**
     * Sparse index that is repeated.
     */
    private static final int UNORDERED_INDEX = 3;

    /**
     * Number of elements of the sparse accessors that are rejected.
     */
    private static final int ACCESSOR_COUNT = 5;

    /**
     * Offset in bytes of the sparse values of the accessors that are rejected.
     */
    private static final int SPARSE_VALUES_OFFSET = 8;

    /**
     * Sparse index that is not below the number of elements.
     */
    private static final int OUT_OF_RANGE_INDEX = 5;

    /**
     * Number of bytes of the buffer used to check invalid layouts.
     */
    private static final int INVALID_LAYOUT_BUFFER_BYTES = 64;

    /**
     * Number of bytes of the buffer used to check invalid ranges.
     */
    private static final int READ_RANGE_BUFFER_BYTES = 16;

    /**
     * Length of the destination used to check invalid ranges.
     */
    private static final int DEST_LENGTH = 4;

    /**
     * First element of a range that exceeds the accessor.
     */
    private static final int OUT_OF_RANGE_START = 3;

    /**
     * Temporary folder.
     */
    @TempDir
    File folder;

    /**
     * Checks that floats are read with every file access.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readFloats_whenFloatVec3_readsBothReaders() throws Exception {
        final var random = new Random(SEED);
        final var expected = new float[ELEMENTS * 3];
        final var data = ByteBuffer.allocate(PREFIX + expected.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        data.position(PREFIX);
        for (var i = 0; i < expected.length; i++) {
            expected[i] = random.nextFloat();
            data.putFloat(expected[i]);
        }
        final var bytes = data.array();
        for (final var mapped : new boolean[]{true, false}) {
            try (var fileAccess = open(bytes, mapped)) {
                final var view = new GLTFAccessorReader.View(BUFFER_START, bytes.length, 0, bytes.length, PREFIX, 0);
                final var accessor = new GLTFAccessorReader(fileAccess, ELEMENTS, GLTFFormat.COMPONENT_TYPE_FLOAT,
                        GLTFFormat.TYPE_VEC3, false, view, null);
                assertEquals(ELEMENTS, accessor.getCount());
                assertEquals(VEC3_COMPONENTS, accessor.getComponents());
                assertArrayEquals(expected, readAll(accessor), ERROR);
            }
        }
    }

    /**
     * Checks every integer component type, normalised or not.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readFloats_whenIntegerTypes_convertsAndNormalizes() throws Exception {
        final var bytes = new byte[]{(byte) 0x80, 127, 0, (byte) 255};
        assertArrayEquals(new float[]{-128, 127, 0, -1},
                readScalars(bytes, GLTFFormat.COMPONENT_TYPE_BYTE, false, SCALAR_BYTE_COUNT), ERROR);
        assertArrayEquals(new float[]{-1, 1, 0, -1 / 127.0f},
                readScalars(bytes, GLTFFormat.COMPONENT_TYPE_BYTE, true, SCALAR_BYTE_COUNT), ERROR);
        assertArrayEquals(new float[]{128, 127, 0, 255},
                readScalars(bytes, GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE, false, SCALAR_BYTE_COUNT), ERROR);
        assertArrayEquals(new float[]{128 / 255.0f, 127 / 255.0f, 0, 1},
                readScalars(bytes, GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE, true, SCALAR_BYTE_COUNT), ERROR);

        final var shorts = ByteBuffer.allocate(THREE_SHORTS_BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) MIN_SHORT).putShort((short) MAX_SHORT).putShort((short) -1).array();
        assertArrayEquals(new float[]{-32768, 32767, -1},
                readScalars(shorts, GLTFFormat.COMPONENT_TYPE_SHORT, false, SHORT_COUNT), ERROR);
        assertArrayEquals(new float[]{-1, 1, -1 / 32767.0f},
                readScalars(shorts, GLTFFormat.COMPONENT_TYPE_SHORT, true, SHORT_COUNT), ERROR);
        assertArrayEquals(new float[]{32768, 32767, 65535},
                readScalars(shorts, GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT, false, SHORT_COUNT), ERROR);
        assertArrayEquals(new float[]{32768 / 65535.0f, 32767 / 65535.0f, 1},
                readScalars(shorts, GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT, true, SHORT_COUNT), ERROR);

        final var ints = ByteBuffer.allocate(TWO_INTS_BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(INT_SAMPLE)
                .putInt(-1).array();
        assertArrayEquals(new float[]{7, 4294967295f},
                readScalars(ints, GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT, false, 2), ERROR);
    }

    /**
     * Checks that interleaved data is read using the stride.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readFloats_whenInterleaved_usesByteStride() throws Exception {
        final var stride = 20;
        final var data = ByteBuffer.allocate(stride * 3).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < STRIDED_ELEMENTS; i++) {
            data.position(i * stride);
            data.putFloat(i).putFloat(i + 0.5f);
        }
        final var bytes = data.array();
        try (var fileAccess = open(bytes, true)) {
            final var view = new GLTFAccessorReader.View(BUFFER_START, bytes.length, 0, bytes.length, 0, stride);
            final var accessor = new GLTFAccessorReader(fileAccess, 3, GLTFFormat.COMPONENT_TYPE_FLOAT,
                    GLTFFormat.TYPE_VEC2, false, view, null);
            assertArrayEquals(new float[]{0, 0.5f, 1, 1.5f, 2, 2.5f}, readAll(accessor), ERROR);
        }
    }

    /**
     * Checks that matrix columns are padded to 4 bytes.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readFloats_whenByteMat3_skipsColumnPadding() throws Exception {
        final var bytes = new byte[]{1, 2, 3, 0, 4, 5, 6, 0, 7, 8, 9, 0};
        try (var fileAccess = open(bytes, false)) {
            final var view = new GLTFAccessorReader.View(BUFFER_START, bytes.length, 0, bytes.length, 0, 0);
            final var accessor = new GLTFAccessorReader(fileAccess, 1, GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE,
                    "MAT3", false, view, null);
            assertEquals(MAT3_COMPONENTS, accessor.getComponents());
            assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6, 7, 8, 9}, readAll(accessor), ERROR);
        }
    }

    /**
     * Checks integer reading, including indices larger than the range of a signed int.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readInts_whenUnsignedShortAndInt_readsValuesOrFails() throws Exception {
        final var shorts = ByteBuffer.allocate(TWO_SHORTS_BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) MAX_UNSIGNED_SHORT)
                .putShort((short) SHORT_SAMPLE).array();
        try (var fileAccess = open(shorts, true)) {
            final var view = new GLTFAccessorReader.View(BUFFER_START, 4, 0, 4, 0, 0);
            final var accessor = new GLTFAccessorReader(fileAccess, 2, GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT,
                    GLTFFormat.TYPE_SCALAR, false, view, null);
            final var result = new int[2];
            accessor.readInts(0, 2, result, 0);
            assertArrayEquals(new int[]{65535, 3}, result);
        }
        final var ints = ByteBuffer.allocate(ONE_INT_BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(-1).array();
        try (var fileAccess = open(ints, true)) {
            final var view = new GLTFAccessorReader.View(BUFFER_START, 4, 0, 4, 0, 0);
            final var accessor = new GLTFAccessorReader(fileAccess, 1, GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT,
                    GLTFFormat.TYPE_SCALAR, false, view, null);
            final var result = new int[1];
            assertThrows(GeometryDataException.class, () -> accessor.readInts(0, 1, result, 0));
        }
    }

    /**
     * Checks that floats cannot be read as integers.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readInts_whenFloatAccessor_throwsGeometryDataException() throws Exception {
        final var bytes = new byte[ONE_FLOAT_BYTES];
        try (var fileAccess = open(bytes, true)) {
            final var view = new GLTFAccessorReader.View(BUFFER_START, 4, 0, 4, 0, 0);
            final var accessor = new GLTFAccessorReader(fileAccess, 1, GLTFFormat.COMPONENT_TYPE_FLOAT,
                    GLTFFormat.TYPE_SCALAR, false, view, null);
            assertThrows(GeometryDataException.class, () -> accessor.readInts(0, 1, new int[1], 0));
        }
    }

    /**
     * Checks that an accessor without buffer view is read as zeros.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readFloats_whenNoBufferView_returnsZeros() throws Exception {
        try (var fileAccess = open(new byte[ZEROS_BUFFER_BYTES], true)) {
            final var accessor = new GLTFAccessorReader(fileAccess, 3, GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT,
                    GLTFFormat.TYPE_VEC2, false, null, null);
            final var result = new float[ZEROS_VALUES];
            Arrays.fill(result, FILL_VALUE);
            accessor.readFloats(0, ZEROS_ELEMENTS, result, 0);
            assertArrayEquals(new float[ZEROS_VALUES], result, ERROR);
            final var ints = new int[]{9, 9};
            accessor.readInts(1, 1, ints, 0);
            assertArrayEquals(new int[]{0, 0}, ints);
        }
    }

    /**
     * Checks sparse substitution over base data, across blocks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readFloats_whenSparseWithBaseData_mergesValues() throws Exception {
        final var count = 200;
        final var data = ByteBuffer.allocate(count * 4 + 3 * 2 + 2 + 3 * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < count; i++) {
            data.putFloat(i);
        }
        final var indicesOffset = data.position();
        data.putShort((short) 0).putShort((short) SPARSE_FIRST_INDEX).putShort((short) SPARSE_SECOND_INDEX)
                .putShort((short) 0);
        final var valuesOffset = data.position();
        data.putFloat(-1).putFloat(SPARSE_FIRST_VALUE).putFloat(SPARSE_SECOND_VALUE);
        final var bytes = data.array();
        final var expected = new float[count];
        for (var i = 0; i < count; i++) {
            expected[i] = i;
        }
        expected[0] = -1;
        expected[70] = SPARSE_FIRST_VALUE;
        expected[199] = SPARSE_SECOND_VALUE;
        for (final var mapped : new boolean[]{true, false}) {
            try (var fileAccess = open(bytes, mapped)) {
                final var accessor = sparseAccessor(fileAccess, bytes.length, count, true, indicesOffset, valuesOffset);
                assertArrayEquals(expected, readAll(accessor), ERROR);
                final var block = new float[READ_BLOCK_SIZE];
                accessor.readFloats(READ_START, READ_BLOCK_SIZE, block, 0);
                assertArrayEquals(new float[]{69, -2, 71}, block, ERROR);
            }
        }
    }

    /**
     * Checks sparse substitution without base data and for integers.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readInts_whenSparseWithoutBaseData_mergesIntoZeros() throws Exception {
        final var data = ByteBuffer.allocate(SPARSE_BUFFER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        data.putShort((short) 1).putShort((short) SPARSE_INT_INDEX).putInt(0);
        final var valuesOffset = data.position();
        data.putFloat(0).putFloat(0);
        final var bytes = data.array();
        // values are unsigned ints stored as the accessor type
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(valuesOffset, SPARSE_FIRST_INT).putInt(valuesOffset + 4, SPARSE_SECOND_INT);
        try (var fileAccess = open(bytes, true)) {
            final var indices = new GLTFAccessorReader.View(BUFFER_START, bytes.length, 0, bytes.length, 0, 0);
            final var values = new GLTFAccessorReader.View(BUFFER_START, bytes.length, 0, bytes.length,
                    valuesOffset, 0);
            final var sparse = new GLTFAccessorReader.Sparse(2, indices, GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT,
                    values);
            final var accessor = new GLTFAccessorReader(fileAccess, 6, GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT,
                    GLTFFormat.TYPE_SCALAR, false, null, sparse);
            final var result = new int[SPARSE_INT_COUNT];
            accessor.readInts(0, SPARSE_INT_COUNT, result, 0);
            assertArrayEquals(new int[]{0, 11, 0, 0, 22, 0}, result);
        }
    }

    /**
     * Checks that sparse indices that do not increase strictly are rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenSparseIndicesNotIncreasing_throwsGeometryDataException() throws Exception {
        final var data = ByteBuffer.allocate(8 + 8).order(ByteOrder.LITTLE_ENDIAN);
        data.putShort((short) UNORDERED_INDEX).putShort((short) UNORDERED_INDEX).putInt(0).putFloat(1).putFloat(2);
        final var bytes = data.array();
        try (var fileAccess = open(bytes, true)) {
            assertThrows(GeometryDataException.class,
                    () -> sparseAccessor(fileAccess, bytes.length, ACCESSOR_COUNT, false, 0, SPARSE_VALUES_OFFSET));
        }
    }

    /**
     * Checks that a sparse index out of the accessor is rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenSparseIndexOutOfCount_throwsGeometryDataException() throws Exception {
        final var data = ByteBuffer.allocate(8 + 8).order(ByteOrder.LITTLE_ENDIAN);
        data.putShort((short) 1).putShort((short) OUT_OF_RANGE_INDEX).putInt(0).putFloat(1).putFloat(2);
        final var bytes = data.array();
        try (var fileAccess = open(bytes, true)) {
            assertThrows(GeometryDataException.class,
                    () -> sparseAccessor(fileAccess, bytes.length, ACCESSOR_COUNT, false, 0, SPARSE_VALUES_OFFSET));
        }
    }

    /**
     * Checks the layout validations done by the constructor.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenLayoutInvalid_throwsGeometryDataException() throws Exception {
        try (var fileAccess = open(new byte[INVALID_LAYOUT_BUFFER_BYTES], true)) {
            final var f = GLTFFormat.COMPONENT_TYPE_FLOAT;
            final var vec3 = GLTFFormat.TYPE_VEC3;
            // data out of the view
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 6, f, vec3, false,
                    view(64, 0, 64, 0, 0), null));
            // view out of the buffer
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 1, f, vec3, false,
                    view(64, 32, 64, 0, 0), null));
            // offset not aligned
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 1, f, vec3, false,
                    view(64, 0, 64, 2, 0), null));
            // stride smaller than the element or unaligned
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 1, f, vec3, false,
                    view(64, 0, 64, 0, 8), null));
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 1, f, vec3, false,
                    view(64, 0, 64, 0, 14), null));
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 1, f, vec3, false,
                    view(64, 0, 64, 0, -4), null));
            // negative values
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, -1, f, vec3, false, null,
                    null));
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 1, f, vec3, false,
                    view(64, -1, 64, 0, 0), null));
            // unknown type and component type, and normalisation of floats
            assertThrows(GeometryDataException.class, () ->
                    new GLTFAccessorReader(fileAccess, 1, f, "VEC5", false, null,
                    null));
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 1,
                    GLTFFormat.COMPONENT_TYPE_INT, vec3, false, null, null));
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 1, f, vec3, true, null,
                    null));
            // wrong sparse
            final var v = view(64, 0, 64, 0, 0);
            final var us = GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT;
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 2, f, vec3, false, null,
                    new GLTFAccessorReader.Sparse(3, v, us, v)));
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 2, f, vec3, false, null,
                    new GLTFAccessorReader.Sparse(1, v, f, v)));
        }
    }

    /**
     * Checks that counts that overflow are detected before reading.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenCountOverflows_throwsGeometryDataException() throws Exception {
        try (var fileAccess = open(new byte[INVALID_LAYOUT_BUFFER_BYTES], true)) {
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, Long.MAX_VALUE,
                    GLTFFormat.COMPONENT_TYPE_FLOAT, GLTFFormat.TYPE_VEC4, false, view(64, 0, 64, 0, 0), null));
            assertThrows(GeometryDataException.class, () -> new GLTFAccessorReader(fileAccess, 2,
                    GLTFFormat.COMPONENT_TYPE_FLOAT, GLTFFormat.TYPE_SCALAR, false,
                    new GLTFAccessorReader.View(0, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, 4, 0), null));
        }
    }

    /**
     * Checks that blocks out of the accessor or the array are rejected, and that null arguments fail.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readFloats_whenRangeInvalid_throwsGeometryDataException() throws Exception {
        try (var fileAccess = open(new byte[READ_RANGE_BUFFER_BYTES], true)) {
            final var accessor = new GLTFAccessorReader(fileAccess, 4, GLTFFormat.COMPONENT_TYPE_FLOAT,
                    GLTFFormat.TYPE_SCALAR, false, view(16, 0, 16, 0, 0), null);
            final var dest = new float[DEST_LENGTH];
            assertThrows(GeometryDataException.class, () -> accessor.readFloats(OUT_OF_RANGE_START, 2, dest, 0));
            assertThrows(GeometryDataException.class, () -> accessor.readFloats(-1, 1, dest, 0));
            assertThrows(GeometryDataException.class, () -> accessor.readFloats(0, DEST_LENGTH, dest, 1));
            assertThrows(IllegalArgumentException.class, () -> accessor.readFloats(0, 1, null, 0));
            assertThrows(IllegalArgumentException.class, () -> new GLTFAccessorReader(null, 1,
                    GLTFFormat.COMPONENT_TYPE_FLOAT, GLTFFormat.TYPE_SCALAR, false, null, null));
        }
    }

    /**
     * Checks that data larger than a block is read with every file access, interleaved or not, with a few calls to the
     * file access.
     *
     * @throws Exception never happens.
     */
    @Test
    void readFloats_whenDataIsLargerThanABlock_readsByBlocks() throws Exception {
        final var random = new Random(SEED);
        for (final var stride : new int[]{VEC3_COMPONENTS * ONE_FLOAT_BYTES, WIDE_STRIDE}) {
            final var expected = new float[MANY_ELEMENTS * VEC3_COMPONENTS];
            final var data = ByteBuffer.allocate(MANY_ELEMENTS * stride).order(ByteOrder.LITTLE_ENDIAN);
            for (var i = 0; i < expected.length; i++) {
                expected[i] = random.nextFloat();
                data.putFloat(i / VEC3_COMPONENTS * stride + i % VEC3_COMPONENTS * ONE_FLOAT_BYTES, expected[i]);
            }
            for (final var mapped : new boolean[]{true, false}) {
                try (var fileAccess = spy(open(data.array(), mapped))) {
                    final var accessor = new GLTFAccessorReader(fileAccess, MANY_ELEMENTS,
                            GLTFFormat.COMPONENT_TYPE_FLOAT, GLTFFormat.TYPE_VEC3, false,
                            view(data.capacity(), 0, data.capacity(), 0, stride), null);

                    assertArrayEquals(expected, readAll(accessor), 0.0f);

                    final var blocks = data.capacity() / GLTFAccessorReader.BUFFER_SIZE + 2;
                    verify(fileAccess, atMost(blocks)).read(any(byte[].class), anyInt(), anyInt());
                    verify(fileAccess, never()).readFloat(any());
                }
            }
        }
    }

    /**
     * Checks that elements can be read in any order, also with sparse data.
     *
     * @throws Exception never happens.
     */
    @Test
    void readFloats_whenBlocksAreReadInAnyOrder_readsSameValues() throws Exception {
        final var data = ByteBuffer.allocate(SPARSE_DATA_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        // three entries: the elements 1, 70 and 199 are replaced by 10, 20 and 30
        data.putShort((short) 1).putShort((short) SPARSE_FIRST_INDEX).putShort((short) SPARSE_SECOND_INDEX);
        data.position(SPARSE_VALUES_OFFSET);
        final var values = new float[]{10.0f, 20.0f, 30.0f};
        data.asFloatBuffer().put(values);
        try (var fileAccess = open(data.array(), true)) {
            final var length = data.capacity();
            final var sparse = new GLTFAccessorReader.Sparse(3, view(length, 0, length, 0, 0),
                    GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT, view(length, 0, length, SPARSE_VALUES_OFFSET, 0));
            final var accessor = new GLTFAccessorReader(fileAccess, SPARSE_SECOND_INDEX + 1L,
                    GLTFFormat.COMPONENT_TYPE_FLOAT, GLTFFormat.TYPE_SCALAR, false, null, sparse);
            final var last = new float[2];
            final var first = new float[2];
            final var middle = new float[2];

            accessor.readFloats(SPARSE_SECOND_INDEX - 1L, 2, last, 0);
            accessor.readFloats(0, 2, first, 0);
            accessor.readFloats(SPARSE_FIRST_INDEX, 2, middle, 0);

            assertArrayEquals(new float[]{0.0f, values[2]}, last);
            assertArrayEquals(new float[]{0.0f, values[0]}, first);
            assertArrayEquals(new float[]{values[1], 0.0f}, middle);
        }
    }

    /**
     * Checks that a file that ends before its declared length is an error.
     *
     * @throws Exception never happens.
     */
    @Test
    void readFloats_whenFileIsShorterThanDeclared_throwsGeometryDataException() throws Exception {
        try (var fileAccess = open(new byte[ONE_FLOAT_BYTES], true)) {
            final var accessor = new GLTFAccessorReader(fileAccess, 2, GLTFFormat.COMPONENT_TYPE_FLOAT,
                    GLTFFormat.TYPE_SCALAR, false, view(TWO_INTS_BYTES, 0, TWO_INTS_BYTES, 0, 0), null);

            assertThrows(GeometryDataException.class, () -> accessor.readFloats(0, 2, new float[2], 0));
        }
    }

    /**
     * Creates a view of the test buffer.
     *
     * @param length     length of the buffer and of the view.
     * @param viewOffset offset of the view.
     * @param viewLength length of the view.
     * @param byteOffset offset of the accessor.
     * @param stride     byte stride.
     * @return the view.
     */
    private static GLTFAccessorReader.View view(final long length, final long viewOffset, final long viewLength,
                                                final long byteOffset, final int stride) {
        return new GLTFAccessorReader.View(BUFFER_START, length, viewOffset, viewLength, byteOffset, stride);
    }

    /**
     * Creates a float scalar accessor, sparse with unsigned short indices.
     *
     * @param fileAccess    file access.
     * @param length        length of the buffer.
     * @param count         number of elements.
     * @param withBase      whether the accessor has base data at the start of the buffer.
     * @param indicesOffset offset of the indices.
     * @param valuesOffset  offset of the values.
     * @return the accessor.
     * @throws Exception if the layout is not valid.
     */
    private static GLTFAccessorReader sparseAccessor(final AbstractFileAccess fileAccess, final long length,
                                                     final long count, final boolean withBase,
                                                     final long indicesOffset, final long valuesOffset)
            throws Exception {
        final var indices = new GLTFAccessorReader.View(BUFFER_START, length, 0, length, indicesOffset, 0);
        final var values = new GLTFAccessorReader.View(BUFFER_START, length, 0, length, valuesOffset, 0);
        final var sparse = new GLTFAccessorReader.Sparse(withBase ? 3 : 2, indices,
                GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT, values);
        final var base = withBase ? view(length, 0, length, 0, 0) : null;
        return new GLTFAccessorReader(fileAccess, count, GLTFFormat.COMPONENT_TYPE_FLOAT, GLTFFormat.TYPE_SCALAR,
                false, base, sparse);
    }

    /**
     * Reads scalars of a component type from bytes.
     *
     * @param bytes         data.
     * @param componentType component type.
     * @param normalized    whether values are normalised.
     * @param count         number of elements.
     * @return values.
     * @throws Exception if something fails.
     */
    private float[] readScalars(final byte[] bytes, final int componentType, final boolean normalized,
                                final int count) throws Exception {
        try (var fileAccess = open(bytes, true)) {
            final var accessor = new GLTFAccessorReader(fileAccess, count, componentType, GLTFFormat.TYPE_SCALAR,
                    normalized, view(bytes.length, 0, bytes.length, 0, 0), null);
            return readAll(accessor);
        }
    }

    /**
     * Reads all elements by blocks.
     *
     * @param accessor accessor.
     * @return all values.
     * @throws Exception if something fails.
     */
    private static float[] readAll(final GLTFAccessorReader accessor) throws Exception {
        final var count = (int) accessor.getCount();
        final var result = new float[count * accessor.getComponents()];
        var done = 0;
        while (done < count) {
            final var n = Math.min(BLOCK, count - done);
            accessor.readFloats(done, n, result, done * accessor.getComponents());
            done += n;
        }
        return result;
    }

    /**
     * Writes data to a file after a prefix and opens it.
     *
     * @param bytes  data.
     * @param mapped whether to use the mapped file access.
     * @return the file access.
     * @throws IOException if the file cannot be written or read.
     */
    private AbstractFileAccess open(final byte[] bytes, final boolean mapped) throws IOException {
        final var file = File.createTempFile("accessor", ".bin", folder);
        final var all = new byte[BUFFER_START + bytes.length];
        System.arraycopy(bytes, 0, all, BUFFER_START, bytes.length);
        Files.write(file.toPath(), all);
        return mapped ? new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)
                : new FileAccess(file, FileChannel.MapMode.READ_ONLY);
    }
}
