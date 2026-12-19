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

import java.io.OutputStream;

/**
 * Listener of {@link GLTFWriter}. The additional methods are only used when the writer writes to a stream in
 * {@link GLTFStorageMode#SEPARATE} mode, because then the writer cannot decide where the {@code .bin} files and the
 * images go. The writer closes the streams that it receives.
 */
public interface GLTFWriterListener extends GeometryWriterListener {

    /**
     * Called when a buffer is started, to get the stream where its {@code .bin} data is written. The first buffer is
     * requested before any data is written, and another one is requested when a buffer would exceed 1 GiB.
     *
     * @param writer writer requesting the stream.
     * @param name   name of the buffer, as referenced by the {@code uri} of the glTF document.
     * @return stream where the buffer is written. Returning null makes the writing fail.
     */
    OutputStream onBufferRequested(GLTFWriter writer, String name);

    /**
     * Called when the image of a texture is going to be written, to get the stream where it is written.
     *
     * @param writer  writer requesting the stream.
     * @param texture texture whose image is going to be written.
     * @param name    name of the image, as referenced by the {@code uri} of the glTF document.
     * @return stream where the image is written, or null to skip it, in which case the textures that use it are
     * reported as lost.
     */
    OutputStream onTextureRequested(GLTFWriter writer, Texture texture, String name);
}
