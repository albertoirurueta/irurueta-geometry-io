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
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * This class provides methods to access file data at random positions.
 * <p>
 * The file is read by pages that are kept in memory, so that reading values or text does not need a system call
 * for each of them. When the file is opened only for reading, its length is obtained once. Data written by other
 * means into bytes that are already in memory is not seen until their page is replaced.
 */
@SuppressWarnings("DuplicatedCode")
public class FileAccess extends AbstractFileAccess {

    /**
     * Size in bytes of each page of the file kept in memory.
     */
    static final int PAGE_SIZE = 8192;

    /**
     * Number of pages kept in memory. Several are needed because readers alternate between distant parts of a file,
     * such as its faces and its vertices.
     */
    static final int PAGE_COUNT = 16;

    /**
     * Value of {@link #writePosition} when the position of the file is not known.
     */
    private static final long UNKNOWN = -1;

    /**
     * Underlying input file.
     */
    private final RandomAccessFile randomAccessFile;

    /**
     * Indicates whether the file is opened only for reading, in which case its length is constant.
     */
    private final boolean readOnly;

    /**
     * Latest known length of the file. Only used when the file is read only: it is requested again to the operating
     * system when a position at or beyond it is reached, so that data appended by others is found without a system
     * call for each value.
     */
    private long knownLength;

    /**
     * Pages of the file kept in memory.
     */
    private final Page[] pages = Stream.generate(Page::new).limit(PAGE_COUNT).toArray(Page[]::new);

    /**
     * Buffer reused to read lines and words.
     */
    private final TextBuffer textBuffer = new TextBuffer();

    /**
     * Latest page that has been used.
     */
    private Page page = pages[0];

    /**
     * Current position in the file.
     */
    private long position;

    /**
     * Position where the latest write ended if the file is still there and no page has been read since, or
     * {@link #UNKNOWN}. A write at this position needs neither to move the file nor to discard pages.
     */
    private long writePosition = UNKNOWN;

    /**
     * Counter used to know which page was used least recently.
     */
    private long uses;

    /**
     * Indicates whether this instance has been closed.
     */
    private boolean closed;

    /**
     * Constructor.
     *
     * @param f    file to read from or write to.
     * @param mode file opening mode (read only or read write).
     * @throws IOException if an I/O error occurs.
     */
    public FileAccess(final File f, final FileChannel.MapMode mode) throws IOException {
        readOnly = mode == FileChannel.MapMode.READ_ONLY;
        randomAccessFile = new RandomAccessFile(f, readOnly ? "r" : "rw");
        try {
            knownLength = randomAccessFile.length();
        } catch (final IOException e) {
            // do not leak file descriptor if length cannot be obtained
            randomAccessFile.close();
            throw e;
        }
    }

    /**
     * Reads one byte at current file position and advances one position.
     *
     * @return Next byte of data or -1 if end of file is reached.
     * @throws IOException if an I/O error occurs. Not thrown if end-of-file has
     *                     been reached.
     */
    @Override
    public int read() throws IOException {
        final var current = currentPage();
        if (current == null) {
            return -1;
        }
        final var value = current.data[(int) (position - current.start)];
        position++;
        return Byte.toUnsignedInt(value);
    }

    /**
     * Reads up to b.length bytes of data from this file into an array of bytes.
     * This method blocks until at least one byte of input is available.
     *
     * @param b The buffer into which the data is read.
     * @return The total number of bytes read into the buffer, or -1 if there is
     * no more data because the end of the file has been reached.
     * @throws IOException If the first byte cannot be read for any reason other
     *                     than end of file, or if the file has been closed, or if some other I/O
     *                     error occurs.
     */
    @Override
    public int read(final byte[] b) throws IOException {
        return read(b, 0, b.length);
    }

    /**
     * Reads up to len bytes of data from this file into an array of bytes. This
     * method blocks until at least one byte of input is available.
     * This method behaves in exactly the same way as the
     * InputStream.read(byte[], int, int) method of InputStream.
     *
     * @param b   the buffer into which the data is read.
     * @param off the start offset in array b at which the data is written.
     * @param len the maximum number of bytes read.
     * @return the total number of bytes read into the buffer, or -1 if there is
     * no more data because the end of the file has been reached.
     * @throws IOException If the first byte cannot be read for any reason other
     *                     than end of file, or if the random access file has been closed, or if
     *                     some other I/O error occurs.
     */
    @Override
    public int read(final byte[] b, final int off, final int len) throws IOException {
        Objects.checkFromIndexSize(off, len, b.length);
        if (len == 0) {
            checkOpen();
            return 0;
        }
        if (len >= PAGE_SIZE) {
            // large arrays do not benefit from pages
            writePosition = UNKNOWN;
            randomAccessFile.seek(position);
            final var result = randomAccessFile.read(b, off, len);
            if (result > 0) {
                position += result;
            }
            return result;
        }

        var count = 0;
        Page current;
        while (count < len && (current = currentPage()) != null) {
            final var offset = (int) (position - current.start);
            final var length = Math.min(current.length - offset, len - count);
            System.arraycopy(current.data, offset, b, off + count, length);
            count += length;
            position += length;
        }
        return count == 0 ? -1 : count;
    }

