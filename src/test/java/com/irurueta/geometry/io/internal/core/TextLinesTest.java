/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Tests for {@link TextLines}.
 */
class TextLinesTest {

    /**
     * Name of the temporary file.
     */
    private static final String FILE_NAME = "lines.txt";

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that a plain line is returned as is.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readLogicalLine_whenPlainLine_returnsLine(final boolean mapped) throws IOException {
        try (var fileAccess = fileAccess("v 1 2 3\nv 4 5 6\n", mapped)) {
            assertEquals("v 1 2 3", TextLines.readLogicalLine(fileAccess));
            assertEquals("v 4 5 6", TextLines.readLogicalLine(fileAccess));
            assertNull(TextLines.readLogicalLine(fileAccess));
        }
    }

    /**
     * Checks that one continuation joins two lines and leaves the file access after the last one.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readLogicalLine_whenOneContinuation_joinsLinesAndAdvancesReader(final boolean mapped) throws IOException {
        final var content = "f 1 2 \\\n3 4\nv 1 2 3\n";
        try (var fileAccess = fileAccess(content, mapped)) {
            assertEquals("f 1 2  3 4", TextLines.readLogicalLine(fileAccess));
            assertEquals(content.indexOf("v 1"), fileAccess.getPosition());
            assertEquals("v 1 2 3", TextLines.readLogicalLine(fileAccess));
        }
    }

    /**
     * Checks that several continuations are joined.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readLogicalLine_whenSeveralContinuations_joinsAllLines(final boolean mapped) throws IOException {
        try (var fileAccess = fileAccess("f 1\\\n2\\\n3\\\n4\nnext\n", mapped)) {
            assertEquals("f 1 2 3 4", TextLines.readLogicalLine(fileAccess));
            assertEquals("next", TextLines.readLogicalLine(fileAccess));
        }
    }

    /**
     * Checks that whitespace after the backslash is tolerated and CRLF is handled.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readLogicalLine_whenCrlfAndSpaceAfterBackslash_joinsLines(final boolean mapped) throws IOException {
        try (var fileAccess = fileAccess("f 1\\ \t\r\n2\r\nnext\r\n", mapped)) {
            assertEquals("f 1 2", TextLines.readLogicalLine(fileAccess));
            assertEquals("next", TextLines.readLogicalLine(fileAccess));
        }
    }

    /**
     * Checks that a continuation at the end of the file ends the line.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readLogicalLine_whenContinuationAtEndOfFile_returnsTextBeforeBackslash(final boolean mapped)
            throws IOException {
        try (var fileAccess = fileAccess("f 1 2\\\n", mapped)) {
            assertEquals("f 1 2", TextLines.readLogicalLine(fileAccess));
            assertNull(TextLines.readLogicalLine(fileAccess));
        }
    }

    /**
     * Checks that comments are never continued.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readLogicalLine_whenCommentEndsInBackslash_doesNotJoinNextLine(final boolean mapped) throws IOException {
        try (var fileAccess = fileAccess("  # saved in C:\\models\\\nv 1 2 3\n", mapped)) {
            assertEquals("  # saved in C:\\models\\", TextLines.readLogicalLine(fileAccess));
            assertEquals("v 1 2 3", TextLines.readLogicalLine(fileAccess));
        }
    }

    /**
     * Checks that a keyword prefix of another keyword does not match.
     */
    @Test
    void argumentsOf_whenKeywordIsPrefixOfAnother_returnsNull() {
        assertNull(TextLines.argumentsOf("vt 1 2", "v"));
        assertEquals("1 2", TextLines.argumentsOf("vt 1 2", "vt"));
    }

    /**
     * Checks that leading whitespace is ignored and arguments are trimmed.
     */
    @Test
    void argumentsOf_whenTabsAndRepeatedSpaces_returnsTrimmedArguments() {
        assertEquals("a  b", TextLines.argumentsOf(" \t v \t a  b  ", "v"));
    }

    /**
     * Checks that a bare keyword returns null.
     */
    @Test
    void argumentsOf_whenBareKeyword_returnsNull() {
        assertNull(TextLines.argumentsOf("usemtl", "usemtl"));
        assertNull(TextLines.argumentsOf("usemtl   ", "usemtl"));
    }

    /**
     * Checks that matching is case-sensitive.
     */
    @Test
    void argumentsOf_whenDifferentCase_returnsNull() {
        assertNull(TextLines.argumentsOf("V 1 2 3", "v"));
    }

    /**
     * Checks that a null line returns null.
     */
    @Test
    void argumentsOf_whenLineIsNull_returnsNull() {
        assertNull(TextLines.argumentsOf(null, "v"));
    }

    /**
     * Checks that any run of whitespace separates tokens.
     */
    @Test
    void split_whenTabsAndRepeatedSpaces_returnsTokens() {
        assertArrayEquals(new String[]{"1", "2", "3"}, TextLines.split("  1 \t 2   3\t"));
    }

    /**
     * Checks that blank text returns no tokens.
     */
    @Test
    void split_whenBlankText_returnsEmptyArray() {
        assertEquals(0, TextLines.split("").length);
        assertEquals(0, TextLines.split(" \t ").length);
    }

    /**
     * Writes content to a file and opens it.
     *
     * @param content content to write.
     * @param mapped  true to use the mapped file access.
     * @return file access to the file.
     * @throws IOException if an I/O error occurs.
     */
    private AbstractFileAccess fileAccess(final String content, final boolean mapped) throws IOException {
        final var file = new File(tempDir.toFile(), FILE_NAME);
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return mapped
                ? new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)
                : new FileAccess(file, FileChannel.MapMode.READ_ONLY);
    }
}
