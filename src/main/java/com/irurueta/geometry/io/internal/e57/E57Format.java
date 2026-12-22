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

/**
 * Constants of the E57 format (ASTM E2807): file header, pages, packets and names of the XML section.
 */
public final class E57Format {

    // ---- File header and pages ----

    /**
     * Signature at the start of an E57 file.
     */
    public static final String SIGNATURE = "ASTM-E57";

    /**
     * Length in bytes of the signature.
     */
    public static final int SIGNATURE_LENGTH = 8;

    /**
     * Major version supported.
     */
    public static final int MAJOR_VERSION = 1;

    /**
     * Minor version written.
     */
    public static final int MINOR_VERSION = 0;

    /**
     * Length in bytes of the file header.
     */
    public static final int HEADER_LENGTH = 48;

    /**
     * Default page size in bytes, including the CRC.
     */
    public static final int PAGE_SIZE = 1024;

    /**
     * Length in bytes of the CRC-32C that ends each page.
     */
    public static final int CRC_LENGTH = 4;

    // ---- Fields of a point ----

    /**
     * Cartesian X coordinate field.
     */
    public static final String CARTESIAN_X = "cartesianX";

    /**
     * Cartesian Y coordinate field.
     */
    public static final String CARTESIAN_Y = "cartesianY";

    /**
     * Cartesian Z coordinate field.
     */
    public static final String CARTESIAN_Z = "cartesianZ";

    /**
     * Spherical range field.
     */
    public static final String SPHERICAL_RANGE = "sphericalRange";

    /**
     * Spherical azimuth field.
     */
    public static final String SPHERICAL_AZIMUTH = "sphericalAzimuth";

    /**
     * Spherical elevation field.
     */
    public static final String SPHERICAL_ELEVATION = "sphericalElevation";

    /**
     * Red colour field.
     */
    public static final String COLOR_RED = "colorRed";

    /**
     * Green colour field.
     */
    public static final String COLOR_GREEN = "colorGreen";

    /**
     * Blue colour field.
     */
    public static final String COLOR_BLUE = "colorBlue";

    /**
     * Intensity field.
     */
    public static final String INTENSITY = "intensity";

    /**
     * Field that tells whether the Cartesian coordinates of a point are valid (0 when valid).
     */
    public static final String CARTESIAN_INVALID_STATE = "cartesianInvalidState";

    /**
     * Field that tells whether the spherical coordinates of a point are valid (0 when valid).
     */
    public static final String SPHERICAL_INVALID_STATE = "sphericalInvalidState";

    /**
     * Field that tells whether the intensity of a point is valid (0 when valid).
     */
    public static final String INTENSITY_INVALID_STATE = "isIntensityInvalid";

    /**
     * Field that tells whether the colour of a point is valid (0 when valid).
     */
    public static final String COLOR_INVALID_STATE = "isColorInvalid";

    // ---- Extension for normals ----

    /**
     * Namespace prefix of the normals extension.
     */
    public static final String NORMALS_PREFIX = "nor";

    /**
     * Normal X field name, local to the extension.
     */
    public static final String NORMAL_X = "normalX";

    /**
     * Normal Y field name, local to the extension.
     */
    public static final String NORMAL_Y = "normalY";

    /**
     * Normal Z field name, local to the extension.
     */
    public static final String NORMAL_Z = "normalZ";

    /**
     * Minimum page size in bytes.
     */
    static final int MIN_PAGE_SIZE = 8;

    // ---- Binary section ----

    /**
     * Section id of a compressed vector section.
     */
    static final int SECTION_COMPRESSED_VECTOR = 1;

    /**
     * Length in bytes of the header of a compressed vector section.
     */
    static final int SECTION_HEADER_LENGTH = 32;

    /**
     * Packet type of an index packet.
     */
    static final int PACKET_INDEX = 0;

    /**
     * Packet type of a data packet.
     */
    static final int PACKET_DATA = 1;

    /**
     * Packet type of an empty packet.
     */
    static final int PACKET_EMPTY = 2;

    // ---- XML elements and attributes ----

    /**
     * Name of the root element.
     */
    static final String ROOT = "e57Root";

