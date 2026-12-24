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

import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.GeometryFeatures;
import com.irurueta.geometry.io.internal.core.GeometryOutput;
import com.irurueta.geometry.io.internal.core.TextureOutput;
import com.irurueta.geometry.io.internal.core.WriterHooks;
import com.irurueta.geometry.io.internal.obj.OBJMaterialWriter;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/**
 * Writes the meshes provided by a loader as a Wavefront OBJ file.
 * <p>
 * Each chunk is written as: <code>g</code> (when the name changes; a bare <code>g</code> for a chunk without name),
 * <code>v</code>, <code>vt</code> and <code>vn</code> lines, <code>usemtl</code> (when the material changes) and
 * the <code>f</code>, <code>l</code> or <code>p</code> lines. Indices are 1-based and offset by the vertices,
 * texture coordinates and normals written by the previous chunks, so they are global to the file. Transforms of the
 * chunks are applied to the written coordinates and normals (on a copy, the chunks are not modified).
 * <p>
 * Materials are written to a material library (MTL), referenced by a single <code>mtllib</code> statement that is
 * written just before the first <code>usemtl</code>, so a mesh without materials refers to no library. Images of the
 * textures are copied next to the OBJ file, or given to the listener, unless
 * {@link #setTextureCopyEnabled(boolean)} is disabled.
 * <p>
 * The writer supports two kinds of output:
 * <ul>
 *     <li>A file, where the library and the textures are written to the folder of the OBJ file.</li>
 *     <li>A stream, where the library and the textures are written to the streams provided by a
 *     {@link OBJWriterListener}. Without such listener the library is not written (materials are reported as
 *     lost) and textures are only referenced by name. The writer closes the streams that the listener gives.</li>
 * </ul>
 * Without a listener, the material library and the images of the source are searched in the folder of the source
 * file.
 * <p>
 * Features that OBJ cannot hold are reported through {@link #getLostFeatures()} and, when
 * {@link #isStrict()}, make the writing fail with {@link LostDataException}. Vertex colors are an extension of
 * the format (<code>v x y z r g b</code>) and are only written when {@link #isVertexColorsEnabled()}; otherwise
 * they are reported as lost.
 * <p>
 * Memory used does not depend on the size of the mesh: chunks are written one by one.
 */
public class OBJWriter extends GeometryWriter {

    /**
     * Default value of {@link #isVertexColorsEnabled()}.
     */
    public static final boolean DEFAULT_VERTEX_COLORS_ENABLED = false;

    /**
     * Default value of {@link #isTextureCopyEnabled()}.
     */
    public static final boolean DEFAULT_TEXTURE_COPY_ENABLED = true;

    /**
     * Name of the material library when writing to a stream, unless set otherwise.
     */
    public static final String DEFAULT_STREAM_LIBRARY_NAME = "materials.mtl";

    /**
     * Extension of the material libraries.
     */
    private static final String LIBRARY_EXTENSION = ".mtl";

    /**
     * Prefix of the temporary files of the images of a 3MF package.
     */
    private static final String TEXTURE_PREFIX = "obj-texture-";

    /**
     * Suffix of the temporary files.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Features that OBJ never holds.
     */
    private static final EnumSet<GeometryFeature> ALWAYS_LOST = EnumSet.of(GeometryFeature.SECOND_TEXTURE_COORDINATES,
            GeometryFeature.FLOAT_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES);

    /**
     * Features of the materials that are lost when there is no material library.
     */
    private static final EnumSet<GeometryFeature> LOST_WITHOUT_LIBRARY = EnumSet.of(GeometryFeature.MATERIALS,
            GeometryFeature.MATERIAL_NAMES, GeometryFeature.TEXTURES);

    /**
     * Size of the buffer used to encode text.
     */
    private static final int TEXT_BUFFER_SIZE = 64 * 1024;

    /**
     * Number of distinct values of a color component.
     */
    private static final int COLOR_VALUES = 256;

    /**
     * Largest value of a color component.
     */
    private static final int MAX_COLOR = COLOR_VALUES - 1;

    /**
     * Number of color components that make an RGB color.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of coordinates of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Number of coordinates of a vertex or normal.
     */
    private static final int XYZ = 3;

    /**
     * Base of the decimal numbers.
     */
    private static final int DECIMAL = 10;

