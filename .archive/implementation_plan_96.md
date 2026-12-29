# Implementation plan — COLLADA scene, node animations and clips, cameras and material colours (#96)

## Task summary

Make `COLLADAReader` an `AnimatableReader`: when animated reading is enabled it gives the node hierarchy, each local transform as
its ordered list of operations, the node animations and clips, the cameras and the animated material colours. Skin and morph
controllers belong to #97. COLLADA animates single operations of a node, or single members of them, which the shared animation model
cannot express today, so that model is extended first. Without opting in, chunks are the same as today, except for `lookat`.

Source: GitHub issue #96
Base branch: develop
Evidence: text; target: pr

Decided by the user:

- **`lookat` is corrected in both modes.** Its matrix becomes camera to parent (columns right, up, -direction and the eye as
  translation), the inverse of the current one. This is a deliberate exception to constraint C2, recorded as a bug fix.

Choices made on the user's behalf (challenge them in review):

- **Operations are animated as such, not baked into matrices.** A new `AnimationTarget` says which operation, and which of its
  values, a channel animates. Baking would lose exactness between keyframes (for example a rotation of 360 degrees) and need a
  sampling rate.
- **`TransformOperation` gets the types `SKEW` and `LOOK_AT`**, so that their own values can be animated.
- **Keyframes are shared between copies.** An animation of a node that is instanced many times gives one channel for each copy, all
  sharing the same arrays (`AnimationChannel.withTarget`). Without it a small file could expand without limit (C5).
- **Matrices are interpolated element by element**, as the specification says for any output with several values.
- **`(i)(j)` of a matrix is column `i`, row `j`.** The specification does not settle it; Assimp does it this way, for example
  `(3)(0)` is the X translation. `(i)` of a vector is its value `i`.
- **Interpolation belongs to each segment** and can be mixed in a sampler. Uniform samplers keep their type. Mixed ones become
  `BEZIER`, which represents `LINEAR` and `HERMITE` exactly; a `STEP` segment is held with an extra keyframe at `Math.nextDown` of its
  end. A sampler without `INTERPOLATION` is `LINEAR`.
- **Tangents**: one time followed by one value per parameter (the specification), a time and a value for each parameter, or only
  values (a degenerate form of some exporters: the control times are at one and two thirds of the segment).
- **Clips**: times are shifted so that a clip starts at 0, its duration is `end - start`, and keyframes that do not affect it are
  dropped. `start` is 0 by default and `end` is the last keyframe of its animations. If there are clips, the animations that no clip
  uses form one more animation at the end, because the specification says that they are still to be played.
- **Transparency is a new property `OPACITY`** (1 value, from 0 to 1) of materials, because `BASE_COLOR` belongs to PBR materials.
- **Horizontal field of view**: COLLADA allows only `xfov`, whose vertical one depends on the aspect ratio in a way that is not linear.
  `SceneCamera` can be defined by it, with a new property `HORIZONTAL_FIELD_OF_VIEW`. With `xfov` and `yfov`, the aspect ratio is
  `tan(xfov / 2) / tan(yfov / 2)`.
- **An orthographic camera with only `xmag` or `ymag`, and no `aspect_ratio`, is square.** `xmag` and `ymag` are half extents.
- **What is skipped and what fails** (R19). Skipped, and documented: targets that do not exist or that the scene does not model (lights,
  shininess, controllers, `extra`). A `GeometryDataException`: an interpolation other than the four supported, wrong keyframes, two
  channels for the same value, and an animation of a supported property that cannot be represented (see Task 11).
- **Skinned meshes stay in their bind shape until #97**: the `bind_shape_matrix` is applied to the vertices, and the node is that of the
  instance. `setInfluencesPerVertex` and `setMaxJointsInChunk` are kept and checked, but have no effect yet.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R2, epic AC3). For animated files, reading without animation gives the same chunks as before, and reading with it and applying the rest pose gives the same positions within 1e-5 of the model size." | unit tests `COLLADAReaderTest`, `COLLADASceneReaderTest` | Task 6, Task 8, Task 12.3 | text |
