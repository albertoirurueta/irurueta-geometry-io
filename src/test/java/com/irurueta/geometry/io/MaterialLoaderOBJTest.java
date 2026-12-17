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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests {@link MaterialLoaderOBJ}.
 */
class MaterialLoaderOBJTest {

    /**
     * Seed of the random generator used to create binary garbage.
     */
    private static final long SEED = 4321L;

    /**
     * Path of an existing material file.
     */
    private static final String POTRO_MTL = "./src/test/java/com/irurueta/geometry/io/potro.mtl";

    /**
     * Path of a non-existing material file.
     */
    private static final String FAKE_MTL = "fake.mtl";

    /**
     * Maximum value of a color component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Color component value corresponding to 0.5.
     */
    private static final int HALF_COLOR = 127;

    /**
     * Transparency of a fully transparent material.
     */
    private static final int MAX_TRANSPARENCY = 100;

    /**
     * Transparency corresponding to 0.5.
     */
    private static final int HALF_TRANSPARENCY = 50;

    /**
     * Expected specular coefficient set by the "Ns" directive.
     */
    private static final float SPECULAR_COEFFICIENT = 10.5f;

    /**
     * Illumination value that does not match any model.
     */
    private static final int INVALID_ILLUMINATION = 99;

    /**
     * Number of random binary files to be loaded.
     */
    private static final int GARBAGE_FILES = 20;

    /**
     * Minimum size in bytes of a random binary file.
     */
    private static final int GARBAGE_MIN_SIZE = 512;

    /**
     * Increment in size in bytes between consecutive random binary files.
     */
    private static final int GARBAGE_SIZE_STEP = 50;

    /**
     * Temporary folder where generated files are stored.
     */
    @TempDir
    private Path tempDir;

    /**
     * Counter used to generate unique names for generated files.
     */
    private int counter;

    /**
     * Checks that the default constructor creates a loader that is not ready.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenDefault_createsLoaderNotReady() throws IOException {
        try (final var loader = new MaterialLoaderOBJ()) {
            assertFalse(loader.isReady());
            assertFalse(loader.areMaterialsAvailable());
            assertNotNull(loader.getMaterials());
            assertEquals(0, loader.getMaterials().size());
            assertEquals(MaterialLoaderOBJ.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY,
                    loader.getFileSizeLimitToKeepInMemory());
            assertFalse(loader.hasFile());
            assertEquals(MaterialLoaderOBJ.DEFAULT_TEXTURE_VALIDATION_ENABLED, loader.isTextureValidationEnabled());
            assertFalse(loader.isLocked());
            assertNull(loader.getListener());
        }
    }

    /**
     * Checks that the constructor with a file creates a ready loader.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFile_createsReadyLoader() throws IOException {
        try (final var loader = new MaterialLoaderOBJ(new File(POTRO_MTL))) {
            assertTrue(loader.isReady());
            assertFalse(loader.areMaterialsAvailable());
            assertNotNull(loader.getMaterials());
            assertEquals(0, loader.getMaterials().size());
            assertEquals(MaterialLoaderOBJ.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY,
                    loader.getFileSizeLimitToKeepInMemory());
            assertTrue(loader.hasFile());
            assertEquals(MaterialLoaderOBJ.DEFAULT_TEXTURE_VALIDATION_ENABLED, loader.isTextureValidationEnabled());
            assertFalse(loader.isLocked());
            assertNull(loader.getListener());
        }
    }

    /**
     * Checks that the constructor with a missing file throws an IOException.
     */
    @Test
    void constructor_whenFileMissing_throwsIOException() {
        final var file = new File(FAKE_MTL);

        //noinspection resource
        assertThrows(IOException.class, () -> new MaterialLoaderOBJ(file));
    }

