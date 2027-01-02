/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.irurueta.geometry.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.irurueta.geometry.io.internal.usd.USDASceneReader;
import com.irurueta.geometry.io.internal.usd.USDCTestLayer;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipFile;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks that a binary (USDC) layer gives the same chunks and scene as the equivalent text (USDA) layer, static and
 * animated, without any tolerance. It is a test class without a class of its own, because what it checks is a property
 * of the reading as a whole, across {@link USDZReader} and the parsers of both encodings, over fixtures that other
 * tools wrote: the conversions of {@code usdcat} and the packages described in {@code usd/usd-samples.md}.
 */
class USDCReadingTest {

    /**
     * Folder of the fixtures.
     */
    private static final String FOLDER = "usd/";

    /**
     * Name of the file that describes the files of other tools.
     */
    private static final String DESCRIPTION = "usd-samples.md";

    /**
     * A float as some layers written by hand have it, with more digits than a float keeps.
     */
    private static final String LONG_FLOAT = "0.70710678";

    /**
     * The shortest form of that float, which is what a binary layer can give back.
     */
    private static final String SHORTEST_FLOAT = "0.70710677";

    /**
     * A negative zero as {@code usdcat} writes it.
     */
    private static final String NEGATIVE_ZERO = "-0(?![.\\d])";

    /**
     * Number of intervals in which an animation is sampled.
     */
    private static final int SAMPLED_INTERVALS = 40;

    /**
     * Number of floats of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Side of the image of the textured fixture, in pixels.
     */
    private static final int IMAGE_SIDE = 2;

    /**
     * Number of bytes of the magic and of the version of a binary layer.
     */
    private static final int VERSION_END = 11;

    /**
     * Position of the minor version in a binary layer.
     */
    private static final int MINOR_POSITION = 9;

    /**
     * Minor version of the layers with relocates.
     */
    private static final int RELOCATES_MINOR = 11;

    /**
     * Minor version of the layers with splines.
     */
    private static final int SPLINE_MINOR = 12;

    /**
     * Start of the line of the spline of the fixture.
     */
    private static final String SPLINE = "    custom double curve.spline";

    /**
     * Code of the type of a token in a binary layer.
     */
    private static final int TOKEN_TYPE = 11;

    /**
     * Code of the spec of an attribute in a binary layer.
     */
    private static final int ATTRIBUTE_SPEC = 1;

    /**
     * Code of the spec of the pseudo-root in a binary layer.
     */
    private static final int ROOT_SPEC = 7;

    /**
     * Code of the spec of a relationship in a binary layer.
     */
    private static final int RELATIONSHIP_SPEC = 8;

    /**
     * Header of an explicit list of paths.
     */
    private static final int EXPLICIT_LIST = 3;

    /**
     * Number of prims of each type of a layer with shared arrays.
     */
    private static final int SHARING_PRIMS = 3;

    /**
     * Number of triangles and of segments of those prims, enough for their arrays to be shared.
     */
    private static final int TRIANGLES = 300;

    /**
     * Number of coordinates of a point and of corners of a triangle.
     */
    private static final int XYZ = 3;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that a converted layer gives the chunks and the scene of its text.
     *
     * @param name     name of the fixtures, without prefix and extension.
     * @param animated true to read with animation.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @CsvSource({"animated-nodes,false", "animated-nodes,true", "animated-scene,false", "animated-scene,true",
            "array-types,false", "array-types,true", "skeleton,false", "skeleton,true", "skinned-morphed,false",
            "skinned-morphed,true", "static-scene,false", "static-scene,true", "vertex-animation,false",
            "vertex-animation,true", "geometry,false", "geometry,true", "blocked,false"})
    void read_whenConvertedLayer_givesTheChunksAndSceneOfItsText(final String name, final boolean animated)
            throws Exception {
        // a float of these two layers has more digits than a binary layer keeps
        final var source = Files.readString(TestFiles.get(FOLDER + "authored-" + name + ".usda").toPath());
        final var text = Files.writeString(tempDir.resolve(name + ".usda"),
                source.replace(LONG_FLOAT, SHORTEST_FLOAT)).toFile();

        assertSameReading(text, TestFiles.get(FOLDER + "usdcat-" + name + ".usdc"), animated);
    }

