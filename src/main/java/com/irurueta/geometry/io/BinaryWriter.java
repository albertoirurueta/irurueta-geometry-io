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

import com.irurueta.geometry.io.internal.binary.BinaryV3Writer;
import com.irurueta.geometry.io.internal.core.GeometryFeatures;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.EnumSet;

/**
 * Reads a 3D object and converts it into custom binary format.
 * <p>
 * The output is a file, because the header of version 3 is completed at the end of the writing. Version 3 (the default)
 * chooses 16 or 32-bit indices for each chunk, stores materials and textures once and supports both byte orders.
 * Version 2 is kept to write files for old readers, and it fails with a {@link GeometryDataException} when a chunk has
 * more than {@link GeometryReader#MAX_VERTICES_16_BIT_INDICES} vertices, instead of silently truncating its indices.
 * <p>
 * Version 3 also stores the scene given with {@link #setScene(Scene)}, with the node, skin, joint palette, influences and
 * morph targets of each chunk. Version 2 cannot hold it: it reports what the scene has as lost and writes the rest pose, with
 * the transformation of each node applied to its vertices. Without a scene, none of that is written.
 * <p>
 * The file can not be the one that the reader is reading.
 */
public class BinaryWriter extends GeometryWriter {

    /**
     * Version 2 of the binary format, with 16-bit indices and big-endian values.
     */
    public static final byte VERSION_2 = 2;

    /**
     * Version 3 of the binary format.
     */
    public static final byte VERSION_3 = 3;

    /**
     * Version of the binary file written by default.
     */
    public static final byte VERSION = VERSION_3;

    /**
     * Default byte order of version 3.
     */
    public static final EndianType DEFAULT_ENDIAN_TYPE = EndianType.LITTLE_ENDIAN_TYPE;

    /**
     * Default value indicating whether a CRC32 is written for each section of version 3.
     */
    public static final boolean DEFAULT_CHECKSUM_ENABLED = false;

    /**
     * Buffer size to write data into output stream.
     */
    public static final int BUFFER_SIZE = 1024;

    /**
     * Suffix of the messages of the chunks that version 2 cannot hold.
     */
    private static final String WRITE_VERSION_3_HINT = "; write version 3 instead";

    /**
     * Features that version 2 cannot hold.
     */
    private static final EnumSet<GeometryFeature> LOST_IN_VERSION_2 = EnumSet.of(GeometryFeature.MATERIAL_NAMES,
            GeometryFeature.NAMES, GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
            GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.TRANSFORMS, GeometryFeature.PBR_MATERIALS,
            GeometryFeature.TEXTURE_SAMPLING);

    /**
     * Features that version 3 cannot hold.
     */
    private static final EnumSet<GeometryFeature> LOST_IN_VERSION_3 = EnumSet.of(GeometryFeature.MATERIAL_NAMES);

    /**
     * Mask to keep the lowest 8 bits of a value.
     */
    private static final int BYTE_MASK = 0x00ff;

    /**
     * Mask to keep the lowest 16 bits of a value.
     */
    private static final int SHORT_MASK = 0x0000ffff;

    /**
     * Number of color components (red, green, blue) stored for a color.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of integer fields storing sizes in a chunk.
     */
    private static final int SIZE_FIELDS_COUNT = 5;

    /**
     * Number of float values stored for the bounding box (min/max x, y, z) of a chunk.
     */
    private static final int MIN_MAX_VALUES_COUNT = 6;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * File where trans-coded data will be written to.
     */
    private final File file;

    /**
     * Version of the format to write.
     */
    private byte version = VERSION;

    /**
     * Byte order of version 3.
     */
    private EndianType endianType = DEFAULT_ENDIAN_TYPE;

    /**
     * Indicates whether a CRC32 is written for each section of version 3.
     */
    private boolean checksumEnabled = DEFAULT_CHECKSUM_ENABLED;

    /**
     * Stream to write binary data of version 2 to output.
     */
    private DataOutputStream dataStream;

    /**
     * Writer of version 3, while writing.
     */
    private BinaryV3Writer v3Writer;

    /**
     * Constructor.
     *
     * @param reader reader to read a 3D file.
     * @param file   file where trans-coded data will be written to. It is truncated if it exists.
     */
    public BinaryWriter(final GeometryReader reader, final File file) {
        super(reader, null);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param reader   reader to read a 3D file.
     * @param file     file where trans-coded data will be written to. It is truncated if it exists.
     * @param listener listener to be notified of progress changes or when
     *                 transcoding process starts or finishes.
     */
    public BinaryWriter(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, null, listener);
        this.file = file;
    }

