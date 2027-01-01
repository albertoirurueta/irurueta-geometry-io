# Implementation plan — Vertex animations in memory or from disk (#102)

## Task summary

`USDZReader`, in animated reading, reads the time samples of `points` and `normals` of USDA geometry as *vertex animations*: the position (and normal) of every
point at each frame. They are held in the heap when they fit in a configurable limit. Otherwise they are played from a temporary file through a cache of bounded
size, with the same results. The scene owns them, so `Scene` becomes closeable. A CPU utility gives the positions and normals of a chunk at a time.

Source: GitHub issue #102
Base branch: develop
Evidence: gif,text; target: pr
Evidence captures: /var/folders/pk/c9h_ys5j7n9djfd4c18pbnhm0000gn/T//iru-evidence-102.4c7qGb

Choices made on the user's behalf (challenge them in review):

- **Frames are kept once for each mesh, in the order of its points**, and each chunk has the number of the point of each of its vertices. So frames are not
  duplicated by deduplication or splitting, pieces of a mesh cannot have gaps, and the size is known before loading anything.
- **The memory limit is for the whole scene**, not for each animation: many small ones could fill the heap too. Animations are loaded in the order of the file while
  the sum of their sizes fits in the limit; the others stay on disk. `VertexAnimation.isInMemory()` tells which one is in use.
- **Defaults depend on the heap**: the limit is a quarter of `Runtime.maxMemory()` and the cache a sixteenth, at least one page. Both are set in `USDZReader`, the only
  reader with vertex animations, so `AnimatableReader` does not change.
- **The cache has pages of the file, not whole frames.** A frame of a mesh of millions of vertices can be larger than the cache, and pages are shared by all chunks.
  When the cache can hold more frames than the two in use, a miss also loads the same page of the next frames (wrapping to the first one, for loops).
- **Held or linear is chosen when evaluating**, because in USD it is a setting of the stage and not of the file. Linear is the default, as in USD.
- **`Scene.close()` ends the use of its vertex animations, in memory or not**, so an application behaves the same in both cases. The rest of the scene still works.
  A reader never closes a scene that it has returned. `deleteOnExit` is a safety net for a scene that is never closed.
- **An I/O error while playing is an `UncheckedIOException`**, so that the loop of a renderer that plays from memory needs no `catch`.
- **Static reading** uses the default value, or the earliest sample if there is none, as #101 decided for the other attributes. Today it fails.
- **`Points` and `BasisCurves` are read as `Mesh`** when their number of points does not change: they share the code.
- **What fails** with a `GeometryDataException` that names the prim, only in animated reading: samples with different numbers of elements, a blocked sample (`None`),
  and a vertex animation in a mesh that also has a skin or blend shapes. `primvars:normals.timeSamples`, topology and other primvars are still rejected in both.
- **Normals are not computed**: if only points are animated, normals stay as they are. `primvars:normals` wins over `normals` and its samples, as today.
- **Simplified chunks lose their vertex animation**, because their vertices are not points of the mesh any more. It is documented.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R24, epic AC13). A USDA file with a vertex animation is loaded in memory with the default limit and reads nothing from disk while playing." | unit test `USDZReaderTest`: `isInMemory()` is true and no temporary file exists while playing | Task 2, Task 7, Task 8, Task 9.2 | gif |
| 2 | "AC2 (R24). With a limit smaller than the animation, it is read from disk, the cache does not exceed its size, and the positions are the same as in memory, playing forwards, looping and jumping to any time, also after closing the reader." | unit tests `VertexFrameStoreTest` and `USDZReaderTest`, exact comparison with the reading in memory | Task 2, Task 3, Task 8, Task 9.3 | text |
| 3 | "AC3 (R24). Closing the scene deletes any temporary file, and nothing is written under `src/test`." | unit tests `SceneTest` and `USDZReaderTest`; `git status` after the full test run | Task 1, Task 8, Task 9.4, Task 10.3 | text |
| 4 | "AC4. A mesh of more than 65535 vertices with a vertex animation gives chunks without gaps at several times." | unit test `USDZReaderTest` with a generated grid, in both modes | Task 4, Task 9.5 | text |
| 5 | derived (R18): points and normals have the expected values at, between and outside samples, held and linear. | unit tests `ChunkVertexAnimatorTest` and `USDZReaderTest`, values computed by hand | Task 3, Task 6, Task 9.1 | gif |
| 6 | derived (R15, R21): evaluation allocates no memory, and every writer reports `VERTEX_ANIMATIONS`. | unit tests `ChunkVertexAnimatorTest` (allocated bytes of the thread) and tests of the writers | Task 3, Task 5 | text |
| 7 | "AC-DOC. `animations.adoc` (vertex animations, the memory limit, closing the scene), `format-usdz.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build and Mermaid validation | Task 12 | none |

