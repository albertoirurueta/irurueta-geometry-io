# Implementation plan — Cameras, material colours and node visibility in the scene and the pose, read from glTF (#91)

## Task summary

After #90 a scene has nodes and animations of their translation, rotation and scale. Add cameras, animatable material colours
and animatable node visibility to the scene, the pose and the sampler, and read them from glTF (`cameras`,
`KHR_node_visibility` and `KHR_animation_pointer`). Without opting in, every reader and writer behaves as today. The types
fixed here are reused by #96 (COLLADA), #98 (binary and JSON) and #101 (USDA).

Source: GitHub issue #91
Base branch: develop
Evidence: text; target: pr

Decided by the user:

- **`AnimationChannel.Property` is extended, and the few tests of #90 that assume it has three values are adapted** (Task 1.4).
  This is the only exception to "existing tests pass unmodified" of AC4. No assertion is weakened. The epic only protects the
  tests from before it, so its AC2 still holds.

Choices made on the user's behalf (challenge them in review):

- **The type of target follows from the property.** `Property.getTargetType()` gives `NODE`, `MATERIAL` or `CAMERA`, so the
  factories of `AnimationChannel` keep their signatures and their first parameter becomes the index of the target.
- **A camera is an element of the scene, and nodes refer to it by index**, because in glTF several nodes can share one. The
  view matrix is asked for a node, and the projection matrix for a camera.
- **The view matrix ignores the scale of the node**, as glTF says. Without a rigid part (shear, a scale of 0 or a reflection)
  there is none: `false` is returned and zeros are written, as `getNormalMatrix` does.
- **A projection that does not exist also gives `false` and zeros**: no aspect ratio is known, or animated values are not valid
  (for example far <= near). A frame never throws because of the contents of a file.
- **Colours are given as `float` in the colour space of `Material`**: base and emissive colours linear, and ambient, diffuse and
  specular ones sRGB divided by 255. They are not clamped (emissive colours can be over 1).
- **The scene keeps a snapshot of the rest colours**, because `Material` is mutable and scenes are shared by threads. No method
  of the pose or the sampler writes to a `Material`.
- **Visibility only accepts the values 0 and 1 and the `STEP` interpolation.** When blending, it is the one of the nearest pose
  (`a` below 0.5, `b` from 0.5). Hiding a node does not affect its camera, as `KHR_node_visibility` says.
- **Pointers that do not resolve to a supported property defined in the file are skipped**: other properties, indices out of
  range, a perspective property of an orthographic camera, an absent `zfar` or `aspectRatio`, a missing pointer. The glTF
  specification leaves them undefined. Wrong keyframes of a supported pointer are a `GeometryDataException`, as in #90.
- **A static reading ignores visibility and cameras and does not parse them**: hidden nodes still give their chunks, as today (C2).
- **`emissiveFactor` keyframes are multiplied by the (constant) `KHR_materials_emissive_strength`**, because the emissive colour
  of `Material` already is. A base colour pointer of a material with `KHR_materials_pbrSpecularGlossiness` is skipped, because
  that extension replaces it.
- **`GLTFWriter` does not write any of this**: it belongs to #99.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R6, R11). For a perspective and an orthographic camera under an animated node, the view and projection matrices match values computed by hand, including an infinite far plane." | unit tests `ScenePoseTest` and `GLTFReaderTest` | Task 5.5, Task 9.3 | text |
| 2 | "AC2 (R22, R23, epic AC12). For a glTF file with an animated material colour and an animated node visibility, the pose gives the expected values at, between and outside keyframes. The descendants of a hidden node are hidden, and the `Material` of the chunks does not change." | unit tests `GLTFReaderTest`, with files written by the test | Task 6.4, Task 9.3 | text |
| 3 | "AC3 (R19). A pointer to a property that is not supported is skipped and the rest of the file is read." | unit tests `GLTFAnimationReaderTest` and `GLTFReaderTest` | Task 8.4, Task 9.3 | text |
| 4 | "AC4. Existing tests pass unmodified, and evaluation still allocates no memory." (with the exception decided by the user in the Task summary) | whole test suite, `git diff develop -- src/test` reviewed, and tests of the bytes allocated by the thread | Task 1.4, Task 5.5, Task 6.4, Task 10 | text |
| 5 | "AC-DOC. `animations.adoc` (cameras, colours, visibility), `format-gltf.adoc` (supported and skipped pointers), `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 11 | none |

