# Implementation plan — USDA time samples and UsdSkel (#101)

## Task summary

`USDZReader` becomes an `AnimatableReader` for text layers (USDA, also inside USDZ). When enabled, prims are not flattened: chunks refer to
their node, and the scene has the time samples of transforms, cameras, visibility and material colours, and the skeletons and blend shapes of
UsdSkel. The limits of influences, joints and vertices apply as in glTF and COLLADA.

Source: GitHub issue #101
Base branch: develop
Evidence: gif,text; target: pr
Evidence captures: /private/var/folders/pk/c9h_ys5j7n9djfd4c18pbnhm0000gn/T/iru-evidence-101.tJtzfQ

Decided with the user:

- **Static reading of a layer with time samples** reads it as static: the default value of each attribute, or its earliest sample if it has no
  default. The rest pose follows the same rule. Time samples of points fail with and without animation.
- **Static reading of `SkelRoot`** treats it as a container and returns its meshes undeformed, as `COLLADAReader` does with the bind shape. Today
  they are skipped.

Choices made on the user's behalf (challenge them in review):

- **Time.** Seconds are `(timeCode - start) / rate`. The rate is `timeCodesPerSecond`, else `framesPerSecond`, else 24. The start is
  `startTimeCode`, or the earliest sample if it is not declared; the end is `endTimeCode`, or the latest sample. Samples out of the range are
  kept, so interpolation at its ends is right (as `COLLADACurveBuilder.Curve.clip`). A layer without anything animated has no `Animation`.
- **Interpolation.** A layer cannot say which one it wants (it is a setting of the USD stage), so the default of USD is used: linear for numbers,
  spherical for quaternions, held for tokens.
- **What a linear channel cannot represent is resampled**, only as much as needed: the field of view of a linear `focalLength` or aperture, and an
  `orient` that is not in the plain order translate, orient, scale. Extra keyframes are added until the error is at most 1e-6 rad.
  There is a limit of keyframes, over which it fails.
- **Rotations of three axes** (`rotateXYZ`) become three operations of the node, so angles are interpolated as USD does. Inverted operations that are
  animated work for translations and rotations. An animated inverted `scale` or `transform` fails, because its inverse is not linear.
- **`!resetXformStack!`** makes the prim a root node of the scene. It still inherits the visibility of its ancestors, which is folded into its own.
- **Joints are nodes**, children of the node of the `Skeleton`. Their rest transforms are `restTransforms`, or those that `bindTransforms` give. The
  constant values of a `SkelAnimation` are channels of one keyframe, not the rest pose.
- **`skel:geomBindTransform` is applied to the chunk** (positions, normals and offsets), like the bind shape of COLLADA. A vertex without a positive weight
  follows the node of its mesh, through one more joint.
- **Blend shapes** give `MorphTarget`s with position and normal deltas. In-between shapes are skipped and documented.
- **What fails** with a `GeometryDataException` that names the prim: time samples of points, normals, topology, primvars, `skel:` influences or
  `xformOpOrder`; a blocked sample (`None`) of an animated value that is read; `dualQuaternion` skinning; a camera with an aperture offset or
  whose projection changes; a joint that does not exist; and wrong counts. Problems that only matter to animation (skeleton, cameras, blend shapes, rate) never
  make a static reading fail.
- **What is skipped** and documented: samples of attributes that the reader does not use (`extent`, `purpose`, custom ones), of other inputs of
  `UsdPreviewSurface` and of textures, meshes bound to a skeleton outside a `SkelRoot` (read as rigid), and in-between shapes.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R2, epic AC3). For animated files, reading without animation gives the same chunks as before, and with it the rest pose gives the same positions within 1e-5 of the model size." | unit test `USDZReaderTest`; existing tests unmodified | Task 7, Task 10, Task 11.2 | text |
