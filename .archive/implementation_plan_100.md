# Implementation plan — Static USDA files of other tools (#100)

## Task summary

`USDZReader` reads only the USDA subset that `USDZWriter` writes. It must also read static USDA files of other tools: polygons, every
primvar interpolation, indexed primvars, the usual transform operations, left-handed meshes and `GeomSubset` materials. Memory stays
bounded, and files of `USDZWriter` give the same chunks as today. #101 (USDA animation) builds on this.

Source: GitHub issue #100
Base branch: develop
Evidence: text; target: pr

Decided with the user:

- **AC3 and four existing tests.** Four tests of `USDASceneReaderTest` assert that what this issue adds is rejected. Only these four are
  rewritten, to check what is still rejected: `read_whenFaceVaryingOrUniformPrimvar_throwsGeometryDataException`,
  `read_whenIndexedPrimvar_throwsGeometryDataException`, `read_whenFaceIsNotTriangle_throwsGeometryDataException` and
  `read_whenOtherTransformOperation_throwsGeometryDataException`. No other existing test changes.

Choices made on the user's behalf (challenge them in review):

- **Two paths.** A prim whose faces are all triangles, right-handed, without material subsets, and with only non-indexed `vertex`, `varying`
  or `constant` data keeps the current path (`ChunkSplitter`), so files of `USDZWriter` give identical chunks (C2). Any other prim is staged
  again as polygons with `MeshStager` and returned by `IndexedChunkBuilder`, as OFF, VTK, X3D and COLLADA do.
- **Shared vertices.** Corners share a vertex when all their indices are equal. A non-indexed `faceVarying` array has one element for each
  corner, so its corners are not shared, even if the values are equal. Values are not compared.
- **Transform operations.** An operation that is not in `xformOpOrder` is ignored, as USD does. One that is in the order but is missing, or is
  not of a supported type, is a `GeometryDataException` that names it.
- **Extra primvars that do not fit a vertex** (`elementSize` other than 1, or `constant` with several elements) are ignored instead of
  failing, for example the joint weights of a skinned file. `normals`, `st`, `st1`, `displayColor` and `displayOpacity` still fail if they
  have a wrong length.
- **`normal3f[] primvars:normals` wins over `normals`**, as USD says. Another type keeps being an extra attribute, because that is how
  `USDZWriter` writes an extra attribute with that name (C2).
- **Arrays that are not numeric** (`bool[]`, `token[]`, `string[]`) and that the reader does not need are skipped without a limit. Today they
  fail over 65 536 elements, and Blender writes one `bool` for each face.
- **Faces with fewer than 3 corners** are skipped. A negative count is an error.

Not included, documented as limits: material bindings inherited from an ancestor, textures that read a primvar other than `st` and `st1` (an
existing test requires the error), `holeIndices`, curves that are not segments, and the composition arcs that the epic excludes.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1. Files with quads and polygons, each primvar interpolation, indexed primvars, and each transform operation give the expected chunks." | unit tests `USDATransformTest`, `USDASceneReaderTest`, `USDAMeshStagerTest`, `USDZReaderTest`, expected values computed by hand | Task 1, Task 2, Task 4, Task 5, Task 6, Task 7 | text |
| 2 | "AC2. A static file exported by Blender (or an equivalent written by hand) gives the same positions as the glTF export of the same scene, after taking unit and up axis into account." | unit test `USDZReaderTest` with a pair of files written by hand; the USDA file is checked with `usdcat` | Task 8 | text |
| 3 | "AC3 (C2). Existing tests pass unmodified." | full test suite; `git diff` shows that only the four agreed test methods changed | Task 5, Task 7.5, Task 10 | text |
| 4 | "AC4 (C5). A generated file of several million faces is read with a small heap (`-Xmx200m`)." | performance run outside the unit tests, recorded in `reference.adoc` | Task 3, Task 4, Task 9 | text |
| 5 | "AC-DOC. `format-usdz.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 10 | none |

## Current code state

