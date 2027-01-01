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
import com.irurueta.geometry.io.internal.core.BoundingBox;
import com.irurueta.geometry.io.internal.core.GeometryFeatures;
import com.irurueta.geometry.io.internal.core.MaterialColors;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import com.irurueta.geometry.io.internal.json.JsonText;
import com.irurueta.geometry.io.internal.json.JsonV2Writer;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import org.apache.commons.codec.binary.Base64;

/**
 * Reads a 3D object and converts it into JSON format. Textures can optionally be embedded into the resulting
 * file as Base64 data, referenced by a remote URL or by a remote id, depending on the configuration of this writer.
 * <p>
 * Two versions of the format can be written, see {@link #setVersion(int)}. Version 2 (the default) is always written
 * as UTF-8 and holds the shared materials, the counts and the global bounding box at the end of the document, so no
 * temporary file is needed. Version 1 is the original format.
 * <p>
 * Version 2 also stores the scene given with {@link #setScene(Scene)}, with the node, skin, joint palette, influences and
 * morph targets of each chunk. Version 1 cannot hold it: it reports what the scene has as lost and writes the rest pose,
 * with the transformation of the node of each chunk as its transform. Without a scene, none of that is written.
 */
public class JsonWriter extends GeometryWriter {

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
     * Original version of the JSON format.
     */
    public static final int VERSION_1 = 1;

    /**
     * Second version of the JSON format, with shared materials, counts, bounding boxes per chunk and optional
     * base64 arrays.
     */
    public static final int VERSION_2 = 2;

    /**
     * Version written by default.
     */
    public static final int DEFAULT_VERSION = VERSION_2;

    /**
     * Indicates if by default numeric arrays are written as base64 text (version 2 only).
     */
    public static final boolean DEFAULT_BASE64_ARRAYS = false;

    /**
     * Features of a chunk that this format never holds.
     */
    private static final Set<GeometryFeature> LOST_FEATURES = EnumSet.of(GeometryFeature.MATERIAL_NAMES);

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
     * Size of the block of bytes of an image that is encoded each time.
     * It is a multiple of 3, so that only the last block has padding.
     */
    private static final int IMAGE_BLOCK_SIZE = 3 * 4096;

    /**
     * Indicates charset to use in resulting JSON file. When it is null, version 1 uses the default charset of the
     * platform and version 2 always uses UTF-8.
     */
    private Charset charset;

    /**
     * Version of the format to write.
     */
    private int version;

    /**
     * Indicates if numeric arrays are written as base64 text (version 2 only).
     */
    private boolean base64ArraysEnabled;

