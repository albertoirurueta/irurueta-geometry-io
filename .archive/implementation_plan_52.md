# Implementation plan — Finish the 3DS (3D Studio) loader

## Task summary

3DS (Autodesk 3D Studio) is not supported today, although `ThreeDSChunk` and `ThreeDSMaterial` exist. The rule agreed in
epic #41 is to finish the loader when the format is well documented, and 3DS is (Autodesk's description revision 0.93,
lib3ds, Assimp, Blender, three.js). This plan adds a read-only `ThreeDSLoader` for meshes and materials, with normals computed
from the smoothing groups, `GeometryFormat.THREE_DS`, detection of the format, 3DS as the source of every writer, a docs page
and the conversion matrix entries. A writer is not planned.

Decided with the user:
- **Samples are downloaded and a few small ones are committed.** Public `.3ds` samples and `pymeshlab` (MeshLab's engine,
  from PyPI) are downloaded to the scratchpad only. Small samples whose licence allows redistribution are committed as test
  fixtures, with their source, licence and MeshLab triangle counts in a notes file.
- **`MESH_MATRIX` only fixes the winding.** Vertices are kept as stored (world space). When the determinant of the matrix is
  negative (mirrored object) the order of each triangle is reversed, as lib3ds and Assimp do. Chunks carry no transform.

Choices made (challenge them during review):
- **Sample source: the Assimp repository, `test/models/3DS/`** (BSD 3-Clause, outside its `models-nonbsd` folder). Its
  images are **not** committed: `textures.txt` only says they come from cgtextures.com and are free for commercial use, which
  does not clearly allow redistribution. Tests check the texture file names of the materials instead, and tests that need an
  image use an image already in the repository.
- **No change in `pom.xml`**, only the JDK and the irurueta classes already used.
- **`GeometryFormat.THREE_DS` is appended after `MESHROOM`**, so no existing ordinal changes.
- **No new listener.** Textures are referred to by file name, as in PLY: the material has `new Texture(fileName, id)` as its
  diffuse map, and writers request the image through the existing `GeometryWriterListener.onValidateTexture` or find it
  next to the source file.
- **One chunk per object and material**, split again by `maxVerticesInChunk` (default 65535). An object holds at most 65535
  vertices and 65535 faces, so each object is processed in memory and the heap never grows with the size of the file.
- **Normals**: area-weighted sum (cross products without normalising) of the faces that share the position of the vertex and
  have a smoothing group in common with the face of the corner. A face without smoothing group, or a file without
  `SMOOTH_GROUP`, is flat. Vertices are joined by exact position, not by index, because 3DS repeats the vertices of a UV
  seam. A corner whose sum is zero (degenerate faces) gets the normal (0, 0, 1). No face is dropped, so that counts match.
- **Local implementation of normals** instead of `Triangle3D.orientation` of `irurueta-geometry`: that method needs `double`
  `Point3D` instances and throws `CoincidentPointsException` for degenerate faces, while this is a hot path over `float`
  arrays. The reason goes in the Javadoc and the missing feature is reported to the user.
- **Shininess**: the Phong exponent is `2^(10·s)` with `s` in 0..1 (the relation that lib3ds uses), stored in
  `Material.setSpecularCoefficient`. **Transparency** is the percentage as it is (0 opaque, 100 transparent).
- **Colours**: `COLOR_24` or `COLOR_F` is used when present, and the gamma-corrected `LIN_COLOR_24` / `LIN_COLOR_F` only when
  it is alone.
- **`MAT_TWO_SIDE` sets `Material.setDoubleSided(true)`**: one flag chunk, well documented, and it matters for glTF and USD.
- **Names are decoded as ISO-8859-1**, so that every byte maps to a character (3DS names are 8.3 DOS names, in practice ASCII).
- **A face listed in several `MSH_MAT_GROUP` takes the last one** (lib3ds and Assimp). A group that names an unknown material
  gives chunks without material.
- **Coordinates are returned as stored**: 3DS is Z up and `MASTER_SCALE` is not applied. Texture coordinates are not flipped
  (3DS has the origin at the bottom, as the library).

Not in scope: a 3DS writer, the keyframer (`KFDATA`: hierarchy, pivots and animation), cameras and lights, `.prj` and `.mli`
files, texture maps other than `MAT_TEXMAP` (specular, opacity, bump, reflection), scale, offset and tiling of maps,
`MAT_SHIN2PCT`, `MASTER_SCALE` and objects without faces.

