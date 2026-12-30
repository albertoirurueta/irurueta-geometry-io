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
package com.irurueta.geometry.io.internal.binary;

/**
 * Constants of the binary v3 format, and helpers to lay out its sections.
 * <p>
 * Offsets and sizes are in bytes. Every multi-byte value uses the byte order of the header, and every section and
 * array starts at a multiple of {@link #ALIGNMENT}. The layout is documented in {@code format-binary.adoc}.
 */
public final class BinaryV3Format {

    /**
     * Length of the magic bytes.
     */
    public static final int MAGIC_LENGTH = 8;

    /**
     * Version stored in the header.
     */
    public static final byte VERSION = 3;

    /**
     * Primitive type of triangles (value of OpenGL and glTF).
     */
    public static final int PRIMITIVE_TRIANGLES = 4;

    /**
     * Maximum length of the name of a chunk or of an extra attribute, in bytes of UTF-8.
     */
    public static final int MAX_NAME_LENGTH = 65535;

    /**
     * Magic bytes that start every file: {@code \x89IGM\r\n\x1a\n}. The first byte is not ASCII, so the file cannot be mistaken for a text file or for a binary v2 file.
     */
    static final byte[] MAGIC = {(byte) 0x89, 0x49, 0x47, 0x4D, 0x0D, 0x0A, 0x1A, 0x0A};

    /**
     * Value of the byte order field for little-endian files.
     */
    static final byte LITTLE_ENDIAN = 0;

    /**
     * Value of the byte order field for big-endian files.
     */
    static final byte BIG_ENDIAN = 1;

    /**
     * Flag (bit 0) of the header indicating that sections have a CRC32.
     */
    static final int FLAG_CRC = 1;

    /**
     * Alignment in bytes of every section and every array.
     */
    static final int ALIGNMENT = 8;

    /**
     * Size in bytes of the header.
     */
    static final int HEADER_SIZE = 80;

    /**
     * Offset of the version.
     */
    static final int HEADER_VERSION_OFFSET = 8;

    /**
     * Offset of the byte order.
     */
    static final int HEADER_BYTE_ORDER_OFFSET = 9;

    /**
     * Offset of the flags.
     */
    static final int HEADER_FLAGS_OFFSET = 10;

    /**
     * Offset of the header size.
     */
    static final int HEADER_SIZE_OFFSET = 12;

    /**
     * Offset of the offset of the table of contents.
     */
    static final int HEADER_TOC_OFFSET_OFFSET = 16;

    /**
     * Offset of the file length.
     */
    static final int HEADER_FILE_LENGTH_OFFSET = 24;

    /**
     * Offset of the number of entries of the table of contents.
     */
    static final int HEADER_ENTRY_COUNT_OFFSET = 32;

    /**
     * Offset of the size of an entry.
     */
    static final int HEADER_ENTRY_SIZE_OFFSET = 36;

    /**
     * Offset of the number of chunks.
     */
    static final int HEADER_CHUNK_COUNT_OFFSET = 40;

    /**
     * Offset of the number of materials.
     */
    static final int HEADER_MATERIAL_COUNT_OFFSET = 44;

    /**
     * Offset of the number of textures.
     */
    static final int HEADER_TEXTURE_COUNT_OFFSET = 48;

    /**
     * Offset of the CRC32 of the table of contents.
     */
    static final int HEADER_TOC_CRC_OFFSET = 52;

    /**
     * Offset of the global bounding box (6 floats).
     */
    static final int HEADER_BOUNDING_BOX_OFFSET = 56;

    /**
     * Size in bytes of an entry of the table of contents.
     */
    static final int ENTRY_SIZE = 24;

    /**
     * Offset of the CRC32 within an entry.
     */
    static final int ENTRY_CRC_OFFSET = 4;

    /**
     * Offset of the section offset within an entry.
     */
    static final int ENTRY_OFFSET_OFFSET = 8;

    /**
     * Offset of the section size within an entry.
     */
    static final int ENTRY_SIZE_OFFSET = 16;

    /**
     * Type of a chunk section.
     */
    static final int SECTION_CHUNK = 1;

    /**
     * Type of a material section.
     */
    static final int SECTION_MATERIAL = 2;

    /**
     * Type of a texture section.
     */
    static final int SECTION_TEXTURE = 3;

    /**
     * Primitive type of a point cloud (value of OpenGL and glTF).
     */
    static final int PRIMITIVE_POINTS = 0;

    /**
     * Primitive type of independent lines (value of OpenGL and glTF).
     */
    static final int PRIMITIVE_LINES = 1;

    /**
     * Material index of a chunk without material.
     */
    static final int NO_MATERIAL = -1;

    /**
     * Size in bytes of the fixed part of a chunk section, before the descriptors.
     */
    static final int CHUNK_HEADER_SIZE = 48;

