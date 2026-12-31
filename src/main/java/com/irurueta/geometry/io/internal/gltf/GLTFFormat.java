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

import com.irurueta.geometry.io.GLTFReader;
import com.irurueta.geometry.io.internal.json.JsonHeadScanner;

/**
 * Constants of the glTF 2.0 and GLB formats shared by the writer and the reader: container layout, numeric tags of the
 * specification, JSON keys and extension names. It also detects glTF and GLB files from their leading bytes.
 */
public final class GLTFFormat {

    /**
     * Magic of a GLB header: the ASCII text {@code glTF} read as a little-endian integer.
     */
    public static final int GLB_MAGIC = 0x46546C67;

    /**
     * Version of the GLB container and of the glTF specification written and read.
     */
    public static final int GLB_VERSION = 2;

    /**
     * Size in bytes of the GLB header (magic, version and total length).
     */
    public static final int GLB_HEADER_SIZE = 12;

    /**
     * Size in bytes of the header of a GLB chunk (length and type).
     */
    public static final int GLB_CHUNK_HEADER_SIZE = 8;

    /**
     * Type of the JSON chunk of a GLB: the ASCII text {@code JSON} read as a little-endian integer.
     */
    public static final int GLB_CHUNK_TYPE_JSON = 0x4E4F534A;

    /**
     * Type of the binary chunk of a GLB: the ASCII text {@code BIN} followed by a zero byte, read as a
     * little-endian integer.
     */
    public static final int GLB_CHUNK_TYPE_BIN = 0x004E4942;

    /**
     * Alignment in bytes of the chunks of a GLB and of the data of the buffer views.
     */
    public static final int GLB_ALIGNMENT = 4;

    /**
     * Maximum length in bytes of a GLB file, because its lengths are unsigned 32-bit integers.
     */
    public static final long GLB_MAX_LENGTH = 0xFFFFFFFFL;

    /**
     * Byte used to pad the JSON chunk of a GLB, which is a space.
     */
    public static final byte JSON_PADDING = ' ';

    /**
     * Maximum size in bytes of a {@code .bin} file written in the separate mode, because viewers cannot read
     * larger buffers.
     */
    public static final long MAX_BUFFER_BYTES = 1_073_741_824L;

    /**
     * Value written in the generator of the asset.
     */
    public static final String GENERATOR = "irurueta-geometry-io";

    /**
     * Value written in the version of the asset.
     */
    public static final String GLTF_VERSION = "2.0";

    /**
     * Component type of unsigned bytes.
     */
    public static final int COMPONENT_TYPE_UNSIGNED_BYTE = 5121;

    /**
     * Component type of unsigned shorts.
     */
    public static final int COMPONENT_TYPE_UNSIGNED_SHORT = 5123;

    /**
     * Component type of unsigned integers.
     */
    public static final int COMPONENT_TYPE_UNSIGNED_INT = 5125;

    /**
     * Component type of floats.
     */
    public static final int COMPONENT_TYPE_FLOAT = 5126;

    /**
     * Primitive mode of points.
     */
    public static final int MODE_POINTS = 0;

    /**
     * Primitive mode of lines.
     */
    public static final int MODE_LINES = 1;

    /**
     * Primitive mode of line loops.
     */
    public static final int MODE_LINE_LOOP = 2;

    /**
     * Primitive mode of line strips.
     */
    public static final int MODE_LINE_STRIP = 3;

    /**
     * Primitive mode of triangles.
     */
    public static final int MODE_TRIANGLES = 4;

    /**
     * Primitive mode of triangle strips.
     */
    public static final int MODE_TRIANGLE_STRIP = 5;

    /**
     * Primitive mode of triangle fans.
     */
    public static final int MODE_TRIANGLE_FAN = 6;

    /**
     * Buffer view target of vertex attributes.
     */
    public static final int TARGET_ARRAY_BUFFER = 34962;

