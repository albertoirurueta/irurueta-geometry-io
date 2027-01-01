/*
 * Copyright (C) 2015 Alberto Irurueta Carro (alberto@irurueta.com)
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
import com.irurueta.geometry.io.internal.core.ChunkTransformer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Class containing a piece of 3D data read from a file.
 * This class is used along with a DataChunkIterator so that very large 3D files
 * can be read in a step-by-step process returning consecutive DataChunk's of
 * the file.
 */
public class DataChunk {
    /**
     * Constant defining minimum number of color components, which is 1 for
     * grayscale.
     */
    public static final int MIN_COLOR_COMPONENTS = 1;

    /**
     * Constant defining default number of color components for RGB.
     */
    public static final int DEFAULT_COLOR_COMPONENTS = 3;

    /**
     * Constant defining the default number of joints that influence each vertex of a skinned chunk.
     */
    public static final int DEFAULT_INFLUENCES_PER_VERTEX = 4;

    /**
     * Constant defining the minimum number of joints that influence each vertex of a skinned chunk.
     */
    public static final int MIN_INFLUENCES_PER_VERTEX = 1;

    /**
     * Number of vertices of a triangle, and number of values of a coordinate
     * or normal.
     */
    private static final int TRIANGLE_SIZE = 3;

    /**
     * Array containing 3D coordinates for all points in a chunk in consecutive
     * order, that is, array will contain values x0, y0, z0, x1, y1, z1, ...
     * and so on.
     */
    private float[] coords;

    /**
     * Array containing the color for each vertex in the chunk of data.
     * Values will be stored consecutively as r0, g0, b0, r1, g1, b1, ...
     * and so on. If transparency is provided, then array will be stored as
     * r0, g0, b0, a0, r1, g1, b1, a1...
     *
     * @see #colorComponents
     */
    private short[] colors;

    /**
     * Array containing indices of vertices to build the triangles forming
     * the 3D shape on this chunk. Indices will be stored consecutively in sets
     * of 1, 2 or 3 depending on the primitive type (points, lines or
     * triangles), that is, for triangles: p1a, p2a, p3a, p1b, p2b, p3b, etc...
     * The indices will be used to pick appropriate point coordinates, texture
     * coordinates, normals or colors from their corresponding arrays.
     */
    private int[] indices;

    /**
     * Array containing texture coordinates in a texture image for a given 3D
     * point. All texture coordinates are stored consecutively in the array as:
     * x0, y0, x1, y1, etc.
     * Usually coordinates are stored in a normalized form having values between
     * 0.0 and 1.0. Usually larger values indicate that the image will repeat
     * when exceeding its borders, and negative values indicate that the image
     * will be reversed.
     */
    private float[] textureCoords;

    /**
     * Array containing normal coordinates for each vertex. Normal coordinates
     * are useful to draw correct lighting. All normal coordinates are stored
     * consecutively in the array as: x0, y0, z0, x1, y1, z1, etc.
     */
    private float[] normals;

    /**
     * Indicates number of color components stored in the array.
     * Usually for RGB it will be 3. When transparency is available, it will be
     * 4.
     */
    private int colorComponents;

    /**
     * X minimum coordinate of the bounding box containing all the data of this
     * data chunk.
     */
    private float minX;

    /**
     * Y minimum coordinate of the bounding box containing all the data of this
     * data chunk.
     */
    private float minY;

    /**
     * Z minimum coordinate of the bounding box containing all the data of this
     * data chunk.
     */
    private float minZ;

    /**
     * X maximum coordinate of the bounding box containing all the data of this
     * data chunk.
     */
    private float maxX;

    /**
     * Y maximum coordinate of the bounding box containing all the data of this
     * data chunk.
     */
    private float maxY;

    /**
     * Z maximum coordinate of the bounding box containing all the data of this
     * data chunk.
     */
    private float maxZ;

    /**
     * Material of this chunk. This will be used to define ambient colors,
     * textures etc. for this chunk.
     */
    private Material material;

    /**
     * Primitive type explicitly set, or null to derive it.
     */
    private PrimitiveType primitiveType;

    /**
     * Name of this chunk (e.g. object or group name), or null.
     */
    private String name;

    /**
     * Second set of texture coordinates, stored as u0, v0, u1, v1, etc.
     */
    private float[] secondTextureCoords;

    /**
     * Linear float colors from 0 to 1, with {@link #colorComponents} values
     * per vertex. Independent from {@link #colors}.
     */
    private float[] floatColors;

    /**
     * Extra named per-vertex attributes, in insertion order.
     */
    private final List<VertexAttribute> vertexAttributes = new ArrayList<>();

    /**
     * Transformation of the node containing this chunk, or null for identity.
     */
    private ProjectiveTransformation3D transform;

