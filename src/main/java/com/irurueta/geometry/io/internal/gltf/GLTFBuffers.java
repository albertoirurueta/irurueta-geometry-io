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
import com.irurueta.geometry.io.GeometryLoader;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.internal.core.TextureOutput;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.imageio.stream.ImageInputStreamImpl;

/**
 * Gives access to the bytes of the buffers and images of a glTF file, wherever they are stored, as ranges of file
 * accesses: the BIN chunk of a {@code .glb} and the external files are read in place (with the file accesses created by
 * the loader, which are mapped out of the heap unless the user sets a limit), and a {@code data:} URI is decoded by
 * blocks to a temporary file that is then read in the same way. Memory does not depend on the size of the data.
 * <p>
 * External URIs are percent-decoded and must stay inside the folder of the glTF file (the same check as
 * {@link TextureOutput#findImage(GeometryLoader, File, Texture)}, which is shared). A remote URI, a missing file or a
 * path outside the folder is an error for a buffer, and makes an image unavailable.
 * <p>
 * Temporary files are deleted by {@link #close()}, and the ones of images by {@link #releaseImages()}. The main
 * file access to the glTF file is not closed. Instances are not thread safe.
 */
public final class GLTFBuffers implements Closeable {

    /**
     * Prefix of the temporary files.
     */
    private static final String PREFIX = "irurueta-gltf-";

    /**
     * Suffix of the temporary files.
     */
    private static final String SUFFIX = ".tmp";

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Start of the messages about a buffer.
     */
    private static final String BUFFER = "The buffer ";