    /**
     * Size in bytes of an attribute descriptor.
     */
    static final int DESCRIPTOR_SIZE = 32;

    /**
     * Size in bytes of an attribute descriptor of a chunk with extra (named) attributes, which adds the offset and the
     * length of the name.
     */
    static final int DESCRIPTOR_SIZE_WITH_NAME = 40;

    /**
     * Offset within a descriptor of the offset of the name from the start of the section.
     */
    static final int DESCRIPTOR_NAME_OFFSET_OFFSET = 32;

    /**
     * Offset within a descriptor of the length of the name in bytes.
     */
    static final int DESCRIPTOR_NAME_LENGTH_OFFSET = 36;

    /**
     * Semantic of the positions (vertex coordinates).
     */
    static final int SEMANTIC_POSITIONS = 1;

    /**
     * Semantic of the normals.
     */
    static final int SEMANTIC_NORMALS = 2;

    /**
     * Semantic of the texture coordinates.
     */
    static final int SEMANTIC_TEXTURE_COORDINATES = 3;

    /**
     * Semantic of the colours.
     */
    static final int SEMANTIC_COLORS = 4;

    /**
     * Semantic of the indices.
     */
    static final int SEMANTIC_INDICES = 5;

    /**
     * Semantic of the name of the chunk (UTF-8 bytes).
     */
    static final int SEMANTIC_NAME = 6;

    /**
     * Semantic of the second texture coordinates.
     */
    static final int SEMANTIC_SECOND_TEXTURE_COORDINATES = 7;

    /**
     * Semantic of the colours as floats.
     */
    static final int SEMANTIC_FLOAT_COLORS = 8;

    /**
     * Semantic of the transform (4x4 matrix of doubles in column-major order).
     */
    static final int SEMANTIC_TRANSFORM = 9;

    /**
     * Semantic of an extra attribute, which has a name and can be repeated.
     */
    static final int SEMANTIC_EXTRA = 10;

    /**
     * Component type of unsigned 8-bit values (value of OpenGL and glTF).
     */
    static final int TYPE_UNSIGNED_BYTE = 5121;

    /**
     * Component type of unsigned 16-bit values (value of OpenGL and glTF).
     */
    static final int TYPE_UNSIGNED_SHORT = 5123;

    /**
     * Component type of signed 32-bit values (value of OpenGL and glTF).
     */
    static final int TYPE_INT = 5124;

    /**
     * Component type of unsigned 32-bit values (value of OpenGL and glTF).
     */
    static final int TYPE_UNSIGNED_INT = 5125;

    /**
     * Component type of 32-bit floating point values (value of OpenGL and glTF).
     */
    static final int TYPE_FLOAT = 5126;

    /**
     * Component type of 64-bit floating point values (value of OpenGL).
     */
    static final int TYPE_DOUBLE = 5130;

    /**
     * Size in bytes of the fixed part of a material section.
     */
    static final int MATERIAL_HEADER_SIZE = 8;

    /**
     * Size in bytes of the fixed part of a material property.
     */
    static final int PROPERTY_HEADER_SIZE = 16;

    /**
     * Tag of the ambient colour (3 unsigned bytes).
     */
    static final int PROPERTY_AMBIENT_COLOR = 1;

    /**
     * Tag of the diffuse colour (3 unsigned bytes).
     */
    static final int PROPERTY_DIFFUSE_COLOR = 2;

    /**
     * Tag of the specular colour (3 unsigned bytes).
     */
    static final int PROPERTY_SPECULAR_COLOR = 3;

    /**
     * Tag of the specular coefficient (float).
     */
    static final int PROPERTY_SPECULAR_COEFFICIENT = 4;

    /**
     * Tag of the transparency (unsigned byte).
     */
    static final int PROPERTY_TRANSPARENCY = 5;

    /**
     * Tag of the illumination (int).
     */
    static final int PROPERTY_ILLUMINATION = 6;

    /**
     * Tag of the base colour (4 floats, RGBA).
     */
    static final int PROPERTY_BASE_COLOR = 7;

    /**
     * Tag of the metallic factor (float).
     */
    static final int PROPERTY_METALLIC = 8;

    /**
     * Tag of the roughness factor (float).
     */
    static final int PROPERTY_ROUGHNESS = 9;

    /**
     * Tag of the emissive colour (3 floats).
     */
    static final int PROPERTY_EMISSIVE_COLOR = 10;

    /**
     * Tag of the alpha mode (int: 0 opaque, 1 mask, 2 blend).
     */
    static final int PROPERTY_ALPHA_MODE = 11;

    /**
     * Tag of the alpha cutoff (float).
     */
    static final int PROPERTY_ALPHA_CUTOFF = 12;

    /**
     * Tag of the double-sided flag (unsigned byte).
     */
    static final int PROPERTY_DOUBLE_SIDED = 13;

