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
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Gives the subset of each face of a mesh, from the face indices of its {@code GeomSubset} prims, when the faces are
 * visited in ascending order. A face in several subsets gets the first one of the list, and a face in none gets
 * {@link #NONE}. Indices that are negative or that are never asked for are ignored.
 * <p>
 * The indices are staged, and there can be as many as faces, so they are never held in the heap. Each ascending subset
 * is read through a small window. The others are first sorted in blocks of limited size, which are written to a
 * temporary {@link ChunkStaging} and read through windows of their own. A {@link USDAIndexMerge} merges all the
 * windows, so the time to visit all the faces is {@code O(faces * log(windows))}, and the windows share a total size,
 * so that memory does not depend on the number of faces.
 * <p>
 * The {@code int} values are read with {@link ChunkStaging#readInts(long, int, int)}, so the file access of the source
 * staging must be open ({@link ChunkStaging#openFileAccess()}) while an instance is built and used. The source is not
 * closed. Instances own the temporary file of the sorted blocks, which is deleted by {@link #close()}. They are not
 * thread safe.
 */
final class USDAFaceSubsets implements AutoCloseable {

    /**
     * Subset of a face that is in none.
     */
    static final int NONE = -1;

    /**
     * Number of indices of each block that is sorted in the heap.
     */
    private static final int BLOCK_SIZE = 1048576;

    /**
     * Number of indices that all the windows hold together, unless there are so many that each one has the smallest
     * size.
     */
    private static final int TOTAL_WINDOW_SIZE = 262144;

    /**
     * Merge of the runs of indices, each one tagged with the position of its subset.
     */
    private final USDAIndexMerge merge = new USDAIndexMerge();

    /**
     * Temporary file with the sorted blocks. It is only created if a subset is not ascending.
     */
    private final ChunkStaging sorted = new ChunkStaging();

    /**
     * Constructor.
     *
     * @param source  staging that holds the face indices, with its file access open.
     * @param subsets face indices of each subset, in the order of the layer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a staging ends before the indices.
     */
    USDAFaceSubsets(final ChunkStaging source, final List<Subset> subsets) throws IOException, GeometryDataException {
        this(source, subsets, BLOCK_SIZE, TOTAL_WINDOW_SIZE);
    }

    /**
     * Constructor with the sizes of the blocks and windows.
     *
     * @param source          staging that holds the face indices, with its file access open.
     * @param subsets         face indices of each subset, in the order of the layer.
     * @param blockSize       number of indices of each block that is sorted in the heap, 1 or more.
     * @param totalWindowSize number of indices that the windows share.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a staging ends before the indices.
     */
    USDAFaceSubsets(final ChunkStaging source, final List<Subset> subsets, final int blockSize,
                    final int totalWindowSize) throws IOException, GeometryDataException {
        var success = false;
        try {
            var writing = false;
            for (var i = 0; i < subsets.size(); i++) {
                final var subset = subsets.get(i);
                if (subset.count() == 0) {
                    continue;
                }
                if (subset.ascending()) {
                    merge.add(source, subset.offset(), subset.count(), i);
                } else {
                    if (!writing) {
                        sorted.begin();
                        writing = true;
                    }
                    sortInBlocks(source, subset, i, blockSize);
                }
            }
            if (writing) {
                sorted.end();
                sorted.openFileAccess();
            }
            merge.start(totalWindowSize);
            success = true;
        } finally {
            if (!success) {
                sorted.close();
            }
        }
    }

    /**
     * Deletes the temporary file of the sorted blocks. Every face is in no subset afterwards. It can be called any
     * number of times.
     */
    @Override
    public void close() {
        merge.clear();
        sorted.close();
    }

    /**
     * Gets the subset of a face. Faces must be asked for in ascending order, although some can be skipped and the same
     * one can be asked for again.
     *
     * @param face number of the face, not lower than the one of the previous call.
     * @return position in the list of subsets of the first one that contains the face, or {@link #NONE}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a staging ends before the indices.
     */
    int subsetOf(final long face) throws IOException, GeometryDataException {
        while (merge.hasValue() && merge.value() < face) {
            merge.advance();
        }
        return merge.hasValue() && merge.value() == face ? merge.tag() : NONE;
    }

    /**
     * Gets the temporary file of the sorted blocks.
     *
     * @return path of the file, or null if every subset is ascending or it has been deleted.
     */
    Path getTemporaryFile() {
        return sorted.getPath();
    }

    /**
     * Sorts the indices of a subset in blocks, writes them to the temporary file and adds a run for each block.
     *
     * @param source    staging that holds the face indices.
     * @param subset    indices of the subset.
     * @param index     position of the subset in the list.
     * @param blockSize number of indices of each block.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the source ends before the indices.
     */
    private void sortInBlocks(final ChunkStaging source, final Subset subset, final int index, final int blockSize)
            throws IOException, GeometryDataException {
        var done = 0L;
        while (done < subset.count()) {
            final var n = (int) Math.min(blockSize, subset.count() - done);
            final var block = source.readInts(subset.offset() + done * Integer.BYTES, Integer.BYTES, n);
            Arrays.sort(block);
            final var offset = sorted.position();
            for (final var value : block) {
                sorted.putInt(value);
            }
            merge.add(sorted, offset, n, index);
            done += n;
        }
    }

    /**
     * Face indices of a subset.
     *
     * @param offset    position in bytes of the first index in the source staging.
     * @param count     number of indices.
     * @param ascending true if no index is lower than the one before it.
     */
    record Subset(long offset, long count, boolean ascending) {
    }
}