    /**
     * Node of the scene containing this chunk, or null.
     */
    private SceneNode node;

    /**
     * Skin that deforms the vertices of this chunk, or null.
     */
    private SceneSkin skin;

    /**
     * Unsigned indices of the joints that influence each vertex, with {@link #influencesPerVertex} values per vertex,
     * or null. They are positions in the joints of the skin, or in {@link #jointPalette} if there is one.
     */
    private short[] jointIndices;

    /**
     * Weight of each joint in {@link #jointIndices}, or null.
     */
    private float[] jointWeights;

    /**
     * Number of joints that influence each vertex.
     */
    private int influencesPerVertex;

    /**
     * Joints of the skin that the joint indices refer to, or null.
     */
    private int[] jointPalette;

    /**
     * Morph targets of the vertices, in the order of the weights of the node. Never null.
     */
    private List<MorphTarget> morphTargets = List.of();

    /**
     * Vertex animation of the vertices, or null.
     */
    private VertexAnimationBinding vertexAnimation;

    /**
     * Default Constructor.
     */
    public DataChunk() {
        coords = null;
        colors = null;
        indices = null;
        textureCoords = null;
        normals = null;

        colorComponents = DEFAULT_COLOR_COMPONENTS;
        influencesPerVertex = DEFAULT_INFLUENCES_PER_VERTEX;

        minX = minY = minZ = Float.MAX_VALUE;
        maxX = maxY = maxZ = -Float.MAX_VALUE;
    }

    /**
     * Sets array containing 3D coordinates for all points in a chunk in
     * consecutive order, that is, array will contain values x0, y0, z0, x1, y1,
     * z1, ... and so on.
     *
     * @param newCoords Array containing 3D coordinates for all points in a chunk.
     */
    public void setVerticesCoordinatesData(final float[] newCoords) {
        coords = newCoords;
    }

    /**
     * Returns array containing 3D coordinates for all points in a chunk in
     * consecutive order, that is, array will contain values x0, y0, z0, x1, y1,
     * z1... and so on.
     *
     * @return Array containing 3D coordinates for all points in a chunk.
     */
    public float[] getVerticesCoordinatesData() {
        return coords;
    }

    /**
     * Indicates if array containing 3D coordinates has been provided and is
     * available for retrieval.
     *
     * @return True if available, false otherwise.
     */
    public boolean isVerticesCoordinatesDataAvailable() {
        return coords != null;
    }

    /**
     * Sets array containing the color for each vertex in the chunk of data.
     * Values will be stored consecutively as r0, g0, b0, r1, g1, b1, ...
     * and so on. If transparency is provided, then array will be stored as
     * r0, g0, b0, a0, r1, g1, b1, a1...
     *
     * @param newColors Array containing the color for each vertex to be set
     * @see #getColorComponents()
     */
    public void setColorData(final short[] newColors) {
        colors = newColors;
    }

    /**
     * Returns array containing the color for each vertex in the chunk of data.
     * Array usually contains data stored consecutively as
     * r0, g0, b0, r1, g1, b1... and so on. If transparency is used, then array
     * will be stored as r0, g0, b0, a0, r1, g1, b1, a1...
     * There will be as many values per vertex as the number of color components
     *
     * @return array containing the color for each vertex in the chunk of data.
     */
    public short[] getColorData() {
        return colors;
    }

    /**
     * Indicates if array containing the color for each vertex has been provided
     * and is available for retrieval.
     *
     * @return True if available, false otherwise.
     */
    public boolean isColorDataAvailable() {
        return colors != null;
    }

    /**
     * Sets array that contains indices of vertices to build the triangles
     * forming the 3D shape on this chunk. Indices need to be stored
     * consecutively in sets of 1, 2 or 3 depending on the primitive type
     * (points, lines or triangles), that is, for triangles: p1a, p2a, p3a,
     * p1b, p2b, p3b, etc.
     * Provided indices will be used to pick appropriate point coordinates,
     * texture coordinates, normals or colors from their corresponding arrays
     *
     * @param newIndices indices of vertices to build triangles.
     */
    public void setIndicesData(final int[] newIndices) {
        indices = newIndices;
    }

    /**
     * Returns array containing indices of vertices to build the triangles
     * forming the 3D shape on this chunk. Indices will be stored consecutively
     * in sets of 1, 2 or 3 depending on the primitive type (points, lines or
     * triangles), that is, for triangles: p1a, p2a, p3a, p1b, p2b, p3b, etc.
     * Provided indices will be used to pick appropriate point coordinates,
     * texture coordinates, normals or colors from their corresponding arrays.
     *
     * @return Array containing indices of vertices to build the triangles.
     */
    public int[] getIndicesData() {
        return indices;
    }

