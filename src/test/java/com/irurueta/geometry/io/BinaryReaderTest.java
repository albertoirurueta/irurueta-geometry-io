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

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder.Chunk;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder.ChunkField;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder.DescriptorField;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder.EntryField;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder.HeaderField;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder.MaterialField;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder.Property;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder.PropertyField;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder.TextureField;
import com.irurueta.geometry.io.internal.binary.BinaryV3Writer;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import com.irurueta.statistics.UniformRandomizer;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.floatThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BinaryReader}.
 */
public class BinaryReaderTest {

    /**
     * Number of vertices of a chunk of triangles without indices.
     */
    private static final int UNINDEXED_VERTEX_COUNT = 9;

    /**
     * Limit of vertices that is not a multiple of the vertices of a triangle.
     */
    private static final int UNINDEXED_LIMIT = 7;

    /**
     * Size of the buffers used to compare texture data.
     */
    private static final int BUFFER_SIZE = 1024;

    /**
     * Name of the PLY file converted to binary format by several tests.
     */
    private static final String RANDOM_BIG_PLY = "ply/randomBig.ply";

    /**
     * Name of the binary file generated from {@link #RANDOM_BIG_PLY}.
     */
    private static final String RANDOM_BIG_BIN = "randomBig.bin";

    /**
     * Binary format version supported by the reader.
     */
    private static final byte SUPPORTED_VERSION = 2;

    /**
     * Identifier of the textures declared in crafted files.
     */
    private static final int TEXTURE_ID = 5;

    /**
     * Width and height of the textures declared in crafted files.
     */
    private static final int TEXTURE_SIZE = 4;

    /**
     * Maximum value of the progress notified by the reader.
     */
    private static final float MAX_PROGRESS = 1.0f;

    /**
     * Maximum X coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MAX_X = 4.0f;

    /**
     * Minimum X coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MIN_X = -1.0f;

    /**
     * Minimum Y coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MIN_Y = -2.0f;

    /**
     * Minimum Z coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MIN_Z = -3.0f;

    /**
     * Maximum Y coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MAX_Y = 5.0f;

    /**
     * Maximum Z coordinate of the bounding box built by {@link #bbox()}.
     */
    private static final float BBOX_MAX_Z = 6.0f;

    /**
     * Number of chunks written by the test that reads several chunks.
     */
    private static final int CHUNK_COUNT = 3;

    /**
     * Identifier of the material that has no optional data.
     */
    private static final int EMPTY_MATERIAL_ID = 3;

    /**
     * Number of bytes used by the vertices coordinates of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int COORDS_BYTES = 12;

    /**
     * Third vertex coordinate of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final float COORD_Z = 3.0f;

    /**
     * Number of color components of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int COLOR_COMPONENTS = 3;

    /**
     * Red component of the color of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int COLOR_RED = 255;

    /**
     * Green component of the color of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int COLOR_GREEN = 128;

    /**
     * Number of bytes used by the indices of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int INDICES_BYTES = 4;

    /**
     * Second index of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int SECOND_INDEX = 258;

    /**
     * Number of bytes used by the texture coordinates of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int TEXTURE_COORDS_BYTES = 8;

    /**
     * First texture coordinate of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final float TEXTURE_COORD_U = 0.5f;

    /**
     * Second texture coordinate of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final float TEXTURE_COORD_V = 0.25f;

    /**
     * Number of bytes used by the normals of the chunk built by {@link #fullPayload(boolean)}.
     */
    private static final int NORMALS_BYTES = 12;

    /**
     * Identifier of the material built by {@link #fullPayload(boolean)}.
     */
    private static final int MATERIAL_ID = 7;

    /**
     * Ambient red color of the material.
     */
    private static final int AMBIENT_RED = 200;

    /**
     * Ambient green color of the material.
     */
    private static final int AMBIENT_GREEN = 100;

    /**
     * Ambient blue color of the material.
     */
    private static final int AMBIENT_BLUE = 50;

    /**
     * Diffuse red color of the material.
     */
    private static final int DIFFUSE_RED = 201;

    /**
     * Diffuse green color of the material.
     */
    private static final int DIFFUSE_GREEN = 101;

    /**
     * Diffuse blue color of the material.
     */
    private static final int DIFFUSE_BLUE = 51;

    /**
     * Specular red color of the material.
     */
    private static final int SPECULAR_RED = 202;

    /**
     * Specular green color of the material.
     */
    private static final int SPECULAR_GREEN = 102;

    /**
     * Specular blue color of the material.
     */
    private static final int SPECULAR_BLUE = 52;

    /**
     * Specular coefficient of the material.
     */
    private static final float SPECULAR_COEFFICIENT = 0.75f;

    /**
     * Identifier of the ambient texture map of the material.
     */
    private static final int AMBIENT_MAP_ID = 10;

    /**
     * Identifier of the diffuse texture map of the material.
     */
    private static final int DIFFUSE_MAP_ID = 11;

    /**
     * Identifier of the specular texture map of the material.
     */
    private static final int SPECULAR_MAP_ID = 12;

    /**
     * Identifier of the alpha texture map of the material.
     */
    private static final int ALPHA_MAP_ID = 13;

    /**
     * Identifier of the bump texture map of the material.
     */
    private static final int BUMP_MAP_ID = 14;

    /**
     * Width of the bump texture map of the material.
     */
    private static final int BUMP_MAP_WIDTH = 640;

    /**
     * Height of the bump texture map of the material.
     */
    private static final int BUMP_MAP_HEIGHT = 480;

    /**
     * Width of the texture maps that are not checked.
     */
    private static final int MAP_WIDTH = 3;

    /**
     * Height of the texture maps that are not checked.
     */
    private static final int MAP_HEIGHT = 4;

    /**
     * Transparency of the material.
     */
    private static final int TRANSPARENCY = 220;

    /**
     * Declared length of a texture that is longer than the file.
     */
    private static final long HUGE_TEXTURE_LENGTH = 1000L;

    /**
     * Declared size of a chunk that is longer than the file.
     */
    private static final int HUGE_CHUNK_SIZE = 1000;

    /**
     * Declared size of a negative chunk.
     */
    private static final int NEGATIVE_CHUNK_SIZE = -5;

    /**
     * Number of filler bytes used to build crafted payloads.
     */
    private static final int FILLER_LENGTH = 8;

    /**
     * Declared negative size of floating point data.
     */
    private static final int NEGATIVE_FLOAT_SIZE = -4;

    /**
     * Declared negative size of indices data.
     */
    private static final int NEGATIVE_INDICES_SIZE = -2;

    /**
     * Declared size that is not a multiple of the element size.
     */
    private static final int ODD_SIZE = 3;

    /**
     * Declared size of floating point data that exceeds the chunk.
     */
    private static final int EXCEEDING_FLOAT_SIZE = 400;

    /**
     * Declared size of colors or indices data that exceeds the chunk.
     */
    private static final int EXCEEDING_SIZE = 100;

    /**
     * Seed of the randomisers that generate meshes.
     */
    private static final long SEED = 1234L;

    /**
     * Number of vertices of the meshes that are split.
     */
    private static final int SPLIT_VERTEX_COUNT = 1000;

    /**
     * Number of indices of the meshes that are split.
     */
    private static final int SPLIT_INDEX_COUNT = 3000;

    /**
     * Limit of vertices of the chunks that is a bit lower than the number of vertices of the meshes that are split.
     */
    private static final int HALF_LIMIT = 500;

    /**
     * Limit of vertices of the chunks that makes the chunks that are split to have a few vertices.
     */
    private static final int SMALL_LIMIT = 7;

    /**
     * Limit of vertices of the chunks that is the lowest able to hold a triangle.
     */
    private static final int TRIANGLE_LIMIT = 3;

    /**
     * Limit of vertices of the chunks that is not able to hold a triangle.
     */
    private static final int BELOW_TRIANGLE_LIMIT = 2;

    /**
     * Limit of vertices of the chunks that is higher than the initial capacity of the buffers of the readers.
     */
    private static final int ABOVE_INITIAL_CAPACITY_LIMIT = 66000;

    /**
     * Number of vertices of the chunk that is read after one that is split.
     */
    private static final int TAIL_VERTEX_COUNT = 3;

    /**
     * Number of indices of the chunk that is read after one that is split.
     */
    private static final int TAIL_INDEX_COUNT = 3;

    /**
     * Number of flags of the optional properties of a material of version 2.
     */
    private static final int V2_MATERIAL_FLAGS = 11;

    /**
     * Number of bytes of the bounding box of version 2 chunks.
     */
    private static final int V2_BOX_BYTES = 24;

    /**
     * Number of vertices of a mesh whose chunks are corrupted.
     */
    private static final int CORRUPTED_VERTEX_COUNT = 30;

    /**
     * Number of indices of a mesh whose chunks are corrupted.
     */
    private static final int CORRUPTED_INDEX_COUNT = 9;

    /**
     * Limit of vertices of the chunks whose stored chunk is corrupted.
     */
    private static final int CORRUPTED_LIMIT = 10;

    /**
     * Number of vertices of the large meshes, which need 32-bit indices.
     */
    private static final int LARGE_VERTEX_COUNT = 70000;

    /**
     * Number of indices of the large meshes.
     */
    private static final int LARGE_INDEX_COUNT = 210000;

    /**
     * Number of vertices of the small meshes.
     */
    private static final int SMALL_VERTEX_COUNT = 12;

    /**
     * Number of indices of the small meshes.
     */
    private static final int SMALL_INDEX_COUNT = 18;

    /**
     * Range of the random coordinates.
     */
    private static final float COORDINATE_RANGE = 100.0f;

    /**
     * Greatest value of a colour component.
     */
    private static final int MAX_COLOR_VALUE = 255;

    /**
     * Number of components of the colours of the meshes.
     */
    private static final int MESH_COLOR_COMPONENTS = 4;

    /**
     * Number of components of a position.
     */
    private static final int XYZ = 3;

    /**
     * Number of components of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Component type of 8-bit unsigned values in the file.
     */
    private static final int TYPE_U8 = 5121;

    /**
     * Component type of 16-bit unsigned values in the file.
     */
    private static final int TYPE_U16 = 5123;

    /**
     * Component type of 32-bit signed values in the file.
     */
    private static final int TYPE_I32 = 5124;

    /**
     * Component type of 32-bit unsigned values in the file.
     */
    private static final int TYPE_U32 = 5125;

    /**
     * Component type of floats in the file.
     */
    private static final int TYPE_F32 = 5126;

    /**
     * Component type that is not defined.
     */
    private static final int TYPE_UNKNOWN = 9999;

    /**
     * Value that does not fit anywhere: the greatest unsigned 32-bit value.
     */
    private static final long HUGE_U32 = 0xffffffffL;

    /**
     * Offset or size that is far beyond the end of any test file.
     */
    private static final long FAR_BEYOND_FILE = 1L << Integer.SIZE;

    /**
     * A small count that is higher than the number of sections of the test files.
     */
    private static final long TOO_MANY = 99;

    /**
     * Section type of chunks.
     */
    private static final int SECTION_CHUNK = 1;

    /**
     * Section type of materials.
     */
    private static final int SECTION_MATERIAL = 2;

    /**
     * Section type of textures.
     */
    private static final int SECTION_TEXTURE = 3;

    /**
     * Section type that readers do not know.
     */
    private static final int SECTION_UNKNOWN = 77;

    /**
     * Length of the unknown section.
     */
    private static final int UNKNOWN_SECTION_LENGTH = 21;

    /**
     * Header size that is lower than the minimum.
     */
    private static final long SMALL_HEADER_SIZE = 79;

    /**
     * Entry size that is lower than the minimum.
     */
    private static final long SMALL_ENTRY_SIZE = 23;

    /**
     * Chunk section size that cannot hold the fixed part of a chunk.
     */
    private static final long SMALL_CHUNK_SECTION = 47;

    /**
     * Material section size that cannot hold the fixed part of a material.
     */
    private static final long SMALL_MATERIAL_SECTION = 4;

    /**
     * Texture section size that cannot hold the fixed part of a texture.
     */
    private static final long SMALL_TEXTURE_SECTION = 8;

    /**
     * Number of bytes of the table of contents entries that are skipped.
     */
    private static final int EXTRA_ENTRY_BYTES = 16;

    /**
     * Number of bytes of the header that are skipped.
     */
    private static final int EXTRA_HEADER_BYTES = 40;

    /**
     * Number of bytes of each attribute descriptor that are skipped.
     */
    private static final int EXTRA_DESCRIPTOR_BYTES = 8;

    /**
     * Number of bytes of the header of a texture that are skipped.
     */
    private static final int EXTRA_TEXTURE_HEADER_BYTES = 8;

    /**
     * Flags that readers must ignore.
     */
    private static final int UNKNOWN_FLAGS = 0x8000;

    /**
     * Length of the first truncated file, which is shorter than the header.
     */
    private static final int TRUNCATED_BEFORE_HEADER = 40;

    /**
     * Length of the second truncated file, which cuts a section.
     */
    private static final int TRUNCATED_IN_SECTION = 120;

    /**
     * Length of the images of the textures.
     */
    private static final int IMAGE_LENGTH = 3000;

    /**
     * Value that is not an illumination model.
     */
    private static final int INVALID_ILLUMINATION = 99;

    /**
     * Illumination model stored in the materials.
     */
    private static final int ILLUMINATION_VALUE = 2;

    /**
     * Tag of material properties that readers do not know.
     */
    private static final int UNKNOWN_TAG = 99;

    /**
     * Number of components of the unknown property.
     */
    private static final int UNKNOWN_PROPERTY_LENGTH = 5;

    /**
     * Number of arrays of a chunk with positions, normals, texture coordinates, colours and indices.
     */
    private static final int ARRAYS_PER_CHUNK = 5;

    /**
     * Value of a primitive type that does not exist (1 is lines, which are supported).
     */
    private static final int INVALID_PRIMITIVE_TYPE = 2;

    /**
     * Index of the descriptor of the positions in the chunk of {@link #fullChunk()}.
     */
    private static final int POSITIONS_DESCRIPTOR = 0;

    /**
     * Index of the descriptor of the normals in the chunk of {@link #fullChunk()}.
     */
    private static final int NORMALS_DESCRIPTOR = 1;

    /**
     * Index of the descriptor of the texture coordinates in the chunk of {@link #fullChunk()}.
     */
    private static final int TEXTURE_COORDINATES_DESCRIPTOR = 2;

    /**
     * Index of the descriptor of the colours in the chunk of {@link #fullChunk()}.
     */
    private static final int COLORS_DESCRIPTOR = 3;

    /**
     * Index of the descriptor of the indices in the chunk of {@link #fullChunk()}.
     */
    private static final int INDICES_DESCRIPTOR = 4;

    /**
     * Semantic of positions.
     */
    private static final long SEMANTIC_POSITIONS = 1;

    /**
     * Number of components that no semantic accepts.
     */
    private static final long TOO_MANY_COMPONENTS = 5;

    /**
     * Misaligned offset of an array, which is after the descriptors.
     */
    private static final long MISALIGNED_OFFSET = 210;

    /**
     * Material index that is lower than the one that means no material.
     */
    private static final int NEGATIVE_MATERIAL_INDEX = -2;

    /**
     * Greatest X coordinate of the point cloud.
     */
    private static final float POINT_MAX_X = 1.0f;

    /**
     * Greatest Y coordinate of the point cloud.
     */
    private static final float POINT_MAX_Y = 2.5f;

    /**
     * Greatest Z coordinate of the point cloud.
     */
    private static final float POINT_MAX_Z = 3.5f;

    /**
     * Index of an entry in the table of contents.
     */
    private static final int ENTRY_OF_MATERIAL = 1;

    /**
     * Index of the entry of the texture in the table of contents of {@link #corruptibleBuilder()}.
     */
    private static final int ENTRY_OF_TEXTURE = 2;

    /**
     * Index of the property that is corrupted in {@link #corruptibleBuilder()}.
     */
    private static final int FIRST_PROPERTY = 0;

    /**
     * Number of textures of the material of {@link #fullMaterial(ByteOrder)}.
     */
    private static final int TEXTURE_PROPERTY_COUNT = 5;

    /**
     * Value of the first texture property.
     */
    private static final int FIRST_TEXTURE_ID = 20;

    /**
     * Width of the textures of the material.
     */
    private static final int PROPERTY_TEXTURE_WIDTH = 640;

    /**
     * Height of the textures of the material.
     */
    private static final int PROPERTY_TEXTURE_HEIGHT = 480;

    /**
     * Id of the material shared by chunks.
     */
    private static final int SHARED_MATERIAL_ID = 41;

    /**
     * Id of the second material.
     */
    private static final int SECOND_MATERIAL_ID = 42;

    /**
     * Id of the texture stored in the files.
     */
    private static final int STORED_TEXTURE_ID = 8;

    /**
     * Width of the texture stored in the files.
     */
    private static final int STORED_TEXTURE_WIDTH = 30;

    /**
     * Height of the texture stored in the files.
     */
    private static final int STORED_TEXTURE_HEIGHT = 40;

    /**
     * Number of textures stored in the file with several textures.
     */
    private static final int SEVERAL_TEXTURES = 3;

    /**
     * Last tag that the reader knows for textures.
     */
    private static final int FIRST_TEXTURE_TAG = 16;

    /**
     * Tag of the specular coefficient.
     */
    private static final int TAG_COEFFICIENT = 4;

    /**
     * Tag of the illumination.
     */
    private static final int TAG_ILLUMINATION = 6;

    /**
     * Tags of the properties that are made of floats.
     */
    private static final int[] FLOAT_TAGS = {4, 7, 8, 9, 10, 12};

