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

import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link Texture}.
 */
class TextureTest {

    /**
     * Minimum random size.
     */
    private static final int MIN_SIZE = 1;

    /**
     * Maximum random size.
     */
    private static final int MAX_SIZE = 100;

    /**
     * Seed for random generators, so that tests are reproducible.
     */
    private static final long SEED = 123456L;

    /**
     * Value of width and height when they are not available.
     */
    private static final int UNAVAILABLE = -1;

    /**
     * Texture id used in tests.
     */
    private static final int ID = 1;

    /**
     * File name used in tests.
     */
    private static final String FILE_NAME = "fake.png";

    /**
     * Alternative file name used in tests.
     */
    private static final String OTHER_FILE_NAME = "fake2.png";

    /**
     * Scale used in sampling tests.
     */
    private static final float SCALE = 2.5f;

    /**
     * Offset used in sampling tests.
     */
    private static final float OFFSET = 0.25f;

    /**
     * Delta used to compare float values.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Invalid index of set of texture coordinates.
     */
    private static final int INVALID_COORDINATES_SET = 2;

    /**
     * Verifies that a texture created with a file name has a file and no size.
     */
    @Test
    void constructor_whenFileNameAndId_createsTextureWithFile() {
        final var tex = new Texture(FILE_NAME, ID);

        assertNotNull(tex);
        assertEquals(FILE_NAME, tex.getFileName());
        assertEquals(ID, tex.getId());
        assertTrue(tex.isFileNameAvailable());
        assertNotNull(tex.getFile());
        assertEquals(FILE_NAME, tex.getFile().getName());
        assertTrue(tex.isFileAvailable());
        assertEquals(UNAVAILABLE, tex.getWidth());
        assertFalse(tex.isWidthAvailable());
        assertEquals(UNAVAILABLE, tex.getHeight());
        assertFalse(tex.isHeightAvailable());
        assertFalse(tex.isValid());
    }

    /**
     * Verifies that a texture created with only an id has neither file nor size.
     */
    @Test
    void constructor_whenOnlyId_createsTextureWithoutFile() {
        final var tex = new Texture(ID);

        assertTrue(tex.getFileName().isEmpty());
        assertEquals(ID, tex.getId());
        assertFalse(tex.isFileNameAvailable());
        assertNull(tex.getFile());
        assertFalse(tex.isFileAvailable());
        assertEquals(UNAVAILABLE, tex.getWidth());
        assertFalse(tex.isWidthAvailable());
        assertEquals(UNAVAILABLE, tex.getHeight());
        assertFalse(tex.isHeightAvailable());
        assertFalse(tex.isValid());
    }

    /**
     * Verifies that a new file replaces the previous one.
     */
    @Test
    void setFile_whenNewFile_replacesFile() {
        final var tex = new Texture(FILE_NAME, ID);
        final var f1 = tex.getFile();
        final var f2 = new File(OTHER_FILE_NAME);

        tex.setFile(f2);

        assertNotSame(f1, tex.getFile());
        assertSame(f2, tex.getFile());
        assertEquals(OTHER_FILE_NAME, tex.getFile().getName());
        assertTrue(tex.isFileAvailable());
    }

    /**
     * Verifies that setting a null file makes the file unavailable.
     */
    @Test
    void setFile_whenNull_makesFileUnavailable() {
        final var tex = new Texture(FILE_NAME, ID);

        tex.setFile(null);

        assertNull(tex.getFile());
        assertFalse(tex.isFileAvailable());
    }

    /**
     * Verifies that the width is stored and becomes available.
     */
    @Test
    void setWidth_whenValue_storesWidthAndMakesItAvailable() {
        final var tex = new Texture(FILE_NAME, ID);
        final var width = randomSize();

        tex.setWidth(width);

        assertEquals(width, tex.getWidth());
        assertTrue(tex.isWidthAvailable());
        assertEquals(ID, tex.getId());
    }

    /**
     * Verifies that the height is stored and becomes available.
     */
    @Test
    void setHeight_whenValue_storesHeightAndMakesItAvailable() {
        final var tex = new Texture(FILE_NAME, ID);
        final var height = randomSize();

        tex.setHeight(height);

        assertEquals(height, tex.getHeight());
        assertTrue(tex.isHeightAvailable());
        assertEquals(ID, tex.getId());
    }

    /**
     * Verifies that a texture can be flagged as valid.
     */
    @Test
    void setValid_whenTrue_makesTextureValid() {
        final var tex = new Texture(FILE_NAME, ID);

        tex.setValid(true);

        assertTrue(tex.isValid());
    }

