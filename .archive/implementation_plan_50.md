# Implementation plan — USD/USDZ export (USDA and USDC) and USDA reader

## Task summary

USDZ is the only format that Apple's AR stack takes directly (AR Quick Look, RealityKit, Reality Composer, Preview). This plan
adds `USDZWriter`, which writes a USD layer as text (USDA) or as crate binary (USDC), inside a USDZ package or as a plain file,
and `USDZLoader`, which reads back the USDA subset that the writer produces. Only the JDK is used. It is part of epic #41; #46,
on which it depends, is closed.

Decided with the user:
- **The USDA reader is included**, for the subset written here (plain `.usda`, and USDZ whose root layer is USDA). A USDC reader,
  animation and skinning are not planned.
- **Points and lines are written**: chunks of points as `Points` prims and chunks of lines as linear `BasisCurves` prims.
- **Downloads allowed, only to the session scratchpad, never committed**: the OpenUSD sources, `usd-core` (PyPI) and Blender.
- **Evidence**: CLI transcripts and text on the pull request, plus screenshots, from online viewers if possible.

Choices made (challenge them during review):
- **Names.** Public types: `USDZWriter`, `USDZWriterListener`, `USDZLoader`, `USDZLoaderListener`, `USDLayerEncoding` (`USDA`, `USDC`)
  and `USDUpAxis` (`Y`, `Z`). Package-private helpers start with `USD`, `USDA`, `USDC` or `USDZ` by what they handle.
- **Two options instead of one storage mode**: `setLayerEncoding` and `setPackaged`. Defaults come from the file name: `.usdz` is a
  package with USDC, `.usda` a plain text layer, `.usdc` and `.usd` a plain crate layer, and a stream is a package with USDC.
- **One description of the scene, two encoders.** `USDChunkWriter` and `USDMaterialWriter` write through the abstract
  `USDLayerWriter`, implemented by `USDALayerWriter` and `USDCLayerWriter`, so both encodings always hold the same prims.
- **Own ZIP writer.** `ZipOutputStream` cannot guarantee stored entries with data aligned to 64 bytes. OpenUSD's `zipFile.cpp`
  has no ZIP64, so **a package is limited to 4 GiB and 65535 files**: over that, writing fails with a clear error before the
  output is produced, and the documentation points to a plain `.usdc`, which has no limit.
- **The layer and the images are staged in temporary files**, as GLB does: the layer must be the first file of the package, its
  CRC must be known before its data, and the crate header is completed at the end.
- **USDC version 0.8.0**, what OpenUSD writes by default and what `usdcat` of this Mac writes. Structural sections use integer
  coding and LZ4 blocks made only of literals. Arrays of floats are written raw. `faceVertexCounts` and `curveVertexCounts` are
  written compressed (they are constant); Task 15 decides with figures whether `faceVertexIndices` is.
- **Units and up axis are only declared**, as `ThreeMFWriter.setUnit` does: `metersPerUnit` is 1 and `upAxis` is `Y` by default
  (what AR Quick Look expects). Coordinates are never scaled or rotated.
- **Materials are children of the root prim**, written before the first chunk that uses them, so the text layer is streamed.
- **Phong materials are converted** with `MaterialConverter.fillPbr`, and `MATERIALS` is reported as lost, as `GLTFMaterialWriter` does.
- **Vertex colours without a base colour texture** get a material whose `diffuseColor` reads `displayColor`.
- **Width of points and lines**: one option, `setWidth(float)`, in units of the scene, with a documented default.
- **The reader fails with a clear error** on what the writer never writes: USDC layers, `faceVarying` or `uniform` primvars, indexed
  primvars, faces that are not triangles, references, payloads, variants, time samples, non-linear curves and transform
  operations other than `xformOp:transform`. Reading those is a follow-up issue to propose at the end.
- **USDC is checked in CI without external tools**: a test helper decodes what the writer wrote, and three small golden files,
  verified once with `usdcat` and `usd-core`, are compared byte by byte.
- **No change in `pom.xml`**, and no third-party file is committed.

Not in scope: a USDC reader, general USD reading, animation, skinning, cameras, lights, subdivision surfaces, `GeomSubset`,
variants, composition arcs, a real LZ4 compressor, ZIP64 packages, and names of materials when reading.

Source: GitHub issue #50
Base branch: develop
Evidence: cli,text,screenshot; target: pr
Evidence captures: evidence-50
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "Written files pass `usdchecker --arkit` (from Apple's USDZ tools or OpenUSD)." | `/usr/bin/usdchecker --arkit --strict` (Apple USD Tools 0.25.11) and `usd-core`, over files written from every source, both encodings, packaged and plain | Task 14 | cli |
| 2 | "Written files open in AR Quick Look and in Blender." | Blender headless import with counts compared; `qlmanage -t` and `usdrecord` renders on macOS; manual: open the files of `to-open/` in AR Quick Look on an iPhone or iPad | Task 14 | screenshot |
| 3 | "`USDZWriter`: a USDZ package as the specification defines it (an uncompressed ZIP with every file aligned to 64 bytes)" | unit tests `USDZPackageWriterTest`, `USDZWriterTest` | Task 2, Task 9 | text |
| 4 | "a USD layer with `Mesh` prims per chunk, `points`, `normals`, `primvars:st`, `primvars:displayColor`, `faceVertexCounts` and `faceVertexIndices`" | unit tests `USDChunkWriterTest`, `USDALayerWriterTest`, `USDCLayerWriterTest` | Task 4, Task 5, Task 7 | text |
| 5 | "`UsdPreviewSurface` materials (base colour, metallic, roughness, normal, emissive, occlusion) with PNG or JPEG textures" | unit tests `USDMaterialWriterTest`, `USDZWriterTest` | Task 6, Task 9 | text |
| 6 | "`metersPerUnit` and `upAxis` metadata" | unit tests `USDUpAxisTest`, `USDZWriterTest` | Task 1, Task 9 | text |
| 7 | "Support both layer encodings (decided in #41), selected by an option on the writer" | unit test `USDZWriterTest`; `usdcat` gives the same text for both encodings | Task 4, Task 5, Task 9, Task 14 | cli |
| 8 | "Check whether AR Quick Look and RealityKit open a USDZ whose root layer is USDA, and document the result." | `usdchecker --arkit` and `qlmanage -t` on macOS; manual on iOS; result written in `format-usdz.adoc` | Task 14, Task 16 | screenshot |
| 9 | "LZ4 needs no library [...] If a part cannot be written without a library, record it in this issue." | unit test `USDCCompressionTest`; any such part is recorded in Task 14 and in the pull request | Task 3, Task 5, Task 14 | text |
| 10 | "Also allow writing a plain `.usda` or `.usdc` file without the ZIP package." | unit test `USDZWriterTest` | Task 9 | text |
| 11 | "Optional: a USDA reader for the subset written here (`Mesh`, `UsdPreviewSurface`)." (included by decision of the user) | unit tests `USDATokenizerTest`, `USDAParserTest`, `USDASceneReaderTest`, `USDZLoaderTest`, `GeometryWriterTest` | Task 8, Task 10, Task 11, Task 12 | text |
| 12 | "Add `GeometryFormat.USDZ`, a docs page, and the conversion matrix entries." | unit tests `GeometryFormatTest`, `GeometryFormatDetectorTest`, `GeometryLoaderTest`, `FormatConversionTest`; `cd docs && npm run build` | Task 11, Task 13, Task 16 | text |
| 13 | derived: points and lines are written as `Points` and `BasisCurves` prims (decision of the user) | unit test `USDChunkWriterTest`; `usdchecker --arkit` | Task 7, Task 14 | text |
| 14 | derived: very large files are written and read with bounded memory and no quadratic time (project rule) | benchmark with `-Xmx200m` and a layer over 4 GB | Task 15 | text |
| 15 | derived: the public API only grows and `pom.xml` does not change | `javap -protected` and `git diff` against `develop` | Task 15 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Main paths are relative to
`src/main/java/com/irurueta/geometry/io/`, and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines are all 0.

