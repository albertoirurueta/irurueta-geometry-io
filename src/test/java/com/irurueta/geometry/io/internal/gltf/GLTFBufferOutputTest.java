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
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link GLTFBufferOutput} and its three implementations.
 */
class GLTFBufferOutputTest {

    /**
     * Seed of the randomiser.
     */
    private static final long SEED = 123456L;

    /**
     * Number of floats that cross several 64 KB blocks.
     */
    private static final int MANY_FLOATS = 40_000;

    /**
     * Number of bytes of the random data of the base64 test.
     */
    private static final int RANDOM_BYTES = 1001;

    /**
     * Value of the last byte of the array written in parts.
     */
    private static final byte LAST_BYTE = 7;

    /**
     * Limit of the buffers of the tests of the change of buffer, in bytes.
     */
    private static final long SMALL_LIMIT = 16;

    /**
     * Limit under which a single float is alone in its buffer, in bytes.
     */
    private static final long TINY_LIMIT = 8;

    /**
     * Number of bytes of a float.
     */
    private static final int FLOAT_BYTES = 4;

    /**
     * Size in bytes of the array written to count positions over 2^31.
     */
    private static final int BIG_ARRAY_BYTES = 67_108_864;

    /**
     * Number of times {@link #BIG_ARRAY_BYTES} is written: the total is over 2^31.
     */
    private static final int BIG_ARRAY_REPEATS = 33;

    /**
     * Odd number of shorts, which leave the position unaligned.
     */
    private static final short[] SHORTS = {1, 2, 3};

    /**
     * Position after the shorts (6 bytes), 2 bytes of padding and one float.
     */
    private static final long ALIGNED_POSITION = 12;

    /**
     * Array of three floats.
     */
    private static final float[] THREE_FLOATS = {1, 2, 3};

    /**
     * Number of buffers used by the tests of the change of buffer.
     */
    private static final int BUFFERS = 3;

    /**
     * Size in bytes of the shorts and their padding.
     */
    private static final int SHORTS_END = 8;

    /**
     * Folder for the files of the tests.
     */
    @TempDir
    private Path folder;

    /**
     * Checks the values and the location of floats written to a file, and that the stream is closed.
     *
     * @throws IOException if the file cannot be used.
     */
    @Test
    void writeFloats_whenFileOutput_writesLittleEndianValues() throws IOException {
        final var file = folder.resolve("staging.bin");
        final var values = new float[]{1.5f, -2.25f, Float.MAX_VALUE};
        final Object location;
        try (var output = new GLTFBufferOutput.FileOutput(Files.newOutputStream(file))) {
            location = output.writeFloats(values, 0, values.length);
        }

        final var bytes = Files.readAllBytes(file);
        final var read = new float[values.length];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(read);
        assertArrayEquals(values, read);
        assertEquals(new GLTFBufferOutput.Location(0, 0, values.length * FLOAT_BYTES), location);
    }

