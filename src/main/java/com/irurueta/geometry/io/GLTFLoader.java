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

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.ProjectiveTransformation3D;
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
 * Loads a glTF 2.0 file, either a {@code .gltf} (JSON text) or a {@code .glb} (binary container). Core glTF 2.0 is
 * read, with the buffers in the BIN chunk, in external files or in {@code data:} URIs, the node hierarchy flattened
 * (transforms are applied to the data, so the chunks that are returned have no transform), the
 * {@code KHR_materials_*} extensions that {@link Material} can hold and {@code KHR_texture_transform}. Draco and meshopt
 * compression, animation, skinning, morph targets, cameras and lights are not read, and remote images and buffers are
 * not downloaded. Files that require an extension that is not supported are rejected with a clear error.
 * <p>
 * The structure of the document (not its data) is read when {@link #load()} is called: materials are converted, so
 * chunks share their material instances, and the images used by the materials are delivered to the listener (when it
 * is a {@link GLTFLoaderListener}). Each call to {@link GeometryLoaderIterator#next()} returns a chunk for a primitive
 * of a mesh placed by a node, in depth-first order, so memory depends on the largest primitive and not on the size of
 * the file (by default chunks have no limit of vertices; set one with {@link #setMaxVerticesInChunk(int)} to bound the
 * memory of large primitives). Progress is notified with the vertices returned over the total.
 * <p>
 * Chunks follow the conventions of the library: V of the texture coordinates is flipped, normalised integer colours
 * become sRGB from 0 to 255 and float colours stay linear, attributes that start with an underscore lose it, strips, fans
 * and loops become triangles and lines, and indices are checked (see {@link GLTFPrimitiveReader}). Data that
 * the specification forbids is replaced by valid values, and a writer reports the feature as lost.
 * <p>
 * When a primitive has more vertices than {@link #getMaxVerticesInChunk()}, its data is copied by blocks to a temporary
 * file and a {@link ChunkSplitter} returns it in several chunks, as {@link BinaryLoader} does, whatever the mode of
 * the primitive. The file is reused by every primitive and deleted when the loading ends, when it fails, and when
 * {@link #close()} is called or the loading is abandoned. So are the files where the {@code data:} URIs are decoded.
 * Readers of the buffers are mapped out of the heap (see {@link #setFileSizeLimitToKeepInMemory(long)}).
 * <p>
 * The loader is unlocked when the last chunk has been read or when any step fails, so {@link #load()} can be called
 * again afterwards.
 */
public class GLTFLoader extends GeometryLoader {

    /**
     * Number of leading bytes of a file that are inspected to detect a glTF file.
     */
    static final int HEAD_SIZE = JsonLoader.HEAD_SIZE;

    /**
     * Number of bytes of the magic of a GLB.
     */
    private static final int MAGIC_SIZE = 4;

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Number of values of a 4x4 matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Size of a side of a 4x4 matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Size of the blocks in which images are copied.
     */
    private static final int COPY_BLOCK_SIZE = 64 * 1024;

    /**
     * Last progress notified while loading. Progress never goes back.
     */
    private float lastProgress;

    /**
     * Document that is being loaded, or null if no loading has started.
     */
    private GLTFDocument document;

    /**
     * Source of the data of the buffers, or null if no loading has started.
     */
    private GLTFBuffers buffers;

    /**
     * Reader of the primitives, or null if no loading has started.
     */
    private GLTFPrimitiveReader primitiveReader;

    /**
     * Temporary file where the primitives that exceed the limit of vertices are copied, or null if no loading has
     * started.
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
     * External files read by the loading in progress, or null if it has not started.
     */
    private List<File> externalFiles;

    /**
     * File name of the image that is being delivered to the listener, or null if it has none.
     */
    private String textureFileName;

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     */
    public GLTFLoader() {
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public GLTFLoader(final File f) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param listener listener to be notified of loading progress.
     */
    public GLTFLoader(final GeometryLoaderListener listener) {
        super(listener);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading progress.
     * @throws IOException if an I/O error occurs.
     */
    public GLTFLoader(final File f, final GeometryLoaderListener listener) throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * If loader is ready to start loading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start loading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns the mesh format of this loader.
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
     * within the first {@value #HEAD_SIZE} bytes. The rest of the document is not validated until {@link #load()}.
     * Reading starts at the beginning of the file, so this method can be followed by {@link #load()}.
     *
     * @return true if file looks like a glTF file, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();

        final var head = new byte[(int) Math.min(HEAD_SIZE, file.length())];
        reader.seek(0);
        var length = 0;
        while (length < head.length) {
            final var n = reader.read(head, length, head.length - length);
            if (n <= 0) {
                break;
            }
            length += n;
        }
        reader.seek(0);
        return isGlbHead(head, length) || isGltfHead(head, length);
    }

    /**
     * Starts the loading process of provided file.
     * This method returns a GeometryLoaderIterator to start the iterative process to
     * load a file in small chunks of data.
     *
     * @return a loader iterator to read the file in a step-by-step process.
     * @throws LockedException   raised if this instance is already locked.
     * @throws NotReadyException raised if this instance is not yet ready.
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if file is corrupted or cannot be interpreted.
     */
    @Override
    public GeometryLoaderIterator load() throws LockedException, NotReadyException, IOException, LoaderException {
        prepareLoading();
        lastProgress = 0.0f;

        // do not leave this loader locked if file cannot be loaded
        final var iterator = loadReleasingLockOnFailure(this::startLoading);
        if (!iterator.hasNext()) {
            // a file without geometry ends at once
            iterator.finish();
        }
        return iterator;
    }

    /**
     * Closes the file provided to this loader, and deletes the temporary files, if any.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        releaseResources();
        super.close();
    }

    /**
     * Indicates whether the leading bytes of a file are the magic of a {@code .glb}.
     *
     * @param head   leading bytes of a file.
     * @param length number of valid bytes of {@code head}.
     * @return true if the bytes start with {@code glTF}.
     */
    static boolean isGlbHead(final byte[] head, final int length) {
        if (length < MAGIC_SIZE) {
            return false;
        }
        final var magic = GLTFFormat.GLB_MAGIC;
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
     * string. See {@link #isValidFile()}.
     *
     * @param head   leading bytes of a file.
     * @param length number of valid bytes of {@code head}.
     * @return true if the bytes look like the start of a glTF file.
     */
    static boolean isGltfHead(final byte[] head, final int length) {
        var pos = JsonHeadScanner.hasBom(head, length) ? JsonHeadScanner.BOM_LENGTH : 0;
        pos = JsonHeadScanner.skipWhiteSpace(head, pos, length);
        final var asset = JsonHeadScanner.findMember(head, pos, length, GLTFFormat.KEY_ASSET);
        if (asset < 0) {
            return false;
        }
        final var version = JsonHeadScanner.findMember(head, asset, length, GLTFFormat.KEY_VERSION);
        return version >= 0 && head[version] == '"';
    }

    /**
     * Gets the temporary files that exist: the one where the primitives that exceed the limit of vertices are copied
     * and the ones where {@code data:} URIs are decoded.
     *
     * @return paths of the files, which is empty after the loading ends, fails, is abandoned or the loader is closed.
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
     * Gets the features whose invalid data was replaced while loading.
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
     * Indicates whether a file is one of the external buffers of the glTF file. While loading, the buffers that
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
            try (var inspected = createReader(file)) {
                files = GLTFBuffers.externalBufferFiles(GLTFDocument.open(inspected, file.length()), file);
            } catch (final LoaderException e) {
                // an invalid file will fail while loading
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
     * Abandons the loading process, if any, deleting the temporary files.
     */
    @Override
    void abandonLoading() {
        releaseResources();
        super.abandonLoading();
    }

    /**
     * Creates the transformation of a global matrix. It is shared with {@link ThreeMFLoader}.
     *
     * @param matrix 16 values in column-major order.
     * @return transformation, or null if the matrix is the identity.
     * @throws LoaderException if the matrix cannot be a transformation.
     */
    static ProjectiveTransformation3D transformOf(final double[] matrix) throws LoaderException {
        var identity = true;
        for (var i = 0; i < MATRIX_LENGTH && identity; i++) {
            identity = matrix[i] == (i % (MATRIX_SIZE + 1) == 0 ? 1.0 : 0.0);
        }
        if (identity) {
            return null;
        }
        try {
            final var result = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
            result.fromArray(matrix, true);
            return new ProjectiveTransformation3D(result);
        } catch (final WrongSizeException | IllegalArgumentException e) {
            throw new LoaderException("The matrix is not a transformation", e);
        }
    }

    /**
     * Reads the structure and the materials, delivers the images and creates the iterator.
     *
     * @return iterator over the chunks.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if file is corrupted or cannot be interpreted.
     */
    private GLTFLoaderIterator startLoading() throws IOException, LoaderException {
        releaseResources();
        repairedFeatures.clear();
        try {
            document = GLTFDocument.open(reader, file.length());
            buffers = new GLTFBuffers(document, file, this::createReader);
            externalFiles = GLTFBuffers.externalBufferFiles(document, file);
            primitiveReader = new GLTFPrimitiveReader(document, buffers, repairedFeatures);
            staging = new ChunkStaging();
            materials = readMaterials();
            deliverImages();
            return new GLTFLoaderIterator(flattenScene(), createRestartingIteratorListener());
        } catch (final IOException | LoaderException | RuntimeException e) {
            releaseResources();
            throw e;
        }
    }

    /**
     * Converts the materials of the document.
     *
     * @return materials, in order.
     * @throws LoaderException if a material refers to something that does not exist.
     */
    private List<Material> readMaterials() throws LoaderException {
        final var images = new ArrayList<GLTFMaterialReader.Image>();
        for (final var image : document.getImages()) {
            images.add(new GLTFMaterialReader.Image(image.uri()));
        }
        final var samplers = new ArrayList<GLTFMaterialReader.Sampler>();
        for (final var sampler : document.getSamplers()) {
            samplers.add(new GLTFMaterialReader.Sampler(sampler.wrapS(), sampler.wrapT()));
        }
        final var textures = new ArrayList<GLTFMaterialReader.TextureData>();
        for (final var texture : document.getTextures()) {
            textures.add(new GLTFMaterialReader.TextureData(texture.source(), texture.sampler()));
        }
        final var materialReader = new GLTFMaterialReader(images, samplers, textures);
        final var result = new ArrayList<Material>();
        for (final var material : document.getMaterials()) {
            result.add(materialReader.read(materialData(material)));
        }
        return result;
    }

    /**
     * Delivers to the listener the images used by the materials, each one once and in the order of the document. An
     * image that is not in the file is not delivered. If the listener is not a {@link GLTFLoaderListener}, images are
     * not delivered.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the image cannot be read or the listener rejects it.
     */
    private void deliverImages() throws IOException, LoaderException {
        if (!(listener instanceof final GLTFLoaderListener gltfListener)) {
            return;
        }
        try {
            for (final var imageIndex : usedImages()) {
                final var image = document.getImages().get(imageIndex);
                final var source = buffers.image(image);
                if (source != null) {
                    textureFileName = GLTFMaterialReader.fileNameOf(image.uri());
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
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the listener rejects the image.
     */
    private void deliverImage(final GLTFLoaderListener gltfListener, final int imageIndex,
                              final GLTFBuffers.Source source) throws IOException, LoaderException {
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
                source.reader().seek(source.start() + copied);
                final var read = source.reader().read(block, 0, n);
                if (read <= 0) {
                    throw new IOException("Unexpected end of an image");
                }
                out.write(block, 0, read);
                copied += read;
            }
        }
        if (!gltfListener.onTextureDataAvailable(this, textureFile, imageIndex, size[0], size[1])) {
            throw new LoaderException();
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
     * Flattens the nodes of the default scene.
     *
     * @return the primitives to be returned, with their global matrices.
     * @throws LoaderException if the hierarchy is not valid.
     */
    private List<GLTFScene.Instance> flattenScene() throws LoaderException {
        final var nodes = new ArrayList<GLTFScene.Node>();
        for (final var node : document.getNodes()) {
            nodes.add(new GLTFScene.Node(node.name(), node.mesh(), node.children(), node.matrix(),
                    node.translation(), node.rotation(), node.scale()));
        }
        final var meshes = new ArrayList<GLTFScene.Mesh>();
        for (final var mesh : document.getMeshes()) {
            meshes.add(new GLTFScene.Mesh(mesh.name(), mesh.primitives().size()));
        }
        final var scenes = new ArrayList<int[]>();
        for (final var scene : document.getScenes()) {
            scenes.add(scene.nodes());
        }

        // primitives without vertices have nothing to return
        final var result = new ArrayList<GLTFScene.Instance>();
        for (final var instance : GLTFScene.flatten(nodes, meshes, scenes, document.getDefaultScene())) {
            final var primitive = primitiveOf(instance);
            if (primitiveReader.vertexCount(primitive) > 0) {
                result.add(instance);
            }
        }
        return result;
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
     * Releases the temporary files and the readers that this loader has created, but not the one of the file.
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
        externalFiles = null;
    }

    /**
     * Notifies the listener of the progress of the loading, which never goes back.
     *
     * @param progress progress, between 0 and 1.
     */
    private void notifyProgress(final float progress) {
        lastProgress = Math.max(lastProgress, progress);
        if (listener != null) {
            listener.onLoadProgressChange(this, lastProgress);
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
     * @return the reference as the material reader expects it, or null.
     */
    private static GLTFMaterialReader.TextureInfo textureInfo(final GLTFDocument.TextureInfo info) {
        if (info == null) {
            return null;
        }
        final var transform = info.transform();
        return new GLTFMaterialReader.TextureInfo(info.index(), info.texCoord(), transform == null ? null
                : new GLTFMaterialReader.TextureTransform(transform.offsetU(), transform.offsetV(),
                transform.scaleU(), transform.scaleV(), transform.texCoord()));
    }

    /**
     * Converts a material.
     *
     * @param material material of the document.
     * @return the material as the material reader expects it.
     */
    private static GLTFMaterialReader.MaterialData materialData(final GLTFDocument.Material material) {
        final var glossiness = material.specularGlossiness();
        return new GLTFMaterialReader.MaterialData(toList(material.baseColorFactor()),
                textureInfo(material.baseColorTexture()), material.metallicFactor(), material.roughnessFactor(),
                textureInfo(material.metallicRoughnessTexture()), textureInfo(material.normalTexture()),
                textureInfo(material.occlusionTexture()), textureInfo(material.emissiveTexture()),
                toList(material.emissiveFactor()), material.alphaMode(), material.alphaCutoff(),
                material.doubleSided(), material.emissiveStrength(), material.unlit(),
                glossiness == null ? null : new GLTFMaterialReader.SpecularGlossiness(
                        toList(glossiness.diffuseFactor()), textureInfo(glossiness.diffuseTexture()),
                        toList(glossiness.specularFactor()), glossiness.glossinessFactor(),
                        textureInfo(glossiness.specularGlossinessTexture())));
    }

    /**
     * Loader iterator in charge of returning the chunks of a document, one by one and in order.
     */
    private class GLTFLoaderIterator implements GeometryLoaderIterator {

        /**
         * Primitives to be returned.
         */
        private final List<GLTFScene.Instance> instances;

        /**
         * Listener to be notified when all chunks have been read.
         */
        private final GeometryLoaderIteratorListener iteratorListener;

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
         * Constructor.
         *
         * @param instances        primitives to be returned.
         * @param iteratorListener listener to be notified when all chunks have been read.
         */
        GLTFLoaderIterator(final List<GLTFScene.Instance> instances,
                           final GeometryLoaderIteratorListener iteratorListener) {
            this.instances = instances;
            this.iteratorListener = iteratorListener;
            var total = 0.0;
            for (final var instance : instances) {
                total += primitiveReader.vertexCount(primitiveOf(instance));
            }
            totalVertices = total;
        }

        /**
         * Indicates if there is another chunk of data to be loaded.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return splitter != null || next < instances.size();
        }

        /**
         * Loads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws LoaderException       if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, LoaderException, IOException {
            if (!hasNext()) {
                throw new NotAvailableException();
            }

            // do not leave loader locked if file cannot be read
            final var chunk = readReleasingLockOnFailure(this::readNextChunk);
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
         * Reads next chunk, which is a piece of a primitive when this one has more vertices than the limit. The
         * temporary files are deleted if reading fails.
         *
         * @return next chunk.
         * @throws LoaderException if file data is corrupt or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws LoaderException, IOException {
            try {
                return splitter != null ? nextPiece() : readPrimitive();
            } catch (final IOException | LoaderException | RuntimeException e) {
                splitter = null;
                releaseResources();
                throw e;
            }
        }

        /**
         * Reads the next primitive.
         *
         * @return the chunk, or the first piece of it if it has more vertices than the limit.
         * @throws LoaderException if file data is corrupt or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private DataChunk readPrimitive() throws LoaderException, IOException {
            final var instance = instances.get(next++);
            final var primitive = primitiveOf(instance);
            final var material = primitive.material() >= 0 ? materials.get(primitive.material()) : null;
            final var transform = transformOf(instance.matrix());
            final var vertices = primitiveReader.vertexCount(primitive);
            final var max = getEffectiveMaxVerticesInChunk();

            if (vertices <= max) {
                final var chunk = primitiveReader.read(primitive, material, instance.name(), transform);
                chunk.applyTransform();
                returnedVertices += vertices;
                notifyProgress((float) (returnedVertices / totalVertices));
                return chunk;
            }

            final var stored = primitiveReader.stage(primitive, staging, material, instance.name(), transform);
            splitter = new ChunkSplitter(staging.openReader(), stored, max);
            splitVertices = vertices;
            return nextPiece();
        }

        /**
         * Reads the next piece of the staged primitive that is being divided.
         *
         * @return next piece.
         * @throws LoaderException if file data is corrupt or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private DataChunk nextPiece() throws LoaderException, IOException {
            final var piece = splitter.next();
            piece.applyTransform();
            notifyProgress((float) ((returnedVertices + splitVertices * splitter.getProgress()) / totalVertices));
            if (!splitter.hasNext()) {
                splitter = null;
                staging.closeReader();
                returnedVertices += splitVertices;
            }
            return piece;
        }
    }
}
