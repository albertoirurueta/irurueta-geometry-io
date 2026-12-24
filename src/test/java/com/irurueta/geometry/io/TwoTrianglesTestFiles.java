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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Creates files of every format with two triangles, and loaders that return each triangle in its own chunk, so tests
 * can interrupt a loading that has chunks left to read.
 */
final class TwoTrianglesTestFiles {

    /**
     * Lines of the OBJ file.
     */
    private static final String[] OBJ_LINES = {"v 0 0 0", "v 1 0 0", "v 0 1 0", "v 1 1 0", "f 1 2 3", "f 2 4 3"};

    /**
     * Lines of the PLY file.
     */
    private static final String[] PLY_LINES = {"ply", "format ascii 1.0", "element vertex 4", "property float x",
            "property float y", "property float z", "element face 2", "property list uchar int vertex_indices",
            "end_header", "0 0 0", "1 0 0", "0 1 0", "1 1 0", "3 0 1 2", "3 1 3 2"};

    /**
     * Lines of the ASCII STL file.
     */
    private static final String[] STL_LINES = {"solid mesh", "facet normal 0 0 1", "outer loop", "vertex 0 0 0",
            "vertex 1 0 0", "vertex 0 1 0", "endloop", "endfacet", "facet normal 0 0 1", "outer loop", "vertex 1 0 0",
            "vertex 1 1 0", "vertex 0 1 0", "endloop", "endfacet", "endsolid mesh"};

    /**
     * Limit of vertices that fits one triangle in a chunk, but not two.
     */
    private static final int ONE_TRIANGLE_LIMIT = 5;

    /**
     * Constructor.
     */
    private TwoTrianglesTestFiles() {
    }

    /**
     * Creates a file with two triangles.
     *
     * @param folder    folder where the file is created.
     * @param extension extension of the file, which is also its format: obj, ply, stl or bin.
     * @return created file.
     * @throws IOException           if an I/O error occurs.
     * @throws LockedException       never, as nothing is locked.
     * @throws GeometryDataException if the mesh cannot be loaded.
     * @throws NotReadyException     never, as the writer is ready.
     */
    static File create(final Path folder, final String extension) throws IOException, LockedException,
            GeometryDataException, NotReadyException {
        final var path = folder.resolve("triangles." + extension);
        switch (extension) {
            case "obj" -> Files.write(path, Arrays.asList(OBJ_LINES));
            case "ply" -> Files.write(path, Arrays.asList(PLY_LINES));
            case "stl" -> Files.write(path, Arrays.asList(STL_LINES));
            default -> {
                try (final var reader = createReader(create(folder, "obj"))) {
                    new BinaryWriter(reader, path.toFile()).write();
                }
            }
        }
        return path.toFile();
    }

    /**
     * Creates a loader that returns each triangle in its own chunk.
     *
     * @param file file to be loaded.
     * @return created loader.
     * @throws IOException           if an I/O error occurs.
     * @throws LockedException       never, as the loader is not locked.
     * @throws GeometryDataException if the format is not recognised.
     */
    static GeometryReader createReader(final File file) throws IOException, LockedException, GeometryDataException {
        final var reader = GeometryReader.create(file);
        reader.setMaxVerticesInChunk(ONE_TRIANGLE_LIMIT);
        return reader;
    }
}
