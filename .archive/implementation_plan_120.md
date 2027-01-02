# Implementation plan — USD: read USDC (binary crate) layers (#120)

## Task summary

Most real `.usdz` files have a USDC (binary crate) layer, and `USDZReader` rejects them. It must read them, plain (`.usdc`, `.usd`) or as the
root layer of a package, and give the same chunks and the same scene as the equivalent USDA layer, static and animated, with bounded memory,
files over 2 GB and a clear `GeometryDataException` for corrupt or unsupported files.

Decided with the user:
- **The whole issue in one branch and one pull request** (the three parts that the issue proposes: decoding, static scene, animation and very large files).
  The groups below keep that order, so each part can be reviewed alone.

Choices made (challenge them during review):
- **The crate parser calls `USDAParser.Handler`**, as the study proposed, so `USDASceneReader` and all that follows it is shared. `USDCTestReader` stays as it is:
  an independent decoder that the tests compare with.
- **Positional reads of a `FileChannel`, not `MappedFileAccess`**: decoding needs several cursors at once (values, and two over the same compressed bytes), and
  `MappedFileAccess` has one; a mapped temporary file cannot be deleted in Windows either. The reason goes in the Javadoc, and the speed is measured (Task 11).
- **Floats are equal to those of the text.** A `float` 0.1 is 0.1 (`double`) in text and 0.10000000149 if it is widened. Where the scene keeps a `double`, a crate float is
  converted through its shortest decimal form, which is what `usdcat` writes. Arrays staged as `float` take the value directly, without that cost.
- **Splines are rejected only where the scene would change**: if the handler skips the time samples of an attribute, its spline is skipped too; otherwise it fails. The same rule
  applies to array edits and animation blocks.
- **Limits of memory against small files that expand** (compressed or shared data, which text cannot have): at most `max(16M, bytes of the layer)` numbers are kept in the heap by heap
  sinks, and the sections are rejected, before allocating, when the heap they need is over half of `Runtime.maxMemory()`. Staged arrays go to disk and have no such limit.
- **No file of the OpenUSD test suite is committed** (its licence needs notices, and no per-file licence was checked). Files of another tool are from the USD working group assets, CC0
  (`AnimatedTriangle`, `RoughnessTest`) and CC BY 4.0 with attribution (`BoxAnimated`, `RiggedSimple`). Version 0.7.0 is tested with a fixture whose version is
  changed in memory (the layouts that are read are the same) and, outside the repository, with the real 0.7.0 samples.
- **Licence**: no code of OpenUSD is copied or translated. The format notes of #103 are the reference.

`$SP` below is `/private/tmp/claude-501/s/964510247391/scratchpad/issue-120`, outside the repository: `notes-format.md` (the format, **read it before Groups 2 to 5**),
`notes-samples.md`, `notes-measurements.md`, `samples/` (third-party files, never commit others than those named here), `measure/` (small layers of versions 0.8.0 to 0.12.0) and
`probe-src/` (programs of the study, e.g. a streaming decoder and a generator of large layers). If it is missing, the comment of #103 has the essentials.

Source: GitHub issue #120
Base branch: develop
Evidence: cli,text,screenshot,gif; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1. A USDA layer and its USDC conversion give equal chunks and an equal scene, static and animated, for fixtures that cover each item of requirement 4. Converted fixtures are committed; tests do not run `usdcat`." | unit test `USDCReadingTest` | Task 2, Task 7, Task 8, Task 9 | text |
| 2 | "AC2. At least one file written by a tool other than this library and `usdcat`, with a licence that allows redistribution and its attribution recorded, is read." | unit test `USDCReadingTest`; `usd-samples.md` compared with the folder by a test | Task 9.3 | text |
| 3 | "AC3. Each accepted version that a sample or a conversion can produce is read; a version out of range fails with its number." | unit tests `USDCStructureTest`, `USDCReadingTest`; local run over the samples of #103 | Task 4, Task 9.4, Task 11.1 | text |
| 4 | "AC4. A generated layer with several million faces, in grid order and in random order, is read with `-Xmx200m`." | measure outside the repository | Task 11.2 | text |
| 5 | "AC5. A layer over 2 GB is read with a small heap, and time and memory are measured." | measure outside the repository | Task 11.3 | text |
| 6 | "AC6. Truncated files and files with wrong offsets, counts, indexes, LZ4 matches or value loops fail with `GeometryDataException`." | unit tests of each decoder and `USDCCorruptFileTest` | Task 1, Task 3, Task 4, Task 5, Task 6, Task 7, Task 10 | text |
| 7 | "AC7. `pom.xml` has no new dependency." | `git diff develop -- pom.xml` is empty | Task 13.3 | text |
| 8 | "AC8. The public API only grows (`javap -protected` against `develop`), and USDA files give the same chunks as before. All previous tests pass, except those that expect USDC to be rejected." | `javap` comparison; full build; `git diff develop -- src/test` | Task 2, Task 8, Task 13 | text |
| 9 | "AC9. Quality baselines stay at zero (Checkstyle, PMD, CPD, SpotBugs)." | analysis of `CLAUDE.md` | Task 13.2 | text |
| 10 | "AC-DOC. `format-usdz.adoc`, `animations.adoc`, `whats-new.adoc` and the Javadoc of `USDZReader`." | `/iru-update-docs`, Antora and Javadoc builds | Task 8.5, Task 12 | none |
| 11 | derived (requirement 5): an array of any size is decoded with a heap that does not depend on its length, also over one LZ4 chunk | unit tests with small chunks; measure with an array of several chunks | Task 3, Task 5, Task 11.3 | text |