| 2 | "AC2 (R18). Animated transform operations, cameras, visibility and material inputs give the expected values at, between and outside time samples (epic AC12)." | unit tests `USDATransformTest`, `USDACameraTest`, `USDASceneBuilderTest`, `USDZReaderTest`, values computed by hand | Task 2, Task 4, Task 5, Task 8, Task 11.3 | gif |
| 3 | "AC3 (R18). A file with a skeleton and blend shapes gives the expected positions at several times." | unit test `USDZReaderTest`, positions computed by hand | Task 3, Task 6, Task 9, Task 10, Task 11.4 | gif |
| 4 | "AC4 (epic AC10). USDA files with node animation and with a skeleton evaluate to the same positions as the glTF file of the same scene, after taking unit and up axis into account." | unit test `USDZReaderTest` with two pairs of files written by hand; the USDA files are checked with `usdcat` and `usdchecker` | Task 11.5 | gif |
| 5 | "AC5 (R19). A skipped feature is read past, and an unsupported one fails with a clear message." | unit tests `USDAParserTest`, `USDASceneReaderTest`, `USDZReaderTest` | Task 1, Task 7, Task 9, Task 11.6 | text |
| 6 | derived (R7, R8, C3, C5): a generated skinned mesh of more than 65535 vertices with more than 4 influences gives chunks within the limits of vertices and joints, weights that add up to 1, and no gaps at several times. | unit test `USDZReaderTest` with a generated file; measures with `-Xmx200m` | Task 6, Task 10, Task 11.7, Task 12 | text |
| 7 | "AC-DOC. `format-usdz.adoc`, `animations.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 14 | none |

## Current code state

- **USD reading** (`internal/usd`):
  - `USDAParser.checkSuffix` rejects `.timeSamples`. Tests with a mocked `Handler` require that error, also for a relationship.
  - `USDASceneReader` stages arrays in one `ChunkStaging`. `kindOf` returns `null` (skipped with its descendants) for `Camera`, `SkelRoot`, `Skeleton`,
    `SkelAnimation` and `BlendShape`. `globalOf` composes the transforms. `int[]` primvars and those whose `elementSize` is not 1 are ignored.
  - `USDATransform` keeps one matrix for each operation. `USDAMaterialBuilder` builds one `Material` for each network. `USDAModel.Primitive` has two
    constructors that tests call, so both must stay.
  - Two paths give chunks: `ChunkSplitter` for direct prims, and `USDAMeshStager` with `IndexedChunkBuilder` for the others.
  - `USDASceneReaderTest.read_whenPrimsOfOtherTypes_skipsThemAndTheirChildren` requires that a static reading skips what is inside a `Camera`.
    `read_whenUnsupportedConstruct_throwsGeometryDataException` requires that `points.timeSamples` fails, naming it, even with one sample.
- **`USDZReader`** extends `GeometryReader`, not `AbstractStagedReader`, and applies the transform of each prim to its chunks.
- **Shared model**, used as it is: `Scene.Builder`, `NodeTransform.ofOperations` and `ofTranslationRotationScale`, `AnimationTarget.ofOperation`,
  `ofColor` and `ofMorphWeights`, `SceneCamera`, `SceneSkin`, `AnimationSettings` (used by `BinaryReader` and `JsonReader`), `InfluenceSelector`, and
  `IndexedChunkBuilder` with a `StagedDeformation` and a limit of joints.
- **Gaps in the shared code**:
  - `AnimationChannel` only interpolates `ROTATION` spherically: a quaternion inside a list of operations is interpolated value by value.
  - `StagedDeformation.Target` has positions and no normals.
  - `AbstractStagedReader.applyTransformKeepingDeformation` is private, and `USDZReader` needs it.
- **Matrices.** USD writes row vectors, so the order of the file is already column-major. The skinned position is
  `skeletonNode * jointChain * inverse(bindTransform) * geomBindTransform * point`; the transform of the mesh is not used.
- **Cameras.** They look along -Z with Y up, as in glTF. Fields of view come from `focalLength` and the apertures, all in the same unit. An
  orthographic half width is `horizontalAperture / 20` units of the scene. Fallbacks: focal length 50, apertures 20.955 and 15.2908, range 1 to 1000000.
