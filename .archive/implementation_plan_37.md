# Implementation plan — Choose the triangulator when loading files

## Task summary

`LoaderOBJ` and `LoaderPLY` split faces with more than 3 vertices into triangles, always with ear clipping
(`Triangulator3D.create()`, Van Gogh). This plan lets the user:

1. choose the `TriangulatorMethod` used for those faces;
2. use automatic selection per face, which irurueta-geometry#109 now provides as
   `TriangulatorMethod.AUTOMATIC_TRIANGULATOR`;
3. turn triangulation off. Polygon faces are then skipped and the rest of the file loads, or the load fails when
   `continueIfTriangulationError` is `false`.

`DataChunk` stays triangle-only. The default behaviour does not change: triangulation stays on with
`VAN_GOGH_TRIANGULATOR`.

The issue also lists fixes in the same code: make OBJ triangle order deterministic, make PLY handle errors like OBJ, add
the lock check to OBJ's setter, and fix the PLY chunk capacity check after triangulation.

Decided with the user:
- **Option API**: `setTriangulationEnabled(boolean)` plus `setTriangulatorMethod(TriangulatorMethod)` on each loader.
  Automatic mode is `AUTOMATIC_TRIANGULATOR`, so there is no new enum.
- **Point-cloud methods** (`CONVEX_HULL_TRIANGULATOR`, `ALPHA_SHAPE_TRIANGULATOR`, `COCONE_TRIANGULATOR`) are accepted.
  Through the `Polygon3D` overload, irurueta-geometry sends them to constrained Delaunay. The Javadoc says so.
- **Location**: the options go in `LoaderOBJ` and `LoaderPLY`, like `maxVerticesInChunk` today. `Loader` is unchanged.
- **Skipped faces**: each loader gets a `getSkippedFaces()` counter, reset by `load()`.

Choices made (challenge them during review):
- **A package-private `FaceTriangulator` is shared by both loaders.** It builds the `Polygon3D` from the face vertices,
  calls `Triangulator3D.triangulate(Polygon3D, List<int[]>)` (the overload added by irurueta-geometry#109, which keeps
  the face boundary and returns indices), and returns the indices. Both loaders use it, so the code is written once
  (no CPD) and the triangulation behaviour is tested in one class for every `TriangulatorMethod`. It wraps the
  geometry triangulator; it does not reimplement it.
- **One triangulator per load.** `FaceTriangulator` is created in each iterator's constructor from the loader's method.
  This is safe because the setters are locked while loading. Today a triangulator is created for every face.
- **Adding `throws LockedException` to `LoaderOBJ.setContinueIfTriangulationError` is source-incompatible**, because
  `LockedException` is a checked exception. The issue asks for it and every other setter already declares it, so it is
  done. It is listed under "Changed" in `CHANGELOG.md`.
- **`TriangulatorMethod` (a geometry type) appears in the new public API.** Users have to name the method, and the issue
  allows this one type.
- **Benchmark**: a temporary measurement that is not committed (see Task 7), so no timing-dependent test is added. The
  numbers go to the PR description.
- **The `irurueta-geometry` version string does not change** (`1.7.0-SNAPSHOT`). The build is run once with `-U` to get
  the snapshot with irurueta-geometry#109 (`1.7.0-20261216.154402-52` or newer).

