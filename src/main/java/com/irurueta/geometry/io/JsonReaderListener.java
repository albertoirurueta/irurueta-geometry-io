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

/**
 * Listener for JSON loaders. Besides the generic loader notifications, it allows JSON loaders to request files
 * where embedded textures are stored, to notify when texture data is available and to notify the textures that are
 * not embedded but referenced by a remote URL or identifier.
 */
public interface JsonReaderListener extends GeometryReaderListener {

    /**
     * Callee should create a file where texture data will be stored.
     * Caller of this method will be in charge of writing the bytes of the embedded image (decoded from base64) at
     * the file returned by this method. The format of the image is the one it had when the JSON file was written.
     * If null is returned, the image is skipped.
     *
     * @param reader             Caller of this method.
     * @param textureId          internal identifier of texture.
     * @param textureImageWidth  Texture image width in pixels, or -1 if it is not known.
     * @param textureImageHeight Texture image height in pixels, or -1 if it is not known.
     * @return A file where texture data will be stored.
     */
    File onTextureReceived(JsonReader reader, int textureId, int textureImageWidth, int textureImageHeight);

    /**
     * Indicates that texture data has been stored in provided texture file,
     * which is the one returned by {@link #onTextureReceived(JsonReader, int, int, int)}.
     *
     * @param reader             Caller of this method.
     * @param textureFile        File where texture data has been stored.
     * @param textureId          id assigned to texture.
     * @param textureImageWidth  Texture image width in pixels, or -1 if it is not known.
     * @param textureImageHeight Texture image height in pixels, or -1 if it is not known.
     * @return True to indicate that texture data is a valid image,
     * false otherwise. Returning false will halt the loading process by raising a GeometryDataException.
     * @see #onTextureReceived(JsonReader, int, int, int)
     */
    boolean onTextureDataAvailable(JsonReader reader, File textureFile, int textureId, int textureImageWidth,
                                   int textureImageHeight);

    /**
     * Notifies that a texture is stored in a remote location. It is notified for every texture that has a remote
     * URL or a remote identifier, also when its image is embedded too. By default, it does nothing.
     *
     * @param reader             Caller of this method.
     * @param textureId          internal identifier of texture.
     * @param textureImageWidth  Texture image width in pixels, or -1 if it is not known.
     * @param textureImageHeight Texture image height in pixels, or -1 if it is not known.
     * @param remoteUrl          remote URL of the texture, or null if it has none.
     * @param remoteId           remote identifier of the texture, or null if it has none.
     */
    default void onRemoteTexture(final JsonReader reader, final int textureId, final int textureImageWidth,
                                 final int textureImageHeight, final String remoteUrl, final String remoteId) {
        // does nothing by default
    }
}
