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
package com.irurueta.geometry.io.internal.collada;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneNode;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Camera;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.CameraType;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.CameraValue;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.InstanceKind;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Node;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.NodeInstance;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link COLLADAHierarchy}.
 */
class COLLADAHierarchyTest {

    /**
     * Memory limit of the stager.
     */
    private static final long BUFFERED_INTS = 65_536L;

    /**
     * Number of nodes of a node with two children.
     */
    private static final int NESTED_NODES = 3;

    /**
     * Index of the first copy of the instanced node.
     */
    private static final int FIRST_LEAF = 1;

    /**
     * Index of the second copy of the instanced node.
     */
    private static final int SECOND_LEAF = 5;

    /**
     * Index of the first copy of the child of the instanced node.
     */
    private static final int FIRST_SUB = 2;

    /**
     * Index of the second copy of the child of the instanced node.
     */
    private static final int SECOND_SUB = 6;

    /**
     * Index of the sibling of the first copy.
     */
    private static final int SIBLING = 3;

    /**
     * Index of the node with the second copy.
     */
    private static final int SECOND_PARENT = 4;

    /**
     * Index of the last instance of a geometry.
     */
    private static final int LAST_PLACEMENT = 3;

    /**
     * Tolerance used to compare doubles.
     */
    private static final double TOLERANCE = 1e-9;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Identifier of the visual scene.
     */
    private static final String SCENE = "vs";

    /**
     * Identifier of the camera of the camera tests.
     */
    private static final String CAMERA = "cam";

    /**
     * Horizontal field of view in degrees.
     */
    private static final double XFOV = 60.0;

    /**
     * Vertical field of view in degrees.
     */
    private static final double YFOV = 40.0;

    /**
     * Aspect ratio.
     */
    private static final double ASPECT = 2.0;

    /**
     * Near plane.
     */
    private static final double NEAR = 0.5;

    /**
     * Far plane.
     */
    private static final double FAR = 100.0;

    /**
     * Horizontal magnification.
     */
    private static final double XMAG = 3.0;

    /**
     * Vertical magnification.
     */
    private static final double YMAG = 5.0;

    /**
     * Matrix in column-major order of the identity.
     */
    private static final double[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    /**
     * Inverse bind matrix, by rows, that translates by (1, 2, 3).
     */
    private static final String TRANSLATION_ROWS = "1 0 0 1 0 1 0 2 0 0 1 3 0 0 0 1";

    /**
     * Column-major values of the translation by (1, 2, 3).
     */
    private static final double[] TRANSLATION = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 3, 1};

    /**
     * Influences of the three positions, all of the first joint.
     */
    private static final String FIRST_JOINT = "0 0 0 0 0 0";

    /**
     * Influences of the three positions of the first two joints.
     */
    private static final String TWO_JOINTS = "0 0 1 0 0 0";

    /**
     * Influences with a position bound to the bind shape.
     */
    private static final String WITH_BIND_SHAPE = "0 0 -1 0 0 0";

    /**
     * Index of the node with index three, which is a joint.
     */
    private static final int JOINT_AT_THREE = 3;

    /**
     * Index of the node with index four, which is a joint.
     */
    private static final int JOINT_AT_FOUR = 4;

    /**
     * Index of the node of the second character, whose skeleton is a copy.
     */
    private static final int SECOND_CHARACTER = 6;

    /**
     * Number of instances of the copied skeleton.
     */
    private static final int COPIED_SKINS = 3;

    /**
     * Number of joints of the skins of the tests of the limit.
     */
    private static final int LIMIT_JOINTS = 1024;

    /**
     * Number of instances that reach the limit of joints.
     */
    private static final int LIMIT_INSTANCES = COLLADAHierarchy.MAX_SKIN_JOINTS / LIMIT_JOINTS;

    /**
     * Number of nodes with one scoped identifier, and of instances with their own skeleton, whose product is over the
     * limit of checks of {@link COLLADAJointFinder}.
     */
    private static final int CHECKED_NODES = 4097;

    /**
     * Number of positions of a geometry with more positions than the mesh.
     */
    private static final int FOUR_POSITIONS = 4;

    /**
     * Mesh with two groups of triangles: one with a material symbol and another one without it.
     */
    private static final String MESH = "<mesh><source id=\"p\"><float_array id=\"pa\" count=\"9\">0 0 0 1 0 0 0 1 0"
            + "</float_array><technique_common><accessor source=\"#pa\" count=\"3\" stride=\"3\">"
            + "<param name=\"X\" type=\"float\"/><param name=\"Y\" type=\"float\"/><param name=\"Z\" type=\"float\"/>"
            + "</accessor></technique_common></source><vertices id=\"v\">"
            + "<input semantic=\"POSITION\" source=\"#p\"/></vertices>"
            + "<triangles count=\"1\" material=\"SYMBOL\"><input semantic=\"VERTEX\" source=\"#v\" offset=\"0\"/>"
            + "<p>0 1 2</p></triangles>"
            + "<triangles count=\"1\"><input semantic=\"VERTEX\" source=\"#v\" offset=\"0\"/><p>0 1 2</p></triangles>"
            + "</mesh>";

