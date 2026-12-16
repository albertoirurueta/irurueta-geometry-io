# Implementation plan — Code best practices

## Task summary

Bring `src/main/java` and `src/test/java` in line with the Java conventions of
`.claude/skills/iru-java-code-one-task/reference/` (`mandatory-rules.md`, `code-style.md`, `class-member-ordering.md`,
`testing.md`, `javadoc.md`), make Checkstyle enforce what it can, and document the rest in `CLAUDE.md`. The per-finding
detail (files, lines, fixes) is in the body of issue #35, which is the reference for every task: `gh issue view 35`.

The change is behaviour-neutral: no public API change and no change in what loaders and writers read or write.

Decided with the user:
- **Scope**: everything in the issue, including test Javadoc, named constants and the Mockito migration.
- **Test suffix**: test classes that use files under `src/test/java` keep `*Test`. The exception goes in `CLAUDE.md`.

Choices made (challenge them during review):
- **Same approach as irurueta-numerical#57**: same Mockito setup, same `checkstyle-test.xml`, same conventions text. The
  lessons of its review are applied from the start: seeded randomisers, named constants in tests, and no `CPD-OFF` added
  just because members moved.
- **Listeners become Mockito mocks.** Checks made inside a callback ("is the loader locked while it loads?") become
  `doAnswer(...)`; counters and flags become `verify(...)`.
- **`PLYTestFileBuilder` stays.** It builds input data; it is not a fake of a production type.
- **Old `switch` in `LoaderPLY#setUp`** becomes arrow-case `switch` expressions in place. The method is not split and
  the nested listener classes are not merged: the issue marks both as separate tickets.
- **New rules are added to `checkstyle.xml` first.** Checkstyle is report-only, so it reports 50 findings until Group 2
  fixes them.
- **Release notes**: one internal line in `CHANGELOG.md` and `whats-new.adoc`, as was done for #34.

Source: GitHub issue #35
Base branch: develop
Evidence: text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "Method, variable, inner classes ordering (from public to private depending on access modifier)" / "The 7 production and 6 test files in section 1 follow the public → private order, and overloads are contiguous." | Checkstyle `DeclarationOrder`, `OverloadMethodsDeclarationOrder`, `InnerTypeLast` on main and test; review of method visibility order in the listed files | Tasks 2–5, Tasks 7–13, Task 16 | text |
| 2 | "Type inference usage" / "Locals listed in section 2 use `final var`, except for the documented exceptions." | compile; review against section 2 of the issue | Tasks 2–5, Tasks 7–13 | text |
| 3 | "Test method naming…" / "All test methods match `^[a-z][a-zA-Z0-9]*_when[A-Z][a-zA-Z0-9]*_[a-z][a-zA-Z0-9]*$`, and combined get/set and constructor tests are split." | `checkstyle-test.xml` `MatchXpath` reports 0; search for `GetSet` in test names | Task 1, Tasks 7–13, Task 16 | text |
| 4 | "The production and test items in section 4 are fixed." | Checkstyle main and test; scripted searches of Task 16.3 | Tasks 2–5, Tasks 7–15, Task 16 | text |
| 5 | "`checkstyle.xml` has the new rules and reports 0; `checkstyle-test.xml` exists and reports 0." | `mvn checkstyle:checkstyle` and `mvn checkstyle:checkstyle@checkstyle-test` | Task 1, Task 16 | text |
| 6 | "`javap -protected` shows no public API change." | sorted `javap -protected` comparison against `develop` | Task 6, Task 16 | text |
| 7 | "`mvn clean install` passes on JDK 21; PMD, CPD and SpotBugs stay at 0; coverage does not drop below 97.9% line / 88.1% branch." | Maven run, report files, JaCoCo report | Task 6, Task 16 | text |
| 8 | "Then update CLAUDE.md to make sure that these conventions are preserved in the future" / "`CLAUDE.md` documents the conventions and the new baselines." | manual: read `CLAUDE.md` | Task 17 | none |

## Current code state

- `java-library`, Maven single module without wrapper, Java 21, JUnit Jupiter 5.13.4, no Mockito. One package:
  `src/main/java/com/irurueta/geometry/io/` (`io/` below, 52 files); tests in `src/test/java/com/irurueta/geometry/io/`
  (34 test classes plus the `PLYTestFileBuilder` helper; 406 test methods, 694 tests run).
