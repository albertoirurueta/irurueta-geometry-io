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

import com.irurueta.geometry.io.GeometryDataException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A prim that gives a node of the scene of an animated layer, or that animates one, as {@link USDASceneReader} read it.
 * <p>
 * Its attributes are kept by name. A value is what the parser gives for an attribute that is not a numeric array (a
 * {@link Number}, a {@link String} or a {@link List}), a {@code double[]} for a numeric array that is held in the heap
 * (those of skeletons and skeletal animations), a {@link USDAModel.StagedArray} for an array of a blend shape, which
 * was staged, or a list of paths for a relationship. Time samples are kept apart, and those of transform operations and
 * cameras are given to {@link #transform()} and {@link #camera()}.
 */
final class USDAPrim {

    /**
     * Type of the prim.
     */
    private final Type type;

    /**
     * Path of the prim.
     */
    private final String path;

    /**
     * Name of the node: the display name of the prim, or its name.
     */
    private final String name;

    /**
     * Parent, or null for a root prim.
     */
    private final USDAPrim parent;

    /**
     * Creates the exception of an error of this prim from its message.
     */
    private final Function<String, GeometryDataException> errors;

    /**
     * Transform of the prim.
     */
    private final USDATransform transform;

    /**
     * Camera, or null if the prim is not one.
     */
    private final USDACamera camera;

    /**
     * Default values of the attributes and targets of the relationships, by name.
     */
    private final Map<String, Object> values = new HashMap<>();

    /**
     * Time samples of the attributes, by name.
     */
    private final Map<String, USDASamples> samples = new HashMap<>();

    /**
     * Primvars of the joint influences, or null.
     */
    private USDAInfluences.Primvars influences;

    /**
     * Geometry bind transform, or null if it is not declared.
     */
    private double[] geomBindTransform;

    /**
     * Frames of the points.
     */
    private List<USDAModel.Frame> pointFrames = List.of();

    /**
     * Frames of the normals.
     */
    private List<USDAModel.Frame> normalFrames = List.of();

    /**
     * Position of the primitive of the prim in those of the model, or -1 if it has none.
     */
    private int primitive = -1;

    /**
     * Constructor.
     *
     * @param type      type of the prim.
     * @param path      path of the prim.
     * @param name      name of the node.
     * @param parent    parent, or null.
     * @param transform transform of the prim.
     * @param errors    creates the exception of an error from its message; it is expected to add the path of the prim.
     */
    USDAPrim(final Type type, final String path, final String name, final USDAPrim parent,
             final USDATransform transform, final Function<String, GeometryDataException> errors) {
        this.type = type;
        this.path = path;
        this.name = name;
        this.parent = parent;
        this.transform = transform;
        this.errors = errors;
        camera = type == Type.CAMERA ? new USDACamera(errors) : null;
    }

    /**
     * Gets the type of the prim.
     *
     * @return type.
     */
    Type type() {
        return type;
    }

    /**
     * Gets the path of the prim.
     *
     * @return path.
     */
    String path() {
        return path;
    }

    /**
     * Gets the name of the node.
     *
     * @return the display name of the prim, or its name.
     */
    String name() {
        return name;
    }

    /**
     * Gets the parent of the prim.
     *
     * @return parent, or null for a root prim.
     */
    USDAPrim parent() {
        return parent;
    }

    /**
     * Gets the transform of the prim. {@link USDATransform#animate(USDATimeline)} gives the transform of its node and
     * its curves, and {@link USDATransform#resetsStack()} tells whether it is a root node.
     *
     * @return transform.
     */
    USDATransform transform() {
        return transform;
    }

    /**
     * Gets the camera of a {@code Camera} prim.
     *
     * @return camera, or null if the prim is not one.
     */
    USDACamera camera() {
        return camera;
    }

    /**
     * Gets the default value of an attribute, or the targets of a relationship.
     *
     * @param attribute name of the attribute.
     * @return value, or null if it has none.
     */
    Object value(final String attribute) {
        return values.get(attribute);
    }

    /**
     * Gets the time samples of an attribute. Those of transform operations and cameras are not here.
     *
     * @param attribute name of the attribute, without {@code .timeSamples}.
     * @return samples, or null if it has none.
     */
    USDASamples samples(final String attribute) {
        final var result = samples.get(attribute);
        return result != null && !result.isEmpty() ? result : null;
    }

    /**
     * Gets an array of tokens or the targets of a relationship.
     *
     * @param attribute name of the attribute.
     * @return texts, or null if there is no value or it is not a list.
     */
    List<String> tokens(final String attribute) {
        return values.get(attribute) instanceof List<?> list ? list.stream().map(String::valueOf).toList() : null;
    }

    /**
     * Gets an array of tokens of the prim or of the nearest ancestor that declares it, as the bindings of UsdSkel are
     * inherited.
     *
     * @param attribute name of the attribute.
     * @return texts, or null if none declares it.
     */
    List<String> inheritedTokens(final String attribute) {
        final var result = tokens(attribute);
        if (result != null || parent == null) {
            return result;
        }
        return parent.inheritedTokens(attribute);
    }

    /**
     * Gets the default value of a numeric array held in the heap.
     *
     * @param attribute name of the attribute.
     * @return the numbers, flattened, which must not be modified; or null if it has no default value.
     */
    double[] numbers(final String attribute) {
        return values.get(attribute) instanceof double[] result ? result : null;
    }

    /**
     * Gets the position of a staged array.
     *
     * @param attribute name of the attribute.
     * @return position, or null if it has no default value.
     */
    USDAModel.StagedArray stagedArray(final String attribute) {
        return values.get(attribute) instanceof USDAModel.StagedArray result ? result : null;
    }

    /**
     * Gets the skeleton that the prim is bound to, which it can inherit from its ancestors.
     *
     * @return path of the {@code Skeleton} of {@code skel:skeleton}, or null.
     */
    String skeleton() {
        return inheritedTarget(USDFormat.REL_SKELETON);
    }

    /**
     * Gets the animation that the prim is bound to, which it can inherit from its ancestors.
     *
     * @return path of the {@code SkelAnimation} of {@code skel:animationSource}, or null.
     */
    String animationSource() {
        return inheritedTarget(USDFormat.REL_ANIMATION_SOURCE);
    }

    /**
     * Tells whether the prim is a {@code SkelRoot} or is inside one.
     *
     * @return true if it is.
     */
    boolean isInSkelRoot() {
        return type == Type.SKEL_ROOT || parent != null && parent.isInSkelRoot();
    }

    /**
     * Gets the primvars of the joint influences of a geometry prim, to be given to {@link USDAInfluences#stage}. Both
     * have the same element size.
     *
     * @return primvars, or null if the prim has none.
     */
    USDAInfluences.Primvars influences() {
        return influences;
    }

    /**
     * Gets {@code primvars:skel:geomBindTransform}.
     *
     * @return 4x4 matrix with column vectors in column-major order, or null if it is not declared. It must not be
     * modified.
     */
    double[] geomBindTransform() {
        return geomBindTransform;
    }

    /**
     * Gets the frames of the points of a geometry prim. Each one has as many elements as the points of its primitive.
     *
     * @return frames in strictly ascending order of time, empty if the points have no time samples.
     */
    List<USDAModel.Frame> pointFrames() {
        return pointFrames;
    }

    /**
     * Gets the frames of the normals of a geometry prim. Each one has as many elements as the normals of its primitive.
     *
     * @return frames in strictly ascending order of time, empty if the normals have no time samples or
     * {@code primvars:normals} wins over them.
     */
    List<USDAModel.Frame> normalFrames() {
        return normalFrames;
    }

    /**
     * Tells whether the points or the normals have frames.
     *
     * @return true if they do.
     */
    boolean hasFrames() {
        return !pointFrames.isEmpty() || !normalFrames.isEmpty();
    }

    /**
     * Gets the primitive of a geometry prim.
     *
     * @return position in {@link USDAModel#getPrimitives()}, or -1 if the prim has none.
     */
    int primitive() {
        return primitive;
    }

    /**
     * Creates the exception of an error of this prim.
     *
     * @param message what is wrong.
     * @return the exception to throw.
     */
    GeometryDataException error(final String message) {
        return errors.apply(message);
    }

    /**
     * Keeps the default value of an attribute, or the targets of a relationship.
     *
     * @param attribute name of the attribute.
     * @param value     value.
     */
    void put(final String attribute, final Object value) {
        values.put(attribute, value);
    }

    /**
     * Keeps the time samples of an attribute.
     *
     * @param attributeSamples samples.
     */
    void putSamples(final USDASamples attributeSamples) {
        samples.put(attributeSamples.name(), attributeSamples);
    }

    /**
     * Sets the primvars of the joint influences.
     *
     * @param newInfluences primvars.
     */
    void setInfluences(final USDAInfluences.Primvars newInfluences) {
        influences = newInfluences;
    }

    /**
     * Sets the geometry bind transform.
     *
     * @param matrix 4x4 matrix in column-major order.
     */
    void setGeomBindTransform(final double[] matrix) {
        geomBindTransform = matrix;
    }

    /**
     * Sets the frames of the points.
     *
     * @param frames frames in the order of their times.
     */
    void setPointFrames(final List<USDAModel.Frame> frames) {
        pointFrames = List.copyOf(frames);
    }

    /**
     * Sets the frames of the normals.
     *
     * @param frames frames in the order of their times.
     */
    void setNormalFrames(final List<USDAModel.Frame> frames) {
        normalFrames = List.copyOf(frames);
    }

    /**
     * Sets the primitive of the prim.
     *
     * @param index position in the primitives of the model.
     */
    void setPrimitive(final int index) {
        primitive = index;
    }

    /**
     * Gets the first target of a relationship of the prim or of the nearest ancestor that declares it.
     *
     * @param relationship name of the relationship.
     * @return the target, or null if none declares it or the one that does it has no target.
     */
    private String inheritedTarget(final String relationship) {
        final var targets = tokens(relationship);
        if (targets != null) {
            return targets.isEmpty() ? null : targets.getFirst();
        }
        return parent != null ? parent.inheritedTarget(relationship) : null;
    }

    /**
     * Type of a prim that is kept for the scene.
     */
    enum Type {

        /**
         * {@code Xform}, {@code Scope} or a prim without type.
         */
        CONTAINER,

        /**
         * {@code SkelRoot}.
         */
        SKEL_ROOT,

        /**
         * {@code Mesh}, {@code Points} or {@code BasisCurves}.
         */
        GEOMETRY,

        /**
         * {@code Camera}.
         */
        CAMERA,

        /**
         * {@code Skeleton}.
         */
        SKELETON,

        /**
         * {@code SkelAnimation}.
         */
        SKEL_ANIMATION,

        /**
         * {@code BlendShape}.
         */
        BLEND_SHAPE
    }
}
