# Implementation plan — Rename the `MeshWriter*` types to `Writer*`

## Task summary

Give writers the same naming scheme as loaders: `MeshWriter` + format becomes `Writer` + format, and the format goes at
the end of the listener names. It is a rename only: behaviour, method names, constructor parameters and the bytes
written do not change. Full text: `gh issue view 59`.

| Old name | New name |
|---|---|
| `MeshWriter` | `Writer` |
| `MeshWriterBinary` | `WriterBinary` |
| `MeshWriterJson` | `WriterJson` |
| `MeshWriterListener` | `WriterListener` |
| `MeshWriterJsonListener` | `WriterListenerJson` |
| `MeshWriterTest`, `MeshWriterBinaryTest`, `MeshWriterJsonTest` | `WriterTest`, `WriterBinaryTest`, `WriterJsonTest` |

Choices made on the user's behalf (challenge them in review):

- **Main and test sources are one task**: they only compile together, so splitting them gives no checkable step.
- **Unreleased changelog entries use the new names, also where they describe older behaviour** (as the issue asks). The
  one sentence that a plain replacement would make false is reworded (Task 2.2).
- **The related issues (#41, #47, #48, #49, #50, #54) are not edited by these tasks.** Editing them is public, so
  `/iru-issue` does it after the implementation, with the user's confirmation.
- **No deprecated aliases and no version change in `pom.xml`** (decided in the issue).

Source: GitHub issue #59
Base branch: develop
Evidence: none
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "`git grep MeshWriter` only finds matches in `.archive/`, in changelog and what's-new entries of released versions, and in the entry that describes this rename." | run `git grep -n MeshWriter -- ':!.archive'` | Task 1, Task 2, Task 3.1 | cli |
| 2 | "`javap -protected` against `develop` shows only the renamed types and the signatures that use them." | normalised `javap` diff | Task 1, Task 3.2 | cli |
| 3 | "All existing tests pass with only names changed, and the number of tests stays the same." | full unit suite, 3277 tests; normalised source diff | Task 1, Task 3.3 | text |
| 4 | "Checkstyle, PMD, CPD and SpotBugs stay at 0 findings." | commands of `CLAUDE.md` | Task 3.4 | cli |
| 5 | "The documentation builds with `cd docs && npm run build`." | run the command | Task 2, Task 3.5 | cli |

## Current code state

All types are in `src/main/java/com/irurueta/geometry/io/`:

- `MeshWriter` (abstract): protected field `listener`, two protected constructors, `getListener`/`setListener`, and a
  private nested class `Listeners` that keeps a `MeshWriter writer`.
- `MeshWriterBinary` and `MeshWriterJson` extend it. `MeshWriterJson` line 503 tests
  `listener instanceof final MeshWriterJsonListener listener2`.
- `MeshWriterListener`: all 10 methods take a `MeshWriter writer`. `MeshWriterJsonListener` extends it, and its two
  methods take a `MeshWriterJson writer`.
- `package-info.java` already says "Writer". No source uses `java.io.Writer` or imports `java.io.*`, so nothing clashes.

Tests with the old names: the three to rename, plus `BinaryV3WriterTest` (Javadoc link), `LoaderBinaryTest`,
`LoaderIteratorPLYTest`, `MeshFormatDetectorTest` and `TwoTrianglesTestFiles`.

Documentation with the old names: `README.md`, `CHANGELOG.md`, and in `docs/modules/ROOT/pages/`: `index.adoc`,
`format-binary.adoc`, `format-json.adoc`, `format-ply.adoc`, `whats-new.adoc`. The only mention in a released version is
in the first release of `CHANGELOG.md` ("`MeshWriter` implementations to write meshes in custom binary and JSON
formats.", line 258). No mention in `CLAUDE.md`, `.claude/`, the XML files or the workflows.

Not renamed: `Loader*`, `MaterialLoader*`, `MeshFormat`, `MeshFormatDetector`, `BinaryV3Reader`, `BinaryV3Writer`,
`*FileReaderAndWriter`, and everything in `.archive/`.

## Implementation steps

### Group 1 — Parallelizable: yes (one task)

- [x] **Task 1. Rename the writer types and their tests** _(java)_
  - [x] Task 1.1. Rename with `git mv`, in `src/main/java/com/irurueta/geometry/io/`: `MeshWriter.java` → `Writer.java`,
    `MeshWriterBinary.java` → `WriterBinary.java`, `MeshWriterJson.java` → `WriterJson.java`,
    `MeshWriterListener.java` → `WriterListener.java`, `MeshWriterJsonListener.java` → `WriterListenerJson.java`; and in
    `src/test/java/com/irurueta/geometry/io/`: `MeshWriterTest.java` → `WriterTest.java`,
    `MeshWriterBinaryTest.java` → `WriterBinaryTest.java`, `MeshWriterJsonTest.java` → `WriterJsonTest.java`.
  - [x] Task 1.2. Replace the names in every `.java` file under `src/`, code and Javadoc. The order matters:
    `MeshWriterJsonListener` goes first, or it becomes `WriterJsonListener`:
    ```bash
    git grep -l MeshWriter -- src | xargs perl -pi -e 's/MeshWriterJsonListener/WriterListenerJson/g; s/MeshWriter/Writer/g'
    ```
  - [x] Task 1.3. Realign by hand the continuation lines that were aligned with a renamed declaration (for example
    `createWriter` in `WriterTest`). Change no logic, literal, test name or test count. Do not add or remove tests.
  - [x] Task 1.4. Compile main and tests from clean (`mvn clean test-compile -P '!extras'`, JDK 21) and check that
    `git grep MeshWriter -- src` finds nothing.

### Group 2 — Parallelizable: yes (one task)

- [x] **Task 2. Update the documentation**
  - [x] Task 2.1. Replace the names, in the same order as Task 1.2, in `README.md` and, in `docs/modules/ROOT/pages/`,
    in `index.adoc` (keywords, text and the Mermaid node `W(MeshWriter)`), `format-binary.adoc`, `format-json.adoc`
    (including the source and Javadoc links) and `format-ply.adoc`. Rewrap only lines that need it.
  - [x] Task 2.2. `CHANGELOG.md`: use the new names in `[Unreleased]` only; leave `[1.7.1]` and older as they are. Reword
    "`MeshWriterJson` and `MeshWriter` are unchanged" to "The constructors of `WriterJson` and `Writer` keep their
    parameters", because those types are now renamed. Add this entry at the start of `### Changed` of `[Unreleased]`:
    ```markdown
    - **Incompatible:** writers now follow the naming scheme of loaders. Behaviour, methods and written files do not
      change, and there are no deprecated aliases: replace the old names in your code.
      - `MeshWriter` is now `Writer`.
      - `MeshWriterBinary` is now `WriterBinary`.
      - `MeshWriterJson` is now `WriterJson`.
      - `MeshWriterListener` is now `WriterListener`.
      - `MeshWriterJsonListener` is now `WriterListenerJson`.
      - Code that imports both `com.irurueta.geometry.io.*` and `java.io.*` and uses `Writer` needs an explicit import.
    ```
  - [x] Task 2.3. `whats-new.adoc`: use the new names in `== Unreleased` and add, as its first bullet, a `⚠️`
    breaking-change entry with the five old and new names and the `java.io.Writer` note.

### Group 3 — Parallelizable: yes (one task)

- [x] **Task 3. Verify the acceptance criteria**
  - [x] Task 3.1. `git grep -n MeshWriter -- ':!.archive'` finds only the rename entries of `CHANGELOG.md` and
    `whats-new.adoc` and the entry of the first release in `CHANGELOG.md`. (`implementation_plan.md` is ignored by git.)
  - [x] Task 3.2. Compare the public API with `develop`. Compile `develop` in a temporary `git worktree` in the
    scratchpad, run `javap -protected` on all classes of both builds, apply the replacements of Task 1.2 to the
    `develop` output, sort by class and diff: there must be no difference. Remove the worktree afterwards.
  - [x] Task 3.3. Run the full unit suite through the `iru-gate-runner` agent: all pass, 3277 tests. Apply the
    replacements of Task 1.2 to the `develop` version of each changed test and diff: only whitespace may differ.
  - [x] Task 3.4. Run the Checkstyle (main and test), PMD, CPD and SpotBugs commands of `CLAUDE.md`: 0 findings.
  - [x] Task 3.5. Run `cd docs && npm run build`, and
    `mvn clean test-compile javadoc:javadoc-no-fork javadoc:test-javadoc-no-fork -Dshow=private -P '!extras'`: both end
    without errors.
  - [x] Task 3.6. Restore `src/main/resources/com/irurueta/geometry/io/build-info.properties` if the builds changed it
    (`git checkout -- <file>`).
