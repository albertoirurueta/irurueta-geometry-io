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

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for {@link Util}.
 */
class UtilTest {

    /**
     * short value used by the tests.
     */
    private static final short SHORT_VALUE = 5436;

    /**
     * int value used by the tests.
     */
    private static final int INT_VALUE = 231452564;

    /**
     * long value used by the tests.
     */
    private static final long LONG_VALUE = 542364326L;

    /**
     * float value used by the tests.
     */
    private static final float FLOAT_VALUE = 413632.3245f;

    /**
     * double value used by the tests.
     */
    private static final double DOUBLE_VALUE = 5324623.23636645;

    /**
     * Checks that toBigEndian converts to big endian as a big endian byte buffer for a short value.
     */
    @Test
    void toBigEndian_whenShort_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putShort(0, SHORT_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getShort(0), Util.toBigEndian(SHORT_VALUE));
    }

    /**
     * Checks that toBigEndian converts to big endian as a big endian byte buffer for a int value.
     */
    @Test
    void toBigEndian_whenInt_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putInt(0, INT_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getInt(0), Util.toBigEndian(INT_VALUE));
    }

    /**
     * Checks that toBigEndian converts to big endian as a big endian byte buffer for a long value.
     */
    @Test
    void toBigEndian_whenLong_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putLong(0, LONG_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getLong(0), Util.toBigEndian(LONG_VALUE));
    }

    /**
     * Checks that toBigEndian converts to big endian as a big endian byte buffer for a float value.
     */
    @Test
    void toBigEndian_whenFloat_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putFloat(0, FLOAT_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getFloat(0), Util.toBigEndian(FLOAT_VALUE), 0.0);
    }

    /**
     * Checks that toBigEndian converts to big endian as a big endian byte buffer for a double value.
     */
    @Test
    void toBigEndian_whenDouble_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putDouble(0, DOUBLE_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getDouble(0), Util.toBigEndian(DOUBLE_VALUE), 0.0);
    }

    /**
     * Checks that toLittleEndian converts to little endian as a byte buffer does for a short value.
     */
    @Test
    void toLittleEndian_whenShort_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putShort(0, SHORT_VALUE);
        buffer.order(ByteOrder.LITTLE_ENDIAN);

        assertEquals(buffer.getShort(0), Util.toLittleEndian(SHORT_VALUE));
    }

    /**
     * Checks that toLittleEndian converts to little endian as a byte buffer does for a int value.
     */
    @Test
    void toLittleEndian_whenInt_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putInt(0, INT_VALUE);
        buffer.order(ByteOrder.LITTLE_ENDIAN);

        assertEquals(buffer.getInt(0), Util.toLittleEndian(INT_VALUE));
    }

    /**
     * Checks that toLittleEndian converts to little endian as a byte buffer does for a long value.
     */
    @Test
    void toLittleEndian_whenLong_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putLong(0, LONG_VALUE);
        buffer.order(ByteOrder.LITTLE_ENDIAN);

        assertEquals(buffer.getLong(0), Util.toLittleEndian(LONG_VALUE));
    }

    /**
     * Checks that toLittleEndian converts to little endian as a byte buffer does for a float value.
     */
    @Test
    void toLittleEndian_whenFloat_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putFloat(0, FLOAT_VALUE);
        buffer.order(ByteOrder.LITTLE_ENDIAN);

        assertEquals(buffer.getFloat(0), Util.toLittleEndian(FLOAT_VALUE), 0.0);
    }

    /**
     * Checks that toLittleEndian converts to little endian as a byte buffer does for a double value.
     */
    @Test
    void toLittleEndian_whenDouble_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putDouble(0, DOUBLE_VALUE);
        buffer.order(ByteOrder.LITTLE_ENDIAN);

        assertEquals(buffer.getDouble(0), Util.toLittleEndian(DOUBLE_VALUE), 0.0);
    }

    /**
     * Checks that fromBigEndian converts from big endian as a big endian byte buffer for a short value.
     */
    @Test
    void fromBigEndian_whenShort_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putShort(0, SHORT_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getShort(0), Util.fromBigEndian(SHORT_VALUE));
    }

    /**
     * Checks that fromBigEndian converts from big endian as a big endian byte buffer for a int value.
     */
    @Test
    void fromBigEndian_whenInt_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putInt(0, INT_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getInt(0), Util.fromBigEndian(INT_VALUE));
    }

    /**
     * Checks that fromBigEndian converts from big endian as a big endian byte buffer for a long value.
     */
    @Test
    void fromBigEndian_whenLong_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putLong(0, LONG_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getLong(0), Util.fromBigEndian(LONG_VALUE));
    }

    /**
     * Checks that fromBigEndian converts from big endian as a big endian byte buffer for a float value.
     */
    @Test
    void fromBigEndian_whenFloat_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putFloat(0, FLOAT_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getFloat(0), Util.fromBigEndian(FLOAT_VALUE), 0.0);
    }

    /**
     * Checks that fromBigEndian converts from big endian as a big endian byte buffer for a double value.
     */
    @Test
    void fromBigEndian_whenDouble_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.BIG_ENDIAN);
        buffer.putDouble(0, DOUBLE_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getDouble(0), Util.fromBigEndian(DOUBLE_VALUE), 0.0);
    }

    /**
     * Checks that fromLittleEndian converts from little endian as a byte buffer does for a short value.
     */
    @Test
    void fromLittleEndian_whenShort_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.LITTLE_ENDIAN);
        buffer.putShort(0, SHORT_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getShort(0), Util.fromLittleEndian(SHORT_VALUE));
    }

    /**
     * Checks that fromLittleEndian converts from little endian as a byte buffer does for a int value.
     */
    @Test
    void fromLittleEndian_whenInt_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(0, INT_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getInt(0), Util.fromLittleEndian(INT_VALUE));
    }

    /**
     * Checks that fromLittleEndian converts from little endian as a byte buffer does for a long value.
     */
    @Test
    void fromLittleEndian_whenLong_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(0, LONG_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getLong(0), Util.fromLittleEndian(LONG_VALUE));
    }

    /**
     * Checks that fromLittleEndian converts from little endian as a byte buffer does for a float value.
     */
    @Test
    void fromLittleEndian_whenFloat_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.LITTLE_ENDIAN);
        buffer.putFloat(0, FLOAT_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getFloat(0), Util.fromLittleEndian(FLOAT_VALUE), 0.0);
    }

    /**
     * Checks that fromLittleEndian converts from little endian as a byte buffer does for a double value.
     */
    @Test
    void fromLittleEndian_whenDouble_matchesByteBuffer() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.order(ByteOrder.LITTLE_ENDIAN);
        buffer.putDouble(0, DOUBLE_VALUE);
        buffer.order(ByteOrder.BIG_ENDIAN);

        assertEquals(buffer.getDouble(0), Util.fromLittleEndian(DOUBLE_VALUE), 0.0);
    }

    /**
     * Checks that toEndianType delegates to toBigEndian for a short value.
     */
    @Test
    void toEndianType_whenBigEndianShort_matchesToBigEndian() {
        assertEquals(Util.toEndianType(EndianType.BIG_ENDIAN_TYPE, SHORT_VALUE),
                Util.toBigEndian(SHORT_VALUE));
    }

    /**
     * Checks that toEndianType delegates to toBigEndian for a int value.
     */
    @Test
    void toEndianType_whenBigEndianInt_matchesToBigEndian() {
        assertEquals(Util.toEndianType(EndianType.BIG_ENDIAN_TYPE, INT_VALUE),
                Util.toBigEndian(INT_VALUE));
    }

    /**
     * Checks that toEndianType delegates to toBigEndian for a long value.
     */
    @Test
    void toEndianType_whenBigEndianLong_matchesToBigEndian() {
        assertEquals(Util.toEndianType(EndianType.BIG_ENDIAN_TYPE, LONG_VALUE),
                Util.toBigEndian(LONG_VALUE));
    }

    /**
     * Checks that toEndianType delegates to toBigEndian for a float value.
     */
    @Test
    void toEndianType_whenBigEndianFloat_matchesToBigEndian() {
        assertEquals(Util.toEndianType(EndianType.BIG_ENDIAN_TYPE, FLOAT_VALUE),
                Util.toBigEndian(FLOAT_VALUE), 0.0);
    }

    /**
     * Checks that toEndianType delegates to toBigEndian for a double value.
     */
    @Test
    void toEndianType_whenBigEndianDouble_matchesToBigEndian() {
        assertEquals(Util.toEndianType(EndianType.BIG_ENDIAN_TYPE, DOUBLE_VALUE),
                Util.toBigEndian(DOUBLE_VALUE), 0.0);
    }

    /**
     * Checks that toEndianType delegates to toLittleEndian for a short value.
     */
    @Test
    void toEndianType_whenLittleEndianShort_matchesToLittleEndian() {
        assertEquals(Util.toEndianType(EndianType.LITTLE_ENDIAN_TYPE, SHORT_VALUE),
                Util.toLittleEndian(SHORT_VALUE));
    }

    /**
     * Checks that toEndianType delegates to toLittleEndian for a int value.
     */
    @Test
    void toEndianType_whenLittleEndianInt_matchesToLittleEndian() {
        assertEquals(Util.toEndianType(EndianType.LITTLE_ENDIAN_TYPE, INT_VALUE),
                Util.toLittleEndian(INT_VALUE));
    }

    /**
     * Checks that toEndianType delegates to toLittleEndian for a long value.
     */
    @Test
    void toEndianType_whenLittleEndianLong_matchesToLittleEndian() {
        assertEquals(Util.toEndianType(EndianType.LITTLE_ENDIAN_TYPE, LONG_VALUE),
                Util.toLittleEndian(LONG_VALUE));
    }

    /**
     * Checks that toEndianType delegates to toLittleEndian for a float value.
     */
    @Test
    void toEndianType_whenLittleEndianFloat_matchesToLittleEndian() {
        assertEquals(Util.toEndianType(EndianType.LITTLE_ENDIAN_TYPE, FLOAT_VALUE),
                Util.toLittleEndian(FLOAT_VALUE), 0.0);
    }

    /**
     * Checks that toEndianType delegates to toLittleEndian for a double value.
     */
    @Test
    void toEndianType_whenLittleEndianDouble_matchesToLittleEndian() {
        assertEquals(Util.toEndianType(EndianType.LITTLE_ENDIAN_TYPE, DOUBLE_VALUE),
                Util.toLittleEndian(DOUBLE_VALUE), 0.0);
    }

    /**
     * Checks that fromEndianType delegates to fromBigEndian for a short value.
     */
    @Test
    void fromEndianType_whenBigEndianShort_matchesFromBigEndian() {
        assertEquals(Util.fromEndianType(EndianType.BIG_ENDIAN_TYPE, SHORT_VALUE),
                Util.fromBigEndian(SHORT_VALUE));
    }

    /**
     * Checks that fromEndianType delegates to fromBigEndian for a int value.
     */
    @Test
    void fromEndianType_whenBigEndianInt_matchesFromBigEndian() {
        assertEquals(Util.fromEndianType(EndianType.BIG_ENDIAN_TYPE, INT_VALUE),
                Util.fromBigEndian(INT_VALUE));
    }

    /**
     * Checks that fromEndianType delegates to fromBigEndian for a long value.
     */
    @Test
    void fromEndianType_whenBigEndianLong_matchesFromBigEndian() {
        assertEquals(Util.fromEndianType(EndianType.BIG_ENDIAN_TYPE, LONG_VALUE),
                Util.fromBigEndian(LONG_VALUE));
    }

    /**
     * Checks that fromEndianType delegates to fromBigEndian for a float value.
     */
    @Test
    void fromEndianType_whenBigEndianFloat_matchesFromBigEndian() {
        assertEquals(Util.fromEndianType(EndianType.BIG_ENDIAN_TYPE, FLOAT_VALUE),
                Util.fromBigEndian(FLOAT_VALUE), 0.0);
    }

    /**
     * Checks that fromEndianType delegates to fromBigEndian for a double value.
     */
    @Test
    void fromEndianType_whenBigEndianDouble_matchesFromBigEndian() {
        assertEquals(Util.fromEndianType(EndianType.BIG_ENDIAN_TYPE, DOUBLE_VALUE),
                Util.fromBigEndian(DOUBLE_VALUE), 0.0);
    }

    /**
     * Checks that fromEndianType delegates to fromLittleEndian for a short value.
     */
    @Test
    void fromEndianType_whenLittleEndianShort_matchesFromLittleEndian() {
        assertEquals(Util.fromEndianType(EndianType.LITTLE_ENDIAN_TYPE, SHORT_VALUE),
                Util.fromLittleEndian(SHORT_VALUE));
    }

    /**
     * Checks that fromEndianType delegates to fromLittleEndian for a int value.
     */
    @Test
    void fromEndianType_whenLittleEndianInt_matchesFromLittleEndian() {
        assertEquals(Util.fromEndianType(EndianType.LITTLE_ENDIAN_TYPE, INT_VALUE),
                Util.fromLittleEndian(INT_VALUE));
    }

    /**
     * Checks that fromEndianType delegates to fromLittleEndian for a long value.
     */
    @Test
    void fromEndianType_whenLittleEndianLong_matchesFromLittleEndian() {
        assertEquals(Util.fromEndianType(EndianType.LITTLE_ENDIAN_TYPE, LONG_VALUE),
                Util.fromLittleEndian(LONG_VALUE));
    }

    /**
     * Checks that fromEndianType delegates to fromLittleEndian for a float value.
     */
    @Test
    void fromEndianType_whenLittleEndianFloat_matchesFromLittleEndian() {
        assertEquals(Util.fromEndianType(EndianType.LITTLE_ENDIAN_TYPE, FLOAT_VALUE),
                Util.fromLittleEndian(FLOAT_VALUE), 0.0);
    }

    /**
     * Checks that fromEndianType delegates to fromLittleEndian for a double value.
     */
    @Test
    void fromEndianType_whenLittleEndianDouble_matchesFromLittleEndian() {
        assertEquals(Util.fromEndianType(EndianType.LITTLE_ENDIAN_TYPE, DOUBLE_VALUE),
                Util.fromLittleEndian(DOUBLE_VALUE), 0.0);
    }
}
