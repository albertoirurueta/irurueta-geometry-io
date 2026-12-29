# Implementation plan — glTF conformance with the Khronos sample models (#95)

## Task summary

Check the animated reading of `GLTFReader` with real files of `KhronosGroup/glTF-Sample-Assets`, add them to the tests with their
licences, fix what they show, and complete `format-gltf.adoc` with one table of what is supported, skipped and rejected.

Source: GitHub issue #95
Base branch: develop
Evidence: gif,text; target: pr
Evidence captures: /private/tmp/claude-501/s/572514377889/scratchpad/iru-evidence-95.o4O9Pp

Choices made on the user's behalf (challenge them in review):

- **Ten models are added, unchanged** (17 `.gltf`/`.glb` files, about 300 KB with their data): the eight of the issue, plus
  `AnimatedColorsCube` (pointer to a base colour) and `CubeVisibility` (pointer to `KHR_node_visibility`). The user approved the
  download. All of them are CC0 1.0 or CC BY 4.0, so no model has to be replaced by a generated one.
- **AC1, "the rest pose matches the flattened result", compares the mesh placed by the matrix of its node, without morphing or
  skinning.** A static reading returns the base shape of a morphed mesh (`SimpleMorph` has rest weights of 0.5) and applies the
  node transform to a skinned one, which glTF says to ignore (`RiggedSimple` differs by 0.155 of its size). That is documented
  behaviour and C2 forbids changing it. The deformed rest pose is checked against the maths of a shader instead.
- **Keyframe quaternions that are not unit length are normalised**, as today. `AnimatedTriangle` and `SimpleSkin` store 0.707, so a
  reference that does not normalise differs by up to 4.6e-5. Expected values use normalised keyframes, and the page says so.
- **Pointers to morph weights (`/nodes/{i}/weights`, `/meshes/{i}/weights`) stay skipped**: it was decided in #94 and existing tests
  check it. The table lists them.
- **An optional extension that is not known is ignored**, as the glTF specification says, `EXT_mesh_gpu_instancing` included. If the
  file requires it, reading fails with its name. This is not documented today and will be.
- **One small defect is fixed**: a fallback buffer of `KHR_meshopt_compression` fails with "The buffer 2 has no data", which does not
  say why. It will name the extension, as `EXT_meshopt_compression` already does.
- **A new test class `GLTFKhronosSamplesTest`**, although there is no type with that name, because `GLTFReaderTest` has over 6000
  lines. `FormatConversionTest` and `ReaderStreamPositionsTest` are precedents.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R16, epic AC9). Each model is read with and without animation. The rest pose matches the flattened result within 1e-5 of the model size, and positions at several times match those computed as a shader would do (epic AC7)." | unit test `GLTFKhronosSamplesTest`, for every `.gltf` and `.glb` | Task 1, Task 3 | gif, text |
| 2 | "AC2. Bounding boxes of the animated models at several times match expected values written in the tests." | unit test `GLTFKhronosSamplesTest`, with values computed by an independent program | Task 3.4 | gif, text |
| 3 | "AC3 (R19). A test file with a skipped feature is read, and one with an unsupported feature that changes the result fails with a clear message." | unit tests `GLTFReaderTest` (hand-written files) and `GLTFDocumentTest` | Task 2, Task 4 | text |
| 4 | "AC4. Every added file has its licence and attribution recorded." | unit test that compares the files of the folder with `gltf-samples.md`, and review of that file | Task 1.2, Task 3.6 | text |
| 5 | "AC-DOC. `format-gltf.adoc` has the complete table of supported, skipped and rejected animation features." | `/iru-update-docs`, Antora build | Task 6 | none |

## Current code state

