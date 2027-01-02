# Implementation plan — Study of reading USDC (binary crate) layers (#103)

## Task summary

Most real `.usdz` files have a USDC (crate) layer, and `USDZReader` rejects them. This issue does not add a reader: it studies what
one needs, proves it with a prototype in test code, and prepares the issue that will request it.

Decided with the user:
- **Prototype in `src/test`.** The existing helper `USDCTestReader` is extended and tested. `src/main` does not change.
- **Downloads allowed, only to the scratchpad, never committed**: a few OpenUSD source files and public USD samples (up to about
  200 MB in total), from GitHub and openusd.org.
- **Nothing is posted during implementation.** The comment for #103 and the new issue are written as draft files. The user sees them, and
  they are posted only after confirmation, outside this plan (`## After the plan`).

Choices made (challenge them during review):
- **The committed file "of another tool" is a conversion made with `usdcat`** of our own `authored-animated-scene.usda`: it is written by
  OpenUSD's crate writer and has no third-party licence. Downloaded and Xcode files are only inspected locally.
- **The prototype stays a whole-file, in-memory decoder.** It proves the structure and the value types. How a reader streams large arrays is
  proved separately with a scratchpad program (Task 5), because a streaming reader is the work of the new issue.
- **Licence**: the OpenUSD sources are read to learn the format. No code is copied or translated line by line, and the files that were read are
  cited, with their version, in the comment.

Scratchpad folder, called `$SP` below: a temporary folder outside the repository

Source: GitHub issue #103
Base branch: develop
Evidence: cli,text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1. A comment in this issue answers the questions above." | manual: `$SP/comment-103.md` has one section for each of the 7 questions; posted after confirmation | Task 1, Task 2, Task 5, Task 6 | none |
| 2 | "AC2. A prototype (not necessarily merged) reads the structure of `usdz-triangle.usdc` and of one file written by another tool, or the comment explains what prevented it." | unit test `USDCTestReaderTest` | Task 3, Task 4 | text |
| 3 | "AC3. A new issue for the USDC reader is filed with requirements and acceptance criteria, outside this epic." | manual: `$SP/issue-usdc-reader.md` reviewed; filed after confirmation | Task 7 | none |
| 4 | "AC4 (C1). The proposed solution needs no new dependency." | `git diff develop -- pom.xml` is empty; stated in both drafts | Task 6, Task 7, Task 8 | text |
| 5 | derived: behaviour and public API of `src/main` do not change | `git diff --stat develop -- src/main` is empty | Task 8 | text |

## Current code state

Java 21, Maven, one module. Paths: `MAIN` = `src/main/java/com/irurueta/geometry/io/internal/usd/`, `TEST` =
`src/test/java/com/irurueta/geometry/io/internal/usd/`. Quality baselines are all 0.

- `TEST/USDCTestReader.java` (1181 lines, `public final`, used by `USDCLayerWriterTest` and `USDZWriterTest`; it has no test class of its own).
  Its constructor takes the `byte[]` of a file and decodes the header, the table of contents and `TOKENS`, `STRINGS`, `FIELDS`,
  `FIELDSETS`, `PATHS` and `SPECS`. `readSpecs()` decodes every value eagerly, so one unknown type makes the whole file fail. It has:
  - `lz4Block`, which decodes matches too, but calls `toByteArray()` for each byte of a match (quadratic);
  - `decodeIntegers`, for 32-bit integers only;
  - `value`, `tupleValue`, `arrayValue`, `tokenVector` and `listOp` (tokens and paths).
  - Missing: time samples, dictionaries, half and quaternion values, `int64` compressed arrays, compressed float arrays, path
    vectors, other list operations, blocked values, and versions whose structural sections or array counts have another layout.
- `MAIN/USDCCompression.java` writes LZ4 blocks of literals and the 32-bit integer coding. `MAIN/USDCLayerWriter.java` writes version 0.8.0.
- `MAIN/USDASceneReader.java` implements `USDAParser.Handler` (`layerMetadata`, `beginPrim`, `attribute`, `arrayAttribute`, `timeSamples`,
  `isArraySkipped`, `connection`, `relationship`, `endPrim`). Its ties to text are `read(InputStream)`, `checkNotCrate`, and `parser.getLine()`
  in 5 places (messages). `USDASampleSinks` and `USDAFrames` implement `USDAParser.ArraySink` and `TimeSampleSink`.
