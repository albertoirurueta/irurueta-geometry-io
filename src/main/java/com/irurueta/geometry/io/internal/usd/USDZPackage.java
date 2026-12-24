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
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * Reads a USDZ package: a ZIP file whose first entry is the root layer and whose other entries are the images and the
 * layers that it uses. Only entries that are stored or deflated are readable, which is what the JDK supports.
 * <p>
 * A package is recognised by the signature of a ZIP file and by a first entry whose name has the extension of a USD
 * layer ({@code .usda}, {@code .usdc} or {@code .usd}).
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
     * Indicates whether a name has the extension of a layer.
     *
     * @param name name of an entry.
     * @return true if it is the name of a layer.
     */
    private static boolean isLayerName(final String name) {
        final var lower = name.toLowerCase(Locale.ROOT);
        return Arrays.stream(LAYER_EXTENSIONS).anyMatch(lower::endsWith);
    }
}
