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
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32C;

/**
 * Reads the logical bytes of an E57 file, which is split in pages of a fixed size whose last 4 bytes are the CRC-32C of
 * the other bytes of the page (stored big endian). Logical positions do not count those CRC bytes; physical positions
 * are positions in the file. The header of the file is part of the first page.
 * <p>
 * The CRC of a page is checked once, when the page is loaded in the only page buffer that is kept, so memory does not
 * depend on the size of the file. Positions are {@code long}, so files over 2 GB are supported.
 */
public final class E57PagedReader {

    /**
     * Message when the file is shorter than its header.
     */
    private static final String TOO_SHORT = "E57 file shorter than its header";

    /**
     * Prefix of the messages about a page.
     */
    private static final String PAGE = "E57 page ";

    /**
     * Offset of the major version in the header.
     */
    private static final int MAJOR_OFFSET = 8;

    /**
     * Offset of the minor version in the header.
     */
    private static final int MINOR_OFFSET = 12;

    /**
     * Offset of the physical file length in the header.
     */
    private static final int FILE_LENGTH_OFFSET = 16;

    /**
     * Offset of the physical offset of the XML in the header.
     */
    private static final int XML_OFFSET_OFFSET = 24;

    /**
     * Offset of the logical length of the XML in the header.
     */
    private static final int XML_LENGTH_OFFSET = 32;

    /**
     * Offset of the page size in the header.
     */
    private static final int PAGE_SIZE_OFFSET = 40;

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Bits in a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Underlying file access.
     */
    private final AbstractFileAccess fileAccess;

    /**
     * Major version of the file.
     */
    private final int majorVersion;

    /**
     * Minor version of the file.
     */
    private final int minorVersion;

    /**
     * Physical length of the file, as stated by the header.
     */
    private final long fileLength;

    /**
     * Physical offset of the XML section.
     */
    private final long xmlOffset;

    /**
     * Logical length of the XML section.
     */
    private final long xmlLength;

    /**
     * Page size in bytes, CRC included.
     */
    private final int pageSize;

    /**
     * Buffer of the page currently loaded.
     */
    private final byte[] page;

    /**
     * Index of the page held by {@link #page}, or -1.
     */
    private long loadedPage = -1;

    /**
     * Reads and checks the header of an E57 file.
     *
     * @param fileAccess file access positioned anywhere in the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the signature is wrong, the major version is not supported, the page size is not
     *                               a power of two of at least 8, or the file is shorter than its header says.
     */
    public E57PagedReader(final AbstractFileAccess fileAccess) throws IOException, GeometryDataException {
        this.fileAccess = fileAccess;
        final var header = new byte[E57Format.HEADER_LENGTH];
        fileAccess.seek(0);
        if (!readFully(header, 0, header.length)) {
            throw new GeometryDataException(TOO_SHORT);
        }
        final var signature = new String(header, 0, E57Format.SIGNATURE_LENGTH, StandardCharsets.US_ASCII);
        if (!E57Format.SIGNATURE.equals(signature)) {
            throw new GeometryDataException("Not an E57 file: wrong signature");
        }
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        majorVersion = buffer.getInt(MAJOR_OFFSET);
        minorVersion = buffer.getInt(MINOR_OFFSET);
        if (majorVersion != E57Format.MAJOR_VERSION) {
            throw new GeometryDataException("Unsupported E57 major version " + majorVersion);
        }
        fileLength = buffer.getLong(FILE_LENGTH_OFFSET);
        xmlOffset = buffer.getLong(XML_OFFSET_OFFSET);
        xmlLength = buffer.getLong(XML_LENGTH_OFFSET);
        final var size = buffer.getLong(PAGE_SIZE_OFFSET);
        if (size < E57Format.MIN_PAGE_SIZE || size > Integer.MAX_VALUE || Long.bitCount(size) != 1) {
            throw new GeometryDataException("Invalid E57 page size " + size);
        }
        pageSize = (int) size;
        if (fileLength < pageSize || fileLength % pageSize != 0 || xmlOffset < 0 || xmlLength < 0
                || xmlOffset >= fileLength) {
            throw new GeometryDataException("Invalid E57 header: inconsistent lengths");
        }
        page = new byte[pageSize];
        checkLength();
    }

    /**
     * Gets the physical offset of the XML section.
     *
     * @return physical offset.
     */
    public long getXmlOffset() {
        return xmlOffset;
    }

    /**
     * Gets the logical length of the XML section.
     *
     * @return logical length in bytes.
     */
    public long getXmlLength() {
        return xmlLength;
    }

    /**
     * Converts a physical position into a logical one.
     *
     * @param physical position in the file. It must not be inside the CRC of a page.
     * @return logical position.
     */
    public long toLogical(final long physical) {
        return physical / pageSize * (pageSize - E57Format.CRC_LENGTH) + physical % pageSize;
    }

