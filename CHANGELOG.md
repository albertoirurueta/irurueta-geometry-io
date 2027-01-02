# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- `USDZReader` reads binary (USDC, crate) layers, versions 0.7.0 to 0.12.0, plain (`.usdc`, `.usd`) or as the root layer
  of a USDZ package, static and animated, with the same chunks and scene as the equivalent USDA layer, bounded memory and
  files over 2 GB. A `float` or `half` written by hand in text with more digits than its type holds, and the sign of zero,
  can differ from text. Splines, array edits and animation blocks fail only where time samples are read. Binary layers have
  extra limits: `max(16M, bytes of the layer)` numbers kept in the heap, 4096 fields for each prim or property,
  1048576 characters for each path, and a structure that needs over half of the maximum heap is rejected. An array that
  several prims or time samples share is staged to disk once. Not verified: an array of several LZ4 chunks written by
  OpenUSD. The public API and `pom.xml` do not change. See `format-usdz.adoc`.
- Vertex animations: `USDZReader` reads, with animated reading, the time samples of `points` and `normals` as
  `VertexAnimation` (new types `VertexAnimation`, `VertexAnimationBinding`, `VertexFrames` and `ChunkVertexAnimator`),
  held in the heap up to a limit and otherwise played from a temporary file through a cache of bounded size. `Scene` is
  now `AutoCloseable`, writers report `VERTEX_ANIMATIONS`, and the public API only grows. No new dependency. Playing
  from disk with faces in random order reads the pages of which a chunk uses little from a memory map, outside the
  heap, so the time of a frame does not grow with the square of the mesh (except on Windows, where the file is not
  mapped).
- USD animation and UsdSkel: `USDZReader` is an `AnimatableReader` (plain layers and USDZ). With animated
  reading enabled it gives the node hierarchy, the time samples of transforms, cameras, visibility and material colours,
  and the skeletons and blend shapes of UsdSkel as skins and morph targets, with the limits of influences, joints and
  vertices. Time samples of topology and primvars, `dualQuaternion` skinning and a few other constructs are rejected, and in-between
  blend shapes are skipped. No new dependency.
- `USDZReader` reads static USDA files of other tools, not only the subset of `USDZWriter`: faces of any size
  (triangulated), every primvar interpolation, indexed primvars, `leftHanded` meshes, the translate, scale, rotate, orient
  and transform operations of `xformOpOrder` (with `!invert!` and `!resetXformStack!`) and material `GeomSubset` children.
  Memory stays bounded and files of `USDZWriter` give the same chunks as before. Subdivision surfaces are read as their
  control mesh, material bindings are not inherited from ancestors and `holeIndices` are ignored. Composition
  arcs are still rejected. No public API change and no new dependency.
- COLLADA animation: `COLLADAReader` is an `AnimatableReader`. With animated reading enabled it gives the node hierarchy
  with each local transform as its list of operations, node animations and animation clips, cameras and animated material
  colours and opacity; an unsupported interpolation or an animation that cannot be represented then fails to read. Skin and
  morph controllers are not read yet. Without opting in, chunks are the same as before, except for `lookat`. No new
  dependency.
- Animated operations and partial values: new type `AnimationTarget`, `AnimationChannel.getTarget()`, `withTarget()` and
  factory overloads that take a target, `AnimationChannel.Property.OPERATION`, `OPACITY` and `HORIZONTAL_FIELD_OF_VIEW`,
  `TransformOperation.Type.SKEW` and `LOOK_AT` with `skew()` and `lookAt()`, `SceneCamera.perspectiveHorizontal()`,
  `isHorizontal()` and `getHorizontalFieldOfView()`, and `Animation` with an explicit duration.
- Morph targets: new types `MorphTarget` and `ChunkMorpher` (CPU morphing of positions and normals),
  `DataChunk.getMorphTargets()`, `setMorphTargets()` and `areMorphTargetsAvailable()`,
  `Scene.Builder.setNodeMorphWeights()`, `SceneNode.getMorphTargetCount()` and `getMorphWeights()`,
  `ScenePose.getMorphTargetCount()`, `setMorphWeights()` and `getMorphWeights()`,
  `AnimationChannel.Property.MORPH_WEIGHTS` and `AnimationChannel.getComponentCount()`. With animated reading enabled,
  `GLTFReader` reads glTF morph targets, weights, target names and `weights` channels, so a file with wrong morph data
  then fails to read. `ChunkSkinner` morphs before skinning, `ChunkSimplifier` keeps the targets, and `applyTransform()`
  and `withTransformApplied()` remove them. No writer writes morph targets. No new dependency.
- Joint palettes: `AnimatableReader.setMaxJointsInChunk()`, `getMaxJointsInChunk()` and `UNLIMITED_JOINTS`,
  `DataChunk.getJointPalette()`, `setJointPalette()`, `isJointPaletteAvailable()` and `getJointCount()`, and
  `ScenePose.getChunkJointMatrices()`. With a limit, each skinned chunk has a palette of the joints that it uses, and
  primitives that need more are divided into several chunks, also respecting `maxVerticesInChunk`. `ChunkSkinner` and
  `ChunkSimplifier` handle palettes, and `applyTransform()` and `withTransformApplied()` remove them. Without a limit
  (the default) chunks do not change. No new dependency.