    /**
     * Buffer view target of indices.
     */
    public static final int TARGET_ELEMENT_ARRAY_BUFFER = 34963;

    /**
     * Accessor type of one component.
     */
    public static final String TYPE_SCALAR = "SCALAR";

    /**
     * Accessor type of two components.
     */
    public static final String TYPE_VEC2 = "VEC2";

    /**
     * Accessor type of three components.
     */
    public static final String TYPE_VEC3 = "VEC3";

    /**
     * Accessor type of four components.
     */
    public static final String TYPE_VEC4 = "VEC4";

    /**
     * Media type of PNG images.
     */
    public static final String MIME_PNG = "image/png";

    /**
     * Media type of JPEG images.
     */
    public static final String MIME_JPEG = "image/jpeg";

    /**
     * Media type of buffers.
     */
    public static final String MIME_BIN = "application/octet-stream";

    /**
     * Prefix of a data URI.
     */
    public static final String DATA_URI_PREFIX = "data:";

    /**
     * Name of the position attribute.
     */
    public static final String ATTRIBUTE_POSITION = "POSITION";

    /**
     * Name of the normal attribute.
     */
    public static final String ATTRIBUTE_NORMAL = "NORMAL";

    /**
     * Name of the first texture coordinates attribute.
     */
    public static final String ATTRIBUTE_TEXCOORD_0 = "TEXCOORD_0";

    /**
     * Name of the second texture coordinates attribute.
     */
    public static final String ATTRIBUTE_TEXCOORD_1 = "TEXCOORD_1";

    /**
     * Name of the colour attribute.
     */
    public static final String ATTRIBUTE_COLOR_0 = "COLOR_0";

    /**
     * Accessor type of a 4x4 matrix.
     */
    public static final String TYPE_MAT4 = "MAT4";

    /**
     * Prefix of the name of the attributes of the joints of a skin, which is followed by the number of the set.
     */
    public static final String ATTRIBUTE_JOINTS_PREFIX = "JOINTS_";

    /**
     * Prefix of the name of the attributes of the weights of the joints of a skin, which is followed by the number of
     * the set.
     */
    public static final String ATTRIBUTE_WEIGHTS_PREFIX = "WEIGHTS_";

    /**
     * Name of the animation pointer extension.
     */
    public static final String EXT_ANIMATION_POINTER = "KHR_animation_pointer";

    /**
     * Component type of signed bytes.
     */
    static final int COMPONENT_TYPE_BYTE = 5120;

    /**
     * Component type of signed shorts.
     */
    static final int COMPONENT_TYPE_SHORT = 5122;

    /**
     * Component type of signed integers (not allowed by glTF, kept to reject it).
     */
    static final int COMPONENT_TYPE_INT = 5124;

    /**
     * Sampler filter {@code NEAREST}.
     */
    static final int FILTER_NEAREST = 9728;

    /**
     * Sampler filter {@code LINEAR}.
     */
    static final int FILTER_LINEAR = 9729;

    /**
     * Sampler wrap mode {@code REPEAT}, the default one.
     */
    static final int WRAP_REPEAT = 10497;

    /**
     * Sampler wrap mode {@code CLAMP_TO_EDGE}.
     */
    static final int WRAP_CLAMP_TO_EDGE = 33071;

    /**
     * Sampler wrap mode {@code MIRRORED_REPEAT}.
     */
    static final int WRAP_MIRRORED_REPEAT = 33648;

    /**
     * Text that ends the prefix of a base64 data URI, before its data.
     */
    static final String DATA_URI_BASE64_SUFFIX = ";base64,";

    /**
     * Alpha mode of opaque materials.
     */
    static final String ALPHA_OPAQUE = "OPAQUE";

    /**
     * Alpha mode of masked materials.
     */
    static final String ALPHA_MASK = "MASK";

    /**
     * Alpha mode of blended materials.
     */
    static final String ALPHA_BLEND = "BLEND";

