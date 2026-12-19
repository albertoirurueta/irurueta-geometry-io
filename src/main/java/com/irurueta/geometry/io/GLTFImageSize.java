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

import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStreamImpl;

/**
 * Reads the size of an image from its header, without decoding it, with {@code javax.imageio}. The image is a range of
 * a reader, so images stored in a buffer, in a temporary file or in an external file are served by the same code. Only
 * the bytes that the decoder needs to read the header are read.
 */
final class GLTFImageSize {

    /**
     * Value of a size that is not known.
     */
    static final int UNKNOWN = -1;

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Not instantiable.
     */
    private GLTFImageSize() {
    }

    /**
     * Reads the size of an image.
     *
     * @param source range of bytes that holds the image.
     * @return width and height, or {@link #UNKNOWN} twice if the format is not known to {@code javax.imageio} or the
     * header cannot be read.
     */
    static int[] read(final GLTFBuffers.Source source) {
        try (var input = new RangeInputStream(source)) {
            final var readers = ImageIO.getImageReaders(input);
            while (readers.hasNext()) {
                final var size = sizeWith(readers.next(), input);
                if (size != null) {
                    return size;
                }
            }
        } catch (final IOException | RuntimeException e) {
            return unknown();
        }
        return unknown();
    }

    /**
     * Reads the size of an image with a decoder, which is disposed afterwards.
     *
     * @param imageReader decoder.
     * @param input       stream over the image.
     * @return width and height, or null if the decoder cannot read them.
     */
    private static int[] sizeWith(final ImageReader imageReader, final RangeInputStream input) {
        try {
            input.seek(0);
            imageReader.setInput(input, true, true);
            return new int[]{imageReader.getWidth(0), imageReader.getHeight(0)};
        } catch (final IOException | RuntimeException e) {
            return null;
        } finally {
            imageReader.dispose();
        }
    }

    /**
     * Gets the value of a size that is not known.
     *
     * @return width and height, both {@link #UNKNOWN}.
     */
    private static int[] unknown() {
        return new int[]{UNKNOWN, UNKNOWN};
    }

    /**
     * Stream over a range of a reader.
     */
    private static final class RangeInputStream extends ImageInputStreamImpl {

        /**
         * Range to be read.
         */
        private final GLTFBuffers.Source source;

        /**
         * Constructor.
         *
         * @param source range to be read.
         */
        RangeInputStream(final GLTFBuffers.Source source) {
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
            source.reader().seek(source.start() + streamPos);
            final var n = source.reader().read(b, off, (int) Math.min(len, remaining));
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
}
