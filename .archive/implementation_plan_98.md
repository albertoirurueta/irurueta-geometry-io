# Implementation plan — Store scenes and animations in binary v3 and JSON v2 (#98)

## Task summary

`BinaryWriter` (v3) and `JsonWriter` (v2) store the scene given with the new `GeometryWriter.setScene(Scene)`: nodes, skins, cameras, animations, animated
colours and visibility, and for each chunk its node, skin, joint palette, influences and morph targets. `BinaryReader` and `JsonReader` implement
`AnimatableReader` and give them back. Without a scene, files are byte for byte those of today. Files with a scene are still static files for a reader with
animation disabled and for previous versions of the library.

Source: GitHub issue #98
Base branch: develop
Evidence: text,gif; target: pr
Evidence captures: /var/folders/pk/c9h_ys5j7n9djfd4c18pbnhm0000gn/T/iru-evidence-98.FIkyXJ

Choices made on the user's behalf (challenge them in review):

- **Chunks are matched to the scene by identity, and otherwise by index.** `write()` calls `reader.read()` again, so chunks refer to the nodes, skins and
  materials of another `Scene` instance than the one in `setScene`. A reference is searched by identity in the scene that was set, and then by its index in
  the reader's current `getScene()`, if both scenes have the same structure (nodes with the same parents, skins with the same joints, number of materials).
  A reference that cannot be resolved is a `GeometryDataException`, never a silent loss. So a user can also write an edited copy of a scene.
- **The source reader must have animated reading enabled** for chunks to be linked to nodes. Otherwise its chunks are already flattened: they are written
  without node, next to the scene. Documented, not an error.
- **Scene materials are stored first, in order and without merging.** Materials are merged by content today, which would join two equal materials that are
  animated separately. The material index of the file is then the index in the scene. Materials that are not in the scene are merged as today.
- **Reading follows the contract of `AnimatableReader`, not the stored palette.** The issue asks to store palettes, and they are stored. When reading, joint
  indices are first resolved to joints of the skin. Without a joint limit chunks have no palette, and with one each chunk gets a new palette within the
  limit. Handing over a stored palette without a limit would break the published contract and every renderer written for glTF and COLLADA.
- **Influences**: if a chunk has as many as `getInfluencesPerVertex()` (4 by default), its weights are returned bit by bit. Otherwise `InfluenceSelector`
  selects or pads them, before palettes are computed.
