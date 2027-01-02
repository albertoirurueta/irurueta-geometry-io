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
package com.irurueta.geometry.io.internal.usd;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.TestFiles;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for {@link USDCStructure}. Apart from the fixtures, layers are built section by section, so that each one can
 * be made wrong.
 */
class USDCStructureTest {

    /**
     * Maximum heap that is enough for any layer of these tests.
     */
    private static final long MAX_MEMORY = Integer.MAX_VALUE;

    /**
     * Position of the version in the header.
     */
    private static final int VERSION_POSITION = 8;

    /**
     * Position of the offset of the table of contents in the header.
     */
    private static final int TOC_OFFSET_POSITION = 16;

    /**
     * Value of the only field of the built layer.
     */
    private static final long FIELD_VALUE = 0x400B000000000001L;

    /**
     * Number that is larger than any count of the built layer.
     */
    private static final int LARGE = 1000;

    /**
     * Number of tokens that need more than one buffer of decompressed data.
     */
    private static final int MANY_TOKENS = 3000;

    /**
     * Number of fields that need more than one buffer of decompressed data.
     */
    private static final int MANY_FIELDS = 2500;

    /**
     * Number of tokens of the built layer.
     */
    private static final int TOKEN_COUNT = 4;

    /**
     * Number of paths of the built layer.
     */
    private static final int PATH_COUNT = 3;

    /**
     * Number of sections of a layer.
     */
    private static final int SECTION_COUNT = 6;

    /**
     * Patch number of a version.
     */
    private static final byte PATCH = 5;

    /**
     * Maximum heap that is too small for the built layer.
     */
    private static final long SMALL_MEMORY = 200L;

    /**
     * Compressed size of a row that keeps the right one.
     */
    private static final long KEEP = -2L;

    /**
     * Element of the property of the built layer.
     */
    private static final int PROPERTY_POINTS = -2;

    /**
     * Jump of an entry without child nor sibling.
     */
    private static final int LEAF = -2;

    /**
     * Jump of an entry with a child only.
     */
    private static final int ONLY_CHILD = -1;

    /**
     * Folder for the files of the tests.
     */
    @TempDir
    private Path folder;

