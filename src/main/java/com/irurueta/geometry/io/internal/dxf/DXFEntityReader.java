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
package com.irurueta.geometry.io.internal.dxf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.StagedScene;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleConsumer;
import java.util.function.Function;

/**
 * Reads the entities of a DXF file (text or binary) into staged meshes and instances of them, with the groups of
 * {@link DXFGroupReader}. The subset that is read:
 * <ul>
 * <li>{@code TABLES}: the layers ({@code LAYER}: name 2, colour 62 and true colour 420).</li>
 * <li>{@code BLOCKS} and {@code ENTITIES}: {@code 3DFACE} (corners 10-13, 20-23 and 30-33; a triangle when the last
 * two corners are equal or the last one is missing), {@code POLYLINE} polyface meshes (bit 64 of the code 70) with
 * their {@code VERTEX} entities (bits 128 and 64: a position; bit 128: a face of 71 to 74, 1-based, where a negative
 * index is an invisible edge and 0 ends the list) up to {@code SEQEND}, {@code MESH} (vertices 92, 10, 20, 30 and
 * faces 93, 90) and {@code INSERT} (block 2, point 10-30, scale 41-43, rotation 50, array 70, 71, 44, 45 and
 * extrusion 210-230, with the arbitrary axis algorithm). Any other entity is skipped, as are the entities of the
 * paper space (code 67 equal to 1).</li>
 * </ul>
 * One mesh is staged for each layer of the entities and for each layer of every block, named as the layer, so that the
 * chunks that come from it carry the name of the layer. The key of the group of primitives of a mesh (and so of its
 * material) is the layer and the colour: the true colour (420), else the colour index (62; 256 is the colour of the
 * layer, and 0 the colour of the block, which is the one of the {@code INSERT} that contains the entity), as given by
 * {@link DXFColors}. Colours are the diffuse colour of the material. Blocks are expanded: every {@code INSERT} gives
 * one instance of each mesh of its block for each cell of its array, with the composed transform (nested inserts too).
 * Groups that precede the first data group of a {@code MESH} (layer and colour) must be before it, as every writer
 * does. A reference to a block that does not exist is ignored.
 * <p>
 * The equal corners of consecutive faces are joined through a table of fixed size ({@link DXFVertexCache}), because
 * {@code 3DFACE} repeats every vertex. Limits: {@link #MAX_DEPTH} levels of nested inserts and
 * {@link #MAX_INSTANCES} instances (and inserts), and a cycle of inserts is a {@link GeometryDataException}, as are
 * wrong indices of faces and truncated files. Memory depends on the number of layers, blocks and inserts, not on the
 * number of vertices: the buffers of all the meshes that are being filled share one limit
 * ({@link #MAX_BUFFERED_BYTES}; when it is exceeded all of them are written and released), and the table of equal
 * corners is one for the whole file. Each layer of each container still takes a small fixed amount of memory and, until
 * its container ends, two open temporary files. Instances of this class read one file.
 */
public final class DXFEntityReader {

    /**
     * Maximum depth of nested inserts.
     */
    static final int MAX_DEPTH = 64;

    /**
     * Maximum number of instances (and of inserts that are visited) of a file.
     */
    static final long MAX_INSTANCES = 1_000_000L;

    /**
     * Limit of the memory of the buffers of all the meshes that are being filled, in bytes.
     */
    static final long MAX_BUFFERED_BYTES = 8L * 1024 * 1024;

    /**
     * Color of the primitives that have none.
     */
    static final int NO_COLOR = -1;

    /**
     * Color of the primitives that take the one of their block.
     */
    static final int COLOR_BY_BLOCK = -2;

    /**
     * Shift that gives the limit of the memory of the staging of primitives.
     */
    private static final int BUFFER_SHIFT = 22;

    /**
     * Limit of the memory of the staging of primitives, in integers.
     */
    private static final long MAX_BUFFERED_INTS = 1L << BUFFER_SHIFT;

    /**
     * Mask of the number of groups between two notifications of progress, minus one.
     */
    private static final long PROGRESS_MASK = 1023L;

    /**
     * Mask of the 24 bits of a true colour.
     */
    private static final int RGB_MASK = 0xFFFFFF;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Name of the entity of the vertices of a polyline.
     */
    private static final String VERTEX = "VERTEX";

    /**
     * Number of corners of a quadrilateral.
     */
    private static final int QUAD = 4;

    /**
     * Number of corners of a triangle.
     */
    private static final int TRIANGLE = 3;

    /**
     * Bit of the flags of a polyline that marks a polyface mesh.
     */
    private static final int POLYFACE = 64;

    /**
     * Bit of the flags of a vertex of a polyface mesh.
     */
    private static final int MESH_VERTEX = 128;

    /**
     * Bit of the flags of a vertex of a polyface mesh that marks a position.
     */
    private static final int POSITION_VERTEX = 64;

    /**
     * Index of the colour of the layer that has none declared.
     */
    private static final int DEFAULT_LAYER_COLOR = 7;

    /**
     * Name of the layer of an entity that declares none.
     */
    private static final String DEFAULT_LAYER = "0";

    /**
     * Number of degrees of a half turn.
     */
    private static final double HALF_TURN = 180.0;

    /**
     * Threshold of the arbitrary axis algorithm (1/64).
     */
    private static final double AXIS_THRESHOLD = 1.0 / 64.0;

    /**
     * Number of values of a 4 x 4 matrix.
     */
    private static final int MATRIX_SIZE = 16;

    /**
     * Index of the x coordinate of the point of an insert.
     */
    private static final int V_X = 0;

    /**
     * Index of the y coordinate of the point of an insert.
     */
    private static final int V_Y = 1;

    /**
     * Index of the z coordinate of the point of an insert.
     */
    private static final int V_Z = 2;

    /**
     * Index of the x scale of an insert.
     */
    private static final int V_SX = 3;

    /**
     * Index of the y scale of an insert.
     */
    private static final int V_SY = 4;