## Current code state

- **Model** (`com.irurueta.geometry.io`):
  - `AnimationChannel`: enums `TargetType` (`NODE`) and `Property` (`TRANSLATION`, `ROTATION`, `SCALE`), whose Javadoc says that
    values can be added. `getTargetType()` always returns `NODE`. The track of everything but a rotation is
    `KeyframeType.vector(3)`, and `Evaluator` copies 3 values: both are hard-coded.
  - `Scene` (immutable) and its `Builder` (`addNode`, `addAnimation`, whose check assumes that targets are nodes). `SceneNode` is
    created only by `Scene`.
  - `ScenePose`: `localMatrices`, `globalMatrices`, `components` and `validComponents`; a `changed` flag makes one pass over the
    nodes when a matrix is read. No method allocates.
  - `AnimationSampler`: a slot of 10 values for each animated node. **`ALL_PROPERTIES` is `Property.values().length` bits and
    `offsetOf` is an exhaustive `switch`, so both break when values are added.**
- **glTF** (`internal/gltf`):
  - `GLTFDocument.parse()` stores the position of `animations`, which `readAnimations()` parses on demand. `cameras`, and `camera`
    and `extensions` of the nodes, are skipped. `parseChannelTarget` skips `extensions`. `validate()` rejects any
    `extensionsRequired` that is not in `SUPPORTED_EXTENSIONS`.
  - `GLTFAnimationReader` skips channels without node and with the path `pointer`. **`checkRestTransforms` also uses
    `Property.values().length`.** `readValues` assumes 3 or 4 components.
  - `GLTFAccessorReader.readFloats` already converts normalised and not normalised integers.
  - `GLTFScene.Hierarchy.withAnimations` builds the scene again copying only name, parent and transform of the nodes.
  - `GLTFReader.startReading()` converts the materials once, in the order of the document, before the hierarchy. All chunks,
    also the pieces of `ChunkSplitter`, share those instances. `sceneNodes` is indexed by mesh when the file has no nodes.
- **Upstream** (`Transform4x4` of `irurueta-geometry`): `perspective` (also with an infinite far plane) and `orthographic`, which
  throw `IllegalArgumentException` for wrong values; `decompose` (returns `false` with shear or a scale of 0; a reflection gives a
  negative scale), `compose` and `invert`. Nothing has to be reimplemented and `pom.xml` does not change.
- **Tests that build records of `internal/gltf` directly**: `GLTFScene.Node` (7 arguments), `GLTFScene.Hierarchy` (2),
  `GLTFDocument.AnimationChannel` (3), `GLTFDocument.Animation` and `GLTFAnimationReader` (3). These constructors must stay.
- **Precedents**: `.archive/implementation_plan_90.md` and `.archive/implementation_plan_89.md`.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of
  the user. Do not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests
  named `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`.
- Do not modify or delete any existing test method or helper, except those listed in Task 1.4: only add.
- No change in `pom.xml`. Never commit `build-info.properties`.
- Matrices are column-major; quaternions are (a, b, c, d), scalar first; times are in seconds and angles in radians. Say it in
  the Javadoc.
- Methods called for each frame allocate nothing except to report an error: no boxing, streams, iterators or `values()` of enums.
- Run tests through the `iru-gate-runner` agent, for example
  `Agent({description: "Run ScenePose tests", subagent_type: "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"ScenePoseTest\"}) and report a compact summary"})`.

### Group 1 — Independent pieces

Parallelizable: yes — the three tasks edit different files and none uses the result of another