    /**
     * Every fixture gives the same paths, types of specs and fields as the reference decoder.
     *
     * @param name file of the fixture.
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"usdcat-animated-scene.usdc", "usdcat-skinned-morphed.usdc", "usdcat-value-types.usdc",
            "usdz-points-lines.usdc", "usdz-triangle.usdc"})
    void read_whenFixture_givesTheSpecsOfTheReferenceDecoder(final String name)
            throws IOException, GeometryDataException {
        final var bytes = Files.readAllBytes(TestFiles.get("usd/" + name).toPath());
        final var expected = new USDCTestReader(bytes).getSpecs();

        final var structure = read(bytes);

        final var paths = new HashMap<String, Integer>();
        var specs = 0;
        for (var i = 0; i < structure.pathCount(); i++) {
            if (structure.hasPath(i)) {
                paths.put(structure.path(i), i);
            }
            if (structure.hasSpec(i)) {
                specs++;
            }
        }
        assertEquals(expected.size(), specs);
        for (final var spec : expected) {
            final var path = paths.get(spec.path()).intValue();
            assertEquals(spec.type(), structure.specType(path), spec.path());
            final var fields = new LinkedHashMap<String, Long>();
            for (final var field : structure.fields(path)) {
                fields.put(structure.fieldName(field), structure.fieldValue(field));
            }
            assertEquals(List.copyOf(spec.reps().entrySet()), List.copyOf(fields.entrySet()), spec.path());
        }
    }

    /**
     * The built layer gives its sections.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void read_whenBuiltLayer_givesItsSections() throws IOException, GeometryDataException {
        final var structure = read(new Layer().build());

        assertEquals("0.8.0", structure.version());
        assertEquals(TOKEN_COUNT, structure.tokenCount());
        assertEquals("Root", structure.token(1));
        assertEquals(1, structure.stringCount());
        assertEquals("Root", structure.string(0));
        assertEquals(1, structure.fieldCount());
        assertEquals("specifier", structure.fieldName(0));
        assertEquals(FIELD_VALUE, structure.fieldValue(0));
        assertEquals(PATH_COUNT, structure.pathCount());
        assertEquals(0, structure.rootPath());
        assertEquals("/", structure.path(0));
        assertEquals("/Root", structure.path(1));
        assertEquals("/Root.points", structure.path(2));
        assertEquals(-1, structure.parent(0));
        assertEquals(1, structure.parent(2));
        assertEquals("", structure.name(0));
        assertEquals("points", structure.name(2));
        assertFalse(structure.isProperty(1));
        assertTrue(structure.isProperty(2));
        assertEquals(USDCStructure.SPEC_PRIM, structure.specType(1));
        assertArrayEquals(new int[]{0}, structure.fields(1));
        assertArrayEquals(new int[0], structure.fields(0));
    }

    /**
     * Indexes given by the caller are checked.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void accessors_whenIndexIsWrong_throwGeometryDataException() throws IOException, GeometryDataException {
        final var layer = new Layer();
        layer.pathCount = PATH_COUNT + 1;
        final var structure = read(layer.build());

        assertThrows(GeometryDataException.class, () -> structure.token(LARGE));
        assertThrows(GeometryDataException.class, () -> structure.token(-1));
        assertThrows(GeometryDataException.class, () -> structure.string(1));
        assertThrows(GeometryDataException.class, () -> structure.fieldName(1));
        assertThrows(GeometryDataException.class, () -> structure.fieldValue(-1));
        // the last path is not defined by any entry
        assertThrows(GeometryDataException.class, () -> structure.path(PATH_COUNT));
        assertThrows(GeometryDataException.class, () -> structure.parent(LARGE));
        assertThrows(GeometryDataException.class, () -> structure.name(-1));
        assertThrows(GeometryDataException.class, () -> structure.isProperty(LARGE));
        assertThrows(GeometryDataException.class, () -> structure.specType(PATH_COUNT));
        assertThrows(GeometryDataException.class, () -> structure.fields(-1));
        assertFalse(structure.hasPath(PATH_COUNT));
        assertFalse(structure.hasSpec(LARGE));
    }

    /**
     * Siblings, nested prims, properties and variant selections give their paths.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void path_whenItIsTooLong_throwsWithoutBuildingIt() throws IOException, GeometryDataException {
        // two nested prims share a name that is over half of the limit
        final var layer = new Layer();
        layer.tokens = List.of(";-)", "A".repeat(USDCStructure.MAX_PATH_LENGTH / 2), "p", "B", "{v=x}", "C");
        layer.pathIndexes = new int[]{0, 1, 2};
        layer.pathCount = layer.pathIndexes.length;
        layer.elements = new int[]{0, 1, 1};
        layer.jumps = new int[]{-1, -1, -2};

        final var structure = read(layer.build());

        assertEquals(1 + USDCStructure.MAX_PATH_LENGTH / 2, structure.path(1).length());
        assertEquals(2L + USDCStructure.MAX_PATH_LENGTH, structure.pathLength(2));
        assertThrows(GeometryDataException.class, () -> structure.path(2));
    }

    /**
     * Checks path: builds the text of each path of a tree.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if the layer is not valid.
     */
    @Test
    void path_whenTreeHasSiblingsAndVariants_buildsEachPath() throws IOException, GeometryDataException {
        final var layer = new Layer();
        layer.tokens = List.of(";-)", "A", "p", "B", "{v=x}", "C");
        layer.pathIndexes = new int[]{0, 1, 2, 3, 4, 5, 6};
        layer.pathCount = layer.pathIndexes.length;
        layer.elements = new int[]{0, 1, -2, 3, 4, 3, 5};
        layer.jumps = new int[]{-1, 5, 0, 0, -1, -2, -2};

        final var structure = read(layer.build());

        final var paths = new ArrayList<String>();
        for (var i = 0; i < structure.pathCount(); i++) {
            paths.add(structure.path(i));
        }
        assertEquals(List.of("/", "/A", "/A.p", "/A/B", "/A{v=x}", "/A{v=x}B", "/C"), paths);
    }

