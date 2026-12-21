# Implementation plan — Point-cloud formats: XYZ/PTS, PCD, E57 and LAS

## Task summary

3D reconstruction, laser scanning and LiDAR produce point clouds. PLY point clouds already load, but the common scanner
and survey formats do not. This plan adds a loader and a writer for each of four formats, using only the JDK
(`javax.xml.stream`, `java.util.zip.CRC32C`):

- **XYZ / PTS / ASC / TXT** (text): `XYZLoader`, `XYZWriter`.
- **PCD** (Point Cloud Library): `PCDLoader` (ASCII, binary and `binary_compressed`), `PCDWriter` (ASCII and binary).
- **LAS 1.0 to 1.4** (ASPRS): `LASLoader` (record formats 0 to 10), `LASWriter`. LAZ is rejected with a clear error.
- **E57** (ASTM E2807): `E57Loader`, `E57Writer`.

It is part of epic #41. #46 (points primitive, extra attributes), on which it depends, is closed.

Decided with the user:
- **All four formats in this plan and one pull request.**
- **Both optional writers are included**: `LASWriter` and `E57Writer`.
- **An origin is subtracted by default.** LAS, E57 and survey text files hold `double` coordinates with large values
  (UTM), and `DataChunk` holds `float`. Each loader subtracts a `double` origin before converting to `float`, and gives
  it in `getOrigin()`. A setter turns it off or fixes the origin. The writers add an origin back.
- **A mesh is written as its vertices, and the new public value `GeometryFeature.TRIANGLES` is reported as lost**
  (`LINES` already exists). Strict mode throws `LostDataException`.
- **Downloads allowed, only to the session scratchpad and never committed**: public samples (libE57 test data, the
  ASPRS and PDAL LAS samples, PCL test data) and the Python readers `laspy`, `pye57` and `pypcd4` from PyPI in a
  virtual environment, as the reference for point counts and bounding boxes. Neither CloudCompare nor PDAL is installed.

Choices made (challenge them during review):
- **No change in `pom.xml`** and no third-party file is committed. Tests generate their files in `@TempDir`.
- **Four `GeometryFormat` values**: `XYZ`, `PCD`, `E57`, `LAS`, added after `USDZ`. PTS, ASC and TXT are flavours of
  `XYZ`, and LAZ is detected as `LAS` so that the loader can give the clear error.
- **Two public abstract bases**, `PointCloudLoader` and `PointCloudWriter`, hold the origin and the shared steps, so
  that the four formats do not duplicate them (CPD stays at 0). They do not start with `Geometry` because they are
  only for point clouds.
- **Automatic origin**: for each axis, 0 when the coordinate of the first point is below 10 000 in magnitude (a `float`
  still resolves about 1 mm there), otherwise that coordinate rounded down to a whole number. Small local clouds keep
  the coordinates of the file, and georeferenced clouds are shifted by whole numbers.
- **A writer uses the origin of its source by default** when the source is a `PointCloudLoader`, so LAS to XYZ keeps the
  global coordinates. `setOrigin` overrides it.
- **Writers stage the data once**, as `PLYWriter` does (a temporary binary v3 file), because the headers of PCD, LAS
  and E57 need the point count and the bounds before the points, and a source is read only once.
