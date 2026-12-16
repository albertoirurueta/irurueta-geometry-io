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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Unit tests for {@link InvalidTextureException}.
 */
class InvalidTextureExceptionTest {

    /**
     * Message used to build exceptions.
     */
    private static final String MESSAGE = "message";

    /**
     * Verifies that the default constructor creates an exception without message nor cause.
     */
    @Test
    void constructor_whenNoArguments_createsExceptionWithoutMessageNorCause() {
        final var ex = new InvalidTextureException();

        assertNotNull(ex);
        assertNull(ex.getMessage());
        assertNull(ex.getCause());
    }

    /**
     * Verifies that the constructor with a message keeps the message.
     */
    @Test
    void constructor_whenMessage_createsExceptionWithMessage() {
        final var ex = new InvalidTextureException(MESSAGE);

        assertNotNull(ex);
        assertSame(MESSAGE, ex.getMessage());
        assertNull(ex.getCause());
    }

    /**
     * Verifies that the constructor with a cause keeps the cause.
     */
    @Test
    void constructor_whenCause_createsExceptionWithCause() {
        final var cause = new Exception();
        final var ex = new InvalidTextureException(cause);

        assertNotNull(ex);
        assertSame(cause, ex.getCause());
    }

    /**
     * Verifies that the constructor with message and cause keeps both.
     */
    @Test
    void constructor_whenMessageAndCause_createsExceptionWithMessageAndCause() {
        final var cause = new Exception();
        final var ex = new InvalidTextureException(MESSAGE, cause);

        assertNotNull(ex);
        assertSame(MESSAGE, ex.getMessage());
        assertSame(cause, ex.getCause());
    }
}
