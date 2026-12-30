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

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.TransformOperation;

/**
 * Names, version and keys of the JSON v2 document, shared by the writer and the reader of the format.
 */
final class JsonV2Format {

    /**
     * Value of the {@code format} key.
     */
    static final String FORMAT_NAME = "irurueta-geometry-io";

    /**
     * Value of the {@code version} key.
     */
    static final int VERSION = 2;

    /**
     * Component type tag of unsigned byte values, as in binary v3.
     */
    static final int COMPONENT_TYPE_UNSIGNED_BYTE = 5121;

    /**
     * Component type tag of unsigned short values, as in binary v3.
     */
    static final int COMPONENT_TYPE_UNSIGNED_SHORT = 5123;

    /**
     * Component type tag of unsigned int values, as in binary v3.
     */
    static final int COMPONENT_TYPE_UNSIGNED_INT = 5125;

    /**
     * Component type tag of float values, as in binary v3.
     */
    static final int COMPONENT_TYPE_FLOAT = 5126;

    /**
     * Key of the name of the format.
     */
    static final String KEY_FORMAT = "format";

    /**
     * Key of the version of the format.
     */
    static final String KEY_VERSION = "version";

    /**
     * Key of the array of textures.
     */
    static final String KEY_TEXTURES = "textures";

    /**
     * Key of the array of chunks.
     */
    static final String KEY_CHUNKS = "chunks";

    /**
     * Key of the array of materials.
     */
    static final String KEY_MATERIALS = "materials";

    /**
     * Key of the number of chunks.
     */
    static final String KEY_CHUNK_COUNT = "chunkCount";

    /**
     * Key of the number of materials.
     */
    static final String KEY_MATERIAL_COUNT = "materialCount";

    /**
     * Key of the number of textures.
     */
    static final String KEY_TEXTURE_COUNT = "textureCount";

    /**
     * Key of the minimum corner of a bounding box.
     */
    static final String KEY_MIN_CORNER = "minCorner";

    /**
     * Key of the maximum corner of a bounding box.
     */
    static final String KEY_MAX_CORNER = "maxCorner";

    /**
     * Key of the byte position of the quote that opens the key of the materials.
     */
    static final String KEY_FOOTER_OFFSET = "footerOffset";

    /**
     * Key of the id of a texture or a material.
     */
    static final String KEY_ID = "id";

    /**
     * Key of the width of a texture.
     */
    static final String KEY_WIDTH = "width";

    /**
     * Key of the height of a texture.
     */
    static final String KEY_HEIGHT = "height";

    /**
     * Key of the remote URL of a texture.
     */
    static final String KEY_REMOTE_URL = "remoteUrl";

    /**
     * Key of the remote id of a texture.
     */
    static final String KEY_REMOTE_ID = "remoteId";

    /**
     * Key of the base64 image of a texture.
     */
    static final String KEY_DATA = "data";

    /**
     * Key of the primitive type of a chunk.
     */
    static final String KEY_PRIMITIVE_TYPE = "primitiveType";

    /**
     * Key of the name of a chunk or of an extra attribute.
     */
    static final String KEY_NAME = "name";

    /**
     * Key of the position of the material of a chunk in the materials array.
     */
    static final String KEY_MATERIAL_INDEX = "materialIndex";

    /**
     * Key of the number of vertices of a chunk.
     */
    static final String KEY_VERTEX_COUNT = "vertexCount";

    /**
     * Key of the number of indices of a chunk.
     */
    static final String KEY_INDEX_COUNT = "indexCount";

    /**
     * Key of the transform of a chunk (16 numbers, column-major).
     */
    static final String KEY_TRANSFORM = "transform";

    /**
     * Key of the component type of base64 indices.
     */
    static final String KEY_INDEX_COMPONENT_TYPE = "indexComponentType";

    /**
     * Key of the indices of a chunk.
     */
    static final String KEY_INDICES = "indices";

    /**
     * Key of the coordinates of the vertices of a chunk.
     */
    static final String KEY_POSITIONS = "positions";

    /**
     * Key of the normals of a chunk.
     */
    static final String KEY_NORMALS = "normals";

    /**
     * Key of the texture coordinates of a chunk.
     */
    static final String KEY_TEXTURE_COORDS = "textureCoords";

    /**
     * Key of the number of components of the colours of a chunk.
     */
    static final String KEY_COLOR_COMPONENTS = "colorComponents";

    /**
     * Key of the colours of a chunk, as bytes.
     */
    static final String KEY_COLORS = "colors";

    /**
     * Key of the second texture coordinates of a chunk.
     */
    static final String KEY_TEXTURE_COORDS_2 = "textureCoords2";

