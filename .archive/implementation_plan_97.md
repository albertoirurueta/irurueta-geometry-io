# Implementation plan — COLLADA skin and morph controllers (#97)

## Task summary

In an animated reading, `COLLADAReader` gives the `skin` controllers as `SceneSkin` with joint indices and weights in the chunks, and
the `morph` controllers as `MorphTarget` with node weights that animations can change. A skin whose source is a morph gives chunks with
both. The influence limit, the joint limit and `maxVerticesInChunk` apply as in glTF. A static reading gives the same chunks as today.

Source: GitHub issue #97
Base branch: develop
Evidence: gif; target: pr
Evidence captures: /var/folders/pk/c9h_ys5j7n9djfd4c18pbnhm0000gn/T/iru-evidence-97.bsPfIf

Choices made on the user's behalf (challenge them in review):

- **Public API grows by one factory**: `AnimationTarget.ofMorphWeights(node, firstWeight, weightCount)`. COLLADA animates each weight
  on its own (`weights(0)`), with its own keyframe times, and today a `MORPH_WEIGHTS` channel always covers all the weights of a node.
  Merging the curves of all weights would need resampling, which loses exactness. Same approach as the partial colours of #96.
- **Weights and targets belong to the instance, not to `StagedMesh`.** The issue names `MeshStager` and `StagedMesh`, but one geometry can
  be the source of several controllers. They are staged by position index and attached to `StagedScene.Instance`.
  `IndexedChunkBuilder` already has the position index in every vertex, so they follow deduplication and splitting (R5).
- **Morph targets change positions, not normals.** COLLADA indexes normals apart from positions, and a target can have other indices, so
  its normals cannot be matched in general. `MorphTarget.getNormalDeltas()` is null and the chunk keeps its base normals. Documented.
- **Joint index `-1` means the bind shape** (specification). It becomes one more joint of the skin: the node of the instance, with an
  identity inverse bind matrix. A vertex without any positive weight uses it too, so it follows the node of the instance.
- **Finding a joint by name**: its `sid` in the subtrees of the `skeleton` roots (the whole scene without `skeleton`), then its `id`. With
  several copies of a node (`instance_node`), the one that shares the deepest ancestor with the instance is used, and the first in a tie.
- **What is rejected** with a `GeometryDataException` that names the controller: a joint that is not in the scene, wrong counts, a target
  with another number of positions, an unknown morph method, and chains other than geometry, skin, morph and skin of a morph when the
  inner controller deforms. A skin without `joints` and `vertex_weights` stays rigid, as today (existing tests need it).

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R17). A skinned file gives the expected positions at several times, by joint SID and by joint id." | unit test `COLLADAReaderTest`, positions computed by hand | Task 4, Task 5, Task 7.3, Task 9 | gif |
| 2 | "AC2 (R17). A morphed file gives the expected positions for both methods, and with animated weights." | unit tests `COLLADAReaderTest`, `COLLADAAnimationBuilderTest` | Task 1, Task 4, Task 5, Task 6, Task 7.4, Task 9 | gif |
| 3 | "AC3 (R5, R7). A skinned mesh of more than 65535 vertices with more than 4 influences gives chunks of at most 65535 vertices, weights that add up to 1, and no gaps between chunks at several times." | unit test `COLLADAReaderTest` with a generated file | Task 2, Task 4, Task 7.5, Task 9 | gif |
| 4 | "AC4 (epic AC10, part). A COLLADA file with a skeleton evaluates to the same positions as the glTF file of the same scene, after taking unit and up axis into account." | unit test `COLLADAReaderTest` with a pair of files written by hand | Task 7.6, Task 9 | gif |
| 5 | "AC5 (C2). With animation disabled, chunks are the same as today (the bind shape)." | existing tests unmodified, plus `COLLADAReaderTest` | Task 3, Task 4, Task 7.7 | text |
| 6 | "AC-DOC. `format-collada.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 10 | none |

## Current code state

