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
import com.irurueta.geometry.io.internal.threemf.ThreeMFFormat;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes a mesh as a 3MF file (core specification plus the Materials and Properties extension), either to a file or
 * to a stream. The mesh is read once from the reader, one chunk at a time, so memory does not depend on the number of
 * vertices or faces: the XML of the model is streamed into the ZIP package without a temporary file. Every
 * {@link DataChunk} with triangles becomes an object, and several chunks are joined in a single assembly (see
 * {@link ThreeMFChunkWriter}).
 * <p>
 * The package is written in this order: the images of the textures, as they arrive, the model
 * ({@code 3D/3dmodel.model}), its relationships, the root relationships and the content types. Textures arrive before
 * the first chunk, and they must be PNG or JPEG (found by their signature); other images are reported as lost.
 * Entries have a fixed date, so equal meshes give equal files. Packages over 4 GiB use ZIP64, which is left to the JDK.
 * <p>
 * Coordinates are never scaled: {@link #setUnit(ThreeMFUnit)} only declares the unit of the coordinates, which is
 * {@link #DEFAULT_UNIT} by default.
 * <p>
 * Without a listener, the material library and the images of an OBJ source are found next to it, and images embedded
 * in binary or JSON sources are kept in temporary files that are deleted once copied. The file of the reader is never
 * overwritten. After a failure, the output file is deleted; a stream of the caller is never closed.
 */
public class ThreeMFWriter extends GeometryWriter {

    /**
     * Unit declared when none is set.
     */
    public static final ThreeMFUnit DEFAULT_UNIT = ThreeMFUnit.MILLIMETER;

    /**
     * Prefix of the temporary files where images embedded in the source are written.
     */
    private static final String TEXTURE_PREFIX = "3mf-texture-";

    /**
     * Suffix of temporary files.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Prefix of the names of the images in the package.
     */
    private static final String IMAGE_PREFIX = "image_";

    /**
     * Year of the fixed date of the entries (the earliest that ZIP can hold).
     */
    private static final int ENTRY_YEAR = 1980;

    /**
     * Size of the blocks used to copy images.
     */
    private static final int BLOCK_SIZE = 64 * 1024;

    /**
     * Beginning of the XML of the small parts.
     */
    private static final String XML_DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n";

    /**
     * Start of the namespace declaration of a root element.
     */
    private static final String XMLNS = " xmlns=\"";

    /**
     * End of a start tag whose last attribute is quoted.
     */
    private static final String TAG_END = "\">\n";

    /**
     * Start of the value of an attribute.
     */
    private static final String EQUALS_QUOTE = "=\"";

    /**
     * End of the value of an attribute that is followed by another.
     */
    private static final String QUOTE_SPACE = "\" ";

    /**
     * End of an empty element whose last attribute is quoted.
     */
    private static final String EMPTY_END = "\"/>\n";

    /**
     * Start of an end tag.
     */
    private static final String END_OPEN = "</";

    /**
     * End of an element tag followed by a new line.
     */
    private static final String ELEMENT_END = ">\n";

    /**
     * Output file, or null when writing to a stream.
     */
    private final File file;

    /**
     * Unit declared in the model.
     */
    private ThreeMFUnit unit = DEFAULT_UNIT;

    /**
     * Package being written.
     */
    private ZipOutputStream zip;

    /**
     * Writer of the XML of the model.
     */
    private ThreeMFChunkWriter chunkWriter;

    /**
     * Indicates if the model entry has been started, so that no more images can be added.
     */
    private boolean modelStarted;

    /**
     * Indicates if the output file has been opened by this writer.
     */
    private boolean fileOpened;

    /**
     * Indicates if the writing has finished successfully.
     */
    private boolean completed;

    /**
     * Keys of the images written.
     */
    private final Set<String> imageKeys = new HashSet<>();

    /**
     * Names of the parts of the images written, in order.
     */
    private final List<String> imageParts = new ArrayList<>();

    /**
     * Indicates if a PNG image has been written.
     */
    private boolean hasPng;

    /**
     * Indicates if a JPEG image has been written.
     */
    private boolean hasJpeg;

    /**
     * Temporary files with images received from the source, which are deleted when no longer needed.
     */
    private final List<File> temporaryTextures = new ArrayList<>();

    /**
     * Constructor.
     *
     * @param reader reader of the mesh to be written.
     * @param file   output file.
     */
    public ThreeMFWriter(final GeometryReader reader, final File file) {
        super(reader, null);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param reader   reader of the mesh to be written.
     * @param file     output file.
     * @param listener listener to notify events and to provide the images of the textures.
     */
    public ThreeMFWriter(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, null, listener);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param reader reader of the mesh to be written.
     * @param stream output stream, which is not closed by this writer.
     */
    public ThreeMFWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
        this.file = null;
    }

    /**
     * Constructor.
     *
     * @param reader   reader of the mesh to be written.
     * @param stream   output stream, which is not closed by this writer.
     * @param listener listener to notify events and to provide the images of the textures.
     */
    public ThreeMFWriter(final GeometryReader reader, final OutputStream stream,
                         final GeometryWriterListener listener) {
        super(reader, stream, listener);
        this.file = null;
    }

    /**
     * Gets the output file.
     *
     * @return output file, or null if this writer writes to a stream.
     */
    public File getFile() {
        return file;
    }

    /**
     * Indicates whether this writer has a reader and a destination.
     *
     * @return true if this writer is ready to write.
     */
    @Override
    public boolean isReady() {
        return reader != null && (file != null || stream != null);
    }

    /**
     * Gets the unit declared in the model.
     *
     * @return unit, which is {@link #DEFAULT_UNIT} unless it has been set.
     */
    public ThreeMFUnit getUnit() {
        return unit;
    }

    /**
     * Sets the unit declared in the model. Coordinates are not scaled.
     *
     * @param unit unit of the coordinates.
     * @throws LockedException          if this writer is locked.
     * @throws IllegalArgumentException if the unit is null.
     */
    public void setUnit(final ThreeMFUnit unit) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (unit == null) {
            throw new IllegalArgumentException("unit");
        }
        this.unit = unit;
    }

    /**
     * Writes the mesh of the reader as a 3MF package.
     *
     * @throws GeometryDataException if reading or writing fails, including a {@link LostDataException} in strict mode.
     * @throws IOException           if an I/O error occurs, or the output is the file read by the reader.
     * @throws NotReadyException     if this writer is not ready.
     * @throws LockedException       if this writer is locked.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        checkCanWrite();
        if (file != null && isReaderFile(file)) {
            throw new IOException("The output file is the file read by the reader");
        }

        try {
            runWriting(this::writePackage);
        } finally {
            release();
        }
    }

    /**
     * Adds the image of a texture to the package.
     *
     * @param texture     texture of the image.
     * @param textureFile file containing the image, which is deleted if it was temporary.
     * @throws IOException if the image cannot be copied.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) throws IOException {
        try {
            if (zip != null && !modelStarted && textureFile.exists()) {
                addImage(texture, textureFile);
            }
        } finally {
            if (temporaryTextures.remove(textureFile)) {
                deleteQuietly(textureFile);
            }
        }
    }

    /**
     * Gets the reader of the material library of an OBJ source, found next to it.
     *
     * @param sourceReader OBJ reader requesting the library.
     * @param path         path of the library as found in the OBJ file.
     * @return material reader, or null if the library cannot be resolved.
     */
    @Override
    OBJMaterialReader defaultMaterialReader(final OBJReader sourceReader, final String path) {
        return WriterHooks.materialReader(sourceReader.file, path, (MaterialReaderListener) getInternalListeners());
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
     * Gets the temporary file where an image embedded in the source is written.
     *
     * @return temporary file, or null if it cannot be created.
     */
    @Override
    File defaultReceivedTextureFile() {
        return WriterHooks.temporaryTexture(TEXTURE_PREFIX, TEMPORARY_SUFFIX, null, temporaryTextures);
    }

    /**
     * Reads the mesh and writes the package.
     *
     * @throws GeometryIOException   if reading or writing fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the reader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writePackage() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        completed = false;
        final var target = file != null ? new GeometryOutput(file) : new GeometryOutput(stream);
        final var out = target.open();
        fileOpened = file != null;
        zip = new ZipOutputStream(out);
        // the fastest level: on a model of 8.6 GB it takes half the time of the default one
        // and the file is only 13% larger
        zip.setLevel(Deflater.BEST_SPEED);
        chunkWriter = new ThreeMFChunkWriter(zip);

        final var iter = reader.read();
        writeDeclaredTextures();
        while (iter.hasNext()) {
            final var chunk = iter.next();
            if (listener != null) {
                listener.onChunkAvailable(this, chunk);
            }

            // so that no more textures are written
            ignoreTextureValidation = true;

            startModel();
            throwPendingLoss();
            for (final var feature : chunkWriter.writeChunk(chunk)) {
                reportLost(feature);
            }
        }
        startModel();
        chunkWriter.end();
        zip.closeEntry();
        writeSmallParts();
        zip.close();
        completed = true;
    }

    /**
     * Starts the model entry once, after the images, and writes the start of the document.
     *
     * @throws IOException if the entry cannot be started.
     */
    private void startModel() throws IOException {
        if (modelStarted) {
            return;
        }
        modelStarted = true;
        zip.putNextEntry(newEntry(ThreeMFFormat.ENTRY_MODEL));
        chunkWriter.begin(unit);
    }

    /**
     * Writes the relationships of the model, the root relationships and the content types.
     *
     * @throws IOException if the data cannot be written.
     */
    private void writeSmallParts() throws IOException {
        if (!imageParts.isEmpty()) {
            final var rels = new StringBuilder(XML_DECLARATION).append(relationshipsStart());
            for (var i = 0; i < imageParts.size(); i++) {
                rels.append(relationship("rel" + i, ThreeMFFormat.REL_TYPE_TEXTURE, imageParts.get(i)));
            }
            putPart(ThreeMFFormat.ENTRY_MODEL_RELS, rels.append(relationshipsEnd()).toString());
        }

        putPart(ThreeMFFormat.ENTRY_ROOT_RELS, XML_DECLARATION + relationshipsStart()
                + relationship("rel0", ThreeMFFormat.REL_TYPE_MODEL, ThreeMFFormat.PART_MODEL)
                + relationshipsEnd());

        final var types = new StringBuilder(XML_DECLARATION).append('<').append(ThreeMFFormat.ELEMENT_TYPES)
                .append(XMLNS).append(ThreeMFFormat.NS_CONTENT_TYPES).append(TAG_END)
                .append(defaultType(ThreeMFFormat.EXTENSION_RELS, ThreeMFFormat.CONTENT_TYPE_RELATIONSHIPS));
        if (hasPng) {
            types.append(defaultType(ThreeMFFormat.EXTENSION_PNG, ThreeMFFormat.CONTENT_TYPE_PNG));
        }
        if (hasJpeg) {
            types.append(defaultType(ThreeMFFormat.EXTENSION_JPEG, ThreeMFFormat.CONTENT_TYPE_JPEG));
        }
        types.append('<').append(ThreeMFFormat.ELEMENT_OVERRIDE).append(' ').append(ThreeMFFormat.ATTR_PART_NAME)
                .append(EQUALS_QUOTE).append(ThreeMFFormat.PART_MODEL).append(QUOTE_SPACE)
                .append(ThreeMFFormat.ATTR_CONTENT_TYPE_TYPES).append(EQUALS_QUOTE)
                .append(ThreeMFFormat.CONTENT_TYPE_MODEL).append(EMPTY_END).append(END_OPEN)
                .append(ThreeMFFormat.ELEMENT_TYPES)
                .append(ELEMENT_END);
        putPart(ThreeMFFormat.ENTRY_CONTENT_TYPES, types.toString());
    }

    /**
     * Writes a part with the given text.
     *
     * @param name entry name.
     * @param text contents, written as UTF-8.
     * @throws IOException if the data cannot be written.
     */
    private void putPart(final String name, final String text) throws IOException {
        zip.putNextEntry(newEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    /**
     * Gets the start of a relationships part.
     *
     * @return XML of the start of the root element.
     */
    private static String relationshipsStart() {
        return '<' + ThreeMFFormat.ELEMENT_RELATIONSHIPS + XMLNS + ThreeMFFormat.NS_RELATIONSHIPS + TAG_END;
    }

    /**
     * Gets the end of a relationships part.
     *
     * @return XML of the end of the root element.
     */
    private static String relationshipsEnd() {
        return END_OPEN + ThreeMFFormat.ELEMENT_RELATIONSHIPS + ELEMENT_END;
    }

    /**
     * Gets a relationship element.
     *
     * @param id     identifier of the relationship.
     * @param type   type of the relationship.
     * @param target part name of the target.
     * @return XML of the element.
     */
    private static String relationship(final String id, final String type, final String target) {
        return '<' + ThreeMFFormat.ELEMENT_RELATIONSHIP + ' ' + ThreeMFFormat.ATTR_TARGET + EQUALS_QUOTE + target
                + QUOTE_SPACE + ThreeMFFormat.ATTR_ID_RELS + EQUALS_QUOTE + id + QUOTE_SPACE
                + ThreeMFFormat.ATTR_TYPE_RELS + EQUALS_QUOTE + type + EMPTY_END;
    }

    /**
     * Gets a default content type element.
     *
     * @param extension   file extension.
     * @param contentType media type of the files with that extension.
     * @return XML of the element.
     */
    private static String defaultType(final String extension, final String contentType) {
        return '<' + ThreeMFFormat.ELEMENT_DEFAULT + ' ' + ThreeMFFormat.ATTR_EXTENSION + EQUALS_QUOTE + extension
                + QUOTE_SPACE
                + ThreeMFFormat.ATTR_CONTENT_TYPE_TYPES + EQUALS_QUOTE + contentType + EMPTY_END;
    }

    /**
     * Creates an entry with the fixed date.
     *
     * @param name name of the entry.
     * @return new entry.
     */
    private static ZipEntry newEntry(final String name) {
        final var entry = new ZipEntry(name);
        entry.setTimeLocal(LocalDateTime.of(ENTRY_YEAR, 1, 1, 0, 0));
        return entry;
    }

    /**
     * Copies the image of a texture to the package, unless the same image has been copied, and registers it.
     *
     * @param texture texture of the image.
     * @param image   file with the image.
     * @throws IOException if the image cannot be copied.
     */
    private void addImage(final Texture texture, final File image) throws IOException {
        final var key = GLTFMaterialWriter.imageKeyOf(texture);
        if (imageKeys.contains(key)) {
            return;
        }
        final var extension = TextureOutput.extensionOf(image);
        final String contentType;
        final String partExtension;
        if (".png".equals(extension)) {
            contentType = ThreeMFFormat.CONTENT_TYPE_PNG;
            partExtension = ThreeMFFormat.EXTENSION_PNG;
            hasPng = true;
        } else if (".jpg".equals(extension)) {
            contentType = ThreeMFFormat.CONTENT_TYPE_JPEG;
            partExtension = ThreeMFFormat.EXTENSION_JPEG;
            hasJpeg = true;
        } else {
            recordLost(GeometryFeature.TEXTURES);
            return;
        }

        final var name = IMAGE_PREFIX + imageParts.size() + '.' + partExtension;
        zip.putNextEntry(newEntry(ThreeMFFormat.TEXTURES_FOLDER + name));
        try (var input = new FileInputStream(image)) {
            final var block = new byte[BLOCK_SIZE];
            int read;
            while ((read = input.read(block)) > 0) {
                zip.write(block, 0, read);
            }
        }
        zip.closeEntry();

        final var partName = '/' + ThreeMFFormat.TEXTURES_FOLDER + name;
        chunkWriter.registerImage(key, partName, contentType);
        imageKeys.add(key);
        imageParts.add(partName);
    }

    /**
     * Releases the state of the writing: closes the package, deletes the temporary textures and, after a failure, the
     * output file. A stream of the caller is never closed.
     */
    private void release() {
        closeQuietly(zip);
        for (final var temporary : temporaryTextures) {
            deleteQuietly(temporary);
        }
        if (!completed && fileOpened) {
            deleteQuietly(file);
        }

        zip = null;
        chunkWriter = null;
        modelStarted = false;
        fileOpened = false;
        completed = false;
        hasPng = false;
        hasJpeg = false;
        temporaryTextures.clear();
        imageKeys.clear();
        imageParts.clear();
    }

    /**
     * Closes a resource ignoring failures, because the writing has already failed or finished.
     *
     * @param closeable resource to be closed, which can be null.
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
     * @param target file to be deleted, which can be null.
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
}