    /**
     * Verifies that each nested node becomes a node of the scene, with its name and parent, whose local transform keeps
     * the operations of the document.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenNodesAreNested_addsOneNodeForEachWithItsOperations() throws Exception {
        final var model = read(scene("<node id=\"a\" name=\"A\"><translate sid=\"t\">1 2 3</translate>"
                + "<node id=\"b\"><scale sid=\"s\">2 2 2</scale></node><node/></node>"));

        final var scene = build(model).getSceneBuilder().build();

        assertEquals(NESTED_NODES, scene.getNodeCount());
        final var a = scene.getNode(0);
        final var b = scene.getNode(1);
        final var anonymous = scene.getNode(2);
        assertAll(() -> assertEquals("A", a.getName()),
                () -> assertEquals("b", b.getName()),
                () -> assertNull(anonymous.getName()),
                () -> assertSame(a, b.getParent()),
                () -> assertSame(a, anonymous.getParent()),
                () -> assertTrue(a.isVisible()),
                () -> assertEquals(NodeTransform.Type.OPERATIONS, a.getLocalTransform().getType()),
                () -> assertEquals("t", a.getLocalTransform().getOperations().getFirst().getName()),
                () -> assertArrayEquals(model.getNodes().get("a").matrix(), matrixOf(a), TOLERANCE),
                () -> assertArrayEquals(model.getNodes().get("b").matrix(), matrixOf(b), TOLERANCE));
    }

    /**
     * Verifies that instancing a node twice copies its subtree under each parent, and that the indices of all copies
     * are kept.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenNodeIsInstancedTwice_keepsTheIndicesOfItsCopies() throws Exception {
        final var model = read("<library_nodes><node id=\"leaf\"><node id=\"sub\"/></node></library_nodes>"
                + scene("<node id=\"a\"><instance_node url=\"#leaf\"/><node id=\"c\"/></node>"
                + "<node id=\"b\"><instance_node url=\"#leaf\"/></node>"));

        final var hierarchy = build(model);
        final var scene = hierarchy.getSceneBuilder().build();

        assertAll(() -> assertEquals(List.of(FIRST_LEAF, SECOND_LEAF), hierarchy.getNodeCopies("leaf")),
                () -> assertEquals(List.of(FIRST_SUB, SECOND_SUB), hierarchy.getNodeCopies("sub")),
                () -> assertEquals(List.of(SIBLING), hierarchy.getNodeCopies("c")),
                () -> assertEquals(List.of(), hierarchy.getNodeCopies("unknown")),
                () -> assertSame(scene.getNode(0), scene.getNode(1).getParent()),
                () -> assertSame(scene.getNode(0), scene.getNode(SIBLING).getParent()),
                () -> assertSame(scene.getNode(SECOND_PARENT), scene.getNode(SECOND_LEAF).getParent()));
    }

    /**
     * Verifies that, when an identifier is repeated, only the copies of the node that the model keeps for it are
     * recorded.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenIdentifierIsRepeated_onlyKeepsCopiesOfTheNodeOfTheModel() throws Exception {
        final var first = node("a", List.of(), List.of(), List.of());
        final var second = node("a", List.of(), List.of(), List.of());
        final var model = model(first, second);
        model.getNodes().put("a", second);

        assertEquals(List.of(1), build(model).getNodeCopies("a"));
    }

    /**
     * Verifies that instances of geometries and controllers are placed in the order of the static reading, with their
     * node, name, geometry and composed bind shape.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenThereAreInstances_placesThemInTheOrderOfTheStaticReading() throws Exception {
        final var model = read("<library_geometries><geometry id=\"g\" name=\"G\">" + MESH + "</geometry>"
                + "<geometry id=\"h\">" + MESH + "</geometry></library_geometries>"
                + "<library_controllers><controller id=\"outer\"><skin source=\"#inner\">"
                + "<bind_shape_matrix>1 0 0 1 0 1 0 0 0 0 1 0 0 0 0 1</bind_shape_matrix></skin></controller>"
                + "<controller id=\"inner\"><skin source=\"#g\">"
                + "<bind_shape_matrix>1 0 0 0 0 1 0 2 0 0 1 0 0 0 0 1</bind_shape_matrix></skin></controller>"
                + "<controller id=\"plain\"><morph source=\"#h\"/></controller></library_controllers>"
                + "<library_nodes><node id=\"leaf\" name=\"Leaf\"><instance_geometry url=\"#h\"/></node>"
                + "</library_nodes>"
                + scene("<node name=\"A\"><instance_controller url=\"#outer\"/><instance_node url=\"#leaf\"/>"
                + "<instance_controller url=\"#plain\"/><node><instance_geometry url=\"#g\"/></node></node>"));

        final var placements = build(model).getPlacements();

        assertEquals(List.of(0, 1, 0, 2), placements.stream().map(COLLADAHierarchy.Placement::node).toList());
        final var bindShape = placements.getFirst().bindShape();
        assertNotNull(bindShape);
        assertAll(() -> assertEquals("A", placements.get(0).name()),
                () -> assertEquals("Leaf", placements.get(1).name()),
                () -> assertNull(placements.get(LAST_PLACEMENT).name()),
                () -> assertSame(model.getGeometries().get("g"), placements.get(0).geometry()),
                () -> assertSame(model.getGeometries().get("h"), placements.get(2).geometry()),
                // translations of 1 along X and 2 along Y
                () -> assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 0, 1}, bindShape,
                        TOLERANCE),
                () -> assertNull(placements.get(1).bindShape()),
                () -> assertNull(placements.get(2).bindShape()));
    }

    /**
     * Verifies that a document without a scene gets a root node with an identity transform for each geometry.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenThereIsNoScene_addsAnIdentityRootForEachGeometry() throws Exception {
        final var model = read("<library_geometries><geometry id=\"g\" name=\"G\">" + MESH + "</geometry>"
                + "<geometry id=\"h\">" + MESH + "</geometry></library_geometries>");

        final var hierarchy = build(model);
        final var scene = hierarchy.getSceneBuilder().build();

        assertAll(() -> assertEquals(2, scene.getRootNodes().size()),
                () -> assertEquals("G", scene.getNode(0).getName()),
                () -> assertEquals("h", scene.getNode(1).getName()),
                () -> assertArrayEquals(IDENTITY, matrixOf(scene.getNode(1))),
                () -> assertEquals(1, hierarchy.getPlacements().get(1).node()),
                () -> assertNull(hierarchy.getPlacements().get(1).name()),
                () -> assertTrue(scene.getMaterials().isEmpty()));
    }

    /**
     * Verifies that only the materials used by chunks are added, in the order of first use, and that they can be found
     * by their effect.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenChunksUseMaterials_addsThemInTheOrderOfUseWithThoseOfEachEffect() throws Exception {
        final var model = read("<library_effects><effect id=\"e1\"/><effect id=\"e2\"/></library_effects>"
                + "<library_materials><material id=\"m1\"><instance_effect url=\"#e1\"/></material>"
                + "<material id=\"m2\"><instance_effect url=\"#e2\"/></material>"
                + "<material id=\"m3\"><instance_effect url=\"#e1\"/></material>"
                + "<material id=\"unused\"><instance_effect url=\"#e2\"/></material></library_materials>"
                + "<library_geometries><geometry id=\"g\">" + MESH + "</geometry></library_geometries>"
                + scene(instance("m2", "m1") + instance("m3", "m1") + instance("m2", "unused")
                + instance("missing", "unused")));
        final var materials = new COLLADAMaterialBuilder(model);

        final var hierarchy = COLLADAHierarchy.build(model, materials);
        final var scene = hierarchy.getSceneBuilder().build();

        assertAll(() -> assertEquals(List.of(materials.build("m2"), materials.build("m3")), scene.getMaterials()),
                () -> assertEquals(List.of(0), hierarchy.getEffectMaterials("e2")),
                () -> assertEquals(List.of(1), hierarchy.getEffectMaterials("e1")),
                () -> assertEquals(List.of(), hierarchy.getEffectMaterials("e3")));
    }

    /**
     * Verifies that a camera instanced by several nodes is added only once, and that instances of missing cameras are
     * ignored.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenCameraIsInstancedSeveralTimes_addsItOnce() throws Exception {
        final var model = model(node("a", List.of(), List.of(CAMERA, "absent"), List.of()),
                node("b", List.of(), List.of(CAMERA), List.of()));
        model.getCameras().put(CAMERA, perspectiveCamera(Map.of(Camera.YFOV, YFOV, Camera.ZNEAR, NEAR)));

        final var hierarchy = build(model);
        final var scene = hierarchy.getSceneBuilder().build();

        assertAll(() -> assertEquals(1, scene.getCameras().size()),
                () -> assertEquals(2, scene.getNodeCount()),
                () -> assertEquals(0, scene.getNode(0).getCameraIndex()),
                () -> assertEquals(0, scene.getNode(1).getCameraIndex()),
                () -> assertEquals(0, hierarchy.getCameraIndex(CAMERA)),
                () -> assertEquals(COLLADAHierarchy.NO_CAMERA, hierarchy.getCameraIndex("absent")));
    }

    /**
     * Verifies that a node with several cameras gets an identity child for each camera after the first one.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenNodeHasSeveralCameras_addsAnIdentityChildForEachOneAfterTheFirst() throws Exception {
        final var model = model(node("a", List.of(), List.of(CAMERA, "other", CAMERA), List.of()));
        model.getCameras().put(CAMERA, perspectiveCamera(Map.of(Camera.YFOV, YFOV, Camera.ZNEAR, NEAR)));
        model.getNodes().put("a", model.getVisualScenes().get(SCENE).getFirst());
        model.getCameras().put("other", orthographicCamera(Map.of(Camera.XMAG, XMAG, Camera.ZNEAR, NEAR,
                Camera.ZFAR, FAR)));

        final var hierarchy = build(model);
        final var scene = hierarchy.getSceneBuilder().build();

        assertAll(() -> assertEquals(NESTED_NODES, scene.getNodeCount()),
                () -> assertEquals(0, scene.getNode(0).getCameraIndex()),
                () -> assertEquals(1, scene.getNode(1).getCameraIndex()),
                () -> assertEquals(0, scene.getNode(2).getCameraIndex()),
                () -> assertSame(scene.getNode(0), scene.getNode(2).getParent()),
                () -> assertArrayEquals(IDENTITY, matrixOf(scene.getNode(1))),
                () -> assertEquals(List.of(0), hierarchy.getNodeCopies("a")));
    }

    /**
     * Verifies that a perspective camera with only a vertical field of view and no far plane has an infinite far plane.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenPerspectiveCameraOnlyHasVerticalFieldOfView_isVerticalWithInfiniteFar() throws Exception {
        final var camera = camera(perspectiveCamera(Map.of(Camera.YFOV, YFOV, Camera.ZNEAR, NEAR)));

        assertAll(() -> assertEquals(CAMERA, camera.getName()),
                () -> assertEquals(Math.toRadians(YFOV), camera.getVerticalFieldOfView(), TOLERANCE),
                () -> assertTrue(!camera.isHorizontal() && !camera.isAspectRatioAvailable()),
                () -> assertEquals(NEAR, camera.getNear()),
                () -> assertEquals(Double.POSITIVE_INFINITY, camera.getFar()));
    }

    /**
     * Verifies that the vertical field of view, aspect ratio and name of a perspective camera are used.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenPerspectiveCameraHasVerticalFieldOfViewAndAspectRatio_usesThem() throws Exception {
        final var camera = camera(new Camera("Named", CameraType.PERSPECTIVE, values(Map.of(Camera.YFOV, YFOV,
                Camera.ASPECT_RATIO, ASPECT, Camera.ZNEAR, NEAR, Camera.ZFAR, FAR))));

        assertAll(() -> assertEquals("Named", camera.getName()),
                () -> assertEquals(ASPECT, camera.getAspectRatio()),
                () -> assertEquals(FAR, camera.getFar()));
    }

    /**
     * Verifies that, when a perspective camera has both fields of view, its aspect ratio is derived from them.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenPerspectiveCameraHasBothFieldsOfView_derivesTheAspectRatio() throws Exception {
        final var camera = camera(perspectiveCamera(Map.of(Camera.XFOV, XFOV, Camera.YFOV, YFOV,
                Camera.ASPECT_RATIO, ASPECT, Camera.ZNEAR, NEAR)));

        assertAll(() -> assertTrue(!camera.isHorizontal()),
                () -> assertEquals(Math.tan(Math.toRadians(XFOV) / 2.0) / Math.tan(Math.toRadians(YFOV) / 2.0),
                        camera.getAspectRatio(), TOLERANCE));
    }

    /**
     * Verifies that a perspective camera with only a horizontal field of view is horizontal, with or without an aspect
     * ratio.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenPerspectiveCameraOnlyHasHorizontalFieldOfView_isHorizontal() throws Exception {
        final var camera = camera(perspectiveCamera(Map.of(Camera.XFOV, XFOV, Camera.ZNEAR, NEAR)));
        final var withAspect = camera(perspectiveCamera(Map.of(Camera.XFOV, XFOV, Camera.ASPECT_RATIO, ASPECT,
                Camera.ZNEAR, NEAR)));

        assertAll(() -> assertEquals(Math.toRadians(XFOV), camera.getHorizontalFieldOfView(), TOLERANCE),
                () -> assertTrue(!camera.isAspectRatioAvailable()),
                () -> assertTrue(withAspect.isHorizontal()),
                () -> assertEquals(ASPECT, withAspect.getAspectRatio()));
    }

    /**
     * Verifies that the half extents of an orthographic camera are obtained from its magnifications and aspect ratio.
     *
     * @param magnitudes magnifications and aspect ratio.
     * @param halfWidth expected half width.
     * @param halfHeight expected half height.
     *
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @MethodSource("orthographicCameras")
    void build_whenCameraIsOrthographic_computesItsHalfExtents(
            final Map<String, Double> magnitudes, final double halfWidth, final double halfHeight) throws Exception {
        final var all = new HashMap<>(magnitudes);
        all.put(Camera.ZNEAR, NEAR);
        all.put(Camera.ZFAR, FAR);

        final var camera = camera(orthographicCamera(all));

        assertAll(() -> assertEquals(SceneCamera.Type.ORTHOGRAPHIC, camera.getType()),
                () -> assertEquals(halfWidth, camera.getHalfWidth(), TOLERANCE),
                () -> assertEquals(halfHeight, camera.getHalfHeight(), TOLERANCE),
                () -> assertEquals(FAR, camera.getFar()));
    }

    /**
     * Verifies that a camera with a missing or wrong value is rejected with a message that identifies it.
     *
     * @param type type of projection.
     * @param values values of the camera.
     */
    @ParameterizedTest
    @MethodSource("wrongCameras")
    void build_whenCameraIsWrong_throwsGeometryDataException(final CameraType type,
                                                             final Map<String, Double> values) {
        final var model = model(node("a", List.of(), List.of(CAMERA), List.of()));
        model.getCameras().put(CAMERA, new Camera(null, type, values(values)));

        final var e = assertThrows(GeometryDataException.class, () -> build(model));

        assertTrue(e.getMessage().contains(CAMERA));
    }

