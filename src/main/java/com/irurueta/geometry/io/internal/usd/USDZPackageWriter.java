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

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.zip.CRC32;

/**
 * Writes a USDZ package: an uncompressed ZIP archive whose entries are stored (method 0, no data descriptor and no
 * encryption) and whose data starts at a multiple of 64 bytes, as the USDZ specification requires.
 * <p>
 * It is written here instead of using {@link java.util.zip.ZipOutputStream} because that class cannot guarantee
 * stored entries with aligned data. Alignment is obtained, as OpenUSD's {@code zipFile.cpp} does, with a padding
 * extra field in the local header of each entry. Like OpenUSD, ZIP64 is not supported: a package is limited to
 * 4 GiB and 65535 files, and anything over that is an {@link IOException} that tells to write a plain layer.
 * <p>
 * The date of every entry is fixed, so the same input always produces the same bytes. Names are encoded as UTF-8.
 * The memory used grows with the number of files (name, CRC, size and offset of each one), never with their size.
 */
public class USDZPackageWriter implements Closeable {

    /**
     * Largest value that a 32 bit field of a ZIP file holds.
     */
    public static final long MAX_UINT32 = 0xFFFFFFFFL;

    /**
     * Largest number of files that the end record of a ZIP file counts without ZIP64.
     */
    public static final int MAX_FILES = 0xFFFF;

    /**
     * Alignment in bytes of the data of every entry.
     */
    static final int DATA_ALIGNMENT = 64;

    /**
     * Estimated bytes that each entry adds to its data (local header, padding and central directory header) used
     * by {@link #checkZipLimits(int, long)}, which does not know the names.
     */
    private static final int ESTIMATED_OVERHEAD_PER_FILE = 512;

    /**
     * Size in bytes of a local file header, without name and extra field.
     */
    private static final int LOCAL_HEADER_SIZE = 30;

    /**
     * Size in bytes of a central directory header, without name.
     */
    private static final int CENTRAL_HEADER_SIZE = 46;

    /**
     * Size in bytes of the end of central directory record.
     */
    private static final int END_RECORD_SIZE = 22;

    /**
     * Size in bytes of the header of an extra field.
     */
    private static final int EXTRA_HEADER_SIZE = 4;

    /**
     * Identifier of the padding extra field (arbitrary, unreserved, the one that OpenUSD uses).
     */
    private static final int PADDING_HEADER_ID = 0x1986;

    /**
     * Signature of a local file header.
     */
    private static final int LOCAL_SIGNATURE = 0x04034b50;

    /**
     * Signature of a central directory header.
     */
    private static final int CENTRAL_SIGNATURE = 0x02014b50;

    /**
     * Signature of the end of central directory record.
     */
    private static final int END_SIGNATURE = 0x06054b50;

    /**
     * Version needed to extract and version made by (2.0).
     */
    private static final short VERSION = 20;

    /**
     * General purpose flags: bit 11 states that names are UTF-8.
     */
    private static final short FLAGS_UTF8 = 0x0800;

    /**
     * Fixed modification time (00:00:00) in MS-DOS format.
     */
    private static final short DOS_TIME = 0;

    /**
     * Fixed modification date (1980-01-01) in MS-DOS format.
     */
    private static final short DOS_DATE = 0x0021;

    /**
     * Size in bytes of the block used to copy data.
     */
    private static final int COPY_BLOCK_SIZE = 64 * 1024;

    /**
     * Largest length in bytes of a name.
     */
    private static final int MAX_NAME_BYTES = 0xFFFF;

    /**
     * Largest padding in bytes that an entry needs (alignment minus one, plus one alignment when it is under the
     * size of an extra field header).
     */
    private static final int MAX_PADDING = 2 * DATA_ALIGNMENT;

    /**
     * Output where the package is written. It is never closed.
     */
    private final OutputStream out;

    /**
     * Largest size or offset accepted.
     */
    private final long maxSize;

    /**
     * Largest number of files accepted.
     */
    private final int maxFiles;

    /**
     * Names already added.
     */
    private final HashSet<String> names = new HashSet<>();

    /**
     * Central directory entries of the files added.
     */
    private final ArrayList<Entry> entries = new ArrayList<>();

    /**
     * Padding bytes (all zero) written after the header of the extra field.
     */
    private final byte[] zeros = new byte[MAX_PADDING];

    /**
     * Block used to copy data.
     */
    private final byte[] block = new byte[COPY_BLOCK_SIZE];

    /**
     * Number of bytes written so far.
     */
    private long position;

    /**
     * Indicates that the package has been completed.
     */
    private boolean closed;

