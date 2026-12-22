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
package com.irurueta.geometry.io.internal.las;

/**
 * Constants of the LAS format (ASPRS), versions 1.0 to 1.4, and helpers about the point data record formats.
 * <p>
 * All the multi-byte values of a LAS file are little endian.
 */
public final class LASFormat {

    /**
     * Header size in bytes of versions 1.0 to 1.2.
     */
    public static final int HEADER_SIZE_1_2 = 227;

    /**
     * Header size in bytes of version 1.4.
     */
    public static final int HEADER_SIZE_1_4 = 375;

    /**
     * Highest point data record format.
     */
    public static final int MAX_RECORD_FORMAT = 10;

    /**
     * Mask of the return number in the byte of formats 0 to 5.
     */
    public static final int RETURN_NUMBER_MASK = 0x07;

    /**
     * Shift of the number of returns in the byte of formats 0 to 5.
     */
    public static final int NUMBER_OF_RETURNS_SHIFT = 3;

    /**
     * Mask of the number of returns once shifted, in formats 0 to 5.
     */
    public static final int NUMBER_OF_RETURNS_MASK = 0x07;

    /**
     * Bit of the scan direction in the byte of formats 0 to 5.
     */
    public static final int SCAN_DIRECTION_BIT = 0x40;

    /**
     * Bit of the edge of flight line in the byte of formats 0 to 5.
     */
    public static final int EDGE_OF_FLIGHT_LINE_BIT = 0x80;

    /**
     * Mask of the classification in formats 0 to 5.
     */
    public static final int CLASSIFICATION_MASK_LEGACY = 0x1F;

    /**
     * Mask of the return number in the first byte of formats 6 to 10.
     */
    public static final int RETURN_NUMBER_MASK_EXTENDED = 0x0F;

    /**
     * Shift of the number of returns in the first byte of formats 6 to 10.
     */
    public static final int NUMBER_OF_RETURNS_SHIFT_EXTENDED = 4;

    /**
     * Mask of the classification flags in the second byte of formats 6 to 10.
     */
    public static final int CLASSIFICATION_FLAGS_MASK = 0x0F;

    /**
     * Shift of the scanner channel in the second byte of formats 6 to 10.
     */
    public static final int SCANNER_CHANNEL_SHIFT = 4;

    /**
     * Mask of the scanner channel once shifted.
     */
    public static final int SCANNER_CHANNEL_MASK = 0x03;

    /**
     * Factor that converts the scan angle of formats 6 to 10 (a 16-bit integer) to degrees.
     */
    public static final float SCAN_ANGLE_FACTOR = 0.006f;

    /**
     * File signature of every LAS file ({@code LASF}).
     */
    static final byte[] SIGNATURE = {'L', 'A', 'S', 'F'};

    /**
     * Header size in bytes of version 1.3.
     */
    static final int HEADER_SIZE_1_3 = 235;

    /**
     * Highest minor version.
     */
    static final int MAX_MINOR_VERSION = 4;

    /**
     * Bit of the record format byte that marks a compressed (LAZ) file.
     */
    static final int LAZ_BIT_7 = 0x80;

    /**
     * Second bit of the record format byte that is set by some compressors.
     */
    static final int LAZ_BIT_6 = 0x40;

    /**
     * Mask that gives the record format from the record format byte.
     */
    static final int RECORD_FORMAT_MASK = 0x3F;

    /**
     * Bit of the scan direction in the second byte of formats 6 to 10.
     */
    static final int SCAN_DIRECTION_BIT_EXTENDED = 0x40;

    /**
     * Bit of the edge of flight line in the second byte of formats 6 to 10.
     */
    static final int EDGE_OF_FLIGHT_LINE_BIT_EXTENDED = 0x80;

    /**
     * Bit of the global encoding that tells that the coordinate system is WKT (required by formats 6 to 10).
     */
    static final int GLOBAL_ENCODING_WKT = 0x10;

    /**
     * Length in bytes of the point data record of formats 0 to 10, without extra bytes.
     */
    private static final int[] RECORD_LENGTHS = {20, 28, 26, 34, 57, 63, 30, 36, 38, 59, 67};

    /**
     * Offset in a record of the GPS time in formats 1, 3, 4 and 5.
     */
    private static final int GPS_TIME_OFFSET_LEGACY = 20;

    /**
     * Offset in a record of the GPS time in formats 6 to 10.
     */
    private static final int GPS_TIME_OFFSET_EXTENDED = 22;

    /**
     * Offset in a record of the colour in format 2.
     */
    private static final int COLOR_OFFSET_FORMAT_2 = 20;

    /**
     * Offset in a record of the colour in formats 3 and 5.
     */
    private static final int COLOR_OFFSET_GPS_LEGACY = 28;

