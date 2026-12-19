# Implementation plan — glTF 2.0 / GLB writer and reader

## Task summary

glTF 2.0 is the only 3D format that is native on the web, Android and Microsoft Office. This plan adds a `GLTFWriter` and a
`GLTFLoader` for `.gltf` and `.glb`, with no new runtime library. It is part of epic #41; #45, #46 and #54, on which it
depends, are closed.

Decided with the user:
- **No third-party model is committed.** Tests generate their files. The Khronos sample models are checked in the
  scratchpad (Task 13).
- **Blender is checked with the `bpy` Python package**, installed in a temporary environment in the scratchpad (Task 13).

- **`pom.xml` is not modified at all: no third-party library is added in any scope** (compile, runtime, test, provided or
  plugin). Everything is written with the JDK (`javax.imageio`, `java.util.Base64`), the irurueta dependencies already declared, and the
  JUnit and Mockito already used by the tests. If a task seems to need a library, stop and ask the user instead of adding it.
  The external tools of Task 13 (`gltf-validator`, three.js, `bpy`) are only installed in the scratchpad, and are never
  referenced by `pom.xml`, `src/`, `docs/package.json` or the CI workflows.

Choices made (challenge them during review):
- **Three storage modes**: one `.glb` (default), `.gltf` with `.bin` and images alongside, and `.gltf` with everything in a
  data URI. A `File` that ends in `.gltf` uses the separate mode by default; anything else, and a stream, uses `.glb`.
- **Only `.glb` needs a temporary file**, because its JSON goes before the data. The other modes stream the data and write
  the JSON metadata at the end. Metadata kept in memory grows with the number of chunks, not of vertices.
- **`.glb` cannot exceed 4 GiB** (32-bit lengths in the format). The writer fails as soon as the data exceeds it, with a
  message that recommends the separate mode. That mode starts another `.bin` before a chunk that would take the current one
  over 1 GiB, because viewers cannot load larger buffers.
- **V is flipped (`1 - v`) both ways.** The library keeps `v` as in OBJ (origin at the bottom) and glTF has it at the top. The
  scale and offset of `KHR_texture_transform` are converted too.
- **Colours from 0 to 255 are sRGB and `COLOR_0` is linear**, so they are converted and written as normalised 16-bit values,
  which keep the 256 levels exactly. Float colours are already linear and are written as `float`. If a chunk has both, the
  float ones are written and `VERTEX_COLORS` is reported as lost.
- **Phong materials are converted with `MaterialConverter.fillPbr`** on a copy, and `MATERIALS` is still reported as lost,
  because the conversion is an approximation (same criterion as `OBJWriter` with PBR).
- **Separate metallic and roughness images are reported as lost (`TEXTURES`)**, not merged: glTF needs them in one image, and
  merging would decode whole images in the heap. Images that are neither PNG nor JPEG are reported as lost too.
- **Transforms are kept in the node** when they are a translation, rotation and scale, and applied to the coordinates
  otherwise (glTF does not allow shear or perspective).
- **The reader applies the transforms** (`DataChunk.applyTransform()`), as the ticket asks, so a chunk read from glTF has no
  transform.
- **Invalid data that the specification forbids**: a non-finite position is a `LoaderException`. Normals are normalised; a zero
  or non-finite one becomes (0, 0, 1) and reports `NORMALS`. Other non-finite values become 0 and report their feature.

Not in scope: Draco, meshopt, animation, skinning, morph targets, cameras, lights, names of materials when reading
(`Material` has no name), and downloading remote images.

Source: GitHub issue #48
Base branch: develop
Evidence: not asked
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "Written files pass the Khronos glTF Validator with no errors" | Khronos `gltf-validator` run from the scratchpad over files of the three modes; rules also checked by unit tests `GLTFWriterTest` | Task 4, Task 5, Task 13 | cli |
| 2 | "[Written files] open in three.js and Blender." | three.js `GLTFLoader` and Blender `bpy` importer run from the scratchpad, comparing vertices, triangles, materials and images | Task 13 | cli |
| 3 | "The Khronos sample models (for example Box, BoxTextured, Duck, Avocado) load." | run `GLTFLoader` from the scratchpad over the sample models, comparing counts and bounding boxes | Task 10, Task 13 | cli |
| 4 | "**Writer** first (`GLTFWriter`): `.gltf` [...] and `.glb`": primitives per chunk, positions, normals, `TEXCOORD_0`, `COLOR_0`, 16 or 32-bit indices, node names, min/max, alignment | unit tests `GLTFChunkWriterTest`, `GLTFWriterTest` | Task 2, Task 4, Task 5 | text |
| 5 | "PBR metallic-roughness materials, with conversion from Phong materials when the source has no PBR"; "embedded PNG or JPEG textures" | unit tests `GLTFMaterialWriterTest`, `GLTFWriterTest` | Task 3, Task 5 | text |
| 6 | "**Reader** (`GLTFLoader`): core glTF 2.0 with `.gltf` and `.glb`, external, embedded and data-URI buffers, the node hierarchy flattened with transforms applied, and `KHR_materials_*` and `KHR_texture_transform`" | unit tests `GLTFDocumentTest`, `GLTFAccessorReaderTest`, `GLTFMaterialReaderTest`, `GLTFSceneTest`, `GLTFLoaderTest` | Task 6, Task 7, Task 8, Task 9, Task 10 | text |
| 7 | "Draco and meshopt compression [...]. The reader rejects them with a clear error." | unit test `GLTFDocumentTest` | Task 7 | text |
| 8 | "Add `GeometryFormat.GLTF`, a docs page, and the conversion matrix entries." | unit tests `GeometryFormatDetectorTest`, `GeometryLoaderTest`, `FormatConversionTest`; `cd docs && npm run build` | Task 10, Task 12, Task 15 | text |
| 9 | "No new library." (no third-party library in any scope of `pom.xml`) | `git diff develop -- pom.xml docs/package.json` is empty, and `mvn dependency:tree` is equal to that of `develop` | Task 14 | text |
| 10 | derived: very large files are read and written with bounded memory and no quadratic time (project rule) | benchmark with `-Xmx200m` and files over 2 GB | Task 14 | text |
| 11 | derived: the public API only grows | `javap -protected` against `develop` | Task 14 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Main paths are relative to
`src/main/java/com/irurueta/geometry/io/`, and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines are
all 0 (see `CLAUDE.md`).

