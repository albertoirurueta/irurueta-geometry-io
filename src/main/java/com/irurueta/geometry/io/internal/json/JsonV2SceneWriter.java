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
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneNode;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.core.SceneParts;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Writes the value of the {@code scene} member of a JSON v2 document. The text is written in pieces, one number at a
 * time, so the text of the keyframes is never held in memory.
 * <p>
 * Numbers are plain doubles, never base64. Values that have their default are omitted: null names, a parent, camera or
 * skeleton root of -1, a visible node, an infinite far plane, a missing aspect ratio, a first component of 0 and a
 * number of components that is that of the property.
 */
final class JsonV2SceneWriter {

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * End of an object.
     */
    private static final String CLOSE_OBJECT = "}";

    /**
     * End of an array.
     */
    private static final String CLOSE_ARRAY = "]";

    /**
     * Separator of values.
     */
    private static final String COMMA = ",";

    /**
     * Receives the text.
     */
    private final Output output;

    /**
     * Constructor.
     *
     * @param output receives the text.
     */
    JsonV2SceneWriter(final Output output) {
        this.output = output;
    }

    /**
     * Checks that a scene can be written: names are not longer than what the reader accepts and the values of the
     * transforms of the nodes are finite. The scene model already checks the rest of the values.
     *
     * @param scene scene to check.
     * @throws GeometryDataException if the scene cannot be written.
     */
    static void check(final Scene scene) throws GeometryDataException {
        for (final var camera : scene.getCameras()) {
            checkName(camera.getName());
        }
        for (final var node : scene.getNodes()) {
            checkName(node.getName());
            checkTransform(node.getLocalTransform());
        }
        for (final var skin : scene.getSkins()) {
            checkName(skin.getName());
        }
        for (final var animation : scene.getAnimations()) {
            checkName(animation.getName());
        }
    }

    /**
     * Writes the object of a scene.
     *
     * @param scene         scene to write.
     * @param materialCount number of materials of the scene, which are the first ones of the document.
     * @throws IOException if an I/O error occurs.
     */
    void write(final Scene scene, final int materialCount) throws IOException {
        output.write('{' + JsonV2Writer.firstKey(JsonV2Format.KEY_MATERIAL_COUNT) + materialCount);
        writeList(JsonV2Format.KEY_CAMERAS, scene.getCameras(), this::writeCamera);
        writeList(JsonV2Format.KEY_NODES, scene.getNodes(), this::writeNode);
        writeList(JsonV2Format.KEY_SKINS, scene.getSkins(), this::writeSkin);
        writeList(JsonV2Format.KEY_ANIMATIONS, scene.getAnimations(), this::writeAnimation);
        output.write(CLOSE_OBJECT);
    }

    /**
     * Checks that a name is not longer than what the reader accepts.
     *
     * @param name name, or null.
     * @throws GeometryDataException if the name is too long.
     */
    private static void checkName(final String name) throws GeometryDataException {
        if (name != null && name.length() > BinaryV3Format.MAX_NAME_LENGTH) {
            throw new GeometryDataException("A name of the scene has " + name.length() + " characters, more than "
                    + BinaryV3Format.MAX_NAME_LENGTH);
        }
    }

    /**
     * Checks the names and values of the transform of a node.
     *
     * @param transform transform.
     * @throws GeometryDataException if a value is not finite or a name is too long.
     */
    private static void checkTransform(final NodeTransform transform) throws GeometryDataException {
        switch (transform.getType()) {
            case TRANSLATION_ROTATION_SCALE -> {
                checkFinite(transform.getTranslation());
                checkFinite(transform.getScale());
            }
            case MATRIX -> {
                final var matrix = new double[MATRIX_LENGTH];
                transform.getMatrix(matrix, 0);
                checkFinite(matrix);
            }
            default -> {
                for (final var operation : transform.getOperations()) {
                    checkName(operation.getName());
                    checkFinite(operation.getValues());
                }
            }
        }
    }

    /**
     * Checks that all the values are finite, because JSON cannot represent other ones.
     *
     * @param values values.
     * @throws GeometryDataException if a value is NaN or infinite.
     */
    private static void checkFinite(final double[] values) throws GeometryDataException {
        if (!Arrays.stream(values).allMatch(Double::isFinite)) {
            throw new GeometryDataException("A transform of the scene has a value that is not finite");
        }
    }

    /**
     * Writes a member that is an array of objects.
     *
     * @param key      key of the member.
     * @param elements elements of the array.
     * @param writer   writes one element.
     * @param <T>      type of the elements.
     * @throws IOException if an I/O error occurs.
     */
    private <T> void writeList(final String key, final List<T> elements, final ElementWriter<T> writer)
            throws IOException {
        output.write(JsonV2Writer.nextKey(key) + '[');
        var first = true;
        for (final var element : elements) {
            if (!first) {
                output.write(COMMA);
            }
            first = false;
            writer.write(element);
        }
        output.write(CLOSE_ARRAY);
    }

