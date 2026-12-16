# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- `LoaderOBJ` and `LoaderPLY` can choose the `TriangulatorMethod` used to split polygon faces
  (`setTriangulatorMethod`, default `VAN_GOGH_TRIANGULATOR`), including `AUTOMATIC_TRIANGULATOR`, which picks a method
  per face.
- Triangulation can be turned off (`setTriangulationEnabled(false)`): polygon faces are then skipped, or the load fails
  when `continueIfTriangulationError` is `false`.
- `getSkippedFaces()` on `LoaderOBJ` and `LoaderPLY` reports the polygon faces skipped by the last load.
- `LoaderPLY` has `continueIfTriangulationError`, with the same semantics as `LoaderOBJ`.

### Changed

- `LoaderOBJ.setContinueIfTriangulationError` now throws `LockedException` while loading (source-incompatible, like
  the other setters).
- The OBJ triangle order for polygon faces is now deterministic.

- Updated `irurueta-geometry` to 1.7.0-SNAPSHOT and `irurueta-statistics` (test scope) to 1.4.2.
- Quality: Checkstyle, PMD, CPD and SpotBugs now report no findings on `src/main`. Duplicated code in the loaders and
  writers was removed and the static-analysis plugins use the project configuration from the command line. There is no
  public API change.
- Internal code and test conventions were unified (member order, `final var`, `switch` expressions, Javadoc, Mockito and
  named constants in tests, test naming). Checkstyle now checks most of them on main and test sources (report-only).
  There is no public API change.

### Fixed

- PLY polygon faces could overflow a chunk when `allowDuplicateVerticesInChunk` is on.
- `MeshWriterListener.onTextureDataProcessed` now receives the texture width. Before, it received the texture identifier
  instead.
- Text is now decoded as UTF-8 by both file readers (`FileReaderAndWriter` and `MappedFileReaderAndWriter`), so non-ASCII
  text in OBJ material names and similar fields is no longer corrupted. Other encodings are not supported.
- PLY files with Windows (CRLF) line endings load correctly. Before, files under the in-memory size limit failed with
  `LoaderException`, and binary data after a CRLF header was read one byte off in larger ones.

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
