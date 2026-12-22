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
package com.irurueta.geometry.io.internal.threemf;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link ThreeMFModel} and its records.
 */
class ThreeMFModelTest {

    /**
     * Tolerance of comparisons of values.
     */
    private static final double ABSOLUTE_ERROR = 1e-12;

    /**
     * Length of the internal transforms.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Identifier of an object.
     */
    private static final int OBJECT_ID = 7;

    /**
     * Another identifier of an object.
     */
    private static final int OTHER_OBJECT_ID = 8;

    /**
     * Name of a part.
     */
    private static final String PART = "/3D/other.model";

    /**
     * Transform text with a translation.
     */
    private static final String TRANSFORM_TEXT = "1 2 3 4 5 6 7 8 9 10 11 12";

    /**
     * Number of triangles of a mesh.
     */
    private static final long TRIANGLES = 3L;

    /**
     * Position of the triangles of a mesh.
     */
    private static final long POSITION = 4L;

    /**
     * Maximum value of a color component.
     */
    private static final int MAX_COMPONENT = 255;

    /**
     * Color component out of range.
     */
    private static final int BAD_COMPONENT = 256;

    /**
     * Checks that the identity has ones in the diagonal only.
     */
    @Test
    void identity_whenCalled_returnsIdentityMatrix() {
        final var expected = new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

        assertArrayEquals(expected, ThreeMFModel.identity(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that the 12 values become a column-major matrix with the translation in the last column.
     */
    @Test
    void parseTransform_whenTwelveValues_returnsColumnMajorMatrix() {
        final var expected = new double[]{1, 2, 3, 0, 4, 5, 6, 0, 7, 8, 9, 0, 10, 11, 12, 1};

        assertArrayEquals(expected, ThreeMFModel.parseTransform(TRANSFORM_TEXT), ABSOLUTE_ERROR);
    }

    /**
     * Checks that extra white space and line breaks are accepted.
     */
    @Test
    void parseTransform_whenWhiteSpaceVaries_returnsMatrix() {
        final var text = "  1\t0 0\n0 1 0  0 0 1\r\n0.5 -2e1 3  ";
        final var expected = new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0.5, -20, 3, 1};

        assertArrayEquals(expected, ThreeMFModel.parseTransform(text), ABSOLUTE_ERROR);
    }

    /**
     * Checks that a null text is rejected.
     */
    @Test
    void parseTransform_whenNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> ThreeMFModel.parseTransform(null));
    }

