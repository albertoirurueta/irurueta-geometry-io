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

import java.io.IOException;
import java.util.Arrays;

/**
 * Reads the values of a glTF accessor by blocks from a reader, so that arrays in memory and staging files are served
 * by the same code and memory does not depend on the number of elements.
 * <p>
 * Supported are the component types allowed by glTF 2.0 for accessors ({@code BYTE}, {@code UNSIGNED_BYTE},
 * {@code SHORT}, {@code UNSIGNED_SHORT}, {@code UNSIGNED_INT} and {@code FLOAT}, all of them little-endian, so
 * {@code KHR_mesh_quantization} data is read), the types {@code SCALAR}, {@code VEC2}, {@code VEC3}, {@code VEC4},
 * {@code MAT2}, {@code MAT3} and {@code MAT4} (with the column padding of the specification), normalised or not, with an
 * optional {@code byteStride}, with sparse substitution (indices strictly increasing, merged while reading) and without
 * buffer view (all zeros, before the sparse substitution if any).
 * <p>
 * Every layout is validated with {@code long} arithmetic by the constructor, before any block is allocated or read: the
 * type, the alignment, and that the data fits in the buffer view and the buffer. Positions are {@code long}.
 * <p>
 * This class is not thread safe and moves the position of the reader: each call seeks where it needs.
 * It takes plain parameters instead of a document because glTF documents are parsed elsewhere; a local class
 * is needed because no irurueta library reads glTF accessors.
 */
final class GLTFAccessorReader {

    /**
     * Alignment in bytes of the columns of a matrix.
     */
    private static final int COLUMN_ALIGNMENT = 4;

    /**
     * Rows of a three-component type ({@code VEC3}, {@code MAT3}).
     */
    private static final int THREE_ROWS = 3;

    /**
     * Rows of a four-component type ({@code VEC4}, {@code MAT4}).
     */
    private static final int FOUR_ROWS = 4;

    /**
     * Size in bytes of 32-bit components.
     */
    private static final int INT_SIZE = 4;

    /**
     * Type {@code MAT2}, not defined in {@link GLTFFormat}.
     */
    private static final String TYPE_MAT2 = "MAT2";

    /**
     * Type {@code MAT3}, not defined in {@link GLTFFormat}.
     */
    private static final String TYPE_MAT3 = "MAT3";

    /**
     * Largest value of a signed byte, divisor of normalised bytes.
     */
    private static final float MAX_BYTE = 127.0f;

    /**
     * Largest value of an unsigned byte, divisor of normalised unsigned bytes.
     */
    private static final float MAX_UNSIGNED_BYTE = 255.0f;

    /**
     * Largest value of a signed short, divisor of normalised shorts.
     */
    private static final float MAX_SHORT = 32767.0f;

    /**
     * Largest value of an unsigned short, divisor of normalised unsigned shorts.
     */
    private static final float MAX_UNSIGNED_SHORT = 65535.0f;

    /**
     * Reader of the data.
     */
    private final AbstractFileReaderAndWriter reader;

    /**
     * Number of elements of the accessor.
     */
    private final long count;

    /**
     * Component type of the accessor.
     */
    private final int componentType;

    /**
     * Number of components of each element.
     */
    private final int components;

    /**
     * Number of rows of a matrix, or {@code components} for scalars and vectors.
     */
    private final int rows;

    /**
     * Whether the type is a matrix.
     */
    private final boolean matrix;

    /**
     * Whether integer values are normalised to floats.
     */
    private final boolean normalized;

    /**
     * Number of bytes of a component.
     */
    private final int componentSize;

    /**
     * Number of bytes of a matrix column, with padding.
     */
    private final int columnSize;

    /**
     * Number of bytes of an element.
     */
    private final int elementSize;

    /**
     * Distance in bytes between elements.
     */
    private final long stride;

    /**
     * Position in the reader of the first element, or -1 when there is no buffer view.
     */
    private final long dataStart;

    /**
     * Sparse substitution, or {@code null}.
     */
    private final Sparse sparse;

    /**
     * Position in the reader of the first sparse index.
     */
    private final long sparseIndicesStart;

    /**
     * Position in the reader of the first sparse value.
     */
    private final long sparseValuesStart;

    /**
     * Number of bytes of a sparse index.
     */
    private final int sparseIndexSize;

