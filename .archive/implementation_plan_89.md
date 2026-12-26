# Implementation plan — Scene model, `AnimatableReader` and glTF node hierarchy without flattening (#89)

## Task summary

An external renderer needs the node hierarchy of a 3D file, not only flattened meshes. Add the public scene data model, a
pose that gives the matrices of every node, and the opt-in interface `AnimatableReader`, implemented by `GLTFReader`. No
animation is evaluated yet. Without opting in, every reader and writer behaves as today. The names fixed here are used by
all the later sub-issues of the epic (#82).

Source: GitHub issue #89
Base branch: develop
Evidence: text; target: pr

Choices made on the user's behalf (challenge them in review):

- **Names**: `Scene`, `SceneNode`, `NodeTransform`, `TransformOperation`, `ScenePose` and `AnimatableReader`. They are clear
  without the `Geometry` prefix, and the epic already uses `Scene`. `ScenePose` and not `Pose`, because the library also
  handles the poses of cameras (`SfMImage`).
- **A chunk with a node also keeps its transform, set to the global matrix of the rest pose.** `DataChunk.getTransform()`
  already means "not applied yet", and every writer and `ChunkSimplifier` use it. Without it, converting a file read with
  animation enabled would silently write every mesh at the origin. A renderer uses the matrix of the pose **instead of** the
  transform, never both. Identity is null, as today.
- **`applyTransform()` clears the node**, because the vertices are no longer in the space of the node.
- **The scene has only the nodes reached from the scene that is read**, in depth-first order, so a parent always comes
  before its children and a pose is evaluated in one pass. Indices are those of the `Scene`, not those of the file. Nodes
  that are not reached are ignored, as today.
- **A file without nodes** gives a scene with one root node per mesh, so every chunk has a node.
- **Quaternions are (a, b, c, d), scalar first**, as in `Quaternion.getValues()` and `Transform4x4`. glTF stores the scalar
  last, and the reader reorders it.
- **`double` inside, `float[16]` outside** (R9): local and global matrices are composed in `double` and rounded only when
  they are written to the arrays of the caller.
- **Operations** are translation, rotation around an axis, rotation as a quaternion, scale and matrix, each with an optional
  name (the SID of COLLADA or the name of a USD `xformOp`). `skew` and `lookat` of COLLADA fit as matrices.
- **A pose is evaluated when it is read**, if something has changed. It is not safe for several threads; the scene is.
- **Normal matrix of a node that cannot be inverted** (for example, scale 0): zeros are written and the method returns
  `false`, so a renderer never draws with values of another frame.
- **`GLTFScene.multiply` stays as a method that delegates to `Transform4x4`**, because the COLLADA, 3MF, DXF, USD and X3D
  parsers use it. `GLTFScene.flatten` and `localMatrix(Node)` keep their signatures: existing tests call them.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R1, C2). Existing tests pass unmodified. `javap -protected` against `develop` shows only additions." | full unit test suite with no edit to existing test methods; `javap -protected` comparison | Task 4, Task 5, Task 6, Task 7 | text |
| 2 | "AC2 (R2, epic AC3). For glTF files with nested nodes, nodes with a matrix and with translation, rotation and scale, and a mesh used by two nodes: reading without animation gives the same chunks as before, and reading with it and applying the rest pose gives the same positions within 1e-5 of the model size." | unit tests in `GLTFReaderTest` and `GLTFSceneTest`; comparison of the chunks with those of `develop` | Task 5.4, Task 6.4, Task 7.2 | text |
| 3 | "AC3 (R3, R11). Changing the local transform of a node in a pose moves its descendants and not the other nodes, and does not change the scene or another pose." | unit tests in `ScenePoseTest` | Task 3.5 | text |
| 4 | "AC4 (R11). Evaluating a pose repeatedly allocates no memory after setup." | unit test in `ScenePoseTest` with the bytes allocated by the thread | Task 3.6 | text |
| 5 | "AC-DOC. New page `animations.adoc` (scene, nodes, pose, how a renderer uses the matrices) added to `nav.adoc`. Updated: `format-gltf.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 8 | none |

## Current code state