    /**
     * Tag of the ambient texture (texture id, width and height).
     */
    static final int PROPERTY_AMBIENT_TEXTURE = 16;

    /**
     * Tag of the diffuse texture (texture id, width and height).
     */
    static final int PROPERTY_DIFFUSE_TEXTURE = 17;

    /**
     * Tag of the specular texture (texture id, width and height).
     */
    static final int PROPERTY_SPECULAR_TEXTURE = 18;

    /**
     * Tag of the alpha texture (texture id, width and height).
     */
    static final int PROPERTY_ALPHA_TEXTURE = 19;

    /**
     * Tag of the bump texture (texture id, width and height).
     */
    static final int PROPERTY_BUMP_TEXTURE = 20;

    /**
     * Tag of the base colour texture (texture id, width and height).
     */
    static final int PROPERTY_BASE_COLOR_TEXTURE = 21;

    /**
     * Tag of the metallic texture (texture id, width and height).
     */
    static final int PROPERTY_METALLIC_TEXTURE = 22;

    /**
     * Tag of the roughness texture (texture id, width and height).
     */
    static final int PROPERTY_ROUGHNESS_TEXTURE = 23;

    /**
     * Tag of the emissive texture (texture id, width and height).
     */
    static final int PROPERTY_EMISSIVE_TEXTURE = 24;

    /**
     * Tag of the normal texture (texture id, width and height).
     */
    static final int PROPERTY_NORMAL_TEXTURE = 25;

    /**
     * Tag of the occlusion texture (texture id, width and height).
     */
    static final int PROPERTY_OCCLUSION_TEXTURE = 26;

    /**
     * Value added to the tag of a texture to get the tag of its scale and offset (4 floats: scale u, scale v, offset u
     * and offset v).
     */
    static final int PROPERTY_SCALE_OFFSET_DELTA = 32;

    /**
     * Value added to the tag of a texture to get the tag of its wrap modes and texture coordinates set (3 ints: wrap
     * u, wrap v and set).
     */
    static final int PROPERTY_WRAP_DELTA = 64;

    /**
     * Size in bytes of the header of a texture section.
     */
    static final int TEXTURE_HEADER_SIZE = 24;

    /**
     * Type of the section of the scene. There is at most one.
     */
    static final int SECTION_SCENE = 4;

    /**
     * Type of the section of an animation. There is one for each animation, in order.
     */
    static final int SECTION_ANIMATION = 5;

    /**
     * Semantic of the node and the skin of a chunk.
     */
    static final int SEMANTIC_SCENE_REFERENCES = 11;

    /**
     * Semantic of the joint palette.
     */
    static final int SEMANTIC_JOINT_PALETTE = 12;

    /**
     * Semantic of the joint indices of the influences.
     */
    static final int SEMANTIC_JOINT_INDICES = 13;

    /**
     * Semantic of the joint weights of the influences.
     */
    static final int SEMANTIC_JOINT_WEIGHTS = 14;

    /**
     * Semantic of the description of the morph targets.
     */
    static final int SEMANTIC_MORPH_TARGETS = 15;

    /**
     * Semantic of the position deltas of a morph target, which is repeated.
     */
    static final int SEMANTIC_MORPH_POSITIONS = 16;

    /**
     * Semantic of the normal deltas of a morph target, which is repeated.
     */
    static final int SEMANTIC_MORPH_NORMALS = 17;

    /**
     * Size in bytes of the header of the section of the scene.
     */
    static final int SCENE_HEADER_SIZE = 24;

    /**
     * Size in bytes of the header of the description of the morph targets of a chunk.
     */
    static final int MORPH_DESCRIPTION_HEADER_SIZE = 8;

    /**
     * Size in bytes of the fixed part of the description of a morph target: default weight, flags and length of the
     * name.
     */
    static final int MORPH_TARGET_HEADER_SIZE = 16;

    /**
     * Flag of a morph target that has position deltas.
     */
    static final int MORPH_FLAG_POSITIONS = 1;

    /**
     * Flag of a morph target that has normal deltas.
     */
    static final int MORPH_FLAG_NORMALS = 2;

    /**
     * Length of a string that is null ({@code 0xffffffff}).
     */
    static final int NULL_STRING_LENGTH = -1;

    /**
     * Code of a perspective camera.
     */
    static final int CAMERA_PERSPECTIVE = 0;

    /**
     * Code of an orthographic camera.
     */
    static final int CAMERA_ORTHOGRAPHIC = 1;

    /**
     * Flag of a camera defined by its horizontal field of view.
     */
    static final int CAMERA_FLAG_HORIZONTAL = 1;

    /**
     * Flag of a camera with an aspect ratio.
     */
    static final int CAMERA_FLAG_ASPECT_RATIO = 2;

