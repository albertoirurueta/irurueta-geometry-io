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
package com.irurueta.geometry.io;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Objects;

/**
 * Read only random access file that keeps some pages of the file in memory.
 * {@link RandomAccessFile} makes a system call for every value (or every character of a line) that is read, which is
 * too slow for large files. Loaders alternate between faces and vertices that are located far from each other, so
 * several pages are kept instead of a single one.
 * Memory usage does not depend on the size of the file.
 * Contents that have already been read are not refreshed if another process modifies them, but data appended to the
 * file can be read.
 */
final class BufferedRandomAccessFile extends RandomAccessFile {

    /**
     * Size of each page in bytes.
     */
    static final int PAGE_SIZE = 8192;

    /**
     * Number of pages kept in memory.
     */
    static final int PAGE_COUNT = 64;

    /**
     * Mask to convert a byte to its unsigned value.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * Pages kept in memory. The page {@code n} of the file is always stored at {@code n % PAGE_COUNT}.
     */
    private final byte[][] pages = new byte[PAGE_COUNT][];

    /**
     * Position in the file of the first byte of each page in memory.
     */
    private final long[] pageStarts = new long[PAGE_COUNT];

    /**
     * Number of valid bytes of each page in memory.
     */
    private final int[] pageLengths = new int[PAGE_COUNT];

    /**
     * Position in the file of the next byte to be read.
     */
    private long position;

    /**
     * Last known length of the file.
     */
    private long knownLength;

    /**
     * Constructor.
     *
     * @param file file to be read.
     * @throws IOException if file does not exist or cannot be read.
     */
    BufferedRandomAccessFile(final File file) throws IOException {
        super(file, "r");
    }

    /**
     * Reads a byte.
     *
     * @return the byte as an integer between 0 and 255, or -1 if the end of the file has been reached.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public int read() throws IOException {
        final var slot = loadPage();
        if (slot < 0) {
            return -1;
        }
        final var value = pages[slot][(int) (position - pageStarts[slot])] & BYTE_MASK;
        position++;
        return value;
    }

    /**
     * Reads up to the length of provided array.
     *
     * @param b array where data is stored.
     * @return number of bytes read, or -1 if the end of the file has been reached.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public int read(final byte[] b) throws IOException {
        return read(b, 0, b.length);
    }

    /**
     * Reads up to {@code len} bytes. Less bytes are only returned at the end of the file.
     *
     * @param b   array where data is stored.
     * @param off position of the array where the first byte is stored.
     * @param len maximum number of bytes to be read.
     * @return number of bytes read, or -1 if the end of the file has been reached.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public int read(final byte[] b, final int off, final int len) throws IOException {
        Objects.checkFromIndexSize(off, len, b.length);
        var count = 0;
        while (count < len) {
            final var slot = loadPage();
            if (slot < 0) {
                return count > 0 ? count : -1;
            }
            final var offset = (int) (position - pageStarts[slot]);
            final var copied = Math.min(len - count, pageLengths[slot] - offset);
            System.arraycopy(pages[slot], offset, b, off + count, copied);
            position += copied;
            count += copied;
        }
        return count;
    }

    /**
     * Gets the position of the next byte to be read.
     *
     * @return position in the file.
     */
    @Override
    public long getFilePointer() {
        return position;
    }

    /**
     * Sets the position of the next byte to be read. It can be beyond the end of the file.
     *
     * @param pos position in the file.
     * @throws IOException if position is negative.
     */
    @Override
    public void seek(final long pos) throws IOException {
        if (pos < 0) {
            throw new IOException("Negative seek offset");
        }
        position = pos;
    }

    /**
     * Gets the length of the file. It is only requested to the operating system when the last known length has been
     * reached, since loaders check whether the file has ended after every value.
     *
     * @return length of the file in bytes.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public long length() throws IOException {
        if (position >= knownLength) {
            knownLength = super.length();
        }
        return knownLength;
    }

    /**
     * Makes sure that the page containing the current position is in memory.
     *
     * @return index of the page in memory, or -1 if the end of the file has been reached.
     * @throws IOException if an I/O error occurs.
     */
    private int loadPage() throws IOException {
        final var page = position / PAGE_SIZE;
        final var slot = (int) (page % PAGE_COUNT);
        final var start = page * PAGE_SIZE;
        if (pageStarts[slot] == start && position - start < pageLengths[slot]) {
            return slot;
        }

        if (pages[slot] == null) {
            pages[slot] = new byte[PAGE_SIZE];
        }
        // the page is not valid if reading fails
        pageLengths[slot] = 0;
        pageStarts[slot] = start;
        super.seek(start);
        var length = 0;
        while (length < PAGE_SIZE) {
            final var n = super.read(pages[slot], length, PAGE_SIZE - length);
            if (n < 0) {
                break;
            }
            length += n;
        }
        pageLengths[slot] = length;
        return position - start < length ? slot : -1;
    }
}