    /**
     * Checks that only the layers that are said to need it have a float that has to be written in shortest form.
     *
     * @throws IOException never happens.
     */
    @Test
    void fixtures_whenWithALongFloat_areOnlyThoseWithASkeleton() throws IOException {
        final var files = TestFiles.get(FOLDER).listFiles(file -> file.getName().endsWith(".usda"));
        assertNotNull(files);

        final var names = new ArrayList<String>();
        for (final var file : files) {
            if (Files.readString(file.toPath()).contains(LONG_FLOAT)) {
                names.add(file.getName());
            }
        }

        assertEquals(List.of("authored-skeleton.usda", "authored-skinned-morphed.usda"),
                names.stream().sorted().toList());
    }

    /**
     * Checks that a textured material delivers the same image and gives the same material.
     *
     * @param animated true to read with animation.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenTexturedLayer_deliversTheImageOfItsText(final boolean animated) throws Exception {
        final var image = tempDir.resolve("checker.png");
        ImageIO.write(new BufferedImage(IMAGE_SIDE, IMAGE_SIDE, BufferedImage.TYPE_INT_RGB), "png",
                image.toFile());
        final var text = Files.copy(TestFiles.get(FOLDER + "authored-geometry.usda").toPath(),
                tempDir.resolve("geometry.usda")).toFile();
        final var crate = Files.copy(TestFiles.get(FOLDER + "usdcat-geometry.usdc").toPath(),
                tempDir.resolve("geometry.usdc")).toFile();

        final var expected = delivered(text, animated);
        final var actual = delivered(crate, animated);

        assertArrayEquals(Files.readAllBytes(image), expected);
        assertArrayEquals(expected, actual);
    }

    /**
     * Checks that a blocked sample of an animated reading fails in both encodings for the same reason.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenSampleIsBlocked_failsAsItsText() throws Exception {
        assertSameFailure(TestFiles.get(FOLDER + "authored-blocked.usda"),
                TestFiles.get(FOLDER + "usdcat-blocked.usdc"), true, "blocked sample at time 5.0");
    }

    /**
     * Checks that what a text layer rejects is rejected in its conversion.
     *
     * @param animated true to read with animation.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenLayerIsUnsupported_failsAsItsText(final boolean animated) throws Exception {
        assertSameFailure(TestFiles.get(FOLDER + "authored-value-types.usda"),
                TestFiles.get(FOLDER + "usdcat-value-types.usdc"), animated, "Unsupported construct: subLayers");
    }

    /**
     * Checks that the comparison of these tests tells two readings apart.
     */
    @Test
    void read_whenDifferentLayers_isToldApartByTheComparison() {
        assertThrows(AssertionError.class, () -> assertSameReading(
                TestFiles.get(FOLDER + "authored-animated-nodes.usda"),
                TestFiles.get(FOLDER + "usdcat-skeleton.usdc"), true));
    }

