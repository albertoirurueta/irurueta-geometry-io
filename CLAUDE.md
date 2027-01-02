# CLAUDE.md

Java 21 library (Maven, single module) to read and write 3D meshes (OBJ, PLY, STL, binary, JSON, glTF/GLB, 3MF, USD: USDZ package, USDA and USDC layers written and read, also with their animation, UsdSkel and vertex animations, and 3DS, COLLADA, DXF and VRML/X3D, read only, and OFF and VTK, with reader and writer) and Gaussian splats (3DGS PLY, `.splat` and SPZ, with reader and writer) and point clouds (XYZ/PTS, PCD, LAS 1.0 to 1.4 without LAZ, and E57, all with reader and writer) and structure-from-motion reconstructions (COLMAP text and binary with reader and writer, VisualSfM NVM, Bundler and Meshroom with reader, and the `images2D` of E57). Package:
`com.irurueta.geometry.io`.

## Packages

`com.irurueta.geometry.io` has the public types, which are the API of the library. The helpers are in
`com.irurueta.geometry.io.internal.<format>` (`binary`, `collada`, `dxf`, `e57`, `gltf`, `json`, `las`, `obj`, `off`,
`pcd`, `sfm`, `splat`, `stl`, `threeds`, `threemf`, `usd`, `vtk`, `x3d`, `xyz`), and `internal.core` has those that
several formats use. `internal` is not part of the public API. Where a new class goes:

- A public type goes in `io`.
- A helper goes in `internal.<format>`, or in `internal.core` if several formats use it.
- A helper stays in `io` only if it needs a non-public member of a public type or is a superclass of one. Today:
  `AbstractFileReader`, `AbstractStagedReader`, `AbstractStagedMeshWriter` and `AbstractSplatWriter` (superclasses), and
  `GLTFChunkWriter`, `ThreeMFChunkWriter` and `USDChunkWriter` (they use `DataChunk.withTransformApplied`), and
  `RestPoseChunkIterator` (it uses `DataChunk.withoutSceneReferences` and `ScenePose.copyGlobalMatrix`).
- A helper type or member is `public` only if another package (main or tests) uses it.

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

`maven-enforcer-plugin` (`requireReleaseDeps`, `onlyWhenRelease`) fails the build when the project version is a release
and any dependency, transitive ones included, is a SNAPSHOT. `-SNAPSHOT` builds are not affected. So SNAPSHOT
dependencies must be replaced by their final versions before a release.

Before creating a pull request, generate the Javadoc of both main and test sources without errors:

```bash
mvn clean test-compile javadoc:javadoc-no-fork javadoc:test-javadoc-no-fork -Dshow=private -P '!extras'
```

`mvn clean install` and `javadoc:jar` do not generate the Javadoc of the tests; CI only does it in `mvn site`.
`-Dshow=private` is required because goals run from the command line do not use the `<reporting>` configuration of
`pom.xml`. Errors (`error:`) break the build, warnings do not.

This check covers all the code, `internal` included, and is not what is published: the `-javadoc.jar` (profile `extras`)
and the site leave out the `internal` packages, and the site documents the main sources with `show` `protected` (the tests
with `private`, because test classes are package-private).

## Quality baselines (`src/main`)

| Tool | Findings |
|---|---|
| Checkstyle (main) | 0 |
| Checkstyle (test) | 0 |
| PMD | 0 |
| CPD | 0 |
| SpotBugs | 0 |

Keep them at 0. Tests: 14390, line coverage 98.97%, branch coverage 95.87%.

## Relaxed rules

- Checkstyle `HiddenField` ignores constructor parameters and setters (`ignoreConstructorParameter`, `ignoreSetter`,
  `setterCanReturnItsClass`). Other parameters that hide a field are named `newX`.
- Checkstyle `ThrowsCount` allows up to 4 exceptions.
- Checkstyle `ParameterNumber` (7) is suppressed only on `AnimationChannel.bezier` and on two constructors of internal
  records (`COLLADAModel` and `USDAModel.Primitive`, which keep a previous list of components), with
  `@SuppressWarnings("checkstyle:ParameterNumber")` and a one-line rationale: the 8 parameters of `bezier` mirror
  `KeyframeTrack.bezier` of `irurueta-geometry`. Use the annotation for one member, never to relax a rule for a class.
- SpotBugs does not check `CT_CONSTRUCTOR_THROW`, `EI_EXPOSE_REP` and `EI_EXPOSE_REP2` (listeners, readers and data
  arrays are exposed or kept by reference on purpose). New classes are not checked for these types either. Each exclusion has a rationale in
  `spotbugs-exclude.xml`.
- Duplication that must stay is wrapped in `// CPD-OFF` / `// CPD-ON` with a one-line rationale.

