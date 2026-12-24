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

import com.irurueta.geometry.io.AbstractFileReaderAndWriter;
import com.irurueta.geometry.io.EndianType;
import com.irurueta.geometry.io.LoaderException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.ThreeDSChunk;
import com.irurueta.geometry.io.ThreeDSMaterial;
import java.io.IOException;

/**
 * Reads the materials ({@code MAT_ENTRY} chunks) of a 3D Studio (3DS) file into {@link ThreeDSMaterial} instances.
 * Colours and percentages are stored by 3DS in several forms (bytes or floats, integers or floats); all of them are
 * converted to the ranges of {@link Material}. Unknown chunks are skipped.
 */
public final class ThreeDSMaterialDecoder {

    /**
     * Value returned by {@link #readPercentage} when the chunk has no usable child.
     */
    private static final float NO_PERCENTAGE = -1.0f;

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Maximum value of an integer percentage.
     */
    private static final int MAX_PERCENTAGE = 100;

    /**
     * Number of components of a colour.
     */
    private static final int COLOR_COMPONENTS = 3;

    /**
     * Exponent applied to the shininess (0 to 1) to obtain the specular coefficient.
     */
    private static final double SHININESS_EXPONENT = 10.0;

    /**
     * Constructor to prevent instantiation.
     */
    private ThreeDSMaterialDecoder() {
    }

    /**
     * Reads the children of a material entry. The reader is left at the end of the entry.
     *
     * @param reader reader to read from, positioned right after the header of the entry.
     * @param entry  header of the {@code MAT_ENTRY} chunk.
     * @param id     identifier of the material, also used as the identifier of its texture.
     * @return the material.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if a chunk is malformed or a float is not finite.
     */
    public static ThreeDSMaterial read(final AbstractFileReaderAndWriter reader, final ThreeDSChunk entry, final int id)
            throws IOException, LoaderException {
        final var material = new ThreeDSMaterial();
        material.setId(id);

        final var end = entry.getEndStreamPosition();
        while (reader.getPosition() < end) {
            final var child = ThreeDSChunkReader.readChild(reader, end);
            switch (child.getChunkId()) {
                case ThreeDSChunk.MAT_NAME -> material.setMaterialName(
                        ThreeDSChunkReader.readName(reader, child.getEndStreamPosition()));
                case ThreeDSChunk.MAT_AMBIENT -> {
                    final var color = readColor(reader, child);
                    if (color != null) {
                        material.setAmbientColor(color[0], color[1], color[2]);
                    }
                }
                case ThreeDSChunk.MAT_DIFFUSE -> {
                    final var color = readColor(reader, child);
                    if (color != null) {
                        material.setDiffuseColor(color[0], color[1], color[2]);
                    }
                }
                case ThreeDSChunk.MAT_SPECULAR -> {
                    final var color = readColor(reader, child);
                    if (color != null) {
                        material.setSpecularColor(color[0], color[1], color[2]);
                    }
                }
                case ThreeDSChunk.MAT_SHININESS -> {
                    final var percentage = readPercentage(reader, child);
                    if (percentage != NO_PERCENTAGE) {
                        final var shininess = percentage / MAX_PERCENTAGE;
                        material.setSpecularCoefficient((float) Math.pow(2.0, SHININESS_EXPONENT * shininess));
                    }
                }
                case ThreeDSChunk.MAT_TRANSPARENCY -> {
                    final var percentage = readPercentage(reader, child);
                    if (percentage != NO_PERCENTAGE) {
                        material.setTransparency((short) Math.round(percentage));
                    }
                }
                case ThreeDSChunk.MAT_TWO_SIDE -> material.setDoubleSided(true);
                case ThreeDSChunk.MAT_TEXMAP -> {
                    final var name = readMapName(reader, child);
                    if (name != null) {
                        material.setDiffuseTextureMap(new Texture(name, id));
                    }
                }
                default -> {
                    // unknown chunks are skipped below
                }
            }
            ThreeDSChunkReader.skip(reader, child);
        }
        return material;
    }

    /**
     * Reads the colour chunks inside a property chunk. A plain colour is preferred over a linear one.
     *
     * @param reader   reader positioned right after the header of the property chunk.
     * @param property header of the property chunk.
     * @return red, green and blue (0 to 255), or null if there is no colour.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if a chunk is malformed or a float is not finite.
     */
    private static short[] readColor(final AbstractFileReaderAndWriter reader, final ThreeDSChunk property)
            throws IOException, LoaderException {
        short[] plain = null;
        short[] linear = null;
        final var end = property.getEndStreamPosition();
        while (reader.getPosition() < end) {
            final var child = ThreeDSChunkReader.readChild(reader, end);
            switch (child.getChunkId()) {
                case ThreeDSChunk.COLOR_24 -> plain = readColor24(reader, child);
                case ThreeDSChunk.COLOR_F -> plain = readColorF(reader, child);
                case ThreeDSChunk.LIN_COLOR_24 -> linear = readColor24(reader, child);
                case ThreeDSChunk.LIN_COLOR_F -> linear = readColorF(reader, child);
                default -> {
                    // unknown chunks are skipped below
                }
            }
            ThreeDSChunkReader.skip(reader, child);
        }
        return plain != null ? plain : linear;
    }