    /**
     * Gives an input stream over a range of logical bytes (e.g. the XML section).
     *
     * @param logicalPosition logical position of the first byte.
     * @param length          number of bytes.
     * @return input stream. It does not close the reader. A {@link GeometryDataException} while reading is thrown as an
     * {@link IOException} whose cause it is.
     */
    public InputStream newInputStream(final long logicalPosition, final long length) {
        return new InputStream() {
            private long position = logicalPosition;
            private final long end = logicalPosition + length;

            @Override
            public int read() throws IOException {
                final var one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & BYTE_MASK;
            }

            @Override
            public int read(final byte[] b, final int off, final int len) throws IOException {
                if (len == 0) {
                    return 0;
                }
                if (position >= end) {
                    return -1;
                }
                final var count = (int) Math.min(len, end - position);
                try {
                    E57PagedReader.this.read(position, b, off, count);
                } catch (final GeometryDataException e) {
                    throw new IOException(e.getMessage(), e);
                }
                position += count;
                return count;
            }
        };
    }

    /**
     * Gets the major version.
     *
     * @return major version.
     */
    int getMajorVersion() {
        return majorVersion;
    }

    /**
     * Gets the minor version.
     *
     * @return minor version.
     */
    int getMinorVersion() {
        return minorVersion;
    }

    /**
     * Gets the physical length of the file stated by the header.
     *
     * @return physical length in bytes.
     */
    long getFileLength() {
        return fileLength;
    }

    /**
     * Gets the page size.
     *
     * @return page size in bytes, CRC included.
     */
    int getPageSize() {
        return pageSize;
    }

    /**
     * Converts a logical position into a physical one.
     *
     * @param logical logical position.
     * @return position in the file.
     */
    long toPhysical(final long logical) {
        final var payload = pageSize - E57Format.CRC_LENGTH;
        return logical / payload * pageSize + logical % payload;
    }

    /**
     * Reads logical bytes, checking the CRC of every page that has to be loaded.
     *
     * @param logicalPosition logical position of the first byte.
     * @param b               destination.
     * @param off             offset in the destination.
     * @param len             number of bytes to read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a page does not match its CRC or the range is outside the file.
     */
    void read(final long logicalPosition, final byte[] b, final int off, final int len)
            throws IOException, GeometryDataException {
        final var payload = pageSize - E57Format.CRC_LENGTH;
        var position = logicalPosition;
        var offset = off;
        var remaining = len;
        while (remaining > 0) {
            final var pageIndex = position / payload;
            loadPage(pageIndex);
            final var inPage = (int) (position % payload);
            final var count = Math.min(remaining, payload - inPage);
            System.arraycopy(page, inPage, b, offset, count);
            position += count;
            offset += count;
            remaining -= count;
        }
    }

    /**
     * Checks that the last byte of the file stated by the header exists.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is shorter than stated.
     */
    private void checkLength() throws IOException, GeometryDataException {
        final var probe = new byte[1];
        try {
            fileAccess.seek(fileLength - 1);
        } catch (final IllegalArgumentException e) {
            throw new GeometryDataException(TOO_SHORT, e);
        }
        if (fileAccess.read(probe, 0, 1) < 1) {
            throw new GeometryDataException(TOO_SHORT);
        }
    }

    /**
     * Loads a page in the buffer and checks its CRC, unless it is already loaded.
     *
     * @param pageIndex index of the page.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the page is outside the file, truncated or does not match its CRC.
     */
    private void loadPage(final long pageIndex) throws IOException, GeometryDataException {
        if (pageIndex == loadedPage) {
            return;
        }
        loadedPage = -1;
        if (pageIndex < 0 || (pageIndex + 1) * pageSize > fileLength) {
            throw new GeometryDataException("E57 position outside the file (page " + pageIndex + ")");
        }
        fileAccess.seek(pageIndex * pageSize);
        if (!readFully(page, 0, pageSize)) {
            throw new GeometryDataException(PAGE + pageIndex + " is truncated");
        }
        final var crc = new CRC32C();
        crc.update(page, 0, pageSize - E57Format.CRC_LENGTH);
        var stored = 0L;
        for (var i = pageSize - E57Format.CRC_LENGTH; i < pageSize; i++) {
            stored = (stored << BYTE_BITS) | (page[i] & BYTE_MASK);
        }
        if (crc.getValue() != stored) {
            throw new GeometryDataException(PAGE + pageIndex + " has a wrong CRC");
        }
        loadedPage = pageIndex;
    }

    /**
     * Reads exactly the requested bytes.
     *
     * @param b   destination.
     * @param off offset.
     * @param len number of bytes.
     * @return true when all the bytes were read, false at the end of the file.
     * @throws IOException if an I/O error occurs.
     */
    private boolean readFully(final byte[] b, final int off, final int len) throws IOException {
        var done = 0;
        while (done < len) {
            final var n = fileAccess.read(b, off + done, len - done);
            if (n <= 0) {
                return false;
            }
            done += n;
        }
        return true;
    }
}