    /**
     * Indicates if array containing the indices of vertices to build the
     * triangles has been provided and is available for retrieval.
     *
     * @return True if available, false otherwise.
     */
    public boolean isIndicesDataAvailable() {
        return indices != null;
    }

    /**
     * Sets array containing texture coordinates in a texture image for a given
     * 3D point. All texture coordinates are stored consecutively in the array
     * as: x0, y0, x1, y1, etc.
     * Usually coordinates are stored in a normalized form having values between
     * 0.0 and 1.0. Usually larger values indicate that the image will repeat
     * when exceeding its borders, and negative values indicate that the image
     * will be reversed.
     *
     * @param newTextureCoords Array containing texture coordinates in a texture
     *                      image.
     */
    public void setTextureCoordinatesData(final float[] newTextureCoords) {
        textureCoords = newTextureCoords;
    }

    /**
     * Returns array containing texture coordinates in a texture image for a
     * given 3D point. All texture coordinates are stored consecutively in the
     * array as: x0, y0, x1, y1, etc.
     * Usually coordinates are stored in a normalized form having values between
     * 0.0 and 1.0. Usually larger values indicate that the image will repeat
     * when exceeding its borders, and negative values indicate that the image
     * will be reversed.
     *
     * @return Array containing texture coordinates in a texture image.
     */
    public float[] getTextureCoordinatesData() {
        return textureCoords;
    }

    /**
     * Indicates if array containing texture coordinates in a texture image has
     * been provided and is available for retrieval.
     *
     * @return True if available, false otherwise.
     */
    public boolean isTextureCoordinatesDataAvailable() {
        return textureCoords != null;
    }

    /**
     * Sets array containing normal coordinates for each vertex. Normal
     * coordinates are useful to draw correct lighting. All normal coordinates
     * are stored consecutively in the array as: x0, y0, z0, x1, y1, z1, etc.
     *
     * @param newNormals Array containing normal coordinates for each vertex.
     */
    public void setNormalsData(final float[] newNormals) {
        normals = newNormals;
    }

    /**
     * Returns array containing normal coordinates for each vertex. Normal
     * coordinates are useful to draw correct lighting. All normal coordinates
     * are stored consecutively in the array as: x0, y0, z0, x1, y1, z1, etc.
     *
     * @return Array containing normal coordinates for each vertex.
     */
    public float[] getNormalsData() {
        return normals;
    }

    /**
     * Indicates if array containing normal coordinates for each vertex has
     * been provided and is available for retrieval.
     *
     * @return True if available, false otherwise.
     */
    public boolean isNormalsDataAvailable() {
        return normals != null;
    }

    /**
     * Returns number of color components stored in the array.
     * Usually for RGB it will be 3. When transparency is available, it will be
     * 4. For gray-scale it will be 1.
     *
     * @return Number of color components.
     */
    public int getColorComponents() {
        return colorComponents;
    }

    /**
     * Sets number of color components stored in the array.
     * Usually for RGB it will be 3. When transparency is available, it will be
     * 4. For gray-scale it will be 1.
     *
     * @param colorComponents Number of color components stored in the array.
     * @throws IllegalArgumentException Raised if provided color components is
     *                                  negative.
     */
    public void setColorComponents(final int colorComponents) {
        if (colorComponents < MIN_COLOR_COMPONENTS) {
            throw new IllegalArgumentException();
        }

        this.colorComponents = colorComponents;
    }

    /**
     * Returns X minimum coordinate of the bounding box containing all the data
     * of this data chunk.
     *
     * @return X minimum coordinate of the bounding box.
     */
    public float getMinX() {
        return minX;
    }

    /**
     * Sets X minimum coordinate of the bounding box containing all the data of
     * this data chunk.
     *
     * @param minX X minimum coordinate of the bounding box.
     */
    public void setMinX(final float minX) {
        this.minX = minX;
    }

    /**
     * Returns Y minimum coordinate of the bounding box containing all the data
     * of this data chunk.
     *
     * @return Y minimum coordinate of the bounding box.
     */
    public float getMinY() {
        return minY;
    }

    /**
     * Sets Y minimum coordinate of the bounding box containing all the data of
     * this data chunk.
     *
     * @param minY Y minimum coordinate of the bounding box.
     */
    public void setMinY(final float minY) {
        this.minY = minY;
    }

    /**
     * Returns Z minimum coordinate of the bounding box containing all the data
     * of this data chunk.
     *
     * @return Z minimum coordinate of the bounding box.
     */
    public float getMinZ() {
        return minZ;
    }

    /**
     * Sets Z minimum coordinate of the bounding box containing all the data of
     * this data chunk.
     *
     * @param minZ Z minimum coordinate of the bounding box.
     */
    public void setMinZ(final float minZ) {
        this.minZ = minZ;
    }