    /**
     * Key of the colours of a chunk, as floats.
     */
    static final String KEY_FLOAT_COLORS = "floatColors";

    /**
     * Key of the extra vertex attributes of a chunk.
     */
    static final String KEY_ATTRIBUTES = "attributes";

    /**
     * Key of the component type of an extra attribute.
     */
    static final String KEY_COMPONENT_TYPE = "componentType";

    /**
     * Key of the number of components of an extra attribute.
     */
    static final String KEY_COMPONENTS = "components";

    /**
     * Key of the values of an extra attribute.
     */
    static final String KEY_VALUES = "values";

    /**
     * Key of the ambient colour of a material.
     */
    static final String KEY_AMBIENT_COLOR = "ambientColor";

    /**
     * Key of the diffuse colour of a material.
     */
    static final String KEY_DIFFUSE_COLOR = "diffuseColor";

    /**
     * Key of the specular colour of a material.
     */
    static final String KEY_SPECULAR_COLOR = "specularColor";

    /**
     * Key of the specular coefficient of a material.
     */
    static final String KEY_SPECULAR_COEFFICIENT = "specularCoefficient";

    /**
     * Key of the transparency of a material.
     */
    static final String KEY_TRANSPARENCY = "transparency";

    /**
     * Key of the illumination model of a material.
     */
    static final String KEY_ILLUMINATION = "illumination";

    /**
     * Key of the PBR base colour of a material.
     */
    static final String KEY_BASE_COLOR = "baseColor";

    /**
     * Key of the PBR metallic factor of a material.
     */
    static final String KEY_METALLIC = "metallic";

    /**
     * Key of the PBR roughness factor of a material.
     */
    static final String KEY_ROUGHNESS = "roughness";

    /**
     * Key of the emissive colour of a material.
     */
    static final String KEY_EMISSIVE_COLOR = "emissiveColor";

    /**
     * Key of the alpha mode of a material.
     */
    static final String KEY_ALPHA_MODE = "alphaMode";

    /**
     * Key of the alpha cutoff of a material.
     */
    static final String KEY_ALPHA_CUTOFF = "alphaCutoff";

    /**
     * Key of the double sided flag of a material.
     */
    static final String KEY_DOUBLE_SIDED = "doubleSided";

    /**
     * Key of the texture references of a material.
     */
    static final String KEY_MATERIAL_TEXTURES = KEY_TEXTURES;

    /**
     * Key of the scale of a texture reference.
     */
    static final String KEY_SCALE = "scale";

    /**
     * Key of the offset of a texture reference.
     */
    static final String KEY_OFFSET = "offset";

    /**
     * Key of the wrap modes of a texture reference.
     */
    static final String KEY_WRAP = "wrap";

    /**
     * Key of the texture coordinates set of a texture reference.
     */
    static final String KEY_TEXTURE_COORDINATES_SET = "textureCoordinatesSet";

    /**
     * Key of the ambient texture reference of a material.
     */
    static final String MAP_AMBIENT = "ambient";

    /**
     * Key of the diffuse texture reference of a material.
     */
    static final String MAP_DIFFUSE = "diffuse";

    /**
     * Key of the specular texture reference of a material.
     */
    static final String MAP_SPECULAR = "specular";

    /**
     * Key of the alpha texture reference of a material.
     */
    static final String MAP_ALPHA = "alpha";

    /**
     * Key of the bump texture reference of a material.
     */
    static final String MAP_BUMP = "bump";

    /**
     * Key of the baseColor texture reference of a material.
     */
    static final String MAP_BASE_COLOR = KEY_BASE_COLOR;

    /**
     * Key of the metallic texture reference of a material.
     */
    static final String MAP_METALLIC = KEY_METALLIC;

    /**
     * Key of the roughness texture reference of a material.
     */
    static final String MAP_ROUGHNESS = KEY_ROUGHNESS;

    /**
     * Key of the emissive texture reference of a material.
     */
    static final String MAP_EMISSIVE = "emissive";

    /**
     * Key of the normal texture reference of a material.
     */
    static final String MAP_NORMAL = "normal";

    /**
     * Key of the occlusion texture reference of a material.
     */
    static final String MAP_OCCLUSION = "occlusion";

    /**
     * Key of the scene.
     */
    static final String KEY_SCENE = "scene";

    /**
     * Key of the cameras of the scene.
     */
    static final String KEY_CAMERAS = "cameras";

    /**
     * Key of the nodes of the scene.
     */
    static final String KEY_NODES = "nodes";

    /**
     * Key of the skins of the scene.
     */
    static final String KEY_SKINS = "skins";

