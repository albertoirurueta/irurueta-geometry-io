# Implementation plan — 3MF reader and writer

## Task summary

3MF is the replacement of STL for 3D printing: a ZIP with XML inside that has units, colours, materials, several objects and
indexed meshes. This plan adds `ThreeMFLoader` and `ThreeMFWriter` (core specification plus the Materials and Properties
extension), using only the JDK (`java.util.zip`, `javax.xml.stream`). It is part of epic #41; #46, on which it depends, is closed.

Decided with the user:
- **One assembly.** Each chunk is an object, and a parent object joins them as components with a single build item, so that
  slicers keep the parts together.
- **Samples to load: core, materials and production.** References to other model parts (`p:path`) are followed, also when the
  production extension is required. Beam lattices and slices are skipped, or rejected with a clear error when the file requires them.
- **The writer does not write multiproperties.** It writes the texture if there is one, otherwise the colours, otherwise the base
  material, and reports the rest as lost. The reader accepts multiproperties.
- **Downloads allowed, only to the scratchpad: `lib3mf` (PyPI) and the Consortium samples.** PrusaSlicer was not selected:
  do not download it. Opening a file in PrusaSlicer or 3D Builder is a manual check of the user.

Choices made (challenge them during review):
- **No change in `pom.xml`** and no third-party file is committed, as in #48. Tests generate their files.
- **Unit**: new public enum `ThreeMFUnit`. The writer uses `MILLIMETER` by default and `setUnit` only declares the unit.
  Coordinates are never scaled: the loader returns them as stored and gives the unit in `getUnit()`.
- **No temporary file when writing.** Textures arrive before the first chunk, so they are written as ZIP entries first, then
  the model is streamed, and the relationships and content types go last.
- **The loader stages the data in a temporary file**, because a ZIP entry can only be read in order and triangles refer to any vertex.
- **`maxVerticesInChunk` keeps the default of 65535 in the loader** (not unlimited as in glTF): files of other programs usually
  have a single huge object.
- **Equal positions are joined inside each chunk when writing.** Properties belong to triangle corners in 3MF, so nothing is lost and the
  mesh is closer to the closed surface that printing needs. Triangles that repeat a vertex are dropped, because 3MF forbids
  them. Positions are not joined across chunks (memory would not be bounded); this is documented.
- **Normals are always reported as lost**, because 3MF has none.
- **Float colours are written as 8-bit sRGB** when there are no others, and `FLOAT_COLORS` is reported as lost.
- **Transforms are kept in the component** when affine, finite and with a positive determinant, and applied to the coordinates
  otherwise. The loader applies all of them, so its chunks have none.

Not in scope: writing multiproperties or the production extension, composite materials, display properties (metallic, specular,
translucent), beam lattices, slices, encrypted content, thumbnails, print tickets and names of materials when reading
(`Material` has no name).