- **Reader**: `GLTFReader.startReading()` calls `flattenScene()`, which adapts `GLTFDocument` to the records of
  `internal/gltf/GLTFScene` and calls `GLTFScene.flatten`. `GLTFReaderIterator.readPrimitive()` and `nextPiece()` set the
  transform of the chunk (`GLTFScene.transformOf(instance.matrix())`) and call `applyTransform()` at once.
  `Instance.node()` is the index of the glTF node, or the index of the mesh when the file has no nodes.
- **`GLTFScene.flatten`**: iterative depth-first traversal with a stack. It rejects missing nodes and meshes, cycles and
  nodes reached twice. `localMatrix(Node)` uses `Quaternion` and `Matrix`; a quaternion that is null, zero or not finite is
  no rotation. `multiply(double[], double[])` is also used by `COLLADASceneReader`, `ThreeMFScene`, `DXFEntityReader`,
  `USDASceneReader` and `X3DSceneReader`. `transformOf` returns null for the identity.
- **`DataChunk`**: has `transform`, `name` and `vertexAttributes`. It is copied by `withTransformApplied()` (used by the
  writers) and by `ChunkMesh.copyProperties` (simplifier), and rebuilt by `ChunkSplitter`, which knows nothing of nodes.
- **`Transform4x4`** (irurueta-geometry `1.7.0-SNAPSHOT`, geometry#152, closed): static methods on `double[]` and `float[]`
  with offsets, with no allocation: `compose`, `multiply`, `invert`, `normalMatrix`, `decompose`, `transformPoints`...
  `compose` normalises the quaternion and gives `NaN` for a zero one. `normalMatrix` returns `false`, without writing, when
  the matrix cannot be inverted.
- **Tests**: `GLTFReaderTest` builds its files with the nested class `Gltf` in a `@TempDir`; `GLTFSceneTest` calls `flatten`
  and `localMatrix` directly.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files
  of the user. Do not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests
  named `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`.
- Do not modify or delete any existing test method (AC1): only add.
- No new dependency and no version change in `pom.xml`. Never commit `build-info.properties`.
- Matrices are column-major; quaternions are (a, b, c, d). Say it in the Javadoc of every method that takes or gives them.
- Run tests through the `iru-gate-runner` agent, for example
  `Agent({description: "Run ScenePose tests", subagent_type: "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"ScenePoseTest\"}) and report a compact summary"})`.

### Group 1 — Local transforms

Parallelizable: yes (single task)

- [x] **Task 1. Add `TransformOperation` and `NodeTransform`** _(java)_ — tests in `TransformOperationTest` and `NodeTransformTest` (46 executions, 100% line and branch coverage of both classes); full suite of 10096 tests passes (2 skipped); Javadoc build passes; no Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 1.1. Create `src/main/java/com/irurueta/geometry/io/TransformOperation.java`: immutable public final class with a
    private constructor, a nested public enum `Type` (`TRANSLATION`, `AXIS_ROTATION`, `QUATERNION_ROTATION`, `SCALE`,
    `MATRIX`) and:

    ```java
    public static TransformOperation translation(String name, double x, double y, double z)
    public static TransformOperation axisRotation(String name, double x, double y, double z, double angle) // radians
    public static TransformOperation quaternionRotation(String name, double a, double b, double c, double d)
    public static TransformOperation scale(String name, double x, double y, double z)
    public static TransformOperation matrix(String name, double[] values)
    public Type getType()
    public String getName()       // may be null
    public double[] getValues()   // copy: 3, 4 (axis and angle), 4, 3 or 16 values
    public void getMatrix(double[] result, int offset) // no allocation
    ```

    The matrix is computed once in the constructor with `Transform4x4`. An axis or a quaternion whose norm is zero or not
    finite, and a wrong array length, throw `IllegalArgumentException`. The Javadoc of `Type` says that new values can be
    added, so a `switch` needs a `default`.
  - [x] Task 1.2. Create `NodeTransform.java`: immutable public final class with a nested public enum `Type`
    (`TRANSLATION_ROTATION_SCALE`, `MATRIX`, `OPERATIONS`) and:

    ```java
    public static final NodeTransform IDENTITY;
    public static NodeTransform ofTranslationRotationScale(double[] translation, double[] rotation, double[] scale)
    public static NodeTransform ofMatrix(double[] matrix)
    public static NodeTransform ofOperations(List<TransformOperation> operations)
    public Type getType()
    public double[] getTranslation() // copy; null unless the type is TRANSLATION_ROTATION_SCALE. Same for the next two
    public double[] getRotation()
    public double[] getScale()
    public List<TransformOperation> getOperations() // unmodifiable; empty unless the type is OPERATIONS
    public void getMatrix(double[] result, int offset) // local matrix, no allocation
    ```

    A null translation, rotation or scale is the neutral one. The rotation is stored normalised; zero or not finite throws
    `IllegalArgumentException`. Operations apply as in COLLADA and USD: the matrix is `op0 * op1 * ... * opN`, so the last
    one acts first on the points. An empty list is the identity. The matrix is computed once in the constructor.
  - [x] Task 1.3. Create `TransformOperationTest` and `NodeTransformTest`: matrix of each type against values written by hand
    and against `Quaternion`/`Matrix`; order of the operations (translation then rotation is not rotation then translation);
    the same transform built in the three ways gives the same matrix; copies in and out (changing the array given or
    returned changes nothing); offsets; invalid arguments; `IDENTITY`.

### Group 2 — Scene

Parallelizable: yes (single task)

- [x] **Task 2. Add `Scene` and `SceneNode`** _(java)_ — tests in `SceneTest` and `SceneNodeTest` (28 executions, 100% line and branch coverage of `Scene`, `Scene.Builder` and `SceneNode`); full suite of 10124 tests passes (2 skipped); Javadoc build passes; no Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 2.1. Create `SceneNode.java`: immutable public final class with package-private constructor: `getIndex()`,
    `getName()` (may be null), `getParent()` (null for a root), `getChildren()` (unmodifiable), `getLocalTransform()`.
  - [x] Task 2.2. Create `Scene.java`: immutable public final class with `NO_PARENT = -1`, `getNodeCount()`,
    `getNode(int)`, `getNodes()` and `getRootNodes()` (unmodifiable), and a nested public static final `Builder`:

    ```java
    public int addNode(String name, int parent, NodeTransform localTransform) // index of the new node
    public Scene build()
    ```

    `addNode` throws `IllegalArgumentException` when the parent has not been added yet, so a parent always has a lower index
    than its children and there are no cycles. A builder can be used after `build()` without changing the scene that it
    returned. Every field is `final`, with collections completed before they are published, so that a scene can be read by
    several threads. Nothing is recursive: the depth of the hierarchy has no limit.
  - [x] Task 2.3. Javadoc of `Scene`: it is held in the heap (constraint C5 of the epic), and skins, cameras, materials and
    animations will be added as new members of `Scene` and `Builder`.
  - [x] Task 2.4. Create `SceneTest` and `SceneNodeTest`: parents, children, roots and order; empty scene; unmodifiable lists;
    invalid parent and index; chain of 100 000 nodes; reuse of the builder; several threads read the same scene.

### Group 3 — Pose, chunk link and glTF hierarchy

Parallelizable: yes — the three tasks edit different files and only need `Scene`, `SceneNode` and `NodeTransform`

- [x] **Task 3. Add `ScenePose`** _(java)_ — tests in `ScenePoseTest` (25 executions, 100% line and branch coverage of `ScenePose`); full suite of 10167 tests passes (2 skipped); Javadoc build passes; no Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 3.1. Create `ScenePose.java`: public final class that keeps the local and global matrices of every node in two
    `double[16 * nodeCount]` arrays, plus the scratch arrays it needs, all created in the constructor:

    ```java
    public ScenePose(Scene scene) // rest pose
    public Scene getScene()
    public void setLocalTransform(int node, NodeTransform transform)
    public void setLocalTransform(int node, double[] translation, int translationOffset, double[] rotation,
                                  int rotationOffset, double[] scale, int scaleOffset)
    public void setLocalMatrix(int node, double[] matrix, int offset)
    public void resetLocalTransform(int node)
    public void reset()
    public void getLocalMatrix(int node, float[] result, int offset)
    public void getGlobalMatrix(int node, float[] result, int offset)    // 16 values
    public void getGlobalMatrices(float[] result, int offset)            // 16 values per node, in order of index
    public boolean getNormalMatrix(int node, float[] result, int offset) // 9 values
    public void getNormalMatrices(float[] result, int offset)            // 9 values per node
    ```
  - [x] Task 3.2. Evaluation: setters mark the pose as changed. The first getter of global or normal matrices after a change
    computes all the global matrices in one pass in order of index (`Transform4x4.multiply` of the parent and the local
    one), without recursion.
  - [x] Task 3.3. Normal matrices are computed from the `double` global matrix. When `Transform4x4.normalMatrix` returns
    `false`, write zeros and return `false`.
  - [x] Task 3.4. Invalid node indices, offsets and quaternions with a zero or not finite norm throw
    `IllegalArgumentException` before anything changes. Javadoc: set all the nodes and then read (a pass over the scene is
    made after each change); not safe for several threads, use one pose for each; a normal must be normalised after
    applying the normal matrix.
  - [x] Task 3.5. Create `ScenePoseTest`: rest pose against matrices multiplied with `Matrix`; AC3 (descendants move; parents,
    siblings and other branches, the scene and a second pose of the same scene do not); every setter and reset; normal
    matrix with non-uniform scale keeps normals perpendicular; scale 0 gives zeros and `false`; offsets leave the rest of
    the array untouched; empty scene; chain of 100 000 nodes; invalid arguments leave the pose unchanged.
  - [x] Task 3.6. AC4: a test that changes nodes with the setters that take arrays and reads every matrix many times, and
    checks with `com.sun.management.ThreadMXBean.getThreadAllocatedBytes` that, after a warm-up, less than one byte per
    iteration is allocated (`assumeTrue` when the JVM does not support it).
- [x] **Task 4. Link `DataChunk` to a node** _(java)_ — tests in `DataChunkTest` and `ChunkMeshTest` (8 new; `DataChunk` 100% line and 98.96% branch coverage, `ChunkMesh` 100% and 100%); full suite passes; no new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 4.1. In `DataChunk.java` add `getNode()`, `setNode(SceneNode)` and `isNodeAvailable()`, absent by default. Javadoc:
    with a node, the vertices and the bounding box are in the space of the mesh, `getTransform()` is the global matrix of the
    node in the rest pose (null for the identity), and a renderer uses the matrix of a `ScenePose` instead of it.
  - [x] Task 4.2. `applyTransform()` sets the node to null, also when there is no transform, and its Javadoc says so.
    `withTransformApplied()` keeps its behaviour: its result has no node, or it is the same chunk when there is no transform.
  - [x] Task 4.3. `ChunkMesh.copyProperties` (`internal/core`) copies the node, so `ChunkSimplifier` keeps it.
  - [x] Task 4.4. Add tests to `DataChunkTest` (default, set and clear, `applyTransform` with and without transform,
    `withTransformApplied` leaves the original intact) and to `ChunkSimplifierTest` or `ChunkMeshTest` (node kept).
- [x] **Task 5. Give the hierarchy in `GLTFScene`** _(java)_ — tests in `GLTFSceneTest` (10 new, 33 executions; `GLTFScene` 98.3% line and 94.8% branch coverage, `Hierarchy` 100%); full suite passes; no new Checkstyle, PMD, CPD or SpotBugs issues. Against `develop`: `multiply` is bit-identical; `localMatrix` can differ in the last bits for rotations with three or more non-zero quaternion components, because `compose` adds the squares of the norm in (w, x, y, z) order instead of (x, y, z, w).
  - [x] Task 5.1. In `internal/gltf/GLTFScene.java`, implement `multiply` with `Transform4x4.multiply` and `localMatrix(Node)`
    with `Transform4x4.compose`, giving it the quaternion reordered to (w, x, y, z) and not normalised beforehand, so that it
    is normalised only once as today. A null, zero or not finite quaternion is still no rotation. Remove the helpers that are
    left unused, and update the class Javadoc and the one of `ThreeMFScene` if it mentions them.
  - [x] Task 5.2. Extract the traversal of `flatten` to a private method shared with the new one, with the same errors and
    order:

    ```java
    public static Hierarchy hierarchy(List<Node> nodes, List<Mesh> meshes, List<int[]> scenes, int defaultScene)
            throws GeometryDataException

    // sceneNodes[i]: index in the scene of the glTF node i, or NONE if it is not reached
    public record Hierarchy(Scene scene, int[] sceneNodes) { }
    ```

    Without nodes, the scene has one root per mesh with its name, and `sceneNodes` is indexed by mesh, as `Instance.node()`.
  - [x] Task 5.3. A node with `matrix` gives `NodeTransform.ofMatrix`, and the others `ofTranslationRotationScale`. The name is
    that of the glTF node, or null.
  - [x] Task 5.4. Add tests to `GLTFSceneTest`: hierarchy, names, transforms and mapping; same instances and order as `flatten`,
    with global matrices of a `ScenePose` equal to those of `Instance.matrix()`; file without nodes; nodes that are not
    reached; the errors of `flatten`; `multiply` and `localMatrix` equal, within 1e-12, to the product and the rotation of
    `Matrix` and `Quaternion` for random values.

### Group 4 — Reader

Parallelizable: no — Task 7 checks the result of Task 6

- [x] **Task 6. Add `AnimatableReader` and implement it in `GLTFReader`** _(java)_ — `AnimatableReader` and `GLTFReader`; 13 new tests in `GLTFReaderTest` (`GLTFReader` 98.19% line and 94.44% branch coverage, its iterator 100% and 100%); full suite of 10180 tests passes (2 skipped), project coverage 98.70% line and 94.64% branch; Javadoc build passes; no Checkstyle, PMD, CPD or SpotBugs issues. With a `ChunkSimplifier` the positions are only checked for exact transforms (half turns, integer translations, power-of-two scales): with general rotations the simplified mesh can differ, because the simplifier transforms local coordinates in `double` and the flattened reading hands it world coordinates already rounded to `float`.
  - [x] Task 6.1. Create the public interface `AnimatableReader.java` with the three methods of the issue
    (`isAnimationEnabled()`, `setAnimationEnabled(boolean) throws LockedException`, `getScene()`). Javadoc: false by default;
    `getScene()` is null until `read()` returns and when animation is not enabled; the scene is available before the first
    chunk and is kept after the reading ends and the reader is closed, until the next `read()`; how a caller finds out if a
    reader supports it (`reader instanceof AnimatableReader`).
  - [x] Task 6.2. `GLTFReader implements AnimatableReader`. `startReading()` sets the scene to null, and when enabled builds the
    `Hierarchy` after the instances. A failed `read()` leaves the scene null. `setAnimationEnabled` throws `LockedException`
    while reading; setting it to false also discards the scene. Convert the document to the records of `GLTFScene` once for
    both calls.
  - [x] Task 6.3. In `readPrimitive()` and `nextPiece()`: when enabled, set the node of the chunk (or of each piece) and keep its
    transform; otherwise call `applyTransform()` as today. Put it in one private method. Update the class Javadoc.
  - [x] Task 6.4. Add tests to `GLTFReaderTest` with files built with its `Gltf` class (extend it only by adding methods):
    - AC2: nested nodes with `matrix` and with translation, rotation and scale, a mesh used by two nodes, and a mesh with
      several primitives. The positions moved with the rest pose (`Transform4x4.transformPoints`) equal those read without
      animation, vertex by vertex, within 1e-5 of the diagonal of the model. Normals too, with the normal matrix.
    - A mirrored node (negative scale): same positions for an indexed mesh, with the original winding.
    - One chunk per node, with the coordinates of the mesh, its bounding box in mesh space, and the right node and transform.
    - A primitive over `setMaxVerticesInChunk`: every piece has the node.
    - Default values; scene available before the first chunk and after the last one; null when disabled, after a failed read
      and before reading; `LockedException`; a second `read()` gives a new scene; a file without nodes and one without meshes.
    - Conversion: a file read with animation enabled and written with `PLYWriter` and `GLTFWriter` gives the same positions as
      with it disabled, also with a `ChunkSimplifier`.
- [x] **Task 7. Check compatibility** _(java)_ — against `develop` (ed0797c1):
  - `javap -protected` (7.1): only additions. New types: `AnimatableReader`, `NodeTransform`, `NodeTransform.Type`, `Scene`,
    `Scene.Builder`, `SceneNode`, `ScenePose`, `TransformOperation`, `TransformOperation.Type`. New members: `DataChunk.getNode()`,
    `setNode(SceneNode)`, `isNodeAvailable()`; `GLTFReader` implements `AnimatableReader` (`isAnimationEnabled()`,
    `setAnimationEnabled(boolean)`, `getScene()`). Nothing removed or changed (the only different line is the declaration of
    `GLTFReader`, which gains `implements AnimatableReader`).
  - Chunks (7.2): glTF, COLLADA, 3MF, DXF, USDA and X3D/VRML, fixtures and files generated with seeded random rotations and
    nested transforms, read with 65535 and 5 vertices per chunk: every array of every chunk (and the number of chunks) is
    bit-identical (258443 values). The USDC fixtures fail with the same error in both builds. **One difference**, in glTF only:
    for rotations with three or four non-zero quaternion components the matrix can differ in the last bits, because
    `Transform4x4.compose` adds the squares of the norm in (w, x, y, z) order and `develop` in (x, y, z, w) order (every
    differing matrix has a different norm sum; with one or two components none differs). In `double` matrices: 30857 of 200000
    random quaternions differ, at most 7.8e-16, none after rounding to `float`. It reaches the chunks only where an element is
    nearly cancelled, for example (x, y, z, w) = (0.5, 0.707..., 0.5, 0.707...): -2.8e-17 before and 0 now. A glTF file with
    the 44 quaternions of that kind found in a grid (42770 values) differs, with 5 vertices per chunk, in 97 of 6600 position
    values (at most 4.8e-7), 102 of 6600 normal values (at most 5.2e-17) and 28 of 2640 bounding box values (at most 4.8e-7);
    with 65535, in 53 of 5280 positions (at most 4.8e-7) and 96 of 5280 normals (at most 5.2e-17). Indices, texture
    coordinates and metadata are identical. `GLTFScene.multiply` gives no differing value (3.2 million).
  - Tests (7.3): `git diff develop -- src/test` has only added lines; no existing test method has changed.
  - Javadoc (7.4): main and test sources generate without errors.
  - [x] Task 7.1. Compare `javap -protected` of the public types of `com.irurueta.geometry.io` with those of `develop` (built in a
    temporary `git worktree` outside the repository, removed at the end): only additions. Record the list in the progress
    note of this task.
  - [x] Task 7.2. With a temporary program that is not committed, read the same glTF, COLLADA, 3MF, DXF, USD and X3D files
    (fixtures and generated files with random rotations) with both builds and compare every array of every chunk bit by bit.
    Any difference, even in the last bit, is written in the progress note with its cause.
  - [x] Task 7.3. Check with `git diff develop -- src/test` that no existing test method has changed.
  - [x] Task 7.4. Generate the Javadoc of main and test sources with the command of `CLAUDE.md`, without errors.

### Group 5 — Documentation

Parallelizable: yes (single task)

- [x] **Task 8. Document the scene model (AC-DOC)** — new `animations.adoc`; updated `nav.adoc`, `index.adoc`, `format-gltf.adoc`, `whats-new.adoc`, `CHANGELOG.md`, `README.md` and `CLAUDE.md`. The Java examples compile against the built classes and the complete one runs on a small glTF file. Antora build without errors; the 5 Mermaid diagrams pass the static, parse and render checks. Documentation only: no tests or coverage change. `GLTFScene` still uses `Matrix` (to create the transformation), so only `Quaternion` changed in the table of `CLAUDE.md`.
  - [x] Task 8.1. Run `/iru-update-docs` (target: antora). New page `docs/modules/ROOT/pages/animations.adoc`: what the library
    gives and what the renderer does, how to enable it, scene and nodes, the three kinds of local transform and the order of
    the operations, chunks and their node, pose, layout of the matrices, a complete Java example (read, upload each chunk,
    change a node, get the matrices, set the uniforms), a Mermaid diagram of the types, and these warnings:
    - use the matrix of the pose or `getTransform()`, never both;
    - a node with a negative determinant inverts the winding (`glFrontFace`), which the flattened reading corrects;
    - one pose per thread, and the scene is held in the heap;
    - animations, skins, morph targets and cameras are not read yet.
  - [x] Task 8.2. Add the page to `nav.adoc` and to the links of `index.adoc` (also the class diagram of `DataChunk`). Update
    `format-gltf.adoc` (*Scene*, *Transforms*, *What is not supported*, *Related classes*) and `whats-new.adoc` (Unreleased).
  - [x] Task 8.3. Update `CHANGELOG.md` (`[Unreleased]`, `Added`) and `README.md` if it lists the features of the readers.
  - [x] Task 8.4. Update `CLAUDE.md`: `Transform4x4` in the table of irurueta dependencies (and the classes that no longer use
    `Quaternion` or `Matrix`), and the number of tests and coverage measured at the end.
  - [x] Task 8.5. Build the site without errors and run the Mermaid validation of `CLAUDE.md`; then restore
    `docs/node_modules/.package-lock.json`.
