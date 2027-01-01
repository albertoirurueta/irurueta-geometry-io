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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.StagedGather;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import java.io.IOException;
import java.util.Arrays;

/**
 * Stages a {@code BlendShape} prim as one delta of position, and optionally of normal, for each point of a mesh.
 * <p>
 * Without {@code pointIndices} the offsets are already in the order of the points. With them, the points that they do
 * not name get a delta of 0, and a point that is named several times gets its last offset. Indices that are not
 * ascending are sorted in blocks of limited size, which are written to a temporary {@link ChunkStaging} and merged by a
 * {@link USDAIndexMerge}. The offsets are then gathered for one block of points at a time, so memory does not depend
 * on the number of points or of offsets.
 */
final class USDABlendShape {

    /**
     * Number of values of an offset.
     */
    private static final int XYZ = 3;

    /**
     * Start of the messages that give a count.
     */
    private static final String THERE_ARE = "There are ";

    /**
     * End of the messages that give a number of offsets.
     */
    private static final String OFFSETS = " offsets";

    /**
     * Number of indices of each block that is read or sorted, and of points of each block that is written.
     */
    private static final int BLOCK_SIZE = 65_536;

    /**
     * Number of indices that all the windows of the merge hold together.
     */
    private static final int TOTAL_WINDOW_SIZE = 262_144;

    /**
     * Constructor.
     * Prevents instantiation.
     */
    private USDABlendShape() {
    }

    /**
     * Stages the deltas of a shape.
     * <p>
     * The file access of the source staging is opened and closed by this method. Only the files of the result remain,
     * and none if this method fails.
     *
     * @param path   path of the prim of the shape, for the messages of the errors.
     * @param source staging that holds the arrays of the shape, whose writing has ended.
     * @param shape  arrays of the shape.
     * @param points number of points of the mesh.
     * @return the deltas, which the caller must close.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the lengths of the arrays do not match, a point index is out of range, or the
     *                               points cannot be numbered with an {@code int}.
     */
    static Result stage(final String path, final ChunkStaging source, final Shape shape, final long points)
            throws IOException, GeometryDataException {
        return stage(path, source, shape, points, BLOCK_SIZE, TOTAL_WINDOW_SIZE);
    }

    /**
     * Stages the deltas of a shape with blocks and windows of given sizes.
     *
     * @param path            path of the prim of the shape.
     * @param source          staging that holds the arrays of the shape.
     * @param shape           arrays of the shape.
     * @param points          number of points of the mesh.
     * @param blockSize       number of indices or points of each block, 1 or more.
     * @param totalWindowSize number of indices that the windows of the merge share.
     * @return the deltas, which the caller must close.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the arrays are not valid.
     */
    static Result stage(final String path, final ChunkStaging source, final Shape shape, final long points,
                        final int blockSize, final int totalWindowSize) throws IOException, GeometryDataException {
        try {
            check(shape, points);
            final var positions = new ChunkStaging();
            final var normals = shape.normalOffsets() != null ? new ChunkStaging() : null;
            var success = false;
            try (var sorted = new Sorted()) {
                source.openFileAccess();
                USDAIndexMerge merge = null;
                if (shape.pointIndices() != null) {
                    merge = merge(source, shape.pointIndices(), points, sorted.staging, blockSize);
                    merge.start(totalWindowSize);
                }
                write(source, shape, merge, points, blockSize, positions, normals);
                success = true;
                return new Result(array(positions, points), normals != null ? array(normals, points) : null);
            } finally {
                source.closeFileAccess();
                if (!success) {
                    positions.close();
                    if (normals != null) {
                        normals.close();
                    }
                }
            }
        } catch (final GeometryDataException e) {
            throw new GeometryDataException("Prim " + path + ": " + e.getMessage(), e);
        }
    }

    /**
     * Checks the lengths of the arrays of a shape.
     *
     * @param shape  arrays of the shape.
     * @param points number of points of the mesh.
     * @throws GeometryDataException if they do not match.
     */
    private static void check(final Shape shape, final long points) throws GeometryDataException {
        if (points > Integer.MAX_VALUE) {
            throw new GeometryDataException(THERE_ARE + points + " points, which cannot be numbered");
        }
        final var count = shape.offsets().count();
        if (count % XYZ != 0) {
            throw new GeometryDataException("The offsets do not have 3 values each");
        }
        if (shape.normalOffsets() != null && shape.normalOffsets().count() != count) {
            throw new GeometryDataException(THERE_ARE + shape.normalOffsets().count() / XYZ
                    + " normal offsets and " + count / XYZ + OFFSETS);
        }
        final var indices = shape.pointIndices();
        if (indices == null) {
            if (count / XYZ != points) {
                throw new GeometryDataException(THERE_ARE + count / XYZ + OFFSETS + " and " + points + " points");
            }
        } else if (indices.count() != count / XYZ) {
            throw new GeometryDataException(THERE_ARE + indices.count() + " point indices and " + count / XYZ
                    + OFFSETS);
        } else if (indices.count() > Integer.MAX_VALUE) {
            throw new GeometryDataException("There are too many point indices: " + indices.count());
        }
    }

