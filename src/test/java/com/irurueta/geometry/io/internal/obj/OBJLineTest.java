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
package com.irurueta.geometry.io.internal.obj;

import com.irurueta.geometry.io.internal.core.TextBuffer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link OBJLine}.
 */
class OBJLineTest {

    /**
     * Number of words of a line longer than the retained bounds.
     */
    private static final int MANY_WORDS = 2000;

    /**
     * First value of the lines separated by white space.
     */
    private static final float FIRST_VALUE = 1.5f;

    /**
     * Second value of the lines separated by white space.
     */
    private static final double SECOND_VALUE = -2.0;

    /**
     * Number of arguments of a continued line.
     */
    private static final int CONTINUED_ARGUMENTS = 3;

    /**
     * Negative texture index of a corner.
     */
    private static final long TEXTURE_INDEX = -2L;

    /**
     * Negative normal index of a corner.
     */
    private static final long NORMAL_INDEX = -3L;

    /**
     * Tests that each keyword gives its kind of line.
     *
     * @param text     line.
     * @param expected expected kind.
     */
    @ParameterizedTest
    @CsvSource({"v 1,VERTEX", "vt 1,TEXTURE", "vn 1,NORMAL", "f 1,FACE", "l 1,LINE", "p 1,POINT",
            "usemtl a,USEMTL", "mtllib a,MTLLIB", "o a,OBJECT", "g a,GROUP", "#v 1,COMMENT", "s 1,OTHER",
            "vp 1,OTHER", "V 1,OTHER", "xt 1,OTHER", "usemtx a,OTHER", "ff 1,OTHER"})
    void split_whenKeywordIsGiven_setsKind(final String text, final OBJLine.Kind expected) {
        assertEquals(expected, line(text).kind());
    }

    /**
     * Tests that a blank line has no arguments.
     */
    @Test
    void split_whenLineIsBlank_hasNoArguments() {
        final var line = line("  \t ");

        assertEquals(OBJLine.Kind.OTHER, line.kind());
        assertEquals(0, line.argumentCount());
    }

    /**
     * Tests that tabs and white space outside ASCII separate words.
     *
     * @param separator white space.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\t", " \t ", "\u000b", "\u2003", "\u3000"})
    void split_whenWordsAreSeparatedByWhiteSpace_returnsArguments(final String separator) {
        final var line = line(separator + "v" + separator + "1.5" + separator + "-2" + separator);

        assertEquals(OBJLine.Kind.VERTEX, line.kind());
        assertEquals(2, line.argumentCount());
        assertEquals(FIRST_VALUE, line.parseFloat(0));
        assertEquals(SECOND_VALUE, line.parseDouble(1));
    }

    /**
     * Tests that UTF-8 names are kept in the text of the line.
     */
    @Test
    void text_whenNameIsNotAscii_returnsOriginalText() {
        final var line = line("o na\u00efve\u2003name");

        assertEquals(OBJLine.Kind.OBJECT, line.kind());
        assertEquals(2, line.argumentCount());
        assertEquals("o na\u00efve\u2003name", line.text());
    }

    /**
     * Tests that continued lines are joined.
     */
    @Test
    void append_whenLineIsContinued_joinsLines() {
        final var line = line("f 1 \\", "2\\ \t", "3");

        assertEquals("f 1  2 3", line.text());
        assertEquals(CONTINUED_ARGUMENTS, line.argumentCount());
    }

    /**
     * Tests that a continuation is found when the line has characters outside ASCII.
     */
    @Test
    void append_whenContinuedLineIsNotAscii_joinsLines() {
        final var line = line("o \u00e9\\\u2003", "b");

        assertEquals("o \u00e9 b", line.text());
    }

    /**
     * Tests that a line continued at the end of the file is ended.
     */
    @Test
    void append_whenFileEndsAfterContinuation_removesBackslash() {
        assertEquals("v 1 ", line("v 1 \\").text());
    }

    /**
     * Tests that comments are not continued.
     *
     * @param text comment ending in a backslash.
     */
    @ParameterizedTest
    @ValueSource(strings = {"# a \\", "  # a \\", "\u2003# \u00e9 \\"})
    void append_whenLineIsComment_isNotContinued(final String text) {
        final var line = new OBJLine();
        set(line.start(), text);

        assertFalse(line.append());
    }

