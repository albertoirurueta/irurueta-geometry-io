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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Illumination;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import com.irurueta.geometry.io.internal.json.JsonParser;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link GLTFMaterialDecoder}.
 */
class GLTFMaterialDecoderTest {

    /**
     * Name of the first image.
     */
    private static final String IMAGE_A = "a.png";

    /**
     * Name of the second image.
     */
    private static final String IMAGE_B = "b.jpg";

    /**
     * Media type of PNG images.
     */
    private static final String PNG = "image/png";

    /**
     * Media type of JPEG images.
     */
    private static final String JPEG = "image/jpeg";

    /**
     * Buffer view that holds an image.
     */
    private static final int BUFFER_VIEW = 7;

    /**
     * Value used for a factor.
     */
    private static final float HALF = 0.5f;

    /**
     * Value used for a factor.
     */
    private static final float QUARTER = 0.25f;

    /**
     * Value used for a scale.
     */
    private static final float TWO = 2.0f;

    /**
     * Value used for a scale.
     */
    private static final float THREE = 3.0f;

    /**
     * Index that does not exist.
     */
    private static final int MISSING = 99;

    /**
     * Index of the first element.
     */
    private static final int FIRST = 0;

    /**
     * Index of the second element.
     */
    private static final int SECOND = 1;

    /**
     * Index of the third element.
     */
    private static final int THIRD = 2;

    /**
     * Value that means that an index is not present.
     */
    private static final int NONE = -1;

    /**
     * Set of coordinates that cannot be held.
     */
    private static final int UNSUPPORTED_SET = 2;

    /**
     * Largest value of a Phong color component.
     */
    private static final short MAX_COLOR = 255;

    /**
     * Glossiness used in the specular-glossiness tests.
     */
    private static final float GLOSSINESS = 0.75f;

    /**
     * Value used for a factor.
     */
    private static final float DARK = 0.04f;

    /**
     * Strength of the emissive color.
     */
    private static final float EMISSIVE_STRENGTH = 4.0f;

    /**
     * Exponent of the roughness in the specular coefficient.
     */
    private static final int POWER = 4;

    /**
     * Tolerance of the specular coefficient.
     */
    private static final float TOLERANCE = 1e-3f;

    /**
     * Largest specular coefficient.
     */
    private static final float MAX_COEFFICIENT = 1000.0f;

    /**
     * Folder for temporary files.
     */
    @TempDir
    private Path tempDir;

    /**
     * File accesses to be closed after each test.
     */
    private final List<AbstractFileAccess> fileAccesses = new ArrayList<>();

    /**
     * Closes the file accesses opened by the test.
     *
     * @throws IOException if a file access cannot be closed.
     */
    @AfterEach
    void closeFileAccesses() throws IOException {
        for (final var fileAccess : fileAccesses) {
            fileAccess.close();
        }
    }

