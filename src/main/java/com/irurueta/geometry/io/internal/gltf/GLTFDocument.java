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

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.EndianType;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.Base64Sink;
import com.irurueta.geometry.io.internal.json.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static com.irurueta.geometry.io.internal.gltf.GLTFFormat.*;

/**
 * Parsed JSON of a glTF 2.0 file, either a {@code .gltf} (a JSON text) or a {@code .glb} (a binary container whose
 * first chunk is the JSON and whose optional second chunk is the binary buffer).
 * <p>
 * The document only holds the structure (buffers, buffer views, accessors, images, samplers, textures, materials,
 * meshes, nodes and scenes) as the immutable records declared here, which are read in any order of keys and ignoring
 * the keys that are unknown. Animations are not parsed when the file is opened, only when {@link #readAnimations()} is
 * called, so that a file with wrong animations can still be read as a static one. The same happens with cameras
 * ({@link #readCameras()}), with skins ({@link #readSkins()}), with the camera, the visibility, the skin and the morph
 * weights of the nodes ({@link #readNodeAttributes()}) and with the morph targets of the meshes
 * ({@link #readMeshMorphs()}). The binary data is never read nor
 * kept: the contents of the BIN chunk are given as a range of the file access ({@link #getBinaryChunkStart()},
 * {@link #getBinaryChunkLength()}), external files are only named, and the position of a {@code data:} URI is kept
 * ({@link Buffer#dataUriPosition()},
 * {@link Image#dataUriPosition()}) so that it can be decoded later, by blocks, with
 * {@link #dataUriParser(long)}. The memory held is proportional to the size of the JSON structure, not to the one of
 * the data.
 * <p>
 * Optional values hold the default of the specification when it has one (for instance a metallic factor of 1). Values
 * without a default are {@code -1} (an index that is absent), {@code null} (an object, a string or an array that is
 * absent) or {@code 0} (a byte stride or a GL constant that is absent), and the record explains which one.
 * <p>
 * The structure is validated when it is opened: version 1 or a {@code minVersion} over 2.0, a required extension that
 * is not supported (the compressions {@code KHR_draco_mesh_compression}, {@code EXT_meshopt_compression} and
 * {@code KHR_meshopt_compression} say so), compressed data without an uncompressed fallback (for meshopt, an accessor
 * that refers to a fallback buffer that has no data, while a fallback buffer with data is read as any other one),
 * missing required values and every index that is out of range are errors reported as {@link GeometryDataException}.
 * {@code KHR_mesh_quantization}, {@code KHR_node_visibility}, {@code KHR_animation_pointer} and the
 * {@code KHR_materials_*} extensions are supported (the latter ones are optional and the ones that are not modelled are
 * ignored).
 * <p>
 * A local parser of glTF is needed because no library of this project reads it and no new runtime dependency is
 * allowed. The file access is not closed by the document, and instances are not thread safe.
 */
public final class GLTFDocument {

    /**
     * Nesting of the object that contains the members of an element of a top level array (the root object, the
     * array and the element), used to resume parsing at the position of a data URI.
     */
    private static final int ELEMENT_DEPTH = 3;

    /**
     * Nesting of the object that contains a member of the root object, used to resume parsing at the position of the
     * animations, the cameras, the skins, the nodes or the meshes.
     */
    private static final int ROOT_MEMBER_DEPTH = 1;

    /**
     * Number of bytes of padding that can follow the JSON of a GLB (zeros are accepted besides white space).
     */
    private static final int MAX_JSON_PADDING = GLB_ALIGNMENT - 1;

    /**
     * Number of bytes of the magic of a GLB.
     */
    private static final int MAGIC_SIZE = 4;

    /**
     * Number of components of a vector of 2 elements.
     */
    private static final int VEC2 = 2;

    /**
     * Number of components of a vector of 3 elements.
     */
    private static final int VEC3 = 3;

    /**
     * Number of components of a vector of 4 elements.
     */
    private static final int VEC4 = 4;

    /**
     * Number of components of a matrix of 4x4 elements.
     */
    private static final int MAT4 = 16;

    /**
     * Default alpha cutoff.
     */
    private static final float DEFAULT_ALPHA_CUTOFF = 0.5f;

    /**
     * Highest major version of glTF that is supported.
     */
    private static final int SUPPORTED_MAJOR = 2;

    /**
     * Highest minor version of glTF that is supported.
     */
    private static final int SUPPORTED_MINOR = 0;

    /**
     * Name of the mesh quantization extension.
     */
    private static final String EXT_MESH_QUANTIZATION = "KHR_mesh_quantization";

    /**
     * Name of the Draco compression extension.
     */
    private static final String EXT_DRACO = "KHR_draco_mesh_compression";

    /**
     * Name of the multi-vendor meshopt compression extension.
     */
    private static final String EXT_MESHOPT = "EXT_meshopt_compression";

    /**
     * Name of the Khronos meshopt compression extension.
     */
    private static final String KHR_MESHOPT = "KHR_meshopt_compression";

    /**
     * End of the message of something that is not supported.
     */
    private static final String NOT_SUPPORTED = " is not supported";

    /**
     * Key of the fallback flag of the meshopt extension of a buffer.
     */
    private static final String KEY_FALLBACK = "fallback";

    /**
     * Key of the minimum version of the asset.
     */
    private static final String KEY_MIN_VERSION = "minVersion";

    /**
     * Key of the buffer view of an accessor, an image or a part of a sparse accessor.
     */
    private static final String KEY_BUFFER_VIEW = "bufferView";

    /**
     * Key of the indices of a sparse accessor.
     */
    private static final String KEY_SPARSE = "sparse";

    /**
     * Key of the values of a sparse accessor.
     */
    private static final String KEY_VALUES = "values";

    /**
     * Key of the diffuse factor of the specular glossiness extension.
     */
    private static final String KEY_DIFFUSE_FACTOR = "diffuseFactor";

    /**
     * Key of the diffuse texture of the specular glossiness extension.
     */
    private static final String KEY_DIFFUSE_TEXTURE = "diffuseTexture";

    /**
     * Key of the specular factor of the specular glossiness extension.
     */
    private static final String KEY_SPECULAR_FACTOR = "specularFactor";

    /**
     * Key of the glossiness factor of the specular glossiness extension.
     */
    private static final String KEY_GLOSSINESS_FACTOR = "glossinessFactor";

    /**
     * Key of the specular glossiness texture of the specular glossiness extension.
     */
    private static final String KEY_SPECULAR_GLOSSINESS_TEXTURE = "specularGlossinessTexture";

    /**
     * Extensions that can be required by a file.
     */
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(EXT_MESH_QUANTIZATION, EXT_EMISSIVE_STRENGTH,
            EXT_TEXTURE_TRANSFORM, EXT_MATERIALS_UNLIT, EXT_MATERIALS_SPECULAR, EXT_MATERIALS_IOR,
            EXT_MATERIALS_TRANSMISSION, EXT_MATERIALS_VOLUME, EXT_MATERIALS_CLEARCOAT, EXT_MATERIALS_SHEEN,
            EXT_MATERIALS_IRIDESCENCE, EXT_MATERIALS_ANISOTROPY, EXT_MATERIALS_DISPERSION,
            EXT_MATERIALS_DIFFUSE_TRANSMISSION, EXT_MATERIALS_PBR_SPECULAR_GLOSSINESS, EXT_NODE_VISIBILITY,
            EXT_ANIMATION_POINTER);

    /**
     * Interpolations that an animation sampler can have.
     */
    private static final Set<String> INTERPOLATIONS = Set.of(INTERPOLATION_STEP, INTERPOLATION_LINEAR,
            INTERPOLATION_CUBICSPLINE);

    /**
     * File access to the file.
     */
    private final AbstractFileAccess fileAccess;

    /**
     * Position of the first byte of the JSON.
     */
    private long jsonStart;

    /**
     * Position after the last byte of the JSON, without padding.
     */
    private long jsonEnd;

    /**
     * Position of the first byte of the BIN chunk, or -1.
     */
    private long binaryChunkStart = -1;

    /**
     * Length of the BIN chunk, or -1.
     */
    private long binaryChunkLength = -1;

    /**
     * Indicates whether the file is a GLB.
     */
    private boolean glb;

    /**
     * Index of the default scene, or -1.
     */
    private int defaultScene = -1;

    /**
     * Buffers.
     */
    private final List<Buffer> buffers = new ArrayList<>();

    /**
     * Buffer views.
     */
    private final List<BufferView> bufferViews = new ArrayList<>();

    /**
     * Accessors.
     */
    private final List<Accessor> accessors = new ArrayList<>();

    /**
     * Images.
     */
    private final List<Image> images = new ArrayList<>();

    /**
     * Samplers.
     */
    private final List<Sampler> samplers = new ArrayList<>();

    /**
     * Textures.
     */
    private final List<Texture> textures = new ArrayList<>();

    /**
     * Materials.
     */
    private final List<Material> materials = new ArrayList<>();

    /**
     * Meshes.
     */
    private final List<Mesh> meshes = new ArrayList<>();

    /**
     * Nodes.
     */
    private final List<Node> nodes = new ArrayList<>();

    /**
     * Scenes.
     */
    private final List<Scene> scenes = new ArrayList<>();

    /**
     * Position of the value of the animations, or -1 if there are none.
     */
    private long animationsPosition = -1;

    /**
     * Position of the value of the cameras, or -1 if there are none.
     */
    private long camerasPosition = -1;

    /**
     * Position of the value of the skins, or -1 if there are none.
     */
    private long skinsPosition = -1;

    /**
     * Position of the value of the nodes, or -1 if there are none.
     */
    private long nodesPosition = -1;

    /**
     * Position of the value of the meshes, or -1 if there are none.
     */
    private long meshesPosition = -1;

    /**
     * Version of the asset, or null if it is absent.
     */
    private String version;

    /**
     * Minimum version of the asset, or null if it is absent.
     */
    private String minVersion;

    /**
     * Extensions that are required.
     */
    private final List<String> extensionsRequired = new ArrayList<>();

    /**
     * Name of the meshopt compression extension that marks a buffer of the file as fallback, or null if no buffer is
     * one.
     */
    private String meshoptExtension;

    /**
     * Constructor.
     *
     * @param fileAccess file access to the file.
     */
    private GLTFDocument(final AbstractFileAccess fileAccess) {
        this.fileAccess = fileAccess;
    }

    /**
     * Opens a glTF or GLB file. A file that starts with the GLB magic is read as a GLB and any other is read as the
     * JSON text of a {@code .gltf}.
     * <p>
     * In a GLB the header, the version (2), the total length (not over the length of the file), the lengths of the
     * chunks and the type of the first chunk (JSON) are checked, the first BIN chunk is located, unknown chunks are
     * skipped, and zeros after the JSON are accepted as padding.
     *
     * @param fileAccess file access to the file, which is moved by this method and is not closed by it.
     *               It must stay open while the document is used.
     * @param length length in bytes of the file.
     * @return document.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if the container or the JSON are malformed or truncated, the version is not
     *                                  supported, a required extension is not supported, or the structure is not
     *                                  valid (see the description of this class).
     * @throws IllegalArgumentException if the file access is null or the length is negative.
     */
    public static GLTFDocument open(final AbstractFileAccess fileAccess, final long length)
            throws IOException, GeometryDataException {
        if (fileAccess == null || length < 0) {
            throw new IllegalArgumentException();
        }
        final var document = new GLTFDocument(fileAccess);
        fileAccess.seek(0);
        if (length >= MAGIC_SIZE && fileAccess.readInt(EndianType.LITTLE_ENDIAN_TYPE) == GLB_MAGIC) {
            document.locateGlbChunks(length);
        } else {
            document.jsonStart = 0;
            document.jsonEnd = length;
        }
        document.parse();
        document.validate();
        return document;
    }

