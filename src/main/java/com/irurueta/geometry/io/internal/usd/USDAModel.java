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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.USDUpAxis;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What {@link USDASceneReader} found in a USDA layer: its structure and the positions of the data that was staged, never
 * the data. The arrays that grow with the geometry (positions, normals, texture coordinates, colours, extra attributes
 * and indices) were written, in little-endian, to the temporary file of a {@link ChunkStaging}, and a
 * {@link StagedArray} only holds where each one is. Floats take {@link Float#BYTES} bytes and integers
 * {@link Integer#BYTES} bytes.
 * <p>
 * Materials are small, so they are built in memory: {@link #getMaterials()} has one {@link Material} for each
 * {@code Material} prim that a geometry prim uses, shared by all of its prims, and {@link #getNetworks()} keeps the
 * shader networks they were built from. Instances own the temporary file, which is deleted by {@link #close()}.
 */
public final class USDAModel implements AutoCloseable {

    /**
     * Unit of the coordinates.
     */
    private final double metersPerUnit;

    /**
     * Axis that points up.
     */
    private final USDUpAxis upAxis;

    /**
     * Geometry prims, in the order of the layer.
     */
    private final List<Primitive> primitives;

    /**
     * Shader networks of the material prims, in the order of the layer.
     */
    private final List<Network> networks;

    /**
     * Materials by the path of their prim.
     */
    private final Map<String, Material> materials;

    /**
     * Asset paths of the images used by the textures, each one once, in the order they are found.
     */
    private final List<String> images;

    /**
     * Staging with the arrays.
     */
    private final ChunkStaging staging;

    /**
     * Constructor.
     *
     * @param metersPerUnit unit of the coordinates in meters.
     * @param upAxis        axis that points up.
     * @param primitives    geometry prims.
     * @param networks      shader networks.
     * @param materials     materials by the path of their prim.
     * @param images        asset paths of the images.
     * @param staging       finished staging that holds the arrays, whose temporary file is owned by the model.
     * @throws NullPointerException if any argument is {@code null}.
     */
    USDAModel(final double metersPerUnit, final USDUpAxis upAxis, final List<Primitive> primitives,
              final List<Network> networks, final Map<String, Material> materials, final List<String> images,
              final ChunkStaging staging) {
        this.metersPerUnit = metersPerUnit;
        this.upAxis = Objects.requireNonNull(upAxis, "upAxis is required");
        this.primitives = List.copyOf(primitives);
        this.networks = List.copyOf(networks);
        this.materials = Map.copyOf(materials);
        this.images = List.copyOf(images);
        this.staging = Objects.requireNonNull(staging, "staging is required");
    }

    /**
     * Deletes the temporary file with the arrays.
     */
    @Override
    public void close() {
        staging.close();
    }

    /**
     * Gets the unit of the coordinates.
     *
     * @return meters for each unit.
     */
    public double getMetersPerUnit() {
        return metersPerUnit;
    }

    /**
     * Gets the axis that points up.
     *
     * @return up axis.
     */
    public USDUpAxis getUpAxis() {
        return upAxis;
    }

    /**
     * Gets the geometry prims.
     *
     * @return the prims, in the order of the layer.
     */
    public List<Primitive> getPrimitives() {
        return primitives;
    }

    /**
     * Gets the materials that geometry prims use. A prim that uses none of them has no entry for its material path
     * (see {@link Primitive#materialPath()}).
     *
     * @return materials by the path of their prim.
     */
    public Map<String, Material> getMaterials() {
        return materials;
    }

    /**
     * Gets the asset paths of the images that the textures of the materials read.
     *
     * @return asset paths, each one once. The identifier of the {@link Texture} of an image is its position.
     */
    public List<String> getImages() {
        return images;
    }

    /**
     * Gets the staging that holds the arrays. It has been finished, so {@link ChunkStaging#openFileAccess()} can read
     * it.
     *
     * @return the staging.
     */
    public ChunkStaging getStaging() {
        return staging;
    }

    /**
     * Gets the shader networks of the {@code Material} prims.
     *
     * @return the networks, in the order of the layer.
     */
    List<Network> getNetworks() {
        return networks;
    }

    /**
     * Position of an array in the staging.
     *
     * @param offset     position in bytes of the first value.
     * @param count      number of values (floats or integers, tuples flattened).
     * @param components number of values of each element: 1 for scalars, 2 for texture coordinates and 3 for
     *                   positions, normals and colours.
     * @param constant   true if the array has one element for the whole prim ({@code interpolation = "constant"}),
     *                   to be expanded when the chunk is built, and false if it has one for each vertex.
     */
    public record StagedArray(long offset, long count, int components, boolean constant) {

        /**
         * Gets the number of elements.
         *
         * @return number of values divided by the components of each element.
         */
        long elements() {
            return count / components;
        }
    }

    /**
     * Extra attribute of a prim, from a primvar that is not one of the standard ones.
     *
     * @param name  name of the primvar without {@code primvars:}.
     * @param array position of its values.
     */
    public record NamedArray(String name, StagedArray array) {
    }

    /**
     * Geometry prim: a {@code Mesh} of triangles, a {@code Points} or a linear {@code BasisCurves}.
     *
     * @param type                          type of the primitives. Lines have two points for each segment and no
     *                                      indices.
     * @param path                          path of the prim.
     * @param name                          name of the chunk: the display name of the prim, or its name.
     * @param transform                     4x4 matrix with column vectors in column-major order that takes the points to
     *                                      the root of the layer, or null if it is the identity.
     * @param points                        positions.
     * @param normals                       normals, or null.
     * @param textureCoordinates            first set of texture coordinates ({@code primvars:st}), or null.
     * @param secondTextureCoordinates      second set of texture coordinates ({@code primvars:st1}), or null.
     * @param colors                        {@code primvars:displayColor}, or null.
     * @param opacities                     {@code primvars:displayOpacity}, or null.
     * @param indices                       {@code faceVertexIndices} of a mesh, or null.
     * @param attributes                    other float primvars.
     * @param materialPath                  path of the material that it is bound to, or null if it has none.
     * @param doubleSided                   true if the prim is double sided.
     */
    public record Primitive(PrimitiveType type, String path, String name, double[] transform, StagedArray points,
                     StagedArray normals, StagedArray textureCoordinates, StagedArray secondTextureCoordinates,
                     StagedArray colors, StagedArray opacities, StagedArray indices, List<NamedArray> attributes,
                     String materialPath, boolean doubleSided) {

        /**
         * Constructor that copies the list of attributes and the matrix.
         */
        public Primitive {
            attributes = List.copyOf(attributes);
            transform = transform != null ? transform.clone() : null;
        }

        /**
         * Gets the number of vertices.
         *
         * @return number of points.
         */
        public long vertexCount() {
            return points.elements();
        }
    }

    /**
     * Shader prim.
     *
     * @param path        path of the prim.
     * @param id          {@code info:id}, or null.
     * @param values      values of the inputs (without {@code inputs:}), as given by {@link USDAParser}.
     * @param connections paths of the outputs that the inputs read (without {@code inputs:}), such as
     *                    {@code /Root/Mat/Tex.outputs:rgb}.
     */
    record Shader(String path, String id, Map<String, Object> values, Map<String, String> connections) {

        /**
         * Constructor that copies the maps.
         */
        Shader {
            values = Map.copyOf(values);
            connections = Map.copyOf(connections);
        }
    }

    /**
     * Shader network of a {@code Material} prim.
     *
     * @param path    path of the prim.
     * @param surface path of the shader that {@code outputs:surface} reads, or null.
     * @param shaders shaders of the material by path.
     */
    record Network(String path, String surface, Map<String, Shader> shaders) {

        /**
         * Constructor that copies the map.
         */
        Network {
            shaders = Map.copyOf(shaders);
        }
    }
}