    /**
     * Constructor with lower limits, for tests.
     *
     * @param out      output where the package is written.
     * @param maxSize  largest size or offset accepted.
     * @param maxFiles largest number of files accepted.
     */
    public USDZPackageWriter(final OutputStream out, final long maxSize, final int maxFiles) {
        if (out == null) {
            throw new IllegalArgumentException("out must not be null");
        }
        this.out = out;
        this.maxSize = maxSize;
        this.maxFiles = maxFiles;
    }

    /**
     * Constructor.
     *
     * @param out output where the package is written. It is flushed but never closed by this class.
     */
    USDZPackageWriter(final OutputStream out) {
        this(out, MAX_UINT32, MAX_FILES);
    }

    /**
     * Writes the central directory and the end record. The output is flushed but not closed. Calling it again has
     * no effect. The directory always starts within the limit, because {@code add} rejects data that would end
     * beyond it.
     *
     * @throws IOException if writing fails.
     */
    @Override
    public void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;

        final var directoryOffset = position;
        for (final var entry : entries) {
            final var buffer = ByteBuffer.allocate(CENTRAL_HEADER_SIZE + entry.name.length)
                    .order(ByteOrder.LITTLE_ENDIAN);
            buffer.putInt(CENTRAL_SIGNATURE);
            buffer.putShort(VERSION);
            buffer.putShort(VERSION);
            buffer.putShort(FLAGS_UTF8);
            buffer.putShort((short) 0);
            buffer.putShort(DOS_TIME);
            buffer.putShort(DOS_DATE);
            buffer.putInt((int) entry.crc);
            buffer.putInt((int) entry.size);
            buffer.putInt((int) entry.size);
            buffer.putShort((short) entry.name.length);
            buffer.putShort((short) 0);
            buffer.putShort((short) 0);
            buffer.putShort((short) 0);
            buffer.putShort((short) 0);
            buffer.putInt(0);
            buffer.putInt((int) entry.offset);
            buffer.put(entry.name);
            write(buffer.array(), 0, buffer.position());
        }
        final var directorySize = position - directoryOffset;

        final var end = ByteBuffer.allocate(END_RECORD_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        end.putInt(END_SIGNATURE);
        end.putShort((short) 0);
        end.putShort((short) 0);
        end.putShort((short) entries.size());
        end.putShort((short) entries.size());
        end.putInt((int) directorySize);
        end.putInt((int) directoryOffset);
        end.putShort((short) 0);
        write(end.array(), 0, END_RECORD_SIZE);
        out.flush();
    }

    /**
     * Same as {@link #checkZipLimits(int, long)} with explicit limits, for tests.
     *
     * @param fileCount     number of files of the package.
     * @param totalDataSize sum of the sizes in bytes of the data of all files.
     * @param maxSize       largest size or offset accepted.
     * @param maxFiles      largest number of files accepted.
     * @throws IOException if there are more files or more bytes than accepted.
     */
    public static void checkLimits(final int fileCount, final long totalDataSize, final long maxSize,
            final int maxFiles) throws IOException {
        if (fileCount > maxFiles) {
            throw new IOException(tooManyFilesMessage(fileCount, maxFiles));
        }
        if (totalDataSize + (long) fileCount * ESTIMATED_OVERHEAD_PER_FILE > maxSize) {
            throw new IOException(tooLargeMessage(maxSize));
        }
    }

    /**
     * Adds a file to the package. Its data is copied and must have exactly the given size and CRC.
     *
     * @param name file name inside the package, using {@code /} as separator.
     * @param size number of bytes of the data.
     * @param crc  CRC-32 of the data.
     * @param data data of the file. It is read and not closed.
     * @throws IOException              if the package is closed, a limit is exceeded, the data does not have the
     *                                  given size or CRC, or writing fails.
     * @throws IllegalArgumentException if the name is null, empty, too long or repeated, or the size is negative.
     */
    public void add(final String name, final long size, final long crc, final InputStream data) throws IOException {
        if (closed) {
            throw new IOException("package is closed");
        }
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("name must not be empty");
        }
        if (size < 0 || data == null) {
            throw new IllegalArgumentException("size must not be negative and data must not be null");
        }
        final var nameBytes = name.getBytes(StandardCharsets.UTF_8);
        if (nameBytes.length > MAX_NAME_BYTES) {
            throw new IllegalArgumentException("name is too long");
        }
        if (names.contains(name)) {
            throw new IllegalArgumentException("repeated name: " + name);
        }
        if (entries.size() >= maxFiles) {
            throw new IOException(tooManyFilesMessage(entries.size() + 1, maxFiles));
        }
        if (size > maxSize || position > maxSize) {
            throw new IOException(tooLargeMessage(maxSize));
        }

