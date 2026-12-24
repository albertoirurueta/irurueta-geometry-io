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

import com.irurueta.geometry.io.internal.core.GeometryOutput;
import com.irurueta.geometry.io.internal.core.TextureOutput;
import com.irurueta.geometry.io.internal.core.WriterHooks;
import com.irurueta.geometry.io.internal.gltf.GLTFMaterialWriter;
import com.irurueta.geometry.io.internal.usd.USDALayerWriter;
import com.irurueta.geometry.io.internal.usd.USDCLayerWriter;
import com.irurueta.geometry.io.internal.usd.USDFormat;
import com.irurueta.geometry.io.internal.usd.USDLayerWriter;
import com.irurueta.geometry.io.internal.usd.USDMaterialWriter;
import com.irurueta.geometry.io.internal.usd.USDNames;
import com.irurueta.geometry.io.internal.usd.USDZPackageWriter;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.CRC32;

/**
 * Writes a mesh as a USD layer, either to a file or to a stream. The mesh is read once from the loader, one chunk at a
 * time, so memory does not depend on the number of vertices or faces: every {@link DataChunk} becomes a {@code Mesh},
 * {@code Points} or {@code BasisCurves} prim under the root prim, and every material a {@code UsdPreviewSurface}
 * material.
 * <p>
 * Two options select what is written (they are independent):
 * <ul>
 * <li>the encoding of the layer ({@link USDLayerEncoding}): {@code USDA} is text and {@code USDC} is the binary crate
 * format;</li>
 * <li>whether the layer is inside a USDZ package ({@link #isPackaged()}): an uncompressed ZIP whose files are aligned
 *     to
 * 64 bytes, with the layer as its first file and the images in {@code textures/}. Otherwise only the layer is written
 * and its images go next to it.</li>
 * </ul>
 * By default a file that ends in {@code .usdz}, and any stream, is a package with a USDC layer; {@code .usda} is a
 * plain text layer; and {@code .usdc} and {@code .usd} are plain crate layers. Anything else is a package.
 * <p>
 * The layer and the images are staged in temporary files when they are packaged (the layer must be the first file of
 * the package and its CRC must be known before its data), and a USDC layer is staged because its header is completed at
 * the end. They need about the size of the output, and are deleted when writing ends (also after a failure). A package
 * is limited to 4 GiB and 65535 files, because the format of the package has no ZIP64 extension in OpenUSD: writing
 * fails with an {@link IOException} before the output is opened if it would exceed them, and a plain {@code .usdc}
 * file, which has no limit, is recommended instead. A plain USDA layer is streamed to the output.
 * <p>
 * Images must be PNG or JPEG (found by their signature); other images are reported as lost. When a plain layer is
 * written to a stream, the listener must be a {@link USDZWriterListener} to get the images; otherwise they are lost.
 * Without a listener, the material library and the images of an OBJ source are found next to it, as {@link OBJWriter}
 * does.
 * <p>
 * Units and the up axis are only declared (see {@link #setMetersPerUnit(double)} and {@link #setUpAxis(USDUpAxis)}):
 * coordinates are never scaled or rotated. Features that USD cannot hold are reported through
 * {@link #getLostFeatures()} (see {@link GeometryWriter}). The output is never written over the file read by the
 * loader.
 */
public class USDZWriter extends GeometryWriter {

    /**
     * Width of points and lines by default, in units of the scene.
     */
    public static final float DEFAULT_WIDTH = USDChunkWriter.DEFAULT_WIDTH;

    /**
     * Number of meters of a unit of the scene by default.
     */
    public static final double DEFAULT_METERS_PER_UNIT = USDFormat.DEFAULT_METERS_PER_UNIT;

    /**
     * Largest array of indices of a chunk that is written compressed in a USDC layer. Measured with 64M vertices and
     * 128M faces, compressed indices make the file 42% smaller when the faces are in order, 23% smaller when they are
     * in random order and 27% smaller on a real reconstruction, for 0 to 15% more time; larger arrays stay raw so
     * the temporary memory stays bounded.
     */
    private static final int COMPRESSED_INDICES_LIMIT = 4 * 1024 * 1024;

    /**
     * Base name of the layer inside a package when writing to a stream, or when the file has no name.
     */
    private static final String DEFAULT_STREAM_NAME = "model";

