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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Test helper that programmatically generates small PLY files (ASCII, binary little endian or binary big
 * endian) so that every data type, storage mode and face layout can be exercised without committing binaries.
 */
final class PLYTestFileBuilder {

    /**
     * ASCII storage format name.
     */
    static final String ASCII = "ascii";

    /**
     * Binary little endian storage format name.
     */
    static final String LITTLE = "binary_little_endian";

    /**
     * Binary big endian storage format name.
     */
    static final String BIG = "binary_big_endian";

    /**
     * All data type names supported by PLY files, including aliases.
     */
    static final List<String> TYPES = List.of("char", "uchar", "short", "ushort", "int", "uint", "float",
            "double", "int8", "uint8", "int16", "uint16", "int32", "uint32", "float32", "float64");

    /**
     * Value of the red color component of every generated vertex.
     */
    static final int RED = 10;

    /**
     * Value of the green color component of every generated vertex.
     */
    static final int GREEN = 20;

    /**
     * Value of the blue color component of every generated vertex.
     */
    static final int BLUE = 30;

    /**
     * Value of the alpha color component of every generated vertex.
     */
    static final int ALPHA = 40;

    /**
     * Value written for the diffuse red component. Green and blue are written 10 and 20 above.
     */
    static final int DIFFUSE_RED = 110;

    /**
     * Value written for the diffuse green component.
     */
    static final int DIFFUSE_GREEN = 120;

    /**
     * Value written for the diffuse blue component.
     */
    static final int DIFFUSE_BLUE = 130;

    /**
     * Increment of the value of the extra vertex scalar properties from one vertex to the next, when they vary.
     */
    static final int EXTRA_VALUE_STEP = 10;

    /**
     * Default vertices (x, y, z): a planar square plus an apex.
     */
    private static final double[][] DEFAULT_VERTICES = {
            {0, 0, 0}, {10, 0, 0}, {10, 10, 0}, {0, 10, 0}, {5, 5, 10}};

    /**
     * Default faces: three triangles.
     */
    private static final int[][] DEFAULT_FACES = {{0, 1, 2}, {0, 2, 3}, {0, 1, 4}};

    /**
     * Number of color components when only red, green and blue are generated.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of color components when alpha is also generated.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Number of coordinates of each vertex.
     */
    private static final int COORDINATES_PER_VERTEX = 3;

    /**
     * Size in bytes of the buffer used to write the data of a single vertex.
     */
    private static final int VERTEX_BUFFER_SIZE = 256;

    /**
     * Value written for the first extra vertex scalar. Following ones increase by one.
     */
    private static final int EXTRA_VALUE = 7;

    /**
     * Size in bytes of the buffer used to write the data of a single face.
     */
    private static final int FACE_BUFFER_SIZE = 512;

    /**
     * Storage format name.
     */
    private final String format;

    /**
     * Header comments.
     */
    private final List<String> comments = new ArrayList<>();

    /**
     * Data type of coordinates.
     */
    private String coordType = "float";

    /**
     * Data type of colors or null if there are no colors.
     */
    private String colorType;

    /**
     * Number of color components.
     */
    private int colorComponents = RGB_COMPONENTS;

    /**
     * Data type of normals or null if there are no normals.
     */
    private String normalType;

    /**
     * Data type of texture coordinates or null if there are none.
     */
    private String textureType;

    /**
     * Data type of diffuse colors or null if there are none.
     */
    private String diffuseColorType;

    /**
     * Name of the horizontal texture coordinate of vertices.
     */
    private String textureUName = "s";

    /**
     * Name of the vertical texture coordinate of vertices.
     */
    private String textureVName = "t";

    /**
     * Data type of the number of indices of each face.
     */
    private String faceLengthType = "uchar";

    /**
     * Data type of face indices.
     */
    private String faceIndexType = "int";

    /**
     * Vertices to be written.
     */
    private final double[][] vertices = DEFAULT_VERTICES;

    /**
     * Faces to be written.
     */
    private int[][] faces = DEFAULT_FACES;

    /**
     * Name of the face list containing vertex indices.
     */
    private String indexListName = "vertex_indices";

    /**
     * Data type of the extra vertex scalar properties.
     */
    private String extraVertexType = "float";

    /**
     * Names of extra vertex scalar properties, which the loader does not interpret.
     */
    private final List<String> extraVertexNames = new ArrayList<>();

    /**
     * Indicates whether the value of the extra vertex scalar properties changes on every vertex.
     */
    private boolean extraVertexValuesVary;

    /**
     * Extra face properties written before the list of vertex indices.
     */
    private final List<ExtraFaceProperty> leadingFaceProperties = new ArrayList<>();

    /**
     * Extra face properties written after the list of vertex indices.
     */
    private final List<ExtraFaceProperty> trailingFaceProperties = new ArrayList<>();

