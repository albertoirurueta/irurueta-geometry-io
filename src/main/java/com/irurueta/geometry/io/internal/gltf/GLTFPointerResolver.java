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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.util.List;
import static com.irurueta.geometry.io.internal.gltf.GLTFFormat.*;

/**
 * Resolves the pointers of {@code KHR_animation_pointer} to the targets of the channels of the scene.
 * <p>
 * Pointers are JSON Pointers (RFC 6901) into the document. The supported ones are the translation, rotation, scale and
 * visibility of a node, the base colour and the emissive colour of a material, and the field of view or magnification
 * and the clipping planes of a camera. The values of a magnification that is negative in the file change their sign, as
 * the camera of the scene has its absolute value. Any other pointer is not an error: it resolves to nothing, so that its channel
 * is skipped.
 * <p>
 * Instances are not thread safe.
 */
final class GLTFPointerResolver {

    /**
     * Separator of the tokens of a JSON Pointer.
     */
    private static final char SEPARATOR = '/';

    /**
     * Factor of the values that are used as they are in the file.
     */
    private static final double NO_FACTOR = 1.0;

    /**
     * Factor of the values of a magnification that is negative in the file, whose camera has its absolute value.
     */
    private static final double NEGATED = -1.0;

    /**
     * Value that means that a token is not the index of an element.
     */
    private static final int NO_INDEX = -1;

    /**
     * Base of the digits of an index.
     */
    private static final int RADIX = 10;

    /**
     * Property of a node that holds its visibility.
     */
    private static final String NODE_VISIBILITY = KEY_EXTENSIONS + SEPARATOR + EXT_NODE_VISIBILITY + SEPARATOR
            + KEY_VISIBLE;

    /**
     * Property of a material that holds its base colour.
     */
    private static final String BASE_COLOR = KEY_PBR_METALLIC_ROUGHNESS + SEPARATOR + KEY_BASE_COLOR_FACTOR;

    /**
     * Start of the properties of a perspective camera.
     */
    private static final String PERSPECTIVE = KEY_PERSPECTIVE + SEPARATOR;

    /**
     * Start of the properties of an orthographic camera.
     */
    private static final String ORTHOGRAPHIC = KEY_ORTHOGRAPHIC + SEPARATOR;

    /**
     * Document that the pointers point into.
     */
    private final GLTFDocument document;

    /**
     * Scene and position of each node of the document in it.
     */
    private final GLTFScene.Hierarchy hierarchy;

    /**
     * Cameras of the document, or null until a pointer to a camera needs them.
     */
    private List<GLTFDocument.Camera> cameras;

    /**
     * Constructor.
     *
     * @param document  document that the pointers point into.
     * @param hierarchy scene of the document and position of each of its nodes in it.
     */
    GLTFPointerResolver(final GLTFDocument document, final GLTFScene.Hierarchy hierarchy) {
        this.document = document;
        this.hierarchy = hierarchy;
    }

    /**
     * Resolves a pointer. It moves the file access of the document the first time that a camera is needed.
     *
     * @param pointer pointer of a channel.
     * @return target in the scene, or null if the channel must be skipped: the property is not supported or is not
     * defined by the file, the index is not valid, or the node is not reached by the scene.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the cameras of the document are not valid.
     */
    Target resolve(final String pointer) throws IOException, GeometryDataException {
        // a pointer is made of an empty text, the collection, the index of the element and the property
        final var collectionEnd = pointer.indexOf(SEPARATOR, 1);
        final var indexEnd = collectionEnd < 0 ? -1 : pointer.indexOf(SEPARATOR, collectionEnd + 1);
        if (indexEnd < 0 || pointer.charAt(0) != SEPARATOR) {
            return null;
        }
        final var token = pointer.substring(collectionEnd + 1, indexEnd);
        final var property = pointer.substring(indexEnd + 1);
        return switch (pointer.substring(1, collectionEnd)) {
            case KEY_NODES -> resolveNode(token, property);
            case KEY_MATERIALS -> resolveMaterial(token, property);
            case KEY_CAMERAS -> resolveCamera(token, property);
            default -> null;
        };
    }