    /**
     * Checks that a package written by another tool gives the chunks and the scene of the text that {@code usdcat}
     * writes for it.
     *
     * @param name     name of the package, without extension.
     * @param animated true to read with animation.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @CsvSource({"AnimatedTriangle,false", "AnimatedTriangle,true", "BoxAnimated,false", "BoxAnimated,true",
            "RiggedSimple,false", "RiggedSimple,true"})
    void read_whenPackageOfAnotherTool_givesTheChunksAndSceneOfItsText(final String name, final boolean animated)
            throws Exception {
        final var packaged = TestFiles.get(FOLDER + name + ".usdz");
        try (var zip = new ZipFile(packaged); var in = zip.getInputStream(zip.entries().nextElement())) {
            assertTrue(new String(in.readNBytes(VERSION_END), StandardCharsets.ISO_8859_1).startsWith("PXR-USDC"));
        }

        // usdcat writes a negative zero as -0, which text reads as a positive zero. The values that are kept as double
        // are written with a decimal point, which keeps their sign. Float arrays drop it in both encodings
        final var source = Files.readAllLines(TestFiles.get(FOLDER + "usdcat-" + name + ".usda").toPath());
        final var text = Files.write(tempDir.resolve(name + ".usda"), source.stream()
                .map(line -> line.contains("normals") ? line : line.replaceAll(NEGATIVE_ZERO, "-0.0")).toList());

        assertSameReading(text.toFile(), packaged, animated);
    }

    /**
     * Checks that every file of another tool, and every text made from it, is described with its licence.
     *
     * @throws IOException never happens.
     */
    @Test
    void description_whenAnyFileOfAnotherTool_namesIt() throws IOException {
        final var description = Files.readString(TestFiles.get(FOLDER + DESCRIPTION).toPath());
        final var files = TestFiles.get(FOLDER).listFiles(file -> !file.getName().startsWith("."));
        assertNotNull(files);

        var others = 0;
        for (final var file : files) {
            final var name = file.getName();
            if (!DESCRIPTION.equals(name) && !name.startsWith("authored-") && !name.startsWith("usdz-")
                    && !(name.startsWith("usdcat-") && name.endsWith(".usdc"))) {
                assertTrue(description.contains("`" + name + "`"), name);
                others++;
            }
        }
        assertTrue(others > 0);
    }

    /**
     * Checks that every file licensed with CC BY 4.0 has its author and licence in its row of the description.
     *
     * @param name name of the file.
     * @throws IOException never happens.
     */
    @ParameterizedTest
    @ValueSource(strings = {"BoxAnimated.usdz", "usdcat-BoxAnimated.usda", "RiggedSimple.usdz",
            "usdcat-RiggedSimple.usda"})
    void description_whenFileNeedsAttribution_hasAuthorAndLicence(final String name) throws IOException {
        final var row = Files.readAllLines(TestFiles.get(FOLDER + DESCRIPTION).toPath()).stream()
                .filter(line -> line.startsWith("| `" + name + "`")).findFirst().orElseThrow();

        assertTrue(row.contains("Cesium"));
        assertTrue(row.contains("https://creativecommons.org/licenses/by/4.0/"));
    }