    /**
     * Prepares the merge that visits the point indices in ascending order, with the position of each one in the array as
     * its payload.
     *
     * @param source    staging that holds the indices, with its file access open.
     * @param indices   point indices.
     * @param points    number of points of the mesh.
     * @param sorted    receives the sorted blocks, if the indices are not ascending.
     * @param blockSize number of indices of each block.
     * @return the merge, which has not been started.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the indices cannot be read or one is out of range.
     */
    private static USDAIndexMerge merge(final ChunkStaging source, final USDAModel.StagedArray indices,
                                        final long points, final ChunkStaging sorted, final int blockSize)
            throws IOException, GeometryDataException {
        final var result = new USDAIndexMerge();
        final var count = indices.count();
        var ascending = true;
        var previous = 0;
        for (var done = 0L; done < count; done += blockSize) {
            final var block = read(source, indices, done, blockSize);
            for (final var index : block) {
                if (index < 0 || index >= points) {
                    throw new GeometryDataException("Point index out of range: " + index);
                }
                ascending &= index >= previous;
                previous = index;
            }
        }
        if (ascending) {
            result.add(source, indices.offset(), count, 0);
            return result;
        }

        sorted.begin();
        var run = 0;
        for (var done = 0L; done < count; done += blockSize) {
            final var block = read(source, indices, done, blockSize);
            // the position in the low bits keeps the order of the repeated points
            final var keys = new long[block.length];
            for (var i = 0; i < block.length; i++) {
                keys[i] = ((long) block[i] << Integer.SIZE) | (done + i);
            }
            Arrays.sort(keys);
            final var offset = sorted.position();
            for (final var key : keys) {
                sorted.putInt((int) (key >>> Integer.SIZE));
                sorted.putInt((int) key);
            }
            result.addPairs(sorted, offset, keys.length, run++);
        }
        sorted.end();
        sorted.openFileAccess();
        return result;
    }

    /**
     * Reads a block of point indices.
     *
     * @param source    staging that holds the indices.
     * @param indices   point indices.
     * @param done      number of indices before the block.
     * @param blockSize largest number of indices of the block.
     * @return the indices of the block.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging ends before the indices.
     */
    private static int[] read(final ChunkStaging source, final USDAModel.StagedArray indices, final long done,
                              final int blockSize) throws IOException, GeometryDataException {
        return source.readInts(indices.offset() + done * Integer.BYTES, Integer.BYTES,
                (int) Math.min(blockSize, indices.count() - done));
    }

    /**
     * Writes the deltas of every point.
     *
     * @param source    staging that holds the arrays of the shape.
     * @param shape     arrays of the shape.
     * @param merge     merge of the point indices, or null if the shape has none.
     * @param points    number of points of the mesh.
     * @param blockSize number of points of each block.
     * @param positions receives the deltas of the positions.
     * @param normals   receives the deltas of the normals, or null.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the arrays cannot be read.
     */
    private static void write(final ChunkStaging source, final Shape shape, final USDAIndexMerge merge,
                              final long points, final int blockSize, final ChunkStaging positions,
                              final ChunkStaging normals) throws IOException, GeometryDataException {
        positions.begin();
        if (normals != null) {
            normals.begin();
        }
        for (var done = 0L; done < points; done += blockSize) {
            // position of the offset of each point of the block, or -1 if it has none
            final var elements = new int[(int) Math.min(blockSize, points - done)];
            for (var i = 0; i < elements.length; i++) {
                final var point = (int) (done + i);
                if (merge == null) {
                    elements[i] = point;
                    continue;
                }
                elements[i] = -1;
                while (merge.hasValue() && merge.value() == point) {
                    elements[i] = merge.payload();
                    merge.advance();
                }
            }
            write(source, shape.offsets(), elements, positions);
            if (normals != null) {
                write(source, shape.normalOffsets(), elements, normals);
            }
        }
        positions.end();
        if (normals != null) {
            normals.end();
        }
    }

    /**
     * Writes the deltas of a block of points.
     *
     * @param source   staging that holds the offsets.
     * @param offsets  offsets.
     * @param elements position of the offset of each point, or -1.
     * @param target   receives the deltas.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the offsets cannot be read.
     */
    private static void write(final ChunkStaging source, final USDAModel.StagedArray offsets, final int[] elements,
                              final ChunkStaging target) throws IOException, GeometryDataException {
        final var values = new float[elements.length * XYZ];
        StagedGather.gather(offsets.offset(), elements, elements.length, XYZ * Float.BYTES, XYZ, source::readFloats,
                values);
        for (final var value : values) {
            target.putFloat(value);
        }
    }

    /**
     * Describes the staged deltas as an array of a mesh indexed by position.
     *
     * @param staging staging with the deltas.
     * @param points  number of points.
     * @return the array.
     */
    private static StagedMesh.StagedArray array(final ChunkStaging staging, final long points) {
        return new StagedMesh.StagedArray(StagedMesh.ArrayKind.POSITIONS, null, staging, 0L, points, XYZ,
                StagedMesh.BY_VERTEX);
    }

    /**
     * Arrays of a {@code BlendShape} prim, as they are staged: floats for the offsets and integers for the indices.
     *
     * @param offsets       {@code offsets}.
     * @param normalOffsets {@code normalOffsets}, or null.
     * @param pointIndices  {@code pointIndices}, or null if there is one offset for each point.
     */
    record Shape(USDAModel.StagedArray offsets, USDAModel.StagedArray normalOffsets,
                 USDAModel.StagedArray pointIndices) {
    }

    /**
     * Staged deltas of a shape, one for each point. Closing it deletes their temporary files.
     *
     * @param positions deltas of the positions.
     * @param normals   deltas of the normals, or null.
     */
    record Result(StagedMesh.StagedArray positions, StagedMesh.StagedArray normals) implements AutoCloseable {

        @Override
        public void close() {
            positions.staging().close();
            if (normals != null) {
                normals.staging().close();
            }
        }
    }

    /**
     * Temporary file of the sorted blocks, deleted when the shape has been staged.
     */
    private static final class Sorted implements AutoCloseable {

        /**
         * Staging of the file, which is only created if it is written.
         */
        private final ChunkStaging staging = new ChunkStaging();

        @Override
        public void close() {
            staging.close();
        }
    }
}
