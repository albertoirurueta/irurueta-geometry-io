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

import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ImageSize;
import com.irurueta.geometry.io.internal.core.TextureOutput;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import com.irurueta.geometry.io.internal.usd.USDAModel;
import com.irurueta.geometry.io.internal.usd.USDASceneReader;
import com.irurueta.geometry.io.internal.usd.USDFormat;
import com.irurueta.geometry.io.internal.usd.USDZPackage;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Loads a USD layer written as text (USDA), plain or as the root layer of a USDZ package, with the subset that
 * {@link USDZWriter} produces: {@code Mesh}, {@code Points} and linear {@code BasisCurves} prims inside
 * {@code Xform} and {@code Scope} prims, and the materials that they are bound to ({@code UsdPreviewSurface}
 * networks). USDC layers (the binary crate encoding), references, variants, time samples, animation and skinning are
 * not supported and fail with a {@link GeometryDataException} that says what is not.
 * <p>
 * The layer is parsed when {@link #read()} is called and the data that grows with the geometry (positions, normals,
 * texture coordinates, colors, other primvars and indices) is staged in a temporary file, because it can be written
 * in any order and faces can refer to any vertex. Each call to {@link DataChunkIterator#next()} returns a chunk
 * of a prim, in the order of the layer, with the transforms of its ancestors applied to its data, so chunks have no
 * transform. Memory does not depend on the size of the file. Colors are linear floating point colors, with 4
 * components when the prim has {@code primvars:displayOpacity}.
 * <p>
 * Coordinates are returned as stored, whatever the unit of the layer, which is available in
 * {@link #getMetersPerUnit()} (and the up axis in {@link #getUpAxis()}) once the file has been loaded. Chunks have at
 * most {@link #getMaxVerticesInChunk()} vertices. The images used by the textures are delivered to the listener (when
 * it is a {@link USDZReaderListener}): from the package, or from files next to the layer without leaving its folder.
 * Progress is notified with the bytes read (half of the progress) and the primitives returned over the total (the
 * other half), and never goes back.
 */
public class USDZReader extends GeometryReader {

    /**
     * Progress that is reached when the file has been read and staged.
     */
    private static final float STAGING_PROGRESS = 0.5f;

    /**
     * Minimum change of progress that is notified while reading.
     */
    private static final float PROGRESS_STEP = 0.005f;

    /**
     * Size of the blocks in which images are copied.
     */
    private static final int COPY_BLOCK_SIZE = 64 * 1024;

    /**
     * Last progress notified while loading. Progress never goes back.
     */
    private float lastProgress;

    /**
     * Package that is being loaded, or null if the file is a plain layer or no loading has started.
     */
    private USDZPackage usdzPackage;

    /**
     * Staged model, or null if no loading has started.
     */
    private USDAModel model;

    /**
     * Unit of the last file that has been read, or null if none has been read.
     */
    private Double metersPerUnit;

    /**
     * Up axis of the last file that has been read, or null if none has been read.
     */
    private USDUpAxis upAxis;

    /**
     * Name of the asset of the image that is being delivered to the listener, or null if it has none.
     */
    private String textureFileName;

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     */
    public USDZReader() {
        super();
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public USDZReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     *
     * @param listener listener to be notified of loading progress.
     */
    public USDZReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading progress.
     * @throws IOException if an I/O error occurs.
     */
    public USDZReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * If loader is ready to start loading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start loading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns the mesh format of this loader.
     *
     * @return {@link GeometryFormat#USDZ}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.USDZ;
    }

    /**
     * Determines if the file is a USD layer in text (USDA) that this loader can read: a file that starts with
     * {@code #usda}, or a USDZ package whose root layer does. A layer in the binary (USDC) encoding is not valid,
     * even though it is detected as this format. The layer is not parsed until {@link #read()}.
     *
     * @return true if file looks like a USDA file, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        final var magic = USDFormat.USDA_MAGIC.getBytes(StandardCharsets.US_ASCII);
        try {
            if (USDZPackage.isZip(file)) {
                try (var pkg = new USDZPackage(file); var in = pkg.openRoot()) {
                    return Arrays.equals(in.readNBytes(magic.length), magic);
                }
            }
            try (var in = new FileInputStream(file)) {
                return Arrays.equals(in.readNBytes(magic.length), magic);
            }
        } catch (final GeometryDataException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Gets the unit declared by the layer that has been loaded (centimeters, 0.01, when it declares none).
     * Coordinates are never scaled by this loader.
     *
     * @return meters for each unit, or null if no file has been loaded yet. It is kept after the loading ends.
     */
    public Double getMetersPerUnit() {
        return metersPerUnit;
    }

    /**
     * Gets the up axis declared by the layer that has been loaded ({@link USDUpAxis#Y} when it declares none).
     * Coordinates are never rotated by this loader.
     *
     * @return up axis, or null if no file has been loaded yet. It is kept after the loading ends.
     */
    public USDUpAxis getUpAxis() {
        return upAxis;
    }

    /**
     * Starts the loading process of provided file.
     * This method returns a DataChunkIterator to start the iterative process to
     * load a file in small chunks of data.
     *
     * @return a loader iterator to read the file in a step-by-step process.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted, is a USDC layer or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();
        lastProgress = 0.0f;

        // do not leave this loader locked if file cannot be loaded
        final var iterator = readReleasingLockOnFailure(this::startReading);
        if (!iterator.hasNext()) {
            // a file without geometry ends at once
            iterator.finish();
        }
        return iterator;
    }

    /**
     * Closes the file provided to this loader, and deletes the temporary files, if any.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        releaseResources();
        super.close();
    }

    /**
     * Gets the asset path of the image that is being delivered to the listener, which is the name of the textures that
     * use it, so that a writer can relate them.
     *
     * @return asset path, or null if no image is being delivered.
     */
    String getTextureFileName() {
        return textureFileName;
    }

    /**
     * Indicates whether the file being loaded is a package, whose images are inside it.
     *
     * @return true while a package is open.
     */
    boolean isPackaged() {
        return usdzPackage != null;
    }

    /**
     * Indicates whether the temporary files of the loading in progress exist.
     *
     * @return true if there are temporary files, which is false after the loading ends, fails, is abandoned or the
     * loader is closed.
     */
    boolean hasTemporaryFiles() {
        return model != null;
    }

    /**
     * Abandons the loading process, if any, deleting the temporary files.
     */
    @Override
    void abandonReading() {
        releaseResources();
        super.abandonReading();
    }

    /**
     * Reads the layer, stages the data, delivers the images and creates the iterator.
     *
     * @return iterator over the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    private USDZReaderIterator startReading() throws IOException, GeometryDataException {
        releaseResources();
        metersPerUnit = null;
        upAxis = null;
        try {
            final InputStream raw;
            final long size;
            if (USDZPackage.isZip(file)) {
                usdzPackage = new USDZPackage(file);
                raw = usdzPackage.openRoot();
                size = usdzPackage.getRootSize();
            } else {
                raw = Files.newInputStream(file.toPath());
                size = file.length();
            }
            try (var input = new CountingInputStream(raw, size)) {
                model = new USDASceneReader().read(input);
            }
            notifyProgress(STAGING_PROGRESS);
            deliverImages();
            final var iterator = new USDZReaderIterator(createRestartingIteratorListener());
            metersPerUnit = model.getMetersPerUnit();
            upAxis = model.getUpAxis();
            return iterator;
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            releaseResources();
            throw e;
        }
    }

    /**
     * Delivers to the listener the images used by the textures, each one once and in the order of the layer. An image
     * that is not in the package (or next to the layer) is not delivered. If the listener is not a
     * {@link USDZReaderListener}, images are not delivered.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image cannot be read or the listener rejects it.
     */
    private void deliverImages() throws IOException, GeometryDataException {
        if (!(listener instanceof final USDZReaderListener usdzListener)) {
            return;
        }
        try {
            final var images = model.getImages();
            for (var id = 0; id < images.size(); id++) {
                final var path = images.get(id);
                final var imageFile = usdzPackage == null ? TextureOutput.resolveInside(file, path) : null;
                if (usdzPackage != null ? usdzPackage.has(path) : imageFile != null) {
                    textureFileName = path;
                    deliverImage(usdzListener, path, imageFile, id);
                }
            }
        } finally {
            textureFileName = null;
        }
    }

    /**
     * Delivers an image.
     *
     * @param usdzListener listener.
     * @param path         asset path of the image.
     * @param imageFile    file of the image next to the layer, or null if it is inside the package.
     * @param textureId    identifier of the image.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image cannot be read or the listener rejects it.
     */
    private void deliverImage(final USDZReaderListener usdzListener, final String path, final File imageFile,
                              final int textureId) throws IOException, GeometryDataException {
        final int[] size;
        try (var input = new MemoryCacheImageInputStream(openImage(path, imageFile))) {
            size = ImageSize.read(input);
        }
        final var textureFile = usdzListener.onTextureReceived(this, textureId, size[0], size[1]);
        if (textureFile == null) {
            return;
        }
        try (var in = openImage(path, imageFile); var out = Files.newOutputStream(textureFile.toPath())) {
            final var block = new byte[COPY_BLOCK_SIZE];
            int read;
            while ((read = in.read(block)) > 0) {
                out.write(block, 0, read);
            }
        }
        if (!usdzListener.onTextureDataAvailable(this, textureFile, textureId, size[0], size[1])) {
            throw new GeometryDataException();
        }
    }

    /**
     * Opens an image.
     *
     * @param path      asset path of the image.
     * @param imageFile file of the image next to the layer, or null if it is inside the package.
     * @return stream with the bytes of the image.
     * @throws IOException if the image cannot be opened.
     */
    private InputStream openImage(final String path, final File imageFile) throws IOException {
        return imageFile != null ? Files.newInputStream(imageFile.toPath()) : usdzPackage.open(path);
    }

    /**
     * Releases the temporary files and the package that this loader has created, but not the one of the file.
     */
    private void releaseResources() {
        if (model != null) {
            model.close();
            model = null;
        }
        if (usdzPackage != null) {
            try {
                usdzPackage.close();
            } catch (final IOException ignored) {
                // best effort: nothing else can be done with the package
            }
            usdzPackage = null;
        }
    }

    /**
     * Notifies the listener of the progress of the loading, which never goes back.
     *
     * @param progress progress, between 0 and 1.
     */
    private void notifyProgress(final float progress) {
        lastProgress = Math.max(lastProgress, progress);
        if (listener != null) {
            listener.onReadProgressChange(this, lastProgress);
        }
    }

    /**
     * Converts the position of a staged array into the description that {@link ChunkSplitter} reads.
     *
     * @param array staged array, or null.
     * @return the array of the splitter, or null.
     */
    private static ChunkSplitter.StoredArray arrayOf(final USDAModel.StagedArray array) {
        if (array == null) {
            return null;
        }
        return new ChunkSplitter.StoredArray(array.offset(), Float.BYTES, array.components(),
                (int) Math.min(array.count(), Integer.MAX_VALUE), array.constant());
    }

    /**
     * Describes the arrays of a prim, as the splitter reads them from the staging.
     *
     * @param primitive prim.
     * @param material  material of the prim, or null.
     * @return description of the stored chunk.
     */
    private static ChunkSplitter.StoredChunk storedChunkOf(final USDAModel.Primitive primitive,
                                                           final Material material) {
        final var indices = primitive.indices();
        final var extras = new ArrayList<ChunkSplitter.StoredAttribute>();
        for (final var attribute : primitive.attributes()) {
            extras.add(new ChunkSplitter.StoredAttribute(attribute.name(), arrayOf(attribute.array())));
        }
        return new ChunkSplitter.StoredChunk(material, null, primitive.type(), primitive.vertexCount(),
                indices != null ? indices.count() : 0, ByteOrder.LITTLE_ENDIAN, arrayOf(primitive.points()),
                null, indices != null ? new ChunkSplitter.StoredArray(indices.offset(), Integer.BYTES, 1,
                (int) Math.min(indices.count(), Integer.MAX_VALUE)) : null,
                arrayOf(primitive.textureCoordinates()), arrayOf(primitive.normals()), primitive.name(), null,
                arrayOf(primitive.secondTextureCoordinates()), arrayOf(primitive.colors()), extras);
    }

    /**
     * Number of elements that a prim returns, which measures its share of the progress.
     *
     * @param primitive prim.
     * @return number of indices, or of vertices if it has none.
     */
    private static double unitsOf(final USDAModel.Primitive primitive) {
        return primitive.indices() != null ? primitive.indices().count() : primitive.vertexCount();
    }

    /**
     * Indicates whether a prim has something to return.
     *
     * @param primitive prim.
     * @return false if it has no vertices, or a mesh has no indices.
     */
    private static boolean hasData(final USDAModel.Primitive primitive) {
        if (primitive.vertexCount() == 0) {
            return false;
        }
        return primitive.indices() == null || primitive.indices().count() > 0;
    }

    /**
     * Stream that notifies the progress of reading the layer. The tokenizer of the layer reads blocks, so only the
     * reading of blocks is counted.
     */
    private final class CountingInputStream extends FilterInputStream {

        /**
         * Number of bytes of the layer, or a value that is not positive if it is not known.
         */
        private final long total;

        /**
         * Number of bytes that have been read.
         */
        private long count;

        /**
         * Constructor.
         *
         * @param in    stream to read.
         * @param total number of bytes of the layer.
         */
        CountingInputStream(final InputStream in, final long total) {
            super(in);
            this.total = total;
        }

        /**
         * Reads bytes.
         *
         * @param b   buffer.
         * @param off first position of the buffer to be written.
         * @param len maximum number of bytes.
         * @return number of bytes read, or -1 at the end.
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException {
            final var result = super.read(b, off, len);
            if (result > 0) {
                advance(result);
            }
            return result;
        }

        /**
         * Counts bytes and notifies the progress when it has changed enough.
         *
         * @param bytes number of bytes read.
         */
        private void advance(final int bytes) {
            count += bytes;
            if (total > 0) {
                final var progress = STAGING_PROGRESS * Math.min(1.0f, count / (float) total);
                if (progress - lastProgress >= PROGRESS_STEP) {
                    notifyProgress(progress);
                }
            }
        }
    }

    /**
     * Loader iterator in charge of returning the chunks of the model, one by one and in order.
     */
    private class USDZReaderIterator implements DataChunkIterator {

        /**
         * Prims to be returned.
         */
        private final List<USDAModel.Primitive> primitives;

        /**
         * Listener to be notified when all chunks have been read.
         */
        private final DataChunkIteratorListener iteratorListener;

        /**
         * Number of elements of all the prims.
         */
        private final double totalUnits;

        /**
         * Position of the current prim.
         */
        private int index;

        /**
         * Splitter of the current prim, or null if no chunk of it has been read.
         */
        private ChunkSplitter splitter;

        /**
         * Elements of the prims that have been returned.
         */
        private double returnedUnits;

        /**
         * Constructor.
         *
         * @param iteratorListener listener to be notified when all chunks have been read.
         */
        USDZReaderIterator(final DataChunkIteratorListener iteratorListener) {
            this.iteratorListener = iteratorListener;
            primitives = model.getPrimitives();
            var units = 0.0;
            for (final var primitive : primitives) {
                if (hasData(primitive)) {
                    units += unitsOf(primitive);
                }
            }
            totalUnits = units;
            skipEmpty();
        }

        /**
         * Indicates if there is another chunk of data to be loaded.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return index < primitives.size();
        }

        /**
         * Loads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (!hasNext()) {
                throw new NotAvailableException();
            }

            // do not leave loader locked if file cannot be read
            final var chunk = readChunkReleasingLockOnFailure(this::readNextChunk);
            if (!hasNext()) {
                finish();
            }
            return chunk;
        }

        /**
         * Notifies that the iterator has finished, releasing the temporary files.
         */
        void finish() {
            releaseResources();
            notifyProgress(1.0f);
            iteratorListener.onIteratorFinished(this);
        }

        /**
         * Reads next chunk. The temporary files are deleted if reading fails.
         *
         * @return next chunk.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            try {
                final var primitive = primitives.get(index);
                if (splitter == null) {
                    final var material = primitive.materialPath() != null
                            ? model.getMaterials().get(primitive.materialPath()) : null;
                    splitter = new ChunkSplitter(model.getStaging().openFileAccess(),
                            storedChunkOf(primitive, material), getEffectiveMaxVerticesInChunk());
                    splitter.setOpacities(arrayOf(primitive.opacities()));
                }
                final var chunk = splitter.next();
                if (primitive.transform() != null) {
                    chunk.setTransform(GLTFScene.transformOf(primitive.transform()));
                    chunk.applyTransform();
                }
                final var units = unitsOf(primitive);
                if (splitter.hasNext()) {
                    notifyReturned(returnedUnits + units * splitter.getProgress());
                } else {
                    returnedUnits += units;
                    splitter = null;
                    index++;
                    skipEmpty();
                    notifyReturned(returnedUnits);
                }
                return chunk;
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                index = primitives.size();
                releaseResources();
                throw e;
            }
        }

        /**
         * Notifies the progress of the second half.
         *
         * @param units elements that have been returned.
         */
        private void notifyReturned(final double units) {
            if (totalUnits > 0.0) {
                notifyProgress((float) (STAGING_PROGRESS
                        + (1.0f - STAGING_PROGRESS) * Math.min(1.0, units / totalUnits)));
            }
        }

        /**
         * Moves over the prims that have nothing to return.
         */
        private void skipEmpty() {
            while (index < primitives.size() && !hasData(primitives.get(index))) {
                index++;
            }
        }
    }
}