Source: GitHub issue #52
Base branch: develop
Evidence: cli,text,screenshot; target: pr
Evidence captures: /var/folders/pk/c9h_ys5j7n9djfd4c18pbnhm0000gn/T//iru-evidence-52.kT9kgc
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "Several 3DS sample files with textures load, with the same triangle counts as Blender or MeshLab report." | unit test `ThreeDSLoaderTest` over the committed samples, with the counts that `pymeshlab` reported in Task 1 | Task 1, Task 7.4 | text |
| 2 | derived: `ThreeDSLoader` reads `N_TRI_OBJECT`, `POINT_ARRAY`, `FACE_ARRAY`, `TEX_VERTS`, `MSH_MAT_GROUP`, `SMOOTH_GROUP` and `MESH_MATRIX` | unit tests `ThreeDSMeshReaderTest`, `ThreeDSChunkBuilderTest`, `ThreeDSLoaderTest` | Task 5, Task 6, Task 7 | text |
| 3 | derived: materials (`MAT_ENTRY`, ambient, diffuse and specular colours, shininess, transparency, `MAT_TEXMAP` and `MAT_MAPNAME`) go into `ThreeDSMaterial` | unit test `ThreeDSMaterialReaderTest` | Task 4 | text |
| 4 | derived: normals are computed from the smoothing groups | unit tests `ThreeDSNormalsTest`, `ThreeDSChunkBuilderTest` | Task 3, Task 6 | text |
| 5 | derived: keyframer, camera and unknown chunks are skipped, and a malformed chunk is a `LoaderException` | unit tests `ThreeDSChunkReaderTest`, `ThreeDSLoaderTest` | Task 2, Task 7 | text |
| 6 | derived: `GeometryFormat.THREE_DS` exists, the format is detected and `GeometryLoader.create` returns a `ThreeDSLoader` | unit tests `GeometryFormatTest`, `GeometryFormatDetectorTest`, `GeometryLoaderTest` | Task 7 | text |
| 7 | derived: 3DS is a source of every writer, with its textures, and the conversion matrix has its row | unit tests `GeometryWriterTest`, `FormatConversionTest` | Task 8, Task 9 | text |
| 8 | derived: a docs page and the conversion matrix entries are added | `cd docs && npm run build`, Mermaid validation | Task 12 | none |
| 9 | derived: very large files are read with bounded memory and no quadratic time (project rule) | benchmark with `-Xmx200m` and a file over 2 GB, with both readers | Task 10 | text |
| 10 | derived: the public API only grows and `pom.xml` does not change | `javap -protected` and `git diff` against `develop` | Task 11 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Main paths are relative to
`src/main/java/com/irurueta/geometry/io/` and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines are all 0
(7432 tests, 98.62% line and 94.16% branch coverage).

- `ThreeDSChunk` has 217 chunk-id constants and `static ThreeDSChunk load(AbstractFileReaderAndWriter)` (line 1049): it reads
  the id (unsigned 16-bit) and the size (unsigned 32-bit, header included), both little endian, sets
  `endStreamPosition = start + size` and leaves the reader after the 6-byte header. It validates nothing.
- `ThreeDSMaterial extends Material` only adds `materialName`. Writers already use the name (`GeometryFeatures.hasName`,
  `OBJMaterialWriter`, `ThreeMFChunkWriter`).
- `GeometryLoader` is the base of every loader: abstract `isReady`, `getGeometryFormat`, `isValidFile` and `load`; helpers
  `prepareLoading`, `loadReleasingLockOnFailure`, `readReleasingLockOnFailure`, `checkCanValidateFile`,
  `getEffectiveMaxVerticesInChunk`, `createRestartingIteratorListener` and `abandonLoading`. Its factory `create` (lines
  156–180) is an exhaustive `switch` over `GeometryFormat` without `default`: a new value does not compile without its case.
- `STLLoader` is the model of a binary loader: eight constructors (lines 64–170), `isValidFile` that seeks back to 0 in
  `finally`, `load` (line 267) and an inner iterator that reads a chunk in `next()` through `readReleasingLockOnFailure`,
  notifies progress, calls `onIteratorFinished` and closes the reader after the last chunk.
- `AbstractFileLoader.createReader` chooses `MappedFileReaderAndWriter` or `FileReaderAndWriter`; loaders do not choose.
- `AbstractFileReaderAndWriter` has `readUnsignedShort`, `readUnsignedInt`, `readFloat` (all with `EndianType`),
  `readUnsignedByte`, `read(byte[])`, `getPosition`, `seek` and `skip`. It has no reader of zero-terminated strings.
- `ChunkArrays.initialCapacity` and `ChunkArrays.grow` size the arrays of a chunk. `ChunkSplitter` is not usable here: it
  needs the arrays stored in a file and one material for the whole chunk.
- `GeometryFormatDetector.detect` (line 248) reads the first 16 bytes and tests the formats in a fixed order that its
  Javadoc (lines 228–246) and `index.adoc` describe; `detectByExtension` (line 680) is the last resort.