    /**
     * Checks the values of floats that cross several blocks, using an offset in the source.
     *
     * @throws IOException if the output fails.
     */
    @Test
    void writeFloats_whenArrayCrossesBlocks_writesAllValues() throws IOException {
        final var random = new Random(SEED);
        final var values = new float[MANY_FLOATS + 2];
        for (var i = 0; i < values.length; i++) {
            values[i] = random.nextFloat();
        }
        final var target = new ByteArrayOutputStream();
        try (var output = new GLTFBufferOutput.FileOutput(target)) {
            final var location = output.writeFloats(values, 1, MANY_FLOATS);
            assertEquals((long) MANY_FLOATS * FLOAT_BYTES, location.length());
        }

        final var read = new float[MANY_FLOATS];
        ByteBuffer.wrap(target.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(read);
        final var expected = new float[MANY_FLOATS];
        System.arraycopy(values, 1, expected, 0, MANY_FLOATS);
        assertArrayEquals(expected, read);
    }

    /**
     * Checks the values of integers.
     *
     * @throws IOException if the output fails.
     */
    @Test
    void writeInts_whenValues_writesLittleEndianValues() throws IOException {
        final var target = new ByteArrayOutputStream();
        try (var output = new GLTFBufferOutput.FileOutput(target)) {
            final var ints = new int[]{1, -1, 0x01020304};
            output.writeInts(ints, 0, ints.length);
        }

        assertArrayEquals(new byte[]{1, 0, 0, 0, -1, -1, -1, -1, 4, 3, 2, 1}, target.toByteArray());
    }

    /**
     * Checks that data after an odd number of shorts is aligned to 4 bytes, and the lengths exclude the padding.
     *
     * @throws IOException if the output fails.
     */
    @Test
    void writeShorts_whenOddCountFollowedByFloats_alignsNextArray() throws IOException {
        final var target = new ByteArrayOutputStream();
        final GLTFBufferOutput.Location shorts;
        final GLTFBufferOutput.Location floats;
        try (var output = new GLTFBufferOutput.FileOutput(target)) {
            shorts = output.writeShorts(SHORTS, 0, SHORTS.length);
            floats = output.writeFloats(new float[]{1.0f}, 0, 1);
            assertEquals(ALIGNED_POSITION, output.getPosition());
        }

        assertEquals(new GLTFBufferOutput.Location(0, 0, 6), shorts);
        assertEquals(new GLTFBufferOutput.Location(0, 8, FLOAT_BYTES), floats);
        final var bytes = target.toByteArray();
        assertEquals(ALIGNED_POSITION, bytes.length);
        assertArrayEquals(new byte[]{1, 0, 2, 0, 3, 0, 0, 0}, Arrays.copyOf(bytes, SHORTS_END));
    }

    /**
     * Checks that align pads with zeros only when needed.
     *
     * @throws IOException if the output fails.
     */
    @Test
    void align_whenUnaligned_padsWithZeros() throws IOException {
        final var target = new ByteArrayOutputStream();
        try (var output = new GLTFBufferOutput.FileOutput(target)) {
            output.writeBytes(new byte[]{9}, 0, 1);
            output.align();
            assertEquals(FLOAT_BYTES, output.getPosition());
            output.align();
            assertEquals(FLOAT_BYTES, output.getPosition());
        }

        assertArrayEquals(new byte[]{9, 0, 0, 0}, target.toByteArray());
    }

    /**
     * Checks that a new buffer is started before an array that does not fit, and not before one that fits.
     *
     * @throws IOException if the output fails.
     */
    @Test
    void writeFloats_whenArrayDoesNotFitInBuffer_startsNewBuffer() throws IOException {
        final var streams = new ArrayList<ByteArrayOutputStream>();
        final GLTFBufferOutput.Location first;
        final GLTFBufferOutput.Location second;
        final GLTFBufferOutput.Location third;
        try (var output = new GLTFBufferOutput.SeparateOutput(index -> {
            final var stream = new ByteArrayOutputStream();
            streams.add(stream);
            return stream;
        }, SMALL_LIMIT)) {
            first = output.writeFloats(THREE_FLOATS, 0, THREE_FLOATS.length);
            second = output.writeFloats(new float[]{4, 5}, 0, 2);
            third = output.writeFloats(THREE_FLOATS, 0, THREE_FLOATS.length);
            assertEquals(2, output.getBufferIndex());
            assertEquals(BUFFERS, output.getBufferCount());
        }

        assertEquals(new GLTFBufferOutput.Location(0, 0, 3 * FLOAT_BYTES), first);
        assertEquals(new GLTFBufferOutput.Location(1, 0, 2 * FLOAT_BYTES), second);
        assertEquals(new GLTFBufferOutput.Location(2, 0, 3 * FLOAT_BYTES), third);
        assertEquals(BUFFERS, streams.size());
        assertEquals(3 * FLOAT_BYTES, streams.get(0).size());
        assertEquals(2 * FLOAT_BYTES, streams.get(1).size());
        assertEquals(3 * FLOAT_BYTES, streams.get(2).size());
    }

    /**
     * Checks that an array larger than the limit goes alone in its buffer.
     *
     * @throws IOException if the output fails.
     */
    @Test
    void writeFloats_whenArrayLargerThanLimit_isAloneInItsBuffer() throws IOException {
        final var streams = new ArrayList<ByteArrayOutputStream>();
        try (var output = new GLTFBufferOutput.SeparateOutput(index -> {
            final var stream = new ByteArrayOutputStream();
            streams.add(stream);
            return stream;
        }, TINY_LIMIT)) {
            final var small = output.writeFloats(new float[]{1}, 0, 1);
            final var big = output.writeFloats(new float[]{1, 2, 3, 4}, 0, 4);
            final var next = output.writeFloats(new float[]{1}, 0, 1);

            assertEquals(0, small.bufferIndex());
            assertEquals(new GLTFBufferOutput.Location(1, 0, 4 * FLOAT_BYTES), big);
            assertEquals(new GLTFBufferOutput.Location(2, 0, FLOAT_BYTES), next);
        }

        assertEquals(BUFFERS, streams.size());
        assertEquals(FLOAT_BYTES, streams.get(0).size());
        assertEquals(4 * FLOAT_BYTES, streams.get(1).size());
        assertEquals(FLOAT_BYTES, streams.get(2).size());
    }

    /**
     * Checks that the stream of each buffer is closed when the next starts and when the output is closed.
     *
     * @throws IOException if the output fails.
     */
    @Test
    void close_whenSeparateOutput_closesEveryStream() throws IOException {
        final var streams = new ArrayList<OutputStream>();
        try (var output = new GLTFBufferOutput.SeparateOutput(index -> {
            final var stream = spy(new ByteArrayOutputStream());
            streams.add(stream);
            return stream;
        }, TINY_LIMIT)) {
            output.writeFloats(new float[]{1}, 0, 1);
            output.writeFloats(new float[]{1, 2}, 0, 2);
        }

        assertEquals(2, streams.size());
        for (final var stream : streams) {
            verify(stream).close();
        }
    }

    /**
     * Checks that the base64 written equals the one of {@link Base64}, and that the destination stays open.
     *
     * @throws IOException if the output fails.
     */
    @Test
    void close_whenEmbeddedOutput_writesSameBase64AsJdkAndKeepsDestinationOpen() throws IOException {
        final var random = new Random(SEED);
        final var data = new byte[RANDOM_BYTES];
        random.nextBytes(data);
        final var values = new float[]{random.nextFloat(), random.nextFloat()};
        final var raw = new ByteArrayOutputStream();
        try (var output = new GLTFBufferOutput.FileOutput(raw)) {
            output.writeBytes(data, 0, data.length);
            output.writeFloats(values, 0, values.length);
        }
        final var target = spy(new ByteArrayOutputStream());
        try (var output = new GLTFBufferOutput.EmbeddedOutput(target)) {
            output.writeBytes(data, 0, data.length);
            output.writeFloats(values, 0, values.length);
        }

        assertEquals(Base64.getEncoder().encodeToString(raw.toByteArray()), target.toString());
        verify(target, never()).close();
    }

    /**
     * Checks that positions over 2^31 are counted (the data is discarded by a mock of the destination).
     *
     * @throws IOException if the output fails.
     */
    @Test
    void getPosition_whenMoreThan2Pow31BytesWritten_countsAsLong() throws IOException {
        final var output = mock(GLTFBufferOutput.class,
                withSettings().useConstructor(Long.MAX_VALUE).stubOnly().defaultAnswer(CALLS_REAL_METHODS));
        final var data = new byte[BIG_ARRAY_BYTES];
        GLTFBufferOutput.Location location = null;
        for (var i = 0; i < BIG_ARRAY_REPEATS; i++) {
            location = output.writeBytes(data, 0, data.length);
        }

        final var expected = (long) BIG_ARRAY_BYTES * BIG_ARRAY_REPEATS;
        assertEquals(expected, output.getPosition());
        assertEquals(expected - BIG_ARRAY_BYTES, location.offset());
        assertEquals(BIG_ARRAY_BYTES, location.length());
    }

    /**
     * Checks that an invalid range is rejected.
     *
     * @throws IOException if the output fails.
     */
    @Test
    void writeFloats_whenRangeOutOfBounds_throwsIllegalArgumentException() throws IOException {
        try (var output = new GLTFBufferOutput.FileOutput(new ByteArrayOutputStream())) {
            final var floats = new float[2];
            assertThrows(IllegalArgumentException.class, () -> output.writeFloats(floats, 1, 2));
            assertThrows(IllegalArgumentException.class, () -> output.writeFloats(floats, -1, 1));
            assertThrows(IllegalArgumentException.class, () -> output.writeFloats(floats, 0, -1));
            assertThrows(IllegalArgumentException.class, () -> output.writeInts(new int[1], 0, 2));
            assertThrows(IllegalArgumentException.class, () -> output.writeShorts(new short[1], 0, 2));
            assertThrows(IllegalArgumentException.class, () -> output.writeBytes(new byte[1], 0, 2));
        }
    }

    /**
     * Checks that a limit that is not positive is rejected.
     */
    @Test
    void constructor_whenLimitNotPositive_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new GLTFBufferOutput.SeparateOutput(i -> null, 0));
    }

    /**
     * Checks that a destination with a single buffer cannot change of buffer.
     */
    @Test
    void writeBytes_whenSingleBufferExceedsLimit_throwsIOException() {
        final var output = mock(GLTFBufferOutput.class,
                withSettings().useConstructor(TINY_LIMIT).defaultAnswer(CALLS_REAL_METHODS));
        final var data = new byte[FLOAT_BYTES];

        assertThrows(IOException.class, () -> {
            output.writeBytes(data, 0, data.length);
            output.writeBytes(data, 0, data.length);
            output.writeBytes(data, 0, data.length);
        });
    }

    /**
     * Checks that raw bytes can be written in several parts and an array larger than a block is written whole.
     *
     * @throws IOException never happens.
     */
    @Test
    void appendBytes_whenWrittenInParts_writesAllBytesAndChecksRange() throws IOException {
        final var bytes = new ByteArrayOutputStream();
        final var data = new byte[GLTFBufferOutput.BLOCK_SIZE + 2];
        data[data.length - 1] = LAST_BYTE;
        try (var output = new GLTFBufferOutput.FileOutput(bytes)) {
            final var start = output.beginArray(data.length);
            output.appendBytes(data, 0, 1);
            output.appendBytes(data, 1, data.length - 1);
            final var location = output.endArray(start, data.length);

            assertEquals(data.length, location.length());
            assertThrows(IllegalArgumentException.class, () -> output.appendBytes(data, 0, data.length + 1));
        }

        assertArrayEquals(data, bytes.toByteArray());
    }
}
