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
package com.irurueta.geometry.io.internal.threeds;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.ThreeDSChunk;
import com.irurueta.geometry.io.ThreeDSMaterial;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static com.irurueta.geometry.io.internal.threeds.ThreeDSTestFileBuilder.chunk;
import static com.irurueta.geometry.io.internal.threeds.ThreeDSTestFileBuilder.concat;
import static com.irurueta.geometry.io.internal.threeds.ThreeDSTestFileBuilder.floats;
import static com.irurueta.geometry.io.internal.threeds.ThreeDSTestFileBuilder.name;
import static com.irurueta.geometry.io.internal.threeds.ThreeDSTestFileBuilder.ushort;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ThreeDSMaterialDecoder}, with both the memory mapped and the random access file accesses.
 */
class ThreeDSMaterialDecoderTest {

    /**
     * Identifier given to the materials.
     */
    private static final int ID = 7;

    /**
     * Name of the materials.
     */
    private static final String NAME = "wood";

    /**
     * Name of the texture files.
     */
    private static final String TEXTURE = "wood.jpg";

    /**
     * Tolerance for float comparisons.
     */
    private static final float TOLERANCE = 1e-3f;

    /**
     * Red component used by the tests.
     */
    private static final int RED = 10;

    /**
     * Green component used by the tests.
     */
    private static final int GREEN = 20;

    /**
     * Blue component used by the tests.
     */
    private static final int BLUE = 30;

    /**
     * Another red component.
     */
    private static final int OTHER_RED = 200;

    /**
     * Another green component.
     */
    private static final int OTHER_GREEN = 150;

    /**
     * Another blue component.
     */
    private static final int OTHER_BLUE = 100;

    /**
     * Maximum colour component.
     */
    private static final int MAX = 255;

    /**
     * Colour component obtained from 0.5.
     */
    private static final int HALF_COLOR = 128;

    /**
     * Colour component obtained from 0.2.
     */
    private static final int FIFTH_COLOR = 51;

    /**
     * Float colour component of one half.
     */
    private static final float HALF = 0.5f;

    /**
     * Float colour component of one fifth.
     */
    private static final float FIFTH = 0.2f;

    /**
     * Float value of two.
     */
    private static final float TWO = 2.0f;

    /**
     * Float value of three.
     */
    private static final float THREE = 3.0f;

    /**
     * Integer percentage of one half.
     */
    private static final int HALF_PERCENT = 50;

    /**
     * Percentage of one quarter.
     */
    private static final int QUARTER_PERCENT = 25;

    /**
     * Full percentage.
     */
    private static final int FULL_PERCENT = 100;

    /**
     * Percentage over the maximum.
     */
    private static final int OVER_PERCENT = 500;

    /**
     * Exponent of the specular coefficient of a shininess of 0.5.
     */
    private static final double HALF_EXPONENT = 5.0;

    /**
     * Specular coefficient of the maximum shininess.
     */
    private static final float MAX_COEFFICIENT = 1024.0f;

    /**
     * Identifier of an unknown chunk.
     */
    private static final int UNKNOWN_ID = 0x1234;

