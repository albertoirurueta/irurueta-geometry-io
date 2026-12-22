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
package com.irurueta.geometry.io.internal.vtk;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link VTKDataType}.
 */
class VTKDataTypeTest {

    /**
     * Delta of the comparisons of floating point values.
     */
    private static final double DELTA = 1e-9;

    /**
     * Value of the tests of signed values.
     */
    private static final int NEGATIVE = -5;

    /**
     * Bits of the largest unsigned 64-bit integer.
     */
    private static final long ALL_BITS = -1L;

    /**
     * Value of the unsigned 64-bit integer with all its bits set.
     */
    private static final double MAX_UNSIGNED_LONG = 18446744073709551615.0;

    /**
     * Text of the unsigned 64-bit integer with all its bits set.
     */
    private static final String MAX_UNSIGNED_LONG_TEXT = "18446744073709551615";

    /**
     * Value of a byte that is negative as a signed value.
     */
    private static final int HIGH_BYTE = 200;

    /**
     * Value of a short that is negative as a signed value.
     */
    private static final int HIGH_SHORT = 60000;

    /**
     * Value of an integer that is negative as a signed value.
     */
    private static final long HIGH_INT = 4000000000L;

    /**
     * Float used in the tests.
     */
    private static final float FLOAT_VALUE = 1.5f;

    /**
     * Number of types that have an XML name.
     */
    private static final int XML_TYPES = 10;

    /**
     * Checks that every type is found by its legacy name, in any case, and by its XML name.
     *
     * @param type type to find.
     */
    @ParameterizedTest
    @EnumSource(VTKDataType.class)
    void fromLegacyName_whenNameOfType_returnsType(final VTKDataType type) {
        assertSame(type, VTKDataType.fromLegacyName(type.getLegacyName()));
        assertSame(type, VTKDataType.fromLegacyName(type.getLegacyName().toUpperCase()));
        if (type.getXmlName() != null) {
            assertSame(type, VTKDataType.fromXmlName(type.getXmlName()));
        }
    }

    /**
     * Checks the aliases of the legacy names.
     */
    @Test
    void fromLegacyName_whenAlias_returnsType() {
        assertSame(VTKDataType.INT, VTKDataType.fromLegacyName("vtkIdType"));
        assertSame(VTKDataType.INT, VTKDataType.fromLegacyName("vtktypeint32"));
        assertSame(VTKDataType.CHAR, VTKDataType.fromLegacyName("vtktypeint8"));
        assertSame(VTKDataType.UNSIGNED_CHAR, VTKDataType.fromLegacyName("vtktypeuint8"));
        assertSame(VTKDataType.SHORT, VTKDataType.fromLegacyName("vtktypeint16"));
        assertSame(VTKDataType.UNSIGNED_SHORT, VTKDataType.fromLegacyName("vtktypeuint16"));
        assertSame(VTKDataType.UNSIGNED_INT, VTKDataType.fromLegacyName("vtktypeuint32"));
        assertSame(VTKDataType.LONG, VTKDataType.fromLegacyName("vtktypeint64"));
        assertSame(VTKDataType.UNSIGNED_LONG, VTKDataType.fromLegacyName("vtktypeuint64"));
        assertSame(VTKDataType.FLOAT, VTKDataType.fromLegacyName("vtktypefloat32"));
        assertSame(VTKDataType.DOUBLE, VTKDataType.fromLegacyName("vtktypefloat64"));
        assertSame(VTKDataType.UNSIGNED_CHAR, VTKDataType.fromLegacyName("unsigned char"));
    }

    /**
     * Checks that unknown names and null give null.
     */
    @Test
    void fromLegacyName_whenUnknownOrNull_returnsNull() {
        assertNull(VTKDataType.fromLegacyName(null));
        assertNull(VTKDataType.fromLegacyName("string"));
        assertNull(VTKDataType.fromXmlName("String"));
        assertNull(VTKDataType.fromXmlName("bit"));
        assertNull(VTKDataType.fromXmlName(null));
    }

    /**
     * Checks that ten types have an XML name and that bit has none.
     */
    @Test
    void getXmlName_whenCounted_tenTypesHaveOne() {
        var count = 0;
        for (final var type : VTKDataType.values()) {
            if (type.getXmlName() != null) {
                count++;
            }
        }
        assertEquals(XML_TYPES, count);
        assertNull(VTKDataType.BIT.getXmlName());
    }

    /**
     * Checks sizes, signs and floating point flags.
     */
    @Test
    void getSize_whenAnyType_returnsSizeInBytes() {
        assertEquals(1, VTKDataType.BIT.getSize());
        assertEquals(1, VTKDataType.CHAR.getSize());
        assertEquals(1, VTKDataType.UNSIGNED_CHAR.getSize());
        assertEquals(2, VTKDataType.SHORT.getSize());
        assertEquals(2, VTKDataType.UNSIGNED_SHORT.getSize());
        assertEquals(Integer.BYTES, VTKDataType.INT.getSize());
        assertEquals(Integer.BYTES, VTKDataType.UNSIGNED_INT.getSize());
        assertEquals(Long.BYTES, VTKDataType.LONG.getSize());
        assertEquals(Long.BYTES, VTKDataType.UNSIGNED_LONG.getSize());
        assertEquals(Float.BYTES, VTKDataType.FLOAT.getSize());
        assertEquals(Double.BYTES, VTKDataType.DOUBLE.getSize());
        assertTrue(VTKDataType.INT.isSigned());
        assertFalse(VTKDataType.UNSIGNED_INT.isSigned());
        assertTrue(VTKDataType.FLOAT.isFloatingPoint());
        assertFalse(VTKDataType.LONG.isFloatingPoint());
    }

