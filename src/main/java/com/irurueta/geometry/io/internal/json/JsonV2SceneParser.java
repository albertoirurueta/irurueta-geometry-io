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
package com.irurueta.geometry.io.internal.json;

import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.SceneParts;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Parses the value of the {@code scene} member of a JSON v2 document, written by {@link JsonV2SceneWriter}.
 * <p>
 * Members can be in any order, unknown ones are skipped and repeated known ones are an error. All the elements are
 * parsed first and the scene is built at the end, so that they can be added in the order that the scene model needs.
 * Arrays grow as their values are read, so memory is never allocated for values that are not in the document. Every
 * violation, including those reported by the scene model, is a {@link GeometryDataException}.
 */
final class JsonV2SceneParser {

    /**
     * Initial capacity of the arrays of numbers.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Parser of the document.
     */
    private final JsonParser parser;

    /**
     * Materials of the document.
     */
    private final Material[] materials;

    /**
     * Cameras read.
     */
    private List<SceneCamera> cameras = List.of();

    /**
     * Nodes read.
     */
    private List<NodeData> nodes = List.of();

    /**
     * Skins read.
     */
    private List<SceneSkin> skins = List.of();

    /**
     * Animations read.
     */
    private List<Animation> animations = List.of();

    /**
     * Number of materials of the scene.
     */
    private int materialCount;

    /**
     * Constructor.
     *
     * @param parser    parser placed before the value of the scene.
     * @param materials materials of the document.
     */
    JsonV2SceneParser(final JsonParser parser, final Material[] materials) {
        this.parser = parser;
        this.materials = materials;
    }

    /**
     * Parses the scene. It must be called once.
     *
     * @return the scene.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene is not valid.
     */
    Scene parse() throws IOException, GeometryDataException {
        try {
            readObject(this::readSceneMember);
            return build();
        } catch (final IllegalArgumentException e) {
            throw new GeometryDataException("Wrong scene: " + e.getMessage(), e);
        }
    }

    /**
     * Builds the scene with the elements read.
     *
     * @return the scene.
     * @throws GeometryDataException if there are not enough materials.
     */
    private Scene build() throws GeometryDataException {
        if (materialCount < 0 || materialCount > materials.length) {
            throw new GeometryDataException("Wrong number of materials of the scene: " + materialCount);
        }
        final var builder = new Scene.Builder();
        cameras.forEach(builder::addCamera);
        for (final var node : nodes) {
            final var index = builder.addNode(node.name, node.parent, node.transform);
            builder.setNodeCamera(index, node.camera);
            builder.setNodeVisible(index, node.visible);
            builder.setNodeMorphWeights(index, node.morphWeights);
        }
        for (var i = 0; i < materialCount; i++) {
            builder.addMaterial(materials[i]);
        }
        skins.forEach(builder::addSkin);
        animations.forEach(builder::addAnimation);
        return builder.build();
    }