    /**
     * Reads b.length bytes from this file into the byte array, starting at the
     * current file pointer. This method reads repeatedly from the file until
     * the requested number of bytes are read. This method blocks until the
     * requested number of bytes are read, the end of the stream is detected, or
     * an exception is thrown.
     *
     * @param b the buffer into which the data is read.
     * @throws IOException if this file reaches the end before reading all the
     *                     bytes.
     */
    public void readFully(final byte[] b) throws IOException {
        readFully(b, 0, b.length);
    }

    /**
     * Reads exactly len bytes from this file into the byte array, starting at
     * the current file pointer. This method reads repeatedly from the file
     * until the requested number of bytes are read. This method blocks until
     * the requested number of bytes are read, the end of the stream is
     * detected, or an exception is thrown.
     *
     * @param b   the buffer into which the data is read.
     * @param off the start offset of the data.
     * @param len the number of byte to read.
     * @throws IOException if this file reaches the end before reading all the
     *                     bytes or if an I/O error occurs.
     */
    public void readFully(final byte[] b, final int off, final int len) throws IOException {
        Objects.checkFromIndexSize(off, len, b.length);
        var count = 0;
        do {
            final var result = read(b, off + count, len - count);
            if (result < 0) {
                throw new EOFException();
            }
            count += result;
        } while (count < len);
    }

    /**
     * Attempts to skip over n byte of input discarding the skipped bytes.
     * <p>
     * This method may skip over some number of bytes, possibly zero. This may
     * result from any of a number of conditions; reaching end of file before n
     * bytes have been skipped is only one possibility. The actual number of
     * bytes skipped is returned. If n is negative, no bytes are skipped.
     *
     * @param n the number of bytes to be skipped.
     * @return the actual number of bytes skipped.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public long skip(final long n) throws IOException {
        if (n <= 0) {
            return 0;
        }

        // long math is used to support files larger than 2 GB
        final var current = getPosition();
        // the addition saturates, since n can be as large as Long.MAX_VALUE
        final var target = current > Long.MAX_VALUE - n ? Long.MAX_VALUE : current + n;
        final var skipped = Math.min(n, length(target) - current);
        if (skipped <= 0) {
            return 0;
        }
        position = current + skipped;
        return skipped;
    }

    /**
     * Writes the specified byte to this file. The write starts at the current
     * file pointer.
     *
     * @param b the byte to be written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void write(final int b) throws IOException {
        startWrite();
        randomAccessFile.write(b);
        endWrite(Byte.BYTES);
    }

    /**
     * Writes b.length bytes from the specified byte array to this file,
     * starting at the current file pointer.
     *
     * @param b the data.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void write(final byte[] b) throws IOException {
        startWrite();
        randomAccessFile.write(b);
        endWrite(b.length);
    }

    /**
     * Writes len bytes from the specified byte array starting at offset off to
     * this file.
     *
     * @param b   the data.
     * @param off the start offset in the data.
     * @param len the number of bytes to write.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void write(final byte[] b, final int off, final int len) throws IOException {
        startWrite();
        randomAccessFile.write(b, off, len);
        endWrite(len);
    }

    /**
     * Returns the current offset in this file.
     *
     * @return the offset from the beginning of the file, in bytes, at which the
     * next read or write occurs.
     * @throws IOException in an I/O error occurs.
     */
    @Override
    public long getPosition() throws IOException {
        checkOpen();
        return position;
    }

    /**
     * Determines whether end of file has been reached (next read() will return
     * -1). or not.
     *
     * @return True if end of file has been reached, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public boolean isEndOfStream() throws IOException {
        final var current = getPosition();
        return current >= length(current);
    }

    /**
     * Sets the file-pointer offset, measured from the beginning of this file,
     * at which the next read or write occurs. The offset may be set beyond the
     * end of the file. Setting the offset beyond the end of the file does not
     * change the file length.
     * The file length will change only by writing after the offset has been set
     * beyond the end of the file.
     *
     * @param pos the offset position, measured in bytes from the beginning of
     *            the file, at which to set the file pointer.
     * @throws IOException if pos is less than 0 or if an I/O error occurs.
     */
    @Override
    public void seek(final long pos) throws IOException {
        checkOpen();
        if (pos < 0) {
            throw new IOException("Negative seek offset");
        }
        position = pos;
    }

