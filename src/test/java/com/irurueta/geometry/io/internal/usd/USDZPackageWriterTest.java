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
package com.irurueta.geometry.io.internal.usd;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link USDZPackageWriter}.
 */
class USDZPackageWriterTest {

    /**
     * Maximum size of random contents.
     */
    private static final int MAX_RANDOM_CONTENT = 1000;

    /**
     * Name length just below the one that needs a second alignment block.
     */
    private static final int NAME_LENGTH_BELOW = 31;

    /**
     * Name length that is on the limit of the alignment.
     */
    private static final int NAME_LENGTH_AT = 32;

    /**
     * Name length just above the limit of the alignment.
     */
    private static final int NAME_LENGTH_ABOVE = 33;

    /**
     * Mask to read an unsigned short.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xFFFF;

    /**
     * Size of the end of central directory record.
     */
    private static final int END_OF_CENTRAL_DIRECTORY_SIZE = 22;

    /**
     * Length of a name that is too long for a ZIP entry.
     */
    private static final int NAME_TOO_LONG = 0x10000;

    /**
     * Size of the content used in size mismatch checks.
     */
    private static final int CONTENT_SIZE = 3;

    /**
     * Declared size that is bigger than the content.
     */
    private static final int CONTENT_SIZE_TOO_BIG = 4;

    /**
     * Declared size that is smaller than the content.
     */
    private static final int CONTENT_SIZE_TOO_SMALL = 2;

    /**
     * Size of an additional content.
     */
    private static final int EXTRA_SIZE = 100;

    /**
     * Bytes left free below the maximum size.
     */
    private static final int FITS_MARGIN = 120;

    /**
     * Total size that is over the limit of ZIP64-less archives.
     */
    private static final long OVER_SIZE_LIMIT = 0xFFFFFFFFL;

    /**
     * Small size used in limit checks.
     */
    private static final long SMALL_SIZE = 1000;

    /**
     * Seed of the random data.
     */
    private static final long SEED = 987654L;

    /**
     * Alignment of the data in bytes.
     */
    private static final int ALIGNMENT = 64;

    /**
     * Size of a local file header without name and extra field.
     */
    private static final int LOCAL_HEADER_SIZE = 30;

    /**
     * Signature of a local file header.
     */
    private static final int LOCAL_SIGNATURE = 0x04034b50;

    /**
     * Offset of the name length in a local header.
     */
    private static final int NAME_LENGTH_OFFSET = 26;

    /**
     * Offset of the extra field length in a local header.
     */
    private static final int EXTRA_LENGTH_OFFSET = 28;

    /**
     * Offset of the compressed size in a local header.
     */
    private static final int SIZE_OFFSET = 18;

    /**
     * Size of the extra field header.
     */
    private static final int EXTRA_HEADER_SIZE = 4;

    /**
     * Number of entries of the main package.
     */
    private static final int ENTRIES = 5;

    /**
     * Size of the largest random entry.
     */
    private static final int LARGE_SIZE = 200_000;

    /**
     * Lower limit of files used in tests.
     */
    private static final int LOW_MAX_FILES = 2;

    /**
     * Lower limit of size used in tests.
     */
    private static final long LOW_MAX_SIZE = 300;

    /**
     * Most files of a package.
     */
    private static final int MAX_FILES = 65535;

    /**
     * Temporary folder.
     */
    @TempDir
    private File tempDir;

