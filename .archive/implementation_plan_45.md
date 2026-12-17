# Implementation plan — Binary v3 format, 32-bit indices and shared chunking policy

## Task summary

Binary v2 silently corrupts meshes with more than 65535 vertices in a chunk, because every index is written as 16 bits.
This plan adds a binary v3 format (16 or 32-bit indices chosen per chunk, little-endian, aligned arrays, materials and
textures stored once, table of contents), moves `maxVerticesInChunk` to the `Loader` base class with named limits, and
makes the v2 writer fail instead of truncating. It is part of epic #41.

Decided with the user:
- **The output is a random access file, not an `OutputStream`.** The header can then be completed at the end of the
  writing.
- **`LoaderBinary` returns chunks as stored by default** (its limit defaults to `UNLIMITED_VERTICES`). It splits chunks
  only when the user sets a lower limit.
- **`MeshFormat.MESH_FORMAT_BINARY3` is added.** `LoaderBinary.getMeshFormat()` returns the version of its file.
- **`allowDuplicateVerticesInChunk` stays in `LoaderOBJ` and `LoaderPLY`**, the only loaders where it applies.

Choices made (challenge them during review):
- **(Confirmed by the user) The `OutputStream` constructors of `MeshWriterBinary` are replaced by `File` ones, for v3 and v2.** This breaks
  source and binary compatibility. `MeshWriterJson` and the constructors of `MeshWriter` keep `OutputStream`;
  `MeshWriterBinary.getStream()` returns `null`.
- **The table of contents is placed after the data**, and the fixed-size header at the start holds its offset, the
  counts and the global bounding box. The number of entries is only known at the end, so space cannot be reserved.
- **The header is written last** (zeros until then), so a file whose writing failed is never taken as valid.
- **The writer refuses to overwrite the file that its loader is reading.**
- **The first byte of the magic is `0x89`**, so v2 files (first byte `2`) and v3 files cannot be confused.
- **Materials are stored once by content**, not by id: v2 files repeat the material in every chunk, and ids can clash.
- **CRC32 is optional in the writer** (off by default) and always verified by the loader when the file has it.
- **`UNLIMITED_VERTICES` is `Integer.MAX_VALUE`**. The effective limit is what Java arrays allow (536870909 vertices, 4
  values per vertex). Chunk buffers start small and grow, so a high limit costs nothing for a small mesh.
- **No public API for reading chunks by position or in parallel.** The layout allows it; it can be added later.
- **`isValidFile()` followed by `load()` on the same `LoaderBinary` now works** (a documented known limitation), because
  the loader seeks to the start before both.
- **The v2 writer released no lock after a failure.** It is fixed here because "v2 throws" makes that path normal.
  `MeshWriterJson` has the same defect and is not changed.