- **USDA reading** (`internal/usd`):
  - `USDAParser` streams numeric arrays to an `ArraySink`; the metadata, with the interpolation, arrives in `end(...)`, after the values. Other
    arrays are kept in memory up to `MAX_IN_MEMORY_ELEMENTS`. `USDAParserTest` requires that a `string[]` over it fails with a mocked handler.
  - `USDASceneReader` stages every array in one `ChunkStaging` and checks each prim in `endGeometry`. `FloatSink`, `IndexSink` and `CountSink`
    receive the arrays. `readTransformAttribute` and `globalOf` handle `xformOp:transform`.
  - `USDAModel.Primitive` (14 components) and `USDAModel.StagedArray(offset, count, components, constant)` are built directly by tests, so
    those constructors and the `constant()` accessor must stay.
- **`USDZReader`**: its iterator returns each prim with a `ChunkSplitter`, which has one index per vertex, and then applies the transform with
  `DataChunk.applyTransform()`, which already flips the winding of mirrored prims.
- **Staging** (`internal/core`):
  - `MeshStager` takes polygons with a key and up to `MAX_CORNER_INTS` (4) indices for each corner, triangulates them with `PolygonTriangulator`
    and groups them by key. `IndexedChunkBuilder` builds the chunks. Every array has its own `ChunkStaging`.
  - Missing for USD: float colours, separate opacities, second texture coordinates, one element for the whole mesh, more indices for each
    corner, and arrays that are already in another staging.
  - OFF, VTK, X3D, DXF and COLLADA share these classes and must not change nor get slower.
- **Transform maths**: `TransformOperation` (translation, axis rotation in radians, quaternion with the scalar first, scale, matrix) and
  `Transform4x4` (`multiply`, `invert`) are reused. USD matrices have row vectors, so `matrixOf` already gives column-major order. With column
  vectors, `xformOpOrder = [A, B, C]` is `A * B * C`, and `rotateXYZ` (X first) is `Rz * Ry * Rx`.
- **Precedents**: `OFFReader` (faces with `MeshStager`), `.archive/implementation_plan_97.md`, `.archive/implementation_plan_50.md`.
- **Upstream**: nothing is missing in the irurueta libraries. `pom.xml` does not change.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of the user. Do not
  commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests named
  `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`.
- Do not modify or delete existing test methods or helpers, except the four listed above. If another one seems to need it, stop and report it.
- No public API change and no change in `pom.xml`. Never commit `build-info.properties`.
- Nothing is held in the heap in proportion to the vertices, faces or corners (C5). Counts and offsets are `long`; check every cast to `int`.
- Errors are `GeometryDataException` with the path of the prim and, while parsing, the line.
- Run tests through the `iru-gate-runner` agent, for example `Agent({description: "Run USD transform tests", subagent_type:
  "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"USDATransformTest\"}) and report a compact summary"})`.

### Group 1 — Foundations

Parallelizable: yes — the four tasks edit different files and none uses the result of another

- [x] **Task 1. Let the shared staging hold the data of a USD mesh** _(java)_ — tests in StagedMeshTest (new), MeshStagerTest, IndexedChunkBuilderTest; line/branch coverage StagedMesh 93.9%/100%, MeshStager 98.1%/99.0%, IndexedChunkBuilder 98.8%/96.3%; no new quality findings. Deviation: `useNormals(StagedMesh.CONSTANT)` still throws because an existing test requires it, so constant normals are declared with `borrowNormals`.
  - [x] Task 1.1. In `internal/core/StagedMesh.java` add the slot `CONSTANT = -1` (every corner uses element 0) and the kinds `FLOAT_COLORS`
    (3 floats), `OPACITIES` (1 float) and `SECOND_TEXTURE_COORDINATES` (2 floats) with their getters. `close()` deletes only the stagings that the
    mesh owns; keep the existing constructors.
  - [x] Task 1.2. In `internal/core/MeshStager.java` raise `MAX_CORNER_INTS` to 32, accept `CONSTANT` as a slot, and add methods to declare
    and fill the new kinds. Update the Javadoc that says 1 to 4.
  - [x] Task 1.3. In `MeshStager` add borrowed arrays: declare positions or any other array as already written in a finished `ChunkStaging`,
    with its offset and number of elements. They are not copied, ended nor deleted, and `beginMesh` creates no file for borrowed positions.
    Several arrays can share one staging, whose file access is reopened by each `openFileAccess()`.
  - [x] Task 1.4. `limits()` and `check(...)` ignore `CONSTANT` slots, but a constant array without elements fails.
  - [x] Task 1.5. In `internal/core/IndexedChunkBuilder.java` leave `CONSTANT` out of the tuples and read element 0 for every vertex. Set the
    second texture coordinates, and the float colours with 3 components, or 4 when there are opacities (white if there are only opacities), as
    `ChunkSplitter.setOpacities` does.
  - [x] Task 1.6. Extend `StagedMeshTest`, `MeshStagerTest` and `IndexedChunkBuilderTest`: each new kind, a constant array of each kind, a
    borrowed array with an offset that survives `close()`, two arrays in one staging, more than 4 indices for each corner, and an index out of range.
