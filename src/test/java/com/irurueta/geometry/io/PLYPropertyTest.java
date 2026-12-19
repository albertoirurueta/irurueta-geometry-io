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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link PLYProperty}.
 */
class PLYPropertyTest {

    /**
     * Name of the properties used in tests.
     */
    private static final String NAME = "property name";

    /**
     * Name of the coordinate property used in listener tests.
     */
    private static final String COORDINATE_NAME = "x";

    /**
     * Checks that a property created without name is not valid and has no name.
     *
     * @throws NotAvailableException if value type is not available.
     */
    @Test
    void constructor_whenNameIsNull_createsInvalidScalarPropertyWithoutName() throws NotAvailableException {
        final var property = new PLYProperty(null, PLYDataType.PLY_CHAR);

        assertThrows(NotAvailableException.class, property::getName);
        assertFalse(property.isNameAvailable());
        assertEquals(PLYPropertyType.PROPERTY_PLY_SCALAR, property.getPropertyType());
        assertThrows(NotAvailableException.class, property::getLengthType);
        assertFalse(property.isLengthTypeAvailable());
        assertEquals(PLYDataType.PLY_CHAR, property.getValueType());
        assertTrue(property.isValueTypeAvailable());
        assertFalse(property.isValidProperty());
    }

    /**
     * Checks that a property created with name and value type is a valid scalar property.
     *
     * @throws NotAvailableException if name or value type are not available.
     */
    @Test
    void constructor_whenNameAndValueType_createsValidScalarProperty() throws NotAvailableException {
        final var property = new PLYProperty(NAME, PLYDataType.PLY_FLOAT32);

        assertEquals(NAME, property.getName());
        assertTrue(property.isNameAvailable());
        assertEquals(PLYPropertyType.PROPERTY_PLY_SCALAR, property.getPropertyType());
        assertThrows(NotAvailableException.class, property::getLengthType);
        assertFalse(property.isLengthTypeAvailable());
        assertEquals(PLYDataType.PLY_FLOAT32, property.getValueType());
        assertTrue(property.isValueTypeAvailable());
        assertTrue(property.isValidProperty());
    }

    /**
     * Checks that a property created with name, length type and value type is a valid list property.
     *
     * @throws NotAvailableException if name, length type or value type are not available.
     */
    @Test
    void constructor_whenNameLengthTypeAndValueType_createsValidListProperty() throws NotAvailableException {
        final var property = new PLYProperty(NAME, PLYDataType.PLY_UCHAR, PLYDataType.PLY_UINT);

        assertEquals(NAME, property.getName());
        assertTrue(property.isNameAvailable());
        assertEquals(PLYPropertyType.PROPERTY_PLY_LIST, property.getPropertyType());
        assertEquals(PLYDataType.PLY_UCHAR, property.getLengthType());
        assertTrue(property.isLengthTypeAvailable());
        assertEquals(PLYDataType.PLY_UINT, property.getValueType());
        assertTrue(property.isValueTypeAvailable());
        assertTrue(property.isValidProperty());
    }

    /**
     * Checks that newly created properties do not have any listener.
     *
     * @param property newly created property.
     */
    @ParameterizedTest
    @MethodSource("newProperties")
    void constructor_whenCreated_hasNoListeners(final PLYProperty property) {
        assertThrows(NotAvailableException.class, property::getReadValueFromBufferListener);
        assertFalse(property.isReadValueFromBufferListenerAvailable());
        assertThrows(NotAvailableException.class, property::getReadValueFromStreamListener);
        assertFalse(property.isReadValueFromStreamListenerAvailable());
        assertThrows(NotAvailableException.class, property::getReadLengthValueFromBufferListener);
        assertFalse(property.isReadLengthValueFromBufferListenerAvailable());
        assertThrows(NotAvailableException.class, property::getReadLengthValueFromStreamListener);
        assertFalse(property.isReadLengthValueFromStreamListenerAvailable());
    }

    /**
     * Checks that a list property is serialized including its length type.
     */
    @Test
    void toString_whenListProperty_includesLengthType() {
        final var property = new PLYProperty("something", PLYDataType.PLY_UCHAR, PLYDataType.PLY_UINT);

        assertEquals("property list uchar uint something\n", property.toString());
    }

    /**
     * Checks that a scalar property is serialized without length type.
     */
    @Test
    void toString_whenScalarProperty_omitsLengthType() {
        final var property = new PLYProperty(COORDINATE_NAME, PLYDataType.PLY_FLOAT32);

        assertEquals("property float32 x\n", property.toString());
    }

    /**
     * Checks that the buffer listener to read values is not available until it is set.
     */
    @Test
    void getReadValueFromBufferListener_whenNotSet_throwsNotAvailableException() {
        final var property = new PLYProperty(COORDINATE_NAME, PLYDataType.PLY_FLOAT32);

        assertThrows(NotAvailableException.class, property::getReadValueFromBufferListener);
        assertFalse(property.isReadValueFromBufferListenerAvailable());
    }

