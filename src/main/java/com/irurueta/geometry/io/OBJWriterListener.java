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
 * Listener of {@link OBJWriter}. The additional methods are only used when the writer writes to a stream, because
 * then the writer cannot decide where the material library and the textures go.
 * The writer closes the streams that it receives.
 */
public interface OBJWriterListener extends GeometryWriterListener {

    /**
     * Called when the first material is found, to get the stream where the material library (MTL) is written. The
     * contents of the library are written at the end of the writing.
     *
     * @param writer writer requesting the stream.
     * @param name   name of the library, as written by the <code>mtllib</code> statement.
     * @return stream where the library is written, or null if there is none, in which case the materials are
     * reported as lost.
     */
    OutputStream onMaterialLibraryRequested(OBJWriter writer, String name);

    /**
     * Called before any byte of the OBJ is written, to get the stream where the image of a texture is written.
     *
     * @param writer  writer requesting the stream.
     * @param texture texture whose image is going to be written.
     * @param name    name of the image, as referenced by the material library.
     * @return stream where the image is written, or null to skip it, in which case it is only referenced by name.
     */
    OutputStream onTextureRequested(OBJWriter writer, Texture texture, String name);
}