    /**
     * Validates the layout and prepares the reader.
     *
     * @param reader        reader of the buffers.
     * @param count         number of elements of the accessor.
     * @param componentType component type of the accessor.
     * @param type          type of the accessor ({@code SCALAR}, {@code VEC2}...{@code MAT4}).
     * @param normalized    whether integer values are normalised.
     * @param view          where data is stored, or {@code null} when the accessor has no buffer view (zeros).
     * @param sparse        sparse substitution, or {@code null}.
     * @throws LoaderException if the type or the component type are not supported, the alignment is not valid,
     *                         normalisation is not allowed, sparse data is invalid, or data does not fit in the
     *                         buffer view or the buffer.
     * @throws IOException     if the indices of the sparse substitution cannot be read.
     */
    GLTFAccessorReader(final AbstractFileReaderAndWriter reader, final long count, final int componentType,
                       final String type, final boolean normalized, final View view, final Sparse sparse)
            throws LoaderException, IOException {
        if (reader == null || type == null) {
            throw new IllegalArgumentException();
        }
        if (count < 0) {
            throw new LoaderException("Accessor count must not be negative: " + count);
        }
        this.reader = reader;
        this.count = count;
        this.componentType = componentType;
        this.normalized = normalized;
        this.sparse = sparse;
        this.componentSize = componentSize(componentType);
        if (normalized && (componentType == GLTFFormat.COMPONENT_TYPE_FLOAT
                || componentType == GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT)) {
            throw new LoaderException("Component type " + componentType + " cannot be normalised");
        }

        final int cols;
        switch (type) {
            case GLTFFormat.TYPE_SCALAR -> {
                rows = 1;
                cols = 1;
            }
            case GLTFFormat.TYPE_VEC2 -> {
                rows = 2;
                cols = 1;
            }
            case GLTFFormat.TYPE_VEC3 -> {
                rows = THREE_ROWS;
                cols = 1;
            }
            case GLTFFormat.TYPE_VEC4 -> {
                rows = FOUR_ROWS;
                cols = 1;
            }
            case TYPE_MAT2 -> {
                rows = 2;
                cols = 2;
            }
            case TYPE_MAT3 -> {
                rows = THREE_ROWS;
                cols = THREE_ROWS;
            }
            case GLTFFormat.TYPE_MAT4 -> {
                rows = FOUR_ROWS;
                cols = FOUR_ROWS;
            }
            default -> throw new LoaderException("Unsupported accessor type: " + type);
        }
        this.matrix = cols > 1;
        this.components = rows * cols;
        if (matrix) {
            this.columnSize = roundUp((long) rows * componentSize, COLUMN_ALIGNMENT);
            this.elementSize = cols * columnSize;
        } else {
            this.columnSize = rows * componentSize;
            this.elementSize = columnSize;
        }

        if (view == null) {
            this.stride = elementSize;
            this.dataStart = -1;
        } else {
            this.stride = view.byteStride() == 0 ? elementSize : view.byteStride();
            if (view.byteStride() < 0 || (view.byteStride() != 0
                    && (view.byteStride() < elementSize || view.byteStride() % componentSize != 0))) {
                throw new LoaderException("Invalid byte stride: " + view.byteStride());
            }
            this.dataStart = checkRegion(view, count, elementSize, stride, componentSize, "Accessor");
        }

        if (sparse == null) {
            sparseIndicesStart = -1;
            sparseValuesStart = -1;
            sparseIndexSize = 0;
        } else {
            if (sparse.count() < 1 || sparse.count() > count || sparse.indices() == null
                    || sparse.values() == null) {
                throw new LoaderException("Invalid sparse accessor");
            }
            if (sparse.indicesComponentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE
                    && sparse.indicesComponentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT
                    && sparse.indicesComponentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT) {
                throw new LoaderException("Invalid sparse index type: " + sparse.indicesComponentType());
            }
            sparseIndexSize = componentSize(sparse.indicesComponentType());
            sparseIndicesStart = checkRegion(sparse.indices(), sparse.count(), sparseIndexSize, sparseIndexSize,
                    sparseIndexSize, "Sparse indices");
            sparseValuesStart = checkRegion(sparse.values(), sparse.count(), elementSize, elementSize,
                    componentSize, "Sparse values");
            checkSparseIndices();
        }
    }