    /**
     * Returns X maximum coordinate of the bounding box containing all the data
     * of this data chunk.
     *
     * @return X maximum coordinate of the bounding box.
     */
    public float getMaxX() {
        return maxX;
    }

    /**
     * Sets X maximum coordinate of the bounding box containing all the data of
     * this data chunk.
     *
     * @param maxX X maximum coordinate of the bounding box.
     */
    public void setMaxX(final float maxX) {
        this.maxX = maxX;
    }

    /**
     * Returns Y maximum coordinate of the bounding box containing all the data
     * of this data chunk.
     *
     * @return Y maximum coordinate of the bounding box.
     */
    public float getMaxY() {
        return maxY;
    }

    /**
     * Sets Y maximum coordinate of the bounding box containing all the data
     * of this data chunk.
     *
     * @param maxY Y maximum coordinate of the bounding box.
     */
    public void setMaxY(final float maxY) {
        this.maxY = maxY;
    }

    /**
     * Returns Z maximum coordinate of the bounding box containing all the data
     * of this data chunk.
     *
     * @return Z maximum coordinate of the bounding box.
     */
    public float getMaxZ() {
        return maxZ;
    }

    /**
     * Sets Z maximum coordinate of the bounding box containing all the data
     * of this data chunk.
     *
     * @param maxZ Z maximum coordinate of the bounding box.
     */
    public void setMaxZ(final float maxZ) {
        this.maxZ = maxZ;
    }

    /**
     * Returns material of this chunk. This will be used to define ambient
     * colors, textures, etc. for this chunk.
     *
     * @return Materials of this chunk.
     */
    public Material getMaterial() {
        return material;
    }

    /**
     * Sets material of this chunk. This will be used to define ambient colors,
     * textures, etc. for this chunk.
     *
     * @param material Material of this chunk.
     */
    public void setMaterial(final Material material) {
        this.material = material;
    }

    /**
     * Returns boolean indicating whether a material has been provided for this
     * chunk.
     *
     * @return True if material is available, false otherwise.
     */
    public boolean isMaterialAvailable() {
        return material != null;
    }

    /**
     * Returns the primitive type of the indices of this chunk. When none has
     * been set explicitly, it is derived: points if there are coordinates and
     * no indices, triangles otherwise.
     *
     * @return primitive type.
     */
    public PrimitiveType getPrimitiveType() {
        if (primitiveType != null) {
            return primitiveType;
        }
        return coords != null && indices == null ? PrimitiveType.POINTS : PrimitiveType.TRIANGLES;
    }

    /**
     * Sets the primitive type of the indices of this chunk.
     *
     * @param primitiveType primitive type, or null to restore the derived
     *                      value.
     */
    public void setPrimitiveType(final PrimitiveType primitiveType) {
        this.primitiveType = primitiveType;
    }

    /**
     * Indicates if the primitive type has been set explicitly.
     *
     * @return true if set explicitly, false if it is derived.
     */
    public boolean isPrimitiveTypeAvailable() {
        return primitiveType != null;
    }

    /**
     * Returns the name of this chunk (e.g. object or group name).
     *
     * @return name of this chunk, or null.
     */
    public String getName() {
        return name;
    }

    /**
     * Sets the name of this chunk.
     *
     * @param name name of this chunk.
     */
    public void setName(final String name) {
        this.name = name;
    }

    /**
     * Indicates if a name has been provided for this chunk.
     *
     * @return true if available, false otherwise.
     */
    public boolean isNameAvailable() {
        return name != null;
    }

    /**
     * Sets the second set of texture coordinates, stored consecutively as
     * u0, v0, u1, v1, etc.
     *
     * @param newSecondTextureCoords second set of texture coordinates.
     */
    public void setSecondTextureCoordinatesData(final float[] newSecondTextureCoords) {
        secondTextureCoords = newSecondTextureCoords;
    }

    /**
     * Returns the second set of texture coordinates, stored consecutively as
     * u0, v0, u1, v1, etc.
     *
     * @return second set of texture coordinates, or null.
     */
    public float[] getSecondTextureCoordinatesData() {
        return secondTextureCoords;
    }

    /**
     * Indicates if the second set of texture coordinates is available.
     *
     * @return true if available, false otherwise.
     */
    public boolean isSecondTextureCoordinatesDataAvailable() {
        return secondTextureCoords != null;
    }

    /**
     * Sets float colors, linear and from 0 to 1, with
     * {@link #getColorComponents()} values per vertex. They are independent
     * from the short colors: neither is computed from the other.
     *
     * @param newFloatColors float colors.
     */
    public void setFloatColorData(final float[] newFloatColors) {
        floatColors = newFloatColors;
    }

    /**
     * Returns float colors, linear and from 0 to 1, with
     * {@link #getColorComponents()} values per vertex.
     *
     * @return float colors, or null.
     */
    public float[] getFloatColorData() {
        return floatColors;
    }

