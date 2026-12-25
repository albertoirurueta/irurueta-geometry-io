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
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;

/**
 * This class provides methods to access file data at random positions using
 * memory mapping for faster data access.
 * Files of any size are supported. Since a memory mapped buffer is limited to
 * 2 GB, files are mapped in sections. Mapped data is not stored in the Java
 * heap: the operating system loads the portions of the file that are used and
 * discards them when memory is needed.
 */
@SuppressWarnings("DuplicatedCode")
public class MappedFileAccess extends AbstractFileAccess {

    /**
     * Default size in bytes of each section of the file.
     */
    static final int DEFAULT_SECTION_SIZE = 0x40000000;

    /**
     * Additional bytes mapped at the end of each section, which are the first
     * ones of the next section, so that any value that starts in a section can
     * be read from it.
     */
    private static final int SECTION_OVERLAP = Long.BYTES;

    /**
     * Underlying input file.
     */
    private final RandomAccessFile randomAccessFile;

    /**
     * Sections of the file.
     */
    private final MappedByteBuffer[] sections;

    /**
     * Size in bytes of each section, without the overlap.
     */
    private final int sectionSize;

    /**
     * Length in bytes of the mapped file.
     */
    private final long mappedLength;

    /**
     * Indicates whether the file can only be read, so its length is constant.
     */
    private final boolean readOnly;

    /**
     * Buffer reused to read lines and words.
     */
    private final TextBuffer textBuffer = new TextBuffer();

    /**
     * Section containing the current read position.
     */
    private MappedByteBuffer buffer;

    /**
     * Index of the section containing the current read position.
     */
    private int sectionIndex;

    /**
     * Internal value indicating if read has been produced.
     */
    private boolean read;

    /**
     * Constructor.
     *
     * @param f    file to read from or write to.
     * @param mode file opening mode (read only or read write).
     * @throws IOException if an I/O error occurs.
     */
    public MappedFileAccess(final File f, final FileChannel.MapMode mode) throws IOException {
        this(f, mode, DEFAULT_SECTION_SIZE);
    }