    /**
     * Index of the z scale of an insert.
     */
    private static final int V_SZ = 5;

    /**
     * Index of the rotation of an insert, in degrees.
     */
    private static final int V_ROTATION = 6;

    /**
     * Index of the spacing of the columns of an insert.
     */
    private static final int V_COLUMN_SPACING = 7;

    /**
     * Index of the spacing of the rows of an insert.
     */
    private static final int V_ROW_SPACING = 8;

    /**
     * Index of the x component of the extrusion of an insert.
     */
    private static final int V_EX = 9;

    /**
     * Index of the y component of the extrusion of an insert.
     */
    private static final int V_EY = 10;

    /**
     * Index of the z component of the extrusion of an insert.
     */
    private static final int V_EZ = 11;

    /**
     * Number of values of an insert.
     */
    private static final int V_COUNT = 12;

    /**
     * Reader of groups.
     */
    private final DXFGroupReader groups;

    /**
     * Length of the file in bytes, to notify the progress.
     */
    private final long length;

    /**
     * Receives the fraction of the file that has been read.
     */
    private final DoubleConsumer progress;

    /**
     * Layers, by name in upper case.
     */
    private final Map<String, LayerInfo> layers = new HashMap<>();

    /**
     * Blocks, by name in upper case.
     */
    private final Map<String, Block> blocks = new HashMap<>();

    /**
     * Every container that was created, to delete the files of the meshes that are not used.
     */
    private final List<Block> containers = new ArrayList<>();

    /**
     * Container of the entities of the section {@code ENTITIES}.
     */
    private final Block entities = new Block(new double[TRIANGLE]);

    /**
     * Meshes (one for each layer) of the container that is being read.
     */
    private final Map<String, LayerMesh> openMeshes = new LinkedHashMap<>();

    /**
     * Meshes that are being filled and hold buffered data.
     */
    private final List<LayerMesh> buffering = new ArrayList<>();

    /**
     * Table that joins the equal corners of consecutive faces of each mesh.
     */
    private final DXFVertexCache cache = new DXFVertexCache();

    /**
     * Materials, by color.
     */
    private final Map<Integer, Material> materials = new HashMap<>();

    /**
     * Meshes that are in an instance of the scene.
     */
    private final Map<StagedMesh<?>, Boolean> instanced = new IdentityHashMap<>();

    /**
     * Corners of the face being read: x, y and z of each one.
     */
    private final double[] face = new double[QUAD * TRIANGLE];

    /**
     * Whether any group of each corner of the face being read was found.
     */
    private final boolean[] cornerSeen = new boolean[QUAD];

    /**
     * Indices of the face vertex being read.
     */
    private final int[] vertexFace = new int[QUAD];

    /**
     * Coordinates of the vertex being read.
     */
    private final double[] vertex = new double[TRIANGLE];

    /**
     * Values of the insert being read.
     */
    private final double[] insertValues = new double[V_COUNT];

    /**
     * Base point of the block being read.
     */
    private final double[] blockBase = new double[TRIANGLE];

    /**
     * Corners of the polygon that is staged.
     */
    private int[] corners = new int[QUAD];

    /**
     * Limit of the memory of the buffers of the meshes that are being filled, in bytes.
     */
    private final long maxBufferedBytes;

    /**
     * Memory of the buffers of the meshes that are being filled, in bytes.
     */
    private long bufferedBytes;

    /**
     * Number of meshes that were created, used to identify them.
     */
    private int meshesCreated;

    /**
     * Section that is being read.
     */
    private Section section = Section.NONE;

    /**
     * Kind of the entity that is being read.
     */
    private Kind kind = Kind.NONE;

    /**
     * Container that receives the entities, or {@code null}.
     */
    private Block current;

    /**
     * Whether {@code EOF} was found.
     */
    private boolean finished;

    /**
     * Layer of the entity being read.
     */
    private String layer = DEFAULT_LAYER;

    /**
     * Colour index of the entity being read.
     */
    private int colorIndex;

    /**
     * True colour of the entity being read, or -1.
     */
    private int trueColor;

    /**
     * Whether the entity being read is in the paper space.
     */
    private boolean paperSpace;

    /**
     * Flags of the entity being read.
     */
    private int flags;

    /**
     * Name of the layer, block or inserted block being read.
     */
    private String entityName;

    /**
     * Number of columns of the insert being read.
     */
    private int insertColumns;

    /**
     * Number of rows of the insert being read.
     */
    private int insertRows;

    /**
     * Number of inserts that were read.
     */
    private long insertsRead;

    /**
     * Mesh of the polyface mesh that is open, or {@code null}.
     */
    private LayerMesh polyMesh;

    /**
     * Key of the primitives of the polyface mesh that is open.
     */
    private MaterialKey polyKey;

    /**
     * Index of the first position of the polyface mesh that is open.
     */
    private int polyBase;

    /**
     * Number of positions of the polyface mesh that is open.
     */
    private int polyVertices;

    /**
     * Mesh of the {@code MESH} entity being read, or {@code null}.
     */
    private LayerMesh meshMesh;

    /**
     * Key of the primitives of the {@code MESH} entity being read.
     */
    private MaterialKey meshKey;

    /**
     * Index of the first position of the {@code MESH} entity being read.
     */
    private int meshBase;

    /**
     * Number of vertices that the {@code MESH} entity declares.
     */
    private int meshVertexCount;

    /**
     * Number of vertices of the {@code MESH} entity read.
     */
    private int meshRead;

    /**
     * Number of integers of the list of faces of the {@code MESH} entity that remain.
     */
    private long meshFaceInts;

    /**
     * Number of corners that the face of the {@code MESH} entity being read has, or -1 if its count is next.
     */
    private int meshFaceNeed = -1;

    /**
     * Number of corners of the face of the {@code MESH} entity read so far.
     */
    private int meshFaceLength;

    /**
     * Key of the last primitive.
     */
    private MaterialKey lastKey;

