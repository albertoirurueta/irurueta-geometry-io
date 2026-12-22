# Implementation plan — Internal packages by format and test files in resources

## Task summary

`com.irurueta.geometry.io` has 250 top-level types, of which 131 are package-private helpers. The helpers move to
`com.irurueta.geometry.io.internal.<format>` (`internal.core` when they are shared), so that the main package keeps the types
meant for users. The public API, the behaviour and the bytes written do not change. The 62 test files move from
`src/test/java` to `src/test/resources/<format>/`. The full requirements are in the issue (`gh issue view 72`).

Choices made on the user's behalf (challenge them in review):

- **One branch and one pull request, with one commit per group.** The issue suggests the test files in their own pull request;
  here they are the first commit (only renames plus the path in the tests), so they can be reviewed apart.
- **The compiler decides what becomes `public`.** The move starts with everything as it is, and only what `javac` reports as
  not accessible is widened (R4). Nothing is made public "just in case".
- **Main and test sources move in one task**: they only compile together.
- **The format checks go to one `<Format>Format` class per format**, the name that the repository already uses (`GLTFFormat`,
  `LASFormat`, `USDFormat`). `GeometryFormatDetector` keeps calling them, in the same order.
- **Two packages more than in the issue, `internal.off` and `internal.stl`**: their format checks need a home once they leave
  `OFFLoader` and `STLLoader`.
- **Tests read the files from `src/test/resources` by path, not from the classpath**: loaders need a `File`, and that is how
  they work today.

Source: GitHub issue #72
Base branch: develop
Evidence: none
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R1, R3). The only package-private top-level types in the main package are those that meet R3." | `grep` of the issue | Task 2, Task 3, Task 4, Task 8.1 | cli |
| 2 | "AC2 (R2). The public API does not change." | `javap -protected` diff with `develop` | Task 2, Task 3, Task 4, Task 8.2 | cli |
| 3 | "AC3 (R4). No helper is public without need." | manual: review of the public types and members of `internal`, helped by the script of Task 8.3 | Task 4.4, Task 8.3 | none |
| 4 | "AC4 (R5, R9). All tests pass, and there are at least as many as in `develop`." | full unit suite (9408 tests in `develop`) | Task 1, Task 2, Task 3, Task 4, Task 8.4 | text |
| 5 | "AC5 (R5). Checkstyle (main and test), PMD, CPD and SpotBugs stay at 0 findings." | commands of `CLAUDE.md` | Task 4.7, Task 8.4 | cli |
| 6 | "AC6 (R6, R7). The Javadoc of main and test sources is generated without errors, `internal` packages included." | Javadoc command of the issue | Task 4.5, Task 8.4 | cli |
| 7 | "AC7 (R7). The published Javadoc has no `internal` packages and no private or package-private members." | contents of the `-javadoc.jar` (`extras`) and of `target/site/apidocs` | Task 5, Task 8.5 | cli |
| 8 | "AC8 (R8). There are no test files in `src/test/java` and no test refers to that path." | `git ls-files` and `grep` of the issue | Task 1, Task 8.1 | cli |
| 9 | "AC9 (R8). The contents of the test files do not change." | `git diff -M --summary develop` | Task 1.1, Task 8.1 | cli |
| 10 | "AC10 (R10). `CLAUDE.md` has the rules of R10 […]" | manual: review of the diff | Task 6 | none |
| 11 | "AC-DOC (R1, R2). Functional documentation: […]" | `/iru-update-docs`; `cd docs && npm run build` without errors or warnings | Task 7 | none |

## Current code state

- One package: `src/main/java/com/irurueta/geometry/io/` (119 public types, 131 package-private) and the same folder in
  `src/test/java` (189 `*Test` classes and 7 support classes, plus the 62 test files).
