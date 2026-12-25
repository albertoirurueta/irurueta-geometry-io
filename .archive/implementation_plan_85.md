# Implementation plan — Performance review of readers (less garbage, less time, same API)

## Task summary

Issue #85 asks to analyse whether the code can be changed to improve performance, for instance by reusing objects to
reduce garbage collection or by processing files in another way. Very large files cannot be loaded completely in memory,
so memory must stay bounded. The API must not change; any change would have to be minimal and verified by the owner.

Source: GitHub issue #85
Base branch: develop
Evidence: text; target: pr

Decisions taken (challenge them in the review):

- **Measured first.** Work goes only where a profile (JFR, 1M vertices and 2M faces) shows time or garbage. Binary, LAS,
  PCD, E57, glTF and JSON readers are already fast (under 0.25 s, under 120 MB allocated) and are not touched, except that
  `JsonParser` shares its number conversion.
- **No public or protected API change.** New types are in `internal`; new members of `AbstractFileAccess`, `FileAccess` and
  `MappedFileAccess` are package-private and not abstract (these classes are public and can have external subclasses).
- **Same results, bit by bit.** Chunks, exceptions and accepted input do not change. Every fast path covers only plain
  ASCII and falls back on the current code for anything else.
- **No threads.** Parallel reading would change when listeners are called and how much memory is used, so it is a separate
  decision for the owner.
- **Out of scope, with reason:** 3MF reading (most of the time is in the XML parser of the JDK); `Float.toString` in the
  ASCII writers (a replacement of the JDK algorithm is a large risk for a small gain); decimals of 16 or more significant
  digits (they keep using the JDK).

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "Analyze if code can be modified to improve performance" | derived targets against the baseline below, same machine and heap: OBJ at least 2.5 times faster; ASCII PLY and ASCII STL at least 2 times; binary PLY with shuffled faces at least 1.7 times | Task 6, Task 7, Task 8, Task 9, Task 10 | text |
| 2 | "investigate if objects can be reused to reduce garbage collection" | allocated bytes of the same runs: OBJ, ASCII PLY and ASCII STL allocate at least 70% less | Task 2, Task 3, Task 4, Task 6, Task 7, Task 8, Task 10 | text |
| 3 | "if files can be processed in some other way to improve performance" | `FileAccessTest`; streamed reading at least 5 times faster than the baseline | Task 5, Task 10 | text |
| 4 | "library should be able to load very large files and consequently they cannot be completely loaded in memory" | file over 2 GB read with `-Xmx200m`, also with faces in random order | Task 10 | text |
| 5 | "API shouldn't be modified" | empty diff of `javap -protected` of the public types of `com.irurueta.geometry.io` against `develop` | Task 10 | text |
| 6 | derived: results are identical to those of `develop` | existing tests, unchanged; hashes of all the chunks equal to the baseline | Task 1, Task 6, Task 7, Task 8, Task 9, Task 10 | text |
| 7 | derived: the change is documented | `/iru-update-docs`, `cd docs && npm run build` | Task 11 | none |

## Current code state

Paths are relative to `src/main/java/com/irurueta/geometry/io`.

Baseline (JDK 21, `-Xmx1g`, serial GC, best run):

| Read | Time | Allocated | Main cause |
|---|---|---|---|
| OBJ, 147 MB | 5.104 s | 18134 MB | text of each line, `String.split` for each corner, each vertex line read twice |
| ASCII STL, 326 MB | 2.155 s | 7011 MB | a stream, a `String` and a `Float.parseFloat` for each word |
| ASCII PLY, 105 MB | 2.078 s | 5263 MB | same as STL, and `indicesMap` |
| Binary PLY, shuffled faces | 1.335 s | 1071 MB | `TreeMap<Long, Integer> indicesMap` (about 66% of samples) |
| Binary PLY, ordered faces | 0.462 s | 706 MB | `indicesMap`, an array for each face |
| XYZ, 91 MB | 0.794 s | 2258 MB | text of each line and token, decimals of 17 digits |