- [x] **Task 2. Evaluate the transform operations of a prim** _(java)_ — tests in USDATransformTest (100% line, 98.3% branch coverage); no new quality findings.
  - [x] Task 2.1. Create the package-private class `internal/usd/USDATransform.java`: it keeps the operations of a prim by full name and the
    order, received in any order, and gives the local matrix (column-major, `null` if nothing applies) and whether it resets the stack.
  - [x] Task 2.2. Support `translate`, `scale`, `rotateX`, `rotateY`, `rotateZ`, `rotateXYZ`, `rotateXZY`, `rotateYXZ`, `rotateYZX`,
    `rotateZXY`, `rotateZYX` (degrees), `orient` (scalar first) and `transform`, with any suffix (`xformOp:translate:pivot`) and any precision.
  - [x] Task 2.3. Support `!invert!` with `Transform4x4.invert` (an operation without inverse is an error) and `!resetXformStack!` (what comes
    before it in the order is ignored too).
  - [x] Task 2.4. A single `xformOp:transform` gives exactly the values of the file, without multiplying (C2). An operation without value is
    the identity. Operations that are not in the order are ignored. A wrong number of values, a value that is not finite, a zero quaternion, and
    a missing or unknown operation in the order fail, naming the operation. Keep the texts that
    `read_whenTransformIsNotAMatrix_throwsGeometryDataException` checks (`16`, `matrix`, `not finite`).
  - [x] Task 2.5. Add `USDATransformTest`: each operation with values computed by hand, the six rotation orders, a pivot
    (`translate:pivot`, `rotateXYZ`, `!invert!xformOp:translate:pivot`), reset, order before and after the values, and every error.
- [x] **Task 3. Skip long arrays that are not needed** _(java)_ — tests added to USDAParserTest (USDAParser 95.7% line, 93.9% branch coverage); no new quality findings. The handler method is `isArraySkipped(type, name)`; a skipped array is not passed to `attribute(...)`.
  - [x] Task 3.1. In `internal/usd/USDAParser.java` add to `Handler` a default method that tells whether an array that is not numeric is
    skipped (`false` by default), and read those arrays without storing them. Nested values and malformed text are still checked.
  - [x] Task 3.2. Extend `USDAParserTest`: a `bool[]` and a `string[]` over `MAX_IN_MEMORY_ELEMENTS` are skipped, what follows them is read,
    and malformed text inside fails. `parse_whenSmallArrayOverLimit_throwsGeometryDataException` passes unmodified.
- [x] **Task 4. Find the material subset of each face** _(java)_ — tests in USDAFaceSubsetsTest (100% line and branch coverage); no new quality findings.
  - [x] Task 4.1. Create the package-private class `internal/usd/USDAFaceSubsets.java`. It receives, for each subset, where its face indices are
    staged, how many there are and whether they are ascending, and gives the subset of each face when faces are visited in order.
  - [x] Task 4.2. Ascending subsets are read through small windows. The others are first sorted in blocks of limited size, each written to a
    temporary `ChunkStaging`. A heap merges all the cursors, so time is `O(faces * log(cursors))` and memory does not depend on the faces.
    The windows share a total limit when there are many subsets.
  - [x] Task 4.3. A face in several subsets gets the first one in the order of the layer. A face in none gets no subset. `close()` deletes the
    temporary file.
  - [x] Task 4.4. Add `USDAFaceSubsetsTest`: ascending, random (seeded, several blocks), repeated and missing faces, empty subsets, many
    subsets, and no temporary files after `close()`.

### Group 2 — Structure of the layer

Parallelizable: yes — one task