    /**
     * Verifies that a scene that refers to a missing visual scene is rejected.
     */
    @Test
    void build_whenSceneDoesNotExist_throwsGeometryDataException() {
        final var model = new COLLADAModel();
        model.setSceneId(SCENE);

        assertThrows(GeometryDataException.class, () -> build(model));
    }

    /**
     * Verifies that a node that instances itself is rejected.
     */
    @Test
    void build_whenNodeContainsItself_throwsGeometryDataException() {
        final var instance = new NodeInstance(InstanceKind.NODE, "a", Map.of());
        final var node = node("a", List.of(instance), List.of(), List.of());
        final var model = model(node);
        model.getNodes().put("a", node);

        final var e = assertThrows(GeometryDataException.class, () -> build(model));

        assertTrue(e.getMessage().contains("contains itself"));
    }

    /**
     * Verifies that an instance that refers to a missing element is rejected with a message that identifies it.
     *
     * @param kind kind of the instance.
     */
    @ParameterizedTest
    @MethodSource("missingReferences")
    void build_whenReferenceDoesNotExist_throwsGeometryDataException(final InstanceKind kind) {
        final var instance = new NodeInstance(kind, "nothing", Map.of());
        final var model = model(node(null, List.of(instance), List.of(), List.of()));

        final var e = assertThrows(GeometryDataException.class, () -> build(model));

        assertTrue(e.getMessage().contains("nothing"));
    }