    /**
     * Checks that the constructor with a listener creates a loader that is not ready.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenListener_createsLoaderNotReady() throws IOException {
        final var listener = mock(MaterialLoaderListener.class);

        try (final var loader = new MaterialLoaderOBJ(listener)) {
            assertFalse(loader.isReady());
            assertFalse(loader.areMaterialsAvailable());
            assertNotNull(loader.getMaterials());
            assertEquals(0, loader.getMaterials().size());
            assertEquals(MaterialLoaderOBJ.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY,
                    loader.getFileSizeLimitToKeepInMemory());
            assertFalse(loader.hasFile());
            assertEquals(MaterialLoaderOBJ.DEFAULT_TEXTURE_VALIDATION_ENABLED, loader.isTextureValidationEnabled());
            assertFalse(loader.isLocked());
            assertSame(listener, loader.getListener());
        }
    }

    /**
     * Checks that the constructor with a file and a listener creates a ready loader.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFileAndListener_createsReadyLoader() throws IOException {
        final var listener = mock(MaterialLoaderListener.class);

        try (final var loader = new MaterialLoaderOBJ(new File(POTRO_MTL), listener)) {
            assertTrue(loader.isReady());
            assertFalse(loader.areMaterialsAvailable());
            assertNotNull(loader.getMaterials());
            assertEquals(0, loader.getMaterials().size());
            assertEquals(MaterialLoaderOBJ.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY,
                    loader.getFileSizeLimitToKeepInMemory());
            assertTrue(loader.hasFile());
            assertEquals(MaterialLoaderOBJ.DEFAULT_TEXTURE_VALIDATION_ENABLED, loader.isTextureValidationEnabled());
            assertFalse(loader.isLocked());
            assertSame(listener, loader.getListener());
        }
    }

    /**
     * Checks that the constructor with a missing file and a listener throws an IOException.
     */
    @Test
    void constructor_whenFileMissingAndListener_throwsIOException() {
        final var file = new File(FAKE_MTL);
        final var listener = mock(MaterialLoaderListener.class);

        //noinspection resource
        assertThrows(IOException.class, () -> new MaterialLoaderOBJ(file, listener));
    }

