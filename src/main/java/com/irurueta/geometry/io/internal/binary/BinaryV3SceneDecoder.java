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

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.DoubleBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/**
 * Reads the sections of a scene and of its animations, written by {@link BinaryV3SceneWriter}, and builds the scene.
 * <p>
 * Every count of the file is checked against the bytes that are left in its section before memory is allocated, and
 * any violation, including those of the scene model, is reported as a {@link GeometryDataException}. The scene and its
 * keyframes are kept in the heap. A section can have more bytes after its content, which are ignored.
 * <p>
 * {@link #readScene(long, long, Material[])} must be called once, then {@link #readAnimation(long, long)} for each
 * animation, in order, and finally {@link #build()}.
 */
final class BinaryV3SceneDecoder {

    /**
     * Mask to convert a signed {@code int} into the {@code long} that holds the unsigned value.
     */
    private static final long UNSIGNED_INT_MASK = 0xffffffffL;

    /**
     * Minimum size in bytes of a camera.
     */
    private static final int MIN_CAMERA_SIZE = 48;

    /**
     * Minimum size in bytes of a node.
     */
    private static final int MIN_NODE_SIZE = 32;

    /**
     * Minimum size in bytes of a skin.
     */
    private static final int MIN_SKIN_SIZE = 16;

    /**
     * Minimum size in bytes of a transform operation.
     */
    private static final int MIN_OPERATION_SIZE = 16;

    /**
     * Minimum size in bytes of a channel.
     */
    private static final int MIN_CHANNEL_SIZE = 32;

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_VALUES = 3;

    /**
     * Number of values of a rotation.
     */
    private static final int ROTATION_VALUES = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Position of the start control times among the arrays of a B&eacute;zier channel.
     */
    private static final int START_CONTROL_TIMES = 2;

    /**
     * Position of the end control times among the arrays of a B&eacute;zier channel.
     */
    private static final int END_CONTROL_TIMES = 4;

    /**
     * Number of arrays of a channel with tangents.
     */
    private static final int TANGENT_ARRAYS = 4;

    /**
     * File access to the file.
     */
    private final AbstractFileAccess fileAccess;

    /**
     * Reusable buffer.
     */
    private final byte[] buffer = new byte[BinaryV3Decoder.BUFFER_SIZE];

    /**
     * View of {@link #buffer}, in the byte order of the file.
     */
    private final ByteBuffer byteBuffer;

    /**
     * Double view of {@link #byteBuffer}.
     */
    private final DoubleBuffer doubleView;

    /**
     * Builder of the scene.
     */
    private final Scene.Builder builder = new Scene.Builder();

    /**
     * Offset in the file of the section being read.
     */
    private long sectionOffset;

    /**
     * Size of the section being read.
     */
    private long sectionSize;

    /**
     * Position of the next byte to read, from the start of the section.
     */
    private long position;

    /**
     * Constructor.
     *
     * @param fileAccess file access to the file.
     * @param order      byte order of the file.
     */
    BinaryV3SceneDecoder(final AbstractFileAccess fileAccess, final ByteOrder order) {
        this.fileAccess = fileAccess;
        byteBuffer = ByteBuffer.wrap(buffer).order(order);
        doubleView = byteBuffer.asDoubleBuffer();
    }

    /**
     * Reads the section of the scene, and adds its materials.
     *
     * @param offset    offset of the section, which must be inside the file.
     * @param size      size of the section.
     * @param materials materials of the file, the first ones of which are those of the scene.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section is not valid.
     */
    void readScene(final long offset, final long size, final Material[] materials)
            throws IOException, GeometryDataException {
        startSection(offset, size);
        final var headerSize = readUnsigned();
        final var materialCount = readUnsigned();
        final var cameraCount = readUnsigned();
        final var nodeCount = readUnsigned();
        final var skinCount = readUnsigned();
        if (headerSize < BinaryV3Format.SCENE_HEADER_SIZE || headerSize > sectionSize) {
            throw new GeometryDataException("Invalid header size of the scene " + headerSize);
        }
        if (materialCount > materials.length) {
            throw new GeometryDataException("The scene has more materials than the file: " + materialCount);
        }
        position = BinaryV3Format.align(headerSize);

        try {
            checkCount(cameraCount, MIN_CAMERA_SIZE);
            for (var i = 0L; i < cameraCount; i++) {
                builder.addCamera(readCamera());
            }
            checkCount(nodeCount, MIN_NODE_SIZE);
            for (var i = 0L; i < nodeCount; i++) {
                readNode();
            }
            for (var i = 0; i < materialCount; i++) {
                builder.addMaterial(materials[i]);
            }
            checkCount(skinCount, MIN_SKIN_SIZE);
            for (var i = 0L; i < skinCount; i++) {
                builder.addSkin(readSkin());
            }
        } catch (final IllegalArgumentException e) {
            throw new GeometryDataException("Wrong scene: " + e.getMessage(), e);
        }
    }

