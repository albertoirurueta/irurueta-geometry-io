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
package com.irurueta.geometry.io.internal.vtk;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.NumberTokenizer;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.XmlReaders;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Parser of VTK XML {@code PolyData} files ({@code .vtp}) that fills a {@link MeshStager}. Each {@code Piece} is a
 * mesh of its own. The {@code DataArray} elements may be {@code ascii}, {@code binary} (base64 inside the element)
 * or {@code appended} (in the {@code AppendedData} element, {@code raw} or {@code base64}), uncompressed or
 * compressed with {@code vtkZLibDataCompressor}, with {@code UInt32} (default) or {@code UInt64} headers and any
 * byte order.
 * <p>
 * Raw appended data is not valid XML, so the file is scanned once for {@code <AppendedData} and the XML parser
 * (StAX, through {@link XmlReaders}) only gets the bytes before it. Appended arrays are read at their offsets with
 * positional reads, so they may be in any order. Arrays are decoded as a stream by {@link VTKXmlDecoder}, so memory
 * does not depend on the size of the arrays.
 * <p>
 * Mapping: points are the positions; {@code Verts}, {@code Lines}, {@code Polys} and {@code Strips} are points,
 * segments, polygons and triangles (see {@link VTKXmlCells}); points that no cell uses are returned only when the
 * piece has no cells at all (a point cloud). The arrays of {@code PointData} are: the normals (3 components named
 * by the {@code Normals} attribute), the texture coordinates (named by {@code TCoords}, the first 2 components), the
 * colours (a {@code UInt8} array of 3 or 4 components that is the active {@code Scalars} or is named {@code RGB},
 * {@code RGBA} or {@code Colors} ignoring case) and extra attributes with their name and components (arrays of
 * another type than the numeric ones, such as strings, are skipped). {@code CellData} and {@code FieldData} are
 * skipped. A missing {@code byte_order} is little endian.
 */
public final class VTKXmlParser {

    /**
     * Name of the root element.
     */
    private static final String ROOT = "VTKFile";

    /**
     * Name of the element {@code Piece}.
     */
    private static final String PIECE = "Piece";

    /**
     * Name of the element {@code DataArray}.
     */
    private static final String DATA_ARRAY = "DataArray";

    /**
     * Name of the element {@code PointData}.
     */
    private static final String POINT_DATA = "PointData";

    /**
     * Name of the element {@code Points}.
     */
    private static final String POINTS = "Points";

    /**
     * Name of the element {@code CellData}.
     */
    private static final String CELL_DATA = "CellData";

    /**
     * Name of the element {@code FieldData}.
     */
    private static final String FIELD_DATA = "FieldData";

    /**
     * Name of the element {@code Verts}.
     */
    private static final String VERTS = "Verts";

    /**
     * Name of the element {@code Lines}.
     */
    private static final String LINES = "Lines";

    /**
     * Name of the element {@code Strips}.
     */
    private static final String STRIPS = "Strips";

    /**
     * Name of the element {@code Polys}.
     */
    private static final String POLYS = "Polys";

    /**
     * Name of the element {@code PolyData}.
     */
    private static final String POLY_DATA = "PolyData";

    /**
     * Name of the array with the offsets of the cells.
     */
    private static final String OFFSETS_NAME = "offsets";

    /**
     * Name of the array with the connectivity of the cells.
     */
    private static final String CONNECTIVITY_NAME = "connectivity";

    /**
     * Name of the attribute with the type.
     */
    private static final String TYPE_ATTRIBUTE = "type";

    /**
     * Start of the message of an invalid offset.
     */
    private static final String INVALID_OFFSET = "invalid offset ";

    /**
     * Start of the message of an invalid number of components.
     */
    private static final String INVALID_COMPONENTS = "invalid NumberOfComponents ";

    /**
     * Start of the messages about an array.
     */
    private static final String THE_ARRAY = "the array ";

    /**
     * Name of the element of the appended data.
     */
    private static final String APPENDED = "AppendedData";