    /**
     * Checks that the buffer listener to read values is returned once it is set.
     *
     * @throws NotAvailableException if the listener is not available.
     */
    @Test
    void getReadValueFromBufferListener_whenSet_returnsListener() throws NotAvailableException {
        final var property = new PLYProperty(COORDINATE_NAME, PLYDataType.PLY_FLOAT32);
        final var listener = mock(PLYReadValueFromBufferListener.class);

        property.setReadValueFromBufferListener(listener);

        assertEquals(listener, property.getReadValueFromBufferListener());
        assertTrue(property.isReadValueFromBufferListenerAvailable());
    }

    /**
     * Checks that the stream listener to read values is not available until it is set.
     */
    @Test
    void getReadValueFromStreamListener_whenNotSet_throwsNotAvailableException() {
        final var property = new PLYProperty(COORDINATE_NAME, PLYDataType.PLY_FLOAT32);

        assertThrows(NotAvailableException.class, property::getReadValueFromStreamListener);
        assertFalse(property.isReadValueFromStreamListenerAvailable());
    }

    /**
     * Checks that the stream listener to read values is returned once it is set.
     *
     * @throws NotAvailableException if the listener is not available.
     */
    @Test
    void getReadValueFromStreamListener_whenSet_returnsListener() throws NotAvailableException {
        final var property = new PLYProperty(COORDINATE_NAME, PLYDataType.PLY_FLOAT32);
        final var listener = mock(PLYReadValueFromStreamListener.class);

        property.setReadValueFromStreamListener(listener);

        assertEquals(listener, property.getReadValueFromStreamListener());
        assertTrue(property.isReadValueFromStreamListenerAvailable());
    }

    /**
     * Checks that the buffer listener to read lengths is not available until it is set.
     */
    @Test
    void getReadLengthValueFromBufferListener_whenNotSet_throwsNotAvailableException() {
        final var property = new PLYProperty(COORDINATE_NAME, PLYDataType.PLY_FLOAT32);

        assertThrows(NotAvailableException.class, property::getReadLengthValueFromBufferListener);
        assertFalse(property.isReadLengthValueFromBufferListenerAvailable());
    }

    /**
     * Checks that the buffer listener to read lengths is returned once it is set.
     *
     * @throws NotAvailableException if the listener is not available.
     */
    @Test
    void getReadLengthValueFromBufferListener_whenSet_returnsListener() throws NotAvailableException {
        final var property = new PLYProperty(COORDINATE_NAME, PLYDataType.PLY_FLOAT32);
        final var listener = mock(PLYReadValueFromBufferListener.class);

        property.setReadLengthValueFromBufferListener(listener);

        assertEquals(listener, property.getReadLengthValueFromBufferListener());
        assertTrue(property.isReadLengthValueFromBufferListenerAvailable());
    }

    /**
     * Checks that the stream listener to read lengths is not available until it is set.
     */
    @Test
    void getReadLengthValueFromStreamListener_whenNotSet_throwsNotAvailableException() {
        final var property = new PLYProperty(COORDINATE_NAME, PLYDataType.PLY_FLOAT32);

        assertThrows(NotAvailableException.class, property::getReadLengthValueFromStreamListener);
        assertFalse(property.isReadLengthValueFromStreamListenerAvailable());
    }

    /**
     * Checks that the stream listener to read lengths is returned once it is set.
     *
     * @throws NotAvailableException if the listener is not available.
     */
    @Test
    void getReadLengthValueFromStreamListener_whenSet_returnsListener() throws NotAvailableException {
        final var property = new PLYProperty(COORDINATE_NAME, PLYDataType.PLY_FLOAT32);
        final var listener = mock(PLYReadValueFromStreamListener.class);

        property.setReadLengthValueFromStreamListener(listener);

        assertEquals(listener, property.getReadLengthValueFromStreamListener());
        assertTrue(property.isReadLengthValueFromStreamListenerAvailable());
    }

    /**
     * Checks that the value type is returned when available.
     *
     * @throws NotAvailableException if the value type is not available.
     */
    @Test
    void getValueType_whenAvailable_returnsValueType() throws NotAvailableException {
        final var property = new PLYProperty(NAME, PLYDataType.PLY_FLOAT);

        assertTrue(property.isValueTypeAvailable());
        assertEquals(PLYDataType.PLY_FLOAT, property.getValueType());
    }

    /**
     * Checks that requesting the value type fails when it is not available.
     */
    @Test
    void getValueType_whenNotAvailable_throwsNotAvailableException() {
        final var property = new PLYProperty(NAME, null);

        assertFalse(property.isValueTypeAvailable());
        assertThrows(NotAvailableException.class, property::getValueType);
    }

    /**
     * Provides newly created properties of every kind.
     *
     * @return properties without name, scalar properties and list properties.
     */
    private static Stream<PLYProperty> newProperties() {
        return Stream.of(new PLYProperty(null, PLYDataType.PLY_CHAR),
                new PLYProperty(NAME, PLYDataType.PLY_FLOAT32),
                new PLYProperty(NAME, PLYDataType.PLY_UCHAR, PLYDataType.PLY_UINT));
    }
}