- The default JDK may be newer than 21: always `export JAVA_HOME=$(/usr/libexec/java_home -v 21)` first.
- Do not commit `src/main/resources/com/irurueta/geometry/io/build-info.properties` (tracked, rewritten by every build)
  or the untracked `.DS_Store` files.
- Documented baselines (`CLAUDE.md`): Checkstyle, PMD, CPD and SpotBugs 0; coverage 97.9% line / 88.1% branch.
- `pom.xml`: Surefire 3.5.4 without configuration; JaCoCo `prepare-agent` is bound (`jacoco-initialize`);
  `maven-checkstyle-plugin` 3.6.0 uses `checkstyle.xml` on `src/main` only.
- Trial run of the new rules: 50 findings in `src/main` (`OverloadMethodsDeclarationOrder` 26, `MissingJavadocMethod`
  15, `MissingJavadocType` 5, `FinalParameters` 4) and 1419 in `src/test` (`MagicNumber` 704, `MissingJavadocMethod`
  288, test names 251, `JavadocVariable` 117, `MissingJavadocType` 31, others 28).
- Class structure: `AbstractFileLoader` → `Loader` (`LoaderOBJ`, `LoaderPLY`, `LoaderSTL`, `LoaderBinary`) and
  `MaterialLoader` (`MaterialLoaderOBJ`); `MeshWriter` (`MeshWriterBinary`, `MeshWriterJson`);
  `AbstractFileReaderAndWriter` (`FileReaderAndWriter`, `MappedFileReaderAndWriter`).
- Listener behaviour that matters when mocking: `MaterialLoaderListener#onValidateTexture` and
  `LoaderListenerBinary#onTextureDataAvailable` return `boolean`. An unstubbed mock returns `false`, which means
  "invalid texture". `MeshWriterJson` checks `listener instanceof MeshWriterJsonListener`, `LoaderBinary` and
  `LoaderOBJ` do the same with their own listener types, so mock the specific interface.
- Reference files in the sister repository (same parent folder): `../irurueta-numerical/checkstyle-test.xml`,
  `../irurueta-numerical/pom.xml`, `../irurueta-numerical/CLAUDE.md` ("Code conventions").

## Implementation steps

Rules for every task:
- Never change a public or protected signature, a `throws` clause or a computed result. Move members whole, with their
  Javadoc.
- Both readers must keep returning the same text and the same `getPosition()`.
- If a member move makes CPD report a duplicate, extract a package-private or private helper. Use `// CPD-OFF` with a
  rationale only if that is not possible.
- Tasks of a parallel group edit only their own files. `pom.xml`, `checkstyle*.xml` and `CLAUDE.md` belong to the task
  that names them.
- Running tests is delegated to `iru-gate-runner`, for example
  `Agent({description: "Run tests for <Class>", subagent_type: "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"<Class>\"}) and report a compact summary"})`.

### Group 1 — Build tooling (Parallelizable: yes — single task)

- [x] Task 1. Add Mockito and the Checkstyle rules _(java)_
  - [x] Task 1.1. Before editing anything, save the public API of `develop` for the later comparison: compile, run
    `javap -protected` on every class in `target/classes`, sort the lines of each class, and store the result outside
    the repository. Measure line and branch coverage now and record both in the task note.
  - [x] Task 1.2. `pom.xml`: add the test-scoped `org.mockito:mockito-core` and `org.mockito:mockito-junit-jupiter` with
    a `mockito.version` property of 5.25.0 (the version used by irurueta-numerical).
  - [x] Task 1.3. `pom.xml`: load Mockito as a Java agent and keep JaCoCo working:
    - an empty `<argLine></argLine>` property, with a comment;
    - `maven-dependency-plugin` 3.8.1 with the `properties` goal in phase `initialize`;
    - Surefire `<argLine>@{argLine} -javaagent:${org.mockito:mockito-core:jar} -Xshare:off</argLine>`.

    Verify with one test class: no dynamic-agent warning, and `target/jacoco.exec` is written.
  - [x] Task 1.4. `checkstyle.xml`: add `FinalParameters`, `OverloadMethodsDeclarationOrder`, `MissingJavadocType` and
    `MissingJavadocMethod` (both with `scope=private`, the latter with `allowMissingPropertyJavadoc=false`).
  - [x] Task 1.5. Copy `../irurueta-numerical/checkstyle-test.xml` to the repository root. In its comments and
    `MagicNumber` suppression, drop what only applies to numerical (`setElementAt*`, `getElementAt*`, polynomial
    examples). Keep array initialisers exempt: they hold mesh data.
  - [x] Task 1.6. `pom.xml`: add the report-only `checkstyle-test` execution to `maven-checkstyle-plugin` with output
    `target/checkstyle-test-result.xml`, as in irurueta-numerical. Run it with
    `mvn checkstyle:checkstyle@checkstyle-test` and record the starting counts in the task note.
  - Note: API baseline saved outside the repository (303 sorted javap files).
    Coverage before changes: 97.89% line / 88.16% branch (88.21% with the Mockito agent run). After: 694 tests pass,
    no dynamic-agent warning, target/jacoco.exec written. Starting counts: Checkstyle main 50, Checkstyle test 1419.
    Files: pom.xml, checkstyle.xml, checkstyle-test.xml.