## Current code state

- **USD reading** (`internal/usd`):
  - `USDASceneReader.geometrySamples` returns `null` (rejected) for `GEOMETRY_ATTRIBUTES`, which has `points` and `normals`. `floats(...)` stages an array in the only
    `ChunkStaging` of the layer with a `FloatSink`. `sampleAt` gathers the range of times. `endGeometry` checks and resolves the arrays of a prim.
  - `USDAParser.TimeSampleSink` streams the numbers of each sample, so a frame is never in the heap while it is parsed. Metadata of an attribute without value arrives in
    `attribute(...)` with a `null` value, which is how `usdcat` writes the interpolation of `normals` if it only has samples.
  - `USDASceneBuilder` builds the scene and one `USDAModel.Binding(node, deformation)` for each primitive. `USDATimeline` gives seconds and the duration.
  - `USDZReader.startReading` builds the model and the scene. A prim with a `StagedDeformation` always uses `USDAMeshStager.stageAny` and `IndexedChunkBuilder`.
- **Chunks** (`internal/core`): `IndexedChunkBuilder.elementsOf(array)` gives the element of each array that each vertex of the chunk uses, for any interpolation.
- **Model** (`io`): `Scene` is immutable, documented as shareable by threads, and owns nothing. `Animation` allows an empty list of channels with a duration.
  `DataChunk.applyTransform`, `withTransformApplied` and `withoutSceneReferences` remove what refers to the scene. `ChunkMorpher` is the model for a CPU utility.
- **Writers**: `GeometryFeature.VERTEX_ANIMATIONS` exists and nobody reports it. `GeometryWriter.reportLostScene` is only called if the writer does not hold scenes, so
  `BinaryWriter` (v3), `JsonWriter` (v2) and `GLTFWriter` need their own report. `RestPoseChunkIterator` reports what chunks have and the scene did not declare.
- **Tests that state the old behaviour** and have to change: `USDASceneReaderTest.read_whenUnsupportedConstruct_throwsGeometryDataException` and
  `read_whenSamplesAreNotSupported_failsInBothReadings`, and `USDZReaderTest.next_whenFeatureIsUnsupported_failsNamingItAndItsPrim`.
- **Unreleased API**: the animation types are new in 1.8.0-SNAPSHOT, so `Scene` can implement `AutoCloseable` without breaking a published version.
- **Precedents**: `.archive/implementation_plan_101.md` (samples, times, evidence) and `_94.md` (data of each vertex through the builder).
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of the user. Do not commit, edit or delete them.

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests named
  `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`, temporary files with `@TempDir`.
- Only change existing tests in the lines that state that samples of `points` and `normals` are rejected (Task 6.6 and Task 8.5). If another one seems to need it, stop and report it.
- No change in `pom.xml` and no new dependency. Never commit `build-info.properties`. No threads (C4).
- Sizes, offsets and numbers of points are `long`; check every cast to `int`. Only the limit of memory allows data in the heap in proportion to the mesh.
- Run tests through the `iru-gate-runner` agent, for example `Agent({description: "Run scene tests", subagent_type: "iru-gate-runner",
  prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"SceneTest\"}) and report a compact summary"})`.

