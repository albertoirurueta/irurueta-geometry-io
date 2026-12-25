# Implementation plan — Simplify meshes when converting files (`ChunkSimplifier`)

## Task summary

This library reads and writes meshes with millions of triangles but cannot reduce them. Add a public `ChunkSimplifier`
that simplifies a list of `DataChunk` with the simplifier of `irurueta-geometry`, and an option on `GeometryWriter` that
applies it while a file is converted. Without the option, every writer writes the same bytes as today.

Choices made on the user's behalf (challenge them in review):

- **All the triangle chunks are joined into one mesh, simplified and split again**, with one triangle group per chunk
  (albertoirurueta/irurueta-geometry#149). The target applies to the whole list and borders between chunks collapse
  together, so no gap appears.
- **Crease angle of 30 degrees by default** (`DEFAULT_CREASE_ANGLE`), although `irurueta-geometry` has none by default.
  Files with a normal per face (all STL files) are otherwise not reduced: `pitcher-bin.stl` stays at 25422 triangles
  without it and gets to 2541 with it. `setCreaseAngle(null)` compares normals exactly.
- **Chunks are joined in scene coordinates** (after their transformation, in `double`), so the maximum error is a distance
  in the scene, and are taken back to local coordinates. The result keeps the transformation of each chunk.
- **Known limit: chunks with different transformations.** "The same position" (R3) means exactly equal once transformed.
  This holds for chunks without transformation or with the same one, also with large offsets. Chunks with different
  transformations that touch usually differ by the rounding of `float`, so they are separate surfaces and a gap can
  appear between them. It is documented, not solved.
- **Chunks returned as the same instance**: points, lines, chunks without triangles, and triangles whose transformation
  is degenerate. The result has the size and order of the input; a chunk that loses all its triangles is returned empty.
- **The whole mesh is in the heap while it is simplified**, against the bounded memory rule of `CLAUDE.md`. The algorithm
  needs it, so it only happens when the option is set, and it is documented with measured figures.
- **Only edge collapse is offered.** Vertex clustering averages vertices across the borders of the chunks and breaks R3.
- **`setSimplifier` rejects a simplifier without stop condition** with `IllegalArgumentException`, because an exception
  thrown inside `write()` would be wrapped in a `GeometryDataException`.

Source: GitHub issue #76
Base branch: develop
Evidence: text; target: pr
Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "A sphere of 20 480 triangles held in one chunk, simplified with ratio 0.1, returns at most 2 048 triangles, and every vertex is at a distance from the centre between 0.99 and 1.01 times the radius" | unit test `ChunkSimplifierTest#sphereInOneChunk` | Task 2, Task 3 | text |
| 2 | "A chunk with normals, 4-component `short` colours, two sets of texture coordinates, a material, the name "part" and a transformation returns a chunk with arrays of the matching lengths [...], the same material instance, name and transformation, and minimum and maximum values equal to those of its new coordinates. The same test with `float` colours returns `float` colours" | unit test `ChunkSimplifierTest#attributesAreKept` | Task 2, Task 3 | text |
| 3 | "A flat square split into two chunks along x = 0.5, simplified with ratio 0.1, returns chunks where every vertex at x = 0.5 of one chunk has a vertex at the same position in the other" | unit test `ChunkSimplifierTest#noGapsBetweenChunks` | Task 2, Task 3 | text |
| 4 | "A list with one triangle chunk and one point-cloud chunk returns the point-cloud chunk with equal arrays, and the arrays of both input chunks are unchanged after the call" | unit test `ChunkSimplifierTest#otherPrimitivesAndInputUnchanged` | Task 2, Task 3 | text |
| 5 | "Reading an OBJ file of a sphere with 20 480 triangles and writing it as PLY with a simplification ratio of 0.1 produces a PLY file that loads with at most 2 048 triangles. Writing without the option produces 20 480 triangles" | unit test `PLYWriterTest#simplifiesWhileWriting` | Task 4, Task 5 | text |
| 6 | "Ratio 1.5 and maximum error -1 throw `IllegalArgumentException`" | unit test `ChunkSimplifierTest#invalidConfiguration` | Task 3 | text |
| 7 | "AC-DOC. Functional documentation: [...] `simplification.adoc` (new, added to `nav.adoc`), `conversion.adoc` [...], `whats-new.adoc` [...]" | `/iru-update-docs`; `cd docs && npm run build` without warnings; page listed in `nav.adoc`; `npm run validate:mermaid` | Task 7 | none |

## Current code state

- Java 21, Maven, one module. Public types are in `com.irurueta.geometry.io`, helpers in `io.internal.<format>` and
  `io.internal.core`. `pom.xml` already has `irurueta-geometry` 1.7.0-SNAPSHOT. Build 72 (`20261225.104246`) or later is
  needed: run Maven with `-U` once. No change in `pom.xml`.
- `com.irurueta.geometry.mesh` (build 72): `TriangleMesh3D` (`setNormals`, `setTriangleGroups(int[])`,
  `setExtraAttributes(float[], int)`, all copied), `QuadricEdgeCollapseMeshSimplifier` (`setTargetRatio`,
  `setTargetTriangles`, `setMaximumError`, `setMaximumRelativeError`, `setCreaseAngle`; setters throw
  `IllegalArgumentException`; `simplify` also throws it when no stop condition is set or a used coordinate is not
  finite). Its result has no vertex used by two groups, and extra attributes are interpolated like colours.
- `DataChunk`: `float[]` coordinates and normals, `short[]` and `float[]` colours (independent, sharing
  `colorComponents`), two sets of texture coordinates, `int[]` indices (null when vertices are consecutive), a list of
  `VertexAttribute`, material, name, `PrimitiveType`, bounding box and `transform` (not applied to the coordinates).
- `internal/core/ChunkChecks.check(chunk)` validates arrays and indices with `GeometryDataException`.
  `internal/core/ChunkTransformer` applies a transformation to `float[]` arrays (`isDegenerate()`, `isReflection()`).
  `internal/core/BoundingBox` accumulates bounds.
- `GeometryWriter`: `setStrict` is the precedent of an option (`LockedException` while writing). `runWriting` wraps
  unexpected exceptions in `GeometryDataException`.
- Every writer reads its source once, with `reader.read()`, at 12 places: `AbstractStagedMeshWriter:349` (OFF, VTK),
  `BinaryWriter:364,401`, `GLTFWriter:507`, `JsonWriter:484,526`, `OBJWriter:498`, `PLYWriter:597`,
  `PointCloudWriter:453` (XYZ, PCD, LAS, E57, SPLAT, SPZ), `STLWriter:476`, `ThreeMFWriter:376`, `USDZWriter:622`.
  `COLMAPWriter:688,898` reads points only and does not change.
- Textures are written from reader callbacks while the first chunk is read. Writers set `ignoreTextureValidation = true`
  after it, so that no more textures are written. `DataChunkIterator.hasNext()` cannot throw checked exceptions.
- A prototype of this design outside the repository gave (ratio 0.1): `pilarLittleEndian.ply` in 9 chunks 1002272 →
  100227 triangles in 7 s, `macbook2.obj` 11364 → 1136, `pitcher-bin.stl` in 2 chunks 25422 → 2541; `booksBinary.ply`
  1200 → 216 (target 120: small parts and seams cannot be reduced more). 980000 triangles fit in a heap of 400 MB.

```mermaid
flowchart LR
    A["Chunks"] --> B{"Triangles?"}
    B -->|no| F["Same instance"]
    B -->|yes| C["Join in scene coordinates, one group per chunk"]
    C --> D["Simplify the mesh"]
    D --> E["Split by group, back to local coordinates"]
    E --> G["Result in the input order"]
    F --> G
```

## Implementation steps

### Group 1 — `Parallelizable: yes`

- [x] Task 1. Add `double` operations to `ChunkTransformer` _(java)_ — tests in ChunkTransformerTest (24 pass; 99.04% line, 92.59% branch coverage), full suite passes, no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 1.1. In `internal/core/ChunkTransformer.java` add
    `public void transformCoordinates(final double[] coords, final int from, final int to)` and
    `public void transformNormals(final double[] normals, final double[] coords, final int from, final int to)`, in place
    over the values `[from, to)`, with the same semantics as the `float` versions (division by w; zero normals stay
    zero). Share the arithmetic with the `float` versions without changing their results.
  - [x] Task 1.2. Add `public ChunkTransformer inverse()`, the transformer of the inverse matrix, or null if degenerate.
  - [x] Task 1.3. In `ChunkTransformerTest` cover: `double` and `float` results agree, only the range changes, zero
    normals, a round trip with the inverse (rotation plus an offset of 4500000) that gives back equal `float` values, and
    a degenerate transformation.

### Group 2 — `Parallelizable: no — Task 3 configures and calls the class of Task 2, which needs Task 1`

- [x] Task 2. Add the internal class `ChunkMesh`, which joins chunks into a `TriangleMesh3D` and splits it _(java)_ — implemented in `internal/core/ChunkMesh.java`, tests in `ChunkMeshTest` (24 pass; 100% line and branch coverage), full suite passes, no Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 2.1. Create `internal/core/ChunkMesh.java` (`public final`) with
    `static boolean isSimplifiable(DataChunk chunk)` (triangles, at least one, transformation not degenerate),
    `static TriangleMesh3D join(List<DataChunk> chunks) throws GeometryDataException` and
    `static List<DataChunk> split(TriangleMesh3D mesh, List<DataChunk> chunks)`.
  - [x] Task 2.2. `join`: two passes, the first one computes sizes with `long` and throws `GeometryDataException` if an
    array would exceed the maximum length of a Java array. The second one fills primitive arrays: scene coordinates,
    normals transformed too (zeros for the chunks without normals; no array if no chunk has them), indices with the
    vertex offset (consecutive ones for chunks without indices, and reversed winding if `isReflection()`), and the
    position of the chunk as triangle group (no groups for a single chunk).
  - [x] Task 2.3. Pack colours (`short`, then `float`), both sets of texture coordinates and every `VertexAttribute` in
    the extra attributes of the mesh. Each chunk has its own layout and the number of components is the largest one:
    attributes are never mixed between groups, so chunks can have different attributes.
  - [x] Task 2.4. `split`: one pass over the triangles to count, another to fill, with primitive arrays (no boxed values
    per vertex). For each chunk create a new `DataChunk` with local coordinates (`ChunkTransformer.inverse()`), only the
    attributes its source has, in the same storage type and components (`short` colours are rounded and limited to the
    range of `short`), its winding restored, and its bounding box computed from the new coordinates. Keep the same
    `Material` instance, name, primitive type, `colorComponents` and transformation. Do not modify the input chunks.
  - [x] Task 2.5. Add `ChunkMeshTest`: joining then splitting without simplifying gives equal values, chunks with
    different attributes, with and without indices, with a reflection, with the same georeferenced transformation, and
    empty chunks. Any normal, colour or `VertexAttribute` stays with its vertex.
- [x] Task 3. Add the public class `ChunkSimplifier` _(java)_ — implemented in `ChunkSimplifier.java`, tests in `ChunkSimplifierTest` (23 pass; 97.2% line, 98.3% branch coverage), full suite passes. Left in place: 5 test Checkstyle `MatchXpath` findings, the method names that Task 3.3 and the issue require.
  - [x] Task 3.1. Create `ChunkSimplifier.java` in `com.irurueta.geometry.io` with getters and setters whose values
    are checked when they are set:
    ```java
    public class ChunkSimplifier {
        public static final double DEFAULT_CREASE_ANGLE = Math.PI / 6.0;
        public Double getTargetRatio();           public void setTargetRatio(final Double targetRatio);
        public Integer getTargetTriangles();      public void setTargetTriangles(final Integer targetTriangles);
        public Double getMaximumError();          public void setMaximumError(final Double maximumError);
        public Double getMaximumRelativeError();  public void setMaximumRelativeError(final Double value);
        public Double getCreaseAngle();           public void setCreaseAngle(final Double creaseAngle);
        public boolean isStopConditionSet();
        public List<DataChunk> simplify(final List<DataChunk> chunks) throws GeometryDataException;
    }
    ```
    No type of `irurueta-geometry` is exposed. `null` unsets a condition. The Javadoc says how conditions combine (the
    larger target, the smaller error), that the target is for the whole list and may not be reached, that attributes such
    as `classification` are interpolated, the limit of different transformations, and the memory needed.
  - [x] Task 3.2. `simplify`: `IllegalArgumentException` without stop condition; `ChunkChecks.check` on every chunk;
    `GeometryDataException` when a coordinate is not finite; a new `QuadricEdgeCollapseMeshSimplifier` for each call, so
    the class has no locked state. Return a new list with the size and order of the input. Do not join anything when no
    chunk is simplifiable.
  - [x] Task 3.3. Add `ChunkSimplifierTest` with the tests of the issue, by their exact names: `sphereInOneChunk` (an
    icosphere with 5 subdivisions), `attributesAreKept` (`short` and `float` colours), `noGapsBetweenChunks`,
    `otherPrimitivesAndInputUnchanged` and `invalidConfiguration` (ratio 1.5, error -1, and no stop condition).
  - [x] Task 3.4. Add tests for: `VertexAttribute` values kept; target count over several chunks; maximum error respected;
    normals per face reduced by default and not with a null crease angle; no gaps with the same transformation; error
    measured in scene units with a scale; degenerate transformation returned as the same instance; a chunk that loses all
    its triangles; empty list; NaN coordinate.

### Group 3 — `Parallelizable: no — Task 5 tests the hook that Task 4 adds`

- [x] Task 4. Add the option to `GeometryWriter` and use it in every writer _(java)_ — option in `GeometryWriter`, `SimplifyingChunkIterator` and all 12 hook sites; BinaryWriter v2 tracks the end of textures with a local flag (SimplifyingChunkIterator 100% line and branch coverage, changed lines of the writers fully covered), no Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 4.1. In `GeometryWriter.java` add `public ChunkSimplifier getSimplifier()` (null by default) and
    `public void setSimplifier(final ChunkSimplifier simplifier) throws LockedException`, which throws
    `IllegalArgumentException` if the simplifier has no stop condition. Null removes it.
  - [x] Task 4.2. Add the package-private `final DataChunkIterator readChunks()`, which returns `reader.read()` untouched
    without a simplifier, and a `SimplifyingChunkIterator` over it otherwise.
  - [x] Task 4.3. Create `SimplifyingChunkIterator.java` (package-private, in `io`). The first `next()` reads every chunk
    of the source, sets `ignoreTextureValidation = true` after the first one, as writers do, and simplifies them; the
    following ones return the results and release each returned chunk. Before that, `hasNext()` is the one of the
    source. Reading must not start before `writeDeclaredTextures()`, so nothing is read in the constructor.
  - [x] Task 4.4. Replace `reader.read()` with `readChunks()` at the 12 places of "Current code state". Do not change
    `COLMAPWriter`; its Javadoc and the one of `setSimplifier` say that points are not affected.
- [x] Task 5. Test the option in the writers _(java)_ — 27 new tests (writer tests, SimplifyingChunkIteratorTest, SimplifierTestData); full suite passes (9524 tests, 0 failures), test Checkstyle 0 findings.
  - [x] Task 5.1. Add `PLYWriterTest#simplifiesWhileWriting`: write the sphere of 20480 triangles as OBJ in a `@TempDir`,
    convert it with and without the option, and count the triangles read back.
  - [x] Task 5.2. In `GeometryWriterTest` cover the default value, null, a simplifier without stop condition, and
    `LockedException` while writing. Add `SimplifyingChunkIteratorTest` (nothing read before `next()`, order,
    `NotAvailableException` at the end, errors of the source propagated).
  - [x] Task 5.3. Add one test for each other hook site (OBJ, STL, binary v3 and v2, JSON v2 and v1, glTF, 3MF, USDA, OFF,
    VTK and one point cloud writer): the output has fewer triangles (or points). Add one for OBJ to glTF with a texture:
    it is written once and the material still refers to it.

### Group 4 — `Parallelizable: yes`

- [x] Task 6. Validate the whole change _(java)_ — no code changed; results below.
  - [x] Task 6.1. Run through `iru-gate-runner`: `mvn clean install -P '!extras'`, Checkstyle (main and test), PMD, CPD and
    SpotBugs (0 findings each), and the Javadoc of main and test sources. Coverage of the new classes is at least 80%.
    Result: 9524 tests (0 failures, 2 skipped), line coverage 98.67%, branch 94.32%; `ChunkSimplifier` 97.2% / 98.3%,
    `SimplifyingChunkIterator` and `ChunkMesh` 100% / 100%; 0 findings in the five quality checks; Javadoc without errors.
  - [x] Task 6.2. Compare `javap -protected` of the public types with `develop`: only `ChunkSimplifier`, `getSimplifier`
    and `setSimplifier` are new. Restore `build-info.properties`.
    Result: confirmed (plus `isStopConditionSet` and the other members of `ChunkSimplifier` listed in Task 3.1).
  - [x] Task 6.3. Measure, with generated files and faces in order and in random order: time and smallest heap for 1 and
    10 million triangles with the option, and that time and memory without it are the ones of `develop`. Check that
    faces in random order, which spread each chunk over the whole mesh, may miss the target with the default
    `maxVerticesInChunk`, and that `UNLIMITED_VERTICES` avoids it.
    Result (binary PLY to PLY, grid surface with a normal per vertex, ratio 0.1, JDK 21, 10 cores, 32 GB; the smallest
    heap is the smallest `-Xmx` tried that works, the next smaller one tried fails):

    | Triangles, face order, chunks | Time (ample heap) | Smallest heap (failed at) | Triangles written |
    |---|---|---|---|
    | 1M, in order, default | 5.3 s | 320 MB (256) | 99969 |
    | 1M, random, default | 4.9 s | 896 MB (768) | 999688 (target missed) |
    | 1M, random, `UNLIMITED_VERTICES` | 6.9 s | 384 MB (320) | 99969 |
    | 10M, in order, default | 77 s | 3.5 GB (3) | 999938 |
    | 10M, random, default | 73 s (9 GB) | 9 GB (8) | 9999390 (target missed) |
    | 10M, random, `UNLIMITED_VERTICES` | 117 s | 4 GB (3.5) | 999938 |

    Without the option (`-Xmx200m`, develop / branch): 1M in order 0.35-0.38 s / 0.35-0.38 s, random 0.98-1.04 s /
    0.95-1.00 s; 10M in order 2.6 s / 2.6-2.9 s, random 9.6-10.4 s / 9.5-9.7 s; same maximum resident size and same
    smallest heap (24 MB in order, 12 MB random). Output of 20 writer variants on 7 test files is byte-for-byte the one
    of develop, except E57, which only differs in its random GUIDs and the checksums. "Several hundred bytes per
    triangle" holds (about 350 to 450 with coherent chunks, up to about 950 with random order and default chunks).

### Group 5 — `Parallelizable: yes`

- [x] Task 7. Update the documentation with `/iru-update-docs` — `simplification.adoc` added and linked; `npm run build` without warnings; 4 Mermaid diagrams pass.
  - [x] Task 7.1. New `docs/modules/ROOT/pages/simplification.adoc`, in `nav.adoc` after `conversion.adoc`: simplifying
    chunks and simplifying while converting (API with examples), table of options and defaults, workflow diagram in
    Mermaid (join, simplify, split), what is kept, and the limits: memory with the figures of Task 6.3, targets that
    cannot be reached, random face order, different transformations, and interpolated attributes.
  - [x] Task 7.2. `conversion.adoc`: the writer option, with a link. `whats-new.adoc` and `CHANGELOG.md` `[Unreleased]`:
    new entries. `reference.adoc` "Writers: memory and speed": the exception to bounded memory. `index.adoc`: link.
  - [x] Task 7.3. `CLAUDE.md`: classes of `com.irurueta.geometry.mesh` in the table of dependencies, the exception to
    "Bounded memory", and the numbers of tests and coverage.
  - [x] Task 7.4. Validate: `cd docs && npm run build` without warnings, and the Mermaid check of `CLAUDE.md`.