    /**
     * The tokens and the values of the fields can need several blocks of decompressed data.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void read_whenTokensAndFieldsAreMany_readsThemAll() throws IOException, GeometryDataException {
        final var layer = new Layer();
        final var tokens = new ArrayList<>(layer.tokens);
        for (var i = 0; i < MANY_TOKENS; i++) {
            tokens.add("token\u00e9" + i);
        }
        layer.tokens = tokens;
        layer.fieldTokens = new int[MANY_FIELDS];
        layer.fieldValues = new long[MANY_FIELDS];
        for (var i = 0; i < MANY_FIELDS; i++) {
            layer.fieldValues[i] = i;
        }

        final var structure = read(layer.build());

        assertEquals(tokens.size(), structure.tokenCount());
        assertEquals(tokens.get(tokens.size() - 1), structure.token(tokens.size() - 1L));
        assertEquals(MANY_FIELDS - 1L, structure.fieldValue(MANY_FIELDS - 1));
    }

    /**
     * Sections without elements are accepted.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void read_whenSectionsAreEmpty_givesOnlyThePseudoRoot() throws IOException, GeometryDataException {
        final var layer = new Layer();
        layer.tokens = List.of();
        layer.strings = new int[0];
        layer.fieldTokens = new int[0];
        layer.fieldValues = new long[0];
        layer.fieldSets = new int[]{-1};
        layer.pathCount = 1;
        layer.pathIndexes = new int[]{0};
        layer.elements = new int[]{0};
        layer.jumps = new int[]{-2};
        layer.specPaths = new int[]{0};
        layer.specSets = new int[]{0};
        layer.specTypes = new int[]{USDCStructure.SPEC_PSEUDO_ROOT};

        final var structure = read(layer.build());

        assertEquals(0, structure.tokenCount());
        assertEquals("/", structure.path(0));
    }

    /**
     * Each accepted version is read, whatever its patch.
     *
     * @param minor minor number of the version.
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"7", "8", "9", "10", "11", "12"})
    void read_whenVersionIsAccepted_readsTheLayer(final String minor) throws IOException, GeometryDataException {
        final var bytes = new Layer().build();
        bytes[VERSION_POSITION + 1] = Byte.parseByte(minor);
        bytes[VERSION_POSITION + 2] = PATCH;

        assertEquals("0." + minor + "." + PATCH, read(bytes).version());
    }

    /**
     * A version out of the range fails with its number.
     *
     * @param major major number.
     * @param minor minor number.
     */
    @ParameterizedTest
    @CsvSource({"0, 6", "0, 13", "1, 0", "0, 0"})
    void read_whenVersionIsNotAccepted_failsWithItsNumber(final int major, final int minor) {
        final var bytes = new Layer().build();
        bytes[VERSION_POSITION] = (byte) major;
        bytes[VERSION_POSITION + 1] = (byte) minor;

        final var e = assertThrows(GeometryDataException.class, () -> read(bytes));
        assertEquals("Unsupported USDC version " + major + "." + minor + ".0, expected 0.7.0 to 0.12.0",
                e.getMessage());
    }

    /**
     * A layer without the magic or shorter than its header fails.
     */
    @Test
    void read_whenHeaderIsWrong_throwsGeometryDataException() {
        final var bytes = new Layer().build();
        bytes[0] = 'X';

        assertFails("Not a USDC layer", bytes);
        assertFails("shorter than its header", Arrays.copyOf(bytes, USDFormat.USDC_HEADER_SIZE - 1));
    }

    /**
     * The position of the table of contents must be inside the layer and after the header.
     *
     * @param offset wrong position.
     */
    @ParameterizedTest
    @ValueSource(longs = {-1L, 0L, Long.MAX_VALUE})
    void read_whenTableOfContentsIsOutOfTheLayer_throwsGeometryDataException(final long offset) {
        final var bytes = new Layer().build();
        buffer(bytes).putLong(TOC_OFFSET_POSITION, offset);

        assertFails("table of contents", bytes);
    }

    /**
     * A wrong number of sections fails.
     *
     * @param count number of sections.
     */
    @ParameterizedTest
    @ValueSource(longs = {-1L, SECTION_COUNT + 1L, USDCStructure.MAX_SECTIONS + 1L,
            Long.MIN_VALUE})
    void read_whenNumberOfSectionsIsWrong_throwsGeometryDataException(final long count) {
        final var bytes = new Layer().build();
        buffer(bytes).putLong((int) buffer(bytes).getLong(TOC_OFFSET_POSITION), count);

        assertFails("number of sections", bytes);
    }