## Current code state

Java 21, Maven, one module, all quality baselines at 0. `MAIN` = `src/main/java/com/irurueta/geometry/io/internal/usd/`, `TEST` = the same under `src/test/java`, `RES` = `src/test/resources/usd/`.

- `MAIN/USDAParser.java`: text parser. Its nested `Handler` (`layerMetadata`, `beginPrim`, `attribute`, `arrayAttribute`, `timeSamples`, `isArraySkipped`, `connection`, `relationship`,
  `endPrim`), `ArraySink` (`integer`, `number`, `end`) and `TimeSampleSink` (`begin`, `value`, `endSample`) are what the crate parser must call. Values are `Long`, `Double`, `String`, `AssetPath`,
  `PrimPath`, `List`, `Map` and `null` (`None`). Limits: `MAX_IN_MEMORY_ELEMENTS` (65536), `MAX_PRIM_DEPTH` (256), `MAX_VALUE_DEPTH` (32). `isNumeric(type)` and `UNSUPPORTED_METADATA` are private.
- `MAIN/USDASceneReader.java` (2643 lines) implements `Handler`. Ties to text: `read(InputStream)`, `checkNotCrate`, the field `parser` and its `getLine()` (in `relationship`, both `error`, `errorOf`; also
  the `materialLine` fields and `Binding`, used in errors about missing materials).
- Sinks that stage `float`: `FloatSink` (in `USDASceneReader`) and `USDAFrames`. Sinks that keep `double` in the heap: those of `USDASampleSinks`, through `USDASamples`.
- `MAIN/USDZPackage.java`: uses `ZipFile`; `openRoot()` gives a stream. The JDK does not tell where the data of an entry starts.
- `USDZReader` (public): `isValidFile()` is false for crate; `startReading()` opens the layer, counts bytes in `CountingInputStream` for the first half of the progress, and builds the model and the scene.
- `MAIN/USDCCompression.java` and `USDCLayerWriter.java` write crate 0.8.0 and do not change. `USDFormat` has `USDC_MAGIC`, names of sections, types and attributes: reuse them.
- `TEST/USDCTestReader.java`: whole-file decoder without validation (`getSpecs`, `find`, `decompress`, `lz4Block`).
- Tests that expect the rejection: `USDZReaderTest.read_whenUsdcLayer_failsSayingItCannotBeRead` and `isValidFile_whenUsdaOrNot_returnsExpectedResult`, and the one of `USDASceneReaderTest` at line 1208.
- Fixtures in `RES`: `usdcat-animated-scene.usdc`, `usdcat-skinned-morphed.usdc` and `usdcat-value-types.usdc` with their `.usda` sources, other `authored-*.usda`, and `usdz-*.usdc` / `.usdz` of this library.
- `/usr/bin/usdcat` exists on this machine and not in CI. It writes 0.8.0 and raises the version when the content needs it.
- Precedents: `.archive/implementation_plan_103.md` (study), `_101.md` and `_102.md` (animated USDA).

## Implementation steps

