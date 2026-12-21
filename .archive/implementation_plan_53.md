# Implementation plan — Scientific and legacy formats: OFF, VTK, COLLADA, DXF, VRML/X3D and Gaussian splats

## Task summary

The library reads and writes the common mesh and point-cloud formats, but not the scientific and legacy ones listed in
issue #53 (part of epic #41). This plan adds, using only the JDK (`javax.xml.stream`, `java.util.zip`) and the irurueta
classes already declared:

- **OFF** (Geomview, CGAL, ModelNet): `OFFLoader`, `OFFWriter`.
- **VTK**: `VTKLoader`, `VTKWriter` for legacy `.vtk` `POLYDATA` (ASCII, binary) and XML `.vtp` (ASCII, base64, raw).
- **COLLADA** `.dae`: `COLLADALoader` (read only).
- **DXF**: `DXFLoader` (read only, text and binary).
- **VRML 2.0 / X3D**: `X3DLoader` (read only: `.wrl`, `.x3dv`, `.x3d`, and gzipped files).
- **Gaussian splats**: 3DGS PLY through the existing `PLYLoader` / `PLYWriter`, `SPLATLoader` / `SPLATWriter` (`.splat`)
  and `SPZLoader` / `SPZWriter` (SPZ versions 1 to 3 read, 2 and 3 written). SPZ version 4 is rejected with a clear error.

Decided with the user:
- **All six families in this plan and one pull request**, which closes the issue.
- **All the optional parts are included**: the SPZ writer, binary DXF, zlib-compressed `.vtp` (reading) and gzipped VRML
  (`.wrz` and gzipped `.wrl`).
- **Samples are downloaded, and a few small ones are committed.** Public samples and reference readers (PyPI) go to the
  scratchpad. Only small samples whose licence allows redistribution are committed, with source, licence and reference
  counts in a notes file, as in #52.
- **Splat values follow the 3DGS PLY convention** in every loader: `f_dc_0..2`, `f_rest_*`, `opacity` (logit), `scale_0..2`
  (natural logarithm) and `rot_0..3` (w, x, y, z), one attribute of 1 component each, in the axes of a 3DGS PLY (RDF: right,
  down, front). `SPLATLoader` and `SPZLoader` add 8-bit RGB colours for ordinary viewers.
- **Screenshots of the converted files opened in online viewers are posted on the pull request** (Task 29).

Choices made (challenge them during review):
- **No change in `pom.xml`.**
- **Seven `GeometryFormat` values appended after `THREE_DS`**, so no ordinal changes: `OFF`, `VTK`, `COLLADA`, `DXF`, `X3D`,
  `SPLAT` and `SPZ`. **`X3D` covers VRML 2.0 too** (VRML97 and X3D are encodings of the same node model, as
  `USDZ` covers USDA and USDC). A 3DGS PLY file stays `PLY`: it is a PLY file and `PLYLoader` already returns its properties.
- **Stage, then build chunks.** The five mesh formats refer to vertices in any order, and some (X3D XML, VRML) give the
  indices before the coordinates. Each loader stages its arrays in a temporary file in `load()` (as `USDZLoader` and
  `ThreeMFLoader` do) and chunks are then built with bounded memory by one shared builder. `ChunkSplitter` is not enough
  because it has a single index for all the arrays.
- **Polygons are triangulated, none is dropped.** A convex quad or polygon is a fan; a concave one goes through
  `FaceTriangulator` (irurueta-geometry); a degenerate one is a fan. The convexity test is local, over primitives, because
  `Point3D` objects per face would be too slow in the hot path (stated in its Javadoc).
- **Scene graphs are flattened** and the transforms applied (COLLADA nodes, VRML `Transform`, DXF `INSERT`): chunks carry no
  transform, and an instanced mesh gives chunks for each instance.
- **Coordinates are returned as stored** (no change of units or up axis), as in 3DS. `COLLADALoader` gives
  `getMetersPerUnit()` and `getUpAxis()`.
- **Material names are not kept**, as in the glTF, 3MF and USD loaders. Only the **diffuse texture** is read, by file name,
  because `GeometryWriter.writeDeclaredTextures` handles only that one (as in 3DS).
- **DXF: the chunk name is the layer, and the colour (ACI or true colour) is the diffuse colour of its material.** `INSERT` is
  expanded, because most real files keep their meshes in blocks.
- **`.splat` has no magic number**: it is detected by its extension and a length that is a multiple of 32.
- **A source without splat attributes can be written to `.splat` and SPZ**: each vertex is an opaque round splat with its
  colour (white without colours) and the size of `setDefaultScale(float)` (0.01 by default).
- **Splat writers do not add the origin of a point-cloud source** (they hold `float` or 24-bit positions); `setOrigin` does it.
- **`VTKWriter` writes uncompressed files**, legacy binary by default, or XML with raw appended data when the output file
  ends in `.vtp`.

Not in scope: Geomview binary OFF, `4OFF` and `nOFF`; VTK data sets other than PolyData, LZ4 and LZMA compression and cell data;
`.zae`, COLLADA animation, cameras, lights, morphs and skinning (a skinned mesh is read in its bind shape), splines and
textures other than the diffuse one; DXF curves, solids (`3DSOLID`), `POLYLINE` M×N meshes, subdivision levels of `MESH`
above 0 and attributes; VRML 1.0, `.x3db`, `PROTO` instances, `Inline`, scripts, `Extrusion`, `ElevationGrid` and the
primitive shapes (`Box`, `Sphere`...); SPZ extensions (they are skipped) and version 4; and everything under "Not planned" in
the issue. Each loader says in its Javadoc and docs page what it skips.