Streamed (`FileAccess`, small files): OBJ of 1.8 MB 4.144 s, ASCII STL of 4.5 MB 1.812 s, ASCII PLY of 1.3 MB 1.082 s,
binary PLY of 0.8 MB 0.214 s. Mapped: 0.107, 0.047, 0.045 and 0.044 s.

- `MappedFileAccess.readLine` and `readUntilAnyOfTheseCharactersIsFound` create a synchronised `ByteArrayOutputStream` for
  each call. A prototype that only replaces it by a reused array reads the OBJ in 2.95 s with the same hashes.
- `FileAccess` uses `RandomAccessFile` directly: a system call for each byte of text or value, and `isEndOfStream` asks for
  the length each time.
- `PLYReader.PLYReaderIterator`: `indicesMap` relates the original index to a position of `indicesInChunkArray`.
  `originalIndicesInChunkArray` is written but never read. `readFaceIndices` and `addFaceToChunk` create arrays for each
  face. The `Ascii*ReadValueFromStreamListener` classes read each word with `readWordOrEmpty`.
- `STLReader.STLReaderIterator.readNextChunk`: words from `readNonEmptyWord`, `toLowerCase` and `Float.parseFloat`.
- `OBJReader.OBJReaderIterator`: `fetch` reads the declaration of a vertex to find it and `readDeclaration` reads it again.
  With the default settings (`allowDuplicateVerticesInChunk` true) a vertex is parsed again for every corner that uses it,
  about 6 times in a closed mesh. `setUp` tests each line with up to 8 `TextLines.argumentsOf`, which create strings.
- `XYZReader.XYZReaderIterator`: `advance`, `parse` and `store` create a line and a `String` for each token.
- `internal/json/JsonParser` has an exact decimal to `float`/`double` conversion (`exactDouble`, `toFloat`, midpoint check)
  and `internal/core/NumberTokenizer` another one for `double`.

Benchmark (not committed): `/private/tmp/claude-501/s/242321676329/scratchpad/bench` (`run.sh <classes> <heap> ...`, `Bench`,
`FA`), classes of `develop` in `.../scratchpad/base`, results in `.../scratchpad/baseline.txt`.

## Implementation steps

### Group 1 — Building blocks

Parallelizable: yes (new independent classes in `internal/core`; only Task 1 edits existing files)

- [x] **Task 1. Add `DecimalParser`, an exact parser of decimals from bytes** _(java)_ — tests in DecimalParserTest; DecimalParser 100% line and branch coverage, NumberTokenizer 98.33%/96.67%, JsonParser 99.64%/97.72%; no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 1.1. Create `internal/core/DecimalParser.java` (public final, static methods, private constructor):
    ```java
    public static float parseFloat(byte[] text, int offset, int length)
    public static double parseDouble(byte[] text, int offset, int length)
    public static long parseLong(byte[] text, int offset, int length)
    ```
    Results and exceptions (`NumberFormatException`) equal those of `Float.parseFloat`, `Double.parseDouble` and
    `Long.parseLong` of the same text decoded as UTF-8. Fast path: optional sign, ASCII digits, optional point and
    exponent, mantissa up to 2^53 and decimal exponent from -22 to 22. Fall back on the JDK otherwise, and for `float`
    also when the `double` is subnormal or out of range as a `float`, or next to the midpoint of two floats. Keep `-0.0`.
  - [x] Task 1.2. Move the shared arithmetic there (`exactDouble(mantissa, exponent)`, powers of ten, midpoint check) and use
    it from `JsonParser` and `NumberTokenizer`, with no change of behaviour, so that it is not duplicated (CPD at 0).
  - [x] Task 1.3. State in its Javadoc that no irurueta dependency parses text.
  - [x] Task 1.4. Add `DecimalParserTest`: random floats and doubles (seeded) as `toString` and with 1 to 20 digits, compared
    bit by bit with the JDK; midpoints of floats, subnormals, overflow, `-0`, `NaN`, `Infinity`, `1f`, `0x1p3`, `+5`,
    `.5`, `1.`, `1e`, empty, blanks and non-ASCII digits, all with the same result or exception as the JDK.