All new classes are package-private and `final` in `internal.usd` unless stated, have complete Javadoc, and have a `*Test` in `TEST`. Every error of the input is a `GeometryDataException`; no count,
offset or size is used or allocated before checking it (beware of `long` overflow: compare with `Long.compareUnsigned` or by subtraction).

### Group 1 — Foundations

Parallelizable: yes

- [x] **Task 1. Random access to the bytes of a layer: `USDCInput`** _(java)_ — implemented (`USDCInput.java`, `USDCInputTest.java`); 100% line and branch coverage; no Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 1.1. Create `MAIN/USDCInput.java`, `Closeable`: a `FileChannel`, the offset of the layer in the file and its length. `cursor(long position, long limit)` gives an independent cursor.
  - [x] Task 1.2. Add the nested `Cursor`, with its own buffer (little-endian, 8 KB, smaller when its range is smaller) filled with positional reads: `position()`, `remaining()`, `seek(long)`, `skip(long)`, `readByte()`,
    `readInt()`, `readLong()`, `readFloat()`, `readDouble()`, `readFully(byte[], int, int)`. Positions are relative to the layer. Reading or seeking out of its range is a `GeometryDataException` with the position; a file
    that shrinks while it is read too.
  - [x] Task 1.3. Say in the Javadoc why `MappedFileAccess` is not used (see "Choices made").
  - [x] Task 1.4. `USDCInputTest`: values across the limit of the buffer, two interleaved cursors, a layer inside a larger file, positions over 2 GB (sparse file made with `RandomAccessFile.setLength` in `@TempDir`), reads and
    seeks out of range, negative and overflowing positions.
- [x] **Task 2. Make the scene reader independent of text** _(java)_ — `USDAParser`, `USDAFrames`, `USDASampleSinks`, `USDASceneReader`; tests in new `USDAFramesTest` and `USDASampleSinksTest` and added to `USDAParserTest` and `USDASceneReaderTest`; line coverage 96.6% to 100%; no Checkstyle/PMD/CPD/SpotBugs issues. `number(float)` of `FloatSink` and `PrimvarSink` is only reached by the crate parser: cover it in Tasks 7 to 9.
  - [x] Task 2.1. In `USDAParser.ArraySink` add `default void number(final float value)`, which calls `number(Double.parseDouble(Float.toString(value)))` (not finite values are widened), with the reason in its Javadoc. Override it in
    `FloatSink` and `USDAFrames` to take the `float` without conversion, and in `PrimvarSink` and the other wrappers to delegate.
  - [x] Task 2.2. Add to `ArraySink` a default method that tells whether the values are kept in the heap (`default boolean isInHeap()`, false; true in the sinks of `USDASampleSinks` that keep all the samples or an array). Task 7 uses it for the limit.
  - [x] Task 2.3. In `USDASceneReader` replace the uses of `parser.getLine()` by a location: text gives `Line N`, crate gives nothing, because the path of the prim is already in the message. Replace `materialLine` (`long`) by
    what is needed for the same message. **The messages of USDA do not change by one character.**
  - [x] Task 2.4. In `USDAParser` make `isNumeric` and the set of unsupported metadata package-private, for the crate parser.
  - [x] Task 2.5. Tests: `float` 0.1f reaches a heap sink as 0.1 and a staged one as 0.1f; `isInHeap` of each sink; existing tests of `USDASceneReaderTest` and `USDAParserTest` pass unmodified.

### Group 2 — Compression

Parallelizable: no — Task 3 is a single task that builds on Task 1

- [x] **Task 3. Streaming decoders: `USDCBlockDecoder` and `USDCIntegerDecoder`** _(java)_ — implemented (`USDCBlockDecoder.java`, `USDCIntegerDecoder.java`, `USDCBlockDecoderTest.java`, `USDCIntegerDecoderTest.java`), `USDCBlockDecoder` 100% line and branch coverage, `USDCIntegerDecoder` 99% line and 95% branch; no Checkstyle/PMD/CPD/SpotBugs issues, Javadoc builds.
  - [x] Task 3.1. `MAIN/USDCBlockDecoder.java`: decodes the framing (chunk count, then `int32` size and block of each chunk; 0 means one block) and the LZ4 blocks of a cursor, with a 64 KB window, without the whole input or output in
    the heap. `read(byte[], int, int)`, `readByte()`, `skip(long)`. Copy runs in blocks (`System.arraycopy`, and overlapping matches), not byte by byte.
  - [x] Task 3.2. Check: chunk count up to 127, chunk sizes inside the compressed size, literals inside the block, match offset not 0 and not before the start of the chunk, lengths that overflow, output over the size that is expected, and
    input that ends early.
  - [x] Task 3.3. `MAIN/USDCIntegerDecoder.java`: the integer coding for 32 and 64 bits over two `USDCBlockDecoder` of the same bytes, one for the two-bit codes and one that skips them and reads the differences. `nextInt()`, `nextLong()`, with
    wrap-around. A static check rejects a count that the compressed size cannot hold (LZ4 expands at most 255 times, and each byte of codes has 4 integers).
  - [x] Task 3.4. Tests: round trip with `USDCCompression` (also with several small chunks, using its package-private chunk size), blocks made by hand with plain and overlapping matches and matches at distance 65535, comparison with
    `USDCTestReader` on arrays of the `usdcat` fixtures, 64-bit coding, 0, 1 and many values, and one test for each check of 3.2 and 3.3.