    /**
     * Prefix of the temporary file that stages the layer.
     */
    private static final String LAYER_PREFIX = "usdz-layer-";

    /**
     * Prefix of the temporary file that stages the images of a package.
     */
    private static final String IMAGES_PREFIX = "usdz-images-";

    /**
     * Prefix of the temporary files that keep the images embedded in the source.
     */
    private static final String TEXTURE_PREFIX = "usdz-texture-";

    /**
     * Suffix of the temporary files.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Extension of a PNG image, as found by its signature.
     */
    private static final String PNG_EXTENSION = ".png";

    /**
     * Extension of a JPEG image, as found by its signature.
     */
    private static final String JPEG_EXTENSION = ".jpg";

    /**
     * Message of the failure when the output would overwrite the file read by the loader.
     */
    private static final String OUTPUT_IS_SOURCE = "The output file is the file read by the loader";

    /**
     * Size in bytes of the blocks used to read staged files.
     */
    private static final int BLOCK_SIZE = 64 * 1024;

    /**
     * File where the layer or package is written, or null when writing to a stream.
     */
    private final File file;

    /**
     * Encoding set by the user, or null to use the default one.
     */
    private USDLayerEncoding layerEncoding;

    /**
     * Packaging set by the user, or null to use the default one.
     */
    private Boolean packaged;

    /**
     * Number of meters of a unit of the scene.
     */
    private double metersPerUnit = DEFAULT_METERS_PER_UNIT;

    /**
     * Up axis of the scene.
     */
    private USDUpAxis upAxis = USDUpAxis.Y;

    /**
     * Width of points and lines.
     */
    private float width = DEFAULT_WIDTH;

    /**
     * Folder of the temporary files, or null to use the default one.
     */
    private File temporaryFolder;

    /**
     * Largest size in bytes of a package.
     */
    private long maxPackageSize = USDZPackageWriter.MAX_UINT32;

    /**
     * Largest number of files of a package.
     */
    private int maxPackageFiles = USDZPackageWriter.MAX_FILES;

    /**
     * Encoding of the writing in progress.
     */
    private USDLayerEncoding encoding;

    /**
     * Indicates that the writing in progress writes a package.
     */
    private boolean packagedOutput;

    /**
     * Writer of the layer of the writing in progress.
     */
    private USDLayerWriter layer;

    /**
     * Writer of the chunks of the writing in progress.
     */
    private USDChunkWriter chunkWriter;

    /**
     * Writer of the materials of the writing in progress.
     */
    private USDMaterialWriter materials;

    /**
     * Stream where a USDA layer is written when it is staged, or null.
     */
    private OutputStream layerStream;

    /**
     * Output where a plain USDA layer is streamed, or null.
     */
    private OutputStream output;

    /**
     * Temporary file that stages the layer, or null.
     */
    private File staged;

    /**
     * Temporary file that stages the images of a package, or null.
     */
    private File stagedImages;

    /**
     * Stream of the file that stages the images, or null.
     */
    private OutputStream imagesStream;

    /**
     * Number of bytes written to the file that stages the images.
     */
    private long imagesLength;

    /**
     * Image of a package that is being copied, or null.
     */
    private StagedImageStream currentImage;

    /**
     * Images staged for the package, in order.
     */
    private final List<StagedImage> images = new ArrayList<>();

    /**
     * Copier of the images of a plain layer, or the one that gives them a unique name in a package.
     */
    private TextureOutput textureOutput;

    /**
     * Texture whose image is being copied.
     */
    private Texture currentTexture;

    /**
     * Stream of the image being copied, given by the listener.
     */
    private OutputStream textureStream;

    /**
     * Indicates that the listener refused the image being copied.
     */
    private boolean textureSkipped;

    /**
     * Keys of the images that have been written.
     */
    private final Set<String> imageKeys = new HashSet<>();

    /**
     * Temporary files holding images embedded in the source that have not been processed yet.
     */
    private final List<File> temporaryTextures = new ArrayList<>();

    /**
     * Indicates that the output file has been opened by the writing in progress.
     */
    private boolean fileOpened;

    /**
     * Indicates that the writing in progress has finished successfully.
     */
    private boolean completed;