    /**
     * Checks reading signed values and values as unsigned ones from big endian and little endian buffers.
     */
    @Test
    void readLong_whenBuffers_readsWithTheirByteOrder() {
        final var big = ByteBuffer.allocate(Long.BYTES);
        big.put((byte) NEGATIVE).flip();
        assertEquals(NEGATIVE, VTKDataType.CHAR.readLong(big));
        big.clear();
        big.put((byte) HIGH_BYTE).flip();
        assertEquals(HIGH_BYTE, VTKDataType.UNSIGNED_CHAR.readLong(big));
        big.clear();
        big.put((byte) 1).flip();
        assertEquals(1, VTKDataType.BIT.readLong(big));
        big.clear();
        big.putShort((short) HIGH_SHORT).flip();
        assertEquals((short) HIGH_SHORT, VTKDataType.SHORT.readLong(big));
        big.rewind();
        assertEquals(HIGH_SHORT, VTKDataType.UNSIGNED_SHORT.readLong(big));
        big.clear();
        big.putInt((int) HIGH_INT).flip();
        assertEquals((int) HIGH_INT, VTKDataType.INT.readLong(big));
        big.rewind();
        assertEquals(HIGH_INT, VTKDataType.UNSIGNED_INT.readLong(big));
        big.clear();
        big.putLong(ALL_BITS).flip();
        assertEquals(ALL_BITS, VTKDataType.LONG.readLong(big));
        big.rewind();
        assertEquals(ALL_BITS, VTKDataType.UNSIGNED_LONG.readLong(big));
        big.clear();
        big.putFloat(FLOAT_VALUE).flip();
        assertEquals(1, VTKDataType.FLOAT.readLong(big));
        big.clear();
        big.putDouble(FLOAT_VALUE).flip();
        assertEquals(1, VTKDataType.DOUBLE.readLong(big));
        final var little = ByteBuffer.allocate(Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        little.putInt(NEGATIVE).flip();
        assertEquals(NEGATIVE, VTKDataType.INT.readLong(little));
        assertEquals(Integer.BYTES, little.position());
    }

    /**
     * Checks reading floating point values and the conversion of unsigned 64-bit integers.
     */
    @Test
    void readDouble_whenBuffers_returnsValues() {
        final var buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.putFloat(FLOAT_VALUE).flip();
        assertEquals(FLOAT_VALUE, VTKDataType.FLOAT.readDouble(buffer), DELTA);
        buffer.clear();
        buffer.putDouble(-FLOAT_VALUE).flip();
        assertEquals(-FLOAT_VALUE, VTKDataType.DOUBLE.readDouble(buffer), DELTA);
        buffer.clear();
        buffer.putLong(ALL_BITS).flip();
        assertEquals(MAX_UNSIGNED_LONG, VTKDataType.UNSIGNED_LONG.readDouble(buffer), 1.0);
        buffer.clear();
        buffer.putLong(HIGH_INT).flip();
        assertEquals(HIGH_INT, VTKDataType.UNSIGNED_LONG.readDouble(buffer), DELTA);
        buffer.clear();
        buffer.putInt(NEGATIVE).flip();
        assertEquals(NEGATIVE, VTKDataType.INT.readDouble(buffer), DELTA);
    }

    /**
     * Checks that reading without enough bytes fails.
     */
    @Test
    void readDouble_whenBufferIsShort_throwsBufferUnderflowException() {
        final var buffer = ByteBuffer.allocate(Short.BYTES);
        assertThrows(BufferUnderflowException.class, () -> VTKDataType.DOUBLE.readDouble(buffer));
    }

    /**
     * Checks parsing values written as text.
     */
    @Test
    void parseDouble_whenText_returnsValue() {
        assertEquals(FLOAT_VALUE, VTKDataType.FLOAT.parseDouble("1.5"), DELTA);
        assertEquals(NEGATIVE, VTKDataType.INT.parseDouble("-5"), DELTA);
        assertEquals(MAX_UNSIGNED_LONG, VTKDataType.UNSIGNED_LONG.parseDouble(MAX_UNSIGNED_LONG_TEXT), 1.0);
        assertThrows(NumberFormatException.class, () -> VTKDataType.INT.parseDouble("1.5"));
        assertThrows(NumberFormatException.class, () -> VTKDataType.FLOAT.parseDouble("x"));
    }

    /**
     * Checks parsing integers written as text.
     */
    @Test
    void parseLong_whenText_returnsValue() {
        assertEquals(NEGATIVE, VTKDataType.LONG.parseLong("-5"));
        assertEquals(ALL_BITS, VTKDataType.UNSIGNED_LONG.parseLong(MAX_UNSIGNED_LONG_TEXT));
        assertEquals(1, VTKDataType.DOUBLE.parseLong("1.5"));
        assertThrows(NumberFormatException.class, () -> VTKDataType.INT.parseLong("x"));
    }
}
