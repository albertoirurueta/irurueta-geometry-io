# Implementation plan — Rename the Loader types to Reader

## Task summary

"Loader" is misleading: `GeometryLoader.load()` loads nothing into memory, it returns an iterator that streams `DataChunk`s, and it has
no natural pair with "Writer". The next release is a major one, so the public vocabulary changes from `Loader` to `Reader` and from
`load()` to `read()`, with no deprecated aliases. It is a pure rename: no behaviour, file format, performance or memory use changes. The
full requirements (R1 to R7) are in the issue (`gh issue view 81`).

Decided by the user:

- `LoaderException` becomes **`GeometryDataException`**.
- `AbstractFileReaderAndWriter`, `FileReaderAndWriter` and `MappedFileReaderAndWriter` become **`AbstractFileAccess`**, **`FileAccess`** and
  **`MappedFileAccess`**.

Choices made on the user's behalf (challenge them in review):

- **One branch and one pull request, one commit per task**, each of which compiles and passes the tests. Every rename uses `git mv`.
- **The names that would collide are freed first** (internal helpers, then file access types and their `reader` variables), and only then
  `Loader` becomes `Reader`. A single search and replace would merge different things without a compile error in some cases.
- **Variables and members that hold a file access object are named `fileAccess`**, not `reader`, so `reader` only means a format reader (R6).
  This includes the protected field `AbstractFileLoader.reader`.
- **`GeometryLoader` already has `readReleasingLockOnFailure` and `ReadOperation`** (for one chunk). They become
  `readChunkReleasingLockOnFailure` and `ReadChunkOperation`, and `loadReleasingLockOnFailure` and `LoadOperation` take the names that R2 asks for.
- **Internal helpers**: `*Parser` for text and structured documents, `*Decoder` for binary sections and materials. Readers of a part of a
  file keep their names, as the issue allows; they are listed in the pull request.
- **Old names in release notes**: the entries of the unreleased version use the new names. The two entries of 1.7.0 in `whats-new.adoc` that name
  `LoaderException` or "Loaders" are reworded, because AC-DOC only allows old names in the migration table. The released sections of `CHANGELOG.md` do not change.
- **The migration table goes from the names of 1.7.1 to the final names**, as it does today. Names that only existed in unreleased code
  (`GeometryLoader`, `PLYLoader`...) are not a migration source and do not appear.

Source: GitHub issue #81
Base branch: develop
Evidence: none
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R1, R2). No old name is left […] only returns words unrelated to reading a file […] each one listed in the pull request." | `grep` of the issue | Task 3, Task 4, Task 5, Task 8.1 | cli |
| 2 | "AC2 (R1, R3, R4, R6). The public API has the new names […] shows only renames: same number of types and members" | `javap -protected` of `develop` with the rename map applied, compared with the branch: empty diff | Task 2, Task 3, Task 4, Task 8.2 | cli |
| 3 | "AC3 (R5). No simple name is shared between `com.irurueta.geometry.io` and `com.irurueta.geometry.io.internal.*`" | `find` commands of the issue | Task 1, Task 8.3 | cli |
| 4 | "AC4 (R7). The behaviour is unchanged […] 9442 tests, line coverage 98.66% and branch coverage 94.26%" | full unit suite with JaCoCo; bytecode comparison | Task 1, Task 2, Task 3, Task 4, Task 5, Task 8.4 | text |
| 5 | "AC5 (R7). The quality baselines stay at 0 […] and the Javadoc of main and test sources builds without errors." | commands of `CLAUDE.md` | Task 8.5 | cli |
| 6 | "AC6 (R7). History follows the files" | `git log --follow`; `git diff -M --summary develop` | Task 1, Task 2, Task 3, Task 4, Task 8.6 | cli |
| 7 | "AC-DOC. Functional documentation: Antora site (`docs/modules/`), `README.md` and `CLAUDE.md` […]" | `/iru-update-docs`; `npm run build`; `npm run validate:mermaid`; `grep` of the issue | Task 6, Task 7, Task 8.7 | none |