    /**
     * Folder for the files of each test.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that every property in its integer form is read and the file access is left at the end of the entry.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @Test
    void read_whenIntegerProperties_setsEveryProperty() throws IOException, GeometryDataException {
        final var spec = new ThreeDSTestFileBuilder.MaterialSpec(NAME)
                .color24(ThreeDSChunk.MAT_AMBIENT, ThreeDSChunk.COLOR_24, RED, GREEN, BLUE)
                .color24(ThreeDSChunk.MAT_DIFFUSE, ThreeDSChunk.COLOR_24, OTHER_RED, OTHER_GREEN, OTHER_BLUE)
                .color24(ThreeDSChunk.MAT_SPECULAR, ThreeDSChunk.COLOR_24, MAX, 0, 1)
                .percentage(ThreeDSChunk.MAT_SHININESS, HALF_PERCENT)
                .percentage(ThreeDSChunk.MAT_TRANSPARENCY, QUARTER_PERCENT)
                .twoSided()
                .textureMap(TEXTURE);
        final var bytes = new ThreeDSTestFileBuilder().material(spec).rawDataChunk(UNKNOWN_ID, -1, new byte[2]).build();

        for (final var mapped : new boolean[]{true, false}) {
            try (final var fileAccess = open(bytes, mapped)) {
                final var entry = goToEntry(fileAccess);
                final var material = ThreeDSMaterialDecoder.read(fileAccess, entry, ID);

                assertEquals(ID, material.getId());
                assertEquals(NAME, material.getMaterialName());
                assertEquals(RED, material.getAmbientRedColor());
                assertEquals(GREEN, material.getAmbientGreenColor());
                assertEquals(BLUE, material.getAmbientBlueColor());
                assertEquals(OTHER_RED, material.getDiffuseRedColor());
                assertEquals(OTHER_GREEN, material.getDiffuseGreenColor());
                assertEquals(OTHER_BLUE, material.getDiffuseBlueColor());
                assertEquals(MAX, material.getSpecularRedColor());
                assertEquals(0, material.getSpecularGreenColor());
                assertEquals(1, material.getSpecularBlueColor());
                assertEquals((float) Math.pow(2.0, HALF_EXPONENT), material.getSpecularCoefficient(), TOLERANCE);
                assertEquals(QUARTER_PERCENT, material.getTransparency());
                assertTrue(material.isDoubleSided());
                assertEquals(TEXTURE, material.getDiffuseTextureMap().getFileName());
                assertEquals(ID, material.getDiffuseTextureMap().getId());
                assertEquals(entry.getEndStreamPosition(), fileAccess.getPosition());
            }
        }
    }

    /**
     * Checks that every property in its float form is read, rounding and scaling it.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @Test
    void read_whenFloatProperties_setsEveryProperty() throws IOException, GeometryDataException {
        final var spec = new ThreeDSTestFileBuilder.MaterialSpec(NAME)
                .colorF(ThreeDSChunk.MAT_AMBIENT, ThreeDSChunk.COLOR_F, 0.0f, HALF, 1.0f)
                .colorF(ThreeDSChunk.MAT_DIFFUSE, ThreeDSChunk.COLOR_F, -1.0f, 2.0f, FIFTH)
                .colorF(ThreeDSChunk.MAT_SPECULAR, ThreeDSChunk.COLOR_F, 1.0f, 1.0f, 1.0f)
                .percentageF(ThreeDSChunk.MAT_SHININESS, 1.0f)
                .percentageF(ThreeDSChunk.MAT_TRANSPARENCY, 0.25f);
        final var bytes = new ThreeDSTestFileBuilder().material(spec).build();

        try (final var fileAccess = open(bytes, true)) {
            final var material = ThreeDSMaterialDecoder.read(fileAccess, goToEntry(fileAccess), ID);

            assertEquals(0, material.getAmbientRedColor());
            assertEquals(HALF_COLOR, material.getAmbientGreenColor());
            assertEquals(MAX, material.getAmbientBlueColor());
            assertEquals(0, material.getDiffuseRedColor());
            assertEquals(MAX, material.getDiffuseGreenColor());
            assertEquals(FIFTH_COLOR, material.getDiffuseBlueColor());
            assertEquals(MAX, material.getSpecularBlueColor());
            assertEquals(MAX_COEFFICIENT, material.getSpecularCoefficient(), TOLERANCE);
            assertEquals(QUARTER_PERCENT, material.getTransparency());
            assertFalse(material.isDoubleSided());
            assertFalse(material.isDiffuseTextureMapAvailable());
        }
    }

    /**
     * Checks that shininess 0 and 100 give the coefficients 1 and 1024, and that percentages are clamped.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @Test
    void read_whenShininessBounds_setsCoefficientAndClamps() throws IOException, GeometryDataException {
        assertEquals(1.0f, readSpec(new ThreeDSTestFileBuilder.MaterialSpec(NAME)
                .percentage(ThreeDSChunk.MAT_SHININESS, 0)).getSpecularCoefficient(), TOLERANCE);
        assertEquals(MAX_COEFFICIENT, readSpec(new ThreeDSTestFileBuilder.MaterialSpec(NAME)
                .percentage(ThreeDSChunk.MAT_SHININESS, FULL_PERCENT)).getSpecularCoefficient(), TOLERANCE);
        assertEquals(FULL_PERCENT, readSpec(new ThreeDSTestFileBuilder.MaterialSpec(NAME)
                .percentage(ThreeDSChunk.MAT_TRANSPARENCY, OVER_PERCENT)).getTransparency());
        assertEquals(0, readSpec(new ThreeDSTestFileBuilder.MaterialSpec(NAME)
                .percentageF(ThreeDSChunk.MAT_TRANSPARENCY, -TWO)).getTransparency());
        assertEquals(FULL_PERCENT, readSpec(new ThreeDSTestFileBuilder.MaterialSpec(NAME)
                .percentageF(ThreeDSChunk.MAT_TRANSPARENCY, THREE)).getTransparency());
    }

    /**
     * Checks that a linear colour alone is used.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @Test
    void read_whenOnlyLinearColor_usesIt() throws IOException, GeometryDataException {
        final var spec = new ThreeDSTestFileBuilder.MaterialSpec(NAME)
                .color24(ThreeDSChunk.MAT_AMBIENT, ThreeDSChunk.LIN_COLOR_24, RED, GREEN, BLUE)
                .colorF(ThreeDSChunk.MAT_DIFFUSE, ThreeDSChunk.LIN_COLOR_F, 1.0f, 0.0f, 0.0f);
        final var material = readSpec(spec);

        assertEquals(RED, material.getAmbientRedColor());
        assertEquals(BLUE, material.getAmbientBlueColor());
        assertEquals(MAX, material.getDiffuseRedColor());
        assertEquals(0, material.getDiffuseGreenColor());
    }

    /**
     * Checks that the plain colour is preferred over the linear one, in either order.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @Test
    void read_whenLinearAndPlainColor_prefersPlain() throws IOException, GeometryDataException {
        final var linear = chunk(ThreeDSChunk.LIN_COLOR_24, new byte[]{1, 2, 3});
        final var plain = chunk(ThreeDSChunk.COLOR_24, new byte[]{(byte) RED, (byte) GREEN, (byte) BLUE});
        final var first = readEntry(chunk(ThreeDSChunk.MAT_DIFFUSE, concat(linear, plain)));
        final var second = readEntry(chunk(ThreeDSChunk.MAT_DIFFUSE, concat(plain, linear)));

        assertEquals(RED, first.getDiffuseRedColor());
        assertEquals(RED, second.getDiffuseRedColor());
        assertEquals(GREEN, second.getDiffuseGreenColor());
        assertFalse(first.isMaterialNameAvailable());
    }

    /**
     * Checks that property chunks without usable child leave the properties unset.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @Test
    void read_whenPropertiesWithoutChild_leavesThemUnset() throws IOException, GeometryDataException {
        final var unknown = chunk(0x4321, new byte[1]);
        final var material = readEntry(
                chunk(ThreeDSChunk.MAT_AMBIENT, new byte[0]),
                chunk(ThreeDSChunk.MAT_DIFFUSE, unknown),
                chunk(ThreeDSChunk.MAT_SPECULAR, new byte[0]),
                chunk(ThreeDSChunk.MAT_SHININESS, unknown),
                chunk(ThreeDSChunk.MAT_TRANSPARENCY, new byte[0]),
                chunk(ThreeDSChunk.MAT_TEXMAP, unknown));

        assertFalse(material.isAmbientColorAvailable());
        assertFalse(material.isDiffuseColorAvailable());
        assertFalse(material.isSpecularColorAvailable());
        assertFalse(material.isSpecularCoefficientAvailable());
        assertFalse(material.isTransparencyAvailable());
        assertFalse(material.isDiffuseTextureMapAvailable());
        assertNull(material.getMaterialName());
    }

    /**
     * Checks that unknown chunks are skipped.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @Test
    void read_whenUnknownChildren_skipsThem() throws IOException, GeometryDataException {
        final var material = readEntry(
                chunk(ThreeDSChunk.MAT_SHADING, ushort(3)),
                chunk(ThreeDSChunk.MAT_NAME, name(NAME)),
                chunk(ThreeDSChunk.MAT_WIRE, new byte[0]));

        assertEquals(NAME, material.getMaterialName());
        assertFalse(material.isDoubleSided());
    }

    /**
     * Checks that a truncated colour is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenTruncatedChild_throwsGeometryDataException() throws IOException {
        final var shortColor = chunk(ThreeDSChunk.MAT_DIFFUSE, chunk(ThreeDSChunk.COLOR_24, new byte[]{1, 2}));
        final var shortFloat = chunk(ThreeDSChunk.MAT_SHININESS,
                chunk(ThreeDSChunk.FLOAT_PERCENTAGE, new byte[]{1, 2}));
        final var shortInt = chunk(ThreeDSChunk.MAT_SHININESS, chunk(ThreeDSChunk.INT_PERCENTAGE, new byte[]{1}));
        final var badSize = chunk(ThreeDSChunk.MAT_DIFFUSE, 100, new byte[1]);

        assertThrows(GeometryDataException.class, () -> readEntry(shortColor));
        assertThrows(GeometryDataException.class, () -> readEntry(shortFloat));
        assertThrows(GeometryDataException.class, () -> readEntry(shortInt));
        assertThrows(GeometryDataException.class, () -> readEntry(badSize));
    }

    /**
     * Checks that non finite floats are rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenNonFiniteFloat_throwsGeometryDataException() throws IOException {
        final var nanColor = chunk(ThreeDSChunk.MAT_DIFFUSE,
                chunk(ThreeDSChunk.COLOR_F, floats(0.0f, Float.NaN, 0.0f)));
        final var infinitePercentage = chunk(ThreeDSChunk.MAT_TRANSPARENCY,
                chunk(ThreeDSChunk.FLOAT_PERCENTAGE, floats(Float.POSITIVE_INFINITY)));

        assertThrows(GeometryDataException.class, () -> readEntry(nanColor));
        assertThrows(GeometryDataException.class, () -> readEntry(infinitePercentage));
    }

    /**
     * Reads a material built with the spec.
     *
     * @param spec material to write.
     * @return the material read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    private ThreeDSMaterial readSpec(final ThreeDSTestFileBuilder.MaterialSpec spec)
            throws IOException, GeometryDataException {
        final var bytes = new ThreeDSTestFileBuilder().material(spec).build();
        try (final var fileAccess = open(bytes, false)) {
            return ThreeDSMaterialDecoder.read(fileAccess, goToEntry(fileAccess), ID);
        }
    }

    /**
     * Reads a material entry made of the given children.
     *
     * @param children chunks inside the entry.
     * @return the material read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    private ThreeDSMaterial readEntry(final byte[]... children) throws IOException, GeometryDataException {
        final var bytes = new ThreeDSTestFileBuilder()
                .rawDataChunk(ThreeDSChunk.MAT_ENTRY, ThreeDSTestFileBuilder.COMPUTED_SIZE, concat(children))
                .build();
        try (final var fileAccess = open(bytes, true)) {
            final var entry = goToEntry(fileAccess);
            final var material = ThreeDSMaterialDecoder.read(fileAccess, entry, ID);
            assertEquals(entry.getEndStreamPosition(), fileAccess.getPosition());
            return material;
        }
    }

    /**
     * Moves the file access to the first material entry of a file made by {@link ThreeDSTestFileBuilder}.
     *
     * @param fileAccess file access at the start of the file.
     * @return header of the material entry.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    private static ThreeDSChunk goToEntry(final AbstractFileAccess fileAccess)
            throws IOException, GeometryDataException {
        ThreeDSChunk.read(fileAccess);
        final var version = ThreeDSChunk.read(fileAccess);
        fileAccess.seek(version.getEndStreamPosition());
        ThreeDSChunk.read(fileAccess);
        final var meshVersion = ThreeDSChunk.read(fileAccess);
        fileAccess.seek(meshVersion.getEndStreamPosition());
        final var entry = ThreeDSChunkReader.readChild(fileAccess, Long.MAX_VALUE);
        assertEquals(ThreeDSChunk.MAT_ENTRY, entry.getChunkId());
        return entry;
    }

    /**
     * Opens a file access over bytes written into a temporary file.
     *
     * @param bytes  content of the file.
     * @param mapped true to use the memory mapped file access, false for the random access file one.
     * @return the file access.
     * @throws IOException if an I/O error occurs.
     */
    private AbstractFileAccess open(final byte[] bytes, final boolean mapped) throws IOException {
        final var path = Files.createTempFile(tempDir, "material", ".3ds");
        Files.write(path, bytes);
        final File file = path.toFile();
        if (mapped) {
            return new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        }
        return new FileAccess(file, FileChannel.MapMode.READ_ONLY);
    }
}