- **Precedents**: `.archive/implementation_plan_97.md` (skins and morphs of COLLADA) and `_100.md` (static USDA); `COLLADAHierarchy`,
  `COLLADAAnimationBuilder` and `COLLADAControllerParser`.
- **Upstream**: nothing is missing in the irurueta libraries. `pom.xml` does not change.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of the user. Do not
  commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests named
  `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`.
- Do not modify or delete existing test methods or helpers, and do not weaken assertions. If one seems to need it, stop and report it.
- No change in `pom.xml`. Never commit `build-info.properties`. Classes of `internal` are public only if another package uses them.
- The scene, the keyframes and the joints are in the heap. Points, influences and offsets are never held there in proportion to the mesh (C5). Counts
  and offsets are `long`; check every cast to `int`.
- Errors are `GeometryDataException` with the path of the prim and, while parsing, the line.
- Run tests through the `iru-gate-runner` agent, for example `Agent({description: "Run USD parser tests", subagent_type: "iru-gate-runner",
  prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"USDAParserTest\"}) and report a compact summary"})`.

### Group 1 — Foundations

Parallelizable: yes — the three tasks edit different files and none uses the result of another

- [x] **Task 1. Parse time samples** _(java)_ — `USDAParser.java`, tests in `USDAParserTest.java` (96% line, 96% branch coverage). No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13414 tests).
  - [x] Task 1.1. In `internal/usd/USDAParser.java` add to `Handler` a default method and its receiver:

    ```java
    default TimeSampleSink timeSamples(String type, String name, boolean uniform) { return null; } // null: unsupported, as today

    interface TimeSampleSink extends ArraySink {   // numbers of a sample arrive flattened through integer and number
        void begin(double time) throws GeometryDataException;
        void value(Object value) throws GeometryDataException;   // tokens and strings; null for None
        void endSample() throws GeometryDataException;
    }
    ```

  - [x] Task 1.2. Stream the values of numeric types, scalars, tuples and arrays, without building lists. Read arrays of tokens as the other small
    arrays. A constant receiver skips the samples without storing them, still checking that the text is well formed.
  - [x] Task 1.3. Keep the current error and its text when the handler returns `null`, and for a relationship. A time that is not a finite number fails.
  - [x] Task 1.4. Extend `USDAParserTest`: scalars, tuples, arrays, tokens, `None`, an empty dictionary, a trailing comma, metadata after it, skipped samples with
    long arrays, and malformed text.
- [x] **Task 2. Keep samples and turn them into curves** _(java)_ — `USDASamples` (99% line, 95% branch), `USDATimeline` (100%, 100%), `USDACurve` (99%, 98%) with their tests. No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13414 tests).
  - [x] Task 2.1. Create `internal/usd/USDASamples.java`: the times and values of an attribute in growing primitive arrays, or its tokens. Samples are sorted by time, the
    last one wins if a time is repeated, all must have the same number of values, and values must be finite.
  - [x] Task 2.2. Create `internal/usd/USDATimeline.java`: rate, start, end and duration as in the Task summary, and the conversion of times to seconds. An end lower
    than the start, or a rate that is not positive and finite, fails.
  - [x] Task 2.3. Create `internal/usd/USDACurve.java`: immutable times and values that select, scale and negate components, and give an
    `AnimationChannel` (`linear` or `step`). Copies for other targets use `withTarget`.
  - [x] Task 2.4. Add there the resampling of a function of the curve: each segment is divided in halves until the linear value differs at most 1e-6 from the exact one, checked at
    several points of the segment, with a limit of keyframes.
  - [x] Task 2.5. Add `USDASamplesTest`, `USDATimelineTest` and `USDACurveTest`: random order, repeated times, every fallback of the times, an empty range, the error of the
    resampling measured against the exact function, and each error.