Source: GitHub issue #53
Base branch: develop
Evidence: screenshot,cli,text; target: pr (screenshots: the converted files of Task 29 opened in online viewers, posted on the pull request)
Evidence captures: /var/folders/pk/c9h_ys5j7n9djfd4c18pbnhm0000gn/T//iru-evidence-53.KB67DF
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "OFF (Geomview, CGAL, ModelNet dataset): reader and writer, including `COFF` and `NOFF`." | unit tests `OFFLoaderTest`, `OFFWriterTest`; samples against a reference reader | Task 11, Task 12, Task 27 | text, screenshot |
| 2 | "legacy `.vtk` `POLYDATA`, ASCII and binary" | unit tests `VTKLegacyReaderTest`, `VTKLoaderTest`, `VTKWriterTest` | Task 16, Task 18, Task 22 | text, screenshot |
| 3 | "XML `.vtp` (PolyData), with ASCII, raw and base64 data, and uncompressed only at first" (zlib included, as decided) | unit tests `VTKXmlReaderTest`, `VTKLoaderTest`, `VTKWriterTest`; files read by the `vtk` package | Task 17, Task 18, Task 22, Task 27 | text, screenshot |
| 4 | "point data arrays map to extra attributes"; VTK "reader and writer" | unit tests `VTKLoaderTest`, `VTKWriterTest` | Task 16, Task 17, Task 18, Task 22 | text |
| 5 | "COLLADA `.dae` [...]: reader for meshes, materials and textures, with the scene graph flattened." | unit tests `COLLADASceneReaderTest`, `COLLADALoaderTest`; committed samples | Task 19, Task 23 | text, screenshot |
| 6 | "DXF (AutoCAD exchange): reader for mesh entities only (`3DFACE`, `POLYLINE` polyface meshes, `MESH`). Text DXF first, binary DXF optional." (binary included, as decided) | unit tests `DXFGroupReaderTest`, `DXFLoaderTest`; samples against `ezdxf` | Task 20, Task 24, Task 27 | text, screenshot |
| 7 | "VRML 2.0 / X3D (ISO/IEC 19775; COLMAP exports VRML): reader for `IndexedFaceSet` and `PointSet`." | unit tests `X3DClassicParserTest`, `X3DXmlParserTest`, `X3DLoaderTest`; committed samples | Task 21, Task 25 | text, screenshot |
| 8 | "PLY 3DGS: `f_dc_*`, `f_rest_*`, `opacity`, `scale_*` and `rot_*` as extra attributes (#46). Reader and writer." | unit test `GaussianSplatConversionTest` | Task 26 | text, screenshot |
| 9 | "`.splat` (raw binary of 32 bytes per splat). Reader and writer." | unit tests `SPLATLoaderTest`, `SPLATWriterTest` | Task 13 | text, screenshot |
| 10 | "Niantic SPZ versions 1 to 3, which are gzip-compressed, with `java.util.zip` from the JDK. Reader, and optionally a writer." (writer included, as decided) | unit tests `SPZLoaderTest`, `SPZWriterTest`; files compared with the reference library | Task 14, Task 15, Task 27 | text, screenshot |
| 11 | "SPZ version 4 is not planned" | unit tests `SPZLoaderTest`, `GeometryFormatDetectorTest` (clear `LoaderException`) | Task 14, Task 26 | text |
| 12 | "Each format has a `GeometryFormat` value" | unit tests `GeometryFormatTest`, `GeometryFormatDetectorTest`, `GeometryLoaderTest` | Task 2, Task 26 | text |
| 13 | "[Each format has] sample-file tests" | the loader tests over the committed samples, with the counts of the reference readers | Task 1, Tasks 11, 13, 14, 22 to 25 | text |
| 14 | "[Each format has] a docs page and conversion matrix entries." | `FormatConversionTest`; `cd docs && npm run build`; Mermaid validation | Task 26, Task 30 | none |
| 15 | derived: very large files are read and written with bounded memory and no quadratic time (project rule) | benchmark with `-Xmx200m` and files over 2 GB, with both readers and faces in random order | Task 28 | text |
| 16 | derived: the public API only grows, `pom.xml` does not change and the quality baselines stay at 0 | `javap -protected`, `git diff develop -- pom.xml`, full analysis | Task 28 | text |
| 17 | derived (asked by the user): screenshots of converted files in online viewers are on the pull request | captures of Task 29, posted by `/iru-evidence` | Task 29 | screenshot |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Main paths are relative to
`src/main/java/com/irurueta/geometry/io/` and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines are all 0
(7627 tests, 98.65% line and 94.21% branch coverage).

- **Loaders.** `GeometryLoader` implements the constructors, `prepareLoading()`, `loadReleasingLockOnFailure`,
  `readReleasingLockOnFailure`, `createRestartingIteratorListener()`, `getEffectiveMaxVerticesInChunk()`, and the package-private
  hooks `getTextureMaterials()`, `readsFile(File)` and `abandonLoading()`. `create` is an exhaustive `switch` over
  `GeometryFormat`, so a new value does not compile without a case.
- **Staged loaders are the model.** `USDZLoader.startLoading` stages in `load()` with `ChunkStaging` (temporary file; `putFloat`,
  `putInt`, `readFloats(offset, count)`, `readInts`), reports progress from a counting stream (`STAGING_PROGRESS`), and deletes
  the files in `releaseResources()`, called on finish, failure, `close()` and `abandonLoading()`. `ThreeMFChunkBuilder` builds
  chunks from corners with two indices (map of 64-bit keys, windows read in ascending order) and `ThreeMFTriangleBlocks`
  distributes triangles by material in bounded blocks, but both are tied to 3MF types.
- **Detection.** `GeometryFormatDetector.detect` checks the content in order (COLMAP names, PLY, SfM text, PCD, E57, LAS, binary
  v3, GLB, 3MF, USD, 3DS, binary v2, Meshroom, JSON, glTF, STL, OBJ, XYZ) and then the extension. Binary v2 is a first byte
  of 2, and OBJ and XYZ are permissive, so the new checks go before `BINARY2`.
- **Writers.** `GeometryWriter.runWriting` handles locks, listener, lost features and `strict`. `PLYWriter` stages the source once
  in a temporary binary v3 file (`stage`, `reduce`, `Summary`), all in private methods, and `PointCloudWriter` does the same for
  points, with `getHeldFeatures()`, `holdsAttribute(name)`, `writeHeader`, `writePoints(out, summary, chunk)` and `writeEnd`.
  `PointCloudWriter.getOrigin()` returns the origin of a `PointCloudLoader` source.
- **Splats today.** Nothing knows about them. `PLYLoader` returns each extra scalar as `VertexAttribute(name, 1, values)` and
  `PLYWriter` writes the attributes, so a 3DGS PLY should already survive; no test checks it (62 properties for each vertex).
- **XML.** `XmlReaders.newReader(InputStream)` gives a hardened StAX reader that **rejects any DOCTYPE**, which most X3D files
  have. StAX also gives each attribute as one `String`, and X3D keeps all its coordinates in attributes, so it cannot be read
  with bounded memory through StAX. Element text (COLLADA, VTP) arrives in pieces and is fine.
- **Other pieces to reuse.** `GLTFScene.multiply(double[], double[])`, `GLTFLoader.transformOf(double[])`,
  `DataChunk.applyTransform()` (it also fixes the winding of mirrored transforms), `FaceTriangulator`, `ChunkArrays`,
  `ChunkChecks`, `GeometryOutput`, `TextLines.split`, `MaterialConverter.toSrgb`, `TextureOutput.findImage`, and `Quaternion`
  and `AxisRotation3D` of irurueta-geometry for the rotations of nodes (one per node, not a hot path).
- **Tests and docs.** `GeometryFormatTest` has the array of all values. `FormatConversionTest` has the enums `Source` and `Target`
  and `EXPECTED_LOST` (one row for each source, one cell for each target). `conversion.adoc` holds the same matrix by hand.
  `3ds-samples.md` is the model of the notes of committed samples.

### Mapping (the specification that the tasks implement)

