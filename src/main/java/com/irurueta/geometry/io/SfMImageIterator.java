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

import java.io.IOException;

/**
 * Iterator over the images of a structure-from-motion reconstruction. Images are read one at a time from the file,
 * so that millions of observations never stay in memory. It must be closed to release the file and the reader.
 */
public interface SfMImageIterator extends AutoCloseable {

    /**
     * Indicates whether there are more images.
     *
     * @return true if {@link #next()} returns another image.
     */
    boolean hasNext();

    /**
     * Reads the next image.
     *
     * @return next image.
     * @throws GeometryDataException if the file is malformed.
     * @throws IOException           if an I/O error occurs.
     */
    SfMImage next() throws GeometryDataException, IOException;

    /**
     * Releases the file and unlocks the reader.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    void close() throws IOException;
}
