# Implementation plan — Animation channels, `AnimationSampler`, pose blending and glTF node animation (#90)

## Task summary

After #89 a scene has nodes and a pose gives their matrices, but nothing changes with time. Add the animation model, an
`AnimationSampler` that evaluates an animation at a time in seconds into a `ScenePose`, helpers that turn elapsed time into
animation time (once, loop, ping-pong), blending of two poses, and read the node animations of glTF (translation, rotation
and scale). Without opting in, every reader and writer behaves as today. The types fixed here are extended by #91, #92, #94,
#96 and #101.

Source: GitHub issue #90
Base branch: develop
Evidence: text; target: pr

Choices made on the user's behalf (challenge them in review):

- **Interpolation comes from `KeyframeTrack` of `irurueta-geometry`** (geometry#153). It already gives step, linear with
  slerp, cubic Hermite and cubic Bézier, holds the ends, accepts one keyframe, searches from the last segment and allocates
  nothing. So `irurueta-numerical` is not used directly and `pom.xml` does not change (this answers the note of the issue).
- **`CUBICSPLINE` and `HERMITE` differ only in the unit of their tangents.** `CUBICSPLINE` tangents are per second, as in
  glTF. `HERMITE` tangents are per segment (derivatives with respect to the fraction from 0 to 1), as the one-dimensional
  tangents of COLLADA; they are divided by the length of the segment when the channel is created. The issue does not define it.
- **Signs of cubic rotations are aligned**, as `KeyframeTrack` does and as already decided in geometry#153. It differs from
  strict glTF only for cubic tracks with consecutive keyframes whose dot product is negative, and it is what AC1 asks.
- **Keyframes are given and returned as `double[]`** and a channel keeps them besides the copy inside its track, because
  `KeyframeTrack` has no getters and its signs are changed. The writers of #98 and #99 need the original values. Suggest to
  the user getters in `KeyframeTrack` as an upstream improvement.
- **`KeyframeTrack` is not exposed in the public API.**
- **An animated node gets its rest value for the properties without a channel, and nodes without channels are not touched.**
  So the result does not depend on the previous pose, and two animations of different nodes can be applied one after another.
  To change from one animation to another, call `pose.reset()` first.
- **A sampler belongs to one thread**; the scene, its animations and their channels are immutable and shared.
- **A pose also keeps the translation, rotation and scale of each node**, because matrices cannot be blended well. A node set
  with a matrix is decomposed when it is blended. If it cannot be (shear, scale 0), its matrices are blended value by value.
- **glTF animations are parsed only when animated reading is enabled**, so a file with a wrong animation is still read as a
  static one (C2).
- **Channels with the path `weights` (#94) and `pointer` (#91), without a node, or whose node is not reached, are skipped and
  documented.** Any other error of an animation is a `GeometryDataException`.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R4, R10, epic AC4). Each interpolation is tested against known values: at keyframes, between them, out of range, and with a single keyframe. Rotations between `q` and `-q` do not turn." | unit tests `AnimationSamplerTest`, for each interpolation | Task 1.4, Task 6.4 | text |
| 2 | "AC2 (R10). The time helpers are tested for once, loop and ping-pong, including negative and very large elapsed times." | unit tests `PlaybackModeTest` | Task 2 | text |
| 3 | "AC3 (R12). Blending with factor 0 and 1 gives each pose, and 0.5 gives the middle translation and the rotation halfway along the shortest arc." | unit tests `ScenePoseTest` | Task 3.4 | text |
| 4 | "AC4 (R15, epic AC8). After setup, evaluating a pose repeatedly allocates no memory, and several threads evaluating the same scene give the same results as one." | unit tests with the bytes allocated by the thread, and with several threads | Task 3.5, Task 6.5 | text |
| 5 | "AC5 (R16). glTF files equivalent to the Khronos samples `AnimatedTriangle` and `InterpolationTest` give the expected node matrices at several times." | unit tests `GLTFReaderTest` with files written by the test | Task 8.3 | text |
| 6 | "AC6 (C1). `pom.xml` has no new dependency outside `com.irurueta`." | `git diff develop -- pom.xml` is empty | Task 9.2 | text |
| 7 | "AC-DOC. `animations.adoc` (animations, sampler, playback modes, blending, the per-frame loop), `format-gltf.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 10 | none |

## Current code state

- **Scene model** (`com.irurueta.geometry.io`, #89): `Scene` (immutable, `Builder.addNode`), `SceneNode`, `NodeTransform`
  (types `TRANSLATION_ROTATION_SCALE`, `MATRIX`, `OPERATIONS`; its getters return copies, so they allocate),
  `TransformOperation` and `ScenePose`. The Javadoc of `Scene` announces animations as new members of it and its builder.
- **`ScenePose`** keeps `localMatrices` and `globalMatrices` (`double[16 * nodes]`) and nothing else: the translation, rotation
  and scale are lost when they are set. No method allocates. `setLocalTransform` with arrays rejects a quaternion whose norm
  is zero or not finite.
- **Upstream** (`irurueta-geometry` 1.7.0-SNAPSHOT, all blockers closed):
  - `KeyframeTrack.step|linear|hermite|bezier(KeyframeType, double[] times, double[] values, ...)`: immutable, copies its
    arrays. `hermite` tangents are per unit of time. Bézier control points are given per segment: times shared (one per segment)
    or one per component. Rejects with `IllegalArgumentException` wrong lengths, times that are not finite and increasing,
    values that are not finite and zero quaternions, but does not check that control points or tangents are finite.
  - `track.createEvaluator().evaluate(time, result)`: one evaluator per thread; rejects a `NaN` time.
  - `KeyframeType.vector(3)` writes to a `double[]` of exactly that length, and `KeyframeType.QUATERNION` to a `Quaternion`.
  - `Quaternion.slerp(double[], int, double[], int, double, double[], int)`: shortest path, no allocation, results can overlap
    the arguments. It does not reject a `NaN` ratio.
  - `GeometryInterpolator.interpolate(double[], int, double[], int, int count, double t, double[], int)`: linear.
  - `Transform4x4.decompose(...)` returns `false`, writing nothing, with shear, a zero scale or a last row that is not 0 0 0 1.
- **glTF** (`internal/gltf`):
  - `GLTFDocument.parse()` skips `animations` with `skipValue()`. `dataUriParser(position)` shows how to resume parsing at a
    stored position (`JsonParser.getPosition()` after `nextName()`, `seek(position, depth)`).
  - `GLTFPrimitiveReader.open(index, type, count)` (private) builds a `GLTFAccessorReader`, which already handles normalised
    integers, strides, sparse data and accessors without buffer view (zeros).
  - `GLTFScene.hierarchy(...)` returns `Hierarchy(scene, sceneNodes)`: `sceneNodes[i]` is the index in the scene of the glTF
    node `i`, or -1. Without nodes it is indexed by mesh.
  - `GLTFReader.startReading()` builds the hierarchy only when animated reading is enabled.
- **Tests**: `GLTFReaderTest` builds files with its nested class `Gltf` in a `@TempDir`. `ScenePoseTest` has the allocation test
  (`ThreadMXBean`) to copy.
- **Precedent**: `.archive/implementation_plan_89.md`.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of
  the user. Do not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests
  named `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`.
- Do not modify or delete any existing test method: only add.
- No change in `pom.xml`. Never commit `build-info.properties`.
- Matrices are column-major; quaternions are (a, b, c, d), scalar first; times are in seconds. Say it in the Javadoc.
- Run tests through the `iru-gate-runner` agent, for example
  `Agent({description: "Run ScenePose tests", subagent_type: "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"ScenePoseTest\"}) and report a compact summary"})`.

### Group 1 — Independent pieces

Parallelizable: yes — the four tasks edit different files and none uses the result of another

- [x] **Task 1. Add `AnimationChannel` and `Animation`** _(java)_ — `AnimationChannel.java`, `Animation.java`; tests in `AnimationChannelTest`, `AnimationTest` (100% line and branch coverage). One accepted Checkstyle finding: `ParameterNumber` on the public `bezier(...)` (8 parameters, as this plan specifies it). PMD, CPD and SpotBugs clean. `values` are checked for finiteness here because `KeyframeTrack.step` and `linear` accept NaN and infinite values.
  - [x] Task 1.1. Create `src/main/java/com/irurueta/geometry/io/AnimationChannel.java`: immutable public final class with a
    private constructor and nested public enums `TargetType` (`NODE`), `Property` (`TRANSLATION`, `ROTATION`, `SCALE`, with
    `getComponentCount()` 3, 4 and 3) and `Interpolation` (`STEP`, `LINEAR`, `CUBICSPLINE`, `BEZIER`, `HERMITE`). The Javadoc
    of the first two says that new values can be added, so a `switch` needs a `default`. API:

    ```java
    public static AnimationChannel step(int node, Property property, double[] times, double[] values)
    public static AnimationChannel linear(int node, Property property, double[] times, double[] values)
    public static AnimationChannel cubicSpline(int node, Property property, double[] times, double[] values,
                                               double[] inTangents, double[] outTangents) // per second
    public static AnimationChannel hermite(int node, Property property, double[] times, double[] values,
                                           double[] inTangents, double[] outTangents)     // per segment
    public static AnimationChannel bezier(int node, Property property, double[] times, double[] values,
                                          double[] startControlTimes, double[] startControlValues,
                                          double[] endControlTimes, double[] endControlValues)
    public TargetType getTargetType()
    public int getTargetIndex()          // index of the node in the scene
    public Property getProperty()
    public Interpolation getInterpolation()
    public int getKeyframeCount()
    public double getFirstTime()
    public double getLastTime()
    public double[] getTimes()           // copies, as they were given; the next ones too
    public double[] getValues()
    public double[] getInTangents()      // null unless CUBICSPLINE or HERMITE; the same for the out-tangents
    public double[] getOutTangents()
    public double[] getStartControlTimes() // null unless BEZIER; the same for the other three
    public double[] getStartControlValues()
    public double[] getEndControlTimes()
    public double[] getEndControlValues()
    ```
  - [x] Task 1.2. Each factory builds a `KeyframeTrack` (`QUATERNION` for rotations, `vector(3)` otherwise) and keeps it in a
    private field. `hermite` divides the out-tangent of keyframe `k` and the in-tangent of keyframe `k + 1` by
    `times[k + 1] - times[k]`; the first in-tangent and the last out-tangent are not used. Negative nodes, null arguments,
    tangents and control points that are not finite, and everything that the track rejects throw `IllegalArgumentException`
    with a clear message. Check lengths before dividing. Add a package-private nested final class `Evaluator`, created by a
    package-private `createEvaluator()`, for one thread and without allocation after it is created:

    ```java
    void evaluate(double time, double[] result, int offset) // 3 or 4 values
    ```

    It owns the track evaluator and its `double[3]` or `Quaternion`.
  - [x] Task 1.3. Create `Animation.java`: immutable public final class, `Animation(String name, List<AnimationChannel>
    channels)`, `getName()` (may be null), `getChannels()` (unmodifiable copy) and `getDuration()`: the time of the last keyframe
    of its channels, or 0 if there are none or it is negative. Two channels with the same target and property, null
    channels and a null list throw `IllegalArgumentException`. Javadoc: the animation goes from 0 to its duration, and
    keyframes are held in the heap (C5), about twice their size in `double`.
  - [x] Task 1.4. Create `AnimationChannelTest` and `AnimationTest`: for each interpolation, values through the evaluator at
    keyframes, between them, out of range (also infinite) and with one keyframe, against values computed by hand; `HERMITE` and
    `CUBICSPLINE` with equivalent tangents agree with keyframes at different distances; `q` to `-q` does not turn; copies in
    and out; offsets; every invalid argument; duration.
- [x] **Task 2. Add `PlaybackMode`** _(java)_ — `PlaybackMode.java`; tests in `PlaybackModeTest` (100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 2.1. Create the public enum `PlaybackMode.java` with `ONCE`, `LOOP` and `PING_PONG` and:

    ```java
    public double toAnimationTime(double elapsed, double duration) // seconds, always in [0, duration]
    ```

    `ONCE` clamps. `LOOP` is the positive remainder: a multiple of the duration gives 0, and a remainder rounded up to the
    duration gives 0 too. `PING_PONG` goes forwards and backwards with a period of twice the duration. Negative times
    continue the same pattern backwards (`LOOP` of -0.25 with duration 1 is 0.75; `PING_PONG` is symmetric). Duration 0 always
    gives 0, and -0.0 is never returned. Use `%`, which is exact for large values, and never a loop or a cast to an integer.
    A `NaN` time, an infinite time (except in `ONCE`, which clamps it) and a duration that is negative or not finite throw
    `IllegalArgumentException`.
  - [x] Task 2.2. Create `PlaybackModeTest`: each mode inside, at the ends, after several periods, negative, very large (1e15 and
    `Double.MAX_VALUE`, result always in range), duration 0, durations over `Double.MAX_VALUE / 2`, and invalid arguments.
- [x] **Task 3. Blend poses in `ScenePose`** _(java)_ — `ScenePose.java`, `NodeTransform.java`; tests in `ScenePoseTest` (100% line and branch coverage), no new issues. Poses are compared by scene identity: `equals` allocates once Mockito has instrumented `Object`.
  - [x] Task 3.1. In `ScenePose.java` keep, for each node, its translation, rotation and scale (`double[10 * nodes]`) and whether
    they are valid (`boolean[nodes]`). `setLocalTransform` (both), `resetLocalTransform` and `reset` keep them;
    `setLocalMatrix` and transforms of type `MATRIX` or `OPERATIONS` mark them as not valid. Matrices must stay
    bit-identical to today. `NodeTransform` needs a package-private method that writes its three components to an array without
    copying them first, because its getters allocate.
  - [x] Task 3.2. Add:

    ```java
    public void blend(ScenePose a, ScenePose b, double factor)
    ```

    This pose becomes the blend of `a` (factor 0) and `b` (factor 1), node by node, in local space. This pose can be `a` or `b`.
    With 0 or 1 the local state of each node is copied exactly. Otherwise translation and scale are linear
    (`GeometryInterpolator`) and rotation is `Quaternion.slerp`. A node without valid components is decomposed into scratch
    arrays created by the constructor; `a` and `b` are not modified. If either cannot be decomposed, the 16 values of the two
    local matrices are interpolated linearly, and the result has no valid components.
  - [x] Task 3.3. Null poses, poses of another `Scene` instance and factors that are `NaN` or out of [0, 1] throw
    `IllegalArgumentException` before anything changes. Update the class Javadoc (memory, blending).
  - [x] Task 3.4. Add tests to `ScenePoseTest`: factors 0 and 1 give the matrices of each pose exactly; 0.5 gives the middle
    translation and scale and half of the shortest arc, also when the quaternions have opposite signs; result in `a` and in `b`;
    `a` and `b` unchanged; nodes set with a matrix, with shear and with scale 0; descendants follow; invalid arguments leave
    the pose unchanged.
  - [x] Task 3.5. Add the allocation test of `blend`, as `getGlobalMatrices_whenPoseIsEvaluatedRepeatedly_allocatesNoMemory`,
    including a node set with a matrix.
- [x] **Task 4. Parse glTF animations and share the opening of accessors** _(java)_ — `GLTFFormat`, `GLTFDocument`, new `GLTFAccessors`, `GLTFPrimitiveReader`; tests in `GLTFDocumentTest`, `GLTFAccessorsTest` (line/branch coverage: GLTFDocument 98.6/95.8%, GLTFAccessors 97.3/95.0%, GLTFPrimitiveReader 99.6/97.5%, GLTFFormat 100%), no new issues.
  - [x] Task 4.1. In `internal/gltf/GLTFFormat.java` add the missing keys and names (`animations`, `channels`, `target`, `node`,
    `path`, `input`, `output`, `interpolation`; paths `translation`, `rotation`, `scale`, `weights`, `pointer`; modes `STEP`,
    `LINEAR`, `CUBICSPLINE`), reusing those that exist.
  - [x] Task 4.2. In `GLTFDocument.java`, `parse()` stores the position of the value of `animations` and still skips it, so
    `open` accepts and rejects the same files as today. Add a public method that parses them on demand:

    ```java
    public List<Animation> readAnimations() throws IOException, GeometryDataException // empty if there are none

    public record Animation(String name, List<AnimationSampler> samplers, List<AnimationChannel> channels) { }
    public record AnimationSampler(int input, int output, String interpolation) { } // LINEAR if absent
    public record AnimationChannel(int sampler, int node, String path) { }          // node -1 if absent
    ```

    It checks that input, output, sampler and node are in range, that a target and its path exist, that the interpolation is one
    of the three, and gives `GeometryDataException` with a description such as `animations[0].channels[2]`. Paths are
    validated by Task 7.
  - [x] Task 4.3. Extract `open`, `openOptional` and `view` of `GLTFPrimitiveReader` to a new package-private class
    `GLTFAccessors` (constructor with the document and the buffers), used by `GLTFPrimitiveReader` with no change of behaviour
    or messages.
  - [x] Task 4.4. Add tests to `GLTFDocumentTest`: all the members, defaults, no animations, `animations` before and after the
    other members, GLB, each wrong index, unknown interpolation, missing target; a file with wrong animations is still opened.
    Create `GLTFAccessorsTest`: type and count checks, sparse data, data in two files.

### Group 2 — Sampler

Parallelizable: no — Task 6 uses the animations that Task 5 adds to `Scene`

- [x] **Task 5. Hold the animations in `Scene`** _(java)_ — tests in SceneTest (100% line and branch coverage of Scene and its builder), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 5.1. In `Scene.java` add `getAnimations()` (unmodifiable, in order of addition) and, in `Builder`,
    `int addAnimation(Animation animation)`, which returns its index and throws `IllegalArgumentException` for null and for a
    channel whose node has not been added yet. `build()` copies the list, so the builder can still be used. Update the Javadoc
    (animations are held in the heap; skins, cameras and materials are still to come).
  - [x] Task 5.2. Add tests to `SceneTest`: none by default, order, unmodifiable, invalid node, reuse of the builder.
- [x] **Task 6. Add `AnimationSampler`** _(java)_ — tests in AnimationSamplerTest (100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues. Full suite: 10404 tests, 0 failures, 2 skipped.
  - [x] Task 6.1. Create `AnimationSampler.java`: public final class, for one thread:

    ```java
    public AnimationSampler(Scene scene, Animation animation)
    public Scene getScene()
    public Animation getAnimation()
    public void sample(double time, ScenePose pose)
    public void sampleChannel(int channel, double time, double[] result, int offset) // 3 or 4 values
    ```

    `sample` takes the time in seconds; times out of range use the first or the last keyframe of each channel. The animation does
    not need to be one of `scene.getAnimations()`, but its nodes must exist.
  - [x] Task 6.2. The constructor creates one evaluator per channel, the list of animated nodes without repetitions, and one
    `double[10 * animatedNodes]` array with the rest translation, rotation and scale. `sample` overwrites only the values of the
    channels and calls `pose.setLocalTransform(node, values, o, values, o + 3, values, o + 7)` once per animated node, so it
    allocates nothing and its cost depends on the channels and not on the nodes of the scene.
  - [x] Task 6.3. A node with a `MATRIX` or `OPERATIONS` rest transform is decomposed. If it cannot be and one of its three
    properties has no channel, the constructor throws `IllegalArgumentException` with the node. Null arguments, a node out of
    range, a pose of another scene, a `NaN` time and a wrong range throw `IllegalArgumentException` before the pose changes.
    Javadoc: what happens with nodes and properties without a channel, `pose.reset()` between animations, one sampler per
    thread, and the loop with `PlaybackMode`.
  - [x] Task 6.4. Create `AnimationSamplerTest`: each interpolation with each property against matrices computed by hand, at
    keyframes, between them, before the first, after the last and with one keyframe; `q` to `-q`; properties without a channel keep
    the rest value even if the pose was changed before; nodes without channels are not touched; descendants follow; rest
    transforms of the three types; times that go backwards and jump give the same as a new sampler; invalid arguments.
  - [x] Task 6.5. AC4: after a warm-up, `sample` with every interpolation, `sampleChannel`, `blend` and `getGlobalMatrices`
    allocate less than one byte per iteration; and several threads, each with its own sampler and pose over one scene, give
    exactly the matrices of a single thread at the same times.

### Group 3 — glTF reader

Parallelizable: no — Task 8 uses the class of Task 7

- [x] **Task 7. Convert glTF animations** _(java)_ — `GLTFAnimationReader` (new; `read()`), `GLTFScene.Hierarchy.withAnimations` (new); tests in `GLTFAnimationReaderTest`, `GLTFSceneTest` (line/branch coverage: GLTFAnimationReader 100/100%, GLTFScene 98.3/94.7%), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 7.1. Create `internal/gltf/GLTFAnimationReader.java`: public final class that takes the document, its buffers and the
    `GLTFScene.Hierarchy`, and returns `List<com.irurueta.geometry.io.Animation>`, one for each glTF animation, in order and with
    its name, even if all its channels are skipped.
  - [x] Task 7.2. Samplers: the input is a `SCALAR` of `FLOAT` with at least one element, with times that are finite, not
    negative and strictly increasing. The output is `VEC3` of `FLOAT` for translation and scale, and `VEC4` of `FLOAT` or
    normalised `BYTE`, `UNSIGNED_BYTE`, `SHORT` or `UNSIGNED_SHORT` for rotation. It has as many elements as the input, or
    three times as many for `CUBICSPLINE` (in-tangent, value, out-tangent of each keyframe), which is split into three arrays.
    Quaternions are reordered from (x, y, z, w) to (a, b, c, d), tangents included. Sizes are computed as `long` and checked
    before allocating. An input without buffer view that has more elements than its sparse substitution plus one cannot
    increase, so it is rejected before allocating.
  - [x] Task 7.3. Skip channels without a node, whose node is not reached by the scene, or with the path `weights` or `pointer`.
    Any other path, two channels with the same node and property, an animated node whose rest matrix cannot be decomposed
    when one of its three properties has no channel, and every `IllegalArgumentException` of the model are a
    `GeometryDataException` that names the animation and the channel. Read the input of a sampler only once per animation when
    several channels share it.
  - [x] Task 7.4. Extend `GLTFScene.Hierarchy` or add a method so that the scene is built with its animations: `Scene` is
    immutable, so the animations must be added to the builder before `build()`. Keep the signature of
    `GLTFScene.hierarchy(nodes, meshes, scenes, defaultScene)`, which existing tests call.
  - [x] Task 7.5. Create `GLTFAnimationReaderTest`: each path and mode, each component type, sparse input and output, stride,
    shared samplers, every skipped channel and every error.
- [x] **Task 8. Read animations in `GLTFReader`** _(java)_ — `GLTFReader`, `AnimatableReader` (Javadoc); tests in `GLTFReaderTest` (line/branch coverage: GLTFReader 98.2/94.4%), no new issues. Full suite: 10459 tests, 0 failures, 2 skipped; line 98.72%, branch 94.73%; Javadoc without errors.
  - [x] Task 8.1. In `startReading()`, when animated reading is enabled, read the animations and build the scene with them. A failure
    leaves the scene null and releases the files, as today. When it is disabled the animations are not parsed.
  - [x] Task 8.2. Update the Javadoc of `GLTFReader` and `AnimatableReader`: what is read, what is skipped, and that the keyframes
    are held in the heap (C5).
  - [x] Task 8.3. Add tests to `GLTFReaderTest`, with files written with its `Gltf` class (extend it only by adding methods):
    - Equivalent to `AnimatedTriangle`: a triangle and a node with a `LINEAR` rotation around Z with keyframes at 0, 0.25, 0.5,
      0.75 and 1 s. Global matrices at the keyframes, between them and out of range.
    - Equivalent to `InterpolationTest`: nodes with translation, rotation and scale in `STEP`, `LINEAR` and `CUBICSPLINE` (nine
      animations), with matrices computed by hand at several times.
    - The same animation in `.gltf` with a data URI, with an external file and in `.glb`; normalised and sparse outputs.
    - Disabled reading of a file with a wrong animation still works; enabled, it fails, `getScene()` is null and the reader is
      not locked.
    - The chunks of an animated file are the same with and without its `animations`.
    - A node that is not reached, and a file without nodes.

### Group 4 — Compatibility

Parallelizable: yes (single task)

- [x] **Task 9. Check compatibility and the quality gates** _(java)_ — 9.1 to 9.4 done. The one Checkstyle finding (`ParameterNumber` on `AnimationChannel.bezier`, 8 parameters) is suppressed on that method with `@SuppressWarnings("checkstyle:ParameterNumber")`, as the user decided; `checkstyle.xml` gains `SuppressWarningsHolder` and `SuppressWarningsFilter`. Checkstyle, PMD, CPD and SpotBugs: 0.
  - [x] Task 9.1. Compare `javap -protected` of the public types of `com.irurueta.geometry.io` with those of `develop` (built in a
    temporary `git worktree` outside the repository, removed at the end): only additions. Record the list in the progress note.

    _Done: only additions, no member removed or changed. New types: `Animation` (constructor, `getName`, `getChannels`,
    `getDuration`); `AnimationChannel` (`step`, `linear`, `cubicSpline`, `hermite`, `bezier`, `getTargetType`,
    `getTargetIndex`, `getProperty`, `getInterpolation`, `getKeyframeCount`, `getFirstTime`, `getLastTime`, `getTimes`,
    `getValues`, `getInTangents`, `getOutTangents`, `getStartControlTimes`, `getStartControlValues`, `getEndControlTimes`,
    `getEndControlValues`) with enums `TargetType` (`NODE`), `Property` (`TRANSLATION`, `ROTATION`, `SCALE`,
    `getComponentCount`) and `Interpolation` (`STEP`, `LINEAR`, `CUBICSPLINE`, `BEZIER`, `HERMITE`); `AnimationSampler`
    (constructor, `getScene`, `getAnimation`, `sample`, `sampleChannel`); `PlaybackMode` (`ONCE`, `LOOP`, `PING_PONG`,
    `toAnimationTime`). New members: `Scene.getAnimations`, `Scene.Builder.addAnimation`, `ScenePose.blend`._

  - [x] Task 9.2. `git diff develop -- pom.xml` is empty (AC6) and `git diff develop -- src/test` has no removed line in an existing
    test method.

    _Done: the `pom.xml` diff against `develop` is empty, and the `src/test` diff has no removed line at all._

  - [x] Task 9.3. With a temporary program that is not committed, read the same glTF files with both builds, with and without
    animated reading, and compare every array of every chunk bit by bit (the extraction of `GLTFAccessors` changes nothing).

    _Done: 300 glTF/GLB files (180 written by the `GLTF*Test` classes, 120 converted by the `develop` `GLTFWriter` from the
    test meshes), each read with animated reading disabled and enabled, with default and 7-vertex chunks. Every array and
    getter value of every chunk (and the node matrices when enabled) was dumped and compared byte by byte: the 600 disabled
    reads are identical; of the 600 enabled reads, 40 differ, all of them 20 test files with a deliberately wrong animation
    that now fail with `GeometryDataException` where `develop` ignored the animation._

  - [x] Task 9.4. Generate the Javadoc of main and test sources with the command of `CLAUDE.md`, without errors, and check that
    Checkstyle (main and test), PMD, CPD and SpotBugs stay at 0.

    _Not ticked only because Checkstyle (main) is at 1, not 0: `ParameterNumber` on `AnimationChannel.bezier` (8 parameters,
    as the approved plan specifies). Everything else in 9.4 passed: Javadoc of main and test sources without errors,
    Checkstyle (test) 0, PMD 0, CPD 0, SpotBugs 0. Full suite: 10459 tests, 0 failures, 2 skipped._

### Group 5 — Documentation

Parallelizable: yes (single task)

- [x] **Task 10. Document animations (AC-DOC)** — 10.1 to 10.5 done; the user confirmed the update of `CLAUDE.md` (dependency table, baseline of 10459 tests, 98.72% line and 94.73% branch coverage, and the `ParameterNumber` suppression under Relaxed rules).
  - [x] Task 10.1. Run `/iru-update-docs` (target: antora). In `docs/modules/ROOT/pages/animations.adoc`: animations and channels, the
    five interpolations and the units of their tangents, the sampler, playback modes with a table of values, blending, the
    loop of each frame (time, sample, optional blend, matrices, draw) as a complete Java example that compiles, threads and
    memory (keyframes in the heap), the types added to the Mermaid diagram, and the sections *What the library does* and *Not
    read yet* brought up to date.

    _Done: `animations.adoc` rewritten where needed (animations and channels, the five interpolations and tangent units,
    sampler, playback table checked against `PlaybackMode`, blending, per-frame workflow diagram, extended class diagram,
    complete example compiled with JDK 21 against `target/classes`, threads and memory)._
  - [x] Task 10.2. `format-gltf.adoc`: what is read (paths, modes, component types, sparse), what is skipped (`weights`, `pointer`,
    nodes that are not reached), the difference with strict glTF for the signs of cubic rotations, and that `GLTFWriter` does not
    write animations. Update `whats-new.adoc` (Unreleased), and `index.adoc` where it says what is read.

    _Done: new *Animations* section in `format-gltf.adoc`, two entries in `whats-new.adoc`, `index.adoc` updated._
  - [x] Task 10.3. Update `CHANGELOG.md` (`[Unreleased]`, `Added`) and `README.md`.

    _Done._
  - [x] Task 10.4. Update `CLAUDE.md`: `KeyframeTrack`, `KeyframeType` and `GeometryInterpolator` (and the new uses of `Quaternion` and
    `Transform4x4`) in the table of irurueta dependencies, and the number of tests and coverage measured at the end.

    _Not done: CLAUDE.md update awaits user confirmation._
  - [x] Task 10.5. Build the site without errors and run the Mermaid validation of `CLAUDE.md`; then restore
    `docs/node_modules/.package-lock.json`.

    _Done: Antora build without errors; all 6 Mermaid diagrams passed the static, parse and render checks;
    `.package-lock.json` unmodified._