    /**
     * Gets the index of the default scene.
     *
     * @return index, or -1 if the file does not name one.
     */
    public int getDefaultScene() {
        return defaultScene;
    }

    /**
     * Gets the images.
     *
     * @return unmodifiable list.
     */
    public List<Image> getImages() {
        return Collections.unmodifiableList(images);
    }

    /**
     * Gets the samplers.
     *
     * @return unmodifiable list.
     */
    public List<Sampler> getSamplers() {
        return Collections.unmodifiableList(samplers);
    }

    /**
     * Gets the textures.
     *
     * @return unmodifiable list.
     */
    public List<Texture> getTextures() {
        return Collections.unmodifiableList(textures);
    }

    /**
     * Gets the materials.
     *
     * @return unmodifiable list.
     */
    public List<Material> getMaterials() {
        return Collections.unmodifiableList(materials);
    }

    /**
     * Gets the meshes.
     *
     * @return unmodifiable list.
     */
    public List<Mesh> getMeshes() {
        return Collections.unmodifiableList(meshes);
    }

    /**
     * Gets the nodes.
     *
     * @return unmodifiable list.
     */
    public List<Node> getNodes() {
        return Collections.unmodifiableList(nodes);
    }

    /**
     * Gets the scenes.
     *
     * @return unmodifiable list.
     */
    public List<Scene> getScenes() {
        return Collections.unmodifiableList(scenes);
    }

    /**
     * Parses the animations of the file, which are not parsed when it is opened. It moves the file access, and every
     * call parses them again.
     * <p>
     * The indices of inputs, outputs, samplers and nodes are checked, as well as the presence of the target of each
     * channel and of its path, and the name of the interpolation. Paths and the contents of the accessors are not
     * checked.
     *
     * @return animations in the order of the file, or an empty list if there are none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the animations are not valid.
     */
    public List<Animation> readAnimations() throws IOException, GeometryDataException {
        final var animations = new ArrayList<Animation>();
        if (animationsPosition >= 0) {
            final var parser = new JsonParser(fileAccess, jsonStart, jsonEnd);
            parser.seek(animationsPosition, ROOT_MEMBER_DEPTH);
            parseArray(parser, animations, this::parseAnimation);
        }
        return Collections.unmodifiableList(animations);
    }

    /**
     * Parses the cameras of the file, which are not parsed when it is opened. It moves the file access, and every call
     * parses them again.
     * <p>
     * The type of each camera and the presence of the object of its type are checked. The object of the other type is
     * ignored, and the values are not checked.
     *
     * @return cameras in the order of the file, or an empty list if there are none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the cameras are not valid.
     */
    public List<Camera> readCameras() throws IOException, GeometryDataException {
        final var entries = new ArrayList<CameraEntry>();
        if (camerasPosition >= 0) {
            final var parser = new JsonParser(fileAccess, jsonStart, jsonEnd);
            parser.seek(camerasPosition, ROOT_MEMBER_DEPTH);
            parseArray(parser, entries, (p, i) -> parseCameraEntry(p));
        }
        // the type can follow the objects, so the one of the type is parsed once the whole camera has been read
        final var cameras = new ArrayList<Camera>(entries.size());
        for (final var entry : entries) {
            cameras.add(parseCamera(entry, at(KEY_CAMERAS, cameras.size())));
        }
        return Collections.unmodifiableList(cameras);
    }

    /**
     * Parses the skins of the file, which are not parsed when it is opened. It moves the file access, and every call
     * parses them again.
     * <p>
     * Each skin must have at least one joint, and its joints, its skeleton and the accessor of its inverse bind
     * matrices are checked to be in range. The contents of the accessor are not checked.
     *
     * @return skins in the order of the file, or an empty list if there are none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the skins are not valid.
     */
    public List<Skin> readSkins() throws IOException, GeometryDataException {
        final var skins = new ArrayList<Skin>();
        if (skinsPosition >= 0) {
            final var parser = new JsonParser(fileAccess, jsonStart, jsonEnd);
            parser.seek(skinsPosition, ROOT_MEMBER_DEPTH);
            parseArray(parser, skins, this::parseSkin);
        }
        return Collections.unmodifiableList(skins);
    }

    /**
     * Parses the camera, the visibility, the skin and the morph weights of each node, which are not parsed when the
     * file is opened. It
     * moves the file access, and every call parses them again.
     *
     * @return attributes of each node in the order of the file, or an empty list if there are no nodes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the attributes are not valid, a camera or a skin is out of range or the nodes
     *                               are repeated.
     */
    public List<NodeAttributes> readNodeAttributes() throws IOException, GeometryDataException {
        final var attributes = new ArrayList<NodeAttributes>();
        if (nodesPosition >= 0) {
            final var cameraCount = countElements(camerasPosition);
            final var skinCount = countElements(skinsPosition);
            final var parser = new JsonParser(fileAccess, jsonStart, jsonEnd);
            parser.seek(nodesPosition, ROOT_MEMBER_DEPTH);
            parseArray(parser, attributes, (p, i) -> parseNodeAttributes(p, i, cameraCount, skinCount));
        }
        if (attributes.size() != nodes.size()) {
            throw new GeometryDataException("The nodes are repeated");
        }
        return Collections.unmodifiableList(attributes);
    }

    /**
     * Parses the morph targets of the meshes, their default weights and their names, which are not parsed when the file
     * is opened. It moves the file access, and every call parses them again.
     * <p>
     * The indices of the accessors of the targets are checked. The names are the {@code targetNames} of the
     * {@code extras} of a mesh, which are free data: they are ignored, never rejected, if they are not an array of
     * strings. Neither the number of targets of each primitive nor the number of weights or names is checked.
     *
     * @return morph data of each mesh in the order of the file, or an empty list if there are no meshes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the morph data is not valid, an accessor is out of range or the meshes are
     *                               repeated.
     */
    public List<MeshMorphs> readMeshMorphs() throws IOException, GeometryDataException {
        final var morphs = new ArrayList<MeshMorphs>();
        if (meshesPosition >= 0) {
            final var parser = new JsonParser(fileAccess, jsonStart, jsonEnd);
            parser.seek(meshesPosition, ROOT_MEMBER_DEPTH);
            parseArray(parser, morphs, this::parseMeshMorphs);
        }
        if (morphs.size() != meshes.size()) {
            throw new GeometryDataException("The meshes are repeated");
        }
        return Collections.unmodifiableList(morphs);
    }

    /**
     * Gets the file access to the file.
     *
     * @return file access, which is not closed by the document.
     */
    AbstractFileAccess getFileAccess() {
        return fileAccess;
    }

    /**
     * Indicates whether the file is a GLB.
     *
     * @return true for a GLB, false for a {@code .gltf}.
     */
    boolean isGlb() {
        return glb;
    }

    /**
     * Gets the position of the first byte of the BIN chunk of a GLB. The buffer without {@code uri} (the first one)
     * is stored there.
     *
     * @return position, or -1 if the file has no BIN chunk.
     */
    long getBinaryChunkStart() {
        return binaryChunkStart;
    }

    /**
     * Gets the length in bytes of the BIN chunk of a GLB, which can be larger than the length of the buffer because
     * of padding.
     *
     * @return length, or -1 if the file has no BIN chunk.
     */
    long getBinaryChunkLength() {
        return binaryChunkLength;
    }

    /**
     * Creates a parser positioned at the {@code data:} URI of a buffer or an image, to decode it by blocks with
     * {@link JsonParser#nextDataUri(Base64Sink)}.
     *
     * @param position position given by {@link Buffer#dataUriPosition()} or {@link Image#dataUriPosition()}.
     * @return parser whose next token is the string.
     * @throws IllegalArgumentException if the position is not in the JSON.
     */
    JsonParser dataUriParser(final long position) {
        final var parser = new JsonParser(fileAccess, jsonStart, jsonEnd);
        parser.seek(position, ELEMENT_DEPTH);
        return parser;
    }

    /**
     * Gets the buffers.
     *
     * @return unmodifiable list.
     */
    List<Buffer> getBuffers() {
        return Collections.unmodifiableList(buffers);
    }

    /**
     * Gets the buffer views.
     *
     * @return unmodifiable list.
     */
    List<BufferView> getBufferViews() {
        return Collections.unmodifiableList(bufferViews);
    }

    /**
     * Gets the accessors.
     *
     * @return unmodifiable list.
     */
    List<Accessor> getAccessors() {
        return Collections.unmodifiableList(accessors);
    }

    /**
     * Locates the chunks of a GLB. The magic has already been read.
     *
     * @param length length in bytes of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the container is malformed or truncated.
     */
    private void locateGlbChunks(final long length) throws IOException, GeometryDataException {
        glb = true;
        if (length < GLB_HEADER_SIZE) {
            throw new GeometryDataException("GLB header is truncated");
        }
        final var containerVersion = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
        if (containerVersion != GLB_VERSION) {
            throw new GeometryDataException("Unsupported GLB container version " + containerVersion);
        }
        final var total = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
        if (total > length) {
            throw new GeometryDataException("GLB is truncated: it declares " + total + " bytes but has " + length);
        }
        if (total < GLB_HEADER_SIZE + GLB_CHUNK_HEADER_SIZE) {
            throw new GeometryDataException("GLB declares an invalid length of " + total + " bytes");
        }
        var position = (long) GLB_HEADER_SIZE;
        var first = true;
        while (position < total) {
            if (position + GLB_CHUNK_HEADER_SIZE > total) {
                throw new GeometryDataException("GLB chunk header at " + position + " is truncated");
            }
            fileAccess.seek(position);
            final var chunkLength = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
            final var chunkType = fileAccess.readInt(EndianType.LITTLE_ENDIAN_TYPE);
            final var dataStart = position + GLB_CHUNK_HEADER_SIZE;
            if (dataStart + chunkLength > total) {
                throw new GeometryDataException("GLB chunk at " + position + " exceeds the length of the file");
            }
            if (first && chunkType != GLB_CHUNK_TYPE_JSON) {
                throw new GeometryDataException("The first chunk of a GLB must be the JSON");
            }
            if (chunkType == GLB_CHUNK_TYPE_JSON && first) {
                jsonStart = dataStart;
                jsonEnd = dataStart + chunkLength;
            } else if (chunkType == GLB_CHUNK_TYPE_BIN && binaryChunkStart < 0) {
                binaryChunkStart = dataStart;
                binaryChunkLength = chunkLength;
            }
            first = false;
            position = dataStart + chunkLength;
        }
        if (first) {
            throw new GeometryDataException("GLB has no JSON chunk");
        }
        trimJsonPadding();
    }