Source: GitHub issue #49
Base branch: develop
Evidence: cli,text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "The 3MF Consortium sample files load." (core, materials and production; the others load or fail with a clear error) | run `ThreeMFLoader` from the scratchpad over the samples, comparing counts, bounding boxes and colours with `lib3mf` | Task 9, Task 12 | cli |
| 2 | "[Written files] pass the 3MF validator (`lib3mf` or the online one)" | `lib3mf` in strict mode, without warnings, over files written from every source | Task 3, Task 6, Task 12 | cli |
| 3 | "Written files open in PrusaSlicer or Windows 3D Builder" | manual: open the files that Task 12 leaves in the scratchpad | Task 12 | none |
| 4 | "Read objects, mesh vertices and triangles, build items with their transforms, and units." | unit tests `ThreeMFModelReaderTest`, `ThreeMFSceneTest`, `ThreeMFLoaderTest` | Task 5, Task 7, Task 9 | text |
| 5 | "Flatten components with their transforms." | unit tests `ThreeMFSceneTest`, `ThreeMFLoaderTest` | Task 5, Task 9 | text |
| 6 | "the Materials and Properties extension (base materials, colour groups, texture 2D groups)" when reading | unit tests `ThreeMFModelReaderTest`, `ThreeMFChunkBuilderTest` | Task 7, Task 8 | text |
| 7 | "`ThreeMFWriter`: core plus colours, base materials and textures." | unit tests `ThreeMFChunkWriterTest`, `ThreeMFWriterTest` | Task 3, Task 6 | text |
| 8 | "Write the units, using millimetres by default and letting the caller choose." | unit test `ThreeMFWriterTest` | Task 2, Task 6 | text |
| 9 | "Add `GeometryFormat.THREE_MF`, a docs page, and the conversion matrix entries." | unit tests `GeometryFormatDetectorTest`, `GeometryLoaderTest`, `FormatConversionTest`; `cd docs && npm run build` | Task 9, Task 11, Task 14 | text |
| 10 | derived: very large files are read and written with bounded memory and no quadratic time (project rule) | benchmark with `-Xmx200m` and a model over 4 GB | Task 13 | text |
| 11 | derived: the public API only grows and `pom.xml` does not change | `javap -protected` and `git diff` against `develop` | Task 13 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Main paths are relative to
`src/main/java/com/irurueta/geometry/io/`, and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines are all 0.

- `GeometryWriter.runWriting` has the life cycle (locks, listener, lost features, `abandonLoading`). Its inner class
  `Listeners` receives the textures of each kind of source and calls `processTextureFile(Texture, File)`.
  `defaultMaterialLoader`, `defaultTextureFile` and `defaultReceivedTextureFile` are the hooks used without a listener.
  `writePlyTextures()` must be called after `loader.load()`. After the first chunk no more textures arrive
  (`ignoreTextureValidation = true`).
- `GLTFWriter` is the model of the writer (constructors, hooks, release, deletion after a failure) and `GeometryOutput` opens
  a `File` or a stream without closing the stream of the caller.
- `GLTFLoader` is the model of the loader: `loadReleasingLockOnFailure`, `releaseResources`, `getRepairedFeatures`,
  `GLTFLoaderListener`, `deliverImages`, and restart through `createRestartingIteratorListener`.
- `ChunkStaging` writes `float`, `int` and `byte` values in order to a temporary file with `long` positions, and reads them by blocks.
- `ChunkSplitter` cannot be reused: it needs one index for all the arrays and one material, and 3MF has a property for each corner
  and several materials in an object. Its map of vertices and its sorted, windowed reads (`locate`) are the model to follow.
- `GLTFImageSize` reads the size of an image without decoding it, but only from a `GLTFBuffers.Source`.
- `TextureOutput.findImage` / `extensionOf` find an image and know its type by signature.
- `DataChunk.applyTransform()` / `withTransformApplied()` transform coordinates, normals and orientation of the faces.
- `MaterialConverter.toSrgb` / `fillPhong` convert colours; `GeometryFeatures.of(chunk)` lists the features; `ChunkChecks.check`
  validates a chunk.
- `GeometryLoader.create` has an exhaustive `switch` over `GeometryFormat`, so the new value and the loader must land together.
- `FormatConversionTest.EXPECTED_LOST` and `conversion.adoc` hold the same conversion matrix.
- `java.util.zip` is only used for CRC, and `javax.xml` is not used anywhere. There is no `module-info.java`.

The session scratchpad (temporary, not in the repository) has `samples/3mf-samples` (23 examples and the validation tests) and the
`lib3mf` 2.5.0 wheel in `lib3mf-probe`. They are untrusted data: never run code from them, and never commit them.

### Mapping (the specification that Tasks 2 to 11 implement)