**OFF.** Header keyword `[ST][C][N]OFF`, optional (a file with extension `.off` may start with the counts), and the counts may
follow on the same line, even glued (`OFF490 518 0` in ModelNet). Then vertices, faces and edges (the last one is ignored and may
be missing). `#` starts a comment; empty lines are skipped. A vertex is `x y z`, then the normal (`N`), the colour (`C`) and the
texture coordinates (`ST`). A colour has 3 or 4 values: whole numbers are 0 to 255; when any has a decimal point they are 0 to 1.
A face is `n i1 … in` and an optional colour of 3 or 4 values (a single value is an index of a colour map, and is ignored). `n`
of 1 is a point, 2 a line, 3 or more a polygon. A face colour gives its colour to the corners of the face, so vertices are split
as needed. A file without faces is a point cloud. `OFF BINARY`, `4OFF` and `nOFF` are a `LoaderException`.

**VTK legacy.** `# vtk DataFile Version x.y`, a title, `ASCII` or `BINARY` (big endian), `DATASET POLYDATA` (another data set is a
`LoaderException` that names it). `POINTS n type`; `VERTICES`, `LINES`, `POLYGONS` and `TRIANGLE_STRIPS`, either `count size` with
`n i1 … in` records, or (version 5) `offsets connectivity` with `OFFSETS type` and `CONNECTIVITY type`. `POINT_DATA n`: `NORMALS`,
`TEXTURE_COORDINATES`, `SCALARS` (+ `LOOKUP_TABLE`), `COLOR_SCALARS`, `VECTORS`, `TENSORS` and `FIELD`; `METADATA` blocks,
`CELL_DATA` and string arrays are skipped. Types: `bit`, `[unsigned_]char|short|int|long`, `vtkIdType`, `vtktypeint64`, `float`,
`double`. Names are percent-encoded.

**VTP.** `VTKFile type="PolyData"`, `byte_order`, `header_type` (`UInt32` when missing, or `UInt64`), `compressor` (missing or
`vtkZLibDataCompressor`; another one is a `LoaderException` that names it). Each `Piece` is read as a mesh of its own. `DataArray`
with `format` `ascii`, `binary` or `appended` (`encoding` `raw` or `base64`, `offset` from the character after `_`). Uncompressed
data is a header with the number of bytes and the data, encoded together in base64. Compressed data is a header (number of
blocks, block size, size of the last block when partial, compressed size of each block), encoded on its own, and then the blocks.
Raw data is not valid XML: the file is scanned once for `<AppendedData`, and StAX only gets the bytes before it.

