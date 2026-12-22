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
package com.irurueta.geometry.io.internal.sfm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link SfMFormat}.
 */
class SfMFormatTest {

    /**
     * Checks the first words of the text files.
     */
    @Test
    void magic_whenRead_matchesTheFormats() {
        assertEquals("NVM_V3", SfMFormat.NVM_MAGIC);
        assertEquals("# Bundle file v0.3", SfMFormat.BUNDLER_MAGIC);
    }

    /**
     * Checks the keys of Meshroom files.
     */
    @Test
    void keys_whenRead_matchTheMeshroomMembers() {
        assertEquals("views", SfMFormat.KEY_VIEWS);
        assertEquals("intrinsics", SfMFormat.KEY_INTRINSICS);
        assertEquals("poses", SfMFormat.KEY_POSES);
        assertEquals("structure", SfMFormat.KEY_STRUCTURE);
    }
}