    /**
     * Characters of the start of the appended data element.
     */
    private static final byte[] APPENDED_START = ("<" + APPENDED).getBytes(StandardCharsets.US_ASCII);

    /**
     * Shift that gives the size of the buffers that read the file.
     */
    private static final int BUFFER_SHIFT = 16;

    /**
     * Shift that gives the maximum size of the tag of the appended data.
     */
    private static final int TAG_SHIFT = 13;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * Size of the buffers that read the file.
     */
    private static final int BUFFER_SIZE = 1 << BUFFER_SHIFT;

    /**
     * Maximum number of bytes of the tag of the appended data and white space after it.
     */
    private static final int TAG_LIMIT = 1 << TAG_SHIFT;

    /**
     * Key of the group of primitives.
     */
    private static final Integer KEY = 0;

    /**
     * Number of components of the positions and normals.
     */
    private static final int VECTOR_COMPONENTS = 3;

    /**
     * Number of components of texture coordinates.
     */
    private static final int TEXTURE_COMPONENTS = 2;

    /**
     * Number of components of colors with alpha.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Value of an opaque alpha.
     */
    private static final int OPAQUE = 255;

    /**
     * Stager that receives the meshes.
     */
    private final MeshStager<Integer> stager;

    /**
     * Constructor.
     *
     * @param stager stager that receives the meshes.
     */
    public VTKXmlParser(final MeshStager<Integer> stager) {
        this.stager = stager;
    }

    /**
     * Reads a file.
     *
     * @param file file to be read.
     * @return the staged meshes, one for each non empty piece. The caller must close them.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is not a valid {@code PolyData} file or uses features that are not
     *                               supported (another compressor, for example). No file is left open or staged.
     */
    public List<StagedMesh<Integer>> read(final File file) throws IOException, GeometryDataException {
        final var meshes = new ArrayList<StagedMesh<Integer>>();
        try (var channel = FileChannel.open(file.toPath(), StandardOpenOption.READ)) {
            final var layout = locate(channel);
            new Session(channel, layout, meshes).run();
            return meshes;
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            for (final var mesh : meshes) {
                mesh.close();
            }
            stager.close();
            throw e;
        }
    }

    /**
     * Scans the file for the appended data.
     *
     * @param channel channel of the file.
     * @return layout of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the appended data element is malformed.
     */
    private static Layout locate(final FileChannel channel) throws IOException, GeometryDataException {
        final var size = channel.size();
        final var buffer = ByteBuffer.allocate(BUFFER_SIZE);
        var position = 0L;
        var matched = 0;
        while (position < size) {
            buffer.clear();
            final var n = channel.read(buffer, position);
            if (n <= 0) {
                break;
            }
            final var bytes = buffer.array();
            for (var i = 0; i < n; i++) {
                final var b = bytes[i];
                if (b == APPENDED_START[matched]) {
                    matched++;
                    if (matched == APPENDED_START.length) {
                        return parseAppendedTag(channel, position + i + 1 - APPENDED_START.length);
                    }
                } else {
                    matched = b == APPENDED_START[0] ? 1 : 0;
                }
            }
            position += n;
        }
        return new Layout(size, -1, false);
    }

    /**
     * Reads the tag of the appended data.
     *
     * @param channel channel of the file.
     * @param start   position of the {@code <}.
     * @return layout of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the tag is malformed.
     */
    private static Layout parseAppendedTag(final FileChannel channel, final long start) throws IOException,
            GeometryDataException {
        final var buffer = ByteBuffer.allocate(TAG_LIMIT);
        final var n = channel.read(buffer, start);
        final var text = new String(buffer.array(), 0, Math.max(n, 0), StandardCharsets.ISO_8859_1);
        final var close = text.indexOf('>');
        if (close < 0) {
            throw new GeometryDataException("the AppendedData element is malformed");
        }
        final var tag = text.substring(0, close);
        var i = close + 1;
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        if (i >= text.length() || text.charAt(i) != '_') {
            throw new GeometryDataException("the appended data does not start with an underscore");
        }
        return new Layout(start, start + i + 1, tag.contains("base64"));
    }