**VTK to chunks.** Points not used by any cell are returned only when there are no cells at all (then the file is a point cloud).
Poly-lines give segments; strips give triangles with alternating winding. Normals and texture coordinates (the first 2 components)
map to the chunk. Colours are `COLOR_SCALARS`, or an unsigned byte array of 3 or 4 components that is the active scalars or is
named `RGB`, `RGBA` or `Colors` (ignoring case). Every other point array is an extra attribute with its name and components
(`float`: 64-bit values lose precision, as documented in #46).

**COLLADA** (1.4 and 1.5). `library_geometries/geometry/mesh`: `source` (`float_array` with its `accessor` `offset` and `stride`),
`vertices`, and `triangles`, `polylist`, `polygons` (`ph` is read without its holes), `tristrips`, `trifans`, `lines` and
`linestrips`, with the inputs `VERTEX` (`POSITION`, and also `NORMAL`, `TEXCOORD`, `COLOR` inside `vertices`), `NORMAL`, `TEXCOORD`
(the lowest `set`; the second one is lost) and `COLOR`. `library_visual_scenes` and `library_nodes`: `matrix`, `translate`,
`rotate`, `scale`, `skew` and `lookat` composed in order; `instance_geometry` and `instance_controller` (the source geometry with
its `bind_shape_matrix`) with `bind_material`, and `instance_node` (a cycle is a `LoaderException`). Only the scene of `<scene>` is
returned; without one, every geometry once. Chunk name: the name of the node, or of the geometry. Materials: `profile_COMMON` with
`phong`, `blinn`, `lambert` or `constant`: `ambient`, `diffuse`, `specular` and `emission` (0 to 1), `shininess`, `transparent` with
`opaque` `A_ONE` (default) or `RGB_ZERO`, and `transparency` (stored as the percentage of transparency, as 3DS). Diffuse texture:
`sampler2D` → `surface` → `image` → `init_from` (percent-decoded; only the file name of an absolute URI).

**DXF.** Text: pairs of lines (group code, value). Binary: sentinel `AutoCAD Binary DXF\r\n\x1a\0`, codes of 1 byte (up to R12) or
2 bytes, and values by the range of the code. Sections `TABLES` (`LAYER`: name 2, colour 62, true colour 420), `BLOCKS` and
`ENTITIES`. `3DFACE`: corners 10-13, 20-23, 30-33 (a triangle when the last two are equal). `POLYLINE` with bit 64 of code 70:
`VERTEX` with bits 128 and 64 is a position, with bit 128 only a face (71 to 74, 1-based, a negative index is an invisible edge),
up to `SEQEND`. `MESH`: vertices (92, then 10, 20, 30) and faces (93, then the list of codes 90: count and indices). `INSERT`:
block 2, point 10-30, scale 41-43, rotation 50, columns and rows 70, 71, 44, 45, extrusion 210-230 (arbitrary axis algorithm);
nested inserts are expanded and a cycle is a `LoaderException`. Colour: 420, else 62, where 256 is the colour of the layer and 0
that of the `INSERT`. ACI 1 to 9 and 250 to 255 are a table; 10 to 249 are computed (24 hues, 5 levels, 2 saturations).

**VRML and X3D.** `#VRML V2.0 utf8` and `#X3D Vx.y utf8` share a parser of text; `<X3D>` has a parser of XML that streams the
values of attributes and skips the DOCTYPE. `#VRML V1.0` is a `LoaderException`. Nodes: `Group`, `Transform` (`translation`,
`rotation`, `scale`, `scaleOrientation`, `center`), `Anchor`, `Billboard`, `Collision`, `StaticGroup`, `Switch` (`whichChoice`),
`LOD` (first level), `Shape`, `IndexedFaceSet`, `IndexedLineSet`, `PointSet`, and the triangle sets of X3D that exporters use
(`TriangleSet`, `IndexedTriangleSet`), with `Coordinate`, `Normal`, `TextureCoordinate`, `Color` and `ColorRGBA`, `DEF` and `USE`.
Fields `coordIndex`, `normalIndex`, `texCoordIndex`, `colorIndex`, `colorPerVertex`, `normalPerVertex` and `ccw` (when `FALSE` the
faces are reversed). `Appearance`: `Material` (`diffuseColor`, `ambientIntensity` × diffuse, `specularColor`, `emissiveColor`,
`shininess` × 128, `transparency`), `ImageTexture` (first `url` that is a file, `repeatS`, `repeatT`) and `TextureTransform`
(`scale`, `translation`). Any other node is skipped, whole. Chunk name: the `DEF` of the shape or of its nearest named group.

**Splats.** `C0 = 0.28209479177387814`.

| Value | 3DGS PLY (the convention) | `.splat` (32 bytes, little endian) | SPZ |
|---|---|---|---|
| Position | `float` | 3 `float` | 3 × 24-bit fixed point (version 1: half floats) |
| Scale | `ln(s)` | 3 `float`, linear | byte: `b / 16 - 10` |
| Colour | `f_dc` | 3 bytes: `0.5 + C0 · f_dc` | 3 bytes: `f_dc = (c / 255 - 0.5) / 0.15` |
| Opacity | logit | byte: sigmoid | byte: sigmoid |
| Rotation | w, x, y, z | 4 bytes w, x, y, z: `q · 128 + 128` | version 1, 2: x, y, z as `b / 127.5 - 1`; version 3: smallest three |
| Harmonics | `f_rest`: all of red, then green, then blue | lost | byte: `(b - 128) / 128`, colour channel varies fastest |
| Axes | RDF | RDF | RUB |

SPZ header (after gunzip): magic `NGSP`, version, number of points (32-bit), degree of the harmonics (0 to 4: 0, 9, 24, 45 or 72
values), fractional bits, flags (bit 0 antialiased, bit 1 extensions), reserved byte; then all the positions, alphas, colours,
scales, rotations and harmonics. Smallest three: the 2 high bits are the index (x, y, z, w) of the largest component and each of
the others has a sign bit and 9 bits, scaled by `sqrt(1/2)`; the last one stored is in the low bits. RUB to RDF: `y` and `z` of the
position, and `y` and `z` of the quaternion, change sign, and harmonics by their index: with `x = 1`, `y = z = -1`, the factors are
`y, z, x, xy, yz, 1, xz, 1, y, xyz, y, z, x, z, x, xy, yz, xy, yz, 1, xz, 1, xz, y`. An alpha of 0 or 255 would give an
infinite logit, so it is read as 0.25 / 255 or 254.75 / 255, which is written back as the same byte. When writing, harmonics are
quantised as the reference library does by default (5 bits for degree 1, 4 for the others), and the fractional bits are 12, or
fewer when the bounds need it. Reference: `src/cc/load-spz.cc` of nianticlabs/spz (MIT), and `convert.py` of antimatter15/splat.

**Lost features of the new writers.** `OFFWriter` holds `TRIANGLES`, `LINES`, `NORMALS`, `VERTEX_COLORS`, `COLOR_ALPHA`, and `POINTS`
only when the source has nothing else. `VTKWriter` holds those, `POINTS` always, `TEXTURE_COORDINATES` and `EXTRA_ATTRIBUTES`.
`SPLATWriter` and `SPZWriter` are point-cloud writers that hold colours and the splat attributes (`SPLATWriter` not `f_rest_*`).
Transforms are applied. Float colours are written as 8-bit sRGB and reported, as in `PLYWriter`.

## Implementation steps

Every task is implemented in Java 21 with Javadoc on every member, and JUnit 5 and Mockito tests that follow `CLAUDE.md` (names
`method_whenCondition_expectedResult`, named constants, `SEED`, `@TempDir`). New classes are package-private and `final` unless
stated. Positions, lengths and counts are `long`. No data is kept in the heap in proportion to the size of the file, and a size
declared in a header never allocates memory by itself. Loaders must behave the same with both readers
(`setFileSizeLimitToKeepInMemory`). Temporary files are deleted on success, failure, `close()` and `abandonLoading()`. Tests run
through the `iru-gate-runner` agent (`Agent({description: "Run tests for <selector>", subagent_type: "iru-gate-runner", prompt:
"Invoke Skill({skill: \"iru-java-test\", args: \"<selector>\"}) ..."})`). Never commit `build-info.properties`, `.DS_Store` or
`.secrets.baseline`.

### Group 1 — Parallelizable: yes — they create different files

- [x] **Task 1. Sample files and reference counts** — nothing here is Java code — samples in src/test/java/com/irurueta/geometry/io (18 files + scientific-samples.md), not committed (caller review); references: pymeshlab, vtk, ezdxf, spz 1.1.0 built from nianticlabs/spz; VRML/X3D/COFF cube authored (assimp has no small mesh WRL/X3D).
  - [x] Task 1.1. In the scratchpad, each download in its own new folder: from `assimp/assimp`, `test/models/OFF`, `Collada`, `DXF`,
    `WRL` and `X3D` (BSD 3-Clause; read `Collada/licence.md`, `WRL/credits.txt` and the READMEs for exceptions; nothing from
    `models-nonbsd`); from `nianticlabs/spz`, its samples (MIT); a legacy `.vtk` and a `.vtp` of the VTK or PyVista test
    data (BSD, MIT); a small public 3DGS PLY and a `.splat`.
  - [x] Task 1.2. In a scratchpad virtual environment install `pymeshlab`, `trimesh`, `meshio`, `vtk`, `ezdxf`, `plyfile` and, if it
    builds, the Python binding of `spz` (there is no `cmake` on this machine; `cmake` is also a PyPI package. If it still does not
    build, use another reader of SPZ and say which). Print vertices, triangles (after triangulating) and bounding box of each sample,
    with Python `-I` and the scripts in a folder of their own.
  - [x] Task 1.3. Commit under `src/test/java/com/irurueta/geometry/io/` one to three samples under 50 KB for each of OFF, VTK, VTP,
    COLLADA (one with a texture), DXF, VRML and X3D, and for the splat formats if a small one exists (otherwise a file cut to a few
    hundred splats with the reference tool). Prefix the name with its origin (`assimp-Cube.off`). No image is committed.
  - [x] Task 1.4. Add `scientific-samples.md` next to them, as `3ds-samples.md`: URL and commit, licence text, and a table with the
    counts and bounding box, and the tool and version that gave them. A sample whose licence is not clear is not committed.
- [x] **Task 2. Format values** _(java)_ -- implemented; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green
  - [x] Task 2.1. In `GeometryFormat.java` append `OFF`, `VTK`, `COLLADA`, `DXF`, `X3D`, `SPLAT` and `SPZ`, with Javadoc. In
    `GeometryLoader.create` add a placeholder case that throws `LoaderException`, which Task 26 replaces. Update `GeometryFormatTest`.
- [x] **Task 3. `PolygonTriangulator`** _(java)_ -- implemented, tests added (PolygonTriangulator.java, PolygonTriangulatorTest.java); validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green
  - [x] Task 3.1. `int triangulate(float[] coords, int corners, int[] result)`: gives the corners (0 to n - 1) of `n - 2` triangles.
    Triangles directly; convex polygons (all the corner cross products on the side of the area vector) as a fan; concave ones with
    `FaceTriangulator`; a fan when it fails or returns another number of triangles. The winding of the polygon is kept.
  - [x] Task 3.2. `PolygonTriangulatorTest`: triangle, convex and concave quad, L-shaped polygon in several planes (sum of areas equal
    to that of the polygon, no triangle outside), collinear corners, repeated corners, zero area, winding, random convex polygons.
- [x] **Task 4. Staged meshes** _(java)_ _(done: StagedMesh.java, MeshStager.java, TriangleBlocks.java; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green)_
  - [x] Task 4.1. Generalise `ThreeMFTriangleBlocks` into `TriangleBlocks<K>` (any key and number of integers for each triangle), used _(done: TriangleBlocks.java replaces ThreeMFTriangleBlocks, ThreeMFModelReader and ThreeMFModelReaderTest adapted; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green)_
    by 3MF without any change of behaviour, so that no code is duplicated. The existing 3MF tests must pass unchanged.
  - [x] Task 4.2. Create `StagedMesh`: positions, and optional normals, texture coordinates, colours (8-bit, 3 or 4 components) and _(done: StagedMesh.java; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green)_
    named attributes, each with its position in a `ChunkStaging`, its number of elements, and whether it is indexed by the
    index of the position or by its own index in the corner; and its groups of primitives (type, material key, blocks).
  - [x] Task 4.3. Create `MeshStager`, which readers use to fill one: `beginMesh()`, one sink for each array, _(done: MeshStager.java; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green)_
    `addPolygon(key, int[] corners, count)`, `addLine`, `addPoint`, `StagedMesh endMesh()`. Polygons are staged as they come, because
    the coordinates may arrive later, and are triangulated in `endMesh()` with `PolygonTriangulator`. Coordinates are read
    through a small cache of blocks with a maximum size; triangles never read them. An index out of range is a `LoaderException`.
  - [x] Task 4.4. `TriangleBlocksTest` (from the tests of the 3MF class) and `MeshStagerTest`: arrays before and after the polygons, _(done: TriangleBlocksTest, MeshStagerTest; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green)_
    corners with 1 to 4 indices, several keys interleaved, lines and points, every index error, a mesh without primitives, more
    vertices than the cache in random order, temporary files deleted.
- [x] **Task 5. `NumberTokenizer`** _(java)_ — implemented, tests added; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green.
  - [x] Task 5.1. Receives text in pieces of any size (`accept(char[], int, int)`, `end()`) and gives each number to a sink as `double` or
    `long`, joining numbers cut between pieces, with configurable separators (white space, and commas for VRML). It creates no
    `String` for whole numbers and simple decimals. A malformed or endless number (over 512 characters) is a `LoaderException`.
  - [x] Task 5.2. `NumberTokenizerTest`: every split point of a text, signs, exponents, `nan` and `inf` (accepted, as VTK writes them),
    limits of `long`, results equal to `Double.parseDouble` for random values, every error.
- [x] **Task 6. `GzipFiles`** _(java)_ — GzipFiles.java, GzipFilesTest.java; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green
  - [x] Task 6.1. `isGzip(byte[] head)`, `readHead(File, int)` (first bytes after decompressing; empty when it is not valid) and
    `decompress(File, long maxBytes)` to a temporary file, in blocks. A truncated or corrupted file is a `LoaderException`.
  - [x] Task 6.2. `GzipFilesTest`: round trip, several members, truncated, corrupted, not gzip, the limit.
- [x] **Task 7. `PlanarOutput`** _(java)_ — PlanarOutput.java, PlanarOutputTest.java; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green
  - [x] Task 7.1. One temporary file for each array of a format that stores its arrays one after another (SPZ, VTK): `stream(name)`,
    `length(name)`, `copyTo(name, OutputStream)`, `close()` deletes them. `PlanarOutputTest`.
- [x] **Task 8. `GaussianSplats`** _(java)_ — implemented, tests added; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green
  - [x] Task 8.1. The names of the attributes, `C0`, and the conversions of the mapping as static methods over primitives: logit and
    sigmoid with the limits, scales, colours, quaternions (normalise; first three; smallest three), harmonics (quantisation, order,
    signs), half floats (`Float.float16ToFloat`), `harmonicsOf(degree)` and `degreeOf(count)`.
  - [x] Task 8.2. `GaussianSplatsTest`: known values computed with the formulas of the mapping, byte → value → byte for the 256 values of
    each encoding, both quaternion encodings with each component as the largest, a zero quaternion (identity), signs applied twice.
- [x] **Task 9. `XmlHeads`** _(java)_ — implemented, tests added; validated: Checkstyle/PMD/CPD/SpotBugs 0, tests green.
  - [x] Task 9.1. `static String rootName(byte[] head)`: the local name of the root element, after a byte order mark (UTF-8, UTF-16),
    declaration, comments and DOCTYPE; `null` when it is not XML or the head is too short. `XmlHeadsTest`.

### Group 2 — Parallelizable: yes — different files, on top of Group 1

- [x] **Task 10. Chunks from staged meshes and shared bases** _(java)_ — implemented, tests added (IndexedChunkBuilderTest 13, AbstractStagedLoaderTest 15, AbstractStagedMeshWriterTest 24, AbstractSplatWriterTest 14); line/branch coverage of the new classes 97-100% / 94-100%; validated: Checkstyle (main, test)/PMD/CPD/SpotBugs 0, Javadoc without errors, 7840 tests green. Added helpers: `StagedGather` (shared with `ThreeMFChunkBuilder`), `StagedScene`, `StagedWriting` (shared with `PointCloudWriter`).
  - [x] Task 10.1. `IndexedChunkBuilder`: gives the `DataChunk`s of a `StagedMesh`, one group after another, at most `maxVertices` vertices.
    A vertex is a distinct tuple of indices, in a map of primitive arrays reused between chunks. Arrays are read in ascending
    order through windows, as `ThreeMFChunkBuilder`. It sets type, name, material, colours, attributes and bounding box.
    If CPD reports duplication with `ThreeMFChunkBuilder`, extract the common part instead of silencing it.
  - [x] Task 10.2. `AbstractStagedLoader extends GeometryLoader` (package-private abstract, as `AbstractFileLoader`): `load()` calls
    `abstract StagedScene stage(Progress)`, keeps the scene, and iterates its instances (mesh, transform, name, materials) applying
    the transform to each chunk. It handles progress, listeners, locks, `getTextureMaterials()` and the deletion of temporary files.
  - [x] Task 10.3. `AbstractStagedMeshWriter extends GeometryWriter` (package-private abstract): the four usual constructors, `getFile()`,
    the temporary folder, `write()` with the check of the source file, the staging of the source in a binary v3 file with the
    lost features of the subclass, a summary (vertices, triangles, lines, points, normals, colours, alpha, texture coordinates,
    attributes), the second pass, and the deletion of a partial output. `PLYWriter` is not changed unless CPD asks for it; if so,
    move the common part here with its tests unchanged.
  - [x] Task 10.4. `AbstractSplatWriter extends PointCloudWriter` (package-private abstract): `setDefaultScale` / `getDefaultScale` (positive
    and finite), `getOrigin()` that ignores the origin of the source, the sets of attributes that are complete, and a `Splat` view of each vertex
    of a chunk with the defaults of "Choices made" when attributes are missing.
  - [x] Task 10.5. `IndexedChunkBuilderTest` (shared and split vertices, limits of 3, 4 and unlimited, every array, groups, random order,
    bounds), `AbstractStagedLoaderTest`, `AbstractStagedMeshWriterTest` and `AbstractSplatWriterTest` with Mockito
    (`CALLS_REAL_METHODS`): listener calls, locks, reload, failures, temporary files, strict mode.

### Group 3 — Parallelizable: yes — each task creates its own classes

- [x] **Task 11. `OFFLoader`** _(java)_ — OFFLoader.java and OFFLoaderTest.java (105 tests pass); validated: full suite 8078 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors
  - [x] Task 11.1. Public class, constructors as `ThreeDSLoader`, with the mapping of OFF. `static boolean isOffHead(byte[], int)`.
  - [x] Task 11.2. `OFFLoaderTest`: every keyword, glued counts, no keyword, comments, colours as whole numbers and decimals, 3 and 4
    values, face colours, points, lines, polygons, no faces, truncated files, wrong counts and indices, rejected variants, the
    committed samples with their counts, both readers.
- [x] **Task 12. `OFFWriter`** _(java)_ — implemented, tests added (OFFWriter.java, OFFWriterTest.java, 17 tests passing); validated: full suite 8078 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors
  - [x] Task 12.1. Public class over `AbstractStagedMeshWriter`. Keyword from the summary (`OFF`, `COFF`, `NOFF`, `CNOFF`); colours as whole
    numbers with alpha; missing normals are 0 and missing colours white. Numbers with `Float.toString`.
  - [x] Task 12.2. `OFFWriterTest`: each keyword, several chunks, lines, point clouds, lost features, strict mode, write then read.
- [x] **Task 13. `SPLATLoader` and `SPLATWriter`** _(java)_ — implemented, tests added (SPLATLoader, SPLATWriter, SPLATLoaderTest, SPLATWriterTest); validated: full suite 8078 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors
  - [x] Task 13.1. `SPLATLoader extends GeometryLoader`: chunks of points read in blocks. A length that is not a multiple of 32 is a
    `LoaderException`. `isValidFile()` checks the length and that the first records are finite with positive scales.
  - [x] Task 13.2. `SPLATWriter extends AbstractSplatWriter`: splats in the order of the source (the sort by size of other tools only helps
    progressive viewers; say so in the Javadoc). The normalised quaternion is clamped to a byte.
  - [x] Task 13.3. Tests of both: known bytes, write then read equal byte for byte, points without attributes, `f_rest_*` lost, both readers.
- [x] **Task 14. `SPZLoader`** _(java)_ — implemented SPZLoader.java and SPZLoaderTest.java (37 tests); validated: full suite 8078 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors
  - [x] Task 14.1. Decompresses to a temporary file with `GzipFiles`, checks the header, and builds chunks reading each array at its
    position. `isAntialiased()` and `getHarmonicsDegree()`. The count is checked against the size of the decompressed file.
    A file that starts with `NGSP` without gzip: `LoaderException("SPZ version 4 is not supported: it uses ZSTD")`.
  - [x] Task 14.2. `SPZLoaderTest`: versions 1, 2 and 3 and each degree with files generated by the test, extensions skipped, version 4,
    unknown version, bad count, truncated file, the committed sample.
- [x] **Task 15. `SPZWriter`** _(java)_ — SPZWriter.java and SPZWriterTest.java (45 tests); validated: full suite 8078 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors
  - [x] Task 15.1. `SPZWriter extends AbstractSplatWriter`, with the public enum `SPZVersion` (`V2`, `V3`, default `V3`) and
    `setAntialiased`. Arrays go to `PlanarOutput` and then to a `GZIPOutputStream`. An incomplete set of `f_rest_*` uses the highest
    whole degree and reports `EXTRA_ATTRIBUTES`; version 2 holds degrees up to 3. More than 2^31 - 1 splats is a `LoaderException`.
  - [x] Task 15.2. `SPZWriterTest`: header and arrays of known splats, each degree and version, fractional bits for large bounds, write then
    read within the precision of each encoding, points without attributes, strict mode.

### Group 4 — Parallelizable: yes — parsers and the VTK writer, in different files

- [x] **Task 16. `VTKLegacyReader`** _(java)_ — implemented (`VTKLegacyReader`, `VTKDataType`), tests added; validated: 8578 tests green, class line coverage 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors.
  - [x] Task 16.1. Reads a legacy file into a `MeshStager` with the mapping. A binary section is read by its declared size; every size is
    checked against the length of the file. `VTKDataType` holds the types of both encodings.
  - [x] Task 16.2. `VTKLegacyReaderTest`: ASCII and binary for every section and type, both layouts of cells, fields, metadata, cell data
    and strings skipped, colours, names with spaces, other data sets, truncated files.
- [x] **Task 17. `VTKXmlReader`** _(java)_ — VTKXmlReader, VTKXmlDecoder, VTKXmlCells and VTKXmlReaderTest (126 tests); validated: 8578 tests green, class line coverage 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors
  - [x] Task 17.1. Finds `<AppendedData`, gives StAX (`XmlReaders`) the bytes before it, and reads each `DataArray` with its format through one
    streaming decoder (raw, base64, zlib blocks with `Inflater`), without keeping a block larger than its declared size, which has a
    limit. `UInt32` and `UInt64` headers, both byte orders.
  - [x] Task 17.2. `VTKXmlReaderTest`: every combination of format, encoding, compression, header type and byte order; several pieces; empty
    arrays; binary data that contains `<`; other compressors and types; corrupted data; wrong sizes.
- [x] **Task 18. `VTKWriter`** _(java)_ — VTKWriter, VTKStorageMode and tests added; validated: 8578 tests green, class line coverage 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors.
  - [x] Task 18.1. Public class over `AbstractStagedMeshWriter`, with the public enum `VTKStorageMode`: `LEGACY_ASCII`, `LEGACY_BINARY`,
    `XML_ASCII`, `XML_BASE64`, `XML_RAW`; the default is as in "Choices made". Arrays go through `PlanarOutput`. Legacy files are
    version 3.0, or 5.1 with 64-bit cells when a section needs more than 2^31 - 1 values. XML: version 1.0, `UInt64` header, little
    endian, `Int64` cells. Colours are named `RGB` or `RGBA`, and texture coordinates `TextureCoordinates`.
  - [x] Task 18.2. `VTKWriterTest`: the text of a small file in each mode, offsets of raw data, points, lines and triangles together,
    attributes of several components, names to be escaped, lost features. The round trip is in Task 22.
- [x] **Task 19. `COLLADASceneReader`** _(java)_ — implemented, tests added; validated: 8578 tests green, class line coverage 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors (COLLADAModel, COLLADASceneReader, COLLADAMaterialBuilder and tests).
  - [x] Task 19.1. `COLLADAModel` (structure of the document, without its arrays), `COLLADASceneReader` (StAX and `NumberTokenizer`, any order of
    the libraries) and `COLLADAMaterialBuilder` (effects, textures). Matrices are composed with `GLTFScene.multiply`. The depth of nodes
    and the number of instances have limits, so a small file cannot expand without end (`LoaderException`).
  - [x] Task 19.2. `COLLADASceneReaderTest` and `COLLADAMaterialBuilderTest`: every primitive, stride and offset, shared inputs, every
    transform, instances, controllers, material binding, both `opaque` modes, URIs, UTF-16, missing references, cycles.
- [x] **Task 20. DXF groups and entities** _(java)_ — implemented (DXFGroupReader, DXFColors, DXFEntityReader, DXFGroupCodes, DXFVertexCache and tests); validated: 8578 tests green, class line coverage 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors
  - [x] Task 20.1. `DXFGroupReader`: next group code and value (text or binary, detected by the sentinel; codes of 1 or 2 bytes detected from
    the first group), over `AbstractFileReaderAndWriter`. `DXFColors`: the ACI palette, checked against `ezdxf` in Task 27.
  - [x] Task 20.2. `DXFEntityReader`: entities, layers, blocks and inserts into a `MeshStager` and a list of instances. Equal vertices of
    consecutive faces are joined through a table of fixed size, because `3DFACE` repeats every vertex. The key of the
    material is the layer and colour. Limits of depth and instances as in Task 19.
  - [x] Task 20.3. `DXFGroupReaderTest`, `DXFColorsTest` and `DXFEntityReaderTest`: the same content in text and both binaries, each entity,
    invisible edges, quads, layers defined or not, colours by layer and by block, true colour, nested inserts, arrays, mirrored scale,
    extrusion, unknown entities, comments (999), truncated files, wrong indices.
- [x] **Task 21. X3D parsers** _(java)_ — implemented, tests added; validated: 8578 tests green, class line coverage 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors.
  - [x] Task 21.1. `X3DHandler` (events: begin and end of a node with `DEF`, `USE`; a field with its numbers, strings or booleans, streamed),
    `X3DClassicParser` (VRML 2.0 and X3D text: comments, commas, strings, `PROTO` and `EXTERNPROTO` skipped, `ROUTE`) and
    `X3DXmlParser` (own tokenizer, because StAX keeps each attribute whole in the heap; reason in the Javadoc). `X3DXmlParser` accepts the
    predefined entities and character references, skips the DOCTYPE without opening anything, and rejects other entities.
  - [x] Task 21.2. `X3DSceneReader implements X3DHandler`: the nodes of the mapping into a `MeshStager`, with a record for each node and
    `DEF` / `USE` resolved to it. Limits of depth and instances as in Task 19.
  - [x] Task 21.3. `X3DClassicParserTest`, `X3DXmlParserTest` (values cut at every buffer limit) and `X3DSceneReaderTest`: the same scene
    in the three encodings gives the same result; indices before and after coordinates; every field of the mapping; skipped nodes.

### Group 5 — Parallelizable: yes — one public loader for each parser of Group 4

- [x] **Task 22. `VTKLoader`** _(java)_ — public, over `AbstractStagedLoader` — implemented (VTKLoader, VTKLoaderTest); validated: 8712 tests green, class line coverage 100%, branch 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors.
  - [x] Task 22.1. Chooses the reader by the content. `static boolean isLegacyHead(byte[], int)`.
  - [x] Task 22.2. `VTKLoaderTest`: loader behaviour (constructors, listeners, locks, reload, errors), the round trip with every
    `VTKStorageMode` of `VTKWriter`, and the committed samples with their counts.
- [x] **Task 23. `COLLADALoader`** _(java)_ — public, over `AbstractStagedLoader` — implemented, tests added (COLLADALoader, COLLADAUpAxis, COLLADALoaderTest, COLLADAUpAxisTest); validated: 8712 tests green, class line coverage 100%, branch 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors.
  - [x] Task 23.1. `getMetersPerUnit()`, `getUpAxis()` (public enum `COLLADAUpAxis`: `X`, `Y`, `Z`), `getTextureMaterials()`.
  - [x] Task 23.2. `COLLADALoaderTest`: loader behaviour, textures by name, the committed samples, a texture that reaches a glTF file.
- [x] **Task 24. `DXFLoader`** _(java)_ — public, over `AbstractStagedLoader` — implemented (DXFLoader, DXFLoaderTest); validated: 8712 tests green, class line coverage 100%, branch 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors.
  - [x] Task 24.1. `static boolean isDxfHead(byte[], int)`: the sentinel, or `0` / `SECTION` after optional comments.
  - [x] Task 24.2. `DXFLoaderTest`: loader behaviour, names and materials of the chunks, text and binary, the committed samples.
- [x] **Task 25. `X3DLoader`** _(java)_ — public, over `AbstractStagedLoader` — implemented (X3DLoader.java, X3DLoaderTest.java); validated: 8712 tests green, class line coverage 100%, branch 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors.
  - [x] Task 25.1. The three encodings, gzipped or not (`GzipFiles`), and the clear errors for VRML 1.0 and `.x3db`. — implemented (X3DLoader.java, X3DLoaderTest.java); validated: 8712 tests green, class line coverage 100%, branch 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors.
  - [x] Task 25.2. `X3DLoaderTest`: loader behaviour, gzipped files, textures by name, the committed samples, and a file with the
    structure that COLMAP exports (a `PointSet` with colours, and `IndexedFaceSet` and `IndexedLineSet` for each image). — implemented (X3DLoader.java, X3DLoaderTest.java); validated: 8712 tests green, class line coverage 100%, branch 94 to 100%, Checkstyle main+test, PMD, CPD, SpotBugs at 0, Javadoc without errors.

### Group 6 — Parallelizable: no — its steps share classes and the matrix needs the detection

- [x] **Task 26. Detection, 3DGS PLY and conversion matrix** _(java)_ — implemented; validated: 8859 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors; GeometryFormatDetector 96.5% line / 95.9% branch, GaussianSplats 100% / 98.1%. Matrix in the new `ScientificFormatConversionTest` (not in `FormatConversionTest`, see deviation); `GaussianSplats.floatToFixed` and `valueToHarmonic` now round half away from zero as `std::round` of the reference.
  - [x] Task 26.1. `GeometryFormatDetector`: `.splat` by extension and length right after PLY; then SPZ (gzip with `NGSP`, or `NGSP`), OFF,
    VTK (legacy, `VTKFile`), COLLADA, X3D (text, XML, gzip) and DXF, all before `BINARY2`; and the extensions `.off`, `.vtk`, `.vtp`,
    `.dae`, `.dxf`, `.wrl`, `.wrz`, `.x3d`, `.x3dv`, `.x3db` (for its clear error), `.splat` and `.spz`. Replace the
    placeholder of Task 2 in `GeometryLoader.create`.
  - [x] Task 26.2. `GeometryFormatDetectorTest` and `GeometryLoaderTest`: each format by content with another name, each extension, and the
    neighbours that must not change (XYZ, OBJ, ASCII STL, binary v2, JSON, a `.splat` that starts with byte 2).
  - [x] Task 26.3. `GaussianSplatConversionTest`: a 3DGS PLY of degree 3 (62 properties) read and written by `PLYLoader` and `PLYWriter`
    keeps every value and name; PLY → SPZ → PLY and PLY → `.splat` → PLY within the precision of each encoding; the order of the
    properties is the usual one (`f_dc`, `f_rest`, `opacity`, `scale`, `rot`). Fix `PLYLoader` or `PLYWriter` if one fails.
  - [x] Task 26.4. `FormatConversionTest`: sources OFF, VTK, COLLADA, DXF, X3D, `.splat`, SPZ and 3DGS PLY, and targets OFF, VTK (legacy and
    XML), `.splat` and SPZ. Each cell is derived from the sets of the mapping and never adjusted without knowing why. Textures of
    COLLADA and X3D reach the writers that hold them.

### Group 7 — Parallelizable: no — the fixes of each task can touch the same classes

- [x] **Task 27. Check with real files and reference readers** _(java)_ — scratchpad only (x27 folder, EVIDENCE.txt); fixes: X3DSceneReader stores a non-black emissive colour only (tests in X3DSceneReaderTest, ScientificFormatConversionTest), VTKLegacyReader skips binary strings by their length prefix (VTKLegacyReaderTest, new sample vtk-strings-binary.vtk, scientific-samples.md); extra robustness tests (unknown elements, cut files) in COLLADA, VTK, X3D, DXF and OFF tests; validated: 8892 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc 0 errors
  - [x] Task 27.1. Load every sample of Task 1.1 with `GeometryLoader.create`: triangles, vertices and bounding box equal to those of the
    reference readers, or the difference explained. Never change an expected value to make it pass.
  - [x] Task 27.2. Write each sample to OFF, each `VTKStorageMode`, `.splat` and both SPZ versions, and read them with the reference readers
    (`trimesh`, `vtk`, `meshio`, `spz`). Check the order of the values in `CNOFF`, the base64 layout of `.vtp`, the axes and harmonics
    of SPZ against the reference library, and the ACI palette against `ezdxf`.
  - [x] Task 27.3. Record the commands and their output as evidence.
- [x] **Task 28. Performance, API and quality** _(java)_ — benchmarks in the scratchpad (x28 folder, results.txt and results-scale.txt); javap: only additions; pom.xml unchanged; total coverage 98.65% line / 94.22% branch (baseline 98.65 / 94.21); Checkstyle main+test, PMD, CPD, SpotBugs 0; Javadoc of main and tests 0 errors
  - [x] Task 28.1. With `-Xmx200m`: OFF, legacy VTK, raw VTP, DXF, X3D (XML and text), COLLADA, `.splat` and SPZ generated files (over 2 GB for
    OFF, VTK, DXF and `.splat`), with faces in random order, half the size and both readers, reading and writing. Memory must be
    flat and time linear. Compare with `PLYLoader` and `PLYWriter`, and 3MF against `develop` (Task 4.1 changed its blocks).
    Result: heap flat in every run at -Xmx200m; time linear for sequential faces, `.splat`, DXF, SPZ, VTP, X3D, COLLADA and PLY; for faces in random order OFF and VTK grow slightly faster than linear (per-face cost +12 to 15% per doubling, 80% of the time in seek/read system calls of `ChunkStaging`, whose reader is not mapped): follow-up proposed, not applied.
  - [x] Task 28.2. `javap -protected` against `develop`: only additions. `git diff develop -- pom.xml` is empty.
  - [x] Task 28.3. Full build and the analysis of `CLAUDE.md` (Checkstyle of main and tests, PMD, CPD, SpotBugs) at 0, coverage of new
    code at least 80% and the total not below the baseline, and the Javadoc of main and tests without errors.
- [x] **Task 29. Evidence in online viewers** — nothing here is Java code
  - [x] Task 29.1. Convert public samples and generated files with the library, at least one for each new format: OFF, `.vtk` / `.vtp`,
    `.splat`, SPZ and 3DGS PLY as targets, and COLLADA, DXF and VRML / X3D as sources converted to GLB. Only public or
    generated files are opened in third-party sites.
  - [x] Task 29.2. Open them in online viewers with the browser (for example 3dviewer.net for OFF and GLB, the vtk.js viewer of Kitware
    for `.vtp`, SuperSplat or the web tool of nianticlabs/spz for splats) and take a screenshot of each, with the viewer and the name of
    the file visible. Next to the converted file, capture the original where the viewer can open it, to compare them.
  - [x] Task 29.3. Leave the images in the evidence folder with a text for each (file, conversion, viewer, triangles or splats), ready for
    `/iru-evidence` to post them on the pull request. If a viewer fails, say which and why, and use another one.
  Result: 18 screenshots (3dviewer.net, Kitware Glance, antimatter15 splat viewer). Not shown in a viewer: SPZ and 3DGS PLY targets (SuperSplat refused scripted file loading; no SPZ-capable viewer reachable); SPZ/PLY are covered by round-trip tests. Open points: COLLADA unit not applied to GLB geometry; vertex colours of vcolors-from-dae.glb look different from the original.

### Group 8 — Parallelizable: yes (one task)

- [x] **Task 30. Documentation**
  - [x] Task 30.1. Run `/iru-update-docs`: new pages `format-off.adoc`, `format-vtk.adoc`, `format-collada.adoc`, `format-dxf.adoc`,
    `format-x3d.adoc` and `format-splats.adoc` (what is read and written, the mapping, what is skipped, limits, an example);
    `nav.adoc`, `index.adoc` (lists, detection order, extensions, diagram), `conversion.adoc` (rows and columns copied from
    `EXPECTED_LOST`), `reference.adoc` and `whats-new.adoc`.
  - [x] Task 30.2. Update `README.md`, `CHANGELOG.md` (Unreleased, Added) and `CLAUDE.md` (first paragraph, tests and coverage, and the table of
    irurueta classes, with what is newly used).
  - [x] Task 30.3. `cd docs && npm run build`, and the Mermaid check of `CLAUDE.md`, restoring `node_modules/.package-lock.json`.
  - [x] Task 30.4. In the final report, list what was missing in the irurueta libraries (for example a triangulation of polygons over
    primitive arrays), so that issues can be filed there.
  Result: pages format-off, format-vtk, format-collada, format-dxf, format-x3d, format-splats added; nav, index, conversion (new section from `EXPECTED_LOST`), reference, whats-new, README, CHANGELOG and CLAUDE.md updated. `npm run build` clean; Mermaid: 2 diagrams passed; `.package-lock.json` restored.
