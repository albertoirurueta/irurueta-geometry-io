/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.statistics.UniformRandomizer;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link USDAFaceSubsets}.
 */
class USDAFaceSubsetsTest {

    /**
     * Seed of the random data.
     */
    private static final long SEED = 1234L;

    /**
     * Number of faces of the random tests.
     */
    private static final int FACES = 5000;

    /**
     * Number of subsets of the random tests.
     */
    private static final int SUBSETS = 5;

    /**
     * Number of indices of each subset of the random tests.
     */
    private static final int INDICES_PER_SUBSET = 900;

    /**
     * Small size of the sorted blocks, so that each subset has several.
     */
    private static final int SMALL_BLOCK_SIZE = 64;

    /**
     * Small total size of the windows, so that each one has to be refilled several times.
     */
    private static final int SMALL_WINDOW_SIZE = 100;

    /**
     * Number of subsets that do not fit in the total size of the windows.
     */
    private static final int MANY_SUBSETS = 300;

    /**
     * Number of faces of each of the many subsets.
     */
    private static final int FACES_PER_SUBSET = 40;

    /**
     * Face that is asked for twice after skipping the ones before it.
     */
    private static final int REPEATED_FACE = 3;

    /**
     * Staging with the face indices.
     */
    private final ChunkStaging source = new ChunkStaging();

    /**
     * Starts writing the source staging.
     *
     * @throws IOException if an I/O error occurs.
     */
    @BeforeEach
    void beginSource() throws IOException {
        source.begin();
    }

    /**
     * Deletes the source staging.
     */
    @AfterEach
    void closeSource() {
        source.close();
    }