    /**
     * Reads the section of an animation, and adds it to the scene.
     *
     * @param offset offset of the section, which must be inside the file.
     * @param size   size of the section.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section is not valid.
     */
    void readAnimation(final long offset, final long size) throws IOException, GeometryDataException {
        startSection(offset, size);
        final var duration = readDouble();
        final var channelCount = readUnsigned();
        final var name = readString();
        checkCount(channelCount, MIN_CHANNEL_SIZE);
        final var channels = new ArrayList<AnimationChannel>();
        for (var i = 0L; i < channelCount; i++) {
            channels.add(readChannel());
        }
        try {
            builder.addAnimation(new Animation(name, channels, duration));
        } catch (final IllegalArgumentException e) {
            throw new GeometryDataException("Wrong animation: " + e.getMessage(), e);
        }
    }

    /**
     * Builds the scene with everything read.
     *
     * @return the scene.
     */
    Scene build() {
        return builder.build();
    }

    /**
     * Starts the reading of a section.
     *
     * @param offset offset of the section.
     * @param size   size of the section.
     */
    private void startSection(final long offset, final long size) {
        sectionOffset = offset;
        sectionSize = size;
        position = 0;
    }

    /**
     * Reads a camera.
     *
     * @return the camera.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if the camera is not valid.
     * @throws IllegalArgumentException if its values are wrong.
     */
    private SceneCamera readCamera() throws IOException, GeometryDataException {
        final var type = readInt();
        final var flags = readInt();
        final var name = readString();
        final var horizontal = (flags & BinaryV3Format.CAMERA_FLAG_HORIZONTAL) != 0;
        final var hasAspectRatio = (flags & BinaryV3Format.CAMERA_FLAG_ASPECT_RATIO) != 0;
        final var first = readDouble();
        final var second = readDouble();
        final var near = readDouble();
        final var far = readDouble();
        if (type == BinaryV3Format.CAMERA_ORTHOGRAPHIC) {
            return SceneCamera.orthographic(name, first, second, near, far);
        }
        if (type != BinaryV3Format.CAMERA_PERSPECTIVE) {
            throw new GeometryDataException("Unsupported type of camera " + type);
        }
        if (horizontal) {
            return hasAspectRatio ? SceneCamera.perspectiveHorizontal(name, first, second, near, far)
                    : SceneCamera.perspectiveHorizontal(name, first, near, far);
        }
        return hasAspectRatio ? SceneCamera.perspective(name, first, second, near, far)
                : SceneCamera.perspective(name, first, near, far);
    }

    /**
     * Reads a node and adds it to the scene.
     *
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if the node is not valid.
     * @throws IllegalArgumentException if its values or references are wrong.
     */
    private void readNode() throws IOException, GeometryDataException {
        final var parent = readInt();
        final var camera = readInt();
        final var transformType = readInt();
        final var flags = readInt();
        final var operationCount = readUnsigned();
        final var weightCount = readUnsigned();
        final var name = readString();
        final var transform = readTransform(transformType, operationCount);
        final var weights = readDoubles(weightCount);

        final var node = builder.addNode(name, parent, transform);
        builder.setNodeCamera(node, camera);
        builder.setNodeVisible(node, (flags & BinaryV3Format.NODE_FLAG_VISIBLE) != 0);
        builder.setNodeMorphWeights(node, weights);
    }

