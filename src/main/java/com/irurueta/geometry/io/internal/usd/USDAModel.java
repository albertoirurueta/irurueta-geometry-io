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
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.USDUpAxis;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.StagedDeformation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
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
 * shader networks they were built from.
 * <p>
 * An animated reading also writes the time samples of points and normals in the temporary file of a second staging.
 * Instances own the temporary files, which are deleted by {@link #close()}.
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
     * Staging with the frames of points and normals, or null if there are none or it has been handed over.
     */
    private ChunkStaging frames;

    /**
     * What an animated reading keeps to build the scene, or null for a static one.
     */
    private USDAStructure structure;

    /**
     * Deletes the temporary files of the deformations.
     */
    private final List<Runnable> resources = new ArrayList<>();

    /**
     * Number of primitives that still have to be read and use each temporary file of the deformations.
     */
    private final Map<ChunkStaging, Integer> users = new IdentityHashMap<>();

    /**
     * Scene of an animated reading, or null if it has not been built.
     */
    private Scene scene;

    /**
     * Binding of each primitive to the scene, empty if it has not been built.
     */
    private List<Binding> bindings = List.of();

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
     * Deletes the temporary file with the arrays, that of the frames unless it has been handed over, and those of the
     * deformations of the scene.
     */
    @Override
    public void close() {
        resources.forEach(Runnable::run);
        resources.clear();
        staging.close();
        if (frames != null) {
            frames.close();
            frames = null;
        }
    }

    /**
     * Releases a temporary file of a deformation when a primitive that uses it has been read. It is deleted when no
     * other primitive needs it.
     *
     * @param file temporary file.
     */
    public void release(final ChunkStaging file) {
        if (users.merge(file, -1, Integer::sum) > 0) {
            file.closeFileAccess();
        } else {
            users.remove(file);
            file.close();
        }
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
     * Gets the scene of an animated reading.
     *
     * @return scene built by {@link USDASceneBuilder#build(USDAModel)}, or null if it has not been built.
     */
    public Scene getScene() {
        return scene;
    }

    /**
     * Gets the binding of a primitive to the scene.
     *
     * @param primitive position of the primitive in {@link #getPrimitives()}.
     * @return binding, or null if the scene has not been built.
     * @throws IndexOutOfBoundsException if the scene has been built and there is no primitive at that position.
     */
    public Binding getBinding(final int primitive) {
        return scene != null ? bindings.get(primitive) : null;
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
     * Gets the staging that holds the frames of the points and normals of an animated reading, which has been finished.
     *
     * @return the staging, or null if no prim has frames or it has been handed over.
     */
    ChunkStaging getFrames() {
        return frames;
    }

    /**
     * Hands over the staging of the frames, so that {@link #close()} no longer deletes its file: the caller has to
     * close it.
     *
     * @return the staging, or null if no prim has frames or it had already been handed over.
     */
    ChunkStaging takeFrames() {
        final var result = frames;
        frames = null;
        return result;
    }

    /**
     * Gets what an animated reading keeps to build the scene.
     *
     * @return structure of the layer, or null if it was read as static.
     */
    USDAStructure getStructure() {
        return structure;
    }

    /**
     * Sets what an animated reading keeps to build the scene.
     *
     * @param newStructure structure of the layer.
     */
    void setStructure(final USDAStructure newStructure) {
        structure = newStructure;
    }

    /**
     * Sets the staging of the frames, which is then owned by the model.
     *
     * @param newFrames finished staging.
     */
    void setFrames(final ChunkStaging newFrames) {
        frames = newFrames;
    }

    /**
     * Sets the scene of an animated reading.
     *
     * @param newScene    scene.
     * @param newBindings binding of each primitive, in the order of {@link #getPrimitives()}.
     */
    void setScene(final Scene newScene, final List<Binding> newBindings) {
        bindings = List.copyOf(newBindings);
        scene = newScene;
    }

    /**
     * Keeps a resource that {@link #close()} must release.
     *
     * @param closer releases the resource.
     */
    void addResource(final Runnable closer) {
        resources.add(closer);
    }

    /**
     * Counts a primitive that uses a temporary file of a deformation, which several can share.
     *
     * @param file temporary file.
     */
    void retain(final ChunkStaging file) {
        users.merge(file, 1, Integer::sum);
    }

    /**
     * How a primitive belongs to the scene.
     *
     * @param node        node of its prim in the scene.
     * @param deformation skin and blend shapes that deform it, or null if nothing does. Its files are deleted by
     *                    {@link USDAModel#close()}.
     */
    public record Binding(int node, StagedDeformation deformation) {
    }

    /**
     * How the elements of an array are assigned to a prim. {@code varying} is read as {@link #VERTEX}.
     */
    public enum Interpolation {

        /**
         * One element for each point.
         */
        VERTEX,

        /**
         * One element for each corner of the faces of a mesh.
         */
        FACE_VARYING,

        /**
         * One element for each face of a mesh or segment of a curve.
         */
        UNIFORM,

        /**
         * One element for the whole prim.
         */
        CONSTANT
    }

    /**
     * Position of an array in the staging.
     *
     * @param offset        position in bytes of the first value.
     * @param count         number of values (floats or integers, tuples flattened).
     * @param components    number of values of each element: 1 for scalars, 2 for texture coordinates and 3 for
     *                      positions, normals and colours.
     * @param interpolation how the elements are assigned to the prim. An array of points is never
     *                      {@link Interpolation#UNIFORM} nor {@link Interpolation#FACE_VARYING}, and one of curves is
     *                      never {@link Interpolation#FACE_VARYING}.
     * @param indices       integers that give the element of each point, corner or face of an indexed primvar, or null if
     *                      it is not indexed. A constant array is never indexed.
     */
    public record StagedArray(long offset, long count, int components, Interpolation interpolation,
                              StagedArray indices) {

        /**
         * Constructor of an array that is not indexed, with one element for each vertex or one for the whole prim.
         *
         * @param offset     position in bytes of the first value.
         * @param count      number of values.
         * @param components number of values of each element.
         * @param constant   true if the array has one element for the whole prim.
         */
        public StagedArray(final long offset, final long count, final int components, final boolean constant) {
            this(offset, count, components, constant ? Interpolation.CONSTANT : Interpolation.VERTEX, null);
        }

        /**
         * Tells whether the array has one element for the whole prim, to be expanded when the chunk is built.
         *
         * @return true if the interpolation is constant.
         */
        public boolean constant() {
            return interpolation == Interpolation.CONSTANT;
        }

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
     * A time sample of the points or normals of a prim, whose values are in the staging of the frames: x, y and z of
     * each element, as little-endian floats.
     *
     * @param time     time code of the sample, which is finite.
     * @param offset   position in bytes of the first value, a multiple of the size of an element.
     * @param elements number of elements.
     */
    record Frame(double time, long offset, long elements) {
    }

    /**
     * Subset of the faces of a mesh that has its own material.
     *
     * @param offset       position in bytes of the face indices, which are integers lower than the number of faces.
     * @param count        number of face indices.
     * @param ascending    true if the face indices never decrease.
     * @param materialPath path of the material, or null if the faces of the subset only show their vertex colours.
     */
    public record MaterialSubset(long offset, long count, boolean ascending, String materialPath) {
    }

    /**
     * Topology of a prim that cannot be turned into chunks directly: a mesh with faces that are not triangles, that is
     * left-handed or has material subsets, or any prim with indexed, {@code uniform} or {@code faceVarying} arrays.
     *
     * @param countsOffset position in bytes of {@code faceVertexCounts}, one integer for each face, or -1 if the prim is
     *                     not a mesh.
     * @param faces        number of faces of a mesh or of segments of a curve, or 0 for points. Faces with fewer than 3
     *                     corners are counted.
     * @param corners      number of corners of the faces of a mesh, those of faces with fewer than 3 included, or number
     *                     of points of the other prims.
     * @param triangles    number of triangles of the faces of a mesh, or 0 for the other prims.
     * @param leftHanded   true if the faces of the mesh are left-handed.
     * @param subsets      material subsets, in the order of the layer. A face in several of them gets the first one.
     */
    public record Topology(long countsOffset, long faces, long corners, long triangles, boolean leftHanded,
                           List<MaterialSubset> subsets) {

        /**
         * Constructor that copies the list of subsets.
         */
        public Topology {
            subsets = List.copyOf(subsets);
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
     * Geometry prim: a {@code Mesh}, a {@code Points} or a linear {@code BasisCurves}.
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
     * @param topology                      description of the general topology, or null if the arrays can be turned into
     *                                      chunks directly: the faces are triangles and right-handed, there are no
     *                                      subsets and no array is indexed, {@code uniform} or {@code faceVarying}.
     */
    public record Primitive(PrimitiveType type, String path, String name, double[] transform, StagedArray points,
                     StagedArray normals, StagedArray textureCoordinates, StagedArray secondTextureCoordinates,
                     StagedArray colors, StagedArray opacities, StagedArray indices, List<NamedArray> attributes,
                     String materialPath, boolean doubleSided, Topology topology) {

        /**
         * Constructor that copies the list of attributes and the matrix.
         */
        public Primitive {
            attributes = List.copyOf(attributes);
            transform = transform != null ? transform.clone() : null;
        }

        /**
         * Constructor of a prim without general topology.
         *
         * @param type                     type of the primitives.
         * @param path                     path of the prim.
         * @param name                     name of the chunk.
         * @param transform                transform, or null.
         * @param points                   positions.
         * @param normals                  normals, or null.
         * @param textureCoordinates       first set of texture coordinates, or null.
         * @param secondTextureCoordinates second set of texture coordinates, or null.
         * @param colors                   colours, or null.
         * @param opacities                opacities, or null.
         * @param indices                  indices of the faces, or null.
         * @param attributes               other primvars.
         * @param materialPath             path of the material, or null.
         * @param doubleSided              true if the prim is double sided.
         */
        // the parameters are the components of the record that a prim without general topology has
        @SuppressWarnings("checkstyle:ParameterNumber")
        public Primitive(final PrimitiveType type, final String path, final String name, final double[] transform,
                         final StagedArray points, final StagedArray normals, final StagedArray textureCoordinates,
                         final StagedArray secondTextureCoordinates, final StagedArray colors,
                         final StagedArray opacities, final StagedArray indices, final List<NamedArray> attributes,
                         final String materialPath, final boolean doubleSided) {
            this(type, path, name, transform, points, normals, textureCoordinates, secondTextureCoordinates, colors,
                    opacities, indices, attributes, materialPath, doubleSided, null);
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
     * @param samples     time samples of the inputs (without {@code inputs:}): all of them for the inputs that can be
     *                    animated when the reading is animated, or else only the earliest one.
     */
    record Shader(String path, String id, Map<String, Object> values, Map<String, String> connections,
                  Map<String, USDASamples> samples) {

        /**
         * Constructor that copies the maps.
         */
        Shader {
            values = Map.copyOf(values);
            connections = Map.copyOf(connections);
            samples = Map.copyOf(samples);
        }

        /**
         * Gets the value of an input.
         *
         * @param input name of the input without {@code inputs:}.
         * @return its default value, or that of its earliest sample if it has no default, in the form in which the
         * parser gives default values; or null if it has neither or that sample is blocked.
         */
        Object value(final String input) {
            final var value = values.get(input);
            final var inputSamples = samples.get(input);
            if (value != null || inputSamples == null || inputSamples.isEmpty()) {
                return value;
            }
            final var numbers = inputSamples.valuesAt(0);
            if (numbers == null) {
                return inputSamples.tokenAt(0);
            }
            return numbers.length == 1 ? (Object) numbers[0] : Arrays.stream(numbers).boxed().toList();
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