### Group 3 — Structure

Parallelizable: no — Task 4 is a single task that builds on Group 2

- [x] **Task 4. Header and sections: `USDCValueRep` and `USDCStructure`** _(java)_ — implemented (`USDCValueRep.java`, `USDCStructure.java`, `USDCValueRepTest.java`, `USDCStructureTest.java`; type codes, bits, section names and spec types moved out of `USDCLayerWriter`; `USDCInput.length()` added). `USDCValueRep` 100% line and branch coverage, `USDCStructure` 99% line and 98% branch; no Checkstyle/PMD/CPD/SpotBugs issues, Javadoc builds, 14099 tests pass.
  - [x] Task 4.1. `MAIN/USDCValueRep.java`: static helpers over the `long` of a value representation (type code, array, inlined, compressed, array edit, payload) and constants of the type codes. Reuse those that `USDFormat` or
    `USDCLayerWriter` already have, moving them if needed, instead of repeating them.
  - [x] Task 4.2. `MAIN/USDCStructure.java`: reads the magic, the version (0.7.0 to 0.12.0, any patch; another one fails with `Unsupported USDC version X.Y.Z, expected 0.7.0 to 0.12.0`), the table of contents (limit of sections, ranges inside the
    layer, duplicated or missing known sections fail, unknown ones are ignored) and the six sections.
  - [x] Task 4.3. Compact storage, without a `String` for each path: tokens as `String[]` (UTF-8), strings, fields (`int[]` token, `long[]` value), field sets, paths as parent and element token `int[]` with a bit for properties, and specs by path
    (field set and type). `path(int)` builds the text on demand.
  - [x] Task 4.4. Checks: each count against the size of its section and its expansion limit; the heap that the sections need against half of `Runtime.maxMemory()` (injectable for tests), with a message that has both figures; token, string, field,
    field set and path indexes; field sets that end; tree of paths built without recursion, without loops or repeated paths, each entry visited once, depth up to `MAX_PRIM_DEPTH`; a single spec for each path; one pseudo-root.
  - [x] Task 4.5. `USDCStructureTest`: same paths, types and fields as `USDCTestReader.getSpecs()` for every `.usdc` of `RES`; versions 0.6.0, 0.13.0, 1.0.0 and 0.0.0 rejected with their number, 0.7.0 to 0.12.0 accepted (version bytes changed in
    memory); unknown section ignored; one test for each check.

### Group 4 — Values

Parallelizable: no — Task 6 uses the arrays of Task 5

- [x] **Task 5. Numeric arrays streamed to a sink: `USDCArrayReader`** _(java)_
  - [x] Task 5.1. `read(long rep, ArraySink sink)` for arrays of `uchar`, `int`, `uint`, `int64`, `uint64`, `half`, `float`, `double`, `timecode`, vectors, matrices and quaternions, flattened as in text: matrices by rows, and **quaternions with the real
    part first** (crate stores i, j, k, real). Payload 0 is an empty array. A `null` sink only checks the range.
  - [x] Task 5.2. Raw arrays by blocks through a cursor; compressed integers with `USDCIntegerDecoder`; compressed floats coded as integers (`i`) or with a table (`t`), whose size is checked against the count and a limit of elements in the heap, and
    each index against the table. The compressed bit with fewer than 16 elements means raw elements. Unsigned values that do not fit in a `long` fail.
  - [x] Task 5.3. Use `Float.float16ToFloat` for halves, and `integer` for integer types, `number(float)` for `half` and `float`, `number(double)` for `double`.
  - [x] Task 5.4. `USDCArrayReaderTest`: each type against `USDCTestReader` with `usdcat-value-types.usdc`, hand-made compressed floats in both codings, 64-bit integers, empty and short arrays, and counts, sizes, tables and indexes that are wrong.