Source: GitHub issue #37
Base branch: develop
Evidence: text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "`LoaderOBJ` and `LoaderPLY` let the user set the triangulator method. The default stays `VAN_GOGH_TRIANGULATOR`, so current output is unchanged." | unit tests `LoaderOBJTest`, `LoaderPLYTest` (defaults, setters); existing load tests unchanged and green | Task 2, Task 3, Task 5 | text |
| 2 | "Setting the method while loading throws `LockedException`. Methods that do not fit faces are rejected or mapped as documented." | unit tests `set*_whenLocked_throwsLockedException`; `FaceTriangulatorTest` for point-cloud methods | Task 1, Task 2, Task 3 | text |
| 3 | "With every supported method, concave faces keep their boundary (no triangle outside the face). Tested with concave OBJ and PLY faces, e.g. L-shaped and star-shaped polygons." | `FaceTriangulatorTest` parameterized over every `TriangulatorMethod` (sum of triangle areas equals the polygon area); loader tests with an L-shaped face | Task 1, Task 2, Task 3 | text |
| 4 | "OBJ triangle order is deterministic (no `HashSet` of arrays)." | unit test in `LoaderOBJTest` asserting the exact index order | Task 2 | text |
| 5 | "PLY has `continueIfTriangulationError` with the same semantics as OBJ. OBJ's setter respects the lock." | unit tests in `LoaderPLYTest`, `LoaderIteratorPLYTest`, `LoaderOBJTest` | Task 2, Task 3 | text |
| 6 | "The PLY chunk-capacity check accounts for `3 * (n - 2)` indices after triangulation." | unit test in `LoaderIteratorPLYTest` with `allowDuplicateVerticesInChunk = true` and a polygon that fits as `n` vertices but not as `3 * (n - 2)` | Task 3 | text |
| 7 | "An automatic mode picks a method per face (triangle, quad, convex, concave) with a fallback on failure. Tests cover each branch, and a benchmark result is in the PR." | `FaceTriangulatorTest` (triangle, convex/concave quad, convex/concave n > 4, degenerate face); loader tests with `AUTOMATIC_TRIANGULATOR`; benchmark | Task 1, Task 2, Task 3, Task 7 | text |
| 8 | "With triangulation disabled, polygon faces are skipped and the rest of the file loads when `continueIfTriangulationError` is `true`, and the load fails with `LoaderException` when it is `false`. Tested on OBJ and PLY files that mix triangles and polygons. `DataChunk` is unchanged." | unit tests in `LoaderOBJTest`, `LoaderIteratorPLYTest` (ASCII and binary); `getSkippedFaces()` checked | Task 2, Task 3 | text |
| 9 | "Tests follow the project conventions (Mockito for listeners, `@TempDir`, seeded randomisers). Coverage and the quality baselines (Checkstyle, PMD, CPD, SpotBugs = 0) are kept." | group validation (tests, JaCoCo, Checkstyle main/test, PMD, CPD, SpotBugs) | Task 1, Task 2, Task 3, Task 6 | text |
| 10 | "Docs updated: `format-obj.adoc` and `format-ply.adoc` (triangulation options, which methods suit faces, OpenGL ES note), and `whats-new.adoc`." | `/iru-update-docs`, `cd docs && npm run build` | Task 5 | none |
| 11 | "`javap -protected` diff against `develop` reviewed. Every public API addition is deliberate and listed in the PR." | `javap -protected` on `LoaderOBJ` and `LoaderPLY` against `develop` | Task 6 | text |
| 12 | "`pom.xml` uses an `irurueta-geometry` version that includes albertoirurueta/irurueta-geometry#109, and the `CLAUDE.md` dependency table lists the new types used." | `mvn -U` build resolves snapshot ≥ `20261216.154402-52`; `CLAUDE.md` table review | Task 0, Task 4 | text |
| 13 | derived: skipped polygon faces are reported through `getSkippedFaces()` on each loader, reset on each `load()`. | unit tests in `LoaderOBJTest`, `LoaderPLYTest`/`LoaderIteratorPLYTest` | Task 2, Task 3 | text |

## Current code state

- **Dependency**: `pom.xml` declares `irurueta-geometry` `1.7.0-SNAPSHOT`. The snapshot built after irurueta-geometry#109
  was closed (`1.7.0-20261216.154402-52`) adds:
  - `Triangulator3D.triangulate(Polygon3D polygon, List<int[]> indices)`. It keeps the boundary for every method. The
    indices list is cleared first, gets one `int[3]` per triangle in output order, and indexes `polygon.getVertices()`.
  - `TriangulatorMethod.AUTOMATIC_TRIANGULATOR` (`AutomaticTriangulator3D`):
    - 3 vertices: the triangle itself;
    - 4 vertices: the diagonal that maximises the smallest angle;
    - convex polygon: Delaunay;
    - concave polygon: constrained Delaunay;
    - fallback: Van Gogh.
  - `Polygon3D.isConvex()`, and `Triangle3D.getSmallestAngle()` / `getAspectRatio()`.
  - `new Polygon3D(List<Point3D>)` throws the checked `NotEnoughVerticesException`. It cannot happen for faces with
    `n > 3`.
