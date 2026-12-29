# Implementation plan — Morph targets in `DataChunk`, glTF `targets` and CPU morphing (#94)

## Task summary

After #93 a scene has nodes, skins, cameras, materials and animations, but the morph targets of a mesh are ignored. Add morph
targets (deltas of positions and normals, names and default weights) to `DataChunk`, morph weights to the nodes of the scene, to
the pose and to animations, a utility that applies them on the CPU before skinning, and read all of it from glTF. Without
opting in with `setAnimationEnabled(true)`, every reader and writer behaves as today. The types fixed here are reused by #95
(conformance), #97 (COLLADA), #98 (binary and JSON) and #101 (USDA).

Source: GitHub issue #94
Base branch: develop
Evidence: text; target: pr

Choices made on the user's behalf (challenge them in review):

- **`ChunkSimplifier` keeps morph targets**, as the user decided for skins in #92. Deltas are packed as extra attributes of each
  vertex, which `irurueta-geometry` interpolates when an edge collapses. The cost is 3 or 6 more values per vertex and target in
  the heap, which is documented. The error is measured in the base shape, not in the morphed ones.
- **Weights belong to the node, not to the mesh.** glTF lets each node that places a mesh have its own weights, and animates them
  through the node. The rest weights of a node are `node.weights`, else `mesh.weights`, else zeros. The default weight of each
  target in a chunk is that same rest weight, so a chunk drawn without a pose looks like the rest pose.
- **New `Property.MORPH_WEIGHTS`, whose number of values depends on the channel.** `Property.getComponentCount()` returns 0 for it
  and the new `AnimationChannel.getComponentCount()` returns the real number for any channel.
- **Three existing tests need a small edit.** `AnimationChannelTest` and `SceneTest` loop over every value of `Property`, so any new
  value makes them fail. Only their lists of cases change (one case added, one value excluded), as #91 did when it added its
  properties. AC4 is read as "no test of the behaviour of readers and writers changes". No other existing test is edited.
- **`ChunkSkinner.skin` morphs first when the chunk has morph targets**, so the right order cannot be missed. `ChunkMorpher` does it
  alone for rigid chunks, giving positions in the space of the mesh.
- **`DataChunk.applyTransform()` and `withTransformApplied()` remove the morph targets**, as they do with the node and the skin.
- **Deltas are kept as in the file.** A position delta that is not finite is an error, like a position. A normal delta that is not
  finite becomes 0 and is reported as repaired. Normal deltas are ignored if the primitive has no normals.
- **Lenient and strict cases of glTF** (animated reading only): `TANGENT` and other attributes of a target are skipped. A target with
  neither `POSITION` nor `NORMAL` is kept without deltas, so that weights stay aligned. Wrong `extras.targetNames` are ignored,
  because extras are free data. Primitives of a mesh with different numbers of targets, or weights whose number is not that of
  the targets, are a `GeometryDataException`. A `weights` channel of a node without morph targets is skipped, as today.
- **Pointers to weights (`KHR_animation_pointer`) are still skipped**: the issue only asks for the path `weights`, and existing tests
  check that they are skipped. It stays documented.
- **Writers do not write morph targets** and no `GeometryFeature` is added: that is #98 and #99.
- **The bounding box of a chunk is that of its base shape**, as in skinned chunks. This is documented.
- **Morphing is implemented here** because `irurueta-geometry` has no class for it, as the epic plans. The Javadoc says so.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (C3, R5, epic AC5). A skinned and morphed mesh of more than 65535 vertices gives chunks of at most 65535, and shared vertices have the same position in both chunks at several times." | unit tests `ChunkSplitterTest` and `GLTFReaderTest`, with a generated grid | Task 5, Task 14.1 | text |
| 2 | "AC2 (R14, epic AC7). Positions computed only from the public data of a chunk and the weights and matrices of a pose match those of the CPU utility." | unit tests `ChunkMorpherTest`, `ChunkSkinnerTest` and `GLTFReaderTest`, which repeat the maths of a shader with the public API only | Task 11, Task 14.2 | text |
| 3 | "AC3 (R16). glTF files equivalent to the Khronos samples `SimpleMorph` and `AnimatedMorphCube` give the expected positions at several times, also with sparse targets." | unit tests `GLTFReaderTest`, with files written by the test and positions computed by hand | Task 14.3 | text |
| 4 | "AC4 (C2). With animation disabled, a morphed file gives the same chunks as today. Existing tests pass unmodified." | unit test `GLTFReaderTest`, whole test suite, and `git diff develop -- src/test` reviewed (only the edits of Task 2.4) | Task 14.4, Task 15.1 | text |
| 5 | derived: "Simplification: `ChunkSimplifier` keeps morph targets or fails with a clear exception, and the choice is documented." | unit tests `ChunkMeshTest` and `ChunkSimplifierTest` | Task 6, Task 14.5 | text |
| 6 | "AC-DOC. `animations.adoc` (morph targets, how many a shader can apply, the CPU fallback), `format-gltf.adoc`, `simplification.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 16 | none |