    /**
     * Reads a colour stored as three bytes.
     *
     * @param reader reader positioned right after the header of the chunk.
     * @param chunk  header of the colour chunk.
     * @return the colour.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk is too short.
     */
    private static short[] readColor24(final AbstractFileReaderAndWriter reader, final ThreeDSChunk chunk)
            throws IOException, LoaderException {
        ThreeDSChunkReader.require(reader, chunk, COLOR_COMPONENTS);
        final var color = new short[COLOR_COMPONENTS];
        for (var i = 0; i < COLOR_COMPONENTS; i++) {
            color[i] = reader.readUnsignedByte();
        }
        return color;
    }

    /**
     * Reads a colour stored as three floats between 0 and 1.
     *
     * @param reader reader positioned right after the header of the chunk.
     * @param chunk  header of the colour chunk.
     * @return the colour, with components from 0 to 255.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk is too short or a value is not finite.
     */
    private static short[] readColorF(final AbstractFileReaderAndWriter reader, final ThreeDSChunk chunk)
            throws IOException, LoaderException {
        ThreeDSChunkReader.require(reader, chunk, COLOR_COMPONENTS * Float.BYTES);
        final var color = new short[COLOR_COMPONENTS];
        for (var i = 0; i < COLOR_COMPONENTS; i++) {
            final var value = readFinite(reader, chunk);
            color[i] = (short) Math.max(0, Math.min(MAX_COLOR, Math.round(value * MAX_COLOR)));
        }
        return color;
    }

    /**
     * Reads the percentage chunks inside a property chunk. The last usable one wins.
     *
     * @param reader   reader positioned right after the header of the property chunk.
     * @param property header of the property chunk.
     * @return percentage from 0 to 100, or {@link #NO_PERCENTAGE} if there is none.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if a chunk is malformed or a float is not finite.
     */
    private static float readPercentage(final AbstractFileReaderAndWriter reader, final ThreeDSChunk property)
            throws IOException, LoaderException {
        var result = NO_PERCENTAGE;
        final var end = property.getEndStreamPosition();
        while (reader.getPosition() < end) {
            final var child = ThreeDSChunkReader.readChild(reader, end);
            switch (child.getChunkId()) {
                case ThreeDSChunk.INT_PERCENTAGE -> {
                    ThreeDSChunkReader.require(reader, child, Short.BYTES);
                    result = Math.min(MAX_PERCENTAGE, reader.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE));
                }
                case ThreeDSChunk.FLOAT_PERCENTAGE -> {
                    ThreeDSChunkReader.require(reader, child, Float.BYTES);
                    result = Math.max(0.0f, Math.min(1.0f, readFinite(reader, child))) * MAX_PERCENTAGE;
                }
                default -> {
                    // unknown chunks are skipped below
                }
            }
            ThreeDSChunkReader.skip(reader, child);
        }
        return result;
    }

    /**
     * Reads the file name of the {@code MAT_MAPNAME} child of a texture map chunk.
     *
     * @param reader reader positioned right after the header of the texture map chunk.
     * @param map    header of the texture map chunk.
     * @return the file name, or null if the chunk has no name.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if a chunk is malformed.
     */
    private static String readMapName(final AbstractFileReaderAndWriter reader, final ThreeDSChunk map)
            throws IOException, LoaderException {
        String name = null;
        final var end = map.getEndStreamPosition();
        while (reader.getPosition() < end) {
            final var child = ThreeDSChunkReader.readChild(reader, end);
            if (child.getChunkId() == ThreeDSChunk.MAT_MAPNAME) {
                name = ThreeDSChunkReader.readName(reader, child.getEndStreamPosition());
            }
            ThreeDSChunkReader.skip(reader, child);
        }
        return name;
    }

    /**
     * Reads a little endian float and checks that it is finite.
     *
     * @param reader reader to read from.
     * @param chunk  chunk being read, for the message.
     * @return the value.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the value is NaN or infinite.
     */
    private static float readFinite(final AbstractFileReaderAndWriter reader, final ThreeDSChunk chunk)
            throws IOException, LoaderException {
        final var value = reader.readFloat(EndianType.LITTLE_ENDIAN_TYPE);
        if (!Float.isFinite(value)) {
            throw new LoaderException("Non finite value in chunk at position " + chunk.getStartStreamPosition());
        }
        return value;
    }
}
