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

import java.util.Arrays;
import java.util.Objects;

/**
 * Structure of a 3MF file as the reader finds it: which objects exist, how they refer to each other, and where the data of each
 * mesh was staged. These types never hold vertices, triangles or any other data that grows with the mesh.
 * <p>
 * Transforms are stored as {@code double[16]} in column-major order, as the rest of the library does, so they can be used as
 * column-vector matrices. The 3MF form has 12 values, uses row vectors and has the translation last; see
 * {@link #parseTransform(String)}.
 */
final class ThreeMFModel {

    /**
     * Value of a property identifier or index that a mesh, triangle or object does not have.
     */
    static final int NO_PROPERTY = -1;

    /**
     * Message of the exception of a missing object.
     */
    private static final String OBJECT_REQUIRED = "object is required";

    /**
     * Start of the message of an invalid transform.
     */
    private static final String TRANSFORM_PREFIX = "transform ";

    /**
     * Part of the message of an invalid transform.
     */
    private static final String MUST_HAVE = "must have ";

    /**
     * Part of the message of an invalid transform value.
     */
    private static final String VALUE = "value ";

    /**
     * Number of columns of the internal matrix.
     */
    private static final int COLUMNS = 4;

    /**
     * Number of rows of a 3MF transform that are stored (the last row of the matrix is implicit).
     */
    private static final int STORED_ROWS = 3;

    /**
     * Constructor.
     */
    private ThreeMFModel() {
    }

    /**
     * Gets the identity transform.
     *
     * @return a new column-major identity matrix of 16 values.
     */
    static double[] identity() {
        final var result = new double[ThreeMFFormat.MATRIX_VALUES];
        for (var i = 0; i < COLUMNS; i++) {
            result[i * (COLUMNS + 1)] = 1.0;
        }
        return result;
    }

    /**
     * Parses the {@code transform} attribute of a component or build item.
     * <p>
     * It has 12 numbers separated by white space, {@code m00 m01 m02 m10 m11 m12 m20 m21 m22 m30 m31 m32}, that transform row
     * vectors, so that {@code x' = x * m00 + y * m10 + z * m20 + m30}. The result is the equivalent column-major 4x4 matrix.
     *
     * @param text text of the attribute.
     * @return column-major matrix of 16 values whose last row is {@code 0 0 0 1}.
     * @throws IllegalArgumentException if the text is {@code null}, does not have exactly 12 values, or has a value that is
     *                                  not a finite number.
     */
    static double[] parseTransform(final String text) {
        if (text == null) {
            throw new IllegalArgumentException(TRANSFORM_PREFIX + "is required");
        }
        final var trimmed = text.strip();
        final var tokens = trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
        if (tokens.length != ThreeMFFormat.TRANSFORM_VALUES) {
            throw new IllegalArgumentException(TRANSFORM_PREFIX + MUST_HAVE + ThreeMFFormat.TRANSFORM_VALUES
                    + " values but has " + tokens.length);
        }
        final var values = new double[ThreeMFFormat.TRANSFORM_VALUES];
        for (var i = 0; i < values.length; i++) {
            try {
                values[i] = Double.parseDouble(tokens[i]);
            } catch (final NumberFormatException e) {
                throw new IllegalArgumentException(TRANSFORM_PREFIX + VALUE + i + " is not a number: " + tokens[i],
                        e);
            }
            if (!Double.isFinite(values[i])) {
                throw new IllegalArgumentException(TRANSFORM_PREFIX + VALUE + i + " is not finite: " + tokens[i]);
            }
        }
        final var result = new double[ThreeMFFormat.MATRIX_VALUES];
        for (var column = 0; column < COLUMNS; column++) {
            for (var row = 0; row < STORED_ROWS; row++) {
                result[column * COLUMNS + row] = values[column * STORED_ROWS + row];
            }
        }
        result[ThreeMFFormat.MATRIX_VALUES - 1] = 1.0;
        return result;
    }

    /**
     * Checks that a transform has 16 values.
     *
     * @param transform transform to check.
     * @return a copy of the transform.
     * @throws IllegalArgumentException if it is {@code null} or does not have 16 values.
     */
    private static double[] copyTransform(final double[] transform) {
        if (transform == null || transform.length != ThreeMFFormat.MATRIX_VALUES) {
            throw new IllegalArgumentException(TRANSFORM_PREFIX + MUST_HAVE
                    + ThreeMFFormat.MATRIX_VALUES + " values");
        }
        return transform.clone();
    }

    /**
     * Identifies an object: the part of the file where it is defined and its identifier in that part.
     *
     * @param part name of the model part, or an empty string for the root model.
     * @param id   identifier of the object in its part.
     */
    record ObjectKey(String part, int id) {

        /**
         * Validates the key.
         *
         * @throws NullPointerException if the part is {@code null}.
         */
        ObjectKey {
            Objects.requireNonNull(part, "part is required");
        }
    }