- `GeometryWriter.runWriting` has the life cycle (locks, listener, lost features, `abandonLoading`). Its inner class
  `Listeners` receives the textures of each kind of source and calls `processTextureFile(Texture, File)`. Without a writer
  listener it gives no file for embedded textures (`textureReceived` returns `null`); `defaultTextureFile` is the hook for
  OBJ and PLY images. `writePlyTextures()` must be called after `loader.load()`.
- `OBJWriter` is the model of a writer with `File` or stream output, companion files and an `OBJWriterListener`;
  `PLYWriter` of a writer with a temporary file (`setTemporaryFolder`). `GeometryOutput` opens either output.
- `TextureOutput` gives unique names to images, copies them, never overwrites existing files, finds the images of a source
  confined to its folder (`findImage`) and knows their type by signature (`extensionOf`).
- `JsonLoader` is the model of the loader: `UNLIMITED_VERTICES` by default, `loadReleasingLockOnFailure`, textures copied
  to the file given by the listener, and oversized chunks staged in `JsonStaging` and divided by `ChunkSplitter`.
- `JsonParser(reader, start, end)` reads a range of bytes, so it can read the JSON chunk of a `.glb`. It is strict, has
  `getPosition` / `seek`, limits strings in memory to 1048576 characters, and `nextBase64(Base64Sink)` streams a string
  that is only base64 (no data URI prefix).
- `ChunkSplitter.StoredChunk` needs contiguous arrays in one reader. glTF data can be interleaved, normalised, sparse
  or in several buffers.
- `ChunkChecks.check(chunk)` validates a chunk; `GeometryFeatures.of(chunk)` lists its features; `ChunkTransformer` and
  `DataChunk.withTransformApplied()` apply a transform to a copy.
- `Material`: when the metallic and roughness maps have the same texture id, roughness is in green and metallic in
  blue, as in glTF. `Texture` has scale, offset, wrap modes and UV set.
- `AbstractFileLoader.createReader` is private. `GeometryLoader.create` has an exhaustive `switch` over `GeometryFormat`,
  so the new value and the loader must land together.
- `FormatConversionTest.EXPECTED_LOST` and `conversion.adoc` hold the same conversion matrix.

### Mapping (the specification that Tasks 2 to 12 implement)

| Library | glTF |
|---|---|
| Chunk | one node with one mesh with one primitive; the name goes in the node and the mesh. Chunks without vertices or without primitives are skipped |
| `POINTS`, `LINES`, `TRIANGLES` | `mode` 0, 1, 4 |
| Indices | `UNSIGNED_SHORT` up to 65535 vertices, `UNSIGNED_INT` over it (65535 is the restart value and cannot be an index) |
| Coordinates, normals | `POSITION` (`FLOAT`, with exact min and max), `NORMAL` (`FLOAT`, unit length) |
| Texture coordinates, second ones | `TEXCOORD_0`, `TEXCOORD_1`. Only the second set: `TEXCOORD_0` is an accessor without `bufferView` (all zeros), because sets must be consecutive |
| Colours | `COLOR_0`, `UNSIGNED_SHORT` normalised, linear, RGB or RGBA (`byteStride` 8) |
| Float colours | `COLOR_0`, `FLOAT` |
| Extra attributes | `_` + name, `FLOAT`, `SCALAR` to `VEC4`. More than 4 components: lost (`EXTRA_ATTRIBUTES`) |
| Transform | `matrix` of the node (column-major), or applied to the coordinates |
| Base colour, metallic, roughness | `pbrMetallicRoughness` |
| Emissive over 1 | `emissiveFactor` plus `KHR_materials_emissive_strength` |
| Alpha mode, cutoff, double sided, normal map, occlusion map | the same fields |
| Scale and offset of a texture | `KHR_texture_transform`: `offsetU`, `1 - scaleV - offsetV` |
| Wrap modes | `sampler`: 10497, 33071, 33648 |
| Name of an `OBJMaterial` or `ThreeDSMaterial` | `name` of the material |

Always lost: `MATERIALS` (approximated). `TEXTURES` is lost for the ambient, specular and bump maps, an alpha map that is not
the image of the base colour, metallic and roughness maps with different images, an image that is missing or is neither PNG nor
JPEG, and a map whose UV set the chunk does not have.

## Implementation steps

Every task is implemented in Java 21 with Javadoc on every member, and JUnit 5 and Mockito tests that follow
`CLAUDE.md`. New classes are package-private unless stated. Temporary files in tests use `@TempDir`. Run the tests through
the `iru-gate-runner` agent (`iru-java-test` with the selector of the test class).

### Group 1 — Parallelizable: yes — they edit different files