### Group 2 — Production code (Parallelizable: yes — each task edits its own files; depends on Group 1)

Each task leaves 0 Checkstyle findings in its files, new rules included. Existing tests must pass **unchanged**: they
are the proof that behaviour did not change. Where a file has both moves and edits, do the moves first.

- [x] Task 2. Base classes and OBJ/STL loaders _(java)_
  - [x] Task 2.1. `Loader`: public `getListener`, `setListener`, `isReady`, `getMeshFormat`, `isValidFile`, `load` first;
    then protected `loadReleasingLockOnFailure` and `readReleasingLockOnFailure`; then the package-private helpers.
  - [x] Task 2.2. `MaterialLoader`: the four public methods go before protected `loadReleasingLockOnFailure`.
  - [x] Task 2.3. `LoaderOBJ` (nested `LoaderIteratorOBJ`): `fetchVertex`, `fetchTexture`, `fetchNormal` go to the
    public band. Line 1266 to `var`, pattern variable at 2284 `final`, redundant `this.` at 758 and 776, and declare the
    locals of `buildTriangulatedIndices` at first use as `final var`.
  - [x] Task 2.4. `LoaderSTL`: class Javadoc; `LoaderIteratorSTL#getSolidName` and `#getNumberOfVertices` to the public
    band; the `else if` chain at 623 to a `switch` on `word.toLowerCase(Locale.ROOT)` (check that the `ASCII_*`
    constants are lower case; the final `else` becomes `default`).
- [x] Task 3. Materials _(java)_
  - [x] Task 3.1. `MaterialLoaderOBJ`: the five public methods go before private `parseLine`; redundant `this.` at 346
    and 382.
  - [x] Task 3.2. `MaterialLoaderOBJ#parseLine`: the 12-branch `else if` chain to a `switch` on
    `command.toLowerCase(Locale.ROOT)`, with lower-case labels and combined cases:
    ```java
    switch (command.toLowerCase(Locale.ROOT)) {
        case "newmtl" -> { ... }
        case "ns", "ni" -> { ... }
        case "map_bump", "bump" -> { ... }
        default -> { /* unknown commands are ignored */ }
    }
    ```
    Keep what happens today for an unknown command.
  - [x] Task 3.3. `getMaterialByName` and `getMaterialByTextureMapName` to "find first" streams that return `null` when
    nothing matches. Extract the repeated texture-name check into a private method.
  - [x] Task 3.4. `MaterialOBJ`: constructor Javadoc.
- [x] Task 4. Writers, readers and model classes _(java)_
  - [x] Task 4.1. `MeshWriter`: package-private `getInternalListeners` goes after the public and protected methods. In
    nested `Listeners`, keep the `onLoadStart` and `onLoadEnd` overloads together.
  - [x] Task 4.2. `MeshWriterBinary:296` and `MeshWriterJson:510,538` to `var`; `MeshWriterJson:508` pattern variable
    `final`; `MeshWriterJson` class Javadoc.
  - [x] Task 4.3. `Util`: group the overloads by method name (`toBigEndian`, `toLittleEndian`, `toEndianType`,
    `fromBigEndian`, `fromLittleEndian`, `fromEndianType`); `final` parameters at 92, 119, 132.
  - [x] Task 4.4. `FileReaderAndWriter`, `MappedFileReaderAndWriter`, `DataChunk`: remove redundant `this.`.
  - [x] Task 4.5. `DataTypePLY`: `final` constructor parameter, redundant `this.`, static initialiser after the instance
    field.
  - [x] Task 4.6. `Chunk3DS`: Javadoc for the class, the constructor and the 13 methods from line 918. Check the code of
    `load` before describing it. `LoaderListenerBinary`, `LoaderListenerOBJ`: interface Javadoc.
  - [x] Task 4.7. `HeaderPLY:120`: the `switch` statement to arrow cases. `LoaderBinary:221`: pattern variable `final`.
