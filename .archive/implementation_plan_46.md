# Implementation plan — Extend the mesh data model: primitive types, names, PBR materials, extra attributes

## Task summary

`DataChunk`, `Material` and `Texture` can only hold indexed triangles or points, one UV set, 0-255 colours and Phong
materials. This plan extends them so that future formats (glTF, 3MF, USDZ, point clouds) and the whole content of the
current ones (OBJ groups, lines and points, PLY attributes, edges and face colours, MTL PBR statements and texture
options) can be held. Binary v3 and the JSON writer store every new field. It is part of epic #41.

Decided with the user:
- **Existing chunking does not change by default.** Splitting OBJ chunks by name, reading OBJ lines and points, and
  reading PLY edges are opt-in settings, off by default. A chunk gets a name by default only if all its faces share it.
- **The node transform is an `irurueta-geometry` `ProjectiveTransformation3D`**, exposed in public API.
- **`irurueta-algebra` 1.7.0 is declared in `pom.xml` with compile scope**, because `Matrix` is needed to rebuild the
  transform. It already arrives transitively with that version, so no new jar is added.
- **Extra attributes hold `float` values only.** PLY integers above 2^24 and `double` values lose precision (documented).
- **MTL texture options (scale, offset, wrap) and PLY per-face colours are included**, although the ticket does not list
  them, because the documentation announced them for #46.

Choices made (challenge them during review):
- **The primitive type is derived when it is not set**: `POINTS` for a chunk with vertices and no indices, `TRIANGLES`
  otherwise. Chunks made by existing code (also by custom loaders) keep their meaning.
- **Lines are independent segments** (2 indices each). An OBJ polyline becomes consecutive segments.
- **One name per chunk.** In OBJ the latest `o` or `g` statement wins.
- **PBR factors are linear `float` values** next to the Phong fields, which stay 0-255. Metallic and roughness have
  separate maps; if both refer to the same texture id, roughness is the green channel and metallic the blue one (glTF).
- **`MaterialConverter` is public** and implements the documented Phong and PBR conversion. No current writer converts;
  #47 and #48 will use it.
- **A `Texture` also has the index of its UV set** (0 or 1), because a second UV set is of no use without it.
- **PLY extra attributes are read by default** (they only fill a new getter) and can be turned off. **PLY face colours
  are opt-in**, because they change vertex sharing.
- **PBR maps rejected by `onValidateTexture` are dropped instead of failing the load**: those statements were ignored
  before, so a file that loads today must keep loading. Listeners can get more `onValidateTexture` calls than before.
- **Binary v2 cannot hold the new fields.** They are dropped (documented), but the v2 writer throws for a chunk whose
  primitive type v2 would misread as another one.
- **No v4 of the binary format**: v3 has not been released, and its readers skip unknown attributes and properties.

