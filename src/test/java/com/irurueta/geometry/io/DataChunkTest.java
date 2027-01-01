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

import com.irurueta.algebra.AlgebraException;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.core.TestTransformations;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DataChunk}.
 */
class DataChunkTest {

    /**
     * Length of arrays used as data.
     */
    private static final int DATA_LENGTH = 1024;

    /**
     * Number of color components (RGBA).
     */
    private static final int COLOR_COMPONENTS = 4;

    /**
     * Invalid number of color components.
     */
    private static final int INVALID_COLOR_COMPONENTS = 0;

    /**
     * Name of a chunk.
     */
    private static final String CHUNK_NAME = "group1";

    /**
     * Name of a node.
     */
    private static final String NODE_NAME = "node";

    /**
     * Name of an attribute.
     */
    private static final String ATTRIBUTE_NAME = "intensity";

    /**
     * Name of another attribute.
     */
    private static final String OTHER_ATTRIBUTE_NAME = "confidence";

    /**
     * Number of values per vertex of attributes.
     */
    private static final int ATTRIBUTE_COMPONENTS = 1;

    /**
     * Value used to test the minimum X coordinate.
     */
    private static final float MIN_X = 54213.23f;

    /**
     * Value used to test the minimum Y coordinate.
     */
    private static final float MIN_Y = 533.423f;

    /**
     * Value used to test the minimum Z coordinate.
     */
    private static final float MIN_Z = 21542314.2523f;

    /**
     * Value used to test the maximum X coordinate.
     */
    private static final float MAX_X = 3255.52f;

    /**
     * Value used to test the maximum Y coordinate.
     */
    private static final float MAX_Y = 43215324.32231f;

    /**
     * Value used to test the maximum Z coordinate.
     */
    private static final float MAX_Z = 4514235.3245f;

    /**
     * Length of a joint palette.
     */
    private static final int PALETTE_LENGTH = 3;

    /**
     * Number of joints of a skin, different from the length of the joint palette.
     */
    private static final int SKIN_JOINT_COUNT = 5;

    /**
     * Tolerance used when comparing floating point values.
     */
    private static final double ABSOLUTE_ERROR = 0.0;

    /**
     * Tolerance used when comparing transformed values.
     */
    private static final float ERROR = 1e-5f;

    /**
     * Index of the maximum x in the array returned by box.
     */
    private static final int BOX_MAX_X = 3;

    /**
     * Number of influences per vertex other than the default one.
     */
    private static final int INFLUENCES = 8;

    /**
     * Invalid number of influences per vertex.
     */
    private static final int INVALID_INFLUENCES = 0;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int VERTEX_COORDINATES = 3;

    /**
     * Verifies that a new chunk has no data and default bounds.
     */
    @Test
    void constructor_whenDefault_hasNoDataAndDefaultBounds() {
        final var chunk = new DataChunk();

        assertNull(chunk.getVerticesCoordinatesData());
        assertFalse(chunk.isVerticesCoordinatesDataAvailable());
        assertNull(chunk.getColorData());
        assertFalse(chunk.isColorDataAvailable());
        assertNull(chunk.getIndicesData());
        assertFalse(chunk.isIndicesDataAvailable());
        assertNull(chunk.getTextureCoordinatesData());
        assertFalse(chunk.isTextureCoordinatesDataAvailable());
        assertNull(chunk.getNormalsData());
        assertFalse(chunk.isNormalsDataAvailable());
        assertNull(chunk.getMaterial());
        assertFalse(chunk.isMaterialAvailable());

        assertEquals(DataChunk.DEFAULT_COLOR_COMPONENTS, chunk.getColorComponents());

        assertEquals(Float.MAX_VALUE, chunk.getMinX(), ABSOLUTE_ERROR);
        assertEquals(Float.MAX_VALUE, chunk.getMinY(), ABSOLUTE_ERROR);
        assertEquals(Float.MAX_VALUE, chunk.getMinZ(), ABSOLUTE_ERROR);

        assertEquals(-Float.MAX_VALUE, chunk.getMaxX(), ABSOLUTE_ERROR);
        assertEquals(-Float.MAX_VALUE, chunk.getMaxY(), ABSOLUTE_ERROR);
        assertEquals(-Float.MAX_VALUE, chunk.getMaxZ(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that vertices coordinates data is stored and becomes available.
     */
    @Test
    void setVerticesCoordinatesData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new float[DATA_LENGTH];

        chunk.setVerticesCoordinatesData(data);

        assertSame(data, chunk.getVerticesCoordinatesData());
        assertTrue(chunk.isVerticesCoordinatesDataAvailable());
    }

    /**
     * Verifies that color data is stored and becomes available.
     */
    @Test
    void setColorData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new short[DATA_LENGTH];

        chunk.setColorData(data);

        assertSame(data, chunk.getColorData());
        assertTrue(chunk.isColorDataAvailable());
    }

    /**
     * Verifies that indices data is stored and becomes available.
     */
    @Test
    void setIndicesData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new int[DATA_LENGTH];

        chunk.setIndicesData(data);

        assertSame(data, chunk.getIndicesData());
        assertTrue(chunk.isIndicesDataAvailable());
    }

    /**
     * Verifies that texture coordinates data is stored and becomes available.
     */
    @Test
    void setTextureCoordinatesData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new float[DATA_LENGTH];

        chunk.setTextureCoordinatesData(data);