- **`LoaderOBJ`** (`src/main/java/com/irurueta/geometry/io/LoaderOBJ.java`):
  - Options (`maxVerticesInChunk`, `allowDuplicateVerticesInChunk`, `maxStreamPositions`) are fields with setters that
    throw `LockedException` while loading.
  - `continueIfTriangulationError` (default `DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR = true`) is set in each of the 12
    constructors. Its setter (~line 665) has no lock check.
  - `load()` (~735) calls `prepareLoading()` and creates `LoaderIteratorOBJ(this)`.
  - In `LoaderIteratorOBJ.next()` (~1345–1370), a face with more than 3 tokens is rejected with `LoaderException` when
    `3 * (n - 2) > maxVerticesInChunk`. Otherwise `buildTriangulatedIndices(List<VertexOBJ>)` (~1813) runs:
    - It creates `Triangulator3D.create()` for every face.
    - It calls the list overload, which treats the vertices as an unordered point set for non-ear-clipping methods.
    - It returns a `HashSet<String[]>`, so the triangle order changes between runs.
  - A `TriangulatorException` is skipped, or rethrown as `LoaderException` when `continueIfTriangulationError` is
    `false`.
- **`LoaderPLY`** (`src/main/java/com/irurueta/geometry/io/LoaderPLY.java`):
  - It has the same option pattern and no `continueIfTriangulationError`.
  - In `LoaderIteratorPLY.next()` (~1619–1710), the list length (`listElems`) is read. `needsTriangulation` is set when
    it is greater than 3.
  - Two capacity checks use `listElems`: `listElems > maxVerticesInChunk` throws `LoaderException`, and
    `verticesInChunk + listElems > maxVerticesInChunk` seeks back to `faceStreamPos` and ends the chunk. Both run
    *before* the list values are read.
  - Then the list values are read and the polygon vertices are fetched. `buildTriangulatedIndices(List<Point3D>,
    long[])` (~1842) runs and replaces `listIndices` with `3 * (n - 2)` indices.
  - A `TriangulatorException` always skips the face: it seeks to `currentStreamPosition` and runs `continue`.
  - **Bug**: with `allowDuplicateVerticesInChunk = true`, each of the `3 * (n - 2)` indices adds a new vertex
    (`addNewVertexDataToChunk`). The coordinate, color and normal arrays are sized `maxVerticesInChunk` and do not grow
    (only the index arrays do, in `increaseIndicesArraySize`), so a polygon that passed the `listElems` check can
    overflow them.
- **Tests**:
  - `LoaderOBJTest` writes small OBJ files with `writeObj(...)` into `@TempDir`. It already has
    `next_whenPolygonFaces_triangulatesThem`, `next_whenQuadWithTextureAndNormals_triangulatesPreservingIndices`,
    `next_whenDegeneratePolygonAndContinue_skipsPolygon` and `next_whenDegeneratePolygonAndNotContinue_throwsLoaderException`.
  - `LoaderIteratorPLYTest` builds ASCII and binary PLY files with `PLYTestFileBuilder` (parameterized on `format`) and
    has `next_whenFaceIsQuad_triangulatesFace` and `next_whenFaceIsPentagon_triangulatesFace`.
  - `LoaderPLYTest` covers the PLY setters.
  - Fixtures with polygon faces, for the benchmark: `camera.obj` (3,111 of 3,699 faces), `M1112.obj` (2,162) and
    `potro.obj` (1,784), all in `src/test/java/com/irurueta/geometry/io/`.