- `GeometryWriter.runWriting` has the life cycle (locks, listener, lost features, `abandonLoading`). Its inner class
  `Listeners` implements every loader listener and calls `processTextureFile(Texture, File)`. Textures arrive before the
  first chunk (`ignoreTextureValidation = true` afterwards). `reportLost` is used when writing, `recordLost` in callbacks, and
  `throwPendingLoss()` before each chunk. `isLoaderFile(File)` protects the source file.
- `GLTFWriter` is the model of the writer: four constructors, `setTemporaryFolder`, hooks `defaultMaterialLoader`,
  `defaultTextureFile` and `defaultReceivedTextureFile`, `release()`, deletion after a failure, binary data staged in a temporary
  file, and `GLTFWriterListener.onTextureRequested` for images when writing to a stream. `WriterHooks` has what it shares
  with `ThreeMFWriter`.
- `GLTFMaterialWriter` is the model of the materials: `register(Material, hasUv0, hasUv1)`, `imageKeyOf(Texture)`, PNG and JPEG
  only (`TextureOutput.extensionOf`), and the rules of the lost features. When metallic and roughness maps share a texture,
  roughness is in the green channel and metallic in the blue one; occlusion is in the red channel (`Material` Javadoc).
- `GLTFChunkWriter` is the model of colours (8-bit sRGB and linear float) and of extra attributes (`VertexAttribute`: name,
  components, `float[]`). `ThreeMFChunkWriter` decides when a transform is kept (affine, finite, positive determinant) or applied
  (`DataChunk.withTransformApplied()`), escapes text and writes numbers without a `String` for each value.
- `GLTFBufferOutput` writes little-endian arrays through a 64 KB block with `long` positions and `align()`. `GeometryOutput` opens
  a `File` or a stream without closing the stream of the caller. `TextureOutput` gives unique names to images and finds them.
- `DataChunk` is indexed per vertex: coordinates, normals, two sets of texture coordinates (V origin at the bottom, as USD),
  8-bit or float colours with 3 or 4 components, `int[]` indices in groups of 1, 2 or 3 (`PrimitiveType`), or none. It also
  has name, material, bounding box, extra attributes and transform. `ChunkChecks.check` validates it.
- `ThreeMFWriter` uses `ZipOutputStream` with deflate. There is no code for stored and aligned entries, and no LZ4 code.
  `java.util.zip.CRC32` is already used.
- Readers: `ThreeMFLoader` is the model of a loader that stages data (`ChunkStaging`) and builds chunks later, and `GLTFLoader`
  of textures next to the file and of `ChunkSplitter` (one index for all the arrays, windows over sorted reads, chunks up to
  `maxVerticesInChunk`). `ThreeMFPackage` reads a ZIP with `ZipFile`. `JsonParser` parses numbers from bytes.
  `GLTFScene.multiply` multiplies matrices with `Matrix` of irurueta-algebra.
- `GeometryLoader.create` has an exhaustive `switch` over `GeometryFormat` (`PLY, OBJ, STL, BINARY2, BINARY3, JSON, GLTF,
  THREE_MF`), so the new value and its loader land together. `GeometryFormatDetector.detect` checks contents first and then
  `detectByExtension`. `GeometryFormatTest` has `CONSTANTS_COUNT = 8`.
- `FormatConversionTest.EXPECTED_LOST` (indexed by `Target.ordinal()`) and `conversion.adoc` hold the same conversion matrix.

### Reference material and tools (scratchpad of the session, temporary, never committed)

- `usd-reference/`: `crateFile.cpp`, `crateFile.h`, `crateDataTypes.h`, `crateValueInliners.h`, `crateData.cpp`, `types.h`,
  `integerCoding.cpp`, `integerCoding.h`, `fastCompression.cpp` and `zipFile.cpp` of OpenUSD v25.11. If the folder is missing,
  download them again from `https://raw.githubusercontent.com/PixarAnimationStudios/OpenUSD/v25.11/` (`pxr/usd/sdf/` and
  `pxr/base/tf/`). They are untrusted data: read them, never build or run them.
- Apple USD Tools 0.25.11 in `/usr/bin`: `usdchecker`, `usdcat`, `usdzip`, `usdtree`, `usdrecord`. `usdcat in.usda -o out.usdc`
  writes reference crate files (version 0.8.0) to compare with `xxd`; `usdcat file` prints any layer as text.
- Facts checked during planning: `usdchecker --arkit` accepts `Points`, `BasisCurves`, `upAxis = "Z"`, a material that reads
  `displayColor`, and a USDZ whose root layer is USDA. The crate reader accepts arrays that are not compressed
  (`!rep.IsCompressed()`). The header is 88 bytes: `PXR-USDC`, 8 bytes of version, `tocOffset` (`int64`) and 64 reserved bytes.
  A compressed array of integers is the count (`uint64`), the compressed size (`uint64`) and the bytes; an array under 16
  elements is never compressed. Arrays that are not compressed are aligned to 8 bytes and start with the count (`uint64`).
  `zipFile.cpp` pads with an extra field whose header takes 4 bytes, and adds 64 bytes when the padding is smaller than it.

### Mapping (the specification that Tasks 4 to 13 implement)