- **Members of public types that helpers use** and that must leave first. Methods, found in the bytecode:
  - Format checks called by `GeometryFormatDetector`: `COLLADALoader.isColladaHead`, `DXFLoader.isDxfHead`, `GLTFLoader.isGlbHead`
    and `isGltfHead`, `JsonLoader.isJsonHead` (on top of `jsonVersion`), `OFFLoader.isOffHead`, `SPZLoader.isSpzMagic`,
    `ThreeDSLoader.isThreeDSHead`, `VTKLoader.isLegacyHead`, `X3DLoader.isX3DHead` (on top of the private `kindOf`), and the
    instance method `STLLoader.hasExactBinaryLength`. The loaders call most of them too.
  - Others: `MaterialConverter.toLinear` and `toSrgb`, `Material.getBaseColorToWrite` and `getEmissiveColorToWrite`,
    `GLTFLoader.transformOf`, `OBJLoader.resolveMaterialLibrary` and `ThreeMFUnit.fromFileName`.
- **Constants**, which the bytecode does not show because `javac` copies their value. All are used by `GeometryFormatDetector`:
  `BundlerLoader.MAGIC`, `NVMLoader.MAGIC`, `MeshroomLoader.KEY_VIEWS`, `KEY_INTRINSICS`, `KEY_POSES` and `KEY_STRUCTURE`,
  `JsonLoader.HEAD_SIZE` (also in its test) and `X3DLoader.HEAD_SIZE`. `SPLATLoader.RECORD_BYTES` is already public.
- **7 helpers stay in `io`**: `AbstractFileLoader`, `AbstractStagedLoader`, `AbstractStagedMeshWriter` and `AbstractSplatWriter`
  (superclasses of public types), and `GLTFChunkWriter`, `ThreeMFChunkWriter` and `USDChunkWriter` (they use
  `DataChunk.withTransformApplied`, which reads the private state of the chunk).
- **Tests:** `USDASceneReaderTest` (moves) uses the package-private `USDChunkWriter` (stays). `DataChunkTest`,
  `GLTFChunkWriterTest` and `OBJWriterTest` (stay) use static methods of `ChunkTransformerTest` (moves). The support classes
  `BinaryV3TestFileBuilder`, `DXFTestFile`, `ThreeDSTestFileBuilder` and `USDCTestReader` are used from several packages. About 110
  members of helpers are used by tests of another package.
- 33 test classes contain the path of the test files, as `./src/test/java/…` or `src/test/java/…`. `BinaryWriterTest` also passes the
  folder itself to a listener, to find textures.
- `BuildInfo` reads `build-info.properties` relative to its package and stays in `io`, so the resource does not move. No type name is
  used by reflection.
- `pom.xml`: the `-javadoc.jar` is built by the execution `attach-javadocs` of the `extras` profile; the site uses `<reporting>`, with
  `<show>private</show>` for main and tests. The test classes are package-private, so the Javadoc of the tests **fails** with
  `protected` ("No public or protected classes found to document").
