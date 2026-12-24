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
 * Listener for glTF loaders. Besides the generic loader notifications, it allows glTF loaders to request files where
 * the images used by the materials are stored and to notify when the data of an image is available.
 * <p>
 * Every image used by a material is delivered once, wherever it is stored in the file (in a buffer view, in a
 * {@code data:} URI or in an external file). An image that is not in the file (a remote URL, or a file that does not
 * exist or is not inside the folder of the glTF file) is not delivered, and the texture of the material keeps its name.
 */
public interface GLTFLoaderListener extends GeometryLoaderListener {

    /**
     * Callee should create a file where the image will be stored.
     * Caller of this method will be in charge of writing the bytes of the image, as they are in the glTF file (PNG or
     * JPEG, normally), at the file returned by this method. If null is returned, the image is skipped.
     *
     * @param loader             Caller of this method.
     * @param textureId          identifier of the texture, which is the index of the image in the glTF file.
     * @param textureImageWidth  Texture image width in pixels, or -1 if it is not known.
     * @param textureImageHeight Texture image height in pixels, or -1 if it is not known.
     * @return A file where texture data will be stored.
     */
    File onTextureReceived(GLTFLoader loader, int textureId, int textureImageWidth, int textureImageHeight);

    /**
     * Indicates that texture data has been stored in provided texture file,
     * which is the one returned by {@link #onTextureReceived(GLTFLoader, int, int, int)}.
     *
     * @param loader             Caller of this method.
     * @param textureFile        File where texture data has been stored.
     * @param textureId          identifier of the texture, which is the index of the image in the glTF file.
     * @param textureImageWidth  Texture image width in pixels, or -1 if it is not known.
     * @param textureImageHeight Texture image height in pixels, or -1 if it is not known.
     * @return True to indicate that texture data is a valid image,
     * false otherwise. Returning false will halt the loading process by raising a GeometryDataException.
     * @see #onTextureReceived(GLTFLoader, int, int, int)
     */
    boolean onTextureDataAvailable(GLTFLoader loader, File textureFile, int textureId, int textureImageWidth,
                                   int textureImageHeight);
}