    /**
     * Checks that null lists are rejected.
     */
    @Test
    void constructor_whenAnyListIsNull_throwsIllegalArgumentException() {
        final var empty = List.<GLTFMaterialDecoder.Image>of();
        assertThrows(IllegalArgumentException.class, () -> new GLTFMaterialDecoder(null, List.of(), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new GLTFMaterialDecoder(empty, null, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new GLTFMaterialDecoder(empty, List.of(), null));
    }

    /**
     * Checks that a material without properties gets the defaults of glTF, set explicitly.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenMaterialIsEmpty_setsDefaultsOfGltf() throws GeometryDataException {
        final var material = emptyDecoder().read(data());

        assertTrue(material.isBaseColorAvailable());
        assertEquals(1.0f, material.getBaseColorRed());
        assertEquals(1.0f, material.getBaseColorGreen());
        assertEquals(1.0f, material.getBaseColorBlue());
        assertEquals(1.0f, material.getBaseColorAlpha());
        assertEquals(1.0f, material.getMetallicFactor());
        assertEquals(1.0f, material.getRoughnessFactor());
        assertTrue(material.isEmissiveColorAvailable());
        assertEquals(0.0f, material.getEmissiveColorRed());
        assertEquals(0.0f, material.getEmissiveColorGreen());
        assertEquals(0.0f, material.getEmissiveColorBlue());
        assertEquals(AlphaMode.OPAQUE, material.getAlphaMode());
        assertEquals(HALF, material.getAlphaCutoff());
        assertFalse(material.isDoubleSided());
        assertFalse(material.isIlluminationAvailable());
        assertNull(material.getBaseColorTextureMap());
        assertNull(material.getMetallicTextureMap());
        assertNull(material.getNormalTextureMap());
    }

    /**
     * Checks that every scalar field is read.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenEveryFieldIsPresent_readsEveryField() throws GeometryDataException {
        final var source = new GLTFMaterialDecoder.MaterialData(List.of(1.0f, HALF, QUARTER, HALF), null, HALF,
                QUARTER, null, null, null, null, List.of(HALF, 0.0f, 1.0f), "MASK", QUARTER, true, null, false, null);

        final var material = emptyDecoder().read(source);

        assertEquals(1.0f, material.getBaseColorRed());
        assertEquals(HALF, material.getBaseColorGreen());
        assertEquals(QUARTER, material.getBaseColorBlue());
        assertEquals(HALF, material.getBaseColorAlpha());
        assertEquals(HALF, material.getMetallicFactor());
        assertEquals(QUARTER, material.getRoughnessFactor());
        assertEquals(HALF, material.getEmissiveColorRed());
        assertEquals(0.0f, material.getEmissiveColorGreen());
        assertEquals(1.0f, material.getEmissiveColorBlue());
        assertEquals(AlphaMode.MASK, material.getAlphaMode());
        assertEquals(QUARTER, material.getAlphaCutoff());
        assertTrue(material.isDoubleSided());
    }

    /**
     * Checks the blend mode and that an unknown mode is opaque.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenAlphaModeIsBlendOrUnknown_readsBlendAndOpaque() throws GeometryDataException {
        final var decoder = emptyDecoder();

        assertEquals(AlphaMode.BLEND, decoder.read(withAlphaMode("BLEND")).getAlphaMode());
        assertEquals(AlphaMode.OPAQUE, decoder.read(withAlphaMode("OTHER")).getAlphaMode());
    }

    /**
     * Checks that every map becomes its own texture, whose id is the index of the image, and that the file name is
     * the decoded URI of an external image.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenMapsUseImages_createsOneTexturePerMapWithImageIds() throws GeometryDataException {
        final var decoder = new GLTFMaterialDecoder(
                List.of(new GLTFMaterialDecoder.Image("dir/my%20image%C3%A9+1.png"),
                        new GLTFMaterialDecoder.Image(null),
                        new GLTFMaterialDecoder.Image("data:image/png;base64,AAAA")),
                List.of(),
                List.of(new GLTFMaterialDecoder.TextureData(FIRST, NONE),
                        new GLTFMaterialDecoder.TextureData(SECOND, NONE),
                        new GLTFMaterialDecoder.TextureData(THIRD, NONE)));
        final var source = new GLTFMaterialDecoder.MaterialData(null, info(FIRST), null, null, null, info(SECOND),
                info(THIRD), info(FIRST), null, null, null, false, null, false, null);

        final var material = decoder.read(source);

        final var base = material.getBaseColorTextureMap();
        assertEquals("dir/my image\u00e9+1.png", base.getFileName());
        assertEquals(FIRST, base.getId());
        assertTrue(base.isSamplingDefault());
        assertFalse(material.getNormalTextureMap().isFileNameAvailable());
        assertEquals(SECOND, material.getNormalTextureMap().getId());
        assertFalse(material.getOcclusionTextureMap().isFileNameAvailable());
        assertEquals(THIRD, material.getOcclusionTextureMap().getId());
        assertEquals(FIRST, material.getEmissiveTextureMap().getId());
        assertNotNull(material.getEmissiveTextureMap());
        assertTrue(base != material.getEmissiveTextureMap());
    }

    /**
     * Checks that the metallic and roughness maps are different textures that share the image.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenMetallicRoughnessMapIsPresent_createsTwoTexturesWithTheSameId() throws GeometryDataException {
        final var source = new GLTFMaterialDecoder.MaterialData(null, null, null, null, info(THIRD), null, null,
                null, null, null, null, false, null, false, null);

        final var material = twoImageDecoder().read(source);

        final var metallic = material.getMetallicTextureMap();
        final var roughness = material.getRoughnessTextureMap();
        assertTrue(metallic != roughness);
        assertEquals(SECOND, metallic.getId());
        assertEquals(SECOND, roughness.getId());
        assertEquals(IMAGE_B, metallic.getFileName());
        assertEquals(IMAGE_B, roughness.getFileName());
    }

    /**
     * Checks the sampler and the texture transform, including the conversion of V.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenTextureHasSamplerAndTransform_convertsWrapModesAndV() throws GeometryDataException {
        final var transform = new GLTFMaterialDecoder.TextureTransform(QUARTER, HALF, TWO, THREE, NONE);
        final var info = new GLTFMaterialDecoder.TextureInfo(SECOND, 1, transform);
        final var source = new GLTFMaterialDecoder.MaterialData(null, info, null, null, null, null, null, null, null,
                null, null, false, null, false, null);

        final var texture = twoImageDecoder().read(source).getBaseColorTextureMap();

        assertEquals(IMAGE_A, texture.getFileName());
        assertEquals(TWO, texture.getScaleU());
        assertEquals(THREE, texture.getScaleV());
        assertEquals(QUARTER, texture.getOffsetU());
        assertEquals(1.0f - THREE - HALF, texture.getOffsetV());
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, texture.getWrapModeU());
        assertEquals(TextureWrapMode.MIRRORED_REPEAT, texture.getWrapModeV());
        assertEquals(1, texture.getTextureCoordinatesSet());
    }

    /**
     * Checks that a sampler with the default wrap modes, or an unknown one, is repeat.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenSamplerWrapIsRepeatOrUnknown_readsRepeat() throws GeometryDataException {
        final var source = new GLTFMaterialDecoder.MaterialData(null, info(THIRD), null, null, null, null, null,
                null, null, null, null, false, null, false, null);

        final var texture = twoImageDecoder().read(source).getBaseColorTextureMap();

        assertEquals(TextureWrapMode.REPEAT, texture.getWrapModeU());
        assertEquals(TextureWrapMode.REPEAT, texture.getWrapModeV());
    }

    /**
     * Checks that the texture coordinates set of the transform overrides that of the reference.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenTransformHasTexCoord_overridesTheSet() throws GeometryDataException {
        final var transform = new GLTFMaterialDecoder.TextureTransform(0.0f, 0.0f, 1.0f, 1.0f, 1);
        final var info = new GLTFMaterialDecoder.TextureInfo(FIRST, 0, transform);
        final var source = new GLTFMaterialDecoder.MaterialData(null, info, null, null, null, null, null, null, null,
                null, null, false, null, false, null);

        final var texture = twoImageDecoder().read(source).getBaseColorTextureMap();

        assertEquals(1, texture.getTextureCoordinatesSet());
        assertEquals(1.0f, texture.getScaleV());
        assertEquals(0.0f, texture.getOffsetV());
    }

    /**
     * Checks that maps that cannot be held are ignored: a set of coordinates other than 0 and 1, and a texture
     * without image.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenMapCannotBeHeld_ignoresTheMap() throws GeometryDataException {
        final var decoder = new GLTFMaterialDecoder(List.of(new GLTFMaterialDecoder.Image(IMAGE_A)), List.of(),
                List.of(new GLTFMaterialDecoder.TextureData(FIRST, NONE),
                        new GLTFMaterialDecoder.TextureData(NONE, NONE)));
        final var source = new GLTFMaterialDecoder.MaterialData(null,
                new GLTFMaterialDecoder.TextureInfo(FIRST, UNSUPPORTED_SET, null), null, null, null, info(SECOND),
                null, null, null, null, null, false, null, false, null);

        final var material = decoder.read(source);

        assertNull(material.getBaseColorTextureMap());
        assertNull(material.getNormalTextureMap());
    }

    /**
     * Checks that the emissive factor is multiplied by the strength.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenEmissiveStrengthIsPresent_multipliesEmissiveFactor() throws GeometryDataException {
        final var source = new GLTFMaterialDecoder.MaterialData(null, null, null, null, null, null, null, null,
                List.of(HALF, QUARTER, 0.0f), null, null, false, EMISSIVE_STRENGTH, false, null);

        final var material = emptyDecoder().read(source);

        assertEquals(TWO, material.getEmissiveColorRed());
        assertEquals(1.0f, material.getEmissiveColorGreen());
        assertEquals(0.0f, material.getEmissiveColorBlue());
    }

    /**
     * Checks that the unlit extension gives a constant color illumination.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenMaterialIsUnlit_setsConstantColorIllumination() throws GeometryDataException {
        final var source = new GLTFMaterialDecoder.MaterialData(null, null, null, null, null, null, null, null, null,
                null, null, false, null, true, null);

        final var material = emptyDecoder().read(source);

        assertEquals(Illumination.COLOR_AND_AMBIENT_OFF, material.getIllumination());
    }

    /**
     * Checks the specular-glossiness extension.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenSpecularGlossinessIsPresent_fillsPbrAndPhongFields() throws GeometryDataException {
        final var extension = new GLTFMaterialDecoder.SpecularGlossiness(List.of(1.0f, 0.0f, HALF, HALF), info(FIRST),
                List.of(1.0f, 0.0f, DARK), GLOSSINESS, info(THIRD));
        final var source = new GLTFMaterialDecoder.MaterialData(List.of(DARK, DARK, DARK, 1.0f), null, HALF, HALF,
                info(FIRST), null, null, null, null, null, null, false, null, false, extension);

        final var material = twoImageDecoder().read(source);

        assertEquals(1.0f, material.getBaseColorRed());
        assertEquals(0.0f, material.getBaseColorGreen());
        assertEquals(HALF, material.getBaseColorBlue());
        assertEquals(HALF, material.getBaseColorAlpha());
        assertEquals(0.0f, material.getMetallicFactor());
        assertEquals(1.0f - GLOSSINESS, material.getRoughnessFactor());
        assertNull(material.getMetallicTextureMap());
        assertNull(material.getRoughnessTextureMap());
        assertEquals(IMAGE_A, material.getBaseColorTextureMap().getFileName());
        assertEquals(IMAGE_A, material.getDiffuseTextureMap().getFileName());
        assertEquals(IMAGE_B, material.getSpecularTextureMap().getFileName());
        assertEquals(MAX_COLOR, material.getDiffuseRedColor());
        assertEquals(0, material.getDiffuseGreenColor());
        assertEquals(SRGBColors.toSrgb(HALF), material.getDiffuseBlueColor());
        assertEquals(MAX_COLOR, material.getSpecularRedColor());
        assertEquals(0, material.getSpecularGreenColor());
        assertEquals(SRGBColors.toSrgb(DARK), material.getSpecularBlueColor());
        final var roughness = 1.0f - GLOSSINESS;
        assertEquals(2.0f / (float) Math.pow(roughness, POWER) - 2.0f, material.getSpecularCoefficient(), TOLERANCE);
    }

    /**
     * Checks the defaults of the specular-glossiness extension and that a glossiness of 1 gives the largest
     * coefficient.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenSpecularGlossinessIsEmpty_usesDefaultsAndLargestCoefficient() throws GeometryDataException {
        final var extension = new GLTFMaterialDecoder.SpecularGlossiness(null, null, null, null, null);
        final var source = new GLTFMaterialDecoder.MaterialData(null, null, null, null, null, null, null, null, null,
                null, null, false, null, false, extension);

        final var material = emptyDecoder().read(source);

        assertEquals(1.0f, material.getBaseColorAlpha());
        assertEquals(0.0f, material.getRoughnessFactor());
        assertEquals(MAX_COLOR, material.getDiffuseGreenColor());
        assertEquals(MAX_COLOR, material.getSpecularBlueColor());
        assertEquals(MAX_COEFFICIENT, material.getSpecularCoefficient());
        assertNull(material.getDiffuseTextureMap());
    }

    /**
     * Checks that a rough specular-glossiness material has a coefficient of 0, not a negative one.
     *
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenGlossinessIsZero_coefficientIsZero() throws GeometryDataException {
        final var extension = new GLTFMaterialDecoder.SpecularGlossiness(null, null, null, 0.0f, null);
        final var source = new GLTFMaterialDecoder.MaterialData(null, null, null, null, null, null, null, null, null,
                null, null, false, null, false, extension);

        final var material = emptyDecoder().read(source);

        assertEquals(1.0f, material.getRoughnessFactor());
        assertEquals(0.0f, material.getSpecularCoefficient());
    }

    /**
     * Checks that indices out of range are rejected.
     */
    @Test
    void read_whenIndexIsOutOfRange_throwsGeometryDataException() {
        final var decoder = new GLTFMaterialDecoder(List.of(new GLTFMaterialDecoder.Image(IMAGE_A)),
                List.of(new GLTFMaterialDecoder.Sampler(GLTFFormat.WRAP_REPEAT, GLTFFormat.WRAP_REPEAT)),
                List.of(new GLTFMaterialDecoder.TextureData(MISSING, NONE),
                        new GLTFMaterialDecoder.TextureData(FIRST, MISSING)));

        assertThrows(GeometryDataException.class, () -> decoder.read(withBaseColorMap(info(MISSING))));
        assertThrows(GeometryDataException.class, () -> decoder.read(withBaseColorMap(info(NONE))));
        assertThrows(GeometryDataException.class, () -> decoder.read(withBaseColorMap(info(FIRST))));
        assertThrows(GeometryDataException.class, () -> decoder.read(withBaseColorMap(info(SECOND))));
    }

    /**
     * Checks that badly encoded URIs are rejected.
     */
    @Test
    void read_whenUriHasInvalidEscape_throwsGeometryDataException() {
        final var incomplete = imageDecoder("a%2");
        final var invalid = imageDecoder("a%zz.png");

        assertThrows(GeometryDataException.class, () -> incomplete.read(withBaseColorMap(info(FIRST))));
        assertThrows(GeometryDataException.class, () -> invalid.read(withBaseColorMap(info(FIRST))));
    }

    /**
     * Checks that what {@link GLTFMaterialWriter} writes is read back equal, for a material with every PBR field,
     * maps with sampling, a texture transform and an emissive strength.
     *
     * @throws IOException           if the written JSON cannot be parsed.
     * @throws GeometryDataException if the written JSON is not valid or the material cannot be read.
     */
    @Test
    void read_whenMaterialWasWrittenByWriter_readsItBackEqual() throws IOException, GeometryDataException {
        final var writer = new GLTFMaterialWriter();
        writer.registerImage(IMAGE_A, IMAGE_A, NONE, PNG);
        writer.registerImage("#" + SECOND, null, BUFFER_VIEW, JPEG);
        final var material = new Material();
        material.setBaseColor(1.0f, HALF, QUARTER, HALF);
        material.setMetallicFactor(HALF);
        material.setRoughnessFactor(QUARTER);
        material.setAlphaMode(AlphaMode.BLEND);
        material.setAlphaCutoff(HALF);
        material.setDoubleSided(true);
        final var base = new Texture(IMAGE_A, FIRST);
        base.setScaleU(TWO);
        base.setScaleV(THREE);
        base.setOffsetU(QUARTER);
        base.setOffsetV(HALF);
        base.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        base.setWrapModeV(TextureWrapMode.MIRRORED_REPEAT);
        base.setTextureCoordinatesSet(1);
        material.setBaseColorTextureMap(base);
        material.setMetallicTextureMap(new Texture(IMAGE_A, FIRST));
        material.setRoughnessTextureMap(new Texture(IMAGE_A, FIRST));
        material.setNormalTextureMap(new Texture(SECOND));
        material.setOcclusionTextureMap(new Texture(IMAGE_A, FIRST));
        material.setEmissiveColor(TWO, 1.0f, HALF);
        material.setEmissiveTextureMap(new Texture(SECOND));

        final var result = writer.register(material, true, true);
        assertTrue(result.lostFeatures().isEmpty());
        final var decoder = decoderOf(writer);
        final var parsed = (Map<?, ?>) parse(writer.getMaterials().get(result.index()));

        final var read = decoder.read(materialData(parsed));

        assertMaterialEquals(material, read);
    }

    /**
     * Checks that an empty material written by the writer is read with the defaults of glTF.
     *
     * @throws IOException           if the written JSON cannot be parsed.
     * @throws GeometryDataException if the material cannot be read.
     */
    @Test
    void read_whenEmptyMaterialWasWrittenByWriter_readsDefaults() throws IOException, GeometryDataException {
        final var writer = new GLTFMaterialWriter();
        final var result = writer.register(new Material(), true, true);
        final var parsed = (Map<?, ?>) parse(writer.getMaterials().get(result.index()));

        final var read = decoderOf(writer).read(materialData(parsed));

        assertEquals(1.0f, read.getBaseColorAlpha());
        assertEquals(1.0f, read.getMetallicFactor());
        assertEquals(AlphaMode.OPAQUE, read.getAlphaMode());
        assertEquals(HALF, read.getAlphaCutoff());
    }

    /**
     * Compares two materials field by field, including their textures.
     *
     * @param expected expected material.
     * @param actual   actual material.
     */
    private static void assertMaterialEquals(final Material expected, final Material actual) {
        assertEquals(expected.getBaseColorRed(), actual.getBaseColorRed());
        assertEquals(expected.getBaseColorGreen(), actual.getBaseColorGreen());
        assertEquals(expected.getBaseColorBlue(), actual.getBaseColorBlue());
        assertEquals(expected.getBaseColorAlpha(), actual.getBaseColorAlpha());
        assertEquals(expected.getMetallicFactor(), actual.getMetallicFactor());
        assertEquals(expected.getRoughnessFactor(), actual.getRoughnessFactor());
        assertEquals(expected.getAlphaMode(), actual.getAlphaMode());
        assertEquals(expected.getAlphaCutoff(), actual.getAlphaCutoff());
        assertEquals(expected.isDoubleSided(), actual.isDoubleSided());
        assertEquals(expected.getEmissiveColorRed(), actual.getEmissiveColorRed());
        assertEquals(expected.getEmissiveColorGreen(), actual.getEmissiveColorGreen());
        assertEquals(expected.getEmissiveColorBlue(), actual.getEmissiveColorBlue());
        assertTextureEquals(expected.getBaseColorTextureMap(), actual.getBaseColorTextureMap());
        assertTextureEquals(expected.getMetallicTextureMap(), actual.getMetallicTextureMap());
        assertTextureEquals(expected.getRoughnessTextureMap(), actual.getRoughnessTextureMap());
        assertTextureEquals(expected.getNormalTextureMap(), actual.getNormalTextureMap());
        assertTextureEquals(expected.getOcclusionTextureMap(), actual.getOcclusionTextureMap());
        assertTextureEquals(expected.getEmissiveTextureMap(), actual.getEmissiveTextureMap());
    }

    /**
     * Compares two textures field by field.
     *
     * @param expected expected texture, which can be null.
     * @param actual   actual texture, which can be null.
     */
    private static void assertTextureEquals(final Texture expected, final Texture actual) {
        if (expected == null) {
            assertNull(actual);
            return;
        }
        assertNotNull(actual);
        assertEquals(expected.getId(), actual.getId());
        assertEquals(expected.getFileName(), actual.getFileName());
        assertEquals(expected.getScaleU(), actual.getScaleU());
        assertEquals(expected.getScaleV(), actual.getScaleV());
        assertEquals(expected.getOffsetU(), actual.getOffsetU());
        assertEquals(expected.getOffsetV(), actual.getOffsetV());
        assertEquals(expected.getWrapModeU(), actual.getWrapModeU());
        assertEquals(expected.getWrapModeV(), actual.getWrapModeV());
        assertEquals(expected.getTextureCoordinatesSet(), actual.getTextureCoordinatesSet());
    }

    /**
     * Creates a material without properties.
     *
     * @return empty parsed material.
     */
    private static GLTFMaterialDecoder.MaterialData data() {
        return new GLTFMaterialDecoder.MaterialData(null, null, null, null, null, null, null, null, null, null, null,
                false, null, false, null);
    }

    /**
     * Creates a material with an alpha mode.
     *
     * @param mode name of the mode.
     * @return parsed material.
     */
    private static GLTFMaterialDecoder.MaterialData withAlphaMode(final String mode) {
        return new GLTFMaterialDecoder.MaterialData(null, null, null, null, null, null, null, null, null, mode, null,
                false, null, false, null);
    }

    /**
     * Creates a material with a base color map.
     *
     * @param info reference to the map.
     * @return parsed material.
     */
    private static GLTFMaterialDecoder.MaterialData withBaseColorMap(final GLTFMaterialDecoder.TextureInfo info) {
        return new GLTFMaterialDecoder.MaterialData(null, info, null, null, null, null, null, null, null, null, null,
                false, null, false, null);
    }

    /**
     * Creates a reference to a texture with the first set of coordinates and no transform.
     *
     * @param index index of the texture.
     * @return reference.
     */
    private static GLTFMaterialDecoder.TextureInfo info(final int index) {
        return new GLTFMaterialDecoder.TextureInfo(index, 0, null);
    }

    /**
     * Creates a decoder without images, samplers or textures.
     *
     * @return decoder.
     */
    private static GLTFMaterialDecoder emptyDecoder() {
        return new GLTFMaterialDecoder(List.of(), List.of(), List.of());
    }

    /**
     * Creates a decoder with one image and one texture that uses it.
     *
     * @param uri URI of the image.
     * @return decoder.
     */
    private static GLTFMaterialDecoder imageDecoder(final String uri) {
        return new GLTFMaterialDecoder(List.of(new GLTFMaterialDecoder.Image(uri)), List.of(),
                List.of(new GLTFMaterialDecoder.TextureData(FIRST, NONE)));
    }

    /**
     * Creates a decoder with two images, two samplers and three textures. The first texture uses the first image
     * without sampler, the second one the first image with a sampler that clamps U and mirrors V, and the third one
     * the second image with a sampler whose wrap modes are repeat and unknown.
     *
     * @return decoder.
     */
    private static GLTFMaterialDecoder twoImageDecoder() {
        return new GLTFMaterialDecoder(
                List.of(new GLTFMaterialDecoder.Image(IMAGE_A), new GLTFMaterialDecoder.Image(IMAGE_B)),
                List.of(new GLTFMaterialDecoder.Sampler(GLTFFormat.WRAP_CLAMP_TO_EDGE, GLTFFormat.WRAP_MIRRORED_REPEAT),
                        new GLTFMaterialDecoder.Sampler(0, GLTFFormat.WRAP_REPEAT)),
                List.of(new GLTFMaterialDecoder.TextureData(FIRST, NONE),
                        new GLTFMaterialDecoder.TextureData(FIRST, FIRST),
                        new GLTFMaterialDecoder.TextureData(SECOND, SECOND)));
    }

    /**
     * Creates a decoder from the images, samplers and textures written by a writer.
     *
     * @param writer writer that holds the JSON.
     * @return decoder.
     * @throws IOException           if the JSON cannot be parsed.
     * @throws GeometryDataException if the JSON is not valid.
     */
    private GLTFMaterialDecoder decoderOf(final GLTFMaterialWriter writer) throws IOException, GeometryDataException {
        final var images = new ArrayList<GLTFMaterialDecoder.Image>();
        for (final var json : writer.getImages()) {
            final var map = (Map<?, ?>) parse(json);
            images.add(new GLTFMaterialDecoder.Image((String) map.get("uri")));
        }
        final var samplers = new ArrayList<GLTFMaterialDecoder.Sampler>();
        for (final var json : writer.getSamplers()) {
            final var map = (Map<?, ?>) parse(json);
            samplers.add(new GLTFMaterialDecoder.Sampler(((Number) map.get("wrapS")).intValue(),
                    ((Number) map.get("wrapT")).intValue()));
        }
        final var textures = new ArrayList<GLTFMaterialDecoder.TextureData>();
        for (final var json : writer.getTextures()) {
            final var map = (Map<?, ?>) parse(json);
            textures.add(new GLTFMaterialDecoder.TextureData(integer(map, "source"), integer(map, "sampler")));
        }
        return new GLTFMaterialDecoder(images, samplers, textures);
    }

    /**
     * Converts the parsed JSON of a material into the input of the decoder.
     *
     * @param material parsed JSON object.
     * @return input of the decoder.
     */
    private static GLTFMaterialDecoder.MaterialData materialData(final Map<?, ?> material) {
        final var pbr = object(material, "pbrMetallicRoughness");
        final var extensions = object(material, "extensions");
        final var strength = object(extensions, GLTFFormat.EXT_EMISSIVE_STRENGTH);
        final var alphaCutoff = number(material, "alphaCutoff");
        return new GLTFMaterialDecoder.MaterialData(floats(pbr, "baseColorFactor"),
                textureInfo(object(pbr, "baseColorTexture")), number(pbr, "metallicFactor"),
                number(pbr, "roughnessFactor"), textureInfo(object(pbr, "metallicRoughnessTexture")),
                textureInfo(object(material, "normalTexture")), textureInfo(object(material, "occlusionTexture")),
                textureInfo(object(material, "emissiveTexture")), floats(material, "emissiveFactor"),
                (String) (material.get("alphaMode")), alphaCutoff, Boolean.TRUE.equals(material.get("doubleSided")),
                number(strength, "emissiveStrength"), extensions != null
                && extensions.containsKey(GLTFFormat.EXT_MATERIALS_UNLIT), null);
    }

    /**
     * Converts the parsed JSON of a texture reference.
     *
     * @param info parsed JSON object, which can be null.
     * @return reference, or null if there is no object.
     */
    private static GLTFMaterialDecoder.TextureInfo textureInfo(final Map<?, ?> info) {
        if (info == null) {
            return null;
        }
        final var transform = object(object(info, "extensions"), GLTFFormat.EXT_TEXTURE_TRANSFORM);
        GLTFMaterialDecoder.TextureTransform result = null;
        if (transform != null) {
            final var offset = floats(transform, "offset");
            final var scale = floats(transform, "scale");
            result = new GLTFMaterialDecoder.TextureTransform(offset.get(0), offset.get(1), scale.get(0),
                    scale.get(1), NONE);
        }
        final var set = info.containsKey("texCoord") ? integer(info, "texCoord") : 0;
        return new GLTFMaterialDecoder.TextureInfo(integer(info, "index"), set, result);
    }

    /**
     * Gets an object member.
     *
     * @param parent parsed object, which can be null.
     * @param key    name of the member.
     * @return member, or null if the parent or the member is missing.
     */
    private static Map<?, ?> object(final Map<?, ?> parent, final String key) {
        return parent != null ? (Map<?, ?>) parent.get(key) : null;
    }

    /**
     * Gets a numeric member.
     *
     * @param parent parsed object, which can be null.
     * @param key    name of the member.
     * @return member, or null if the parent or the member is missing.
     */
    private static Float number(final Map<?, ?> parent, final String key) {
        final var value = parent != null ? (Number) parent.get(key) : null;
        return value != null ? value.floatValue() : null;
    }

    /**
     * Gets an integer member.
     *
     * @param parent parsed object.
     * @param key    name of the member.
     * @return member, or -1 if it is missing.
     */
    private static int integer(final Map<?, ?> parent, final String key) {
        final var value = (Number) parent.get(key);
        return value != null ? value.intValue() : NONE;
    }

    /**
     * Gets an array of numbers.
     *
     * @param parent parsed object, which can be null.
     * @param key    name of the member.
     * @return values, or null if the parent or the member is missing.
     */
    private static List<Float> floats(final Map<?, ?> parent, final String key) {
        final var array = parent != null ? (List<?>) parent.get(key) : null;
        if (array == null) {
            return null;
        }
        final var result = new ArrayList<Float>();
        for (final var value : array) {
            result.add(((Number) value).floatValue());
        }
        return result;
    }

    /**
     * Parses a JSON text with {@link JsonParser}.
     *
     * @param json JSON text.
     * @return maps for objects, lists for arrays, and strings, numbers and booleans.
     * @throws IOException           if the temporary file cannot be created.
     * @throws GeometryDataException if the text is not valid JSON.
     */
    private Object parse(final String json) throws IOException, GeometryDataException {
        final var data = json.getBytes(StandardCharsets.UTF_8);
        final var file = Files.createTempFile(tempDir, "material", ".json").toFile();
        Files.write(file.toPath(), data);
        final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        return value(new JsonParser(fileAccess, 0, data.length));
    }

    /**
     * Reads the next JSON value.
     *
     * @param parser parser.
     * @return maps for objects, lists for arrays, and strings, numbers, booleans and null.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is not valid JSON.
     */
    private static Object value(final JsonParser parser) throws IOException, GeometryDataException {
        switch (parser.peek()) {
            case BEGIN_OBJECT -> {
                final var map = new LinkedHashMap<String, Object>();
                parser.beginObject();
                while (parser.hasNext()) {
                    final var name = parser.nextName();
                    map.put(name, value(parser));
                }
                parser.endObject();
                return map;
            }
            case BEGIN_ARRAY -> {
                final var list = new ArrayList<Object>();
                parser.beginArray();
                while (parser.hasNext()) {
                    list.add(value(parser));
                }
                parser.endArray();
                return list;
            }
            case STRING -> {
                return parser.nextString();
            }
            case NUMBER -> {
                return parser.nextDouble();
            }
            case BOOLEAN -> {
                return parser.nextBoolean();
            }
            default -> {
                parser.nextNull();
                return null;
            }
        }
    }
}