### Group 1 — Model

Parallelizable: yes — one task

- [x] **Task 1. Add vertex animations to the scene and to chunks** _(java)_ — tests in VertexAnimationTest, VertexAnimationBindingTest, SceneTest and DataChunkTest; 13673 tests pass. Line/branch coverage: VertexAnimation 100%/97.7%, VertexAnimationBinding 100%/100%, Scene 100%/100%, DataChunk 99.2%/94.1%. No new Checkstyle (main and test), PMD, CPD or SpotBugs issues; Javadoc build passes.
  - [x] Task 1.1. Create the public interface `VertexFrames` in `io`, the source of the values of the frames, so that `internal` classes and applications can provide them:

    ```java
    public interface VertexFrames extends AutoCloseable {
        int getFrameCount();
        long getElementCount();     // points, or normals
        boolean isInMemory();
        // x, y, z of elements[i] at 3 * i of result; order has the positions of elements sorted by element, or is null
        void read(int frame, int[] elements, int[] order, float[] result);
        @Override void close();     // idempotent; read fails afterwards with IllegalStateException
    }
    ```

  - [x] Task 1.2. Create the public final class `VertexAnimation`: name, times in seconds and `VertexFrames` of the positions, and optionally of the normals with their own times. Either can be
    missing, not both. Times are finite and strictly ascending, one for each frame. It has `isInMemory()`, true only if all its frames are, the getters of times and counts, and a package-private `close()`.
  - [x] Task 1.3. Create the public final class `VertexAnimationBinding`: the `VertexAnimation` of a chunk, the element of the positions of each vertex and, if normals are animated, that of its normals.
    Arrays are kept by reference, as in `MorphTarget`. Check their range. If the animation is not in memory, compute the sorted orders once here.
  - [x] Task 1.4. In `Scene` add `getVertexAnimations()` and `Builder.addVertexAnimation(...)`, and implement `AutoCloseable` with a `close()` without checked exceptions, idempotent, that closes every vertex animation.
    Update the Javadoc of the class: who closes it, and what still works afterwards.
  - [x] Task 1.5. In `DataChunk` add `getVertexAnimation()`, `setVertexAnimation(VertexAnimationBinding)` and `isVertexAnimationAvailable()`. `applyTransform()`, `withTransformApplied()` and
    `withoutSceneReferences()` remove it, as the morph targets.
  - [x] Task 1.6. Add `VertexAnimationTest` and `VertexAnimationBindingTest`, and extend `SceneTest` and `DataChunkTest`: each error, closing twice, a scene without vertex animations, and every method that removes the binding.

### Group 2 — Pieces

Parallelizable: yes — the four tasks edit different files and only use the types of Group 1