    /**
     * Checks that loading a valid file returns its materials and notifies the listener while the loader is locked.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenValidFile_returnsMaterials() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var listener = createListener(true);

        try (final var loader = new MaterialLoaderOBJ(new File(POTRO_MTL), listener)) {
            assertFalse(loader.areMaterialsAvailable());
            assertTrue(loader.getMaterials().isEmpty());

            final var materials = loader.load();

            assertFalse(materials.isEmpty());
            assertTrue(loader.areMaterialsAvailable());
            assertSame(materials, loader.getMaterials());
            for (final var material : materials) {
                assertTrue(material.getId() >= 0 && material.getId() < materials.size());
            }
            verify(listener).onLoadStart(loader);
            verify(listener).onLoadEnd(loader);
        }
    }

    /**
     * Checks that loading a file whose textures are not valid throws a LoaderException.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void load_whenTexturesAreInvalid_throwsLoaderException() throws IOException {
        final var listener = createListener(false);

        try (final var loader = new MaterialLoaderOBJ(new File(POTRO_MTL), listener)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that loading with a loader that has no file throws a NotReadyException even when a listener is set.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void load_whenNoFileAndListener_throwsNotReadyException() throws IOException {
        final var listener = createListener(true);

        try (final var loader = new MaterialLoaderOBJ(listener)) {
            assertThrows(NotReadyException.class, loader::load);
        }
    }

    /**
     * Checks that materials can be found by name after loading.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void getMaterialByName_whenLoaded_returnsMaterial() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var listener = createListener(true);

        try (final var loader = new MaterialLoaderOBJ(new File(POTRO_MTL), listener)) {
            assertFalse(loader.areMaterialsAvailable());
            assertTrue(loader.getMaterials().isEmpty());

            final var materials = loader.load();
            loader.close();

            for (final var material : materials) {
                final var material2 = (MaterialOBJ) material;
                final var material3 = loader.getMaterialByName(material2.getMaterialName());
                assertSame(material2, material3);
                assertTrue(loader.containsMaterial(material2.getMaterialName()));
            }
        }
    }

    /**
     * Checks that a non-existing material name is not found.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void getMaterialByName_whenNonExistingName_returnsNull() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var listener = createListener(true);

        try (final var loader = new MaterialLoaderOBJ(new File(POTRO_MTL), listener)) {
            loader.load();

            assertNull(loader.getMaterialByName(""));
            assertFalse(loader.containsMaterial(""));
        }
    }

    /**
     * Checks that materials can be found by the name of any of their texture maps after loading.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void getMaterialByTextureMapName_whenLoaded_returnsMaterial() throws IOException, LockedException,
            NotReadyException, LoaderException {
        final var listener = createListener(true);

        try (final var loader = new MaterialLoaderOBJ(new File(POTRO_MTL), listener)) {
            assertFalse(loader.areMaterialsAvailable());
            assertTrue(loader.getMaterials().isEmpty());

            final var materials = loader.load();

            for (final var material : materials) {
                final var textures = new Texture[]{material.getAlphaTextureMap(), material.getAmbientTextureMap(),
                        material.getBumpTextureMap(), material.getDiffuseTextureMap(),
                        material.getSpecularTextureMap()};

                for (final var texture : textures) {
                    if (texture != null) {
                        final var material2 = loader.getMaterialByTextureMapName(texture.getFileName());
                        assertSame(material, material2);
                    }
                }
            }
        }
    }

    /**
     * Checks that a non-existing texture name is not found.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void getMaterialByTextureMapName_whenNonExistingName_returnsNull() throws IOException, LockedException,
            NotReadyException, LoaderException {
        final var listener = createListener(true);

        try (final var loader = new MaterialLoaderOBJ(new File(POTRO_MTL), listener)) {
            loader.load();

            assertNull(loader.getMaterialByTextureMapName(""));
        }
    }

    /**
     * Checks that texture validation is enabled by default and can be disabled.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setTextureValidationEnabled_whenDisabled_storesValue() throws IOException {
        try (final var loader = new MaterialLoaderOBJ()) {
            assertTrue(loader.isTextureValidationEnabled());

            loader.setTextureValidationEnabled(false);

            assertFalse(loader.isTextureValidationEnabled());
        }
    }

    /**
     * Checks that the file size limit has a default value and can be changed.
     *
     * @throws LockedException if the loader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setFileSizeLimitToKeepInMemory_whenNewValue_storesValue() throws LockedException, IOException {
        try (final var loader = new MaterialLoaderOBJ()) {
            assertEquals(MaterialLoaderOBJ.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY,
                    loader.getFileSizeLimitToKeepInMemory());

            loader.setFileSizeLimitToKeepInMemory(MaterialLoaderOBJ.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY / 2);

            assertEquals(MaterialLoaderOBJ.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY / 2,
                    loader.getFileSizeLimitToKeepInMemory());
        }
    }

    /**
     * Checks that the listener is null by default and can be changed.
     *
     * @throws LockedException if the loader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setListener_whenNewListener_storesListener() throws LockedException, IOException {
        final var listener = mock(MaterialLoaderListener.class);

        try (final var loader = new MaterialLoaderOBJ()) {
            assertNull(loader.getListener());

            loader.setListener(listener);

            assertSame(listener, loader.getListener());
        }
    }

    /**
     * Checks that a file can be set more than once.
     *
     * @throws LockedException if the loader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setFile_whenCalledTwice_hasFile() throws LockedException, IOException {
        final var file = new File(POTRO_MTL);

        try (final var loader = new MaterialLoaderOBJ()) {
            assertFalse(loader.hasFile());

            loader.setFile(file);
            assertTrue(loader.hasFile());

            loader.setFile(file);
            assertTrue(loader.hasFile());
        }
    }

    /**
     * Checks that closing a loader releases its file.
     *
     * @throws LockedException if the loader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void close_whenFileIsSet_releasesFile() throws LockedException, IOException {
        final var loader = new MaterialLoaderOBJ();
        loader.setFile(new File(POTRO_MTL));
        assertTrue(loader.hasFile());

        loader.close();

        assertFalse(loader.hasFile());
    }

    /**
     * Checks that every color, coefficient, transparency and illumination directive is parsed.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenAllScalarDirectives_parsesEveryValue() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var file = writeMtl("# comment", "", "   ", "\t", "newmtl first", "Ka 1.0 0.5 0.0", "Kd 0.0 1.0 0.5",
                "Ks 0.5 0.0 1.0", "Ns 10.5", "d 0.5", "illum 2");

        try (final var loader = new MaterialLoaderOBJ(file, createListener(true))) {
            final var materials = loader.load();

            assertEquals(1, materials.size());
            assertTrue(loader.areMaterialsAvailable());
            final var material = loader.getMaterialByName("first");
            assertNotNull(material);
            assertEquals("first", material.getMaterialName());
            assertEquals(0, material.getId());
            assertEquals(MAX_COLOR, material.getAmbientRedColor());
            assertEquals(HALF_COLOR, material.getAmbientGreenColor());
            assertEquals(0, material.getAmbientBlueColor());
            assertEquals(0, material.getDiffuseRedColor());
            assertEquals(MAX_COLOR, material.getDiffuseGreenColor());
            assertEquals(HALF_COLOR, material.getDiffuseBlueColor());
            assertEquals(HALF_COLOR, material.getSpecularRedColor());
            assertEquals(0, material.getSpecularGreenColor());
            assertEquals(MAX_COLOR, material.getSpecularBlueColor());
            assertEquals(SPECULAR_COEFFICIENT, material.getSpecularCoefficient(), 0.0f);
            assertEquals(HALF_TRANSPARENCY, material.getTransparency());
            assertEquals(Illumination.HIGHLIGHT_ON, material.getIllumination());
        }
    }

    /**
     * Checks alias directives (Tr), ignored directives (Ni), mixed case commands and several materials.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenAliasesAndMixedCase_parsesAllMaterials() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var file = writeMtl("NEWMTL one", "NI 3.0", "tr 1.0", "ILLUM 1", "unknown directive", "newmtl two words",
                "KA 0.0 0.0 0.0");

        try (final var loader = new MaterialLoaderOBJ(file, createListener(true))) {
            final var materials = loader.load();

            assertEquals(2, materials.size());
            final var one = loader.getMaterialByName("one");
            assertNotNull(one);
            assertFalse(one.isSpecularCoefficientAvailable());
            assertEquals(MAX_TRANSPARENCY, one.getTransparency());
            assertEquals(Illumination.COLOR_AND_AMBIENT_ON, one.getIllumination());
            assertTrue(loader.containsMaterial("two words"));
            assertFalse(loader.containsMaterial("three"));
            assertNull(loader.getMaterialByName(null));
            assertNull(loader.getMaterialByTextureMapName(null));
        }
    }

    /**
     * Checks that "Ni" does not modify the specular coefficient, before or after "Ns".
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenNiDirective_doesNotChangeSpecularCoefficient() throws IOException, LockedException,
            NotReadyException, LoaderException {
        final var file = writeMtl("newmtl before", "Ni 3.0", "newmtl after", "Ns 10.5", "Ni 3.0", "newmtl bad",
                "Ni nope");

        try (final var loader = new MaterialLoaderOBJ(file)) {
            loader.load();

            assertFalse(loader.getMaterialByName("before").isSpecularCoefficientAvailable());
            assertEquals(SPECULAR_COEFFICIENT, loader.getMaterialByName("after").getSpecularCoefficient(), 0.0f);
            assertTrue(loader.containsMaterial("bad"));
        }
    }

    /**
     * Checks that "Ni" before any material is ignored like any unknown directive.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenNiBeforeMaterial_isIgnored() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var file = writeMtl("Ni 1.0", "newmtl late");

        try (final var loader = new MaterialLoaderOBJ(file)) {
            loader.load();

            assertTrue(loader.containsMaterial("late"));
        }
    }

    /**
     * Checks that "Tr" and "d" (which is 1 - Tr) are stored as a transparency from 0 (opaque) to 100.
     *
     * @param line     transparency directive.
     * @param expected expected stored transparency.
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @ParameterizedTest
    @CsvSource({"Tr 0,0", "Tr 1,100", "Tr 0.3,30", "Tr 2,100", "Tr -1,0", "d 1,0", "d 0.7,30", "d 0,100",
            "d 2,0", "d -1,100"})
    void load_whenTransparencyDirective_storesTransparency(final String line, final int expected) throws IOException,
            LockedException, NotReadyException, LoaderException {
        final var file = writeMtl("newmtl m", line);

        try (final var loader = new MaterialLoaderOBJ(file)) {
            loader.load();

            assertEquals(expected, loader.getMaterialByName("m").getTransparency());
        }
    }

    /**
     * Checks that texture options are dropped and the file name is kept.
     *
     * @param arguments texture command arguments.
     * @param expected  expected file name.
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "tex.png|tex.png",
            "my texture.png|my texture.png",
            "-blendu on tex.png|tex.png",
            "-blendv off tex.png|tex.png",
            "-cc on tex.png|tex.png",
            "-clamp on tex.png|tex.png",
            "-boost 1.5 tex.png|tex.png",
            "-bm 0.5 tex.png|tex.png",
            "-texres 256 tex.png|tex.png",
            "-imfchan m_ tex.png|tex.png",
            "-type sphere tex.png|tex.png",
            "-mm 0 1 tex.png|tex.png",
            "-o 1 tex.png|tex.png",
            "-o 1 2 tex.png|tex.png",
            "-o 1 2 3 tex.png|tex.png",
            "-s 1 2 3 tex.png|tex.png",
            "-t 1 2 tex.png|tex.png",
            "-bm 1 -clamp on -o 0 0 0 -mm 0 1 my texture.png|my texture.png",
            "-s 1 2 my texture.png|my texture.png",
            "-weird.png|-weird.png",
            "-unknown option.png|-unknown option.png",
            "-bm|-bm",
            "-bm 0.5|-bm 0.5",
            "-o|-o",
            "-o 1|-o 1"})
    void load_whenTextureOptions_keepsOnlyFileName(final String arguments, final String expected)
            throws IOException, LockedException, NotReadyException, LoaderException {
        final var file = writeMtl("newmtl m", "map_Kd " + arguments);

        try (final var loader = new MaterialLoaderOBJ(file)) {
            loader.load();

            assertEquals(expected, loader.getMaterialByName("m").getDiffuseTextureMap().getFileName());
        }
    }

    /**
     * Checks that texture options are dropped for the bump directive.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenBumpWithBmOption_keepsOnlyFileName() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var file = writeMtl("newmtl m", "bump -bm 0.8 bump map.png");

        try (final var loader = new MaterialLoaderOBJ(file)) {
            loader.load();

            assertEquals("bump map.png", loader.getMaterialByName("m").getBumpTextureMap().getFileName());
        }
    }

    /**
     * Checks that a texture command before any material raises a descriptive LoaderException without wrapping
     * a NullPointerException.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void load_whenMapKdBeforeMaterial_throwsDescriptiveLoaderException() throws IOException {
        final var file = writeMtl("map_Kd a.png", "newmtl late");

        try (final var loader = new MaterialLoaderOBJ(file)) {
            final var exception = assertThrows(LoaderException.class, loader::load);

            assertTrue(exception.getMessage().contains("map_Kd"));
            assertTrue(exception.getMessage().contains("before any newmtl"));
            Throwable cause = exception;
            while (cause != null) {
                assertFalse(cause instanceof NullPointerException);
                cause = cause.getCause();
            }
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a continued line is joined with the following one.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenContinuedLine_joinsLines() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var file = writeMtl("newmtl m", "Kd 1.0 \\", "0.5 0.0", "map_Kd -bm 1 \\", "tex.png");

        try (final var loader = new MaterialLoaderOBJ(file)) {
            loader.load();

            final var material = loader.getMaterialByName("m");
            assertEquals(MAX_COLOR, material.getDiffuseRedColor());
            assertEquals(HALF_COLOR, material.getDiffuseGreenColor());
            assertEquals(0, material.getDiffuseBlueColor());
            assertEquals("tex.png", material.getDiffuseTextureMap().getFileName());
        }
    }

    /**
     * Checks that unsupported directives are ignored and the rest of the file is loaded.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenUnsupportedDirectives_ignoresThemAndLoadsRest() throws IOException, LockedException,
            NotReadyException, LoaderException {
        final var file = writeMtl("newmtl m", "Ke 1 1 1", "map_Ns spec.png", "norm normal.png", "disp disp.png",
                "Ns 10.5");

        try (final var loader = new MaterialLoaderOBJ(file)) {
            loader.load();

            final var material = loader.getMaterialByName("m");
            assertEquals(SPECULAR_COEFFICIENT, material.getSpecularCoefficient(), 0.0f);
            assertNull(material.getBumpTextureMap());
            assertNull(material.getSpecularTextureMap());
            assertNull(material.getAlphaTextureMap());
        }
    }

    /**
     * Checks that every texture map directive is parsed when texture validation succeeds.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenTextureDirectives_parsesAllTextureMaps() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var file = writeMtl("newmtl tex", "map_Kd diffuse.png", "map_Ka ambient.png", "map_Ks specular.png",
                "map_d alpha.png", "map_bump bump.png");

        try (final var loader = new MaterialLoaderOBJ(file, createListener(true))) {
            loader.load();

            final var material = loader.getMaterialByName("tex");
            assertNotNull(material);
            assertEquals("diffuse.png", material.getDiffuseTextureMap().getFileName());
            assertEquals("ambient.png", material.getAmbientTextureMap().getFileName());
            assertEquals("specular.png", material.getSpecularTextureMap().getFileName());
            assertEquals("alpha.png", material.getAlphaTextureMap().getFileName());
            assertEquals("bump.png", material.getBumpTextureMap().getFileName());
            assertSame(material, loader.getMaterialByTextureMapName("diffuse.png"));
            assertSame(material, loader.getMaterialByTextureMapName("ambient.png"));
            assertSame(material, loader.getMaterialByTextureMapName("specular.png"));
            assertSame(material, loader.getMaterialByTextureMapName("alpha.png"));
        }
    }

    /**
     * Checks that non-ASCII material and texture names are read identically by the mapped reader (limit large
     * enough to keep the file in memory) and the streaming reader (limit of zero).
     *
     * @param limit file size limit to keep files in memory.
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @ParameterizedTest
    @ValueSource(longs = {Long.MAX_VALUE, 0L})
    void load_whenNonAsciiNames_decodesThemWithBothReaders(final long limit) throws IOException, LockedException,
            NotReadyException, LoaderException {
        final var path = tempDir.resolve("unicode.mtl");
        Files.writeString(path, "newmtl caf\u00e9 \u65e5\u672c\nmap_Kd texturas/ma\u00f1ana\ud83d\ude00.png\n",
                StandardCharsets.UTF_8);
        final var file = path.toFile();

        try (final var loader = new MaterialLoaderOBJ()) {
            loader.setFileSizeLimitToKeepInMemory(limit);
            loader.setFile(file);
            loader.load();

            final var material = loader.getMaterialByName("caf\u00e9 \u65e5\u672c");
            assertNotNull(material);
            assertEquals("texturas/ma\u00f1ana\ud83d\ude00.png", material.getDiffuseTextureMap().getFileName());
            assertSame(material, loader.getMaterialByTextureMapName("texturas/ma\u00f1ana\ud83d\ude00.png"));
        }
    }

    /**
     * Checks the bump alias directive without any listener (no validation possible).
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenBumpAliasWithoutListener_parsesBumpTexture() throws IOException, LockedException,
            NotReadyException, LoaderException {
        final var file = writeMtl("newmtl tex", "bump bump.png");

        try (final var loader = new MaterialLoaderOBJ(file)) {
            loader.load();

            final var material = loader.getMaterialByName("tex");
            assertNotNull(material);
            assertEquals("bump.png", material.getBumpTextureMap().getFileName());
        }
    }

    /**
     * Checks that texture validation failures raise a LoaderException for every texture directive.
     *
     * @param directive texture directive.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"map_Kd", "map_Ka", "map_Ks", "map_d", "map_bump"})
    void load_whenTextureValidationFails_throwsLoaderException(final String directive) throws IOException {
        final var file = writeMtl("newmtl tex", directive + " texture.png");

        try (final var loader = new MaterialLoaderOBJ(file, createListener(false))) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that invalid textures are accepted when texture validation is disabled.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenValidationDisabledAndTextureInvalid_loadsMaterial() throws IOException, LockedException,
            NotReadyException, LoaderException {
        final var file = writeMtl("newmtl tex", "map_Kd texture.png");

        try (final var loader = new MaterialLoaderOBJ(file, createListener(false))) {
            loader.setTextureValidationEnabled(false);
            loader.load();

            assertTrue(loader.containsMaterial("tex"));
        }
    }

    /**
     * Checks that malformed directives raise a LoaderException.
     *
     * @param line malformed directive.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"Ka 1.0 0.5", "Ka a b c", "Kd 1.0", "Kd x y z", "Ks", "Ks 1 2 q", "Ns", "Ns abc", "d",
            "d xyz", "Tr", "illum", "illum abc"})
    void load_whenMalformedDirective_throwsLoaderException(final String line) throws IOException {
        final var file = writeMtl("newmtl broken", line);

        try (final var loader = new MaterialLoaderOBJ(file, createListener(true))) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that properties given before any material is declared raise a LoaderException.
     *
     * @param line property directive.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"Ka 1 1 1", "Kd 1 1 1", "Ks 1 1 1", "Ns 1", "d 1", "Tr 1", "illum 1",
            "map_Kd a.png", "map_Ka a.png", "map_Ks a.png", "map_d a.png", "map_bump a.png"})
    void load_whenPropertyBeforeMaterial_throwsLoaderException(final String line) throws IOException {
        final var file = writeMtl(line, "newmtl late");

        try (final var loader = new MaterialLoaderOBJ(file, createListener(true))) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that files without any material definition produce an empty set instead of failing unexpectedly.
     *
     * @param lines file contents.
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @ParameterizedTest
    @MethodSource("filesWithoutMaterials")
    void load_whenNoMaterialIsDefined_returnsEmptySet(final String[] lines) throws IOException, LockedException,
            NotReadyException, LoaderException {
        final var file = writeMtl(lines);

        try (final var loader = new MaterialLoaderOBJ(file, createListener(true))) {
            final var materials = loader.load();
            assertTrue(materials.isEmpty());
            assertFalse(loader.isLocked());

            // can be loaded again
            assertTrue(loader.load().isEmpty());
        }
    }

    /**
     * Checks that a loader is unlocked after failing to load a hostile file, and that materials from a previous
     * load are not leaked into a later one.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenFileIsCorrupted_unlocksLoader() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var file = writeMtl("newmtl a", "Ka x y z");

        try (final var loader = new MaterialLoaderOBJ(file, createListener(true))) {
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());

            loader.setFile(writeMtl("# nothing"));
            assertTrue(loader.load().isEmpty());
        }
    }

    /**
     * Checks that binary garbage only produces checked exceptions.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     */
    @Test
    void load_whenFileIsBinaryGarbage_onlyCheckedExceptionsAreThrown() throws IOException, LockedException,
            NotReadyException {
        final var random = new Random(SEED);
        for (var i = 0; i < GARBAGE_FILES; i++) {
            final var bytes = new byte[GARBAGE_MIN_SIZE + i * GARBAGE_SIZE_STEP];
            random.nextBytes(bytes);
            final var path = tempDir.resolve("garbage" + i + ".mtl");
            Files.write(path, bytes);

            try (final var loader = new MaterialLoaderOBJ(path.toFile(), createListener(true))) {
                try {
                    loader.load();
                } catch (final LoaderException ignore) {
                    // expected
                }
            }
        }
    }

