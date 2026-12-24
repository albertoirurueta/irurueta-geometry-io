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
 * Listener for USDZ loaders. Besides the generic loader notifications, it allows USDZ loaders to request files where
 * the images used by the materials are stored and to notify when the data of an image is available.
 * <p>
 * Every image used by a texture is delivered once, even when several textures refer to it. An image that is not in the
 * package (or next to the layer, for a plain layer) is not delivered. The name of the {@code Texture} of the chunks is
 * the asset path of its image as the layer writes it (for example {@code textures/a.png}), and its identifier is the
 * one of the image.
 */
public interface USDZLoaderListener extends GeometryLoaderListener {

    /**
     * Callee should create a file where the image will be stored.
     * Caller of this method will be in charge of writing the bytes of the image, as they are in the package or on the
     * disk (PNG or JPEG), at the file returned by this method. If null is returned, the image is skipped.
     *
     * @param loader             Caller of this method.
     * @param textureId          identifier of the image, which is its position among the images used, in the order of
     *                           the layer.
     * @param textureImageWidth  Texture image width in pixels, or -1 if it is not known.
     * @param textureImageHeight Texture image height in pixels, or -1 if it is not known.
     * @return A file where texture data will be stored.
     */
    File onTextureReceived(USDZLoader loader, int textureId, int textureImageWidth, int textureImageHeight);

    /**
     * Indicates that texture data has been stored in provided texture file,
     * which is the one returned by {@link #onTextureReceived(USDZLoader, int, int, int)}.
     *
     * @param loader             Caller of this method.
     * @param textureFile        File where texture data has been stored.
     * @param textureId          identifier of the image, which is its position among the images used, in the order of
     *                           the layer.
     * @param textureImageWidth  Texture image width in pixels, or -1 if it is not known.
     * @param textureImageHeight Texture image height in pixels, or -1 if it is not known.
     * @return True to indicate that texture data is a valid image,
     * false otherwise. Returning false will halt the loading process by raising a GeometryDataException.
     * @see #onTextureReceived(USDZLoader, int, int, int)
     */
    boolean onTextureDataAvailable(USDZLoader loader, File textureFile, int textureId, int textureImageWidth,
                                   int textureImageHeight);
}
