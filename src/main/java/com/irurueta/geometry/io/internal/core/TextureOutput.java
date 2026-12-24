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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.GeometryReader;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.ThreeDSReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Decides the output name of each texture of a mesh and copies its image either to a folder (file mode) or to streams
 * supplied by the caller (stream mode).
 * <p>
 * The name is the last part of the file name of the texture, so nothing is ever written out of the target folder.
 * Textures with the same original file name share one output, different ones with the same last part get a suffix.
 * Files that already exist are never overwritten nor deleted: they are reused if they have the same contents as the
 * image, and otherwise the image gets a suffix. Names that only differ in case also get a suffix, because some file
 * systems ignore it.
 * Streams supplied by the caller are flushed but not closed.
 */
public final class TextureOutput {

    /**
     * Prefix of the name of textures that have no file name.
     */
    private static final String UNNAMED_PREFIX = "texture_";

    /**
     * Prefix of the key of textures that have no file name.
     */
    private static final String ID_KEY_PREFIX = "#";

    /**
     * Replacement of control characters in names.
     */
    private static final char REPLACEMENT = '_';

    /**
     * Highest code of control characters.
     */
    private static final char LAST_CONTROL = 0x1F;

    /**
     * Code of the delete control character.
     */
    private static final char DELETE = 0x7F;

    /**
     * Size of the buffer used to copy images.
     */
    private static final int COPY_BUFFER_SIZE = 64 * 1024;

    /**
     * Number of bytes of the image inspected to find its type.
     */
    private static final int HEADER_LENGTH = 8;

    /**
     * Signature of PNG images.
     */
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G'};

    /**
     * Signature of JPEG images.
     */
    private static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    /**
     * Signature of GIF images.
     */
    private static final byte[] GIF_SIGNATURE = {'G', 'I', 'F', '8'};

    /**
     * Signature of BMP images.
     */
    private static final byte[] BMP_SIGNATURE = {'B', 'M'};

    /**
     * Extension of PNG images.
     */
    private static final String PNG_EXTENSION = ".png";

    /**
     * Extension of JPEG images.
     */
    private static final String JPEG_EXTENSION = ".jpg";

    /**
     * Other usual extension of JPEG images.
     */
    private static final String JPEG_LONG_EXTENSION = ".jpeg";

    /**
     * Folder where images are written, or null in stream mode.
     */
    private final File folder;

    /**
     * Supplier of the streams in stream mode, or null in file mode.
     */
    private final StreamSupplier supplier;

    /**
     * Output name of each texture key.
     */
    private final Map<String, String> namesByKey = new HashMap<>();

    /**
     * Output names already taken, in lower case.
     */
    private final Set<String> usedNames = new HashSet<>();

    /**
     * Files created by this object.
     */
    private final Map<String, File> createdFiles = new HashMap<>();

    /**
     * True if the names of the images must have the extension of their contents.
     */
    private boolean imageExtensions;

    /**
     * Creates an output that writes images into a folder.
     *
     * @param folder folder where images are written.
     */
    public TextureOutput(final File folder) {
        this.folder = folder.getAbsoluteFile();
        this.supplier = null;
    }

    /**
     * Creates an output that writes each image to a stream supplied by the caller.
     *
     * @param supplier supplier of the stream of each output name.
     */
    public TextureOutput(final StreamSupplier supplier) {
        this.folder = null;
        this.supplier = supplier;
    }

    /**
     * Makes the names of the images registered from now on have the extension of their contents, for formats whose
     * tools choose how to read an image by its extension. An extension that only differs in case is kept when images
     * are written into a folder, as the same file can already be there, and is written in lower case otherwise.
     */
    public void useImageExtensions() {
        imageExtensions = true;
    }

    /**
     * Gets the output name of a texture.
     *
     * @param texture texture to be named.
     * @return name used by the output, the original name with its folders when the image has not been written, or null
     * if it has no name.
     */
    public String nameOf(final Texture texture) {
        final var registered = namesByKey.get(keyOf(texture));
        if (registered != null) {
            return registered;
        }
        final var original = texture.isFileNameAvailable() ? texture.getFileName() : null;
        return original != null && lastPart(original) != null ? clean(original) : null;
    }

    /**
     * Registers a texture, copying its image if it has one and it was not copied yet.
     *
     * @param texture texture to be written.
     * @param image   image of the texture, or null if it is not available, in which case only the original name is
     *                kept as a reference.
     * @return name of the texture in the output, or null if it has none.
     * @throws IOException if the image cannot be copied.
     */
    public String register(final Texture texture, final File image) throws IOException {
        final var key = keyOf(texture);
        final var existing = namesByKey.get(key);
        if (existing != null) {
            return existing;
        }
        if (image == null) {
            return nameOf(texture);
        }

        final var base = baseNameOf(texture, image);
        final var name = uniqueName(base, image);
        usedNames.add(name.toLowerCase(Locale.ROOT));
        namesByKey.put(key, name);
        copy(name, image);
        return name;
    }

