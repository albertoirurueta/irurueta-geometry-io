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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.irurueta.geometry.io.internal.usd.USDCTestLayer;
import com.irurueta.statistics.UniformRandomizer;
import com.sun.management.ThreadMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Reads truncated and changed binary (USDC) layers, static and animated: each reading has to end well or with a
 * {@link GeometryDataException}, in a short time, allocating a bounded amount of memory and leaving no temporary files.
 * It is a test class without a class of its own, because what it checks is a property of the reading as a whole, across
 * {@link USDZReader} and all the decoders of the binary encoding.
 */
class USDCCorruptFileTest {

    /**
     * Folder of the fixtures.
     */
    private static final String FOLDER = "usd/";

    /**
     * Start of the names of the temporary files of the library.
     */
    private static final String TEMPORARY_PREFIX = "irurueta-";

    /**
     * Number of seconds that a test can take, which a reading that does not end would exceed.
     */
    private static final int TIMEOUT = 60;

    /**
     * Number of nanoseconds that a reading can take.
     */
    private static final long MAX_NANOS = TimeUnit.SECONDS.toNanos(2);

    /**
     * Number of bytes that a reading of one of these small layers can allocate.
     */
    private static final long MAX_ALLOCATED = 64L * 1024 * 1024;

    /**
     * Mask of the value of a byte.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * Seed of the random values.
     */
    private static final int SEED = 120;

    /**
     * A count whose elements cannot be held by any layer of the tests.
     */
    private static final long HUGE_COUNT = 1_099_511_627_776L;

    /**
     * A count that would fit in an array, but not in the layer.
     */
    private static final long LARGE_COUNT = 16_777_216L;

    /**
     * Position in the header of the position of the table of contents.
     */
    private static final int TOC_OFFSET_POSITION = 16;

    /**
     * Number of bytes of the name of a section.
     */
    private static final int SECTION_NAME = 16;

    /**
     * Number of bytes of the entry of a section in the table of contents.
     */
    private static final int SECTION_ENTRY = SECTION_NAME + 2 * Long.BYTES;

    /**
     * Code of the type of a token in a binary layer.
     */
    private static final int TOKEN_TYPE = 11;

    /**
     * Code of the spec of an attribute in a binary layer.
     */
    private static final int ATTRIBUTE_SPEC = 1;

    /**
     * Code of the spec of a relationship in a binary layer.
     */
    private static final int RELATIONSHIP_SPEC = 8;

    /**
     * Header of an explicit list of paths.
     */
    private static final int EXPLICIT_LIST = 3;

    /**
     * Number of characters of a name that many targets share.
     */
    private static final int LONG_NAME = 1_000_000;

    /**
     * Number of characters of a name that many nested prims share.
     */
    private static final int NESTED_NAME = 4000;

    /**
     * Code of the spec of the pseudo-root in a binary layer.
     */
    private static final int ROOT_SPEC = 7;

    /**
     * Number of elements of the shared array.
     */
    private static final int SHARED_ELEMENTS = 65536;