| 2 | "AC2 (R17). Each kind of target (whole operation, single member, matrix element, whole matrix) and each interpolation gives the expected node matrices at, between and outside keyframes." | unit tests `AnimationSamplerTest`, `COLLADACurveBuilderTest`, `COLLADAReaderTest` | Task 5, Task 7, Task 11, Task 12.3 | text |
| 3 | "AC3 (R17). A file with two clips gives two animations with the right durations; without clips, one." | unit tests `COLLADAAnimationBuilderTest`, `COLLADAReaderTest` | Task 11, Task 12.3 | text |
| 4 | "AC4 (R22, epic AC12). A file with an animated material colour gives the expected values, and the `Material` of the chunks does not change." | unit test `COLLADAReaderTest` | Task 4, Task 11, Task 12.3 | text |
| 5 | "AC5 (epic AC10, part). A COLLADA file with node animation evaluates to the same positions as the glTF file of the same scene, after taking unit and up axis into account." | unit test `COLLADAReaderTest` with a pair of files written by hand | Task 12.3 | text |
| 6 | "AC6 (R19). An unsupported interpolation fails with a clear message." | unit tests `COLLADACurveBuilderTest`, `COLLADAReaderTest` | Task 7, Task 12.3 | text |
| 7 | "AC-DOC. `format-collada.adoc`, `animations.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 14 | none |

## Current code state

- **Model** (`com.irurueta.geometry.io`):
  - `AnimationChannel`: a channel has a `Property` and the index of a target. The number of values is that of the property, except
    `MORPH_WEIGHTS`. All factories go through `checkCommon`. It cannot refer to an operation nor to part of a value.
  - `Animation` rejects two channels with the same target and property. Its duration is the time of its last keyframe.
  - `NodeTransform.ofOperations` and `TransformOperation` (types `TRANSLATION`, `AXIS_ROTATION`, `QUATERNION_ROTATION`, `SCALE`, `MATRIX`)
    exist, with a name for the SID. `computeMatrix` allocates. A rotation axis of length 0 is rejected.
  - `AnimationSampler`: 10 values for each node with animated translation, rotation or scale, then the other channels (`Output`).
  - `ScenePose.setLocalMatrix` is what operations need. `ScenePoseColors` has 5 colours and 16 values for each material, with the
    offsets in `Scene`. `ScenePoseCameras` has 6 parameters for each camera. `Scene.checkTarget` is shared with the sampler.
- **COLLADA** (`internal/collada`):
  - `COLLADASceneReader` (2738 lines) has all the parsing and, as private methods, the XML helpers (`nextChild`, `skip`, `readString`,
    `readNumbers`...). `readNode` composes one matrix with `GLTFScene.multiply` and drops the SIDs. `flatten` and `visit` expand
    `instance_node` with `MAX_NODE_DEPTH` and `MAX_INSTANCES`. Animations, clips and cameras are skipped.
  - `COLLADAModel` has the records `Node`, `Effect`, `Property`, `Param`; `COLLADAMaterialBuilder` builds and caches each `Material`.
    `COLLADAMaterialBuilderTest` builds `Effect`, `Param` and `Property` directly, so their current constructors must stay.
- **Staging**: `StagedScene.Instance` has a global matrix that `AbstractStagedReader.nextChunkOf` applies to the chunk. It has no node. Other
  readers (X3D, 3DS, OFF, VTK, DXF) use both classes and must not change.
- **glTF precedent**: `GLTFReader.setAnimationEnabled`, `getScene`, `setInfluencesPerVertex`, `setMaxJointsInChunk` and `place`. In an animated
  reading `DataChunk.getTransform()` is the global rest matrix, null for the identity.
- **Upstream** (`irurueta-geometry`): `Transform4x4`, `KeyframeTrack` (control times can be one per segment or one per segment and component,
  and are clamped) and `KeyframeType.vector` are enough. `pom.xml` does not change. A track has a single mode; one mode per segment would
  make the conversion of mixed samplers unnecessary (to be reported to the user as an improvement of `irurueta-numerical` and
  `irurueta-geometry`).
- **Precedent**: `.archive/implementation_plan_91.md`.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of the user. Do
  not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests named
  `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`.
- Do not modify or delete existing test methods or helpers, except those listed in Tasks 2.5 and 6.4. No assertion is weakened.
- No change in `pom.xml`. Never commit `build-info.properties`.
- Matrices are column-major, quaternions are (a, b, c, d), scalar first, times are in seconds and angles in radians.
- Methods called for each frame allocate nothing, except to report an error.
- Run tests through the `iru-gate-runner` agent, for example `Agent({description: "Run sampler tests", subagent_type: "iru-gate-runner",
  prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"AnimationSamplerTest\"}) and report a compact summary"})`.