- [x] **Task 3. Carry normal offsets, and share the transform of deformed chunks** _(java)_ — `StagedDeformation` (100% line), `IndexedChunkBuilder` (99%, 96%), `ChunkTransformer` (100%, 88%), `DeformedChunkTransformer` (100%, 93%), `AbstractStagedReader` and `CLAUDE.md`; tests in `DeformedChunkTransformerTest` and `IndexedChunkBuilderTest`. `DeformedChunkTransformer` only needs public members of `DataChunk`, unlike what Task 3.3 assumed. No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13414 tests).
  - [x] Task 3.1. In `internal/core/StagedDeformation.java` add to `Target` the normals (`StagedArray`, or null), and keep the current constructor. Normals are always deltas.
  - [x] Task 3.2. In `internal/core/IndexedChunkBuilder.java` open them and give them to `MorphTarget`, only if the chunk has normals.
  - [x] Task 3.3. Move `applyTransformKeepingDeformation` and `transformVectors` from `AbstractStagedReader.java` to a package-private class `DeformedChunkTransformer` in
    `com.irurueta.geometry.io`, which needs package-private members of `DataChunk`. State it in its Javadoc and in the list of `CLAUDE.md`.
  - [x] Task 3.4. Transform normal deltas with the normal matrix `N`, divided by the length of `N * normal` of their vertex, because the base normal is normalised.
  - [x] Task 3.5. Extend `IndexedChunkBuilderTest` and add `DeformedChunkTransformerTest`: normals with several vertices for each point, a transform with rotation, scale that is
    not uniform and reflection, and targets without normals, whose results must not change.

### Group 2 — Pieces of the scene

Parallelizable: yes — the three tasks add or edit different classes, and only use those of Group 1

- [x] **Task 4. Animate the transform of a prim** _(java)_ — `USDATransform.java`; tests in `USDATransformTest` (100% line, 97% branch coverage). No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13528 tests, 2 skipped).
  - [x] Task 4.1. In `internal/usd/USDATransform.java` accept the samples of an operation. `matrix()` uses the default value or the earliest sample, and without samples gives
    exactly what it gives today.
  - [x] Task 4.2. Add the `NodeTransform` of the prim and its curves, each with the operation and first value it animates. Without animation the node has the matrix of
    `matrix()`, so that positions are those of the static reading.
  - [x] Task 4.3. Angles are in degrees in the file and in radians in the curves. Three-axis rotations, inverted operations and `orient` behave as in the Task summary. With the plain order translate, orient, scale (any of them
    can be missing), an animated `orient` uses `TRANSLATION`, `ROTATION` and `SCALE`.
  - [x] Task 4.4. Extend `USDATransformTest`, evaluating with `AnimationSampler` at, between and outside samples: each operation, the six rotation orders, an animated pivot with its
    inverse, `orient` in both forms against `Quaternion.slerp`, a sampled matrix, samples without default, reset, and each error.
- [x] **Task 5. Read cameras** _(java)_ — `USDACamera.java`; tests in `USDACameraTest` (100% line, 98% branch coverage). No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13528 tests, 2 skipped).
  - [x] Task 5.1. Create `internal/usd/USDACamera.java`: receives the attributes of a `Camera` prim and gives its `SceneCamera` (perspective with vertical field of view and aspect
    ratio, or orthographic) and its curves.
  - [x] Task 5.2. An animated focal length or aperture gives the field of view through the resampling of Task 2.4, over the union of the times of both. Apertures also animate the aspect ratio,
    or the half width and height. `clippingRange` animates `NEAR` and `FAR`.
  - [x] Task 5.3. Fail on an aperture offset other than 0, on a projection that changes, and on values that do not make a camera.
  - [x] Task 5.4. Add `USDACameraTest`: both projections, fallbacks, each animated value against the exact formula, and each error.