## Current code state

- `src/main/java/com/irurueta/geometry/io` has 41 public or package-private types with `Loader` in the name, and `src/test/java` about 40 test
  classes. `loader` appears about 6700 times and `LoaderException` 5700 times in main and test sources.
- **Hierarchy:** `AbstractFileLoader` (package-private: `reader`, `file`, `locked`, `createReader(File)`) is the superclass of `GeometryLoader` and
  `MaterialLoader`. `AbstractStagedLoader`, `PointCloudLoader` and `SfMLoader` extend `GeometryLoader`, and each format has a loader, most with a
  nested `*LoaderIterator`. `GeometryWriter` has the protected field `loader`.
- **Collisions of a mechanical rename:**

  | Rename | What is there already |
  |---|---|
  | `loadReleasingLockOnFailure`, `LoadOperation` in `GeometryLoader` | `readReleasingLockOnFailure`, `ReadOperation` (both functional parameters, so overloads would be ambiguous for lambdas) |
  | `loader` → `reader` in `BinaryLoader`, `E57Loader`, `LASLoader`, `OBJLoader`, `PCDLoader`, `PLYLoader`, `STLLoader`, `ThreeDSLoader`, `XYZLoader` | `reader`, the file access object. The nested iterators use both `loader` and `reader`, so a wrong capture may still compile |
  | `loader` → `reader` in `OFFWriter`, `PLYWriter`, `PointCloudWriter`, `VTKWriter` | local variables `reader` |
  | `COLMAPLoader` → `COLMAPReader` | `internal.sfm.COLMAPReader` |
  | `ThreeDSLoader.loadedMaterials` → `readMaterials` | a method called `readMaterials` |
  | `createLoader` → `createReader` in tests | `createReader(File)` of `AbstractFileLoader` |
  | `load_when…` → `read_when…` in tests | five names exist with both prefixes, e.g. `read_whenNoPoints_throwsLoaderException` |

- **Words that must not change:** `payload`, `ChunkSplitter.MAP_LOAD_FACTOR_INVERSE` and `MeshStager.LOAD_FACTOR` (hash tables),
  `E57PagedReader.loadPage` and `loadedPage` (page cache), and calls to the JDK such as `Properties.load`.
- **Line length and imports:** `GeometryDataException` has 6 characters more than `LoaderException` and Checkstyle allows 120 columns; `ImportOrder` is
  checked too, and `LoaderException` and `GeometryDataException` are not in the same place of the alphabet.
- No type name is used by reflection or in a resource. `spotbugs-exclude.xml`, `pom.xml` and the Checkstyle files do not name an old type.
- **Documentation:** 23 pages of `docs/modules/ROOT/pages`, `docs/modules/ROOT/attachments/mesh-v2.schema.json` (one description), `README.md`,
  `CLAUDE.md` and `CHANGELOG.md`. The only Mermaid diagrams are in `index.adoc`. `whats-new.adoc` has the section "Migrating from 1.7.1".
- `docs/node_modules` is tracked by git: every bulk command must name its paths (`src/main/java`, `src/test/java`, `docs/modules`, the root files).
- Untracked files that are not part of this work and must not be committed: `.DS_Store`, `.secrets.baseline` and
  `src/test/java/com/irurueta/geometry/.DS_Store`. `build-info.properties` is regenerated by each build and must not be committed either.

### Rename map

Types:

| Old | New |
|---|---|
| `AbstractFileReaderAndWriter`, `FileReaderAndWriter`, `MappedFileReaderAndWriter` | `AbstractFileAccess`, `FileAccess`, `MappedFileAccess` |
| `LoaderException` | `GeometryDataException` |
| `GeometryLoaderIterator`, `GeometryLoaderIteratorListener` | `DataChunkIterator`, `DataChunkIteratorListener` |
| `AbstractFileLoader`, `AbstractStagedLoader` | `AbstractFileReader`, `AbstractStagedReader` |
| any other `X…Loader…` (`GeometryLoader`, `PLYLoader`, `MaterialLoaderListener`, nested `PLYLoaderIterator`...) | `X…Reader…` |
| `internal.sfm.COLMAPReader` | `COLMAPParser` |
| `internal.json.JsonGeometryReader`, `AbstractJsonGeometryReader`, `JsonV1Reader`, `JsonV2Reader` | `JsonGeometryParser`, `AbstractJsonGeometryParser`, `JsonV1Parser`, `JsonV2Parser` |
| `internal.vtk.VTKLegacyReader`, `VTKXmlReader` | `VTKLegacyParser`, `VTKXmlParser` |
| `internal.binary.BinaryV3Reader` | `BinaryV3Decoder` |
| `internal.gltf.GLTFMaterialReader`, `internal.threeds.ThreeDSMaterialReader` | `GLTFMaterialDecoder`, `ThreeDSMaterialDecoder` |

Internal types that keep their names, because they read a part of a file: `DXFGroupReader`, `DXFEntityReader`, `E57PagedReader`, `X3DCharReader`,
`X3DSceneReader`, `COLLADASceneReader`, `USDASceneReader`, `GLTFAccessorReader`, `GLTFPrimitiveReader`, `ThreeDSChunkReader`, `ThreeDSMeshReader`,
`ThreeMFModelReader`, `ThreeMFPropertyReader` (and `XmlReaders`, a factory of `XMLStreamReader`).

Members, parameters and variables:

| Old | New |
|---|---|
| `reader`, `dataReader`, `createReader`, `openReader`, `getReader`, `readerOf` that hold or give a file access object | `fileAccess`, `dataAccess`, `createFileAccess`, `openFileAccess`, `getFileAccess`, `fileAccessOf` |
| `readReleasingLockOnFailure`, `ReadOperation` (the existing ones, one chunk) | `readChunkReleasingLockOnFailure`, `ReadChunkOperation` |
| `loadReleasingLockOnFailure`, `LoadOperation` | `readReleasingLockOnFailure`, `ReadOperation` |
| `load()` | `read()` |
| `onLoadStart`, `onLoadEnd`, `onLoadProgressChange` | `onReadStart`, `onReadEnd`, `onReadProgressChange` |
| `onMaterialLoaderRequested`, `defaultMaterialLoader` | `onMaterialReaderRequested`, `defaultMaterialReader` |
| `prepareLoading`, `startLoading`, `abandonLoading`, `isLoaderFile` | `prepareReading`, `startReading`, `abandonReading`, `isReaderFile` |
| `loader`, `sourceLoader`, `materialLoader`, `loaderIterator`... | `reader`, `sourceReader`, `materialReader`, `readerIterator`... |
| `ThreeDSLoader.loadedMaterials` | `fileMaterials` |

## Implementation steps

### Group 1 — Parallelizable: no — both tasks edit the readers of the formats and `BinaryV3Reader`

