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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * Loads 3D meshes stored in COLLADA files ({@code .dae}, versions 1.4 and 1.5). Data is loaded in chunks containing a
 * limited number of vertices.
 * <p>
 * The geometries, materials (effects), textures and the visual scene are read, and the scene graph is flattened: the
 * transforms of the nodes are applied to the coordinates of each instance. Animations, cameras, lights, morphs and
 * skinning (a skinned mesh is read in its bind shape) are not read.
 * <p>
 * Coordinates are returned as stored, with no change of units or up axis: {@link #getMetersPerUnit()} and
 * {@link #getUpAxis()} give the units and the up axis that the document declares, once it has been loaded. Textures are
 * referred to by file name: the diffuse texture map of a material has the name stored in the document, and writers
 * request the image from their listener or find it next to the source file.
 * <p>
 * Each geometry is staged in temporary storage out of the heap when it is read, so bounded memory is used whatever the
 * size of the file.
 */
public class COLLADALoader extends AbstractStagedLoader {

    /**
     * Number of bytes of the start of the file that are used to validate it.
     */
    static final int HEAD_SIZE = 4096;

    /**
     * Shift that gives the limit of the memory of the staging of primitives.
     */
    private static final int BUFFER_SHIFT = 22;

    /**
     * Limit of the memory of the staging of primitives, in integers.
     */
    private static final long MAX_BUFFERED_INTS = 1L << BUFFER_SHIFT;

    /**
     * Name of the root element of a COLLADA document.
     */
    private static final String ROOT = "COLLADA";

    /**
     * Size of a unit in meters that is assumed when the document does not say.
     */
    private static final double DEFAULT_METERS_PER_UNIT = 1.0;

    /**
     * Size in meters of a unit of the document.
     */
    private double metersPerUnit = DEFAULT_METERS_PER_UNIT;

    /**
     * Up axis of the document.
     */
    private COLLADAUpAxis upAxis = COLLADAUpAxis.Y;

    /**
     * Constructor.
     */
    public COLLADALoader() {
        super();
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
    public COLLADALoader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public COLLADALoader(final File f) throws IOException {
        super(f);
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
    public COLLADALoader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     */
    public COLLADALoader(final GeometryLoaderListener listener) {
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
    public COLLADALoader(final GeometryLoaderListener listener, final int maxVerticesInChunk) {
        super(listener);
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
    public COLLADALoader(final File f, final GeometryLoaderListener listener) throws IOException {
        super(f, listener);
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
    public COLLADALoader(final File f, final GeometryLoaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Gets the format of the loaded file.
     *
     * @return {@link GeometryFormat#COLLADA}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.COLLADA;
    }

    /**
     * Determines if provided file is a valid file that can be read by this loader.
     * A file is valid if its root element is {@code COLLADA}. The reader is left at the start of the file, so the file
     * can be validated several times and loaded afterwards.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            final var head = new byte[HEAD_SIZE];
            reader.seek(0);
            final var length = Math.max(reader.read(head, 0, HEAD_SIZE), 0);
            return isColladaHead(head, length);
        } finally {
            reader.seek(0);
        }
    }

    /**
     * Gets the size of a unit of the loaded document, in meters. Coordinates are not scaled by it.
     *
     * @return meters per unit, 1 if the document does not say or before loading a file.
     */
    public double getMetersPerUnit() {
        return metersPerUnit;
    }

    /**
     * Gets the up axis of the loaded document. Coordinates are not rotated by it.
     *
     * @return up axis, {@link COLLADAUpAxis#Y} if the document does not say or before loading a file.
     */
    public COLLADAUpAxis getUpAxis() {
        return upAxis;
    }

    /**
     * Indicates whether leading bytes of a file are those of a COLLADA document: an XML document whose root element is
     * {@code COLLADA}.
     *
     * @param head   leading bytes of the file.
     * @param length number of valid bytes in {@code head}.
     * @return true if the bytes are those of a COLLADA document, false otherwise.
     */
    static boolean isColladaHead(final byte[] head, final int length) {
        return ROOT.equals(XmlHeads.rootName(Arrays.copyOf(head, length)));
    }

    /**
     * Reads the file into a staged scene.
     *
     * @param progress reports the progress of the staging.
     * @return staged scene, which the caller must close.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if file is corrupted or cannot be interpreted.
     */
    @Override
    StagedScene stage(final Progress progress) throws IOException, LoaderException {
        metersPerUnit = DEFAULT_METERS_PER_UNIT;
        upAxis = COLLADAUpAxis.Y;
        final var colladaReader = new COLLADASceneReader(MAX_BUFFERED_INTS);
        try (var in = progress.wrap(Files.newInputStream(file.toPath()), file.length())) {
            final var scene = colladaReader.read(in);
            metersPerUnit = colladaReader.getMetersPerUnit();
            upAxis = COLLADAUpAxis.of(colladaReader.getUpAxis());
            return scene;
        }
    }
}