    /**
     * Reads the transform of a node.
     *
     * @param type           code of the type of the transform.
     * @param operationCount number of operations.
     * @return the transform.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if the transform is not valid.
     * @throws IllegalArgumentException if its values are wrong.
     */
    private NodeTransform readTransform(final int type, final long operationCount)
            throws IOException, GeometryDataException {
        switch (type) {
            case BinaryV3Format.TRANSFORM_TRANSLATION_ROTATION_SCALE -> {
                final var translation = readDoubles(VECTOR_VALUES);
                final var rotation = readDoubles(ROTATION_VALUES);
                final var scale = readDoubles(VECTOR_VALUES);
                return NodeTransform.ofTranslationRotationScale(translation, rotation, scale);
            }
            case BinaryV3Format.TRANSFORM_MATRIX -> {
                return NodeTransform.ofMatrix(readDoubles(MATRIX_VALUES));
            }
            case BinaryV3Format.TRANSFORM_OPERATIONS -> {
                checkCount(operationCount, MIN_OPERATION_SIZE);
                final var operations = new ArrayList<TransformOperation>();
                for (var i = 0L; i < operationCount; i++) {
                    operations.add(readOperation());
                }
                return NodeTransform.ofOperations(operations);
            }
            default -> throw new GeometryDataException("Unsupported type of transform " + type);
        }
    }

    /**
     * Reads a transform operation.
     *
     * @return the operation.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the operation is not valid.
     */
    private TransformOperation readOperation() throws IOException, GeometryDataException {
        final var code = readInt();
        final var type = switch (code) {
            case BinaryV3Format.OPERATION_TRANSLATION -> TransformOperation.Type.TRANSLATION;
            case BinaryV3Format.OPERATION_AXIS_ROTATION -> TransformOperation.Type.AXIS_ROTATION;
            case BinaryV3Format.OPERATION_QUATERNION_ROTATION -> TransformOperation.Type.QUATERNION_ROTATION;
            case BinaryV3Format.OPERATION_SCALE -> TransformOperation.Type.SCALE;
            case BinaryV3Format.OPERATION_MATRIX -> TransformOperation.Type.MATRIX;
            case BinaryV3Format.OPERATION_SKEW -> TransformOperation.Type.SKEW;
            case BinaryV3Format.OPERATION_LOOK_AT -> TransformOperation.Type.LOOK_AT;
            default -> throw new GeometryDataException("Unsupported type of transform operation " + code);
        };
        final var name = readString();
        final var count = readUnsigned();
        position = BinaryV3Format.align(position);
        return SceneParts.operation(type, name, readDoubles(count));
    }

    /**
     * Reads a skin.
     *
     * @return the skin.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if the skin is not valid.
     * @throws IllegalArgumentException if its values are wrong.
     */
    private SceneSkin readSkin() throws IOException, GeometryDataException {
        final var jointCount = readUnsigned();
        final var skeletonRoot = readInt();
        final var name = readString();
        checkCount(jointCount, Integer.BYTES + (long) MATRIX_VALUES * Double.BYTES);
        final var joints = new int[checkLength(jointCount)];
        for (var i = 0; i < joints.length; i++) {
            joints[i] = readInt();
        }
        position = BinaryV3Format.align(position);
        final var matrices = readDoubles(jointCount * MATRIX_VALUES);
        return new SceneSkin(name, joints, matrices, skeletonRoot);
    }

