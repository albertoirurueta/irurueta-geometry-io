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

import com.irurueta.geometry.ProjectiveTransformation3D;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writes the chunks of a mesh as the XML of the model part ({@code 3D/3dmodel.model}) of a 3MF package, in UTF-8,
 * through a byte buffer (no {@code String} is built for each line, only for each number).
 * <p>
 * Each chunk of triangles becomes one {@code object} with a {@code mesh}. When there are several chunks, a last
 * {@code object} holds a {@code component} for each of them, and a single {@code item} of the build refers to it, so
 * that slicers keep the parts together. A single chunk is the {@code item} itself. Each chunk writes first the
 * resources it needs, because 3MF forbids references to resources that appear later. Only identifiers and
 * transforms stay in memory between chunks, plus the arrays of the chunk being written.
 * <p>
 * The mapping is:
 * <ul>
 * <li>coordinates are {@code vertex} elements. Equal positions of a chunk are joined, with {@code -0.0} equal to
 * {@code 0.0}, and the triangles that repeat a vertex are dropped, because 3MF forbids them. A chunk without
 * triangles left is skipped. Positions are not joined across chunks, so that memory stays bounded. A coordinate that
 * is not finite is a {@link LoaderException};</li>
 * <li>properties belong to the corners of the triangles. The texture is written if there is one
 * ({@code m:texture2d} and {@code m:texture2dgroup}, with the scale and offset of the texture applied to the
 * coordinates and its wrap modes as tile styles), otherwise the colours ({@code m:colorgroup}), otherwise the base
 * material ({@code basematerials}, from the diffuse or base colour and the transparency). Multiproperties are never
 * written. Base materials and textures are stored once by content;</li>
 * <li>colours of 8 bits are written as they are, and floating point colours as 8-bit sRGB when there are no others;</li>
 * <li>the transform of a chunk is the {@code transform} of its component or item when it is affine, finite and has a
 * positive determinant (and it is omitted when it is the identity); otherwise it is applied to the coordinates;</li>
 * <li>the name of a chunk is the {@code name} of its object.</li>
 * </ul>
 * Normals, points, lines, extra attributes, PBR materials and floating point colours are always reported as lost,
 * and the rest of the features as described in {@link #writeChunk(DataChunk)}.
 */
class ThreeMFChunkWriter {

    /**
     * Size of the buffer of bytes.
     */
    private static final int BUFFER_SIZE = 65536;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = 2;

    /**
     * Number of corners of a triangle.
     */
    private static final int CORNERS = 3;

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Last row or column of a matrix.
     */
    private static final int LAST = 3;

    /**
     * Largest value of an 8-bit component.
     */
    private static final int MAX_LEVEL = 255;

    /**
     * Largest value of the transparency of a material.
     */
    private static final float MAX_TRANSPARENCY = 100.0f;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Number of bits of a hexadecimal digit.
     */
    private static final int NIBBLE_BITS = 4;

    /**
     * Mask of a hexadecimal digit.
     */
    private static final int NIBBLE_MASK = 0xF;

    /**
     * Number of hexadecimal digits of a colour with alpha.
     */
    private static final int COLOR_DIGITS = 8;

    /**
     * Largest number of digits of an {@code int}.
     */
    private static final int INT_DIGITS = 11;

    /**
     * Tolerance of the last row of an affine matrix, and of the elements of the identity.
     */
    private static final double TOLERANCE = 1e-9;

    /**
     * Smallest determinant, relative to the product of the lengths of the columns of the 3x3 block of a matrix, that is
     * not considered degenerate.
     */
    private static final double MIN_RELATIVE_DETERMINANT = 1e-12;

    /**
     * Replacement of the characters that XML 1.0 forbids.
     */
    private static final int REPLACEMENT = 0xFFFD;

    /**
     * Lowest code point that needs two surrogates.
     */
    private static final int SUPPLEMENTARY = 0x10000;

    /**
     * Highest code point of a two-byte UTF-8 sequence.
     */
    private static final int TWO_BYTES_LIMIT = 0x800;

    /**
     * Highest code point of a one-byte UTF-8 sequence.
     */
    private static final int ONE_BYTE_LIMIT = 0x80;

    /**
     * Highest code point of a three-byte UTF-8 sequence.
     */
    private static final int THREE_BYTES_LIMIT = 0x10000;

    /**
     * Number of bits that a continuation byte of UTF-8 holds.
     */
    private static final int CONTINUATION_BITS = 6;

    /**
     * Mask of the bits that a continuation byte of UTF-8 holds.
     */
    private static final int CONTINUATION_MASK = 0x3F;

    /**
     * Mark of a continuation byte of UTF-8.
     */
    private static final int CONTINUATION_MARK = 0x80;

    /**
     * Mark of the first byte of a two-byte UTF-8 sequence.
     */
    private static final int TWO_BYTES_MARK = 0xC0;

    /**
     * Mark of the first byte of a three-byte UTF-8 sequence.
     */
    private static final int THREE_BYTES_MARK = 0xE0;

    /**
     * Mark of the first byte of a four-byte UTF-8 sequence.
     */
    private static final int FOUR_BYTES_MARK = 0xF0;

    /**
     * Last code point of the characters that XML 1.0 allows below the surrogates.
     */
    private static final int LAST_BMP_BEFORE_SURROGATES = 0xD7FF;

    /**
     * First code point that XML 1.0 allows after the surrogates.
     */
    private static final int FIRST_AFTER_SURROGATES = 0xE000;

    /**
     * Last code point that XML 1.0 allows in the basic plane.
     */
    private static final int LAST_ALLOWED_BMP = 0xFFFD;

    /**
     * Initial number of entries of an index of tuples; a power of two.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Multiplier of the hash of an index of tuples.
     */
    private static final int HASH_MULTIPLIER = 0x9E3779B1;

    /**
     * Shift that mixes the bits of a hash.
     */
    private static final int HASH_SHIFT = 15;

    /**
     * Number of bits that a colour component is shifted for each of the components that follow it.
     */
    private static final int THREE_BYTES_BITS = 3 * BYTE_BITS;

    /**
     * Number of bits of the shift of a component of a four-byte UTF-8 sequence.
     */
    private static final int THREE_CONTINUATIONS_BITS = 3 * CONTINUATION_BITS;

    /**
     * Base of the decimal system.
     */
    private static final int DECIMAL = 10;

    /**
     * Quote that closes an attribute and a space that precedes the next one.
     */
    private static final String QUOTE_SPACE = "\" ";

    /**
     * Quote that closes an attribute.
     */
    private static final String QUOTE = "\"";

    /**
     * Message of the exception of a document that is not open.
     */
    private static final String NOT_OPEN = "The document is not open";

    /**
     * Language of the model.
     */
    private static final String LANGUAGE = "en-US";

    /**
     * Prefix of the elements of the materials extension.
     */
    private static final String M = ThreeMFFormat.PREFIX_MATERIALS + ":";

    /**
     * Opening of an element.
     */
    private static final String OPEN = "<";

    /**
     * Closing of an element without content.
     */
    private static final String CLOSE_EMPTY = "/>\n";

    /**
     * Closing of the start tag of an element.
     */
    private static final String CLOSE_START = ">\n";

    /**
     * Start of the end tag of an element.
     */
    private static final String END_OPEN = "</";

    /**
     * Prefix of an attribute: a space and its name are followed by this text.
     */
    private static final String EQUALS_QUOTE = "=\"";

    /**
     * Hexadecimal digits.
     */
    private static final String HEX = "0123456789ABCDEF";

    /**
     * Values of the identity transform.
     */
    private static final double[] IDENTITY_VALUES = {1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0};

    /**
     * Features that 3MF cannot hold, which are lost whenever a chunk has them.
     */
    private static final Set<GeometryFeature> ALWAYS_LOST = Collections.unmodifiableSet(EnumSet.of(
            GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.PBR_MATERIALS,
            GeometryFeature.FLOAT_COLORS));

    /**
     * Destination of the XML, which is not closed by this writer.
     */
    private final OutputStream out;

    /**
     * Buffer of bytes.
     */
    private final byte[] buffer = new byte[BUFFER_SIZE];

    /**
     * Chunks written so far.
     */
    private final List<ChunkEntry> entries = new ArrayList<>();

    /**
     * Images registered, by key.
     */
    private final Map<String, ImagePart> images = new HashMap<>();

    /**
     * Identifier of the {@code m:texture2d} of each image and tile styles.
     */
    private final Map<String, Integer> textureResources = new HashMap<>();

    /**
     * Identifier of the {@code basematerials} of each base material.
     */
    private final Map<String, Integer> baseMaterials = new HashMap<>();

    /**
     * Number of bytes used of the buffer.
     */
    private int length;

    /**
     * Identifier of the next resource.
     */
    private int nextId = 1;

    /**
     * Indicates if {@link #begin(ThreeMFUnit)} has been called.
     */
    private boolean begun;

    /**
     * Indicates if {@link #end()} has been called.
     */
    private boolean ended;

    /**
     * Constructor.
     *
     * @param out destination of the XML, which is not closed by this writer.
     */
    ThreeMFChunkWriter(final OutputStream out) {
        this.out = out;
    }

    /**
     * Registers an image that is stored in the package, so that textures that use it can be written. Chunks are
     * written only with the images registered before them. An image already registered with the same key is kept.
     *
     * @param key         key of the image, which is that of {@link GLTFMaterialWriter#imageKeyOf(Texture)}.
     * @param partName    name of the part of the image, starting with a slash.
     * @param contentType media type of the image, which is PNG or JPEG.
     */
    void registerImage(final String key, final String partName, final String contentType) {
        images.putIfAbsent(key, new ImagePart(partName, contentType));
    }

    /**
     * Starts the document: declaration, root element with the unit and the start of the resources.
     *
     * @param unit unit declared by the model.
     * @throws IOException           if the data cannot be written.
     * @throws IllegalStateException if the document has already been started.
     */
    void begin(final ThreeMFUnit unit) throws IOException {
        if (begun) {
            throw new IllegalStateException("The document has already been started");
        }
        begun = true;
        ascii("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<" + ThreeMFFormat.ELEMENT_MODEL + ' '
                + ThreeMFFormat.ATTR_UNIT + EQUALS_QUOTE + unit.getFileName() + "\" xml:" + ThreeMFFormat.ATTR_LANG
                + EQUALS_QUOTE + LANGUAGE + "\" xmlns=\"" + ThreeMFFormat.NS_CORE + "\" xmlns:"
                + ThreeMFFormat.PREFIX_MATERIALS + EQUALS_QUOTE + ThreeMFFormat.NS_MATERIALS + "\">\n<"
                + ThreeMFFormat.ELEMENT_RESOURCES + CLOSE_START);
    }

    /**
     * Writes a chunk: the resources it needs and its object. Chunks that are not triangles, or that have no triangles
     * left once those that repeat a vertex are dropped, are skipped.
     * <p>
     * The features that cannot be written are: normals, points, lines, extra attributes, PBR materials and floating
     * point colours always when present; texture coordinates that are not those of the texture written; colours (and
     * their alpha) when a texture is written; Phong data other than the diffuse colour and the transparency, and any
     * Phong data when the base material is not written; names of materials when the base material is not written;
     * and the maps (and images that are missing, or are not PNG or JPEG) that are not written.
     *
     * @param chunk chunk to write.
     * @return features of the chunk that 3MF cannot hold, which is empty if nothing is lost or the chunk is skipped.
     * @throws LoaderException       if the arrays of the chunk are not consistent or a coordinate is not finite.
     * @throws IOException           if the data cannot be written.
     * @throws IllegalStateException if the document has not been started or has ended.
     */
    Set<GeometryFeature> writeChunk(final DataChunk chunk) throws LoaderException, IOException {
        if (!begun || ended) {
            throw new IllegalStateException(NOT_OPEN);
        }
        final var vertexCount = ChunkChecks.check(chunk);
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var type = chunk.getPrimitiveType();
        if (vertexCount == 0 || type != PrimitiveType.TRIANGLES) {
            if (vertexCount > 0) {
                lost.add(type == PrimitiveType.POINTS ? GeometryFeature.POINTS : GeometryFeature.LINES);
            }
            return lost;
        }

        var source = chunk;
        double[] transform = null;
        if (chunk.isTransformAvailable()) {
            final var kept = keptTransform(chunk.getTransform());
            if (kept == null) {
                source = chunk.withTransformApplied();
            } else if (!isIdentity(kept)) {
                transform = kept;
            }
        }

        final var coords = source.getVerticesCoordinatesData();
        checkFinite(coords);
        final var remap = joinPositions(coords, vertexCount);
        final var indices = source.getIndicesData();
        final var triangleCount = (indices != null ? indices.length : vertexCount) / CORNERS;
        final var firstKept = firstKeptTriangle(remap, indices, triangleCount);
        if (firstKept < 0) {
            return lost;
        }

        final var present = GeometryFeatures.of(chunk);
        final var material = chunk.isMaterialAvailable() ? chunk.getMaterial() : null;
        final var texture = chooseTexture(material, source, lost);
        final var kind = chooseKind(source, material, texture);
        addLostFeatures(present, material, texture, kind, lost);

        final var properties = writeProperties(kind, source, material, texture, vertexCount, lost);
        final var id = nextId++;
        writeObjectStart(id, chunk, properties,
                properties.indices() != null ? properties.indices()[cornerOf(indices, firstKept, 0)] : 0);
        writeVertices(coords, remap, vertexCount);
        writeTriangles(remap, indices, triangleCount, properties.id(), properties.indices());
        ascii(END_OPEN + ThreeMFFormat.ELEMENT_TRIANGLES + CLOSE_START
                + END_OPEN + ThreeMFFormat.ELEMENT_MESH + CLOSE_START
                + END_OPEN + ThreeMFFormat.ELEMENT_OBJECT + CLOSE_START);
        entries.add(new ChunkEntry(id, transform));
        return lost;
    }

    /**
     * Ends the document: closes the resources, writes the assembly that joins the chunks when there are several, and
     * the build. The buffer is flushed to the output, which is not closed.
     *
     * @throws IOException           if the data cannot be written.
     * @throws IllegalStateException if the document has not been started or has already ended.
     */
    void end() throws IOException {
        if (!begun || ended) {
            throw new IllegalStateException(NOT_OPEN);
        }
        ended = true;
        if (entries.size() > 1) {
            final var assembly = nextId++;
            ascii(OPEN + ThreeMFFormat.ELEMENT_OBJECT + ' ' + ThreeMFFormat.ATTR_ID + EQUALS_QUOTE + assembly
                    + QUOTE_SPACE + ThreeMFFormat.ATTR_TYPE + EQUALS_QUOTE + ThreeMFFormat.TYPE_MODEL + QUOTE
                    + CLOSE_START + OPEN + ThreeMFFormat.ELEMENT_COMPONENTS + CLOSE_START);
            for (final var entry : entries) {
                ascii(OPEN + ThreeMFFormat.ELEMENT_COMPONENT + ' ' + ThreeMFFormat.ATTR_OBJECT_ID + EQUALS_QUOTE
                        + entry.id() + '"');
                writeTransform(entry.transform());
                ascii(CLOSE_EMPTY);
            }
            ascii(END_OPEN + ThreeMFFormat.ELEMENT_COMPONENTS + CLOSE_START + END_OPEN + ThreeMFFormat.ELEMENT_OBJECT
                    + CLOSE_START);
            writeBuild(assembly, null);
        } else if (entries.size() == 1) {
            writeBuild(entries.get(0).id(), entries.get(0).transform());
        } else {
            writeBuild(-1, null);
        }
        ascii(END_OPEN + ThreeMFFormat.ELEMENT_MODEL + CLOSE_START);
        flush();
    }

    /**
     * Gets the values of the transform of a chunk if they can be kept in the file.
     *
     * @param transformation transformation of the chunk.
     * @return the 12 values of the {@code transform} attribute (row vectors, translation last), or null if the
     * transformation is not affine, has a value that is not finite, or its determinant is not positive.
     */
    private static double[] keptTransform(final ProjectiveTransformation3D transformation) {
        final var matrix = transformation.asMatrix();
        final var scale = matrix.getElementAt(LAST, LAST);
        if (scale == 0.0 || !Double.isFinite(scale)) {
            return null;
        }
        final var m = new double[MATRIX_SIZE][MATRIX_SIZE];
        for (var r = 0; r < MATRIX_SIZE; r++) {
            for (var c = 0; c < MATRIX_SIZE; c++) {
                m[r][c] = matrix.getElementAt(r, c) / scale;
                if (!Double.isFinite(m[r][c])) {
                    return null;
                }
            }
        }
        for (var c = 0; c < XYZ; c++) {
            if (Math.abs(m[LAST][c]) > TOLERANCE) {
                return null;
            }
        }
        final var determinant = m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1])
                - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
                + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
        var lengths = 1.0;
        for (var c = 0; c < XYZ; c++) {
            lengths *= Math.sqrt(m[0][c] * m[0][c] + m[1][c] * m[1][c] + m[2][c] * m[2][c]);
        }
        if (!(determinant > MIN_RELATIVE_DETERMINANT * lengths)) {
            return null;
        }
        final var values = new double[ThreeMFFormat.TRANSFORM_VALUES];
        for (var c = 0; c < MATRIX_SIZE; c++) {
            for (var r = 0; r < XYZ; r++) {
                values[c * XYZ + r] = m[r][c];
            }
        }
        return values;
    }

    /**
     * Indicates if the values of a transform are those of the identity.
     *
     * @param values 12 values of a transform.
     * @return true if it is the identity.
     */
    private static boolean isIdentity(final double[] values) {
        for (var i = 0; i < values.length; i++) {
            if (Math.abs(values[i] - IDENTITY_VALUES[i]) > TOLERANCE) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks that every coordinate is finite.
     *
     * @param coords coordinates.
     * @throws LoaderException if a coordinate is not finite.
     */
    private static void checkFinite(final float[] coords) throws LoaderException {
        for (var i = 0; i < coords.length; i++) {
            if (!Float.isFinite(coords[i])) {
                throw new LoaderException("The coordinates of the vertex " + i / XYZ
                        + " of a chunk are not finite, and 3MF cannot hold them");
            }
        }
    }

    /**
     * Joins the vertices that have equal positions, with {@code -0.0} equal to {@code 0.0}.
     *
     * @param coords      coordinates of the vertices.
     * @param vertexCount number of vertices.
     * @return the joined index of each vertex, numbered in the order in which positions first appear.
     */
    private static int[] joinPositions(final float[] coords, final int vertexCount) {
        final var index = new IntTupleIndex(XYZ);
        final var key = new int[XYZ];
        final var remap = new int[vertexCount];
        for (var v = 0; v < vertexCount; v++) {
            for (var k = 0; k < XYZ; k++) {
                key[k] = Float.floatToIntBits(coords[v * XYZ + k] + 0.0f);
            }
            remap[v] = index.indexOf(key);
        }
        return remap;
    }

    /**
     * Gets a corner of a triangle.
     *
     * @param indices  indices, or null if the vertices are consecutive.
     * @param triangle number of the triangle.
     * @param corner   number of the corner, from 0 to 2.
     * @return index of the vertex.
     */
    private static int cornerOf(final int[] indices, final int triangle, final int corner) {
        final var position = triangle * CORNERS + corner;
        return indices != null ? indices[position] : position;
    }

    /**
     * Finds the first triangle that does not repeat a vertex.
     *
     * @param remap         joined index of each vertex.
     * @param indices       indices, or null if the vertices are consecutive.
     * @param triangleCount number of triangles.
     * @return number of the triangle, or -1 if there is none.
     */
    private static int firstKeptTriangle(final int[] remap, final int[] indices, final int triangleCount) {
        for (var t = 0; t < triangleCount; t++) {
            if (isKept(remap, indices, t)) {
                return t;
            }
        }
        return -1;
    }

    /**
     * Indicates if a triangle is written, that is, its three vertices are different once equal positions are joined.
     *
     * @param remap    joined index of each vertex.
     * @param indices  indices, or null if the vertices are consecutive.
     * @param triangle number of the triangle.
     * @return true if the triangle is written.
     */
    private static boolean isKept(final int[] remap, final int[] indices, final int triangle) {
        final var a = remap[cornerOf(indices, triangle, 0)];
        final var b = remap[cornerOf(indices, triangle, 1)];
        final var c = remap[cornerOf(indices, triangle, 2)];
        return a != b && b != c && a != c;
    }

    /**
     * Gets the name of a material, if it has one.
     *
     * @param material material.
     * @return name of the OBJ or 3DS material, or null.
     */
    private static String nameOf(final Material material) {
        return switch (material) {
            case final OBJMaterial obj -> obj.getMaterialName();
            case final ThreeDSMaterial m3ds -> m3ds.getMaterialName();
            default -> null;
        };
    }

    /**
     * Indicates if a material has data that a base material can hold.
     *
     * @param material material, which can be null.
     * @return true if there is a diffuse colour, a base colour, a transparency or a name.
     */
    private static boolean hasBaseData(final Material material) {
        return material != null && (material.isDiffuseColorAvailable() || material.getBaseColorToWrite() != null
                || material.isTransparencyAvailable() || nameOf(material) != null);
    }

    /**
     * Gets the 8-bit sRGB colour of a base material, as red, green, blue and alpha packed in an {@code int}.
     *
     * @param material material with data for a base material.
     * @return colour with the red in the highest byte.
     */
    private static int baseColorOf(final Material material) {
        int red = MAX_LEVEL;
        int green = MAX_LEVEL;
        int blue = MAX_LEVEL;
        int alpha = MAX_LEVEL;
        final var base = material.getBaseColorToWrite();
        if (material.isDiffuseColorAvailable()) {
            red = level(material.getDiffuseRedColor());
            green = level(material.getDiffuseGreenColor());
            blue = level(material.getDiffuseBlueColor());
        } else if (base != null) {
            red = MaterialConverter.toSrgb(base[0]);
            green = MaterialConverter.toSrgb(base[1]);
            blue = MaterialConverter.toSrgb(base[2]);
            alpha = unitLevel(base[LAST]);
        }
        if (material.isTransparencyAvailable()) {
            alpha = unitLevel(1.0f - material.getTransparency() / MAX_TRANSPARENCY);
        }
        return pack(red, green, blue, alpha);
    }

    /**
     * Limits a component to the range of a byte.
     *
     * @param value component.
     * @return value from 0 to 255.
     */
    private static int level(final int value) {
        return Math.min(Math.max(value, 0), MAX_LEVEL);
    }

    /**
     * Converts a floating point component from 0 to 1 into an 8-bit one; a value that is not finite is zero.
     *
     * @param value component.
     * @return value from 0 to 255.
     */
    private static int unitLevel(final float value) {
        return Float.isFinite(value) ? level(Math.round(value * MAX_LEVEL)) : 0;
    }

    /**
     * Packs a colour into an {@code int}.
     *
     * @param red   red, from 0 to 255.
     * @param green green, from 0 to 255.
     * @param blue  blue, from 0 to 255.
     * @param alpha alpha, from 0 to 255.
     * @return colour with the red in the highest byte.
     */
    private static int pack(final int red, final int green, final int blue, final int alpha) {
        return red << THREE_BYTES_BITS | green << (2 * BYTE_BITS) | blue << BYTE_BITS | alpha;
    }

    /**
     * Gets the colour of a vertex of a chunk as red, green, blue and alpha packed in an {@code int}. The 8-bit colours
     * are used if there are any; otherwise the floating point ones are converted.
     *
     * @param chunk  chunk with colours.
     * @param vertex index of the vertex.
     * @return colour with the red in the highest byte.
     */
    private static int colorOf(final DataChunk chunk, final int vertex) {
        final var components = chunk.getColorComponents();
        final var base = vertex * components;
        final var green = components >= XYZ ? 1 : 0;
        final var blue = components >= XYZ ? 2 : 0;
        final var alphaIndex = components == UV ? 1 : XYZ;
        final var hasAlpha = components == UV || components >= MATRIX_SIZE;
        if (chunk.isColorDataAvailable()) {
            final var colors = chunk.getColorData();
            return pack(level(colors[base]), level(colors[base + green]), level(colors[base + blue]),
                    hasAlpha ? level(colors[base + alphaIndex]) : MAX_LEVEL);
        }
        final var colors = chunk.getFloatColorData();
        return pack(unitLevel(colors[base]), unitLevel(colors[base + green]), unitLevel(colors[base + blue]),
                hasAlpha ? unitLevel(colors[base + alphaIndex]) : MAX_LEVEL);
    }

    /**
     * Gets the tile style of a wrap mode.
     *
     * @param mode wrap mode.
     * @return value of the tile style.
     */
    private static String tileStyleOf(final TextureWrapMode mode) {
        return switch (mode) {
            case REPEAT -> ThreeMFFormat.TILE_WRAP;
            case CLAMP_TO_EDGE -> ThreeMFFormat.TILE_CLAMP;
            case MIRRORED_REPEAT -> ThreeMFFormat.TILE_MIRROR;
        };
    }

    /**
     * Decides which property of a chunk is written: the texture, otherwise the colours, otherwise the base material.
     *
     * @param chunk    chunk without a transform that has to be applied.
     * @param material material of the chunk, which can be null.
     * @param texture  texture that is written, which can be null.
     * @return kind of property.
     */
    private static PropertyKind chooseKind(final DataChunk chunk, final Material material, final Texture texture) {
        if (texture != null) {
            return PropertyKind.TEXTURE;
        }
        if (chunk.isColorDataAvailable() || chunk.isFloatColorDataAvailable()) {
            return PropertyKind.COLORS;
        }
        return hasBaseData(material) ? PropertyKind.BASE : PropertyKind.NONE;
    }

    /**
     * Adds the features that are lost, except those of the textures, which are added while choosing the texture.
     *
     * @param present  features of the chunk.
     * @param material material of the chunk, which can be null.
     * @param texture  texture that is written, which can be null.
     * @param kind     kind of property written.
     * @param lost     receives the lost features.
     */
    private static void addLostFeatures(final Set<GeometryFeature> present, final Material material,
                                        final Texture texture, final PropertyKind kind,
                                        final Set<GeometryFeature> lost) {
        for (final var always : ALWAYS_LOST) {
            if (present.contains(always)) {
                lost.add(always);
            }
        }
        final var set = texture != null ? texture.getTextureCoordinatesSet() : -1;
        if (present.contains(GeometryFeature.TEXTURE_COORDINATES) && set != 0) {
            lost.add(GeometryFeature.TEXTURE_COORDINATES);
        }
        if (present.contains(GeometryFeature.SECOND_TEXTURE_COORDINATES) && set != 1) {
            lost.add(GeometryFeature.SECOND_TEXTURE_COORDINATES);
        }
        if (texture != null) {
            if (present.contains(GeometryFeature.VERTEX_COLORS)) {
                lost.add(GeometryFeature.VERTEX_COLORS);
            }
            if (present.contains(GeometryFeature.COLOR_ALPHA)) {
                lost.add(GeometryFeature.COLOR_ALPHA);
            }
        }
        if (material != null) {
            final var otherPhong = material.isAmbientColorAvailable() || material.isSpecularColorAvailable()
                    || material.isAmbientRedColorAvailable() || material.isAmbientGreenColorAvailable()
                    || material.isAmbientBlueColorAvailable() || material.isSpecularRedColorAvailable()
                    || material.isSpecularGreenColorAvailable() || material.isSpecularBlueColorAvailable()
                    || material.isSpecularCoefficientAvailable() || material.isIlluminationAvailable();
            if (otherPhong || present.contains(GeometryFeature.MATERIALS) && kind != PropertyKind.BASE) {
                lost.add(GeometryFeature.MATERIALS);
            }
            if (present.contains(GeometryFeature.MATERIAL_NAMES) && kind != PropertyKind.BASE) {
                lost.add(GeometryFeature.MATERIAL_NAMES);
            }
        }
    }

    /**
     * Writes a number of {@code int} followed by nothing else, in decimal.
     *
     * @param value value to write.
     * @throws IOException if the data cannot be written.
     */
    private void number(final int value) throws IOException {
        if (value < 0) {
            put('-');
        }
        final var digits = new byte[INT_DIGITS];
        var count = 0;
        var rest = value;
        do {
            digits[count++] = (byte) ('0' + Math.abs(rest % DECIMAL));
            rest /= DECIMAL;
        } while (rest != 0);
        while (count > 0) {
            put(digits[--count]);
        }
    }

    /**
     * Writes a floating point number; {@code -0.0} is written as {@code 0.0}.
     *
     * @param value finite value to write.
     * @throws IOException if the data cannot be written.
     */
    private void number(final float value) throws IOException {
        ascii(Float.toString(value + 0.0f));
    }

    /**
     * Writes a colour as {@code #RRGGBBAA}.
     *
     * @param color colour packed in an {@code int}.
     * @throws IOException if the data cannot be written.
     */
    private void colorText(final int color) throws IOException {
        put('#');
        for (var i = COLOR_DIGITS - 1; i >= 0; i--) {
            put(HEX.charAt(color >>> (i * NIBBLE_BITS) & NIBBLE_MASK));
        }
    }

    /**
     * Writes an integer attribute.
     *
     * @param name  name of the attribute.
     * @param value value of the attribute.
     * @throws IOException if the data cannot be written.
     */
    private void intAttribute(final String name, final int value) throws IOException {
        put(' ');
        ascii(name + EQUALS_QUOTE);
        number(value);
        put('"');
    }

    /**
     * Writes a floating point attribute.
     *
     * @param name  name of the attribute.
     * @param value value of the attribute.
     * @throws IOException if the data cannot be written.
     */
    private void floatAttribute(final String name, final float value) throws IOException {
        put(' ');
        ascii(name + EQUALS_QUOTE);
        number(value);
        put('"');
    }

    /**
     * Writes a text attribute, escaping the text.
     *
     * @param name  name of the attribute.
     * @param value value of the attribute.
     * @throws IOException if the data cannot be written.
     */
    private void textAttribute(final String name, final String value) throws IOException {
        put(' ');
        ascii(name + EQUALS_QUOTE);
        escaped(value);
        put('"');
    }

    /**
     * Writes the {@code transform} attribute, if there is a transform.
     *
     * @param values 12 values of the transform, or null for none.
     * @throws IOException if the data cannot be written.
     */
    private void writeTransform(final double[] values) throws IOException {
        if (values == null) {
            return;
        }
        ascii(' ' + ThreeMFFormat.ATTR_TRANSFORM + EQUALS_QUOTE);
        for (var i = 0; i < values.length; i++) {
            if (i > 0) {
                put(' ');
            }
            ascii(Double.toString(values[i] + 0.0));
        }
        put('"');
    }

    /**
     * Writes the build, with a single item if there is an object.
     *
     * @param objectId  identifier of the object of the item, or -1 for none.
     * @param transform values of the transform of the item, or null.
     * @throws IOException if the data cannot be written.
     */
    private void writeBuild(final int objectId, final double[] transform) throws IOException {
        ascii(END_OPEN + ThreeMFFormat.ELEMENT_RESOURCES + CLOSE_START
                + OPEN + ThreeMFFormat.ELEMENT_BUILD + CLOSE_START);
        if (objectId >= 0) {
            ascii(OPEN + ThreeMFFormat.ELEMENT_ITEM);
            intAttribute(ThreeMFFormat.ATTR_OBJECT_ID, objectId);
            writeTransform(transform);
            ascii(CLOSE_EMPTY);
        }
        ascii(END_OPEN + ThreeMFFormat.ELEMENT_BUILD + CLOSE_START);
    }

    /**
     * Chooses the texture that is written: the diffuse map, otherwise the base colour map, whose image must be
     * registered and whose set of texture coordinates (0 or 1) must be present. The other maps, and those that cannot be
     * written, are reported as lost textures.
     *
     * @param material material of the chunk, which can be null.
     * @param chunk    chunk without a transform that has to be applied.
     * @param lost     receives {@link GeometryFeature#TEXTURES} for the maps that are not written.
     * @return the texture to write, or null.
     */
    private Texture chooseTexture(final Material material, final DataChunk chunk, final Set<GeometryFeature> lost) {
        if (material == null) {
            return null;
        }
        Texture written = null;
        for (final var candidate : new Texture[]{material.getDiffuseTextureMap(),
                material.getBaseColorTextureMap()}) {
            if (written == null && candidate != null && isWritable(candidate, chunk)) {
                written = candidate;
            }
        }
        final var writtenKey = written != null ? GLTFMaterialWriter.imageKeyOf(written) : null;
        for (final var map : new Texture[]{material.getAmbientTextureMap(), material.getDiffuseTextureMap(),
                material.getSpecularTextureMap(), material.getAlphaTextureMap(), material.getBumpTextureMap(),
                material.getBaseColorTextureMap(), material.getMetallicTextureMap(),
                material.getRoughnessTextureMap(), material.getEmissiveTextureMap(),
                material.getNormalTextureMap(), material.getOcclusionTextureMap()}) {
            if (map != null && !GLTFMaterialWriter.imageKeyOf(map).equals(writtenKey)) {
                lost.add(GeometryFeature.TEXTURES);
            }
        }
        return written;
    }

    /**
     * Indicates if a texture can be written for a chunk.
     *
     * @param texture texture.
     * @param chunk   chunk that uses it.
     * @return true if its image is registered and the chunk has the set of texture coordinates that it uses.
     */
    private boolean isWritable(final Texture texture, final DataChunk chunk) {
        if (!images.containsKey(GLTFMaterialWriter.imageKeyOf(texture))) {
            return false;
        }
        return texture.getTextureCoordinatesSet() == 0 ? chunk.isTextureCoordinatesDataAvailable()
                : chunk.isSecondTextureCoordinatesDataAvailable();
    }

    /**
     * Writes the resources that a chunk needs.
     *
     * @param kind        kind of property to write.
     * @param chunk       chunk without a transform that has to be applied.
     * @param material    material of the chunk, which can be null.
     * @param texture     texture to write, which can be null.
     * @param vertexCount number of vertices.
     * @param lost        receives the features that are lost.
     * @return identifier of the resource and property index of each vertex.
     * @throws IOException if the data cannot be written.
     */
    private Properties writeProperties(final PropertyKind kind, final DataChunk chunk, final Material material,
                                       final Texture texture, final int vertexCount,
                                       final Set<GeometryFeature> lost) throws IOException {
        return switch (kind) {
            case TEXTURE -> writeTextureGroup(chunk, texture, vertexCount, lost);
            case COLORS -> writeColorGroup(chunk, vertexCount);
            case BASE -> new Properties(writeBaseMaterial(material), null);
            case NONE -> new Properties(-1, null);
        };
    }

    /**
     * Writes a base material, unless the same one has been written.
     *
     * @param material material with data for a base material.
     * @return identifier of the {@code basematerials}.
     * @throws IOException if the data cannot be written.
     */
    private int writeBaseMaterial(final Material material) throws IOException {
        final var name = nameOf(material);
        final var color = baseColorOf(material);
        final var key = (name != null ? "N" + name : "") + '#' + color;
        final var existing = baseMaterials.get(key);
        if (existing != null) {
            return existing;
        }
        final var id = nextId++;
        baseMaterials.put(key, id);
        ascii(OPEN + ThreeMFFormat.ELEMENT_BASE_MATERIALS);
        intAttribute(ThreeMFFormat.ATTR_ID, id);
        ascii(CLOSE_START + OPEN + ThreeMFFormat.ELEMENT_BASE);
        textAttribute(ThreeMFFormat.ATTR_NAME, name != null ? name : "Material " + baseMaterials.size());
        ascii(' ' + ThreeMFFormat.ATTR_DISPLAY_COLOR + EQUALS_QUOTE);
        colorText(color);
        ascii(QUOTE + CLOSE_EMPTY + END_OPEN + ThreeMFFormat.ELEMENT_BASE_MATERIALS + CLOSE_START);
        return id;
    }

    /**
     * Writes the group of colours of a chunk.
     *
     * @param chunk       chunk with colours.
     * @param vertexCount number of vertices.
     * @return identifier of the group and index of the colour of each vertex.
     * @throws IOException if the data cannot be written.
     */
    private Properties writeColorGroup(final DataChunk chunk, final int vertexCount) throws IOException {
        final var index = new IntTupleIndex(1);
        final var key = new int[1];
        final var indices = new int[vertexCount];
        for (var v = 0; v < vertexCount; v++) {
            key[0] = colorOf(chunk, v);
            indices[v] = index.indexOf(key);
        }
        final var id = nextId++;
        ascii(OPEN + M + ThreeMFFormat.ELEMENT_COLOR_GROUP);
        intAttribute(ThreeMFFormat.ATTR_ID, id);
        ascii(CLOSE_START);
        for (var i = 0; i < index.size(); i++) {
            ascii(OPEN + M + ThreeMFFormat.ELEMENT_COLOR + ' ' + ThreeMFFormat.ATTR_COLOR + EQUALS_QUOTE);
            colorText(index.get(i, 0));
            ascii(QUOTE + CLOSE_EMPTY);
        }
        ascii(END_OPEN + M + ThreeMFFormat.ELEMENT_COLOR_GROUP + CLOSE_START);
        return new Properties(id, indices);
    }

    /**
     * Writes the texture (unless it has been written) and the group of texture coordinates of a chunk. The scale and
     * offset of the texture are applied to the coordinates.
     *
     * @param chunk       chunk with the texture coordinates that the texture uses.
     * @param texture     texture to write.
     * @param vertexCount number of vertices.
     * @param lost        receives the feature of the texture coordinates when one is not finite.
     * @return identifier of the group and index of the texture coordinates of each vertex.
     * @throws IOException if the data cannot be written.
     */
    private Properties writeTextureGroup(final DataChunk chunk, final Texture texture, final int vertexCount,
                                         final Set<GeometryFeature> lost) throws IOException {
        final var textureId = writeTexture(texture);
        final var second = texture.getTextureCoordinatesSet() == 1;
        final var coordinates = second ? chunk.getSecondTextureCoordinatesData()
                : chunk.getTextureCoordinatesData();
        final var feature = second ? GeometryFeature.SECOND_TEXTURE_COORDINATES
                : GeometryFeature.TEXTURE_COORDINATES;
        final var index = new IntTupleIndex(UV);
        final var key = new int[UV];
        final var indices = new int[vertexCount];
        for (var v = 0; v < vertexCount; v++) {
            var u = coordinates[v * UV];
            var w = coordinates[v * UV + 1];
            if (!Float.isFinite(u) || !Float.isFinite(w)) {
                lost.add(feature);
                u = 0.0f;
                w = 0.0f;
            }
            key[0] = Float.floatToIntBits(u * texture.getScaleU() + texture.getOffsetU() + 0.0f);
            key[1] = Float.floatToIntBits(w * texture.getScaleV() + texture.getOffsetV() + 0.0f);
            indices[v] = index.indexOf(key);
        }
        final var id = nextId++;
        ascii(OPEN + M + ThreeMFFormat.ELEMENT_TEXTURE_2D_GROUP);
        intAttribute(ThreeMFFormat.ATTR_ID, id);
        intAttribute(ThreeMFFormat.ATTR_TEX_ID, textureId);
        ascii(CLOSE_START);
        for (var i = 0; i < index.size(); i++) {
            ascii(OPEN + M + ThreeMFFormat.ELEMENT_TEX_2_COORD);
            floatAttribute(ThreeMFFormat.ATTR_U, Float.intBitsToFloat(index.get(i, 0)));
            floatAttribute(ThreeMFFormat.ATTR_V, Float.intBitsToFloat(index.get(i, 1)));
            ascii(CLOSE_EMPTY);
        }
        ascii(END_OPEN + M + ThreeMFFormat.ELEMENT_TEXTURE_2D_GROUP + CLOSE_START);
        return new Properties(id, indices);
    }

    /**
     * Writes a {@code m:texture2d}, unless one with the same image and tile styles has been written.
     *
     * @param texture texture whose image is registered.
     * @return identifier of the {@code m:texture2d}.
     * @throws IOException if the data cannot be written.
     */
    private int writeTexture(final Texture texture) throws IOException {
        final var imageKey = GLTFMaterialWriter.imageKeyOf(texture);
        final var tileU = tileStyleOf(texture.getWrapModeU());
        final var tileV = tileStyleOf(texture.getWrapModeV());
        final var key = imageKey + '\u0000' + tileU + '\u0000' + tileV;
        final var existing = textureResources.get(key);
        if (existing != null) {
            return existing;
        }
        final var id = nextId++;
        textureResources.put(key, id);
        final var image = images.get(imageKey);
        ascii(OPEN + M + ThreeMFFormat.ELEMENT_TEXTURE_2D);
        intAttribute(ThreeMFFormat.ATTR_ID, id);
        textAttribute(ThreeMFFormat.ATTR_PATH, image.partName());
        ascii(' ' + ThreeMFFormat.ATTR_CONTENT_TYPE + EQUALS_QUOTE + image.contentType() + QUOTE_SPACE
                + ThreeMFFormat.ATTR_TILE_STYLE_U + EQUALS_QUOTE + tileU + QUOTE_SPACE + ThreeMFFormat.ATTR_TILE_STYLE_V
                + EQUALS_QUOTE + tileV + QUOTE_SPACE + ThreeMFFormat.ATTR_FILTER + EQUALS_QUOTE
                + ThreeMFFormat.FILTER_AUTO + '"' + CLOSE_EMPTY);
        return id;
    }

    /**
     * Writes the start of an object and of its mesh.
     *
     * @param id         identifier of the object.
     * @param chunk      chunk that gives the name.
     * @param properties resource of the properties, with {@code id} -1 for none.
     * @param pindex     index of the property of the object.
     * @throws IOException if the data cannot be written.
     */
    private void writeObjectStart(final int id, final DataChunk chunk, final Properties properties,
                                  final int pindex) throws IOException {
        ascii(OPEN + ThreeMFFormat.ELEMENT_OBJECT);
        intAttribute(ThreeMFFormat.ATTR_ID, id);
        textAttribute(ThreeMFFormat.ATTR_TYPE, ThreeMFFormat.TYPE_MODEL);
        if (chunk.isNameAvailable()) {
            textAttribute(ThreeMFFormat.ATTR_NAME, chunk.getName());
        }
        if (properties.id() >= 0) {
            intAttribute(ThreeMFFormat.ATTR_PID, properties.id());
            intAttribute(ThreeMFFormat.ATTR_PINDEX, pindex);
        }
        ascii(CLOSE_START + OPEN + ThreeMFFormat.ELEMENT_MESH + CLOSE_START + OPEN + ThreeMFFormat.ELEMENT_VERTICES
                + CLOSE_START);
    }

    /**
     * Writes the vertices that are the first with their position, and the start of the triangles.
     *
     * @param coords      coordinates.
     * @param remap       joined index of each vertex.
     * @param vertexCount number of vertices.
     * @throws IOException if the data cannot be written.
     */
    private void writeVertices(final float[] coords, final int[] remap, final int vertexCount) throws IOException {
        var written = 0;
        for (var v = 0; v < vertexCount; v++) {
            if (remap[v] == written) {
                written++;
                ascii(OPEN + ThreeMFFormat.ELEMENT_VERTEX);
                floatAttribute(ThreeMFFormat.ATTR_X, coords[v * XYZ]);
                floatAttribute(ThreeMFFormat.ATTR_Y, coords[v * XYZ + 1]);
                floatAttribute(ThreeMFFormat.ATTR_Z, coords[v * XYZ + 2]);
                ascii(CLOSE_EMPTY);
            }
        }
        ascii(END_OPEN + ThreeMFFormat.ELEMENT_VERTICES + CLOSE_START + OPEN + ThreeMFFormat.ELEMENT_TRIANGLES
                + CLOSE_START);
    }

    /**
     * Writes the triangles that do not repeat a vertex.
     *
     * @param remap         joined index of each vertex.
     * @param indices       indices, or null if the vertices are consecutive.
     * @param triangleCount number of triangles.
     * @param propertiesId  identifier of the resource of the properties, written in each triangle that has them.
     * @param properties    property index of each vertex, or null if the triangles have none.
     * @throws IOException if the data cannot be written.
     */
    private void writeTriangles(final int[] remap, final int[] indices, final int triangleCount,
                                final int propertiesId, final int[] properties) throws IOException {
        final var vertexNames = new String[]{ThreeMFFormat.ATTR_V1, ThreeMFFormat.ATTR_V2, ThreeMFFormat.ATTR_V3};
        final var propertyNames = new String[]{ThreeMFFormat.ATTR_P1, ThreeMFFormat.ATTR_P2, ThreeMFFormat.ATTR_P3};
        for (var t = 0; t < triangleCount; t++) {
            if (isKept(remap, indices, t)) {
                ascii(OPEN + ThreeMFFormat.ELEMENT_TRIANGLE);
                for (var k = 0; k < CORNERS; k++) {
                    intAttribute(vertexNames[k], remap[cornerOf(indices, t, k)]);
                }
                if (properties != null) {
                    // The pid of the object is repeated in each triangle: some readers (lib3mf) ignore the indices of
                    // the triangle unless it has its own pid.
                    intAttribute(ThreeMFFormat.ATTR_PID, propertiesId);
                    for (var k = 0; k < CORNERS; k++) {
                        intAttribute(propertyNames[k], properties[cornerOf(indices, t, k)]);
                    }
                }
                ascii(CLOSE_EMPTY);
            }
        }
    }

    /**
     * Writes text that only has ASCII characters.
     *
     * @param text text to write.
     * @throws IOException if the data cannot be written.
     */
    private void ascii(final String text) throws IOException {
        for (var i = 0; i < text.length(); i++) {
            put(text.charAt(i));
        }
    }

    /**
     * Writes one byte, flushing the buffer when it is full.
     *
     * @param value byte to write.
     * @throws IOException if the data cannot be written.
     */
    private void put(final int value) throws IOException {
        if (length == buffer.length) {
            flush();
        }
        buffer[length++] = (byte) value;
    }

    /**
     * Writes the buffer to the output.
     *
     * @throws IOException if the data cannot be written.
     */
    private void flush() throws IOException {
        out.write(buffer, 0, length);
        length = 0;
    }

    /**
     * Writes text as UTF-8 escaped for an attribute value. The characters that XML 1.0 forbids (control characters
     * other than tab, line feed and carriage return, unpaired surrogates and U+FFFE and U+FFFF) are replaced by
     * U+FFFD, and tab, line feed and carriage return are written as references so that parsers keep them.
     *
     * @param text text to write.
     * @throws IOException if the data cannot be written.
     */
    private void escaped(final String text) throws IOException {
        var i = 0;
        while (i < text.length()) {
            final var codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            switch (codePoint) {
                case '&' -> ascii("&amp;");
                case '<' -> ascii("&lt;");
                case '>' -> ascii("&gt;");
                case '"' -> ascii("&quot;");
                case '\'' -> ascii("&apos;");
                case '\t' -> ascii("&#9;");
                case '\n' -> ascii("&#10;");
                case '\r' -> ascii("&#13;");
                default -> utf8(isAllowed(codePoint) ? codePoint : REPLACEMENT);
            }
        }
    }

    /**
     * Indicates if XML 1.0 allows a code point. Code points that are surrogates (unpaired ones) are not allowed.
     *
     * @param codePoint code point, which is not tab, line feed or carriage return.
     * @return true if it is allowed.
     */
    private static boolean isAllowed(final int codePoint) {
        return codePoint >= ' ' && codePoint <= LAST_BMP_BEFORE_SURROGATES
                || codePoint >= FIRST_AFTER_SURROGATES && codePoint <= LAST_ALLOWED_BMP
                || codePoint >= SUPPLEMENTARY && codePoint <= Character.MAX_CODE_POINT;
    }

    /**
     * Writes a code point as UTF-8.
     *
     * @param codePoint code point that is not a surrogate.
     * @throws IOException if the data cannot be written.
     */
    private void utf8(final int codePoint) throws IOException {
        if (codePoint < ONE_BYTE_LIMIT) {
            put(codePoint);
        } else if (codePoint < TWO_BYTES_LIMIT) {
            put(TWO_BYTES_MARK | codePoint >> CONTINUATION_BITS);
            put(CONTINUATION_MARK | codePoint & CONTINUATION_MASK);
        } else if (codePoint < THREE_BYTES_LIMIT) {
            put(THREE_BYTES_MARK | codePoint >> (2 * CONTINUATION_BITS));
            put(CONTINUATION_MARK | codePoint >> CONTINUATION_BITS & CONTINUATION_MASK);
            put(CONTINUATION_MARK | codePoint & CONTINUATION_MASK);
        } else {
            put(FOUR_BYTES_MARK | codePoint >> THREE_CONTINUATIONS_BITS);
            put(CONTINUATION_MARK | codePoint >> (2 * CONTINUATION_BITS) & CONTINUATION_MASK);
            put(CONTINUATION_MARK | codePoint >> CONTINUATION_BITS & CONTINUATION_MASK);
            put(CONTINUATION_MARK | codePoint & CONTINUATION_MASK);
        }
    }

    /**
     * Kind of property that a chunk uses.
     */
    private enum PropertyKind {
        /**
         * No property.
         */
        NONE,

        /**
         * A base material.
         */
        BASE,

        /**
         * A group of colours.
         */
        COLORS,

        /**
         * A group of texture coordinates.
         */
        TEXTURE
    }

    /**
     * Image stored in the package.
     *
     * @param partName    name of the part, starting with a slash.
     * @param contentType media type of the image.
     */
    private record ImagePart(String partName, String contentType) {
    }

    /**
     * Object written for a chunk.
     *
     * @param id        identifier of the object.
     * @param transform values of its transform, or null if it has none.
     */
    private record ChunkEntry(int id, double[] transform) {
    }

    /**
     * Resource of the properties of a chunk.
     *
     * @param id      identifier of the resource, or -1 if there is none.
     * @param indices property index of each vertex, or null if the triangles do not have their own.
     */
    private record Properties(int id, int[] indices) {
    }

    /**
     * Assigns consecutive indices to tuples of integers, in the order in which they first appear, with a table of
     * primitive arrays (a map of boxed keys would use far more memory for the millions of vertices of a chunk).
     */
    private static final class IntTupleIndex {

        /**
         * Number of integers of each tuple.
         */
        private final int width;

        /**
         * Tuples by index.
         */
        private int[] keys;

        /**
         * Hash table with the index plus one of the tuple of each slot, or zero if it is empty.
         */
        private int[] table = new int[INITIAL_CAPACITY * 2];

        /**
         * Number of different tuples.
         */
        private int size;

        /**
         * Constructor.
         *
         * @param width number of integers of each tuple.
         */
        IntTupleIndex(final int width) {
            this.width = width;
            keys = new int[INITIAL_CAPACITY * width];
        }

        /**
         * Gets the number of different tuples.
         *
         * @return number of tuples.
         */
        int size() {
            return size;
        }

        /**
         * Gets a component of a tuple.
         *
         * @param index     index of the tuple.
         * @param component component, from 0 to the width minus one.
         * @return value.
         */
        int get(final int index, final int component) {
            return keys[index * width + component];
        }

        /**
         * Gets the index of a tuple, adding it if it is new.
         *
         * @param key tuple, which is copied.
         * @return index of the tuple.
         */
        int indexOf(final int[] key) {
            final var mask = table.length - 1;
            var slot = hash(key) & mask;
            var entry = table[slot];
            while (entry != 0) {
                if (matches(entry - 1, key)) {
                    return entry - 1;
                }
                slot = slot + 1 & mask;
                entry = table[slot];
            }
            final var index = size++;
            if ((index + 1) * width > keys.length) {
                keys = Arrays.copyOf(keys, keys.length * 2);
            }
            System.arraycopy(key, 0, keys, index * width, width);
            table[slot] = index + 1;
            if (size * 2 > table.length) {
                rehash();
            }
            return index;
        }

        /**
         * Doubles the table.
         */
        private void rehash() {
            table = new int[table.length * 2];
            final var mask = table.length - 1;
            final var key = new int[width];
            for (var index = 0; index < size; index++) {
                System.arraycopy(keys, index * width, key, 0, width);
                var slot = hash(key) & mask;
                while (table[slot] != 0) {
                    slot = slot + 1 & mask;
                }
                table[slot] = index + 1;
            }
        }

        /**
         * Indicates if a tuple is equal to a stored one.
         *
         * @param index index of the stored tuple.
         * @param key   tuple.
         * @return true if they are equal.
         */
        private boolean matches(final int index, final int[] key) {
            for (var k = 0; k < width; k++) {
                if (keys[index * width + k] != key[k]) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Computes the hash of a tuple.
         *
         * @param key tuple.
         * @return hash.
         */
        private int hash(final int[] key) {
            var h = 0;
            for (var k = 0; k < width; k++) {
                h = (h + key[k]) * HASH_MULTIPLIER;
                h ^= h >>> HASH_SHIFT;
            }
            return h;
        }
    }
}