- [x] **Task 2. Keep frames in the heap or in a file with a bounded cache** _(java)_ — tests in HeapVertexFramesTest, VertexFrameStoreTest and StagedVertexFramesTest; line/branch coverage: HeapVertexFrames 100%/100%, VertexFrameStore 97.4%/98.3%, StagedVertexFrames 100%/100%. No new Checkstyle, PMD, CPD or SpotBugs issues. A `StagedVertexFrames` releases its reference to the store when closed, and the last one deletes the file. Full suite: 13767 tests pass.
  - [x] Task 2.1. Create `internal/core/HeapVertexFrames.java`: one `float[]` for each frame. `close()` releases them.
  - [x] Task 2.2. Create `internal/core/VertexFrameStore.java`, which owns the temporary file of a `ChunkStaging` and one cache for all its frames. Pages have 65532 bytes, a multiple of the 12 bytes of an element, and all
    frames start at a multiple of 12, so no element is in two pages. Buffers are created when first used, never more than the size of the cache allows, and are reused.
  - [x] Task 2.3. Replace the least recently used page without creating objects when reading: chained hash and linked list on `int[]` and `long[]` (`LinkedHashMap` would box its keys). Synchronise each access to a page, because a scene can be
    shared by threads. Read with `RandomAccessFile`, not with a `FileChannel`, which an interrupted thread would close.
  - [x] Task 2.4. Create `internal/core/StagedVertexFrames.java`: the offset of each frame in the store. It visits elements in the given order, so each page is asked for once even if the cache is smaller than the frame.
  - [x] Task 2.5. Read ahead: if the cache can hold `n` whole frames of all the animations on disk, a miss also loads the same page of the next `min(4, n - 2)` frames of the same animation, after the last one from the first one. Nothing is read ahead if `n` is less than 3.
  - [x] Task 2.6. `close()` closes and deletes the file, also if it is called twice. Mark the file with `deleteOnExit` when the store is created.
  - [x] Task 2.7. Add `HeapVertexFramesTest`, `VertexFrameStoreTest` and `StagedVertexFramesTest`: same values as the heap in random order, a cache of one page, allocated bytes never over the limit, number of reads of the file when playing forwards, looping and
    jumping (package-private counters), several threads, offsets over 2 GB (sparse file), a truncated file, and use after closing.
- [x] **Task 3. Evaluate a chunk at a time** _(java)_ — tests in ChunkVertexAnimatorTest; line/branch coverage 100%/98.4%. No new Checkstyle, PMD, CPD or SpotBugs issues. Full suite: 13767 tests pass.
  - [x] Task 3.1. Create the public final class `ChunkVertexAnimator` in `io`, as `ChunkMorpher`:

    ```java
    void setInterpolation(AnimationChannel.Interpolation interpolation);   // LINEAR by default, or STEP
    void animate(DataChunk chunk, double time, float[] positions, int positionsOffset, float[] normals, int normalsOffset);
    ```

  - [x] Task 3.2. Times before the first frame or after the last one give that frame. Positions are interpolated in `double` and rounded once, with the same code in both modes, so results are identical. Interpolated normals are normalised. What is not
    animated is copied from the chunk. Look first for a suitable method of `GeometryInterpolator`, and state the reason in the Javadoc if it is not used.
  - [x] Task 3.3. Results are in the space of the mesh, so the renderer applies the matrix of the node. Arguments are checked before writing anything. The only memory that it allocates is a buffer that only grows.
  - [x] Task 3.4. Add `ChunkVertexAnimatorTest`: values computed by hand at, between and outside frames, `STEP` and `LINEAR`, one frame, different times of positions and normals, offsets, each error, and no bytes allocated by the thread after the first call
    (`com.sun.management.ThreadMXBean`).
- [x] **Task 4. Give chunks their points** _(java)_ — tests in IndexedChunkBuilderTest; line/branch coverage: StagedDeformation 100%/100%, IndexedChunkBuilder 98.8%/96.7%. No new quality issues. The builder rejects an animation with normals for a mesh without normals, so Task 7 must not add normal frames then. Full suite: 13767 tests pass.
  - [x] Task 4.1. In `internal/core/StagedDeformation.java` add the `VertexAnimation`, or null, and keep the current constructor.
  - [x] Task 4.2. In `internal/core/IndexedChunkBuilder.java` create the `VertexAnimationBinding` of each chunk from `elementsOf` of the positions and, if the animation has normals, of the normals.
  - [x] Task 4.3. Extend `IndexedChunkBuilderTest`: normals by vertex, corner, face and constant, points and lines, a mesh divided in several chunks, vertices at the same place that are different points, and results without animation that do not change.
