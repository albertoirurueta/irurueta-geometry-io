# Implementation plan — Linear disk playback of vertex animations with faces in random order (#118)

## Task summary

Vertex animations that do not fit in the heap are played from a temporary file through a cache of 65532-byte pages. With faces in random order and a cache that
does not hold the two frames in use, every chunk loads almost every page of both frames, so the time of a frame grows with the square of the mesh. Make it close
to linear at every cache size, with the same results, a bounded heap and no change of the public API.

Source: GitHub issue #118
Base branch: develop
Evidence: text; target: pr

Choices:

- **Sparse pages are read from a memory map; dense ones still go through the cache** (chosen by the user over a batch API and over writing frames in chunk order).
  A chunk that uses few elements of a page reads them from the map, out of the heap, instead of copying the whole page. So the bytes that are copied are at most a
  constant number of times the bytes that are used, whatever the size of the mesh. Every application benefits without changes.
- **A page is sparse when a chunk uses less than 1/8 of the elements that the frame has in it.** In a prototype (`-Xmx200m`, 4 chunk vertices per point, two frames,
  reads only) page loads took 83 / 350 / 1460 ms for 1 / 2 / 4 M points, and this rule 14 / 60 / 165 ms. With 1/32 the change came too late (284 ms at 2 M). The
  rule cannot be 1/4 or more, because an existing test, which must pass unmodified, loads pages used at about 25%.
- **The cache keeps its meaning**: it is the heap that is used, never exceeded. A cache that holds two frames of every animation never maps the file, nor do frames
  of at most one page. The map is created when the first sparse page is read, so meshes with faces in order do not have it.
- **Java 21 cannot unmap a file explicitly** (`Arena` is final in Java 22). So `close()` truncates a mapped file before deleting it, which frees its disk space at once
  in POSIX systems. In Windows a mapped file can be neither truncated nor deleted until the map is collected: this is documented.
- **Margin of AC1**: doubling the points multiplies the time by at most 2.5 (2 plus 25%), since playing from memory itself gives 2.3 (80 to 184 ms in #102) because of
  the CPU caches. Report the ratio in memory next to it. If it is not met, say so; never widen the margin silently.
  **Outcome: missed from 1 to 2 M points (3.95), met from 2 to 4 M (2.11). The margin was not changed; the user chose to accept and document it.**
- The two optional points of the ticket are out of scope: they were fixed in pull request #117 (comment of the owner).

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R1). Measured with `-Xmx200m` and a cache of one page, doubling the points of a mesh with faces in random order at most doubles the time of a frame, within a stated margin." | measure outside the repository (margin: 2.5), and unit tests of the number of loaded pages in `VertexFrameStoreTest` | Task 1, Task 4.1 | text |
| 2 | "AC2 (R2). Positions and normals are the same as in memory, playing forwards, looping and jumping to any time." | unit tests `StagedVertexFramesTest`, `USDZReaderTest`; hash of the results in the measure | Task 2, Task 4.1 | text |
| 3 | "AC3 (R2). Peak heap does not grow with the number of points or frames on disk." | unit tests of allocated memory; peak heap in the measure | Task 1.7, Task 2, Task 4.2 | text |
| 4 | "AC4 (R3). `javap -protected` against `develop` shows only additions, and existing tests pass unmodified." | `javap` comparison, `git diff develop -- src/test`, full build | Task 4.3, Task 4.4 | text |
| 5 | "AC-DOC. `animations.adoc` (memory limit and cache, measures) and the Javadoc of `USDZReader.setVertexAnimationCacheSize` no longer warn about the quadratic case; `whats-new.adoc`." | `/iru-update-docs`, Antora build, Javadoc build | Task 3, Task 5 | none |

## Current code state