    /**
     * Reads a channel of an animation.
     *
     * @return the channel.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the channel is not valid.
     */
    private AnimationChannel readChannel() throws IOException, GeometryDataException {
        final var propertyCode = readInt();
        final var index = readInt();
        final var operation = readInt();
        final var firstComponent = readInt();
        final var componentCount = readInt();
        final var interpolation = interpolation(readInt());
        final var keyframeCount = readUnsigned();
        final var valueCount = readUnsigned();
        var controlTimeCount = 0L;
        if (interpolation == AnimationChannel.Interpolation.BEZIER) {
            controlTimeCount = readUnsigned();
            position = BinaryV3Format.align(position + Integer.BYTES);
        }
        if (keyframeCount == 0) {
            throw new GeometryDataException("An animation channel has no keyframes");
        }
        final var target = SceneParts.target(property(propertyCode), index, operation, firstComponent,
                componentCount);

        final var arrays = new double[SceneParts.arrayCount(interpolation)][];
        arrays[0] = readDoubles(keyframeCount);
        arrays[1] = readDoubles(valueCount);
        for (var i = START_CONTROL_TIMES; i < arrays.length; i++) {
            final long length;
            if (arrays.length == TANGENT_ARRAYS) {
                length = valueCount;
            } else if (i == START_CONTROL_TIMES || i == END_CONTROL_TIMES) {
                length = controlTimeCount;
            } else {
                // one value per segment and component
                length = (keyframeCount - 1) * (valueCount / keyframeCount);
            }
            arrays[i] = readDoubles(length);
        }
        return SceneParts.channel(target, interpolation, arrays);
    }

    /**
     * Checks that a number of elements can fit in the bytes that are left in the section.
     *
     * @param count       number of elements.
     * @param elementSize minimum size in bytes of each element.
     * @throws GeometryDataException if they cannot fit.
     */
    private void checkCount(final long count, final long elementSize) throws GeometryDataException {
        if (count > Math.max(sectionSize - position, 0) / elementSize) {
            throw new GeometryDataException("Count " + count + " exceeds the size of the section");
        }
    }

    /**
     * Makes some bytes of the section available at the start of the buffer, and moves past them.
     *
     * @param length number of bytes, which cannot exceed the size of the buffer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section or the file end before.
     */
    private void readFully(final int length) throws IOException, GeometryDataException {
        if (length > sectionSize - position) {
            throw new GeometryDataException("Unexpected end of section");
        }
        fileAccess.seek(sectionOffset + position);
        var read = 0;
        while (read < length) {
            final var n = fileAccess.read(buffer, read, length - read);
            if (n <= 0) {
                throw new GeometryDataException("Unexpected end of file");
            }
            read += n;
        }
        position += length;
    }

    /**
     * Reads a 32-bit integer.
     *
     * @return value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section ends before.
     */
    private int readInt() throws IOException, GeometryDataException {
        readFully(Integer.BYTES);
        return byteBuffer.getInt(0);
    }

    /**
     * Reads an unsigned 32-bit integer.
     *
     * @return value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section ends before.
     */
    private long readUnsigned() throws IOException, GeometryDataException {
        return readInt() & UNSIGNED_INT_MASK;
    }

    /**
     * Reads a 64-bit float.
     *
     * @return value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section ends before.
     */
    private double readDouble() throws IOException, GeometryDataException {
        readFully(Double.BYTES);
        return byteBuffer.getDouble(0);
    }

    /**
     * Reads an array of doubles.
     *
     * @param count number of values.
     * @return array.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array does not fit in the section.
     */
    private double[] readDoubles(final long count) throws IOException, GeometryDataException {
        checkCount(count, Double.BYTES);
        final var result = new double[checkLength(count)];
        final var step = buffer.length / Double.BYTES;
        var done = 0;
        while (done < result.length) {
            final var n = Math.min(result.length - done, step);
            readFully(n * Double.BYTES);
            doubleView.clear();
            doubleView.get(result, done, n);
            done += n;
        }
        return result;
    }

    /**
     * Reads a string and its padding.
     *
     * @return the string, which can be null.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string does not fit in the section.
     */
    private String readString() throws IOException, GeometryDataException {
        final var length = readInt();
        String result = null;
        if (length != BinaryV3Format.NULL_STRING_LENGTH) {
            final var size = length & UNSIGNED_INT_MASK;
            checkCount(size, 1);
            final var bytes = new byte[checkLength(size)];
            var done = 0;
            while (done < bytes.length) {
                final var n = Math.min(bytes.length - done, buffer.length);
                readFully(n);
                System.arraycopy(buffer, 0, bytes, done, n);
                done += n;
            }
            result = new String(bytes, StandardCharsets.UTF_8);
        }
        position = BinaryV3Format.align(position);
        return result;
    }

