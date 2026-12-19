# Implementation plan — Format as a prefix and `Geometry` for the shared types

## Task summary

Type names put the file format sometimes last (`LoaderPLY`) and sometimes first (`PLYStorageMode`), and `Writer` clashes
with `java.io.Writer`. The format becomes always a prefix (`PLYLoader`) and the types shared by all formats start with
`Geometry` (`GeometryLoader`). It is a rename only: behaviour, constructor parameters and the bytes written do not change,
and there are no deprecated aliases. The name tables are in the issue (`gh issue view 66`).

Choices made on the user's behalf (challenge them in review):

- **The rename is a script (Task 1.1), run once.** It was tried on a copy of `develop`: it compiles, it changes 98 files with
  the same number of lines, and it leaves only 36 lines over 120 characters (8 in main, 28 in tests) and 2 wrong articles.
- **Main and test sources are one task**: they only compile together.
- **`LoaderStreamPositionsTest` keeps its name.** The tables of the issue do not list it, and it tests loaders of two formats,
  not the type `Loader`.
- **"Loader" and "Writer" as plain words stay** ("Writer under test", "Loader iterator in charge of…"), as does "mesh" in text
  ("Returns mesh format…", the heading "Mesh features").
- **One migration table, in `whats-new.adoc`.** `CHANGELOG.md` states the rules and links to it, so there are not two copies. It
  has only types that 1.7.1 released: `TextureCoordinateNamesPLY`, `MeshFeature`, the JSON loader, the OBJ, PLY and STL writers
  and others are new in this release and are not in it.
- **The `git grep -nE '\b…'` commands of AC2 and AC8 are run with `-P`.** With `-E`, `git grep` on macOS does not support
  `\b` and finds nothing, so the check would always pass.
- **The related issues (#41, #48 to #53 and #55) are not edited by these tasks.** Editing them is public: `/iru-issue` proposes
  it after the implementation.

Source: GitHub issue #66
Base branch: develop
Evidence: none
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R1). No type has the format as a suffix." | `grep` of the issue | Task 1, Task 4.1 | cli |
| 2 | "AC2 (R1, R3). The old names only remain in historical records." | `git grep -nP` | Task 1, Task 2, Task 3, Task 4.1 | cli |
| 3 | "AC3 (R2). The public API only changes in names." | normalised `javap -protected` diff | Task 1, Task 4.2 | cli |
| 4 | "AC4 (R2). All tests pass with only names changed, and the number of tests is the same as in `develop`." | full unit suite (4559 tests); normalised source diff | Task 1, Task 4.2, Task 4.3 | text |
| 5 | "AC5 (R2). Checkstyle (main and test), PMD, CPD and SpotBugs stay at 0 findings." | commands of `CLAUDE.md` | Task 1.4, Task 4.3 | cli |
| 6 | "AC6 (R1). The Javadoc of main and test sources is generated without errors." | Javadoc command of the issue | Task 1.3, Task 4.3 | cli |
| 7 | "AC7 (R4). `CLAUDE.md` states both rules […] and its existing mentions of the old names are updated." | manual: review of the diff | Task 2 | none |
| 8 | "AC8 (R3, R5). The old shared types are gone." | `grep`, `git grep -nP` | Task 1, Task 4.1 | cli |
| 9 | "AC9 (R5). No public type has the same name as a type of `java.io`." | manual: compare the new names with `java.io` | Task 4.1 | none |
| 10 | "AC-DOC (R6). Functional documentation: […]" | `/iru-update-docs`; `cd docs && npm run build` without errors or warnings | Task 3, Task 4.3 | none |

## Current code state

- All sources are in `src/main/java/com/irurueta/geometry/io/` and `src/test/java/com/irurueta/geometry/io/` (one package).
- 46 types change: 40 top-level ones, with 31 test classes, and 6 nested iterators. The
  nested ones are inside `LoaderBinary` (two), `LoaderJson`, `LoaderOBJ`, `LoaderPLY` and `LoaderSTL`.
- `MESH_FORMAT_*` is used in `switch` cases of `Loader.create` and `LoaderBinaryTest`, and as a bare word in the Javadoc of
  `LoaderBinary`, `LoaderOBJ`, `LoaderPLY` (as `PLY_MESH_FORMAT`, which does not exist) and `LoaderSTL`.
- No type name is used by reflection or written to a file. No source imports `java.io.*`. The new names collide with nothing.
- Names that contain another one (`MaterialLoaderOBJ` has `LoaderOBJ`, `LoaderIteratorBinaryV3` has
  `LoaderIteratorBinary`) are why the script replaces the longest name first, in one pass.
- Old names outside the sources: `README.md`, `CHANGELOG.md`, `CLAUDE.md` (lines 99, 157 and 159), `mesh-v2.schema.json`
  (`description`) and, in `docs/modules/ROOT/pages/`, `conversion`, `format-binary`, `format-json`, `format-obj`,
  `format-ply`, `format-stl`, `index`, `reference` and `whats-new`. None in the XML files, the workflows or `.claude/`.
- `docs/node_modules` is tracked by git: **every bulk command must name its paths** (`src`, `docs/modules`, the root files).