    /**
     * Checks that a conversion of a version over 0.8.0, which {@code usdcat} writes when the content needs it, is read
     * as its text.
     *
     * @param name  name of the fixtures.
     * @param minor minor version of the binary layer.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @CsvSource({"version-timecode,9", "version-path-expression,10"})
    void read_whenLaterVersion_givesTheChunksOfItsText(final String name, final int minor) throws Exception {
        final var crate = TestFiles.get(FOLDER + "usdcat-" + name + ".usdc");
        final var text = TestFiles.get(FOLDER + "authored-" + name + ".usda");

        assertEquals(minor, Files.readAllBytes(crate.toPath())[MINOR_POSITION]);
        for (final var animated : new boolean[]{false, true}) {
            assertSameReading(text, crate, animated);
        }
    }

    /**
     * Checks that a layer of version 0.12.0, which has a spline in an attribute that is not read, gives the chunks of
     * its text without the spline. The text parser rejects splines wherever they are.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenUnreadSpline_givesTheChunksOfTheTextWithoutIt() throws Exception {
        final var crate = TestFiles.get(FOLDER + "usdcat-version-spline.usdc");
        final var source = Files.readString(TestFiles.get(FOLDER + "authored-version-spline.usda").toPath());
        final var text = Files.writeString(tempDir.resolve("spline.usda"),
                source.substring(0, source.indexOf(SPLINE)) + "}\n").toFile();

        assertEquals(SPLINE_MINOR, Files.readAllBytes(crate.toPath())[MINOR_POSITION]);
        for (final var animated : new boolean[]{false, true}) {
            assertSameReading(text, crate, animated);
        }
    }

    /**
     * Checks that relocates that are not empty, which make {@code usdcat} write version 0.11.0, are rejected. The text
     * parser rejects them too, but for their syntax, so only the message of the binary layer names them.
     *
     * @param animated true to read with animation.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenRelocates_failsNamingThem(final boolean animated) throws Exception {
        final var crate = TestFiles.get(FOLDER + "usdcat-version-relocates.usdc");

        assertEquals(RELOCATES_MINOR, Files.readAllBytes(crate.toPath())[MINOR_POSITION]);
        for (final var file : List.of(TestFiles.get(FOLDER + "authored-version-relocates.usda"), crate)) {
            try (var reader = new USDZReader(file)) {
                reader.setAnimationEnabled(animated);

                final var e = assertThrows(GeometryDataException.class, () -> readAll(reader));

                assertEquals(file.equals(crate), e.getMessage().endsWith("Unsupported construct: relocates"),
                        e.getMessage());
            }
        }
    }

    /**
     * Checks that a layer of version 0.11.0 that can be read is read. {@code usdcat} only writes that version for
     * relocates that are not empty, which are rejected, so the version of another layer is changed.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenVersionWithRelocatesAndNone_givesTheChunksOfItsText() throws Exception {
        final var bytes = Files.readAllBytes(TestFiles.get(FOLDER + "usdcat-static-scene.usdc").toPath());
        bytes[MINOR_POSITION] = RELOCATES_MINOR;
        final var crate = Files.write(tempDir.resolve("relocates.usdc"), bytes).toFile();

        assertSameReading(TestFiles.get(FOLDER + "authored-static-scene.usda"), crate, false);
    }

    /**
     * Checks that prims and samples that share the arrays of a binary layer give the same as with a copy of each array,
     * and that the shared arrays are staged once.
     *
     * @param animated true to read with animation.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenArraysAreShared_givesTheSameAndStagesThemOnce(final boolean animated) throws Exception {
        final var copied = Files.write(tempDir.resolve("copied.usdc"), sharingLayer(false)).toFile();
        final var shared = Files.write(tempDir.resolve("shared.usdc"), sharingLayer(true)).toFile();

        assertSameReading(copied, shared, animated);
        assertEquals(stagedBytes(copied, animated), SHARING_PRIMS * stagedBytes(shared, animated));
    }

    /**
     * Reads a layer with a textured material and returns the image that is delivered.
     *
     * @param file     layer.
     * @param animated true to read with animation.
     * @return bytes of the image.
     * @throws Exception if reading fails.
     */
    private byte[] delivered(final File file, final boolean animated) throws Exception {
        final var target = tempDir.resolve(file.getName() + ".image" + animated);
        final var listener = mock(USDZReaderListener.class);
        when(listener.onTextureReceived(any(), anyInt(), anyInt(), anyInt())).thenReturn(target.toFile());
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

        try (var reader = new USDZReader(file, listener)) {
            reader.setAnimationEnabled(animated);
            final var chunks = readAll(reader);
            assertTrue(chunks.stream().anyMatch(chunk -> chunk.getMaterial() != null
                    && chunk.getMaterial().isBaseColorTextureMapAvailable()));
            if (animated) {
                assertDoesNotThrow(reader.getScene()::close);
            }
        }
        return Files.readAllBytes(target);
    }