- [x] **Task 1. Shared pieces: data URIs, staging and readers** _(java)_ — implemented, tests added; validated in the full run: 4697 tests green, line 98.97% / branch 94.75% overall, Checkstyle main/test, PMD, CPD and SpotBugs at 0, Javadoc (main and test) with 0 errors.
  - [x] Task 1.1. Add to `JsonParser.java` `String nextDataUri(Base64Sink sink)`: if the next string starts with `data:`, it
    reads the prefix up to the comma, checks that it ends in `;base64`, decodes the rest by blocks without keeping it in memory,
    and returns the media type; any other string is an error. Reuse the loop of `nextBase64`. Add `boolean
    peekStringStartsWith(String)`, which does not consume the token.
  - [x] Task 1.2. Rename `JsonStaging` to `ChunkStaging` (and its test), because glTF uses it too. No change of behaviour.
  - [x] Task 1.3. Make `AbstractFileLoader.createReader(File)` package-private, so that external buffers are read with the same
    rules of memory mapping.
  - [x] Task 1.4. Tests in `JsonParserTest`: media types, missing `;base64`, percent characters, escapes (`\/`), a prefix that
    crosses the end of the buffer, invalid base64 and an unterminated string.
- [x] **Task 2. `GLTFFormat`, `GLTFStorageMode` and `GLTFBufferOutput`** _(java)_ — implemented, tests added; validated in the full run: 4697 tests green, line 98.97% / branch 94.75% overall, Checkstyle main/test, PMD, CPD and SpotBugs at 0, Javadoc (main and test) with 0 errors.
  - [x] Task 2.1. `GLTFFormat.java`: every constant used by writer and reader (GLB magic `0x46546C67`, version 2, chunk types
    `0x4E4F534A` and `0x004E4942`, component types, modes, buffer targets, wrap modes, JSON keys, extension names).
  - [x] Task 2.2. Public enum `GLTFStorageMode`: `GLB`, `SEPARATE`, `EMBEDDED`.
  - [x] Task 2.3. `GLTFBufferOutput.java`: little-endian output of `float`, `int` and `short` arrays by 64 KB blocks, aligned to 4
    bytes, with a `long` position. It has one implementation for each destination: the staging file of a `.glb`, the `.bin`
    files (a new one before a chunk that takes the current one over the limit; the limit is a constructor parameter for tests),
    and the base64 of a data URI. It returns buffer index, offset and length of each array.
  - [x] Task 2.4. `GLTFBufferOutputTest`: alignment, values, change of buffer, a chunk over the limit alone in its buffer, base64
    equal to `java.util.Base64`, and positions over 2^31 (counted, without writing them).
- [x] **Task 3. `GLTFMaterialWriter`** _(java)_ — implemented, tests added (`GLTFMaterialWriter.java`, `GLTFMaterialWriterTest.java`); validated in the full run: 4697 tests green, line 98.97% / branch 94.75% overall, Checkstyle main/test, PMD, CPD and SpotBugs at 0, Javadoc (main and test) with 0 errors
  - [x] Task 3.1. `GLTFMaterialWriter.java`: keeps the JSON of images, samplers, textures and materials, each stored once by
    content. `int register(Material, boolean hasUv0, boolean hasUv1)` returns the index of the material and the set of lost
    features. Images are registered before by texture key with their URI or `bufferView`.
  - [x] Task 3.2. Mapping of the table above. If the material has any Phong property or diffuse map, missing PBR fields come
    from `MaterialConverter.fillPbr` on a temporary `Material`; the material of the source is never modified. Otherwise missing
    fields are omitted (defaults of glTF). An emissive map without colour writes `emissiveFactor` `[1,1,1]`. Factors are clamped
    to 0 to 1.
  - [x] Task 3.3. `extensionsUsed` only lists the extensions that were written.
  - [x] Task 3.4. `GLTFMaterialWriterTest`: every field, defaults, Phong to PBR, source not modified, each reason of lost
    `TEXTURES`, shared metallic-roughness image, alpha map equal to the base colour image, texture transform with V flipped, every
    wrap mode, emissive over 1, deduplication, and material names with quotes.

### Group 2 — Parallelizable: yes (one task)

- [x] **Task 4. `GLTFChunkWriter`** _(java)_ — `GLTFChunkWriter.java`, `GLTFChunkWriterTest.java` (26 tests); `GLTFBufferOutput` gained `beginArray`/`append*`/`endArray` so arrays are converted by blocks; `MaterialConverter.toLinear`/`toSrgb` and `GLTFMaterialWriter.quote`/`number` are package-private; quality at 0; validated in the full run: 4697 tests green, line 98.97% / branch 94.75% overall, Checkstyle main/test, PMD, CPD and SpotBugs at 0, Javadoc (main and test) with 0 errors.
  - [x] Task 4.1. `GLTFChunkWriter.java` over a `GLTFBufferOutput` and a `GLTFMaterialWriter`: `writeChunk(DataChunk)` validates with
    `ChunkChecks.check`, writes the arrays and adds the JSON of accessors, buffer views, meshes and nodes. It returns the lost
    features. `writeDocument(OutputStream)` writes the rest of the JSON (`asset` with version and generator, scene, and only the
    arrays that are not empty, because glTF forbids empty ones).
  - [x] Task 4.2. Conversions by blocks, without copying whole arrays: flip of V, sRGB to linear (table of 256 values), normals,
    non-finite values, and exact min and max of the stored positions. Share the sRGB functions of `MaterialConverter` by making
    them package-private.
  - [x] Task 4.3. Transform: normalised by its last element; kept as `matrix` when it is affine, finite and not degenerate and the
    columns of its 3x3 block are orthogonal (tolerance as constant); omitted when it is the identity; otherwise
    `withTransformApplied()`.
  - [x] Task 4.4. `GLTFChunkWriterTest`: every row of the mapping, 65535 and 65536 vertices, points, lines, chunks without indices
    or without vertices, colours with 3 and 4 components, the 256 levels of colour read back exactly, zero and non-unit normals,
    non-finite values, transforms (rigid, scale, reflection, shear, perspective, degenerate) and an attribute of 5 components.