    /**
     * Constructor.
     *
     * @param groups   reader of groups, at the start of the file.
     * @param length   length of the file in bytes, used to notify the progress (0 if unknown).
     * @param progress receives the fraction of the file that has been read, or {@code null}.
     */
    public DXFEntityReader(final DXFGroupReader groups, final long length, final DoubleConsumer progress) {
        this(groups, length, progress, MAX_BUFFERED_BYTES);
    }

    /**
     * Constructor with a limit of the memory of the buffers.
     *
     * @param groups           reader of groups, at the start of the file.
     * @param length           length of the file in bytes, used to notify the progress (0 if unknown).
     * @param progress         receives the fraction of the file that has been read, or {@code null}.
     * @param maxBufferedBytes limit of the memory of the buffers of all the meshes that are being filled, in bytes.
     */
    DXFEntityReader(final DXFGroupReader groups, final long length, final DoubleConsumer progress,
                    final long maxBufferedBytes) {
        this.maxBufferedBytes = maxBufferedBytes;
        this.groups = groups;
        this.length = length;
        this.progress = progress;
        containers.add(entities);
    }

    /**
     * Reads the file and adds the instances of its meshes to the scene. When it fails, the files of all the meshes
     * are deleted (the ones in the scene are deleted when the scene is closed).
     *
     * @param scene scene that receives the instances.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated or malformed, or has a cycle of inserts or too many
     *                               instances.
     */
    public void read(final StagedScene scene) throws IOException, GeometryDataException {
        try {
            parse();
            final var expansions = new long[1];
            final var active = new HashSet<String>();
            expand(scene, entities, null, NO_COLOR, 0, active, expansions);
            closeUnused();
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            closeAll();
            throw e;
        } finally {
            closeOpen();
        }
    }

    /**
     * Reads all the groups.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated or malformed.
     */
    private void parse() throws IOException, GeometryDataException {
        var count = 0L;
        while (!finished && groups.next()) {
            if (groups.getCode() == DXFGroupCodes.TYPE) {
                endEntity();
                beginEntity(groups.getString().trim());
            } else {
                property();
            }
            count++;
            if (progress != null && length > 0 && (count & PROGRESS_MASK) == 0) {
                progress.accept(groups.getPosition() / (double) length);
            }
        }
        endEntity();
        kind = Kind.NONE;
        if (!finished && section != Section.NONE) {
            throw new GeometryDataException("DXF file is truncated: a section was not closed");
        }
        finishContainer();
    }

    /**
     * Starts an entity.
     *
     * @param type type of the entity.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private void beginEntity(final String type) throws IOException, GeometryDataException {
        if (polyMesh != null && !VERTEX.equals(type) && !"SEQEND".equals(type)) {
            polyMesh = null;
        }
        layer = DEFAULT_LAYER;
        colorIndex = DXFColors.BY_LAYER;
        trueColor = -1;
        paperSpace = false;
        flags = 0;
        entityName = null;
        meshMesh = null;
        switch (type) {
            case "SECTION" -> kind = Kind.SECTION;
            case "ENDSEC" -> {
                finishContainer();
                current = null;
                section = Section.NONE;
                kind = Kind.NONE;
            }
            case "ENDBLK" -> {
                finishContainer();
                current = null;
                kind = Kind.NONE;
            }
            case "EOF" -> {
                finished = true;
                kind = Kind.NONE;
            }
            case "LAYER" -> {
                kind = section == Section.TABLES ? Kind.LAYER : Kind.NONE;
                colorIndex = DEFAULT_LAYER_COLOR;
            }
            case "BLOCK" -> {
                kind = section == Section.BLOCKS ? Kind.BLOCK : Kind.NONE;
                Arrays.fill(blockBase, 0.0);
            }
            default -> beginGeometry(type);
        }
    }

    /**
     * Starts an entity of the sections of blocks and entities.
     *
     * @param type type of the entity.
     */
    private void beginGeometry(final String type) {
        if (current == null) {
            kind = Kind.NONE;
            return;
        }
        switch (type) {
            case "3DFACE" -> {
                kind = Kind.FACE;
                Arrays.fill(face, 0.0);
                Arrays.fill(cornerSeen, false);
            }
            case "POLYLINE" -> kind = Kind.POLYLINE;
            case VERTEX -> {
                kind = Kind.VERTEX;
                Arrays.fill(vertex, 0.0);
                Arrays.fill(vertexFace, 0);
            }
            case "MESH" -> {
                kind = Kind.MESH;
                meshVertexCount = -1;
                meshRead = 0;
                meshFaceInts = 0;
                meshFaceNeed = -1;
                meshFaceLength = 0;
            }
            case "INSERT" -> {
                kind = Kind.INSERT;
                Arrays.fill(insertValues, 1.0);
                insertValues[V_X] = 0.0;
                insertValues[V_Y] = 0.0;
                insertValues[V_Z] = 0.0;
                insertValues[V_ROTATION] = 0.0;
                insertValues[V_COLUMN_SPACING] = 0.0;
                insertValues[V_ROW_SPACING] = 0.0;
                insertValues[V_EX] = 0.0;
                insertValues[V_EY] = 0.0;
                insertColumns = 1;
                insertRows = 1;
            }
            default -> kind = Kind.NONE;
        }
    }

    /**
     * Handles a group of the entity that is being read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private void property() throws IOException, GeometryDataException {
        final var code = groups.getCode();
        if (kind == Kind.NONE) {
            return;
        }
        if (kind == Kind.SECTION) {
            if (code == DXFGroupCodes.NAME) {
                beginSection(groups.getString().trim());
            }
            return;
        }
        switch (code) {
            case DXFGroupCodes.LAYER -> layer = groups.getString().trim();
            case DXFGroupCodes.COLOR -> colorIndex = groups.getInt();
            case DXFGroupCodes.TRUE_COLOR -> trueColor = groups.getInt() & RGB_MASK;
            case DXFGroupCodes.PAPER_SPACE -> paperSpace = groups.getInt() == 1;
            default -> kindProperty(code);
        }
    }

    /**
     * Starts a section.
     *
     * @param name name of the section.
     */
    private void beginSection(final String name) {
        section = switch (name) {
            case "TABLES" -> Section.TABLES;
            case "BLOCKS" -> Section.BLOCKS;
            case "ENTITIES" -> Section.ENTITIES;
            default -> Section.OTHER;
        };
        current = section == Section.ENTITIES ? entities : null;
        kind = Kind.NONE;
    }