    /**
     * Gets the number of elements of the accessor.
     *
     * @return number of elements.
     */
    long getCount() {
        return count;
    }

    /**
     * Gets the number of components of each element (1 for scalars, 4 for {@code VEC4}, 16 for {@code MAT4}...).
     *
     * @return number of components.
     */
    int getComponents() {
        return components;
    }

    /**
     * Reads a block of elements as {@code float} values. Integer values are divided by the largest value of their
     * type when the accessor is normalised (clamped to -1 for signed types), and converted otherwise.
     *
     * @param start        index of the first element to read.
     * @param n            number of elements to read.
     * @param dest         array that receives {@code n * getComponents()} values, element after element.
     * @param destPosition position in {@code dest} of the first value.
     * @throws LoaderException if the range of elements or of the array is not valid, or sparse data is invalid.
     * @throws IOException     if the reader fails.
     */
    void readFloats(final long start, final int n, final float[] dest, final int destPosition)
            throws LoaderException, IOException {
        checkBlock(start, n, dest == null ? -1 : dest.length, destPosition);
        if (dataStart < 0) {
            Arrays.fill(dest, destPosition, destPosition + n * components, 0.0f);
        } else {
            readBase(dataStart, stride, start, n, dest, null, destPosition);
        }
        if (sparse != null) {
            mergeSparse(start, n, dest, null, destPosition);
        }
    }

    /**
     * Reads a block of elements as {@code int} values, without normalisation. It is meant for indices.
     *
     * @param start        index of the first element to read.
     * @param n            number of elements to read.
     * @param dest         array that receives {@code n * getComponents()} values, element after element.
     * @param destPosition position in {@code dest} of the first value.
     * @throws LoaderException if the accessor is of float type, the range of elements or of the array is not valid, a
     *                         value does not fit in an {@code int}, or sparse data is invalid.
     * @throws IOException     if the reader fails.
     */
    void readInts(final long start, final int n, final int[] dest, final int destPosition)
            throws LoaderException, IOException {
        if (componentType == GLTFFormat.COMPONENT_TYPE_FLOAT) {
            throw new LoaderException("Float data cannot be read as integers");
        }
        checkBlock(start, n, dest == null ? -1 : dest.length, destPosition);
        if (dataStart < 0) {
            Arrays.fill(dest, destPosition, destPosition + n * components, 0);
        } else {
            readBase(dataStart, stride, start, n, null, dest, destPosition);
        }
        if (sparse != null) {
            mergeSparse(start, n, null, dest, destPosition);
        }
    }

    /**
     * Validates that a block can be read and stored.
     *
     * @param start        first element.
     * @param n            number of elements.
     * @param destLength   length of the destination array, or -1 if it is {@code null}.
     * @param destPosition position in the destination.
     * @throws LoaderException if the range is not valid.
     */
    private void checkBlock(final long start, final int n, final int destLength, final int destPosition)
            throws LoaderException {
        if (destLength < 0) {
            throw new IllegalArgumentException();
        }
        if (start < 0 || n < 0 || start > count || n > count - start) {
            throw new LoaderException("Range of elements out of the accessor: " + start + " + " + n
                    + " of " + count);
        }
        if (destPosition < 0 || (long) destPosition + (long) n * components > destLength) {
            throw new LoaderException("Destination array too small");
        }
    }

    /**
     * Reads elements stored with a stride.
     *
     * @param first        position of the first element of the accessor (or of the sparse values).
     * @param step         distance between elements.
     * @param start        index of the first element.
     * @param n            number of elements.
     * @param floats       destination of floats, or {@code null}.
     * @param ints         destination of ints, or {@code null}.
     * @param destPosition first position in the destination.
     * @throws LoaderException if a value is not valid.
     * @throws IOException     if the reader fails.
     */
    private void readBase(final long first, final long step, final long start, final int n, final float[] floats,
                          final int[] ints, final int destPosition) throws LoaderException, IOException {
        var position = destPosition;
        for (var i = 0; i < n; i++) {
            final var elementPosition = first + (start + i) * step;
            if (matrix) {
                for (var c = 0; c < components; c++) {
                    final var column = c / rows;
                    final var row = c % rows;
                    reader.seek(elementPosition + (long) column * columnSize + (long) row * componentSize);
                    store(floats, ints, position++);
                }
            } else {
                if (i == 0 || step != elementSize) {
                    reader.seek(elementPosition);
                }
                for (var c = 0; c < components; c++) {
                    store(floats, ints, position++);
                }
            }
        }
    }