    /**
     * Indicates if float colors are available.
     *
     * @return true if available, false otherwise.
     */
    public boolean isFloatColorDataAvailable() {
        return floatColors != null;
    }

    /**
     * Adds an extra per-vertex attribute, replacing any existing one with the
     * same name.
     *
     * @param attribute attribute to add.
     */
    public void addVertexAttribute(final VertexAttribute attribute) {
        for (var i = 0; i < vertexAttributes.size(); i++) {
            if (vertexAttributes.get(i).getName().equals(attribute.getName())) {
                vertexAttributes.set(i, attribute);
                return;
            }
        }
        vertexAttributes.add(attribute);
    }

    /**
     * Returns the extra per-vertex attributes in insertion order.
     *
     * @return unmodifiable list of attributes, never null.
     */
    public List<VertexAttribute> getVertexAttributes() {
        return Collections.unmodifiableList(vertexAttributes);
    }

    /**
     * Returns the attribute with given name.
     *
     * @param attributeName name of the attribute.
     * @return the attribute, or null if missing.
     */
    public VertexAttribute getVertexAttribute(final String attributeName) {
        return vertexAttributes.stream().filter(a -> a.getName().equals(attributeName)).findFirst().orElse(null);
    }

    /**
     * Removes the attribute with given name.
     *
     * @param attributeName name of the attribute.
     * @return true if an attribute was removed, false otherwise.
     */
    public boolean removeVertexAttribute(final String attributeName) {
        return vertexAttributes.removeIf(a -> a.getName().equals(attributeName));
    }

    /**
     * Indicates if any extra per-vertex attribute is available.
     *
     * @return true if there is at least one attribute.
     */
    public boolean areVertexAttributesAvailable() {
        return !vertexAttributes.isEmpty();
    }

    /**
     * Returns the node transformation of this chunk. A null value means the
     * identity. When there is a transform, coordinates, normals and the
     * bounding box are local and the transform has <b>not</b> been applied.
     * The transformation is kept by reference and is never modified by this
     * library.
     *
     * @return node transformation, or null.
     */
    public ProjectiveTransformation3D getTransform() {
        return transform;
    }

    /**
     * Sets the node transformation of this chunk. A null value means the
     * identity. When there is a transform, coordinates, normals and the
     * bounding box are local and the transform has <b>not</b> been applied.
     *
     * @param transform node transformation, or null.
     */
    public void setTransform(final ProjectiveTransformation3D transform) {
        this.transform = transform;
    }

    /**
     * Indicates if a node transformation has been set.
     *
     * @return true if a transform is available, false if it is the identity.
     */
    public boolean isTransformAvailable() {
        return transform != null;
    }

    /**
     * Returns the node of the scene containing this chunk. It is null by default, and readers only set it when they are
     * asked for the hierarchy of the file. With a node, the vertices and the bounding box are in the space of the mesh,
     * {@link #getTransform()} is the global matrix of the node in the rest pose (null for the identity), and a renderer
     * uses the matrix of a {@link ScenePose} instead of it, never both.
     *
     * @return node containing this chunk, or null.
     */
    public SceneNode getNode() {
        return node;
    }

    /**
     * Sets the node of the scene containing this chunk. The vertices and the bounding box must be in the space of the
     * mesh, and {@link #setTransform(ProjectiveTransformation3D)} must have the global matrix of the node in the rest
     * pose (null for the identity), so that writers place the chunk correctly.
     *
     * @param node node containing this chunk, or null.
     */
    public void setNode(final SceneNode node) {
        this.node = node;
    }

    /**
     * Indicates if a node of the scene has been set.
     *
     * @return true if available, false otherwise.
     */
    public boolean isNodeAvailable() {
        return node != null;
    }

    /**
     * Returns the skin that deforms the vertices of this chunk. It is null by default. The vertices, the normals and
     * the bounding box of a skinned chunk are those of its bind shape, which is the mesh before the skin deforms it.
     *
     * @return skin of this chunk, or null.
     */
    public SceneSkin getSkin() {
        return skin;
    }

    /**
     * Sets the skin that deforms the vertices of this chunk. Without a joint palette the joint indices of this chunk
     * are positions in the joints of this skin. With one they are positions in the palette, whose values are positions
     * in the joints of this skin ({@link #getJointPalette()}).
     *
     * @param skin skin of this chunk, or null.
     */
    public void setSkin(final SceneSkin skin) {
        this.skin = skin;
    }

    /**
     * Indicates if a skin has been set.
     *
     * @return true if available, false otherwise.
     */
    public boolean isSkinAvailable() {
        return skin != null;
    }