| Library | USD |
|---|---|
| File | layer with `defaultPrim = "Root"`, `metersPerUnit` and `upAxis`; `def Xform "Root"` with `kind = "component"` |
| Chunk of triangles | `def Mesh` under the root: `points`, `faceVertexCounts` (all 3), `faceVertexIndices` (the indices, or 0 to n-1 without them), `subdivisionScheme = "none"`, `extent` from the bounding box |
| Chunk of points | `def Points`: `points` (gathered through the indices when they are not in order), `widths` constant |
| Chunk of lines | `def BasisCurves` with `type = "linear"`: two points for each segment, `curveVertexCounts` (all 2), `widths` constant. Normals are lost |
| Name | name of the prim, as a valid and unique identifier; the original goes to `displayName` when it differs |
| Transform | `xformOp:transform` (`matrix4d`, row vectors) and `xformOpOrder` when it can be kept, applied to the data otherwise |
| Normals | `normals` (`normal3f[]`, `interpolation = "vertex"`) |
| Texture coordinates | `primvars:st` and `primvars:st1` (`texCoord2f[]`, `vertex`). V is not flipped |
| Colours | `primvars:displayColor` (`color3f[]`, linear, `vertex`) and `primvars:displayOpacity` (`float[]`) for alpha |
| Extra attributes | `primvars:<name>` (`float[]`, `float2[]`, `float3[]` or `float4[]`, `vertex`) |
| Material | `def Material` with a `UsdPreviewSurface` shader, bound with `material:binding` and the `MaterialBindingAPI` schema; `doubleSided` on the prim |
| Base colour and alpha | `diffuseColor` and `opacity`; `opacityThreshold` is the alpha cutoff with `MASK`; opacity is 1 with `OPAQUE` |
| Metallic, roughness, emissive | `metallic`, `roughness`, `emissiveColor`, as values or as channels of a texture |
| Normal and occlusion maps | `normal` (texture with `scale` 2 and `bias` -1, `sourceColorSpace = "raw"`) and `occlusion` (red channel) |
| Texture | `UsdUVTexture` (`file`, `wrapS`, `wrapT`, `scale` for the factor, `sourceColorSpace`) fed by `UsdPrimvarReader_float2` (`st` or `st1`), through `UsdTransform2d` when it has scale or offset |
| Image | PNG or JPEG, in `textures/` of the package, or next to a plain layer |

Lost when present: `NORMALS` in chunks of lines. `MATERIALS` when Phong data is converted. `TEXTURES` for ambient, specular and
bump maps, an alpha map that is not the base colour map, an image that is missing or is neither PNG nor JPEG, and a texture
whose set of coordinates the chunk lacks. Everything else is kept. The rules of 8-bit and float colours follow `GLTFChunkWriter`.

## Implementation steps

Every task is implemented in Java 21 with Javadoc on every member, and JUnit 5 and Mockito tests that follow `CLAUDE.md`. New
classes are package-private unless stated. Temporary files in tests use `@TempDir`. Shared code is moved, never copied (CPD stays
at 0). Run the tests through the `iru-gate-runner` agent (`iru-java-test` with the selector of the test class). Never commit
`build-info.properties`, `.DS_Store` or `.secrets.baseline`.

### Group 1 — Parallelizable: yes — they create different classes

- [x] **Task 1. `USDFormat`, `USDLayerEncoding`, `USDUpAxis` and `USDNames`** _(java)_ — implemented, tests added; validated: USDNames 100% line / 98.1% branch, enums 100%; 0 new quality issues.
  - [x] Task 1.1. Public enums `USDLayerEncoding` (`USDA`, `USDC`) and `USDUpAxis` (`Y`, `Z`, with the token used in the file).
  - [x] Task 1.2. `USDFormat.java`: every constant shared by writers and reader (magic values, extensions, names of prim types,
    attributes, shader identifiers, tokens, the name of the root prim and of the textures folder).
  - [x] Task 1.3. `USDNames.java`: `String identifier(String name, String fallback)` gives a valid ASCII identifier
    (`[A-Za-z_][A-Za-z0-9_]*`), and a small class gives unique names among siblings. Text of strings is escaped for USDA here too.
  - [x] Task 1.4. `USDLayerEncodingTest`, `USDUpAxisTest` and `USDNamesTest` (empty names, digits first, accents, emoji, repeated
    names, 100000 equal names in linear time).
- [x] **Task 2. `USDZPackageWriter`** _(java)_ — implemented, tests added; validated: 99.2% line / 90% branch; 0 new quality issues.
  - [x] Task 2.1. `USDZPackageWriter.java` over an `OutputStream`: `void add(String name, long size, long crc, InputStream data)`
    and `close()`. Entries are stored (method 0, no data descriptor, no encryption), with a fixed date and a padding extra field
    so the data starts at a multiple of 64 bytes, as `zipFile.cpp` does. Then the central directory and its end record.
  - [x] Task 2.2. Limits: a size or an offset over `0xFFFFFFFF`, or more than 65535 files, is an `IOException` that says to
    write a plain layer. `static void checkLimits(...)` lets the caller fail before the output is opened.
  - [x] Task 2.3. `USDZPackageWriterTest`: read back with `java.util.zip.ZipFile` (names, sizes, CRC, contents), alignment of every
    entry parsed from the local headers (also when the padding needed is under 4 bytes), equal bytes in two writes, limits with a
    package-private lower limit, and names in UTF-8.
- [x] **Task 3. `USDCCompression`** _(java)_ — implemented, tests added (`USDCCompression.java`, `USDCCompressionTest.java`; 64-bit coding not needed); validated: 98.4% line / 100% branch; 0 new quality issues.
  - [x] Task 3.1. `USDCCompression.java`: LZ4 block made only of literals, with the framing of `TfFastCompression`
    (`fastCompression.cpp`: the first byte and the chunks over the maximum input size), written to a `byte[]` or a stream. — done.
  - [x] Task 3.2. Integer coding of `integerCoding.cpp` for 32-bit values (and 64-bit ones if `crateFile.cpp` needs them at
    version 0.8.0): differences, most common value, 2-bit codes, then the LZ4 block. `long compressedSize` is known before writing. — done.
  - [x] Task 3.3. `USDCCompressionTest`: decoders written in the test (LZ4 and integer coding) read back random arrays seeded from
    `SEED`, constants, negative values, 0, 1, 15, 16 and 17 elements, and a block over 64 KB. Add bytes produced by `usdcat` for a
    known array as a literal expected value. — done.