    /**
     * Ascending subsets give the subset of each face without writing any file.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    @Test
    void subsetOf_whenSubsetsAreAscending_returnsSubsetOfEachFace() throws IOException, GeometryDataException {
        final var first = stage(true, 0, 1, 4);
        final var second = stage(true, 2, 3, 5);
        openSource();

        try (final var subsets = new USDAFaceSubsets(source, List.of(first, second))) {
            final var expected = new int[]{0, 0, 1, 1, 0, 1};
            assertArrayEquals(expected, visit(subsets, expected.length));
            assertNull(subsets.getTemporaryFile());
        }
    }

    /**
     * A subset that is not ascending is sorted before it is read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    @Test
    void subsetOf_whenSubsetIsNotAscending_returnsSubsetOfEachFace() throws IOException, GeometryDataException {
        final var first = stage(false, 4, 0, 1);
        final var second = stage(true, 2, 3);
        openSource();

        try (final var subsets = new USDAFaceSubsets(source, List.of(first, second))) {
            final var expected = new int[]{0, 0, 1, 1, 0};
            assertArrayEquals(expected, visit(subsets, expected.length));
        }
    }

    /**
     * Random subsets, sorted in several blocks and read through small windows, give the first subset of each face.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    @Test
    void subsetOf_whenSubsetsAreRandomAndHaveSeveralBlocks_returnsFirstSubsetOfEachFace()
            throws IOException, GeometryDataException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var expected = new int[FACES];
        Arrays.fill(expected, USDAFaceSubsets.NONE);
        final var list = new ArrayList<USDAFaceSubsets.Subset>();
        for (var i = 0; i < SUBSETS; i++) {
            final var faces = new int[INDICES_PER_SUBSET];
            for (var j = 0; j < faces.length; j++) {
                faces[j] = randomizer.nextInt(0, FACES);
                if (expected[faces[j]] == USDAFaceSubsets.NONE) {
                    expected[faces[j]] = i;
                }
            }
            final var ascending = i % 2 == 0;
            if (ascending) {
                Arrays.sort(faces);
            }
            list.add(stage(ascending, faces));
        }
        openSource();

        try (final var subsets = new USDAFaceSubsets(source, list, SMALL_BLOCK_SIZE, SMALL_WINDOW_SIZE)) {
            assertArrayEquals(expected, visit(subsets, FACES));
        }
    }

    /**
     * A face that is in several subsets, or several times in one, gets the first subset of the list, and a face in none
     * gets no subset.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    @Test
    void subsetOf_whenFacesAreRepeatedOrMissing_returnsFirstSubsetOrNone()
            throws IOException, GeometryDataException {
        final var first = stage(true, 2, 2, 2);
        final var second = stage(false, 2, 0, 0);
        openSource();

        try (final var subsets = new USDAFaceSubsets(source, List.of(first, second))) {
            final var expected = new int[]{1, USDAFaceSubsets.NONE, 0, USDAFaceSubsets.NONE};
            assertArrayEquals(expected, visit(subsets, expected.length));
        }
    }

    /**
     * Faces can be skipped and asked for again.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    @Test
    void subsetOf_whenFacesAreSkippedAndRepeated_returnsSubsetOfTheFace()
            throws IOException, GeometryDataException {
        final var first = stage(true, 0, 1, 2);
        final var second = stage(true, 3);
        openSource();

        try (final var subsets = new USDAFaceSubsets(source, List.of(first, second))) {
            assertEquals(1, subsets.subsetOf(REPEATED_FACE));
            assertEquals(1, subsets.subsetOf(REPEATED_FACE));
        }
    }

    /**
     * Empty subsets are never given, but they keep their position in the list.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    @Test
    void subsetOf_whenSomeSubsetsAreEmpty_keepsPositionsOfTheOthers() throws IOException, GeometryDataException {
        final var first = stage(true);
        final var second = stage(false);
        final var third = stage(true, 0);
        openSource();

        try (final var subsets = new USDAFaceSubsets(source, List.of(first, second, third))) {
            assertArrayEquals(new int[]{2, USDAFaceSubsets.NONE}, visit(subsets, 2));
            assertNull(subsets.getTemporaryFile());
        }
    }

    /**
     * Without subsets, no face has one.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    @Test
    void subsetOf_whenThereAreNoSubsets_returnsNone() throws IOException, GeometryDataException {
        openSource();

        try (final var subsets = new USDAFaceSubsets(source, List.of())) {
            assertEquals(USDAFaceSubsets.NONE, subsets.subsetOf(0));
        }
    }

    /**
     * With more subsets than the total size of the windows allows, each one still gives all of its faces.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    @Test
    void subsetOf_whenThereAreManySubsets_returnsSubsetOfEachFace() throws IOException, GeometryDataException {
        final var expected = new int[MANY_SUBSETS * FACES_PER_SUBSET];
        final var list = new ArrayList<USDAFaceSubsets.Subset>();
        for (var i = 0; i < MANY_SUBSETS; i++) {
            final var faces = new int[FACES_PER_SUBSET];
            for (var j = 0; j < faces.length; j++) {
                faces[j] = j * MANY_SUBSETS + i;
                expected[faces[j]] = i;
            }
            list.add(stage(true, faces));
        }
        openSource();

        try (final var subsets = new USDAFaceSubsets(source, list, SMALL_BLOCK_SIZE, SMALL_WINDOW_SIZE)) {
            assertArrayEquals(expected, visit(subsets, expected.length));
        }
    }

    /**
     * A subset that ends after the staged data fails, both when it is read and when it is sorted.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenIndicesAreTruncated_throwsGeometryDataException() throws IOException {
        openSource();
        final var ascending = List.of(new USDAFaceSubsets.Subset(0, 1, true));
        final var unsorted = List.of(new USDAFaceSubsets.Subset(0, 1, false));

        assertThrows(GeometryDataException.class, () -> new USDAFaceSubsets(source, ascending));
        assertThrows(GeometryDataException.class, () -> new USDAFaceSubsets(source, unsorted));
    }

    /**
     * Closing deletes the file of the sorted blocks and can be repeated, and no face has a subset afterwards.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    @Test
    void close_whenSubsetsWereSorted_deletesTemporaryFile() throws IOException, GeometryDataException {
        final var subset = stage(false, 1, 0);
        openSource();
        final var subsets = new USDAFaceSubsets(source, List.of(subset));
        final var file = subsets.getTemporaryFile();
        assertNotNull(file);
        assertTrue(Files.exists(file));

        subsets.close();
        subsets.close();

        assertFalse(Files.exists(file));
        assertNull(subsets.getTemporaryFile());
        assertEquals(USDAFaceSubsets.NONE, subsets.subsetOf(0));
    }

    /**
     * Writes the face indices of a subset to the source staging.
     *
     * @param ascending true if the indices are ascending.
     * @param faces     face indices.
     * @return the position of the indices.
     * @throws IOException if an I/O error occurs.
     */
    private USDAFaceSubsets.Subset stage(final boolean ascending, final int... faces) throws IOException {
        final var offset = source.position();
        for (final var face : faces) {
            source.putInt(face);
        }
        return new USDAFaceSubsets.Subset(offset, faces.length, ascending);
    }

    /**
     * Finishes writing the source staging and opens it for reading.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void openSource() throws IOException {
        source.end();
        source.openFileAccess();
    }

    /**
     * Asks for the subset of each face in order.
     *
     * @param subsets subsets of the faces.
     * @param faces   number of faces.
     * @return the subset of each face.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is truncated.
     */
    private static int[] visit(final USDAFaceSubsets subsets, final int faces)
            throws IOException, GeometryDataException {
        final var result = new int[faces];
        for (var i = 0; i < faces; i++) {
            result[i] = subsets.subsetOf(i);
        }
        return result;
    }
}