- `ChunkVertexAnimator.animate` (`io`) evaluates a chunk: for positions and normals it reads frame `f` and, when interpolating, `f + 1` with `VertexFrames.read(frame, elements, order, result)`.
- `VertexAnimationBinding` (`io`) has the element of each vertex and, for animations on disk, `order`: the positions sorted by element.
- `StagedVertexFrames.read` (`internal.core`) checks the arguments and calls `VertexFrameStore.copy(frameOffsets, frame, elements, order, from, result)` until all is copied.
  `copy` is package-private and only called there.
- `VertexFrameStore` (`internal.core`) owns the temporary file (`ChunkStaging`) and a least recently used cache. `copy` is synchronized, loads a missing page whole (`load`,
  `readPage`) and copies the following elements that are in the same page; `readAhead` loads pages of the next frames when the cache holds 3 frames or more. `readPage`
  opens the channel again if an interruption closes it. `capacity` is the size of the cache and `frameBytes` the size of one frame of each animation.
- Existing tests that restrict the change: `VertexFrameStoreTest` counts the loads of *single* elements of frames of one page; `StagedVertexFramesTest` expects one load for
  each page at 25% of use with a cache of one page, no allocations, and right values from several threads.
- `MappedFileAccess` maps files in sections of 1 GB, but it has a position and is not reusable here (one shared cursor, overlapping sections).
- Documents with the quadratic warning: `docs/modules/ROOT/pages/animations.adoc` ("Memory limit and cache", "Memory and speed of vertex animations") and the Javadoc of
  `USDZReader.setVertexAnimationCacheSize`.
- Precedent: `.archive/implementation_plan_102.md` (Task 10.2 has how it was measured).

## Implementation steps

### Group 1 — Sparse reads in the store

Parallelizable: yes

- [x] **Task 1. Read sparse pages from a memory map in `VertexFrameStore`** _(java)_ — tests in VertexFrameStoreTest (VertexFrameStore 95.9% line / 96.9% branch, StagedVertexFrames 100% / 100%), full suite passes (13895 tests), no new Checkstyle/PMD/CPD/SpotBugs issues, Javadoc builds.
  - [x] Task 1.1. In `src/main/java/com/irurueta/geometry/io/internal/core/VertexFrameStore.java` add `SPARSE_FACTOR = 8`, `MAP_SECTION_SIZE` (the largest multiple of `PAGE_SIZE` up to 1 GB, so that no
    page or element is in two sections), and a `MappedByteBuffer[]` with one entry for each section of the file, null until it is needed. Add a package-private constructor with the size of
    the sections (a multiple of `PAGE_SIZE`), used by the tests; the public one delegates to it.
  - [x] Task 1.2. Add the number of elements of a frame to the parameters of `copy`, given by `StagedVertexFrames.read`. Only on a miss, decide whether the page is sparse. All must be true:
    - the cache does not hold two frames: `capacity / 2 < frameBytes`;
    - a frame of the animation has more than `PAGE_SIZE` bytes;
    - the visited run in this page is under `1 / SPARSE_FACTOR` of the elements that *this frame* has in the page (not of the whole page: the first and last page of a frame are partial).
      Count the run only up to that threshold, so that the cost is bounded.
  - [x] Task 1.3. A sparse run is copied from the section of its page with absolute `getFloat` (little-endian). It does not load, evict or reorder pages, does not read ahead and does not
    count in `getReadCount()`. Share the loop that copies elements between the cached page and the section (same code, another buffer, base and limit), instead of duplicating it.
  - [x] Task 1.4. Map a section when first needed, up to the end of the file. An element beyond it is the same `UncheckedIOException` with `EOFException` as now. `FileChannel.map` also fails with
    `ClosedByInterruptException` in an interrupted thread: reuse the reopening of `readPage` (one helper for both), and leave the thread interrupted. If the system cannot map the
    file (any other `IOException`), remember it and load pages as before, with right results: playing must not fail because of an optimisation.
  - [x] Task 1.5. In `close()`, drop the sections and, only if something was mapped, truncate the file before deleting it (best effort, ignoring `IOException`). It is safe because every read is
    synchronized and checks `closed` first. Comment why: the space of a deleted file is not released while it is mapped.
  - [x] Task 1.6. Update the Javadoc of `VertexFrameStore` and `StagedVertexFrames` (pages "asked for once", what is not in the heap, why the map, its release, Windows).
  - [x] Task 1.7. Add tests to `src/test/java/com/irurueta/geometry/io/internal/core/VertexFrameStoreTest.java`, without changing the existing ones:
    - sparse reads of frames of several pages with a cache of one page give the right values, `getReadCount()` is 0 and `getAllocatedBytes()` is 0;
    - just under and just at the threshold: map and page load; also in the last, partial page of a frame;
    - a cache that holds two frames loads pages, and a page already in the cache is used;
    - several small sections (constructor of 1.1), with elements in the first, the last and around a limit;
    - an interrupted thread maps and stays interrupted;
    - an element beyond the end of the file is an `UncheckedIOException`;
    - a file that cannot be mapped falls back to pages (spy or a package-private hook, whichever is simpler);
    - closing after mapping deletes the file and truncates it (a hard link made before closing has size 0; `@DisabledOnOs(OS.WINDOWS)`), and reading afterwards is an `IllegalStateException`.
  - [x] Task 1.8. Run the tests of `VertexFrameStoreTest` and `StagedVertexFramesTest` through `iru-gate-runner` (`iru-java-test`).