    /**
     * Layout of the file.
     *
     * @param headLength length of the part of the file that is XML.
     * @param dataStart  position where appended data starts, after the underscore, or -1 if there is none.
     * @param base64     true if appended data is encoded in base64.
     */
    private record Layout(long headLength, long dataStart, boolean base64) {
    }

    /**
     * Kinds of arrays that the sinks of tuples build.
     */
    private enum Mode {
        /**
         * Positions.
         */
        POSITION,
        /**
         * Normals.
         */
        NORMAL,
        /**
         * Texture coordinates.
         */
        TEXTURE,
        /**
         * Colors.
         */
        COLOR,
        /**
         * Extra attribute.
         */
        ATTRIBUTE
    }

    /**
     * Stream over the first bytes of a file, read with positional reads.
     */
    private static final class BoundedStream extends InputStream {

        /**
         * Channel of the file.
         */
        private final FileChannel channel;

        /**
         * Number of bytes that can be read.
         */
        private final long limit;

        /**
         * Single byte buffer.
         */
        private final byte[] single = new byte[1];

        /**
         * Position of the next byte.
         */
        private long position;

        /**
         * Constructor.
         *
         * @param channel channel of the file.
         * @param limit   number of bytes that can be read.
         */
        BoundedStream(final FileChannel channel, final long limit) {
            this.channel = channel;
            this.limit = limit;
        }

        @Override
        public int read() throws IOException {
            final var n = read(single, 0, 1);
            return n < 0 ? -1 : single[0] & BYTE_MASK;
        }

        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException {
            if (len == 0) {
                return 0;
            }
            if (position >= limit) {
                return -1;
            }
            final var n = (int) Math.min(len, limit - position);
            final var read = channel.read(ByteBuffer.wrap(b, off, n), position);
            if (read > 0) {
                position += read;
            }
            return read;
        }
    }

    /**
     * Sink of the tuples of an array that go to the stager.
     */
    private final class TupleSink implements VTKXmlDecoder.Sink {

        /**
         * What the tuples are.
         */
        private final Mode mode;

        /**
         * Name of the array, for attributes.
         */
        private final String name;

        /**
         * Number of components.
         */
        private final int components;

        /**
         * Number of tuples expected, or -1 if it is unknown.
         */
        private final long expected;

        /**
         * Piece of the array.
         */
        private final Session session;

        /**
         * Components of the tuple being read.
         */
        private final float[] tuple;

        /**
         * Number of components read of the tuple.
         */
        private int filled;

        /**
         * Number of tuples read.
         */
        private long count;

        /**
         * Constructor.
         *
         * @param session    session that owns the array.
         * @param mode       what the tuples are.
         * @param name       name, for attributes.
         * @param components number of components.
         * @param expected   number of tuples expected, or -1.
         */
        TupleSink(final Session session, final Mode mode, final String name, final int components,
                  final long expected) {
            this.session = session;
            this.mode = mode;
            this.name = name;
            this.components = components;
            this.expected = expected;
            this.tuple = new float[components];
        }

        @Override
        public void value(final double value) throws IOException {
            tuple[filled++] = (float) value;
            if (filled == components) {
                filled = 0;
                count++;
                switch (mode) {
                    case POSITION -> stager.addPosition(tuple[0], tuple[1], tuple[2]);
                    case NORMAL -> stager.addNormal(tuple[0], tuple[1], tuple[2]);
                    case TEXTURE -> stager.addTextureCoordinate(tuple[0], tuple[1]);
                    case COLOR -> stager.addColor((int) tuple[0], (int) tuple[1], (int) tuple[2],
                            components == RGBA_COMPONENTS ? (int) tuple[VECTOR_COMPONENTS] : OPAQUE);
                    default -> stager.addAttribute(name, tuple);
                }
            }
        }