    /**
     * Checks that a package is read back by {@link ZipFile} with names, sizes, CRC and contents.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void add_whenSeveralEntries_zipFileReadsThemBack() throws IOException {
        final var random = new Random(SEED);
        final var names = new String[ENTRIES];
        final var contents = new byte[ENTRIES][];
        final var sizes = new int[]{0, 1, 63, 64, LARGE_SIZE};
        for (var i = 0; i < ENTRIES; i++) {
            names[i] = i == 0 ? "root.usdc" : "textures/image" + i + ".png";
            contents[i] = new byte[sizes[i]];
            random.nextBytes(contents[i]);
        }

        final var bytes = write(names, contents);
        final var file = new File(tempDir, "package.usdz");
        Files.write(file.toPath(), bytes);

        try (var zip = new ZipFile(file)) {
            assertEquals(ENTRIES, zip.size());
            for (var i = 0; i < ENTRIES; i++) {
                final var entry = zip.getEntry(names[i]);
                assertEquals(contents[i].length, entry.getSize());
                assertEquals(contents[i].length, entry.getCompressedSize());
                assertEquals(0, entry.getMethod());
                assertEquals(crc(contents[i]), entry.getCrc());
                try (var in = zip.getInputStream(entry)) {
                    assertArrayEquals(contents[i], in.readAllBytes());
                }
            }
        }
    }

    /**
     * Checks that the data of every entry starts at a multiple of 64 bytes.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void add_whenSeveralEntries_dataIsAligned() throws IOException {
        final var random = new Random(SEED);
        final var names = new String[ENTRIES];
        final var contents = new byte[ENTRIES][];
        for (var i = 0; i < ENTRIES; i++) {
            names[i] = "a".repeat(i * 7 + 1) + ".bin";
            contents[i] = new byte[random.nextInt(MAX_RANDOM_CONTENT)];
            random.nextBytes(contents[i]);
        }

        final var starts = dataStarts(write(names, contents));

        assertEquals(ENTRIES, starts.length);
        for (final var start : starts) {
            assertEquals(0, start % ALIGNMENT);
        }
    }

    /**
     * Checks alignment when the padding needed for the first entry is 1, 2 or 3 bytes, less than the header of an
     * extra field.
     *
     * @param nameLength length of the name that leaves a short padding.
     * @throws IOException if an error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {NAME_LENGTH_BELOW, NAME_LENGTH_AT, NAME_LENGTH_ABOVE})
    void add_whenPaddingIsUnderExtraHeader_dataIsAlignedWithAnotherBlock(final int nameLength) throws IOException {
        final var name = "n".repeat(nameLength);
        final var content = new byte[]{1, 2, 3};

        final var bytes = write(new String[]{name}, new byte[][]{content});

        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var extraLength = buffer.getShort(EXTRA_LENGTH_OFFSET) & UNSIGNED_SHORT_MASK;
        assertTrue(extraLength >= EXTRA_HEADER_SIZE);
        assertEquals(2 * ALIGNMENT, dataStarts(bytes)[0]);
    }

    /**
     * Checks that two writes of the same input give the same bytes.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void add_whenWrittenTwice_bytesAreEqual() throws IOException {
        final var names = new String[]{"root.usda", "textures/x.png"};
        final var contents = new byte[][]{"#usda 1.0".getBytes(StandardCharsets.UTF_8), {1, 2, 3, 4}};

        assertArrayEquals(write(names, contents), write(names, contents));
    }

    /**
     * Checks that names are written as UTF-8.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void add_whenNameIsNotAscii_nameIsReadAsUtf8() throws IOException {
        final var name = "textures/\u00e1\u00f1\u4e2d\ud83d\ude00.png";
        final var content = new byte[]{9, 8, 7};
        final var file = new File(tempDir, "utf8.usdz");

        Files.write(file.toPath(), write(new String[]{name}, new byte[][]{content}));

        try (var zip = new ZipFile(file, StandardCharsets.UTF_8)) {
            final var entry = zip.getEntry(name);
            assertEquals(name, entry.getName());
            try (var in = zip.getInputStream(entry)) {
                assertArrayEquals(content, in.readAllBytes());
            }
        }
    }

    /**
     * Checks that a package without files is a valid empty ZIP.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void close_whenNoEntries_writesEmptyZip() throws IOException {
        final var bytes = write(new String[0], new byte[0][]);

        assertEquals(END_OF_CENTRAL_DIRECTORY_SIZE, bytes.length);
        final var file = new File(tempDir, "empty.usdz");
        Files.write(file.toPath(), bytes);
        try (var zip = new ZipFile(file)) {
            assertEquals(0, zip.size());
        }
    }

    /**
     * Checks that closing twice does nothing and adding after closing fails.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void close_whenCalledTwice_secondCallDoesNothingAndAddFails() throws IOException {
        final var out = new ByteArrayOutputStream();
        final var writer = new USDZPackageWriter(out);
        writer.close();
        final var length = out.size();

        writer.close();

        assertEquals(length, out.size());
        final var data = new ByteArrayInputStream(new byte[0]);
        assertThrows(IOException.class, () -> writer.add("a", 0, 0, data));
    }

    /**
     * Checks the invalid arguments.
     */
    @Test
    void add_whenArgumentsAreInvalid_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new USDZPackageWriter(null));
        final var writer = new USDZPackageWriter(new ByteArrayOutputStream());
        final var data = new ByteArrayInputStream(new byte[0]);
        assertThrows(IllegalArgumentException.class, () -> writer.add(null, 0, 0, data));
        assertThrows(IllegalArgumentException.class, () -> writer.add("", 0, 0, data));
        assertThrows(IllegalArgumentException.class, () -> writer.add("a", -1, 0, data));
        assertThrows(IllegalArgumentException.class, () -> writer.add("a", 0, 0, null));
        assertThrows(IllegalArgumentException.class, () -> writer.add("a".repeat(NAME_TOO_LONG), 0, 0, data));
    }

    /**
     * Checks that a repeated name is rejected.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void add_whenNameIsRepeated_throwsIllegalArgumentException() throws IOException {
        final var writer = new USDZPackageWriter(new ByteArrayOutputStream());
        writer.add("a", 0, 0, new ByteArrayInputStream(new byte[0]));

        final var data = new ByteArrayInputStream(new byte[0]);
        assertThrows(IllegalArgumentException.class, () -> writer.add("a", 0, 0, data));
    }

    /**
     * Checks that data that does not match the declared size or CRC is rejected.
     */
    @Test
    void add_whenDataDoesNotMatch_throwsIOException() {
        final var content = new byte[]{1, 2, 3};
        final var crc = crc(content);

        assertThrows(IOException.class, () -> new USDZPackageWriter(new ByteArrayOutputStream())
                .add("a", CONTENT_SIZE_TOO_BIG, crc, new ByteArrayInputStream(content)));
        assertThrows(IOException.class, () -> new USDZPackageWriter(new ByteArrayOutputStream())
                .add("a", CONTENT_SIZE_TOO_SMALL, crc, new ByteArrayInputStream(content)));
        assertThrows(IOException.class, () -> new USDZPackageWriter(new ByteArrayOutputStream())
                .add("a", CONTENT_SIZE, crc + 1, new ByteArrayInputStream(content)));
    }

    /**
     * Checks that more files than allowed are rejected.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void add_whenTooManyFiles_throwsIOExceptionSayingToWriteAPlainLayer() throws IOException {
        final var writer = new USDZPackageWriter(new ByteArrayOutputStream(), LOW_MAX_SIZE * 10, LOW_MAX_FILES);
        for (var i = 0; i < LOW_MAX_FILES; i++) {
            writer.add("f" + i, 0, 0, new ByteArrayInputStream(new byte[0]));
        }

        final var data = new ByteArrayInputStream(new byte[0]);
        final var e = assertThrows(IOException.class, () -> writer.add("last", 0, 0, data));
        assertTrue(e.getMessage().contains("plain"));
    }

    /**
     * Checks that a size or an offset over the limit is rejected.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void add_whenSizeOrOffsetIsOverLimit_throwsIOExceptionSayingToWriteAPlainLayer() throws IOException {
        final var big = new byte[(int) LOW_MAX_SIZE + 1];
        final var writer = new USDZPackageWriter(new ByteArrayOutputStream(), LOW_MAX_SIZE, MAX_FILES);

        final var bigData = new ByteArrayInputStream(big);
        final var e = assertThrows(IOException.class, () -> writer.add("big", big.length, crc(big), bigData));
        assertTrue(e.getMessage().contains("plain"));

        // the header and padding make the end of the data go over the limit
        final var content = new byte[(int) LOW_MAX_SIZE - 40];
        final var data = new ByteArrayInputStream(content);
        assertThrows(IOException.class, () -> writer.add("x", content.length, crc(content), data));

        // a first entry fits, the offset of the next one does not
        final var second = new USDZPackageWriter(new ByteArrayOutputStream(), LOW_MAX_SIZE, MAX_FILES);
        final var fits = new byte[(int) LOW_MAX_SIZE - FITS_MARGIN];
        second.add("a", fits.length, crc(fits), new ByteArrayInputStream(fits));
        final var more = new ByteArrayInputStream(new byte[EXTRA_SIZE]);
        assertThrows(IOException.class, () -> second.add("b", EXTRA_SIZE, crc(new byte[EXTRA_SIZE]), more));
    }

    /**
     * Checks the early limits check.
     */
    @Test
    void checkLimits_whenOverLimits_throwsIOException() {
        assertThrows(IOException.class, () -> USDZPackageWriter.checkZipLimits(MAX_FILES + 1, 0));
        assertThrows(IOException.class, () -> USDZPackageWriter.checkZipLimits(1, OVER_SIZE_LIMIT));
        assertThrows(IOException.class,
                () -> USDZPackageWriter.checkLimits(LOW_MAX_FILES + 1, 0, SMALL_SIZE, LOW_MAX_FILES));
        assertThrows(IOException.class, () -> USDZPackageWriter.checkLimits(1, LOW_MAX_SIZE, LOW_MAX_SIZE, MAX_FILES));
    }

    /**
     * Checks that values inside the limits are accepted.
     *
     * @throws IOException if an error occurs.
     */
    @Test
    void checkLimits_whenInsideLimits_doesNotThrow() throws IOException {
        USDZPackageWriter.checkLimits(MAX_FILES, 0, Long.MAX_VALUE, MAX_FILES);
        USDZPackageWriter.checkZipLimits(1, SMALL_SIZE);
    }

    /**
     * Writes a package.
     *
     * @param names    names of the entries.
     * @param contents contents of the entries.
     * @return bytes of the package.
     * @throws IOException if an error occurs.
     */
    private static byte[] write(final String[] names, final byte[][] contents) throws IOException {
        final var out = new ByteArrayOutputStream();
        try (var writer = new USDZPackageWriter(out)) {
            for (var i = 0; i < names.length; i++) {
                writer.add(names[i], contents[i].length, crc(contents[i]), new ByteArrayInputStream(contents[i]));
            }
        }
        return out.toByteArray();
    }

    /**
     * Parses the local headers of a package, from its start, and gives where the data of each entry starts.
     *
     * @param bytes bytes of a package.
     * @return start of the data of each entry.
     */
    private static long[] dataStarts(final byte[] bytes) {
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var starts = new java.util.ArrayList<Long>();
        var position = 0;
        while (buffer.getInt(position) == LOCAL_SIGNATURE) {
            final var nameLength = buffer.getShort(position + NAME_LENGTH_OFFSET) & UNSIGNED_SHORT_MASK;
            final var extraLength = buffer.getShort(position + EXTRA_LENGTH_OFFSET) & UNSIGNED_SHORT_MASK;
            final var size = buffer.getInt(position + SIZE_OFFSET);
            final var start = position + LOCAL_HEADER_SIZE + nameLength + extraLength;
            starts.add((long) start);
            position = start + size;
        }
        return starts.stream().mapToLong(Long::longValue).toArray();
    }

    /**
     * Computes the CRC-32 of some bytes.
     *
     * @param bytes bytes.
     * @return CRC-32.
     */
    private static long crc(final byte[] bytes) {
        final var crc = new CRC32();
        crc.update(bytes);
        return crc.getValue();
    }
}
