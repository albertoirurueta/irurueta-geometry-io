# Implementation plan — Fix and complete the OBJ/MTL, STL and PLY loaders

## Task summary

The OBJ/MTL, STL and PLY loaders read several outputs of reconstruction and scanning tools (MeshLab, COLMAP, OpenMVS,
Meshroom) wrongly or only partially. This plan fixes the defects listed in the ticket, adds the common features the
loaders miss, and adds a factory that picks the loader from the file content. It is part of epic #41.

`Material`, `Texture` and `DataChunk` do not get new fields: that is #46. What the model cannot hold is skipped without
failing.

Decided with the user:
- **Extra OBJ bugs are fixed here** (not listed in the ticket): wrong vertex reuse when duplicate vertices are
  disallowed, and texture coordinate arrays with 3 values per vertex instead of 2.
- **STL vertex merging** is by position and facet colour. The normals of merged vertices are averaged.
- **PLY files with several textures** start a new chunk when the face `texnumber` changes, like `usemtl` in OBJ.

Choices made (challenge them during review):
- **`Ni` is ignored.** The ticket allows storing or ignoring it, and `Material` has no field for it until #46.
- **Texture options are parsed and dropped**, not kept in `Texture`.
- **`mtllib`** resolves against the OBJ file's folder, with no fallback to the working directory. Absolute paths are used
  as they are. A missing library still fails with `IOException`, as today.
- **OBJ vertex colours** are floats from 0 to 1, as MeshLab writes them. They are clamped and rounded to 0-255 RGB. A
  vertex without colour in a file that has colours is white. A line with exactly 4 values is still `x y z w`.
- **PLY point clouds do not load today** (the ticket assumes that they do): `load()` throws `LoaderException` without
  faces. They are implemented here. Their chunks have no indices (`getIndicesData()` is `null`). `element face 0` is
  treated the same way.
- **Each STL solid starts a new chunk.** `getSolidName()` returns the name of the solid of the last chunk read. Names on
  `DataChunk` belong to #46.
- **STL colours** become RGB vertex colours, repeated on the 3 vertices of a facet. The Materialise `MATERIAL=` header
  becomes a `Material` on the chunks.
- **Factory**: `Loader.create(File)` and `Loader.create(File, LoaderListener)`. They throw `LoaderException` when neither
  the content nor the extension identifies the format.

