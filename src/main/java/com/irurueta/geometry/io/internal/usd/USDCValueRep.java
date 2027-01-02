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

/**
 * Value representations of a USDC (binary crate) layer, which are 64-bit integers, and the codes of the types of their
 * values. A representation has bits that mark an array, an inlined value, a compressed array and an array edit, the
 * code of the type, and a payload of 48 bits, which is the value itself when it is inlined, or its position in the
 * layer.
 */
final class USDCValueRep {

    /**
     * Code of the type of a value: bool.
     */
    static final int TYPE_BOOL = 1;

    /**
     * Code of the type of a value: uchar.
     */
    static final int TYPE_UCHAR = 2;

    /**
     * Code of the type of a value: int.
     */
    static final int TYPE_INT = 3;

    /**
     * Code of the type of a value: uint.
     */
    static final int TYPE_UINT = 4;

    /**
     * Code of the type of a value: int64.
     */
    static final int TYPE_INT64 = 5;

    /**
     * Code of the type of a value: uint64.
     */
    static final int TYPE_UINT64 = 6;

    /**
     * Code of the type of a value: half.
     */
    static final int TYPE_HALF = 7;

    /**
     * Code of the type of a value: float.
     */
    static final int TYPE_FLOAT = 8;

    /**
     * Code of the type of a value: double.
     */
    static final int TYPE_DOUBLE = 9;

    /**
     * Code of the type of a value: string.
     */
    static final int TYPE_STRING = 10;

    /**
     * Code of the type of a value: token.
     */
    static final int TYPE_TOKEN = 11;

    /**
     * Code of the type of a value: asset.
     */
    static final int TYPE_ASSET = 12;

    /**
     * Code of the type of a value: matrix2d.
     */
    static final int TYPE_MATRIX2D = 13;

    /**
     * Code of the type of a value: matrix3d.
     */
    static final int TYPE_MATRIX3D = 14;

    /**
     * Code of the type of a value: matrix4d.
     */
    static final int TYPE_MATRIX4D = 15;

    /**
     * Code of the type of a value: quatd.
     */
    static final int TYPE_QUATD = 16;

    /**
     * Code of the type of a value: quatf.
     */
    static final int TYPE_QUATF = 17;

    /**
     * Code of the type of a value: quath.
     */
    static final int TYPE_QUATH = 18;

    /**
     * Code of the type of a value: double2.
     */
    static final int TYPE_VEC2D = 19;

    /**
     * Code of the type of a value: float2.
     */
    static final int TYPE_VEC2F = 20;

    /**
     * Code of the type of a value: half2.
     */
    static final int TYPE_VEC2H = 21;

    /**
     * Code of the type of a value: int2.
     */
    static final int TYPE_VEC2I = 22;

    /**
     * Code of the type of a value: double3.
     */
    static final int TYPE_VEC3D = 23;

    /**
     * Code of the type of a value: float3.
     */
    static final int TYPE_VEC3F = 24;

    /**
     * Code of the type of a value: half3.
     */
    static final int TYPE_VEC3H = 25;

    /**
     * Code of the type of a value: int3.
     */
    static final int TYPE_VEC3I = 26;

    /**
     * Code of the type of a value: double4.
     */
    static final int TYPE_VEC4D = 27;

    /**
     * Code of the type of a value: float4.
     */
    static final int TYPE_VEC4F = 28;

    /**
     * Code of the type of a value: half4.
     */
    static final int TYPE_VEC4H = 29;

    /**
     * Code of the type of a value: int4.
     */
    static final int TYPE_VEC4I = 30;

    /**
     * Code of the type of a value: dictionary.
     */
    static final int TYPE_DICTIONARY = 31;

    /**
     * Code of the type of a value: token list operation.
     */
    static final int TYPE_TOKEN_LIST_OP = 32;

    /**
     * Code of the type of a value: string list operation.
     */
    static final int TYPE_STRING_LIST_OP = 33;

    /**
     * Code of the type of a value: path list operation.
     */
    static final int TYPE_PATH_LIST_OP = 34;

    /**
     * Code of the type of a value: reference list operation.
     */
    static final int TYPE_REFERENCE_LIST_OP = 35;

    /**
     * Code of the type of a value: int list operation.
     */
    static final int TYPE_INT_LIST_OP = 36;

    /**
     * Code of the type of a value: int64 list operation.
     */
    static final int TYPE_INT64_LIST_OP = 37;

    /**
     * Code of the type of a value: uint list operation.
     */
    static final int TYPE_UINT_LIST_OP = 38;

    /**
     * Code of the type of a value: uint64 list operation.
     */
    static final int TYPE_UINT64_LIST_OP = 39;

    /**
     * Code of the type of a value: vector of paths.
     */
    static final int TYPE_PATH_VECTOR = 40;

    /**
     * Code of the type of a value: vector of tokens.
     */
    static final int TYPE_TOKEN_VECTOR = 41;

    /**
     * Code of the type of a value: specifier.
     */
    static final int TYPE_SPECIFIER = 42;

    /**
     * Code of the type of a value: permission.
     */
    static final int TYPE_PERMISSION = 43;

    /**
     * Code of the type of a value: variability.
     */
    static final int TYPE_VARIABILITY = 44;

    /**
     * Code of the type of a value: variant selection map.
     */
    static final int TYPE_VARIANT_SELECTION_MAP = 45;