    /**
     * Closes this file stream and releases any system resources associated with
     * the stream. A closed file cannot perform input or output operations and
     * cannot be reopened.
     * If this file has an associated channel then the channel is closed as
     * well.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        closed = true;
        discardPages();
        randomAccessFile.close();
    }

    /**
     * Reads a boolean from this file. This method reads a single byte from the
     * file, starting at the current file pointer. A value of 0 represents
     * false. Any other value represents true. This method blocks until the byte
     * is read, the end of the stream is detected, or an exception is thrown.
     *
     * @return the boolean value read.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public boolean readBoolean() throws IOException {
        return readByte() != 0;
    }

    /**
     * Reads a signed eight-bit value from this file. This method reads a byte
     * from the file, starting from the current file pointer. If the byte read
     * is b, where 0 &lt;= b &lt;= 255, then the result is: (byte)(b)
     * This method blocks until the byte is read, the end of the stream is
     * detected, or an exception is thrown.
     *
     * @return the next byte of this file is a signed eight-bit byte.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public byte readByte() throws IOException {
        final var value = read();
        if (value < 0) {
            throw new EOFException();
        }
        return (byte) value;
    }

    /**
     * Reads an unsigned eight-bit number from this file. This method reads a
     * byte from this file, starting at the current file pointer, and returns
     * that byte.
     * This method blocks until the byte is read, the end of the stream is
     * detected, or an exception is thrown.
     *
     * @return the next byte of this file, interpreted as an unsigned eight-bit
     * number.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public short readUnsignedByte() throws IOException {
        return (short) Byte.toUnsignedInt(readByte());
    }

    /**
     * Reads a signed 16-bit number from this file. The method reads two byte
     * from this file, starting at the current file pointer. If the two bytes
     * read, in order, are b1 and b2, where each of the two values is between 0
     * and 255, inclusive, then the result is equal to: (short)(b1 &lt;&lt; 8 |
     * b2).
     * This method blocks until the two bytes are read, the end of the stream is
     * detected, or an exception is thrown.
     *
     * @return the next two bytes of this file, interpreted as a signed 16-bit
     * number.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public short readShort() throws IOException {
        final var current = pageHolding(Short.BYTES);
        if (current == null) {
            return (short) readAcrossPages(Short.BYTES);
        }
        final var value = current.buffer.getShort((int) (position - current.start));
        position += Short.BYTES;
        return value;
    }

    /**
     * Reads a signed 16-bit number from this file assuming that file is encoded
     * using provided endian type. If endian type is big endian type, then
     * natural binary order is preserved, otherwise byte order is reversed.
     * This method blocks until the two bytes of the 16-bit number are read, the
     * end of the stream is detected, or an exception is thrown.
     *
     * @param endianType Endian type. Big endian preserves natural binary order,
     *                   little endian reverses byte order.
     * @return the next two bytes of this file, interpreted as a signed 16-bit
     * number encoded in provided endian type.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public short readShort(final EndianType endianType) throws IOException {
        return Util.fromEndianType(endianType, readShort());
    }

    /**
     * Reads an unsigned 16-bit number from this file. This method reads two
     * bytes from this file, starting at the current file pointer. If the bytes
     * read, in order, are b1 and b2, where 0 &lt;= b1, b2 &lt;= 255, then the
     * result is equal to: (b1 &lt;&lt; 8) | b2.
     * This method blocks until the two bytes are read, the end of the stream is
     * detected, or an exception is thrown.
     *
     * @return the next two bytes of this file, interpreted as an unsigned
     * 16-bit integer.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public int readUnsignedShort() throws IOException {
        return Short.toUnsignedInt(readShort());
    }

    /**
     * Reads an unsigned 16-bit number from this file. This method reads two
     * bytes from this file, starting at the current file pointer and using
     * provided endian type. If endian type is big endian, then natural binary
     * order is preserved, otherwise byte order is reversed.
     * This method blocks until the two bytes are read, the end of the stream is
     * detected, or an exception is thrown.
     *
     * @param endianType Endian type. Big endian preserves natural binary order,
     *                   little endian reverses byte order.
     * @return the next two bytes of this file, interpreted as an unsigned
     * 16-bit integer.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public int readUnsignedShort(final EndianType endianType) throws IOException {
        return Short.toUnsignedInt(readShort(endianType));
    }

    /**
     * Reads a signed 32-bit integer from this file. This method reads 4 bytes
     * from the file, starting at the current file pointer. If the bytes read,
     * in order, are b1, b2, b3, and b4, where 0 &lt;= b1, b3, b4 &lt;= 255, then
     * the result is equal to: (b1 &lt;&lt; 24) | (b2 &lt;&lt; 16) + (b3 &lt;&lt; 8) +
     * b4.
     * This method blocks until the four bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @return the next four bytes of this file, interpreted as an int.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public int readInt() throws IOException {
        final var current = pageHolding(Integer.BYTES);
        if (current == null) {
            return (int) readAcrossPages(Integer.BYTES);
        }
        final var value = current.buffer.getInt((int) (position - current.start));
        position += Integer.BYTES;
        return value;
    }

    /**
     * Reads a signed 32-bit integer from this file. This method reads 4 bytes
     * from the file, starting at the current file pointer and using provided
     * endian type. If endian type is big endian, then natural binary order is
     * preserved, otherwise byte order is reversed.
     * This method blocks until the four bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @param endianType Endian type. Big endian preserves natural binary order,
     *                   little endian reverses byte order.
     * @return the next four bytes of this file, interpreted as an int.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public int readInt(final EndianType endianType) throws IOException {
        return Util.fromEndianType(endianType, readInt());
    }

    /**
     * Reads an unsigned 32-bit integer from this file. This method reads 4
     * bytes from the file, starting at the current file pointer. If the bytes
     * read, in order, are b1, b2, b3, and b4, where 0 &lt;= b1, b3, b4 &lt;= 255,
     * then the result is equal to: (b1 &lt;&lt; 24) | (b2 &lt;&lt; 16) +
     * (b3 &lt;&lt; 8) + b4
     * This method blocks until the four bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @return the next four bytes of this file, interpreted as a long.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public long readUnsignedInt() throws IOException {
        return Integer.toUnsignedLong(readInt());
    }

    /**
     * Reads an unsigned 32-bit integer from this file. This method reads 4
     * bytes from the file, starting at the current file pointer and using
     * provided endian type. If endian type is big endian, then natural binary
     * order is preserved, otherwise byte order is reversed.
     * This method blocks until the four bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @param endianType Endian type. Big endian preserves natural binary order,
     *                   little endian reverses byte order.
     * @return the next four bytes of this file, interpreted as an int.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public long readUnsignedInt(final EndianType endianType) throws IOException {
        return Integer.toUnsignedLong(readInt(endianType));
    }

    /**
     * Reads a signed 64-bit integer from this file. This method reads eight
     * bytes from the file, starting at the current file pointer. If the bytes
     * read, in order, are b1, b2, b3, b4, b5, b6, b7, and b8, where:
     * 0 &lt;= b1, b2, b3, b4. b5. b6. b7. b8 &lt;= 255,
     * then the result is equal to:
     * ((long)b1 &lt;&lt; 56) + ((long)b2 &lt;&lt; 48)
     * + ((long)b3 &lt;&lt; 40) + ((long)b4 &lt;&lt; 32)
     * + ((long)b5 &lt;&lt; 24) + ((long)b6 &lt;&lt; 16)
     * + ((long)b7 &lt;&lt; 8) + b8
     * This method blocks until the eight bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @return the next eight bytes of this file, interpreted as a long.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public long readLong() throws IOException {
        final var current = pageHolding(Long.BYTES);
        if (current == null) {
            return readAcrossPages(Long.BYTES);
        }
        final var value = current.buffer.getLong((int) (position - current.start));
        position += Long.BYTES;
        return value;
    }

    /**
     * Reads a signed 64-bit integer from this file. This method reads eight
     * bytes from the file, starting at the current file pointer and using
     * provided endian type. If endian type is big endian, then natural binary
     * order is preserved, otherwise byte order is reversed.
     * This method blocks until the eight bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @param endianType Endian type. Big endian preserves natural binary order,
     *                   little endian reverses byte order.
     * @return the next eight bytes of this file, interpreted as a long
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public long readLong(final EndianType endianType) throws IOException {
        return Util.fromEndianType(endianType, readLong());
    }

    /**
     * Reads a float from this file. This method reads an int value, starting at
     * the current file pointer, as if by the readInt method and then converts
     * that in to a float using the intBitsToFloat method in class Float.
     * This method blocks until the four bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @return the next four bytes of this file, interpreted as a float.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public float readFloat() throws IOException {
        return Float.intBitsToFloat(readInt());
    }

    /**
     * Reads a float from this file. This method reads four bytes using
     * provided endian type. If endian type is big endian, then natural binary
     * order is preserved, otherwise byte order is reversed.
     * This method blocks until the four bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @param endianType Endian type. Big endian preserves natural binary order,
     *                   little endian reverses byte order.
     * @return the next four bytes of this file, interpreted as a float.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public float readFloat(final EndianType endianType) throws IOException {
        return Util.fromEndianType(endianType, readFloat());
    }

    /**
     * Reads a double from this file. This method reads a long value, starting
     * at the current file pointer, as if by the readLong method and then
     * converts that long to a double using the longBitsToDouble method in class
     * Double.
     * This method blocks until the eight bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @return the next eight bytes of this file, interpreted as a double.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public double readDouble() throws IOException {
        return Double.longBitsToDouble(readLong());
    }

    /**
     * Reads a double from this file. This method reads eight bytes using
     * provided endian type. If endian type is big endian, then natural binary
     * order is preserved, otherwise byte order is reversed.
     * This method blocks until the eight bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @param endianType Endian type. Big endian preserves natural binary order,
     *                   little endian reverses byte order.
     * @return the next eight bytes of this file, interpreted as a double.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public double readDouble(final EndianType endianType) throws IOException {
        return Util.fromEndianType(endianType, readDouble());
    }

    /**
     * Reads the next line of text from this file. This method successively
     * reads bytes from the file, starting at the current file pointer, until it
     * reaches a line terminator of the end of the file. Bytes are decoded as
     * UTF-8 text, so multi-byte characters are supported, and malformed input
     * is replaced by the Unicode replacement character (U+FFFD).
     * A line of text is terminated by a carriage-return character ('\r'), a
     * newline character('\n'), a carriage-return character immediately followed
     * by a newline character, or the end of the file. Line-terminating
     * characters are discarded and are not included as part of the string
     * returned.
     * This method blocks until a newline character is read, a carriage return
     * and the byte following it are read (to see if it is a newline), the end
     * of the file is reached, or an exception is thrown.
     *
     * @return the next line of text from this file, or null if end of file is
     * encountered before even one byte is read.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public String readLine() throws IOException {
        return readLineInto(textBuffer) ? textBuffer.toString() : null;
    }

    /**
     * Reads in a string from this file. The string has been encoded using a
     * modified UTF-8 format.
     * The first two bytes are read, starting from the current file pointer, as
     * if by readUnsignedShort. This value gives the number of following bytes
     * that are in the encoded string, not the length of the resulting string.
     * The following bytes are then interpreted as bytes encoding characters in
     * the modified UTF-8 format and are converted into characters.
     * This method blocks until all the bytes are read, the end of the stream is
     * detected, or an exception is thrown.
     *
     * @return a Unicode string.
     * @throws IOException if an I/O error occurs.
     */
    public String readUTF() throws IOException {
        writePosition = UNKNOWN;
        randomAccessFile.seek(position);
        try {
            return randomAccessFile.readUTF();
        } finally {
            position = randomAccessFile.getFilePointer();
        }
    }