    /**
     * Checks that a number of elements can be held in an array.
     *
     * @param count number of elements.
     * @return the number of elements.
     * @throws GeometryDataException if there are too many.
     */
    private static int checkLength(final long count) throws GeometryDataException {
        if (count > ChunkArrays.MAX_ARRAY_LENGTH) {
            throw new GeometryDataException("Too many elements " + count);
        }
        return (int) count;
    }

    /**
     * Gets the animated property of a code.
     *
     * @param code code stored in the file.
     * @return the property.
     * @throws GeometryDataException if the code is not known.
     */
    private static AnimationChannel.Property property(final int code) throws GeometryDataException {
        return switch (code) {
            case BinaryV3Format.PROPERTY_CODE_TRANSLATION -> AnimationChannel.Property.TRANSLATION;
            case BinaryV3Format.PROPERTY_CODE_ROTATION -> AnimationChannel.Property.ROTATION;
            case BinaryV3Format.PROPERTY_CODE_SCALE -> AnimationChannel.Property.SCALE;
            case BinaryV3Format.PROPERTY_CODE_VISIBILITY -> AnimationChannel.Property.VISIBILITY;
            case BinaryV3Format.PROPERTY_CODE_BASE_COLOR -> AnimationChannel.Property.BASE_COLOR;
            case BinaryV3Format.PROPERTY_CODE_EMISSIVE_COLOR -> AnimationChannel.Property.EMISSIVE_COLOR;
            case BinaryV3Format.PROPERTY_CODE_AMBIENT_COLOR -> AnimationChannel.Property.AMBIENT_COLOR;
            case BinaryV3Format.PROPERTY_CODE_DIFFUSE_COLOR -> AnimationChannel.Property.DIFFUSE_COLOR;
            case BinaryV3Format.PROPERTY_CODE_SPECULAR_COLOR -> AnimationChannel.Property.SPECULAR_COLOR;
            case BinaryV3Format.PROPERTY_CODE_VERTICAL_FIELD_OF_VIEW ->
                    AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW;
            case BinaryV3Format.PROPERTY_CODE_ASPECT_RATIO -> AnimationChannel.Property.ASPECT_RATIO;
            case BinaryV3Format.PROPERTY_CODE_HALF_WIDTH -> AnimationChannel.Property.HALF_WIDTH;
            case BinaryV3Format.PROPERTY_CODE_HALF_HEIGHT -> AnimationChannel.Property.HALF_HEIGHT;
            case BinaryV3Format.PROPERTY_CODE_NEAR -> AnimationChannel.Property.NEAR;
            case BinaryV3Format.PROPERTY_CODE_FAR -> AnimationChannel.Property.FAR;
            case BinaryV3Format.PROPERTY_CODE_MORPH_WEIGHTS -> AnimationChannel.Property.MORPH_WEIGHTS;
            case BinaryV3Format.PROPERTY_CODE_OPERATION -> AnimationChannel.Property.OPERATION;
            case BinaryV3Format.PROPERTY_CODE_OPACITY -> AnimationChannel.Property.OPACITY;
            case BinaryV3Format.PROPERTY_CODE_HORIZONTAL_FIELD_OF_VIEW ->
                    AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW;
            default -> throw new GeometryDataException("Unsupported animated property " + code);
        };
    }

    /**
     * Gets the interpolation of a code.
     *
     * @param code code stored in the file.
     * @return the interpolation.
     * @throws GeometryDataException if the code is not known.
     */
    private static AnimationChannel.Interpolation interpolation(final int code) throws GeometryDataException {
        return switch (code) {
            case BinaryV3Format.INTERPOLATION_STEP -> AnimationChannel.Interpolation.STEP;
            case BinaryV3Format.INTERPOLATION_LINEAR -> AnimationChannel.Interpolation.LINEAR;
            case BinaryV3Format.INTERPOLATION_CUBICSPLINE -> AnimationChannel.Interpolation.CUBICSPLINE;
            case BinaryV3Format.INTERPOLATION_BEZIER -> AnimationChannel.Interpolation.BEZIER;
            case BinaryV3Format.INTERPOLATION_HERMITE -> AnimationChannel.Interpolation.HERMITE;
            default -> throw new GeometryDataException("Unsupported interpolation " + code);
        };
    }
}