- **Attributes are `float` values** (decided in #46). GPS time, 8-byte integers and `double` attributes lose precision.
  This is documented. Attribute names are lower case with underscores (`intensity`, `classification`, `gps_time`...);
  E57 fields without a mapping keep the name of the file.
- **Text columns are detected** from the first lines when they are not set (see the mapping). `.asc`, `.txt` and
  `.csv` are detected as `XYZ` only when their content is a table of numbers, because these extensions are generic.
- **LAS 16-bit colours become 8-bit.** Many files store 0-255 values in the 16-bit fields, so `LASColorDepth.AUTO`
  (default) looks at the first 65 536 points and takes the values as 8-bit when none exceeds 255.
- **`LASWriter` writes LAS 1.2 by default** (record formats 0 to 3, the most compatible) and LAS 1.4 (formats 6 to 8)
  on request or when the data needs it: near infrared, a class above 31, or more than 4 294 967 295 points.
- **`PCDWriter` writes `x y z` as 8-byte fields when the origin is not zero**, otherwise as 4-byte fields. It does not
  write `binary_compressed`. The viewpoint of a PCD file is not applied to the points (PCL does not apply it either).
- **Points whose coordinates are not finite are skipped** when reading (PCD organised clouds use NaN), and E57 points
  whose invalid state is not 0 too.
- **The pose of each E57 scan is applied to the coordinates and normals**, so chunks have no transform. Each scan gives
  its own chunks, named after the scan. `E57Writer` writes one scan with all the points (`NAMES` is lost), so that the
  XML does not grow with the number of chunks.
- **The CRC of every E57 page is verified** (`java.util.zip.CRC32C`, which the JDK accelerates).
- **`Quaternion` of `irurueta-geometry` builds the rotation of an E57 pose** once per scan. The rotation is then applied
  to each point with primitive arithmetic, because `Point3D` objects per point would be too slow in the hot path.

Not in scope: LAZ, LAS waveform packets, LAS extra bytes and coordinate reference systems, writing PCD
`binary_compressed`, E57 images (`images2D`), E57 point grouping and index-based reads, E57 codecs other than bit
packing, text files with a decimal comma, and a compressed LAS or E57 writer.

Source: GitHub issue #51
Base branch: develop
Evidence: screenshot,cli,text; target: pr (screenshots: the written files of Task 20.4 opened in online point-cloud viewers)
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "Sample files from public datasets load (libE57 test data, the ASPRS LAS samples, PCL test data)." | run the four loaders from the scratchpad over the downloaded samples | Task 20 | cli |
| 2 | "Point counts and bounding boxes match the values reported by CloudCompare or PDAL." (reference readers `laspy`, `pye57` and `pypcd4`, as decided; CloudCompare is a manual check) | compare counts and bounding boxes (origin added back) with the reference readers; manual: open the files of Task 20.4 in CloudCompare | Task 20 | cli, screenshot |
| 3 | "XYZ / PTS / ASC / TXT (text): `x y z` plus optional normals, colours and intensity. Configurable column order and separator. Reader and writer." | unit tests `XYZLayoutTest`, `XYZLoaderTest`, `XYZWriterTest` | Task 3, Task 9, Task 13 | text |
| 4 | "PCD (Point Cloud Library): ASCII and binary. `binary_compressed` uses LZF [...] Reader and writer." | unit tests `PCDHeaderTest`, `PCDLzfTest`, `PCDLoaderTest`, `PCDWriterTest` | Task 4, Task 10, Task 14 | text |
| 5 | "E57 [...] The XML section is read with the JDK XML parser. The binary pages carry a CRC." | unit tests `E57PagedReaderTest`, `E57DocumentTest` | Task 6, Task 7 | text |
| 6 | "Read Cartesian and spherical points, colour and intensity, and apply the pose of each scan." | unit tests `E57VectorDecoderTest`, `E57LoaderTest` | Task 12, Task 16 | text |
| 7 | "[E57] Reader first, writer optional." (writer included, as decided) | unit test `E57WriterTest`; written files read by `pye57` | Task 17, Task 20 | text |
| 8 | "LAS 1.2 to 1.4 [...]: point data record formats 0 to 10, including coordinates with scale and offset, intensity, classification and RGB. Reader first, writer optional." (writer included, as decided) | unit tests `LASHeaderTest`, `LASLoaderTest`, `LASWriterTest` | Task 5, Task 11, Task 15 | text |
| 9 | "LAZ (compressed LAS) is not planned [...]. The reader rejects it with a clear error." | unit tests `LASHeaderTest`, `LASLoaderTest`, `GeometryLoaderTest` | Task 5, Task 11, Task 18 | text |
| 10 | "Each format gets a `GeometryFormat` value, a docs page, and conversion matrix entries." | unit tests `GeometryFormatTest`, `GeometryFormatDetectorTest`, `GeometryLoaderTest`, `FormatConversionTest`; `cd docs && npm run build` | Task 1, Task 18, Task 19, Task 22 | text |
| 11 | derived: coordinates with large values keep their precision through the origin | unit tests `PointCloudLoaderTest`, `PointCloudWriterTest` and a round trip of UTM coordinates in each format test | Task 2, Task 8, Task 9, Task 10, Task 11, Task 16 | text |
| 12 | derived: a mesh written to a point-cloud format reports `TRIANGLES` as lost, and the existing writers do not change | unit tests `GeometryFeaturesTest`, `PointCloudWriterTest`, `FormatConversionTest` | Task 1, Task 8, Task 19 | text |
| 13 | derived: very large files are read and written with bounded memory and no quadratic time (project rule) | benchmark with `-Xmx200m` and files over 2 GB | Task 21 | text |
| 14 | derived: the public API only grows and `pom.xml` does not change | `javap -protected` and `git diff` against `develop` | Task 21 | text |

## Current code state

Java 21, Maven, one module, package `com.irurueta.geometry.io`. Main paths are relative to
`src/main/java/com/irurueta/geometry/io/`, and tests to `src/test/java/com/irurueta/geometry/io/`. Quality baselines
are all 0 (5891 tests, 98.70% line and 94.45% branch coverage).

- **Loaders.** `GeometryLoader` (abstract, extends the package-private `AbstractFileLoader`) has the protected
  constructors `()`, `(File)`, `(GeometryLoaderListener)` and `(File, GeometryLoaderListener)`. A loader implements
  `isReady()`, `getGeometryFormat()`, `isValidFile()` and `load()`. The usual `load()` is
  `prepareLoading(); iter = loadReleasingLockOnFailure(() -> new XIterator(this)); iter.setListener(createRestartingIteratorListener());`
  (`OBJLoader.java:973`). The iterator calls `listener.onIteratorFinished(this)` when it has no more chunks.
  `getEffectiveMaxVerticesInChunk()` caps a chunk (default 65535). `createReader` maps the file with
  `MappedFileReaderAndWriter` below `fileSizeLimitToKeepInMemory`.
- **Factory and detection.** `GeometryLoader.create` (`GeometryLoader.java:162`) is an exhaustive `switch` over
  `GeometryFormat`, so a new value does not compile without a case. `GeometryFormatDetector.detect` checks the content
  in order (PLY magic, binary v3, GLB, 3MF, USD, binary v2, JSON, glTF, `STLLoader.isValidFile`,
  `OBJLoader.isValidFile`) and then the extension (`detectByExtension`).
- **Point clouds today.** `PLYLoader` returns chunks with `PrimitiveType.POINTS`, no indices, colours in
  `setColorData` + `setColorComponents`, and each extra scalar as `new VertexAttribute(name, 1, values)`
  (`PLYLoader.java:2861`). `DataChunk` holds `float[]` coordinates and normals, `short[]` colours (0-255), a bounding
  box and a name. `VertexAttribute` is `(name, components, float[] values)`.
- **Writers.** `GeometryWriter` has `runWriting(WritingOperation)` (locks, listener, lost features, `abandonLoading`),
  `reportLost(feature)`, `throwPendingLoss()` and the abstract `write()` and `processTextureFile(Texture, File)`.
  Writers have the constructors `(GeometryLoader, File[, GeometryWriterListener])` and
  `(GeometryLoader, OutputStream[, GeometryWriterListener])`, and open the target with `GeometryOutput`.
  `PLYWriter.stage` (`PLYWriter.java:586`) is the model of the two steps: it reads the source once, calls
  `listener.onChunkAvailable`, `throwPendingLoss()`, `ChunkChecks.check` and `chunk.withTransformApplied()`, stores what
  the format holds in a temporary binary v3 file (`BinaryV3Writer`), and keeps the totals in a `Summary` (counts, the
  union of the attributes of all chunks). The second step writes the header and streams the staged file.
- **Features.** `GeometryFeatures.of(chunk)` (`GeometryFeatures.java:46`) lists the features of a chunk. `POINTS` and
  `LINES` come from the primitive type, and the comment "triangles are held by every format" stops being true. It is
  called by `BinaryWriter:341`, `JsonWriter:443` and `:488`, `OBJWriter:544`, `PLYWriter:643`, `STLWriter:498` and
  `ThreeMFChunkWriter:389`.
- **Readers.** `AbstractFileReaderAndWriter` has `read(byte[], off, len)`, `skip`, `seek(long)`, `getPosition()`,
  `isEndOfStream()`, typed reads with an `EndianType` overload, `readLine()` (UTF-8; LF, CRLF or CR; `null` at the end)
  and `readUntilAnyOfTheseCharactersIsFound`. `TextLines.split` splits on runs of white space. `Util` converts endianness.
- **XML and CRC.** `ThreeMFPackage.newXmlReader(InputStream)` (`ThreeMFPackage.java:210`) creates a hardened
  `XMLStreamReader` (no DTD, no external entities). `ThreeMFXml` is tied to ZIP entries and cannot be reused.
  `java.util.zip.CRC32` is used inline; nothing uses `CRC32C`.
- **Tests and docs.** `GeometryFormatTest` has the `EXPECTED` array of all values. `FormatConversionTest` has the
  enums `Source` and `Target`, the matrix `EXPECTED_LOST` (one row per source, one cell per target, checked by a row
  size test) and generates its sources in `@TempDir`. `conversion.adoc` holds the same matrix by hand. `nav.adoc`,
  `index.adoc`, `reference.adoc`, `whats-new.adoc`, `README.md`, `CHANGELOG.md` and `CLAUDE.md` list the formats.

### Mapping (the specification that Tasks 2 to 19 implement)

**Shared.** Every loader returns chunks with `PrimitiveType.POINTS`, no indices, at most
`getEffectiveMaxVerticesInChunk()` points, and the bounding box of the chunk. Coordinates are computed in `double`, the
origin is subtracted, and the result is cast to `float`. Points that are not finite are skipped. Progress is the
position in the file divided by its length. A loader can be loaded again after its iterator finishes.

| Data | XYZ | PCD | LAS | E57 |
|---|---|---|---|---|
| Coordinates | columns `X Y Z` | fields `x y z` (`F` 4 or 8, `I`, `U`) | `X Y Z` (32-bit integers) × scale + offset | `cartesianX/Y/Z`, or `sphericalRange/Azimuth/Elevation`; pose applied |
| Normals | columns `NORMAL_X/Y/Z` | `normal_x normal_y normal_z` | none (lost when writing) | extension `nor:normalX/Y/Z`, rotated by the pose |
| Colours (`short`, 0-255) | columns `RED GREEN BLUE` | `rgb` (3 components) or `rgba` (4) | RGB of formats 2, 3, 5, 7, 8, 10 (16 to 8 bits) | `colorRed/Green/Blue`, scaled with `colorLimits` |
| Alpha | lost | `rgba` | lost | lost |
| `intensity` attribute | column `INTENSITY` | field `intensity` | intensity (raw, 0 to 65535) | `intensity` (raw) |
| Other attributes | columns with a name in a header line, or `scalar_<n>` | every other field, with `COUNT` components | `LASAttribute` values (below) | other numeric fields, with the name of the file |
| Name | lost | lost | lost | name of the scan when reading; lost when writing |

Lost by the four writers when present: `TRIANGLES`, `LINES`, `NAMES`, `TEXTURE_COORDINATES`,
`SECOND_TEXTURE_COORDINATES`, `MATERIALS`, `MATERIAL_NAMES`, `PBR_MATERIALS`, `TEXTURES`, `TEXTURE_SAMPLING`, and
`FLOAT_COLORS` (written as 8-bit sRGB with `MaterialConverter.toSrgb` when there are no other colours, as in 3MF).
`TRANSFORMS` is never lost: transforms are applied. `POINTS` is never lost. `NORMALS`: lost in LAS. `COLOR_ALPHA`: lost
in XYZ, LAS and E57. `EXTRA_ATTRIBUTES`: lost in XYZ, LAS and E57 for the attributes that the format does not hold.

**XYZ columns** when they are not set, from the number of columns of the first 64 data lines ("whole" means that the
three values are written as whole numbers from 0 to 255 in all those lines):

| Columns | Layout |
|---|---|
| 3 | `x y z` |
| 4 | `x y z intensity` |
| 6 | `x y z r g b` when whole, otherwise `x y z nx ny nz` |
| 7 | `x y z intensity r g b` (PTS) |
| 9 | `x y z r g b nx ny nz` when columns 4 to 6 are whole, otherwise `x y z nx ny nz r g b` |
| 10 | `x y z intensity r g b nx ny nz` |
| other (at least 3) | `x y z`, and each other column is the attribute `scalar_<n>` (n from 0) |

Lines that start with `#` or `//` are comments, and empty lines are skipped. A line with one whole number is a PTS
point count and is skipped. A first line of names (`X,Y,Z,R,G,B`, also after `//`) sets the columns: `x y z`,
`r`/`red`, `g`/`green`, `b`/`blue`, `nx`/`normal_x` (and y, z), `i`/`intensity`, ignoring case; another name is an
attribute with that name. Separators, when not set: any run of spaces, tabs, commas or semicolons. `XYZWriter` writes
the layouts of the table by default, so that its files are detected: normals always have a decimal point.

**PCD header** (versions 0.5 to 0.7): `VERSION`, `FIELDS` (or `COLUMNS`), `SIZE`, `TYPE` (`I`, `U`, `F`), `COUNT`
(1 when missing), `WIDTH`, `HEIGHT`, `VIEWPOINT` (ignored), `POINTS` (`WIDTH × HEIGHT` when missing) and
`DATA ascii|binary|binary_compressed`. Fields named `_` are padding. Binary data is little endian, one record per
point. `binary_compressed` is two 32-bit sizes (compressed, uncompressed) and one LZF block whose content has all the
values of the first field, then all those of the second, and so on. `rgb` with type `F` holds the bits `0x00RRGGBB`;
in ASCII its token is that number as a whole number (current PCL), as a decimal of that number (`4.2108e+06`) or as
the `float` with those bits (below 1): a whole value of 1 or more is the number, anything else is
`Float.floatToRawIntBits`.

**LZF**: a control byte below 32 copies that value plus 1 literal bytes. Otherwise the length is the 3 high bits (plus
the next byte when they are 7) plus 2, the offset is the 5 low bits × 256 plus the next byte, plus 1, and the bytes are
copied from the output that far back. Offsets reach 8192 bytes, so a window is enough to decode in a stream.

**LAS**: header of 227 (1.0 to 1.2), 235 (1.3) or 375 bytes (1.4), little endian, signature `LASF`. Record lengths of
formats 0 to 10: 20, 28, 26, 34, 57, 63, 30, 36, 38, 59, 67; a longer record has extra bytes that are skipped. The
count is the 64-bit one in 1.4 when the 32-bit one is 0. LAZ is known by bit 7 or 6 of the format byte, or by the
extension `.laz`: `LoaderException("LAZ (compressed LAS) is not supported")`. `LASAttribute` and its attribute names:
`INTENSITY` (`intensity`), `RETURN_NUMBER`, `NUMBER_OF_RETURNS`, `CLASSIFICATION` (5 bits in formats 0 to 5, 8 bits in
6 to 10), `SCAN_ANGLE` (degrees: the rank in formats 0 to 5, the value × 0.006 in 6 to 10), `USER_DATA`,
`POINT_SOURCE_ID`, `GPS_TIME`, `NIR`, and off by default `CLASSIFICATION_FLAGS`, `SCANNER_CHANNEL`, `SCAN_DIRECTION`
and `EDGE_OF_FLIGHT_LINE`. The name is the value in lower case.

**E57**: header of 48 bytes: `ASTM-E57`, major (1) and minor (0) as 32-bit, then the physical length of the file, the
physical offset of the XML, the logical length of the XML and the page size (1024) as 64-bit, little endian. Each page
ends with the CRC-32C of its other bytes, stored big endian; logical positions do not count those 4 bytes. The XML root
`e57Root` has `data3D`, a vector of scans with `name`, `guid`, `pose` (`rotation` w x y z, `translation` x y z),
`colorLimits`, `intensityLimits` and `points` (`type="CompressedVector"`, `fileOffset`, `recordCount`) with a
`prototype` whose children are `Float` (`precision` single or double), `Integer` (`minimum`, `maximum`) or
`ScaledInteger` (plus `scale` and `offset`). The binary section starts with a header of 32 bytes (id 1, 7 reserved
bytes, logical length, physical offset of the data, physical offset of the index). A data packet has type 1, a flags
byte, its length minus 1 (16-bit), the number of byte streams (16-bit), their lengths (16-bit each) and the streams,
one per field of the prototype in order. Index packets (type 0) and empty packets (type 2) are skipped. Floats are
stored whole. Integers are packed with the bits needed for `maximum - minimum`, low bits first, as `value - minimum`
(0 bits when both are equal); the bits of a field continue from one packet to the next, and a packet can hold a
different number of values for each field. Spherical to Cartesian: `x = r cos(el) cos(az)`, `y = r cos(el) sin(az)`,
`z = r sin(el)`.

## Implementation steps

Every task is implemented in Java 21 with Javadoc on every member, and JUnit 5 and Mockito tests that follow
`CLAUDE.md` (names `method_whenCondition_expectedResult`, named constants, `SEED`, `@TempDir`). New classes are
package-private and `final` unless stated. Positions, lengths and counts are `long`. No data is kept in the heap in
proportion to the number of points. Run the tests through the `iru-gate-runner` agent (`iru-java-test` with the
selector of the test class). Never commit `build-info.properties`, `.DS_Store` or `.secrets.baseline`.

### Group 1 — Parallelizable: yes — they edit or create different files

- [x] **Task 1. Format values and the `TRIANGLES` feature** _(java)_ -- implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK)
  - [x] Task 1.1. In `GeometryFormat.java` add `XYZ`, `PCD`, `E57` and `LAS` after `USDZ`, with Javadoc. In
    `GeometryLoader.create` add `case XYZ, PCD, E57, LAS -> throw new LoaderException(...)` as a placeholder that
    Task 18 replaces (the detector does not return these values yet). Update `GeometryFormatTest.EXPECTED`.
  - [x] Task 1.2. In `GeometryFeature.java` add `TRIANGLES` at the end ("faces of triangles, which point-cloud formats
    cannot hold"). In `GeometryFeatures.of` add it for a chunk with coordinates whose primitive type is `TRIANGLES`.
  - [x] Task 1.3. Check the seven callers listed in "Current code state": none may report `TRIANGLES` as lost or change
    its output. Fix the `switch` or the set where needed. Update `GeometryFeaturesTest` and the tests that compare whole
    sets of features. `FormatConversionTest` must pass without changing any existing cell.
- [x] **Task 2. `PointCloudLoader`** _(java)_ — implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK)
  - [x] Task 2.1. Create the public abstract class `PointCloudLoader extends GeometryLoader` with the four protected
    constructors of `GeometryLoader` and:
    ```java
    public static final boolean DEFAULT_ORIGIN_SUBTRACTED = true;
    public static final double ORIGIN_THRESHOLD = 10000.0;
    public static final String ATTRIBUTE_INTENSITY = "intensity";
    public boolean isOriginSubtracted();
    public void setOriginSubtracted(boolean originSubtracted) throws LockedException;
    public void setOrigin(double x, double y, double z) throws LockedException; // fixes it; rejects non-finite values
    public void clearOrigin() throws LockedException;                           // back to automatic
    public boolean isOriginFixed();
    public double[] getOrigin();  // a copy; zeros until the first chunk is returned, and when not subtracted
    protected final void resolveOrigin(double firstX, double firstY, double firstZ);
    protected final double originX(); // and originY(), originZ()
    ```
    `resolveOrigin` applies the rule of the Task summary (fixed origin, or automatic by axis, or zeros when not
    subtracted). The same file and settings always give the same origin.
  - [x] Task 2.2. `PointCloudLoaderTest` through `mock(..., withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS))`:
    defaults, each setter, `LockedException` while locked, the threshold by axis (below, equal, above, negative),
    fixed origin, not subtracted, and the copy returned by `getOrigin()`.