    /**
     * Matches the URIs that start with a scheme, which are not relative paths.
     */
    private static final Pattern SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.\\-]*:.*", Pattern.DOTALL);

    /**
     * Document that describes the buffers.
     */
    private final GLTFDocument document;

    /**
     * File of the document, which confines the external files.
     */
    private final File file;

    /**
     * Creator of file accesses.
     */
    private final ReaderFactory factory;

    /**
     * Sources of the buffers already resolved, by index.
     */
    private final Map<Integer, Source> buffers = new HashMap<>();

    /**
     * File accesses of external files and temporary files that serve buffers, by path.
     */
    private final Map<Path, AbstractFileAccess> fileAccesses = new HashMap<>();

    /**
     * Temporary files of buffers.
     */
    private final List<Path> temporaryFiles = new ArrayList<>();

    /**
     * File accesses to the temporary files of images.
     */
    private final List<AbstractFileAccess> imageFileAccesses = new ArrayList<>();

    /**
     * Temporary files of images.
     */
    private final List<Path> imageFiles = new ArrayList<>();

    /**
     * Constructor.
     *
     * @param document document that describes the buffers.
     * @param file     file of the document.
     * @param factory  creator of file accesses to files.
     */
    public GLTFBuffers(final GLTFDocument document, final File file, final ReaderFactory factory) {
        this.document = document;
        this.file = file;
        this.factory = factory;
    }

    /**
     * Closes the file accesses that have been created and deletes the temporary files.
     */
    @Override
    public void close() {
        releaseImages();
        for (final var fileAccess : fileAccesses.values()) {
            closeQuietly(fileAccess);
        }
        fileAccesses.clear();
        for (final var path : temporaryFiles) {
            deleteQuietly(path);
        }
        temporaryFiles.clear();
        buffers.clear();
    }

    /**
     * Gets the files that hold the data of the external buffers, whether they exist or not.
     *
     * @param document document that describes the buffers.
     * @param file     file of the document.
     * @return external files that can be resolved, inside the folder of the document.
     * @throws GeometryDataException if a URI is badly encoded.
     */
    public static List<File> externalBufferFiles(final GLTFDocument document, final File file)
            throws GeometryDataException {
        final var result = new ArrayList<File>();
        for (final var buffer : document.getBuffers()) {
            if (buffer.uri() != null && !isRemote(buffer.uri())) {
                final var resolved = TextureOutput.resolveInside(file, GLTFMaterialDecoder.decode(buffer.uri()));
                if (resolved != null) {
                    result.add(resolved);
                }
            }
        }
        return result;
    }

    /**
     * Gets the range that holds an image.
     *
     * @param image image of the document.
     * @return source of the image, or null if its data is not in the file: it is remote, or it is a file that does
     * not exist or is not inside the folder.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a buffer view is not valid or a URI cannot be decoded.
     */
    public Source image(final GLTFDocument.Image image) throws IOException, GeometryDataException {
        if (image.bufferView() >= 0) {
            final var view = document.getBufferViews().get(image.bufferView());
            final var buffer = buffer(view.buffer());
            if (view.byteOffset() < 0 || view.byteLength() < 0 || view.byteOffset() > buffer.length()
                    || view.byteLength() > buffer.length() - view.byteOffset()) {
                throw new GeometryDataException("The buffer view of an image is out of its buffer");
            }
            return new Source(buffer.fileAccess(), buffer.start() + view.byteOffset(), view.byteLength());
        }
        if (image.isDataUri()) {
            final var decoded = decodeDataUri(image.dataUriPosition(), imageFiles, imageFileAccesses);
            return new Source(decoded.fileAccess(), 0, decoded.length());
        }
        if (image.uri() == null || isRemote(image.uri())) {
            return null;
        }
        final var resolved = TextureOutput.resolveInside(file, GLTFMaterialDecoder.decode(image.uri()));
        return resolved == null ? null : new Source(fileAccessOf(resolved), 0, resolved.length());
    }

    /**
     * Closes and deletes the temporary files of the images that have been resolved.
     */
    public void releaseImages() {
        for (final var fileAccess : imageFileAccesses) {
            closeQuietly(fileAccess);
        }
        imageFileAccesses.clear();
        for (final var path : imageFiles) {
            deleteQuietly(path);
        }
        imageFiles.clear();
    }

    /**
     * Gets the temporary files that exist.
     *
     * @return paths of the temporary files of buffers and images.
     */
    public List<Path> getTemporaryPaths() {
        final var result = new ArrayList<>(temporaryFiles);
        result.addAll(imageFiles);
        return result;
    }

    /**
     * Indicates whether a URI is not a relative path (it has a scheme such as {@code http:}).
     *
     * @param uri URI to be checked.
     * @return true if it is remote.
     */
    static boolean isRemote(final String uri) {
        return SCHEME.matcher(uri).matches();
    }

    /**
     * Gets the range that holds a buffer.
     *
     * @param index index of the buffer.
     * @return source of the buffer, whose length is the declared one.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data is not available: it is remote, it is not a file inside the folder, it
     *                               is shorter than declared, or the buffer has no data.
     */
    Source buffer(final int index) throws IOException, GeometryDataException {
        final var cached = buffers.get(index);
        if (cached != null) {
            return cached;
        }
        final var buffer = document.getBuffers().get(index);
        final Source source;
        if (buffer.isDataUri()) {
            final var decoded = decodeDataUri(buffer.dataUriPosition(), temporaryFiles, null);
            checkLength(index, buffer.byteLength(), decoded.length());
            source = new Source(decoded.fileAccess(), 0, buffer.byteLength());
        } else if (buffer.uri() != null) {
            if (isRemote(buffer.uri())) {
                throw new GeometryDataException(BUFFER + index + " is remote, which is not supported");
            }
            final var resolved = TextureOutput.resolveInside(file, GLTFMaterialDecoder.decode(buffer.uri()));
            if (resolved == null) {
                throw new GeometryDataException("The file of the buffer " + index
                        + " does not exist or is not inside the folder of the file");
            }
            checkLength(index, buffer.byteLength(), resolved.length());
            source = new Source(fileAccessOf(resolved), 0, buffer.byteLength());
        } else if (index == 0 && document.getBinaryChunkStart() >= 0) {
            checkLength(index, buffer.byteLength(), document.getBinaryChunkLength());
            source = new Source(document.getFileAccess(), document.getBinaryChunkStart(), buffer.byteLength());
        } else {
            throw new GeometryDataException(BUFFER + index + " has no data");
        }
        buffers.put(index, source);
        return source;
    }

    /**
     * Decodes a {@code data:} URI by blocks to a new temporary file.
     *
     * @param position position of the URI in the document.
     * @param files    list where the path of the temporary file is recorded.
     * @param images   list where the file access to the temporary file is recorded, or null to keep it by path.
     * @return file access to the decoded data, and its length.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the URI is not valid.
     */
    private Decoded decodeDataUri(final long position, final List<Path> files,
                                  final List<AbstractFileAccess> images)
            throws IOException, GeometryDataException {
        final var path = Files.createTempFile(PREFIX, SUFFIX);
        files.add(path);
        var length = 0L;
        try (var out = Files.newOutputStream(path)) {
            final var counter = new long[1];
            document.dataUriParser(position).nextDataUri((block, blockLength) -> {
                out.write(block, 0, blockLength);
                counter[0] += blockLength;
            });
            length = counter[0];
        }
        final var fileAccess = factory.create(path.toFile());
        if (images == null) {
            fileAccesses.put(path, fileAccess);
        } else {
            images.add(fileAccess);
        }
        return new Decoded(fileAccess, length);
    }

    /**
     * Gets the file access of an external file, which is shared by the buffers that use it.
     *
     * @param resolved file.
     * @return file access.
     * @throws IOException if the file access cannot be created.
     */
    private AbstractFileAccess fileAccessOf(final File resolved) throws IOException {
        final var key = resolved.toPath().toRealPath();
        final var existing = fileAccesses.get(key);
        if (existing != null) {
            return existing;
        }
        final var created = factory.create(resolved);
        fileAccesses.put(key, created);
        return created;
    }

    /**
     * Checks that the data of a buffer is not shorter than declared.
     *
     * @param index    index of the buffer.
     * @param declared declared length.
     * @param actual   length of the data.
     * @throws GeometryDataException if it is shorter.
     */
    private static void checkLength(final int index, final long declared, final long actual)
            throws GeometryDataException {
        if (actual < declared) {
            throw new GeometryDataException("The data of the buffer " + index + " has " + actual
                    + " bytes but it declares " + declared);
        }
    }

    /**
     * Closes a file access ignoring failures.
     *
     * @param fileAccess file access to be closed.
     */
    private static void closeQuietly(final AbstractFileAccess fileAccess) {
        try {
            fileAccess.close();
        } catch (final IOException ignored) {
            // best effort: the file is deleted afterwards
        }
    }

    /**
     * Deletes a file ignoring failures.
     *
     * @param path file to be deleted.
     */
    private static void deleteQuietly(final Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (final IOException ignored) {
            // best effort
        }
    }

    /**
     * Creator of file accesses to files.
     */
    @FunctionalInterface
    public interface ReaderFactory {

        /**
         * Creates a file access.
         *
         * @param f file to be read.
         * @return file access.
         * @throws IOException if the file access cannot be created.
         */
        AbstractFileAccess create(File f) throws IOException;
    }

    /**
     * Range of bytes of a file access.
     *
     * @param fileAccess file access that holds the bytes.
     * @param start      position of the first byte.
     * @param length     number of bytes.
     */
    public record Source(AbstractFileAccess fileAccess, long start, long length) {
    }

    /**
     * Stream over a range of a file access.
     */
    public static final class RangeInputStream extends ImageInputStreamImpl {

        /**
         * Range to be read.
         */
        private final Source source;

        /**
         * Constructor.
         *
         * @param source range to be read.
         */
        public RangeInputStream(final Source source) {
            this.source = source;
        }

        /**
         * Reads a byte.
         *
         * @return the byte, or -1 at the end of the range.
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public int read() throws IOException {
            final var one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & BYTE_MASK;
        }

        /**
         * Reads bytes.
         *
         * @param b   destination.
         * @param off first position of the destination.
         * @param len maximum number of bytes.
         * @return number of bytes read, or -1 at the end of the range.
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException {
            if (len == 0) {
                return 0;
            }
            final var remaining = source.length() - streamPos;
            if (remaining <= 0) {
                return -1;
            }
            source.fileAccess().seek(source.start() + streamPos);
            final var n = source.fileAccess().read(b, off, (int) Math.min(len, remaining));
            if (n > 0) {
                streamPos += n;
                bitOffset = 0;
            }
            return n;
        }

        /**
         * Gets the length of the range.
         *
         * @return number of bytes.
         */
        @Override
        public long length() {
            return source.length();
        }
    }

    /**
     * Data decoded to a temporary file.
     *
     * @param fileAccess file access to the file.
     * @param length number of bytes.
     */
    private record Decoded(AbstractFileAccess fileAccess, long length) {
    }
}
