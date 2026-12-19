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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Unit tests for {@link PLYDataType}.
 */
class PLYDataTypeTest {

    /**
     * Checks that every data type provides the name used in PLY headers.
     *
     * @param dataType data type.
     * @param name     expected name.
     */
    @ParameterizedTest
    @CsvSource({
            "PLY_INT8,int8",
            "PLY_UINT8,uint8",
            "PLY_INT16,int16",
            "PLY_UINT16,uint16",
            "PLY_INT32,int32",
            "PLY_UINT32,uint32",
            "PLY_FLOAT32,float32",
            "PLY_FLOAT64,float64",
            "PLY_CHAR,char",
            "PLY_UCHAR,uchar",
            "PLY_SHORT,short",
            "PLY_USHORT,ushort",
            "PLY_INT,int",
            "PLY_UINT,uint",
            "PLY_FLOAT,float",
            "PLY_DOUBLE,double"})
    void getValue_whenDataType_returnsHeaderName(final PLYDataType dataType, final String name) {
        assertEquals(name, dataType.getValue());
    }

    /**
     * Checks that every known name is converted into its data type.
     *
     * @param dataType expected data type.
     * @param name     name used in PLY headers.
     */
    @ParameterizedTest
    @CsvSource({
            "PLY_INT8,int8",
            "PLY_UINT8,uint8",
            "PLY_INT16,int16",
            "PLY_UINT16,uint16",
            "PLY_INT32,int32",
            "PLY_UINT32,uint32",
            "PLY_FLOAT32,float32",
            "PLY_FLOAT64,float64",
            "PLY_CHAR,char",
            "PLY_UCHAR,uchar",
            "PLY_SHORT,short",
            "PLY_USHORT,ushort",
            "PLY_INT,int",
            "PLY_UINT,uint",
            "PLY_FLOAT,float",
            "PLY_DOUBLE,double"})
    void forValue_whenKnownName_returnsDataType(final PLYDataType dataType, final String name) {
        assertEquals(dataType, PLYDataType.forValue(name));
    }

    /**
     * Checks that a missing name does not match any data type.
     *
     * @param name null name.
     */
    @ParameterizedTest
    @NullSource
    void forValue_whenNameIsNull_returnsNull(final String name) {
        assertNull(PLYDataType.forValue(name));
    }

    /**
     * Checks that an unknown name does not match any data type.
     *
     * @param name unknown name.
     */
    @ParameterizedTest
    @ValueSource(strings = {"invalid"})
    void forValue_whenNameIsUnknown_returnsNull(final String name) {
        assertNull(PLYDataType.forValue(name));
    }
}