    /**
     * Code of the type of a value: time samples.
     */
    static final int TYPE_TIME_SAMPLES = 46;

    /**
     * Code of the type of a value: payload.
     */
    static final int TYPE_PAYLOAD = 47;

    /**
     * Code of the type of a value: vector of doubles.
     */
    static final int TYPE_DOUBLE_VECTOR = 48;

    /**
     * Code of the type of a value: vector of layer offsets.
     */
    static final int TYPE_LAYER_OFFSET_VECTOR = 49;

    /**
     * Code of the type of a value: vector of strings.
     */
    static final int TYPE_STRING_VECTOR = 50;

    /**
     * Code of the type of a value: blocked value.
     */
    static final int TYPE_VALUE_BLOCK = 51;

    /**
     * Code of the type of a value: nested value.
     */
    static final int TYPE_VALUE = 52;

    /**
     * Code of the type of a value: unregistered value.
     */
    static final int TYPE_UNREGISTERED_VALUE = 53;

    /**
     * Code of the type of a value: list operation of unregistered values.
     */
    static final int TYPE_UNREGISTERED_VALUE_LIST_OP = 54;

    /**
     * Code of the type of a value: payload list operation.
     */
    static final int TYPE_PAYLOAD_LIST_OP = 55;

    /**
     * Code of the type of a value: timecode.
     */
    static final int TYPE_TIMECODE = 56;

    /**
     * Code of the type of a value: path expression.
     */
    static final int TYPE_PATH_EXPRESSION = 57;

    /**
     * Code of the type of a value: relocates.
     */
    static final int TYPE_RELOCATES = 58;

    /**
     * Code of the type of a value: spline.
     */
    static final int TYPE_SPLINE = 59;

    /**
     * Code of the type of a value: animation block.
     */
    static final int TYPE_ANIMATION_BLOCK = 60;

    /**
     * Code of the type of a value: duration.
     */
    static final int TYPE_DURATION = 61;

    /**
     * Bit of a value representation that marks an array.
     */
    static final long ARRAY_BIT = 1L << USDCValueRep.ARRAY_POSITION;

    /**
     * Bit of a value representation that marks an inlined value.
     */
    static final long INLINED_BIT = 1L << USDCValueRep.INLINED_POSITION;

    /**
     * Bit of a value representation that marks a compressed array.
     */
    static final long COMPRESSED_BIT = 1L << USDCValueRep.COMPRESSED_POSITION;

    /**
     * Bit of a value representation that marks an array edit.
     */
    static final long ARRAY_EDIT_BIT = 1L << USDCValueRep.ARRAY_EDIT_POSITION;

    /**
     * Position of the bit that marks an array.
     */
    private static final int ARRAY_POSITION = 63;

    /**
     * Position of the bit that marks an inlined value.
     */
    private static final int INLINED_POSITION = 62;

    /**
     * Position of the bit that marks a compressed array.
     */
    private static final int COMPRESSED_POSITION = 61;

    /**
     * Position of the bit that marks an array edit.
     */
    private static final int ARRAY_EDIT_POSITION = 60;

    /**
     * Shift of the code of the type in a value representation.
     */
    private static final int TYPE_SHIFT = 48;

    /**
     * Mask of the code of the type.
     */
    private static final int TYPE_MASK = 0xFF;

    /**
     * Mask of the payload in a value representation.
     */
    private static final long PAYLOAD_MASK = (1L << TYPE_SHIFT) - 1L;

    /**
     * Prevents instantiation.
     */
    private USDCValueRep() {
    }

    /**
     * Builds a value representation.
     *
     * @param type    code of the type.
     * @param flags   bits that describe the value, or 0.
     * @param payload value or position of the value, of 48 bits at most.
     * @return representation.
     */
    static long of(final int type, final long flags, final long payload) {
        return ((long) type << TYPE_SHIFT) | flags | payload;
    }

    /**
     * Gets the code of the type.
     *
     * @param rep value representation.
     * @return code of the type, which is not necessarily a known one.
     */
    static int type(final long rep) {
        return (int) (rep >>> TYPE_SHIFT) & TYPE_MASK;
    }

    /**
     * Indicates if a representation is of an array.
     *
     * @param rep value representation.
     * @return true if it is.
     */
    static boolean isArray(final long rep) {
        return (rep & ARRAY_BIT) != 0;
    }

    /**
     * Indicates if a representation is of an inlined value.
     *
     * @param rep value representation.
     * @return true if it is.
     */
    static boolean isInlined(final long rep) {
        return (rep & INLINED_BIT) != 0;
    }

    /**
     * Indicates if a representation is of a compressed array.
     *
     * @param rep value representation.
     * @return true if it is.
     */
    static boolean isCompressed(final long rep) {
        return (rep & COMPRESSED_BIT) != 0;
    }

    /**
     * Indicates if a representation is of an array edit.
     *
     * @param rep value representation.
     * @return true if it is.
     */
    static boolean isArrayEdit(final long rep) {
        return (rep & ARRAY_EDIT_BIT) != 0;
    }

    /**
     * Gets the payload.
     *
     * @param rep value representation.
     * @return value or position of the value, never negative.
     */
    static long payload(final long rep) {
        return rep & PAYLOAD_MASK;
    }
}
