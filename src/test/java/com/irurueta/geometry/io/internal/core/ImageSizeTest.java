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

import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.internal.gltf.GLTFBuffers;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/**
 * Unit tests for {@link ImageSize}.
 */
class ImageSizeTest {

    /**
     * Width of the images used by tests.
     */
    private static final int WIDTH = 6;

    /**
     * Height of the images used by tests.
     */
    private static final int HEIGHT = 3;

    /**
     * Number of bytes that precede the image in the file of tests.
     */
    private static final int OFFSET = 5;

    /**
     * Length of a range that is cut in the middle of the image.
     */
    private static final int CUT_LENGTH = 20;

    /**
     * Length of a range that is too short to contain an image header.
     */
    private static final int SHORT_LENGTH = 12;

    /**
     * Folder for the files that tests create.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks the size of a PNG and a JPEG image that is in the middle of a file.
     *
     * @param format name of the format of the image.
     * @throws IOException never happens.
     */
    @ParameterizedTest
    @ValueSource(strings = {"png", "jpg"})
    void read_whenImageInRange_returnsSize(final String format) throws IOException {
        final var out = new ByteArrayOutputStream();
        out.write(new byte[OFFSET]);
        ImageIO.write(new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB), format, out);
        final var bytes = out.toByteArray();
        final var file = Files.write(tempDir.resolve("image.dat"), bytes).toFile();

        try (var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            assertArrayEquals(new int[]{WIDTH, HEIGHT},
                    readRange(fileAccess, OFFSET, bytes.length - OFFSET));
        }
    }

    /**
     * Checks that the size is not known when the bytes are not an image, are empty or are cut.
     *
     * @throws IOException never happens.
     */
    @Test
    void read_whenNotAnImage_returnsUnknown() throws IOException {
        final var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB), "png", out);
        final var file = Files.write(tempDir.resolve("image.dat"), out.toByteArray()).toFile();

        try (var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var unknown = new int[]{ImageSize.UNKNOWN, ImageSize.UNKNOWN};

            assertArrayEquals(unknown, readRange(fileAccess, 1, CUT_LENGTH));
            assertArrayEquals(unknown, readRange(fileAccess, 0, 0));
            assertArrayEquals(unknown, readRange(fileAccess, 0, SHORT_LENGTH));
        }
    }

    /**
     * Checks the size of images read from a plain input stream.
     *
     * @param format name of the format of the image.
     * @throws IOException never happens.
     */
    @ParameterizedTest
    @ValueSource(strings = {"png", "jpg"})
    void read_whenPlainInputStream_returnsSize(final String format) throws IOException {
        final var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB), format, out);

        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            assertArrayEquals(new int[]{WIDTH, HEIGHT}, ImageSize.read(input));
        }
    }

    /**
     * Checks that the size is not known when a plain input stream is not an image.
     *
     * @throws IOException never happens.
     */
    @Test
    void read_whenPlainInputStreamIsNotAnImage_returnsUnknown() throws IOException {
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(new byte[]{1, 2, 3}))) {
            assertArrayEquals(new int[]{ImageSize.UNKNOWN, ImageSize.UNKNOWN}, ImageSize.read(input));
        }
    }

    /**
     * Reads the size of an image stored in a range of a file access.
     *
     * @param fileAccess file access that holds the bytes.
     * @param start      position of the first byte.
     * @param length     number of bytes.
     * @return width and height.
     * @throws IOException if an I/O error occurs.
     */
    private static int[] readRange(final MappedFileAccess fileAccess, final long start, final long length)
            throws IOException {
        try (var input = new GLTFBuffers.RangeInputStream(new GLTFBuffers.Source(fileAccess, start, length))) {
            return ImageSize.read(input);
        }
    }
}
