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

import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.DecimalParser;
import com.irurueta.geometry.io.internal.core.TextBuffer;
import com.irurueta.geometry.io.internal.stl.STLFormat;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Reads 3D meshes stored in STL (stereolithography) files, in either ASCII or
 * binary format.
 * Data is read in chunks containing a limited number of vertices.
 * <p>
 * Binary files can store a colour for each facet in the attribute bytes of the
 * facet, and a colour or material for the whole object in the 80 byte header
 * (Materialise {@code COLOR=} and {@code MATERIAL=} extensions). Facet colours
 * are returned as RGB values (0-255) in {@link DataChunk#getColorData()}, which
 * stays null in chunks without coloured facets. The colour and material of the
 * header are returned as the {@link DataChunk#getMaterial()} of every chunk.
 */
public class STLReader extends GeometryReader {
    /**
     * Amount of progress variation (1%) used to notify progress.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Default value of the option to merge identical vertices, which is false
     * so vertices are not shared between triangles.
     */
    public static final boolean DEFAULT_MERGE_VERTICES_ENABLED = false;

    /**
     * Iterator in charge of reading file data in chunks.
     */
    private STLReaderIterator readerIterator;

    /**
     * Indicates whether vertices of a chunk with the same position and colour
     * are merged into a single one.
     */
    private boolean mergeVerticesEnabled = DEFAULT_MERGE_VERTICES_ENABLED;

    /**
     * Constructor.
     */
    public STLReader() {
        readerIterator = null;
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public STLReader(final int maxVerticesInChunk) {
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException if an I/O error occurs.
     */
    public STLReader(final File f) throws IOException {
        super(f);
        readerIterator = null;
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public STLReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of reading progress and when
     *                 reading process starts or finishes.
     */
    public STLReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of reading progress and when
     *                           reading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public STLReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to be notified of reading progress and when
     *                 reading process starts or finishes.
     * @throws IOException if an I/O error occurs.
     */
    public STLReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
        readerIterator = null;
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param listener           listener to be notified of reading progress and when
     *                           reading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public STLReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Indicates whether vertices of a chunk with the same position and colour
     * are merged into a single vertex shared by all the triangles using it.
     * By default, this is {@link #DEFAULT_MERGE_VERTICES_ENABLED}.
     * <p>
     * When enabled, the normals of the merged vertices are added up and
     * normalised, so shading becomes smooth across edges instead of flat for
     * each facet. Merging works within each chunk: a vertex repeated in
     * different chunks is not shared between them.
     *
     * @return true if identical vertices are merged, false otherwise.
     */
    public boolean isMergeVerticesEnabled() {
        return mergeVerticesEnabled;
    }

    /**
     * Specifies whether vertices of a chunk with the same position and colour
     * are merged into a single vertex shared by all the triangles using it.
     * When enabled, the normals of the merged vertices are added up and
     * normalised, so shading becomes smooth across edges. Merging works within
     * each chunk.
     *
     * @param mergeVerticesEnabled true to merge identical vertices, false
     *                             otherwise.
     * @throws LockedException if this reader is currently reading a file.
     */
    public void setMergeVerticesEnabled(final boolean mergeVerticesEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.mergeVerticesEnabled = mergeVerticesEnabled;
    }

    /**
     * If reader is ready to start reading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start reading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns mesh format supported by this class, which is {@link GeometryFormat#STL}.
     *
     * @return mesh format supported by this class.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.STL;
    }

    /**
     * Determines if provided file is a valid file that can be read by this
     * reader.
     * A file is valid if it is a binary STL file (its length is at least the
     * one declared by its header) or an ASCII STL file (it starts with
     * {@code solid} and is followed by a facet or the end of the solid).
     * A binary file that declares no triangles is only valid if nothing follows
     * the triangle count, because any file with zeros there would match.
     * The file access is left at the start of the file, so the file can be validated
     * several times and read afterwards.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            return switch (detectVariant()) {
                case BINARY -> declaredBinaryLength() > STLFormat.BINARY_HEADER_SIZE
                        + STLFormat.BINARY_COUNT_SIZE || hasExactBinaryLength();
                case ASCII -> true;
                case NOT_STL -> false;
            };
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Starts the reading process of provided file.
     * This method returns a DataChunkIterator to start the iterative process to
     * read a file in small chunks of data.
     *
     * @return a reader iterator to read the file in a step-by-step process.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();

        // do not leave this reader locked if file cannot be read
        readerIterator = readReleasingLockOnFailure(
                () -> new STLReaderIterator(this));
        readerIterator.setListener(createRestartingIteratorListener());
        return readerIterator;
    }

    /**
     * Returns name for the 3D object.
     *
     * @return name for the 3D object.
     */
    protected String getSolidName() {
        return readerIterator != null ? readerIterator.getSolidName() : null;
    }

    /**
     * Gets number of vertices contained in the file.
     *
     * @return number of vertices contained in the file.
     */
    protected Long getNumberOfVertices() {
        return readerIterator != null ? readerIterator.getNumberOfVertices() : null;
    }


    /**
     * Indicates whether the length of the file is exactly the one declared by
     * its binary header, without trailing bytes.
     * The file access position is undefined after this method returns.
     *
     * @return true if the length matches exactly, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private boolean hasExactBinaryLength() throws IOException {
        return file.length() == declaredBinaryLength();
    }

    /**
     * Detects the variant of the STL file being read.
     * The rules are applied in this order:
     * <ol>
     * <li>file length is exactly the one declared in the binary header
     * (84 + 50 * n bytes): binary, even if the header starts with
     * {@code solid}.</li>
     * <li>file starts with {@code solid} and the first word after the name
     * line is {@code facet} or {@code endsolid}: ASCII.</li>
     * <li>file length is at least the one declared in the binary header:
     * binary (trailing bytes are tolerated).</li>
     * <li>file starts with {@code solid}: ASCII, so corrupt ASCII files fail
     * when they are read.</li>
     * <li>otherwise the file is not an STL file.</li>
     * </ol>
     * The file access position is undefined after this method returns.
     *
     * @return detected variant.
     * @throws IOException if an I/O error occurs.
     */
    private StlVariant detectVariant() throws IOException {
        final var fileLength = file.length();
        final var startsWithSolid = startsWithSolid(fileLength);

        final var expectedLength = declaredBinaryLength();

        if (expectedLength >= 0 && fileLength == expectedLength) {
            return StlVariant.BINARY;
        }
        if (startsWithSolid && asciiBodyFollows()) {
            return StlVariant.ASCII;
        }
        if (expectedLength >= 0 && fileLength >= expectedLength) {
            return StlVariant.BINARY;
        }
        return startsWithSolid ? StlVariant.ASCII : StlVariant.NOT_STL;
    }

    /**
     * Reads the triangle count of the binary header and computes the length
     * that a binary file with that count must have (84 + 50 * n bytes).
     *
     * @return length in bytes, or -1 if the file is too short to have a binary
     * header.
     * @throws IOException if an I/O error occurs.
     */
    private long declaredBinaryLength() throws IOException {
        // never read past the end of short files
        if (file.length() < STLFormat.BINARY_HEADER_SIZE + STLFormat.BINARY_COUNT_SIZE) {
            return -1L;
        }
        fileAccess.seek(STLFormat.BINARY_HEADER_SIZE);
        final var triangles = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
        return STLFormat.declaredBinaryLength(triangles);
    }

    /**
     * Checks whether the file starts with {@code solid} (case-insensitive).
     *
     * @param fileLength length of the file in bytes.
     * @return true if the file starts with the ASCII magic word, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private boolean startsWithSolid(final long fileLength) throws IOException {
        final var magicStartLength = STLReaderIterator.ASCII_START.length();
        if (fileLength < magicStartLength) {
            return false;
        }
        fileAccess.seek(0);
        final var buffer = new byte[magicStartLength];
        if (fileAccess.read(buffer) != magicStartLength) {
            return false;
        }
        return STLReaderIterator.ASCII_START.equalsIgnoreCase(new String(buffer, StandardCharsets.US_ASCII));
    }

    /**
     * Checks whether, after the line containing the solid name, the first word
     * is {@code facet} or {@code endsolid}.
     *
     * @return true if the body of an ASCII solid follows, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private boolean asciiBodyFollows() throws IOException {
        fileAccess.seek(STLReaderIterator.ASCII_START.length());
        if (fileAccess.readLine() == null) {
            return false;
        }
        final var word = readNonEmptyWord();
        return word != null && (word.equalsIgnoreCase(STLReaderIterator.ASCII_FACET)
                || word.equalsIgnoreCase(STLReaderIterator.ASCII_END));
    }

    /**
     * Reads the next word skipping empty ones (line feeds, etc.).
     *
     * @return next word that has been read or null if the end of the file has
     * been reached.
     * @throws IOException if an I/O error occurs.
     */
    private String readNonEmptyWord() throws IOException {
        String word;
        do {
            // ignore empty words
            // (line feeds, etc.)
            word = fileAccess.readWord();
        } while (word != null && word.isEmpty());
        return word;
    }

    /**
     * Reader iterator in charge of reading file data in small chunks.
     * Usually data is divided in chunks small enough that can be directly
     * loaded by graphical layers such as OpenGL (which has a limit of 65535
     * indices when using Vertex Buffer Objects, which increase graphical
     * performance).
     */
    private class STLReaderIterator implements DataChunkIterator {

        /**
         * Constant defining beginning of 3D file.
         */
        public static final String ASCII_START = "solid";

        /**
         * Constant defining end of 3D file.
         */
        public static final String ASCII_END = "endsolid";

        /**
         * Constant defining a face (i.e. triangle or polygon).
         */
        public static final String ASCII_FACET = "facet";

        /**
         * Constant defining a normal.
         */
        public static final String ASCII_NORMAL = "normal";

        /**
         * Constant defining grouping levels.
         */
        public static final String ASCII_OUTER = "outer";

        /**
         * Constant defining a loop that will contain vertices.
         */
        public static final String ASCII_LOOP = "loop";

        /**
         * Constant defining a vertex.
         */
        public static final String ASCII_VERTEX = "vertex";

        /**
         * Constant defining end of loop containing vertices.
         */
        public static final String ASCII_END_LOOP = "endloop";

        /**
         * Constant defining end of 3D face (i.e. triangle or polygon).
         */
        public static final String ASCII_END_FACET = "endfacet";

        /**
         * Constant defining number of vertices in a triangle.
         */
        public static final int VERTICES_PER_TRIANGLE = 3;

        /**
         * Number of coordinates (x, y, z) of a vertex or normal.
         */
        private static final int COORDS_PER_VERTEX = 3;

        /**
         * Mask to read the unsigned value of a byte.
         */
        private static final int BYTE_MASK = 0xff;

        /**
         * Number of colour components (red, green, blue) of a vertex.
         */
        private static final int COLOR_COMPONENTS = 3;

        /**
         * Number of values (3 normal coordinates and 9 vertex coordinates) of
         * a binary triangle.
         */
        private static final int VALUES_PER_TRIANGLE = 12;

        /**
         * Bit of the attribute that tells whether a facet has a colour or not.
         */
        private static final int ATTRIBUTE_COLOR_FLAG = 0x8000;

        /**
         * Mask of a 5 bit colour channel stored in the attribute.
         */
        private static final int ATTRIBUTE_CHANNEL_MASK = 0x1f;

        /**
         * Number of bits of a colour channel stored in the attribute.
         */
        private static final int ATTRIBUTE_CHANNEL_BITS = 5;

        /**
         * Maximum value of a 5 bit colour channel stored in the attribute.
         */
        private static final float ATTRIBUTE_CHANNEL_MAX = 31.0f;

        /**
         * Maximum value of a colour channel.
         */
        private static final float MAX_COLOR_VALUE = 255.0f;

        /**
         * Maximum value of the transparency of a material.
         */
        private static final float MAX_TRANSPARENCY = 100.0f;

        /**
         * Value of a colour channel for white.
         */
        private static final short WHITE = 255;

        /**
         * Token of the header that precedes the colour of the object.
         */
        private static final String HEADER_COLOR = "COLOR=";

        /**
         * Token of the header that precedes the diffuse, specular and ambient
         * colours of the material.
         */
        private static final String HEADER_MATERIAL = "MATERIAL=";

        /**
         * Number of bytes (RGBA) of a colour stored in the header.
         */
        private static final int HEADER_COLOR_SIZE = 4;

        /**
         * Number of colours (diffuse, specular and ambient) stored after the
         * material token of the header.
         */
        private static final int HEADER_MATERIAL_COLORS = 3;

        /**
         * Squared length below which the sum of the normals of a merged vertex
         * is considered to be zero.
         */
        private static final double ZERO_LENGTH_SQUARED = 1e-12;

        /**
         * Reference to reader reading STL file.
         */
        private final STLReader reader;

        /**
         * Latest word read from the body of an ASCII file. It is reused so that no object is created for each word.
         */
        private final TextBuffer wordBuffer = new TextBuffer();

        /**
         * X coordinate of the latest point that has been read.
         */
        private float coordX;

        /**
         * Y coordinate of the latest point that has been read.
         */
        private float coordY;

        /**
         * Z coordinate of the latest point that has been read.
         */
        private float coordZ;

        /**
         * X coordinate of the latest point normal that has been read.
         */
        private float nX;

        /**
         * Y coordinate of the latest point normal that has been read.
         */
        private float nY;

        /**
         * Z coordinate of the latest point normal that has been read.
         */
        private float nZ;

        // coordinates for bounding box in a chunk

        /**
         * X coordinate of the minimum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float minX;

        /**
         * Y coordinate of the minimum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float minY;

        /**
         * Z coordinate of the minimum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float minZ;

        /**
         * X coordinate of the maximum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float maxX;

        /**
         * Y coordinate of the maximum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float maxY;

        /**
         * Z coordinate of the maximum point forming the bounding box in a chunk
         * of data. This value will be updated while the chunk is being filled.
         */
        private float maxZ;

        /**
         * Reference to the listener of this reader iterator. This listener will
         * be notified when the reading process finishes so that resources can
         * be freed.
         */
        private DataChunkIteratorListener listener;

        /**
         * Values (normal and 3 vertices) of the binary triangle being read.
         */
        private final float[] triangleValues = new float[VALUES_PER_TRIANGLE];

        /**
         * Array containing vertices coordinates to be added to current chunk
         * of data.
         */
        private float[] coordsInChunkArray;

        /**
         * Array containing normal coordinates to be added to current chunk of
         * data.
         */
        private float[] normalsInChunkArray;

        /**
         * Array containing the normal of the first facet of each vertex in the
         * chunk. It is only used when merging vertices, to keep a normal when
         * the sum of the normals of a vertex is zero.
         */
        private float[] firstNormalsInChunkArray;

        /**
         * Array containing the colour (red, green, blue) of each vertex in the
         * chunk, or null while no facet in the chunk has a colour.
         */
        private short[] colorsInChunkArray;

        /**
         * Vertices of the chunk by position and colour. It is only used when
         * merging vertices.
         */
        private final Map<VertexKey, Integer> verticesInChunkMap = new HashMap<>();

        /**
         * Colour (red, green, blue) of the object defined in the header, which
         * is used by the facets without colour, or null if the header does not
         * define it.
         */
        private short[] objectColor;

        /**
         * Material defined by the header of the file, or null if it does not
         * define one.
         */
        private Material headerMaterial;

        /**
         * Colour (red, green, blue) of the latest facet that has been read.
         */
        private final short[] facetColor = new short[COLOR_COMPONENTS];

        /**
         * Indicates whether the latest facet that has been read has a colour.
         */
        private boolean facetHasColor;

        /**
         * Array containing indices to be added to current chunk of data. Notice
         * that these indices are not the original indices appearing in the file.
         * Instead, they are indices referring to data in current chunk,
         * accounting for duplicate points, etc. This way, indices in a chunk
         * can be directly used to draw the chunk of data by the graphical layer.
         */
        private int[] indicesInChunkArray;

        /**
         * Number of vertices that fit in the arrays of the chunk. It grows up
         * to the maximum number of vertices allowed in a chunk.
         */
        private int vertexCapacity;

        /**
         * Number of vertices stored in chunk.
         */
        private int verticesInChunk;

        /**
         * Number of indices stored in chunk.
         */
        private int indicesInChunk;

        /**
         * Size of indices stored in chunk.
         */
        private int indicesInChunkSize;

        /**
         * Indicates if file is in ASCII format or in binary format.
         */
        private boolean isAscii;

        /**
         * Indicates number of triangles that are contained in the file (when
         * available).
         */
        private long numberOfTriangles;

        /**
         * Indicates current triangle being read (when available).
         */
        private long currentTriangle;

        /**
         * Contains number of vertices contained in the file.
         */
        private long numberOfVertices;

        /**
         * Indicates when end of file has been reached.
         */
        private boolean endOfFileReached;

        /**
         * Contains name for the 3D object.
         */
        private String solidName;

        /**
         * Name of the solid that will be read in the next chunk, or null if
         * the next chunk belongs to the current solid.
         */
        private String nextSolidName;

        /**
         * Constructor.
         *
         * @param reader reference to reader reading binary file.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         */
        STLReaderIterator(final STLReader reader) throws IOException, GeometryDataException {
            this.reader = reader;
            nX = nY = nZ = 1.0f;
            listener = null;
            coordsInChunkArray = null;
            normalsInChunkArray = null;
            indicesInChunkArray = null;

            verticesInChunk = indicesInChunk = indicesInChunkSize = 0;

            minX = minY = minZ = Float.MAX_VALUE;
            maxX = maxY = maxZ = -Float.MAX_VALUE;

            setFacetWithoutColor();

            isAscii = false;
            numberOfTriangles = currentTriangle = 0;
            endOfFileReached = false;

            numberOfVertices = 0;

            setUp();
        }

        /**
         * Method to set listener of this reader iterator.
         * This listener will be notified when the reading process finishes.
         *
         * @param listener listener of this reader iterator.
         */
        public void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Indicates if there is another chunk of data to be read.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            if (isAscii) {
                return !endOfFileReached;
            } else {
                return currentTriangle < numberOfTriangles;
            }
        }

        /**
         * Reads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {

            if (fileAccess == null) {
                throw new IOException();
            }

            if (!hasNext()) {
                throw new NotAvailableException();
            }

            // do not leave reader locked if file cannot be read
            return readChunkReleasingLockOnFailure(this::readNextChunk);
        }

        /**
         * Returns name for the 3D object.
         *
         * @return name for the 3D object.
         */
        public String getSolidName() {
            return solidName;
        }

        /**
         * Gets number of vertices contained in the file.
         *
         * @return number of vertices contained in the file.
         */
        public long getNumberOfVertices() {
            return numberOfVertices;
        }

        /**
         * Reads next chunk of data.
         *
         * @return next chunk of data.
         * @throws NotAvailableException if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk()
                throws NotAvailableException, GeometryDataException, IOException {
            initChunkArrays();

            if (nextSolidName != null) {
                // a new solid starts in this chunk
                solidName = nextSolidName;
                nextSolidName = null;
            }

            // reset chunk bounding box values
            minX = minY = minZ = Float.MAX_VALUE;
            maxX = maxY = maxZ = -Float.MAX_VALUE;

            // read data until chunk is full
            var endOfChunk = false;
            final var fileLength = file.length();

            final var progressStep = Math.max((long) (PROGRESS_DELTA * fileLength), 1);
            var previousPos = 0L;

            try {
                if (isAscii) {

                    // ascii format
                    asciiLoop:
                    do {
                        // read facet
                        if (!readNonEmptyWordIntoBuffer()) {
                            // undefined word
                            throw new GeometryDataException();
                        }

                        switch (keywordInBuffer()) {
                            case ASCII_FACET -> {
                                // ASCII facets have no colour
                                setFacetWithoutColor();

                                // read normal
                                readKeyword(ASCII_NORMAL);

                                // read 3 normal values
                                nX = readValue();
                                nY = readValue();
                                nZ = readValue();
                            }
                            // next word has to be "loop"
                            case ASCII_OUTER -> readKeyword(ASCII_LOOP);
                            case ASCII_VERTEX -> {
                                // read vertex data
                                coordX = readValue();
                                coordY = readValue();
                                coordZ = readValue();

                                // add coordinates into chunk arrays
                                addNewVertexDataToChunk();

                                // check if chunk is full
                                if (verticesInChunk == reader.getEffectiveMaxVerticesInChunk()) {
                                    // no more vertices can be added to this chunk
                                    skipEndOfFacet();
                                    break asciiLoop;
                                }
                            }
                            case ASCII_END_LOOP, ASCII_END_FACET -> {
                                // check if chunk is full
                                if (isNoRoomForAnotherTriangle()) {
                                    // no more triangles vertices can be added to
                                    // this chunk
                                    skipEndOfFacet();
                                    break asciiLoop;
                                }
                            }
                            case ASCII_END -> {
                                endSolid();
                                break asciiLoop;
                            }
                            default -> {
                                // unexpected word
                                throw new GeometryDataException();
                            }
                        }

                        // compute progress
                        if ((reader.listener != null) && (fileAccess.getPosition() - previousPos) >= progressStep) {
                            previousPos = fileAccess.getPosition();
                            reader.listener.onReadProgressChange(reader,
                                    (float) fileAccess.getPosition() / fileLength);
                        }

                    } while (!endOfFileReached);

                } else {
                    do {
                        // read vertex data (triangle normal, triangle vertices
                        // and two bytes attribute byte count
                        for (var i = 0; i < VALUES_PER_TRIANGLE; i++) {
                            triangleValues[i] = fileAccess.readFloat(EndianType.LITTLE_ENDIAN_TYPE);
                        }

                        // attribute contains the colour of the facet
                        decodeAttribute(fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE));

                        nX = triangleValues[0];
                        nY = triangleValues[1];
                        nZ = triangleValues[2];

                        for (var i = 0; i < VERTICES_PER_TRIANGLE; i++) {
                            coordX = triangleValues[COORDS_PER_VERTEX * (i + 1)];
                            coordY = triangleValues[COORDS_PER_VERTEX * (i + 1) + 1];
                            coordZ = triangleValues[COORDS_PER_VERTEX * (i + 1) + 2];

                            // add coordinates into chunk arrays
                            addNewVertexDataToChunk();
                        }

                        currentTriangle++;

                        // compute progress
                        if ((reader.listener != null) && (fileAccess.getPosition() - previousPos) >= progressStep) {
                            previousPos = fileAccess.getPosition();
                            reader.listener.onReadProgressChange(reader,
                                    (float) fileAccess.getPosition() / fileLength);
                        }

                        if (isNoRoomForAnotherTriangle()) {
                            // no more triangles vertices can be added to this
                            // chunk
                            endOfChunk = true;
                            break;
                        }

                    } while (!fileAccess.isEndOfStream() && currentTriangle < numberOfTriangles);

                    // file ended before all triangles were read
                    if (currentTriangle < numberOfTriangles && !endOfChunk) {
                        throw new GeometryDataException();
                    }
                }
            } catch (final IOException | GeometryDataException e) {
                throw e;
            } catch (final Exception e) {
                throw new GeometryDataException(e);
            }

            // trim arrays to store only needed data
            trimArrays();

            // Instantiate DataChunk with chunk arrays
            final var dataChunk = new DataChunk();

            dataChunk.setVerticesCoordinatesData(coordsInChunkArray);
            dataChunk.setMinX(minX);
            dataChunk.setMinY(minY);
            dataChunk.setMinZ(minZ);
            dataChunk.setMaxX(maxX);
            dataChunk.setMaxY(maxY);
            dataChunk.setMaxZ(maxZ);

            dataChunk.setIndicesData(indicesInChunkArray);

            dataChunk.setNormalsData(normalsInChunkArray);

            if (colorsInChunkArray != null) {
                dataChunk.setColorData(colorsInChunkArray);
                dataChunk.setColorComponents(COLOR_COMPONENTS);
            }
            if (headerMaterial != null) {
                dataChunk.setMaterial(headerMaterial);
            }
            if (solidName != null && !solidName.isEmpty()) {
                dataChunk.setName(solidName);
            }

            if (!hasNext() && listener != null) {
                // notify iterator finished
                listener.onIteratorFinished(this);
            }

            // if no more chunks are available, then close input file access
            if (!hasNext()) {
                fileAccess.close();
            }

            return dataChunk;
        }

        /**
         * Reads the next word skipping empty ones into {@link #wordBuffer}.
         *
         * @return false if the end of the file has been reached, true otherwise.
         * @throws IOException if an I/O error occurs.
         */
        private boolean readNonEmptyWordIntoBuffer() throws IOException {
            do {
                if (!fileAccess.readWordInto(wordBuffer)) {
                    return false;
                }
            } while (wordBuffer.length() == 0);
            return true;
        }

        /**
         * Gets the word in {@link #wordBuffer} in lower case, so that it can be compared with the keywords that
         * can start a statement. No object is created when it is one of them.
         *
         * @return the keyword, an empty string for any other ASCII word, or the lower case text of a word that is
         * not ASCII.
         */
        private String keywordInBuffer() {
            if (!wordBuffer.isAscii()) {
                return wordBuffer.toString().toLowerCase(Locale.ROOT);
            }
            if (isWordInBuffer(ASCII_VERTEX)) {
                return ASCII_VERTEX;
            }
            if (isWordInBuffer(ASCII_FACET)) {
                return ASCII_FACET;
            }
            if (isWordInBuffer(ASCII_OUTER)) {
                return ASCII_OUTER;
            }
            if (isWordInBuffer(ASCII_END_LOOP)) {
                return ASCII_END_LOOP;
            }
            if (isWordInBuffer(ASCII_END_FACET)) {
                return ASCII_END_FACET;
            }
            return isWordInBuffer(ASCII_END) ? ASCII_END : "";
        }

        /**
         * Determines whether the word in {@link #wordBuffer} is the provided keyword, ignoring case.
         *
         * @param keyword keyword made of lower case ASCII letters.
         * @return true if the word is the keyword, false otherwise.
         */
        private boolean isWordInBuffer(final String keyword) {
            if (!wordBuffer.isAscii()) {
                return wordBuffer.toString().equalsIgnoreCase(keyword);
            }

            final var length = wordBuffer.length();
            if (length != keyword.length()) {
                return false;
            }
            final var bytes = wordBuffer.array();
            for (var i = 0; i < length; i++) {
                var character = (char) bytes[i];
                if (character >= 'A' && character <= 'Z') {
                    character += 'a' - 'A';
                }
                if (character != keyword.charAt(i)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Reads the next word, which must be the provided keyword, ignoring case.
         *
         * @param keyword expected keyword made of lower case ASCII letters.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if there are no more words or the next one is not the keyword.
         */
        private void readKeyword(final String keyword) throws IOException, GeometryDataException {
            if (!readNonEmptyWordIntoBuffer() || !isWordInBuffer(keyword)) {
                throw new GeometryDataException();
            }
        }

        /**
         * Reads the next word as a coordinate of a vertex or normal, with the result of
         * {@link Float#parseFloat(String)}.
         *
         * @return value that has been read.
         * @throws IOException           if an I/O error occurs.
         * @throws NumberFormatException if the word is not a number.
         * @throws NullPointerException  if the end of the file has been reached.
         */
        private float readValue() throws IOException {
            if (!readNonEmptyWordIntoBuffer()) {
                // there are no more words, so this reads null and fails
                return Float.parseFloat(readNonEmptyWord());
            }
            return DecimalParser.parseFloat(wordBuffer.array(), 0, wordBuffer.length());
        }

        /**
         * Ends the solid whose {@code endsolid} word has just been read: looks for another solid, which will be read in
         * a new chunk, or flags the end of the file.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void endSolid() throws IOException {
            skipRestOfLine();
            final var next = readSolidName();
            if (next == null) {
                endOfFileReached = true;
            } else {
                openSolid(next, false);
            }
        }

        /**
         * Skips the words that end a facet once the chunk is full. If no more facets follow, the solid is also ended,
         * so that no chunk without vertices is returned afterwards.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void skipEndOfFacet() throws IOException {
            long wordPosition;
            String word;
            do {
                wordPosition = fileAccess.getPosition();
                word = readNonEmptyWord();
            } while (ASCII_END_LOOP.equalsIgnoreCase(word) || ASCII_END_FACET.equalsIgnoreCase(word));

            if (ASCII_END.equalsIgnoreCase(word)) {
                endSolid();
            } else {
                // word belongs to the next chunk (or file is truncated, which will be detected when reading it)
                fileAccess.seek(wordPosition);
            }
        }

        /**
         * Initializes arrays forming current chunk of data.
         */
        private void initChunkArrays() {
            vertexCapacity = ChunkArrays.initialCapacity(reader.getEffectiveMaxVerticesInChunk());
            coordsInChunkArray = new float[vertexCapacity * VERTICES_PER_TRIANGLE];
            normalsInChunkArray = new float[vertexCapacity * VERTICES_PER_TRIANGLE];
            indicesInChunkArray = new int[vertexCapacity];
            colorsInChunkArray = null;
            verticesInChunkMap.clear();
            if (reader.mergeVerticesEnabled) {
                firstNormalsInChunkArray = new float[vertexCapacity * VERTICES_PER_TRIANGLE];
            }

            verticesInChunk = indicesInChunk = 0;
            indicesInChunkSize = vertexCapacity;
        }

        /**
         * Indicates whether the chunk cannot hold another triangle, either
         * because of the maximum number of vertices allowed in a chunk or
         * because its indices would exceed the maximum length of a Java array.
         *
         * @return true if the chunk must be closed, false otherwise.
         */
        private boolean isNoRoomForAnotherTriangle() {
            return (long) verticesInChunk + VERTICES_PER_TRIANGLE >= reader.getEffectiveMaxVerticesInChunk()
                    || (long) indicesInChunk + VERTICES_PER_TRIANGLE >= ChunkArrays.MAX_ARRAY_LENGTH;
        }

        /**
         * Makes sure the arrays of vertices can hold one more vertex, growing
         * them together when needed.
         *
         * @throws GeometryDataException if the chunk cannot hold more vertices.
         */
        private void ensureVertexCapacity() throws GeometryDataException {
            if (verticesInChunk < vertexCapacity) {
                return;
            }

            final var newCapacity = ChunkArrays.grow(vertexCapacity, (long) verticesInChunk + 1,
                    reader.getEffectiveMaxVerticesInChunk());
            final var newElems = newCapacity * VERTICES_PER_TRIANGLE;
            coordsInChunkArray = Arrays.copyOf(coordsInChunkArray, newElems);
            normalsInChunkArray = Arrays.copyOf(normalsInChunkArray, newElems);
            if (firstNormalsInChunkArray != null) {
                firstNormalsInChunkArray = Arrays.copyOf(firstNormalsInChunkArray, newElems);
            }
            if (colorsInChunkArray != null) {
                colorsInChunkArray = Arrays.copyOf(colorsInChunkArray, newCapacity * COLOR_COMPONENTS);
            }
            vertexCapacity = newCapacity;
        }

        /**
         * Adds data of last vertex being read to current chunk of data. When
         * merging vertices, a vertex with the same position and colour that is
         * already in the chunk is reused and the normal of the facet is added
         * to its normal. Otherwise a new vertex is added.
         *
         * @throws GeometryDataException if the chunk cannot hold more vertices.
         */
        private void addNewVertexDataToChunk() throws GeometryDataException {
            if (facetHasColor && colorsInChunkArray == null) {
                // first coloured facet of the chunk: previous vertices use the
                // colour of facets without colour
                colorsInChunkArray = new short[vertexCapacity * COLOR_COMPONENTS];
                for (var i = 0; i < verticesInChunk; i++) {
                    storeColor(i, colorOfFacetWithoutColor());
                }
            }

            if (!reader.mergeVerticesEnabled) {
                addVertexToChunk();
                return;
            }

            final var color = facetHasColor ? facetColor : colorOfFacetWithoutColor();
            final var key = VertexKey.of(coordX, coordY, coordZ, color);
            final var existing = verticesInChunkMap.get(key);
            if (existing == null) {
                verticesInChunkMap.put(key, verticesInChunk);
                addVertexToChunk();
            } else {
                final var pos = COORDS_PER_VERTEX * existing;
                normalsInChunkArray[pos] += nX;
                normalsInChunkArray[pos + 1] += nY;
                normalsInChunkArray[pos + 2] += nZ;
                addIndexToChunk(existing);
            }
        }

        /**
         * Colour of the facets that have no colour.
         *
         * @return colour (red, green, blue) of the facets without colour.
         */
        private short[] colorOfFacetWithoutColor() {
            return objectColor != null ? objectColor : new short[]{WHITE, WHITE, WHITE};
        }

        /**
         * Stores a colour of a vertex in the colour array of the chunk.
         *
         * @param vertex vertex index in the chunk.
         * @param color  colour (red, green, blue) to be stored.
         */
        private void storeColor(final int vertex, final short[] color) {
            System.arraycopy(color, 0, colorsInChunkArray, COLOR_COMPONENTS * vertex, COLOR_COMPONENTS);
        }

        /**
         * Marks the latest facet as a facet without colour.
         */
        private void setFacetWithoutColor() {
            facetHasColor = false;
        }

        /**
         * Decodes the colour of a binary facet from its attribute bytes.
         * Files with the object colour in the header (Materialise) use bit 15
         * as 0 for a facet with colour and store red, green and blue from the
         * lowest bits. Other files (VisCAM, SolidView) use bit 15 as 1 for a
         * facet with colour and store blue, green and red from the lowest bits.
         *
         * @param attribute unsigned attribute bytes of the facet.
         */
        private void decodeAttribute(final int attribute) {
            final var flag = (attribute & ATTRIBUTE_COLOR_FLAG) != 0;
            final var materialise = objectColor != null;
            facetHasColor = materialise != flag;
            if (!facetHasColor) {
                return;
            }

            final var low = scaleChannel(attribute & ATTRIBUTE_CHANNEL_MASK);
            final var middle = scaleChannel((attribute >> ATTRIBUTE_CHANNEL_BITS) & ATTRIBUTE_CHANNEL_MASK);
            final var high = scaleChannel((attribute >> (2 * ATTRIBUTE_CHANNEL_BITS)) & ATTRIBUTE_CHANNEL_MASK);
            facetColor[0] = materialise ? low : high;
            facetColor[1] = middle;
            facetColor[2] = materialise ? high : low;
        }

        /**
         * Scales a 5 bit colour channel to the range 0-255.
         *
         * @param value 5 bit value.
         * @return scaled value.
         */
        private static short scaleChannel(final int value) {
            return (short) Math.round(value * MAX_COLOR_VALUE / ATTRIBUTE_CHANNEL_MAX);
        }

        /**
         * Adds data of last vertex being read to current chunk of data as a
         * new vertex.
         *
         * @throws GeometryDataException if the chunk cannot hold more vertices.
         */
        private void addVertexToChunk() throws GeometryDataException {
            ensureVertexCapacity();
            var pos = COORDS_PER_VERTEX * verticesInChunk;

            coordsInChunkArray[pos] = coordX;
            normalsInChunkArray[pos] = nX;

            pos++;

            coordsInChunkArray[pos] = coordY;
            normalsInChunkArray[pos] = nY;

            pos++;

            coordsInChunkArray[pos] = coordZ;
            normalsInChunkArray[pos] = nZ;

            if (reader.mergeVerticesEnabled) {
                final var firstPos = COORDS_PER_VERTEX * verticesInChunk;
                firstNormalsInChunkArray[firstPos] = nX;
                firstNormalsInChunkArray[firstPos + 1] = nY;
                firstNormalsInChunkArray[firstPos + 2] = nZ;
            }

            if (colorsInChunkArray != null) {
                storeColor(verticesInChunk, facetHasColor ? facetColor : colorOfFacetWithoutColor());
            }

            // update bounding box values
            if (coordX < minX) {
                minX = coordX;
            }
            if (coordY < minY) {
                minY = coordY;
            }
            if (coordZ < minZ) {
                minZ = coordZ;
            }

            if (coordX > maxX) {
                maxX = coordX;
            }
            if (coordY > maxY) {
                maxY = coordY;
            }
            if (coordZ > maxZ) {
                maxZ = coordZ;
            }

            addIndexToChunk(verticesInChunk);
            verticesInChunk++;
        }

        /**
         * Adds an index to the current chunk of data.
         *
         * @param index index of a vertex in the chunk.
         * @throws GeometryDataException if the chunk cannot hold more indices.
         */
        private void addIndexToChunk(final int index) throws GeometryDataException {
            // if arrays of indices become full, we need to resize them
            if (indicesInChunk >= indicesInChunkSize) {
                increaseIndicesArraySize();
            }
            indicesInChunkArray[indicesInChunk] = index;
            indicesInChunk++;
        }

        /**
         * Normalises the sum of the normals of the merged vertices of the
         * chunk. When the sum is zero the normal of the first facet is kept.
         */
        private void normalizeMergedNormals() {
            for (var i = 0; i < verticesInChunk; i++) {
                final var pos = COORDS_PER_VERTEX * i;
                final var x = normalsInChunkArray[pos];
                final var y = normalsInChunkArray[pos + 1];
                final var z = normalsInChunkArray[pos + 2];
                final var lengthSquared = (double) x * x + (double) y * y + (double) z * z;
                if (lengthSquared <= ZERO_LENGTH_SQUARED) {
                    System.arraycopy(firstNormalsInChunkArray, pos, normalsInChunkArray, pos, COORDS_PER_VERTEX);
                } else {
                    final var length = (float) Math.sqrt(lengthSquared);
                    normalsInChunkArray[pos] = x / length;
                    normalsInChunkArray[pos + 1] = y / length;
                    normalsInChunkArray[pos + 2] = z / length;
                }
            }
        }

        /**
         * Increases size of arrays of data. This method is called when needed.
         *
         * @throws GeometryDataException if the array of indices cannot grow more.
         */
        private void increaseIndicesArraySize() throws GeometryDataException {
            final var newIndicesInChunkSize = ChunkArrays.grow(indicesInChunkSize, (long) indicesInChunk + 1,
                    ChunkArrays.MAX_ARRAY_LENGTH);

            // set new array and new size
            indicesInChunkArray = Arrays.copyOf(indicesInChunkArray, newIndicesInChunkSize);
            indicesInChunkSize = newIndicesInChunkSize;
        }

        /**
         * Trims arrays of data to reduce size of arrays to fit chunk data. This
         * method is called just before copying data to chunk being returned.
         */
        private void trimArrays() {
            if (reader.mergeVerticesEnabled) {
                normalizeMergedNormals();
                firstNormalsInChunkArray = null;
            }
            verticesInChunkMap.clear();

            if (verticesInChunk > 0) {
                final var elems = verticesInChunk * VERTICES_PER_TRIANGLE;

                final var newCoordsInChunkArray = new float[elems];
                final var newNormalsInChunkArray = new float[elems];

                // copy contents of old arrays
                System.arraycopy(coordsInChunkArray, 0, newCoordsInChunkArray, 0, elems);
                System.arraycopy(normalsInChunkArray, 0, newNormalsInChunkArray, 0, elems);

                // set new arrays
                coordsInChunkArray = newCoordsInChunkArray;
                normalsInChunkArray = newNormalsInChunkArray;

                if (colorsInChunkArray != null) {
                    final var newColorsInChunkArray = new short[verticesInChunk * COLOR_COMPONENTS];
                    System.arraycopy(colorsInChunkArray, 0, newColorsInChunkArray, 0, newColorsInChunkArray.length);
                    colorsInChunkArray = newColorsInChunkArray;
                }
            } else {
                // allow garbage collection
                coordsInChunkArray = null;
                normalsInChunkArray = null;
                colorsInChunkArray = null;
            }

            if (indicesInChunk > 0) {
                final var newIndicesInChunkArray = new int[indicesInChunk];
                System.arraycopy(indicesInChunkArray, 0, newIndicesInChunkArray, 0, indicesInChunk);

                // set new array
                indicesInChunkArray = newIndicesInChunkArray;
            } else {
                // allow garbage collection
                indicesInChunkArray = null;
            }
        }

        /**
         * Setups reader iterator. This method is called when constructing
         * this iterator.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if data is corrupted or cannot be understood.
         */
        private void setUp() throws IOException, GeometryDataException {
            // determine whether the file is in ascii or binary format
            final var variant = detectVariant();
            if (variant == StlVariant.NOT_STL) {
                throw new GeometryDataException();
            }

            isAscii = variant == StlVariant.ASCII;
            if (isAscii) {
                fileAccess.seek(ASCII_START.length());
                if (fileAccess.isEndOfStream()) {
                    throw new GeometryDataException();
                }
                // read name of first solid and skip it if it is empty and
                // other solids follow
                openSolid(readNameOfCurrentLine(), true);
                solidName = nextSolidName;
                nextSolidName = null;
            } else {
                // Binary format (always is in little endian form)

                // header can define the colour and material of the object
                fileAccess.seek(0);
                final var header = new byte[STLFormat.BINARY_HEADER_SIZE];
                if (fileAccess.read(header) != STLFormat.BINARY_HEADER_SIZE) {
                    throw new GeometryDataException();
                }
                parseHeader(header);

                // read number of triangles after the 80 byte header (detection
                // already checked that all declared triangles fit in the file)
                fileAccess.seek(STLFormat.BINARY_HEADER_SIZE);
                numberOfTriangles = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
                numberOfVertices = VERTICES_PER_TRIANGLE * numberOfTriangles;
            }
        }

        /**
         * Parses the colour and material that the 80 byte header of a binary
         * file can define. The {@code COLOR=} token is followed by 4 bytes
         * (red, green, blue and alpha) and the {@code MATERIAL=} token is
         * followed by 3 groups of 4 bytes (diffuse, specular and ambient
         * red, green, blue and alpha). Values that do not fit in the header
         * are ignored. The alpha of the colour (255 is opaque) is converted to the
         * 0-100 transparency of the material (0 is opaque).
         *
         * @param header bytes of the header.
         */
        private void parseHeader(final byte[] header) {
            final var colorStart = indexOfToken(header, HEADER_COLOR, HEADER_COLOR_SIZE);
            if (colorStart >= 0) {
                objectColor = new short[]{unsigned(header[colorStart]), unsigned(header[colorStart + 1]),
                        unsigned(header[colorStart + 2])};
                headerMaterial = new Material();
                headerMaterial.setDiffuseColor(objectColor[0], objectColor[1], objectColor[2]);
                // alpha is opacity (255 is opaque), while transparency 0 is opaque
                headerMaterial.setTransparency((short) Math.round(
                        (MAX_COLOR_VALUE - unsigned(header[colorStart + COLOR_COMPONENTS]))
                                * MAX_TRANSPARENCY / MAX_COLOR_VALUE));
            }

            final var materialStart = indexOfToken(header, HEADER_MATERIAL,
                    HEADER_MATERIAL_COLORS * HEADER_COLOR_SIZE);
            if (materialStart >= 0) {
                if (headerMaterial == null) {
                    headerMaterial = new Material();
                }
                headerMaterial.setDiffuseColor(unsigned(header[materialStart]),
                        unsigned(header[materialStart + 1]), unsigned(header[materialStart + 2]));
                final var specular = materialStart + HEADER_COLOR_SIZE;
                headerMaterial.setSpecularColor(unsigned(header[specular]), unsigned(header[specular + 1]),
                        unsigned(header[specular + 2]));
                final var ambient = specular + HEADER_COLOR_SIZE;
                headerMaterial.setAmbientColor(unsigned(header[ambient]), unsigned(header[ambient + 1]),
                        unsigned(header[ambient + 2]));
            }
        }

        /**
         * Finds a token in the header followed by enough bytes for its value.
         *
         * @param header     bytes of the header.
         * @param token      token to be found.
         * @param valueSize  number of bytes that must follow the token.
         * @return index of the first byte after the token, or -1 if the token
         * is not found or its value does not fit in the header.
         */
        private static int indexOfToken(final byte[] header, final String token, final int valueSize) {
            final var bytes = token.getBytes(StandardCharsets.US_ASCII);
            for (var i = 0; i + bytes.length + valueSize <= header.length; i++) {
                var found = true;
                for (var j = 0; j < bytes.length && found; j++) {
                    found = header[i + j] == bytes[j];
                }
                if (found) {
                    return i + bytes.length;
                }
            }
            return -1;
        }

        /**
         * Converts a byte to its unsigned value.
         *
         * @param value byte value.
         * @return unsigned value.
         */
        private static short unsigned(final byte value) {
            return (short) (value & BYTE_MASK);
        }

        /**
         * Reads the name of a solid from the rest of the current line.
         *
         * @return name of the solid or an empty string if there is none.
         * @throws IOException if an I/O error occurs.
         */
        private String readNameOfCurrentLine() throws IOException {
            final var line = fileAccess.readLine();
            return line != null ? line.strip() : "";
        }

        /**
         * Indicates whether the separator consumed by the last word read was a
         * line end, so the rest of the line has already been consumed.
         *
         * @return true if the last word read ended its line, false otherwise.
         * @throws IOException if an I/O error occurs.
         */
        private boolean lastWordEndedLine() throws IOException {
            final var position = fileAccess.getPosition();
            if (position == 0) {
                return false;
            }
            fileAccess.seek(position - 1);
            final var b = fileAccess.read();
            return b == '\n' || b == '\r';
        }

        /**
         * Skips the remaining of the line of the last word that has been read.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void skipRestOfLine() throws IOException {
            if (!lastWordEndedLine()) {
                fileAccess.readLine();
            }
        }

        /**
         * Reads the header of a solid if the next word is {@code solid}.
         *
         * @return name of the solid, or null if there are no more solids.
         * @throws IOException if an I/O error occurs.
         */
        private String readSolidName() throws IOException {
            final var word = readNonEmptyWord();
            if (word == null || !word.equalsIgnoreCase(ASCII_START)) {
                return null;
            }
            return lastWordEndedLine() ? "" : readNameOfCurrentLine();
        }

        /**
         * Prepares the reading of a solid whose header has just been read.
         * Empty solids are skipped when another solid follows them. When no
         * more solids follow and {@code keepLastEmpty} is false the end of
         * file is flagged, otherwise the last empty solid is kept so a single
         * empty chunk is returned for it.
         * Name of the solid to be read is stored in {@code nextSolidName} and
         * the file access is left at the start of its body.
         *
         * @param name          name of the solid whose header has been read.
         * @param keepLastEmpty true to keep an empty solid when it is the last one.
         * @throws IOException if an I/O error occurs.
         */
        private void openSolid(final String name, final boolean keepLastEmpty) throws IOException {
            var current = name;
            while (true) {
                final var bodyStart = fileAccess.getPosition();
                final var word = readNonEmptyWord();
                if (word == null || !word.equalsIgnoreCase(ASCII_END)) {
                    // solid has contents (or is corrupt, which will be
                    // detected when reading it)
                    fileAccess.seek(bodyStart);
                    break;
                }

                // empty solid
                skipRestOfLine();
                final var next = readSolidName();
                if (next == null) {
                    if (keepLastEmpty) {
                        fileAccess.seek(bodyStart);
                    } else {
                        endOfFileReached = true;
                        current = null;
                    }
                    break;
                }
                current = next;
            }
            nextSolidName = current;
        }
    }

    /**
     * Key identifying a vertex of a chunk by position and colour when merging
     * vertices.
     *
     * @param x     x coordinate.
     * @param y     y coordinate.
     * @param z     z coordinate.
     * @param color packed red, green and blue values.
     */
    private record VertexKey(float x, float y, float z, int color) {

        /**
         * Bits to shift the red channel when packing a colour.
         */
        private static final int RED_SHIFT = 16;

        /**
         * Bits to shift the green channel when packing a colour.
         */
        private static final int GREEN_SHIFT = 8;

        /**
         * Creates a key. Negative zero is treated as zero, since both
         * represent the same position.
         *
         * @param x     x coordinate.
         * @param y     y coordinate.
         * @param z     z coordinate.
         * @param color colour (red, green, blue) of the vertex.
         * @return key.
         */
        static VertexKey of(final float x, final float y, final float z, final short[] color) {
            // adding zero turns negative zero into zero
            return new VertexKey(x + 0.0f, y + 0.0f, z + 0.0f,
                    (color[0] << RED_SHIFT) | (color[1] << GREEN_SHIFT) | color[2]);
        }
    }

    /**
     * Variants of files that can be detected.
     */
    private enum StlVariant {
        /**
         * Binary STL file.
         */
        BINARY,

        /**
         * ASCII STL file.
         */
        ASCII,

        /**
         * File is not an STL file.
         */
        NOT_STL
    }
}