- [x] **Task 3. XYZ columns and layout** _(java)_ — implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK)
  - [x] Task 3.1. Create the public enum `XYZColumn`: `X`, `Y`, `Z`, `NORMAL_X`, `NORMAL_Y`, `NORMAL_Z`, `RED`, `GREEN`,
    `BLUE`, `INTENSITY`, `SKIP`.
  - [x] Task 3.2. Create `XYZLayout`: the columns of a file (an `XYZColumn` or an attribute name for each), built from
    explicit columns, from a line of names, or detected from the sample lines with the table of the mapping. It rejects
    a layout without `X`, `Y` and `Z`, with a repeated column, or with only part of the normals or of the colours.
    It also splits a line into tokens with the separators (automatic or a given set of ASCII characters) without
    regular expressions, and says if a line is a comment, a point count or a line of names.
  - [x] Task 3.3. `XYZLayoutTest`: every row of the table, both branches of the rows with "whole", lines of names (case,
    aliases, unknown names, after `//`), each separator and runs of them, comments, point count lines and every rejection.
- [x] **Task 4. PCD header and LZF** _(java)_ — implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK)
  - [x] Task 4.1. — implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK). Create `PCDFormat` (keywords, magic, field names, sizes) and `PCDHeader`: reads the header from an
    `AbstractFileReaderAndWriter` up to the `DATA` line (keeping the position where the data starts) and writes one to
    an `OutputStream`. It holds the fields (name, size, type, count, offset in the record), the record size, `WIDTH`,
    `HEIGHT`, the number of points (`long`) and the kind of data. `LoaderException` for a missing `FIELDS`, lists of
    different lengths, a size that the type does not allow, a negative count or an unknown `DATA`.
  - [x] Task 4.2. — implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK). Create `PCDLzf` with a streaming decoder
    `static void decode(InputStream in, long compressedSize, OutputStream out, long uncompressedSize)` that keeps only
    a window, and fails with `LoaderException` for a reference before the start, a truncated input or a size that does
    not match. Add a package-private `encode` (literal runs plus simple back references) for the tests.
  - [x] Task 4.3. — implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK). `PCDHeaderTest` (versions 0.5 to 0.7, `COLUMNS`, missing `COUNT` and `POINTS`, padding fields,
    comments, every error, write then read) and `PCDLzfTest` (literals, short and long references, overlapping copies,
    a random block of several windows from `SEED`, every error).