Not in scope: names, extra attributes and PBR materials (#46), compression, glTF or other formats.

The ticket says that v2 appends textures at the end. They are in fact written before the chunks. This does not change
the work.

Source: GitHub issue #45
Base branch: develop
Evidence: text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "A mesh with more than 65535 vertices in one chunk round-trips through binary v3 with no loss." | unit tests `MeshWriterBinaryTest`, `LoaderBinaryTest` | Task 6, Task 8 | text |
| 2 | "Writing such a chunk as v2 throws, instead of producing a corrupt file." | unit test `MeshWriterBinaryTest` | Task 8 | text |
| 3 | "v2 files still load." | existing and new unit tests `LoaderBinaryTest` | Task 6, Task 7 | text |
| 4 | "The default chunking (65535) is unchanged." | unit tests `LoaderTest`, existing loader tests | Task 1, Task 2, Task 3, Task 4 | text |
| 5 | "Move `maxVerticesInChunk` … to the `Loader` base class … compare it with `javap -protected`." | unit tests `LoaderTest`, recorded `javap` comparison | Task 1, Task 10 | text |
| 6 | "Add named limits" | unit test `LoaderTest` | Task 1 | text |
| 7 | "`UNLIMITED_VERTICES`: one chunk per mesh or material, as long as Java arrays allow." | unit tests of the OBJ, PLY and STL loaders | Task 2, Task 3, Task 4 | text |
| 8 | "Document which limit fits which renderer." | `manual: the table in reference.adoc is correct` | Task 1, Task 11 | none |
| 9 | "Magic bytes, version `3` and a byte-order flag. Write little-endian by default." | unit tests `MeshWriterBinaryTest` (byte level), `LoaderBinaryTest` (both orders) | Task 5, Task 6, Task 8 | text |
| 10 | "A header with the number of chunks, materials and textures, the global bounding box, and a table of contents" | unit test `MeshWriterBinaryTest` (byte level) | Task 5, Task 8 | text |
| 11 | "Store materials and textures once, in their own sections. Chunks refer to them by id." | unit test `MeshWriterBinaryTest` | Task 8 | text |
| 12 | "index width chosen per chunk", "primitive type", "bounding box", "attribute arrays" | unit tests `MeshWriterBinaryTest` with 65535 and 65536 vertices | Task 5, Task 8 | text |
| 13 | "Align every array to 4 bytes or more, so `ByteBuffer` views can be used directly." | unit test `MeshWriterBinaryTest` mapping the file and using views | Task 8 | text |
| 14 | "Readers skip unknown sections, so the data model extensions of #46 need no v4." | unit tests `LoaderBinaryTest` (unknown section, attribute and material property) | Task 6 | text |
| 15 | "Optionally, a CRC32 per section, off by default for speed." | unit tests `MeshWriterBinaryTest`, `LoaderBinaryTest` | Task 6, Task 8 | text |
| 16 | "`MeshWriterBinary` writes v3 by default and can still write v2" | unit tests `MeshWriterBinaryTest` | Task 8 | text |
| 17 | "Document the byte layout in `docs/modules/ROOT/pages/format-binary.adoc` as a specification." | `cd docs && npm run build`, `manual: layout matches BinaryV3Format` | Task 11 | none |
| 18 | "Measure load time of v2 and v3 on a large mesh … and report it in the PR." | recorded benchmark | Task 9 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io` (paths below are relative to
`src/main/java/com/irurueta/geometry/io/`). Quality baselines are all 0 (see `CLAUDE.md`).

- `AbstractFileLoader` › `Loader` › `LoaderOBJ`, `LoaderPLY`, `LoaderSTL`, `LoaderBinary`. `file` and `reader` are
  protected fields; `setFile(File)` replaces the reader. `Loader.create` picks the loader through `MeshFormatDetector`.
- `LoaderOBJ`, `LoaderPLY` and `LoaderSTL` each declare `DEFAULT_MAX_VERTICES_IN_CHUNK` (`0xffff`),
  `MIN_MAX_VERTICES_IN_CHUNK` (1), a `maxVerticesInChunk` field, its getter and setter (`LockedException`,
  `IllegalArgumentException`) and a private `internalSetMaxVerticesInChunk`. `LoaderBinary` has none of it.
- The iterators of these loaders allocate `maxVerticesInChunk * 3` floats and more in `initChunkArrays()`, and
  `increaseIndicesArraySize()` adds `maxVerticesInChunk` elements each time. With a high limit this overflows `int` or
  exhausts the heap, even for a tiny mesh.
- `LoaderSTL` closes a chunk when `verticesInChunk + 3 >= maxVerticesInChunk`. This boundary must not change.
- `MeshWriterBinary` (v2) writes through a `DataOutputStream`: version byte, textures (each preceded by `true`), `false`,
  then the chunks. Each chunk is: size (`int`), material, coordinates, colours, indices (`(short) (index & 0xffff)`),
  texture coordinates, normals and bounding box. `locked` stays `true` if `write()` fails.
- `LoaderBinary` (v2) checks the version byte without seeking to the start, copies textures in `readTextures()` with an
  `int` counter (wrong over 2 GB) and reads each array through a `byte[]` of the same size.
- `MeshWriter.processTextureFile(Texture, File)` is called while the source loader runs: from the material loader for
  OBJ, from `writePlyTextures()` for PLY, and from `onTextureDataAvailable` for binary.
- `MeshFormatDetector` takes a file as binary v2 when its first byte is `2` and it does not have the exact length of a
  binary STL.
- `DataChunk` keeps coordinates, normals and texture coordinates as `float[]`, colours as `short[]` (0-255) plus
  `colorComponents`, indices as `int[]` (`null` for point clouds), a bounding box and a `Material`.

### Binary v3 layout (the specification that Tasks 5 to 8 and 11 implement)

Offsets and sizes are in bytes. Every multi-byte value uses the byte order of the header. Every section and every array
starts at a multiple of 8, with zeros as padding. `u`, `i` and `f` mean unsigned, signed and floating point.

**Header** (80 bytes at offset 0)

| Offset | Type | Value |
|---|---|---|
| 0 | 8 bytes | magic `89 49 47 4D 0D 0A 1A 0A` (`\x89IGM\r\n\x1a\n`) |
| 8 | u8 | version, `3` |
| 9 | u8 | byte order: `0` little-endian, `1` big-endian |
| 10 | u16 | flags: bit 0 = sections have a CRC32. Unknown bits are ignored |
| 12 | u32 | header size, `80` (a larger one is accepted, the rest is skipped) |
| 16 | u64 | offset of the table of contents |
| 24 | u64 | length of the file, to detect truncated files |
| 32 | u32 | number of entries of the table of contents |
| 36 | u32 | size of an entry, `24` (a larger one is accepted) |
| 40 | u32 | number of chunks |
| 44 | u32 | number of materials |
| 48 | u32 | number of textures |
| 52 | u32 | CRC32 of the table of contents, or 0 |
| 56 | 6 × f32 | global bounding box: min x, y, z, max x, y, z |

**Table of contents entry** (24 bytes): type u32 (`1` chunk, `2` material, `3` texture, others are skipped), CRC32 u32
(0 without CRC), offset u64, size u64. Entries are ordered: chunks, materials, textures, others. So the entry of chunk
`i` is read directly.

**Chunk section**: vertex count u32, index count u32, primitive type u32 (`0` points, `4` triangles, the values of
OpenGL and glTF), material index i32 (position among the materials, `-1` without material), bounding box 6 × f32,
attribute count u32, size of a descriptor u32 (`32`). Then the descriptors, then the arrays.

Attribute descriptor (32 bytes): semantic u32 (`1` positions, `2` normals, `3` texture coordinates, `4` colours, `5`
indices, others are skipped), component type u32 (`5121` u8, `5123` u16, `5124` i32, `5125` u32, `5126` f32, the values
of OpenGL and glTF), components per element u32, element count u32, offset u64 from the start of the section, size u64.

**Material section**: material id i32, property count u32. Then the properties: tag u32, component type u32, component
count u32, reserved u32, data padded to 8 bytes. Tags: `1` ambient, `2` diffuse and `3` specular colour (3 × u8), `4`
specular coefficient (f32), `5` transparency (u8), `6` illumination (i32), `16` ambient, `17` diffuse, `18` specular,
`19` alpha and `20` bump texture (3 × i32: texture id, width, height). Others are skipped.

**Texture section**: texture id i32, width i32, height i32, size of this header u32 (`24`), image length u64, image bytes.

## Implementation steps

Rules for every task: follow `CLAUDE.md` (very large files, conventions, Javadoc, named constants and seeded randomisers in
tests). Keep all quality baselines at 0. Do not commit `build-info.properties`. Use JDK 21.

### Group 1 — Parallelizable: yes (one task)

- [x] **Task 1. Move the chunk limit to `Loader`** _(java)_
  Done: Loader, LoaderOBJ, LoaderPLY, LoaderSTL, LoaderBinary, new ChunkArrays; tests in LoaderTest and ChunkArraysTest (Loader and ChunkArrays 100% line and branch coverage; 2346 tests pass; no new Checkstyle, PMD, CPD or SpotBugs issues).
  - [x] Task 1.1. In `Loader.java` add `public static final int` constants `MAX_VERTICES_16_BIT_INDICES = 65535`,
    `MAX_VERTICES_24_BIT_INDICES = 16777215`, `UNLIMITED_VERTICES = Integer.MAX_VALUE`,
    `DEFAULT_MAX_VERTICES_IN_CHUNK = MAX_VERTICES_16_BIT_INDICES` and `MIN_MAX_VERTICES_IN_CHUNK = 1`. The Javadoc says
    which renderers each limit fits (table of the ticket).
  - [x] Task 1.2. In `Loader.java` add the private field `maxVerticesInChunk` (default in every constructor),
    `public int getMaxVerticesInChunk()`, `public void setMaxVerticesInChunk(int) throws LockedException`, and the
    package-private `internalSetMaxVerticesInChunk(int)` for constructors (`IllegalArgumentException` below the minimum).
  - [x] Task 1.3. Add the package-private `int getEffectiveMaxVerticesInChunk()`: the minimum of `maxVerticesInChunk` and
    `MAX_VERTICES_IN_ARRAYS = (Integer.MAX_VALUE - 8) / 4`, so that `4 * vertices` never overflows.
  - [x] Task 1.4. Remove the moved constants, field, getter, setter and private method from `LoaderOBJ`, `LoaderPLY` and
    `LoaderSTL`. `LoaderOBJ.DEFAULT_MAX_VERTICES_IN_CHUNK` still compiles because it is inherited. Keep
    `DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK` and its accessors where they are. The iterators use
    `getEffectiveMaxVerticesInChunk()`.
  - [x] Task 1.5. `LoaderBinary` constructors set `UNLIMITED_VERTICES` (documented). The limit has no effect until Task 7.
  - [x] Task 1.6. Tests in `LoaderTest`: constants, default of each loader, setter, `IllegalArgumentException`,
    `LockedException`, effective limit.
  - [x] Task 1.7. Create the package-private final class `ChunkArrays.java` with
    `static int initialCapacity(int maxVertices)` (minimum of the limit and 65535) and
    `static int grow(int capacity, long required, int max)` (at least `required`, otherwise 1.5 times the capacity, never
    over `max`, computed with `long`), plus `MAX_ARRAY_LENGTH = Integer.MAX_VALUE - 8`. `grow` throws `LoaderException` if
    `required > max`. Add `ChunkArraysTest`.

### Group 2 — Parallelizable: yes

Each task edits one loader and its own test class. All of them use `ChunkArrays` from Task 1.7.

- [x] **Task 2. Growing chunk buffers in `LoaderOBJ`** _(java)_ — implemented in LoaderOBJ.java, tests in LoaderOBJTest.java; LoaderOBJTest* passes; group validation pending
  - [x] Task 2.1. In the iterator of `LoaderOBJ`, size the vertex arrays with `initialCapacity` and grow them together
    with `Arrays.copyOf` when a vertex does not fit. Make `increaseIndicesArraySize()` use `grow`.
  - [x] Task 2.2. Use `long` arithmetic where vertices or indices are compared with the limit. Close the chunk also when
    its indices would exceed `MAX_ARRAY_LENGTH`.
  - [x] Task 2.3. Tests in `LoaderOBJTest`: a generated mesh with more than 65535 vertices loads in one chunk with
    `UNLIMITED_VERTICES` and with `MAX_VERTICES_24_BIT_INDICES`, with the same geometry as with the default limit; there
    is one chunk per material; a small mesh loads with `UNLIMITED_VERTICES`.
- [x] **Task 3. Growing chunk buffers in `LoaderPLY`** _(java)_ — implemented, tests added; group validation pending.
  - [x] Task 3.1. Same change as Tasks 2.1 and 2.2 in `LoaderPLY`, including `colorsInChunkArray`,
    `textureCoordsInChunkArray`, `originalIndicesInChunkArray` (`long[]`) and point clouds (`readVerticesIntoChunk`).
  - [x] Task 3.2. Tests in `LoaderPLYTest`: as Task 2.3 with a binary PLY (`PLYTestFileBuilder`), and a point cloud with
    more than 65535 vertices in one chunk.
- [x] **Task 4. Growing chunk buffers in `LoaderSTL`** _(java)_
  Done: LoaderSTL, LoaderSTLTest; LoaderSTLTest passes; group validation pending.
  - [x] Task 4.1. Same change in `LoaderSTL`, including `colorsInChunkArray` (allocated on the first coloured facet) and
    `firstNormalsInChunkArray`. Keep the chunk boundary (`verticesInChunk + 3 >= limit`) as it is.
  - [x] Task 4.2. Tests in `LoaderSTLTest`: as Task 2.3 for ASCII and binary, with and without merged vertices.

### Group 3 — Parallelizable: no — Tasks 6 and 7 use the classes of Task 5, and both edit `LoaderBinary`

The writer still writes v2 in this group, so v3 files come from a test builder.

- [x] **Task 5. Format constants, detection and test builder** _(java)_ — implemented: BinaryV3Format, MeshFormat, MeshFormatDetector, Loader.create, BinaryV3TestFileBuilder and tests; group validation pending
  - [x] Task 5.1. Create the package-private final class `BinaryV3Format.java` with every constant of the layout above
    (magic, sizes, section types, semantics, component types, material tags, primitive types, flags) and
    `static long align(long position)` (next multiple of 8). Add `BinaryV3FormatTest`.
  - [x] Task 5.2. Add `MESH_FORMAT_BINARY3` at the end of `MeshFormat`. Detect the magic in `MeshFormatDetector` and
    return `LoaderBinary` for it in `Loader.create`. Update `MeshFormatTest`, `MeshFormatDetectorTest` and `LoaderTest`.
  - [x] Task 5.3. Create the test helper `BinaryV3TestFileBuilder` in `src/test/java`. It writes v3 files from the
    specification **with literal values, not with the constants of `BinaryV3Format`**, so that it checks them. It supports
    both byte orders, CRC, unknown sections, attributes and properties, and corrupted fields.
- [x] **Task 6. Read v3 in `LoaderBinary`** _(java)_ — implemented: BinaryV3Reader (new), LoaderBinary, tests in LoaderBinaryTest and BinaryV3ReaderTest; group validation pending
  - [x] Task 6.1. Detect the version when the file is set (constructors and an override of `setFile`) and return it in
    `getMeshFormat()` (`MESH_FORMAT_BINARY3` without a file). `isValidFile()` and `load()` seek to the start first. For v3,
    `isValidFile()` checks magic, version, byte order, sizes, table of contents within the file, and file length.
  - [x] Task 6.2. Create the package-private `BinaryV3Reader.java`, which parses the header, entries, materials and
    chunks using `reader`. It reads the entry of a chunk when it is needed, never the whole table of contents. Every
    offset, size and count is validated with `long` arithmetic before allocating memory: inside the file, multiple of the
    component size, consistent with the element count, and indices lower than the vertex count. Any violation throws
    `LoaderException`.
  - [x] Task 6.3. Read arrays through one reusable 64 KB buffer and its `FloatBuffer`, `ShortBuffer` or `IntBuffer` view
    into the destination array, so the heap holds each array once and arrays over 2 GB work. 16-bit indices are read as
    unsigned.
  - [x] Task 6.4. `load()` reads the materials once (chunks share the `Material` instance) and delivers textures to
    `LoaderListenerBinary` as v2 does, skipping them without a listener. Extract the texture copy so that v2 and v3 share
    it, with a `long` counter.
  - [x] Task 6.5. The v3 iterator returns chunks in order, notifies progress after each array, calls `onLoadEnd` and
    unlocks at the end. A file without chunks ends at once and unlocks. Verify CRC32 (header flag) before decoding each
    section.
  - [x] Task 6.6. Tests in `LoaderBinaryTest`: both byte orders; 16 and 32-bit indices; over 65535 vertices; every
    material property; shared material; textures with and without listener; point cloud; unknown section, attribute,
    property, larger header and larger entries are skipped; wrong CRC, truncated file and every corrupted field throw
    `LoaderException` and unlock; `isValidFile()` then `load()`; a second `load()`; streamed reader
    (`setFileSizeLimitToKeepInMemory`). Existing v2 tests keep passing.
- [x] **Task 7. Split stored chunks over the limit in `LoaderBinary`** _(java)_ — implemented: ChunkSplitter (new), LoaderBinary, BinaryV3Reader, tests in LoaderBinaryTest and ChunkSplitterTest; group validation pending
  - [x] Task 7.1. When a stored chunk (v2 or v3) has more vertices than `maxVerticesInChunk`, return it as several chunks.
    Indexed chunks: take whole triangles in order while the new vertices fit, with a map from stored to new index. Chunks
    without indices: consecutive ranges of vertices.
  - [x] Task 7.2. Memory is bounded by the limit and not by the stored chunk: read the indices through the 64 KB buffer,
    and then read only the attributes of the vertices of the new chunk, seeking to
    `array offset + index * element size`. Use the array offsets of v2 in the same way, so there is one implementation.
  - [x] Task 7.3. Each resulting chunk has its own bounding box and the material of the stored one. A limit under 3 with
    triangles throws `LoaderException`. Chunks within the limit take the fast path of Task 6 unchanged.
  - [x] Task 7.4. Tests in `LoaderBinaryTest`: the triangles and attributes of the split chunks equal the original ones
    in order (v2 and v3, random index order with the `SEED` constant), point cloud, limit under 3, default returns chunks
    as stored.

### Group 4 — Parallelizable: yes (one task)

- [x] **Task 8. Write v3 in `MeshWriterBinary`** _(java)_
  Done: MeshWriterBinary, new BinaryV3Writer; tests in MeshWriterBinaryTest (new v3 tests) and adapted LoaderBinaryTest, LoaderIteratorPLYTest, MeshWriterJsonTest, MeshFormatDetectorTest. Coverage: BinaryV3Writer 100% line and branch, MeshWriterBinary 99% line (138/158 branches), project 98.7% line and 92.9% branch; 2673 tests pass; Checkstyle main and test, PMD, CPD and SpotBugs all 0.
  - [x] Task 8.1. Replace the constructors by `MeshWriterBinary(Loader, File)` and
    `MeshWriterBinary(Loader, File, MeshWriterListener)`. Add `getFile()`, override `isReady()` (loader and file set) and
    document that `getStream()` returns `null`.
  - [x] Task 8.2. Add `public static final byte VERSION_2 = 2`, `VERSION_3 = 3`, change `VERSION` to `VERSION_3`
    (default), and add `getVersion`/`setVersion` (`IllegalArgumentException` for others), `getEndianType`/`setEndianType`
    (default `LITTLE_ENDIAN_TYPE`, ignored by v2) and `isChecksumEnabled`/`setChecksumEnabled` (default `false`, ignored
    by v2). Setters throw `LockedException` while writing.
  - [x] Task 8.3. `write()` throws `IOException` before touching the output if it is the file of the loader
    (`Files.isSameFile`), truncates an existing file, always closes it and always unlocks (`finally`).
  - [x] Task 8.4. Create the package-private `BinaryV3Writer.java` over a `FileChannel`, with one reusable 64 KB
    `ByteBuffer` in the chosen byte order and a `long` position. It writes 80 zeros, the sections in the order they
    arrive, the materials, the table of contents and finally the header at offset 0. Table of contents entries are kept in
    growing `long[]` arrays (24 bytes per chunk, the only data that grows with the file).
  - [x] Task 8.5. Chunks: index width is 16-bit up to 65535 vertices and 32-bit over it; primitive type is points when
    indices are `null`, triangles otherwise. Throw `LoaderException` if an index is not lower than the vertex count, or if
    an array length is not a multiple of the vertex count. Update the global bounding box.
  - [x] Task 8.6. Materials: encode to bytes and keep them once by content, in memory until they are written. Textures:
    `processTextureFile` writes a section and throws `IOException` if the copied length differs from the file length.
  - [x] Task 8.7. v2 stays in `MeshWriterBinary` on a buffered stream over the file. Before writing a chunk with more than
    65535 vertices (or with an index over 65535) it throws `LoaderException` with a message naming the limit and v3.
    Remove the silent truncation.
  - [x] Task 8.8. Adapt the tests that use the old constructors (`MeshWriterBinaryTest`, `LoaderBinaryTest`,
    `MeshWriterJsonTest`, `LoaderIteratorPLYTest`, `MeshFormatDetectorTest`) with `@TempDir` files. Tests that check v2
    bytes select `VERSION_2`.
  - [x] Task 8.9. New tests in `MeshWriterBinaryTest`: round trip of a chunk with more than 65535 vertices without loss
    (every array, bounding box, material, textures) in both byte orders, with and without CRC; 65535 vertices use 16-bit
    indices and 65536 use 32-bit; header and table of contents read with literal offsets; every array is aligned and
    equal through `asFloatBuffer`/`asIntBuffer` views of the mapped file; a material shared by several chunks is stored
    once; v2 throws and unlocks over the limit; v2 to v3 conversion; failure leaves an invalid file; output equal to the
    source file throws and leaves it intact.

### Group 5 — Parallelizable: no — both measure the final code, and Task 9 can change it

- [x] **Task 9. Measure load times** _(java)_
  Progress note (Task 9; benchmark code, data and develop worktree lived in the scratchpad, now deleted; no repository code changed). Machine: 10 cores, 32 GB, JDK 21, `-Xmx8g` unless stated; page cache warm; medians of 7 loads after 2-3 warm-ups (40 loads for v2/v3 comparison). Mesh: grid, 4,999,122 triangles, 2.5M vertices (PLY/OBJ/STL generated independently of the library); v2/v3 files written from the PLY by `MeshWriterBinary`.
  - [x] Task 9.1. Sizes and writing (median of 5 writes, includes loading the PLY in a cold JVM): v2 limit 65535: 60,770,226 B, 1193 ms; v3 limit 65535: 60,774,008 B, 1097 ms; v3 `UNLIMITED_VERTICES` (1 chunk): 90,022,368 B, 1354 ms. Loads (median, ms): v2 65535 = 15 (40 runs: 12), v3 65535 = 14 (40 runs: 12-13), v3 unlimited = 15 (1 chunk); v3 unlimited file split to 65535 = 97; v2 file split to 20000 = 108. First (cold JVM) load: v2 34 ms, v3 27 ms.
  - [x] Task 9.2. `-Xmx200m`: v2 12 ms, v3 12 ms (40 chunks), v3 unlimited file split to 65535: 87 ms; all with the same triangle count. v3 file of 2,608,559,752 B (> 2^31; 73 chunks of up to 1M vertices; 144.5M triangles, written with `-Xmx1g` in 44.8 s): load with `-Xmx200m` median 711 ms (stored chunks), 3068 ms split to 65535 (1312 chunks); triangle count exact (144,500,000). Memory is bounded.
  - [x] Task 9.3. develop vs branch, default limit, median ms (default order / random face order): OBJ 6828 vs 7061 / 9517 vs 9421; PLY 1275 vs 1235 / 3861 vs 3594 (repeat run 3827 vs 3711; a first noisy run gave 4730 vs 5451, min 4391 vs 3838); STL 117 vs 111 / 98 vs 98. Chunk counts, vertices, triangles and checksums are identical. No measurable slowdown.
  - [x] Task 9.4. v3 is equal to v2 within noise (12 vs 12-13 ms; both memory-bound: a map plus one bulk copy of the whole file takes 7 ms), so v3 is not faster. Profiling conclusion: at most ~5 ms (60 MB) could be saved by a bulk read from the mapped section; not a clear gain, so NO code was changed (quality baselines and tests untouched).
  - [x] Task 9.5. Added after review: splitting a chunk with faces in random order (v3, one stored chunk, split to 65535). Each distant vertex cost a 64 KB read, so the time grew faster than the mesh. `ChunkSplitter` now ends a read window where the next vertex is over 1024 bytes away. 82M triangles, 41M vertices, 1.47 GB, `-Xmx200m`, one cold run: 49608 ms before, 16920 ms after (3748 chunks, same checksum). 5M triangles, `-Xmx1g`, median of 3: 988 ms before, 836 ms after (default order: 107 vs 95 ms).
- [x] **Task 10. Public API comparison** _(java)_
  Progress note (Task 10): `javap -protected` of every class in `target/classes` of develop vs this branch. Differences, all expected: (1) `Loader` gains `MAX_VERTICES_16_BIT_INDICES`, `MAX_VERTICES_24_BIT_INDICES`, `UNLIMITED_VERTICES`, `DEFAULT_MAX_VERTICES_IN_CHUNK`, `MIN_MAX_VERTICES_IN_CHUNK`, `getMaxVerticesInChunk()`, `setMaxVerticesInChunk(int) throws LockedException`; (2) `LoaderOBJ`, `LoaderPLY`, `LoaderSTL` lose the declaration of those two constants, the getter and the setter (still inherited from `Loader`; binary compatible through inheritance, source compatible); (3) `LoaderBinary` gains `setFile(File) throws LockedException, IOException`; (4) `MeshFormat.MESH_FORMAT_BINARY3`; (5) `MeshWriterBinary`: adds `VERSION_2`, `VERSION_3`, `DEFAULT_ENDIAN_TYPE`, `DEFAULT_CHECKSUM_ENABLED`, constructors `(Loader, File)` and `(Loader, File, MeshWriterListener)`, `getFile()`, `getStream()` (returns null), `isReady()`, `getVersion()`, `setVersion(byte)`, `getEndianType()`, `setEndianType(EndianType)`, `isChecksumEnabled()`, `setChecksumEnabled(boolean)`; removes constructors `(Loader, OutputStream)` and `(Loader, OutputStream, MeshWriterListener)` (incompatible, confirmed); `VERSION` keeps its signature but is now 3. New classes `BinaryV3Format`, `BinaryV3Reader` (+ nested), `BinaryV3Writer` (+ nested), `ChunkArrays`, `ChunkSplitter` (+ nested) and nested `LoaderBinary$LoaderIteratorBinaryV3` are all package-private. No other differences.
  - [x] Task 10.1. Done, see note.

### Group 6 — Parallelizable: yes (one task)

- [x] **Task 11. Documentation**
  Done: format-binary (v3 specification), reference, index, whats-new, nav, OBJ/PLY/STL/JSON pages, README, CHANGELOG, CLAUDE.md figures (2673 tests, 98.70% line, 92.90% branch); `npm run build` passes without warnings.
  - [x] Task 11.1. Rewrite `docs/modules/ROOT/pages/format-binary.adoc`: the v3 specification (tables above), writing
    (`File` constructors, version, byte order, CRC), loading, splitting, v2 compatibility and conversion.
  - [x] Task 11.2. `reference.adoc`: table of limits and renderers, v3 row in the robustness table, memory notes for high
    limits, and removal of the `isValidFile()` limitation. Update `index.adoc`, `format-obj.adoc`, `format-ply.adoc`,
    `format-stl.adoc`, `format-json.adoc` and `README.md` where they name binary v2, its constructors or
    `maxVerticesInChunk`.
  - [x] Task 11.3. `CHANGELOG.md` and `whats-new.adoc` (Unreleased): additions, the incompatible change of the
    `MeshWriterBinary` constructors, the new default version and the fixed corruption. Update the test and coverage
    figures in `CLAUDE.md` if they change.
  - [x] Task 11.4. Run `/iru-update-docs` to check the pages, and build with `cd docs && npm run build`.