### Group 2 — Equality with memory and public Javadoc

Parallelizable: yes

- [x] **Task 2. Test that sparse playback equals playback from memory** _(java)_ — tests in StagedVertexFramesTest and USDZReaderTest (StagedVertexFrames 100% line and branch, VertexFrameStore 95.9% line, 96.9% branch); full suite passes (13899 tests, 2 skipped); no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 2.1. In `StagedVertexFramesTest` add tests with larger frames (e.g. 120 000 elements, 3000 random vertices: about 2.5% of use) for caches of one page and of a few pages: same values as
    `HeapVertexFrames` with and without `order`, from several threads, and without allocating after the first round.
  - [x] Task 2.2. In `USDZReaderTest` add a test with a generated mesh whose frame has several pages, faces in an order permuted with `SEED`, and small chunks (`setMaxVerticesInChunk`) so that pages are
    sparse: with `setMaxVertexAnimationMemory(0)` and `MIN_VERTEX_ANIMATION_CACHE_SIZE`, positions and normals are exactly those of memory playing forwards, looping and
    jumping to random times, also after closing the reader; closing the scene deletes the temporary file. Reuse the helpers of the existing vertex animation tests.
- [x] **Task 3. Update the Javadoc of the public types** _(java)_ — implemented (USDZReader, ChunkVertexAnimator, Scene; Javadoc only) — Javadoc build passes (USDZReader 98.3% line, ChunkVertexAnimator 100%, Scene 81.5% with the selected tests); no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 3.1. `USDZReader.setVertexAnimationCacheSize`: remove the quadratic warning. Say that the time of a frame is proportional to the size of the mesh with any cache, that a cache that holds the
    two frames in use (keep the formula, and check it: 24 bytes per point for two frames, 48 with normals) is for speed, and that with a smaller one the pages of which a chunk uses little are read from a memory map, out of the heap and of this limit.
  - [x] Task 3.2. `ChunkVertexAnimator` (what reading allocates: also the map, created once) and `Scene.close()` (in Windows the temporary file can stay while it is mapped). No signature changes.

### Group 3 — Measures and checks

Parallelizable: no — the checks run on the final code, and a bad measure changes it