    /**
     * Checks that an out of range illumination value yields a null illumination.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the loader is unexpectedly locked.
     * @throws NotReadyException if the loader is unexpectedly not ready.
     * @throws LoaderException   if the file cannot be interpreted.
     */
    @Test
    void load_whenIllumOutOfRange_setsNullIllumination() throws IOException, LockedException, NotReadyException,
            LoaderException {
        final var file = writeMtl("newmtl outOfRange", "illum " + INVALID_ILLUMINATION);

        try (final var loader = new MaterialLoaderOBJ(file)) {
            loader.load();

            final var material = loader.getMaterialByName("outOfRange");
            assertNotNull(material);
            assertNull(material.getIllumination());
        }
    }

    /**
     * Checks that a missing file raises an IOException when setting it.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setFile_whenFileMissing_throwsIOException() throws IOException {
        final var missing = new File(tempDir.toFile(), "missing.mtl");

        try (final var loader = new MaterialLoaderOBJ()) {
            assertThrows(IOException.class, () -> loader.setFile(missing));
            assertFalse(loader.isReady());
        }
    }

    /**
     * Checks that a loader without file is not ready to load.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void load_whenNoFile_throwsNotReadyException() throws IOException {
        try (final var loader = new MaterialLoaderOBJ()) {
            assertThrows(NotReadyException.class, loader::load);
        }
    }

    /**
     * Provides files without material definitions.
     *
     * @return stream of file contents.
     */
    private static Stream<Arguments> filesWithoutMaterials() {
        return Stream.of(
                Arguments.of((Object) new String[]{}),
                Arguments.of((Object) new String[]{"# comment only"}),
                Arguments.of((Object) new String[]{"", "   ", "\t"}),
                Arguments.of((Object) new String[]{"unknown directive 1 2 3"}));
    }

