# Implementation plan — Fail release builds that depend on SNAPSHOT versions

## Task summary

Nothing stops a release that depends on SNAPSHOT versions, which can change or be removed. Add `maven-enforcer-plugin`
to `pom.xml` so that the build fails when the project version is a release and any dependency is a SNAPSHOT.
Development (`-SNAPSHOT`) builds keep working with SNAPSHOT dependencies.

Choices made on the user's behalf (challenge them in review):

- **Same configuration as albertoirurueta/irurueta-numerical#74**, as the issue proposes: plugin 3.7.0, rule
  `requireReleaseDeps` with `onlyWhenRelease`, bound to the default phase of the goal (`validate`).
- **The plugin goes first in `<build><plugins>`**, so a forbidden release fails before `build-info.properties` is
  regenerated.
- **Transitive dependencies are checked too** (default of the rule), so `irurueta-numerical` 1.8.0-SNAPSHOT, which
  arrives through `irurueta-geometry`, is also reported.
- **No workflow change**: `master.yml` runs `mvn install` and `mvn deploy`, which both go through `validate`.
- **No Antora change**: this is contributor tooling and users of the library do not see it. The issue only asks for
  `CHANGELOG.md` and `CLAUDE.md`.
- **The SNAPSHOT dependency is not replaced here**: the issue leaves that for the release of 1.8.0.

Source: GitHub issue #83
Base branch: develop
Evidence: cli; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "With the current `-SNAPSHOT` project version, the build passes, even with a SNAPSHOT dependency." | `mvn clean install -P '!extras'` ends with `BUILD SUCCESS` | Task 1, Task 3.1 | cli |
| 2 | "With the project version set to `1.8.0` and a SNAPSHOT dependency, the build fails and names that dependency." | `mvn validate` in a temporary copy with version `1.8.0` fails and names `irurueta-geometry:jar:1.7.0-SNAPSHOT` | Task 1, Task 3.2 | cli |
| 3 | "With the project version set to `1.8.0` and only released dependencies, the build passes." | `mvn validate` in a temporary copy with version `1.8.0` and `irurueta-geometry` 1.6.2 ends with `BUILD SUCCESS` | Task 1, Task 3.3 | cli |
| 4 | "`CHANGELOG.md` and `CLAUDE.md` mention the rule." | manual: `grep -n enforcer CHANGELOG.md CLAUDE.md` finds both | Task 2, Task 3.4 | none |

## Current code state

- `pom.xml`: project version `1.8.0-SNAPSHOT`; no enforcer plugin. The default `<build><plugins>` starts with the
  `<!-- unit tests plugins -->` comment and `maven-surefire-plugin`. `groovy-maven-plugin` runs in `validate` and
  rewrites the tracked file `src/main/resources/com/irurueta/geometry/io/build-info.properties`.
- SNAPSHOT dependencies resolved today (`mvn dependency:tree -Dincludes=com.irurueta`): `irurueta-geometry`
  1.7.0-SNAPSHOT (direct) and `irurueta-numerical` 1.8.0-SNAPSHOT (through geometry).
- The latest released `irurueta-geometry` is 1.6.2. The sources may not compile with it, because they use types added in
  1.7.0, so criterion 3 is checked at `validate`, the phase where the rule runs. A complete release build is only
  possible once geometry 1.7.0 is published.
- `.github/workflows/master.yml` (release) runs `mvn clean ... install` and `mvn deploy`.
- `CHANGELOG.md` `[Unreleased]` has `### Changed` (its dependency bullet is "Updated `irurueta-geometry` to
  1.7.0-SNAPSHOT ..."). `CLAUDE.md` `## Build and analysis` describes how the build behaves.

## Implementation steps

### Group 1 — `Parallelizable: yes`

- [x] Task 1. Add `maven-enforcer-plugin` to `pom.xml` _(java)_ — implemented in pom.xml; no tests (build configuration), so no coverage or code-quality figures apply; `mvn clean test` passes (9442 tests, 0 failures, 2 skipped).
  - [x] Task 1.1. Insert this as the first entry of the default `<build><plugins>`, before `<!-- unit tests plugins -->`
    (no unit tests: it is build configuration, verified in Task 3):
    ```xml
    <!-- fails the build of a release version that depends on SNAPSHOT versions -->
    <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-enforcer-plugin</artifactId>
        <version>3.7.0</version>
        <executions>
            <execution>
                <id>enforce-release-dependencies</id>
                <goals>
                    <goal>enforce</goal>
                </goals>
                <configuration>
                    <rules>
                        <requireReleaseDeps>
                            <onlyWhenRelease>true</onlyWhenRelease>
                            <message>A release version must not depend on SNAPSHOT versions.</message>
                        </requireReleaseDeps>
                    </rules>
                </configuration>
            </execution>
        </executions>
    </plugin>
    ```
- [x] Task 2. Document the rule — CHANGELOG.md and CLAUDE.md updated; documentation only, no tests.
  - [x] Task 2.1. `CHANGELOG.md`, `[Unreleased]` → `### Changed`, right after the `irurueta-geometry` 1.7.0-SNAPSHOT
    bullet: "The build of a release version now fails if it depends on SNAPSHOT versions (`maven-enforcer-plugin`)
    (#83)."
  - [x] Task 2.2. `CLAUDE.md`, `## Build and analysis`, after the `build-info.properties` paragraph: say that
    `maven-enforcer-plugin` (`requireReleaseDeps`, `onlyWhenRelease`) fails the build when the project version is a
    release and any dependency, transitive ones included, is a SNAPSHOT; `-SNAPSHOT` builds are not affected; so
    SNAPSHOT dependencies must be replaced by their final versions before a release

### Group 2 — `Parallelizable: no — verifies the result of Group 1`

- [x] Task 3. Verify the rule (JDK 21) — verified: full build passes (9442 tests, 0 failures, 2 skipped, rule passed); version 1.8.0 with SNAPSHOT dependencies fails naming them; with irurueta-geometry 1.6.2 `validate` passes. No source files or tests changed, so no coverage or code-quality figures apply.
  - [x] Task 3.1. In the repository, run `mvn clean install -P '!extras'` through the `iru-gate-runner` agent; expect
    `BUILD SUCCESS`, the `enforce-release-dependencies` execution in the log and the 9442 tests of the baseline passing
  - [x] Task 3.2. Copy `pom.xml` to a new temporary folder outside the repository, set the project version to `1.8.0`
    there and run `mvn validate -P '!extras'` from that folder; expect `BUILD FAILURE` with the message of the rule and
    `com.irurueta:irurueta-geometry:jar:1.7.0-SNAPSHOT` named. Never change the version in the repository
  - [x] Task 3.3. In the same copy, also set `irurueta-geometry` to `1.6.2` and run the same command; expect
    `BUILD SUCCESS`
  - [x] Task 3.4. Restore `build-info.properties` (`git checkout -- <file>`) and check with `git status` that only
    `pom.xml`, `CHANGELOG.md`, `CLAUDE.md` and the plan files change
