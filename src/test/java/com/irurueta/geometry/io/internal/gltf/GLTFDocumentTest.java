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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFDocument}.
 */
class GLTFDocumentTest {

    /**
     * Start of a valid document.
     */
    private static final String HEAD = "{\"asset\":{\"version\":\"2.0\"}";

    /**
     * Minimum valid document.
     */
    private static final String MINIMAL = HEAD + "}";

    /**
     * Length of the BIN chunk of the tests.
     */
    private static final int BIN_LENGTH = 8;

    /**
     * Sample length of a buffer.
     */
    private static final long SAMPLE_LENGTH = 1000;

    /**
     * Sample offset.
     */
    private static final long SAMPLE_OFFSET = 16;

    /**
     * Sample stride.
     */
    private static final int SAMPLE_STRIDE = 12;

    /**
     * Sample number of elements.
     */
    private static final long SAMPLE_COUNT = 24;

    /**
     * Sample metallic factor.
     */
    private static final float SAMPLE_FACTOR = 0.25f;

    /**
     * Sample alpha cutoff.
     */
    private static final float SAMPLE_CUTOFF = 0.75f;

    /**
     * Number of elements of a matrix.
     */
    private static final int MATRIX_SIZE = 16;

    /**
     * One half.
     */
    private static final float HALF = 0.5f;

    /**
     * Z translation of the sample matrix.
     */
    private static final float MATRIX_Z = 7;

    /**
     * Number of padding bytes.
     */
    private static final int PADDING = 3;

    /**
     * Value of a padding byte of the BIN chunk.
     */
    private static final byte BIN_BYTE = 7;

    /**
     * Type of a chunk that is not known.
     */
    private static final int UNKNOWN_CHUNK = 0x12345678;

    /**
     * Version of the GLB container that does not exist.
     */
    private static final int BAD_CONTAINER_VERSION = 1;

    /**
     * Tolerance of the comparisons of floats.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Base64 of the bytes 1, 2 and 3.
     */
    private static final String BASE64 = "AQID";

    /**
     * Number of bytes of the magic and the version of a GLB.
     */
    private static final int MAGIC_AND_VERSION = 8;

    /**
     * Size in bytes of the magic of a GLB.
     */
    private static final int MAGIC_SIZE = 4;