    /**
     * A section out of the layer fails.
     *
     * @param start start of the section.
     * @param size  size of the section.
     */
    @ParameterizedTest
    @CsvSource({"0, 8", "-1, 8", "100000, 8", "88, -1", "88, 100000", "88, 9223372036854775807"})
    void read_whenSectionIsOutOfTheLayer_throwsGeometryDataException(final long start, final long size) {
        final var bytes = new Layer().build();
        final var toc = (int) buffer(bytes).getLong(TOC_OFFSET_POSITION);
        final var position = toc + Long.BYTES + USDCStructure.SECTION_NAME_BYTES;
        buffer(bytes).putLong(position, start).putLong(position + Long.BYTES, size);

        assertFails("section out of the layer", bytes);
    }

    /**
     * A known section that is repeated or missing fails.
     */
    @Test
    void read_whenSectionsAreRepeatedOrMissing_throwsGeometryDataException() {
        final var repeated = new Layer();
        repeated.extraSections.put(USDCStructure.SECTION_SPECS, new byte[Long.BYTES]);
        final var missing = new Layer();
        missing.omitted = USDCStructure.SECTION_PATHS;

        assertFails("repeated section: SPECS", repeated.build());
        assertFails("missing section: PATHS", missing.build());
    }

    /**
     * An unknown section is ignored, even when it is repeated.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void read_whenThereIsAnUnknownSection_ignoresIt() throws IOException, GeometryDataException {
        final var layer = new Layer();
        layer.extraSections.put("SOMETHING_UNKNOWN".substring(0, USDCStructure.SECTION_NAME_BYTES), new byte[1]);

        assertEquals(PATH_COUNT, read(layer.build()).pathCount());
    }

    /**
     * The sections must fit in half of the maximum heap.
     */
    @Test
    void read_whenStructureNeedsTooMuchMemory_failsWithBothFigures() {
        final var bytes = new Layer().build();

        final var e = assertThrows(GeometryDataException.class, () -> read(bytes, SMALL_MEMORY));
        final var pattern = ".* need about \\d+ bytes of memory, over the limit of " + SMALL_MEMORY / 2 + " bytes.*";
        assertTrue(e.getMessage().matches(pattern), e.getMessage());
    }

    /**
     * Wrong sizes and numbers of tokens fail.
     *
     * @param count          number of tokens.
     * @param size           size of the text.
     * @param compressedSize compressed size, or -2 to keep the right one.
     */
    @ParameterizedTest
    @CsvSource({"-1, 26, -2", "2147483647, 26, -2", "27, 26, -2", "4, -1, -2", "4, 100000, -2",
            "4, 9223372036854775807, -2", "4, 26, -1", "4, 26, 100000", "3, 26, -2", "5, 26, -2", "4, 25, -2",
            "4, 27, -2"})
    void read_whenTokensHeaderIsWrong_throwsGeometryDataException(final long count, final long size,
                                                                   final long compressedSize) {
        final var layer = new Layer();
        final var section = layer.tokensSection();
        buffer(section).putLong(0, count).putLong(Long.BYTES, size);
        if (compressedSize != KEEP) {
            buffer(section).putLong(2 * Long.BYTES, compressedSize);
        }
        layer.overrides.put(USDCStructure.SECTION_TOKENS, section);

        assertFails("", layer.build());
    }

    /**
     * A text that does not end with a NUL fails.
     */
    @Test
    void read_whenLastTokenDoesNotEnd_throwsGeometryDataException() {
        final var layer = new Layer();
        final var text = "a\0b".getBytes(StandardCharsets.US_ASCII);
        final var section = new Section().put(1L).put(text.length).put((long) USDCCompression.compressedSize(
                text.length)).put(USDCCompression.compress(text, 0, text.length));
        layer.overrides.put(USDCStructure.SECTION_TOKENS, section.bytes());

        assertFails("do not match their number", layer.build());
    }