    /**
     * Builds a layer with skinned meshes with a blend shape, curves and animated points, several of each.
     *
     * @param shared true if the prims of each type share their arrays, false if each one has its own copies.
     * @return bytes of the layer.
     */
    private static byte[] sharingLayer(final boolean shared) {
        final var layer = new USDCTestLayer();
        layer.spec("/", ROOT_SPEC, "primChildren", layer.tokenVector("root"), "startTimeCode",
                layer.doubleValue(0.0), "endTimeCode", layer.doubleValue(2.0), "timeCodesPerSecond",
                layer.doubleValue(1.0));
        final var identity = layer.floats(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1);
        prim(layer, "/root/skeleton", "Skeleton", Map.of("joints", new Value("token[]",
                layer.indexes(TOKEN_TYPE, "j")), "bindTransforms", new Value("matrix4d[]", identity),
                "restTransforms", new Value("matrix4d[]", identity)));
        final var children = new ArrayList<>(List.of("skeleton"));
        Map<String, Value> arrays = null;
        for (var i = 0; i < SHARING_PRIMS; i++) {
            if (arrays == null || !shared) {
                arrays = arrays(layer);
            }
            children.addAll(List.of("m" + i, "c" + i, "p" + i));
            final var mesh = "/root/m" + i;
            prim(layer, mesh + "/s", "BlendShape", Map.of("offsets", arrays.get("offsets")));
            final var properties = new TreeMap<String, Value>();
            for (final var name : List.of("faceVertexCounts", "faceVertexIndices", "points", "normals", "primvars:st",
                    "primvars:st:indices", "primvars:skel:jointIndices", "primvars:skel:jointWeights")) {
                properties.put(name, arrays.get(name));
            }
            properties.put("skel:blendShapes", new Value("token[]", layer.indexes(TOKEN_TYPE, "s")));
            prim(layer, mesh, "Mesh", properties, "primChildren", layer.tokenVector("s"));
            relationship(layer, mesh + ".skel:blendShapeTargets", mesh + "/s");
            relationship(layer, mesh + ".skel:skeleton", "/root/skeleton");
            prim(layer, "/root/c" + i, "BasisCurves", Map.of("type", new Value("token", layer.tokenValue("linear")),
                    "curveVertexCounts", arrays.get("curveVertexCounts"), "points", arrays.get("curvePoints")));
            layer.prim("/root/p" + i, "typeName", layer.tokenValue("Points"), "properties",
                    layer.tokenVector("points"));
            final var first = arrays.get("firstSample").rep();
            layer.spec("/root/p" + i + ".points", ATTRIBUTE_SPEC, "typeName", layer.tokenValue("point3f[]"),
                    "timeSamples", layer.timeSamples(new double[]{0.0, 1.0, 2.0}, first,
                            arrays.get("secondSample").rep(), first));
        }
        layer.prim("/root", "typeName", layer.tokenValue("SkelRoot"), "primChildren",
                layer.tokenVector(children.toArray(String[]::new)));
        return layer.build();
    }

    /**
     * Writes the arrays of a prim of each type of a layer.
     *
     * @param layer layer.
     * @return arrays by the name of their attribute.
     */
    private static Map<String, Value> arrays(final USDCTestLayer layer) {
        final var corners = TRIANGLES * XYZ;
        final var counts = new int[TRIANGLES];
        Arrays.fill(counts, XYZ);
        final var segments = new int[TRIANGLES];
        Arrays.fill(segments, 2);
        final var indices = new int[corners];
        final var textureIndices = new int[corners];
        final var weights = new float[corners];
        Arrays.fill(weights, 1.0f);
        for (var i = 0; i < corners; i++) {
            indices[i] = corners - 1 - i;
            textureIndices[i] = i % TRIANGLES;
        }
        final var vertex = layer.tokenValue("vertex");
        final var result = new TreeMap<String, Value>();
        result.put("faceVertexCounts", new Value("int[]", layer.ints(counts)));
        result.put("faceVertexIndices", new Value("int[]", layer.ints(indices)));
        result.put("points", new Value("point3f[]", layer.floats(ramp(corners * XYZ, 1.0f))));
        result.put("normals", new Value("normal3f[]", layer.floats(ramp(corners * XYZ, 2.0f))));
        result.put("offsets", new Value("vector3f[]", layer.floats(ramp(corners * XYZ, 0.5f))));
        result.put("primvars:st", new Value("texCoord2f[]", layer.floats(ramp(TRIANGLES * 2, 0.5f)),
                "interpolation", vertex));
        result.put("primvars:st:indices", new Value("int[]", layer.ints(textureIndices)));
        result.put("primvars:skel:jointIndices", new Value("int[]", layer.ints(new int[corners]),
                "elementSize", layer.intValue(1), "interpolation", vertex));
        result.put("primvars:skel:jointWeights", new Value("float[]", layer.floats(weights),
                "elementSize", layer.intValue(1), "interpolation", vertex));
        result.put("curveVertexCounts", new Value("int[]", layer.ints(segments)));
        result.put("curvePoints", new Value("point3f[]", layer.floats(ramp(TRIANGLES * 2 * XYZ, 0.25f))));
        result.put("firstSample", new Value("point3f[]", layer.floats(ramp(corners * XYZ, 1.5f))));
        result.put("secondSample", new Value("point3f[]", layer.floats(ramp(corners * XYZ, -1.0f))));
        return result;
    }