### Group 3 — Parallelizable: yes (one task)

- [x] **Task 5. `GLTFWriter`** _(java)_ — `GLTFWriter.java`, `GLTFWriterListener.java`, `GeometryWriter.defaultReceivedTextureFile`, `GLTFWriterTest.java`; GLTFWriter line 97.6% (284/291), branch 95.8% (158/165); validated in the full run: 4697 tests green, line 98.97% / branch 94.75% overall, Checkstyle main/test, PMD, CPD and SpotBugs at 0, Javadoc (main and test) with 0 errors.
  - [x] Task 5.1. Public class `GLTFWriter extends GeometryWriter` with the constructors of `OBJWriter` (`File` or
    `OutputStream`, with or without listener), `getFile`, `isReady`, `getStorageMode` / `setStorageMode`, and `getTemporaryFolder` /
    `setTemporaryFolder`. Setters throw `LockedException`.
  - [x] Task 5.2. Public interface `GLTFWriterListener extends GeometryWriterListener` with `OutputStream
    onBufferRequested(GLTFWriter, String name)` and `OutputStream onTextureRequested(GLTFWriter, Texture, String name)`. Writing to a
    stream in `SEPARATE` mode without this listener throws `LoaderException` before writing anything.
  - [x] Task 5.3. `GLB`: stage the data, then write header, JSON padded with spaces and data padded with zeros. Over 2^32 - 1 bytes
    throws `LoaderException` while staging. `SEPARATE`: `<name>.bin`, `<name>_1.bin`... and images through `TextureOutput`, with
    percent-encoded relative URIs; the `.gltf` is written last. `EMBEDDED`: the buffer goes first as a data URI and contains the
    images.
  - [x] Task 5.4. Images: PNG and JPEG by signature. In `GLB` and `EMBEDDED` they are copied to the buffer when they arrive,
    because the listener can delete them afterwards. Without a listener, find the `.mtl` and images next to the source as
    `OBJWriter` does.
  - [x] Task 5.5. Add to `GeometryWriter` the package-private hook `File defaultReceivedTextureFile()` (`null` by default), used by
    `Listeners.textureReceived` without a listener. `GLTFWriter` returns a temporary file, deleted once processed or on failure,
    so binary and JSON sources that embed images keep them.
  - [x] Task 5.6. Never write over the source: fail before opening the output when the `.gltf`, `.glb` or a `.bin` is the file of the
    loader. The temporary file is deleted at the end and on failure.
  - [x] Task 5.7. `GLTFWriterTest`: three modes from PLY, OBJ, STL, binary and JSON sources, checked by parsing the output with
    `JsonParser`; header and paddings of the `.glb`; lost features and strict mode; names with spaces and non-ASCII characters; empty
    mesh; failure that unlocks and leaves no temporary file; listener streams; `.glb` limit (through a package-private limit).

### Group 4 — Parallelizable: yes — they create different classes and share only `GLTFFormat`

- [x] **Task 6. `GLTFAccessorReader`** _(java)_ — GLTFAccessorReader.java and GLTFAccessorReaderTest.java; group 4 validated: 96.6% line, 87.1% branch.
  - [x] Task 6.1. Reads an accessor by blocks from a reader and an offset: every component type, normalised or not,
    `byteStride`, sparse (indices strictly increasing, merged while reading), and no `bufferView` (zeros). It gives `float` or
    `int` values into a block of the caller, so it serves both arrays in memory and staging.
  - [x] Task 6.2. Before any allocation it checks with `long` arithmetic that the data fits in the buffer view and the buffer, the
    alignment, and the type.
  - [x] Task 6.3. `GLTFAccessorReaderTest`: each type, interleaved data, sparse with and without base data, ranges out of the
    buffer, overflow of counts, and both readers (mapped and streamed).
- [x] **Task 7. `GLTFDocument`** _(java)_ — GLTFDocument.java and GLTFDocumentTest.java; group 4 validated: 98.3% line, 95.0% branch.
  - [x] Task 7.1. Parses the JSON into records (buffers, buffer views, accessors, images, samplers, textures, materials, meshes,
    nodes, scenes) in any order of keys, ignoring unknown ones. Data URIs are not decoded: only their position is kept.
    `open(reader, length)` accepts `.gltf` and `.glb` (header, version, lengths, one JSON chunk first, optional BIN chunk, unknown
    chunks skipped, zeros accepted as padding of the JSON).
  - [x] Task 7.2. Errors with a clear message: version 1 or `minVersion` over 2.0, an entry of `extensionsRequired` that is not
    supported, with its name (`KHR_draco_mesh_compression` and `EXT_meshopt_compression` say that compression is not supported),
    a Draco primitive whose accessors have no data, a meshopt fallback buffer without data, and any index out of range.
    `KHR_mesh_quantization` is supported, because Task 6 reads every component type.
  - [x] Task 7.3. `GLTFDocumentTest`: literal documents for each rule, corrupted headers, and truncated files.
