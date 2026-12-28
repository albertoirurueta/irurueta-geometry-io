# Implementation plan — Skinning: joints and weights in `DataChunk`, glTF skins and CPU skinning (#92)

## Task summary

After #91 a scene has nodes, cameras, materials and animations, but skinned meshes are read as rigid ones. Add skins to the
scene, joints and weights to `DataChunk`, joint matrices to the pose, a utility that applies them on the CPU, and read all of
it from glTF. Without opting in with `setAnimationEnabled(true)`, every reader and writer behaves as today. The types fixed here
are reused by #93 (joint palettes), #94 (morph targets), #97 (COLLADA), #98 (binary and JSON) and #101 (USDA).

Source: GitHub issue #92
Base branch: develop
Evidence: text; target: pr

Decided by the user:

- **`ChunkSimplifier` keeps joints and weights.** Each vertex is given to the simplifier with one weight for each joint that its
  chunk uses, which `irurueta-geometry` interpolates as any other attribute. The largest ones are kept afterwards and
  normalised. No change is needed in `irurueta-geometry`. Its cost is heap in proportion to vertices x joints used by the chunk,
  which is documented.

Choices made on the user's behalf (challenge them in review):

- **Joint matrices go from the space of the mesh to the space of the scene**: `global(joint) * inverseBind(joint)`. glTF says that
  the transform of the node of a skinned mesh is ignored, so a renderer uses the identity as model matrix for a skinned chunk.
  Its node still decides its visibility.
- **Joint indices are `short[]`, unsigned**, and weights `float[]`: both can be uploaded to OpenGL ES as they are
  (`GL_UNSIGNED_SHORT` and `GL_FLOAT`). glTF has no joint indices over 65535.
- **The number of influences is an option of `AnimatableReader`** (4 by default, at least 1), because every animated format needs
  it. That interface has not been released, so adding methods to it breaks nobody. Every vertex has exactly that number of
  influences: the free ones have joint 0 and weight 0.
- **Weights are always normalised**, also when no influence is dropped. Negative and non-finite weights count as 0. A vertex
  without any positive weight gets weight 1 for joint 0, so that it does not collapse to the origin.
- **`DataChunk.applyTransform()` and `withTransformApplied()` remove the skin**, as they do with the node: the vertices are no longer
  in the space that the inverse bind matrices expect.
- **Only the skins used by a mesh that the scene reaches are read.** A file can have several scenes, and the joints of the
  other skins may not exist in the one that is read. A used skin with a joint that is not reached is a `GeometryDataException`.
- **Lenient cases of glTF**: a primitive without `JOINTS_0` and `WEIGHTS_0` under a node with a skin is a rigid chunk, and a
  primitive that has them under a node without skin too. A `JOINTS_n` without its `WEIGHTS_n` (or the opposite) is an error.
- **Skinned normals use the inverse transpose of the blended matrix**, which is right for any scale. If it does not exist, the
  normal of the chunk is copied.
- **`IndexedChunkBuilder`, `MeshStager` and `StagedMesh` do not change.** glTF does not use them (it goes through `ChunkSplitter`), and #97
  has their change among its requirements, with the first reader that needs it.
- **No `GeometryFeature` is added and no writer writes skins**: that is #98 and #99.
- **Linear blend skinning is implemented here**, as the epic plans (R14 is of this issue). `Transform4x4` has no weighted sum of
  matrices and no operation with a different matrix for each point; the Javadoc says so.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (C3, R5, epic AC5). A skinned mesh of more than 65535 vertices gives chunks of at most 65535, and vertices that were shared before splitting have the same position in both chunks at several times." | unit tests `ChunkSplitterTest` and `GLTFReaderTest`, with a generated grid | Task 7, Task 13.1 | text |