- `GeometryWriter.writePlyTextures` (line 499) requests the textures that a `PLYLoader` declares
  (`PLYLoader.getTextureMaterials`) through `listener.onValidateTexture` or `defaultTextureFile`, and removes those without
  image. Binary, glTF, JSON, OBJ, PLY, 3MF and USDZ writers call it after `loader.load()`.
  `TextureOutput.findImage` / `resolveInside` find the image next to the source file, with the exact name.
- `STLWriter.crossProduct` and `STLLoader.normalizeMergedNormals` compute normals, but they are private and tied to their
  classes. There is no shared utility.
- `FormatConversionTest` has the table of `conversion.adoc` in `EXPECTED_LOST`: one row for each `Source` and one cell for
  each `Target`. `GeometryFormatTest` lists every value and its count.
- The library keeps the origin of texture coordinates at the bottom (`GLTFPrimitiveReader` flips V for that reason).
- There is no `.3ds` file in the repository. `.archive/implementation_plan_49.md` (3MF) is the precedent of this plan.

### Mapping (the specification that Tasks 2 to 7 implement)

Every chunk is `id` (u16), `size` (u32, header included) and its content, little endian. A chunk whose size is under 6 or
that ends after its parent is a `LoaderException`. Chunks not listed here are skipped by seeking to their end.

| Chunk | Content | Result |
|---|---|---|
| `M3DMAGIC` | children | root; a file is valid when it starts with it (see Task 7.2) |
| `MDATA` | children | `MAT_ENTRY` and `NAMED_OBJECT` are read |
| `NAMED_OBJECT` | name (zero-terminated), children | name of its chunks; only `N_TRI_OBJECT` is read |
| `POINT_ARRAY` | count (u16), `x y z` floats | positions |
| `TEX_VERTS` | count (u16), `u v` floats | texture coordinates, used only when there is one for each position |
| `MESH_MATRIX` | 12 floats (3×3 rows, then the translation) | winding reversed when the determinant of the 3×3 part is negative |
| `FACE_ARRAY` | count (u16), `a b c flags` (u16 each), children | triangles; an index out of range is a `LoaderException` |
| `MSH_MAT_GROUP` | material name, count (u16), face indices (u16) | material of those faces (the last group wins) |
| `SMOOTH_GROUP` | one u32 mask for each face | smoothing groups of the normals |
| `MAT_NAME` | name | `ThreeDSMaterial.setMaterialName` |
| `MAT_AMBIENT`, `MAT_DIFFUSE`, `MAT_SPECULAR` | a colour chunk | `setAmbientColor`, `setDiffuseColor`, `setSpecularColor` (0–255) |
| `MAT_SHININESS` | a percentage chunk | `setSpecularCoefficient(2^(10·s))` |
| `MAT_TRANSPARENCY` | a percentage chunk | `setTransparency` (0–100) |
| `MAT_TWO_SIDE` | empty | `setDoubleSided(true)` |
| `MAT_TEXMAP` → `MAT_MAPNAME` | file name | `setDiffuseTextureMap(new Texture(name, id))` |
| `COLOR_24`, `LIN_COLOR_24` | 3 bytes | colour |
| `COLOR_F`, `LIN_COLOR_F` | 3 floats in 0..1 | colour, `round(x·255)` clamped |
| `INT_PERCENTAGE` | u16 in 0..100 | percentage |
| `FLOAT_PERCENTAGE` | float in 0..1 | percentage |

## Implementation steps

Tests of each task are run through the `iru-gate-runner` agent with the `iru-java-test` skill and the test classes of the
task as selector (e.g. `Agent({description: "Run tests for ThreeDSNormalsTest", subagent_type: "iru-gate-runner", prompt:
"Invoke Skill({skill: \"iru-java-test\", args: \"ThreeDSNormalsTest\"}) ..."})`), not in the main conversation. Always
use JDK 21 (`export JAVA_HOME=$(/usr/libexec/java_home -v 21)`) and never commit `build-info.properties`. New classes are
package-private unless stated, follow the member order and `final var` rules of `CLAUDE.md`, and have Javadoc on every member.

### Group 1 — Parallelizable: yes — they create different files

