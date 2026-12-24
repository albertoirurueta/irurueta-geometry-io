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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;

/**
 * Reads the values of a glTF accessor by blocks from a file access, so that arrays in memory and staging files are
 * served by the same code and memory does not depend on the number of elements.
 * <p>
 * Supported are the component types allowed by glTF 2.0 for accessors ({@code BYTE}, {@code UNSIGNED_BYTE},
 * {@code SHORT}, {@code UNSIGNED_SHORT}, {@code UNSIGNED_INT} and {@code FLOAT}, all of them little-endian, so
 * {@code KHR_mesh_quantization} data is read), the types {@code SCALAR}, {@code VEC2}, {@code VEC3}, {@code VEC4},
 * {@code MAT2}, {@code MAT3} and {@code MAT4} (with the column padding of the specification), normalised or not, with
 * an optional {@code byteStride}, with sparse substitution (indices strictly increasing, merged while reading) and
 * without buffer view (all zeros, before the sparse substitution if any).
 * <p>
 * Every layout is validated with {@code long} arithmetic by the constructor, before any block is allocated or read: the
 * type, the alignment, and that the data fits in the buffer view and the buffer. Positions are {@code long}.
 * <p>
 * Data is read from the file access by blocks of up to {@value #BUFFER_SIZE} bytes and decoded from them, because a
 * call to the file access for each value is slow, and is a system call when the file is not mapped.
 * <p>
 * This class is not thread safe and moves the position of the file access: each block seeks where it needs.
 * It takes plain parameters instead of a document because glTF documents are parsed elsewhere; a local class
 * is needed because no irurueta library reads glTF accessors.
 */
final class GLTFAccessorReader {

    /**
     * Maximum size in bytes of the blocks that are read. It is larger than any element.
     */
    static final int BUFFER_SIZE = 64 * 1024;

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Mask to get an unsigned short.
     */
    private static final int SHORT_MASK = 0xFFFF;

    /**
     * Mask to get an unsigned int.
     */
    private static final long INT_MASK = 0xFFFFFFFFL;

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
     * File access to the data.
     */
    private final AbstractFileAccess fileAccess;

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
     * Position in the file access to the first element, or -1 when there is no buffer view.
     */
    private final long dataStart;

    /**
     * Sparse substitution, or {@code null}.
     */
    private final Sparse sparse;

    /**
     * Position in the file access to the first sparse index.
     */
    private final long sparseIndicesStart;

    /**
     * Position in the file access to the first sparse value.
     */
    private final long sparseValuesStart;

    /**
     * Number of bytes of a sparse index.
     */
    private final int sparseIndexSize;

    /**
     * Block of the data of the accessor, or {@code null} when there is no buffer view.
     */
    private final Window data;

    /**
     * Block of the sparse indices, or {@code null} when there is no sparse substitution.
     */
    private final Window sparseIndices;

    /**
     * Block of the sparse values, or {@code null} when there is no sparse substitution.
     */
    private final Window sparseValues;

    /**
     * Element that follows the last block that was merged with the sparse substitution.
     */
    private long nextMergeStart;

    /**
     * First sparse entry that is not before {@link #nextMergeStart}.
     */
    private long nextSparseEntry;