    /**
     * Excludes from the JSON the zeros that pad it.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void trimJsonPadding() throws IOException {
        var trimmed = 0;
        while (trimmed < MAX_JSON_PADDING && jsonEnd > jsonStart) {
            fileAccess.seek(jsonEnd - 1);
            if (fileAccess.readByte() != 0) {
                return;
            }
            jsonEnd--;
            trimmed++;
        }
    }

    /**
     * Parses the JSON.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or does not follow the specification.
     */
    private void parse() throws IOException, GeometryDataException {
        final var parser = new JsonParser(fileAccess, jsonStart, jsonEnd);
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_ASSET -> parseAsset(parser);
                case KEY_SCENE -> defaultScene = parser.nextInt();
                case KEY_BUFFERS -> parseArray(parser, buffers, this::parseBuffer);
                case KEY_BUFFER_VIEWS -> parseArray(parser, bufferViews, this::parseBufferView);
                case KEY_ACCESSORS -> parseArray(parser, accessors, this::parseAccessor);
                case KEY_IMAGES -> parseArray(parser, images, (p, i) -> parseImage(p));
                case KEY_SAMPLERS -> parseArray(parser, samplers, (p, i) -> parseSampler(p));
                case KEY_TEXTURES -> parseArray(parser, textures, (p, i) -> parseTexture(p));
                case KEY_MATERIALS -> parseArray(parser, materials, this::parseMaterial);
                case KEY_MESHES -> {
                    meshesPosition = parser.getPosition();
                    parseArray(parser, meshes, this::parseMesh);
                }
                case KEY_NODES -> {
                    nodesPosition = parser.getPosition();
                    parseArray(parser, nodes, (p, i) -> parseNode(p));
                }
                case KEY_CAMERAS -> {
                    camerasPosition = parser.getPosition();
                    parser.skipValue();
                }
                case KEY_SKINS -> {
                    skinsPosition = parser.getPosition();
                    parser.skipValue();
                }
                case KEY_SCENES -> parseArray(parser, scenes, (p, i) -> parseScene(p));
                case KEY_EXTENSIONS_REQUIRED -> parseStrings(parser, extensionsRequired);
                case KEY_ANIMATIONS -> {
                    animationsPosition = parser.getPosition();
                    parser.skipValue();
                }
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        parser.endDocument();
    }

    /**
     * Parses the asset.
     *
     * @param parser parser positioned at the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private void parseAsset(final JsonParser parser) throws IOException, GeometryDataException {
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_VERSION -> version = parser.nextString();
                case KEY_MIN_VERSION -> minVersion = parser.nextString();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
    }

    /**
     * Parses an array of strings.
     *
     * @param parser parser positioned at the value.
     * @param target list where the strings are added.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static void parseStrings(final JsonParser parser, final List<String> target)
            throws IOException, GeometryDataException {
        parser.beginArray();
        while (parser.hasNext()) {
            target.add(parser.nextString());
        }
        parser.endArray();
    }

    /**
     * Parses an array of elements.
     *
     * @param parser parser positioned at the value.
     * @param target list where the elements are added.
     * @param reader function that parses an element.
     * @param <T>    type of the elements.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static <T> void parseArray(final JsonParser parser, final List<T> target,
                                       final ElementReader<T> reader) throws IOException, GeometryDataException {
        parser.beginArray();
        while (parser.hasNext()) {
            target.add(reader.read(parser, target.size()));
        }
        parser.endArray();
    }

    /**
     * Parses a buffer.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the element.
     * @return buffer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the buffer is not valid.
     */
    private Buffer parseBuffer(final JsonParser parser, final int index) throws IOException, GeometryDataException {
        var byteLength = -1L;
        String uri = null;
        var dataUriPosition = -1L;
        String name = null;
        var fallback = false;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_BYTE_LENGTH -> byteLength = parser.nextLong();
                case KEY_URI -> {
                    if (parser.peekStringStartsWith(DATA_URI_PREFIX)) {
                        dataUriPosition = parser.getPosition();
                        parser.skipValue();
                    } else {
                        uri = parser.nextString();
                    }
                }
                case KEY_NAME -> name = parser.nextString();
                case KEY_EXTENSIONS -> {
                    final var extension = parseBufferExtensions(parser);
                    fallback = extension != null;
                    if (fallback) {
                        meshoptExtension = extension;
                    }
                }
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (byteLength < 0) {
            throw new GeometryDataException(at(KEY_BUFFERS, index) + " has no valid byteLength");
        }
        return new Buffer(byteLength, uri, dataUriPosition, fallback, name);
    }

    /**
     * Parses the extensions of a buffer.
     *
     * @param parser parser positioned at the value.
     * @return name of the meshopt compression extension that marks the buffer as its fallback, or null if none does.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static String parseBufferExtensions(final JsonParser parser) throws IOException, GeometryDataException {
        String fallbackExtension = null;
        parser.beginObject();
        while (parser.hasNext()) {
            final var extension = parser.nextName();
            if (EXT_MESHOPT.equals(extension) || KHR_MESHOPT.equals(extension)) {
                parser.beginObject();
                while (parser.hasNext()) {
                    if (!KEY_FALLBACK.equals(parser.nextName())) {
                        parser.skipValue();
                    } else if (parser.nextBoolean()) {
                        fallbackExtension = extension;
                    }
                }
                parser.endObject();
            } else {
                parser.skipValue();
            }
        }
        parser.endObject();
        return fallbackExtension;
    }

    /**
     * Parses a buffer view.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the element.
     * @return buffer view.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the buffer view is not valid.
     */
    private BufferView parseBufferView(final JsonParser parser, final int index)
            throws IOException, GeometryDataException {
        var buffer = -1;
        var byteOffset = 0L;
        var byteLength = -1L;
        var byteStride = 0;
        var target = 0;
        String name = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_BUFFER -> buffer = parser.nextInt();
                case KEY_BYTE_OFFSET -> byteOffset = parser.nextLong();
                case KEY_BYTE_LENGTH -> byteLength = parser.nextLong();
                case KEY_BYTE_STRIDE -> byteStride = parser.nextInt();
                case KEY_TARGET -> target = parser.nextInt();
                case KEY_NAME -> name = parser.nextString();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (buffer < 0 || byteLength < 0 || byteOffset < 0 || byteStride < 0) {
            throw new GeometryDataException(at(KEY_BUFFER_VIEWS, index) + " has no valid buffer, byteOffset, byteLength"
                    + " or byteStride");
        }
        return new BufferView(buffer, byteOffset, byteLength, byteStride, target, name);
    }

    /**
     * Parses an accessor.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the element.
     * @return accessor.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the accessor is not valid.
     */
    private Accessor parseAccessor(final JsonParser parser, final int index) throws IOException, GeometryDataException {
        var bufferView = -1;
        var byteOffset = 0L;
        var componentType = -1;
        var normalized = false;
        var count = -1L;
        String type = null;
        float[] min = null;
        float[] max = null;
        Sparse sparse = null;
        String name = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_BUFFER_VIEW -> bufferView = parser.nextInt();
                case KEY_BYTE_OFFSET -> byteOffset = parser.nextLong();
                case KEY_COMPONENT_TYPE -> componentType = parser.nextInt();
                case KEY_NORMALIZED -> normalized = parser.nextBoolean();
                case KEY_COUNT -> count = parser.nextLong();
                case KEY_TYPE -> type = parser.nextString();
                case KEY_MIN -> min = parser.nextFloats(-1);
                case KEY_MAX -> max = parser.nextFloats(-1);
                case KEY_SPARSE -> sparse = parseSparse(parser, index);
                case KEY_NAME -> name = parser.nextString();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (componentType < 0 || count < 0 || type == null || byteOffset < 0) {
            throw new GeometryDataException(at(KEY_ACCESSORS, index) + " has no valid componentType, count, type"
                    + " or byteOffset");
        }
        return new Accessor(bufferView, byteOffset, componentType, normalized, count, type, min, max, sparse, name);
    }

    /**
     * Parses the sparse substitution of an accessor.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the accessor.
     * @return sparse substitution.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the substitution is not valid.
     */
    private static Sparse parseSparse(final JsonParser parser, final int index)
            throws IOException, GeometryDataException {
        var count = -1;
        var indices = new long[]{-1, 0, -1};
        var values = new long[]{-1, 0, -1};
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_COUNT -> count = parser.nextInt();
                case KEY_INDICES -> indices = parseSparseView(parser);
                case KEY_VALUES -> values = parseSparseView(parser);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (count < 0 || indices[0] < 0 || indices[2] < 0 || values[0] < 0) {
            throw new GeometryDataException(at(KEY_ACCESSORS, index) + " has a sparse substitution that is not valid");
        }
        return new Sparse(count, (int) indices[0], indices[1], (int) indices[2], (int) values[0], values[1]);
    }

    /**
     * Parses the indices or the values of a sparse substitution.
     *
     * @param parser parser positioned at the value.
     * @return array with the buffer view (-1 if absent), the byte offset and the component type (-1 if absent).
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static long[] parseSparseView(final JsonParser parser) throws IOException, GeometryDataException {
        final var result = new long[]{-1, 0, -1};
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_BUFFER_VIEW -> result[0] = parser.nextInt();
                case KEY_BYTE_OFFSET -> result[1] = parser.nextLong();
                case KEY_COMPONENT_TYPE -> result[2] = parser.nextInt();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return result;
    }

    /**
     * Parses an image.
     *
     * @param parser parser positioned at the value.
     * @return image.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private Image parseImage(final JsonParser parser) throws IOException, GeometryDataException {
        String uri = null;
        var dataUriPosition = -1L;
        String mimeType = null;
        var bufferView = -1;
        String name = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_URI -> {
                    if (parser.peekStringStartsWith(DATA_URI_PREFIX)) {
                        dataUriPosition = parser.getPosition();
                        parser.skipValue();
                    } else {
                        uri = parser.nextString();
                    }
                }
                case KEY_MIME_TYPE -> mimeType = parser.nextString();
                case KEY_BUFFER_VIEW -> bufferView = parser.nextInt();
                case KEY_NAME -> name = parser.nextString();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new Image(uri, dataUriPosition, mimeType, bufferView, name);
    }

    /**
     * Parses a sampler.
     *
     * @param parser parser positioned at the value.
     * @return sampler.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private Sampler parseSampler(final JsonParser parser) throws IOException, GeometryDataException {
        var magFilter = 0;
        var minFilter = 0;
        var wrapS = WRAP_REPEAT;
        var wrapT = WRAP_REPEAT;
        String name = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_MAG_FILTER -> magFilter = parser.nextInt();
                case KEY_MIN_FILTER -> minFilter = parser.nextInt();
                case KEY_WRAP_S -> wrapS = parser.nextInt();
                case KEY_WRAP_T -> wrapT = parser.nextInt();
                case KEY_NAME -> name = parser.nextString();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new Sampler(magFilter, minFilter, wrapS, wrapT, name);
    }

    /**
     * Parses a texture.
     *
     * @param parser parser positioned at the value.
     * @return texture.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private Texture parseTexture(final JsonParser parser) throws IOException, GeometryDataException {
        var sampler = -1;
        var source = -1;
        String name = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_SAMPLER -> sampler = parser.nextInt();
                case KEY_SOURCE -> source = parser.nextInt();
                case KEY_NAME -> name = parser.nextString();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new Texture(sampler, source, name);
    }

    /**
     * Parses a material.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the element.
     * @return material.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the material is not valid.
     */
    private Material parseMaterial(final JsonParser parser, final int index) throws IOException, GeometryDataException {
        final var builder = new MaterialBuilder();
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_NAME -> builder.name = parser.nextString();
                case KEY_PBR_METALLIC_ROUGHNESS -> parsePbr(parser, builder, index);
                case KEY_NORMAL_TEXTURE -> builder.normalTexture = parseTextureInfo(parser, index);
                case KEY_OCCLUSION_TEXTURE -> builder.occlusionTexture = parseTextureInfo(parser, index);
                case KEY_EMISSIVE_TEXTURE -> builder.emissiveTexture = parseTextureInfo(parser, index);
                case KEY_EMISSIVE_FACTOR -> builder.emissiveFactor = parser.nextFloats(VEC3);
                case KEY_ALPHA_MODE -> builder.alphaMode = parser.nextString();
                case KEY_ALPHA_CUTOFF -> builder.alphaCutoff = parser.nextFloat();
                case KEY_DOUBLE_SIDED -> builder.doubleSided = parser.nextBoolean();
                case KEY_EXTENSIONS -> parseMaterialExtensions(parser, builder, index);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return builder.build();
    }