    /**
     * Code of a transform of translation, rotation and scale.
     */
    static final int TRANSFORM_TRANSLATION_ROTATION_SCALE = 0;

    /**
     * Code of a transform given by a matrix.
     */
    static final int TRANSFORM_MATRIX = 1;

    /**
     * Code of a transform given by operations.
     */
    static final int TRANSFORM_OPERATIONS = 2;

    /**
     * Flag of a visible node.
     */
    static final int NODE_FLAG_VISIBLE = 1;

    /**
     * Code of a translation operation.
     */
    static final int OPERATION_TRANSLATION = 0;

    /**
     * Code of a rotation operation around an axis.
     */
    static final int OPERATION_AXIS_ROTATION = 1;

    /**
     * Code of a rotation operation given by a quaternion.
     */
    static final int OPERATION_QUATERNION_ROTATION = 2;

    /**
     * Code of a scale operation.
     */
    static final int OPERATION_SCALE = 3;

    /**
     * Code of a matrix operation.
     */
    static final int OPERATION_MATRIX = 4;

    /**
     * Code of a skew operation.
     */
    static final int OPERATION_SKEW = 5;

    /**
     * Code of a look at operation.
     */
    static final int OPERATION_LOOK_AT = 6;

    /**
     * Code of the animated translation.
     */
    static final int PROPERTY_CODE_TRANSLATION = 0;

    /**
     * Code of the animated rotation.
     */
    static final int PROPERTY_CODE_ROTATION = 1;

    /**
     * Code of the animated scale.
     */
    static final int PROPERTY_CODE_SCALE = 2;

    /**
     * Code of the animated visibility.
     */
    static final int PROPERTY_CODE_VISIBILITY = 3;

    /**
     * Code of the animated base colour.
     */
    static final int PROPERTY_CODE_BASE_COLOR = 4;

    /**
     * Code of the animated emissive colour.
     */
    static final int PROPERTY_CODE_EMISSIVE_COLOR = 5;

    /**
     * Code of the animated ambient colour.
     */
    static final int PROPERTY_CODE_AMBIENT_COLOR = 6;

    /**
     * Code of the animated diffuse colour.
     */
    static final int PROPERTY_CODE_DIFFUSE_COLOR = 7;

    /**
     * Code of the animated specular colour.
     */
    static final int PROPERTY_CODE_SPECULAR_COLOR = 8;

    /**
     * Code of the animated vertical field of view.
     */
    static final int PROPERTY_CODE_VERTICAL_FIELD_OF_VIEW = 9;

    /**
     * Code of the animated aspect ratio.
     */
    static final int PROPERTY_CODE_ASPECT_RATIO = 10;

    /**
     * Code of the animated half width.
     */
    static final int PROPERTY_CODE_HALF_WIDTH = 11;

    /**
     * Code of the animated half height.
     */
    static final int PROPERTY_CODE_HALF_HEIGHT = 12;

    /**
     * Code of the animated near distance.
     */
    static final int PROPERTY_CODE_NEAR = 13;

    /**
     * Code of the animated far distance.
     */
    static final int PROPERTY_CODE_FAR = 14;

    /**
     * Code of the animated morph weights.
     */
    static final int PROPERTY_CODE_MORPH_WEIGHTS = 15;

    /**
     * Code of an animated transform operation.
     */
    static final int PROPERTY_CODE_OPERATION = 16;

    /**
     * Code of the animated opacity.
     */
    static final int PROPERTY_CODE_OPACITY = 17;

    /**
     * Code of the animated horizontal field of view.
     */
    static final int PROPERTY_CODE_HORIZONTAL_FIELD_OF_VIEW = 18;

    /**
     * Code of the step interpolation.
     */
    static final int INTERPOLATION_STEP = 0;

    /**
     * Code of the linear interpolation.
     */
    static final int INTERPOLATION_LINEAR = 1;

    /**
     * Code of the cubic spline interpolation.
     */
    static final int INTERPOLATION_CUBICSPLINE = 2;

    /**
     * Code of the B&eacute;zier interpolation.
     */
    static final int INTERPOLATION_BEZIER = 3;

    /**
     * Code of the Hermite interpolation.
     */
    static final int INTERPOLATION_HERMITE = 4;

    /**
     * Constructor. Prevents instantiation of this utility class.
     */
    private BinaryV3Format() {
    }

    /**
     * Gets the magic bytes that start every file.
     *
     * @return a copy of the magic bytes.
     */
    public static byte[] magic() {
        return MAGIC.clone();
    }

    /**
     * Rounds a position up to the next multiple of {@link #ALIGNMENT}.
     *
     * @param position position in bytes. Must not be negative.
     * @return the position itself if it is already aligned, or the next aligned one.
     */
    static long align(final long position) {
        return (position + ALIGNMENT - 1) & -ALIGNMENT;
    }
}
