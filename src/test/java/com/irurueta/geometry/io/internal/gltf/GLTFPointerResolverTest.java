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

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests of {@link GLTFPointerResolver}.
 */
class GLTFPointerResolverTest {

    /**
     * Nodes of the document: the second one is not reached and the third one is a child of the first one.
     */
    private static final String NODES = "[{\"children\":[2]},{},{}]";

    /**
     * Materials of the document: a plain one, one with an emissive strength and one with specular glossiness.
     */
    private static final String MATERIALS = "[{},{\"extensions\":{\"KHR_materials_emissive_strength\":"
            + "{\"emissiveStrength\":2.5}}},{\"extensions\":{\"KHR_materials_pbrSpecularGlossiness\":{}}}]";

    /**
     * Cameras of the document: a perspective one with all its values, an orthographic one and a perspective one
     * without zfar nor aspect ratio.
     */
    private static final String CAMERAS = "[{\"type\":\"perspective\",\"perspective\":"
            + "{\"yfov\":1,\"aspectRatio\":1.5,\"znear\":0.5,\"zfar\":10}},"
            + "{\"type\":\"orthographic\",\"orthographic\":{\"xmag\":1,\"ymag\":2,\"znear\":0,"
            + "\"zfar\":10}},{\"type\":\"perspective\",\"perspective\":{\"yfov\":1,\"znear\":0.5}}]";

    /**
     * Orthographic cameras with a negative magnification: the first one in X and the second one in Y.
     */
    private static final String MIRRORED_CAMERAS = "[{\"type\":\"orthographic\",\"orthographic\":"
            + "{\"xmag\":-1,\"ymag\":2,\"znear\":0,\"zfar\":10}},{\"type\":\"orthographic\",\"orthographic\":"
            + "{\"xmag\":1,\"ymag\":-2,\"znear\":0,\"zfar\":10}}]";

    /**
     * Position in the scene of the third node of the document, which is visited after the first one.
     */
    private static final int CHILD_POSITION = 1;

    /**
     * Index of the third node of the document.
     */
    private static final int CHILD_NODE = 2;

    /**
     * Index of the material with an emissive strength.
     */
    private static final int STRONG_MATERIAL = 1;

    /**
     * Emissive strength of that material.
     */
    private static final double STRENGTH = 2.5;

    /**
     * Index of the orthographic camera.
     */
    private static final int ORTHOGRAPHIC_CAMERA = 1;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * File access of the document.
     */
    private MappedFileAccess fileAccess;

    /**
     * Closes what the test has opened.
     *
     * @throws IOException if the file access cannot be closed.
     */
    @AfterEach
    void close() throws IOException {
        if (fileAccess != null) {
            fileAccess.close();
        }
    }