    /**
     * Returns the indices of the joints that influence each vertex, stored consecutively with
     * {@link #getInfluencesPerVertex()} values per vertex. They are unsigned, so they must be read with
     * {@link Short#toUnsignedInt(short)}. Without a joint palette they are positions in the joints of the skin
     * ({@link SceneSkin}), not nodes of the scene. With one they are positions in the palette
     * ({@link #getJointPalette()}). The array can be uploaded as it is to OpenGL ES as unsigned shorts.
     *
     * @return unsigned joint indices, or null.
     */
    public short[] getJointIndicesData() {
        return jointIndices;
    }

    /**
     * Sets the indices of the joints that influence each vertex, stored consecutively with
     * {@link #getInfluencesPerVertex()} values per vertex. They are unsigned ({@link Short#toUnsignedInt(short)}).
     * Without a joint palette they are positions in the joints of the skin ({@link SceneSkin}), not nodes of the scene.
     * With one they are positions in the palette ({@link #getJointPalette()}). The array is kept by reference.
     *
     * @param newJointIndices unsigned joint indices, or null.
     */
    public void setJointIndicesData(final short[] newJointIndices) {
        jointIndices = newJointIndices;
    }

    /**
     * Indicates if joint indices are available.
     *
     * @return true if available, false otherwise.
     */
    public boolean isJointIndicesDataAvailable() {
        return jointIndices != null;
    }

    /**
     * Returns the weight of each joint of {@link #getJointIndicesData()}, stored consecutively with
     * {@link #getInfluencesPerVertex()} values per vertex.
     *
     * @return joint weights, or null.
     */
    public float[] getJointWeightsData() {
        return jointWeights;
    }

    /**
     * Sets the weight of each joint of {@link #getJointIndicesData()}, stored consecutively with
     * {@link #getInfluencesPerVertex()} values per vertex. The array is kept by reference.
     *
     * @param newJointWeights joint weights, or null.
     */
    public void setJointWeightsData(final float[] newJointWeights) {
        jointWeights = newJointWeights;
    }

    /**
     * Indicates if joint weights are available.
     *
     * @return true if available, false otherwise.
     */
    public boolean isJointWeightsDataAvailable() {
        return jointWeights != null;
    }

    /**
     * Returns the number of joints that influence each vertex, which is the number of values per vertex of the joint
     * indices and weights. Every vertex has exactly this number of influences.
     *
     * @return number of influences per vertex, {@link #DEFAULT_INFLUENCES_PER_VERTEX} by default.
     */
    public int getInfluencesPerVertex() {
        return influencesPerVertex;
    }

    /**
     * Sets the number of joints that influence each vertex, which is the number of values per vertex of the joint
     * indices and weights.
     *
     * @param influencesPerVertex number of influences per vertex.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_INFLUENCES_PER_VERTEX}.
     */
    public void setInfluencesPerVertex(final int influencesPerVertex) {
        if (influencesPerVertex < MIN_INFLUENCES_PER_VERTEX) {
            throw new IllegalArgumentException();
        }

        this.influencesPerVertex = influencesPerVertex;
    }

    /**
     * Returns the joint palette of this chunk, which holds the joints of the skin that the joint indices refer to. It
     * is null by default. With a palette, each joint index is a position in the palette, and each value of the palette
     * is a position in the joints of the skin ({@link SceneSkin}), not a node of the scene. Without a palette, joint
     * indices are positions in the joints of the skin.
     *
     * @return positions in the joints of the skin, or null.
     */
    public int[] getJointPalette() {
        return jointPalette;
    }

    /**
     * Sets the joint palette of this chunk. With a palette, each joint index is a position in the palette, and each
     * value of the palette is a position in the joints of the skin ({@link SceneSkin}), not a node of the scene.
     * Without a palette, joint indices are positions in the joints of the skin. The array is kept by reference.
     *
     * @param newJointPalette positions in the joints of the skin, or null.
     */
    public void setJointPalette(final int[] newJointPalette) {
        jointPalette = newJointPalette;
    }

    /**
     * Indicates if a joint palette is available.
     *
     * @return true if available, false otherwise.
     */
    public boolean isJointPaletteAvailable() {
        return jointPalette != null;
    }

    /**
     * Returns the number of joints of this chunk, which is the number of matrices that a shader needs to deform it.
     *
     * @return length of the joint palette if there is one; otherwise the number of joints of the skin if there is one;
     * otherwise 0.
     */
    public int getJointCount() {
        if (jointPalette != null) {
            return jointPalette.length;
        }
        return skin != null ? skin.getJointCount() : 0;
    }

    /**
     * Returns the morph targets of the vertices of this chunk, in the order of the weights of its node. The list is
     * empty by default and cannot be modified. The size of a chunk grows with its number of vertices times its number
     * of targets. The bounding box of a chunk is that of its base shape, so a morphed shape can exceed it.
     *
     * @return unmodifiable list of morph targets, empty if there are none.
     */
    public List<MorphTarget> getMorphTargets() {
        return morphTargets;
    }

