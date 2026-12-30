/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.internal.core.IndexedChunkBuilder;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.StagedScene;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

/**
 * Base of the readers whose files are not in a convenient order (the coordinates can come after the faces that use
 * them, and faces can have any number of corners). In {@link #read()} the subclass reads the whole file into a
 * {@link StagedScene}, whose data is in temporary files, and the iterator then builds the chunks of each instance of a
 * mesh with an {@link IndexedChunkBuilder}, applying the transform of the instance, so chunks have no transform. The
 * exception are the instances that belong to a node of a {@link Scene}: their chunks refer to the node, and keep its
 * global rest matrix as transform.
 * <p>
 * The chunks of an instance with a deformation have its skin, joint influences and morph targets, and its transform is
 * also applied to the deltas of the targets.
 * <p>
 * Memory does not depend on the size of the file. Temporary files are deleted when the iterator finishes or fails,
 * and by {@link #close()} and when reading is abandoned.
 * <p>
 * Progress is notified with the bytes read while staging (half of the progress) and with the primitives returned over
 * the total (the other half), and never goes back.
 */
abstract class AbstractStagedReader extends GeometryReader {

    /**
     * Progress that is reached when the file has been read and staged.
     */
    static final float STAGING_PROGRESS = 0.5f;

    /**
     * Minimum change of progress that is notified while reading.
     */
    private static final float PROGRESS_STEP = 0.005f;

    /**
     * Number of components of a vector.
     */
    private static final int XYZ = 3;

    /**
     * Number of rows of a matrix of a transformation.
     */
    private static final int MATRIX_ROWS = 4;

    /**
     * Last progress notified while reading. Progress never goes back.
     */
    private float lastProgress;

    /**
     * Scene that is being returned, or null if no reading has started or it has finished.
     */
    private StagedScene scene;

    /**
     * Materials with a texture declared by file name in the last file that has been staged.
     */
    private List<Material> textureMaterials = List.of();

    /**
     * Constructor.
     */
    protected AbstractStagedReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException if an I/O error occurs.
     */
    protected AbstractStagedReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of reading progress.
     */
    protected AbstractStagedReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to be notified of reading progress.
     * @throws IOException if an I/O error occurs.
     */
    protected AbstractStagedReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Indicates whether this reader is ready to read a file.
     *
     * @return true if a file has been set.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Reads the file: stages it, and returns an iterator over its chunks.
     *
     * @return iterator over the chunks.
     * @throws LockedException       if this reader is locked.
     * @throws NotReadyException     if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is corrupted or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();
        lastProgress = 0.0f;