- [x] **Task 5. LAS header and record formats** _(java)_ — implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK) (LASAttribute, LASColorDepth, LASVersion, LASFormat, LASHeader, LASHeaderTest)
  - [x] Task 5.1. Create the public enums `LASAttribute` (values and names of the mapping, with `getAttributeName()`),
    `LASColorDepth` (`AUTO`, `BITS_8`, `BITS_16`) and `LASVersion` (`V1_2`, `V1_4`).
  - [x] Task 5.2. Create `LASFormat` (signature, header sizes, record lengths, bit masks, the scan angle factor) and
    `LASHeader`: reads the header of versions 1.0 to 1.4 from an `AbstractFileReaderAndWriter` and writes one of 1.2 or
    1.4 to a `ByteBuffer`. It holds the version, the record format and length, the offset to the points, the number of
    points (`long`, by the rule of the mapping), scales, offsets and bounds. It says if the file is LAZ and what the
    record format has (GPS time, colours, near infrared, the offset of each). `LoaderException` for a wrong signature,
    an unknown version or format, a record shorter than its format, a scale that is 0 or not finite, or points that
    would end after the file.
  - [x] Task 5.3. `LASHeaderTest`: each version and each record format, the 32-bit and 64-bit counts, LAZ by bit 7 and
    by bit 6, extra bytes, every error, and write then read of both versions.
- [x] **Task 6. E57 pages** _(java)_ — implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK)
  - [x] Task 6.1. Create `E57Format` (signature, versions, header and page sizes, packet types, element and attribute
    names of the XML, the namespace of the normals extension).
  - [x] Task 6.2. Create `E57PagedReader` over an `AbstractFileReaderAndWriter`: reads and checks the header of 48
    bytes, converts between physical and logical positions, and reads logical bytes into a `byte[]`, checking the
    CRC-32C of each page once when it is loaded (one page buffer; `LoaderException` with the page number when it does
    not match). It gives an `InputStream` over a logical range for the XML. `LoaderException` for a wrong signature, an
    unsupported major version, a page size that is not a power of two of at least 8, or a file shorter than its header says.
  - [x] Task 6.3. Create `E57PagedOutput` over an `OutputStream`: writes logical bytes, adds the CRC at the end of each
    page, pads the last page with zeros, and gives the logical and physical positions. It has a static method that
    gives the physical length of a logical length.
  - [x] Task 6.4. `E57PagedReaderTest` and `E57PagedOutputTest`: write then read across page limits, the stored CRC of a
    known page, a corrupted byte, position conversions at page limits, every header error, and positions above 2 GB
    with a mocked reader.