- Skinning: new types `SceneSkin` and `ChunkSkinner` (CPU linear blend skinning of positions and normals),
  `Scene.getSkins()` and `Scene.Builder.addSkin()`, `ScenePose.getJointMatrices()`, the skin, joint indices, joint weights
  and influences per vertex of `DataChunk` (4 by default), and `AnimatableReader.getInfluencesPerVertex()` and
  `setInfluencesPerVertex()`. With animated reading enabled, `GLTFReader` reads glTF skins, `JOINTS_n` and `WEIGHTS_n`, so a
  file with a wrong skin then fails to read. `ChunkSimplifier` keeps joints and weights, and `applyTransform()` and
  `withTransformApplied()` remove them. No writer writes skins. No new dependency.
- Cameras, material colours and node visibility: new type `SceneCamera`, cameras and materials in `Scene` and
  `Scene.Builder`, `SceneNode.getCamera()`, `getCameraIndex()` and `isVisible()`, view and projection matrices, material
  colours and visibility in `ScenePose`, and the new values of `AnimationChannel.Property` and `TargetType`, evaluated by
  `AnimationSampler` without allocating memory. With animated reading enabled, `GLTFReader` reads the cameras,
  `KHR_node_visibility` and `KHR_animation_pointer` of glTF (unsupported pointers are skipped), so a file with a wrong
  camera then fails to read. `GLTFWriter` writes none of this. No new dependency.
- Animations: new types `Animation`, `AnimationChannel` (`STEP`, `LINEAR`, `CUBICSPLINE`, `BEZIER` and `HERMITE`
  interpolations of the translation, rotation and scale of nodes), `AnimationSampler`, which evaluates an animation at a
  time in seconds into a `ScenePose` without allocating memory, and `PlaybackMode` (`ONCE`, `LOOP`, `PING_PONG`).
  `Scene.getAnimations()`, `Scene.Builder.addAnimation()` and `ScenePose.blend()`. With animated reading enabled,
  `GLTFReader` reads the node animations of glTF (`weights` channels are read only for nodes with morph targets, see above), so a file with a wrong
  animation then fails to read. `GLTFWriter` does not write animations. No new dependency.
- `AnimatableReader`, implemented by `GLTFReader`: with `setAnimationEnabled(true)` the node hierarchy of a glTF file is
  kept instead of flattened. New types `Scene`, `Scene.Builder`, `SceneNode`, `NodeTransform`, `TransformOperation` and
  `ScenePose` (global and normal matrices of every node, without allocating memory), and `DataChunk.getNode()`,
  `setNode()` and `isNodeAvailable()`. Chunks then stay in the coordinates of their mesh, with the global matrix of their
  node in the rest pose as transform. Disabled by default. `GLTFReader` composes node
  matrices with `Transform4x4`, so for some rotations flattened values can differ in the last bits. New page
  `animations.adoc`. No new dependency.
- `ChunkSimplifier`: reduces the number of triangles of a list of `DataChunk` (target ratio, target number of triangles,
  maximum error or maximum relative error, and a crease angle of 30 degrees by default) using the quadric edge collapse of
  `irurueta-geometry`, with no gaps between chunks, keeping materials, names, transformations and attributes.
- `GeometryWriter.setSimplifier` and `getSimplifier`: simplify the triangles while converting (null by default, so output
  does not change). The whole mesh is held in the heap when set. `COLMAPWriter` ignores it. New page `simplification.adoc`.
- `OFFReader`, `OFFWriter`, `VTKReader`, `VTKWriter`, `VTKStorageMode`, `COLLADAReader`, `COLLADAUpAxis`, `DXFReader`, `X3DReader`,
  `SPLATReader`, `SPLATWriter`, `SPZReader`, `SPZWriter` and `GeometryFormat.OFF`, `VTK`, `COLLADA`, `DXF`, `X3D`, `SPLAT` and `SPZ`
  (appended after `THREE_DS`): read OFF, VTK (legacy ASCII and binary, XML `.vtp` with ASCII, base64, raw and zlib data),
  COLLADA 1.4 and 1.5 (scene graph flattened, `getMetersPerUnit()` and `getUpAxis()`), DXF (text and binary: `3DFACE`, polyface
  `POLYLINE`, `MESH`, `INSERT`), VRML 2.0 and X3D (`.wrl`, `.x3dv`, `.x3d` and gzipped) and Gaussian splats (`.splat` and SPZ versions
  1 to 3, with the values of the 3DGS PLY convention), and write OFF, VTK, `.splat` and SPZ (versions 2 and 3). Polygons are
  triangulated and `GeometryReader.create(File)` recognises the formats by content and extension (a `.splat` file by its extension
  and a length multiple of 32). Data is staged in temporary files, so the heap does not grow with the size of the file. No new dependency.
- `ThreeDSReader` and `GeometryFormat.THREE_DS`: read the meshes and materials of 3DS files (Autodesk 3D Studio): triangles,
  texture coordinates, material groups, smoothing groups (the normals are computed from them), colours, shininess,
  transparency, the two-sided flag and the diffuse texture by file name. The keyframer, cameras, lights and other maps are
  skipped and there is no 3DS writer. 3DS is a source of every writer and `GeometryReader.create(File)`
  recognises it by content and by the `.3ds` extension. Each object is processed in memory
  (at most 65535 vertices), so the heap does not grow with the size of the file. No new dependency.
