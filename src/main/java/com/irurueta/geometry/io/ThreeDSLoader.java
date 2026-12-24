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
package com.irurueta.geometry.io;

import com.irurueta.geometry.io.internal.threeds.ThreeDSChunkBuilder;
import com.irurueta.geometry.io.internal.threeds.ThreeDSChunkReader;
import com.irurueta.geometry.io.internal.threeds.ThreeDSFormat;
import com.irurueta.geometry.io.internal.threeds.ThreeDSMaterialDecoder;
import com.irurueta.geometry.io.internal.threeds.ThreeDSMesh;
import com.irurueta.geometry.io.internal.threeds.ThreeDSMeshReader;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads 3D meshes and materials stored in 3DS files of Autodesk 3D Studio.
 * Data is loaded in chunks containing a limited number of vertices.
 * <p>
 * A 3DS file is a tree of chunks, each one made of an identifier (16 bits), a size (32 bits, header included) and its
 * content, all little endian. The subset that is read is: the materials ({@code MAT_ENTRY}: name, ambient, diffuse
 * and specular colours, shininess, transparency, two sided flag and the file name of the texture map, returned as the
 * diffuse texture map of a {@link ThreeDSMaterial}) and the triangle meshes ({@code N_TRI_OBJECT}: points, texture
 * coordinates, faces, material groups, smoothing groups and the mesh matrix of each named object). The keyframer
 * ({@code KFDATA}: hierarchy, pivots and animation), cameras, lights, texture maps other than the diffuse one, scale,
 * offset and tiling of maps, {@code MASTER_SCALE}, objects without faces and unknown chunks are skipped.
 * <p>
 * Rules followed when reading:
 * <ul>
 * <li>One chunk is returned for each object and material, split again when it exceeds the maximum number of vertices
 * in a chunk. The name of the object is the name of its chunks. A face listed in several material groups takes the
 * last one, and a group that names an unknown material gives chunks without material. When several materials share
 * a name, the first one is used.</li>
 * <li>Normals are computed from the smoothing groups: each corner receives the area weighted sum of the normals of
 * the faces that share its position and a smoothing group with its face. A face without smoothing group is flat.</li>
 * <li>Coordinates are returned as stored (world space, Z up, in the units of the file): {@code MASTER_SCALE} is not
 * applied. When the determinant of the mesh matrix is negative (a mirrored object), its vertices are reflected through
 * the plane of the local Y and Z axes of the object, as lib3ds, MeshLab and Assimp do. Texture coordinates are not
 * flipped, because 3DS has the origin at the bottom as this library. They are used only when there is one for each
 * point.</li>
 * <li>Shininess {@code s} (0 to 1) is stored as the specular coefficient {@code 2^(10 s)} and transparency as the
 * percentage of the file (0 opaque, 100 transparent). Names are decoded as ISO-8859-1.</li>
 * <li>Texture maps are referred to by file name, as in PLY: the diffuse texture map of the material has the name
 * stored in the file, and writers request the image from their listener or find it next to the source file.</li>
 * </ul>
 * Limits of the format: an object has at most 65535 vertices and 65535 faces, so each object is processed in memory
 * and the heap never grows with the size of the file. Only the materials and one object are kept at any time. Only the
 * first {@code MDATA} chunk of the file is read. A malformed chunk (smaller than its header, ending after its parent,
 * truncated or with a face index out of range) is a {@link GeometryDataException}.
 */
public class ThreeDSLoader extends GeometryLoader {

    /**
     * Amount of progress variation (1%) used to notify progress.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Iterator in charge of loading file data in chunks.
     */
    private ThreeDSLoaderIterator loaderIterator;

    /**
     * Materials of the last load, in file order.
     */
    private List<ThreeDSMaterial> materials = List.of();