    /**
     * Reads the component at the position of the reader and stores it.
     *
     * @param floats   destination of floats, or {@code null}.
     * @param ints     destination of ints, or {@code null}.
     * @param position index in the destination.
     * @throws LoaderException if the value does not fit in an {@code int}.
     * @throws IOException     if the reader fails.
     */
    private void store(final float[] floats, final int[] ints, final int position)
            throws LoaderException, IOException {
        if (componentType == GLTFFormat.COMPONENT_TYPE_FLOAT) {
            floats[position] = reader.readFloat(EndianType.LITTLE_ENDIAN_TYPE);
            return;
        }
        final var raw = readInteger(reader, componentType);
        if (ints != null) {
            if (raw > Integer.MAX_VALUE || raw < Integer.MIN_VALUE) {
                throw new LoaderException("Value does not fit in an int: " + raw);
            }
            ints[position] = (int) raw;
        } else {
            floats[position] = normalized ? normalize(raw) : (float) raw;
        }
    }

    /**
     * Converts an integer to the range of floats of its (normalised) component type.
     *
     * @param raw value read.
     * @return normalised value.
     */
    private float normalize(final long raw) {
        return switch (componentType) {
            case GLTFFormat.COMPONENT_TYPE_BYTE -> Math.max(raw / MAX_BYTE, -1.0f);
            case GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE -> raw / MAX_UNSIGNED_BYTE;
            case GLTFFormat.COMPONENT_TYPE_SHORT -> Math.max(raw / MAX_SHORT, -1.0f);
            default -> raw / MAX_UNSIGNED_SHORT;
        };
    }