- `XYZReader`, `XYZWriter`, `XYZColumn`, `PCDReader`, `PCDWriter`, `PCDStorageMode`, `LASReader`, `LASWriter`, `LASAttribute`,
  `LASColorDepth`, `LASVersion`, `E57Reader`, `E57Writer` and `GeometryFormat.XYZ`, `PCD`, `E57` and `LAS`: read and write point
  clouds. XYZ is a text table (XYZ, PTS, ASC and TXT) with `x y z` plus optional normals, colours and intensity, with columns and
  separators that can be set or are detected. PCD is read in ASCII, binary and `binary_compressed` (LZF) and written in ASCII
  and binary. LAS is read in versions 1.0 to 1.4 (record formats 0 to 10) and written as 1.2 (formats 0 to 3) or 1.4 (6 to 8);
  LAZ is rejected with a clear error. E57 is read with Cartesian and spherical coordinates, colour, intensity, normals and the
  pose of each scan (the CRC of every page is verified) and written as one scan. Every reader and writer works in chunks with
  bounded memory and no quadratic time. `GeometryReader.create(File)` recognises them by content
  (PCD, E57 and LAS after PLY, text tables after OBJ) and by extension. No new dependency.
- `PointCloudReader` and `PointCloudWriter`: the readers subtract an origin from the `double` coordinates before converting them to
  `float` (automatic by default; `getOrigin()`, `setOrigin`, `clearOrigin` and `setOriginSubtracted`), so georeferenced clouds
  keep their precision, and the writers add it back.
- `GeometryFeature.TRIANGLES`: the writers of the point cloud formats write the vertices of a mesh and report `TRIANGLES` (and
  `LINES`) as lost. The other writers do not report it and their output does not change.
- The four formats are sources and targets of the conversion matrix of `conversion.adoc`. New pages `format-xyz.adoc`,
  `format-pcd.adoc`, `format-las.adoc` and `format-e57.adoc`.

- `USDZWriter`, `USDZWriterListener`, `USDZReader`, `USDZReaderListener`, `USDLayerEncoding`, `USDUpAxis` and
  `GeometryFormat.USDZ`: write USD as a USDZ package or a plain layer, in the text (USDA) or the binary crate (USDC)
  encoding, and read back the USDA subset that the writer produces. `USDZWriter` writes to a `File` or an `OutputStream` with
  bounded memory: a `Mesh` for each chunk of triangles, a `Points` prim for each chunk of points, a linear `BasisCurves`
  prim for each chunk of lines, and `UsdPreviewSurface` materials with PNG and JPEG textures. The encoding and the package
  are selected with `setLayerEncoding` and `setPackaged` (a `.usdz` is a package with a USDC layer by default), the
  `metersPerUnit` and the up axis are only declared (`setMetersPerUnit`, `setUpAxis`; coordinates are never scaled or
  rotated), and `setWidth` sets the width of points and lines. `faceVertexIndices` is written compressed in USDC layers (up
  to 4M elements). A package over 4 GiB or 65535 files fails with a clear error (USD has no ZIP64); a plain layer has no
  limit. `USDZReader` rejects references and variants with a clear error.
  `GeometryReader.create(File)` recognises USD by content and by the `.usdz`, `.usda`, `.usdc` and
  `.usd` extensions. The files pass `usdchecker --arkit --strict` and import in `usd-core` and Blender; AR Quick Look was not
  checked (manual check pending). No new dependency.
- USDA is a valid source for every writer, and the conversion matrix of `conversion.adoc` has the USD row and the USDC
  and USDA columns. New page `format-usdz.adoc`.

- `ThreeMFWriter`, `ThreeMFReader`, `ThreeMFReaderListener`, `ThreeMFUnit` and `GeometryFormat.THREE_MF`: write and read 3MF
  (core specification plus the Materials and Properties extension: colours, base materials and textures). `ThreeMFWriter`
  writes to a `File` or an `OutputStream` with bounded memory, one object for each chunk joined as the components of a single
  assembly, the unit declared with `setUnit` (millimetres by default; coordinates are never scaled), transforms kept in the
  components when they are affine, finite and have a positive determinant, equal positions joined inside each chunk, and
  the fastest ZIP level by default (`Deflater.BEST_SPEED`; ZIP64 for models over 4 GB). `ThreeMFReader` reads the model and
  the parts it refers to (production extension), flattens components with their transforms, accepts multiproperties,
  rejects beam lattices and other unsupported required extensions with a clear error, and stages the data in temporary
  files. `GeometryReader.create(File)` recognises 3MF by content and by the `.3mf` extension. No
  new dependency.
- 3MF is a valid source for every writer, and the conversion matrix of `conversion.adoc` has the 3MF row and column. New page
  `format-3mf.adoc`.

- `GLTFWriter`, `GLTFWriterListener`, `GLTFStorageMode`, `GLTFReader`, `GLTFReaderListener` and `GeometryFormat.GLTF`:
  write and read glTF 2.0. `GLTFWriter` writes a `.glb` (default), a `.gltf` with `.bin` files (`SEPARATE`, a new one
  before 1 GiB) or a `.gltf` with the buffer as a base64 data URI (`EMBEDDED`), to a `File` or an `OutputStream`, with
  bounded memory; a `.glb` over 4 GiB fails with a clear error. `GLTFReader` reads both containers, flattens the node
  hierarchy (transforms applied), accessors of every component type, interleaved and sparse data, strips, fans and loops,
  and buffers in the BIN chunk, external files or data URIs. `GeometryReader.create(File)`
  recognises glTF by content and by the `.gltf` and `.glb` extensions. No new dependency.