## Implementation steps

### Group 1 — Parallelizable: yes (one task)

- [x] **Task 1. Rename the types, their members and their tests** _(java)_
  - [x] Task 1.1. Save this script as `rename.pl` in the scratchpad (not in the repository):
    ```perl
    # perl -i -p rename.pl <files>. One pass, longest names first. Run it ONCE.
    BEGIN {
      %m = qw(
        MeshFormatDetector GeometryFormatDetector  MeshFormat GeometryFormat
        MeshFeatures GeometryFeatures  MeshFeature GeometryFeature  MeshOutput GeometryOutput
        AbstractJsonMeshReader AbstractJsonGeometryReader  JsonMeshReader JsonGeometryReader
        LoaderIteratorBinaryV3 BinaryV3LoaderIterator
        LoaderPLYElementOrderTest PLYLoaderElementOrderTest
        Chunk3DS ThreeDSChunk  Material3DS ThreeDSMaterial);
      for my $f (qw(OBJ PLY STL Binary Json)) {
        $m{"$_$f"} = "$f$_" for qw(Loader LoaderListener LoaderIterator Writer WriterListener Material MaterialLoader
          MaterialWriter Vertex Header Element Property PropertyType DataType TextureCoordinateNames);
      }
      $re = join '|', sort { length $b <=> length $a } keys %m;
    }
    s/\bPLY_MESH_FORMAT\b/GeometryFormat.PLY/g;
    s/($re)/$m{$1}/g;
    s/getMeshFormat/getGeometryFormat/g;
    s/\bMESH_FORMAT_(PLY|OBJ|STL|BINARY2|BINARY3|JSON)\b/$1/g;
    s/\b(LoaderIteratorListener|LoaderIterator|LoaderListener|WriterListener)(Test)?\b/"Geometry$1" . ($2 \/\/ '')/ge;
    s/\bLoader(Test)?\b(?! (iterator|listener|and listener|to load a file|provided|decoding))/"GeometryLoader" . ($1 \/\/ '')/ge;
    s/\bWriter(Test)?\b(?! (of|to write|under test|receiving|was not|implementations|and source))/"GeometryWriter" . ($1 \/\/ '')/ge;
    ```
  - [x] Task 1.2. Rename the files with `git mv` (the base name goes through the same script) and then the contents. Only
    `.java` files: fixtures stay as they are.
    ```bash
    for f in $(git ls-files 'src/*.java'); do b=$(basename $f .java); n=$(echo "$b" | perl -p rename.pl)
      [ "$b" != "$n" ] && git mv $f $(dirname $f)/$n.java; done
    git ls-files 'src/*.java' | tr '\n' '\0' | xargs -0 perl -i -p rename.pl
    ```
    Check the file names against the tables of the issue.
  - [x] Task 1.3. Correct by hand what the script cannot know:
    - Articles: "a OBJLoaderListener" (`OBJLoader`) and "a {@link OBJWriterListener}" (`OBJWriter`) → "an".
    - Bare constants in the Javadoc of `getGeometryFormat()` in `BinaryLoader`, `OBJLoader` and `STLLoader`
      ("which is OBJ") → `GeometryFormat.OBJ` and so on, as `PLYLoader` gets `GeometryFormat.PLY`.
    - `package-info.java`: rewrap the paragraphs that the longer names make uneven.
  - [x] Task 1.4. Wrap the 36 lines over 120 characters, following the style of the code around them, and realign the
    continuation lines that were aligned with a renamed declaration. Change no logic, literal, test or test count. Keep
    members and imports in the order that Checkstyle asks for. Checkstyle (main and test) must report 0.
  - [x] Task 1.5. Compile main and tests from clean with JDK 21 (`mvn clean test-compile -P '!extras'`).
  - Done: 99 files (71 renamed). 4559 tests pass, line coverage 98.99%, branch 94.85%. Checkstyle main/test, PMD, CPD and SpotBugs 0; Javadoc main and test without errors.

### Group 2 — Parallelizable: yes (they edit different files)

- [x] **Task 2. Write the naming rules in `CLAUDE.md`**
  - [x] Task 2.1. Update the old names in the dependency table and in "Text encoding" (`OBJLoader`, `PLYLoader`,
    `JsonLoader`, `JsonWriter`).
  - [x] Task 2.2. Add to "Code conventions" a **Type names** bullet:
    - The file format is always a prefix: `PLYLoader`, `JsonWriterListener`, `BinaryV3Reader`, never `LoaderPLY`. `Abstract` goes
      before the format. It applies to nested types and tests too.
    - A format that starts with a digit is spelled out, because an identifier cannot start with one: `ThreeDSChunk`,
      `ThreeMFLoader`.
    - The types shared by all formats start with `Geometry` (`GeometryLoader`, `GeometryFormat`), not `Mesh`: the library also
      handles point clouds and lines. Those of a format do not repeat it (`PLYLoader`, not `PLYGeometryLoader`).
    - Exceptions: `Material`, `MaterialLoader`, `MaterialLoaderListener` and `LoaderException`, whose names are already clear.
