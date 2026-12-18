# Implementation plan — JSON v2: loader and writer that mirror binary v3

## Task summary

JSON can only be written today, and it loses non-finite values. This plan adds a small strict JSON parser (no new
library), a `LoaderJson` that reads v2 and the current v1 output, and a v2 of `WriterJson` with the same model as binary
v3, so that a mesh goes through JSON and back without loss. It is part of epic #41; the parser is reused by #48 and #55.

Decided with the user:
- **The writer uses no temporary file.** Textures and chunks are streamed as they arrive. The materials, the counts and
  the global bounding box are written after the chunks. The order of the fields is not mandatory for the loader.

Choices made (challenge them during review):
- **The last field, `footerOffset`, is the byte position of the `materials` key.** The loader needs the materials before
  it returns the first chunk. It reads the tail of the file, checks the position and jumps there, so it does not scan
  the whole file. If the field is missing or wrong (hand-made or reformatted file), it scans the file once instead.
- **Chunks refer to materials by position in the `materials` array** (`materialIndex`), as in binary v3, because ids of
  materials can clash.
- **Texture references of a material keep id, width and height**, as in binary v3. v1 only has the id, and a reference
  can exist without its image, so anything less would lose data.
- **Numeric arrays are JSON numbers by default**; `WriterJson.setBase64ArraysEnabled(true)` writes base64. Infinite
  values become `null` and are read back as `NaN` (as the ticket asks). Base64 keeps every value exactly.
- **v2 is always UTF-8** (RFC 8259). `setCharset` stays for v1; with v2, `write()` throws `LoaderException` when the
  charset is not UTF-8, instead of ignoring it.
- **`LoaderJson` returns chunks as stored by default** (`UNLIMITED_VERTICES`), like `LoaderBinary`. Only when the user
  sets a lower limit and a chunk exceeds it, its arrays are staged in a temporary little-endian file and divided with the
  existing `ChunkSplitter`, so memory stays bounded and there is one splitting algorithm. JSON numbers have no fixed
  size, so they cannot be read by position.
- **v1 is read too**: it shares the parser and most material keys. `Float.MAX_VALUE` stays as it is in v1 files, because
  it cannot be told from a real value.
- **The loader never downloads a remote texture.** It gives the URL and the id to the listener. `WriterJson` forwards
  them when the source is JSON; other writers report `TEXTURES` as lost.
- **Files that start with `{` are only taken as a mesh when their first keys match**, so glTF and Meshroom files are not
  confused with this format.
- **Malformed UTF-8 is an error in the parser.** The text readers replace it by `U+FFFD`, but the ticket asks for a
  strict parser.
- **Names of materials stay lost**, as in binary v3: `Material` has no name.

Not in scope: glTF, Meshroom, compression, downloading textures, names of materials.

Source: GitHub issue #54
Base branch: develop
Evidence: text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "A mesh round-trips JSON v2 to JSON v2, and binary v3 to JSON v2 to binary v3, with no loss." | unit tests `LoaderJsonTest`, `FormatConversionTest` (equal bytes of both files) | Task 5, Task 9 | text |
| 2 | "The parser has its own tests: escapes, unicode, nesting, number edge cases and malformed input." | unit test `JsonParserTest` | Task 1 | text |
| 3 | "Use no new runtime library. Write a small JSON parser": streaming, package-private, strict RFC 8259, UTF-8, numbers straight into arrays | unit test `JsonParserTest`; `pom.xml` has no new dependency | Task 1, Task 10 | text |
| 4 | "`"format": "irurueta-geometry-io"` and `"version": 2`, a global bounding box, and counts", `materials` and `textures` stored once | unit test `WriterJsonTest`, `JsonV2WriterTest` | Task 2, Task 3 | text |
| 5 | "`chunks`, each with: primitive type, name, bounding box and material id" and every array and extra attribute with the type tags of binary v3 | unit tests `JsonV2WriterTest`, `JsonV2ReaderTest` | Task 2, Task 4 | text |
| 6 | "Textures are embedded as base64 or referenced by URL or id, as today." | unit tests `WriterJsonTest`, `LoaderJsonTest` | Task 3, Task 5, Task 8 | text |
| 7 | "Optionally, the large numeric arrays can be written as base64 of the little-endian binary layout" | unit tests `JsonV2WriterTest`, `JsonV2ReaderTest` | Task 2, Task 4 | text |
| 8 | "Write `NaN` and infinite values as `null` [...] The loader reads `null` back as `NaN`." | unit tests `JsonV2WriterTest`, `JsonV2ReaderTest` | Task 2, Task 4 | text |
| 9 | "It also reads the current output (v1 [...])" | unit test `LoaderJsonTest` with files written as v1 | Task 6 | text |
| 10 | "Add `MeshFormat.MESH_FORMAT_JSON`, auto-detection in the loader factory (#44), and conversion matrix entries (#47)." | unit tests `MeshFormatDetectorTest`, `LoaderTest`, `FormatConversionTest` | Task 5, Task 9, Task 11 | text |
| 11 | "`WriterJson` writes v2 by default and can still write v1 [...] Keep its texture embedding and remote URL options." | unit test `WriterJsonTest`; v1 bytes equal to `develop` | Task 3, Task 10 | text |
| 12 | "Document the schema in `format-json.adoc`, and ideally publish a JSON Schema file." | `cd docs && npm run build`; written files validated against the schema | Task 11 | text |
| 13 | derived: very large files are read and written with bounded memory and no quadratic time (project rule) | benchmark with `-Xmx200m` and a file over 2 GB | Task 7, Task 10 | text |
| 14 | derived: the public API only grows | `javap -protected` against `develop` | Task 10 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Main paths are relative to
`src/main/java/com/irurueta/geometry/io/`, and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines are
all 0 (see `CLAUDE.md`).

