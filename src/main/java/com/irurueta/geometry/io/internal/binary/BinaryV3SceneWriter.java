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
package com.irurueta.geometry.io.internal.binary;

import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneNode;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.core.SceneParts;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Writes the content of the sections of a scene and of its animations (see {@link BinaryV3Format} and the
 * specification in the documentation), through the helpers of a {@link BinaryV3Writer}, which starts and ends each
 * section.
 * <p>
 * A string is its length in bytes of UTF-8 (32 bits, {@code 0xffffffff} when it is null) followed by its bytes, and
 * zeros up to the next multiple of 8 bytes. Every array of doubles starts at a multiple of 8 bytes.
 */
final class BinaryV3SceneWriter {

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Position of the start control times among the arrays of a B&eacute;zier channel.
     */
    private static final int START_CONTROL_TIMES = 2;

    /**
     * Writer of the file.
     */
    private final BinaryV3Writer writer;

    /**
     * Constructor.
     *
     * @param writer writer of the file.
     */
    BinaryV3SceneWriter(final BinaryV3Writer writer) {
        this.writer = writer;
    }

    /**
     * Writes the section of a scene: its header, cameras, nodes and skins. Materials are stored in their own sections
     * and animations too.
     *
     * @param scene         scene to write.
     * @param materialCount number of materials of the scene, which are the first ones of the file.
     * @throws IOException if an I/O error occurs.
     */
    void writeScene(final Scene scene, final int materialCount) throws IOException {
        final var cameras = scene.getCameras();
        final var skins = scene.getSkins();
        writer.putInt(BinaryV3Format.SCENE_HEADER_SIZE);
        writer.putInt(materialCount);
        writer.putInt(cameras.size());
        writer.putInt(scene.getNodeCount());
        writer.putInt(skins.size());
        writer.putInt(0);
        for (final var camera : cameras) {
            writeCamera(camera);
        }
        for (final var node : scene.getNodes()) {
            writeNode(node);
        }
        for (final var skin : skins) {
            writeSkin(skin);
        }
    }

    /**
     * Writes the section of an animation.
     *
     * @param animation animation to write.
     * @throws IOException if an I/O error occurs.
     */
    void writeAnimation(final Animation animation) throws IOException {
        final var channels = animation.getChannels();
        writer.putDouble(animation.getDuration());
        writer.putInt(channels.size());
        writeString(animation.getName());
        for (final var channel : channels) {
            writeChannel(channel);
        }
    }