    /**
     * Writer of version 2 documents, only while version 2 is being written.
     */
    private JsonV2Writer v2Writer;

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
     * @param reader reader to read a 3D file.
     * @param stream stream where trans-coded data will be written to.
     */
    public JsonWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
        charset = null;
        version = DEFAULT_VERSION;
        base64ArraysEnabled = DEFAULT_BASE64_ARRAYS;
        embedTexturesEnabled = DEFAULT_EMBED_TEXTURES;
        remoteTextureUrlEnabled = DEFAULT_USE_REMOTE_TEXTURE_URL;
        remoteTextureIdEnabled = DEFAULT_USE_REMOTE_TEXTURE_ID;
    }

    /**
     * Constructor.
     *
     * @param reader   reader to read a 3D file.
     * @param stream   stream where trans-coded data will be written to.
     * @param listener listener to be notified of progress changes or when
     *                 transcoding process starts or finishes.
     */
    public JsonWriter(final GeometryReader reader, final OutputStream stream, final GeometryWriterListener listener) {
        super(reader, stream, listener);
        charset = null;
        version = DEFAULT_VERSION;
        base64ArraysEnabled = DEFAULT_BASE64_ARRAYS;
        embedTexturesEnabled = DEFAULT_EMBED_TEXTURES;
        remoteTextureUrlEnabled = DEFAULT_USE_REMOTE_TEXTURE_URL;
        remoteTextureIdEnabled = DEFAULT_USE_REMOTE_TEXTURE_ID;
    }

    /**
     * Returns charset to use in resulting JSON file. When it is null (the default), version 1 uses the default
     * charset of the platform and version 2 uses UTF-8.
     *
     * @return charset to use in resulting JSON file, or null.
     */
    public Charset getCharset() {
        return charset;
    }

    /**
     * Sets charset to use in resulting JSON file. When it is null (the default), version 1 uses the default
     * charset of the platform and version 2 uses UTF-8. Version 2 only supports UTF-8: writing it with any other
     * charset fails.
     *
     * @param charset charset to use in resulting JSON file, or null.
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
     * @return true if the default charset will be used (the one of the platform for version 1, UTF-8 for version 2),
     * false otherwise.
     */
    public boolean isDefaultCharsetBeingUsed() {
        return charset == null;
    }

    /**
     * Gets the version of the format to write.
     *
     * @return {@link #VERSION_1} or {@link #VERSION_2}.
     */
    public int getVersion() {
        return version;
    }

    /**
     * Sets the version of the format to write. By default, {@link #DEFAULT_VERSION}.
     *
     * @param version {@link #VERSION_1} or {@link #VERSION_2}.
     * @throws IllegalArgumentException if the version is not supported.
     * @throws LockedException          if this mesh writer is locked processing a file.
     */
    public void setVersion(final int version) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (version != VERSION_1 && version != VERSION_2) {
            throw new IllegalArgumentException("Unsupported version " + version);
        }
        this.version = version;
    }

    /**
     * Indicates if numeric arrays are written as base64 text of little-endian values instead of JSON numbers.
     * It only affects version 2, version 1 ignores it.
     *
     * @return true if arrays are written as base64, false otherwise.
     */
    public boolean isBase64ArraysEnabled() {
        return base64ArraysEnabled;
    }

    /**
     * Specifies whether numeric arrays are written as base64 text of little-endian values instead of JSON numbers.
     * It only affects version 2, version 1 ignores it.
     *
     * @param base64ArraysEnabled true to write arrays as base64, false to write JSON numbers.
     * @throws LockedException if this mesh writer is locked processing a file.
     */
    public void setBase64ArraysEnabled(final boolean base64ArraysEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.base64ArraysEnabled = base64ArraysEnabled;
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
     * Processes input file provided to reader and writes it trans-coded into
     * output stream.
     * <p>
     * This writer and its reader are unlocked when this method ends, also after
     * a failure.
     *
     * @throws GeometryDataException if 3D file reading fails, or version 2 is written with a charset that is not UTF-8.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if mesh writer is not ready because either a
     *                               reader has not been provided or an output stream has not been provided.
     * @throws LockedException       if this mesh writer is locked processing a file.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        runWriting(version == VERSION_2 ? this::writeMeshV2 : this::writeMesh);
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
        // a reference given by the listener replaces the one that a JSON source already has
        var remoteUrl = getSourceRemoteUrl();
        var remoteId = getSourceRemoteId();
        if (listener instanceof final JsonWriterListener listener2) {
            if (remoteTextureUrlEnabled) {
                final var url = listener2.onRemoteTextureUrlRequested(this, texture, textureFile);
                remoteUrl = url != null ? url : remoteUrl;
            }
            if (remoteTextureIdEnabled) {
                final var id = listener2.onRemoteTextureIdRequested(this, texture, textureFile);
                remoteId = id != null ? id : remoteId;
            }
        }
        writeTexture(texture, remoteUrl, remoteId, embedTexturesEnabled ? textureFile : null);
        if (!embedTexturesEnabled && remoteUrl == null && remoteId == null) {
            recordLost(GeometryFeature.TEXTURES);
        }
    }

    /**
     * Writes the reference to a remote texture of a JSON source, with its URL and identifier.
     *
     * @param texture reference to the texture.
     * @param url     remote URL of the texture, or null.
     * @param id      remote identifier of the texture, or null.
     * @return true, as the reference is always written.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    boolean processRemoteTexture(final Texture texture, final String url, final String id) throws IOException {
        writeTexture(texture, url, id, null);
        return true;
    }

    /**
     * {@inheritDoc}
     * <p>
     * Only version 2 of the format stores the scene.
     */
    @Override
    boolean holdsScene() {
        return version == VERSION_2;
    }

    /**
     * Reads the mesh and writes it as JSON version 2. Lost features are reported before each chunk is written.
     * Nothing is written when the charset is not UTF-8.
     *
     * @throws GeometryIOException if reading or writing fails.
     * @throws IOException         if an I/O error occurs.
     * @throws NotReadyException   if the reader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeMeshV2() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        if (charset != null && !StandardCharsets.UTF_8.equals(charset)) {
            throw new GeometryDataException("JSON version 2 is always UTF-8 but the charset is " + charset);
        }

        v2Writer = new JsonV2Writer(stream, base64ArraysEnabled);
        try {
            textureCounter = 0;
            v2Writer.beginTextures();
            final var iter = readChunks();
            writeDeclaredTextures();
            throwPendingLoss();
            setSceneOf(v2Writer);

            v2Writer.beginChunks();
            // indicate that no more textures can follow
            ignoreTextureValidation = true;
            while (iter.hasNext()) {
                final var chunk = iter.next();
                throwPendingLoss();
                for (final var feature : GeometryFeatures.of(chunk)) {
                    if (LOST_FEATURES.contains(feature)) {
                        reportLost(feature);
                    }
                }
                reportLostVertexAnimation(chunk);
                v2Writer.writeChunk(chunk);
            }
            v2Writer.finish();
        } finally {
            v2Writer = null;
        }
    }

    /**
     * Gives the scene, if there is one, to the writer of version 2. It is called after the source has been read, so
     * that its own scene, which its chunks refer to, is available.
     *
     * @param jsonWriter writer of version 2.
     * @throws GeometryDataException if the scene cannot be written.
     */
    private void setSceneOf(final JsonV2Writer jsonWriter) throws GeometryDataException {
        final var scene = getScene();
        if (scene != null) {
            final var sourceScene = reader instanceof final AnimatableReader animatable ? animatable.getScene() : null;
            jsonWriter.setScene(scene, new SceneReferences(scene, sourceScene));
        }
    }

    /**
     * Reads the mesh and writes it as JSON. Lost features are reported before each chunk is written.
     *
     * @throws GeometryIOException if reading or writing fails.
     * @throws IOException         if an I/O error occurs.
     * @throws NotReadyException   if the reader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeMesh() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        if (charset == null) {
            // use default charset
            writer = new BufferedWriter(new OutputStreamWriter(stream, Charset.defaultCharset()));
        } else {
            // use provided charset
            writer = new BufferedWriter(new OutputStreamWriter(stream, charset));
        }

        textureCounter = 0;
        writer.write("{\"textures\":[");
        final var iter = readChunks();
        writeDeclaredTextures();
        throwPendingLoss();

        final var boundingBox = new BoundingBox();

        // write array opening
        writer.write("],\"chunks\":[");
        // indicate that no more textures can follow
        ignoreTextureValidation = true;
        while (iter.hasNext()) {
            final var chunk = iter.next();
            throwPendingLoss();
            for (final var feature : GeometryFeatures.of(chunk)) {
                if (LOST_FEATURES.contains(feature)) {
                    reportLost(feature);
                }
            }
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
    }

    /**
     * Writes a texture into the document, in the version that is being written.
     *
     * @param texture   reference to the texture.
     * @param remoteUrl remote URL of the texture, or null.
     * @param remoteId  remote identifier of the texture, or null.
     * @param image     file with the image to embed as base64, or null if it is not embedded.
     * @throws IOException if an I/O error occurs.
     */
    private void writeTexture(final Texture texture, final String remoteUrl, final String remoteId,
                              final File image) throws IOException {
        if (v2Writer != null) {
            v2Writer.writeTexture(texture, remoteUrl, remoteId, image);
        } else {
            writeTextureV1(texture, remoteUrl, remoteId, image);
        }
        textureCounter++;
    }

    /**
     * Writes a texture into a version 1 document.
     *
     * @param texture   reference to the texture.
     * @param remoteUrl remote URL of the texture, or null.
     * @param remoteId  remote identifier of the texture, or null.
     * @param image     file with the image to embed as base64, or null if it is not embedded.
     * @throws IOException if an I/O error occurs.
     */
    private void writeTextureV1(final Texture texture, final String remoteUrl, final String remoteId,
                                final File image) throws IOException {
        if (textureCounter > 0) {
            writer.write(COMMA);
        }
        writer.write("{\"id\":" + texture.getId());
        writer.write(",\"width\":" + texture.getWidth());
        writer.write(",\"height\":" + texture.getHeight());
        if (remoteUrl != null) {
            writer.write(",\"remoteUrl\":" + JsonText.quote(remoteUrl));
        }
        if (remoteId != null) {
            writer.write(",\"remoteId\": " + JsonText.quote(remoteId));
        }
        if (image != null) {
            writer.write(",\"data\":\"");
            // flush to sync writer and stream
            writer.flush();
            writeImageBase64(image);
            writer.write(QUOTE);
        }
        writer.write(CLOSE_BRACE);
    }

    /**
     * Writes the image of a texture as base64 (escaping slashes), reading it completely and by blocks.
     *
     * @param textureFile file containing the image.
     * @throws IOException if an I/O error occurs.
     */
    private void writeImageBase64(final File textureFile) throws IOException {
        try (InputStream textureStream = Files.newInputStream(textureFile.toPath())) {
            final var block = new byte[IMAGE_BLOCK_SIZE];
            while (true) {
                final var read = textureStream.readNBytes(block, 0, block.length);
                if (read == 0) {
                    break;
                }
                final var base64 = Base64.encodeBase64String(read == block.length ? block
                        : Arrays.copyOf(block, read)).replace("/", "\\/");
                writer.write(base64);
                writer.flush();
                if (read < block.length) {
                    break;
                }
            }
        }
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
            writer.write(",\"ambientColor\":" + colorText(material.getAmbientRedColor(),
                    material.getAmbientGreenColor(), material.getAmbientBlueColor()));
        }
        if (material.isDiffuseColorAvailable()) {
            writer.write(",\"diffuseColor\":" + colorText(material.getDiffuseRedColor(),
                    material.getDiffuseGreenColor(), material.getDiffuseBlueColor()));
        }
        if (material.isSpecularColorAvailable()) {
            writer.write(",\"specularColor\":" + colorText(material.getSpecularRedColor(),
                    material.getSpecularGreenColor(), material.getSpecularBlueColor()));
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
            writer.write(",\"transparency\":" + JsonText.unsignedByte(material.getTransparency()));
        }
        if (material.isIlluminationAvailable()) {
            writer.write(",\"illumination\":\"" + material.getIllumination().name() + QUOTE);
        }
        writePbrMaterial(material);
        writer.write(CLOSE_BRACE);
    }

    /**
     * Gets the text of a colour of a material, limited to 0 to 255.
     *
     * @param red   red component.
     * @param green green component.
     * @param blue  blue component.
     * @return JSON array with the three components.
     */
    private static String colorText(final short red, final short green, final short blue) {
        return OPEN_BRACKET + JsonText.unsignedByte(red) + COMMA + JsonText.unsignedByte(green) + COMMA
                + JsonText.unsignedByte(blue) + CLOSE_BRACKET;
    }

    /**
     * Writes the physically based properties of a material, only when available.
     *
     * @param material material to be written.
     * @throws IOException if an I/O error occurs.
     */
    private void writePbrMaterial(final Material material) throws IOException {
        final var baseColor = MaterialColors.baseColorToWrite(material);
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
        final var emissiveColor = MaterialColors.emissiveColorToWrite(material);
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