- **"Default limit" of AC3**: both readers are unlimited by default. The tests use 65535 set explicitly, and also no limit.
- **`setScene` in other writers, binary v2 and JSON v1** is ignored and documented. Reporting it as lost, with new `GeometryFeature` values, is #99.
- **Vertex animations (R24, #102) do not exist yet** in the model, so there is nothing to store or to report as lost here.
- **Static readings do not parse the scene.** Binary CRCs of chunks still cover the new arrays, because they are inside of the chunk section.

Open clarifications: none

## Acceptance criteria coverage

| # | Criterion | Verification method | Covered by tasks | Evidence |
|---|---|---|---|---|
| 1 | "AC1 (R20, epic AC11, part). A scene with node animation, a skin, morph targets, a camera, an animated colour and an animated visibility is written and read back in both formats, and evaluates to the same values at several times." | unit tests `BinaryReaderTest`, `JsonReaderTest`, `FormatConversionTest` | Task 5, Task 6, Task 7, Task 8, Task 9, Task 10, Task 11, Task 12.1, Task 15 | text, gif |
| 2 | "AC2 (C2). Existing tests pass unmodified, and files written without a scene are identical to those of `develop`." | existing tests, `BinaryWriterTest`, `JsonWriterTest`, and byte comparison with a build of `develop` | Task 1, Task 10.4, Task 11.4, Task 13.1 | text |
| 3 | "AC3. A binary file with a skinned and morphed chunk of more than 65535 vertices, read with the default limit, gives chunks without gaps at several times." | unit test `BinaryReaderTest` with a generated grid | Task 3, Task 8, Task 10.6, Task 15 | text, gif |
| 4 | "AC4. A file with a scene read with animation disabled gives static chunks, and its CRC checks pass." | unit tests `BinaryReaderTest`, `JsonReaderTest`, and reading with a build of `develop` | Task 10.5, Task 11.5, Task 13.2 | text |
| 5 | "AC-DOC. `format-binary.adoc` and `format-json.adoc` (layout of the new sections), `conversion.adoc`, `whats-new.adoc`." | `/iru-update-docs`, Antora build, schema check and Mermaid validation | Task 14 | none |

## Current code state

Paths are relative to `src/main/java/com/irurueta/geometry/io`.

- **Writers**: `GeometryWriter.runWriting` locks, sets the listener and runs the subclass; `readChunks()` calls `reader.read()`. `setSimplifier` is the pattern of
  a setting that throws `LockedException`. `BinaryWriter.writeVersion3` calls `readChunks()`, `writeDeclaredTextures()`, `BinaryV3Writer.writeChunk` for each
  chunk and `finish()`. `JsonWriter.writeMeshV2` does the same with `beginTextures`, `beginChunks`, `writeChunk` and `finish`.
- **Binary v3** (`internal/binary`): the TOC has chunks, materials and textures in that order, and the header has their counts. `BinaryV3Decoder.readHeader` only
  needs that they add up to at most `entryCount`, and nobody reads later entries. `readDescriptors` skips semantics out of 1 to 10 before validating them. So
  section types from 4 and semantics from 11 are invisible to previous versions, except for the CRC. `BinaryV3Writer` writes materials in `finish()`, but
  `registerMaterial` encodes them when their first chunk is written.
- **JSON v2** (`internal/json`): `JsonV2Parser.findFooter` needs `"materials":` exactly at `footerOffset`, and `footerOffset` as the last member. Unknown members go through
  `skipValue()`. `readTopMember` records positions and the parser seeks to them later. `AbstractJsonGeometryParser.chunkKey(name)` returns null for
  members to skip, and is shared with version 1. `readChunk(maxVertices, staging)` stages every array if there is staging, and gives a chunk in the heap
  (`fill`) or a `ChunkSplitter.StoredChunk` (`describe`) if it is over the limit.
- **Splitting** (`internal/core`): `ChunkSplitter` has `setInfluences`, `setMaxJoints` and `setMorphTargets`, used by glTF, but it takes joints of the skin and a fixed
  number of influences. Its records `StoredChunk` (16 components) and `StoredArray` are built by tests and must not change. It reorders vertices, so a chunk that
  fits must not go through it. `JointPalette.compact(chunk, maxJoints)` handles chunks that fit; if it returns false the chunk is dropped and divided.
- **Scene model**: `Scene.Builder` checks references when they are added, so the order is cameras, nodes, node properties, materials, skins, animations.
  `Scene.getMaterialIndex` compares by identity. `NodeTransform.ofTranslationRotationScale` normalises the quaternion again. `SceneCamera` may have an infinite
  `far` (perspective) and a NaN aspect ratio (not available). `DataChunk.getJointPalette()` is `int[]`, and joint indices are unsigned `short`.
- **Animatable readers**: `GLTFReader` (`readPrimitive`, `nextPiece`, `place`) is the precedent. `COLLADAReader` repeats its settings between `CPD-OFF` and `CPD-ON`.
- **Shared checks**: `ChunkChecks.check(chunk)` already validates influences, palette and morph targets when writing.
- **Past plans**: `.archive/implementation_plan_93.md` (palettes), `_94.md` (morph targets) and `_97.md` (staging of influences).
- **Upstream**: nothing is missing in the irurueta libraries. `pom.xml` does not change.
- **Working tree**: `.DS_Store`, `.secrets.baseline` and `src/test/java/com/irurueta/geometry/.DS_Store` are untracked files of the user. Do not commit, edit or
  delete them.

### Binary v3 additions

All sections are aligned to 8 bytes, use the byte order of the file and have the CRC of their TOC entry. Strings are UTF-8 with a `u32` length
(`0xffffffff` means null) and are padded to 8 bytes. Codes are constants of `BinaryV3Format`, never ordinals of an enum. TOC entries of the new types go
after the textures; the header does not change. A reader skips the types that it does not know there too.

| Section | Content |
|---|---|
| `SECTION_SCENE` = 4 (at most one) | `u32` header size, number of scene materials (the first ones of the file), cameras, nodes and skins, reserved; then the cameras, nodes and skins |
| Camera | type, flags (horizontal, aspect ratio available), name, then `f64`: field of view or half width, aspect ratio or half height, near, far (infinite allowed) |
| Node | parent (`i32`, -1), camera (`i32`, -1), transform type, flags (visible), number of operations and of morph weights, name; then 10 or 16 `f64`, or the operations (type, name, number of values, `f64` values); then `f64` weights |
| Skin | number of joints, skeleton root (`i32`, -1), name, `u32` joints, 16 `f64` for each joint |
| `SECTION_ANIMATION` = 5 (one for each animation, in order) | `f64` duration, number of channels, name; each channel: property, index, operation, first component, component count, interpolation, number of keyframes and of values, then the `f64` arrays of its interpolation |

| Semantic of a chunk | Type | Components × count |
|---|---|---|
| 11 `SCENE_REFERENCES` | `i32` | 2 × 1: node, skin (-1 for none) |
| 12 `JOINT_PALETTE` | `u16` | 1 × joints |
| 13 `JOINT_INDICES` | `u16` | influences × vertices |
| 14 `JOINT_WEIGHTS` | `f32` | influences × vertices |
| 15 `MORPH_TARGETS` | `u8` | 1 × bytes: count, then for each target `f64` default weight, flags (positions, normals) and name |
| 16 `MORPH_POSITIONS` | `f32` | 3 × vertices, repeated: one for each target with positions, in order |
| 17 `MORPH_NORMALS` | `f32` | 3 × vertices, repeated: one for each target with normals, in order |

### JSON v2 additions

`scene` goes after `materials` and before `chunkCount`. Its numbers are plain doubles (`Double.toString`), never base64. An infinite `far`, a missing aspect
ratio, null names, `parent`/`camera`/`skeletonRoot` of -1 and `visible: true` are omitted. Enumerations use fixed text constants.

```json
"scene":{"materialCount":1,
 "cameras":[{"type":"PERSPECTIVE","verticalFieldOfView":0.8,"near":0.1}],
 "nodes":[{"name":"arm","parent":0,"camera":0,"visible":false,"translation":[],"rotation":[],"scale":[],"morphWeights":[]},
          {"matrix":[]},{"operations":[{"type":"AXIS_ROTATION","name":"rotateX","values":[]}]}],
 "skins":[{"name":"s","joints":[0,1],"inverseBindMatrices":[],"skeletonRoot":0}],
 "animations":[{"name":"walk","duration":2.0,"channels":[{"property":"TRANSLATION","index":1,"interpolation":"LINEAR","times":[],"values":[]}]}]}
```

A chunk adds, only with a scene: `node`, `skin`, `influencesPerVertex`, `jointPalette`, `jointIndices` and `jointWeights` (numbers, or base64 of little-endian
`u16` and `f32`), and `morphTargets` (array of `name`, `defaultWeight`, `positions`, `normals`).

## Implementation steps

Rules for every task:

- Follow `CLAUDE.md`: JDK 21, member order by visibility, `final` parameters, `final var`, Javadoc on every member, tests named
  `method_whenCondition_expectedResult` with Javadoc and named constants, randomised tests seeded from `SEED`, `@TempDir` for files.
- Do not modify or delete existing test methods or helpers, and do not weaken assertions. If one seems to need it, stop and report it.
- No change in `pom.xml`. Never commit `build-info.properties`.
- C5: data of vertices is never held in the heap beyond one chunk. The scene and its keyframes are, and it is documented.
- Counts read from a file are checked against the bytes that are left before allocating memory. An `IllegalArgumentException` of the scene model while
  reading becomes a `GeometryDataException` with its cause.
- Run tests through the `iru-gate-runner` agent, for example `Agent({description: "Run splitter tests", subagent_type: "iru-gate-runner",
  prompt: "Invoke Skill({skill: \"iru-java-test\", args: \"ChunkSplitterTest\"}) and report a compact summary"})`.

### Group 1 — Foundations

Parallelizable: yes — the tasks edit different files and none uses the result of another

- [x] **Task 1. Add `GeometryWriter.setScene`** _(java)_ — implemented in `GeometryWriter.java`, tests in `GeometryWriterTest` (GeometryWriter 100% line, 96.8% branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 1.1. In `GeometryWriter.java` add `public Scene getScene()` and `public void setScene(Scene scene) throws LockedException` (null by default), like
    `setSimplifier`. The Javadoc says which writers store it (binary v3 and JSON v2), that the others ignore it, that the source reader needs animated reading, how
    chunks are matched, and that the scene must be read before with another reading, since `write()` reads the source itself.
  - [x] Task 1.2. `GeometryWriterTest`: default value, set and get, `LockedException` while writing (from a listener callback), and that another writer (OBJ)
    writes the same bytes with and without a scene.
- [x] **Task 2. Resolve references of chunks to a scene** _(java)_ — `SceneReferences.java`, tests in `SceneReferencesTest` (100% line, 97.5% branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 2.1. Create `internal/core/SceneReferences.java`, `public final`, with `SceneReferences(Scene scene, Scene sourceScene)` (the second may be null),
    `int nodeOf(DataChunk)`, `int skinOf(DataChunk)` (-1 for none), and `List<Material> materials()`: those of the source scene when it matches the scene that was
    set, because textures may have been removed from them, and otherwise those of the scene that was set.
  - [x] Task 2.2. Identity first (`scene.getNode(i) == node`), and then the index in the source scene, if the structures match. Compare structures once, in the
    constructor. Skins and materials are looked up in an `IdentityHashMap`, not in a loop for each chunk.
  - [x] Task 2.3. Also reject a skin without node, and joints of a chunk that its skin does not have. The messages of `GeometryDataException` name the chunk.
  - [x] Task 2.4. `SceneReferencesTest`: same instance, equal structure from another reading, edited copy with one more animation, different structure, chunk
    without node, foreign node, skin and material.
- [x] **Task 3. Carry stored palettes and any number of influences when splitting** _(java)_ — `StoredAnimation.java`, `ChunkInfluences.java`, `ChunkRestager.java`, `ChunkSplitter.java`; tests in `ChunkSplitterTest`, `ChunkInfluencesTest`, `ChunkRestagerTest` (100% line; branch 100%, `ChunkSplitter` 98.9%), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 3.1. Create the record `internal/core/StoredAnimation.java` (`int node, int skin, int[] palette, StoredArray joints, StoredArray weights,
    List<ChunkSplitter.StoredMorphTarget> morphTargets`), which goes next to a `StoredChunk` without changing it.
  - [x] Task 3.2. Create `internal/core/ChunkInfluences.java`: `static void adapt(DataChunk chunk, int influences)` resolves the palette of a chunk in the heap to joints
    of the skin (a place with weight 0 gets joint 0), removes the palette, and selects or pads influences with `InfluenceSelector` only if their number is
    different. A palette position out of range is a `GeometryDataException`.
  - [x] Task 3.3. In `ChunkSplitter.java` add `setStoredPalette(int[])` and `setInfluencesPerVertex(int)`. Use the same conversion for each vertex in
    `InfluenceCache.gather` and in `readAdditionalArrays`, so that palettes are computed with the influences that are returned. glTF and COLLADA do not call
    them and must not change nor get slower.
  - [x] Task 3.4. Create `internal/core/ChunkRestager.java`: writes the arrays of one chunk of the heap to a `ChunkStaging` and gives its `StoredChunk` and `StoredAnimation`.
    `JsonReader` needs it for a chunk that fits by vertices but uses too many joints, because its document cannot be read again cheaply.
  - [x] Task 3.5. Tests: `ChunkSplitterTest` (add only), `ChunkInfluencesTest`, `ChunkRestagerTest`. Cover indexed and not indexed chunks, a stored palette with
    and without a new limit, more and fewer influences, constant arrays, big-endian, equal weights bit by bit, and bad positions of the palette.
- [x] **Task 4. Share the settings of animated reading** _(java)_ — `AnimationSettings.java`, tests in `AnimationSettingsTest` (100% line and branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 4.1. Create `internal/core/AnimationSettings.java` with enabled, influences and maximum joints, their defaults and the checks of `checkJointLimit`. Do not
    refactor `GLTFReader` nor `COLLADAReader`.
  - [x] Task 4.2. `AnimationSettingsTest`: defaults, limits and messages equal to those of `GLTFReader`.
- [x] **Task 5. Shared parts of scenes and a test scene** _(java)_ — `SceneParts.java`, helper `SceneSamples.java`, tests in `ScenePartsTest` (100% line and branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 5.1. Create `internal/core/SceneParts.java` with what both formats need: build an `AnimationChannel` from its target, interpolation and arrays; build an
    `AnimationTarget` from its five values; build a `TransformOperation` from its type, name and values; and the arrays of a channel in a fixed order for
    each interpolation (`HERMITE` and `CUBICSPLINE`: in and out tangents; `BEZIER`: start and end control times and values).
  - [x] Task 5.2. Create the test helper `src/test/java/com/irurueta/geometry/io/SceneSamples.java`: a scene with every transform type, every operation, the three camera
    types (infinite far, no aspect ratio), a hidden node, null and non-ASCII names, two materials with equal content, a skin, morph weights, and channels of every
    property and interpolation, with partial colours and weights. And chunks of it: rigid, skinned, morphed, both, with and without palette.
  - [x] Task 5.3. In the same helper, `assertSameScene` (structure) and `assertSamePoses` (every matrix, joint matrix, camera, colour, opacity, visibility and weight
    of `ScenePose` at several times).
  - [x] Task 5.4. `ScenePartsTest`: each interpolation, target and operation goes and comes back; wrong arrays are rejected.

### Group 2 — Scenes in each format

Parallelizable: yes — one task edits `internal/binary` and the other `internal/json`

- [x] **Task 6. Encode and decode scenes in binary v3** _(java)_ — `BinaryV3Format.java`, `BinaryV3Writer.java`, `BinaryV3Decoder.java`, `BinaryV3SceneWriter.java`, `BinaryV3SceneDecoder.java`; tests in `BinaryV3SceneWriterTest`, `BinaryV3SceneDecoderTest` (BinaryV3SceneWriter 100% line and branch, BinaryV3SceneDecoder 99.1% line, 98.0% branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 6.1. Add the section types, semantics and codes of the tables above to `BinaryV3Format.java`.
  - [x] Task 6.2. Create `BinaryV3SceneWriter.java`, which writes the sections through the section and `put*` helpers of `BinaryV3Writer` (now package-private). In
    `BinaryV3Writer.java` add `setScene(Scene, SceneReferences)`, which registers the scene materials first and without merging, and write in `finish()` the sections
    and their TOC entries after the textures. Without a scene no byte changes.
  - [x] Task 6.3. Create `BinaryV3SceneDecoder.java`. `BinaryV3Decoder.readScene()` visits the entries after the textures, skips unknown types, checks each CRC, and
    returns null if there is no scene. Materials of the scene are the instances of `materials`, which chunks share.
  - [x] Task 6.4. Tests `BinaryV3SceneWriterTest` and `BinaryV3SceneDecoderTest`: `SceneSamples` in both byte orders, with and without CRC; unknown section; repeated scene;
    truncated section; huge counts (no `OutOfMemoryError`); wrong references, codes and CRC; empty scene; alignment of every section.
- [x] **Task 7. Encode and decode scenes in JSON v2** _(java)_ — `JsonV2SceneWriter.java`, `JsonV2SceneParser.java`, `JsonV2Format.java`, `JsonV2Writer.java`, `JsonV2Parser.java`, `JsonGeometryParser.java`, `AbstractJsonGeometryParser.java`; tests in `JsonV2SceneWriterTest`, `JsonV2SceneParserTest` (new JSON classes 100% line and branch, JsonV2Parser 98.8% line, 91.5% branch), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 7.1. Add the names to `JsonV2Format.java`. Create `JsonV2SceneWriter.java`, which writes in pieces and never builds the whole text of the keyframes in the
    heap. `JsonV2Writer.setScene(Scene, SceneReferences)` is called before `beginChunks()` and registers the scene materials first and without merging.
  - [x] Task 7.2. `finish()` writes `scene` between `materials` and `chunkCount`; `footerOffset` stays last.
  - [x] Task 7.3. Create `JsonV2SceneParser.java`. `JsonV2Parser` records the position of `scene`, also in files without `footerOffset`, and `readScene()` parses it after the
    materials. Members can be in any order and unknown ones are skipped; repeated ones are an error. Version 1 has no scene.
  - [x] Task 7.4. Tests `JsonV2SceneWriterTest` and `JsonV2SceneParserTest`: `SceneSamples`; members in another order; unknown and repeated members; missing members;
    malformed UTF-8; wrong references; `scene` before `materials` or `chunks`; a file without footer.

### Group 3 — Chunks in each format

Parallelizable: yes — one task edits `internal/binary` and the other `internal/json`

- [x] **Task 8. Store the animated data of chunks in binary v3** _(java)_ — `BinaryV3Writer.java`, `BinaryV3Decoder.java`, `BinaryV3Format.java`, `BinaryV3ChunkAnimationWriter.java`, `BinaryV3ChunkAnimationDecoder.java`; tests in `BinaryV3WriterTest`, `BinaryV3DecoderTest` (line/branch: writer 100/98.0%, decoder 99.5/99.4%, ChunkAnimationWriter 100/95.5%, ChunkAnimationDecoder 100/99.1%), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 8.1. `BinaryV3Writer.writeChunk` adds the semantics 11 to 17 only if there is a scene. A palette value over 65535 is a `GeometryDataException`.
    Move the building of attributes to a helper class if the method or the class gets too long for the quality rules.
  - [x] Task 8.2. In `BinaryV3Decoder.java` add `setAnimationEnabled(boolean)`. Disabled, semantics over 10 are skipped as today. Enabled, they are validated (type,
    components, count, offset, repetitions, influences up to the size of the section) and `readStoredAnimation()` gives the `StoredAnimation` of the last
    chunk read with `readStoredChunk`, or null.
  - [x] Task 8.3. `readAnimation(StoredAnimation, DataChunk)` sets the influences, palette and morph targets of a chunk that fits.
  - [x] Task 8.4. Tests in `BinaryV3WriterTest` and `BinaryV3DecoderTest` (add only), and `BinaryV3TestFileBuilder` for broken files: each chunk of `SceneSamples`, each kind of
    wrong descriptor, targets without normals or positions, and joints without weights.
- [x] **Task 9. Store the animated data of chunks in JSON v2** _(java)_ — `JsonV2Writer.java`, `JsonV2Format.java`, `JsonV2Parser.java`, `AbstractJsonGeometryParser.java`, `JsonGeometryParser.java`, `JsonChunkStager.java`, `JsonMorphTarget.java`; tests in `JsonV2WriterTest`, `JsonV2ParserTest`, `JsonV1ParserTest` (line/branch: JsonV2Writer 100/98.1%, JsonV2Parser 98.8/90.9%, AbstractJsonGeometryParser 99.1/98.7%, JsonChunkStager 98.8/94.6%, JsonMorphTarget 96.7/92.3%), no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 9.1. `JsonV2Writer.writeChunk` writes the new members only if there is a scene, as numbers or base64.
  - [x] Task 9.2. `AbstractJsonGeometryParser` and `JsonV2Parser`: add `setAnimationEnabled(boolean)`. Disabled, `chunkKey` returns null for the new members, so they are
    skipped. Enabled, `readChunkMember` reads them. `ChunkResult` gets a `StoredAnimation` (keep a constructor with its two current components).
  - [x] Task 9.3. `JsonChunkStager` stages joints as `u16`, weights and deltas, and `fill` and `describe` carry them. `influencesPerVertex` may come after the arrays:
    lengths are checked at the end of the chunk.
  - [x] Task 9.4. Tests in `JsonV2WriterTest` and `JsonV2ParserTest` (add only): numbers and base64, staged and not staged, members in another order, wrong lengths and
    values out of range, and new members ignored in version 1.

### Group 4 — Readers and writers

Parallelizable: yes — one task edits the binary classes and the other the JSON ones; only Task 10 edits `AnimatableReader`

- [x] **Task 10. Scenes in `BinaryWriter` and `BinaryReader`** _(java)_ — `BinaryWriter.java`, `BinaryReader.java`, `AnimatableReader.java`; tests in `BinaryReaderTest`, `BinaryWriterTest`, helper `SceneTestSources.java`; full suite green (12778 tests, 0 failures); line/branch coverage BinaryReader 98.6/96.7%, BinaryWriter 99.7/95.2%; no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 10.1. `BinaryWriter.writeVersion3`: if there is a scene, create `SceneReferences` after `readChunks()` and `writeDeclaredTextures()`, with
    `reader instanceof AnimatableReader r ? r.getScene() : null`, and pass it to `BinaryV3Writer`. Version 2 ignores the scene.
  - [x] Task 10.2. `BinaryReader implements AnimatableReader` with `AnimationSettings`. `readV3()` reads the scene after the materials. `getScene()` is null for a
    static reading, version 2, a file without a scene and a failed `read()`, as the interface says.
  - [x] Task 10.3. `BinaryV3ReaderIterator`: a chunk that fits is read, then `ChunkInfluences.adapt`, then `JointPalette.compact` if there is a limit. If it does not fit, by
    vertices or joints, use `ChunkSplitter` with the stored arrays. Node and skin are set in every piece, and joints that the skin does not have are an error.
    Update the Javadoc of `AnimatableReader`, which lists its readers.
  - [x] Task 10.4. AC2: `BinaryWriterTest` checks that `setScene(null)`, and an animated source without `setScene`, write the same bytes as a writer that never
    heard of scenes (comparison with stored digests of `develop`, computed in this task for small fixtures).
  - [x] Task 10.5. AC1 and AC4 in `BinaryReaderTest`: `SceneSamples` with `assertSameScene` and `assertSamePoses`, in both byte orders and with CRC; and the static
    reading, whose chunks have no node, skin, joints nor morph targets, and the same arrays and transform.
  - [x] Task 10.6. AC3: a generated skinned and morphed grid of more than 65535 vertices with 6 influences, read with 65535, with no limit, and with a joint
    limit. At several times, vertices with the same rest position in different chunks have the same position (`ChunkMorpher`, then `ChunkSkinner`), and all of them
    are equal to those of the original chunk.
  - [x] Task 10.7. Other tests: the settings and their locks, conversion of `gltf/` and `collada/` samples with skins and morphs, a scene with a simplifier, a removed
    texture in a scene material, and a corrupted CRC of a scene section (error in an animated reading, not in a static one).
- [x] **Task 11. Scenes in `JsonWriter` and `JsonReader`** _(java)_ — `JsonWriter.java`, `JsonReader.java`, `SceneChunks.java` (shared with `BinaryReader.java`); tests in `JsonReaderTest`, `JsonWriterTest`, `SceneChunksTest`, `BinaryReaderTest`, helper `SceneTestSources.java`; full suite green (12778 tests, 0 failures); line/branch coverage JsonReader 99.0/95.2%, JsonWriter 99.7/97.0%, SceneChunks 100/100%; no new Checkstyle/PMD/CPD/SpotBugs issues.
  - [x] Task 11.1. `JsonWriter.writeMeshV2` creates `SceneReferences` after `writeDeclaredTextures()` and before `beginChunks()`. Version 1 ignores the scene.
  - [x] Task 11.2. `JsonReader implements AnimatableReader` with `AnimationSettings`. `startReading()` reads the scene after the materials.
  - [x] Task 11.3. `readFromDocument()`: a chunk that fits by vertices is adapted and compacted; if it uses too many joints, `ChunkRestager` stages it and
    `ChunkSplitter` divides it. The temporary file is released in every path, also after a failure or `close()`.
  - [x] Task 11.4. AC2 in `JsonWriterTest`, as in Task 10.4, with numbers and base64.
  - [x] Task 11.5. AC1 and AC4 in `JsonReaderTest`, with numbers and base64, and a big chunk with the limits of Task 10.6.
  - [x] Task 11.6. If the settings of both readers are reported by CPD, use `CPD-OFF` with its rationale, as `COLLADAReader` does.

### Group 5 — Acceptance across formats

Parallelizable: yes — it is a single task

- [x] **Task 12. Check conversions between both formats** _(java)_ — tests in `FormatConversionTest` (add only: an authored glTF with every feature of AC1 and 9 samples); no main code changed, so coverage is unchanged; full suite green (12788 tests, 0 failures, 2 skipped), test Checkstyle 0, test Javadoc without errors.
  - [x] Task 12.1. In `FormatConversionTest` (add only): glTF to binary to JSON to binary with a scene gives the same poses at several times.
  - [x] Task 12.2. Check if the two binary files of Task 12.1 have the same bytes, as the documentation claims for files without a scene. The quaternion of a
    `NodeTransform` is normalised again when it is read, so its last bit can change. If it does, compare matrices within 1e-12 and tell Task 14 to limit the claim
    to files without a scene; do not change `NodeTransform`.
  - **Outcome of 12.2: the two binary files do NOT always have the same bytes.** Lengths are equal and matrices are equal within 1e-12; 5 of 10 sources
    differ in the last bit of some doubles (RiggedSimple, RiggedFigure, InterpolationTest: scene section; CubeVisibility, AnimatedColorsCube: chunk
    transforms), and the other 5 are byte equal. The CRCs of those sections differ with them. Two causes: the quaternion normalisation of
    `NodeTransform`, and `ProjectiveTransformation3D(Matrix)`, which normalises the matrix each time a chunk transform is read.
  - **Task 14 must limit the claim more than planned**: the second cause also applies without a scene (checked: `CubeVisibility.glb` converted to binary,
    then binary to binary against binary to JSON to binary, static readers, differs in 6 bytes; the decoders of chunk transforms are not changed by this
    branch). So "binary v3 to JSON v2 and back gives the same bytes" (`format-binary.adoc`, `format-json.adoc`) must say that it does not hold for scenes,
    and that the last bit of a chunk transform can change, with or without a scene.

### Group 6 — Verification and documentation

Parallelizable: no — the documentation has the results of the measurements, and the captures need the finished readers

- [x] **Task 13. Measure and check the whole project** _(java)_ — 160/160 no-scene files equal to develop; 36 scene files read by develop equal to a static reading; static times and heap equal to develop within noise; 12788 tests, 98.87% line, 95.33% branch; Checkstyle, PMD, CPD, SpotBugs at 0, Javadoc without errors; public API only grows as planned. CubeVisibility and InterpolationTest differ in the last bit of chunk transforms after v3 to JSON v2 to v3 with develop alone (pre-existing).
  - [x] Task 13.1. AC2: build `develop` in a temporary worktree outside of the repository, write files without a scene with both builds (binary v3 in both byte orders with
    and without CRC, binary v2, JSON v1, and JSON v2 with numbers and base64) and compare them byte by byte. Remove the worktree afterwards.
  - [x] Task 13.2. C2 and AC4: read files with a scene with the build of `develop`, and compare its chunks with those of a static reading of this branch.
  - [x] Task 13.3. Compare times and memory with `develop` for static writing and reading, with generated files (over 2 GB for reading), `-Xmx200m`, and faces in random
    order. They must not get worse beyond noise. Then measure a skinned and morphed file of millions of vertices, with and without limits.
  - [x] Task 13.4. Run the full build, Checkstyle (main and test), PMD, CPD, SpotBugs and the Javadoc commands of `CLAUDE.md`. All baselines stay at 0. Compare
    `javap -protected` of the public types with `develop`: the only additions are `GeometryWriter.getScene` and `setScene`, and the methods of `AnimatableReader` in
    `BinaryReader` and `JsonReader`.
  - [x] Task 13.5. Update in `CLAUDE.md` the number of tests, the coverage and, if they change, the uses of the irurueta classes.
- [x] **Task 14. Update the documentation** — format-binary, format-json, schema (58 files valid), conversion, animations, whats-new, plus stale statements in index, simplification and README; Antora build clean, 8 Mermaid diagrams valid.
  - [x] Task 14.1. Run `/iru-update-docs` for `format-binary.adoc` ("Additions to v3": sections, semantics, codes and byte layouts) and `format-json.adoc` (members, and an
    example). Both have how to write and read a scene, what a static reading gives, the limits and the measurements of Task 13.
  - [x] Task 14.2. Extend `docs/modules/ROOT/attachments/mesh-v2.schema.json` with `scene` and the new members of a chunk, and check files with and without a scene
    against it.
  - [x] Task 14.3. Update `conversion.adoc` (which formats keep scenes, skins and morph targets, and that the others still drop them without a report until #99),
    `animations.adoc` (readers, writing a scene, "Not read yet") and `whats-new.adoc` (Unreleased).
  - [x] Task 14.4. Build the site (`cd docs && npm run build`) and, if a diagram changes, validate Mermaid as in `CLAUDE.md`.
- [x] **Task 15. Capture evidence for the pull request** — 2 GIFs and 7 text files in the folder above; nothing posted.
  - [x] Task 15.1. In a temporary folder outside of the repository (`mktemp -d "${TMPDIR:-/tmp}/iru-evidence-98.XXXXXX"`), save as text the results of the tests of each
    criterion and the comparisons with `develop` of Tasks 13.1 and 13.2. Leave out user names and absolute paths of the machine.
  - [x] Task 15.2. Write a throwaway Java program there, never added to the repository because the library does not draw (C4), with only the compiled library and
    the JDK (`Graphics2D` and the GIF writer of `ImageIO`). Each frame draws what the readers, `AnimationSampler`, `ChunkMorpher` and `ChunkSkinner` give for
    its time, never positions computed apart. One looping GIF for each criterion, at most 800 pixels wide and 5 MB, with the time in each frame:
    - `ac1-formats.gif`: the original scene, the one read from binary v3 and the one read from JSON v2, side by side, with the largest distance to the original.
    - `ac3-chunks.gif`: the skinned and morphed grid of more than 65535 vertices, read from binary, with a colour for each chunk, so that a gap would be seen.
  - [x] Task 15.3. Open several frames of each GIF and check that they move and show what they claim. If one is wrong, look for the cause in the library before
    changing the program.
  - [x] Task 15.4. Add to the Task summary, right after the `Evidence:` line, `Evidence captures: <path of the folder>`. Only capture: do not post, push or comment.