    /**
     * Writes a camera.
     *
     * @param camera camera to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeCamera(final SceneCamera camera) throws IOException {
        final var perspective = camera.getType() == SceneCamera.Type.PERSPECTIVE;
        var flags = 0;
        if (camera.isHorizontal()) {
            flags |= BinaryV3Format.CAMERA_FLAG_HORIZONTAL;
        }
        if (camera.isAspectRatioAvailable()) {
            flags |= BinaryV3Format.CAMERA_FLAG_ASPECT_RATIO;
        }
        writer.putInt(perspective ? BinaryV3Format.CAMERA_PERSPECTIVE : BinaryV3Format.CAMERA_ORTHOGRAPHIC);
        writer.putInt(flags);
        writeString(camera.getName());
        if (perspective) {
            writer.putDouble(camera.isHorizontal() ? camera.getHorizontalFieldOfView()
                    : camera.getVerticalFieldOfView());
            writer.putDouble(camera.getAspectRatio());
        } else {
            writer.putDouble(camera.getHalfWidth());
            writer.putDouble(camera.getHalfHeight());
        }
        writer.putDouble(camera.getNear());
        writer.putDouble(camera.getFar());
    }

    /**
     * Writes a node.
     *
     * @param node node to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeNode(final SceneNode node) throws IOException {
        final var parent = node.getParent();
        final var transform = node.getLocalTransform();
        final var weights = node.getMorphWeights();
        writer.putInt(parent != null ? parent.getIndex() : Scene.NO_PARENT);
        writer.putInt(node.getCameraIndex());
        writer.putInt(code(transform.getType()));
        writer.putInt(node.isVisible() ? BinaryV3Format.NODE_FLAG_VISIBLE : 0);
        writer.putInt(transform.getOperations().size());
        writer.putInt(weights.length);
        writeString(node.getName());
        writeTransform(transform);
        writeDoubles(weights);
    }

    /**
     * Writes the values of the transform of a node.
     *
     * @param transform transform to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeTransform(final NodeTransform transform) throws IOException {
        switch (transform.getType()) {
            case TRANSLATION_ROTATION_SCALE -> {
                writeDoubles(transform.getTranslation());
                writeDoubles(transform.getRotation());
                writeDoubles(transform.getScale());
            }
            case MATRIX -> {
                final var matrix = new double[MATRIX_VALUES];
                transform.getMatrix(matrix, 0);
                writeDoubles(matrix);
            }
            default -> {
                for (final var operation : transform.getOperations()) {
                    writeOperation(operation);
                }
            }
        }
    }

    /**
     * Writes a transform operation.
     *
     * @param operation operation to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeOperation(final TransformOperation operation) throws IOException {
        final var values = operation.getValues();
        writer.putInt(code(operation.getType()));
        writeString(operation.getName());
        writer.putInt(values.length);
        writer.writePadding();
        writeDoubles(values);
    }

    /**
     * Writes a skin.
     *
     * @param skin skin to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeSkin(final SceneSkin skin) throws IOException {
        final var jointCount = skin.getJointCount();
        writer.putInt(jointCount);
        writer.putInt(skin.getSkeletonRoot());
        writeString(skin.getName());
        for (var i = 0; i < jointCount; i++) {
            writer.putInt(skin.getJoint(i));
        }
        writer.writePadding();
        final var matrix = new double[MATRIX_VALUES];
        for (var i = 0; i < jointCount; i++) {
            skin.getInverseBindMatrix(i, matrix, 0);
            writeDoubles(matrix);
        }
    }

    /**
     * Writes a channel of an animation. A B&eacute;zier channel also has the number of its control times, which can be
     * one per segment or one per segment and component.
     *
     * @param channel channel to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeChannel(final AnimationChannel channel) throws IOException {
        final var target = channel.getTarget();
        final var arrays = SceneParts.channelArrays(channel);
        writer.putInt(code(target.getProperty()));
        writer.putInt(target.getIndex());
        writer.putInt(target.getOperation());
        writer.putInt(target.getFirstComponent());
        writer.putInt(target.getComponentCount());
        writer.putInt(code(channel.getInterpolation()));
        writer.putInt(arrays[0].length);
        writer.putInt(arrays[1].length);
        if (channel.getInterpolation() == AnimationChannel.Interpolation.BEZIER) {
            writer.putInt(arrays[START_CONTROL_TIMES].length);
            writer.putInt(0);
        }
        for (final var array : arrays) {
            writeDoubles(array);
        }
    }

    /**
     * Writes a string, padded to 8 bytes.
     *
     * @param value string to write, which can be null.
     * @throws IOException if an I/O error occurs.
     */
    private void writeString(final String value) throws IOException {
        if (value == null) {
            writer.putInt(BinaryV3Format.NULL_STRING_LENGTH);
        } else {
            final var bytes = value.getBytes(StandardCharsets.UTF_8);
            writer.putInt(bytes.length);
            writer.writeBytes(bytes);
        }
        writer.writePadding();
    }

    /**
     * Writes doubles.
     *
     * @param values values to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeDoubles(final double[] values) throws IOException {
        for (final var value : values) {
            writer.putDouble(value);
        }
    }

    /**
     * Gets the code of a type of transform.
     *
     * @param type type of transform.
     * @return code stored in the file.
     */
    private static int code(final NodeTransform.Type type) {
        return switch (type) {
            case TRANSLATION_ROTATION_SCALE -> BinaryV3Format.TRANSFORM_TRANSLATION_ROTATION_SCALE;
            case MATRIX -> BinaryV3Format.TRANSFORM_MATRIX;
            case OPERATIONS -> BinaryV3Format.TRANSFORM_OPERATIONS;
        };
    }