    /**
     * Gets the file where trans-coded data will be written to.
     *
     * @return output file.
     */
    public File getFile() {
        return file;
    }

    /**
     * Gets the stream. This writer writes to a file, so it never has a stream.
     *
     * @return always null.
     */
    @Override
    public OutputStream getStream() {
        return null;
    }

    /**
     * Indicates whether this writer has a reader and a file.
     *
     * @return true if ready to write, false otherwise.
     */
    @Override
    public boolean isReady() {
        return reader != null && file != null;
    }

    /**
     * Gets the version of the format to write.
     *
     * @return {@link #VERSION_2} or {@link #VERSION_3}.
     */
    public byte getVersion() {
        return version;
    }

    /**
     * Sets the version of the format to write.
     *
     * @param version {@link #VERSION_2} or {@link #VERSION_3}.
     * @throws LockedException          if this writer is writing.
     * @throws IllegalArgumentException if the version is not supported.
     */
    public void setVersion(final byte version) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (version != VERSION_2 && version != VERSION_3) {
            throw new IllegalArgumentException("Unsupported version " + version);
        }
        this.version = version;
    }

    /**
     * Gets the byte order of version 3. Version 2 ignores it.
     *
     * @return byte order.
     */
    public EndianType getEndianType() {
        return endianType;
    }

    /**
     * Sets the byte order of version 3. Version 2 ignores it.
     *
     * @param endianType byte order.
     * @throws LockedException if this writer is writing.
     */
    public void setEndianType(final EndianType endianType) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.endianType = endianType;
    }

    /**
     * Indicates whether a CRC32 is written for each section of version 3. Version 2 ignores it.
     *
     * @return true if CRC32 is written.
     */
    public boolean isChecksumEnabled() {
        return checksumEnabled;
    }

    /**
     * Sets whether a CRC32 is written for each section of version 3. Version 2 ignores it.
     *
     * @param checksumEnabled true to write CRC32.
     * @throws LockedException if this writer is writing.
     */
    public void setChecksumEnabled(final boolean checksumEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.checksumEnabled = checksumEnabled;
    }

    /**
     * Processes input file provided to reader and writes it trans-coded into
     * the output file.
     * <p>
     * If writing fails, the file is left incomplete, and readers reject it.
     * The reader is unlocked when this method ends, so it can be configured and
     * used again also after a failure.
     *
     * @throws GeometryDataException if 3D file reading fails, or a chunk cannot be stored in the version to write.
     * @throws IOException           if an I/O error occurs, or the output file is the file read by the reader.
     * @throws NotReadyException     if mesh writer is not ready because either a
     *                               reader has not been provided or an output file has not been provided.
     * @throws LockedException       if this mesh writer is locked processing a file.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {

        checkCanWrite();
        if (isReaderFile(file)) {
            throw new IOException("The output file is the file read by the reader");
        }

        try {
            runWriting(() -> {
                if (version == VERSION_2) {
                    writeVersion2();
                } else {
                    writeVersion3();
                }
            });
        } finally {
            dataStream = null;
            v3Writer = null;
        }
    }

    /**
     * Processes texture file. By reading provided texture file that has been
     * created in a temporal location and embedding it into resulting output
     * file.
     *
     * @param texture     reference to texture that uses texture image.
     * @param textureFile file containing texture image. File will usually be
     *                    created in a temporal location.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) throws IOException {
        if (!textureFile.exists()) {
            recordLost(GeometryFeature.TEXTURES);
            return;
        }

        if (v3Writer != null) {
            v3Writer.writeTexture(texture.getId(), texture.getWidth(), texture.getHeight(), textureFile);
            return;
        }

        processTextureFileVersion2(texture, textureFile);
    }

    /**
     * {@inheritDoc}
     * <p>
     * Only version 3 of the format stores the scene.
     */
    @Override
    boolean holdsScene() {
        return version == VERSION_3;
    }

    /**
     * Reports the features of a chunk that the version to write cannot hold.
     *
     * @param chunk chunk about to be written.
     * @throws LostDataException if this writer is strict and a feature is lost.
     * @throws IOException       if a remote texture could not be written.
     */
    private void reportLostFeatures(final DataChunk chunk) throws LostDataException, IOException {
        throwPendingLoss();
        reportLostVertexAnimation(chunk);
        final var lossy = version == VERSION_2 ? LOST_IN_VERSION_2 : LOST_IN_VERSION_3;
        for (final var feature : GeometryFeatures.of(chunk)) {
            if (lossy.contains(feature)) {
                reportLost(feature);
            }
        }
    }

    /**
     * Writes version 3.
     *
     * @throws GeometryIOException if reading or writing a chunk fails, or the reader is locked.
     * @throws IOException        if an I/O error occurs.
     * @throws NotReadyException  if the reader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeVersion3() throws GeometryIOException, IOException, NotReadyException,
            NotAvailableException {
        final var order = endianType == EndianType.BIG_ENDIAN_TYPE ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        try (var writer = new BinaryV3Writer(file, order, checksumEnabled)) {
            v3Writer = writer;

            final var iter = readChunks();
            writeDeclaredTextures();
            setSceneOf(writer);

            while (iter.hasNext()) {
                final var chunk = iter.next();
                if (listener != null) {
                    listener.onChunkAvailable(this, chunk);
                }

                // so that no more textures are written
                ignoreTextureValidation = true;

                reportLostFeatures(chunk);

                writer.writeChunk(chunk);
            }

            writer.finish();
        }
    }

    /**
     * Gives the writer of version 3 the scene to be stored, if there is one. It must be called once the source has been
     * read, so that its own scene, which its chunks refer to, is available.
     *
     * @param writer writer of version 3.
     */
    private void setSceneOf(final BinaryV3Writer writer) {
        final var scene = getScene();
        if (scene != null) {
            final var sourceScene = reader instanceof final AnimatableReader animatable ? animatable.getScene() : null;
            writer.setScene(scene, new SceneReferences(scene, sourceScene));
        }
    }

    /**
     * Writes version 2.
     *
     * @throws GeometryIOException if reading fails, a chunk does not fit in version 2, or the reader is locked.
     * @throws IOException        if an I/O error occurs.
     * @throws NotReadyException  if the reader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeVersion2() throws GeometryIOException, IOException, NotReadyException,
            NotAvailableException {
        try (var output = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file.toPath())))) {
            dataStream = output;

            // write version
            dataStream.writeByte(VERSION_2);

            final var iter = readChunks();
            writeDeclaredTextures();

            // cannot rely on ignoreTextureValidation, which is already set when chunks are simplified
            var texturesEnded = false;
            while (iter.hasNext()) {
                final var next = iter.next();
                if (listener != null) {
                    listener.onChunkAvailable(this, next);
                }

                // version 2 has no node transformations, so the rest pose of a scene is written with placed vertices
                final var chunk = getScene() != null ? next.withTransformApplied() : next;

                final var coords = chunk.getVerticesCoordinatesData();
                final var colors = chunk.getColorData();
                final var indices = chunk.getIndicesData();
                final var textureCoords = chunk.getTextureCoordinatesData();
                final var normals = chunk.getNormalsData();
                final var colorComponents = chunk.getColorComponents();

                reportLostFeatures(chunk);

                checkFitsVersion2(chunk.getPrimitiveType(), coords, indices);

                final var coordsAvailable = coords != null;
                final var colorsAvailable = colors != null && colors.length > 0;
                final var indicesAvailable = indices != null;
                final var textureCoordsAvailable = textureCoords != null;
                final var normalsAvailable = normals != null;

                // compute size of material in bytes
                final var material = chunk.getMaterial();
                // boolean indicating availability
                // of material
                var materialSizeInBytes = 1;

                if (material != null) {
                    // material id (int)
                    materialSizeInBytes += Integer.BYTES;
                    // ambient color (RGB) -> 3 bytes

                    //boolean indicating availability
                    materialSizeInBytes += 1;
                    if (material.isAmbientColorAvailable()) {
                        // RGB components
                        materialSizeInBytes += RGB_COMPONENTS;
                    }

                    // diffuse color

                    // boolean indicating availability
                    materialSizeInBytes += 1;
                    if (material.isDiffuseColorAvailable()) {
                        // RGB components
                        materialSizeInBytes += RGB_COMPONENTS;
                    }

                    // specular color

                    // boolean indicating availability
                    materialSizeInBytes += 1;
                    if (material.isSpecularColorAvailable()) {
                        // RGB components
                        materialSizeInBytes += RGB_COMPONENTS;
                    }

                    // specular coefficient (float)

                    // boolean indicating availability
                    materialSizeInBytes += 1;
                    if (material.isSpecularCoefficientAvailable()) {
                        materialSizeInBytes += Float.BYTES;
                    }

                    // ambient texture map

                    // boolean indicating availability
                    materialSizeInBytes += 1;
                    if (material.isAmbientTextureMapAvailable()) {
                        // id of texture (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture width (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture height (int)
                        materialSizeInBytes += Integer.BYTES;
                    }

                    // diffuse texture map

                    // boolean indicating availability
                    materialSizeInBytes += 1;
                    if (material.isDiffuseTextureMapAvailable()) {
                        // id of texture (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture width (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture height (int)
                        materialSizeInBytes += Integer.BYTES;
                    }

                    // specular texture map

                    // boolean indicating availability
                    materialSizeInBytes += 1;
                    if (material.isSpecularTextureMapAvailable()) {
                        // id of texture (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture width (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture height (int)
                        materialSizeInBytes += Integer.BYTES;
                    }

                    // alpha texture map

                    // boolean indicating availability
                    materialSizeInBytes += 1;
                    if (material.isAlphaTextureMapAvailable()) {
                        // id of texture (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture width (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture height (int)
                        materialSizeInBytes += Integer.BYTES;
                    }

                    // bump texture map

                    // boolean indicating availability
                    materialSizeInBytes += 1;
                    if (material.isBumpTextureMapAvailable()) {
                        // id of texture (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture width (int)
                        materialSizeInBytes += Integer.BYTES;
                        // texture height (int)
                        materialSizeInBytes += Integer.BYTES;
                    }

                    // transparency

                    // availability
                    materialSizeInBytes += 1;
                    if (material.isTransparencyAvailable()) {
                        // one byte 0-255 of
                        // transparency
                        materialSizeInBytes += 1;
                    }

                    // enum of illumination(int)
                    // boolean containing availability
                    materialSizeInBytes += 1;
                    if (material.isIlluminationAvailable()) {
                        materialSizeInBytes += Integer.BYTES;
                    }
                }

                // compute size of chunk data in bytes
                var coordsSizeInBytes = 0;
                var colorsSizeInBytes = 0;
                var indicesSizeInBytes = 0;
                var textureCoordsSizeInBytes = 0;
                var normalsSizeInBytes = 0;

                if (coordsAvailable) {
                    coordsSizeInBytes = coords.length * Float.BYTES;
                }
                if (colorsAvailable) {
                    colorsSizeInBytes = colors.length;
                }
                if (indicesAvailable) {
                    indicesSizeInBytes = indices.length * Short.BYTES;
                }
                if (textureCoordsAvailable) {
                    textureCoordsSizeInBytes = textureCoords.length * Float.BYTES;
                }
                if (normalsAvailable) {
                    normalsSizeInBytes = normals.length * Float.BYTES;
                }

                var chunkSize = materialSizeInBytes + coordsSizeInBytes + colorsSizeInBytes + indicesSizeInBytes
                        + textureCoordsSizeInBytes + normalsSizeInBytes
                        + SIZE_FIELDS_COUNT * Integer.BYTES
                        + MIN_MAX_VALUES_COUNT * Float.BYTES;
                if (colorsAvailable) {
                    // bytes for number of color components
                    chunkSize += Integer.BYTES;
                }

                // indicate that no more textures follow
                if (!texturesEnded) {
                    // byte below is written only once after all textures and
                    // before all vertex data
                    dataStream.writeBoolean(false);

                    // so that no more textures are
                    // written into stream
                    ignoreTextureValidation = true;
                    texturesEnded = true;
                }

                // write total chunk size
                dataStream.writeInt(chunkSize);

                // indicate material availability
                dataStream.writeBoolean(material != null);
                if (material != null) {
                    // material id
                    dataStream.writeInt(material.getId());

                    // ambient color
                    dataStream.writeBoolean(material.isAmbientColorAvailable());
                    if (material.isAmbientColorAvailable()) {
                        var b = (byte) (material.getAmbientRedColor() & BYTE_MASK);
                        dataStream.writeByte(b);
                        b = (byte) (material.getAmbientGreenColor() & BYTE_MASK);
                        dataStream.writeByte(b);
                        b = (byte) (material.getAmbientBlueColor() & BYTE_MASK);
                        dataStream.writeByte(b);
                    }

                    // diffuse color
                    dataStream.writeBoolean(material.isDiffuseColorAvailable());
                    if (material.isDiffuseColorAvailable()) {
                        var b = (byte) (material.getDiffuseRedColor() & BYTE_MASK);
                        dataStream.writeByte(b);
                        b = (byte) (material.getDiffuseGreenColor() & BYTE_MASK);
                        dataStream.writeByte(b);
                        b = (byte) (material.getDiffuseBlueColor() & BYTE_MASK);
                        dataStream.writeByte(b);
                    }

                    // specular color
                    dataStream.writeBoolean(material.isSpecularColorAvailable());
                    if (material.isSpecularColorAvailable()) {
                        var b = (byte) (material.getSpecularRedColor() & BYTE_MASK);
                        dataStream.writeByte(b);
                        b = (byte) (material.getSpecularGreenColor() & BYTE_MASK);
                        dataStream.writeByte(b);
                        b = (byte) (material.getSpecularBlueColor() & BYTE_MASK);
                        dataStream.writeByte(b);
                    }

                    // specular coefficient (float)
                    dataStream.writeBoolean(material.isSpecularCoefficientAvailable());
                    if (material.isSpecularCoefficientAvailable()) {
                        dataStream.writeFloat(material.getSpecularCoefficient());
                    }

                    // ambient texture map
                    dataStream.writeBoolean(material.isAmbientTextureMapAvailable());
                    if (material.isAmbientTextureMapAvailable()) {
                        final var tex = material.getAmbientTextureMap();
                        // texture id
                        dataStream.writeInt(tex.getId());
                        // texture width
                        dataStream.writeInt(tex.getWidth());
                        // texture height
                        dataStream.writeInt(tex.getHeight());
                    }

                    // diffuse texture map
                    dataStream.writeBoolean(material.isDiffuseTextureMapAvailable());
                    if (material.isDiffuseTextureMapAvailable()) {
                        final var tex = material.getDiffuseTextureMap();
                        // texture id
                        dataStream.writeInt(tex.getId());
                        // texture width
                        dataStream.writeInt(tex.getWidth());
                        // texture height
                        dataStream.writeInt(tex.getHeight());
                    }

                    // specular texture map
                    dataStream.writeBoolean(material.isSpecularTextureMapAvailable());
                    if (material.isSpecularTextureMapAvailable()) {
                        final var tex = material.getSpecularTextureMap();
                        // texture id
                        dataStream.writeInt(tex.getId());
                        // texture width
                        dataStream.writeInt(tex.getWidth());
                        // texture height
                        dataStream.writeInt(tex.getHeight());
                    }

                    // alpha texture map
                    dataStream.writeBoolean(material.isAlphaTextureMapAvailable());
                    if (material.isAlphaTextureMapAvailable()) {
                        final var tex = material.getAlphaTextureMap();
                        // texture id
                        dataStream.writeInt(tex.getId());
                        // texture width
                        dataStream.writeInt(tex.getWidth());
                        // texture height
                        dataStream.writeInt(tex.getHeight());
                    }

                    // bump texture map
                    dataStream.writeBoolean(material.isBumpTextureMapAvailable());
                    if (material.isBumpTextureMapAvailable()) {
                        final var tex = material.getBumpTextureMap();
                        // texture id
                        dataStream.writeInt(tex.getId());
                        // texture width
                        dataStream.writeInt(tex.getWidth());
                        // texture height
                        dataStream.writeInt(tex.getHeight());
                    }

                    dataStream.writeBoolean(material.isTransparencyAvailable());
                    if (material.isTransparencyAvailable()) {
                        final var b = (byte) (material.getTransparency() & BYTE_MASK);
                        dataStream.writeByte(b);
                    }

                    dataStream.writeBoolean(material.isIlluminationAvailable());
                    if (material.isIlluminationAvailable()) {
                        dataStream.writeInt(material.getIllumination().value());
                    }
                }

                // write coords size
                dataStream.writeInt(coordsSizeInBytes);
                // write coords
                if (coordsAvailable) {
                    for (final var coord : coords) {
                        dataStream.writeFloat(coord);
                    }
                }

                // write colors size
                dataStream.writeInt(colorsSizeInBytes);
                // write colors
                if (colorsAvailable) {
                    var i = 0;
                    while (i < colors.length) {
                        final var b = (byte) (colors[i] & BYTE_MASK);
                        dataStream.writeByte(b);
                        i++;
                    }
                    dataStream.writeInt(colorComponents);
                }

                // write indices size
                dataStream.writeInt(indicesSizeInBytes);
                // write indices
                if (indicesAvailable) {
                    for (final var index : indices) {
                        final var s = (short) (index & SHORT_MASK);
                        dataStream.writeShort(s);
                    }
                }

                // write texture coords
                dataStream.writeInt(textureCoordsSizeInBytes);
                // write texture coords
                if (textureCoordsAvailable) {
                    for (final var textureCoord : textureCoords) {
                        dataStream.writeFloat(textureCoord);
                    }
                }

                // write normals
                dataStream.writeInt(normalsSizeInBytes);
                // write normals
                if (normalsAvailable) {
                    for (final var normal : normals) {
                        dataStream.writeFloat(normal);
                    }
                }

                // write min/max x, y, z
                dataStream.writeFloat(chunk.getMinX());
                dataStream.writeFloat(chunk.getMinY());
                dataStream.writeFloat(chunk.getMinZ());

                dataStream.writeFloat(chunk.getMaxX());
                dataStream.writeFloat(chunk.getMaxY());
                dataStream.writeFloat(chunk.getMaxZ());

                dataStream.flush();
            }
        }
    }

    /**
     * Checks that a chunk can be stored in version 2: 16-bit indices, and either indexed triangles or non-indexed
     * points. A chunk without coordinates and indices is accepted.
     *
     * @param type    primitive type of the chunk.
     * @param coords  coordinates of the chunk, or null.
     * @param indices indices of the chunk, or null.
     * @throws GeometryDataException if the chunk has primitives that version 2 cannot hold, more vertices than 16-bit
     *                         indices can address, or an index does not fit in 16 bits.
     */
    private static void checkFitsVersion2(final PrimitiveType type, final float[] coords, final int[] indices)
            throws GeometryDataException {
        if ((coords != null || indices != null)
                && !(type == PrimitiveType.TRIANGLES && indices != null
                || type == PrimitiveType.POINTS && indices == null)) {
            throw new GeometryDataException("Binary version 2 only stores indexed triangles or non-indexed points, not "
                    + type + (indices != null ? " with indices" : " without indices") + WRITE_VERSION_3_HINT);
        }
        if (coords != null && coords.length / XYZ > GeometryReader.MAX_VERTICES_16_BIT_INDICES) {
            throw new GeometryDataException("Binary version 2 stores indices in 16 bits, so a chunk cannot have "
                    + "more than "
                    + GeometryReader.MAX_VERTICES_16_BIT_INDICES + " vertices; write version 3 instead");
        }
        if (indices != null) {
            for (final var index : indices) {
                if (index < 0 || index > GeometryReader.MAX_VERTICES_16_BIT_INDICES) {
                    throw new GeometryDataException("Binary version 2 stores indices in 16 bits, so an index cannot "
                            + "exceed " + GeometryReader.MAX_VERTICES_16_BIT_INDICES + WRITE_VERSION_3_HINT);
                }
            }
        }
    }

    /**
     * Writes a texture of version 2.
     *
     * @param texture     reference to texture that uses texture image.
     * @param textureFile file containing texture image.
     * @throws IOException if an I/O error occurs.
     */
    private void processTextureFileVersion2(final Texture texture, final File textureFile) throws IOException {
        if (!textureFile.exists()) {
            return;
        }

        // write boolean to true indicating that a texture follows
        dataStream.writeBoolean(true);

        // write int containing texture id
        final var textureId = texture.getId();
        dataStream.writeInt(textureId);

        // write int containing image width
        final var width = texture.getWidth();
        dataStream.writeInt(width);

        // write int containing image height
        final var height = texture.getHeight();
        dataStream.writeInt(height);

        // write length of texture file in bytes
        final var length = textureFile.length();
        dataStream.writeLong(length);

        // write file data
        try (var textureStream = Files.newInputStream(textureFile.toPath())) {
            final var buffer = new byte[BUFFER_SIZE];
            int n;
            while ((n = textureStream.read(buffer)) > 0) {
                dataStream.write(buffer, 0, n);
            }
            dataStream.flush();
        }
    }
}