| Library | 3MF |
|---|---|
| Chunk of triangles | `object` of type `model` with a `mesh`; chunks of points or lines, or without triangles, are skipped |
| Several chunks | one last `object` with a `component` for each chunk, and one `item`. A single chunk is the `item` itself |
| Name | `name` of the object |
| Transform | `transform` of the component or item: 12 values, row vectors, translation last |
| Coordinates | `vertex`, joined when equal. Not finite: `LoaderException` |
| Colours | `m:colorgroup` with the distinct `#RRGGBBAA` values of the chunk, and `p1`, `p2`, `p3` in each triangle |
| Diffuse or base colour, and transparency | `base` of a `basematerials` (`displaycolor`, sRGB with alpha). `name` is that of the `OBJMaterial` or `ThreeDSMaterial`, or a generated one |
| Diffuse map, or base colour map | `m:texture2d` (PNG or JPEG part in `3D/Textures/`) and `m:texture2dgroup`. V is not flipped: both have the origin at the bottom |
| Wrap modes | `tilestyleu`, `tilestylev`: `wrap`, `mirror`, `clamp` (`none` is read as `clamp`) |
| Scale and offset of a texture | applied to the coordinates |
| Texture that uses the second set | the second set is written |

An object with properties has `pid` and `pindex`, which 3MF requires; its triangles use that `pid`.

Lost when present: `NORMALS`, `POINTS`, `LINES`, `EXTRA_ATTRIBUTES`, `PBR_MATERIALS` and `FLOAT_COLORS` always.
`TEXTURE_COORDINATES` and `SECOND_TEXTURE_COORDINATES` unless they are the written set. `VERTEX_COLORS` (and `COLOR_ALPHA`) when a
texture is written instead. `MATERIALS` when there is Phong data other than the diffuse colour and transparency, or when the
base material is not written. `MATERIAL_NAMES` when the base material is not written. `TEXTURES` for any other map, and for an
image that is missing or is neither PNG nor JPEG. `TRANSFORMS`, `NAMES` and `TEXTURE_SAMPLING` (of the written map) are never lost.

## Implementation steps

Every task is implemented in Java 21 with Javadoc on every member, and JUnit 5 and Mockito tests that follow
`CLAUDE.md`. New classes are package-private unless stated. Temporary files in tests use `@TempDir`. Run the tests through
the `iru-gate-runner` agent (`iru-java-test` with the selector of the test class). Never commit `build-info.properties`,
`.DS_Store` or `.secrets.baseline`.

### Group 1 — Parallelizable: yes — they edit different files

- [x] **Task 1. Shared size of images** _(java)_ — implemented (ImageSize, GLTFBuffers.RangeInputStream, GLTFLoader, ImageSizeTest); validated: 5014 tests pass, Checkstyle/PMD/CPD/SpotBugs 0, new code fully covered
  - [x] Task 1.1. Rename `GLTFImageSize.java` to `ImageSize.java` with `static int[] read(ImageInputStream input)`, and move its
    `RangeInputStream` to `GLTFBuffers.java`, so a ZIP entry can be used too. No change of behaviour in `GLTFLoader`.
  - [x] Task 1.2. Rename its test to `ImageSizeTest` and add the read from a plain `InputStream`.
- [x] **Task 2. `ThreeMFFormat`, `ThreeMFUnit` and `ThreeMFModel`** _(java)_ — implemented, tests added; validated: 5014 tests pass, Checkstyle/PMD/CPD/SpotBugs 0, ThreeMF* classes 100% line/branch.
  - [x] Task 2.1. Public enum `ThreeMFUnit`: `MICRON`, `MILLIMETER`, `CENTIMETER`, `INCH`, `FOOT`, `METER`, with the name used in the
    file and a package-private lookup by that name.
  - [x] Task 2.2. `ThreeMFFormat.java`: every constant used by reader and writer (namespaces, relationship and content types, names of
    parts, elements and attributes).
  - [x] Task 2.3. `ThreeMFModel.java`: records with the structure of a file and the positions of its staged data, never the data:
    `ObjectKey(part, id)`, `MeshData`, `Component`, `Item`, `BaseMaterial`, `TextureResource`. Transforms are `double[16]`, column-major.
    `static double[] parseTransform(String)` checks 12 finite values.
  - [x] Task 2.4. `ThreeMFUnitTest` and `ThreeMFModelTest`.

