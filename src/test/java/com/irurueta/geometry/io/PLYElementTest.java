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

import java.util.LinkedList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link PLYElement}.
 */
class PLYElementTest {

    /**
     * Name of the element and property used in tests.
     */
    private static final String NAME = "name";

    /**
     * Number of instances of the element used in tests.
     */
    private static final long NUMBER_OF_INSTANCES = 2143245L;

    /**
     * Checks that an element created without name has no name and is not valid.
     *
     * @throws NotAvailableException if properties are not available.
     */
    @Test
    void constructor_whenNameIsNull_createsElementWithoutNameAndNotValid() throws NotAvailableException {
        final var element = new PLYElement(null, NUMBER_OF_INSTANCES);

        assertThrows(NotAvailableException.class, element::getName);
        assertFalse(element.isNameAvailable());
        assertEquals(NUMBER_OF_INSTANCES, element.getNumberOfInstances());
        assertTrue(element.getProperties().isEmpty());
        assertTrue(element.arePropertiesAvailable());
        assertFalse(element.isValidElement());
    }

    /**
     * Checks that an element created with name and number of instances is valid and has no properties.
     *
     * @throws NotAvailableException if name is not available.
     */
    @Test
    void constructor_whenNameAndNumberOfInstances_createsValidElementWithoutProperties()
            throws NotAvailableException {
        final var element = new PLYElement(NAME, NUMBER_OF_INSTANCES);

        assertEquals(NAME, element.getName());
        assertTrue(element.isNameAvailable());
        assertEquals(NUMBER_OF_INSTANCES, element.getNumberOfInstances());
        assertTrue(element.getProperties().isEmpty());
        assertTrue(element.arePropertiesAvailable());
        assertTrue(element.isValidElement());
    }

    /**
     * Checks that an element created with a property contains such property.
     *
     * @throws NotAvailableException if name is not available.
     */
    @Test
    void constructor_whenProperty_createsValidElementContainingProperty() throws NotAvailableException {
        final var property = new PLYProperty(NAME, PLYDataType.PLY_FLOAT32);
        final var element = new PLYElement(NAME, NUMBER_OF_INSTANCES, property);

        assertEquals(NAME, element.getName());
        assertTrue(element.isNameAvailable());
        assertEquals(NUMBER_OF_INSTANCES, element.getNumberOfInstances());
        assertFalse(element.getProperties().isEmpty());
        assertTrue(element.getProperties().contains(property));
        assertTrue(element.arePropertiesAvailable());
        assertTrue(element.isValidElement());
    }

    /**
     * Checks that an element created with a list of properties keeps such list.
     *
     * @throws NotAvailableException if name is not available.
     */
    @Test
    void constructor_whenPropertyList_createsValidElementWithGivenProperties() throws NotAvailableException {
        final var properties = new LinkedList<PLYProperty>();
        final var element = new PLYElement(NAME, NUMBER_OF_INSTANCES, properties);

        assertEquals(NAME, element.getName());
        assertTrue(element.isNameAvailable());
        assertEquals(NUMBER_OF_INSTANCES, element.getNumberOfInstances());
        assertEquals(properties, element.getProperties());
        assertTrue(element.arePropertiesAvailable());
        assertTrue(element.isValidElement());
    }

    /**
     * Checks that an element is serialized including its properties.
     */
    @Test
    void toString_whenElementHasProperty_includesProperty() {
        final var property = new PLYProperty(NAME, PLYDataType.PLY_FLOAT32);
        final var element = new PLYElement(NAME, NUMBER_OF_INSTANCES, property);

        assertEquals(element.toString(), "element name " + NUMBER_OF_INSTANCES + "\n" + property);
    }
}