- [x] **Task 6. Stage influences and blend shapes** _(java)_ — `USDAInfluences` (100% line, 100% branch), `USDABlendShape` (97%, 96%), `USDAIndexMerge` (100%, 91%; the merge taken out of `USDAFaceSubsets`, 100%, 100%) with `USDAInfluencesTest` and `USDABlendShapeTest`; `StagedMesh.ArrayKind` is now public (93%, 100%). No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13528 tests, 2 skipped).
  - [x] Task 6.1. Create `internal/usd/USDAInfluences.java`: from the staged `skel:jointIndices` and `skel:jointWeights`, their element size and their interpolation (`vertex`, or `constant` for a rigid
    mesh), and an optional map from `skel:joints` of the mesh to those of the skeleton, write `influencesPerVertex` pairs for each point with `InfluenceSelector`, by blocks.
  - [x] Task 6.2. A point without a positive weight gets the additional joint with weight 1, and the result says whether that joint is needed. Fail on an index out of range with a weight that is not 0,
    and on lengths that do not match.
  - [x] Task 6.3. Create `internal/usd/USDABlendShape.java`: write the offsets and normal offsets of a shape as one delta for each point. With `pointIndices` in any order, sort them by blocks of limited
    size and merge them; a repeated point gets the last offset. Reuse the merge of `USDAFaceSubsets` instead of copying it, without changing its results.
  - [x] Task 6.4. Add `USDAInfluencesTest` and `USDABlendShapeTest`: more influences than the limit, constant influences, the map of joints, ascending and random indices over several blocks,
    points without offset, each error, and no temporary files after `close()`.

### Group 3 — Structure of the layer

Parallelizable: yes — one task

- [x] **Task 7. Read animation and UsdSkel in the scene reader** _(java)_ — `USDASceneReader`, new `USDAPrim`, `USDAStructure` and `USDASampleSinks`, `USDAModel`, `USDAMaterialBuilder`, `USDFormat`, tests in `USDASceneReaderTest`; coverage line/branch: USDASceneReader 99%/93%, USDAPrim 100%/96%, USDAMaterialBuilder 99%/85%, USDAModel, USDAStructure and USDASampleSinks 100% lines. No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13559 tests, 2 skipped).
  - [x] Task 7.1. In `internal/usd/USDASceneReader.java` add a constructor with the animation flag and the influences for each vertex, and keep the current one (static).
  - [x] Task 7.2. `SkelRoot` is a container in both modes. With animation, `Camera`, `Skeleton`, `SkelAnimation` and `BlendShape` prims are read, wherever they are, and what is inside a `Camera` stays skipped.
    Without it they are skipped, as today.
  - [x] Task 7.3. Handle time samples: transform operations, `visibility`, attributes of cameras, `diffuseColor`, `opacity` and `emissiveColor` of the surface, and the arrays of `SkelAnimation`. Fail or skip the others as in the Task summary.
    A static reading keeps only the value it uses.
  - [x] Task 7.4. In `internal/usd/USDAMaterialBuilder.java` use the earliest sample of an input without default, and give what each network animates (base colour, opacity as the alpha of the base colour, emissive colour).
    An input that reads a texture or a primvar is not animated.
  - [x] Task 7.5. Read the binding: `skel:skeleton` and `skel:animationSource` (inherited from the ancestors), `skel:joints`, `skel:blendShapes`, `skel:blendShapeTargets`, `skel:skinningMethod`, and
    `primvars:skel:geomBindTransform`. The influences are staged only with animation, and never become extra attributes.
  - [x] Task 7.6. Read `timeCodesPerSecond`, `framesPerSecond`, `startTimeCode` and `endTimeCode`; a wrong value only fails with animation.
  - [x] Task 7.7. Add tests to `USDASceneReaderTest` for each construct in both modes, static values without default, each failure, each skipped attribute (`extent.timeSamples` included), and a layer without animation whose model is the same as today.

### Group 4 — Scene

Parallelizable: no — Task 9 extends the builder that Task 8 creates