- [x] **Task 1. Extend `AnimationChannel` to materials, cameras and visibility** _(java)_ — implemented in AnimationChannel, AnimationSampler, GLTFAnimationReader; tests added/adapted in AnimationChannelTest, AnimationTest, AnimationSamplerTest. Coverage: AnimationChannel 100% line and branch, AnimationSampler 98.4%/97.4%, GLTFAnimationReader 100%; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; Javadoc build passes; full suite passes.
  - [x] Task 1.1. In `src/main/java/com/irurueta/geometry/io/AnimationChannel.java` add `MATERIAL` and `CAMERA` to `TargetType`, and
    to `Property`, after the existing values:

    | Target | Properties (number of values) |
    |---|---|
    | `NODE` | `VISIBILITY` (1) |
    | `MATERIAL` | `BASE_COLOR` (4: red, green, blue, opacity), `EMISSIVE_COLOR`, `AMBIENT_COLOR`, `DIFFUSE_COLOR`, `SPECULAR_COLOR` (3) |
    | `CAMERA` | `VERTICAL_FIELD_OF_VIEW`, `ASPECT_RATIO`, `HALF_WIDTH`, `HALF_HEIGHT`, `NEAR`, `FAR` (1) |

    Add `public TargetType Property.getTargetType()`. `AnimationChannel.getTargetType()` returns that of its property. Document
    the unit and colour space of each value.
  - [x] Task 1.2. Rename the parameter `node` of the factories to `target` and update their Javadoc and message. Use
    `property.getComponentCount()` instead of 3 in the track (`KeyframeType.vector(n)`) and in `Evaluator`; only `ROTATION` uses
    a quaternion. `VISIBILITY` throws `IllegalArgumentException` for an interpolation other than `STEP` and for values other
    than 0 and 1.
  - [x] Task 1.3. Remove the assumption of three properties so that the code still compiles and behaves the same: in
    `AnimationSampler.java`, `ALL_PROPERTIES` has the bits of the three transform properties and `offsetOf` a `default` that
    throws `IllegalArgumentException` (Task 6 completes it); in `internal/gltf/GLTFAnimationReader.java`, `checkRestTransforms`
    checks that those three are present. Update messages of `Animation` if they only talk about nodes.
  - [x] Task 1.4. Adapt only these existing tests, without weakening their assertions:
    - `AnimationSamplerTest`: `allProperties` and the `@EnumSource` of
      `constructor_whenNodeCannotBeDecomposedAndAPropertyIsMissing_...` select `TRANSLATION`, `ROTATION` and `SCALE`; the three
      `switch` expressions over `Property` (`channel`, `startControl`, `endControl`) get a `default` that throws.
    - `AnimationChannelTest`: `getComponentCount_whenPropertyIsAny_...` selects the same three.
  - [x] Task 1.5. Add tests to `AnimationChannelTest` and `AnimationTest`: number of values and target of every property; channels
    of 1, 3 and 4 values with each interpolation; `BASE_COLOR` is not normalised as a quaternion; wrong visibility values and
    interpolations; the same index with different types of target is not a repeated target.
- [x] **Task 2. Add `SceneCamera`** _(java)_ — SceneCamera.java and SceneCameraTest.java added. Coverage: 100% line and branch; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; Javadoc build passes; full suite passes.
  - [x] Task 2.1. Create `src/main/java/com/irurueta/geometry/io/SceneCamera.java`, an immutable public final class with a private
    constructor and a public enum `Type` (`PERSPECTIVE`, `ORTHOGRAPHIC`). It is not named `Camera` because `irurueta-geometry` has
    one. State in its Javadoc why `PinholeCamera` is not used (it has no clipping planes, orthographic projection nor OpenGL
    conventions), that it looks towards -Z with +Y up, and that it is not related to `GeometryFeature.CAMERAS`. API:

    ```java
    public static SceneCamera perspective(String name, double verticalFieldOfView, double aspectRatio, double near, double far)
    public static SceneCamera perspective(String name, double verticalFieldOfView, double near, double far) // no aspect ratio
    public static SceneCamera orthographic(String name, double halfWidth, double halfHeight, double near, double far)
    public String getName()                  // may be null
    public Type getType()
    public double getVerticalFieldOfView()   // radians; NaN if orthographic
    public boolean isAspectRatioAvailable()
    public double getAspectRatio()           // width / height; NaN if not available or orthographic
    public double getHalfWidth()             // NaN if perspective; the same for getHalfHeight()
    public double getHalfHeight()
    public double getNear()
    public double getFar()                   // POSITIVE_INFINITY for an infinite perspective projection
    ```

    The factories accept what `Transform4x4.perspective` and `orthographic` accept, and throw `IllegalArgumentException` with a
    clear message otherwise.
  - [x] Task 2.2. Create `SceneCameraTest`: getters of both types, infinite far plane, no aspect ratio, and every invalid argument
    (NaN, zero, negative, field of view of pi, far equal to near, infinite far plane of an orthographic camera).