- **COLLADA** (`internal/collada`):
  - `COLLADASceneReader.readController` keeps `Controller(source, bindShape)`. Its inner classes `SourceData`, `FloatSink` and
    `MeshContext.readSource/readAccessor/copy` stage a `float_array` with its accessor. `readInstance` skips `skeleton`. `closeUnused` deletes
    the files of the geometries that are not placed, which are the usual morph targets. A geometry without primitives stages nothing.
  - `COLLADAModel.Node` has no `sid`. Tests build `Node` (8 arguments), `Controller` (2) and `NodeInstance` (3) directly, so those
    constructors must stay.
  - `COLLADAHierarchy.placeController` multiplies the bind shapes of the chain into `Placement.bindShape`. `getNodeCopies(id)` gives the copies
    of a node. A joint can be visited after the instance that uses it.
  - `COLLADATargetResolver.resolve` skips a target without `/`, but exporters write `source-id(0)` for a morph weight.
    `COLLADAAnimationBuilder.Content` finds repeated values with the bits of an `int`, and so does `Animation`: not enough for many weights.
- **Staging** (`internal/core`): `IndexedChunkBuilder` finds vertices by a tuple whose first integer is the position index, and reads each array
  with `StagedGather`. `StagedScene.Instance` has mesh, transform, name, materials and node. `AbstractStagedReader.nextChunkOf` applies the bind
  shape with `DataChunk.applyTransform()`, which removes skin, joints and morph targets, so they are set after it. X3D, OFF, VTK, DXF and the
  staged writers share these classes and must not change nor get slower.
- **Reused as they are**: `InfluenceSelector.select` (largest weights, normalised), `JointPalette` (package-private methods, same package),
  `ScenePose`, `ChunkSkinner`, `ChunkMorpher` (null normal deltas keep the normals), `Scene.Builder.addSkin` and `setNodeMorphWeights`.
- **Joint matrices** are `global(joint) * inverseBind` and go to the space of the scene. The chunk already has the `bind_shape_matrix` applied, so
  the inverse bind matrices are stored as they are in the file, converted from rows to columns.
- **glTF precedent**: `GLTFReader.place`, `GLTFInfluenceReader`, `ChunkSplitter` (palette of each chunk). `.archive/implementation_plan_92.md`,
  `_93`, `_94` and `_96`.
- **Upstream**: nothing is missing in the irurueta libraries. `pom.xml` does not change.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of the user. Do
  not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests named
  `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`.
- Do not modify or delete existing test methods or helpers, and do not weaken assertions. If one seems to need it, stop and report it.
- No change in `pom.xml`. Never commit `build-info.properties`.
- Matrices are column-major. Counts and positions in files are `long`. Weights, joint indices and target positions are never held in the
  heap in proportion to the mesh (C5); the joints and inverse bind matrices of a skin and the morph weights are.
- Run tests through the `iru-gate-runner` agent, for example `Agent({description: "Run stager tests", subagent_type: "iru-gate-runner",
  prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"IndexedChunkBuilderTest\"}) and report a compact summary"})`.

### Group 1 — Foundations

Parallelizable: yes — the three tasks edit different files and none uses the result of another

- [x] **Task 1. Let a channel animate some of the morph weights of a node** _(java)_ — implemented (AnimationTarget, AnimationChannel, Animation, Scene, ScenePose, ScenePoseMorphs, AnimationSampler), tests added; Validated: 12146 tests pass; line coverage 100% on the touched classes (branch 97.47% or more); 0 Checkstyle, PMD, CPD and SpotBugs findings; Javadoc build passes.
  - [x] Task 1.1. In `AnimationTarget.java` add:

    ```java
    public static AnimationTarget ofMorphWeights(int node, int firstWeight, int weightCount) // weightCount >= 1
    ```

    `of(MORPH_WEIGHTS, node)` keeps its meaning (all the weights, `getComponentCount()` 0). `firstWeight + weightCount` must not overflow.
    Update the Javadoc of `getFirstComponent` and `getComponentCount`.
  - [x] Task 1.2. In `AnimationChannel.java`, `checkCommon` uses the number of values of a partial target, and any count for a whole one.
    `withTarget` requires that number to match for a partial target.
  - [x] Task 1.3. In `Animation.java`, two channels of morph weights of a node are repeated if their ranges overlap; a whole target overlaps with
    any other. It must work for any number of weights (not the bits of an `int`) and must not take quadratic time.
  - [x] Task 1.4. In `Scene.java`, `checkTarget` and `setNodeMorphWeights` accept a partial target whose range fits in the weights of the node, and keep
    the current check and message for a whole one.
  - [x] Task 1.5. In `ScenePoseMorphs.java` and `ScenePose.java` add a package-private method that sets a range of the weights of a node and keeps the
    others. `AnimationSampler` uses it for partial targets, without allocating. A weight without a channel keeps its rest value.
  - [x] Task 1.6. Add tests to `AnimationTargetTest`, `AnimationChannelTest`, `AnimationTest`, `SceneTest`, `ScenePoseTest` and `AnimationSamplerTest`: two channels with
    different times for two weights, more than 32 weights, overlapping and disjoint ranges, whole against partial, ranges out of
    the node, `withTarget`, and the rest value of the others.