- [x] **Task 4. `USDLayerWriter` and `USDALayerWriter`** _(java)_ — implemented in `USDLayerWriter.java`, `USDALayerWriter.java`, tests in `USDALayerWriterTest.java`; validated: USDLayerWriter 100% / 90.4%, USDALayerWriter 99.2% / 95.4%; 0 new quality issues; shared UTF-8 code moved to `UTF8Encoder`.
  - [x] Task 4.1. Abstract class `USDLayerWriter implements Closeable`: the only way the scene is described. Sketch:
    ```java
    abstract void begin(String defaultPrim, double metersPerUnit, USDUpAxis upAxis) throws IOException;
    abstract void beginPrim(String typeName, String name, PrimOptions options) throws IOException; // kind, displayName, apiSchemas
    abstract void endPrim() throws IOException;
    abstract void attribute(String type, String name, boolean uniform, Object value) throws IOException; // scalars, tokens, assets, tuples, small arrays
    abstract void floatArray(String type, String name, int tupleSize, float[] values, int count, String interpolation) throws IOException;
    abstract void intArray(String name, int[] values, int count) throws IOException;
    abstract void constantIntArray(String name, int value, long count) throws IOException; // faceVertexCounts, curveVertexCounts
    abstract void connection(String type, String name, String targetPath) throws IOException;
    abstract void relationship(String name, String targetPath) throws IOException;
    abstract void end() throws IOException;
    abstract long getLength();
    ```
    Values have a small closed set of types (a sealed interface or records), not `Object`, if that is clearer. Paths of prims are
    kept by the base class (a stack), so both encoders agree.
  - [x] Task 4.2. `USDALayerWriter`: UTF-8 text through a buffer, without a `String` for each number (share the number code of
    `ThreeMFChunkWriter`), streamed to an `OutputStream`. Floats are written with the shortest text that reads back equal.
    Non-finite values are a `LoaderException`.
  - [x] Task 4.3. `USDALayerWriterTest`: literal expected text for every method, nested prims, escaped strings and asset paths,
    an array of one million values with a small buffer, and the length.

### Group 2 — Parallelizable: yes — they create different classes and share only those of Group 1 (Task 8 only uses Task 1)

- [x] **Task 5. `USDCLayerWriter`** _(java)_ — implemented, tests added (`USDCLayerWriter.java`, `USDCLayerWriterTest.java`, test helper `USDCTestReader.java`); validated: tests, coverage (line/branch) USDCLayerWriter 98.1/95.8, USDMaterialWriter 99.5/91.3, USDChunkWriter 99.5/98.6, ChunkTransforms 96/92.3, USDATokenizer 99.4/96.9, USDAParser 95.3/92.9; 0 findings in Checkstyle main/test, PMD, CPD, SpotBugs; Javadoc without errors.
  - [x] Task 5.1. `USDCLayerWriter extends USDLayerWriter` writes a crate file of version 0.8.0 to a temporary file (it needs to
    go back to the header): the header, the values, then the sections `TOKENS`, `STRINGS`, `FIELDS`, `FIELDSETS`, `PATHS` and `SPECS`
    and the table of contents, following `crateFile.cpp` (`_Write*`, `_WriteCompressedPathData`, `ValueRep`, `crateDataTypes.h`,
    `crateValueInliners.h`). Fields, field sets, tokens and strings are stored once.
  - [x] Task 5.2. Arrays of floats and of integers are written raw from the arrays of the chunk, aligned to 8 bytes, through a
    little-endian block (share `GLTFBufferOutput` or its code). Constant arrays of integers are written compressed without building
    the array. A package-private option writes `faceVertexIndices` compressed, for arrays under a size limit.
    Done: `USDCLayerWriter` has its own 64 KB little-endian block over one file (`GLTFBufferOutput` stages buffers and keeps array
    locations, and the crate header must be rewritten at the end; the reason is in the Javadoc). Option:
    `setCompressedIntArrayLimit(int)` (0 by default: raw). Arrays of at most 1024 bytes, and the out-of-line scalars, are stored once,
    as OpenUSD does.
  - [x] Task 5.3. Memory: only tokens, paths, fields and specs stay in the heap, in primitive arrays that grow with the number of
    prims, never with vertices or faces. Positions are `long`.
  - [x] Task 5.4. Test helper `USDCTestReader` (in `src/test`, with Javadoc): reads header, table of contents and the six sections
    of a file written here, and gives the specs with their fields, the scalar values and the raw arrays.
  - [x] Task 5.5. `USDCLayerWriterTest`: every method of `USDLayerWriter` read back with `USDCTestReader`; the same calls give the
    same specs as the text of `USDALayerWriter`; 10000 prims; an array over 64 KB; equal bytes in two writes.
  - [x] Task 5.6. While developing, check every step in the scratchpad with `usdcat <file>` (the text must equal that of the USDA
    layer of the same calls) and compare with the reference files that `usdcat` writes. Record what was checked in this task.
    Checked with Apple `usdcat` (USD Tools 0.25.11), in the scratchpad (`c5/`), with scenes that call every method of
    `USDLayerWriter`, written through both `USDCLayerWriter` and `USDALayerWriter`:
    - Text equality: `usdcat scene.usdc` equals `usdcat scene.usda` byte for byte for three scenes: (1) a material with a shader
      and connection, a mesh with `displayName`, `apiSchemas`, constant and raw integer arrays, `point3f[]`, `normal3f[]` and
      `texCoord2f[]` with interpolation, uniform tokens, `bool`, `double3`, `matrix4d`, `token[]`, `float3[]`, a relationship,
      `string`, `int64` and `double`; (2) 300 meshes with arrays over 64 KB, empty arrays, `double` not exact as a float, `uint64`,
      vectors with and without small integers, `int3[]`, `string[]`, `asset[]` and `double[]`, written with and without compressed
      `faceVertexIndices`; (3) 10000 meshes with a relationship to a prim defined after them (this found that the children had to
      be in the order of definition, not of the first reference, and it is covered by a unit test). `usdcat in.usdc -o out.usda`
      and back also reads the same.
    - Reference crate files: `usdcat scene.usda -o ref.usdc` writes the reference. A script in the scratchpad decodes both files
      with `USDCTestReader` and compares, by path, the type of each spec, the names of its fields, and for each field the type,
      array, inlined and compressed bits of the value representation and the decoded value (the lists of children and properties
      as sets, because `usdcat` sorts specs by path and this writer keeps the order of the calls). Result for the three scenes:
      0 differences over 26, 5102 and 40003 specs. This also validates `USDCTestReader` against a writer that is not ours (it
      decodes the header, table of contents, sections, paths, specs, compressed integers and LZ4 blocks of `usdcat`). What is
      intentionally not equal to the reference: the layout of the file (the order of tokens, paths, fields and specs, and of the
      values) and the size, because the reference sorts by path and uses LZ4 matches, and floats arrays that OpenUSD may compress.
    - `usdchecker` accepts the structure of these files; its only errors are the unresolvable `textures/a b.png` of the scene and
      the missing `MaterialBindingAPI` of the scene of 10000 meshes, which are properties of the scenes, not of the encoding.