### Group 2 — Parallelizable: yes — they create different classes and share only those of Group 1

- [x] **Task 3. `ThreeMFChunkWriter`** _(java)_ — implemented (ThreeMFChunkWriter, ThreeMFChunkWriterTest); validated: 5114 tests pass, ChunkWriter 99.5% line / 95.7% branch, Checkstyle/PMD/CPD/SpotBugs 0
  - [x] Task 3.1. `ThreeMFChunkWriter.java` writes the XML of the model in UTF-8 through a buffer, without `String` for each line:
    `begin(ThreeMFUnit)`, `Set<GeometryFeature> writeChunk(DataChunk)`, `end()` (assembly and build). Each chunk writes first the
    resources it needs, because 3MF forbids references to later ones. Only identifiers, names and transforms stay in memory.
  - [x] Task 3.2. Joins equal positions with a map of primitive arrays (`-0.0` equals `0.0`), drops triangles that repeat a vertex, and
    skips a chunk without triangles left.
  - [x] Task 3.3. Properties and lost features as in the mapping. Base materials and textures are stored once by content. Images are registered
    before with their part name.
  - [x] Task 3.4. Escapes names, and replaces characters that XML 1.0 forbids (also unpaired surrogates).
  - [x] Task 3.5. `ThreeMFChunkWriterTest`: every row of the mapping and every reason of a lost feature; transforms (affine,
    reflection, perspective, degenerate); names with quotes, `&`, control characters and emoji; non-finite values; no chunks, one
    and several; output parsed with a namespace-aware XML parser.
- [x] **Task 4. `ThreeMFPackage`** _(java)_ — implemented, tests added; validated: 23 tests, 96.9% line / 94.2% branch, quality 0
  - [x] Task 4.1. `ThreeMFPackage.java` over `ZipFile`: finds the model through `_rels/.rels`, opens parts by name (absolute or relative to
    the part that refers to them, ignoring case, percent-decoded) and gives their size. Missing parts and corrupted files are a
    `LoaderException`.
  - [x] Task 4.2. `static XMLStreamReader newXmlReader(InputStream)` with DTD and external entities disabled; a DTD is an error.
  - [x] Task 4.3. `static boolean isThreeMF(File)`: ZIP signature and a relationship of the 3D model type. It never throws for another ZIP.
  - [x] Task 4.4. `ThreeMFPackageTest`: other names of the model part, missing relationships, truncated ZIP, plain ZIP, DTD and external
    entity.
- [x] **Task 5. `ThreeMFScene`** _(java)_ — implemented (ThreeMFScene, ThreeMFSceneTest, GLTFScene.multiply made package-private); validated: 17 tests, 100% line / 97.9% branch, quality 0
  - [x] Task 5.1. Iterates the meshes of the build items depth first with their global matrix and name (that of the object, or of the
    closest parent with one). It is lazy and does not recurse: nested components can describe an exponential number of instances,
    so they are never put in a list. Without items, the objects that no other refers to are returned once.
  - [x] Task 5.2. Total of triangles for the progress, computed once for each object as `double`. Cycles and references to missing objects are a
    `LoaderException`.
  - [x] Task 5.3. Use `Matrix` of irurueta-algebra as `GLTFScene` does; share its product of matrices instead of copying it.
  - [x] Task 5.4. `ThreeMFSceneTest`: order of the transforms, repeated objects, references to other parts, cycles, a chain of 10000
    levels, and 40 levels of doubled components whose first instances are returned at once.

