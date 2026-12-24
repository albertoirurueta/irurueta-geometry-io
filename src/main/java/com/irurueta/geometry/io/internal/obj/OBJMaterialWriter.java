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

import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.GeometryWriter;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MaterialConverter;
import com.irurueta.geometry.io.OBJMaterial;
import com.irurueta.geometry.io.OBJMaterialReader;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.ThreeDSMaterial;
import com.irurueta.geometry.io.internal.core.MaterialColors;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Collects the materials used by the chunks of a mesh and writes them as the text of an OBJ material (MTL) file.
 * <p>
 * Materials are registered one by one: {@link #register(Material)} returns the name to be used by <code>usemtl</code>,
 * and registering an equal material again returns the same name. Two materials are equal if their names and their
 * MTL statements are equal (ids are not compared, because custom readers can leave all of them at 0). Materials with
 * equal names but different statements get a numeric suffix.
 * <p>
 * Colors are written so that {@link OBJMaterialReader} reads back exactly the same values, even though it truncates
 * them. The names of the texture images are given by a function, because they depend on where the images are
 * written; by default the file name of each texture is used.
 * <p>
 * This class is not thread safe.
 */
public final class OBJMaterialWriter {

    /**
     * Maximum value of a color component.
     */
    private static final short MAX_COLOR = 255;

    /**
     * Maximum value of the transparency of a material.
     */
    private static final float MAX_TRANSPARENCY = 100.0f;

    /**
     * Prefix of the names of materials that do not have one.
     */
    private static final String NAME_PREFIX = "material_";

    /**
     * Name of the material without statements.
     */
    private static final String EMPTY_NAME = "material_empty";

    /**
     * Line ending of the text.
     */
    private static final String LINE_ENDING = "\n";

    /**
     * Separator of the values of a statement.
     */
    private static final String SPACE = " ";

    /**
     * Character that replaces the ones that cannot be part of a name.
     */
    private static final char REPLACEMENT = '_';

    /**
     * Function returning the name to be written for a texture.
     */
    private final Function<Texture, String> textureNamer;

    /**
     * Statements of each registered material, by its final name, in registration order.
     */
    private final Map<String, List<String>> statementsByName = new LinkedHashMap<>();

    /**
     * Final names assigned to each pair of original name and statements.
     */
    private final Map<NameAndStatements, String> assigned = new LinkedHashMap<>();

    /**
     * Names of the textures referenced by the registered materials.
     */
    private final Set<String> usedTextureNames = new HashSet<>();

    /**
     * Constructor.
     *
     * @param textureNamer function that returns the name to be written for a texture, or null if the texture
     *                     cannot be referenced (it is then not written and reported as lost).
     */
    public OBJMaterialWriter(final Function<Texture, String> textureNamer) {
        this.textureNamer = textureNamer;
    }

    /**
     * Constructor. Texture names are the file names of the textures.
     */
    OBJMaterialWriter() {
        this(OBJMaterialWriter::defaultTextureName);
    }

    /**
     * Registers a material, if it has not been registered yet, and gets the name to be used by <code>usemtl</code>.
     * <p>
     * If the material has a base color or a base color map and lacks the Phong diffuse color or map, it is first
     * completed with {@link MaterialConverter#fillPhong(Material)}. That call modifies the provided material, which
     * is the one of the reader, as {@link GeometryWriter} already does when writing PLY textures.
     *
     * @param material material to be registered.
     * @return name of the material in the MTL text.
     */
    public String register(final Material material) {
        prepare(material);

        final String baseName;
        if (material instanceof OBJMaterial obj && obj.isMaterialNameAvailable()) {
            baseName = sanitize(obj.getMaterialName(), material.getId());
        } else if (material instanceof ThreeDSMaterial m3ds && m3ds.isMaterialNameAvailable()) {
            baseName = sanitize(m3ds.getMaterialName(), material.getId());
        } else {
            baseName = NAME_PREFIX + material.getId();
        }
        for (final var map : mapsOf(material)) {
            final var textureName = nameOf(map.texture());
            if (textureName != null) {
                usedTextureNames.add(textureName);
            }
        }
        return registerStatements(baseName, statementsOf(material));
    }

    /**
     * Gets the names of the textures referenced by the registered materials, so that the images that no material
     * uses can be discarded.
     *
     * @return names of the textures in use.
     */
    public Set<String> usedTextureNames() {
        return Set.copyOf(usedTextureNames);
    }

    /**
     * Indicates whether any material has been registered.
     *
     * @return true if the text has at least one material.
     */
    public boolean hasMaterials() {
        return !statementsByName.isEmpty();
    }

    /**
     * Registers (if needed) and gets the name of a material without statements, to be used by chunks without
     * material that follow chunks that have one.
     *
     * @return name of the material without statements.
     */
    public String emptyMaterial() {
        return registerStatements(EMPTY_NAME, List.of());
    }

    /**
     * Gets the features that cannot be written to the MTL text for a material: {@link GeometryFeature#PBR_MATERIALS},
     * {@link GeometryFeature#TEXTURE_SAMPLING} and {@link GeometryFeature#TEXTURES}.
     * As {@link #register(Material)}, it may complete the Phong fields of the material.
     *
     * @param material material to be inspected.
     * @return features of the material that are lost.
     */
    public EnumSet<GeometryFeature> lostFeatures(final Material material) {
        prepare(material);

        final var result = EnumSet.noneOf(GeometryFeature.class);

        // anything but metallic, roughness, emissive, their maps and the normal map
        if (material.isBaseColorRedAvailable() || material.isBaseColorGreenAvailable()
                || material.isBaseColorBlueAvailable() || material.isBaseColorAlphaAvailable()
                || material.isAlphaCutoffAvailable() || material.isAlphaModeAvailable() || material.isDoubleSided()
                || material.isBaseColorTextureMapAvailable() || material.isOcclusionTextureMapAvailable()) {
            result.add(GeometryFeature.PBR_MATERIALS);
        }

        if (material.isOcclusionTextureMapAvailable()) {
            result.add(GeometryFeature.TEXTURES);
        }
        for (final var map : mapsOf(material)) {
            if (nameOf(map.texture()) == null) {
                result.add(GeometryFeature.TEXTURES);
            } else if (!isSamplingWritable(map.texture())) {
                result.add(GeometryFeature.TEXTURE_SAMPLING);
            }
        }
        return result;
    }

    /**
     * Writes all the registered materials as UTF-8 text with <code>\n</code> line endings. The stream is flushed
     * but not closed.
     *
     * @param out stream where text is written.
     * @throws IOException if an I/O error occurs.
     */
    public void write(final OutputStream out) throws IOException {
        final var builder = new StringBuilder();
        for (final var entry : statementsByName.entrySet()) {
            builder.append("newmtl ").append(entry.getKey()).append(LINE_ENDING);
            for (final var statement : entry.getValue()) {
                builder.append(statement).append(LINE_ENDING);
            }
            builder.append(LINE_ENDING);
        }
        out.write(builder.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /**
     * Registers a pair of name and statements.
     *
     * @param baseName   name before making it unique.
     * @param statements statements of the material.
     * @return final name of the material.
     */
    private String registerStatements(final String baseName, final List<String> statements) {
        final var key = new NameAndStatements(baseName, statements);
        final var existing = assigned.get(key);
        if (existing != null) {
            return existing;
        }

        var name = baseName;
        var suffix = 0;
        while (statementsByName.containsKey(name)) {
            suffix++;
            name = baseName + REPLACEMENT + suffix;
        }
        assigned.put(key, name);
        statementsByName.put(name, statements);
        return name;
    }

    /**
     * Builds the MTL statements of a material.
     *
     * @param material material to be converted.
     * @return list of statements.
     */
    private List<String> statementsOf(final Material material) {
        final var statements = new ArrayList<String>();
        if (material.isAmbientColorAvailable()) {
            statements.add(colorStatement("Ka", material.getAmbientRedColor(), material.getAmbientGreenColor(),
                    material.getAmbientBlueColor()));
        }
        if (material.isDiffuseColorAvailable()) {
            statements.add(colorStatement("Kd", material.getDiffuseRedColor(), material.getDiffuseGreenColor(),
                    material.getDiffuseBlueColor()));
        }
        if (material.isSpecularColorAvailable()) {
            statements.add(colorStatement("Ks", material.getSpecularRedColor(), material.getSpecularGreenColor(),
                    material.getSpecularBlueColor()));
        }
        if (material.isSpecularCoefficientAvailable()) {
            statements.add("Ns " + material.getSpecularCoefficient());
        }
        if (material.isTransparencyAvailable()) {
            statements.add("d " + (1.0f - material.getTransparency() / MAX_TRANSPARENCY));
        }
        if (material.isIlluminationAvailable()) {
            statements.add("illum " + material.getIllumination().value());
        }
        addPbrStatements(material, statements);
        for (final var map : mapsOf(material)) {
            final var name = nameOf(map.texture());
            if (name != null) {
                statements.add(map.keyword() + SPACE + optionsOf(map.texture()) + name);
            }
        }
        return List.copyOf(statements);
    }

    /**
     * Adds the statements of the metallic factor, roughness factor and emissive color.
     *
     * @param material   material to be converted.
     * @param statements list where statements are added.
     */
    private static void addPbrStatements(final Material material, final List<String> statements) {
        if (material.isMetallicFactorAvailable()) {
            statements.add("Pm " + material.getMetallicFactor());
        }
        if (material.isRoughnessFactorAvailable()) {
            statements.add("Pr " + material.getRoughnessFactor());
        }
        final var emissive = MaterialColors.emissiveColorToWrite(material);
        if (emissive != null) {
            statements.add("Ke " + emissive[0] + SPACE + emissive[1] + SPACE + emissive[2]);
        }
    }

    /**
     * Gets the texture maps that are written, in the order of the statements.
     *
     * @param material material to be inspected.
     * @return maps that the material has.
     */
    private static List<TextureMap> mapsOf(final Material material) {
        final var maps = new ArrayList<TextureMap>();
        addMap(maps, "map_Ka", material.getAmbientTextureMap());
        addMap(maps, "map_Kd", material.getDiffuseTextureMap());
        addMap(maps, "map_Ks", material.getSpecularTextureMap());
        addMap(maps, "map_d", material.getAlphaTextureMap());
        addMap(maps, "map_bump", material.getBumpTextureMap());
        addMap(maps, "map_Pm", material.getMetallicTextureMap());
        addMap(maps, "map_Pr", material.getRoughnessTextureMap());
        addMap(maps, "map_Ke", material.getEmissiveTextureMap());
        addMap(maps, "norm", material.getNormalTextureMap());
        return maps;
    }

    /**
     * Adds a map to a list when the texture is not null.
     *
     * @param maps    list where the map is added.
     * @param keyword MTL keyword of the map.
     * @param texture texture of the map, may be null.
     */
    private static void addMap(final List<TextureMap> maps, final String keyword, final Texture texture) {
        if (texture != null) {
            maps.add(new TextureMap(keyword, texture));
        }
    }

    /**
     * Gets the name to be written for a texture.
     *
     * @param texture texture to be named.
     * @return sanitized name or null if there is none.
     */
    private String nameOf(final Texture texture) {
        final var name = textureNamer.apply(texture);
        if (name == null) {
            return null;
        }
        final var clean = sanitize(name, -1);
        return clean.isEmpty() ? null : clean;
    }

    /**
     * Builds the options of a texture that are not the default ones, each followed by a space.
     *
     * @param texture texture to be inspected.
     * @return options, which is empty if all of them have their default value.
     */
    private static String optionsOf(final Texture texture) {
        final var builder = new StringBuilder();
        if (texture.getScaleU() != 1.0f || texture.getScaleV() != 1.0f) {
            builder.append("-s ").append(texture.getScaleU()).append(' ').append(texture.getScaleV()).append(' ');
        }
        if (texture.getOffsetU() != 0.0f || texture.getOffsetV() != 0.0f) {
            builder.append("-o ").append(texture.getOffsetU()).append(' ').append(texture.getOffsetV()).append(' ');
        }
        if (texture.getWrapModeU() == TextureWrapMode.CLAMP_TO_EDGE
                && texture.getWrapModeV() == TextureWrapMode.CLAMP_TO_EDGE) {
            builder.append("-clamp on ");
        }
        return builder.toString();
    }

    /**
     * Indicates whether the sampling parameters of a texture can be written: wrap modes both repeat or both clamp
     * to edge, and the first set of texture coordinates.
     *
     * @param texture texture to be checked.
     * @return true if nothing is lost.
     */
    private static boolean isSamplingWritable(final Texture texture) {
        final var u = texture.getWrapModeU();
        final var v = texture.getWrapModeV();
        return texture.getTextureCoordinatesSet() == 0
                && (u == TextureWrapMode.REPEAT && v == TextureWrapMode.REPEAT
                || u == TextureWrapMode.CLAMP_TO_EDGE && v == TextureWrapMode.CLAMP_TO_EDGE);
    }

    /**
     * Completes the Phong diffuse color or map from the base color or its map when they are missing.
     *
     * @param material material to be completed.
     */
    private static void prepare(final Material material) {
        final var baseColor = MaterialColors.baseColorToWrite(material) != null;
        final var baseMap = material.isBaseColorTextureMapAvailable();
        if (baseColor && !material.isDiffuseColorAvailable() || baseMap && !material.isDiffuseTextureMapAvailable()) {
            MaterialConverter.fillPhong(material);
        }
    }

    /**
     * Builds the statement of a color so that it is read back exactly, since the reader truncates
     * <code>value * 255</code>.
     *
     * @param keyword keyword of the statement.
     * @param red     red component from 0 to 255.
     * @param green   green component from 0 to 255.
     * @param blue    blue component from 0 to 255.
     * @return statement.
     */
    private static String colorStatement(final String keyword, final short red, final short green,
                                         final short blue) {
        return keyword + SPACE + exact(red) + SPACE + exact(green) + SPACE + exact(blue);
    }

    /**
     * Gets the smallest float that the reader reads back as the provided color component.
     *
     * @param component component from 0 to 255 (values out of range are clamped).
     * @return value from 0 to 1.
     */
    private static float exact(final short component) {
        final var c = Math.clamp(component, (short) 0, MAX_COLOR);
        var value = c / (float) MAX_COLOR;
        while ((short) (value * MAX_COLOR) < c) {
            value = Math.nextUp(value);
        }
        return value;
    }

    /**
     * Makes a name safe for the MTL text: control characters and a trailing backslash become underscores, and
     * surrounding spaces are removed.
     *
     * @param name name to be cleaned.
     * @param id   id used to build a name when the cleaned one is empty, or negative to return an empty name.
     * @return clean name.
     */
    private static String sanitize(final String name, final int id) {
        final var builder = new StringBuilder(name.length());
        name.codePoints().forEach(cp -> builder.appendCodePoint(Character.isISOControl(cp) ? REPLACEMENT : cp));
        var clean = builder.toString().strip();
        if (clean.endsWith("\\")) {
            clean = clean.substring(0, clean.length() - 1) + REPLACEMENT;
        }
        return clean.isEmpty() && id >= 0 ? NAME_PREFIX + id : clean;
    }

    /**
     * Gets the file name of a texture, if any.
     *
     * @param texture texture to be named.
     * @return file name or null if the texture does not have one.
     */
    private static String defaultTextureName(final Texture texture) {
        return texture.isFileNameAvailable() ? texture.getFileName() : null;
    }

    /**
     * Texture with the MTL keyword of its map.
     *
     * @param keyword MTL keyword.
     * @param texture texture of the map.
     */
    private record TextureMap(String keyword, Texture texture) {
    }

    /**
     * Original name of a material and its statements, which identify it.
     *
     * @param name       name before making it unique.
     * @param statements MTL statements.
     */
    private record NameAndStatements(String name, List<String> statements) {
    }
}