- Materials in glTF: PBR fields, texture sampling with `KHR_texture_transform` (rotation ignored) and
  `KHR_materials_emissive_strength`; `KHR_materials_unlit` and `KHR_materials_pbrSpecularGlossiness` are read, and the
  other `KHR_materials_*` are ignored. Draco and meshopt compressed files are rejected with a clear `GeometryDataException`.
  V of the texture coordinates is flipped (the library keeps it at the bottom) and 8-bit colours are converted between sRGB
  and linear. Chunks without a material get a white one that is not metallic, node matrices keep the precision of
  `double`, and a coordinate that is not finite is an error (other attributes are reported as lost).
- glTF is a valid source for every writer, and the conversion matrix of `conversion.adoc` has the glTF row and column.
  New page `format-gltf.adoc`.

- `JsonReader`, `JsonReaderListener` and `GeometryFormat.JSON`: read JSON versions 2 and 1, with a strict streaming
  parser (no new dependency, malformed UTF-8 is an error), bounded memory, optional division of chunks over
  `maxVerticesInChunk`, and remote textures reported to the listener but never downloaded. `GeometryReader.create(File)`
  recognises JSON files by content and by the `.json` extension.
- JSON version 2 in `JsonWriter` (`VERSION_1`, `VERSION_2`, `DEFAULT_VERSION`, `getVersion`, `setVersion`): same data
  model as binary v3, materials stored once, counts, global bounding box, `footerOffset`, non-finite values written as
  `null`, and `setBase64ArraysEnabled` for numeric arrays as base64 of little-endian values. No temporary file is used.
- JSON is a valid source for every writer, and the conversion matrix of `conversion.adoc` has JSON v2 and JSON v1 rows
  and columns. Binary v3 to JSON v2 and back to binary v3 gives the same bytes.
- JSON Schema (draft 2020-12) of version 2, published with the documentation (`mesh-v2.schema.json`).

- `OBJWriter`, `PLYWriter` and `STLWriter` write a mesh to a `File` or an `OutputStream`. `OBJWriter` writes the `.mtl`
  and copies the textures (or asks an `OBJWriterListener` for their streams) and can write vertex colours (off by
  default). `PLYWriter` writes ASCII, little-endian (default) or big-endian PLY, staged in a temporary file of about the
  size of the mesh. `STLWriter` writes binary (default) or ASCII STL, with optional VisCAM facet colours. Images that
  already exist in the output folder are never overwritten.
- `PLYReader` gives no material to the faces with a negative `texnumber` also when the file has a single texture.
- All writers (also `BinaryWriter` and `JsonWriter`) report the data their format cannot hold:
  `GeometryWriter.getLostFeatures()`, `GeometryWriterListener.onFeatureLost` (a `default` method), the `GeometryFeature`
  enum, and `GeometryWriter.setStrict(true)`, which makes `write()` throw `LostDataException`. The bytes written by
  `BinaryWriter` and `JsonWriter` do not change.
- Documentation page `conversion.adoc` with what each format holds and the source to target conversion matrix, checked
  by `FormatConversionTest`.

- `OBJReader` and `PLYReader` can choose the `TriangulatorMethod` used to split polygon faces
  (`setTriangulatorMethod`, default `VAN_GOGH_TRIANGULATOR`), including `AUTOMATIC_TRIANGULATOR`, which picks a method
  per face.
- Triangulation can be turned off (`setTriangulationEnabled(false)`): polygon faces are then skipped, or the read fails
  when `continueIfTriangulationError` is `false`.
- `getSkippedFaces()` on `OBJReader` and `PLYReader` reports the polygon faces skipped by the last read.
- `PLYReader` has `continueIfTriangulationError`, with the same semantics as `OBJReader`.
- `GeometryReader.create(File)` and `GeometryReader.create(File, GeometryReaderListener)` choose the reader from the
  file content (PLY, STL, binary v2, OBJ) and, if it is not recognised, from the extension. They throw `GeometryDataException`
  when the format cannot be determined.
- `STLReader` option to merge vertices with the same position and facet colour (`setMergeVerticesEnabled`,
  `isMergeVerticesEnabled`, `DEFAULT_MERGE_VERTICES_ENABLED`, default `false`); the normals of merged vertices are
  averaged.
- `STLReader` reads binary facet colours (RGB vertex colours) and the Materialise `COLOR=` and `MATERIAL=` header
  tokens, which become the `Material` of the chunks. The alpha of `COLOR=` becomes a transparency of
  `round((255 - alpha) * 100 / 255)`.
- `PLYReader` reads point clouds (no `face` element, or `element face 0`); their chunks have no indices.
- `PLYReader` reads face `texcoord` lists, `u`/`v`, `s`/`t` and `texture_u`/`texture_v` vertex coordinates,
  `TextureFile` comments as materials, the face `texnumber` (a change starts a new chunk) and `diffuse_red`,
  `diffuse_green`, `diffuse_blue` and `alpha` colours.
- `OBJReader` reads vertex colours (`v x y z r g b`, floats from 0 to 1 converted to 0-255 RGB, or values from 0 to
  255), accepts tabs, indentation and trailing backslash continuations, and parses and drops MTL texture options.