- **Docs**:
  - `docs/modules/ROOT/pages/format-obj.adoc`, "Notes" section: polygon faces are triangulated, and
    `continueIfTriangulationError` is described.
  - `format-ply.adoc` does not mention triangulation.
  - `whats-new.adoc` and `CHANGELOG.md` (`[Unreleased]`) take release notes.
- **`CLAUDE.md`**: the irurueta dependencies table lists the main-code use of `irurueta-geometry` as `Point3D`,
  `InhomogeneousPoint3D`, `Triangle3D`, `Triangulator3D`, `TriangulatorException`.

## Implementation steps

### Group 0 — Dependency refresh

Parallelizable: yes

- [x] Task 0. Resolve the `irurueta-geometry` snapshot that contains irurueta-geometry#109 _(java)_
  - [x] Task 0.1. Run `export JAVA_HOME=$(/usr/libexec/java_home -v 21); mvn -U -q dependency:resolve -P '!extras'`.
    Check that `~/.m2/repository/com/irurueta/irurueta-geometry/1.7.0-SNAPSHOT/` resolves to
    `1.7.0-20261216.154402-52` or newer, and that `Triangulator3D` has
    `triangulate(Polygon3D, List<int[]>)` (`javap -cp <jar> com.irurueta.geometry.Triangulator3D`). No `pom.xml` change.

### Group 1 — Shared face triangulator

Parallelizable: yes