### Group 1 — Values of the shared model

Parallelizable: yes — the three tasks edit different files and none uses the result of another

- [x] **Task 1. Add skew and look-at operations** _(java)_ — tests in TransformOperationTest (100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 1.1. In `src/main/java/com/irurueta/geometry/io/TransformOperation.java` add the types `SKEW` and `LOOK_AT` with these factories:

    ```java
    public static TransformOperation skew(String name, double angle, double[] rotationAxis, double[] translationAxis) // 7 values
    public static TransformOperation lookAt(String name, double[] eye, double[] interest, double[] up)                // 9 values
    ```

    The skew is the one of `COLLADASceneReader.skew`, with the angle in radians. The look-at goes from the space of the camera (-Z towards
    the interest point, +Y up) to that of the parent. Degenerate axes give the identity, and values that are not finite are an
    `IllegalArgumentException`. Update the list of `getValues()`.
  - [x] Task 1.2. Add package-private methods for the sampler: `static int getValueCount(Type type)`, `void copyValues(double[] result, int offset)`
    and `static void computeMatrix(Type type, double[] values, int offset, double[] result, int resultOffset, double[] scratch)`, which
    allocates nothing and never throws because of the values: a rotation whose axis or quaternion has no valid norm is the identity. The
    constructor uses the same code after its current checks, so matrices of the existing types do not change.
  - [x] Task 1.3. Add tests to `TransformOperationTest`: both types against matrices computed by hand, a look-at whose inverse maps the eye to
    the origin and the interest point to -Z, degenerate and wrong arguments, `NodeTransform.ofOperations` with them, and every type with
    `computeMatrix` at an offset, with a null axis and without allocating.
- [x] **Task 2. Let channels animate operations and part of a value** _(java)_ — AnimationTarget (new), AnimationChannel, Animation, AnimationSampler (skips OPACITY and HORIZONTAL_FIELD_OF_VIEW until Task 5.3); tests in AnimationTargetTest, AnimationChannelTest, AnimationTest (100% line and branch coverage; AnimationSampler 100% line, 96.8% branch), no new quality issues.
  - [x] Task 2.1. Create `src/main/java/com/irurueta/geometry/io/AnimationTarget.java`, an immutable public final class with `equals` and
    `hashCode`:

    ```java
    public static AnimationTarget of(AnimationChannel.Property property, int index)                      // the whole property
    public static AnimationTarget ofOperation(int node, int operation, int firstComponent, int componentCount)
    public static AnimationTarget ofColor(AnimationChannel.Property property, int material, int firstComponent, int componentCount)
    public AnimationChannel.Property getProperty()
    public int getIndex()
    public int getOperation()        // position in NodeTransform.getOperations(), or NO_OPERATION (-1)
    public int getFirstComponent()
    public int getComponentCount()   // 0 for morph weights, whose number depends on the channel
    public AnimationTarget withIndex(int index)
    ```

    Ranges that do not fit in the property are an `IllegalArgumentException`. An operation has at most 16 values.
  - [x] Task 2.2. In `AnimationChannel.java` add to `Property`, after the existing values: `OPERATION` (`NODE`, number of values given by the
    channel), `OPACITY` (`MATERIAL`, 1) and `HORIZONTAL_FIELD_OF_VIEW` (`CAMERA`, 1, radians).
  - [x] Task 2.3. Add overloads of the five factories whose first parameter is an `AnimationTarget`, to which the existing ones delegate, with
    the same results and messages (`OPERATION` needs the new ones). Add `getTarget()` and `public AnimationChannel withTarget(AnimationTarget
    target)`, which shares the keyframes and the track, and requires the same number of values and that both or none are `ROTATION`;
    `VISIBILITY` is only compatible with itself. Keep overloads contiguous.
  - [x] Task 2.4. In `Animation.java`, two channels are repeated if they have the same property, index and operation and their ranges of values
    overlap. Add the constructor `Animation(String name, List<AnimationChannel> channels, double duration)`, whose duration must be finite
    and not negative. Channels can go beyond it or start before 0. Checking many channels must not take quadratic time.
  - [x] Task 2.5. Adapt only the existing tests that go through all the values of `Property` (`AnimationChannelTest`, `AnimationSamplerTest`,
    `SceneTest`): exclude `OPERATION` where `MORPH_WEIGHTS` is excluded and give their `switch` expressions the new values.
  - [x] Task 2.6. Create `AnimationTargetTest` and add tests to `AnimationChannelTest` and `AnimationTest`: partial colours and operations with
    each interpolation, wrong ranges, `withTarget` (same values, wrong number of values, rotations), overlapping and disjoint ranges, the
    explicit duration.
- [x] **Task 3. Let a perspective camera be defined by its horizontal field of view** _(java)_ — tests in SceneCameraTest (100% line and branch coverage), no new quality issues.
  - [x] Task 3.1. In `SceneCamera.java` add `perspectiveHorizontal(name, horizontalFieldOfView, aspectRatio, near, far)`, the overload without aspect
    ratio, `isHorizontal()` and `getHorizontalFieldOfView()` (`NaN` if it is not defined by it). `getVerticalFieldOfView()` of such a
    camera is `2 * atan(tan(h / 2) / aspectRatio)`, or `NaN` without aspect ratio.
  - [x] Task 3.2. Add tests to `SceneCameraTest`: getters with and without aspect ratio, and each invalid argument.

### Group 2 — Scene and pose

Parallelizable: yes — it is a single task

- [x] **Task 4. Opacity, partial colours, horizontal cameras and operation targets in `Scene` and `ScenePose`** _(java)_ — tests in SceneTest and ScenePoseTest (Scene, ScenePose and ScenePoseColors 100% line and branch coverage; ScenePoseCameras 100% line, 97.8% branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 4.1. In `Scene.java`, the rest colours get the opacity as a sixth one (17 values and 6 flags for each material): `1 - transparency /
    100` if the material has a transparency, and otherwise 1 and not available. `ScenePoseColors` supports `OPACITY` in `set`, `get`,
    `reset` and `blend`. Setting it does not change `BASE_COLOR`, nor the opposite.
    Deviation: the rest colours keep their 16 values and 5 flags, so that existing tests stay unchanged; the rest opacity and its
    availability are stored apart (`Scene.copyRestOpacities`).
  - [x] Task 4.2. Add to `ScenePoseColors` and `ScenePose` a package-private method that sets some values of a colour and keeps the others.
  - [x] Task 4.3. `Scene.hasProperty` tells horizontal cameras from vertical ones: each one has only its field of view. In `ScenePoseCameras` both
    use the same slot. With the aspect ratio of a viewport, a horizontal camera that has its own aspect ratio keeps its vertical field
    of view, and one without it keeps the horizontal one. An invalid value gives no projection, without exceptions.
  - [x] Task 4.4. `Scene.checkTarget` also checks a target of `OPERATION`: the rest transform of the node has the type `OPERATIONS`, the operation
    exists and the range fits in its values. `Scene.Builder.addAnimation` and `AnimationSampler` pass what it needs.
  - [x] Task 4.5. Update the Javadoc (memory of a pose for each material). Add tests to `SceneTest` and `ScenePoseTest`: opacity at rest, set, reset
    and blended; partial colours; projections of horizontal cameras by hand with both aspect ratios; wrong operation targets; no allocation.

### Group 3 — Sampler

Parallelizable: yes — it is a single task

- [x] **Task 5. Sample operations in `AnimationSampler`** _(java)_ — AnimationSampler, AnimationSamplerTest; tests in AnimationSamplerTest (AnimationSampler 100% line, 97.5% branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 5.1. For each node with channels of `OPERATION`, keep in `values` the rest values of all its operations. `sample` evaluates the channels
    into them, computes the matrix of each operation with Task 1.2, multiplies them in order with `Transform4x4.multiply` and calls
    `pose.setLocalMatrix`. Operations without a channel are multiplied from a matrix computed once in the constructor.
  - [x] Task 5.2. A node with channels of `OPERATION` and of translation, rotation or scale in the same animation is an
    `IllegalArgumentException`. Values that are not finite because an interpolation overflows are replaced as those of colours.
  - [x] Task 5.3. Colour channels use the partial set of Task 4.2, and `OPACITY` and `HORIZONTAL_FIELD_OF_VIEW` are applied. Update the class Javadoc.
  - [x] Task 5.4. Add tests to `AnimationSamplerTest`: each type of operation, a single member, a matrix element, a whole matrix and each
    interpolation at, between and outside keyframes, against matrices computed by hand; a rotation of 0 to 360 degrees is at 180 in the
    middle; several channels of one operation; a null axis; blending of two such poses; no allocation; both errors.

### Group 4 — COLLADA document, curves and staging

Parallelizable: yes — the three tasks edit different files and none uses the result of another

- [x] **Task 6. Keep operations, SIDs and cameras in the COLLADA model** _(java)_ — tests in COLLADAXmlTest and COLLADASceneReaderTest (line/branch: COLLADAXml 100%/90.7%, COLLADASceneReader 98.8%/90.6%, COLLADAModel 100%/100%). Full suite 11798 tests pass (2 skipped), no Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 6.1. Move the XML helpers of `COLLADASceneReader` (`nextChild`, `skip`, `isText`, `readText`, `appendText`, `readString`, `readNumbers`,
    `intAttribute`, `reference`, `parseDouble`, `NumbersSink`) to a new package-private `internal/collada/COLLADAXml.java`, without changing
    their behaviour, so that Task 9 can use them.
  - [x] Task 6.2. `readNode` also keeps the list of `TransformOperation` of the node, named after their SID, and the ids of its `instance_camera`.
    The matrix used by the static reading is composed as today, so that its results have the same bits. A `rotate` with a null axis is kept
    as a rotation of 0 around X and marked, because `TransformOperation` rejects it.
    Deviation: operations and camera instances are only kept when animated reading is enabled; a skew or a look-at with values that are
    not finite is kept as a matrix operation.
  - [x] Task 6.3. Correct `lookAt` as decided in the Task summary, in the matrix of the static reading and in the operation.
  - [x] Task 6.4. Adapt only the first `lookat` case of `transforms()` in `COLLADASceneReaderTest`: the triangle is now at `+EYE_DISTANCE`. Add a
    case with an eye out of the Z axis.
  - [x] Task 6.5. In `COLLADAModel` add `Camera` (type and an optional value and SID for each of `xfov`, `yfov`, `xmag`, `ymag`, `aspect_ratio`,
    `znear` and `zfar`) and the SIDs of `color` and `float` in `Property`, keeping its current constructor. `library_cameras`
    (`optics/technique_common`, the same in 1.4 and 1.5) is read only when animated reading is enabled, with a new constructor
    `COLLADASceneReader(long maxBufferedInts, boolean animationEnabled)`.
  - [x] Task 6.6. Add tests: `COLLADAXmlTest`, and in `COLLADASceneReaderTest` operations and SIDs in order, both types of camera, wrong cameras that
    do not make a static reading fail, and the same results for the existing samples.
- [x] **Task 7. Convert samplers into channels** _(java)_ — tests in COLLADACurveBuilderTest (line/branch 100%/98.6%). Full suite 11798 tests pass (2 skipped), no Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 7.1. Create `internal/collada/COLLADACurveBuilder.java`, package-private, which receives the times, the outputs (values for each
    keyframe), the interpolation of each keyframe and the tangents with their number of values, and gives an immutable curve that is
    independent of its target: `AnimationChannel toChannel(AnimationTarget target)`.
  - [x] Task 7.2. Rules, as in the Task summary: segment `i` uses the interpolation, output and `OUT_TANGENT` of keyframe `i` and the `IN_TANGENT` of
    `i + 1`; the interpolation of the last keyframe is ignored. The first control point of a Bezier segment is `OUT_TANGENT[i]` and the
    second `IN_TANGENT[i + 1]`, both absolute. Hermite tangents are derivatives over the segment: only values give `HERMITE`, and with
    times they become a Bezier with `C0 = P0 + T0 / 3` and `C1 = P1 - T1 / 3`.
  - [x] Task 7.3. The curve can be transformed before creating the channel: a factor for each value (degrees to radians, also in the tangents), an
    affine map, a reordering of values (matrices by rows) and the range of time of a clip.
  - [x] Task 7.4. `GeometryDataException` with the id of the animation for: an unknown interpolation (its name and the supported ones are in the
    message), times that are not finite or do not increase, wrong numbers of values, and `BEZIER` or `HERMITE` without tangents.
  - [x] Task 7.5. Create `COLLADACurveBuilderTest`: each interpolation, the three layouts of tangents, each mixture of interpolations against the curve
    of each segment evaluated on its own, a step next to another segment just before and at its end, one keyframe, transformations, ranges
    of a clip between keyframes, before the first one and after the last one, and each error.
- [x] **Task 8. Let staged instances refer to a node** _(java)_ — tests in AbstractStagedReaderTest and StagedSceneTest (StagedScene and AbstractStagedReader 100% line and branch). Full suite 11798 tests pass (2 skipped), no Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 8.1. In `StagedScene` add an overload of `add` and a component of `Instance` with the index of the node (-1 if there is none), keeping the
    current ones, and an optional `Scene` with its getter and setter.
  - [x] Task 8.2. In `AbstractStagedReader.nextChunkOf`, an instance with a node applies its transform to the data (the bind shape, or null) and then
    sets the node and its global rest matrix as the transform of the chunk, null for the identity. Without a node nothing changes.
  - [x] Task 8.3. Create or extend the tests of both classes: an instance with and without node, with a bind shape, and divided into several chunks.

### Group 5 — COLLADA animations and hierarchy

Parallelizable: yes — the tasks edit different files; the calls from `COLLADASceneReader` to both are added in Task 12

- [x] **Task 9. Parse animations and clips** _(java)_ — tests in COLLADAAnimationParserTest (COLLADAAnimationParser line/branch 99.6%/96.9%). Full suite 11973 tests pass (2 skipped), no Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 9.1. Create `internal/collada/COLLADAAnimationParser.java`, package-private, which reads `library_animations` and
    `library_animation_clips` with `COLLADAXml` into records: sources, samplers, channels, the tree of animations (with a limit of depth)
    and clips (`name` or `id`, `start`, `end` and the ids of `instance_animation`).
  - [x] Task 9.2. Numbers go to `double` arrays that grow with what is read, never with the declared `count`. The names of `INTERPOLATION` are read
    as a stream, not as one text. Accessors use `count`, `offset`, `stride` and the number of `param`, and are checked against the array.
    Sources can be referred to from any animation of the library.
  - [x] Task 9.3. Create `COLLADAAnimationParserTest`: nested animations, shared sources, offset and stride, clips with and without times, a large
    false `count`, missing references, wrong accessors, nesting that is too deep.
- [x] **Task 10. Build the hierarchy and resolve targets** _(java)_ — tests in COLLADAHierarchyTest and COLLADATargetResolverTest (line/branch: COLLADAHierarchy 99.4%/98.1%, COLLADATargetResolver 98.9%/98.9%). Full suite 11973 tests pass (2 skipped), no Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 10.1. Create `internal/collada/COLLADAHierarchy.java`, package-private, which builds a `Scene.Builder` from the visual scene: one node for
    each visited node, with `NodeTransform.ofOperations`, named after its `name` or its `id`. `instance_node` adds a copy of the subtree as a
    child, with the same limits and errors as `visit`. It keeps, for each id, the indices of its copies. Without a `scene` there is an
    identity root node for each geometry. Nodes are always visible (R23).
  - [x] Task 10.2. Cameras are added once each. A node with several cameras gets an identity child for each one after the first. An absent `zfar` of
    a perspective camera is infinite; any other wrong or missing value is a `GeometryDataException` with the id of the camera.
  - [x] Task 10.3. Materials are those of `COLLADAMaterialBuilder` that the chunks use, in order, with the ids of the materials of each effect.
  - [x] Task 10.4. Create `internal/collada/COLLADATargetResolver.java`, package-private, which splits `id/sid/sid`, `.MEMBER`, `(i)` and `(i)(j)`, and
    finds the last SID in the element of the id, whatever the SIDs in between. Members: `X`, `Y`, `Z`, `ANGLE`, `R`, `G`, `B`, `A`. It gives the
    element and its range of values, or nothing for what is skipped.
  - [x] Task 10.5. Create tests for both classes: copies of a subtree, cycles and limits, cameras, no `scene`, every form of target, SIDs that are
    repeated in different nodes, `newparam` used by several properties, and every reason to skip a target.

### Group 6 — Animations of the scene

Parallelizable: yes — it is a single task

- [x] **Task 11. Build the animations** _(java)_ — tests in COLLADAAnimationBuilderTest (COLLADAAnimationBuilder 100% line, 99.4% branch coverage). Full suite 12038 tests pass (2 skipped), no Checkstyle/PMD/CPD/SpotBugs issues, Javadoc without errors.
  Notes: the total size of the keyframes of the channels that are not shared is also limited, so that clips cannot multiply them without
  limit (C5); a whole `rotate` without axis is animated, because its keyframes give an axis, and only a lone `ANGLE` is ignored;
  `aspect_ratio` of a perspective camera with `xfov` and `yfov` is also rejected. `Curve.clip` now uses binary searches, and
  `COLLADAMaterialBuilder` shares `colorOf`, `floatOf` and `luminance` with the builder.
  - [x] Task 11.1. Create `internal/collada/COLLADAAnimationBuilder.java`, package-private, which turns each channel of the document into channels of
    the scene: one for each copy of a node, material of an effect or camera, sharing keyframes. At most `MAX_CHANNELS` (1 000 000) in a
    document; more is a `GeometryDataException`.
  - [x] Task 11.2. Nodes: angles of `rotate` and `skew` go from degrees to radians, whole matrices from rows to columns, and `(i)(j)` to the element of
    row `j` and column `i`. The angle of a `rotate` marked in Task 6.2 is ignored, because it has no axis.
  - [x] Task 11.3. Materials: `ambient`, `diffuse`, `specular` and `emission`, whole or by member (the alpha is ignored), given directly or by a
    `newparam`. `OPACITY` follows from `transparency` or `transparent` as in `COLLADAMaterialBuilder.transparencyOf`, with the other one
    constant. Animating both, or several members of `transparent` with `RGB_ZERO`, in one animation is a `GeometryDataException`.
  - [x] Task 11.4. Cameras: fields of view in radians, `znear`, `zfar`, `aspect_ratio`, `xmag` and `ymag`; a magnitude from which the other one is
    derived animates both. A field of view of a camera with `xfov` and `yfov`, and the `aspect_ratio` of an orthographic camera, are a
    `GeometryDataException`, because they cannot be represented.
  - [x] Task 11.5. Clips and animations without a clip, as in the Task summary. `end` lower than `start` is an error. Repeated targets in one animation
    are a `GeometryDataException` that names the target.
  - [x] Task 11.6. Create `COLLADAAnimationBuilderTest`: each target, copies of a node that share keyframes, two materials of an effect, both modes of
    `opaque`, each camera parameter, clips (two, overlapping, without times, of a parent animation, with animations left out), no clips, no
    supported channel (no animation), each error and the limit of channels.

### Group 7 — Reader

Parallelizable: yes — it is a single task

- [x] **Task 12. Make `COLLADAReader` an `AnimatableReader`** _(java)_ — COLLADAReader, COLLADASceneReader, AnimatableReader; tests in COLLADAReaderTest and authored-* files (COLLADAReader 100% line and branch coverage, COLLADASceneReader 99.4% line, 91.8% branch). Full suite 12073 tests pass (2 skipped), coverage 99.10% line and 95.17% branch, no Checkstyle/PMD/CPD/SpotBugs issues, Javadoc without errors.
  Deviations: the settings methods of `COLLADAReader` are wrapped in `// CPD-OFF` / `// CPD-ON`, because they repeat those of `GLTFReader`, which has another superclass; `addGeometry` takes the flattening state and a node index.
  - [x] Task 12.1. `COLLADASceneReader` calls the parser, the hierarchy and the animation builder when animated reading is enabled, and stages the
    instances with their node. When it is not enabled, animations, clips and cameras are skipped without being parsed.
  - [x] Task 12.2. `COLLADAReader` implements `AnimatableReader` with the behaviour of `GLTFReader`: `getScene()` is null until `read()` returns and
    after a failure, and is kept after closing; setters throw `LockedException` while reading. Update the Javadoc of `COLLADAReader`,
    `COLLADASceneReader` and `AnimatableReader`: what is read, skipped and rejected.
  - [x] Task 12.3. Add tests to `COLLADAReaderTest`, with files in `src/test/resources/collada/` whose names start with `authored-`:
    - AC1: for the existing samples and an animated file with nested, instanced, `lookat`, mirrored and controller nodes, the static chunks are
      those of the same file without its animations, and the animated chunks with the rest pose give the same positions within 1e-5 of the size;
    - AC2: each kind of target with each interpolation, at, between and outside keyframes, against matrices computed by hand;
    - AC3: two clips with their durations and values at both ends; no clips;
    - AC4: each colour and the opacity; the `Material` of the chunks is the same before and after;
    - AC5: `authored-animated-scene.dae` (centimetres, `Z_UP`) and `authored-animated-scene.gltf` (metres, Y up) of the same scene give the same
      positions at several times, after applying the unit and the up axis in the test;
    - AC6: `BSPLINE` and `CARDINAL` fail with their name in the message, `getScene()` is null and the reader is unlocked;
    - cameras of both types under an animated `lookat`; a file of version 1.5; a reading with animation, then one without it.
  - [x] Task 12.4. Measure as `CLAUDE.md` asks: static reading of a large generated file, against `develop`, with `-Xmx200m`; and an animated file with
    many keyframes and instances. Record times and memory for Task 14.

    Measured with JDK 21 and `-Xmx200m` (develop / this branch, two runs each):

    | File | `read()` s | Total s | Peak heap MB | Max RSS MB |
    |---|---|---|---|---|
    | 2.5 GB, 31 360 000 vertices, 62 697 602 triangles, static | 9.72, 9.33 / 9.20, 9.32 | 12.06, 11.71 / 11.51, 11.70 | 209 / 209 | 260, 261 / 261, 262 |
    | The same with faces in random order, static | 9.82, 9.59 / 9.54, 9.72 | 106.6, 110.4 / 109.6, 114.4 | 146 / 146 | 222, 222 / 222, 222 |

    Animated file of 72 MB: a node with 1 000 000 translation keyframes instanced 20 000 times and 1000 nodes with 1000 rotation
    keyframes each (41 000 nodes, 21 000 channels). Static reading with `-Xmx200m`: 0.9 s, peak heap 135 MB (the same as develop).
    Animated reading: `read()` 0.6 s, 1.4 s in total, 117 MB of heap held by the scene, 1.4 ms to sample a frame and get the global
    matrices. It needs more than 200 MB while reading (`OutOfMemoryError` at `-Xmx200m`, read with `-Xmx256m`), because the parsed
    sources, the curves and the copies of the tracks of `irurueta-geometry` coexist.

### Group 8 — Verification and documentation

Parallelizable: no — the documentation includes the figures obtained by Task 13

- [x] **Task 13. Verify the whole library** _(java)_ — `mvn clean install` passes: 12073 tests, 0 failures, 2 skipped (`TextureOutputTest`, case-insensitive file system and 3DS), coverage 98.84% line and 95.17% branch. Checkstyle (main and test), PMD, CPD and SpotBugs 0; Javadoc of main and test without errors; empty `pom.xml` diff; `javap -protected` only adds (`COLLADAReader` also implements `AnimatableReader`); removed test lines are only those of Tasks 2.5 and 6.4.
  - [x] Task 13.1. With JDK 21, run `mvn clean install -P '!extras'` and the static analysis of `CLAUDE.md`: Checkstyle (main and test), PMD, CPD and
    SpotBugs stay at 0.
  - [x] Task 13.2. `git diff develop -- pom.xml` is empty. `git diff develop -- src/test` only adds lines, except those of Tasks 2.5 and 6.4.
  - [x] Task 13.3. Compare `javap -protected` of the public types of `com.irurueta.geometry.io` with `develop`: only additions.
  - [x] Task 13.4. Generate the Javadoc of main and test sources without errors, with the command of `CLAUDE.md`.
- [x] **Task 14. Update the documentation** — `format-collada.adoc`, `animations.adoc`, `whats-new.adoc`, `index.adoc`, `conversion.adoc`, `README.md` and `CHANGELOG.md`. Antora build passes with no broken anchors in the touched pages; all 8 Mermaid diagrams pass.
  - [x] Task 14.1. Run `/iru-update-docs`. In `docs/modules/ROOT/pages/format-collada.adoc`: how to enable animated reading, a table of targets and
    interpolations that are read, skipped and rejected, clips, cameras, opacity, limits, what waits for #97, and the corrected `lookat`. In
    `animations.adoc`: `AnimationTarget`, animated operations, `OPACITY`, horizontal cameras, memory, the class diagram, the text that says
    that only glTF is read, and the related classes. In `whats-new.adoc`: the new features and the `lookat` fix, which changes results.
  - [x] Task 14.2. Update `README.md`, `CHANGELOG.md` and the affected text of `index.adoc` and `conversion.adoc`. In `CLAUDE.md` update the number of
    tests, the coverage and the table of irurueta dependencies.
    Note: `CLAUDE.md` was not edited, on purpose; the proposed changes to it are in the report, for the user to decide.
  - [x] Task 14.3. Build the site (`cd docs && npm run build`) and validate the Mermaid diagrams as `CLAUDE.md` describes. Restore
    `node_modules/.package-lock.json`.