    /**
     * Number of prims that share it, so that their elements are over the limit of 16M.
     */
    private static final int SHARING_PRIMS = 300;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that every truncation of a layer fails or ends well.
     *
     * @param name     name of the layer.
     * @param animated true to read with animation.
     * @throws IOException if the files cannot be written.
     */
    @ParameterizedTest
    @CsvSource({"usdcat-animated-scene,false", "usdcat-animated-scene,true", "usdcat-skinned-morphed,false",
            "usdcat-skinned-morphed,true", "usdz-triangle,false", "usdz-triangle,true"})
    @Timeout(value = TIMEOUT, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void read_whenTruncated_failsWithDataException(final String name, final boolean animated) throws IOException {
        final var bytes = Files.readAllBytes(TestFiles.get(FOLDER + name + ".usdc").toPath());
        final var file = tempDir.resolve("truncated.usdc");
        final var before = temporaryFiles();

        for (var length = 0; length < bytes.length; length++) {
            Files.write(file, Arrays.copyOf(bytes, length));

            // the table of contents is at the end, so no truncation can be read
            assertFalse(read(file, animated, "length " + length), "length " + length);
        }

        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a layer with any of its bytes changed fails or ends well.
     *
     * @param name     name of the layer.
     * @param animated true to read with animation.
     * @throws IOException if the files cannot be written.
     */
    @ParameterizedTest
    @CsvSource({"usdcat-animated-scene,false", "usdcat-animated-scene,true", "usdcat-skinned-morphed,false",
            "usdcat-skinned-morphed,true", "usdz-triangle,false", "usdz-triangle,true"})
    @Timeout(value = TIMEOUT, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void read_whenByteChanged_endsWellOrFailsWithDataException(final String name, final boolean animated)
            throws IOException {
        final var bytes = Files.readAllBytes(TestFiles.get(FOLDER + name + ".usdc").toPath());
        final var file = tempDir.resolve("changed.usdc");
        final var before = temporaryFiles();

        final var randomizer = new UniformRandomizer(new Random(SEED));
        var failures = 0;
        for (var position = 0; position < bytes.length; position++) {
            final var original = bytes[position];
            // an extreme value, which makes counts and offsets large or zero, and another one chosen at random
            final var extreme = original == 0 ? BYTE_MASK : 0;
            final var other = original ^ randomizer.nextInt(1, BYTE_MASK + 1);
            // every position is changed in both readings; the animated one, which is slower, only once
            for (final var value : animated ? new int[]{other} : new int[]{extreme, other}) {
                bytes[position] = (byte) value;
                Files.write(file, bytes);
                if (!read(file, animated, "position " + position + ", value " + (value & BYTE_MASK))) {
                    failures++;
                }
            }
            bytes[position] = original;
        }

        assertTrue(failures > 0);
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that counts that are larger than the layer can hold are rejected before anything is allocated for them.
     *
     * @param count count that replaces the first number of each section.
     * @throws IOException if the files cannot be written.
     */
    @ParameterizedTest
    @ValueSource(longs = {-1L, Long.MAX_VALUE, HUGE_COUNT, Integer.MAX_VALUE, LARGE_COUNT})
    void read_whenCountsOfSectionsAreHuge_failsWithDataException(final long count) throws IOException {
        final var bytes = Files.readAllBytes(TestFiles.get(FOLDER + "usdz-triangle.usdc").toPath());
        final var layer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var tableOfContents = Math.toIntExact(layer.getLong(TOC_OFFSET_POSITION));
        final var sections = Math.toIntExact(layer.getLong(tableOfContents));
        final var file = tempDir.resolve("huge.usdc");

        for (var i = 0; i < sections; i++) {
            final var entry = tableOfContents + Long.BYTES + i * SECTION_ENTRY;
            final var start = Math.toIntExact(layer.getLong(entry + SECTION_NAME));
            final var original = layer.getLong(start);
            layer.putLong(start, count);
            Files.write(file, bytes);

            assertFalse(read(file, false, "section " + i), "section " + i);
            layer.putLong(start, original);
        }
        assertTrue(sections > 0);
    }

    /**
     * Checks that a dictionary that contains itself is rejected.
     *
     * @param animated true to read with animation.
     * @throws IOException if the files cannot be written.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenValueContainsItself_failsWithDataException(final boolean animated) throws IOException {
        final var layer = new USDCTestLayer();
        layer.spec("/", ROOT_SPEC, "primChildren", layer.tokenVector("a"));
        layer.prim("/a", "k", layer.selfDictionary());
        final var file = Files.write(tempDir.resolve("loop.usdc"), layer.build());

        assertFalse(read(file, animated, "loop"));
    }

    /**
     * Checks that a few bytes that many prims share, and that would not fit in the heap, are rejected by their limit.
     *
     * @throws IOException if the files cannot be written.
     */
    @Test
    void read_whenManyPrimsShareALargeArray_failsByTheLimit() throws IOException {
        final var layer = new USDCTestLayer();
        final var names = new String[SHARED_ELEMENTS];
        Arrays.fill(names, "!resetXformStack!");
        final var order = layer.indexes(TOKEN_TYPE, names);
        final var children = new String[SHARING_PRIMS];
        for (var i = 0; i < SHARING_PRIMS; i++) {
            children[i] = "p" + i;
            layer.prim("/p" + i, "typeName", layer.tokenValue("Xform"), "properties",
                    layer.tokenVector("xformOpOrder"));
            layer.spec("/p" + i + ".xformOpOrder", ATTRIBUTE_SPEC, "typeName", layer.tokenValue("token[]"),
                    "default", order);
        }
        layer.spec("/", ROOT_SPEC, "primChildren", layer.tokenVector(children));
        final var file = Files.write(tempDir.resolve("shared.usdc"), layer.build());

        try (var reader = new USDZReader(file.toFile())) {
            final var e = assertThrows(GeometryDataException.class, reader::read);

            assertTrue(e.getMessage().contains("over the limit of"), e.getMessage());
        }
    }

    /**
     * Checks that a relationship with many targets that share a long path is rejected by the limit before the texts of
     * the paths fill the heap.
     *
     * @throws IOException if the files cannot be written.
     */
    @Test
    void read_whenManyTargetsShareALongPath_failsByTheLimit() throws IOException {
        final var name = "n".repeat(LONG_NAME);
        final var layer = new USDCTestLayer();
        final var targets = new String[SHARED_ELEMENTS];
        Arrays.fill(targets, "/" + name);
        layer.spec("/", ROOT_SPEC, "primChildren", layer.tokenVector("a"));
        layer.prim("/a", "properties", layer.tokenVector("r"));
        layer.path("/" + name);
        layer.spec("/a.r", RELATIONSHIP_SPEC, "targetPaths", layer.pathList(EXPLICIT_LIST, targets));

        assertFailsByTheLimit(layer);
    }

    /**
     * Checks that nested prims that share a long name are rejected by the limit before the texts of their paths fill
     * the heap.
     *
     * @throws IOException if the files cannot be written.
     */
    @Test
    void read_whenNestedPrimsShareALongName_failsByTheLimit() throws IOException {
        final var name = "n".repeat(NESTED_NAME);
        final var layer = new USDCTestLayer();
        layer.spec("/", ROOT_SPEC, "primChildren", layer.tokenVector(name));
        var path = "";
        for (var i = 0; i < SHARING_PRIMS; i++) {
            path += "/" + name;
            layer.prim(path, "primChildren",
                    i < SHARING_PRIMS - 1 ? layer.tokenVector(name) : layer.tokenVector());
        }

        assertFailsByTheLimit(layer);
    }

    /**
     * Checks that the reading of a layer fails by the limit of what is kept in the heap.
     *
     * @param layer layer.
     * @throws IOException if the file cannot be written.
     */
    private void assertFailsByTheLimit(final USDCTestLayer layer) throws IOException {
        final var file = Files.write(tempDir.resolve("limit.usdc"), layer.build());
        try (var reader = new USDZReader(file.toFile())) {
            final var e = assertThrows(GeometryDataException.class, reader::read);

            assertTrue(e.getMessage().contains("over the limit of"), e.getMessage().substring(0,
                    Math.min(e.getMessage().length(), SHARING_PRIMS)));
        }
    }

    /**
     * Reads a file, and checks how the reading ends, how long it takes and how much it allocates.
     *
     * @param file        file.
     * @param animated    true to read with animation.
     * @param description what was done to the file, for messages.
     * @return true if it was read, false if it failed with a {@link GeometryDataException}.
     */
    private static boolean read(final Path file, final boolean animated, final String description) {
        final var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        final var allocated = threads.getCurrentThreadAllocatedBytes();
        final var start = System.nanoTime();
        var result = true;
        try (var reader = new USDZReader(file.toFile())) {
            reader.setAnimationEnabled(animated);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                iterator.next();
            }
            if (animated) {
                final var scene = reader.getScene();
                if (scene != null) {
                    scene.close();
                }
            }
        } catch (final GeometryDataException e) {
            result = false;
        } catch (final Throwable t) {
            fail(description + ": " + t, t);
        }
        assertTrue(System.nanoTime() - start < MAX_NANOS, description);
        assertTrue(threads.getCurrentThreadAllocatedBytes() - allocated < MAX_ALLOCATED, description);
        return result;
    }

    /**
     * Gets the temporary files of the library.
     *
     * @return names of the files.
     * @throws IOException if the folder cannot be listed.
     */
    private static Set<String> temporaryFiles() throws IOException {
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith(TEMPORARY_PREFIX)).collect(Collectors.toSet());
        }
    }
}
