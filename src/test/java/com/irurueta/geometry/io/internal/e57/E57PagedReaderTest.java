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
package com.irurueta.geometry.io.internal.e57;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link E57PagedReader}.
 */
class E57PagedReaderTest {

    /**
     * Page size of the generated files.
     */
    private static final int PAGE_SIZE = 64;

    /**
     * Bytes of a page that are not CRC.
     */
    private static final int PAYLOAD = 60;

    /**
     * Number of logical bytes of the generated files.
     */
    private static final int LOGICAL_LENGTH = 300;

    /**
     * Offset of the data after the header.
     */
    private static final int HEADER_LENGTH = 48;

    /**
     * Length of the mocked file with the known page: 13 pages of 8 bytes.
     */
    private static final int KNOWN_FILE_LENGTH = 104;

    /**
     * Payload of the known page.
     */
    private static final int KNOWN_PAYLOAD = 4;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Size of a page of 8 bytes.
     */
    private static final int TINY_PAGE_SIZE = 8;

    /**
     * Page size of the mocked big file.
     */
    private static final int BIG_PAGE_SIZE = 1024;

    /**
     * Length of the mocked big file, over 2 GB.
     */
    private static final long BIG_FILE_LENGTH = 3L * 1024 * 1024 * 1024;

    /**
     * Physical offset of the XML in generated files.
     */
    private static final long XML_OFFSET = 64;

    /**
     * Logical length of the XML in generated files.
     */
    private static final long XML_LENGTH = 20;

    /**
     * Minor version written in headers.
     */
    private static final int MINOR = 3;

    /**
     * Unsupported major version.
     */
    private static final int BAD_MAJOR = 2;

    /**
     * Page size that is not a power of two.
     */
    private static final long BAD_PAGE_SIZE = 12;

    /**
     * Page size under the minimum.
     */
    private static final long SMALL_PAGE_SIZE = 4;

    /**
     * Number of bytes of a file shorter than a header.
     */
    private static final int SHORT_FILE = 10;

    /**
     * Temporary folder.
     */
    @TempDir
    private File tempDir;