| 2 | "AC2 (R7, epic AC6). A mesh with more than 4 influences per vertex gives 4 weights that add up to 1." | unit tests `InfluenceSelectorTest`, `GLTFInfluenceReaderTest` and `GLTFReaderTest` | Task 2, Task 10, Task 13.2 | text |
| 3 | "AC3 (R9, R14, epic AC7). Positions computed only from the public data of a chunk and the joint matrices of a pose, as a shader would do, match those of the CPU utility." | unit tests `ChunkSkinnerTest` and `GLTFReaderTest`, which repeat the maths of a shader with the public API only | Task 12, Task 13.3 | text |
| 4 | "AC4 (R16). A glTF file equivalent to the Khronos sample `SimpleSkin` gives the expected positions at several times." | unit test `GLTFReaderTest`, with a file written by the test and positions computed by hand | Task 13.4 | text |
| 5 | "AC5 (C2). With animation disabled, a skinned file gives the same chunks as today. Existing tests pass unmodified." | unit test `GLTFReaderTest`, whole test suite, and `git diff develop -- src/test` reviewed | Task 13.5, Task 14 | text |
| 6 | "AC6. Simplifying a skinned chunk behaves as documented." | unit tests `ChunkMeshTest` and `ChunkSimplifierTest` | Task 8, Task 13.6 | text |
| 7 | "AC-DOC. `animations.adoc` (skinning, the vertex attributes and uniforms of a shader, the CPU fallback), `format-gltf.adoc`, `simplification.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 15 | none |

## Current code state

- **Model** (`com.irurueta.geometry.io`):
  - `Scene` (immutable, with `Builder`) has nodes, animations, cameras and materials; its Javadoc says that skins are still to
    come. `SceneCamera` is the precedent of an immutable element that nodes refer to.
  - `ScenePose` computes `globalMatrices` (`double`) in one lazy pass (`evaluate()`) and rounds to `float` when writing. No method
    allocates. `checkResult` and `round` are its helpers.
  - `DataChunk` has optional arrays per vertex, `node` and `transform`. `applyTransform()` clears the node;
    `withTransformApplied()` returns the same instance when there is no transform.
  - `AnimatableReader` is implemented only by `GLTFReader`. It is not in any release (last tag 1.7.1).
- **glTF** (`internal/gltf`):
  - `GLTFDocument.parse()` stores the positions of `nodes`, `cameras` and `animations`. `readCameras()`, `readNodeAttributes()` and
    `readAnimations()` parse on demand, so static readings do not check them. `skins`, and `skin` of the nodes, are skipped.
  - `GLTFPrimitiveReader.read` decodes a primitive in the heap, and `stage` copies it to a `ChunkStaging` file that
    `ChunkSplitter` divides, reading each array by windows in ascending order of vertices. Both read blocks of 4096
    elements. `JOINTS_n` and `WEIGHTS_n` are ignored. No test calls this class directly.
  - `GLTFAccessorReader.readFloats` converts normalised integers, `readInts` reads unsigned ones, and `GLTFAccessors.open`
    requires the exact type and number of elements. `TYPE_MAT4` exists in `GLTFFormat`.
  - `GLTFScene.Hierarchy.withContents` and `withAnimations` build the scene again through `copyScene()`, so whatever is added to a
    scene must be copied there.
  - `GLTFReader.GLTFReaderIterator.place` gives the node to each chunk, or applies the transform in a static reading.
    `Instance.node()` is the index of the node in the document (of the mesh when there are no nodes).
- **Splitting**: the record `ChunkSplitter.StoredChunk` has 16 components, and tests build it directly, so it must not change.
  `setOpacities` is the precedent of an extra array given to the splitter apart.
- **Simplifier**: `ChunkMesh.join` packs the attributes of each chunk in the extra attributes of a `TriangleMesh3D`, each chunk with
  its own layout, and `split` unpacks them. `irurueta-geometry` interpolates them when an edge collapses, with the same factor
  on both sides of a border between chunks.
- **Upstream** (`Transform4x4`): `multiply` and `normalMatrix` on `double[]`. `pom.xml` does not change.
- **Tests that build records or call methods directly**, whose signatures must stay: `GLTFDocument.NodeAttributes` (2 arguments),
  `GLTFScene.Hierarchy` (2) and `withContents` (3), `ChunkSplitter.StoredChunk` (16).