    /**
     * Mesh of an object, with the positions of its staged data.
     *
     * @param name             name of the object, or {@code null}.
     * @param vertexCount      number of vertices.
     * @param vertexPosition   position of the first vertex in the staging file.
     * @param triangleCount    number of triangles.
     * @param trianglePosition position of the first triangle in the staging file.
     * @param pid              identifier of the default property resource of the object, or {@link #NO_PROPERTY}.
     * @param pindex           default property index of the object, or {@link #NO_PROPERTY}.
     */
    record MeshData(String name, long vertexCount, long vertexPosition, long triangleCount,
                    long trianglePosition, int pid, int pindex) {

        /**
         * Validates the counts and positions.
         *
         * @throws IllegalArgumentException if a count or a position is negative.
         */
        MeshData {
            if (vertexCount < 0 || vertexPosition < 0 || triangleCount < 0 || trianglePosition < 0) {
                throw new IllegalArgumentException("counts and positions must not be negative");
            }
        }
    }

    /**
     * Component of an object that is an assembly.
     *
     * @param object    referred object.
     * @param transform column-major transform of 16 values.
     */
    record Component(ObjectKey object, double[] transform) {

        /**
         * Validates the component and copies the transform.
         *
         * @throws NullPointerException     if the object is {@code null}.
         * @throws IllegalArgumentException if the transform is {@code null} or does not have 16 values.
         */
        Component {
            Objects.requireNonNull(object, OBJECT_REQUIRED);
            transform = copyTransform(transform);
        }

        /**
         * Gets the transform.
         *
         * @return a copy of the column-major transform.
         */
        @Override
        public double[] transform() {
            return transform.clone();
        }

        /**
         * Checks equality by object and transform values.
         *
         * @return {@code true} if equal.
         */
        @Override
        public boolean equals(final Object other) {
            return other instanceof Component c && object.equals(c.object) && Arrays.equals(transform, c.transform);
        }

        /**
         * Gets the hash code.
         *
         * @return hash code of the object and transform values.
         */
        @Override
        public int hashCode() {
            return Objects.hash(object, Arrays.hashCode(transform));
        }

    }

    /**
     * Item of the build section.
     *
     * @param object    referred object.
     * @param transform column-major transform of 16 values.
     */
    record Item(ObjectKey object, double[] transform) {

        /**
         * Validates the item and copies the transform.
         *
         * @throws NullPointerException     if the object is {@code null}.
         * @throws IllegalArgumentException if the transform is {@code null} or does not have 16 values.
         */
        Item {
            Objects.requireNonNull(object, OBJECT_REQUIRED);
            transform = copyTransform(transform);
        }

        /**
         * Gets the transform.
         *
         * @return a copy of the column-major transform.
         */
        @Override
        public double[] transform() {
            return transform.clone();
        }

        /**
         * Checks equality by object and transform values.
         *
         * @return {@code true} if equal.
         */
        @Override
        public boolean equals(final Object other) {
            return other instanceof Item i && object.equals(i.object) && Arrays.equals(transform, i.transform);
        }

        /**
         * Gets the hash code.
         *
         * @return hash code of the object and transform values.
         */
        @Override
        public int hashCode() {
            return Objects.hash(object, Arrays.hashCode(transform));
        }

    }

    /**
     * Base material of a {@code basematerials} resource.
     *
     * @param name  name of the material, or {@code null}.
     * @param red   red component, 0 to 255 (sRGB).
     * @param green green component, 0 to 255 (sRGB).
     * @param blue  blue component, 0 to 255 (sRGB).
     * @param alpha alpha component, 0 to 255.
     */
    record BaseMaterial(String name, int red, int green, int blue, int alpha) {

        /**
         * Maximum value of a color component.
         */
        private static final int MAX_COMPONENT = 255;

        /**
         * Validates the components.
         *
         * @throws IllegalArgumentException if a component is out of range.
         */
        BaseMaterial {
            if (outOfRange(red) || outOfRange(green) || outOfRange(blue) || outOfRange(alpha)) {
                throw new IllegalArgumentException("color components must be between 0 and " + MAX_COMPONENT);
            }
        }

        /**
         * Checks whether a color component is out of range.
         *
         * @param value component.
         * @return {@code true} if it is not between 0 and 255.
         */
        private static boolean outOfRange(final int value) {
            return value < 0 || value > MAX_COMPONENT;
        }
    }

    /**
     * Texture of a {@code texture2d} resource.
     *
     * @param path        name of the part that holds the image.
     * @param contentType content type of the image.
     * @param tileStyleU  tile style along U ({@code wrap}, {@code mirror}, {@code clamp} or {@code none}).
     * @param tileStyleV  tile style along V ({@code wrap}, {@code mirror}, {@code clamp} or {@code none}).
     * @param filter      filter of the texture.
     */
    record TextureResource(String path, String contentType, String tileStyleU, String tileStyleV, String filter) {

        /**
         * Validates the texture.
         *
         * @throws NullPointerException if any value is {@code null}.
         */
        TextureResource {
            Objects.requireNonNull(path, "path is required");
            Objects.requireNonNull(contentType, "contentType is required");
            Objects.requireNonNull(tileStyleU, "tileStyleU is required");
            Objects.requireNonNull(tileStyleV, "tileStyleV is required");
            Objects.requireNonNull(filter, "filter is required");
        }
    }
}