- [x] **Task 7. E57 document (XML)** _(java)_ — implemented, tests added; group validated (full suite green; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK)
  - [x] Task 7.1. Move the factory of the hardened reader out of `ThreeMFPackage.newXmlReader` to a new class
    `XmlReaders` (`static XMLStreamReader newReader(InputStream)`), used by 3MF and E57, with `XmlReadersTest`.
  - [x] Task 7.2. Create `E57Field` (name, kind `FLOAT`/`INTEGER`/`SCALED_INTEGER`, double precision, minimum, maximum,
    scale, offset, and the number of bits of a packed value), `E57Scan` (name, guid, pose, colour and intensity limits,
    physical offset of the section, number of records, fields) and `E57Document` with
    `static E57Document read(InputStream xml)`, which keeps only the scans of `data3D` and skips everything else
    (`images2D` too), and `void write(OutputStream)`, which writes the root with one scan, its bounds and limits, an
    empty `images2D` and the declaration of the namespace of the normals when they are written.
    `LoaderException` for malformed XML, a `points` element without `fileOffset`, `recordCount` or `prototype`, an
    integer field of more than 64 bits, or a field of another type (`String`).
  - [x] Task 7.3. `E57DocumentTest`: one and several scans, a pose and no pose, each kind of field, limits, a spherical
    prototype, unknown elements and extensions skipped, every error, external entities rejected, and write then read.

### Group 2 — Parallelizable: yes — each task creates its own classes on top of Group 1

- [x] **Task 8. `PointCloudWriter`** _(java)_ — PointCloudWriter.java, PointCloudWriterTest.java (58 tests); line 99.0%, branch 93.8%; no new Checkstyle/PMD/CPD/SpotBugs findings.
  - [x] Task 8.1. Create the public abstract class `PointCloudWriter extends GeometryWriter` with the four constructors
    of the other writers, the temporary folder setter of `PLYWriter`, a no-op `processTextureFile` and:
    ```java
    public void setOrigin(double x, double y, double z) throws LockedException; // rejects non-finite values
    public void clearOrigin() throws LockedException;
    public boolean isOriginSet();
    public double[] getOrigin(); // the set origin; otherwise that of a PointCloudLoader source after its first chunk, else zeros
    ```
  - [x] Task 8.2. Implement `write()` once in the base, in two steps as `PLYWriter` (inside `runWriting`, with
    `GeometryOutput`, deleting the temporary file and a partly written target file after a failure):
    1. Stage: read the source once. For each chunk call `listener.onChunkAvailable`, `throwPendingLoss()`,
       `ChunkChecks.check`, report the lost features of the mapping (the subclass gives the set of features that it
       holds and the attribute names that it holds), apply the transform, and store coordinates, normals, 8-bit
       colours (from float colours when there are no others) and the held attributes in a temporary binary v3 file. A
       summary keeps the number of points (`long`), the bounds in `double` with the origin added, and the union of
       normals, colours, alpha and attributes of all chunks. All the vertices of a mesh are written, also those that
       no face uses.
    2. Write: the subclass writes its header from the summary, then each staged chunk through
       `protected abstract void writePoints(...)` (missing normals or attributes of a chunk are 0, missing colours are
       white, as `PLYWriter` does), and then its end. `onWriteProgressChange` is called in both steps.
  - [x] Task 8.3. `PointCloudWriterTest` with a small test subclass: origin setters and the default from a
    `PointCloudLoader` source, each lost feature (also in strict mode: `LostDataException`), a mesh (vertices written,
    `TRIANGLES` lost), lines, transforms applied, float colours, the union of several chunks with different data, an
    empty source, the listener calls, cleaning after a failure, and that the output file is not the input.
- [x] **Task 9. `XYZLoader`** _(java)_ — XYZLoader.java, XYZLoaderTest.java (53 tests); line 100%, branch 95.0%; no new quality findings.
  - [x] Task 9.1. Create the public class `XYZLoader extends PointCloudLoader` (constructors as `STLLoader`, with a plain
    `GeometryLoaderListener`; `getGeometryFormat()` returns `XYZ`) with `setColumns(XYZColumn...)` / `getColumns()`
    (`null` is automatic), `setSeparators(String)` / `getSeparators()` (`null` is automatic; ASCII only),
    `setUnitColors(boolean)` (colours from 0 to 1 instead of 0 to 255) and `setExtraAttributesEnabled(boolean)`
    (default true), all with `LockedException`.
  - [x] Task 9.2. `load()` builds the `XYZLayout` from the first 64 data lines and returns an iterator that reads lines
    in a stream and fills chunks as in the mapping. Numbers also accept exponents and a leading `+`. A line with fewer
    columns than the layout, or a value that is not a number, is a `LoaderException` with the line number.
    `isValidFile()` is true when the first 64 data lines (at least one) are numbers with the same number of columns,
    which is at least 3.
  - [x] Task 9.3. Do not use regular expressions or `String.split` for each line. Parse the tokens of the line directly.
  - [x] Task 9.4. `XYZLoaderTest` with generated files: every layout, explicit columns with `SKIP`, each separator, PTS
    with a count line, a line of names with attributes, comments, CRLF and CR, colours from 0 to 1, UTM coordinates
    (origin subtracted, fixed and off; `(double) value + origin` equals the file), points that are not finite, several
    chunks, both readers (mapped and not), loading twice, the listener, every error and `isValidFile`.
- [x] **Task 10. `PCDLoader`** _(java)_ — PCDLoader.java, PCDLoaderTest.java (69 tests); line 99.1%, branch 92.1%; no new quality findings.
  - [x] Task 10.1. Create the public class `PCDLoader extends PointCloudLoader` (as Task 9.1; `getGeometryFormat()`
    returns `PCD`) with `setExtraAttributesEnabled(boolean)` (default true) and a temporary folder setter.
  - [x] Task 10.2. Read the three kinds of data with the mapping. ASCII: one line per point. Binary: blocks of whole
    records decoded from a little endian `ByteBuffer`. `binary_compressed`: decode with `PCDLzf` to a temporary file,
    map it with the same reader classes and read each field at `offset of the field × points + point × size`; delete
    the temporary file when the iterator finishes, when loading is abandoned and on `close()`.
  - [x] Task 10.3. Convert every type and size (`I`, `U`, `F` of 1, 2, 4 and 8 bytes) to coordinates and attributes.
    `x`, `y` and `z` are required with a count of 1. A field with a count above 1 is one attribute with that many components.
  - [x] Task 10.4. `PCDLoaderTest` with generated files: the three kinds of data with the same content, `rgb` as `F`
    and as `U`, `rgba`, the three ASCII forms of `rgb`, normals, intensity, a field with several components, padding,
    8-byte coordinates with a large origin, NaN points skipped, organised clouds (`HEIGHT` above 1), several chunks,
    loading twice, both readers, a truncated file, fewer points than `POINTS`, every error and `isValidFile`.
- [x] **Task 11. `LASLoader`** _(java)_ — LASLoader.java, LASLoaderTest.java (42 tests); line 100%, branch 100%; no new quality findings.
  - [x] Task 11.1. Create the public class `LASLoader extends PointCloudLoader` (as Task 9.1; `getGeometryFormat()`
    returns `LAS`) with `setAttributes(Set<LASAttribute>)` / `getAttributes()` (the default of the mapping; an empty
    set reads none) and `setColorDepth(LASColorDepth)` / `getColorDepth()` (default `AUTO`).
  - [x] Task 11.2. `load()` reads the `LASHeader`, throws the LAZ error, and returns an iterator that reads blocks of
    whole records and decodes them from a little endian `ByteBuffer`, without a system call for each value. Only the
    attributes that are requested and that the record format has are returned. `AUTO` reads the colours of the first
    65 536 points before the first chunk. `isValidFile()` is true for a readable header that is not LAZ.
  - [x] Task 11.3. `LASLoaderTest` with files generated by a test helper (`LASHeader` plus records): each record format
    from 0 to 10 with every attribute, the bit fields of both families, scan angles, scale and offset with UTM
    coordinates (origin subtracted, fixed and off), the three colour depths, extra bytes, versions 1.0 to 1.4, the
    64-bit count, a selection of attributes, several chunks, loading twice, both readers, LAZ rejected with the clear
    message, a truncated file and `isValidFile`.