- [x] **Task 6. Other values: `USDCValueReader`** _(java)_
  - [x] Task 6.1. `read(long rep)` gives the Java values of `USDAParser`: `bool` and integers as `Long`, `float` and `half` as the `double` of their shortest decimal form, tokens and strings as `String`, `AssetPath`, `PrimPath`, tuples and matrices as nested
    `List`, dictionaries as `LinkedHashMap`, `null` for a value block, and inlined forms of each type (see the table of `notes-format.md`).
  - [x] Task 6.2. Arrays that are kept in memory have at most `MAX_IN_MEMORY_ELEMENTS`; token, string, path and double vectors are read by position. Asset paths are token indexes when inlined and string indexes in arrays.
  - [x] Task 6.3. List operations of tokens, strings and paths, giving the items that text gives for the same field (`USDAParser` keeps only the last operation of a name: check with `usdcat` which order it writes and give the same result).
  - [x] Task 6.4. Time samples as a small object with the times and the position of the value representations, so that a sample is read alone. Times must be finite, and both counts equal and inside the layer. They are not kept in the heap: the
    times are read through a cursor.
  - [x] Task 6.5. Dictionaries and nested values with relative offsets: depth up to `MAX_VALUE_DEPTH`, and a total limit of values for each dictionary, because nested offsets that share data grow exponentially without a loop.
  - [x] Task 6.6. Types that are not decoded give a marker with the code, so the caller decides to skip them or to fail (requirement 3).
  - [x] Task 6.7. `USDCValueReaderTest`: each type and form with `usdcat-value-types.usdc` and the values of `authored-value-types.usda`, loops, shared nested data, and wrong offsets, counts and indexes.

### Group 5 — Parser

Parallelizable: no — Task 7 is a single task that builds on Groups 1 to 4

- [x] **Task 7. `USDCParser`: calls `USDAParser.Handler` for a layer** _(java)_ — implemented (`USDCParser.java`, `USDCParserTest.java`, `USDCTestLayer.java` that builds crafted layers; `USDAParser.parseSource` for values that no schema registers; `USDCStructure.fields` limited to 4096 fields; conversions `usdcat-{animated-nodes,skeleton,static-scene,vertex-animation}.usdc`). `USDCParser` 99.7% line and 95% branch coverage; no Checkstyle/PMD/CPD/SpotBugs issues, Javadoc builds, 14281 tests pass.
  - Differences from text left (for Tasks 8 and 9): numbers of numeric arrays arrive through `number`, also when whole; a float that a layer written by hand has with more digits than its shortest form (`0.70710678`) is the shortest one in crate (`0.70710677`), also as the `double` that the scene keeps, so Task 9.2 needs sources in shortest form; negative zero is kept in crate, and `usdcat` writes it `-0`, which the text parser reads as 0; a line that only declares a `custom` attribute before its samples, and the order of list edits of a relationship, are given as `usdcat` writes them; `ORDERED` lists of paths are skipped (the text parser fails on `reorder rel`); splines are skipped where samples are skipped (text rejects `.spline`); list operations of unregistered values are not given.
  - [x] Task 7.1. Visit the prims in the order of `primChildren` and the properties in the order of `properties`, with an explicit stack and without quadratic searches of children (index built once from the paths). Layer metadata first; `beginPrim`
    with specifier (`over` if missing), type, name and metadata; for each attribute the default value or `None` and its metadata, **then** the time samples, then the connections; relationships; `endPrim`.
  - [x] Task 7.2. Types as text spells them: map the legacy names (`Vec3f[]` = `float3[]`, `PointFloat[]` = `point3f[]`, `VectorFloat[]` = `vector3f[]`, `Matrix4d` = `matrix4d`, and the rest of each family, checking each with `usdcat` and listing
    in the Javadoc those not checked).
  - [x] Task 7.3. Choose the call as `USDAParser.parseAttribute` and `parseTimeSamples` do: numeric arrays to `arrayAttribute`, other arrays after `isArraySkipped`, samples to `timeSamples` (`SKIPPED_SAMPLES` does not decode, `null` fails with the same
    message as text), blocked values, and an error when the value does not fit a numeric type.
  - [x] Task 7.4. Reject wherever they are, as text does: `references`, `payload`, `inheritPaths`, `specializes`, `subLayers`, variant sets and selections, and relocates that are not empty, with the names that the messages of text use. Splines, array edits and
    animation blocks follow the rule of "Choices made". Other fields that are not needed are not decoded.
  - [x] Task 7.5. Limit of numbers in the heap, in total for the layer, for sinks with `isInHeap()`: checked with the count of the array before decoding it.
  - [x] Task 7.6. Every error has the path of the prim or property when there is one, once (`USDASceneReader.parse` also adds it). Progress: a `LongConsumer` with the bytes of the layer that were visited.
  - [x] Task 7.7. `USDCParserTest` with a recording handler: **the same sequence of calls and values as `USDAParser`** for each pair of fixtures (`authored-*.usda` and its conversion), and a test for each rejected construct, a spline that is skipped and
    one that fails, a missing type, a prim without specifier, legacy names, and children that are missing, repeated or of another parent.