    /**
     * Checks the pointers to the properties of a node, whose index is the one of the scene.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenNodeProperty_returnsTargetOfScene() throws Exception {
        final var resolver = resolver();

        assertTarget(AnimationChannel.Property.TRANSLATION, CHILD_POSITION, 1.0,
                resolver.resolve("/nodes/" + CHILD_NODE + "/translation"));
        assertTarget(AnimationChannel.Property.ROTATION, 0, 1.0, resolver.resolve("/nodes/0/rotation"));
        assertTarget(AnimationChannel.Property.SCALE, 0, 1.0, resolver.resolve("/nodes/0/scale"));
        assertTarget(AnimationChannel.Property.VISIBILITY, 0, 1.0,
                resolver.resolve("/nodes/0/extensions/KHR_node_visibility/visible"));
    }

    /**
     * Checks the pointers to the colours of materials, the emissive one multiplied by the strength.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenMaterialProperty_returnsTargetWithFactor() throws Exception {
        final var resolver = resolver();

        assertTarget(AnimationChannel.Property.BASE_COLOR, 0, 1.0,
                resolver.resolve("/materials/0/pbrMetallicRoughness/baseColorFactor"));
        assertTarget(AnimationChannel.Property.EMISSIVE_COLOR, 0, 1.0, resolver.resolve("/materials/0/emissiveFactor"));
        assertTarget(AnimationChannel.Property.EMISSIVE_COLOR, STRONG_MATERIAL, STRENGTH,
                resolver.resolve("/materials/" + STRONG_MATERIAL + "/emissiveFactor"));
        // specular glossiness does not replace the emissive colour
        assertTarget(AnimationChannel.Property.EMISSIVE_COLOR, 2, 1.0, resolver.resolve("/materials/2/emissiveFactor"));
    }

    /**
     * Checks the pointers to the values of a perspective camera.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenPerspectiveCameraProperty_returnsTarget() throws Exception {
        final var resolver = resolver();

        assertTarget(AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW, 0, 1.0,
                resolver.resolve("/cameras/0/perspective/yfov"));
        assertTarget(AnimationChannel.Property.ASPECT_RATIO, 0, 1.0,
                resolver.resolve("/cameras/0/perspective/aspectRatio"));
        assertTarget(AnimationChannel.Property.NEAR, 0, 1.0, resolver.resolve("/cameras/0/perspective/znear"));
        assertTarget(AnimationChannel.Property.FAR, 0, 1.0, resolver.resolve("/cameras/0/perspective/zfar"));
    }

    /**
     * Checks the pointers to the values of an orthographic camera.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenOrthographicCameraProperty_returnsTarget() throws Exception {
        final var resolver = resolver();
        final var prefix = "/cameras/" + ORTHOGRAPHIC_CAMERA + "/orthographic/";

        assertTarget(AnimationChannel.Property.HALF_WIDTH, ORTHOGRAPHIC_CAMERA, 1.0,
                resolver.resolve(prefix + "xmag"));
        assertTarget(AnimationChannel.Property.HALF_HEIGHT, ORTHOGRAPHIC_CAMERA, 1.0,
                resolver.resolve(prefix + "ymag"));
        assertTarget(AnimationChannel.Property.NEAR, ORTHOGRAPHIC_CAMERA, 1.0, resolver.resolve(prefix + "znear"));
        assertTarget(AnimationChannel.Property.FAR, ORTHOGRAPHIC_CAMERA, 1.0, resolver.resolve(prefix + "zfar"));
    }

    /**
     * Checks that the values of a negative magnification change their sign, as the camera has its absolute value, and
     * that those of a positive one and of the clipping planes do not.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenMagnificationIsNegative_returnsTargetWithNegativeFactor() throws Exception {
        final var document = open("{\"asset\":{\"version\":\"2.0\"},\"cameras\":" + MIRRORED_CAMERAS + "}");
        final var hierarchy = GLTFScene.hierarchy(List.of(), List.of(), List.of(), GLTFScene.NONE);
        final var resolver = new GLTFPointerResolver(document, hierarchy);

        assertTarget(AnimationChannel.Property.HALF_WIDTH, 0, -1.0, resolver.resolve("/cameras/0/orthographic/xmag"));
        assertTarget(AnimationChannel.Property.HALF_HEIGHT, 0, 1.0, resolver.resolve("/cameras/0/orthographic/ymag"));
        assertTarget(AnimationChannel.Property.NEAR, 0, 1.0, resolver.resolve("/cameras/0/orthographic/znear"));
        assertTarget(AnimationChannel.Property.HALF_WIDTH, 1, 1.0, resolver.resolve("/cameras/1/orthographic/xmag"));
        assertTarget(AnimationChannel.Property.HALF_HEIGHT, 1, -1.0, resolver.resolve("/cameras/1/orthographic/ymag"));
    }

    /**
     * Checks that unknown properties, components and texts that are not pointers are skipped.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenPropertyIsNotSupported_returnsNull() throws Exception {
        assertSkipped("", "/", "/nodes", "/nodes/0", "nodes/0/translation", "xnodes/0/translation",
                "/nodes/0/", "/nodes/0/translation/", "/nodes/0/translation/0", "/nodes/0/matrix",
                "/nodes/0/weights", "/nodes/0/extras", "/nodes/0/extensions/KHR_node_visibility",
                "/meshes/0/weights", "/extras/0/translation",
                "/materials/0/pbrMetallicRoughness/baseColorFactor/3", "/materials/0/alphaCutoff",
                "/materials/0/pbrMetallicRoughness/baseColorTexture/extensions/KHR_texture_transform/offset",
                "/cameras/0/perspective", "/cameras/0/yfov", "/cameras/0/perspective/extras",
                "/cameras/0/perspective/xmag", "/cameras/0/perspective/ymag", "/cameras/1/orthographic/yfov",
                "/cameras/1/orthographic/aspectRatio");
    }

    /**
     * Checks that indices that are not valid in a JSON Pointer or are out of range are skipped.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenIndexIsNotValid_returnsNull() throws Exception {
        assertSkipped("/nodes//translation", "/nodes/3/translation", "/nodes/00/translation",
                "/nodes/02/translation", "/nodes/-1/translation", "/nodes/+0/translation", "/nodes/a/translation",
                "/nodes/\u0660/translation", "/nodes/99999999999999999999999999/translation",
                "/nodes/4294967296/translation", "/materials/3/emissiveFactor", "/cameras/3/perspective/yfov");
    }

    /**
     * Checks that values that a camera or a material does not define or does not have are skipped.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenPropertyIsNotDefined_returnsNull() throws Exception {
        assertSkipped("/cameras/1/perspective/yfov", "/cameras/0/orthographic/xmag",
                "/cameras/2/perspective/zfar", "/cameras/2/perspective/aspectRatio",
                "/materials/2/pbrMetallicRoughness/baseColorFactor");
    }

    /**
     * Checks that a node that the scene does not reach is skipped.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenNodeIsNotReached_returnsNull() throws Exception {
        assertSkipped("/nodes/1/translation");
    }

    /**
     * Checks that a file without nodes has no node to animate, even if its scene has one for each mesh.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenFileHasNoNodes_returnsNull() throws Exception {
        final var document = open("{\"asset\":{\"version\":\"2.0\"}}");
        final var hierarchy = GLTFScene.hierarchy(List.of(), List.of(new GLTFScene.Mesh(null, 1)), List.of(),
                GLTFScene.NONE);

        assertNull(new GLTFPointerResolver(document, hierarchy).resolve("/nodes/0/translation"));
    }

    /**
     * Checks that cameras that are not valid are reported when a pointer needs them.
     *
     * @throws Exception if the file cannot be read.
     */
    @Test
    void resolve_whenCamerasAreNotValid_throwsGeometryDataException() throws Exception {
        final var document = open("{\"asset\":{\"version\":\"2.0\"},\"cameras\":[{}]}");
        final var hierarchy = GLTFScene.hierarchy(List.of(), List.of(), List.of(), GLTFScene.NONE);
        final var resolver = new GLTFPointerResolver(document, hierarchy);

        assertThrows(GeometryDataException.class, () -> resolver.resolve("/cameras/0/perspective/yfov"));
    }