    /**
     * Sets the morph targets of the vertices of this chunk, in the order of the weights of its node. The list is
     * copied, but the arrays of each target are kept by reference. The size of a chunk grows with its number of
     * vertices times its number of targets. The bounding box of a chunk is that of its base shape and is not changed.
     *
     * @param newMorphTargets morph targets, or null for none.
     * @throws IllegalArgumentException if the list has a null element.
     */
    public void setMorphTargets(final List<MorphTarget> newMorphTargets) {
        if (newMorphTargets == null) {
            morphTargets = List.of();
            return;
        }
        if (newMorphTargets.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("morph targets must not be null");
        }
        morphTargets = List.copyOf(newMorphTargets);
    }

    /**
     * Indicates if the chunk has morph targets.
     *
     * @return true if there is at least one morph target, false otherwise.
     */
    public boolean areMorphTargetsAvailable() {
        return !morphTargets.isEmpty();
    }

    /**
     * Returns the vertex animation of the vertices of this chunk. It is null by default. The vertices, the normals and
     * the bounding box of the chunk are those that it has without the animation, in the space of the mesh, so an
     * animated shape can exceed the box.
     *
     * @return link to the vertex animation, or null.
     */
    public VertexAnimationBinding getVertexAnimation() {
        return vertexAnimation;
    }

    /**
     * Sets the vertex animation of the vertices of this chunk. The binding must have one element per vertex of this
     * chunk. The bounding box of the chunk is not changed.
     *
     * @param newVertexAnimation link to the vertex animation, or null for none.
     */
    public void setVertexAnimation(final VertexAnimationBinding newVertexAnimation) {
        vertexAnimation = newVertexAnimation;
    }

    /**
     * Indicates if the chunk has a vertex animation.
     *
     * @return true if available, false otherwise.
     */
    public boolean isVertexAnimationAvailable() {
        return vertexAnimation != null;
    }

    /**
     * Applies the node transformation to the data of this chunk, for readers
     * that flatten a hierarchy. Coordinates and normals are transformed in
     * place (arrays are modified, not replaced), the bounding box is computed
     * again from the vertices, and the transform is cleared. If the
     * transformation inverts the orientation (negative determinant), the last
     * two indices of each triangle are swapped so that the winding keeps
     * matching the normals; triangles without indices swap their vertices in
     * every per-vertex array instead. If the transformation is degenerate,
     * normals are set to null. The data is not changed if there is no transform.
     *
     * <p>The node is always cleared, also when there is no transform, because
     * the vertices are no longer in the space of the node. For the same reason the
     * skin, the joint indices, the joint weights and the joint palette are always removed: the
     * matrices of the skin start at the space of the mesh. The number of
     * influences per vertex is kept. The morph targets and the vertex animation
     * are also always removed, because their values are in the space of the mesh.
     */
    public void applyTransform() {
        node = null;
        skin = null;
        jointIndices = null;
        jointWeights = null;
        jointPalette = null;
        morphTargets = List.of();
        vertexAnimation = null;
        if (transform == null) {
            return;
        }
        final var transformer = new ChunkTransformer(transform);
        transform = null;

        if (normals != null) {
            if (transformer.isDegenerate()) {
                normals = null;
            } else {
                transformer.transformNormals(normals, coords);
            }
        }
        if (coords != null) {
            transformer.transformCoordinates(coords);
            updateBoundingBox();
        }
        if (transformer.isReflection() && !transformer.isDegenerate()
                && getPrimitiveType() == PrimitiveType.TRIANGLES) {
            flipWinding();
        }
    }

    /**
     * Gets a chunk with the node transformation applied, without modifying this one. Without a transform this chunk
     * is returned. Otherwise a new chunk shares the arrays that the transformation does not change and has copies of
     * those that {@link #applyTransform()} modifies: coordinates, normals, indices and, for triangles without
     * indices, every per-vertex array. The new chunk has no node, skin, joint indices, joint weights, joint
     * palette, morph targets or vertex animation, while this chunk keeps its own.
     *
     * @return this chunk if it has no transform, or a new chunk with the transform applied.
     */
    DataChunk withTransformApplied() {
        if (transform == null) {
            return this;
        }
        final var result = new DataChunk();
        final var flatTriangles = indices == null && getPrimitiveType() == PrimitiveType.TRIANGLES;
        result.coords = copyOf(coords);
        result.normals = copyOf(normals);
        result.indices = indices != null ? indices.clone() : null;
        result.colors = flatTriangles && colors != null ? colors.clone() : colors;
        result.textureCoords = flatTriangles ? copyOf(textureCoords) : textureCoords;
        result.secondTextureCoords = flatTriangles ? copyOf(secondTextureCoords) : secondTextureCoords;
        result.floatColors = flatTriangles ? copyOf(floatColors) : floatColors;
        for (final var attribute : vertexAttributes) {
            result.vertexAttributes.add(flatTriangles
                    ? new VertexAttribute(attribute.getName(), attribute.getComponents(),
                    attribute.getValues().clone())
                    : attribute);
        }
        result.colorComponents = colorComponents;
        result.minX = minX;
        result.minY = minY;
        result.minZ = minZ;
        result.maxX = maxX;
        result.maxY = maxY;
        result.maxZ = maxZ;
        result.material = material;
        result.primitiveType = primitiveType;
        result.name = name;
        result.transform = transform;
        result.applyTransform();
        return result;
    }