- [x] Task 5. `LoaderPLY` _(java)_
  - [x] Task 5.1. The 12 old-style `switch` statements in `setUp` (2109–2863) and the one at 3209 to arrow cases. The
    ones that only choose a listener become expressions:
    ```java
    property.setReadValueFromBufferListener(switch (property.getValueType()) {
        case PLY_INT8 -> new Xint8ReadValueFromBufferListener();
        ...
        default -> throw new LoaderException();
    });
    ```
    Keep every type-to-listener pair and the exception of each `default`. The outer `switch` on the property name keeps
    its side effects (`verticesAvailable = true`, …).
  - [x] Task 5.2. Lines 848, 1602, 1604 to `var`; 1716 only if it reads better; redundant `this.` at 722 and 756. Leave
    the `else if` chain at 891 (it has an `endsWith` branch).
- [x] Task 6. Check that production code is unchanged in behaviour _(untagged; runs after Tasks 2–5)_
  - [x] Task 6.1. Compare the sorted `javap -protected` output with the copy saved in Task 1.1: no differences.
  - [x] Task 6.2. Full test suite passes with no change in `src/test`; Checkstyle main, PMD, CPD and SpotBugs at 0.

### Group 3 — Existing tests (Parallelizable: yes — each task edits its own test files; depends on Group 2)

Checklist for every test class:
- **Names** follow `method_whenCondition_expectedResult` (`constructor_…` for constructors).
- **Split** combined tests: one behaviour per test. `testGetSetX` becomes `getX_whenDefault_…`, `setX_whenValidValue_…`
  and, where the branch exists, `setX_whenLocked_throwsLockedException` and `setX_whenInvalid_throws…`.
  `testConstructors` becomes one test per constructor and condition. **No assertion is lost.**
- **Parameterise** near-identical cases (`@ParameterizedTest`) instead of copying tests.
- **Order**: constants, fields, lifecycle, tests, private helpers, nested types.
- **Mockito** replaces hand-written listeners; the test class stops implementing listener interfaces:
  ```java
  final var listener = mock(LoaderListener.class);
  doAnswer(invocation -> {
      assertLocked(invocation.getArgument(0));
      return null;
  }).when(listener).onLoadStart(any());
  ...
  verify(listener).onLoadStart(loader);
  ```
  An assertion that fails inside a callback may be wrapped or swallowed by the loader. Check that each one can really
  make the test fail; if not, capture the result and assert on it after loading.
- **`catch (Throwable)`** in `checkLocked` / `testLocked` becomes `assertThrows(LockedException.class, ...)`.
- `final var`, `final` parameters, `getFirst()`, named constants, Javadoc on every class, method, field and constant.
- **Randomisers** are created once per test from the class constant `SEED`:
  `new UniformRandomizer(new Random(SEED))`.
- Finish with 0 `checkstyle-test` findings in the files of the task.

Tasks:

- [x] Task 7. Readers and utilities _(java)_: `FileReaderAndWriterTest` (34 names), `MappedFileReaderAndWriterTest` (31),
  `UtilTest` (6), `BuildInfoTest` (2). `byte` and `short` locals keep their explicit type. The two reader tests mirror
  each other: use the same names in both.
- [x] Task 8. Model classes and exceptions _(java)_ (rewritten): `MaterialTest` (22), `MaterialOBJTest` (23), `Material3DSTest` (2),
  `TextureTest` (5), `VertexOBJTest` (5), `DataChunkTest` (14), `BoundingBoxTest` (4), `IlluminationTest` (2),
  `Chunk3DSTest` (7), and the seven `*ExceptionTest` classes. In `Chunk3DSTest#testConstants` (229 lines, most of its 217
  magic numbers), use a parameterised test or one named table of expected values.