- `WriterJson` writes v1 through a `BufferedWriter`: `textures` first (they always arrive before the first chunk), then
  `chunks` with the whole material in each one, then `minCorner` / `maxCorner`. `finiteFloat` replaces non-finite values.
  Images are read whole into memory with one `read` call. Remote URLs and ids are not escaped.
- `Writer.runWriting` has the life cycle (locks, listener, lost features, `abandonLoading`). Its inner class `Listeners`
  implements `LoaderListenerBinary` and passes each received image to `processTextureFile(Texture, File)`.
- `BinaryV3Writer.writeChunk` is the model to mirror: `ChunkChecks.check(chunk)` validates and returns the vertex count,
  the primitive type falls back to triangles or points by the indices, and materials are stored once by content.
- `BinaryV3Format` has the component types (`5121`, `5123`, `5125`, `5126`).
- `LoaderBinary` / `BinaryV3Reader` are the model of the loader: `detectVersion`, `loadReleasingLockOnFailure`,
  `readReleasingLockOnFailure`, textures copied to the file given by the listener, material instances shared by chunks,
  and the iterator that unlocks and calls `onLoadEnd` at the end.
- `ChunkSplitter(reader, StoredChunk, maxVertices)` divides a chunk whose arrays are at fixed positions of a reader.
- `BoundingBox.add(chunk)` already uses the transformed corners. `JsonText.quote` escapes a string.
- `AbstractFileReaderAndWriter` has `read(byte[], int, int)`, `seek`, `getPosition`. `MappedFileReaderAndWriter` reads
  files of any size out of the heap.
- `MeshFormat` has no JSON value; `Loader.create` has an exhaustive `switch` over it. `MeshFormatDetector` checks PLY,
  binary, STL and OBJ by content, and then the extension.
- `FormatConversionTest` has the matrix in `EXPECTED_LOST` (one row for each `Source`, one column for each `Target`).
  `JSON` is only a target and is excluded from `loadablePairs`.

### JSON v2 document (the specification that Tasks 2 to 8 and 11 implement)

Written without spaces and in this order. The loader accepts any order and white space, ignores unknown keys and rejects
repeated known keys.

```json
{"format":"irurueta-geometry-io","version":2,
 "textures":[{"id":3,"width":512,"height":512,"remoteUrl":"…","remoteId":"…","data":"<base64>"}],
 "chunks":[{
   "primitiveType":"TRIANGLES","name":"roof","materialIndex":0,
   "vertexCount":3,"indexCount":3,
   "minCorner":[0.0,0.0,0.0],"maxCorner":[1.0,1.0,0.0],"transform":[16 numbers, column-major],
   "indexComponentType":5123,"indices":[0,1,2],
   "positions":[…],"normals":[…],"textureCoords":[…],"colorComponents":3,"colors":[…],
   "textureCoords2":[…],"floatColors":[…],
   "attributes":[{"name":"confidence","componentType":5126,"components":1,"values":[…]}]}],
 "materials":[{"id":0,"ambientColor":[r,g,b],"diffuseColor":[…],"specularColor":[…],"specularCoefficient":1.0,
   "transparency":255,"illumination":"<name>","baseColor":[4],"metallic":0.0,"roughness":1.0,"emissiveColor":[3],
   "alphaMode":"MASK","alphaCutoff":0.5,"doubleSided":true,
   "textures":{"diffuse":{"id":3,"width":512,"height":512,
     "scale":[1.0,1.0],"offset":[0.0,0.0],"wrap":["REPEAT","REPEAT"],"textureCoordinatesSet":0}}}],
 "chunkCount":1,"materialCount":1,"textureCount":1,
 "minCorner":[…],"maxCorner":[…],"footerOffset":12345}
```

