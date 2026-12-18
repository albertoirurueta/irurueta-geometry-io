# Implementation plan — Writers for OBJ, PLY and STL, lost-data report and conversion compatibility docs

## Task summary

A mesh can be read from OBJ, STL, PLY and binary, but only written to binary or JSON. This plan adds `WriterOBJ`,
`WriterPLY` and `WriterSTL`, makes every writer report the data that its format cannot hold (with a strict option that
throws instead), and documents what each conversion keeps and loses. It is part of epic #41.

Decided with the user:
- **`WriterOBJ` supports both outputs**: a `File` (the `.mtl` and the textures go next to the `.obj`) and an
  `OutputStream` with a `WriterListenerOBJ` that supplies the stream of the `.mtl` and of each texture.
- **All writers report lost data**, also `WriterBinary` and `WriterJson`. The bytes they write do not change.
- **Vertex colours in OBJ (`v x y z r g b`) and facet colours in binary STL (VisCAM) are off by default**, and are
  reported as lost unless the option is on.

Choices made (challenge them during review):
- **The report is a listener callback plus a getter.** `write()` keeps returning `void`, so the public API only grows:
  `Writer.getLostFeatures()`, `Writer.isStrict()` / `setStrict(boolean)` and the `default` method
  `WriterListener.onFeatureLost(Writer, MeshFeature)`, called once for each feature and `write()`.
- **Strict throws `LostDataException`, a subclass of `LoaderException`**, so `write()` declares nothing new. It throws
  when the first lost feature is found, so the output can be incomplete (documented), as after any other failure.
- **The report covers what the writer receives**, so what a loader does not return (polygons already triangulated, OBJ
  smoothing groups, opt-in loader settings left off) is documented in the matrix page and is not reported.
- **`WriterPLY` and `WriterSTL` also accept a `File` or an `OutputStream`**, like `WriterOBJ`.
- **PLY is staged in a temporary binary v3 file** (written by `BinaryV3Writer`, read back with `LoaderBinary`) instead
  of loading the source twice: the source is parsed once, listeners are called once, memory is bounded by a chunk, and
  no new staging format is needed. It needs free disk space of about the size of the mesh.
- **Binary STL written to a `File` patches the facet count at the end**; written to a stream, it stages the facets.
- **PLY is binary little-endian by default**, with `u`/`v` texture coordinates. STL is binary by default.
- **Group names use `g`, not `o`**: a bare `g` is the only way to say that the next chunk has no name.
- **Transforms are applied (baked)** into coordinates and normals by OBJ, PLY and STL, on a copy. They are not reported
  as lost, because the geometry is kept. Binary v2 drops them, so it reports them.
- **PBR base colour is approximated in OBJ with `MaterialConverter.fillPhong`** and still reported as lost, because it is
  not the same data.
- **New writers find materials and textures by themselves when there is no listener**, in the folder of the source OBJ or
  PLY. Binary and JSON keep ignoring them (existing behaviour, with tests) but now report them.