    /**
     * Deletes the images created by this object that no material uses. Does nothing in stream mode.
     *
     * @param inUse names of the textures that are used.
     */
    public void deleteUnused(final Set<String> inUse) {
        final var iterator = createdFiles.entrySet().iterator();
        while (iterator.hasNext()) {
            final var entry = iterator.next();
            if (!inUse.contains(entry.getKey())) {
                try {
                    Files.deleteIfExists(entry.getValue().toPath());
                } catch (final IOException ignored) {
                    // best effort: an image that cannot be deleted stays as an unused file
                }
                iterator.remove();
            }
        }
    }

    /**
     * Finds the image of a texture in the folder of the source file of a reader. The image is only returned if it is
     * a file that stays inside that folder, so a mesh cannot make a writer copy other files of the disk.
     *
     * @param reader  reader of the source mesh, or null.
     * @param source  source file of the reader, or null if it has none.
     * @param texture texture to be found.
     * @return image file, or null if not found or outside the folder of the source file.
     */
    public static File findImage(final GeometryReader reader, final File source, final Texture texture) {
        if (source == null || !texture.isFileNameAvailable()) {
            return null;
        }
        final var exact = resolveInside(source, texture.getFileName());
        if (exact != null || !(reader instanceof ThreeDSReader)) {
            return exact;
        }
        return findIgnoringCase(source, texture.getFileName());
    }

    /**
     * Finds a file named by a relative path, which must be in the folder of a source file or below it, after resolving
     * symbolic links.
     *
     * @param source source file, whose folder confines the search.
     * @param path   relative path of the file to be found. Both kinds of separators are accepted.
     * @return file, or null if it does not exist, is not a regular file or is outside the folder of the source file.
     */
    public static File resolveInside(final File source, final String path) {
        try {
            final var folder = source.getAbsoluteFile().getParentFile().toPath().toRealPath();
            final var candidate = folder.resolve(path.replace('\\', '/')).normalize();
            if (!candidate.startsWith(folder) || !Files.isRegularFile(candidate)) {
                return null;
            }
            final var real = candidate.toRealPath();
            return real.startsWith(folder) ? candidate.toFile() : null;
        } catch (final IOException | RuntimeException ex) {
            return null;
        }
    }

    /**
     * Finds the extension of an image from its first bytes.
     *
     * @param image image file.
     * @return ".png", ".jpg", ".gif", ".bmp", or an empty string if the type is unknown or it cannot be read.
     */
    public static String extensionOf(final File image) {
        final var header = new byte[HEADER_LENGTH];
        var length = 0;
        try (var input = new FileInputStream(image)) {
            length = input.readNBytes(header, 0, HEADER_LENGTH);
        } catch (final IOException ex) {
            return "";
        }
        if (startsWith(header, length, PNG_SIGNATURE)) {
            return PNG_EXTENSION;
        }
        if (startsWith(header, length, JPEG_SIGNATURE)) {
            return JPEG_EXTENSION;
        }
        if (startsWith(header, length, GIF_SIGNATURE)) {
            return ".gif";
        }
        if (startsWith(header, length, BMP_SIGNATURE)) {
            return ".bmp";
        }
        return "";
    }

    /**
     * Checks whether the header read from an image starts with a signature.
     *
     * @param header    bytes read.
     * @param length    number of valid bytes in the header.
     * @param signature expected signature.
     * @return true if the header starts with the signature.
     */
    private static boolean startsWith(final byte[] header, final int length, final byte[] signature) {
        return length >= signature.length
                && Arrays.equals(header, 0, signature.length, signature, 0, signature.length);
    }

    /**
     * Finds the only regular file in the folder of a source file whose name equals the given one ignoring case. 3DS
     * files store 8.3 names, usually in upper case, which may differ in case from the image on disk.
     *
     * @param source source file, whose folder is searched (subfolders are not).
     * @param name   name of the file to be found.
     * @return the file, or null if there is none or more than one match.
     */
    private static File findIgnoringCase(final File source, final String name) {
        final var names = source.getAbsoluteFile().getParentFile().list();
        if (names == null || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
            return null;
        }
        String match = null;
        for (final var candidate : names) {
            if (candidate.equalsIgnoreCase(name)) {
                if (match != null) {
                    return null;
                }
                match = candidate;
            }
        }
        return match != null ? resolveInside(source, match) : null;
    }

    /**
     * Gets the key that identifies the original image of a texture.
     *
     * @param texture texture.
     * @return its file name, or its id when it has no file name.
     */
    private static String keyOf(final Texture texture) {
        return texture.isFileNameAvailable() ? texture.getFileName() : ID_KEY_PREFIX + texture.getId();
    }

    /**
     * Gets the last part of a path, with control characters replaced.
     *
     * @param path path using either separator.
     * @return last part, or null if there is none.
     */
    private static String lastPart(final String path) {
        final var index = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        final var result = clean(path.substring(index + 1));
        return result.isEmpty() || ".".equals(result) || "..".equals(result) ? null : result;
    }