    /**
     * Creates values that grow.
     *
     * @param count number of values.
     * @param step  difference between two values.
     * @return the values.
     */
    private static float[] ramp(final int count, final float step) {
        final var result = new float[count];
        for (var i = 0; i < count; i++) {
            // the remainder avoids triangles whose vertices are in a line
            result[i] = step * (i + i * i % XYZ);
        }
        return result;
    }

    /**
     * Adds a prim with attributes to a layer.
     *
     * @param layer      layer.
     * @param path       path of the prim.
     * @param type       type of the prim.
     * @param attributes attributes by their name. The relationships of a mesh are added to its properties.
     * @param fields     other fields of the prim.
     */
    private static void prim(final USDCTestLayer layer, final String path, final String type,
                             final Map<String, Value> attributes, final Object... fields) {
        final var names = new ArrayList<>(attributes.keySet());
        if ("Mesh".equals(type)) {
            names.addAll(List.of("skel:blendShapeTargets", "skel:skeleton"));
        }
        final var all = new ArrayList<>(List.<Object>of("typeName", layer.tokenValue(type), "properties",
                layer.tokenVector(names.toArray(String[]::new))));
        all.addAll(Arrays.asList(fields));
        layer.prim(path, all.toArray());
        attributes.forEach((name, value) -> {
            final var content = new ArrayList<>(List.<Object>of("typeName", layer.tokenValue(value.type()), "default",
                    value.rep()));
            content.addAll(Arrays.asList(value.metadata()));
            layer.spec(path + "." + name, ATTRIBUTE_SPEC, content.toArray());
        });
    }

    /**
     * Adds a relationship to a layer.
     *
     * @param layer  layer.
     * @param path   path of the relationship.
     * @param target path of its target.
     */
    private static void relationship(final USDCTestLayer layer, final String path, final String target) {
        layer.spec(path, RELATIONSHIP_SPEC, "targetPaths", layer.pathList(EXPLICIT_LIST, target));
    }

    /**
     * Gets the size of the temporary file of the arrays of a layer.
     *
     * @param file     layer.
     * @param animated true to read with animation.
     * @return number of bytes.
     * @throws Exception if reading fails.
     */
    private static long stagedBytes(final File file, final boolean animated) throws Exception {
        final var reader = animated ? new USDASceneReader(true, XYZ) : new USDASceneReader();
        try (var model = reader.read(file.toPath(), 0, file.length(), position -> {
        })) {
            return model.getStaging().position();
        }
    }

    /**
     * Reads both files and checks that they give the same chunks, scene and deformed geometry.
     *
     * @param expectedFile file of reference.
     * @param actualFile   file to be compared.
     * @param animated     true to read with animation.
     * @throws Exception if reading fails.
     */
    private static void assertSameReading(final File expectedFile, final File actualFile, final boolean animated)
            throws Exception {
        try (var expectedReader = new USDZReader(expectedFile); var actualReader = new USDZReader(actualFile)) {
            expectedReader.setAnimationEnabled(animated);
            actualReader.setAnimationEnabled(animated);

            final var expected = readAll(expectedReader);
            final var actual = readAll(actualReader);

            // only the fixture of the array types has no geometry: the others cannot be equal by giving nothing
            assertEquals(expectedFile.getName().contains("array-types"), expected.isEmpty());

            // chunks are compared with every field they have, and so are the nodes and skins that they refer to
            assertSame("chunks", expected, actual, new IdentityHashMap<>());
            if (animated) {
                try (var expectedScene = expectedReader.getScene(); var actualScene = actualReader.getScene()) {
                    assertSame("scene", expectedScene, actualScene, new IdentityHashMap<>());
                    assertSameSamples(expectedScene, expected, actualScene, actual);
                }
            }
        }
    }