- [x] **Task 12. E57 compressed vectors** _(java)_ — E57VectorDecoder/Encoder and tests (23 + 11 tests); line 98.6%/100%, branch 92.3%/100%; no new quality findings.
  - [x] Task 12.1. Create `E57VectorDecoder`: given an `E57PagedReader` and an `E57Scan`, it reads the section header
    and then the packets in order, and gives the values of the next records of every field as `double[]` blocks
    (`int read(double[][] values, int max)`). Each field keeps its bits and its decoded values that are not used yet,
    because a packet can hold a different number of values for each field. `LoaderException` for an unknown packet
    type, a packet whose streams do not match the prototype, a section that ends before `recordCount`, or pending
    values of a field above a fixed limit (so that memory stays bounded).
  - [x] Task 12.2. Create `E57VectorEncoder`: writes the section header and data packets of at most 64 KiB to an
    `E57PagedOutput` from blocks of values, for fields of whole bytes (`Float` single and double, `Integer` of 8 and 16
    bits), plus one final index packet. A static method gives the logical length of the section for a number of
    records, so that `E57Writer` knows every position before writing.
  - [x] Task 12.3. `E57VectorDecoderTest` and `E57VectorEncoderTest`: each kind of field, packed integers of 0, 1, 7, 12,
    33 and 64 bits, scaled integers, values that cross packets in the middle of a value, packets with different numbers
    of values for each field, index and empty packets skipped, a section that crosses many pages, every error, and
    encode then decode of random records from `SEED`. Tests build packed packets with a helper of the test.

### Group 3 — Parallelizable: yes — each task creates its own classes

- [x] **Task 13. `XYZWriter`** _(java)_ — implemented, tests added (`XYZWriter.java`, `XYZWriterTest.java`); group validated (6502 tests green; line 99.4%, branch 95.7%; Checkstyle, PMD, CPD, SpotBugs at 0; Javadoc OK).
  - [x] Task 13.1. Create the public class `XYZWriter extends PointCloudWriter` with `setColumns(XYZColumn...)` (`null`
    is the layout of the mapping for the data found), `setSeparator(char)` (default a space; ASCII, not a digit, sign,
    point or letter), `setPointCountHeader(boolean)` (the first line of PTS; default false), `setDecimals(int)` (default
    -1: the shortest text that reads back to the same value) and `setLineSeparator(String)` (default `\n`).
  - [x] Task 13.2. Coordinates are `(double) value + origin`. Colours are whole numbers. Normals and attributes always
    have a decimal point. A column that the data does not have is written as 0 (255 for colours). It holds the
    attribute `intensity` and reports the others as lost. Format numbers as `PLYWriter` does in ASCII, without
    `String.format` for each value.
  - [x] Task 13.3. `XYZWriterTest`: every default layout read back by `XYZLoader` with equal data, explicit columns,
    separators, the PTS header, decimals, UTM coordinates through the origin (LAS-like source and a set origin), lost
    features, a mesh, a stream and a file as targets, and the listener.
- [x] **Task 14. `PCDWriter`** _(java)_ - implemented (PCDStorageMode, PCDWriter, PCDWriterTest); group validated (line 98.4%, branch 93.0%; quality at 0; Javadoc OK)
  - [x] Task 14.1. Create the public enum `PCDStorageMode` (`ASCII`, `BINARY`) and the public class
    `PCDWriter extends PointCloudWriter` with `setStorageMode` / `getStorageMode` (default `BINARY`).
  - [x] Task 14.2. Write a version 0.7 header with `PCDHeader`: `x y z` (`F 4`, or `F 8` when the origin is not zero),
    `normal_x normal_y normal_z`, `rgb` (`F 4`) or `rgba` (`U 4`, when some alpha is not opaque), and each attribute as
    `F 4` with its components in `COUNT` (white space in a name becomes `_`; a name that repeats after that is a
    `LoaderException`). `WIDTH` is the number of points, `HEIGHT` 1 and `VIEWPOINT 0 0 0 1 0 0 0`. ASCII writes `rgb`
    as a whole number.
  - [x] Task 14.3. `PCDWriterTest`: both modes read back by `PCDLoader` with equal data, every combination of normals,
    colours, alpha and attributes, the origin (8-byte fields), lost features, a mesh, names with white space, both
    kinds of target and the listener.
- [x] **Task 15. `LASWriter`** _(java)_ -- implemented, tests added (LASWriter.java, LASWriterTest.java); group validated (line 100%, branch 95.5%; quality at 0; Javadoc OK)
  - [x] Task 15.1. Create the public class `LASWriter extends PointCloudWriter` with `setVersion(LASVersion)` (default
    `V1_2`) and `setScale(double)` (default 0.001; positive and finite).
  - [x] Task 15.2. The record format comes from the data: 1.2 uses 0, 1 (GPS time), 2 (colours) or 3 (both); 1.4 uses
    6, 7 (colours) or 8 (colours and `nir`). With `V1_2`, an attribute `nir`, a class above 31 or more points than
    32 bits hold makes a `LoaderException` that says to use `V1_4`. The offset of the header is the origin, and
    `X = round(value / scale)`; a value outside 32 bits is a `LoaderException` that says to use a larger scale. The
    header has the bounds, the counts by return, "irurueta-geometry-io" and its version (`BuildInfo`) as the generating
    software, and the date of a `java.time.Clock` (package-private setter for the tests). Colours are 8-bit values × 257.
  - [x] Task 15.3. It holds the attributes named as `LASAttribute` (values are rounded and clamped to the range of
    their field) and reports the others, the normals and the alpha as lost.
  - [x] Task 15.4. `LASWriterTest`: each record format read back by `LASLoader` with equal data, both versions, the
    scale, UTM coordinates through the origin, the header values (bounds, counts by return, date), every
    `LoaderException`, lost features, a mesh, both kinds of target and the listener.
- [x] **Task 16. `E57Loader`** _(java)_ — implemented (`E57Loader`, `E57LoaderTest`, 32 tests); group validated (line 92.5%, branch 75.0%; quality at 0; Javadoc OK)
  - [x] Task 16.1. Create the public class `E57Loader extends PointCloudLoader` (as Task 9.1; `getGeometryFormat()`
    returns `E57`) with `setExtraAttributesEnabled(boolean)` (default true) and `setPoseApplied(boolean)` (default true).
  - [x] Task 16.2. `load()` reads the header and the XML (`E57PagedReader`, `E57Document`) and returns an iterator over
    the scans in order. Each scan uses an `E57VectorDecoder` and gives chunks named after the scan, with the mapping:
    Cartesian or spherical coordinates, the invalid state, the pose (a rotation matrix from `Quaternion` of
    `irurueta-geometry`, built once per scan and applied with primitive arithmetic; state the reason in the Javadoc),
    normals, colours scaled with the limits, `intensity` and the other fields as attributes. A scan without points or
    without coordinates is skipped. `isValidFile()` is true when the header and the XML are readable.
  - [x] Task 16.3. `E57LoaderTest` with files built by a test helper (`E57PagedOutput`, `E57Document`,
    `E57VectorEncoder` and packed packets): Cartesian and spherical scans, several scans with different poses, pose not
    applied, invalid points, scaled integer coordinates, colours with limits other than 0 to 255, intensity, extra
    fields, normals, UTM translations (origin), several chunks per scan, loading twice, both readers, a corrupted page
    and every error.