    /**
     * A wrong number of strings or a wrong token of a string fails.
     */
    @Test
    void read_whenStringsAreWrong_throwsGeometryDataException() {
        final var count = new Layer();
        count.overrides.put(USDCStructure.SECTION_STRINGS, new Section().put((long) LARGE).bytes());
        final var negative = new Layer();
        negative.overrides.put(USDCStructure.SECTION_STRINGS, new Section().put(-1L).bytes());
        final var token = new Layer();
        token.strings = new int[]{LARGE};

        assertFails("number of strings", count.build());
        assertFails("wrong count", negative.build());
        assertFails("index of token", token.build());
    }

    /**
     * Wrong fields fail.
     */
    @Test
    void read_whenFieldsAreWrong_throwsGeometryDataException() {
        final var token = new Layer();
        token.fieldTokens = new int[]{LARGE};
        final var fewValues = new Layer();
        fewValues.fieldTokens = new int[]{3, 3};
        final var manyValues = new Layer();
        manyValues.fieldValues = new long[]{1L, 2L};
        final var count = new Layer();
        count.overrides.put(USDCStructure.SECTION_FIELDS,
                new Section().put(Integer.MAX_VALUE - 8L).put(1L).put(new byte[1]).bytes());
        final var blockSize = new Layer();
        blockSize.overrides.put(USDCStructure.SECTION_FIELDS, new Section().put(1L).put((long) LARGE).bytes());
        final var valuesSize = new Layer();
        final var names = new Section().put((long) LARGE).integers(new int[LARGE]).put(1L).put(new byte[1]);
        valuesSize.overrides.put(USDCStructure.SECTION_FIELDS, names.bytes());

        assertFails("index of token", token.build());
        assertFails("", fewValues.build());
        assertFails("", manyValues.build());
        assertFails("integers", count.build());
        assertFails("wrong size", blockSize.build());
        assertFails("number of fields", valuesSize.build());
    }

    /**
     * Wrong field sets fail.
     */
    @Test
    void read_whenFieldSetsAreWrong_throwsGeometryDataException() {
        final var field = new Layer();
        field.fieldSets = new int[]{1, -1, -1};
        final var end = new Layer();
        end.fieldSets = new int[]{0, -1, 0};

        assertFails("index of field", field.build());
        assertFails("does not end", end.build());
    }

    /**
     * Wrong numbers of paths fail.
     *
     * @param pathCount number of paths.
     * @param count     number of entries.
     */
    @ParameterizedTest
    @CsvSource({"3, 0", "2, 3", "-1, 3", "2147483647, 3", "3, -1"})
    void read_whenNumbersOfPathsAreWrong_throwsGeometryDataException(final long pathCount, final long count) {
        final var layer = new Layer();
        final var section = layer.pathsSection();
        buffer(section).putLong(0, pathCount).putLong(Long.BYTES, count);
        layer.overrides.put(USDCStructure.SECTION_PATHS, section);

        assertFails("", layer.build());
    }

    /**
     * A tree of paths whose jumps do not describe one tree fails.
     *
     * @param jumps jumps of the four entries.
     */
    @ParameterizedTest
    @CsvSource({
            // the root has a sibling
            "0 -2 -2 -2",
            "2 -1 -2 -2",
            // unknown jumps
            "-1 -3 -2 -2",
            "-1 1 -2 -2",
            // jump beyond the entries
            "-1 3 -2 -2",
            "-1 2147483647 -2 -2",
            // the last entry says that another one follows
            "-1 0 0 0",
            "-1 0 0 -1",
            // the tree ends before the last entry
            "-1 -2 -2 -2",
            // the sibling is not where the subtree of the child ends
            "-1 2 0 -2",
            // a pending sibling is never reached
            "-2 -2 -2 -2"})
    void read_whenJumpsAreWrong_throwsGeometryDataException(final String jumps) {
        final var layer = fourSiblings();
        layer.jumps = Arrays.stream(jumps.split(" ")).mapToInt(Integer::parseInt).toArray();

        assertFails("", layer.build());
    }