## Current code state

- **Model** (`src/main/java/com/irurueta/geometry/io`):
  - `DataChunk` has optional arrays per vertex, `node`, `skin`, joints, weights and palette. `applyTransform()` clears those of the
    skin, and `withTransformApplied()` does not copy them.
  - `Scene` is immutable, with `Builder`. The package-private record `Scene.NodeData` (5 components, built only in `Scene`) holds
    what `SceneNode` copies. `Scene.checkTarget` is shared by `Builder.addAnimation` and `AnimationSampler`.
  - `AnimationChannel` builds `KeyframeType.vector(property.getComponentCount())`. That upstream type accepts any length from 1.
    `hermite`, `Evaluator`, `AnimationSampler` and `GLTFAnimationReader.readValues` also read the number of values of the property.
  - `ScenePose` allocates everything in its constructor. `ScenePoseCameras` and `ScenePoseColors` are its helpers, with `reset`,
    `set`, `get` and `blend`. `AnimationSampler.apply` treats every other channel of a node as its visibility.
  - `ChunkSkinner.skin` works vertex by vertex (`blend`, `transformPosition`, `transformNormal`), also in place.
- **Core** (`internal/core`):
  - `ChunkSplitter` receives extra arrays apart from the record `StoredChunk` (16 components, built by tests, must not change):
    `setOpacities`, `setInfluences`. `readFloats(StoredArray)` gathers the values of the vertices of a chunk.
  - `ChunkMesh` packs attributes in the order of `joinExtra`, `splitExtra` reads them in that same order, and `extraComponents`
    counts them. `copyProperties` copies what does not depend on vertices.
  - `ChunkChecks.check` validates lengths. `checkInfluences` is the precedent.
- **glTF** (`internal/gltf`):
  - `GLTFDocument.parse()` skips `targets`, `weights` and `extras`. It stores the positions of nodes, cameras, skins and animations,
    which are parsed on demand (`readNodeAttributes()`, `readSkins()`...), so static readings do not check them. Tests build
    `NodeAttributes` with 2 and 3 arguments, and `Mesh`, `Primitive` and `Node` records are used by other classes.
  - `GLTFPrimitiveReader.read` decodes in the heap and `stage` copies to a file that `ChunkSplitter` divides. No test calls this class
    directly, so its signatures can change. `streamFloats` repairs by `Fix`. `GLTFAccessors.open` handles sparse accessors, also
    those without `bufferView`, and normalised integers.
  - `GLTFScene.Hierarchy` rebuilds the scene in `withContents` (3 arguments, called by tests), `withSkins` and `withAnimations` through
    `copyWithoutSkins()`, so whatever a node has must be copied there. Without nodes, `sceneNodes` is indexed by mesh.
  - `GLTFAnimationReader.convert` skips the path `weights`. `GLTFAnimationReaderTest` checks it with a node without mesh.
  - `GLTFReader.animatedHierarchy` joins everything, and `GLTFReaderIterator.readPrimitive` / `place` give node and skin to chunks.
