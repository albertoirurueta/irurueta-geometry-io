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

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.internal.core.AnimationSettings;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ImageSize;
import com.irurueta.geometry.io.internal.core.IndexedChunkBuilder;
import com.irurueta.geometry.io.internal.core.StagedDeformation;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.TextureOutput;
import com.irurueta.geometry.io.internal.core.VertexFrameStore;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import com.irurueta.geometry.io.internal.usd.USDAMeshStager;
import com.irurueta.geometry.io.internal.usd.USDAModel;
import com.irurueta.geometry.io.internal.usd.USDASceneBuilder;
import com.irurueta.geometry.io.internal.usd.USDASceneReader;
import com.irurueta.geometry.io.internal.usd.USDCStructure;
import com.irurueta.geometry.io.internal.usd.USDFormat;
import com.irurueta.geometry.io.internal.usd.USDZPackage;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Reads a USD layer written as text (USDA) or in the binary crate encoding (USDC, versions 0.7.0 to 0.12.0), plain or
 * as the root layer of a USDZ package, whether it was written by {@link USDZWriter} or by another tool. The encoding is
 * told by the first bytes of the layer, whatever the extension of the file, and both give the same chunks and scene.
 * By default the layer is read as static, and with
 * {@linkplain #setAnimationEnabled(boolean) animated reading} its node hierarchy, animation, cameras, skeletons, blend
 * shapes and vertex animations are read too (see {@link AnimatableReader}).
 * <p>
 * What is read is:
 * <ul>
 * <li>{@code Mesh}, {@code Points} and linear {@code BasisCurves} prims inside {@code Xform}, {@code Scope},
 * {@code SkelRoot} and typeless prims.</li>
 * <li>Faces of any number of corners, which are triangulated. Faces with fewer than 3 corners are skipped.</li>
 * <li>Normals, {@code primvars:st}, {@code primvars:st1}, {@code primvars:displayColor},
 * {@code primvars:displayOpacity} and other float primvars (as vertex attributes), with {@code vertex},
 * {@code varying}, {@code faceVarying}, {@code uniform} or {@code constant} interpolation, with or without indices.
 * Other primvars whose {@code elementSize} is not 1, or that are constant with several elements, are ignored.</li>
 * <li>{@code leftHanded} meshes, which are returned right-handed.</li>
 * <li>The translate, scale, rotate, orient and transform operations of {@code xformOpOrder}, inverted ones and
 * {@code !resetXformStack!} included.</li>
 * <li>The materials ({@code UsdPreviewSurface} networks) that prims are bound to, and those of the
 * {@code GeomSubset} children that bind one to some faces of a mesh. A face in several subsets gets the material of
 * the first one.</li>
 * </ul>
 * Subdivision surfaces are not subdivided: they are read as their control mesh, whatever {@code subdivisionScheme}
 * says.
 * <p>
 * A static reading of a layer with time samples gives, for each attribute, points and normals included, its default
 * value, or that of its earliest sample if it has none, and returns the meshes of a {@code SkelRoot} undeformed,
 * without reading skeletons, blend shapes or cameras. So a problem that only matters to animation never makes it fail.
 * <p>
 * An animated reading keeps the data of each chunk in the space of its mesh: the chunk refers to the node of its prim
 * and has the global matrix of that node in the rest pose as transform. {@link #getScene()} gives the scene:
 * <ul>
 * <li>A node for each {@code Xform}, {@code Scope}, {@code SkelRoot}, {@code Skeleton}, {@code Camera}, geometry and
 * typeless prim. A prim that resets the transform stack is a root node, with the visibility of its ancestors folded
 * into its own.</li>
 * <li>One animation with the time samples of transform operations, {@code visibility}, cameras, {@code diffuseColor},
 * {@code opacity} and {@code emissiveColor} of the materials, joints and blend shape weights. Times are in seconds from
 * {@code startTimeCode} at {@code timeCodesPerSecond}, else {@code framesPerSecond}, else 24, and samples are
 * interpolated as USD does by default: linearly, spherically for quaternions and held for tokens. A field of view of an
 * animated focal length or aperture, and an {@code orient} that is not in the order translate, orient, scale, are
 * resampled with an error of at most 1e-6 radians.</li>
 * <li>The cameras and the materials that the chunks share.</li>
 * <li>The joints of each {@code Skeleton}, as nodes under its node, and a skin for each skinned mesh. A mesh is skinned
 * when it is inside a {@code SkelRoot}, has joint influences and is bound to a skeleton. Its
 * {@code skel:geomBindTransform} is part of the inverse bind matrices of its skin, so the chunk keeps the coordinates
 * of the mesh, and a vertex without a positive weight follows the node of its mesh.</li>
 * <li>The blend shapes of those meshes, as morph targets with position and normal deltas.</li>
 * <li>A {@link VertexAnimation} for each geometry prim with time samples of {@code points} or {@code normals}, named as
 * its node, which the chunks of the prim refer to (see {@link DataChunk#getVertexAnimation()}). Times are in seconds as
 * those of the animation, which a layer with only vertex animations has too, without channels, to give the duration.
 * The samples of {@code normals} are not used in a prim with {@code primvars:normals}, and normals are not computed
 * from animated points.</li>
 * </ul>
 * In-between blend shapes, samples of attributes that are not used and of other inputs of {@code UsdPreviewSurface} and
 * of textures are skipped, and a mesh bound to a skeleton outside a {@code SkelRoot} is rigid.
 * <p>
 * The chunks of a prim with a vertex animation are in the coordinates of its mesh at the default value of its points and
 * normals, or at their earliest sample if they have none, and so is their bounding box, which does not bound the other
 * frames. A {@link ChunkVertexAnimator} gives the positions and normals of a chunk at a time. Each frame has its own
 * values for every vertex, which are not the result of joint matrices or of weighted targets, so a skinning or morphing
 * shader cannot play a vertex animation: the application computes the vertices in the CPU and updates its vertex
 * buffers.
 * <p>
 * The frames of all the vertex animations of a scene are held in the heap while they fit in
 * {@link #getMaxVertexAnimationMemory()} bytes, taking the animations in the order of the layer. The others are played
 * from a temporary file through a cache of at most {@link #getVertexAnimationCacheSize()} bytes, with the same results.
 * <p>
 * The scene owns its vertex animations, so the application has to {@linkplain Scene#close() close} a scene that has
 * them, which deletes the temporary file of their frames. The reader never closes a scene that it has returned: not when
 * it is closed, reads again, abandons a reading or disables animated reading, nor when reading a chunk fails. It only
 * closes the scene that it was building when {@link #read()} fails.
 * <p>
 * References, payloads, variants and the other composition arcs, time samples
 * of topology, primvars, joint influences or {@code xformOpOrder}, curves that are not linear segments,
 * and arrays or transform operations that are not valid are not supported and fail with a
 * {@link GeometryDataException} that says what is not. An animated reading also fails on blocked samples of an animated
 * value, an animated inverted {@code scale} or {@code transform}, {@code dualQuaternion} skinning, a camera with an
 * aperture offset or whose projection changes, a joint that does not exist and wrong counts. It fails too, naming the
 * prim, on samples of {@code points} or {@code normals} with different numbers of elements or that are blocked, and on
 * a mesh with a vertex animation that also has a skin or blend shapes. A material bound to an
 * ancestor of a prim is not inherited, {@code holeIndices} are ignored, and a texture can only read {@code st} or
 * {@code st1}.
 * <p>
 * In a USDC layer, splines, array edits and animation blocks fail only where the scene would change: they are skipped
 * with the time samples that are not read. A float number that is kept as a {@code double} is converted through its
 * shortest decimal form, which is what text has. Compressed and shared data can make a small binary layer stand for much
 * more data than it has, so at most {@code max(16M, bytes of the layer)} numbers are kept in the heap (the staged
 * arrays, which go to disk, do not count; the elements of other lists and dictionaries, which many prims can share,
 * do), and a layer whose prims and properties need over half of the maximum heap is
 * rejected. Besides what is said below, reading a binary layer takes heap in proportion to its number of prims and
 * properties, and to its distinct names and values, not to the size of its arrays. A binary layer is read from its file
 * with positional reads. In a package it is read where it is when its entry is stored, as USD requires; otherwise (e.g.
 * a deflated entry) it is first copied to a temporary file, which is deleted once it has been parsed.
 * <p>
 * The layer is parsed when {@link #read()} is called and the data that grows with the geometry (positions, normals,
 * texture coordinates, colors, other primvars and indices) is staged in temporary files, because it can be written
 * in any order and faces can refer to any vertex. Each call to {@link DataChunkIterator#next()} returns a chunk
 * of a prim, in the order of the layer. In a static reading the transforms of its ancestors are applied to its data, so
 * chunks have no transform. A prim with material subsets gives one or more chunks for each material. Memory does not
 * depend on the size of the file, except for the keyframes and joints of the scene and, up to its limit, the frames of
 * its vertex animations. Colors are linear floating point colors, with 4 components when the prim has
 * {@code primvars:displayOpacity}.
 * <p>
 * A prim whose faces are all triangles, right-handed and without material subsets, and whose arrays are not indexed and
 * have one element for each vertex or for the whole prim (as {@link USDZWriter} writes them), keeps the vertices of the
 * file, unless it is deformed. In any other prim the vertices of a chunk are the distinct combinations of indices of the corners of its
 * faces: corners share a vertex when all their indices are equal, and values are not compared, so the corners of a
 * {@code faceVarying} array without indices are never shared. The lines of such a prim have indices.
 * <p>
 * Coordinates are returned as stored, whatever the unit of the layer, which is available in
 * {@link #getMetersPerUnit()} (and the up axis in {@link #getUpAxis()}) once the file has been read. Chunks have at
 * most {@link #getMaxVerticesInChunk()} vertices. The images used by the textures are delivered to the listener (when
 * it is a {@link USDZReaderListener}): from the package, or from files next to the layer without leaving its folder.
 * Progress is notified with the bytes read (half of the progress) and the primitives returned over the total (the
 * other half), and never goes back.
 */
public class USDZReader extends GeometryReader implements AnimatableReader {

    /**
     * Smallest size in bytes of the cache of the frames of vertex animations that are read from disk, which is that of
     * one of its pages.
     */
    public static final long MIN_VERTEX_ANIMATION_CACHE_SIZE = VertexFrameStore.PAGE_SIZE;

    /**
     * Progress that is reached when the file has been read and staged.
     */
    private static final float STAGING_PROGRESS = 0.5f;

    /**
     * Minimum change of progress that is notified while reading.
     */
    private static final float PROGRESS_STEP = 0.005f;

    /**
     * Size of the blocks in which images are copied.
     */
    private static final int COPY_BLOCK_SIZE = 64 * 1024;

    /**
     * Number of parts of the maximum heap of which one is the default limit of memory of vertex animations.
     */
    private static final int MEMORY_HEAP_DIVISOR = 4;

    /**
     * Number of parts of the maximum heap of which one is the default size of the cache of vertex animations.
     */
    private static final int CACHE_HEAP_DIVISOR = 16;

    /**
     * Settings of animated reading.
     */
    private final AnimationSettings animationSettings = new AnimationSettings();

    /**
     * Largest number of bytes of the frames of the vertex animations of a scene that are held in the heap.
     */
    private long maxVertexAnimationMemory = Runtime.getRuntime().maxMemory() / MEMORY_HEAP_DIVISOR;

    /**
     * Largest size in bytes of the cache of the frames of vertex animations that are read from disk.
     */
    private long vertexAnimationCacheSize = Math.max(MIN_VERTEX_ANIMATION_CACHE_SIZE,
            Runtime.getRuntime().maxMemory() / CACHE_HEAP_DIVISOR);

    /**
     * Last progress notified while reading. Progress never goes back.
     */
    private float lastProgress;

    /**
     * Scene of the last reading, or null if there is none.
     */
    private Scene scene;

    /**
     * Package that is being read, or null if the file is a plain layer or no reading has started.
     */
    private USDZPackage usdzPackage;

    /**
     * Staged model, or null if no reading has started.
     */
    private USDAModel model;

    /**
     * Staged polygons of the prim that is being returned, or null if it does not need them.
     */
    private StagedMesh<String> mesh;

    /**
     * Unit of the last file that has been read, or null if none has been read.
     */
    private Double metersPerUnit;

    /**
     * Up axis of the last file that has been read, or null if none has been read.
     */
    private USDUpAxis upAxis;

    /**
     * Name of the asset of the image that is being delivered to the listener, or null if it has none.
     */
    private String textureFileName;

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     */
    public USDZReader() {
        super();
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     *
     * @param f file to be read.
     * @throws IOException if an I/O error occurs.
     */
    public USDZReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     *
     * @param listener listener to be notified of reading progress.
     */
    public USDZReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     *
     * @param f        file to be read.
     * @param listener listener to be notified of reading progress.
     * @throws IOException if an I/O error occurs.
     */
    public USDZReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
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
     * @return {@link GeometryFormat#USDZ}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.USDZ;
    }

    /**
     * Determines if the file is a USD layer that this reader can read, or a USDZ package whose root layer is one: a text
     * (USDA) layer, which starts with {@code #usda}, or a binary (USDC) layer with a complete header of a version from
     * 0.7.0 to 0.12.0. The layer is told by its first bytes, whatever the extension of the file. Nothing else is checked
     * until {@link #read()}.
     *
     * @return true if file looks like a USD layer that can be read, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            if (USDZPackage.isZip(file)) {
                try (var pkg = new USDZPackage(file); var in = pkg.openRoot()) {
                    return isReadable(in.readNBytes(USDFormat.USDC_HEADER_SIZE));
                }
            }
            try (var in = new FileInputStream(file)) {
                return isReadable(in.readNBytes(USDFormat.USDC_HEADER_SIZE));
            }
        } catch (final GeometryDataException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Gets the unit declared by the layer that has been read (centimeters, 0.01, when it declares none).
     * Coordinates are never scaled by this reader.
     *
     * @return meters for each unit, or null if no file has been read yet. It is kept after the reading ends.
     */
    public Double getMetersPerUnit() {
        return metersPerUnit;
    }

    /**
     * Gets the up axis declared by the layer that has been read ({@link USDUpAxis#Y} when it declares none).
     * Coordinates are never rotated by this reader.
     *
     * @return up axis, or null if no file has been read yet. It is kept after the reading ends.
     */
    public USDUpAxis getUpAxis() {
        return upAxis;
    }

    // CPD-OFF: every animatable reader implements the settings of animated reading of AnimatableReader

    /**
     * Indicates whether animated reading is enabled. It is false by default.
     *
     * @return true if animated reading is enabled, false otherwise.
     * @see AnimatableReader#isAnimationEnabled()
     */
    @Override
    public boolean isAnimationEnabled() {
        return animationSettings.isEnabled();
    }

    /**
     * Enables or disables animated reading. Disabling it also discards the scene of the last reading, without closing
     * it.
     *
     * @param animationEnabled true to keep the hierarchy of the file, false to flatten it.
     * @throws LockedException if a reading is in progress.
     * @see AnimatableReader#setAnimationEnabled(boolean)
     */
    @Override
    public void setAnimationEnabled(final boolean animationEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        animationSettings.setEnabled(animationEnabled);
        if (!animationEnabled) {
            scene = null;
        }
    }

    /**
     * Gets the scene of the file, which is available when {@link #read()} returns. The application has to close a scene
     * with vertex animations, as this reader never does.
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
        return animationSettings.getInfluencesPerVertex();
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
        animationSettings.setInfluencesPerVertex(influences);
    }

    /**
     * Gets the maximum number of joints that a skinned chunk uses.
     *
     * @return maximum number of joints of a chunk, or {@link #UNLIMITED_JOINTS}, which is the default.
     * @see AnimatableReader#getMaxJointsInChunk()
     */
    @Override
    public int getMaxJointsInChunk() {
        return animationSettings.getMaxJointsInChunk();
    }

    /**
     * Sets the maximum number of joints that a skinned chunk uses, which gives every skinned chunk a joint palette. It
     * is only used in animated reading.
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
        animationSettings.setMaxJointsInChunk(maxJoints);
    }

    // CPD-ON

    /**
     * Gets the largest number of bytes of the frames of all the vertex animations of a scene that are held in the heap.
     * It is a quarter of {@link Runtime#maxMemory()} by default.
     *
     * @return limit of memory in bytes, which is 0 if frames are always read from disk.
     */
    public long getMaxVertexAnimationMemory() {
        return maxVertexAnimationMemory;
    }

    /**
     * Sets the largest number of bytes of the frames of all the vertex animations of a scene that are held in the heap,
     * which is only used in animated reading. Animations are held in the order of the layer while they fit in what is
     * left of the limit (each point or normal of each frame takes 12 bytes), and the others are read from disk (see
     * {@link VertexAnimation#isInMemory()}). The cache of those is not part of this limit.
     *
     * @param maxVertexAnimationMemory limit of memory in bytes, or 0 to always read frames from disk.
     * @throws LockedException          if a reading is in progress.
     * @throws IllegalArgumentException if the limit is negative.
     */
    public void setMaxVertexAnimationMemory(final long maxVertexAnimationMemory) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (maxVertexAnimationMemory < 0) {
            throw new IllegalArgumentException("the limit of memory must not be negative");
        }
        this.maxVertexAnimationMemory = maxVertexAnimationMemory;
    }

    /**
     * Gets the largest size in bytes of the cache of the frames of vertex animations that are read from disk. It is a
     * sixteenth of {@link Runtime#maxMemory()} by default, and at least {@link #MIN_VERTEX_ANIMATION_CACHE_SIZE}.
     *
     * @return size of the cache in bytes.
     */
    public long getVertexAnimationCacheSize() {
        return vertexAnimationCacheSize;
    }

    /**
     * Sets the largest size in bytes of the cache of the frames of vertex animations that are read from disk, which all
     * the vertex animations of a scene share. It is only used in animated reading. The cache has whole pages of the
     * file, and its memory is taken as it is used, never more than the frames need.
     * <p>
     * With any size of the cache, the time of a frame grows about linearly with the size of the mesh, apart from the
     * effects of the CPU caches. Each point or normal of a frame takes 12 bytes, so a cache that holds the two frames
     * in use of every animation on disk takes 24 bytes for each point, or 48 with one normal for each point too. With a
     * smaller cache, the pages of which a chunk uses little are read from a memory map of the file, which is out of the
     * heap and is not part of this size. If the file cannot be mapped, and always in Windows, those pages are loaded
     * into the cache, with the same results but with a time that, with faces in random order, grows with the square of
     * the size of the mesh.
     *
     * @param vertexAnimationCacheSize size of the cache in bytes, at least
     *                                 {@link #MIN_VERTEX_ANIMATION_CACHE_SIZE}.
     * @throws LockedException          if a reading is in progress.
     * @throws IllegalArgumentException if the size is smaller than a page.
     */
    public void setVertexAnimationCacheSize(final long vertexAnimationCacheSize) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (vertexAnimationCacheSize < MIN_VERTEX_ANIMATION_CACHE_SIZE) {
            throw new IllegalArgumentException("the cache must have at least " + MIN_VERTEX_ANIMATION_CACHE_SIZE
                    + " bytes");
        }
        this.vertexAnimationCacheSize = vertexAnimationCacheSize;
    }

    /**
     * Starts the reading process of provided file.
     * This method returns a DataChunkIterator to start the iterative process to
     * read a file in small chunks of data. If it fails, the scene that it was building is closed and
     * {@link #getScene()} is null.
     *
     * @return a reader iterator to read the file in a step-by-step process.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted, is a USDC layer of an unsupported version, is over a limit or
     *                               cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();
        lastProgress = 0.0f;

        // do not leave this reader locked if file cannot be read
        final var iterator = readReleasingLockOnFailure(this::startReading);
        if (!iterator.hasNext()) {
            // a file without geometry ends at once
            var finished = false;
            try {
                iterator.finish();
                finished = true;
            } finally {
                if (!finished) {
                    // the scene is not returned if the listener makes the end of the reading fail
                    closeDiscarded(scene);
                    scene = null;
                }
            }
        }
        return iterator;
    }

    /**
     * Closes the file provided to this reader, and deletes the temporary files, if any. The scene of the last reading is
     * not closed, so its vertex animations can still be played.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        releaseResources();
        super.close();
    }

    /**
     * Gets the asset path of the image that is being delivered to the listener, which is the name of the textures that
     * use it, so that a writer can relate them.
     *
     * @return asset path, or null if no image is being delivered.
     */
    String getTextureFileName() {
        return textureFileName;
    }

    /**
     * Indicates whether the file being read is a package, whose images are inside it.
     *
     * @return true while a package is open.
     */
    boolean isPackaged() {
        return usdzPackage != null;
    }

    /**
     * Indicates whether the temporary files of the reading in progress exist. The file of the frames of the vertex
     * animations of a scene belongs to the scene and not to the reading.
     *
     * @return true if there are temporary files, which is false after the reading ends, fails, is abandoned or the
     * reader is closed.
     */
    boolean hasTemporaryFiles() {
        return model != null || mesh != null;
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
     * Reads the layer, stages the data, delivers the images and creates the iterator.
     *
     * @return iterator over the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    private USDZReaderIterator startReading() throws IOException, GeometryDataException {
        releaseResources();
        metersPerUnit = null;
        upAxis = null;
        scene = null;
        Scene built = null;
        var completed = false;
        try {
            if (USDZPackage.isZip(file)) {
                usdzPackage = new USDZPackage(file);
            }
            model = stageLayer();
            if (animationSettings.isEnabled()) {
                USDASceneBuilder.build(model, maxVertexAnimationMemory, vertexAnimationCacheSize);
                built = model.getScene();
            }
            notifyProgress(STAGING_PROGRESS);
            deliverImages();
            final var iterator = new USDZReaderIterator(createRestartingIteratorListener());
            metersPerUnit = model.getMetersPerUnit();
            upAxis = model.getUpAxis();
            scene = built;
            completed = true;
            return iterator;
        } finally {
            // also after an error, such as running out of memory
            if (!completed) {
                closeDiscarded(built);
                releaseResources();
            }
        }
    }

    /**
     * Opens the layer that is being read: the root layer of the package, if there is one, or the file.
     *
     * @return stream with the bytes of the layer, to be closed by the caller.
     * @throws IOException if it cannot be opened.
     */
    private InputStream openLayer() throws IOException {
        return usdzPackage != null ? usdzPackage.openRoot() : Files.newInputStream(file.toPath());
    }

    /**
     * Parses the layer, as text or as a binary layer according to its first bytes, and stages its data.
     *
     * @return model of the layer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the layer is corrupted or cannot be interpreted.
     */
    private USDAModel stageLayer() throws IOException, GeometryDataException {
        final var sceneReader = animationSettings.isEnabled()
                ? new USDASceneReader(true, animationSettings.getInfluencesPerVertex())
                : new USDASceneReader();
        final boolean crate;
        try (var in = openLayer()) {
            crate = startsWith(in.readNBytes(USDFormat.USDC_MAGIC.length()), USDFormat.USDC_MAGIC);
        }
        if (crate) {
            try (var layer = usdzPackage != null
                    ? usdzPackage.rootLayer() : new USDZPackage.Layer(file.toPath(), 0, file.length(), false)) {
                return sceneReader.read(layer.file(), layer.offset(), layer.length(),
                        visited -> notifyStagingProgress(visited, layer.length()));
            }
        }
        final var size = usdzPackage != null ? usdzPackage.getRootSize() : file.length();
        try (var input = new CountingInputStream(openLayer(), size)) {
            return sceneReader.read(input);
        }
    }

    /**
     * Notifies the progress of the staging of the layer when it has changed enough.
     *
     * @param count number of bytes of the layer that have been read.
     * @param total number of bytes of the layer, or a value that is not positive if it is not known.
     */
    private void notifyStagingProgress(final long count, final long total) {
        if (total > 0) {
            final var progress = STAGING_PROGRESS * Math.min(1.0f, count / (float) total);
            if (progress - lastProgress >= PROGRESS_STEP) {
                notifyProgress(progress);
            }
        }
    }

    /**
     * Delivers to the listener the images used by the textures, each one once and in the order of the layer. An image
     * that is not in the package (or next to the layer) is not delivered. If the listener is not a
     * {@link USDZReaderListener}, images are not delivered.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image cannot be read or the listener rejects it.
     */
    private void deliverImages() throws IOException, GeometryDataException {
        if (!(listener instanceof final USDZReaderListener usdzListener)) {
            return;
        }
        try {
            final var images = model.getImages();
            for (var id = 0; id < images.size(); id++) {
                final var path = images.get(id);
                final var imageFile = usdzPackage == null ? TextureOutput.resolveInside(file, path) : null;
                if (usdzPackage != null ? usdzPackage.has(path) : imageFile != null) {
                    textureFileName = path;
                    deliverImage(usdzListener, path, imageFile, id);
                }
            }
        } finally {
            textureFileName = null;
        }
    }

    /**
     * Delivers an image.
     *
     * @param usdzListener listener.
     * @param path         asset path of the image.
     * @param imageFile    file of the image next to the layer, or null if it is inside the package.
     * @param textureId    identifier of the image.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image cannot be read or the listener rejects it.
     */
    private void deliverImage(final USDZReaderListener usdzListener, final String path, final File imageFile,
                              final int textureId) throws IOException, GeometryDataException {
        final int[] size;
        try (var input = new MemoryCacheImageInputStream(openImage(path, imageFile))) {
            size = ImageSize.read(input);
        }
        final var textureFile = usdzListener.onTextureReceived(this, textureId, size[0], size[1]);
        if (textureFile == null) {
            return;
        }
        try (var in = openImage(path, imageFile); var out = Files.newOutputStream(textureFile.toPath())) {
            final var block = new byte[COPY_BLOCK_SIZE];
            int read;
            while ((read = in.read(block)) > 0) {
                out.write(block, 0, read);
            }
        }
        if (!usdzListener.onTextureDataAvailable(this, textureFile, textureId, size[0], size[1])) {
            throw new GeometryDataException();
        }
    }

    /**
     * Opens an image.
     *
     * @param path      asset path of the image.
     * @param imageFile file of the image next to the layer, or null if it is inside the package.
     * @return stream with the bytes of the image.
     * @throws IOException if the image cannot be opened.
     */
    private InputStream openImage(final String path, final File imageFile) throws IOException {
        return imageFile != null ? Files.newInputStream(imageFile.toPath()) : usdzPackage.open(path);
    }

    /**
     * Releases the temporary files and the package that this reader has created, but not the one of the file.
     */
    private void releaseResources() {
        // the mesh reads arrays of the model, so it is closed first
        releaseMesh();
        if (model != null) {
            model.close();
            model = null;
        }
        if (usdzPackage != null) {
            try {
                usdzPackage.close();
            } catch (final IOException ignored) {
                // best effort: nothing else can be done with the package
            }
            usdzPackage = null;
        }
    }

    /**
     * Deletes the temporary files of the polygons of a prim, if any.
     */
    private void releaseMesh() {
        if (mesh != null) {
            mesh.close();
            mesh = null;
        }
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
     * Closes a scene that is not going to be returned, which deletes the file of the frames of its vertex animations.
     *
     * @param discarded scene, or null.
     */
    private static void closeDiscarded(final Scene discarded) {
        if (discarded == null) {
            return;
        }
        try {
            discarded.close();
        } catch (final RuntimeException ignored) {
            // best effort: the failure that discards the scene is the one to be reported
        }
    }

    /**
     * Indicates whether the first bytes of a layer are those of one that can be read.
     *
     * @param head first bytes of the layer, at least those of the header of a binary layer if it has them.
     * @return true if it is a text layer or a binary layer of an accepted version.
     */
    private static boolean isReadable(final byte[] head) {
        return startsWith(head, USDFormat.USDA_MAGIC) || USDCStructure.isReadableHeader(head);
    }

    /**
     * Indicates whether some bytes start with an ASCII text.
     *
     * @param head  bytes.
     * @param magic text.
     * @return true if they start with it.
     */
    private static boolean startsWith(final byte[] head, final String magic) {
        final var expected = magic.getBytes(StandardCharsets.US_ASCII);
        return head.length >= expected.length
                && Arrays.equals(head, 0, expected.length, expected, 0, expected.length);
    }

    /**
     * Converts the position of a staged array into the description that {@link ChunkSplitter} reads.
     *
     * @param array staged array, or null.
     * @return the array of the splitter, or null.
     */
    private static ChunkSplitter.StoredArray arrayOf(final USDAModel.StagedArray array) {
        if (array == null) {
            return null;
        }
        return new ChunkSplitter.StoredArray(array.offset(), Float.BYTES, array.components(),
                (int) Math.min(array.count(), Integer.MAX_VALUE), array.constant());
    }

    /**
     * Describes the arrays of a prim, as the splitter reads them from the staging.
     *
     * @param primitive prim.
     * @param material  material of the prim, or null.
     * @return description of the stored chunk.
     */
    private static ChunkSplitter.StoredChunk storedChunkOf(final USDAModel.Primitive primitive,
                                                           final Material material) {
        final var indices = primitive.indices();
        final var extras = new ArrayList<ChunkSplitter.StoredAttribute>();
        for (final var attribute : primitive.attributes()) {
            extras.add(new ChunkSplitter.StoredAttribute(attribute.name(), arrayOf(attribute.array())));
        }
        return new ChunkSplitter.StoredChunk(material, null, primitive.type(), primitive.vertexCount(),
                indices != null ? indices.count() : 0, ByteOrder.LITTLE_ENDIAN, arrayOf(primitive.points()),
                null, indices != null ? new ChunkSplitter.StoredArray(indices.offset(), Integer.BYTES, 1,
                (int) Math.min(indices.count(), Integer.MAX_VALUE)) : null,
                arrayOf(primitive.textureCoordinates()), arrayOf(primitive.normals()), primitive.name(), null,
                arrayOf(primitive.secondTextureCoordinates()), arrayOf(primitive.colors()), extras);
    }

    /**
     * Number of elements that a prim returns, which measures its share of the progress.
     *
     * @param primitive prim.
     * @return number of indices, or of vertices if it has none.
     */
    private static double unitsOf(final USDAModel.Primitive primitive) {
        return primitive.indices() != null ? primitive.indices().count() : primitive.vertexCount();
    }

    /**
     * Indicates whether a prim has something to return.
     *
     * @param primitive prim.
     * @return false if it has no vertices, or a mesh has no indices or no triangles.
     */
    private static boolean hasData(final USDAModel.Primitive primitive) {
        if (primitive.vertexCount() == 0) {
            return false;
        }
        final var topology = primitive.topology();
        if (topology != null && primitive.type() == PrimitiveType.TRIANGLES) {
            return topology.triangles() > 0;
        }
        return primitive.indices() == null || primitive.indices().count() > 0;
    }

    /**
     * Stream that notifies the progress of reading the layer. The tokenizer of the layer reads blocks, so only the
     * reading of blocks is counted.
     */
    private final class CountingInputStream extends FilterInputStream {

        /**
         * Number of bytes of the layer, or a value that is not positive if it is not known.
         */
        private final long total;

        /**
         * Number of bytes that have been read.
         */
        private long count;

        /**
         * Constructor.
         *
         * @param in    stream to read.
         * @param total number of bytes of the layer.
         */
        CountingInputStream(final InputStream in, final long total) {
            super(in);
            this.total = total;
        }

        /**
         * Reads bytes.
         *
         * @param b   buffer.
         * @param off first position of the buffer to be written.
         * @param len maximum number of bytes.
         * @return number of bytes read, or -1 at the end.
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException {
            final var result = super.read(b, off, len);
            if (result > 0) {
                advance(result);
            }
            return result;
        }

        /**
         * Counts bytes and notifies the progress when it has changed enough.
         *
         * @param bytes number of bytes read.
         */
        private void advance(final int bytes) {
            count += bytes;
            notifyStagingProgress(count, total);
        }
    }

    /**
     * Reader iterator in charge of returning the chunks of the model, one by one and in order.
     */
    private class USDZReaderIterator implements DataChunkIterator {

        /**
         * Prims to be returned.
         */
        private final List<USDAModel.Primitive> primitives;

        /**
         * Listener to be notified when all chunks have been read.
         */
        private final DataChunkIteratorListener iteratorListener;

        /**
         * Number of elements of all the prims.
         */
        private final double totalUnits;

        /**
         * Position of the current prim.
         */
        private int index;

        /**
         * Rest pose of the scene, which gives the global matrices of the nodes, or null in a static reading.
         */
        private final ScenePose restPose;

        /**
         * Splitter of the current prim, or null if no chunk of it has been read or its chunks are built.
         */
        private ChunkSplitter splitter;

        /**
         * Builder of the chunks of the current prim, or null if no chunk of it has been read or its arrays are turned
         * into chunks directly.
         */
        private IndexedChunkBuilder<String> builder;

        /**
         * Elements of the prims that have been returned.
         */
        private double returnedUnits;

        /**
         * Constructor.
         *
         * @param iteratorListener listener to be notified when all chunks have been read.
         */
        USDZReaderIterator(final DataChunkIteratorListener iteratorListener) {
            this.iteratorListener = iteratorListener;
            primitives = model.getPrimitives();
            var units = 0.0;
            for (final var primitive : primitives) {
                if (hasData(primitive)) {
                    units += unitsOf(primitive);
                }
            }
            totalUnits = units;
            restPose = model.getScene() != null ? new ScenePose(model.getScene()) : null;
            skipEmpty();
        }

        /**
         * Indicates if there is another chunk of data to be read.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return index < primitives.size();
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
         * Reads next chunk. The temporary files are deleted if reading fails.
         *
         * @return next chunk.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            try {
                final var primitive = primitives.get(index);
                final var binding = model.getBinding(index);
                final var deformation = binding != null ? binding.deformation() : null;
                // only the builder keeps what deforms a prim
                final var built = primitive.topology() != null || deformation != null;
                final var chunk = built ? nextBuiltChunk(primitive, deformation) : nextSplitChunk(primitive);
                if (binding != null) {
                    attach(chunk, binding);
                } else if (primitive.transform() != null) {
                    chunk.setTransform(GLTFScene.transformOf(primitive.transform()));
                    chunk.applyTransform();
                }
                final var units = unitsOf(primitive);
                if (built ? builder.hasNext() : splitter.hasNext()) {
                    final var fraction = built
                            ? builder.getReturnedPrimitives() / (double) builder.getTotalPrimitives()
                            : splitter.getProgress();
                    notifyReturned(returnedUnits + units * fraction);
                } else {
                    returnedUnits += units;
                    splitter = null;
                    builder = null;
                    releaseMesh();
                    release(deformation);
                    index++;
                    skipEmpty();
                    notifyReturned(returnedUnits);
                }
                return chunk;
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                index = primitives.size();
                releaseResources();
                throw e;
            }
        }

        /**
         * Makes a chunk of an animated reading refer to the node of its prim, with the global rest matrix of that node
         * as transform. The data stays in the space of the mesh, also for a skinned prim: its geometry bind transform
         * is in the skin. So a writer that cannot keep the skin places the chunk as a static reading does.
         *
         * @param chunk   chunk without transform.
         * @param binding binding of its prim to the scene.
         * @throws GeometryDataException if a matrix is not a transformation.
         */
        private void attach(final DataChunk chunk, final USDAModel.Binding binding) throws GeometryDataException {
            chunk.setNode(model.getScene().getNode(binding.node()));
            chunk.setTransform(globalTransformOf(binding.node()));
        }

        /**
         * Gets the global rest transform of a node.
         *
         * @param node index of the node.
         * @return transform, or null if it is the identity.
         * @throws GeometryDataException if the matrix is not a transformation.
         */
        private ProjectiveTransformation3D globalTransformOf(final int node) throws GeometryDataException {
            final var matrix = new double[Transform4x4.MATRIX_LENGTH];
            restPose.copyGlobalMatrix(node, matrix);
            return GLTFScene.transformOf(matrix);
        }

        /**
         * Deletes the temporary files of what deforms a prim whose chunks have all been read, unless a later prim
         * shares them.
         *
         * @param deformation what deforms the prim, or null.
         */
        private void release(final StagedDeformation deformation) {
            if (deformation == null) {
                return;
            }
            final var influences = deformation.influences();
            if (influences != null) {
                model.release(influences.joints());
                model.release(influences.weights());
            }
            for (final var target : deformation.targets()) {
                model.release(target.positions().staging());
                if (target.normals() != null) {
                    model.release(target.normals().staging());
                }
            }
        }

        /**
         * Reads the next chunk of a prim whose arrays can be turned into chunks directly.
         *
         * @param primitive current prim.
         * @return next chunk, without its transform.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk nextSplitChunk(final USDAModel.Primitive primitive)
                throws GeometryDataException, IOException {
            if (splitter == null) {
                final var material = primitive.materialPath() != null
                        ? model.getMaterials().get(primitive.materialPath()) : null;
                splitter = new ChunkSplitter(model.getStaging().openFileAccess(),
                        storedChunkOf(primitive, material), getEffectiveMaxVerticesInChunk());
                splitter.setOpacities(arrayOf(primitive.opacities()));
            }
            return splitter.next();
        }

        /**
         * Reads the next chunk of a prim with a general topology or a deformation, which is staged as polygons when its
         * first chunk is read.
         *
         * @param primitive   current prim.
         * @param deformation what deforms the prim, or null.
         * @return next chunk, without its transform.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk nextBuiltChunk(final USDAModel.Primitive primitive, final StagedDeformation deformation)
                throws GeometryDataException, IOException {
            if (builder == null) {
                mesh = USDAMeshStager.stageAny(model, primitive);
                final var materials = model.getMaterials();
                builder = new IndexedChunkBuilder<>(mesh, key -> key != null ? materials.get(key) : null,
                        getEffectiveMaxVerticesInChunk(), deformation, getMaxJointsInChunk());
            }
            return builder.next();
        }

        /**
         * Notifies the progress of the second half.
         *
         * @param units elements that have been returned.
         */
        private void notifyReturned(final double units) {
            if (totalUnits > 0.0) {
                notifyProgress((float) (STAGING_PROGRESS
                        + (1.0f - STAGING_PROGRESS) * Math.min(1.0, units / totalUnits)));
            }
        }

        /**
         * Moves over the prims that have nothing to return.
         */
        private void skipEmpty() {
            while (index < primitives.size() && !hasData(primitives.get(index))) {
                index++;
            }
        }
    }
}
