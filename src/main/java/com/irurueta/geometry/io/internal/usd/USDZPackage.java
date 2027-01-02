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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.Closeable;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * Reads a USDZ package: a ZIP file whose first entry is the root layer and whose other entries are the images and the
 * layers that it uses. Only entries that are stored or deflated are readable, which is what the JDK supports.
 * <p>
 * A package is recognised by the signature of a ZIP file and by a first entry whose name has the extension of a USD
 * layer ({@code .usda}, {@code .usdc} or {@code .usd}).
 * <p>
 * A layer that needs random access (USDC) is given by {@link #rootLayer()} as a range of a file.
 */
public final class USDZPackage implements Closeable {

    /**
     * Length of the signature of a ZIP file.
     */
    private static final int SIGNATURE_LENGTH = 4;

    /**
     * Signature of the first local header of a ZIP file.
     */
    private static final byte[] SIGNATURE_LOCAL = {'P', 'K', 3, 4};

    /**
     * Extensions of the layers, in lower case.
     */
    private static final String[] LAYER_EXTENSIONS = {".usda", ".usdc", ".usd"};

    /**
     * Separator of the segments of an asset path.
     */
    private static final String SEPARATOR = "/";

    /**
     * Segment of a path that refers to the current folder.
     */
    private static final String CURRENT = ".";

    /**
     * Length of the fixed part of a local header.
     */
    private static final int LOCAL_HEADER_LENGTH = 30;

    /**
     * Position of the flags in a local header.
     */
    private static final int FLAGS_OFFSET = 6;

    /**
     * Position of the compression method in a local header.
     */
    private static final int METHOD_OFFSET = 8;

    /**
     * Position of the compressed size in a local header.
     */
    private static final int COMPRESSED_SIZE_OFFSET = 18;

    /**
     * Position of the uncompressed size in a local header.
     */
    private static final int SIZE_OFFSET = 22;

    /**
     * Position of the length of the name in a local header.
     */
    private static final int NAME_LENGTH_OFFSET = 26;

    /**
     * Position of the length of the extra field in a local header.
     */
    private static final int EXTRA_LENGTH_OFFSET = 28;

    /**
     * Flags with which the data of an entry is not its bytes, or its size is not in the local header: encryption and
     * data descriptor.
     */
    private static final int UNUSABLE_FLAGS = 0x0009;

    /**
     * Mask of an unsigned 16-bit integer.
     */
    private static final int SHORT_MASK = 0xFFFF;

    /**
     * Mask of an unsigned 32-bit integer.
     */
    private static final long INT_MASK = 0xFFFFFFFFL;

    /**
     * Prefix of the temporary copy of the root layer, which is that of the other temporary files of a reading.
     */
    private static final String TEMPORARY_PREFIX = "irurueta-json-usd-root-";

    /**
     * Number of bytes that are copied at once.
     */
    private static final int COPY_BLOCK_SIZE = 64 * 1024;

    /**
     * File of the package.
     */
    private final File file;

    /**
     * Underlying ZIP file.
     */
    private final ZipFile zip;

    /**
     * Name of the first entry.
     */
    private final String rootName;

    /**
     * Constructor.
     *
     * @param file file of the package.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the file is not a ZIP file or its first entry is not a layer.
     */
    public USDZPackage(final File file) throws IOException, GeometryDataException {
        this.file = file;
        try {
            zip = new ZipFile(file);
        } catch (final ZipException e) {
            throw new GeometryDataException("The file is not a valid USDZ package: " + e.getMessage());
        }
        try {
            final var entries = zip.entries();
            if (!entries.hasMoreElements()) {
                throw new GeometryDataException("The USDZ package is empty");
            }
            rootName = entries.nextElement().getName();
            if (!isLayerName(rootName)) {
                throw new GeometryDataException("The first entry of the USDZ package is not a USD layer: " + rootName);
            }
        } catch (final GeometryDataException | RuntimeException e) {
            zip.close();
            throw e;
        }
    }

    /**
     * Closes the ZIP file.
     *
     * @throws IOException if it cannot be closed.
     */
    @Override
    public void close() throws IOException {
        zip.close();
    }

    /**
     * Indicates whether a file looks like a USDZ package: a ZIP file whose first entry is a USD layer.
     *
     * @param file file to be checked.
     * @return true if it is a package, false otherwise or if it cannot be read.
     */
    public static boolean isPackage(final File file) {
        if (file == null || !isZip(file)) {
            return false;
        }
        try (var pkg = new USDZPackage(file)) {
            return pkg.rootName != null;
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Opens the root layer.
     *
     * @return stream with the bytes of the layer, to be closed by the caller.
     * @throws IOException if the entry cannot be read.
     */
    public InputStream openRoot() throws IOException {
        return zip.getInputStream(zip.getEntry(rootName));
    }

    /**
     * Gives the root layer as a range of a file, to read it with random access. When the entry is stored and its local
     * header agrees with the directory of the package, the range is part of the package. Otherwise (e.g. the entry is
     * deflated) the layer is copied to a temporary file, which is deleted when the returned object is closed, and at
     * once if this method fails.
     *
     * @return range with the layer, to be closed by the caller.
     * @throws IOException           if the package cannot be read or the temporary file cannot be written.
     * @throws GeometryDataException if the data of the entry is corrupt.
     */
    public Layer rootLayer() throws IOException, GeometryDataException {
        final var entry = zip.getEntry(rootName);
        final var offset = storedOffset(entry);
        return offset >= 0 ? new Layer(file.toPath(), offset, entry.getSize(), false) : copyRoot(entry);
    }

    /**
     * Gets the uncompressed size of the root layer.
     *
     * @return size in bytes, or -1 if it is not known.
     */
    public long getRootSize() {
        return zip.getEntry(rootName).getSize();
    }

    /**
     * Indicates whether the package has a file.
     *
     * @param path asset path, relative to the root of the package.
     * @return true if it has a regular file with that path.
     */
    public boolean has(final String path) {
        final var entry = zip.getEntry(normalize(path));
        return entry != null && !entry.isDirectory();
    }

    /**
     * Opens a file of the package.
     *
     * @param path asset path, relative to the root of the package.
     * @return stream with its bytes, to be closed by the caller.
     * @throws IOException if the file does not exist or cannot be read.
     */
    public InputStream open(final String path) throws IOException {
        final var entry = zip.getEntry(normalize(path));
        if (entry == null) {
            throw new IOException("Missing " + path);
        }
        return zip.getInputStream(entry);
    }

    /**
     * Indicates whether a file starts with the signature of a ZIP file.
     *
     * @param file file to be checked.
     * @return true if it has the signature.
     */
    public static boolean isZip(final File file) {
        try (var in = new FileInputStream(file)) {
            return Arrays.equals(in.readNBytes(SIGNATURE_LENGTH), SIGNATURE_LOCAL);
        } catch (final IOException e) {
            return false;
        }
    }

    /**
     * Normalizes the asset path of an image of a layer: backslashes are separators, and the segments {@code .} are
     * removed.
     *
     * @param path asset path.
     * @return the normalized path, which has no leading {@code ./}.
     */
    static String normalize(final String path) {
        final var segments = path.replace('\\', '/').split(SEPARATOR);
        final var result = new StringBuilder();
        for (final var segment : segments) {
            if (segment.isEmpty() || CURRENT.equals(segment)) {
                continue;
            }
            if (result.length() > 0) {
                result.append(SEPARATOR);
            }
            result.append(segment);
        }
        return result.toString();
    }

    /**
     * Gets the name of the first entry, which is the root layer.
     *
     * @return entry name.
     */
    String getRootName() {
        return rootName;
    }

    /**
     * Finds where the bytes of a stored entry start in the package, which the JDK does not tell. The root layer is the
     * first entry, so its local header is expected at the start of the file.
     *
     * @param entry entry of the root layer.
     * @return position of its first byte, or -1 if the entry is not stored or its local header does not agree with the
     * directory of the package.
     * @throws IOException if the package cannot be read.
     */
    private long storedOffset(final ZipEntry entry) throws IOException {
        final var name = rootName.getBytes(StandardCharsets.UTF_8);
        final var size = entry.getSize();
        if (entry.getMethod() != ZipEntry.STORED || size < 0) {
            return -1;
        }
        try (var in = new RandomAccessFile(file, "r")) {
            final var bytes = new byte[LOCAL_HEADER_LENGTH + name.length];
            if (in.length() < bytes.length) {
                return -1;
            }
            in.readFully(bytes);
            final var header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            if (!Arrays.equals(bytes, 0, SIGNATURE_LENGTH, SIGNATURE_LOCAL, 0, SIGNATURE_LENGTH)
                    || (header.getShort(FLAGS_OFFSET) & UNUSABLE_FLAGS) != 0
                    || header.getShort(METHOD_OFFSET) != ZipEntry.STORED
                    || (header.getInt(COMPRESSED_SIZE_OFFSET) & INT_MASK) != size
                    || (header.getInt(SIZE_OFFSET) & INT_MASK) != size
                    || (header.getShort(NAME_LENGTH_OFFSET) & SHORT_MASK) != name.length
                    || !Arrays.equals(bytes, LOCAL_HEADER_LENGTH, bytes.length, name, 0, name.length)) {
                return -1;
            }
            final long start = (long) bytes.length + (header.getShort(EXTRA_LENGTH_OFFSET) & SHORT_MASK);
            return size <= in.length() - start ? start : -1;
        }
    }

    /**
     * Copies the root layer to a temporary file. At most the declared size is written, so that the disk used is the one
     * that the package declares.
     *
     * @param entry entry of the root layer.
     * @return range with the whole temporary file.
     * @throws IOException           if the package cannot be read or the temporary file cannot be written.
     * @throws GeometryDataException if the data of the entry is corrupt or does not have its declared size.
     */
    private Layer copyRoot(final ZipEntry entry) throws IOException, GeometryDataException {
        final var copy = Files.createTempFile(TEMPORARY_PREFIX, USDFormat.EXTENSION_USDC);
        var completed = false;
        try {
            var length = 0L;
            try (var in = zip.getInputStream(entry); var out = Files.newOutputStream(copy)) {
                final var block = new byte[COPY_BLOCK_SIZE];
                int read;
                while (length <= entry.getSize() && (read = in.read(block)) >= 0) {
                    length += read;
                    if (length <= entry.getSize()) {
                        out.write(block, 0, read);
                    }
                }
            } catch (final ZipException | EOFException e) {
                throw new GeometryDataException("The USDZ package is corrupt: " + e.getMessage(), e);
            }
            if (length != entry.getSize()) {
                throw new GeometryDataException("The size of the layer of the USDZ package is not the declared one: "
                        + entry.getSize());
            }
            completed = true;
            return new Layer(copy, 0, length, true);
        } finally {
            if (!completed) {
                Files.deleteIfExists(copy);
            }
        }
    }

    /**
     * Indicates whether a name has the extension of a layer.
     *
     * @param name name of an entry.
     * @return true if it is the name of a layer.
     */
    private static boolean isLayerName(final String name) {
        final var lower = name.toLowerCase(Locale.ROOT);
        return Arrays.stream(LAYER_EXTENSIONS).anyMatch(lower::endsWith);
    }

    /**
     * Range of a file that holds a layer.
     *
     * @param file      file that contains the layer.
     * @param offset    position of the first byte of the layer in the file.
     * @param length    number of bytes of the layer.
     * @param temporary true if the file is a temporary copy, which is deleted when closing.
     */
    public record Layer(Path file, long offset, long length, boolean temporary) implements Closeable {

        /**
         * Deletes the file if it is a temporary copy.
         *
         * @throws IOException if it cannot be deleted.
         */
        @Override
        public void close() throws IOException {
            if (temporary) {
                Files.deleteIfExists(file);
            }
        }
    }
}
