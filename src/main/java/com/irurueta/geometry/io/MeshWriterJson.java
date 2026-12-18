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

import com.irurueta.geometry.ProjectiveTransformation3D;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.Charset;
import java.nio.file.Files;
import org.apache.commons.codec.binary.Base64;

/**
 * Reads a 3D object and converts it into JSON format. Textures can optionally be embedded into the resulting
 * file as Base64 data, referenced by a remote URL or by a remote id, depending on the configuration of this writer.
 */
public class MeshWriterJson extends MeshWriter {

    /**
     * Indicates if textures must be embedded into resulting file.
     */
    public static final boolean DEFAULT_EMBED_TEXTURES = true;

    /**
     * Indicates if by default a URL indicating where the texture can be located
     * should be included into resulting file.
     */
    public static final boolean DEFAULT_USE_REMOTE_TEXTURE_URL = false;

    /**
     * Indicates if by default an identifier for the texture should be included
     * into resulting file so that texture image can be fetched by some other
     * mean.
     */
    public static final boolean DEFAULT_USE_REMOTE_TEXTURE_ID = false;

    /**
     * JSON separator between elements.
     */
    private static final String COMMA = ",";

    /**
     * JSON array closing token.
     */
    private static final String CLOSE_BRACKET = "]";

    /**
     * JSON array closing token followed by a separator.
     */
    private static final String CLOSE_BRACKET_COMMA = "],";

    /**
     * Opening bracket of a JSON array.
     */
    private static final String OPEN_BRACKET = "[";

    /**
     * Comma followed by the opening quote of a key.
     */
    private static final String COMMA_QUOTE = ",\"";

    /**
     * JSON object closing token.
     */
    private static final String CLOSE_BRACE = "}";

    /**
     * JSON string delimiter.
     */
    private static final String QUOTE = "\"";

    /**
     * JSON key of the number of color components, followed by its value separator.
     */
    private static final String COLOR_COMPONENTS_KEY = "\"colorComponents\": ";

    /**
     * Number of rows and columns of the node transformation matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * JSON key of the minimum corner of a bounding box, followed by the array opening.
     */
    private static final String MIN_CORNER_OPEN = "\"minCorner\":[";

    /**
     * JSON key of the maximum corner of a bounding box, followed by the array opening.
     */
    private static final String MAX_CORNER_OPEN = "\"maxCorner\":[";

    /**
     * Indicates charset to use in resulting JSON file. By default, this will be
     * UTF-8.
     */
    private Charset charset;

    /**
     * Writer to write resulting JSON into output stream.
     */
    private BufferedWriter writer;

    /**
     * Counter for the number of textures that have been read.
     */
    private int textureCounter;

    /**
     * Indicates if textures will be embedded into resulting JSON stream of
     * data. When embedding textures their stream of bytes is written using
     * BASE64 to the output stream.
     */
    private boolean embedTexturesEnabled;

    /**
     * Indicates if a URL indicating where the texture can be located should
     * be included into resulting file.
     */
    private boolean remoteTextureUrlEnabled;

    /**
     * Indicates if an identifier for the texture should be included into
     * resulting file so that texture image can be fetched by some other mean.
     */
    private boolean remoteTextureIdEnabled;

    /**
     * Constructor.
     *
     * @param loader loader to load a 3D file.
     * @param stream stream where trans-coded data will be written to.
     */
    public MeshWriterJson(final Loader loader, final OutputStream stream) {
        super(loader, stream);
        charset = null;
        embedTexturesEnabled = DEFAULT_EMBED_TEXTURES;
        remoteTextureUrlEnabled = DEFAULT_USE_REMOTE_TEXTURE_URL;
        remoteTextureIdEnabled = DEFAULT_USE_REMOTE_TEXTURE_ID;
    }

    /**
     * Constructor.
     *
     * @param loader   loader to load a 3D file.
     * @param stream   stream where trans-coded data will be written to.
     * @param listener listener to be notified of progress changes or when
     *                 transcoding process starts or finishes.
     */
    public MeshWriterJson(final Loader loader, final OutputStream stream, final MeshWriterListener listener) {
        super(loader, stream, listener);
        charset = null;
        embedTexturesEnabled = DEFAULT_EMBED_TEXTURES;
        remoteTextureUrlEnabled = DEFAULT_USE_REMOTE_TEXTURE_URL;
        remoteTextureIdEnabled = DEFAULT_USE_REMOTE_TEXTURE_ID;
    }