Not in scope: the JSON loader and JSON v2 (#54), other formats, changes in how loaders read files.

Source: GitHub issue #47
Base branch: develop
Evidence: text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "Round-trip tests for OBJ to OBJ, PLY to PLY and STL to STL, and cross-format tests, check geometry within a float tolerance." | unit tests `WriterOBJTest`, `WriterPLYTest`, `WriterSTLTest`, `FormatConversionTest` | Task 7, Task 8, Task 9, Task 10 | text |
| 2 | "The lost-data report lists exactly the features that the matrix marks as lost." | unit test `FormatConversionTest` (every loader and writer pair) | Task 1, Task 3, Task 4, Task 10, Task 12 | text |
| 3 | "The new docs page is built with `cd docs && npm run build`." | `cd docs && npm run build` | Task 12 | text |
| 4 | "`WriterOBJ`: `v`, `vt`, `vn`, `f`, `o`/`g` per chunk, and `usemtl`. The chunk indices are offset into the global OBJ numbering." plus the `.mtl`, the textures and optional vertex colours | unit tests `WriterOBJTest`, `MaterialWriterOBJTest`, `TextureOutputTest` | Task 5, Task 6, Task 7 | text |
| 5 | "`WriterPLY`: ASCII and binary (little- and big-endian). Write positions, normals, colours, texture coordinates [...], faces, and `comment TextureFile`." | unit test `WriterPLYTest`, parameterised by storage mode | Task 8 | text |
| 6 | "`WriterSTL`: ASCII and binary. Writes a triangle soup with facet normals, optionally VisCAM colour [...] Point and line chunks cannot be written and are reported as lost." | unit test `WriterSTLTest` | Task 9 | text |
| 7 | "When a target format cannot hold some data, the writer goes on and reports what was dropped" | unit tests of each writer, `WriterTest` | Task 1, Task 3, Task 4, Task 7, Task 8, Task 9 | text |
| 8 | "A strict option makes the writer throw instead." | unit tests of each writer, `WriterTest` | Task 1, Task 3, Task 4, Task 7, Task 8, Task 9 | text |
| 9 | "Add `docs/modules/ROOT/pages/conversion.adoc` with two tables, and link it from every format page and from the navigation" | `manual: both tables exist and every format page and nav.adoc link to it` | Task 12 | none |
| 10 | derived: very large meshes are written with bounded memory (project rule "Very large files") | benchmark with `-Xmx200m` and an output over 2 GB | Task 11 | text |
| 11 | derived: the public API only grows and existing output files do not change | `javap -protected` against `develop`; byte comparison of binary and JSON files | Task 11 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Main paths are relative to
`src/main/java/com/irurueta/geometry/io/`, and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines are
all 0 (see `CLAUDE.md`); tests follow the conventions written there.

- `Writer`: abstract, with `loader`, `stream`, `listener`, `locked` and `ignoreTextureValidation`. `write()` and
  `processTextureFile(Texture, File)` are abstract. Its inner `Listeners` adapts the loader callbacks:
  `onMaterialLoaderRequested` returns `null` without a listener or file (materials are then ignored);
  `onValidateTexture` and `onTextureDataAvailable` call `processTextureFile`. `writePlyTextures()` requests the images of
  PLY files and sets the diffuse map to `null` when there is none.
- `WriterBinary.write()` and `WriterJson.write()` repeat the same life cycle: ready and locked checks, `onWriteStart`,
  `loader.setListener`, iterate, `onWriteEnd`, and in `finally` `loader.abandonLoading()` and unlock. `WriterBinary` has
  the check that the output is not the file being read (`isLoaderFile`).
- Textures arrive **while `loader.load()` runs** (OBJ) or just after it (binary, PLY), so always before the first chunk.
  Textures from binary files have an id but no file name.
- `DataChunk` has positions, normals, two UV sets, `short` and `float` colours, indices, primitive type, name, extra
  attributes, transform and material. `applyTransform()` changes the arrays in place.
- `BinaryV3Writer(File, ByteOrder, boolean)` with `writeChunk` / `finish`, has private static checks of array lengths and
  indices (`checkVertexCount`, `checkLength`, `checkIndices`).
- `MaterialConverter.fillPhong` / `fillPbr`: no writer calls them.
- How the loaders read what will be written (the new writers must match it):
  - `MaterialLoaderOBJ` **truncates** `Ka`, `Kd`, `Ks`: `(short) (v * 255)`. Writing `c / 255f` can read back `c - 1`.
  - `TextLines`: a trailing `\` joins lines, and `argumentsOf` returns `null` for a keyword without arguments, so a bare
    `usemtl` is ignored, while a bare `g` goes back to the name of the latest `o`.
  - `LoaderOBJ` fails if `mtllib` names a missing file. It reads `l` and `p` only with `linesAndPointsEnabled`, never
    reads normals for them, and fails for a file without faces, lines or points. Colours from 0 to 1 are rounded.
  - `LoaderPLY` reads several `TextureFile` comments and selects one with the face property `texnumber`, which is ignored
    when there is only one texture. Unknown scalar `float` vertex properties become one-component attributes. A file
    without faces is a point cloud, and `edge` is read only with `edgesEnabled`.
  - `LoaderSTL`: without `COLOR=` in the header, bit 15 set means a colour, with blue in the lowest 5 bits, then green and
    red. Each channel is read as `round(v * 255 / 31)`. An ASCII solid name becomes the chunk name.

### Features (the specification that Tasks 1, 3, 4, 7, 8, 9, 10 and 12 implement)

A feature is *present* in a chunk as follows, and is *lost* when it is present and the output does not hold it.

| `MeshFeature` | Present when |
|---|---|
| `NORMALS`, `TEXTURE_COORDINATES`, `SECOND_TEXTURE_COORDINATES`, `VERTEX_COLORS`, `FLOAT_COLORS` | the array is available |
| `COLOR_ALPHA` | 4 colour components and any alpha is not 255 |
| `POINTS`, `LINES` | `getPrimitiveType()` of a chunk that has vertices |
| `NAMES` | the chunk has a name |
| `EXTRA_ATTRIBUTES`, `TRANSFORMS` | any attribute, or a transform, is available |
| `MATERIALS` | the material has a Phong colour, specular coefficient, transparency or illumination |
| `MATERIAL_NAMES` | `MaterialOBJ` or `Material3DS` with a name |
| `PBR_MATERIALS` | `isPbrAvailable()`, an alpha mode or double sided |
| `TEXTURES` | the material has any texture map |
| `TEXTURE_SAMPLING` | a texture map has `isSamplingDefault() == false` |

| Target | Always lost if present | Lost in some cases |
|---|---|---|
| Binary v3 | `MATERIAL_NAMES` | `TEXTURES`: image not stored |
| Binary v2 | `MATERIAL_NAMES`, `NAMES`, `SECOND_TEXTURE_COORDINATES`, `FLOAT_COLORS`, `EXTRA_ATTRIBUTES`, `TRANSFORMS`, `PBR_MATERIALS`, `TEXTURE_SAMPLING` | `TEXTURES`: image not stored. Lines still throw `LoaderException` |
| JSON v1 | `MATERIAL_NAMES` | `TEXTURES`: image not embedded and no remote URL or id |
| OBJ | `SECOND_TEXTURE_COORDINATES`, `FLOAT_COLORS`, `COLOR_ALPHA`, `EXTRA_ATTRIBUTES` | `VERTEX_COLORS`: option off. `NORMALS` of lines and points. `TEXTURE_COORDINATES` of points. `PBR_MATERIALS`: anything but metallic, roughness, emissive and their maps and the normal map. `TEXTURE_SAMPLING`: wrap modes that are not both `REPEAT` or both `CLAMP_TO_EDGE`, or UV set 1. `TEXTURES`: a map without any file name, or an occlusion map. `MATERIALS`, `MATERIAL_NAMES`, `TEXTURES`: no output for the `.mtl` |
| PLY | `SECOND_TEXTURE_COORDINATES`, `FLOAT_COLORS`, `NAMES`, `MATERIALS`, `MATERIAL_NAMES`, `PBR_MATERIALS`, `TEXTURE_SAMPLING` | `TEXTURES`: any map that is not the diffuse one (or the base colour one if there is no diffuse), or without file name. `POINTS`: the file also has faces or edges |
| STL | everything but positions, `NORMALS`, `NAMES`, `VERTEX_COLORS` and `TRANSFORMS` | `NAMES`: binary. `VERTEX_COLORS`: ASCII, option off, or a colour that changes when stored. `NORMALS`: the three normals of a facet differ. `POINTS` and `LINES` chunks are skipped |

Also, for every target, `MATERIALS` is lost when the source OBJ has an `mtllib` that could not be loaded.

## Implementation steps

Every task is implemented in Java 21 with Javadoc on every member and JUnit 5 and Mockito tests. Paths are relative as
above. Temporary files in tests use `@TempDir`. Delegate running tests to the `iru-gate-runner` agent
(`iru-java-test` with the selector of the test class), so that their output does not fill the main conversation.

### Group 1 — Parallelizable: yes

- [x] **Task 1. Lost-data report and shared life cycle in `Writer`** _(java)_ — implemented (MeshFeature, LostDataException, MeshFeatures, WriterListener, Writer, LoaderOBJ and tests) — Writer 100% line / 93.9% branch, MeshFeatures 100% / 79.3%, full suite 3362 tests green, no new Checkstyle/PMD/CPD/SpotBugs findings.
  - [x] Task 1.1. Create the public enum `MeshFeature` (`MeshFeature.java`) with the 16 values of the table above, and
    `MeshFeatureTest`.
  - [x] Task 1.2. Create `LostDataException extends LoaderException` (`LostDataException.java`) with a constructor
    `(MeshFeature feature)` that builds the message and a getter `getFeature()`, and `LostDataExceptionTest`.
  - [x] Task 1.3. Create the package-private final class `MeshFeatures` with
    `static EnumSet<MeshFeature> of(DataChunk chunk)`, which implements the "Present when" table (an empty set for a
    chunk without data), and `MeshFeaturesTest` with one test for each feature, present and absent.
  - [x] Task 1.4. Add `default void onFeatureLost(final Writer writer, final MeshFeature feature) { }` to
    `WriterListener`. It must be a default method, so that existing listeners compile.
  - [x] Task 1.5. In `Writer`, add the public methods `isStrict()`, `setStrict(boolean)` (throws `LockedException`, default
    `false`, constant `DEFAULT_STRICT`) and `Set<MeshFeature> getLostFeatures()` (unmodifiable copy of the last
    `write()`, kept after a failure). Add package-private:
    ```java
    void reportLost(MeshFeature feature) throws LostDataException;  // once per feature: listener, then throws if strict
    void recordLost(MeshFeature feature);   // same, for loader callbacks that cannot throw: keeps the failure pending
    void throwPendingLoss() throws LostDataException;               // called after load() and before each chunk
    ```
  - [x] Task 1.6. In `Writer`, add the package-private template that the writers share:
    ```java
    final void runWriting(WritingOperation operation)
            throws LoaderException, IOException, NotReadyException, LockedException;
    ```
    It does the checks, clears the lost features, resets `ignoreTextureValidation`, calls `onWriteStart`, sets the loader
    listener, runs the operation, calls `onWriteEnd`, wraps unexpected exceptions in `LoaderException` and, in `finally`,
    calls `loader.abandonLoading()` only if the loader was used, and unlocks. Move `isLoaderFile` here as
    `boolean isLoaderFile(File)`. Keep the order of notifications of the current writers.
  - [x] Task 1.7. In `Writer`, add package-private hooks whose defaults keep the current behaviour, and call them from
    `Listeners` and `writePlyTexture`:
    `MaterialLoaderOBJ defaultMaterialLoader(LoaderOBJ, String path)` (default `null`, used without a listener),
    `File defaultTextureFile(Texture)` (default `null`, used without a listener) and
    `boolean keepsTextureNames()` (default `false`; when `true`, a texture without an image is kept in the material of a
    PLY instead of being removed, unless the listener rejected it). Record `MATERIALS` as lost when there is no material
    loader, and `TEXTURES` when an image is not provided and `keepsTextureNames()` is `false`.
  - [x] Task 1.8. Make `LoaderOBJ.resolveMaterialLibrary(String)` package-private, so that `defaultMaterialLoader` reuses it.
  - [x] Task 1.9. Extend `WriterTest` (abstract class through `mock(..., withSettings().useConstructor(...)...)`): a feature
    is notified once, strict throws, a pending loss is thrown after loading, the set is cleared by the next `write()`, and
    the loader and the writer are unlocked after a `LostDataException`.
- [x] **Task 2. Shared chunk checks and flattened copy** _(java)_ — implemented (`ChunkChecks`, `BinaryV3Writer`, `DataChunk`, `ChunkChecksTest`, `DataChunkTest`) — ChunkChecks 100% / 100%, DataChunk 98.9% / 92.6%, no new quality findings.
  - [x] Task 2.1. Create the package-private final class `ChunkChecks` and move there the static checks of
    `BinaryV3Writer` (`checkVertexCount`, `checkLength` for `float[]` and `short[]`, `requireLength`, `checkIndices`)
    without changing their messages. `BinaryV3Writer` calls them. Add `static int check(DataChunk)`, which runs every check
    and returns the number of vertices, for the new writers. Add `ChunkChecksTest`; `BinaryV3WriterTest` must pass
    unchanged.
  - [x] Task 2.2. Add the package-private method `DataChunk withTransformApplied()` to `DataChunk`: it returns `this`
    without a transform. Otherwise it returns a new chunk that shares the arrays that do not change, has copies of those
    that `applyTransform()` modifies (coordinates, normals, indices and, for triangles without indices, every per-vertex
    array), and has the transform applied. The original chunk is not modified. Add tests to `DataChunkTest`: no transform,
    translation, reflection with and without indices, and the original unchanged.

### Group 2 — Parallelizable: yes

- [x] **Task 3. Lost-data report in `WriterBinary`** _(java)_ — implemented (`WriterBinary`, `WriterBinaryTest`); validated: 0 new Checkstyle/PMD/CPD/SpotBugs findings, Javadoc OK, full suite 3422 tests green.
  - [x] Task 3.1. Rewrite `write()` on `runWriting` and `isLoaderFile(File)`, keeping the bytes and the notifications.
  - [x] Task 3.2. Before writing each chunk, report `MeshFeatures.of(chunk)` limited to the features that the version
    loses (two `EnumSet` constants, one for each version), and the images that are not stored.
  - [x] Task 3.3. Tests in `WriterBinaryTest`: for each version, the exact set for a chunk with every field and the empty
    set for a plain chunk; strict throws and unlocks; image not provided. Existing tests must pass unchanged.
- [x] **Task 4. Lost-data report in `WriterJson`** _(java)_ — implemented (`WriterJson`, `WriterJsonTest`); validated: 0 new Checkstyle/PMD/CPD/SpotBugs findings, Javadoc OK, full suite 3422 tests green.
  - [x] Task 4.1. Same as Task 3 for `WriterJson`: `write()` on `runWriting`, `MATERIAL_NAMES`, and `TEXTURES` when an
    image is neither embedded nor given a remote URL or id. The text written does not change.
  - [x] Task 4.2. Tests in `WriterJsonTest`: exact set, empty set, strict, and the three texture options.
- [x] **Task 5. Output and texture helpers** _(java)_ — implemented (`MeshOutput`, `TextureOutput`, `MeshOutputTest`, `TextureOutputTest`); validated: 0 new Checkstyle/PMD/CPD/SpotBugs findings, Javadoc OK, full suite 3422 tests green.
  - [x] Task 5.1. Create the package-private class `MeshOutput`, built from a `File` or an `OutputStream`: `open()`
    returns a buffered stream (64 KB); closing it closes a file, but only flushes a stream given by the caller, as
    `WriterJson` does. Include `isFile()` and `getFolder()`. Add `MeshOutputTest`.
  - [x] Task 5.2. Create the package-private class `TextureOutput`, which decides the output name of each texture and
    copies its image to a folder (file mode) or to a stream supplied by a function (stream mode):
    - the name is the last part of the file name of the texture (split on `/` and `\`), so nothing is ever written out of
      the target folder. Control characters become `_`. Without a file name it is `texture_<id>` plus the extension found
      from the first bytes of the image (PNG, JPEG, GIF, BMP, or none).
    - textures with the same original file name share one output. Different ones with the same last part get a suffix
      (`wood_1.png`).
    - it never overwrites an image of the source mesh: if source and target are the same file nothing is copied, and if
      the target name is another file of the source mesh, a suffix is added.
    - a texture without an image keeps its original name as a reference; `nameOf(Texture)` returns `null` if it has none.
    - `deleteUnused(Set<String>)` deletes the images that this object created and no material uses.
  - [x] Task 5.3. Add `static File findImage(Loader, Texture)` for `defaultTextureFile`: the image in the folder of the
    source file, only if its normalised path stays inside that folder (a mesh must not be able to copy other files of
    the disk); otherwise `null`.
  - [x] Task 5.4. `TextureOutputTest` covers each rule, including `../secret.png`, `C:\textures\a.png` and equal names.
- [x] **Task 6. `MaterialWriterOBJ`, which writes MTL text** _(java)_ - implemented, tests added (`MaterialWriterOBJ.java`, `MaterialWriterOBJTest.java`); validated: 0 new Checkstyle/PMD/CPD/SpotBugs findings, Javadoc OK, full suite 3422 tests green.
  - [x] Task 6.1. Create the package-private class `MaterialWriterOBJ`. `String register(Material)` returns the name for
    `usemtl` and adds the material once: two materials are the same if their name and their MTL statements are equal (ids
    are not reliable, because custom loaders can leave them all at 0). The name is that of `MaterialOBJ` or `Material3DS`,
    or else `material_<id>`; equal names with different contents get a suffix. Control characters and a trailing `\`
    become `_`. `String emptyMaterial()` gives a material without statements, for chunks without material after others
    that have one. `write(OutputStream)` writes everything as UTF-8 with `\n`.
  - [x] Task 6.2. Statements: `Ka`, `Kd`, `Ks`, `Ns`, `d` (`1 - transparency / 100`), `illum`, `map_Ka`, `map_Kd`,
    `map_Ks`, `map_d`, `map_bump`, `Pm`, `Pr`, `Ke`, `map_Pm`, `map_Pr`, `map_Ke` and `norm`, with the options `-s`, `-o`
    and `-clamp on` only when they are not the defaults. Colours are written so that they read back exactly:
    ```java
    var value = component / 255.0f;
    while ((short) (value * 255.0f) < component) {
        value = Math.nextUp(value);
    }
    ```
  - [x] Task 6.3. When a base colour or its map is available, call `MaterialConverter.fillPhong` first, only if the Phong
    diffuse colour or map is missing. It fills fields of the material of the loader, as `writePlyTextures` already does;
    state it in the Javadoc.
  - [x] Task 6.4. Return the lost features of each material (`PBR_MATERIALS`, `TEXTURE_SAMPLING`, `TEXTURES`) as the OBJ row
    of the specification says.
  - [x] Task 6.5. `MaterialWriterOBJTest` loads the text back with `MaterialLoaderOBJ`: all 256 colour values, every
    statement and option, names with spaces and non-ASCII characters, repeated names, and the lost features.

### Group 3 — Parallelizable: yes

- [x] **Task 7. `WriterOBJ` and `WriterListenerOBJ`** _(java)_ — implemented, tests added (`WriterListenerOBJ`, `WriterOBJ`, `WriterOBJTest`; additive hooks in `Writer` and `MaterialWriterOBJ`); validated: WriterOBJ 98.2% line / 94.6% branch, 0 new findings, Javadoc OK, full suite 3556 tests green.
  - [x] Task 7.1. Create the public interface `WriterListenerOBJ extends WriterListener`, used only when writing to a
    stream:
    ```java
    OutputStream onMaterialLibraryRequested(WriterOBJ writer, String name);               // null: no .mtl, materials are lost
    OutputStream onTextureRequested(WriterOBJ writer, Texture texture, String name);      // null: only referenced by name
    ```
    The writer closes the streams that it receives. Textures are requested before the first byte of the OBJ, and the
    library when the first material is found; its contents are written at the end.
  - [x] Task 7.2. Create `WriterOBJ extends Writer` with the constructors `(Loader, File)`, `(Loader, File, WriterListener)`,
    `(Loader, OutputStream)` and `(Loader, OutputStream, WriterListener)`, `getFile()`, and the properties (setters throw
    `LockedException`): `vertexColorsEnabled` (`false`), `textureCopyEnabled` (`true`; `false` only references the original
    names) and `materialLibraryName` (default `<obj name>.mtl` for a file and `materials.mtl` for a stream).
  - [x] Task 7.3. Write each chunk after `ChunkChecks.check` and `withTransformApplied()`: `g <name>` when the name changes
    (a bare `g` for none), `v`, `vt`, `vn`, `usemtl` when it changes, then `f` (`v`, `v/vt`, `v//vn` or `v/vt/vn`), `l` or
    one `p` for each point. Indices are 1-based with running `long` offsets, separate for `v`, `vt` and `vn`. Chunks
    without indices use consecutive vertices. `mtllib` is written once, just before the first `usemtl`, so a mesh
    without materials refers to no library.
  - [x] Task 7.4. Text is UTF-8 with `\n`; numbers use `Float.toString`, which reads back exactly and does not depend on the
    locale. Colours use a table with the 256 texts of `c / 255f`.
  - [x] Task 7.5. Throw `IOException` before writing if the `.obj` is the file being read, or if the `.mtl` would
    overwrite a material library of the source.
  - [x] Task 7.6. `WriterOBJTest`: constructors, setters and locking; round trip with several chunks (offsets), names,
    materials, textures, colours on and off, lines, points and transforms; file and stream modes; with and without listener;
    `null` streams; strict; sources PLY, STL and binary with textures; failures leave loader and writer unlocked.
- [x] **Task 8. `WriterPLY` and `TextureCoordinateNamesPLY`** _(java)_ — implemented, tests added (`WriterPLY`, `TextureCoordinateNamesPLY`, `WriterPLYTest`, `TextureCoordinateNamesPLYTest`; small fix in `Writer.writePlyTexture`: without a listener an image found by default is accepted); validated: WriterPLY 99.1% / 91.3%, TextureCoordinateNamesPLY 100%, 0 new findings, Javadoc OK, full suite 3556 tests green.
  - [x] Task 8.1. Create the public enum `TextureCoordinateNamesPLY` (`U_V`, `S_T`, `TEXTURE_U_TEXTURE_V`) with getters of
    both property names, and its test.
  - [x] Task 8.2. Create `WriterPLY extends Writer` with the same four constructors as Task 7.2 and the properties
    `storageMode` (`PLYStorageMode`, default little-endian), `textureCoordinateNames` (default `U_V`),
    `textureCopyEnabled` (default `true`, only used with a `File`) and `temporaryFolder` (default: the folder of the
    output file, or the one of the system for a stream).
  - [x] Task 8.3. First step: for each chunk, report lost features, apply the transform and stage a reduced chunk (only what
    PLY holds) with `BinaryV3Writer`. Keep in memory only the totals (`long`), the union of the properties, the list of
    textures, and the texture index of each chunk.
  - [x] Task 8.4. Second step: write the header (`comment TextureFile <name>` for each texture; `vertex`; `face` if any, with
    `property list uchar int vertex_indices`, and `property int texnumber` if there is more than one texture; `edge` with
    `vertex1` and `vertex2` if any), and then read the staged file with `LoaderBinary` once for each element: vertices,
    faces and edges. Indices get the offset of their chunk as `long`. They are `uint` above `Integer.MAX_VALUE` vertices,
    and more than 2^32 - 1 vertices throw `LoaderException`.
  - [x] Task 8.5. Vertex properties: `x y z`, `nx ny nz`, `red green blue` (`uchar`), `alpha` if any chunk has it, texture
    coordinates, and one `float` for each component of each attribute (`name`, or `name_0`, `name_1`...). Names with
    whitespace use `_`, and those that `LoaderPLY` gives a meaning get the prefix `attribute_`. Chunks without a property
    that others have write 0 (normals, texture coordinates, attributes) or 255 (colours). Chunks without texture have
    `texnumber` -1.
  - [x] Task 8.6. Encode binary data into a reused `ByteBuffer` with the byte order of the storage mode, never with a system
    call for each value. Delete the temporary file in `finally`, also after failures.
  - [x] Task 8.7. `WriterPLYTest`, parameterised by storage mode: round trip of every property, edges, point clouds, several
    textures, chunks with different properties, reserved attribute names, transforms, the three names of texture
    coordinates, stream and file, strict, temporary file deleted after success and failure, and an empty mesh.
- [x] **Task 9. `WriterSTL`** _(java)_ — implemented (WriterSTL.java, WriterSTLTest.java); validated: WriterSTL 99.4% / 91.5%, 0 new findings, Javadoc OK, full suite 3556 tests green.
  - [x] Task 9.1. Create `WriterSTL extends Writer` with the same four constructors and the properties `asciiEnabled`
    (default `false`), `facetColorsEnabled` (default `false`) and `temporaryFolder`.
  - [x] Task 9.2. Facet normal: the normal of the three vertices if they are equal and not zero; otherwise the
    normalised cross product of the edges (0 0 0 if the facet is degenerate), reporting `NORMALS` when the three normals
    of the source differ.
  - [x] Task 9.3. Binary: an 80-byte header that does not start with `solid` nor contain `COLOR=` or `MATERIAL=`, the facet
    count and 50 bytes for each facet, little-endian, through a reused buffer. With a `File` the count is written at the
    end at position 80; with a stream the facets are staged in a temporary file that is deleted in `finally`. More than
    2^32 - 1 facets throw `LoaderException`.
  - [x] Task 9.4. VisCAM colour: bit 15 set, red in bits 10 to 14, green in 5 to 9, blue in 0 to 4, each
    `round(c * 31 / 255)` of the average of the three vertices. Report `VERTEX_COLORS` if the vertices of a facet differ
    or the stored colour does not read back equal. Chunks without colours write 0.
  - [x] Task 9.5. ASCII: `solid <name>` ... `endsolid <name>`, with a new solid when the name of the chunk changes. Names
    have no control characters.
  - [x] Task 9.6. `WriterSTLTest`: round trip in ASCII and binary, file and stream with the same bytes, names, smooth and
    missing normals, degenerate facets, colours on and off, points and lines skipped and reported, strict, transforms with
    reflection, an empty mesh, and detection by `Loader.create`.

### Group 4 — Parallelizable: yes (one task)

- [x] **Task 10. Conversions between every pair of formats** _(java)_ — `FormatConversionTest` (93 tests, test-only; fix in `WriterSTL`: it now finds the `.mtl` of an OBJ source without a listener, like `WriterOBJ` and `WriterPLY`, +2 tests in `WriterSTLTest`); validated: WriterSTL 99.4% line, overall 98.90% line / 94.07% branch, 0 new findings (Checkstyle main+test, PMD, CPD, SpotBugs), Javadoc OK, full suite 3651 tests green.
  - [x] Task 10.1. Create `FormatConversionTest` with one small source for each loader (OBJ, PLY, STL ASCII, STL binary, binary
    v3 and binary v2) that has every feature the format can hold, written in `@TempDir`, and loaded with the opt-in
    settings of the loader on (names, lines and points, edges).
  - [x] Task 10.2. A parameterised test over every source and target (OBJ, PLY, STL ASCII, STL binary, binary v3, binary v2
    and JSON) checks that `getLostFeatures()` is **equal** to the expected set. Keep the expected sets in one table constant
    whose rows and columns are those of `conversion.adoc`, and say so in its Javadoc. Unsupported pairs (lines to binary
    v2) expect `LoaderException`.
  - [x] Task 10.3. A parameterised test over every source and target that can be loaded back compares the triangles (positions
    by corner, in order) within a float tolerance, and normals, colours and texture coordinates when the target holds them.
  - [x] Task 10.4. Convert the existing fixtures `potro.obj`, `pilarLittleEndian.ply` and `pitcher-bin.stl` to OBJ, PLY and
    STL and compare triangle counts and bounding boxes.

### Group 5 — Parallelizable: yes (one task)

- [x] **Task 11. Large files and compatibility** _(java)_
  - [x] Task 11.1. With generated files in the scratchpad (not committed) and `-Xmx200m`, measure time and peak heap of each
    new writer with about 1 and 10 million triangles, from PLY and from OBJ with faces in random order, and one output
    over 2 GB for each format. Compare with `WriterBinary` on the same source.
  - [x] Task 11.2. Compare `WriterBinary` and `WriterJson` with `develop`: equal bytes for the fixtures and no slower within the
    noise of the measurement.
  - [x] Task 11.3. Compare `javap -protected` with `develop`: only additions.
  - [x] Task 11.4. Fix what the measurements show (heap that grows with the mesh, a hot path dominated by allocation) and write
    the results as a note under this task, because the documentation quotes them.
  - [x] Task 11.5. Generate the Javadoc of main and test sources without errors, with the command of `CLAUDE.md`.

  Measurements (Task 11, JDK 21, `-Xmx200m`, `maxVerticesInChunk` 200000, macOS, local SSD). Sources are generated strips
  of triangles whose vertex indices go through a permutation (faces in random order); PLY is binary little endian.
  "Live heap" is the maximum of the heap after each GC (`-Xlog:gc`), "peak used" is sampled every 20 ms and includes
  garbage. The generators and the benchmark are outside the repository (scratchpad).

  | Writer | Source | Triangles | Time (s) | Peak used (MB) | Live heap (MB) | Output | vs WriterBinary |
  |---|---|---|---|---|---|---|---|
  | WriterBinary | PLY | 1M | 0.5 | 132 | 95 | 24 MB | 1.0x |
  | WriterPLY | PLY | 1M | 0.6 | 124 | 95 | 25 MB | 1.2x |
  | WriterSTL | PLY | 1M | 0.5 | 128 | 92 | 50 MB | 1.0x |
  | WriterOBJ | PLY | 1M | 0.7 | 145 | 95 | 40 MB | 1.4x |
  | WriterBinary | OBJ | 1M | 0.9 | 166 | 25 | 48 MB | 1.0x |
  | WriterPLY | OBJ | 1M | 1.0 | 195 | 25 | 49 MB | 1.1x |
  | WriterSTL | OBJ | 1M | 0.9 | 155 | 25 | 50 MB | 1.0x |
  | WriterOBJ | OBJ | 1M | 1.2 | 152 | 25 | 78 MB | 1.3x |
  | WriterBinary | PLY | 10M | 4.5 | 195 | 196 | 240 MB | 1.0x |
  | WriterPLY | PLY | 10M | 5.0 | 185 | 155 | 250 MB | 1.1x |
  | WriterSTL | PLY | 10M | 5.6 | 200 | 187 | 500 MB | 1.2x |
  | WriterOBJ | PLY | 10M | 7.3 | 197 | 153 | 434 MB | 1.6x |
  | WriterBinary | OBJ | 10M | 10.6 | 161 | 25 | 480 MB | 1.0x |
  | WriterPLY | OBJ | 10M | 11.4 | 163 | 25 | 490 MB | 1.1x |
  | WriterSTL | OBJ | 10M | 14.0 | 163 | 25 | 500 MB | 1.3x |
  | WriterOBJ | OBJ | 10M | 17.1 | 159 | 25 | 812 MB | 1.6x |
  | WriterBinary | PLY | 100M | 55.3 | 200 | 199 | 2.4 GB | 1.0x |
  | WriterPLY | PLY | 100M | 55.6 | 199 | 199 | 2.5 GB | 1.0x |
  | WriterSTL | PLY | 100M | 49.6 | 199 | 198 | 5.0 GB | 0.9x |
  | WriterOBJ | PLY | 100M | 70.3 | 199 | 183 | 4.6 GB | 1.3x |
  | WriterBinary | OBJ | 60M | 170.5 | 156 | 25 | 2.9 GB | 1.0x |
  | WriterPLY | OBJ | 60M | 139.2 | 157 | 25 | 2.9 GB | 0.8x |
  | WriterSTL | OBJ | 60M | 133.3 | 156 | 26 | 3.0 GB | 0.8x |
  | WriterOBJ | OBJ | 60M | 136.3 | 156 | 25 | 5.0 GB | 0.8x |

  - Every output over 2 GB (binary, PLY, STL and OBJ) was written with 200 MB of heap and deleted afterwards; the sources
    of 2.5 GB were deleted too. Writers add no heap that grows with the mesh: with a PLY source the live heap of
    `WriterBinary` on `develop` is the same (about 95 MB at 1M, up to the whole heap at 10M or more, with 64 MB and 40M
    triangles it still runs), because it is the cache of `LoaderPLY`, which is bounded and fills the available heap.
    With an OBJ source it is constant at 25 MB.
  - `WriterBinary` and `WriterJson` against `develop` (10M triangles, PLY, 2 runs each): 4.3-4.6 s vs 4.4 s and 5.6 s vs
    5.6 s, equal within the noise. Bytes: for the 21 fixtures of `src/test` (under 30 MB; PLY, OBJ, STL) and the modes
    binary v3 little endian, with checksum, big endian, v2, JSON embedded and JSON with remote URL, the 126 files are
    identical to those of `develop`.
  - `javap -protected` against `develop`: only additions, no line removed. New: `LostDataException`, `MeshFeature`,
    `TextureCoordinateNamesPLY`, `WriterListenerOBJ`, `WriterOBJ`, `WriterPLY`, `WriterSTL`, and in `Writer`
    `DEFAULT_STRICT`, `isStrict()`, `setStrict(boolean)`, `getLostFeatures()`; in `WriterListener` the default method
    `onFeatureLost(Writer, MeshFeature)`. Nothing changes in `WriterBinary`, `WriterJson`, `DataChunk` or the loaders.
  - Hot path: the writers reuse byte buffers; the only per-value allocation is `Float.toString` of `WriterOBJ`, needed
    for the shortest text that reads back equal (young GC pauses at 10M triangles, PLY source: binary 75, PLY 89, STL 83,
    OBJ 147; OBJ takes 1.6x the time of `WriterBinary` at most). Nothing had to be fixed.
  - Gates: 3651 tests, 0 failures; line coverage 98.90%, branch 94.07%; Checkstyle main 0, test 0, PMD 0, CPD 0,
    SpotBugs 0; Javadoc of main and tests without errors (176 warnings, all pre-existing style ones: default constructors
    and two missing `@param` in `BinaryV3TestFileBuilder`).

### Group 6 — Parallelizable: yes (one task)

- [x] **Task 12. Documentation** — `conversion.adoc` (new), `nav.adoc`, `index.adoc`, the five `format-*.adoc`, `reference.adoc`, `whats-new.adoc`, `CHANGELOG.md`, `README.md`, `CLAUDE.md`; `cd docs && npm run build` ends without warnings or errors; Mermaid check passed; full build 3651 tests, 98.90% line, 94.07% branch
  - [x] Task 12.1. Run `/iru-update-docs` and create `docs/modules/ROOT/pages/conversion.adoc` with: the table of features per
    format (positions, normals, colours, texture coordinates, materials, textures, polygons, points and lines, names,
    extra attributes, units, PBR), starting from the one of the ticket and corrected with the code (PLY holds several
    textures through `texnumber`; binary v3 and JSON hold names, lines and attributes); the source to target matrix, with
    full, lossy (and what is lost) or unsupported, equal to the table of `FormatConversionTest`; the list of `MeshFeature`
    values; the strict option; and what the loaders themselves do not return.
  - [x] Task 12.2. State in the page that every later format issue of #41 must update both tables and `FormatConversionTest`.
  - [x] Task 12.3. Link it from `nav.adoc`, `index.adoc` and the five `format-*.adoc` pages. Replace the notes that say that
    OBJ, PLY and STL have no writer with a "Writing" section in each page (example, options, temporary files, disk space,
    textures, and that reading lines, points and edges back needs the settings of the loader).
  - [x] Task 12.4. Update `index.adoc` (writers, diagram, "Which writer keeps what", and `MaterialConverter`, which is now used
    by `WriterOBJ`), `reference.adoc` (memory and limits of the writers), `whats-new.adoc`, `CHANGELOG.md`, `README.md`, and
    the test count and coverage of `CLAUDE.md`.
  - [x] Task 12.5. Run `cd docs && npm run build` and check that it ends without errors or broken references.