        @Override
        public void end() throws GeometryDataException {
            if (filled != 0) {
                throw new GeometryDataException(THE_ARRAY + name + " ends inside a tuple");
            }
            if (expected >= 0 && count != expected) {
                throw new GeometryDataException(THE_ARRAY + name + " has " + count + " tuples instead of " + expected);
            }
            session.pointArrayEnded(mode, count);
        }
    }

    /**
     * Converts the numbers of ascii text to values of a sink.
     */
    private static final class AsciiAdapter implements NumberTokenizer.Sink {

        /**
         * Receiver of the values.
         */
        private final VTKXmlDecoder.Sink sink;

        /**
         * Constructor.
         *
         * @param sink receiver of the values.
         */
        AsciiAdapter(final VTKXmlDecoder.Sink sink) {
            this.sink = sink;
        }

        @Override
        public void onLong(final long value) throws GeometryDataException {
            onDouble(value);
        }

        @Override
        public void onDouble(final double value) throws GeometryDataException {
            try {
                sink.value(value);
            } catch (final IOException e) {
                throw new GeometryDataException(e);
            }
        }
    }

    /**
     * State of the reading of one file.
     */
    private final class Session {

        /**
         * Channel of the file.
         */
        private final FileChannel channel;

        /**
         * Layout of the file.
         */
        private final Layout layout;

        /**
         * Meshes that were read.
         */
        private final List<StagedMesh<Integer>> meshes;

        /**
         * Names of the attributes of the piece.
         */
        private final Set<String> attributeNames = new HashSet<>();

        /**
         * Number of tuples of each array of points of the piece.
         */
        private final List<Long> pointArrayCounts = new ArrayList<>();

        /**
         * Buffer of text.
         */
        private final char[] text = new char[BUFFER_SIZE];

        /**
         * Byte order of the binary data.
         */
        private ByteOrder byteOrder = ByteOrder.LITTLE_ENDIAN;

        /**
         * True if headers of binary data have 8 bytes.
         */
        private boolean longHeader;

        /**
         * True if binary data is compressed.
         */
        private boolean compressed;

        /**
         * True after the root element.
         */
        private boolean rootFound;

        /**
         * True after the end of the poly data.
         */
        private boolean finished;

        /**
         * True while a piece is being read.
         */
        private boolean inPiece;

        /**
         * Name of the section being read, or null.
         */
        private String section;

        /**
         * Number of points declared by the piece, or -1.
         */
        private long numberOfPoints;

        /**
         * Number of positions read.
         */
        private long positionCount;

        /**
         * Name of the array of normals.
         */
        private String normalsName;

        /**
         * Name of the array of texture coordinates.
         */
        private String textureName;

        /**
         * Name of the active scalars.
         */
        private String scalarsName;

        /**
         * True if the stager has normals.
         */
        private boolean hasNormals;

        /**
         * True if the stager has texture coordinates.
         */
        private boolean hasTexture;

        /**
         * True if the stager has colors.
         */
        private boolean hasColors;

        /**
         * True if the piece has cells.
         */
        private boolean hasCells;

        /**
         * Number of arrays found in the piece, to name those without a name.
         */
        private int arrayCount;

        /**
         * Cells of the section being read.
         */
        private VTKXmlCells cells;

        /**
         * Depth of the elements nested in the array that is being read.
         */
        private int nested;

        /**
         * Tokenizer of the ascii array being read.
         */
        private NumberTokenizer tokenizer;

        /**
         * Sink of the ascii array being read.
         */
        private VTKXmlDecoder.Sink asciiSink;

        /**
         * Decoder of the inline binary array being read.
         */
        private VTKXmlDecoder decoder;

        /**
         * Constructor.
         *
         * @param channel channel of the file.
         * @param layout  layout of the file.
         * @param meshes  list where meshes are added.
         */
        Session(final FileChannel channel, final Layout layout, final List<StagedMesh<Integer>> meshes) {
            this.channel = channel;
            this.layout = layout;
            this.meshes = meshes;
        }