    /**
     * Writes a camera.
     *
     * @param camera camera.
     * @throws IOException if an I/O error occurs.
     */
    private void writeCamera(final SceneCamera camera) throws IOException {
        output.write('{' + JsonV2Writer.firstKey(JsonV2Format.KEY_TYPE) + '"'
                + JsonV2Format.text(camera.getType()) + '"');
        writeName(camera.getName());
        if (camera.getType() == SceneCamera.Type.ORTHOGRAPHIC) {
            writeNumber(JsonV2Format.KEY_HALF_WIDTH, camera.getHalfWidth());
            writeNumber(JsonV2Format.KEY_HALF_HEIGHT, camera.getHalfHeight());
        } else {
            if (camera.isHorizontal()) {
                writeNumber(JsonV2Format.KEY_HORIZONTAL_FIELD_OF_VIEW, camera.getHorizontalFieldOfView());
            } else {
                writeNumber(JsonV2Format.KEY_VERTICAL_FIELD_OF_VIEW, camera.getVerticalFieldOfView());
            }
            if (camera.isAspectRatioAvailable()) {
                writeNumber(JsonV2Format.KEY_ASPECT_RATIO, camera.getAspectRatio());
            }
        }
        writeNumber(JsonV2Format.KEY_NEAR, camera.getNear());
        if (Double.isFinite(camera.getFar())) {
            writeNumber(JsonV2Format.KEY_FAR, camera.getFar());
        }
        output.write(CLOSE_OBJECT);
    }

    /**
     * Writes a node. Its transform goes first, because every node has one.
     *
     * @param node node.
     * @throws IOException if an I/O error occurs.
     */
    private void writeNode(final SceneNode node) throws IOException {
        output.write("{");
        writeTransform(node.getLocalTransform());
        writeName(node.getName());
        if (node.getParent() != null) {
            writeInteger(JsonV2Format.KEY_PARENT, node.getParent().getIndex());
        }
        if (node.getCameraIndex() != Scene.NO_CAMERA) {
            writeInteger(JsonV2Format.KEY_CAMERA, node.getCameraIndex());
        }
        if (!node.isVisible()) {
            output.write(JsonV2Writer.nextKey(JsonV2Format.KEY_VISIBLE) + false);
        }
        if (node.getMorphTargetCount() > 0) {
            writeNumbers(JsonV2Writer.nextKey(JsonV2Format.KEY_MORPH_WEIGHTS), node.getMorphWeights());
        }
        output.write(CLOSE_OBJECT);
    }

    /**
     * Writes the members of the transform of a node, without a previous comma.
     *
     * @param transform transform.
     * @throws IOException if an I/O error occurs.
     */
    private void writeTransform(final NodeTransform transform) throws IOException {
        switch (transform.getType()) {
            case TRANSLATION_ROTATION_SCALE -> {
                writeNumbers(JsonV2Writer.firstKey(JsonV2Format.KEY_TRANSLATION), transform.getTranslation());
                writeNumbers(JsonV2Writer.nextKey(JsonV2Format.KEY_ROTATION), transform.getRotation());
                writeNumbers(JsonV2Writer.nextKey(JsonV2Format.KEY_SCALE), transform.getScale());
            }
            case MATRIX -> {
                final var matrix = new double[MATRIX_LENGTH];
                transform.getMatrix(matrix, 0);
                writeNumbers(JsonV2Writer.firstKey(JsonV2Format.KEY_MATRIX), matrix);
            }
            default -> {
                output.write(JsonV2Writer.firstKey(JsonV2Format.KEY_OPERATIONS) + '[');
                var first = true;
                for (final var operation : transform.getOperations()) {
                    if (!first) {
                        output.write(COMMA);
                    }
                    first = false;
                    writeOperation(operation);
                }
                output.write(CLOSE_ARRAY);
            }
        }
    }

    /**
     * Writes an operation of a transform.
     *
     * @param operation operation.
     * @throws IOException if an I/O error occurs.
     */
    private void writeOperation(final TransformOperation operation) throws IOException {
        output.write('{' + JsonV2Writer.firstKey(JsonV2Format.KEY_TYPE) + '"'
                + JsonV2Format.text(operation.getType()) + '"');
        writeName(operation.getName());
        writeNumbers(JsonV2Writer.nextKey(JsonV2Format.KEY_VALUES), operation.getValues());
        output.write(CLOSE_OBJECT);
    }

