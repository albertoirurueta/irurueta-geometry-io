# Implementation plan — Write animated scenes with GLTFWriter and report losses in the other writers (#99)

## Task summary

`GLTFWriter` writes the scene given with `GeometryWriter.setScene(Scene)`: node hierarchy, skins, morph targets, cameras, animations, and material colours
and visibility (`KHR_animation_pointer`, `KHR_node_visibility`, in `extensionsUsed` and never in `extensionsRequired`). What glTF cannot express directly is
converted, with a documented error. Every other writer that is given a scene and cannot store it reports it with new `GeometryFeature` values and writes the
rest pose. Without a scene, every writer gives the same bytes and the same reports as today.

Source: GitHub issue #99
Base branch: develop
Evidence: text,gif; target: pr
Evidence captures: /var/folders/pk/c9h_ys5j7n9djfd4c18pbnhm0000gn/T/iru-evidence-99.LmTaQG

Choices made on the user's behalf (challenge them in review):

- **Rest pose = global rest matrix of the node, also for skinned and morphed chunks.** It is the definition of the issue ("the vertices of each chunk with the
  global matrix of its node applied") and what a static reading of the same file gives. Joint matrices and rest morph weights are not applied; they are
  covered by the reported `SKINNING` and `MORPH_TARGETS`. The matrix is that of the scene that was *set*, so an edited scene is respected. Hidden nodes are
  written, as static readings do; their visibility is part of `SCENE_HIERARCHY`.
- **Nothing changes unless `setScene` was called with a scene** (C2). An animated reader without `setScene` gives today's output and today's reports.
- **AC5, decided by the user on 2026-12-30: four existing tests change.** Besides the two of `GeometryFeatureTest`, `JsonWriterTest.write_whenSceneIsSetForVersion1_ignoresIt` and
  `BinaryWriterTest.write_whenSceneIsSetForVersion2_ignoresIt` were written for #98, when JSON v1 and binary v2 ignored the scene. They are changed to expect the rest pose and the
  reported features (Task 2.6), and renamed accordingly.
- **AC5 exception of the enum.** `GeometryFeatureTest` checks that there are 19 features and that the camera ones are the last two. R21 adds values at
  the end of the enum, so those two tests must be adapted. No other existing test may be modified.
- **Vertex animations** (`VERTEX_ANIMATIONS`) get their enum value, but nothing can report it until #102 adds them to the model.
- **Node, camera and skin indices of the file are those of the scene.** Extra nodes go after them. `GLTFReader` numbers nodes depth first, so indices can
  differ after reading back; names and hierarchy do not. The first `n` materials of the file are those of the scene, in order and not merged.
- **Only what plays is written.** glTF does not allow negative times and has no duration. Channels are cut to `[0, getDuration()]`, and one channel gets a
  final keyframe that holds its value when the animation lasts longer than all of them.
- **Resampling is adaptive**: linear keyframes are added until the error is at most 1e-4 of the range of the values of the channel (1e-4 rad for
  rotations). The limit of keyframes per segment bounds memory. The constants are not public settings.
- **Diffuse colour and opacity animate the base colour** only where the static conversion (`MaterialConverter.fillPbr`) takes the base colour from them.
  Ambient and specular colours have no glTF equivalent and are reported as `ANIMATIONS`.
- **What glTF cannot hold is reported, never silently changed**: see the table of Task 4 and the losses listed in each task.
- **Khronos validator**: a tool run by hand from a temporary folder, as in #48. It is not added to `pom.xml`, `docs/package.json` or CI.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1. A scene keeps its animations through glTF, binary v3 and JSON v2 in any order, with the same values at several times." | unit tests `FormatConversionTest`, `GLTFWriterTest` | Task 3, Task 5, Task 6, Task 7, Task 8, Task 9, Task 10.1 | text, gif |
| 2 | "AC2. COLLADA files with `BEZIER` channels and operation lists, written as glTF, evaluate to the same positions within a documented tolerance." | unit tests `GLTFTrackConverterTest`, `GLTFNodeTrackConverterTest`, `FormatConversionTest` | Task 3, Task 4, Task 10.2, Task 13 | text, gif |
| 3 | "AC3. Written `.gltf` and `.glb` files pass the Khronos glTF validator with no errors; result recorded in the PR." | Khronos `gltf-validator` run by hand, its result recorded in this plan and in the PR | Task 11 | text |
| 4 | "AC4. Each writer that cannot hold a scene reports the new features, and its output is the rest pose." | unit test `SceneLossTest` over every writer | Task 1, Task 2, Task 10.3 | text |
| 5 | "AC5. Existing tests pass unmodified." | full test suite and `git diff` of the tests; exception: the four tests explained above | Task 1.4, Task 2.6, Task 12.1 | text |
| 6 | derived (C2): "without a scene, every writer gives the same bytes as today" | byte comparison with a build of `develop` | Task 12.2 | text |
| 7 | "AC-DOC. `format-gltf.adoc`, `conversion.adoc` with what each format keeps of an animated scene, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 13 | none |

## Current code state

Paths are relative to `src/main/java/com/irurueta/geometry/io`.

- **Writers**: `GeometryWriter.runWriting` locks, clears the lost features, sets the listener of the reader, reports `CAMERAS` if `!holdsCameras()` and the source
  has them, runs the subclass and unlocks. `readChunks()` is `final`, calls `reader.read()` and wraps the iterator in `SimplifyingChunkIterator` if there is a
  simplifier. Every writer uses it except `COLMAPWriter.Job.writeChunks`, which calls `source.read()`. `reportLost` throws `LostDataException` in strict mode.
- **Transforms**: STL, OBJ, PLY, point clouds, splats, OFF, VTK and COLMAP call `DataChunk.withTransformApplied()`. 3MF (`ThreeMFChunkWriter`), USD
  (`USDChunkWriter`) and JSON v1 (`writeTransform`) keep the matrix, or apply it if it does not fit. **Binary v2 does neither**: it reports `TRANSFORMS` and writes
  mesh space.
- **Animated readers** (`GLTFReader`, `COLLADAReader`, `BinaryReader`, `JsonReader` with `setAnimationEnabled(true)`) give chunks in mesh space, with `getNode()` and with
  the global rest matrix of the node as transform. `internal/core/SceneReferences` resolves a chunk to the scene that was set (identity, then index);
  `BinaryWriter.setSceneOf` and `JsonWriter.setSceneOf` are the pattern to create it, after `readChunks()`.
- **`GLTFWriter`**: `writeGltf()` runs `open()`, `readChunks()`, `writeDeclaredTextures()`, `writeChunks(iter)`, `output.align()`, `alignBufferLengths()`, `closeOutput()` and
  `writeDocument(dataLength)`. In GLB mode the document is written twice (to count, and to write), so it must not change in between.
- **`GLTFChunkWriter`** (`io`, package-private, 1005 lines): each chunk becomes a mesh with one primitive and a root node. JSON strings of accessors, buffer views,
  meshes and nodes are kept in lists. `addAccessor`, `addFloatAccessor` and `addBufferView` are private. `extensionsUsed` comes from the materials.
- **`internal/gltf/GLTFMaterialWriter`**: `register(material, hasUv0, hasUv1)` builds the JSON and merges equal materials. Textures are left out when the chunk has no
  coordinates for them. Emissive colours over 1 use `KHR_materials_emissive_strength`; the reader multiplies them back.
- **Rules of the reader** (`GLTFAnimationReader`, `GLTFPointerResolver`), which the writer must follow: float times, not negative and strictly increasing *as floats*;
  quaternions (x, y, z, w) in the file and (a, b, c, d) in the model; cubic tangents per second, stored as in-tangent, value and out-tangent for each keyframe;
  one channel for each property of a target; visibility `UNSIGNED_BYTE` with `STEP`; `aspectRatio` and `zfar` pointers only if the camera defines them.
- **Model**: `AnimationChannel` interpolations are `STEP`, `LINEAR`, `CUBICSPLINE` (tangents per second), `BEZIER` (control times and values) and `HERMITE` (tangents per
  segment). `AnimationSampler.sampleChannel(channel, time, result, offset)` evaluates one channel, and `sample(time, pose)` all of them. Targets can be partial
  (`ofColor`, `ofMorphWeights`) or a component of an operation (`ofOperation`). A node cannot have `OPERATION` and TRS channels in one animation. Rotation tracks
  align the signs of their quaternions and normalise the result; glTF viewers do not align the signs of cubic ones.
- **Colours**: `DIFFUSE_COLOR` is sRGB divided by 255, `BASE_COLOR` is linear. **Cameras**: the horizontal field of view can come without aspect ratio, far can be infinite,
  and near of an orthographic camera can be negative.
- **Tests**: `SceneSamples` (scene with every transform, operation, camera, interpolation and partial target, `assertSamePoses`), `SceneTestSources` (`source(scene, chunks)`,
  `gridScene`, `readAll`), Khronos models in `src/test/resources/gltf` and `authored-*.dae` in `src/test/resources/collada`.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests named
  `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`, `@TempDir` for files.
- Do not modify or delete existing test methods or helpers, except the two tests of Task 1.4 and the two of Task 2.6. If another one seems to need it, stop and report it.
- No change in `pom.xml` and no new dependency. Never commit `build-info.properties`. Do not touch the untracked `.DS_Store` and `.secrets.baseline` files.
- No public API change except the new `GeometryFeature` values. New hooks are package-private.
- Reuse `Transform4x4`, `GeometryInterpolator` and `KeyframeTrack` of `irurueta-geometry` and `AnimationSampler` of this library; never write the evaluation of
  an interpolation again. When something has to be written here because the dependency lacks it, state the reason in its Javadoc.
- C5: vertices are never held in the heap beyond one chunk. The scene, its keyframes and the JSON of nodes and accessors are, and it is documented.
- Run tests through the `iru-gate-runner` agent, for example `Agent({description: "Run glTF writer tests", subagent_type: "iru-gate-runner",
  prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"GLTFWriterTest\"}) and report a compact summary"})`.

### Group 1 — Foundations

Parallelizable: yes — the tasks edit different files, and none uses the result of another

- [x] **Task 1. Report the scene as lost and write the rest pose, in the base class of writers** _(java)_ — tests in `GeometryFeatureTest`, `GeometryWriterTest` and `RestPoseChunkIteratorTest` (`RestPoseChunkIterator` 100% line and branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 1.1. In `GeometryFeature.java` add **after** `LENS_DISTORTION`, in this order: `SCENE_HIERARCHY`, `ANIMATIONS`, `SKINNING`, `MORPH_TARGETS`,
    `SCENE_CAMERAS`, `VERTEX_ANIMATIONS`. The Javadoc says what each one includes (visibility is in `SCENE_HIERARCHY`; `CAMERAS` are those of photographs,
    `SCENE_CAMERAS` those of a scene) and that they are only reported when a scene was set.
  - [x] Task 1.2. In `GeometryWriter.java` add the package-private `boolean holdsScene()`, false by default. In `runWriting`, after the check of cameras and only if
    `getScene() != null && !holdsScene()`, report before anything is written: `SCENE_HIERARCHY` if the scene has nodes, `ANIMATIONS` if it has animations,
    `SKINNING` if it has skins, `MORPH_TARGETS` if a node has morph targets, `SCENE_CAMERAS` if it has cameras.
  - [x] Task 1.3. Create `RestPoseChunkIterator.java` (package-private in `io`, because it needs the non-public members of `DataChunk`). For a chunk with a node it returns a
    copy that shares its arrays, without node, skin, joints, palette and morph targets, and with the global rest matrix of `references.nodeOf(chunk)` as
    transform (null for the identity). Global matrices are computed once with a `ScenePose` of the scene that was set. A chunk without node only loses its
    skin and morph targets, and keeps its transform. It reports `SKINNING` and `MORPH_TARGETS` when a chunk has them and the scene did not say so. The copy is a new
    package-private method of `DataChunk`, next to `withTransformApplied()`, which never modifies the chunk of the reader.
    `readChunks()` wraps `reader.read()` with it when the scene is not held, **before** `SimplifyingChunkIterator`, so that the simplified surface is already placed.
    Add `final DataChunkIterator restPose(DataChunkIterator)` for `COLMAPWriter`.
  - [x] Task 1.4. Adapt `values_whenCalled_returnsAllFeatures` and `values_whenCalled_endsWithCameraFeatures` of `GeometryFeatureTest` (25 values; the camera features go before those of
    scenes) and add a test of the order of the new ones. Extend `GeometryWriterTest` (reports, strict mode fails before writing, no reports without a scene,
    simplifier with a scene) and create `RestPoseChunkIteratorTest`.
  - [x] Task 1.5. Update the Javadoc of `setScene`, which says that other writers ignore the scene.
- [x] **Task 3. Convert the keyframes of one property to glTF** _(java)_ — `GLTFTrack`, `GLTFTrackSampler`, `GLTFTrackConverter` and their tests in `internal/gltf` (line/branch coverage 100/93.3%, 100/88.8%, 98.7/87.7%), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 3.1. Create `internal/gltf/GLTFTrack.java`: an immutable result with `float[] times`, `float[] values`, component count and glTF interpolation
    (`STEP`, `LINEAR`, `CUBICSPLINE`, the last one with in-tangents and out-tangents). Its constructor checks the rules of the reader.
  - [x] Task 3.2. Create `internal/gltf/GLTFTrackSampler.java`: adaptive resampling of any function of time, given its breakpoints, between two times. Each segment between
    breakpoints is halved until linear interpolation (spherical for rotations) differs from the function by at most the tolerance at 1/4, 1/2 and 3/4, with a
    minimum and a maximum number of subdivisions. A jump at a breakpoint gives two keyframes, the first at `Math.nextDown` of the float time.
    ```java
    interface Function { void evaluate(double time, double[] result); }
    static GLTFTrack sample(Function function, double[] breakpoints, boolean[] jumps, Kind kind, double duration)
    ```
  - [x] Task 3.3. Create `internal/gltf/GLTFTrackConverter.java`, which converts the channel, or the partial channels, of one property. Exact cases:

    | Channel | glTF | Condition |
    |---|---|---|
    | `STEP`, `LINEAR`, `CUBICSPLINE` | the same | none |
    | `HERMITE` | `CUBICSPLINE` | tangent divided by the length of its segment |
    | `BEZIER` | `CUBICSPLINE`, tangent `3 * (control - value) / length` | control times at 1/3 and 2/3 of the segment (relative tolerance 1e-9) |
    | several partial channels | the same as each one | equal times and interpolation; missing components are the constant rest value |

    Everything else goes to `GLTFTrackSampler`. Cubic rotations are written with the signs of quaternions aligned (value and both tangents).
  - [x] Task 3.4. Cut to `[0, duration]`: constant and linear channels get an evaluated keyframe at the cut, and a cut cubic channel is resampled. Keyframes that are the same time
    as `float` are joined, keeping the last one. A channel with all its keyframes out of the range becomes one keyframe.
  - [x] Task 3.5. `GLTFTrackConverterTest`, `GLTFTrackSamplerTest` and `GLTFTrackTest`: each exact case compared with the source at many times, the measured error of resampled
    `BEZIER` below the tolerance, jumps, negative times, repeated float times, partial channels with equal and different times, sign alignment, limits of
    subdivisions.
- [x] **Task 5. Write scene materials without merging them** _(java)_ — `GLTFMaterialWriter`, tests in `GLTFMaterialWriterTest` (98.9% line, 87.6% branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 5.1. In `internal/gltf/GLTFMaterialWriter.java` add `setSceneMaterials(List<Material>, …)`, which reserves the first positions of `materials` in order. The entry of a scene
    material is built when the first chunk uses it, because its textures depend on the coordinates of the chunk. A second use with other coordinates gives a
    variant after the scene materials. `finishSceneMaterials()` writes those that no chunk used.
  - [x] Task 5.2. `List<Integer> indicesOf(int sceneMaterial)` gives the entry and its variants, so that channels animate all of them. Without scene materials the output is byte for
    byte the current one, and materials that are not in the scene are merged as today.
  - [x] Task 5.3. Accept, for each scene material, the largest animated emissive value, to raise `emissiveStrength` over 1 only when needed, and whether an animated opacity goes below 1,
    to write `BLEND` when the material does not set an alpha mode. Expose the strength that was written, to divide the keyframes by it.
  - [x] Task 5.4. Tests in `GLTFMaterialWriterTest`: two equal materials kept apart, order when chunks use them in reverse, variants, unused materials, emissive strength, alpha mode.

### Group 2 — Writers that cannot hold a scene, and conversions of nodes and properties

Parallelizable: yes — the tasks edit different files; Task 2 needs Task 1, and Tasks 4 and 6 need Task 3

- [x] **Task 2. Apply it in every writer** _(java)_ — tests in `BinaryWriterTest`, `JsonWriterTest` and `COLMAPWriterTest` (`COLMAPWriter` 98.3% line, 100% branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 2.1. `BinaryWriter`: `holdsScene()` is true only for version 3. With a scene, version 2 writes `chunk.withTransformApplied()` and does not report `TRANSFORMS`, since the
    vertices are placed. Without a scene it writes the same bytes as today.
  - [x] Task 2.2. `JsonWriter`: `holdsScene()` is true only for version 2. Version 1 keeps the transform, which is now that of the rest pose.
  - [x] Task 2.3. `COLMAPWriter.Job.writeChunks`: use `restPose(source.read())`.
  - [x] Task 2.4. Check the loops of `STLWriter`, `OBJWriter`, `PLYWriter`, `PointCloudWriter` and its subclasses, `AbstractSplatWriter`, `AbstractStagedMeshWriter`, `ThreeMFWriter` and `USDZWriter`: all of them
    go through `readChunks()`, so no change is expected. Listeners receive the placed chunks.
  - [x] Task 2.5. Tests in `BinaryWriterTest`, `JsonWriterTest` and `COLMAPWriterTest`, with a node whose matrix is not the identity.
  - [x] Task 2.6. Change `JsonWriterTest.write_whenSceneIsSetForVersion1_ignoresIt` and `BinaryWriterTest.write_whenSceneIsSetForVersion2_ignoresIt` (user decision): rename them (e.g.
    `write_whenSceneIsSetForVersion1_writesRestPose`), and assert that the output read back has the vertices placed by the global rest matrix of each node and that
    the scene features are reported. Keep the assertion that without `setScene` the bytes are those of today. No other existing test changes.
    (2.1, 2.2, 2.6 done: `BinaryWriterTest` and `JsonWriterTest` `..._writesRestPose`; suite passes; no new Checkstyle/PMD/CPD/SpotBugs issues.)
- [x] **Task 4. Convert nodes with matrices and lists of operations to TRS** _(java)_ — `GLTFTransforms`, `GLTFNodeTrackConverter` (with `GLTFTrackSampler.keyframes` and `GLTFTrackConverter.stepJumps`) and their tests (line/branch 100/98%, 100/96.7%), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 4.1. Create `internal/gltf/GLTFTransforms.java`: rest transform of a node as translation, rotation and scale. It uses `Transform4x4.decompose`; when it returns false it falls back
    to a decomposition of its own, whose Javadoc says why (the dependency rejects shear and zero scales). A zero scale is exact (rotation of the other axes, or
    the previous one). Shear is removed by orthogonalising the columns, and the result says that it is not exact.
  - [x] Task 4.2. Create `internal/gltf/GLTFNodeTrackConverter.java`: for a node with `OPERATION` channels, sample its local matrix with `AnimationSampler` and a `ScenePose`, decompose it, and give
    three tracks that share their times. The error is measured between the composed interpolated TRS and the exact matrix (translation relative to its range,
    linear part relative to its norm). Breakpoints are the keyframes of all the operations. The minimum number of subdivisions of a segment grows with the
    animated angles, at most 45 degrees between samples, so that whole turns are not missed. Constant tracks are left out if they are equal to the rest.
  - [x] Task 4.3. What is reported, by both writers of this group and of the next ones:

    | Case | Result | Reported |
    |---|---|---|
    | static node with shear | closest TRS | `SCENE_HIERARCHY` |
    | animated node with shear | closest TRS at each sample | `ANIMATIONS` |
    | ambient or specular colour, or a diffuse colour or opacity that the static conversion does not use | left out | `ANIMATIONS` |
    | pointer to `zfar` or `aspectRatio` that the camera does not define | left out | `ANIMATIONS` |
    | horizontal field of view without aspect ratio | written with aspect ratio 1 | `SCENE_CAMERAS` |
    | negative near of an orthographic camera | 0 | `SCENE_CAMERAS`, or `ANIMATIONS` if it is a keyframe |
    | animation without any channel left | left out, glTF needs one | `ANIMATIONS` |
    | morph weights of a node without a mesh | left out | `MORPH_TARGETS` |

  - [x] Task 4.4. `GLTFTransformsTest` and `GLTFNodeTrackConverterTest`: every type of operation, one turn of 360 degrees between two keyframes, scale animated to 0, mirrored scale, shear, and
    the error against `AnimationSampler` at random times (seeded).
- [x] **Task 6. Convert colours and cameras** _(java)_ — `GLTFCameraWriter`, `GLTFColorTrackConverter`, `SRGBColors.linearFromUnit` and their tests (line/branch 100/98.6%, 100/97.7%, `SRGBColors` 100/100%), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 6.1. Create `internal/gltf/GLTFCameraWriter.java`: JSON of the cameras (`yfov`, `aspectRatio` if available, `znear`, `zfar` if finite; `xmag` and `ymag` as half sizes) and tracks
    of their channels. A horizontal field of view gives `2 * atan(tan(x / 2) / aspect)`, resampled together with an animated aspect ratio.
  - [x] Task 6.2. Create `internal/gltf/GLTFColorTrackConverter.java`: base colour from `BASE_COLOR`, or from `DIFFUSE_COLOR` (sRGB to linear, resampled) and `OPACITY`, as in the table of Task 4.3,
    always as a `VEC4` clamped to 0–1; and emissive colour divided by the strength of Task 5.3. The sRGB conversion of `double` values goes in `SRGBColors`,
    shared with the existing one, whose results must not change.
  - [x] Task 6.3. Tests `GLTFCameraWriterTest`, `GLTFColorTrackConverterTest` and `SRGBColorsTest`.

### Group 3 — Geometry of the scene in the glTF chunk writer

Parallelizable: no — both tasks edit `GLTFChunkWriter.java` and its tests

- [x] **Task 7. Write nodes, meshes, skins and cameras of the scene** _(java)_ — `GLTFSceneNodes`, `GLTFChunkWriter` (`setScene`, `writeSkins`, `morphedNodesOf`), tests added (`GLTFSceneNodes` 100% line, 97.9% branch; `GLTFChunkWriter` 99.7/97.1%), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 7.1. Create `GLTFSceneNodes` in `internal/gltf` (nodes of the scene and meshes placed by them), so that `GLTFChunkWriter` does not grow more: node `i` of the scene is node `i` of the
    file, with name, children, camera, rest TRS (left out where it is the default) and `KHR_node_visibility` if it is hidden or its visibility is animated.
  - [x] Task 7.2. `GLTFChunkWriter.setScene(scene, references)`, optional. Chunks of one node with the same skin and the same morph targets (number and names) are primitives of one mesh.
    The first of these groups goes in the node, and each other one in an extra child node with the identity. A chunk without node is an extra root node, as
    today. With a node, the transform of the chunk is not used, since its vertices are in mesh space. Without a scene the current path is not changed.
  - [x] Task 7.3. A chunk name that differs from the name that `GLTFReader` will give (node name, or else mesh name) is reported as `NAMES`.
  - [x] Task 7.4. Skins: `joints`, `skeleton` only if it is an ancestor of all the joints or one of them, and `inverseBindMatrices` as `MAT4` with an exact last row. If the joints of a skin do not have a
    common root, which glTF requires, their roots become children of an extra identity node.
  - [x] Task 7.5. `JOINTS_n` (`UNSIGNED_SHORT`) and `WEIGHTS_n` (float) in groups of 4, with palettes resolved to joints of the skin. Repeated joints of a vertex are added together, joints with
    weight 0 are 0, a vertex without weights gets joint 0 with weight 1, and weights are only normalised when their sum is out of the tolerance of the validator.
  - [x] Task 7.6. Tests in `GLTFChunkWriterTest` and `GLTFSceneNodesTest`, reading the result with `GLTFReader`: hierarchy, several chunks and skins in a node, chunks without node, palettes, 1, 4 and 8
    influences, joints without common root, hidden nodes, every camera.
- [x] **Task 8. Write morph targets** _(java)_ — `GLTFChunkWriter`, `GLTFSceneNodes` (100% line, 99% branch) and their tests; suite passes, no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 8.1. `targets` of each primitive with `POSITION` (with `min` and `max`) and `NORMAL` deltas. A target without positions gets an accessor without buffer view (all zeros). Names go in
    `extras.targetNames`. Default weights are those of the node, or else those of the chunk. Weights that are not as many as the targets are a `GeometryDataException`.
  - [x] Task 8.2. Tests: names, targets with only normals, several primitives, a morphed and skinned chunk, non-finite deltas (replaced and reported as today).

### Group 4 — Animations and integration

Parallelizable: no — a single task

- [x] **Task 9. Write the animations and connect everything in `GLTFWriter`** _(java)_ — `GLTFAnimationWriter` (100% line, 99% branch), `GLTFChunkWriter.writeAnimations`, `GLTFWriter`, tests in `GLTFAnimationWriterTest` and `GLTFWriterTest`; 13049 tests pass, line/branch 98.92/95.54%, no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 9.1. Create `internal/gltf/GLTFAnimationWriter.java`: for each animation, group its channels by target and property, convert them (Tasks 3, 4 and 6) and write samplers and channels.
    Translation, rotation, scale and weights use their core paths; weights go to every node that has a mesh of the group. Visibility, colours and cameras use
    `KHR_animation_pointer`. Equal times share one accessor, with `min` and `max`. Data goes to the buffer after the chunks, so the document is the same in both
    passes of GLB, and the limits of 4 GiB and 1 GiB apply to it.
  - [x] Task 9.2. Hold the duration: if every channel ends before `getDuration()`, the first one gets a final keyframe with the same value (cubic: zero tangents).
  - [x] Task 9.3. `GLTFWriter`: `holdsScene()` returns true. In `writeGltf()`, when there is a scene, create the `SceneReferences` after `readChunks()` and `writeDeclaredTextures()`, set the scene in the
    chunk and material writers, and after `writeChunks(iter)` finish the materials, write skins and animations, and report every loss with `reportLost`.
    `extensionsUsed` gets `KHR_node_visibility` and `KHR_animation_pointer` only if they are used.
  - [x] Task 9.4. `GLTFAnimationWriterTest` and `GLTFWriterTest`: the scene of `SceneSamples` in the three storage modes, poses at several times (`assertSamePoses` where it is exact, and a tolerance
    elsewhere), names and durations, exact set of lost features, strict mode, listener and stream variants, limits of GLB, writer reused with and without scene,
    and a simplifier with a scene.
  - [x] Task 9.5. Update the Javadoc of `GLTFWriter`, `GLTFChunkWriter` and `GeometryWriter.setScene`.

### Group 5 — Tests between formats

Parallelizable: no — a single task

- [x] **Task 10. Check conversions between formats** _(java)_ — `FormatConversionTest`, `SceneLossTest` (new), `SceneSamples` (added `assertSamePosesWithAddedMaterials`); 13172 tests pass (2 skipped), line/branch 98.92/95.55%, no new Checkstyle/PMD/CPD/SpotBugs issues; no change in `src/main`.
  - [x] Task 10.1. AC1, in `FormatConversionTest`: a scene goes through glTF, binary v3 and JSON v2 in the six orders and has the same poses, skinned and morphed vertices at several times. Repeat it
    with the Khronos models already used there.
  - [x] Task 10.2. AC2: `authored-animated-hierarchy.dae`, `authored-animated-scene.dae`, `authored-animation-targets.dae`, `authored-skeleton.dae` and `authored-skinned-morphed.dae` to glTF. World positions of the vertices at
    many times differ by at most the documented tolerance, relative to the size of the scene. The test fails with the measured error in the message.
  - [x] Task 10.3. AC4: create `SceneLossTest`, parameterised over **every** writer (STL, OBJ, PLY, OFF, VTK, 3MF, USD, XYZ, PCD, LAS, E57, 3DGS PLY, `.splat`, SPZ, COLMAP, binary v2, JSON v1). It checks the exact
    set of new features, the failure in strict mode, and that the output read back has the vertices of the static reading of the source, for a rotated and nested
    node. Add the same check with a scene whose rest transform was edited. Splat writers use a source that they accept.
    (Measured AC2 error, largest distance between world positions relative to the size of the scene, tolerance 2e-4, 20000 times per animation: hierarchy
    9.9e-6, scene 7.1e-8, animation targets 7.5e-5 (no geometry: points placed by each node), skeleton 8.1e-8, skinned and morphed 1.0e-7. The node `skewed` of
    the hierarchy file has a static shear, is reported as `SCENE_HIERARCHY` and is not compared; its error is 5.5e-2.
    AC1: glTF sources keep poses (1e-6) and vertices (1e-6 of the size) in the six orders; glTF adds one default material to scenes without materials, which is not
    compared. The scene of `SceneSamples` is compared by vertex positions only (largest error 1.2e-5), without its animation with no channels, which glTF cannot hold.)

### Group 6 — Verification and documentation

Parallelizable: no — the documentation and the captures have the results of the measurements and of the validator

- [x] **Task 11. Run the Khronos validator** _(java)_ — 0 errors after two fixes in `GLTFSceneNodes` (100% line, 99.1% branch) with tests in `GLTFSceneNodesTest`; no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 11.1. Install npm `gltf-validator` in a new temporary folder outside of the repository. Write there, with a throwaway program, the scene of `SceneSamples`, the COLLADA files of Task 10.2 and
    the animated Khronos models, as `.gltf` (separate and embedded) and `.glb`, and validate all of them.
  - [x] Task 11.2. There must be 0 errors. Correct the writer, never the test, if there is one, and add a unit test for the rule. If the version of the validator does not know
    `KHR_animation_pointer` or `KHR_node_visibility`, record its exact messages and version, and check that a Khronos sample that uses them gives the same ones.
  - [x] Task 11.3. Record in this task the version, the number of files, and errors and warnings by code, for the pull request.
    Result, with the Khronos npm `gltf-validator` 2.0.0-dev.3.10 and every severity: **84 files** (28 scenes, each as GLB, separate and embedded:
    the scene of `SceneSamples`, a skinned and morphed grid, 11 authored COLLADA files, 10 Khronos models and 5 made-up edge cases for duplicate joints,
    animated colours of materials without factors and weights at the tolerance).
    - Errors: **0**.
    - Warnings: `NODE_SKINNED_MESH_LOCAL_TRANSFORMS` 12 (12 files), `NODE_SKINNED_MESH_NON_ROOT` 9 (9 files; the Khronos samples `RiggedFigure` and
      `RiggedSimple` give it too), `KHR_MATERIALS_EMISSIVE_STRENGTH_ZERO_FACTOR` 3 (3 files, one edge case: an emissive colour that is zero at rest and
      animated over 1).
    - Infos: `INCOMPLETE_EXTENSION_SUPPORT` 57, `NODE_EMPTY` 51, `UNUSED_OBJECT` 21, `UNSUPPORTED_EXTENSION` 6, `IMAGE_NPOT_DIMENSIONS` 3. Hints: 0.
    - The messages for the two extensions are the same as for the Khronos samples `AnimatedColorsCube` and `CubeVisibility`: for `KHR_animation_pointer`,
      "Validation support for this extension is incomplete; the asset may have undetected issues."; for `KHR_node_visibility`, "Cannot validate an
      extension as it is not supported by the validator: 'KHR_node_visibility'."
    - Errors found and fixed in the writer: `ACCESSOR_WEIGHTS_NON_NORMALIZED` (the validator adds the weights in single precision, one component of
      every set at a time, so some weights that were within the tolerance in double precision were not) and `DUPLICATE_ELEMENTS` (a skin with a
      repeated joint: each repetition is now an extra child node of the joint with the identity transform).
- [x] **Task 12. Check the whole project** _(java)_ — 13174 tests pass (2 skipped), line/branch 98.92/95.55%, Checkstyle (main and test), PMD, CPD and SpotBugs 0, Javadoc builds.
  - [x] Task 12.1. Full build, Checkstyle (main and test), PMD, CPD, SpotBugs and the Javadoc commands of `CLAUDE.md`. Baselines stay at 0. `git diff develop -- src/test` changes no existing test
    except the two of Task 1.4 and the two of Task 2.6. Compare `javap -protected` of the public types with `develop`: the only additions are the values of `GeometryFeature`.
  - [x] Task 12.2. C2: build `develop` in a temporary worktree outside of the repository, write files without a scene with every writer and both builds, and compare them byte by byte, and
    their lost features. Include animated readers without `setScene`. Remove the worktree afterwards.
  - [x] Task 12.3. Compare times and memory of `GLTFWriter` and of one staged writer with `develop`, with `-Xmx200m` and generated files over 2 GB; then measure a skinned and morphed scene
    of millions of vertices.
    (12.1: the only existing tests changed are the four of the choices above; `javap -protected` differs from `develop` only in the six new values
    of `GeometryFeature`.
    12.2: 95 inputs, static and with animation enabled, without `setScene`: 3782 cases and 3919 files with each build. Lost features and failures (119,
    the same in both) are identical. 3793 files are byte for byte equal; the other 126 are E57, which also differ between two runs of `develop`, and are equal
    once GUIDs, timestamps and page checksums are masked.
    12.3: binary PLY of 2.5 GB (50 million vertices, 100 million faces), `-Xmx200m`, `develop` / branch. Sequential faces: GLB 6.8-7.1 s / 6.7-7.1 s,
    legacy binary VTK 9.7-10.0 s / 9.3-9.5 s, heap pools at most 110 MB, resident 2.6 GB (glTF) and 4.4 GB (VTK, mapped pages included) with both,
    identical output. Faces in random order: VTK 65.6 s / 67.8 s, separate glTF 42.9 s / 41.4 s; GLB fails with both because it would exceed 4 GiB.
    Skinned and morphed scene (branch only, 6 influences, 2 targets), GLB: 1.7, 6.9 and 13.8 million vertices in 0.4, 1.2 and 2.1 s, with 135 MB of heap
    pools in all three.)
  - [x] Task 12.4. Update in `CLAUDE.md` the number of tests, the coverage and the table of irurueta classes.
- [x] **Task 13. Update the documentation**
  - [x] Task 13.1. Run `/iru-update-docs` for `format-gltf.adoc`: writing a scene, layout of nodes and materials, table of conversions with their error (measured in Task 10.2), table of losses,
    extensions, memory. Remove the statements that say that `GLTFWriter` does not write animations, skins, morph targets or cameras.
  - [x] Task 13.2. `conversion.adoc`: what each format keeps of an animated scene, the new features, and the rest pose (also for skinned and morphed chunks). Remove "pending" of issue 99.
  - [x] Task 13.3. `animations.adoc`, `reference.adoc` (features and measures), the pages of the formats that mention scenes, and `whats-new.adoc` (Unreleased).
  - [x] Task 13.4. Build the site (`cd docs && npm run build`) and, if a diagram changes, validate Mermaid as in `CLAUDE.md`.
  - [x] Task 13.5. In the final report, name what belongs in `irurueta-geometry`: a `Transform4x4.decompose` that accepts zero scales and gives the shear, and the conversion of Bézier and
    Hermite tracks to cubic splines with an adaptive resampling. Do not file issues.
- [x] **Task 14. Capture evidence for the pull request**
  - [x] Task 14.1. In a new temporary folder outside of the repository (`mktemp -d "${TMPDIR:-/tmp}/iru-evidence-99.XXXXXX"`), save as text the results of the tests of each criterion, the
    result of the validator (Task 11.3) and the comparison with `develop` (Task 12.2). Leave out user names and absolute paths of the machine.
  - [x] Task 14.2. Write a throwaway Java program there, never added to the repository because the library does not draw (C4), with only the compiled library and the JDK. Each frame draws what the
    readers, `AnimationSampler`, `ChunkMorpher` and `ChunkSkinner` give for its time. Looping GIFs of at most 800 pixels wide and 5 MB, with the time in each frame:
    `ac1-formats.gif` (original scene and the one read after glTF, binary v3 and JSON v2, side by side, with the largest distance to the original) and `ac2-collada.gif`
    (a COLLADA file with `BEZIER` channels and operations, and the glTF written from it).
  - [x] Task 14.3. Open several frames of each GIF and check that they move and show what they claim. If one is wrong, look for the cause in the library first.
  - [x] Task 14.4. Add to the Task summary, right after the `Evidence:` line, `Evidence captures: <path of the folder>`. Only capture: do not post, push or comment.
