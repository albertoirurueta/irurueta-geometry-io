# CLAUDE.md

Java 21 library (Maven, single module) to load and write 3D meshes (OBJ, PLY, STL, binary, JSON). Package:
`com.irurueta.geometry.io`.

## Build and analysis

The default JDK on some machines is newer than 21; always use JDK 21:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
mvn clean install -P '!extras'
mvn clean compile checkstyle:checkstyle pmd:pmd pmd:cpd spotbugs:spotbugs -P '!extras'
```

Reports: `target/checkstyle-result.xml`, `target/pmd.xml`, `target/cpd.xml`, `target/spotbugsXml.xml`. The tools are
report-only (no goal is bound to the build) and command-line runs use the project's own configuration
(`checkstyle.xml`, PMD with `minimumTokens` 100, `spotbugs-exclude.xml`).

Every build regenerates the tracked file `src/main/resources/com/irurueta/geometry/io/build-info.properties`: do not
commit it.

## Quality baselines (`src/main`)

| Tool | Findings |
|---|---|
| Checkstyle | 0 |
| PMD | 0 |
| CPD | 0 |
| SpotBugs | 0 |

Keep them at 0. Tests: 694, line coverage 97.9%, branch coverage 88.1%.

## Relaxed rules

- Checkstyle `HiddenField` ignores constructor parameters and setters (`ignoreConstructorParameter`, `ignoreSetter`,
  `setterCanReturnItsClass`). Other parameters that hide a field are named `newX`.
- Checkstyle `ThrowsCount` allows up to 4 exceptions.
- SpotBugs does not check `CT_CONSTRUCTOR_THROW`, `EI_EXPOSE_REP` and `EI_EXPOSE_REP2` (listeners, readers and data
  arrays are exposed or kept by reference on purpose). New classes are not checked for these types either. Each exclusion has a rationale in
  `spotbugs-exclude.xml`.
- Duplication that must stay is wrapped in `// CPD-OFF` / `// CPD-ON` with a one-line rationale.

## Text encoding

Both readers (`FileReaderAndWriter`, `MappedFileReaderAndWriter`) decode text as UTF-8; malformed bytes become
`U+FFFD`. Stop characters passed to `readUntilAnyOfTheseCharactersIsFound` must be ASCII. Both readers must return the
same text and the same `getPosition()` (loaders seek back to stored positions). Lines end in LF, CRLF or a lone CR.
Other encodings are not supported.

## Conventions

- No public API change without a deliberate decision; compare `javap -protected` against `develop`.
- Parameters are `final` except on bodiless methods; Javadoc on every member.
- Documentation lives in `docs/` (Antora): `cd docs && npm run build`.
