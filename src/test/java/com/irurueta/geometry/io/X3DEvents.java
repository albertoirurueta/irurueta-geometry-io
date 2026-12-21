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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.mockito.Mockito.mock;

/**
 * Support of the tests of the parsers of X3D: a handler that records its events as text, and the fixture files.
 */
final class X3DEvents {

    /**
     * Folder containing the fixture files.
     */
    static final String INPUT_FOLDER = "./src/test/java/com/irurueta/geometry/io/";

    /**
     * Constructor. Not instantiable.
     */
    private X3DEvents() {
    }

    /**
     * Creates a handler that records each event as {@code name} or {@code name(argument)}.
     *
     * @param log list where the events are recorded.
     * @return handler.
     */
    static X3DHandler recorder(final List<String> log) {
        return mock(X3DHandler.class, invocation -> {
            final var arguments = invocation.getArguments();
            log.add(invocation.getMethod().getName() + (arguments.length == 0 ? "" : "(" + arguments[0] + ")"));
            return null;
        });
    }

    /**
     * Reads a fixture file.
     *
     * @param name name of the file.
     * @return its text.
     * @throws IOException if the file cannot be read.
     */
    static String read(final String name) throws IOException {
        return Files.readString(Path.of(INPUT_FOLDER + name), StandardCharsets.UTF_8);
    }

    /**
     * Parses text in the classic encoding.
     *
     * @param text       text.
     * @param bufferSize number of characters of the buffer.
     * @return events.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the text is malformed.
     */
    static List<String> classic(final String text, final int bufferSize) throws IOException, LoaderException {
        final var log = new ArrayList<String>();
        new X3DClassicParser(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), recorder(log),
                bufferSize).parse();
        return log;
    }

    /**
     * Parses text in the XML encoding.
     *
     * @param text       text.
     * @param bufferSize number of characters of the buffer.
     * @return events.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the text is malformed.
     */
    static List<String> xml(final String text, final int bufferSize) throws IOException, LoaderException {
        final var log = new ArrayList<String>();
        new X3DXmlParser(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), recorder(log),
                bufferSize).parse();
        return log;
    }

    /**
     * Joins expected events.
     *
     * @param events events.
     * @return list.
     */
    static List<String> events(final String... events) {
        return Arrays.asList(events);
    }
}
