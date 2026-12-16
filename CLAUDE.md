# CLAUDE.md

Java 21 library (Maven, single module) to load and write 3D meshes (OBJ, PLY, STL, binary, JSON). Package:
`com.irurueta.geometry.io`.

## Build and analysis

The default JDK on some machines is newer than 21; always use JDK 21:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
mvn clean install -P '!extras'
mvn clean compile checkstyle:checkstyle pmd:pmd pmd:cpd spotbugs:spotbugs -P '!extras'
mvn checkstyle:checkstyle@checkstyle-test
```

Reports: `target/checkstyle-result.xml`, `target/checkstyle-test-result.xml` (tests, rules in `checkstyle-test.xml`),
`target/pmd.xml`, `target/cpd.xml`, `target/spotbugsXml.xml`. Surefire loads Mockito as a Java agent through the
`maven-dependency-plugin` `properties` goal and the `argLine` property (JaCoCo keeps working through `@{argLine}`). The tools are
report-only (no goal is bound to the build) and command-line runs use the project's own configuration
(`checkstyle.xml`, PMD with `minimumTokens` 100, `spotbugs-exclude.xml`).

Every build regenerates the tracked file `src/main/resources/com/irurueta/geometry/io/build-info.properties`: do not
commit it.

## Quality baselines (`src/main`)

| Tool | Findings |
|---|---|
| Checkstyle (main) | 0 |
| Checkstyle (test) | 0 |
| PMD | 0 |
| CPD | 0 |
| SpotBugs | 0 |

Keep them at 0. Tests: 1526, line coverage 98.0%, branch coverage 88.9%.

## Relaxed rules

- Checkstyle `HiddenField` ignores constructor parameters and setters (`ignoreConstructorParameter`, `ignoreSetter`,
  `setterCanReturnItsClass`). Other parameters that hide a field are named `newX`.
- Checkstyle `ThrowsCount` allows up to 4 exceptions.
- SpotBugs does not check `CT_CONSTRUCTOR_THROW`, `EI_EXPOSE_REP` and `EI_EXPOSE_REP2` (listeners, readers and data
  arrays are exposed or kept by reference on purpose). New classes are not checked for these types either. Each exclusion has a rationale in
  `spotbugs-exclude.xml`.
- Duplication that must stay is wrapped in `// CPD-OFF` / `// CPD-ON` with a one-line rationale.

## Code conventions

Full rules live in `.claude/skills/iru-java-code-one-task/reference/` (`mandatory-rules.md`, `code-style.md`,
`class-member-ordering.md`, `testing.md`, `javadoc.md`). Summary:

- **Member order**: public, then protected, package-private and private; constants and fields first, then constructors,
  then methods, nested types last; overloads contiguous. Checkstyle enforces `DeclarationOrder`,
  `OverloadMethodsDeclarationOrder` and `InnerTypeLast`, but **not** the visibility order of methods, so keep it by hand.
- **Type inference**: initialised locals are `final var` (non-reassigned `var` is `final`). Exceptions: no initialiser, a
  `null` initialiser, a lambda/method-reference target, a numeric width that matters (`byte`, `short`), and locals that
  are reassigned (plain `var`).
- **Parameters** are `final` (not on interface/abstract methods); old `switch` statements become arrow-case `switch`
  statements or expressions; no `System.out`/`System.err`.
- **Tests**: names are `method_whenCondition_expectedResult` (`constructor_...` for constructors), one behaviour per
  test (no `testGetSetX`); every test class, method, field and constant has Javadoc. Sizes, counts, seeds and other
  expected values are named `private static final` constants; mesh data in array initialisers stays literal.
- **Randomised tests are deterministic**: every `UniformRandomizer`/`Random` in tests is seeded from the class constant
  `SEED` (`new UniformRandomizer(new Random(SEED))`), created once per test method.
- **Mockito** for listeners and callbacks (mock the specific listener interface; `onValidateTexture` and
  `onTextureDataAvailable` return `boolean`, so stub them). Checks made inside a callback use `doAnswer`; counts use
  `verify`. Abstract classes are tested through
  `mock(X.class, withSettings().useConstructor(...).defaultAnswer(CALLS_REAL_METHODS))`.
- **Temporary files** use JUnit `@TempDir`; a test run must not write anything under `src/test/java`.
- **One `*Test` per public type** (interfaces excepted). Exception: test classes that use fixture files under
  `src/test/java` keep the `*Test` suffix instead of `*IT`.

## Text encoding

Both readers (`FileReaderAndWriter`, `MappedFileReaderAndWriter`) decode text as UTF-8; malformed bytes become
`U+FFFD`. Stop characters passed to `readUntilAnyOfTheseCharactersIsFound` must be ASCII. Both readers must return the
same text and the same `getPosition()` (loaders seek back to stored positions). Lines end in LF, CRLF or a lone CR.
Other encodings are not supported.

## Conventions

- No public API change without a deliberate decision; compare `javap -protected` against `develop`.
- Parameters are `final` except on bodiless methods; Javadoc on every member.
- Documentation lives in `docs/` (Antora): `cd docs && npm run build`.