### Group 4 — Parallelizable: yes — they edit different files

- [x] **Task 17. `E57Writer`** _(java)_ — implemented (E57Writer.java, E57WriterTest.java); validated: full suite green, E57Writer 100% lines, GeometryFormatDetector 94% lines, no new quality findings
  - [x] Task 17.1. Create the public class `E57Writer extends PointCloudWriter`. It writes, in order and without
    going back: the header, the section of one scan (`E57VectorEncoder`: `cartesianX/Y/Z` as `Float` single, or double
    when the origin is not zero; `colorRed/Green/Blue` as `Integer` from 0 to 255; `intensity` as `Float` single;
    `nor:normalX/Y/Z` as `Float` single) and the XML (`E57Document`), all through `E57PagedOutput`. The XML is built
    first to know its length. The guid comes from a package-private supplier (random `UUID` by default).
  - [x] Task 17.2. It holds the attribute `intensity` and reports the others, the names and the alpha as lost.
  - [x] Task 17.3. `E57WriterTest`: every combination of colours, intensity and normals read back by `E57Loader` with
    equal data, the origin (double fields and bounds), the header positions, the CRC of every page, lost features, a
    mesh, an empty source, both kinds of target and the listener.
- [x] **Task 18. Detection and factory** _(java)_ — implemented in GeometryFormatDetector, GeometryLoader and their tests; validated: full suite green, E57Writer 100% lines, GeometryFormatDetector 94% lines, no new quality findings
  - [x] Task 18.1. In `GeometryFormatDetector.detect` add, after the PLY check: PCD (the first line starts with
    `# .PCD`, or the first line that is not a comment starts with `VERSION`, `FIELDS` or `COLUMNS`), E57 (`ASTM-E57`)
    and LAS (`LASF`). Add `XYZLoader.isValidFile` as the last content check, after OBJ. In `detectByExtension` add
    `.pcd`, `.e57`, `.las` and `.laz`, and `.xyz`, `.pts`, `.xyzrgb` and `.xyzn` for `XYZ` (`.asc`, `.txt` and `.csv`
    only through the content).
  - [x] Task 18.2. In `GeometryLoader.create` replace the placeholder of Task 1.1 with the four loaders.
  - [x] Task 18.3. Tests in `GeometryFormatDetectorTest` (each magic word, each extension, an ESRI grid `.asc` and a
    text file of words that are not detected, and that OBJ, STL, PLY and JSON files are detected as before) and in
    `GeometryLoaderTest` (`create` for each format, and a `.laz` file that gives the clear error when loaded).

### Group 5 — Parallelizable: yes (one task)

- [x] **Task 19. Conversion matrix** _(java)_ — only `FormatConversionTest` changed (6836 tests in the suite, 98.73% line and 94.57% branch coverage; Checkstyle main/test, PMD, CPD, SpotBugs at 0; Javadoc of main and test sources without errors).
  - [x] Task 19.1. In `FormatConversionTest` add the sources `XYZ`, `PCD`, `LAS` and `E57` (generated in `@TempDir` with
    colours, normals and intensity where the format holds them) and the targets `XYZ`, `PCD_ASCII`, `PCD_BINARY`,
    `LAS` and `E57` at the end, with their cells in `EXPECTED_LOST` as in the mapping, and include them in
    `loadablePairs` and the fixture conversions.
  - [x] Task 19.2. No writer failed with the chunks of the four loaders, so no fix was needed. Check that every existing writer writes the chunks of the four loaders (points with attributes and
    names): fix what fails, with its test.
  - [x] Task 19.3. Round trips binary v3 → each new format → binary v3: equal data except what the mapping says, and
    for a source with UTM coordinates, equal `(double) value + origin`.

### Group 6 — Parallelizable: no — fixes of Tasks 20 and 21 can touch the same classes

- [x] **Task 20. Check with external tools** _(java)_ — everything in the session scratchpad; nothing is committed
  except fixes and their tests. Record versions and results here.
  Results (reference readers: laspy 2.6.1, pye57 0.4.18, pypcd4 1.5.1, numpy 2.0.2, Python 3.9.6; samples: 53 LAS of
  PDAL `test/data/las`, 16 E57 of `libE57Format-test-data`, 130 PCD of `PointCloudLibrary/pcl` `test/` and
  `PointCloudLibrary/data` (36 ascii, 5 binary, 89 binary_compressed); the ASPRS LAS repository holds no sample files, so
  none was used; CloudCompare and PDAL not installed). 196 files: 166 equal in count and bounding box (and intensity
  sum, colours of the first points) to the reference reader, 12 rejected by both, 7 PCD rejected only by `pypcd4`
  (version `.7` in the file, 17 columns in one), 11 rejected only by the loader: 8 E57 files fixed (below), 2 truncated LAS
  (header count above the data in the file: `1.2-with-color-clipped.las`, `permutations/1.2-no-points.las`; clear
  `LoaderException`, `laspy` reads what is there), `no-points.las` was a defect of the check script only. Rejected by both: E57
  `InvalidFileLength`, `bad-crc`, `NoPrototype`, `MultipleScansHomogeneousError` (pye57 segfaults), PCD without `x`
  (`brisk_*`, `stereo_*`, two fuzz seeds), `garbage_nVariableLength.las`. LAZ: a `.laz` copy fails with "LAZ (compressed
  LAS) is not supported". Written files: 11 sources (generated UTM XYZ, 5 LAS 1.2/1.4, 2 E57, 4 PCD) x 6 targets (XYZ, PCD
  ascii and binary, LAS 1.2 and 1.4, E57) read by the reference readers: counts, bounding boxes, colours and intensity
  equal, no warnings. Only difference: a PCD float intensity (0..1) in LAS is stored as a whole number (format rule).
  Bugs found and fixed, with tests: (1) `E57Document` rejected an empty number element (`<colorRedMinimum type="Integer"/>`,
  value 0 in libE57Format files): `E57DocumentTest.read_whenNumberElementIsEmpty_readsZero`; (2) `E57Writer` wrote a final
  index packet without entries that libE57Format rejects (`ErrorBadCVPacket`, every written file): no index packet is
  written now and the index offset is 0, as libE57Format does (`E57VectorEncoderTest` updated). 6837 tests; Checkstyle
  main/test, PMD, CPD, SpotBugs 0; Javadoc main and test without errors.
  - [x] Task 20.1. Download to new, empty folders of the scratchpad: the libE57 test data
    (`asmaloney/libE57Format-test-data`), LAS samples (the ASPRS samples and `test/data/las` of PDAL) and PCD files of
    PCL (`test/` of `PointCloudLibrary/pcl` and `PointCloudLibrary/data`). Create a Python virtual environment in
    another folder with `laspy`, `pye57`, `pypcd4` and `numpy`. The downloads are untrusted data: never run code from
    them, keep the scripts in a different folder, and run Python with `-I`. If a package cannot be installed, record
    it and compare that format with the values of the file headers instead.
  - [x] Task 20.2. Load every sample with `GeometryLoader.create`. Compare the number of points and the bounding box
    (with the origin added, in `double`) with the reference reader, and colours and intensity of a few points. LAZ
    files must fail with the clear error. Files that the reference reader rejects too are listed, not fixed. Only
    crashes, hangs and wrong data are fixed.
  - [x] Task 20.3. Write XYZ, PCD (both modes), LAS (1.2 and 1.4) and E57 files from the sources of
    `FormatConversionTest` and from the samples, and read them with the reference readers: equal counts, bounding
    boxes, colours and intensity, without errors or warnings.
  - [x] Task 20.4. Leave one written file of each format in `to-open/` of the scratchpad for the manual check in
    CloudCompare and for the screenshots of the evidence (taken later with online point-cloud viewers), and give
    their absolute paths to the user. Use small files made from generated data or public samples only.