### Group 6 — Reading files

Parallelizable: no — Task 8 is a single task that joins the previous ones

- [x] **Task 8. `USDZReader` reads USDC** _(java)_ — implemented (`USDZReader`, `USDASceneReader.read(Path, long, long, LongConsumer)`, `USDZPackage.rootLayer()` with record `Layer`, public `USDCStructure.isReadableHeader`, `USDFormat.USDC_HEADER_SIZE` public; tests in `USDZReaderTest`, `USDASceneReaderTest`, `USDZPackageTest`). Line/branch coverage: `USDZReader` 98/95%, `USDASceneReader` 99/94%, `USDZPackage` 99/88%, `USDCStructure` 100/98%; no Checkstyle/PMD/CPD/SpotBugs issues, Javadoc builds, 14306 tests pass.
  - Found while testing, for Task 9: the writers and `usdcat` write negative zero as `-0`, which the text parser reads as 0, so `number(float)` of `FloatSink` and `USDAFrames` (only reached by crate) drops the sign of zero. Negative zero in `double` arrays and single values of a crate layer is still kept.
  - [x] Task 8.1. `USDASceneReader`: a second entry point for a `USDCInput` that shares the body of `read(InputStream)` (staging, frames, closing on failure). Remove `checkNotCrate`, which is no longer reachable from `USDZReader`; a crate stream given to
    `read(InputStream)` fails as text that is not USDA.
  - [x] Task 8.2. `USDZPackage`: give the root layer as a range of the package when its entry is stored: parse the first local header, and check its name, method, flags and size against `ZipFile`. If anything does not fit (e.g. deflated), copy it to a temporary
    file, deleted when closing and after a failure. Images are not affected.
  - [x] Task 8.3. `USDZReader`: tell crate from text by the first bytes, in `isValidFile()` and in `startReading()`, for plain files and packages whatever their extension says. `isValidFile()` is true for a crate layer whose header is complete and whose
    version is accepted. Progress goes from 0 to `STAGING_PROGRESS` as with text and never goes back. Release channels and temporary files in every path.
  - [x] Task 8.4. Change only the three tests that expect the rejection, and add: plain and packaged layers of `USDZWriter` (USDC) give the same chunks as their USDA (also materials and textures, points and lines); deflated root; wrong extension; progress; no temporary
    files left after success, failure or `close()`; reading twice; deleting the file after closing.
  - [x] Task 8.5. Javadoc of `USDZReader` (what is read, versions, limits, memory in proportion to prims and properties, `isValidFile`, `read`), `USDLayerEncoding` and `package-info` of `io` and `internal.usd`, wherever they say that USDC cannot be read.

### Group 7 — Equality and corrupt files

Parallelizable: yes