    /**
     * Text of each color value as a float between 0 and 1, which reads back as the same value.
     */
    private static final String[] COLOR_TEXTS = buildColorTexts();

    /**
     * File where the OBJ is written, or null when writing to a stream.
     */
    private final File file;

    /**
     * Indicates whether vertex colors are written.
     */
    private boolean vertexColorsEnabled = DEFAULT_VERTEX_COLORS_ENABLED;

    /**
     * Indicates whether images of textures are copied to the output.
     */
    private boolean textureCopyEnabled = DEFAULT_TEXTURE_COPY_ENABLED;

    /**
     * Name of the material library, or null to use the default one.
     */
    private String materialLibraryName;

    /**
     * Material libraries of the source mesh, found while writing.
     */
    private final List<File> sourceLibraries = new ArrayList<>();

    /**
     * Temporary files of the images of a 3MF package.
     */
    private final List<File> temporaryTextures = new ArrayList<>();

    /**
     * Writes images of textures, only while writing.
     */
    private TextureOutput textureOutput;

    /**
     * Collects the materials, only while writing.
     */
    private OBJMaterialWriter materialWriter;

    /**
     * Texture being copied, only while writing.
     */
    private Texture currentTexture;

    /**
     * Stream of the image being copied, only while writing to a stream.
     */
    private OutputStream textureStream;

    /**
     * Stream of the material library, only while writing to a stream.
     */
    private OutputStream libraryStream;

    /**
     * Indicates whether the availability of the material library has been decided.
     */
    private boolean libraryDecided;

    /**
     * Indicates whether there is an output for the material library.
     */
    private boolean libraryAvailable;

    /**
     * Constructor.
     *
     * @param reader loader of the mesh to be written.
     * @param file   file where the OBJ is written. The material library and the textures are written to its folder.
     */
    public OBJWriter(final GeometryReader reader, final File file) {
        super(reader, null);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param reader   loader of the mesh to be written.
     * @param file     file where the OBJ is written. The material library and the textures are written to its folder.
     * @param listener listener notified of the writing process.
     */
    public OBJWriter(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, null, listener);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param reader loader of the mesh to be written.
     * @param stream stream where the OBJ is written. It is flushed but not closed.
     */
    public OBJWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
        this.file = null;
    }

    /**
     * Constructor.
     *
     * @param reader   loader of the mesh to be written.
     * @param stream   stream where the OBJ is written. It is flushed but not closed.
     * @param listener listener notified of the writing process. To write the material library and the textures it
     *                 must be an {@link OBJWriterListener}.
     */
    public OBJWriter(final GeometryReader reader, final OutputStream stream, final GeometryWriterListener listener) {
        super(reader, stream, listener);
        this.file = null;
    }

    /**
     * Gets the file where the OBJ is written.
     *
     * @return file, or null when writing to a stream.
     */
    public File getFile() {
        return file;
    }

    /**
     * Indicates whether this writer is ready to write.
     *
     * @return true if there is a loader and an output.
     */
    @Override
    public boolean isReady() {
        return reader != null && (file != null || stream != null);
    }

    /**
     * Indicates whether vertex colors are written as <code>v x y z r g b</code>, a non-standard extension of OBJ.
     * When disabled, vertex colors are reported as lost.
     *
     * @return true if enabled, false by default.
     */
    public boolean isVertexColorsEnabled() {
        return vertexColorsEnabled;
    }

    /**
     * Sets whether vertex colors are written.
     *
     * @param vertexColorsEnabled true to write vertex colors.
     * @throws LockedException if this writer is locked.
     */
    public void setVertexColorsEnabled(final boolean vertexColorsEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.vertexColorsEnabled = vertexColorsEnabled;
    }

    /**
     * Indicates whether images of textures are copied to the output. When disabled, materials only reference the
     * original names of the images.
     *
     * @return true if images are copied, true by default.
     */
    public boolean isTextureCopyEnabled() {
        return textureCopyEnabled;
    }

    /**
     * Sets whether images of textures are copied to the output.
     *
     * @param textureCopyEnabled true to copy the images.
     * @throws LockedException if this writer is locked.
     */
    public void setTextureCopyEnabled(final boolean textureCopyEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.textureCopyEnabled = textureCopyEnabled;
    }