    /**
     * Parses the metallic roughness model of a material.
     *
     * @param parser  parser positioned at the value.
     * @param builder builder of the material.
     * @param index   index of the material.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private void parsePbr(final JsonParser parser, final MaterialBuilder builder, final int index)
            throws IOException, GeometryDataException {
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_BASE_COLOR_FACTOR -> builder.baseColorFactor = parser.nextFloats(VEC4);
                case KEY_BASE_COLOR_TEXTURE -> builder.baseColorTexture = parseTextureInfo(parser, index);
                case KEY_METALLIC_FACTOR -> builder.metallicFactor = parser.nextFloat();
                case KEY_ROUGHNESS_FACTOR -> builder.roughnessFactor = parser.nextFloat();
                case KEY_METALLIC_ROUGHNESS_TEXTURE ->
                        builder.metallicRoughnessTexture = parseTextureInfo(parser, index);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
    }

    /**
     * Parses the extensions of a material. The ones that are not modelled are ignored.
     *
     * @param parser  parser positioned at the value.
     * @param builder builder of the material.
     * @param index   index of the material.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private void parseMaterialExtensions(final JsonParser parser, final MaterialBuilder builder, final int index)
            throws IOException, GeometryDataException {
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case EXT_EMISSIVE_STRENGTH -> {
                    parser.beginObject();
                    while (parser.hasNext()) {
                        if (KEY_EMISSIVE_STRENGTH.equals(parser.nextName())) {
                            builder.emissiveStrength = parser.nextFloat();
                        } else {
                            parser.skipValue();
                        }
                    }
                    parser.endObject();
                }
                case EXT_MATERIALS_UNLIT -> {
                    parser.skipValue();
                    builder.unlit = true;
                }
                case EXT_MATERIALS_PBR_SPECULAR_GLOSSINESS ->
                        builder.specularGlossiness = parseSpecularGlossiness(parser, index);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
    }

    /**
     * Parses the specular glossiness model of a material.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the material.
     * @return model.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private SpecularGlossiness parseSpecularGlossiness(final JsonParser parser, final int index)
            throws IOException, GeometryDataException {
        var diffuseFactor = new float[]{1, 1, 1, 1};
        TextureInfo diffuseTexture = null;
        var specularFactor = new float[]{1, 1, 1};
        var glossinessFactor = 1.0f;
        TextureInfo specularGlossinessTexture = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_DIFFUSE_FACTOR -> diffuseFactor = parser.nextFloats(VEC4);
                case KEY_DIFFUSE_TEXTURE -> diffuseTexture = parseTextureInfo(parser, index);
                case KEY_SPECULAR_FACTOR -> specularFactor = parser.nextFloats(VEC3);
                case KEY_GLOSSINESS_FACTOR -> glossinessFactor = parser.nextFloat();
                case KEY_SPECULAR_GLOSSINESS_TEXTURE ->
                        specularGlossinessTexture = parseTextureInfo(parser, index);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new SpecularGlossiness(diffuseFactor, diffuseTexture, specularFactor, glossinessFactor,
                specularGlossinessTexture);
    }

    /**
     * Parses a reference to a texture of a material.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the material.
     * @return texture info.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or has no index of texture.
     */
    private static TextureInfo parseTextureInfo(final JsonParser parser, final int index)
            throws IOException, GeometryDataException {
        var textureIndex = -1;
        var texCoord = 0;
        var scale = 1.0f;
        var strength = 1.0f;
        TextureTransform transform = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_INDEX -> textureIndex = parser.nextInt();
                case KEY_TEX_COORD -> texCoord = parser.nextInt();
                case KEY_SCALE -> scale = parser.nextFloat();
                case KEY_STRENGTH -> strength = parser.nextFloat();
                case KEY_EXTENSIONS -> transform = parseTextureExtensions(parser);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (textureIndex < 0) {
            throw new GeometryDataException(at(KEY_MATERIALS, index)
                    + " has a texture reference without a valid index");
        }
        return new TextureInfo(textureIndex, texCoord, scale, strength, transform);
    }

    /**
     * Parses the extensions of a reference to a texture.
     *
     * @param parser parser positioned at the value.
     * @return transform, or null if there is none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static TextureTransform parseTextureExtensions(final JsonParser parser)
            throws IOException, GeometryDataException {
        TextureTransform transform = null;
        parser.beginObject();
        while (parser.hasNext()) {
            if (EXT_TEXTURE_TRANSFORM.equals(parser.nextName())) {
                transform = parseTextureTransform(parser);
            } else {
                parser.skipValue();
            }
        }
        parser.endObject();
        return transform;
    }

    /**
     * Parses a texture transform.
     *
     * @param parser parser positioned at the value.
     * @return transform.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static TextureTransform parseTextureTransform(final JsonParser parser)
            throws IOException, GeometryDataException {
        var offset = new float[]{0, 0};
        var rotation = 0.0f;
        var scale = new float[]{1, 1};
        var texCoord = -1;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_OFFSET -> offset = parser.nextFloats(VEC2);
                case KEY_ROTATION -> rotation = parser.nextFloat();
                case KEY_SCALE -> scale = parser.nextFloats(VEC2);
                case KEY_TEX_COORD -> texCoord = parser.nextInt();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new TextureTransform(offset[0], offset[1], rotation, scale[0], scale[1], texCoord);
    }

    /**
     * Parses a mesh.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the element.
     * @return mesh.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the mesh is not valid.
     */
    private Mesh parseMesh(final JsonParser parser, final int index) throws IOException, GeometryDataException {
        final var primitives = new ArrayList<Primitive>();
        String name = null;
        var found = false;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_NAME -> name = parser.nextString();
                case KEY_PRIMITIVES -> {
                    found = true;
                    parseArray(parser, primitives, (p, i) -> parsePrimitive(p, index, i));
                }
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (!found) {
            throw new GeometryDataException(at(KEY_MESHES, index) + " has no primitives");
        }
        return new Mesh(name, primitives);
    }

    /**
     * Parses a primitive.
     *
     * @param parser parser positioned at the value.
     * @param mesh   index of the mesh.
     * @param index  index of the primitive in the mesh.
     * @return primitive.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the primitive is not valid.
     */
    private static Primitive parsePrimitive(final JsonParser parser, final int mesh, final int index)
            throws IOException, GeometryDataException {
        final var attributes = new HashMap<String, Integer>();
        var indices = -1;
        var material = -1;
        var mode = MODE_TRIANGLES;
        var draco = false;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_ATTRIBUTES -> {
                    parser.beginObject();
                    while (parser.hasNext()) {
                        final var attribute = parser.nextName();
                        attributes.put(attribute, parser.nextInt());
                    }
                    parser.endObject();
                }
                case KEY_INDICES -> indices = parser.nextInt();
                case KEY_MATERIAL -> material = parser.nextInt();
                case KEY_MODE -> mode = parser.nextInt();
                case KEY_EXTENSIONS -> draco = parsePrimitiveExtensions(parser);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (attributes.isEmpty()) {
            throw new GeometryDataException(primitiveAt(mesh, index) + " has no attributes");
        }
        return new Primitive(attributes, indices, material, mode, draco);
    }

    /**
     * Parses the extensions of a primitive.
     *
     * @param parser parser positioned at the value.
     * @return true if the primitive has Draco compressed data.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static boolean parsePrimitiveExtensions(final JsonParser parser) throws IOException, GeometryDataException {
        var draco = false;
        parser.beginObject();
        while (parser.hasNext()) {
            if (EXT_DRACO.equals(parser.nextName())) {
                draco = true;
            }
            parser.skipValue();
        }
        parser.endObject();
        return draco;
    }

    /**
     * Parses the morph data of a mesh.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the element.
     * @return morph data of the mesh.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or an accessor is out of range.
     */
    private MeshMorphs parseMeshMorphs(final JsonParser parser, final int index)
            throws IOException, GeometryDataException {
        final var targets = new ArrayList<List<Map<String, Integer>>>();
        List<Double> weights = null;
        List<String> targetNames = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_WEIGHTS -> weights = parseWeights(parser);
                case KEY_EXTRAS -> targetNames = parseExtrasTargetNames(parser);
                case KEY_PRIMITIVES -> parseArray(parser, targets, (p, i) -> parsePrimitiveTargets(p, index, i));
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new MeshMorphs(weights, targetNames, targets);
    }

    /**
     * Parses the morph targets of a primitive.
     *
     * @param parser parser positioned at the primitive.
     * @param mesh   index of the mesh.
     * @param index  index of the primitive in the mesh.
     * @return attributes of each target, or an empty list if the primitive has no targets.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or an accessor is out of range.
     */
    private List<Map<String, Integer>> parsePrimitiveTargets(final JsonParser parser, final int mesh, final int index)
            throws IOException, GeometryDataException {
        final var targets = new ArrayList<Map<String, Integer>>();
        parser.beginObject();
        while (parser.hasNext()) {
            if (KEY_TARGETS.equals(parser.nextName())) {
                targets.clear();
                parseArray(parser, targets, (p, i) -> parseTargetAttributes(p,
                        field(primitiveAt(mesh, index), at(KEY_TARGETS, i))));
            } else {
                parser.skipValue();
            }
        }
        parser.endObject();
        return targets;
    }