    /**
     * Gets a copy of this chunk that does not refer to a scene, without modifying this one. The copy has no node,
     * skin, joint indices, joint weights, joint palette, morph targets or vertex animation, and shares every other
     * array with this chunk. The number of influences per vertex is kept.
     *
     * @param newTransform transform of the copy, or null for none.
     * @return a new chunk.
     */
    DataChunk withoutSceneReferences(final ProjectiveTransformation3D newTransform) {
        final var result = new DataChunk();
        result.coords = coords;
        result.colors = colors;
        result.indices = indices;
        result.textureCoords = textureCoords;
        result.normals = normals;
        result.colorComponents = colorComponents;
        result.minX = minX;
        result.minY = minY;
        result.minZ = minZ;
        result.maxX = maxX;
        result.maxY = maxY;
        result.maxZ = maxZ;
        result.material = material;
        result.primitiveType = primitiveType;
        result.name = name;
        result.secondTextureCoords = secondTextureCoords;
        result.floatColors = floatColors;
        result.vertexAttributes.addAll(vertexAttributes);
        result.influencesPerVertex = influencesPerVertex;
        result.transform = newTransform;
        return result;
    }

    /**
     * Copies an array.
     *
     * @param values array to copy or null.
     * @return copy of the array, or null if it is null.
     */
    private static float[] copyOf(final float[] values) {
        return values != null ? values.clone() : null;
    }

    /**
     * Computes the bounding box from the coordinates of the vertices.
     */
    private void updateBoundingBox() {
        minX = minY = minZ = Float.MAX_VALUE;
        maxX = maxY = maxZ = -Float.MAX_VALUE;
        for (var i = 0; i + 2 < coords.length; i += TRIANGLE_SIZE) {
            minX = Math.min(minX, coords[i]);
            maxX = Math.max(maxX, coords[i]);
            minY = Math.min(minY, coords[i + 1]);
            maxY = Math.max(maxY, coords[i + 1]);
            minZ = Math.min(minZ, coords[i + 2]);
            maxZ = Math.max(maxZ, coords[i + 2]);
        }
    }

    /**
     * Swaps the last two vertices of every triangle.
     */
    private void flipWinding() {
        if (indices != null) {
            for (var i = 0; i + 2 < indices.length; i += TRIANGLE_SIZE) {
                final var tmp = indices[i + 1];
                indices[i + 1] = indices[i + 2];
                indices[i + 2] = tmp;
            }
            return;
        }
        swapVertices(coords, TRIANGLE_SIZE);
        swapVertices(normals, TRIANGLE_SIZE);
        swapVertices(textureCoords, 2);
        swapVertices(secondTextureCoords, 2);
        swapVertices(floatColors, colorComponents);
        for (final var attribute : vertexAttributes) {
            swapVertices(attribute.getValues(), attribute.getComponents());
        }
        if (colors != null) {
            final var stride = TRIANGLE_SIZE * colorComponents;
            for (var i = 0; i + stride <= colors.length; i += stride) {
                for (var k = 0; k < colorComponents; k++) {
                    final var tmp = colors[i + colorComponents + k];
                    colors[i + colorComponents + k] = colors[i + 2 * colorComponents + k];
                    colors[i + 2 * colorComponents + k] = tmp;
                }
            }
        }
    }

    /**
     * Swaps the second and third vertex of each consecutive triangle in a
     * per-vertex array.
     *
     * @param values     array to be modified, or null to do nothing.
     * @param components number of values per vertex.
     */
    private static void swapVertices(final float[] values, final int components) {
        if (values == null) {
            return;
        }
        for (var i = 0; i + TRIANGLE_SIZE * components <= values.length; i += TRIANGLE_SIZE * components) {
            for (var k = 0; k < components; k++) {
                final var tmp = values[i + components + k];
                values[i + components + k] = values[i + 2 * components + k];
                values[i + 2 * components + k] = tmp;
            }
        }
    }
}