    /**
     * Sequentially reads characters starting at current file position until one
     * of the characters in provided pattern is found.
     * All characters read so far will be returned without including any of the
     * pattern characters.
     * Bytes are decoded as UTF-8 text and malformed input is replaced by the
     * Unicode replacement character (U+FFFD). Stop characters must be ASCII.
     *
     * @param pattern Stop characters (ASCII) to stop reading when they are found.
     * @return String read so far until any of the pattern characters was found
     * or an empty string if the first character is contained in provided
     * pattern.
     * @throws IOException              if an I/O error occurs.
     * @throws IllegalArgumentException if no pattern characters are provided.
     */
    @Override
    public String readUntilAnyOfTheseCharactersIsFound(final String pattern) throws IOException {
        if (pattern.isEmpty()) {
            throw new IllegalArgumentException();
        }

        textBuffer.clear();
        readUntil(textBuffer, pattern);
        return textBuffer.toString();
    }

    /**
     * Writes a boolean to the file as a one-byte value. The value true is
     * written out as the value (byte)1; the value false is written out as the
     * value (byte)0. The write starts at the current position of the file
     * pointer.
     *
     * @param v a boolean value to be written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeBoolean(final boolean v) throws IOException {
        startWrite();
        randomAccessFile.writeBoolean(v);
        endWrite(Byte.BYTES);
    }

    /**
     * Writes a byte to the file as a one-byte value. The write starts at the
     * current position of the file pointer.
     *
     * @param v a byte value to be written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeByte(final byte v) throws IOException {
        startWrite();
        randomAccessFile.writeByte(v);
        endWrite(Byte.BYTES);
    }

    /**
     * Writes provided value in the range 0-255 as an unsigned byte. The write
     * starts at the current position of the file pointer.
     *
     * @param v a value to be written as an unsigned byte.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeUnsignedByte(final short v) throws IOException {
        startWrite();
        final var data = (byte) v;
        randomAccessFile.writeByte(data);
        endWrite(Byte.BYTES);
    }

    /**
     * Writes a short to the file as two bytes, high byte first. The write
     * starts at the current position of the file pointer.
     *
     * @param v a short to be written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeShort(final short v) throws IOException {
        startWrite();
        randomAccessFile.writeShort(v);
        endWrite(Short.BYTES);
    }

    /**
     * Writes a short to the file as two bytes using provided endian type.
     * If endian type is big endian, then natural byte order is preserved (and
     * high byte is written first), if little endian order is chosen, then byte
     * order is reversed.
     *
     * @param v          a short to be written.
     * @param endianType endian type. If it is big endian, natural byte order is
     *                   preserved, otherwise byte order is reversed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeShort(final short v, final EndianType endianType) throws IOException {
        startWrite();
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeShort(value);
        endWrite(Short.BYTES);
    }

    /**
     * Writes an unsigned short to the file as two bytes, high byte first.
     * Provided integer value is converted to an unsigned short by taking into
     * account only the two lower bytes. The write starts at the current
     * position of the file pointer.
     *
     * @param v an unsigned short to be written (int is converted to unsigned
     *          short).
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeUnsignedShort(final int v) throws IOException {
        startWrite();
        final var value = (short) v;

        randomAccessFile.writeShort(value);
        endWrite(Short.BYTES);
    }

    /**
     * Writes an unsigned short to the file as two bytes, using provided endian
     * type.
     * Provided integer value is converted to an unsigned short by taking into
     * account only the two lower bytes.
     * If endian type is big endian, then natural byte order is preserved (and
     * high byte is written first), if little endian order is chosen, then byte
     * order is reversed.
     * The write starts at the current position of the file pointer.
     *
     * @param v          an unsigned short to be written (int is converted to unsigned
     *                   short).
     * @param endianType endian type. If it is big endian, natural byte order is
     *                   preserved, otherwise byte order is reversed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeUnsignedShort(final int v, final EndianType endianType) throws IOException {
        startWrite();
        final var machineValue = (short) v;
        final var value = Util.toEndianType(endianType, machineValue);

        randomAccessFile.writeShort(value);
        endWrite(Short.BYTES);
    }

    /**
     * Writes an int to the file as four bytes, high byte first. The write
     * starts at the current position of the file pointer.
     *
     * @param v an int to be written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeInt(final int v) throws IOException {
        startWrite();
        randomAccessFile.writeInt(v);
        endWrite(Integer.BYTES);
    }

    /**
     * Writes an int to the file as four bytes, using provided endian type.
     * If endian type is big endian, then natural byte order is preserved (and
     * high byte is written first), if little endian order is chosen, then byte
     * order is reversed.
     * The write starts at the current position of the file pointer.
     *
     * @param v          an int to be written.
     * @param endianType endian type. If it is big endian, natural byte order is
     *                   preserved, otherwise byte order is reversed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeInt(final int v, final EndianType endianType) throws IOException {
        startWrite();
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeInt(value);
        endWrite(Integer.BYTES);
    }

    /**
     * Writes an unsigned int to the file as four bytes, high byte first.
     * Provided integer value is converted to an unsigned int by taking into
     * account only the four lower bytes. The write starts at the current
     * position of the file pointer.
     *
     * @param v an unsigned int to be written (long is converted to unsigned
     *          int).
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeUnsignedInt(final long v) throws IOException {
        startWrite();
        final var value = (int) v;

        randomAccessFile.writeInt(value);
        endWrite(Integer.BYTES);
    }

    /**
     * Writes an unsigned int to the file as four bytes, using provided endian
     * type.
     * Provided integer value is converted to an unsigned int by taking into
     * account only the four lower bytes.
     * If endian type is big endian, then natural byte order is preserved (and
     * high byte is written first), if little endian order is chosen, then byte
     * order is reversed.
     * The write starts at the current position of the file pointer.
     *
     * @param v          an unsigned int to be written (long is converted to unsigned
     *                   short).
     * @param endianType endian type. If it is big endian, natural byte order is
     *                   preserved, otherwise byte order is reversed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeUnsignedInt(final long v, final EndianType endianType) throws IOException {
        startWrite();
        final var machineValue = (int) v;
        final var value = Util.toEndianType(endianType, machineValue);

        randomAccessFile.writeInt(value);
        endWrite(Integer.BYTES);
    }

    /**
     * Writes a long to the file as eight bytes, high byte first. The write
     * starts at the current position of the file pointer.
     *
     * @param v a long to be written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeLong(final long v) throws IOException {
        startWrite();
        randomAccessFile.writeLong(v);
        endWrite(Long.BYTES);
    }

    /**
     * Writes a long to the file as eight bytes, using provided endian type.
     * If endian type is big endian, then natural byte order is preserved (and
     * high byte is written first), if little endian order is chosen, then byte
     * order is reversed.
     * The write starts at the current position of the file pointer.
     *
     * @param v          a long to be written.
     * @param endianType endian type. If it is big endian, natural byte order is
     *                   preserved, otherwise byte order is reversed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeLong(final long v, final EndianType endianType) throws IOException {
        startWrite();
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeLong(value);
        endWrite(Long.BYTES);
    }

    /**
     * Converts the float argument to an int using the floatToIntBits method in
     * class Float, and then write that int value to the file as a four-byte
     * quantity, high byte first. The write starts at the current position of
     * the file pointer.
     *
     * @param v a float value to be written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeFloat(final float v) throws IOException {
        startWrite();
        randomAccessFile.writeFloat(v);
        endWrite(Float.BYTES);
    }

    /**
     * Converts the float argument to an int using the floatToIntBits method in
     * class Float, and then write that int value to the file as a four-byte
     * quantity, using provided endian type.
     * If endian type is big endian, then natural byte order is preserved (and
     * high byte is written first), if little endian order is chosen, then byte
     * order is reversed.
     * The write starts at the current position of the file pointer.
     *
     * @param v          a float value to be written.
     * @param endianType endian type. If it is big endian, natural byte order is
     *                   preserved, otherwise byte order is reversed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeFloat(final float v, final EndianType endianType) throws IOException {
        startWrite();
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeFloat(value);
        endWrite(Float.BYTES);
    }

    /**
     * Converts the double argument to a long using the doubleToLongBits method
     * in class Double, and then writes that long value to the file as an eight
     * byte quantity, high byte first. The write starts at the current position
     * of the file pointer.
     *
     * @param v a double value to be written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeDouble(final double v) throws IOException {
        startWrite();
        randomAccessFile.writeDouble(v);
        endWrite(Double.BYTES);
    }

    /**
     * Converts the double argument to a long using the doubleToLongBits method
     * in class Double, and then writes that long value to the file as an eight
     * byte quantity, using provided endian type.
     * If endian type is big endian, then natural byte order is preserved (and
     * high byte is written first), if little endian order is chosen, then byte
     * order is reversed.
     * The write starts at the current position of the file pointer.
     *
     * @param v          a double value to be written.
     * @param endianType endian type. If it is big endian, natural byte order is
     *                   preserved, otherwise byte order is reversed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeDouble(final double v, final EndianType endianType) throws IOException {
        startWrite();
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeDouble(value);
        endWrite(Double.BYTES);
    }

    /**
     * Writes the string to the file as a sequence of bytes. Each character in
     * the string is written out, in sequence, by discarding its high eight
     * bits. The write starts at the current position of the file pointer.
     *
     * @param s a string of bytes to be written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeASCII(final String s) throws IOException {
        startWrite();
        randomAccessFile.writeBytes(s);
        endWrite(s.length());
    }

    /**
     * Writes a string to the file using modified UTF-8 encoding in a machine-
     * independent manner.
     * First, two bytes are written to the file, starting at the current file
     * pointer, as if by the writeShort method giving the number of bytes to
     * follow. This value is the number of bytes actually written out, not the
     * length of the string.
     * Following the length, each character of the string is output, in
     * sequence, using the modified UTF-8 encoding for each character.
     *
     * @param str a string to be written.
     * @throws IOException if an I/O error occurs.
     */
    public void writeUTF(final String str) throws IOException {
        startWrite();
        randomAccessFile.writeUTF(str);
        position = randomAccessFile.getFilePointer();
        writePosition = position;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    boolean readLineInto(final TextBuffer text) throws IOException {
        text.clear();
        if (currentPage() == null) {
            return false;
        }

        // a line feed right after a carriage return belongs to the same terminator, even in another page
        if (readUntil(text, LINE_TERMINATORS) == '\r') {
            final var current = currentPage();
            if (current != null && current.data[(int) (position - current.start)] == '\n') {
                position++;
            }
        }
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    boolean readWordInto(final TextBuffer text) throws IOException {
        text.clear();
        if (isEndOfStream()) {
            return false;
        }

        readUntil(text, WORD_DELIMITERS);
        return true;
    }

    /**
     * Reads bytes of text until a stop character or the end of the file is found, scanning each page directly. The
     * stop character is consumed but not stored.
     *
     * @param text  buffer where read bytes are appended.
     * @param stops ASCII stop characters.
     * @return the stop character that was found, or -1 if the end of the file was reached.
     * @throws IOException if an I/O error occurs.
     */
    private int readUntil(final TextBuffer text, final String stops) throws IOException {
        final var highest = highestCharacter(stops);
        Page current;
        while ((current = currentPage()) != null) {
            final var data = current.data;
            final var start = (int) (position - current.start);
            var index = start;
            while (index < current.length && !isStopCharacter(data[index], stops, highest)) {
                index++;
            }
            text.append(data, start, index - start);
            if (index < current.length) {
                position = current.start + index + 1;
                return data[index];
            }
            position = current.start + index;
        }
        return -1;
    }

    /**
     * Reads a big endian value one byte at a time, which is needed when it is split between two pages.
     *
     * @param count number of bytes of the value.
     * @return the value.
     * @throws IOException  if an I/O error occurs.
     * @throws EOFException if the end of the file is reached before reading all the bytes.
     */
    private long readAcrossPages(final int count) throws IOException {
        var value = 0L;
        for (var i = 0; i < count; i++) {
            value = (value << Byte.SIZE) | Byte.toUnsignedInt(readByte());
        }
        return value;
    }

    /**
     * Gets the page containing the whole value at the current position.
     *
     * @param count number of bytes of the value.
     * @return the page, or null if the value is not completely contained in a single page.
     * @throws IOException if an I/O error occurs.
     */
    private Page pageHolding(final int count) throws IOException {
        final var current = currentPage();
        return current != null && position - current.start <= current.length - count ? current : null;
    }

    /**
     * Gets the page containing the byte at the current position, reading it from the file if needed.
     *
     * @return the page, or null if the end of the file has been reached.
     * @throws IOException if an I/O error occurs.
     */
    private Page currentPage() throws IOException {
        if (!page.holds(position)) {
            page = findPage();
        }
        return page.holds(position) ? page : null;
    }

    /**
     * Finds the page for the current position. When it is not in memory, it replaces the least recently used one.
     *
     * @return page for the current position.
     * @throws IOException if an I/O error occurs.
     */
    private Page findPage() throws IOException {
        final var start = position - position % PAGE_SIZE;
        var target = pages[0];
        for (final var candidate : pages) {
            if (candidate.start == start) {
                target = candidate;
                break;
            }
            if (candidate.lastUse < target.lastUse) {
                target = candidate;
            }
        }

        // a page at the end of the file is read again in case the file has grown
        if (!target.holds(position)) {
            load(target, start);
        }
        target.lastUse = ++uses;
        return target;
    }

    /**
     * Reads a page from the file.
     *
     * @param target page to be filled.
     * @param start  position in the file of the first byte of the page.
     * @throws IOException if an I/O error occurs.
     */
    private void load(final Page target, final long start) throws IOException {
        target.discard();
        writePosition = UNKNOWN;
        randomAccessFile.seek(start);
        var count = 0;
        while (count < PAGE_SIZE) {
            final var result = randomAccessFile.read(target.data, count, PAGE_SIZE - count);
            if (result < 0) {
                break;
            }
            count += result;
        }
        target.start = start;
        target.length = count;
    }

    /**
     * Gets the length of the file. When the file is read only, it is requested to the operating system only if the
     * known length does not exceed the position that is needed, in case the file has grown.
     *
     * @param needed position that the caller needs to compare with the length.
     * @return length of the file.
     * @throws IOException if an I/O error occurs.
     */
    private long length(final long needed) throws IOException {
        if (!readOnly || needed >= knownLength) {
            knownLength = randomAccessFile.length();
        }
        return knownLength;
    }

    /**
     * Prepares a write at the current position. Unless the previous operation was a write that ended at this
     * position, pages are discarded, because their contents might change, and the file is moved to the position.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void startWrite() throws IOException {
        if (writePosition != position) {
            discardPages();
            randomAccessFile.seek(position);
        }
        // not known again until the write succeeds
        writePosition = UNKNOWN;
    }

    /**
     * Advances the current position after a successful write.
     *
     * @param count number of bytes written.
     */
    private void endWrite(final int count) {
        position += count;
        writePosition = position;
    }

    /**
     * Discards all the pages kept in memory.
     */
    private void discardPages() {
        for (final var candidate : pages) {
            candidate.discard();
        }
    }

    /**
     * Checks that this instance has not been closed.
     *
     * @throws IOException if it has been closed.
     */
    private void checkOpen() throws IOException {
        if (closed) {
            throw new IOException("Stream Closed");
        }
    }

    /**
     * A part of the file kept in memory.
     */
    private static final class Page {

        /**
         * Bytes of the page.
         */
        private final byte[] data = new byte[PAGE_SIZE];

        /**
         * View of the bytes of the page to read values of several bytes.
         */
        private final ByteBuffer buffer = ByteBuffer.wrap(data);

        /**
         * Position in the file of the first byte, or -1 if the page is empty.
         */
        private long start = -1;

        /**
         * Number of bytes read from the file.
         */
        private int length;

        /**
         * Value of the use counter the latest time this page was selected.
         */
        private long lastUse;

        /**
         * Determines whether a position of the file is contained in this page.
         *
         * @param filePosition position in the file.
         * @return true if it is contained.
         */
        private boolean holds(final long filePosition) {
            return filePosition >= start && filePosition - start < length;
        }

        /**
         * Empties this page.
         */
        private void discard() {
            start = -1;
            length = 0;
            lastUse = 0;
        }
    }
}