    /**
     * Handles a group that is specific to the kind of the entity.
     *
     * @param code group code.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private void kindProperty(final int code) throws IOException, GeometryDataException {
        switch (kind) {
            case FACE -> faceProperty(code);
            case POLYLINE -> {
                if (code == DXFGroupCodes.FLAGS) {
                    flags = groups.getInt();
                }
            }
            case VERTEX -> vertexProperty(code);
            case MESH -> meshProperty(code);
            case INSERT -> insertProperty(code);
            case LAYER -> layerProperty(code);
            case BLOCK -> blockProperty(code);
            default -> {
                // nothing to read
            }
        }
    }

    /**
     * Handles a group of a {@code 3DFACE}.
     *
     * @param code group code.
     * @throws GeometryDataException if the value is not a number.
     */
    private void faceProperty(final int code) throws GeometryDataException {
        final var corner = code % DXFGroupCodes.AXIS_STEP;
        if (code >= DXFGroupCodes.X && code < DXFGroupCodes.AXES_END && corner < QUAD) {
            face[(code / DXFGroupCodes.AXIS_STEP - 1) * QUAD + corner] = groups.getDouble();
            cornerSeen[corner] = true;
        }
    }

    /**
     * Handles a group of a {@code VERTEX}.
     *
     * @param code group code.
     * @throws GeometryDataException if the value is not a number.
     */
    private void vertexProperty(final int code) throws GeometryDataException {
        switch (code) {
            case DXFGroupCodes.X -> vertex[0] = groups.getDouble();
            case DXFGroupCodes.Y -> vertex[1] = groups.getDouble();
            case DXFGroupCodes.Z -> vertex[2] = groups.getDouble();
            case DXFGroupCodes.FLAGS -> flags = groups.getInt();
            case DXFGroupCodes.FACE_1, DXFGroupCodes.FACE_2, DXFGroupCodes.FACE_3, DXFGroupCodes.FACE_4 ->
                    vertexFace[code - DXFGroupCodes.FACE_1] = groups.getInt();
            default -> {
                // not used
            }
        }
    }

    /**
     * Handles a group of a {@code MESH}.
     *
     * @param code group code.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private void meshProperty(final int code) throws IOException, GeometryDataException {
        switch (code) {
            case DXFGroupCodes.MESH_VERTEX_COUNT -> {
                if (meshVertexCount < 0 && !paperSpace) {
                    meshVertexCount = groups.getInt();
                    if (meshVertexCount < 0) {
                        throw new GeometryDataException("DXF MESH has a negative number of vertices");
                    }
                    meshMesh = meshFor(layer);
                    meshKey = keyOf();
                    meshBase = meshMesh.count;
                }
            }
            case DXFGroupCodes.X -> vertex[0] = groups.getDouble();
            case DXFGroupCodes.Y -> vertex[1] = groups.getDouble();
            case DXFGroupCodes.Z -> {
                vertex[2] = groups.getDouble();
                if (meshMesh != null && meshRead < meshVertexCount) {
                    meshMesh.addPosition((float) vertex[0], (float) vertex[1], (float) vertex[2]);
                    meshRead++;
                }
            }
            case DXFGroupCodes.MESH_FACE_ITEMS -> {
                if (meshMesh != null) {
                    meshFaceInts = groups.getLong();
                }
            }
            case DXFGroupCodes.MESH_FACE_ITEM -> {
                if (meshMesh != null && meshFaceInts > 0) {
                    meshFaceValue(groups.getInt());
                }
            }
            default -> {
                // not used
            }
        }
    }

    /**
     * Handles an integer of the list of faces of a {@code MESH}: the number of corners, and then their indices.
     *
     * @param value value of the group.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the index is out of range.
     */
    private void meshFaceValue(final int value) throws IOException, GeometryDataException {
        meshFaceInts--;
        if (meshFaceNeed < 0) {
            if (value < 0) {
                throw new GeometryDataException("DXF MESH face has a negative number of corners");
            }
            if (value > 0) {
                meshFaceNeed = value;
                meshFaceLength = 0;
            }
            return;
        }
        if (value < 0 || value >= meshRead) {
            throw new GeometryDataException("DXF MESH face index out of range: " + value);
        }
        ensureCorners(meshFaceLength + 1);
        corners[meshFaceLength++] = meshBase + value;
        if (meshFaceLength == meshFaceNeed) {
            meshFaceNeed = -1;
            emit(meshMesh, meshKey, meshFaceLength);
        }
    }