- No page of `docs/` links to the source or Javadoc of a helper; some mention helpers by name.
- `docs/node_modules` is tracked by git: every bulk command must name its paths (`src`, `docs/modules`, the root files).
- Untracked files that are not part of this work: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store`.

### Target packages

| Package | Helpers |
|---|---|
| `internal.core` (31) | `Base64Sink`, `BoundingBox`, `ChunkArrays`, `ChunkChecks`, `ChunkSplitter`, `ChunkStaging`, `ChunkTransformer`, `ChunkTransforms`, `FaceTriangulator`, `GeometryFeatures`, `GeometryFormatDetector`, `GeometryOutput`, `GzipFiles`, `ImageSize`, `IndexedChunkBuilder`, `MeshStager`, `NumberTokenizer`, `PlanarOutput`, `PolygonTriangulator`, `StagedGather`, `StagedMesh`, `StagedScene`, `StagedWriting`, `StreamPositionIndex`, `TextLines`, `TextureOutput`, `TriangleBlocks`, `UTF8Encoder`, `WriterHooks`, `XmlHeads`, `XmlReaders` |
| `internal.binary` (3) | `BinaryV3Format`, `BinaryV3Reader`, `BinaryV3Writer` |
| `internal.collada` (3) | `COLLADAMaterialBuilder`, `COLLADAModel`, `COLLADASceneReader` |
| `internal.dxf` (5) | `DXFColors`, `DXFEntityReader`, `DXFGroupCodes`, `DXFGroupReader`, `DXFVertexCache` |
| `internal.e57` (9) | `E57Document`, `E57Field`, `E57Format`, `E57Image`, `E57PagedOutput`, `E57PagedReader`, `E57Scan`, `E57VectorDecoder`, `E57VectorEncoder` |
| `internal.gltf` (10) | `GLTFAccessorReader`, `GLTFBufferOutput`, `GLTFBuffers`, `GLTFDocument`, `GLTFFormat`, `GLTFIndexExpander`, `GLTFMaterialReader`, `GLTFMaterialWriter`, `GLTFPrimitiveReader`, `GLTFScene` |
| `internal.json` (10) | `AbstractJsonGeometryReader`, `JsonChunkStager`, `JsonGeometryReader`, `JsonHeadScanner`, `JsonParser`, `JsonText`, `JsonV1Reader`, `JsonV2Format`, `JsonV2Reader`, `JsonV2Writer` |
| `internal.las` (2) | `LASFormat`, `LASHeader` |
| `internal.obj` (1) | `OBJMaterialWriter` |
| `internal.pcd` (5) | `PCDDataKind`, `PCDField`, `PCDFormat`, `PCDHeader`, `PCDLzf` |
| `internal.sfm` (2) | `COLMAPCameraModel`, `COLMAPReader` |
| `internal.splat` (1) | `GaussianSplats` |
| `internal.threeds` (6) | `ThreeDSChunkBuilder`, `ThreeDSChunkReader`, `ThreeDSMaterialReader`, `ThreeDSMesh`, `ThreeDSMeshReader`, `ThreeDSNormals` |
| `internal.threemf` (9) | `ThreeMFChunkBuilder`, `ThreeMFFormat`, `ThreeMFModel`, `ThreeMFModelReader`, `ThreeMFPackage`, `ThreeMFPropertyReader`, `ThreeMFScene`, `ThreeMFStagedModel`, `ThreeMFXml` |
| `internal.usd` (14) | `USDALayerWriter`, `USDAMaterialBuilder`, `USDAModel`, `USDAParser`, `USDASceneReader`, `USDATokenizer`, `USDCCompression`, `USDCLayerWriter`, `USDFormat`, `USDLayerWriter`, `USDMaterialWriter`, `USDNames`, `USDZPackage`, `USDZPackageWriter` |
| `internal.vtk` (5) | `VTKDataType`, `VTKLegacyReader`, `VTKXmlCells`, `VTKXmlDecoder`, `VTKXmlReader` |
| `internal.x3d` (7) | `X3DCharReader`, `X3DClassicParser`, `X3DGeometryData`, `X3DHandler`, `X3DSceneReader`, `X3DStore`, `X3DXmlParser` |
| `internal.xyz` (1) | `XYZLayout` |

The classes that Tasks 2 and 3 create are added to these packages, plus `internal.off` and `internal.stl`.

## Implementation steps

### Group 1 — Parallelizable: yes (one task)

- [x] **Task 1. Move the test files to `src/test/resources`** _(java)_
  - [x] Task 1.1. Move the 62 tracked files with `git mv`, without changing their contents:
    - `3ds/`: `*.3DS`, `*.3ds`, `3ds-samples.md`
    - `collada/`: `*.dae`; `dxf/`: `*.dxf`; `off/`: `*.off`; `x3d/`: `*.x3d`, `*.wrl`
    - `obj/`: `*.obj`, `*.mtl` and the images that the MTL files name (`Svalbard.bmp`, `projection1-pCube1.jpg`,
      `projection2-pCube2.jpg` to `projection2-pCube5.jpg`), which are found by relative path
    - `ply/`: `*.ply` except `spz-hornedlizard-150.ply`; `stl/`: `*.stl`; `usd/`: `*.usdc`, `*.usdz`; `vtk/`: `*.vtk`, `*.vtp`
    - `splat/`: `*.splat`, `*.spz` and `spz-hornedlizard-150.ply`
    - `images/`: `hierronegro.jpg`
    - the root: `scientific-samples.md`, which covers several formats

    Nothing tracked other than `.java` may be left in `src/test/java`. Do not touch the untracked `.DS_Store`.
  - [x] Task 1.2. Add the test support class `TestFiles` (in `src/test/java/com/irurueta/geometry/io/`, `public final`, because the tests of
    the `internal` packages will use it), the only place with the path:
    ```java
    /** Gets a test file, e.g. {@code get("ply/pilarAscii.ply")}. Fails if it does not exist. */
    public static File get(final String name)
    ```
  - [x] Task 1.3. Use it in the 33 test classes and remove their folder constants (`INPUT_FOLDER`, `FOLDER`, `POTRO_MTL`…). File name
    constants get the folder of the format (`"ply/booksBinary.ply"`). Take care with the names used for something else than reading the
    file: copies into a `@TempDir` (`tempDir.resolve(…)`) keep the bare name, as do the texture names that the assertions
    compare. `BinaryWriterTest` passes the folder to a listener that looks for textures: give it the folder of the source file.
  - [x] Task 1.4. Add `TestFilesTest` (a file that exists, one that does not).
  - [x] Task 1.5. Run through `iru-gate-runner` the 33 changed test classes. The run must leave `git status` clean under
    `src/test/resources`.

  Done: 62 files moved as pure renames, 36 existing test sources updated plus `TestFiles` and `TestFilesTest`. Full suite:
  9410 tests, 0 failures, line 98.66% and branch 94.25% coverage; Checkstyle (main and test), PMD, CPD and SpotBugs 0;
  Javadoc of main and test sources builds. `JsonWriterTest` finds in `images/` the texture that `obj/M1112.mtl` names.

### Group 2 — Parallelizable: no — both tasks edit `GLTFLoader` and its test

These changes are made in the current package, so that the later move has no logic changes. The bodies of the methods do not change.
Tests of a moved method move with it to the test of its new class; none is removed.

- [x] **Task 2. Move the format checks and constants from the loaders to helpers** _(java)_ — tests in the nine new *FormatTest classes (and GLTFFormatTest, JsonHeadScannerTest, GeometryFormatDetectorTest); changed classes at least 96% lines and 85% branches; no new Checkstyle/PMD/CPD/SpotBugs findings.
  - [x] Task 2.1. Create the package-private `final` classes below, each with its test, and move there the methods and the private constants
    and methods that only they need. The loaders call them there.

    | Class | Members |
    |---|---|
    | `COLLADAFormat` | `isColladaHead` |
    | `DXFFormat` | `isDxfHead` |
    | `OFFFormat` | `isOffHead` (with `matches` and `skipBlank`, which `OFFLoader.startsWithCounts` also uses) |
    | `SPZFormat` | `isSpzMagic`, the magic number |
    | `STLFormat` | the exact length of a binary file, see Task 2.3 |
    | `ThreeDSFormat` | `isThreeDSHead` (with `readId` and `readSize`) |
    | `VTKFormat` | `isLegacyHead` |
    | `X3DFormat` | `isX3DHead`, `kindOf`, `Encoding` and `HEAD_SIZE` |
    | `SfMFormat` | the first words of NVM and Bundler files, and the four Meshroom keys |
  - [x] Task 2.2. Use existing classes for the rest: `GLTFFormat` gets `isGlbHead` and `isGltfHead`; `JsonHeadScanner` gets `isJsonHead`,
    `jsonVersion` and `HEAD_SIZE`.
  - [x] Task 2.3. `STLLoader.hasExactBinaryLength` reads the header with the reader of the loader. Add to `STLFormat` the size of the header, of the
    count and of a triangle, and a static method that gives the declared length from a triangle count; `STLLoader` uses them in
    `declaredBinaryLength()`. `GeometryFormatDetector.hasExactBinaryStlLength(File)` reads the first 84 bytes of the file itself and uses the same
    method. The count is an unsigned 32-bit number, and a file under 84 bytes never matches. Test: exact length, one byte more, one byte less,
    short file, count over 2^31.
  - [x] Task 2.4. `GeometryFormatDetector` calls the new classes, with the checks **in the same order**. After this it must not use any
    member of a public type that is not public.
- [x] **Task 3. Move the other members to helpers** _(java)_ — tests in SRGBColorsTest, MaterialColorsTest, ThreeMFFormatTest, WriterHooksTest and GLTFSceneTest; changed classes at least 94% lines and 90% branches; no new Checkstyle/PMD/CPD/SpotBugs findings. Also `TextureOutput.findImage` now receives the source file (it read the protected `AbstractFileLoader.file`), given by the new package-private `GeometryWriter.findSourceImage`.
  - [x] Task 3.1. `SRGBColors` (package-private, for `internal.core`): `toLinear(short)` and `toSrgb(float)`, from `MaterialConverter`, with their
    constants. `MaterialConverter`, `COLMAPWriter`, `PointCloudWriter` and the helpers use it. They run for each vertex: keep them static and without
    allocations.
  - [x] Task 3.2. `MaterialColors` (package-private, for `internal.core`): `baseColorToWrite(Material)` and `emissiveColorToWrite(Material)`, written with the
    public getters of `Material` and with the same defaults (1 for the base colour, 0 for the emissive one, null when nothing is set).
  - [x] Task 3.3. `GLTFLoader.transformOf` → `GLTFScene.transformOf`. `X3DSceneReader` has a private method with the same name for something else: do
    not mix them.
  - [x] Task 3.4. `OBJLoader.resolveMaterialLibrary(String)` → static `WriterHooks.resolveMaterialLibrary(File objFile, String path)`, used by
    `OBJLoader`, `OBJWriter`, `PLYWriter` and `STLWriter`. `WriterHooks.materialLoader` receives an `OBJLoader`: it needs the file from outside
    `io`, so pass it from the callers in `io` if `OBJLoader` has no public getter for it. **Do not add a public getter.**
  - [x] Task 3.5. `ThreeMFUnit.fromFileName` → `ThreeMFFormat.unitOf(String)`, with the public `getFileName()`.
  - [x] Task 3.6. Search the sources, not only the bytecode, for what is left: no helper of the "Target packages" table may use a package-private or
    protected method, field, constant or constructor of a type that stays in `io`.

Group 2 done: 9441 tests, 0 failures, 2 skipped, line 98.66% and branch 94.26% coverage; Checkstyle (main and test), PMD,
CPD and SpotBugs 0; Javadoc of main and test sources builds.

### Group 3 — Parallelizable: yes (one task)

- [x] **Task 4. Move the helpers and their tests to the `internal` packages** _(java)_
  - [x] Task 4.1. Write a script in the scratchpad (not in the repository) with the "Target packages" table plus the classes of Tasks 2 and 3
    (`COLLADAFormat` → `collada`, `DXFFormat` → `dxf`, `OFFFormat` → `off`, `SPZFormat` → `splat`, `STLFormat` → `stl`, `ThreeDSFormat` →
    `threeds`, `VTKFormat` → `vtk`, `X3DFormat` → `x3d`, `SfMFormat` → `sfm`, `SRGBColors` and `MaterialColors` → `core`). It runs `git mv` on each class
    and its test, changes the `package` line, and adds the imports of the types that are now in another package. Take the types from the code
    **and from the Javadoc** (`{@link}`, `@see`, `@throws`). Nested types are reached through their top-level type.
  - [x] Task 4.2. Tests go to the package of the class they test (R9). Support classes: `BinaryV3TestFileBuilder` (and its test) → `internal.binary`,
    `DXFTestFile` → `internal.dxf`, `ThreeDSTestFileBuilder` → `internal.threeds`, `USDCTestReader` → `internal.usd`, `X3DEvents` →
    `internal.x3d`. `PLYTestFileBuilder`, `TwoTrianglesTestFiles`, `TestFiles` and the tests of several formats stay in `io`. A support class used from
    another package becomes `public`, with the members that are used.
  - [x] Task 4.3. Two tests need more than an import:
    - The static methods that `ChunkTransformerTest` shares go to a public support class, `TestTransformations`, in `internal.core`.
    - `USDASceneReaderTest` writes layers with `USDChunkWriter`, which stays package-private in `io`: add a public support class in the test folder of
      `io` that creates it and writes the chunks. Do not make `USDChunkWriter` public.
  - [x] Task 4.4. Compile with JDK 21 and widen to `public` **only** what `javac` reports as not accessible from another package: type, constructor, method
    or field. Repeat until main and tests compile. A member that only its own package uses stays as it is. If the compiler asks for a member
    of a type that stays in `io`, do not widen it: go back to Task 3 and move it. A private constructor of a utility class stays private.
    When a helper used by a public type exposes a mutable field, keep the field package-private and use its getter (Checkstyle
    `VisibilityModifier`).
  - [x] Task 4.5. Add a `package-info.java` with the licence header to each `internal` package, and to `internal` itself only if it has classes. Each says what it
    has and that it is not part of the public API and can change without notice. Update the one of `io`: all current formats, meshes, point clouds,
    splats and reconstructions, and where the helpers are.
  - [x] Task 4.6. Reorder what the wider visibility changes: members go from public to private (`CLAUDE.md`, "Member order"), and overloads are together.
    Give public members of helpers complete Javadoc. Change no logic.
  - [x] Task 4.7. Checkstyle (main and test), PMD, CPD and SpotBugs must report 0. SpotBugs can report `MS_*` for `public static` arrays that were
    package-private: use an accessor or a copy only where it is not called for each value.

  Group 3 done: 135 helper classes in 20 `internal` packages, 7 left in `io`; 9442 tests, 0 failures, 2 skipped, line 98.66%
  and branch 94.26% coverage; Checkstyle (main and test), PMD, CPD and SpotBugs 0; Javadoc of main and test sources builds;
  `javap -protected` of the public types of `io` is the same as before the move. Deviations: `BinaryV3Format.MAGIC` stays
  package-private with a public copying accessor `magic()` (SpotBugs `MS_MUTABLE_ARRAY`); three overloads of different
  visibility were renamed (`E57PagedOutput.writeRange`, `XYZLayout.ofColumns`, `USDZPackageWriter.checkZipLimits`); test
  support `USDTestChunkWriter` added in `io`.

### Group 4 — Parallelizable: yes (they edit different files)

- [x] **Task 5. Leave `internal` out of the published Javadoc**
  - [x] Task 5.1. `pom.xml`, profile `extras`, execution `attach-javadocs`: add to **its** `<configuration>`
    `<excludePackageNames>com.irurueta.geometry.io.internal,com.irurueta.geometry.io.internal.*</excludePackageNames>`. Not at plugin level: the
    check done before a pull request must still cover all the code.
  - [x] Task 5.2. `pom.xml`, `<reporting>`: two `<reportSet>`s, `javadoc` with `<show>protected</show>` and the same exclusion, and `test-javadoc` with
    `<show>private</show>`, because the test classes are package-private. `nohelp` and `detectJavaApiLink` stay for both.
  - [x] Task 5.3. No dependency changes in `pom.xml`.
  Done: `pom.xml` only (excluded packages in `attach-javadocs`; two reportSets in `<reporting>`). `-javadoc.jar` and site
  `apidocs` have no `internal` package and no `AbstractStagedLoader` page; the site keeps the Javadoc of the tests.
- [x] **Task 6. Update `CLAUDE.md`**
  - [x] Task 6.1. The packages, and the rule for a new class: public types in `io`; a helper in `internal.<format>`, or in `internal.core` if several
    formats use it; in `io` only if it needs a non-public member of a public type or is a superclass of one (list the 7). A helper is public only if
    another package uses it, and `internal` is not public API.
  - [x] Task 6.2. The test files: `src/test/resources/<format>/`, read with `TestFiles.get(…)`. Update the two mentions of `src/test/java` in "Tests" and
    "Temporary files". A test run must not write in `src/test` at all.
  - [x] Task 6.3. "No public API change": compare only the public types of `io`. The published Javadoc and the check before a pull request are different
    (Task 5). Update the number of tests and the coverage with the values of Task 8.4.
  Done: `CLAUDE.md` (new "Packages" section, test files, published Javadoc, `javap` scope, 9442 tests, 98.66%/94.26%, class
  names in the dependency table).
- [x] **Task 7. Update the documentation (AC-DOC)** — Antora module ROOT and `CHANGELOG.md`; content: the new organisation. Finish with `/iru-update-docs`.
  - [x] Task 7.1. `whats-new.adoc`, `== Unreleased`, and `CHANGELOG.md`, `### Changed` of `[Unreleased]`: the helpers are in
    `com.irurueta.geometry.io.internal.*`, which is not part of the public API; the public types and their imports do not change; the published
    Javadoc shows only the public API.
  - [x] Task 7.2. Check the pages that name helpers (`reference`, `format-usdz`, `format-off`, `format-json`, `format-gltf`, `format-3mf`): a mention of a class that a
    user cannot use is reworded or removed. Released entries and the entries about package-private changes stay.
  - [x] Task 7.3. Run `/iru-update-docs`, then `cd docs && npm run build`: no errors or warnings.

  Done: `whats-new.adoc`, `CHANGELOG.md`, format-3mf/gltf/json/off/usdz and `reference.adoc`; docs build without errors or
  warnings; Javadoc of main and test sources builds without errors.