- [x] **Task 1. Free the names of the internal helpers** _(java)_ — implemented: ten helpers and seven tests renamed; full suite 9442 tests green, Checkstyle main+test 0, Javadoc OK; group validated: coverage unchanged, no new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 1.1. Before any change, save the references of `develop` in the scratch folder, out of the repository: compiled classes
    (`target/classes`), `javap -protected` of the public types of `com.irurueta.geometry.io`, the number of tests and the JaCoCo line and branch coverage.
    Task 8 compares with them.
  - [x] Task 1.2. Rename with `git mv` the ten internal helpers of the rename map and their tests (`JsonV1ReaderTest`, `JsonV2ReaderTest`, `BinaryV3ReaderTest`,
    `GLTFMaterialReaderTest`, `ThreeDSMaterialReaderTest`, `VTKLegacyReaderTest`, `VTKXmlReaderTest`), and update every use, Javadoc link and import. Match whole
    words (`\bCOLMAPReader\b`), so `COLMAPLoader` does not change yet.
  - [x] Task 1.3. Rename the variables named after the old helpers (`v3Reader` → `v3Decoder`, `meshReader` → `meshParser`...) and update their Javadoc ("Reader of a JSON
    mesh document" → "Parser of a JSON mesh document").
  - [x] Task 1.4. Compile main and tests, run the tests of `json`, `binary`, `gltf`, `threeds`, `vtk` and `sfm` through `iru-gate-runner`, and commit.
- [x] **Task 2. Rename the file access types and their variables** _(java)_ — implemented: six files renamed, identifiers renamed by resolved type; full suite 9442 tests green, Checkstyle main+test 0, Javadoc OK; group validated: coverage unchanged (line 34511/34980, branch 18840/19988), no new Checkstyle, PMD, CPD or SpotBugs issues.
  - [x] Task 2.1. `git mv` `AbstractFileReaderAndWriter`, `FileReaderAndWriter`, `MappedFileReaderAndWriter` and their tests to `AbstractFileAccess`, `FileAccess` and
    `MappedFileAccess`, and update every use.
  - [x] Task 2.2. Rename every field, parameter, variable and method that holds or gives an `AbstractFileAccess` as in the rename map, in `io`, `internal` and tests. Decide by the
    type, not by the name: a `reader` that is an `XMLStreamReader`, a `java.io.Reader`, an `E57PagedReader` or a `DXFGroupReader` does not change here.
    For the inferred ones (`final var reader = createReader(...)`), follow the method that returns it.
  - [x] Task 2.3. Update the prose that calls this object "reader" ("The reader is left at the start of the file" → "The file access is left at the start of the file").
  - [x] Task 2.4. Check that no `reader` of a file access type is left: `grep -rnE "FileAccess \w*[rR]eader" src` returns nothing, and in the classes with nested iterators of
    the collision table no `reader` is left at all, except those of the types of Task 2.2.
  - [x] Task 2.5. Compile, run the complete suite through `iru-gate-runner`, and commit.

### Group 2 — Parallelizable: no — both tasks edit almost every file of `src`

- [x] **Task 3. Rename the exception and the iterator** _(java)_ — implemented: four files renamed, layout fixed; full suite 9442 tests green (2 skipped), Checkstyle main+test 0; group validated: line 34512/34981, branch 18840/19988, no new Checkstyle, PMD, CPD or SpotBugs issues, Javadoc OK.
  - [x] Task 3.1. `git mv` `LoaderException` and `LoaderExceptionTest` to `GeometryDataException` and `GeometryDataExceptionTest`. It stays a subclass of `GeometryIOException` and the
    superclass of `InvalidTextureException` and `LostDataException`. Update every use, and the test names (`…_throwsLoaderException` → `…_throwsGeometryDataException`). Its Javadoc has
    to fit readers and writers:
    ```java
    /**
     * Raised if the data of a geometry file is corrupted, cannot be interpreted or cannot be written in the requested
     * format. It is thrown by readers and by writers.
     */
    public class GeometryDataException extends GeometryIOException {
    ```
  - [x] Task 3.2. `git mv` `GeometryLoaderIterator` and `GeometryLoaderIteratorListener` to `DataChunkIterator` and `DataChunkIteratorListener`, and update every use. The nested
    `*LoaderIterator` classes change in Task 4.
  - [x] Task 3.3. Put the imports of `GeometryDataException` and `DataChunkIterator` in alphabetical order, break the lines that go over 120 columns, and align again the
    Javadoc tags that were aligned in columns with the old names.
  - [x] Task 3.4. Compile, run the complete suite and Checkstyle (main and test) through `iru-gate-runner`, and commit.
- [x] **Task 4. Rename the loaders and their members** _(java)_ — implemented: 72 files renamed; full suite 9442 tests green (2 skipped); group validated: line 34512/34981, branch 18840/19988, no new Checkstyle, PMD, CPD or SpotBugs issues, Javadoc OK.
  - [x] Task 4.1. In `GeometryLoader`, first rename `readReleasingLockOnFailure` and `ReadOperation` to `readChunkReleasingLockOnFailure` and `ReadChunkOperation` with every use, and compile.
    Only then rename `loadReleasingLockOnFailure` and `LoadOperation` (also those of `MaterialLoader`).
  - [x] Task 4.2. `git mv` every `*Loader*.java` left in `src/main/java` and `src/test/java`, nested `*LoaderIterator` classes included (`PLYReaderIterator`, `LoaderIteratorListenerImpl` →
    `DataChunkIteratorListenerImpl`), and the test helpers (`LoaderFactory`, `MockedLoader`, `StrippedLoader`, `ListenedLoad`, `LoadAction`, `LoadedStorageModes`).
  - [x] Task 4.3. Rename the members, parameters and variables of the rename map: `load()` → `read()`, the callbacks, the protected field `GeometryWriter.loader` → `reader`, the helpers
    of tests (`createLoader` → `createReader`, `loadAll` → `readAll`...). Before replacing in a file, check that the new name is not in it with another meaning; pay attention to
    `STLLoaderTest`, that has both `loadChunks` and `readChunks`.
  - [x] Task 4.4. Rename the tests: `load_when…` → `read_when…`, `…returnsPlyLoader…` → `…returnsPlyReader…`, `…loadsAllFaces` → `…readsAllFaces`. If two tests of one class get the same name, give
    one a more specific name: never remove or merge a test.
  - [x] Task 4.5. Imports in order, lines within 120 columns, and parameters that hide a field named `newX` or, as today, relaxed only in constructors and setters.
  - [x] Task 4.6. Compile, run the complete suite and Checkstyle (main and test) through `iru-gate-runner`, and commit.

### Group 3 — Parallelizable: yes (one task)

- [x] **Task 5. Update the prose of the sources** _(java)_ — implemented: prose and message literals of 175 files; full suite 9442 tests green (2 skipped); group validated: line 34512/34981, branch 18840/19988, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc OK; bytecode differs only in message strings.
  - [x] Task 5.1. Replace "loader", "load", "loads", "loading" and "loaded" where they mean reading a file, in Javadoc, comments and messages of `src/main/java` and `src/test/java`: "loading process" →
    "reading process", "the file read by the loader" → "the file read by the reader", "Loads the materials" → "Reads the materials". Leave the words listed in "Current code state".
  - [x] Task 5.2. Read the changed sentences again and fix those that a replacement makes wrong or clumsy: "a reader that reads read data", "is loaded because" (in `setFile`, it means *locked*), "a" or "an" before a
    renamed type, and sentences that say both "load" and "read" for different things.
  - [x] Task 5.3. Update the assertions on messages whose text changes. No other string literal changes: names of temporary files, keys and tokens written to files stay equal.
  - [x] Task 5.4. Run the complete suite and the four static analysis tools (Checkstyle main and test, PMD, CPD, SpotBugs) through `iru-gate-runner`, fix every finding, and commit.

### Group 4 — Parallelizable: yes (they edit different files)

- [x] **Task 6. Update `CLAUDE.md`, `README.md`, `CHANGELOG.md` and the configuration** — implemented: `CLAUDE.md`, `README.md`, `CHANGELOG.md` and one comment of `checkstyle.xml` ("loaders" -> "readers"); `spotbugs-exclude.xml`, `pom.xml`, `checkstyle-test.xml` and `.claude/skills/` name no old type. Documentation only, no tests or quality run.
  - [x] Task 6.1. `CLAUDE.md`: every old name and "loader", the exceptions of "Type names" (`Material`, `MaterialReader`, `MaterialReaderListener`, and `DataChunkIterator` and `DataChunkIteratorListener`; `GeometryDataException` already
    follows the rule), and a new rule: `Reader` is a format reader of the public API; an internal helper is a `*Parser` or `*Decoder`, or the reader of a part of a file; file access variables are named
    `fileAccess`. Update the table of irurueta dependencies and the "Very large files" and "Text encoding" sections.
  - [x] Task 6.2. `README.md`: names, code examples and prose.
  - [x] Task 6.3. `CHANGELOG.md`: use the new names in `[Unreleased]` and add an entry in *Changed* for this rename, marked as breaking, that names the main changes. Do not change released versions.
  - [x] Task 6.4. Check again `spotbugs-exclude.xml`, `pom.xml`, `checkstyle.xml`, `checkstyle-test.xml` and `.claude/skills/` for old names of this library (the matches of `ClassLoader` in the skills are not).
- [x] **Task 7. Update the documentation site with `/iru-update-docs`** — implemented: 24 pages and the schema description, a new class diagram of the readers in `index.adoc`, migration tables up to the final names (from tag 1.7.1); `npm run build` with no warnings, `validate:mermaid` 3 of 3 diagrams passed. Documentation only, no tests or quality run.
  - [x] Task 7.1. Target: Antora (`docs/modules/`). Pages: every page that names a renamed type or method. Update names, code examples, headings ("Loading a PLY file" → "Reading a PLY file"), prose,
    keywords, and the `xref` anchors to the headings that change. Check that the code examples use existing names.
  - [x] Task 7.2. `index.adoc`: the class diagrams (uml-class, Mermaid) with the new names, with quoted labels as `CLAUDE.md` asks.
  - [x] Task 7.3. `whats-new.adoc`: new names in *Unreleased*, an entry for this change, and the "Migrating from 1.7.1" tables (api) up to the final names: `Loader` → `GeometryReader`, `LoaderPLY` → `PLYReader`, `LoaderIterator` →
    `DataChunkIterator`, `LoaderListenerOBJ` → `OBJReaderListener`... Add the public types and members of 1.7.1 that were not in the table and change now: `LoaderException`, `MaterialLoader`, `MaterialLoaderListener`, the
    three file access types, `load()`, `onLoadStart`, `onLoadEnd`, `onLoadProgressChange`, `onMaterialLoaderRequested` and the protected members. Take the names of 1.7.1 from its tag or its `-sources.jar`, not from memory.
  - [x] Task 7.4. Reword the two entries of 1.7.0 that name old types, without changing what they say.
  - [x] Task 7.5. The description of `docs/modules/ROOT/attachments/mesh-v2.schema.json` that says "loader": only that text, the schema does not change.
  - [x] Task 7.6. `cd docs && npm run build` without errors or warnings, and `npm run validate:mermaid` with the commands of `CLAUDE.md`; then restore `docs/node_modules/.package-lock.json` and
    leave no other change in `docs/node_modules` or `docs/package*.json`.

### Group 5 — Parallelizable: yes (one task)

- [x] **Task 8. Verify the acceptance criteria**
  - [x] Task 8.1. AC1: run `grep -rnE "Loader|[lL]oad(ing|ed|s)?\b" src/main/java src/test/java`, and also `grep -rniE "load"` for compound names. List each word left with its reason, for the pull request.
  - [x] Task 8.2. AC2: apply the rename map to the `javap -protected` output of `develop` (Task 1.1), sort it, and compare it with that of the branch. The diff must be empty.
  - [x] Task 8.3. AC3: the list of simple names of `src/main/java` has no duplicates, and `find src/main/java -path '*internal*' -name '*Reader.java'` returns only the types that keep their names.
  - [x] Task 8.4. AC4: `mvn clean install -P '!extras'` with JDK 21: 9442 tests, line coverage 98.66% and branch coverage 94.26%. As an extra check of R7, compare the instructions of `javap -p -c` of `develop`, with the
    rename map applied and without the constant pool indices, with those of the branch: only the strings of messages may differ.
  - [x] Task 8.5. AC5: Checkstyle (main and test), PMD, CPD and SpotBugs with 0 findings, and the Javadoc command of `CLAUDE.md` without errors.
  - [x] Task 8.6. AC6: `git log --follow` of `PLYReader.java` shows the commits of `PLYLoader.java`, and `git diff -M --summary develop` (the result of a squash merge) shows the renamed files as renames. List those under
    the 50% similarity of git, if any.
  - [x] Task 8.7. AC-DOC: `grep -rn "Loader" docs/modules README.md CLAUDE.md` returns only the migration table. Update the number of tests and coverage in `CLAUDE.md` only if they changed.