- **Reader**: `GLTFReader.animatedHierarchy` joins cameras, visibility, materials, morphs, skins and animations (#89 to #94). Channels
  are skipped in `GLTFAnimationReader.convert` and in `GLTFPointerResolver.resolve`; required extensions are checked in
  `GLTFDocument.validate`, against `SUPPORTED_EXTENSIONS`.
- **Meshopt**: `GLTFDocument.parseBufferExtensions` only knows `EXT_meshopt_compression`; `validateAccessors` rejects an accessor in a
  fallback buffer (`Buffer.meshoptFallback()`) through `compressionError`. `GLTFDocumentTest` calls the constructor of the record
  `Buffer` with 5 arguments, so it must not change.
- **Public API for the tests**: `ScenePose` (`getGlobalMatrix`, `getChunkJointMatrices`, `getMorphWeights`, `getMaterialColor`,
  `isGlobalVisible`), `AnimationSampler.sample`, `ChunkMorpher.morph`, `ChunkSkinner.skin`.
- **Tests**: `GLTFReaderTest` has private helpers `shaderMorph`, `shaderSkin` and `normalize` with the maths of a shader, which are the
  model for those of the new class. Files are read with `TestFiles.get("gltf/...")`. The folder `src/test/resources/gltf/` does not
  exist. `src/test/resources/scientific-samples.md` and `3ds/3ds-samples.md` are the models for the attribution.
- **Result of the exploration**: with commit `6927e3f720516e33929f0361d564a2c075f4b3d2` of the samples, the reader was compared with an
  independent evaluator (Python and numpy, formulas of the specification, 11 times for each animation, inside and outside its range).
  All 17 files load. Rest pose and flattened result are identical, and positions differ by at most 6e-8 of the size of the model, so no
  defect of the evaluation is expected.
- **Samples already downloaded**, unchanged, in
  `/private/tmp/claude-501/s/572514377889/scratchpad/khronos/<Model>/{glTF,glTF-Binary}/`, with `LICENSE.md`, `README.md` and
  `metadata.json` of each model. If the folder no longer exists, fetch the same files at that commit with `gh api`.
- **Precedent**: `.archive/implementation_plan_94.md`.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of the user.
  Do not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, at most 7
  parameters, tests named `method_whenCondition_expectedResult` with Javadoc and named constants.
- Do not modify or delete any existing test method or helper: only add. No change in `pom.xml` nor in the public API. Never commit
  `build-info.properties`.
- Do not edit the Khronos files, not even their names or line ends.
- If a sample shows a defect that is not listed here: fix it if it is small, with its own test, and write it in the progress note. If it
  is not small, do not work around it in the test; report it, so that an issue can be filed.
- Run tests through the `iru-gate-runner` agent, for example
  `Agent({description: "Run Khronos sample tests", subagent_type: "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"GLTFKhronosSamplesTest\"}) and report a compact summary"})`.

### Group 1 — Samples and meshopt message

Parallelizable: yes — the tasks edit different files

- [x] **Task 1. Add the sample models with their attribution**
  - [x] Task 1.1. Copy to `src/test/resources/gltf/`, flat and with their original names (the `.gltf` files refer to them), the files of
    `glTF/` and `glTF-Binary/` of `AnimatedTriangle`, `BoxAnimated`, `InterpolationTest`, `SimpleSkin`, `RiggedSimple`, `RiggedFigure`,
    `SimpleMorph`, `AnimatedMorphCube`, `AnimatedColorsCube` and `CubeVisibility`: 33 files. Check with `shasum` that they are identical.
    No embedded, Draco or quantised variants, no screenshots.
  - [x] Task 1.2. Create `src/test/resources/gltf/gltf-samples.md` like `scientific-samples.md`:
    - source repository, folder of each model and commit; "unchanged";
    - a table with every file by its name, author, year, copyright holder and licence with its link:

      | Model | Author, year | Holder | Licence |
      |---|---|---|---|
      | `BoxAnimated`, `RiggedSimple`, `RiggedFigure` | Cesium, 2017 | Cesium | CC BY 4.0 |
      | `AnimatedTriangle`, `SimpleSkin`, `SimpleMorph` | Marco Hutter (https://github.com/javagl/), 2017 | Public | CC0 1.0 |
      | `AnimatedMorphCube` | Microsoft, 2017 | Public | CC0 1.0 |
      | `InterpolationTest` | Khronos, 2017 | Public | CC0 1.0 |
      | `AnimatedColorsCube` | Ed Mackey, 2024 | Public | CC0 1.0 |
      | `CubeVisibility` | Aaron Franke, 2025 | Khronos Group | CC0 1.0 |

    - the note of the Khronos licence files that logos and trademarks are excluded;
    - reference counts of each model (vertices, triangles, nodes, joints, animations), and how the expected boxes of the tests were
      computed (independent evaluator in Python and numpy, normalised keyframe quaternions);
    - the `authored-*` files of Task 4, "written for these tests, same licence as the project".
    Progress: 33 files copied to `src/test/resources/gltf/` (same SHA-1 as the downloads) plus `gltf-samples.md`; the licence files
    confirm the authors and licences of the table. No Java code, so no tests, coverage or code-quality run; no license headers
    (fixtures and Markdown).
- [x] **Task 2. Name `KHR_meshopt_compression` when its data is missing** _(java)_ — implemented in `GLTFDocument`, tests added to `GLTFDocumentTest`.
  Progress: 5 test methods (8 executions) in `GLTFDocumentTest`; full suite 11343 tests, 0 failures, 2 skipped; `GLTFDocument`
  99.0% line and 96.9% branch coverage; no Checkstyle, PMD, CPD or SpotBugs issues; Javadoc builds; headers already compliant.
  Also fixed: a fallback buffer that has data (URI or BIN chunk) was rejected when an accessor used it, with
  `EXT_meshopt_compression` too. Not changed: a sparse view in a fallback buffer without data still gives "The buffer N has no data".
  - [x] Task 2.1. In `internal/gltf/GLTFDocument.java` make `parseBufferExtensions` recognise the member `fallback` of
    `KHR_meshopt_compression` as it does with `EXT_meshopt_compression`, and make the errors of `validateAccessors` and `validate` name
    the extension that the file uses. Keep the 5 components of `Buffer` (for example, with a field that holds the name found).
    `KHR_meshopt_compression` in `extensionsRequired` gives "The file requires meshopt compressed data" too. A file whose compressed
    buffer views have a fallback buffer with real data is still read.
  - [x] Task 2.2. Update the Javadoc of the class and add tests to `GLTFDocumentTest`: fallback buffer without data, extension required,
    and fallback with data accepted.

### Group 2 — Conformance tests

Parallelizable: yes — the tasks edit different files and only need Group 1

- [x] **Task 3. Check every sample against the maths of a shader and the expected boxes** _(java)_ — implemented in `GLTFKhronosSamplesTest`.
  Progress: 11 test methods (108 executions), all pass; every expected box and colour matches, no library defect. Full suite
  11456 tests, 0 failures, 2 skipped; coverage 98.79% line, 94.97% branch (no production code changed); Checkstyle, PMD, CPD and
  SpotBugs at 0 (the expected boxes are a constant, `BOXES`); Javadoc builds; headers compliant.
  - [x] Task 3.1. Create `src/test/java/com/irurueta/geometry/io/GLTFKhronosSamplesTest.java` with a `@MethodSource` of the 17 files, and
    private helpers that compute the positions and normals of a chunk in the space of the scene *only from the public data of the chunk
    and the matrices and weights of the pose* (morph, then skin or matrix of the node), without `ChunkMorpher` or `ChunkSkinner`.
  - [x] Task 3.2. (AC1) For each file: the static reading has no scene, node or skin; with animation enabled, each chunk placed by the rest
    matrix of its node gives the positions of the static chunk within `1e-5 * size`, where the size is the diagonal of the static box.
  - [x] Task 3.3. (AC1) For each file, animation and time (before the start, at the start, 0.1, 0.25, 0.37, 0.5, 0.63, 0.75 and 0.9 of the
    duration, its end and after it): the positions of `ChunkSkinner`, or `ChunkMorpher` and the node matrix, match those of the helpers
    within `1e-5 * size`, and normals within 1e-5. Use a new pose, or `reset()`, for each animation.
  - [x] Task 3.4. (AC2) Bounding boxes, `{minX, minY, minZ, maxX, maxY, maxZ}`, within `1e-5 * size`, for `.gltf` and `.glb`:

    ```
    AnimatedTriangle   0.1  { -0.587785, 0, 0, 0.809017, 0.809017, 0 }
    AnimatedTriangle   0.37 { -0.728969, -0.684547, 0, 0, 0.728969, 0 }
    AnimatedTriangle   0.75 { 0, -1, 0, 1, 0, 0 }
    BoxAnimated        0.5  { -0.5, -0.5, -0.5, 0.5, 1.508, 0.5 }
    BoxAnimated        1.8  { -0.5, -0.5, -0.553362, 0.5, 2.942234, 0.553362 }
    BoxAnimated        2.2  { -0.5, -0.5, -0.584454, 0.5, 3.111781, 0.584454 }
    BoxAnimated        3.0  { -0.5, -0.5, -0.5, 0.5, 1.977238, 0.5 }
    SimpleSkin         0.55 { -1.085249, 0, 0, 0.551226, 2.029458, 0 }
    SimpleSkin         1.25 { -1, 0, 0, 0.5, 1.5, 0 }
    SimpleSkin         2.0  { -1.060834, 0, 0, 0.551777, 2.060486, 0 }
    SimpleSkin         3.5  { -0.551777, 0, 0, 1.060834, 2.060486, 0 }
    RiggedSimple       0.5  { -1, -4.575077, -1, 1.67319, 4.533519, 1 }
    RiggedSimple       1.0  { -1, -4.575077, -1, 2.866495, 4.100509, 1 }
    RiggedSimple       1.7  { -1, -4.575077, -1, 1.437315, 4.569239, 1 }
    RiggedFigure       0    { -0.277028, 0, -0.112358, 0.274803, 1.476142, 0.239955 }
    RiggedFigure       0.4  { -0.395082, 0, -0.11925, 0.383732, 1.471299, 0.225712 }
    RiggedFigure       0.9  { -0.522675, 0, -0.12662, 0.516897, 1.460511, 0.207374 }
    RiggedFigure       1.25 { -0.589461, 0, -0.13092, 0.589463, 1.44992, 0.194981 }
    SimpleMorph        0.5  { 0, 0, 0, 1, 1, 0 }
    SimpleMorph        1.5  { 0, 0, 0, 1, 2, 0 }
    SimpleMorph        2.0  { 0, 0, 0, 1, 2.5, 0 }
    SimpleMorph        3.0  { -0.5, 0, 0, 1, 1.5, 0 }
    AnimatedMorphCube  0.4  { -1, -1, -1, 1, 1, 0.70418 }
    AnimatedMorphCube  1.0  { -1, -1, -1, 1, 1, -0.294215 }
    AnimatedMorphCube  2.0  { -1, -1, -1, 1, 1, -0.525121 }
    AnimatedMorphCube  3.0  { -1, -1, -1, 1, 1, 0.767761 }
    AnimatedColorsCube 0.3  { -4, -1, -1.376169, 4, 4, 1.376169 }
    AnimatedColorsCube 1.1  { -4, -1, -1.149323, 4, 4, 1.149323 }
    ```

    `InterpolationTest` has 9 animations, each one of one cube, so the box is only that of the node it animates:

    ```
    animation (node)            0.2                                      0.74                                                     1.26
    0 step scale (0)            { -1, -1, -1, 1, 1, 1 }                  { 0, 0, 0, 0, 0, 0 }                                     as 0.2
    1 linear scale (1)          { -4, -0.6, -0.6, -2.8, 0.6, 0.6 }       { -3.88, -0.48, -0.48, -2.92, 0.48, 0.48 }               as 0.74
    2 cubic scale (2)           { 2.752, -0.648, -0.648, 4.048, 0.648, 0.648 }
                                { 2.929984, -0.470016, -0.470016, 3.870016, 0.470016, 0.470016 }                                  as 0.74
    3 step rotation (3)         { -1, 2.4, -1, 1, 4.4, 1 }               { -1.414214, 1.985786, -1, 1.414214, 4.814214, 1 }       as 0.2
    4 cubic rotation (4)        { 2.170518, 2.170518, -1, 4.629482, 4.629482, 1 }
                                { 2.0781, 2.0781, -1, 4.7219, 4.7219, 1 }
                                { 2.076586, 2.076586, -1, 4.723414, 4.723414, 1 }
    5 linear rotation (5)       { -4.660074, 2.139926, -1, -2.139926, 4.660074, 1 }
                                { -4.714903, 2.085097, -1, -2.085097, 4.714903, 1 }                                               as 0.74
    6 step translation (6)      { -1, 5.8, -1, 1, 7.8, 1 }               { -1, 9.8, -1, 1, 11.8, 1 }                              as 0.2
    7 cubic translation (7)     { 2.4, 7.208, -1, 4.4, 9.208, 1 }        { 2.4, 7.919936, -1, 4.4, 9.919936, 1 }                  as 0.74
    8 linear translation (8)    { -4.4, 7.4, -1, -2.4, 9.4, 1 }          { -4.4, 7.88, -1, -2.4, 9.88, 1 }                        as 0.74
    ```

    These values are independent of the library. If one does not match, find out why; never replace it by what the library gives.
  - [x] Task 3.5. What a box does not show:
    - `AnimatedColorsCube`: base colour of material 0 at 0.3 `{0.29456, 0.52544, 0.02, 1}`, 1.1 `{0.02, 0.71888, 0.10112, 1}` and 2.0
      `{0.02, 0.02, 0.8, 1}`, that it stays at the last keyframe between 2.5 and 3 s, and that the `Material` does not change;
    - `CubeVisibility`: the nodes `InvisibleCube`, `ChildOfInvisibleShouldBeInvisible` and `DescendantOfInvisibleShouldBeInvisible` are
      never visible, `VisibleCube` always is, and `AnimatedVisibility` is visible in [0, 0.5), hidden in [0.5, 1) and so on until 5 s;
      hidden nodes still give their chunks;
    - `RiggedFigure`: 19 joints, 22 nodes and 57 channels; with `setMaxJointsInChunk(12)` and with `setMaxVerticesInChunk(60)` there are
      several chunks within the limits, and their joined boxes are those of Task 3.4;
    - the `.gltf` and the `.glb` of a model give the same chunks, and the same positions at every time.
  - [x] Task 3.6. (AC4) Every file of the folder but `gltf-samples.md` is named in `gltf-samples.md`, and every model that is CC BY 4.0
    has its author there.
- [x] **Task 4. Check skipped and unsupported features with hand-written files** _(java)_ — `authored-*` files and tests in `GLTFReaderTest` added.
  Progress: 4 `authored-*` files; 4 test methods (5 executions) in `GLTFReaderTest`, all pass; full suite, coverage and
  code quality as in Task 3; no license headers for the fixtures.
  - [x] Task 4.1. Add to `src/test/resources/gltf/`, readable and indented, with their data in one small `authored-features.bin`:
    - `authored-skipped-features.gltf`: a triangle with a rotation that is read, together with one of each skipped feature: a `TANGENT`
      delta, channels with pointers to `/nodes/0/weights`, to `/meshes/0/weights`, to a texture transform and to one component of a colour,
      a `pointer` path without pointer, a channel without node, a `weights` channel of a node without targets, a channel of a node outside
      the scene, `KHR_lights_punctual`, and `EXT_mesh_gpu_instancing` that is used but not required;
    - `authored-required-extension.gltf`: the same triangle, with `EXT_mesh_gpu_instancing` in `extensionsRequired`;
    - `authored-unknown-interpolation.gltf`: with the interpolation `CATMULLROMSPLINE`.
  - [x] Task 4.2. (AC3) Tests in `GLTFReaderTest`: the first file is read, with only the supported channels and the right positions at
    several times; the second one fails with animation enabled and disabled, with a message that names the extension; the third one fails
    only with animation enabled, with a message that names the sampler and the interpolation; after a failure the reader is not locked.

### Group 3 — Whole build

Parallelizable: yes — it is a single task

- [x] **Task 5. Check compatibility and quality** _(java)_ — all checks pass.
  Progress: `mvn clean install` 11456 tests, 0 failures, 2 skipped; coverage 98.79% line, 94.97% branch; `src/test` only additions;
  `javap -protected` identical to `develop` (148 types); `pom.xml` unchanged; Checkstyle (main and test), PMD, CPD and SpotBugs at 0;
  Javadoc of main and tests without errors; the 33 Khronos files are identical to the downloads.
  - [x] Task 5.1. Whole build and test suite. `git diff develop -- src/test` has only additions, `javap -protected` of the public types
    against `develop` has no changes, and `pom.xml` is the same. No comparison of time and memory with large files: only the parsing of
    the extensions of a buffer changes.
  - [x] Task 5.2. Checkstyle (main and test), PMD, CPD and SpotBugs at 0, and Javadoc of main and tests without errors, with the commands
    of `CLAUDE.md`.

### Group 4 — Documentation

Parallelizable: yes — it is a single task

- [x] **Task 6. Update the documentation (AC-DOC)**
  - [x] Task 6.1. Run `/iru-update-docs` for `format-gltf.adoc`: a section "Supported animation features" with one table, feature and
    behaviour (*read*, *skipped*, *rejected*) and a link to the section with the details. Check each row against the code. It has at
    least:
    - *read*: hierarchy; translation, rotation, scale and weights; the three interpolations; supported pointers; cameras; visibility; skins
      with all the pairs of influences; morph positions and normals; sparse, quantised and normalised accessors;
    - *read with a change*: influences reduced to `getInfluencesPerVertex()`; quaternions that are not unit length normalised; signs of
      cubic rotations; negative magnifications; weights repaired;
    - *skipped*: each case of `GLTFAnimationReader` and `GLTFPointerResolver`; `TANGENT` and other attributes of a target; skins that no
      reached mesh uses; `skeleton` not reached; lights; extensions that are used but not required and not known,
      `EXT_mesh_gpu_instancing` as the example (one instance is returned); everything in a static reading;
    - *rejected*: unknown path or interpolation; wrong keyframes; two channels for one property; rest matrix that cannot be decomposed;
      joints not reached; wrong weights or targets; required extensions that are not supported; Draco and both meshopt extensions.

    Also name the Khronos samples used in the tests, correct *Compression* for `KHR_meshopt_compression`, and say that quaternions are
    normalised. Reduce existing lists that would repeat the table.
  - [x] Task 6.2. Update `whats-new.adoc`, `CHANGELOG.md`, `animations.adoc` ("Not read yet", link to the table) and `README.md` if they
    list these cases, and `CLAUDE.md` (number of tests and coverage; the fixtures of `gltf/`).
  - [x] Task 6.3. Build the site (`cd docs && npm run build`) without warnings, validate the Mermaid diagrams with the commands of
    `CLAUDE.md` if any changes, and restore `docs/node_modules/.package-lock.json` afterwards.
  Progress: section "Supported animation features" in `format-gltf.adoc` (compression and skipped lists reduced);
  `animations.adoc`, `reference.adoc`, `whats-new.adoc`, `CHANGELOG.md`, `README.md` and `CLAUDE.md` updated. Antora build
  without warnings, 8 Mermaid diagrams pass. No Java changes, so no tests, coverage or code-quality run.