- [x] **Task 5. Accept the new constructs in the scene reader** _(java)_ — implemented in USDAModel, USDASceneReader, USDFormat; tests added to USDASceneReaderTest (USDASceneReader 97.5% line, 89.4% branch coverage, USDAModel 100%); no new Checkstyle/PMD/CPD/SpotBugs findings; full suite 13260 tests, 0 failures; only the four agreed test methods changed. `USDZReader` ignores `Primitive.topology()` until Tasks 6-7.
  - [x] Task 5.1. In `USDAModel.java` add the interpolation and the optional indices to `StagedArray`, and to `Primitive` an optional description
    of the general topology: position of the counts, number of faces, corners and triangles, handedness, and the material subsets. Keep the current
    constructors and `constant()`. The description is `null` on the current path. Add the constants needed to `USDFormat.java`.
  - [x] Task 5.2. In `USDASceneReader.java` stage `faceVertexCounts` of any size, and count corners and triangles. If all the faces are triangles
    they are not used afterwards. Counts and indices are still checked with the same messages (`need 3`, `refers to the vertex 3`).
  - [x] Task 5.3. Accept `vertex`, `varying`, `faceVarying`, `uniform` and `constant` in `FloatSink`, and stage `primvars:<name>:indices`, which can
    come before or after its values. An unknown interpolation fails, naming the array.
  - [x] Task 5.4. In `endGeometry` check each array: elements (or indices, if it is indexed) equal to 1, faces, points or corners for its
    interpolation, and indices in range. For `Points`, `uniform` is one element for the prim and `faceVarying` is one for each point; for curves,
    `uniform` is one for each segment and `faceVarying` one for each point.
  - [x] Task 5.5. Apply the choices on extra primvars that do not fit and on `normal3f[] primvars:normals`.
  - [x] Task 5.6. Read `orientation` and the `GeomSubset` children of a mesh with `elementType = "face"` (the default) and
    `familyName = "materialBind"` that are bound to a material. Other subsets are ignored. Their materials are built like those of prims.
  - [x] Task 5.7. Replace the transform code with `USDATransform`, and make `globalOf` stop at a prim that resets the stack. Skip the arrays
    that are not numeric, except `xformOpOrder`.
  - [x] Task 5.8. Rewrite the four agreed tests to check what is still rejected: wrong length of a `faceVarying` and of a `uniform` array, and an
    unknown interpolation; indices of a primvar out of range or of a wrong length; a negative count, and counts that do not add up to the indices;
    and a missing, unknown and singular inverted operation.
  - [x] Task 5.9. Add tests to `USDASceneReaderTest` for every accepted construct, for a prim that stays on the current path, and for a face index of
    a subset that is out of range.

### Group 3 — General meshes

Parallelizable: yes — one task

- [x] **Task 6. Stage a general prim as polygons** _(java)_ — implemented in USDAMeshStager (new; MeshStager.MAX_CORNER_INTS made public), tests in USDAMeshStagerTest (new, 25 tests; USDAMeshStager 99.4% line, 99.1% branch coverage, MeshStager 98.1%/99.0%); no new Checkstyle/PMD/CPD/SpotBugs findings; full suite 13285 tests, 0 failures.
  - [x] Task 6.1. Create `internal/usd/USDAMeshStager.java` (public only for `USDZReader`): from the model and one `Primitive` it gives a
    `StagedMesh<String>` whose key is the path of the material. Counts, indices and indices of primvars are read in parallel by windows.
  - [x] Task 6.2. Integers of each corner: the point; the number of the corner, if a `faceVarying` array has no indices; the number of the face, if
    a `uniform` array has none; and one for each indexed `faceVarying` or `uniform` array. More than `MAX_CORNER_INTS`, or a number that does not fit
    in an `int`, is an error that names the prim.
  - [x] Task 6.3. Borrow the arrays of the layer. Indexed `vertex` and `varying` arrays are written once, expanded by blocks with
    `StagedGather`, and indexed by the point. Constant arrays use `StagedMesh.CONSTANT`.
  - [x] Task 6.4. Left-handed faces become right-handed: the first corner stays and the others are reversed, with all their indices. Normals are
    not changed. Faces with fewer than 3 corners are skipped, but their corners are counted.
  - [x] Task 6.5. `Points` and curves that need this path are added with `addPoint` and `addLine`.
  - [x] Task 6.6. Add `USDAMeshStagerTest`: quads, a concave polygon, mixed counts, each interpolation with and without indices, both orientations,
    subsets, degenerate faces, points and curves, and temporary files deleted after success and failure.