- [x] **Task 8. Build the nodes and their animation** _(java)_ — new `USDASceneBuilder`, `USDAModel`, tests in `USDASceneBuilderTest`; coverage line/branch: USDASceneBuilder 99%/94%, USDAModel 100%/100%. No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13585 tests, 2 skipped).
  - [x] Task 8.1. Create `internal/usd/USDASceneBuilder.java`: one node for each `Xform`, `Scope`, typeless, geometry, camera, `SkelRoot` and `Skeleton` prim, named as its display name or its name, and the scene with the
    cameras, the materials of the chunks and one `Animation` with the duration of the timeline.
  - [x] Task 8.2. A prim that resets the stack is a root node, with the visibility of its ancestors folded into its own: rest value and held samples.
  - [x] Task 8.3. `visibility` gives step channels: `invisible` is 0, and `inherited` or a blocked sample is 1.
  - [x] Task 8.4. Animated materials give channels of `BASE_COLOR`, partial for the colour or the opacity, and `EMISSIVE_COLOR`. A material that no prim uses gives none.
  - [x] Task 8.5. In `internal/usd/USDAModel.java` add the scene and, for each primitive, its node, deformation and geometry bind transform, without changing the constructors that tests use. `close()` deletes the new files.
  - [x] Task 8.6. Add `USDASceneBuilderTest`: hierarchy, names, reset under a hidden and animated parent, visibility, colours, cameras, times in seconds, and a layer without animation.
- [x] **Task 9. Build skeletons, skins and blend shapes** _(java)_ — new `USDASkeleton` and `USDASkelAnimation`, `USDASceneBuilder`, tests in `USDASkeletonTest` and `USDASceneBuilderTest`; coverage line/branch: USDASkeleton 100%/98%, USDASkelAnimation 98%/94%, USDASceneBuilder 99%/94%. No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13585 tests, 2 skipped). The scene is built by `USDASceneBuilder.build(model)`, which the reader of Task 10 calls after `USDASceneReader.read`.
  - [x] Task 9.1. Create `internal/usd/USDASkeleton.java`: the joints with their parent from their paths (`Hips/Spine`; the nearest ancestor that is a joint), their rest transforms and their inverse bind matrices.
    A parent can come after its children in the file. Fail on wrong counts, repeated joints and a bind transform without inverse.
  - [x] Task 9.2. The `SkelAnimation` of a skeleton gives `TRANSLATION`, `ROTATION` and `SCALE` channels to the joints it names; the others keep their rest transform. Rest matrices of animated joints are decomposed, and
    one with shear fails. Finding joints by name must not take quadratic time.
  - [x] Task 9.3. Each skinned mesh gets a `SceneSkin`, shared by meshes with the same skeleton that do not need the additional joint. The additional joint is the node of the mesh with the inverse of `skel:geomBindTransform`.
    Limit the joints of a skin to `SceneSkin.MAX_JOINTS`, and those of all skins to 1 048 576.
  - [x] Task 9.4. Each mesh with blend shapes gets its targets and rest weights of 0. The animation gives one channel with the weights in the order of the mesh, and 0 for a shape that it does not have.
  - [x] Task 9.5. Add `USDASkeletonTest` and extend `USDASceneBuilderTest`: order of joints, partial animations, constant values, two meshes and one skeleton, two skeletons, inherited bindings, a mesh out of `SkelRoot`, and each error.

### Group 5 — Reader

Parallelizable: yes — one task

- [x] **Task 10. Make `USDZReader` an `AnimatableReader`** _(java)_ — `USDZReader`, `USDAMeshStager` (new `stageAny`; `stage` still rejects a prim without general topology, as its existing test requires), `AnimatableReader`, `USDASceneReader` and `USDAParser` Javadoc; tests in `USDZReaderTest` and `USDAMeshStagerTest`; coverage line/branch: USDZReader 99%/95%, USDAMeshStager 99%/98%. No new Checkstyle (main, test), PMD, CPD or SpotBugs findings; Javadoc builds; full suite passes (13600 tests, 2 skipped).
  - [x] Task 10.1. In `USDZReader.java` implement `AnimatableReader` with `AnimationSettings`. The scene is available when `read()` returns, `null` without animation or after a failure, and stays after the reading ends.
  - [x] Task 10.2. With animation, chunks keep the space of their mesh and get their node and its global rest transform, as in `AbstractStagedReader`. Without it nothing changes.
  - [x] Task 10.3. Prims with a deformation always use `USDAMeshStager` and `IndexedChunkBuilder`, with the deformation and the limit of joints. `USDAMeshStager.stage` accepts for them a prim without general topology. Apply
    `skel:geomBindTransform` with `DeformedChunkTransformer`.
  - [x] Task 10.4. Delete every temporary file when the prim or the reading ends, on failure, in `close()` and in `abandonReading()`.
  - [x] Task 10.5. Update the Javadoc of `USDZReader`, `USDASceneReader`, `USDAParser` and `AnimatableReader` with what is read, skipped and rejected.
  - [x] Task 10.6. Add tests to `USDZReaderTest`: the settings and their errors (as in `COLLADAReaderTest`), the scene before and after reading, reading twice in both modes, nodes and transforms of chunks, a USDZ package, and temporary files.

