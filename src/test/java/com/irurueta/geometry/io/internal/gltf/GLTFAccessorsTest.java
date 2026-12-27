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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests of {@link GLTFAccessors}.
 */
class GLTFAccessorsTest {

    /**
     * Number of elements of the accessor of floats.
     */
    private static final int COUNT = 3;

    /**
     * Index of an accessor without sparse substitution.
     */
    private static final int PLAIN = 0;

    /**
     * Index of an accessor with a sparse substitution over its buffer view.
     */
    private static final int SPARSE = 1;

    /**
     * Index of an accessor with a sparse substitution and without buffer view.
     */
    private static final int SPARSE_ONLY = 2;

    /**
     * Index of an accessor whose sparse values are in another file.
     */
    private static final int SPLIT_SPARSE = 3;

    /**
     * Index of an accessor whose data and sparse substitution are in different files.
     */
    private static final int SPLIT_ACCESSOR = 4;

    /**
     * Index of an accessor whose data is in the second file.
     */
    private static final int SECOND_FILE = 5;

    /**
     * Element replaced by the sparse substitution.
     */
    private static final int REPLACED = 1;

    /**
     * Value written by the sparse substitution.
     */
    private static final float REPLACEMENT = 10.0f;

    /**
     * Values of the first file.
     */
    private static final float[] VALUES = {1.0f, 2.0f, 3.0f};

    /**
     * Values of the second file.
     */
    private static final float[] OTHER_VALUES = {4.0f, 5.0f, 6.0f};

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * File accesses to be closed after each test.
     */
    private final List<AbstractFileAccess> fileAccesses = new ArrayList<>();

    /**
     * Buffers to be closed after each test.
     */
    private GLTFBuffers buffers;

    /**
     * Closes what the test has opened.
     *
     * @throws IOException if a file access cannot be closed.
     */
    @AfterEach
    void close() throws IOException {
        if (buffers != null) {
            buffers.close();
        }
        for (final var fileAccess : fileAccesses) {
            fileAccess.close();
        }
        fileAccesses.clear();
    }

    /**
     * Checks that the data of an accessor is read.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenTypeAndCountMatch_readsValues() throws Exception {
        final var reader = accessors().open(PLAIN, GLTFFormat.TYPE_SCALAR, COUNT);

        assertArrayEquals(VALUES, read(reader));
    }

    /**
     * Checks that an accessor of another type is rejected.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenTypeDiffers_throwsGeometryDataException() throws Exception {
        final var accessors = accessors();

        final var e = assertThrows(GeometryDataException.class,
                () -> accessors.open(PLAIN, GLTFFormat.TYPE_VEC3, COUNT));

        assertEquals("The accessor 0 has type SCALAR instead of VEC3", e.getMessage());
    }

    /**
     * Checks that an accessor with another number of elements is rejected.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenCountDiffers_throwsGeometryDataException() throws Exception {
        final var accessors = accessors();

        final var e = assertThrows(GeometryDataException.class,
                () -> accessors.open(PLAIN, GLTFFormat.TYPE_SCALAR, COUNT + 1));

        assertEquals("The accessor 0 has 3 elements instead of 4", e.getMessage());
    }

    /**
     * Checks that the sparse substitution replaces values of the buffer view.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenSparse_replacesValues() throws Exception {
        final var reader = accessors().open(SPARSE, GLTFFormat.TYPE_SCALAR, COUNT);

        assertArrayEquals(new float[]{VALUES[0], REPLACEMENT, VALUES[2]}, read(reader));
    }

    /**
     * Checks that the sparse substitution of an accessor without buffer view replaces zeros.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenSparseWithoutBufferView_replacesZeros() throws Exception {
        final var reader = accessors().open(SPARSE_ONLY, GLTFFormat.TYPE_SCALAR, COUNT);

        assertArrayEquals(new float[]{0.0f, REPLACEMENT, 0.0f}, read(reader));
    }

    /**
     * Checks that the data of a second file is read.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenDataIsInSecondFile_readsValues() throws Exception {
        final var reader = accessors().open(SECOND_FILE, GLTFFormat.TYPE_SCALAR, COUNT);

        assertArrayEquals(OTHER_VALUES, read(reader));
    }

    /**
     * Checks that the indices and values of a sparse substitution must be in the same file.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenSparseIsInTwoFiles_throwsGeometryDataException() throws Exception {
        final var accessors = accessors();

        assertThrows(GeometryDataException.class,
                () -> accessors.open(SPLIT_SPARSE, GLTFFormat.TYPE_SCALAR, COUNT));
    }

    /**
     * Checks that a sparse substitution must be in the same file as its accessor.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void open_whenSparseIsInAnotherFileThanData_throwsGeometryDataException() throws Exception {
        final var accessors = accessors();

        assertThrows(GeometryDataException.class,
                () -> accessors.open(SPLIT_ACCESSOR, GLTFFormat.TYPE_SCALAR, COUNT));
    }

    /**
     * Checks that there is no reader without accessor.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void openOptional_whenNoIndex_returnsNull() throws Exception {
        assertNull(accessors().openOptional(null, GLTFFormat.TYPE_SCALAR, COUNT));
    }

    /**
     * Checks that an optional accessor that exists is opened.
     *
     * @throws Exception if the files cannot be read.
     */
    @Test
    void openOptional_whenIndex_readsValues() throws Exception {
        final var reader = accessors().openOptional(PLAIN, GLTFFormat.TYPE_SCALAR, COUNT);

        assertArrayEquals(VALUES, read(reader));
    }