- `BinaryWriter` and `JsonWriter` write the textures of PLY files, requested with
  `GeometryWriterListener.onValidateTexture`. A texture without a valid image is left out, along with its reference.
- Documentation: a "What is read" table in each OBJ, STL and PLY page.

- Binary v3 format, written by default by `BinaryWriter` and read by `BinaryReader` (`GeometryFormat.BINARY3`,
  recognised by `GeometryFormatDetector` and `GeometryReader.create`). It chooses 16 or 32-bit indices for each chunk,
  so chunks can have more than 65535 vertices; it is little-endian by default (big-endian is supported), aligns every
  array to 8 bytes, stores materials and textures once, has a header with the counts and the global bounding box, a
  table of contents with random access to each section, an optional CRC32 for each section, and skips unknown sections.
  The byte layout is specified in the binary format page of the documentation.
- `BinaryWriter` can still write v2 (`setVersion(BinaryWriter.VERSION_2)`), and has `VERSION_2`, `VERSION_3`,
  `getVersion`/`setVersion`, `getEndianType`/`setEndianType` (`DEFAULT_ENDIAN_TYPE`, little-endian),
  `isChecksumEnabled`/`setChecksumEnabled` (`DEFAULT_CHECKSUM_ENABLED`, `false`), `getFile()` and `isReady()`.
- `maxVerticesInChunk` (`getMaxVerticesInChunk`, `setMaxVerticesInChunk`, `DEFAULT_MAX_VERTICES_IN_CHUNK`,
  `MIN_MAX_VERTICES_IN_CHUNK`) moves to the `GeometryReader` base class, with the named limits
  `MAX_VERTICES_16_BIT_INDICES` (65535, the default), `MAX_VERTICES_24_BIT_INDICES` (16777215) and `UNLIMITED_VERTICES`
  (one chunk for each mesh or material, as long as Java arrays allow). The documentation tells which limit fits which
  renderer.
- `BinaryReader` supports `maxVerticesInChunk`. It returns the chunks as stored by default
  (`UNLIMITED_VERTICES`), and splits those over a lower limit (v2 and v3) with bounded memory.
- `BinaryReader.getGeometryFormat()` returns the version of its file.
- Extended data model. `DataChunk` has `getPrimitiveType`/`setPrimitiveType`/`isPrimitiveTypeAvailable`
  (`PrimitiveType`: `POINTS`, `LINES`, `TRIANGLES`; derived as points for vertices without indices and triangles
  otherwise when it is not set), `getName`/`setName`, `get/setSecondTextureCoordinatesData`, `get/setFloatColorData`,
  `addVertexAttribute`, `getVertexAttributes`, `getVertexAttribute`, `removeVertexAttribute`,
  `areVertexAttributesAvailable`, `get/setTransform` (a `ProjectiveTransformation3D` of `irurueta-geometry`, the
  identity when `null`, never applied by readers) and `applyTransform()`, with the matching `isXAvailable()` methods.
  New public types: `PrimitiveType`, `VertexAttribute` (a named array of `float` values), `AlphaMode`, `TextureWrapMode`
  and `MaterialConverter`.
- `Material` has PBR fields: base colour (RGBA), metallic and roughness factors, emissive colour, alpha mode and cutoff,
  double-sided and the base colour, metallic, roughness, emissive, normal and occlusion texture maps, plus
  `isPbrAvailable()`. `Texture` stores scale, offset, wrap modes, the UV set (0 or 1) and has `isSamplingDefault()`.
- `MaterialConverter.fillPbr` and `fillPhong` convert between the Phong and PBR models, filling only the fields that are
  not available (formulas in the documentation). No reader or writer calls them.
- `OBJReader` reads object and group names (`o`, `g`): a chunk gets a name when all its faces share it, and
  `setSplitByNameEnabled(true)` (`DEFAULT_SPLIT_BY_NAME_ENABLED`, `false`) starts a new chunk for each name.
- `OBJReader.setLinesAndPointsEnabled(true)` (`DEFAULT_LINES_AND_POINTS_ENABLED`, `false`) reads `l` and `p` statements
  as chunks of lines (independent segments) and points that follow those of faces. The file is read once more for each
  kind of statement.
- `OBJMaterialReader` reads `Pm`, `Pr`, `Ke`, `map_Pm`, `map_Pr`, `map_Ke` and `norm`, and stores the texture options
  `-s`, `-o` and `-clamp` in the `Texture`.
- `PLYReader` returns extra scalar vertex properties as vertex attributes (`setExtraAttributesEnabled`,
  `DEFAULT_EXTRA_ATTRIBUTES_ENABLED`, `true`), reads the `edge` element as chunks of lines (`setEdgesEnabled`,
  `DEFAULT_EDGES_ENABLED`, `false`) and applies the colours of faces to their vertices (`setFaceColorsEnabled`,
  `DEFAULT_FACE_COLORS_ENABLED`, `false`). Attribute values are `float`, so `double` values and integers above 2^24 lose
  precision.
- `STLReader` sets the name of the chunks to the name of the solid.
- Binary v3 and `JsonWriter` store the primitive type, name, second texture coordinates, float colours, extra
  attributes, transform, PBR fields and texture sampling. Files that do not use them keep exactly the same bytes. The v3
  specification adds primitive type 1, component type 5130, chunk semantics 6 to 10, 40-byte descriptors for chunks with
  extra attributes, material properties 7 to 13 and 21 to 26, and sampling properties `t + 32` and `t + 64`.