    /**
     * Checks that an empty text is rejected.
     */
    @Test
    void parseTransform_whenEmpty_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> ThreeMFModel.parseTransform("  "));
    }

    /**
     * Checks that fewer values are rejected.
     */
    @Test
    void parseTransform_whenElevenValues_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> ThreeMFModel.parseTransform("1 2 3 4 5 6 7 8 9 10 11"));
    }

    /**
     * Checks that more values are rejected.
     */
    @Test
    void parseTransform_whenThirteenValues_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> ThreeMFModel.parseTransform(TRANSFORM_TEXT + " 13"));
    }

    /**
     * Checks that a value that is not a number is rejected.
     */
    @Test
    void parseTransform_whenValueIsNotNumber_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> ThreeMFModel.parseTransform("1 2 3 4 5 6 7 8 9 10 11 abc"));
    }

    /**
     * Checks that NaN is rejected.
     */
    @Test
    void parseTransform_whenValueIsNaN_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> ThreeMFModel.parseTransform("NaN 2 3 4 5 6 7 8 9 10 11 12"));
    }

    /**
     * Checks that infinity is rejected.
     */
    @Test
    void parseTransform_whenValueIsInfinite_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> ThreeMFModel.parseTransform("1 2 3 4 5 6 7 8 9 10 11 Infinity"));
    }

    /**
     * Checks that a key needs a part.
     */
    @Test
    void objectKey_whenPartIsNull_throwsNullPointerException() {
        assertThrows(NullPointerException.class, () -> new ThreeMFModel.ObjectKey(null, OBJECT_ID));
    }

    /**
     * Checks that keys are equal when part and identifier are.
     */
    @Test
    void objectKey_whenSameValues_areEqual() {
        assertEquals(new ThreeMFModel.ObjectKey(PART, OBJECT_ID), new ThreeMFModel.ObjectKey(PART, OBJECT_ID));
        assertNotEquals(new ThreeMFModel.ObjectKey(PART, OBJECT_ID), new ThreeMFModel.ObjectKey(PART, OTHER_OBJECT_ID));
    }

    /**
     * Checks that a mesh with valid values keeps them.
     */
    @Test
    void meshData_whenValid_keepsValues() {
        final var mesh = new ThreeMFModel.MeshData("n", 1L, 2L, TRIANGLES, POSITION, ThreeMFModel.NO_PROPERTY,
                ThreeMFModel.NO_PROPERTY);

        assertEquals("n", mesh.name());
        assertEquals(TRIANGLES, mesh.triangleCount());
        assertEquals(POSITION, mesh.trianglePosition());
    }

    /**
     * Checks that a negative count is rejected.
     */
    @Test
    void meshData_whenVertexCountIsNegative_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.MeshData(null, -1L, 0L, 0L, 0L, 0, 0));
    }

    /**
     * Checks that a negative position is rejected.
     */
    @Test
    void meshData_whenTrianglePositionIsNegative_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.MeshData(null, 0L, 0L, 0L, -1L, 0, 0));
    }

    /**
     * Checks that a negative vertex position is rejected.
     */
    @Test
    void meshData_whenVertexPositionIsNegative_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.MeshData(null, 0L, -1L, 0L, 0L, 0, 0));
    }

    /**
     * Checks that a negative triangle count is rejected.
     */
    @Test
    void meshData_whenTriangleCountIsNegative_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.MeshData(null, 0L, 0L, -1L, 0L, 0, 0));
    }

    /**
     * Checks that a component copies its transform on the way in and on the way out.
     */
    @Test
    void component_whenTransformChanges_keepsCopy() {
        final var key = new ThreeMFModel.ObjectKey("", OBJECT_ID);
        final var transform = ThreeMFModel.identity();
        final var component = new ThreeMFModel.Component(key, transform);

        transform[0] = 2.0;
        final var returned = component.transform();
        returned[1] = 2.0;

        assertArrayEquals(ThreeMFModel.identity(), component.transform(), ABSOLUTE_ERROR);
        assertNotSame(returned, component.transform());
    }

    /**
     * Checks equality and hash code of components.
     */
    @Test
    void component_whenSameValues_areEqual() {
        final var key = new ThreeMFModel.ObjectKey("", OBJECT_ID);
        final var a = new ThreeMFModel.Component(key, ThreeMFModel.identity());
        final var b = new ThreeMFModel.Component(key, ThreeMFModel.identity());
        final var c = new ThreeMFModel.Component(key, ThreeMFModel.parseTransform(TRANSFORM_TEXT));
        final var otherKey = new ThreeMFModel.ObjectKey("", OTHER_OBJECT_ID);
        final var other = new ThreeMFModel.Component(otherKey, ThreeMFModel.identity());

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
        assertNotEquals(a, other);
        assertNotEquals(a, "text");
    }

    /**
     * Checks that a component needs an object.
     */
    @Test
    void component_whenObjectIsNull_throwsNullPointerException() {
        final var identity = ThreeMFModel.identity();

        assertThrows(NullPointerException.class, () -> new ThreeMFModel.Component(null, identity));
    }

    /**
     * Checks that a component needs a transform.
     */
    @Test
    void component_whenTransformIsNull_throwsIllegalArgumentException() {
        final var key = new ThreeMFModel.ObjectKey("", OBJECT_ID);

        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.Component(key, null));
    }

    /**
     * Checks that a component needs a transform of 16 values.
     */
    @Test
    void component_whenTransformHasWrongLength_throwsIllegalArgumentException() {
        final var key = new ThreeMFModel.ObjectKey("", OBJECT_ID);
        final var wrong = new double[MATRIX_LENGTH - 1];

        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.Component(key, wrong));
    }

    /**
     * Checks that an item copies its transform on the way in and on the way out.
     */
    @Test
    void item_whenTransformChanges_keepsCopy() {
        final var key = new ThreeMFModel.ObjectKey("", OBJECT_ID);
        final var transform = ThreeMFModel.identity();
        final var item = new ThreeMFModel.Item(key, transform);

        transform[0] = 2.0;
        final var returned = item.transform();
        returned[1] = 2.0;

        assertArrayEquals(ThreeMFModel.identity(), item.transform(), ABSOLUTE_ERROR);
    }

    /**
     * Checks equality and hash code of items.
     */
    @Test
    void item_whenSameValues_areEqual() {
        final var key = new ThreeMFModel.ObjectKey("", OBJECT_ID);
        final var a = new ThreeMFModel.Item(key, ThreeMFModel.identity());
        final var b = new ThreeMFModel.Item(key, ThreeMFModel.identity());
        final var c = new ThreeMFModel.Item(key, ThreeMFModel.parseTransform(TRANSFORM_TEXT));
        final var otherKey = new ThreeMFModel.ObjectKey("", OTHER_OBJECT_ID);
        final var other = new ThreeMFModel.Item(otherKey, ThreeMFModel.identity());

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
        assertNotEquals(a, other);
        assertFalse(a.equals(null));
    }

    /**
     * Checks that an item needs an object.
     */
    @Test
    void item_whenObjectIsNull_throwsNullPointerException() {
        final var identity = ThreeMFModel.identity();

        assertThrows(NullPointerException.class, () -> new ThreeMFModel.Item(null, identity));
    }

    /**
     * Checks that an item needs a transform of 16 values.
     */
    @Test
    void item_whenTransformHasWrongLength_throwsIllegalArgumentException() {
        final var key = new ThreeMFModel.ObjectKey("", OBJECT_ID);
        final var wrong = new double[MATRIX_LENGTH + 1];

        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.Item(key, wrong));
    }

    /**
     * Checks that a base material with valid values keeps them.
     */
    @Test
    void baseMaterial_whenValid_keepsValues() {
        final var material = new ThreeMFModel.BaseMaterial(null, 0, 1, 2, MAX_COMPONENT);

        assertEquals(2, material.blue());
        assertEquals(MAX_COMPONENT, material.alpha());
    }

    /**
     * Checks that every component is validated, below zero and above 255.
     */
    @Test
    void baseMaterial_whenComponentIsOutOfRange_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.BaseMaterial("a", -1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.BaseMaterial("a", 0, BAD_COMPONENT, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.BaseMaterial("a", 0, 0, BAD_COMPONENT, 0));
        assertThrows(IllegalArgumentException.class, () -> new ThreeMFModel.BaseMaterial("a", 0, 0, 0, BAD_COMPONENT));
    }

    /**
     * Checks that a texture with valid values keeps them.
     */
    @Test
    void textureResource_whenValid_keepsValues() {
        final var texture = new ThreeMFModel.TextureResource("/3D/Textures/a.png", "image/png",
                ThreeMFFormat.TILE_WRAP, ThreeMFFormat.TILE_MIRROR, ThreeMFFormat.FILTER_AUTO);

        assertEquals("image/png", texture.contentType());
        assertEquals(ThreeMFFormat.TILE_MIRROR, texture.tileStyleV());
    }

    /**
     * Checks that every value of a texture is required.
     */
    @Test
    void textureResource_whenValueIsNull_throwsNullPointerException() {
        assertThrows(NullPointerException.class, () -> new ThreeMFModel.TextureResource(null, "a", "a", "a", "a"));
        assertThrows(NullPointerException.class, () -> new ThreeMFModel.TextureResource("a", null, "a", "a", "a"));
        assertThrows(NullPointerException.class, () -> new ThreeMFModel.TextureResource("a", "a", null, "a", "a"));
        assertThrows(NullPointerException.class, () -> new ThreeMFModel.TextureResource("a", "a", "a", null, "a"));
        assertThrows(NullPointerException.class, () -> new ThreeMFModel.TextureResource("a", "a", "a", "a", null));
    }
}
