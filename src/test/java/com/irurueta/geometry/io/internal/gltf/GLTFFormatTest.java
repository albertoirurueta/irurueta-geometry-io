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
package com.irurueta.geometry.io.internal.gltf;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link GLTFFormat}.
 */
class GLTFFormatTest {

    /**
     * Number of bytes of the magic of a GLB.
     */
    private static final int MAGIC_LENGTH = 4;

    /**
     * Number of bytes that are not enough to hold the magic.
     */
    private static final int SHORT_LENGTH = 3;

    /**
     * Checks the detection of the head of a glTF JSON.
     *
     * @param head leading bytes of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"{\"asset\":{\"version\":\"2.0\"}}", " \n{\"x\":[1,{\"a\":\"}\"}],\"asset\":{\"a\":1,"
            + "\"version\":\"2.0\"}}", "\u00ef\u00bb\u00bf{\"asset\":{\"version\":\"2.0\"}"})
    void isGltfHead_whenAssetWithVersion_returnsTrue(final String head) {
        final var bytes = head.getBytes(StandardCharsets.ISO_8859_1);

        assertTrue(GLTFFormat.isGltfHead(bytes, bytes.length));
    }

    /**
     * Checks that heads that are not a glTF JSON are rejected.
     *
     * @param head leading bytes of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "[]", "{", "{\"asset\":1}", "{\"asset\":{}}", "{\"asset\":{\"version\":2}}",
            "{\"asset\":{\"version\"", "{\"a\":[1,2", "{\"a\":1 \"asset\"", "{1:2}", "{\"a\" 1}", "{\"a\":",
            "{\"a\":\"\\\"", "{\"a\":1}"})
    void isGltfHead_whenNotGltf_returnsFalse(final String head) {
        final var bytes = head.getBytes(StandardCharsets.ISO_8859_1);

        assertFalse(GLTFFormat.isGltfHead(bytes, bytes.length));
    }

    /**
     * Checks the detection of the magic of a GLB.
     */
    @Test
    void isGlbHead_whenMagic_returnsTrue() {
        assertTrue(GLTFFormat.isGlbHead(new byte[]{'g', 'l', 'T', 'F', 0}, MAGIC_LENGTH));
        assertFalse(GLTFFormat.isGlbHead(new byte[]{'g', 'l', 'T', 'F', 0}, SHORT_LENGTH));
        assertFalse(GLTFFormat.isGlbHead(new byte[]{'g', 'l', 'T', 'f'}, MAGIC_LENGTH));
    }
}