        // do not leave this reader locked if file cannot be read
        final var iterator = readReleasingLockOnFailure(this::startReading);
        if (!iterator.hasNext()) {
            // a file without geometry ends at once
            iterator.finish();
        }
        return iterator;
    }

    /**
     * Deletes the temporary files and closes the file.
     *
     * @throws IOException if the file cannot be closed.
     */
    @Override
    public void close() throws IOException {
        releaseResources();
        super.close();
    }

    /**
     * Indicates whether there are temporary files that have not been deleted.
     *
     * @return true if a staged scene is held.
     */
    boolean hasTemporaryFiles() {
        return scene != null;
    }

    /**
     * Gets the materials of the last file that have a texture declared by file name.
     *
     * @return materials.
     */
    @Override
    List<Material> getTextureMaterials() {
        return textureMaterials;
    }

    /**
     * Abandons the reading process and deletes the temporary files.
     */
    @Override
    void abandonReading() {
        releaseResources();
        super.abandonReading();
    }

    /**
     * Reads the file and stages its meshes. Called while this reader is locked.
     *
     * @param progress object to notify the progress of reading.
     * @return scene with the staged meshes. This class deletes its temporary files.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is corrupted or cannot be interpreted.
     */
    abstract StagedScene stage(Progress progress) throws IOException, GeometryDataException;

    /**
     * Gets the maximum number of joints of a chunk of a skinned instance. Subclasses that stage skins and let the number
     * be limited override it.
     *
     * @return maximum number of joints, {@link AnimatableReader#UNLIMITED_JOINTS} by default.
     */
    int getMaxJointsOfStagedChunk() {
        return AnimatableReader.UNLIMITED_JOINTS;
    }

    /**
     * Starts the reading process.
     *
     * @return iterator over the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file cannot be read.
     */
    private StagedIterator startReading() throws IOException, GeometryDataException {
        releaseResources();
        textureMaterials = List.of();
        try {
            scene = stage(new Progress());
            textureMaterials = List.copyOf(scene.getTextureMaterials());
            notifyProgress(STAGING_PROGRESS);
            return new StagedIterator(createRestartingIteratorListener());
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            releaseResources();
            throw e;
        }
    }

    /**
     * Deletes the temporary files.
     */
    private void releaseResources() {
        if (scene != null) {
            scene.close();
            scene = null;
        }
    }

    /**
     * Notifies a progress that is never lower than the previous one.
     *
     * @param progress progress between 0 and 1.
     */
    private void notifyProgress(final float progress) {
        lastProgress = Math.max(lastProgress, progress);
        if (listener != null) {
            listener.onReadProgressChange(this, lastProgress);
        }
    }

    /**
     * Notifies the progress of reading the file, which is the first half of the total progress.
     */
    final class Progress {

        /**
         * Constructor.
         */
        private Progress() {
        }

        /**
         * Notifies the fraction of the file that has been read.
         *
         * @param fraction fraction between 0 and 1. Values out of range are clamped.
         */
        void report(final double fraction) {
            final var progress = (float) (STAGING_PROGRESS * Math.min(1.0, Math.max(0.0, fraction)));
            if (progress - lastProgress >= PROGRESS_STEP) {
                notifyProgress(progress);
            }
        }

        /**
         * Wraps a stream so that the bytes that are read are notified as progress.
         *
         * @param in    stream to be read.
         * @param total expected total number of bytes, or 0 if it is not known (no progress is notified).
         * @return stream that notifies the progress.
         */
        InputStream wrap(final InputStream in, final long total) {
            return new FilterInputStream(in) {

                /**
                 * Number of bytes read.
                 */
                private long count;

                @Override
                public int read() throws IOException {
                    final var result = super.read();
                    if (result >= 0) {
                        advance(1);
                    }
                    return result;
                }

                @Override
                public int read(final byte[] b, final int off, final int len) throws IOException {
                    final var result = super.read(b, off, len);
                    if (result > 0) {
                        advance(result);
                    }
                    return result;
                }

                /**
                 * Adds bytes to the count and notifies the progress.
                 *
                 * @param bytes number of bytes read.
                 */
                private void advance(final int bytes) {
                    count += bytes;
                    if (total > 0) {
                        report(count / (double) total);
                    }
                }
            };
        }
    }

    /**
     * Iterator over the chunks of the instances of the staged scene.
     */
    private final class StagedIterator implements DataChunkIterator {

        /**
         * Listener to be notified when the iterator finishes.
         */
        private final DataChunkIteratorListener iteratorListener;

        /**
         * Total number of primitives, to compute the progress.
         */
        private final double totalUnits;

        /**
         * Global rest matrices of the nodes of the scene, 16 values in column-major order for each node, or null if
         * the hierarchy is not kept.
         */
        private final double[] globalMatrices;

        /**
         * Index of the instance being returned.
         */
        private int index;

        /**
         * Builder of the chunks of the current instance, or null.
         */
        private IndexedChunkBuilder<?> builder;

        /**
         * Primitives of the instances that have been completed.
         */
        private double completedUnits;

        /**
         * Global rest transform of the node of the current instance, or null if it is the identity or there is no
         * node.
         */
        private ProjectiveTransformation3D nodeTransform;

        /**
         * Constructor.
         *
         * @param iteratorListener listener to be notified when the iterator finishes.
         */
        StagedIterator(final DataChunkIteratorListener iteratorListener) {
            this.iteratorListener = iteratorListener;
            var units = 0.0;
            for (final var instance : scene.getInstances()) {
                units += unitsOf(instance.mesh());
            }
            totalUnits = units;
            globalMatrices = scene.getScene() != null ? globalMatricesOf(scene.getScene()) : null;
            skipEmpty();
        }

        /**
         * Indicates whether there are more chunks.
         *
         * @return true if there are more chunks.
         */
        @Override
        public boolean hasNext() {
            return scene != null && index < scene.getInstances().size();
        }

        /**
         * Gets the next chunk.
         *
         * @return chunk.
         * @throws NotAvailableException if there are no more chunks.
         * @throws GeometryDataException if the staged data cannot be read.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (!hasNext()) {
                throw new NotAvailableException();
            }

            // do not leave reader locked if file cannot be read
            final var chunk = readChunkReleasingLockOnFailure(this::readNextChunk);
            if (!hasNext()) {
                finish();
            }
            return chunk;
        }

        /**
         * Releases the temporary files, notifies the end and unlocks the reader.
         */
        void finish() {
            releaseResources();
            notifyProgress(1.0f);
            iteratorListener.onIteratorFinished(this);
        }

        /**
         * Reads the next chunk.
         *
         * @return chunk.
         * @throws GeometryDataException if the data cannot be read.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            try {
                final var instance = scene.getInstances().get(index);
                return nextChunkOf(instance);
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                index = scene.getInstances().size();
                releaseResources();
                throw e;
            }
        }

        /**
         * Reads the next chunk of an instance.
         *
         * @param instance instance.
         * @param <K>      type of the keys of the groups of its mesh.
         * @return chunk with the transform of the instance applied and, if the instance has a node, referring to it and
         * having its global rest matrix as transform.
         * @throws GeometryDataException if the data cannot be read.
         * @throws IOException           if an I/O error occurs.
         */
        private <K> DataChunk nextChunkOf(final StagedScene.Instance<K> instance)
                throws GeometryDataException, IOException {
            if (builder == null) {
                builder = new IndexedChunkBuilder<>(instance.mesh(), instance.materials(),
                        getEffectiveMaxVerticesInChunk(), instance.deformation(), getMaxJointsOfStagedChunk());
                nodeTransform = instance.node() >= 0 ? globalTransformOf(instance.node()) : null;
            }
            final var current = builder;
            final var chunk = current.next();
            if (instance.name() != null) {
                chunk.setName(instance.name());
            }
            if (instance.transform() != null) {
                final var transform = GLTFScene.transformOf(instance.transform());
                if (transform != null) {
                    chunk.setTransform(transform);
                    if (instance.deformation() == null) {
                        chunk.applyTransform();
                    } else {
                        applyTransformKeepingDeformation(chunk, instance.transform());
                    }
                }
            }
            if (instance.node() >= 0) {
                // applying a transform removes the node, so it is set afterwards
                chunk.setNode(scene.getScene().getNode(instance.node()));
                chunk.setTransform(nodeTransform);
            }
            if (current.hasNext()) {
                notifyReturned(completedUnits + current.getReturnedPrimitives());
            } else {
                completedUnits += current.getTotalPrimitives();
                builder = null;
                index++;
                skipEmpty();
                notifyReturned(completedUnits);
            }
            return chunk;
        }

        /**
         * Applies the transform of a deformed chunk, which would remove its skin, joints and targets, and sets them
         * again. The deltas of the targets are vectors, so only the linear part of the transform applies to them.
         *
         * @param chunk  chunk whose transform is set.
         * @param matrix the same transform, 16 values in column-major order.
         */
        private static void applyTransformKeepingDeformation(final DataChunk chunk, final double[] matrix) {
            final var skin = chunk.getSkin();
            final var joints = chunk.getJointIndicesData();
            final var weights = chunk.getJointWeightsData();
            final var palette = chunk.getJointPalette();
            final var targets = chunk.getMorphTargets();
            chunk.applyTransform();
            chunk.setSkin(skin);
            chunk.setJointIndicesData(joints);
            chunk.setJointWeightsData(weights);
            chunk.setJointPalette(palette);
            for (final var target : targets) {
                transformVectors(target.getPositionDeltas(), matrix);
            }
            chunk.setMorphTargets(targets);
        }

        /**
         * Multiplies vectors by the linear part of an affine matrix.
         *
         * @param vectors 3 values for each vector, which are replaced.
         * @param matrix  16 values in column-major order.
         */
        private static void transformVectors(final float[] vectors, final double[] matrix) {
            // homogeneous scale of the matrix, which is 1 for the usual affine ones
            final var w = matrix[Transform4x4.MATRIX_LENGTH - 1];
            final var source = new double[XYZ];
            for (var i = 0; i < vectors.length; i += XYZ) {
                for (var k = 0; k < XYZ; k++) {
                    source[k] = vectors[i + k];
                }
                for (var row = 0; row < XYZ; row++) {
                    var value = 0.0;
                    for (var column = 0; column < XYZ; column++) {
                        value += matrix[column * MATRIX_ROWS + row] * source[column];
                    }
                    vectors[i + row] = (float) (value / w);
                }
            }
        }

        /**
         * Gets the global rest transform of a node.
         *
         * @param node index of the node.
         * @return transform, or null if it is the identity.
         * @throws GeometryDataException if the matrix is not a transformation.
         */
        private ProjectiveTransformation3D globalTransformOf(final int node) throws GeometryDataException {
            final var offset = node * Transform4x4.MATRIX_LENGTH;
            return GLTFScene.transformOf(
                    Arrays.copyOfRange(globalMatrices, offset, offset + Transform4x4.MATRIX_LENGTH));
        }

        /**
         * Notifies the progress of the chunks that have been returned.
         *
         * @param units number of primitives returned.
         */
        private void notifyReturned(final double units) {
            if (totalUnits > 0.0) {
                notifyProgress((float) (STAGING_PROGRESS
                        + (1.0f - STAGING_PROGRESS) * Math.min(1.0, units / totalUnits)));
            }
        }

        /**
         * Skips the instances that have no primitives.
         */
        private void skipEmpty() {
            while (index < scene.getInstances().size() && unitsOf(scene.getInstances().get(index).mesh()) == 0.0) {
                index++;
            }
        }

        /**
         * Computes the global rest matrices of the nodes of a scene. Parents have lower indices than their children,
         * so a single pass is enough.
         *
         * @param nodes scene.
         * @return 16 values in column-major order for each node.
         */
        private static double[] globalMatricesOf(final Scene nodes) {
            final var count = nodes.getNodeCount();
            final var result = new double[count * Transform4x4.MATRIX_LENGTH];
            final var local = new double[Transform4x4.MATRIX_LENGTH];
            for (var i = 0; i < count; i++) {
                final var node = nodes.getNode(i);
                final var offset = i * Transform4x4.MATRIX_LENGTH;
                final var parent = node.getParent();
                if (parent == null) {
                    node.getLocalTransform().getMatrix(result, offset);
                } else {
                    node.getLocalTransform().getMatrix(local, 0);
                    Transform4x4.multiply(result, parent.getIndex() * Transform4x4.MATRIX_LENGTH, local, 0, result,
                            offset);
                }
            }
            return result;
        }

        /**
         * Counts the primitives of a mesh.
         *
         * @param mesh mesh.
         * @return number of primitives.
         */
        private static double unitsOf(final StagedMesh<?> mesh) {
            var units = 0.0;
            for (final var group : mesh.getGroups()) {
                for (final var count : group.counts()) {
                    units += count;
                }
            }
            return units;
        }
    }
}
