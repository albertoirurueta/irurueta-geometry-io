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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link HeaderPLY}.
 */
class HeaderPLYTest {

    /**
     * Name of the element and property used in tests.
     */
    private static final String NAME = "name";

    /**
     * Number of instances of the element used in tests.
     */
    private static final long NUMBER_OF_INSTANCES = 2143245L;

    /**
     * Comment added to headers in tests.
     */
    private static final String COMMENT = "a comment";

    /**
     * Object information added to headers in tests.
     */
    private static final String OBJ_INFO = "some info";

    /**
     * Checks that a new header uses ASCII storage mode.
     */
    @Test
    void constructor_whenCreated_usesAsciiStorageMode() {
        final var header = new HeaderPLY();

        assertEquals(PLYStorageMode.PLY_ASCII, header.getStorageMode());
    }

    /**
     * Checks that a new header is empty.
     */
    @Test
    void constructor_whenCreated_hasNoElementsCommentsNorObjInfos() {
        final var header = new HeaderPLY();

        assertTrue(header.getElements().isEmpty());
        assertTrue(header.getComments().isEmpty());
        assertTrue(header.getObjInfos().isEmpty());
    }

    /**
     * Checks that a header containing an element is serialized including such element.
     */
    @Test
    void toString_whenHeaderHasElement_includesElement() {
        final var header = new HeaderPLY();

        final var property = new PropertyPLY(NAME, DataTypePLY.PLY_FLOAT32);
        final var element = new ElementPLY(NAME, NUMBER_OF_INSTANCES, property);
        header.getElements().add(element);

        assertEquals("ply\nformat ascii 1.0\n" + element + "end_header\n", header.toString());
    }

    /**
     * Checks that little endian storage mode, comments and object information are serialized.
     */
    @Test
    void toString_whenLittleEndianWithCommentsAndObjInfos_includesThem() {
        final var header = createHeaderWithCommentAndObjInfo();
        header.setStorageMode(PLYStorageMode.PLY_LITTLE_ENDIAN);

        assertEquals("ply\nformat binary_little_endian 1.0\ncomment a comment\nobj_info some info\nend_header\n",
                header.toString());
    }

    /**
     * Checks that big endian storage mode, comments and object information are serialized.
     */
    @Test
    void toString_whenBigEndianWithCommentsAndObjInfos_includesThem() {
        final var header = createHeaderWithCommentAndObjInfo();
        header.setStorageMode(PLYStorageMode.PLY_BIG_ENDIAN);

        assertEquals("ply\nformat binary_big_endian 1.0\ncomment a comment\nobj_info some info\nend_header\n",
                header.toString());
    }

    /**
     * Checks that the format line only contains the version when there is no storage mode.
     */
    @Test
    void toString_whenStorageModeIsNull_omitsStorageMode() {
        final var header = createHeaderWithCommentAndObjInfo();
        header.setStorageMode(null);

        assertEquals("ply\n1.0\ncomment a comment\nobj_info some info\nend_header\n", header.toString());
    }

    /**
     * Creates a header containing a comment and object information.
     *
     * @return created header.
     */
    private static HeaderPLY createHeaderWithCommentAndObjInfo() {
        final var header = new HeaderPLY();
        header.getComments().add(COMMENT);
        header.getObjInfos().add(OBJ_INFO);
        return header;
    }
}