    /**
     * Handles a group of an {@code INSERT}.
     *
     * @param code group code.
     * @throws GeometryDataException if the value is malformed.
     */
    private void insertProperty(final int code) throws GeometryDataException {
        switch (code) {
            case DXFGroupCodes.NAME -> entityName = groups.getString().trim();
            case DXFGroupCodes.X -> insertValues[V_X] = groups.getDouble();
            case DXFGroupCodes.Y -> insertValues[V_Y] = groups.getDouble();
            case DXFGroupCodes.Z -> insertValues[V_Z] = groups.getDouble();
            case DXFGroupCodes.SCALE_X -> insertValues[V_SX] = groups.getDouble();
            case DXFGroupCodes.SCALE_Y -> insertValues[V_SY] = groups.getDouble();
            case DXFGroupCodes.SCALE_Z -> insertValues[V_SZ] = groups.getDouble();
            case DXFGroupCodes.ROTATION -> insertValues[V_ROTATION] = groups.getDouble();
            case DXFGroupCodes.COLUMN_SPACING -> insertValues[V_COLUMN_SPACING] = groups.getDouble();
            case DXFGroupCodes.ROW_SPACING -> insertValues[V_ROW_SPACING] = groups.getDouble();
            case DXFGroupCodes.FLAGS -> insertColumns = Math.max(groups.getInt(), 1);
            case DXFGroupCodes.FACE_1 -> insertRows = Math.max(groups.getInt(), 1);
            case DXFGroupCodes.EXTRUSION_X -> insertValues[V_EX] = groups.getDouble();
            case DXFGroupCodes.EXTRUSION_Y -> insertValues[V_EY] = groups.getDouble();
            case DXFGroupCodes.EXTRUSION_Z -> insertValues[V_EZ] = groups.getDouble();
            default -> {
                // not used
            }
        }
    }

    /**
     * Handles a group of a {@code LAYER} entry. Its colour index and true colour are read as those of any entity.
     *
     * @param code group code.
     */
    private void layerProperty(final int code) {
        if (code == DXFGroupCodes.NAME) {
            entityName = groups.getString().trim();
        }
    }

    /**
     * Handles a group of a {@code BLOCK}.
     *
     * @param code group code.
     * @throws GeometryDataException if the value is not a number.
     */
    private void blockProperty(final int code) throws GeometryDataException {
        switch (code) {
            case DXFGroupCodes.NAME -> entityName = groups.getString().trim();
            case DXFGroupCodes.X -> blockBase[0] = groups.getDouble();
            case DXFGroupCodes.Y -> blockBase[1] = groups.getDouble();
            case DXFGroupCodes.Z -> blockBase[2] = groups.getDouble();
            default -> {
                // not used
            }
        }
    }

    /**
     * Finishes the entity that was being read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the entity is malformed.
     */
    private void endEntity() throws IOException, GeometryDataException {
        switch (kind) {
            case LAYER -> {
                if (entityName != null) {
                    layers.put(upper(entityName), new LayerInfo(colorIndex, trueColor));
                }
            }
            case BLOCK -> startBlock();
            case FACE -> addFace();
            case POLYLINE -> startPolyline();
            case VERTEX -> addVertex();
            case MESH -> endMeshEntity();
            case INSERT -> addInsert();
            default -> {
                // nothing to finish
            }
        }
    }

    /**
     * Starts the container of a block.
     */
    private void startBlock() {
        final var name = entityName == null ? "" : entityName;
        current = new Block(blockBase.clone());
        containers.add(current);
        blocks.put(upper(name), current);
    }

    /**
     * Stages a {@code 3DFACE}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the face has fewer than 3 corners.
     */
    private void addFace() throws IOException, GeometryDataException {
        if (paperSpace) {
            return;
        }
        if (!cornerSeen[0] || !cornerSeen[1] || !cornerSeen[2]) {
            throw new GeometryDataException("DXF 3DFACE has fewer than 3 corners");
        }
        final var triangle = !cornerSeen[TRIANGLE]
                || (face[TRIANGLE] == face[2] && face[QUAD + TRIANGLE] == face[QUAD + 2]
                && face[2 * QUAD + TRIANGLE] == face[2 * QUAD + 2]);
        final var count = triangle ? TRIANGLE : QUAD;
        final var target = meshFor(layer);
        ensureCorners(count);
        for (var i = 0; i < count; i++) {
            corners[i] = target.sharedPosition((float) face[i], (float) face[QUAD + i], (float) face[2 * QUAD + i]);
        }
        target.addPolygon(keyOf(), corners, count);
    }

    /**
     * Opens the mesh of a polyface mesh, whose vertices follow.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void startPolyline() throws IOException {
        if (!paperSpace && (flags & POLYFACE) != 0) {
            polyMesh = meshFor(layer);
            polyKey = keyOf();
            polyBase = polyMesh.count;
            polyVertices = 0;
        }
    }

    /**
     * Adds a vertex of the polyface mesh that is open: a position or a face.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index of a face is out of range.
     */
    private void addVertex() throws IOException, GeometryDataException {
        if (polyMesh == null || (flags & MESH_VERTEX) == 0) {
            return;
        }
        if ((flags & POSITION_VERTEX) != 0) {
            polyMesh.addPosition((float) vertex[0], (float) vertex[1], (float) vertex[2]);
            polyVertices++;
            return;
        }
        var count = 0;
        ensureCorners(QUAD);
        while (count < QUAD && vertexFace[count] != 0) {
            final var index = Math.abs(vertexFace[count]);
            if (index > polyVertices) {
                throw new GeometryDataException("DXF polyface index out of range: " + vertexFace[count]);
            }
            corners[count++] = polyBase + index - 1;
        }
        emit(polyMesh, polyKey, count);
    }

    /**
     * Checks that the list of faces of a {@code MESH} was complete.
     *
     * @throws GeometryDataException if it was not.
     */
    private void endMeshEntity() throws GeometryDataException {
        if (meshMesh != null && meshFaceInts > 0) {
            throw new GeometryDataException("DXF MESH face list is truncated");
        }
        meshMesh = null;
    }

    /**
     * Registers an {@code INSERT} in the current container.
     *
     * @throws GeometryDataException if there are too many inserts.
     */
    private void addInsert() throws GeometryDataException {
        if (paperSpace || entityName == null) {
            return;
        }
        if (++insertsRead > MAX_INSTANCES) {
            throw new GeometryDataException("DXF file has too many inserts");
        }
        current.inserts.add(new Insert(entityName, colorOf(), insertColumns, insertRows, insertValues.clone()));
    }