    /**
     * Constructor.
     *
     * @param f           file to read from or write to.
     * @param mode        file opening mode (read only or read write).
     * @param sectionSize size in bytes of each mapped section.
     * @throws IOException if an I/O error occurs.
     */
    MappedFileAccess(final File f, final FileChannel.MapMode mode, final int sectionSize)
            throws IOException {
        readOnly = mode == FileChannel.MapMode.READ_ONLY;
        this.sectionSize = sectionSize;
        randomAccessFile = new RandomAccessFile(f, readOnly ? "r" : "rw");
        try {
            mappedLength = randomAccessFile.length();
            // an empty file has a single empty section
            sections = new MappedByteBuffer[(int) Math.max(1L, Math.ceilDiv(mappedLength, sectionSize))];
            for (var i = 0; i < sections.length; i++) {
                final var start = (long) i * sectionSize;
                sections[i] = randomAccessFile.getChannel().map(mode, start,
                        Math.min((long) sectionSize + SECTION_OVERLAP, mappedLength - start));
            }
            buffer = sections[0];
        } catch (final IOException | RuntimeException e) {
            // do not leak file descriptor if file cannot be mapped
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
        if (isEndOfStream()) {
            return -1;
        }
        read = true;
        return Byte.toUnsignedInt(current().get());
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
        if (isEndOfStream()) {
            return -1;
        }
        return readArray(b, 0, b.length);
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
        if (isEndOfStream()) {
            return -1;
        }
        return readArray(b, off, len);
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
     */
    @Override
    public long skip(final long n) {
        if (n < 0) {
            return 0;
        }

        final var position = mappedPosition();
        final var skipped = Math.min(mappedLength - position, n);
        seek(position + skipped);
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
        randomAccessFile.write(b);
        read = false;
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
        randomAccessFile.write(b);
        read = false;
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
        randomAccessFile.write(b, off, len);
        read = false;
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
        if (read) {
            return mappedPosition();
        } else {
            return randomAccessFile.getFilePointer();
        }
    }

    /**
     * Determines whether end of file has been reached (next read() will return
     * -1). or not.
     *
     * @return True if end of file has been reached, false otherwise.
     * @throws IOException if an I/O error occurs..
     */
    @Override
    public boolean isEndOfStream() throws IOException {
        // readers call this method after reading each value, so the length of
        // the file is not requested to the operating system when it is constant
        return getPosition() >= (readOnly ? mappedLength : randomAccessFile.length());
    }

    /**
     * Sets the file-pointer offset, measured from the beginning of this file,
     * at which the next read or write occurs. Setting the offset beyond the end
     * of the file will raise an {@link IllegalArgumentException}.
     *
     * @param pos the offset position, measured in bytes from the beginning of
     *            the file, at which to set the file pointer.
     */
    @Override
    public void seek(final long pos) {
        if (pos < 0 || pos > mappedLength) {
            throw new IllegalArgumentException();
        }
        sectionIndex = (int) Math.min(pos / sectionSize, sections.length - 1L);
        buffer = sections[sectionIndex];
        buffer.position((int) (pos - (long) sectionIndex * sectionSize));
        read = true;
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
        if (!readOnly) {
            for (final var section : sections) {
                section.force();
            }
        }
        randomAccessFile.close();
    }

    /**
     * Reads a boolean from this file. This method reads a single byte from the
     * file, starting at the current file pointer. A value of 0 represents
     * false. Any other value represents true. This method blocks until the byte
     * is read, the end of the stream is detected, or an exception is thrown.
     *
     * @return the boolean value read.
     */
    @Override
    public boolean readBoolean() {
        read = true;
        return current().get() != 0;
    }

    /**
     * Reads a signed eight-bit value from this file. This method reads a byte
     * from the file, starting from the current file pointer. If the byte read
     * is b, where 0 &lt;= b &lt;= 255, then the result is: (byte)(b)
     * This method blocks until the byte is read, the end of the stream is
     * detected, or an exception is thrown.
     *
     * @return the next byte of this file is a signed eight-bit byte.
     */
    @Override
    public byte readByte() {
        read = true;
        return current().get();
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
     */
    @Override
    public short readUnsignedByte() {
        read = true;
        return (short) Byte.toUnsignedInt(current().get());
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
     */
    @Override
    public short readShort() {
        read = true;
        return current().getShort();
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
     */
    @Override
    public short readShort(final EndianType endianType) {
        read = true;
        return Util.fromEndianType(endianType, current().getShort());
    }

    /**
     * Reads an unsigned 16-bit number from this file. This method reads two
     * bytes from this file, starting at the current file pointer. If the bytes
     * read, in order, are b1 and b2, where 0 &lt;= b1, b2 &lt;= 255, then the
     * result is equal to: (b1 &lt;&lt; 8) | b2
     * This method blocks until the two bytes are read, the end of the stream is
     * detected, or an exception is thrown.
     *
     * @return the next two bytes of this file, interpreted as an unsigned
     * 16-bit integer.
     */
    @Override
    public int readUnsignedShort() {
        read = true;
        final var value = current().getShort();

        return Short.toUnsignedInt(value);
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
     */
    @Override
    public int readUnsignedShort(final EndianType endianType) {
        read = true;
        final var streamValue = current().getShort();
        final var value = Util.fromEndianType(endianType, streamValue);

        return Short.toUnsignedInt(value);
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
     */
    @Override
    public int readInt() {
        read = true;
        return current().getInt();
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
     */
    @Override
    public int readInt(final EndianType endianType) {
        read = true;
        return Util.fromEndianType(endianType, current().getInt());
    }

    /**
     * Reads an unsigned 32-bit integer from this file. This method reads 4
     * bytes from the file, starting at the current file pointer. If the bytes
     * read, in order, are b1, b2, b3, and b4, where 0 &lt;= b1, b3, b4 &lt;= 255,
     * then the result is equal to: (b1 &lt;&lt; 24) | (b2 &lt;&lt; 16) +
     * (b3 &lt;&lt; 8) + b4.
     * This method blocks until the four bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @return the next four bytes of this file, interpreted as a long.
     */
    @Override
    public long readUnsignedInt() {
        read = true;
        final var value = current().getInt();

        return Integer.toUnsignedLong(value);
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
     */
    @Override
    public long readUnsignedInt(final EndianType endianType) {
        read = true;
        final var streamValue = current().getInt();
        final var value = Util.fromEndianType(endianType, streamValue);

        return Integer.toUnsignedLong(value);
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
     * @return the next eight bytes of this file, interpreted as a long
     */
    @Override
    public long readLong() {
        read = true;
        return current().getLong();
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
     */
    @Override
    public long readLong(final EndianType endianType) {
        read = true;
        return Util.fromEndianType(endianType, current().getLong());
    }

    /**
     * Reads a float from this file. This method reads an int value, starting at
     * the current file pointer, as if by the readInt method and then converts
     * that in to a float using the intBitsToFloat method in class Float.
     * This method blocks until the four bytes are read, the end of the stream
     * is detected, or an exception is thrown.
     *
     * @return the next four bytes of this file, interpreted as a float.
     */
    @Override
    public float readFloat() {
        read = true;
        return current().getFloat();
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
     */
    @Override
    public float readFloat(final EndianType endianType) {
        read = true;
        return Util.fromEndianType(endianType, current().getFloat());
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
     */
    @Override
    public double readDouble() {
        read = true;
        return current().getDouble();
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
     */
    @Override
    public double readDouble(final EndianType endianType) {
        read = true;
        return Util.fromEndianType(endianType, current().getDouble());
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
     */
    @Override
    public String readLine() {
        return readLineInto(textBuffer) ? textBuffer.toString() : null;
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
     * @throws IllegalArgumentException if no pattern characters are provided.
     */
    @Override
    public String readUntilAnyOfTheseCharactersIsFound(final String pattern) {
        if (pattern.isEmpty()) {
            throw new IllegalArgumentException();
        }

        read = true;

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
        randomAccessFile.writeBoolean(v);
        read = false;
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
        randomAccessFile.writeByte(v);
        read = false;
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
        final var data = (byte) v;
        randomAccessFile.writeByte(data);
        read = false;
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
        randomAccessFile.writeShort(v);
        read = false;
    }

    /**
     * Writes a short to the file as two bytes using provided endian type.
     * If endian type is big endian, then natural byte order is preserved (and
     * high byte is written first), if little endian order is chosen, then byte
     * order is reversed
     *
     * @param v          a short to be written
     * @param endianType endian type. If it is big endian, natural byte order is
     *                   preserved, otherwise byte order is reversed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeShort(final short v, final EndianType endianType) throws IOException {
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeShort(value);
        read = false;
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
        final var value = (short) v;

        randomAccessFile.writeShort(value);
        read = false;
    }

    /**
     * Writes an unsigned short to the file as two bytes, using provided endian
     * type.
     * Provided integer value is converted to an unsigned short by taking into
     * account only the two lower bytes.
     * If endian type is big endian, then natural byte order is preserved (and
     * high byte is written first), if little endian order is chosen, then byte
     * order is reversed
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
        final var machineValue = (short) v;
        final var value = Util.toEndianType(endianType, machineValue);

        randomAccessFile.writeShort(value);
        read = false;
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
        randomAccessFile.writeInt(v);
        read = false;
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
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeInt(value);
        read = false;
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
        final var value = (int) v;

        randomAccessFile.writeInt(value);
        read = false;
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
        final var machineValue = (int) v;
        final var value = Util.toEndianType(endianType, machineValue);

        randomAccessFile.writeInt(value);
        read = false;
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
        randomAccessFile.writeLong(v);
        read = false;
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
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeLong(value);
        read = false;
    }

    /**
     * Converts the float argument to an int using the floatToIntBits method in
     * class Float, and then write that int value to the file as a four-byte
     * quantity, high byte first. The write starts at the current position of
     * the file pointer.
     *
     * @param v a float value to be written
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeFloat(final float v) throws IOException {
        randomAccessFile.writeFloat(v);
        read = false;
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
     * @param v          a float value to be written
     * @param endianType endian type. If it is big endian, natural byte order is
     *                   preserved, otherwise byte order is reversed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void writeFloat(final float v, final EndianType endianType) throws IOException {
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeFloat(value);
        read = false;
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
        randomAccessFile.writeDouble(v);
        read = false;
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
        final var value = Util.toEndianType(endianType, v);
        randomAccessFile.writeDouble(value);
        read = false;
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
        randomAccessFile.writeBytes(s);
        read = false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    boolean readLineInto(final TextBuffer text) {
        read = true;
        text.clear();
        if (!current().hasRemaining()) {
            return false;
        }

        // a line feed right after a carriage return belongs to the same terminator, even in another section
        if (readUntil(text, LINE_TERMINATORS) == '\r' && current().hasRemaining()
                && buffer.get(buffer.position()) == '\n') {
            buffer.get();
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

        read = true;
        readUntil(text, WORD_DELIMITERS);
        return true;
    }

    /**
     * Gets the section where the next value must be read, which is the next one
     * when the current position has reached the overlap of the current section.
     *
     * @return section where the next value must be read.
     */
    private MappedByteBuffer current() {
        if (buffer.position() >= sectionSize && sectionIndex < sections.length - 1) {
            seek(mappedPosition());
        }
        return buffer;
    }

    /**
     * Gets the position in the file of the next value to be read.
     *
     * @return position in the file.
     */
    private long mappedPosition() {
        return (long) sectionIndex * sectionSize + buffer.position();
    }

    /**
     * Reads up to {@code len} bytes, which can belong to several sections. Less
     * bytes are only read at the end of the file.
     *
     * @param b   array where data is stored.
     * @param off position of the array where the first byte is stored.
     * @param len maximum number of bytes to be read.
     * @return number of bytes read.
     */
    private int readArray(final byte[] b, final int off, final int len) {
        read = true;
        var count = 0;
        while (count < len && current().hasRemaining()) {
            final var length = Math.min(buffer.remaining(), len - count);
            buffer.get(b, off + count, length);
            count += length;
        }
        return count;
    }

    /**
     * Reads bytes of text until a stop character or the end of the file is found, scanning each section of the file
     * directly. The stop character is consumed but not stored.
     *
     * @param text  buffer where read bytes are appended.
     * @param stops ASCII stop characters.
     * @return the stop character that was found, or -1 if the end of the file was reached.
     */
    private int readUntil(final TextBuffer text, final String stops) {
        final var highest = highestCharacter(stops);
        var section = current();
        while (section.hasRemaining()) {
            final var end = section.limit();
            var index = section.position();
            while (index < end) {
                final var value = section.get(index);
                index++;
                if (isStopCharacter(value, stops, highest)) {
                    section.position(index);
                    return value;
                }
                text.append(value);
            }
            section.position(index);
            section = current();
        }
        return -1;
    }
}