    /**
     * Writes a document with two external buffers and creates the opener of its accessors. Each buffer has three
     * floats, a sparse index (with padding) and a sparse value.
     *
     * @return opener of accessors.
     * @throws IOException           if the files cannot be written.
     * @throws GeometryDataException if the document is not valid.
     */
    private GLTFAccessors accessors() throws IOException, GeometryDataException {
        Files.write(tempDir.resolve("first.bin"), buffer(VALUES));
        Files.write(tempDir.resolve("second.bin"), buffer(OTHER_VALUES));
        final var views = "{\"buffer\":0,\"byteLength\":12},{\"buffer\":0,\"byteOffset\":12,\"byteLength\":1},"
                + "{\"buffer\":0,\"byteOffset\":16,\"byteLength\":4},{\"buffer\":1,\"byteLength\":12},"
                + "{\"buffer\":1,\"byteOffset\":16,\"byteLength\":4}";
        final var accessor = "{\"componentType\":5126,\"count\":3,\"type\":\"SCALAR\"";
        final var sparse = ",\"sparse\":{\"count\":1,\"indices\":{\"bufferView\":1,\"componentType\":5121},"
                + "\"values\":{\"bufferView\":";
        final var json = "{\"asset\":{\"version\":\"2.0\"},\"buffers\":["
                + "{\"uri\":\"first.bin\",\"byteLength\":20},{\"uri\":\"second.bin\",\"byteLength\":20}],"
                + "\"bufferViews\":[" + views + "],\"accessors\":["
                + accessor + ",\"bufferView\":0},"
                + accessor + ",\"bufferView\":0" + sparse + "2}}},"
                + accessor + sparse + "2}}},"
                + accessor + sparse + "4}}},"
                + accessor + ",\"bufferView\":3" + sparse + "2}}},"
                + accessor + ",\"bufferView\":3}]}";
        final var file = tempDir.resolve("model.gltf").toFile();
        Files.writeString(file.toPath(), json);
        final var document = GLTFDocument.open(fileAccess(file), file.length());
        buffers = new GLTFBuffers(document, file, this::fileAccess);
        return new GLTFAccessors(document, buffers);
    }

    /**
     * Creates a file access that is closed after the test.
     *
     * @param file file to be read.
     * @return file access.
     * @throws IOException if the file access cannot be created.
     */
    private AbstractFileAccess fileAccess(final File file) throws IOException {
        final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        return fileAccess;
    }

    /**
     * Creates the content of a buffer: the values, the index of the replaced element padded to 4 bytes and the
     * replacement.
     *
     * @param values values.
     * @return bytes.
     */
    private static byte[] buffer(final float[] values) {
        final var result = ByteBuffer.allocate((values.length + 2) * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            result.putFloat(value);
        }
        return result.put((byte) REPLACED).position((values.length + 1) * Float.BYTES).putFloat(REPLACEMENT).array();
    }

    /**
     * Reads all the values of a scalar accessor.
     *
     * @param reader reader of the accessor.
     * @return values.
     * @throws IOException           if the data cannot be read.
     * @throws GeometryDataException if the data is not valid.
     */
    private static float[] read(final GLTFAccessorReader reader) throws IOException, GeometryDataException {
        final var result = new float[COUNT];
        reader.readFloats(0, COUNT, result, 0);
        return result;
    }
}