- [x] **Task 3. Update the documentation (AC-DOC)** — Antora module ROOT, `README.md`, `CHANGELOG.md`; content: api and
  uml-class (Mermaid). Finish with `/iru-update-docs`.
  - [x] Task 3.1. Replace **first** the two unreleased entries of #59, because the script would damage names such as
    `MeshWriterBinary`:
    - `CHANGELOG.md`, `### Changed` of `[Unreleased]`: one **Incompatible** entry with the two rules, `getMeshFormat()` →
      `getGeometryFormat()`, the constants without `MESH_FORMAT_`, "behaviour and written files do not change, there are no
      deprecated aliases", and a link to the migration table of the documentation site. Remove the note about `java.io.Writer`.
    - `whats-new.adoc`, `== Unreleased`: one `⚠️` breaking-change bullet that links to a new subsection
      `[#_migrating_from_1_7_1]` with the table, at the end of `== Unreleased`.
  - [x] Task 3.2. Migration table, from the names of 1.7.1 straight to the final ones (26 types, then the members):
    - Shared: `Loader`, `LoaderListener`, `LoaderIterator`, `LoaderIteratorListener` → `Geometry` + the same name;
      `MeshWriter` → `GeometryWriter`; `MeshWriterListener` → `GeometryWriterListener`; `MeshFormat` → `GeometryFormat`.
    - Binary: `LoaderBinary`, `LoaderListenerBinary`, `MeshWriterBinary` → `BinaryLoader`, `BinaryLoaderListener`,
      `BinaryWriter`. JSON: `MeshWriterJson`, `MeshWriterJsonListener` → `JsonWriter`, `JsonWriterListener`.
    - OBJ: `LoaderOBJ`, `LoaderListenerOBJ`, `MaterialOBJ`, `MaterialLoaderOBJ`, `VertexOBJ` → `OBJLoader`,
      `OBJLoaderListener`, `OBJMaterial`, `OBJMaterialLoader`, `OBJVertex`. STL: `LoaderSTL` → `STLLoader`.
    - PLY: `LoaderPLY`, `HeaderPLY`, `ElementPLY`, `PropertyPLY`, `PropertyTypePLY`, `DataTypePLY` → `PLYLoader`, `PLYHeader`,
      `PLYElement`, `PLYProperty`, `PLYPropertyType`, `PLYDataType`. 3DS: `Chunk3DS`, `Material3DS` → `ThreeDSChunk`,
      `ThreeDSMaterial`.
    - Members: `getMeshFormat()` → `getGeometryFormat()`; `MESH_FORMAT_PLY`, `_OBJ`, `_STL`, `_BINARY2` → `PLY`, `OBJ`,
      `STL`, `BINARY2`.
  - [x] Task 3.3. Run the script of Task 1.1 on `README.md`, `mesh-v2.schema.json` and the eight other pages. In
    `CHANGELOG.md` and `whats-new.adoc` apply it **only to the lines of the unreleased section, without the new entries of
    Tasks 3.1 and 3.2** (for example with a line range). The released versions do not change.
  - [x] Task 3.4. Review the diff by hand: "a `OBJWriterListener`" (`format-obj.adoc`) → "an"; bare constants
    (`format-binary.adoc`, "`BINARY2` or `BINARY3`") → `GeometryFormat.BINARY2`; the source and Javadoc links; the Mermaid nodes
    and edge of `index.adoc` (`L(GeometryLoader)`, `GeometryLoaderIterator`, `W(GeometryWriter)`); keywords; and table
    and paragraph wrapping. Text that says "the naming scheme of loaders" or that a sentence makes false is reworded.
  - [x] Task 3.5. Run `/iru-update-docs`, then `cd docs && npm run build`: no errors or warnings.

### Group 3 — Parallelizable: yes (one task)

Commands that do not depend on each other run at the same time, each Maven run in its own copy of the sources (they
would otherwise share `target/`), with at most two Maven runs at once so that the machine is not overloaded.

- [x] **Task 4. Verify the acceptance criteria**
  - [x] Task 4.1. Run the searches of AC1, AC2 and AC8, the `git grep` ones with `-P` and with
    `-- ':!.archive' ':!docs/node_modules'`. Matches are allowed only in released entries and in the migration table. Compare the
    public type names with `java.io` (AC9).
  - [x] Task 4.2. Compare with `develop` in a temporary `git worktree` in the scratchpad. (a) Apply `rename.pl` to its sources and
    diff them with the branch ignoring whitespace and line breaks: only the corrections of Task 1.3 may differ. (b) Run
    `javap -protected` on all classes of both builds, apply `rename.pl` to the output of `develop`, sort by class and diff: no
    difference. Remove the worktree afterwards.
  - [x] Task 4.3. Through `iru-gate-runner`: the full unit suite (all pass, 4559 tests, `mvn clean install -P '!extras'`);
    Checkstyle (main and test), PMD, CPD and SpotBugs with 0 findings; the Javadoc command of AC6 without errors; and the
    documentation build.
  - [x] Task 4.4. Leave `src/main/resources/com/irurueta/geometry/io/build-info.properties` out of every commit. It already had
    local changes before this work, so do not discard them without asking.
