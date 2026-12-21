# Implementation plan — Camera and sparse reconstruction formats: COLMAP, NVM, Bundler, Meshroom SfM (and E57 images)

## Task summary

Structure-from-Motion (SfM) and photogrammetry tools output cameras, image poses, 2D observations and a sparse cloud
of 3D points. This plan reads them, and writes COLMAP so that a reconstruction can be handed back to COLMAP or to the
Blender importers. Only the JDK and the irurueta libraries already in `pom.xml` are used.

- **COLMAP** sparse model (`cameras`, `images`, `points3D`, `.txt` and `.bin`): `COLMAPLoader`, `COLMAPWriter`.
- **VisualSfM NVM** (`.nvm`): `NVMLoader`.
- **Bundler** (`bundle.out` with `list.txt`): `BundlerLoader`.
- **Meshroom / AliceVision SfM** (`.sfm` / `.json`): `MeshroomLoader`, built on `JsonParser` (#54).
- **E57 images** (`images2D`, pinhole representation and pose): read by `E57Loader`, through the same camera API.

It is part of epic #41. #46 (points primitive, extra attributes) and #54 (JSON parser), on which it depends, are
closed.

Decided with the user:
- **Everything in this plan and one pull request**, the optional E57 images included.
- **A public abstract `SfMLoader` extends `PointCloudLoader`.** Sparse points come through the normal `load()` /
  `GeometryLoaderIterator` as points chunks with colour and the extra attributes `error` and `track_length`. Cameras
  come from `getCameras()` (a small list kept in memory). Images and tracks are **streamed** through
  `SfMImageIterator` and `SfMTrackIterator`, so millions of keypoints never stay in the heap.
- **`COLMAPWriter` takes any `SfMLoader`**, so NVM, Bundler, Meshroom and E57 convert to COLMAP. A camera model
  that COLMAP cannot hold is converted to the closest COLMAP model and reported as lost.
- **Verification uses downloads in the session scratchpad only, never committed**: the COLMAP South Building
  sparse model, `pycolmap` from PyPI in a virtual environment (its reader is COLMAP's C++ reader, so it is the
  "read back by COLMAP" check and the reference for counts, and it exports NVM and Bundler files of the same
  model), plus any public NVM, Bundler and Meshroom samples. Unit tests generate their files in `@TempDir`.

Choices made (challenge them during review):
- **The lens distortion of `irurueta-geometry` is used directly; no local distortion class.**
  albertoirurueta/irurueta-geometry#112 is closed and the `1.7.0-SNAPSHOT` in `pom.xml` (build 2026-12-19) ships
  `com.irurueta.geometry.distortion`. The ticket says to skip the local class in that case. #56 ("adopt the
  geometry distortion model") is then done by this work: the PR body says `Closes #55` and also `Closes #56`
  (remove the second line if #56 must stay open). No change in `pom.xml`.
- **Mapping of camera models** (normalised coordinates, as the `distortion` package expects):

  | Source model | Intrinsics | `Distortion` |
  |---|---|---|
  | COLMAP `SIMPLE_PINHOLE` (f, cx, cy), `PINHOLE` (fx, fy, cx, cy) | f / fx, fy, cx, cy | none |
  | COLMAP `SIMPLE_RADIAL` (f, cx, cy, k), `RADIAL` (f, cx, cy, k1, k2) | f, cx, cy | `RadialDistortion(k1[, k2])` |
  | COLMAP `OPENCV` (fx, fy, cx, cy, k1, k2, p1, p2) | fx, fy, cx, cy | `BrownConradyDistortion(k1, k2, p1, p2, 0)` |
  | COLMAP `FULL_OPENCV` (+ k3, k4, k5, k6) | fx, fy, cx, cy | `RationalDistortion` (same order as `DistortionKind`) |
  | COLMAP `OPENCV_FISHEYE` (k1..k4), `SIMPLE_RADIAL_FISHEYE` (k), `RADIAL_FISHEYE` (k1, k2) | as above | `KannalaBrandtDistortion` (missing terms 0) |
  | COLMAP `FOV` (omega) | fx, fy, cx, cy | `FieldOfViewDistortion` |
  | COLMAP `THIN_PRISM_FISHEYE` (k1, k2, p1, p2, k3, k4, sx1, sy1) | fx, fy, cx, cy | `ThinPrismFisheyeDistortion` |
  | COLMAP `RAD_TAN_THIN_PRISM_FISHEYE` and any unknown model id | none | none: raw parameters kept, `isRepresentable()` false |
  | NVM (f, radial r) | f, principal point | `InverseDistortion(BrownConradyDistortion(r, 0, 0, 0, 0))` (as its Javadoc documents for NVM) |
  | Bundler (f, k1, k2) | f, principal point | `RadialDistortion(k1, k2)` |
  | Meshroom `pinhole`, `radial1`, `radial3`, `brown`, `fisheye4` | from `focalLength`/`pxFocalLength`, `principalPoint` | none, `RadialDistortion`, `RadialDistortion`, `BrownConradyDistortion` (AliceVision order k1, k2, k3, t1, t2), `KannalaBrandtDistortion` |
  | Meshroom `equidistant`, `equidistant_r3`, `3deanamorphic4` and others | none | none: raw parameters kept |
  | E57 pinhole representation | fx = focalLength / pixelWidth, fy = focalLength / pixelHeight, principal point | none |
  | E57 spherical and cylindrical representations | none | none: raw parameters kept |

  Each equation must be checked against the tool's own definition in a unit test (Task 3 and the format tests), because
  the `distortion` classes and the tools could differ in a sign or a normalisation.
- **One pose convention in the API**: an `SfMImage` holds the world-to-camera rotation as a `Quaternion` and the
  camera centre as an `InhomogeneousPoint3D`, with the camera looking along +z, x right and y down (COLMAP's
  convention). `SfMImage.toPinholeCamera(SfMCamera)` builds a `PinholeCamera`. Loaders convert: Bundler (camera looks
  along -z, y up) is multiplied by `diag(1, -1, -1)`; NVM already stores the rotation and the centre; Meshroom and E57
  are converted as the verification of Task 15 proves (reprojection of the tracks, see below).
- **One pixel convention in the API**: pixels with the origin at the top-left corner of the image and y down
  (COLMAP's). NVM and Bundler store observations relative to the image centre (Bundler with y up). Their loaders read
  the size of each image from its header with the existing package-private `ImageSize` when the image file is found
  next to the model (option `setImageSizeRead(boolean)`, default true) and convert; when the size is unknown,
  `SfMCamera.getWidth()` is 0, the principal point is (0, 0) and observations stay centred (y down). Documented.
- **Ids**: the API keeps the ids of the file (`long`). Formats without ids (NVM, Bundler) number images and points
  from 0 in file order. `COLMAPWriter` keeps ids that fit COLMAP's types (camera id a positive `int`, image id an
  unsigned 32-bit value, point id an unsigned 64-bit value) and renumbers all ids of a kind from 1 otherwise
  (Meshroom ids are random 32-bit values).
- **NVM files with several models**: `NVMLoader` reads model 0 by default; `getModelCount()` and
  `setModelIndex(int)` select another one.
- **Two new `GeometryFeature` values**: `CAMERAS` (reported as lost by every writer except `COLMAPWriter` when the
  source is an `SfMLoader` with cameras) and `LENS_DISTORTION` (reported by `COLMAPWriter` when a distortion had to
  be approximated or dropped). Strict mode throws `LostDataException`, as for the other features.
- **`COLMAPWriter` and per-image observations**: COLMAP stores observations per image, NVM, Bundler and Meshroom per
  point. When the source has no per-image observations (`SfMLoader.hasImageObservations()` false), the writer does a
  counting sort on disk: pass 1 over the tracks counts the observations of each image (an `int` per image), pass 2
  writes `points3D` and puts each observation in its slot of a temporary file (one `long` cursor per image), pass 3
  writes `images` reading the slots in order. Linear time, memory proportional to the number of images only.
- **An NVM inverse distortion written to COLMAP** is approximated by `RADIAL` fitted with `LMSEDistortionEstimator`
  (`com.irurueta.geometry.distortion.estimators`) over a grid of normalised points covering the image, and
  `LENS_DISTORTION` is reported. A camera whose size is unknown cannot be written to COLMAP (it needs `WIDTH`
  `HEIGHT`): `COLMAPWriter.setDefaultImageSize(int, int)` sets it, otherwise `write()` throws `LoaderException`
  naming the image.
- **`E57Loader` extends `SfMLoader` instead of `PointCloudLoader`**: binary-compatible (the API only grows). It has
  cameras and images (from `images2D`), no tracks and no image observations. Image blobs (JPEG/PNG) are not
  decoded; their size comes from `imageWidth`/`imageHeight`.
- **Format detection**: `GeometryFormat` gets `COLMAP`, `NVM`, `BUNDLER` and `MESHROOM` after `LAS`. A directory
  that holds `cameras.txt`/`cameras.bin`, or one of the six COLMAP file names, is `COLMAP`; this is checked **before**
  `XYZ`, because `points3D.txt` is a table of numbers. `NVM_V3` at the start is `NVM`; `# Bundle file v0.3` is
  `BUNDLER`; the `.sfm` extension, or a JSON head with the top-level keys `views`/`intrinsics`/`poses`, is
  `MESHROOM` (checked before JSON v2).
- **Names**: the shared SfM types start with `SfM` (`SfMLoader`, `SfMCamera`, `SfMImage`, `SfMTrack`), as
  `PointCloudLoader` does for point clouds; format types follow the prefix rule (`COLMAPLoader`, `NVMLoader`,
  `BundlerLoader`, `MeshroomLoader`).
- **COLMAP rigs and frames** (`rigs.*`, `frames.*`, COLMAP 3.12 and later) are ignored when reading. The writer writes
  the three classic files; if the `pycolmap` of Task 15 refuses a model without rigs and frames, the writer also
  writes trivial ones (one rig per camera, one frame per image).

Not in scope: writers of NVM, Bundler, Meshroom and E57 images; COLMAP databases (`database.db`), dense models and
`project.ini`; decoding E57 image blobs; undistorting images.

Source: GitHub issue #55
Base branch: develop
Evidence: screenshot,cli,text; target: pr (screenshots: the sparse points (PLY export written with PLYWriter) and the COLMAP models written in Task 15.3 opened in online viewers, if possible; keep those outputs in the scratchpad and report their absolute paths; cli: the Task 15 transcript of loading the samples, counts against pycolmap, reprojection error and pycolmap read-back)
Evidence captures: /var/folders/pk/c9h_ys5j7n9djfd4c18pbnhm0000gn/T//iru-evidence-55.2zFbgK
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "COLMAP sparse model: `cameras`, `images` and `points3D`, in both `.txt` and `.bin`" | unit tests `COLMAPLoaderTest` (text and binary written by the test) | Task 6 | text |
| 2 | "camera models such as `SIMPLE_PINHOLE`, `PINHOLE`, `SIMPLE_RADIAL`, `RADIAL` and `OPENCV`" | unit test `COLMAPCameraModelTest` (every model, equations checked against COLMAP's) | Task 3 | text |
| 3 | "image poses as a quaternion and a translation" | unit tests `SfMImageTest`, `COLMAPLoaderTest` | Task 2, Task 6 | text |
| 4 | "2D keypoints with their `point3D_id`" | unit test `COLMAPLoaderTest` (images iterator) | Task 6 | text |
| 5 | "3D points with colour, error and track" | unit tests `COLMAPLoaderTest` (chunks with `error`, `track_length`; tracks iterator) | Task 5, Task 6 | text |
| 6 | "VisualSfM NVM (`.nvm`, text): cameras with focal length, quaternion, centre and radial distortion; points with colour and measurements." | unit test `NVMLoaderTest` | Task 7 | text |
| 7 | "Bundler (`bundle.out` with `list.txt`): cameras (`f`, `k1`, `k2`, `R`, `t`) and points with views." | unit test `BundlerLoaderTest` | Task 8 | text |
| 8 | "Meshroom / AliceVision SfM (`.sfm` / `.json`): views, intrinsics, poses and landmarks. Uses the JSON parser." | unit test `MeshroomLoaderTest` | Task 9 | text |
| 9 | "Optional: the image poses and pinhole data stored in E57 files" (included, as decided) | unit tests `E57DocumentTest`, `E57LoaderTest` | Task 4, Task 10 | text |
| 10 | "Writers for COLMAP text and binary" | unit test `COLMAPWriterTest` (round trip, counting-sort path) | Task 13 | text |
| 11 | "the public API exposes `irurueta-geometry` types directly" (`PinholeCamera`, `PinholeCameraIntrinsicParameters`, `Quaternion`, `InhomogeneousPoint3D`, `Point2D`) and the geometry distortion classes (no local class) | unit tests `SfMCameraTest`, `SfMImageTest`; `javap -protected` review | Task 2, Task 16 | text |
| 12 | "If a COLMAP camera model cannot be represented by `irurueta-geometry` [...], keep the raw parameters and report the missing feature" | unit tests `COLMAPCameraModelTest`, `SfMCameraTest`; the missing features listed in the final report | Task 2, Task 3, Task 17 | text |
| 13 | "Sparse 3D points are returned through the normal `GeometryLoader` / `GeometryLoaderIterator` as points chunks, with colour and error as extra attributes. Cameras and tracks are returned through a separate API." | unit tests `SfMLoaderTest` and each format test | Task 5, Tasks 6 to 10 | text |
| 14 | "Update the irurueta dependency table in CLAUDE.md with the newly used classes." | review of `CLAUDE.md` | Task 17 | none |
| 15 | "The COLMAP sample datasets (for example the South Building sparse model), a VisualSfM NVM file, a Bundler file and a Meshroom `cameras.sfm` load." | run the loaders from the scratchpad over the downloaded samples | Task 15 | cli |
| 16 | "Their camera and point counts match the tools' own reports." | compare with `pycolmap` (COLMAP, and its NVM and Bundler exports) and with the counts of the Meshroom JSON | Task 15 | cli |
| 17 | "COLMAP text and binary written by the library are read back by COLMAP." | `pycolmap.Reconstruction(dir)` over the models written by `COLMAPWriter`, counts and poses compared | Task 15 | cli |
| 18 | "Docs page and conversion matrix entries." | unit test `FormatConversionTest`; `cd docs && npm run build`; Mermaid validation | Task 14, Task 17 | text |
| 19 | derived: the pose, pixel and distortion conventions are right in every format | mean reprojection error of the tracks through `SfMImage.toPinholeCamera` and the distortion below 1 px on the real samples, and exact on generated files | Task 6 to Task 10, Task 15 | cli |
| 20 | derived: `points3D.txt` is not detected as XYZ, a Meshroom JSON is not detected as JSON v2, and existing detection does not change | unit tests `GeometryFormatDetectorTest`, `GeometryLoaderTest` | Task 12 | text |
| 21 | derived: a source with cameras written to another format reports `CAMERAS` as lost | unit tests `GeometryWriterTest`, `COLMAPWriterTest` | Task 11, Task 13 | text |
| 22 | derived: very large models are read and written with bounded memory and no quadratic time (project rule) | benchmark with `-Xmx200m`, a COLMAP binary model over 2 GB and an NVM with millions of observations written to COLMAP | Task 16 | text |
| 23 | derived: the public API only grows and `pom.xml` does not change | `javap -protected` and `git diff` against `develop` | Task 16 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Main paths are relative to
`src/main/java/com/irurueta/geometry/io/`, and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines
are all 0 (6851 tests, 98.73% line and 94.57% branch coverage).

- **Loaders**: `GeometryLoader` (abstract; `create(File[, listener])` switches over `GeometryFormatDetector.detect`,
  `load()` returns a `GeometryLoaderIterator` of `DataChunk`). `PointCloudLoader` (abstract, extends
  `GeometryLoader`) holds the origin subtracted from `double` coordinates (`resolveOrigin`, `originX/Y/Z`,
  `getOrigin`). `XYZLoader`, `PCDLoader`, `LASLoader` and `E57Loader` extend it. Precedent: `.archive/implementation_plan_51.md`.
- **Extra attributes**: `VertexAttribute(name, components, float[])` on `DataChunk` (#46); names are lower case with
  underscores.
- **Writers**: `GeometryWriter` (abstract; lost features with `getLostFeatures()`, `strict`, `LostDataException`,
  `GeometryWriterListener.onFeatureLost`) and `PointCloudWriter` (stages the source once in a temporary binary v3
  file, hooks `writeHeader`/`writePoints`/`writeEnd`). `WriterHooks` and `GeometryFeatures` hold shared logic.
  `PLYStorageMode` is the precedent of a text/binary enum.
- **Formats**: `GeometryFormat` ends with `XYZ, PCD, E57, LAS`; `GeometryFeature` ends with `TEXTURE_SAMPLING` (and
  holds `POINTS`, `LINES`, `TRIANGLES`, `EXTRA_ATTRIBUTES`...). `GeometryFormatDetector.detect(File)` reads a head
  (`readHead`) and checks magic words, then extensions; `isValidXyz` accepts a table of numbers. It does not accept
  directories today.
- **JSON**: `JsonParser` (package-private strict pull parser over a byte range; `beginObject`, `nextName`,
  `nextDouble`, `nextLong`, `nextString`, `skipValue`, `peek`, `getPosition`/`seek` with `long` positions, one 64 KB
  buffer). `JsonHeadScanner` scans the head of a JSON file for detection.
- **E57**: `E57Document` parses the XML section with `javax.xml.stream` into `E57Scan` records (name, guid, pose
  rotation quaternion and translation...). It only **writes** an empty `images2D` vector; nothing reads `images2D`.
  `E57Loader` builds the rotation of a scan with `Quaternion`.
- **Images**: package-private `ImageSize.read(ImageInputStream)` reads the width and height of an image from its
  header with `javax.imageio` (`UNKNOWN` = -1).
- **Readers**: `MappedFileReaderAndWriter` (default, any size) and `FileReaderAndWriter`; `TextLines` reads lines.
  Little-endian binary reads exist on `AbstractFileReaderAndWriter`.
- **irurueta-geometry 1.7.0-SNAPSHOT** (cached build 2026-12-19): `PinholeCamera`,
  `PinholeCameraIntrinsicParameters`, `Quaternion`, `Rotation3D`, `InhomogeneousPoint3D`, `Point2D`, and
  `com.irurueta.geometry.distortion`: `Distortion` (`getKind`, `getParameters`, `distort`, `undistort`),
  `NormalizedDistortion`, `RadialDistortion`, `BrownConradyDistortion`, `RationalDistortion`,
  `KannalaBrandtDistortion`, `FieldOfViewDistortion`, `ThinPrismFisheyeDistortion`, `DivisionDistortion`,
  `InverseDistortion`, `DistortedPinholeCamera`, `DistortionKind`; estimators `LMSEDistortionEstimator(kind,
  distorted, undistorted).estimate()`. No spherical or cylindrical camera model.
- **Docs**: Antora under `docs/` (`docs/modules/ROOT/pages/format-*.adoc`, `conversion.adoc` with the conversion
  matrix, `whats-new.adoc`, `reference.adoc`, `index.adoc`), Mermaid validated in CI.
- **Tests**: `GeometryFormatTest`, `GeometryFormatDetectorTest`, `GeometryLoaderTest`, `GeometryFeatureTest`,
  `FormatConversionTest`, `E57DocumentTest`, `E57LoaderTest` exist and are extended. Conventions in `CLAUDE.md`
  (seeded `UniformRandomizer`, `@TempDir`, Mockito listeners, `method_whenCondition_expectedResult`).
- **Tools**: `colmap`, `pycolmap` and Meshroom are not installed; `python3` is.

### File formats (the specification that Tasks 3 to 13 implement)

- **COLMAP text**: `cameras.txt` lines `CAMERA_ID MODEL WIDTH HEIGHT PARAMS...`; `images.txt` two lines per image,
  `IMAGE_ID QW QX QY QZ TX TY TZ CAMERA_ID NAME` then `X Y POINT3D_ID` triples (`-1` = no point); `points3D.txt`
  lines `POINT3D_ID X Y Z R G B ERROR (IMAGE_ID POINT2D_IDX)...`. `#` starts a comment. Pose: `X_cam = R(q) X + t`,
  centre `-R^T t`.
- **COLMAP binary** (little endian): `cameras.bin` `uint64 n`, per camera `int32 id, int32 model_id, uint64 width,
  uint64 height, double params[k]`; `images.bin` `uint64 n`, per image `uint32 id, double q[4], double t[3], uint32
  camera_id, char name[] (NUL-terminated), uint64 n2D, (double x, double y, int64 point3D_id)[n2D]`; `points3D.bin`
  `uint64 n`, per point `uint64 id, double xyz[3], uint8 rgb[3], double error, uint64 track_length, (uint32 image_id,
  uint32 point2D_idx)[track_length]`. Model ids: 0 `SIMPLE_PINHOLE` (3 params), 1 `PINHOLE` (4), 2 `SIMPLE_RADIAL`
  (4), 3 `RADIAL` (5), 4 `OPENCV` (8), 5 `OPENCV_FISHEYE` (8), 6 `FULL_OPENCV` (12), 7 `FOV` (5), 8
  `SIMPLE_RADIAL_FISHEYE` (4), 9 `RADIAL_FISHEYE` (5), 10 `THIN_PRISM_FISHEYE` (12), 11 `RAD_TAN_THIN_PRISM_FISHEYE`
  (16). Verify the counts against COLMAP's `sensor/models.h` when downloading `pycolmap` (Task 15).
- **NVM**: `NVM_V3` (optionally followed by `FixedK fx cx fy cy`), camera count, per camera `name f qw qx qy qz cx cy
  cz r 0`, point count, per point `x y z r g b m (image_index feature_index x y)[m]` (measurements relative to the
  image centre); then optional further models (a camera count of 0 ends the file).
- **Bundler**: `# Bundle file v0.3`, `cameras points`, per camera `f k1 k2`, three rows of `R`, `t`; per point
  position, colour, `n (camera key x y)[n]` (relative to the centre, y up). A camera with `f = 0` was not registered.
  `list.txt` holds one image name per line (extra fields ignored), in camera order.
- **Meshroom / AliceVision**: a JSON object with `version`, `views` (`viewId`, `poseId`, `intrinsicId`, `path`,
  `width`, `height`), `intrinsics` (`intrinsicId`, `width`, `height`, `type`, `pxFocalLength` or `focalLength` in mm
  with `sensorWidth`/`sensorHeight`, `principalPoint` (absolute or an offset from the centre depending on `version`),
  `distortionParams`), `poses` (`poseId`, `pose.transform.rotation[9]`, `pose.transform.center[3]`), `structure`
  (`landmarkId`, `color[3]`, `X[3]`, `observations` with `observationId` = view id, `featureId`, `x[2]`). Numbers
  are often written as JSON strings; both are accepted. Any key order. Task 15 confirms the rotation convention and
  the `principalPoint` rule per `version` with the sample's reprojection error.
- **E57 `images2D`**: each `image2D` struct holds `name`, `guid`, `associatedData3DGuid`, `pose` (rotation quaternion
  and translation, as scans) and one of `pinholeRepresentation` (`imageWidth`, `imageHeight`, `focalLength`,
  `pixelWidth`, `pixelHeight`, `principalPointX`, `principalPointY`, an image blob), `sphericalRepresentation` or
  `cylindricalRepresentation`. Check the camera axes of the pose against the ASTM E2807 text and the libE57 sample.

## Implementation steps

### Group 1 — Parallelizable: yes — each task creates or edits different files

- [x] Task 1. Add the new `GeometryFormat` and `GeometryFeature` values _(java)_ — GeometryFormat, GeometryFeature, GeometryLoader (placeholder arm), tests in GeometryFormatTest/GeometryFeatureTest; checkstyle/PMD/CPD/SpotBugs 0.
  - [x] Task 1.1. `GeometryFormat.java`: add `COLMAP`, `NVM`, `BUNDLER`, `MESHROOM` after `LAS`, each with Javadoc.
    The exhaustive `switch` of `GeometryLoader.create` must still compile: add one arm for the four values that throws
    `LoaderException("Format not supported yet")`; Task 12 replaces it with the real loaders.
  - [x] Task 1.2. `GeometryFeature.java`: add `CAMERAS` (cameras, image poses and observations of an SfM source) and
    `LENS_DISTORTION` (distortion approximated or dropped) at the end, with Javadoc.
  - [x] Task 1.3. Extend `GeometryFormatTest` and `GeometryFeatureTest` (values, order, `valueOf`).
- [x] Task 2. Add the SfM data model _(java)_ — SfMCamera, SfMImage, SfMTrack, SfMImageIterator, SfMTrackIterator; tests SfMCameraTest, SfMImageTest, SfMTrackTest (100% line coverage). Deviation: `SfMImage` and `SfMTrack` are created with a public `Builder` (constructors are private) because Checkstyle `ParameterNumber` allows 7 parameters at most.
  - [x] Task 2.1. `SfMCamera.java` (public final class): `long getId()`, `String getModelName()`, `int getWidth()`,
    `int getHeight()` (0 when unknown), `PinholeCameraIntrinsicParameters getIntrinsics()` (null when not
    representable), `Distortion getDistortion()` (null when none or not representable), `double[] getRawParameters()`,
    `boolean isRepresentable()`. Constructor validates (`IllegalArgumentException` for negative sizes or null name).
    Javadoc states why it exists: `irurueta-geometry` has no record of an image sensor with size and model name.
  - [x] Task 2.2. `SfMImage.java` (public final class): `long getId()`, `String getName()`, `long getCameraId()`,
    `Quaternion getRotation()` (world to camera), `InhomogeneousPoint3D getCenter()`, `int getObservationCount()`,
    `double[] getObservationX()`, `double[] getObservationY()`, `long[] getObservationPointIds()` (-1 when none),
    `PinholeCamera toPinholeCamera(SfMCamera camera)` and `Point2D getObservation(int)`. Javadoc: pose and pixel
    conventions (Task summary), and why it exists (no image record in `irurueta-geometry`).
  - [x] Task 2.3. `SfMTrack.java` (public final class): `long getPointId()`, `double getX()/getY()/getZ()`,
    `int getRed()/getGreen()/getBlue()`, `double getError()` (NaN when unknown), `int getLength()`,
    `long[] getImageIds()`, `int[] getPoint2DIndices()` (-1 when the format has none), `boolean hasCoordinates()`,
    `double[] getObservationX()/getObservationY()`.
  - [x] Task 2.4. `SfMImageIterator.java` and `SfMTrackIterator.java` (public interfaces extending `AutoCloseable`
    with `boolean hasNext()`, `next() throws LoaderException, IOException`, `close() throws IOException`).
  - [x] Task 2.5. `SfMCameraTest`, `SfMImageTest` (including `toPinholeCamera` projecting a known point to the expected
    pixel, with a seeded `UniformRandomizer`), `SfMTrackTest`.
- [x] Task 3. Add `COLMAPCameraModel` _(java)_ — COLMAPCameraModel + COLMAPCameraModelTest (16 tests, ~96% line, ~86% branch). Deviation: `LMSEDistortionEstimator` rejects `BROWN_RADIAL_DISTORTION`, so the radial fit uses `LMSERadialDistortionEstimator`. API: `closestTo`, `isApproximated`, `toParameters`, `unknownCamera`.
  - [x] Task 3.1. `COLMAPCameraModel.java` (package-private enum): the 12 models with `id`, `name`, parameter count;
    `static COLMAPCameraModel fromId(int)` / `fromName(String)` (null when unknown);
    `SfMCamera toCamera(long id, int width, int height, double[] params)` applying the mapping table (unknown models
    and `RAD_TAN_THIN_PRISM_FISHEYE` keep raw parameters); `static COLMAPCameraModel closestTo(SfMCamera)` and
    `double[] toParameters(SfMCamera)` for the writer, which report whether the distortion was approximated (an
    `InverseDistortion` is fitted as `RADIAL` with `LMSEDistortionEstimator` over a 9 × 9 grid of normalised points
    covering the image; a missing distortion gives `PINHOLE`).
  - [x] Task 3.2. `COLMAPCameraModelTest`: for every model, distort a seeded random set of normalised points with
    COLMAP's own equations (written in the test from COLMAP's `models.h`) and with the mapped `Distortion`, and assert
    they match to 1e-9; raw parameters kept for unknown models; round trip `toParameters(toCamera(...))`; fitting of an
    NVM inverse distortion within 0.1 px at the image corner.
- [x] Task 4. Read E57 `images2D` _(java)_ — E57Image, E57Document.getImages(), tests in E57DocumentTest (E57Document 284/286 lines).
  - [x] Task 4.1. `E57Image.java` (package-private record): name, guid, associated scan guid, rotation quaternion,
    translation, representation kind (`PINHOLE`, `SPHERICAL`, `CYLINDRICAL`), width, height, focal length, pixel
    width and height, principal point, raw values.
  - [x] Task 4.2. `E57Document.java`: parse `/images2D` into a `List<E57Image>` (`getImages()`), reusing `readPose`
    and the existing float readers; unknown children are skipped.
  - [x] Task 4.3. `E57DocumentTest`: XML with pinhole, spherical and cylindrical images, without `images2D`, and with
    an empty one (as `E57Writer` writes).

### Group 2 — Parallelizable: yes (one task)

- [x] Task 5. Add `SfMLoader` _(java)_ — SfMLoader + SfMLoaderTest (11 tests, 100% line, full build green, Checkstyle main/test, PMD, CPD, SpotBugs 0, Javadoc OK). Deviation: hooks are `protected abstract List<SfMCamera> readCameras() throws IOException, LoaderException`, `openImages()`/`openTracks()` (same throws); `getImageCount()`/`getPointCount()` are public abstract (throw LockedException, NotReadyException, IOException, LoaderException); `hasImageObservations()`/`hasTracks()` are public abstract without exceptions; `setFile` override clears cached cameras.
  - [x] Task 5.1. `SfMLoader.java` (public abstract, extends `PointCloudLoader`, same four constructors):
    `List<SfMCamera> getCameras()` (unmodifiable, read once and cached), `SfMCamera getCamera(long id)`,
    `long getImageCount()`, `long getPointCount()`, `SfMImageIterator images()`, `SfMTrackIterator tracks()`,
    `boolean hasImageObservations()`, `boolean hasTracks()`, all throwing `LoaderException`/`IOException`, and
    `NotReadyException` when no file is set. Abstract hooks `readCameras()`, `openImages()`, `openTracks()`. Each
    iterator opens its own reader over the file, so it can run while `load()` is not running; the loader is locked
    while an iterator is open and `close()` releases it. Points attribute names as constants `ERROR_ATTRIBUTE =
    "error"`, `TRACK_LENGTH_ATTRIBUTE = "track_length"`. Javadoc: memory rule (cameras in memory, images and tracks
    streamed) and why a local class is needed (`irurueta-geometry` has no SfM reconstruction reader).
  - [x] Task 5.2. `SfMLoaderTest` through `mock(SfMLoader.class, withSettings().useConstructor(...).defaultAnswer(CALLS_REAL_METHODS))`:
    caching of cameras, `getCamera` with unknown id, not ready, locking while an iterator is open, close releases it.

### Group 3 — Parallelizable: yes — each task creates its own classes (Task 10 edits only the E57 classes, Task 11 only the writer base)

- [x] Task 6. Add `COLMAPLoader` _(java)_ — implemented, tests added; full build 7379 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc OK (COLMAPLoader, COLMAPReader, COLMAPStorageMode and their tests).
  - [x] Task 6.1. `COLMAPLoader.java` (extends `SfMLoader`): accepts the model directory or any of its files;
    `getStorageMode()` returns the public enum `COLMAPStorageMode` (`TEXT`, `BINARY`; created here in
    `COLMAPStorageMode.java` with its test, and reused by the writer), detected from the files (binary preferred when
    both exist; `setStorageMode` forces one). `load()` streams `points3D` into points chunks of up to `maxVerticesInChunk` points with colours and the
    `error` and `track_length` attributes, skipping tracks. `images()` streams both files with their observations
    (`hasImageObservations()` true); `tracks()` streams `points3D` (`hasCoordinates()` false).
    `isValidFile()` checks the three files exist and parse their first record.
  - [x] Task 6.2. `COLMAPLoaderTest`: text and binary models written by the test with every camera model, comments
    and blank lines, `-1` point ids, empty tracks, unknown model id, truncated binary and malformed text
    (`LoaderException`), origin handling, chunk splitting, reprojection of every observation exact to 1e-6 px,
    listener progress (Mockito).
- [x] Task 7. Add `NVMLoader` _(java)_ — NVMLoader, NVMLoaderTest (89 tests); full build 7379 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc OK.
  - [x] Task 7.1. `NVMLoader.java` (extends `SfMLoader`): `NVM_V3`, `FixedK`, several models
    (`getModelCount()`, `setModelIndex(int)`), one camera per image (camera id = image id), `InverseDistortion`,
    image sizes from `ImageSize` (`setImageSizeRead(boolean)`), observations converted to top-left pixels when the size
    is known. Points chunks without `error` (`track_length` only); `hasImageObservations()` false; `tracks()` with
    coordinates.
  - [x] Task 7.2. `NVMLoaderTest`: generated files with known geometry (reprojection exact), several models,
    `FixedK`, missing and present images (a small PNG written to `@TempDir`), malformed input.
- [x] Task 8. Add `BundlerLoader` _(java)_
  - [x] Task 8.1. `BundlerLoader.java` (extends `SfMLoader`): `bundle.out` plus `list.txt` found next to it
    (`setImageListFile(File)` overrides; without it images are named `image_<index>`), axis conversion
    `diag(1, -1, -1)`, unregistered cameras (`f = 0`) left out of images, `RadialDistortion(k1, k2)`, image sizes as
    `NVMLoader`, observations with y flipped. _Done: `BundlerLoader`, `SfMLoader.toPointsChunk` and `ImageSize.readNextTo` shared with `NVMLoader`; full build 7379 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc OK._
  - [x] Task 8.2. `BundlerLoaderTest`: generated files with known geometry (reprojection exact), unregistered
    cameras, missing `list.txt`, malformed input. _Done: `BundlerLoaderTest` (84 tests); full build 7379 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc OK._
- [x] Task 9. Add `MeshroomLoader` _(java)_ — implemented, tests added; full build 7379 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc OK.
  - [x] Task 9.1. `MeshroomLoader.java` (extends `SfMLoader`), built on `JsonParser`: one pass over the top-level
    object records the `long` positions of `views`, `intrinsics`, `poses` and `structure` (any order); cameras from
    `intrinsics` (mapping table; numbers or strings), images from `views` joined with `poses` (a map of pose id to
    pose: one entry per image), views without a pose left out; `load()` and `tracks()` stream `structure` from its
    stored position. `hasImageObservations()` false.
  - [x] Task 9.2. `MeshroomLoaderTest`: generated JSON with known geometry for each supported `version` rule, keys in
    different orders, string numbers, missing `structure` (`cameras.sfm`), unknown intrinsic types (raw), malformed
    JSON (`LoaderException` with position).
- [x] Task 10. Make `E57Loader` an `SfMLoader` _(java)_ — implemented (`E57Loader.java`, `E57LoaderTest.java`); full build 7379 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc OK
  - [x] Task 10.1. `E57Loader.java`: extend `SfMLoader`; cameras and images from `E57Document.getImages()` (camera id =
    image index, pinhole intrinsics, raw values for spherical and cylindrical); no tracks (`hasTracks()` false,
    `tracks()` empty); points unchanged.
  - [x] Task 10.2. `E57LoaderTest`: files with images written by the test (extend its E57 builder), pose
    conversion projecting a known point to the expected pixel; existing tests unchanged.

- [x] Task 11. Report `CAMERAS` as lost _(java)_ — done in `GeometryWriter.java` (hook in `runWriting`) and `GeometryWriterTest` (5 tests); full build 7379 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc OK.
  - [x] Task 11.1. `GeometryWriter.java` / `WriterHooks.java`: when the source is an `SfMLoader` with cameras and the
    writer is not a `COLMAPWriter` (a `protected boolean holdsCameras()` returning false, overridden by
    `COLMAPWriter` in Task 13), report `CAMERAS` once per `write()`.
  - [x] Task 11.2. `GeometryWriterTest` (or the closest existing test): reported once, not reported for a plain
    loader, strict mode throws.


### Group 4 — Parallelizable: yes — they edit different files (Task 13 overrides the hook of Task 11)

- [x] Task 12. Detect the new formats _(java)_ — GeometryFormatDetector, GeometryLoader and their tests (build, Checkstyle main/test, PMD, CPD, SpotBugs 0, Javadoc OK).
  - [x] Task 12.1. `GeometryFormatDetector.java`: directories (COLMAP), the six COLMAP file names (before `XYZ`),
    `NVM_V3`, `# Bundle file v0.3`, `.sfm` and the Meshroom JSON head (before JSON v2, with `JsonHeadScanner`).
  - [x] Task 12.2. `GeometryLoader.java`: replace the placeholder arms of Task 1.1 with `COLMAPLoader`, `NVMLoader`,
    `BundlerLoader`, `MeshroomLoader`.
  - [x] Task 12.3. `GeometryFormatDetectorTest`, `GeometryLoaderTest`: each new format, `points3D.txt` and
    `cameras.txt` alone, a plain XYZ `.txt` still `XYZ`, a JSON v2 file still `JSON`.
- [x] Task 13. Add `COLMAPWriter` _(java)_ — COLMAPWriter (+ `COLMAPLoader.readsFile` guard), COLMAPWriterTest (20 tests, COLMAPWriter.Job ~87% instr); full build 7264 tests green, quality 0, Javadoc OK.
  - [x] Task 13.1. `COLMAPWriter.java` (extends `GeometryWriter`): constructor `(SfMLoader source, File directory)`,
    `setStorageMode(COLMAPStorageMode)` (default `BINARY`), `setDefaultImageSize(int, int)`; writes `cameras`,
    `images`, `points3D` (and trivial `rigs`/`frames` only if Task 15 shows they are needed); ids kept or renumbered;
    direct path when `hasImageObservations()`, counting sort on disk otherwise; a source without tracks writes its
    points chunks (origin added back) with empty tracks; reports `LENS_DISTORTION` and the features COLMAP cannot hold
    (`NORMALS`, `EXTRA_ATTRIBUTES` other than `error`/`track_length`, `TRIANGLES`, `NAMES`...). Text numbers written
    with `Double.toString` (round-trip exact). Overrides `holdsCameras()` (Task 11) to return true.
  - [x] Task 13.2. `COLMAPWriterTest`: round trip text and binary from each loader of Group 3 (cameras, poses,
    observations and tracks equal), renumbering, unknown size (`LoaderException`) and default size, strict mode,
    listener (Mockito), temporary files deleted.
### Group 5 — Parallelizable: yes (one task)

- [x] Task 14. Conversion matrix _(java)_ — implemented, tests added in `FormatConversionTest`; full build 7379 tests green, Checkstyle main+test, PMD, CPD, SpotBugs 0, Javadoc OK.
  - [x] Task 14.1. `FormatConversionTest`: rows for COLMAP (text and binary), NVM, Bundler, Meshroom (sources
    written by the test) and a COLMAP column (`COLMAPWriter`), checking the lost features of each cell.

### Group 6 — Parallelizable: no — the fixes of Tasks 15 and 16 can touch the same classes

- [x] Task 15. Real-data verification (scratchpad only, nothing committed) — done; transcript in the session scratchpad (task15-transcript.txt). Fixes found by real data: NVMLoader absolute pixels (COLMAP-exported NVM), BundlerLoader negative focal length, MeshroomLoader rotation (column-major), empty-string `distortionParams`, absolute principal point in a 1.2.12 file, COLMAPLoader tracks keep double coordinates; one unit test each. Meshroom structure and E57 pinhole axes remain manual checks (no public sample).
  - [x] Task 15.1. In the session scratchpad: create a virtual environment and install `pycolmap`; download the COLMAP
    South Building sparse model (or another public COLMAP sample if unavailable), public NVM, Bundler and Meshroom
    (`cameras.sfm` / `sfm.json`) samples. With `pycolmap`, export the South Building model to text, NVM and Bundler
    (`export_NVM`, `export_bundler`), so every format has a file whose counts COLMAP reports. If no public Meshroom
    sample is found, say so in the report and keep the criterion as a manual check.
  - [x] Task 15.2. Load every sample with the loaders (a small Java program in the scratchpad against the built jar):
    camera, image and point counts equal to `pycolmap`'s (and to the counts of the Meshroom JSON read with Python);
    mean reprojection error of the tracks below 1 px; fix Meshroom's rotation and `principalPoint` rules and the E57
    image axes here if the error says so (and add a unit test for each fix).
  - [x] Task 15.3. Write the South Building model and the NVM, Bundler and Meshroom samples to COLMAP text and binary
    with `COLMAPWriter`; read them with `pycolmap.Reconstruction`; compare counts, camera parameters, poses and point
    positions. Add trivial `rigs`/`frames` to the writer only if `pycolmap` needs them.
  - [x] Task 15.4. Record the commands and their output (counts, errors) for the PR description.
- [x] Task 16. Performance, API and quality checks — benchmarks flat at -Xmx200m and linear; API only additions; added Bundler readsFile guard and tests (BundlerLoaderTest, COLMAPLoaderTest, COLMAPWriterTest); 7391 tests green, line 98.62%, branch 94.20%; Checkstyle main/test, PMD, CPD, SpotBugs 0; Javadoc OK.
  - [x] Task 16.1. Benchmark with `-Xmx200m` against `develop`'s E57 loader (unchanged points path) and on generated
    files: a COLMAP binary model over 2 GB (load, `images()`, `tracks()`), an NVM with millions of observations written
    to COLMAP (counting-sort path), tracks in random order. Memory must stay flat and time linear.
  - [x] Task 16.2. `javap -protected` of every public class against `develop`: only additions (`E57Loader`'s new
    superclass included); `git diff develop -- pom.xml` empty.
  - [x] Task 16.3. Full build, Checkstyle (main and test), PMD, CPD, SpotBugs at 0; coverage at or above the
    baseline; delegate test runs to the `iru-gate-runner` agent (`Agent({description: "Run tests for <selector>",
    subagent_type: "iru-gate-runner", prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"<selector>\"}) ..."})`).
  - [x] Task 16.4. `mvn clean test-compile javadoc:javadoc-no-fork javadoc:test-javadoc-no-fork -Dshow=private -P '!extras'`
    without errors.

### Group 7 — Parallelizable: yes (one task)

- [x] Task 17. Documentation — pages: format-sfm (new), format-e57, conversion, whats-new, reference, index, nav; README and CLAUDE.md (7391 tests, 98.62% line, 94.20% branch); docs build and Mermaid validation (2 diagrams) pass
  - [x] Task 17.1. Run `/iru-update-docs`: new page `docs/modules/ROOT/pages/format-sfm.adoc` (COLMAP, NVM, Bundler,
    Meshroom: what is read and written, the `SfMLoader` API with examples, the model mapping table, pose and pixel
    conventions, ids, limits); `format-e57.adoc` (images); `conversion.adoc` (matrix rows and column from Task 14,
    `CAMERAS` and `LENS_DISTORTION`); `whats-new.adoc`; `reference.adoc`; the nav and `index.adoc` lists; any Mermaid
    diagram that lists formats (quote labels, then run the Mermaid validation of `CLAUDE.md` and restore
    `docs/node_modules/.package-lock.json`); `cd docs && npm run build`.
  - [x] Task 17.2. `README.md` and `CLAUDE.md`: format lists; the irurueta dependency table (`PinholeCamera`,
    `PinholeCameraIntrinsicParameters`, `Point2D`, `InhomogeneousPoint3D`, `Quaternion`, the `distortion` classes and
    `LMSEDistortionEstimator`, with the classes that use them); test count and coverage baselines.
  - [x] Task 17.3. Final report: the features missing in `irurueta-geometry` found by this work, so that issues can
    be filed there (spherical and cylindrical camera models for E57; COLMAP `RAD_TAN_THIN_PRISM_FISHEYE`; Meshroom
    `equidistant`, `equidistant_r3` and `3deanamorphic4`), and #56 closed by the PR.