- `USDZReader.isValidFile()` is false for a crate layer, and `read()` fails with "USDC layers cannot be read".
- Fixtures in `src/test/resources/usd/`: `usdz-triangle.usdc`, `usdz-points-lines.usdc` and six `authored-*.usda`.

Facts checked while planning:
- `/usr/bin/usdcat` (Apple USD Tools 0.25.11) converts the six `authored-*.usda` files. It always writes version 0.8.0:
  `USD_WRITE_NEW_USDC_FILES_AS_VERSION` has no effect on it.
- Of 57 crate layers inside `.usdz` files of Xcode and macOS, 52 are version 0.8.0 and 5 are 0.9.0.

## Implementation steps

### Group 1 — Research

Parallelizable: yes

- [x] **Task 1. Read the OpenUSD sources and write the format notes**
  - [x] Task 1.1. Download from one release tag of `PixarAnimationStudios/OpenUSD` into `$SP/openusd/`: `crateFile.h`, `crateFile.cpp`,
    `crateDataTypes.h`, `crateValueInliners.h`, `integerCoding.h`, `integerCoding.cpp` (`pxr/usd/sdf` or `pxr/usd/usd`, depending on the
    release), `fastCompression.cpp` (`pxr/base/tf`), and `LICENSE.txt`. Write down the tag and the paths.
  - [x] Task 1.2. Write `$SP/notes-format.md`, in own words, with the source function of each fact:
    - what each version changes, from the version history comment of `crateFile.cpp`, and the versions that a release reads and writes
      by default;
    - how each section is stored before and after structural compression;
    - every value type: code, inlined form, out-of-line form, array form, and the size of the element count by version;
    - which array types are compressed, from how many elements, and the codings of float arrays (as integers, and with a lookup table);
    - time samples (the shared times and the value representations, with their relative offsets), dictionaries, list operations, payloads,
      layer offsets, blocked values, and what was added after 0.8.0 (e.g. splines, relocates).
  - [x] Task 1.3. In the same file, answer question 3 from the sources: the largest LZ4 block of `TfFastCompression`, whether a compressed array can be
    decoded with a 64 KB window, and how to read the two-bit codes and the values of the integer coding, which are in different parts of the
    decoded data, without keeping them all in the heap.
  Done: `$SP/openusd/` (OpenUSD `v26.11.1`, `pxr/usd/sdf`) and `$SP/notes-format.md`. Research task: no tests or quality gates.
- [x] **Task 2. Find and classify sample files**
  - [x] Task 2.1. Look for free samples with crate layers (e.g. the USD working group assets, the Pixar sample assets, the Apple AR Quick Look
    gallery, the OpenUSD test suite). For each source, write in `$SP/notes-samples.md`: URL, tool that wrote the files, licence with its
    link, and whether the licence allows redistribution in this repository. Say "not stated" when there is no licence.
  - [x] Task 2.2. Download a few small and varied files to `$SP/samples/` (about 200 MB at most), from at least two tools. Add the `.usdz` files of this
    Mac (`find /Applications/Xcode.app /System/Library -name '*.usdz'`) as local-only samples. Tabulate the crate version of each file.
  - [x] Task 2.3. Record what `usdcat` can do for tests: text to crate, crate to text, only version 0.8.0, and that CI (Linux) does not have it, so
    converted files are committed and tests never run it.
  Done: `$SP/notes-samples.md`, samples in `$SP/samples/`. Found 0.4.0 to 0.11.0; `usdcat` raises the version above 0.8.0 when the content
  needs it. Research task: no tests or quality gates.

### Group 2 — Prototype

Parallelizable: no — Task 4 tests what Task 3 adds

