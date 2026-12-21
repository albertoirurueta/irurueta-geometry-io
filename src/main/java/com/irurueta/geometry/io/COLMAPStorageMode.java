/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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

/**
 * Storage modes of a COLMAP sparse model.
 * <p>
 * A model is stored in three files with the same base names: {@code cameras}, {@code images} and {@code points3D},
 * with the extension {@code .txt} (text mode) or {@code .bin} (binary mode, little endian).
 */
public enum COLMAPStorageMode {

    /**
     * Text files: {@code cameras.txt}, {@code images.txt} and {@code points3D.txt}.
     */
    TEXT(".txt"),

    /**
     * Binary little-endian files: {@code cameras.bin}, {@code images.bin} and {@code points3D.bin}.
     */
    BINARY(".bin");

    /**
     * Extension of the files of this mode, including the dot.
     */
    private final String extension;

    /**
     * Constructor.
     *
     * @param extension extension of the files, including the dot.
     */
    COLMAPStorageMode(final String extension) {
        this.extension = extension;
    }

    /**
     * Gets the extension of the files of this mode.
     *
     * @return extension, including the dot (for example {@code .txt}).
     */
    public String getExtension() {
        return extension;
    }
}