- [x] Task 1. Add package-private `FaceTriangulator` _(java)_ — FaceTriangulatorTest (57 tests; 100% line, 100% branch); full suite 1583 tests green; Checkstyle main/test, PMD, CPD, SpotBugs = 0. Guard added: an empty triangulation throws TriangulatorException (Van Gogh returns no triangles for 3 colinear vertices, irurueta-geometry#111). It first compared the area with an absolute 1e-9, which was replaced after review because it depended on model units.
  - [x] Task 1.1. Create `src/main/java/com/irurueta/geometry/io/FaceTriangulator.java`, a package-private `final`
    class with a license header and Javadoc. Its Javadoc states the reason it exists: it adapts the face vertices of a
    loader to `Triangulator3D.triangulate(Polygon3D, List<int[]>)`, so both loaders keep the face boundary and share
    one implementation. It does not reimplement triangulation.
    ```java
    final class FaceTriangulator {
        FaceTriangulator(final TriangulatorMethod method) {
            // Triangulator3D.create(method), kept for the whole load
        }

        TriangulatorMethod getMethod() { ... }

        /**
         * @return one int[3] per triangle, in output order, indexing the provided vertices.
         * @throws TriangulatorException if the face is degenerate, has fewer than 3 vertices or contains null.
         */
        List<int[]> triangulate(final List<Point3D> vertices) throws TriangulatorException {
            // new Polygon3D(vertices); NotEnoughVerticesException -> TriangulatorException(e)
            // triangulator.triangulate(polygon, indices); return indices
        }
    }
    ```
    - A `null` method in the constructor throws `IllegalArgumentException`.
    - `vertices` with a `null` element throws `TriangulatorException`. OBJ's current
      `v.getVertex() == null` check moves here.
  - [x] Task 1.2. Create `src/test/java/com/irurueta/geometry/io/FaceTriangulatorTest.java` (JUnit 5, Javadoc on
    every member, names like `triangulate_whenConcaveFace_preservesBoundary`). Use `@ParameterizedTest` +
    `@EnumSource(TriangulatorMethod.class)` where it applies.
    - For every method, an L-shaped hexagon and a star-shaped decagon (concave, planar) return `n - 2` triangles. The
      sum of `Triangle3D.area` of the indexed triangles equals the polygon area. Use the polygon area from
      `Polygon3D#getArea()`, or a literal expected constant.
    - Every index is in range, and every polygon edge appears in some triangle.
    - Branches of `AUTOMATIC_TRIANGULATOR`: a triangle (one triangle `{0, 1, 2}`), a convex quad, a concave quad
      (the diagonal goes through the reflex vertex), a convex hexagon and a concave hexagon.
    - On a long, thin convex polygon, the smallest angle of the `DELAUNAY_TRIANGULATOR` (or
      `AUTOMATIC_TRIANGULATOR`) result is ≥ that of the `VAN_GOGH_TRIANGULATOR` result
      (`Triangle3D#getSmallestAngle`).
    - Degenerate faces (colinear vertices, a `null` vertex, fewer than 3 vertices) throw `TriangulatorException` for
      every method.
    - The constructor rejects `null`, and `getMethod()` returns the method it was given.
    - Polygon data stays literal in array initialisers. Counts and expected values are named `private static final`
      constants.
  - [x] Task 1.3. Run `FaceTriangulatorTest` through the `iru-gate-runner` agent
    (`Skill({skill: "iru-java-test", args: "FaceTriangulatorTest"})`).

### Group 2 — Loaders

Parallelizable: yes — Task 2 and Task 3 edit different source and test files (`LoaderOBJ`/`LoaderOBJTest` vs.
`LoaderPLY`/`LoaderPLYTest`/`LoaderIteratorPLYTest`) and both only use `FaceTriangulator` from Group 1.

- [x] Task 2. Triangulation options in `LoaderOBJ` _(java)_ — LoaderOBJTest (161 tests; LoaderOBJ 100% line/100% branch, LoaderIteratorOBJ 95.5%/85.2%); Checkstyle main/test, PMD, CPD, SpotBugs = 0.
  - [x] Task 2.1. In `LoaderOBJ.java`, add public constants, fields and accessors, following the existing option
    pattern (Javadoc on each, setters lock-checked):
    ```java
    public static final boolean DEFAULT_TRIANGULATION_ENABLED = true;
    public static final TriangulatorMethod DEFAULT_TRIANGULATOR_METHOD =
            Triangulator3D.DEFAULT_TRIANGULATOR_METHOD;

    public boolean isTriangulationEnabled()
    public void setTriangulationEnabled(final boolean triangulationEnabled) throws LockedException
    public TriangulatorMethod getTriangulatorMethod()
    // null -> IllegalArgumentException
    public void setTriangulatorMethod(final TriangulatorMethod triangulatorMethod) throws LockedException
    // polygon faces skipped by the last load()
    public long getSkippedFaces()
    ```
    - Initialise the new fields the way `continueIfTriangulationError` is initialised today, or with field
      initialisers if that keeps the 12 constructors free of repetition.
    - The `setTriangulatorMethod` Javadoc lists every `TriangulatorMethod` and says that the point-cloud methods
      (`CONVEX_HULL_TRIANGULATOR`, `ALPHA_SHAPE_TRIANGULATOR`, `COCONE_TRIANGULATOR`) behave like
      `CONSTRAINED_DELAUNAY_TRIANGULATOR` for faces.
    - `load()` resets `skippedFaces` to 0 before creating the iterator.
  - [x] Task 2.2. Add `throws LockedException` and the `isLocked()` check to `setContinueIfTriangulationError`, and fix
    the "ture" typo in its Javadoc. Update its Javadoc and `isContinueIfTriangulationError`'s so they also cover faces
    skipped because triangulation is disabled.
  - [x] Task 2.3. In `LoaderIteratorOBJ`:
    - Create a `FaceTriangulator` field in the constructor when `loader.triangulationEnabled` is set.
    - In `next()`, for a face with more than 3 tokens:
      - **disabled**: if `continueIfTriangulationError` is `true`, increment `loader.skippedFaces` and go to the next
        face (keep `currentStreamPosition` updated, and do not run the `3 * (n - 2)` chunk check); otherwise throw
        `LoaderException`;
      - **enabled**: keep the `3 * (n - 2) > maxVerticesInChunk` check, then triangulate. On `TriangulatorException`,
        increment `skippedFaces` when continuing, or throw `LoaderException(e)` as today.
    - Rewrite `buildTriangulatedIndices` to:
      - return `List<String[]>` (an `ArrayList`, in triangle output order);
      - use `faceTriangulator.triangulate(points)`;
      - keep building the `v/vt/vn` strings from the indexed `VertexOBJ`.
    - `valuesSet` becomes an ordered `List<String[]>`. Remove `Triangulator3D.create()`.
  - [x] Task 2.4. Add tests to `LoaderOBJTest`:
    - defaults (`isTriangulationEnabled()` true, `getTriangulatorMethod()` `VAN_GOGH_TRIANGULATOR`,
      `getSkippedFaces()` 0);
    - each setter stores its value;
    - `setTriangulatorMethod(null)` throws `IllegalArgumentException`;
    - `setTriangulationEnabled`, `setTriangulatorMethod` and `setContinueIfTriangulationError` throw `LockedException`
      while loading (use the existing locked-loader pattern, e.g. a Mockito listener with `doAnswer`);
    - an L-shaped face loaded with each `TriangulatorMethod` (`@EnumSource`) gives 4 triangles whose indices only
      use the face's vertices, and the area check passes;
    - a quad and a pentagon load with an exact, stable index order (two loads give equal arrays, compared against a
      literal expected array);
    - triangulation disabled with a mixed file (triangles + quad + pentagon): only the triangle indices are in the
      chunk, and `getSkippedFaces()` is 2;
    - triangulation disabled with `continueIfTriangulationError` false: `next()` throws `LoaderException`;
    - a degenerate polygon that is skipped increments `getSkippedFaces()`;
    - `AUTOMATIC_TRIANGULATOR` on a file with a triangle, a quad and a concave hexagon loads all faces.

    Update existing tests whose expectations relied on `HashSet` order, if any.
  - [x] Task 2.5. Run `LoaderOBJTest` through the `iru-gate-runner` agent
    (`Skill({skill: "iru-java-test", args: "LoaderOBJTest"})`).
- [x] Task 3. Triangulation options and capacity fix in `LoaderPLY` _(java)_ — LoaderPLYTest + LoaderIteratorPLYTest (LoaderPLY 96.2%/88.4%, LoaderIteratorPLY 96.9%/92.5%); Checkstyle main/test, PMD, CPD, SpotBugs = 0. Full suite 1652 tests green, project 98.2% line / 89.1% branch.
  - [x] Task 3.1. In `LoaderPLY.java`, add the same public API as Task 2.1 (`DEFAULT_TRIANGULATION_ENABLED`,
    `DEFAULT_TRIANGULATOR_METHOD`, `isTriangulationEnabled`/`setTriangulationEnabled`,
    `getTriangulatorMethod`/`setTriangulatorMethod`, `getSkippedFaces`), plus:
    ```java
    public static final boolean DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR = true;
    public boolean isContinueIfTriangulationError()
    public void setContinueIfTriangulationError(final boolean continueIfTriangulationError)
            throws LockedException
    ```
    Same Javadoc as in `LoaderOBJ`. `load()` resets `skippedFaces`.
  - [x] Task 3.2. In `LoaderIteratorPLY`, create a `FaceTriangulator` in the constructor when triangulation is enabled.
    In `next()`:
    - **Triangulation disabled and `listElems > 3`**: read and discard the list values so the stream moves past the
      face (needed in binary mode). Then either increment `loader.skippedFaces` and continue, or throw
      `LoaderException` when `continueIfTriangulationError` is false. Do not apply the chunk capacity checks to a face
      that is skipped.
    - **Capacity**: compute the number of vertices the face can add:
      `required = (needsTriangulation && loader.allowDuplicateVerticesInChunk) ? 3 * (listElems - 2) : listElems`.
      Use `required` in both the "never fits" (`LoaderException`) and the "no room left" (seek back, end the chunk)
      checks. Without duplicates, at most `listElems` distinct vertices are added, so the current check stays
      correct.
    - **`TriangulatorException`**: when `continueIfTriangulationError` is true, increment `skippedFaces` and skip the
      face as today; otherwise throw `LoaderException(e)`.
    - `buildTriangulatedIndices` uses `faceTriangulator.triangulate(polygonVertices)` and maps the indices to PLY
      indices in triangle order. Remove `Triangulator3D.create()`.
  - [x] Task 3.3. Add tests to `LoaderPLYTest`: defaults, setters, `setTriangulatorMethod(null)` →
    `IllegalArgumentException`, and the three new setters throw `LockedException` while loading.
  - [x] Task 3.4. Add tests to `LoaderIteratorPLYTest`, parameterized on ASCII and binary formats like the existing
    ones:
    - an L-shaped face with each `TriangulatorMethod` (4 triangles, area check);
    - triangulation disabled with a mixed file (triangle + quad + pentagon): only the triangle is loaded, the next
      element is read correctly (proving the stream moved past the skipped face), and `getSkippedFaces()` is 2;
    - triangulation disabled with `continueIfTriangulationError` false → `LoaderException`;
    - a degenerate polygon with `continueIfTriangulationError` true is skipped and counted, and with false →
      `LoaderException`;
    - `allowDuplicateVerticesInChunk = true` with a pentagon and `maxVerticesInChunk` 6 (fits 5 vertices, not 9):
      no `ArrayIndexOutOfBoundsException`, and the face fails with `LoaderException` ("never fits");
    - a second case where the pentagon starts a new chunk instead of overflowing the current one.
  - [x] Task 3.5. Run `LoaderPLYTest` and `LoaderIteratorPLYTest` through the `iru-gate-runner` agent
    (`Skill({skill: "iru-java-test", args: "LoaderPLYTest,LoaderIteratorPLYTest"})`).

### Group 3 — Documentation and release notes

Parallelizable: yes — Task 4 edits `CLAUDE.md`, Task 5 edits `docs/` and `CHANGELOG.md`.

- [x] Task 4. Update `CLAUDE.md`
  - [x] Task 4.1. In the irurueta dependencies table, list the main-code use of `irurueta-geometry` as `Point3D`,
    `InhomogeneousPoint3D`, `Polygon3D`, `Triangle3D`, `Triangulator3D`, `TriangulatorMethod`,
    `TriangulatorException`, `NotEnoughVerticesException` (`FaceTriangulator`, `LoaderOBJ`, `LoaderPLY`).
  - [x] Task 4.2. Update the test count, coverage figures and baselines in "Quality baselines" with the values measured
    in Task 6.
- [x] Task 5. Update user docs and release notes
  - [x] Task 5.1. Run `/iru-update-docs` for this branch's changes, targeting Antora:
    - **`docs/modules/ROOT/pages/format-obj.adoc` "Notes"**: describe `triangulationEnabled`, `triangulatorMethod`
      (default `VAN_GOGH_TRIANGULATOR`), `AUTOMATIC_TRIANGULATOR`, which methods suit faces (point-cloud methods
      behave as constrained Delaunay), `continueIfTriangulationError` for both failures and disabled triangulation,
      and `getSkippedFaces()`. Add a short code example.
    - **`format-ply.adoc`**: add the same notes.
    - **OpenGL ES note**: OpenGL ES, WebGL, Vulkan and Metal only draw triangles, so disabling triangulation drops
      polygon faces instead of keeping them.
    - **`whats-new.adoc`**: add an entry.
  - [x] Task 5.2. In `CHANGELOG.md` `[Unreleased]`:
    - **Added**: triangulator method choice, automatic mode, disabling triangulation, `getSkippedFaces()`, and
      `continueIfTriangulationError` on `LoaderPLY`.
    - **Changed**: `LoaderOBJ.setContinueIfTriangulationError` now throws `LockedException` (source-incompatible);
      OBJ triangle order is now deterministic.
    - **Fixed**: PLY polygon faces could overflow a chunk when `allowDuplicateVerticesInChunk` is on.
  - [x] Task 5.3. Build the docs: `cd docs && npm run build`.

### Group 4 — Validation and measurements

Parallelizable: no — Task 6 measures what Task 7 compares, and Task 4.2 uses Task 6's numbers.

- [x] Task 6. Full validation _(java)_
  - [x] Task 6.1. Through the `iru-gate-runner` agent, run the whole test suite (`iru-java-test`), coverage
    (`iru-java-coverage`, with line/branch coverage of `FaceTriangulator`, `LoaderOBJ` and `LoaderPLY`), and quality
    (`mvn clean compile checkstyle:checkstyle pmd:pmd pmd:cpd spotbugs:spotbugs -P '!extras'` and
    `mvn checkstyle:checkstyle@checkstyle-test`). Every baseline stays at 0. Line coverage must be ≥ 98.0% and branch
    coverage ≥ 88.9%.
  - [x] Task 6.2. Run `javap -protected` on `LoaderOBJ` and `LoaderPLY` built from this branch and from `develop`, and
    record the diff (expected: only the members listed in Tasks 2.1, 2.2 and 3.1) for the PR description.
  - Result 6.1: 1652 tests, 0 failures. Line 98.23% (4842/4929), branch 89.07% (1687/1894). FaceTriangulator 100%/100%; LoaderOBJ (with nested) line 96.66%, branch 85.98%; LoaderPLY (with nested) line 98.21%, branch 85.59%. Checkstyle main 0, test 0, PMD 0, CPD 0, SpotBugs 0.
  - Result 6.2 (develop vs branch, `javap -protected`): LoaderOBJ adds DEFAULT_TRIANGULATION_ENABLED, DEFAULT_TRIANGULATOR_METHOD, isTriangulationEnabled, setTriangulationEnabled, getTriangulatorMethod, setTriangulatorMethod, getSkippedFaces; setContinueIfTriangulationError now `throws LockedException`. LoaderPLY adds DEFAULT_TRIANGULATION_ENABLED, DEFAULT_TRIANGULATOR_METHOD, DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR, isTriangulationEnabled, setTriangulationEnabled, getTriangulatorMethod, setTriangulatorMethod, isContinueIfTriangulationError, setContinueIfTriangulationError, getSkippedFaces.
  - [x] Task 6.3. Do not commit `src/main/resources/com/irurueta/geometry/io/build-info.properties`.
- [x] Task 7. Benchmark (not committed) _(java)_
  - [x] Task 7.1. With a temporary JUnit test or jshell script outside the committed sources, load `camera.obj`,
    `M1112.obj` and `potro.obj` 5 times each (after a warm-up) with `VAN_GOGH_TRIANGULATOR`,
    `CONSTRAINED_DELAUNAY_TRIANGULATOR` and `AUTOMATIC_TRIANGULATOR`. Record the median load time and the smallest
    triangle angle per file and method as a table in this task's progress note, for the PR description. Delete the
    temporary file afterwards.
  - Benchmark result (LoaderOBJ, maxVerticesInChunk 1000000, duplicates allowed, 1 warm-up + 5 runs; angle = smallest triangle angle over all output triangles):

    | file | method | median load ms | smallest angle (deg) | triangles | skipped faces |
    |---|---|---|---|---|---|
    | camera.obj | VAN_GOGH_TRIANGULATOR | 94.7 | 0.0321 | 6794 | 8 |
    | camera.obj | CONSTRAINED_DELAUNAY_TRIANGULATOR | 83.1 | 0.0321 | 6794 | 8 |
    | camera.obj | AUTOMATIC_TRIANGULATOR | 80.2 | 0.0321 | 6794 | 8 |
    | M1112.obj | VAN_GOGH_TRIANGULATOR | 39.3 | 0.3280 | 4142 | 0 |
    | M1112.obj | CONSTRAINED_DELAUNAY_TRIANGULATOR | 38.9 | 0.3280 | 4142 | 0 |
    | M1112.obj | AUTOMATIC_TRIANGULATOR | 33.9 | 0.3280 | 4142 | 0 |
    | potro.obj | VAN_GOGH_TRIANGULATOR | 37.4 | 1.2444 | 3568 | 0 |
    | potro.obj | CONSTRAINED_DELAUNAY_TRIANGULATOR | 37.1 | 1.2590 | 3568 | 0 |
    | potro.obj | AUTOMATIC_TRIANGULATOR | 36.7 | 1.2590 | 3568 | 0 |

    The temporary test was deleted.