    /**
     * Name of the emissive strength extension.
     */
    static final String EXT_EMISSIVE_STRENGTH = "KHR_materials_emissive_strength";

    /**
     * Name of the texture transform extension.
     */
    static final String EXT_TEXTURE_TRANSFORM = "KHR_texture_transform";

    /**
     * Name of the unlit materials extension.
     */
    static final String EXT_MATERIALS_UNLIT = "KHR_materials_unlit";

    /**
     * Name of the specular extension.
     */
    static final String EXT_MATERIALS_SPECULAR = "KHR_materials_specular";

    /**
     * Name of the index of refraction extension.
     */
    static final String EXT_MATERIALS_IOR = "KHR_materials_ior";

    /**
     * Name of the transmission extension.
     */
    static final String EXT_MATERIALS_TRANSMISSION = "KHR_materials_transmission";

    /**
     * Name of the volume extension.
     */
    static final String EXT_MATERIALS_VOLUME = "KHR_materials_volume";

    /**
     * Name of the clear coat extension.
     */
    static final String EXT_MATERIALS_CLEARCOAT = "KHR_materials_clearcoat";

    /**
     * Name of the sheen extension.
     */
    static final String EXT_MATERIALS_SHEEN = "KHR_materials_sheen";

    /**
     * Name of the iridescence extension.
     */
    static final String EXT_MATERIALS_IRIDESCENCE = "KHR_materials_iridescence";

    /**
     * Name of the anisotropy extension.
     */
    static final String EXT_MATERIALS_ANISOTROPY = "KHR_materials_anisotropy";

    /**
     * Name of the dispersion extension.
     */
    static final String EXT_MATERIALS_DISPERSION = "KHR_materials_dispersion";

    /**
     * Name of the diffuse transmission extension.
     */
    static final String EXT_MATERIALS_DIFFUSE_TRANSMISSION = "KHR_materials_diffuse_transmission";

    /**
     * Name of the (archived) specular glossiness extension.
     */
    static final String EXT_MATERIALS_PBR_SPECULAR_GLOSSINESS = "KHR_materials_pbrSpecularGlossiness";

    /**
     * Name of the node visibility extension.
     */
    static final String EXT_NODE_VISIBILITY = "KHR_node_visibility";

    /**
     * JSON key {@code asset}.
     */
    static final String KEY_ASSET = "asset";

    /**
     * JSON key {@code version}.
     */
    static final String KEY_VERSION = "version";

    /**
     * JSON key {@code generator}.
     */
    static final String KEY_GENERATOR = "generator";

    /**
     * JSON key {@code scene}.
     */
    static final String KEY_SCENE = "scene";

    /**
     * JSON key {@code scenes}.
     */
    static final String KEY_SCENES = "scenes";

    /**
     * JSON key {@code nodes}.
     */
    static final String KEY_NODES = "nodes";

    /**
     * JSON key {@code meshes}.
     */
    static final String KEY_MESHES = "meshes";

    /**
     * JSON key {@code primitives}.
     */
    static final String KEY_PRIMITIVES = "primitives";

    /**
     * JSON key {@code attributes}.
     */
    static final String KEY_ATTRIBUTES = "attributes";

    /**
     * JSON key {@code indices}.
     */
    static final String KEY_INDICES = "indices";

    /**
     * JSON key {@code mode}.
     */
    static final String KEY_MODE = "mode";

    /**
     * JSON key {@code material}.
     */
    static final String KEY_MATERIAL = "material";

    /**
     * JSON key {@code materials}.
     */
    static final String KEY_MATERIALS = "materials";

    /**
     * JSON key {@code accessors}.
     */
    static final String KEY_ACCESSORS = "accessors";

    /**
     * JSON key {@code bufferViews}.
     */
    static final String KEY_BUFFER_VIEWS = "bufferViews";

    /**
     * JSON key {@code buffers}.
     */
    static final String KEY_BUFFERS = "buffers";