    /**
     * Verifies that a texture can be flagged as not valid again.
     */
    @Test
    void setValid_whenFalseAfterTrue_makesTextureNotValid() {
        final var tex = new Texture(FILE_NAME, ID);
        tex.setValid(true);

        tex.setValid(false);

        assertFalse(tex.isValid());
        assertEquals(ID, tex.getId());
    }

    /**
     * Verifies the default sampling values of a new texture.
     */
    @Test
    void constructor_whenCreated_hasDefaultSampling() {
        final var tex = new Texture(ID);

        assertEquals(1.0f, tex.getScaleU(), DELTA);
        assertEquals(1.0f, tex.getScaleV(), DELTA);
        assertEquals(0.0f, tex.getOffsetU(), DELTA);
        assertEquals(0.0f, tex.getOffsetV(), DELTA);
        assertEquals(TextureWrapMode.REPEAT, tex.getWrapModeU());
        assertEquals(TextureWrapMode.REPEAT, tex.getWrapModeV());
        assertEquals(0, tex.getTextureCoordinatesSet());
        assertTrue(tex.isSamplingDefault());
    }

    /**
     * Verifies that changing the scale makes sampling non default.
     */
    @Test
    void setScale_whenValues_storesValuesAndSamplingIsNotDefault() {
        final var tex = new Texture(FILE_NAME, ID);

        tex.setScaleU(SCALE);
        assertFalse(tex.isSamplingDefault());
        tex.setScaleU(1.0f);
        tex.setScaleV(SCALE);

        assertEquals(1.0f, tex.getScaleU(), DELTA);
        assertEquals(SCALE, tex.getScaleV(), DELTA);
        assertFalse(tex.isSamplingDefault());
    }

    /**
     * Verifies that changing the offset makes sampling non default.
     */
    @Test
    void setOffset_whenValues_storesValuesAndSamplingIsNotDefault() {
        final var tex = new Texture(FILE_NAME, ID);

        tex.setOffsetU(OFFSET);
        assertEquals(OFFSET, tex.getOffsetU(), DELTA);
        assertFalse(tex.isSamplingDefault());
        tex.setOffsetU(0.0f);
        tex.setOffsetV(OFFSET);

        assertEquals(OFFSET, tex.getOffsetV(), DELTA);
        assertFalse(tex.isSamplingDefault());
    }

    /**
     * Verifies that wrap modes are stored and make sampling non default.
     */
    @Test
    void setWrapMode_whenValues_storesValuesAndSamplingIsNotDefault() {
        final var tex = new Texture(FILE_NAME, ID);

        tex.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, tex.getWrapModeU());
        assertFalse(tex.isSamplingDefault());
        tex.setWrapModeU(TextureWrapMode.REPEAT);
        tex.setWrapModeV(TextureWrapMode.MIRRORED_REPEAT);

        assertEquals(TextureWrapMode.MIRRORED_REPEAT, tex.getWrapModeV());
        assertFalse(tex.isSamplingDefault());
    }

    /**
     * Verifies that null wrap modes are rejected.
     */
    @Test
    void setWrapMode_whenNull_throwsIllegalArgumentException() {
        final var tex = new Texture(FILE_NAME, ID);

        assertThrows(IllegalArgumentException.class, () -> tex.setWrapModeU(null));
        assertThrows(IllegalArgumentException.class, () -> tex.setWrapModeV(null));
        assertTrue(tex.isSamplingDefault());
    }

    /**
     * Verifies that the second set of texture coordinates is accepted.
     */
    @Test
    void setTextureCoordinatesSet_whenOne_storesValueAndSamplingIsNotDefault() {
        final var tex = new Texture(FILE_NAME, ID);

        tex.setTextureCoordinatesSet(1);

        assertEquals(1, tex.getTextureCoordinatesSet());
        assertFalse(tex.isSamplingDefault());
        tex.setTextureCoordinatesSet(0);
        assertTrue(tex.isSamplingDefault());
    }

    /**
     * Verifies that sets of texture coordinates other than 0 or 1 are
     * rejected.
     */
    @Test
    void setTextureCoordinatesSet_whenInvalid_throwsIllegalArgumentException() {
        final var tex = new Texture(FILE_NAME, ID);

        assertThrows(IllegalArgumentException.class, () -> tex.setTextureCoordinatesSet(INVALID_COORDINATES_SET));
        assertThrows(IllegalArgumentException.class, () -> tex.setTextureCoordinatesSet(-1));
        assertEquals(0, tex.getTextureCoordinatesSet());
    }

    /**
     * Generates a random size.
     *
     * @return random size.
     */
    private static int randomSize() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        return randomizer.nextInt(MIN_SIZE, MAX_SIZE);
    }
}