- [x] **Task 2. Carry influences and morph targets of each position to the chunks** _(java)_ — implemented in `StagedDeformation`, `InfluenceCache`, `StagedGather`, `StagedScene`, `IndexedChunkBuilder`, `AbstractStagedReader` and their tests; Validated: 12146 tests pass; line coverage at least 98.66% (IndexedChunkBuilder, branch 95.91%), 100% on the other touched classes; 0 Checkstyle, PMD, CPD and SpotBugs findings; Javadoc build passes.
  - [x] Task 2.1. Create `internal/core/StagedDeformation.java`, an immutable description of what deforms an instance, all indexed by position:

    ```java
    public record StagedDeformation(SceneSkin skin, Influences influences, List<Target> targets) {
        public record Influences(ChunkStaging joints, ChunkStaging weights, int influencesPerVertex) { } // unsigned shorts, floats
        public record Target(String name, double defaultWeight, StagedArray positions, boolean relative) { }
    }
    ```

    `relative` true: the target holds deltas. False: the delta is the target minus the base.
  - [x] Task 2.2. In `StagedScene.java` add the deformation (or null) to `Instance` with an overload of `add`, keeping the current ones, and
    `own(AutoCloseable)`-like support for files that no instance mesh owns (influences, target positions). `close()` closes each once.
  - [x] Task 2.3. In `IndexedChunkBuilder.java` add a constructor with a `StagedDeformation` and the maximum number of joints
    (`AnimatableReader.UNLIMITED_JOINTS` for none), keeping the current one. Chunks get joint indices, weights, influences per vertex and targets
    with their deltas, read with `StagedGather`. The class Javadoc says why they are not part of the tuple of a vertex.
  - [x] Task 2.4. With a joint limit, `add` accepts a primitive only if the joints of its new vertices fit in a `JointPalette`; otherwise the
    chunk ends, and the next one starts with an empty palette. Influences are read through a cache of blocks with a maximum size (least
    recently used), so that faces in random order do not read the file for each vertex. Every chunk then has a palette and its indices are
    remapped. Check vertices before joints, because `JointPalette.add` undoes itself only when it fails.
  - [x] Task 2.5. In `AbstractStagedReader.java`, `nextChunkOf` passes the deformation and the limit (a package-private method that subclasses
    override, unlimited by default). After `applyTransform()` it sets the skin, joints, weights, palette and targets again, with the
    deltas multiplied by the linear part of the transform (without its translation).
  - [x] Task 2.6. Without a deformation nothing changes: same chunks, no extra reads and no extra allocation for each vertex.
  - [x] Task 2.7. Add tests to `IndexedChunkBuilderTest`, `StagedSceneTest` and `AbstractStagedReaderTest`: a position shared by several vertices (different
    normals) gives them the same influences and deltas, splitting by vertices and by joints, palettes, both kinds of target, points
    and lines, random order of faces, a bind shape with rotation, scale and reflection, two instances of one mesh with different
    deformations, and deletion of every temporary file.
- [x] **Task 3. Extract the reading of COLLADA sources** _(java)_ — implemented in `COLLADASources.java`, `COLLADASceneReader.java`, `COLLADAAnimationParser.java`, `COLLADASourcesTest.java`; Validated: 12146 tests pass; line coverage COLLADASources 100% (branch 93.44%), COLLADASceneReader 98.86%, COLLADAAnimationParser 99.54%; 0 Checkstyle, PMD, CPD and SpotBugs findings; Javadoc build passes.
  - [x] Task 3.1. Move `SourceData`, `FloatSink`, `IndexSink` with `IntReceiver`, `readSource`, `readFloatArray`, `readAccessor`, `copy` and `readInput` with
    `Input` from `COLLADASceneReader.java` to a new package-private `internal/collada/COLLADASources.java` that uses `COLLADAXml`, without
    changing behaviour or messages. `MeshContext` uses it.
  - [x] Task 3.2. Add there what controllers need: `Name_array` and `IDREF_array` read as a stream of tokens (never as one text, with the limit of
    length of `COLLADAAnimationParser`), and reading a small source into a `double[]` that grows with what is read, never with the declared `count`.
  - [x] Task 3.3. Create `COLLADASourcesTest`: offset and stride, accessors out of range, names split between text events, an array of names of the wrong
    type, a false `count`. The existing COLLADA tests pass unmodified.