## irurueta dependencies

This library belongs to the `com.irurueta` family and depends on other irurueta libraries. Before implementing an
algorithm, geometric type or utility, read the sources of those dependencies for an existing implementation.

- **Reuse before writing**: when an irurueta class covers the need (points, triangles, boxes, transformations and
  triangulation in geometry; matrices and decompositions in algebra; polynomials, roots, optimisation and interpolation
  in numerical; sorting; randomisers and distributions in statistics), call it or extend it instead of reimplementing
  it.
- **A local implementation needs a reason**: write one only when the dependency lacks the feature, its behaviour
  does not fit, or it is measurably slower in a hot path (e.g. the readers stream primitive `float` data). State the
  reason in its Javadoc. Example: `BoundingBox` (`internal.core`) is kept instead of `Box3D` because it accumulates
  the `float` bounds of each `DataChunk` in place, while `Box3D` stores `double` `Point3D` corners (stated in its Javadoc).
- **Report missing features**: when something had to be written here or worked around, tell the user which change
  belongs in which irurueta library, so an issue can be filed there.
- **Scopes**: `irurueta-statistics` is test scope: use its classes only in `src/test`, never in `src/main` (the
  `com.irurueta.statistics` classes shipped in `irurueta-algebra` follow the algebra rule). `src/main` may use
  `irurueta-geometry` and `irurueta-algebra` (declared in `pom.xml`) directly; using numerical or sorting from `src/main` requires declaring them in
  `pom.xml`, which is a decision to raise with the user. Never add or rescope a dependency silently
  (consistent with "No new runtime dependency" in `.claude/skills/iru-java-code-one-task/reference/code-style.md`).
- **Public API**: do not expose dependency types in new public API without a deliberate decision (consistent with the
  `javap -protected` rule in `## Conventions`).

