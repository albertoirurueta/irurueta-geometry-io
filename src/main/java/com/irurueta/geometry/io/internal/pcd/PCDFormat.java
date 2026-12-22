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
package com.irurueta.geometry.io.internal.pcd;

/**
 * Keywords, field names and sizes of the PCD (Point Cloud Library) file format.
 */
public final class PCDFormat {

    /**
     * Character that starts a comment line.
     */
    public static final char COMMENT = '#';

    /**
     * Keyword of the version line.
     */
    public static final String KEY_VERSION = "VERSION";

    /**
     * Keyword of the line with the names of the fields.
     */
    public static final String KEY_FIELDS = "FIELDS";

    /**
     * Older keyword of the line with the names of the fields.
     */
    public static final String KEY_COLUMNS = "COLUMNS";

    /**
     * Type of signed integer fields.
     */
    public static final char TYPE_SIGNED = 'I';

    /**
     * Type of unsigned integer fields.
     */
    public static final char TYPE_UNSIGNED = 'U';

    /**
     * Type of floating point fields.
     */
    public static final char TYPE_FLOAT = 'F';

    /**
     * Name of the field with the X coordinate.
     */
    public static final String FIELD_X = "x";

    /**
     * Name of the field with the Y coordinate.
     */
    public static final String FIELD_Y = "y";

    /**
     * Name of the field with the Z coordinate.
     */
    public static final String FIELD_Z = "z";

    /**
     * Name of the field with the X component of the normal.
     */
    public static final String FIELD_NORMAL_X = "normal_x";

    /**
     * Name of the field with the Y component of the normal.
     */
    public static final String FIELD_NORMAL_Y = "normal_y";

    /**
     * Name of the field with the Z component of the normal.
     */
    public static final String FIELD_NORMAL_Z = "normal_z";

    /**
     * Name of the field with a packed colour.
     */
    public static final String FIELD_RGB = "rgb";

    /**
     * Name of the field with a packed colour and alpha.
     */
    public static final String FIELD_RGBA = "rgba";

    /**
     * Size in bytes of 1 byte fields.
     */
    public static final int SIZE_1 = 1;

    /**
     * Size in bytes of 2 bytes fields.
     */
    public static final int SIZE_2 = 2;

    /**
     * Size in bytes of 4 bytes fields.
     */
    public static final int SIZE_4 = 4;

    /**
     * Size in bytes of 8 bytes fields.
     */
    public static final int SIZE_8 = 8;

    /**
     * First line written by this library, which identifies the file as a PCD file.
     */
    static final String MAGIC = "# .PCD v0.7 - Point Cloud Data file format";

    /**
     * Version written by this library.
     */
    static final String VERSION_WRITTEN = "0.7";

    /**
     * Keyword of the line with the size in bytes of each field.
     */
    static final String KEY_SIZE = "SIZE";

    /**
     * Keyword of the line with the type of each field.
     */
    static final String KEY_TYPE = "TYPE";

    /**
     * Keyword of the line with the number of elements of each field.
     */
    static final String KEY_COUNT = "COUNT";

    /**
     * Keyword of the line with the width of the cloud.
     */
    static final String KEY_WIDTH = "WIDTH";

    /**
     * Keyword of the line with the height of the cloud.
     */
    static final String KEY_HEIGHT = "HEIGHT";

    /**
     * Keyword of the line with the viewpoint.
     */
    static final String KEY_VIEWPOINT = "VIEWPOINT";

    /**
     * Keyword of the line with the number of points.
     */
    static final String KEY_POINTS = "POINTS";

    /**
     * Keyword of the last line of the header, after which the data starts.
     */
    static final String KEY_DATA = "DATA";

    /**
     * Value of {@link #KEY_DATA} for text data.
     */
    static final String DATA_ASCII = "ascii";

    /**
     * Value of {@link #KEY_DATA} for binary data.
     */
    static final String DATA_BINARY = "binary";

    /**
     * Value of {@link #KEY_DATA} for data compressed with LZF.
     */
    static final String DATA_BINARY_COMPRESSED = "binary_compressed";

    /**
     * Viewpoint written by this library (translation and quaternion, no transformation).
     */
    static final String VIEWPOINT_IDENTITY = "0 0 0 1 0 0 0";

    /**
     * Name of the fields that only pad the record.
     */
    static final String FIELD_PADDING = "_";

    /**
     * Name of the field with the intensity.
     */
    static final String FIELD_INTENSITY = "intensity";

    /**
     * Constructor to prevent instantiation.
     */
    private PCDFormat() {
    }
}