### Group 2 — Controllers of the document

Parallelizable: yes — it is a single task

- [x] **Task 4. Parse skins and morphs** _(java)_ — implemented in `COLLADAControllerParser.java`, `COLLADAModel.java`, `COLLADASceneReader.java`, `COLLADASources.java`, `COLLADAControllerParserTest.java`, `COLLADASceneReaderTest.java`; Validated: 12210 tests pass (2 skipped); line/branch coverage COLLADAControllerParser 97.02%/94.90%, COLLADAModel 100%, COLLADASceneReader 98.59%/91.03%, COLLADASources 100%/96.72%; 0 Checkstyle, PMD, CPD and SpotBugs findings; Javadoc build passes.
  - [x] Task 4.1. In `COLLADAModel.java` add `sid` to `Node`, the ids of the `skeleton` elements to `NodeInstance`, the staged positions to `Geometry`, and
    `Skin` and `Morph` (or null) to `Controller`. Keep the current constructors. `close` methods delete the new files.

    ```java
    record Skin(List<String> joints, boolean byId, double[] inverseBindMatrices, Influences influences, long positionCount,
                boolean usesBindShape) { }   // matrices by columns, in the order of joints; null for identities
    record Morph(boolean relative, List<String> targets, double[] weights) { }
    ```
  - [x] Task 4.2. Create `internal/collada/COLLADAControllerParser.java`, package-private, used by `readController` only when animated reading is enabled. A
    static reading keeps skipping everything except the source and the bind shape.
  - [x] Task 4.3. `joints` and `vertex_weights`: the joints are those of the `JOINT` input of `vertex_weights`. If its source is not that of `joints`, the
    inverse bind matrices are matched by name. Matrices come by rows and must be finite.
  - [x] Task 4.4. `vcount` is staged and `v` is read as a stream, in blocks of whole vertices with a maximum size. The weights of a block are read from their
    staged source with `StagedGather`, whatever the order of the indices, and `InfluenceSelector` writes `influencesPerVertex` pairs for each position. Offsets
    and extra inputs are honoured. `-1` is the bind shape and gets the index after the last joint. A vertex without a positive weight
    gets that joint with weight 1. `usesBindShape` says whether it is needed.
  - [x] Task 4.5. Errors with the id of the controller: missing inputs or sources, a joint or weight index out of range, `v` and `vcount` that do not
    match, more than `SceneSkin.MAX_JOINTS` joints counting the bind shape, a vertex with more than 65536 influences.
  - [x] Task 4.6. `morph`: `method` (`NORMALIZED` by default, or `RELATIVE`), `MORPH_TARGET` (`IDREF_array` or `Name_array`, both ids of geometries) and
    `MORPH_WEIGHT`, with the same number of elements and finite weights. The model keeps, for the id of the weight source and that of its
    `float_array`, the controller and the accessor, for Task 6.
  - [x] Task 4.7. When animated reading is enabled, `readGeometry` keeps the positions of the `vertices` element also for a geometry without primitives, and
    without a second copy when a mesh already has them. `COLLADASceneReader` gets a constructor with `influencesPerVertex`.
  - [x] Task 4.8. Create `COLLADAControllerParserTest` and add tests to `COLLADASceneReaderTest`: SIDs, ids, other orders of inputs, shared weights in random order,
    `-1`, vertices without influences, more influences than the limit, both methods, each error, and a wrong controller that a static
    reading ignores.

### Group 3 — Skins and morphs of the scene

Parallelizable: yes — it is a single task

