# Implementation plan — Limit of joints per chunk and joint palettes (#93)

## Task summary

A shader receives the joint matrices as uniforms, and OpenGL ES guarantees few of them, so a skeleton of 100 joints does not
fit. Add to `AnimatableReader` a maximum number of joints per chunk, unlimited by default. With a limit, each skinned chunk has
its own palette (the joints of the skin that it uses), its joint indices refer to that palette, and chunks that would need more
joints are split, as they already are for vertices. The pose gives the matrices of a chunk in the order of its palette. The
types fixed here are reused by #97 (COLLADA), #98 (binary and JSON) and #101 (USDA).

Source: GitHub issue #93
Base branch: develop
Evidence: text; target: pr

Choices made on the user's behalf (challenge them in review):

- **The limit is an option of `AnimatableReader`** (`setMaxJointsInChunk`), next to `setInfluencesPerVertex`, because every
  animated format needs it. That interface has not been released, so adding methods to it breaks nobody.
- **Without a limit the palette is null**, and joint indices refer to the joints of the skin, exactly as today (AC2). **With a
  limit every skinned chunk has a palette**, also one that would have fitted, so that a renderer has one path and uploads
  only the matrices that are used.
- **A palette is an `int[]` of joints of the skin in ascending order.** It is not uploaded to OpenGL ES, so it does not need to be
  `short[]`. Joint indices stay `short[]`, unsigned.
- **Only joints with a weight over 0 are in the palette.** The free places of a vertex have joint 0 and weight 0, and that 0 is
  then position 0 of the palette, whatever its joint is. Otherwise joint 0 would take a place in every palette.
- **Both setters keep the limit valid.** `setMaxJointsInChunk` rejects a value under 3 x influences, and
  `setInfluencesPerVertex` rejects a value that would leave the current limit under it. The minimum does not depend on the type
  of primitive (points and lines need less), because it is set before reading.
- **The new method of the pose is `getChunkJointMatrices(DataChunk, float[], int)`, not an overload of `getJointMatrices`**: the
  existing test `getJointMatrices_whenSkinIsNotOfTheScene_throwsIllegalArgumentException` passes a literal `null`, which would
  no longer compile, and existing tests must pass unmodified.
- **A primitive that fits the limit of vertices is read in the heap and compacted there.** Only when it uses too many joints is it
  staged to disk and divided by `ChunkSplitter`. So the common case does not touch the disk, and there is only one
  implementation of splitting. A primitive that exceeds the joints is read twice.
- **No upstream change**: palettes are a matter of chunks, which `irurueta-geometry` does not have. `pom.xml` does not change.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R8, epic AC6). With a limit of 30 joints and a skeleton of 100, no chunk uses more than 30, and the animated positions are the same as without the limit." | unit tests `ChunkSplitterTest` and `GLTFReaderTest`, with a generated grid and 100 joints | Task 5, Task 7, Task 8.1 | text |
| 2 | "AC2. Without a limit, chunks are the same as before this change." | unit test `GLTFReaderTest`, whole suite with existing tests unmodified | Task 7, Task 8.2, Task 9.1 | text |
| 3 | "AC3. Vertices shared by two chunks with different palettes have the same position in both at several times." | unit test `GLTFReaderTest` | Task 5, Task 8.1 | text |
| 4 | "AC4. A limit below the minimum throws `IllegalArgumentException`." | unit test `GLTFReaderTest` | Task 7.4 | text |
| 5 | "R9. The pose gives the joint matrices of a chunk in the order of its palette, as one contiguous array." | unit tests `ScenePoseTest` and `ChunkSkinnerTest` | Task 3, Task 4 | text |
| 6 | "Splitting keeps memory bounded by the size of a chunk (C5), and works together with the limit of vertices." | unit tests `ChunkSplitterTest` and `GLTFReaderTest` with both limits; measurement with `-Xmx200m` | Task 5, Task 8.3, Task 9.2 | text |
| 7 | "AC-DOC. `animations.adoc` (palettes and the uniform limits of OpenGL ES), `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 10 | none |