    /**
     * JSON key {@code buffer}.
     */
    static final String KEY_BUFFER = "buffer";

    /**
     * JSON key {@code byteOffset}.
     */
    static final String KEY_BYTE_OFFSET = "byteOffset";

    /**
     * JSON key {@code byteLength}.
     */
    static final String KEY_BYTE_LENGTH = "byteLength";

    /**
     * JSON key {@code byteStride}.
     */
    static final String KEY_BYTE_STRIDE = "byteStride";

    /**
     * JSON key {@code target}.
     */
    static final String KEY_TARGET = "target";

    /**
     * JSON key {@code componentType}.
     */
    static final String KEY_COMPONENT_TYPE = "componentType";

    /**
     * JSON key {@code count}.
     */
    static final String KEY_COUNT = "count";

    /**
     * JSON key {@code type}.
     */
    static final String KEY_TYPE = "type";

    /**
     * JSON key {@code min}.
     */
    static final String KEY_MIN = "min";

    /**
     * JSON key {@code max}.
     */
    static final String KEY_MAX = "max";

    /**
     * JSON key {@code normalized}.
     */
    static final String KEY_NORMALIZED = "normalized";

    /**
     * JSON key {@code uri}.
     */
    static final String KEY_URI = "uri";

    /**
     * JSON key {@code mimeType}.
     */
    static final String KEY_MIME_TYPE = "mimeType";

    /**
     * JSON key {@code images}.
     */
    static final String KEY_IMAGES = "images";

    /**
     * JSON key {@code samplers}.
     */
    static final String KEY_SAMPLERS = "samplers";

    /**
     * JSON key {@code textures}.
     */
    static final String KEY_TEXTURES = "textures";

    /**
     * JSON key {@code sampler}.
     */
    static final String KEY_SAMPLER = "sampler";

    /**
     * JSON key {@code source}.
     */
    static final String KEY_SOURCE = "source";

    /**
     * JSON key {@code magFilter}.
     */
    static final String KEY_MAG_FILTER = "magFilter";

    /**
     * JSON key {@code minFilter}.
     */
    static final String KEY_MIN_FILTER = "minFilter";

    /**
     * JSON key {@code wrapS}.
     */
    static final String KEY_WRAP_S = "wrapS";

    /**
     * JSON key {@code wrapT}.
     */
    static final String KEY_WRAP_T = "wrapT";

    /**
     * JSON key {@code name}.
     */
    static final String KEY_NAME = "name";

    /**
     * JSON key {@code mesh}.
     */
    static final String KEY_MESH = "mesh";

    /**
     * JSON key {@code children}.
     */
    static final String KEY_CHILDREN = "children";

    /**
     * JSON key {@code matrix}.
     */
    static final String KEY_MATRIX = "matrix";

    /**
     * JSON key {@code translation}.
     */
    static final String KEY_TRANSLATION = "translation";

    /**
     * JSON key {@code rotation}.
     */
    static final String KEY_ROTATION = "rotation";

    /**
     * JSON key {@code scale}.
     */
    static final String KEY_SCALE = "scale";

    /**
     * JSON key {@code extensions}.
     */
    static final String KEY_EXTENSIONS = "extensions";

    /**
     * JSON key {@code extensionsUsed}.
     */
    static final String KEY_EXTENSIONS_USED = "extensionsUsed";

    /**
     * JSON key {@code extensionsRequired}.
     */
    static final String KEY_EXTENSIONS_REQUIRED = "extensionsRequired";

    /**
     * JSON key {@code extras}.
     */
    static final String KEY_EXTRAS = "extras";

    /**
     * JSON key {@code targets}, the morph targets of a primitive.
     */
    static final String KEY_TARGETS = "targets";