- [x] **Task 5. Resolve controllers in the hierarchy** _(java)_ — Validated: the two new Task 4 tests that contradicted Tasks 5.2 and 5.5 were corrected (node b added, getPath() assertions after the try block); 12234 tests pass; 0 Checkstyle, PMD, CPD and SpotBugs findings.
  - [x] Task 5.1. In `COLLADAHierarchy.java`, resolve the chain of an instance to: geometry, product of bind shapes (as today), at most one skin and at most one
    morph under it. Other chains whose inner controller deforms are an error (see the Task summary).
  - [x] Task 5.2. Once all nodes are visited, resolve the joints of each placement as in the Task summary, add a `SceneSkin` named after the controller (`name`
    or `id`) with the common root as skeleton root if there is one `skeleton`, and share it between placements with the same joints.
    Limit the total number of joints of all skins to `MAX_SKIN_JOINTS` (1 048 576), so that a small file cannot expand without end.
    Finding joints must not take quadratic time in the number of nodes.
  - [x] Task 5.3. A placement with a morph sets the weights of its node. If the node already has a morph, it goes to a new identity child, as the
    second camera does, which counts as a visit. Add `getMorphNodes(controllerId)` with the nodes that carry its weights.
  - [x] Task 5.4. Check that the positions of the geometry are as many as those of the skin and of every target. The message has the ids and both counts.
  - [x] Task 5.5. `COLLADASceneReader.stageHierarchy` builds the `StagedDeformation` of each placement and gives `StagedScene` the ownership of the files that are used.
    `closeUnused` deletes the rest, also when an error happens.
  - [x] Task 5.6. Add tests to `COLLADAHierarchyTest` and `COLLADASceneReaderTest`: joints by SID and by id, several `skeleton`, equal SIDs in two skeletons, copies made
    by `instance_node`, a joint after the instance, the bind-shape joint, two morphs in a node, skin of a morph, a target used twice, each error,
    the limit of joints, and no temporary file left.

### Group 4 — Animated weights

Parallelizable: yes — it is a single task

- [x] **Task 6. Animate morph weights** _(java)_ — `COLLADATargetResolver`, `COLLADAAnimationBuilder` and their tests; Validated: 12268 tests pass (2 skipped); line/branch coverage COLLADATargetResolver 100%/98.99%, COLLADAAnimationBuilder 100%/99.43%; 0 Checkstyle, PMD, CPD and SpotBugs findings; Javadoc build passes.
  - [x] Task 6.1. In `COLLADATargetResolver.java` add `MorphTarget(controller, first, count)`, found by the id of the weight source or of its `float_array`: `id(i)` is a
    weight (through the offset and stride of the accessor) and `id` is all of them. An index out of range is skipped, as the other targets
    that do not exist.
  - [x] Task 6.2. In `COLLADAAnimationBuilder.java` create one channel for each node of `getMorphNodes`, sharing keyframes, with `AnimationTarget.ofMorphWeights`.
    `Content` finds repeated weights for any number of them. Clips and limits apply as to the other channels.
  - [x] Task 6.3. Add tests to `COLLADATargetResolverTest` and `COLLADAAnimationBuilderTest`: both ids, one weight, all of them, more than 32 weights, different times,
    a repeated weight, two instances of a controller, a clip, and a controller that is not in the scene.

### Group 5 — Reader and acceptance tests

Parallelizable: yes — it is a single task

- [x] **Task 7. Give skins and morphs in `COLLADAReader`** _(java)_ — `COLLADAReader`, Javadoc of `AnimatableReader` and `COLLADASceneReader`, 6 fixtures and `COLLADAReaderTest` (68 tests; AC1-AC5 pass); Validated: 12282 tests pass (2 skipped); `COLLADAReader` 100% line and branch coverage (project 98.84% line, 95.20% branch); 0 Checkstyle (main and test), PMD, CPD and SpotBugs findings; Javadoc build passes.
  - [x] Task 7.1. `COLLADAReader.java` passes `influencesPerVertex` to `COLLADASceneReader` and the joint limit to `AbstractStagedReader`. Update the Javadoc of the class,
    of its two settings, of `AnimatableReader` (it says that COLLADA has no skins) and of `COLLADASceneReader`.
  - [x] Task 7.2. Write by hand in `src/test/resources/collada/`: `authored-skinned-sid.dae`, `authored-skinned-id.dae`, `authored-morphed.dae`,
    `authored-skinned-morphed.dae`, and the pair `authored-skeleton.dae` (centimeters, Z up, with a `bind_shape_matrix`) and `authored-skeleton.gltf`.
  - [x] Task 7.3. AC1: positions of `ChunkSkinner` at rest, between and at keyframes against values computed by hand, for both files.
  - [x] Task 7.4. AC2: positions of `ChunkMorpher` with `NORMALIZED` and `RELATIVE`, with rest weights and with weights animated at different times; and
    the skin of a morph with both.
  - [x] Task 7.5. AC3: a generated grid of more than 65535 vertices with 6 influences each. Chunks have at most 65535 vertices, the weights of each
    vertex add up to 1 within 1e-6, and vertices with the same rest position in different chunks have the same position at several
    times. Repeat it with a joint limit and check the size of the palettes.
  - [x] Task 7.6. AC4: the pair of files gives the same positions at several times, as in `read_whenSameSceneAsGltf_evaluatesToSamePositions`.
  - [x] Task 7.7. AC5: the static chunks of every new file are those of the same file without its joints, weights, targets and animations, and equal to the
    bind shape placed by the node.

