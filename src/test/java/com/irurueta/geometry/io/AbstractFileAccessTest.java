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

import com.irurueta.geometry.io.internal.core.TextBuffer;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link AbstractFileAccess}.
 */
class AbstractFileAccessTest {

    /**
     * Characters that delimit a word.
     */
    private static final String WORD_DELIMITERS = " \r\n\t";

    /**
     * Word returned by the mocked file access.
     */
    private static final String WORD = "word";

    /**
     * Text with multi-byte characters returned by the mocked file access.
     */
    private static final String UTF8_TEXT = "ma\u00f1ana \u65e5";

    /**
     * Stop characters used to test the helpers.
     */
    private static final String STOPS = "\n;";

    /**
     * Checks that no word is returned at the end of the stream.
     *
     * @throws IOException never happens.
     */
    @Test
    void readWord_whenEndOfStream_returnsNull() throws IOException {
        final var fileAccess = createFileAccess();
        doReturn(true).when(fileAccess).isEndOfStream();

        assertNull(fileAccess.readWord());
        verify(fileAccess, never()).readUntilAnyOfTheseCharactersIsFound(anyString());
    }

    /**
     * Checks that a word is read until any whitespace character is found.
     *
     * @throws IOException never happens.
     */
    @Test
    void readWord_whenDataAvailable_readsUntilWhitespace() throws IOException {
        final var fileAccess = createFileAccess();
        doReturn(false).when(fileAccess).isEndOfStream();
        doReturn(WORD).when(fileAccess).readUntilAnyOfTheseCharactersIsFound(WORD_DELIMITERS);

        assertEquals(WORD, fileAccess.readWord());
        verify(fileAccess).readUntilAnyOfTheseCharactersIsFound(WORD_DELIMITERS);
    }

    /**
     * Checks that an I/O error checking the end of the stream is propagated.
     *
     * @throws IOException never happens.
     */
    @Test
    void readWord_whenEndOfStreamCheckFails_throwsIOException() throws IOException {
        final var fileAccess = createFileAccess();
        doThrow(IOException.class).when(fileAccess).isEndOfStream();

        assertThrows(IOException.class, fileAccess::readWord);
    }

    /**
     * Checks that an I/O error reading the word is propagated.
     *
     * @throws IOException never happens.
     */
    @Test
    void readWord_whenReadFails_throwsIOException() throws IOException {
        final var fileAccess = createFileAccess();
        doReturn(false).when(fileAccess).isEndOfStream();
        doThrow(IOException.class).when(fileAccess).readUntilAnyOfTheseCharactersIsFound(WORD_DELIMITERS);

        assertThrows(IOException.class, fileAccess::readWord);
    }

    /**
     * Checks that the default implementation stores the bytes of the line in the buffer, replacing its contents.
     *
     * @throws IOException never happens.
     */
    @Test
    void readLineInto_whenLineAvailable_storesLine() throws IOException {
        final var fileAccess = createFileAccess();
        doReturn(UTF8_TEXT).when(fileAccess).readLine();
        final var text = filledBuffer();

        assertTrue(fileAccess.readLineInto(text));
        assertEquals(UTF8_TEXT, text.toString());
        assertFalse(text.isAscii());
    }

    /**
     * Checks that the default implementation returns false and empties the buffer at the end of the stream.
     *
     * @throws IOException never happens.
     */
    @Test
    void readLineInto_whenNoLine_returnsFalse() throws IOException {
        final var fileAccess = createFileAccess();
        doReturn(null).when(fileAccess).readLine();
        final var text = filledBuffer();

        assertFalse(fileAccess.readLineInto(text));
        assertEquals(0, text.length());
    }

    /**
     * Checks that the default implementation stores the word returned by {@link AbstractFileAccess#readWord()}.
     *
     * @throws IOException never happens.
     */
    @Test
    void readWordInto_whenDataAvailable_storesWord() throws IOException {
        final var fileAccess = createFileAccess();
        doReturn(false).when(fileAccess).isEndOfStream();
        doReturn(WORD).when(fileAccess).readUntilAnyOfTheseCharactersIsFound(WORD_DELIMITERS);
        final var text = filledBuffer();

        assertTrue(fileAccess.readWordInto(text));
        assertEquals(WORD, text.toString());
    }

    /**
     * Checks that the default implementation returns false at the end of the stream.
     *
     * @throws IOException never happens.
     */
    @Test
    void readWordInto_whenEndOfStream_returnsFalse() throws IOException {
        final var fileAccess = createFileAccess();
        doReturn(true).when(fileAccess).isEndOfStream();
        final var text = filledBuffer();

        assertFalse(fileAccess.readWordInto(text));
        assertEquals(0, text.length());
    }

    /**
     * Checks that only ASCII bytes contained in the stop characters are stop characters.
     */
    @Test
    void isStopCharacter_whenByteGiven_detectsOnlyStopCharacters() {
        final var highest = AbstractFileAccess.highestCharacter(STOPS);

        assertEquals(';', highest);
        assertTrue(AbstractFileAccess.isStopCharacter((byte) ';', STOPS, highest));
        assertTrue(AbstractFileAccess.isStopCharacter((byte) '\n', STOPS, highest));
        assertFalse(AbstractFileAccess.isStopCharacter((byte) ' ', STOPS, highest));
        assertFalse(AbstractFileAccess.isStopCharacter((byte) 'a', STOPS, highest));
        assertFalse(AbstractFileAccess.isStopCharacter((byte) -1, STOPS, highest));
    }

    /**
     * Creates a buffer that already has contents.
     *
     * @return buffer.
     */
    private static TextBuffer filledBuffer() {
        final var text = new TextBuffer();
        text.append((byte) 'x');
        return text;
    }

    /**
     * Creates a mock that executes the concrete methods of the abstract class.
     *
     * @return mocked file access.
     */
    private static AbstractFileAccess createFileAccess() {
        return mock(AbstractFileAccess.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
    }
}