        /**
         * Reads the XML.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is not valid.
         */
        void run() throws IOException, GeometryDataException {
            XMLStreamReader reader = null;
            try {
                reader = XmlReaders.newReader(new BoundedStream(channel, layout.headLength()));
                while (!finished && reader.hasNext()) {
                    switch (reader.next()) {
                        case XMLStreamConstants.START_ELEMENT -> start(reader);
                        case XMLStreamConstants.END_ELEMENT -> end(reader.getLocalName());
                        case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE ->
                                characters(reader);
                        default -> {
                            // nothing to do
                        }
                    }
                }
            } catch (final XMLStreamException e) {
                throw new GeometryDataException("the file is not a valid VTK XML file: " + e.getMessage(), e);
            } finally {
                closeQuietly(reader);
                if (cells != null) {
                    cells.close();
                }
            }
            if (!finished) {
                throw new GeometryDataException("the file does not have a PolyData element");
            }
        }

        /**
         * Called when an array of points ends, to check that all of them have the same number of tuples.
         *
         * @param mode  what the array is.
         * @param count number of tuples.
         */
        void pointArrayEnded(final Mode mode, final long count) {
            if (mode == Mode.POSITION) {
                positionCount = count;
            } else {
                pointArrayCounts.add(count);
            }
        }

        /**
         * Handles the start of an element.
         *
         * @param reader reader.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the element is not valid.
         */
        private void start(final XMLStreamReader reader) throws IOException, GeometryDataException {
            if (tokenizer != null || decoder != null) {
                nested++;
                return;
            }
            final var name = reader.getLocalName();
            if (!rootFound) {
                if (!ROOT.equals(name)) {
                    throw new GeometryDataException("the root element is " + name + " instead of " + ROOT);
                }
                rootFound = true;
                configure(reader);
                return;
            }
            switch (name) {
                case PIECE -> beginPiece(reader);
                case DATA_ARRAY -> {
                    if (inPiece) {
                        beginArray(reader);
                    }
                }
                case POINT_DATA -> {
                    section = name;
                    normalsName = reader.getAttributeValue(null, "Normals");
                    textureName = reader.getAttributeValue(null, "TCoords");
                    scalarsName = reader.getAttributeValue(null, "Scalars");
                }
                case POINTS, CELL_DATA, FIELD_DATA -> section = name;
                case VERTS, LINES, STRIPS, POLYS -> {
                    section = name;
                    if (inPiece) {
                        cells = new VTKXmlCells(kindOf(name), stager);
                    }
                }
                default -> {
                    // not used
                }
            }
        }

        /**
         * Handles the end of an element.
         *
         * @param name name of the element.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the element is not valid.
         */
        private void end(final String name) throws IOException, GeometryDataException {
            if (nested > 0) {
                nested--;
                return;
            }
            switch (name) {
                case DATA_ARRAY -> endArray();
                case PIECE -> endPiece();
                case VERTS, LINES, STRIPS, POLYS -> {
                    if (cells != null) {
                        final var emitted = cells.getCells();
                        final var done = cells;
                        cells = null;
                        done.finish();
                        hasCells |= emitted > 0;
                    }
                    section = null;
                }
                case POINTS, POINT_DATA, CELL_DATA, FIELD_DATA -> section = null;
                case POLY_DATA -> finished = true;
                default -> {
                    // not used
                }
            }
        }

        /**
         * Gets the kind of cells of a section.
         *
         * @param name name of the element of the section.
         * @return kind of cells.
         */
        private VTKXmlCells.Kind kindOf(final String name) {
            return switch (name) {
                case VERTS -> VTKXmlCells.Kind.VERTS;
                case LINES -> VTKXmlCells.Kind.LINES;
                case STRIPS -> VTKXmlCells.Kind.STRIPS;
                default -> VTKXmlCells.Kind.POLYS;
            };
        }

