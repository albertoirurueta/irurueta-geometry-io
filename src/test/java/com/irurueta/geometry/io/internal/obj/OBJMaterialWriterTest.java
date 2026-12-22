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
package com.irurueta.geometry.io.internal.obj;

import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Illumination;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.OBJMaterial;
import com.irurueta.geometry.io.OBJMaterialLoader;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.ThreeDSMaterial;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link OBJMaterialWriter}.
 */
class OBJMaterialWriterTest {

    /**
     * Number of distinct values of a color component.
     */
    private static final int COLOR_VALUES = 256;

    /**
     * Name of the generated MTL file.
     */
    private static final String MTL_FILE = "out.mtl";

    /**
     * Name of a material.
     */
    private static final String NAME = "wood";

    /**
     * Name of a texture image.
     */
    private static final String IMAGE = "wood.png";

    /**
     * Specular coefficient.
     */
    private static final float SHININESS = 32.5f;

    /**
     * Transparency, in percent.
     */
    private static final short TRANSPARENCY = 37;

    /**
     * Metallic factor.
     */
    private static final float METALLIC = 0.25f;

    /**
     * Roughness factor.
     */
    private static final float ROUGHNESS = 0.75f;

    /**
     * Scale of textures.
     */
    private static final float SCALE = 2.5f;

    /**
     * Offset of textures.
     */
    private static final float OFFSET = 0.125f;

    /**
     * Color component used in simple materials.
     */
    private static final short COLOR = 100;

    /**
     * Another color component used in simple materials.
     */
    private static final short OTHER_COLOR = 200;

    /**
     * Value of one half.
     */
    private static final float HALF = 0.5f;

    /**
     * Identifier of a material.
     */
    private static final int ID = 7;

    /**
     * Temporary folder where files are written.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that all the 256 values of each color component are read back exactly.
     *
     * @throws Exception if writing or loading fails.
     */
    @Test
    void write_whenAllColorValues_areReadBackExactly() throws Exception {
        final var writer = new OBJMaterialWriter();
        for (var i = 0; i < COLOR_VALUES; i++) {
            final var material = new OBJMaterial("m" + i);
            material.setAmbientColor((short) i, (short) (COLOR_VALUES - 1 - i), (short) i);
            material.setDiffuseColor((short) (COLOR_VALUES - 1 - i), (short) i, (short) i);
            material.setSpecularColor((short) i, (short) i, (short) (COLOR_VALUES - 1 - i));
            writer.register(material);
        }

        final var loader = reload(writer);

        for (var i = 0; i < COLOR_VALUES; i++) {
            final var loaded = loader.getMaterialByName("m" + i);
            assertEquals(i, loaded.getAmbientRedColor());
            assertEquals(COLOR_VALUES - 1 - i, loaded.getAmbientGreenColor());
            assertEquals(i, loaded.getAmbientBlueColor());
            assertEquals(COLOR_VALUES - 1 - i, loaded.getDiffuseRedColor());
            assertEquals(i, loaded.getDiffuseGreenColor());
            assertEquals(i, loaded.getSpecularRedColor());
            assertEquals(COLOR_VALUES - 1 - i, loaded.getSpecularBlueColor());
        }
    }