- [x] **Task 9. Same result as USDA** _(java)_ — `USDCReadingTest` (41 tests) compares every field of chunks and scene without tolerance, plus sampled poses and deformed geometry; all pairs are equal. New pairs `geometry`, `blocked` and `version-*`, three packages of the USD working group with `usd-samples.md`. Bug fixed: a scalar path expression written by `usdcat` (not inlined) failed to be read (`USDCValueReader`). No Checkstyle/PMD/CPD/SpotBugs issues, Javadoc builds, 14375 tests pass.
  - Text is written in the form that crate keeps, in memory, for: the float `0.70710678` of `authored-skeleton` and `authored-skinned-morphed` (as `0.70710677`); and the `-0` that `usdcat` writes in double values (`quatf` orients and `matrix4d`) of `usdcat-BoxAnimated` and `usdcat-RiggedSimple` (as `-0.0`; text reads `-0` as positive zero).
  - A `half` written with digits that the type does not keep (e.g. `0.1`, which `usdcat` writes `0.0999756`) is not equal where the scene keeps a `double`: text keeps the written digits. The fixtures use values that a half holds.
  - `RoughnessTest.usdz` is left out: both encodings reject it (its materials read the primvar `UVW`).
  - Versions: 0.9.0, 0.10.0 and 0.12.0 are read. The text parser rejects `.spline`, so 0.12.0 is compared with the text without the spline. `usdcat` only writes 0.11.0 for relocates that are not empty, which are rejected (text rejects them too, but for their syntax); a readable 0.11.0 is another layer with its version byte changed. An empty `relocates` stays 0.8.0.
  - [x] Task 9.1. Convert with `usdcat` the `authored-*.usda` that have no conversion to `RES/usdcat-*.usdc`. Add authored pairs for what requirement 4 names and no fixture covers (check: points, curves, primvars of each interpolation, indexed primvars, subsets,
    left-handed meshes, textures, cameras, visibility, blocked samples, vertex animation of normals, composed `xformOp` with `float` values such as 0.1). Keep them small.
  - [x] Task 9.2. `src/test/java/com/irurueta/geometry/io/USDCReadingTest.java` (test class without a class of its own: say why in its Javadoc): for each pair, static and animated, **equal** chunks (every array, material, name and box) and equal scene (nodes, transforms,
    skins, cameras, animations with their keyframes, and positions sampled at several times), without tolerance. If something cannot be equal, stop and report it instead of adding a tolerance.
  - [x] Task 9.3. Files of other tools: commit `AnimatedTriangle.usdz`, `RoughnessTest.usdz`, `BoxAnimated.usdz` and `RiggedSimple.usdz` unchanged from `$SP/samples/usd-wg`, and `RES/usd-samples.md` with source, commit, author, tool and licence
    (as `gltf/gltf-samples.md`), with a test that compares it with the folder. Read them, and compare with the text that `usdcat` gives (committed if it is small; otherwise compare counts and boxes written as constants). If a file uses something that text
    rejects too, leave it out and say so.
  - [x] Task 9.4. Versions: fixtures made with `usdcat` of 0.9.0 (`timecode`), 0.10.0 (path expression), 0.11.0 (an empty `relocates`, if it raises the version) and 0.12.0 (a spline in an attribute that is not read), each with a mesh that is read. If `usdcat` cannot
    produce one that the reader accepts, test the error of its content and the version with changed bytes, and say so in the plan.
- [x] **Task 10. Corrupt files** _(java)_ — `USDCCorruptFileTest` (20 tests, about 17 to 22 s). Found and fixed, each with a test: a `ClassCastException` for a value that no schema registers flagged as array edit (`USDCParser`); an `IllegalArgumentException` for inverse bind matrices that overflow (`USDASceneBuilder`, also reachable from text); and an unbounded heap from lists, targets or samples shared by many specs (`USDCParser` counts them in the limit of the heap). A temporary fuzz of all the `.usdc` fixtures (1.8 million reads, not committed) found nothing else after the fixes. Loops of paths are covered by `USDCStructureTest`.
  - Time amplification left: a staged numeric array shared by many specs is decoded once for each one, so time and temporary disk are linear in the equivalent text, not in the layer (400 point clouds sharing 65536 points, 0.8 MB: 1.2 s). No limit, as staged arrays have none.
  - [x] Task 10.1. `src/test/java/com/irurueta/geometry/io/USDCCorruptFileTest.java`, over `usdcat-animated-scene.usdc`, `usdcat-skinned-morphed.usdc` and `usdz-triangle.usdc`: every truncation, and every byte changed to several values, static and animated.
    Each read ends well or with a `GeometryDataException`, never with a runtime exception, `OutOfMemoryError` or `StackOverflowError`, within a time limit, and leaves no temporary files. Keep the class under about 20 s (a seeded sample of positions if needed).
  - [x] Task 10.2. Crafted files with a helper that rewrites sections: huge counts in small files, arrays shared by many samples, value loops, loops of paths, and the limit of numbers in the heap. Fix in the decoders what these tests find, with a test
    in the class of each decoder.