    /**
     * Checks that both scenes give the same poses and deformed geometry at several times.
     *
     * @param expectedScene scene of reference.
     * @param expected      chunks of reference.
     * @param actualScene   scene to be compared.
     * @param actual        chunks to be compared.
     */
    private static void assertSameSamples(final Scene expectedScene, final List<DataChunk> expected,
                                          final Scene actualScene, final List<DataChunk> actual) {
        if (expectedScene.getAnimations().isEmpty()) {
            return;
        }
        final var animation = expectedScene.getAnimations().getFirst();
        final var duration = animation.getDuration();
        final var expectedPose = new ScenePose(expectedScene);
        final var actualPose = new ScenePose(actualScene);
        final var expectedSampler = new AnimationSampler(expectedScene, animation);
        final var actualSampler = new AnimationSampler(actualScene, actualScene.getAnimations().getFirst());
        for (var i = -1; i <= SAMPLED_INTERVALS + 1; i++) {
            final var time = i * duration / SAMPLED_INTERVALS;
            expectedSampler.sample(time, expectedPose);
            actualSampler.sample(time, actualPose);
            final var expectedMatrix = new float[MATRIX_VALUES];
            final var actualMatrix = new float[MATRIX_VALUES];
            for (var node = 0; node < expectedScene.getNodeCount(); node++) {
                expectedPose.getGlobalMatrix(node, expectedMatrix, 0);
                actualPose.getGlobalMatrix(node, actualMatrix, 0);
                assertArrayEquals(expectedMatrix, actualMatrix, "node " + node + " at " + time);
            }
            for (var c = 0; c < expected.size(); c++) {
                final var first = deformed(expected.get(c), expectedPose, time);
                final var second = deformed(actual.get(c), actualPose, time);
                assertArrayEquals(first.get(0), second.get(0), "positions of chunk " + c + " at " + time);
                assertArrayEquals(first.get(1), second.get(1), "normals of chunk " + c + " at " + time);
            }
        }
    }

    /**
     * Deforms a chunk by its skin, its morph targets or its vertex animation.
     *
     * @param chunk chunk of an animated reading.
     * @param pose  pose.
     * @param time  time in seconds.
     * @return positions and normals.
     */
    private static List<float[]> deformed(final DataChunk chunk, final ScenePose pose, final double time) {
        final var positions = chunk.getVerticesCoordinatesData().clone();
        final var normals = chunk.getNormalsData() != null ? chunk.getNormalsData().clone() : new float[0];
        final var normalsResult = normals.length > 0 ? normals : null;
        if (chunk.getVertexAnimation() != null) {
            new ChunkVertexAnimator().animate(chunk, time, positions, 0, normalsResult, 0);
        } else if (chunk.getSkin() != null) {
            new ChunkSkinner().skin(chunk, pose, positions, 0, normalsResult, 0);
        } else if (!chunk.getMorphTargets().isEmpty()) {
            new ChunkMorpher().morph(chunk, pose, positions, 0, normalsResult, 0);
        }
        return List.of(positions, normals);
    }

    /**
     * Checks that both files fail for the same reason. Messages of text have the line too.
     *
     * @param text     text layer.
     * @param crate    binary layer.
     * @param animated true to read with animation.
     * @param reason   text that both messages end with.
     * @throws Exception if the readers cannot be created.
     */
    private static void assertSameFailure(final File text, final File crate, final boolean animated,
                                          final String reason) throws Exception {
        for (final var file : List.of(text, crate)) {
            try (var reader = new USDZReader(file)) {
                reader.setAnimationEnabled(animated);

                final var e = assertThrows(GeometryDataException.class, () -> readAll(reader));

                assertTrue(e.getMessage().endsWith(reason), e.getMessage());
            }
        }
    }