    /**
     * Writes a skin.
     *
     * @param skin skin.
     * @throws IOException if an I/O error occurs.
     */
    private void writeSkin(final SceneSkin skin) throws IOException {
        output.write('{' + JsonV2Writer.firstKey(JsonV2Format.KEY_JOINTS) + '[');
        for (var i = 0; i < skin.getJointCount(); i++) {
            output.write((i > 0 ? COMMA : "") + skin.getJoint(i));
        }
        output.write(CLOSE_ARRAY);
        writeName(skin.getName());
        output.write(JsonV2Writer.nextKey(JsonV2Format.KEY_INVERSE_BIND_MATRICES) + '[');
        final var matrix = new double[MATRIX_LENGTH];
        for (var i = 0; i < skin.getJointCount(); i++) {
            skin.getInverseBindMatrix(i, matrix, 0);
            for (var j = 0; j < MATRIX_LENGTH; j++) {
                output.write((i > 0 || j > 0 ? COMMA : "") + matrix[j]);
            }
        }
        output.write(CLOSE_ARRAY);
        if (skin.getSkeletonRoot() != SceneSkin.NO_SKELETON_ROOT) {
            writeInteger(JsonV2Format.KEY_SKELETON_ROOT, skin.getSkeletonRoot());
        }
        output.write(CLOSE_OBJECT);
    }

    /**
     * Writes an animation.
     *
     * @param animation animation.
     * @throws IOException if an I/O error occurs.
     */
    private void writeAnimation(final Animation animation) throws IOException {
        output.write('{' + JsonV2Writer.firstKey(JsonV2Format.KEY_DURATION) + animation.getDuration());
        writeName(animation.getName());
        writeList(JsonV2Format.KEY_CHANNELS, animation.getChannels(), this::writeChannel);
        output.write(CLOSE_OBJECT);
    }

    /**
     * Writes a channel of an animation.
     *
     * @param channel channel.
     * @throws IOException if an I/O error occurs.
     */
    private void writeChannel(final AnimationChannel channel) throws IOException {
        final var target = channel.getTarget();
        final var property = target.getProperty();
        output.write('{' + JsonV2Writer.firstKey(JsonV2Format.KEY_PROPERTY) + '"' + JsonV2Format.text(property)
                + '"');
        writeInteger(JsonV2Format.KEY_INDEX, target.getIndex());
        if (target.getOperation() != AnimationTarget.NO_OPERATION) {
            writeInteger(JsonV2Format.KEY_OPERATION, target.getOperation());
        }
        if (target.getFirstComponent() != 0) {
            writeInteger(JsonV2Format.KEY_FIRST_COMPONENT, target.getFirstComponent());
        }
        if (target.getComponentCount() != property.getComponentCount()) {
            writeInteger(JsonV2Format.KEY_COMPONENT_COUNT, target.getComponentCount());
        }
        output.write(JsonV2Writer.nextKey(JsonV2Format.KEY_INTERPOLATION) + '"'
                + JsonV2Format.text(channel.getInterpolation()) + '"');
        final var keys = JsonV2Format.arrayKeys(channel.getInterpolation());
        final var arrays = SceneParts.channelArrays(channel);
        for (var i = 0; i < keys.length; i++) {
            writeNumbers(JsonV2Writer.nextKey(keys[i]), arrays[i]);
        }
        output.write(CLOSE_OBJECT);
    }

    /**
     * Writes a name, if there is one.
     *
     * @param name name, or null.
     * @throws IOException if an I/O error occurs.
     */
    private void writeName(final String name) throws IOException {
        if (name != null) {
            output.write(JsonV2Writer.nextKey(JsonV2Format.KEY_NAME) + JsonText.quote(name));
        }
    }

    /**
     * Writes a member whose value is an integer and follows another one.
     *
     * @param key   key of the member.
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    private void writeInteger(final String key, final int value) throws IOException {
        output.write(JsonV2Writer.nextKey(key) + value);
    }

    /**
     * Writes a member whose value is a number and follows another one.
     *
     * @param key   key of the member.
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    private void writeNumber(final String key, final double value) throws IOException {
        output.write(JsonV2Writer.nextKey(key) + value);
    }

    /**
     * Writes a key and an array of numbers.
     *
     * @param key    text of the key, with its colon and previous comma if needed.
     * @param values values.
     * @throws IOException if an I/O error occurs.
     */
    private void writeNumbers(final String key, final double[] values) throws IOException {
        output.write(key + '[');
        for (var i = 0; i < values.length; i++) {
            if (i > 0) {
                output.write(COMMA);
            }
            output.write(Double.toString(values[i]));
        }
        output.write(CLOSE_ARRAY);
    }

    /**
     * Receives the text of the document.
     */
    @FunctionalInterface
    interface Output {

        /**
         * Writes text.
         *
         * @param text text to be written.
         * @throws IOException if an I/O error occurs.
         */
        void write(String text) throws IOException;
    }

    /**
     * Writes one element of an array.
     *
     * @param <T> type of the element.
     */
    @FunctionalInterface
    private interface ElementWriter<T> {

        /**
         * Writes an element.
         *
         * @param element element.
         * @throws IOException if an I/O error occurs.
         */
        void write(T element) throws IOException;
    }
}
