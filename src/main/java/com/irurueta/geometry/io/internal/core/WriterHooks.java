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

import com.irurueta.geometry.io.GeometryWriter;
import com.irurueta.geometry.io.MaterialReaderListener;
import com.irurueta.geometry.io.OBJMaterialReader;
import com.irurueta.geometry.io.OBJReader;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

/**
 * Behaviour that writers that keep the textures of their source (glTF, 3MF) share in the hooks
 * {@link GeometryWriter#defaultMaterialReader(OBJReader, String)} and
 * {@link GeometryWriter#defaultReceivedTextureFile()}, so that it is not copied in each writer.
 */
public final class WriterHooks {

    /**
     * Constructor.
     */
    private WriterHooks() {
    }

    /**
     * Creates the loader of the material library of an OBJ source, found next to it.
     *
     * @param objFile      OBJ file of the loader requesting the library.
     * @param path         path of the material library as found in the OBJ file.
     * @param listener     listener of the material loader.
     * @return material loader, or null if the library cannot be resolved.
     */
    public static OBJMaterialReader materialReader(final File objFile, final String path,
                                            final MaterialReaderListener listener) {
        try {
            return new OBJMaterialReader(resolveMaterialLibrary(objFile, path), listener);
        } catch (final IOException ex) {
            return null;
        }
    }

    /**
     * Resolves the path of a material library found in an OBJ file. Absolute paths are used as they are, while
     * relative ones are resolved against the folder containing the OBJ file.
     *
     * @param objFile OBJ file where the library is named. Only needed for relative paths.
     * @param path    path of the material library as found in the file.
     * @return file of the material library.
     */
    public static File resolveMaterialLibrary(final File objFile, final String path) {
        final var library = new File(path);
        if (library.isAbsolute()) {
            return library;
        }
        return new File(objFile.getAbsoluteFile().getParentFile(), path);
    }

    /**
     * Creates a temporary file where an image embedded in the source is written, and registers it so that its owner
     * can delete it.
     *
     * @param prefix   prefix of the name of the file.
     * @param suffix   suffix of the name of the file.
     * @param folder   folder of the file, or null for the default temporary folder.
     * @param registry list where the new file is added.
     * @return new file, or null if it cannot be created.
     */
    public static File temporaryTexture(final String prefix, final String suffix, final File folder,
                                 final List<File> registry) {
        try {
            final var result = File.createTempFile(prefix, suffix, folder);
            registry.add(result);
            return result;
        } catch (final IOException ex) {
            return null;
        }
    }

    /**
     * Deletes the temporary files of embedded images. A file that cannot be deleted stays as a leftover.
     *
     * @param registry files to be deleted, which is left empty.
     */
    public static void deleteTemporaryTextures(final List<File> registry) {
        for (final var temporary : registry) {
            try {
                Files.deleteIfExists(temporary.toPath());
            } catch (final IOException ignored) {
                // best effort: the output does not depend on it
            }
        }
        registry.clear();
    }
}