    /**
     * Checks that every statement is written and read back.
     *
     * @throws Exception if writing or loading fails.
     */
    @Test
    void write_whenAllStatements_areReadBack() throws Exception {
        final var material = new OBJMaterial(NAME);
        material.setAmbientColor(COLOR, COLOR, COLOR);
        material.setDiffuseColor(OTHER_COLOR, COLOR, COLOR);
        material.setSpecularColor(COLOR, OTHER_COLOR, COLOR);
        material.setSpecularCoefficient(SHININESS);
        material.setTransparency(TRANSPARENCY);
        material.setIllumination(Illumination.HIGHLIGHT_ON);
        material.setAmbientTextureMap(new Texture("a.png", 0));
        material.setDiffuseTextureMap(new Texture("d.png", 1));
        material.setSpecularTextureMap(new Texture("s.png", 2));
        material.setAlphaTextureMap(new Texture("al.png", 3));
        material.setBumpTextureMap(new Texture("b.png", 4));
        material.setMetallicFactor(METALLIC);
        material.setRoughnessFactor(ROUGHNESS);
        material.setEmissiveColor(METALLIC, ROUGHNESS, 1.0f);
        material.setMetallicTextureMap(new Texture("pm.png", 5));
        material.setRoughnessTextureMap(new Texture("pr.png", 6));
        material.setEmissiveTextureMap(new Texture("ke.png", 7));
        material.setNormalTextureMap(new Texture("n.png", 8));
        final var writer = new OBJMaterialWriter();
        writer.register(material);

        final var loaded = reload(writer).getMaterialByName(NAME);

        assertEquals(COLOR, loaded.getAmbientGreenColor());
        assertEquals(OTHER_COLOR, loaded.getDiffuseRedColor());
        assertEquals(OTHER_COLOR, loaded.getSpecularGreenColor());
        assertEquals(SHININESS, loaded.getSpecularCoefficient());
        assertEquals(TRANSPARENCY, loaded.getTransparency());
        assertEquals(Illumination.HIGHLIGHT_ON, loaded.getIllumination());
        assertEquals("a.png", loaded.getAmbientTextureMap().getFileName());
        assertEquals("d.png", loaded.getDiffuseTextureMap().getFileName());
        assertEquals("s.png", loaded.getSpecularTextureMap().getFileName());
        assertEquals("al.png", loaded.getAlphaTextureMap().getFileName());
        assertEquals("b.png", loaded.getBumpTextureMap().getFileName());
        assertEquals(METALLIC, loaded.getMetallicFactor());
        assertEquals(ROUGHNESS, loaded.getRoughnessFactor());
        assertEquals(METALLIC, loaded.getEmissiveColorRed());
        assertEquals(ROUGHNESS, loaded.getEmissiveColorGreen());
        assertEquals(1.0f, loaded.getEmissiveColorBlue());
        assertEquals("pm.png", loaded.getMetallicTextureMap().getFileName());
        assertEquals("pr.png", loaded.getRoughnessTextureMap().getFileName());
        assertEquals("ke.png", loaded.getEmissiveTextureMap().getFileName());
        assertEquals("n.png", loaded.getNormalTextureMap().getFileName());
    }