- [x] **Task 3. Parse cameras, node attributes and pointers in `GLTFDocument`** _(java)_ — implemented in GLTFDocument and GLTFFormat, tests in GLTFDocumentTest. Coverage: GLTFDocument 98.7% line, 96.2% branch, GLTFFormat 100%; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; Javadoc build passes; full suite passes.
  - [x] Task 3.1. In `internal/gltf/GLTFFormat.java` add the missing names: `cameras`, `camera`, `perspective`, `orthographic`,
    `aspectRatio`, `yfov`, `znear`, `zfar`, `xmag`, `ymag`, `visible`, `KHR_node_visibility` and `KHR_animation_pointer`. Reuse those
    that exist.
  - [x] Task 3.2. In `GLTFDocument.java` add both extensions to `SUPPORTED_EXTENSIONS`, so files that require them are also read
    when animation is not enabled. Update the class Javadoc.
  - [x] Task 3.3. `parse()` stores the positions of `cameras` and `nodes` and otherwise reads them as today, so `open` accepts and
    rejects the same files (C2). Add methods that parse on demand, as `readAnimations()`:

    ```java
    public List<Camera> readCameras() throws IOException, GeometryDataException            // empty if there are none
    public List<NodeAttributes> readNodeAttributes() throws IOException, GeometryDataException // one per node

    public record Camera(String name, String type, double aspectRatio, double yfov, double xmag, double ymag,
                         double znear, double zfar) { }        // NaN if absent
    public record NodeAttributes(int camera, boolean visible) { } // camera -1 if absent, visible by default
    ```

    Only the object of the type of the camera is used. A missing or unknown type, a missing object of that type and a camera
    index of a node out of range are `GeometryDataException`, with descriptions such as `cameras[0]` and `nodes[2].camera`.
    `Camera` has 8 components: if Checkstyle reports `ParameterNumber` for a record, nest the values in two records instead of
    suppressing the rule.
  - [x] Task 3.4. `parseChannelTarget` reads `extensions.KHR_animation_pointer.pointer`. The record `AnimationChannel` gets a
    fourth component `pointer` (null if absent) and keeps a constructor of three arguments for the existing tests.
  - [x] Task 3.5. Add tests to `GLTFDocumentTest`: both types of camera, absent values, no cameras, `cameras` before and after
    `nodes`, GLB, each error, visibility true, false, absent and with an empty extension, a pointer with and without its
    extension, both extensions in `extensionsRequired`; a file with wrong cameras is still opened.

### Group 2 — Scene

Parallelizable: yes — it is a single task