### Group 3 — Parallelizable: yes — Task 6 uses Task 3 and Task 7 uses Task 4, in different files

- [x] **Task 6. `ThreeMFWriter`** _(java)_ — implemented (ThreeMFWriter, WriterHooks shared with GLTFWriter, ThreeMFWriterTest); 25 tests pass, Checkstyle/PMD/CPD/SpotBugs 0; validated: 5204 tests pass, 98.7% line / 93.3% branch, quality 0
  - [x] Task 6.1. Public class `ThreeMFWriter extends GeometryWriter` with the four constructors of `GLTFWriter`, `getFile`, `isReady`,
    `DEFAULT_UNIT`, `getUnit` and `setUnit` (`LockedException`; `null` is an `IllegalArgumentException`).
  - [x] Task 6.2. `ZipOutputStream` over `GeometryOutput`: images when they arrive (PNG or JPEG by signature, unique names, each image
    once), then `3D/3dmodel.model`, its relationships, `_rels/.rels` and `[Content_Types].xml`. ZIP64 is left to the JDK. Entries have a fixed
    date, so equal meshes give equal files.
  - [x] Task 6.3. Hooks `defaultMaterialLoader`, `defaultTextureFile` and `defaultReceivedTextureFile` as in `GLTFWriter`. Move what is
    equal to a shared place instead of copying it (CPD must stay at 0).
  - [x] Task 6.4. Never write over the file of the loader. After a failure the output file and temporary textures are deleted; a
    stream of the caller is never closed.
  - [x] Task 6.5. `ThreeMFWriterTest`: from PLY, OBJ with textures, STL, binary, JSON and glTF sources; units; strict mode; stream
    output; empty mesh; failure that unlocks and deletes; two writes with equal bytes.
- [x] **Task 7. `ThreeMFModelReader`** _(java)_ — implemented (ThreeMFModelReader, ThreeMFStagedModel, ThreeMFXml, ThreeMFPropertyReader, ThreeMFTriangleBlocks, ThreeMFModelReaderTest: 65 tests pass, ThreeMFXml 89.0% line / 87.5% branch, others 98-100% line, Checkstyle/PMD/CPD/SpotBugs 0); validated: 5204 tests pass, quality 0
  - [x] Task 7.1. Reads the model and the parts it refers to with StAX, each once, and stages the data with `ChunkStaging`: positions
    (3 `float`), colours (4 bytes), texture coordinates (2 `float`), multiproperties, and triangles (3 vertices and 3 properties, `int`).
    Nothing that grows with the mesh stays in the heap.
  - [x] Task 7.2. Triangles are distributed by material while reading: each material, texture, colours without material, or no property has a
    block that is staged when full, and a list of the positions of its blocks. The memory of all the blocks has a fixed
    limit, shared by the materials of the mesh. No pass over all the triangles for each material.
  - [x] Task 7.3. Rules: `pid` of the triangle or of the object; `p2` and `p3` default to `p1`; a base material uses `p1`. Multiproperties
    give the base material, the first texture and the first colours; other layers are ignored and reported through
    `getRepairedFeatures`. Composite materials use the first of their base materials.
  - [x] Task 7.4. `requiredextensions`: materials, production and triangle sets are accepted; any other is a `LoaderException` with its
    name and namespace. Elements of other namespaces are skipped.
  - [x] Task 7.5. Errors with the line of the file: an index out of range, a value that is not finite, a repeated identifier, a missing
    resource, an unknown unit and malformed XML.
  - [x] Task 7.6. `ThreeMFModelReaderTest`: literal models for each rule and error, UTF-16 text, other prefixes of namespaces, and 1000
    materials interleaved.

### Group 4 — Parallelizable: yes (one task)