- **Precedents**: `.archive/implementation_plan_91.md` and `.archive/implementation_plan_76.md`.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of
  the user. Do not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, at most 7
  parameters, tests named `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests
  seeded from `SEED`.
- Do not modify or delete any existing test method or helper: only add.
- No change in `pom.xml`. Never commit `build-info.properties`.
- Matrices are column-major. Say in the Javadoc from which space to which space they go.
- Methods called for each frame allocate nothing except to report an error (and what Task 12 documents).
- Nothing is held in the heap in proportion to the vertices of the file: only in proportion to those of a chunk.
- Run tests through the `iru-gate-runner` agent, for example
  `Agent({description: "Run DataChunk tests", subagent_type: "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"DataChunkTest\"}) and report a compact summary"})`.

### Group 1 — Independent pieces

Parallelizable: yes — the three tasks edit different files and none uses the result of another

- [x] **Task 1. Add `SceneSkin`** _(java)_ — tests in SceneSkinTest (24 tests; 100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 1.1. Create `src/main/java/com/irurueta/geometry/io/SceneSkin.java`, a public final immutable class:

    ```java
    public static final int NO_SKELETON_ROOT = -1;
    public static final int MAX_JOINTS = 65536;       // joint indices are unsigned shorts
    public SceneSkin(String name, int[] joints, double[] inverseBindMatrices, int skeletonRoot)
    public String getName()                            // may be null
    public int getJointCount()
    public int getJoint(int joint)                     // index of its node in the scene
    public void getInverseBindMatrix(int joint, double[] result, int offset) // 16 values, column-major
    public int getSkeletonRoot()                       // index of a node, or NO_SKELETON_ROOT
    ```

    Arrays are copied. A null `inverseBindMatrices` means identities. `IllegalArgumentException` for: null or empty joints, more
    than `MAX_JOINTS`, a negative joint, a root under -1, a number of values that is not 16 per joint, values that are not
    finite, and getters out of range. Explain in the Javadoc that a matrix goes from the space of the mesh to that of the joint
    in the bind pose, and that the root is only information: it does not change any matrix.
  - [x] Task 1.2. Create `SceneSkinTest`: getters, defaults, copies of the arrays, offsets, and each error.
- [x] **Task 2. Add `InfluenceSelector`** _(java)_ — tests in InfluenceSelectorTest (19 tests; 100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 2.1. Create `src/main/java/com/irurueta/geometry/io/internal/core/InfluenceSelector.java`, public final and not
    instantiable, shared by the glTF reader and the simplifier:

    ```java
    public static void select(int[] candidateJoints, float[] candidateWeights, int candidateOffset, int candidateCount,
                              Target target, int vertex)
    public record Target(short[] joints, float[] weights, int influences) { }
    ```

    It writes the `influences` values of a vertex: the largest weights, divided by their sum (added in `double`). If all the
    candidates fit, they keep their order; otherwise they go from largest to smallest, and with equal weights the first
    candidate wins. Weights that are negative, zero or not finite are dropped, and the free places get joint 0 and weight 0.
    Without any positive weight, the first place gets joint 0 and weight 1. It allocates nothing.
  - [x] Task 2.2. Create `InfluenceSelectorTest`: fewer, as many and more candidates than places, ties, one influence, weights that do
    not add up to 1, NaN, infinite, negative and all zero weights, huge weights whose `float` sum overflows, joint 65535, no
    candidates, and neighbouring vertices of the target left untouched.
- [x] **Task 3. Parse skins in `GLTFDocument`** _(java)_ — tests added to GLTFDocumentTest (GLTFDocument 98.7% line, 96.3% branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 3.1. In `internal/gltf/GLTFFormat.java` add the missing names: `skins`, `skin`, `joints`, `inverseBindMatrices`, `skeleton`, and the
    prefixes `JOINTS_` and `WEIGHTS_`.
  - [x] Task 3.2. In `internal/gltf/GLTFDocument.java`, `parse()` stores the position of `skins` and skips it, so that `open` accepts and
    rejects the same files (C2). Add, parsed on demand as `readCameras()`:

    ```java
    public List<Skin> readSkins() throws IOException, GeometryDataException       // empty if there are none
    public record Skin(String name, int[] joints, int inverseBindMatrices, int skeleton) { } // -1 if absent
    ```

    Errors (`GeometryDataException`, with descriptions such as `skins[0].joints`): no joints, an empty list, a joint or a skeleton
    that is not a node, and an accessor out of range.
  - [x] Task 3.3. `NodeAttributes` gets a third component `skin` (-1 if absent) and keeps a constructor of two arguments for the
    existing tests. `parseNodeAttributes` reads it and checks it against the number of skins, counted as `countCameras()` does
    (share the code).
  - [x] Task 3.4. Add tests to `GLTFDocumentTest`: all the members, absent ones, no skins, `skins` before and after `nodes`, GLB, each
    error, node with and without skin, skin out of range, and a file with wrong skins that is still opened.

### Group 2 — Model

Parallelizable: yes — the tasks edit different files, and both only need `SceneSkin`

- [x] **Task 4. Hold skins in `Scene`** _(java)_ — implemented in `Scene.java`, tests added to SceneTest (Scene and Scene.Builder 100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 4.1. In `Scene.java` add `public List<SceneSkin> getSkins()` (unmodifiable, in order of addition) and
    `Builder.addSkin(SceneSkin skin)`, which returns its index and throws `IllegalArgumentException` if it is null or one of its
    joints or its root has not been added. Update the class Javadoc, which says that skins will be added.
  - [x] Task 4.2. Add tests to `SceneTest`: order, unmodifiable list, no skins, each error, reuse of the builder.
- [x] **Task 5. Joints and weights in `DataChunk`** _(java)_ — implemented in `DataChunk` and `ChunkChecks`, tests added to DataChunkTest and ChunkChecksTest (DataChunk 99.0% line, 93.3% branch; ChunkChecks 98.3% line, 100% branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 5.1. In `DataChunk.java` add, absent by default:

    ```java
    public static final int DEFAULT_INFLUENCES_PER_VERTEX = 4;
    public static final int MIN_INFLUENCES_PER_VERTEX = 1;
    public SceneSkin getSkin()                 // and setSkin, isSkinAvailable
    public short[] getJointIndicesData()       // and setJointIndicesData, isJointIndicesDataAvailable
    public float[] getJointWeightsData()       // and setJointWeightsData, isJointWeightsDataAvailable
    public int getInfluencesPerVertex()        // and setInfluencesPerVertex: IllegalArgumentException below 1
    ```

    Document that indices are unsigned (`Short.toUnsignedInt`) and refer to the joints of the skin, not to nodes, and that the
    bounding box of a skinned chunk is the one of its bind shape.
  - [x] Task 5.2. `applyTransform()` removes skin, joints and weights, also when there is no transform, as it does with the node.
    `withTransformApplied()` does not copy them when it creates a chunk. Document both.
  - [x] Task 5.3. `internal/core/ChunkChecks.check` checks that joints and weights are both present or both absent, their lengths, and
    that every joint is below the number of joints of the skin, if there is one. Chunks without them do no extra work.
  - [x] Task 5.4. Add tests to `DataChunkTest` and `ChunkChecksTest`: defaults, each setter, invalid number, both transform methods with
    and without transform, each wrong length, one array missing, joint out of range, joint over 32767, no skin.

### Group 3 — Pose, splitting, simplification and glTF skins

Parallelizable: yes — the tasks edit different files and only need Groups 1 and 2

- [x] **Task 6. Joint matrices in `ScenePose`** _(java)_ — tests in ScenePoseTest (ScenePose 100% line and branch coverage). Skins are matched by walking the list by index, because `List.contains` allocated in the full suite. No new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 6.1. Add `public void getJointMatrices(final SceneSkin skin, final float[] result, final int offset)`: 16 `float` per joint,
    one matrix after another in the order of the joints of the skin, each one `global(joint) * inverseBind(joint)`, computed in
    `double` on scratch arrays of the constructor. `IllegalArgumentException` if the skin is null or is not an instance of the
    scene, or the matrices do not fit; then nothing is written. State that they go from the space of the mesh to the space of
    the scene, and that they replace the matrix of the node of the chunk. Update the class Javadoc (memory).
  - [x] Task 6.2. Add tests to `ScenePoseTest`: values computed by hand with a moved, rotated and scaled chain; identity in the bind
    pose; joints that are not in the order of the nodes; a node that is a joint of two skins; after `blend` and `reset`; offsets
    that leave the rest untouched; each error; no allocation.
- [x] **Task 7. Carry joints and weights through `ChunkSplitter`** _(java)_ — tests in ChunkStagingTest and ChunkSplitterTest (ChunkSplitter 100% line, 99.3% branch; ChunkStaging 97.8% line, 100% branch). No new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 7.1. In `internal/core/ChunkStaging.java` add `putShort(int value)`, as `putInt`.
  - [x] Task 7.2. In `internal/core/ChunkSplitter.java` add `setInfluences(StoredArray joints, StoredArray weights)`, as `setOpacities`: joints
    are unsigned shorts and weights floats, with the same number of components, which becomes the influences per vertex of
    the chunks. Read them with the same windows as the other arrays (new `readShorts`). `StoredChunk` does not change.
  - [x] Task 7.3. Add tests to `ChunkStagingTest` and `ChunkSplitterTest`: with and without indices, triangles that refer to vertices in
    any order, joints over 32767, a number of influences other than 4, vertices shared by two chunks with the same values in
    both, and no joints or weights when they are not set.
- [x] **Task 8. Keep joints and weights in `ChunkMesh`** _(java)_ — tests in ChunkMeshTest (ChunkMesh 100% line, 99.4% branch; ChunkSimplifier, Javadoc only, 97.2% line, 98.3% branch). No new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 8.1. In `internal/core/ChunkMesh.java`, a chunk with joints adds one extra component for each joint that it uses with a weight
    over 0, in ascending order of joint, so that ties are resolved equally in all the chunks. `joinExtra` writes its weights
    there (adding those of a repeated joint), and `splitExtra` gets the influences back with `InfluenceSelector`. `copyProperties`
    copies the skin and the number of influences. Compute the joints used once for each chunk and call. The existing
    `requireArrayLength` covers the larger arrays.
  - [x] Task 8.2. Update the Javadoc of `ChunkMesh` and `ChunkSimplifier`: what is kept, that the error is measured in the pose in which the
    chunks are (the bind shape), and that the heap grows with vertices x joints used.
  - [x] Task 8.3. Add tests to `ChunkMeshTest`: `split(join(chunks))` gives the same joints and weights by vertex; chunks with different
    skins and numbers of joints; a skinned and a rigid chunk; joints over 32767; a chunk without indices; inputs not modified.
- [x] **Task 9. Read the skins of glTF** _(java)_ — tests in GLTFSkinReaderTest and GLTFSceneTest (GLTFSkinReader 100% line and branch; GLTFScene 98.3% line, 94.7% branch). No new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 9.1. In `internal/gltf/GLTFScene.java` add `Hierarchy.withSkins(List<SceneSkin> skins)`, which builds the scene again with
    them, and make `copyScene()` copy the skins. `withContents` and `withAnimations` keep their signatures and lose nothing.
  - [x] Task 9.2. Create `internal/gltf/GLTFSkinReader.java` (public final), created with the document, the buffers and the hierarchy:

    ```java
    /** One element for each skin of the document, null for those that no reached node with a mesh uses. */
    public List<SceneSkin> read(List<GLTFDocument.NodeAttributes> attributes) throws IOException, GeometryDataException
    ```

    Joints and root become indices of the scene through `sceneNodes`. A joint that is not reached is a `GeometryDataException` that
    starts with `skins[i]`; a root that is not reached becomes `NO_SKELETON_ROOT`. The accessor of inverse bind matrices must be
    `MAT4` of floats, with finite values and at least one element per joint (the rest are ignored); it is read by blocks.
  - [x] Task 9.3. Create `GLTFSkinReaderTest` (order of nodes different from the document, absent matrices, more matrices than joints,
    fewer, wrong type, not finite, joint and root not reached, skin of another scene that is ignored, skin shared by two
    nodes) and add tests to `GLTFSceneTest`: `withSkins` before and after `withContents` and `withAnimations` loses nothing.
- [x] **Task 10. Read influences by blocks** _(java)_ — tests in GLTFInfluenceReaderTest (100% line, 97.6% branch). No new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 10.1. Create `internal/gltf/GLTFInfluenceReader.java` (package-private, final). A factory opens every pair `JOINTS_n` and
    `WEIGHTS_n` from 0 until the first number that is absent, and gives null when there is none:

    ```java
    static GLTFInfluenceReader open(GLTFDocument document, GLTFAccessors accessors, Map<String, Integer> attributes,
                                    long count, int jointCount) throws IOException, GeometryDataException
    void readBlock(long start, int n, InfluenceSelector.Target target) throws IOException, GeometryDataException
    ```

    Joints are `VEC4` of unsigned bytes or shorts, not normalised, and weights `VEC4` of floats or normalised unsigned bytes or
    shorts. `GeometryDataException` for another type, a pair with one part missing, and a joint that is not in the skin with a
    weight over 0 (with weight 0 it is ignored). Memory is that of a block, whatever the number of vertices.
  - [x] Task 10.2. Create `GLTFInfluenceReaderTest`: each component type, one, two and three pairs, 1, 2, 4 and 8 influences, more than one
    block, and each error.

### Group 4 — glTF reader and CPU skinning

Parallelizable: yes — Task 11 edits the glTF reader and Task 12 adds a new class; both only need Groups 1 to 3

- [x] **Task 11. Give skinned chunks from `GLTFReader`** _(java)_ — tests added to GLTFReaderTest (GLTFReader 98.3% line, 94.8% branch; GLTFPrimitiveReader 99.6% line, 97.6% branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 11.1. In `AnimatableReader.java` add `int getInfluencesPerVertex()` and `void setInfluencesPerVertex(int influences) throws
    LockedException`: 4 by default, `IllegalArgumentException` below 1, only used in animated reading. Update its Javadoc with skins.
  - [x] Task 11.2. In `internal/gltf/GLTFPrimitiveReader.java`, `read` and `stage` get a parameter `Skinning` (a public nested record with the
    `SceneSkin` and the number of influences, or null for a rigid chunk). `read` fills the arrays in one pass. `stage` writes the
    joints and then the weights, in two passes, because the arrays of the file are contiguous, and returns a record with the
    `StoredChunk` and both `StoredArray` (null if there are none). Check array lengths with `checkedLength`. With a null `Skinning`
    nothing is opened, read or checked. Update the class Javadoc, which says that these attributes are ignored.
  - [x] Task 11.3. In `GLTFReader.java`: implement the option; in `animatedHierarchy` read the skins, put them in the scene and keep the
    skin of each node of the document; pass it for each instance; call `setInfluences` on the splitter; and set the skin of
    the chunks that have joints, also in every piece of a divided primitive. Release the state in `releaseResources`. A
    static reading does not parse skins. Update the class Javadoc: skins, rigid cases, what is an error.
  - [x] Task 11.4. Add tests to `GLTFReaderTest`: option (default, invalid, locked); a mesh used by two nodes with different skins; both
    rigid cases; a wrong skin fails with animation enabled, leaves the reader unlocked and without temporary files, and is
    read with animation disabled.
- [x] **Task 12. Add `ChunkSkinner`** _(java)_ — tests in ChunkSkinnerTest (ChunkSkinner 100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues. It also rejects, before writing, a joint index with a weight other than 0 that is not a joint of the skin.
  - [x] Task 12.1. Create `src/main/java/com/irurueta/geometry/io/ChunkSkinner.java`, a public final class with an empty constructor:

    ```java
    public void skin(DataChunk chunk, ScenePose pose, float[] positions, int positionsOffset,
                     float[] normals, int normalsOffset)      // normals may be null: they are not computed
    ```

    For each vertex it adds the matrices of its joints multiplied by their weights, and applies the result to its position and,
    as inverse transpose (`Transform4x4.normalMatrix`), to its normal, which is normalised. If that matrix does not exist, the
    normal of the chunk is copied. The results are in the space of the scene. The chunk does not change, and its own arrays
    can be the destination only if the caller accepts losing the bind shape: say it in the Javadoc.
    `IllegalArgumentException`, before writing anything, for: null chunk or pose, a chunk without positions, joints, weights or
    skin, normals asked for a chunk without them, a skin of another scene, and arrays that are too short.
  - [x] Task 12.2. State in the Javadoc that the only allocation is the array of joint matrices, which grows when a skin has more joints
    than any before; that instances are not thread safe; and why the weighted sum is done here (`Transform4x4` has none).
  - [x] Task 12.3. Create `ChunkSkinnerTest`: bind pose gives the original vertices; one and several joints against values computed by
    hand; the same result as a shader written in the test with only the public API; normals with non-uniform scale and with a
    scale of 0; null normals; offsets; joints over 32767; other numbers of influences; each error; no allocation in repeated
    calls; several threads with an instance each.

### Group 5 — Acceptance tests

Parallelizable: yes — it is a single task

- [x] **Task 13. Prove the acceptance criteria from files** _(java)_ — tests added to GLTFReaderTest and ChunkSimplifierTest (additions only; no main code defect found). Full suite 10988 tests, 0 failures; coverage 98.77% line, 94.88% branch (GLTFReader 98.7% line, ChunkSimplifier 97.2%); test Checkstyle 0 and Javadoc without errors.
  - [x] Task 13.1. `GLTFReaderTest`: a generated skinned grid of 300 x 300 vertices (over 65535), read with the default limit of the other
    readers (`setMaxVerticesInChunk(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK)`, because `GLTFReader` has no limit by default): every chunk has at
    most 65535 vertices, and vertices that share their position in the bind shape have exactly the same skinned position in all
    the chunks at several times of an animation of the joints. Also with triangles in random order.
  - [x] Task 13.2. A mesh with `JOINTS_1` and `WEIGHTS_1`, in floats and normalised bytes and shorts: 4 weights that add up to 1 with a
    tolerance of 1e-6, which are the largest ones, both in the heap and divided.
  - [x] Task 13.3. Positions computed in the test only from `getVerticesCoordinatesData`, `getJointIndicesData`, `getJointWeightsData` and
    `getJointMatrices` match those of `ChunkSkinner` at several times.
  - [x] Task 13.4. A file equivalent to `SimpleSkin` (10 vertices in a strip, two joints, the second one moved up by 1 and turning around z
    with keyframes, weights in quarters), written by the test, against positions computed by hand at, between and
    outside keyframes. The node of the mesh has a transform, which must be ignored.
  - [x] Task 13.5. The same skinned files with animation disabled give chunks with the same data as an equal file without `skins`, `JOINTS_n`
    and `WEIGHTS_n`, and without skin, joints and weights.
  - [x] Task 13.6. `ChunkSimplifierTest`: a skinned surface in two chunks gives fewer triangles, valid joints, weights that add up to 1,
    the same skin, and no gaps between the chunks at several poses.

### Group 6 — Verification

Parallelizable: yes — it is a single task

- [x] **Task 14. Check compatibility, memory and speed** _(java)_ — 10988 tests, 0 failures, 2 skipped; coverage 98.77% line, 94.88% branch; test diff and public API additions only; Checkstyle (main, test), PMD, CPD and SpotBugs 0; Javadoc without errors. Random order was not measured on the file over 2 GB.
  - [x] Task 14.1. Whole build and test suite, `git diff develop -- src/test` with only additions, and `javap -protected` of the public types
    against `develop` with only additions.
  - [x] Task 14.2. With files generated in the scratchpad (never in the repository) and `-Xmx200m`: time and memory of a static reading
    against `develop`, and of an animated reading of a skinned mesh of several million vertices, in order and with faces in
    random order. Also the time of `ChunkSkinner` for a chunk of 65535 vertices. Keep the figures for the documentation.
  - [x] Task 14.3. Checkstyle (main and test), PMD, CPD and SpotBugs at 0, and Javadoc of main and tests without errors, with the commands of
    `CLAUDE.md`. Update in `CLAUDE.md` the number of tests, the coverage and the row of `irurueta-geometry` (`Transform4x4` is now also
    used by `ChunkSkinner`).

### Group 7 — Documentation

Parallelizable: yes — it is a single task

- [x] **Task 15. Update the documentation (AC-DOC)** — updated `animations.adoc`, `format-gltf.adoc`, `simplification.adoc`, `whats-new.adoc`, `index.adoc`, `CHANGELOG.md` and `README.md`; Antora build without warnings, 6 Mermaid diagrams pass, Java examples compile. The GLSL shader was not compiled (no tool available).
  - [x] Task 15.1. Run `/iru-update-docs` for:
    - `docs/modules/ROOT/pages/animations.adoc`: skins and their joints; joints and weights of a chunk; the vertex attributes
      (`GL_UNSIGNED_SHORT` read as integers, `GL_FLOAT`) and the uniform with the joint matrices; an example of a GLSL ES 3.0 vertex
      shader; the identity as model matrix; the CPU fallback with `ChunkSkinner`; the bounding box of the bind shape; the class
      diagram, the complete example and the sections "Not read yet" and "Related classes". Say that a skeleton with
      many joints may not fit in the uniforms, which #93 solves.
    - `docs/modules/ROOT/pages/format-gltf.adoc`: skins, `JOINTS_n` and `WEIGHTS_n`, accepted types, the number of influences, rigid cases and
      errors; and what `GLTFWriter` does not write.
    - `docs/modules/ROOT/pages/simplification.adoc`: skinned chunks are kept, how, and how much heap they need.
    - `docs/modules/ROOT/pages/whats-new.adoc`, `CHANGELOG.md`, `README.md` and the table of `DataChunk` in `index.adoc`.
  - [x] Task 15.2. Build the site (`cd docs && npm run build`) without warnings, and validate the Mermaid diagrams with the commands of
    `CLAUDE.md`, restoring `node_modules/.package-lock.json` afterwards.