### Group 5 — Parallelizable: yes (one task)

Two Maven runs must not share `target/`: run them one after the other, or in copies of the sources.

- [x] **Task 8. Verify the acceptance criteria**
  - [x] Task 8.1. Run the commands of AC1, AC8 and AC9. For AC9 use `git diff -M100% --summary develop -- src/test`, plus the staged changes: every test
    file appears as a rename at 100%.
  - [x] Task 8.2. Build `develop` in a temporary `git worktree` in the scratchpad and compare `javap -protected` of the public types of
    `com.irurueta.geometry.io` (nested ones included): no difference. Check that the difference is not empty because of a wrong path: the
    command must list 119 types. Remove the worktree afterwards.
  - [x] Task 8.3. List the public types and members of `internal.*` that no other package uses, in main or tests, and make them package-private. Constants
    are searched in the sources, because the bytecode does not show them.
  - [x] Task 8.4. Through `iru-gate-runner`: the full unit suite (`mvn clean install -P '!extras'`, all pass, at least 9408 tests, coverage not below 98.66% of
    lines and 94.25% of branches); Checkstyle (main and test), PMD, CPD and SpotBugs with 0 findings; and the Javadoc command of AC6 without errors.
  - [x] Task 8.5. Build the `-javadoc.jar` with the `extras` profile, without signing or deploying, and the site (`mvn site -Djacoco.skip -DskipTests -P '!extras'`).
    Neither has an `internal` package or a package-private type such as `AbstractStagedLoader` as a page, and the site still has the Javadoc of the tests.
  - [x] Task 8.6. Performance (R5): load `ply/pilarLittleEndian.ply` and write it as binary and glTF, in `develop` and in the branch, several times. The times must be
    in the same range, as only names and visibility change.
  - [x] Task 8.7. Leave `src/main/resources/com/irurueta/geometry/io/build-info.properties` and the untracked files listed above out of every commit.

  Done: AC1, AC2 (125 types with nested ones, 119 top-level, no `javap -protected` difference with `origin/develop`),
  AC8 and AC9 (62 renames at 100%) pass. Task 8.3: `GLTFBufferOutput.writeInts`, `writeShorts`, `getBufferIndex` and
  `getBufferCount` made package-private; only the implicit constructor of `USDLayerWriter` is left as public and unused
  outside its package. 9442 tests, 0 failures, 2 skipped, line 98.66% and branch 94.26% coverage; Checkstyle (main and
  test), PMD, CPD and SpotBugs 0; Javadoc, `-javadoc.jar` and site build. Performance with `-Xmx200m` is in the same
  range as `origin/develop` and the binary and GLB outputs are identical byte for byte (files over 2 GB and faces in
  random order were not measured).