        /**
         * Reads the attributes of the root element.
         *
         * @param reader reader.
         * @throws GeometryDataException if the file is not a supported {@code PolyData} file.
         */
        private void configure(final XMLStreamReader reader) throws GeometryDataException {
            final var type = reader.getAttributeValue(null, TYPE_ATTRIBUTE);
            if (!POLY_DATA.equals(type)) {
                throw new GeometryDataException("the VTK XML data set " + type + " is not supported, only PolyData");
            }
            final var order = reader.getAttributeValue(null, "byte_order");
            if (order == null || "LittleEndian".equals(order)) {
                byteOrder = ByteOrder.LITTLE_ENDIAN;
            } else if ("BigEndian".equals(order)) {
                byteOrder = ByteOrder.BIG_ENDIAN;
            } else {
                throw new GeometryDataException("unknown byte order " + order);
            }
            final var header = reader.getAttributeValue(null, "header_type");
            if (header == null || "UInt32".equals(header)) {
                longHeader = false;
            } else if ("UInt64".equals(header)) {
                longHeader = true;
            } else {
                throw new GeometryDataException("unsupported header type " + header);
            }
            final var compressor = reader.getAttributeValue(null, "compressor");
            if (compressor != null && !compressor.isEmpty() && !VTKXmlDecoder.ZLIB_COMPRESSOR.equals(compressor)) {
                throw new GeometryDataException("the compressor " + compressor + " is not supported, only "
                        + VTKXmlDecoder.ZLIB_COMPRESSOR);
            }
            compressed = compressor != null && !compressor.isEmpty();
        }

        /**
         * Starts a piece.
         *
         * @param reader reader.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the attributes are not valid.
         */
        private void beginPiece(final XMLStreamReader reader) throws IOException, GeometryDataException {
            final var points = reader.getAttributeValue(null, "NumberOfPoints");
            try {
                numberOfPoints = points == null ? -1 : Long.parseLong(points.trim());
            } catch (final NumberFormatException e) {
                throw new GeometryDataException("invalid NumberOfPoints " + points, e);
            }
            stager.beginMesh(null, 1);
            inPiece = true;
            positionCount = 0;
            hasNormals = false;
            hasTexture = false;
            hasColors = false;
            hasCells = false;
            arrayCount = 0;
            attributeNames.clear();
            pointArrayCounts.clear();
        }

        /**
         * Finishes a piece and stages its mesh.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the piece is not valid.
         */
        private void endPiece() throws IOException, GeometryDataException {
            if (!inPiece) {
                return;
            }
            inPiece = false;
            for (final var count : pointArrayCounts) {
                if (count != positionCount) {
                    throw new GeometryDataException("an array of the points has " + count + " tuples but there are "
                            + positionCount + " points");
                }
            }
            if (!hasCells) {
                final var corner = new int[1];
                for (var i = 0L; i < positionCount; i++) {
                    corner[0] = (int) i;
                    stager.addPoint(KEY, corner);
                }
            }
            final var mesh = stager.endMesh();
            if (positionCount == 0) {
                mesh.close();
            } else {
                meshes.add(mesh);
            }
        }

        /**
         * Starts a {@code DataArray}: creates its sink and, when its data is appended, reads it.
         *
         * @param reader reader.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the array is not valid.
         */
        private void beginArray(final XMLStreamReader reader) throws IOException, GeometryDataException {
            arrayCount++;
            final var typeName = reader.getAttributeValue(null, TYPE_ATTRIBUTE);
            final var type = VTKXmlDecoder.Type.of(typeName);
            final var name = reader.getAttributeValue(null, "Name");
            final var componentsText = reader.getAttributeValue(null, "NumberOfComponents");
            final int components;
            try {
                components = componentsText == null ? 1 : Integer.parseInt(componentsText.trim());
            } catch (final NumberFormatException e) {
                throw new GeometryDataException(INVALID_COMPONENTS + componentsText, e);
            }
            if (components < 1) {
                throw new GeometryDataException(INVALID_COMPONENTS + componentsText);
            }
            final var sink = createSink(typeName, type, name, components);
            if (sink == null) {
                return;
            }
            final var format = reader.getAttributeValue(null, "format");
            if ("ascii".equals(format)) {
                asciiSink = sink;
                tokenizer = new NumberTokenizer(new AsciiAdapter(sink), false);
            } else if ("binary".equals(format)) {
                decoder = new VTKXmlDecoder(sink, type, byteOrder, longHeader, compressed);
            } else if ("appended".equals(format)) {
                readAppended(new VTKXmlDecoder(sink, type, byteOrder, longHeader, compressed),
                        reader.getAttributeValue(null, "offset"));
            } else {
                throw new GeometryDataException("unknown format " + format + " of the array " + name);
            }
        }