Not in scope: new data model fields (#46), PLY elements other than `vertex` and `face` placed before them, several
file names in one `mtllib` line (existing fixtures have names with spaces).

Source: GitHub issue #44
Base branch: develop
Evidence: text; target: pr
Open clarifications: none

## Acceptance criteria coverage

The ticket says "Each item above has a test with a small fixture file", so each checklist item has its own row.

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "`Ni` (index of refraction) is stored as the specular exponent" — store separately or ignore | unit test `MaterialLoaderOBJTest` | Task 2 | text |
| 2 | "`Tr` is treated as `d`, but `Tr = 1 - d`." | unit test `MaterialLoaderOBJTest` | Task 2 | text |
| 3 | "Texture options (`-s`, `-o`, `-bm`, `-clamp`, `-blendu`…) are kept in the texture file name." | parameterized unit test `MaterialLoaderOBJTest` | Task 2 | text |
| 4 | "`mtllib` is resolved against the working directory" — resolve against the OBJ folder, listener override stays | unit tests `LoaderOBJTest` | Task 3 | text |
| 5 | "Negative (relative) indices are rejected." | unit tests `LoaderOBJTest` | Task 3 | text |
| 6 | "Tokens are split on a single space" — split on any whitespace | unit tests `LoaderOBJTest` | Task 1, Task 3 | text |
| 7 | "A `map_*` line before any `newmtl` fails with a wrapped NPE." | unit test `MaterialLoaderOBJTest` | Task 2 | text |
| 8 | "Vertex colours `v x y z r g b`" mapped to `DataChunk` colours | unit tests `LoaderOBJTest` | Task 6 | text |
| 9 | "`\` line continuation." | unit tests `TextLinesTest`, `LoaderOBJTest`, `MaterialLoaderOBJTest` | Task 1, Task 2, Task 3 | text |
| 10 | "Read `Ke` … `map_Ns`, `norm` and `disp` … Until then, ignore them without failing." | unit test `MaterialLoaderOBJTest` | Task 2 | text |
| 11 | OBJ "`isValidFile()` always returns `true`. Make it check the content." | unit tests `LoaderOBJTest` | Task 6 | text |
| 12 | "A binary file whose 80-byte header starts with `solid` is read as ASCII." | unit tests `LoaderSTLTest` | Task 4 | text |
| 13 | "Only the first solid is read. Support several `solid … endsolid` blocks." | unit tests `LoaderSTLTest` | Task 4 | text |
| 14 | "Read per-facet colour from the attribute bytes … and the Materialise `COLOR=` / `MATERIAL=` header." | unit tests `LoaderSTLTest` | Task 7 | text |
| 15 | "Optionally merge identical vertices … (off by default to keep current behaviour)." | unit tests `LoaderSTLTest` | Task 7 | text |
| 16 | STL "`isValidFile()` always returns `true`. Make it check the content." | unit tests `LoaderSTLTest` | Task 4 | text |
| 17 | "Every `face` property is taken as an index list … Use only `vertex_indices` / `vertex_index`" | unit tests `LoaderIteratorPLYTest` (ASCII and binary) | Task 5 | text |
| 18 | "Read the per-face `texcoord` list … duplicating vertices on UV seams." | unit tests `LoaderIteratorPLYTest` | Task 8 | text |
| 19 | "Read `comment TextureFile <name>` and expose it as the chunk's texture." | unit tests `LoaderIteratorPLYTest` | Task 8 | text |
| 20 | "Map per-vertex texture coordinates named `u/v`, `s/t` and `texture_u/texture_v`." | parameterized unit test `LoaderIteratorPLYTest` | Task 8 | text |
| 21 | "Map `diffuse_red/green/blue`." | unit test `LoaderIteratorPLYTest` | Task 8 | text |
| 22 | "Keep unknown scalar vertex properties … Until then, skip them without failing." | unit test `LoaderIteratorPLYTest` | Task 5 | text |
| 23 | "Confirm, with a test, that a point cloud (no `face` element) loads." | unit tests `LoaderIteratorPLYTest` | Task 5 | text |
| 24 | "Add a factory that picks the loader from the file content … and falls back to the file extension" | unit tests `LoaderTest`, `MeshFormatDetectorTest` | Task 9 | text |
| 25 | "The docs pages of OBJ, STL and PLY list what is and is not read." | `/iru-update-docs`, `cd docs && npm run build` | Task 11 | none |
| 26 | "Quality baselines in CLAUDE.md stay at 0." | Checkstyle main/test, PMD, CPD, SpotBugs | Task 10 | text |
| 27 | derived: with duplicates disallowed, an OBJ vertex is reused only when its vertex, texture and normal indices all match, and texture arrays hold 2 values per vertex | unit tests `LoaderOBJTest` | Task 6 | text |

## Current code state

All sources are in `src/main/java/com/irurueta/geometry/io/`, tests in `src/test/java/com/irurueta/geometry/io/`.

- **`MaterialLoaderOBJ`**: `parseLine` switches on the lower-cased command. `"ns", "ni"` and `"d", "tr"` share a case.
  `map_*` cases use `currentMaterial` without a null check. `parseTexture` takes the rest of the line as the file name.
  Unknown commands are already ignored.
- **`LoaderOBJ`** (`LoaderIteratorOBJ`):
  - Lines are matched with `startsWith("v ")`, `"vt "`, `"vn "`, `"f "`, `"usemtl "` and `"mtllib "`, and split with
    `split(" ")`, in `setUp()`, `fetch(...)`, `readNextChunk()`, `getFaceValues(...)` and `readVertexCoordinates()`.
  - `setUp()` scans the whole file once (counts, first positions, materials). It starts at the current reader position,
    not at 0. `readNextChunk()` reads faces in order and finds each vertex by stream position through `fetch(...)`,
    which caches line positions in `TreeMap`s.
  - The index checks (`index - 1 < 0` → `LoaderException`) appear in `readNextChunk()` and `getFaceValues(...)`.
  - **Reuse bug**: `searchTextureCoordIndexInChunk` and `searchNormalIndexInChunk` delegate to
    `searchVertexIndexInChunk`, so they look up texture and normal indices in `vertexIndicesMap`. Also, when the vertex
    exists but its texture is new, `coordX/Y/Z` are not read again and keep the values of the previous vertex.
  - **Length bug**: `trimArrays()` allocates the texture array with `3 * verticesInChunk`.
- **`LoaderSTL`** (`LoaderIteratorSTL`): `setUp()` decides ASCII from the first 5 bytes. In ASCII, `endsolid` sets
  `endOfFileReached`. In binary, the attribute is read with `readUnsignedShort` and discarded. Data after
  `84 + 50 * n` bytes is tolerated.
- **`LoaderPLY`** (`LoaderIteratorPLY`):
  - `setUp()` sets typed listeners per property. Values go stream → `ByteBuffer` → field. Vertex properties it does not
    know are read and dropped.
  - `readNextChunk()` runs the whole face logic once **per face property**, and lists with fewer than 3 values throw
    `LoaderException`.
  - `hasNext()` is `currentFace < numberOfFaces`, and `setUp()` throws without a `face` element.
  - `searchIndexInChunk` finds reused vertices by PLY index.
  - `DataChunk` texture coordinates and material are never set.
- **`Loader`**: abstract base with the lock helpers. `isValidFile()` is abstract. PLY checks the header, binary checks the
  version byte (2), OBJ and STL return `true`.
- **Readers**: `readLine()` ends lines at LF, CRLF or CR. `readWord()` consumes exactly one separator, so after a word
  that ends a line, the next `readLine()` returns the *following* line.
- **Tests that expect behaviour changed here**:
  - `MaterialLoaderOBJTest.load_whenAliasesAndMixedCase_parsesAllMaterials` (`NI`, `tr`)
  - `LoaderSTLTest.load_whenAsciiMultipleSolids_loadsOnlyFirstSolid`
  - `LoaderIteratorPLYTest.load_whenThereAreNoFaces_throwsLoaderException`
  - OBJ tests that load fixtures with duplicates disallowed, if they assert vertex counts
  - PLY tests whose face list is not named `vertex_indices`/`vertex_index` (`something`, `b`, `idx`)
- **irurueta dependencies**: nothing in geometry, algebra, numerical or sorting covers text parsing, format detection or
  `float` vertex deduplication, so these are written here. `FaceTriangulator` is reused as it is.

## Implementation steps

Rules for every task: follow `CLAUDE.md` (`final var`, Javadoc on every member, test names
`method_whenCondition_expectedResult`, `@TempDir` for generated files, Mockito for listeners). Fixtures are small files
that the test writes with the existing helpers (`writeObj`, `writeMtl`, `writeAscii`, `PLYTestFileBuilder`). Change a test
listed above only to assert the new behaviour, and never weaken it.

### Group 1 — Shared text helper

Parallelizable: yes

- [x] Task 1. Add package-private `TextLines` _(java)_ — `TextLines.java` and `TextLinesTest.java` (19 tests); TextLines 97.3% line / 91.7% branch coverage; full suite 1678 tests pass; Checkstyle main/test, PMD, SpotBugs 0 issues; no new secrets.
  - [x] Task 1.1. Create `TextLines.java`, a `final` utility class shared by `LoaderOBJ` and `MaterialLoaderOBJ`:
    ```java
    /** Next line, joined with the following ones while it ends in a backslash. Null at the end of the file. */
    static String readLogicalLine(final AbstractFileReaderAndWriter reader) throws IOException

    /** Text after the keyword, trimmed, or null if the line does not start with it followed by whitespace. */
    static String argumentsOf(final String line, final String keyword)

    /** Splits on any run of whitespace. Blank text returns an empty array. */
    static String[] split(final String text)
    ```
    - A continued line is joined with a space in place of the backslash. Whitespace after the backslash is tolerated.
    - Comment lines (first non-blank character `#`) are never continued, so a comment ending in a Windows path does not
      swallow the next line.
    - `argumentsOf` ignores leading whitespace and is case-sensitive, as today. A keyword with nothing after it returns
      `null`, so a bare `usemtl` or `mtllib` is still ignored.
    - These methods run once per line: precompile the `Pattern`, and do not allocate when there is no continuation.
  - [x] Task 1.2. Create `TextLinesTest.java`: plain line, one and several continuations, continuation at the end of the
    file, comment ending in a backslash, CRLF, tabs and repeated spaces, keyword prefixes (`v` against `vt`), bare
    keyword, blank text, and the reader position after a continued line (both reader classes).
  - [x] Task 1.3. Run `TextLinesTest` through the `iru-gate-runner` agent
    (`Skill({skill: "iru-java-test", args: "TextLinesTest"})`).

### Group 2 — Parsing and detection fixes

Parallelizable: yes — each task edits one loader and its own test classes.

- [x] Task 2. Fix `MaterialLoaderOBJ` _(java)_ — MaterialLoaderOBJ.java, MaterialLoaderOBJTest.java; MaterialLoaderOBJ 100% line / 97.7% branch coverage; full suite 1795 tests pass; Checkstyle main/test, PMD, CPD, SpotBugs 0 issues.
  - [x] Task 2.1. Read lines with `TextLines.readLogicalLine`.
  - [x] Task 2.2. Remove `"ni"` from the `"ns"` case, so `Ni` is ignored like any unknown command.
  - [x] Task 2.3. Split `"tr"` from `"d"`: store `Math.round((1 - tr) * MAX_COLOR_VALUE)`, clamped to 0-255.
  - [x] Task 2.4. Throw a `LoaderException` with a clear message (command name, "before any newmtl") for every command
    that needs a material, including `map_*` and `bump`. Use one helper, such as `requireMaterial(command)`, in place of
    the repeated null checks. The `catch` in `parseLine` must not wrap a `LoaderException` again and hide the message.
  - [x] Task 2.5. In `parseTexture`, drop leading options before taking the file name:
    - 1 value: `-blendu`, `-blendv`, `-cc`, `-clamp`, `-boost`, `-bm`, `-texres`, `-imfchan`, `-type`
    - 2 values: `-mm`
    - 1 to 3 numeric values: `-o`, `-s`, `-t`

    Always leave at least one token as the name. Keep inner spaces of the name (`my texture.png`). A name that starts
    with an unknown `-word` is kept whole.
  - [x] Task 2.6. Tests in `MaterialLoaderOBJTest`: `Ni` does not change the specular coefficient (before and after
    `Ns`); `Tr 0`, `Tr 1` and `Tr 0.3`, and `d` unchanged; each option alone and combined, names with spaces, `-bm` on
    `bump`; `map_Kd` before `newmtl` gives a `LoaderException` whose message names the command and whose cause chain has
    no `NullPointerException`; a continued line; `Ke`, `map_Ns`, `norm` and `disp` are ignored and the rest loads. Update
    `load_whenAliasesAndMixedCase_parsesAllMaterials`.
  - [x] Task 2.7. Run `MaterialLoaderOBJTest` through the `iru-gate-runner` agent. Passed.
- [x] Task 3. Fix parsing, indices and `mtllib` in `LoaderOBJ` _(java)_ — LoaderOBJ.java, LoaderListenerOBJ.java (Javadoc), LoaderOBJTest.java; also fixed vertex reuse and 2-value texture arrays; LoaderOBJ 98.2% line / 89.6% branch coverage; full suite 1795 tests pass; Checkstyle, PMD, CPD, SpotBugs 0 issues.
  - [x] Task 3.1. Replace every `startsWith(PREFIX)` / `split(SPACE)` with `TextLines` calls in `setUp()`, `fetch(...)`,
    `readNextChunk()`, `getFaceValues(...)` and `readVertexCoordinates()`. The keyword constants lose their trailing
    space. Remove the empty-token checks that can no longer be true.
  - [x] Task 3.2. Support relative indices: `-1` is the last `v`, `vt` or `vn` declared before the face line.
    - Keep three counters of the lines already passed. `setUp()` sets them to the counts at the position where reading
      starts (first `usemtl` or first `f`), and `readNextChunk()` increments them when it passes a `v`, `vt` or `vn`
      line.
    - Resolve in one helper used by both places that parse indices. Index 0 and results below 0 throw
      `LoaderException`. Absolute indices may still point forward.
      ```java
      /** Zero-based index of an OBJ index, which is relative to declaredCount when negative. */
      private static int resolveIndex(final String value, final long declaredCount) throws LoaderException
      ```
    - Triangulated faces already carry absolute indices in `VertexOBJ`, so they are not resolved twice.
  - [x] Task 3.3. Without a `LoaderListenerOBJ`, resolve a relative `mtllib` path against
    `file.getAbsoluteFile().getParentFile()`. Update the Javadoc of `LoaderOBJ` and `LoaderListenerOBJ`.
  - [x] Task 3.4. Tests in `LoaderOBJTest`: tabs, repeated and leading spaces in every statement; continued `v` and `f`
    lines; relative indices in triangles, `v/vt/vn` forms and polygons, with vertices interleaved between faces, and
    across chunks (small `maxVerticesInChunk`) and `usemtl` changes; index 0 and out-of-range negatives throw;
    `mtllib` found next to the OBJ file, in a subfolder and by absolute path; the listener still overrides it; a missing
    library still throws `IOException`.
  - [x] Task 3.5. Run `LoaderOBJTest` and `MeshWriterBinaryTest` through the `iru-gate-runner` agent. Passed.
- [x] Task 4. Fix detection, solids and validation in `LoaderSTL` _(java)_ — LoaderSTL.java, LoaderSTLTest.java; LoaderSTL 96.6% line / 92.9% branch coverage; full suite 1795 tests pass; Checkstyle, PMD, CPD, SpotBugs 0 issues. Known pre-existing issue not fixed: an empty chunk can be returned when a chunk fills exactly at a vertex boundary with a tiny maxVerticesInChunk.
  - [x] Task 4.1. Detect the variant in one private method used by `setUp()` and `isValidFile()`:
    1. file size is exactly `84 + 50 * n`, with `n` read at byte 80 → binary, even if the header starts with `solid`;
    2. it starts with `solid` and the first word after the name line is `facet` or `endsolid` → ASCII;
    3. file size is at least `84 + 50 * n` → binary (trailing bytes are still tolerated);
    4. it starts with `solid` → ASCII, so corrupt ASCII files fail where they fail today;
    5. otherwise → not STL.

    Use `long` arithmetic, and do not read past the end of short files.
  - [x] Task 4.2. Read several solids. At `endsolid`, skip the rest of its line and look at the next word. If it is
    `solid`, read its name and continue in a **new chunk**; otherwise the file has ended. Take care with `readWord()`,
    which may already have consumed the line end: a helper has to tell whether the name is still on the current line.
    `hasNext()` must be right before the next solid is read. A file with a single empty solid still gives one empty
    chunk; empty solids among others are skipped. `getSolidName()` follows the last chunk read.
  - [x] Task 4.3. `isValidFile()` returns `true` for rules 1 to 3 and `false` otherwise. It leaves the reader at
    position 0, so `load()` works afterwards and the method can be called twice.
  - [x] Task 4.4. Tests in `LoaderSTLTest`: binary with a `solid` header; the same with trailing bytes; ASCII with two and
    three solids, unnamed solids, `endsolid` without a name, an empty solid in the middle, and solids split by
    `maxVerticesInChunk`; `isValidFile()` on valid ASCII and binary, text that is not STL, truncated binary, an empty
    file, and twice followed by `load()`. Replace `load_whenAsciiMultipleSolids_loadsOnlyFirstSolid`.
  - [x] Task 4.5. Run `LoaderSTLTest` through the `iru-gate-runner` agent. Passed.
- [x] Task 5. Read face properties by name and load point clouds in `LoaderPLY` _(java)_ — LoaderPLY.java, PLYTestFileBuilder.java, LoaderIteratorPLYTest.java; LoaderPLY 98.3% line / 86.7% branch coverage; full suite 1795 tests pass; Checkstyle, PMD, CPD, SpotBugs 0 issues.
  - [x] Task 5.1. In `setUp()`, pick the index list from the `face` properties: the list named `vertex_indices` or
    `vertex_index`. With faces but without that list, throw `LoaderException`.
  - [x] Task 5.2. Restructure `readNextChunk()` so that each face is one step: read or skip all its properties, then
    build the face once. Extract methods instead of growing the loop.
    - Other properties (lists of any length, scalars) are read and dropped, so the stream stays aligned in ASCII and
      binary.
    - Keep the current rules for the index list: fewer than 3 values → `LoaderException`; the capacity check before
      allocating; disabled triangulation; `skippedFaces`; and the checks for truncated files.
    - When a face does not fit, seek back to its start, as today.
  - [x] Task 5.3. Load point clouds when there is no `face` element or it has 0 instances. `hasNext()` then compares a
    vertex counter with `numberOfVertices`. Each chunk holds up to `maxVerticesInChunk` consecutive vertices with their
    colours and normals, bounding box and progress events, and `null` indices. A file without vertices still throws
    `LoaderException`. Check that the loader unlocks at the end.
  - [x] Task 5.4. Tests in `LoaderIteratorPLYTest`, for ASCII, little endian and big endian: extra face properties before
    and after the index list (scalar flags, colours, short and long lists); no index list → `LoaderException`; unknown
    vertex scalars (`confidence`, `intensity`, `quality`, `scalar_x`) skipped; point cloud without `face`, with
    `element face 0`, with colours and normals, and split into several chunks; a point cloud written with
    `MeshWriterBinary` and read back. Replace `load_whenThereAreNoFaces_throwsLoaderException`, and update fixtures whose
    list has another name.
  - [x] Task 5.5. Run `LoaderPLYTest` and `LoaderIteratorPLYTest` through the `iru-gate-runner` agent. Passed.

### Group 3 — New data read by each loader

Parallelizable: yes — each task edits one loader and its own test classes.

- [x] Task 6. Vertex colours, vertex reuse and `isValidFile()` in `LoaderOBJ` _(java)_ — LoaderOBJ.java, LoaderOBJTest.java; implemented, tests added (LoaderOBJTest 201 pass); LoaderOBJ 97.5% line / 89.0% branch (iterator); Checkstyle main/test, PMD, CPD, SpotBugs 0.
  - [x] Task 6.1. Read colours from `v` lines with 6 or more values (`x y z r g b`). `setUp()` finds out whether any
    vertex has colours, so all chunks agree. Then set `colorData` with 3 components: `Math.round(value * 255)`, clamped
    to 0-255, white for a vertex without colour. Without colours, `getColorData()` stays `null`.
  - [x] Task 6.2. Replace the three index maps with one map from a private record
    `VertexKey(int vertex, int texture, int normal)` (-1 when absent) to the chunk index. Reuse a vertex only when the
    whole key matches; otherwise read **all** its data again. Reset texture coordinates and normal to their initial
    values when the face does not give them. Remove the `original*IndicesInChunkArray` fields if nothing reads them.
  - [x] Task 6.3. Allocate the texture array in `trimArrays()` with `2 * verticesInChunk`.
  - [x] Task 6.4. `isValidFile()`: skip blank lines and comments, accept only known OBJ statements, and return `true` at
    the first `v` with at least 3 numeric values. An unknown statement, a NUL character or the end of the file gives
    `false`. Leave the reader at position 0.
  - [x] Task 6.5. Tests in `LoaderOBJTest`: colours with and without duplicates and across chunks, mixed vertices, values
    out of range, 4-value homogeneous lines without colour; a UV seam and a normal seam with duplicates disallowed
    (exact arrays), and full matches reused; texture array length; `isValidFile()` on valid files, random text, a binary
    file, an empty file, and followed by `load()`.
  - [x] Task 6.6. Run `LoaderOBJTest` through the `iru-gate-runner` agent.
- [x] Task 7. Colours and vertex merging in `LoaderSTL` _(java)_ — LoaderSTL.java and LoaderSTLTest.java changed; LoaderSTLTest 99 tests pass; LoaderSTL 98.9% line / 97.7% branch; Checkstyle main/test, PMD, CPD, SpotBugs 0.
  - [x] Task 7.1. Read facet colours from the attribute bytes:

    | Variant | Bit 15 | Bits 0-4 | Bits 5-9 | Bits 10-14 |
    |---|---|---|---|---|
    | VisCAM / SolidView (no `COLOR=` in the header) | 1 = facet has a colour | blue | green | red |
    | Materialise (`COLOR=` in the header) | 0 = facet has a colour, 1 = use the object colour | red | green | blue |

    Scale 5 bits to 0-255 with `Math.round(value * 255f / 31f)`. Facets without colour use the `COLOR=` colour in
    Materialise files, and white in the others. Create the colour array at the first coloured facet of a chunk and fill
    the earlier ones, so a chunk without colours keeps `getColorData()` `null`.
  - [x] Task 7.2. Parse the 80-byte header as bytes: `COLOR=` followed by 4 bytes (RGBA), and `MATERIAL=` followed by
    three RGBA groups (diffuse, specular, ambient). Set them in one `Material` shared by all the chunks, with the
    `COLOR=` alpha as transparency. Do not read a value that does not fit in the header.
  - [x] Task 7.3. Add the option, following the existing lock-checked pattern:
    ```java
    public static final boolean DEFAULT_MERGE_VERTICES_ENABLED = false;
    public boolean isMergeVerticesEnabled()
    public void setMergeVerticesEnabled(final boolean mergeVerticesEnabled) throws LockedException
    ```
    When it is enabled, vertices of a chunk with the same position and colour share one index. Use a `HashMap` with a
    private record key and treat `-0.0` as `0.0`. Add up the facet normals and normalise them when the chunk is
    finished; keep the first facet's normal if the sum is zero. The Javadoc says that shading becomes smooth across
    edges and that merging works within each chunk.
  - [x] Task 7.4. Tests in `LoaderSTLTest`: each colour variant with known values, mixed facets, no colours, header
    material, truncated header tokens; merging off by default, the lock check, a cube (8 vertices, 36 indices, averaged
    normals) in ASCII and binary, different colours not merged, opposite normals, several chunks, and every triangle
    equal to the one of the unmerged load.
  - [x] Task 7.5. Run `LoaderSTLTest` through the `iru-gate-runner` agent.
- [x] Task 8. Texture coordinates, textures and `diffuse_*` in `LoaderPLY` _(java)_ — implemented in `LoaderPLY.java`, tests in `LoaderIteratorPLYTest.java` and helpers in `PLYTestFileBuilder.java`; LoaderPLY 96.2% line / 86.8% branch; Checkstyle main/test, PMD, CPD, SpotBugs 0.
  - [x] Task 8.1. Add one method that decodes a value from the temporary buffer for any `DataTypePLY`, matching how the
    stream listeners store each type. Use it for the new properties instead of adding 16 listener classes for each.
    ```java
    private static double toDouble(final DataTypePLY type, final ByteBuffer buffer)
    ```
  - [x] Task 8.2. Map the vertex pairs `u`/`v`, `s`/`t` and `texture_u`/`texture_v` to texture coordinates. Both names of
    a pair are needed. Map `diffuse_red`, `diffuse_green` and `diffuse_blue` like `red`, `green` and `blue`. If both sets
    exist, `red/green/blue` win and `colorComponents` counts them once.
  - [x] Task 8.3. Read the face `texcoord` list (`2 * n` values, one pair per corner). It wins over vertex texture
    coordinates. Any other length is dropped and the face gets `0, 0`. Triangulation must keep the corner of each vertex,
    so `buildTriangulatedIndices` returns corner positions. With `texcoord`, vertices are reused only when the PLY index
    and the pair match, which duplicates vertices on UV seams.
  - [x] Task 8.4. Parse `TextureFile <name>` from the header comments (names may have spaces). Create one `Material` per
    texture with that `Texture` as its diffuse map and ids in file order, and set it on the chunks. With several
    textures, read the face `texnumber` and start a new chunk when it changes; an invalid number gives a chunk without
    material.
  - [x] Task 8.5. Tests in `LoaderIteratorPLYTest`, for the three storage modes: each name pair; `diffuse_*` alone and with
    `red`; `texcoord` on triangles and a quad, before and after the index list, with a UV seam (exact arrays), with
    duplicates allowed and disallowed, and with a wrong length; one texture, a name with spaces, two textures with
    `texnumber` (chunk split), and an invalid `texnumber`; a textured file written with `MeshWriterBinary` and
    `MeshWriterJson` without failing.
  - [x] Task 8.6. Run `LoaderPLYTest` and `LoaderIteratorPLYTest` through the `iru-gate-runner` agent. Done: green, 1902 tests in full suite.

### Group 4 — Loader factory

Parallelizable: yes

- [x] Task 9. Add `Loader.create` _(java)_ — `MeshFormatDetector` (new), `Loader.create` x2; tests in `MeshFormatDetectorTest` (26) and `LoaderTest` (+11, 21 total), all passing; Checkstyle main/test, PMD, CPD, SpotBugs at 0.
  - [x] Task 9.1. Create package-private `MeshFormatDetector.java` with
    `static MeshFormat detect(final File file) throws IOException`, which returns `null` when the format is unknown.
    Check in this order: first line `ply` → PLY; `LoaderSTL.isValidFile()` → STL; first byte equal to the binary version
    (2) → binary; `LoaderOBJ.isValidFile()` → OBJ; then the extension, ignoring case (`.ply`, `.stl`, `.obj`). STL goes
    before binary because a binary STL header can start with any byte. Close every reader it opens.
  - [x] Task 9.2. Add to `Loader`:
    ```java
    public static Loader create(final File file) throws IOException, LoaderException
    public static Loader create(final File file, final LoaderListener listener) throws IOException, LoaderException
    ```
    They return a ready `LoaderPLY`, `LoaderSTL`, `LoaderBinary` or `LoaderOBJ`, whose `getMeshFormat()` matches.
    Unknown format → `LoaderException` with a message. The Javadoc says that the caller closes the loader.
  - [x] Task 9.3. Tests in `MeshFormatDetectorTest` and `LoaderTest`: each format by content with a wrong or missing
    extension; ASCII and binary STL, also with a `solid` header; extension fallback in mixed case for content that is not
    recognised; unknown file → `LoaderException`; missing file → `IOException`; the listener is set; the returned loader
    loads the file.
  - [x] Task 9.4. Run `LoaderTest` and `MeshFormatDetectorTest` through the `iru-gate-runner` agent.

### Group 5 — Validation

Parallelizable: yes

- [x] Task 10. Full validation _(java)_
  - [x] Task 10.1. Through the `iru-gate-runner` agent, run the whole test suite, coverage and the quality tools with
    JDK 21. Checkstyle (main and test), PMD, CPD and SpotBugs stay at 0. Line coverage ≥ 98.1% and branch coverage
    ≥ 89.2%.
  - [x] Task 10.2. Compare `javap -protected` of the public classes with `develop` and record the differences here for the
    pull request. Expected: only `Loader.create` (2 overloads) and the `LoaderSTL` merge option (1 constant, 2 methods).
  - [x] Task 10.3. Load the existing fixtures (`pitcher.obj`, `camera.obj`, `pilarAscii.ply`, `pitcher-bin.stl`) on this
    branch and on `develop` with a temporary script that is not committed, and record the load times here. Investigate
    any loss above 10%.
  - [x] Task 10.4. Do not commit `src/main/resources/com/irurueta/geometry/io/build-info.properties`.

#### Validation results (Task 10, JDK 21)

- **10.1**: 1939 tests, 0 failures, 0 errors, 0 skipped. Line coverage 98.48% (5317/5399), branch coverage 91.32%
  (2051/2246) (JaCoCo, whole project). Checkstyle main 0, Checkstyle test 0, PMD 0, CPD 0, SpotBugs 0.
- **10.2**: `javap -protected` against `develop`, public API differences only:
  - `Loader`: `public static Loader create(java.io.File) throws IOException, LoaderException` and
    `public static Loader create(java.io.File, LoaderListener) throws IOException, LoaderException`.
  - `LoaderSTL`: `public static final boolean DEFAULT_MERGE_VERTICES_ENABLED`, `public boolean isMergeVerticesEnabled()`,
    `public void setMergeVerticesEnabled(boolean) throws LockedException`.
  - New non-public types only (not public API): `MeshFormatDetector`, `TextLines`, `Loader$1`, `LoaderOBJ$...$VertexKey`,
    `LoaderPLY$...$DiffuseColorReadValueFromBufferListener`, `FaceReadStatus`, `TextureCoordinateReadValueFromBufferListener`,
    `TexturedVertexKey`, `LoaderSTL$StlVariant`, `LoaderSTL$VertexKey`.
- **10.3**: load time (median of repeated loads in one JVM, develop vs this branch, quiet-machine run; OBJ loaded with a
  listener that skips the missing `.mtl`). Throwaway benchmark in the scratchpad, not committed:
  | Fixture | develop | branch |
  |---|---|---|
  | `pitcher.obj` | 147-151 ms | 151-161 ms (+2% to +7%) |
  | `camera.obj` | 46-53 ms | 47-48 ms (-9% to +5%) |
  | `pilarAscii.ply` | 9.0-9.2 s | 8.6 s (-6%) (noisy second run: 11.9 s vs 13.1 s) |
  | `pitcher-bin.stl` | 8.4-8.5 ms | 8.8-9.5 ms (+5% to +12%, about 1 ms) |

  Investigation: a first run showed `pitcher.obj` 4-25% slower, caused by `TextLines.split`, which used a regex
  (`\s+`). It now scans characters without a regex, which brought OBJ back within 7%. The remaining STL difference is
  about 1 ms and comes from the content check of `detectVariant()` that `load()` now does. The machine had noise
  of +-20% between runs.
- **10.4**: `build-info.properties` is regenerated by every build and is not to be committed.

### Group 6 — Documentation

Parallelizable: yes — Task 11 edits `docs/` and `CHANGELOG.md`, Task 12 edits `CLAUDE.md`.

- [x] Task 11. Update user docs and release notes
  - [x] Task 11.1. Run `/iru-update-docs` for this branch, targeting Antora:
    - `format-obj.adoc`, `format-stl.adoc` and `format-ply.adoc`: add a "What is read" table to each page with every
      statement or property and whether it is read, ignored or planned (#46). Correct the notes that are no longer true:
      `mtllib` resolution, OBJ and STL colours, STL detection, and PLY texture coordinates.
    - Document the STL merge option, point clouds, and `Loader.create` (in `index.adoc` or `reference.adoc`, where the
      loaders are introduced).
    - Add entries to `whats-new.adoc`.
  - [x] Task 11.2. In `CHANGELOG.md` `[Unreleased]`, list the additions and fixes. Under "Changed", list what existing
    callers can notice: `mtllib` resolution, `Ni` and `Tr` values, shorter OBJ texture arrays, OBJ vertex reuse, all STL
    solids loaded, PLY point clouds accepted, PLY index list names, and `isValidFile()` results.
  - [x] Task 11.3. Build the docs: `cd docs && npm run build`.
- [x] Task 12. Update `CLAUDE.md`
  - [x] Task 12.1. Write the test count and coverage measured in Task 10 in "Quality baselines".
  - Group 6 done: docs pages (obj, stl, ply, index, reference, whats-new), CHANGELOG.md and CLAUDE.md updated; `npm run build` passes without warnings.