    /**
     * Stages a primitive of 1 to many corners.
     *
     * @param target mesh.
     * @param key    key of the primitive.
     * @param count  number of corners; fewer than 1 stages nothing.
     * @throws IOException if an I/O error occurs.
     */
    private void emit(final LayerMesh target, final MaterialKey key, final int count) throws IOException {
        if (count == 1) {
            target.addPoint(key, corners);
        } else if (count == 2) {
            target.addLine(key, corners);
        } else if (count >= TRIANGLE) {
            target.addPolygon(key, corners, count);
        }
    }

    /**
     * Makes the array of corners hold at least some corners.
     *
     * @param needed number of corners.
     */
    private void ensureCorners(final int needed) {
        if (corners.length < needed) {
            corners = Arrays.copyOf(corners, Math.max(needed, corners.length * 2));
        }
    }

    /**
     * Gets the key of the primitives of the entity being read.
     *
     * @return key.
     */
    private MaterialKey keyOf() {
        final var color = colorOf();
        if (lastKey == null || lastKey.color() != color || !lastKey.layer().equals(layer)) {
            lastKey = new MaterialKey(layer, color);
        }
        return lastKey;
    }

    /**
     * Resolves the colour of the entity being read: its true colour, else its colour index (256 is the colour of its
     * layer and 0 the one of its block).
     *
     * @return colour as 0xRRGGBB, {@link #COLOR_BY_BLOCK} or {@link #NO_COLOR}.
     */
    private int colorOf() {
        if (trueColor >= 0) {
            return trueColor;
        }
        final var index = Math.abs(colorIndex);
        if (index == DXFColors.BY_BLOCK) {
            return COLOR_BY_BLOCK;
        }
        if (DXFColors.isColor(index)) {
            return DXFColors.rgbOf(index);
        }
        return layerColorOf(layer);
    }

    /**
     * Gets the colour of a layer.
     *
     * @param name name of the layer.
     * @return colour as 0xRRGGBB, or {@link #NO_COLOR} if the layer is not defined.
     */
    private int layerColorOf(final String name) {
        final var info = layers.get(upper(name));
        if (info == null) {
            return NO_COLOR;
        }
        if (info.trueColor() >= 0) {
            return info.trueColor();
        }
        final var index = Math.abs(info.colorIndex());
        return DXFColors.rgbOf(DXFColors.isColor(index) ? index : DEFAULT_LAYER_COLOR);
    }

    /**
     * Gets the mesh of a layer of the container that is being read, creating it if needed.
     *
     * @param name name of the layer.
     * @return mesh.
     * @throws IOException if a temporary file cannot be created.
     */
    private LayerMesh meshFor(final String name) throws IOException {
        var result = openMeshes.get(name);
        if (result == null) {
            result = new LayerMesh(name, ++meshesCreated);
            openMeshes.put(name, result);
        }
        return result;
    }

    /**
     * Accounts for the memory of the buffers of a mesh after data was added to it, and releases the buffers of all
     * the meshes when the limit is exceeded.
     *
     * @param mesh mesh that received data.
     * @throws IOException if the buffers cannot be written.
     */
    private void account(final LayerMesh mesh) throws IOException {
        final var bytes = mesh.stager.bufferedBytes();
        if (bytes == mesh.buffered) {
            return;
        }
        if (mesh.buffered == 0) {
            buffering.add(mesh);
        }
        bufferedBytes += bytes - mesh.buffered;
        mesh.buffered = bytes;
        if (bufferedBytes > maxBufferedBytes) {
            for (final var other : buffering) {
                other.stager.releaseBuffers();
                other.buffered = 0;
            }
            buffering.clear();
            bufferedBytes = 0;
        }
    }

    /**
     * Forgets the accounting of the buffers of the meshes that are no longer being filled.
     */
    private void forgetOpen() {
        openMeshes.clear();
        buffering.clear();
        bufferedBytes = 0;
    }

    /**
     * Finishes the meshes of the container that is being read and adds them to it.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is out of range.
     */
    private void finishContainer() throws IOException, GeometryDataException {
        if (current != null) {
            for (final var result : openMeshes.values()) {
                result.finish(current);
            }
        }
        forgetOpen();
    }

    /**
     * Adds the instances of the meshes of a container, and expands its inserts.
     *
     * @param scene      scene.
     * @param block      container.
     * @param matrix     transform of the container (column-major), or {@code null} for the identity.
     * @param inherited  colour that the entities that take the one of their block have.
     * @param depth      depth of the container.
     * @param active     names (in upper case) of the blocks that contain the container.
     * @param expansions counter of instances and inserts.
     * @throws GeometryDataException if a limit is exceeded or there is a cycle.
     */
    private void expand(final StagedScene scene, final Block block, final double[] matrix, final int inherited,
                        final int depth, final Set<String> active, final long[] expansions)
                                throws GeometryDataException {
        final Function<MaterialKey, Material> function =
                key -> materialOf(key.color() == COLOR_BY_BLOCK ? inherited : key.color());
        for (final var mesh : block.meshes) {
            count(expansions);
            instanced.put(mesh, Boolean.TRUE);
            scene.add(mesh, matrix, null, function);
        }
        for (final var insert : block.inserts) {
            expandInsert(scene, insert, matrix, inherited, depth, active, expansions);
        }
    }

    /**
     * Expands an insert: the block that it refers to once for each cell of its array.
     *
     * @param scene      scene.
     * @param insert     insert.
     * @param parent     transform of the container of the insert, or {@code null}.
     * @param inherited  colour that the entities that take the one of their block have in the container.
     * @param depth      depth of the container.
     * @param active     names (in upper case) of the blocks that contain the insert.
     * @param expansions counter of instances and inserts.
     * @throws GeometryDataException if a limit is exceeded or there is a cycle.
     */
    private void expandInsert(final StagedScene scene, final Insert insert, final double[] parent,
                              final int inherited, final int depth, final Set<String> active,
                              final long[] expansions) throws GeometryDataException {
        if (depth >= MAX_DEPTH) {
            throw new GeometryDataException("DXF inserts are nested more than " + MAX_DEPTH + " levels");
        }
        final var name = upper(insert.block());
        final var target = blocks.get(name);
        if (target == null) {
            return;
        }
        if (!active.add(name)) {
            throw new GeometryDataException("DXF insert of the block " + insert.block() + " contains itself");
        }
        try {
            final var color = insert.color() == COLOR_BY_BLOCK ? inherited : insert.color();
            for (var row = 0; row < insert.rows(); row++) {
                for (var column = 0; column < insert.columns(); column++) {
                    count(expansions);
                    final var local = insertMatrix(insert.values(), column, row, target.base);
                    final var matrix = parent == null ? local : GLTFScene.multiply(parent, local);
                    expand(scene, target, matrix, color, depth + 1, active, expansions);
                }
            }
        } finally {
            active.remove(name);
        }
    }