### Group 6 — Acceptance

Parallelizable: yes — one task

- [x] **Task 11. Prove the acceptance criteria** _(java)_ — new `usd/authored-*.usda` (4), `gltf/authored-animated-nodes.gltf` and `gltf/authored-skeleton.gltf` with rows in `gltf-samples.md`; 12 tests in `USDZReaderTest`; fixed `USDAParser` so that rejected time samples name the property; `usdcat` and `usdchecker` succeed on the 4 USDA files; full suite passes (13612 tests, 2 skipped), Javadoc builds, license headers present; line/branch coverage: USDAParser 97%/96%, USDZReader 99%/96% (project 98.96%/95.66%); no new Checkstyle (main, test), PMD, CPD or SpotBugs findings.
  - [x] Task 11.1. Write by hand in `src/test/resources/usd/`: `authored-animated-scene.usda` (operations, camera, visibility and material), `authored-skinned-morphed.usda`, and the pairs `authored-animated-nodes.usda` and
    `.gltf`, and `authored-skeleton.usda` and `.gltf` (centimetres and Z up in USDA, metres and Y up in glTF, and a `skel:geomBindTransform`). Put the glTF files in `gltf/`, with their rows in `gltf-samples.md`.
    Check the USDA files with `usdcat` and `usdchecker`, which are not part of the tests, and report the results.
  - [x] Task 11.2. AC1: for each file, the rest pose gives the positions of the static chunks within 1e-5 of the size of the model. In the files with a skeleton, the rest pose must be the bind pose for this to hold; say so in the test.
  - [x] Task 11.3. AC2: values computed by hand at, between and outside the samples, with a `startTimeCode` that is not 0 and a rate that is not 24.
  - [x] Task 11.4. AC3: positions and normals of `ChunkSkinner` and `ChunkMorpher` at several times against values computed by hand: skeleton, blend shapes, and both.
  - [x] Task 11.5. AC4: both pairs give the same positions at several times, converted with `getMetersPerUnit()` and `getUpAxis()`, with a named tolerance.
  - [x] Task 11.6. AC5: a file with every skipped feature is read, and each unsupported one fails with a message that names it and its prim.
  - [x] Task 11.7. A generated grid of more than 65535 vertices with 6 influences each: limits of vertices and joints, weights that add up to 1 within 1e-6, and equal positions of the vertices that chunks share, at several times.
  - [x] Task 11.8. Convert an animated USDA to `.glb` with `GLTFWriter` and read it back: same positions at several times.

### Group 7 — Verification and documentation

Parallelizable: no — the documentation has the results of the measures