- [x] **Task 4. Hold cameras, materials and visibility in `Scene`** _(java)_ — implemented in Scene.java and SceneNode.java, tests added to SceneTest and SceneNodeTest. Coverage: Scene and SceneNode 100% line and branch; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; Javadoc build passes; full suite passes.
  - [x] Task 4.1. In `SceneNode.java` add `getCameraIndex()` (`Scene.NO_CAMERA`, -1, if it has none), `getCamera()` (null if it has
    none) and `isVisible()`: its own visibility in the rest pose, without its ancestors, true by default.
  - [x] Task 4.2. In `Scene.java` add:

    ```java
    public static final int NO_CAMERA = -1;
    public List<SceneCamera> getCameras()         // unmodifiable, in order of addition; the same for the materials
    public List<Material> getMaterials()          // the instances that the chunks share
    public int getMaterialIndex(Material material) // compared by identity; -1 if null or not in the scene
    // Builder
    public int addCamera(SceneCamera camera)
    public int addMaterial(Material material)     // IllegalArgumentException if null or already added
    public void setNodeCamera(int node, int camera) // or NO_CAMERA
    public void setNodeVisible(int node, boolean visible)
    ```

    `getMaterialIndex` takes constant time (`IdentityHashMap`), because it is called for each chunk.
  - [x] Task 4.3. `build()` stores a snapshot of the rest colours of the materials, 16 `double` values each (base 4, emissive 3,
    ambient 3, diffuse 3, specular 3), and whether each colour is available, with package-private access for `ScenePose`. Phong
    colours are divided by 255. Colours that are not available are zeros, except the base colour, which is opaque white.
  - [x] Task 4.4. `addAnimation` checks the index of each target against the nodes, materials or cameras added, and that the
    property of a camera is one of its type (for example no `HALF_WIDTH` in a perspective camera). `addCamera`, `addMaterial`,
    `setNodeCamera` and `setNodeVisible` do not change scenes already built. Share the check of targets with
    `AnimationSampler` (Task 6) through a package-private method. Update the Javadoc: only skins are still to come.
  - [x] Task 4.5. Add tests to `SceneTest`, and create `SceneNodeTest` only if it does not exist: defaults, order, unmodifiable
    lists, identity of materials that are equal, invalid indices, targets of each type, reuse of the builder, and that changing
    a `Material` after `build()` does not change the rest colours.

### Group 3 — Pose

Parallelizable: yes — it is a single task

- [x] **Task 5. Cameras, colours and visibility in `ScenePose`** _(java)_ — implemented in ScenePose, ScenePoseCameras, ScenePoseColors (Scene.hasProperty now package-private), tests added to ScenePoseTest. Coverage: ScenePose and ScenePoseColors 100% line and branch, ScenePoseCameras 100% line, 97.4% branch; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; Javadoc build passes; full suite passes (10692 tests, 2 skipped).
  - [x] Task 5.1. Visibility:

    ```java
    public void setLocalVisible(int node, boolean visible)
    public boolean isLocalVisible(int node)
    public boolean isGlobalVisible(int node) // false if the node or any of its ancestors is hidden
    ```

    Global visibility is computed for all nodes in one pass when it is first read after a change, with its own flag: changing
    the visibility does not compute matrices again, nor the opposite.
  - [x] Task 5.2. Cameras:

    ```java
    public boolean getViewMatrix(int node, float[] result, int offset)
    public void setCameraParameter(int camera, AnimationChannel.Property property, double value) // not NaN
    public double getCameraParameter(int camera, AnimationChannel.Property property)
    public boolean getProjectionMatrix(int camera, float[] result, int offset)
    public boolean getProjectionMatrix(int camera, double aspectRatio, float[] result, int offset)
    ```

    - The view matrix is the inverse of the translation and rotation of the global matrix: `Transform4x4.decompose`, `compose`
      with scale 1 and `invert`, on scratch arrays of the constructor. It returns `false` and writes zeros if the matrix cannot be
      decomposed or has a negative scale. It can be asked for any node.
    - The first projection uses the aspect ratio of the camera. The second one uses that of the viewport instead: it keeps the
      vertical field of view, or the half height, and changes the horizontal extent. It throws `IllegalArgumentException` if the
      aspect ratio is not positive and finite. Depth goes from -1 to 1, as in OpenGL ES.
    - Check the values *before* calling `Transform4x4`, and return `false` with zeros if there is no projection, so that no
      exception is created in a frame. A property of the other type of camera is an `IllegalArgumentException`.
  - [x] Task 5.3. Colours:

    ```java
    public void setMaterialColor(int material, AnimationChannel.Property property, double[] values, int offset)
    public boolean getMaterialColor(int material, AnimationChannel.Property property, float[] result, int offset)
    ```

    4 values for `BASE_COLOR` and 3 for the others. It returns `false` if neither the material nor the pose has that colour, and
    writes the default of Task 4.3. Setting a colour makes it available. Values that are not finite and properties that are not
    colours throw `IllegalArgumentException`. Nothing is written to `Material`.
  - [x] Task 5.4. `reset()` restores all of it, and `resetLocalTransform` still restores only the transform. `blend` interpolates
    colours and camera parameters linearly (`GeometryInterpolator`) and takes visibility from the nearest pose. A camera
    parameter that is not finite in both poses (infinite far plane, no aspect ratio) also comes from the nearest pose. Factors 0
    and 1 copy exactly. It still works when this pose is `a` or `b`. Update the class Javadoc (memory, blending). If the class
    gets too large, move the state of cameras and colours to package-private classes of `io`.
  - [x] Task 5.5. Add tests to `ScenePoseTest`:
    - view and projection matrices against literals computed by hand, for a perspective camera (finite and infinite far plane)
      and an orthographic one, under a moved, rotated and scaled parent; shear, scale 0 and reflection; both aspect ratios;
      parameters that give no projection;
    - rest and changed colours, defaults, `Material` unchanged; visibility of descendants when an ancestor is hidden and shown;
    - `reset`, `blend` with 0, 0.25, 0.5, 0.75 and 1, in place, with infinite far planes; invalid arguments leave the pose
      unchanged; offsets leave the rest of the array untouched;
    - an allocation test of all the new methods, as `getGlobalMatrices_whenPoseIsEvaluatedRepeatedly_allocatesNoMemory`.