### Group 6 — Verification and documentation

Parallelizable: no — the documentation has the results of the measurements, and the captures need the finished reader

- [x] **Task 8. Measure and check the whole project** _(java)_
  - [x] Task 8.1. Compare with `develop`, using generated files outside of the repository: a static COLLADA over 2 GB with `-Xmx200m`, and an X3D or OFF file, in
    order and with faces in random order (shared `IndexedChunkBuilder`). Times must not get worse beyond noise.
  - [x] Task 8.2. Measure a skinned and a morphed COLLADA of millions of vertices with a small heap, with and without a joint limit, also in random order.
  - [x] Task 8.3. Run the full build, Checkstyle (main and test), PMD, CPD, SpotBugs and the Javadoc commands of `CLAUDE.md`. All baselines stay at 0. Compare
    `javap -protected` of the public types with `develop`: the only addition is `AnimationTarget.ofMorphWeights`.
  - [x] Task 8.4. Update in `CLAUDE.md` the number of tests, the coverage and, if they change, the uses of the irurueta classes.
- [x] **Task 9. Capture GIFs as evidence for the pull request** — `ac1-skin.gif`, `ac2-morph.gif`, `ac3-chunks.gif` and `ac4-gltf.gif` in the captures folder, three frames of each checked; no repository code, no library bug found.
  - [x] Task 9.1. Write a throwaway Java program in a temporary folder outside of the repository (`mktemp -d "${TMPDIR:-/tmp}/iru-evidence-97.XXXXXX"`).
    It is never added to the repository, because the library does not draw (C4). It uses the compiled library and only the JDK: `Graphics2D` and the
    animated GIF writer of `ImageIO` (there is no `ffmpeg` here). Each frame draws what `COLLADAReader`, `AnimationSampler`,
    `ChunkSkinner` and `ChunkMorpher` give for its time, never positions computed apart.
  - [x] Task 9.2. Create one looping GIF for each criterion, at most 800 pixels wide and 5 MB, with the time and the name of the file in each frame:
    - `ac1-skin.gif`: `authored-skinned-sid.dae` and `authored-skinned-id.dae` side by side, with their joints.
    - `ac2-morph.gif`: `NORMALIZED` and `RELATIVE` side by side, with the animated weights as bars.
    - `ac3-chunks.gif`: the mesh of more than 65535 vertices bending, with a colour for each chunk, so that a gap would be seen.
    - `ac4-gltf.gif`: `authored-skeleton.dae` over `authored-skeleton.gltf` in the same axes and unit, with the largest distance between them.
  - [x] Task 9.3. Open several frames of each GIF and check that they move and show what they claim. If one is wrong, look for the cause in the library
    before changing the program.
  - [x] Task 9.4. Add to the Task summary, right after the `Evidence:` line, `Evidence captures: <path of the folder>`. Only capture: do not post, push or
    comment.
- [x] **Task 10. Update the documentation**
  - [x] Task 10.1. Run `/iru-update-docs` for `docs/modules/ROOT/pages/format-collada.adoc`: replace "Skins and morph targets" with what is read, how joints are found,
    `-1`, normals of targets, both methods, morph weights as targets, what is rejected, limits and the measurements of Task 8; and correct the
    sentences that say that controllers are skipped or that the settings have no effect.
  - [x] Task 10.2. Update `whats-new.adoc` (Unreleased) and the sentences about COLLADA skins, morph targets and partial weights in `animations.adoc`.
  - [x] Task 10.3. Build the site (`cd docs && npm run build`) and, if a diagram changes, validate Mermaid as in `CLAUDE.md`.