- [x] **Task 8. `ThreeMFChunkBuilder`** _(java)_ — implemented (ThreeMFChunkBuilder, ThreeMFChunkBuilderTest: 17 tests pass); validated: 5221 tests pass, ThreeMFChunkBuilder 96.6% line / 90.3% branch, Checkstyle/PMD/CPD/SpotBugs 0; ATTR_MATIDS renamed ATTR_MATID="matid"
  - [x] Task 8.1. Builds the chunks of a mesh and a material from the staged data, up to `maxVerticesInChunk`. A vertex of the chunk
    is a pair of position and property, kept in a map of primitive arrays. Positions and properties are read sorted and by
    windows, as `ChunkSplitter` does, so random order is not quadratic. Share that code where it fits. It sets the bounding box.
  - [x] Task 8.2. Materials: diffuse colour and transparency of the base material, and diffuse map with wrap modes. The same `Material`
    instance is shared by its chunks. Colours have 4 components only if any is not opaque.
  - [x] Task 8.3. `ThreeMFChunkBuilderTest`: limits of 3 vertices and more, a vertex with several colours, textures, multiproperties, and
    faces in random order equal to the same faces in order.

### Group 5 — Parallelizable: no — Task 10 uses the loader of Task 9

- [x] **Task 9. `ThreeMFLoader` and detection of the format** _(java)_ — implemented (ThreeMFLoader, ThreeMFLoaderListener, GeometryFormat.THREE_MF, GeometryLoader, GeometryFormatDetector, ThreeMFLoaderTest and format tests); validated: 5255 tests pass, ThreeMFLoader 96.8% line / 94.7% branch, Checkstyle/PMD/CPD/SpotBugs 0 (GLTFLoader.transformOf made package-private and shared)
  - [x] Task 9.1. Public class `ThreeMFLoader extends GeometryLoader` with the four constructors of `GLTFLoader`, and `getUnit()` (`null`
    before loading). Add `GeometryFormat.THREE_MF` at the end, its case in `GeometryLoader.create`, and the detection by
    content (before STL) and by `.3mf`.
  - [x] Task 9.2. Public interface `ThreeMFLoaderListener extends GeometryLoaderListener` with `onTextureReceived` and
    `onTextureDataAvailable`, like `GLTFLoaderListener`. Each image used is delivered once. A missing image is not delivered.
  - [x] Task 9.3. `load()` reads the structure and stages the data, and each `next()` returns a chunk with its transform applied. Progress
    covers both phases, from the bytes read and the triangles returned, and never goes back.
  - [x] Task 9.4. The ZIP and temporary files are released at the end, on failure, in `close()` and in `abandonLoading()`. `load()` works
    again afterwards.
  - [x] Task 9.5. `ThreeMFLoaderTest` (life cycle, locks, textures with and without listener, what `ThreeMFWriter` writes is read back
    equal, reflection, no temporary files left), `GeometryFormatTest`, `GeometryFormatDetectorTest` and `GeometryLoaderTest`.
- [x] **Task 10. 3MF as the source of every writer** _(java)_ — implemented (GeometryWriter.Listeners, GeometryWriterTest, ThreeMFWriterTest); validated: GeometryWriter 100% line / 98.7% branch, quality 0
  - [x] Task 10.1. `GeometryWriter.Listeners` also implements `ThreeMFLoaderListener`, sharing the code of the glTF callbacks, so textures
    keep the name of their part.
  - [x] Task 10.2. Tests in `GeometryWriterTest` and `ThreeMFWriterTest`: 3MF to each format, and 3MF to 3MF with equal data.

### Group 6 — Parallelizable: yes (one task)

- [x] **Task 11. Conversion matrix** _(java)_ — FormatConversionTest only (THREE_MF source and target, 10x10 EXPECTED_LOST checked against ThreeMFWriter, round trip test); validated: 5298 tests pass, test-only change, Checkstyle (main and test)/PMD/CPD/SpotBugs 0, detect-secrets clean
  - [x] Task 11.1. In `FormatConversionTest` add the source and the target `THREE_MF` at the end, with their cells in `EXPECTED_LOST`, and
    include 3MF in `loadablePairs` and `fixtureConversions`.
  - [x] Task 11.2. Test binary v3 → 3MF → binary v3: equal data, except what the mapping of this plan says.