    /**
     * Wrong indexes and repeated paths fail.
     */
    @Test
    void read_whenPathsAreWrongOrRepeated_throwsGeometryDataException() {
        final var index = fourSiblings();
        index.pathIndexes = new int[]{0, 1, 2, LARGE};
        final var twice = fourSiblings();
        twice.pathIndexes = new int[]{0, 1, 2, 1};
        final var token = fourSiblings();
        token.elements = new int[]{0, 1, 2, LARGE};
        final var minimum = fourSiblings();
        minimum.elements = new int[]{0, 1, 2, Integer.MIN_VALUE};
        final var repeated = fourSiblings();
        repeated.elements = new int[]{0, 1, 2, 1};

        assertFails("index of path", index.build());
        assertFails("defined twice", twice.build());
        assertFails("index of token", token.build());
        assertFails("index of token", minimum.build());
        assertFails("repeated path with element Root", repeated.build());
    }

    /**
     * Prims can be nested up to the limit of the text parser, with properties in the deepest one.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void read_whenPrimsAreAtTheDepthLimit_readsThem() throws IOException, GeometryDataException {
        final var layer = chain(USDAParser.MAX_PRIM_DEPTH + 1);
        layer.elements[layer.elements.length - 1] = PROPERTY_POINTS;

        final var structure = read(layer.build());

        assertEquals("/Root".repeat(USDAParser.MAX_PRIM_DEPTH) + ".points",
                structure.path(USDAParser.MAX_PRIM_DEPTH + 1L));
    }

    /**
     * Deeper paths fail.
     */
    @Test
    void read_whenPrimsAreOverTheDepthLimit_throwsGeometryDataException() {
        final var prim = chain(USDAParser.MAX_PRIM_DEPTH + 1);
        final var property = chain(USDAParser.MAX_PRIM_DEPTH + 2);
        property.elements[property.elements.length - 1] = PROPERTY_POINTS;

        assertFails("Prims nested over the limit of 256", prim.build());
        assertFails("Prims nested over the limit of 256", property.build());
    }

    /**
     * Wrong specs fail.
     */
    @Test
    void read_whenSpecsAreWrong_throwsGeometryDataException() {
        final var count = new Layer();
        count.overrides.put(USDCStructure.SECTION_SPECS, new Section().put((long) LARGE).bytes());
        final var path = new Layer();
        path.specPaths = new int[]{0, 1, LARGE};
        final var set = new Layer();
        set.specSets = new int[]{2, 0, LARGE};
        final var middle = new Layer();
        middle.specSets = new int[]{2, 0, 1};
        final var unknown = new Layer();
        unknown.specTypes = new int[]{7, 6, 0};
        final var large = new Layer();
        large.specTypes = new int[]{7, 6, 12};
        final var secondRoot = new Layer();
        secondRoot.specTypes = new int[]{7, 7, 1};
        final var rootType = new Layer();
        rootType.specTypes = new int[]{6, 6, 1};
        final var twice = new Layer();
        twice.specPaths = new int[]{0, 1, 1};
        final var noRoot = new Layer();
        noRoot.specPaths = new int[]{1, 2};
        noRoot.specSets = new int[]{0, 0};
        noRoot.specTypes = new int[]{6, 1};

        assertFails("more specs than paths", count.build());
        assertFails("index of path", path.build());
        assertFails("index of field set", set.build());
        assertFails("no field set starts at 1", middle.build());
        assertFails("wrong type of spec 0", unknown.build());
        assertFails("wrong type of spec 12", large.build());
        assertFails("wrong type of spec 7 of /Root", secondRoot.build());
        assertFails("wrong type of spec 6 of /", rootType.build());
        assertFails("two specs for /Root", twice.build());
        assertFails("the pseudo-root has no spec", noRoot.build());
    }

    /**
     * Checks fields: rejects a field set that is too large, as it would be copied for each spec that shares it.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void fields_whenOverTheLimit_throws() throws Exception {
        final var layer = new USDCTestLayer();
        final var fields = new Object[2 * (USDCStructure.MAX_FIELDS_PER_SPEC + 1)];
        for (var i = 0; i < fields.length; i += 2) {
            fields[i] = "f" + i;
            fields[i + 1] = layer.bool(true);
        }
        layer.prim("/a", fields);
        layer.prim("/b");
        final var structure = read(layer.build());

        assertEquals(1, structure.fields(layer.path("/b")).length);
        final var e = assertThrows(GeometryDataException.class, () -> structure.fields(layer.path("/a")));
        assertTrue(e.getMessage().contains("fields"), e.getMessage());
    }

    /**
     * Builds a layer whose root has three prims.
     *
     * @return the layer.
     */
    private static Layer fourSiblings() {
        final var layer = new Layer();
        layer.pathIndexes = new int[]{0, 1, 2, 3};
        layer.pathCount = layer.pathIndexes.length;
        layer.elements = new int[]{0, 1, 2, 3};
        layer.jumps = new int[]{-1, 0, 0, -2};
        return layer;
    }