### Group 4 — Reader

Parallelizable: yes — one task

- [x] **Task 7. Return the chunks of general prims** _(java)_ — implemented in USDZReader (Javadoc also in USDASceneReader), 21 tests added to USDZReaderTest (USDZReader 98.3% line, 95.2% branch coverage; USDASceneReader 97.2%/89.1%); no new Checkstyle/PMD/CPD/SpotBugs findings; full suite 13306 tests, 0 failures, 2 skipped; no public API change. Deviation: lines on the general path are returned with indices.
  - [x] Task 7.1. In the iterator of `USDZReader.java`, stage a general prim when it is reached and return its chunks with `IndexedChunkBuilder`, with
    its name, material, transform and `getEffectiveMaxVerticesInChunk()`. Only the files of one prim exist at a time.
  - [x] Task 7.2. Delete those files when the prim ends, on failure, in `close()` and in `abandonReading()`; `hasTemporaryFiles()` counts them. A
    mesh without triangles is skipped by `hasNext()`. Progress never goes back.
  - [x] Task 7.3. Update the Javadoc of `USDZReader` and `USDASceneReader` with what is read, subdivision surfaces as their control mesh, and
    what is still rejected.
  - [x] Task 7.4. Add tests to `USDZReaderTest` with the expected chunks of AC1: a quad and a pentagon; each interpolation of normals, `st`, `st1`,
    colour, opacity and an extra attribute, with and without indices; two materials by subset; `leftHanded`, also mirrored; a chain of transforms with
    reset; the limit of vertices; `subdivisionScheme = "catmullClark"`; and reading twice, abandoning and failing.
  - [x] Task 7.5. Add a C2 test: a layer written by `USDZWriter` with every kind of data, an extra attribute named `normals` included, uses the
    current path.

### Group 5 — Scene of another tool and measures

Parallelizable: yes — Task 8 adds test files and tests; Task 9 only measures

- [x] **Task 8. Compare a scene of another tool with its glTF export** _(java)_ — added `usd/authored-static-scene.usda`, `gltf/authored-static-scene.gltf`, a row in `gltf-samples.md` and one test in USDZReaderTest (14 triangles, tolerance 1e-5 m); `usdcat` reads the USDA file (exit 0). No reader change; full suite 13307 tests, 0 failures, 2 skipped; no quality findings.
  - [x] Task 8.1. Write by hand `src/test/resources/usd/authored-static-scene.usda`, in the form that Blender exports: Z up, a `metersPerUnit` that
    is not 1, nested `Xform` prims with `translate`, `rotateXYZ` and `scale`, quads, `faceVarying` normals, indexed `faceVarying` `st`, `bool[]` arrays
    and `GeomSubset` materials. Say in a comment that it was written for the tests.
  - [x] Task 8.2. Write the same scene as `src/test/resources/gltf/authored-static-scene.gltf` (Y up, metres). If a test compares the folder with
    `gltf-samples.md`, keep it passing.
  - [x] Task 8.3. Check the USDA file with `usdcat` (installed at `/usr/bin/usdcat`) and report the result. It is not part of the tests.
  - [x] Task 8.4. Add to `USDZReaderTest` a test that reads both files, converts the unit and the up axis with `getMetersPerUnit()` and
    `getUpAxis()`, and compares the triangles by position, with a named tolerance.