### Group 7 — Parallelizable: no — fixes of Tasks 12 and 13 can touch the same classes

- [x] **Task 12. Check with external tools** _(java)_ — everything in the scratchpad; nothing is committed except fixes and their
  tests. Record versions and results here.
  - [x] Task 12.1. Load every file of `examples/` of the samples. Core, materials and production must load with the counts, bounding boxes
    and colours that `lib3mf` gives. Slices load their meshes. Beam lattices fail with the clear error. — 30 files: all core, production, slices and 5 materials files match lib3mf (triangles, bbox, unit, colours); beam lattices fail with 'required extension b not supported'; `multiprop-opaque` loads after fix 1; `multiprop-metallic` and `multiprop-translucent` fail as malformed XML (unbound `ms:` prefix; lib3mf fails too).
  - [x] Task 12.2. Load the `MustPass` files of the same three parts of `validation tests/`. List the `MustFail` ones that load: the loader is not
    a validator, so only crashes, hangs and wrong data are fixed. — the official MustPass/MustFail folders only hold `empty.txt`; the files used are in `_archive/3mf-Verify`: 9 of 11 MUSTPASS load; the 2 others (`3.4.2`, `3.4.3a`) have a multiproperties layer that is a texture2d, invalid for lib3mf too, and fail with a clear error; 15 of 38 MUSTFAIL load (not a validator), no crash or hang.
  - [x] Task 12.3. Write 3MF files from every source of `FormatConversionTest` and its fixtures, and read them with `lib3mf` in strict mode:
    no errors or warnings, and equal counts, colours, textures, unit and transforms. — 32 files written (PLY, OBJ, STL, binary, JSON, GLB, glTF with transforms and a mirror, fixtures, 3MF round trips): lib3mf strict, 0 errors and 0 warnings; counts, bbox, colours, textures and unit equal (only 24 repeated-vertex triangles dropped in `cube_gears_prod`, as documented).
  - [x] Task 12.4. Leave three of them (one object, an assembly with materials, one with a texture) in `to-open/` of the scratchpad for the
    manual check of criterion 3, and give their absolute paths to the user. — `to-open/` in the session scratchpad: `1-one-object-books.3mf`, `2-assembly-materials-multimaterial.3mf`, `3-textured-potro.3mf`.