    /**
     * Name of the vector of scans.
     */
    static final String DATA_3D = "data3D";

    /**
     * Name of the element of a scan name.
     */
    static final String NAME = "name";

    /**
     * Name of the element of a scan identifier.
     */
    static final String GUID = "guid";

    /**
     * Name of the pose element.
     */
    static final String POSE = "pose";

    /**
     * Name of the rotation element of a pose.
     */
    static final String ROTATION = "rotation";

    /**
     * Name of the translation element of a pose.
     */
    static final String TRANSLATION = "translation";

    /**
     * Name of the colour limits element.
     */
    static final String COLOR_LIMITS = "colorLimits";

    /**
     * Name of the intensity limits element.
     */
    static final String INTENSITY_LIMITS = "intensityLimits";

    /**
     * Name of the points element.
     */
    static final String POINTS = "points";

    /**
     * Name of the prototype element of a compressed vector.
     */
    static final String PROTOTYPE = "prototype";

    /**
     * Name of the codecs element of a compressed vector.
     */
    static final String CODECS = "codecs";

    /**
     * Value of the {@link #ATTR_TYPE} attribute of a vector.
     */
    static final String TYPE_VECTOR = "Vector";

    /**
     * Value of the {@link #ATTR_TYPE} attribute of a compressed vector.
     */
    static final String TYPE_COMPRESSED_VECTOR = "CompressedVector";

    /**
     * Value of the {@link #ATTR_TYPE} attribute of a structure.
     */
    static final String TYPE_STRUCTURE = "Structure";

    /**
     * Value of the {@link #ATTR_TYPE} attribute of a float.
     */
    static final String TYPE_FLOAT = "Float";

    /**
     * Value of the {@link #ATTR_TYPE} attribute of an integer.
     */
    static final String TYPE_INTEGER = "Integer";

    /**
     * Value of the {@link #ATTR_TYPE} attribute of a scaled integer.
     */
    static final String TYPE_SCALED_INTEGER = "ScaledInteger";

    /**
     * Value of the {@link #ATTR_TYPE} attribute of a string.
     */
    static final String TYPE_STRING = "String";

    /**
     * Attribute with the type of an element.
     */
    static final String ATTR_TYPE = "type";

    /**
     * Attribute with the precision of a float ({@link #PRECISION_SINGLE} or {@link #PRECISION_DOUBLE}).
     */
    static final String ATTR_PRECISION = "precision";

    /**
     * Value of the precision attribute of a 4-byte float.
     */
    static final String PRECISION_SINGLE = "single";

    /**
     * Value of the precision attribute of an 8-byte float.
     */
    static final String PRECISION_DOUBLE = "double";

    /**
     * Attribute with the minimum of an integer or float.
     */
    static final String ATTR_MINIMUM = "minimum";

    /**
     * Attribute with the maximum of an integer or float.
     */
    static final String ATTR_MAXIMUM = "maximum";

    /**
     * Attribute with the scale of a scaled integer.
     */
    static final String ATTR_SCALE = "scale";

    /**
     * Attribute with the offset of a scaled integer.
     */
    static final String ATTR_OFFSET = "offset";

    /**
     * Attribute with the physical offset of a binary section.
     */
    static final String ATTR_FILE_OFFSET = "fileOffset";

    /**
     * Attribute with the number of records of a compressed vector.
     */
    static final String ATTR_RECORD_COUNT = "recordCount";

    /**
     * Attribute with the number of children of a vector that can be omitted.
     */
    static final String ATTR_ALLOW_HETEROGENEOUS_CHILDREN = "allowHeterogeneousChildren";

    /**
     * Name of the minimum limit inside the colour and intensity limits.
     */
    static final String LIMIT_MINIMUM_SUFFIX = "Minimum";

    /**
     * Name of the maximum limit inside the colour and intensity limits.
     */
    static final String LIMIT_MAXIMUM_SUFFIX = "Maximum";

    /**
     * Namespace URI of the normals extension.
     */
    static final String NORMALS_NAMESPACE = "http://www.libe57.org/E57_NOR_surface_normals.txt";

    /**
     * Utility class: not instantiable.
     */
    private E57Format() {
    }
}