    /**
     * Verifies that a controller that is its own source is rejected.
     */
    @Test
    void build_whenControllerRefersToItself_throwsGeometryDataException() {
        final var instance = new NodeInstance(InstanceKind.CONTROLLER, "c", Map.of());
        final var model = model(node(null, List.of(instance), List.of(), List.of()));
        model.getControllers().put("c", new COLLADAModel.Controller("c", null));

        final var e = assertThrows(GeometryDataException.class, () -> build(model));

        assertTrue(e.getMessage().contains("refers to itself"));
    }

    /**
     * Verifies that nodes nested beyond the maximum depth are rejected.
     */
    @Test
    void build_whenNodesAreTooDeep_throwsGeometryDataException() {
        var node = node(null, List.of(), List.of(), List.of());
        for (var i = 0; i <= COLLADASceneReader.MAX_NODE_DEPTH; i++) {
            node = node(null, List.of(), List.of(), List.of(node));
        }
        final var model = model(node);

        final var e = assertThrows(GeometryDataException.class, () -> build(model));

        assertTrue(e.getMessage().contains(String.valueOf(COLLADASceneReader.MAX_NODE_DEPTH)));
    }

    /**
     * Verifies that a scene with more nodes than the maximum number of instances is rejected.
     */
    @Test
    void build_whenThereAreTooManyNodes_throwsGeometryDataException() {
        final var leaf = node(null, List.of(), List.of(), List.of());
        final var model = model(node(null, List.of(), List.of(),
                Collections.nCopies(COLLADASceneReader.MAX_INSTANCES, leaf)));

        final var e = assertThrows(GeometryDataException.class, () -> build(model));

        assertTrue(e.getMessage().contains(String.valueOf(COLLADASceneReader.MAX_INSTANCES)));
    }

    /**
     * Verifies that the extra nodes added for cameras count towards the maximum number of instances.
     */
    @Test
    void build_whenThereAreTooManyCameraNodes_throwsGeometryDataException() {
        final var model = model(node(null, List.of(),
                Collections.nCopies(COLLADASceneReader.MAX_INSTANCES + 1, CAMERA), List.of()));
        model.getCameras().put(CAMERA, perspectiveCamera(Map.of(Camera.YFOV, YFOV, Camera.ZNEAR, NEAR)));

        final var e = assertThrows(GeometryDataException.class, () -> build(model));

        assertTrue(e.getMessage().contains(String.valueOf(COLLADASceneReader.MAX_INSTANCES)));
    }