    /**
     * Counts an instance or an insert.
     *
     * @param expansions counter.
     * @throws GeometryDataException if the limit is exceeded.
     */
    private static void count(final long[] expansions) throws GeometryDataException {
        if (++expansions[0] > MAX_INSTANCES) {
            throw new GeometryDataException("DXF file has more than " + MAX_INSTANCES + " instances");
        }
    }

    /**
     * Gets the material of a colour.
     *
     * @param color colour as 0xRRGGBB, or a negative value for none.
     * @return material, or {@code null} if there is no colour.
     */
    private Material materialOf(final int color) {
        if (color < 0) {
            return null;
        }
        return materials.computeIfAbsent(color, c -> {
            final var result = new Material();
            result.setDiffuseColor((short) ((c >> Short.SIZE) & BYTE_MASK), (short) ((c >> Byte.SIZE) & BYTE_MASK),
                    (short) (c & BYTE_MASK));
            return result;
        });
    }

    /**
     * Deletes the files of the meshes that no instance uses.
     */
    private void closeUnused() {
        for (final var block : containers) {
            for (final var mesh : block.meshes) {
                if (!instanced.containsKey(mesh)) {
                    mesh.close();
                }
            }
        }
    }

    /**
     * Deletes the files of all the meshes.
     */
    private void closeAll() {
        for (final var block : containers) {
            for (final var mesh : block.meshes) {
                mesh.close();
            }
        }
    }

    /**
     * Deletes the files of the meshes that are being filled.
     */
    private void closeOpen() {
        for (final var result : openMeshes.values()) {
            result.close();
        }
        forgetOpen();
    }

    /**
     * Converts a name to upper case, as names of layers and blocks are case insensitive.
     *
     * @param name name.
     * @return upper case name.
     */
    private static String upper(final String name) {
        return name.toUpperCase(Locale.ROOT);
    }

    /**
     * Builds the transform of a cell of an insert: the scale, the rotation about the extrusion axis, the translation
     * to the point (in the coordinates of the object, with the offset of the cell rotated) and the change of
     * coordinates of the arbitrary axis algorithm, after moving the base point of the block to the origin.
     *
     * @param values values of the insert.
     * @param column column of the cell.
     * @param row    row of the cell.
     * @param base   base point of the block.
     * @return matrix in column-major order.
     */
    private static double[] insertMatrix(final double[] values, final int column, final int row,
                                         final double[] base) {
        final var normal = normalOf(values[V_EX], values[V_EY], values[V_EZ]);
        final var ax = axisX(normal);
        final var ay = cross(normal, ax);
        final var angle = Math.toRadians(values[V_ROTATION] % (2 * HALF_TURN));
        final var cos = Math.cos(angle);
        final var sin = Math.sin(angle);
        final var cx = column * values[V_COLUMN_SPACING];
        final var cy = row * values[V_ROW_SPACING];
        final var qx = values[V_X] + cx * cos - cy * sin;
        final var qy = values[V_Y] + cx * sin + cy * cos;
        final var qz = values[V_Z];
        final var result = new double[MATRIX_SIZE];
        final var scaleX = values[V_SX];
        final var scaleY = values[V_SY];
        final var scaleZ = values[V_SZ];
        for (var i = 0; i < TRIANGLE; i++) {
            final var c0 = ax[i] * scaleX * cos + ay[i] * scaleX * sin;
            final var c1 = -ax[i] * scaleY * sin + ay[i] * scaleY * cos;
            final var c2 = normal[i] * scaleZ;
            result[i] = c0;
            result[QUAD + i] = c1;
            result[2 * QUAD + i] = c2;
            result[QUAD * TRIANGLE + i] = ax[i] * qx + ay[i] * qy + normal[i] * qz
                    - (c0 * base[0] + c1 * base[1] + c2 * base[2]);
        }
        result[MATRIX_SIZE - 1] = 1.0;
        return result;
    }

    /**
     * Normalizes an extrusion direction.
     *
     * @param x x component.
     * @param y y component.
     * @param z z component.
     * @return unit vector, or the z axis if the vector is null.
     */
    private static double[] normalOf(final double x, final double y, final double z) {
        final var norm = Math.sqrt(x * x + y * y + z * z);
        if (norm < Double.MIN_NORMAL) {
            return new double[]{0.0, 0.0, 1.0};
        }
        return new double[]{x / norm, y / norm, z / norm};
    }

    /**
     * Gets the x axis of the coordinates of an object with the arbitrary axis algorithm.
     *
     * @param normal unit extrusion direction.
     * @return unit vector.
     */
    private static double[] axisX(final double[] normal) {
        final var small = Math.abs(normal[0]) < AXIS_THRESHOLD && Math.abs(normal[1]) < AXIS_THRESHOLD;
        final var axis = small
                ? new double[]{normal[2], 0.0, -normal[0]}
                : new double[]{-normal[1], normal[0], 0.0};
        final var norm = Math.sqrt(axis[0] * axis[0] + axis[1] * axis[1] + axis[2] * axis[2]);
        return new double[]{axis[0] / norm, axis[1] / norm, axis[2] / norm};
    }