- [x] **Task 5. Report vertex animations as lost** _(java)_ — tests in the writer, RestPoseChunkIterator, ChunkSimplifier and GLTFAnimationWriter tests; coverage of the changed classes at least 97% line and 95% branch. No new quality issues. glTF leaves out an animation without channels without reporting it only if the scene has vertex animations. Full suite: 13767 tests pass.
  - [x] Task 5.1. In `GeometryWriter.java` report `VERTEX_ANIMATIONS` if the scene has any, whether the writer holds scenes or not. In `RestPoseChunkIterator.java` report it for a chunk that has one.
  - [x] Task 5.2. Check what `GLTFWriter`, `BinaryWriter` and `JsonWriter` do with an `Animation` without channels, which is what a file with only vertex animations gives: glTF must leave it out, as a valid file needs channels, without reporting `ANIMATIONS`. Binary and JSON keep it.
  - [x] Task 5.3. State in the Javadoc of `ChunkSimplifier` and `GeometryFeature` what happens to vertex animations. Correct the text of `GeometryFeature` only if it is not accurate.
  - [x] Task 5.4. Extend the tests of `GeometryWriter`, the three writers that hold scenes, one that does not, and `ChunkSimplifier`: the feature is reported, the strict mode fails, and the chunks written are those of the rest pose.

### Group 3 — Parsing

Parallelizable: yes — one task

- [x] **Task 6. Read the samples of points and normals** _(java)_ — implemented (USDAFrames, USDASceneReader, USDAModel, USDAPrim), tests in USDASceneReaderTest. Line/branch coverage: USDAFrames 96.9%/97.7%, USDASceneReader 98.9%/93.6%, USDAModel 100%/100%, USDAPrim 100%/100%. No new Checkstyle (main and test), PMD, CPD or SpotBugs issues; Javadoc build passes. Full suite: 13785 tests pass (2 skipped). Errors of samples are thrown when the prim ends, so that only samples that are used can fail.
  - [x] Task 6.1. In `USDASceneReader.java` accept `points` and `normals` in `geometrySamples`, with the types and checks of `floats(...)`. Other geometry attributes are still rejected.
  - [x] Task 6.2. Add a sink that writes every sample, as it arrives, in a second `ChunkStaging` only for frames, and keeps in the heap the time, offset and count of each one. Samples can be in any order; the last one wins if a time is repeated. Call `sampleAt` for each one.
  - [x] Task 6.3. If there is no default value, write the earliest sample also in the staging of the layer and use it as the value of the attribute, in both readings. A static reading stages nothing else, and skips the samples if the default value came before.
  - [x] Task 6.4. Keep the interpolation that `normals` declares without a value, or after its samples.
  - [x] Task 6.5. In `USDAModel` keep the staging of the frames, which `close()` deletes unless it was handed over, and in `USDAPrim` the frames of its points and normals. When the prim ends, check in animated reading that every sample has as many elements as the value of the attribute. Empty dictionaries count as no samples.
  - [x] Task 6.6. Extend `USDASceneReaderTest`, and change in it the lines that expect `points` and `normals` to be rejected: with and without default, before and after it, unsorted and repeated times, normals of each interpolation, `primvars:normals` next to `normals`, each
    error, static readings that ignore errors of samples they do not use, and no temporary files after `close()` or a failure.

### Group 4 — Scene and reader

Parallelizable: no — Task 8 uses the limits that Task 7 adds to the builder

- [x] **Task 7. Build the vertex animations of the scene** _(java)_ — implemented (USDASceneBuilder), tests added in USDASceneBuilderTest. Line/branch coverage: USDASceneBuilder 99.5%/97.6%. No new Checkstyle (main and test), PMD, CPD or SpotBugs issues; Javadoc build passes. Full suite: 13821 tests pass (2 skipped).
  - [x] Task 7.1. In `USDASceneBuilder.java` add a `build` with the limit of memory and the size of the cache. Compute the size of each animation (elements × 12 × frames, positions and normals) before loading it, with exact arithmetic. Load it if it fits in what is left of the limit and
    each frame fits in an array; otherwise leave it in the file.
  - [x] Task 7.2. Delete the file of the frames if no animation stays in it. Otherwise hand it over to a `VertexFrameStore`.
  - [x] Task 7.3. Add a `VertexAnimation` for each prim with frames, named as its node, with times in seconds, and put it in the `StagedDeformation` of its primitive. Fail if the prim also has a skin or blend shapes, naming it.
  - [x] Task 7.4. A layer with only vertex animations has an `Animation` without channels, so that the application knows the duration.
  - [x] Task 7.5. Extend `USDASceneBuilderTest`: limit equal to the size, one byte less, 0, several animations of which only some fit, duration, seconds, each error, and files deleted after each of them.