- [x] **Task 3. Extend `USDCTestReader` to the values of real files** _(java)_
  - [x] Task 3.1. Make `lz4Block` linear: decode into an array of the known size (`decompress` receives the expected decoded size, or a bound of it)
    and copy matches inside it, also when they overlap. Reject an offset of 0 or before the start of the block.
  - [x] Task 3.2. Decode, following `$SP/notes-format.md`: `half`, `quat*`, `vec*h`, `timecode` and `uchar` arrays; 64-bit compressed integers; compressed arrays of
    `half`, `float` and `double`; vectors of doubles, paths and strings; the remaining list operations of strings and integers; dictionaries
    (as `Map`); blocked values; and time samples, as a new nested `record TimeSamples(double[] times, List<Object> values)`.
  - [x] Task 3.3. Return a nested `record Unsupported(int type)` for a value type that is not decoded, instead of failing, so the structure of any file is
    read. Update the class Javadoc.
  - [x] Task 3.4. Accept the older versions found in Task 2 if the layout is known and a sample exists. Otherwise fail with a message that has the
    version. Do not write code for a version that no sample can check: write it down as not verified.
  - [x] Task 3.5. Keep the members that `USDCLayerWriterTest` and `USDZWriterTest` use, and the member order rules of `CLAUDE.md`.
  Done: `USDCTestReader`. Accepts 0.4.0 (structure only for non-empty arrays) and 0.7.0 to 0.12.0. Not verified: 0.5.0,
  0.6.0, 0.13.0+ (rejected) and 0.4.0 arrays. Not decoded (`Unsupported`): reference and payload list ops, payload,
  variant selection map, layer offset vector, permission, value, unregistered values, path expression, relocates,
  spline, animation block, duration, array edits.
- [x] **Task 4. Test the prototype** _(java)_
  - [x] Task 4.1. Add `src/test/resources/usd/usdcat-animated-scene.usdc`, made with
    `usdcat src/test/resources/usd/authored-animated-scene.usda -o src/test/resources/usd/usdcat-animated-scene.usdc`. Add
    `usdcat-skinned-morphed.usdc` the same way only if it covers value types that the first does not.
  - [x] Task 4.2. Create `TEST/USDCTestReaderTest.java`, with names `method_whenCondition_expectedResult`, Javadoc, and files read with `TestFiles.get(...)`:
    - `constructor_whenFileOfThisLibrary_readsStructure`: version, names of the six sections, and paths and types of the specs of `usdz-triangle.usdc`;
    - `constructor_whenFileOfUsdcat_readsStructure`: the same for `usdcat-animated-scene.usdc`, with the prims of `authored-animated-scene.usda`;
    - time samples: times and values of one animated attribute equal the literals of the `.usda` file;
    - LZ4: a hand-made block with an overlapping match, and a block with an offset that is not valid;
    - one test for each value type of Task 3.2, from a file of `usdcat` or from hand-made bytes, and one for `Unsupported`.
  Done: `USDCTestReaderTest` (40 tests) and fixtures `usdcat-{animated-scene,skinned-morphed,value-types}.usdc` with
  `authored-value-types.usda`. All 13882 tests pass; Checkstyle of tests 0; Javadoc of tests builds. Helper coverage
  94.9% lines, 89.5% branches.

### Group 3 — Measurements

Parallelizable: yes

- [x] **Task 5. Check the prototype with real and large files**
  - [x] Task 5.1. Write a scratchpad program in `$SP/probe/` (not committed) that runs `USDCTestReader` over every sample of Task 2 and prints: version, number of specs,
    bytes of each section, types used, compressed and raw arrays, types that are `Unsupported`, and failures. Save it to `$SP/probe-samples.txt`.
  - [x] Task 5.2. Compare with OpenUSD: for at least three samples of different tools, check prim paths, attribute names and a few values against the text of
    `usdcat`.
  - [x] Task 5.3. Generate two large layers converted with `usdcat`, one with a mesh of millions of vertices and one with tens of thousands of prims. Record the bytes of
    the structural sections, in total and for each prim, and of the arrays, to say what has to be in the heap.
  - [x] Task 5.4. Prove the answer of Task 1.3: a scratchpad decoder that reads the compressed `faceVertexIndices` of the large mesh in blocks, without the whole array
    in the heap. Run it with `-Xmx200m` and record time and peak memory. If it does not work, say why and what the limit is.
  Done: `$SP/probe/`, `$SP/probe-samples.txt`, `$SP/notes-measurements.md`. 206 of 214 layers decode (8 malformed on
  purpose); 183 of 183 comparable layers equal `usdcat`; streaming decoder works with `-Xmx16m`. Research task: no tests
  or quality gates; no repository code changed.