## Current code state

- **Model** (`com.irurueta.geometry.io`):
  - `DataChunk` has `skin`, `jointIndices` (`short[]`, unsigned, positions in the joints of the skin), `jointWeights` and
    `influencesPerVertex`. `applyTransform()` removes the first three; `withTransformApplied()` does not copy them.
  - `ScenePose.getJointMatrices(SceneSkin, float[], int)` writes one matrix per joint of the skin, with scratch arrays of the
    instance, and allocates nothing. `isSkinOfScene` and `checkResult` are its helpers.
  - `ChunkSkinner.loadJointMatrices` checks the joints with a weight against `skin.getJointCount()` and asks for all the matrices.
  - `AnimatableReader` is implemented only by `GLTFReader`. It is not in any release.
- **Splitting** (`internal/core/ChunkSplitter.java`): `takeTriangles()` adds whole primitives in order with `addPrimitive()`
  while their new vertices fit; `takeRange()` takes a range of vertices when there are no indices. The attributes, joints and
  weights (`setInfluences`) are read afterwards, in `buildChunk()`, through windows of the only buffer. `takeTriangles()` uses that
  same buffer for the indices, so influences cannot be read into it while primitives are being taken. The staging file is
  opened with `FileAccess` (16 pages of 8 KB). The record `StoredChunk` (16 components) is built by tests and must not change.
- **glTF**: `GLTFReader.GLTFReaderIterator.readPrimitive` reads in the heap (`GLTFPrimitiveReader.read`) if the vertices fit, or
  stages (`stage`) and splits. `place` sets node and skin. `InfluenceSelector` leaves only finite weights of at least 0, adding up to 1.
- **Checks**: `internal/core/ChunkChecks.checkInfluences` checks the joints against the skin, if there is one.
- **Simplifier** (`internal/core/ChunkMesh.java`): `usedJoints(chunk)` gives the joint indices used in ascending order, one extra
  component each. Ties between weights are resolved by that order, so it must be the same in chunks that share a border:
  with palettes it has to be the order of the *skin*, not of the palette. `copyProperties` copies the skin.
- **Tests to reuse**: `GLTFReaderTest.skinnedGridFile` and
  `next_whenSkinnedMeshOverUnsignedShortLimit_sharedVerticesStayTogether`; `ChunkSplitterTest.influencesSplitter`;
  `ScenePoseTest.skinnedScene`; `ChunkMeshTest.skin`.
- **Docs**: `animations.adoc` has a `WARNING` that says that palettes are not there yet and links to #93, and its shader and
  `glUniformMatrix4fv` example use all the joints of the skin.