- [x] **Task 13. Performance, API and compatibility checks** _(java)_ — done; default ZIP level changed to BEST_SPEED (ThreeMFWriter, one line); Checkstyle/PMD/CPD/SpotBugs 0; 592 related tests pass. Transcript: iru-evidence-49 folder, task13-performance.txt.
  - [x] Task 13.1. With the PLY meshes of 64M vertices of the plan of #48 (faces in order and in random order) and `-Xmx200m`: time, size and
    peak memory of writing and loading, next to binary v3 and glTF. The model part must exceed 4 GB uncompressed (ZIP64) and be read
    back with equal counts. Compare levels of compression and choose the default with these figures. Check the free disk space first. — Disk: 502 GB free, nothing scaled down. Generated 8000x8000 PLY (64M vertices, 127 968 002 triangles, 2.43 GB), ordered and permuted. `-Xmx200m`, JDK 21, macOS SSD. Heap peak = sampled used heap; RSS includes mapped files.
    | Order | Target | Write s | Output | Load s | Heap peak write / load | Chunks |
    |---|---|---|---|---|---|---|
    | ordered | binary v3 | 41.3 | 1.64 GB | 0.4 | 159 / 82 MB | 1113 |
    | ordered | glb | 38.6 | 1.64 GB | 1.7 | 158 / 94 MB | 1113 |
    | ordered | 3MF level 6 (JDK default) | 150.5 | 802 MB | 68.9 | 191 / 150 MB | 1113 |
    | ordered | 3MF level 1 (new default) | 56.1 | 907 MB | 53.6 | 191 / 136 MB | 1113 |
    | ordered | 3MF level 0 (stored deflate) | 75.8 | 8.60 GB | 70.1 | 190 / 143 MB | 1113 |
    | random | binary v3 | 86.3 | 5.38 GB | 0.8 | 186 / 111 MB | 5858 |
    | random | glTF SEPARATE | 83.8 | 5.26 GB | 6.1 | 170 / 130 MB | 5858 |
    | random | 3MF level 1 | 187.4 | 4.07 GB | 152.9 | 160 / 138 MB | 5858 |
    Model part: 8 598 753 909 B uncompressed (ordered), 20 944 018 374 B (random): ZIP64 exercised in both, and read back with 127 968 002 triangles (equal to binary v3 and glTF; vertices 72 897 112 / 383 904 006, also equal to binary v3). Chosen default: level 1 (`Deflater.BEST_SPEED`): half the time of level 6 for a file 13% larger; level 0 is not faster and is 9.5x larger. Level 9 was not measured. Not measured: 3MF with `-Xmx64m`, peak RSS beyond what `/usr/bin/time -l` gave (about 2.7 GB writing from PLY, mapped file). Files were deleted after measuring. No bug or unbounded memory found; time is linear (load of random is ~2.8x the ordered one for 3x the data).
  - [x] Task 13.2. One object with 1000 interleaved materials: time close to that of one material. — Load of 4M triangles: 1 material 2.5 s; 10: 2.7 s; 100: 5.3 s; 1000: 5.0 s; 4000: 6.9 s (heap peak 116 to 170 MB). The 2x over one material is the output (each material has its own vertices: 12M instead of 4M); time does not grow with the number of materials.
  - [x] Task 13.3. `javap -protected` against `develop`: nothing removed or changed. Output of the other writers equal to that of `develop`. — 73 public types of develop: nothing removed or changed; added types ThreeMFLoader, ThreeMFLoaderListener, ThreeMFUnit, ThreeMFWriter and member `GeometryFormat.THREE_MF`. OBJ, PLY, STL, binary, JSON, GLB, glTF SEPARATE and EMBEDDED written from 9 fixtures with develop and with the branch: 91 files byte-equal.
  - [x] Task 13.4. `git diff develop -- pom.xml docs/package.json` is empty and `mvn dependency:tree` is equal. — both empty/equal (19 lines).

### Group 8 — Parallelizable: yes (one task)

- [x] **Task 14. Documentation** — format-3mf.adoc, nav, conversion.adoc (generated from EXPECTED_LOST), index, reference (3MF memory and speed), whats-new, README, CHANGELOG, CLAUDE.md; pinned ZIP level test added; validated: 5301 tests pass, 98.82% line / 94.69% branch, quality 0, docs build and Javadoc without errors, detect-secrets: no new findings
  - [x] Task 14.1. New page `docs/modules/ROOT/pages/format-3mf.adoc` and its entry in `nav.adoc`: what is written and read, units, assembly,
    properties, textures, transforms, extensions, joined vertices, limits, what is not supported, and examples of both classes. State that
    an open mesh, or one divided in chunks, is not the closed surface that 3MF recommends for printing.
  - [x] Task 14.2. `conversion.adoc`: both tables and the rules, equal to `EXPECTED_LOST`.
  - [x] Task 14.3. `index.adoc`, `reference.adoc` (figures of Task 13), `whats-new.adoc`, `README.md` and `CHANGELOG.md`.
  - [x] Task 14.4. `CLAUDE.md`: formats, number of tests and coverage, and the table of irurueta dependencies. Build with
    `cd docs && npm run build`, and generate the Javadoc of main and tests with the command of `CLAUDE.md`, without errors.