### Group 4 — Drafts

Parallelizable: no — Task 7 uses the estimate and the split of Task 6

- [x] **Task 6. Draft the comment for #103**
  - [x] Task 6.1. Read `USDASceneReader`, `USDAParser.Handler`, `USDASampleSinks`, `USDAFrames`, `USDZPackage` and `USDZReader`, and list what a crate parser
    that calls `USDAParser.Handler` can share as it is, what has to change (location of errors instead of `getLine()`, `InputStream` against random access, order
    of metadata and values, token arrays, types as USDA spells them) and what does not fit. Name files and methods.
  - [x] Task 6.2. Write `$SP/comment-103.md` with one section for each of the 7 questions, in order. Separate what was measured, what was read in the sources and
    what is an estimate. Include the table of versions, the table of value types with their priority, the figures of Task 5, the sample sources with their
    licences, and the OpenUSD files read with their tag. Say that no dependency is needed, or what would need one.
  - [x] Task 6.3. Say what the prototype reads and does not read, and every version or type that was not verified. Do not write local paths or names of the user's files.
  Done: `$SP/comment-103.md`, not posted. Writing task: no tests or quality gates; figures checked against the notes and the code.
- [x] **Task 7. Draft the issue for the USDC reader**
  - [x] Task 7.1. Look at #100 and #101 (`gh issue view`) for the structure of the issues of this repository.
  - [x] Task 7.2. Write `$SP/issue-usdc-reader.md`: first line `# USD: read USDC (binary crate) layers`, then the body: summary, context, numbered requirements (formats
    and versions, sections, value types, same scene as USDA, static and animated, bounded memory and files over 2 GB, limits against corrupt files,
    errors), out of scope, testable acceptance criteria (USDA and USDC of the same scene give equal chunks and scene; `-Xmx200m`; no new dependency; public
    API only grows; documentation), files expected to change, difficulty, and a proposed split with its order if the estimate asks for it. Say that it is not part of
    epic #82 and refer to #103.
  Done: `$SP/issue-usdc-reader.md`, not filed. Writing task: no tests or quality gates.

### Group 5 — Documentation and final checks

Parallelizable: yes

- [x] **Task 8. Documentation and checks**
  - [x] Task 8.1. Run `/iru-update-docs` for these changes, limited to: a short section "Reading USDC: what the study found" in
    `docs/modules/ROOT/pages/format-usdz.adoc`, after "Limits of the reader" (versions, what a reader needs, what can be shared, bounded memory), which says
    clearly that USDC still cannot be read and refers to #103, and the sentence "Reading USDC and composition are follow-ups" changed to fit. No entry in
    `whats-new.adoc` or `CHANGELOG.md`: nothing changes for users.
  - [x] Task 8.2. Update the number of tests in `CLAUDE.md` (`## Quality baselines`) with the result of the full run.
  - [x] Task 8.3. With JDK 21: all tests pass, Checkstyle of tests has 0 findings, and the Javadoc of main and tests has no errors
    (`mvn clean test-compile javadoc:javadoc-no-fork javadoc:test-javadoc-no-fork -Dshow=private -P '!extras'`).
  - [x] Task 8.4. `git diff --stat develop -- src/main pom.xml` is empty (discard the regenerated `build-info.properties`), and nothing of `$SP` is in the repository.
  Done: section in `format-usdz.adoc` (docs build passes), test count 13882 in `CLAUDE.md`; all 13882 tests pass (2 skipped),
  coverage 98.95% lines and 95.72% branches, Checkstyle of tests 0, Javadoc without errors; `src/main` and `pom.xml` equal to
  `develop`.

## After the plan

Not tasks: they publish content, so they wait for the user.

1. Show both drafts to the user.
2. After confirmation, file the issue with `gh issue create` (label `enhancement`), add its link to the comment, and post the comment in #103.