    /**
     * Checks that the header fields are read.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void constructor_whenHeaderIsValid_readsFields() throws IOException, GeometryDataException {
        final var file = writeFile("valid.e57", PAGE_SIZE);
        try (final var mapped = open(file)) {
            final var reader = new E57PagedReader(mapped);

            assertEquals(1, reader.getMajorVersion());
            assertEquals(MINOR, reader.getMinorVersion());
            assertEquals(file.length(), reader.getFileLength());
            assertEquals(XML_OFFSET, reader.getXmlOffset());
            assertEquals(XML_LENGTH, reader.getXmlLength());
            assertEquals(PAGE_SIZE, reader.getPageSize());
        }
    }

    /**
     * Checks that data written with the output is read back across page limits.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void read_whenRangeCrossesPages_returnsWrittenBytes() throws IOException, GeometryDataException {
        final var file = writeFile("cross.e57", PAGE_SIZE);
        final var expected = logicalBytes(PAGE_SIZE);
        try (final var mapped = open(file)) {
            final var reader = new E57PagedReader(mapped);

            for (final var start : new int[]{HEADER_LENGTH, PAYLOAD - 1, PAYLOAD, PAYLOAD + 1, 2 * PAYLOAD - 2}) {
                final var length = LOGICAL_LENGTH - start;
                final var actual = new byte[length];
                reader.read(start, actual, 0, length);
                final var slice = new byte[length];
                System.arraycopy(expected, start, slice, 0, length);
                assertArrayEquals(slice, actual);
            }
        }
    }

    /**
     * Checks the stored CRC of a known page with a mocked file access: pages of 8 bytes, where the header is the
     * physical start of the file, and the last page has the payload "1234" followed by the big endian CRC-32C F63AF4EE.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void read_whenPageHasKnownCrc_isAccepted() throws IOException, GeometryDataException {
        final var content = new byte[KNOWN_FILE_LENGTH];
        final var head = header(1, 0, KNOWN_FILE_LENGTH, 0, 0, TINY_PAGE_SIZE, "ASTM-E57");
        System.arraycopy(head, 0, content, 0, head.length);
        final var knownPage = new byte[]{'1', '2', '3', '4', (byte) 0xF6, 0x3A, (byte) 0xF4, (byte) 0xEE};
        System.arraycopy(knownPage, 0, content, KNOWN_FILE_LENGTH - TINY_PAGE_SIZE, TINY_PAGE_SIZE);
        final var mock = mock(AbstractFileAccess.class);
        final var position = new AtomicLong();
        doAnswer(invocation -> {
            position.set(invocation.<Long>getArgument(0));
            return null;
        }).when(mock).seek(anyLong());
        doAnswer(invocation -> {
            final byte[] dst = invocation.getArgument(0);
            final int off = invocation.getArgument(1);
            final int len = invocation.getArgument(2);
            final var start = (int) position.get();
            System.arraycopy(content, start, dst, off, len);
            position.set(start + len);
            return len;
        }).when(mock).read(any(byte[].class), anyInt(), anyInt());

        final var reader = new E57PagedReader(mock);
        final var actual = new byte[KNOWN_PAYLOAD];
        reader.read(reader.toLogical(KNOWN_FILE_LENGTH - TINY_PAGE_SIZE), actual, 0, actual.length);

        assertArrayEquals(new byte[]{'1', '2', '3', '4'}, actual);
    }

    /**
     * Checks that a corrupted byte is reported with the page number.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void read_whenByteIsCorrupted_throwsGeometryDataExceptionWithPage() throws IOException, GeometryDataException {
        final var file = writeFile("corrupt.e57", PAGE_SIZE);
        final var bytes = Files.readAllBytes(file.toPath());
        bytes[2 * PAGE_SIZE + 5] ^= 1;
        Files.write(file.toPath(), bytes);
        try (final var mapped = open(file)) {
            final var reader = new E57PagedReader(mapped);
            final var buffer = new byte[1];

            reader.read(0, buffer, 0, 1);
            final var e = assertThrows(GeometryDataException.class, () -> reader.read(2L * PAYLOAD, buffer, 0, 1));

            assertTrue(e.getMessage().contains("page 2"));
        }
    }

    /**
     * Checks that reading past the end of the file fails.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void read_whenPositionIsOutsideFile_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var file = writeFile("outside.e57", PAGE_SIZE);
        try (final var mapped = open(file)) {
            final var reader = new E57PagedReader(mapped);
            final var buffer = new byte[1];
            final var beyond = reader.toLogical(file.length());

            assertThrows(GeometryDataException.class, () -> reader.read(beyond, buffer, 0, 1));
        }
    }

    /**
     * Checks the conversion of positions at page limits.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void toPhysical_whenPositionsAtPageLimits_convertsBothWays() throws IOException, GeometryDataException {
        final var file = writeFile("positions.e57", PAGE_SIZE);
        try (final var mapped = open(file)) {
            final var reader = new E57PagedReader(mapped);

            assertEquals(0, reader.toPhysical(0));
            assertEquals(PAYLOAD - 1, reader.toPhysical(PAYLOAD - 1));
            assertEquals(PAGE_SIZE, reader.toPhysical(PAYLOAD));
            assertEquals(PAGE_SIZE + 1, reader.toPhysical(PAYLOAD + 1));
            assertEquals(0, reader.toLogical(0));
            assertEquals(PAYLOAD - 1, reader.toLogical(PAYLOAD - 1));
            assertEquals(PAYLOAD, reader.toLogical(PAGE_SIZE));
            assertEquals(PAYLOAD + 1, reader.toLogical(PAGE_SIZE + 1));
        }
    }

    /**
     * Checks that the input stream gives a logical range, byte by byte and in blocks.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void newInputStream_whenRangeCrossesPages_returnsRange() throws IOException, GeometryDataException {
        final var file = writeFile("stream.e57", PAGE_SIZE);
        final var expected = logicalBytes(PAGE_SIZE);
        final var start = PAYLOAD - 3;
        final var length = PAYLOAD + 10;
        try (final var mapped = open(file)) {
            final var reader = new E57PagedReader(mapped);

            try (final var in = reader.newInputStream(start, length)) {
                final var slice = new byte[length];
                System.arraycopy(expected, start, slice, 0, length);
                assertEquals(slice[0] & BYTE_MASK, in.read());
                assertEquals(0, in.read(new byte[1], 0, 0));
                final var rest = in.readAllBytes();
                assertEquals(length - 1, rest.length);
                assertEquals(slice[length - 1], rest[rest.length - 1]);
                assertEquals(-1, in.read());
                assertEquals(-1, in.read(new byte[1], 0, 1));
            }
        }
    }

    /**
     * Checks that a wrong signature is rejected.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void constructor_whenSignatureIsWrong_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var file = writeRaw("signature.e57", header(1, 0, PAGE_SIZE, 0, 0, PAGE_SIZE, "ASTM-E58"), PAGE_SIZE);

        assertThrows(GeometryDataException.class, () -> new E57PagedReader(open(file)));
    }

    /**
     * Checks that an unsupported major version is rejected.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void constructor_whenMajorVersionIsNotSupported_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var file = writeRaw("major.e57", header(BAD_MAJOR, 0, PAGE_SIZE, 0, 0, PAGE_SIZE, "ASTM-E57"),
                PAGE_SIZE);

        assertThrows(GeometryDataException.class, () -> new E57PagedReader(open(file)));
    }

    /**
     * Checks that a page size that is not a power of two is rejected.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void constructor_whenPageSizeIsNotPowerOfTwo_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var file = writeRaw("pow.e57", header(1, 0, PAGE_SIZE, 0, 0, BAD_PAGE_SIZE, "ASTM-E57"), PAGE_SIZE);

        assertThrows(GeometryDataException.class, () -> new E57PagedReader(open(file)));
    }

    /**
     * Checks that a page size under 8 is rejected.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void constructor_whenPageSizeIsTooSmall_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var file = writeRaw("small.e57", header(1, 0, PAGE_SIZE, 0, 0, SMALL_PAGE_SIZE, "ASTM-E57"),
                PAGE_SIZE);

        assertThrows(GeometryDataException.class, () -> new E57PagedReader(open(file)));
    }

    /**
     * Checks that a file shorter than its header is rejected.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void constructor_whenFileIsShorterThanHeader_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var file = new File(tempDir, "short.e57");
        Files.write(file.toPath(), new byte[SHORT_FILE]);

        assertThrows(GeometryDataException.class, () -> new E57PagedReader(open(file)));
    }

    /**
     * Checks that a file shorter than the length in its header is rejected.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void constructor_whenFileIsShorterThanStated_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var file = writeRaw("truncated.e57", header(1, 0, 4L * PAGE_SIZE, 0, 0, PAGE_SIZE, "ASTM-E57"),
                PAGE_SIZE);

        assertThrows(GeometryDataException.class, () -> new E57PagedReader(open(file)));
    }

    /**
     * Checks that a length that is not a multiple of the page size is rejected.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void constructor_whenLengthIsNotMultipleOfPageSize_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var file = writeRaw("multiple.e57", header(1, 0, PAGE_SIZE + 1, 0, 0, PAGE_SIZE, "ASTM-E57"),
                2 * PAGE_SIZE);

        assertThrows(GeometryDataException.class, () -> new E57PagedReader(open(file)));
    }

    /**
     * Checks that a truncated last read of an existing file access is reported (file access returning no data).
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void constructor_whenReaderEndsBeforeProbe_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var mock = mock(AbstractFileAccess.class);
        final var head = header(1, 0, PAGE_SIZE, 0, 0, PAGE_SIZE, "ASTM-E57");
        final var calls = new AtomicLong();
        doAnswer(invocation -> {
            if (calls.getAndIncrement() == 0) {
                System.arraycopy(head, 0, invocation.<byte[]>getArgument(0), 0, head.length);
                return head.length;
            }
            return -1;
        }).when(mock).read(any(byte[].class), anyInt(), anyInt());

        assertThrows(GeometryDataException.class, () -> new E57PagedReader(mock));
    }

    /**
     * Checks positions and reads above 2 GB with a mocked file access.
     *
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    @Test
    void read_whenFileIsOver2Gb_usesLongPositions() throws IOException, GeometryDataException {
        final var zeroPage = new ByteArrayOutputStream();
        final var out = new E57PagedOutput(zeroPage, BIG_PAGE_SIZE);
        out.write(new byte[BIG_PAGE_SIZE - 4]);
        final var blank = zeroPage.toByteArray();
        final var firstOut = new ByteArrayOutputStream();
        final var first = new E57PagedOutput(firstOut, BIG_PAGE_SIZE);
        first.write(header(1, 0, BIG_FILE_LENGTH, 0, 0, BIG_PAGE_SIZE, "ASTM-E57"));
        first.finish();
        final var firstPage = firstOut.toByteArray();

        final var mock = mock(AbstractFileAccess.class);
        final var position = new AtomicLong();
        final var maxSeek = new AtomicLong();
        doAnswer(invocation -> {
            final long pos = invocation.getArgument(0);
            position.set(pos);
            maxSeek.accumulateAndGet(pos, Math::max);
            return null;
        }).when(mock).seek(anyLong());
        doAnswer(invocation -> {
            final byte[] dst = invocation.getArgument(0);
            final int off = invocation.getArgument(1);
            final int len = invocation.getArgument(2);
            final var source = position.get() == 0 ? firstPage : blank;
            System.arraycopy(source, 0, dst, off, len);
            return len;
        }).when(mock).read(any(byte[].class), anyInt(), anyInt());

        final var reader = new E57PagedReader(mock);
        final var logical = reader.toLogical(BIG_FILE_LENGTH - BIG_PAGE_SIZE);
        final var buffer = new byte[KNOWN_PAYLOAD];
        reader.read(logical, buffer, 0, buffer.length);

        assertEquals(BIG_FILE_LENGTH, reader.getFileLength());
        assertEquals(BIG_FILE_LENGTH - BIG_PAGE_SIZE, reader.toPhysical(logical));
        assertTrue(maxSeek.get() > Integer.MAX_VALUE);
        assertArrayEquals(new byte[KNOWN_PAYLOAD], buffer);
    }

    // ---- helpers ----

    /**
     * Opens a file for reading.
     *
     * @param file file.
     * @return mapped file access.
     * @throws IOException if the file cannot be opened.
     */
    private static MappedFileAccess open(final File file) throws IOException {
        return new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
    }