- [x] **Task 9. Measure large files** _(java)_ — measured on 2026-12-31 (10 cores, 32 GB, JDK 21, `-Xmx200m`), no code change; details below. Coverage 98.92% line, 95.59% branch; Checkstyle main and test, PMD, CPD, SpotBugs 0; Javadoc of main and test without errors.
  - [x] Task 9.1. In the scratchpad, not in the repository, write a generator and a reader program: at least 4 million quads with `faceVarying`
    normals, indexed `faceVarying` `st`, a `bool[]` for each face and several subsets, with the faces in order and in random order, and the subsets
    ascending and random.
  - [x] Task 9.2. Read them with `-Xmx200m` and record time, peak memory, chunks and triangles. Time must grow linearly: repeat with twice the
    faces. If it does not, or it runs out of memory, fix the cause and measure again.
  - [x] Task 9.3. Read a layer of `USDZWriter` with several million triangles with this branch and with `develop` (use a temporary worktree and remove
    it afterwards). The chunks must be equal and the time similar.
  - [x] Task 9.4. Compare `javap -protected` of the public types of `com.irurueta.geometry.io` with `develop`: no difference is expected.

  Measures of Task 9. Quads with `faceVarying` normals, indexed `faceVarying` `st`, `bool[]` per face and 8 `GeomSubset` materials
  (triangles = 2 x faces; vertices = 4 x faces plus chunk borders):

  | Faces (file) | Face order / subsets | Time | Max RSS | Chunks | Triangles |
  |---|---|---|---|---|---|
  | 4M (0.70 GB) | in order / ascending | 4.5 s | 245 MB | 248 | 8M |
  | 4M | in order / random | 4.7 s | 250 MB | 248 | 8M |
  | 4M | random / ascending | 25.5 s | 233 MB | 248 | 8M |
  | 4M | random / random | 26.0 s | 237 MB | 248 | 8M |
  | 8M (1.42 GB) | in order / ascending | 8.9 s | 246 MB | 496 | 16M |
  | 8M | in order / random | 9.3 s | 255 MB | 496 | 16M |
  | 8M | random / ascending | 56.4 s | 232 MB | 496 | 16M |
  | 8M | random / random | 57.0 s | 247 MB | 496 | 16M |
  | 16M (2.92 GB) | in order / ascending | 17.5 s | 247 MB | 984 | 32M |
  | 16M | random / random | 128 s | 283 MB | 984 | 32M |
  | 32M (5.97 GB) | random / random | 299 s | 282 MB | 1960 | 64M |

  Time is linear with the faces in order. In random order, parsing and staging is linear (21, 42.5 and 86.6 s for 4M, 8M and 16M), but
  building the chunks grows faster (5, 14 and 41 s), so the total per face goes from 6.5 to 9.3 microseconds between 4M and 32M. The likely
  cause (not profiled) is that the points of a chunk fall in more pages of the temporary file as it grows, which is bounded by one read per
  point. `OFFReader` on `develop`, with the same quads in random order, shows the same: 21.4, 46.6 and 98.8 s in total, and 2.6, 7.8 and 22 s
  building chunks. It belongs to the shared `IndexedChunkBuilder` and staging, which were not changed.

  Layers of `USDZWriter` (normals, `st` and colours), branch and `develop`: equal chunk digests. 8M triangles (543 MB): 1.8 to 1.9 s with
  both (5 runs each), 63 chunks, 184-186 MB RSS. 32M triangles (2.26 GB): 7.1 to 7.3 s with both (3 runs each), 261 chunks, 187-191 MB RSS.
  `javap -protected` of the public types of `com.irurueta.geometry.io`: no difference.

### Group 6 — Documentation

Parallelizable: yes — one task

- [x] **Task 10. Update the documentation**
  - [x] Task 10.1. Run `/iru-update-docs`. In `format-usdz.adoc` rewrite what is read and _Limits of the reader_: interpolations, indices, polygons,
    transform operations, handedness, subsets, shared vertices, subdivision surfaces read as their control mesh, and what is still rejected or
    ignored.
  - [x] Task 10.2. Add the entry to `whats-new.adoc` and `CHANGELOG.md`, and fix the texts that say that only the USDA of the writer is read:
    `reference.adoc` (errors, and the measures of Task 9), `index.adoc`, `conversion.adoc` and `README.md` where they apply.
  - [x] Task 10.3. Update the counts of tests and coverage, and the table of irurueta classes, in `CLAUDE.md`.
  - [x] Task 10.4. Build the site (`cd docs && npm run build`) and, if a diagram changed, validate it as `CLAUDE.md` says.
  - [x] Task 10.5. Run the Javadoc build of main and tests as `CLAUDE.md` says, without errors. Check with `git diff develop -- src/test` that the only
    existing test methods that changed are the four agreed ones.