- [x] **Task 8. `GLTFMaterialReader`** _(java)_ — `GLTFMaterialReader` and `GLTFMaterialReaderTest`; group 4 validated: 100% line, 97.7% branch.
  - [x] Task 8.1. Converts each material into one `Material` shared by its chunks, with the defaults of glTF set explicitly. Each map
    has its own `Texture` (its sampling can differ) whose id is the index of the image; the file name is the decoded URI of an
    external image. Metallic and roughness maps share the id. V of the scale and offset is converted back.
  - [x] Task 8.2. Extensions: `KHR_texture_transform` (a rotation cannot be held and is ignored, documented),
    `KHR_materials_emissive_strength`, `KHR_materials_unlit` (illumination of constant colour; check the value in `Illumination`),
    and `KHR_materials_pbrSpecularGlossiness` (diffuse, specular and specular coefficient). Other `KHR_materials_*` are ignored and
    documented.
  - [x] Task 8.3. `GLTFMaterialReaderTest`: defaults, every field and extension, and that what `GLTFMaterialWriter` writes is read
    back equal.
- [x] **Task 9. `GLTFScene`** _(java)_ — GLTFScene.java and GLTFSceneTest.java; group 4 validated: 95.9% line, 90.0% branch. Group 4 results: 4841 tests green, overall 98.90% line / 94.61% branch; Checkstyle main and test, PMD, CPD, SpotBugs 0; Javadoc main and test 0 errors.
  - [x] Task 9.1. Flattens the default scene (or the first one, or the root nodes when there is none) into a list of instances: mesh,
    primitive, name (node, or mesh) and global matrix. Iterative, so depth is not limited by the stack. A node reached twice or a
    cycle is an error. If there are no nodes, every mesh is returned once.
  - [x] Task 9.2. Local matrix from `matrix` or translation, rotation and scale. Use `Quaternion` of irurueta-geometry and
    `Matrix` of irurueta-algebra; state in the Javadoc the reason for anything written here.
  - [x] Task 9.3. `GLTFSceneTest`: hierarchies, instanced meshes, order, cycles, a 10000-level chain, non-unit quaternions and
    missing scene.

### Group 5 — Parallelizable: no — Task 11 uses the loader of Task 10

- [x] **Task 10. `GLTFLoader` and detection of the format** _(java)_ — GLTFLoader, GLTFLoaderListener, GLTFBuffers, GLTFImageSize, GLTFIndexExpander, GLTFPrimitiveReader, JsonHeadScanner (shared head scanning moved out of `JsonLoader`), `TextureOutput.resolveInside` (shared path check) and `GeometryFormat.GLTF`; group 5 validated: GLTFLoader 97.8% line / 96.1% branch, GLTFPrimitiveReader 99.3% / 94.4%, GLTFBuffers 97.4% / 88.9%, GLTFIndexExpander 98.8% / 94.4%, GLTFImageSize 91.4% / 83.3%, JsonHeadScanner 100% / 96.7%.
  - [x] Task 10.1. Public class `GLTFLoader extends GeometryLoader` with the four constructors of `JsonLoader` and
    `UNLIMITED_VERTICES` by default. Add `GeometryFormat.GLTF` at the end, its case in `GeometryLoader.create`, and the detection:
    the `.glb` magic; a JSON object whose `asset` has a `version` within the first 64 KB; and the extensions `.gltf` and `.glb`.
  - [x] Task 10.2. Buffers: the BIN chunk and external files are read in place with mapped readers; a data URI is decoded by blocks to
    a temporary file. External URIs are percent-decoded and must stay inside the folder of the file (share the check of
    `TextureOutput.findImage`); remote ones are an error for buffers.
  - [x] Task 10.3. Public interface `GLTFLoaderListener extends GeometryLoaderListener` with `onTextureReceived` and
    `onTextureDataAvailable`, like `JsonLoaderListener`. Every image used by a material is delivered once, wherever it is stored.
    The size is read from the header with `javax.imageio` without decoding the image, and is -1 if it is not known. A missing or
    remote image is not delivered, and the texture keeps its name.
  - [x] Task 10.4. Chunks: one for each primitive of each instance. Strips, fans and loops become triangles and lines. V is flipped,
    normalised integer colours become sRGB 0 to 255 and float ones stay linear, attributes that start with `_` lose it, and others
    (`TANGENT`, `JOINTS_n`, `WEIGHTS_n`, `TEXCOORD_2`...) are ignored. Indices are checked. Then `applyTransform()`.
  - [x] Task 10.5. A primitive over `maxVerticesInChunk` is decoded by blocks to `ChunkStaging` and divided with `ChunkSplitter`,
    also when it is a strip or a fan. Progress is the number of vertices returned over the total.
  - [x] Task 10.6. Readers and temporary files are released at the end, on failure, in `close()` and in `abandonLoading()`.
    `load()` works again afterwards.
  - [x] Task 10.7. Tests: `GLTFLoaderTest` (life cycle, locks, three kinds of buffer, textures with and without listener, every mode of
    primitive, a path outside the folder, pieces equal to those of `BinaryLoader` for the same mesh and limit, no temporary files
    left, both readers), `GeometryFormatTest`, `GeometryFormatDetectorTest` and `GeometryLoaderTest`.
- [x] **Task 11. glTF as the source of every writer** _(java)_ — `GeometryWriter.Listeners` implements `GLTFLoaderListener`; `GeometryLoader.readsFile` / `getRepairedFeatures` (package-private hooks) let writers refuse to overwrite external buffers and report repaired data as lost; group 5 validated: GeometryWriter 100% line / 98.6% branch.
  - [x] Task 11.1. `GeometryWriter.Listeners` also implements `GLTFLoaderListener`, sharing the code of the binary and JSON callbacks.
  - [x] Task 11.2. `GLTFWriter` also refuses to write over an external buffer of a glTF source.
  - [x] Task 11.3. Tests in `GeometryWriterTest` and `GLTFWriterTest`: glTF to each format, and glTF to glTF in the three modes with equal
    data.