- [x] **Task 1. Sample files and reference counts** — nothing here is Java code
  - [x] Task 1.1. In the scratchpad, download the `.3ds` / `.3DS` files of `https://github.com/assimp/assimp`, folder
    `test/models/3DS/` (`cube_with_diffuse_texture.3DS`, `cube_with_specular_texture.3DS`, `cubes_with_alpha.3DS`,
    `fels.3ds`, `test1.3ds`, `RotatingCube.3DS`, …), its images and its `LICENSE`. Each download goes to its own new, empty
    folder. Do not download from `test/models-nonbsd`.
  - [x] Task 1.2. In the scratchpad, create a Python virtual environment, install `pymeshlab` and print, for each sample,
    the number of faces and of vertices that MeshLab reports after loading it (`MeshSet.load_new_mesh`, summing every
    mesh). Run Python with `-I` and keep the script in a folder different from the downloads. If `pymeshlab` cannot be
    installed or cannot read 3DS, use `assimp-py` instead, say so in the notes file and report it: the criterion names
    Blender or MeshLab, so the user must then check the counts by hand.
  - [x] Task 1.3. Commit, under `src/test/java/com/irurueta/geometry/io/`, between three and five samples under 50 KB each,
    at least three of them with a texture map, named as the original with the prefix `assimp-` (e.g.
    `assimp-cube_with_diffuse_texture.3DS`). Do not commit the images.
  - [x] Task 1.4. Add `src/test/java/com/irurueta/geometry/io/3ds-samples.md` with: the source URL and commit of the
    samples, the full BSD 3-Clause licence text of Assimp, and a table with one row for each committed file (file,
    objects, triangles and vertices according to MeshLab, texture file names it refers to, tool and version used).

- [x] **Task 2. `ThreeDSChunkReader` and the test file builder** _(java)_ — ThreeDSChunkReader, ThreeDSTestFileBuilder, ThreeDSChunkReaderTest (both readers); 100% line and branch coverage, no Checkstyle/PMD/CPD/SpotBugs findings.
  - [x] Task 2.1. Create `ThreeDSChunkReader.java`, a `final` utility class with a private constructor:
    ```java
    static final int HEADER_SIZE = 6;
    // reads a child header at the current position; LoaderException if fewer than 6 bytes are left before parentEnd,
    // if its size is under 6 or if it ends after parentEnd
    static ThreeDSChunk readChild(AbstractFileReaderAndWriter reader, long parentEnd) throws IOException, LoaderException;
    // reads bytes up to a zero byte, decoded as ISO-8859-1; LoaderException if 'end' is reached without a zero
    static String readName(AbstractFileReaderAndWriter reader, long end) throws IOException, LoaderException;
    // seeks to the end of the chunk
    static void skip(AbstractFileReaderAndWriter reader, ThreeDSChunk chunk) throws IOException;
    // LoaderException unless the chunk has at least 'required' bytes left from the current position
    static void require(AbstractFileReaderAndWriter reader, ThreeDSChunk chunk, long required) throws IOException, LoaderException;
    ```
    Positions and sizes are `long`. `readName` reads through a small reused buffer, not one system call per byte.
  - [x] Task 2.2. Create the test helper `ThreeDSTestFileBuilder.java` (package-private, in the test sources, with
    Javadoc): a fluent builder that writes a 3DS file into a `Path` with a little-endian `ByteBuffer`. It must be able to
    write: the version chunk, materials (name, colours as `COLOR_24` or `COLOR_F` with or without the `LIN_` variants,
    shininess and transparency as integer or float percentage, two-sided flag, texture map name), objects (name, points,
    optional texture coordinates, optional matrix, faces, material groups, optional smoothing groups), a keyframer chunk,
    a camera object and raw chunks with arbitrary id, size and bytes (for malformed files). Chunk sizes are computed by
    the builder unless a raw size is forced.
  - [x] Task 2.3. Add `ThreeDSChunkReaderTest` (files in `@TempDir`, read with both `MappedFileReaderAndWriter` and
    `FileReaderAndWriter`): a valid child, a child with size under 6, a child that ends after its parent, a header cut by
    the end of the parent, a name with and without its zero byte, a name with bytes over 127, `skip` and `require`.

