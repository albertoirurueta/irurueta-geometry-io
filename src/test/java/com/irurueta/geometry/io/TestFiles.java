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

import java.io.File;

/**
 * Gives access to the files used by tests. This is the only place that knows where they are stored.
 */
public final class TestFiles {

    /**
     * Folder containing the test files, relative to the root of the project.
     */
    private static final String FOLDER = "src/test/resources";

    /**
     * Constructor. Not instantiable.
     */
    private TestFiles() {
    }

    /**
     * Gets a test file, e.g. {@code get("ply/pilarAscii.ply")}. Fails if it does not exist.
     *
     * @param name path of the file relative to the folder of the test files. It can also be a folder.
     * @return existing test file.
     * @throws IllegalArgumentException if the file does not exist.
     */
    public static File get(final String name) {
        final var file = new File(FOLDER, name);
        if (!file.exists()) {
            throw new IllegalArgumentException("Missing test file: " + file.getPath());
        }
        return file;
    }
}
