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
package com.irurueta.geometry.io;

import com.irurueta.geometry.io.internal.collada.COLLADAFormat;
import com.irurueta.geometry.io.internal.collada.COLLADASceneReader;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.StagedScene;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * Reads 3D meshes stored in COLLADA files ({@code .dae}, versions 1.4 and 1.5). Data is read in chunks containing a
 * limited number of vertices.
 * <p>
 * The geometries, materials (effects), textures and the visual scene are read. By default the scene graph is flattened:
 * the transforms of the nodes are applied to the coordinates of each instance, and animations, animation clips and
 * cameras are skipped without being parsed, so a file where they are wrong is still read. Skin weights and morph
 * targets are not parsed either, and a skinned or morphed mesh is read in its bind shape. Lights, physics and splines
 * are never read. A {@code lookat} places the node as a camera that looks at the interest point: its matrix goes from
 * the space of the camera to that of the parent.
 * <p>
 * When animated reading is enabled with {@link #setAnimationEnabled(boolean)}, the hierarchy is given by
 * {@link #getScene()} and the chunks keep the coordinates of their mesh (with the {@code bind_shape_matrix} of a
 * controller applied) and refer to their node, as described in {@link AnimatableReader}. The scene has:
 * <ul>
 *     <li>A node for each node of the visual scene, with a copy of the subtree for each {@code instance_node}, named
 *     after its {@code name} or else its {@code id}. Its transform is the list of its {@code matrix},
 *     {@code translate}, {@code rotate}, {@code scale}, {@code skew} and {@code lookat} elements, as
 *     {@link TransformOperation} named after their {@code sid}. Without a {@code scene} there is a root node for each
 *     geometry. All nodes are visible.</li>
 *     <li>The cameras that are instanced, perspective and orthographic (a camera with only {@code xfov} is defined by
 *     its horizontal field of view), and the materials that the chunks use.</li>
 *     <li>The animations: one for each animation clip, whose times start at 0, and another one for the animations that
 *     no clip uses; without clips, a single one. A channel can animate a whole operation, one of its members
 *     ({@code .X}, {@code .ANGLE}, {@code (i)}, {@code (i)(j)} of a matrix in column {@code i} and row {@code j}), the
 *     {@code ambient}, {@code diffuse}, {@code specular}, {@code emission}, {@code transparent} and
 *     {@code transparency} of an effect (which give the colors and the opacity of the materials), or a value of a
 *     camera, or the weights of a {@code morph}. The interpolations are {@code LINEAR}, {@code STEP},
 *     {@code BEZIER} and {@code HERMITE}, and can be mixed. Times are in seconds and angles in radians. Animations
 *     never change a {@link Material}.</li>
 *     <li>A skin for each {@code skin} controller that is instanced. Its joints are found by their {@code sid} under
 *     the {@code skeleton} elements of the instance (in the whole scene without them), or else by their {@code id},
 *     or else by their {@code sid} in the whole scene. The
 *     chunks have {@link #getInfluencesPerVertex()} joints and weights per vertex, and a joint palette when there is a
 *     limit of joints (see {@link #setMaxJointsInChunk(int)}). The joint index {@code -1} of the specification, the
 *     bind shape, is one more joint: a root node without name that is added to the scene, with the identity as
 *     transform and as inverse bind matrix, so that its vertices stay in the space of the scene. A vertex without a
 *     positive weight uses it. A skin without {@code joints} and {@code vertex_weights} is rigid.</li>
 *     <li>The morph targets of each {@code morph} controller, with methods {@code NORMALIZED} and {@code RELATIVE},
 *     and their rest weights in the node of the instance. Targets change positions but not normals: the chunks keep
 *     the normals of the base geometry and {@link MorphTarget#getNormalDeltas()} is null. A skin whose source is a
 *     morph gives chunks with both.</li>
 * </ul>
 * Channels whose target does not exist or is not modelled by the scene (lights, shininess, the joints and weights of
 * skins, textures, {@code extra}) are skipped. {@link #read()} fails with a {@link GeometryDataException} for another interpolation,
 * such as {@code BSPLINE} or {@code CARDINAL}, wrong keyframes, a value that is animated twice in an animation, an
 * animation that cannot be represented (both {@code transparency} and {@code transparent}, a field of view of a camera
 * with {@code xfov} and {@code yfov}, or its {@code aspect_ratio}), a camera that is used and is not valid, or too many
 * channels. It also fails, naming the controller, for a joint that is not in the scene, wrong counts, a target with
 * another number of positions, an unknown morph method, or a chain of controllers other than geometry, skin, morph and
 * skin of a morph whose inner controller deforms. Keyframes are held in the heap, so their memory grows with their number; copies of a node share them.
 * <p>
 * Coordinates are returned as stored, with no change of units or up axis: {@link #getMetersPerUnit()} and
 * {@link #getUpAxis()} give the units and the up axis that the document declares, once it has been read. Textures are
 * referred to by file name: the diffuse texture map of a material has the name stored in the document, and writers
 * request the image from their listener or find it next to the source file.
 * <p>
 * Each geometry is staged in temporary storage out of the heap when it is read, so bounded memory is used whatever the
 * size of the file.
 */
public class COLLADAReader extends AbstractStagedReader implements AnimatableReader {

    /**
     * Number of bytes of the start of the file that are used to validate it.
     */
    static final int HEAD_SIZE = 4096;

    /**
     * Shift that gives the limit of the memory of the staging of primitives.
     */
    private static final int BUFFER_SHIFT = 22;

    /**
     * Limit of the memory of the staging of primitives, in integers.
     */
    private static final long MAX_BUFFERED_INTS = 1L << BUFFER_SHIFT;

    /**
     * Size of a unit in meters that is assumed when the document does not say.
     */
    private static final double DEFAULT_METERS_PER_UNIT = 1.0;

    /**
     * Size in meters of a unit of the document.
     */
    private double metersPerUnit = DEFAULT_METERS_PER_UNIT;

    /**
     * Up axis of the document.
     */
    private COLLADAUpAxis upAxis = COLLADAUpAxis.Y;

    /**
     * Whether the hierarchy of the file is kept instead of being flattened.
     */
    private boolean animationEnabled;

    /**
     * Scene of the last reading, or null if animated reading is not enabled or no file has been read.
     */
    private Scene scene;

    /**
     * Scene that has been staged, which becomes that of this reader when reading succeeds.
     */
    private Scene stagedHierarchy;

    /**
     * Number of influences of each vertex of a skinned chunk.
     */
    private int influencesPerVertex = DataChunk.DEFAULT_INFLUENCES_PER_VERTEX;

    /**
     * Maximum number of joints of a skinned chunk, or {@link #UNLIMITED_JOINTS}.
     */
    private int maxJointsInChunk = UNLIMITED_JOINTS;

    /**
     * Constructor.
     */
    public COLLADAReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public COLLADAReader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException if an I/O error occurs.
     */
    public COLLADAReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public COLLADAReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of reading progress and when
     *                 reading process starts or finishes.
     */
    public COLLADAReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of reading progress and when
     *                           reading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public COLLADAReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to be notified of reading progress and when
     *                 reading process starts or finishes.
     * @throws IOException if an I/O error occurs.
     */
    public COLLADAReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param listener           listener to be notified of reading progress and when
     *                           reading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when reading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public COLLADAReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Gets the format of the file that was read.
     *
     * @return {@link GeometryFormat#COLLADA}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.COLLADA;
    }

    /**
     * Determines if provided file is a valid file that can be read by this reader.
     * A file is valid if its root element is {@code COLLADA}. The file access is left at the start of the file, so the
     * file can be validated several times and read afterwards.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            final var head = new byte[HEAD_SIZE];
            fileAccess.seek(0);
            final var length = Math.max(fileAccess.read(head, 0, HEAD_SIZE), 0);
            return COLLADAFormat.isColladaHead(head, length);
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Gets the size of a unit of the document that was read, in meters. Coordinates are not scaled by it.
     *
     * @return meters per unit, 1 if the document does not say or before reading a file.
     */
    public double getMetersPerUnit() {
        return metersPerUnit;
    }

    /**
     * Gets the up axis of the document that was read. Coordinates are not rotated by it.
     *
     * @return up axis, {@link COLLADAUpAxis#Y} if the document does not say or before reading a file.
     */
    public COLLADAUpAxis getUpAxis() {
        return upAxis;
    }

    /**
     * Reads the file and returns an iterator over its chunks. In an animated reading, the scene is available with
     * {@link #getScene()} when this method returns.
     *
     * @return iterator over the chunks.
     * @throws LockedException       if this reader is locked.
     * @throws NotReadyException     if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is corrupted or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        final var iterator = super.read();
        scene = stagedHierarchy;
        stagedHierarchy = null;
        return iterator;
    }

    // CPD-OFF: the settings of AnimatableReader are those of GLTFReader, which has another superclass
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
     * Gets the number of joint influences that each vertex of a skinned chunk has. It is 4 by default, and it is only
     * used in animated reading.
     *
     * @return number of influences of each vertex, at least 1.
     * @see AnimatableReader#getInfluencesPerVertex()
     */
    @Override
    public int getInfluencesPerVertex() {
        return influencesPerVertex;
    }

    /**
     * Sets the number of joint influences that each vertex of a skinned chunk has. When a file has more for a vertex,
     * those with the largest weights are kept, and when it has fewer, the free places have joint 0 and weight 0. The
     * weights of a vertex add up to 1. It is only used in animated reading.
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
     * Sets the maximum number of joints that a skinned chunk uses, which gives every skinned chunk a joint palette.
     * Primitives that use more joints are divided into several chunks. It is only used in animated reading.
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

    // CPD-ON

    /**
     * Reads the file into a staged scene.
     *
     * @param progress reports the progress of the staging.
     * @return staged scene, which the caller must close.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    @Override
    StagedScene stage(final Progress progress) throws IOException, GeometryDataException {
        metersPerUnit = DEFAULT_METERS_PER_UNIT;
        upAxis = COLLADAUpAxis.Y;
        scene = null;
        stagedHierarchy = null;
        final var colladaReader = new COLLADASceneReader(MAX_BUFFERED_INTS, animationEnabled, influencesPerVertex);
        try (var in = progress.wrap(Files.newInputStream(file.toPath()), file.length())) {
            final var staged = colladaReader.read(in);
            metersPerUnit = colladaReader.getMetersPerUnit();
            upAxis = COLLADAUpAxis.of(colladaReader.getUpAxis());
            stagedHierarchy = staged.getScene();
            return staged;
        }
    }

    /**
     * Gets the maximum number of joints of a chunk of a skinned instance, which is the one that has been set.
     *
     * @return maximum number of joints, or {@link #UNLIMITED_JOINTS}.
     */
    @Override
    int getMaxJointsOfStagedChunk() {
        return maxJointsInChunk;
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
}