    /**
     * Reads a member of the scene.
     *
     * @param name name of the member.
     * @return true if it is known and has been read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    private boolean readSceneMember(final String name) throws IOException, GeometryDataException {
        switch (name) {
            case JsonV2Format.KEY_MATERIAL_COUNT -> materialCount = parser.nextInt();
            case JsonV2Format.KEY_CAMERAS -> cameras = readList(this::readCamera);
            case JsonV2Format.KEY_NODES -> nodes = readList(this::readNode);
            case JsonV2Format.KEY_SKINS -> skins = readList(this::readSkin);
            case JsonV2Format.KEY_ANIMATIONS -> animations = readList(this::readAnimation);
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * Reads an object, skipping unknown members.
     *
     * @param members reads the known members.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the object is not valid or a known member is repeated.
     */
    private void readObject(final MemberReader members) throws IOException, GeometryDataException {
        final Set<String> seen = new HashSet<>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var name = parser.nextName();
            if (!members.read(name)) {
                parser.skipValue();
            } else if (!seen.add(name)) {
                throw new GeometryDataException("Repeated key " + name);
            }
        }
        parser.endObject();
    }

    /**
     * Reads an array.
     *
     * @param elements reads each element.
     * @param <T>      type of the elements.
     * @return the elements.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private <T> List<T> readList(final ElementReader<T> elements) throws IOException, GeometryDataException {
        final var result = new ArrayList<T>();
        parser.beginArray();
        while (parser.hasNext()) {
            result.add(elements.read());
        }
        parser.endArray();
        return result;
    }

    /**
     * Reads an array of numbers.
     *
     * @return the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private double[] readDoubles() throws IOException, GeometryDataException {
        var values = new double[INITIAL_CAPACITY];
        var count = 0;
        parser.beginArray();
        while (parser.hasNext()) {
            if (count == values.length) {
                values = Arrays.copyOf(values,
                        ChunkArrays.grow(count, (long) count + 1, ChunkArrays.MAX_ARRAY_LENGTH));
            }
            values[count++] = parser.nextDouble();
        }
        parser.endArray();
        return Arrays.copyOf(values, count);
    }

    /**
     * Reads a camera.
     *
     * @return the camera.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the camera is not valid.
     */
    private SceneCamera readCamera() throws IOException, GeometryDataException {
        final var data = new CameraData();
        readObject(data::read);
        return data.build();
    }

    /**
     * Reads a node.
     *
     * @return data of the node.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the node is not valid.
     */
    private NodeData readNode() throws IOException, GeometryDataException {
        final var data = new NodeData();
        readObject(data::read);
        data.completeTransform();
        return data;
    }

    /**
     * Reads an operation of a transform.
     *
     * @return the operation.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the operation is not valid.
     */
    private TransformOperation readOperation() throws IOException, GeometryDataException {
        final var data = new OperationData();
        readObject(data::read);
        return SceneParts.operation(data.type, data.name, data.values);
    }

    /**
     * Reads a skin.
     *
     * @return the skin.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the skin is not valid.
     */
    private SceneSkin readSkin() throws IOException, GeometryDataException {
        final var data = new SkinData();
        readObject(data::read);
        return new SceneSkin(data.name, data.joints, data.inverseBindMatrices, data.skeletonRoot);
    }

    /**
     * Reads an animation.
     *
     * @return the animation.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the animation is not valid.
     */
    private Animation readAnimation() throws IOException, GeometryDataException {
        final var data = new AnimationData();
        readObject(data::read);
        return data.duration == null ? new Animation(data.name, data.channels)
                : new Animation(data.name, data.channels, data.duration);
    }

    /**
     * Reads a channel of an animation.
     *
     * @return the channel.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the channel is not valid.
     */
    private AnimationChannel readChannel() throws IOException, GeometryDataException {
        final var data = new ChannelData();
        readObject(data::read);
        return data.build();
    }

    /**
     * Reads the value of an enumeration from its text.
     *
     * @param values values of the enumeration.
     * @param text   gives the text of each value.
     * @param <E>    type of the enumeration.
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if there is no value with the text read.
     */
    private <E extends Enum<E>> E readEnum(final E[] values, final Function<E, String> text)
            throws IOException, GeometryDataException {
        final var read = parser.nextString();
        for (final var value : values) {
            if (text.apply(value).equals(read)) {
                return value;
            }
        }
        throw new GeometryDataException("Unknown value " + read);
    }

    /**
     * Checks that a required member has been found.
     *
     * @param value value of the member, or null.
     * @param name  name of the member.
     * @param <T>   type of the value.
     * @return the value.
     * @throws GeometryDataException if it is missing.
     */
    private static <T> T required(final T value, final String name) throws GeometryDataException {
        if (value == null) {
            throw new GeometryDataException("Missing member of the scene: " + name);
        }
        return value;
    }

    /**
     * Reads one member of an object.
     */
    @FunctionalInterface
    private interface MemberReader {

        /**
         * Reads the value of a member if it is known.
         *
         * @param name name of the member, already consumed.
         * @return true if the value has been read, false if the member is unknown.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not valid.
         */
        boolean read(String name) throws IOException, GeometryDataException;
    }

    /**
     * Reads one element of an array.
     *
     * @param <T> type of the element.
     */
    @FunctionalInterface
    private interface ElementReader<T> {

        /**
         * Reads an element.
         *
         * @return the element.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the element is not valid.
         */
        T read() throws IOException, GeometryDataException;
    }

    /**
     * Members of a camera.
     */
    private final class CameraData {

        /**
         * Type, or null.
         */
        private SceneCamera.Type type;

        /**
         * Name, or null.
         */
        private String name;

        /**
         * Numbers found, by key.
         */
        private final Map<String, Double> numbers = new HashMap<>();

        /**
         * Reads a member.
         *
         * @param key name of the member.
         * @return true if it is known.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not valid.
         */
        private boolean read(final String key) throws IOException, GeometryDataException {
            switch (key) {
                case JsonV2Format.KEY_TYPE -> type = readEnum(SceneCamera.Type.values(), JsonV2Format::text);
                case JsonV2Format.KEY_NAME -> name = parser.nextString();
                case JsonV2Format.KEY_VERTICAL_FIELD_OF_VIEW, JsonV2Format.KEY_HORIZONTAL_FIELD_OF_VIEW,
                     JsonV2Format.KEY_ASPECT_RATIO, JsonV2Format.KEY_HALF_WIDTH, JsonV2Format.KEY_HALF_HEIGHT,
                     JsonV2Format.KEY_NEAR, JsonV2Format.KEY_FAR -> numbers.put(key, parser.nextDouble());
                default -> {
                    return false;
                }
            }
            return true;
        }

        /**
         * Builds the camera.
         *
         * @return the camera.
         * @throws GeometryDataException if a required member is missing.
         */
        private SceneCamera build() throws GeometryDataException {
            required(type, JsonV2Format.KEY_TYPE);
            final var near = number(JsonV2Format.KEY_NEAR);
            if (type == SceneCamera.Type.ORTHOGRAPHIC) {
                return SceneCamera.orthographic(name, number(JsonV2Format.KEY_HALF_WIDTH),
                        number(JsonV2Format.KEY_HALF_HEIGHT), near, number(JsonV2Format.KEY_FAR));
            }
            final var far = numbers.getOrDefault(JsonV2Format.KEY_FAR, Double.POSITIVE_INFINITY);
            final var aspectRatio = numbers.get(JsonV2Format.KEY_ASPECT_RATIO);
            if (numbers.containsKey(JsonV2Format.KEY_HORIZONTAL_FIELD_OF_VIEW)) {
                if (numbers.containsKey(JsonV2Format.KEY_VERTICAL_FIELD_OF_VIEW)) {
                    throw new GeometryDataException("A camera of the scene has two fields of view");
                }
                final var horizontal = number(JsonV2Format.KEY_HORIZONTAL_FIELD_OF_VIEW);
                return aspectRatio == null ? SceneCamera.perspectiveHorizontal(name, horizontal, near, far)
                        : SceneCamera.perspectiveHorizontal(name, horizontal, aspectRatio, near, far);
            }
            final var vertical = number(JsonV2Format.KEY_VERTICAL_FIELD_OF_VIEW);
            return aspectRatio == null ? SceneCamera.perspective(name, vertical, near, far)
                    : SceneCamera.perspective(name, vertical, aspectRatio, near, far);
        }

        /**
         * Gets a required number.
         *
         * @param key name of the member.
         * @return the value.
         * @throws GeometryDataException if it is missing.
         */
        private double number(final String key) throws GeometryDataException {
            return required(numbers.get(key), key);
        }
    }

    /**
     * Members of a node.
     */
    private final class NodeData {

        /**
         * Name, or null.
         */
        private String name;

        /**
         * Index of the parent.
         */
        private int parent = Scene.NO_PARENT;

        /**
         * Index of the camera.
         */
        private int camera = Scene.NO_CAMERA;

        /**
         * Visibility.
         */
        private boolean visible = true;

        /**
         * Morph weights, or null.
         */
        private double[] morphWeights;

        /**
         * Translation, or null.
         */
        private double[] translation;

        /**
         * Rotation, or null.
         */
        private double[] rotation;

        /**
         * Scale, or null.
         */
        private double[] scale;

        /**
         * Matrix, or null.
         */
        private double[] matrix;

        /**
         * Operations, or null.
         */
        private List<TransformOperation> operations;

        /**
         * Transform of the node, set by {@link #completeTransform()}.
         */
        private NodeTransform transform;

        /**
         * Reads a member.
         *
         * @param key name of the member.
         * @return true if it is known.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not valid.
         */
        private boolean read(final String key) throws IOException, GeometryDataException {
            switch (key) {
                case JsonV2Format.KEY_NAME -> name = parser.nextString();
                case JsonV2Format.KEY_PARENT -> parent = parser.nextInt();
                case JsonV2Format.KEY_CAMERA -> camera = parser.nextInt();
                case JsonV2Format.KEY_VISIBLE -> visible = parser.nextBoolean();
                case JsonV2Format.KEY_MORPH_WEIGHTS -> morphWeights = readDoubles();
                case JsonV2Format.KEY_TRANSLATION -> translation = readDoubles();
                case JsonV2Format.KEY_ROTATION -> rotation = readDoubles();
                case JsonV2Format.KEY_SCALE -> scale = readDoubles();
                case JsonV2Format.KEY_MATRIX -> matrix = readDoubles();
                case JsonV2Format.KEY_OPERATIONS -> operations = readList(JsonV2SceneParser.this::readOperation);
                default -> {
                    return false;
                }
            }
            return true;
        }

        /**
         * Builds the transform of the node from its members. Without any, it is the identity.
         *
         * @throws GeometryDataException if the node has several kinds of transform.
         */
        private void completeTransform() throws GeometryDataException {
            final var trs = translation != null || rotation != null || scale != null;
            if ((trs ? 1 : 0) + (matrix != null ? 1 : 0) + (operations != null ? 1 : 0) > 1) {
                throw new GeometryDataException("A node of the scene has several transforms");
            }
            if (matrix != null) {
                transform = NodeTransform.ofMatrix(matrix);
            } else if (operations != null) {
                transform = NodeTransform.ofOperations(operations);
            } else {
                transform = NodeTransform.ofTranslationRotationScale(translation, rotation, scale);
            }
        }
    }

    /**
     * Members of an operation of a transform.
     */
    private final class OperationData {

        /**
         * Type, or null.
         */
        private TransformOperation.Type type;

        /**
         * Name, or null.
         */
        private String name;

        /**
         * Values, or null.
         */
        private double[] values;

        /**
         * Reads a member.
         *
         * @param key name of the member.
         * @return true if it is known.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not valid.
         */
        private boolean read(final String key) throws IOException, GeometryDataException {
            switch (key) {
                case JsonV2Format.KEY_TYPE -> type = readEnum(TransformOperation.Type.values(), JsonV2Format::text);
                case JsonV2Format.KEY_NAME -> name = parser.nextString();
                case JsonV2Format.KEY_VALUES -> values = readDoubles();
                default -> {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Members of a skin.
     */
    private final class SkinData {

        /**
         * Name, or null.
         */
        private String name;

        /**
         * Joints, or null.
         */
        private int[] joints;

        /**
         * Inverse bind matrices, or null.
         */
        private double[] inverseBindMatrices;

        /**
         * Skeleton root.
         */
        private int skeletonRoot = SceneSkin.NO_SKELETON_ROOT;

        /**
         * Reads a member.
         *
         * @param key name of the member.
         * @return true if it is known.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not valid.
         */
        private boolean read(final String key) throws IOException, GeometryDataException {
            switch (key) {
                case JsonV2Format.KEY_NAME -> name = parser.nextString();
                case JsonV2Format.KEY_JOINTS -> joints = parser.nextInts(-1);
                case JsonV2Format.KEY_INVERSE_BIND_MATRICES -> inverseBindMatrices = readDoubles();
                case JsonV2Format.KEY_SKELETON_ROOT -> skeletonRoot = parser.nextInt();
                default -> {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Members of an animation.
     */
    private final class AnimationData {

        /**
         * Name, or null.
         */
        private String name;

        /**
         * Duration, or null to take the time of the last keyframe.
         */
        private Double duration;

        /**
         * Channels.
         */
        private List<AnimationChannel> channels = List.of();

        /**
         * Reads a member.
         *
         * @param key name of the member.
         * @return true if it is known.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not valid.
         */
        private boolean read(final String key) throws IOException, GeometryDataException {
            switch (key) {
                case JsonV2Format.KEY_NAME -> name = parser.nextString();
                case JsonV2Format.KEY_DURATION -> duration = parser.nextDouble();
                case JsonV2Format.KEY_CHANNELS -> channels = readList(JsonV2SceneParser.this::readChannel);
                default -> {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Members of a channel of an animation.
     */
    private final class ChannelData {

        /**
         * Property, or null.
         */
        private AnimationChannel.Property property;

        /**
         * Interpolation, or null.
         */
        private AnimationChannel.Interpolation interpolation;

        /**
         * Index of the target, or null.
         */
        private Integer index;

        /**
         * Index of the operation.
         */
        private int operation = AnimationTarget.NO_OPERATION;

        /**
         * First component.
         */
        private int firstComponent;

        /**
         * Number of components, or null if it is that of the property.
         */
        private Integer componentCount;

        /**
         * Arrays of the keyframes found, by key.
         */
        private final Map<String, double[]> arrays = new HashMap<>();

        /**
         * Reads a member.
         *
         * @param key name of the member.
         * @return true if it is known.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not valid.
         */
        private boolean read(final String key) throws IOException, GeometryDataException {
            switch (key) {
                case JsonV2Format.KEY_PROPERTY ->
                        property = readEnum(AnimationChannel.Property.values(), JsonV2Format::text);
                case JsonV2Format.KEY_INTERPOLATION ->
                        interpolation = readEnum(AnimationChannel.Interpolation.values(), JsonV2Format::text);
                case JsonV2Format.KEY_INDEX -> index = parser.nextInt();
                case JsonV2Format.KEY_OPERATION -> operation = parser.nextInt();
                case JsonV2Format.KEY_FIRST_COMPONENT -> firstComponent = parser.nextInt();
                case JsonV2Format.KEY_COMPONENT_COUNT -> componentCount = parser.nextInt();
                case JsonV2Format.KEY_TIMES, JsonV2Format.KEY_VALUES, JsonV2Format.KEY_IN_TANGENTS,
                     JsonV2Format.KEY_OUT_TANGENTS, JsonV2Format.KEY_START_CONTROL_TIMES,
                     JsonV2Format.KEY_START_CONTROL_VALUES, JsonV2Format.KEY_END_CONTROL_TIMES,
                     JsonV2Format.KEY_END_CONTROL_VALUES -> arrays.put(key, readDoubles());
                default -> {
                    return false;
                }
            }
            return true;
        }

        /**
         * Builds the channel.
         *
         * @return the channel.
         * @throws GeometryDataException if a required member is missing or the values are not valid.
         */
        private AnimationChannel build() throws GeometryDataException {
            required(property, JsonV2Format.KEY_PROPERTY);
            required(interpolation, JsonV2Format.KEY_INTERPOLATION);
            required(index, JsonV2Format.KEY_INDEX);
            final var target = SceneParts.target(property, index, operation, firstComponent,
                    componentCount != null ? componentCount : property.getComponentCount());
            final var keys = JsonV2Format.arrayKeys(interpolation);
            final var values = new double[keys.length][];
            for (var i = 0; i < keys.length; i++) {
                values[i] = required(arrays.get(keys[i]), keys[i]);
            }
            return SceneParts.channel(target, interpolation, values);
        }
    }
}