        /**
         * Finishes the {@code DataArray} that is being read.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the array is not valid.
         */
        private void endArray() throws IOException, GeometryDataException {
            if (tokenizer != null) {
                final var done = tokenizer;
                final var sink = asciiSink;
                tokenizer = null;
                asciiSink = null;
                done.end();
                sink.end();
            } else if (decoder != null) {
                final var done = decoder;
                decoder = null;
                done.end();
            }
        }

        /**
         * Handles text inside an element.
         *
         * @param reader reader.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the text is not valid.
         * @throws XMLStreamException    if the XML cannot be read.
         */
        private void characters(final XMLStreamReader reader) throws IOException, GeometryDataException,
                XMLStreamException {
            if (nested > 0 || (tokenizer == null && decoder == null)) {
                return;
            }
            final var length = reader.getTextLength();
            var start = 0;
            while (start < length) {
                final var n = reader.getTextCharacters(start, text, 0, Math.min(text.length, length - start));
                if (n <= 0) {
                    break;
                }
                if (tokenizer != null) {
                    tokenizer.accept(text, 0, n);
                } else {
                    decoder.acceptBase64(text, 0, n);
                }
                start += n;
            }
        }

        /**
         * Reads an array of the appended data.
         *
         * @param appended decoder of the array.
         * @param offset   text of the {@code offset} attribute.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the array is not valid.
         */
        private void readAppended(final VTKXmlDecoder appended, final String offset) throws IOException,
                GeometryDataException {
            if (layout.dataStart() < 0) {
                throw new GeometryDataException("the file has no AppendedData element");
            }
            final long start;
            try {
                start = offset == null ? 0 : Long.parseLong(offset.trim());
            } catch (final NumberFormatException e) {
                throw new GeometryDataException(INVALID_OFFSET + offset, e);
            }
            if (start < 0) {
                throw new GeometryDataException(INVALID_OFFSET + offset);
            }
            final var buffer = ByteBuffer.allocate(BUFFER_SIZE);
            var position = layout.dataStart() + start;
            while (!appended.isDone()) {
                buffer.clear();
                final var n = channel.read(buffer, position);
                if (n <= 0) {
                    break;
                }
                position += n;
                if (layout.base64()) {
                    appended.acceptBase64(buffer.array(), 0, n);
                } else {
                    appended.acceptRaw(buffer.array(), 0, n);
                }
            }
            appended.end();
        }

        /**
         * Creates the sink of an array according to its section.
         *
         * @param typeName   name of the type in the file.
         * @param type       type, or null if it is not supported.
         * @param name       name of the array, or null.
         * @param components number of components.
         * @return the sink, or null if the array is skipped.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the array is not valid.
         */
        private VTKXmlDecoder.Sink createSink(final String typeName, final VTKXmlDecoder.Type type,
                                              final String name, final int components) throws IOException,
                GeometryDataException {
            if (section == null) {
                return null;
            }
            return switch (section) {
                case POINTS -> {
                    requireType(typeName, type);
                    if (components != VECTOR_COMPONENTS) {
                        throw new GeometryDataException("the points have " + components + " components instead of 3");
                    }
                    yield new TupleSink(this, Mode.POSITION, POINTS, components, numberOfPoints);
                }
                case POINT_DATA -> type == null ? null : pointDataSink(type, name, components);
                case VERTS, LINES, STRIPS, POLYS -> cellsSink(typeName, type, name);
                default -> null;
            };
        }