        final var dataStart = position + LOCAL_HEADER_SIZE + nameBytes.length;
        final var padding = paddingFor(dataStart);
        if (dataStart + padding + size > maxSize) {
            throw new IOException(tooLargeMessage(maxSize));
        }

        final var extraLength = padding > 0 ? EXTRA_HEADER_SIZE : 0;
        final var header = ByteBuffer.allocate(LOCAL_HEADER_SIZE + nameBytes.length + extraLength)
                .order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(LOCAL_SIGNATURE);
        header.putShort(VERSION);
        header.putShort(FLAGS_UTF8);
        header.putShort((short) 0);
        header.putShort(DOS_TIME);
        header.putShort(DOS_DATE);
        header.putInt((int) crc);
        header.putInt((int) size);
        header.putInt((int) size);
        header.putShort((short) nameBytes.length);
        header.putShort((short) padding);
        header.put(nameBytes);
        if (padding > 0) {
            header.putShort((short) PADDING_HEADER_ID);
            header.putShort((short) (padding - EXTRA_HEADER_SIZE));
        }
        final var localOffset = position;
        write(header.array(), 0, header.position());
        if (padding > EXTRA_HEADER_SIZE) {
            write(zeros, 0, padding - EXTRA_HEADER_SIZE);
        }

        copy(size, crc, data);

        names.add(name);
        entries.add(new Entry(nameBytes, crc, size, localOffset));
    }

    /**
     * Checks, before the output is opened, that a package with the given files can be written. It is an estimation
     * of the offsets, because names are not known: {@link #add(String, long, long, InputStream)} checks the exact
     * values.
     *
     * @param fileCount     number of files of the package.
     * @param totalDataSize sum of the sizes in bytes of the data of all files.
     * @throws IOException if there are more than 65535 files or the package would be over 4 GiB.
     */
    static void checkZipLimits(final int fileCount, final long totalDataSize) throws IOException {
        checkLimits(fileCount, totalDataSize, MAX_UINT32, MAX_FILES);
    }

    /**
     * Gets the padding needed so that data starting after the given position, once the extra field is written, is
     * a multiple of the alignment.
     *
     * @param dataStart position where data would start without padding.
     * @return number of bytes of the extra field (header included), or 0 if none is needed.
     */
    private static int paddingFor(final long dataStart) {
        var padding = (int) (DATA_ALIGNMENT - (dataStart % DATA_ALIGNMENT));
        if (padding == DATA_ALIGNMENT) {
            padding = 0;
        } else if (padding < EXTRA_HEADER_SIZE) {
            padding += DATA_ALIGNMENT;
        }
        return padding;
    }

    /**
     * Builds the message of too many files.
     *
     * @param count    number of files.
     * @param maxFiles limit.
     * @return message.
     */
    private static String tooManyFilesMessage(final int count, final int maxFiles) {
        return "A USDZ package cannot have more than " + maxFiles + " files (" + count
                + "). Write a plain USDC or USDA layer instead.";
    }

    /**
     * Builds the message of a package that is too large.
     *
     * @param maxSize limit.
     * @return message.
     */
    private static String tooLargeMessage(final long maxSize) {
        return "A USDZ package cannot be larger than " + maxSize
                + " bytes (ZIP64 is not supported by USD). Write a plain USDC or USDA layer instead.";
    }

    /**
     * Copies the data of a file, checking its size and CRC.
     *
     * @param size expected size.
     * @param crc  expected CRC-32.
     * @param data source.
     * @throws IOException if the data does not match or writing fails.
     */
    private void copy(final long size, final long crc, final InputStream data) throws IOException {
        final var checksum = new CRC32();
        var remaining = size;
        while (remaining > 0) {
            final var read = data.read(block, 0, (int) Math.min(block.length, remaining));
            if (read < 0) {
                throw new IOException("data is shorter than the declared size " + size);
            }
            checksum.update(block, 0, read);
            write(block, 0, read);
            remaining -= read;
        }
        if (data.read() >= 0) {
            throw new IOException("data is longer than the declared size " + size);
        }
        if (checksum.getValue() != (crc & MAX_UINT32)) {
            throw new IOException("data does not match the declared CRC");
        }
    }

    /**
     * Writes bytes and counts them.
     *
     * @param bytes  source.
     * @param offset first byte.
     * @param length number of bytes.
     * @throws IOException if writing fails.
     */
    private void write(final byte[] bytes, final int offset, final int length) throws IOException {
        out.write(bytes, offset, length);
        position += length;
    }

    /**
     * Central directory data of a file.
     *
     * @param name   UTF-8 name.
     * @param crc    CRC-32.
     * @param size   size in bytes.
     * @param offset offset of the local header.
     */
    private record Entry(byte[] name, long crc, long size, long offset) {
    }
}