Not in scope: new formats and writers, reporting lost data (#47), JSON v2 and its loader (#54), scene hierarchy, normal
scale, occlusion strength, texture rotation, the other MTL options (`-bm`, `-mm`, `-blendu`...), material names in binary.

Source: GitHub issue #46
Base branch: develop
Evidence: text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "Existing loaders and tests behave the same." | existing test suite, default-settings tests of each loader, recorded `javap` comparison | Task 9, Task 10, Task 11, Task 12, Task 13, Task 14, Task 15 | text |
| 2 | "The new fields are covered by tests" | unit tests of every changed class, round-trip tests in `MeshWriterBinaryTest` | Task 1, Task 2, Task 3, Task 4, Task 15 | text |
| 3 | "... and documented in `index.adoc`." | `cd docs && npm run build`, `manual: index.adoc lists every new field` | Task 17 | none |
| 4 | "Primitive type per chunk: triangles (default), points, lines." ... "OBJ `l` / `p` and PLY `edge` can be read" | unit tests `DataChunkTest`, `LoaderOBJTest`, `LoaderPLYTest` | Task 1, Task 9, Task 13 | text |
| 5 | "Names: object or group name per chunk" | unit tests `DataChunkTest`, `LoaderOBJTest`, `LoaderSTLTest` | Task 1, Task 9, Task 11 | text |
| 6 | "PBR material fields" ... "Document the conversion between Phong and PBR used by writers." | unit tests `MaterialTest`, `MaterialConverterTest`, `MaterialLoaderOBJTest` | Task 2, Task 3, Task 10, Task 17 | text |
| 7 | "Extra per-vertex attributes: named scalar or vector arrays" ... "plus an optional second UV set" | unit tests `VertexAttributeTest`, `DataChunkTest`, `LoaderPLYTest` | Task 1, Task 12 | text |
| 8 | "Colour precision: keep `short` 0-255 colours, and consider an optional `float` colour array" | unit test `DataChunkTest` | Task 1 | text |
| 9 | "Optional node transform per chunk (a 4x4 matrix)" ... "Loaders that flatten the hierarchy apply it." | unit tests `DataChunkTest`, `BoundingBoxTest` | Task 4 | text |
| 10 | "Use `irurueta-geometry` types where they fit" ... "State the reason in the Javadoc when a local type is kept." | `manual: Javadoc of VertexAttribute and BoundingBox gives the reason` | Task 1, Task 4 | none |
| 11 | "Binary v3 (#45) and the JSON writer store the new fields." | unit tests `MeshWriterBinaryTest`, `LoaderBinaryTest`, `MeshWriterJsonTest` | Task 5, Task 6, Task 7, Task 8, Task 15 | text |
| 12 | "compare it with `javap -protected` against `develop`, and keep existing methods working" | recorded `javap -protected` comparison: only additions | Task 15 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Paths are relative to
`src/main/java/com/irurueta/geometry/io/`, and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines are
all 0 (see `CLAUDE.md`).

- `DataChunk`: `float[]` coordinates, normals and texture coordinates, `short[]` colours plus `colorComponents`, `int[]`
  indices (`null` for point clouds), bounding box and `Material`. Arrays are kept by reference.
- `Material`: Phong colours as `short` (negative means not available), specular coefficient, transparency (0 opaque to
  100), `Illumination` and 5 texture maps. `MaterialOBJ` and `Material3DS` add a name. `Texture`: id, file, size, `valid`.
- `BinaryV3Format` (constants), `BinaryV3Writer.writeChunk` / `encodeMaterial`, `BinaryV3Reader.readStoredChunk` /
  `readDescriptors` / `readChunk` / `readProperty`. Semantics 1 to 5 are known and others are skipped before any check. A
  descriptor can be larger than 32 bytes. Material properties with unknown tags are skipped, but their component type must
  be known. Primitive types other than 0 and 4 are rejected (two tests in `LoaderBinaryTest` use 1 as the invalid value).
- `ChunkSplitter` copies a fixed set of arrays into each piece, through `StoredChunk` and `StoredArray`. It is shared by
  binary v2 and v3, and takes a `primitiveSize`. Arrays added to v3 and not to the splitter are lost when splitting.
- `MeshWriterBinary.writeVersion2` writes fixed fields; `checkFitsVersion2` rejects chunks that do not fit.
- `MeshWriterJson.write` streams each field by hand. It has no string escaping. `NaN` and infinite values become
  `Float.MAX_VALUE`.
- `BoundingBox` (JSON) and `BinaryV3Writer.updateGlobalBox` unite the chunk boxes.
- `LoaderOBJ`: `setUp()` scans the whole file (counts, first positions, sampled positions) and throws when there are no
  faces. `readNextChunk()` reads faces in file order and starts a chunk when the material changes or the limit is
  reached. `countDeclaration` keeps the counts used by relative indices. `o`, `g`, `l` and `p` are ignored.
- `LoaderPLY`: each vertex property gets a buffer listener by name in `setUp()`; unknown names have none, so their value
  is read and dropped. `toDouble(DataTypePLY, ByteBuffer)` decodes any type. `searchIndexInChunk` shares vertices by
  index, or by `TexturedVertexKey` when faces have `texcoord`. The `edge` element is skipped. Without faces, vertices are
  read as a point cloud.
- `LoaderSTL`: the iterator keeps `solidName`; `getSolidName()` returns it.
- `MaterialLoaderOBJ.parseLine` ignores unknown statements. `removeTextureOptions` and `optionValues` parse and drop the
  texture options. `parseTexture` throws `InvalidTextureException` if the listener rejects a texture.
- `ProjectiveTransformation3D` (irurueta-geometry 1.7.0-SNAPSHOT): built from a 4x4 `Matrix` (column vectors, translation
  in the last column). `normalize()`, called by its own transform methods, rescales the matrix in place. So this library
  reads it through `asMatrix()` (a copy) and never calls methods that normalise it.

### Additions to binary v3 (the specification that Tasks 5, 6 and 17 implement)

Files without the new fields keep exactly the same bytes as today.

- **Primitive type** of the chunk header: `1` lines is added to `0` points and `4` triangles (values of OpenGL and glTF).
- **Component type** `5130` f64 (value of OpenGL) is added. All arrays are already aligned to 8 bytes.
- **Attribute semantics**:

| Semantic | Content | Type and components | Element count |
|---|---|---|---|
| 6 | chunk name, UTF-8 | u8 × 1 | bytes of the name |
| 7 | second texture coordinates | f32 × 2 | vertices |
| 8 | float colours | f32 × colour components (equal to those of semantic 4 if both are present) | vertices |
| 9 | transform, 4x4 in column-major order | f64 × 16 | 1 |
| 10 | extra attribute, can be repeated with different names | f32 × n | vertices |

- **Descriptor size**: 40 bytes when the chunk has extra attributes, 32 otherwise. The added fields are the name offset
  (u32 at 32, from the start of the section) and the name length in bytes (u32 at 36), both 0 for other semantics. Names
  are UTF-8, placed right after the descriptors and before the arrays.
- **Material properties**: `7` base colour (4 × f32, RGBA), `8` metallic (f32), `9` roughness (f32), `10` emissive colour
  (3 × f32), `11` alpha mode (i32: 0 opaque, 1 mask, 2 blend), `12` alpha cutoff (f32), `13` double-sided (u8). Textures
  (3 × i32, as the current ones): `21` base colour, `22` metallic, `23` roughness, `24` emissive, `25` normal, `26`
  occlusion.
- **Texture sampling**: for a map with tag `t` (16 to 26), written right after it and only when it is not the default:
  `t + 32` is scale u, v and offset u, v (4 × f32), and `t + 64` is wrap u, wrap v and UV set (3 × i32; wrap: 0 repeat, 1
  clamp to edge, 2 mirrored repeat).

## Implementation steps

Rules for every task: follow `CLAUDE.md` (very large files, conventions, Javadoc on every member, named constants and
seeded randomisers in tests). Keep all quality baselines at 0. Use JDK 21. Do not commit `build-info.properties`. Do not
change the behaviour with default settings; if an existing test must change, say why in the task note.

### Group 1 — Parallelizable: yes

- [x] **Task 1. Extend `DataChunk` with type, name, attributes, second UV set and float colours** _(java)_ - DataChunk, PrimitiveType, VertexAttribute + tests; 100% line, 100% branch; Checkstyle main/test, PMD, CPD, SpotBugs all 0.
  - [x] Task 1.1. Create the public enum `PrimitiveType` with `POINTS(0, 1)`, `LINES(1, 2)` and `TRIANGLES(4, 3)`:
    `int value()` (OpenGL and glTF value), `int verticesPerPrimitive()` and `static PrimitiveType forValue(int)` (`null`
    if unknown, like `Illumination`). Add `PrimitiveTypeTest`.
  - [x] Task 1.2. Create the public final class `VertexAttribute(String name, int components, float[] values)` with
    getters and `int getVertexCount()`. Throw `IllegalArgumentException` for a `null` or empty name, `components < 1`,
    `null` values, or a length that is not a multiple of `components`. The array is kept by reference. The Javadoc says
    why it is a local type (no dependency has named `float` arrays) and that integers above 2^24 and `double` values
    lose precision. Add `VertexAttributeTest`.
  - [x] Task 1.3. In `DataChunk.java` add `getPrimitiveType()`, `setPrimitiveType(PrimitiveType)` (`null` restores the
    derived value) and `isPrimitiveTypeAvailable()` (true when set explicitly). Derived value: `POINTS` if there are
    coordinates and no indices, otherwise `TRIANGLES`. Update the Javadoc of the indices: sets of 1, 2 or 3 indices.
  - [x] Task 1.4. Add `getName()`, `setName(String)`, `isNameAvailable()`.
  - [x] Task 1.5. Add `setSecondTextureCoordinatesData(float[])`, `getSecondTextureCoordinatesData()`,
    `isSecondTextureCoordinatesDataAvailable()`, and `setFloatColorData(float[])`, `getFloatColorData()`,
    `isFloatColorDataAvailable()`. Float colours are linear, from 0 to 1, with `getColorComponents()` values per vertex,
    and independent from the `short` colours (neither is computed from the other).
  - [x] Task 1.6. Add `addVertexAttribute(VertexAttribute)` (replaces the one with the same name), `getVertexAttributes()`
    (unmodifiable `List`, in insertion order, never `null`), `getVertexAttribute(String)` (`null` if missing),
    `removeVertexAttribute(String)` (returns `boolean`) and `areVertexAttributesAvailable()`.
  - [x] Task 1.7. Tests in `DataChunkTest`: defaults, every accessor, derived and explicit types, attribute replacement.
- [x] **Task 2. Add PBR fields to `Material` and sampling fields to `Texture`** _(java)_ - implemented, tests added (Material, Texture, AlphaMode, TextureWrapMode); Material 100% line / 84.8% branch, Texture and enums 100%; Checkstyle main/test, PMD, CPD, SpotBugs all 0.
  - [x] Task 2.1. Create the public enum `AlphaMode` (`OPAQUE(0)`, `MASK(1)`, `BLEND(2)`) and the public enum
    `TextureWrapMode` (`REPEAT(0)`, `CLAMP_TO_EDGE(1)`, `MIRRORED_REPEAT(2)`), each with `value()` and `forValue(int)`
    (`null` if unknown). Add their tests.
  - [x] Task 2.2. In `Material.java` add linear `float` factors, with a negative value meaning not available, as in the
    Phong colours. Each has a getter, a setter and `is...Available()`:
    - `setBaseColor(float red, float green, float blue, float alpha)` with one getter per component
    - `metallicFactor`, `roughnessFactor`, `alphaCutoff`
    - `setEmissiveColor(float red, float green, float blue)` with one getter per component (can be over 1)
  - [x] Task 2.3. Add `alphaMode` (`null` when not available) and `doubleSided` (`boolean`, default `false`).
  - [x] Task 2.4. Add the texture maps `baseColor`, `metallic`, `roughness`, `emissive`, `normal` and `occlusion`, with
    the same 3 methods as the current maps (`getNormalTextureMap()`...). The Javadoc of metallic and roughness explains
    the channels when both use the same texture id.
  - [x] Task 2.5. Add `boolean isPbrAvailable()`: true if any PBR factor or map is available.
  - [x] Task 2.6. In `Texture.java` add `scaleU`, `scaleV` (default 1), `offsetU`, `offsetV` (default 0), `wrapModeU`,
    `wrapModeV` (default `REPEAT`, `null` throws `IllegalArgumentException`), `textureCoordinatesSet` (default 0; other
    than 0 or 1 throws `IllegalArgumentException`) and `boolean isSamplingDefault()`. Javadoc: the sampled coordinate is
    `offset + scale * uv`.
  - [x] Task 2.7. Tests in `MaterialTest` and `TextureTest`.

### Group 2 — Parallelizable: yes

- [x] **Task 3. Convert between Phong and PBR materials** _(java)_ — `MaterialConverter` + `MaterialConverterTest` (16 tests, 100% line and branch coverage), 0 Checkstyle/PMD/CPD/SpotBugs findings.
  - [x] Task 3.1. Create the public final utility class `MaterialConverter` with `static void fillPbr(Material)` and
    `static void fillPhong(Material)`. They only fill fields that are not available, and never overwrite. The class
    Javadoc is the reference of the conversion.
  - [x] Task 3.2. Phong to PBR:
    - base colour = sRGB to linear of the diffuse colour (white if there is none), alpha = `1 - transparency / 100`
    - metallic = 0, roughness = `(2 / (Ns + 2))^(1/4)` (1 without `Ns`; negative `Ns` counts as 0)
    - alpha mode = `BLEND` if alpha is below 1 or there is an alpha map, otherwise `OPAQUE`
    - diffuse map to base colour map. The bump map is **not** used as a normal map (it holds heights).
  - [x] Task 3.3. PBR to Phong, with `lerp(a, b, t) = a + (b - a) * t`:
    - diffuse = linear to sRGB of `base * (1 - metallic)`, specular = linear to sRGB of `lerp(0.04, base, metallic)`
    - `Ns` = `2 / roughness^4 - 2`, clamped to 0-1000 (1000 for roughness 0)
    - transparency = `round((1 - alpha) * 100)`, except 0 when the alpha mode is `OPAQUE`
    - base colour map to diffuse map
    - missing factors use the glTF defaults (base colour 1, metallic 1, roughness 1). Nothing is done if
      `isPbrAvailable()` is false.
  - [x] Task 3.4. Add `MaterialConverterTest`: known values, limits (`Ns` 0 and 1000, roughness 0, metallic 1), no
    overwriting, and Phong to PBR to Phong of a non-metallic material within 1 unit of 255 per diffuse component.
- [x] **Task 4. Add the node transform to `DataChunk`** _(java)_ — `pom.xml`, `DataChunk`, `ChunkTransformer`, `BoundingBox`, `CLAUDE.md`; tests in `DataChunkTest`, `ChunkTransformerTest`, `BoundingBoxTest` (ChunkTransformer 98% line, DataChunk 99% line, BoundingBox 100%), 0 findings; dependency tree versions unchanged.
  - [x] Task 4.1. In `pom.xml` declare `com.irurueta:irurueta-algebra:1.7.0` with `compile` scope (confirmed by the user).
    Check with `mvn dependency:tree -Dincludes=com.irurueta -P '!extras'` that versions do not change.
  - [x] Task 4.2. In `DataChunk.java` add `getTransform()`, `setTransform(ProjectiveTransformation3D)` and
    `isTransformAvailable()`. Javadoc: `null` is the identity; when there is a transform, coordinates, normals and the
    bounding box are local and the transform has **not** been applied.
  - [x] Task 4.3. Create the package-private final class `ChunkTransformer`, which extracts the 16 values once through
    `asMatrix()` and works on primitive `float[]` without allocating per vertex. The Javadoc gives the reason for not
    calling the irurueta-geometry methods: they need a `Point3D` per vertex and normalise the matrix in place. It offers:
    - transforming coordinates in place, dividing by `w`
    - transforming normals in place through the plane `(n, -n·p)` multiplied by the inverse transpose (from irurueta
      algebra), normalised; it uses the positions before they are transformed
    - computing the box of the 8 transformed corners of a box
  - [x] Task 4.4. Add `public void applyTransform()` to `DataChunk`, for loaders that flatten a hierarchy: transforms
    coordinates and normals in place, recomputes the bounding box from the vertices, swaps the last two indices of each
    triangle if the determinant is negative (so the winding keeps matching the normals), and clears the transform. With a
    degenerate transform, normals are set to `null`. Triangles without indices swap their vertices in every per-vertex
    array instead. It does nothing without a transform.
  - [x] Task 4.5. `BoundingBox.add(DataChunk)` uses the transformed corners when the chunk has a transform, and its Javadoc
    says why it is kept instead of `Box3D` (see `CLAUDE.md`).
  - [x] Task 4.6. Tests in `DataChunkTest`, `ChunkTransformerTest` and `BoundingBoxTest`: translation, rotation,
    non-uniform scale, reflection, projective and degenerate matrices, a large offset (over 4,000,000), and the given
    `ProjectiveTransformation3D` is not modified.
  - [x] Task 4.7. Update `CLAUDE.md`: the dependency table (algebra is direct, `Matrix` used in main; geometry also uses
    `ProjectiveTransformation3D`) and the note about the `BoundingBox` Javadoc, which is now done.

### Group 3 — Parallelizable: no — Tasks 6 and 7 use the constants and test builder of Task 5 and share `MeshWriterBinaryTest`

- [x] **Task 5. Write the new fields in binary v3** _(java)_ - BinaryV3Format, BinaryV3Writer + tests (BinaryV3FormatTest, BinaryV3TestFileBuilder(+Test), BinaryV3WriterTest, MeshWriterBinaryTest); validated: 2982 tests pass, line coverage >=98% on touched classes, Checkstyle/PMD/CPD/SpotBugs 0.
  - [x] Task 5.1. Add the constants of the layout above to `BinaryV3Format.java` and their literals to
    `BinaryV3FormatTest`.
  - [x] Task 5.2. Extend the test helper `BinaryV3TestFileBuilder` (literal values, not the constants of the class) with
    the new semantics, 40-byte descriptors, names, f64 arrays and material properties, plus corrupted versions of them.
    Extend its test.
  - [x] Task 5.3. `BinaryV3Writer.writeChunk`: write the type of `getPrimitiveType()` and the new arrays. Validate lengths
    against the vertex count, and the number of indices against `verticesPerPrimitive()` (also the vertex count when
    there are no indices). Throw `LoaderException` as the current checks do.
  - [x] Task 5.4. `BinaryV3Writer.encodeMaterial`: write the PBR properties and the sampling properties that are not the
    default. `updateGlobalBox` uses the transformed corners (`ChunkTransformer`).
  - [x] Task 5.5. Tests in `BinaryV3WriterTest` and `MeshWriterBinaryTest` at byte level, in both byte orders, with and
    without CRC. One test checks that a chunk without new fields has 32-byte descriptors and the same bytes as before.
- [x] **Task 6. Read and split the new fields** _(java)_ - implemented, tests added (LoaderBinaryTest, BinaryV3ReaderTest, ChunkSplitterTest); ChunkSplitter, BinaryV3Reader, LoaderBinary changed; validated: 2982 tests pass, line coverage >=98% on touched classes, Checkstyle/PMD/CPD/SpotBugs 0.
  - [x] Task 6.1. `ChunkSplitter.StoredChunk`: replace `primitiveSize` by `PrimitiveType`, and add the name, the transform,
    the second texture coordinates, the float colours and the list of extra attributes (name plus `StoredArray`). Every
    piece gets the type, name and transform, and its part of each array. The v2 layout in `LoaderBinary` passes none.
  - [x] Task 6.2. `BinaryV3Reader`: accept lines, read the new semantics and properties, and set the explicit primitive
    type. Validate with `long` arithmetic before allocating: names inside the section, after the descriptors, not empty
    and at most 65535 bytes; no repeated attribute name; one transform of 16 finite values; matching colour components.
    Any violation throws `LoaderException`. Semantics over 10 are still skipped.
  - [x] Task 6.3. `readProperty` reads the PBR and sampling properties. A sampling property without its texture, an unknown
    alpha mode, wrap mode or UV set throws `LoaderException`. Merge the repeated cases into helpers (CPD stays at 0).
  - [x] Task 6.4. Tests in `LoaderBinaryTest`, `BinaryV3ReaderTest` and `ChunkSplitterTest`: every field in both byte
    orders, every corrupted version, and splitting chunks of lines, points and triangles with all the new arrays. The two
    tests that use primitive type 1 as invalid use 2 instead.
- [x] **Task 7. Protect binary v2 from primitive types it cannot hold** _(java)_
  - [x] Task 7.1. `MeshWriterBinary.checkFitsVersion2` throws `LoaderException` (message: write version 3 instead) when the
    type is not `TRIANGLES` with indices or `POINTS` without them. A chunk without vertices and indices is still written.
  - [x] Task 7.2. The class Javadoc lists the fields that v2 drops. Tests in `MeshWriterBinaryTest`: lines throw, indexed
    points throw, a chunk with a name and attributes is written without them.

### Group 4 — Parallelizable: yes

Each task edits its own classes and test classes.

- [x] **Task 8. Write the new fields in JSON** _(java)_ — implemented (`JsonText`, `MeshWriterJson`) with tests; validated: JsonText 100%/100% line/branch, MeshWriterJson 100%/94.9%; Checkstyle (main+test), PMD, CPD, SpotBugs 0; 3164 tests pass
  - [x] Task 8.1. Create the package-private final class `JsonText` with `static String quote(String)` (RFC 8259 escaping
    of quotes, backslashes and control characters). Add `JsonTextTest`.
  - [x] Task 8.2. `MeshWriterJson` writes, only when available and after the existing fields of the chunk: `"name"`,
    `"primitiveType"` (`"POINTS"` or `"LINES"`; triangles are not written), `"vertexTextureCoords2"`,
    `"vertexFloatColors"` (with `"colorComponents"` if it was not written), `"attributes"` (`name`, `components`,
    `values`) and `"transform"` (16 numbers in column-major order). Arrays are streamed, with the existing `NaN` rule.
  - [x] Task 8.3. `writeMaterial` writes `baseColor`, `metallic`, `roughness`, `emissiveColor`, `alphaMode`, `alphaCutoff`,
    `doubleSided` (only `true`), the ids of the 6 new maps (`normalTextureId`...) and, for each map whose sampling is not
    the default, an object such as `"normalTextureSampling": {"scale", "offset", "wrap", "textureCoordinatesSet"}`.
  - [x] Task 8.4. Extract helpers for the repeated array loops. Tests in `MeshWriterJsonTest`: every field, a name with
    quotes and non-ASCII text, separators when only some fields are present, and an unchanged output for a triangle mesh.
- [x] **Task 9. Read names, lines and points in `LoaderOBJ`** _(java)_ - LoaderOBJ + LoaderOBJTest (24 tests added); validated: LoaderOBJ 99.6%/98.2%; Checkstyle (main+test), PMD, CPD, SpotBugs 0; 3164 tests pass.
  - [x] Task 9.1. Keep the latest `o` or `g` argument while reading faces (`g` without arguments goes back to the latest
    `o`, or to no name). `setUp()` records the name in force at the position where reading starts. By default the chunk
    gets the name if all its faces share it, otherwise `null`, and chunks are split exactly as now.
  - [x] Task 9.2. Add `DEFAULT_SPLIT_BY_NAME_ENABLED = false`, `isSplitByNameEnabled()` and
    `setSplitByNameEnabled(boolean)` (`LockedException`). When enabled, a face with another name starts a new chunk.
  - [x] Task 9.3. Add `DEFAULT_LINES_AND_POINTS_ENABLED = false`, `isLinesAndPointsEnabled()` and
    `setLinesAndPointsEnabled(boolean)` (`LockedException`). When enabled, `setUp()` counts `l` and `p` statements, and the
    chunks of lines and then those of points follow those of faces, each kind read in its own pass from its first
    statement. A file without faces is then valid if it has lines or points; otherwise it still throws.
  - [x] Task 9.4. Each pass restores the counts for relative indices, the material and the name in force at its start
    (recorded by `setUp()`, constant memory). Chunks also change with the material and, if enabled, the name. A polyline
    of `n` vertices becomes `n - 1` segments, and a long statement continues in the next chunk from the same vertex
    without keeping it twice in memory. Less than 2 vertices in `l`, or a limit below 2, throws `LoaderException`.
  - [x] Task 9.5. These chunks have an explicit primitive type and indices, no normals, and texture coordinates only if
    the statement has them. Vertex reuse follows `allowDuplicateVerticesInChunk`. Progress counts all the statements.
  - [x] Task 9.6. Tests in `LoaderOBJTest`: defaults give the same chunks as before for a file with `o`, `g`, `l` and `p`;
    shared and mixed names; splitting by name and material; relative indices in lines; a polyline over the limit; a file
    with only lines or only points; setters while locked.
- [x] **Task 10. Read PBR statements and texture options in `MaterialLoaderOBJ`** _(java)_ — implemented in `MaterialLoaderOBJ`, tests in `MaterialLoaderOBJTest`; validated: MaterialLoaderOBJ 100%/98.3%; Checkstyle (main+test), PMD, CPD, SpotBugs 0; 3164 tests pass.
  - [x] Task 10.1. Read `Pm`, `Pr`, `Ke`, `map_Pm`, `map_Pr`, `map_Ke` and `norm` into metallic, roughness, emissive and
    their maps. A map rejected by `onValidateTexture` is left out instead of failing the load. Malformed numbers in these
    statements are ignored, because they were ignored before.
  - [x] Task 10.2. Replace `removeTextureOptions` by a parser that also fills the `Texture`: `-s u v w` and `-o u v w`
    (missing `v`: 1 for scale, 0 for offset; `w` dropped) and `-clamp on` (`CLAMP_TO_EDGE` in both directions). The other
    options are still parsed and dropped, and file names are extracted as now.
  - [x] Task 10.3. Set the options before calling `onValidateTexture`. Tests in `MaterialLoaderOBJTest`: each statement,
    each option for old and new maps, combined options, names with spaces, rejected maps.
- [x] **Task 11. Set the solid name in the chunks of `LoaderSTL`** _(java)_ — implemented, tests added; validated: LoaderSTL 98.8%/97.9%; Checkstyle (main+test), PMD, CPD, SpotBugs 0; 3164 tests pass.
  - [x] Task 11.1. Call `setName` with the solid name when it is not `null` or empty. `getSolidName()` does not change.
  - [x] Task 11.2. Tests in `LoaderSTLTest`: several named solids, a solid split in several chunks, no name, binary file.
- [x] **Task 12. Read extra vertex attributes in `LoaderPLY`** _(java)_ - LoaderPLY, LoaderPLYTest, PLYTestFileBuilder; implemented, tests added; validated: LoaderPLY 97.0%/88.2%; Checkstyle (main+test), PMD, CPD, SpotBugs 0; 3164 tests pass.
  - [x] Task 12.1. Add `DEFAULT_EXTRA_ATTRIBUTES_ENABLED = true`, `isExtraAttributesEnabled()` and
    `setExtraAttributesEnabled(boolean)` (`LockedException`).
  - [x] Task 12.2. In `setUp()`, every scalar vertex property without another meaning becomes a `VertexAttribute` of 1
    component with the name of the property, read by one listener that uses `toDouble`. List properties are still dropped.
    A repeated property name keeps the first one.
  - [x] Task 12.3. Allocate, grow and trim one `float[]` per attribute together with the other vertex arrays, only when
    there are attributes. Point clouds set the explicit type `POINTS`.
  - [x] Task 12.4. Tests in `LoaderPLYTest` with `PLYTestFileBuilder` (extended if needed): every data type in ASCII and
    both binary orders, faces and point clouds, shared vertices, several chunks, the names of a Gaussian splat file
    (`f_dc_0`, `opacity`, `rot_0`...), and the setting turned off.

### Group 5 — Parallelizable: no — both tasks edit `LoaderPLY` and `LoaderPLYTest`, after Task 12

- [x] **Task 13. Read the `edge` element in `LoaderPLY`** _(java)_ - LoaderPLY, LoaderPLYTest, LoaderPLYElementOrderTest; implemented, tests added; validated with Group 5: LoaderPLY.LoaderIteratorPLY 97.8% line / 94.2% branch, Checkstyle (main+test), PMD, CPD, SpotBugs 0, Javadoc clean.
  - [x] Task 13.1. Add `DEFAULT_EDGES_ENABLED = false`, `isEdgesEnabled()` and `setEdgesEnabled(boolean)`
    (`LockedException`). When disabled, the element is skipped as now, with no extra scan of the file.
  - [x] Task 13.2. When enabled, find the position of the `edge` element wherever it is. After the faces (or the points of
    a point cloud), return chunks of type `LINES` from the scalar properties `vertex1` and `vertex2`. They have the same
    vertex data as the other chunks, share vertices as faces do, and respect the limit. Other properties are dropped.
  - [x] Task 13.3. Throw `LoaderException` if `vertex1` or `vertex2` is missing, an index is out of range, the data is
    truncated, or the limit is below 2. `hasNext()` and the progress include the edges.
  - [x] Task 13.4. Tests in `LoaderPLYTest` and `LoaderPLYElementOrderTest`: ASCII and binary, any element order, point
    cloud with edges, several chunks, errors, and the default unchanged.
- [x] **Task 14. Read per-face colours in `LoaderPLY`** _(java)_ - LoaderPLY, LoaderPLYTest; implemented, tests added; validated with Group 5: LoaderPLY.LoaderIteratorPLY 97.8% line / 94.2% branch, Checkstyle (main+test), PMD, CPD, SpotBugs 0, Javadoc clean.
  - [x] Task 14.1. Add `DEFAULT_FACE_COLORS_ENABLED = false`, `isFaceColorsEnabled()` and `setFaceColorsEnabled(boolean)`
    (`LockedException`).
  - [x] Task 14.2. When enabled and the faces have `red`, `green` and `blue` (and optionally `alpha`), each vertex takes the
    colour of its face, which wins over the vertex colour. Two faces share a vertex only if they also have the same
    colour: extend `TexturedVertexKey` with the packed colour, used only when needed. Values are converted as vertex
    colours are.
  - [x] Task 14.3. Tests in `LoaderPLYTest`: RGB and RGBA, properties before and after the index list, with `texcoord`,
    with vertex colours, duplicates allowed or not, the limit of vertices, edges enabled too, and the default unchanged.

### Group 6 — Parallelizable: no — Task 16 measures the code that Task 15 may fix

- [x] **Task 15. Check the whole model and the public API** _(java)_ - MeshWriterBinaryTest, LoaderOBJTest, CLAUDE.md; 3257 tests pass, line coverage 98.91%, branch coverage 93.91%, Checkstyle (main+test), PMD, CPD, SpotBugs 0.
  - [x] Task 15.1. Round-trip tests in `MeshWriterBinaryTest`: a mocked `Loader` returning chunks with every new field,
    written as v3 and loaded with `LoaderBinary`, whole and split; and OBJ, PLY and STL files with names, lines, edges,
    attributes and face colours through binary v3. Also a regression test in `LoaderOBJTest` (files ending exactly after
    the last face, with and without line terminator, LF and CRLF, default settings): the end-of-file check of the OBJ read
    loop behaves as on `develop` for valid files.
  - [x] Task 15.2. Compare `javap -protected` of every class with `develop`. Only additions are allowed. Record the list of
    additions in this task for the pull request.
    - Result: no public or protected member was changed or removed. Only change that is not an addition: the accessor
      `primitiveSize()` of the package-private record `ChunkSplitter.StoredChunk` is replaced by `primitiveType()` (internal,
      not public API).
    - New public types: `AlphaMode` (enum), `MaterialConverter`, `PrimitiveType` (enum: POINTS, LINES, TRIANGLES),
      `TextureWrapMode` (enum), `VertexAttribute` (name, components, values, `getVertexCount()`).
    - `DataChunk` (+21): `get/setPrimitiveType`, `isPrimitiveTypeAvailable`, `get/setName`, `isNameAvailable`,
      `set/getSecondTextureCoordinatesData`, `isSecondTextureCoordinatesDataAvailable`, `set/getFloatColorData`,
      `isFloatColorDataAvailable`, `addVertexAttribute`, `getVertexAttributes`, `getVertexAttribute(String)`,
      `removeVertexAttribute`, `areVertexAttributesAvailable`, `get/setTransform` (`ProjectiveTransformation3D`),
      `isTransformAvailable`, `applyTransform`.
    - `Material` (+58): base colour R/G/B/A (+ `setBaseColor`, availability), metallic and roughness factors, alpha cutoff,
      emissive colour R/G/B (+ `setEmissiveColor`), `AlphaMode`, double sided, texture maps base colour, metallic,
      roughness, emissive, normal and occlusion (get/set/available each), `isPbrAvailable`.
    - `Texture` (+15): scale U/V, offset U/V, wrap mode U/V, `get/setTextureCoordinatesSet`, `isSamplingDefault`.
    - `LoaderOBJ` (+6): `DEFAULT_SPLIT_BY_NAME_ENABLED`, `DEFAULT_LINES_AND_POINTS_ENABLED`, `is/setSplitByNameEnabled`,
      `is/setLinesAndPointsEnabled`.
    - `LoaderPLY` (+9): `DEFAULT_EXTRA_ATTRIBUTES_ENABLED`, `DEFAULT_EDGES_ENABLED`, `DEFAULT_FACE_COLORS_ENABLED`,
      `is/setExtraAttributesEnabled`, `is/setEdgesEnabled`, `is/setFaceColorsEnabled`.
    - Other classes (`LoaderSTL`, `LoaderBinary`, `MeshWriterBinary`, `MeshWriterJson`, `MaterialLoaderOBJ`, `BoundingBox`,
      binary v3 classes): no public or protected change.
  - [x] Task 15.3. Run the whole suite, coverage and static analysis: all baselines at 0, and line and branch coverage not
    below those in `CLAUDE.md`. Update the counts in `CLAUDE.md`. Measured: 3257 tests, 98.91% line, 93.91% branch;
    `CLAUDE.md` updated.
- [x] **Task 16. Measure times and memory against `develop`** _(java)_ - no change in `src`; benchmark classes and files only in the scratchpad (deleted afterwards).
  - [x] Task 16.1. With generated files and the benchmark classes outside the repository (scratchpad), compare `develop`
    and this branch with `-Xmx200m`: a binary PLY over 2 GB and an ASCII PLY with faces in random order, an OBJ with
    millions of faces in random order, and loading and writing binary v3.
  - [x] Task 16.2. Measure also what the new features cost: a PLY with 59 extra attributes (Gaussian splat), an OBJ with
    millions of lines, edges and face colours enabled.
  - [x] Task 16.3. Loads with default settings and files without new data must stay within 5% of `develop`; fix any larger
    slowdown. Record the table in this task for the pull request, and delete the generated files.
    - Setup: JDK 21, `-Xmx200m`, one JVM per run, `develop` and branch interleaved, median of 5 runs (3 for the 2.3 GB
      loads; 6 for writing it). Time is the wall time of `load()` plus iterating every chunk (or of `write()`), without JVM
      start. "Live" is the largest heap used after any GC (from GC notifications), as evidence of memory; GC time is the
      median total. Both builds returned identical chunk, vertex and index counts in every scenario, and wrote byte-identical
      v3 files.
    - Default settings, files without new data (`develop` -> branch):

      | Scenario | develop (ms) | branch (ms) | Delta | Live MB (dev / branch) |
      |---|---|---|---|---|
      | Load binary PLY 2.3 GB (56M vertices, 112M faces) | 26240 | 25429 | -3.1% | 23 / 23 |
      | Load ASCII PLY, 1.44M vertices, 2.9M faces in random order | 8170 | 8383 | +2.6% | 32 / 33 |
      | Load OBJ, 1.44M vertices, 2.9M faces in random order | 5657 | 5622 | -0.6% | 25 / 25 |
      | Load binary PLY, 4.8M vertices, 9.7M faces (colours) | 2014 | 1961 | -2.6% | 32 / 32 |
      | Load binary PLY with 4 unknown scalar vertex properties | 1986 | 2003 | +0.9% | 22 / 33 |
      | Load binary PLY with face colours and edges, default (ignored) | 484 | 486 | +0.4% | 32 / 27 |
      | Load OBJ with 3M `l` lines, default (ignored) | 2765 | 2567 | -7.2% | 19 / 19 |
      | Write v3 from the 2.3 GB PLY | 28750 | 30150 | +4.9% (noise: develop runs 25.5 to 37.8 s) | 23 / 23 |
      | Write v3 from the binary PLY of 4.8M vertices | 2541 | 2527 | -0.6% | 33 / 33 |
      | Write v3 from the random OBJ | 5716 | 5668 | -0.8% | 26 / 26 |
      | Write v3 from the random ASCII PLY | 8666 | 8752 | +1.0% (runs vary 7.3 to 10.1 s) | 33 / 34 |
      | Load v3 of the 2.3 GB PLY (1.6 GB file) | 368 | 364 | -1.1% | 8 / 8 |
      | Load v3, 4.8M vertices | 60 | 59 | -1.7% | 6 / 6 |
      | Load v3 of the random OBJ (120 MB file) | 42 | 46 | +9.5% in ms, 4 ms fixed cost | 6 / 7 |

      The last row is a start-up cost (more classes loaded), not a throughput loss: over 15 runs it is 42-43 ms against
      46-47 ms, the same code reading the 1.6 GB v3 file takes the same time on both builds, and the v3 files are
      byte-identical. GC counts are identical in every row except the scalar PLY (24 / 29 ms of GC).
    - Default settings where the new default reads more: the PLY extra attributes are on by default.
      - Plain PLY with 4 unknown scalar vertex properties, 5M vertices: time +0.9% (within noise), live heap 22 -> 33 MB,
        because every chunk now keeps the attribute values (4 floats per vertex). `extraAttributesEnabled=false` restores
        `develop`: 1930 ms and 22 MB.
      - PLY with 62 float properties per vertex (59 extra, Gaussian splat), 1M vertices, no faces: **216 ms and 0 MB on
        `develop` (properties skipped) -> 565 ms (+162%) and 81 MB on this branch** with the default. With
        `extraAttributesEnabled=false`: 228 ms, 0 MB (as `develop`). The 5% target does not hold for this file, which is
        precisely a file with data that is new in this branch; it is the consequence of the decision "PLY extra attributes
        are read by default". Callers that only need positions and want the old speed turn it off.
    - New features (branch only; times in ms, live MB):

      | Scenario | Time | Live MB | Compared with the default of the same file |
      |---|---|---|---|
      | Splat PLY, 59 extra attributes, 1M vertices, loaded | 565 | 81 | see above |
      | Splat PLY written to v3 | 737 | 57 | v3 file 245 MB |
      | Splat v3 loaded | 58 | 62 | |
      | PLY 1M vertices, 2M faces, 3M edges, edges on | 1174 | 32 | 486 ms ignored (edges become a second set of chunks) |
      | Same file, edges and face colours on | 1607 | 45 | face colours split vertex sharing: 9.0M vertices instead of 1.0M |
      | OBJ with 3M `l` statements, lines and points on | 6313 | 21 | 2567 ms ignored; 276 chunks instead of 92 |
      | OBJ, 2.9M random faces, split by name on | 5521 | 25 | 5622 ms off (no names in the file: no extra cost) |
    - Slowdown over 5% with default settings and files without new data: none that is throughput. No change in `src`; the
      quality baselines and tests were therefore not re-run for this task.
    - Generated files (2.3 GB PLY, v3 files, others) and the `develop` worktree were deleted.

### Group 7 — Parallelizable: yes (one task)

- [x] **Task 17. Update the documentation** _(docs)_ - index, format-binary, format-json, format-obj, format-ply, format-stl, whats-new, CHANGELOG.md; `npm run build` without errors or warnings; Mermaid static and parse check passed (2 diagrams; `--render` not run, no Chrome for puppeteer).
  - [x] Task 17.1. Run `/iru-update-docs`. `docs/modules/ROOT/pages/index.adoc` gets a "Data model" section with every
    field of `DataChunk`, `Material` and `Texture`, the units and defaults, which loader fills each one, which writer keeps
    it, the meaning of the transform and `applyTransform()`, and the Phong and PBR conversion formulas.
  - [x] Task 17.2. `format-binary.adoc`: the additions to the v3 specification and the fields that v2 drops.
    `format-json.adoc`: the new output fields.
  - [x] Task 17.3. `format-obj.adoc`, `format-ply.adoc` and `format-stl.adoc`: the "What is read" tables, the new settings,
    the precision of attributes, the memory that attributes need per chunk, and no remaining "planned, see #46".
  - [x] Task 17.4. `whats-new.adoc` and `CHANGELOG.md`: the additions, and the extra `onValidateTexture` calls for PBR
    maps.
  - [x] Task 17.5. Build with `cd docs && npm run build`, without errors or warnings.