    /**
     * Builds the logical content of the generated files: the header followed by arbitrary data.
     *
     * @param pageSize page size of the file.
     * @return logical bytes (header included).
     */
    private static byte[] logicalBytes(final int pageSize) {
        final var data = new byte[LOGICAL_LENGTH];
        final var head = header(1, MINOR, E57PagedOutput.physicalLength(LOGICAL_LENGTH, pageSize), XML_OFFSET,
                XML_LENGTH, pageSize, "ASTM-E57");
        System.arraycopy(head, 0, data, 0, head.length);
        for (var i = HEADER_LENGTH; i < LOGICAL_LENGTH; i++) {
            data[i] = (byte) (i * 7);
        }
        return data;
    }

    /**
     * Writes a valid file with the given page size.
     *
     * @param name     file name.
     * @param pageSize page size.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private File writeFile(final String name, final int pageSize) throws IOException {
        final var data = logicalBytes(pageSize);
        final var out = new ByteArrayOutputStream();
        final var paged = new E57PagedOutput(out, pageSize);
        paged.write(data);
        paged.finish();
        final var file = new File(tempDir, name);
        Files.write(file.toPath(), out.toByteArray());
        return file;
    }

    /**
     * Writes a file whose first logical bytes are the given header, followed by zeros up to some physical length.
     *
     * @param name     file name.
     * @param head     header.
     * @param physical physical size of the file, written as pages of 64 bytes.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private File writeRaw(final String name, final byte[] head, final int physical) throws IOException {
        final var out = new ByteArrayOutputStream();
        final var paged = new E57PagedOutput(out, PAGE_SIZE);
        paged.write(head);
        paged.finish();
        final var bytes = out.toByteArray();
        final var file = new File(tempDir, name);
        Files.write(file.toPath(), Arrays.copyOf(bytes, Math.min(bytes.length, physical)));
        return file;
    }

    /**
     * Builds a header of 48 bytes.
     *
     * @param major      major version.
     * @param minor      minor version.
     * @param fileLength physical length.
     * @param xmlOffset  physical offset of the XML.
     * @param xmlLength  logical length of the XML.
     * @param pageSize   page size.
     * @param signature  signature.
     * @return header.
     */
    private static byte[] header(final int major, final int minor, final long fileLength, final long xmlOffset,
                                 final long xmlLength, final long pageSize, final String signature) {
        final var buffer = ByteBuffer.allocate(HEADER_LENGTH).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(signature.getBytes(StandardCharsets.US_ASCII));
        buffer.putInt(major);
        buffer.putInt(minor);
        buffer.putLong(fileLength);
        buffer.putLong(xmlOffset);
        buffer.putLong(xmlLength);
        buffer.putLong(pageSize);
        return buffer.array();
    }
}