- [x] **Task 8. Add the settings to `USDZReader`** _(java)_ — implemented (USDZReader, AnimatableReader, USDASceneReader, USDAParser), tests in USDZReaderTest. Line/branch coverage: USDZReader 98.3%/96.6%, USDASceneReader 98.9%/93.6%, USDAParser 96.6%/95.7%. No new quality issues; Javadoc build passes. Full suite: 13821 tests pass (2 skipped).
  - [x] Task 8.1. Add `getMaxVertexAnimationMemory()`, `setMaxVertexAnimationMemory(long)` (0 to always read from disk), `getVertexAnimationCacheSize()` and `setVertexAnimationCacheSize(long)` (at least one page, in a public constant). They fail with `LockedException` while reading and with
    `IllegalArgumentException` for a wrong value. The defaults are those of the Task summary.
  - [x] Task 8.2. Close the scene that was being built if `read()` fails. Once it is returned, the reader never closes it: not in `close()`, in the next `read()`, in `setAnimationEnabled(false)` or in `abandonReading()`.
  - [x] Task 8.3. Chunks are in the coordinates of the mesh at the default value, or the earliest sample, with their bounding box.
  - [x] Task 8.4. Update the Javadoc of `USDZReader`, `USDASceneReader`, `USDAParser` and `AnimatableReader`, including who closes the scene and that vertex animations cannot be done with a skinning shader.
  - [x] Task 8.5. Extend `USDZReaderTest`: settings and their errors, static reading, a USDZ package, failures and temporary files. Change the lines that expect `points` and `normals` to be rejected.

### Group 5 — Acceptance

Parallelizable: yes — one task

- [x] **Task 9. Prove the acceptance criteria** _(java)_ — tests in USDZReaderTest and fixture authored-vertex-animation.usda (`usdcat` and `usdchecker` pass). No production code changed. Line/branch coverage: USDZReader 98.3%/96.6%, ChunkVertexAnimator 100%/98.4%. No Checkstyle (main and test), PMD, CPD or SpotBugs issues; Javadoc build passes. Full suite: 13837 tests pass (2 skipped).
  - [x] Task 9.1. Write by hand `src/test/resources/usd/authored-vertex-animation.usda`: a mesh with polygons and normals by corner with their own times, an animated node, a `startTimeCode` that is not 0 and a rate that is not 24. Check it with `usdcat` and `usdchecker`, which are not
    part of the tests. Compare positions and normals with values computed by hand at, between and outside samples, held and linear.
  - [x] Task 9.2. AC1: with the default limit every animation is in memory, and no temporary file exists while it plays, so nothing can be read from disk.
  - [x] Task 9.3. AC2: with a smaller limit, the results are exactly those in memory playing forwards, in a loop (`PlaybackMode.LOOP`) and at random times from `SEED`, before and after closing the reader, with a cache that holds all, some frames, and one page.
  - [x] Task 9.4. AC3: the temporary file exists until the scene is closed and not afterwards, also if the reading was abandoned, failed or read another file.
  - [x] Task 9.5. AC4: a generated grid of more than 65535 vertices, with faces in order and in random order, gives several chunks. The vertices that are the same point have equal positions in all of them at several times, and every point moves as expected, in both modes.

### Group 6 — Verification and documentation

Parallelizable: no — the documentation has the results of the measures

