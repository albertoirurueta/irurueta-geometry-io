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
import java.util.Map;
import java.util.Set;

/**
 * Decides the output name of each texture of a mesh and copies its image either to a folder (file mode) or to streams
 * supplied by the caller (stream mode).
 * <p>
 * The name is the last part of the file name of the texture, so nothing is ever written out of the target folder.
 * Textures with the same original file name share one output, different ones with the same last part get a suffix.
 * Images of the source mesh are never overwritten.
 * Streams supplied by the caller are flushed but not closed.
 */
final class TextureOutput {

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
     * Folder where images are written, or null in stream mode.
     */
    private final File folder;

    /**
     * Source mesh, or null when unknown.
     */
    private final File sourceFile;

    /**
     * Supplier of the streams in stream mode, or null in file mode.
     */
    private final StreamSupplier supplier;

    /**
     * Output name of each texture key.
     */
    private final Map<String, String> namesByKey = new HashMap<>();

    /**
     * Output names already taken.
     */
    private final Set<String> usedNames = new HashSet<>();

    /**
     * Files created by this object.
     */
    private final Map<String, File> createdFiles = new HashMap<>();

    /**
     * Creates an output that writes images into a folder.
     *
     * @param folder     folder where images are written.
     * @param sourceFile source mesh whose own files must not be overwritten, or null if unknown.
     */
    TextureOutput(final File folder, final File sourceFile) {
        this.folder = folder.getAbsoluteFile();
        this.sourceFile = sourceFile != null ? sourceFile.getAbsoluteFile() : null;
        this.supplier = null;
    }

    /**
     * Creates an output that writes each image to a stream supplied by the caller.
     *
     * @param supplier supplier of the stream of each output name.
     */
    TextureOutput(final StreamSupplier supplier) {
        this.folder = null;
        this.sourceFile = null;
        this.supplier = supplier;
    }

    /**
     * Gets the output name of a texture.
     *
     * @param texture texture to be named.
     * @return name used by the output, the original name when the texture has no image, or null if it has no name.
     */
    String nameOf(final Texture texture) {
        final var registered = namesByKey.get(keyOf(texture));
        if (registered != null) {
            return registered;
        }
        return texture.isFileNameAvailable() ? lastPart(texture.getFileName()) : null;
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
    String register(final Texture texture, final File image) throws IOException {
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
        usedNames.add(name);
        namesByKey.put(key, name);
        copy(name, image);
        return name;
    }

    /**
     * Deletes the images created by this object that no material uses. Does nothing in stream mode.
     *
     * @param inUse names of the textures that are used.
     */
    void deleteUnused(final Set<String> inUse) {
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
     * Finds the image of a texture in the folder of the source file of a loader. The image is only returned if it is
     * a file that stays inside that folder, so a mesh cannot make a writer copy other files of the disk.
     *
     * @param loader  loader of the source mesh.
     * @param texture texture to be found.
     * @return image file, or null if not found or outside the folder of the source file.
     */
    static File findImage(final Loader loader, final Texture texture) {
        if (loader == null || loader.file == null || !texture.isFileNameAvailable()) {
            return null;
        }
        try {
            final var folder = loader.file.getAbsoluteFile().getParentFile().toPath().toRealPath();
            final var path = texture.getFileName().replace('\\', '/');
            final var candidate = folder.resolve(path).normalize();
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
    static String extensionOf(final File image) {
        final var header = new byte[HEADER_LENGTH];
        var length = 0;
        try (var input = new FileInputStream(image)) {
            length = input.readNBytes(header, 0, HEADER_LENGTH);
        } catch (final IOException ex) {
            return "";
        }
        if (startsWith(header, length, PNG_SIGNATURE)) {
            return ".png";
        }
        if (startsWith(header, length, JPEG_SIGNATURE)) {
            return ".jpg";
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
        final var part = path.substring(index + 1);
        final var builder = new StringBuilder(part.length());
        for (var i = 0; i < part.length(); i++) {
            final var c = part.charAt(i);
            builder.append(c <= LAST_CONTROL || c == DELETE ? REPLACEMENT : c);
        }
        final var result = builder.toString();
        return result.isEmpty() || ".".equals(result) || "..".equals(result) ? null : result;
    }

    /**
     * Gets the name wanted for a texture before resolving conflicts.
     *
     * @param texture texture.
     * @param image   image of the texture.
     * @return wanted name.
     */
    private static String baseNameOf(final Texture texture, final File image) {
        final var named = texture.isFileNameAvailable() ? lastPart(texture.getFileName()) : null;
        return named != null ? named : UNNAMED_PREFIX + texture.getId() + extensionOf(image);
    }

    /**
     * Finds a name that is not taken by another texture, nor by another file of the source mesh.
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
     * @return true if used by another texture or an existing file of the source mesh.
     */
    private boolean isTaken(final String name, final File image) {
        if (usedNames.contains(name)) {
            return true;
        }
        if (folder == null) {
            return false;
        }
        final var target = new File(folder, name);
        return target.exists() && !isSameFile(target, image) && isInSourceFolder();
    }

    /**
     * Indicates whether the output folder is the folder of the source mesh, whose files must not be overwritten.
     *
     * @return true if the folders are the same.
     */
    private boolean isInSourceFolder() {
        return sourceFile != null && isSameFile(folder, sourceFile.getParentFile());
    }

    /**
     * Checks whether two paths are the same file.
     *
     * @param a first path.
     * @param b second path.
     * @return true if they are the same file.
     */
    private static boolean isSameFile(final File a, final File b) {
        try {
            return Files.isSameFile(a.toPath(), b.toPath());
        } catch (final IOException ex) {
            return a.getAbsoluteFile().toPath().normalize().equals(b.getAbsoluteFile().toPath().normalize());
        }
    }

    /**
     * Copies an image to its output.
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
        if (target.exists() && isSameFile(target, image)) {
            return;
        }
        try (var output = new FileOutputStream(target)) {
            copyTo(image, output);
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
    interface StreamSupplier {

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