    /**
     * Constructor.
     *
     * @param loader loader of the mesh to be written.
     * @param file   file where the layer or package is written.
     */
    public USDZWriter(final GeometryLoader loader, final File file) {
        super(loader, null);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param loader   loader of the mesh to be written.
     * @param file     file where the layer or package is written.
     * @param listener listener to be notified of events (it can be a {@link USDZWriterListener}).
     */
    public USDZWriter(final GeometryLoader loader, final File file, final GeometryWriterListener listener) {
        super(loader, null, listener);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param loader loader of the mesh to be written.
     * @param stream stream where the layer or package is written. It is not closed.
     */
    public USDZWriter(final GeometryLoader loader, final OutputStream stream) {
        super(loader, stream);
        this.file = null;
    }

    /**
     * Constructor.
     *
     * @param loader   loader of the mesh to be written.
     * @param stream   stream where the layer or package is written. It is not closed.
     * @param listener listener to be notified of events (it must be a {@link USDZWriterListener} to get the images of
     *                 a plain layer written to a stream).
     */
    public USDZWriter(final GeometryLoader loader, final OutputStream stream,
                      final GeometryWriterListener listener) {
        super(loader, stream, listener);
        this.file = null;
    }

    /**
     * Gets the file where the layer or package is written.
     *
     * @return file, or null when writing to a stream.
     */
    public File getFile() {
        return file;
    }

    /**
     * Indicates if this writer is ready to write.
     *
     * @return true if there is a loader and either a file or a stream.
     */
    @Override
    public boolean isReady() {
        return loader != null && (file != null || stream != null);
    }

    /**
     * Gets the encoding of the layer.
     *
     * @return the encoding set by {@link #setLayerEncoding(USDLayerEncoding)} or, by default, {@code USDA} for a file
     * that ends in {@code .usda} and {@code USDC} otherwise.
     */
    public USDLayerEncoding getLayerEncoding() {
        if (layerEncoding != null) {
            return layerEncoding;
        }
        return hasExtension(USDFormat.EXTENSION_USDA) ? USDLayerEncoding.USDA : USDLayerEncoding.USDC;
    }

    /**
     * Sets the encoding of the layer.
     *
     * @param layerEncoding encoding, or null to use the default one (see {@link #getLayerEncoding()}).
     * @throws LockedException if this writer is locked.
     */
    public void setLayerEncoding(final USDLayerEncoding layerEncoding) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.layerEncoding = layerEncoding;
    }

    /**
     * Indicates if the layer is written inside a USDZ package.
     *
     * @return the value set by {@link #setPackaged(boolean)} or, by default, false for a file that ends in
     * {@code .usda}, {@code .usdc} or {@code .usd}, and true otherwise (a {@code .usdz} file, any other file and any
     * stream).
     */
    public boolean isPackaged() {
        if (packaged != null) {
            return packaged;
        }
        return !(hasExtension(USDFormat.EXTENSION_USDA) || hasExtension(USDFormat.EXTENSION_USDC)
                || hasExtension(USDFormat.EXTENSION_USD));
    }

    /**
     * Sets whether the layer is written inside a USDZ package. A package is limited to 4 GiB and 65535 files.
     *
     * @param packaged true to write a package, false to write only the layer, with its images next to it.
     * @throws LockedException if this writer is locked.
     */
    public void setPackaged(final boolean packaged) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.packaged = packaged;
    }

    /**
     * Gets the number of meters of a unit of the scene, which is declared in the layer.
     *
     * @return value of {@code metersPerUnit}, {@link #DEFAULT_METERS_PER_UNIT} unless it has been set.
     */
    public double getMetersPerUnit() {
        return metersPerUnit;
    }