    /**
     * Constructor.
     *
     * @param format storage format name.
     */
    PLYTestFileBuilder(final String format) {
        this.format = format;
    }

    /**
     * Sets data type of coordinates.
     *
     * @param type data type name.
     * @return this instance.
     */
    PLYTestFileBuilder coordType(final String type) {
        coordType = type;
        return this;
    }

    /**
     * Enables colors.
     *
     * @param type       data type name.
     * @param components number of components (3 or 4).
     * @return this instance.
     */
    PLYTestFileBuilder colors(final String type, final int components) {
        colorType = type;
        colorComponents = components;
        return this;
    }

    /**
     * Enables normals (0, 0, 1).
     *
     * @param type data type name.
     * @return this instance.
     */
    PLYTestFileBuilder normals(final String type) {
        normalType = type;
        return this;
    }

    /**
     * Enables texture coordinates (named s, t unless changed with {@link #textureNames(String, String)}), with
     * values 1 and 2 on every vertex.
     *
     * @param type data type name.
     * @return this instance.
     */
    PLYTestFileBuilder texture(final String type) {
        textureType = type;
        return this;
    }

    /**
     * Sets the names of the vertex texture coordinates.
     *
     * @param u name of the horizontal coordinate.
     * @param v name of the vertical coordinate.
     * @return this instance.
     */
    PLYTestFileBuilder textureNames(final String u, final String v) {
        textureUName = u;
        textureVName = v;
        return this;
    }

    /**
     * Enables diffuse colors ({@code diffuse_red}, {@code diffuse_green} and {@code diffuse_blue}), written
     * after the colors.
     *
     * @param type data type name.
     * @return this instance.
     */
    PLYTestFileBuilder diffuseColors(final String type) {
        diffuseColorType = type;
        return this;
    }

    /**
     * Sets data types of the face list.
     *
     * @param lengthType data type of list length.
     * @param indexType  data type of list values.
     * @return this instance.
     */
    PLYTestFileBuilder faceTypes(final String lengthType, final String indexType) {
        faceLengthType = lengthType;
        faceIndexType = indexType;
        return this;
    }

    /**
     * Sets faces to be written.
     *
     * @param faces faces.
     * @return this instance.
     */
    PLYTestFileBuilder faces(final int[][] faces) {
        this.faces = faces;
        return this;
    }

    /**
     * Removes the face element, so that the file is a point cloud.
     *
     * @return this instance.
     */
    PLYTestFileBuilder withoutFaceElement() {
        faces = null;
        return this;
    }

    /**
     * Sets the name of the face list containing vertex indices.
     *
     * @param name list name.
     * @return this instance.
     */
    PLYTestFileBuilder indexListName(final String name) {
        indexListName = name;
        return this;
    }

    /**
     * Adds scalar vertex properties that the loader does not interpret.
     *
     * @param type  data type name.
     * @param names property names.
     * @return this instance.
     */
    PLYTestFileBuilder extraVertexScalars(final String type, final String... names) {
        extraVertexType = type;
        extraVertexNames.addAll(List.of(names));
        return this;
    }

    /**
     * Makes the value of the extra vertex scalar properties of vertex {@code v} equal to
     * {@code 7 + i + EXTRA_VALUE_STEP * v}, where {@code i} is the position of the property among the extra ones,
     * instead of {@code 7 + i} for all vertices.
     *
     * @return this instance.
     */
    PLYTestFileBuilder varyingExtraVertexValues() {
        extraVertexValuesVary = true;
        return this;
    }

    /**
     * Adds a scalar face property before the list of vertex indices.
     *
     * @param name property name.
     * @param type data type name.
     * @return this instance.
     */
    PLYTestFileBuilder leadingFaceScalar(final String name, final String type) {
        leadingFaceProperties.add(new ExtraFaceProperty(name, null, type, 1, null));
        return this;
    }

    /**
     * Adds a scalar face property after the list of vertex indices.
     *
     * @param name property name.
     * @param type data type name.
     * @return this instance.
     */
    PLYTestFileBuilder trailingFaceScalar(final String name, final String type) {
        trailingFaceProperties.add(new ExtraFaceProperty(name, null, type, 1, null));
        return this;
    }

    /**
     * Adds a list face property before the list of vertex indices.
     *
     * @param name       property name.
     * @param lengthType data type of list length.
     * @param type       data type of list values.
     * @param count      number of values in the list.
     * @return this instance.
     */
    PLYTestFileBuilder leadingFaceList(final String name, final String lengthType, final String type,
                                       final int count) {
        leadingFaceProperties.add(new ExtraFaceProperty(name, lengthType, type, count, null));
        return this;
    }