        /**
         * Creates the sink of an array of a cell section.
         *
         * @param typeName name of the type in the file.
         * @param type     type, or null if it is not supported.
         * @param name     name of the array, or null.
         * @return the sink, or null if the array is skipped.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the array is not valid.
         */
        private VTKXmlDecoder.Sink cellsSink(final String typeName, final VTKXmlDecoder.Type type,
                                             final String name) throws IOException, GeometryDataException {
            if (cells == null) {
                return null;
            }
            if (CONNECTIVITY_NAME.equals(name)) {
                requireType(typeName, type);
                return cells.connectivity();
            }
            if (OFFSETS_NAME.equals(name)) {
                requireType(typeName, type);
                return cells.offsets();
            }
            return null;
        }

        /**
         * Creates the sink of an array of point data, declaring it in the stager.
         *
         * @param type       type of the array.
         * @param name       name of the array, or null.
         * @param components number of components.
         * @return the sink, or null if the array is skipped (a duplicated name).
         * @throws IOException if an I/O error occurs.
         */
        private VTKXmlDecoder.Sink pointDataSink(final VTKXmlDecoder.Type type, final String name,
                                                 final int components) throws IOException {
            final var arrayName = name == null ? "array" + arrayCount : name;
            if (!hasNormals && components == VECTOR_COMPONENTS && arrayName.equals(normalsName)) {
                hasNormals = true;
                stager.useNormals(StagedMesh.BY_VERTEX);
                return new TupleSink(this, Mode.NORMAL, arrayName, components, numberOfPoints);
            }
            if (!hasTexture && components >= TEXTURE_COMPONENTS && arrayName.equals(textureName)) {
                hasTexture = true;
                stager.useTextureCoordinates(StagedMesh.BY_VERTEX);
                return new TupleSink(this, Mode.TEXTURE, arrayName, components, numberOfPoints);
            }
            if (!hasColors && type == VTKXmlDecoder.Type.UINT8
                    && (components == VECTOR_COMPONENTS || components == RGBA_COMPONENTS) && isColorName(arrayName)) {
                hasColors = true;
                stager.useColors(components, StagedMesh.BY_VERTEX);
                return new TupleSink(this, Mode.COLOR, arrayName, components, numberOfPoints);
            }
            if (!attributeNames.add(arrayName)) {
                return null;
            }
            stager.useAttribute(arrayName, components, StagedMesh.BY_VERTEX);
            return new TupleSink(this, Mode.ATTRIBUTE, arrayName, components, numberOfPoints);
        }

        /**
         * Indicates whether an array of bytes with this name gives the colors.
         *
         * @param arrayName name of the array.
         * @return true if it is the active scalars or is named like colors.
         */
        private boolean isColorName(final String arrayName) {
            if (arrayName.equals(scalarsName)) {
                return true;
            }
            final var lower = arrayName.toLowerCase(Locale.ROOT);
            return "rgb".equals(lower) || "rgba".equals(lower) || "colors".equals(lower);
        }

        /**
         * Checks that a type is supported.
         *
         * @param typeName name of the type in the file.
         * @param type     type, or null.
         * @throws GeometryDataException if the type is null.
         */
        private void requireType(final String typeName, final VTKXmlDecoder.Type type) throws GeometryDataException {
            if (type == null) {
                throw new GeometryDataException("the type " + typeName + " is not supported here");
            }
        }

        /**
         * Closes a reader ignoring failures.
         *
         * @param reader reader, or null.
         */
        private void closeQuietly(final XMLStreamReader reader) {
            if (reader != null) {
                try {
                    reader.close();
                } catch (final XMLStreamException ignored) {
                    // nothing else can be done
                }
            }
        }
    }
}
