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

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.USDUpAxis;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The only way in which a USD scene is described: the chunk and material writers call the methods of this class, and
 * each subclass encodes the same calls (text in {@link USDALayerWriter}, crate in a binary layer), so both encodings
 * always hold the same prims.
 * <p>
 * The life cycle is {@link #begin(String, double, USDUpAxis)}, any number of nested {@link #beginPrim} /
 * {@link #endPrim()} pairs with their properties, and {@link #end()}. The paths of the open prims are kept here, as a
 * stack, so every encoder agrees on them.
 * <p>
 * Values of {@link #attribute(String, String, boolean, Object)} have a small closed set of Java types, chosen by the
 * USD type name:
 * <ul>
 *     <li>{@code bool}: {@link Boolean};</li>
 *     <li>{@code int} and {@code uchar}: {@link Integer}; {@code int64} and {@code uint64}: {@link Long};</li>
 *     <li>{@code float}: {@link Float}; {@code double}: {@link Double};</li>
 *     <li>{@code string} and {@code token}: {@link String}; {@code asset}: {@link String} with the path of the
 *     asset;</li>
 *     <li>tuples ({@code float2}, {@code float3}, {@code color3f}, {@code texCoord2f}, {@code double3},
 *     {@code matrix4d}...): {@code float[]} or {@code double[]} with the components (16 values, row by row, for
 *     matrices);</li>
 *     <li>small arrays (type ending in {@code []}): {@code String[]}, {@code int[]}, {@code float[]} or
 *     {@code double[]}; the components of the tuples of an array are consecutive.</li>
 * </ul>
 * Large arrays use {@link #floatArray}, {@link #intArray} and {@link #constantIntArray}, which never need a copy of
 * the data.
 */
public abstract class USDLayerWriter implements Closeable {

    /**
     * Separator of the names of the prims in a path.
     */
    private static final char SEPARATOR = '/';

    /**
     * Start of the message of an invalid name.
     */
    private static final String INVALID_NAME = "Invalid name: ";

    /**
     * Names of the prims that are open, from the outermost to the innermost.
     */
    private final List<String> names = new ArrayList<>();

    /**
     * Path of the innermost open prim, or {@code null} when it has not been built.
     */
    private String currentPath;

    /**
     * Starts the layer, writing its metadata.
     *
     * @param defaultPrim   name of the default prim.
     * @param metersPerUnit number of meters of a unit of the scene; positive and finite.
     * @param upAxis        up axis of the scene.
     * @throws IOException if the data cannot be written.
     * @throws GeometryDataException if a number is not finite.
     */
    public abstract void begin(String defaultPrim, double metersPerUnit, USDUpAxis upAxis)
            throws IOException, GeometryDataException;

    /**
     * Starts a prim, nested in the one that is open (if any). Implementations call {@link #pushPrim(String)}.
     *
     * @param typeName name of the type of the prim (e.g. {@code Mesh}).
     * @param name     name of the prim, which must be a valid identifier and unique among its siblings.
     * @param options  metadata of the prim; {@link PrimOptions#NONE} when it has none.
     * @throws IOException if the data cannot be written.
     */
    public abstract void beginPrim(String typeName, String name, PrimOptions options) throws IOException;

    /**
     * Ends the innermost prim. Implementations call {@link #popPrim()}.
     *
     * @throws IOException if the data cannot be written.
     */
    public abstract void endPrim() throws IOException;

    /**
     * Writes an attribute with a value that is kept in memory (scalars, tokens, assets, tuples and small arrays).
     *
     * @param type    USD type name (e.g. {@code float3}, {@code token[]}).
     * @param name    name of the attribute, which may have a namespace (e.g. {@code inputs:file}).
     * @param uniform true for a uniform attribute.
     * @param value   value, of the Java type that the class description gives for {@code type}.
     * @throws IOException if the data cannot be written or the value does not fit the type.
     * @throws GeometryDataException if a number is not finite.
     */
    public abstract void attribute(String type, String name, boolean uniform, Object value)
            throws IOException, GeometryDataException;

    /**
     * Writes an array of floats.
     *
     * @param type          USD type name of an array (e.g. {@code point3f[]}).
     * @param name          name of the attribute, which may have a namespace.
     * @param tupleSize     number of floats of each element of the array (1 for {@code float[]}).
     * @param values        values; only the first {@code count} are used and the array is not kept.
     * @param count         number of floats to write, a multiple of {@code tupleSize}.
     * @param interpolation interpolation of a primvar, or {@code null} for none.
     * @throws IOException if the data cannot be written or a value is not finite.
     * @throws GeometryDataException if a number is not finite.
     */
    public abstract void floatArray(String type, String name, int tupleSize, float[] values, int count,
                             String interpolation) throws IOException, GeometryDataException;

    /**
     * Writes an array of {@code int}.
     *
     * @param name   name of the attribute.
     * @param values values; only the first {@code count} are used and the array is not kept.
     * @param count  number of values to write.
     * @throws IOException           if the data cannot be written.
     * @throws GeometryDataException never in practice for integers; part of the common contract.
     */
    public abstract void intArray(String name, int[] values, int count) throws IOException, GeometryDataException;

    /**
     * Writes an array of {@code int} whose values are all equal, without building it ({@code faceVertexCounts} and
     * {@code curveVertexCounts}).
     *
     * @param name  name of the attribute.
     * @param value value of every element.
     * @param count number of elements.
     * @throws IOException if the data cannot be written.
     */
    public abstract void constantIntArray(String name, int value, long count) throws IOException;

    /**
     * Writes a relationship with one target.
     *
     * @param name       name of the relationship (e.g. {@code material:binding}).
     * @param targetPath path of the target prim.
     * @throws IOException if the data cannot be written.
     */
    public abstract void relationship(String name, String targetPath) throws IOException;

    /**
     * Ends the layer and writes everything that is pending, without closing the output.
     *
     * @throws IOException if the data cannot be written.
     */
    public abstract void end() throws IOException;

    /**
     * Writes an attribute connected to another one.
     *
     * @param type       USD type name of the attribute.
     * @param name       name of the attribute.
     * @param targetPath path of the attribute that it reads, e.g. {@code /Root/Mat/Shader.outputs:surface}.
     * @throws IOException if the data cannot be written.
     */
    abstract void connection(String type, String name, String targetPath) throws IOException;

    /**
     * Declares an attribute that has no value, like the outputs of the shaders ({@code token outputs:surface}). A
     * consumer that follows a connection (Blender, the {@code UsdShade} API) needs the output to be declared.
     *
     * @param type USD type name of the attribute.
     * @param name name of the attribute.
     * @throws IOException if the data cannot be written.
     */
    abstract void declaration(String type, String name) throws IOException;

    /**
     * Gets the number of bytes written so far, including those still buffered.
     *
     * @return number of bytes of the layer.
     */
    abstract long getLength();

    /**
     * Gets the path of the innermost open prim.
     *
     * @return path (e.g. {@code /Root/Mesh}), or {@code /} when no prim is open.
     */
    String getCurrentPath() {
        if (names.isEmpty()) {
            return String.valueOf(SEPARATOR);
        }
        if (currentPath == null) {
            final var builder = new StringBuilder();
            for (final var name : names) {
                builder.append(SEPARATOR).append(name);
            }
            currentPath = builder.toString();
        }
        return currentPath;
    }

    /**
     * Gets the number of prims that are open.
     *
     * @return depth, 0 when none is open.
     */
    int getDepth() {
        return names.size();
    }

    /**
     * Opens a prim in the stack of paths.
     *
     * @param name name of the prim.
     * @throws IllegalArgumentException if the name is not a valid identifier.
     */
    void pushPrim(final String name) {
        requireIdentifier(name, false);
        names.add(name);
        currentPath = null;
    }

    /**
     * Closes the innermost prim of the stack of paths.
     *
     * @throws IllegalStateException if no prim is open.
     */
    void popPrim() {
        if (names.isEmpty()) {
            throw new IllegalStateException("No prim is open");
        }
        names.remove(names.size() - 1);
        currentPath = null;
    }

    /**
     * Checks that a name can be written without escaping: ASCII letters, digits and underscores, not starting with a
     * digit, optionally joined by colons (namespaces) and followed by {@code []}.
     *
     * @param name      name to check.
     * @param qualified true if a namespace (colons) and the {@code []} suffix are allowed.
     * @throws IllegalArgumentException if the name is not valid.
     */
    static void requireIdentifier(final String name, final boolean qualified) {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("The name is empty");
        }
        var start = true;
        for (var i = 0; i < name.length(); i++) {
            final var c = name.charAt(i);
            final var letter = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_';
            final var digit = c >= '0' && c <= '9';
            if (qualified && c == ':' && !start) {
                start = true;
            } else if (qualified && c == '[' && !start && name.startsWith("[]", i) && i + 2 == name.length()) {
                return;
            } else if (letter || digit && !start) {
                start = false;
            } else {
                throw new IllegalArgumentException(INVALID_NAME + name);
            }
        }
        if (start) {
            throw new IllegalArgumentException(INVALID_NAME + name);
        }
    }

    /**
     * Metadata of a prim.
     *
     * @param kind        value of {@code kind}, or {@code null} for none.
     * @param displayName value of {@code displayName}, or {@code null} for none.
     * @param apiSchemas  applied API schemas (e.g. {@code MaterialBindingAPI}); never {@code null}.
     */
    public record PrimOptions(String kind, String displayName, List<String> apiSchemas) {

        /**
         * Options of a prim without metadata.
         */
        static final PrimOptions NONE = new PrimOptions(null, null, List.of());

        /**
         * Makes a defensive copy of the schemas; {@code null} means none.
         */
        public PrimOptions {
            apiSchemas = apiSchemas == null ? List.of() : List.copyOf(apiSchemas);
        }

        /**
         * Indicates if there is any metadata.
         *
         * @return true if there is none.
         */
        boolean isEmpty() {
            return kind == null && displayName == null && apiSchemas.isEmpty();
        }
    }
}