### Group 4 — Sampler and glTF hierarchy

Parallelizable: yes — the tasks edit different files, and both only need Groups 1 to 3

- [x] **Task 6. Sample the new properties in `AnimationSampler`** _(java)_ — implemented in AnimationSampler, tests added to AnimationSamplerTest. Coverage: AnimationSampler 100% line, 96.5% branch; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; Javadoc build passes; full suite passes (10746 tests, 2 skipped).
  - [x] Task 6.1. Only channels of translation, rotation and scale use the slots of nodes. A node with only a visibility channel
    does not get its transform written, and its rest transform does not need to be decomposed.
  - [x] Task 6.2. The other channels write their value to their own range of `values`, and `sample` then applies them with
    `setLocalVisible`, `setMaterialColor` or `setCameraParameter`. All channels are evaluated before the pose changes. Only the
    properties that have a channel are written: the other colours of a material keep the value of the pose.
  - [x] Task 6.3. The constructor checks targets as `Scene.Builder` does (Task 4.4). Update the class Javadoc, which only talks about
    nodes and advises when to call `reset()`.
  - [x] Task 6.4. Add tests to `AnimationSamplerTest`: each new property at, between and outside keyframes; a node with only
    visibility keeps the transform of the pose, also if it cannot be decomposed; visibility and transform of the same node;
    parameters that become invalid give no projection and do not throw; targets that do not exist or of the other type of
    camera; `sampleChannel` with 1 and 4 values; no allocation; several threads give the same results as one.
- [x] **Task 7. Put cameras, materials and visibility in the glTF hierarchy** _(java)_ — implemented in GLTFCameraDecoder and GLTFScene, tests in GLTFCameraDecoderTest and GLTFSceneTest. Coverage: GLTFCameraDecoder 100% line and branch, GLTFScene 98.3% line, 94.7% branch; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; Javadoc build passes; full suite passes (10746 tests, 2 skipped).
  - [x] Task 7.1. Create `internal/gltf/GLTFCameraDecoder.java` (public final, not instantiable) with
    `public static List<SceneCamera> decode(List<GLTFDocument.Camera> cameras) throws GeometryDataException`. An absent `zfar` of a
    perspective camera is an infinite far plane, and an absent `aspectRatio` is not available. A negative `xmag` or `ymag`, which
    glTF discourages but allows, becomes its absolute value. Any other value that is missing or not valid is a
    `GeometryDataException` that starts with `cameras[i]`.
  - [x] Task 7.2. In `GLTFScene.Hierarchy` add `withContents(List<SceneCamera> cameras, List<GLTFDocument.NodeAttributes> attributes,
    List<Material> materials)`, which maps the attributes of the nodes of the document through `sceneNodes` and ignores the nodes
    that are not reached. Attributes are empty when the file has no nodes. `withAnimations` must also copy cameras, materials,
    camera indices and visibility: share a private method that creates a builder with a copy of the scene. Indices of cameras and
    materials in the scene are those of the document.
  - [x] Task 7.3. Create `GLTFCameraDecoderTest` (both types, absent values, negative magnitudes, each error) and add tests to
    `GLTFSceneTest`: order of nodes different from the document, nodes not reached, no nodes, and `withAnimations` after
    `withContents` loses nothing.