    /**
     * Verifies that joints are found by scoped identifier under the skeleton, also after the instance, and that the
     * skin is named after its controller, with the skeleton as root and the inverse bind matrices by columns.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenJointsAreScopedIdentifiers_findsThemUnderTheSkeleton() throws Exception {
        final var controller = skinController("c", " name=\"Arm\"", "g", false, FIRST_JOINT, List.of("hand"),
                TRANSLATION_ROWS);
        final var model = read(document(controller, "<node id=\"other\" sid=\"hand\"/>"
                + instanceController("c", "root") + "<node id=\"root\"><node sid=\"hand\"/></node>"));

        final var hierarchy = build(model);
        final var scene = hierarchy.getSceneBuilder().build();

        final var placement = hierarchy.getPlacements().getFirst();
        final var skin = scene.getSkins().getFirst();
        final var matrix = new double[MATRIX_VALUES];
        skin.getInverseBindMatrix(0, matrix, 0);
        assertAll(() -> assertSame(skin, placement.skinning().skin()),
                () -> assertNull(placement.morphing()),
                () -> assertEquals("Arm", skin.getName()),
                () -> assertEquals(1, skin.getJointCount()),
                () -> assertEquals(JOINT_AT_THREE, skin.getJoint(0)),
                () -> assertEquals(2, skin.getSkeletonRoot()),
                () -> assertArrayEquals(TRANSLATION, matrix, TOLERANCE));
    }

    /**
     * Verifies that joints are found by identifier, whatever the scoped identifiers are, and that without skeleton
     * there is no skeleton root and the skin has the identifier of the controller.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenJointsAreIdentifiers_findsThemByIdentifier() throws Exception {
        final var model = read(document(skinController("c", "", "g", true, TWO_JOINTS, List.of("a", "b"), null),
                "<node sid=\"a\"/><node id=\"b\"/><node id=\"a\"/>" + instanceController("c")));

        final var scene = build(model).getSceneBuilder().build();

        final var skin = scene.getSkins().getFirst();
        assertAll(() -> assertEquals("c", skin.getName()),
                () -> assertEquals(2, skin.getJoint(0)),
                () -> assertEquals(1, skin.getJoint(1)),
                () -> assertEquals(SceneSkin.NO_SKELETON_ROOT, skin.getSkeletonRoot()));
    }

    /**
     * Verifies that a name that is not the scoped identifier of a node under the skeleton refers to an identifier,
     * and that a skeleton that does not contain all the joints is not the root.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenNameIsNotUnderTheSkeleton_findsItByIdentifier() throws Exception {
        final var model = read(document(skinController("c", "", "g", false, TWO_JOINTS, List.of("a", "b"), null),
                "<node id=\"r\"><node sid=\"a\"/></node><node sid=\"b\"/><node id=\"b\"/>"
                        + instanceController("c", "r")));

        final var scene = build(model).getSceneBuilder().build();

        final var skin = scene.getSkins().getFirst();
        assertAll(() -> assertEquals(1, skin.getJoint(0)),
                () -> assertEquals(JOINT_AT_THREE, skin.getJoint(1)),
                () -> assertEquals(SceneSkin.NO_SKELETON_ROOT, skin.getSkeletonRoot()));
    }

    /**
     * Verifies that with several skeletons each joint is searched under all of them, the first one that has a scoped
     * identifier being used, and that there is no skeleton root.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenThereAreSeveralSkeletons_usesTheFirstThatHasEachJoint() throws Exception {
        final var model = read(document(skinController("c", "", "g", false, TWO_JOINTS, List.of("a", "b"), null),
                "<node id=\"r1\"><node sid=\"a\"/></node>"
                        + "<node id=\"r2\"><node sid=\"a\"/><node sid=\"b\"/></node>"
                        + instanceController("c", "r1", "r2") + instanceController("c", "r2", "r1")));

        final var scene = build(model).getSceneBuilder().build();

        final var first = scene.getSkins().get(0);
        final var second = scene.getSkins().get(1);
        assertAll(() -> assertEquals(1, first.getJoint(0)),
                () -> assertEquals(JOINT_AT_FOUR, first.getJoint(1)),
                () -> assertEquals(SceneSkin.NO_SKELETON_ROOT, first.getSkeletonRoot()),
                () -> assertEquals(JOINT_AT_THREE, second.getJoint(0)),
                () -> assertEquals(JOINT_AT_FOUR, second.getJoint(1)));
    }

    /**
     * Verifies that instances with equal scoped identifiers in two skeletons get the joints of their own skeleton, and
     * that those with the same skeleton share the skin.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenSkeletonsHaveEqualScopedIdentifiers_sharesSkinsOfTheSameSkeleton() throws Exception {
        final var model = read(document(skinController("c", "", "g", false, FIRST_JOINT, List.of("a"), null),
                "<node id=\"r1\"><node sid=\"a\"/></node><node id=\"r2\"><node sid=\"a\"/></node>"
                        + instanceController("c", "r1") + instanceController("c", "r2")
                        + instanceController("c", "r1")));

        final var hierarchy = build(model);
        final var scene = hierarchy.getSceneBuilder().build();

        final var placements = hierarchy.getPlacements();
        assertAll(() -> assertEquals(2, scene.getSkins().size()),
                () -> assertEquals(1, scene.getSkins().get(0).getJoint(0)),
                () -> assertEquals(JOINT_AT_THREE, scene.getSkins().get(1).getJoint(0)),
                () -> assertSame(placements.get(0).skinning().skin(), placements.get(2).skinning().skin()));
    }

    /**
     * Verifies that with copies of the joints made by {@code instance_node} each instance gets the copy that shares
     * its deepest ancestor, and the first one in a tie.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenJointsAreCopied_usesTheNearestCopy() throws Exception {
        final var character = "<node><instance_node url=\"#skeleton\"/>" + instanceController("c", "skeleton")
                + "</node>";
        final var model = read(document(skinController("c", "", "g", false, FIRST_JOINT, List.of("a"), null),
                "<node id=\"skeleton\"><node sid=\"a\"/></node>" + character + character
                        + instanceController("c", "skeleton")));

        final var scene = build(model).getSceneBuilder().build();

        final var skins = scene.getSkins();
        assertEquals(COPIED_SKINS, skins.size());
        assertAll(() -> assertEquals(scene.getNode(skins.get(0).getSkeletonRoot()).getParent(), scene.getNode(2)),
                () -> assertEquals(skins.get(0).getSkeletonRoot() + 1, skins.get(0).getJoint(0)),
                () -> assertEquals(scene.getNode(skins.get(1).getSkeletonRoot()).getParent(),
                        scene.getNode(SECOND_CHARACTER)),
                () -> assertEquals(skins.get(1).getSkeletonRoot() + 1, skins.get(1).getJoint(0)),
                () -> assertEquals(1, skins.get(2).getJoint(0)));
    }

    /**
     * Verifies that the bind shape is one more joint: a root node without name and with the identity as transform and
     * as inverse bind matrix, so that its vertices do not follow the node of the instance, and that instances in
     * different nodes share the skin.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenSkinUsesBindShape_addsAnIdentityRootNodeAsJoint() throws Exception {
        final var model = read(document(
                skinController("c", "", "g", false, WITH_BIND_SHAPE, List.of("a"), TRANSLATION_ROWS),
                "<node sid=\"a\"/>" + instanceController("c") + instanceController("c")));

        final var scene = build(model).getSceneBuilder().build();

        final var matrix = new double[MATRIX_VALUES];
        final var skin = scene.getSkins().getFirst();
        skin.getInverseBindMatrix(1, matrix, 0);
        final var bindShape = scene.getNode(skin.getJoint(1));
        assertAll(() -> assertEquals(1, scene.getSkins().size()),
                () -> assertEquals(0, skin.getJoint(0)),
                () -> assertEquals(JOINT_AT_THREE, bindShape.getIndex()),
                () -> assertEquals(JOINT_AT_FOUR, scene.getNodeCount()),
                () -> assertNull(bindShape.getParent()),
                () -> assertNull(bindShape.getName()),
                () -> assertArrayEquals(IDENTITY, matrixOf(bindShape), TOLERANCE),
                () -> assertArrayEquals(IDENTITY, matrix, TOLERANCE));
    }

    /**
     * Verifies that a joint whose scoped identifier is not under the skeleton of the instance, and that is not an
     * identifier either, is found in the rest of the scene, so that a wrong skeleton does not make the reading fail.
     *
     * @param skeleton identifier of the skeleton: a node without joints, or one that does not exist.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"r", "missing"})
    void build_whenSkeletonDoesNotContainTheJoint_findsItInTheScene(final String skeleton) throws Exception {
        final var model = read(document(skinController("c", "", "g", false, FIRST_JOINT, List.of("a"), null),
                "<node id=\"r\"/><node sid=\"a\"/>" + instanceController("c", skeleton)));

        final var scene = build(model).getSceneBuilder().build();

        final var skin = scene.getSkins().getFirst();
        assertAll(() -> assertEquals(1, skin.getJoint(0)),
                () -> assertEquals(SceneSkin.NO_SKELETON_ROOT, skin.getSkeletonRoot()));
    }

    /**
     * Verifies that the checks of nodes against skeletons have a limit, so that many nodes with one scoped identifier
     * and many instances with different skeletons cannot take a time that the size of the document does not limit.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenSkeletonsNeedTooManyChecks_throwsGeometryDataException() throws Exception {
        final var nodes = new StringBuilder();
        for (var i = 0; i < CHECKED_NODES; i++) {
            nodes.append("<node id=\"s").append(i).append("\" sid=\"a\"/>");
        }
        for (var i = 0; i < CHECKED_NODES; i++) {
            nodes.append(instanceController("c", "s" + i));
        }
        final var document = document(skinController("c", "", "g", false, FIRST_JOINT, List.of("a"), null),
                nodes.toString());

        // reading an animated document builds its hierarchy
        final var error = assertThrows(GeometryDataException.class, () -> read(document));

        assertTrue(error.getMessage().contains(String.valueOf(COLLADAJointFinder.MAX_SEARCH_CHECKS)),
                error.getMessage());
    }

    /**
     * Verifies that without inverse bind matrices all of them are the identity, with the bind shape too.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenSkinHasNoInverseBindMatrices_usesIdentities() throws Exception {
        final var model = read(document(skinController("c", "", "g", false, WITH_BIND_SHAPE, List.of("a"), null),
                "<node sid=\"a\"/>" + instanceController("c")));

        final var scene = build(model).getSceneBuilder().build();

        final var matrix = new double[MATRIX_VALUES];
        scene.getSkins().getFirst().getInverseBindMatrix(0, matrix, 0);
        assertArrayEquals(IDENTITY, matrix, TOLERANCE);
    }

    /**
     * Verifies that a morph sets the weights of the node of its instance, and that further morphs of the node go to
     * identity children.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenNodeHasTwoMorphs_addsAChildForTheSecond() throws Exception {
        final var model = read(document(morphController("m", "g", "h h") + morphController("n", "g", "h"),
                "<node name=\"N\"><instance_controller url=\"#m\"/><instance_controller url=\"#n\"/></node>"));

        final var hierarchy = build(model);
        final var scene = hierarchy.getSceneBuilder().build();

        final var placements = hierarchy.getPlacements();
        assertAll(() -> assertEquals(2, scene.getNodeCount()),
                () -> assertEquals("N", scene.getNode(1).getName()),
                () -> assertSame(scene.getNode(0), scene.getNode(1).getParent()),
                () -> assertEquals(List.of(0), hierarchy.getMorphNodes("m")),
                () -> assertEquals(List.of(1), hierarchy.getMorphNodes("n")),
                () -> assertEquals(List.of(), hierarchy.getMorphNodes("x")),
                () -> assertEquals(1, placements.get(1).node()),
                () -> assertArrayEquals(new double[]{1, 1}, scene.getNode(0).getMorphWeights(), TOLERANCE),
                () -> assertArrayEquals(new double[]{1}, scene.getNode(1).getMorphWeights(), TOLERANCE),
                () -> assertEquals(2, placements.getFirst().morphing().targets().size()),
                () -> assertNull(placements.getFirst().skinning()));
    }

    /**
     * Verifies that a skin of a morph deforms with both, through a controller that does not deform, whose bind shape
     * is composed.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenSkinOfMorph_deformsWithBoth() throws Exception {
        final var model = read(document(skinController("c", "", "rigid", false, FIRST_JOINT, List.of("a"), null)
                + "<controller id=\"rigid\"><skin source=\"#m\"><bind_shape_matrix>" + TRANSLATION_ROWS
                + "</bind_shape_matrix></skin></controller>" + morphController("m", "g", "h"),
                "<node sid=\"a\"/>" + instanceController("c")));

        final var hierarchy = build(model);

        final var placement = hierarchy.getPlacements().getFirst();
        assertAll(() -> assertNotNull(placement.skinning()),
                () -> assertNotNull(placement.morphing()),
                () -> assertArrayEquals(TRANSLATION, placement.bindShape(), TOLERANCE),
                () -> assertEquals(List.of(1), hierarchy.getMorphNodes("m")));
    }

    /**
     * Verifies that chains that cannot be represented are rejected, naming the controller.
     *
     * @param controllers controllers, the first of which is instanced.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @MethodSource("unsupportedChains")
    void build_whenInnerControllerDeforms_throwsGeometryDataException(final String controllers) throws Exception {
        final var xml = document(controllers, "<node sid=\"a\"/>" + instanceController("c"));

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertTrue(e.getMessage().startsWith("The controller c: its source d also deforms"), e.getMessage());
    }

    /**
     * Verifies that a joint that is not in the scene is rejected.
     */
    @Test
    void build_whenJointDoesNotExist_throwsGeometryDataException() {
        final var xml = document(skinController("c", "", "g", true, FIRST_JOINT, List.of("a"), null),
                "<node sid=\"a\"/>" + instanceController("c"));

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertEquals("The controller c: the joint a is not in the scene", e.getMessage());
    }