    /**
     * Constructor.
     */
    public ThreeDSLoader() {
        loaderIterator = null;
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public ThreeDSLoader(final int maxVerticesInChunk) {
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public ThreeDSLoader(final File f) throws IOException {
        super(f);
        loaderIterator = null;
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public ThreeDSLoader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     */
    public ThreeDSLoader(final GeometryLoaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of loading progress and when
     *                           loading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public ThreeDSLoader(final GeometryLoaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     * @throws IOException if an I/O error occurs.
     */
    public ThreeDSLoader(final File f, final GeometryLoaderListener listener) throws IOException {
        super(f, listener);
        loaderIterator = null;
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param listener           listener to be notified of loading progress and when
     *                           loading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public ThreeDSLoader(final File f, final GeometryLoaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        loaderIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * If loader is ready to start loading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start loading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns mesh format supported by this class, which is {@link GeometryFormat#THREE_DS}.
     *
     * @return mesh format supported by this class.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.THREE_DS;
    }

    /**
     * Determines if provided file is a valid file that can be read by this loader.
     * A file is valid if it starts with a {@code M3DMAGIC} chunk that fits in the file and, when it has room for a
     * child, whose first child is a version, a mesh data or a keyframer chunk. A file without mesh data is valid and
     * loads no chunks. The file access is left at the start of the file, so the file can be validated several times and
     * loaded afterwards.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            final var head = new byte[ThreeDSFormat.HEAD_SIZE];
            fileAccess.seek(0);
            final var length = Math.max(fileAccess.read(head, 0, ThreeDSFormat.HEAD_SIZE), 0);
            return ThreeDSFormat.isThreeDSHead(head, length, file.length());
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Starts the loading process of provided file.
     * This method returns a DataChunkIterator to start the iterative process to
     * load a file in small chunks of data.
     *
     * @return a loader iterator to read the file in a step-by-step process.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    @Override
    public DataChunkIterator load() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareLoading();

        // do not leave this loader locked if file cannot be loaded
        loaderIterator = loadReleasingLockOnFailure(this::createIterator);
        loaderIterator.setListener(createRestartingIteratorListener());
        if (!loaderIterator.hasNext()) {
            // nothing to iterate (no objects with faces), so loading is over
            loaderIterator.finish();
        }
        return loaderIterator;
    }

    /**
     * Gets the materials of the last load that have a diffuse texture map.
     *
     * @return materials with texture, empty before loading.
     */
    @Override
    List<Material> getTextureMaterials() {
        final var result = new ArrayList<Material>();
        for (final var material : materials) {
            if (material.getDiffuseTextureMap() != null) {
                result.add(material);
            }
        }
        return result;
    }

    /**
     * Reads the materials of the file and creates the iterator over its objects.
     *
     * @return iterator.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file data is corrupt or cannot be understood.
     */
    private ThreeDSLoaderIterator createIterator() throws IOException, GeometryDataException {
        final var fileLength = file.length();
        fileAccess.seek(0);
        final var root = ThreeDSChunkReader.readChild(fileAccess, fileLength);
        if (root.getChunkId() != ThreeDSChunk.M3DMAGIC) {
            throw new GeometryDataException("File does not start with a 3DS main chunk");
        }

        final var loadedMaterials = new ArrayList<ThreeDSMaterial>();
        var dataStart = -1L;
        var dataEnd = -1L;
        final var rootEnd = root.getEndStreamPosition();
        while (dataStart < 0 && fileAccess.getPosition() < rootEnd) {
            final var child = ThreeDSChunkReader.readChild(fileAccess, rootEnd);
            if (child.getChunkId() == ThreeDSChunk.MDATA) {
                dataStart = fileAccess.getPosition();
                dataEnd = child.getEndStreamPosition();
                readMaterials(dataEnd, loadedMaterials);
            }
            ThreeDSChunkReader.skip(fileAccess, child);
        }
        if (dataStart < 0) {
            dataStart = dataEnd = 0;
        }
        materials = loadedMaterials;
        return new ThreeDSLoaderIterator(this, fileLength, dataStart, dataEnd);
    }

    /**
     * Reads every material of the mesh data chunk, leaving the file access at the end of the chunk.
     *
     * @param dataEnd  end of the mesh data chunk.
     * @param produced list where materials are added in file order.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file data is corrupt or cannot be understood.
     */
    private void readMaterials(final long dataEnd, final List<ThreeDSMaterial> produced)
            throws IOException, GeometryDataException {
        while (fileAccess.getPosition() < dataEnd) {
            final var child = ThreeDSChunkReader.readChild(fileAccess, dataEnd);
            if (child.getChunkId() == ThreeDSChunk.MAT_ENTRY) {
                produced.add(ThreeDSMaterialDecoder.read(fileAccess, child, produced.size()));
            }
            ThreeDSChunkReader.skip(fileAccess, child);
        }
    }

    /**
     * Iterator that reads the objects of the file one by one and returns their chunks.
     */
    private static class ThreeDSLoaderIterator implements DataChunkIterator {

        /**
         * Reference to loader loading the file.
         */
        private final ThreeDSLoader loader;

        /**
         * Length of the file in bytes.
         */
        private final long fileLength;

        /**
         * End of the mesh data chunk.
         */
        private final long dataEnd;

        /**
         * Index of each material by name.
         */
        private final Map<String, Integer> materialIndices = new HashMap<>();

        /**
         * Reader of the meshes.
         */
        private final ThreeDSMeshReader meshReader = new ThreeDSMeshReader();

        /**
         * Mesh being converted into chunks.
         */
        private final ThreeDSMesh mesh = new ThreeDSMesh();

        /**
         * Builder of chunks.
         */
        private final ThreeDSChunkBuilder builder;

        /**
         * Position of the next child of the mesh data chunk to be read.
         */
        private long childPosition;

        /**
         * Progress last notified.
         */
        private float lastProgress;

        /**
         * Listener notified when the iterator finishes.
         */
        private DataChunkIteratorListener listener;

        /**
         * Constructor. It prepares the first chunk.
         *
         * @param loader     loader loading the file.
         * @param fileLength length of the file in bytes.
         * @param dataStart  start of the children of the mesh data chunk.
         * @param dataEnd    end of the mesh data chunk.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         */
        ThreeDSLoaderIterator(final ThreeDSLoader loader, final long fileLength, final long dataStart,
                              final long dataEnd) throws IOException, GeometryDataException {
            this.loader = loader;
            this.fileLength = fileLength;
            this.dataEnd = dataEnd;
            childPosition = dataStart;
            builder = new ThreeDSChunkBuilder(loader.getEffectiveMaxVerticesInChunk());
            for (var i = 0; i < loader.materials.size(); i++) {
                final var name = loader.materials.get(i).getMaterialName();
                if (name != null) {
                    materialIndices.putIfAbsent(name, i);
                }
            }
            prepareNext();
        }

        /**
         * Sets the listener notified when the iterator finishes.
         *
         * @param listener listener to be set.
         */
        public void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Indicates if there is another chunk of data to be loaded.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return builder.hasNext();
        }

        /**
         * Loads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (loader.fileAccess == null) {
                throw new IOException();
            }
            if (!hasNext()) {
                throw new NotAvailableException();
            }
            return loader.readReleasingLockOnFailure(this::readNextChunk);
        }

        /**
         * Notifies that the iterator finished and closes the file access.
         *
         * @throws IOException if an I/O error occurs.
         */
        void finish() throws IOException {
            if (listener != null) {
                listener.onIteratorFinished(this);
            }
            loader.fileAccess.close();
        }

        /**
         * Builds the next chunk, prepares the following one and notifies progress and the end.
         *
         * @return chunk.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         */
        private DataChunk readNextChunk() throws IOException, GeometryDataException {
            final var chunk = builder.next();
            if (!builder.hasNext()) {
                prepareNext();
            }

            final var finished = !builder.hasNext();
            if (loader.listener != null) {
                final var progress = finished ? 1.0f : (float) loader.fileAccess.getPosition() / fileLength;
                if (finished || (progress < 1.0f && progress - lastProgress >= PROGRESS_DELTA)) {
                    lastProgress = progress;
                    loader.listener.onLoadProgressChange(loader, progress);
                }
            }
            if (finished) {
                finish();
            }
            return chunk;
        }

        /**
         * Reads objects until one has faces and its chunks are ready, or the end of the mesh data is reached.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         */
        private void prepareNext() throws IOException, GeometryDataException {
            final var fileAccess = loader.fileAccess;
            while (childPosition < dataEnd) {
                fileAccess.seek(childPosition);
                final var child = ThreeDSChunkReader.readChild(fileAccess, dataEnd);
                childPosition = child.getEndStreamPosition();
                if (child.getChunkId() == ThreeDSChunk.NAMED_OBJECT
                        && readObject(fileAccess, child)) {
                    return;
                }
            }
        }

        /**
         * Reads a named object.
         *
         * @param fileAccess file access positioned after the header of the object.
         * @param object the {@code NAMED_OBJECT} chunk.
         * @return true if the object has a triangle mesh with faces, whose chunks are ready.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         */
        private boolean readObject(final AbstractFileAccess fileAccess, final ThreeDSChunk object)
                throws IOException, GeometryDataException {
            final var name = ThreeDSChunkReader.readName(fileAccess, object.getEndStreamPosition());
            final var end = object.getEndStreamPosition();
            while (fileAccess.getPosition() < end) {
                final var child = ThreeDSChunkReader.readChild(fileAccess, end);
                if (child.getChunkId() == ThreeDSChunk.N_TRI_OBJECT) {
                    if (meshReader.read(fileAccess, child, name, materialIndices, mesh)) {
                        builder.start(mesh, loader.materials);
                        return true;
                    }
                    return false;
                }
                ThreeDSChunkReader.skip(fileAccess, child);
            }
            return false;
        }
    }
}