Sources are published with each binary as `-sources.jar` on Maven Central. SNAPSHOT versions (`irurueta-geometry`,
`irurueta-numerical`) come from the Central Portal snapshots repository declared in `pom.xml`, as timestamped builds
that can change. They are cached under `~/.m2/repository/com/irurueta/<artifactId>/<version>/`:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
mvn dependency:sources -P '!extras'    # sources of the exact versions in pom.xml, transitive ones included
unzip -l <sources.jar>                  # list the classes
unzip -p <sources.jar> com/irurueta/geometry/Box3D.java    # print one class
```

Alternatively extract a jar into the scratchpad. A sibling checkout (e.g. `../irurueta-geometry`) may be read, but the
version in `pom.xml` is authoritative.

Versions are in `pom.xml` (see also `mvn dependency:tree -Dincludes=com.irurueta -P '!extras'`):

| Artifact | Arrives | Scope | Packages | Used today |
|---|---|---|---|---|
| `irurueta-geometry` | direct | compile | `com.irurueta.geometry` (+ `.estimators`, `.refiners`, `.mesh`) | main: `Point3D`, `InhomogeneousPoint3D`, `Polygon3D`, `Triangle3D`, `Triangulator3D`, `TriangulatorMethod`, `TriangulatorException`, `NotEnoughVerticesException` (`FaceTriangulator`, `OBJReader`, `PLYReader`, `PolygonTriangulator`); `ProjectiveTransformation3D` (`DataChunk`, `ChunkTransformer`, `BinaryV3Decoder`, `BinaryV3Writer`, `GLTFChunkWriter`, `GLTFPrimitiveReader`, `GLTFScene`, `JsonWriter`, `ThreeMFChunkWriter`, `ChunkTransforms`, `AbstractStagedReader`, `RestPoseChunkIterator`, `USDZReader`), `Quaternion` (`E57Reader`, `SfMImage`, `COLMAPParser`, `NVMReader`, `BundlerReader`, `MeshroomReader`, `COLLADASceneReader`, `X3DSceneReader`, `AnimationChannel`, `ScenePose`, `GLTFNodeTrackConverter`, `GLTFTrackSampler`, `USDACurve`); `Transform4x4` (`TransformOperation`, `NodeTransform`, `ScenePose`, `ScenePoseCameras`, `AnimationSampler`, `GLTFScene`, `GLTFAnimationReader`, `ChunkSkinner`, `ChunkMorpher`, `AbstractStagedReader`, `RestPoseChunkIterator`, `GLTFTransforms`, `GLTFNodeTrackConverter`, `USDATransform`, `USDZReader`, `DeformedChunkTransformer`, `USDASceneBuilder`, `USDASkeleton`, `ChunkVertexAnimator`); `KeyframeTrack` and `KeyframeType` (`AnimationChannel`); `GeometryInterpolator` (`ScenePose`, `ScenePoseCameras`, `ScenePoseColors`, `ScenePoseMorphs`, `ChunkVertexAnimator`); `PinholeCamera` (`SfMImage`); `PinholeCameraIntrinsicParameters` (`SfMCamera`, `COLMAPCameraModel`, `NVMReader`, `BundlerReader`, `MeshroomReader`, `E57Reader`); `Point2D` and `InhomogeneousPoint2D` (`SfMImage`, `COLMAPCameraModel`); `InhomogeneousPoint3D` also in `SfMImage`, `COLMAPParser`, `NVMReader`, `BundlerReader`, `MeshroomReader`, `E57Reader`; `com.irurueta.geometry.distortion`: `Distortion` (`SfMCamera`, `COLMAPCameraModel`, `MeshroomReader`), `RadialDistortion` (`COLMAPCameraModel`, `BundlerReader`, `MeshroomReader`), `BrownConradyDistortion` (`COLMAPCameraModel`, `NVMReader`, `MeshroomReader`), `InverseDistortion` (`NVMReader`), `RationalDistortion`, `FieldOfViewDistortion` and `ThinPrismFisheyeDistortion` (`COLMAPCameraModel`), `KannalaBrandtDistortion` (`COLMAPCameraModel`, `MeshroomReader`) and `estimators.LMSERadialDistortionEstimator` (`COLMAPCameraModel`, which fits an NVM inverse distortion as `RADIAL`; `LMSEDistortionEstimator` rejects `BROWN_RADIAL_DISTORTION`); `com.irurueta.geometry.mesh`: `TriangleMesh3D` (`ChunkMesh`, `ChunkSimplifier`), `QuadricEdgeCollapseMeshSimplifier` and `MeshSimplifierCancelledException` (`ChunkSimplifier`); test: `Point3D` |
| `irurueta-numerical` | via geometry | compile | `com.irurueta.numerical` (+ `fitting`, `integration`, `interpolation`, `optimization`, `polynomials`, `robust`, `roots`, `signal.processing`) | not used directly |
| `irurueta-algebra` | direct | compile | `com.irurueta.algebra`, plus `MultivariateNormalDist` and `MultivariateGaussianRandomizer` in `com.irurueta.statistics` | main: `Matrix` (`ChunkTransformer`, `GLTFScene`, readers, parsers, decoders and `JsonV2Writer`), `Utils`, `AlgebraException` (`ChunkTransformer`), `WrongSizeException` (`GLTFScene`, readers, parsers and decoders) |
| `irurueta-sorting` | via geometry | compile | `com.irurueta.sorting` | not used directly |
| `irurueta-statistics` | direct | test (overrides the compile scope it gets through geometry) | `com.irurueta.statistics` | test only: `UniformRandomizer` |

Update this table when an irurueta dependency is added, removed or rescoped.

## Code conventions

Full rules live in `.claude/skills/iru-java-code-one-task/reference/` (`mandatory-rules.md`, `code-style.md`,
`class-member-ordering.md`, `testing.md`, `javadoc.md`). Summary:

- **Type names**: the file format is always a prefix (`PLYReader`, `JsonWriterListener`, `BinaryV3Decoder`, never
  `ReaderPLY`); `Abstract` goes before the format. It applies to nested types and tests too. A format that starts with a
  digit is spelled out, because an identifier cannot start with one (`ThreeDSChunk`, `ThreeMFReader`). The types shared by
  all formats start with `Geometry` (`GeometryReader`, `GeometryFormat`), not `Mesh`: the library also handles point clouds
  and lines. Those of a format do not repeat it (`PLYReader`, not `PLYGeometryReader`). Exceptions: `Material`,
  `MaterialReader`, `MaterialReaderListener`, `DataChunkIterator` and `DataChunkIteratorListener`, whose names are already
  clear.
- **Readers, parsers and file access**: `Reader` is a format reader of the public API (`PLYReader`). An internal helper is
  a `*Parser` (text and structured documents) or a `*Decoder` (binary sections and materials), or the reader of a part of
  a file (e.g. `DXFEntityReader`, `ThreeDSChunkReader`). Variables and members that hold a file access object
  (`AbstractFileAccess`) are named `fileAccess`, not `reader`.
- **Member order**: every type body goes from public to private: constants and fields first (static constants, static
  fields, instance fields), then constructors, then methods, nested types last; inside each kind `public`, then
  `protected`, package-private and `private`. A private helper goes in the private band, not next to the method it
  serves; overloads are contiguous. It applies to tests too: test methods (package-private) come before private helpers.
  Checkstyle enforces it in main and test sources: `DeclarationOrder` (fields), `OverloadMethodsDeclarationOrder`,
  `InnerTypeLast` and `CustomDeclarationOrder` of `sevntu-checks` (constructors and methods by visibility; a
  dependency of the Checkstyle plugin only, never of the library). It does **not** check the visibility order of nested
  types, so keep that by hand. Overloads of different visibility cannot satisfy both rules: give the helper of lower
  visibility another name.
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
- **Test files** are in `src/test/resources/<format>/` and are read with `TestFiles.get(...)` (e.g.
  `TestFiles.get("ply/pilarAscii.ply")`), the only place that knows the folder. `gltf/` has Khronos sample models, unchanged
  (never edit them; authors and licences in `gltf-samples.md`, which a test compares with the folder), and `authored-*`
  files written for the tests. `usd/` has `authored-*` files written for the tests, their `usdcat-*` conversions and
  packages of another tool, unchanged (never edit them; authors and licences in `usd-samples.md`, which a test compares
  with the folder).
- **Temporary files** use JUnit `@TempDir`; a test run must not write anything under `src/test`.
- **One `*Test` per public type** (interfaces excepted), in the package of the type. Exception: test classes that use
  fixture files under `src/test/resources` keep the `*Test` suffix instead of `*IT`.

## Very large files

The library is meant for very large 3D files obtained from high quality 3D reconstructions, with several GB and millions
of vertices and faces (`pilar*.ply` in the tests is a good large example). Readers and writers must handle them, even if
they are slightly slower, but with the best performance that can be achieved. Take it into account in every change:

- **Bounded memory**: never keep data in the heap in proportion to the number of vertices, faces or bytes of the file.
  Data is read and written in chunks (`maxVerticesInChunk`), and caches have a maximum size (e.g. `StreamPositionIndex`).
  The exception is simplification (`ChunkSimplifier`, `GeometryWriter.setSimplifier`): the algorithm needs the whole mesh
  in the heap, so it only happens when the user sets it.
- **No quadratic time**: faces can refer to vertices in any order, so reaching a vertex must not require reading the file
  from the start.
- **Files over 2 GB**: positions, lengths and counts are `long`; check any cast to `int`.
- **In-memory file access**: files of any size are read with `MappedFileAccess`, which maps them in sections out of
  the heap. `FileAccess` reads through 16 pages of 8 KB (least recently used replacement) and is only used when the
  user sets a limit. Avoid system calls (e.g. the length of the file) in methods called for each value.
- **Measure**: when a file access class, a reader or a writer changes, compare times and memory with `develop` using
  generated files (over 2 GB for reading), with a small heap (e.g. `-Xmx200m`) and also with faces in random order.

## Text encoding

Both file access classes (`FileAccess`, `MappedFileAccess`) decode text as UTF-8; malformed bytes become `U+FFFD`. Stop
characters passed to `readUntilAnyOfTheseCharactersIsFound` must be ASCII. Both classes must return the same text and the
same `getPosition()` (readers seek back to stored positions). Lines end in LF, CRLF or a lone CR. Other encodings are not
supported.

The exception is `JsonParser` (used by `JsonReader`), which is strict (RFC 8259): malformed UTF-8 is a
`GeometryDataException` with the byte position, not `U+FFFD`; only an unpaired surrogate escape (`\ud800`) becomes
`U+FFFD`. JSON version 2 is always UTF-8 (`JsonWriter` throws `GeometryDataException` for another charset); version 1
keeps `setCharset`.

## Conventions

- No public API change without a deliberate decision; compare `javap -protected` of the public types of
  `com.irurueta.geometry.io` (not those of `internal`) against `develop`.
- Parameters are `final` except on bodiless methods; Javadoc on every member.
- Documentation lives in `docs/` (Antora): `cd docs && npm run build`.

## Mermaid diagrams in the docs

CI (`Validate Mermaid diagrams` in `develop.yml`, `master.yml` and `manual_develop.yml`) parses and renders every
`[mermaid]` block under `docs/modules` and fails the build on an invalid one. After adding or editing a diagram, run the
same check before committing:

```bash
cd docs && npm ci && npm i --no-save mermaid@11 jsdom@31 puppeteer@25 && npm run validate:mermaid
git checkout -- node_modules/.package-lock.json    # tracked file that the install rewrites
```

- **Quote labels**: a node or edge label with anything other than letters, digits, spaces, `/`, `,` and `<br/>` goes in
  double quotes: `O["USD (USDZ, USDA, USDC)"]`, never `O[USD (USDZ, USDA, USDC)]`. Parentheses, brackets, braces, quotes,
  `#`, `;`, `:` and `|` are shape or syntax delimiters in a bare label (an unquoted `(` broke the `develop` build).
- When a format is added to a list in a diagram, check the label again: the new text is what usually breaks it.