    /**
     * Gets the name of the material library, as written by the <code>mtllib</code> statement.
     *
     * @return name set, or the default one: the name of the OBJ file with the extension <code>.mtl</code> when
     * writing to a file, and {@link #DEFAULT_STREAM_LIBRARY_NAME} when writing to a stream.
     */
    public String getMaterialLibraryName() {
        return materialLibraryName != null ? materialLibraryName : defaultLibraryName();
    }

    /**
     * Sets the name of the material library.
     *
     * @param materialLibraryName name of the library, or null to use the default one. It cannot be blank, nor
     *                            contain path separators or control characters.
     * @throws LockedException          if this writer is locked.
     * @throws IllegalArgumentException if the name is not valid.
     */
    public void setMaterialLibraryName(final String materialLibraryName) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (materialLibraryName != null && !isValidLibraryName(materialLibraryName)) {
            throw new IllegalArgumentException("Invalid material library name");
        }
        this.materialLibraryName = materialLibraryName;
    }

    /**
     * Writes the OBJ and, if there are materials, the material library and the textures.
     * Chunks are written one by one, so memory does not depend on the size of the mesh.
     *
     * @throws GeometryDataException  if the mesh cannot be loaded or is not valid, or a feature is lost and this writer
     *                                is strict ({@link LostDataException}).
     * @throws IOException            if an I/O error occurs, the output is the file read by the loader, or the material
     *                                library would overwrite the output, the file read by the loader or a material
     *                                library of the source.
     * @throws NotReadyException if this writer is not ready.
     * @throws LockedException        if this writer or the loader is locked.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        checkCanWrite();
        if (file != null && isReaderFile(file)) {
            throw new IOException("The output file is the file read by the loader");
        }

        try {
            runWriting(this::writeObj);
        } finally {
            closeQuietly(textureStream);
            closeQuietly(libraryStream);
            textureOutput = null;
            materialWriter = null;
            currentTexture = null;
            textureStream = null;
            libraryStream = null;
            sourceLibraries.clear();
            WriterHooks.deleteTemporaryTextures(temporaryTextures);
        }
    }

    /**
     * Copies the image of a texture to the output, unless copies are disabled.
     *
     * @param texture     texture to be copied.
     * @param textureFile image of the texture.
     * @throws IOException if the image cannot be copied.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) throws IOException {
        final var hasOutput = file != null || listener instanceof OBJWriterListener;
        if (!textureCopyEnabled || !hasOutput || textureOutput == null || !textureFile.exists()) {
            return;
        }
        currentTexture = texture;
        try {
            textureOutput.register(texture, textureFile);
        } finally {
            final var opened = textureStream;
            textureStream = null;
            if (opened != null) {
                opened.close();
            }
        }
    }

    /**
     * Gets the loader of the material library of the source, which is searched in its folder.
     *
     * @param sourceReader loader of the source OBJ.
     * @param path         path of the library, as written in the source.
     * @return loader of the library, or null if it cannot be read.
     */
    @Override
    OBJMaterialReader defaultMaterialReader(final OBJReader sourceReader, final String path) {
        final var library = WriterHooks.resolveMaterialLibrary(sourceReader.file, path);
        sourceLibraries.add(library);
        try {
            return new OBJMaterialReader(library, (MaterialReaderListener) getInternalListeners());
        } catch (final IOException ex) {
            return null;
        }
    }

    /**
     * Gets the image of a texture, searched in the folder of the source.
     *
     * @param texture texture to be found.
     * @return image, or null if not found or copies are disabled.
     */
    @Override
    File defaultTextureFile(final Texture texture) {
        return textureCopyEnabled ? findSourceImage(texture) : null;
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
     * Indicates that textures without image are kept as references by name.
     *
     * @return always true.
     */
    @Override
    boolean keepsTextureNames() {
        return true;
    }

    /**
     * Keeps the material libraries of the source, which must not be overwritten.
     *
     * @param materialFile material library of the source.
     */
    @Override
    void onSourceMaterialFile(final File materialFile) {
        sourceLibraries.add(materialFile);
    }

    /**
     * Writes everything. This is the operation run by {@link #write()}.
     *
     * @throws GeometryIOException   if the mesh cannot be loaded or is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if some data is not available.
     */
    private void writeObj() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        sourceLibraries.clear();
        libraryDecided = false;
        libraryAvailable = false;
        checkLibraryIsNotMesh();

        if (file != null) {
            textureOutput = new TextureOutput(file.getAbsoluteFile().getParentFile());
        } else {
            textureOutput = new TextureOutput(this::openTexture);
        }
        materialWriter = new OBJMaterialWriter(textureOutput::nameOf);

        // textures are provided while loading
        final var iter = reader.read();
        writeDeclaredTextures();
        checkLibraryTarget();

        final var output = file != null ? new GeometryOutput(file) : new GeometryOutput(stream);
        try (var out = output.open()) {
            final var text = new TextBuffer(out);
            writeChunks(iter, text);
            text.flush();
        }

        writeLibrary();
        textureOutput.deleteUnused(materialWriter.usedTextureNames());
    }

    /**
     * Writes all the chunks of the loader.
     *
     * @param iter iterator of the chunks.
     * @param text where text is written.
     * @throws GeometryIOException   if the mesh cannot be loaded or is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws NotAvailableException if some data is not available.
     */
    private void writeChunks(final DataChunkIterator iter, final TextBuffer text)
            throws GeometryIOException, IOException, NotAvailableException {
        final var state = new ChunkState();
        while (iter.hasNext()) {
            final var chunk = iter.next();
            if (listener != null) {
                listener.onChunkAvailable(this, chunk);
            }

            // so that no more textures are written
            ignoreTextureValidation = true;

            throwPendingLoss();
            final var vertexCount = ChunkChecks.check(chunk);
            reportLostFeatures(chunk);
            if (vertexCount > 0) {
                writeChunk(text, chunk.withTransformApplied(), vertexCount, state);
            }
        }
    }

    /**
     * Reports the features of a chunk that OBJ cannot hold.
     *
     * @param chunk chunk to be inspected.
     * @throws LostDataException if a feature is lost and this writer is strict.
     */
    private void reportLostFeatures(final DataChunk chunk) throws LostDataException {
        final var present = GeometryFeatures.of(chunk);
        for (final var feature : ALWAYS_LOST) {
            if (present.contains(feature)) {
                reportLost(feature);
            }
        }
        if (!vertexColorsEnabled && present.contains(GeometryFeature.VERTEX_COLORS)) {
            reportLost(GeometryFeature.VERTEX_COLORS);
        }

        final var type = chunk.getPrimitiveType();
        if (type != PrimitiveType.TRIANGLES && present.contains(GeometryFeature.NORMALS)) {
            reportLost(GeometryFeature.NORMALS);
        }
        if (type == PrimitiveType.POINTS && present.contains(GeometryFeature.TEXTURE_COORDINATES)) {
            reportLost(GeometryFeature.TEXTURE_COORDINATES);
        }

        final var material = chunk.getMaterial();
        if (material != null) {
            if (prepareLibrary()) {
                for (final var feature : materialWriter.lostFeatures(material)) {
                    reportLost(feature);
                }
            } else {
                for (final var feature : LOST_WITHOUT_LIBRARY) {
                    if (present.contains(feature)) {
                        reportLost(feature);
                    }
                }
            }
        }
    }

    /**
     * Writes a chunk.
     *
     * @param text        where text is written.
     * @param chunk       chunk to be written, with its transform already applied.
     * @param vertexCount number of vertices of the chunk.
     * @param state       state shared by the chunks.
     * @throws IOException if an I/O error occurs.
     */
    private void writeChunk(final TextBuffer text, final DataChunk chunk, final int vertexCount,
                            final ChunkState state) throws IOException {
        final var type = chunk.getPrimitiveType();
        final var coords = chunk.getVerticesCoordinatesData();
        final var uvs = type != PrimitiveType.POINTS ? chunk.getTextureCoordinatesData() : null;
        final var normals = type == PrimitiveType.TRIANGLES ? chunk.getNormalsData() : null;

        writeGroup(text, chunk, state);
        writeVertices(text, chunk, coords, vertexCount);
        if (uvs != null) {
            for (var i = 0; i < vertexCount; i++) {
                text.write("vt ");
                text.write(uvs[i * UV]);
                text.write(' ');
                text.write(uvs[i * UV + 1]);
                text.write('\n');
            }
        }
        if (normals != null) {
            for (var i = 0; i < vertexCount; i++) {
                text.write("vn ");
                text.write(normals[i * XYZ]);
                text.write(' ');
                text.write(normals[i * XYZ + 1]);
                text.write(' ');
                text.write(normals[i * XYZ + 2]);
                text.write('\n');
            }
        }

        writeMaterial(text, chunk, state);
        writePrimitives(text, chunk, vertexCount, uvs != null, normals != null, state);

        state.vertexOffset += vertexCount;
        if (uvs != null) {
            state.textureOffset += vertexCount;
        }
        if (normals != null) {
            state.normalOffset += vertexCount;
        }
    }

    /**
     * Writes the group statement when the name of the chunk changes.
     *
     * @param text  where text is written.
     * @param chunk chunk being written.
     * @param state state shared by the chunks.
     * @throws IOException if an I/O error occurs.
     */
    private static void writeGroup(final TextBuffer text, final DataChunk chunk, final ChunkState state)
            throws IOException {
        final var name = chunk.isNameAvailable() ? chunk.getName() : null;
        if (Objects.equals(name, state.groupName)) {
            return;
        }
        if (name != null) {
            text.write("g ");
            text.writeUtf8(cleanName(name));
        } else {
            // a bare g is the only way to say that this chunk has no name
            text.write('g');
        }
        text.write('\n');
        state.groupName = name;
    }

    /**
     * Writes the vertices of a chunk.
     *
     * @param text        where text is written.
     * @param chunk       chunk being written.
     * @param coords      coordinates of the vertices.
     * @param vertexCount number of vertices.
     * @throws IOException if an I/O error occurs.
     */
    private void writeVertices(final TextBuffer text, final DataChunk chunk, final float[] coords,
                               final int vertexCount) throws IOException {
        final var colors = vertexColorsEnabled ? chunk.getColorData() : null;
        final var components = chunk.getColorComponents();
        for (var i = 0; i < vertexCount; i++) {
            text.write("v ");
            text.write(coords[i * XYZ]);
            text.write(' ');
            text.write(coords[i * XYZ + 1]);
            text.write(' ');
            text.write(coords[i * XYZ + 2]);
            if (colors != null) {
                final var base = i * components;
                for (var c = 0; c < RGB_COMPONENTS; c++) {
                    text.write(' ');
                    text.write(colorText(colors[base + (components >= RGB_COMPONENTS ? c : 0)]));
                }
            }
            text.write('\n');
        }
    }

    /**
     * Writes the material statements when the material changes.
     *
     * @param text  where text is written.
     * @param chunk chunk being written.
     * @param state state shared by the chunks.
     * @throws IOException if an I/O error occurs.
     */
    private void writeMaterial(final TextBuffer text, final DataChunk chunk, final ChunkState state)
            throws IOException {
        final var material = chunk.getMaterial();
        final String name;
        if (material != null) {
            if (!prepareLibrary()) {
                return;
            }
            name = material == state.material ? state.materialName : materialWriter.register(material);
            state.material = material;
        } else if (state.materialName != null) {
            name = materialWriter.emptyMaterial();
            state.material = null;
        } else {
            return;
        }

        if (name.equals(state.materialName)) {
            return;
        }
        if (state.materialName == null) {
            text.write("mtllib ");
            text.writeUtf8(getMaterialLibraryName());
            text.write('\n');
        }
        text.write("usemtl ");
        text.writeUtf8(name);
        text.write('\n');
        state.materialName = name;
    }

    /**
     * Writes the faces, lines or points of a chunk.
     *
     * @param text        where text is written.
     * @param chunk       chunk being written.
     * @param vertexCount number of vertices.
     * @param hasUvs      true if texture coordinates have been written for the chunk.
     * @param hasNormals  true if normals have been written for the chunk.
     * @param state       state shared by the chunks.
     * @throws IOException if an I/O error occurs.
     */
    private static void writePrimitives(final TextBuffer text, final DataChunk chunk, final int vertexCount,
                                        final boolean hasUvs, final boolean hasNormals, final ChunkState state)
            throws IOException {
        final var type = chunk.getPrimitiveType();
        final var indices = chunk.getIndicesData();
        final var count = indices != null ? indices.length : vertexCount;
        final var perPrimitive = type.verticesPerPrimitive();
        final var keyword = switch (type) {
            case TRIANGLES -> 'f';
            case LINES -> 'l';
            case POINTS -> 'p';
        };

        for (var i = 0; i < count; i += perPrimitive) {
            text.write(keyword);
            for (var k = 0; k < perPrimitive; k++) {
                final var index = indices != null ? indices[i + k] : i + k;
                text.write(' ');
                text.write(state.vertexOffset + index + 1);
                if (hasUvs) {
                    text.write('/');
                    text.write(state.textureOffset + index + 1);
                }
                if (hasNormals) {
                    text.write(hasUvs ? "/" : "//");
                    text.write(state.normalOffset + index + 1);
                }
            }
            text.write('\n');
        }
    }

    /**
     * Decides, once, whether there is an output for the material library. In stream mode the stream is requested
     * from the listener the first time that this method is called, that is, when the first material is found.
     *
     * @return true if materials can be written.
     */
    private boolean prepareLibrary() {
        if (!libraryDecided) {
            libraryDecided = true;
            if (file != null) {
                libraryAvailable = true;
            } else if (listener instanceof final OBJWriterListener objListener) {
                libraryStream = objListener.onMaterialLibraryRequested(this, getMaterialLibraryName());
                libraryAvailable = libraryStream != null;
            }
        }
        return libraryAvailable;
    }

    /**
     * Writes the material library, if there are materials.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void writeLibrary() throws IOException {
        if (!libraryAvailable || !materialWriter.hasMaterials()) {
            return;
        }
        if (file != null) {
            try (var out = new BufferedOutputStream(new FileOutputStream(libraryFile()),
                    GeometryOutput.BUFFER_SIZE)) {
                materialWriter.write(out);
            }
        } else {
            final var out = libraryStream;
            libraryStream = null;
            try (out) {
                materialWriter.write(out);
            }
        }
    }

    /**
     * Checks that the material library overwrites neither the OBJ being written nor the file read by the loader. Case
     * is ignored when comparing names, because some file systems ignore it.
     *
     * @throws IOException if it would.
     */
    private void checkLibraryIsNotMesh() throws IOException {
        if (file == null) {
            return;
        }
        if (file.getName().equalsIgnoreCase(getMaterialLibraryName())) {
            throw new IOException("The material library would overwrite the output file");
        }
        if (isReaderFile(libraryFile())) {
            throw new IOException("The material library would overwrite the file read by the loader");
        }
    }

    /**
     * Checks that the material library does not overwrite a material library of the source.
     *
     * @throws IOException if it would.
     */
    private void checkLibraryTarget() throws IOException {
        if (file == null) {
            return;
        }
        final var target = libraryFile();
        for (final var source : sourceLibraries) {
            if (isSameFile(source, target)) {
                throw new IOException("The material library would overwrite a material library of the source");
            }
        }
    }

    /**
     * Gets the file of the material library, when writing to a file.
     *
     * @return file of the library, next to the OBJ.
     */
    private File libraryFile() {
        return new File(file.getAbsoluteFile().getParentFile(), getMaterialLibraryName());
    }

    /**
     * Opens the stream of an image, when writing to a stream.
     *
     * @param name name of the image.
     * @return stream where the image is written, or null if the image is not written.
     */
    private OutputStream openTexture(final String name) {
        if (listener instanceof final OBJWriterListener objListener) {
            textureStream = objListener.onTextureRequested(this, currentTexture, name);
            return textureStream;
        }
        return null;
    }

    /**
     * Gets the default name of the material library.
     *
     * @return default name.
     */
    private String defaultLibraryName() {
        if (file == null) {
            return DEFAULT_STREAM_LIBRARY_NAME;
        }
        final var name = file.getName();
        final var dot = name.lastIndexOf('.');
        final var base = cleanName(dot > 0 ? name.substring(0, dot) : name);
        return (base.isBlank() ? "materials" : base) + LIBRARY_EXTENSION;
    }

    /**
     * Checks a name of the material library.
     *
     * @param name name to be checked.
     * @return true if valid.
     */
    private static boolean isValidLibraryName(final String name) {
        return !name.isBlank() && name.indexOf('/') < 0 && name.indexOf('\\') < 0
                && name.chars().noneMatch(Character::isISOControl);
    }

    /**
     * Replaces the control characters of a name, which would break the line, with underscores.
     *
     * @param name name to be cleaned.
     * @return clean name.
     */
    private static String cleanName(final String name) {
        final var builder = new StringBuilder(name.length());
        for (var i = 0; i < name.length(); i++) {
            final var c = name.charAt(i);
            builder.append(Character.isISOControl(c) ? '_' : c);
        }
        return builder.toString();
    }

    /**
     * Compares two files.
     *
     * @param a first file.
     * @param b second file.
     * @return true if they are the same file.
     * @throws IOException if an I/O error occurs.
     */
    private static boolean isSameFile(final File a, final File b) throws IOException {
        if (a.exists() && b.exists()) {
            return Files.isSameFile(a.toPath(), b.toPath());
        }
        return a.toPath().toAbsolutePath().normalize().equals(b.toPath().toAbsolutePath().normalize());
    }

    /**
     * Gets the text of a color component.
     *
     * @param component component between 0 and 255 (it is clamped).
     * @return text of the component as a float between 0 and 1.
     */
    private static String colorText(final short component) {
        return COLOR_TEXTS[Math.max(0, Math.min(MAX_COLOR, component))];
    }

    /**
     * Builds the texts of the color components.
     *
     * @return texts, one for each value from 0 to 255.
     */
    private static String[] buildColorTexts() {
        final var texts = new String[COLOR_VALUES];
        for (var i = 0; i < COLOR_VALUES; i++) {
            texts[i] = Float.toString(i / (float) MAX_COLOR);
        }
        return texts;
    }

    /**
     * Closes a stream ignoring failures. Used to release streams after a failure.
     *
     * @param closeable stream to be closed, which can be null.
     */
    private static void closeQuietly(final OutputStream closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (final IOException ignored) {
                // nothing else can be done
            }
        }
    }

    /**
     * State shared by the chunks while writing.
     */
    private static final class ChunkState {

        /**
         * Number of vertices written so far.
         */
        private long vertexOffset;

        /**
         * Number of texture coordinates written so far.
         */
        private long textureOffset;

        /**
         * Number of normals written so far.
         */
        private long normalOffset;

        /**
         * Name of the latest group written, or null for none.
         */
        private String groupName;

        /**
         * Latest material found.
         */
        private Material material;

        /**
         * Name of the latest material written, or null if no material has been written.
         */
        private String materialName;
    }

    /**
     * Encodes text as UTF-8 into a buffer that is written to a stream when full. Numbers do not depend on the locale
     * and are never written with a system call for each value.
     */
    private static final class TextBuffer {

        /**
         * Destination.
         */
        private final OutputStream out;

        /**
         * Pending bytes.
         */
        private final byte[] buffer = new byte[TEXT_BUFFER_SIZE];

        /**
         * Number of pending bytes.
         */
        private int length;

        /**
         * Constructor.
         *
         * @param out destination.
         */
        TextBuffer(final OutputStream out) {
            this.out = out;
        }

        /**
         * Writes an ASCII character.
         *
         * @param c character.
         * @throws IOException if an I/O error occurs.
         */
        void write(final char c) throws IOException {
            if (length == buffer.length) {
                flush();
            }
            buffer[length++] = (byte) c;
        }

        /**
         * Writes ASCII text.
         *
         * @param text text.
         * @throws IOException if an I/O error occurs.
         */
        void write(final String text) throws IOException {
            for (var i = 0; i < text.length(); i++) {
                write(text.charAt(i));
            }
        }

        /**
         * Writes a float with the shortest text that reads back as the same value.
         *
         * @param value value.
         * @throws IOException if an I/O error occurs.
         */
        void write(final float value) throws IOException {
            write(Float.toString(value));
        }

        /**
         * Writes a non-negative number.
         *
         * @param value value.
         * @throws IOException if an I/O error occurs.
         */
        void write(final long value) throws IOException {
            if (value >= DECIMAL) {
                write(value / DECIMAL);
            }
            write((char) ('0' + (int) (value % DECIMAL)));
        }

        /**
         * Writes text that can contain any character.
         *
         * @param text text.
         * @throws IOException if an I/O error occurs.
         */
        void writeUtf8(final String text) throws IOException {
            for (final var b : text.getBytes(StandardCharsets.UTF_8)) {
                if (length == buffer.length) {
                    flush();
                }
                buffer[length++] = b;
            }
        }

        /**
         * Writes pending bytes to the destination.
         *
         * @throws IOException if an I/O error occurs.
         */
        void flush() throws IOException {
            out.write(buffer, 0, length);
            length = 0;
        }
    }
}