Group 5 results: 4920 tests green, overall 98.88% line / 94.67% branch; Checkstyle main and test, PMD, CPD, SpotBugs 0; Javadoc
main and test 0 errors. Notes: (1) a sparse accessor whose indices or values are in another buffer file than its base data is
rejected (`GLTFAccessorReader` takes one reader); (2) a primitive over ~715 million vertices fails because `ChunkSplitter.StoredArray`
lengths are `int` (the same limit as the JSON loader); (3) the repaired features (invalid normals, non-finite texture coordinates,
float colours or extra attributes) are reported by `GeometryLoader.getRepairedFeatures()` (package-private) and the writer records
them as lost after loading; (4) the test constants `N_<value>` of `GLTFAccessorReaderTest` and `GLTFSceneTest` were renamed by role.

### Group 6 — Parallelizable: yes (one task)

- [x] **Task 12. Conversion matrix** _(java)_ — `FormatConversionTest` (source `GLTF` written as `.glb` from the binary v3 source, target `GLTF`, glTF in `loadablePairs` and `fixtureConversions`, round trip test for the three storage modes); fix in `GLTFChunkWriter` (VERTEX_COLORS is now reported lost when a chunk has both colour sets, as this plan says; assertion added to `GLTFChunkWriterTest`). Group 6 validated: 4960 tests green, overall 98.88% line / 94.70% branch; Checkstyle main and test, PMD, CPD, SpotBugs 0; Javadoc main and test 0 errors.
  - [x] Task 12.1. In `FormatConversionTest` add the source and the target `GLTF` at the end, with their cells in `EXPECTED_LOST`, and
    include glTF in `loadablePairs` and `fixtureConversions`.
  - [x] Task 12.2. Test binary v3 → glTF → binary v3: equal data, except what the mapping of this plan says (transform applied, one
    set of colours, V within the precision of `float`).

### Group 7 — Parallelizable: no — fixes of Tasks 13 and 14 can touch the same classes

- [x] **Task 13. Check with external tools** _(java)_ — everything in the scratchpad; nothing is committed except fixes and their
  tests. Record versions and results here.
  Setup (all in `<temporary folder>`, nothing in `pom.xml`, `src/`, `docs/package.json` or CI): `gltf-validator`
  2.0.0-dev.3.10 and `three` 0.187.0 (npm, `--ignore-scripts`, one folder each in `tools/`), `bpy` 5.3.1 (Blender 5.3.1) with Python 3.13 in a
  venv (`venv-dir/bpyenv`), Khronos glTF-Sample-Assets downloaded to `samples/` (70 MB, untrusted data, not committed). Throwaway Java harness
  (`scripts/java/...`, compiled with `target/classes` and `target/test-classes`; calls the private `createSource`, `createRichV3`, `openSource` and
  `listener` of `FormatConversionTest` by reflection) writes 13 sources x 3 storage modes = 39 files: the 9 `Source` values of the matrix
  (OBJ, PLY, ASCII STL, binary STL, binary v3, binary v2, JSON v2, JSON v1, glTF), `createRichV3` (several chunks, 32-bit indices, two materials) and
  the 3 `Fixture`s (potro.obj with 5 JPEG textures, pilarLittleEndian.ply with 576841 vertices and 1002272 triangles, pitcher-bin.stl).
  - [x] Task 13.1. Khronos `gltf-validator` (npm) over the files written from every fixture and source of `FormatConversionTest` in the
    three modes: 0 errors. Explain each kind of warning.
    Result: 39 files, **0 errors, 0 warnings**. Found one warning on the glTF-to-glTF files (`MATERIAL_ALPHA_CUTOFF_INVALID_MODE`: the
    reader always gives the default cutoff 0.5 and the writer wrote it with `BLEND`): **fixed** in `GLTFMaterialWriter` (cutoff only with `MASK`),
    regression test `GLTFMaterialWriterTest.register_whenAlphaCutoffAccompaniesBlendOrNoMode_omitsAlphaCutoff`. Only informational messages remain:
    `UNUSED_OBJECT` on `TEXCOORD_0` / `TEXCOORD_1` (data kept for chunks whose material has no texture, the mapping keeps all data; the images of
    the binary v3 / v2 / JSON sources are 16 zero bytes, not images, so they are reported lost and not written).
  - [x] Task 13.2. three.js `GLTFLoader`: load the same files and compare vertices, triangles, materials and images.
    Result: 39 of 39 load (node, `GLTFLoader.parse`, with shims for `document`/`fetch` that also decode the PNG/JPEG header of every image,
    so images are really read). Vertices, triangles, lines, points, number of images (and their sizes: 2x2, 5 x 1024x1024 for potro) and
    bounding boxes are equal to the values read back by `GLTFLoader` of this library and to the validator and Blender.
  - [x] Task 13.3. Blender: `bpy` in a temporary Python environment; import the same files without a window and compare the same
    values. If the package cannot be installed, say so here and leave the criterion as not verified.
    Result: `bpy` 5.3.1 installed (wheel for Python 3.13) and `bpy.ops.import_scene.gltf` imported 39 of 39 (`FINISHED`). Vertices, triangles,
    edges, points, images and bounding boxes (converted back from Z-up) are equal to three.js for 36 files. The 3 differences are the `rich` file in
    the three modes and are not writer bugs: the fixture `wide` chunk of `BinaryV3TestFileBuilder` stores its 66000 indices as 16 bits (they wrap
    at 65536), so 464 vertices are unreferenced and Blender drops them (65546 vertices instead of 66000); the bounding box of the source is before
    applying the translation that the reader applies. Blender creates one material per primitive without material when it has `COLOR_0`.
  - [x] Task 13.4. `GLTFLoader` over Box, BoxTextured, Duck and Avocado of `KhronosGroup/glTF-Sample-Assets` in all their variants that
    are not compressed, plus models with sparse accessors, interleaved data and texture transform. Compare counts and bounding boxes
    with the validator. Check that the Draco variants fail with the clear error.
    Result: 42 files of 15 models (Box, BoxTextured, Duck, Avocado, WaterBottle, DamagedHelmet, SimpleSparseAccessor, BoxInterleaved,
    TextureTransformTest, TextureTransformMultiTest, MultiUVTest, BoxVertexColors, EmissiveStrengthTest, MeshPrimitiveModes, TriangleWithoutIndices) in
    `glTF`, `glTF-Binary`, `glTF-Embedded` and `glTF-Quantized`: all 38 non-Draco files load without errors, with the same vertices, triangles
    and bounding box as three.js and Blender, and the same counts as the validator (0 errors in all; the 5 messages `BUFFER_VIEW_TARGET_MISSING` hints,
    `MESH_PRIMITIVE_GENERATED_TANGENT_SPACE` and `UNUSED_MESH_TANGENT` belong to the sample assets). Three differences, all explained:
    `TextureTransformTest` 48 vertices / 24 triangles (12 nodes, equal to three.js and Blender) against 36 / 18 of the validator, which counts each mesh
    once although 3 meshes are used by several nodes; `MeshPrimitiveModes` has 19 lines for this library (6 `LINES` + 7 `LINE_LOOP` + 6 `LINE_STRIP`,
    checked by hand from the accessors) against 6 of three.js, which only counts `LineSegments`; Blender has 48 vertices because the
    `TRIANGLE_STRIP` leaves one vertex unreferenced. The 4 Draco variants (Box, Duck, Avocado, WaterBottle) fail with `LoaderException: The file
    requires Draco compressed data: KHR_draco_mesh_compression compression is not supported`. `SimpleSparseAccessor` (sparse), `BoxInterleaved`
    (interleaved) and `TextureTransformTest` / `TextureTransformMultiTest` (`KHR_texture_transform`) load correctly.
  - Quality after the fix: `mvn clean install -P '!extras'` 4961 tests, 0 failures; Checkstyle main 0, Checkstyle test 0, PMD 0, CPD 0, SpotBugs 0;
    Javadoc of main and tests without errors.