    /**
     * Checks that scale, offset and clamp options are written when they are not the default ones.
     *
     * @throws Exception if writing or loading fails.
     */
    @Test
    void write_whenTextureOptions_areReadBack() throws Exception {
        final var texture = new Texture(IMAGE, 0);
        texture.setScaleU(SCALE);
        texture.setScaleV(2.0f);
        texture.setOffsetU(OFFSET);
        texture.setOffsetV(-OFFSET);
        texture.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        texture.setWrapModeV(TextureWrapMode.CLAMP_TO_EDGE);
        final var material = new OBJMaterial(NAME);
        material.setDiffuseTextureMap(texture);
        final var writer = new OBJMaterialWriter();
        writer.register(material);

        final var loaded = reload(writer).getMaterialByName(NAME).getDiffuseTextureMap();

        assertEquals(IMAGE, loaded.getFileName());
        assertEquals(SCALE, loaded.getScaleU());
        assertEquals(2.0f, loaded.getScaleV());
        assertEquals(OFFSET, loaded.getOffsetU());
        assertEquals(-OFFSET, loaded.getOffsetV());
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, loaded.getWrapModeU());
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, loaded.getWrapModeV());
    }

    /**
     * Checks that default texture options are not written.
     *
     * @throws IOException if writing fails.
     */
    @Test
    void write_whenDefaultTextureOptions_writesOnlyTheName() throws IOException {
        final var material = new OBJMaterial(NAME);
        material.setDiffuseTextureMap(new Texture(IMAGE, 0));
        final var writer = new OBJMaterialWriter();
        writer.register(material);

        assertEquals("newmtl wood\nmap_Kd wood.png\n\n", text(writer));
    }

    /**
     * Checks that names with spaces and non-ASCII characters survive a round trip.
     *
     * @throws Exception if writing or loading fails.
     */
    @Test
    void write_whenNamesWithSpacesAndNonAscii_areReadBack() throws Exception {
        final var name = "madera \u00e1spera \u00f1";
        final var image = "mi textura \u00fa.png";
        final var material = new OBJMaterial(name);
        material.setDiffuseTextureMap(new Texture(image, 0));
        final var writer = new OBJMaterialWriter();
        assertEquals(name, writer.register(material));

        final var loaded = reload(writer).getMaterialByName(name);

        assertNotNull(loaded);
        assertEquals(image, loaded.getDiffuseTextureMap().getFileName());
    }

    /**
     * Checks that control characters and a trailing backslash become underscores.
     */
    @Test
    void register_whenControlCharactersAndTrailingBackslash_replacesThem() {
        final var writer = new OBJMaterialWriter();

        assertEquals("a_b_c_", writer.register(new OBJMaterial("a\nb\tc\\")));
    }

    /**
     * Checks that a blank name falls back to the id.
     */
    @Test
    void register_whenBlankName_usesId() {
        final var material = new OBJMaterial("  ");
        material.setId(ID);

        assertEquals("material_7", new OBJMaterialWriter().register(material));
    }

    /**
     * Checks that a material without name uses its id, and that the name of a 3DS material is used.
     */
    @Test
    void register_whenNoNameOr3dsName_usesIdOrName() {
        final var writer = new OBJMaterialWriter();
        final var plain = new Material();
        plain.setId(ID);

        assertEquals("material_7", writer.register(plain));
        assertEquals("three", writer.register(new ThreeDSMaterial("three")));
        assertEquals("material_0", writer.register(new ThreeDSMaterial()));
        assertEquals("material_0", writer.register(new OBJMaterial("")));
    }

    /**
     * Checks that an equal material is registered once.
     *
     * @throws IOException if writing fails.
     */
    @Test
    void register_whenEqualMaterial_returnsSameNameAndWritesOnce() throws IOException {
        final var first = new OBJMaterial(NAME);
        first.setDiffuseColor(COLOR, COLOR, COLOR);
        first.setId(1);
        final var second = new OBJMaterial(NAME);
        second.setDiffuseColor(COLOR, COLOR, COLOR);
        second.setId(2);
        final var writer = new OBJMaterialWriter();

        assertEquals(writer.register(first), writer.register(second));
        assertEquals(1, text(writer).split("newmtl", -1).length - 1);
    }

    /**
     * Checks that equal names with different contents get a suffix and are all read back.
     *
     * @throws Exception if writing or loading fails.
     */
    @Test
    void register_whenSameNameDifferentContent_addsSuffix() throws Exception {
        final var first = new OBJMaterial(NAME);
        first.setDiffuseColor(COLOR, COLOR, COLOR);
        final var second = new OBJMaterial(NAME);
        second.setDiffuseColor(OTHER_COLOR, COLOR, COLOR);
        final var third = new OBJMaterial(NAME);
        third.setDiffuseColor(COLOR, OTHER_COLOR, COLOR);
        final var writer = new OBJMaterialWriter();

        assertEquals(NAME, writer.register(first));
        assertEquals("wood_1", writer.register(second));
        assertEquals("wood_2", writer.register(third));
        assertEquals("wood_1", writer.register(second));
        final var loader = reload(writer);
        assertEquals(OTHER_COLOR, loader.getMaterialByName("wood_1").getDiffuseRedColor());
        assertEquals(OTHER_COLOR, loader.getMaterialByName("wood_2").getDiffuseGreenColor());
    }

    /**
     * Checks that the empty material has no statements and is registered once.
     *
     * @throws Exception if writing or loading fails.
     */
    @Test
    void emptyMaterial_whenCalledTwice_returnsSameNameWithoutStatements() throws Exception {
        final var writer = new OBJMaterialWriter();

        final var name = writer.emptyMaterial();

        assertEquals(name, writer.emptyMaterial());
        assertEquals("newmtl " + name + "\n\n", text(writer));
        assertNotNull(reload(writer).getMaterialByName(name));
    }

    /**
     * Checks that a base color is converted to Phong when the diffuse color is missing, and that the conversion
     * is reported as lost PBR data.
     */
    @Test
    void register_whenBaseColorWithoutDiffuse_fillsPhongAndReportsPbrLost() {
        final var material = new OBJMaterial(NAME);
        material.setBaseColor(1.0f, 1.0f, 1.0f, 1.0f);
        material.setMetallicFactor(0.0f);
        final var writer = new OBJMaterialWriter();

        writer.register(material);

        assertTrue(material.isDiffuseColorAvailable());
        assertEquals(OBJMaterialLoader.MAX_COLOR_VALUE, material.getDiffuseRedColor());
        assertEquals(EnumSet.of(GeometryFeature.PBR_MATERIALS), writer.lostFeatures(material));
    }

    /**
     * Checks that an existing diffuse color is not overwritten by the base color.
     */
    @Test
    void register_whenBaseColorAndDiffuse_keepsDiffuse() {
        final var material = new OBJMaterial(NAME);
        material.setBaseColor(1.0f, 1.0f, 1.0f, 1.0f);
        material.setDiffuseColor(COLOR, COLOR, COLOR);

        new OBJMaterialWriter().register(material);

        assertEquals(COLOR, material.getDiffuseRedColor());
        assertFalse(material.isDiffuseTextureMapAvailable());
    }

    /**
     * Checks that a base color map becomes the diffuse map.
     *
     * @throws IOException if writing fails.
     */
    @Test
    void register_whenBaseColorMapWithoutDiffuseMap_writesItAsDiffuse() throws IOException {
        final var material = new OBJMaterial(NAME);
        material.setBaseColorTextureMap(new Texture(IMAGE, 0));
        final var writer = new OBJMaterialWriter();

        writer.register(material);

        assertTrue(text(writer).contains("map_Kd " + IMAGE));
    }

    /**
     * Checks that material without PBR data reports nothing lost.
     */
    @Test
    void lostFeatures_whenPhongAndAllowedPbr_isEmpty() {
        final var material = new OBJMaterial(NAME);
        material.setDiffuseColor(COLOR, COLOR, COLOR);
        material.setDiffuseTextureMap(new Texture(IMAGE, 0));
        material.setMetallicFactor(METALLIC);
        material.setRoughnessFactor(ROUGHNESS);
        material.setEmissiveColor(0.0f, 0.0f, 0.0f);
        material.setNormalTextureMap(new Texture("n.png", 1));
        material.setEmissiveTextureMap(new Texture("e.png", 2));

        assertTrue(new OBJMaterialWriter().lostFeatures(material).isEmpty());
    }

    /**
     * Checks that PBR data that OBJ cannot hold is reported.
     */
    @Test
    void lostFeatures_whenPbrNotRepresentable_reportsPbr() {
        final var alphaMode = new OBJMaterial("a");
        alphaMode.setAlphaMode(AlphaMode.BLEND);
        final var cutoff = new OBJMaterial("b");
        cutoff.setAlphaCutoff(HALF);
        final var doubleSided = new OBJMaterial("c");
        doubleSided.setDoubleSided(true);
        final var writer = new OBJMaterialWriter();

        assertTrue(writer.lostFeatures(alphaMode).contains(GeometryFeature.PBR_MATERIALS));
        assertTrue(writer.lostFeatures(cutoff).contains(GeometryFeature.PBR_MATERIALS));
        assertTrue(writer.lostFeatures(doubleSided).contains(GeometryFeature.PBR_MATERIALS));
    }

    /**
     * Checks that occlusion maps are reported as lost PBR data and lost textures.
     */
    @Test
    void lostFeatures_whenOcclusionMap_reportsPbrAndTextures() {
        final var material = new OBJMaterial(NAME);
        material.setOcclusionTextureMap(new Texture(IMAGE, 0));

        assertEquals(EnumSet.of(GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURES),
                new OBJMaterialWriter().lostFeatures(material));
    }

    /**
     * Checks that textures without a name are not written and are reported.
     *
     * @throws IOException if writing fails.
     */
    @Test
    void lostFeatures_whenTextureWithoutName_reportsTexturesAndDoesNotWriteIt() throws IOException {
        final var material = new OBJMaterial(NAME);
        material.setDiffuseTextureMap(new Texture(0));
        final var writer = new OBJMaterialWriter();
        writer.register(material);

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.lostFeatures(material));
        assertEquals("newmtl wood\n\n", text(writer));
    }

    /**
     * Checks that a custom namer decides the written names and can hide textures.
     *
     * @throws IOException if writing fails.
     */
    @Test
    void register_whenCustomNamer_usesItsNames() throws IOException {
        final var material = new OBJMaterial(NAME);
        material.setDiffuseTextureMap(new Texture("a.png", 0));
        material.setSpecularTextureMap(new Texture("b.png", 1));
        material.setBumpTextureMap(new Texture("c.png", 2));
        final var writer = new OBJMaterialWriter(
                t -> t.getId() == 0 ? "out/x.png" : t.getId() == 1 ? null : "  ");

        writer.register(material);

        assertEquals("newmtl wood\nmap_Kd out/x.png\n\n", text(writer));
        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.lostFeatures(material));
    }

    /**
     * Checks that sampling not representable in OBJ is reported.
     */
    @Test
    void lostFeatures_whenSamplingNotRepresentable_reportsSampling() {
        final var mixed = new Texture(IMAGE, 0);
        mixed.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        final var mirrored = new Texture(IMAGE, 1);
        mirrored.setWrapModeU(TextureWrapMode.MIRRORED_REPEAT);
        mirrored.setWrapModeV(TextureWrapMode.MIRRORED_REPEAT);
        final var secondSet = new Texture(IMAGE, 2);
        secondSet.setTextureCoordinatesSet(1);
        final var writer = new OBJMaterialWriter();

        for (final var texture : new Texture[]{mixed, mirrored, secondSet}) {
            final var material = new OBJMaterial(NAME);
            material.setDiffuseTextureMap(texture);
            assertEquals(EnumSet.of(GeometryFeature.TEXTURE_SAMPLING), writer.lostFeatures(material));
        }
    }

    /**
     * Checks that a repeat or clamp sampling is not reported.
     */
    @Test
    void lostFeatures_whenScaleOffsetAndClamp_isEmpty() {
        final var texture = new Texture(IMAGE, 0);
        texture.setScaleU(SCALE);
        texture.setOffsetV(OFFSET);
        texture.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        texture.setWrapModeV(TextureWrapMode.CLAMP_TO_EDGE);
        final var material = new OBJMaterial(NAME);
        material.setDiffuseTextureMap(texture);

        final Set<GeometryFeature> lost = new OBJMaterialWriter().lostFeatures(material);

        assertTrue(lost.isEmpty());
    }

    /**
     * Checks that written text is UTF-8 with LF line endings and that the stream is not closed.
     *
     * @throws IOException if writing fails.
     */
    @Test
    void write_whenStream_writesUtf8AndDoesNotClose() throws IOException {
        final var out = spy(new ByteArrayOutputStream());
        final var writer = new OBJMaterialWriter();
        writer.register(new OBJMaterial("\u00e9"));

        writer.write(out);

        assertEquals("newmtl \u00e9\n\n", out.toString(StandardCharsets.UTF_8));
        verify(out, never()).close();
        verify(out).flush();
    }

    /**
     * Gets the text written by a writer.
     *
     * @param writer writer to be written.
     * @return text.
     * @throws IOException if writing fails.
     */
    private static String text(final OBJMaterialWriter writer) throws IOException {
        final var out = new ByteArrayOutputStream();
        writer.write(out);
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Writes the materials to a file and loads it back.
     *
     * @param writer writer to be written.
     * @return loader with the materials read.
     * @throws Exception if writing or loading fails.
     */
    private OBJMaterialLoader reload(final OBJMaterialWriter writer) throws Exception {
        final var file = new File(tempDir.toFile(), MTL_FILE);
        Files.write(file.toPath(), text(writer).getBytes(StandardCharsets.UTF_8));
        final var loader = new OBJMaterialLoader(file);
        loader.load();
        loader.close();
        return loader;
    }
}