- **Precedents**: `.archive/implementation_plan_92.md`, `_93.md` (skins and palettes) and `_91.md` (new properties).
- **Tests to reuse**: in `GLTFReaderTest`, the helper `Gltf`, `simpleSkinFile` and `skinnedGridFile`.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of the
  user. Do not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, at most 7
  parameters, tests named `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from
  `SEED`.
- Do not modify or delete any existing test method or helper, except the three edits of Task 2.4: only add.
- No change in `pom.xml`. Never commit `build-info.properties`.
- Methods called for each frame allocate nothing except to report an error (and scratch arrays that only grow, documented).
- Nothing is held in the heap in proportion to the vertices of the file: only in proportion to those of a chunk times its targets.
- Run tests through the `iru-gate-runner` agent, for example
  `Agent({description: "Run DataChunk tests", subagent_type: "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"DataChunkTest\"}) and report a compact summary"})`.

### Group 1 — Independent pieces

Parallelizable: yes — the tasks edit different files and none uses the result of another

- [x] **Task 1. Add `MorphTarget` and the morph targets of a chunk** _(java)_ — implemented in MorphTarget.java, DataChunk.java and ChunkChecks.java, tests in MorphTargetTest, DataChunkTest and ChunkChecksTest. Coverage: MorphTarget 100% lines/branches, DataChunk 100%/99.14%, ChunkChecks 100%/100%. No new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 1.1. Create `src/main/java/com/irurueta/geometry/io/MorphTarget.java`, public final:

    ```java
    public MorphTarget(String name, double defaultWeight, float[] positionDeltas, float[] normalDeltas)
    public String getName()              // may be null
    public double getDefaultWeight()     // finite
    public float[] getPositionDeltas()   // x, y, z per vertex, or null if the target does not move positions
    public float[] getNormalDeltas()     // x, y, z per vertex, or null if it does not change normals
    ```

    Arrays are kept by reference, as in `DataChunk`, so they can be uploaded as they are. `IllegalArgumentException` for a weight that
    is not finite or a length that is not a multiple of 3. The Javadoc gives the formula
    `position = base + sum(weight[i] * delta[i])`, the same for normals, which are normalised afterwards, before skinning.
  - [x] Task 1.2. In `DataChunk.java` add `getMorphTargets()` (unmodifiable list, empty by default), `setMorphTargets(List<MorphTarget>)`
    (copies the list; null means none; a null element is an `IllegalArgumentException`) and `areMorphTargetsAvailable()`. The order of
    the targets is that of the weights of a node. Document that the size of a chunk grows with its vertices times its targets,
    and that the bounding box is that of the base shape.
  - [x] Task 1.3. `applyTransform()` also removes the morph targets, always, and `withTransformApplied()` does not copy them. Update both
    Javadocs.
  - [x] Task 1.4. In `internal/core/ChunkChecks.java` check that each array of deltas has 3 values per vertex, naming the target in the
    message.
  - [x] Task 1.5. Create `MorphTargetTest`, and add tests to `DataChunkTest` and `ChunkChecksTest` (defaults, copies, errors, both transform
    methods with and without transform, wrong lengths, null arrays).
- [x] **Task 2. Let a channel animate morph weights** _(java)_ — implemented in AnimationChannel.java, tests in AnimationChannelTest.java; only the Task 2.4 edits in existing tests (AnimationChannelTest, SceneTest). Coverage 100% lines/branches. No new quality issues.
  - [x] Task 2.1. In `AnimationChannel.java` add `Property.MORPH_WEIGHTS(TargetType.NODE, 0)`: weights of the morph targets of a node,
    without unit and not clamped. `Property.getComponentCount()` returns 0 for it, documented as "depends on the channel".
  - [x] Task 2.2. Add `public int getComponentCount()` to `AnimationChannel`: that of the property or, for morph weights,
    `values.length / times.length`, which must be exact and at least 1 (`IllegalArgumentException` otherwise, also without keyframes,
    never an `ArithmeticException`). Compute it once and use it in the constructor, `hermite` and `Evaluator`. Every interpolation is
    accepted.
  - [x] Task 2.3. Update the Javadoc of the class, of the factories and of `Evaluator`, which name the number of values of the property.
  - [x] Task 2.4. Edit the tests that loop over every property, and nothing else in them: add the case
    `(MORPH_WEIGHTS, NODE, 0)` to `AnimationChannelTest.properties()`; exclude `MORPH_WEIGHTS` with `mode = EXCLUDE` in
    `AnimationChannelTest.getTargetType_whenChannelAnimatesAProperty_returnsTheTargetOfTheProperty`, and in
    `SceneTest.addAnimation_whenTargetExists_addsAnimation` and `addAnimation_whenTargetDoesNotExist_throwsIllegalArgumentException`.
    Task 4 adds the equivalent tests for morph weights.
  - [x] Task 2.5. Add tests to `AnimationChannelTest`: number of values with 1 and several targets, every interpolation, a number of values
    that is not a multiple, no values, no keyframes.
- [x] **Task 3. Parse the morph data of a glTF document on demand** _(java)_ — implemented in GLTFDocument.java and GLTFFormat.java (PATH_WEIGHTS replaced by KEY_WEIGHTS, also in GLTFAnimationReader.java), tests in GLTFDocumentTest. Coverage: GLTFDocument 98.93% lines / 96.74% branches, GLTFFormat 100%. No new quality issues.
  - [x] Task 3.1. In `internal/gltf/GLTFDocument.java` store the position of `meshes` and add:

    ```java
    public List<MeshMorphs> readMeshMorphs()  // one per mesh, in the order of the file
    public record MeshMorphs(List<Double> weights,            // null if absent
                             List<String> targetNames,        // null if absent or not valid
                             List<List<Map<String, Integer>>> targets) // attributes of each target of each primitive
    ```

    As in `readNodeAttributes()`, a number of meshes that differs from the parsed one is a `GeometryDataException`. `parse()` still
    skips these members, so a static reading does not check them. Accessor indices out of range are an error of this method.
  - [x] Task 3.2. `extras` can be any JSON: use `JsonParser.peek()` so that `extras` that is not an object, or `targetNames` that is not an
    array of strings, gives null names and never an error.
  - [x] Task 3.3. Add the component `List<Double> weights` (null if absent) to `NodeAttributes`, and keep the constructors of 2 and 3
    arguments. A list keeps the equality that existing tests use. Add the keys to `GLTFFormat`.
  - [x] Task 3.4. Add tests to `GLTFDocumentTest`: all present, absent, empty targets, names of wrong types, malformed `targets` that `open`
    accepts and `readMeshMorphs` rejects, repeated `meshes`, index out of range.

### Group 2 — Scene, splitting and simplification

Parallelizable: yes — the tasks edit different files and only need Group 1

- [x] **Task 4. Add morph weights to the nodes of a scene** _(java)_ — implemented in Scene, SceneNode and AnimationSampler (checkTarget call only), tests in SceneTest. Coverage: Scene 100% lines/branches, SceneNode 100% lines, AnimationSampler 98.95%/96.49% (the new weight-count lambda is exercised from Task 10 on). No new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 4.1. In `Scene.java` add `Builder.setNodeMorphWeights(int node, double[] weights)` (copied; null or empty means no morph
    targets; every value must be finite) and a component `double[] morphWeights` in `NodeData`, kept by `setNodeCamera` and
    `setNodeVisible`. In `SceneNode.java` add `int getMorphTargetCount()` and `double[] getMorphWeights()` (a copy, empty if none).
  - [x] Task 4.2. `checkTarget` rejects a `MORPH_WEIGHTS` channel whose `getComponentCount()` is not the number of morph targets of its
    node (so also a node without them). It needs one more parameter, for example an `IntUnaryOperator` that gives the targets of a
    node. Adapt its call in `AnimationSampler`.
  - [x] Task 4.3. Setting a different number of weights for a node that an added animation already animates is an
    `IllegalArgumentException`, so that a built scene is always consistent.
  - [x] Task 4.4. Add tests to `SceneTest`: defaults, copies, errors, that camera and visibility do not lose the weights and the opposite,
    channels with the right and wrong number of values, missing node.
- [x] **Task 5. Carry morph targets through `ChunkSplitter`** _(java)_ — implemented in ChunkSplitter.java, tests in ChunkSplitterTest. Coverage: ChunkSplitter 100% lines / 98.95% branches. No new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 5.1. In `internal/core/ChunkSplitter.java` add
    `setMorphTargets(List<StoredMorphTarget> newMorphTargets)` and the record
    `StoredMorphTarget(String name, double defaultWeight, StoredArray positions, StoredArray normals)` (arrays may be null).
    `readAdditionalArrays` reads each array with `readFloats` and sets a `MorphTarget` for each one. `StoredChunk` does not change.
  - [x] Task 5.2. Add tests to `ChunkSplitterTest`: indexed and not indexed, triangles in random order, targets without positions or
    normals, together with influences and a limit of joints, and that the deltas of a vertex shared by two chunks are equal bit
    by bit in both.
- [x] **Task 6. Keep morph targets when simplifying** _(java)_ — implemented in ChunkMesh and ChunkSimplifier (Javadoc only), tests in ChunkMeshTest. Coverage: ChunkMesh 100% lines / 99.52% branches, ChunkSimplifier 97.22%/98.28%. No new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 6.1. In `internal/core/ChunkMesh.java` pack the position and normal deltas of each target after the vertex attributes and
    before the joint weights, in `extraComponents`, `joinExtra` and `splitExtra`, and create new `MorphTarget` instances with the same
    name and default weight. Deltas are not transformed with the chunk: they stay in the space of its mesh.
  - [x] Task 6.2. Document it in the Javadoc of `ChunkMesh` and `ChunkSimplifier`: how deltas are interpolated, that the error is measured
    in the base shape, and the heap (vertices x targets x 3 or 6 values).
  - [x] Task 6.3. Add tests to `ChunkMeshTest`: `join` followed by `split` gives the same deltas, with and without indices, transform, reflection
    and skin; chunks with different targets; null arrays; a source that is not modified.

### Group 3 — Pose and glTF building blocks

Parallelizable: yes — the tasks edit different files and only need Groups 1 and 2

- [x] **Task 7. Add morph weights to `ScenePose`** _(java)_ — implemented in ScenePose and ScenePoseMorphs, tests added to ScenePoseTest. Coverage: ScenePose and ScenePoseMorphs 100% lines/branches. No new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 7.1. In `ScenePose.java`, or in a package-private helper `ScenePoseMorphs` like `ScenePoseColors`, keep the weights of all the
    nodes in one `double[]` with the offset of each node, and add:

    ```java
    public int getMorphTargetCount(int node)
    public void setMorphWeights(int node, double[] weights, int offset)   // finite values, or IllegalArgumentException
    public void getMorphWeights(int node, float[] result, int offset)     // ready for glUniform1fv
    ```

  - [x] Task 7.2. The rest pose has the weights of the scene, `reset()` restores them, and `blend` interpolates them linearly, with an exact
    copy for the factors 0 and 1. Changing them does not invalidate matrices. Update the Javadoc of the class (contents, blending
    and memory).
  - [x] Task 7.3. Add tests to `ScenePoseTest`: rest, set, reset, blend with 0, 1 and a middle factor (also into one of the poses), nodes with
    different numbers of targets, node without them, and errors that leave the pose as it was.
- [x] **Task 8. Give morph weights to the glTF hierarchy** _(java)_ — implemented in GLTFScene, tests added to GLTFSceneTest. Coverage: GLTFScene 98.31% lines / 94.68% branches. No new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 8.1. In `internal/gltf/GLTFScene.java` add `Hierarchy.withMorphWeights(List<double[]> weights)`, with one element (or null) for each
    element of `sceneNodes()`, and copy the weights of each node in `copyWithoutSkins()`. `withContents` keeps its 3 arguments.
  - [x] Task 8.2. Add tests to `GLTFSceneTest`: with and without nodes, nodes that are not reached, and that `withContents`, `withSkins` and
    `withAnimations` keep the weights.
- [x] **Task 9. Read the targets of a primitive** _(java)_ — implemented in GLTFMorphReader, GLTFPrimitiveReader (GLTFReader call sites pass no morphing), tests in GLTFMorphReaderTest and GLTFPrimitiveReaderTest. Coverage: GLTFMorphReader 98.33% lines / 90.91% branches, GLTFPrimitiveReader 99.33% / 96.03%. No new Checkstyle, PMD, CPD or SpotBugs issues (sparse targets are tested in Task 13.3).
  - [x] Task 9.1. Create `internal/gltf/GLTFMorphReader.java`, which takes the document, its `MeshMorphs` and `NodeAttributes`, and gives for each
    node (or mesh, without nodes) its rest weights, and for each primitive placed by it a
    `Morphing(List<Target> targets)` with `Target(String name, double weight, int positions, int normals)` (accessors, or -1).
    It only validates the meshes that the scene reaches, with the errors of the Task summary, whose messages name the mesh.
    Names are used only if there is one for each target.
  - [x] Task 9.2. In `internal/gltf/GLTFPrimitiveReader.java` pass the `Morphing` to `read` and `stage` (at most 7 parameters). Open each accessor
    as `VEC3` with the number of vertices, also sparse, and stream it by blocks, with two new values of `Fix`: position deltas
    (not finite is an error) and normal deltas (not finite becomes 0, reported as `NORMALS`). Do not normalise deltas. Ignore
    those of normals if the primitive has no normals. `StagedPrimitive` also gives the `StoredMorphTarget` list.
  - [x] Task 9.3. Create `GLTFMorphReaderTest`: precedence of the weights, defaults, names, each error, meshes that are not reached, mesh placed
    by two nodes with different weights. `GLTFPrimitiveReader` is covered by Task 13.

### Group 4 — Evaluation and animation channels

Parallelizable: yes — the tasks edit different files and only need Groups 1 to 3

- [x] **Task 10. Sample morph weights** _(java)_ — implemented in AnimationSampler, tests added in AnimationSamplerTest. Coverage: AnimationSampler 100% lines / 96.6% branches. No new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 10.1. In `AnimationSampler.java` use `channel.getComponentCount()` for the lengths, in the constructor and in `sampleChannel`, and make
    `apply` tell visibility from morph weights, whose values go through `toFinite` before `pose.setMorphWeights`.
  - [x] Task 10.2. Add tests to `AnimationSamplerTest`: every interpolation, before, between and after the keyframes, together with a transform
    and a visibility channel of the same node, `sampleChannel`, infinite times, wrong number of targets.
- [x] **Task 11. Morph on the CPU, before skinning** _(java)_ — implemented in ChunkMorpher and ChunkSkinner, tests in ChunkMorpherTest and ChunkSkinnerTest. Coverage: ChunkMorpher and ChunkSkinner 100% lines/branches. Weights of a pose are read as float (ScenePose.getMorphWeights), sums are in double. No new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 11.1. Create `src/main/java/com/irurueta/geometry/io/ChunkMorpher.java`, public final, with the same rules as `ChunkSkinner` (offsets,
    normals optional, in place allowed, nothing written on error, one instance per thread):

    ```java
    public void morph(DataChunk chunk, ScenePose pose, float[] positions, int positionsOffset,
                      float[] normals, int normalsOffset)      // weights of the node of the chunk
    public void morph(DataChunk chunk, float[] weights, float[] positions, int positionsOffset,
                      float[] normals, int normalsOffset)      // one weight for each target
    ```

    Results are in the space of the mesh. Targets with weight 0 are skipped. Normals are normalised, except those of length 0, and
    copied when no active target changes them. A chunk without targets gives a copy of its data. The node must be one of the
    scene of the pose (compared by identity) and have as many weights as the chunk has targets. Use `double` for the sums.
  - [x] Task 11.2. In `ChunkSkinner.java` read each position and normal through package-private methods of a `ChunkMorpher`, so that a chunk with
    targets is morphed with the weights of its node and then skinned. A skinned chunk without targets must give the same
    values as today bit by bit, and must not need a node. Update its Javadoc.
  - [x] Task 11.3. Create `ChunkMorpherTest` and add tests to `ChunkSkinnerTest`: positions computed by hand, several targets, negative weights and
    weights over 1, normals, offsets, in place, each error, that morphing after skinning would give another result, and the
    maths of a shader repeated with the public API only (AC2).
- [x] **Task 12. Read the glTF channels of weights** _(java)_ — implemented in GLTFAnimationReader, tests added in GLTFAnimationReaderTest. Coverage: GLTFAnimationReader 100% lines/branches. Takes effect from GLTFReader once Task 13 adds the weights to the hierarchy. No new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 12.1. In `internal/gltf/GLTFAnimationReader.java` read the path `weights` of a node that is reached and has morph targets, and skip the
    others as today. The output is `SCALAR`, with keyframes x targets elements (x 3 with `CUBICSPLINE`, whose order for each keyframe is
    all the incoming tangents, all the values and all the outgoing tangents). Floats and normalised integers are valid. Check
    lengths with `long`, through `arrayLength`.
  - [x] Task 12.2. Update its Javadoc. `/nodes/{i}/weights` and `/meshes/{i}/weights` pointers are still skipped.
  - [x] Task 12.3. Add tests to `GLTFAnimationReaderTest`: the three interpolations, more elements than a block, normalised integers, wrong type,
    count and component type, two channels for the same node, node without targets.

### Group 5 — Reader

Parallelizable: yes — it is a single task

- [x] **Task 13. Read morph targets with `GLTFReader`** _(java)_ — implemented in GLTFReader (Javadoc also in GLTFPrimitiveReader, AnimatableReader and Scene), tests added in GLTFReaderTest. Coverage: GLTFReader 98.43% lines / 95.10% branches (iterator 100%), GLTFPrimitiveReader 99.67%/98.01%, Scene 100%, GLTFMorphReader 98.33%/90.91%. Full suite 11320 tests, 0 failures, 2 skipped. Checkstyle (main and test), PMD, CPD and SpotBugs at 0; Javadoc of main and tests builds.
  - [x] Task 13.1. In `GLTFReader.animatedHierarchy` read the morphs, and add their weights to the hierarchy before the skins and the animations.
    Keep the `Morphing` of each instance, release it in `releaseResources()`, and pass it to `read`, `stage` and
    `ChunkSplitter.setMorphTargets`. A static reading does not call any of this.
  - [x] Task 13.2. Update the Javadoc of `GLTFReader`, `GLTFPrimitiveReader`, `AnimatableReader` and `Scene`: what is read, what is skipped (`TANGENT`,
    pointers), which errors there are, and that memory grows with the targets.
  - [x] Task 13.3. Add tests to `GLTFReaderTest`: positions and normals, only one of them, `TANGENT` ignored, names, weights of node and mesh, target
    without deltas, normal deltas without normals, deltas that are not finite, sparse with and without `bufferView`, quantised
    deltas, file without nodes, GLB, limit of joints with and without splitting, and each error.

### Group 6 — Acceptance

Parallelizable: no — every sub-task adds to the same test files, and Task 15 needs the tests of Task 14

- [x] **Task 14. Prove the acceptance criteria from files** _(java)_ — tests added in GLTFReaderTest (135 tests) and ChunkSimplifierTest (28 tests), all pass; no production code changed. Checkstyle (main and test), PMD, CPD and SpotBugs at 0.
  - [x] Task 14.1. (AC1) `GLTFReaderTest`: a skinned and morphed grid of 300 x 300 vertices, in order and with random triangles, read with the default
    limit of 65535, also with a limit of joints. Every chunk is within the limit, and vertices with the same base position have
    the same position in all the chunks at several times, computed with `ChunkSkinner`.
  - [x] Task 14.2. (AC2) Repeat in the test the maths of a shader, only with the getters of the chunk, `getMorphWeights` and
    `getChunkJointMatrices`, and compare with `ChunkMorpher` and `ChunkSkinner`.
  - [x] Task 14.3. (AC3) Files equivalent to `SimpleMorph` (a triangle, 2 targets, weights 0,0 / 0,1 / 1,1 / 1,0 / 0,0 at 0 to 4 s) and
    `AnimatedMorphCube` (a cube with normals and tangents, 2 named targets), with dense and with sparse targets: the
    expected positions, computed by hand, before, at, between and after the keyframes.
  - [x] Task 14.4. (AC4) The same files with animation disabled give the same chunks as equal files without `targets`, `weights` and their
    channels, also when those members are wrong.
  - [x] Task 14.5. `ChunkSimplifierTest`: a morphed surface in two chunks, also skinned, gives fewer triangles, deltas of the right length, and
    a border that stays closed with every target at weight 1.
- [x] **Task 15. Check compatibility, memory and speed** _(java)_ — done, see the notes of the sub-tasks.
  - [x] Task 15.1. Whole build and test suite. `git diff develop -- src/test` has only additions and the edits of Task 2.4, and
    `javap -protected` of the public types against `develop` shows only additions.

    Result: `mvn clean install` passes, 11333 tests, 0 failures, 2 skipped, coverage 98.79% lines / 94.96% branches. With
    `--patience`, the only lines removed from `src/test` are those of Task 2.4 (`AnimationChannelTest` 2, `SceneTest` 2); the default
    diff algorithm shows false removals in `GLTFReaderTest`. `javap -protected` of the public types of `io` shows only additions.
  - [x] Task 15.2. With files generated in the scratchpad (never in the repository) and `-Xmx200m`, compare with `develop` the time and memory of a
    static reading of a file over 2 GB, and measure an animated one with morph targets, in order and with random faces. Write the
    results in the progress note, for the documentation.

    Result (JDK 21, `-Xmx200m`, chunks of 65535 vertices, warm page cache, one machine). Files: GLB of 2.21 GB, grid of 4800 x 4800
    vertices with normals, 46,060,802 triangles, 2 targets with position and normal deltas (half of the file) and a weights channel.
    "Peak heap" is the sum of the peaks of the heap pools; "footprint" is the peak memory footprint of `/usr/bin/time -l`, without
    mapped file pages.

    | Reading | Faces | Build | Time | Peak heap | Footprint | Chunks / vertices |
    |---|---|---|---|---|---|---|
    | static (3 runs) | in order | develop | 2.0-2.1 s | 96 MB | 139-143 MB | 380 / 24,859,200 |
    | static (3 runs) | in order | new | 2.0-2.1 s | 96 MB | 142-144 MB | 380 / 24,859,200 |
    | static (1 run) | random | develop | 112.8 s | 112 MB | 164 MB | 2107 / 138,018,736 |
    | static (1 run) | random | new | 113.3 s | 111 MB | 162 MB | 2107 / 138,018,736 |
    | animated (1 run) | in order | new | 3.7 s | 99 MB | 146 MB | 380 / 24,859,200 |
    | animated (1 run) | random | new | 323.9 s | 200 MB | 245 MB | 2107 / 138,018,736 |

    For reference, `develop` reads the same files with animation enabled, ignoring the targets, in 2.0 s (in order) and 114.2 s
    (random). The animated random reading also completes with `-Xmx128m` (peak heap 123 MB), so the 200 MB above is not live data.
    Not measured: morphing or skinning on the CPU, writing, the disk used by temporary files (the temporary folder was empty at the
    end) and other numbers of targets.
  - [x] Task 15.3. Checkstyle (main and test), PMD, CPD and SpotBugs at 0, and Javadoc of main and tests without errors, with the commands of
    `CLAUDE.md`.

    Result: all five at 0 findings (6 magic numbers of the new tests were fixed first), Javadoc of main and tests builds with 0 errors.

### Group 7 — Documentation

Parallelizable: yes — it is a single task

- [x] **Task 16. Update the documentation (AC-DOC)** — done: animations, format-gltf, simplification, whats-new and index pages, README.md, CHANGELOG.md and CLAUDE.md (11333 tests, 98.79%/94.96%, two entries of the irurueta classes table). `npm run build` without warnings, 8 Mermaid diagrams pass validation, `docs/node_modules` left unchanged.
  - [x] Task 16.1. Run `/iru-update-docs` for:
    - `animations.adoc`: a section on morph targets (data of a chunk, weights of a node, channels, pose, order with skinning, a
      vertex shader, how many targets a shader can apply given the vertex attributes of OpenGL ES 2 and 3 and what to do with
      more, the CPU fallback, memory), the types, and "Not read yet";
    - `format-gltf.adoc`: what is read, skipped (`TANGENT`, pointers to weights) and rejected, and the two lists that say that morph
      targets are not read;
    - `simplification.adoc`: how morph targets are kept, and its cost;
    - `whats-new.adoc`, `index.adoc`, `README.md` and `CHANGELOG.md`.
  - [x] Task 16.2. Update `CLAUDE.md`: number of tests, coverage, and the table of irurueta classes if their use changes.
  - [x] Task 16.3. Build the site (`cd docs && npm run build`) without warnings, validate the Mermaid diagrams with the commands of `CLAUDE.md`, and
    restore `docs/node_modules/.package-lock.json` afterwards.