    /**
     * JSON key {@code weights}, the weights of the morph targets of a mesh or a node, which is also their animation
     * path. The paths of translation, rotation and scale are {@link #KEY_TRANSLATION}, {@link #KEY_ROTATION} and
     * {@link #KEY_SCALE}.
     */
    static final String KEY_WEIGHTS = "weights";

    /**
     * JSON key {@code targetNames} of the {@code extras} of a mesh, the names of its morph targets.
     */
    static final String KEY_TARGET_NAMES = "targetNames";

    /**
     * JSON key {@code pbrMetallicRoughness}.
     */
    static final String KEY_PBR_METALLIC_ROUGHNESS = "pbrMetallicRoughness";

    /**
     * JSON key {@code baseColorFactor}.
     */
    static final String KEY_BASE_COLOR_FACTOR = "baseColorFactor";

    /**
     * JSON key {@code baseColorTexture}.
     */
    static final String KEY_BASE_COLOR_TEXTURE = "baseColorTexture";

    /**
     * JSON key {@code metallicFactor}.
     */
    static final String KEY_METALLIC_FACTOR = "metallicFactor";

    /**
     * JSON key {@code roughnessFactor}.
     */
    static final String KEY_ROUGHNESS_FACTOR = "roughnessFactor";

    /**
     * JSON key {@code metallicRoughnessTexture}.
     */
    static final String KEY_METALLIC_ROUGHNESS_TEXTURE = "metallicRoughnessTexture";

    /**
     * JSON key {@code normalTexture}.
     */
    static final String KEY_NORMAL_TEXTURE = "normalTexture";

    /**
     * JSON key {@code occlusionTexture}.
     */
    static final String KEY_OCCLUSION_TEXTURE = "occlusionTexture";

    /**
     * JSON key {@code emissiveTexture}.
     */
    static final String KEY_EMISSIVE_TEXTURE = "emissiveTexture";

    /**
     * JSON key {@code emissiveFactor}.
     */
    static final String KEY_EMISSIVE_FACTOR = "emissiveFactor";

    /**
     * JSON key {@code alphaMode}.
     */
    static final String KEY_ALPHA_MODE = "alphaMode";

    /**
     * JSON key {@code alphaCutoff}.
     */
    static final String KEY_ALPHA_CUTOFF = "alphaCutoff";

    /**
     * JSON key {@code doubleSided}.
     */
    static final String KEY_DOUBLE_SIDED = "doubleSided";

    /**
     * JSON key {@code index}.
     */
    static final String KEY_INDEX = "index";

    /**
     * JSON key {@code texCoord}.
     */
    static final String KEY_TEX_COORD = "texCoord";

    /**
     * JSON key {@code strength}.
     */
    static final String KEY_STRENGTH = "strength";

    /**
     * JSON key {@code emissiveStrength}.
     */
    static final String KEY_EMISSIVE_STRENGTH = "emissiveStrength";

    /**
     * JSON key {@code offset}.
     */
    static final String KEY_OFFSET = "offset";

    /**
     * JSON key {@code animations}.
     */
    static final String KEY_ANIMATIONS = "animations";

    /**
     * JSON key {@code channels}.
     */
    static final String KEY_CHANNELS = "channels";

    /**
     * JSON key {@code node}.
     */
    static final String KEY_NODE = "node";

    /**
     * JSON key {@code path}.
     */
    static final String KEY_PATH = "path";

    /**
     * JSON key {@code input}.
     */
    static final String KEY_INPUT = "input";

    /**
     * JSON key {@code output}.
     */
    static final String KEY_OUTPUT = "output";

    /**
     * JSON key {@code interpolation}.
     */
    static final String KEY_INTERPOLATION = "interpolation";

    /**
     * JSON key {@code cameras}.
     */
    static final String KEY_CAMERAS = "cameras";

    /**
     * JSON key {@code camera}.
     */
    static final String KEY_CAMERA = "camera";

    /**
     * JSON key {@code perspective}. It is also the type of a perspective camera.
     */
    static final String KEY_PERSPECTIVE = "perspective";