    /**
     * Key of the animations of the scene.
     */
    static final String KEY_ANIMATIONS = "animations";

    /**
     * Key of the type of a camera or of a transform operation.
     */
    static final String KEY_TYPE = "type";

    /**
     * Key of the vertical field of view of a camera.
     */
    static final String KEY_VERTICAL_FIELD_OF_VIEW = "verticalFieldOfView";

    /**
     * Key of the horizontal field of view of a camera.
     */
    static final String KEY_HORIZONTAL_FIELD_OF_VIEW = "horizontalFieldOfView";

    /**
     * Key of the aspect ratio of a camera.
     */
    static final String KEY_ASPECT_RATIO = "aspectRatio";

    /**
     * Key of the half width of an orthographic camera.
     */
    static final String KEY_HALF_WIDTH = "halfWidth";

    /**
     * Key of the half height of an orthographic camera.
     */
    static final String KEY_HALF_HEIGHT = "halfHeight";

    /**
     * Key of the near plane of a camera.
     */
    static final String KEY_NEAR = "near";

    /**
     * Key of the far plane of a camera.
     */
    static final String KEY_FAR = "far";

    /**
     * Key of the parent of a node.
     */
    static final String KEY_PARENT = "parent";

    /**
     * Key of the camera of a node.
     */
    static final String KEY_CAMERA = "camera";

    /**
     * Key of the visibility of a node.
     */
    static final String KEY_VISIBLE = "visible";

    /**
     * Key of the translation of a node.
     */
    static final String KEY_TRANSLATION = "translation";

    /**
     * Key of the rotation of a node.
     */
    static final String KEY_ROTATION = "rotation";

    /**
     * Key of the matrix of a node.
     */
    static final String KEY_MATRIX = "matrix";

    /**
     * Key of the transform operations of a node.
     */
    static final String KEY_OPERATIONS = "operations";

    /**
     * Key of the morph weights of a node.
     */
    static final String KEY_MORPH_WEIGHTS = "morphWeights";

    /**
     * Key of the joints of a skin.
     */
    static final String KEY_JOINTS = "joints";

    /**
     * Key of the inverse bind matrices of a skin.
     */
    static final String KEY_INVERSE_BIND_MATRICES = "inverseBindMatrices";

    /**
     * Key of the skeleton root of a skin.
     */
    static final String KEY_SKELETON_ROOT = "skeletonRoot";

    /**
     * Key of the duration of an animation.
     */
    static final String KEY_DURATION = "duration";

    /**
     * Key of the channels of an animation.
     */
    static final String KEY_CHANNELS = "channels";

    /**
     * Key of the property of a channel.
     */
    static final String KEY_PROPERTY = "property";

    /**
     * Key of the index of the target of a channel.
     */
    static final String KEY_INDEX = "index";

    /**
     * Key of the operation of the target of a channel.
     */
    static final String KEY_OPERATION = "operation";

    /**
     * Key of the first component of a channel.
     */
    static final String KEY_FIRST_COMPONENT = "firstComponent";

    /**
     * Key of the number of components of a channel.
     */
    static final String KEY_COMPONENT_COUNT = "componentCount";

    /**
     * Key of the interpolation of a channel.
     */
    static final String KEY_INTERPOLATION = "interpolation";

    /**
     * Key of the times of the keyframes.
     */
    static final String KEY_TIMES = "times";

    /**
     * Key of the in tangents of the keyframes.
     */
    static final String KEY_IN_TANGENTS = "inTangents";

    /**
     * Key of the out tangents of the keyframes.
     */
    static final String KEY_OUT_TANGENTS = "outTangents";

    /**
     * Key of the start control times of the segments.
     */
    static final String KEY_START_CONTROL_TIMES = "startControlTimes";

    /**
     * Key of the start control values of the segments.
     */
    static final String KEY_START_CONTROL_VALUES = "startControlValues";

    /**
     * Key of the end control times of the segments.
     */
    static final String KEY_END_CONTROL_TIMES = "endControlTimes";

    /**
     * Key of the end control values of the segments.
     */
    static final String KEY_END_CONTROL_VALUES = "endControlValues";

    /**
     * Key of the node of a chunk.
     */
    static final String KEY_NODE = "node";

    /**
     * Key of the skin of a chunk.
     */
    static final String KEY_SKIN = "skin";

    /**
     * Key of the number of influences of each vertex of a chunk.
     */
    static final String KEY_INFLUENCES_PER_VERTEX = "influencesPerVertex";

    /**
     * Key of the joint palette of a chunk.
     */
    static final String KEY_JOINT_PALETTE = "jointPalette";