    /**
     * Cross product.
     *
     * @param a first vector.
     * @param b second vector.
     * @return {@code a x b}.
     */
    private static double[] cross(final double[] a, final double[] b) {
        return new double[]{
                a[1] * b[2] - a[2] * b[1],
                a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]
        };
    }

    /**
     * Key of a group of primitives: their layer and colour.
     *
     * @param layer name of the layer.
     * @param color colour as 0xRRGGBB, {@link #COLOR_BY_BLOCK} or {@link #NO_COLOR}.
     */
    record MaterialKey(String layer, int color) {
    }

    /**
     * Sections of a file.
     */
    private enum Section {
        /**
         * Outside any section.
         */
        NONE,
        /**
         * Tables, which have the layers.
         */
        TABLES,
        /**
         * Blocks.
         */
        BLOCKS,
        /**
         * Entities.
         */
        ENTITIES,
        /**
         * Any other section, which is skipped.
         */
        OTHER
    }

    /**
     * Kinds of entities that are read.
     */
    private enum Kind {
        /**
         * Entity that is skipped.
         */
        NONE,
        /**
         * Start of a section.
         */
        SECTION,
        /**
         * Entry of the table of layers.
         */
        LAYER,
        /**
         * Start of a block.
         */
        BLOCK,
        /**
         * {@code 3DFACE}.
         */
        FACE,
        /**
         * {@code POLYLINE}.
         */
        POLYLINE,
        /**
         * {@code VERTEX}.
         */
        VERTEX,
        /**
         * {@code MESH}.
         */
        MESH,
        /**
         * {@code INSERT}.
         */
        INSERT
    }

    /**
     * Colour of a layer.
     *
     * @param colorIndex colour index (negative if the layer is off).
     * @param trueColor  true colour, or -1.
     */
    private record LayerInfo(int colorIndex, int trueColor) {
    }

    /**
     * Insert of a block.
     *
     * @param block   name of the block.
     * @param color   colour of the insert, as {@link #colorOf()}.
     * @param columns number of columns of the array.
     * @param rows    number of rows of the array.
     * @param values  point, scale, rotation, spacing and extrusion.
     */
    private record Insert(String block, int color, int columns, int rows, double[] values) {
    }

    /**
     * Container of meshes and inserts: the entities or a block.
     */
    private static final class Block {

        /**
         * Base point of the block.
         */
        private final double[] base;

        /**
         * Meshes, one for each layer.
         */
        private final List<StagedMesh<MaterialKey>> meshes = new ArrayList<>();

        /**
         * Inserts.
         */
        private final List<Insert> inserts = new ArrayList<>();

        /**
         * Constructor.
         *
         * @param base base point.
         */
        private Block(final double[] base) {
            this.base = base;
        }
    }

    /**
     * Mesh that is being filled with the entities of a layer.
     */
    private final class LayerMesh implements AutoCloseable {

        /**
         * Stager of the mesh.
         */
        private final MeshStager<MaterialKey> stager = new MeshStager<>(MAX_BUFFERED_INTS);

        /**
         * Identifier of the mesh in the table of equal corners.
         */
        private final int id;

        /**
         * Memory of the buffers of the stager that has been accounted for, in bytes.
         */
        private int buffered;

        /**
         * Number of positions.
         */
        private int count;

        /**
         * Number of primitives.
         */
        private long primitives;

        /**
         * Constructor.
         *
         * @param name name of the layer.
         * @param id   identifier of the mesh.
         * @throws IOException if a temporary file cannot be created.
         */
        private LayerMesh(final String name, final int id) throws IOException {
            this.id = id;
            try {
                stager.beginMesh(name, 1);
            } catch (final IOException | RuntimeException e) {
                stager.close();
                throw e;
            }
        }

        /**
         * Deletes the files of the mesh.
         */
        @Override
        public void close() {
            stager.close();
        }

        /**
         * Adds a position.
         *
         * @param x x coordinate.
         * @param y y coordinate.
         * @param z z coordinate.
         * @return index of the position.
         * @throws IOException if an I/O error occurs.
         */
        private int addPosition(final float x, final float y, final float z) throws IOException {
            stager.addPosition(x, y, z);
            account(this);
            return count++;
        }

        /**
         * Adds a position, or reuses a recent equal one.
         *
         * @param x x coordinate.
         * @param y y coordinate.
         * @param z z coordinate.
         * @return index of the position.
         * @throws IOException if an I/O error occurs.
         */
        private int sharedPosition(final float x, final float y, final float z) throws IOException {
            final var found = cache.find(id, x, y, z);
            if (found >= 0) {
                return found;
            }
            final var index = addPosition(x, y, z);
            cache.store(id, x, y, z, index);
            return index;
        }

        /**
         * Stages a polygon.
         *
         * @param key   key.
         * @param array corners.
         * @param n     number of corners.
         * @throws IOException if an I/O error occurs.
         */
        private void addPolygon(final MaterialKey key, final int[] array, final int n) throws IOException {
            stager.addPolygon(key, array, n);
            primitives++;
            account(this);
        }

        /**
         * Stages a line.
         *
         * @param key   key.
         * @param array corners.
         * @throws IOException if an I/O error occurs.
         */
        private void addLine(final MaterialKey key, final int[] array) throws IOException {
            stager.addLine(key, array);
            primitives++;
            account(this);
        }

        /**
         * Stages a point.
         *
         * @param key   key.
         * @param array corners.
         * @throws IOException if an I/O error occurs.
         */
        private void addPoint(final MaterialKey key, final int[] array) throws IOException {
            stager.addPoint(key, array);
            primitives++;
            account(this);
        }

        /**
         * Finishes the mesh and adds it to a container; a mesh without primitives is discarded.
         *
         * @param block container.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if an index is out of range.
         */
        private void finish(final Block block) throws IOException, GeometryDataException {
            if (primitives == 0) {
                stager.close();
            } else {
                block.meshes.add(stager.endMesh());
            }
        }
    }
}