    /**
     * Verifies that a morph target that does not exist is rejected.
     */
    @Test
    void build_whenTargetDoesNotExist_throwsGeometryDataException() {
        final var xml = document(morphController("m", "g", "missing"), instanceController("m"));

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertEquals("The controller m: the geometry missing does not exist", e.getMessage());
    }

    /**
     * Verifies that a skin with another number of positions than its geometry is rejected with both numbers.
     */
    @Test
    void build_whenSkinHasAnotherNumberOfPositions_throwsGeometryDataException() {
        final var xml = document(skinController("c", "", "four", false, FIRST_JOINT, List.of("a"), null),
                "<node sid=\"a\"/>" + instanceController("c"));

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertEquals("The controller c: the geometry four has " + FOUR_POSITIONS + " positions and the skin has 3",
                e.getMessage());
    }

    /**
     * Verifies that a target with another number of positions than the geometry is rejected with both numbers.
     */
    @Test
    void build_whenTargetHasAnotherNumberOfPositions_throwsGeometryDataException() {
        final var xml = document(morphController("m", "g", "h four"), instanceController("m"));

        final var e = assertThrows(GeometryDataException.class, () -> read(xml));

        assertEquals("The controller m: the geometry g has 3 positions and the target four has " + FOUR_POSITIONS,
                e.getMessage());
    }