    /**
     * Resolves a property of a node.
     *
     * @param token    index of the node in the document.
     * @param property property of the node.
     * @return target, or null if the channel must be skipped.
     */
    private Target resolveNode(final String token, final String property) {
        // the positions in the scene are indexed by mesh when there are no nodes, so their length is not used
        final var index = indexOf(token, document.getNodes().size());
        if (index == NO_INDEX || hierarchy.sceneNodes()[index] < 0) {
            return null;
        }
        final var node = hierarchy.sceneNodes()[index];
        return switch (property) {
            case KEY_TRANSLATION -> new Target(AnimationChannel.Property.TRANSLATION, node, NO_FACTOR);
            case KEY_ROTATION -> new Target(AnimationChannel.Property.ROTATION, node, NO_FACTOR);
            case KEY_SCALE -> new Target(AnimationChannel.Property.SCALE, node, NO_FACTOR);
            default -> NODE_VISIBILITY.equals(property)
                    ? new Target(AnimationChannel.Property.VISIBILITY, node, NO_FACTOR) : null;
        };
    }

    /**
     * Resolves a property of a material.
     *
     * @param token    index of the material in the document.
     * @param property property of the material.
     * @return target, or null if the channel must be skipped.
     */
    private Target resolveMaterial(final String token, final String property) {
        final var index = indexOf(token, document.getMaterials().size());
        if (index == NO_INDEX) {
            return null;
        }
        final var material = document.getMaterials().get(index);
        if (KEY_EMISSIVE_FACTOR.equals(property)) {
            // the emissive colour of the material already has the strength
            return new Target(AnimationChannel.Property.EMISSIVE_COLOR, index, material.emissiveStrength());
        }
        // specular glossiness replaces the base colour
        return BASE_COLOR.equals(property) && material.specularGlossiness() == null
                ? new Target(AnimationChannel.Property.BASE_COLOR, index, NO_FACTOR) : null;
    }

    /**
     * Resolves a property of a camera.
     *
     * @param token    index of the camera in the document.
     * @param property property of the camera.
     * @return target, or null if the channel must be skipped.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the cameras of the document are not valid.
     */
    private Target resolveCamera(final String token, final String property)
            throws IOException, GeometryDataException {
        if (cameras == null) {
            cameras = document.readCameras();
        }
        final var index = indexOf(token, cameras.size());
        if (index == NO_INDEX) {
            return null;
        }
        final var camera = cameras.get(index);
        final var perspective = KEY_PERSPECTIVE.equals(camera.type());
        final var prefix = perspective ? PERSPECTIVE : ORTHOGRAPHIC;
        if (!property.startsWith(prefix)) {
            return null;
        }
        final var result = switch (property.substring(prefix.length())) {
            case KEY_YFOV -> perspective ? AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW : null;
            case KEY_ASPECT_RATIO -> perspective && !Double.isNaN(camera.aspectRatio())
                    ? AnimationChannel.Property.ASPECT_RATIO : null;
            case KEY_XMAG -> perspective ? null : AnimationChannel.Property.HALF_WIDTH;
            case KEY_YMAG -> perspective ? null : AnimationChannel.Property.HALF_HEIGHT;
            case KEY_ZNEAR -> AnimationChannel.Property.NEAR;
            // only a perspective camera can omit zfar
            case KEY_ZFAR -> Double.isNaN(camera.zfar()) ? null : AnimationChannel.Property.FAR;
            default -> null;
        };
        if (result == null) {
            return null;
        }
        // the camera of the scene has the absolute value of a negative magnification, so its keyframes change sign too
        final var negative = result == AnimationChannel.Property.HALF_WIDTH && camera.xmag() < 0.0
                || result == AnimationChannel.Property.HALF_HEIGHT && camera.ymag() < 0.0;
        return new Target(result, index, negative ? NEGATED : NO_FACTOR);
    }

    /**
     * Gets the index that a token of a JSON Pointer represents: ASCII digits without leading zeros.
     *
     * @param token token.
     * @param count number of elements.
     * @return index, or {@link #NO_INDEX} if the token is not an index or there is no element with it.
     */
    private static int indexOf(final String token, final int count) {
        final var length = token.length();
        if (length == 0 || (length > 1 && token.charAt(0) == '0')) {
            return NO_INDEX;
        }
        var result = 0L;
        for (var i = 0; i < length; i++) {
            final var c = token.charAt(i);
            if (c < '0' || c > '9') {
                return NO_INDEX;
            }
            result = result * RADIX + c - '0';
            // checked at each digit, so that a huge index does not overflow
            if (result >= count) {
                return NO_INDEX;
            }
        }
        return (int) result;
    }

    /**
     * Target of a channel in the scene.
     *
     * @param property animated property.
     * @param index    index of the node, material or camera in the scene.
     * @param factor   factor that multiplies the values and tangents of the file.
     */
    record Target(AnimationChannel.Property property, int index, double factor) {
    }
}