    /**
     * Returns charset to use in resulting JSON file. By default, this will be
     * UTF-8.
     *
     * @return charset to use in resulting JSON file.
     */
    public Charset getCharset() {
        return charset;
    }

    /**
     * Sets charset to use in resulting JSON file. By default, this will be UTF-8.
     *
     * @param charset charset to use in resulting JSON file.
     * @throws LockedException if this mesh writer is locked processing a file.
     */
    public void setCharset(final Charset charset) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.charset = charset;
    }

    /**
     * Indicates if default charset will be used or not.
     *
     * @return true if default charset (UTF-8) will be used, false otherwise.
     */
    public boolean isDefaultCharsetBeingUsed() {
        return charset == null;
    }

    /**
     * Indicates if textures are embedded into resulting JSON or not.
     * When embedding textures their stream of bytes is written using BASE64 to
     * the output stream.
     *
     * @return true if textures are embedded into resulting JSON, false
     * otherwise.
     */
    public boolean isEmbedTexturesEnabled() {
        return embedTexturesEnabled;
    }

    /**
     * Specified whether textures are embedded into resulting JSON or not.
     * When embedding textures their stream of bytes is written using BASE64 to
     * the output stream.
     *
     * @param newEmbedTexturesEnabled true if textures will be embedded into
     *                                resulting JSON, false.
     * @throws LockedException if this mesh writer is locked processing a file.
     */
    public void setEmbedTexturedEnabled(final boolean newEmbedTexturesEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        embedTexturesEnabled = newEmbedTexturesEnabled;
    }

    /**
     * Indicates if a URL indicating where the texture can be located should
     * be included into resulting file.
     *
     * @return true if a URL indicating where the texture can be located will
     * be included into resulting file, false otherwise.
     */
    public boolean isRemoteTextureUrlEnabled() {
        return remoteTextureUrlEnabled;
    }

    /**
     * Specifies whether a URL indicating where the texture can be located
     * should be included into resulting file.
     *
     * @param remoteTextureUrlEnabled true if a URL indicating where the texture
     *                                can be located will be included into resulting file, false otherwise.
     * @throws LockedException if this mesh writer is locked processing a file.
     */
    public void setRemoteTextureUrlEnabled(final boolean remoteTextureUrlEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.remoteTextureUrlEnabled = remoteTextureUrlEnabled;
    }

    /**
     * Indicates if an identifier for the texture should be included into
     * resulting file so that texture image can be fetched by some other mean.
     *
     * @return true if an identifier for the texture should be included into.
     * resulting file so that texture image can be fetched by some other mean.
     */
    public boolean isRemoteTextureIdEnabled() {
        return remoteTextureIdEnabled;
    }

    /**
     * Specifies whether an identifier for the texture should be included into
     * resulting file so that texture image can be fetched by some other mean.
     *
     * @param remoteTextureIdEnabled true if identifier for the texture should
     *                               be included into resulting file.
     * @throws LockedException if this mesh writer is locked processing  file.
     */
    public void setRemoteTextureIdEnabled(final boolean remoteTextureIdEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.remoteTextureIdEnabled = remoteTextureIdEnabled;
    }

    /**
     * Processes input file provided to loader and writes it trans-coded into
     * output stream.
     * <p>
     * This writer and its loader are unlocked when this method ends, also after
     * a failure.
     *
     * @throws LoaderException   if 3D file loading fails.
     * @throws IOException       if an I/O error occurs.
     * @throws NotReadyException if mesh writer is not ready because either a
     *                           loader has not been provided or an output stream has not been provided.
     * @throws LockedException   if this mesh writer is locked processing a file.
     */
    @Override
    public void write() throws LoaderException, IOException, NotReadyException, LockedException {
        if (!isReady()) {
            throw new NotReadyException();
        }
        if (isLocked()) {
            throw new LockedException();
        }

        locked = true;
        var loaderUsed = false;
        try {
            if (charset == null) {
                // use default charset
                writer = new BufferedWriter(new OutputStreamWriter(stream, Charset.defaultCharset()));
            } else {
                // use provided charset
                writer = new BufferedWriter(new OutputStreamWriter(stream, charset));
            }

            textureCounter = 0;
            if (listener != null) {
                listener.onWriteStart(this);
            }

            // fails if the loader is being used elsewhere
            loader.setListener(getInternalListeners());
            loaderUsed = true;

            writer.write("{\"textures\":[");
            final var iter = loader.load();
            writePlyTextures();

            final var boundingBox = new BoundingBox();

            // write array opening
            writer.write("],\"chunks\":[");
            // indicate that no more textures can follow
            ignoreTextureValidation = true;
            while (iter.hasNext()) {
                final var chunk = iter.next();
                final var coords = chunk.getVerticesCoordinatesData();
                final var colors = chunk.getColorData();
                final var indices = chunk.getIndicesData();
                final var textureCoords = chunk.getTextureCoordinatesData();
                final var normals = chunk.getNormalsData();

                final var material = chunk.getMaterial();

                final var coordsAvailable = coords != null;
                final var colorsAvailable = colors != null;
                final var indicesAvailable = indices != null;
                final var textureCoordsAvailable = textureCoords != null;
                final var normalsAvailable = normals != null;
                var hasPreviousContent = false;

                boundingBox.add(chunk);

                //write chunk opening
                writer.write("{");

                // CHUNK CONTENTS
                if (material != null) {
                    // write material
                    writeMaterial(material);
                    hasPreviousContent = true;
                }
                if (indicesAvailable) {
                    // write separator for next piece of data
                    if (hasPreviousContent) {
                        writer.write(COMMA);
                    }

                    // write indices opening
                    writer.write("\"indices\":[");
                    writeInts(indices);
                    // write indices closing
                    writer.write(CLOSE_BRACKET);
                    hasPreviousContent = true;
                }
                if (normalsAvailable) {
                    // write separator for next piece of data
                    if (hasPreviousContent) {
                        writer.write(COMMA);
                    }

                    // write normals opening
                    writer.write("\"vertexNormals\":[");
                    writeFloats(normals);
                    // write normals closing
                    writer.write(CLOSE_BRACKET);
                    hasPreviousContent = true;
                }
                if (coordsAvailable) {
                    // write separator for next piece of data
                    if (hasPreviousContent) {
                        writer.write(COMMA);
                    }

                    // write coords opening
                    writer.write("\"vertexPositions\":[");
                    writeFloats(coords);
                    // write coords closing
                    writer.write(CLOSE_BRACKET);
                    hasPreviousContent = true;
                }
                if (textureCoordsAvailable) {
                    // write separator for next piece of data
                    if (hasPreviousContent) {
                        writer.write(COMMA);
                    }

                    // write texture coords opening
                    writer.write("\"vertexTextureCoords\":[");
                    writeFloats(textureCoords);
                    // write texture coords closing
                    writer.write(CLOSE_BRACKET);
                    hasPreviousContent = true;
                }
                if (coordsAvailable) {
                    // write separator for next piece of data
                    writer.write(COMMA);

                    // write min corner
                    writer.write(MIN_CORNER_OPEN + chunk.getMinX() + COMMA + chunk.getMinY() + COMMA
                            + chunk.getMinZ() + CLOSE_BRACKET_COMMA);

                    // write max corner
                    writer.write(MAX_CORNER_OPEN + chunk.getMaxX() + COMMA + chunk.getMaxY() + COMMA
                            + chunk.getMaxZ() + CLOSE_BRACKET);
                }
                if (colorsAvailable) {
                    // write separator for next piece of data
                    if (hasPreviousContent) {
                        writer.write(COMMA);
                    }

                    // write colors opening
                    writer.write("\"vertexColors\":[");
                    writeShorts(colors);

                    // write colors closing and color components
                    writer.write(CLOSE_BRACKET_COMMA + COLOR_COMPONENTS_KEY + chunk.getColorComponents());
                    hasPreviousContent = true;
                }
                writeExtraChunkFields(chunk, hasPreviousContent);

                // write chunk closing
                writer.write(CLOSE_BRACE);

                // write chunk separator if more chunks are available
                if (iter.hasNext()) {
                    writer.write(COMMA);
                }

                writer.flush();
            }
            // write array closing
            writer.write(CLOSE_BRACKET_COMMA);
            // write bounding box for all chunks
            // write min corner
            writer.write(MIN_CORNER_OPEN + boundingBox.getMinX() + COMMA + boundingBox.getMinY() + COMMA
                    + boundingBox.getMinZ() + CLOSE_BRACKET_COMMA);

            // write max corner
            writer.write(MAX_CORNER_OPEN + boundingBox.getMaxX() + COMMA + boundingBox.getMaxY() + COMMA
                    + boundingBox.getMaxZ() + CLOSE_BRACKET);

            // write object closing
            writer.write(CLOSE_BRACE);
            writer.flush();

            if (listener != null) {
                listener.onWriteEnd(this);
            }
        } catch (final LoaderException | IOException e) {
            throw e;
        } catch (final Exception e) {
            throw new LoaderException(e);
        } finally {
            if (loaderUsed) {
                // a failure leaves the iterator unfinished, which would keep the loader locked
                loader.abandonLoading();
            }
            locked = false;
        }
    }

    /**
     * Processes texture file. By reading provided texture file that has been
     * created in a temporal location and embedding it into resulting output
     * stream.
     *
     * @param texture     reference to texture that uses texture image
     * @param textureFile file containing texture image. File will usually be
     *                    created in a temporal location.
     * @throws IOException if an I/O error occurs
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) throws IOException {
        if (textureCounter > 0) {
            writer.write(COMMA);
        }
        writer.write("{\"id\":" + texture.getId());
        writer.write(",\"width\":" + texture.getWidth());
        writer.write(",\"height\":" + texture.getHeight());
        if (listener instanceof final MeshWriterJsonListener listener2) {
            if (remoteTextureUrlEnabled) {
                final var remoteUrl = listener2.onRemoteTextureUrlRequested(this, texture, textureFile);
                if (remoteUrl != null) {
                    // add url to json
                    writer.write(",\"remoteUrl\":\"" + remoteUrl + QUOTE);
                }
            }
            if (remoteTextureIdEnabled) {
                final var remoteId = listener2.onRemoteTextureIdRequested(this, texture, textureFile);
                if (remoteId != null) {
                    // add id to json
                    writer.write(",\"remoteId\": \"" + remoteId + QUOTE);
                }
            }

        }
        if (embedTexturesEnabled) {
            writer.write(",\"data\":\"");
            // write texture file data as base64

            // flush to sync writer and stream
            writer.flush();


            try (var textureStream = Files.newInputStream(textureFile.toPath())) {
                final var imageData = new byte[(int) textureFile.length()];

                if (textureStream.read(imageData) > 0) {
                    // convert image byte array into Base64 string
                    final var base64 = Base64.encodeBase64String(imageData).replace("/", "\\/");
                    writer.write(base64);
                    writer.flush();
                }
            }
            writer.write(QUOTE);
        }
        writer.write(CLOSE_BRACE);
        textureCounter++;
    }

    /**
     * Writes material into output JSON file.
     *
     * @param material material to be written.
     * @throws IOException if an I/O error occurs.
     */
    private void writeMaterial(final Material material) throws IOException {
        writer.write("\"material\":{");
        writer.write("\"id\":" + material.getId());
        if (material.isAmbientColorAvailable()) {
            writer.write(",\"ambientColor\":[" + material.getAmbientRedColor() + COMMA
                    + material.getAmbientGreenColor() + COMMA + material.getAmbientBlueColor() + CLOSE_BRACKET);
        }
        if (material.isDiffuseColorAvailable()) {
            writer.write(",\"diffuseColor\":[" + material.getDiffuseRedColor() + COMMA
                    + material.getDiffuseGreenColor() + COMMA + material.getDiffuseBlueColor() + CLOSE_BRACKET);
        }
        if (material.isSpecularColorAvailable()) {
            writer.write(",\"specularColor\":[" + material.getSpecularRedColor() + COMMA
                    + material.getSpecularGreenColor() + COMMA + material.getSpecularBlueColor() + CLOSE_BRACKET);
        }
        if (material.isSpecularCoefficientAvailable()) {
            writer.write(",\"specularCoefficient\":" + material.getSpecularCoefficient());
        }
        writeTextureMap("ambient", material.getAmbientTextureMap());
        writeTextureMap("diffuse", material.getDiffuseTextureMap());
        writeTextureMap("specular", material.getSpecularTextureMap());
        writeTextureMap("alpha", material.getAlphaTextureMap());
        writeTextureMap("bump", material.getBumpTextureMap());
        if (material.isTransparencyAvailable()) {
            writer.write(",\"transparency\":" + material.getTransparency());
        }
        if (material.isIlluminationAvailable()) {
            writer.write(",\"illumination\":\"" + material.getIllumination().name() + QUOTE);
        }
        writePbrMaterial(material);
        writer.write(CLOSE_BRACE);
    }

    /**
     * Writes the physically based properties of a material, only when available.
     *
     * @param material material to be written.
     * @throws IOException if an I/O error occurs.
     */
    private void writePbrMaterial(final Material material) throws IOException {
        final var baseColor = material.getBaseColorToWrite();
        if (baseColor != null) {
            writer.write(",\"baseColor\":[");
            writeFloats(baseColor);
            writer.write(CLOSE_BRACKET);
        }
        if (material.isMetallicFactorAvailable()) {
            writer.write(",\"metallic\":" + finiteFloat(material.getMetallicFactor()));
        }
        if (material.isRoughnessFactorAvailable()) {
            writer.write(",\"roughness\":" + finiteFloat(material.getRoughnessFactor()));
        }
        final var emissiveColor = material.getEmissiveColorToWrite();
        if (emissiveColor != null) {
            writer.write(",\"emissiveColor\":[");
            writeFloats(emissiveColor);
            writer.write(CLOSE_BRACKET);
        }
        if (material.isAlphaModeAvailable()) {
            writer.write(",\"alphaMode\":\"" + material.getAlphaMode().name() + QUOTE);
        }
        if (material.isAlphaCutoffAvailable()) {
            writer.write(",\"alphaCutoff\":" + finiteFloat(material.getAlphaCutoff()));
        }
        if (material.isDoubleSided()) {
            writer.write(",\"doubleSided\":true");
        }
        writeTextureMap("baseColor", material.getBaseColorTextureMap());
        writeTextureMap("metallic", material.getMetallicTextureMap());
        writeTextureMap("roughness", material.getRoughnessTextureMap());
        writeTextureMap("emissive", material.getEmissiveTextureMap());
        writeTextureMap("normal", material.getNormalTextureMap());
        writeTextureMap("occlusion", material.getOcclusionTextureMap());
    }

    /**
     * Writes the id of a texture map and, if its sampling is not the default one, its sampling parameters.
     * Nothing is written when the texture is null.
     *
     * @param prefix  prefix of the JSON keys (e.g. "normal" for "normalTextureId").
     * @param texture texture map, or null.
     * @throws IOException if an I/O error occurs.
     */
    private void writeTextureMap(final String prefix, final Texture texture) throws IOException {
        if (texture == null) {
            return;
        }
        writer.write(COMMA_QUOTE + prefix + "TextureId\":" + texture.getId());
        if (!texture.isSamplingDefault()) {
            writer.write(COMMA_QUOTE + prefix + "TextureSampling\":{\"scale\":[" + finiteFloat(texture.getScaleU())
                    + COMMA + finiteFloat(texture.getScaleV()) + "],\"offset\":[" + finiteFloat(texture.getOffsetU())
                    + COMMA + finiteFloat(texture.getOffsetV()) + "],\"wrap\":[\"" + texture.getWrapModeU().name()
                    + "\",\"" + texture.getWrapModeV().name() + "\"],\"textureCoordinatesSet\":"
                    + texture.getTextureCoordinatesSet() + CLOSE_BRACE);
        }
    }

    /**
     * Writes the fields added after the original format, only when available: name, primitive type, second
     * texture coordinates, float colors, extra vertex attributes and node transformation.
     *
     * @param chunk              chunk being written.
     * @param hasPreviousContent true if the chunk already contains fields.
     * @throws IOException if an I/O error occurs.
     */
    private void writeExtraChunkFields(final DataChunk chunk, final boolean hasPreviousContent)
            throws IOException {
        var hasContent = hasPreviousContent;
        if (chunk.isNameAvailable()) {
            writeFieldStart(hasContent, "name");
            writer.write(JsonText.quote(chunk.getName()));
            hasContent = true;
        }
        // the type is written when readers cannot derive it: points or lines,
        // or triangles without indices (which would otherwise look like points)
        final var primitiveType = chunk.getPrimitiveType();
        final var looksLikePoints = chunk.isVerticesCoordinatesDataAvailable() && !chunk.isIndicesDataAvailable();
        if (chunk.isPrimitiveTypeAvailable()
                && (primitiveType != PrimitiveType.TRIANGLES || looksLikePoints)) {
            writeFieldStart(hasContent, "primitiveType");
            writer.write(QUOTE + primitiveType.name() + QUOTE);
            hasContent = true;
        }
        if (chunk.isSecondTextureCoordinatesDataAvailable()) {
            writeFieldStart(hasContent, "vertexTextureCoords2");
            writer.write(OPEN_BRACKET);
            writeFloats(chunk.getSecondTextureCoordinatesData());
            writer.write(CLOSE_BRACKET);
            hasContent = true;
        }
        if (chunk.isFloatColorDataAvailable()) {
            writeFieldStart(hasContent, "vertexFloatColors");
            writer.write(OPEN_BRACKET);
            writeFloats(chunk.getFloatColorData());
            writer.write(CLOSE_BRACKET);
            if (!chunk.isColorDataAvailable()) {
                writer.write(COMMA + COLOR_COMPONENTS_KEY + chunk.getColorComponents());
            }
            hasContent = true;
        }
        if (chunk.areVertexAttributesAvailable()) {
            writeFieldStart(hasContent, "attributes");
            writeAttributes(chunk);
            hasContent = true;
        }
        if (chunk.isTransformAvailable()) {
            writeFieldStart(hasContent, "transform");
            writeTransform(chunk.getTransform());
        }
    }

    /**
     * Writes the extra vertex attributes of a chunk as an array of objects.
     *
     * @param chunk chunk being written.
     * @throws IOException if an I/O error occurs.
     */
    private void writeAttributes(final DataChunk chunk) throws IOException {
        writer.write(OPEN_BRACKET);
        var first = true;
        for (final var attribute : chunk.getVertexAttributes()) {
            if (!first) {
                writer.write(COMMA);
            }
            first = false;
            writer.write("{\"name\":" + JsonText.quote(attribute.getName()) + ",\"components\":"
                    + attribute.getComponents() + ",\"values\":[");
            writeFloats(attribute.getValues());
            writer.write(CLOSE_BRACKET + CLOSE_BRACE);
        }
        writer.write(CLOSE_BRACKET);
    }

    /**
     * Writes a node transformation as 16 numbers in column-major order.
     *
     * @param transform transformation to be written.
     * @throws IOException if an I/O error occurs.
     */
    private void writeTransform(final ProjectiveTransformation3D transform) throws IOException {
        final var matrix = transform.asMatrix();
        writer.write(OPEN_BRACKET);
        for (var column = 0; column < MATRIX_SIZE; column++) {
            for (var row = 0; row < MATRIX_SIZE; row++) {
                final var value = matrix.getElementAt(row, column);
                writer.write(Double.isInfinite(value) || Double.isNaN(value) ? Double.toString(Double.MAX_VALUE)
                        : Double.toString(value));
                if (column < MATRIX_SIZE - 1 || row < MATRIX_SIZE - 1) {
                    writer.write(COMMA);
                }
            }
        }
        writer.write(CLOSE_BRACKET);
    }

    /**
     * Writes the separator (if needed) and the key of a field.
     *
     * @param hasPreviousContent true if a field precedes this one.
     * @param key                JSON key (plain ASCII, not escaped).
     * @throws IOException if an I/O error occurs.
     */
    private void writeFieldStart(final boolean hasPreviousContent, final String key) throws IOException {
        if (hasPreviousContent) {
            writer.write(COMMA);
        }
        writer.write(QUOTE + key + "\":");
    }

    /**
     * Writes the elements of an array separated by commas. Non-finite values are written as the maximum float.
     *
     * @param values values to be written.
     * @throws IOException if an I/O error occurs.
     */
    private void writeFloats(final float[] values) throws IOException {
        for (var i = 0; i < values.length; i++) {
            writer.write(finiteFloat(values[i]));
            // write separator if more elements in array
            if (i < values.length - 1) {
                writer.write(COMMA);
            }
        }
    }

    /**
     * Writes the elements of an array separated by commas.
     *
     * @param values values to be written.
     * @throws IOException if an I/O error occurs.
     */
    private void writeShorts(final short[] values) throws IOException {
        for (var i = 0; i < values.length; i++) {
            writer.write(Short.toString(values[i]));
            if (i < values.length - 1) {
                writer.write(COMMA);
            }
        }
    }

    /**
     * Writes the elements of an array separated by commas.
     *
     * @param values values to be written.
     * @throws IOException if an I/O error occurs.
     */
    private void writeInts(final int[] values) throws IOException {
        for (var i = 0; i < values.length; i++) {
            writer.write(Integer.toString(values[i]));
            // write separator if more elements in array
            if (i < values.length - 1) {
                writer.write(COMMA);
            }
        }
    }

    /**
     * Converts a float into its JSON text, replacing non-finite values by the maximum float.
     *
     * @param value value to be converted.
     * @return text of the value.
     */
    private static String finiteFloat(final float value) {
        return Float.toString(Float.isInfinite(value) || Float.isNaN(value) ? Float.MAX_VALUE : value);
    }
}