- [x] **Task 4. Measure and check the whole project** _(java)_
  - [x] Task 4.1. In the scratchpad, never in the repository, measure the time of a frame with `-Xmx200m`, a cache of one page, points and normals and random order, for 1, 2 and 4 M points. The chunks
    of those meshes do not fit in that heap (207 MB for 1 M), so reuse the bindings of a few random chunks as many times as chunks the mesh would have, and say so in the docs. Use few frames, a median
    after warm-up, and compare with `develop` (a temporary worktree, removed afterwards) and with memory. Check equal hashes of the results. Ratio for each doubling: at most 2.5.
  - [x] Task 4.2. Repeat the table of #102 with real USDA files read by `USDZReader` and a heap of 2 GB (1 M and 2 M points, in order and random, caches of 64 KB, 12.5 MB and 100 MB). Faces in order and caches that
    hold two frames must not be slower than `develop` beyond the noise. Record the peak heap of playing with more points and with more frames: it does not grow with the data on disk. Keep each run
    to about a minute, and do not run timings at the same time as anything else.
  - [x] Task 4.3. Full build with JDK 21, Checkstyle (main and test), PMD, CPD, SpotBugs (all at 0) and the Javadoc of main and tests, as in `CLAUDE.md`. Do not commit `build-info.properties`.
  - [x] Task 4.4. `javap -protected` of the public types of `io` against `develop`: only additions (none expected). `git diff develop -- src/test` shows only added tests. Update the number of tests and the
    coverage in `CLAUDE.md`.

<!-- Task 4.1 measured, but its margin is not met, and the user accepted the result as it is (2027-01-02): AC1 is recorded as MISSED from 1 to 2 M points and met from 2 to 4 M, and is documented so. Disk, -Xmx200m, one page, random: 57.1 / 225.8 / 476.2 ms for 1 / 2 / 4 M points
     (ratios 3.95 and 2.11; limit 2.5). Memory: 70.7 / 166.7 / 362.4 ms (2.36, 2.17). develop: 210.6 / 768.2 / 2824.2 ms. Hashes equal. A plain float[] in the heap read the same way takes
     13.4 / 56.9 / 134.2 ms (4.25, 2.36): the step from 1 to 2 M is probably the CPU caches (an inference: no hardware counters were measured).
     Measures found two slowdowns against develop, both fixed in VertexFrameStore: a copy loop shared by cache and map (the loops are now separate, against Task 1.3), and counting the
     run of dense pages (now one probe when order is given). 13903 tests, 98.94% line, 95.72% branch, all tools 0, Javadoc builds, no javap differences. -->

### Group 4 — Documentation

Parallelizable: yes

- [x] **Task 5. Update the documentation**
  - [x] Task 5.1. Run `/iru-update-docs` (target: antora). In `docs/modules/ROOT/pages/animations.adoc`, "Memory limit and cache": replace the quadratic warning with how sparse pages are read, that the map is not heap nor part of
    the cache, and how to choose the cache. "Closing the scene": truncation, and Windows. "Memory and speed of vertex animations": the new measures of Task 4 and how they were made.
  - [x] Task 5.2. Add the entry to `whats-new.adoc` and `CHANGELOG.md`. Check `format-usdz.adoc`, `reference.adoc`, `index.adoc` and `README.md` for the old limit.
  - [x] Task 5.3. Build the site (`cd docs && npm run build`). Validate Mermaid only if a diagram changes.

<!-- The run stopped here for a decision about AC1 (see Task 4), and Task 5 was done after it.
     After Task 4: the existing waveLayer() test helper was restored verbatim (the random-order grid is now shuffledWaveLayer), and the
     Javadoc of USDZReader.setVertexAnimationCacheSize now says "about linearly, apart from the effects of the CPU caches" instead of
     "proportional" (Task 3.1). Rerun after that: USDZReaderTest, Checkstyle main and test, Javadoc. -->

<!-- After the review of pull request #121: an unreadable map is reported as UncheckedIOException (caught in
     StagedVertexFrames.read, because compiled code can throw the InternalError when VertexFrameStore.copy returns), and
     the file is never mapped in Windows, where a mapped file cannot be deleted. This replaces what the plan says about
     Windows: pages are always loaded there, so the quadratic case remains unless the cache holds two frames. -->