        assertSame(data, chunk.getTextureCoordinatesData());
        assertTrue(chunk.isTextureCoordinatesDataAvailable());
    }

    /**
     * Verifies that normals data is stored and becomes available.
     */
    @Test
    void setNormalsData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new float[DATA_LENGTH];

        chunk.setNormalsData(data);

        assertSame(data, chunk.getNormalsData());
        assertTrue(chunk.isNormalsDataAvailable());
    }

    /**
     * Verifies that a valid number of color components is stored.
     */
    @Test
    void setColorComponents_whenValidValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setColorComponents(COLOR_COMPONENTS);

        assertEquals(COLOR_COMPONENTS, chunk.getColorComponents());
    }

    /**
     * Verifies that an invalid number of color components is rejected.
     */
    @Test
    void setColorComponents_whenZero_throwsIllegalArgumentException() {
        final var chunk = new DataChunk();

        assertThrows(IllegalArgumentException.class, () -> chunk.setColorComponents(INVALID_COLOR_COMPONENTS));
    }

    /**
     * Verifies that the minimum X coordinate is stored.
     */
    @Test
    void setMinX_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMinX(MIN_X);

        assertEquals(MIN_X, chunk.getMinX(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the minimum Y coordinate is stored.
     */
    @Test
    void setMinY_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMinY(MIN_Y);

        assertEquals(MIN_Y, chunk.getMinY(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the minimum Z coordinate is stored.
     */
    @Test
    void setMinZ_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMinZ(MIN_Z);

        assertEquals(MIN_Z, chunk.getMinZ(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the maximum X coordinate is stored.
     */
    @Test
    void setMaxX_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMaxX(MAX_X);

        assertEquals(MAX_X, chunk.getMaxX(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the maximum Y coordinate is stored.
     */
    @Test
    void setMaxY_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMaxY(MAX_Y);

        assertEquals(MAX_Y, chunk.getMaxY(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the maximum Z coordinate is stored.
     */
    @Test
    void setMaxZ_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMaxZ(MAX_Z);

        assertEquals(MAX_Z, chunk.getMaxZ(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that a material is stored and becomes available.
     */
    @Test
    void setMaterial_whenMaterial_storesMaterialAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var material = new Material();

        chunk.setMaterial(material);

        assertSame(material, chunk.getMaterial());
        assertTrue(chunk.isMaterialAvailable());
    }

    /**
     * Verifies defaults of the new fields.
     */
    @Test
    void constructor_whenDefault_newFieldsAreEmpty() {
        final var chunk = new DataChunk();

        assertFalse(chunk.isPrimitiveTypeAvailable());
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
        assertFalse(chunk.isNameAvailable());
        assertNull(chunk.getName());
        assertFalse(chunk.isSecondTextureCoordinatesDataAvailable());
        assertNull(chunk.getSecondTextureCoordinatesData());
        assertFalse(chunk.isFloatColorDataAvailable());
        assertNull(chunk.getFloatColorData());
        assertFalse(chunk.areVertexAttributesAvailable());
        assertTrue(chunk.getVertexAttributes().isEmpty());
        assertNull(chunk.getVertexAttribute(ATTRIBUTE_NAME));
    }

    /**
     * Verifies that coordinates without indices derive points.
     */
    @Test
    void getPrimitiveType_whenCoordinatesWithoutIndices_returnsPoints() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[DATA_LENGTH]);

        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertFalse(chunk.isPrimitiveTypeAvailable());
    }

    /**
     * Verifies that coordinates with indices derive triangles.
     */
    @Test
    void getPrimitiveType_whenCoordinatesWithIndices_returnsTriangles() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[DATA_LENGTH]);
        chunk.setIndicesData(new int[DATA_LENGTH]);

        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
    }

    /**
     * Verifies that an explicit type wins and null restores the derived one.
     */
    @Test
    void setPrimitiveType_whenExplicitThenNull_overridesAndRestoresDerived() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[DATA_LENGTH]);
        chunk.setIndicesData(new int[DATA_LENGTH]);

        chunk.setPrimitiveType(PrimitiveType.LINES);
        assertTrue(chunk.isPrimitiveTypeAvailable());
        assertEquals(PrimitiveType.LINES, chunk.getPrimitiveType());

        chunk.setPrimitiveType(null);
        assertFalse(chunk.isPrimitiveTypeAvailable());
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
    }

    /**
     * Verifies that the name is stored.
     */
    @Test
    void setName_whenName_storesNameAndMakesItAvailable() {
        final var chunk = new DataChunk();
        chunk.setName(CHUNK_NAME);

        assertTrue(chunk.isNameAvailable());
        assertEquals(CHUNK_NAME, chunk.getName());
    }

    /**
     * Verifies that the second texture coordinates are kept by reference.
     */
    @Test
    void setSecondTextureCoordinatesData_whenArray_storesArrayAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new float[DATA_LENGTH];
        chunk.setSecondTextureCoordinatesData(data);

        assertTrue(chunk.isSecondTextureCoordinatesDataAvailable());
        assertSame(data, chunk.getSecondTextureCoordinatesData());
    }

    /**
     * Verifies that float colors are kept by reference and independent from
     * short colors.
     */
    @Test
    void setFloatColorData_whenArray_storesArrayIndependentFromShortColors() {
        final var chunk = new DataChunk();
        final var data = new float[DATA_LENGTH];
        chunk.setFloatColorData(data);

        assertTrue(chunk.isFloatColorDataAvailable());
        assertSame(data, chunk.getFloatColorData());
        assertFalse(chunk.isColorDataAvailable());
    }

    /**
     * Verifies that attributes are kept in insertion order and found by name.
     */
    @Test
    void addVertexAttribute_whenDifferentNames_keepsInsertionOrder() {
        final var chunk = new DataChunk();
        final var first = new VertexAttribute(ATTRIBUTE_NAME, ATTRIBUTE_COMPONENTS, new float[]{1.0f});
        final var second = new VertexAttribute(OTHER_ATTRIBUTE_NAME, ATTRIBUTE_COMPONENTS, new float[]{2.0f});
        chunk.addVertexAttribute(first);
        chunk.addVertexAttribute(second);

        assertTrue(chunk.areVertexAttributesAvailable());
        assertEquals(List.of(first, second), chunk.getVertexAttributes());
        assertSame(second, chunk.getVertexAttribute(OTHER_ATTRIBUTE_NAME));
    }

    /**
     * Verifies that an attribute with the same name is replaced in place.
     */
    @Test
    void addVertexAttribute_whenSameName_replacesExisting() {
        final var chunk = new DataChunk();
        final var first = new VertexAttribute(ATTRIBUTE_NAME, ATTRIBUTE_COMPONENTS, new float[]{1.0f});
        final var other = new VertexAttribute(OTHER_ATTRIBUTE_NAME, ATTRIBUTE_COMPONENTS, new float[]{2.0f});
        final var replacement = new VertexAttribute(ATTRIBUTE_NAME, ATTRIBUTE_COMPONENTS, new float[]{3.0f});
        chunk.addVertexAttribute(first);
        chunk.addVertexAttribute(other);
        chunk.addVertexAttribute(replacement);

        assertEquals(List.of(replacement, other), chunk.getVertexAttributes());
    }

    /**
     * Verifies that the list of attributes cannot be modified.
     */
    @Test
    void getVertexAttributes_whenModified_throwsUnsupportedOperationException() {
        final var chunk = new DataChunk();
        final var attribute = new VertexAttribute(ATTRIBUTE_NAME, ATTRIBUTE_COMPONENTS, new float[]{1.0f});
        final var attributes = chunk.getVertexAttributes();

        assertThrows(UnsupportedOperationException.class, () -> attributes.add(attribute));
    }

    /**
     * Verifies that removing an existing attribute returns true and removes it.
     */
    @Test
    void removeVertexAttribute_whenExisting_returnsTrueAndRemovesIt() {
        final var chunk = new DataChunk();
        chunk.addVertexAttribute(new VertexAttribute(ATTRIBUTE_NAME, ATTRIBUTE_COMPONENTS, new float[]{1.0f}));

        assertTrue(chunk.removeVertexAttribute(ATTRIBUTE_NAME));
        assertFalse(chunk.areVertexAttributesAvailable());
        assertNull(chunk.getVertexAttribute(ATTRIBUTE_NAME));
    }

    /**
     * Verifies that removing a missing attribute returns false.
     */
    @Test
    void removeVertexAttribute_whenMissing_returnsFalse() {
        final var chunk = new DataChunk();

        assertFalse(chunk.removeVertexAttribute(ATTRIBUTE_NAME));
    }

    /**
     * Verifies that a new chunk has no transform.
     */
    @Test
    void getTransform_whenNew_isNotAvailable() {
        final var chunk = new DataChunk();

        assertFalse(chunk.isTransformAvailable());
        assertNull(chunk.getTransform());
    }

    /**
     * Verifies that the transform is kept by reference and becomes available.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void setTransform_whenSet_keepsReferenceAndIsAvailable() throws AlgebraException {
        final var chunk = new DataChunk();
        final var transformation = TestTransformations.rotationZ();

        chunk.setTransform(transformation);

        assertTrue(chunk.isTransformAvailable());
        assertSame(transformation, chunk.getTransform());
    }

    /**
     * Verifies that setting a null transform removes it.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void setTransform_whenCleared_isNotAvailable() throws AlgebraException {
        final var chunk = new DataChunk();
        chunk.setTransform(TestTransformations.rotationZ());

        chunk.setTransform(null);

        assertFalse(chunk.isTransformAvailable());
        assertNull(chunk.getTransform());
    }

    /**
     * Verifies that applying nothing does not change data.
     */
    @Test
    void applyTransform_whenNoTransform_doesNothing() {
        final var chunk = triangleChunk();
        final var coords = chunk.getVerticesCoordinatesData().clone();

        chunk.applyTransform();

        assertArrayEquals(coords, chunk.getVerticesCoordinatesData(), 0.0f);
        assertEquals(1.0f, chunk.getMaxX(), 0.0f);
    }

    /**
     * Verifies that a translation moves coordinates, recomputes the box and clears the transform, keeping normals.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenTranslation_movesCoordinatesAndBox() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setTransform(TestTransformations.transformation(new double[]{1, 0, 0, 10,
                0, 1, 0, 20,
                0, 0, 1, 30,
                0, 0, 0, 1}));

        chunk.applyTransform();

        assertArrayEquals(new float[]{10.0f, 20.0f, 30.0f, 11.0f, 20.0f, 30.0f, 10.0f, 21.0f, 30.0f},
                chunk.getVerticesCoordinatesData(), ERROR);
        assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f},
                chunk.getNormalsData(), ERROR);
        assertArrayEquals(new float[]{10.0f, 20.0f, 30.0f, 11.0f, 21.0f, 30.0f}, box(chunk), ERROR);
        assertFalse(chunk.isTransformAvailable());
        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
    }

    /**
     * Verifies that a rotation also rotates normals.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenRotation_rotatesNormals() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setNormalsData(new float[]{1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f});
        chunk.setTransform(TestTransformations.rotationZ());

        chunk.applyTransform();

        assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f},
                chunk.getNormalsData(), ERROR);
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, 0.0f},
                chunk.getVerticesCoordinatesData(), ERROR);
    }

    /**
     * Verifies that a non uniform scale is applied and a large offset keeps precision.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenScaleAndLargeOffset_transformsCoordinates() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setTransform(TestTransformations.transformation(new double[]{2, 0, 0, 4_500_000,
                0, 3, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1}));

        chunk.applyTransform();

        assertArrayEquals(new float[]{4_500_000.0f, 0.0f, 0.0f, 4_500_002.0f, 0.0f, 0.0f, 4_500_000.0f, 3.0f, 0.0f},
                chunk.getVerticesCoordinatesData(), 0.0f);
        assertEquals(chunk.getVerticesCoordinatesData()[BOX_MAX_X], box(chunk)[BOX_MAX_X], 0.0f);
    }

    /**
     * Verifies that a reflection swaps the last two indices of each triangle.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenReflectionAndIndices_swapsIndices() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setTransform(reflection());

        chunk.applyTransform();

        assertArrayEquals(new int[]{0, 2, 1}, chunk.getIndicesData());
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, -1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f},
                chunk.getVerticesCoordinatesData(), ERROR);
    }

    /**
     * Verifies that a reflection of triangles without indices swaps vertices in every per-vertex array.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenReflectionWithoutIndices_swapsVerticesOfAllArrays() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setIndicesData(null);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setTextureCoordinatesData(new float[]{0.0f, 0.1f, 1.0f, 1.1f, 2.0f, 2.1f});
        chunk.setSecondTextureCoordinatesData(new float[]{0.0f, 0.1f, 1.0f, 1.1f, 2.0f, 2.1f});
        chunk.setColorData(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9});
        chunk.setFloatColorData(new float[]{0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f});
        chunk.addVertexAttribute(new VertexAttribute(ATTRIBUTE_NAME, ATTRIBUTE_COMPONENTS,
                new float[]{1.0f, 2.0f, 3.0f}));
        chunk.setTransform(reflection());

        chunk.applyTransform();

        assertArrayEquals(new float[]{0.0f, 0.1f, 2.0f, 2.1f, 1.0f, 1.1f}, chunk.getTextureCoordinatesData(), 0.0f);
        assertArrayEquals(new float[]{0.0f, 0.1f, 2.0f, 2.1f, 1.0f, 1.1f},
                chunk.getSecondTextureCoordinatesData(), 0.0f);
        assertArrayEquals(new short[]{1, 2, 3, 7, 8, 9, 4, 5, 6}, chunk.getColorData());
        assertArrayEquals(new float[]{0.1f, 0.2f, 0.3f, 0.7f, 0.8f, 0.9f, 0.4f, 0.5f, 0.6f},
                chunk.getFloatColorData(), 0.0f);
        assertArrayEquals(new float[]{1.0f, 3.0f, 2.0f}, chunk.getVertexAttribute(ATTRIBUTE_NAME).getValues(), 0.0f);
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, 0.0f},
                chunk.getVerticesCoordinatesData(), ERROR);
    }

    /**
     * Verifies that lines are not reordered by a reflection.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenReflectionAndLines_keepsIndices() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setPrimitiveType(PrimitiveType.LINES);
        chunk.setIndicesData(new int[]{0, 1, 1, 2});
        chunk.setTransform(reflection());

        chunk.applyTransform();

        assertArrayEquals(new int[]{0, 1, 1, 2}, chunk.getIndicesData());
    }

    /**
     * Verifies that a degenerate transformation removes normals.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenDegenerate_removesNormals() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setTransform(TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 1}));

        chunk.applyTransform();

        assertFalse(chunk.isNormalsDataAvailable());
        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
        assertFalse(chunk.isTransformAvailable());
    }

    /**
     * Verifies that a chunk without coordinates only clears the transform.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenNoCoordinates_onlyClearsTransform() throws AlgebraException {
        final var chunk = new DataChunk();
        chunk.setTransform(TestTransformations.rotationZ());

        chunk.applyTransform();

        assertFalse(chunk.isTransformAvailable());
        assertFalse(chunk.isVerticesCoordinatesDataAvailable());
        assertEquals(Float.MAX_VALUE, chunk.getMinX(), 0.0f);
    }

    /**
     * Verifies that a chunk without transform is returned as it is.
     */
    @Test
    void withTransformApplied_whenNoTransform_returnsSameChunk() {
        final var chunk = triangleChunk();

        assertSame(chunk, chunk.withTransformApplied());
    }

    /**
     * Verifies that a translation is applied to a copy, sharing the arrays that do not change.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void withTransformApplied_whenTranslation_returnsTransformedCopyAndKeepsOriginal() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setName(CHUNK_NAME);
        chunk.setTextureCoordinatesData(new float[]{0.0f, 0.1f, 1.0f, 1.1f, 2.0f, 2.1f});
        final var transform = TestTransformations.transformation(new double[]{1, 0, 0, 10,
                0, 1, 0, 20,
                0, 0, 1, 30,
                0, 0, 0, 1});
        chunk.setTransform(transform);

        final var result = chunk.withTransformApplied();

        assertNotSame(chunk, result);
        assertArrayEquals(new float[]{10.0f, 20.0f, 30.0f, 11.0f, 20.0f, 30.0f, 10.0f, 21.0f, 30.0f},
                result.getVerticesCoordinatesData(), ERROR);
        assertArrayEquals(new float[]{10.0f, 20.0f, 30.0f, 11.0f, 21.0f, 30.0f}, box(result), ERROR);
        assertFalse(result.isTransformAvailable());
        assertArrayEquals(new int[]{0, 1, 2}, result.getIndicesData());
        assertSame(chunk.getTextureCoordinatesData(), result.getTextureCoordinatesData());
        assertEquals(CHUNK_NAME, result.getName());
        assertSame(transform, chunk.getTransform());
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f},
                chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f},
                chunk.getNormalsData(), 0.0f);
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f}, box(chunk), 0.0f);
    }

    /**
     * Verifies that a reflection with indices swaps the indices of the copy only.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void withTransformApplied_whenReflectionAndIndices_swapsIndicesOfCopyOnly() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setTransform(reflection());

        final var result = chunk.withTransformApplied();

        assertArrayEquals(new int[]{0, 2, 1}, result.getIndicesData());
        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, -1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f},
                result.getVerticesCoordinatesData(), ERROR);
    }

    /**
     * Verifies that a reflection without indices swaps every per-vertex array of the copy only.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void withTransformApplied_whenReflectionWithoutIndices_copiesAndSwapsAllArrays() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setIndicesData(null);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setTextureCoordinatesData(new float[]{0.0f, 0.1f, 1.0f, 1.1f, 2.0f, 2.1f});
        chunk.setSecondTextureCoordinatesData(new float[]{0.0f, 0.1f, 1.0f, 1.1f, 2.0f, 2.1f});
        chunk.setColorData(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9});
        chunk.setFloatColorData(new float[]{0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f});
        chunk.addVertexAttribute(new VertexAttribute(ATTRIBUTE_NAME, ATTRIBUTE_COMPONENTS,
                new float[]{1.0f, 2.0f, 3.0f}));
        chunk.setTransform(reflection());

        final var result = chunk.withTransformApplied();

        assertArrayEquals(new float[]{0.0f, 0.1f, 2.0f, 2.1f, 1.0f, 1.1f}, result.getTextureCoordinatesData(), 0.0f);
        assertArrayEquals(new float[]{0.0f, 0.1f, 2.0f, 2.1f, 1.0f, 1.1f},
                result.getSecondTextureCoordinatesData(), 0.0f);
        assertArrayEquals(new short[]{1, 2, 3, 7, 8, 9, 4, 5, 6}, result.getColorData());
        assertArrayEquals(new float[]{0.1f, 0.2f, 0.3f, 0.7f, 0.8f, 0.9f, 0.4f, 0.5f, 0.6f},
                result.getFloatColorData(), 0.0f);
        assertArrayEquals(new float[]{1.0f, 3.0f, 2.0f}, result.getVertexAttribute(ATTRIBUTE_NAME).getValues(), 0.0f);
        assertArrayEquals(new float[]{0.0f, 0.1f, 1.0f, 1.1f, 2.0f, 2.1f}, chunk.getTextureCoordinatesData(), 0.0f);
        assertArrayEquals(new float[]{0.0f, 0.1f, 1.0f, 1.1f, 2.0f, 2.1f},
                chunk.getSecondTextureCoordinatesData(), 0.0f);
        assertArrayEquals(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9}, chunk.getColorData());
        assertArrayEquals(new float[]{0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f},
                chunk.getFloatColorData(), 0.0f);
        assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f}, chunk.getVertexAttribute(ATTRIBUTE_NAME).getValues(), 0.0f);
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f},
                chunk.getVerticesCoordinatesData(), 0.0f);
        assertTrue(chunk.isTransformAvailable());
    }

    /**
     * Verifies that a new chunk has no node.
     */
    @Test
    void getNode_whenNew_isNotAvailable() {
        final var chunk = new DataChunk();

        assertFalse(chunk.isNodeAvailable());
        assertNull(chunk.getNode());
    }

    /**
     * Verifies that the node is kept by reference and becomes available.
     */
    @Test
    void setNode_whenSet_keepsReferenceAndIsAvailable() {
        final var chunk = new DataChunk();
        final var node = sceneNode();

        chunk.setNode(node);

        assertTrue(chunk.isNodeAvailable());
        assertSame(node, chunk.getNode());
    }

    /**
     * Verifies that setting a null node removes it.
     */
    @Test
    void setNode_whenCleared_isNotAvailable() {
        final var chunk = new DataChunk();
        chunk.setNode(sceneNode());

        chunk.setNode(null);

        assertFalse(chunk.isNodeAvailable());
        assertNull(chunk.getNode());
    }

    /**
     * Verifies that applying the transform clears the node.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenNodeAndTransform_clearsNode() throws AlgebraException {
        final var chunk = triangleChunk();
        chunk.setNode(sceneNode());
        chunk.setTransform(TestTransformations.rotationZ());

        chunk.applyTransform();

        assertFalse(chunk.isNodeAvailable());
        assertFalse(chunk.isTransformAvailable());
    }

    /**
     * Verifies that applying an identity transform also clears the node, without changing data.
     */
    @Test
    void applyTransform_whenNodeWithoutTransform_clearsNodeAndKeepsData() {
        final var chunk = triangleChunk();
        final var coords = chunk.getVerticesCoordinatesData().clone();
        chunk.setNode(sceneNode());

        chunk.applyTransform();

        assertFalse(chunk.isNodeAvailable());
        assertArrayEquals(coords, chunk.getVerticesCoordinatesData(), 0.0f);
    }

    /**
     * Verifies that the transformed copy has no node, and the original keeps it.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void withTransformApplied_whenNodeAndTransform_returnsCopyWithoutNodeAndKeepsOriginal() throws AlgebraException {
        final var chunk = triangleChunk();
        final var node = sceneNode();
        final var transform = TestTransformations.rotationZ();
        chunk.setNode(node);
        chunk.setTransform(transform);

        final var result = chunk.withTransformApplied();

        assertNotSame(chunk, result);
        assertNull(result.getNode());
        assertSame(node, chunk.getNode());
        assertSame(transform, chunk.getTransform());
    }

    /**
     * Verifies that a chunk without transform is returned with its node.
     */
    @Test
    void withTransformApplied_whenNodeWithoutTransform_returnsSameChunkWithNode() {
        final var chunk = triangleChunk();
        final var node = sceneNode();
        chunk.setNode(node);

        final var result = chunk.withTransformApplied();

        assertSame(chunk, result);
        assertSame(node, result.getNode());
    }

    /**
     * Verifies that a new chunk has no skin, joints or weights.
     */
    @Test
    void constructor_whenDefault_hasNoSkinAndDefaultInfluences() {
        final var chunk = new DataChunk();

        assertNull(chunk.getSkin());
        assertFalse(chunk.isSkinAvailable());
        assertNull(chunk.getJointIndicesData());
        assertFalse(chunk.isJointIndicesDataAvailable());
        assertNull(chunk.getJointWeightsData());
        assertFalse(chunk.isJointWeightsDataAvailable());
        assertEquals(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX, chunk.getInfluencesPerVertex());
    }

    /**
     * Verifies that the skin is kept by reference and becomes available.
     */
    @Test
    void setSkin_whenSet_keepsReferenceAndIsAvailable() {
        final var chunk = new DataChunk();
        final var skin = sceneSkin();

        chunk.setSkin(skin);

        assertSame(skin, chunk.getSkin());
        assertTrue(chunk.isSkinAvailable());
    }

    /**
     * Verifies that joint indices are stored and become available.
     */
    @Test
    void setJointIndicesData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new short[DATA_LENGTH];

        chunk.setJointIndicesData(data);

        assertSame(data, chunk.getJointIndicesData());
        assertTrue(chunk.isJointIndicesDataAvailable());
    }

    /**
     * Verifies that joint weights are stored and become available.
     */
    @Test
    void setJointWeightsData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new float[DATA_LENGTH];

        chunk.setJointWeightsData(data);

        assertSame(data, chunk.getJointWeightsData());
        assertTrue(chunk.isJointWeightsDataAvailable());
    }

    /**
     * Verifies that the number of influences is stored.
     */
    @Test
    void setInfluencesPerVertex_whenValid_storesValue() {
        final var chunk = new DataChunk();

        chunk.setInfluencesPerVertex(INFLUENCES);

        assertEquals(INFLUENCES, chunk.getInfluencesPerVertex());
    }

    /**
     * Verifies that the minimum number of influences is accepted.
     */
    @Test
    void setInfluencesPerVertex_whenMinimum_storesValue() {
        final var chunk = new DataChunk();

        chunk.setInfluencesPerVertex(DataChunk.MIN_INFLUENCES_PER_VERTEX);

        assertEquals(DataChunk.MIN_INFLUENCES_PER_VERTEX, chunk.getInfluencesPerVertex());
    }

    /**
     * Verifies that a number of influences below the minimum is rejected.
     */
    @Test
    void setInfluencesPerVertex_whenBelowMinimum_throwsIllegalArgumentException() {
        final var chunk = new DataChunk();

        assertThrows(IllegalArgumentException.class, () -> chunk.setInfluencesPerVertex(INVALID_INFLUENCES));
        assertEquals(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX, chunk.getInfluencesPerVertex());
    }

    /**
     * Verifies that applying the transform removes the skin.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenSkinAndTransform_removesSkin() throws AlgebraException {
        final var chunk = skinnedChunk();
        chunk.setTransform(TestTransformations.rotationZ());

        chunk.applyTransform();

        assertFalse(chunk.isSkinAvailable());
        assertFalse(chunk.isJointIndicesDataAvailable());
        assertFalse(chunk.isJointWeightsDataAvailable());
        assertEquals(INFLUENCES, chunk.getInfluencesPerVertex());
    }

    /**
     * Verifies that applying an identity transform also removes the skin.
     */
    @Test
    void applyTransform_whenSkinWithoutTransform_removesSkinAndKeepsData() {
        final var chunk = skinnedChunk();
        final var coords = chunk.getVerticesCoordinatesData().clone();

        chunk.applyTransform();

        assertFalse(chunk.isSkinAvailable());
        assertFalse(chunk.isJointIndicesDataAvailable());
        assertFalse(chunk.isJointWeightsDataAvailable());
        assertArrayEquals(coords, chunk.getVerticesCoordinatesData(), 0.0f);
    }

    /**
     * Verifies that the transformed copy has no skin, and the original keeps it.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void withTransformApplied_whenSkinAndTransform_returnsCopyWithoutSkinAndKeepsOriginal() throws AlgebraException {
        final var chunk = skinnedChunk();
        final var skin = chunk.getSkin();
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        chunk.setTransform(TestTransformations.rotationZ());

        final var result = chunk.withTransformApplied();

        assertNotSame(chunk, result);
        assertFalse(result.isSkinAvailable());
        assertFalse(result.isJointIndicesDataAvailable());
        assertFalse(result.isJointWeightsDataAvailable());
        assertSame(skin, chunk.getSkin());
        assertSame(joints, chunk.getJointIndicesData());
        assertSame(weights, chunk.getJointWeightsData());
    }

    /**
     * Verifies that a chunk without transform is returned with its skin.
     */
    @Test
    void withTransformApplied_whenSkinWithoutTransform_returnsSameChunkWithSkin() {
        final var chunk = skinnedChunk();
        final var skin = chunk.getSkin();

        final var result = chunk.withTransformApplied();

        assertSame(chunk, result);
        assertSame(skin, result.getSkin());
        assertTrue(result.isJointIndicesDataAvailable());
        assertTrue(result.isJointWeightsDataAvailable());
    }

    /**
     * Verifies that a new chunk has no joint palette and no joints.
     */
    @Test
    void constructor_whenDefault_hasNoJointPalette() {
        final var chunk = new DataChunk();

        assertNull(chunk.getJointPalette());
        assertFalse(chunk.isJointPaletteAvailable());
        assertEquals(0, chunk.getJointCount());
    }

    /**
     * Verifies that the joint palette is kept by reference and becomes available.
     */
    @Test
    void setJointPalette_whenData_keepsReferenceAndIsAvailable() {
        final var chunk = new DataChunk();
        final var palette = new int[PALETTE_LENGTH];

        chunk.setJointPalette(palette);

        assertSame(palette, chunk.getJointPalette());
        assertTrue(chunk.isJointPaletteAvailable());
    }

    /**
     * Verifies that the joint palette can be removed.
     */
    @Test
    void setJointPalette_whenNull_removesPalette() {
        final var chunk = new DataChunk();
        chunk.setJointPalette(new int[PALETTE_LENGTH]);

        chunk.setJointPalette(null);

        assertNull(chunk.getJointPalette());
        assertFalse(chunk.isJointPaletteAvailable());
    }

    /**
     * Verifies that with a joint palette the number of joints is its length, also when there is a skin.
     */
    @Test
    void getJointCount_whenPaletteAndSkin_returnsPaletteLength() {
        final var chunk = skinnedChunk();
        chunk.setJointPalette(new int[PALETTE_LENGTH]);

        assertEquals(PALETTE_LENGTH, chunk.getJointCount());
    }

    /**
     * Verifies that without a joint palette the number of joints is that of the skin.
     */
    @Test
    void getJointCount_whenSkinWithoutPalette_returnsSkinJointCount() {
        final var chunk = new DataChunk();
        chunk.setSkin(new SceneSkin(null, new int[SKIN_JOINT_COUNT], null, SceneSkin.NO_SKELETON_ROOT));

        assertEquals(SKIN_JOINT_COUNT, chunk.getJointCount());
    }

    /**
     * Verifies that applying the transform removes the joint palette.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenJointPaletteAndTransform_removesPalette() throws AlgebraException {
        final var chunk = skinnedChunk();
        chunk.setJointPalette(new int[PALETTE_LENGTH]);
        chunk.setTransform(TestTransformations.rotationZ());

        chunk.applyTransform();

        assertFalse(chunk.isJointPaletteAvailable());
    }

    /**
     * Verifies that the joint palette is also removed when there is no transform.
     */
    @Test
    void applyTransform_whenJointPaletteWithoutTransform_removesPalette() {
        final var chunk = skinnedChunk();
        chunk.setJointPalette(new int[PALETTE_LENGTH]);

        chunk.applyTransform();

        assertFalse(chunk.isJointPaletteAvailable());
    }

    /**
     * Verifies that the transformed copy has no joint palette, and the original keeps it.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void withTransformApplied_whenJointPaletteAndTransform_returnsCopyWithoutPalette() throws AlgebraException {
        final var chunk = skinnedChunk();
        final var palette = new int[PALETTE_LENGTH];
        chunk.setJointPalette(palette);
        chunk.setTransform(TestTransformations.rotationZ());

        final var result = chunk.withTransformApplied();

        assertNotSame(chunk, result);
        assertFalse(result.isJointPaletteAvailable());
        assertSame(palette, chunk.getJointPalette());
    }

    /**
     * Verifies that a chunk without transform is returned with its joint palette.
     */
    @Test
    void withTransformApplied_whenJointPaletteWithoutTransform_returnsSameChunkWithPalette() {
        final var chunk = skinnedChunk();
        final var palette = new int[PALETTE_LENGTH];
        chunk.setJointPalette(palette);

        final var result = chunk.withTransformApplied();

        assertSame(chunk, result);
        assertSame(palette, result.getJointPalette());
    }

    /**
     * Verifies that a new chunk has no morph targets.
     */
    @Test
    void constructor_whenDefault_hasNoMorphTargets() {
        final var chunk = new DataChunk();

        assertTrue(chunk.getMorphTargets().isEmpty());
        assertFalse(chunk.areMorphTargetsAvailable());
    }

    /**
     * Verifies that the list of morph targets is copied, keeping its order.
     */
    @Test
    void setMorphTargets_whenTargets_copiesList() {
        final var first = morphTarget();
        final var second = morphTarget();
        final var targets = new ArrayList<>(List.of(first, second));
        final var chunk = new DataChunk();

        chunk.setMorphTargets(targets);
        targets.clear();

        assertEquals(List.of(first, second), chunk.getMorphTargets());
        assertTrue(chunk.areMorphTargetsAvailable());
    }

    /**
     * Verifies that the list of morph targets cannot be modified.
     */
    @Test
    void getMorphTargets_whenModified_throwsUnsupportedOperationException() {
        final var chunk = new DataChunk();
        chunk.setMorphTargets(new ArrayList<>(List.of(morphTarget())));
        final var targets = chunk.getMorphTargets();
        final var target = morphTarget();

        assertThrows(UnsupportedOperationException.class, () -> targets.add(target));
    }

    /**
     * Verifies that null removes the morph targets.
     */
    @Test
    void setMorphTargets_whenNull_removesTargets() {
        final var chunk = morphedChunk();

        chunk.setMorphTargets(null);

        assertTrue(chunk.getMorphTargets().isEmpty());
        assertFalse(chunk.areMorphTargetsAvailable());
    }

    /**
     * Verifies that a null target is rejected and the previous ones are kept.
     */
    @Test
    void setMorphTargets_whenNullElement_throwsIllegalArgumentException() {
        final var chunk = morphedChunk();
        final var previous = chunk.getMorphTargets();
        final var targets = Arrays.asList(morphTarget(), null);

        assertThrows(IllegalArgumentException.class, () -> chunk.setMorphTargets(targets));
        assertEquals(previous, chunk.getMorphTargets());
    }

    /**
     * Verifies that applying a transform removes the morph targets.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenMorphTargetsAndTransform_removesTargets() throws AlgebraException {
        final var chunk = morphedChunk();
        chunk.setTransform(reflection());

        chunk.applyTransform();

        assertFalse(chunk.areMorphTargetsAvailable());
    }

    /**
     * Verifies that morph targets are removed also without a transform.
     */
    @Test
    void applyTransform_whenMorphTargetsWithoutTransform_removesTargets() {
        final var chunk = morphedChunk();

        chunk.applyTransform();

        assertFalse(chunk.areMorphTargetsAvailable());
    }

    /**
     * Verifies that the transformed copy has no morph targets and the original keeps them.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void withTransformApplied_whenMorphTargetsAndTransform_returnsCopyWithoutTargets() throws AlgebraException {
        final var chunk = morphedChunk();
        final var targets = chunk.getMorphTargets();
        chunk.setTransform(reflection());

        final var result = chunk.withTransformApplied();

        assertFalse(result.areMorphTargetsAvailable());
        assertEquals(targets, chunk.getMorphTargets());
    }

    /**
     * Verifies that without a transform the same chunk keeps its morph targets.
     */
    @Test
    void withTransformApplied_whenMorphTargetsWithoutTransform_returnsSameChunkWithTargets() {
        final var chunk = morphedChunk();

        final var result = chunk.withTransformApplied();

        assertSame(chunk, result);
        assertTrue(result.areMorphTargetsAvailable());
    }

    /**
     * Verifies that a new chunk has no vertex animation.
     */
    @Test
    void constructor_whenDefault_hasNoVertexAnimation() {
        final var chunk = new DataChunk();

        assertNull(chunk.getVertexAnimation());
        assertFalse(chunk.isVertexAnimationAvailable());
    }

    /**
     * Verifies that the binding is kept by reference.
     */
    @Test
    void setVertexAnimation_whenSet_keepsReferenceAndIsAvailable() {
        final var chunk = new DataChunk();
        final var binding = mockBinding();

        chunk.setVertexAnimation(binding);

        assertSame(binding, chunk.getVertexAnimation());
        assertTrue(chunk.isVertexAnimationAvailable());
    }

    /**
     * Verifies that null removes the binding.
     */
    @Test
    void setVertexAnimation_whenNull_removesBinding() {
        final var chunk = animatedChunk();

        chunk.setVertexAnimation(null);

        assertFalse(chunk.isVertexAnimationAvailable());
    }

    /**
     * Verifies that applying a transform removes the vertex animation.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void applyTransform_whenVertexAnimationAndTransform_removesBinding() throws AlgebraException {
        final var chunk = animatedChunk();
        chunk.setTransform(reflection());

        chunk.applyTransform();

        assertFalse(chunk.isVertexAnimationAvailable());
    }

    /**
     * Verifies that the vertex animation is removed also without a transform.
     */
    @Test
    void applyTransform_whenVertexAnimationWithoutTransform_removesBinding() {
        final var chunk = animatedChunk();

        chunk.applyTransform();

        assertFalse(chunk.isVertexAnimationAvailable());
    }

    /**
     * Verifies that the transformed copy has no vertex animation and the original keeps it.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void withTransformApplied_whenVertexAnimationAndTransform_returnsCopyWithoutBinding() throws AlgebraException {
        final var chunk = animatedChunk();
        final var binding = chunk.getVertexAnimation();
        chunk.setTransform(reflection());

        final var result = chunk.withTransformApplied();

        assertFalse(result.isVertexAnimationAvailable());
        assertSame(binding, chunk.getVertexAnimation());
    }

    /**
     * Verifies that without a transform the same chunk keeps its vertex animation.
     */
    @Test
    void withTransformApplied_whenVertexAnimationWithoutTransform_returnsSameChunkWithBinding() {
        final var chunk = animatedChunk();

        final var result = chunk.withTransformApplied();

        assertSame(chunk, result);
        assertTrue(result.isVertexAnimationAvailable());
    }

    /**
     * Verifies that the copy without references to the scene has no vertex animation and the original keeps it.
     */
    @Test
    void withoutSceneReferences_whenVertexAnimation_returnsCopyWithoutBinding() {
        final var chunk = animatedChunk();

        final var result = chunk.withoutSceneReferences(null);

        assertFalse(result.isVertexAnimationAvailable());
        assertTrue(chunk.isVertexAnimationAvailable());
    }

    /**
     * Creates a morph target without deltas.
     *
     * @return a new morph target.
     */
    private static MorphTarget morphTarget() {
        return new MorphTarget(null, 0.0, null, null);
    }

    /**
     * Creates a triangle chunk with a morph target.
     *
     * @return a new chunk.
     */
    private static DataChunk morphedChunk() {
        final var chunk = triangleChunk();
        chunk.setMorphTargets(List.of(morphTarget()));
        return chunk;
    }

    /**
     * Creates a binding to a vertex animation.
     *
     * @return a new binding.
     */
    private static VertexAnimationBinding mockBinding() {
        final var frames = mock(VertexFrames.class);
        when(frames.getFrameCount()).thenReturn(1);
        return new VertexAnimationBinding(new VertexAnimation(null, new double[1], frames, null, null),
                new int[0], null);
    }

    /**
     * Creates a triangle chunk with a vertex animation.
     *
     * @return a new chunk.
     */
    private static DataChunk animatedChunk() {
        final var chunk = triangleChunk();
        chunk.setVertexAnimation(mockBinding());
        return chunk;
    }

    /**
     * Gets the bounding box of a chunk.
     *
     * @param chunk chunk to be read.
     * @return minimum x, y, z and maximum x, y, z.
     */
    private static float[] box(final DataChunk chunk) {
        return new float[]{chunk.getMinX(), chunk.getMinY(), chunk.getMinZ(),
                chunk.getMaxX(), chunk.getMaxY(), chunk.getMaxZ()};
    }

    /**
     * Creates a chunk with one triangle, indices, normals and its bounding box.
     *
     * @return a new chunk.
     */
    private static DataChunk triangleChunk() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f});
        chunk.setNormalsData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setMinX(0.0f);
        chunk.setMinY(0.0f);
        chunk.setMinZ(0.0f);
        chunk.setMaxX(1.0f);
        chunk.setMaxY(1.0f);
        chunk.setMaxZ(0.0f);
        return chunk;
    }

    /**
     * Creates a skin with a single joint.
     *
     * @return a new skin.
     */
    private static SceneSkin sceneSkin() {
        return new SceneSkin(null, new int[1], null, SceneSkin.NO_SKELETON_ROOT);
    }

    /**
     * Creates a triangle chunk with a skin, joint indices and weights.
     *
     * @return a new chunk.
     */
    private static DataChunk skinnedChunk() {
        final var chunk = triangleChunk();
        final var vertices = chunk.getVerticesCoordinatesData().length / VERTEX_COORDINATES;
        chunk.setSkin(sceneSkin());
        chunk.setInfluencesPerVertex(INFLUENCES);
        chunk.setJointIndicesData(new short[vertices * INFLUENCES]);
        chunk.setJointWeightsData(new float[vertices * INFLUENCES]);
        return chunk;
    }

    /**
     * Creates a reflection over the YZ plane.
     *
     * @return a new transformation.
     * @throws AlgebraException never happens.
     */
    private static ProjectiveTransformation3D reflection() throws AlgebraException {
        return TestTransformations.transformation(new double[]{-1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1});
    }

    /**
     * Creates the single node of a scene.
     *
     * @return a new node.
     */
    private static SceneNode sceneNode() {
        final var builder = new Scene.Builder();
        builder.addNode(NODE_NAME, Scene.NO_PARENT, NodeTransform.IDENTITY);
        return builder.build().getNode(0);
    }
}