    /**
     * JSON key {@code orthographic}. It is also the type of an orthographic camera.
     */
    static final String KEY_ORTHOGRAPHIC = "orthographic";

    /**
     * JSON key {@code aspectRatio}.
     */
    static final String KEY_ASPECT_RATIO = "aspectRatio";

    /**
     * JSON key {@code yfov}.
     */
    static final String KEY_YFOV = "yfov";

    /**
     * JSON key {@code znear}.
     */
    static final String KEY_ZNEAR = "znear";

    /**
     * JSON key {@code zfar}.
     */
    static final String KEY_ZFAR = "zfar";

    /**
     * JSON key {@code xmag}.
     */
    static final String KEY_XMAG = "xmag";

    /**
     * JSON key {@code ymag}.
     */
    static final String KEY_YMAG = "ymag";

    /**
     * JSON key {@code visible}.
     */
    static final String KEY_VISIBLE = "visible";

    /**
     * JSON key {@code skins}.
     */
    static final String KEY_SKINS = "skins";

    /**
     * JSON key {@code skin}.
     */
    static final String KEY_SKIN = "skin";

    /**
     * JSON key {@code joints}.
     */
    static final String KEY_JOINTS = "joints";

    /**
     * JSON key {@code inverseBindMatrices}.
     */
    static final String KEY_INVERSE_BIND_MATRICES = "inverseBindMatrices";

    /**
     * JSON key {@code skeleton}.
     */
    static final String KEY_SKELETON = "skeleton";

    /**
     * Animation path of {@code KHR_animation_pointer}, which is also the JSON key of its pointer.
     */
    static final String PATH_POINTER = "pointer";

    /**
     * Step interpolation of an animation sampler.
     */
    static final String INTERPOLATION_STEP = "STEP";

    /**
     * Linear interpolation of an animation sampler, the default one.
     */
    static final String INTERPOLATION_LINEAR = "LINEAR";

    /**
     * Cubic spline interpolation of an animation sampler.
     */
    static final String INTERPOLATION_CUBICSPLINE = "CUBICSPLINE";

    /**
     * Number of bytes of the magic of a GLB.
     */
    private static final int MAGIC_SIZE = 4;

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Prevents instantiation.
     */
    private GLTFFormat() {
    }

    /**
     * Indicates whether the leading bytes of a file are the magic of a {@code .glb}.
     *
     * @param head   leading bytes of a file.
     * @param length number of valid bytes of {@code head}.
     * @return true if the bytes start with {@code glTF}.
     */
    public static boolean isGlbHead(final byte[] head, final int length) {
        if (length < MAGIC_SIZE) {
            return false;
        }
        final var magic = GLB_MAGIC;
        for (var i = 0; i < MAGIC_SIZE; i++) {
            if ((head[i] & BYTE_MASK) != ((magic >>> (Byte.SIZE * i)) & BYTE_MASK)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Indicates whether the leading bytes of a file are the start of the JSON of a glTF file: after white space and an
     * optional byte order mark there is an object with the member {@code asset}, which has a {@code version} that is a
     * string. See {@link GLTFReader#isValidFile()}.
     *
     * @param head   leading bytes of a file.
     * @param length number of valid bytes of {@code head}.
     * @return true if the bytes look like the start of a glTF file.
     */
    public static boolean isGltfHead(final byte[] head, final int length) {
        var pos = JsonHeadScanner.hasBom(head, length) ? JsonHeadScanner.BOM_LENGTH : 0;
        pos = JsonHeadScanner.skipWhiteSpace(head, pos, length);
        final var asset = JsonHeadScanner.findMember(head, pos, length, KEY_ASSET);
        if (asset < 0) {
            return false;
        }
        final var version = JsonHeadScanner.findMember(head, asset, length, KEY_VERSION);
        return version >= 0 && head[version] == '"';
    }
}
