# Implementation plan: finish issue #56 (irurueta-geometry lens distortion in camera formats)

## Task summary

Issue #56 asks to use the `irurueta-geometry` lens distortion model everywhere this library handles camera
distortion, with no local stand-in. PR #73 (issue #55, merged into `develop`) already built the COLMAP, NVM, Bundler
and Meshroom loaders and `COLMAPWriter` directly on `com.irurueta.geometry.distortion`, so most of #56 is done. This
plan covers only what is left:

- A file-level round trip for every COLMAP camera model (the existing one only uses `SIMPLE_RADIAL`).
- A statement in the E57 docs that E57 pinhole images carry no distortion.
- A check that the `CLAUDE.md` dependency table needs no change.

Decisions taken: no change to `pom.xml` (`irurueta-geometry` `1.7.0-SNAPSHOT` already contains the distortion
package); no production code change is expected, and if the new tests uncover a defect it is fixed in the class that
has it.

Source: GitHub issue #56
Base branch: develop
Evidence: text; target: pr (the output of the new and existing camera-model tests, and the quality tools)
Open clarifications: none
Evidence captures: /var/folders/pk/c9h_ys5j7n9djfd4c18pbnhm0000gn/T/iru-evidence-56.eWPrcm

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "No local distortion class remains." | `grep -rn "class .*Distortion" src/main/java` returns nothing | Task 3 | text |
| 2 | "Every camera model in the #55 formats either maps to an irurueta-geometry distortion kind or is documented as unsupported." | existing table in `docs/modules/ROOT/pages/format-sfm.adoc`; new sentence in `format-e57.adoc`; docs build | Task 2 | text |
| 3 | "Quality baselines stay at 0." | Checkstyle (main and test), PMD, CPD, SpotBugs | Task 3 | text |
| 4 | "Round-trip tests: read a COLMAP model with each supported camera model, write it back, and compare the parameters exactly." | unit test `COLMAPWriterTest` (parameterised over every `COLMAPCameraModel` and both storage modes) | Task 1 | text |
| 5 | "Check whether E57 camera images (#51) carry distortion, and map it if they do." | docs sentence: the ASTM E2807 `pinholeRepresentation` has no distortion fields | Task 2 | text |
| 6 | "Update the irurueta dependency table in `CLAUDE.md`" | review of `CLAUDE.md` | Task 3 | none |

## Current code state

- `src/main/java/com/irurueta/geometry/io/COLMAPCameraModel.java` (package-private enum): 12 models with `getId()`,
  `getParameterCount()`, `toCamera(id, width, height, params)`, `toParameters(SfMCamera)`.
  `RAD_TAN_THIN_PRISM_FISHEYE` is not representable and keeps its raw parameters.
- `src/main/java/com/irurueta/geometry/io/COLMAPWriter.java`: `toEntry` writes a representable camera through
  `COLMAPCameraModel.closestTo` and `toParameters`, and a non-representable one through `rawEntry`.
- `src/test/java/com/irurueta/geometry/io/COLMAPWriterTest.java`: `write_whenSourceIsColmap_modelIsReadBackEqual`
  (parameterised over `COLMAPStorageMode`) uses `writeColmap(Path, Scene)`, whose cameras file has one `SIMPLE_RADIAL`
  camera. `assertSameModel` compares intrinsics only, not the distortion parameters.
- `src/test/java/com/irurueta/geometry/io/COLMAPCameraModelTest.java` already checks every model at the enum level
  (`toParameters_whenCameraOfEveryModel_returnsSameParameters`, `toCamera_whenEveryModel_distortsAsColmap`).
- `docs/modules/ROOT/pages/format-e57.adoc` (around line 104) describes `pinholeRepresentation` without saying
  whether it has distortion. `E57Loader`'s Javadoc says "without distortion".
- Conventions: `CLAUDE.md` (member order public to private, enforced by Checkstyle; tests named
  `method_whenCondition_expectedResult`, Javadoc on every test member, constants for sizes, `@TempDir`).

## Implementation steps

### Group 1 (Parallelizable: yes)

- [x] **Task 1. Round trip of every COLMAP camera model through files** _(java)_
  - [x] Task 1.1. In `src/test/java/com/irurueta/geometry/io/COLMAPWriterTest.java` add a parameterised test
    `write_whenSourceHasCameraOfModel_parametersAreReadBackExactly`, with a `@MethodSource` that yields every
    `COLMAPCameraModel` combined with both `COLMAPStorageMode` values. For each case: write a text COLMAP model in a
    `@TempDir` whose `cameras.txt` has one camera of that model, with `getParameterCount()` distinct, valid parameters
    (positive focal lengths, small distortion values) and one image and one point so the model is complete; load it
    with `COLMAPLoader`; write it with `COLMAPWriter` in the given mode; read the output with `COLMAPLoader`; assert
    that the model name, width, height and `getRawParameters()` of the camera read back are exactly equal
    (`assertArrayEquals` with no tolerance), and that `getLostFeatures()` is empty. `RAD_TAN_THIN_PRISM_FISHEYE` is
    included: its raw parameters must come back unchanged.
  - [x] Task 1.2. Keep the class's member order (test methods before private helpers, constants named) and Javadoc
    on the new test, its source method and any new constant.
  - [x] Task 1.3. Run the tests of `COLMAPWriterTest` and `COLMAPCameraModelTest` through the `iru-gate-runner` agent
    (`Skill({skill: "iru-java-test", args: "COLMAPWriterTest,COLMAPCameraModelTest"})`). If a model does not come
    back exactly, fix the cause in `COLMAPCameraModel` or `COLMAPWriter` and add the reason to the report.

- [x] **Task 2. Document that E57 pinhole images carry no distortion**
  - [x] Task 2.1. In `docs/modules/ROOT/pages/format-e57.adoc`, next to the `pinholeRepresentation` item, add one
    sentence: the E57 pinhole representation (ASTM E2807) has no lens distortion fields, so the camera has no
    `Distortion` (`SfMCamera.getDistortion()` is `null`).
  - [x] Task 2.2. Build the docs (`cd docs && npm run build`) and restore `docs/node_modules/.package-lock.json` if
    the build rewrites it.

### Group 2 (Parallelizable: yes)

- [x] **Task 3. Verify the remaining criteria**
  - [x] Task 3.1. Run `grep -rn "class .*Distortion" src/main/java` and record that it returns nothing.
  - [x] Task 3.2. Review the `irurueta-geometry` row of the dependency table in `CLAUDE.md`: it must list the
    distortion classes used and no local-implementation reason for distortion. Change it only if something is wrong.
  - [x] Task 3.3. Run the full build and the quality tools through `iru-gate-runner` (`mvn clean install -P '!extras'`,
    Checkstyle main and test, PMD, CPD, SpotBugs, Javadoc of main and tests with `-Dshow=private`), all at 0, and
    update the test count in `CLAUDE.md` ("Tests: ...") to the new number. Do not commit
    `src/main/resources/com/irurueta/geometry/io/build-info.properties`.