    /**
     * Creates a mock listener that checks that the loader is locked while it notifies and that sets the validity
     * of textures. Assertions run inside the callbacks propagate as errors, so a failure fails the test being run.
     *
     * @param validTextures true if textures must be considered valid, false otherwise.
     * @return mock listener.
     */
    private static MaterialLoaderListener createListener(final boolean validTextures) {
        final var listener = mock(MaterialLoaderListener.class);

        doAnswer(invocation -> {
            final var loader = invocation.<MaterialLoader>getArgument(0);
            // loader is locked because it is loading
            assertThrows(LockedException.class, loader::load);
            return null;
        }).when(listener).onLoadStart(any());

        doAnswer(invocation -> {
            final var loader = invocation.<MaterialLoader>getArgument(0);
            // loader is locked because it is loading
            assertThrows(LockedException.class, loader::load);
            return null;
        }).when(listener).onLoadEnd(any());

        doAnswer(invocation -> {
            final var loader = invocation.<MaterialLoader>getArgument(0);
            final var texture = invocation.<Texture>getArgument(1);
            // loader is locked because it is loading
            assertThrows(LockedException.class, loader::load);

            if (texture != null) {
                texture.setValid(validTextures);
            }
            return validTextures;
        }).when(listener).onValidateTexture(any(), any());

        return listener;
    }

    /**
     * Writes an MTL file with provided lines into the temporary directory.
     *
     * @param lines lines of the file.
     * @return created file.
     * @throws IOException if the file cannot be written.
     */
    private File writeMtl(final String... lines) throws IOException {
        final var path = tempDir.resolve("fixture" + (counter++) + ".mtl");
        Files.writeString(path, String.join("\n", lines) + "\n");
        return path.toFile();
    }
}
