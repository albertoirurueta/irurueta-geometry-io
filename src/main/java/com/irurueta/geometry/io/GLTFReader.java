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
package com.irurueta.geometry.io;

import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.ImageSize;
import com.irurueta.geometry.io.internal.core.JointPalette;
import com.irurueta.geometry.io.internal.gltf.GLTFAnimationReader;
import com.irurueta.geometry.io.internal.gltf.GLTFBuffers;
import com.irurueta.geometry.io.internal.gltf.GLTFCameraDecoder;
import com.irurueta.geometry.io.internal.gltf.GLTFDocument;
import com.irurueta.geometry.io.internal.gltf.GLTFFormat;
import com.irurueta.geometry.io.internal.gltf.GLTFMaterialDecoder;
import com.irurueta.geometry.io.internal.gltf.GLTFMorphReader;
import com.irurueta.geometry.io.internal.gltf.GLTFPrimitiveReader;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import com.irurueta.geometry.io.internal.gltf.GLTFSkinReader;
import com.irurueta.geometry.io.internal.json.JsonHeadScanner;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Reads a glTF 2.0 file, either a {@code .gltf} (JSON text) or a {@code .glb} (binary container). Core glTF 2.0 is
 * read, with the buffers in the BIN chunk, in external files or in {@code data:} URIs, the node hierarchy, the
 * {@code KHR_materials_*} extensions that {@link Material} can hold and {@code KHR_texture_transform}. Animations,
 * cameras, node visibility ({@code KHR_node_visibility}, {@code KHR_animation_pointer}), skins and morph targets are
 * read when animated reading is enabled. Draco and meshopt compression and lights are not read, and remote images and
 * buffers are not downloaded. Files that require an extension that is not supported are rejected with a clear error.
 * <p>
 * By default the node hierarchy is flattened: transforms are applied to the data, so the chunks that are returned have
 * no transform and no node. When animated reading is enabled with {@link #setAnimationEnabled(boolean)}, the hierarchy
 * is given by {@link #getScene()} and the chunks keep the coordinates of their mesh, as described in
 * {@link AnimatableReader}. A file without nodes gives a scene with a root node for each mesh.
 * <p>
 * The scene of an animated reading also has the animations of the file, one {@link Animation} for each one, in order
 * and with its name (see {@link Scene#getAnimations()}). The translation, rotation and scale of nodes are read, with
 * the {@code STEP}, {@code LINEAR} and {@code CUBICSPLINE} interpolations. Times are in seconds, angles in radians,
 * quaternions are (a, b, c, d), scalar first, and matrices are column-major. The tangents of {@code CUBICSPLINE} are
 * derivatives per second. Signs of consecutive quaternions are aligned, which only differs from strict glTF for cubic
 * rotations whose consecutive keyframes have a negative dot product.
 * <p>
 * Channels with the path {@code pointer} ({@code KHR_animation_pointer}) are read when they point to one of these
 * properties: {@code /nodes/{i}/translation}, {@code rotation}, {@code scale} and
 * {@code extensions/KHR_node_visibility/visible}; {@code /materials/{i}/pbrMetallicRoughness/baseColorFactor} (not
 * in materials with {@code KHR_materials_pbrSpecularGlossiness}) and {@code emissiveFactor} (multiplied by the
 * emissive strength); {@code /cameras/{i}/perspective/yfov}, {@code aspectRatio}, {@code znear} and {@code zfar};
 * and {@code /cameras/{i}/orthographic/xmag}, {@code ymag}, {@code znear} and {@code zfar}. An {@code aspectRatio}
 * or a {@code zfar} can only be animated when the camera defines it. Other pointers, those to the morph weights of a
 * node or a mesh included, are skipped and the rest of the file is read. Channels with the path {@code weights} animate
 * the morph weights of a node. Those whose node has no morph targets, a {@code pointer} path without a pointer, other
 * paths without a node, or whose node is not reached by the scene, are also skipped, so an animation can have no
 * channels. Any other error of an animation makes {@link #read()} fail with a {@link GeometryDataException}.
 * Keyframes are held in the heap, about twice their size in {@code double}, whatever the size of the chunks.
 * <p>
 * The scene also has the cameras of the file (see {@link Scene#getCameras()}), in order, with the camera and the
 * visibility of each node, and the materials (see {@link Scene#getMaterials()}), which are the instances that the
 * chunks share: a renderer gets the index of the material of a chunk, to ask a {@link ScenePose} for its animated
 * colours, with {@code scene.getMaterialIndex(chunk.getMaterial())}. Animations never change a {@link Material}.
 * Hidden nodes still give their chunks, so a renderer must skip those whose node is hidden, as given by
 * {@link ScenePose#isGlobalVisible(int)}. A camera that is not valid makes {@link #read()} fail with a
 * {@link GeometryDataException}. When animated reading is disabled, animations, cameras, visibility, skins and morph
 * targets are not parsed, so a file where they are wrong is still read.
 * <p>
 * The scene of an animated reading also has the skins that the meshes of its nodes use (see {@link Scene#getSkins()});
 * the other skins of the file are not read, because their joints may belong to another scene. A chunk of a primitive
 * with {@code JOINTS_n} and {@code WEIGHTS_n} placed by a node with a skin has that skin and
 * {@link #getInfluencesPerVertex()} influences per vertex, taken from all the pairs of attributes (see
 * {@link AnimatableReader}). The transform of the node of a skinned chunk is kept, as for the other chunks, but glTF
 * says that it must be ignored: the joint matrices of {@link ScenePose#getJointMatrices(SceneSkin, float[], int)} go
 * from the space of the mesh to the space of the scene. A primitive without {@code JOINTS_0} and {@code WEIGHTS_0}
 * placed by a node with a skin gives a rigid chunk, and so does a primitive that has them placed by a node without
 * skin. {@link #read()} fails with a {@link GeometryDataException} when a used skin is not valid or has a joint that
 * the scene does not reach. {@link DataChunkIterator#next()} fails with it when a primitive placed with a skin has a
 * {@code JOINTS_n} without its {@code WEIGHTS_n} (or the opposite), an accessor of them that is not valid, or a joint
 * with a positive weight that is not in the skin.
 * <p>
 * In an animated reading, the chunks of a primitive with morph targets have them (see
 * {@link DataChunk#getMorphTargets()}), with the deltas of the positions and of the normals as they are stored in the
 * file, also when they are quantised or in sparse accessors. The weights belong to the node: they are the
 * {@code weights} of the node, else those of its mesh, else zeros, and they are the rest weights of the node in the
 * scene and the default weights of the targets of its chunks. Targets are named after {@code extras.targetNames} of
 * the mesh when it has one name for each target, and otherwise they have no name. {@code TANGENT} and any other
 * attribute of a target are skipped, and a target without deltas of positions nor normals is kept without deltas, so
 * that the weights keep their positions. Deltas of normals are ignored in a primitive without normals. The vertices,
 * normals and bounding box of a chunk are those of the base shape. Writers do not write morph targets.
 * <p>
 * {@link #read()} fails with a {@link GeometryDataException} when the primitives of a mesh have different numbers of
 * targets, when a mesh or a node does not have one finite weight for each target, or when an attribute of a target
 * refers to an accessor that does not exist. {@link DataChunkIterator#next()} fails with it when an accessor of deltas
 * is not valid, for instance when it is not a {@code VEC3} with an element for each vertex, or when a delta of a
 * position is not finite. A delta of a normal that is not finite becomes 0, and normals are reported as repaired.
 * <p>
 * The structure of the document (not its data) is read when {@link #read()} is called: materials are converted, so
 * chunks share their material instances, and the images used by the materials are delivered to the listener (when it
 * is a {@link GLTFReaderListener}). Each call to {@link DataChunkIterator#next()} returns a chunk for a primitive
 * of a mesh placed by a node, in depth-first order, so memory depends on the largest primitive and not on the size of
 * the file (by default chunks have no limit of vertices; set one with {@link #setMaxVerticesInChunk(int)} to bound the
 * memory of large primitives). The deltas of the morph targets are in the heap with their chunk, so its memory also
 * grows with the number of targets: it is proportional to the vertices of the chunk times its targets. Progress is
 * notified with the vertices returned over the total.
 * <p>
 * Chunks follow the conventions of the library: V of the texture coordinates is flipped, normalised integer colours
 * become sRGB from 0 to 255 and float colours stay linear, attributes that start with an underscore lose it, strips,
 * fans and loops become triangles and lines, and indices are checked (see {@link GLTFPrimitiveReader}). Data that
 * the specification forbids is replaced by valid values, and a writer reports the feature as lost.
 * <p>
 * When a primitive has more vertices than {@link #getMaxVerticesInChunk()}, its data is copied by blocks to a temporary
 * file and a {@link ChunkSplitter} returns it in several chunks, as {@link BinaryReader} does, whatever the mode of
 * the primitive. The file is reused by every primitive and deleted when the reading ends, when it fails, and when
 * {@link #close()} is called or the reading is abandoned. So are the files where the {@code data:} URIs are decoded.
 * File accesses to the buffers are mapped out of the heap (see {@link #setFileSizeLimitToKeepInMemory(long)}).
 * <p>
 * The joints of the skinned chunks of an animated reading can be limited with {@link #setMaxJointsInChunk(int)}, as
 * described in {@link AnimatableReader}. A primitive that fits the limit of vertices is read in the heap and given its
 * joint palette there; only when it uses more joints than the limit is it copied to the temporary file, so it is read
 * twice, and the {@link ChunkSplitter} divides it so that each chunk respects both limits.
 * <p>
 * The reader is unlocked when the last chunk has been read or when any step fails, so {@link #read()} can be called
 * again afterwards.
 */
public class GLTFReader extends GeometryReader implements AnimatableReader {

    /**
     * Number of leading bytes of a file that are inspected to detect a glTF file.
     */
    static final int HEAD_SIZE = JsonHeadScanner.HEAD_SIZE;

    /**
     * Size of the blocks in which images are copied.
     */
    private static final int COPY_BLOCK_SIZE = 64 * 1024;

    /**
     * Last progress notified while reading. Progress never goes back.
     */
    private float lastProgress;

    /**
     * Document that is being read, or null if no reading has started.
     */
    private GLTFDocument document;

    /**
     * Source of the data of the buffers, or null if no reading has started.
     */
    private GLTFBuffers buffers;

    /**
     * Reader of the primitives, or null if no reading has started.
     */
    private GLTFPrimitiveReader primitiveReader;

    /**
     * Temporary file where the primitives that exceed the limit of vertices, or the limit of joints, are copied, or
     * null if no reading has started.
     */
    private ChunkStaging staging;

    /**
     * Materials of the document, in order.
     */
    private List<Material> materials = List.of();

    /**
     * Features whose invalid data has been repaired.
     */
    private final Set<GeometryFeature> repairedFeatures = EnumSet.noneOf(GeometryFeature.class);

    /**
     * External files read by the reading in progress, or null if it has not started.
     */
    private List<File> externalFiles;

    /**
     * File name of the image that is being delivered to the listener, or null if it has none.
     */
    private String textureFileName;

    /**
     * Whether the hierarchy of the file is kept instead of being flattened.
     */
    private boolean animationEnabled;

    /**
     * Scene of the last reading, or null if animated reading is not enabled or no file has been read.
     */
    private Scene scene;

    /**
     * Number of influences of each vertex of a skinned chunk.
     */
    private int influencesPerVertex = DataChunk.DEFAULT_INFLUENCES_PER_VERTEX;

    /**
     * Maximum number of joints of a skinned chunk, or {@link #UNLIMITED_JOINTS}.
     */
    private int maxJointsInChunk = UNLIMITED_JOINTS;

    /**
     * Skin of each node of the document, null for the nodes without one. It is empty when animated reading is not
     * enabled, the file has no nodes or no reading is in progress.
     */
    private List<SceneSkin> nodeSkins = List.of();

    /**
     * Morph targets of the primitives placed by the nodes, or null when animated reading is not enabled or no reading
     * is in progress.
     */
    private GLTFMorphReader.Result morphs;

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     */
    public GLTFReader() {
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param f file to be read.
     * @throws IOException if an I/O error occurs.
     */
    public GLTFReader(final File f) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param listener listener to be notified of reading progress.
     */
    public GLTFReader(final GeometryReaderListener listener) {
        super(listener);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param f        file to be read.
     * @param listener listener to be notified of reading progress.
     * @throws IOException if an I/O error occurs.
     */
    public GLTFReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * If reader is ready to start reading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start reading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns the mesh format of this reader.
     *
     * @return {@link GeometryFormat#GLTF}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.GLTF;
    }

    /**
     * Determines if the file looks like a glTF file: it starts with the magic of a {@code .glb}, or, after white space
     * and an optional byte order mark, it has a JSON object with the member {@code asset} that has a {@code version},
     * within the first {@value #HEAD_SIZE} bytes. The rest of the document is not validated until {@link #read()}.
     * Reading starts at the beginning of the file, so this method can be followed by {@link #read()}.
     *
     * @return true if file looks like a glTF file, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();

        final var head = new byte[(int) Math.min(HEAD_SIZE, file.length())];
        fileAccess.seek(0);
        var length = 0;
        while (length < head.length) {
            final var n = fileAccess.read(head, length, head.length - length);
            if (n <= 0) {
                break;
            }
            length += n;
        }
        fileAccess.seek(0);
        return GLTFFormat.isGlbHead(head, length) || GLTFFormat.isGltfHead(head, length);
    }

    /**
     * Starts the reading process of provided file.
     * This method returns a DataChunkIterator to start the iterative process to
     * read a file in small chunks of data.
     *
     * @return a reader iterator to read the file in a step-by-step process.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();
        lastProgress = 0.0f;

        // do not leave this reader locked if file cannot be read
        final var iterator = readReleasingLockOnFailure(this::startReading);
        if (!iterator.hasNext()) {
            // a file without geometry ends at once
            iterator.finish();
        }
        return iterator;
    }

    /**
     * Closes the file provided to this reader, and deletes the temporary files, if any.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        releaseResources();
        super.close();
    }

    /**
     * Indicates whether animated reading is enabled. It is false by default.
     *
     * @return true if the hierarchy of the file is kept, false if it is flattened.
     */
    @Override
    public boolean isAnimationEnabled() {
        return animationEnabled;
    }

    /**
     * Enables or disables animated reading. Disabling it also discards the scene of the last reading.
     *
     * @param animationEnabled true to keep the hierarchy of the file, false to flatten it.
     * @throws LockedException if a reading is in progress.
     */
    @Override
    public void setAnimationEnabled(final boolean animationEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.animationEnabled = animationEnabled;
        if (!animationEnabled) {
            scene = null;
        }
    }

    /**
     * Gets the scene of the file, which is available when {@link #read()} returns.
     *
     * @return scene of the last file that has been read, or null if animated reading is not enabled or no file has been
     * read successfully.
     * @see AnimatableReader#getScene()
     */
    @Override
    public Scene getScene() {
        return scene;
    }

    /**
     * Gets the number of joint influences that each vertex of a skinned chunk has. It is 4 by default.
     *
     * @return number of influences of each vertex, at least 1.
     * @see AnimatableReader#getInfluencesPerVertex()
     */
    @Override
    public int getInfluencesPerVertex() {
        return influencesPerVertex;
    }

    /**
     * Sets the number of joint influences that each vertex of a skinned chunk has, which is only used in animated
     * reading.
     *
     * @param influences number of influences of each vertex, at least 1.
     * @throws LockedException          if a reading is in progress.
     * @throws IllegalArgumentException if the number is less than 1, or if there is a limit of joints and it is less
     *                                  than 3 times the number.
     * @see AnimatableReader#setInfluencesPerVertex(int)
     */
    @Override
    public void setInfluencesPerVertex(final int influences) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (influences < DataChunk.MIN_INFLUENCES_PER_VERTEX) {
            throw new IllegalArgumentException("A vertex needs at least one influence: " + influences);
        }
        checkJointLimit(maxJointsInChunk, influences);
        influencesPerVertex = influences;
    }

    /**
     * Gets the maximum number of joints that a skinned chunk uses.
     *
     * @return maximum number of joints of a chunk, or {@link #UNLIMITED_JOINTS}, which is the default.
     * @see AnimatableReader#getMaxJointsInChunk()
     */
    @Override
    public int getMaxJointsInChunk() {
        return maxJointsInChunk;
    }

    /**
     * Sets the maximum number of joints that a skinned chunk uses, which is only used in animated reading.
     *
     * @param maxJoints maximum number of joints of a chunk, or {@link #UNLIMITED_JOINTS}.
     * @throws LockedException          if a reading is in progress.
     * @throws IllegalArgumentException if the limit is less than 3 times the number of influences of each vertex.
     * @see AnimatableReader#setMaxJointsInChunk(int)
     */
    @Override
    public void setMaxJointsInChunk(final int maxJoints) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        checkJointLimit(maxJoints, influencesPerVertex);
        maxJointsInChunk = maxJoints;
    }

    /**
     * Gets the temporary files that exist: the one where the primitives that exceed the limit of vertices, or the limit
     * of joints, are copied and the ones where {@code data:} URIs are decoded.
     *
     * @return paths of the files, which is empty after the reading ends, fails, is abandoned or the reader is closed.
     */
    List<Path> getTemporaryPaths() {
        final var result = new ArrayList<Path>();
        if (staging != null && staging.getPath() != null) {
            result.add(staging.getPath());
        }
        if (buffers != null) {
            result.addAll(buffers.getTemporaryPaths());
        }
        return result;
    }

    /**
     * Gets the features whose invalid data was replaced while reading.
     *
     * @return features.
     */
    @Override
    Set<GeometryFeature> getRepairedFeatures() {
        return EnumSet.copyOf(repairedFeatures);
    }

    /**
     * Gets the file name of the image that is being delivered to the listener, which is the one of the textures of the
     * materials that use it, so that a writer can relate them.
     *
     * @return file name, or null if the image is stored in the glTF file or no image is being delivered.
     */
    String getTextureFileName() {
        return textureFileName;
    }

    /**
     * Indicates whether a file is one of the external buffers of the glTF file. While reading, the buffers that
     * have been found are used. Otherwise the file is inspected, which is cheap because only its JSON is read.
     *
     * @param output file to be checked, which exists.
     * @return true if it is an external buffer of the file.
     * @throws IOException if files cannot be compared.
     */
    @Override
    boolean readsFile(final File output) throws IOException {
        if (!hasFile()) {
            return false;
        }
        var files = externalFiles;
        if (files == null) {
            try (var inspected = createFileAccess(file)) {
                files = GLTFBuffers.externalBufferFiles(GLTFDocument.open(inspected, file.length()), file);
            } catch (final GeometryDataException e) {
                // an invalid file will fail while reading
                return false;
            }
        }
        for (final var candidate : files) {
            if (Files.isSameFile(candidate.toPath(), output.toPath())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Abandons the reading process, if any, deleting the temporary files.
     */
    @Override
    void abandonReading() {
        releaseResources();
        super.abandonReading();
    }

    /**
     * Reads the structure and the materials, delivers the images and creates the iterator.
     *
     * @return iterator over the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    private GLTFReaderIterator startReading() throws IOException, GeometryDataException {
        releaseResources();
        repairedFeatures.clear();
        scene = null;
        try {
            document = GLTFDocument.open(fileAccess, file.length());
            buffers = new GLTFBuffers(document, file, this::createFileAccess);
            externalFiles = GLTFBuffers.externalBufferFiles(document, file);
            primitiveReader = new GLTFPrimitiveReader(document, buffers, repairedFeatures);
            staging = new ChunkStaging();
            materials = readMaterials();
            deliverImages();
            final var nodes = sceneNodes();
            final var meshes = sceneMeshes();
            final var roots = sceneRoots();
            final var instances = flattenScene(nodes, meshes, roots);
            final var hierarchy = animationEnabled ? animatedHierarchy(nodes, meshes, roots) : null;
            final var iterator = new GLTFReaderIterator(instances, hierarchy, createRestartingIteratorListener());
            scene = hierarchy != null ? hierarchy.scene() : null;
            return iterator;
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            releaseResources();
            throw e;
        }
    }

    /**
     * Converts the materials of the document.
     *
     * @return materials, in order.
     * @throws GeometryDataException if a material refers to something that does not exist.
     */
    private List<Material> readMaterials() throws GeometryDataException {
        final var images = new ArrayList<GLTFMaterialDecoder.Image>();
        for (final var image : document.getImages()) {
            images.add(new GLTFMaterialDecoder.Image(image.uri()));
        }
        final var samplers = new ArrayList<GLTFMaterialDecoder.Sampler>();
        for (final var sampler : document.getSamplers()) {
            samplers.add(new GLTFMaterialDecoder.Sampler(sampler.wrapS(), sampler.wrapT()));
        }
        final var textures = new ArrayList<GLTFMaterialDecoder.TextureData>();
        for (final var texture : document.getTextures()) {
            textures.add(new GLTFMaterialDecoder.TextureData(texture.source(), texture.sampler()));
        }
        final var materialDecoder = new GLTFMaterialDecoder(images, samplers, textures);
        final var result = new ArrayList<Material>();
        for (final var material : document.getMaterials()) {
            result.add(materialDecoder.read(materialData(material)));
        }
        return result;
    }

    /**
     * Delivers to the listener the images used by the materials, each one once and in the order of the document. An
     * image that is not in the file is not delivered. If the listener is not a {@link GLTFReaderListener}, images are
     * not delivered.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image cannot be read or the listener rejects it.
     */
    private void deliverImages() throws IOException, GeometryDataException {
        if (!(listener instanceof final GLTFReaderListener gltfListener)) {
            return;
        }
        try {
            for (final var imageIndex : usedImages()) {
                final var image = document.getImages().get(imageIndex);
                final var source = buffers.image(image);
                if (source != null) {
                    textureFileName = GLTFMaterialDecoder.fileNameOf(image.uri());
                    deliverImage(gltfListener, imageIndex, source);
                }
                buffers.releaseImages();
            }
        } finally {
            textureFileName = null;
            buffers.releaseImages();
        }
    }

    /**
     * Delivers an image.
     *
     * @param gltfListener listener.
     * @param imageIndex   index of the image.
     * @param source       bytes of the image.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the listener rejects the image.
     */
    private void deliverImage(final GLTFReaderListener gltfListener, final int imageIndex,
                              final GLTFBuffers.Source source) throws IOException, GeometryDataException {
        final int[] size;
        try (var input = new GLTFBuffers.RangeInputStream(source)) {
            size = ImageSize.read(input);
        }
        final var textureFile = gltfListener.onTextureReceived(this, imageIndex, size[0], size[1]);
        if (textureFile == null) {
            return;
        }
        try (var out = Files.newOutputStream(textureFile.toPath())) {
            final var block = new byte[COPY_BLOCK_SIZE];
            var copied = 0L;
            while (copied < source.length()) {
                final var n = (int) Math.min(block.length, source.length() - copied);
                source.fileAccess().seek(source.start() + copied);
                final var read = source.fileAccess().read(block, 0, n);
                if (read <= 0) {
                    throw new IOException("Unexpected end of an image");
                }
                out.write(block, 0, read);
                copied += read;
            }
        }
        if (!gltfListener.onTextureDataAvailable(this, textureFile, imageIndex, size[0], size[1])) {
            throw new GeometryDataException();
        }
    }

    /**
     * Finds the images that the textures of the materials use.
     *
     * @return indices of the images, in increasing order.
     */
    private Set<Integer> usedImages() {
        final var result = new TreeSet<Integer>();
        for (final var material : document.getMaterials()) {
            final var infos = new ArrayList<GLTFDocument.TextureInfo>(Arrays.asList(material.baseColorTexture(),
                    material.metallicRoughnessTexture(), material.normalTexture(), material.occlusionTexture(),
                    material.emissiveTexture()));
            if (material.specularGlossiness() != null) {
                infos.add(material.specularGlossiness().diffuseTexture());
                infos.add(material.specularGlossiness().specularGlossinessTexture());
            }
            for (final var info : infos) {
                if (info != null) {
                    final var source = document.getTextures().get(info.index()).source();
                    if (source >= 0) {
                        result.add(source);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Converts the nodes of the document.
     *
     * @return nodes, as the scene expects them.
     * @throws GeometryDataException if a node is not valid.
     */
    private List<GLTFScene.Node> sceneNodes() throws GeometryDataException {
        final var result = new ArrayList<GLTFScene.Node>();
        for (final var node : document.getNodes()) {
            result.add(new GLTFScene.Node(node.name(), node.mesh(), node.children(), node.matrix(),
                    node.translation(), node.rotation(), node.scale()));
        }
        return result;
    }

    /**
     * Converts the meshes of the document.
     *
     * @return meshes, as the scene expects them.
     */
    private List<GLTFScene.Mesh> sceneMeshes() {
        final var result = new ArrayList<GLTFScene.Mesh>();
        for (final var mesh : document.getMeshes()) {
            result.add(new GLTFScene.Mesh(mesh.name(), mesh.primitives().size()));
        }
        return result;
    }

    /**
     * Gets the root nodes of the scenes of the document.
     *
     * @return root nodes of each scene.
     */
    private List<int[]> sceneRoots() {
        final var result = new ArrayList<int[]>();
        for (final var documentScene : document.getScenes()) {
            result.add(documentScene.nodes());
        }
        return result;
    }

    /**
     * Flattens the nodes of the default scene.
     *
     * @param nodes  nodes of the document.
     * @param meshes meshes of the document.
     * @param roots  root nodes of each scene.
     * @return the primitives to be returned, with their global matrices.
     * @throws GeometryDataException if the hierarchy is not valid.
     */
    private List<GLTFScene.Instance> flattenScene(
            final List<GLTFScene.Node> nodes, final List<GLTFScene.Mesh> meshes, final List<int[]> roots)
            throws GeometryDataException {
        // primitives without vertices have nothing to return
        final var result = new ArrayList<GLTFScene.Instance>();
        for (final var instance : GLTFScene.flatten(nodes, meshes, roots, document.getDefaultScene())) {
            final var primitive = primitiveOf(instance);
            if (primitiveReader.vertexCount(primitive) > 0) {
                result.add(instance);
            }
        }
        return result;
    }

    /**
     * Gets the hierarchy of the default scene, whose scene has the cameras, the node attributes, the materials, the
     * morph weights, the skins and the animations of the document. The contents are added first, so that animations can
     * refer to them. It also keeps the skin of each node and the morph targets of its primitives.
     *
     * @param nodes  nodes of the document.
     * @param meshes meshes of the document.
     * @param roots  root nodes of each scene.
     * @return hierarchy of the scene.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the hierarchy, a camera, a node, the morph targets or weights of a
     *                               mesh or a node, a used skin or an animation is not valid.
     */
    private GLTFScene.Hierarchy animatedHierarchy(
            final List<GLTFScene.Node> nodes, final List<GLTFScene.Mesh> meshes, final List<int[]> roots)
            throws IOException, GeometryDataException {
        final var cameras = GLTFCameraDecoder.decode(document.readCameras());
        final var attributes = document.readNodeAttributes();
        final var contents = GLTFScene.hierarchy(nodes, meshes, roots, document.getDefaultScene())
                .withContents(cameras, attributes, materials);
        morphs = new GLTFMorphReader(document, document.readMeshMorphs(), attributes).read(contents.sceneNodes());
        // the weights go before the animations, whose channels of weights need their number
        final var weighted = contents.withMorphWeights(morphs.weights());
        final var skins = new GLTFSkinReader(document, buffers, weighted).read(attributes);
        nodeSkins = attributes.stream()
                .map(node -> node.skin() < 0 ? null : skins.get(node.skin()))
                .toList();
        final var hierarchy = weighted.withSkins(skins);
        return hierarchy.withAnimations(new GLTFAnimationReader(document, buffers, hierarchy).read());
    }

    /**
     * Gets the primitive of an instance.
     *
     * @param instance instance of a primitive.
     * @return primitive of the document.
     */
    private GLTFDocument.Primitive primitiveOf(final GLTFScene.Instance instance) {
        return document.getMeshes().get(instance.mesh()).primitives().get(instance.primitive());
    }

    /**
     * Releases the temporary files and the file accesses that this reader has created, but not the one of the file.
     */
    private void releaseResources() {
        if (staging != null) {
            staging.close();
            staging = null;
        }
        if (buffers != null) {
            buffers.close();
            buffers = null;
        }
        primitiveReader = null;
        document = null;
        materials = List.of();
        nodeSkins = List.of();
        morphs = null;
        externalFiles = null;
    }

    /**
     * Notifies the listener of the progress of the reading, which never goes back.
     *
     * @param progress progress, between 0 and 1.
     */
    private void notifyProgress(final float progress) {
        lastProgress = Math.max(lastProgress, progress);
        if (listener != null) {
            listener.onReadProgressChange(this, lastProgress);
        }
    }

    /**
     * Checks that a limit of joints can hold the joints of a triangle.
     *
     * @param maxJoints  limit of joints, or {@link #UNLIMITED_JOINTS}, which is always valid.
     * @param influences number of influences of each vertex.
     * @throws IllegalArgumentException if the limit is less than 3 times the number of influences.
     */
    private static void checkJointLimit(final int maxJoints, final int influences) {
        if (maxJoints != UNLIMITED_JOINTS && maxJoints < (long) ChunkSplitter.TRIANGLE_SIZE * influences) {
            throw new IllegalArgumentException(
                    "A triangle with " + influences + " influences per vertex does not fit in joints: " + maxJoints);
        }
    }

    /**
     * Converts the values of a vector to a list.
     *
     * @param values values, or null.
     * @return list, or null.
     */
    private static List<Float> toList(final float[] values) {
        if (values == null) {
            return null;
        }
        final var result = new ArrayList<Float>(values.length);
        for (final var value : values) {
            result.add(value);
        }
        return result;
    }

    /**
     * Converts a reference to a texture.
     *
     * @param info reference, or null.
     * @return the reference as the material decoder expects it, or null.
     */
    private static GLTFMaterialDecoder.TextureInfo textureInfo(final GLTFDocument.TextureInfo info) {
        if (info == null) {
            return null;
        }
        final var transform = info.transform();
        return new GLTFMaterialDecoder.TextureInfo(info.index(), info.texCoord(), transform == null ? null
                : new GLTFMaterialDecoder.TextureTransform(transform.offsetU(), transform.offsetV(),
                transform.scaleU(), transform.scaleV(), transform.texCoord()));
    }

    /**
     * Converts a material.
     *
     * @param material material of the document.
     * @return the material as the material decoder expects it.
     */
    private static GLTFMaterialDecoder.MaterialData materialData(final GLTFDocument.Material material) {
        final var glossiness = material.specularGlossiness();
        return new GLTFMaterialDecoder.MaterialData(toList(material.baseColorFactor()),
                textureInfo(material.baseColorTexture()), material.metallicFactor(), material.roughnessFactor(),
                textureInfo(material.metallicRoughnessTexture()), textureInfo(material.normalTexture()),
                textureInfo(material.occlusionTexture()), textureInfo(material.emissiveTexture()),
                toList(material.emissiveFactor()), material.alphaMode(), material.alphaCutoff(),
                material.doubleSided(), material.emissiveStrength(), material.unlit(),
                glossiness == null ? null : new GLTFMaterialDecoder.SpecularGlossiness(
                        toList(glossiness.diffuseFactor()), textureInfo(glossiness.diffuseTexture()),
                        toList(glossiness.specularFactor()), glossiness.glossinessFactor(),
                        textureInfo(glossiness.specularGlossinessTexture())));
    }

    /**
     * Reader iterator in charge of returning the chunks of a document, one by one and in order.
     */
    private class GLTFReaderIterator implements DataChunkIterator {

        /**
         * Primitives to be returned.
         */
        private final List<GLTFScene.Instance> instances;

        /**
         * Hierarchy of the scene, or null if it is flattened.
         */
        private final GLTFScene.Hierarchy hierarchy;

        /**
         * Listener to be notified when all chunks have been read.
         */
        private final DataChunkIteratorListener iteratorListener;

        /**
         * Number of vertices of all the primitives.
         */
        private final double totalVertices;

        /**
         * Index of the next primitive.
         */
        private int next;

        /**
         * Number of vertices of the primitives that have been completely returned.
         */
        private double returnedVertices;

        /**
         * Splitter of the staged primitive that is being returned in several chunks, or null.
         */
        private ChunkSplitter splitter;

        /**
         * Number of vertices of the primitive that is being split.
         */
        private long splitVertices;

        /**
         * Node of the asset (or mesh, when there are no nodes) of the primitive that is being split.
         */
        private int splitNode;

        /**
         * Skin of the primitive that is being split, or null.
         */
        private SceneSkin splitSkin;

        /**
         * Constructor.
         *
         * @param instances        primitives to be returned.
         * @param hierarchy        hierarchy of the scene, or null to flatten it.
         * @param iteratorListener listener to be notified when all chunks have been read.
         */
        GLTFReaderIterator(final List<GLTFScene.Instance> instances, final GLTFScene.Hierarchy hierarchy,
                           final DataChunkIteratorListener iteratorListener) {
            this.instances = instances;
            this.hierarchy = hierarchy;
            this.iteratorListener = iteratorListener;
            var total = 0.0;
            for (final var instance : instances) {
                total += primitiveReader.vertexCount(primitiveOf(instance));
            }
            totalVertices = total;
        }

        /**
         * Indicates if there is another chunk of data to be read.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return splitter != null || next < instances.size();
        }

        /**
         * Reads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (!hasNext()) {
                throw new NotAvailableException();
            }

            // do not leave reader locked if file cannot be read
            final var chunk = readChunkReleasingLockOnFailure(this::readNextChunk);
            if (!hasNext()) {
                finish();
            }
            return chunk;
        }

        /**
         * Notifies that the iterator has finished, releasing the temporary files.
         */
        void finish() {
            releaseResources();
            notifyProgress(1.0f);
            iteratorListener.onIteratorFinished(this);
        }

        /**
         * Reads next chunk, which is a piece of a primitive when this one has more vertices or uses more joints than
         * the limits. The temporary files are deleted if reading fails.
         *
         * @return next chunk.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            try {
                return splitter != null ? nextPiece() : readPrimitive();
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                splitter = null;
                releaseResources();
                throw e;
            }
        }

        /**
         * Reads the next primitive.
         *
         * @return the chunk, or the first piece of it if it has more vertices or uses more joints than the limits.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readPrimitive() throws GeometryDataException, IOException {
            final var instance = instances.get(next++);
            final var primitive = primitiveOf(instance);
            final var material = primitive.material() >= 0 ? materials.get(primitive.material()) : null;
            final var transform = GLTFScene.transformOf(instance.matrix());
            final var vertices = primitiveReader.vertexCount(primitive);
            final var max = getEffectiveMaxVerticesInChunk();
            // without nodes, or in a static reading, there are no skins
            final var skin = instance.node() < nodeSkins.size() ? nodeSkins.get(instance.node()) : null;
            final var skinning = skin == null ? null : new GLTFPrimitiveReader.Skinning(skin, influencesPerVertex);
            final var limitsJoints = skinning != null && maxJointsInChunk != UNLIMITED_JOINTS;
            final var morphing = morphs == null ? null : morphs.morphing(instance.node(), instance.primitive());

            if (vertices <= max) {
                final var chunk = primitiveReader.read(primitive, material, instance.name(), transform, skinning,
                        morphing);
                // a chunk that uses too many joints is dropped, to be divided from the temporary file
                if (!limitsJoints || JointPalette.compact(chunk, maxJointsInChunk)) {
                    place(chunk, instance.node(), skin);
                    returnedVertices += vertices;
                    notifyProgress((float) (returnedVertices / totalVertices));
                    return chunk;
                }
            }

            final var staged = primitiveReader.stage(primitive, staging, material, instance.name(), transform,
                    skinning, morphing);
            splitter = new ChunkSplitter(staging.openFileAccess(), staged.chunk(), max);
            splitter.setInfluences(staged.joints(), staged.weights());
            splitter.setMorphTargets(staged.morphTargets());
            if (limitsJoints) {
                splitter.setMaxJoints(maxJointsInChunk);
            }
            splitVertices = vertices;
            splitNode = instance.node();
            splitSkin = skin;
            return nextPiece();
        }

        /**
         * Reads the next piece of the staged primitive that is being divided.
         *
         * @return next piece.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk nextPiece() throws GeometryDataException, IOException {
            final var piece = splitter.next();
            place(piece, splitNode, splitSkin);
            notifyProgress((float) ((returnedVertices + splitVertices * splitter.getProgress()) / totalVertices));
            if (!splitter.hasNext()) {
                splitter = null;
                staging.closeFileAccess();
                returnedVertices += splitVertices;
            }
            return piece;
        }

        /**
         * Places a chunk that has been read: when the hierarchy is kept, the chunk refers to its node and keeps its
         * transform, and otherwise the transform is applied to its data. A chunk with joints also refers to its skin.
         *
         * @param chunk chunk in the space of its mesh, with the global matrix of its node as transform.
         * @param node  node of the asset, or mesh when the file has no nodes.
         * @param skin  skin of the node, or null.
         */
        private void place(final DataChunk chunk, final int node, final SceneSkin skin) {
            if (hierarchy == null) {
                chunk.applyTransform();
            } else {
                chunk.setNode(hierarchy.scene().getNode(hierarchy.sceneNodes()[node]));
                if (chunk.getJointIndicesData() != null) {
                    chunk.setSkin(skin);
                }
            }
        }
    }
}