    /**
     * Adds a list face property after the list of vertex indices.
     *
     * @param name       property name.
     * @param lengthType data type of list length.
     * @param type       data type of list values.
     * @param count      number of values in the list.
     * @return this instance.
     */
    PLYTestFileBuilder trailingFaceList(final String name, final String lengthType, final String type,
                                        final int count) {
        trailingFaceProperties.add(new ExtraFaceProperty(name, lengthType, type, count, null));
        return this;
    }

    /**
     * Adds a face property whose values are given for each face, before or after the list of vertex indices.
     *
     * @param name       property name.
     * @param lengthType data type of list length, or null for a scalar property.
     * @param type       data type of values.
     * @param values     values of each face (one value for a scalar), in the order of the faces.
     * @param leading    true to write it before the list of vertex indices, false to write it after.
     * @return this instance.
     */
    PLYTestFileBuilder faceValues(final String name, final String lengthType, final String type,
                                  final double[][] values, final boolean leading) {
        final var property = new ExtraFaceProperty(name, lengthType, type, 0, values);
        (leading ? leadingFaceProperties : trailingFaceProperties).add(property);
        return this;
    }

    /**
     * Adds a header comment.
     *
     * @param comment comment.
     * @return this instance.
     */
    PLYTestFileBuilder comment(final String comment) {
        comments.add(comment);
        return this;
    }

    /**
     * Builds the file content.
     *
     * @return file bytes.
     * @throws IOException if an I/O error occurs.
     */
    byte[] build() throws IOException {
        final var out = new ByteArrayOutputStream();
        out.write(header().getBytes(StandardCharsets.US_ASCII));

        final var ascii = ASCII.equals(format);
        final var order = BIG.equals(format) ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        final var text = new StringBuilder();

        for (var vertexNumber = 0; vertexNumber < vertices.length; vertexNumber++) {
            final var vertex = vertices[vertexNumber];
            final var values = new ArrayList<String>();
            final var buffer = ByteBuffer.allocate(VERTEX_BUFFER_SIZE).order(order);
            for (var i = 0; i < COORDINATES_PER_VERTEX; i++) {
                put(ascii, values, buffer, coordType, vertex[i]);
            }
            if (normalType != null) {
                put(ascii, values, buffer, normalType, 0);
                put(ascii, values, buffer, normalType, 0);
                put(ascii, values, buffer, normalType, 1);
            }
            if (colorType != null) {
                put(ascii, values, buffer, colorType, RED);
                put(ascii, values, buffer, colorType, GREEN);
                put(ascii, values, buffer, colorType, BLUE);
                if (colorComponents == RGBA_COMPONENTS) {
                    put(ascii, values, buffer, colorType, ALPHA);
                }
            }
            if (diffuseColorType != null) {
                put(ascii, values, buffer, diffuseColorType, DIFFUSE_RED);
                put(ascii, values, buffer, diffuseColorType, DIFFUSE_GREEN);
                put(ascii, values, buffer, diffuseColorType, DIFFUSE_BLUE);
            }
            if (textureType != null) {
                put(ascii, values, buffer, textureType, 1);
                put(ascii, values, buffer, textureType, 2);
            }
            for (var i = 0; i < extraVertexNames.size(); i++) {
                put(ascii, values, buffer, extraVertexType,
                        EXTRA_VALUE + i + (extraVertexValuesVary ? EXTRA_VALUE_STEP * vertexNumber : 0));
            }
            if (ascii) {
                text.append(String.join(" ", values)).append("\n");
            } else {
                out.write(buffer.array(), 0, buffer.position());
            }
        }

        for (var faceNumber = 0; faceNumber < (faces == null ? 0 : faces.length); faceNumber++) {
            final var face = faces[faceNumber];
            final var values = new ArrayList<String>();
            final var buffer = ByteBuffer.allocate(FACE_BUFFER_SIZE).order(order);
            for (final var extra : leadingFaceProperties) {
                extra.put(ascii, values, buffer, faceNumber);
            }
            put(ascii, values, buffer, faceLengthType, face.length);
            for (final var index : face) {
                put(ascii, values, buffer, faceIndexType, index);
            }
            for (final var extra : trailingFaceProperties) {
                extra.put(ascii, values, buffer, faceNumber);
            }
            if (ascii) {
                text.append(String.join(" ", values)).append("\n");
            } else {
                out.write(buffer.array(), 0, buffer.position());
            }
        }

        if (ascii) {
            out.write(text.toString().getBytes(StandardCharsets.US_ASCII));
        }
        return out.toByteArray();
    }