- [x] **Task 14. Performance, API and compatibility checks** _(java)_ — nothing in `src/main` needed a fix; no code was changed.
  Setup (scratchpad `<temporary folder>`, nothing in the repo): throwaway harness `scripts/java/.../Bench.java`
  (generates a PLY grid mesh of W x H vertices, writes it with `GLTFWriter` / `BinaryWriter` v3, loads it back counting vertices and triangles,
  samples the heap every 20 ms), launched with `-Xmx200m` unless noted. Two source meshes of 8000 x 8000 vertices (64M vertices, 128M triangles,
  PLY little endian, **2.43 GB** each): `default` order (faces row by row) and `random` order (faces permuted with a linear congruential
  bijection, so every chunk refers to vertices scattered over the whole file). Time is wall time of the whole run on one machine; the peak is the
  maximum of `totalMemory - freeMemory` (it saturates near `-Xmx` because the JVM does not collect until it needs to, so it is an upper bound;
  the real bound is shown by the runs that work with a small `-Xmx`).
  - [x] Task 14.1. Results (write = source PLY to the target; load = read back the target with the library; chunk limit 65535 = default):

    | Order / chunk limit | Target | Write time | Output | Load time | Chunks |
    |---|---|---|---|---|---|
    | default / 65535 | binary v3 | 40.6 s | 1.64 GB | 0.6 s | 1113 |
    | default / 65535 | glTF GLB | 46.6 s | 1.64 GB | 4.0 s | 1113 |
    | default / 65535 | glTF SEPARATE | 41.1 s | 1.64 GB (`.bin` 1 073 547 608 B + 569 039 096 B + `.gltf` 0.5 MB) | 4.0 s | 1113 |
    | default / 65535 | glTF EMBEDDED | 42.7 s | 2.19 GB | 9.1 s | 1113 |
    | random / 65535 | binary v3 | 123 s | 5.38 GB | 6.0 s | 5858 |
    | random / 65535 | glTF GLB | fails after about 2 min with `LoaderException: A GLB file cannot exceed 4 GiB: use GLTFStorageMode.SEPARATE for this mesh`; the partial file is deleted | - | - | - |
    | random / 65535 | glTF SEPARATE | 131 s | 5.38 GB in 6 `.bin` (5 of 1 073 465 640 B) | 12.8 s | 5858 |
    | random / 65535 | glTF EMBEDDED | 146 s | 7.17 GB | 49.4 s | 5858 |
    | default / 200000 | binary v3 | 76.5 s | 2.33 GB | 1.0 s | 334 |
    | default / 200000 | glTF GLB | 87.1 s | 2.34 GB (a GLB over 2 GB works) | 7.2 s | 334 |
    | default / 200000 | glTF SEPARATE | 80.5 s | 2.34 GB | 7.8 s | 334 |
    | default / 200000 | glTF EMBEDDED | 68.6 s | 3.11 GB | 18.2 s | 334 |
    | random / 200000 | binary v3 | 172 s | 6.14 GB | 5.9 s | 1920 |
    | random / 200000 | glTF GLB | fails with the same 4 GiB error | - | - | - |
    | random / 200000 | glTF SEPARATE | 187 s | 6.14 GB | 14.5 s | 1920 |
    | random / 200000 | glTF EMBEDDED | 348 s | 8.19 GB | 66.3 s | 1920 |

    All the files that were written load back with the same vertices (72 898 224 / 66 664 666 / 383 904 006 counting the vertices repeated in
    several chunks, equal to binary v3) and 127 968 002 triangles (the 2 x 7999 x 7999 of the mesh, equal to binary v3). Peak heap (sampled) with `-Xmx200m`: 160-200 MB writing (the binary v3 writer: 160-200 MB too, so
    the same), 90-125 MB loading; the loading of glTF peaks at the same level as binary v3 (22-117 MB). Memory is bounded: the 2.43 GB
    mesh written to `.glb` with `-Xmx64m` takes 61 s (binary v3 with `-Xmx64m` 58 s) and is read back with `-Xmx64m` in 3.8 s. Compared with
    binary v3: the writing of GLB and SEPARATE takes 0.95-1.15x the time, EMBEDDED up to 2x (348 s against 172 s for the 8.19 GB file, which is the
    base64 copy of the staging file), the output of GLB and SEPARATE has the same size (within 0.1 %), and the loading is 2-12x slower
    (the glTF reader expands the indices and converts each accessor, which was not profiled further) (still linear: 4 s for 128 M triangles,
    never quadratic, proportional to the file size in both orders).
    A limit of 1 000 000 vertices per chunk does not fit `-Xmx200m` for any writer: the source `PLYLoader` (not part of this change) runs out
    of memory in `increaseIndicesArraySize` for binary v3 as well, because a chunk lives in the heap; with `-Xmx700m` it works (glb 72.8 s,
    binary v3 79 s, both 2.31 GB, loaded in 3.4 s with a peak of 232 MB).
    Error over 4 GiB in `.glb`: checked for real (not simulated) with the two random meshes above, whose `.glb` would be 5.38 and 6.14 GB:
    `LoaderException` with the message above, the partial `.glb` is deleted, SEPARATE and EMBEDDED work for the same meshes. The unit tests
    `GLTFWriterTest` already check the same path with a small `setMaxGlbLength`. Change of `.bin` at 1 GiB: SEPARATE with 2 `.bin`
    (1 073 547 608 B + 569 039 096 B) for the 1.64 GB mesh and 6 `.bin` for the 5.38 GB one; the `.gltf` lists all the buffers and loads.
    Nothing was clearly slow or unbounded in `src/main`, so no code or test was changed.
  - [x] Task 14.2. `javap -protected` of every class of `develop` (built in a scratchpad `git worktree` of the local `develop`, removed afterwards)
    against the classes of this branch (471 classes against 392): **no public or protected class or member removed or changed**. Differences:
    new classes (the GLTF ones and `ChunkStaging`), `GeometryFormat.GLTF` added as the last constant (the ordinals of the other constants are
    kept), and changes only in package-private types (`JsonStaging` renamed to `ChunkStaging` in the parameter of `readChunk` of the
    package-private `JsonGeometryReader` and `AbstractJsonGeometryReader`; `GeometryWriter.Listeners` implements `GLTFLoaderListener`).
    Files of the other writers: a harness compiled against `develop` and run with both class folders wrote 22 fixtures (OBJ x 8, PLY x 10,
    STL x 4) with OBJ, PLY (ASCII, little and big endian), STL (ASCII, binary), binary v3 and v2 and JSON v2 (plain and base64) and v1, plus the
    20 binary and JSON outputs of 4 of them written again to every format: 462 conversions, **the SHA-256 of every output file (including
    `.mtl`) and the lost features are identical** to those of `develop` and none fails.
  - [x] Task 14.3. `git diff develop -- pom.xml docs/package.json` is empty (0 bytes; the files are not modified either);
    `mvn dependency:tree -P '!extras'` is identical to that of `develop` (diff of both, 19 lines, no difference); the files that are new in
    `src/main` (GLTF*, `ChunkStaging`, `JsonHeadScanner`) only import `java.io`, `java.nio`, `java.util`, `javax.imageio` and
    `com.irurueta.algebra` / `com.irurueta.geometry`.
  - State after Task 14: no source file changed. `mvn clean install -P '!extras'`: 4961 tests, 0 failures. Checkstyle, PMD, CPD, SpotBugs and
    Javadoc were not run again because nothing in `src` changed since Task 13 (0 findings there).

### Group 8 — Parallelizable: yes (one task)

- [x] **Task 15. Documentation** — run `/iru-update-docs` for the Antora pages _(done: format-gltf.adoc, nav, conversion, index, reference, whats-new, README, CHANGELOG, CLAUDE.md; docs build OK; Javadoc main and test 0 errors; 4961 tests, 98.88% line / 94.71% branch)_
  - [x] Task 15.1. New page `docs/modules/ROOT/pages/format-gltf.adoc` and its entry in `nav.adoc`: what is written and read, storage
    modes, sizes and limits, textures, materials and extensions, colours, V, transforms, what is not supported, and examples of both
    classes.
  - [x] Task 15.2. `conversion.adoc`: both tables and the rules, equal to `EXPECTED_LOST`.
  - [x] Task 15.3. `index.adoc` (state that V has its origin at the bottom), `reference.adoc` (figures of Task 14), `whats-new.adoc`,
    `README.md` and `CHANGELOG.md`.
  - [x] Task 15.4. `CLAUDE.md`: formats, number of tests and coverage, and the table of irurueta dependencies. Build with
    `cd docs && npm run build`, and generate the Javadoc of main and tests with the command of `CLAUDE.md`, without errors.