    /**
     * Verifies that the searches of joints up to the limit are accepted, and one more is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenThereAreTooManyJoints_throwsGeometryDataException() throws Exception {
        final var controller = skinController("c", "", "g", false, FIRST_JOINT,
                Collections.nCopies(LIMIT_JOINTS, "a"), null);
        // two nodes with the name, so that each instance has to search its joints
        final var joints = "<node sid=\"a\"/><node sid=\"a\"/>";

        final var model = read(document(controller, joints + instanceController("c").repeat(LIMIT_INSTANCES)));
        final var xml = document(controller, joints + instanceController("c").repeat(LIMIT_INSTANCES + 1));

        assertEquals(1, build(model).getSceneBuilder().build().getSkins().size());
        final var e = assertThrows(GeometryDataException.class, () -> read(xml));
        assertTrue(e.getMessage().contains(String.valueOf(COLLADAHierarchy.MAX_SKIN_JOINTS)), e.getMessage());
    }

    /**
     * Verifies that joints that are found once are not counted again for other instances.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void build_whenManyInstancesShareASkin_countsItsJointsOnce() throws Exception {
        final var controller = skinController("c", "", "g", false, FIRST_JOINT,
                Collections.nCopies(LIMIT_JOINTS, "a"), null);
        final var model = read(document(controller,
                "<node sid=\"a\"/>" + instanceController("c").repeat(LIMIT_INSTANCES + 1)));

        final var scene = build(model).getSceneBuilder().build();

        assertEquals(1, scene.getSkins().size());
    }

    /**
     * Magnifications of orthographic cameras and their expected half extents.
     *
     * @return arguments.
     */
    private static Stream<Arguments> orthographicCameras() {
        return Stream.of(
                Arguments.of(Map.of(Camera.XMAG, XMAG, Camera.YMAG, YMAG, Camera.ASPECT_RATIO, ASPECT), XMAG, YMAG),
                Arguments.of(Map.of(Camera.XMAG, XMAG), XMAG, XMAG),
                Arguments.of(Map.of(Camera.YMAG, YMAG), YMAG, YMAG),
                Arguments.of(Map.of(Camera.XMAG, XMAG, Camera.ASPECT_RATIO, ASPECT), XMAG, XMAG / ASPECT),
                Arguments.of(Map.of(Camera.YMAG, YMAG, Camera.ASPECT_RATIO, ASPECT), YMAG * ASPECT, YMAG));
    }

    /**
     * Cameras with a missing or wrong value.
     *
     * @return arguments.
     */
    private static Stream<Arguments> wrongCameras() {
        final var flat = 180.0;
        final var perspective = CameraType.PERSPECTIVE;
        final var orthographic = CameraType.ORTHOGRAPHIC;
        return Stream.of(
                Arguments.of(perspective, Map.of(Camera.YFOV, YFOV)),
                Arguments.of(perspective, Map.of(Camera.ZNEAR, NEAR)),
                Arguments.of(perspective, Map.of(Camera.YFOV, flat, Camera.ZNEAR, NEAR)),
                Arguments.of(perspective, Map.of(Camera.XFOV, flat, Camera.ZNEAR, NEAR)),
                Arguments.of(perspective, Map.of(Camera.XFOV, flat, Camera.YFOV, YFOV, Camera.ZNEAR, NEAR)),
                Arguments.of(perspective, Map.of(Camera.XFOV, -XFOV, Camera.YFOV, YFOV, Camera.ZNEAR, NEAR)),
                Arguments.of(perspective, Map.of(Camera.YFOV, YFOV, Camera.ZNEAR, NEAR, Camera.ZFAR, Double.NaN)),
                Arguments.of(perspective, Map.of(Camera.XFOV, XFOV, Camera.YFOV, YFOV, Camera.ZNEAR, NEAR,
                        Camera.ASPECT_RATIO, -ASPECT)),
                Arguments.of(perspective, Map.of(Camera.YFOV, YFOV, Camera.ZNEAR, NEAR,
                        Camera.ASPECT_RATIO, Double.POSITIVE_INFINITY)),
                Arguments.of(orthographic, Map.of(Camera.XMAG, XMAG, Camera.ZNEAR, NEAR)),
                Arguments.of(orthographic, Map.of(Camera.XMAG, XMAG, Camera.ZFAR, FAR)),
                Arguments.of(orthographic, Map.of(Camera.ZNEAR, NEAR, Camera.ZFAR, FAR)),
                Arguments.of(orthographic, Map.of(Camera.XMAG, -XMAG, Camera.ZNEAR, NEAR, Camera.ZFAR, FAR)),
                Arguments.of(orthographic, Map.of(Camera.XMAG, XMAG, Camera.ASPECT_RATIO, 0.0, Camera.ZNEAR, NEAR,
                        Camera.ZFAR, FAR)));
    }

    /**
     * Kinds of instances.
     *
     * @return kinds.
     */
    private static Stream<InstanceKind> missingReferences() {
        return Stream.of(InstanceKind.values());
    }

    /**
     * Creates the visual scene and the scene that uses it.
     *
     * @param nodes nodes.
     * @return XML.
     */
    private static String scene(final String nodes) {
        return "<library_visual_scenes><visual_scene id=\"vs\">" + nodes + "</visual_scene></library_visual_scenes>"
                + "<scene><instance_visual_scene url=\"#vs\"/></scene>";
    }

    /**
     * Gets libraries of controllers whose chains are not supported: c has d as source and both deform.
     *
     * @return controllers.
     */
    private static Stream<String> unsupportedChains() {
        final var innerSkin = skinController("d", "", "g", false, FIRST_JOINT, List.of("a"), null);
        final var innerMorph = morphController("d", "g", "h");
        return Stream.of(
                skinController("c", "", "d", false, FIRST_JOINT, List.of("a"), null) + innerSkin,
                morphController("c", "d", "h") + innerSkin,
                morphController("c", "d", "h") + innerMorph);
    }

    /**
     * Creates a document with the geometries g and h of three positions and four of four.
     *
     * @param controllers controllers.
     * @param nodes       nodes of the scene.
     * @return content of the document.
     */
    private static String document(final String controllers, final String nodes) {
        final var four = MESH.replace("count=\"9\">", "count=\"12\">1 1 1 ")
                .replace("count=\"3\" stride", "count=\"" + FOUR_POSITIONS + "\" stride");
        return "<library_geometries><geometry id=\"g\">" + MESH + "</geometry><geometry id=\"h\">" + MESH
                + "</geometry><geometry id=\"four\">" + four + "</geometry></library_geometries>"
                + "<library_controllers>" + controllers + "</library_controllers>" + scene(nodes);
    }

    /**
     * Creates a node with an instance of a controller.
     *
     * @param controller identifier of the controller.
     * @param skeletons  identifiers of the nodes of the skeletons.
     * @return XML.
     */
    private static String instanceController(final String controller, final String... skeletons) {
        final var content = new StringBuilder();
        for (final var skeleton : skeletons) {
            content.append("<skeleton>#").append(skeleton).append("</skeleton>");
        }
        return "<node><instance_controller url=\"#" + controller + "\">" + content + "</instance_controller></node>";
    }