    /**
     * Writes the generated file.
     *
     * @param dir  directory where file is written.
     * @param name file name.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    File write(final Path dir, final String name) throws IOException {
        return writeBytes(dir, name, build());
    }

    /**
     * Writes bytes into a file.
     *
     * @param dir   directory where file is written.
     * @param name  file name.
     * @param bytes content.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    static File writeBytes(final Path dir, final String name, final byte[] bytes) throws IOException {
        final var path = dir.resolve(name);
        Files.write(path, bytes);
        return path.toFile();
    }

    /**
     * Writes a text file using ASCII encoding.
     *
     * @param dir  directory where file is written.
     * @param name file name.
     * @param text content.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    static File writeText(final Path dir, final String name, final String text) throws IOException {
        return writeBytes(dir, name, text.getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * Builds the textual header.
     *
     * @return header text.
     */
    private String header() {
        final var b = new StringBuilder("ply\nformat ").append(format).append(" 1.0\n");
        for (final var comment : comments) {
            b.append("comment ").append(comment).append("\n");
        }
        b.append("obj_info generated by tests\n");
        b.append("element vertex ").append(vertices.length).append("\n");
        for (final var name : new String[]{"x", "y", "z"}) {
            b.append("property ").append(coordType).append(" ").append(name).append("\n");
        }
        if (normalType != null) {
            for (final var name : new String[]{"nx", "ny", "nz"}) {
                b.append("property ").append(normalType).append(" ").append(name).append("\n");
            }
        }
        if (colorType != null) {
            final var names = colorComponents == RGBA_COMPONENTS ? new String[]{"red", "green", "blue", "alpha"}
                    : new String[]{"red", "green", "blue"};
            for (final var name : names) {
                b.append("property ").append(colorType).append(" ").append(name).append("\n");
            }
        }
        if (diffuseColorType != null) {
            for (final var name : new String[]{"diffuse_red", "diffuse_green", "diffuse_blue"}) {
                b.append("property ").append(diffuseColorType).append(" ").append(name).append("\n");
            }
        }
        if (textureType != null) {
            b.append("property ").append(textureType).append(" ").append(textureUName).append("\n");
            b.append("property ").append(textureType).append(" ").append(textureVName).append("\n");
        }
        for (final var name : extraVertexNames) {
            b.append("property ").append(extraVertexType).append(" ").append(name).append("\n");
        }
        if (faces != null) {
            b.append("element face ").append(faces.length).append("\n");
            for (final var extra : leadingFaceProperties) {
                extra.appendHeader(b);
            }
            b.append("property list ").append(faceLengthType).append(" ").append(faceIndexType)
                    .append(" ").append(indexListName).append("\n");
            for (final var extra : trailingFaceProperties) {
                extra.appendHeader(b);
            }
        }
        b.append("end_header\n");
        return b.toString();
    }

    /**
     * Appends a value either as text or as binary.
     *
     * @param ascii  true to write text.
     * @param values text values.
     * @param buffer binary buffer.
     * @param type   data type name.
     * @param value  value to write.
     */
    private static void put(final boolean ascii, final List<String> values, final ByteBuffer buffer,
                            final String type, final double value) {
        final var floating = type.startsWith("float") || "double".equals(type);
        if (ascii) {
            values.add(floating ? Double.toString(value) : Long.toString((long) value));
            return;
        }

        switch (type) {
            case "char", "uchar", "int8", "uint8" -> buffer.put((byte) value);
            case "short", "ushort", "int16", "uint16" -> buffer.putShort((short) value);
            case "int", "uint", "int32", "uint32" -> buffer.putInt((int) value);
            case "float", "float32" -> buffer.putFloat((float) value);
            default -> buffer.putDouble(value);
        }
    }

    /**
     * Extra face property that the loader does not interpret, either scalar or list.
     *
     * @param name       property name.
     * @param lengthType data type of list length, or null for a scalar.
     * @param type       data type of values.
     * @param count      number of values written (1 for a scalar).
     * @param perFace    values written for each face, or null to write {@code count} values 1, 2, 3...
     */
    private record ExtraFaceProperty(String name, String lengthType, String type, int count, double[][] perFace) {

        /**
         * Appends the header declaration of this property.
         *
         * @param header header being built.
         */
        void appendHeader(final StringBuilder header) {
            header.append("property ");
            if (lengthType != null) {
                header.append("list ").append(lengthType).append(" ");
            }
            header.append(type).append(" ").append(name).append("\n");
        }

        /**
         * Appends the values of this property for a face.
         *
         * @param ascii  true to write text.
         * @param values text values.
         * @param buffer binary buffer.
         * @param face   number of the face being written.
         */
        void put(final boolean ascii, final List<String> values, final ByteBuffer buffer, final int face) {
            final var faceValues = perFace != null ? perFace[face] : null;
            final var n = faceValues != null ? faceValues.length : count;
            if (lengthType != null) {
                PLYTestFileBuilder.put(ascii, values, buffer, lengthType, n);
            }
            for (var i = 0; i < n; i++) {
                PLYTestFileBuilder.put(ascii, values, buffer, type, faceValues != null ? faceValues[i] : i + 1);
            }
        }
    }
}