- Fields without data are omitted. `materials`, `textures`, `chunks`, the counts and `footerOffset` are always written.
  The global corners are omitted when no chunk has vertices. Sampling keys are written only when they are not the default.
- The scalars of a chunk go before its arrays, so the loader can allocate each array once. Counts are checked against
  the bytes left in the file before allocating (a JSON number takes at least 2 bytes with its separator).
- An array of numbers can be a string instead: base64 (RFC 4648, with padding) of little-endian values. Types: `f32` for
  the float arrays, `u8` for `colors`, and `indexComponentType` for `indices` (`5123` up to 65535 vertices, `5125` over
  it). `indexComponentType` is only written with base64.
- `null` is only valid as a float value (read as `NaN`). It is an error in indices, colours, counts and transforms.
- `footerOffset` is the byte position, from the start of the document, of the quote that opens the key `"materials"`.

## Implementation steps

Every task is implemented in Java 21 with Javadoc on every member, and JUnit 5 and Mockito tests that follow
`CLAUDE.md`. New classes are package-private unless stated. Temporary files in tests use `@TempDir`. Run the tests through
the `iru-gate-runner` agent (`iru-java-test` with the selector of the test class).

### Group 1 — Parallelizable: yes

- [x] **Task 1. Strict pull parser `JsonParser`** _(java)_ — implemented (`JsonParser.java`, `Base64Sink.java`, `JsonParserTest.java`); JsonParserTest 239 tests (99.1% line, 95.2% branch); no Checkstyle/PMD/CPD/SpotBugs findings
  - [x] Task 1.1. Create `JsonParser.java`: a pull parser over an `AbstractFileReaderAndWriter` and a range of bytes
    (`JsonParser(reader, long start, long end)`, so that #48 can read the JSON chunk of a `.glb`). One reusable 64 KB
    buffer and `long` positions; nothing grows with the file. Its Javadoc says that it is generic and knows nothing of meshes.
  - [x] Task 1.2. Methods: `peek()` (token type), `beginObject` / `endObject`, `beginArray` / `endArray`, `hasNext`,
    `nextName`, `nextString`, `nextBoolean`, `nextNull`, `nextInt`, `nextLong`, `nextFloat`, `nextDouble`, `skipValue`,
    `endDocument` (only white space may follow), `getPosition` and `seek(long position, int depth)` to continue at a
    stored value. Errors throw `LoaderException` with the byte position.
  - [x] Task 1.3. Strictness: no leading zeros, `+1`, `.5`, `1.`, `NaN`, comments, trailing commas, unescaped control
    characters or unknown escapes. Malformed UTF-8 is rejected, and an unpaired surrogate escape becomes `U+FFFD`. A BOM at
    the start is skipped. Nesting is limited to 512 levels and the length of a string in memory to a constant, both with a
    clear error.
  - [x] Task 1.4. Bulk methods: `float[] nextFloats(int expected)`, `int[] nextInts(int expected)`,
    `short[] nextUnsignedBytes(int expected)` (an expected length of -1 grows with `ChunkArrays.grow`), and
    `nextBase64(Base64Sink)`, which decodes a string by blocks, including its escapes (`\/` in v1), without keeping it in
    memory.
  - [x] Task 1.5. Numbers are parsed from the buffer without creating a `String`: up to 2^53 of mantissa and an exponent
    up to 22 with `double` arithmetic. Fall back to `Float.parseFloat` when that does not hold, when the result is subnormal
    or out of range, or when the `double` is within one unit of the midpoint of two floats (rounding twice would be wrong).
    A finite text that overflows `float` is an error. State the reason for a local parser in the Javadoc.
  - [x] Task 1.6. `JsonParserTest`: every escape, surrogate pairs, 1 to 4 byte UTF-8, tokens and characters that cross the
    end of the buffer, nesting at and over the limit, `-0`, subnormals, `Float.MAX_VALUE`, overflow, `long` limits, 100000
    seeded random floats equal to `Float.parseFloat`, every malformed input of Task 1.3, truncated documents, base64 with
    wrong padding or characters, and both readers (mapped and streamed).
- [x] **Task 2. `JsonV2Format` and `JsonV2Writer`** _(java)_ — implemented (`JsonV2Format.java`, `JsonV2Writer.java`, `JsonV2WriterTest.java`); JsonV2WriterTest 29 tests (99.5% line, 96.9% branch); no Checkstyle/PMD/CPD/SpotBugs findings.
  - [x] Task 2.1. Create `JsonV2Format.java` with the format name, the version and every key of the specification, used by
    the writer and the reader.
  - [x] Task 2.2. Create `JsonV2Writer.java` (`JsonV2Writer(OutputStream, boolean base64Arrays)`): writes UTF-8 bytes
    through one 64 KB buffer and counts the position in a `long`. Methods `beginTextures`, `writeTexture(Texture, String
    remoteUrl, String remoteId, File image)` (`image` is `null` when it is not embedded), `beginChunks`,
    `writeChunk(DataChunk)` and `finish()`. It does not close the stream.
  - [x] Task 2.3. Chunks: validate with `ChunkChecks.check`, reject colours out of 0 to 255, derive the primitive type
    as `BinaryV3Writer` does, and update a `BoundingBox`. Materials are kept once by content (their encoded text), as in
    `BinaryV3Writer.registerMaterial`. All strings go through `JsonText.quote`.
  - [x] Task 2.4. Base64 of arrays and images is encoded by blocks whose size is a multiple of 3 bytes, with
    `java.util.Base64`, so nothing is held whole in memory. An image whose copied bytes differ from its length throws
    `IOException`.
  - [x] Task 2.5. `JsonV2WriterTest`: exact text of small documents (with and without each field), both encodings, `null`
    for non-finite values, 65535 and 65536 vertices, a material shared by chunks stored once, a material that differs only
    in the size of a texture stored twice, names with quotes and non-ASCII text, `footerOffset` equal to the position of
    `"materials"`, a mesh without chunks, and inconsistent chunks.

### Group 2 — Parallelizable: yes — they edit different files and both use only Group 1

- [x] **Task 3. Version 2 in `WriterJson`** _(java)_ — implemented (`WriterJson.java`, `WriterJsonTest.java` 88 tests, `LoaderIteratorPLYTest.java` selects `VERSION_1`); WriterJson 99.2% line, 92.6% branch; no Checkstyle/PMD/CPD/SpotBugs findings; full suite 4215 tests green.
  - [x] Task 3.1. Add `public static final int VERSION_1 = 1`, `VERSION_2 = 2`, `DEFAULT_VERSION = VERSION_2`,
    `DEFAULT_BASE64_ARRAYS = false`, `getVersion` / `setVersion` (`IllegalArgumentException` for others) and
    `isBase64ArraysEnabled` / `setBase64ArraysEnabled` (ignored by v1, documented). Setters throw `LockedException`.
  - [x] Task 3.2. `write()` uses `JsonV2Writer` for v2, with the same lost features, strict mode and texture options as v1.
    `processTextureFile` requests the remote URL and id as today and passes them on. With v2 and a charset that is not
    UTF-8 it throws `LoaderException` before writing.
  - [x] Task 3.3. The v1 code keeps its bytes for the same input. Only fix the remote URL and id, which are now escaped
    with `JsonText.quote`, and the image, which is read completely and by blocks. Correct the Javadoc of the charset.
  - [x] Task 3.4. `WriterJsonTest`: existing tests that check v1 text select `VERSION_1`; new tests of the default
    version, setters, every texture option in v2, charset, strict mode, a failure that unlocks, and escaped remote values. (`WriterJsonTest` updated, 88 tests pass.)
- [x] **Task 4. `JsonV2Reader`** _(java)_ — implemented (`JsonV2Reader.java`, `JsonV2ReaderTest.java`); JsonV2ReaderTest 251 tests (99.1% line, 96.7% branch); no Checkstyle/PMD/CPD/SpotBugs findings; full suite 4215 tests green.
  - [x] Task 4.1. Create `JsonV2Reader.java` over a `JsonParser`. `readStructure()` checks `format` and `version` and
    reads the first fields; when it reaches `chunks` without knowing the materials, it reads the last 64 bytes of the
    file, parses `"footerOffset":N}`, checks that `"materials"` is exactly at `N` and after the start of the chunks, and reads
    from there to the end of the document. If any check fails, it skips the chunks with the parser and reads what follows.
    It keeps the positions of `chunks` and `textures`.
  - [x] Task 4.2. `readTextures(TextureHandler)` gives id, size, remote URL, remote id and, when there is an image, a way
    to copy it by blocks. `readMaterials` creates each `Material` once, with every property of binary v3.
  - [x] Task 4.3. `hasNextChunk()` and `readChunk()`: read one element, accept both encodings for each array, and check the
    lengths against `vertexCount` and `indexCount`, every index, the material index, the colour components and the type
    tags. Missing counts are taken from the arrays. Corners that are missing are computed from the positions. Compare
    `chunkCount`, `materialCount` and `textureCount` with what was read. Any violation throws `LoaderException` before a
    large allocation.
  - [x] Task 4.4. `JsonV2ReaderTest` with literal documents (not written by `JsonV2Writer`): every field, any order of
    keys, white space, unknown keys, repeated keys, `footerOffset` missing, wrong, negative, over the file and pointing
    into a string, `null` values allowed and not allowed, both encodings, and every corrupted field.

### Group 3 — Parallelizable: no — every task edits `LoaderJson`, and Tasks 6 to 8 extend Task 5

- [x] **Task 5. `LoaderJson` and detection of the format** _(java)_ — implemented (LoaderJson, LoaderListenerJson, MeshFormat, Loader, MeshFormatDetector, tests; JsonV2Writer omits unknown texture sizes); group validation passed (group: 4473 tests, 98.98% line, 94.72% branch, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors, headers present).
  - [x] Task 5.1. Add `MESH_FORMAT_JSON` at the end of `MeshFormat`, and its case in `Loader.create`.
  - [x] Task 5.2. Create the public interface `LoaderListenerJson extends LoaderListener`, with `File
    onTextureReceived(LoaderJson, int textureId, int width, int height)`, `boolean onTextureDataAvailable(LoaderJson, File,
    int textureId, int width, int height)` and `default void onRemoteTexture(LoaderJson, int textureId, int width, int
    height, String remoteUrl, String remoteId)`.
  - [x] Task 5.3. Create the public class `LoaderJson extends Loader` with the four constructors of `LoaderBinary` and
    `UNLIMITED_VERTICES` by default. `load()` reads the structure, delivers the textures and returns an iterator that reads a
    chunk in each `next()`. It notifies progress by position, checks the end of the document after the last chunk, calls
    `onLoadEnd`, and unlocks at the end or on any failure. `load()` works again afterwards.
  - [x] Task 5.4. `isValidFile()` and `MeshFormatDetector` share one bounded check of the first 64 KB: after white space
    and an optional BOM, an object whose members include `"format":"irurueta-geometry-io"` (v2), or whose first key is
    `"textures"` with an empty array followed by `"chunks"` or with a first element that starts with `"id"` (v1). Detect it
    before STL and OBJ. Add the extension `.json` as the last resort.
  - [x] Task 5.5. Tests: `LoaderJsonTest` (life cycle, locks, listener, textures with and without listener, rejected
    texture, remote texture, files written by `WriterJson` in both encodings read back equal, JSON to JSON gives equal
    bytes, truncated file, streamed reader), `MeshFormatTest`, `MeshFormatDetectorTest` (v1, v2, glTF and Meshroom samples
    not detected by content) and `LoaderTest`.
- [x] **Task 6. Read v1 in `LoaderJson`** _(java)_ — implemented (`JsonMeshReader`, `AbstractJsonMeshReader`, `JsonV1Reader`, `JsonV2Reader`, `LoaderJson`, `JsonV1ReaderTest`, `LoaderJsonTest`); full suite 4392 tests green, 98.99% line / 94.63% branch, Checkstyle main/test, PMD, CPD, SpotBugs at 0; group validation passed (group: 4473 tests, 98.98% line, 94.72% branch, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors, headers present).
  - [x] Task 6.1. Create `JsonV1Reader.java` with the same package-private interface as `JsonV2Reader` (extract
    `JsonMeshReader`). It maps the v1 keys (`vertexPositions`, `vertexNormals`, `vertexTextureCoords`,
    `vertexTextureCoords2`, `vertexColors`, `vertexFloatColors`, `material` in each chunk, `<map>TextureId`,
    `<map>TextureSampling`). Share the reading of common material fields with v2. v1 never needs the footer.
  - [x] Task 6.2. Tests in `LoaderJsonTest`: files written with `VERSION_1` from every kind of chunk are read back; sizes of
    textures are taken from `textures` when the id is there; a v1 file converted to v2 keeps its data.
- [x] **Task 7. Divide chunks over the limit in `LoaderJson`** _(java)_ — implemented (`JsonStaging`, `JsonChunkStager`, `AbstractJsonMeshReader`, `JsonMeshReader`, `LoaderJson`, `JsonStagingTest`, `LoaderJsonTest`); full suite 4446 tests green, 98.98% line / 94.68% branch, Checkstyle main/test, PMD, CPD, SpotBugs at 0, Javadoc without errors; group validation passed (group: 4473 tests, 98.98% line, 94.72% branch, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors, headers present).
  - [x] Task 7.1. When `getEffectiveMaxVerticesInChunk()` is lower than the vertices of a chunk, copy its arrays by blocks
    from the parser to a temporary little-endian file, build a `ChunkSplitter.StoredChunk` over it and return the pieces.
    Reuse the file for later chunks. Delete it at the end, on failure, and in `close()` / `abandonLoading()`.
  - [x] Task 7.2. When the limit was lowered and `vertexCount` is missing or comes after an array (v1, hand-made files),
    stage the arrays first and decide afterwards, so the whole chunk is never in the heap.
  - [x] Task 7.3. Tests: the pieces are equal to those of `LoaderBinary` for the same mesh and limit (numbers, base64 and v1,
    seeded random order of faces, points, lines, extra attributes); a limit lower than a primitive fails; no temporary file
    is left after the end, a failure or `close()`.
- [x] **Task 8. JSON as the source of every writer** _(java)_ — implemented (`Writer`, `WriterJson`, `WriterTest`, `WriterBinaryTest`, `WriterJsonTest`, `LoaderJsonTest`); full suite 4473 tests green, 98.98% line / 94.72% branch; group validation passed (group: 4473 tests, 98.98% line, 94.72% branch, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors, headers present).
  - [x] Task 8.1. `Writer.Listeners` also implements `LoaderListenerJson`, sharing the code of the binary callbacks. Add the
    package-private hook `boolean processRemoteTexture(Texture, String url, String id)` (`false` by default, which records
    `TEXTURES` as lost). `WriterJson` overrides it and writes the URL and the id.
  - [x] Task 8.2. Check every place that depends on the source being `LoaderBinary`
    (`grep -n "LoaderBinary" Writer*.java TextureOutput.java MaterialWriterOBJ.java`).
  - [x] Task 8.3. Tests in `WriterTest`, `WriterBinaryTest` and `WriterJsonTest` with JSON sources: embedded and remote
    textures, with and without listener, and strict mode.

### Group 4 — Parallelizable: yes (one task)

- [x] **Task 9. Conversion matrix and round trips** _(java)_ — only `FormatConversionTest` changed (152 tests, all
  green; full suite 4532 tests, 0 failures; checkstyle-test 0; Javadoc no errors; no `src/main` change, no bug found).
  - [x] Task 9.1. In `FormatConversionTest` add the sources `JSON_V2` and `JSON_V1` and the targets `JSON` (v2) and
    `JSON_V1`, with their cells in `EXPECTED_LOST`, and include JSON in `loadablePairs` and `fixtureConversions`.
  - [x] Task 9.2. Round trip binary v3 → JSON v2 → binary v3 with every kind of data (several chunks, shared materials,
    textures, names, attributes, transform, 16 and 32-bit indices) in both encodings: the bytes of both binary files are
    equal. Use a transform that is already normalised, as binary v3 also normalises it. Check infinite values only with
    base64.

### Group 5 — Parallelizable: yes (one task)

- [x] **Task 10. Performance, API and compatibility checks** _(java)_ — done. One fix: `JsonParser.readString` skips plain ASCII
  bytes of a discarded string with a tight loop (`skipPlainStringBytes`), 5x faster for embedded images (see results);
  test in `JsonParserTest` (3 tests). Full suite 4536 tests, 98.98% line / 94.74% branch, Checkstyle main+test, PMD, CPD,
  SpotBugs 0, Javadoc main+test without errors.
  - [x] Task 10.1. With generated meshes in the scratchpad (nothing is committed): write and load v2 with numbers and with
    base64, `-Xmx200m`, one file over 2 GB, faces in default and random order, with the default limit and with 65535
    vertices. Compare with binary v3 and, for writing, with v1 on `develop`. Profile and fix what is clearly slow. Check
    that a valid `footerOffset` avoids the scan, and how long the scan takes without it. Record the results in this plan.
  - [x] Task 10.2. Compare `javap -protected` with `develop`: only additions. `VERSION_1` files are equal to those of
    `develop` for the fixtures. `pom.xml` has no new dependency.

  **Results** (Apple silicon Mac, JDK 21, `-Xmx200m`, grid meshes generated as binary PLY and converted; "heap" is the peak
  of used heap sampled every 20 ms, garbage included; the default limit of binary sources is already 65535 vertices, so
  "default" and "65535" give identical files and times). Grid meshes: S = 2.25 M vertices / 4.5 M faces (1500x1500),
  B = 49 M vertices / 98 M faces (7000x7000), R = 36 M vertices / 72 M faces (6000x6000). seq = faces in grid order,
  rnd = faces in pseudo-random order.

  | Case | File size | Time | Heap peak |
  |---|---|---|---|
  | S seq write v3 binary from PLY | 54.6 MB | 950 ms | 158 MB |
  | S seq write JSON v2 numbers | 141.6 MB | 528 ms | 128 MB |
  | S seq write JSON v2 base64 | 72.8 MB | 107 ms | 122 MB |
  | S seq write JSON v1 (new / develop) | 141.55 MB (bytes equal) | 537 / 543 ms | 135 / 129 MB |
  | S seq load v3 binary (36 chunks) | | 44 ms | 14 MB |
  | S seq load JSON v2 numbers / base64 | | 382 / 183 ms | 93 / 92 MB |
  | S seq load, limit 10000 (281 chunks): binary / v2 numbers / v2 base64 / v1 | | 168 / 590 / 325 / 764 ms | 54 / 65 / 67 / 65 MB |
  | S rnd write v3 binary from PLY | 188.8 MB | 2885 ms | 192 MB |
  | S rnd write JSON v2 numbers / base64 | 446.6 / 251.7 MB | 1964 / 176 ms | 121 / 166 MB |
  | S rnd write JSON v1 (new / develop) | 446.58 MB (bytes equal) | 2076 / 2049 ms | 127 / 126 MB |
  | S rnd load v3 binary (206 chunks) | | 59 ms | 22 MB |
  | S rnd load JSON v2 numbers / base64 | | 1268 / 515 ms | 117 / 118 MB |
  | S rnd load, limit 10000 (1440 chunks): binary / v2 numbers / v2 base64 / v1 | | 209 / 1694 / 754 / 1590 ms | 114 / 120 / 114 / 120 MB |
  | B seq write v3 binary from PLY (1.86 GB PLY) | 1.25 GB | 21.2 s | 167 MB |
  | B seq write JSON v2 base64 | 1.66 GB | 0.94 s | 142 MB |
  | B seq write JSON v2 numbers | **3.25 GB** | 11.0 s | 139 MB |
  | B seq write JSON v1 (new / develop) | 3.245 GB (bytes equal) | 11.9 / 10.8 s | 137 / 136 MB |
  | B seq load v3 binary (838 chunks, 54.9 M vertices) | | 0.28 s | 90 MB |
  | B seq load JSON v2 base64 / numbers | | 3.3 / 8.1 s | 89 / 90 MB |
  | B seq load JSON v1 | | 9.3 s | 106 MB |
  | B seq load, limit 10000 (10045 chunks): v2 numbers / v2 base64 / v1 | | 11.3 / 5.9 / 11.1 s | 122 / 122 / 121 MB |
  | R rnd write v3 binary from PLY (3.0 GB output) | 3.02 GB | 46.6 s | 185 MB |
  | R rnd write JSON v2 numbers | **7.22 GB** | 30.4 s | 129 MB |
  | R rnd write JSON v2 base64 | **4.03 GB** | 4.5 s | 196 MB |
  | R rnd write JSON v1 | 7.22 GB | 32.7 s | 128 MB |
  | R rnd load v3 binary (3295 chunks, 215.9 M vertices) | | 0.43 s | 117 MB |
  | R rnd load JSON v2 numbers / base64 | | 19.6 / 8.0 s | 118 / 117 MB |
  | R rnd load JSON v2 numbers, limit 10000 (23064 chunks) | | 24.6 s | 122 MB |

  `footerOffset` (load returns / first chunk available, before the fix of the string skipping below for B; S measured
  both before and after):

  | File | With valid footerOffset | Without it (scan of the chunks) |
  |---|---|---|
  | S seq v2 numbers (141.6 MB) | 18 / 47 ms | 310 / 330 ms (367 / 387 ms after the fix) |
  | S seq v2 base64 (72.8 MB) | 18 / 33 ms | 72 / 86 ms (77 / 91 ms) |
  | S rnd v2 numbers (446.6 MB) | 18 / 39 ms | 915 / 930 ms (1009 / 1023 ms) |
  | S rnd v2 base64 (251.7 MB) | 18 / 31 ms | 186 / 207 ms (181 / 191 ms) |
  | B seq v2 numbers (3.25 GB) | 18 / 47 ms | 6294 / 6316 ms |
  | B seq / R rnd v2 base64, R rnd numbers | 36 / 57, 20 / 33, 24 / 44 ms | not measured |

  So a valid `footerOffset` avoids the scan: opening takes about 20 ms whatever the size, with bounded memory; without it
  the cost is one pass over the file, about 0.5 GB/s for numbers (6.3 s for 3.25 GB) and about 1 GB/s for base64.

  Texture images: a 900 MB image embedded in a v2 document of 1.26 GB, `-Xmx200m`: loading and discarding it took 4191 ms
  before the fix and 822 ms after (the parser read it character by character to skip it); loading it and copying it to the
  file given by the listener took 6059 ms before and 2673 ms after. The image is read twice (skipped while the textures
  array is parsed, then decoded on demand), which is now cheap; reading it once would need the size and the listener
  before the data, which the format does not guarantee, so it is not worth the complexity.

  Other findings: v1 loading through the temporary staging file costs about 20% over the default (9.3 s without a limit
  and 11.1 s with limit 10000 on B), not clearly slow, so unchanged. JSON loading is 8 to 30 times slower than binary v3
  (text parsing), and base64 is 2 to 3 times faster than numbers to load and 10 times faster to write. Memory never
  grew with the size of the file (peak 90 to 196 MB with `-Xmx200m`, with files from 54 MB to 7.2 GB).

  Compatibility: `javap -protected` (every class of `target/classes`) against `develop`: no line removed except that the
  private inner class `Writer.Listeners` also implements `LoaderListenerJson`; the rest are added types and members
  (`LoaderJson`, `LoaderListenerJson`, `MeshFormat.MESH_FORMAT_JSON`, `WriterJson` version and base64 members, and
  package-private classes). `VERSION_1` output is byte-equal to `develop` for 14 fixtures (PLY ascii/binary, OBJ, STL,
  `pilarLittleEndian.ply`, `pitcher-bin.stl`, ...) and for the generated meshes above; textures were not embedded in that
  comparison (covered by `WriterJsonTest`). `git diff develop -- pom.xml` is empty.

### Group 6 — Parallelizable: yes (one task)

- [x] **Task 11. Documentation** — done (`format-json.adoc`, `mesh-v2.schema.json`, `conversion.adoc`, `index.adoc`, `reference.adoc`, `format-binary.adoc`, `whats-new.adoc`, `README.md`, `CHANGELOG.md`, `CLAUDE.md`). JSON Schema validated with Ajv 8 (scratchpad, no repo dependency): 13 files written by `WriterJson`/`JsonV2Writer` valid (numbers and base64, PLY/STL/OBJ fixtures, empty, lines, 32-bit indices, every material field, embedded and remote textures, JSON read and written again) and 6 negative cases rejected. `cd docs && npm run build` and Javadoc main+test without errors. Full suite 4536 tests, 98.98% line, 94.74% branch.
  - [x] Task 11.1. Rewrite `docs/modules/ROOT/pages/format-json.adoc`: the v2 specification, writing (version, encodings,
    textures, charset), loading, detection, splitting, remote textures, `footerOffset`, and v1 with its limits.
  - [x] Task 11.2. Publish the JSON Schema (draft 2020-12) as `docs/modules/ROOT/attachments/mesh-v2.schema.json` and link
    it. Validate files written by `WriterJson` against it with a validator run from the scratchpad, without adding a
    dependency. Record the result.
  - [x] Task 11.3. `conversion.adoc`: both tables and the rules, with JSON v2 and v1 as sources and targets, equal to
    `EXPECTED_LOST`.
  - [x] Task 11.4. `index.adoc`, `reference.adoc` (robustness, memory, figures of Task 10), `format-binary.adoc`,
    `whats-new.adoc`, `README.md` and `CHANGELOG.md`. Say clearly that the default output of `WriterJson` changes to v2 and
    how to keep v1.
  - [x] Task 11.5. `CLAUDE.md`: number of tests and coverage, and how the JSON parser treats malformed UTF-8. Build with
    `cd docs && npm run build`, and generate the Javadoc of main and tests with the command of `CLAUDE.md`, without errors.