    /**
     * Sets the number of meters of a unit of the scene. Coordinates are not scaled.
     *
     * @param metersPerUnit value of {@code metersPerUnit}, positive and finite.
     * @throws LockedException          if this writer is locked.
     * @throws IllegalArgumentException if the value is not positive and finite.
     */
    public void setMetersPerUnit(final double metersPerUnit) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!(metersPerUnit > 0.0) || !Double.isFinite(metersPerUnit)) {
            throw new IllegalArgumentException("The meters per unit must be positive and finite");
        }
        this.metersPerUnit = metersPerUnit;
    }

    /**
     * Gets the up axis of the scene, which is declared in the layer.
     *
     * @return up axis, {@link USDUpAxis#Y} unless it has been set.
     */
    public USDUpAxis getUpAxis() {
        return upAxis;
    }

    /**
     * Sets the up axis of the scene. Coordinates are not rotated.
     *
     * @param upAxis up axis.
     * @throws LockedException          if this writer is locked.
     * @throws IllegalArgumentException if the axis is null.
     */
    public void setUpAxis(final USDUpAxis upAxis) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (upAxis == null) {
            throw new IllegalArgumentException("upAxis");
        }
        this.upAxis = upAxis;
    }

    /**
     * Gets the width of points and lines.
     *
     * @return width in units of the scene, {@link #DEFAULT_WIDTH} unless it has been set.
     */
    public float getWidth() {
        return width;
    }

    /**
     * Sets the width of points and lines, which are written with a constant width.
     *
     * @param width width in units of the scene, positive and finite.
     * @throws LockedException          if this writer is locked.
     * @throws IllegalArgumentException if the width is not positive and finite.
     */
    public void setWidth(final float width) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!(width > 0.0f) || !Float.isFinite(width)) {
            throw new IllegalArgumentException("The width must be positive and finite");
        }
        this.width = width;
    }

    /**
     * Gets the folder of the temporary files.
     *
     * @return temporary folder, or null (default) to use the folder of the output file or, when writing to a stream,
     * the temporary folder of the system.
     */
    public File getTemporaryFolder() {
        return temporaryFolder;
    }

    /**
     * Sets the folder of the temporary files, which are needed to stage a package and a USDC layer (about the size of
     * the output) and to keep the images embedded in binary or JSON sources.
     *
     * @param temporaryFolder temporary folder, or null to use the folder of the output file or, when writing to a
     *                        stream, the temporary folder of the system.
     * @throws LockedException if this writer is locked.
     */
    public void setTemporaryFolder(final File temporaryFolder) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.temporaryFolder = temporaryFolder;
    }

    /**
     * Writes the mesh read by the loader.
     *
     * @throws GeometryDataException if loading fails or a value cannot be written, including a
     *                               {@link LostDataException} in strict mode.
     * @throws IOException           if an I/O error occurs, a package would exceed its limits, or the output would
     *                               overwrite the file read by the loader.
     * @throws NotReadyException     if this writer is not ready.
     * @throws LockedException       if this writer is locked.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        checkCanWrite();
        if (file != null && isLoaderFile(file)) {
            throw new IOException(OUTPUT_IS_SOURCE);
        }

        try {
            runWriting(this::writeUsd);
        } finally {
            release();
        }
    }

    /**
     * Copies the image of a texture to the output.
     *
     * @param texture     texture whose image is copied.
     * @param textureFile file containing the image.
     * @throws IOException if the image cannot be copied.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) throws IOException {
        try {
            if (chunkWriter != null && textureFile.exists()) {
                addImage(texture, textureFile);
            }
        } finally {
            if (temporaryTextures.remove(textureFile)) {
                deleteQuietly(textureFile);
            }
            closeTextureStream();
        }
    }

    /**
     * Gets the material library of an OBJ source, found next to it.
     *
     * @param sourceLoader loader of the OBJ file.
     * @param path         path of the library, as written by the source.
     * @return loader of the library, or null if it cannot be read.
     */
    @Override
    OBJMaterialLoader defaultMaterialLoader(final OBJLoader sourceLoader, final String path) {
        return WriterHooks.materialLoader(sourceLoader.file, path, (MaterialLoaderListener) getInternalListeners());
    }

    /**
     * Gets the image of a texture, found next to the source.
     *
     * @param texture texture to be found.
     * @return file containing the image, or null if it is not available.
     */
    @Override
    File defaultTextureFile(final Texture texture) {
        return findSourceImage(texture);
    }

    /**
     * Creates a temporary file where the loader writes an image embedded in the source.
     *
     * @return temporary file, or null if it cannot be created.
     */
    @Override
    File defaultReceivedTextureFile() {
        return WriterHooks.temporaryTexture(TEXTURE_PREFIX, TEMPORARY_SUFFIX, temporaryFolderOrDefault(),
                temporaryTextures);
    }

    /**
     * Sets the limits of a package, so that they can be tested.
     *
     * @param newMaxSize  largest size in bytes of the data of a package.
     * @param newMaxFiles largest number of files of a package.
     */
    void setPackageLimits(final long newMaxSize, final int newMaxFiles) {
        this.maxPackageSize = newMaxSize;
        this.maxPackageFiles = newMaxFiles;
    }

    /**
     * Loads the mesh and writes the layer or package.
     *
     * @throws GeometryIOException   if loading or writing fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeUsd() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        completed = false;
        encoding = getLayerEncoding();
        packagedOutput = isPackaged();
        open();
        final var iter = loader.load();
        writeDeclaredTextures();
        writeChunks(iter);
        finishLayer();
        if (packagedOutput) {
            writePackage();
        } else if (encoding == USDLayerEncoding.USDC) {
            writeStagedLayer();
        } else {
            closeOutput();
        }
        completed = true;
    }

    /**
     * Creates the destination of the layer and starts it.
     *
     * @throws IOException           if a file cannot be created.
     * @throws GeometryDataException if the metadata of the layer cannot be written.
     */
    private void open() throws IOException, GeometryDataException {
        imageKeys.clear();
        images.clear();
        imagesLength = 0L;
        final var names = new USDNames.Unique();
        if (packagedOutput) {
            textureOutput = new TextureOutput(this::openStagedImage);
        } else if (file != null) {
            textureOutput = new TextureOutput(folder());
        } else if (listener instanceof USDZWriterListener) {
            textureOutput = new TextureOutput(this::openListenerTexture);
        }
        if (textureOutput != null) {
            // USD tools choose how to read an image by its extension
            textureOutput.useImageExtensions();
        }

        if (!packagedOutput && encoding == USDLayerEncoding.USDA) {
            output = openTarget();
            layer = new USDALayerWriter(output);
        } else {
            staged = createTemporaryFile(LAYER_PREFIX);
            if (encoding == USDLayerEncoding.USDA) {
                layerStream = new BufferedOutputStream(new FileOutputStream(staged), GeometryOutput.BUFFER_SIZE);
                layer = new USDALayerWriter(layerStream);
            } else {
                final var crate = new USDCLayerWriter(staged);
                crate.setCompressedIntArrayLimit(COMPRESSED_INDICES_LIMIT);
                layer = crate;
            }
        }

        layer.begin(USDFormat.ROOT_PRIM, metersPerUnit, upAxis);
        layer.beginPrim(USDFormat.TYPE_XFORM, USDFormat.ROOT_PRIM,
                new USDLayerWriter.PrimOptions(USDFormat.KIND_COMPONENT, null, null));
        materials = new USDMaterialWriter(layer, names);
        chunkWriter = new USDChunkWriter(layer, names);
        chunkWriter.setWidth(width);
    }

    /**
     * Opens the output file or stream.
     *
     * @return output, which does not close the stream of the caller.
     * @throws IOException if the file cannot be opened.
     */
    private OutputStream openTarget() throws IOException {
        final var target = file != null ? new GeometryOutput(file) : new GeometryOutput(stream);
        final var result = target.open();
        fileOpened = file != null;
        return result;
    }

    /**
     * Writes the chunks of the mesh to the layer.
     *
     * @param iter iterator of the chunks.
     * @throws GeometryIOException   if a chunk is not valid or a feature is lost in strict mode.
     * @throws IOException           if the data cannot be written.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeChunks(final DataChunkIterator iter)
            throws GeometryIOException, IOException, NotAvailableException {
        while (iter.hasNext()) {
            final var chunk = iter.next();
            if (listener != null) {
                listener.onChunkAvailable(this, chunk);
            }

            // so that no more textures are written
            ignoreTextureValidation = true;

            throwPendingLoss();
            final var material = chunk.isMaterialAvailable() ? chunk.getMaterial() : null;
            final var hasColors = chunk.isColorDataAvailable() || chunk.isFloatColorDataAvailable();
            final var binding = materials.write(material, chunk.isTextureCoordinatesDataAvailable(),
                    chunk.isSecondTextureCoordinatesDataAvailable(), hasColors,
                    USDChunkWriter.hasTranslucentColors(chunk));
            if (binding != null) {
                for (final var feature : binding.lostFeatures()) {
                    reportLost(feature);
                }
            }
            final var path = binding != null ? binding.path() : null;
            final var doubleSided = material != null && material.isDoubleSided();
            final var colorFactor = binding != null ? binding.colorFactor() : null;
            for (final var feature : chunkWriter.writeChunk(chunk, path, doubleSided, colorFactor)) {
                reportLost(feature);
            }
        }
    }

    /**
     * Ends the layer and closes the files that stage the data.
     *
     * @throws IOException if the data cannot be written.
     */
    private void finishLayer() throws IOException {
        layer.endPrim();
        layer.end();
        layer.close();
        if (layerStream != null) {
            final var closing = layerStream;
            layerStream = null;
            closing.close();
        }
        if (imagesStream != null) {
            final var closing = imagesStream;
            imagesStream = null;
            closing.close();
        }
    }

    /**
     * Closes the output of a plain USDA layer.
     *
     * @throws IOException if it cannot be closed.
     */
    private void closeOutput() throws IOException {
        final var closing = output;
        output = null;
        closing.close();
    }

    /**
     * Copies the staged layer to the output.
     *
     * @throws IOException if it cannot be written.
     */
    private void writeStagedLayer() throws IOException {
        try (var out = openTarget()) {
            Files.copy(staged.toPath(), out);
        }
    }

    /**
     * Writes the package: the layer first and then the images. Limits are checked before the output is opened.
     *
     * @throws IOException if a limit is exceeded or the package cannot be written.
     */
    private void writePackage() throws IOException {
        final var layerSize = staged.length();
        final var layerCrc = crcOf(staged);
        USDZPackageWriter.checkLimits(1 + images.size(), layerSize + imagesLength, maxPackageSize, maxPackageFiles);

        try (var out = openTarget()) {
            final var zip = new USDZPackageWriter(out, maxPackageSize, maxPackageFiles);
            try (var input = new FileInputStream(staged)) {
                zip.add(layerEntryName(), layerSize, layerCrc, input);
            }
            for (final var image : images) {
                try (var input = new BoundedInputStream(stagedImages, image.offset(), image.size())) {
                    zip.add(USDFormat.TEXTURES_FOLDER + '/' + image.name(), image.size(), image.crc(), input);
                }
            }
            zip.close();
        }
    }

    /**
     * Gets the name of the layer inside the package.
     *
     * @return name of the file, with the extension of the encoding.
     */
    private String layerEntryName() {
        var base = DEFAULT_STREAM_NAME;
        if (file != null) {
            final var name = file.getName();
            final var dot = name.lastIndexOf('.');
            final var stem = cleanName(dot > 0 ? name.substring(0, dot) : dot == 0 ? "" : name);
            base = stem.isBlank() ? DEFAULT_STREAM_NAME : stem;
        }
        return base + (encoding == USDLayerEncoding.USDA ? USDFormat.EXTENSION_USDA : USDFormat.EXTENSION_USDC);
    }

    /**
     * Adds the image of a texture to the output, if it is a PNG or a JPEG.
     *
     * @param texture texture whose image is added.
     * @param image   file containing the image.
     * @throws IOException if the image cannot be copied.
     */
    private void addImage(final Texture texture, final File image) throws IOException {
        final var key = GLTFMaterialWriter.imageKeyOf(texture);
        if (imageKeys.contains(key)) {
            return;
        }
        final var extension = TextureOutput.extensionOf(image);
        if (textureOutput == null || !PNG_EXTENSION.equals(extension) && !JPEG_EXTENSION.equals(extension)) {
            recordLost(GeometryFeature.TEXTURES);
            return;
        }

        currentTexture = texture;
        textureSkipped = false;
        currentImage = null;
        final var name = textureOutput.register(texture, image);
        finishStagedImage();
        if (textureSkipped || name == null) {
            recordLost(GeometryFeature.TEXTURES);
            return;
        }
        materials.registerImage(texture, packagedOutput ? USDFormat.TEXTURES_FOLDER + '/' + name : name);
        imageKeys.add(key);
    }

    /**
     * Opens the stream that stages an image of a package.
     *
     * @param name name of the image.
     * @return stream where the image is written.
     * @throws IOException if the file that stages the images cannot be created.
     */
    private OutputStream openStagedImage(final String name) throws IOException {
        if (imagesStream == null) {
            stagedImages = createTemporaryFile(IMAGES_PREFIX);
            imagesStream = new BufferedOutputStream(new FileOutputStream(stagedImages),
                    GeometryOutput.BUFFER_SIZE);
        }
        currentImage = new StagedImageStream(name, imagesLength, imagesStream);
        return currentImage;
    }

    /**
     * Records the image of a package that has just been copied.
     */
    private void finishStagedImage() {
        final var copied = currentImage;
        currentImage = null;
        if (copied != null) {
            images.add(copied.toImage());
            imagesLength += copied.count;
        }
    }

    /**
     * Opens the stream of an image of a plain layer when writing to a stream.
     *
     * @param name name of the image.
     * @return stream where the image is written, or null if it is skipped.
     */
    private OutputStream openListenerTexture(final String name) {
        // a listener of this type is required to create this copier (see open)
        textureStream = ((USDZWriterListener) listener).onTextureRequested(this, currentTexture, name);
        textureSkipped = textureStream == null;
        return textureStream;
    }

    /**
     * Closes the stream of the image that has been copied.
     *
     * @throws IOException if it cannot be closed.
     */
    private void closeTextureStream() throws IOException {
        final var opened = textureStream;
        textureStream = null;
        if (opened != null) {
            opened.close();
        }
    }

    /**
     * Indicates if the file has an extension.
     *
     * @param extension extension, with its dot, in lower case.
     * @return true if there is a file and its name ends in the extension, ignoring case.
     */
    private boolean hasExtension(final String extension) {
        return file != null && file.getName().toLowerCase(Locale.ROOT).endsWith(extension);
    }

    /**
     * Gets the folder of the output file.
     *
     * @return folder.
     */
    private File folder() {
        return file.getAbsoluteFile().getParentFile();
    }

    /**
     * Gets the folder of the temporary files.
     *
     * @return folder, or null to use the one of the system.
     */
    private File temporaryFolderOrDefault() {
        if (temporaryFolder != null) {
            return temporaryFolder;
        }
        return file != null ? folder() : null;
    }

    /**
     * Creates a temporary file.
     *
     * @param prefix prefix of its name.
     * @return created file.
     * @throws IOException if the file cannot be created.
     */
    private File createTemporaryFile(final String prefix) throws IOException {
        return File.createTempFile(prefix, TEMPORARY_SUFFIX, temporaryFolderOrDefault());
    }

    /**
     * Releases everything used by the last writing, which also happens after a failure.
     */
    private void release() {
        closeQuietly(layer);
        closeQuietly(layerStream);
        closeQuietly(imagesStream);
        closeQuietly(output);
        closeQuietly(textureStream);
        deleteQuietly(staged);
        deleteQuietly(stagedImages);
        for (final var temporary : temporaryTextures) {
            deleteQuietly(temporary);
        }
        if (!completed) {
            if (fileOpened) {
                deleteQuietly(file);
            }
            if (textureOutput != null) {
                textureOutput.deleteUnused(Set.of());
            }
        }

        layer = null;
        chunkWriter = null;
        materials = null;
        layerStream = null;
        output = null;
        staged = null;
        stagedImages = null;
        imagesStream = null;
        imagesLength = 0L;
        currentImage = null;
        textureOutput = null;
        currentTexture = null;
        textureStream = null;
        temporaryTextures.clear();
        images.clear();
        imageKeys.clear();
        fileOpened = false;
        completed = false;
    }

    /**
     * Computes the CRC-32 of a file in one pass.
     *
     * @param target file to read.
     * @return CRC-32.
     * @throws IOException if the file cannot be read.
     */
    private static long crcOf(final File target) throws IOException {
        final var crc = new CRC32();
        try (var input = new FileInputStream(target)) {
            final var block = new byte[BLOCK_SIZE];
            int read;
            while ((read = input.read(block)) >= 0) {
                crc.update(block, 0, read);
            }
        }
        return crc.getValue();
    }

    /**
     * Closes a resource ignoring failures.
     *
     * @param closeable resource, which can be null.
     */
    private static void closeQuietly(final Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (final IOException ignored) {
                // best effort: the writing has already failed or finished
            }
        }
    }

    /**
     * Deletes a file ignoring failures.
     *
     * @param target file, which can be null.
     */
    private static void deleteQuietly(final File target) {
        if (target != null) {
            try {
                Files.deleteIfExists(target.toPath());
            } catch (final IOException ignored) {
                // best effort: a file that cannot be deleted stays as a leftover
            }
        }
    }

    /**
     * Replaces control characters of a name.
     *
     * @param name name to clean.
     * @return clean name.
     */
    private static String cleanName(final String name) {
        final var builder = new StringBuilder(name.length());
        for (var i = 0; i < name.length(); i++) {
            final var c = name.charAt(i);
            builder.append(Character.isISOControl(c) ? '_' : c);
        }
        return builder.toString();
    }

    /**
     * Image staged for a package.
     *
     * @param name   name of the image, without folder.
     * @param offset position of its first byte in the file that stages the images.
     * @param size   number of bytes.
     * @param crc    CRC-32 of its bytes.
     */
    private record StagedImage(String name, long offset, long size, long crc) {
    }

    /**
     * Stream that stages an image of a package, computing its CRC while it is copied.
     */
    private static final class StagedImageStream extends OutputStream {

        /**
         * Name of the image.
         */
        private final String name;

        /**
         * Position of the first byte of the image in the staging file.
         */
        private final long offset;

        /**
         * Staging file.
         */
        private final OutputStream target;

        /**
         * CRC-32 of the bytes written.
         */
        private final CRC32 crc = new CRC32();

        /**
         * Number of bytes written.
         */
        private long count;

        /**
         * Constructor.
         *
         * @param name   name of the image.
         * @param offset position of the first byte of the image in the staging file.
         * @param target staging file, which is not closed by this stream.
         */
        StagedImageStream(final String name, final long offset, final OutputStream target) {
            this.name = name;
            this.offset = offset;
            this.target = target;
        }

        /**
         * Writes a byte.
         *
         * @param value byte to write.
         * @throws IOException if it cannot be written.
         */
        @Override
        public void write(final int value) throws IOException {
            target.write(value);
            crc.update(value);
            count++;
        }

        /**
         * Writes bytes.
         *
         * @param bytes  array containing the bytes.
         * @param start  index of the first byte.
         * @param length number of bytes.
         * @throws IOException if they cannot be written.
         */
        @Override
        public void write(final byte[] bytes, final int start, final int length) throws IOException {
            target.write(bytes, start, length);
            crc.update(bytes, start, length);
            count += length;
        }

        /**
         * Gets the description of the image that has been copied.
         *
         * @return staged image.
         */
        StagedImage toImage() {
            return new StagedImage(name, offset, count, crc.getValue());
        }
    }

    /**
     * Stream over a section of a file.
     */
    private static final class BoundedInputStream extends InputStream {

        /**
         * File opened at the start of the section.
         */
        private final FileInputStream input;

        /**
         * Number of bytes that remain in the section.
         */
        private long remaining;

        /**
         * Constructor.
         *
         * @param source file to read.
         * @param offset position of the first byte of the section.
         * @param length number of bytes of the section.
         * @throws IOException if the file cannot be opened or positioned.
         */
        BoundedInputStream(final File source, final long offset, final long length) throws IOException {
            input = new FileInputStream(source);
            try {
                input.skipNBytes(offset);
            } catch (final IOException ex) {
                input.close();
                throw ex;
            }
            remaining = length;
        }

        /**
         * Reads a byte.
         *
         * @return the byte, or -1 at the end of the section.
         * @throws IOException if it cannot be read.
         */
        @Override
        public int read() throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            final var value = input.read();
            if (value >= 0) {
                remaining--;
            }
            return value;
        }

        /**
         * Reads bytes.
         *
         * @param bytes  destination.
         * @param start  index of the first byte.
         * @param length maximum number of bytes.
         * @return number of bytes read, or -1 at the end of the section.
         * @throws IOException if they cannot be read.
         */
        @Override
        public int read(final byte[] bytes, final int start, final int length) throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            final var read = input.read(bytes, start, (int) Math.min(length, remaining));
            if (read > 0) {
                remaining -= read;
            }
            return read;
        }

        /**
         * Closes the file.
         *
         * @throws IOException if it cannot be closed.
         */
        @Override
        public void close() throws IOException {
            input.close();
        }
    }
}