    /**
     * Tests that the indices of a corner are read, whichever parts it has.
     *
     * @param corner  corner of a face.
     * @param vertex  whether it has a vertex index.
     * @param texture whether it has a texture index.
     * @param normal  whether it has a normal index.
     */
    @ParameterizedTest
    @CsvSource({"1,true,false,false", "1//3,true,false,true", "1/2/,true,true,false", "1/2/3,true,true,true",
            "/2,false,true,false", "//,false,false,false", "1/2/3/4,true,true,true", "1///4,true,false,false"})
    void selectCorner_whenPartsAreMissing_indicatesThem(
            final String corner, final boolean vertex, final boolean texture, final boolean normal) {
        final var line = line("f " + corner);

        line.selectCorner(0);

        assertEquals(vertex, line.hasCornerIndex(0));
        assertEquals(texture, line.hasCornerIndex(1));
        assertEquals(normal, line.hasCornerIndex(2));
    }

    /**
     * Tests that negative indices are read.
     */
    @Test
    void cornerIndex_whenIndicesAreNegative_returnsThem() {
        final var line = line("f -1/-2/-3");

        line.selectCorner(0);

        assertEquals(-1L, line.cornerIndex(0));
        assertEquals(TEXTURE_INDEX, line.cornerIndex(1));
        assertEquals(NORMAL_INDEX, line.cornerIndex(2));
    }

    /**
     * Tests that corrupt numbers are rejected with the exception of the JDK.
     *
     * @param text corrupt number.
     */
    @ParameterizedTest
    @ValueSource(strings = {"x", "1.0.0", "1e", "-"})
    void parse_whenNumberIsCorrupt_throwsNumberFormatException(final String text) {
        final var line = line("v " + text);
        line.selectCorner(0);

        assertThrows(NumberFormatException.class, () -> line.parseFloat(0));
        assertThrows(NumberFormatException.class, () -> line.parseDouble(0));
        assertThrows(NumberFormatException.class, () -> line.cornerIndex(0));
    }

    /**
     * Tests that the first character of an argument is checked.
     */
    @Test
    void argumentStartsWith_whenCharacterMatches_returnsTrue() {
        final var line = line("l /1 2");

        assertTrue(line.argumentStartsWith(0, '/'));
        assertFalse(line.argumentStartsWith(1, '/'));
    }

    /**
     * Tests that a missing argument is rejected.
     */
    @Test
    void parseFloat_whenArgumentDoesNotExist_throwsIndexOutOfBoundsException() {
        final var line = line("v 1");

        assertThrows(IndexOutOfBoundsException.class, () -> line.parseFloat(1));
        assertThrows(IndexOutOfBoundsException.class, () -> line.parseFloat(-1));
    }

    /**
     * Tests that an instance is reused after a line with many words.
     */
    @Test
    void split_whenReusedAfterLongLine_returnsNewArguments() {
        final var line = line("f" + " 1".repeat(MANY_WORDS));
        assertEquals(MANY_WORDS, line.argumentCount());

        read(line, "v 2");

        assertEquals(1, line.argumentCount());
        assertEquals(2.0f, line.parseFloat(0));
    }

    /**
     * Creates a line.
     *
     * @param physicalLines physical lines of the file.
     * @return logical line.
     */
    private static OBJLine line(final String... physicalLines) {
        final var line = new OBJLine();
        read(line, physicalLines);
        return line;
    }

    /**
     * Reads a logical line as the reader does.
     *
     * @param line          line where it is read.
     * @param physicalLines physical lines of the file.
     */
    private static void read(final OBJLine line, final String... physicalLines) {
        final var pending = new ArrayList<>(List.of(physicalLines));
        set(line.start(), pending.removeFirst());
        var continued = line.append();
        while (continued && !pending.isEmpty()) {
            set(line.input(), pending.removeFirst());
            continued = line.append();
        }
        line.split();
    }

    /**
     * Stores a text in a buffer.
     *
     * @param buffer buffer.
     * @param text   text.
     */
    private static void set(final TextBuffer buffer, final String text) {
        buffer.clear();
        final var bytes = text.getBytes(StandardCharsets.UTF_8);
        buffer.append(bytes, 0, bytes.length);
    }
}
