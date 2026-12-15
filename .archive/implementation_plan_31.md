# Implementation plan — Update dependencies

## Task summary

Update the irurueta dependencies declared in `pom.xml`:

- `com.irurueta:irurueta-geometry` (compile scope) 1.6.2 → 1.7.0-SNAPSHOT
- `com.irurueta:irurueta-statistics` (test scope) 1.4.1 → 1.4.2

`irurueta-geometry` 1.7.0-SNAPSHOT is only published in the Central snapshots repository, so `pom.xml` must also declare
that repository.

Choice made: the repository is declared in `pom.xml` (releases disabled, snapshots enabled) and not in a settings file,
because the CI workflows run plain `mvn`. `irurueta-geometry` already does the same.

Source: GitHub issue #31
Base branch: develop
Evidence: none
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "`mvn dependency:tree` shows `irurueta-geometry` 1.7.0-SNAPSHOT and `irurueta-statistics` 1.4.2." | `mvn dependency:tree` | Task 1, Task 3.1 | cli |
| 2 | "The build resolves all dependencies with an empty local Maven repository." | `mvn clean test` with a temporary `-Dmaven.repo.local` | Task 1.3, Task 3.2 | cli |
| 3 | "All existing tests pass (currently 694) without changing sources." | full unit test suite | Task 3.2 | text |
| 4 | "Checkstyle, PMD, CPD and SpotBugs stay at 0 findings." | static analysis reports | Task 3.3 | text |
| 5 | "`CHANGELOG.md` and `whats-new.adoc` mention the new versions." | review of the diff, Antora build | Task 2, Task 3.4 | text |

## Current code state

- Java 21 Maven library, single module, no wrapper. `pom.xml` is at the repository root.
- `pom.xml` lines 39-65 hold `<dependencies>`: junit-jupiter 5.13.4 (test), irurueta-statistics 1.4.1 (test, line 50),
  irurueta-geometry 1.6.2 (compile, line 56), commons-codec 1.23.0 (compile). `<properties>` follows directly. There is
  no `<repositories>` element.
- `.github/workflows/{develop,master,manual_develop}.yml` run `mvn` without a settings file that adds repositories;
  `mvnsettings.xml` is only used by `mvn deploy`, for credentials and signing.
- `src/main` uses `Triangulator3D.create()` in `LoaderOBJ` and `LoaderPLY`, and `Point3D`, `InhomogeneousPoint3D`,
  `Triangle3D` and `TriangulatorException`. Their API is compatible and the default triangulator is still Van Gogh.
  Tests only use `UniformRandomizer` from irurueta-statistics. No Java changes are needed.
- `CHANGELOG.md` has `## [Unreleased]` → `### Changed`. `docs/modules/ROOT/pages/whats-new.adoc` has `== Unreleased`.
  Earlier updates are worded "Updated `irurueta-geometry` to 1.6.1 and `irurueta-statistics` (test scope) to 1.4.1."
- Every build regenerates the tracked `src/main/resources/com/irurueta/geometry/io/build-info.properties`, which must
  not be committed.
- Precedent: `.archive/implementation_plan_21.md` (previous dependency update).

## Implementation steps

### Group 1 — Parallelizable: yes (Task 1 edits only `pom.xml`, Task 2 only release notes)

- [x] Task 1. Update the dependencies in `pom.xml` _(java)_
  - [x] Task 1.1. Set `irurueta-statistics` to `1.4.2`, keeping `test` scope
  - [x] Task 1.2. Set `irurueta-geometry` to `1.7.0-SNAPSHOT`, keeping `compile` scope
  - [x] Task 1.3. Add the snapshots repository between `</dependencies>` and `<properties>`:
    ```xml
    <repositories>
        <!-- Maven Central snapshots, needed while irurueta-geometry is consumed as a SNAPSHOT (#31) -->
        <repository>
            <id>central-portal-snapshots</id>
            <name>Central Portal Snapshots</name>
            <url>https://central.sonatype.com/repository/maven-snapshots/</url>
            <releases>
                <enabled>false</enabled>
            </releases>
            <snapshots>
                <enabled>true</enabled>
            </snapshots>
        </repository>
    </repositories>
    ```
- [x] Task 2. Record the update in the release notes
  - [x] Task 2.1. `CHANGELOG.md`, `[Unreleased]` → `### Changed`: add "Updated `irurueta-geometry` to 1.7.0-SNAPSHOT and
    `irurueta-statistics` (test scope) to 1.4.2."
  - [x] Task 2.2. `docs/modules/ROOT/pages/whats-new.adoc`, `== Unreleased`: add the same sentence as a `* ♻️` bullet

### Group 2 — Parallelizable: yes (single task; depends on Group 1)

- [x] Task 3. Verify the result; no source changes expected
  - [x] Task 3.1. With JDK 21, run `mvn dependency:tree -P '!extras'` and check the versions of criterion 1
  - [x] Task 3.2. Run `mvn clean test -P '!extras'` with `-Dmaven.repo.local` pointing to an empty temporary folder outside
    the repository: the dependencies resolve and the 694 tests pass. Delegate to `iru-gate-runner`
  - [x] Task 3.3. Run Checkstyle, PMD, CPD and SpotBugs with the command in `CLAUDE.md`: 0 findings in each
  - [x] Task 3.4. Run `cd docs && npm run build`: it finishes without errors
  - [x] Task 3.5. Restore `build-info.properties` if the build changed it, and check that only `pom.xml`, `CHANGELOG.md` and
    `whats-new.adoc` (plus the plan) differ from `develop`