- [x] **Task 10. Measure and check the whole project** _(java)_
  - [x] Task 10.1. In the scratchpad, not in the repository, compare with `develop` (a temporary worktree, removed afterwards) a static USDA layer over 2 GB with `-Xmx200m`: equal chunks and similar time. Done: 2.24 GB, 29.4 M chunk vertices, equal hash; 17.8/21.4 s on develop, 17.6/19.1 s here.
  - [x] Task 10.2. Measure with `-Xmx200m` a vertex animation that does not fit in the heap, with faces in order and in random order, and with twice the vertices: time and peak heap of the reading, and time of each frame playing forwards and jumping, for several sizes of the cache. Compare with
    the heap. Fix the cause of any time that is not close to linear. Done: reading is linear, and so is playing with faces in order or with a cache that holds the two frames in use. With faces in random order and a smaller cache, every chunk reads every page of both
    frames, so the time of a frame is quadratic (1 M to 2 M points: 249 to 806-900 ms with one page, 277 to 955 ms with 12.5 MB; 107 to 262 ms with 100 MB; 80 to 184 ms in memory). Not fixed: the user accepted it as a documented limit (`animations.adoc` and the Javadoc of
    `USDZReader.setVertexAnimationCacheSize`), with a follow-up issue for a fix.
  - [x] Task 10.3. Run the full build, Checkstyle (main and test), PMD, CPD, SpotBugs and the Javadoc commands of `CLAUDE.md`. All baselines stay at 0, and `git status` shows nothing new under `src/test`. Compare `javap -protected` of the public types with `develop`: only additions. Done: 13837 tests, 0 failures, 2 skipped, 98.95% line and 95.71% branch; all tools 0; Javadoc builds; only additions (`Scene` also implements `AutoCloseable`).
  - [x] Task 10.4. Check with `git diff develop -- src/test` that only the announced lines of existing tests changed. Update in `CLAUDE.md` the counts of tests, the coverage, the description of USD and the table of irurueta classes. Done.
- [x] **Task 11. Capture evidence for the pull request**, only if the `Evidence:` line of the Task summary opts in
  - [x] Task 11.1. Write a throwaway Java program in a temporary folder outside of the repository (`mktemp -d "${TMPDIR:-/tmp}/iru-evidence-102.XXXXXX"`), with the compiled library and only the JDK, which draws what `USDZReader` and `ChunkVertexAnimator` give for each time.
  - [x] Task 11.2. Create a looping GIF, at most 800 pixels wide and 5 MB, with the animation in memory and from disk side by side, and in each frame the time, `isInMemory()` and the largest distance between both. Check several frames. Save the text results of AC2, AC3 and AC4.
  - [x] Task 11.3. Add to the Task summary, right after the `Evidence:` line, `Evidence captures: <path of the folder>`. Only capture: do not post, push or comment. Done: GIF (3.4 MB, 800 x 380) and text results of AC2, AC3, AC4 and AC6; nothing posted.
- [x] **Task 12. Update the documentation**
  - [x] Task 12.1. Run `/iru-update-docs`. In `animations.adoc` add vertex animations: types (also in the class diagram), the loop of a renderer with `ChunkVertexAnimator` and a dynamic buffer, held and linear, the memory limit, the cache and how to choose them, closing the scene,
    why a skinning shader cannot do it, and the measures.
  - [x] Task 12.2. In `format-usdz.adoc` add what is read, skipped and rejected, and correct the lists that say that samples of points and normals are rejected.
  - [x] Task 12.3. Add the entries to `whats-new.adoc` and `CHANGELOG.md`. Correct `conversion.adoc` (`VERTEX_ANIMATIONS` is now reported), `simplification.adoc`, `reference.adoc`, `index.adoc` and `README.md` where they apply.
  - [x] Task 12.4. Build the site (`cd docs && npm run build`) and validate Mermaid as in `CLAUDE.md`, because a diagram changes. Done: 9 pages and files updated, Antora builds, all 10 Mermaid diagrams pass.