- [x] **Task 3. `ThreeDSNormals`** _(java)_ — ThreeDSNormals.java, ThreeDSNormalsTest; 100% line and branch coverage, no Checkstyle/PMD/CPD/SpotBugs findings.
  - [x] Task 3.1. Create `ThreeDSNormals.java`, a `final` class that keeps and reuses its work arrays between objects:
    ```java
    // coords: 3 floats per vertex; faces: 3 vertex indices per face; groups: one mask per face, or null (all flat)
    // result: 9 floats per face (one normal per corner), unit length
    void compute(float[] coords, int vertexCount, int[] faces, int[] groups, int faceCount, float[] result);
    ```
    Steps: (1) face normal = cross product of the edges, not normalised; (2) vertices with exactly the same position
    (compare `Float.floatToIntBits` of `x + 0.0f`, so that `-0.0f` equals `0.0f`) share one representative, found with
    an open-addressing table of `int`, without allocating one object per vertex; (3) faces incident to each representative
    are stored in two `int` arrays (offsets and faces); (4) the normal of a corner whose face has mask 0 is the face
    normal; otherwise it is the sum of the face normals of the incident faces whose mask has a bit in common with the
    mask of the face; (5) normalise, and use (0, 0, 1) when the length is zero or not finite.
    To avoid quadratic time in a vertex shared by many faces, compute the sum once for each distinct mask of the faces
    incident to a representative and reuse it for every corner with that mask.
  - [x] Task 3.2. The Javadoc of the class states why it is a local implementation (see "Choices made").
  - [x] Task 3.3. Add `ThreeDSNormalsTest`: a flat face (no groups, `null` groups); two faces of a cube corner in the
    same group (smoothed) and in different groups (flat); masks that overlap in one bit only; three faces A, B, C where
    A and C do not share a group (no transitive smoothing); two vertices with the same position and different index
    (UV seam) are smoothed together; `-0.0f` and `0.0f`; a degenerate face gets (0, 0, 1) and does not change its
    neighbours; a larger face has more weight; reuse of the instance with a smaller and a larger object; a fan of
    `MANY_FACES` faces around one vertex finishes (no quadratic time) with unit normals.

### Group 2 — Parallelizable: yes — different classes that only share those of Group 1

- [x] **Task 4. `ThreeDSMaterialReader`** _(java)_ — ThreeDSMaterialReader, ThreeDSMaterialReaderTest (9 tests, both readers); 100% line and branch coverage, no Checkstyle/PMD/CPD/SpotBugs findings.
  - [x] Task 4.1. Create `ThreeDSMaterialReader.java` (`final`, private constructor) with
    `static ThreeDSMaterial read(AbstractFileReaderAndWriter reader, ThreeDSChunk entry, int id) throws IOException,
    LoaderException`: it reads the children of a `MAT_ENTRY` chunk whose header was just read, follows the mapping table,
    sets `setId(id)` on the material and uses `id` as the id of its texture, and leaves the reader at the end of the entry.
    Children are read with `ThreeDSChunkReader.readChild` and unknown ones are skipped.
  - [x] Task 4.2. Colours and percentages: private helpers that read the children of a colour or percentage chunk and
    apply the rules of "Choices made" (plain colour preferred over `LIN_`; integer percentages clamped to 0..100, float
    ones to 0..1; a non-finite float is a `LoaderException`). A property chunk without a usable child leaves the property
    unset (`is…Available()` false).
  - [x] Task 4.3. Add `ThreeDSMaterialReaderTest` with files of `ThreeDSTestFileBuilder`: every property in its integer
    and float form, `LIN_` alone and next to the plain colour, shininess 0, 50 and 100 (`2^(10·s)`), transparency,
    two-sided, texture map with and without `MAT_MAPNAME`, unknown children skipped, a material without name, a truncated
    child and a non-finite float (`LoaderException`), and the reader position after reading.

- [x] **Task 5. `ThreeDSMesh` and `ThreeDSMeshReader`** _(java)_ — ThreeDSMesh, ThreeDSMeshReader, ThreeDSMeshReaderTest (34 tests, both readers); ThreeDSMeshReader 99% line / 98% branch, ThreeDSMesh 100% line / 88% branch; no Checkstyle/PMD/CPD/SpotBugs findings.
  - [x] Task 5.1. Create `ThreeDSMesh.java`: the data of one object, with arrays that are reused between objects and
    grow up to the limits of the format (65535 vertices and faces): `name`, `vertexCount`, `coords`, `hasTexCoords`,
    `texCoords`, `faceCount`, `faces` (3 indices per face), `hasGroups`, `groups`, `materials` (index of the material
    of each face, `-1` for none) and `mirrored`. Fields are private with package-private accessors.
  - [x] Task 5.2. Create `ThreeDSMeshReader.java` with
    `boolean read(AbstractFileReaderAndWriter reader, ThreeDSChunk triObject, String name, Map<String, Integer>
    materialIndices, ThreeDSMesh mesh) throws IOException, LoaderException`: it reads the children of an `N_TRI_OBJECT`
    chunk following the mapping table and returns `false` when the object has no faces or no points. Rules:
    counts are checked against the bytes left in the chunk before reading (`ThreeDSChunkReader.require`); a non-finite
    coordinate, a face index not under the number of points and a face index of a group not under the number of faces
    are a `LoaderException`; texture coordinates are kept only when their count equals the number of points; a
    `SMOOTH_GROUP` shorter than the faces is a `LoaderException`; the winding of every face is reversed (`a c b`)
    when `mirrored`; a repeated `POINT_ARRAY` or `FACE_ARRAY` replaces the previous one; the reader is left at the end of
    the chunk. Arrays are read in blocks through a reused `byte[]` wrapped in a little-endian `ByteBuffer`, not with one
    call per value.
  - [x] Task 5.3. Add `ThreeDSMeshReaderTest`: a plain object; with texture coordinates, with a wrong number of them
    (ignored); with and without smoothing groups; several material groups, a face in two groups (the last wins), an
    unknown material name (`-1`); a mirrored matrix (winding reversed) and a regular one; chunks in a different order
    (`FACE_ARRAY` before `POINT_ARRAY`); an object without faces (`false`); every `LoaderException` above; unknown
    children skipped; reuse of the same `ThreeDSMesh` with a smaller object after a larger one; both readers.

