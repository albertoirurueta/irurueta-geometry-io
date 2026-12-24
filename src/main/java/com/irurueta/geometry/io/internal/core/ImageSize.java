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

import com.irurueta.geometry.io.internal.gltf.GLTFBuffers;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Reads the size of an image from its header, without decoding it, with {@code javax.imageio}. The image is any
 * {@link ImageInputStream}, so images stored in a range of a file access (see {@link GLTFBuffers.RangeInputStream}), in
 * a ZIP entry or in a plain {@link java.io.InputStream} are served by the same code. Only the bytes that the decoder
 * needs to read the header are read.
 */
public final class ImageSize {

    /**
     * Value of a size that is not known.
     */
    static final int UNKNOWN = -1;

    /**
     * Not instantiable.
     */
    private ImageSize() {
    }

    /**
     * Reads the size of an image.
     *
     * @param input stream positioned at the start of the image. It is not closed.
     * @return width and height, or {@link #UNKNOWN} twice if the format is not known to {@code javax.imageio} or the
     * header cannot be read.
     */
    public static int[] read(final ImageInputStream input) {
        try {
            final var readers = ImageIO.getImageReaders(input);
            while (readers.hasNext()) {
                final var size = sizeWith(readers.next(), input);
                if (size != null) {
                    return size;
                }
            }
        } catch (final RuntimeException e) {
            return unknown();
        }
        return unknown();
    }

    /**
     * Reads the size of an image stored next to a model file: the name as stored, or its last segment, in the
     * directory of the model.
     *
     * @param modelFile file of the model.
     * @param name      name of the image as stored in the model.
     * @return width and height, or zeros when the image is not found or its size cannot be read.
     */
    public static int[] readNextTo(final File modelFile, final String name) {
        final var directory = modelFile.getAbsoluteFile().getParentFile();
        final var candidates = new File[]{new File(directory, name), new File(directory, new File(name).getName())};
        for (final var candidate : candidates) {
            if (candidate.isFile()) {
                try (var input = ImageIO.createImageInputStream(candidate)) {
                    final var size = input != null ? read(input) : null;
                    if (size != null && size[0] > 0 && size[1] > 0) {
                        return size;
                    }
                } catch (final IOException e) {
                    // the size of this image is not known
                    return new int[]{0, 0};
                }
            }
        }
        return new int[]{0, 0};
    }

    /**
     * Reads the size of an image with a decoder, which is disposed afterwards.
     *
     * @param imageReader decoder.
     * @param input       stream over the image.
     * @return width and height, or null if the decoder cannot read them.
     */
    private static int[] sizeWith(final ImageReader imageReader, final ImageInputStream input) {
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
}
