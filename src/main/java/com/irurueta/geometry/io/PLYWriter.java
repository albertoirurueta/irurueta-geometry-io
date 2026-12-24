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
package com.irurueta.geometry.io;

import com.irurueta.geometry.io.internal.binary.BinaryV3Writer;
import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.GeometryFeatures;
import com.irurueta.geometry.io.internal.core.GeometryOutput;
import com.irurueta.geometry.io.internal.core.TextureOutput;
import com.irurueta.geometry.io.internal.core.WriterHooks;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writes a mesh as a PLY file, either to a file or to a stream. The mesh is read once from the loader and can be stored
 * as binary (little or big endian) or ASCII.
 * <p>
 * The PLY file stores a single list of vertices, followed by faces and edges that refer to them, while a loader returns
 * the mesh in chunks. To keep memory bounded by the size of a chunk, the mesh is staged in a temporary binary (version
 * 3) file made of the data that PLY can hold, and then read back to write each element. The temporary file needs about
 * the same free disk space as the mesh and is deleted when writing ends, also after a failure.
 * <p>
 * Positions, normals, colors (with alpha if any chunk has it), texture coordinates, extra vertex attributes, triangles,
 * lines (as edges) and points are written, with the transform of each chunk applied. The image of a texture is
 * referenced by a {@code comment TextureFile} line of the header and, when writing to a file, it is copied next to the
 * output. A face refers to its texture through the property {@code texnumber} when there are several textures, or when
 * only some of the faces have a texture (-1 for the faces without it).
 * Features that PLY cannot hold are reported through {@link #getLostFeatures()} (see {@link GeometryWriter}).
 * <p>
 * Chunks that lack a property that other chunks have get 0 in normals, texture coordinates and attributes, and 255 in
 * colors.
 */
public class PLYWriter extends GeometryWriter {

    /**
     * Default storage mode.
     */
    public static final PLYStorageMode DEFAULT_STORAGE_MODE = PLYStorageMode.PLY_LITTLE_ENDIAN;

    /**
     * Default names of the properties holding texture coordinates.
     */
    public static final PLYTextureCoordinateNames DEFAULT_TEXTURE_COORDINATE_NAMES = PLYTextureCoordinateNames.U_V;

    /**
     * Default value of the option to copy the image of textures next to the output file.
     */
    public static final boolean DEFAULT_TEXTURE_COPY_ENABLED = true;

    /**
     * Features that PLY never holds.
     */
    private static final Set<GeometryFeature> LOST_FEATURES = EnumSet.of(GeometryFeature.SECOND_TEXTURE_COORDINATES,
            GeometryFeature.FLOAT_COLORS, GeometryFeature.NAMES, GeometryFeature.MATERIALS,
            GeometryFeature.MATERIAL_NAMES, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURE_SAMPLING);

    /**
     * Largest number of vertices that PLY indices can refer to (32-bit unsigned integers).
     */
    private static final long MAX_VERTICES = 0xffffffffL;

    /**
     * Prefix of the temporary file.
     */
    private static final String TEMPORARY_PREFIX = "ply-staging-";

    /**
     * Suffix of the temporary file.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Prefix of the temporary files of the images of a 3MF package.
     */
    private static final String TEXTURE_PREFIX = "ply-texture-";

    /**
     * Prefix added to the name of attributes that a loader would interpret as something else.
     */
    private static final String ATTRIBUTE_PREFIX = "attribute_";

    /**
     * Name of the properties of the position.
     */
    private static final String[] POSITION_NAMES = {"x", "y", "z"};

    /**
     * Name of the properties of the normal.
     */
    private static final String[] NORMAL_NAMES = {"nx", "ny", "nz"};

    /**
     * Name of the properties of the color.
     */
    private static final String[] COLOR_NAMES = {"red", "green", "blue"};

    /**
     * Prefix of the properties of diffuse colors.
     */
    private static final String DIFFUSE_PREFIX = "diffuse_";

    /**
     * Name of the property of the alpha component.
     */
    private static final String ALPHA_NAME = "alpha";

    /**
     * Names of vertex properties that loaders interpret.
     */
    private static final Set<String> RESERVED_NAMES = reservedNames();

    /**
     * Type of the properties holding real numbers.
     */
    private static final String FLOAT_TYPE = "float";

    /**
     * Type of the properties holding color components.
     */
    private static final String UCHAR_TYPE = "uchar";

    /**
     * Type of the indices of vertices that fit a signed integer.
     */
    private static final String INT_TYPE = "int";

    /**
     * Type of the indices of vertices that need an unsigned integer.
     */
    private static final String UINT_TYPE = "uint";

    /**
     * Keyword that starts the declaration of a property.
     */
    private static final String PROPERTY = "property ";

    /**
     * Keyword that starts the declaration of an element.
     */
    private static final String ELEMENT = "element ";

    /**
     * Line break of the header and of ASCII data.
     */
    private static final char LINE_BREAK = '\n';

    /**
     * Name of the property that holds the number of the texture of a face.
     */
    private static final String TEXNUMBER = "texnumber";

    /**
     * Separator between a name and the position of a component.
     */
    private static final String SEPARATOR = "_";

    /**
     * Number of values of a position or a normal.
     */
    private static final int XYZ = 3;

    /**
     * Number of values of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE = 3;

    /**
     * Number of vertices of an edge.
     */
    private static final int EDGE = 2;

    /**
     * Number of color components that include alpha.
     */
    private static final int COLOR_COMPONENTS_WITH_ALPHA = 4;

    /**
     * Number of color components of a color without alpha.
     */
    private static final int RGB = 3;

    /**
     * Color component of a color that is not stored.
     */
    private static final int OPAQUE = 255;

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * Number of texture of a chunk without texture.
     */
    private static final int NO_TEXTURE = -1;

    /**
     * Size of the buffer used to encode data.
     */
    private static final int BUFFER_SIZE = 64 * 1024;

    /**
     * Largest size of a binary record of a face or an edge.
     */
    private static final int MAX_ELEMENT_RECORD = 32;

    /**
     * Length of the text buffer of ASCII data that triggers a write.
     */
    private static final int TEXT_FLUSH_LENGTH = 32 * 1024;

    /**
     * File where the mesh is written, or null when it is written to a stream.
     */
    private final File file;

    /**
     * Storage mode of the file.
     */
    private PLYStorageMode storageMode = DEFAULT_STORAGE_MODE;

    /**
     * Names of the properties of texture coordinates.
     */
    private PLYTextureCoordinateNames textureCoordinateNames = DEFAULT_TEXTURE_COORDINATE_NAMES;

    /**
     * Indicates if images of textures are copied next to the output file.
     */
    private boolean textureCopyEnabled = DEFAULT_TEXTURE_COPY_ENABLED;

    /**
     * Folder of the temporary file, or null to use the default one.
     */
    private File temporaryFolder;

    /**
     * Temporary files of the images of a 3MF package.
     */
    private final List<File> temporaryTextures = new ArrayList<>();

    /**
     * Decides the names of textures during a writing.
     */
    private TextureOutput textureOutput;

    /**
     * Indicates if images are being copied during a writing.
     */
    private boolean copyingTextures;

    /**
     * Constructor to write into a file.
     *
     * @param reader loader to load a 3D file.
     * @param file   file where the PLY is written. The images of textures are copied to its folder.
     */
    public PLYWriter(final GeometryReader reader, final File file) {
        super(reader, null);
        this.file = file;
    }

    /**
     * Constructor to write into a file.
     *
     * @param reader   loader to load a 3D file.
     * @param file     file where the PLY is written. The images of textures are copied to its folder.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public PLYWriter(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, null, listener);
        this.file = file;
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed. Images of textures are not written.
     *
     * @param reader loader to load a 3D file.
     * @param stream stream where the PLY is written.
     */
    public PLYWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
        file = null;
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed. Images of textures are not written.
     *
     * @param reader   loader to load a 3D file.
     * @param stream   stream where the PLY is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public PLYWriter(final GeometryReader reader, final OutputStream stream, final GeometryWriterListener listener) {
        super(reader, stream, listener);
        file = null;
    }

    /**
     * Gets the file where the mesh is written.
     *
     * @return output file, or null if the mesh is written to a stream.
     */
    public File getFile() {
        return file;
    }

    /**
     * Indicates if this writer is ready because a loader and an output have been provided.
     *
     * @return true if ready, false otherwise.
     */
    @Override
    public boolean isReady() {
        return reader != null && (file != null || stream != null);
    }

    /**
     * Gets the storage mode of the PLY file.
     *
     * @return storage mode, {@link #DEFAULT_STORAGE_MODE} by default.
     */
    public PLYStorageMode getStorageMode() {
        return storageMode;
    }

    /**
     * Sets the storage mode of the PLY file.
     *
     * @param storageMode storage mode.
     * @throws LockedException          if this writer is locked because it is processing a file.
     * @throws IllegalArgumentException if the storage mode is null.
     */
    public void setStorageMode(final PLYStorageMode storageMode) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (storageMode == null) {
            throw new IllegalArgumentException("storageMode is required");
        }
        this.storageMode = storageMode;
    }

    /**
     * Gets the names of the properties that hold texture coordinates.
     *
     * @return names of texture coordinates, {@link #DEFAULT_TEXTURE_COORDINATE_NAMES} by default.
     */
    public PLYTextureCoordinateNames getTextureCoordinateNames() {
        return textureCoordinateNames;
    }

    /**
     * Sets the names of the properties that hold texture coordinates.
     *
     * @param textureCoordinateNames names of texture coordinates.
     * @throws LockedException          if this writer is locked because it is processing a file.
     * @throws IllegalArgumentException if the names are null.
     */
    public void setTextureCoordinateNames(final PLYTextureCoordinateNames textureCoordinateNames)
            throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (textureCoordinateNames == null) {
            throw new IllegalArgumentException("textureCoordinateNames is required");
        }
        this.textureCoordinateNames = textureCoordinateNames;
    }

    /**
     * Indicates if the images of textures are copied next to the output file. It is only used when writing to a file,
     * and when it is false the original names of the images are only referenced.
     *
     * @return true (default) to copy images, false to reference them.
     */
    public boolean isTextureCopyEnabled() {
        return textureCopyEnabled;
    }

    /**
     * Sets whether the images of textures are copied next to the output file.
     *
     * @param textureCopyEnabled true to copy images, false to reference them by their original names.
     * @throws LockedException if this writer is locked because it is processing a file.
     */
    public void setTextureCopyEnabled(final boolean textureCopyEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.textureCopyEnabled = textureCopyEnabled;
    }

    /**
     * Gets the folder of the temporary file that stages the mesh.
     *
     * @return temporary folder, or null (default) to use the folder of the output file or, when writing to a stream,
     * the temporary folder of the system.
     */
    public File getTemporaryFolder() {
        return temporaryFolder;
    }

    /**
     * Sets the folder of the temporary file that stages the mesh, which needs about the size of the mesh.
     *
     * @param temporaryFolder temporary folder, or null to use the folder of the output file or, when writing to a
     *                        stream, the temporary folder of the system.
     * @throws LockedException if this writer is locked because it is processing a file.
     */
    public void setTemporaryFolder(final File temporaryFolder) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.temporaryFolder = temporaryFolder;
    }

    /**
     * Loads the mesh and writes it as a PLY file.
     *
     * @throws GeometryDataException if loading fails, the mesh cannot be written (more than 2^32 - 1 vertices) or a
     *                               lost feature is found and this writer is strict.
     * @throws IOException           if an I/O error occurs, or the output file is the file read by the loader.
     * @throws NotReadyException     if a loader or an output has not been provided.
     * @throws LockedException       if this writer is locked processing a file.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        checkCanWrite();
        if (file != null && isReaderFile(file)) {
            throw new IOException("The output file is the file read by the loader");
        }

        try {
            runWriting(this::writeMesh);
        } finally {
            textureOutput = null;
            copyingTextures = false;
            WriterHooks.deleteTemporaryTextures(temporaryTextures);
        }
    }

    /**
     * Registers the image of a texture so that it is copied next to the output file, if copying is enabled.
     *
     * @param texture     reference to texture.
     * @param textureFile file containing the image.
     * @throws IOException if the image cannot be copied.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) throws IOException {
        if (copyingTextures && textureFile.exists()) {
            textureOutput.register(texture, textureFile);
        }
    }

    /**
     * Finds the image of a texture in the folder of the source file when copying images and there is no listener.
     *
     * @param texture texture to be found.
     * @return file containing the image, or null if it is not available or images are not copied.
     */
    @Override
    File defaultTextureFile(final Texture texture) {
        return file != null && textureCopyEnabled ? findSourceImage(texture) : null;
    }

    /**
     * Gets a temporary file for an image of a 3MF package when there is no listener, so that it is copied next to the
     * mesh. It is deleted once the mesh has been written. The images embedded in other formats are not kept.
     *
     * @return temporary file, or null if images are not copied.
     */
    @Override
    File defaultReceivedTextureFile() {
        return reader instanceof ThreeMFReader && file != null && textureCopyEnabled
                ? WriterHooks.temporaryTexture(TEXTURE_PREFIX, TEMPORARY_SUFFIX, null, temporaryTextures) : null;
    }

    /**
     * Gets the material library of an OBJ file from the folder of the source file when there is no listener.
     *
     * @param sourceReader OBJ loader requesting the material library.
     * @param path         path of the material library as found in the OBJ file.
     * @return material loader, or null if the library does not exist.
     */
    @Override
    OBJMaterialReader defaultMaterialReader(final OBJReader sourceReader, final String path) {
        try {
            return new OBJMaterialReader(WriterHooks.resolveMaterialLibrary(sourceReader.file, path),
                    (MaterialReaderListener) getInternalListeners());
        } catch (final IOException ex) {
            return null;
        }
    }

    /**
     * Indicates that textures are referenced by name even when their image is not available.
     *
     * @return always true.
     */
    @Override
    boolean keepsTextureNames() {
        return true;
    }

    /**
     * Loads the mesh into the temporary file and writes the PLY file from it.
     *
     * @throws GeometryIOException   if loading or writing fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeMesh() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        copyingTextures = file != null && textureCopyEnabled;
        textureOutput = copyingTextures ? new TextureOutput(file.getAbsoluteFile().getParentFile())
                : new TextureOutput(name -> null);

        final var staged = createTemporaryFile();
        try {
            final var summary = stage(staged);
            if (copyingTextures) {
                textureOutput.deleteUnused(new HashSet<>(summary.textureNames));
            }
            final var output = file != null ? new GeometryOutput(file) : new GeometryOutput(stream);
            try (var out = output.open()) {
                writeFile(out, staged, summary);
            }
        } finally {
            Files.deleteIfExists(staged.toPath());
        }
    }

    /**
     * Creates the temporary file.
     *
     * @return created file.
     * @throws IOException if the file cannot be created.
     */
    private File createTemporaryFile() throws IOException {
        final File folder;
        if (temporaryFolder != null) {
            folder = temporaryFolder;
        } else if (file != null) {
            folder = file.getAbsoluteFile().getParentFile();
        } else {
            folder = null;
        }
        return File.createTempFile(TEMPORARY_PREFIX, TEMPORARY_SUFFIX, folder);
    }

    /**
     * First step: reports lost features, applies transforms and stores what PLY holds in the temporary file.
     *
     * @param staged temporary file.
     * @return totals and properties found.
     * @throws GeometryIOException   if loading fails or a feature is lost in strict mode.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private Summary stage(final File staged) throws GeometryIOException, IOException, NotReadyException,
            NotAvailableException {
        final var summary = new Summary();
        try (var writer = new BinaryV3Writer(staged, ByteOrder.LITTLE_ENDIAN, false)) {
            final var iter = reader.read();
            writeDeclaredTextures();

            while (iter.hasNext()) {
                final var chunk = iter.next();
                if (listener != null) {
                    listener.onChunkAvailable(this, chunk);
                }

                // so that no more textures are written
                ignoreTextureValidation = true;

                throwPendingLoss();
                final var vertexCount = ChunkChecks.check(chunk);
                final var textureNumber = reportLostFeatures(chunk, summary);
                if (vertexCount > 0) {
                    final var applied = chunk.withTransformApplied();
                    summary.add(applied, vertexCount);
                    summary.untexturedFaces |= textureNumber == NO_TEXTURE
                            && applied.getPrimitiveType() == PrimitiveType.TRIANGLES;
                    summary.untexturedPoints |= textureNumber == NO_TEXTURE
                            && applied.getPrimitiveType() == PrimitiveType.POINTS;
                    if (summary.vertexCount > MAX_VERTICES) {
                        throw new GeometryDataException("PLY files cannot have more than " + MAX_VERTICES
                                + " vertices");
                    }
                    writer.writeChunk(reduce(applied, textureNumber));
                }
            }

            writer.finish();
        }

        if (summary.pointVertexCount > 0 && (summary.triangleCount > 0 || summary.edgeCount > 0)) {
            reportLost(GeometryFeature.POINTS);
        }
        if (summary.hasPointsWithDifferentTextures()) {
            // points cannot refer to a texture, and loaders give the first one to all of them
            summary.textureNames.clear();
            reportLost(GeometryFeature.TEXTURES);
        }
        return summary;
    }

    /**
     * Reports the features of a chunk that PLY cannot hold, and finds the texture of the chunk.
     *
     * @param chunk   chunk to be inspected.
     * @param summary summary where textures are registered.
     * @return number of the texture of the chunk, or {@link #NO_TEXTURE} if it has none.
     * @throws LostDataException if a feature is lost in strict mode.
     */
    private int reportLostFeatures(final DataChunk chunk, final Summary summary) throws LostDataException {
        for (final var feature : GeometryFeatures.of(chunk)) {
            if (LOST_FEATURES.contains(feature)) {
                reportLost(feature);
            }
        }

        final var material = chunk.getMaterial();
        if (material == null) {
            return NO_TEXTURE;
        }

        final var primary = material.getDiffuseTextureMap() != null ? material.getDiffuseTextureMap()
                : material.getBaseColorTextureMap();
        var count = 0;
        for (final var texture : new Texture[]{
                material.getAmbientTextureMap(), material.getDiffuseTextureMap(), material.getSpecularTextureMap(),
                material.getAlphaTextureMap(), material.getBumpTextureMap(), material.getBaseColorTextureMap(),
                material.getMetallicTextureMap(), material.getRoughnessTextureMap(),
                material.getEmissiveTextureMap(), material.getNormalTextureMap(), material.getOcclusionTextureMap()}) {
            if (texture != null) {
                count++;
            }
        }
        if (count > (primary != null ? 1 : 0)) {
            reportLost(GeometryFeature.TEXTURES);
        }
        if (primary == null) {
            return NO_TEXTURE;
        }
        if (chunk.getPrimitiveType() == PrimitiveType.LINES) {
            // edges cannot refer to a texture
            reportLost(GeometryFeature.TEXTURES);
            return NO_TEXTURE;
        }

        final var name = textureOutput.nameOf(primary);
        if (name == null) {
            reportLost(GeometryFeature.TEXTURES);
            return NO_TEXTURE;
        }
        return summary.textureNumberOf(name);
    }

    /**
     * Gets a chunk made only of the data that PLY holds, whose name is the number of its texture.
     *
     * @param chunk         chunk with its transform applied.
     * @param textureNumber number of the texture of the chunk.
     * @return reduced chunk, which shares the arrays of the chunk.
     */
    private static DataChunk reduce(final DataChunk chunk, final int textureNumber) {
        final var result = new DataChunk();
        result.setVerticesCoordinatesData(chunk.getVerticesCoordinatesData());
        result.setNormalsData(chunk.getNormalsData());
        result.setTextureCoordinatesData(chunk.getTextureCoordinatesData());
        result.setColorComponents(chunk.getColorComponents());
        result.setColorData(chunk.getColorData());
        result.setIndicesData(chunk.getIndicesData());
        result.setPrimitiveType(chunk.getPrimitiveType());
        for (final var attribute : chunk.getVertexAttributes()) {
            result.addVertexAttribute(attribute);
        }
        result.setMinX(chunk.getMinX());
        result.setMinY(chunk.getMinY());
        result.setMinZ(chunk.getMinZ());
        result.setMaxX(chunk.getMaxX());
        result.setMaxY(chunk.getMaxY());
        result.setMaxZ(chunk.getMaxZ());
        result.setName(Integer.toString(textureNumber));
        return result;
    }

    /**
     * Second step: writes the header, and then vertices, faces and edges read from the temporary file.
     *
     * @param out     output.
     * @param staged  temporary file.
     * @param summary totals and properties found.
     * @throws GeometryIOException   if reading the temporary file fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeFile(final OutputStream out, final File staged, final Summary summary)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        final var layout = new Layout(summary, textureCoordinateNames);
        out.write(layout.header(storageMode, summary).getBytes(StandardCharsets.UTF_8));

        final var sink = new Sink(out, storageMode);
        writeVertices(staged, layout, sink);
        if (summary.triangleCount > 0) {
            writeFaces(staged, summary, sink);
        }
        if (summary.edgeCount > 0) {
            writeEdges(staged, sink);
        }
        sink.flush();
    }

    /**
     * Opens the temporary file.
     *
     * @param staged temporary file.
     * @return loader of the temporary file.
     * @throws IOException     if the file cannot be opened.
     * @throws LockedException never, as the loader is new.
     */
    private static BinaryReader openStaged(final File staged) throws IOException, LockedException {
        final var result = new BinaryReader(staged);
        result.setMaxVerticesInChunk(GeometryReader.UNLIMITED_VERTICES);
        return result;
    }

    /**
     * Writes the vertex element.
     *
     * @param staged temporary file.
     * @param layout layout of the vertices.
     * @param sink   destination of the data.
     * @throws GeometryIOException   if reading the temporary file fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private static void writeVertices(final File staged, final Layout layout, final Sink sink)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        try (var stagedReader = openStaged(staged)) {
            final var iter = stagedReader.read();
            while (iter.hasNext()) {
                layout.writeVertices(iter.next(), sink);
            }
        }
    }

    /**
     * Writes the face element.
     *
     * @param staged  temporary file.
     * @param summary totals and properties found.
     * @param sink    destination of the data.
     * @throws GeometryIOException   if reading the temporary file fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private static void writeFaces(final File staged, final Summary summary, final Sink sink)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        final var withTexture = summary.needsTextureNumbers();
        var offset = 0L;
        try (var stagedReader = openStaged(staged)) {
            final var iter = stagedReader.read();
            while (iter.hasNext()) {
                final var chunk = iter.next();
                final var vertexCount = vertexCountOf(chunk);
                if (chunk.getPrimitiveType() == PrimitiveType.TRIANGLES) {
                    final var indices = chunk.getIndicesData();
                    final var count = (indices != null ? indices.length : vertexCount) / TRIANGLE;
                    final var texture = textureNumberOf(chunk);
                    for (var i = 0; i < count; i++) {
                        sink.beginRecord(MAX_ELEMENT_RECORD);
                        sink.ucharValue(TRIANGLE);
                        for (var k = 0; k < TRIANGLE; k++) {
                            final var position = i * TRIANGLE + k;
                            sink.indexValue(offset + (indices != null ? indices[position] : position));
                        }
                        if (withTexture) {
                            sink.intValue(texture);
                        }
                        sink.endRecord();
                    }
                }
                offset += vertexCount;
            }
        }
    }

    /**
     * Writes the edge element.
     *
     * @param staged temporary file.
     * @param sink   destination of the data.
     * @throws GeometryIOException   if reading the temporary file fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private static void writeEdges(final File staged, final Sink sink)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        var offset = 0L;
        try (var stagedReader = openStaged(staged)) {
            final var iter = stagedReader.read();
            while (iter.hasNext()) {
                final var chunk = iter.next();
                final var vertexCount = vertexCountOf(chunk);
                if (chunk.getPrimitiveType() == PrimitiveType.LINES) {
                    final var indices = chunk.getIndicesData();
                    final var count = (indices != null ? indices.length : vertexCount) / EDGE;
                    for (var i = 0; i < count; i++) {
                        sink.beginRecord(MAX_ELEMENT_RECORD);
                        for (var k = 0; k < EDGE; k++) {
                            final var position = i * EDGE + k;
                            sink.indexValue(offset + (indices != null ? indices[position] : position));
                        }
                        sink.endRecord();
                    }
                }
                offset += vertexCount;
            }
        }
    }

    /**
     * Gets the names of vertex properties that loaders interpret: positions, normals, colors, diffuse colors and any
     * name of texture coordinates.
     *
     * @return reserved names.
     */
    private static Set<String> reservedNames() {
        final var result = new HashSet<String>();
        result.addAll(Arrays.asList(POSITION_NAMES));
        result.addAll(Arrays.asList(NORMAL_NAMES));
        result.addAll(Arrays.asList(COLOR_NAMES));
        result.add(ALPHA_NAME);
        for (final var name : COLOR_NAMES) {
            result.add(DIFFUSE_PREFIX + name);
        }
        for (final var names : PLYTextureCoordinateNames.values()) {
            result.add(names.getHorizontalName());
            result.add(names.getVerticalName());
        }
        return Set.copyOf(result);
    }

    /**
     * Gets the number of vertices of a chunk read from the temporary file.
     *
     * @param chunk chunk.
     * @return number of vertices.
     */
    private static int vertexCountOf(final DataChunk chunk) {
        final var coords = chunk.getVerticesCoordinatesData();
        return coords != null ? coords.length / XYZ : 0;
    }

    /**
     * Gets the number of the texture of a chunk read from the temporary file, which is stored as its name.
     *
     * @param chunk chunk.
     * @return number of the texture, or {@link #NO_TEXTURE}.
     */
    private static int textureNumberOf(final DataChunk chunk) {
        return chunk.isNameAvailable() ? Integer.parseInt(chunk.getName()) : NO_TEXTURE;
    }

    /**
     * Totals and properties found while staging the mesh.
     */
    private static final class Summary {

        /**
         * Number of vertices.
         */
        private long vertexCount;

        /**
         * Number of vertices of chunks of points.
         */
        private long pointVertexCount;

        /**
         * Number of triangles.
         */
        private long triangleCount;

        /**
         * Number of edges.
         */
        private long edgeCount;

        /**
         * True if any chunk has normals.
         */
        private boolean normals;

        /**
         * True if any chunk has colors.
         */
        private boolean colors;

        /**
         * True if any chunk has colors with alpha.
         */
        private boolean alpha;

        /**
         * True if any chunk has texture coordinates.
         */
        private boolean textureCoordinates;

        /**
         * Number of components of each extra attribute, by name, in order of appearance.
         */
        private final Map<String, Integer> attributes = new LinkedHashMap<>();

        /**
         * Names of textures, in order of appearance.
         */
        private final List<String> textureNames = new ArrayList<>();

        /**
         * True if any chunk of triangles has no texture.
         */
        private boolean untexturedFaces;

        /**
         * True if any chunk of points has no texture.
         */
        private boolean untexturedPoints;

        /**
         * Adds the data of a chunk.
         *
         * @param chunk       chunk with its transform applied.
         * @param chunkVertices number of vertices of the chunk.
         */
        void add(final DataChunk chunk, final int chunkVertices) {
            vertexCount += chunkVertices;
            final var indices = chunk.getIndicesData();
            final var length = indices != null ? indices.length : chunkVertices;
            switch (chunk.getPrimitiveType()) {
                case POINTS -> pointVertexCount += chunkVertices;
                case LINES -> edgeCount += length / EDGE;
                default -> triangleCount += length / TRIANGLE;
            }
            normals |= chunk.isNormalsDataAvailable();
            colors |= chunk.isColorDataAvailable();
            alpha |= chunk.isColorDataAvailable() && chunk.getColorComponents() >= COLOR_COMPONENTS_WITH_ALPHA;
            textureCoordinates |= chunk.isTextureCoordinatesDataAvailable();
            for (final var attribute : chunk.getVertexAttributes()) {
                attributes.merge(attribute.getName(), attribute.getComponents(), Math::max);
            }
        }

        /**
         * Indicates whether faces need the number of their texture: loaders give the only texture of a file to the
         * faces without number.
         *
         * @return true if there are several textures, or one that some faces do not have.
         */
        boolean needsTextureNumbers() {
            return textureNames.size() > 1 || !textureNames.isEmpty() && untexturedFaces;
        }

        /**
         * Indicates whether the mesh is a point cloud whose points do not share one texture.
         *
         * @return true if there are only points, and they have several textures or only some of them have one.
         */
        boolean hasPointsWithDifferentTextures() {
            return pointVertexCount > 0 && triangleCount == 0 && edgeCount == 0
                    && (textureNames.size() > 1 || !textureNames.isEmpty() && untexturedPoints);
        }

        /**
         * Gets the number of a texture, registering it if it is new.
         *
         * @param name name of the texture.
         * @return number of the texture.
         */
        int textureNumberOf(final String name) {
            var index = textureNames.indexOf(name);
            if (index < 0) {
                index = textureNames.size();
                textureNames.add(name);
            }
            return index;
        }
    }

    /**
     * Properties of the vertices, and how to write them.
     */
    private static final class Layout {

        /**
         * Totals and properties found.
         */
        private final Summary summary;

        /**
         * Names of the properties of texture coordinates.
         */
        private final PLYTextureCoordinateNames textureNames;

        /**
         * Original names of the extra attributes.
         */
        private final List<String> attributeNames = new ArrayList<>();

        /**
         * Number of components of the extra attributes.
         */
        private final List<Integer> attributeComponents = new ArrayList<>();

        /**
         * Names of the properties of the components of extra attributes, in order.
         */
        private final List<String> attributeProperties = new ArrayList<>();

        /**
         * Constructor.
         *
         * @param summary totals and properties found.
         * @param names   names of the properties of texture coordinates.
         */
        Layout(final Summary summary, final PLYTextureCoordinateNames names) {
            this.summary = summary;
            textureNames = names;

            final var used = new HashSet<String>(RESERVED_NAMES);
            for (final var entry : summary.attributes.entrySet()) {
                attributeNames.add(entry.getKey());
                attributeComponents.add(entry.getValue());
                final var base = baseName(entry.getKey());
                for (var i = 0; i < entry.getValue(); i++) {
                    final var wanted = entry.getValue() == 1 ? base : base + SEPARATOR + i;
                    var name = wanted;
                    var suffix = 0;
                    while (!used.add(name)) {
                        suffix++;
                        name = wanted + SEPARATOR + suffix;
                    }
                    attributeProperties.add(name);
                }
            }
        }

        /**
         * Gets the header of the file.
         *
         * @param mode    storage mode.
         * @param totals  totals found.
         * @return header text.
         */
        String header(final PLYStorageMode mode, final Summary totals) {
            final var builder = new StringBuilder("ply\nformat ");
            final var format = switch (mode) {
                case PLY_ASCII -> "ascii";
                case PLY_BIG_ENDIAN -> "binary_big_endian";
                case PLY_LITTLE_ENDIAN -> "binary_little_endian";
            };
            builder.append(format).append(" 1.0\n");
            for (final var name : totals.textureNames) {
                builder.append("comment TextureFile ").append(name).append(LINE_BREAK);
            }

            builder.append(ELEMENT).append("vertex ").append(totals.vertexCount).append(LINE_BREAK);
            addProperties(builder, FLOAT_TYPE, POSITION_NAMES);
            if (summary.normals) {
                addProperties(builder, FLOAT_TYPE, NORMAL_NAMES);
            }
            if (summary.colors) {
                addProperties(builder, UCHAR_TYPE, COLOR_NAMES);
            }
            if (summary.alpha) {
                addProperties(builder, UCHAR_TYPE, ALPHA_NAME);
            }
            if (summary.textureCoordinates) {
                addProperties(builder, FLOAT_TYPE, textureNames.getHorizontalName(), textureNames.getVerticalName());
            }
            addProperties(builder, FLOAT_TYPE, attributeProperties.toArray(new String[0]));

            final var indexType = totals.vertexCount > Integer.MAX_VALUE ? UINT_TYPE : INT_TYPE;
            if (totals.triangleCount > 0) {
                builder.append(ELEMENT).append("face ").append(totals.triangleCount).append(LINE_BREAK);
                builder.append(PROPERTY).append("list uchar ").append(indexType).append(" vertex_indices")
                        .append(LINE_BREAK);
                if (totals.needsTextureNumbers()) {
                    addProperties(builder, INT_TYPE, TEXNUMBER);
                }
            }
            if (totals.edgeCount > 0) {
                builder.append(ELEMENT).append("edge ").append(totals.edgeCount).append(LINE_BREAK);
                addProperties(builder, indexType, "vertex1", "vertex2");
            }
            return builder.append("end_header\n").toString();
        }

        /**
         * Writes the vertices of a chunk.
         *
         * @param chunk chunk read from the temporary file.
         * @param sink  destination of the data.
         * @throws IOException if an I/O error occurs.
         */
        void writeVertices(final DataChunk chunk, final Sink sink) throws IOException {
            final var coords = chunk.getVerticesCoordinatesData();
            if (coords == null) {
                return;
            }
            final var normals = chunk.getNormalsData();
            final var colors = chunk.getColorData();
            final var textureCoords = chunk.getTextureCoordinatesData();
            final var components = chunk.getColorComponents();
            final var count = coords.length / XYZ;
            final var attributeValues = new float[attributeNames.size()][];
            final var attributeSizes = new int[attributeNames.size()];
            for (var i = 0; i < attributeValues.length; i++) {
                final var attribute = chunk.getVertexAttribute(attributeNames.get(i));
                attributeValues[i] = attribute != null ? attribute.getValues() : null;
                attributeSizes[i] = attribute != null ? attribute.getComponents() : 0;
            }
            final var recordSize = (attributeProperties.size() + XYZ + XYZ + UV) * Float.BYTES + COLOR_NAMES.length + 1;

            for (var v = 0; v < count; v++) {
                sink.beginRecord(recordSize);
                for (var k = 0; k < XYZ; k++) {
                    sink.floatValue(coords[v * XYZ + k]);
                }
                if (summary.normals) {
                    for (var k = 0; k < XYZ; k++) {
                        sink.floatValue(normals != null ? normals[v * XYZ + k] : 0.0f);
                    }
                }
                if (summary.colors) {
                    writeColor(colors, components, v, sink);
                }
                if (summary.textureCoordinates) {
                    for (var k = 0; k < UV; k++) {
                        sink.floatValue(textureCoords != null ? textureCoords[v * UV + k] : 0.0f);
                    }
                }
                for (var i = 0; i < attributeValues.length; i++) {
                    for (var k = 0; k < attributeComponents.get(i); k++) {
                        sink.floatValue(attributeValues[i] != null && k < attributeSizes[i]
                                ? attributeValues[i][v * attributeSizes[i] + k] : 0.0f);
                    }
                }
                sink.endRecord();
            }
        }

        /**
         * Writes the color of a vertex.
         *
         * @param colors     colors of the chunk, or null.
         * @param components number of components of the colors.
         * @param vertex     index of the vertex.
         * @param sink       destination of the data.
         * @throws IOException if an I/O error occurs.
         */
        private void writeColor(final short[] colors, final int components, final int vertex, final Sink sink)
                throws IOException {
            final var base = vertex * components;
            final var gray = components < RGB;
            for (var k = 0; k < RGB; k++) {
                final var index = gray ? 0 : k;
                sink.ucharValue(colors != null ? colors[base + index] & BYTE_MASK : OPAQUE);
            }
            if (summary.alpha) {
                final var hasAlpha = colors != null && components >= COLOR_COMPONENTS_WITH_ALPHA;
                sink.ucharValue(hasAlpha ? colors[base + RGB] & BYTE_MASK : OPAQUE);
            }
        }

        /**
         * Adds scalar properties of a type to a header.
         *
         * @param builder header being built.
         * @param type    type of the properties.
         * @param names   names of the properties.
         */
        private static void addProperties(final StringBuilder builder, final String type, final String... names) {
            for (final var name : names) {
                builder.append(PROPERTY).append(type).append(' ').append(name).append(LINE_BREAK);
            }
        }

        /**
         * Gets the base name of the properties of an attribute: whitespace becomes underscore, and names that loaders
         * interpret get a prefix.
         *
         * @param name name of the attribute.
         * @return base name of the properties.
         */
        private static String baseName(final String name) {
            final var builder = new StringBuilder(name.length());
            for (var i = 0; i < name.length(); i++) {
                final var c = name.charAt(i);
                builder.append(Character.isWhitespace(c) || Character.isISOControl(c) ? '_' : c);
            }
            final var result = builder.toString();
            return RESERVED_NAMES.contains(result) ? ATTRIBUTE_PREFIX + result : result;
        }
    }

    /**
     * Encodes values as binary or ASCII and writes them to an output through a buffer, so that there is no write for
     * each value.
     */
    private static final class Sink {

        /**
         * Output.
         */
        private final OutputStream out;

        /**
         * True to write text.
         */
        private final boolean ascii;

        /**
         * Buffer of binary data, or null for ASCII.
         */
        private final ByteBuffer buffer;

        /**
         * Buffer of ASCII data.
         */
        private final StringBuilder text = new StringBuilder();

        /**
         * True if the next ASCII value is the first of its record.
         */
        private boolean first = true;

        /**
         * Constructor.
         *
         * @param out  output.
         * @param mode storage mode.
         */
        Sink(final OutputStream out, final PLYStorageMode mode) {
            this.out = out;
            ascii = mode == PLYStorageMode.PLY_ASCII;
            buffer = ascii ? null : ByteBuffer.allocate(BUFFER_SIZE)
                    .order(mode == PLYStorageMode.PLY_BIG_ENDIAN ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        }

        /**
         * Starts a record, making room for it in the buffer.
         *
         * @param maxBytes largest size in bytes that the record can have in binary mode.
         * @throws IOException if the buffer cannot be written.
         */
        void beginRecord(final int maxBytes) throws IOException {
            if (!ascii && buffer.remaining() < maxBytes) {
                flush();
            }
            first = true;
        }

        /**
         * Ends a record.
         *
         * @throws IOException if the buffer cannot be written.
         */
        void endRecord() throws IOException {
            if (ascii) {
                text.append(LINE_BREAK);
                if (text.length() > TEXT_FLUSH_LENGTH) {
                    flush();
                }
            }
        }

        /**
         * Adds a real number.
         *
         * @param value value to add.
         */
        void floatValue(final float value) {
            if (ascii) {
                separate();
                text.append(value);
            } else {
                buffer.putFloat(value);
            }
        }

        /**
         * Adds an unsigned byte.
         *
         * @param value value to add, from 0 to 255.
         */
        void ucharValue(final int value) {
            if (ascii) {
                separate();
                text.append(value);
            } else {
                buffer.put((byte) value);
            }
        }

        /**
         * Adds a signed 32-bit integer.
         *
         * @param value value to add.
         */
        void intValue(final int value) {
            if (ascii) {
                separate();
                text.append(value);
            } else {
                buffer.putInt(value);
            }
        }

        /**
         * Adds the index of a vertex, which can be unsigned 32-bit.
         *
         * @param value value to add.
         */
        void indexValue(final long value) {
            if (ascii) {
                separate();
                text.append(value);
            } else {
                buffer.putInt((int) value);
            }
        }

        /**
         * Writes pending data to the output.
         *
         * @throws IOException if the output cannot be written.
         */
        void flush() throws IOException {
            if (ascii) {
                out.write(text.toString().getBytes(StandardCharsets.US_ASCII));
                text.setLength(0);
            } else {
                out.write(buffer.array(), 0, buffer.position());
                buffer.clear();
            }
        }

        /**
         * Adds the space between ASCII values.
         */
        private void separate() {
            if (first) {
                first = false;
            } else {
                text.append(' ');
            }
        }
    }
}
