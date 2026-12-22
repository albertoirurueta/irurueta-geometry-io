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
     * Constructor.
     */
    private JsonV2Format() {
    }
}