- [x] **Task 6. `USDMaterialWriter`** _(java)_ — implemented, tests added (`USDMaterialWriter.java`, `USDMaterialWriterTest.java`; `GLTFMaterialWriter.hasPhongProperty/withPbr/nameOf` made package-private to share them); validated: tests, coverage (line/branch) USDCLayerWriter 98.1/95.8, USDMaterialWriter 99.5/91.3, USDChunkWriter 99.5/98.6, ChunkTransforms 96/92.3, USDATokenizer 99.4/96.9, USDAParser 95.3/92.9; 0 findings in Checkstyle main/test, PMD, CPD, SpotBugs; Javadoc without errors.
  - [x] Task 6.1. `USDMaterialWriter.java`: `Binding write(Material material, boolean hasSt, boolean hasSt1, boolean hasColors)`
    writes the material once through `USDLayerWriter` and returns its path and the lost features. Rows of materials, textures and
    images of the mapping. A material is written once by instance; names come from `OBJMaterial` and `ThreeDSMaterial`.
  - [x] Task 6.2. `registerImage(Texture, String assetPath)` is called by the writer for each image accepted; a texture without a
    registered image is lost. Metallic and roughness maps can be different images, each with its channel.
  - [x] Task 6.3. The material of vertex colours (`UsdPrimvarReader_float3` reading `displayColor`) is written once and used by
    chunks with colours and no base colour texture; a material with a constant base colour multiplies nothing: the colours win
    and this is documented.
  - [x] Task 6.4. `USDMaterialWriterTest`: every row of the mapping and every reason of a lost feature, checked on the text of
    `USDALayerWriter`; alpha modes; wrap modes; scale and offset; second set of coordinates; shared and repeated materials.
- [x] **Task 7. `USDChunkWriter`** _(java)_ — implemented, tests added (`USDChunkWriter.java`, `ChunkTransforms.java` shared with `ThreeMFChunkWriter`, `USDChunkWriterTest.java`); validated: tests, coverage (line/branch) USDCLayerWriter 98.1/95.8, USDMaterialWriter 99.5/91.3, USDChunkWriter 99.5/98.6, ChunkTransforms 96/92.3, USDATokenizer 99.4/96.9, USDAParser 95.3/92.9; 0 findings in Checkstyle main/test, PMD, CPD, SpotBugs; Javadoc without errors.
  - [x] Task 7.1. `USDChunkWriter.java`: `Set<GeometryFeature> writeChunk(DataChunk chunk, String materialPath, boolean
    doubleSided)` writes one prim through `USDLayerWriter` after `ChunkChecks.check`. Rows of chunks, names, transforms, normals,
    coordinates, colours and extra attributes of the mapping. `setWidth(float)`.
  - [x] Task 7.2. Lines are expanded to two points for each segment with buffers of the size of the chunk; points are gathered
    through their indices only when they are not `0..n-1`. An empty chunk is skipped.
  - [x] Task 7.3. The transform rule is shared with `ThreeMFChunkWriter` (moved to a common place). A transform that is kept is
    written as row vectors. Coordinates that are not finite are a `LoaderException`.
  - [x] Task 7.4. `USDChunkWriterTest`: every row of the mapping for triangles, points and lines, with and without indices; 3 and
    4 colour components, 8-bit and float; transforms (affine, reflection, perspective); names with quotes, spaces and emoji;
    repeated names; no chunks, one and several.
- [x] **Task 8. `USDATokenizer` and `USDAParser`** _(java)_ — implemented, tests added (`USDATokenizer.java`, `USDAParser.java`, `USDATokenizerTest.java`, `USDAParserTest.java`); validated: tests, coverage (line/branch) USDCLayerWriter 98.1/95.8, USDMaterialWriter 99.5/91.3, USDChunkWriter 99.5/98.6, ChunkTransforms 96/92.3, USDATokenizer 99.4/96.9, USDAParser 95.3/92.9; 0 findings in Checkstyle main/test, PMD, CPD, SpotBugs; Javadoc without errors. `Handler.arrayAttribute(type, name, uniform)` has no metadata (it comes after the value); `ArraySink.end(metadata)` receives it.
  - [x] Task 8.1. `USDATokenizer` over an `InputStream` with a 64 KB buffer: identifiers (with `:` and `.`), numbers parsed from
    bytes (share the code of `JsonParser` where it fits; `inf`, `-inf` and `nan` too), strings with one, two or three quotes and
    escapes, asset paths `@...@`, paths `<...>`, punctuation and comments. It never reads by lines: an array can be one line of
    several GB. It gives the line and the byte position for errors.
  - [x] Task 8.2. `USDAParser` reads the header `#usda 1.0`, the metadata of the layer, and prims (`def`, `over`, `class`) with
    their metadata, attributes, connections (`.connect`), relationships and children, and calls a handler:
    ```java
    interface Handler {
        void layerMetadata(String name, Object value);
        void beginPrim(String specifier, String typeName, String name, Map<String, Object> metadata);
        void attribute(String type, String name, boolean uniform, Object value, Map<String, Object> metadata);
        ArraySink arrayAttribute(String type, String name, Map<String, Object> metadata); // null skips the array
        void connection(String name, String targetPath);
        void relationship(String name, List<String> targets);
        void endPrim();
    }
    ```
    Numeric arrays are streamed to the `ArraySink` value by value (metadata comes after the value in USDA, so the sink is
    completed in a later call). Small values (scalars, tuples, strings, short arrays, dictionaries) are built in memory with a
    limit. Anything unknown but well formed is skipped.
  - [x] Task 8.3. `LoaderException` with the line for malformed text, and for `.timeSamples`, `variantSet`, `references`,
    `payload`, `inherits`, `specializes` and `subLayers`, naming the construct.
  - [x] Task 8.4. `USDATokenizerTest` and `USDAParserTest`: literal layers for each rule and error, the text printed by `usdcat`
    for a small scene, CRLF and CR, UTF-8 strings, a buffer limit in the middle of a token, and an array of one million values.

### Group 3 — Parallelizable: yes — the writer and the reader are in different files