### Group 3 — Parallelizable: yes (one task)

- [x] **Task 6. `ThreeDSChunkBuilder`** _(java)_ — ThreeDSChunkBuilder, ThreeDSChunkBuilderTest (19 tests); 100% line, 96% branch (3 of 70 partial conditions missed); no Checkstyle/PMD/CPD/SpotBugs findings. Also added a truncated-file test to ThreeDSMeshReaderTest (ThreeDSMeshReader now 100% line/branch).
  - [x] Task 6.1. Create `ThreeDSChunkBuilder.java`: it turns a `ThreeDSMesh` into `DataChunk` instances.
    ```java
    ThreeDSChunkBuilder(int maxVerticesInChunk);
    void start(ThreeDSMesh mesh, List<ThreeDSMaterial> materials); // computes the normals with ThreeDSNormals
    boolean hasNext();
    DataChunk next() throws LoaderException;
    ```
    Faces are taken material by material, in the order in which each material first appears in the object, faces without
    material included (chunk with `null` material). Inside a material, a corner is a new vertex unless the same original
    vertex with exactly the same normal (compared by bits) is already in the chunk; the table that joins them is made of
    primitive arrays reused between chunks, without one object per corner. A chunk is closed when the next face would
    exceed `maxVerticesInChunk` (as `STLLoader` does, line 1168), and the following chunk continues with the same material.
  - [x] Task 6.2. Each chunk has: `setVerticesCoordinatesData`, `setNormalsData`, `setTextureCoordinatesData` when the
    mesh has them, `setIndicesData`, `setMinX` … `setMaxZ` of its own vertices, `setMaterial`, `setName` (the name of the
    object) and the triangle primitive type. Arrays are sized with `ChunkArrays.initialCapacity` / `grow` and trimmed.
  - [x] Task 6.3. Add `ThreeDSChunkBuilderTest`: one material; two materials and faces without material (three chunks,
    in order of first appearance); a smoothed cube corner shares vertices and a flat one does not; vertices not used by
    any face are not written; texture coordinates follow their vertex; bounds; name; the split by `maxVerticesInChunk`
    (3, 4 and a larger value) keeps every triangle; reuse of the builder with a second mesh; an object of 65535 faces
    without shared vertices (196605 vertices) is split in chunks of at most 65535 vertices.

### Group 4 — Parallelizable: no — Task 8 uses the loader of Task 7 and Task 9 uses both