    /**
     * Creates a skin of three positions.
     *
     * @param id         identifier.
     * @param attributes other attributes of the controller.
     * @param source     identifier of the source.
     * @param byId       true if the joints are identifiers.
     * @param v          joint and weight of each position.
     * @param joints     names of the joints.
     * @param rows       inverse bind matrix of every joint by rows, or null to have none.
     * @return XML.
     */
    // the tests describe each part of a skin that they change
    @SuppressWarnings("checkstyle:ParameterNumber")
    private static String skinController(final String id, final String attributes, final String source,
                                         final boolean byId, final String v, final List<String> joints,
                                         final String rows) {
        final var array = byId ? "IDREF_array" : "Name_array";
        final var accessor = "<technique_common><accessor count=\"" + joints.size() + "\"";
        var matrices = "";
        var input = "";
        if (rows != null) {
            matrices = "<source id=\"" + id + "m\"><float_array>" + (rows + " ").repeat(joints.size())
                    + "</float_array>" + accessor + " stride=\"16\"/></technique_common></source>";
            input = "<input semantic=\"INV_BIND_MATRIX\" source=\"#" + id + "m\"/>";
        }
        return "<controller id=\"" + id + "\"" + attributes + "><skin source=\"#" + source + "\"><source id=\"" + id
                + "j\"><" + array + ">" + String.join(" ", joints) + "</" + array + ">" + accessor
                + "/></technique_common></source><source id=\"" + id + "w\"><float_array>1</float_array>"
                + "<technique_common><accessor count=\"1\"/></technique_common></source>" + matrices
                + "<joints><input semantic=\"JOINT\" source=\"#" + id + "j\"/>" + input + "</joints>"
                + "<vertex_weights count=\"3\"><input semantic=\"JOINT\" source=\"#" + id + "j\" offset=\"0\"/>"
                + "<input semantic=\"WEIGHT\" source=\"#" + id + "w\" offset=\"1\"/><vcount>1 1 1</vcount><v>" + v
                + "</v></vertex_weights></skin></controller>";
    }

    /**
     * Creates a morph whose weights are 1.
     *
     * @param id      identifier.
     * @param source  identifier of the source.
     * @param targets identifiers of the targets, separated by spaces.
     * @return XML.
     */
    private static String morphController(final String id, final String source, final String targets) {
        final var count = targets.split(" ").length;
        final var accessor = "<technique_common><accessor count=\"" + count + "\"/></technique_common></source>";
        return "<controller id=\"" + id + "\"><morph source=\"#" + source + "\"><source id=\"" + id + "t\">"
                + "<IDREF_array>" + targets + "</IDREF_array>" + accessor + "<source id=\"" + id + "w\">"
                + "<float_array>" + "1 ".repeat(count) + "</float_array>" + accessor
                + "<targets><input semantic=\"MORPH_TARGET\" source=\"#" + id + "t\"/>"
                + "<input semantic=\"MORPH_WEIGHT\" source=\"#" + id + "w\"/></targets></morph></controller>";
    }

    /**
     * Creates a node that instances the geometry with a material bound to its symbol and another one to a symbol that
     * the mesh does not use.
     *
     * @param used   material of the symbol of the mesh.
     * @param unused material of the other symbol.
     * @return XML.
     */
    private static String instance(final String used, final String unused) {
        return "<node><instance_geometry url=\"#g\"><bind_material><technique_common>"
                + "<instance_material symbol=\"SYMBOL\" target=\"#" + used + "\"/>"
                + "<instance_material symbol=\"OTHER\" target=\"#" + unused + "\"/>"
                + "</technique_common></bind_material></instance_geometry></node>";
    }

    /**
     * Reads a document with animated reading enabled.
     *
     * @param body content of the document.
     * @return model.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be read.
     */
    private static COLLADAModel read(final String body) throws IOException, GeometryDataException {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        final var document = "<COLLADA xmlns=\"http://www.collada.org/2005/11/COLLADASchema\" version=\"1.4.1\">"
                + body + "</COLLADA>";
        try (var ignored = reader.read(new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)))) {
            return reader.getModel();
        }
    }

    /**
     * Creates a model whose visual scene has the given root nodes.
     *
     * @param roots root nodes.
     * @return model.
     */
    private static COLLADAModel model(final Node... roots) {
        final var model = new COLLADAModel();
        model.setSceneId(SCENE);
        model.getVisualScenes().put(SCENE, List.of(roots));
        return model;
    }

    /**
     * Creates a node without transformations.
     *
     * @param id        identifier, or null.
     * @param instances instances.
     * @param cameras   identifiers of cameras.
     * @param children  children.
     * @return node.
     */
    private static Node node(final String id, final List<NodeInstance> instances, final List<String> cameras,
                             final List<Node> children) {
        return new Node(id, null, new double[MATRIX_VALUES], List.of(), Map.of(), instances, cameras,
                new ArrayList<>(children));
    }

    /**
     * Creates the values of a camera.
     *
     * @param values numbers by name of element.
     * @return values.
     */
    private static Map<String, CameraValue> values(final Map<String, Double> values) {
        final var result = new HashMap<String, CameraValue>();
        values.forEach((name, value) -> result.put(name, new CameraValue(value, null)));
        return result;
    }

    /**
     * Creates a perspective camera without name.
     *
     * @param values values.
     * @return camera.
     */
    private static Camera perspectiveCamera(final Map<String, Double> values) {
        return new Camera(null, CameraType.PERSPECTIVE, values(values));
    }

    /**
     * Creates an orthographic camera without name.
     *
     * @param values values.
     * @return camera.
     */
    private static Camera orthographicCamera(final Map<String, Double> values) {
        return new Camera(null, CameraType.ORTHOGRAPHIC, values(values));
    }

    /**
     * Builds the hierarchy of a model.
     *
     * @param model model.
     * @return hierarchy.
     * @throws GeometryDataException if it cannot be built.
     */
    private static COLLADAHierarchy build(final COLLADAModel model) throws GeometryDataException {
        return COLLADAHierarchy.build(model, new COLLADAMaterialBuilder(model));
    }

    /**
     * Gets the camera of the scene of a document that instances it.
     *
     * @param camera camera of the document.
     * @return camera of the scene.
     * @throws GeometryDataException if it is wrong.
     */
    private static SceneCamera camera(final Camera camera) throws GeometryDataException {
        final var model = model(node("a", List.of(), List.of(CAMERA), List.of()));
        model.getCameras().put(CAMERA, camera);
        final var scene = build(model).getSceneBuilder().build();
        return scene.getCameras().getFirst();
    }

    /**
     * Gets the local matrix of a node.
     *
     * @param node node.
     * @return matrix in column-major order.
     */
    private static double[] matrixOf(final SceneNode node) {
        final var result = new double[MATRIX_VALUES];
        node.getLocalTransform().getMatrix(result, 0);
        return result;
    }
}