    /**
     * Replaces the control characters of a name.
     *
     * @param name name to be cleaned.
     * @return clean name.
     */
    private static String clean(final String name) {
        final var builder = new StringBuilder(name.length());
        for (var i = 0; i < name.length(); i++) {
            final var c = name.charAt(i);
            builder.append(c <= LAST_CONTROL || c == DELETE ? REPLACEMENT : c);
        }
        return builder.toString();
    }

    /**
     * Gets the name wanted for a texture before resolving conflicts.
     *
     * @param texture texture.
     * @param image   image of the texture.
     * @return wanted name.
     */
    private String baseNameOf(final Texture texture, final File image) {
        final var named = texture.isFileNameAvailable() ? lastPart(texture.getFileName()) : null;
        if (named == null) {
            return UNNAMED_PREFIX + texture.getId() + extensionOf(image);
        }
        return imageExtensions ? withImageExtension(named, extensionOf(image)) : named;
    }

    /**
     * Gives a name the extension of an image.
     *
     * @param name      original name.
     * @param extension extension of the contents of the image, or empty if they are not known.
     * @return the name, if it has the right extension. Otherwise, a PNG or JPEG extension that does not match the
     * contents is replaced, and the right one is added after any other.
     */
    private String withImageExtension(final String name, final String extension) {
        final var dot = name.lastIndexOf('.');
        final var current = dot > 0 ? name.substring(dot).toLowerCase(Locale.ROOT) : "";
        if (extension.isEmpty()) {
            return name;
        }
        if (current.equals(extension) || JPEG_LONG_EXTENSION.equals(current) && JPEG_EXTENSION.equals(extension)) {
            return folder != null ? name : name.substring(0, dot) + current;
        }
        final var isImage = PNG_EXTENSION.equals(current) || JPEG_EXTENSION.equals(current)
                || JPEG_LONG_EXTENSION.equals(current);
        return (isImage ? name.substring(0, dot) : name) + extension;
    }

    /**
     * Finds a name that is not taken by another texture, nor by a file with other contents.
     *
     * @param base  wanted name.
     * @param image image to be written.
     * @return unique name.
     */
    private String uniqueName(final String base, final File image) {
        final var dot = base.lastIndexOf('.');
        final var stem = dot > 0 ? base.substring(0, dot) : base;
        final var extension = dot > 0 ? base.substring(dot) : "";
        var name = base;
        var suffix = 0;
        while (isTaken(name, image)) {
            suffix++;
            name = stem + "_" + suffix + extension;
        }
        return name;
    }

    /**
     * Indicates whether a name cannot be used for an image.
     *
     * @param name  name to be checked.
     * @param image image to be written.
     * @return true if used by another texture or by an existing file with other contents.
     */
    private boolean isTaken(final String name, final File image) {
        if (usedNames.contains(name.toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (folder == null) {
            return false;
        }
        final var target = new File(folder, name);
        return target.exists() && !hasSameContents(target, image);
    }

    /**
     * Checks whether two files have the same contents.
     *
     * @param a first file.
     * @param b second file.
     * @return true if contents are equal, false if not or if they cannot be compared.
     */
    private static boolean hasSameContents(final File a, final File b) {
        try {
            return Files.mismatch(a.toPath(), b.toPath()) < 0L;
        } catch (final IOException ex) {
            return false;
        }
    }

    /**
     * Copies an image to its output. An existing file is kept, as its name is only used if it has the same contents. If
     * the copy fails, the incomplete file is deleted.
     *
     * @param name  output name.
     * @param image image to be copied.
     * @throws IOException if the image cannot be copied.
     */
    private void copy(final String name, final File image) throws IOException {
        if (supplier != null) {
            final var output = supplier.open(name);
            if (output != null) {
                copyTo(image, output);
                output.flush();
            }
            return;
        }
        final var target = new File(folder, name);
        if (target.exists()) {
            return;
        }
        try (var output = new FileOutputStream(target)) {
            copyTo(image, output);
        } catch (final IOException ex) {
            Files.deleteIfExists(target.toPath());
            throw ex;
        }
        createdFiles.put(name, target);
    }

    /**
     * Copies the bytes of a file to a stream.
     *
     * @param image  image to be copied.
     * @param output destination.
     * @throws IOException if an I/O error occurs.
     */
    private static void copyTo(final File image, final OutputStream output) throws IOException {
        try (InputStream input = new FileInputStream(image)) {
            final var buffer = new byte[COPY_BUFFER_SIZE];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                output.write(buffer, 0, read);
            }
        }
    }

    /**
     * Supplier of the streams where images are written in stream mode.
     */
    @FunctionalInterface
    public interface StreamSupplier {

        /**
         * Opens the stream of an image.
         *
         * @param name output name of the image.
         * @return stream where the image is written, flushed but not closed by the caller, or null to skip it.
         * @throws IOException if the stream cannot be opened.
         */
        OutputStream open(String name) throws IOException;
    }
}