    /**
     * Members of a document with one accessor of times, one of values and two nodes.
     */
    private static final String ANIMATED = "\"accessors\":[{\"componentType\":5126,\"count\":1,\"type\":\"SCALAR\"},"
            + "{\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"}],\"nodes\":[{},{}]";

    /**
     * Two animations that use every member, with the channels before the samplers.
     */
    private static final String ANIMATIONS = "\"animations\":[{\"name\":\"walk\",\"channels\":[{\"sampler\":1,"
            + "\"target\":{\"node\":1,\"path\":\"translation\",\"extras\":{}},\"extras\":0},"
            + "{\"sampler\":0,\"target\":{\"path\":\"pointer\"}}],\"samplers\":["
            + "{\"input\":0,\"output\":1,\"interpolation\":\"STEP\",\"extras\":[1]},{\"input\":0,\"output\":1}],"
            + "\"extensions\":{}},{\"samplers\":[{\"input\":0,\"output\":1,\"interpolation\":\"CUBICSPLINE\"},"
            + "{\"input\":0,\"output\":1,\"interpolation\":\"LINEAR\"}]}]";

    /**
     * Sample aspect ratio of a camera.
     */
    private static final double ASPECT_RATIO = 1.5;

    /**
     * Sample vertical field of view of a camera.
     */
    private static final double YFOV = 0.75;

    /**
     * Sample near clipping distance of a camera.
     */
    private static final double ZNEAR = 0.125;

    /**
     * Sample far clipping distance of a camera.
     */
    private static final double ZFAR = 100.0;

    /**
     * Sample horizontal magnification of a camera.
     */
    private static final double XMAG = 2.0;

    /**
     * Sample vertical magnification of a camera.
     */
    private static final double YMAG = 3.0;

    /**
     * Index of the accessor of the inverse bind matrices of the sample skin.
     */
    private static final int INVERSE_BIND_MATRICES = 1;

    /**
     * Index of the node that is the skeleton of the sample skin.
     */
    private static final int SKELETON = 2;

    /**
     * Joints of the sample skin.
     */
    private static final int[] JOINTS = {2, 1};

    /**
     * Members of a document with two accessors and three nodes, the first one with a skin.
     */
    private static final String SKINNED = "\"accessors\":[{\"componentType\":5126,\"count\":1,\"type\":\"SCALAR\"},"
            + "{\"componentType\":5126,\"count\":2,\"type\":\"MAT4\"}],\"nodes\":[{\"skin\":1},{},{}]";

    /**
     * Two skins, one with every member and one with only the required ones.
     */
    private static final String SKINS = "\"skins\":[{\"name\":\"body\",\"joints\":[2,1],"
            + "\"inverseBindMatrices\":1,\"skeleton\":2,\"extras\":{}},{\"joints\":[0]}]";

    /**
     * Sample pointer of an animation.
     */
    private static final String POINTER = "/materials/0/pbrMetallicRoughness/baseColorFactor";

    /**
     * Two cameras, one of each type, with the type before and after its object and an ignored object of the other one.
     */
    private static final String CAMERAS = "\"cameras\":[{\"name\":\"p\",\"type\":\"perspective\","
            + "\"perspective\":{\"aspectRatio\":1.5,\"yfov\":0.75,\"znear\":0.125,\"zfar\":100,"
            + "\"xmag\":2,\"ymag\":3,\"extras\":{}},\"orthographic\":5,\"extras\":1},"
            + "{\"orthographic\":{\"xmag\":2,\"ymag\":3,\"znear\":0.125,\"zfar\":100,\"aspectRatio\":1.5,"
            + "\"yfov\":0.75},\"type\":\"orthographic\"}]";

    /**
     * Accessors used by the morph targets of the tests.
     */
    private static final String MORPH_ACCESSORS = "\"accessors\":["
            + "{\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"},"
            + "{\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"},"
            + "{\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"}]";

    /**
     * A mesh with all its morph data, followed by a mesh without it.
     */
    private static final String MORPHED_MESHES = "\"meshes\":[{\"weights\":[0.25,-1.5],"
            + "\"extras\":{\"other\":[{}],\"targetNames\":[\"open\",\"closed\"]},\"primitives\":["
            + "{\"attributes\":{\"POSITION\":0},\"targets\":[{\"POSITION\":1,\"NORMAL\":2},{\"TANGENT\":0}]},"
            + "{\"attributes\":{\"POSITION\":0}}]},"
            + "{\"primitives\":[{\"attributes\":{\"POSITION\":0}}]}]";

    /**
     * First morph weight of the tests.
     */
    private static final double FIRST_WEIGHT = 0.25;

    /**
     * Second morph weight of the tests.
     */
    private static final double SECOND_WEIGHT = -1.5;

    /**
     * Length of the fallback buffer of the meshopt tests.
     */
    private static final int FALLBACK_LENGTH = 12;

    /**
     * Buffer view and accessor that use the buffer of the meshopt tests.
     */
    private static final String FALLBACK_ACCESSOR = ",\"bufferViews\":[{\"buffer\":0,\"byteLength\":12}],"
            + "\"accessors\":[{\"bufferView\":0,\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"}]";

    /**
     * Temporary folder.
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
        fileAccesses.clear();
    }

    /**
     * Checks that a null file access is rejected.
     */
    @Test
    void open_whenNullReader_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> GLTFDocument.open(null, 0));
    }

    /**
     * Checks that a negative length is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenNegativeLength_throwsIllegalArgumentException() throws IOException {
        final var fileAccess = fileAccess(MINIMAL.getBytes(StandardCharsets.UTF_8));

        assertThrows(IllegalArgumentException.class, () -> GLTFDocument.open(fileAccess, -1));
    }

    /**
     * Checks that a minimum document is a gltf without data and with no default scene.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenMinimalGltf_returnsEmptyDocument() throws Exception {
        final var document = open(MINIMAL);

        assertFalse(document.isGlb());
        assertEquals(-1, document.getBinaryChunkStart());
        assertEquals(-1, document.getBinaryChunkLength());
        assertEquals(-1, document.getDefaultScene());
        assertNotNull(document.getFileAccess());
        assertTrue(document.getBuffers().isEmpty());
        assertTrue(document.getBufferViews().isEmpty());
        assertTrue(document.getAccessors().isEmpty());
        assertTrue(document.getImages().isEmpty());
        assertTrue(document.getSamplers().isEmpty());
        assertTrue(document.getTextures().isEmpty());
        assertTrue(document.getMaterials().isEmpty());
        assertTrue(document.getMeshes().isEmpty());
        assertTrue(document.getNodes().isEmpty());
        assertTrue(document.getScenes().isEmpty());
    }

    /**
     * Checks that keys can be in any order and unknown ones are ignored at any level.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenKeysInAnyOrderAndUnknown_ignoresUnknown() throws Exception {
        final var document = open("{\"extras\":{\"a\":[1,2,{\"b\":null}]},\"scenes\":[{\"unknown\":[],\"nodes\":[0]}],"
                + "\"nodes\":[{\"x\":1,\"mesh\":0,\"name\":\"n\"}],\"meshes\":[{\"primitives\":[{\"y\":{},"
                + "\"attributes\":{\"POSITION\":0}}],\"name\":\"m\"}],\"accessors\":[{\"type\":\"VEC3\","
                + "\"count\":1,\"componentType\":5126,\"zzz\":true}],\"scene\":0,"
                + "\"asset\":{\"generator\":\"g\",\"version\":\"2.0\"}}");

        assertEquals(0, document.getDefaultScene());
        assertEquals("n", document.getNodes().getFirst().name());
        assertEquals("m", document.getMeshes().getFirst().name());
        assertEquals(0, document.getScenes().getFirst().nodes()[0]);
        assertEquals(1, document.getAccessors().getFirst().count());
    }

    /**
     * Checks external, absent and data URI buffers, and that the data URI can be decoded later.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenBuffers_keepsUrisAndPositionOfDataUris() throws Exception {
        final var document = open(HEAD + ",\"buffers\":[{\"byteLength\":1000,\"uri\":\"a%20b.bin\",\"name\":\"x\"},"
                + "{\"byteLength\":3,\"uri\":\"data:application/octet-stream;base64," + BASE64 + "\"},"
                + "{\"byteLength\":2,\"extensions\":{\"EXT_meshopt_compression\":{\"fallback\":true},\"o\":{}}},"
                + "{\"byteLength\":1,\"extensions\":{\"EXT_meshopt_compression\":{\"fallback\":false,\"k\":1}}}]}");

        final var buffers = document.getBuffers();
        assertEquals(SAMPLE_LENGTH, buffers.getFirst().byteLength());
        assertEquals("a%20b.bin", buffers.getFirst().uri());
        assertEquals("x", buffers.getFirst().name());
        assertFalse(buffers.getFirst().isDataUri());
        assertFalse(buffers.getFirst().meshoptFallback());
        assertTrue(buffers.get(1).isDataUri());
        assertNull(buffers.get(1).uri());
        assertNull(buffers.get(2).uri());
        assertTrue(buffers.get(2).meshoptFallback());
        assertFalse(buffers.get(PADDING).meshoptFallback());

        final var decoded = new ByteArrayOutputStream();
        final var parser = document.dataUriParser(buffers.get(1).dataUriPosition());
        final var mediaType = parser.nextDataUri((block, length) -> decoded.write(block, 0, length));
        assertEquals("application/octet-stream", mediaType);
        assertArrayEquals(new byte[]{1, 2, PADDING}, decoded.toByteArray());
    }

    /**
     * Checks the buffer views, with their defaults.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenBufferViews_readsFieldsAndDefaults() throws Exception {
        final var document = open(HEAD + ",\"buffers\":[{\"byteLength\":1000}],\"bufferViews\":["
                + "{\"buffer\":0,\"byteLength\":1000,\"byteOffset\":16,\"byteStride\":12,\"target\":34962,"
                + "\"name\":\"v\"},{\"buffer\":0,\"byteLength\":4}]}");

        final var first = document.getBufferViews().getFirst();
        assertEquals(0, first.buffer());
        assertEquals(SAMPLE_OFFSET, first.byteOffset());
        assertEquals(SAMPLE_LENGTH, first.byteLength());
        assertEquals(SAMPLE_STRIDE, first.byteStride());
        assertEquals(GLTFFormat.TARGET_ARRAY_BUFFER, first.target());
        assertEquals("v", first.name());
        final var second = document.getBufferViews().get(1);
        assertEquals(0, second.byteOffset());
        assertEquals(0, second.byteStride());
        assertEquals(0, second.target());
        assertNull(second.name());
    }

    /**
     * Checks accessors with every field, and with defaults and a sparse substitution.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenAccessors_readsFieldsDefaultsAndSparse() throws Exception {
        final var document = open(HEAD + ",\"buffers\":[{\"byteLength\":1000}],\"bufferViews\":["
                + "{\"buffer\":0,\"byteLength\":1000}],\"accessors\":[{\"bufferView\":0,\"byteOffset\":16,"
                + "\"componentType\":5120,\"normalized\":true,\"count\":24,\"type\":\"VEC3\",\"min\":[0,-1,2.5],"
                + "\"max\":[1,2,3],\"name\":\"a\"},{\"componentType\":5126,\"count\":2,\"type\":\"SCALAR\","
                + "\"sparse\":{\"count\":1,\"indices\":{\"bufferView\":0,\"byteOffset\":2,"
                + "\"componentType\":5121,\"x\":1},\"values\":{\"bufferView\":0,\"byteOffset\":4,\"y\":1},"
                + "\"z\":1}}]}");

        final var first = document.getAccessors().getFirst();
        assertEquals(0, first.bufferView());
        assertEquals(SAMPLE_OFFSET, first.byteOffset());
        assertEquals(GLTFFormat.COMPONENT_TYPE_BYTE, first.componentType());
        assertTrue(first.normalized());
        assertEquals(SAMPLE_COUNT, first.count());
        assertEquals(GLTFFormat.TYPE_VEC3, first.type());
        assertArrayEquals(new float[]{0, -1, 2.5f}, first.min(), DELTA);
        assertArrayEquals(new float[]{1, 2, PADDING}, first.max(), DELTA);
        assertNull(first.sparse());
        assertEquals("a", first.name());

        final var second = document.getAccessors().get(1);
        assertEquals(-1, second.bufferView());
        assertEquals(0, second.byteOffset());
        assertFalse(second.normalized());
        assertNull(second.min());
        assertNull(second.max());
        final var sparse = second.sparse();
        assertNotNull(sparse);
        assertEquals(1, sparse.count());
        assertEquals(0, sparse.indicesBufferView());
        assertEquals(2, sparse.indicesByteOffset());
        assertEquals(GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE, sparse.indicesComponentType());
        assertEquals(0, sparse.valuesBufferView());
        assertEquals(2 * 2, sparse.valuesByteOffset());
    }

    /**
     * Checks images, samplers and textures.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenImagesSamplersAndTextures_readsFieldsAndDefaults() throws Exception {
        final var document = open(HEAD + ",\"buffers\":[{\"byteLength\":1000}],\"bufferViews\":["
                + "{\"buffer\":0,\"byteLength\":4}],\"images\":[{\"uri\":\"i.png\",\"name\":\"i\"},"
                + "{\"uri\":\"data:image/png;base64," + BASE64 + "\",\"mimeType\":\"image/png\"},"
                + "{\"bufferView\":0,\"mimeType\":\"image/jpeg\"}],\"samplers\":[{},{\"magFilter\":9728,"
                + "\"minFilter\":9729,\"wrapS\":33071,\"wrapT\":33648,\"name\":\"s\"}],\"textures\":[{},"
                + "{\"sampler\":1,\"source\":2,\"name\":\"t\"}]}");

        final var images = document.getImages();
        assertEquals("i.png", images.getFirst().uri());
        assertFalse(images.getFirst().isDataUri());
        assertEquals("i", images.getFirst().name());
        assertEquals(-1, images.getFirst().bufferView());
        assertTrue(images.get(1).isDataUri());
        assertNull(images.get(1).uri());
        assertEquals("image/png", images.get(1).mimeType());
        assertEquals(0, images.get(2).bufferView());

        final var samplers = document.getSamplers();
        assertEquals(0, samplers.getFirst().magFilter());
        assertEquals(0, samplers.getFirst().minFilter());
        assertEquals(GLTFFormat.WRAP_REPEAT, samplers.getFirst().wrapS());
        assertEquals(GLTFFormat.WRAP_REPEAT, samplers.getFirst().wrapT());
        assertEquals(GLTFFormat.FILTER_NEAREST, samplers.get(1).magFilter());
        assertEquals(GLTFFormat.FILTER_LINEAR, samplers.get(1).minFilter());
        assertEquals(GLTFFormat.WRAP_CLAMP_TO_EDGE, samplers.get(1).wrapS());
        assertEquals(GLTFFormat.WRAP_MIRRORED_REPEAT, samplers.get(1).wrapT());
        assertEquals("s", samplers.get(1).name());

        assertEquals(-1, document.getTextures().getFirst().sampler());
        assertEquals(-1, document.getTextures().getFirst().source());
        assertEquals(1, document.getTextures().get(1).sampler());
        assertEquals(2, document.getTextures().get(1).source());
        assertEquals("t", document.getTextures().get(1).name());
    }

    /**
     * Checks that an empty material has the defaults of the specification.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenEmptyMaterial_appliesDefaults() throws Exception {
        final var material = open(HEAD + ",\"materials\":[{}]}").getMaterials().getFirst();

        assertNull(material.name());
        assertArrayEquals(new float[]{1, 1, 1, 1}, material.baseColorFactor(), DELTA);
        assertNull(material.baseColorTexture());
        assertEquals(1, material.metallicFactor(), DELTA);
        assertEquals(1, material.roughnessFactor(), DELTA);
        assertNull(material.metallicRoughnessTexture());
        assertNull(material.normalTexture());
        assertNull(material.occlusionTexture());
        assertNull(material.emissiveTexture());
        assertArrayEquals(new float[]{0, 0, 0}, material.emissiveFactor(), DELTA);
        assertEquals(1, material.emissiveStrength(), DELTA);
        assertEquals(GLTFFormat.ALPHA_OPAQUE, material.alphaMode());
        assertEquals(HALF, material.alphaCutoff(), DELTA);
        assertFalse(material.doubleSided());
        assertFalse(material.unlit());
        assertNull(material.specularGlossiness());
    }

    /**
     * Checks a material with every field and the extensions that are modelled.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenFullMaterial_readsEveryField() throws Exception {
        final var material = open(HEAD + ",\"textures\":[{},{}],\"materials\":[{\"name\":\"m\","
                + "\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.5,0.5,0.5,1],\"baseColorTexture\":{\"index\":1,"
                + "\"texCoord\":1,\"extensions\":{\"KHR_texture_transform\":{\"offset\":[0.5,0.25],"
                + "\"rotation\":1,\"scale\":[2,3],\"texCoord\":1},\"other\":{}}},\"metallicFactor\":0.25,"
                + "\"roughnessFactor\":0.75,\"metallicRoughnessTexture\":{\"index\":0},\"k\":1},"
                + "\"normalTexture\":{\"index\":0,\"scale\":0.25},\"occlusionTexture\":{\"index\":1,"
                + "\"strength\":0.75,\"extensions\":{\"a\":{}}},\"emissiveTexture\":{\"index\":0},"
                + "\"emissiveFactor\":[1,0.5,0],\"alphaMode\":\"MASK\",\"alphaCutoff\":0.75,\"doubleSided\":true,"
                + "\"extensions\":{\"KHR_materials_emissive_strength\":{\"emissiveStrength\":2,\"q\":1},"
                + "\"KHR_materials_unlit\":{},\"KHR_materials_clearcoat\":{\"clearcoatFactor\":1}}}]}")
                .getMaterials().getFirst();

        assertEquals("m", material.name());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.5f, 1}, material.baseColorFactor(), DELTA);
        final var base = material.baseColorTexture();
        assertEquals(1, base.index());
        assertEquals(1, base.texCoord());
        assertEquals(1, base.scale(), DELTA);
        assertEquals(1, base.strength(), DELTA);
        final var transform = base.transform();
        assertEquals(HALF, transform.offsetU(), DELTA);
        assertEquals(SAMPLE_FACTOR, transform.offsetV(), DELTA);
        assertEquals(1, transform.rotation(), DELTA);
        assertEquals(2, transform.scaleU(), DELTA);
        assertEquals(PADDING, transform.scaleV(), DELTA);
        assertEquals(1, transform.texCoord());
        assertEquals(SAMPLE_FACTOR, material.metallicFactor(), DELTA);
        assertEquals(SAMPLE_CUTOFF, material.roughnessFactor(), DELTA);
        assertEquals(0, material.metallicRoughnessTexture().index());
        assertNull(material.metallicRoughnessTexture().transform());
        assertEquals(SAMPLE_FACTOR, material.normalTexture().scale(), DELTA);
        assertEquals(SAMPLE_CUTOFF, material.occlusionTexture().strength(), DELTA);
        assertEquals(0, material.emissiveTexture().index());
        assertArrayEquals(new float[]{1, 0.5f, 0}, material.emissiveFactor(), DELTA);
        assertEquals(GLTFFormat.ALPHA_MASK, material.alphaMode());
        assertEquals(SAMPLE_CUTOFF, material.alphaCutoff(), DELTA);
        assertTrue(material.doubleSided());
        assertEquals(2, material.emissiveStrength(), DELTA);
        assertTrue(material.unlit());
    }

    /**
     * Checks the defaults of a texture transform and of a specular glossiness model.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenSpecularGlossiness_readsFieldsAndDefaults() throws Exception {
        final var document = open(HEAD + ",\"textures\":[{}],\"materials\":[{\"extensions\":{"
                + "\"KHR_materials_pbrSpecularGlossiness\":{\"diffuseFactor\":[0,1,0,1],"
                + "\"diffuseTexture\":{\"index\":0,\"extensions\":{\"KHR_texture_transform\":{}}},"
                + "\"specularFactor\":[0.5,0.5,0.5],\"glossinessFactor\":0.25,"
                + "\"specularGlossinessTexture\":{\"index\":0},\"x\":1}}},{\"extensions\":{"
                + "\"KHR_materials_pbrSpecularGlossiness\":{}}}]}");

        final var model = document.getMaterials().getFirst().specularGlossiness();
        assertArrayEquals(new float[]{0, 1, 0, 1}, model.diffuseFactor(), DELTA);
        assertEquals(0, model.diffuseTexture().index());
        final var transform = model.diffuseTexture().transform();
        assertEquals(0, transform.offsetU(), DELTA);
        assertEquals(0, transform.offsetV(), DELTA);
        assertEquals(0, transform.rotation(), DELTA);
        assertEquals(1, transform.scaleU(), DELTA);
        assertEquals(1, transform.scaleV(), DELTA);
        assertEquals(-1, transform.texCoord());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.5f}, model.specularFactor(), DELTA);
        assertEquals(SAMPLE_FACTOR, model.glossinessFactor(), DELTA);
        assertEquals(0, model.specularGlossinessTexture().index());

        final var defaults = document.getMaterials().get(1).specularGlossiness();
        assertArrayEquals(new float[]{1, 1, 1, 1}, defaults.diffuseFactor(), DELTA);
        assertNull(defaults.diffuseTexture());
        assertArrayEquals(new float[]{1, 1, 1}, defaults.specularFactor(), DELTA);
        assertEquals(1, defaults.glossinessFactor(), DELTA);
        assertNull(defaults.specularGlossinessTexture());
    }

    /**
     * Checks meshes and primitives with their defaults.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenMeshes_readsPrimitivesAndDefaults() throws Exception {
        final var document = open(HEAD + ",\"buffers\":[{\"byteLength\":1000}],\"bufferViews\":["
                + "{\"buffer\":0,\"byteLength\":1000}],\"accessors\":[{\"bufferView\":0,\"componentType\":5126,"
                + "\"count\":1,\"type\":\"VEC3\"},{\"bufferView\":0,\"componentType\":5123,\"count\":1,"
                + "\"type\":\"SCALAR\"}],\"materials\":[{}],\"meshes\":[{\"name\":\"m\",\"primitives\":["
                + "{\"attributes\":{\"POSITION\":0},\"indices\":1,\"material\":0,\"mode\":1},"
                + "{\"attributes\":{\"POSITION\":0,\"NORMAL\":0}}]}]}");

        final var mesh = document.getMeshes().getFirst();
        assertEquals("m", mesh.name());
        assertEquals(2, mesh.primitives().size());
        final var first = mesh.primitives().getFirst();
        assertEquals(0, first.attributes().get(GLTFFormat.ATTRIBUTE_POSITION));
        assertEquals(1, first.indices());
        assertEquals(0, first.material());
        assertEquals(GLTFFormat.MODE_LINES, first.mode());
        assertFalse(first.dracoCompressed());
        final var second = mesh.primitives().get(1);
        assertEquals(2, second.attributes().size());
        assertEquals(-1, second.indices());
        assertEquals(-1, second.material());
        assertEquals(GLTFFormat.MODE_TRIANGLES, second.mode());
    }

    /**
     * Verifies that the transforms of nodes keep the precision of double, and that their length is checked.
     *
     * @throws Exception never happens.
     */
    @Test
    void open_whenNodeArrays_keepsDoublePrecisionAndChecksLength() throws Exception {
        final var start = "{\"asset\":{\"version\":\"2.0\"},\"nodes\":[{\"translation\":[4500000.37,";
        final var document = open(start + "431234.567,0]}]}");

        assertArrayEquals(new double[]{4500000.37, 431234.567, 0}, document.getNodes().getFirst().translation());
        assertThrows(GeometryDataException.class, () -> open(start + "0]}]}"));
        assertThrows(GeometryDataException.class, () -> open(start + "0,0,0]}]}"));
    }

    /**
     * Checks nodes, with and without transforms, and scenes.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenNodesAndScenes_readsTransformsAndDefaults() throws Exception {
        final var document = open(HEAD + ",\"scene\":1,\"scenes\":[{},{\"name\":\"s\",\"nodes\":[0,1]}],"
                + "\"nodes\":[{\"name\":\"a\",\"children\":[1],\"matrix\":[1,0,0,0,0,1,0,0,0,0,1,0,5,6,7,1]},"
                + "{\"translation\":[1,2,3],\"rotation\":[0,0,1,0],\"scale\":[2,2,2]}]}");

        assertEquals(1, document.getDefaultScene());
        assertEquals(0, document.getScenes().getFirst().nodes().length);
        assertNull(document.getScenes().getFirst().name());
        assertEquals("s", document.getScenes().get(1).name());
        assertArrayEquals(new int[]{0, 1}, document.getScenes().get(1).nodes());

        final var first = document.getNodes().getFirst();
        assertEquals("a", first.name());
        assertEquals(-1, first.mesh());
        assertArrayEquals(new int[]{1}, first.children());
        assertEquals(MATRIX_SIZE, first.matrix().length);
        assertEquals(MATRIX_Z, first.matrix()[MATRIX_SIZE - 2], DELTA);
        assertArrayEquals(new double[]{0, 0, 0}, first.translation(), DELTA);
        assertArrayEquals(new double[]{0, 0, 0, 1}, first.rotation(), DELTA);
        assertArrayEquals(new double[]{1, 1, 1}, first.scale(), DELTA);

        final var second = document.getNodes().get(1);
        assertNull(second.matrix());
        assertEquals(0, second.children().length);
        assertArrayEquals(new double[]{1, 2, 3}, second.translation(), DELTA);
        assertArrayEquals(new double[]{0, 0, 1, 0}, second.rotation(), DELTA);
        assertArrayEquals(new double[]{2, 2, 2}, second.scale(), DELTA);
    }

    /**
     * Checks that a required extension that is supported is accepted.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenSupportedRequiredExtensions_isAccepted() throws Exception {
        final var document = open(HEAD + ",\"extensionsUsed\":[\"KHR_mesh_quantization\"],"
                + "\"extensionsRequired\":[\"KHR_mesh_quantization\",\"KHR_texture_transform\"]}");

        assertTrue(document.getMeshes().isEmpty());
    }

    /**
     * Checks that a GLB with only the JSON chunk is read.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenGlbWithoutBinChunk_readsJson() throws Exception {
        final var document = open(glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(MINIMAL, (byte) ' '))));

        assertTrue(document.isGlb());
        assertEquals(-1, document.getBinaryChunkStart());
        assertEquals(-1, document.getBinaryChunkLength());
    }

    /**
     * Checks that a GLB locates its BIN chunk, skipping unknown chunks, and accepts zeros as padding of the JSON.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenGlbWithUnknownChunkBinAndZeroPadding_locatesBinChunk() throws Exception {
        final var json = chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(MINIMAL, (byte) 0));
        final var unknown = chunk(UNKNOWN_CHUNK, new byte[]{1, 2, PADDING, GLTFFormat.GLB_ALIGNMENT});
        final var bin = chunk(GLTFFormat.GLB_CHUNK_TYPE_BIN, new byte[BIN_LENGTH]);
        final var second = chunk(GLTFFormat.GLB_CHUNK_TYPE_BIN, new byte[GLTFFormat.GLB_ALIGNMENT]);
        final var data = glb(json, unknown, bin, second);

        final var document = open(data);

        assertTrue(document.isGlb());
        assertEquals(GLTFFormat.GLB_HEADER_SIZE + json.length + unknown.length + GLTFFormat.GLB_CHUNK_HEADER_SIZE,
                document.getBinaryChunkStart());
        assertEquals(BIN_LENGTH, document.getBinaryChunkLength());
    }

    /**
     * Checks that a JSON that fills its chunk, without padding, is read.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenGlbJsonWithoutPadding_readsJson() throws Exception {
        final var json = "{\"asset\":{\"version\":\"2.0\"} }";
        assertEquals(0, json.length() % GLTFFormat.GLB_ALIGNMENT);

        final var document = open(glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, json.getBytes(StandardCharsets.UTF_8))));

        assertTrue(document.isGlb());
    }

    /**
     * Checks that a data URI inside a GLB can be decoded.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void dataUriParser_whenGlb_decodesTheUri() throws Exception {
        final var json = HEAD + ",\"images\":[{\"uri\":\"data:image/png;base64," + BASE64 + "\"}]}";
        final var document = open(glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(json, (byte) 0)),
                chunk(GLTFFormat.GLB_CHUNK_TYPE_BIN, new byte[BIN_LENGTH])));

        final var decoded = new ByteArrayOutputStream();
        document.dataUriParser(document.getImages().getFirst().dataUriPosition())
                .nextDataUri((block, length) -> decoded.write(block, 0, length));

        assertArrayEquals(new byte[]{1, 2, PADDING}, decoded.toByteArray());
    }

    /**
     * Checks that a position out of the JSON is rejected when the data URI is going to be read.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void dataUriParser_whenPositionOutOfJson_throwsIllegalArgumentException() throws Exception {
        final var document = open(MINIMAL);

        assertThrows(IllegalArgumentException.class, () -> document.dataUriParser(MINIMAL.length() + 1));
    }

    /**
     * Checks that the lists of a document cannot be modified.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void getBuffers_whenModified_throwsUnsupportedOperationException() throws Exception {
        final var document = open(MINIMAL);
        final var buffers = document.getBuffers();
        final var buffer = new GLTFDocument.Buffer(1, null, -1, false, null);

        assertThrows(UnsupportedOperationException.class, () -> buffers.add(buffer));
    }

    /**
     * Checks that the versions that are not 2.x are rejected with a message that names the version.
     *
     * @param version version of the asset.
     * @throws IOException if the file cannot be created.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1.0", "1", "3.0", "0.9"})
    void open_whenUnsupportedVersion_throwsGeometryDataException(final String version) throws IOException {
        final var e = assertThrows(GeometryDataException.class,
                () -> open("{\"asset\":{\"version\":\"" + version + "\"}}"));

        assertTrue(e.getMessage().contains(version));
        assertTrue(e.getMessage().contains("not supported"));
    }

    /**
     * Checks that a missing or malformed version is rejected.
     *
     * @param json document.
     * @throws IOException if the file cannot be created.
     */
    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"asset\":{}}", "{\"asset\":{\"version\":\"x.y\"}}",
            "{\"asset\":{\"version\":\"2.0\",\"minVersion\":\"a\"}}"})
    void open_whenMissingOrMalformedVersion_throwsGeometryDataException(final String json) throws IOException {
        assertThrows(GeometryDataException.class, () -> open(json));
    }

    /**
     * Checks that a minimum version over 2.0 is rejected and one up to 2.0 is accepted.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenMinVersionOverTwo_throwsGeometryDataException() throws Exception {
        final var accepted = open("{\"asset\":{\"version\":\"2.1\",\"minVersion\":\"2.0\"}}");

        final var e = assertThrows(GeometryDataException.class,
                () -> open("{\"asset\":{\"version\":\"2.1\",\"minVersion\":\"2.1\"}}"));
        final var major = assertThrows(GeometryDataException.class,
                () -> open("{\"asset\":{\"version\":\"2.0\",\"minVersion\":\"3.0\"}}"));

        assertNotNull(accepted);
        assertTrue(e.getMessage().contains("2.1"));
        assertTrue(major.getMessage().contains("3.0"));
    }

    /**
     * Checks that the required compressions are rejected saying that they are not supported.
     *
     * @param extension name of the extension.
     * @throws IOException if the file cannot be created.
     */
    @ParameterizedTest
    @ValueSource(strings = {"KHR_draco_mesh_compression", "EXT_meshopt_compression"})
    void open_whenRequiredCompression_throwsGeometryDataExceptionNamingIt(final String extension) throws IOException {
        final var e = assertThrows(GeometryDataException.class,
                () -> open(HEAD + ",\"extensionsRequired\":[\"" + extension + "\"]}"));

        assertTrue(e.getMessage().contains(extension));
        assertTrue(e.getMessage().contains("compression is not supported"));
    }

    /**
     * Checks that the required Khronos meshopt compression is rejected as meshopt compressed data.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenRequiredKhronosMeshopt_throwsGeometryDataExceptionAsMeshoptData() throws IOException {
        final var e = assertThrows(GeometryDataException.class,
                () -> open(HEAD + ",\"extensionsRequired\":[\"KHR_meshopt_compression\"]}"));

        assertEquals("The file requires meshopt compressed data: KHR_meshopt_compression compression is not supported",
                e.getMessage());
    }

    /**
     * Checks that a required extension that is unknown is rejected with its name.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenUnsupportedRequiredExtension_throwsGeometryDataExceptionNamingIt() throws IOException {
        final var e = assertThrows(GeometryDataException.class,
                () -> open(HEAD + ",\"extensionsRequired\":[\"VENDOR_unknown\"]}"));

        assertTrue(e.getMessage().contains("VENDOR_unknown"));
    }

    /**
     * Checks that a Draco primitive without uncompressed data in its attributes is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenDracoPrimitiveWithoutData_throwsGeometryDataException() throws IOException {
        final var e = assertThrows(GeometryDataException.class, () -> open(HEAD + ",\"accessors\":["
                + "{\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"}],\"meshes\":[{\"primitives\":[{"
                + "\"attributes\":{\"POSITION\":0},\"extensions\":{\"KHR_draco_mesh_compression\":{"
                + "\"bufferView\":0,\"attributes\":{\"POSITION\":0}}}}]}]}"));

        assertTrue(e.getMessage().contains("KHR_draco_mesh_compression"));
        assertTrue(e.getMessage().contains("meshes[0].primitives[0]"));
    }

    /**
     * Checks that a Draco primitive whose indices have no data is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenDracoPrimitiveWithoutIndicesData_throwsGeometryDataException() throws IOException {
        final var e = assertThrows(GeometryDataException.class, () -> open(HEAD + ",\"buffers\":[{\"byteLength\":12}],"
                + "\"bufferViews\":[{\"buffer\":0,\"byteLength\":12}],\"accessors\":["
                + "{\"bufferView\":0,\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"},"
                + "{\"componentType\":5123,\"count\":1,\"type\":\"SCALAR\"}],\"meshes\":[{\"primitives\":[{"
                + "\"attributes\":{\"POSITION\":0},\"indices\":1,\"extensions\":{"
                + "\"KHR_draco_mesh_compression\":{}}}]}]}"));

        assertTrue(e.getMessage().contains("accessor 1"));
    }

    /**
     * Checks that a Draco primitive that keeps uncompressed data (a fallback), or sparse data, is accepted.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenDracoPrimitiveWithFallbackData_isAccepted() throws Exception {
        final var document = open(HEAD + ",\"buffers\":[{\"byteLength\":12}],"
                + "\"bufferViews\":[{\"buffer\":0,\"byteLength\":12}],\"accessors\":["
                + "{\"bufferView\":0,\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"},"
                + "{\"componentType\":5126,\"count\":1,\"type\":\"VEC3\",\"sparse\":{\"count\":1,"
                + "\"indices\":{\"bufferView\":0,\"componentType\":5121},\"values\":{\"bufferView\":0}}}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"NORMAL\":1},\"extensions\":{"
                + "\"KHR_draco_mesh_compression\":{},\"other\":{}}}]}]}");

        assertTrue(document.getMeshes().getFirst().primitives().getFirst().dracoCompressed());
    }

    /**
     * Checks that an accessor in the fallback buffer of a meshopt compression is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenMeshoptFallbackBufferWithoutData_throwsGeometryDataException() throws IOException {
        final var e = assertThrows(GeometryDataException.class, () -> open(HEAD + ",\"buffers\":[{\"byteLength\":12,"
                + "\"extensions\":{\"EXT_meshopt_compression\":{\"fallback\":true}}}],"
                + "\"bufferViews\":[{\"buffer\":0,\"byteLength\":12}],\"accessors\":["
                + "{\"bufferView\":0,\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"}]}"));

        assertTrue(e.getMessage().contains("EXT_meshopt_compression"));
        assertTrue(e.getMessage().contains("accessors[0]"));
    }

    /**
     * Checks that a meshopt fallback buffer that no accessor uses is accepted.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenMeshoptFallbackBufferNotUsed_isAccepted() throws Exception {
        final var document = open(HEAD + ",\"buffers\":[{\"byteLength\":12,"
                + "\"extensions\":{\"EXT_meshopt_compression\":{\"fallback\":true}}}]}");

        assertTrue(document.getBuffers().getFirst().meshoptFallback());
    }

    /**
     * Checks that an accessor in a fallback buffer without data is rejected naming the extension of the file.
     *
     * @param extension name of the extension.
     * @throws IOException if the file cannot be created.
     */
    @ParameterizedTest
    @ValueSource(strings = {"EXT_meshopt_compression", "KHR_meshopt_compression"})
    void open_whenFallbackBufferOfExtensionWithoutData_throwsGeometryDataExceptionNamingIt(final String extension)
            throws IOException {
        final var e = assertThrows(GeometryDataException.class,
                () -> open(HEAD + fallbackBuffer(extension, "") + FALLBACK_ACCESSOR + "}"));

        assertTrue(e.getMessage().contains(extension), e.getMessage());
        assertTrue(e.getMessage().contains("accessors[0]"), e.getMessage());
    }

    /**
     * Checks that a fallback buffer whose data is in a URI, either external or a data URI, is accepted.
     *
     * @param uri URI of the buffer.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"fallback.bin", "data:application/octet-stream;base64," + BASE64})
    void open_whenFallbackBufferWithUri_isAccepted(final String uri) throws Exception {
        final var document = open(HEAD + fallbackBuffer("KHR_meshopt_compression", "\"uri\":\"" + uri + "\",")
                + FALLBACK_ACCESSOR + "}");

        assertTrue(document.getBuffers().getFirst().meshoptFallback());
        assertEquals(1, document.getAccessors().size());
    }

    /**
     * Checks that a fallback buffer whose data is the BIN chunk of a GLB is accepted.
     *
     * @param extension name of the extension.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"EXT_meshopt_compression", "KHR_meshopt_compression"})
    void open_whenFallbackBufferInBinChunk_isAccepted(final String extension) throws Exception {
        final var json = HEAD + fallbackBuffer(extension, "") + FALLBACK_ACCESSOR + "}";
        final var data = glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(json, (byte) ' ')),
                chunk(GLTFFormat.GLB_CHUNK_TYPE_BIN, new byte[FALLBACK_LENGTH]));

        final var document = open(data);

        assertEquals(1, document.getAccessors().size());
    }

    /**
     * Checks that a buffer of the Khronos meshopt extension that is not marked as fallback is not one.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenKhronosMeshoptFallbackFalse_isNotFallback() throws Exception {
        final var document = open(HEAD + ",\"buffers\":[{\"byteLength\":12,"
                + "\"extensions\":{\"KHR_meshopt_compression\":{\"fallback\":false}}}]}");

        assertFalse(document.getBuffers().getFirst().meshoptFallback());
    }

    /**
     * Checks that every index out of range is rejected, with a message that locates it.
     *
     * @param json     document.
     * @param expected text that the message contains.
     * @throws IOException if the file cannot be created.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"bufferViews\":[{\"buffer\":1,\"byteLength\":1}] | bufferViews[0].buffer",
            "\"accessors\":[{\"bufferView\":0,\"componentType\":5126,\"count\":1,\"type\":\"SCALAR\"}]"
                    + " | accessors[0].bufferView",
            "\"buffers\":[{\"byteLength\":1}],\"bufferViews\":[{\"buffer\":0,\"byteLength\":1}],\"accessors\":"
                    + "[{\"componentType\":5126,\"count\":1,\"type\":\"SCALAR\",\"sparse\":{\"count\":1,"
                    + "\"indices\":{\"bufferView\":1,\"componentType\":5121},\"values\":{\"bufferView\":0}}}]"
                    + " | accessors[0].sparse.indices.bufferView",
            "\"buffers\":[{\"byteLength\":1}],\"bufferViews\":[{\"buffer\":0,\"byteLength\":1}],\"accessors\":"
                    + "[{\"componentType\":5126,\"count\":1,\"type\":\"SCALAR\",\"sparse\":{\"count\":1,"
                    + "\"indices\":{\"bufferView\":0,\"componentType\":5121},\"values\":{\"bufferView\":5}}}]"
                    + " | accessors[0].sparse.values.bufferView",
            "\"textures\":[{\"sampler\":0}] | textures[0].sampler",
            "\"textures\":[{\"source\":0}] | textures[0].source",
            "\"images\":[{\"bufferView\":0}] | images[0].bufferView",
            "\"materials\":[{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0}}}] | materials[0]",
            "\"materials\":[{\"pbrMetallicRoughness\":{\"metallicRoughnessTexture\":{\"index\":0}}}] | materials[0]",
            "\"materials\":[{\"normalTexture\":{\"index\":0}}] | materials[0]",
            "\"materials\":[{\"occlusionTexture\":{\"index\":0}}] | materials[0]",
            "\"materials\":[{\"emissiveTexture\":{\"index\":0}}] | materials[0]",
            "\"materials\":[{\"extensions\":{\"KHR_materials_pbrSpecularGlossiness\":{\"diffuseTexture\":"
                    + "{\"index\":0}}}}] | materials[0]",
            "\"materials\":[{\"extensions\":{\"KHR_materials_pbrSpecularGlossiness\":{"
                    + "\"specularGlossinessTexture\":{\"index\":0}}}}] | materials[0]",
            "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0}}]}] | meshes[0].primitives[0]",
            "\"accessors\":[{\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"}],\"meshes\":[{\"primitives\":"
                    + "[{\"attributes\":{\"POSITION\":0},\"indices\":1}]}] | meshes[0].primitives[0].indices",
            "\"accessors\":[{\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"}],\"meshes\":[{\"primitives\":"
                    + "[{\"attributes\":{\"POSITION\":0},\"material\":0}]}] | meshes[0].primitives[0].material",
            "\"nodes\":[{\"mesh\":0}] | nodes[0].mesh",
            "\"nodes\":[{\"children\":[1]}] | nodes[0].children",
            "\"scenes\":[{\"nodes\":[0]}] | scenes[0].nodes",
            "\"scene\":0 | scene",
            "\"scene\":-2 | scene"})
    void open_whenIndexOutOfRange_throwsGeometryDataException(final String json, final String expected)
            throws IOException {
        final var e = assertThrows(GeometryDataException.class, () -> open(HEAD + "," + json + "}"));

        assertTrue(e.getMessage().contains(expected.trim()), e.getMessage());
    }

    /**
     * Checks that a required value that is missing or not valid is rejected.
     *
     * @param json document.
     * @throws IOException if the file cannot be created.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "\"buffers\":[{}]",
            "\"buffers\":[{\"byteLength\":-1}]",
            "\"buffers\":[{\"byteLength\":1}],\"bufferViews\":[{\"byteLength\":1}]",
            "\"buffers\":[{\"byteLength\":1}],\"bufferViews\":[{\"buffer\":0}]",
            "\"buffers\":[{\"byteLength\":1}],\"bufferViews\":[{\"buffer\":0,\"byteLength\":1,\"byteStride\":-1}]",
            "\"accessors\":[{\"count\":1,\"type\":\"SCALAR\"}]",
            "\"accessors\":[{\"componentType\":5126,\"type\":\"SCALAR\"}]",
            "\"accessors\":[{\"componentType\":5126,\"count\":1}]",
            "\"accessors\":[{\"componentType\":5126,\"count\":1,\"type\":\"SCALAR\",\"sparse\":{}}]",
            "\"accessors\":[{\"componentType\":5126,\"count\":1,\"type\":\"SCALAR\",\"sparse\":{\"count\":1,"
                    + "\"values\":{\"bufferView\":0}}}]",
            "\"textures\":[{}],\"materials\":[{\"normalTexture\":{}}]",
            "\"meshes\":[{}]",
            "\"meshes\":[{\"primitives\":[{}]}]"})
    void open_whenRequiredValueIsMissing_throwsGeometryDataException(final String json) throws IOException {
        assertThrows(GeometryDataException.class, () -> open(HEAD + "," + json + "}"));
    }

    /**
     * Checks that malformed JSON and texts that are not an object are rejected.
     *
     * @param json text of the file.
     * @throws IOException if the file cannot be created.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[]", "{\"asset\":{\"version\":\"2.0\"}", "{\"asset\":{\"version\":\"2.0\"}}x",
            "{\"asset\":{\"version\":2}}", "abc"})
    void open_whenMalformedJson_throwsGeometryDataException(final String json) throws IOException {
        assertThrows(GeometryDataException.class, () -> open(json));
    }

    /**
     * Checks that a GLB header that is cut is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbHeaderIsTruncated_throwsGeometryDataException() throws IOException {
        final var data = ByteBuffer.allocate(MAGIC_AND_VERSION).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(GLTFFormat.GLB_MAGIC).putInt(GLTFFormat.GLB_VERSION).array();

        assertThrows(GeometryDataException.class, () -> open(data));
    }

    /**
     * Checks that a GLB that is shorter than it declares is rejected, at every possible cut.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbIsTruncated_throwsGeometryDataException() throws IOException {
        final var data = glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(MINIMAL, (byte) ' ')),
                chunk(GLTFFormat.GLB_CHUNK_TYPE_BIN, new byte[BIN_LENGTH]));

        for (var length = 0; length < data.length; length++) {
            final var cut = Arrays.copyOf(data, length);
            assertThrows(GeometryDataException.class, () -> open(cut), "Length " + length);
        }
    }

    /**
     * Checks that a GLB with an unknown container version is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbContainerVersionIsNotTwo_throwsGeometryDataException() throws IOException {
        final var data = glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(MINIMAL, (byte) ' ')));
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putInt(MAGIC_SIZE, BAD_CONTAINER_VERSION);

        final var e = assertThrows(GeometryDataException.class, () -> open(data));

        assertTrue(e.getMessage().contains("version"));
    }

    /**
     * Checks that a GLB whose total length is too small is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbDeclaresTooSmallLength_throwsGeometryDataException() throws IOException {
        final var data = glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(MINIMAL, (byte) ' ')));
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putInt(2 * MAGIC_SIZE, GLTFFormat.GLB_HEADER_SIZE);

        assertThrows(GeometryDataException.class, () -> open(data));
    }

    /**
     * Checks that a GLB that has chunk data longer than its total length is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbChunkExceedsTotalLength_throwsGeometryDataException() throws IOException {
        final var data = glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(MINIMAL, (byte) ' ')));
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(GLTFFormat.GLB_HEADER_SIZE, Integer.MAX_VALUE);

        assertThrows(GeometryDataException.class, () -> open(data));
    }

    /**
     * Checks that a GLB whose first chunk is not the JSON is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbFirstChunkIsNotJson_throwsGeometryDataException() throws IOException {
        final var data = glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_BIN, new byte[BIN_LENGTH]),
                chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(MINIMAL, (byte) ' ')));

        assertThrows(GeometryDataException.class, () -> open(data));
    }

    /**
     * Checks that a GLB whose header is followed by a partial chunk header is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbHasPartialChunkHeader_throwsGeometryDataException() throws IOException {
        final var data = glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(MINIMAL, (byte) ' ')),
                new byte[GLTFFormat.GLB_ALIGNMENT]);

        assertThrows(GeometryDataException.class, () -> open(data));
    }

    /**
     * Checks that a GLB that declares no chunks is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbHasNoChunks_throwsGeometryDataException() throws IOException {
        assertThrows(GeometryDataException.class, () -> open(glb()));
    }

    /**
     * Checks that a GLB whose JSON chunk is empty is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbJsonIsEmpty_throwsGeometryDataException() throws IOException {
        assertThrows(GeometryDataException.class, () -> open(glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, new byte[0]))));
    }

    /**
     * Checks that a GLB whose JSON is all zeros is rejected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void open_whenGlbJsonIsOnlyZeros_throwsGeometryDataException() throws IOException {
        assertThrows(GeometryDataException.class,
                () -> open(glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, new byte[GLTFFormat.GLB_ALIGNMENT]))));
    }

    /**
     * Checks that the bytes that follow the total length of a GLB are ignored.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void open_whenGlbHasTrailingBytes_ignoresThem() throws Exception {
        final var data = glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(MINIMAL, (byte) ' ')));
        final var extended = Arrays.copyOf(data, data.length + BIN_LENGTH);
        extended[data.length] = BIN_BYTE;

        assertTrue(open(extended).isGlb());
    }

    /**
     * Checks that every member of the animations is read, with its default when it is absent.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readAnimations_whenAllMembers_readsFieldsAndDefaults() throws Exception {
        final var document = open(HEAD + "," + ANIMATED + "," + ANIMATIONS + "}");

        final var animations = document.readAnimations();

        assertSampleAnimations(animations);
    }

    /**
     * Checks that animations are read when they precede the members that they refer to.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readAnimations_whenAnimationsAreFirst_readsThem() throws Exception {
        final var document = open("{" + ANIMATIONS + "," + ANIMATED + ",\"asset\":{\"version\":\"2.0\"}}");

        assertSampleAnimations(document.readAnimations());
    }

    /**
     * Checks that the animations of a GLB are read, and that every call reads them again.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readAnimations_whenGlb_readsThemEveryTime() throws Exception {
        final var json = HEAD + "," + ANIMATED + "," + ANIMATIONS + "}";
        final var document = open(glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(json, (byte) ' '))));

        assertSampleAnimations(document.readAnimations());
        assertSampleAnimations(document.readAnimations());
    }

    /**
     * Checks that a file without animations gives an empty list.
     *
     * @param json members of the document.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"animations\":[]"})
    void readAnimations_whenNoAnimations_returnsEmptyList(final String json) throws Exception {
        final var document = open(HEAD + json + "}");

        assertTrue(document.readAnimations().isEmpty());
    }

    /**
     * Checks that the lists of the animations cannot be modified.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readAnimations_whenListIsModified_throwsUnsupportedOperationException() throws Exception {
        final var animations = open(HEAD + "," + ANIMATED + "," + ANIMATIONS + "}").readAnimations();
        final var channels = animations.getFirst().channels();
        final var samplers = animations.getFirst().samplers();

        assertThrows(UnsupportedOperationException.class, animations::clear);
        assertThrows(UnsupportedOperationException.class, channels::clear);
        assertThrows(UnsupportedOperationException.class, samplers::clear);
    }

    /**
     * Checks that wrong animations do not prevent opening the file, and are rejected when they are read.
     *
     * @param json     animations.
     * @param expected text that the message must contain.
     * @throws Exception if the document cannot be opened.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "[{\"samplers\":[{\"output\":1}]}] | animations[0].samplers[0].input -1",
            "[{\"samplers\":[{\"input\":2,\"output\":1}]}] | animations[0].samplers[0].input 2",
            "[{\"samplers\":[{\"input\":0}]}] | animations[0].samplers[0].output -1",
            "[{\"samplers\":[{\"input\":0,\"output\":2}]}] | animations[0].samplers[0].output 2",
            "[{\"samplers\":[{\"input\":0,\"output\":1,\"interpolation\":\"BEZIER\"}]}] | "
                    + "animations[0].samplers[0].interpolation BEZIER",
            "[{\"channels\":[{\"target\":{\"path\":\"scale\"}}]}] | animations[0].channels[0].sampler -1",
            "[{},{\"channels\":[{\"sampler\":1,\"target\":{\"path\":\"scale\"}}],"
                    + "\"samplers\":[{\"input\":0,\"output\":1}]}] | animations[1].channels[0].sampler 1",
            "[{\"channels\":[{\"sampler\":0,\"target\":{\"node\":2,\"path\":\"scale\"}}]}] | "
                    + "animations[0].channels[0].target.node 2",
            "[{\"channels\":[{\"sampler\":0,\"target\":{\"node\":-1,\"path\":\"scale\"}}]}] | "
                    + "animations[0].channels[0].target.node -1",
            "[{\"channels\":[{\"sampler\":0}]}] | animations[0].channels[0] has no target",
            "[{\"channels\":[{\"sampler\":0,\"target\":{\"node\":0}}]}] | "
                    + "animations[0].channels[0].target has no path",
            "{} | Expected BEGIN_ARRAY"})
    void readAnimations_whenAnimationsAreWrong_throwsGeometryDataException(final String json, final String expected)
            throws Exception {
        final var document = open(HEAD + "," + ANIMATED + ",\"animations\":" + json + "}");

        final var e = assertThrows(GeometryDataException.class, document::readAnimations);

        assertTrue(e.getMessage().contains(expected.trim()), e.getMessage());
    }

    /**
     * Checks that both types of camera are read, ignoring the values and the object of the other type.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readCameras_whenBothTypes_readsValuesOfTheirType() throws Exception {
        final var document = open(HEAD + "," + CAMERAS + "}");

        assertSampleCameras(document.readCameras());
    }

    /**
     * Checks that cameras are read whether they precede or follow the nodes that refer to them.
     *
     * @param json members of the document.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            CAMERAS + ",\"nodes\":[{\"camera\":1},{\"camera\":0}]",
            "\"nodes\":[{\"camera\":1},{\"camera\":0}]," + CAMERAS})
    void readCameras_whenBeforeOrAfterNodes_readsBoth(final String json) throws Exception {
        final var document = open(HEAD + "," + json + "}");

        assertEquals(List.of(new GLTFDocument.NodeAttributes(1, true), new GLTFDocument.NodeAttributes(0, true)),
                document.readNodeAttributes());
        assertSampleCameras(document.readCameras());
    }

    /**
     * Checks that the cameras and the attributes of the nodes of a GLB are read, and that every call reads them again.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readCameras_whenGlb_readsThemEveryTime() throws Exception {
        final var json = HEAD + "," + CAMERAS + ",\"nodes\":[{\"camera\":1}]}";
        final var document = open(glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(json, (byte) ' '))));

        assertSampleCameras(document.readCameras());
        assertSampleCameras(document.readCameras());
        assertEquals(List.of(new GLTFDocument.NodeAttributes(1, true)), document.readNodeAttributes());
        assertEquals(List.of(new GLTFDocument.NodeAttributes(1, true)), document.readNodeAttributes());
    }

    /**
     * Checks that the values that are absent are NaN.
     *
     * @param type type of the camera.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"perspective", "orthographic"})
    void readCameras_whenValuesAreAbsent_returnsNaN(final String type) throws Exception {
        final var document = open(HEAD + ",\"cameras\":[{\"type\":\"" + type + "\",\"" + type + "\":{}}]}");

        assertEquals(List.of(new GLTFDocument.Camera(null, type, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                Double.NaN, Double.NaN)), document.readCameras());
    }

    /**
     * Checks that a file without cameras gives an empty list that cannot be modified.
     *
     * @param json members of the document.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"cameras\":[]"})
    void readCameras_whenNoCameras_returnsUnmodifiableEmptyList(final String json) throws Exception {
        final var cameras = open(HEAD + json + "}").readCameras();

        assertTrue(cameras.isEmpty());
        assertThrows(UnsupportedOperationException.class, cameras::clear);
    }

    /**
     * Checks that wrong cameras do not prevent opening the file, and are rejected when they are read.
     *
     * @param json     cameras.
     * @param expected text that the message must contain.
     * @throws Exception if the document cannot be opened.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '#', value = {
            "[{}] # cameras[0] has no type",
            "[{\"type\":\"fisheye\"}] # cameras[0].type fisheye is not supported",
            "[{\"type\":\"perspective\",\"orthographic\":{}}] # cameras[0] has no perspective",
            "[{\"type\":\"perspective\",\"perspective\":{}},{\"type\":\"orthographic\"}] # "
                    + "cameras[1] has no orthographic",
            "[{\"type\":\"perspective\",\"perspective\":1}] # Expected BEGIN_OBJECT",
            "{} # Expected BEGIN_ARRAY"})
    void readCameras_whenCamerasAreWrong_throwsGeometryDataException(final String json, final String expected)
            throws Exception {
        final var document = open(HEAD + ",\"cameras\":" + json + "}");

        final var e = assertThrows(GeometryDataException.class, document::readCameras);

        assertTrue(e.getMessage().contains(expected.trim()), e.getMessage());
    }

    /**
     * Checks the visibility of nodes, which are visible by default.
     *
     * @param node    node.
     * @param visible expected visibility.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '#', value = {
            "{} # true",
            "{\"extensions\":{}} # true",
            "{\"extensions\":{\"other\":{\"visible\":false}}} # true",
            "{\"extensions\":{\"KHR_node_visibility\":{}}} # true",
            "{\"extensions\":{\"KHR_node_visibility\":{\"visible\":true}}} # true",
            "{\"extensions\":{\"KHR_node_visibility\":{\"extras\":1,\"visible\":false}}} # false"})
    void readNodeAttributes_whenVisibility_readsIt(final String node, final boolean visible) throws Exception {
        final var document = open(HEAD + ",\"nodes\":[" + node + "]}");

        assertEquals(List.of(new GLTFDocument.NodeAttributes(-1, visible)), document.readNodeAttributes());
    }

    /**
     * Checks that a file without nodes gives an empty list that cannot be modified.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readNodeAttributes_whenNoNodes_returnsUnmodifiableEmptyList() throws Exception {
        final var attributes = open(MINIMAL).readNodeAttributes();

        assertTrue(attributes.isEmpty());
        assertThrows(UnsupportedOperationException.class, attributes::clear);
    }

    /**
     * Checks that wrong attributes of nodes do not prevent opening the file, and are rejected when they are read.
     *
     * @param json     members of the document.
     * @param expected text that the message must contain.
     * @throws Exception if the document cannot be opened.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '#', value = {
            "\"nodes\":[{\"camera\":0}] # nodes[0].camera 0 is out of range",
            "\"cameras\":[{}],\"nodes\":[{},{},{\"camera\":1}] # nodes[2].camera 1 is out of range",
            "\"cameras\":[{}],\"nodes\":[{\"camera\":-1}] # nodes[0].camera -1 is out of range",
            "\"nodes\":[{\"extensions\":1}] # Expected BEGIN_OBJECT",
            "\"nodes\":[{}],\"nodes\":[{}] # The nodes are repeated"})
    void readNodeAttributes_whenNodesAreWrong_throwsGeometryDataException(final String json, final String expected)
            throws Exception {
        final var document = open(HEAD + "," + json + "}");

        final var e = assertThrows(GeometryDataException.class, document::readNodeAttributes);

        assertTrue(e.getMessage().contains(expected.trim()), e.getMessage());
    }

    /**
     * Checks that the pointer of a channel is read from its extension, and is null without it.
     *
     * @param target  members of the target that follow the path.
     * @param pointer expected pointer.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '#', nullValues = "null", value = {
            "'' # null",
            ",\"extensions\":{} # null",
            ",\"extensions\":{\"other\":{\"pointer\":\"/a\"}} # null",
            ",\"extensions\":{\"KHR_animation_pointer\":{}} # null",
            ",\"extensions\":{\"KHR_animation_pointer\":{\"extras\":1,"
                    + "\"pointer\":\"/materials/0/pbrMetallicRoughness/baseColorFactor\"}} # "
                    + POINTER})
    void readAnimations_whenPointerExtension_readsPointer(final String target, final String pointer)
            throws Exception {
        final var document = open(HEAD + "," + ANIMATED + ",\"animations\":[{\"channels\":[{\"sampler\":0,"
                + "\"target\":{\"path\":\"pointer\"" + target + "}}],\"samplers\":[{\"input\":0,"
                + "\"output\":1}]}]}");

        assertEquals(List.of(new GLTFDocument.AnimationChannel(0, -1, "pointer", pointer)),
                document.readAnimations().getFirst().channels());
    }

    /**
     * Checks that a file that requires the visibility or the pointer extensions can be opened.
     *
     * @param extension name of the extension.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"KHR_node_visibility", "KHR_animation_pointer"})
    void open_whenRequiresVisibilityOrPointerExtension_opensDocument(final String extension) throws Exception {
        final var document = open(HEAD + ",\"extensionsRequired\":[\"" + extension + "\"]}");

        assertTrue(document.getNodes().isEmpty());
    }

    /**
     * Checks that skins are read with all their members or without the optional ones, wherever they are written.
     *
     * @param json members of the document.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {SKINNED + "," + SKINS, SKINS + "," + SKINNED})
    void readSkins_whenBeforeOrAfterNodes_readsAllMembers(final String json) throws Exception {
        final var document = open(HEAD + "," + json + "}");

        assertSampleSkins(document.readSkins());
        assertEquals(new GLTFDocument.NodeAttributes(-1, true, 1), document.readNodeAttributes().getFirst());
    }

    /**
     * Checks that the skins of a GLB are read every time they are asked for.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readSkins_whenGlb_readsThemEveryTime() throws Exception {
        final var json = padJson(HEAD + "," + SKINNED + "," + SKINS + "}", (byte) ' ');
        final var document = open(glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, json)));

        assertSampleSkins(document.readSkins());
        assertSampleSkins(document.readSkins());
    }

    /**
     * Checks that a file without skins gives an empty list that cannot be modified.
     *
     * @param json members that follow the asset.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"skins\":[]"})
    void readSkins_whenNoSkins_returnsUnmodifiableEmptyList(final String json) throws Exception {
        final var skins = open(HEAD + json + "}").readSkins();

        assertTrue(skins.isEmpty());
        assertThrows(UnsupportedOperationException.class, skins::clear);
    }

    /**
     * Checks that wrong skins do not prevent opening the file, and are rejected when they are read.
     *
     * @param json     skins.
     * @param expected text that the message must contain.
     * @throws Exception if the document cannot be opened.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '#', value = {
            "[{}] # skins[0].joints is missing or empty",
            "[{\"joints\":[]}] # skins[0].joints is missing or empty",
            "[{\"joints\":[0]},{\"joints\":[0,3]}] # skins[1].joints 3 is out of range",
            "[{\"joints\":[-1]}] # skins[0].joints -1 is out of range",
            "[{\"joints\":[0],\"skeleton\":3}] # skins[0].skeleton 3 is out of range",
            "[{\"joints\":[0],\"skeleton\":-1}] # skins[0].skeleton -1 is out of range",
            "[{\"joints\":[0],\"inverseBindMatrices\":2}] # skins[0].inverseBindMatrices 2 is out of range",
            "[{\"joints\":[0],\"inverseBindMatrices\":-1}] # skins[0].inverseBindMatrices -1 is out of range",
            "[{\"joints\":1}] # Expected BEGIN_ARRAY",
            "{} # Expected BEGIN_ARRAY"})
    void readSkins_whenSkinsAreWrong_throwsGeometryDataException(final String json, final String expected)
            throws Exception {
        final var document = open(HEAD + "," + SKINNED + ",\"skins\":" + json + "}");

        final var e = assertThrows(GeometryDataException.class, document::readSkins);

        assertTrue(e.getMessage().contains(expected.trim()), e.getMessage());
    }

    /**
     * Checks that a node without skin has none.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readNodeAttributes_whenNodeHasNoSkin_returnsMinusOne() throws Exception {
        final var document = open(HEAD + "," + SKINS + ",\"nodes\":[{}]}");

        assertEquals(List.of(new GLTFDocument.NodeAttributes(-1, true, -1)), document.readNodeAttributes());
    }

    /**
     * Checks that a skin that does not exist is rejected when the attributes of nodes are read.
     *
     * @param json     members of the document.
     * @param expected text that the message must contain.
     * @throws Exception if the document cannot be opened.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '#', value = {
            "\"nodes\":[{\"skin\":0}] # nodes[0].skin 0 is out of range",
            "\"skins\":[{}],\"nodes\":[{},{\"skin\":1}] # nodes[1].skin 1 is out of range",
            "\"skins\":[{}],\"nodes\":[{\"skin\":-1}] # nodes[0].skin -1 is out of range"})
    void readNodeAttributes_whenSkinIsOutOfRange_throwsGeometryDataException(final String json,
            final String expected) throws Exception {
        final var document = open(HEAD + "," + json + "}");

        final var e = assertThrows(GeometryDataException.class, document::readNodeAttributes);

        assertTrue(e.getMessage().contains(expected.trim()), e.getMessage());
    }

    /**
     * Checks that wrong skins of a file and of its nodes do not prevent opening it.
     *
     * @param json members of the document.
     * @throws Exception if the document cannot be opened.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"skins\":1,\"nodes\":[{}]", "\"skins\":[{}],\"nodes\":[{\"skin\":5}]",
            "\"nodes\":[{\"skin\":\"a\"}]"})
    void open_whenSkinsAreWrong_opensDocument(final String json) throws Exception {
        final var document = open(HEAD + "," + json + "}");

        assertEquals(1, document.getNodes().size());
    }

    /**
     * Checks that the weights, the names and the targets of each primitive of each mesh are read, every time.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readMeshMorphs_whenAllPresent_readsThemEveryTime() throws Exception {
        final var document = open(HEAD + "," + MORPH_ACCESSORS + "," + MORPHED_MESHES + "}");
        final var expected = List.of(
                new GLTFDocument.MeshMorphs(List.of(FIRST_WEIGHT, SECOND_WEIGHT), List.of("open", "closed"),
                        List.of(List.of(Map.of("POSITION", 1, "NORMAL", 2), Map.of("TANGENT", 0)), List.of())),
                new GLTFDocument.MeshMorphs(null, null, List.of(List.of())));

        assertEquals(expected, document.readMeshMorphs());
        assertEquals(expected, document.readMeshMorphs());
    }

    /**
     * Checks that the morph data of a GLB is read.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readMeshMorphs_whenGlb_readsThem() throws Exception {
        final var json = HEAD + "," + MORPHED_MESHES + "," + MORPH_ACCESSORS + "}";
        final var document = open(glb(chunk(GLTFFormat.GLB_CHUNK_TYPE_JSON, padJson(json, (byte) ' '))));

        assertEquals(List.of("open", "closed"), document.readMeshMorphs().getFirst().targetNames());
    }

    /**
     * Checks that a file without meshes gives an empty list that cannot be modified.
     *
     * @param json members of the document.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"meshes\":[]"})
    void readMeshMorphs_whenNoMeshes_returnsUnmodifiableEmptyList(final String json) throws Exception {
        final var morphs = open(HEAD + json + "}").readMeshMorphs();

        assertTrue(morphs.isEmpty());
        assertThrows(UnsupportedOperationException.class, morphs::clear);
    }

    /**
     * Checks that empty targets, weights and names are read as empty lists.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readMeshMorphs_whenEmptyArrays_returnsEmptyLists() throws Exception {
        final var document = open(HEAD + "," + MORPH_ACCESSORS + ",\"meshes\":[{\"weights\":[],"
                + "\"extras\":{\"targetNames\":[]},\"primitives\":[{\"attributes\":{\"POSITION\":0},"
                + "\"targets\":[]}]}]}");

        assertEquals(List.of(new GLTFDocument.MeshMorphs(List.of(), List.of(), List.of(List.of()))),
                document.readMeshMorphs());
    }

    /**
     * Checks that extras of any shape that do not give an array of names are ignored.
     *
     * @param extras value of the extras of the mesh.
     * @throws Exception if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1", "\"targetNames\"", "null", "true", "[\"a\"]", "{}", "{\"targetNames\":\"a\"}",
            "{\"targetNames\":{\"a\":[1]}}", "{\"targetNames\":null}", "{\"targetNames\":[\"a\",1]}",
            "{\"targetNames\":[{\"b\":[]},\"a\"]}"})
    void readMeshMorphs_whenNamesAreNotAnArrayOfStrings_returnsNullNames(final String extras) throws Exception {
        final var document = open(HEAD + "," + MORPH_ACCESSORS + ",\"meshes\":[{\"extras\":" + extras
                + ",\"primitives\":[{\"attributes\":{\"POSITION\":0}}],\"weights\":[0.25]}]}");

        assertEquals(List.of(new GLTFDocument.MeshMorphs(List.of(FIRST_WEIGHT), null, List.of(List.of()))),
                document.readMeshMorphs());
    }

    /**
     * Checks that wrong morph data does not prevent opening the file, and is rejected when it is read.
     *
     * @param mesh     members of the mesh.
     * @param expected text that the message must contain.
     * @throws Exception if the document cannot be opened.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '#', value = {
            "\"weights\":1,\"primitives\":[] # Expected BEGIN_ARRAY",
            "\"weights\":[\"a\"],\"primitives\":[] # Expected NUMBER",
            "\"primitives\":[{\"attributes\":{\"POSITION\":0},\"targets\":{}}] # Expected BEGIN_ARRAY",
            "\"primitives\":[{\"attributes\":{\"POSITION\":0},\"targets\":[1]}] # Expected BEGIN_OBJECT",
            "\"primitives\":[{\"attributes\":{\"POSITION\":0},\"targets\":[{\"POSITION\":\"a\"}]}] "
                    + "# Expected NUMBER",
            "\"primitives\":[{\"attributes\":{\"POSITION\":0},\"targets\":[{\"POSITION\":3}]}] "
                    + "# meshes[0].primitives[0].targets[0].POSITION 3 is out of range",
            "\"primitives\":[{\"attributes\":{\"POSITION\":0}},{\"attributes\":{\"POSITION\":0},"
                    + "\"targets\":[{},{\"NORMAL\":-1}]}] "
                    + "# meshes[0].primitives[1].targets[1].NORMAL -1 is out of range"})
    void readMeshMorphs_whenMorphDataIsWrong_throwsGeometryDataException(final String mesh, final String expected)
            throws Exception {
        final var document = open(HEAD + "," + MORPH_ACCESSORS + ",\"meshes\":[{" + mesh + "}]}");

        final var e = assertThrows(GeometryDataException.class, document::readMeshMorphs);

        assertTrue(e.getMessage().contains(expected.trim()), e.getMessage());
    }

    /**
     * Checks that repeated meshes are rejected when the morph data is read.
     *
     * @throws Exception if the document cannot be opened.
     */
    @Test
    void readMeshMorphs_whenMeshesAreRepeated_throwsGeometryDataException() throws Exception {
        final var document = open(HEAD + "," + MORPH_ACCESSORS + "," + MORPHED_MESHES + "," + MORPHED_MESHES + "}");

        final var e = assertThrows(GeometryDataException.class, document::readMeshMorphs);

        assertTrue(e.getMessage().contains("The meshes are repeated"), e.getMessage());
    }

    /**
     * Checks that the morph weights of the nodes are read, and are null when they are absent.
     *
     * @throws Exception if the document cannot be read.
     */
    @Test
    void readNodeAttributes_whenWeights_readsThem() throws Exception {
        final var document = open(HEAD + ",\"nodes\":[{\"weights\":[0.25,-1.5]},{\"weights\":[]},{}]}");

        assertEquals(List.of(
                new GLTFDocument.NodeAttributes(-1, true, -1, List.of(FIRST_WEIGHT, SECOND_WEIGHT)),
                new GLTFDocument.NodeAttributes(-1, true, -1, List.of()),
                new GLTFDocument.NodeAttributes(-1, true)), document.readNodeAttributes());
    }

    /**
     * Checks that wrong morph weights of a node do not prevent opening the file, and are rejected when they are read.
     *
     * @throws Exception if the document cannot be opened.
     */
    @Test
    void readNodeAttributes_whenWeightsAreWrong_throwsGeometryDataException() throws Exception {
        final var document = open(HEAD + ",\"nodes\":[{\"weights\":{}}]}");

        final var e = assertThrows(GeometryDataException.class, document::readNodeAttributes);

        assertTrue(e.getMessage().contains("Expected BEGIN_ARRAY"), e.getMessage());
    }

    /**
     * Opens a document from a text.
     *
     * @param json content of the file.
     * @return document.
     * @throws IOException           if the file cannot be created.
     * @throws GeometryDataException if the document is not valid.
     */
    private GLTFDocument open(final String json) throws IOException, GeometryDataException {
        return open(json.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Opens a document from some bytes.
     *
     * @param data content of the file.
     * @return document.
     * @throws IOException           if the file cannot be created.
     * @throws GeometryDataException if the document is not valid.
     */
    private GLTFDocument open(final byte[] data) throws IOException, GeometryDataException {
        return GLTFDocument.open(fileAccess(data), data.length);
    }

    /**
     * Creates a file access to some bytes, which is closed after the test.
     *
     * @param data content of the file.
     * @return file access.
     * @throws IOException if the file cannot be created.
     */
    private AbstractFileAccess fileAccess(final byte[] data) throws IOException {
        final var file = Files.createTempFile(tempDir, "gltf", ".bin").toFile();
        Files.write(file.toPath(), data);
        final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        return fileAccess;
    }

    /**
     * Describes the buffers of a document with a single fallback buffer of a meshopt compression.
     *
     * @param extension name of the extension.
     * @param members   members of the buffer before its extensions, ending in a comma, or empty.
     * @return member {@code buffers} of the document, starting with a comma.
     */
    private static String fallbackBuffer(final String extension, final String members) {
        return ",\"buffers\":[{\"byteLength\":" + FALLBACK_LENGTH + "," + members + "\"extensions\":{\"" + extension
                + "\":{\"fallback\":true}}}]";
    }

    /**
     * Checks the animations described by {@code ANIMATIONS}.
     *
     * @param animations animations that have been read.
     */
    private static void assertSampleAnimations(final List<GLTFDocument.Animation> animations) {
        assertEquals(List.of(
                new GLTFDocument.Animation("walk",
                        List.of(new GLTFDocument.AnimationSampler(0, 1, "STEP"),
                                new GLTFDocument.AnimationSampler(0, 1, "LINEAR")),
                        List.of(new GLTFDocument.AnimationChannel(1, 1, "translation"),
                                new GLTFDocument.AnimationChannel(0, -1, "pointer"))),
                new GLTFDocument.Animation(null,
                        List.of(new GLTFDocument.AnimationSampler(0, 1, "CUBICSPLINE"),
                                new GLTFDocument.AnimationSampler(0, 1, "LINEAR")),
                        List.of())), animations);
    }

    /**
     * Checks the cameras described by {@code CAMERAS}.
     *
     * @param cameras cameras that have been read.
     */
    private static void assertSampleCameras(final List<GLTFDocument.Camera> cameras) {
        assertEquals(List.of(
                new GLTFDocument.Camera("p", "perspective", ASPECT_RATIO, YFOV, Double.NaN, Double.NaN, ZNEAR, ZFAR),
                new GLTFDocument.Camera(null, "orthographic", Double.NaN, Double.NaN, XMAG, YMAG, ZNEAR, ZFAR)),
                cameras);
    }

    /**
     * Checks the skins described by {@code SKINS}.
     *
     * @param skins skins that have been read.
     */
    private static void assertSampleSkins(final List<GLTFDocument.Skin> skins) {
        assertEquals(2, skins.size());
        final var first = skins.getFirst();
        assertEquals("body", first.name());
        assertArrayEquals(JOINTS, first.joints());
        assertEquals(INVERSE_BIND_MATRICES, first.inverseBindMatrices());
        assertEquals(SKELETON, first.skeleton());
        final var second = skins.get(1);
        assertNull(second.name());
        assertArrayEquals(new int[]{0}, second.joints());
        assertEquals(-1, second.inverseBindMatrices());
        assertEquals(-1, second.skeleton());
    }

    /**
     * Pads a JSON text to a multiple of 4 bytes.
     *
     * @param json    text.
     * @param padding value of the bytes that are added.
     * @return bytes.
     */
    private static byte[] padJson(final String json, final byte padding) {
        final var bytes = json.getBytes(StandardCharsets.UTF_8);
        final var length = (bytes.length + GLTFFormat.GLB_ALIGNMENT - 1) / GLTFFormat.GLB_ALIGNMENT
                * GLTFFormat.GLB_ALIGNMENT;
        final var result = Arrays.copyOf(bytes, length);
        Arrays.fill(result, bytes.length, length, padding);
        return result;
    }

    /**
     * Creates a chunk of a GLB.
     *
     * @param type type of the chunk.
     * @param data content, whose length must be a multiple of 4.
     * @return header and content.
     */
    private static byte[] chunk(final int type, final byte[] data) {
        return ByteBuffer.allocate(GLTFFormat.GLB_CHUNK_HEADER_SIZE + data.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(data.length).putInt(type).put(data).array();
    }

    /**
     * Creates a GLB.
     *
     * @param chunks chunks, each one with its header.
     * @return bytes of the file.
     */
    private static byte[] glb(final byte[]... chunks) {
        var total = GLTFFormat.GLB_HEADER_SIZE;
        for (final var chunk : chunks) {
            total += chunk.length;
        }
        final var buffer = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(GLTFFormat.GLB_MAGIC).putInt(GLTFFormat.GLB_VERSION).putInt(total);
        for (final var chunk : chunks) {
            buffer.put(chunk);
        }
        return buffer.array();
    }
}