    /**
     * Builds a layer whose paths are nested in each other.
     *
     * @param depth number of paths below the root.
     * @return the layer.
     */
    private static Layer chain(final int depth) {
        final var layer = new Layer();
        layer.pathCount = depth + 1;
        layer.pathIndexes = new int[depth + 1];
        layer.elements = new int[depth + 1];
        layer.jumps = new int[depth + 1];
        for (var i = 0; i <= depth; i++) {
            layer.pathIndexes[i] = i;
            layer.elements[i] = 1;
            layer.jumps[i] = i == depth ? LEAF : ONLY_CHILD;
        }
        return layer;
    }

    /**
     * Gets a little-endian view of some bytes.
     *
     * @param bytes bytes.
     * @return view.
     */
    private static ByteBuffer buffer(final byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Reads a layer with enough memory.
     *
     * @param bytes bytes of the layer.
     * @return its structure.
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    private USDCStructure read(final byte[] bytes) throws IOException, GeometryDataException {
        return read(bytes, MAX_MEMORY);
    }

    /**
     * Reads a layer.
     *
     * @param bytes     bytes of the layer.
     * @param maxMemory maximum heap.
     * @return its structure.
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    private USDCStructure read(final byte[] bytes, final long maxMemory) throws IOException, GeometryDataException {
        final var file = Files.write(folder.resolve("layer.usdc"), bytes);
        try (var input = new USDCInput(FileChannel.open(file, StandardOpenOption.READ), 0, bytes.length)) {
            return USDCStructure.read(input, maxMemory);
        }
    }

    /**
     * Checks that a layer is rejected.
     *
     * @param message part of the message.
     * @param bytes   bytes of the layer.
     */
    private void assertFails(final String message, final byte[] bytes) {
        final var e = assertThrows(GeometryDataException.class, () -> read(bytes));
        assertTrue(e.getMessage().contains(message), e.getMessage());
    }

    /**
     * Little-endian bytes of a section that is being built.
     */
    private static final class Section {

        /**
         * Bytes.
         */
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        /**
         * Adds a long.
         *
         * @param value value.
         * @return this section.
         */
        Section put(final long value) {
            return put(ByteBuffer.allocate(Long.BYTES).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array());
        }

        /**
         * Adds bytes.
         *
         * @param bytes bytes.
         * @return this section.
         */
        Section put(final byte[] bytes) {
            out.writeBytes(bytes);
            return this;
        }

        /**
         * Adds a block of compressed integers, preceded by its size.
         *
         * @param values integers.
         * @return this section.
         */
        Section integers(final int[] values) {
            put(USDCCompression.compressedIntegersSize(values, values.length));
            try {
                USDCCompression.compressIntegers(values, values.length, out);
            } catch (final IOException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        /**
         * Gets the bytes.
         *
         * @return bytes.
         */
        byte[] bytes() {
            return out.toByteArray();
        }
    }

    /**
     * Contents of a layer, which by default is valid: the pseudo-root, a prim and a property.
     */
    private static final class Layer {

        /**
         * Tokens.
         */
        private List<String> tokens = List.of(";-)", "Root", "points", "specifier");

        /**
         * Strings.
         */
        private int[] strings = {1};

        /**
         * Tokens of the fields.
         */
        private int[] fieldTokens = {3};

        /**
         * Values of the fields.
         */
        private long[] fieldValues = {FIELD_VALUE};

        /**
         * Field sets.
         */
        private int[] fieldSets = {0, -1, -1};

        /**
         * Number of paths.
         */
        private int pathCount = PATH_COUNT;

        /**
         * Path of each entry.
         */
        private int[] pathIndexes = {0, 1, 2};

        /**
         * Element of each entry.
         */
        private int[] elements = {0, 1, -2};

        /**
         * Jump of each entry.
         */
        private int[] jumps = {-1, -1, -2};

        /**
         * Paths of the specs.
         */
        private int[] specPaths = {0, 1, 2};

        /**
         * Field sets of the specs.
         */
        private int[] specSets = {2, 0, 0};

        /**
         * Types of the specs.
         */
        private int[] specTypes = {7, 6, 1};

        /**
         * Sections whose bytes replace those of the contents.
         */
        private final Map<String, byte[]> overrides = new HashMap<>();

        /**
         * Sections added at the end of the table of contents.
         */
        private final Map<String, byte[]> extraSections = new LinkedHashMap<>();

        /**
         * Section that is left out, or null.
         */
        private String omitted;

        /**
         * Builds the section of the tokens.
         *
         * @return bytes.
         */
        byte[] tokensSection() {
            final var builder = new StringBuilder();
            tokens.forEach(token -> builder.append(token).append('\0'));
            final var text = builder.toString().getBytes(StandardCharsets.UTF_8);
            return new Section().put(tokens.size()).put(text.length)
                    .put(USDCCompression.compressedSize(text.length))
                    .put(USDCCompression.compress(text, 0, text.length)).bytes();
        }

        /**
         * Builds the section of the paths.
         *
         * @return bytes.
         */
        byte[] pathsSection() {
            return new Section().put(pathCount).put(pathIndexes.length).integers(pathIndexes).integers(elements)
                    .integers(jumps).bytes();
        }

        /**
         * Builds the layer.
         *
         * @return bytes.
         */
        byte[] build() {
            final var sections = new LinkedHashMap<String, byte[]>();
            sections.put(USDCStructure.SECTION_TOKENS, tokensSection());

            final var stringBytes = ByteBuffer.allocate(strings.length * Integer.BYTES)
                    .order(ByteOrder.LITTLE_ENDIAN);
            Arrays.stream(strings).forEach(stringBytes::putInt);
            sections.put(USDCStructure.SECTION_STRINGS,
                    new Section().put(strings.length).put(stringBytes.array()).bytes());

            final var values = ByteBuffer.allocate(fieldValues.length * Long.BYTES).order(ByteOrder.LITTLE_ENDIAN);
            Arrays.stream(fieldValues).forEach(values::putLong);
            sections.put(USDCStructure.SECTION_FIELDS, new Section().put(fieldTokens.length).integers(fieldTokens)
                    .put(USDCCompression.compressedSize(values.capacity()))
                    .put(USDCCompression.compress(values.array(), 0, values.capacity())).bytes());

            sections.put(USDCStructure.SECTION_FIELDSETS,
                    new Section().put(fieldSets.length).integers(fieldSets).bytes());
            sections.put(USDCStructure.SECTION_PATHS, pathsSection());
            sections.put(USDCStructure.SECTION_SPECS, new Section().put(specPaths.length).integers(specPaths)
                    .integers(specSets).integers(specTypes).bytes());
            sections.putAll(overrides);
            sections.remove(omitted);

            final var entries = new ArrayList<Map.Entry<String, byte[]>>(sections.entrySet());
            entries.addAll(extraSections.entrySet());
            final var body = new Section();
            final var toc = new Section().put(entries.size());
            var position = USDFormat.USDC_HEADER_SIZE;
            for (final var entry : entries) {
                final var name = entry.getKey().getBytes(StandardCharsets.US_ASCII);
                toc.put(Arrays.copyOf(name, USDCStructure.SECTION_NAME_BYTES)).put(position)
                        .put(entry.getValue().length);
                body.put(entry.getValue());
                position += entry.getValue().length;
            }

            final var result = new byte[position + toc.bytes().length];
            buffer(result).put(USDFormat.USDC_MAGIC.getBytes(StandardCharsets.US_ASCII))
                    .put(new byte[]{0, 8, 0, 0, 0, 0, 0, 0}).putLong(position)
                    .position(USDFormat.USDC_HEADER_SIZE).put(body.bytes()).put(toc.bytes());
            return result;
        }
    }
}