    /**
     * Replaces the elements of a block that are in the sparse substitution.
     *
     * @param start        index of the first element of the block.
     * @param n            number of elements of the block.
     * @param floats       destination of floats, or {@code null}.
     * @param ints         destination of ints, or {@code null}.
     * @param destPosition position in the destination of the first element.
     * @throws LoaderException if a value is not valid.
     * @throws IOException     if the reader fails.
     */
    private void mergeSparse(final long start, final int n, final float[] floats, final int[] ints,
                             final int destPosition) throws LoaderException, IOException {
        // first sparse entry whose index is not below start (indices are sorted and were validated)
        var low = 0L;
        var high = sparse.count();
        while (low < high) {
            final var middle = (low + high) >>> 1;
            if (readSparseIndex(middle) < start) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        final var end = start + n;
        for (var k = low; k < sparse.count(); k++) {
            final var index = readSparseIndex(k);
            if (index >= end) {
                break;
            }
            final var destination = destPosition + (int) (index - start) * components;
            readSparseValue(k, floats, ints, destination);
        }
    }

    /**
     * Reads the values of a sparse entry.
     *
     * @param k           index of the sparse entry.
     * @param floats      destination of floats, or {@code null}.
     * @param ints        destination of ints, or {@code null}.
     * @param destination first position in the destination.
     * @throws LoaderException if a value is not valid.
     * @throws IOException     if the reader fails.
     */
    private void readSparseValue(final long k, final float[] floats, final int[] ints, final int destination)
            throws LoaderException, IOException {
        readBase(sparseValuesStart, elementSize, k, 1, floats, ints, destination);
    }

    /**
     * Reads an index of the sparse substitution.
     *
     * @param k number of the entry.
     * @return index of the substituted element.
     * @throws IOException if the reader fails.
     */
    private long readSparseIndex(final long k) throws IOException {
        reader.seek(sparseIndicesStart + k * sparseIndexSize);
        return readInteger(reader, sparse.indicesComponentType());
    }

    /**
     * Checks that sparse indices are strictly increasing and inside the accessor.
     *
     * @throws LoaderException if they are not.
     * @throws IOException     if the reader fails.
     */
    private void checkSparseIndices() throws LoaderException, IOException {
        var previous = -1L;
        reader.seek(sparseIndicesStart);
        for (var k = 0L; k < sparse.count(); k++) {
            final var index = readInteger(reader, sparse.indicesComponentType());
            if (index <= previous || index >= count) {
                throw new LoaderException("Sparse indices must be strictly increasing and below the count: "
                        + index);
            }
            previous = index;
        }
    }

    /**
     * Validates a region of a buffer and gives its position in the reader.
     *
     * @param view          region.
     * @param n             number of elements.
     * @param elementBytes  size of an element.
     * @param step          distance between elements.
     * @param alignment     required alignment of the start.
     * @param name          name for messages.
     * @return position of the first element in the reader.
     * @throws LoaderException if it does not fit or is not aligned.
     */
    private static long checkRegion(final View view, final long n, final int elementBytes, final long step,
                                    final int alignment, final String name) throws LoaderException {
        if (view.bufferStart() < 0 || view.bufferLength() < 0 || view.viewOffset() < 0 || view.viewLength() < 0
                || view.byteOffset() < 0) {
            throw new LoaderException(name + " has a negative offset or length");
        }
        try {
            final var viewEnd = Math.addExact(view.viewOffset(), view.viewLength());
            if (viewEnd > view.bufferLength()) {
                throw new LoaderException(name + ": buffer view out of the buffer");
            }
            final var relative = Math.addExact(view.viewOffset(), view.byteOffset());
            if (relative % alignment != 0) {
                throw new LoaderException(name + ": offset is not aligned to " + alignment + " bytes");
            }
            if (n > 0) {
                final var used = Math.addExact(Math.addExact(view.byteOffset(),
                        Math.multiplyExact(n - 1, step)), elementBytes);
                if (used > view.viewLength()) {
                    throw new LoaderException(name + ": data out of the buffer view");
                }
            }
            return Math.addExact(view.bufferStart(), relative);
        } catch (final ArithmeticException e) {
            throw new LoaderException(name + ": offsets or count overflow", e);
        }
    }

    /**
     * Gets the number of bytes of a component type allowed in accessors.
     *
     * @param type component type.
     * @return size in bytes.
     * @throws LoaderException if the type is not allowed.
     */
    private static int componentSize(final int type) throws LoaderException {
        return switch (type) {
            case GLTFFormat.COMPONENT_TYPE_BYTE, GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE -> 1;
            case GLTFFormat.COMPONENT_TYPE_SHORT, GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT -> 2;
            case GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT, GLTFFormat.COMPONENT_TYPE_FLOAT -> INT_SIZE;
            default -> throw new LoaderException("Unsupported component type: " + type);
        };
    }

    /**
     * Rounds a value up to a multiple.
     *
     * @param value    value.
     * @param multiple multiple.
     * @return rounded value.
     */
    private static int roundUp(final long value, final int multiple) {
        return (int) ((value + multiple - 1) / multiple * multiple);
    }

    /**
     * Reads an integer component, little-endian.
     *
     * @param r    reader.
     * @param type integer component type.
     * @return value as a {@code long}.
     * @throws IOException if the reader fails.
     */
    private static long readInteger(final AbstractFileReaderAndWriter r, final int type) throws IOException {
        return switch (type) {
            case GLTFFormat.COMPONENT_TYPE_BYTE -> r.readByte();
            case GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE -> r.readUnsignedByte();
            case GLTFFormat.COMPONENT_TYPE_SHORT -> r.readShort(EndianType.LITTLE_ENDIAN_TYPE);
            case GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT -> r.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
            default -> r.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
        };
    }

    /**
     * Description of where data is stored: a buffer inside the reader, a range of it (the buffer view) and an offset
     * of the accessor inside the view. All offsets are in bytes.
     *
     * @param bufferStart  position in the reader of the first byte of the buffer.
     * @param bufferLength length of the buffer.
     * @param viewOffset   offset of the buffer view from the start of the buffer.
     * @param viewLength   length of the buffer view.
     * @param byteOffset   offset of the accessor from the start of the buffer view.
     * @param byteStride   distance between elements, 0 when they are tightly packed.
     */
    record View(long bufferStart, long bufferLength, long viewOffset, long viewLength, long byteOffset,
                int byteStride) {
    }

    /**
     * Sparse substitution: some elements are replaced by values stored elsewhere.
     *
     * @param count                 number of substituted elements.
     * @param indices               where the indices are stored (its stride is ignored: they are tightly packed).
     * @param indicesComponentType  component type of the indices (unsigned byte, short or int).
     * @param values                where the values are stored (its stride is ignored: they are tightly packed).
     */
    record Sparse(long count, View indices, int indicesComponentType, View values) {
    }
}