    /**
     * Reads all the chunks.
     *
     * @param reader reader.
     * @return chunks.
     * @throws Exception if reading fails.
     */
    private static List<DataChunk> readAll(final USDZReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Checks that two values are equal in every field, following references. Floating point values have to have the
     * same bits.
     *
     * @param path     path of the values, for messages.
     * @param expected value of reference.
     * @param actual   value to be compared.
     * @param visited  values that are already being compared.
     * @throws ReflectiveOperationException if a field cannot be read.
     */
    private static void assertSame(final String path, final Object expected, final Object actual,
                                   final Map<Object, Object> visited) throws ReflectiveOperationException {
        if (expected == null || actual == null) {
            assertTrue(expected == actual, path + ": " + expected + " and " + actual);
            return;
        }
        assertEquals(expected.getClass(), actual.getClass(), path);
        if (expected instanceof String || expected instanceof Number || expected instanceof Boolean
                || expected instanceof Character || expected instanceof Enum<?> || expected instanceof File) {
            assertEquals(expected, actual, path);
        } else if (expected instanceof final float[] values) {
            assertArrayEquals(values, (float[]) actual, path);
        } else if (expected instanceof final double[] values) {
            assertArrayEquals(values, (double[]) actual, path);
        } else if (expected instanceof final int[] values) {
            assertArrayEquals(values, (int[]) actual, path);
        } else if (expected instanceof final long[] values) {
            assertArrayEquals(values, (long[]) actual, path);
        } else if (expected instanceof final short[] values) {
            assertArrayEquals(values, (short[]) actual, path);
        } else if (expected instanceof final byte[] values) {
            assertArrayEquals(values, (byte[]) actual, path);
        } else if (expected instanceof final boolean[] values) {
            assertArrayEquals(values, (boolean[]) actual, path);
        } else if (visited.put(expected, actual) == null) {
            if (expected instanceof final Object[] values) {
                assertSame(path, Arrays.asList(values), Arrays.asList((Object[]) actual), visited);
            } else if (expected instanceof final List<?> values) {
                final var others = (List<?>) actual;
                assertEquals(values.size(), others.size(), path);
                for (var i = 0; i < values.size(); i++) {
                    assertSame(path + "[" + i + "]", values.get(i), others.get(i), visited);
                }
            } else if (expected instanceof final IdentityHashMap<?, ?> values) {
                // the keys of each reading are other objects, so entries are paired by their value
                assertSame(path, sortedByValue(values), sortedByValue((Map<?, ?>) actual), visited);
            } else if (expected instanceof final Map<?, ?> values) {
                final var others = (Map<?, ?>) actual;
                assertEquals(values.keySet(), others.keySet(), path);
                for (final var entry : values.entrySet()) {
                    assertSame(path + "{" + entry.getKey() + "}", entry.getValue(), others.get(entry.getKey()),
                            visited);
                }
            } else if (expected instanceof final Set<?> values) {
                assertEquals(values, actual, path);
            } else if (expected.getClass().getName().startsWith("com.irurueta.")) {
                assertSameFields(path, expected, actual, visited);
            } else {
                fail(path + ": do not know how to compare " + expected.getClass());
            }
        }
    }

    /**
     * Gets the values and keys of a map whose values are indices, sorted by index.
     *
     * @param map map.
     * @return value and key of each entry.
     */
    private static List<Object> sortedByValue(final Map<?, ?> map) {
        final var result = new ArrayList<>();
        map.entrySet().stream().sorted(Comparator.comparingInt(entry -> (Integer) entry.getValue()))
                .forEach(entry -> {
                    result.add(entry.getValue());
                    result.add(entry.getKey());
                });
        return result;
    }

    /**
     * Checks that the fields of two objects of a class are equal.
     *
     * @param path     path of the objects.
     * @param expected object of reference.
     * @param actual   object to be compared.
     * @param visited  values that are already being compared.
     * @throws ReflectiveOperationException if a field cannot be read.
     */
    private static void assertSameFields(final String path, final Object expected, final Object actual,
                                         final Map<Object, Object> visited) throws ReflectiveOperationException {
        for (Class<?> type = expected.getClass(); type != Object.class; type = type.getSuperclass()) {
            for (final Field field : type.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    assertSame(path + "." + field.getName(), field.get(expected), field.get(actual), visited);
                }
            }
        }
    }

    /**
     * Value of an attribute of a layer.
     *
     * @param type     type of the attribute.
     * @param rep      representation of the value.
     * @param metadata names and representations of the metadata, alternated.
     */
    private record Value(String type, long rep, Object... metadata) {
    }
}