    /**
     * Offset in a record of the colour in formats 7, 8 and 10.
     */
    private static final int COLOR_OFFSET_EXTENDED = 30;

    /**
     * Offset in a record of the near infrared in formats 8 and 10.
     */
    private static final int NIR_OFFSET = 36;

    /**
     * Index of the first extended record format.
     */
    private static final int FIRST_EXTENDED_FORMAT = 6;

    /**
     * Minor version from which the header is the one of version 1.4.
     */
    private static final int MINOR_1_4 = 4;

    /**
     * Minor version whose header is the one of version 1.3.
     */
    private static final int MINOR_1_3 = 3;

    /**
     * Bit mask where bit n is set when record format n has red, green and blue (formats 2, 3, 5, 7, 8 and 10).
     */
    private static final int COLOR_FORMATS_MASK = 0x5AC;

    /**
     * First record format that has near infrared.
     */
    private static final int NIR_FORMAT_FIRST = 8;

    /**
     * Last record format that has near infrared.
     */
    private static final int NIR_FORMAT_LAST = 10;

    /**
     * Constructor of a utility class.
     */
    private LASFormat() {
    }

    /**
     * Gets the length of a record of a format, without extra bytes.
     *
     * @param recordFormat record format (0 to 10).
     * @return length in bytes.
     */
    public static int recordLength(final int recordFormat) {
        return RECORD_LENGTHS[recordFormat];
    }

    /**
     * Indicates whether a record format is one of 6 to 10, which have 8-bit classes and 16-bit scan angles.
     *
     * @param recordFormat record format.
     * @return true if it is an extended format.
     */
    public static boolean isExtended(final int recordFormat) {
        return recordFormat >= FIRST_EXTENDED_FORMAT;
    }

    /**
     * Indicates whether a record format has GPS time.
     *
     * @param recordFormat record format (0 to 10).
     * @return true if it has it (all but formats 0 and 2).
     */
    public static boolean hasGpsTime(final int recordFormat) {
        return recordFormat != 0 && recordFormat != 2;
    }

    /**
     * Indicates whether a record format has red, green and blue.
     *
     * @param recordFormat record format (0 to 10).
     * @return true if it has them (formats 2, 3, 5, 7, 8 and 10).
     */
    public static boolean hasColor(final int recordFormat) {
        return (COLOR_FORMATS_MASK >> recordFormat & 1) != 0;
    }

    /**
     * Indicates whether a record format has near infrared.
     *
     * @param recordFormat record format (0 to 10).
     * @return true if it has it (formats 8 and 10).
     */
    public static boolean hasNir(final int recordFormat) {
        return recordFormat == NIR_FORMAT_FIRST || recordFormat == NIR_FORMAT_LAST;
    }

    /**
     * Gets the offset of the GPS time in a record.
     *
     * @param recordFormat record format (0 to 10).
     * @return offset in bytes, or -1 if the format has no GPS time.
     */
    public static int gpsTimeOffset(final int recordFormat) {
        if (!hasGpsTime(recordFormat)) {
            return -1;
        }
        return isExtended(recordFormat) ? GPS_TIME_OFFSET_EXTENDED : GPS_TIME_OFFSET_LEGACY;
    }

    /**
     * Gets the offset of the red value in a record (green and blue follow, 2 bytes each).
     *
     * @param recordFormat record format (0 to 10).
     * @return offset in bytes, or -1 if the format has no colour.
     */
    public static int colorOffset(final int recordFormat) {
        if (!hasColor(recordFormat)) {
            return -1;
        }
        if (recordFormat == 2) {
            return COLOR_OFFSET_FORMAT_2;
        }
        return isExtended(recordFormat) ? COLOR_OFFSET_EXTENDED : COLOR_OFFSET_GPS_LEGACY;
    }

    /**
     * Gets the offset of the near infrared in a record.
     *
     * @param recordFormat record format (0 to 10).
     * @return offset in bytes, or -1 if the format has no near infrared.
     */
    public static int nirOffset(final int recordFormat) {
        return hasNir(recordFormat) ? NIR_OFFSET : -1;
    }

    /**
     * Gets the header size of a version.
     *
     * @param minor minor number of the version (1.0 to 1.4).
     * @return header size in bytes.
     */
    static int headerSize(final int minor) {
        if (minor >= MINOR_1_4) {
            return HEADER_SIZE_1_4;
        }
        return minor == MINOR_1_3 ? HEADER_SIZE_1_3 : HEADER_SIZE_1_2;
    }

    /**
     * Indicates whether a record format is known.
     *
     * @param recordFormat record format.
     * @return true if it is from 0 to 10.
     */
    static boolean isValidRecordFormat(final int recordFormat) {
        return recordFormat >= 0 && recordFormat <= MAX_RECORD_FORMAT;
    }
}