- `JsonWriter` escapes quotes, backslashes and control characters in names.

### Changed

- A static reading of a USDA layer with time samples reads the default values, or the earliest samples, instead of
  failing (samples of topology and primvars still fail), and meshes inside a `SkelRoot` are returned undeformed instead of being
  skipped.
- Faster reading with less garbage, with no change of results or public API. The OBJ, ASCII PLY, ASCII STL and XYZ
  readers parse the text in reused buffers without creating strings; binary PLY uses a map of primitives and reuses face
  arrays; OBJ keeps the latest parsed vertices, texture coordinates and normals (at most 65536 of each);
  `MappedFileAccess` reads lines and words in place. On the files measured, reading is 1.9 to 5.4 times faster and
  allocates 69% to 97% less.
- `FileAccess` (used when a size limit is set) reads through 16 pages of 8 KB, replacing the least recently used one,
  instead of making a system call for each byte or value. Data appended to the file by others is still
  found, but bytes already held in a page do not reflect changes made by others until the page is replaced.
- The helper classes are moved from `com.irurueta.geometry.io` to `com.irurueta.geometry.io.internal.*` (one package for
  each format and `internal.core` for the shared ones), which is not part of the public API and can change without notice.
  The public types, their imports and their behaviour do not change. The published Javadoc (the `-javadoc.jar` and the
  site) shows only the public API.
- `ThreeMFPackage.NoDtdReader` (package-private) is moved to `XmlReaders`, shared with the E57 reader.
- **`JsonWriter` writes JSON version 2 by default.** The document has other keys (`positions` instead of
  `vertexPositions`, `materialIndex` and a `materials` array instead of one material in each chunk, counts, `format`,
  `version`, `footerOffset`), so code that reads the old document directly must change. Call
  `setVersion(JsonWriter.VERSION_1)` to keep writing the previous format, with the same bytes except for the
  two changes below.
- With version 2, `JsonWriter.write()` throws `GeometryDataException` when the charset is not UTF-8. Remote texture URLs and
  ids are now escaped, and the colours and the transparency of materials limited to 0 to 255, in version 1 too.