    /**
     * Validates the layout and prepares the reader.
     *
     * @param fileAccess    file access to the buffers.
     * @param count         number of elements of the accessor.
     * @param componentType component type of the accessor.
     * @param type          type of the accessor ({@code SCALAR}, {@code VEC2}...{@code MAT4}).
     * @param normalized    whether integer values are normalised.
     * @param view          where data is stored, or {@code null} when the accessor has no buffer view (zeros).
     * @param sparse        sparse substitution, or {@code null}.
     * @throws GeometryDataException if the type or the component type are not supported, the alignment is not valid,
     *                               normalisation is not allowed, sparse data is invalid, or data does not fit in the
     *                               buffer view or the buffer.
     * @throws IOException           if the indices of the sparse substitution cannot be read.
     */
    GLTFAccessorReader(final AbstractFileAccess fileAccess, final long count, final int componentType,
                       final String type, final boolean normalized, final View view, final Sparse sparse)
            throws GeometryDataException, IOException {
        if (fileAccess == null || type == null) {
            throw new IllegalArgumentException();
        }
        if (count < 0) {
            throw new GeometryDataException("Accessor count must not be negative: " + count);
        }
        this.fileAccess = fileAccess;
        this.count = count;
        this.componentType = componentType;
        this.normalized = normalized;
        this.sparse = sparse;
        this.componentSize = componentSize(componentType);
        if (normalized && (componentType == GLTFFormat.COMPONENT_TYPE_FLOAT
                || componentType == GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT)) {
            throw new GeometryDataException("Component type " + componentType + " cannot be normalised");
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
            default -> throw new GeometryDataException("Unsupported accessor type: " + type);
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
            this.data = null;
        } else {
            this.stride = view.byteStride() == 0 ? elementSize : view.byteStride();
            if (view.byteStride() < 0 || (view.byteStride() != 0
                    && (view.byteStride() < elementSize || view.byteStride() % componentSize != 0))) {
                throw new GeometryDataException("Invalid byte stride: " + view.byteStride());
            }
            this.dataStart = checkRegion(view, count, elementSize, stride, componentSize, "Accessor");
            this.data = new Window(count == 0 ? dataStart : dataStart + (count - 1) * stride + elementSize);
        }

        if (sparse == null) {
            sparseIndicesStart = -1;
            sparseValuesStart = -1;
            sparseIndexSize = 0;
            sparseIndices = null;
            sparseValues = null;
        } else {
            if (sparse.count() < 1 || sparse.count() > count || sparse.indices() == null
                    || sparse.values() == null) {
                throw new GeometryDataException("Invalid sparse accessor");
            }
            if (sparse.indicesComponentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE
                    && sparse.indicesComponentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT
                    && sparse.indicesComponentType() != GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT) {
                throw new GeometryDataException("Invalid sparse index type: " + sparse.indicesComponentType());
            }
            sparseIndexSize = componentSize(sparse.indicesComponentType());
            sparseIndicesStart = checkRegion(sparse.indices(), sparse.count(), sparseIndexSize, sparseIndexSize,
                    sparseIndexSize, "Sparse indices");
            sparseValuesStart = checkRegion(sparse.values(), sparse.count(), elementSize, elementSize,
                    componentSize, "Sparse values");
            sparseIndices = new Window(sparseIndicesStart + sparse.count() * sparseIndexSize);
            sparseValues = new Window(sparseValuesStart + sparse.count() * elementSize);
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
     * @throws GeometryDataException if the range of elements or of the array is not valid, or sparse data is invalid.
     * @throws IOException           if the file access fails.
     */
    void readFloats(final long start, final int n, final float[] dest, final int destPosition)
            throws GeometryDataException, IOException {
        checkBlock(start, n, dest == null ? -1 : dest.length, destPosition);
        if (dataStart < 0) {
            Arrays.fill(dest, destPosition, destPosition + n * components, 0.0f);
        } else {
            readElements(data, dataStart + start * stride, stride, n, dest, null, destPosition);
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
     * @throws GeometryDataException if the accessor is of float type, the range of elements or of the array is not
     *                               valid, a value does not fit in an {@code int}, or sparse data is invalid.
     * @throws IOException           if the file access fails.
     */
    void readInts(final long start, final int n, final int[] dest, final int destPosition)
            throws GeometryDataException, IOException {
        if (componentType == GLTFFormat.COMPONENT_TYPE_FLOAT) {
            throw new GeometryDataException("Float data cannot be read as integers");
        }
        checkBlock(start, n, dest == null ? -1 : dest.length, destPosition);
        if (dataStart < 0) {
            Arrays.fill(dest, destPosition, destPosition + n * components, 0);
        } else {
            readElements(data, dataStart + start * stride, stride, n, null, dest, destPosition);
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
     * @throws GeometryDataException if the range is not valid.
     */
    private void checkBlock(final long start, final int n, final int destLength, final int destPosition)
            throws GeometryDataException {
        if (destLength < 0) {
            throw new IllegalArgumentException();
        }
        if (start < 0 || n < 0 || start > count || n > count - start) {
            throw new GeometryDataException("Range of elements out of the accessor: " + start + " + " + n
                    + " of " + count);
        }
        if (destPosition < 0 || (long) destPosition + (long) n * components > destLength) {
            throw new GeometryDataException("Destination array too small");
        }
    }

    /**
     * Reads elements stored with a stride.
     *
     * @param window       block of the data.
     * @param first        position of the first element to be read.
     * @param step         distance between elements.
     * @param n            number of elements.
     * @param floats       destination of floats, or {@code null}.
     * @param ints         destination of ints, or {@code null}.
     * @param destPosition first position in the destination.
     * @throws GeometryDataException if a value is not valid or data ends before expected.
     * @throws IOException           if the file access fails.
     */
    private void readElements(final Window window, final long first, final long step, final int n,
                              final float[] floats, final int[] ints, final int destPosition)
            throws GeometryDataException, IOException {
        if (componentType == GLTFFormat.COMPONENT_TYPE_FLOAT && step == (long) components * INT_SIZE) {
            readContiguousFloats(window, first, n * components, floats, destPosition);
            return;
        }
        var position = destPosition;
        for (var i = 0; i < n; i++) {
            final var offset = window.locate(first + i * step, elementSize);
            if (matrix) {
                for (var c = 0; c < components; c++) {
                    store(window.bytes, offset + c / rows * columnSize + c % rows * componentSize, floats, ints,
                            position++);
                }
            } else {
                for (var c = 0; c < components; c++) {
                    store(window.bytes, offset + c * componentSize, floats, ints, position++);
                }
            }
        }
    }

    /**
     * Reads {@code float} values without gaps between them, copying them by blocks.
     *
     * @param window       block of the data.
     * @param first        position of the first value.
     * @param length       number of values.
     * @param dest         destination.
     * @param destPosition first position in the destination.
     * @throws GeometryDataException if data ends before expected.
     * @throws IOException           if the file access fails.
     */
    private static void readContiguousFloats(final Window window, final long first, final int length,
                                             final float[] dest, final int destPosition)
            throws GeometryDataException, IOException {
        var done = 0;
        while (done < length) {
            final var offset = window.locate(first + (long) done * INT_SIZE, INT_SIZE);
            // all the positions of the values are multiples of the size of a float from the start of the block
            final var n = Math.min(length - done, (window.length - offset) / INT_SIZE);
            window.floats.get(offset / INT_SIZE, dest, destPosition + done, n);
            done += n;
        }
    }

    /**
     * Decodes a component and stores it.
     *
     * @param bytes    block that has the component.
     * @param offset   offset of the component in the block.
     * @param floats   destination of floats, or {@code null}.
     * @param ints     destination of ints, or {@code null}.
     * @param position index in the destination.
     * @throws GeometryDataException if the value does not fit in an {@code int}.
     */
    private void store(final ByteBuffer bytes, final int offset, final float[] floats, final int[] ints,
                       final int position) throws GeometryDataException {
        if (componentType == GLTFFormat.COMPONENT_TYPE_FLOAT) {
            floats[position] = bytes.getFloat(offset);
            return;
        }
        final var raw = integerAt(bytes, offset, componentType);
        if (ints != null) {
            if (raw > Integer.MAX_VALUE) {
                throw new GeometryDataException("Value does not fit in an int: " + raw);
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
     * @throws GeometryDataException if a value is not valid.
     * @throws IOException           if the file access fails.
     */
    private void mergeSparse(final long start, final int n, final float[] floats, final int[] ints,
                             final int destPosition) throws GeometryDataException, IOException {
        // indices are sorted and were validated, and blocks are normally read in order
        var k = start == nextMergeStart ? nextSparseEntry : firstSparseEntry(start);
        final var end = start + n;
        while (k < sparse.count()) {
            final var index = readSparseIndex(k);
            if (index >= end) {
                break;
            }
            final var destination = destPosition + (int) (index - start) * components;
            readElements(sparseValues, sparseValuesStart + k * elementSize, elementSize, 1, floats, ints, destination);
            k++;
        }
        nextMergeStart = end;
        nextSparseEntry = k;
    }

    /**
     * Finds the first sparse entry whose element is not before another one.
     *
     * @param start index of an element of the accessor.
     * @return number of the entry, or the number of entries if there is none.
     * @throws GeometryDataException if data ends before expected.
     * @throws IOException           if the file access fails.
     */
    private long firstSparseEntry(final long start) throws GeometryDataException, IOException {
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
        return low;
    }

    /**
     * Reads an index of the sparse substitution.
     *
     * @param k number of the entry.
     * @return index of the substituted element.
     * @throws GeometryDataException if data ends before expected.
     * @throws IOException           if the file access fails.
     */
    private long readSparseIndex(final long k) throws GeometryDataException, IOException {
        final var offset = sparseIndices.locate(sparseIndicesStart + k * sparseIndexSize, sparseIndexSize);
        return integerAt(sparseIndices.bytes, offset, sparse.indicesComponentType());
    }

    /**
     * Checks that sparse indices are strictly increasing and inside the accessor.
     *
     * @throws GeometryDataException if they are not.
     * @throws IOException           if the file access fails.
     */
    private void checkSparseIndices() throws GeometryDataException, IOException {
        var previous = -1L;
        for (var k = 0L; k < sparse.count(); k++) {
            final var index = readSparseIndex(k);
            if (index <= previous || index >= count) {
                throw new GeometryDataException("Sparse indices must be strictly increasing and below the count: "
                        + index);
            }
            previous = index;
        }
    }

    /**
     * Validates a region of a buffer and gives its position in the file access.
     *
     * @param view          region.
     * @param n             number of elements.
     * @param elementBytes  size of an element.
     * @param step          distance between elements.
     * @param alignment     required alignment of the start.
     * @param name          name for messages.
     * @return position of the first element in the file access.
     * @throws GeometryDataException if it does not fit or is not aligned.
     */
    private static long checkRegion(final View view, final long n, final int elementBytes, final long step,
                                    final int alignment, final String name) throws GeometryDataException {
        if (view.bufferStart() < 0 || view.bufferLength() < 0 || view.viewOffset() < 0 || view.viewLength() < 0
                || view.byteOffset() < 0) {
            throw new GeometryDataException(name + " has a negative offset or length");
        }
        try {
            final var viewEnd = Math.addExact(view.viewOffset(), view.viewLength());
            if (viewEnd > view.bufferLength()) {
                throw new GeometryDataException(name + ": buffer view out of the buffer");
            }
            final var relative = Math.addExact(view.viewOffset(), view.byteOffset());
            if (relative % alignment != 0) {
                throw new GeometryDataException(name + ": offset is not aligned to " + alignment + " bytes");
            }
            if (n > 0) {
                final var used = Math.addExact(Math.addExact(view.byteOffset(),
                        Math.multiplyExact(n - 1, step)), elementBytes);
                if (used > view.viewLength()) {
                    throw new GeometryDataException(name + ": data out of the buffer view");
                }
            }
            return Math.addExact(view.bufferStart(), relative);
        } catch (final ArithmeticException e) {
            throw new GeometryDataException(name + ": offsets or count overflow", e);
        }
    }

    /**
     * Gets the number of bytes of a component type allowed in accessors.
     *
     * @param type component type.
     * @return size in bytes.
     * @throws GeometryDataException if the type is not allowed.
     */
    private static int componentSize(final int type) throws GeometryDataException {
        return switch (type) {
            case GLTFFormat.COMPONENT_TYPE_BYTE, GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE -> 1;
            case GLTFFormat.COMPONENT_TYPE_SHORT, GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT -> 2;
            case GLTFFormat.COMPONENT_TYPE_UNSIGNED_INT, GLTFFormat.COMPONENT_TYPE_FLOAT -> INT_SIZE;
            default -> throw new GeometryDataException("Unsupported component type: " + type);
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
     * Decodes an integer component, little-endian.
     *
     * @param bytes  block that has the component.
     * @param offset offset of the component in the block.
     * @param type   integer component type.
     * @return value as a {@code long}.
     */
    private static long integerAt(final ByteBuffer bytes, final int offset, final int type) {
        return switch (type) {
            case GLTFFormat.COMPONENT_TYPE_BYTE -> bytes.get(offset);
            case GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE -> bytes.get(offset) & BYTE_MASK;
            case GLTFFormat.COMPONENT_TYPE_SHORT -> bytes.getShort(offset);
            case GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT -> bytes.getShort(offset) & SHORT_MASK;
            default -> bytes.getInt(offset) & INT_MASK;
        };
    }

    /**
     * Description of where data is stored: a buffer inside the file access, a range of it (the buffer view) and an
     * offset of the accessor inside the view. All offsets are in bytes.
     *
     * @param bufferStart  position in the file access to the first byte of the buffer.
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

    /**
     * Block of the file that has been read into memory.
     */
    private final class Window {

        /**
         * Position of the file where the data ends, which is never exceeded.
         */
        private final long limit;

        /**
         * Bytes of the block, or {@code null} until the first one is read.
         */
        private ByteBuffer bytes;

        /**
         * The same bytes as {@code float} values.
         */
        private FloatBuffer floats;

        /**
         * Position in the file of the first byte of the block.
         */
        private long start;

        /**
         * Number of bytes of the block.
         */
        private int length;

        /**
         * Constructor.
         *
         * @param limit position of the file where the data ends.
         */
        Window(final long limit) {
            this.limit = limit;
        }

        /**
         * Makes some bytes of the file available, reading the block that starts at them if needed.
         *
         * @param position position of the first byte in the file.
         * @param size     number of bytes, at most {@link #BUFFER_SIZE}.
         * @return offset of the first byte in the block.
         * @throws GeometryDataException if the file ends before expected.
         * @throws IOException           if the file access fails.
         */
        int locate(final long position, final int size) throws GeometryDataException, IOException {
            if (position < start || position + size > start + length) {
                fill(position);
            }
            return (int) (position - start);
        }

        /**
         * Reads the block that starts at a position.
         *
         * @param position position of the file.
         * @throws GeometryDataException if the file ends before expected.
         * @throws IOException           if the file access fails.
         */
        private void fill(final long position) throws GeometryDataException, IOException {
            final var size = (int) Math.min(BUFFER_SIZE, limit - position);
            if (bytes == null || bytes.capacity() < size) {
                bytes = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
                floats = bytes.asFloatBuffer();
            }
            length = 0;
            fileAccess.seek(position);
            while (length < size) {
                final var n = fileAccess.read(bytes.array(), length, size - length);
                if (n <= 0) {
                    throw new GeometryDataException("Unexpected end of the data of an accessor");
                }
                length += n;
            }
            start = position;
        }
    }
}
