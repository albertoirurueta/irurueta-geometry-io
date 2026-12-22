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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link TestFiles}.
 */
class TestFilesTest {

    /**
     * Name of a test file that exists.
     */
    private static final String EXISTING_FILE = "ply/pilarAscii.ply";

    /**
     * Name of a test file that does not exist.
     */
    private static final String MISSING_FILE = "ply/missing.ply";

    /**
     * Checks that an existing test file is returned.
     */
    @Test
    void get_whenFileExists_returnsFile() {
        assertTrue(TestFiles.get(EXISTING_FILE).isFile());
    }

    /**
     * Checks that a test file that does not exist is rejected.
     */
    @Test
    void get_whenFileDoesNotExist_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> TestFiles.get(MISSING_FILE));
    }
}
