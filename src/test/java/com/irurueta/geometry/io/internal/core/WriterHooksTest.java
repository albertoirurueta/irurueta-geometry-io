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
package com.irurueta.geometry.io.internal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for {@link WriterHooks}.
 */
class WriterHooksTest {

    /**
     * Name of the material library.
     */
    private static final String LIBRARY = "materials.mtl";

    /**
     * Folder of the test files.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that a relative path is resolved against the folder of the OBJ file.
     */
    @Test
    void resolveMaterialLibrary_whenPathIsRelative_resolvesAgainstObjFolder() {
        final var objFile = tempDir.resolve("model.obj").toFile();

        assertEquals(new File(tempDir.toFile().getAbsoluteFile(), LIBRARY),
                WriterHooks.resolveMaterialLibrary(objFile, LIBRARY));
    }

    /**
     * Checks that an absolute path is used as it is, without needing the OBJ file.
     */
    @Test
    void resolveMaterialLibrary_whenPathIsAbsolute_returnsPath() {
        final var library = tempDir.resolve(LIBRARY).toFile().getAbsoluteFile();

        assertEquals(library, WriterHooks.resolveMaterialLibrary(null, library.getPath()));
    }
}
