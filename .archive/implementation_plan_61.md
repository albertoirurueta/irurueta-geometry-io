# Implementation plan — Fix the Javadoc error that breaks the Develop workflow

## Task summary

The `Run tests` step of the `Develop` workflow fails in `mvn site`, because the Javadoc of a test class links to a
method signature that does not exist. Fix the link, and add a note to `CLAUDE.md` to generate the Javadoc of main and
test sources before creating a pull request. The issue body is the reference for the facts: `gh issue view 61`.

Choices made on the user's behalf (challenge them in review):

- **The note goes in `## Build and analysis`**: the placement the issue suggests, next to the other commands.
- **No workflow or `pom.xml` change**: the issue asks for a note, not for a new build gate.
- **No `CHANGELOG.md` or Antora change**: only test Javadoc and contributor tooling change, nothing users can see (same
  choice as `.archive/implementation_plan_33.md`).
- **Javadoc warnings are left alone**: the issue puts them out of scope, and they do not break the build.

Source: GitHub issue #61
Base branch: develop
Evidence: none
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "The reference in `LoaderBinaryTest` points to `#fullMaterial(ByteOrder)`." | `grep -n "fullMaterial()" src/test/java/com/irurueta/geometry/io/LoaderBinaryTest.java` finds nothing | Task 1 | text |
| 2 | "The Javadoc command above ends with `BUILD SUCCESS` and no `error:` lines." | run the command documented in `CLAUDE.md` | Task 3.1 | cli |
| 3 | "`mvn site -Djacoco.skip -DskipTests -P '!extras'` ends with `BUILD SUCCESS`." | run the command | Task 3.2 | cli |
| 4 | "`CLAUDE.md` says to run the Javadoc check, for main and test sources, before creating a PR." | manual: read the note | Task 2 | none |
| 5 | "The `Run tests` step of the `Develop` workflow passes after merging into `develop`." | manual: check the workflow run after the merge; Task 3 runs the same commands locally beforehand | Task 3 | none |

## Current code state

- `src/test/java/com/irurueta/geometry/io/LoaderBinaryTest.java:744`: the Javadoc of `TEXTURE_PROPERTY_COUNT` has
  `{@link #fullMaterial()}`. The only declaration is `fullMaterial(final ByteOrder order)` (line 4171). `ByteOrder` is
  already imported (line 44), and line 4187 already uses the right form, `{@link #fullMaterial(ByteOrder)}`.
- `.github/workflows/develop.yml:30-31`: `mvn clean jacoco:prepare-agent install jacoco:report javadoc:jar source:jar`
  passes; `mvn site -Djacoco.skip -DskipTests -P '!extras'` fails in the Test Javadoc report.
- `pom.xml` `<reporting>` sets `<show>private</show>` for `maven-javadoc-plugin`. Goals run from the command line do not
  read `<reporting>`, so they need `-Dshow=private`.
- `CLAUDE.md` `## Build and analysis`: a `bash` block, a paragraph about reports, and a paragraph about
  `build-info.properties`. It has no Javadoc check. Style: terse, lines of at most 120 characters.
- The fix and both commands were already tried in a scratch copy: both succeed on JDK 21.

## Implementation steps

### Group 1 — `Parallelizable: yes`

- [x] **Task 1. Fix the broken Javadoc reference** _(java)_
  - [x] Task 1.1. In `src/test/java/com/irurueta/geometry/io/LoaderBinaryTest.java`, in the Javadoc of
    `TEXTURE_PROPERTY_COUNT`, replace `{@link #fullMaterial()}` with `{@link #fullMaterial(ByteOrder)}`. Change
    nothing else in the file.
- [x] **Task 2. Add the Javadoc check to `CLAUDE.md`**
  - [x] Task 2.1. At the end of `## Build and analysis`, add a paragraph saying that before creating a pull request the
    Javadoc of both main and test sources must be generated without errors, followed by this `bash` block:
    ```bash
    mvn clean test-compile javadoc:javadoc-no-fork javadoc:test-javadoc-no-fork -Dshow=private -P '!extras'
    ```
  - [x] Task 2.2. After the block, explain briefly: `mvn clean install` and `javadoc:jar` do not generate the Javadoc of
    the tests, CI only does it in `mvn site`; `-Dshow=private` is required because goals run from the command line do
    not use the `<reporting>` configuration of `pom.xml`; errors (`error:`) break the build, warnings do not.
  - [x] Task 2.3. Keep the new lines at 120 characters or less, and leave every other section and the baselines untouched.

### Group 2 — `Parallelizable: no — both commands write to target/`

- [x] **Task 3. Verify the build**
  - [x] Task 3.1. With JDK 21, run the command added in Task 2.1. Expect `BUILD SUCCESS` and no `error:` lines.
  - [x] Task 3.2. Run `mvn site -Djacoco.skip -DskipTests -P '!extras'`. Expect `BUILD SUCCESS`.
  - [x] Task 3.3. Run the tests of `LoaderBinaryTest` through the `iru-gate-runner` agent (`iru-java-test`). Expect no
    failures.
  - [x] Task 3.4. Check that `git diff --stat develop` lists only `LoaderBinaryTest.java` and `CLAUDE.md` (plus the
    archived plan), and that `build-info.properties` is not staged (restore it if the builds regenerated it).