- [x] Task 9. PLY _(java)_: `LoaderPLYTest` (9), `LoaderIteratorPLYTest` (12), `HeaderPLYTest` (2), `ElementPLYTest` (2),
  `PropertyPLYTest` (7), `DataTypePLYTest` (2, plus the newline at the end of the file), and `PLYTestFileBuilder` (6
  magic numbers, no other change). Implemented, tests rewritten.
- [x] Task 10. OBJ and materials _(java)_: `LoaderOBJTest` (15; also 8 `get(0)`), `MaterialLoaderOBJTest` (8; also
  missing `@param`), `LoaderTest` and `MaterialLoaderTest` (names already comply: rest of the checklist only). Done: LoaderOBJTest, MaterialLoaderOBJTest, LoaderTest, MaterialLoaderTest rewritten.
- [x] Task 11. STL _(java)_: `LoaderSTLTest` (7) — rewritten with Mockito, tests split.
- [x] Task 12. Binary loader _(java)_: `LoaderBinaryTest` (8; 21 tests after helpers; `else if` chain at 1331 to a
  `switch`). Replace `TMP_FOLDER` and its `@BeforeAll`/`@AfterAll` folder handling with `@TempDir`.
- [x] Task 13. Writers _(java)_: `MeshWriterBinaryTest` (6), `MeshWriterJsonTest` (9). Replace the nested
  `ConfigurableListener` classes, the anonymous listeners and `OutputStream`s with mocks, and `TMP_FOLDER` with
  `@TempDir`.

### Group 4 — Missing test classes (Parallelizable: yes — new files only; depends on Group 3)

New classes follow the Group 3 checklist.

- [x] Task 14. Enums _(java)_: `EndianTypeTest`, `MeshFormatTest`, `PLYStorageModeTest`, `PropertyTypePLYTest`, covering
  `values()` and `valueOf(...)`, including an unknown name. Done: 3 tests each, 0 checkstyle-test findings.
- [x] Task 15. Abstract classes _(java)_: `AbstractFileReaderAndWriterTest` and `MeshWriterTest`, through
  `mock(X.class, withSettings().useConstructor(...).defaultAnswer(CALLS_REAL_METHODS))`. Cover their concrete methods and
  each documented `@throws`.

### Group 5 — Final checks and documentation (Parallelizable: no — Task 17 records the numbers measured by Task 16)

- [x] Task 16. Full checks _(java)_
  - [x] Task 16.1. `mvn clean install -P '!extras'` passes on JDK 21. Coverage is at least 97.9% line / 88.1% branch and
    not below the values recorded in Task 1.1.
  - [x] Task 16.2. Checkstyle main, Checkstyle test, PMD, CPD and SpotBugs all report 0.
  - [x] Task 16.3. Scripted searches: no `GetSet` in test names; no test class or nested class implementing a production
    listener; no `catch (final Throwable` in tests; no `new UniformRandomizer()` without a seed; every public class and
    enum in `src/main` has a `*Test`; nothing is written under `src/test/java` by a test run (`git status`).
  - [x] Task 16.4. Repeat the `javap -protected` comparison. Review that no assertion was lost, comparing each rewritten
    test class with its version in `develop`.
- [x] Task 17. Documentation _(untagged)_
  - [x] Task 17.1. `CLAUDE.md`: add a "Code conventions" section (modelled on irurueta-numerical) that points to the skill
    reference files and covers member order (method visibility order is **not** checked by any tool), `final var` and
    its exceptions, `final` parameters, `switch` expressions, test names and one behaviour per test, Javadoc in tests,
    named constants, Mockito, seeded randomisers, `@TempDir`, one `*Test` per public class, and the `*Test` / `*IT`
    exception for fixtures under `src/test/java`.
  - [x] Task 17.2. `CLAUDE.md`: add the `checkstyle-test` command and the Mockito agent note; update the baselines, test
    count and coverage with the values of Task 16.
  - [x] Task 17.3. `CHANGELOG.md` and `docs/modules/ROOT/pages/whats-new.adoc`: one line under "Unreleased" saying that
    internal code and test conventions were unified, with no public API change. Build the docs with
    `cd docs && npm run build`.