### Group 5 — glTF pointers

Parallelizable: yes — it is a single task

- [x] **Task 8. Read pointer animations in `GLTFAnimationReader`** _(java)_ — implemented in GLTFPointerResolver and GLTFAnimationReader, tests in GLTFPointerResolverTest and GLTFAnimationReaderTest. Coverage: both 100% line and branch; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; Javadoc build passes; full suite passes (10772 tests, 2 skipped).
  - [x] Task 8.1. Create `internal/gltf/GLTFPointerResolver.java` (package-private, final), created with the document and the
    hierarchy, whose `resolve(String pointer)` returns the target in the scene (property, index and factor of the values) or null
    if it must be skipped. Supported pointers:

    | Pointer | Property |
    |---|---|
    | `/nodes/{i}/translation`, `rotation`, `scale` | `TRANSLATION`, `ROTATION`, `SCALE` |
    | `/nodes/{i}/extensions/KHR_node_visibility/visible` | `VISIBILITY` |
    | `/materials/{i}/pbrMetallicRoughness/baseColorFactor` | `BASE_COLOR` |
    | `/materials/{i}/emissiveFactor` | `EMISSIVE_COLOR`, multiplied by the emissive strength |
    | `/cameras/{i}/perspective/yfov`, `aspectRatio`, `znear`, `zfar` | `VERTICAL_FIELD_OF_VIEW`, `ASPECT_RATIO`, `NEAR`, `FAR` |
    | `/cameras/{i}/orthographic/xmag`, `ymag`, `znear`, `zfar` | `HALF_WIDTH`, `HALF_HEIGHT`, `NEAR`, `FAR` |

    Indices are JSON Pointer ones (RFC 6901): only ASCII digits, without leading zeros, and too large ones do not overflow. Compare
    node indices with `document.getNodes().size()`, not with the length of `sceneNodes`, which is indexed by mesh when there are no
    nodes. Return null in all the cases of the Task summary, and for nodes that are not reached.
  - [x] Task 8.2. In `GLTFAnimationReader.java`, a channel with the path `pointer` uses the resolver and ignores `node`; without
    a pointer it is skipped, as today. Skipped channels do not read their accessors. Two channels of the same property of a target,
    also when one uses a pointer and the other a path, are a `GeometryDataException`. Only channels of the transform need a rest
    matrix that can be decomposed.
  - [x] Task 8.3. `readValues` uses `SCALAR`, `VEC3` or `VEC4` according to the property. The outputs of pointers to `float` values
    can also have integer components, normalised or not. Visibility needs unsigned bytes and `STEP`, and any value but 0 is
    visible. Values and tangents are multiplied by the factor of the target. Paths without a pointer keep their rules. Update the
    class Javadoc.
  - [x] Task 8.4. Create `GLTFPointerResolverTest` (each supported pointer and each reason to skip it: unknown property, component
    such as `/materials/0/pbrMetallicRoughness/baseColorFactor/3`, `extras`, `weights`, texture transforms, index out of range,
    with leading zeros, negative or huge, trailing slash, empty text, other type of camera, absent `zfar` and `aspectRatio`,
    specular glossiness, node not reached, file without nodes). Add tests to `GLTFAnimationReaderTest`: each interpolation, integer
    components, visibility values 0, 1 and 255, wrong type and interpolation of visibility, emissive strength also in the
    tangents, repeated property with a pointer and a path, and a skipped pointer next to a channel that is read.