    /**
     * Checks that pointers are skipped.
     *
     * @param pointers pointers.
     * @throws Exception if the file cannot be read.
     */
    private void assertSkipped(final String... pointers) throws Exception {
        final var resolver = resolver();
        for (final var pointer : pointers) {
            assertNull(resolver.resolve(pointer), pointer);
        }
    }

    /**
     * Creates a resolver of the document with nodes, materials and cameras, whose scene has the first node as root.
     *
     * @return resolver.
     * @throws IOException           if the file cannot be written or read.
     * @throws GeometryDataException if the document is not valid.
     */
    private GLTFPointerResolver resolver() throws IOException, GeometryDataException {
        final var document = open("{\"asset\":{\"version\":\"2.0\"},\"nodes\":" + NODES + ",\"materials\":"
                + MATERIALS + ",\"cameras\":" + CAMERAS + "}");
        final var nodes = document.getNodes().stream()
                .map(node -> new GLTFScene.Node(node.name(), GLTFScene.NONE, node.children(), null, null, null, null))
                .toList();
        final var hierarchy = GLTFScene.hierarchy(nodes, List.of(), List.of(new int[]{0}), GLTFScene.NONE);
        return new GLTFPointerResolver(document, hierarchy);
    }

    /**
     * Writes and opens a document.
     *
     * @param json JSON of the document.
     * @return document.
     * @throws IOException           if the file cannot be written or read.
     * @throws GeometryDataException if the document is not valid.
     */
    private GLTFDocument open(final String json) throws IOException, GeometryDataException {
        if (fileAccess != null) {
            fileAccess.close();
        }
        final var file = tempDir.resolve("model.gltf").toFile();
        Files.writeString(file.toPath(), json);
        fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        return GLTFDocument.open(fileAccess, file.length());
    }

    /**
     * Checks a target.
     *
     * @param property expected property.
     * @param index    expected index.
     * @param factor   expected factor.
     * @param actual   actual target.
     */
    private static void assertTarget(final AnimationChannel.Property property, final int index, final double factor,
                                     final GLTFPointerResolver.Target actual) {
        assertEquals(new GLTFPointerResolver.Target(property, index, factor), actual);
    }
}