- [x] **Task 2. Add `TextBuffer`, a reusable buffer of bytes of text** _(java)_ — tests in TextBufferTest; 100% line and branch coverage; no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 2.1. Create `internal/core/TextBuffer.java` (public final): `clear()`, `append(byte)`, `append(byte[], int, int)`,
    `array()`, `length()`, `isAscii()` (kept while appending), `toString()` (UTF-8, malformed input as `U+FFFD`). It
    doubles its capacity when full and goes back to the initial one in `clear()` if it exceeded 64 KB, so that one very
    long line does not hold memory.
  - [x] Task 2.2. Add `TextBufferTest`.
- [x] **Task 3. Add `LongIntMap`, a map of primitives reused between chunks** _(java)_ — tests in LongIntMapTest; 100% line, 95.45% branch coverage; no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 3.1. Create `internal/core/LongIntMap.java` (public final): open addressing with linear probing over `long[]`
    keys and `int[]` values; `get(long)` returns -1 if missing, `put(long, int)` for values from 0, `clear()`, `size()`.
    It grows at a load of 0.5 and its `clear()` cost depends on its capacity, which starts small. State in the Javadoc why
    it exists (boxing of `Long` and `Integer`, no equivalent in the dependencies).
  - [x] Task 3.2. Add `LongIntMapTest`: compare with a `HashMap` over seeded random operations, collisions, growth, reuse
    after `clear()`, keys 0, negative and `Long.MAX_VALUE`.

### Group 2 — File access

Parallelizable: no — both tasks edit `FileAccess.java` and `FileAccessTest.java`

- [x] **Task 4. Read text into a reused buffer** _(java)_ — tests in AbstractFileAccessTest and MappedFileAccessTest; AbstractFileAccess 100% line and branch, MappedFileAccess 98.61% line and 98.28% branch coverage; no new Checkstyle/PMD/CPD/SpotBugs issues. The new methods are named `readLineInto(TextBuffer)` and `readWordInto(TextBuffer)`, because overloads of different visibility cannot satisfy the member order rules.
  - [x] Task 4.1. In `AbstractFileAccess` add package-private, non-abstract methods whose default uses the public ones:
    `boolean readLine(TextBuffer)` and `boolean readWord(TextBuffer)` (false at the end of the file).
  - [x] Task 4.2. Override both in `MappedFileAccess`, finding the end of the text inside the current section instead of
    calling `current()` for each byte, and handling text that crosses sections and a `\r\n` split between them.
  - [x] Task 4.3. Make its `readLine()` and `readUntilAnyOfTheseCharactersIsFound(String)` use a `TextBuffer` of the instance
    in place of `ByteArrayOutputStream`. This alone speeds up all the other text readers.
  - [x] Task 4.4. Tests in `AbstractFileAccessTest` and `MappedFileAccessTest` (small sections): same text and same
    `getPosition()` as `readLine()` and `readWord()` for LF, CRLF, lone CR, UTF-8, malformed bytes, end of file.
- [x] **Task 5. Read `FileAccess` by pages** _(java)_ — tests in FileAccessTest; FileAccess 98.94% line and 98.89% branch, its pages 100% coverage; no new Checkstyle/PMD/CPD/SpotBugs issues. Streamed reading of the small files is 7 to 46 times faster than the baseline, with the same vertex counts.
  - [x] Task 5.1. Keep a fixed set of 16 pages of 8 KB in `FileAccess`, replacing the least recently used one. Several pages
    are needed because readers alternate between faces and vertices; a single large window would be read again each time.
    All the read methods take their values from the pages, also when a value crosses two of them. Reads of arrays of
    8 KB or more go straight to the file.
  - [x] Task 5.2. Keep the position in a field. Every write method moves the file to that position first, writes, and
    discards the pages. `isEndOfStream` uses a constant length only when the file is read only, like `MappedFileAccess`.
  - [x] Task 5.3. Keep the behaviour at the end of the file (`-1`, `EOFException`), after `close()` and when seeking beyond the
    end. Override `readLine(TextBuffer)` and `readWord(TextBuffer)`, and use them in the public text methods.
  - [x] Task 5.4. Tests in `FileAccessTest`: values and text across pages, alternate reads of distant positions, read after
    write and write after read in the same file, and a seeded random sequence of operations with the same results as
    `MappedFileAccess`.