    /**
     * Gets the code of a type of transform operation.
     *
     * @param type type of operation.
     * @return code stored in the file.
     */
    private static int code(final TransformOperation.Type type) {
        return switch (type) {
            case TRANSLATION -> BinaryV3Format.OPERATION_TRANSLATION;
            case AXIS_ROTATION -> BinaryV3Format.OPERATION_AXIS_ROTATION;
            case QUATERNION_ROTATION -> BinaryV3Format.OPERATION_QUATERNION_ROTATION;
            case SCALE -> BinaryV3Format.OPERATION_SCALE;
            case MATRIX -> BinaryV3Format.OPERATION_MATRIX;
            case SKEW -> BinaryV3Format.OPERATION_SKEW;
            case LOOK_AT -> BinaryV3Format.OPERATION_LOOK_AT;
        };
    }

    /**
     * Gets the code of an animated property.
     *
     * @param property animated property.
     * @return code stored in the file.
     */
    private static int code(final AnimationChannel.Property property) {
        return switch (property) {
            case TRANSLATION -> BinaryV3Format.PROPERTY_CODE_TRANSLATION;
            case ROTATION -> BinaryV3Format.PROPERTY_CODE_ROTATION;
            case SCALE -> BinaryV3Format.PROPERTY_CODE_SCALE;
            case VISIBILITY -> BinaryV3Format.PROPERTY_CODE_VISIBILITY;
            case BASE_COLOR -> BinaryV3Format.PROPERTY_CODE_BASE_COLOR;
            case EMISSIVE_COLOR -> BinaryV3Format.PROPERTY_CODE_EMISSIVE_COLOR;
            case AMBIENT_COLOR -> BinaryV3Format.PROPERTY_CODE_AMBIENT_COLOR;
            case DIFFUSE_COLOR -> BinaryV3Format.PROPERTY_CODE_DIFFUSE_COLOR;
            case SPECULAR_COLOR -> BinaryV3Format.PROPERTY_CODE_SPECULAR_COLOR;
            case VERTICAL_FIELD_OF_VIEW -> BinaryV3Format.PROPERTY_CODE_VERTICAL_FIELD_OF_VIEW;
            case ASPECT_RATIO -> BinaryV3Format.PROPERTY_CODE_ASPECT_RATIO;
            case HALF_WIDTH -> BinaryV3Format.PROPERTY_CODE_HALF_WIDTH;
            case HALF_HEIGHT -> BinaryV3Format.PROPERTY_CODE_HALF_HEIGHT;
            case NEAR -> BinaryV3Format.PROPERTY_CODE_NEAR;
            case FAR -> BinaryV3Format.PROPERTY_CODE_FAR;
            case MORPH_WEIGHTS -> BinaryV3Format.PROPERTY_CODE_MORPH_WEIGHTS;
            case OPERATION -> BinaryV3Format.PROPERTY_CODE_OPERATION;
            case OPACITY -> BinaryV3Format.PROPERTY_CODE_OPACITY;
            case HORIZONTAL_FIELD_OF_VIEW -> BinaryV3Format.PROPERTY_CODE_HORIZONTAL_FIELD_OF_VIEW;
        };
    }

    /**
     * Gets the code of an interpolation.
     *
     * @param interpolation interpolation.
     * @return code stored in the file.
     */
    private static int code(final AnimationChannel.Interpolation interpolation) {
        return switch (interpolation) {
            case STEP -> BinaryV3Format.INTERPOLATION_STEP;
            case LINEAR -> BinaryV3Format.INTERPOLATION_LINEAR;
            case CUBICSPLINE -> BinaryV3Format.INTERPOLATION_CUBICSPLINE;
            case BEZIER -> BinaryV3Format.INTERPOLATION_BEZIER;
            case HERMITE -> BinaryV3Format.INTERPOLATION_HERMITE;
        };
    }
}