- [x] **Task 7. `ThreeDSLoader`, `GeometryFormat.THREE_DS` and detection** _(java)_ — implemented, tests added; group validation pending.
  - [x] Task 7.1. Create the public class `ThreeDSLoader extends GeometryLoader` with the same eight constructors as
    `STLLoader` (lines 64–170). `isReady()` is `hasFile()`, `getGeometryFormat()` is `THREE_DS`.
    `load()` follows `STLLoader.load` (line 267): `prepareLoading()`, then inside `loadReleasingLockOnFailure` a first
    pass walks the children of `M3DMAGIC` and `MDATA` by seeking from header to header, reads every `MAT_ENTRY` with
    `ThreeDSMaterialReader` (ids in file order, a repeated name keeps the first) and remembers the start and end of
    `MDATA`; then it returns the iterator, with `createRestartingIteratorListener()`.
    The inner `ThreeDSLoaderIterator` walks the children of `MDATA` again, reads each `N_TRI_OBJECT` of each
    `NAMED_OBJECT` with `ThreeDSMeshReader` and delivers the chunks of `ThreeDSChunkBuilder`. It always has the next chunk
    prepared, so that `hasNext()` is exact for objects without faces and files without objects. `next()` reads through
    `readReleasingLockOnFailure`, throws `NotAvailableException` when there is nothing left, notifies
    `onLoadProgressChange` with the position over the length of the file (the length is read once), and after the last
    chunk notifies the listener and closes the reader as `STLLoaderIterator` does.
    Only the materials and one object are in the heap at any time: no list of objects or positions is kept.
  - [x] Task 7.2. Validation: `static boolean isThreeDSHead(byte[] head, int length, long fileLength)` is true when the
    first chunk is `M3DMAGIC`, its size is at least 6 and at most `fileLength`, and, when it has room for a child, the id
    of the first child is `M3D_VERSION`, `MDATA` or `KFDATA`. `isValidFile()` calls `checkCanValidateFile()`, uses that
    method and seeks back to 0 in `finally`. A file without `MDATA` is valid and loads no chunks.
  - [x] Task 7.3. Package-private `List<Material> getTextureMaterials()`: the materials of the last load that have a
    diffuse texture map (empty before loading), for Task 8. Javadoc of the class: the subset that is read, what is
    skipped, the coordinate system and units, the limits of the format and the rules of "Choices made".
  - [x] Task 7.4. Add `ThreeDSLoaderTest`: constructors and accessors; `isValidFile` for valid, empty, short, wrong
    magic, wrong first child and declared size over the file; load of a generated file with several objects and
    materials (chunks, names, materials, normals, texture coordinates, bounds); materials after the objects; keyframer,
    camera and unknown chunks skipped; a file without objects; an object without faces between two with faces;
    `maxVerticesInChunk` 3 and unlimited; listener calls with a mocked `GeometryLoaderListener` (start, progress up to 1,
    end, lock released); reload after finishing and after `abandonLoading`; truncated and malformed files
    (`LoaderException` and lock released); `NotReadyException`, `LockedException`, `NotAvailableException`; both
    readers through `setFileSizeLimitToKeepInMemory`; and, for each committed sample of Task 1, the number of chunks'
    triangles equals the count of `3ds-samples.md` (named constants), every texture file name of that table is in a
    material, and all normals have unit length.
    If a count differs from MeshLab's, find out why and fix the loader; do not change the expected value.
  - [x] Task 7.5. Add `THREE_DS` to `GeometryFormat` after `MESHROOM` ("3DS format of Autodesk 3D Studio (meshes and
    materials, read only)"), the case `THREE_DS -> new ThreeDSLoader(file, listener)` in `GeometryLoader.create`, and in
    `GeometryFormatDetector`: the constant `THREE_DS_EXTENSION = ".3ds"`, the check with `ThreeDSLoader.isThreeDSHead`
    right before the `BINARY2` check, the extension in `detectByExtension` and the updated Javadoc of `detect`.
  - [x] Task 7.6. Update `GeometryFormatTest` (array of values and count), `GeometryLoaderTest`
    (`create_whenThreeDSContent_returnsThreeDSLoader`) and `GeometryFormatDetectorTest` (3DS content with any name, the
    extensions `.3ds` and `.3DS` for an unreadable head, a binary STL and a binary v2 file that are still detected as
    such, and a file that starts with `MM` but is not 3DS).

- [x] **Task 8. Textures of a 3DS source in the writers** _(java)_ — implemented, tests added (GeometryLoader, PLYLoader, ThreeDSLoader, GeometryWriter and its 7 subclasses, TextureOutput, GeometryWriterTest, TextureOutputTest); group validation pending.
  - [x] Task 8.1. In `GeometryLoader` add the package-private method `List<Material> getTextureMaterials()` that returns
    `List.of()`; `PLYLoader` and `ThreeDSLoader` override it. In `GeometryWriter`, rename `writePlyTextures` to
    `writeDeclaredTextures` (and its helpers and Javadoc accordingly), replace the `instanceof PLYLoader` test with
    `loader.getTextureMaterials()`, and update the calls in `BinaryWriter`, `GLTFWriter`, `JsonWriter`, `OBJWriter`,
    `PLYWriter`, `ThreeMFWriter` and `USDZWriter`. The behaviour for PLY must not change.
  - [x] Task 8.2. In `TextureOutput.findImage`, when the exact name is not found and the loader is a `ThreeDSLoader`,
    accept the only regular file of the folder of the source whose name equals the texture name ignoring case (3DS stores
    8.3 names, usually in upper case). None or more than one match gives `null`. The confinement to the folder of the
    source that `resolveInside` enforces is kept.
  - [x] Task 8.3. Tests: in `GeometryWriterTest` (or the test class that covers `writePlyTextures` today), a 3DS source
    with a texture provided by the listener, rejected by the listener (texture removed and `TEXTURES` lost) and found
    by default next to the source with a different case; in `TextureOutputTest`, the case-insensitive search (one match,
    none, two matches, a source that is not 3DS). Images are existing fixtures of the repository copied into `@TempDir`.