### Group 3 — Readers

Parallelizable: yes (each task edits one reader and its own tests)

- [x] **Task 6. `PLYReader`: primitive map, no arrays for each face, words without strings** _(java)_ — tests in PLYReaderTest; PLYReader 97.12% line, 88.51% branch coverage; no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 6.1. Replace `indicesMap` by a `LongIntMap` from the original index to the index of the vertex in the chunk, and
    remove `originalIndicesInChunkArray`, which nothing reads.
  - [x] Task 6.2. In `readFaceIndices` and `addFaceToChunk` reuse an array of 3 indices and constant corners for triangles;
    polygons keep their own arrays.
  - [x] Task 6.3. Make the `Ascii*ReadValueFromStreamListener` classes read words into a `TextBuffer` of the iterator and parse
    them with `DecimalParser`. Keep the ranges of each type and `CorruptValueException`.
  - [x] Task 6.4. Tests: vertices shared inside a chunk and repeated in the next one, a mesh with triangles and polygons mixed,
    corrupt and out of range ASCII values of each type.
- [x] **Task 7. `STLReader`: ASCII words without strings** _(java)_ — tests in STLReaderTest; STLReader 98.78% line, 97.87% branch coverage; no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 7.1. In the ASCII branch of `readNextChunk` read words into a `TextBuffer` (with `readWordInto`), compare the keywords as bytes ignoring
    case and parse the numbers with `DecimalParser`. A word that is not ASCII is compared as a `String`, as now.
  - [x] Task 7.2. Tests: keywords in mixed case, several blanks and tabs, corrupt numbers, file cut inside a facet.
- [x] **Task 8. `OBJReader`: parse lines in place and do not parse the same vertex again** _(java)_ — tests in OBJReaderTest, OBJLineTest, OBJRecordCacheTest, OBJCornerMapTest; OBJReader 99.54%/97.92%, OBJLine 100%/98.21%, OBJRecordCache 100%/100%, OBJCornerMap 100%/96.15% line/branch coverage; no new Checkstyle/PMD/CPD/SpotBugs issues (OBJCornerMap has a CPD-OFF block: same table management as LongIntMap, kept apart to avoid virtual calls on lookups). Task 8.4: HashMap/VertexKey was in 12.3% of samples without duplicates, so it was replaced by internal/obj/OBJCornerMap.
  - [x] Task 8.1. Create `internal/obj/OBJLine.java` (public final): holds a logical line in a `TextBuffer`, gives its kind
    (vertex, texture, normal, face, line, point, `usemtl`, `mtllib`, `o`, `g`, comment, other) and the start and end of
    each argument in a reused `int[]`, and parses numbers and the indices of a `v/vt/vn` corner without strings. White
    space is that of `Character.isWhitespace`; if the line is not ASCII, white space outside ASCII is replaced by a space
    before splitting. Continued lines (`\`) are joined as in `TextLines.readLogicalLine`. Names, paths and comments still
    come from the original text through `TextLines`.
  - [x] Task 8.2. Use it in `setUp`, `readNextChunk`, `fetch`, `readVertex`, `readTexture`, `readNormal`, `getFaceValues` and
    `addPendingElements`. `fetch` leaves the declaration it found in the `OBJLine`, so it is not read twice.
  - [x] Task 8.3. Create `internal/obj/OBJRecordCache.java` (public final): direct-mapped cache of the parsed values of the
    latest vertices, textures and normals (index to `float[]` values), of at most 65536 entries of each kind (about
    3 MB in all). `readVertex`, `readTexture` and `readNormal` look there before moving in the file.
  - [x] Task 8.4. Replace the `HashMap<VertexKey, Integer>` used when duplicates are not allowed only if the profile taken
    after 8.3 still shows it above 10%; otherwise leave it. Done: profile showed 12.3% (above 10%), so it was replaced by `OBJCornerMap`.
  - [x] Task 8.5. Tests: `OBJLineTest` (continuations, comments, tabs, UTF-8 names, `v//vn`, `v/vt/`, negative indices,
    corrupt numbers), `OBJRecordCacheTest` (collisions, replacement) and, in `OBJReaderTest`, equal chunks for ordered and
    shuffled faces, coloured and homogeneous vertices, more vertices than the cache holds.