    /**
     * Tags of the properties that have a fixed type and number of components.
     */
    private static final int[] KNOWN_TAGS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 16, 17, 18, 19, 20, 21,
            22, 23, 24, 25, 26};

    /**
     * Number of vertices of the chunks that have every new field and are split.
     */
    private static final int NEW_SPLIT_VERTEX_COUNT = 30;

    /**
     * Distance between the two vertices of a line of the chunks that have every new field and are split.
     */
    private static final int NEW_SPLIT_LINE_STEP = 7;

    /**
     * Distances of the second and third vertices of a triangle of the chunks that have every new field and are split.
     */
    private static final int[] NEW_SPLIT_TRIANGLE_STEPS = {3, 11};

    /**
     * Factor of the value of the second texture coordinates of the chunks that are split, which depends on the
     * vertex.
     */
    private static final int NEW_SPLIT_UV_FACTOR = 100;

    /**
     * Factor of the value of the positions of the chunks that are split, which depends on the vertex.
     */
    private static final int NEW_SPLIT_POSITION_FACTOR = 10;

    /**
     * Factor of the value of the first extra attribute of the chunks that are split, which depends on the vertex.
     */
    private static final float NEW_SPLIT_CONFIDENCE_FACTOR = 0.25f;

    /**
     * Positions of the vertices of the chunk that has every new field.
     */
    private static final float[] NEW_POSITIONS = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f,
            0.0f};

    /**
     * Indices of the lines of the chunk that has every new field.
     */
    private static final int[] NEW_LINE_INDICES = {0, 1, 1, 2, 2, 3, 3, 0};

    /**
     * Colours of the vertices of the chunk that has every new field.
     */
    private static final int[] NEW_COLORS = {255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255, 1, 2, 3, 4};

    /**
     * Float colours of the vertices of the chunk that has every new field.
     */
    private static final float[] NEW_FLOAT_COLORS = {1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f,
            1.0f, 1.0f, 0.5f, 0.25f, 0.125f, 0.0625f};

    /**
     * Second texture coordinates of the chunk that has every new field.
     */
    private static final float[] NEW_SECOND_UVS = {0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f};

    /**
     * Values of the first extra attribute of the chunk that has every new field.
     */
    private static final float[] NEW_CONFIDENCE_VALUES = {0.1f, 0.2f, 0.3f, 0.4f};

    /**
     * Values of the second extra attribute of the chunk that has every new field.
     */
    private static final float[] NEW_MOTION_VALUES = {1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f, 7.0f, 8.0f};

    /**
     * Transform of the chunk that has every new field, in column-major order.
     */
    private static final double[] NEW_TRANSFORM = {1.0, 0.0, 0.0, 0.0, 0.0, 2.0, 0.0, 0.0, 0.0, 0.0, 3.0, 0.0, 4.0,
            5.0, 6.0, 1.0};

    /**
     * Name of the chunk that has every new field, with characters that need more than one byte.
     */
    private static final String NEW_NAME = "caf\u00e9 \u4e2d";

    /**
     * Name of the first extra attribute.
     */
    private static final String CONFIDENCE_NAME = "confidence";

    /**
     * Name of the second extra attribute.
     */
    private static final String MOTION_NAME = "motion";

    /**
     * Maximum difference between the expected and the read values of a transform.
     */
    private static final double TRANSFORM_TOLERANCE = 1e-12;

    /**
     * Number of vertices of the chunks used to corrupt the new fields.
     */
    private static final int NEW_VERTEX_COUNT = 4;

    /**
     * Index of the descriptor of the name, in the chunk used to corrupt the new fields.
     */
    private static final int NAME_DESCRIPTOR = 1;

    /**
     * Index of the descriptor of the second texture coordinates, in the chunk used to corrupt the new fields.
     */
    private static final int SECOND_UV_DESCRIPTOR = 2;

    /**
     * Index of the descriptor of the float colours, in the chunk used to corrupt the new fields.
     */
    private static final int FLOAT_COLORS_DESCRIPTOR = 3;

    /**
     * Index of the descriptor of the transform, in the chunk used to corrupt the new fields.
     */
    private static final int TRANSFORM_DESCRIPTOR = 4;

    /**
     * Index of the descriptor of the first extra attribute, in the chunk used to corrupt the new fields.
     */
    private static final int EXTRA_DESCRIPTOR = 5;

    /**
     * Index of the descriptor of the colours in the chunk with colours and float colours.
     */
    private static final int COLORS_AND_FLOATS_COLORS_DESCRIPTOR = 1;

    /**
     * Length in bytes of a name that is longer than allowed.
     */
    private static final int TOO_LONG_NAME = 65536;

    /**
     * Length in bytes of a name that does not fit in the section of a small chunk.
     */
    private static final long LONG_NAME_LENGTH = 60000;

    /**
     * Number of components of a transform that is not a 4x4 matrix.
     */
    private static final long TRANSFORM_COMPONENTS = 15;

    /**
     * Size in bytes of the colours of three components of the vertices of the chunks used to corrupt the new fields.
     */
    private static final long THREE_COMPONENT_COLORS_SIZE = 12;

    /**
     * Value of a texture wrap mode that does not exist.
     */
    private static final int INVALID_WRAP_MODE = 3;

    /**
     * Value of a texture coordinates set that does not exist.
     */
    private static final int INVALID_COORDINATES_SET = 2;

    /**
     * Value of an alpha mode that does not exist.
     */
    private static final int INVALID_ALPHA_MODE = 3;

    /**
     * Value of the alpha mode that is read in the tests.
     */
    private static final int BLEND_ALPHA_MODE = 2;

    /**
     * Factors of the base colour, metallic, roughness, emissive colour and alpha cutoff of the materials.
     */
    private static final float[] PBR_VALUES = {0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 0.45f};

    /**
     * Scale and offset of the textures of the materials.
     */
    private static final float[] SCALE_OFFSET = {2.0f, 3.0f, 0.25f, 0.5f};

    /**
     * Identifier of the textures of the materials that have sampling.
     */
    private static final int SAMPLING_TEXTURE_ID = 3;

    /**
     * Size in pixels of the textures of the materials that have sampling.
     */
    private static final int SAMPLING_TEXTURE_SIZE = 16;

    /**
     * Tags of the properties that are not known, and that must be skipped.
     */
    private static final int[] SKIPPED_TAGS = {14, 15, 27, 47, 59, 79, 91, 99};

    /**
     * Limit of vertices of 16-bit indices, used to read the big grid.
     */
    private static final int GRID_MAX_VERTICES = 65535;

    /**
     * Limit of joints of the chunks of the big grid, which is the joints of a triangle with its influences.
     */
    private static final int GRID_MAX_JOINTS = 3 * SceneTestSources.GRID_INFLUENCES;

    /**
     * Metallic factor given to a material of the scene that is set, and not to that of the source.
     */
    private static final float EDITED_METALLIC = 0.25f;

    /**
     * Index of a node or skin that is not in the sample scene.
     */
    private static final int MISSING_INDEX = 99;

    /**
     * Limit of vertices that splits the chunks of the sample scene.
     */
    private static final int SCENE_SPLIT_VERTICES = 3;

    /**
     * Folder where generated files are stored. It is removed once each test finishes.
     */
    @TempDir
    private Path tempDir;

    /**
     * True while all start notifications received so far are valid.
     */
    private boolean startValid = true;

    /**
     * True while all end notifications received so far are valid.
     */
    private boolean endValid = true;

    /**
     * True while all progress notifications received so far are valid.
     */
    private boolean progressValid = true;

    /**
     * True while the reader was locked in all notifications received so far.
     */
    private boolean lockedValid = true;

    /**
     * Number of start notifications received.
     */
    private int startCounter = 0;

    /**
     * Number of end notifications received.
     */
    private int endCounter = 0;

    /**
     * Last progress notified.
     */
    private float previousProgress = 0.0f;

    /**
     * Textures generated by the OBJ reader, indexed by identifier.
     */
    private final Map<Integer, File> objTextures = new HashMap<>();

    /**
     * Textures generated by the binary reader, indexed by identifier.
     */
    private final Map<Integer, File> binTextures = new HashMap<>();

    /**
     * Checks that the settings of animated reading have the defaults of {@link AnimatableReader}.
     */
    @Test
    void constructor_whenNoArguments_hasDefaultAnimationSettings() {
        final var reader = new BinaryReader();

        assertFalse(reader.isAnimationEnabled());
        assertEquals(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX, reader.getInfluencesPerVertex());
        assertEquals(AnimatableReader.UNLIMITED_JOINTS, reader.getMaxJointsInChunk());
        assertNull(reader.getScene());
    }

    /**
     * Checks that animated reading can be enabled.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setAnimationEnabled_whenNotLocked_enablesAnimatedReading() throws LockedException {
        final var reader = new BinaryReader();

        reader.setAnimationEnabled(true);

        assertTrue(reader.isAnimationEnabled());
    }

    /**
     * Checks that the number of influences per vertex can be changed.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setInfluencesPerVertex_whenNotLocked_changesInfluences() throws LockedException {
        final var reader = new BinaryReader();

        reader.setInfluencesPerVertex(SceneTestSources.GRID_INFLUENCES);

        assertEquals(SceneTestSources.GRID_INFLUENCES, reader.getInfluencesPerVertex());
    }

    /**
     * Checks that a number of influences per vertex under 1 is rejected.
     */
    @Test
    void setInfluencesPerVertex_whenZero_throwsIllegalArgumentException() {
        final var reader = new BinaryReader();

        assertThrows(IllegalArgumentException.class, () -> reader.setInfluencesPerVertex(0));
    }

    /**
     * Checks that the limit of joints of a chunk can be changed.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setMaxJointsInChunk_whenNotLocked_changesLimit() throws LockedException {
        final var reader = new BinaryReader();

        reader.setMaxJointsInChunk(GRID_MAX_JOINTS);

        assertEquals(GRID_MAX_JOINTS, reader.getMaxJointsInChunk());
    }

    /**
     * Checks that a limit of joints that cannot hold one vertex is rejected.
     */
    @Test
    void setMaxJointsInChunk_whenOne_throwsIllegalArgumentException() {
        final var reader = new BinaryReader();

        assertThrows(IllegalArgumentException.class, () -> reader.setMaxJointsInChunk(1));
    }

    /**
     * Checks that a material edited in the scene that is set, and not in the scene of the source, is the one stored.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void read_whenMaterialOfSceneWasEdited_returnsEditedMaterial() throws Exception {
        final var sourceBuilder = new Scene.Builder();
        sourceBuilder.addMaterial(new Material());
        final var sourceScene = sourceBuilder.build();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        chunk.setMaterial(sourceScene.getMaterials().getFirst());
        final var edited = new Material();
        edited.setMetallicFactor(EDITED_METALLIC);
        final var builder = new Scene.Builder();
        builder.addMaterial(edited);
        final var file = tempDir.resolve("edited.bin").toFile();
        final var writer = new BinaryWriter(SceneTestSources.source(sourceScene, List.of(chunk)), file);
        writer.setScene(builder.build());
        writer.write();

        try (final var reader = new BinaryReader(file)) {
            reader.setAnimationEnabled(true);
            final var read = reader.read().next();

            final var result = reader.getScene().getMaterials().getFirst();
            assertSame(result, read.getMaterial());
            assertEquals(EDITED_METALLIC, result.getMetallicFactor());
        }
    }

    /**
     * Checks that no setting of animated reading can be changed while reading.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void setAnimationEnabled_whenReading_throwsLockedException() throws Exception {
        try (final var reader = new BinaryReader(writeSampleScene(false, false))) {
            reader.read();

            assertThrows(LockedException.class, () -> reader.setAnimationEnabled(true));
            assertThrows(LockedException.class, () -> reader.setInfluencesPerVertex(1));
            assertThrows(LockedException.class, () -> reader.setMaxJointsInChunk(GRID_MAX_JOINTS));
        }
    }

    /**
     * Checks that disabling animated reading discards the scene.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void setAnimationEnabled_whenDisabledAfterReading_discardsScene() throws Exception {
        try (final var reader = new BinaryReader(writeSampleScene(false, false))) {
            reader.setAnimationEnabled(true);
            SceneTestSources.readAll(reader);
            assertNotNull(reader.getScene());

            reader.setAnimationEnabled(false);

            assertNull(reader.getScene());
        }
    }

    /**
     * Checks that a file with a scene is read with the same scene, poses and animation data of its chunks, in both byte
     * orders and with and without CRC.
     *
     * @param bigEndian true to write in big-endian order.
     * @param crc       true to write CRC.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void read_whenAnimationEnabled_returnsSceneAndChunks(final boolean bigEndian, final boolean crc)
            throws Exception {
        final var expectedScene = SceneSamples.scene();
        final var expected = SceneTestSources.sampleChunks(expectedScene);
        try (final var reader = new BinaryReader(writeSampleScene(bigEndian, crc))) {
            reader.setAnimationEnabled(true);

            final var iterator = reader.read();
            final var scene = reader.getScene();

            SceneSamples.assertSameScene(expectedScene, scene);
            SceneSamples.assertSamePoses(expectedScene, scene);
            for (final var chunk : expected) {
                SceneTestSources.assertAnimatedChunk(expectedScene, chunk, scene, iterator.next());
            }
            assertFalse(iterator.hasNext());
            assertSame(scene, reader.getScene());
        }
    }

    /**
     * Checks that a static reading of a file with a scene gives chunks without animation data, with the arrays and
     * transform that were stored, and checks their CRC.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void read_whenAnimationDisabled_returnsStaticChunks() throws Exception {
        final var expected = SceneTestSources.sampleChunks(SceneSamples.scene());
        try (final var reader = new BinaryReader(writeSampleScene(false, true))) {
            final var chunks = SceneTestSources.readAll(reader);

            assertNull(reader.getScene());
            assertEquals(expected.size(), chunks.size());
            for (var i = 0; i < chunks.size(); i++) {
                final var chunk = chunks.get(i);
                assertNull(chunk.getNode());
                assertNull(chunk.getSkin());
                assertNull(chunk.getJointIndicesData());
                assertNull(chunk.getJointWeightsData());
                assertNull(chunk.getJointPalette());
                assertTrue(chunk.getMorphTargets().isEmpty());
                SceneTestSources.assertStaticArrays(expected.get(i), chunk);
            }
        }
    }

    /**
     * Checks that stored chunks with more vertices than the limit are divided, and every piece keeps its node, skin and
     * morph targets.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void next_whenSceneChunksExceedVertexLimit_splitsThemKeepingAnimationData() throws Exception {
        final var expected = SceneTestSources.sampleChunks(SceneSamples.scene());
        try (final var reader = new BinaryReader(writeSampleScene(false, false))) {
            reader.setAnimationEnabled(true);
            reader.setMaxVerticesInChunk(SCENE_SPLIT_VERTICES);

            final var chunks = SceneTestSources.readAll(reader);

            assertEquals(2 * expected.size(), chunks.size());
            for (var i = 0; i < chunks.size(); i++) {
                final var original = expected.get(i / 2);
                final var chunk = chunks.get(i);
                assertEquals(original.getNode().getIndex(), chunk.getNode().getIndex());
                assertEquals(original.getSkin() == null, chunk.getSkin() == null);
                assertEquals(original.getJointIndicesData() == null, chunk.getJointIndicesData() == null);
                assertNull(chunk.getJointPalette());
                assertEquals(original.getMorphTargets().size(), chunk.getMorphTargets().size());
            }
        }
    }

    /**
     * Checks that a skinned and morphed chunk of more than 65535 vertices is read without gaps.
     *
     * @param maxVertices maximum number of vertices of a chunk.
     * @param maxJoints   maximum number of joints of a chunk.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @CsvSource({"65535,2147483647", "2147483647,2147483647", "65535,18", "2147483647,18"})
    void next_whenBigSkinnedAndMorphedChunk_returnsChunksWithoutGaps(final int maxVertices, final int maxJoints)
            throws Exception {
        final var scene = SceneTestSources.gridScene();
        final var original = SceneTestSources.gridChunk(scene);
        final var file = tempDir.resolve("grid.bin").toFile();
        final var writer = new BinaryWriter(SceneTestSources.source(scene, List.of(original)), file);
        writer.setScene(scene);
        writer.write();

        try (final var reader = new BinaryReader(file)) {
            reader.setAnimationEnabled(true);
            reader.setInfluencesPerVertex(SceneTestSources.GRID_INFLUENCES);
            reader.setMaxJointsInChunk(maxJoints);
            reader.setMaxVerticesInChunk(maxVertices);

            final var chunks = SceneTestSources.readAll(reader);

            assertTrue(chunks.size() > 1 || maxVertices == GeometryReader.UNLIMITED_VERTICES
                    && maxJoints == AnimatableReader.UNLIMITED_JOINTS);
            SceneTestSources.assertGridEquals(scene, original, reader.getScene(), chunks, maxVertices, maxJoints);
        }
    }

    /**
     * Checks that glTF and COLLADA files with skins and morph targets are converted keeping their scene and chunks.
     *
     * @param name name of the test file.
     * @throws Exception if converting or reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"gltf/RiggedSimple.glb", "gltf/RiggedFigure.glb", "gltf/SimpleSkin.gltf",
        "gltf/AnimatedMorphCube.glb", "gltf/SimpleMorph.gltf", "collada/authored-skinned-morphed.dae",
        "collada/authored-skinned-sid.dae", "collada/authored-morphed.dae"})
    void read_whenConvertedFromAnimatedSample_returnsItsSceneAndChunks(final String name) throws Exception {
        final var input = TestFiles.get(name);
        final var file = tempDir.resolve("converted.bin").toFile();
        final Scene expectedScene;
        final List<DataChunk> expected;
        try (final var source = SceneTestSources.animatedReader(input)) {
            expected = SceneTestSources.readAll(source);
            expectedScene = ((AnimatableReader) source).getScene();
        }
        try (final var source = SceneTestSources.animatedReader(input)) {
            final var writer = new BinaryWriter(source, file);
            // the scene of an earlier reading is matched by index with the one of the reading of the writer
            writer.setScene(expectedScene);
            writer.write();
        }

        try (final var reader = new BinaryReader(file)) {
            reader.setAnimationEnabled(true);
            final var chunks = SceneTestSources.readAll(reader);
            final var scene = reader.getScene();

            SceneSamples.assertSameScene(expectedScene, scene);
            SceneSamples.assertSamePoses(expectedScene, scene);
            assertEquals(expected.size(), chunks.size());
            for (var i = 0; i < chunks.size(); i++) {
                SceneTestSources.assertAnimatedChunk(expectedScene, expected.get(i), scene, chunks.get(i));
            }
        }
    }

    /**
     * Checks that chunks of a simplified scene keep their node.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void read_whenSceneWasSimplified_returnsSceneAndNodes() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("grid", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var scene = builder.build();
        final var grid = SimplifierTestData.grid(0.0f);
        grid.setNode(scene.getNode(0));
        final var file = tempDir.resolve("simplified.bin").toFile();
        final var writer = new BinaryWriter(SceneTestSources.source(scene, List.of(grid)), file);
        writer.setScene(scene);
        writer.setSimplifier(SimplifierTestData.simplifier());
        writer.write();

        try (final var reader = new BinaryReader(file)) {
            reader.setAnimationEnabled(true);
            final var chunk = reader.read().next();

            assertSame(reader.getScene().getNode(0), chunk.getNode());
            assertTrue(chunk.getIndicesData().length / 3 < SimplifierTestData.GRID_TRIANGLES);
        }
    }

    /**
     * Checks that a texture that cannot be written is removed from the material of the stored scene.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void read_whenTextureOfSceneMaterialWasRemoved_returnsMaterialWithoutIt() throws Exception {
        final var sourceScene = texturedScene();
        final var material = sourceScene.getMaterials().getFirst();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        chunk.setMaterial(material);
        final var source = SceneTestSources.source(sourceScene, List.of(chunk));
        when(source.getTextureMaterials()).thenReturn(List.of(material));
        final var file = tempDir.resolve("textureless.bin").toFile();
        final var writer = new BinaryWriter(source, file);
        writer.setScene(texturedScene());
        writer.write();

        try (final var reader = new BinaryReader(file)) {
            reader.setAnimationEnabled(true);
            final var read = reader.read().next();

            final var result = reader.getScene().getMaterials().getFirst();
            assertSame(result, read.getMaterial());
            assertNull(result.getDiffuseTextureMap());
        }
    }

    /**
     * Checks that a corrupted section of the scene makes an animated reading fail, and not a static one.
     *
     * @param name name of a node or an animation, stored in the section to be corrupted.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"operations", "parts"})
    void read_whenSceneSectionIsCorrupted_failsOnlyInAnimatedReading(final String name) throws Exception {
        final var file = writeSampleScene(false, true);
        final var bytes = Files.readAllBytes(file.toPath());
        final var text = new String(bytes, StandardCharsets.ISO_8859_1);
        final var position = text.lastIndexOf(name);
        assertTrue(position >= 0);
        bytes[position] ^= 1;
        Files.write(file.toPath(), bytes);

        try (final var reader = new BinaryReader(file)) {
            assertEquals(SceneTestSources.sampleChunks(SceneSamples.scene()).size(),
                    SceneTestSources.readAll(reader).size());

            reader.setAnimationEnabled(true);
            assertThrows(GeometryDataException.class, reader::read);
            assertNull(reader.getScene());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that chunks whose references or joints are not those of the scene are rejected.
     *
     * @param node    index of the node stored for the chunk.
     * @param skin    index of the skin stored for the chunk.
     * @param joint   joint of the chunk or of its palette.
     * @param palette true to store the joint in a palette.
     * @param limit   maximum number of vertices of the chunks read.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @CsvSource({"99,-1,0,false,100", "6,99,0,false,100", "-1,0,0,false,100", "6,0,99,false,100",
        "6,0,99,true,100", "6,0,99,false,3", "6,0,99,true,3"})
    void next_whenReferencesAreNotInScene_throwsGeometryDataException(
            final int node, final int skin, final int joint, final boolean palette, final int limit)
            throws Exception {
        final var scene = SceneSamples.scene();
        final var chunk = SceneSamples.skinnedChunk(scene, false);
        final var joints = new short[chunk.getJointIndicesData().length];
        if (palette) {
            chunk.setJointPalette(new int[]{joint});
        } else {
            Arrays.fill(joints, (short) joint);
        }
        chunk.setJointIndicesData(joints);
        // without its skin, the writer does not check the joints of the chunk
        chunk.setSkin(null);
        final var references = mock(SceneReferences.class);
        when(references.materials()).thenReturn(scene.getMaterials());
        when(references.sharedMaterial(anyInt()))
                .thenAnswer(call -> scene.getMaterials().get(call.<Integer>getArgument(0)));
        when(references.nodeOf(chunk)).thenReturn(node);
        when(references.skinOf(chunk)).thenReturn(skin);
        final var file = tempDir.resolve("references.bin").toFile();
        try (final var writer = new BinaryV3Writer(file, ByteOrder.LITTLE_ENDIAN, false)) {
            writer.setScene(scene, references);
            writer.writeChunk(chunk);
            writer.finish();
        }

        try (final var reader = new BinaryReader(file)) {
            reader.setAnimationEnabled(true);
            reader.setMaxVerticesInChunk(limit);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that files of version 2 and files without a scene give none in an animated reading.
     *
     * @param version version of the binary format.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @ValueSource(bytes = {BinaryWriter.VERSION_2, BinaryWriter.VERSION_3})
    void getScene_whenFileHasNoScene_returnsNull(final byte version) throws Exception {
        final var chunk = SceneSamples.rigidChunk(SceneSamples.scene());
        chunk.setNode(null);
        final var file = tempDir.resolve("static.bin").toFile();
        final var writer = new BinaryWriter(SceneTestSources.source(null, List.of(chunk)), file);
        writer.setVersion(version);
        writer.write();

        try (final var reader = new BinaryReader(file)) {
            reader.setAnimationEnabled(true);
            final var chunks = SceneTestSources.readAll(reader);

            assertNull(reader.getScene());
            assertEquals(1, chunks.size());
            assertNull(chunks.getFirst().getNode());
        }
    }

    /**
     * Checks that the empty constructor creates a reader that is not ready.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void constructor_whenNoArguments_createsReaderNotReady() throws Exception {
        try (final var reader = new BinaryReader()) {
            assertFalse(reader.isReady());
            assertEquals(GeometryFormat.BINARY3, reader.getGeometryFormat());
            assertFalse(reader.isLocked());
            assertNull(reader.getListener());
            assertThrows(IOException.class, reader::isValidFile);
            assertThrows(NotReadyException.class, reader::read);
        }
    }

    /**
     * Checks that the constructor with a file creates a ready reader.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void constructor_whenFile_createsReaderReady() throws Exception {
        final var outputFile = convertRandomBigToBin();

        try (final var reader = new BinaryReader(outputFile)) {
            assertTrue(reader.isReady());
            assertEquals(GeometryFormat.BINARY2, reader.getGeometryFormat());
            assertFalse(reader.isLocked());
            assertNull(reader.getListener());
        }
    }

    /**
     * Checks that the constructor with a file that does not exist fails.
     */
    @Test
    void constructor_whenFileDoesNotExist_throwsIOException() {
        final var badFile = new File("./non-existing");
        assertFalse(badFile.exists());

        assertThrows(IOException.class, () -> new BinaryReader(badFile));
    }

    /**
     * Checks that the constructor with a listener creates a reader that is not ready.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void constructor_whenListener_createsReaderNotReadyWithListener() throws Exception {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new BinaryReader(listener)) {
            assertFalse(reader.isReady());
            assertEquals(GeometryFormat.BINARY3, reader.getGeometryFormat());
            assertFalse(reader.isLocked());
            assertEquals(listener, reader.getListener());
            assertThrows(IOException.class, reader::isValidFile);
            assertThrows(NotReadyException.class, reader::read);
        }
    }

    /**
     * Checks that the constructor with a file and a listener creates a ready reader.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void constructor_whenFileAndListener_createsReaderReadyWithListener() throws Exception {
        final var outputFile = convertRandomBigToBin();
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new BinaryReader(outputFile, listener)) {
            assertTrue(reader.isReady());
            assertEquals(GeometryFormat.BINARY2, reader.getGeometryFormat());
            assertFalse(reader.isLocked());
            assertEquals(listener, reader.getListener());
        }
    }

    /**
     * Checks that the constructor with a file that does not exist and a listener fails.
     */
    @Test
    void constructor_whenFileDoesNotExistAndListener_throwsIOException() {
        final var badFile = new File("./non-existing");
        final var listener = mock(GeometryReaderListener.class);
        assertFalse(badFile.exists());

        assertThrows(IOException.class, () -> new BinaryReader(badFile, listener));
    }

    /**
     * Checks that setting a file makes the reader ready.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setFile_whenFileProvided_readerHasFileAndIsReady() throws Exception {
        final var outputFile = convertRandomBigToBin();

        try (final var reader = new BinaryReader()) {
            assertFalse(reader.hasFile());
            assertFalse(reader.isReady());

            reader.setFile(outputFile);

            assertTrue(reader.hasFile());
            assertTrue(reader.isReady());
        }
    }

    /**
     * Checks that a listener can be set and retrieved.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setListener_whenListenerProvided_getListenerReturnsListener() throws Exception {
        try (final var reader = new BinaryReader()) {
            assertNull(reader.getListener());

            final var listener = mock(GeometryReaderListener.class);
            reader.setListener(listener);

            assertEquals(listener, reader.getListener());
        }
    }

    /**
     * Checks that a file generated by the binary mesh writer is valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenFileIsGeneratedBinary_returnsTrue() throws Exception {
        final var outputFile = convertRandomBigToBin();

        try (final var reader = new BinaryReader(outputFile)) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that reading notifies the listener while the reader is locked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenListenerSet_notifiesListenerOnceWhileLocked() throws Exception {
        final var outputFile = convertRandomBigToBin();
        final var listener = createObservingListener();

        try (final var reader = new BinaryReader(outputFile)) {
            reader.setListener(listener);
            final var it = reader.read();
            while (it.hasNext()) {
                it.next();
            }
        }

        verify(listener).onReadStart(any());
        verify(listener).onReadEnd(any());
        assertTrue(isEndValid());
        assertTrue(isLockedValid());
        assertTrue(isStartValid());
    }

    /**
     * Checks that a binary file generated from a PLY file contains the same chunks as the PLY file.
     *
     * @param inputFile name of the PLY file.
     * @param binFile   name of the generated binary file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{index} => inputFile={0}, binFile={1}")
    @CsvSource({RANDOM_BIG_PLY + "," + RANDOM_BIG_BIN,
            "ply/pilarBigEndian.ply,pilarBigEndian.bin",
            "ply/booksBinary.ply,booksBinary.bin"})
    void next_whenConvertedFromPly_returnsSameChunksAsPlyReader(final String inputFile, final String binFile)
            throws Exception {
        final var filePly = TestFiles.get(inputFile);
        final var fileBin = tempDir.resolve(binFile).toFile();
        convertToBin(filePly, fileBin, GeometryFormat.PLY);
        final var listener = createObservingListener();

        try (final var readerBin = new BinaryReader(fileBin);
             final var readerPly = new PLYReader(filePly)) {
            readerBin.setListener(listener);

            final var binIt = readerBin.read();
            final var plyIt = readerPly.read();

            while (binIt.hasNext() && plyIt.hasNext()) {
                checkChunkEqualness(binIt.next(), plyIt.next());
            }

            assertTrue(isEndValid());
            assertTrue(isLockedValid());
            assertTrue(isProgressValid());
            assertTrue(isStartValid());
            assertFalse(binIt.hasNext(), "Wrong number of chunks for binary reader");
            assertFalse(plyIt.hasNext(), "Wrong number of chunks for ply reader");
        }
    }

    /**
     * Checks that a binary file generated from an OBJ file with normals contains the same chunks as the OBJ file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenConvertedFromObjWithNormals_returnsSameChunksAsObjReader() throws Exception {
        final var fileObj = TestFiles.get("obj/pitcher.obj");
        final var fileBin = tempDir.resolve("pitcherObj.bin").toFile();
        convertToBin(fileObj, fileBin, GeometryFormat.OBJ);
        final var listener = createObservingListener();

        try (final var readerBin = new BinaryReader(fileBin);
             final var readerObj = new OBJReader(fileObj)) {
            readerBin.setListener(listener);
            readerObj.setListener(createObjListener());

            final var binIt = readerBin.read();
            final var objIt = readerObj.read();

            while (binIt.hasNext() && objIt.hasNext()) {
                checkChunkEqualness(binIt.next(), objIt.next());
            }

            assertTrue(isEndValid());
            assertTrue(isLockedValid());
            assertTrue(isProgressValid());
            assertTrue(isStartValid());
            assertFalse(binIt.hasNext(), "Wrong number of chunks for binary reader");
            assertFalse(objIt.hasNext(), "Wrong number of chunks for obj reader");
        }
    }

    /**
     * Checks that a binary file generated from an OBJ file with textures contains the same chunks and textures as the
     * chunks that were written when converting the OBJ file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenConvertedFromObjWithTextures_returnsSameChunksAndTextures() throws Exception {
        // obj reader might return different results after consecutive executions in this file, mostly because of the
        // triangulation algorithm, for that reason the original chunks read when doing the conversion to binary are
        // stored
        final var savedChunks = new ArrayList<DataChunk>();
        final var fileObj = TestFiles.get("obj/potro.obj");
        final var fileBin = tempDir.resolve("potroObj.bin").toFile();
        convertToBin(fileObj, fileBin, GeometryFormat.OBJ, savedChunks);
        final var listener = createObservingListener();
        stubTextureStorage(listener);
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(File.class), anyInt(),
                anyInt(), anyInt());

        try (final var readerBin = new BinaryReader(fileBin);
             final var readerObj = new OBJReader(fileObj)) {
            readerBin.setListener(listener);
            readerObj.setListener(createObjListener());

            final var binIt = readerBin.read();
            final var objIt = readerObj.read();

            var counter = 0;
            while (binIt.hasNext() && objIt.hasNext()) {
                final var binChunk = binIt.next();
                objIt.next();
                checkChunkEqualness(binChunk, savedChunks.get(counter));
                counter++;
            }

            assertTrue(isEndValid());
            assertTrue(isLockedValid());
            assertTrue(isProgressValid());
            assertTrue(isStartValid());
            assertFalse(binIt.hasNext(), "Wrong number of chunks for binary reader");
            assertFalse(objIt.hasNext(), "Wrong number of chunks for obj reader");
        }

        // compare texture files between the original obj file and the converted binary file
        assertFalse(binTextures.isEmpty());
        assertEquals(objTextures.keySet(), binTextures.keySet());
        for (final var key : binTextures.keySet()) {
            assertEquals(-1L, Files.mismatch(objTextures.get(key).toPath(), binTextures.get(key).toPath()));
        }
    }

    /**
     * Checks that a chunk containing every kind of data is read correctly.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkContainsAllData_returnsAllData() throws Exception {
        final var f = writeFile(fullPayload(false));

        final var listener = createObservingListener();

        try (var reader = new BinaryReader(f)) {
            reader.setListener(listener);
            final var it = reader.read();
            assertTrue(it.hasNext());
            final var chunk = it.next();
            assertFalse(it.hasNext());
            assertThrows(NotAvailableException.class, it::next);

            assertNull(chunk.getMaterial());
            assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f}, chunk.getVerticesCoordinatesData());
            assertArrayEquals(new short[]{255, 128, 0}, chunk.getColorData());
            assertEquals(COLOR_COMPONENTS, chunk.getColorComponents());
            assertArrayEquals(new int[]{1, 258}, chunk.getIndicesData());
            assertArrayEquals(new float[]{0.5f, 0.25f}, chunk.getTextureCoordinatesData());
            assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f}, chunk.getNormalsData());
            assertEquals(BBOX_MIN_X, chunk.getMinX());
            assertEquals(BBOX_MIN_Y, chunk.getMinY());
            assertEquals(BBOX_MIN_Z, chunk.getMinZ());
            assertEquals(BBOX_MAX_X, chunk.getMaxX());
            assertEquals(BBOX_MAX_Y, chunk.getMaxY());
            assertEquals(BBOX_MAX_Z, chunk.getMaxZ());
            assertTrue(isEndValid());
            assertTrue(isStartValid());
            assertTrue(isProgressValid());
            assertTrue(isLockedValid());
        }
    }

    /**
     * Checks that a chunk containing a material with every property is read correctly.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkContainsFullMaterial_returnsMaterial() throws Exception {
        final var f = writeFile(fullPayload(true));

        try (var reader = new BinaryReader(f)) {
            final var chunk = reader.read().next();
            final var material = chunk.getMaterial();
            assertNotNull(material);
            assertEquals(MATERIAL_ID, material.getId());
            assertEquals(AMBIENT_RED, material.getAmbientRedColor());
            assertEquals(AMBIENT_GREEN, material.getAmbientGreenColor());
            assertEquals(AMBIENT_BLUE, material.getAmbientBlueColor());
            assertEquals(DIFFUSE_RED, material.getDiffuseRedColor());
            assertEquals(DIFFUSE_GREEN, material.getDiffuseGreenColor());
            assertEquals(DIFFUSE_BLUE, material.getDiffuseBlueColor());
            assertEquals(SPECULAR_RED, material.getSpecularRedColor());
            assertEquals(SPECULAR_GREEN, material.getSpecularGreenColor());
            assertEquals(SPECULAR_BLUE, material.getSpecularBlueColor());
            assertEquals(SPECULAR_COEFFICIENT, material.getSpecularCoefficient());
            assertEquals(AMBIENT_MAP_ID, material.getAmbientTextureMap().getId());
            assertEquals(DIFFUSE_MAP_ID, material.getDiffuseTextureMap().getId());
            assertEquals(SPECULAR_MAP_ID, material.getSpecularTextureMap().getId());
            assertEquals(ALPHA_MAP_ID, material.getAlphaTextureMap().getId());
            assertEquals(BUMP_MAP_ID, material.getBumpTextureMap().getId());
            assertEquals(BUMP_MAP_WIDTH, material.getBumpTextureMap().getWidth());
            assertEquals(BUMP_MAP_HEIGHT, material.getBumpTextureMap().getHeight());
            assertEquals(TRANSPARENCY, material.getTransparency());
            assertEquals(Illumination.HIGHLIGHT_ON, material.getIllumination());
            assertEquals(BBOX_MAX_X, chunk.getMaxX());
        }
    }

    /**
     * Checks that a material with no optional properties is read.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMaterialHasNoOptionalData_returnsMaterialWithOnlyId() throws Exception {
        final var f = writeFile(bytes(true, EMPTY_MATERIAL_ID, false, false, false, false, false, false, false, false,
                false, false, false, 0, 0, 0, 0, 0, bbox()));

        try (var reader = new BinaryReader(f)) {
            final var chunk = reader.read().next();
            assertEquals(EMPTY_MATERIAL_ID, chunk.getMaterial().getId());
            assertNull(chunk.getVerticesCoordinatesData());
            assertNull(chunk.getColorData());
            assertNull(chunk.getIndicesData());
            assertNull(chunk.getTextureCoordinatesData());
            assertNull(chunk.getNormalsData());
        }
    }

    /**
     * Checks that several chunks are returned sequentially.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenSeveralChunks_returnsEachChunk() throws Exception {
        final var onlyBox = bytes(false, 0, 0, 0, 0, 0, bbox());
        final var f = writeFile(onlyBox, fullPayload(false), onlyBox);

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            var count = 0;
            while (it.hasNext()) {
                it.next();
                count++;
            }
            assertEquals(CHUNK_COUNT, count);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a file with an unsupported version is not valid and cannot be read.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenVersionIsNotSupported_throwsGeometryDataException() throws Exception {
        final var f = tempDir.resolve("version.bin").toFile();
        Files.write(f.toPath(), bytes((byte) 1, false));

        try (var reader = new BinaryReader(f)) {
            assertFalse(reader.isValidFile());
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a file without chunks has nothing to iterate.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void hasNext_whenNoChunks_returnsFalse() throws Exception {
        final var f = tempDir.resolve("nochunks.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false));

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            assertFalse(it.hasNext());
            assertThrows(NotAvailableException.class, it::next);
        }
    }

    /**
     * Checks that textures are skipped when the listener is not a binary listener.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenTextureAndNoListener_skipsTexture() throws Exception {
        final var f = writeFileWithTexture(new byte[]{1, 2, 3, 4, 5}, bytes(false, 0, 0, 0, 0, 0, bbox()));

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            assertTrue(it.hasNext());
            assertEquals(BBOX_MAX_X, it.next().getMaxX());
        }
    }

    /**
     * Checks that textures are stored in the file provided by the listener.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenTextureAndListenerProvidesFile_storesTextureData() throws Exception {
        final var data = new byte[BUFFER_SIZE * 2 + 17];
        for (var i = 0; i < data.length; i++) {
            data[i] = (byte) i;
        }
        final var f = writeFileWithTexture(data, bytes(false, 0, 0, 0, 0, 0, bbox()));
        final var listener = mock(BinaryReaderListener.class);
        stubTextureStorage(listener);
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(File.class), anyInt(), anyInt(), anyInt());

        try (var reader = new BinaryReader(f)) {
            reader.setListener(listener);
            final var it = reader.read();
            it.next();
            final var texFile = binTextures.get(TEXTURE_ID);
            assertNotNull(texFile);
            assertArrayEquals(data, Files.readAllBytes(texFile.toPath()));
        }
    }

    /**
     * Checks that texture data is skipped when the listener does not provide a file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenTextureAndListenerProvidesNoFile_skipsTexture() throws Exception {
        final var f = writeFileWithTexture(new byte[]{1, 2, 3}, bytes(false, 0, 0, 0, 0, 0, bbox()));
        final var listener = mock(BinaryReaderListener.class);

        try (var reader = new BinaryReader(f)) {
            reader.setListener(listener);
            final var it = reader.read();
            assertEquals(BBOX_MAX_X, it.next().getMaxX());
            assertTrue(binTextures.isEmpty());
            verify(listener).onTextureReceived(any(), eq(TEXTURE_ID), anyInt(), anyInt());
            verify(listener, never()).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
        }
    }

    /**
     * Checks that an invalid texture reported by the listener makes reading fail.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenTextureIsRejectedByListener_throwsGeometryDataException() throws Exception {
        final var f = writeFileWithTexture(new byte[]{1, 2, 3}, bytes(false, 0, 0, 0, 0, 0, bbox()));
        final var listener = mock(BinaryReaderListener.class);
        stubTextureStorage(listener);

        try (var reader = new BinaryReader(f)) {
            reader.setListener(listener);
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that a texture longer than the file makes reading fail.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenTextureLengthExceedsFile_throwsGeometryDataException() throws Exception {
        final var f = tempDir.resolve("textrunc.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID, TEXTURE_SIZE, TEXTURE_SIZE,
                HUGE_TEXTURE_LENGTH, new byte[]{1, 2}));

        try (var reader = new BinaryReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that a negative chunk size is detected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkSizeIsNegative_throwsGeometryDataException() throws Exception {
        final var f = tempDir.resolve("negchunk.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, NEGATIVE_CHUNK_SIZE, new byte[FILLER_LENGTH]));

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            assertThrows(GeometryDataException.class, it::next);
        }
    }

    /**
     * Checks that a chunk size beyond the end of file is detected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkSizeExceedsFile_throwsGeometryDataException() throws Exception {
        final var f = tempDir.resolve("bigchunk.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, HUGE_CHUNK_SIZE, new byte[FILLER_LENGTH]));

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            assertThrows(GeometryDataException.class, it::next);
        }
    }

    /**
     * Checks that corrupted chunk contents are reported as geometry data exceptions.
     *
     * @param payload corrupted chunk payload.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("corruptedPayloads")
    void next_whenChunkContentIsCorrupted_throwsGeometryDataException(final byte[] payload) throws Exception {
        final var f = writeFile(payload);

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            assertThrows(GeometryDataException.class, it::next);
        }
    }

    /**
     * Checks that texture lengths that are negative or overflow when added to the position are rejected.
     *
     * @param length crafted texture length.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(longs = {Long.MAX_VALUE, Long.MAX_VALUE - 1, Long.MIN_VALUE, -1L, Integer.MAX_VALUE})
    void read_whenTextureLengthIsHostile_throwsGeometryDataException(final long length) throws Exception {
        final var f = tempDir.resolve("hostiletex" + length + ".bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID, TEXTURE_SIZE, TEXTURE_SIZE,
                length, new byte[]{1, 2}));

        try (var reader = new BinaryReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that chunk sizes near the integer limit are rejected without allocating memory.
     *
     * @param size crafted chunk size.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {Integer.MAX_VALUE, Integer.MAX_VALUE - 1, Integer.MAX_VALUE - 3, Integer.MIN_VALUE})
    void next_whenChunkSizeIsNearIntegerLimit_throwsGeometryDataException(final int size) throws Exception {
        final var f = tempDir.resolve("hugechunk" + size + ".bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, size, new byte[FILLER_LENGTH]));

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            assertThrows(GeometryDataException.class, it::next);
        }
    }

    /**
     * Checks that data sizes near the integer limit declared inside a chunk are rejected without allocating memory.
     *
     * @param payload crafted chunk payload.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("hostileSizePayloads")
    void next_whenDataSizeIsNearIntegerLimit_throwsGeometryDataException(final byte[] payload) throws Exception {
        final var f = writeFile(payload);

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            assertThrows(GeometryDataException.class, it::next);
        }
    }

    /**
     * Checks that a chunk is rejected when reading it from a file with no body after the size.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkDeclaresDataButFileEnds_throwsGeometryDataException() throws Exception {
        final var f = tempDir.resolve("endsearly.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, 0));

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            assertThrows(GeometryDataException.class, it::next);
        }
    }

    /**
     * Checks that files truncated while reading textures are reported as geometry data exceptions.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenFileEndsInsideTextureHeader_throwsGeometryDataException() throws Exception {
        final var f = tempDir.resolve("textheader.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID));

        try (var reader = new BinaryReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
        }

        final var f2 = tempDir.resolve("notextflag.bin").toFile();
        Files.write(f2.toPath(), bytes(SUPPORTED_VERSION));

        try (var reader = new BinaryReader(f2)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that the reader is unlocked when a texture declares more bytes
     * than the file contains, so that it can be reused.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenTextureLengthExceedsFile_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var f = tempDir.resolve("bigtexture.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID, TEXTURE_SIZE, TEXTURE_SIZE,
                HUGE_TEXTURE_LENGTH, new byte[TEXTURE_SIZE]));

        try (var reader = new BinaryReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());

            // reader can be reused after the failure
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that the reader is unlocked when a chunk cannot be read while
     * iterating, so that it can be reused.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkIsCorrupted_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var f = tempDir.resolve("corruptedchunk.bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, false, 0));

        try (var reader = new BinaryReader(f)) {
            final var it = reader.read();
            assertTrue(reader.isLocked());
            assertThrows(GeometryDataException.class, it::next);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a reader without file reports the format that the writer produces by default.
     */
    @Test
    void getGeometryFormat_whenNoFile_returnsBinary3() {
        try (final var reader = new BinaryReader()) {
            assertEquals(GeometryFormat.BINARY3, reader.getGeometryFormat());
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Checks that the format of a version 3 file is detected when the file is set.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void getGeometryFormat_whenFilesAreSet_returnsFormatOfEachFile() throws Exception {
        final var v3 = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.triangle()));
        final var v2 = tempDir.resolve("v2.bin").toFile();
        Files.write(v2.toPath(), bytes(SUPPORTED_VERSION, false));
        final var unknown = tempDir.resolve("unknown.bin").toFile();
        Files.write(unknown.toPath(), new byte[]{1, 2, 3});
        final var empty = tempDir.resolve("empty.bin").toFile();
        Files.write(empty.toPath(), new byte[0]);

        try (final var reader = new BinaryReader(v3)) {
            assertEquals(GeometryFormat.BINARY3, reader.getGeometryFormat());
            reader.setFile(v2);
            assertEquals(GeometryFormat.BINARY2, reader.getGeometryFormat());
            reader.setFile(v3);
            assertEquals(GeometryFormat.BINARY3, reader.getGeometryFormat());
            reader.setFile(unknown);
            assertEquals(GeometryFormat.BINARY2, reader.getGeometryFormat());
            reader.setFile(empty);
            assertEquals(GeometryFormat.BINARY2, reader.getGeometryFormat());
        }
    }

    /**
     * Checks that the constructors with a file detect version 3 files.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void getGeometryFormat_whenConstructedWithV3File_returnsBinary3() throws Exception {
        final var v3 = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.triangle()));
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new BinaryReader(v3, listener)) {
            assertEquals(GeometryFormat.BINARY3, reader.getGeometryFormat());
            assertTrue(reader.isReady());
        }
    }

    /**
     * Checks that a file in either byte order is read with all its arrays and bounding box.
     *
     * @param bigEndian true to write the file in big-endian order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void next_whenV3FileInEitherByteOrder_returnsStoredData(final boolean bigEndian) throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        final var order = bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        final var f = writeV3(new BinaryV3TestFileBuilder().byteOrder(order).addChunk(mesh.toChunk()));

        final var chunks = readChunks(f);

        assertEquals(1, chunks.size());
        assertMeshEquals(mesh, chunks.getFirst());
        assertFalse(chunks.getFirst().isMaterialAvailable());
    }

    /**
     * Checks that a chunk of lines with a name, second texture coordinates, float colours, a transform and extra
     * attributes is read with all of them, in either byte order.
     *
     * @param bigEndian true to write the file in big-endian order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void next_whenV3ChunkHasNewFields_returnsThem(final boolean bigEndian) throws Exception {
        final var order = bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        final var f = writeV3(new BinaryV3TestFileBuilder().byteOrder(order).addChunk(newFieldsChunk()));

        final var chunks = readChunks(f);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(PrimitiveType.LINES, chunk.getPrimitiveType());
        assertTrue(chunk.isPrimitiveTypeAvailable());
        assertEquals(NEW_NAME, chunk.getName());
        assertArrayEquals(NEW_POSITIONS, chunk.getVerticesCoordinatesData());
        assertArrayEquals(NEW_LINE_INDICES, chunk.getIndicesData());
        assertArrayEquals(NEW_SECOND_UVS, chunk.getSecondTextureCoordinatesData());
        assertArrayEquals(NEW_FLOAT_COLORS, chunk.getFloatColorData());
        assertEquals(MESH_COLOR_COMPONENTS, chunk.getColorComponents());
        assertEquals(NEW_COLORS.length, chunk.getColorData().length);
        for (var i = 0; i < NEW_COLORS.length; i++) {
            assertEquals(NEW_COLORS[i], chunk.getColorData()[i]);
        }
        assertEquals(2, chunk.getVertexAttributes().size());
        assertEquals(CONFIDENCE_NAME, chunk.getVertexAttributes().get(0).getName());
        assertEquals(1, chunk.getVertexAttributes().get(0).getComponents());
        assertArrayEquals(NEW_CONFIDENCE_VALUES, chunk.getVertexAttribute(CONFIDENCE_NAME).getValues());
        assertEquals(UV, chunk.getVertexAttribute(MOTION_NAME).getComponents());
        assertArrayEquals(NEW_MOTION_VALUES, chunk.getVertexAttribute(MOTION_NAME).getValues());
        assertTransformEquals(NEW_TRANSFORM, chunk.getTransform());
    }

    /**
     * Checks that a chunk of points that has a name and a transform, and no more new fields, is read with them.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3ChunkHasOnlyNameAndTransform_returnsThemAndNoOtherField() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.pointCloud(NEW_POSITIONS).name(NEW_NAME)
                .transform(NEW_TRANSFORM)));

        final var chunk = readChunks(f).getFirst();

        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertEquals(NEW_NAME, chunk.getName());
        assertTransformEquals(NEW_TRANSFORM, chunk.getTransform());
        assertFalse(chunk.isSecondTextureCoordinatesDataAvailable());
        assertFalse(chunk.isFloatColorDataAvailable());
        assertFalse(chunk.areVertexAttributesAvailable());
    }

    /**
     * Checks that a chunk without new fields is read without them, and that descriptors larger than needed and
     * semantics above the known ones are skipped.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3ChunkHasNoNewFieldsAndUnknownSemantic_returnsChunkWithoutThem() throws Exception {
        final var unknown = new BinaryV3TestFileBuilder.Attribute(BinaryV3TestFileBuilder.SEMANTIC_EXTRA + 1,
                TYPE_F32, 1, NEW_VERTEX_COUNT, new byte[NEW_VERTEX_COUNT * Float.BYTES]);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.pointCloud(NEW_POSITIONS)
                .addAttribute(unknown).descriptorExtra(UV)));

        final var chunk = readChunks(f).getFirst();

        assertArrayEquals(NEW_POSITIONS, chunk.getVerticesCoordinatesData());
        assertFalse(chunk.isNameAvailable());
        assertFalse(chunk.isTransformAvailable());
        assertFalse(chunk.areVertexAttributesAvailable());
    }

    /**
     * Checks that the chunk used to corrupt the new fields is valid before being corrupted.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3NewFieldsAreNotCorrupted_returnsThem() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(corruptibleNewFieldsChunk()));

        final var chunk = readChunks(f).getFirst();

        assertEquals(NEW_NAME, chunk.getName());
        assertEquals(2, chunk.getVertexAttributes().size());
    }

    /**
     * Checks that new fields that are not valid are rejected with a {@link GeometryDataException}, and that the reader
     * is not left locked.
     *
     * @param name    description of the case.
     * @param builder builder of the corrupted file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("corruptedNewFields")
    void read_whenNewFieldsAreCorrupted_throwsGeometryDataExceptionAndUnlocks(
            final String name, final Supplier<BinaryV3TestFileBuilder> builder) throws Exception {
        final var f = writeV3(builder.get());

        assertFails(f);
    }

    /**
     * Checks that a chunk of points, lines or triangles with every new array is split keeping the type, the name and
     * the transform in every piece, and the values of the arrays of the vertices of the piece.
     *
     * @param order byte order of the file.
     * @param type  type of the primitives of the chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("newFieldsSplitConfigurations")
    void next_whenV3ChunkHasNewFieldsAndMoreVerticesThanLimit_splitsKeepingThem(
            final ByteOrder order, final PrimitiveType type) throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().byteOrder(order).addChunk(splitChunk(type)));

        final var chunks = readChunks(f, SMALL_LIMIT);

        assertTrue(chunks.size() > 1);
        var vertices = 0;
        var indices = 0;
        for (final var chunk : chunks) {
            assertEquals(type, chunk.getPrimitiveType());
            assertEquals(NEW_NAME, chunk.getName());
            assertTransformEquals(NEW_TRANSFORM, chunk.getTransform());
            assertTrue(chunk.getVerticesCoordinatesData().length / XYZ <= SMALL_LIMIT);
            assertSplitArrays(chunk);
            vertices += chunk.getVerticesCoordinatesData().length / XYZ;
            indices += chunk.getIndicesData() != null ? chunk.getIndicesData().length : 0;
        }
        if (type == PrimitiveType.POINTS) {
            assertEquals(NEW_SPLIT_VERTEX_COUNT, vertices);
        } else {
            assertEquals(NEW_SPLIT_VERTEX_COUNT * type.verticesPerPrimitive(), indices);
        }
    }

    /**
     * Checks that a material with PBR factors is read with all of them, in either byte order.
     *
     * @param bigEndian true to write the file in big-endian order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void next_whenV3MaterialHasPbrFactors_returnsThem(final boolean bigEndian) throws Exception {
        final var order = bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        final var material = new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID)
                .floats(BinaryV3TestFileBuilder.TAG_BASE_COLOR, order, PBR_VALUES[0], PBR_VALUES[1], PBR_VALUES[2],
                        PBR_VALUES[3])
                .floats(BinaryV3TestFileBuilder.TAG_METALLIC, order, PBR_VALUES[4])
                .floats(BinaryV3TestFileBuilder.TAG_ROUGHNESS, order, PBR_VALUES[5])
                .floats(BinaryV3TestFileBuilder.TAG_EMISSIVE_COLOR, order, PBR_VALUES[6], PBR_VALUES[7],
                        PBR_VALUES[8])
                .ints(BinaryV3TestFileBuilder.TAG_ALPHA_MODE, order, BLEND_ALPHA_MODE)
                .floats(BinaryV3TestFileBuilder.TAG_ALPHA_CUTOFF, order, PBR_VALUES[9])
                .doubleSided(true);
        final var f = writeV3(new BinaryV3TestFileBuilder().byteOrder(order).addMaterial(material)
                .addChunk(Chunk.triangle().materialIndex(0)));

        final var result = readChunks(f).getFirst().getMaterial();

        assertEquals(PBR_VALUES[0], result.getBaseColorRed());
        assertEquals(PBR_VALUES[1], result.getBaseColorGreen());
        assertEquals(PBR_VALUES[2], result.getBaseColorBlue());
        assertEquals(PBR_VALUES[3], result.getBaseColorAlpha());
        assertEquals(PBR_VALUES[4], result.getMetallicFactor());
        assertEquals(PBR_VALUES[5], result.getRoughnessFactor());
        assertEquals(PBR_VALUES[6], result.getEmissiveColorRed());
        assertEquals(PBR_VALUES[7], result.getEmissiveColorGreen());
        assertEquals(PBR_VALUES[8], result.getEmissiveColorBlue());
        assertEquals(AlphaMode.BLEND, result.getAlphaMode());
        assertEquals(PBR_VALUES[9], result.getAlphaCutoff());
        assertTrue(result.isDoubleSided());
    }

    /**
     * Checks that every texture map with its scale, offset, wrap modes and coordinates set is read, in either byte
     * order.
     *
     * @param tag   tag of the texture property.
     * @param order byte order of the file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("textureTagsAndOrders")
    void next_whenV3TextureHasSampling_returnsIt(final int tag, final ByteOrder order) throws Exception {
        final var material = new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID)
                .texture(tag, SAMPLING_TEXTURE_ID, SAMPLING_TEXTURE_SIZE, SAMPLING_TEXTURE_SIZE, order)
                .scaleAndOffset(tag, order, SCALE_OFFSET[0], SCALE_OFFSET[1], SCALE_OFFSET[2], SCALE_OFFSET[3])
                .wrap(tag, order, TextureWrapMode.CLAMP_TO_EDGE.value(), TextureWrapMode.MIRRORED_REPEAT.value(), 1);
        final var f = writeV3(new BinaryV3TestFileBuilder().byteOrder(order).addMaterial(material)
                .addChunk(Chunk.triangle().materialIndex(0)));

        final var texture = textureOf(readChunks(f).getFirst().getMaterial(), tag);

        assertEquals(SAMPLING_TEXTURE_ID, texture.getId());
        assertEquals(SCALE_OFFSET[0], texture.getScaleU());
        assertEquals(SCALE_OFFSET[1], texture.getScaleV());
        assertEquals(SCALE_OFFSET[2], texture.getOffsetU());
        assertEquals(SCALE_OFFSET[3], texture.getOffsetV());
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, texture.getWrapModeU());
        assertEquals(TextureWrapMode.MIRRORED_REPEAT, texture.getWrapModeV());
        assertEquals(1, texture.getTextureCoordinatesSet());
    }

    /**
     * Checks that a texture without sampling properties keeps the default sampling.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3TextureHasNoSampling_returnsDefaultSampling() throws Exception {
        final var material = new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID)
                .texture(BinaryV3TestFileBuilder.TAG_NORMAL_TEXTURE, SAMPLING_TEXTURE_ID, SAMPLING_TEXTURE_SIZE,
                        SAMPLING_TEXTURE_SIZE, ByteOrder.LITTLE_ENDIAN);
        final var f = writeV3(new BinaryV3TestFileBuilder().addMaterial(material)
                .addChunk(Chunk.triangle().materialIndex(0)));

        final var texture = readChunks(f).getFirst().getMaterial().getNormalTextureMap();

        assertTrue(texture.isSamplingDefault());
    }

    /**
     * Checks that properties with an unknown tag are skipped, including the sampling of textures that do not exist.
     *
     * @param tag tag of the property.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("skippedTags")
    void next_whenV3MaterialHasUnknownProperty_skipsIt(final int tag) throws Exception {
        final var material = new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID)
                .add(new Property(tag, TYPE_U8, 1, new byte[]{1})).diffuse(DIFFUSE_RED, DIFFUSE_GREEN, DIFFUSE_BLUE);
        final var f = writeV3(new BinaryV3TestFileBuilder().addMaterial(material)
                .addChunk(Chunk.triangle().materialIndex(0)));

        final var result = readChunks(f).getFirst().getMaterial();

        assertEquals(DIFFUSE_RED, result.getDiffuseRedColor());
        assertFalse(result.isPbrAvailable());
    }

    /**
     * Checks that PBR and sampling properties that are not valid are rejected.
     *
     * @param name     description of the case.
     * @param material material that is not valid.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidPbrMaterials")
    void read_whenPbrOrSamplingIsNotValid_throwsGeometryDataExceptionAndUnlocks(
            final String name, final Supplier<BinaryV3TestFileBuilder.Material> material) throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().addMaterial(material.get())
                .addChunk(Chunk.triangle().materialIndex(0)));

        assertFails(f);
    }

    /**
     * Checks that the indices are read with each supported width, as unsigned values.
     *
     * @param indexType component type of the indices.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {TYPE_U8, TYPE_U16, TYPE_I32, TYPE_U32})
    void next_whenIndicesHaveEachWidth_returnsSameIndices(final int indexType) throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk().indexComponentType(indexType)));

        final var chunks = readChunks(f);

        assertMeshEquals(mesh, chunks.getFirst());
    }

    /**
     * Checks that 16-bit indices above 32767 are not read as negative values.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenIndicesAre16BitAndAboveSignedRange_returnsUnsignedIndices() throws Exception {
        final var mesh = randomMesh(LARGE_VERTEX_COUNT / 2, SMALL_INDEX_COUNT);
        mesh.indices[0] = LARGE_VERTEX_COUNT / 2 - 1;
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk().indexBits(Short.SIZE)));

        final var chunks = readChunks(f);

        assertMeshEquals(mesh, chunks.getFirst());
    }

    /**
     * Checks that a chunk with more than 65535 vertices is read without loss, with and without CRC32, and with a
     * stream file access.
     *
     * @param crc          true to store a CRC32 in every section.
     * @param streamReader true to read the file with a file access that is not mapped in memory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void next_whenChunkHasMoreThan65535Vertices_returnsAllData(final boolean crc, final boolean streamReader)
            throws Exception {
        final var mesh = randomMesh(LARGE_VERTEX_COUNT, LARGE_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().crc(crc).addChunk(mesh.toChunk().indexBits(Integer.SIZE)));

        final var chunks = new ArrayList<DataChunk>();
        try (final var reader = new BinaryReader()) {
            if (streamReader) {
                reader.setFileSizeLimitToKeepInMemory(0);
            }
            reader.setFile(f);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                chunks.add(iterator.next());
            }
        }

        assertEquals(1, chunks.size());
        assertMeshEquals(mesh, chunks.getFirst());
    }

    /**
     * Checks that a point cloud has no indices, and that colours keep their number of components.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenPointCloud_returnsChunkWithoutIndices() throws Exception {
        final var colors = new int[]{MAX_COLOR_VALUE, 0, 1, 2, 3, 4, 5, 6};
        final var positions = new float[]{POINT_MAX_X, POINT_MAX_Y, POINT_MAX_Z, -POINT_MAX_X, -POINT_MAX_Y,
                -POINT_MAX_Z};
        final var f = writeV3(new BinaryV3TestFileBuilder()
                .addChunk(Chunk.pointCloud(positions).colors(MESH_COLOR_COMPONENTS, colors)));

        final var chunk = readChunks(f).getFirst();

        assertArrayEquals(positions, chunk.getVerticesCoordinatesData());
        assertFalse(chunk.isIndicesDataAvailable());
        assertFalse(chunk.isNormalsDataAvailable());
        assertFalse(chunk.isTextureCoordinatesDataAvailable());
        assertEquals(MESH_COLOR_COMPONENTS, chunk.getColorComponents());
        assertEquals(colors.length, chunk.getColorData().length);
        assertEquals(MAX_COLOR_VALUE, chunk.getColorData()[0]);
        assertEquals(-POINT_MAX_X, chunk.getMinX());
        assertEquals(-POINT_MAX_Y, chunk.getMinY());
        assertEquals(-POINT_MAX_Z, chunk.getMinZ());
        assertEquals(POINT_MAX_X, chunk.getMaxX());
        assertEquals(POINT_MAX_Y, chunk.getMaxY());
        assertEquals(POINT_MAX_Z, chunk.getMaxZ());
    }

    /**
     * Checks that an empty chunk is read without arrays.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkHasNoArrays_returnsEmptyChunk() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(new Chunk()));

        final var chunk = readChunks(f).getFirst();

        assertFalse(chunk.isVerticesCoordinatesDataAvailable());
        assertFalse(chunk.isIndicesDataAvailable());
    }

    /**
     * Checks that every property of a material is read, in both byte orders.
     *
     * @param bigEndian true to write the file in big-endian order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void next_whenChunkHasMaterialWithAllProperties_returnsMaterial(final boolean bigEndian) throws Exception {
        final var order = bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        final var f = writeV3(new BinaryV3TestFileBuilder().byteOrder(order).crc(true)
                .addMaterial(fullMaterial(order)).addChunk(Chunk.triangle().materialIndex(0)));

        final var chunk = readChunks(f).getFirst();

        assertFullMaterial(chunk.getMaterial());
    }

    /**
     * Checks that chunks that refer to the same material share the instance, and that a chunk can have no material.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunksShareMaterial_returnsSameMaterialInstance() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder()
                .addMaterial(new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID).diffuse(1, 2, XYZ))
                .addMaterial(new BinaryV3TestFileBuilder.Material(SECOND_MATERIAL_ID))
                .addChunk(Chunk.triangle().materialIndex(0))
                .addChunk(Chunk.triangle().materialIndex(1))
                .addChunk(Chunk.triangle().materialIndex(0))
                .addChunk(Chunk.triangle()));

        final var chunks = readChunks(f);

        assertEquals(CHUNK_COUNT + 1, chunks.size());
        assertSame(chunks.get(0).getMaterial(), chunks.get(2).getMaterial());
        assertEquals(SHARED_MATERIAL_ID, chunks.get(0).getMaterial().getId());
        assertEquals(SECOND_MATERIAL_ID, chunks.get(1).getMaterial().getId());
        assertNotSame(chunks.get(0).getMaterial(), chunks.get(1).getMaterial());
        assertFalse(chunks.get(1).getMaterial().isDiffuseColorAvailable());
        assertNull(chunks.get(CHUNK_COUNT).getMaterial());
    }

    /**
     * Checks that textures are delivered to a binary listener with their data.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenTexturesAndBinaryListener_deliversEachTexture() throws Exception {
        final var images = new byte[SEVERAL_TEXTURES][];
        final var builder = new BinaryV3TestFileBuilder().crc(true).addChunk(Chunk.triangle());
        final var randomizer = new UniformRandomizer(new Random(SEED));
        for (var i = 0; i < SEVERAL_TEXTURES; i++) {
            images[i] = new byte[IMAGE_LENGTH + i];
            for (var j = 0; j < images[i].length; j++) {
                images[i][j] = (byte) randomizer.nextInt(0, MAX_COLOR_VALUE);
            }
            builder.addTexture(new BinaryV3TestFileBuilder.Texture(STORED_TEXTURE_ID + i, STORED_TEXTURE_WIDTH + i,
                    STORED_TEXTURE_HEIGHT + i, images[i]));
        }
        final var f = writeV3(builder);
        final var listener = mock(BinaryReaderListener.class);
        stubTextureStorage(listener);
        when(listener.onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt())).thenReturn(true);

        try (final var reader = new BinaryReader(f, listener)) {
            final var iterator = reader.read();
            assertTrue(iterator.hasNext());
            iterator.next();
            assertFalse(reader.isLocked());

            for (var i = 0; i < SEVERAL_TEXTURES; i++) {
                verify(listener).onTextureReceived(reader, STORED_TEXTURE_ID + i, STORED_TEXTURE_WIDTH + i,
                        STORED_TEXTURE_HEIGHT + i);
                verify(listener).onTextureDataAvailable(eq(reader), eq(binTextures.get(STORED_TEXTURE_ID + i)),
                        eq(STORED_TEXTURE_ID + i), eq(STORED_TEXTURE_WIDTH + i), eq(STORED_TEXTURE_HEIGHT + i));
                assertArrayEquals(images[i], Files.readAllBytes(binTextures.get(STORED_TEXTURE_ID + i).toPath()));
            }
        }
    }

    /**
     * Checks that textures are skipped when there is no listener, when it is not a binary listener, or when it does
     * not provide a file.
     *
     * @param kind kind of listener, 0 none, 1 plain listener, 2 binary listener that provides no file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void read_whenTexturesAreNotRequested_skipsTexturesAndReadsChunks(final int kind) throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk())
                .addTexture(storedTexture()));
        final GeometryReaderListener listener = switch (kind) {
            case 0 -> null;
            case 1 -> mock(GeometryReaderListener.class);
            default -> mock(BinaryReaderListener.class);
        };

        try (final var reader = new BinaryReader(f, listener)) {
            final var iterator = reader.read();
            assertMeshEquals(mesh, iterator.next());
            assertFalse(iterator.hasNext());
        }
        if (listener instanceof final BinaryReaderListener binaryListener) {
            verify(binaryListener).onTextureReceived(any(), eq(STORED_TEXTURE_ID),
                    eq(STORED_TEXTURE_WIDTH), eq(STORED_TEXTURE_HEIGHT));
        }
    }

    /**
     * Checks that a listener that rejects a texture makes the reading fail and release the lock.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenListenerRejectsTexture_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.triangle()).addTexture(storedTexture()));
        final var listener = mock(BinaryReaderListener.class);
        stubTextureStorage(listener);

        try (final var reader = new BinaryReader(f, listener)) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that unknown sections, attributes, properties, flags, bytes of the header, of the entries, of the
     * descriptors and of the texture headers are skipped.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFileHasUnknownDataAndLargerStructures_skipsThem() throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        final var unknownAttribute = new BinaryV3TestFileBuilder.Attribute(UNKNOWN_TAG, TYPE_UNKNOWN, 1, 1,
                new byte[UNKNOWN_SECTION_LENGTH]);
        final var zeroSemanticAttribute = new BinaryV3TestFileBuilder.Attribute(0, TYPE_UNKNOWN, 1, 1,
                new byte[UNKNOWN_SECTION_LENGTH]);
        final var unknownProperty = new Property(UNKNOWN_TAG, TYPE_U8, UNKNOWN_PROPERTY_LENGTH,
                new byte[UNKNOWN_PROPERTY_LENGTH]);
        final var f = writeV3(new BinaryV3TestFileBuilder().crc(true).extraFlags(UNKNOWN_FLAGS)
                .headerExtra(EXTRA_HEADER_BYTES).entryExtra(EXTRA_ENTRY_BYTES)
                .addUnknownSection(SECTION_UNKNOWN, new byte[UNKNOWN_SECTION_LENGTH])
                .addMaterial(new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID).add(unknownProperty)
                        .ambient(1, 2, XYZ))
                .addTexture(storedTexture().headerExtra(EXTRA_TEXTURE_HEADER_BYTES))
                .addChunk(mesh.toChunk().materialIndex(0).addAttribute(unknownAttribute)
                        .addAttribute(zeroSemanticAttribute)
                        .descriptorExtra(EXTRA_DESCRIPTOR_BYTES)));

        final var chunk = readChunks(f).getFirst();

        assertMeshEquals(mesh, chunk);
        assertEquals(1, chunk.getMaterial().getAmbientRedColor());
        assertEquals(XYZ, chunk.getMaterial().getAmbientBlueColor());
    }

    /**
     * Checks that a file without chunks finishes at once, notifies the end and unlocks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenFileHasNoChunks_finishesAtOnce() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder());
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new BinaryReader(f, listener)) {
            final var iterator = reader.read();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
            assertFalse(reader.isLocked());
            verify(listener).onReadStart(reader);
            verify(listener).onReadEnd(reader);
        }
    }

    /**
     * Checks the lock, the notifications and the progress while chunks are read, and that the same reader can read
     * the file again.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenCalledTwice_notifiesProgressAndReadsAgain() throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk()).addChunk(mesh.toChunk()));
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new BinaryReader(f, listener)) {
            assertTrue(reader.isValidFile());

            for (var round = 0; round < 2; round++) {
                final var iterator = reader.read();
                assertTrue(reader.isLocked());
                assertThrows(LockedException.class, reader::read);
                assertThrows(LockedException.class, reader::isValidFile);
                assertThrows(LockedException.class, () -> reader.setFile(f));
                assertMeshEquals(mesh, iterator.next());
                assertTrue(reader.isLocked());
                assertMeshEquals(mesh, iterator.next());
                assertFalse(reader.isLocked());
                assertFalse(iterator.hasNext());
            }

            verify(listener, times(2)).onReadStart(reader);
            verify(listener, times(2)).onReadEnd(reader);
            verify(listener, times(2 * (2 * ARRAYS_PER_CHUNK + 1))).onReadProgressChange(eq(reader), anyFloat());
            verify(listener, never()).onReadProgressChange(eq(reader), floatThat(progress -> progress > MAX_PROGRESS));
        }
    }

    /**
     * Checks that a corrupted chunk after valid ones fails when it is read, and releases the lock.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenSecondChunkIsCorrupted_returnsFirstAndThrowsGeometryDataExceptionAndUnlocks() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.triangle())
                .addChunk(Chunk.triangle().setField(BinaryV3TestFileBuilder.ChunkField.PRIMITIVE_TYPE,
                        INVALID_PRIMITIVE_TYPE)));

        try (final var reader = new BinaryReader(f)) {
            final var iterator = reader.read();
            assertNotNull(iterator.next());
            assertTrue(reader.isLocked());
            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that valid version 3 files are valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenV3File_returnsTrue() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().crc(true).addChunk(Chunk.triangle()));

        try (final var reader = new BinaryReader(f)) {
            assertTrue(reader.isValidFile());
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that files that are not valid are reported as such, and cannot be read.
     *
     * @param name    description of the case.
     * @param builder builder of the invalid file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidHeaders")
    void isValidFile_whenHeaderIsNotValid_returnsFalse(
            final String name, final Supplier<BinaryV3TestFileBuilder> builder) throws Exception {
        final var f = writeV3(builder.get());

        try (final var reader = new BinaryReader(f)) {
            assertFalse(reader.isValidFile());
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a file that only has the magic bytes is not valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenOnlyMagic_returnsFalse() throws Exception {
        final var f = tempDir.resolve("magic.bin").toFile();
        Files.write(f.toPath(), BinaryV3Format.magic());

        try (final var reader = new BinaryReader(f)) {
            assertFalse(reader.isValidFile());
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that an empty file is not valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenFileIsEmpty_returnsFalse() throws Exception {
        final var f = tempDir.resolve("emptyfile.bin").toFile();
        Files.write(f.toPath(), new byte[0]);

        try (final var reader = new BinaryReader(f)) {
            assertFalse(reader.isValidFile());
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that a version 2 file can be validated and then read, and read twice with the same reader.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenV2FileIsValidatedAndReadTwice_readsEachTime() throws Exception {
        final var f = convertRandomBigToBin();
        final var expected = readChunks(f);

        try (final var reader = new BinaryReader(f)) {
            assertTrue(reader.isValidFile());
            for (var round = 0; round < 2; round++) {
                final var iterator = reader.read();
                var count = 0;
                while (iterator.hasNext()) {
                    checkChunkEqualness(iterator.next(), expected.get(count));
                    count++;
                }
                assertEquals(expected.size(), count);
                assertFalse(reader.isLocked());
            }
        }
    }

    /**
     * Checks that files with damaged sections, entries, descriptors or properties are rejected with a
     * {@link GeometryDataException}, and that the reader is not left locked.
     *
     * @param name    description of the case.
     * @param builder builder of the corrupted file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("corruptedFiles")
    void read_whenFileIsCorrupted_throwsGeometryDataExceptionAndUnlocks(
            final String name, final Supplier<BinaryV3TestFileBuilder> builder) throws Exception {
        final var f = writeV3(builder.get());

        assertFails(f);
    }

    /**
     * Checks that a truncated file is rejected.
     *
     * @param length length of the truncated file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {TRUNCATED_BEFORE_HEADER, TRUNCATED_IN_SECTION})
    void read_whenFileIsTruncated_throwsGeometryDataExceptionAndUnlocks(final int length) throws Exception {
        final var f = writeV3(corruptibleBuilder().truncate(length));

        assertFails(f);
    }

    /**
     * Checks that an index that is not lower than the number of vertices is rejected, with every index width.
     *
     * @param indexType component type of the indices.
     * @param index     invalid index.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({TYPE_U8 + ",3", TYPE_U16 + ",3", TYPE_U32 + ",3", TYPE_I32 + ",-1", TYPE_U32 + ",-1"})
    void next_whenIndexIsOutOfRange_throwsGeometryDataExceptionAndUnlocks(final int indexType, final int index)
            throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.triangle().indices(0, 1, index)
                .indexComponentType(indexType)));

        assertFails(f);
    }

    /**
     * Checks that an array that ends beyond its section is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenArrayEndsBeyondSection_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var builder = new BinaryV3TestFileBuilder().addChunk(Chunk.triangle());
        builder.build();
        final var sectionSize = builder.getSectionSize(SECTION_CHUNK, 0);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.triangle()
                .setDescriptorField(0, BinaryV3TestFileBuilder.DescriptorField.OFFSET,
                        sectionSize - sectionSize % Float.BYTES)));

        assertFails(f);
    }

    /**
     * Checks that the CRC32 of each kind of section, and of the table of contents, is verified.
     *
     * @param name    description of the case.
     * @param builder builder of the file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("wrongChecksums")
    void read_whenChecksumIsWrong_throwsGeometryDataExceptionAndUnlocks(
            final String name, final Supplier<BinaryV3TestFileBuilder> builder) throws Exception {
        final var f = writeV3(builder.get());

        assertFails(f);
    }

    /**
     * Checks that a CRC32 that is wrong is ignored when the file does not have the flag.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenFileHasNoCrcFlag_ignoresChecksums() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.triangle())
                .setEntryField(0, BinaryV3TestFileBuilder.EntryField.CRC, 1)
                .setHeaderField(BinaryV3TestFileBuilder.HeaderField.TOC_CRC, 1));

        assertEquals(1, readChunks(f).size());
    }

    /**
     * Checks that known material properties with a wrong type are rejected.
     *
     * @param tag tag of the property.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("knownTags")
    void read_whenKnownPropertyHasWrongType_throwsGeometryDataExceptionAndUnlocks(final int tag) throws Exception {
        final var material = new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID)
                .add(new Property(tag, TYPE_U16, 1, new byte[Short.BYTES]));
        final var f = writeV3(new BinaryV3TestFileBuilder().addMaterial(material).addChunk(Chunk.triangle()));

        assertFails(f);
    }

    /**
     * Checks that known material properties with a wrong number of components are rejected.
     *
     * @param tag tag of the property.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("knownTags")
    void read_whenKnownPropertyHasWrongComponentCount_throwsGeometryDataExceptionAndUnlocks(final int tag)
            throws Exception {
        final int type;
        if (Arrays.stream(FLOAT_TAGS).anyMatch(floatTag -> floatTag == tag)) {
            type = TYPE_F32;
        } else if (tag == TAG_ILLUMINATION || tag == BinaryV3TestFileBuilder.TAG_ALPHA_MODE
                || tag >= FIRST_TEXTURE_TAG) {
            type = TYPE_I32;
        } else {
            type = TYPE_U8;
        }
        final var material = new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID)
                .add(new Property(tag, type, UNKNOWN_PROPERTY_LENGTH,
                        new byte[UNKNOWN_PROPERTY_LENGTH * Integer.BYTES]));
        final var f = writeV3(new BinaryV3TestFileBuilder().addMaterial(material).addChunk(Chunk.triangle()));

        assertFails(f);
    }

    /**
     * Checks that an illumination that does not exist is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenIlluminationIsNotValid_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var material = new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID)
                .illumination(INVALID_ILLUMINATION, ByteOrder.LITTLE_ENDIAN);
        final var f = writeV3(new BinaryV3TestFileBuilder().addMaterial(material).addChunk(Chunk.triangle()));

        assertFails(f);
    }

    /**
     * Checks that a version 3 chunk with more vertices than the limit is returned as several chunks that have the
     * triangles and the attributes of the stored one, in order.
     *
     * @param order byte order of the file.
     * @param bits  width in bits of the stored indices.
     * @param limit maximum number of vertices of a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("splitConfigurations")
    void next_whenV3ChunkHasMoreVerticesThanLimit_returnsSplitChunksWithSameTriangles(
            final ByteOrder order, final int bits, final int limit) throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().byteOrder(order)
                .addMaterial(fullMaterial(order))
                .addChunk(mesh.toChunk().indexBits(bits).materialIndex(0)));

        final var chunks = readChunks(f, limit);

        assertTrue(chunks.size() > 1);
        assertSplitEquals(mesh, chunks, limit);
        for (final var chunk : chunks) {
            assertSame(chunks.getFirst().getMaterial(), chunk.getMaterial());
        }
        assertFullMaterial(chunks.getFirst().getMaterial());
    }

    /**
     * Checks that a version 3 chunk is split when it is read with a file access that is not mapped in memory.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3ChunkIsSplitAndReaderIsStreamed_returnsSplitChunksWithSameTriangles() throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().crc(true).addChunk(mesh.toChunk()));

        final var chunks = new ArrayList<DataChunk>();
        try (final var reader = new BinaryReader()) {
            reader.setFileSizeLimitToKeepInMemory(0);
            reader.setFile(f);
            reader.setMaxVerticesInChunk(HALF_LIMIT);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                chunks.add(iterator.next());
            }
        }

        assertSplitEquals(mesh, chunks, HALF_LIMIT);
    }

    /**
     * Checks that a version 3 chunk with more vertices than the buffers initially hold is split.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3ChunksAreLargerThanInitialCapacity_returnsSplitChunksWithSameTriangles() throws Exception {
        final var mesh = randomMesh(LARGE_VERTEX_COUNT, LARGE_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk().indexBits(Integer.SIZE)));

        final var chunks = readChunks(f, ABOVE_INITIAL_CAPACITY_LIMIT);

        assertTrue(chunks.size() > 1);
        assertSplitEquals(mesh, chunks, ABOVE_INITIAL_CAPACITY_LIMIT);
    }

    /**
     * Checks that a version 3 chunk with only positions and indices is split.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3ChunkOnlyHasPositionsAndIndices_returnsSplitChunksWithSameTriangles() throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder()
                .addChunk(new Chunk().positions(mesh.positions).indices(mesh.indices)));

        final var chunks = readChunks(f, HALF_LIMIT);

        final var onlyPositions = new Mesh(mesh.positions, null, null, null, mesh.indices);
        assertSplitEquals(onlyPositions, chunks, HALF_LIMIT);
        for (final var chunk : chunks) {
            assertFalse(chunk.isNormalsDataAvailable());
            assertFalse(chunk.isTextureCoordinatesDataAvailable());
            assertFalse(chunk.isColorDataAvailable());
        }
    }

    /**
     * Checks that the chunks of a version 3 file are split one by one, and that chunks within the limit are returned
     * as stored.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3FileHasLargeAndSmallChunks_splitsOnlyTheLargeOnes() throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT);
        final var tail = randomMesh(TAIL_VERTEX_COUNT, TAIL_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(Chunk.triangle())
                .addChunk(mesh.toChunk()).addChunk(tail.toChunk()));

        final var chunks = readChunks(f, HALF_LIMIT);

        final var splitCount = chunks.size() - 2;
        assertTrue(splitCount > 1);
        assertEquals(Chunk.triangle().getVertexCount(), chunks.getFirst().getVerticesCoordinatesData().length / XYZ);
        assertSplitEquals(mesh, chunks.subList(1, 1 + splitCount), HALF_LIMIT);
        assertMeshEquals(tail, chunks.getLast());
    }

    /**
     * Checks that a version 3 point cloud is split in consecutive ranges of vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3PointCloudHasMoreVerticesThanLimit_returnsConsecutiveRanges() throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(new Chunk().positions(mesh.positions)
                .normals(mesh.normals).textureCoordinates(mesh.textureCoordinates)
                .colors(MESH_COLOR_COMPONENTS, mesh.colors)));

        final var chunks = readChunks(f, HALF_LIMIT - 1);

        assertPointCloudSplitEquals(mesh, chunks, HALF_LIMIT - 1);
    }

    /**
     * Checks that a version 3 chunk of points that has indices is split taking each index.
     *
     * @param limit maximum number of vertices of a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, BELOW_TRIANGLE_LIMIT})
    void next_whenV3PointsHaveIndicesAndMoreVerticesThanLimit_splitsEachIndex(final int limit) throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder()
                .addChunk(mesh.toChunk().primitiveType(BinaryV3TestFileBuilder.PRIMITIVE_POINTS)));

        final var chunks = readChunks(f, limit);

        assertSplitEquals(mesh, chunks, limit);
    }

    /**
     * Checks that a version 3 chunk that has an empty list of indices is split as a point cloud.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3ChunkHasEmptyIndices_splitsAsPointCloud() throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, 0);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk()));

        final var chunks = readChunks(f, TRIANGLE_LIMIT);

        assertPointCloudSplitEquals(mesh, chunks, TRIANGLE_LIMIT);
    }

    /**
     * Checks that a version 3 chunk of triangles is not split when the limit cannot hold a triangle, and that the
     * reader is unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3LimitIsBelowThreeAndChunkHasTriangles_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk()));

        assertFails(f, BELOW_TRIANGLE_LIMIT);
    }

    /**
     * Checks that a version 3 chunk that is split and whose indices are not a multiple of three is not valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3IndicesAreNotMultipleOfThree_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT + 1);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk()));

        assertFails(f, SMALL_LIMIT);
    }

    /**
     * Checks that a version 3 chunk that is split and has an index out of range is not valid.
     *
     * @param index   index that is not valid.
     * @param bits    width in bits of the stored indices.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"12,16", "12,32", "-1,32"})
    void next_whenV3IndexIsOutOfRange_throwsGeometryDataExceptionAndUnlocks(final int index, final int bits)
            throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        mesh.indices[SMALL_INDEX_COUNT - 1] = index;
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk().indexBits(bits)));

        assertFails(f, SMALL_LIMIT);
    }

    /**
     * Checks that chunks are returned as stored by default, and when the limit is not exceeded.
     *
     * @param limit limit of vertices of a chunk, or zero to keep the default.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, SPLIT_VERTEX_COUNT, Integer.MAX_VALUE})
    void next_whenV3ChunkIsWithinTheLimit_returnsChunkAsStored(final int limit) throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT);
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk()));

        final var chunks = limit == 0 ? readChunks(f) : readChunks(f, limit);

        assertEquals(1, chunks.size());
        assertMeshEquals(mesh, chunks.getFirst());
    }

    /**
     * Checks that a version 2 chunk with more vertices than the limit is returned as several chunks that have the
     * triangles and the attributes of the stored one, in order, and that the next chunks are read afterwards.
     *
     * @param limit maximum number of vertices of a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {TRIANGLE_LIMIT, SMALL_LIMIT, HALF_LIMIT})
    void next_whenV2ChunkHasMoreVerticesThanLimit_returnsSplitChunksWithSameTriangles(final int limit)
            throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT);
        final var tail = randomMesh(TAIL_VERTEX_COUNT, TAIL_INDEX_COUNT);
        final var f = writeFile(v2Payload(mesh, true), v2Payload(tail, false));

        final var chunks = readChunks(f, limit);

        final var splitCount = chunks.size() - 1;
        assertTrue(splitCount > 1);
        assertSplitEquals(mesh, chunks.subList(0, splitCount), limit);
        for (var i = 0; i < splitCount; i++) {
            assertEquals(MATERIAL_ID, chunks.get(i).getMaterial().getId());
        }
        assertMeshEquals(tail, chunks.getLast());
        assertNull(chunks.getLast().getMaterial());
    }

    /**
     * Checks that a version 2 chunk is split when it only has positions and indices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV2ChunkOnlyHasPositionsAndIndices_returnsSplitChunksWithSameTriangles() throws Exception {
        final var mesh = new Mesh(randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT).positions, null, null, null,
                randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT).indices);
        final var f = writeFile(v2Payload(mesh, false));

        final var chunks = readChunks(f, HALF_LIMIT);

        assertSplitEquals(mesh, chunks, HALF_LIMIT);
    }

    /**
     * Checks that a version 2 point cloud is split in consecutive ranges of vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV2PointCloudHasMoreVerticesThanLimit_returnsConsecutiveRanges() throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, 0);
        final var f = writeFile(v2Payload(mesh, false));

        final var chunks = readChunks(f, HALF_LIMIT - 1);

        assertPointCloudSplitEquals(mesh, chunks, HALF_LIMIT - 1);
    }

    /**
     * Checks that a version 2 chunk of triangles is not split when the limit cannot hold a triangle, and that the
     * reader is unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV2LimitIsBelowThreeAndChunkHasTriangles_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        final var f = writeFile(v2Payload(mesh, false));

        assertFails(f, BELOW_TRIANGLE_LIMIT);
    }

    /**
     * Checks that a version 2 chunk that is split and has an index out of range is not valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV2IndexIsOutOfRange_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var mesh = randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT);
        mesh.indices[0] = SMALL_VERTEX_COUNT;
        final var f = writeFile(v2Payload(mesh, false));

        assertFails(f, SMALL_LIMIT);
    }

    /**
     * Checks that version 2 chunks are returned as stored by default, and when the limit is not exceeded.
     *
     * @param limit limit of vertices of a chunk, or zero to keep the default.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, SPLIT_VERTEX_COUNT})
    void next_whenV2ChunkIsWithinTheLimit_returnsChunkAsStored(final int limit) throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT);
        final var f = writeFile(v2Payload(mesh, false));

        final var chunks = limit == 0 ? readChunks(f) : readChunks(f, limit);

        assertEquals(1, chunks.size());
        assertMeshEquals(mesh, chunks.getFirst());
    }

    /**
     * Checks that a version 2 chunk that is split and is corrupted is not valid, and that the reader is unlocked.
     *
     * @param payload corrupted chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("corruptedSplitPayloads")
    void next_whenV2ChunkToSplitIsCorrupted_throwsGeometryDataExceptionAndUnlocks(final byte[] payload)
            throws Exception {
        final var f = writeFile(payload);

        assertFails(f, CORRUPTED_LIMIT);
    }

    /**
     * Checks that progress is notified while chunks are split, and that the end of the reading is notified once.
     *
     * @param v2 true to read a file of version 2, false to read one of version 3.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void next_whenChunkIsSplitAndHasListener_notifiesProgressAndEnd(final boolean v2) throws Exception {
        final var mesh = randomMesh(SPLIT_VERTEX_COUNT, SPLIT_INDEX_COUNT);
        final var f = v2 ? writeFile(v2Payload(mesh, false))
                : writeV3(new BinaryV3TestFileBuilder().addChunk(mesh.toChunk()));
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new BinaryReader(f, listener)) {
            reader.setMaxVerticesInChunk(HALF_LIMIT);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                iterator.next();
            }

            final var progresses = ArgumentCaptor.forClass(Float.class);
            verify(listener, atLeastOnce()).onReadProgressChange(eq(reader), progresses.capture());
            assertProgressIncreasesToEnd(progresses.getAllValues());
            verify(listener, times(1)).onReadEnd(reader);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that progress never goes back when a version 3 chunk is returned as stored, although its arrays are not
     * read in the order they are stored.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3ChunkIsReturnedAsStored_notifiesIncreasingProgress() throws Exception {
        final var f = writeV3(new BinaryV3TestFileBuilder().addChunk(fullChunk()).addChunk(fullChunk()));
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new BinaryReader(f, listener)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                iterator.next();
            }

            final var progresses = ArgumentCaptor.forClass(Float.class);
            verify(listener, atLeastOnce()).onReadProgressChange(eq(reader), progresses.capture());
            assertProgressIncreasesToEnd(progresses.getAllValues());
        }
    }

    /**
     * Checks that triangles without indices are split in whole triangles.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenV3TrianglesHaveNoIndices_returnsWholeTriangles() throws Exception {
        final var positions = randomMesh(UNINDEXED_VERTEX_COUNT, 0).positions;
        final var f = writeV3(new BinaryV3TestFileBuilder()
                .addChunk(Chunk.pointCloud(positions).primitiveType(BinaryV3Format.PRIMITIVE_TRIANGLES)));

        final var chunks = readChunks(f, UNINDEXED_LIMIT);

        final var read = new float[positions.length];
        var offset = 0;
        for (final var chunk : chunks) {
            final var coords = chunk.getVerticesCoordinatesData();
            final var vertices = coords.length / ChunkSplitter.TRIANGLE_SIZE;
            assertEquals(0, vertices % ChunkSplitter.TRIANGLE_SIZE);
            assertTrue(vertices <= UNINDEXED_LIMIT);
            System.arraycopy(coords, 0, read, offset, coords.length);
            offset += coords.length;
        }
        assertEquals(2, chunks.size());
        assertArrayEquals(positions, read);
    }

    /**
     * Checks that progress never decreases and ends at 1.
     *
     * @param progresses notified values, in order.
     */
    private static void assertProgressIncreasesToEnd(final List<Float> progresses) {
        var previous = 0.0f;
        for (final var progress : progresses) {
            assertTrue(progress >= previous);
            previous = progress;
        }
        assertEquals(MAX_PROGRESS, previous);
    }

    /**
     * Converts the random big PLY file into a binary file and checks that it has been created.
     *
     * @return generated binary file.
     * @throws Exception if any unexpected error occurs.
     */
    private File convertRandomBigToBin() throws Exception {
        final var inputFile = TestFiles.get(RANDOM_BIG_PLY);
        final var outputFile = tempDir.resolve(RANDOM_BIG_BIN).toFile();
        convertToBin(inputFile, outputFile, GeometryFormat.PLY);

        assertTrue(outputFile.exists());
        assertTrue(outputFile.isFile());
        return outputFile;
    }

    /**
     * Converts a mesh file into a binary file.
     *
     * @param inputFile   file to be converted.
     * @param outputFile  file where binary data is written.
     * @param inputFormat format of the input file.
     * @throws IOException           if an I/O error occurs.
     * @throws LockedException       if the reader is locked.
     * @throws GeometryDataException if the input file cannot be read.
     * @throws NotReadyException     if the reader is not ready.
     */
    private void convertToBin(
            final File inputFile, final File outputFile, final GeometryFormat inputFormat) throws IOException,
            LockedException, GeometryDataException, NotReadyException {
        convertToBin(inputFile, outputFile, inputFormat, new ArrayList<>());
    }

    /**
     * Converts a mesh file into a binary file, keeping the chunks that have been written.
     *
     * @param inputFile   file to be converted.
     * @param outputFile  file where binary data is written.
     * @param inputFormat format of the input file.
     * @param savedChunks list where written chunks are added.
     * @throws IOException           if an I/O error occurs.
     * @throws LockedException       if the reader is locked.
     * @throws GeometryDataException if the input file cannot be read.
     * @throws NotReadyException     if the reader is not ready.
     */
    private void convertToBin(
            final File inputFile, final File outputFile, final GeometryFormat inputFormat,
            final List<DataChunk> savedChunks) throws IOException, LockedException, GeometryDataException,
            NotReadyException {

        final GeometryReader reader = switch (inputFormat) {
            case PLY -> new PLYReader(inputFile);
            case STL -> new STLReader(inputFile);
            case OBJ -> new OBJReader(inputFile);
            default -> throw new IOException();
        };

        final var writer = new BinaryWriter(reader, outputFile);
        writer.setVersion(BinaryWriter.VERSION_2);
        writer.setListener(createWriterListener(savedChunks));
        writer.write();
    }

    /**
     * Creates a mesh writer listener that provides materials and textures from the folder of the OBJ files.
     *
     * @param savedChunks list where chunks notified by the writer are added.
     * @return mocked listener.
     * @throws IOException if an I/O error occurs.
     */
    private GeometryWriterListener createWriterListener(final List<DataChunk> savedChunks) throws IOException {
        final var listener = mock(GeometryWriterListener.class);

        doAnswer(invocation -> savedChunks.add(invocation.getArgument(1, DataChunk.class)))
                .when(listener).onChunkAvailable(any(), any());
        when(listener.onMaterialFileRequested(any(), anyString())).thenAnswer(invocation -> {
            final var materialFile = new File(TestFiles.get("obj"), invocation.getArgument(1, String.class));
            return materialFile.isFile() ? materialFile : null;
        });
        when(listener.onValidateTexture(any(), any())).thenAnswer(invocation -> {
            final var texture = invocation.getArgument(1, Texture.class);
            final var inputTextureFile = new File(TestFiles.get("obj"), new File(texture.getFileName()).getName());
            // images must be in jpg format, otherwise this would be the place to convert them
            texture.setValid(true);
            return inputTextureFile.isFile() ? inputTextureFile : null;
        });
        when(listener.onTextureReceived(any(), anyInt(), anyInt())).thenAnswer(
                invocation -> Files.createTempFile(tempDir, "tex", ".jpg").toFile());
        // textures are already in jpg format, so no conversion is needed
        when(listener.onTextureDataAvailable(any(), any(), anyInt(), anyInt())).thenAnswer(
                invocation -> invocation.getArgument(1, File.class));
        doAnswer(invocation -> Files.deleteIfExists(invocation.getArgument(1, File.class).toPath()))
                .when(listener).onTextureDataProcessed(any(), any(), anyInt(), anyInt());
        return listener;
    }

    /**
     * Creates a binary reader listener that records whether notifications are received correctly and while the
     * reader is locked.
     *
     * @return mocked listener.
     */
    private BinaryReaderListener createObservingListener() {
        final var listener = mock(BinaryReaderListener.class);

        doAnswer(invocation -> {
            if (startCounter != 0) {
                startValid = false;
            }
            startCounter++;

            checkLocked(invocation.getArgument(0, BinaryReader.class));
            return null;
        }).when(listener).onReadStart(any());
        doAnswer(invocation -> {
            if (endCounter != 0) {
                endValid = false;
            }
            endCounter++;

            checkLocked(invocation.getArgument(0, BinaryReader.class));
            return null;
        }).when(listener).onReadEnd(any());
        doAnswer(invocation -> {
            final float progress = invocation.getArgument(1);
            if (progress < 0.0f || progress > MAX_PROGRESS || progress < previousProgress) {
                progressValid = false;
            }
            previousProgress = progress;

            checkLocked(invocation.getArgument(0, BinaryReader.class));
            return null;
        }).when(listener).onReadProgressChange(any(), anyFloat());
        return listener;
    }

    /**
     * Creates an OBJ reader listener that reads materials from the folder of the OBJ files and records the
     * textures they declare.
     *
     * @return mocked listener.
     */
    private OBJReaderListener createObjListener() {
        final var listener = mock(OBJReaderListener.class);
        final var materialListener = mock(MaterialReaderListener.class);

        doAnswer(invocation -> {
            final var texture = invocation.getArgument(1, Texture.class);
            objTextures.put(texture.getId(), new File(TestFiles.get("obj"), texture.getFileName()));
            return true;
        }).when(materialListener).onValidateTexture(any(), any());
        when(listener.onMaterialReaderRequested(any(), anyString())).thenAnswer(invocation -> {
            final var materialFile = new File(TestFiles.get("obj"), invocation.getArgument(1, String.class));
            if (!materialFile.isFile()) {
                return null;
            }
            try {
                return new OBJMaterialReader(materialFile, materialListener);
            } catch (final IOException ex) {
                // if file does not exist
                return null;
            }
        });
        return listener;
    }

    /**
     * Makes a binary reader listener store received textures in temporary files, which are recorded in
     * {@link #binTextures}.
     *
     * @param listener listener to be stubbed.
     */
    private void stubTextureStorage(final BinaryReaderListener listener) {
        when(listener.onTextureReceived(any(), anyInt(), anyInt(), anyInt())).thenAnswer(invocation -> {
            final var textureId = invocation.getArgument(1, Integer.class);
            final var file = Files.createTempFile(tempDir, "id" + textureId + "-", ".jpg").toFile();
            binTextures.put(textureId, file);
            return file;
        });
    }

    /**
     * Checks that a reader is locked and rejects changes while it is notifying its listener.
     *
     * @param reader reader to be checked.
     */
    private void checkLocked(final BinaryReader reader) {
        if (!reader.isLocked()) {
            lockedValid = false;
        }

        assertThrows(LockedException.class, () -> reader.setListener(null));
        assertThrows(LockedException.class, reader::read);
    }

    /**
     * Checks that two chunks contain the same data.
     *
     * @param chunk      chunk to be checked.
     * @param otherChunk expected chunk.
     */
    private static void checkChunkEqualness(final DataChunk chunk, final DataChunk otherChunk) {
        assertEquals(chunk.getVerticesCoordinatesData() == null, otherChunk.getVerticesCoordinatesData() == null);
        if (chunk.getVerticesCoordinatesData() != null) {
            // vertices coordinates available
            assertArrayEquals(chunk.getVerticesCoordinatesData(), otherChunk.getVerticesCoordinatesData(), 0.0f);
        }

        assertEquals(chunk.getColorData() == null, otherChunk.getColorData() == null);
        if (chunk.getColorData() != null) {
            // color available
            assertArrayEquals(chunk.getColorData(), otherChunk.getColorData());
            assertEquals(chunk.getColorComponents(), otherChunk.getColorComponents());
        }

        assertEquals(chunk.getIndicesData() == null, otherChunk.getIndicesData() == null);
        if (chunk.getIndicesData() != null) {
            // indices available
            assertArrayEquals(chunk.getIndicesData(), otherChunk.getIndicesData());
        }

        assertEquals(chunk.getNormalsData() == null, otherChunk.getNormalsData() == null);
        if (chunk.getNormalsData() != null) {
            // normals available
            assertArrayEquals(chunk.getNormalsData(), otherChunk.getNormalsData(), 0.0f);
        }

        assertEquals(chunk.getTextureCoordinatesData() == null, otherChunk.getTextureCoordinatesData() == null);
        if (chunk.getTextureCoordinatesData() != null) {
            // texture coordinates available
            assertArrayEquals(chunk.getTextureCoordinatesData(), otherChunk.getTextureCoordinatesData(), 0.0f);
        }

        // check chunk boundaries
        assertEquals(chunk.getMinX(), otherChunk.getMinX(), 0.0);
        assertEquals(chunk.getMinY(), otherChunk.getMinY(), 0.0);
        assertEquals(chunk.getMinZ(), otherChunk.getMinZ(), 0.0);
        assertEquals(chunk.getMaxX(), otherChunk.getMaxX(), 0.0);
        assertEquals(chunk.getMaxY(), otherChunk.getMaxY(), 0.0);
        assertEquals(chunk.getMaxZ(), otherChunk.getMaxZ(), 0.0);
    }

    /**
     * Indicates whether all start notifications were valid.
     *
     * @return true if valid.
     */
    private boolean isStartValid() {
        return startValid;
    }

    /**
     * Indicates whether all end notifications were valid.
     *
     * @return true if valid.
     */
    private boolean isEndValid() {
        return endValid;
    }

    /**
     * Indicates whether all progress notifications were valid.
     *
     * @return true if valid.
     */
    private boolean isProgressValid() {
        return progressValid;
    }

    /**
     * Indicates whether the reader was locked in all notifications.
     *
     * @return true if locked.
     */
    private boolean isLockedValid() {
        return lockedValid;
    }

    /**
     * Gets payloads declaring huge data sizes.
     *
     * @return stream of payloads.
     */
    private static Stream<byte[]> hostileSizePayloads() {
        final var max = Integer.MAX_VALUE;
        final var maxMultipleOf4 = Integer.MAX_VALUE - 3;
        final var maxMultipleOf2 = Integer.MAX_VALUE - 1;
        return Stream.of(
                // coords
                bytes(false, max, new byte[FILLER_LENGTH]),
                bytes(false, maxMultipleOf4, new byte[FILLER_LENGTH]),
                bytes(false, Integer.MIN_VALUE),
                // colors
                bytes(false, 0, max, new byte[FILLER_LENGTH]),
                bytes(false, 0, Integer.MIN_VALUE),
                // indices
                bytes(false, 0, 0, max, new byte[FILLER_LENGTH]),
                bytes(false, 0, 0, maxMultipleOf2, new byte[FILLER_LENGTH]),
                // texture coords
                bytes(false, 0, 0, 0, max, new byte[FILLER_LENGTH]),
                bytes(false, 0, 0, 0, maxMultipleOf4, new byte[FILLER_LENGTH]),
                // normals
                bytes(false, 0, 0, 0, 0, max, new byte[FILLER_LENGTH]),
                bytes(false, 0, 0, 0, 0, maxMultipleOf4, new byte[FILLER_LENGTH]));
    }

    /**
     * Gets corrupted chunk payloads.
     *
     * @return stream of payloads.
     */
    private static Stream<byte[]> corruptedPayloads() {
        return Stream.of(
                // coords: negative, not multiple of float size, exceeding chunk
                bytes(false, NEGATIVE_FLOAT_SIZE),
                bytes(false, ODD_SIZE, new byte[ODD_SIZE]),
                bytes(false, EXCEEDING_FLOAT_SIZE, new byte[FILLER_LENGTH]),
                // colors: negative, exceeding chunk
                bytes(false, 0, -1),
                bytes(false, 0, EXCEEDING_SIZE, new byte[FILLER_LENGTH]),
                // indices: negative, odd, exceeding chunk
                bytes(false, 0, 0, NEGATIVE_INDICES_SIZE),
                bytes(false, 0, 0, ODD_SIZE, new byte[ODD_SIZE]),
                bytes(false, 0, 0, EXCEEDING_SIZE, new byte[FILLER_LENGTH]),
                // texture coords: negative, odd, exceeding chunk
                bytes(false, 0, 0, 0, NEGATIVE_FLOAT_SIZE),
                bytes(false, 0, 0, 0, ODD_SIZE, new byte[ODD_SIZE]),
                bytes(false, 0, 0, 0, EXCEEDING_FLOAT_SIZE, new byte[FILLER_LENGTH]),
                // normals: negative, odd, exceeding chunk
                bytes(false, 0, 0, 0, 0, NEGATIVE_FLOAT_SIZE),
                bytes(false, 0, 0, 0, 0, ODD_SIZE, new byte[ODD_SIZE]),
                bytes(false, 0, 0, 0, 0, EXCEEDING_FLOAT_SIZE, new byte[FILLER_LENGTH]),
                // bounding box does not fit in chunk
                bytes(false, 0, 0, 0, 0, 0, 1.0f, 2.0f));
    }

    /**
     * Builds a payload with every kind of data.
     *
     * @param withMaterial true to include a full material.
     * @return chunk payload.
     */
    private static byte[] fullPayload(final boolean withMaterial) {
        final var material = withMaterial
                ? bytes(true, MATERIAL_ID,
                true, (byte) AMBIENT_RED, (byte) AMBIENT_GREEN, (byte) AMBIENT_BLUE,
                true, (byte) DIFFUSE_RED, (byte) DIFFUSE_GREEN, (byte) DIFFUSE_BLUE,
                true, (byte) SPECULAR_RED, (byte) SPECULAR_GREEN, (byte) SPECULAR_BLUE,
                true, SPECULAR_COEFFICIENT,
                true, AMBIENT_MAP_ID, 1, 2,
                true, DIFFUSE_MAP_ID, MAP_WIDTH, MAP_HEIGHT,
                true, SPECULAR_MAP_ID, MAP_WIDTH, MAP_HEIGHT,
                true, ALPHA_MAP_ID, MAP_WIDTH, MAP_HEIGHT,
                true, BUMP_MAP_ID, BUMP_MAP_WIDTH, BUMP_MAP_HEIGHT,
                true, (byte) TRANSPARENCY,
                true, 2)
                : bytes(false);
        return bytes(material,
                COORDS_BYTES, 1.0f, 2.0f, COORD_Z,
                COLOR_COMPONENTS, (byte) COLOR_RED, (byte) COLOR_GREEN, (byte) 0, COLOR_COMPONENTS,
                INDICES_BYTES, (short) 1, (short) SECOND_INDEX,
                TEXTURE_COORDS_BYTES, TEXTURE_COORD_U, TEXTURE_COORD_V,
                NORMALS_BYTES, 0.0f, 1.0f, 0.0f,
                bbox());
    }

    /**
     * Gets bounding box bytes.
     *
     * @return bounding box bytes.
     */
    private static byte[] bbox() {
        return bytes(BBOX_MIN_X, BBOX_MIN_Y, BBOX_MIN_Z, BBOX_MAX_X, BBOX_MAX_Y, BBOX_MAX_Z);
    }

    /**
     * Writes a file with no textures and the provided chunk payloads.
     *
     * @param payloads chunk payloads.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeFile(final byte[]... payloads) throws IOException {
        final var f = Files.createTempFile(tempDir, "chunks", ".bin").toFile();
        final var content = new ByteArrayOutputStream();
        content.write(bytes(SUPPORTED_VERSION, false));
        for (final var payload : payloads) {
            content.write(bytes(payload.length, payload));
        }
        Files.write(f.toPath(), content.toByteArray());
        return f;
    }

    /**
     * Writes a file with a single texture followed by the provided chunk payload.
     *
     * @param texture texture data.
     * @param payload chunk payload.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeFileWithTexture(final byte[] texture, final byte[] payload) throws IOException {
        final var f = Files.createTempFile(tempDir, "texture", ".bin").toFile();
        Files.write(f.toPath(), bytes(SUPPORTED_VERSION, true, TEXTURE_ID, TEXTURE_SIZE, TEXTURE_SIZE,
                (long) texture.length, texture,
                false, payload.length, payload));
        return f;
    }

    /**
     * Creates a chunk of lines with every new field.
     *
     * @return chunk.
     */
    private static Chunk newFieldsChunk() {
        return Chunk.pointCloud(NEW_POSITIONS).indices(NEW_LINE_INDICES)
                .primitiveType(BinaryV3TestFileBuilder.PRIMITIVE_LINES).colors(MESH_COLOR_COMPONENTS, NEW_COLORS)
                .name(NEW_NAME).secondTextureCoordinates(NEW_SECOND_UVS)
                .floatColors(MESH_COLOR_COMPONENTS, NEW_FLOAT_COLORS).transform(NEW_TRANSFORM)
                .namedAttribute(CONFIDENCE_NAME, 1, NEW_CONFIDENCE_VALUES)
                .namedAttribute(MOTION_NAME, UV, NEW_MOTION_VALUES);
    }

    /**
     * Creates a chunk of points with every new field and no indices, and the descriptors in the order of the
     * constants {@code *_DESCRIPTOR}, to be corrupted.
     *
     * @return chunk.
     */
    private static Chunk corruptibleNewFieldsChunk() {
        return Chunk.pointCloud(NEW_POSITIONS).name(NEW_NAME).secondTextureCoordinates(NEW_SECOND_UVS)
                .floatColors(XYZ, Arrays.copyOf(NEW_FLOAT_COLORS, NEW_VERTEX_COUNT * XYZ)).transform(NEW_TRANSFORM)
                .namedAttribute(CONFIDENCE_NAME, 1, NEW_CONFIDENCE_VALUES)
                .namedAttribute(MOTION_NAME, UV, NEW_MOTION_VALUES);
    }

    /**
     * Creates a chunk of points, lines or triangles with every new array, whose values depend on the vertex.
     *
     * @param type type of the primitives.
     * @return chunk.
     */
    private static Chunk splitChunk(final PrimitiveType type) {
        final var positions = new float[NEW_SPLIT_VERTEX_COUNT * XYZ];
        final var secondUvs = new float[NEW_SPLIT_VERTEX_COUNT * UV];
        final var floatColors = new float[NEW_SPLIT_VERTEX_COUNT * XYZ];
        final var confidence = new float[NEW_SPLIT_VERTEX_COUNT];
        final var motion = new float[NEW_SPLIT_VERTEX_COUNT * UV];
        for (var v = 0; v < NEW_SPLIT_VERTEX_COUNT; v++) {
            for (var k = 0; k < XYZ; k++) {
                positions[v * XYZ + k] = v * NEW_SPLIT_POSITION_FACTOR + k;
                floatColors[v * XYZ + k] = v + k * 0.5f;
            }
            for (var k = 0; k < UV; k++) {
                secondUvs[v * UV + k] = v * NEW_SPLIT_UV_FACTOR + k;
            }
            confidence[v] = v * NEW_SPLIT_CONFIDENCE_FACTOR;
            motion[v * UV] = v;
            motion[v * UV + 1] = -v;
        }
        final var chunk = Chunk.pointCloud(positions).primitiveType(type.value()).name(NEW_NAME)
                .secondTextureCoordinates(secondUvs).floatColors(XYZ, floatColors).transform(NEW_TRANSFORM)
                .namedAttribute(CONFIDENCE_NAME, 1, confidence).namedAttribute(MOTION_NAME, UV, motion);
        if (type != PrimitiveType.POINTS) {
            final var size = type.verticesPerPrimitive();
            final var indices = new int[NEW_SPLIT_VERTEX_COUNT * size];
            for (var i = 0; i < NEW_SPLIT_VERTEX_COUNT; i++) {
                indices[i * size] = i;
                if (type == PrimitiveType.LINES) {
                    indices[i * size + 1] = (i + NEW_SPLIT_LINE_STEP) % NEW_SPLIT_VERTEX_COUNT;
                } else {
                    indices[i * size + 1] = (i + NEW_SPLIT_TRIANGLE_STEPS[0]) % NEW_SPLIT_VERTEX_COUNT;
                    indices[i * size + 2] = (i + NEW_SPLIT_TRIANGLE_STEPS[1]) % NEW_SPLIT_VERTEX_COUNT;
                }
            }
            chunk.indices(indices);
        }
        return chunk;
    }

    /**
     * Checks the arrays of a piece of the chunk created by {@link #splitChunk(PrimitiveType)}.
     *
     * @param piece piece to be checked.
     */
    private static void assertSplitArrays(final DataChunk piece) {
        final var positions = piece.getVerticesCoordinatesData();
        final var count = positions.length / XYZ;
        final var confidence = piece.getVertexAttribute(CONFIDENCE_NAME);
        final var motion = piece.getVertexAttribute(MOTION_NAME);

        assertEquals(count * UV, piece.getSecondTextureCoordinatesData().length);
        assertEquals(count * XYZ, piece.getFloatColorData().length);
        assertEquals(count, confidence.getVertexCount());
        assertEquals(count, motion.getVertexCount());
        for (var j = 0; j < count; j++) {
            final var v = (int) (positions[j * XYZ] / NEW_SPLIT_POSITION_FACTOR);
            for (var k = 0; k < UV; k++) {
                assertEquals(v * NEW_SPLIT_UV_FACTOR + k, piece.getSecondTextureCoordinatesData()[j * UV + k]);
            }
            for (var k = 0; k < XYZ; k++) {
                assertEquals(v + k * 0.5f, piece.getFloatColorData()[j * XYZ + k]);
            }
            assertEquals(v * NEW_SPLIT_CONFIDENCE_FACTOR, confidence.getValues()[j]);
            assertEquals(v, motion.getValues()[j * UV]);
            assertEquals(-v, motion.getValues()[j * UV + 1]);
        }
    }

    /**
     * Checks that a transformation has the normalised matrix of a matrix given in column-major order.
     *
     * @param expected  values of the matrix, in column-major order.
     * @param transform transformation to be checked.
     */
    private static void assertTransformEquals(final double[] expected, final ProjectiveTransformation3D transform) {
        var sum = 0.0;
        for (final var value : expected) {
            sum += value * value;
        }
        final var norm = Math.sqrt(sum);
        final var matrix = transform.asMatrix();
        for (var column = 0; column < XYZ + 1; column++) {
            for (var row = 0; row < XYZ + 1; row++) {
                assertEquals(expected[column * (XYZ + 1) + row] / norm, matrix.getElementAt(row, column),
                        TRANSFORM_TOLERANCE);
            }
        }
    }

    /**
     * Gets the texture map of a material for the tag of a texture property.
     *
     * @param material material to be read.
     * @param tag      tag of the texture property.
     * @return texture map.
     */
    private static Texture textureOf(final Material material, final int tag) {
        return switch (tag) {
            case BinaryV3TestFileBuilder.TAG_AMBIENT_TEXTURE -> material.getAmbientTextureMap();
            case BinaryV3TestFileBuilder.TAG_DIFFUSE_TEXTURE -> material.getDiffuseTextureMap();
            case BinaryV3TestFileBuilder.TAG_SPECULAR_TEXTURE -> material.getSpecularTextureMap();
            case BinaryV3TestFileBuilder.TAG_ALPHA_TEXTURE -> material.getAlphaTextureMap();
            case BinaryV3TestFileBuilder.TAG_BUMP_TEXTURE -> material.getBumpTextureMap();
            case BinaryV3TestFileBuilder.TAG_BASE_COLOR_TEXTURE -> material.getBaseColorTextureMap();
            case BinaryV3TestFileBuilder.TAG_METALLIC_TEXTURE -> material.getMetallicTextureMap();
            case BinaryV3TestFileBuilder.TAG_ROUGHNESS_TEXTURE -> material.getRoughnessTextureMap();
            case BinaryV3TestFileBuilder.TAG_EMISSIVE_TEXTURE -> material.getEmissiveTextureMap();
            case BinaryV3TestFileBuilder.TAG_NORMAL_TEXTURE -> material.getNormalTextureMap();
            default -> material.getOcclusionTextureMap();
        };
    }

    /**
     * Provides the byte orders and types of primitives used to split chunks with the new arrays.
     *
     * @return configurations of the tests.
     */
    private static Stream<Arguments> newFieldsSplitConfigurations() {
        return Stream.of(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)
                .flatMap(order -> Arrays.stream(PrimitiveType.values()).map(type -> Arguments.of(order, type)));
    }

    /**
     * Provides the tags of the texture properties and the byte orders.
     *
     * @return configurations of the tests.
     */
    private static Stream<Arguments> textureTagsAndOrders() {
        return Stream.of(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)
                .flatMap(order -> IntStream.rangeClosed(BinaryV3TestFileBuilder.TAG_AMBIENT_TEXTURE,
                        BinaryV3TestFileBuilder.TAG_OCCLUSION_TEXTURE).mapToObj(tag -> Arguments.of(tag, order)));
    }

    /**
     * Provides the tags of properties that are skipped.
     *
     * @return skipped tags.
     */
    private static IntStream skippedTags() {
        return Arrays.stream(SKIPPED_TAGS);
    }

    /**
     * Provides materials with PBR or sampling properties that are not valid.
     *
     * @return materials that are not valid, with their description.
     */
    private static Stream<Arguments> invalidPbrMaterials() {
        final var order = ByteOrder.LITTLE_ENDIAN;
        final var texture = BinaryV3TestFileBuilder.TAG_BASE_COLOR_TEXTURE;
        return Stream.of(
                pbr("scale and offset without texture", () -> newMaterial()
                        .floats(texture + BinaryV3TestFileBuilder.SCALE_OFFSET_DELTA, order, SCALE_OFFSET)),
                pbr("wrap without texture", () -> newMaterial().wrap(texture, order, 0, 0, 0)),
                pbr("alpha mode", () -> newMaterial().ints(BinaryV3TestFileBuilder.TAG_ALPHA_MODE, order,
                        INVALID_ALPHA_MODE)),
                pbr("negative alpha mode", () -> newMaterial().ints(BinaryV3TestFileBuilder.TAG_ALPHA_MODE, order,
                        -1)),
                pbr("wrap mode u", () -> texturedMaterial(texture).wrap(texture, order, INVALID_WRAP_MODE, 0, 0)),
                pbr("wrap mode v", () -> texturedMaterial(texture).wrap(texture, order, 0, INVALID_WRAP_MODE, 0)),
                pbr("coordinates set", () -> texturedMaterial(texture).wrap(texture, order, 0, 0,
                        INVALID_COORDINATES_SET)),
                pbr("scale and offset type", () -> texturedMaterial(texture).ints(
                        texture + BinaryV3TestFileBuilder.SCALE_OFFSET_DELTA, order, 0, 0, 0, 0)),
                pbr("wrap type", () -> texturedMaterial(texture).floats(
                        texture + BinaryV3TestFileBuilder.WRAP_DELTA, order, 0.0f, 0.0f, 0.0f)));
    }

    /**
     * Creates a case with a material that is not valid.
     *
     * @param name     description of the case.
     * @param material creator of the material.
     * @return arguments of the test.
     */
    private static Arguments pbr(final String name, final Supplier<BinaryV3TestFileBuilder.Material> material) {
        return Arguments.of(name, material);
    }

    /**
     * Creates an empty material.
     *
     * @return material.
     */
    private static BinaryV3TestFileBuilder.Material newMaterial() {
        return new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID);
    }

    /**
     * Creates a material with a texture.
     *
     * @param tag tag of the texture property.
     * @return material.
     */
    private static BinaryV3TestFileBuilder.Material texturedMaterial(final int tag) {
        return newMaterial().texture(tag, SAMPLING_TEXTURE_ID, SAMPLING_TEXTURE_SIZE, SAMPLING_TEXTURE_SIZE,
                ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Provides files with new fields that are corrupted.
     *
     * @return builders of the corrupted files, with their description.
     */
    private static Stream<Arguments> corruptedNewFields() {
        final var name = Stream.of(
                newFields("name empty", c -> c.name("")),
                newFields("name too long", c -> c.name("a".repeat(TOO_LONG_NAME))),
                newFields("name count", c -> c.setDescriptorField(NAME_DESCRIPTOR, DescriptorField.ELEMENT_COUNT,
                        0)),
                newFields("name type", c -> c.setDescriptorField(NAME_DESCRIPTOR, DescriptorField.COMPONENT_TYPE,
                        TYPE_F32)),
                newFields("name offset", c -> c.setDescriptorField(NAME_DESCRIPTOR, DescriptorField.OFFSET, 0)),
                newFields("duplicated name", c -> c.setDescriptorField(SECOND_UV_DESCRIPTOR,
                        DescriptorField.SEMANTIC, BinaryV3TestFileBuilder.SEMANTIC_NAME)));
        final var vertexFields = Stream.of(
                newFields("second texture coordinates components", c -> c.setDescriptorField(SECOND_UV_DESCRIPTOR,
                        DescriptorField.COMPONENTS, XYZ)),
                newFields("second texture coordinates type", c -> c.setDescriptorField(SECOND_UV_DESCRIPTOR,
                        DescriptorField.COMPONENT_TYPE, TYPE_U8)),
                newFields("second texture coordinates count", c -> c.setDescriptorField(SECOND_UV_DESCRIPTOR,
                        DescriptorField.ELEMENT_COUNT, TOO_MANY)),
                newFields("float colors components", c -> c.setDescriptorField(FLOAT_COLORS_DESCRIPTOR,
                        DescriptorField.COMPONENTS, TOO_MANY_COMPONENTS)),
                newFields("float colors type", c -> c.setDescriptorField(FLOAT_COLORS_DESCRIPTOR,
                        DescriptorField.COMPONENT_TYPE, TYPE_U8)),
                newFields("duplicated second texture coordinates", c -> c.setDescriptorField(
                        FLOAT_COLORS_DESCRIPTOR, DescriptorField.SEMANTIC,
                        BinaryV3TestFileBuilder.SEMANTIC_SECOND_TEXTURE_COORDINATES)),
                newFields("colors and float colors with different components", c -> Chunk.pointCloud(NEW_POSITIONS)
                        .colors(MESH_COLOR_COMPONENTS, NEW_COLORS).floatColors(MESH_COLOR_COMPONENTS, NEW_FLOAT_COLORS)
                        .setDescriptorField(COLORS_AND_FLOATS_COLORS_DESCRIPTOR, DescriptorField.COMPONENTS, XYZ)
                        .setDescriptorField(COLORS_AND_FLOATS_COLORS_DESCRIPTOR, DescriptorField.SIZE,
                                THREE_COMPONENT_COLORS_SIZE)));
        final var transform = Stream.of(
                newFields("transform components", c -> c.setDescriptorField(TRANSFORM_DESCRIPTOR,
                        DescriptorField.COMPONENTS, TRANSFORM_COMPONENTS)),
                newFields("transform count", c -> c.setDescriptorField(TRANSFORM_DESCRIPTOR,
                        DescriptorField.ELEMENT_COUNT, UV)),
                newFields("transform type", c -> c.setDescriptorField(TRANSFORM_DESCRIPTOR,
                        DescriptorField.COMPONENT_TYPE, TYPE_F32)),
                newFields("transform offset", c -> c.setDescriptorField(TRANSFORM_DESCRIPTOR,
                        DescriptorField.OFFSET, MISALIGNED_OFFSET)),
                newFields("transform with NaN", c -> c.transform(transformWith(Double.NaN))),
                newFields("transform with infinity", c -> c.transform(transformWith(Double.POSITIVE_INFINITY))));
        final var extras = Stream.of(
                newFields("extra components zero", c -> c.setDescriptorField(EXTRA_DESCRIPTOR,
                        DescriptorField.COMPONENTS, 0)),
                newFields("extra components huge", c -> c.setDescriptorField(EXTRA_DESCRIPTOR,
                        DescriptorField.COMPONENTS, HUGE_U32)),
                newFields("extra type", c -> c.setDescriptorField(EXTRA_DESCRIPTOR, DescriptorField.COMPONENT_TYPE,
                        TYPE_U8)),
                newFields("extra name length zero", c -> c.setDescriptorField(EXTRA_DESCRIPTOR,
                        DescriptorField.NAME_LENGTH, 0)),
                newFields("extra name length beyond maximum", c -> c.setDescriptorField(EXTRA_DESCRIPTOR,
                        DescriptorField.NAME_LENGTH, TOO_LONG_NAME)),
                newFields("extra name length beyond section", c -> c.setDescriptorField(EXTRA_DESCRIPTOR,
                        DescriptorField.NAME_LENGTH, LONG_NAME_LENGTH)),
                newFields("extra name offset over descriptors", c -> c.setDescriptorField(EXTRA_DESCRIPTOR,
                        DescriptorField.NAME_OFFSET, 0)),
                newFields("extra name offset beyond section", c -> c.setDescriptorField(EXTRA_DESCRIPTOR,
                        DescriptorField.NAME_OFFSET, HUGE_U32)),
                newFields("extra without name", c -> Chunk.pointCloud(NEW_POSITIONS).addAttribute(
                        new BinaryV3TestFileBuilder.Attribute(BinaryV3TestFileBuilder.SEMANTIC_EXTRA, TYPE_F32, 1,
                                NEW_VERTEX_COUNT, new byte[NEW_VERTEX_COUNT * Float.BYTES]))),
                newFields("repeated extra name", c -> Chunk.pointCloud(NEW_POSITIONS)
                        .namedAttribute(CONFIDENCE_NAME, 1, NEW_CONFIDENCE_VALUES)
                        .namedAttribute(CONFIDENCE_NAME, 1, NEW_CONFIDENCE_VALUES)));
        return Stream.of(name, vertexFields, transform, extras).flatMap(stream -> stream);
    }

    /**
     * Creates a case with a chunk with new fields that is corrupted.
     *
     * @param name    description of the case.
     * @param corrupt operation that corrupts the chunk, which receives a valid chunk and can return another one.
     * @return arguments of the test.
     */
    private static Arguments newFields(final String name, final UnaryOperator<Chunk> corrupt) {
        return Arguments.of("new fields " + name, (Supplier<BinaryV3TestFileBuilder>) () ->
                new BinaryV3TestFileBuilder().addChunk(corrupt.apply(corruptibleNewFieldsChunk())));
    }

    /**
     * Creates the values of a transform with a value that is not valid.
     *
     * @param value value that is not valid.
     * @return values of the transform.
     */
    private static double[] transformWith(final double value) {
        final var result = NEW_TRANSFORM.clone();
        result[0] = value;
        return result;
    }

    /**
     * Serializes values in big endian order.
     *
     * @param items values (Boolean, Byte, Short, Integer, Long, Float or byte arrays).
     * @return serialized bytes.
     */
    private static byte[] bytes(final Object... items) {
        try {
            final var out = new ByteArrayOutputStream();
            final var data = new DataOutputStream(out);
            for (final var item : items) {
                switch (item) {
                    case Boolean b -> data.writeBoolean(b);
                    case Byte b -> data.writeByte(b);
                    case Short s -> data.writeShort(s);
                    case Integer i -> data.writeInt(i);
                    case Long l -> data.writeLong(l);
                    case Float fl -> data.writeFloat(fl);
                    case byte[] arr -> data.write(arr);
                    default -> throw new IllegalArgumentException();
                }
            }
            data.flush();
            return out.toByteArray();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Provides the headers that are not valid.
     *
     * @return builders of the invalid files, with their description.
     */
    private static Stream<Arguments> invalidHeaders() {
        return Stream.of(
                header("magic", HeaderField.MAGIC_FIRST_BYTE, 0),
                header("version", HeaderField.VERSION, SUPPORTED_VERSION + 2),
                header("byte order", HeaderField.BYTE_ORDER, 2),
                header("small header size", HeaderField.HEADER_SIZE, SMALL_HEADER_SIZE),
                header("huge header size", HeaderField.HEADER_SIZE, HUGE_U32),
                header("table of contents before header", HeaderField.TOC_OFFSET, 0),
                header("negative table of contents offset", HeaderField.TOC_OFFSET, -1),
                header("table of contents beyond file", HeaderField.TOC_OFFSET, FAR_BEYOND_FILE),
                header("file length", HeaderField.FILE_LENGTH, FAR_BEYOND_FILE),
                header("entry count", HeaderField.ENTRY_COUNT, HUGE_U32),
                header("small entry size", HeaderField.ENTRY_SIZE, SMALL_ENTRY_SIZE),
                header("huge entry size", HeaderField.ENTRY_SIZE, HUGE_U32),
                header("chunk count", HeaderField.CHUNK_COUNT, TOO_MANY),
                header("material count", HeaderField.MATERIAL_COUNT, TOO_MANY),
                header("texture count", HeaderField.TEXTURE_COUNT, TOO_MANY));
    }

    /**
     * Provides files with a corrupted field in each kind of structure.
     *
     * @return builders of the corrupted files, with their description.
     */
    private static Stream<Arguments> corruptedFiles() {
        final var chunkFields = Stream.of(
                chunk("vertex count zero", c -> c.setField(ChunkField.VERTEX_COUNT, 0)),
                chunk("vertex count high", c -> c.setField(ChunkField.VERTEX_COUNT, TOO_MANY)),
                chunk("vertex count huge", c -> c.setField(ChunkField.VERTEX_COUNT, HUGE_U32)
                        .setDescriptorField(POSITIONS_DESCRIPTOR, DescriptorField.ELEMENT_COUNT, HUGE_U32)),
                chunk("index count zero", c -> c.setField(ChunkField.INDEX_COUNT, 0)),
                chunk("index count high", c -> c.setField(ChunkField.INDEX_COUNT, TOO_MANY)),
                chunk("primitive", c -> c.setField(ChunkField.PRIMITIVE_TYPE, INVALID_PRIMITIVE_TYPE)),
                chunk("material index", c -> c.setField(ChunkField.MATERIAL_INDEX, 1)),
                chunk("negative material index", c -> c.setField(ChunkField.MATERIAL_INDEX, NEGATIVE_MATERIAL_INDEX)),
                chunk("attribute count", c -> c.setField(ChunkField.ATTRIBUTE_COUNT, HUGE_U32)),
                chunk("small descriptor size", c -> c.setField(ChunkField.DESCRIPTOR_SIZE, EXTRA_DESCRIPTOR_BYTES)),
                chunk("huge descriptor size", c -> c.setField(ChunkField.DESCRIPTOR_SIZE, HUGE_U32)));
        final var descriptorFields = Stream.of(
                descriptor("duplicated semantic", NORMALS_DESCRIPTOR, DescriptorField.SEMANTIC, SEMANTIC_POSITIONS),
                descriptor("positions as bytes", POSITIONS_DESCRIPTOR, DescriptorField.COMPONENT_TYPE, TYPE_U8),
                descriptor("positions unknown type", POSITIONS_DESCRIPTOR, DescriptorField.COMPONENT_TYPE,
                        TYPE_UNKNOWN),
                descriptor("positions components", POSITIONS_DESCRIPTOR, DescriptorField.COMPONENTS, UV),
                descriptor("texture coordinates components", TEXTURE_COORDINATES_DESCRIPTOR,
                        DescriptorField.COMPONENTS, XYZ),
                descriptor("colors without components", COLORS_DESCRIPTOR, DescriptorField.COMPONENTS, 0),
                descriptor("colors with too many components", COLORS_DESCRIPTOR, DescriptorField.COMPONENTS,
                        TOO_MANY_COMPONENTS),
                descriptor("colors as floats", COLORS_DESCRIPTOR, DescriptorField.COMPONENT_TYPE, TYPE_F32),
                descriptor("indices components", INDICES_DESCRIPTOR, DescriptorField.COMPONENTS, UV),
                descriptor("indices as floats", INDICES_DESCRIPTOR, DescriptorField.COMPONENT_TYPE, TYPE_F32),
                descriptor("element count", POSITIONS_DESCRIPTOR, DescriptorField.ELEMENT_COUNT, TOO_MANY),
                descriptor("size", POSITIONS_DESCRIPTOR, DescriptorField.SIZE, UV),
                descriptor("huge size", POSITIONS_DESCRIPTOR, DescriptorField.SIZE, HUGE_U32),
                descriptor("offset over descriptors", POSITIONS_DESCRIPTOR, DescriptorField.OFFSET, 0),
                descriptor("misaligned offset", POSITIONS_DESCRIPTOR, DescriptorField.OFFSET, MISALIGNED_OFFSET),
                descriptor("offset beyond section", POSITIONS_DESCRIPTOR, DescriptorField.OFFSET, FAR_BEYOND_FILE));
        final var entries = Stream.of(
                entry("chunk entry type", 0, EntryField.TYPE, SECTION_MATERIAL),
                entry("chunk entry offset in header", 0, EntryField.OFFSET, 0),
                entry("chunk entry offset beyond file", 0, EntryField.OFFSET, FAR_BEYOND_FILE),
                entry("chunk entry negative size", 0, EntryField.SIZE, -1),
                entry("chunk entry size beyond file", 0, EntryField.SIZE, FAR_BEYOND_FILE),
                entry("chunk entry small size", 0, EntryField.SIZE, SMALL_CHUNK_SECTION),
                entry("material entry type", ENTRY_OF_MATERIAL, EntryField.TYPE, SECTION_CHUNK),
                entry("material entry small size", ENTRY_OF_MATERIAL, EntryField.SIZE, SMALL_MATERIAL_SECTION),
                entry("texture entry type", ENTRY_OF_TEXTURE, EntryField.TYPE, SECTION_CHUNK),
                entry("texture entry small size", ENTRY_OF_TEXTURE, EntryField.SIZE, SMALL_TEXTURE_SECTION));
        final var materialFields = Stream.of(
                material("property count", m -> m.setField(MaterialField.PROPERTY_COUNT, HUGE_U32)),
                material("property type", m -> m.setPropertyField(FIRST_PROPERTY, PropertyField.COMPONENT_TYPE,
                        TYPE_UNKNOWN)),
                material("property component type", m -> m.setPropertyField(FIRST_PROPERTY,
                        PropertyField.COMPONENT_TYPE, TYPE_F32)),
                material("property component count", m -> m.setPropertyField(FIRST_PROPERTY,
                        PropertyField.COMPONENT_COUNT, UV)),
                material("property beyond section", m -> m.setPropertyField(FIRST_PROPERTY,
                        PropertyField.COMPONENT_COUNT, HUGE_U32)));
        final var textureFields = Stream.of(
                texture("small header size", TextureField.HEADER_SIZE, UV),
                texture("huge header size", TextureField.HEADER_SIZE, HUGE_U32),
                texture("negative image length", TextureField.IMAGE_LENGTH, -1),
                texture("image beyond section", TextureField.IMAGE_LENGTH, FAR_BEYOND_FILE));
        return Stream.of(chunkFields, descriptorFields, entries, materialFields, textureFields)
                .flatMap(stream -> stream);
    }

    /**
     * Provides files with a wrong CRC32.
     *
     * @return builders of the files, with their description.
     */
    private static Stream<Arguments> wrongChecksums() {
        return Stream.of(
                Arguments.of("chunk", (Supplier<BinaryV3TestFileBuilder>) () -> corruptibleBuilder().crc(true)
                        .corruptSectionCrc(SECTION_CHUNK, 0)),
                Arguments.of("material", (Supplier<BinaryV3TestFileBuilder>) () -> corruptibleBuilder().crc(true)
                        .corruptSectionCrc(SECTION_MATERIAL, 0)),
                Arguments.of("texture", (Supplier<BinaryV3TestFileBuilder>) () -> corruptibleBuilder().crc(true)
                        .corruptSectionCrc(SECTION_TEXTURE, 0)),
                Arguments.of("table of contents", (Supplier<BinaryV3TestFileBuilder>) () -> corruptibleBuilder()
                        .crc(true).corruptTocCrc()));
    }

    /**
     * Provides the tags of the material properties that have a fixed type and number of components.
     *
     * @return known tags.
     */
    private static IntStream knownTags() {
        return Arrays.stream(KNOWN_TAGS);
    }

    /**
     * Creates a case with a corrupted header field.
     *
     * @param name  description of the case.
     * @param field field to be corrupted.
     * @param value value of the field.
     * @return arguments of the test.
     */
    private static Arguments header(final String name, final HeaderField field, final long value) {
        return Arguments.of(name, (Supplier<BinaryV3TestFileBuilder>) () -> corruptibleBuilder()
                .setHeaderField(field, value));
    }

    /**
     * Creates a case with a corrupted chunk.
     *
     * @param name    description of the case.
     * @param corrupt operation that corrupts the chunk.
     * @return arguments of the test.
     */
    private static Arguments chunk(final String name, final UnaryOperator<Chunk> corrupt) {
        return Arguments.of("chunk " + name, (Supplier<BinaryV3TestFileBuilder>) () ->
                builder(corrupt.apply(fullChunk()), fullMaterial(ByteOrder.LITTLE_ENDIAN), storedTexture()));
    }

    /**
     * Creates a case with a corrupted descriptor of the chunk.
     *
     * @param name       description of the case.
     * @param descriptor index of the descriptor.
     * @param field      field to be corrupted.
     * @param value      value of the field.
     * @return arguments of the test.
     */
    private static Arguments descriptor(
            final String name, final int descriptor, final DescriptorField field, final long value) {
        return chunk("descriptor " + name, c -> c.setDescriptorField(descriptor, field, value));
    }

    /**
     * Creates a case with a corrupted entry of the table of contents.
     *
     * @param name  description of the case.
     * @param entry index of the entry.
     * @param field field to be corrupted.
     * @param value value of the field.
     * @return arguments of the test.
     */
    private static Arguments entry(final String name, final int entry, final EntryField field, final long value) {
        return Arguments.of(name, (Supplier<BinaryV3TestFileBuilder>) () -> corruptibleBuilder()
                .setEntryField(entry, field, value));
    }

    /**
     * Creates a case with a corrupted material.
     *
     * @param name    description of the case.
     * @param corrupt operation that corrupts the material.
     * @return arguments of the test.
     */
    private static Arguments material(
            final String name, final UnaryOperator<BinaryV3TestFileBuilder.Material> corrupt) {
        return Arguments.of("material " + name, (Supplier<BinaryV3TestFileBuilder>) () ->
                builder(fullChunk(), corrupt.apply(fullMaterial(ByteOrder.LITTLE_ENDIAN)), storedTexture()));
    }

    /**
     * Creates a case with a corrupted texture.
     *
     * @param name  description of the case.
     * @param field field to be corrupted.
     * @param value value of the field.
     * @return arguments of the test.
     */
    private static Arguments texture(final String name, final TextureField field, final long value) {
        return Arguments.of("texture " + name, (Supplier<BinaryV3TestFileBuilder>) () ->
                builder(fullChunk(), fullMaterial(ByteOrder.LITTLE_ENDIAN), storedTexture().setField(field, value)));
    }

    /**
     * Creates a valid file with a chunk, a material and a texture, to be corrupted.
     *
     * @return builder of the file.
     */
    private static BinaryV3TestFileBuilder corruptibleBuilder() {
        return builder(fullChunk(), fullMaterial(ByteOrder.LITTLE_ENDIAN), storedTexture());
    }

    /**
     * Creates a file with a chunk that uses the material, the material and the texture.
     *
     * @param chunk    chunk of the file.
     * @param material material of the file.
     * @param texture  texture of the file.
     * @return builder of the file.
     */
    private static BinaryV3TestFileBuilder builder(
            final Chunk chunk, final BinaryV3TestFileBuilder.Material material,
            final BinaryV3TestFileBuilder.Texture texture) {
        return new BinaryV3TestFileBuilder().addMaterial(material).addTexture(texture)
                .addChunk(chunk.materialIndex(0));
    }

    /**
     * Creates a chunk with positions, normals, texture coordinates, colours and indices, in this order.
     *
     * @return chunk.
     */
    private static Chunk fullChunk() {
        return randomMesh(SMALL_VERTEX_COUNT, SMALL_INDEX_COUNT).toChunk();
    }

    /**
     * Creates a texture.
     *
     * @return texture.
     */
    private static BinaryV3TestFileBuilder.Texture storedTexture() {
        return new BinaryV3TestFileBuilder.Texture(STORED_TEXTURE_ID, STORED_TEXTURE_WIDTH, STORED_TEXTURE_HEIGHT,
                new byte[IMAGE_LENGTH]);
    }

    /**
     * Creates a material with every kind of property.
     *
     * @param order byte order of the file.
     * @return material.
     */
    private static BinaryV3TestFileBuilder.Material fullMaterial(final ByteOrder order) {
        final var material = new BinaryV3TestFileBuilder.Material(SHARED_MATERIAL_ID)
                .ambient(AMBIENT_RED, AMBIENT_GREEN, AMBIENT_BLUE)
                .diffuse(DIFFUSE_RED, DIFFUSE_GREEN, DIFFUSE_BLUE)
                .specular(SPECULAR_RED, SPECULAR_GREEN, SPECULAR_BLUE)
                .specularCoefficient(SPECULAR_COEFFICIENT, order)
                .transparency(TRANSPARENCY)
                .illumination(ILLUMINATION_VALUE, order);
        for (var i = 0; i < TEXTURE_PROPERTY_COUNT; i++) {
            material.texture(FIRST_TEXTURE_TAG + i, FIRST_TEXTURE_ID + i, PROPERTY_TEXTURE_WIDTH + i,
                    PROPERTY_TEXTURE_HEIGHT + i, order);
        }
        return material;
    }

    /**
     * Checks the material built by {@link #fullMaterial(ByteOrder)}.
     *
     * @param material material to be checked.
     */
    private static void assertFullMaterial(final Material material) {
        assertEquals(SHARED_MATERIAL_ID, material.getId());
        assertEquals(AMBIENT_RED, material.getAmbientRedColor());
        assertEquals(AMBIENT_GREEN, material.getAmbientGreenColor());
        assertEquals(AMBIENT_BLUE, material.getAmbientBlueColor());
        assertEquals(DIFFUSE_RED, material.getDiffuseRedColor());
        assertEquals(DIFFUSE_GREEN, material.getDiffuseGreenColor());
        assertEquals(DIFFUSE_BLUE, material.getDiffuseBlueColor());
        assertEquals(SPECULAR_RED, material.getSpecularRedColor());
        assertEquals(SPECULAR_GREEN, material.getSpecularGreenColor());
        assertEquals(SPECULAR_BLUE, material.getSpecularBlueColor());
        assertEquals(SPECULAR_COEFFICIENT, material.getSpecularCoefficient());
        assertEquals(TRANSPARENCY, material.getTransparency());
        assertEquals(Illumination.forValue(ILLUMINATION_VALUE), material.getIllumination());
        final var textures = new Texture[]{material.getAmbientTextureMap(), material.getDiffuseTextureMap(),
                material.getSpecularTextureMap(), material.getAlphaTextureMap(), material.getBumpTextureMap()};
        for (var i = 0; i < textures.length; i++) {
            assertEquals(FIRST_TEXTURE_ID + i, textures[i].getId());
            assertEquals(PROPERTY_TEXTURE_WIDTH + i, textures[i].getWidth());
            assertEquals(PROPERTY_TEXTURE_HEIGHT + i, textures[i].getHeight());
        }
    }

    /**
     * Generates a mesh with random data. The generator is seeded, so the mesh only depends on its size.
     *
     * @param vertexCount number of vertices.
     * @param indexCount  number of indices.
     * @return mesh.
     */
    private static Mesh randomMesh(final int vertexCount, final int indexCount) {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var positions = randomFloats(randomizer, vertexCount * XYZ);
        final var normals = randomFloats(randomizer, vertexCount * XYZ);
        final var textureCoordinates = randomFloats(randomizer, vertexCount * UV);
        final var colors = new int[vertexCount * MESH_COLOR_COMPONENTS];
        for (var i = 0; i < colors.length; i++) {
            colors[i] = randomizer.nextInt(0, MAX_COLOR_VALUE);
        }
        final var indices = new int[indexCount];
        for (var i = 0; i < indexCount; i++) {
            indices[i] = Math.min(randomizer.nextInt(0, vertexCount - 1), vertexCount - 1);
        }
        return new Mesh(positions, normals, textureCoordinates, colors, indices);
    }

    /**
     * Generates random floats.
     *
     * @param randomizer generator of random values.
     * @param length     number of values.
     * @return random values.
     */
    private static float[] randomFloats(final UniformRandomizer randomizer, final int length) {
        final var result = new float[length];
        for (var i = 0; i < length; i++) {
            result[i] = randomizer.nextFloat(-COORDINATE_RANGE, COORDINATE_RANGE);
        }
        return result;
    }

    /**
     * Checks that a chunk has the data and the bounding box of a mesh.
     *
     * @param mesh  expected data.
     * @param chunk chunk to be checked.
     */
    private static void assertMeshEquals(final Mesh mesh, final DataChunk chunk) {
        assertArrayEquals(mesh.positions, chunk.getVerticesCoordinatesData());
        assertArrayEquals(mesh.normals, chunk.getNormalsData());
        assertArrayEquals(mesh.textureCoordinates, chunk.getTextureCoordinatesData());
        assertArrayEquals(mesh.indices, chunk.getIndicesData());
        assertEquals(MESH_COLOR_COMPONENTS, chunk.getColorComponents());
        assertEquals(mesh.colors.length, chunk.getColorData().length);
        for (var i = 0; i < mesh.colors.length; i++) {
            assertEquals(mesh.colors[i], chunk.getColorData()[i]);
        }

        var minX = Float.POSITIVE_INFINITY;
        var minY = Float.POSITIVE_INFINITY;
        var minZ = Float.POSITIVE_INFINITY;
        var maxX = Float.NEGATIVE_INFINITY;
        var maxY = Float.NEGATIVE_INFINITY;
        var maxZ = Float.NEGATIVE_INFINITY;
        for (var i = 0; i < mesh.positions.length; i += XYZ) {
            minX = Math.min(minX, mesh.positions[i]);
            minY = Math.min(minY, mesh.positions[i + 1]);
            minZ = Math.min(minZ, mesh.positions[i + 2]);
            maxX = Math.max(maxX, mesh.positions[i]);
            maxY = Math.max(maxY, mesh.positions[i + 1]);
            maxZ = Math.max(maxZ, mesh.positions[i + 2]);
        }
        assertEquals(minX, chunk.getMinX());
        assertEquals(minY, chunk.getMinY());
        assertEquals(minZ, chunk.getMinZ());
        assertEquals(maxX, chunk.getMaxX());
        assertEquals(maxY, chunk.getMaxY());
        assertEquals(maxZ, chunk.getMaxZ());
    }

    /**
     * Writes the sample scene and its chunks.
     *
     * @param bigEndian true to write in big-endian order.
     * @param crc       true to write CRC.
     * @return written file.
     * @throws Exception if writing fails.
     */
    private File writeSampleScene(final boolean bigEndian, final boolean crc) throws Exception {
        final var scene = SceneSamples.scene();
        final var file = tempDir.resolve("scene.bin").toFile();
        final var writer = new BinaryWriter(SceneTestSources.source(scene, SceneTestSources.sampleChunks(scene)), file);
        writer.setEndianType(bigEndian ? EndianType.BIG_ENDIAN_TYPE : EndianType.LITTLE_ENDIAN_TYPE);
        writer.setChecksumEnabled(crc);
        writer.setScene(scene);
        writer.write();
        return file;
    }

    /**
     * Creates a scene with a material that has a texture whose image does not exist.
     *
     * @return a new scene.
     */
    private static Scene texturedScene() {
        final var material = new Material();
        material.setDiffuseTextureMap(new Texture("missing.png", 1));
        final var builder = new Scene.Builder();
        builder.addMaterial(material);
        return builder.build();
    }

    /**
     * Writes a version 3 file in the temporary folder.
     *
     * @param builder builder of the file.
     * @return written file.
     * @throws IOException if the file cannot be written.
     */
    private File writeV3(final BinaryV3TestFileBuilder builder) throws IOException {
        return builder.write(Files.createTempFile(tempDir, "v3-", ".bin").toFile());
    }

    /**
     * Reads every chunk of a file, checking that the reader is unlocked when it ends.
     *
     * @param file file to be read.
     * @return chunks read.
     * @throws Exception if any unexpected error occurs.
     */
    private List<DataChunk> readChunks(final File file) throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (final var reader = new BinaryReader(file)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
            assertFalse(reader.isLocked());
        }
        return result;
    }

    /**
     * Reads every chunk of a file with a limit of vertices per chunk, checking that the reader is unlocked when it
     * ends.
     *
     * @param file  file to be read.
     * @param limit maximum number of vertices of a chunk.
     * @return chunks read.
     * @throws Exception if any unexpected error occurs.
     */
    private List<DataChunk> readChunks(final File file, final int limit) throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (final var reader = new BinaryReader(file)) {
            reader.setMaxVerticesInChunk(limit);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
            assertFalse(reader.isLocked());
        }
        return result;
    }

    /**
     * Checks that reading every chunk of a file fails with a {@link GeometryDataException}, and that the reader is
     * unlocked afterwards.
     *
     * @param file file to be read.
     * @throws Exception if any unexpected error occurs.
     */
    private void assertFails(final File file) throws Exception {
        try (final var reader = new BinaryReader(file)) {
            assertThrows(GeometryDataException.class, () -> {
                final var iterator = reader.read();
                while (iterator.hasNext()) {
                    iterator.next();
                }
            });
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that reading every chunk of a file with a limit of vertices fails with a {@link GeometryDataException},
     * and that the reader is unlocked afterwards.
     *
     * @param file  file to be read.
     * @param limit maximum number of vertices of a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    private void assertFails(final File file, final int limit) throws Exception {
        try (final var reader = new BinaryReader(file)) {
            reader.setMaxVerticesInChunk(limit);
            assertThrows(GeometryDataException.class, () -> {
                final var iterator = reader.read();
                while (iterator.hasNext()) {
                    iterator.next();
                }
            });
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Provides the byte orders, widths of indices and limits used to split version 3 chunks.
     *
     * @return configurations of the tests.
     */
    private static Stream<Arguments> splitConfigurations() {
        return Stream.of(
                Arguments.of(ByteOrder.LITTLE_ENDIAN, Short.SIZE, TRIANGLE_LIMIT),
                Arguments.of(ByteOrder.BIG_ENDIAN, Short.SIZE, SMALL_LIMIT),
                Arguments.of(ByteOrder.LITTLE_ENDIAN, Integer.SIZE, SMALL_LIMIT),
                Arguments.of(ByteOrder.BIG_ENDIAN, Integer.SIZE, HALF_LIMIT));
    }

    /**
     * Provides version 2 chunks that are corrupted in a way that is only detected when they are split.
     *
     * @return corrupted chunks.
     */
    private static Stream<byte[]> corruptedSplitPayloads() {
        final var mesh = randomMesh(CORRUPTED_VERTEX_COUNT, CORRUPTED_INDEX_COUNT);
        final var positions = mesh.positions;
        final var fewerPositions = Arrays.copyOf(positions, positions.length - 1);
        final var wrongColors = Arrays.copyOf(toBytes(mesh.colors), mesh.colors.length - 1);
        final var valid = v2Payload(mesh, false);
        final var coordsEnd = 1 + Integer.BYTES + positions.length * Float.BYTES;
        return Stream.of(
                v2Payload(fewerPositions,
                        toBytes(mesh.colors), MESH_COLOR_COMPONENTS, mesh.indices, mesh.textureCoordinates,
                        mesh.normals, false),
                v2Payload(positions, wrongColors, MESH_COLOR_COMPONENTS, mesh.indices, mesh.textureCoordinates,
                        mesh.normals, false),
                v2Payload(positions, toBytes(mesh.colors), 0, mesh.indices, mesh.textureCoordinates, mesh.normals,
                        false),
                v2Payload(positions, toBytes(mesh.colors), MESH_COLOR_COMPONENTS, mesh.indices,
                        Arrays.copyOf(mesh.textureCoordinates, mesh.textureCoordinates.length - 1), mesh.normals,
                        false),
                v2Payload(positions, toBytes(mesh.colors), MESH_COLOR_COMPONENTS, mesh.indices,
                        mesh.textureCoordinates, Arrays.copyOf(mesh.normals, mesh.normals.length + XYZ), false),
                Arrays.copyOf(valid, valid.length - V2_BOX_BYTES),
                bytes(false, positions.length * Float.BYTES, toBytes(positions), NEGATIVE_FLOAT_SIZE),
                bytes(false, positions.length * Float.BYTES, toBytes(positions), 0, NEGATIVE_INDICES_SIZE),
                bytes(false, positions.length * Float.BYTES, toBytes(positions), 0, ODD_SIZE,
                        new byte[ODD_SIZE]),
                bytes(false, positions.length * Float.BYTES, toBytes(positions), 0, 0, NEGATIVE_FLOAT_SIZE),
                bytes(false, positions.length * Float.BYTES, toBytes(positions), EXCEEDING_SIZE),
                Arrays.copyOf(valid, coordsEnd + 2 * Integer.BYTES));
    }

    /**
     * Gets the big endian bytes of floats.
     *
     * @param values floats.
     * @return bytes.
     */
    private static byte[] toBytes(final float[] values) {
        final var buffer = ByteBuffer.allocate(values.length * Float.BYTES);
        buffer.asFloatBuffer().put(values);
        return buffer.array();
    }

    /**
     * Gets the bytes of unsigned bytes.
     *
     * @param values values between 0 and 255.
     * @return bytes.
     */
    private static byte[] toBytes(final int[] values) {
        final var result = new byte[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    /**
     * Builds a chunk of version 2, with the arrays of a mesh.
     *
     * @param mesh         mesh to be stored. Attributes that are null are not stored.
     * @param withMaterial true to store a material that only has an identifier.
     * @return payload of the chunk.
     */
    private static byte[] v2Payload(final Mesh mesh, final boolean withMaterial) {
        return v2Payload(mesh.positions, mesh.colors != null ? toBytes(mesh.colors) : null, MESH_COLOR_COMPONENTS,
                mesh.indices, mesh.textureCoordinates, mesh.normals, withMaterial);
    }

    /**
     * Builds a chunk of version 2.
     *
     * @param positions       positions, or null.
     * @param colors          colours, or null.
     * @param colorComponents number of components of a colour.
     * @param indices         indices, or null.
     * @param textureCoords   texture coordinates, or null.
     * @param normals         normals, or null.
     * @param withMaterial    true to store a material that only has an identifier.
     * @return payload of the chunk.
     */
    private static byte[] v2Payload(
            final float[] positions, final byte[] colors, final int colorComponents, final int[] indices,
            final float[] textureCoords, final float[] normals, final boolean withMaterial) {
        final var material = new ArrayList<Object>();
        material.add(withMaterial);
        if (withMaterial) {
            material.add(MATERIAL_ID);
            for (var i = 0; i < V2_MATERIAL_FLAGS; i++) {
                material.add(false);
            }
        }
        final var items = new ArrayList<Object>(material);
        items.add(positions.length * Float.BYTES);
        items.add(toBytes(positions));
        if (colors != null) {
            items.add(colors.length);
            items.add(colors);
            items.add(colorComponents);
        } else {
            items.add(0);
        }
        if (indices != null) {
            items.add(indices.length * Short.BYTES);
            for (final var index : indices) {
                items.add((short) index);
            }
        } else {
            items.add(0);
        }
        items.add(textureCoords != null ? textureCoords.length * Float.BYTES : 0);
        if (textureCoords != null) {
            items.add(toBytes(textureCoords));
        }
        items.add(normals != null ? normals.length * Float.BYTES : 0);
        if (normals != null) {
            items.add(toBytes(normals));
        }
        final var box = new float[]{Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (var i = 0; i < positions.length; i++) {
            box[i % XYZ] = Math.min(box[i % XYZ], positions[i]);
            box[XYZ + i % XYZ] = Math.max(box[XYZ + i % XYZ], positions[i]);
        }
        items.add(toBytes(box));
        return bytes(items.toArray());
    }

    /**
     * Checks that chunks are the result of splitting the triangles of a mesh: the triangles and the attributes of the
     * chunks, in order, are the ones of the mesh, no chunk exceeds the limit, no vertex is unused and each chunk has
     * its own bounding box.
     *
     * @param mesh   original mesh.
     * @param chunks chunks to be checked.
     * @param limit  maximum number of vertices of a chunk.
     */
    private static void assertSplitEquals(final Mesh mesh, final List<DataChunk> chunks, final int limit) {
        var position = 0;
        for (final var chunk : chunks) {
            final var positions = chunk.getVerticesCoordinatesData();
            final var vertices = positions.length / XYZ;
            assertTrue(vertices <= limit);
            final var indices = chunk.getIndicesData();
            final var used = new BitSet(vertices);
            for (var i = 0; i < indices.length; i++) {
                final var newVertex = indices[i];
                final var oldVertex = mesh.indices[position + i];
                used.set(newVertex);
                assertVertexEquals(mesh.positions, positions, oldVertex, newVertex, XYZ);
                if (mesh.normals != null) {
                    assertVertexEquals(mesh.normals, chunk.getNormalsData(), oldVertex, newVertex, XYZ);
                    assertVertexEquals(mesh.textureCoordinates, chunk.getTextureCoordinatesData(), oldVertex,
                            newVertex, UV);
                    for (var c = 0; c < MESH_COLOR_COMPONENTS; c++) {
                        assertEquals(mesh.colors[oldVertex * MESH_COLOR_COMPONENTS + c],
                                chunk.getColorData()[newVertex * MESH_COLOR_COMPONENTS + c]);
                    }
                    assertEquals(MESH_COLOR_COMPONENTS, chunk.getColorComponents());
                }
            }
            assertEquals(vertices, used.cardinality());
            assertBoundingBoxEquals(positions, chunk);
            position += indices.length;
        }
        assertEquals(mesh.indices.length, position);
    }

    /**
     * Checks that chunks are the result of splitting a point cloud in consecutive ranges.
     *
     * @param mesh   original point cloud.
     * @param chunks chunks to be checked.
     * @param limit  maximum number of vertices of a chunk.
     */
    private static void assertPointCloudSplitEquals(final Mesh mesh, final List<DataChunk> chunks, final int limit) {
        var vertexStart = 0;
        for (final var chunk : chunks) {
            final var positions = chunk.getVerticesCoordinatesData();
            final var vertices = positions.length / XYZ;
            assertTrue(vertices <= limit);
            assertFalse(chunk.isIndicesDataAvailable());
            for (var v = 0; v < vertices; v++) {
                assertVertexEquals(mesh.positions, positions, vertexStart + v, v, XYZ);
                if (mesh.normals != null) {
                    assertVertexEquals(mesh.normals, chunk.getNormalsData(), vertexStart + v, v, XYZ);
                    assertVertexEquals(mesh.textureCoordinates, chunk.getTextureCoordinatesData(), vertexStart + v,
                            v, UV);
                }
            }
            assertBoundingBoxEquals(positions, chunk);
            vertexStart += vertices;
        }
        assertEquals(mesh.positions.length / XYZ, vertexStart);
    }

    /**
     * Checks that a vertex of a chunk has the values of a vertex of the mesh.
     *
     * @param expected   values of the mesh.
     * @param actual     values of the chunk.
     * @param oldVertex  vertex of the mesh.
     * @param newVertex  vertex of the chunk.
     * @param components number of values of a vertex.
     */
    private static void assertVertexEquals(
            final float[] expected, final float[] actual, final int oldVertex, final int newVertex,
            final int components) {
        for (var c = 0; c < components; c++) {
            assertEquals(expected[oldVertex * components + c], actual[newVertex * components + c]);
        }
    }

    /**
     * Checks that the bounding box of a chunk is the one of its positions.
     *
     * @param positions positions of the chunk.
     * @param chunk     chunk to be checked.
     */
    private static void assertBoundingBoxEquals(final float[] positions, final DataChunk chunk) {
        final var min = new float[]{Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        final var max = new float[]{Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        for (var i = 0; i < positions.length; i++) {
            min[i % XYZ] = Math.min(min[i % XYZ], positions[i]);
            max[i % XYZ] = Math.max(max[i % XYZ], positions[i]);
        }
        assertEquals(min[0], chunk.getMinX());
        assertEquals(min[1], chunk.getMinY());
        assertEquals(min[2], chunk.getMinZ());
        assertEquals(max[0], chunk.getMaxX());
        assertEquals(max[1], chunk.getMaxY());
        assertEquals(max[2], chunk.getMaxZ());
    }

    /**
     * Data of a mesh, to be written and compared.
     *
     * @param positions          coordinates of the vertices.
     * @param normals            normals of the vertices.
     * @param textureCoordinates texture coordinates of the vertices.
     * @param colors             colours of the vertices.
     * @param indices            indices of the triangles.
     */
    private record Mesh(float[] positions, float[] normals, float[] textureCoordinates, int[] colors, int[] indices) {

        /**
         * Creates a chunk of a test file with the data of this mesh.
         *
         * @return chunk of a test file.
         */
        Chunk toChunk() {
            return new Chunk().positions(positions).normals(normals).textureCoordinates(textureCoordinates)
                    .colors(MESH_COLOR_COMPONENTS, colors).indices(indices);
        }
    }
}