    /**
     * Key of the joint indices of a chunk.
     */
    static final String KEY_JOINT_INDICES = "jointIndices";

    /**
     * Key of the joint weights of a chunk.
     */
    static final String KEY_JOINT_WEIGHTS = "jointWeights";

    /**
     * Key of the morph targets of a chunk.
     */
    static final String KEY_MORPH_TARGETS = "morphTargets";

    /**
     * Key of the default weight of a morph target.
     */
    static final String KEY_DEFAULT_WEIGHT = "defaultWeight";

    /**
     * Text of a translation, both as a type of operation and as a property.
     */
    private static final String TEXT_TRANSLATION = "TRANSLATION";

    /**
     * Text of a scale, both as a type of operation and as a property.
     */
    private static final String TEXT_SCALE = "SCALE";

    /**
     * Constructor.
     */
    private JsonV2Format() {
    }

    /**
     * Gets the text that represents a type of camera in the document.
     *
     * @param type value.
     * @return text of the value.
     */
    static String text(final SceneCamera.Type type) {
        return switch (type) {
            case PERSPECTIVE -> "PERSPECTIVE";
            case ORTHOGRAPHIC -> "ORTHOGRAPHIC";
        };
    }

    /**
     * Gets the text that represents a type of transform operation in the document.
     *
     * @param type value.
     * @return text of the value.
     */
    static String text(final TransformOperation.Type type) {
        return switch (type) {
            case TRANSLATION -> TEXT_TRANSLATION;
            case SCALE -> TEXT_SCALE;
            case AXIS_ROTATION -> "AXIS_ROTATION";
            case QUATERNION_ROTATION -> "QUATERNION_ROTATION";
            case MATRIX -> "MATRIX";
            case SKEW -> "SKEW";
            case LOOK_AT -> "LOOK_AT";
        };
    }

    /**
     * Gets the text that represents an animated property in the document.
     *
     * @param property value.
     * @return text of the value.
     */
    static String text(final AnimationChannel.Property property) {
        return switch (property) {
            case TRANSLATION -> TEXT_TRANSLATION;
            case ROTATION -> "ROTATION";
            case SCALE -> TEXT_SCALE;
            case VISIBILITY -> "VISIBILITY";
            case BASE_COLOR -> "BASE_COLOR";
            case EMISSIVE_COLOR -> "EMISSIVE_COLOR";
            case AMBIENT_COLOR -> "AMBIENT_COLOR";
            case DIFFUSE_COLOR -> "DIFFUSE_COLOR";
            case SPECULAR_COLOR -> "SPECULAR_COLOR";
            case VERTICAL_FIELD_OF_VIEW -> "VERTICAL_FIELD_OF_VIEW";
            case ASPECT_RATIO -> "ASPECT_RATIO";
            case HALF_WIDTH -> "HALF_WIDTH";
            case HALF_HEIGHT -> "HALF_HEIGHT";
            case NEAR -> "NEAR";
            case FAR -> "FAR";
            case MORPH_WEIGHTS -> "MORPH_WEIGHTS";
            case OPERATION -> "OPERATION";
            case OPACITY -> "OPACITY";
            case HORIZONTAL_FIELD_OF_VIEW -> "HORIZONTAL_FIELD_OF_VIEW";
        };
    }

    /**
     * Gets the text that represents an interpolation in the document.
     *
     * @param interpolation value.
     * @return text of the value.
     */
    static String text(final AnimationChannel.Interpolation interpolation) {
        return switch (interpolation) {
            case STEP -> "STEP";
            case LINEAR -> "LINEAR";
            case CUBICSPLINE -> "CUBICSPLINE";
            case HERMITE -> "HERMITE";
            case BEZIER -> "BEZIER";
        };
    }

    /**
     * Gets the keys of the arrays of the keyframes of a channel, in the order of
     * {@code SceneParts.channelArrays}.
     *
     * @param interpolation interpolation of the channel.
     * @return a new array with the keys.
     */
    static String[] arrayKeys(final AnimationChannel.Interpolation interpolation) {
        return switch (interpolation) {
            case STEP, LINEAR -> new String[]{KEY_TIMES, KEY_VALUES};
            case CUBICSPLINE, HERMITE -> new String[]{KEY_TIMES, KEY_VALUES, KEY_IN_TANGENTS, KEY_OUT_TANGENTS};
            case BEZIER -> new String[]{KEY_TIMES, KEY_VALUES, KEY_START_CONTROL_TIMES, KEY_START_CONTROL_VALUES,
                KEY_END_CONTROL_TIMES, KEY_END_CONTROL_VALUES};
        };
    }
}
