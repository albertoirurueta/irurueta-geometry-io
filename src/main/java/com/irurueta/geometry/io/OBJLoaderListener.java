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

/**
 * Listener for OBJ loaders. Besides the generic loader notifications, it allows OBJ loaders to request a material
 * loader to load the material (MTL) file associated to an OBJ file.
 */
public interface OBJLoaderListener extends GeometryLoaderListener {

    /**
     * Returns a material loader if one is found, or null otherwise.
     * When no listener of this kind is set, the loader resolves relative paths
     * against the folder containing the OBJ file; a listener receives the path
     * exactly as written in the {@code mtllib} statement and is responsible for
     * resolving it.
     *
     * @param loader loader requesting the material loader.
     * @param path   path of the material file.
     * @return a material loader if one is found, or null otherwise.
     */
    OBJMaterialLoader onMaterialLoaderRequested(OBJLoader loader, String path);
}