- [x] **Task 9. Conversion matrix** _(java)_ — implemented, tests added in `FormatConversionTest`; group validation pending.
  - [x] Task 9.1. In `FormatConversionTest` add `Source.THREE_DS` with a file generated by `ThreeDSTestFileBuilder` that
    holds everything the format can hold here (two named objects, smoothing groups, texture coordinates, two named
    materials, one with a texture map and its image next to the file), its case in the creation `switch`, and its row in
    `EXPECTED_LOST` with one cell for each `Target`, derived from the lost-feature sets of each writer and checked by
    running the test (a cell is never adjusted without understanding why the writer reports it).
  - [x] Task 9.2. Add the round-trip checks that the other mesh sources have (triangle count kept in every target that
    holds triangles). There is no `Target.THREE_DS`.

### Group 5 — Parallelizable: no — fixes of both tasks can touch the same classes

- [x] **Task 10. Performance with very large files** _(java)_ — everything in the scratchpad; only fixes and their tests
  are committed. Result: no fix needed, no code or test changed; 1100 objects (2.45 GB, the 32-bit root chunk does not allow 2000), peak heap 131-139 MB with -Xmx200m, 6.0 s full vs 3.1-3.7 s half (linear), 9-12 M triangles/s vs STL 31-33 M; transcript in the scratchpad bench/transcript.txt
  - [x] Task 10.1. Generate a 3DS file over 2 GB (about 2000 objects of 65535 vertices and 65535 faces, with materials
    and smoothing groups; the size of the root chunk is 32-bit, so stay under 4 GB) and a second one with the same
    objects but their faces in random order.
  - [x] Task 10.2. Load both with `-Xmx200m`, with `MappedFileReaderAndWriter` (default) and with `FileReaderAndWriter`
    (`setFileSizeLimitToKeepInMemory(0)`), and record time, peak heap, chunks and triangles. As there is no previous
    3DS loader, compare the triangles per second with `STLLoader` on a binary STL of similar size. The time must grow
    linearly with the number of objects (measure a file of half the size too).
  - [x] Task 10.3. Fix what the measurements show (an `OutOfMemoryError`, a cast to `int` of a position, one system call
    per value) with a test for each fix, and write the results in a transcript file in the scratchpad.

- [x] **Task 11. API and compatibility checks** _(java)_
  - [x] Task 11.1. Compare `javap -protected` of the compiled classes with `develop`: the only differences must be the
    new public class `ThreeDSLoader` and the value `GeometryFormat.THREE_DS`. `git diff develop -- pom.xml` is empty.
  - [x] Task 11.2. Run the whole build and the analysis of `CLAUDE.md` (`mvn clean install -P '!extras'`, Checkstyle of
    main and tests, PMD, CPD, SpotBugs): all at 0. Duplication with `STLLoader` or `STLWriter` that must stay is wrapped
    in `// CPD-OFF` / `// CPD-ON` with its reason.

### Group 6 — Parallelizable: yes (one task)

- [x] **Task 12. Documentation** — format-3ds.adoc, nav, index, conversion (3DS row copied from EXPECTED_LOST), reference (3DS: memory and speed), whats-new, README, CHANGELOG, CLAUDE.md updated; `npm run build` OK, 2 Mermaid diagrams valid, main and test Javadoc without errors
  - [x] Task 12.1. Run `/iru-update-docs` for: a new page `docs/modules/ROOT/pages/format-3ds.adoc` (what is read, the
    mapping table, normals from smoothing groups, materials and textures by file name, what is skipped, coordinate
    system, limits, an example of loading and of converting to glTF), its entry in `docs/modules/ROOT/nav.adoc`,
    `index.adoc` (description, loader list, detection order and extensions, `GeometryFormat` values, the Mermaid diagram
    of input formats and the page links), `conversion.adoc` (the 3DS row, copied from `EXPECTED_LOST`, and the prose that
    describes the rows), `reference.adoc` (validation and exceptions of the loader, loaders that default to 65535
    vertices) and `whats-new.adoc` (Unreleased).
  - [x] Task 12.2. Update `README.md` (format sentence, loader list and a 3DS section), `CHANGELOG.md` (Unreleased,
    Added) and `CLAUDE.md` (first paragraph, the baseline line with the new number of tests and coverage, and the
    "Used today" column of the dependency table only if an irurueta class is newly used).
  - [x] Task 12.3. Validate: `cd docs && npm run build`; the Mermaid check of `CLAUDE.md` (quote any label with
    parentheses or other punctuation) followed by `git checkout -- node_modules/.package-lock.json`; and the Javadoc of
    main and test sources without errors
    (`mvn clean test-compile javadoc:javadoc-no-fork javadoc:test-javadoc-no-fork -Dshow=private -P '!extras'`).