- **Precedent**: `.archive/implementation_plan_92.md`.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of
  the user. Do not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, at most 7
  parameters, tests named `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from
  `SEED`.
- Do not modify or delete any existing test method or helper: only add.
- No change in `pom.xml`. Never commit `build-info.properties`.
- Methods called for each frame allocate nothing except to report an error (and the array of matrices of `ChunkSkinner`).
- Nothing is held in the heap in proportion to the vertices of the file: only in proportion to those of a chunk.
- Run tests through the `iru-gate-runner` agent, for example
  `Agent({description: "Run DataChunk tests", subagent_type: "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"DataChunkTest\"}) and report a compact summary"})`.

### Group 1 — Palette of a chunk

Parallelizable: yes — it is a single task

- [x] **Task 1. Add the palette to `DataChunk` and check it** _(java)_ — tests in DataChunkTest and ChunkChecksTest (DataChunk 99.0% line / 93.6% branch, ChunkChecks 100% line and branch), no new Checkstyle/PMD/CPD/SpotBugs issues, suite of 11007 tests passing.
  - [x] Task 1.1. In `src/main/java/com/irurueta/geometry/io/DataChunk.java` add, null by default and kept by reference:

    ```java
    public int[] getJointPalette()          // joints of the skin that the joint indices refer to, or null
    public void setJointPalette(int[] newJointPalette)
    public boolean isJointPaletteAvailable()
    public int getJointCount()              // palette length; else joints of the skin; else 0
    ```

    `getJointCount()` is the number of matrices that a shader needs for the chunk. Document that without a palette joint
    indices are positions in the skin, and with one, positions in the palette, whose values are positions in the skin (not
    nodes). Update the Javadoc of the joint indices and of `skin`.
  - [x] Task 1.2. `applyTransform()` also removes the palette, and `withTransformApplied()` does not copy it. Update both Javadocs.
  - [x] Task 1.3. In `internal/core/ChunkChecks.java`, when there is a palette: every joint index must be below its length and, if there
    is a skin, every value of the palette from 0 to `skin.getJointCount() - 1`. Without a palette nothing changes.
  - [x] Task 1.4. Add tests to `DataChunkTest` (defaults, setter, the three cases of `getJointCount()`, both transform methods with and
    without transform) and `ChunkChecksTest` (valid, index out of the palette, index over 32767, value out of the skin, negative
    value, no skin, empty palette).

### Group 2 — Compaction, pose and simplification

Parallelizable: yes — the tasks edit different files and only need Task 1

- [x] **Task 2. Add `JointPalette`** _(java)_ — implemented in `internal/core/JointPalette.java`, tests in `JointPaletteTest` (100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues, suite of 11038 tests passing. Only the class and `compact` are public (`CLAUDE.md`: public only if another package uses it); the other members are package-private.
  - [x] Task 2.1. Create `src/main/java/com/irurueta/geometry/io/internal/core/JointPalette.java`, public final, which holds the joints
    that a chunk uses. It is reused from one chunk to the next, and its memory only depends on the joints:

    ```java
    public JointPalette(int maxJoints)                                   // at least 1
    public boolean add(short[] joints, float[] weights, int offset, int count) // false, and nothing added, if they do not fit
    public void clear()
    public int size()
    public int[] toArray()                                               // joints of the skin in ascending order
    public void remap(short[] joints, float[] weights)                   // skin -> palette; 0 if the weight is not positive
    public static boolean compact(DataChunk chunk, int maxJoints)        // sets palette and new indices in the chunk
    ```

    Only joints with a weight over 0 count. Use a `BitSet` for the members (which gives the ascending order) and an `int[]` for the
    positions of `remap`, grown up to the largest joint. `add` allocates nothing once it has grown. `compact` returns false and
    leaves the chunk as it was if it needs more joints than the limit; the order of the influences of a vertex and the weights
    never change, so skinned positions are bit by bit the same.
  - [x] Task 2.2. Create `JointPaletteTest`: ascending order, repeated joints, joints with weight 0, limit reached exactly and exceeded
    (nothing added), joint 65535, `clear`, `remap` of free places, `compact` that fits and that does not (chunk untouched),
    chunk with a joint without weight over the limit.
- [x] **Task 3. Joint matrices of a chunk in `ScenePose`** _(java)_ — implemented in ScenePose, tests added in ScenePoseTest (ScenePose 100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues, suite of 11038 tests passing.
  - [x] Task 3.1. In `src/main/java/com/irurueta/geometry/io/ScenePose.java` add
    `public void getChunkJointMatrices(final DataChunk chunk, final float[] result, final int offset)`: `chunk.getJointCount()`
    matrices of 16 `float`, one after another in the order of the palette of the chunk or, without one, the same as
    `getJointMatrices(chunk.getSkin(), ...)`. Share the code of one matrix with `getJointMatrices` in a private method.
    `IllegalArgumentException`, with nothing written, if the chunk is null, has no skin or one of another scene, a value of the
    palette is not a joint of the skin, or the matrices do not fit. Allocates nothing. Mention it in the class Javadoc.
  - [x] Task 3.2. Add tests to `ScenePoseTest`: palette in an order other than the skin, each matrix equal to the one of
    `getJointMatrices`; no palette; offset that leaves the rest untouched; each error; no allocation.
- [x] **Task 4. Palettes in `ChunkMesh`** _(java)_ — `ChunkMesh`, `ChunkSimplifier` (Javadoc), `ChunkMeshTest`, `ChunkSimplifierTest` (ChunkMesh 100% line / 99.5% branch, ChunkSimplifier 97.2% / 98.3%), no new Checkstyle/PMD/CPD/SpotBugs issues, suite of 11038 tests passing.
  - [x] Task 4.1. In `internal/core/ChunkMesh.java`, `usedJoints` returns joints of the *skin* in ascending order, translating the indices
    with the palette if there is one, and `packInfluences` looks up the translated joint. `splitInfluences` gives
    `InfluenceSelector` the positions of those joints in the palette as candidates, in the order of the skin, so that ties are
    resolved equally in chunks with different palettes. `copyProperties` copies the palette. The joints used by the result are a
    subset of those of the source, so its limit still holds.
  - [x] Task 4.2. Update the Javadoc of `ChunkMesh` and `ChunkSimplifier`: the palette is kept, and a vertex without positive weights gets
    position 0 of the palette.
  - [x] Task 4.3. Add tests to `ChunkMeshTest` (`split(join(chunks))` with a palette, palette not in ascending order, two chunks with
    different palettes and a tie on their shared vertices that keeps the same joints of the skin in both, inputs not modified)
    and to `ChunkSimplifierTest` (a surface in two chunks with different palettes: same palettes, valid indices, no gaps at
    several poses).

### Group 3 — Splitting and CPU skinning

Parallelizable: yes — the tasks edit different files; they need `JointPalette` (Task 2) and `getChunkJointMatrices` (Task 3)

- [x] **Task 5. Limit the joints in `ChunkSplitter`** _(java)_ — implemented in `ChunkSplitter`, tests added in `ChunkSplitterTest` (full suite: 100% line / 98.9% branch with nested classes), no new Checkstyle/PMD/CPD/SpotBugs issues, suite of 11054 tests passing.
  - [x] Task 5.1. In `internal/core/ChunkSplitter.java` add `public void setMaxJoints(final int newMaxJoints)`. Without calling it, or without
    `setInfluences`, nothing changes: no palette and no extra reading. With it, chunks have a palette and indices that refer to it.
  - [x] Task 5.2. `addPrimitive` reads the joints and weights of the vertices of the primitive that are not yet in the chunk, and calls
    `JointPalette.add` for all of them at once: if they do not fit, the primitive starts the next chunk. Check the vertices first, so
    that nothing is added to the palette for a primitive that is rejected. `takeRange` advances by whole primitives while their
    joints fit, up to the limit of vertices.
  - [x] Task 5.3. Read those influences into a small buffer of their own (not `buffer`, which holds the indices), by blocks of a few
    consecutive vertices, for example 32, keeping the last block, so that ordered faces do not cost one read per vertex and faces
    in random order do not read much more than they need. State the size and the reason in its Javadoc.
  - [x] Task 5.4. In `buildChunk` / `readAdditionalArrays`, call `remap` and set the palette. A primitive that does not fit in an empty chunk
    is a `GeometryDataException` (it must never loop without advancing). Update the class Javadoc.
  - [x] Task 5.5. Add tests to `ChunkSplitterTest`: with and without indices; no chunk over the limit; all primitives present and in order;
    palette and indices translated back give the joints of the file; vertices shared by two chunks; both limits at once, each
    one being the one that divides; joints over 32767; faces in random order; a primitive repeating a vertex; a limit that no
    primitive fits; no limit gives a null palette.
- [x] **Task 6. Palettes in `ChunkSkinner`** _(java)_ — implemented in `ChunkSkinner`, tests added in `ChunkSkinnerTest` (100% line and branch coverage), no new Checkstyle/PMD/CPD/SpotBugs issues, suite of 11054 tests passing.
  - [x] Task 6.1. In `src/main/java/com/irurueta/geometry/io/ChunkSkinner.java`, `loadJointMatrices` uses `chunk.getJointCount()` and
    `pose.getChunkJointMatrices(chunk, ...)`. Update the Javadoc and the message of the error of a joint out of range.
  - [x] Task 6.2. Add tests to `ChunkSkinnerTest`: the same chunk with and without a palette gives exactly the same positions and normals;
    index out of the palette; value of the palette out of the skin; the array of matrices does not grow over the palette.

### Group 4 — Reader

Parallelizable: yes — it is a single task

- [x] **Task 7. Add the limit to `AnimatableReader` and `GLTFReader`** _(java)_ — implemented in AnimatableReader and GLTFReader, tests added in GLTFReaderTest (GLTFReader 98.7% line / 96.4% branch with nested classes, new code fully covered), no new Checkstyle/PMD/CPD/SpotBugs issues, suite of 11072 tests passing (2 skipped). `UNLIMITED_JOINTS` is always accepted, even when 3 x influences exceeds it.
  - [x] Task 7.1. In `AnimatableReader.java` add:

    ```java
    int UNLIMITED_JOINTS = Integer.MAX_VALUE;
    int getMaxJointsInChunk();                                   // UNLIMITED_JOINTS by default
    void setMaxJointsInChunk(int maxJoints) throws LockedException;
    ```

    `setMaxJointsInChunk` throws `IllegalArgumentException` under `3 * getInfluencesPerVertex()`, the joints that one triangle can
    use. Document palettes in the class Javadoc, and in `setInfluencesPerVertex` that it throws the same if the current limit
    would be too small (so for more influences, raise the limit first). Compute the product as `long`.
  - [x] Task 7.2. Implement both in `GLTFReader.java`, with the checks in both setters (`LockedException` first, as today).
  - [x] Task 7.3. In `GLTFReaderIterator.readPrimitive`: with a limit and a skinned chunk read in the heap, call `JointPalette.compact`. If it
    does not fit, drop that chunk, stage the primitive and split it with `setMaxJoints`. When the vertices exceed their limit, also call
    `setMaxJoints`. Without a limit, or for a rigid chunk, the code path is the one of today. Progress still ends at 1 and never goes
    back. Update the class Javadoc and that of the staging file.
  - [x] Task 7.4. Add tests to `GLTFReaderTest`: default; valid value; 3 x influences accepted and one less rejected (AC4); the same with
    influences other than 4; influences that make the limit too small rejected, keeping the old values; locked; temporary files
    deleted after a division because of joints; rigid chunks without palette; ignored in a static reading.

### Group 5 — Acceptance tests

Parallelizable: yes — it is a single task

- [x] **Task 8. Prove the acceptance criteria from files** _(java)_ — tests added in GLTFReaderTest (AC1, AC2, AC3 and both limits, faces in order and shuffled); no main-code defect found; suite of 11078 tests passing (2 skipped), coverage 98.77% line / 94.91% branch (GLTFReader 98.7% / 96.4%, ChunkSplitter 100% / 98.9%), no Checkstyle/PMD/CPD/SpotBugs issues, Javadoc without errors.
  - [x] Task 8.1. `GLTFReaderTest`: a new helper writes a skinned grid with a chain of 100 animated joints, 4 influences per vertex that
    change along the grid, and faces in order or shuffled. With a limit of 30: every palette has at most 30 joints, there are at least
    two different palettes, every triangle is there once, and at several times the positions of every vertex computed with
    `ChunkSkinner` are exactly those of the reading without a limit (AC1), and those of vertices shared by two chunks are the same
    in both (AC3). Repeat the maths of a shader using only the public API and `getChunkJointMatrices`.
  - [x] Task 8.2. Without a limit, the same file gives chunks with a null palette and the same arrays as the file says (AC2).
  - [x] Task 8.3. Limit of joints together with a small limit of vertices: both hold in every chunk, with the same positions.

### Group 6 — Verification

Parallelizable: yes — it is a single task

- [x] **Task 9. Check compatibility, memory and speed** _(java)_
  - [x] Task 9.1. Whole build and suite, `git diff develop -- src/test` with only additions, and `javap -protected` of the public types
    against `develop` with only additions.

    Result: `mvn clean install` succeeds with 11078 tests, 0 failures, 2 skipped; 98.77% line (37715/38183) and 94.91%
    branch (20761/21875) coverage. `git diff develop -- src/test` has no removed line. `javap -protected` differs from
    `develop` only in additions: `AnimatableReader` (`UNLIMITED_JOINTS`, `getMaxJointsInChunk`,
    `setMaxJointsInChunk`), `GLTFReader` (the two methods), `DataChunk` (`getJointPalette`, `setJointPalette`,
    `isJointPaletteAvailable`, `getJointCount`) and `ScenePose.getChunkJointMatrices`.
  - [x] Task 9.2. With files generated in the scratchpad (never in the repository) and `-Xmx200m`: time and memory of an animated reading of
    a skinned mesh of several million vertices and 100 joints, without a limit (against `develop`) and with a limit of 30, with
    faces in order and in random order. In random order chunks can be very small, because each new triangle brings new joints:
    record how many there are. Keep the figures for the documentation.

    Method: GLB files generated in the scratchpad. A square grid of 2000 x 2000 vertices (4,000,000 vertices, 7,996,002
    triangles, 272 MB) with positions, normals, `uint32` indices and 4 influences per vertex, and 100 joints on a lattice
    over the surface: each vertex has the 4 joints around it with bilinear weights. Two lattices: 10 x 10 (a full row of
    faces uses 20 joints, so with faces in order a limit of 30 does not divide) and 20 x 5 (a full row uses 40, so it
    does). JDK 21, `-Xmx200m`, `setMaxVerticesInChunk(65535)` (by default `GLTFReader` has no limit of vertices and the
    file does not fit in that heap, on `develop` either), time of `read()` plus iteration of all chunks. `develop` is a
    `git archive` export compiled in the scratchpad. "Heap" is the sum of the peaks of the heap pools. No run failed
    once the limit of vertices was set.

    | Faces, lattice | Reading | Time | Chunks | Triangles per chunk, average / min | Heap / max RSS, MB |
    |---|---|---|---|---|---|
    | in order, 10 x 10 | `develop`, no limit | 0.85 s | 63 | 126857 / 117601 | 98 / 427 |
    | in order, 10 x 10 | branch, no limit | 0.85 s | 63 | 126857 / 117601 | 98 / 427 |
    | in order, 10 x 10 | branch, limit 30 | 0.99 s | 63 | 126857 / 117601 | 98 / 431 |
    | in order, 20 x 5 | `develop`, no limit | 0.86 s | 63 | 126857 / 117601 | 98 / 427 |
    | in order, 20 x 5 | branch, no limit | 0.84 s | 63 | 126857 / 117601 | 98 / 426 |
    | in order, 20 x 5 | branch, limit 30 | 1.35 s | 3002 | 2662 / 1054 | 121 / 463 |
    | random, 10 x 10 | `develop`, no limit | 13.6-14.0 s | 364 | 21956 / 7649 | 142 / 497 |
    | random, 10 x 10 | branch, no limit | 13.4-13.9 s | 364 | 21956 / 7649 | 141 / 493 |
    | random, 10 x 10 | branch, limit 30 | 113 s | 923335 | 8.7 / 5 | 128 / 464 |
    | random, 20 x 5 | `develop`, no limit | 11.8-13.2 s | 364 | 21956 / 7649 | 141 / 494 |
    | random, 20 x 5 | branch, no limit | 11.6-14.5 s | 364 | 21956 / 7649 | 142 / 498 |
    | random, 20 x 5 | branch, limit 30 | 117-130 s | 920789 | 8.7 / 6 | 128 / 469 |

    - Over 2 GB (5700 x 5700, 32,490,000 vertices, 64,957,202 triangles, 2.2 GB, lattice 20 x 5, in order): without a
      limit of joints, median of 8 alternated runs 5.95 s on `develop` and 6.12 s on the branch (best 5.56 and 5.63 s;
      loaded machine), 543 chunks, heap 98 MB; with limit 30, 15.5-16.3 s, 8552 chunks of 7596 triangles on average
      (min 3000), heap 126 MB. The max RSS of about 2.3 GB in all of them is the mapped file (footprint 150-180 MB).
      Random order was not run at this size (extrapolated from the 4M runs, about 15 minutes with the limit).
    - Vertices returned: in order, 20 x 5, limit 30 gives 8,000,004 instead of 4,124,000, because each chunk is at most
      one row of quads of the grid. In random order, 23.98M with the limit and 23.81M without it.
    - Random order with the limit grows linearly: 0.13M, 0.50M and 2.0M triangles take 1.2, 5.6 and 27.8 s (15934,
      58300 and 229521 chunks). About 120 us per chunk, almost all reading single vertices from the temporary file
      (`FileAccess` pages). On the 2.0M file, `develop` with `setMaxVerticesInChunk(26)` (chunks of about the same size)
      takes 16.9 s for 249494 chunks, so most of the cost of tiny chunks is that of the existing splitter; the rest is
      the reading of influences to decide where a chunk ends.
    - The geometry is the same: an order-independent checksum of position, joint of the skin and weight of every
      triangle corner is equal for `develop`, the branch without a limit and the branch with limit 30 (in order, both
      lattices, and random, 20 x 5).
    - For the documentation: the limit is cheap when faces are spatially coherent; in random order it gives hundreds of
      thousands of draw calls of under 10 triangles, so such a mesh should be reordered first. The limit of joints does
      not bound memory by itself: set the limit of vertices too.
  - [x] Task 9.3. Checkstyle (main and test), PMD, CPD and SpotBugs at 0, and Javadoc of main and tests without errors, with the commands of
    `CLAUDE.md`. Update in `CLAUDE.md` the number of tests and the coverage.

    Result: Checkstyle (main and test), PMD, CPD and SpotBugs have 0 findings, and the Javadoc of main and tests has no
    errors. `CLAUDE.md` updated with 11078 tests, 98.77% line and 94.91% branch coverage.

### Group 7 — Documentation

Parallelizable: yes — it is a single task

- [x] **Task 10. Update the documentation (AC-DOC)** — `animations.adoc`, `whats-new.adoc`, `format-gltf.adoc`, `simplification.adoc`, `index.adoc`, `CHANGELOG.md` and `README.md` updated; Java examples compile against the public API; Antora build without warnings; 7 Mermaid diagrams valid. No documentation MCP used.
  - [x] Task 10.1. Run `/iru-update-docs` for:
    - `docs/modules/ROOT/pages/animations.adoc`: a section on palettes (what they are, `setMaxJointsInChunk`, the minimum, null
      without a limit, splitting together with vertices, more chunks and more draw calls); the uniform limits of OpenGL ES (128
      vectors in 2.0 and 256 in 3.0, 4 for each `mat4`, or 3 if only the rows of an affine matrix are sent, and what is left
      after the other uniforms) and how to choose the limit from `GL_MAX_VERTEX_UNIFORM_VECTORS`; `getChunkJointMatrices` and
      `chunk.getJointCount()` in the shader example, the table of `DataChunk`, the class diagram and the complete example. Replace the
      `WARNING` that links to #93. Add the figures of Task 9.2 and the advice about faces in random order.
    - `docs/modules/ROOT/pages/whats-new.adoc`; and, where they describe skins, `format-gltf.adoc`, `simplification.adoc`,
      `index.adoc`, `CHANGELOG.md` and `README.md`.
  - [x] Task 10.2. Build the site (`cd docs && npm run build`) without warnings, and validate the Mermaid diagrams with the commands of
    `CLAUDE.md`, restoring `node_modules/.package-lock.json` afterwards.