### Group 8 — Measures

Parallelizable: no — timings must not run at the same time as anything else

- [x] **Task 11. Real, large and very large files** _(java)_
  - [x] Task 11.1. Outside the repository, run the reader over every sample of `$SP/samples` and the `.usdz` files of Xcode and macOS, static and animated, and compare with reading the text of `usdcat`: both equal, or both fail with the same cause. Record versions (real 0.7.0
    included), tools, equal, failed and why. Fix the differences. Do not write names of the user's files in the repository.
  - [x] Task 11.2. With `-Xmx200m`: layers of several million faces in grid and random order, written by `usdcat` (compressed indices) and by this library (raw). Time and peak memory, next to USDA and binary PLY of the same mesh.
  - [x] Task 11.3. With a small heap: a layer over 2 GB, plain and packaged, and a compressed array that needs more than one LZ4 chunk (over 497 million integers; generate it as a stream). Check the free disk space first, and delete the files afterwards.
  - [x] Task 11.4. Many prims (50,000 and 500,000): heap in proportion to prims, linear time. Compressed float arrays and many time samples: no slower than linear.
  - [x] Task 11.5. USDA does not get slower than `develop` beyond the noise (a temporary worktree, removed afterwards). Save the figures to `$SP/measures-120.md` for Task 12.
  - Result (figures in `$SP/measures-120.md`): samples equal or failing for the same cause (sign of zero and corrupt unread arrays aside); large, over 2 GB and many-prim layers read with a small heap; USDA as on develop. One fix: the buffer of `USDCInput.Cursor` grows from 64 bytes (a million time samples 0.97 s to 0.63 s), test in `USDCInputTest` (100% line and branch coverage of `USDCInput`), 14378 tests pass, Checkstyle, PMD, CPD, SpotBugs and Javadoc clean. **Not verified:** a multi-chunk array written by OpenUSD (usdcat can neither read the generated 2 GB one nor write one); compressed float arrays only at decoder level.

### Group 9 — Documentation and final checks

Parallelizable: no — Task 13 checks what Task 12 writes

- [x] **Task 12. Documentation** — `format-usdz.adoc`, `animations.adoc`, `whats-new.adoc`, `reference.adoc`, `index.adoc`, `conversion.adoc`, `README.md`, `CHANGELOG.md` and `CLAUDE.md` (dependency table unchanged); Antora builds, 11 Mermaid diagrams pass the render check.
  - [x] Task 12.1. Run `/iru-update-docs` for these changes: `format-usdz.adoc` (USDC is read, versions, what is skipped and rejected, memory and measures, files of other tools; replace "Reading USDC: what the study found" by how it works and what was not verified; the limits
    and "What is not supported"), `animations.adoc`, `whats-new.adoc`, and the mentions in `reference.adoc`, `index.adoc`, `conversion.adoc`, `README.md` and `CHANGELOG.md`.
  - [x] Task 12.2. Update `CLAUDE.md`: first paragraph (USDC read), the rows of the table of dependencies if they change, and the folder `RES` with `usd-samples.md`. If a Mermaid diagram changes, run its check.
- [x] **Task 13. Final checks** _(java)_ — 14378 tests (2 skipped), line 98.98% and branch 95.88% coverage; new classes at least 98.7% of lines (only the 7-line nested `USDCValueReader.ListSink` is 85.7%); Checkstyle, PMD, CPD, SpotBugs at 0 and Javadoc clean; `javap -protected` identical to `develop`; `pom.xml` unchanged; only the three tests of Task 8.4 change among the previous ones.
  - [x] Task 13.1. Full build with JDK 21 and coverage; update the number of tests and the coverage in `CLAUDE.md`. New classes: at least 90% of lines.
  - [x] Task 13.2. Checkstyle (main and test), PMD, CPD and SpotBugs at 0, and Javadoc of main and tests without errors, as in `CLAUDE.md`.
  - [x] Task 13.3. `javap -protected` of the public types of `io` against `develop`: only additions (none expected). `git diff develop -- pom.xml` is empty. In `git diff develop -- src/test` only the three tests of Task 8.4 change among the previous ones. Discard the
    regenerated `build-info.properties`, and check that nothing of `$SP` but the files of Task 9 is in the repository.