- [x] **Task 9. `USDZWriter`** _(java)_ — implemented (`USDZWriter.java`, `USDZWriterListener.java`; `USDChunkWriter` got a package-private constructor sharing `USDNames.Unique`), tests in `USDZWriterTest` (43); validated: USDZWriter 97.9% line / 91.0% branch; 0 findings in Checkstyle main/test, PMD, CPD, SpotBugs; Javadoc without errors.
  - [x] Task 9.1. Public class `USDZWriter extends GeometryWriter` with the four constructors of `GLTFWriter`, `getFile`, `isReady`,
    and the options `getLayerEncoding`/`setLayerEncoding`, `isPackaged`/`setPackaged`, `getMetersPerUnit`/`setMetersPerUnit`
    (positive and finite), `getUpAxis`/`setUpAxis`, `getWidth`/`setWidth` and `setTemporaryFolder`. Setters throw `LockedException`
    while writing and `IllegalArgumentException` for invalid values. Defaults by file name as in the Task summary.
  - [x] Task 9.2. Public interface `USDZWriterListener extends GeometryWriterListener` with
    `OutputStream onTextureRequested(USDZWriter writer, Texture texture, String name)`, used for a plain layer written to a
    stream, as in glTF. Without it those textures are lost.
  - [x] Task 9.3. Package: images are copied to one temporary file when they arrive (PNG or JPEG by signature, each image once,
    unique names, CRC computed while copying), the layer is staged in another one, and at the end `USDZPackageWriter` writes the
    layer first (`<name>.usdc` or `<name>.usda`) and then `textures/<image>`. The CRC of a USDC layer is computed in one pass over
    the staged file. Limits are checked before the output is opened.
  - [x] Task 9.4. Plain layer: USDA is streamed to the output; USDC is staged and copied. Images go next to the file
    (`TextureOutput`), or to the listener.
  - [x] Task 9.5. Hooks `defaultMaterialLoader`, `defaultTextureFile` and `defaultReceivedTextureFile` through `WriterHooks`. Never
    write over the file of the loader. After a failure the output file, the images written and the temporary files are deleted;
    a stream of the caller is never closed.
  - [x] Task 9.6. `USDZWriterTest`: from PLY, OBJ with textures, STL, binary, JSON, glTF and 3MF sources; the four combinations of
    encoding and packaging; defaults by file name; metadata; strict mode; stream output equal to file output; empty mesh; failure
    that unlocks and deletes; equal bytes in two writes; alignment of the package; a package over the limit (with a lower
    package-private limit) fails before writing; no temporary files left.
- [x] **Task 10. `USDASceneReader`** _(java)_ — implemented (`USDAModel.java`, `USDASceneReader.java`, `USDAMaterialBuilder.java`, `USDAParser.getLine()`), tests in `USDASceneReaderTest` (38); validated: USDASceneReader 98.0% / 86.8%, USDAMaterialBuilder 98.5% / 83.5%, USDAModel 100%; 0 findings in all tools; Javadoc without errors.
  - [x] Task 10.1. `USDAModel.java`: records with the structure of a layer and the positions of its staged data, never the data:
    geometry prims (kind, name, global transform, staged arrays, material path, `doubleSided`), materials and their shader networks.
  - [x] Task 10.2. `USDASceneReader implements USDAParser.Handler`: stages `points`, `normals`, `primvars:st`, `primvars:st1`,
    `primvars:displayColor`, `primvars:displayOpacity`, other float primvars and `faceVertexIndices` with `ChunkStaging`, checks
    `faceVertexCounts` and `curveVertexCounts` while they are read without keeping them, and composes the `xformOp:transform` of
    nested prims with `Matrix` (share `GLTFScene.multiply`).
  - [x] Task 10.3. Materials: follows `outputs:surface`, the inputs of `UsdPreviewSurface`, `UsdUVTexture`, `UsdTransform2d` and
    `UsdPrimvarReader_float2`, and builds a `Material` with the inverse of the mapping. The same instance is shared by its prims.
  - [x] Task 10.4. The errors of the Task summary, each with the path of the prim and the line. `interpolation = "constant"` is
    accepted and expanded when the chunk is built.
  - [x] Task 10.5. `USDASceneReaderTest`: layers written by `USDALayerWriter` and literal ones (attributes in any order, nested
    `Xform` and `Scope` prims, prims of other types skipped, each error).

### Group 4 — Parallelizable: no — Task 12 uses the loader of Task 11

- [x] **Task 11. `USDZLoader` and detection of the format** _(java)_ — implemented (`USDZLoader.java`, `USDZLoaderListener.java`, `USDZPackage.java`; `ChunkSplitter` got constant arrays and opacities; `GeometryFormat.USDZ`, detector, `GeometryLoader.create`), tests in `USDZLoaderTest` (20), `USDZPackageTest`, `GeometryFormatTest`, `GeometryFormatDetectorTest`, `GeometryLoaderTest`; validated: USDZLoader 98.2% line / 96.2% branch, USDZPackage 100% / 91.7%, ChunkSplitter 100% / 99.2%; 0 findings in Checkstyle main/test, PMD, CPD, SpotBugs; Javadoc without errors. A mesh limit too small for a triangle fails in `next()`, not in `load()`.
  - [x] Task 11.1. Public class `USDZLoader extends GeometryLoader` with the four constructors of `GLTFLoader`, `getMetersPerUnit()`
    and `getUpAxis()` (`null` before loading). Add `GeometryFormat.USDZ` at the end, its case in `GeometryLoader.create`, the
    detection by content (`#usda`, `PXR-USDC`, and a ZIP whose first entry is a USD layer; before STL) and by `.usdz`, `.usda`,
    `.usdc` and `.usd`. A USDC layer is detected, `isValidFile()` is false and `load()` fails saying that USDC cannot be read.
  - [x] Task 11.2. A plain `.usda` is read from the file; the root layer of a package is read with `ZipFile` (as `ThreeMFPackage`).
    Images are resolved inside the package, or next to the file without leaving its folder (`TextureOutput.resolveInside`).
  - [x] Task 11.3. Public interface `USDZLoaderListener extends GeometryLoaderListener` with `onTextureReceived` and
    `onTextureDataAvailable`, like `ThreeMFLoaderListener`. Each image used is delivered once.
  - [x] Task 11.4. `load()` parses and stages, and each `next()` returns a chunk up to `maxVerticesInChunk` built with
    `ChunkSplitter` (extended where needed, not copied), with the transform applied, in any order of the faces without quadratic
    time. Progress covers both phases and never goes back.
  - [x] Task 11.5. Temporary files and the ZIP are released at the end, on failure, in `close()` and in `abandonLoading()`.
    `load()` works again afterwards.
  - [x] Task 11.6. `USDZLoaderTest` (life cycle, locks, textures with and without listener, what `USDZWriter` writes as USDA,
    plain and packaged, is read back equal, a USDC layer fails clearly, no temporary files left), `GeometryFormatTest`,
    `GeometryFormatDetectorTest` and `GeometryLoaderTest`.
- [x] **Task 12. USD as the source of every writer** _(java)_ — `GeometryWriter.Listeners` implements `USDZLoaderListener` (3MF callback shared in `packagedTextureReceived`), tests in `GeometryWriterTest` (4) and `USDZWriterTest` (2: USDA to every format, USDA to USDA); full suite 5798 tests, 98.72% line / 94.42% branch.
  - [x] Task 12.1. `GeometryWriter.Listeners` also implements `USDZLoaderListener`, sharing the code of the glTF and 3MF callbacks.
  - [x] Task 12.2. Tests in `GeometryWriterTest` and `USDZWriterTest`: USDA to each format, and USDA to USDA with equal data.

### Group 5 — Parallelizable: yes (one task)