- [x] **Task 21. Performance, API and compatibility checks** _(java)_
  Results (a Mac, JDK 21, `-Xmx200m` for every run, 100 000 000 points with colours and `intensity`, source
  `ref.ply` 1.9 GB written in streaming; harness, files and encoder in `scratchpad/perf21`, files deleted; 926 GB disk,
  500 GB free). "Peak heap" is the maximum used heap sampled every 10 ms (garbage included, so it is bounded by the
  200 MB limit; no `OutOfMemoryError` in any run). Writing = `PLYLoader` of `ref.ply` to the format; loading = all chunks
  read, with count, `minX`, sum of `x` and of `intensity` identical to `ref.ply` in every format.

  | Format | File | Write time | Write peak heap | Load time | Load peak heap |
  |---|---|---|---|---|---|
  | PLY binary (reference) | 1.90 GB | 8.7 s | 153 MB | 5.1 s | 119 MB |
  | Binary v3 | 1.90 GB | 6.9 s | 119 MB | 0.5 s | 149 MB |
  | XYZ text | 7.25 GB | 31.0 s | 127 MB | 66.4 s | 124 MB |
  | PCD binary | 2.00 GB | 8.5 s | 181 MB | 2.4 s | 153 MB |
  | LAS 1.2 (format 3) | 2.60 GB | 9.1 s | 154 MB | 2.7 s | 163 MB |
  | E57 | 1.91 GB | 9.6 s | 164 MB | 4.4 s | 190 MB |
  | E57, 120 M points | 2.29 GB | 17.8 s | 164 MB | 8.2 s | 189 MB |
  | LAS 1.2, 120 M points | 3.12 GB | 13.8 s | 154 MB | 4.4 s | 163 MB |
  | PCD `binary_compressed` | 2.00 GB | (encoded by a script) | - | 10.0 s | 153 MB |

  Linearity: the same chain with 20 M points (xyz, pcd, las, e57, binary v3) gives write/load 6.7/14.7 s, 1.8/0.6 s,
  2.2/0.7 s, 2.3/1.1 s and 1.5/0.1 s, i.e. 4.5 to 5 times less for 5 times fewer points, and the peak heap is the same
  as at 100 M and 120 M. Every file of 100 M points is over 2 GB except E57 (1.91 GB, the colours take 3 bytes per
  point), so an E57 of 120 M points (2.29 GB) was also written and read, and LAS of 120 M points (3.12 GB). The PCD
  `binary_compressed` file (100 M points, 2 003 380 898 bytes, 2.0 GB of data, over the 1 GB asked) was made by a
  throwaway Java encoder with a real greedy LZF compressor (hash of 3 bytes, window of 8192, 214 million back
  references; the planar layout of fields is built by reading the binary PCD five times); it is decoded by `PCDLoader`
  through its temporary file (set to the scratchpad), deleted afterwards. The loader gives the same count, `minX`, sum
  of `x` and of `intensity` as the PCD binary. Nothing had to be fixed: time is linear and memory is bounded (the text
  XYZ loader is the slowest, 110 MB/s, because of the parsing of each number; it allocates per line but not in
  proportion to the file). 21.2: `javap -protected -constants` of `develop` (compiled with `javac` from `git archive
  develop` in the scratchpad) against `target/classes`: only additions, nothing removed or changed in a public or
  protected type; the only removed type is the package-private `ThreeMFPackage$NoDtdReader`, moved to the package-private
  `XmlReaders`. Added: `GeometryFeature.TRIANGLES`, `GeometryFormat.XYZ/PCD/E57/LAS` (appended, ordinals unchanged), and
  the types `PointCloudLoader`, `PointCloudWriter` (+ protected `Summary`), `XYZLoader`, `XYZWriter`, `XYZColumn`,
  `PCDLoader`, `PCDWriter`, `PCDStorageMode`, `LASLoader`, `LASWriter`, `LASAttribute`, `LASColorDepth`, `LASVersion`,
  `E57Loader`, `E57Writer`. Output of the existing writers: a harness (`Equiv`) loads the 25 fixtures of
  `src/test/java` (obj, ply, stl, usdz/usdc) and writes each with OBJ, PLY (3 modes), STL (ascii, binary), JSON v1 and
  v2, glTF (3 modes), 3MF, USD (A/C, packaged or not) and binary writers (425 combinations); `develop` run twice gives
  identical MD5 (deterministic), and `develop` against the working tree: 425 lines identical (352 outputs byte by byte
  with MD5 and length, 73 errors identical, all from fixtures that the loader or writer rejects in both). 21.3: the
  diff of `pom.xml` and `docs/package.json` is empty and `mvn dependency:tree` is identical.
  - [x] Task 21.1. Check the free disk space. Generate a point cloud of 100 million points with colours and intensity
    (a PLY of the same content as the reference) and, with `-Xmx200m`, measure time, output size and peak heap of
    writing and loading XYZ, PCD binary, LAS and E57 (files over 2 GB), next to PLY binary and binary v3. Also load a
    PCD `binary_compressed` file of at least 1 GB. Time must be linear and memory bounded; fix what is not. Record the
    table here and delete the files.
  - [x] Task 21.2. `javap -protected` against `develop`: nothing removed or changed; list what is added. Output of the
    existing writers from the fixtures equal byte by byte to that of `develop`.
  - [x] Task 21.3. `git diff develop -- pom.xml docs/package.json` is empty and `mvn dependency:tree` is equal.

### Group 7 — Parallelizable: yes (one task)

- [x] **Task 22. Documentation** — pages, conversion tables (equal to `EXPECTED_LOST`), index, reference, whats-new, README, CHANGELOG and CLAUDE.md done; docs build (`npm run build`) and Javadoc of main and test sources without errors; `/iru-update-docs` is run later by the caller (6837 tests, 98.73% line, 94.57% branch)
  - [x] Task 22.1. New pages `format-xyz.adoc`, `format-pcd.adoc`, `format-las.adoc` and `format-e57.adoc` in
    `docs/modules/ROOT/pages/`, with their entries in `nav.adoc`, following `format-ply.adoc`: loading and writing
    examples, what is read (table "Element | Status | Notes"), the origin and precision, attributes and their names,
    limits and what is not supported (LAZ, images of E57, decimal commas...).
  - [x] Task 22.2. `conversion.adoc`: `TRIANGLES` in the list of features, both tables and the rules, equal to
    `EXPECTED_LOST`.
  - [x] Task 22.3. `index.adoc` (formats, detection order, enum values, diagram, links), `reference.adoc` (format table
    and the figures of Task 21), `whats-new.adoc`, `README.md`, `CHANGELOG.md` and `CLAUDE.md` (first line, test and
    coverage figures, and the `Quaternion` use of `E57Loader` in the table of irurueta dependencies).
  - [x] Task 22.4. Run `/iru-update-docs`, then `cd docs && npm run build`, and the Javadoc of main and test sources
    (`mvn clean test-compile javadoc:javadoc-no-fork javadoc:test-javadoc-no-fork -Dshow=private -P '!extras'`)
    without errors.