- **Incompatible:** the types are renamed with two rules and there are no deprecated aliases: the file format is now
  always a prefix (`LoaderPLY` is now `PLYReader`, `MeshWriterJson` is now `JsonWriter`, `Chunk3DS` is now
  `ThreeDSChunk`), and the types shared by all formats start with `Geometry` (`Loader` is now `GeometryReader`,
  `MeshWriter` is now `GeometryWriter`, `MeshFormat` is now `GeometryFormat`). `getMeshFormat()` is now
  `getGeometryFormat()` and the constants of `GeometryFormat` lose the `MESH_FORMAT_` prefix (`PLY`, `OBJ`, `STL`,
  `BINARY2`, `BINARY3`, `JSON`). Behaviour and written files do not change. See the
  [migration table](docs/modules/ROOT/pages/whats-new.adoc#_migrating_from_1_7_1).
- **Incompatible:** "Loader" is renamed to "Reader" and `load()` to `read()`, with no deprecated aliases, to pair with
  "Writer" (a reader streams `DataChunk`s; it does not load the file into memory). The listener callbacks are now
  `onReadStart`, `onReadEnd`, `onReadProgressChange` and `onMaterialReaderRequested`; `LoaderException` is now
  `GeometryDataException`; `LoaderIterator` is now `DataChunkIterator`; `MaterialLoader` is now `MaterialReader`;
  `FileReaderAndWriter`, `MappedFileReaderAndWriter` and their base class are now `FileAccess`, `MappedFileAccess` and
  `AbstractFileAccess`; `Chunk3DS.load` is now `ThreeDSChunk.read`; and the protected members that subclasses use are
  renamed too. It is a pure rename: behaviour, written files, performance and memory use do not change. The
  [migration table](docs/modules/ROOT/pages/whats-new.adoc#_migrating_from_1_7_1) lists every name.
- Binary v2 drops the fields of the extended data model, and its writer throws `GeometryDataException` for a chunk whose
  primitive type it would misread (lines, triangles without indices, points with indices). Write v3 to keep them.
- `OBJMaterialReader` calls `onValidateTexture` also for the PBR maps, so a listener can get more calls than before for
  the same file. A PBR map rejected by the listener is dropped instead of failing the read.
- `PLYReader` reads extra vertex properties by default, which costs time and memory on files with many of them (a
  Gaussian splat with 59 extra properties and 1 million vertices: 565 ms and 81 MB, against 216 ms without them). Use
  `setExtraAttributesEnabled(false)` to skip them.
- `irurueta-algebra` 1.7.0 is declared in `pom.xml` (compile scope). It already came with `irurueta-geometry`, so no new
  jar is added.
- `OBJReader.setContinueIfTriangulationError` now throws `LockedException` while reading (source-incompatible, like
  the other setters).
- The OBJ triangle order for polygon faces is now deterministic.
- `mtllib` paths are resolved against the folder of the OBJ file instead of the working directory (absolute paths are
  used as they are). A missing library still fails with `IOException`.
- MTL `Ni` is ignored (it used to overwrite the specular coefficient set by `Ns`), and `d` and `Tr` are stored in
  `Material.getTransparency()` with its documented scale, 0 (opaque) to 100 (fully transparent): `round((1 - d) * 100)`
  and `round(Tr * 100)`. Before, both were stored as an opacity from 0 to 255. JSON and binary files written from OBJ
  files change accordingly, and binary files written by previous versions keep the old values.
- OBJ texture coordinate arrays have 2 values per vertex instead of 3, and when duplicate vertices are not allowed a
  vertex is reused only if position, normal and texture coordinates all match.
- `STLReader` reads every solid of an ASCII file, one chunk per solid, and `getSolidName()` returns the name of the last
  chunk read. Before, only the first solid was read.
- `PLYReader` accepts files without faces (point clouds) instead of failing with `GeometryDataException`.
  Files with triangle strips (`tristrips`) and no faces still fail.
- `PLYReader` takes the face vertex indices only from the list named `vertex_indices` or `vertex_index`; a file with
  faces and no such list fails with `GeometryDataException`. Other face properties are read and discarded.
- `isValidFile()` of `OBJReader` and `STLReader` checks the content (STL detection by file length and
  `facet` / `endsolid`, OBJ first statements) and returns `false` for files of other formats.
- Files of any size are memory-mapped by default, which makes reading large files much faster:
  `DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY` is now `Long.MAX_VALUE` instead of 50 MB. Files that reach a lower limit
  set with `setFileSizeLimitToKeepInMemory` are still streamed.
- `MappedFileAccess` supports files larger than 2 GB, which are mapped in sections, does not load the whole
  file when it is opened, and is faster because it does not request the length of the file after reading each value.
- `OBJReader` and `PLYReader` (ASCII) read files with more vertices than `maxStreamPositions` in a reasonable time when
  faces refer to vertices in any order. Before, the file could be read again from the first vertex for each face.
- `STLReader` does not return an empty chunk when the last facet of an ASCII solid fills a chunk.
- `PLYReader` reads files with elements in any order, such as faces before vertices or unknown elements before them.
- `OBJReader` does not apply the first `usemtl` to the faces before it, and does not return an empty chunk when the
  material changes before any face is read.
- Updated `irurueta-geometry` to 1.7.0-SNAPSHOT and `irurueta-statistics` (test scope) to 1.4.2.
- The build of a release version now fails if it depends on SNAPSHOT versions (`maven-enforcer-plugin`) (#83).
- Quality: Checkstyle, PMD, CPD and SpotBugs now report no findings on `src/main`. Duplicated code in the readers and
  writers was removed and the static-analysis plugins use the project configuration from the command line. There is no
  public API change.
- Internal code and test conventions were unified (member order, `final var`, `switch` expressions, Javadoc, Mockito and
  named constants in tests, test naming). Checkstyle now checks most of them on main and test sources (report-only).
  There is no public API change.

- **Incompatible:** the `BinaryWriter` constructors that took an `OutputStream` are replaced by
  `BinaryWriter(GeometryReader, File)` and `BinaryWriter(GeometryReader, File, GeometryWriterListener)`, because the
  binary file is written with random access. `getStream()` returns `null`. The constructors of `JsonWriter` and
  `GeometryWriter` keep their parameters.
- `BinaryWriter.VERSION` is now `3`: binary files are written as v3 by default. Binary v2 files are still read.
- `OBJReader`, `PLYReader` and `STLReader` build chunks in buffers that start small and grow, so a high
  `maxVerticesInChunk` costs nothing for a small mesh. The default (65535) and the chunks returned are unchanged.
- `BinaryReader`: `isValidFile()` followed by `read()` on the same instance now works.
- `BinaryWriter` throws `IOException` if the output file is the file that its reader reads, and always closes the
  output and unlocks itself and its reader after a failure.

- `JsonStaging` is renamed `ChunkStaging` (package-private), because glTF shares it. There is no public API change.

### Fixed

- A skin whose bind transforms give inverse bind matrices that are not finite now fails to read a USD layer (USDA or
  USDC) with a `GeometryDataException`.
- `COLLADAReader` places a node with a `<lookat>` with the matrix from camera to parent. It used the inverse matrix, so
  static and animated results of files with a `lookat` change.
- `GLTFReader` did not recognise the fallback buffer nor the required extension of `KHR_meshopt_compression` as
  meshopt compression; errors now name the meshopt extension that the file uses.
- `GLTFReader` rejected every accessor in a meshopt fallback buffer (`EXT_meshopt_compression` too). It now rejects
  them only when that buffer has no data (no URI and no BIN chunk).
- `OBJReader` and `PLYReader` appeared to hang with a face of thousands of vertices, because the time of ear clipping grows with
  the cube of the number of vertices. Faces with more than 512 vertices use constrained Delaunay instead of ear clipping, and
  those with more than 8192 become a fan.
- `JsonWriter` unlocks itself and its reader when `write()` fails. Before, the writer stayed locked after any failure,
  and so did the reader when there were chunks left to read. The reader can then read its file again from the start.
- OBJ files with a `mtllib` next to the file are now read when the working directory is another folder.
- PLY polygon faces could overflow a chunk when `allowDuplicateVerticesInChunk` is on.
- `GeometryWriterListener.onTextureDataProcessed` now receives the texture width. Before, it received the texture
  identifier instead.
- Text is now decoded as UTF-8 by both file readers (`FileAccess` and `MappedFileAccess`), so
  non-ASCII text in OBJ material names and similar fields is no longer corrupted. Other encodings are not supported.
- PLY files with Windows (CRLF) line endings are read correctly. Before, files under the in-memory size limit failed with
  `GeometryDataException`, and binary data after a CRLF header was read one byte off in larger ones.
- Binary v2 files with chunks of more than 65535 vertices were silently corrupted because indices were written in 16
  bits. The v2 writer now throws `GeometryDataException` before writing such a chunk (use v3).

## [1.7.1] - 2026-11-25

### Changed

- Updated `irurueta-geometry` to 1.6.2.

## [1.7.0] - 2026-11-14

### Changed

- Updated `irurueta-geometry` to 1.6.1 and `irurueta-statistics` (test scope) to 1.4.1.

### Fixed

- STL: binary files are validated with `long` arithmetic; truncated files (including 81-83 byte files) and
  files declaring more triangles than they contain now fail with `LoaderException`.
- PLY: truncated headers no longer throw `NullPointerException`; negative element counts, invalid face list
  lengths, truncated binary bodies and negative or out-of-range vertex indices are rejected; `int`-typed blue
  color values are read correctly.
- Binary format: texture length overflow fixed; files ending inside a chunk fail with `LoaderException`.
- OBJ: zero, negative or out-of-range face indices and faces that can never fit in a chunk are rejected
  (previously could hang).
- MTL: files without `newmtl` return an empty material set instead of throwing `NullPointerException`; loading
  twice no longer leaks the previous material; loaders are unlocked after a failure.
- `MappedFileReaderAndWriter` throws a clear `IOException` for files larger than 2 GB (use
  `FileReaderAndWriter`); `skip` fixed for counts above 2 GB in both readers.

### Security

- Updated `commons-codec` to 1.23.0 to address CVE-2026-119078 reported on 1.19.0.

## [1.6.0] - 2026-07-24

### Added

- Antora-based documentation site (`docs/`), including dedicated pages for each supported file format (OBJ,
  STL, PLY, binary v2, JSON) with load/write examples.
- `CHANGELOG.md`.

### Changed

- Raised the minimum/target JDK to 21.
- Migrated SonarCloud analysis from a standalone `sonar-scanner` GitHub Action to the `sonar-maven-plugin`,
  configured directly in `pom.xml`.
- Expanded `README.md` with a project status table, documentation links, and a usage example.

## [1.5.0] - 2026-03-04

### Changed

- Updated the `irurueta-geometry` dependency to 1.5.0.

## [1.4.0] - 2025-12-18

### Changed

- Updated the `irurueta-geometry` dependency to 1.4.0.

## [1.3.2] - 2025-09-22

### Changed

- Updated the `irurueta-geometry` dependency to 1.3.2.

## [1.3.1] - 2025-09-19

### Changed

- Removed the JUnit Vintage engine dependency, completing the migration to JUnit 5.
- Updated CI workflows and build plugins.

## [1.3.0] - 2024-12-07

### Changed

- Raised the minimum/target JDK to 17.
- Migrated the test suite from JUnit 4 to JUnit 5.
- Adopted Java type inference (`var`) throughout the codebase.
- Refactored `LoaderPLY`, `LoaderOBJ`, `LoaderBinary`, `LoaderSTL`, `FileReaderAndWriter` and
  `MappedFileReaderAndWriter` internals, and simplified checkstyle rules.
- Updated the `irurueta-geometry` dependency to 1.3.0 and `commons-codec` to 1.17.1.

## [1.2.0] - 2023-12-05

### Changed

- Updated the `irurueta-geometry` and `irurueta-statistics` dependencies to 1.2.0.
- General code quality improvements and javadoc wording fixes across the loader/writer classes
  (`DataTypePLY`, `LoaderOBJ`, `LoaderPLY`, `LoaderSTL`, `Illumination`, and others).
- Added a manually-triggerable `develop` GitHub Actions workflow.

## [1.1.0] - 2021-12-11

### Added

- Initial release: a library to read, write and transcode 3D mesh files.
- `Loader` implementations for OBJ, PLY (ASCII and binary) and STL (ASCII and binary) formats, plus
  chunk-based reading of 3DS files, all supporting iterative/streaming loading via `LoaderIterator` and
  listener callbacks for progress notifications.
- `MeshWriter` implementations to write meshes in custom binary and JSON formats.
- OBJ material/texture loading support (`MaterialLoaderOBJ`, `MaterialOBJ`, `Texture`).
- Low-level, endian-aware file reading/writing abstractions, including a memory-mapped file reader/writer
  (`MappedFileReaderAndWriter`) for handling large files efficiently.
- Migrated CI from Travis CI to GitHub Actions.

[Unreleased]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.7.1...HEAD
[1.7.1]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.7.0...1.7.1
[1.7.0]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.6.0...1.7.0
[1.6.0]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.5.0...1.6.0
[1.5.0]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.4.0...1.5.0
[1.4.0]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.3.2...1.4.0
[1.3.2]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.3.1...1.3.2
[1.3.1]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.3.0...1.3.1
[1.3.0]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.2.0...1.3.0
[1.2.0]: https://github.com/albertoirurueta/irurueta-geometry-io/compare/1.1.0...1.2.0
[1.1.0]: https://github.com/albertoirurueta/irurueta-geometry-io/releases/tag/1.1.0