- [x] **Task 13. Conversion matrix** _(java)_ — tests in FormatConversionTest only (no main code); 0 Checkstyle (test) findings, full suite green.
  - [x] Task 13.1. In `FormatConversionTest` add the targets `USDZ_USDC` and `USDZ_USDA` and the source `USDZ` (read from USDA) at
    the end, with their cells in `EXPECTED_LOST`, and include USDA in `loadablePairs` and `fixtureConversions`. A test checks that
    both targets lose the same features.
  - [x] Task 13.2. Test binary v3 → USDA → binary v3: equal data, except what the mapping of this plan says.

### Group 6 — Parallelizable: no — fixes of Tasks 14 and 15 can touch the same classes

- [x] **Task 14. Check with external tools** _(java)_ — everything in the scratchpad; nothing is committed except fixes, their
  tests and the golden files. Record versions and results here. Done; evidence in
  `evidence-50/`. Four defects found by the external tools were fixed with tests:
  (1) shaders did not declare their outputs (`token outputs:surface`, `float3 outputs:rgb`, `float2 outputs:result`, ...):
  `usdchecker` and `usdrecord` accepted it, but Blender and `UsdShade.Material.ComputeSurfaceSource()` found no surface and built
  empty materials (no textures); new `USDLayerWriter.declaration(type, name)` (USDA and USDC) used by `USDMaterialWriter`;
  (2) `USDALayerWriter` wrote negative zero as `0` while USDC keeps `-0`, so `usdcat` of both encodings differed in 6 of 34 pairs; USDA
  now keeps the sign; (3) a black base colour (Phong `Kd 0 0 0` with `map_Kd`, as in `potro.obj`) was written as `scale` (0,0,0,1)
  of the texture and Hydra rendered it black: the factor is now 1 when RGB is black and there is a texture (opacity kept);
  (4) the Phong factor rule is only in USD (the glTF writer still writes a black `baseColorFactor` in that case: change belongs in
  `GLTFMaterialWriter`, not done here). Tests: 5873 in the full build.
  - [x] Task 14.1. Write files from every source of `FormatConversionTest` and its fixtures in the four combinations, and run
    `usdchecker --arkit --strict` on each: no errors or warnings. `usdcat` of the USDC and of the USDA file of the same source
    must print the same text. Done: 17 sources (the 11 synthetic of `FormatConversionTest.Source` plus `potro.obj`,
    `pilarLittleEndian.ply`, `pitcher-bin.stl`, `M1112.obj`, `macbook.ply`, `books.obj`) x USDA/USDC x package/plain = 68 files; Apple USD
    Tools 0.25.11 `usdchecker --arkit --strict`: 68 of 68 exit 0, "Success!", no warnings; `usdcat` of USDA and USDC equal in 34 of 34
    pairs (`usdchecker.txt`, `usdcat-parity.txt`).
  - [x] Task 14.2. Install `usd-core` from PyPI in a virtual environment of the scratchpad (`python3 -m venv`, `pip install
    usd-core`) and read every file with it: counts of points and faces, bounding boxes, colours, materials and metadata equal to
    the source, and `UsdUtils.ComplianceChecker(arkit=True)`. If there is no wheel for this Python, record it and continue.
    Done: usd-core 26.8 (Python 3.9.6, `-I`): 68 of 68 files open; faces, points, line segments, point prims, bounding boxes (world
    bound of every prim, within 1e-3) equal to the counts read from the source with the loaders; `metersPerUnit` 1, `upAxis` Y;
    meshes with colours have `displayColor`; every material has a surface source. `UsdUtils.ComplianceChecker` does not exist in the
    usd-core wheel (it is only in the OpenUSD sources: `usdchecker` of Apple USD Tools was used instead). `usd-core-check.txt`.
  - [x] Task 14.3. Download Blender (official build from `blender.org`) to the scratchpad and import each file without a window
    (`blender -b --python-expr` with `bpy.ops.wm.usd_import`): no errors, and equal counts of vertices and faces. Done: Blender 5.3.1
    macOS arm64 (SHA-256 checked against `blender-5.3.1.sha256`): 68 of 68 import `FINISHED`; mesh vertices and faces equal to the
    source; lines are `CURVES` and points `POINTCLOUD` objects; materials with PBR networks and images (after fix 1). `blender-import.txt`.
  - [x] Task 14.4. Render three files (one object, several chunks with materials, one with a texture), each as USDC and as USDA
    package, with `qlmanage -t` (the Quick Look of macOS), `usdrecord` and Blender, and keep the images for the evidence. If the
    built-in browser is available, also open them in an online USDZ viewer and take screenshots; only files generated from the
    fixtures of the tests are uploaded. Record whether Quick Look shows the USDA package. Done: `pitcher` (one object, binary STL),
    `potro` (5 chunks, 5 materials, JPEG textures) and `m1112` (textured OBJ), USDC and USDA packages: `usdrecord` (Hydra Storm) and
    Blender Workbench images, identical between encodings for `usdrecord` (`renders/`). `qlmanage -t` does not produce a thumbnail in
    this headless session for any USDZ, not even one made by Apple `usdzip` from a text layer (it hangs until timeout), so Quick Look
    could not be checked here and the USDA package in Quick Look remains a manual check. Online viewer: Needle viewer
    (`viewer.needle.tools`) in the built-in browser did not load the uploaded file (no response to the file input), so no screenshots
    from online viewers.
  - [x] Task 14.5. Commit three golden files written by `USDZWriter` and verified above, next to the test fixtures
    (`usdz-triangle.usdc`, `usdz-material.usdz`, `usdz-points-lines.usdc`), and a test in `USDZWriterTest` that compares bytes.
    Done: files in `src/test/java/com/irurueta/geometry/io/` (1300, 2971 and 1327 bytes), tests
    `write_whenTriangleWithNormals_matchesGoldenUsdc`, `write_whenTexturedMaterial_matchesGoldenPackage`,
    `write_whenPointsAndLines_matchesGoldenUsdc`; verified with `usdchecker --arkit --strict` (3 of 3), `usdcat`, usd-core and Blender
    (not committed: `golden-*.txt` in the evidence folder).
  - [x] Task 14.6. Leave the three packages of Task 14.4 in `to-open/` of the scratchpad for the manual check in AR Quick Look on
    an iPhone or iPad, and give their absolute paths to the user. Record any part of USDC that could not be written without a
    library (criterion 9), or that none was found. Done: `to-open/pitcher-usdc.usdz`,
    `.../potro-usdc.usdz`, `.../m1112-usdc.usdz` (USDA versions in `.../scratchpad/usda-pkgs/`). Criterion 9: no part of USDC needed a
    library (LZ4 blocks of literals and integer coding are written in Java; Apple tools and usd-core read them).
