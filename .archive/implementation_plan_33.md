# Implementation plan — Document reuse of irurueta dependencies in `CLAUDE.md`

## Task summary

Add a section to `CLAUDE.md` telling Claude Code to check the source code of the `com.irurueta` dependencies before
implementing an algorithm, geometric type or utility, and to reuse an existing irurueta implementation instead of
reimplementing it. The section explains where those sources are (`-sources.jar` on Maven Central / the Central Portal
snapshots repository, already cached in `~/.m2`) and how to obtain and read them, lists every irurueta dependency
(direct and transitive) with its scope and main packages, and states the scope rules. The issue body is the reference
for the facts: `gh issue view 33`.

Choices made on the user's behalf (challenge them in review):

- **New `## irurueta dependencies` section between `## Relaxed rules` and `## Code conventions`**: the first placement
  the issue suggests; reuse is decided before writing code, so it precedes the style rules.
- **Wording follows the precedent in `../irurueta-geometry/CLAUDE.md`** ("Reuse the irurueta dependencies before
  writing new algorithms", "Report missing or limited dependency features"), adapted to this repository: a local
  implementation must be justified in its Javadoc, and a feature missing in a dependency is reported to the user so
  an issue can be filed in that library.
- **Versions stay out of the table** (the table points to `pom.xml` and `mvn dependency:tree`), so it does not go stale
  at every bump; only artifact, how it arrives, scope, packages and current use are listed.
- **`BoundingBox` vs `Box3D` is cited as an example of a justified divergence, not refactored** (out of scope per the
  issue).
- **Documentation-only change**: no source, test, `pom.xml`, Antora or CHANGELOG change (the issue puts them out of
  scope; `CLAUDE.md` is contributor tooling).

Source: GitHub issue #33
Base branch: develop
Evidence: cli,text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "`CLAUDE.md` has a section about irurueta dependencies instructing to consult their source code and reuse existing implementations instead of reimplementing them." | manual: read the new section | Task 1.1, Task 1.2 | none |
| 2 | "The section says the sources are published on Maven Central (snapshots on the Central Portal snapshots repository) as `-sources.jar` artifacts and how to obtain and read them (`mvn dependency:sources -P '!extras'`, `unzip -l`/`unzip -p`)." | manual: read the section; run the documented commands | Task 1.3, Task 2.1 | text |
| 3 | "The section lists all irurueta dependencies, direct and transitive: `irurueta-geometry` (direct, compile), `irurueta-numerical`, `irurueta-algebra`, `irurueta-sorting` (transitive via geometry, compile) and `irurueta-statistics` (direct, test), with their scope and main packages." | manual: read the table | Task 1.4 | none |
| 4 | "The section states the scope rules: test-scope code only in `src/test`; direct use of a transitive library from `src/main` requires declaring it in `pom.xml` after asking the user; no silent new dependencies." | manual: read the section | Task 1.2 | none |
| 5 | "The list matches `mvn dependency:tree -Dincludes=com.irurueta -P '!extras'` at the time of implementation." | `mvn dependency:tree` compared with the table | Task 2.2 | text |
| 6 | "Only `CLAUDE.md` changes; quality baselines and test counts in `CLAUDE.md` are unchanged." | `git diff --stat develop` shows only `CLAUDE.md` (plus this plan/archive); diff of the baselines section is empty | Task 2.3 | text |

## Current code state

- `CLAUDE.md` (85 lines) sections: intro, `## Build and analysis`, `## Quality baselines (src/main)`,
  `## Relaxed rules`, `## Code conventions`, `## Text encoding`, `## Conventions`. None mentions the irurueta
  dependencies; `## Code conventions` cites `UniformRandomizer` for seeded tests and
  `.claude/skills/iru-java-code-one-task/reference/` for full rules. Style: terse bullets, bold lead-ins, lines
  ≤ 120 characters, `bash` code blocks for commands.
- `pom.xml` `<dependencies>` (line 39 on): `irurueta-statistics` 1.4.2 `test`, `irurueta-geometry` 1.7.0-SNAPSHOT
  `compile`; a `central-portal-snapshots` `<repository>` (line 79) exists for the geometry SNAPSHOT (#31).
- `mvn dependency:tree -Dverbose -Dincludes=com.irurueta -P '!extras'`:
  - `irurueta-geometry:1.7.0-SNAPSHOT:compile` → `irurueta-sorting:1.4.2`, `irurueta-algebra:1.7.0`,
    `irurueta-numerical:1.8.0-SNAPSHOT` (all compile), each also wanting `irurueta-statistics` at compile scope;
  - `irurueta-statistics:1.4.2:test (scope not updated to compile)`: the direct test scope wins.
- Packages: geometry `com.irurueta.geometry` (+ `.estimators`, `.refiners`); numerical `com.irurueta.numerical`
  (+ `fitting`, `integration`, `interpolation`, `optimization`, `polynomials`, `robust`, `roots`,
  `signal.processing`); algebra `com.irurueta.algebra` plus `MultivariateNormalDist`/`MultivariateGaussianRandomizer`
  in `com.irurueta.statistics`; sorting `com.irurueta.sorting`; statistics `com.irurueta.statistics`.
- Current use: `src/main` imports `Point3D`, `InhomogeneousPoint3D`, `Triangle3D`, `Triangulator3D`,
  `TriangulatorException` (polygon triangulation in `LoaderOBJ`); `src/test` imports `UniformRandomizer` and
  `Point3D`. No direct use of numerical, algebra or sorting.
- Overlap example: package-private `com.irurueta.geometry.io.BoundingBox` (`float` min/max accumulator used by
  `MeshWriterJson`) vs `com.irurueta.geometry.Box3D`.
- Sources: `~/.m2/repository/com/irurueta/<artifactId>/<version>/<artifactId>-<version>-sources.jar` present for all
  five (SNAPSHOTs also as timestamped `-<yyyyMMdd.HHmmss>-<n>-sources.jar`).
- Precedent: `../irurueta-geometry/CLAUDE.md` reuse bullets; `.archive/implementation_plan_35.md` (last `CLAUDE.md`
  extension, same terse style).

## Implementation steps

### Group 1 — `Parallelizable: yes` (single task)

- [x] Task 1. Add the `## irurueta dependencies` section to `CLAUDE.md`, between `## Relaxed rules` and
  `## Code conventions`
  - [x] Task 1.1. Open with one or two sentences: this library belongs to the `com.irurueta` family and depends on other
    irurueta libraries; before implementing an algorithm, geometric type or utility, read their sources for an
    existing implementation.
  - [x] Task 1.2. Add the rules as bullets:
    - **Reuse before writing**: when an irurueta class covers the need (points, triangles, boxes, transformations,
      triangulation in geometry; matrices and decompositions in algebra; polynomials, roots, optimisation,
      interpolation in numerical; sorting; randomisers and distributions in statistics), call it or extend it instead
      of reimplementing it.
    - **A local implementation needs a reason**: write one only when the dependency lacks the feature, its behaviour
      does not fit, or it is measurably slower in a hot path (e.g. the loaders stream primitive `float` data); state
      the reason in its Javadoc. Example: `BoundingBox` (`float`) vs `Box3D`.
    - **Report missing features**: when something had to be written here or worked around, tell the user which change
      belongs in which irurueta library, so an issue can be filed there.
    - **Scopes**: `irurueta-statistics` is test scope: use it only in `src/test`, never import `com.irurueta.statistics`
      from `src/main`. `src/main` may use `irurueta-geometry` directly; using numerical, algebra or sorting directly
      from `src/main` requires declaring them in `pom.xml`, which is a decision to raise with the user. Never add or
      rescope a dependency silently (consistent with "No new runtime dependency" in
      `.claude/skills/iru-java-code-one-task/reference/code-style.md`).
    - **Public API**: do not expose dependency types in new public API without a deliberate decision (consistent with
      the `javap -protected` rule in `## Conventions`).
  - [x] Task 1.3. Explain where the sources are, with a `bash` block:
    - Published with each binary as `-sources.jar` on Maven Central; SNAPSHOT versions (`irurueta-geometry`,
      `irurueta-numerical`) come from the Central Portal snapshots repository declared in `pom.xml`, as timestamped
      builds that can change.
    - Cached under `~/.m2/repository/com/irurueta/<artifactId>/<version>/`; download them for the exact versions in
      `pom.xml`, transitive ones included, with `mvn dependency:sources -P '!extras'` (with `JAVA_HOME` set to JDK 21 as
      in `## Build and analysis`).
    - Read without extracting: `unzip -l <jar>` to list, `unzip -p <jar> com/irurueta/geometry/Box3D.java` to print a
      class; or extract into the scratchpad. A sibling checkout (e.g. `../irurueta-geometry`) may be read, but the
      `pom.xml` version is authoritative.
  - [x] Task 1.4. Add the dependency table (no versions; point to `pom.xml` / `mvn dependency:tree -Dincludes=com.irurueta
    -P '!extras'`): columns Artifact | Arrives | Scope | Packages | Used today, with rows for `irurueta-geometry` (direct,
    compile), `irurueta-numerical`, `irurueta-algebra`, `irurueta-sorting` (via geometry, compile) and
    `irurueta-statistics` (direct, test — overrides the compile scope it would get through geometry). Add a one-line
    reminder to update the table when an irurueta dependency is added, removed or rescoped.
  - [x] Task 1.5. Keep lines ≤ 120 characters and the existing bullet style; leave every other section, the
    baselines and the test counts untouched.

### Group 2 — `Parallelizable: yes` (single task)

- [x] Task 2. Verify the documented facts
  - [x] Task 2.1. Run `mvn -q dependency:sources -P '!extras'` (JDK 21) and check the five `-sources.jar` files exist;
    run one `unzip -l`/`unzip -p` command from the section to confirm it works.
  - [x] Task 2.2. Run `mvn dependency:tree -Dverbose -Dincludes=com.irurueta -P '!extras'` and check the table matches
    (artifacts, how they arrive, scopes).
  - [x] Task 2.3. Check `git diff --stat develop` lists only `CLAUDE.md` (and this plan / its archive), that no line
    added to `CLAUDE.md` exceeds 120 characters (`awk 'length > 120' CLAUDE.md` shows only pre-existing lines), and
    that `build-info.properties` is not staged if a build regenerated it.
