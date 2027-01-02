# irurueta-geometry-io

Reads, writes and converts 3D files into different formats

[![Build Status](https://github.com/albertoirurueta/irurueta-geometry-io/actions/workflows/master.yml/badge.svg)](https://github.com/albertoirurueta/irurueta-geometry-io/actions)
[![Build Status](https://github.com/albertoirurueta/irurueta-geometry-io/actions/workflows/develop.yml/badge.svg)](https://github.com/albertoirurueta/irurueta-geometry-io/actions)

[![Bugs](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=bugs)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)
[![Code Smells](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=code_smells)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=coverage)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)

[![Duplicated lines](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=duplicated_lines_density)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)
[![Lines of code](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=ncloc)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)

[![Maintainability](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=sqale_rating)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)
[![Quality gate](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=alert_status)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)
[![Reliability](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=reliability_rating)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)

[![Security](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=security_rating)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)
[![Technical debt](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=sqale_index)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)
[![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=albertoirurueta_irurueta-geometry-io&metric=vulnerabilities)](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)

## Project Status

| | |
|---|---|
| Language | Java 21 |
| Build tool | Maven |
| Current development version | 1.8.0-SNAPSHOT |
| Latest release | 1.7.1 |
| License | [Apache License 2.0](LICENSE.txt) |
| CI | GitHub Actions — builds on `develop` and on release |
| Quality | SonarCloud, JaCoCo coverage, Checkstyle, SpotBugs, PMD |

## Documentation

* [Documentation site](https://albertoirurueta.github.io/irurueta-geometry-io/) — Antora-based overview, installation and reference pages.
* [Maven Site Report](https://albertoirurueta.github.io/irurueta-geometry-io/mvn-site/) — Javadoc, Surefire, JaCoCo, Checkstyle, SpotBugs and PMD reports.
* [SonarCloud dashboard](https://sonarcloud.io/dashboard?id=albertoirurueta_irurueta-geometry-io)
* [Changelog](CHANGELOG.md)

## Installation

Add the following dependency to your project:

Latest release:
```xml
<dependency>
    <groupId>com.irurueta</groupId>
    <artifactId>irurueta-geometry-io</artifactId>
    <version>1.7.1</version>
    <scope>compile</scope>
</dependency>
```

Latest snapshot:
```xml
<dependency>
    <groupId>com.irurueta</groupId>
    <artifactId>irurueta-geometry-io</artifactId>
    <version>1.8.0-SNAPSHOT</version>
    <scope>compile</scope>
</dependency>
```

## How It Works

irurueta-geometry-io reads, writes and converts 3D mesh files between different formats. It reads and writes the OBJ,
STL and PLY formats and a custom binary format (binary v3, which also reads v2), JSON (version 2, which also reads version 1) glTF 2.0 (`.glb` and `.gltf`) 3MF (`.3mf`) and writes USD (`.usdz`, `.usda` and `.usdc`; it reads USDA and USDC layers, its own and those of other tools, also with their animation), reads 3DS (`.3ds` of Autodesk 3D Studio, meshes and materials), reads and writes OFF and VTK (legacy and XML PolyData), reads COLLADA, DXF and VRML and X3D, reads and writes Gaussian splats in `.splat` and SPZ (3DGS PLY goes through PLY), and reads and writes point clouds in XYZ (also PTS, ASC and TXT), PCD, LAS (1.0 to 1.4, not LAZ) and E57, and reads structure-from-motion reconstructions (cameras, image poses, tracks and sparse points) in COLMAP (text and binary, also written), VisualSfM NVM, Bundler and Meshroom, and is built so that a large 3D file can
be processed a small chunk at a time instead of being held entirely in memory.

Two abstractions carry the whole library:

* **`GeometryReader`** — an abstract class with one concrete subclass per supported format (`OBJReader`, `STLReader`,
  `PLYReader`, the binary format's `BinaryReader`, `JsonReader`, `GLTFReader`, `ThreeMFReader`, `ThreeDSReader` (read only), `USDZReader`, and `XYZReader`, `PCDReader`, `LASReader` and `E57Reader` for point clouds, and `COLMAPReader`, `NVMReader`, `BundlerReader` and `MeshroomReader` for structure from motion, which share the abstract class `SfMReader`). A reader is pointed at a `File`, and its `read()` method
  returns a `DataChunkIterator` that yields the mesh's vertices, textures and other chunks a piece at a time, so
  files far larger than available memory can still be processed.
* **`GeometryWriter`** — an abstract class that pairs a `GeometryReader` with an output and re-encodes whatever the
  reader reads into a different format (`BinaryWriter`, which writes a `File`, for the library's own binary
  format, `JsonWriter` for JSON, `GLTFWriter` for glTF, `ThreeMFWriter` for 3MF, `USDZWriter` for USD, `XYZWriter`, `PCDWriter`, `LASWriter` and `E57Writer` for point clouds, `COLMAPWriter` for COLMAP models, `OBJWriter`, `PLYWriter` and `STLWriter`). Every writer reports the data that its
  format cannot hold (`getLostFeatures()`), or throws `LostDataException` when it is strict.

The number of vertices of each chunk is limited by `maxVerticesInChunk` (65535 by default, so that indices fit in 16
bits). Use `setMaxVerticesInChunk` with `GeometryReader.UNLIMITED_VERTICES` to get a single chunk for each mesh or material.

For example, to convert an OBJ file into the library's binary format:

```java
final var reader = new OBJReader(new File("input.obj"));
final var writer = new BinaryWriter(reader, new File("output.bin"));
writer.write();
```

`JsonWriter` writes JSON version 2 by default, which `JsonReader` reads back without loss (it changed from version 1 in this
release). To keep the previous output call `writer.setVersion(JsonWriter.VERSION_1)`.

`GLTFWriter` writes a `.glb` by default, or a `.gltf` with its `.bin` files or with everything embedded
(`setStorageMode(GLTFStorageMode.SEPARATE)` or `EMBEDDED`), and `GLTFReader` reads both. Files that require Draco or meshopt compression are rejected with a clear error.
V of the texture coordinates has its origin at the bottom in the library and glTF at the top, so both classes flip it.

```java
final var writer = new GLTFWriter(GeometryReader.create(new File("input.ply")), new File("output.glb"));
writer.write();
```

`GLTFReader` flattens the node hierarchy by default. With `setAnimationEnabled(true)` (see `AnimatableReader`) it keeps it:
`getScene()` gives the nodes, cameras, materials, node visibility (`KHR_node_visibility`), skins and animations of the file
(translation, rotation, scale, visibility and morph weights of nodes, material colours and camera values, also through
`KHR_animation_pointer`), each chunk refers to its node, and `ScenePose` gives the matrices (model, normal, view and
projection), colours and visibility that a renderer needs. `AnimationSampler` evaluates an animation at a time in
seconds into a pose, `PlaybackMode` plays it once, in a loop or back and forth, and `ScenePose.blend` changes from one to
another:

```java
final var sampler = new AnimationSampler(scene, scene.getAnimations().get(0));
final var pose = new ScenePose(scene);
final var duration = sampler.getAnimation().getDuration();

// for each frame
sampler.sample(PlaybackMode.LOOP.toAnimationTime(elapsedSeconds, duration), pose);
pose.getGlobalMatrices(matrices, 0);   // float[16 * scene.getNodeCount()]
```

Skinned meshes are read too: each skinned chunk has its `SceneSkin` and, for each vertex, joint indices and weights (4 by
default), which can be uploaded to OpenGL ES with the joint matrices of `ScenePose.getChunkJointMatrices`. Because
uniforms are limited, `setMaxJointsInChunk` (unlimited by default) limits the joints of each chunk, which then has its own
joint palette; set also `setMaxVerticesInChunk` to bound memory. `ChunkSkinner`
applies them on the CPU:

```java
final var skinner = new ChunkSkinner();
final var positions = new float[chunk.getVerticesCoordinatesData().length];
skinner.skin(chunk, pose, positions, 0, null, 0);   // for a chunk with chunk.getSkin() != null
```

Morph targets (blend shapes) are read too: each chunk has the position and normal deltas of its targets
(`getMorphTargets()`), and `ScenePose.getMorphWeights` gives the weights of its node, for a vertex shader. `ChunkMorpher`
applies them on the CPU, and `ChunkSkinner` already morphs the chunks that it skins. Only binary v3 and JSON v2 write
morph targets, with the scene given to `setScene`:

```java
final var morpher = new ChunkMorpher();
final var positions = new float[chunk.getVerticesCoordinatesData().length];
morpher.morph(chunk, pose, positions, 0, null, 0);   // in the space of the mesh, for a rigid chunk
```

`ThreeMFWriter` writes a `.3mf` package (core specification plus colours, base materials and textures): one object for each
chunk, joined in a single assembly, with the unit declared by `setUnit` (millimetres by default; coordinates are never
scaled). `ThreeMFReader` reads it, with the production extension, and rejects beam lattices with a clear error.

```java
final var writer = new ThreeMFWriter(GeometryReader.create(new File("input.ply")), new File("output.3mf"));
writer.write();
```

`USDZWriter` writes USD for AR: a `.usdz` package with a USDC layer by default, or a plain `.usda` or `.usdc` layer
(`setLayerEncoding(USDLayerEncoding.USDA)` and `setPackaged(boolean)` change it). Triangles, points and lines are written,
with `UsdPreviewSurface` materials, and the unit and the up axis (`Y` by default) are only declared. A package cannot exceed
4 GiB (write a plain `.usdc` instead). `USDZReader` reads
USDA and USDC layers (versions 0.7.0 to 0.12.0), plain or in a package, those of the writer and those of other tools
(polygons, any primvar interpolation, indexed primvars, transform operations and material subsets), but not composition
arcs. It is an `AnimatableReader`: with
`setAnimationEnabled(true)` it also gives the time samples of transforms, cameras, visibility and material colours,
UsdSkel skeletons and blend shapes, and vertex animations (time samples of points and normals), played from memory or
from disk. The files pass `usdchecker --arkit --strict`; opening them in AR Quick Look has not been verified.

```java
final var writer = new USDZWriter(GeometryReader.create(new File("input.ply")), new File("output.usdz"));
writer.write();
```

`ThreeDSReader` reads the meshes and materials of a `.3ds` file (Autodesk 3D Studio): triangles, texture coordinates, material
groups and smoothing groups, from which it computes the normals, plus the colours, shininess, transparency and the diffuse
texture file name of each material. The keyframer, cameras and lights are skipped, and there is no 3DS writer. 3DS is a source of
every writer, and `GeometryReader.create(File)` recognises it by content.

```java
final var writer = new GLTFWriter(GeometryReader.create(new File("input.3ds")), new File("output.glb"));
writer.write();
```

`COLLADAReader` is an `AnimatableReader` too: with `setAnimationEnabled(true)` it gives the node hierarchy, node animations
and clips, cameras and animated material colours of a `.dae` file (skins and morph targets are not read yet).

`OFFReader`, `VTKReader`, `COLLADAReader`, `DXFReader` and `X3DReader` read the scientific and legacy mesh formats (OFF, VTK, COLLADA,
DXF and VRML / X3D, with polygons triangulated and scene graphs flattened by default), and `OFFWriter` and `VTKWriter` write OFF and VTK.
Gaussian splats are read and written as 3DGS PLY (`PLYReader`, `PLYWriter`), `.splat` (`SPLATReader`, `SPLATWriter`) and SPZ
(`SPZReader` for versions 1 to 3, `SPZWriter` for versions 2 and 3), all with the values of the 3DGS PLY convention.

```java
final var writer = new SPZWriter(GeometryReader.create(new File("scene.ply")), new File("scene.spz"));
writer.write();
```

`XYZReader`, `PCDReader`, `LASReader` and `E57Reader` read point clouds, and `XYZWriter`, `PCDWriter`, `LASWriter` and
`E57Writer` write them. Coordinates of surveys (UTM) are `double` with large values and `DataChunk` holds `float`, so the readers
subtract an origin (`getOrigin()` gives it; the writers add it back). A mesh written to a point cloud format loses its faces
(`GeometryFeature.TRIANGLES` is reported). LAZ is rejected with a clear error.

```java
final var writer = new LASWriter(GeometryReader.create(new File("input.e57")), new File("output.las"));
writer.write();
```

See the [documentation site](https://albertoirurueta.github.io/irurueta-geometry-io/) for the full list of
supported formats and further usage details.

## License

This project is licensed under the [Apache License 2.0](LICENSE.txt).