- [x] **Task 15. Performance, API and compatibility checks** _(java)_ — figures in `evidence-50/bench-15-*.log`.
  - [x] Task 15.1. With generated PLY meshes of 64M vertices (faces in order and in random order) and `-Xmx200m`: time, size and
    peak memory of writing plain USDC, plain USDA and the package, next to binary v3 and GLB, and of loading USDA. A plain layer
    must exceed 4 GB and pass `usdcat -l`; the package over 4 GiB must fail clearly. Check the free disk space first.
    Done: grid of 8000x8000 = 64,000,000 vertices and 127,968,002 faces (2.43 GB PLY), in order and in random order (multiplicative
    permutation of the face ids); 500 GB free at the start, large files deleted afterwards. All with `-Xmx200m`, peak memory footprint
    (`time -l`) 235 to 279 MB in every run (the maximum resident size, 2.1 to 2.7 GB, is the mapped source file). Before choosing the
    compressed indices (raw indices): in order: USDC 31.8 s / 2.44 GB, USDA 50.2 s / 5.21 GB, package USDC 36.5 s / 2.44 GB, binary v3
    50.3 s / 1.64 GB, GLB 43.4 s / 1.64 GB; package USDA fails (over 4 GiB) after 65 s with "A USDZ package cannot be larger than
    4294967295 bytes (ZIP64 is not supported by USD). Write a plain USDC or USDA layer instead." and leaves nothing. Random order (more
    and smaller chunks: 5858 against 1113): USDC 125 s / 6.18 GB, USDA 158 s / 14.5 GB, package USDC and USDA fail clearly (129 s and
    273 s), binary v3 83 s / 5.38 GB, GLB fails ("A GLB file cannot exceed 4 GiB"). Loading USDA: 5.2 GB in 20 s (200 MB heap, 1113
    chunks, 127,968,002 triangles), 14.5 GB in 45 s. `usdcat -l`: seq USDC (2.4 GB) OK, seq USDA (5.2 GB, over 4 GB) OK in 39 s;
    the 2.4 GB package passes `usdchecker --arkit`. With the compressed indices chosen in 15.2: USDC 1.42 GB in 43 s (also
    `usdcat -l` and `usdchecker --arkit` OK) and package 1.42 GB in 40 s. Improvement not done: a package over 4 GiB is detected after
    staging the whole layer (it could stop when the staged layer passes the limit).
  - [x] Task 15.2. Measure `faceVertexIndices` raw and compressed (time and size) and choose the default with these figures.
    Measure the cost of the CRC pass over the staged layer; if it is significant, replace it and record the change. Done (same
    process, `-Xmx200m`, `IdxBench`): 64M in order raw 36.1 to 38.1 s / 2,442,700,909 B, compressed 33.9 to 41.9 s / 1,424,598,549 B
    (-42%); random order raw 85.6 s / 6.18 GB, compressed 86.6 s / 4.74 GB (-23%); `pilarLittleEndian.ply` raw 320 ms / 26.1 MB,
    compressed 372 ms / 19.0 MB (-27%). Default chosen: **`faceVertexIndices` compressed** (arrays up to 4M elements, bigger ones raw to
    bound memory) in `USDZWriter`, for 0 to 15% more time; test `write_whenUsdcAndManyIndices_compressesFaceVertexIndices`. The
    option of `USDCLayerWriter` stays raw by default. CRC pass over the staged layer: 0.2 to 0.4 s for 1.4 to 2.4 GB (1 s for 6 GB,
    file cached), under 2% of the writing time: not replaced.
  - [x] Task 15.3. 5000 chunks with 1000 materials: time and memory close to linear in the number of prims. Done (`-Xmx200m`, chunks
    and materials in the ratio 5:1): 1250 chunks 78 ms (USDC) / 48 ms (USDA), 5000 chunks 127 / 90 ms, 10000: 207 / 104 ms, 40000:
    446 / 204 ms; peak footprint 112 to 296 MB for USDC and 106 to 148 MB for USDA (it includes the chunks of the benchmark itself),
    growing linearly, no failure with 40000 chunks and 8000 materials. Files 933 KB (USDC) and 2.4 MB (USDA) for 5000 chunks.
  - [x] Task 15.4. `javap -protected` against `develop`: nothing removed or changed. Output of the other writers equal to that of
    `develop`. `git diff develop -- pom.xml docs/package.json` is empty and `mvn dependency:tree` is equal. Done: all 523 classes of
    `develop` compared (`api-javap-removed-or-changed.txt`): the only difference is that the package-private-use nested class
    `GeometryWriter.Listeners` also implements `USDZLoaderListener`; no removed or changed members. OBJ, PLY, STL, binary v3, JSON, GLB
    and 3MF written from 6 fixtures (42 outputs, 50 files with materials and images) are byte-equal between `develop` and this
    branch; `git diff develop --name-status -- pom.xml docs/package.json` is empty; `dependency:tree` equal (`dependency-tree.txt`).
  Group validation: full build 5873 tests, 0 failures; coverage of touched classes (line/branch): USDZWriter 97.9/91.7,
  USDMaterialWriter 99.5/90.6, USDALayerWriter 99.3/96.1, USDCLayerWriter 98.1/95.8, USDLayerWriter 100/92.3; Checkstyle main and
  test 0, PMD 0, CPD 0, SpotBugs 0; Javadoc of main and tests without errors.

### Group 7 — Parallelizable: yes (one task)

- [x] **Task 16. Documentation** _(docs)_ — new `format-usdz.adoc` (+ nav), `conversion.adoc` (both tables, rules, guide), `index.adoc`, `reference.adoc` (USD section and robustness row), `whats-new.adoc`, `README.md`, `CHANGELOG.md`, `CLAUDE.md` (5873 tests, 98.70% line / 94.46% branch); Antora build and Javadoc (main and tests) without errors. AR Quick Look with a USDA package is written as unverified (manual).
  - [x] Task 16.1. New page `docs/modules/ROOT/pages/format-usdz.adoc` and its entry in `nav.adoc`: encodings and packaging, the
    limit of 4 GiB of a package, what is written (the mapping), units and up axis, points and lines, materials and textures,
    features that are lost, reading and its limits, checks with external tools (with the result of the USDA package in Quick
    Look and what remains a manual check), sizes and speed, what is not supported, and examples of both classes.
  - [x] Task 16.2. `conversion.adoc`: the USD column and row in both tables, the rules and the writing guide, equal to
    `EXPECTED_LOST`.
  - [x] Task 16.3. `index.adoc`, `reference.adoc` (figures of Task 15), `whats-new.adoc`, `README.md` and `CHANGELOG.md`.
  - [x] Task 16.4. `CLAUDE.md`: formats, number of tests and coverage, and the table of irurueta dependencies. Run
    `/iru-update-docs`, build with `cd docs && npm run build`, and generate the Javadoc of main and tests with the command of
    `CLAUDE.md`, without errors.