### Group 6 — Reader

Parallelizable: yes — it is a single task

- [x] **Task 9. Read cameras, colours and visibility with `GLTFReader`** _(java)_ — implemented in GLTFReader and AnimatableReader (Javadoc), tests added to GLTFReaderTest. Coverage: GLTFReader 98.2% line, 94.4% branch; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; Javadoc build passes; full suite passes (10778 tests, 2 skipped).
  - [x] Task 9.1. In `GLTFReader.java`, `animatedHierarchy` adds the contents (`readCameras`, `readNodeAttributes` and the
    `materials` already converted) before the animations. Nothing of this is parsed when animated reading is disabled.
  - [x] Task 9.2. Update the Javadoc of `GLTFReader` and `AnimatableReader`: cameras are read, supported and skipped pointers,
    hidden nodes still give their chunks, and how a renderer gets the index of the material of a chunk.
  - [x] Task 9.3. Add tests to `GLTFReaderTest`, with files written by the test:
    - AC1: a perspective camera without `zfar` and an orthographic one under a node with animated translation and rotation; view
      and projection at several times against literals computed by hand; animated `yfov`;
    - AC2: animated base colour and visibility at, between and outside keyframes; the child of the hidden node is hidden; the
      `Material` of the chunks has the same values before and after, and `scene.getMaterialIndex(chunk.getMaterial())` finds it,
      also in a primitive divided into several chunks;
    - AC3: a file with a pointer that is not supported next to a supported one is read;
    - both extensions in `extensionsRequired`, with animated reading enabled and disabled; with it disabled, the chunks are the
      same as those of the file without the extensions, and wrong cameras do not make the reading fail; with it enabled they do,
      and `getScene()` is null.

### Group 7 — Verification and documentation

Parallelizable: no — the documentation includes the figures obtained by Task 10

- [x] **Task 10. Verify the whole library** _(java)_ — 10778 tests, 0 failures, 2 skipped; line coverage 98.74%, branch 94.81%; 0 Checkstyle (main and test), PMD, CPD and SpotBugs issues; no pom.xml change; the only src/test lines removed are those of Task 1.4; javap shows only additions; Javadoc build passes.
  - [x] Task 10.1. With JDK 21, run `mvn clean install -P '!extras'` and the static analysis of `CLAUDE.md`: Checkstyle (main and
    test), PMD, CPD and SpotBugs stay at 0.
  - [x] Task 10.2. `git diff develop -- pom.xml` is empty. `git diff develop -- src/test` only adds lines, except those of Task 1.4.
  - [x] Task 10.3. Compare `javap -protected` of the public types of `com.irurueta.geometry.io` with `develop`: only additions.
  - [x] Task 10.4. Generate the Javadoc of main and test sources without errors, with the command of `CLAUDE.md`.
- [x] **Task 11. Update the documentation** — animations.adoc, format-gltf.adoc, whats-new.adoc, index.adoc, README.md, CHANGELOG.md and CLAUDE.md (10778 tests, 98.74% line, 94.81% branch, dependency table) updated; Antora build without warnings, 6 Mermaid diagrams valid, documentation examples compile.
  - [x] Task 11.1. Run `/iru-update-docs`. In `docs/modules/ROOT/pages/animations.adoc`: cameras (view and projection, the two
    aspect ratios, when there is none), colours (colour spaces, index of the material of a chunk), visibility, blending, memory,
    the class diagram, and the loop of a renderer; correct the text that says that the library has no camera. In
    `format-gltf.adoc`: tables of supported and skipped pointers, cameras, both extensions, visibility in a static reading, and
    the lists of what is not read or written. In `whats-new.adoc`, a new entry.
  - [x] Task 11.2. Update `README.md`, `CHANGELOG.md` and the affected text of `index.adoc`. In `CLAUDE.md` update the number of
    tests and the coverage, and the table of irurueta dependencies if a class is used in a new place.
  - [x] Task 11.3. Build the site (`cd docs && npm run build`) and validate the Mermaid diagrams as `CLAUDE.md` describes. Restore
    `node_modules/.package-lock.json`.