- [x] **Task 9. `XYZReader`: parse lines in place** _(java)_ — tests in XYZReaderTest; XYZReader 100% line, 94.83% branch coverage; no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 9.1. In `advance`, `parse` and `store` read the line into a `TextBuffer` and parse the tokens with
    `DecimalParser.parseDouble`. Lines that are not ASCII, and those before the first point (names, comments), keep using
    the current code on a `String`. The messages of the exceptions do not change.
  - [x] Task 9.2. Tests: each separator, comments between points, PTS counts, UTF-8 in ignored columns, corrupt values.

### Group 4 — Verification

Parallelizable: yes

- [x] **Task 10. Compare with `develop`** _(java)_ — all targets met; 10047 tests, 0 failures, 2 skipped, 98.68% line and 94.59% branch coverage; all quality tools 0.
  - [x] Task 10.1. Run the benchmark for all the formats (reading and writing) against the baseline: every hash must be equal
    and no format may be more than 5% slower. Record the table of times and allocated bytes.
    Done: all read hashes equal to the baseline; written files byte-identical except E57 (63 bytes, which also differ between two runs of develop). Reads (best of 7): OBJ 5.008 -> 0.919 s, 18134 -> 476 MB; ASCII PLY 2.057 -> 0.680 s, 5157 -> 210 MB; ASCII STL 2.230 -> 0.726 s, 7011 -> 337 MB; binary PLY shuffled 1.313 -> 0.421 s, 1071 -> 332 MB; XYZ 0.768 -> 0.488 s, 2258 -> 694 MB. No format more than 5% slower (VTK, 3MF, GLB and PCD outliers of the first run were noise: at parity in 4 alternate runs of best of 15).
  - [x] Task 10.2. Run the streamed comparison (`FA`) against the baseline.
    Done: streamed reading, develop -> branch: OBJ 3.997 -> 0.054 s; ASCII STL 1.802 -> 0.031 s; ASCII PLY 1.067 -> 0.040 s; binary PLY 0.190 -> 0.021 s (best of 5).
  - [x] Task 10.3. Read a generated file over 2 GB with `-Xmx200m`, with faces in order and in random order. Delete it after.
    Done with -Xmx200m: binary PLY of 2.24 GB read in 5.9 s (develop 29.8 s), with shuffled faces 27.9 s (develop 81.8 s); also an OBJ of 2.98 GB in 24.5 s (develop, -Xmx200m, 106.4 s). Hashes equal; files deleted.
  - [x] Task 10.4. Compare `javap -protected` of the public types of `com.irurueta.geometry.io` with `develop`: no differences.
    Done: no differences in the 126 public and protected types (nested included); only private classes differ (FileAccess$Page added, OBJReader VertexKey removed).
  - [x] Task 10.5. Run the whole test suite, Checkstyle (main and test), PMD, CPD and SpotBugs (all at 0) and the Javadoc of
    main and test sources, through `iru-gate-runner`. Do not commit `build-info.properties`.
    Done: 10047 tests, 0 failures, 0 errors, 2 skipped; 98.68% line and 94.59% branch coverage; Checkstyle (main and test), PMD, CPD and SpotBugs 0; Javadoc built with 0 errors (200 warnings).

### Group 5 — Documentation

Parallelizable: yes

- [x] **Task 11. Update the documentation**
  - [x] Task 11.1. Run `/iru-update-docs`: add a section "Text readers: memory and speed" to
    `docs/modules/ROOT/pages/reference.adoc` with the table of Task 10, and an entry in `whats-new.adoc`.
  - [x] Task 11.2. Add the change to `CHANGELOG.md`, under `Changed` of `[Unreleased]`.
  - [x] Task 11.3. Update `CLAUDE.md`: `FileAccess` no longer makes a system call for each value, and the numbers of tests and
    coverage.
  - [x] Task 11.4. Run `cd docs && npm run build`.