- [x] **Task 12. Measure and check the whole project** _(java)_ — static readings equal to `develop` (2.30 GB USDA 9.0-9.3 s vs 9.1-10.5 s; 3.50 GB COLLADA 15.9-16.3 s vs 16.2-16.8 s in order, 154.8-189.3 s vs 172.7-174.2 s in random order; same CRC). Animated skinned and morphed USDA with `-Xmx200m` (2.3M / 4.6M vertices): in order 3.9 / 7.6 s, with a limit of 64 joints 4.4 / 9.1 s; random order 25.0 / 58.1 s, with the limit 151.7 / 328.6 s; no fix needed. Build, 13612 tests (2 skipped), coverage 98.96%/95.66%, Checkstyle (main, test), PMD, CPD, SpotBugs at 0, Javadoc without errors; `javap -protected` only changes `USDZReader`; no existing test member changed; `CLAUDE.md` updated.
  - [x] Task 12.1. In the scratchpad, not in the repository, compare with `develop` (a temporary worktree, removed afterwards) a static layer of `USDZWriter` over 2 GB with `-Xmx200m`: equal chunks and similar time. Repeat with a COLLADA file, because
    `IndexedChunkBuilder` and `AbstractStagedReader` changed.
  - [x] Task 12.2. Measure a skinned mesh with blend shapes of millions of vertices with `-Xmx200m`, with and without a limit of joints, with faces and `pointIndices` in order and in random order, and with twice the size. Fix the cause of any time that is not close to linear.
  - [x] Task 12.3. Run the full build, Checkstyle (main and test), PMD, CPD, SpotBugs and the Javadoc commands of `CLAUDE.md`. All baselines stay at 0. Compare `javap -protected` of the public types with `develop`: only `USDZReader` changes, with the
    methods of `AnimatableReader`.
  - [x] Task 12.4. Check with `git diff develop -- src/test` that no existing test method changed. Update in `CLAUDE.md` the counts of tests, the coverage, the description of USD, the list of helpers in `io` and the table of irurueta classes.
- [x] **Task 13. Capture GIFs as evidence for the pull request** — `ac2-scene.gif`, `ac3-skeleton.gif` and `ac4-gltf.gif` (41 frames each, under 1 MB, 800 pixels wide) in the folder of `Evidence captures`; frames checked; largest USDA/glTF distance 2.7e-7 m. Nothing posted.
  - [x] Task 13.1. Write a throwaway Java program in a temporary folder outside of the repository (`mktemp -d "${TMPDIR:-/tmp}/iru-evidence-101.XXXXXX"`), never added to it, because the library does not draw (C4). It uses the compiled library and only the JDK
    (`Graphics2D` and the animated GIF writer of `ImageIO`). Each frame draws what `USDZReader`, `AnimationSampler`, `ScenePose`, `ChunkSkinner` and `ChunkMorpher` give for its time, never positions computed apart.
  - [x] Task 13.2. Create one looping GIF for each criterion, at most 800 pixels wide and 5 MB, with the time and the name of the file in each frame: `ac2-scene.gif` (operations, visibility, colour, and the view of the animated camera), `ac3-skeleton.gif` (joints,
    skinned mesh, and the weights of the blend shapes as bars) and `ac4-gltf.gif` (both USDA files over their glTF pairs in the same axes and unit, with the largest distance between them).
  - [x] Task 13.3. Open several frames of each GIF and check that they move and show what they claim. If one is wrong, look for the cause in the library before changing the program.
  - [x] Task 13.4. Add to the Task summary, right after the `Evidence:` line, `Evidence captures: <path of the folder>`. Only capture: do not post, push or comment.
- [x] **Task 14. Update the documentation** — `format-usdz.adoc` (Animated reading, limits, measures), `animations.adoc`, `whats-new.adoc`, `CHANGELOG.md`, `README.md`, `index.adoc`, `reference.adoc`, `conversion.adoc`; site builds, 10 Mermaid diagrams pass, anchors resolve.
  - [x] Task 14.1. Run `/iru-update-docs`. In `format-usdz.adoc` add how to read an animated file, times, what is read, skipped and rejected, UsdSkel, the change for `SkelRoot` and time samples in a static reading, and the measures; and correct _Limits of the reader_ and
    _What is not supported_.
  - [x] Task 14.2. In `animations.adoc` add USD where glTF and COLLADA are named (types, settings, _Not read yet_), and the resampling of fields of view and `orient`.
  - [x] Task 14.3. Add the entries to `whats-new.adoc` and `CHANGELOG.md`, and correct `README.md`, `index.adoc`, `reference.adoc` and `conversion.adoc` where they say that USD animation is not read.
  - [x] Task 14.4. Build the site (`cd docs && npm run build`) and, if a diagram changes, validate Mermaid as in `CLAUDE.md`.
