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

import com.irurueta.geometry.io.internal.core.TextLines;
import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.StringTokenizer;
import java.util.function.Consumer;

/**
 * MaterialReader implementation for OBJ files, which is capable of reading its
 * associated MTL file.
 */
public class OBJMaterialReader extends MaterialReader {

    /**
     * Maximum allowed color value.
     */
    public static final short MAX_COLOR_VALUE = 255;

    /**
     * Maximum value of the transparency of a material.
     */
    private static final int MAX_TRANSPARENCY = 100;

    /**
     * Maximum number of numeric values accepted by the -o, -s and -t texture options.
     */
    private static final int MAX_TRANSFORM_VALUES = 3;

    /**
     * Texture option that sets the scale.
     */
    private static final String OPTION_SCALE = "-s";

    /**
     * Texture option that sets the offset.
     */
    private static final String OPTION_OFFSET = "-o";

    /**
     * Texture option that sets clamping.
     */
    private static final String OPTION_CLAMP = "-clamp";

    /**
     * Set of materials loaded in MTL file.
     */
    private final Set<Material> materials = new HashSet<>();

    /**
     * Current material being loaded.
     */
    private OBJMaterial currentMaterial;

    /**
     * Number of textures that have been found in MTL file.
     */
    private int textureCounter;

    /**
     * Default Constructor.
     */
    public OBJMaterialReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param f material file to be read.
     * @throws IOException raised if provided file does not exist or an I/O
     *                     exception occurs.
     */
    public OBJMaterialReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param listener material listener to notify start, end and progress
     *                 events.
     */
    public OBJMaterialReader(final MaterialReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param f        material file to be read.
     * @param listener material listener to notify start, end and progress
     *                 events.
     * @throws IOException raised if provided file does not exist or an I/O
     *                     exception occurs.
     */
    public OBJMaterialReader(final File f, final MaterialReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Indicates if material loader is ready to be used because a file has
     * already been provided.
     *
     * @return true if material loader is ready, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Starts the loading process of provided file.
     * This method returns a set containing all the materials that have been
     * loaded.
     *
     * @return a set containing all the materials that have been loaded.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    @Override
    public Set<Material> read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        if (!isReady()) {
            throw new NotReadyException();
        }
        if (isLocked()) {
            throw new LockedException();
        }

        setLocked(true);

        materials.clear();
        textureCounter = 0;
        currentMaterial = null;

        if (listener != null) {
            listener.onReadStart(this);
        }

        // do not leave this loader locked if file cannot be loaded
        readReleasingLockOnFailure(() -> {
            String line;
            do {
                line = TextLines.readLogicalLine(fileAccess);
                if (line != null) {
                    parseLine(line);
                }
            } while (line != null);
            return null;
        });

        // files without any material definition produce an empty set
        if (currentMaterial != null) {
            currentMaterial.setId(materials.size());
            materials.add(currentMaterial);
        }

        if (listener != null) {
            listener.onReadEnd(this);
        }

        setLocked(false);

        return materials;
    }

    /**
     * Indicates if any material has been loaded already.
     *
     * @return true if materials have been loaded, false otherwise.
     */
    public boolean areMaterialsAvailable() {
        return !materials.isEmpty();
    }

    /**
     * Returns set of materials that have been read.
     *
     * @return set of materials that have been read.
     */
    public Set<Material> getMaterials() {
        return materials;
    }

    /**
     * Gets a material by its name, or null if material is not found.
     *
     * @param name name of material to be found.
     * @return a material having provided name or null if none is found.
     */
    public OBJMaterial getMaterialByName(final String name) {
        if (name == null) {
            return null;
        }

        return materials.stream()
                .filter(OBJMaterial.class::isInstance)
                .map(OBJMaterial.class::cast)
                .filter(m -> name.equals(m.getMaterialName()))
                .findFirst()
                .orElse(null);
    }

    /**
     * Indicates if material having provided name has been loaded or not.
     *
     * @param name name to search material by.
     * @return true if material having provided name exists, false otherwise.
     */
    public boolean containsMaterial(final String name) {
        return getMaterialByName(name) != null;
    }

    /**
     * Returns material by texture name.
     *
     * @param name name of texture.
     * @return texture that has been found or null if none has been found.
     */
    public Material getMaterialByTextureMapName(final String name) {
        if (name == null) {
            return null;
        }

        return materials.stream()
                .filter(m -> hasFileName(m.getAlphaTextureMap(), name)
                        || hasFileName(m.getAmbientTextureMap(), name)
                        || hasFileName(m.getDiffuseTextureMap(), name)
                        || hasFileName(m.getSpecularTextureMap(), name))
                .findFirst()
                .orElse(null);
    }

    /**
     * Parses a line in an MTL file.
     *
     * @param line line being parsed.
     * @throws GeometryDataException if line cannot be interpreted.
     */
    private void parseLine(final String line) throws GeometryDataException {
        if (line == null || line.isEmpty()) {
            return;
        }

        try {
            final var tokenizer = new StringTokenizer(line);
            if (!tokenizer.hasMoreTokens()) {
                // empty line or simply
                // containing separators (tabs, line feeds, etc)
                return;
            }

            final var command = tokenizer.nextToken();

            // search for command position
            final var commandPos = line.indexOf(command);

            switch (command.toLowerCase(Locale.ROOT)) {
                case "newmtl" -> {
                    if (currentMaterial != null) {
                        currentMaterial.setId(materials.size());
                        materials.add(currentMaterial);
                    }
                    final var name = line.substring(commandPos + command.length()).trim();
                    currentMaterial = new OBJMaterial(name);
                }
                case "ka" -> requireMaterial(command).setAmbientColor(
                        (short) (Float.parseFloat(tokenizer.nextToken()) * MAX_COLOR_VALUE),
                        (short) (Float.parseFloat(tokenizer.nextToken()) * MAX_COLOR_VALUE),
                        (short) (Float.parseFloat(tokenizer.nextToken()) * MAX_COLOR_VALUE));
                case "kd" -> requireMaterial(command).setDiffuseColor(
                        (short) (Float.parseFloat(tokenizer.nextToken()) * MAX_COLOR_VALUE),
                        (short) (Float.parseFloat(tokenizer.nextToken()) * MAX_COLOR_VALUE),
                        (short) (Float.parseFloat(tokenizer.nextToken()) * MAX_COLOR_VALUE));
                case "ks" -> requireMaterial(command).setSpecularColor(
                        (short) (Float.parseFloat(tokenizer.nextToken()) * MAX_COLOR_VALUE),
                        (short) (Float.parseFloat(tokenizer.nextToken()) * MAX_COLOR_VALUE),
                        (short) (Float.parseFloat(tokenizer.nextToken()) * MAX_COLOR_VALUE));
                case "ns" -> requireMaterial(command).setSpecularCoefficient(
                        Float.parseFloat(tokenizer.nextToken()));
                case "d" -> requireMaterial(command).setTransparency(
                        toTransparency(1.0f - Float.parseFloat(tokenizer.nextToken())));
                case "tr" -> requireMaterial(command).setTransparency(
                        toTransparency(Float.parseFloat(tokenizer.nextToken())));
                case "illum" -> requireMaterial(command).setIllumination(
                        Illumination.forValue(Integer.parseInt(tokenizer.nextToken())));
                case "map_kd" ->
                    requireMaterial(command).setDiffuseTextureMap(parseTexture(line, commandPos, command));
                case "map_ka" ->
                    requireMaterial(command).setAmbientTextureMap(parseTexture(line, commandPos, command));
                case "map_ks" ->
                    requireMaterial(command).setSpecularTextureMap(parseTexture(line, commandPos, command));
                case "map_d" ->
                    requireMaterial(command).setAlphaTextureMap(parseTexture(line, commandPos, command));
                case "map_bump", "bump" ->
                    requireMaterial(command).setBumpTextureMap(parseTexture(line, commandPos, command));
                case "pm" -> parseFloats(tokenizer, 1, v -> currentMaterial.setMetallicFactor(v[0]));
                case "pr" -> parseFloats(tokenizer, 1, v -> currentMaterial.setRoughnessFactor(v[0]));
                case "ke" -> parseFloats(tokenizer, MAX_TRANSFORM_VALUES,
                        v -> currentMaterial.setEmissiveColor(v[0], v[1], v[2]));
                case "map_pm" -> parseOptionalTexture(line, commandPos, command,
                        t -> currentMaterial.setMetallicTextureMap(t));
                case "map_pr" -> parseOptionalTexture(line, commandPos, command,
                        t -> currentMaterial.setRoughnessTextureMap(t));
                case "map_ke" -> parseOptionalTexture(line, commandPos, command,
                        t -> currentMaterial.setEmissiveTextureMap(t));
                case "norm" -> parseOptionalTexture(line, commandPos, command,
                        t -> currentMaterial.setNormalTextureMap(t));
                default -> {
                    // unknown commands are ignored
                }
            }
        } catch (final GeometryDataException e) {
            throw e;
        } catch (final RuntimeException e) {
            throw new GeometryDataException(e);
        }
    }

    /**
     * Gets the material being loaded, which must have been declared by a previous "newmtl" command.
     *
     * @param command command that needs a material.
     * @return current material.
     * @throws GeometryDataException if no material has been declared yet.
     */
    private OBJMaterial requireMaterial(final String command) throws GeometryDataException {
        if (currentMaterial == null) {
            throw new GeometryDataException("Command '" + command + "' found before any newmtl");
        }
        return currentMaterial;
    }

    /**
     * Converts a "Tr" value (0 is opaque, 1 is fully transparent) into the transparency stored by materials
     * (0 is opaque, {@link #MAX_TRANSPARENCY} is fully transparent).
     *
     * @param tr value of the "Tr" command, or 1 minus the value of the "d" command.
     * @return transparency clamped to the valid range.
     */
    private static short toTransparency(final float tr) {
        return (short) Math.clamp(Math.round(tr * MAX_TRANSPARENCY), 0, MAX_TRANSPARENCY);
    }

    /**
     * Indicates whether provided texture has the given file name.
     *
     * @param texture texture to be checked, may be null.
     * @param name    file name to compare with.
     * @return true if texture is not null and its file name equals provided name, false otherwise.
     */
    private static boolean hasFileName(final Texture texture, final String name) {
        return texture != null && name.equals(texture.getFileName());
    }

    /**
     * Reads the numeric values of a PBR statement and passes them to the consumer. The statement is
     * ignored when there is no current material or when the values are missing or malformed, as it was
     * before PBR statements were supported.
     *
     * @param tokenizer tokenizer positioned after the command.
     * @param count     number of values required.
     * @param consumer  receives the values.
     */
    private void parseFloats(final StringTokenizer tokenizer, final int count, final Consumer<float[]> consumer) {
        if (currentMaterial == null) {
            return;
        }
        final var values = new float[count];
        try {
            for (var i = 0; i < count; i++) {
                values[i] = Float.parseFloat(tokenizer.nextToken());
            }
        } catch (final NoSuchElementException | NumberFormatException e) {
            return;
        }
        consumer.accept(values);
    }

    /**
     * Creates the texture of a PBR statement and passes it to the consumer. The statement is ignored when
     * there is no current material or no file name, and a texture rejected by validation is left out
     * instead of failing the load.
     *
     * @param line       line being parsed.
     * @param commandPos position of the command within the line.
     * @param command    command found in the line.
     * @param consumer   receives the texture.
     */
    private void parseOptionalTexture(final String line, final int commandPos, final String command,
                                      final Consumer<Texture> consumer) {
        if (currentMaterial == null || line.substring(commandPos + command.length()).isBlank()) {
            return;
        }
        final var tex = createTexture(line.substring(commandPos + command.length()));
        if (isValid(tex)) {
            consumer.accept(tex);
        }
    }

    /**
     * Creates a texture from the text following the command in provided line, validating it
     * if validation is enabled.
     *
     * @param line       line being parsed.
     * @param commandPos position of the command within the line.
     * @param command    command found in the line.
     * @return created texture.
     * @throws InvalidTextureException if texture is not valid.
     */
    private Texture parseTexture(final String line, final int commandPos, final String command)
            throws InvalidTextureException {
        final var tex = createTexture(line.substring(commandPos + command.length()));
        if (!isValid(tex)) {
            throw new InvalidTextureException();
        }
        return tex;
    }

    /**
     * Validates a texture if validation is enabled.
     *
     * @param tex texture to be validated.
     * @return true if texture is valid or validation is disabled, false otherwise.
     */
    private boolean isValid(final Texture tex) {
        if (textureValidationEnabled && listener != null) {
            return listener.onValidateTexture(this, tex);
        }
        return true;
    }

    /**
     * Creates a texture from the arguments of a texture command, setting the file name and the options
     * that a texture can store (-s, -o and -clamp) before it is validated. The other options are parsed
     * and dropped.
     * At least one token is always kept as name, and a name starting with an unknown "-word" is kept
     * whole. Inner spaces of the name are preserved.
     *
     * @param arguments text following the texture command.
     * @return created texture.
     */
    private Texture createTexture(final String arguments) {
        final var tokens = TextLines.split(arguments);
        var index = 0;
        while (index < tokens.length - 1) {
            final var values = optionValues(tokens, index);
            if (values < 0) {
                break;
            }
            index += 1 + values;
        }

        var rest = arguments.strip();
        for (var i = 0; i < index; i++) {
            var end = 0;
            while (end < rest.length() && !Character.isWhitespace(rest.charAt(end))) {
                end++;
            }
            rest = rest.substring(end).stripLeading();
        }

        final var tex = new Texture(rest, textureCounter);
        textureCounter++;

        var i = 0;
        while (i < index) {
            final var values = optionValues(tokens, i);
            applyOption(tex, tokens, i, values);
            i += 1 + values;
        }
        return tex;
    }

    /**
     * Applies an option to a texture when the texture can store it.
     *
     * @param tex    texture to be updated.
     * @param tokens tokens of the texture command arguments.
     * @param index  position of the option.
     * @param values number of values following the option.
     */
    private static void applyOption(final Texture tex, final String[] tokens, final int index, final int values) {
        switch (tokens[index]) {
            case OPTION_SCALE -> {
                tex.setScaleU(Float.parseFloat(tokens[index + 1]));
                tex.setScaleV(values > 1 ? Float.parseFloat(tokens[index + 2]) : 1.0f);
            }
            case OPTION_OFFSET -> {
                tex.setOffsetU(Float.parseFloat(tokens[index + 1]));
                tex.setOffsetV(values > 1 ? Float.parseFloat(tokens[index + 2]) : 0.0f);
            }
            case OPTION_CLAMP -> {
                if ("on".equalsIgnoreCase(tokens[index + 1])) {
                    tex.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
                    tex.setWrapModeV(TextureWrapMode.CLAMP_TO_EDGE);
                }
            }
            default -> {
                // the other options cannot be stored by a texture
            }
        }
    }

    /**
     * Gets the number of values of the option at given position, always leaving at least one token after them
     * to be used as name.
     *
     * @param tokens tokens of the texture command arguments.
     * @param index  position of the candidate option.
     * @return number of values following the option, or -1 if the token is not a known option.
     */
    private static int optionValues(final String[] tokens, final int index) {
        final var available = tokens.length - 2 - index;
        final var option = tokens[index];
        final int expected;
        switch (option) {
            case "-blendu", "-blendv", "-cc", OPTION_CLAMP, "-boost", "-bm", "-texres", "-imfchan",
                 "-type" ->
                expected = 1;
            case "-mm" -> expected = 2;
            case OPTION_OFFSET, OPTION_SCALE, "-t" -> {
                var count = 0;
                while (count < MAX_TRANSFORM_VALUES && count < available && isNumber(tokens[index + 1 + count])) {
                    count++;
                }
                return count == 0 ? -1 : count;
            }
            default -> {
                return -1;
            }
        }
        return available >= expected ? expected : -1;
    }

    /**
     * Indicates whether a token is a number.
     *
     * @param token token to be checked.
     * @return true if token can be parsed as a number, false otherwise.
     */
    private static boolean isNumber(final String token) {
        try {
            Float.parseFloat(token);
            return true;
        } catch (final NumberFormatException e) {
            return false;
        }
    }
}