    /**
     * Parses the attributes of a morph target.
     *
     * @param parser parser positioned at the value.
     * @param owner  description of the target.
     * @return accessor of each attribute.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or an accessor is out of range.
     */
    private Map<String, Integer> parseTargetAttributes(final JsonParser parser, final String owner)
            throws IOException, GeometryDataException {
        final var attributes = new HashMap<String, Integer>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var attribute = parser.nextName();
            final var accessor = parser.nextInt();
            checkIndex(field(owner, attribute), accessor, accessors.size());
            attributes.put(attribute, accessor);
        }
        parser.endObject();
        return attributes;
    }

    /**
     * Parses the names of the morph targets of the {@code extras} of a mesh, which can be any JSON value.
     *
     * @param parser parser positioned at the value of {@code extras}.
     * @return names, or null if {@code extras} is not an object or has no {@code targetNames} that is an array of
     * strings.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static List<String> parseExtrasTargetNames(final JsonParser parser)
            throws IOException, GeometryDataException {
        if (parser.peek() != JsonParser.Token.BEGIN_OBJECT) {
            parser.skipValue();
            return null;
        }
        List<String> targetNames = null;
        parser.beginObject();
        while (parser.hasNext()) {
            if (KEY_TARGET_NAMES.equals(parser.nextName())) {
                targetNames = parseTargetNames(parser);
            } else {
                parser.skipValue();
            }
        }
        parser.endObject();
        return targetNames;
    }

    /**
     * Parses the names of the morph targets, which can be any JSON value.
     *
     * @param parser parser positioned at the value.
     * @return names, or null if the value is not an array of strings.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static List<String> parseTargetNames(final JsonParser parser) throws IOException, GeometryDataException {
        if (parser.peek() != JsonParser.Token.BEGIN_ARRAY) {
            parser.skipValue();
            return null;
        }
        final var names = new ArrayList<String>();
        var valid = true;
        parser.beginArray();
        while (parser.hasNext()) {
            if (parser.peek() == JsonParser.Token.STRING) {
                names.add(parser.nextString());
            } else {
                valid = false;
                parser.skipValue();
            }
        }
        parser.endArray();
        return valid ? names : null;
    }

    /**
     * Parses the weights of morph targets, of which there can be any number.
     *
     * @param parser parser positioned at the value.
     * @return weights.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not an array of numbers.
     */
    private static List<Double> parseWeights(final JsonParser parser) throws IOException, GeometryDataException {
        final var weights = new ArrayList<Double>();
        parser.beginArray();
        while (parser.hasNext()) {
            weights.add(parser.nextDouble());
        }
        parser.endArray();
        return weights;
    }

    /**
     * Parses a node.
     *
     * @param parser parser positioned at the value.
     * @return node.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private Node parseNode(final JsonParser parser) throws IOException, GeometryDataException {
        String name = null;
        var mesh = -1;
        var children = new int[0];
        double[] matrix = null;
        var translation = new double[]{0, 0, 0};
        var rotation = new double[]{0, 0, 0, 1};
        var scale = new double[]{1, 1, 1};
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_NAME -> name = parser.nextString();
                case KEY_MESH -> mesh = parser.nextInt();
                case KEY_CHILDREN -> children = parser.nextInts(-1);
                case KEY_MATRIX -> matrix = parseDoubles(parser, MAT4);
                case KEY_TRANSLATION -> translation = parseDoubles(parser, VEC3);
                case KEY_ROTATION -> rotation = parseDoubles(parser, VEC4);
                case KEY_SCALE -> scale = parseDoubles(parser, VEC3);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new Node(name, mesh, children, matrix, translation, rotation, scale);
    }

    /**
     * Parses an array of numbers with the precision of {@code double}, which the transforms of nodes need (for instance
     * in georeferenced meshes).
     *
     * @param parser parser of the JSON.
     * @param length number of values that the array must have.
     * @return values of the array.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid or has another length.
     */
    private static double[] parseDoubles(final JsonParser parser, final int length)
            throws IOException, GeometryDataException {
        final var result = new double[length];
        var count = 0;
        parser.beginArray();
        while (parser.hasNext()) {
            final var value = parser.nextDouble();
            if (count < length) {
                result[count] = value;
            }
            count++;
        }
        parser.endArray();
        if (count != length) {
            throw new GeometryDataException("An array of a node has " + count + " values instead of " + length);
        }
        return result;
    }

    /**
     * Counts the elements of a top level array, without parsing them.
     *
     * @param position position of the value of the array, or -1 if it is absent.
     * @return number of elements.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private int countElements(final long position) throws IOException, GeometryDataException {
        var count = 0;
        if (position >= 0) {
            final var parser = new JsonParser(fileAccess, jsonStart, jsonEnd);
            parser.seek(position, ROOT_MEMBER_DEPTH);
            parser.beginArray();
            while (parser.hasNext()) {
                parser.skipValue();
                count++;
            }
            parser.endArray();
        }
        return count;
    }

    /**
     * Parses the members of a camera, keeping the positions of the objects of both types.
     *
     * @param parser parser positioned at the value.
     * @return members of the camera.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static CameraEntry parseCameraEntry(final JsonParser parser) throws IOException, GeometryDataException {
        String name = null;
        String type = null;
        var perspectivePosition = -1L;
        var orthographicPosition = -1L;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_NAME -> name = parser.nextString();
                case KEY_TYPE -> type = parser.nextString();
                case KEY_PERSPECTIVE -> {
                    perspectivePosition = parser.getPosition();
                    parser.skipValue();
                }
                case KEY_ORTHOGRAPHIC -> {
                    orthographicPosition = parser.getPosition();
                    parser.skipValue();
                }
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new CameraEntry(name, type, perspectivePosition, orthographicPosition);
    }

    /**
     * Parses the object of the type of a camera.
     *
     * @param entry members of the camera.
     * @param owner description of the camera.
     * @return camera.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the type is missing or unknown, the object of the type is missing or the JSON
     *                               is malformed.
     */
    private Camera parseCamera(final CameraEntry entry, final String owner)
            throws IOException, GeometryDataException {
        final var type = entry.type();
        if (type == null) {
            throw new GeometryDataException(owner + " has no type");
        }
        final var perspective = KEY_PERSPECTIVE.equals(type);
        if (!perspective && !KEY_ORTHOGRAPHIC.equals(type)) {
            throw new GeometryDataException(field(owner, KEY_TYPE) + ' ' + type + NOT_SUPPORTED);
        }
        final var position = perspective ? entry.perspectivePosition() : entry.orthographicPosition();
        if (position < 0) {
            throw new GeometryDataException(owner + " has no " + type);
        }
        var aspectRatio = Double.NaN;
        var yfov = Double.NaN;
        var xmag = Double.NaN;
        var ymag = Double.NaN;
        var znear = Double.NaN;
        var zfar = Double.NaN;
        final var parser = new JsonParser(fileAccess, jsonStart, jsonEnd);
        parser.seek(position, ELEMENT_DEPTH);
        parser.beginObject();
        while (parser.hasNext()) {
            final var key = parser.nextName();
            switch (key) {
                case KEY_ZNEAR -> znear = parser.nextDouble();
                case KEY_ZFAR -> zfar = parser.nextDouble();
                case KEY_ASPECT_RATIO, KEY_YFOV -> {
                    if (!perspective) {
                        parser.skipValue();
                    } else if (KEY_YFOV.equals(key)) {
                        yfov = parser.nextDouble();
                    } else {
                        aspectRatio = parser.nextDouble();
                    }
                }
                case KEY_XMAG, KEY_YMAG -> {
                    if (perspective) {
                        parser.skipValue();
                    } else if (KEY_XMAG.equals(key)) {
                        xmag = parser.nextDouble();
                    } else {
                        ymag = parser.nextDouble();
                    }
                }
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new Camera(entry.name(), type, aspectRatio, yfov, xmag, ymag, znear, zfar);
    }

    /**
     * Parses a skin.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the skin.
     * @return skin.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the skin is not valid.
     */
    private Skin parseSkin(final JsonParser parser, final int index) throws IOException, GeometryDataException {
        final var owner = at(KEY_SKINS, index);
        String name = null;
        var joints = new int[0];
        var inverseBindMatrices = -1;
        var skeleton = -1;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_NAME -> name = parser.nextString();
                case KEY_JOINTS -> joints = parser.nextInts(-1);
                case KEY_INVERSE_BIND_MATRICES -> {
                    inverseBindMatrices = parser.nextInt();
                    checkIndex(field(owner, KEY_INVERSE_BIND_MATRICES), inverseBindMatrices, accessors.size());
                }
                case KEY_SKELETON -> {
                    skeleton = parser.nextInt();
                    checkIndex(field(owner, KEY_SKELETON), skeleton, nodes.size());
                }
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (joints.length == 0) {
            throw new GeometryDataException(field(owner, KEY_JOINTS) + " is missing or empty");
        }
        for (final var joint : joints) {
            checkIndex(field(owner, KEY_JOINTS), joint, nodes.size());
        }
        return new Skin(name, joints, inverseBindMatrices, skeleton);
    }

    /**
     * Parses the camera, the visibility and the skin of a node.
     *
     * @param parser      parser positioned at the value.
     * @param index       index of the node.
     * @param cameraCount number of cameras of the file.
     * @param skinCount   number of skins of the file.
     * @return attributes of the node.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the camera or the skin is out of range.
     */
    private static NodeAttributes parseNodeAttributes(final JsonParser parser, final int index, final int cameraCount,
                                                      final int skinCount)
            throws IOException, GeometryDataException {
        var camera = -1;
        var skin = -1;
        var visible = true;
        List<Double> weights = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_CAMERA -> {
                    camera = parser.nextInt();
                    checkIndex(field(at(KEY_NODES, index), KEY_CAMERA), camera, cameraCount);
                }
                case KEY_SKIN -> {
                    skin = parser.nextInt();
                    checkIndex(field(at(KEY_NODES, index), KEY_SKIN), skin, skinCount);
                }
                case KEY_EXTENSIONS -> visible = parseNodeExtensions(parser);
                case KEY_WEIGHTS -> weights = parseWeights(parser);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new NodeAttributes(camera, visible, skin, weights);
    }

    /**
     * Parses the extensions of a node.
     *
     * @param parser parser positioned at the value.
     * @return false if the node is hidden by {@code KHR_node_visibility}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static boolean parseNodeExtensions(final JsonParser parser) throws IOException, GeometryDataException {
        var visible = true;
        parser.beginObject();
        while (parser.hasNext()) {
            if (EXT_NODE_VISIBILITY.equals(parser.nextName())) {
                parser.beginObject();
                while (parser.hasNext()) {
                    if (KEY_VISIBLE.equals(parser.nextName())) {
                        visible = parser.nextBoolean();
                    } else {
                        parser.skipValue();
                    }
                }
                parser.endObject();
            } else {
                parser.skipValue();
            }
        }
        parser.endObject();
        return visible;
    }

    /**
     * Parses a scene.
     *
     * @param parser parser positioned at the value.
     * @return scene.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private Scene parseScene(final JsonParser parser) throws IOException, GeometryDataException {
        String name = null;
        var sceneNodes = new int[0];
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_NAME -> name = parser.nextString();
                case KEY_NODES -> sceneNodes = parser.nextInts(-1);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        return new Scene(name, sceneNodes);
    }

    /**
     * Parses an animation and validates its indices.
     *
     * @param parser parser positioned at the value.
     * @param index  index of the element.
     * @return animation.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the animation is not valid.
     */
    private Animation parseAnimation(final JsonParser parser, final int index)
            throws IOException, GeometryDataException {
        final var owner = at(KEY_ANIMATIONS, index);
        final var animationSamplers = new ArrayList<AnimationSampler>();
        final var channels = new ArrayList<AnimationChannel>();
        String name = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_NAME -> name = parser.nextString();
                case KEY_SAMPLERS -> parseArray(parser, animationSamplers,
                        (p, i) -> parseAnimationSampler(p, field(owner, at(KEY_SAMPLERS, i))));
                case KEY_CHANNELS -> parseArray(parser, channels,
                        (p, i) -> parseAnimationChannel(p, field(owner, at(KEY_CHANNELS, i))));
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        // samplers can follow the channels, so they are checked once both have been read
        for (var i = 0; i < channels.size(); i++) {
            checkIndex(field(field(owner, at(KEY_CHANNELS, i)), KEY_SAMPLER), channels.get(i).sampler(),
                    animationSamplers.size());
        }
        return new Animation(name, animationSamplers, channels);
    }

    /**
     * Parses a sampler of an animation.
     *
     * @param parser parser positioned at the value.
     * @param owner  description of the sampler.
     * @return sampler.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the sampler is not valid.
     */
    private AnimationSampler parseAnimationSampler(final JsonParser parser, final String owner)
            throws IOException, GeometryDataException {
        var input = -1;
        var output = -1;
        var interpolation = INTERPOLATION_LINEAR;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_INPUT -> input = parser.nextInt();
                case KEY_OUTPUT -> output = parser.nextInt();
                case KEY_INTERPOLATION -> interpolation = parser.nextString();
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        checkIndex(field(owner, KEY_INPUT), input, accessors.size());
        checkIndex(field(owner, KEY_OUTPUT), output, accessors.size());
        if (!INTERPOLATIONS.contains(interpolation)) {
            throw new GeometryDataException(field(owner, KEY_INTERPOLATION) + ' ' + interpolation
                    + NOT_SUPPORTED);
        }
        return new AnimationSampler(input, output, interpolation);
    }

    /**
     * Parses a channel of an animation. The index of its sampler is not checked here.
     *
     * @param parser parser positioned at the value.
     * @param owner  description of the channel.
     * @return channel.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed or the channel is not valid.
     */
    private AnimationChannel parseAnimationChannel(final JsonParser parser, final String owner)
            throws IOException, GeometryDataException {
        var sampler = -1;
        ChannelTarget target = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_SAMPLER -> sampler = parser.nextInt();
                case KEY_TARGET -> target = parseChannelTarget(parser, field(owner, KEY_TARGET));
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (target == null) {
            throw new GeometryDataException(owner + " has no target");
        }
        return new AnimationChannel(sampler, target.node(), target.path(), target.pointer());
    }

    /**
     * Parses the target of a channel of an animation.
     *
     * @param parser parser positioned at the value.
     * @param owner  description of the target.
     * @return target.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed, there is no path or the node is out of range.
     */
    private ChannelTarget parseChannelTarget(final JsonParser parser, final String owner)
            throws IOException, GeometryDataException {
        var node = -1;
        String path = null;
        String pointer = null;
        parser.beginObject();
        while (parser.hasNext()) {
            switch (parser.nextName()) {
                case KEY_NODE -> {
                    node = parser.nextInt();
                    checkIndex(field(owner, KEY_NODE), node, nodes.size());
                }
                case KEY_PATH -> path = parser.nextString();
                case KEY_EXTENSIONS -> pointer = parseTargetExtensions(parser);
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (path == null) {
            throw new GeometryDataException(owner + " has no path");
        }
        return new ChannelTarget(node, path, pointer);
    }

    /**
     * Parses the extensions of the target of a channel of an animation.
     *
     * @param parser parser positioned at the value.
     * @return pointer of {@code KHR_animation_pointer}, or null if there is none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the JSON is malformed.
     */
    private static String parseTargetExtensions(final JsonParser parser) throws IOException, GeometryDataException {
        String pointer = null;
        parser.beginObject();
        while (parser.hasNext()) {
            if (EXT_ANIMATION_POINTER.equals(parser.nextName())) {
                parser.beginObject();
                while (parser.hasNext()) {
                    if (PATH_POINTER.equals(parser.nextName())) {
                        pointer = parser.nextString();
                    } else {
                        parser.skipValue();
                    }
                }
                parser.endObject();
            } else {
                parser.skipValue();
            }
        }
        parser.endObject();
        return pointer;
    }

    /**
     * Validates the version, the required extensions and every index.
     *
     * @throws GeometryDataException if the document is not valid or not supported.
     */
    private void validate() throws GeometryDataException {
        validateVersion();
        for (final var extension : extensionsRequired) {
            if (EXT_DRACO.equals(extension)) {
                throw compressionError("The file requires Draco compressed data", EXT_DRACO);
            }
            if (EXT_MESHOPT.equals(extension) || KHR_MESHOPT.equals(extension)) {
                throw compressionError("The file requires meshopt compressed data", extension);
            }
            if (!SUPPORTED_EXTENSIONS.contains(extension)) {
                throw new GeometryDataException("Required extension " + extension + NOT_SUPPORTED);
            }
        }
        validateBufferViews();
        validateAccessors();
        validateTextures();
        validateMaterials();
        validateMeshes();
        validateNodes();
    }

    /**
     * Validates the version of the asset.
     *
     * @throws GeometryDataException if it is missing, malformed, or not supported.
     */
    private void validateVersion() throws GeometryDataException {
        if (version == null) {
            throw new GeometryDataException("The asset has no version");
        }
        final var parsed = parseVersion(version);
        if (parsed[0] != SUPPORTED_MAJOR) {
            throw new GeometryDataException("glTF version " + version + " is not supported, only 2.0 is");
        }
        if (minVersion != null) {
            final var minimum = parseVersion(minVersion);
            if (minimum[0] > SUPPORTED_MAJOR || minimum[0] == SUPPORTED_MAJOR && minimum[1] > SUPPORTED_MINOR) {
                throw new GeometryDataException("glTF minVersion " + minVersion + " is over 2.0");
            }
        }
    }

    /**
     * Splits a version into its major and minor numbers.
     *
     * @param text version such as {@code 2.0}.
     * @return major and minor numbers.
     * @throws GeometryDataException if the text is not a version.
     */
    private static int[] parseVersion(final String text) throws GeometryDataException {
        final var parts = text.split("\\.", -1);
        try {
            final var major = Integer.parseInt(parts[0]);
            final var minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            return new int[]{major, minor};
        } catch (final NumberFormatException e) {
            throw new GeometryDataException("Malformed glTF version " + text, e);
        }
    }

    /**
     * Validates the indices of the buffer views.
     *
     * @throws GeometryDataException if one is out of range.
     */
    private void validateBufferViews() throws GeometryDataException {
        for (var i = 0; i < bufferViews.size(); i++) {
            checkIndex(at(KEY_BUFFER_VIEWS, i) + ".buffer", bufferViews.get(i).buffer(), buffers.size());
        }
    }

    /**
     * Validates the accessors.
     *
     * @throws GeometryDataException if an index is out of range or the data is compressed without fallback.
     */
    private void validateAccessors() throws GeometryDataException {
        for (var i = 0; i < accessors.size(); i++) {
            final var accessor = accessors.get(i);
            final var owner = at(KEY_ACCESSORS, i) + "";
            checkOptionalIndex(field(owner, KEY_BUFFER_VIEW), accessor.bufferView(), bufferViews.size());
            if (accessor.bufferView() >= 0 && isFallbackWithoutData(bufferViews.get(accessor.bufferView()).buffer())) {
                throw compressionError(owner + " refers to the fallback buffer of a meshopt"
                        + " compression, which has no data", meshoptExtension);
            }
            final var sparse = accessor.sparse();
            if (sparse != null) {
                checkIndex(owner + ".sparse.indices.bufferView", sparse.indicesBufferView(), bufferViews.size());
                checkIndex(owner + ".sparse.values.bufferView", sparse.valuesBufferView(), bufferViews.size());
            }
        }
    }

    /**
     * Validates the indices of the textures.
     *
     * @throws GeometryDataException if one is out of range.
     */
    private void validateTextures() throws GeometryDataException {
        for (var i = 0; i < textures.size(); i++) {
            final var texture = textures.get(i);
            checkOptionalIndex(at(KEY_TEXTURES, i) + ".sampler", texture.sampler(), samplers.size());
            checkOptionalIndex(at(KEY_TEXTURES, i) + ".source", texture.source(), images.size());
        }
        for (var i = 0; i < images.size(); i++) {
            checkOptionalIndex(field(at(KEY_IMAGES, i), KEY_BUFFER_VIEW), images.get(i).bufferView(),
                    bufferViews.size());
        }
    }

    /**
     * Validates the textures that the materials refer to.
     *
     * @throws GeometryDataException if one is out of range.
     */
    private void validateMaterials() throws GeometryDataException {
        for (var i = 0; i < materials.size(); i++) {
            final var material = materials.get(i);
            final var owner = at(KEY_MATERIALS, i) + "";
            checkTexture(owner, material.baseColorTexture());
            checkTexture(owner, material.metallicRoughnessTexture());
            checkTexture(owner, material.normalTexture());
            checkTexture(owner, material.occlusionTexture());
            checkTexture(owner, material.emissiveTexture());
            final var glossiness = material.specularGlossiness();
            if (glossiness != null) {
                checkTexture(owner, glossiness.diffuseTexture());
                checkTexture(owner, glossiness.specularGlossinessTexture());
            }
        }
    }

    /**
     * Validates the index of a texture.
     *
     * @param owner description of the material.
     * @param info  texture info, which can be null.
     * @throws GeometryDataException if the index is out of range.
     */
    private void checkTexture(final String owner, final TextureInfo info) throws GeometryDataException {
        if (info != null) {
            checkIndex(owner + " texture", info.index(), textures.size());
        }
    }

    /**
     * Validates the primitives of the meshes.
     *
     * @throws GeometryDataException if an index is out of range or the data is compressed without fallback.
     */
    private void validateMeshes() throws GeometryDataException {
        for (var i = 0; i < meshes.size(); i++) {
            final var primitives = meshes.get(i).primitives();
            for (var j = 0; j < primitives.size(); j++) {
                final var primitive = primitives.get(j);
                final var owner = primitiveAt(i, j) + "";
                for (final var entry : primitive.attributes().entrySet()) {
                    checkIndex(owner + ".attributes." + entry.getKey(), entry.getValue(), accessors.size());
                    checkCompressed(owner, primitive, entry.getValue());
                }
                checkOptionalIndex(owner + ".indices", primitive.indices(), accessors.size());
                if (primitive.indices() >= 0) {
                    checkCompressed(owner, primitive, primitive.indices());
                }
                checkOptionalIndex(owner + ".material", primitive.material(), materials.size());
            }
        }
    }

    /**
     * Checks that an accessor of a Draco primitive has uncompressed data.
     *
     * @param owner     description of the primitive.
     * @param primitive primitive.
     * @param accessor  index of the accessor, which is valid.
     * @throws GeometryDataException if the primitive is compressed and the accessor has no data.
     */
    private void checkCompressed(final String owner, final Primitive primitive, final int accessor)
            throws GeometryDataException {
        final var data = accessors.get(accessor);
        if (primitive.dracoCompressed() && data.bufferView() < 0 && data.sparse() == null) {
            throw compressionError(owner + " is Draco compressed and its accessor " + accessor
                    + " has no uncompressed data", EXT_DRACO);
        }
    }

    /**
     * Validates the indices of the nodes and the scenes.
     *
     * @throws GeometryDataException if one is out of range.
     */
    private void validateNodes() throws GeometryDataException {
        for (var i = 0; i < nodes.size(); i++) {
            final var node = nodes.get(i);
            checkOptionalIndex(at(KEY_NODES, i) + ".mesh", node.mesh(), meshes.size());
            for (final var child : node.children()) {
                checkIndex(at(KEY_NODES, i) + ".children", child, nodes.size());
            }
        }
        for (var i = 0; i < scenes.size(); i++) {
            for (final var node : scenes.get(i).nodes()) {
                checkIndex(at(KEY_SCENES, i) + ".nodes", node, nodes.size());
            }
        }
        if (defaultScene < -1) {
            throw new GeometryDataException("scene " + defaultScene + " is out of range");
        }
        checkOptionalIndex("scene", defaultScene, scenes.size());
    }

    /**
     * Indicates whether a buffer is the fallback of a meshopt compression and has no data, neither in a URI nor in the
     * BIN chunk of a GLB.
     *
     * @param index index of the buffer, which is valid.
     * @return true if it is.
     */
    private boolean isFallbackWithoutData(final int index) {
        final var buffer = buffers.get(index);
        return buffer.meshoptFallback() && buffer.uri() == null && !buffer.isDataUri()
                && (index != 0 || binaryChunkStart < 0);
    }

    /**
     * Describes an element of a top level array.
     *
     * @param array name of the array.
     * @param index index of the element.
     * @return description such as {@code accessors[3]}.
     */
    private static String at(final String array, final int index) {
        return array + "[" + index + "]";
    }

    /**
     * Describes a member of an element.
     *
     * @param owner description of the element.
     * @param key   name of the member.
     * @return description such as {@code accessors[3].bufferView}.
     */
    private static String field(final String owner, final String key) {
        return owner + "." + key;
    }

    /**
     * Describes a primitive of a mesh.
     *
     * @param mesh      index of the mesh.
     * @param primitive index of the primitive in the mesh.
     * @return description such as {@code meshes[1].primitives[0]}.
     */
    private static String primitiveAt(final int mesh, final int primitive) {
        return field(at(KEY_MESHES, mesh), at(KEY_PRIMITIVES, primitive));
    }

    /**
     * Creates the error of a compression that is not supported.
     *
     * @param detail    description of the problem.
     * @param extension name of the extension of the compression.
     * @return exception.
     */
    private static GeometryDataException compressionError(final String detail, final String extension) {
        return new GeometryDataException(detail + ": " + extension + " compression is not supported");
    }

    /**
     * Checks an index that can be absent.
     *
     * @param description description of the index.
     * @param value       value, or -1 if absent.
     * @param size        number of elements that can be referred to.
     * @throws GeometryDataException if the value is out of range.
     */
    private static void checkOptionalIndex(final String description, final int value, final int size)
            throws GeometryDataException {
        if (value != -1) {
            checkIndex(description, value, size);
        }
    }

    /**
     * Checks an index.
     *
     * @param description description of the index.
     * @param value       value.
     * @param size        number of elements that can be referred to.
     * @throws GeometryDataException if the value is out of range.
     */
    private static void checkIndex(final String description, final int value, final int size)
            throws GeometryDataException {
        if (value < 0 || value >= size) {
            throw new GeometryDataException(description + " " + value + " is out of range (" + size + " elements)");
        }
    }

    /**
     * Image, stored in a file, in a {@code data:} URI or in a buffer view.
     *
     * @param uri             URI of an external file as written in the file (percent encoded), or null if there is
     *                        none or it is a {@code data:} URI.
     * @param dataUriPosition position of the {@code data:} URI in the file (see
     *                        {@link GLTFDocument#dataUriParser(long)}), or -1 if it is not one. The data is not
     *                        decoded.
     * @param mimeType        MIME type, or null.
     * @param bufferView      index of the buffer view that holds the image, or -1.
     * @param name            name, or null.
     */
    public record Image(String uri, long dataUriPosition, String mimeType, int bufferView, String name) {

        /**
         * Indicates whether the data is in a {@code data:} URI.
         *
         * @return true if it is.
         */
        boolean isDataUri() {
            return dataUriPosition >= 0;
        }
    }

    /**
     * Sampling of a texture.
     *
     * @param magFilter magnification filter ({@link GLTFFormat#FILTER_NEAREST} or {@link GLTFFormat#FILTER_LINEAR}),
     *                  or 0 if absent.
     * @param minFilter minification filter (a GL constant), or 0 if absent.
     * @param wrapS     wrap mode along S (default {@link GLTFFormat#WRAP_REPEAT}).
     * @param wrapT     wrap mode along T (default {@link GLTFFormat#WRAP_REPEAT}).
     * @param name      name, or null.
     */
    public record Sampler(int magFilter, int minFilter, int wrapS, int wrapT, String name) {
    }

    /**
     * Texture, which is an image sampled in some way.
     *
     * @param sampler index of the sampler, or -1 (default sampling). It is a valid index otherwise.
     * @param source  index of the image, or -1 if absent. It is a valid index otherwise.
     * @param name    name, or null.
     */
    public record Texture(int sampler, int source, String name) {
    }

    /**
     * Transform of the coordinates of a texture ({@code KHR_texture_transform}). Rotation is in radians.
     *
     * @param offsetU  offset along U (default 0).
     * @param offsetV  offset along V (default 0).
     * @param rotation rotation (default 0).
     * @param scaleU   scale along U (default 1).
     * @param scaleV   scale along V (default 1).
     * @param texCoord set of coordinates that overrides the one of the reference, or -1 if absent.
     */
    public record TextureTransform(float offsetU, float offsetV, float rotation, float scaleU, float scaleV,
            int texCoord) {
    }

    /**
     * Reference from a material to a texture.
     *
     * @param index     index of the texture, which is valid.
     * @param texCoord  set of texture coordinates (default 0).
     * @param scale     scale of a normal texture (default 1).
     * @param strength  strength of an occlusion texture (default 1).
     * @param transform transform of the coordinates, or null.
     */
    public record TextureInfo(int index, int texCoord, float scale, float strength, TextureTransform transform) {
    }

    /**
     * Model of specular glossiness ({@code KHR_materials_pbrSpecularGlossiness}).
     *
     * @param diffuseFactor             RGBA diffuse factor (default 1, 1, 1, 1).
     * @param diffuseTexture            diffuse texture, or null.
     * @param specularFactor            RGB specular factor (default 1, 1, 1).
     * @param glossinessFactor          glossiness (default 1).
     * @param specularGlossinessTexture specular (RGB) and glossiness (alpha) texture, or null.
     */
    public record SpecularGlossiness(float[] diffuseFactor, TextureInfo diffuseTexture, float[] specularFactor,
                              float glossinessFactor, TextureInfo specularGlossinessTexture) {
    }

    /**
     * Material. The factors of the metallic roughness model are the ones of {@code pbrMetallicRoughness}.
     *
     * @param name                     name, or null.
     * @param baseColorFactor          RGBA base color (default 1, 1, 1, 1).
     * @param baseColorTexture         base color texture, or null.
     * @param metallicFactor           metallic factor (default 1).
     * @param roughnessFactor          roughness factor (default 1).
     * @param metallicRoughnessTexture texture with roughness in green and metallic in blue, or null.
     * @param normalTexture            normal texture, or null.
     * @param occlusionTexture         occlusion texture, or null.
     * @param emissiveTexture          emissive texture, or null.
     * @param emissiveFactor           RGB emissive factor (default 0, 0, 0).
     * @param emissiveStrength         multiplier of the emission ({@code KHR_materials_emissive_strength}, default
     *                                 1).
     * @param alphaMode                {@link GLTFFormat#ALPHA_OPAQUE} (default), {@link GLTFFormat#ALPHA_MASK} or
     *                                 {@link GLTFFormat#ALPHA_BLEND}, as written in the file.
     * @param alphaCutoff              cutoff of the {@code MASK} mode (default 0.5).
     * @param doubleSided              true if both sides are rendered (default false).
     * @param unlit                    true if the material has {@code KHR_materials_unlit}.
     * @param specularGlossiness       specular glossiness model, or null.
     */
    public record Material(String name, float[] baseColorFactor, TextureInfo baseColorTexture, float metallicFactor,
                    float roughnessFactor, TextureInfo metallicRoughnessTexture, TextureInfo normalTexture,
                    TextureInfo occlusionTexture, TextureInfo emissiveTexture, float[] emissiveFactor,
                    float emissiveStrength, String alphaMode, float alphaCutoff, boolean doubleSided,
                    boolean unlit, SpecularGlossiness specularGlossiness) {
    }

    /**
     * Geometry of a mesh. The accessors are valid indices.
     *
     * @param attributes    accessor of each attribute (for instance {@link GLTFFormat#ATTRIBUTE_POSITION}).
     * @param indices       index of the accessor of the indices, or -1 if the primitive is not indexed.
     * @param material      index of the material, or -1.
     * @param mode          one of the {@code MODE_*} constants of {@link GLTFFormat} (default
     *                      {@link GLTFFormat#MODE_TRIANGLES}).
     * @param dracoCompressed true if it has {@code KHR_draco_mesh_compression} (and the accessors still hold
     *                        uncompressed data, otherwise the file is not accepted).
     */
    public record Primitive(Map<String, Integer> attributes, int indices, int material, int mode,
                     boolean dracoCompressed) {

        /**
         * Constructor. Collections are copied.
         */
        public Primitive {
            attributes = Map.copyOf(attributes);
        }
    }

    /**
     * Mesh.
     *
     * @param name       name, or null.
     * @param primitives primitives, which are copied.
     */
    public record Mesh(String name, List<Primitive> primitives) {

        /**
         * Constructor. Collections are copied.
         */
        public Mesh {
            primitives = List.copyOf(primitives);
        }
    }

    /**
     * Node of the hierarchy. The local matrix is {@code matrix} when it is not null and the composition of the
     * translation, the rotation (quaternion x, y, z, w, not necessarily unit) and the scale otherwise.
     *
     * @param name        name, or null.
     * @param mesh        index of the mesh, or -1.
     * @param children    indices of the children (valid), possibly empty.
     * @param matrix      column-major 4x4 matrix, or null if absent.
     * @param translation translation (default 0, 0, 0).
     * @param rotation    rotation quaternion x, y, z, w (default 0, 0, 0, 1).
     * @param scale       scale (default 1, 1, 1).
     */
    public record Node(String name, int mesh, int[] children, double[] matrix, double[] translation, double[] rotation,
                double[] scale) {
    }

    /**
     * Scene.
     *
     * @param name  name, or null.
     * @param nodes indices of the root nodes (valid), possibly empty.
     */
    public record Scene(String name, int[] nodes) {
    }

    /**
     * Animation. The indices of its samplers and channels are valid.
     *
     * @param name     name, or null.
     * @param samplers samplers, which are copied.
     * @param channels channels, which are copied.
     */
    public record Animation(String name, List<AnimationSampler> samplers, List<AnimationChannel> channels) {

        /**
         * Constructor. Collections are copied.
         */
        public Animation {
            samplers = List.copyOf(samplers);
            channels = List.copyOf(channels);
        }
    }

    /**
     * Keyframes of an animation and the way of interpolating them.
     *
     * @param input         index of the accessor of the times, which is valid.
     * @param output        index of the accessor of the values, which is valid.
     * @param interpolation {@code STEP}, {@code LINEAR} (default) or {@code CUBICSPLINE}.
     */
    public record AnimationSampler(int input, int output, String interpolation) {
    }

    /**
     * Property of a node that a sampler of an animation changes.
     *
     * @param sampler index of the sampler in the animation, which is valid.
     * @param node    index of the node, or -1 if absent. It is a valid index otherwise.
     * @param path    animated property as written in the file, which is not validated.
     * @param pointer JSON pointer of {@code KHR_animation_pointer} as written in the file, which is not validated, or
     *                null if absent.
     */
    public record AnimationChannel(int sampler, int node, String path, String pointer) {

        /**
         * Constructor of a channel without pointer.
         *
         * @param sampler index of the sampler in the animation.
         * @param node    index of the node, or -1.
         * @param path    animated property.
         */
        public AnimationChannel(final int sampler, final int node, final String path) {
            this(sampler, node, path, null);
        }
    }

    /**
     * Camera. Values that are absent, or that do not belong to the type of the camera, are {@code NaN}.
     *
     * @param name        name, or null.
     * @param type        {@code perspective} or {@code orthographic}.
     * @param aspectRatio aspect ratio of a perspective camera.
     * @param yfov        vertical field of view in radians of a perspective camera.
     * @param xmag        horizontal magnification of an orthographic camera.
     * @param ymag        vertical magnification of an orthographic camera.
     * @param znear       distance to the near clipping plane.
     * @param zfar        distance to the far clipping plane.
     */
    public record Camera(String name, String type, double aspectRatio, double yfov, double xmag, double ymag,
                         double znear, double zfar) {
    }

    /**
     * Morph data of a mesh.
     *
     * @param weights     default weights of the morph targets, or null if absent. They are copied.
     * @param targetNames names of the morph targets, or null if absent or not an array of strings. They are copied.
     * @param targets     for each primitive, the accessor (in range) of each attribute of each of its targets, which
     *                    is an empty list for a primitive without targets. It is copied.
     */
    public record MeshMorphs(List<Double> weights, List<String> targetNames,
                             List<List<Map<String, Integer>>> targets) {

        /**
         * Constructor. Collections are copied.
         */
        public MeshMorphs {
            weights = weights != null ? List.copyOf(weights) : null;
            targetNames = targetNames != null ? List.copyOf(targetNames) : null;
            targets = targets.stream().map(primitive -> primitive.stream().map(Map::copyOf).toList()).toList();
        }
    }

    /**
     * Attributes of a node that only matter when it is animated, it holds a camera or its mesh is skinned or has morph
     * targets.
     *
     * @param camera  index of the camera, which is valid, or -1 if absent.
     * @param visible false if {@code KHR_node_visibility} hides the node (default true).
     * @param skin    index of the skin, which is in range, or -1 if absent.
     * @param weights weights of the morph targets of the mesh of the node, or null if absent. They are copied.
     */
    public record NodeAttributes(int camera, boolean visible, int skin, List<Double> weights) {

        /**
         * Constructor. Collections are copied.
         */
        public NodeAttributes {
            weights = weights != null ? List.copyOf(weights) : null;
        }

        /**
         * Constructor of the attributes of a node without morph weights.
         *
         * @param camera  index of the camera, or -1.
         * @param visible false if the node is hidden.
         * @param skin    index of the skin, or -1.
         */
        public NodeAttributes(final int camera, final boolean visible, final int skin) {
            this(camera, visible, skin, null);
        }

        /**
         * Constructor of the attributes of a node without skin nor morph weights.
         *
         * @param camera  index of the camera, or -1.
         * @param visible false if the node is hidden.
         */
        public NodeAttributes(final int camera, final boolean visible) {
            this(camera, visible, -1);
        }
    }

    /**
     * Skin, which deforms a mesh with the transforms of some nodes. Its indices are valid.
     *
     * @param name                name, or null.
     * @param joints              indices of the nodes that are joints, at least one.
     * @param inverseBindMatrices index of the accessor of the inverse bind matrices, or -1 if absent (identity
     *                            matrices).
     * @param skeleton            index of the node that is the root of the skeleton, or -1 if absent.
     */
    public record Skin(String name, int[] joints, int inverseBindMatrices, int skeleton) {
    }

    /**
     * Binary data of the glTF file, which is either external, a {@code data:} URI or the BIN chunk of a GLB.
     *
     * @param byteLength      length in bytes of the data.
     * @param uri             URI of an external file as written in the file (percent encoded), or null if there is
     *                        none or it is a {@code data:} URI. A buffer without any URI refers to the BIN chunk
     *                        of a GLB when it is the first one.
     * @param dataUriPosition position of the {@code data:} URI in the file (see
     *                        {@link GLTFDocument#dataUriParser(long)}), or -1 if it is not one. The data is not
     *                        decoded.
     * @param meshoptFallback true if it is the fallback buffer of a meshopt compression, which usually has no data.
     * @param name            name, or null.
     */
    record Buffer(long byteLength, String uri, long dataUriPosition, boolean meshoptFallback, String name) {

        /**
         * Indicates whether the data is in a {@code data:} URI.
         *
         * @return true if it is.
         */
        boolean isDataUri() {
            return dataUriPosition >= 0;
        }
    }

    /**
     * Slice of a buffer.
     *
     * @param buffer     index of the buffer.
     * @param byteOffset offset in bytes in the buffer (default 0).
     * @param byteLength length in bytes.
     * @param byteStride distance in bytes between elements, or 0 if the elements are tightly packed.
     * @param target     GL target ({@link GLTFFormat#TARGET_ARRAY_BUFFER} or
     *                   {@link GLTFFormat#TARGET_ELEMENT_ARRAY_BUFFER}), or 0 if absent.
     * @param name       name, or null.
     */
    record BufferView(int buffer, long byteOffset, long byteLength, int byteStride, int target, String name) {
    }

    /**
     * Sparse substitution of an accessor: {@code count} elements, at the positions given by the indices, are replaced
     * by the values. The buffer views are valid indices.
     *
     * @param count                number of replaced elements.
     * @param indicesBufferView    index of the buffer view of the indices.
     * @param indicesByteOffset    offset in bytes of the indices in their buffer view (default 0).
     * @param indicesComponentType component type of the indices (unsigned byte, short or int).
     * @param valuesBufferView     index of the buffer view of the values.
     * @param valuesByteOffset     offset in bytes of the values in their buffer view (default 0).
     */
    record Sparse(int count, int indicesBufferView, long indicesByteOffset, int indicesComponentType,
                  int valuesBufferView, long valuesByteOffset) {
    }

    /**
     * Typed view of a buffer view.
     *
     * @param bufferView    index of the buffer view, or -1 if absent (the elements are zeros, before applying the
     *                      sparse substitution).
     * @param byteOffset    offset in bytes in the buffer view (default 0).
     * @param componentType one of the {@code COMPONENT_TYPE_*} constants of {@link GLTFFormat}.
     * @param normalized    true if integers are normalised (default false).
     * @param count         number of elements.
     * @param type          one of the {@code TYPE_*} constants of {@link GLTFFormat} ({@code SCALAR}, {@code VEC2}
     *                      ...), as written in the file.
     * @param min           minimum of each component, or null.
     * @param max           maximum of each component, or null.
     * @param sparse        sparse substitution, or null.
     * @param name          name, or null.
     */
    record Accessor(int bufferView, long byteOffset, int componentType, boolean normalized, long count, String type,
                    float[] min, float[] max, Sparse sparse, String name) {
    }

    /**
     * Function that parses one element of an array.
     *
     * @param <T> type of the element.
     */
    @FunctionalInterface
    private interface ElementReader<T> {

        /**
         * Parses an element.
         *
         * @param parser parser positioned at the element.
         * @param index  index of the element.
         * @return element.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the JSON is malformed.
         */
        T read(JsonParser parser, int index) throws IOException, GeometryDataException;
    }

    /**
     * Target of a channel of an animation, used while it is parsed.
     *
     * @param node    index of the node, or -1.
     * @param path    animated property.
     * @param pointer pointer of {@code KHR_animation_pointer}, or null.
     */
    private record ChannelTarget(int node, String path, String pointer) {
    }

    /**
     * Members of a camera, used while it is parsed.
     *
     * @param name                 name, or null.
     * @param type                 type, or null.
     * @param perspectivePosition  position of the value of the perspective object, or -1.
     * @param orthographicPosition position of the value of the orthographic object, or -1.
     */
    private record CameraEntry(String name, String type, long perspectivePosition, long orthographicPosition) {
    }

    /**
     * Mutable values of a material while it is parsed.
     */
    private static final class MaterialBuilder {

        /**
         * Name.
         */
        private String name;

        /**
         * Base color.
         */
        private float[] baseColorFactor = {1, 1, 1, 1};

        /**
         * Base color texture.
         */
        private TextureInfo baseColorTexture;

        /**
         * Metallic factor.
         */
        private float metallicFactor = 1;

        /**
         * Roughness factor.
         */
        private float roughnessFactor = 1;

        /**
         * Metallic roughness texture.
         */
        private TextureInfo metallicRoughnessTexture;

        /**
         * Normal texture.
         */
        private TextureInfo normalTexture;

        /**
         * Occlusion texture.
         */
        private TextureInfo occlusionTexture;

        /**
         * Emissive texture.
         */
        private TextureInfo emissiveTexture;

        /**
         * Emissive factor.
         */
        private float[] emissiveFactor = {0, 0, 0};

        /**
         * Emissive strength.
         */
        private float emissiveStrength = 1;

        /**
         * Alpha mode.
         */
        private String alphaMode = ALPHA_OPAQUE;

        /**
         * Alpha cutoff.
         */
        private float alphaCutoff = DEFAULT_ALPHA_CUTOFF;

        /**
         * Double sided flag.
         */
        private boolean doubleSided;

        /**
         * Unlit flag.
         */
        private boolean unlit;

        /**
         * Specular glossiness model.
         */
        private SpecularGlossiness specularGlossiness;

        /**
         * Creates the material.
         *
         * @return material.
         */
        private Material build() {
            return new Material(name, baseColorFactor, baseColorTexture, metallicFactor, roughnessFactor,
                    metallicRoughnessTexture, normalTexture, occlusionTexture, emissiveTexture, emissiveFactor,
                    emissiveStrength, alphaMode, alphaCutoff, doubleSided, unlit, specularGlossiness);
        }
    }
}
