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
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Camera;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.CameraType;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Geometry;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Node;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.NodeInstance;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Hierarchy of the visual scene of a {@link COLLADAModel} that has been read with animated reading enabled, as a
 * {@link Scene.Builder} to which animations can be added.
 * <ul>
 *     <li>There is a node for each visited node, whose local transform is the list of its operations, named after its
 *     {@code name} or else its {@code id}. {@code instance_node} adds a copy of the subtree as a child, and the indices
 *     of the copies of each node are kept. Nodes are visited in the order of the static reading, with the same limits
 *     and errors. Without a {@code scene} there is an identity root node for each geometry. All nodes are
 *     visible.</li>
 *     <li>Cameras that are instanced are added once. A node with several cameras has an identity child for each one
 *     after the first. Instances of cameras that do not exist, or have no projection, are ignored.</li>
 *     <li>Materials are those that the chunks use, in the order in which they are first used.</li>
 * </ul>
 * The instances of geometries are returned as {@link Placement}, so that their meshes can be staged with their nodes.
 * This class is not thread safe.
 */
final class COLLADAHierarchy {

    /**
     * Index of a camera that is not part of the scene.
     */
    static final int NO_CAMERA = -1;

    /**
     * Start of the messages of cameras with wrong values.
     */
    private static final String WRONG_CAMERA = "Wrong camera ";

    /**
     * Start of the messages of cameras with missing values.
     */
    private static final String THE_CAMERA = "The camera ";

    /**
     * Separator of the parts of a message.
     */
    private static final String SEPARATOR = ": ";

    /**
     * Document.
     */
    private final COLLADAModel model;

    /**
     * Builder of materials.
     */
    private final COLLADAMaterialBuilder materialBuilder;

    /**
     * Builder of the scene.
     */
    private final Scene.Builder sceneBuilder = new Scene.Builder();

    /**
     * Instances of geometries, in the order of the static reading.
     */
    private final List<Placement> placements = new ArrayList<>();

    /**
     * Indices of the copies of each node that has an identifier.
     */
    private final Map<String, List<Integer>> nodeCopies = new HashMap<>();

    /**
     * Indices of the materials of the scene of each effect, by identifier of the effect.
     */
    private final Map<String, List<Integer>> effectMaterials = new HashMap<>();

    /**
     * Indices of the materials already added to the scene.
     */
    private final Map<Material, Integer> materialIndices = new IdentityHashMap<>();

    /**
     * Indices of the cameras of the scene, by identifier.
     */
    private final Map<String, Integer> cameraIndices = new HashMap<>();

    /**
     * Indices of the cameras of each node of the document, so that they are resolved once whatever its copies are.
     */
    private final Map<Node, int[]> nodeCameras = new IdentityHashMap<>();

    /**
     * Identifiers of the nodes that are being visited, to find cycles.
     */
    private final Set<String> path = new HashSet<>();

    /**
     * Number of visited nodes and instances.
     */
    private int visits;

    /**
     * Constructor.
     *
     * @param model           document.
     * @param materialBuilder builder of materials.
     */
    private COLLADAHierarchy(final COLLADAModel model, final COLLADAMaterialBuilder materialBuilder) {
        this.model = model;
        this.materialBuilder = materialBuilder;
    }

    /**
     * Builds the hierarchy of a document.
     *
     * @param model           document, read with animated reading enabled.
     * @param materialBuilder builder of the materials of the chunks. It must be the one used to stage the meshes, so
     *                        that the materials of the scene are those of the chunks. It can be used before or after
     *                        this method with the same identifiers of materials, as long as the bindings of the
     *                        instances are built in the order of their maps.
     * @return hierarchy.
     * @throws GeometryDataException if a reference does not exist, there is a cycle, a limit is exceeded, or a camera
     *                               has a wrong or missing value.
     */
    static COLLADAHierarchy build(final COLLADAModel model, final COLLADAMaterialBuilder materialBuilder)
            throws GeometryDataException {
        final var hierarchy = new COLLADAHierarchy(model, materialBuilder);
        hierarchy.buildScene();
        return hierarchy;
    }

    /**
     * Gets the builder of the scene, which has the nodes, cameras and materials, and no animations.
     *
     * @return builder.
     */
    Scene.Builder getSceneBuilder() {
        return sceneBuilder;
    }

    /**
     * Gets the instances of geometries, of geometries and controllers, in the order of the static reading.
     *
     * @return instances.
     */
    List<Placement> getPlacements() {
        return Collections.unmodifiableList(placements);
    }

    /**
     * Gets the indices of the nodes of the scene that are copies of a node of the document.
     *
     * @param id identifier of the node in the document.
     * @return indices, empty if the node is not part of the scene.
     */
    List<Integer> getNodeCopies(final String id) {
        return Collections.unmodifiableList(nodeCopies.getOrDefault(id, List.of()));
    }

    /**
     * Gets the indices of the materials of the scene that use an effect.
     *
     * @param effectId identifier of the effect.
     * @return indices, empty if no material of the scene uses it.
     */
    List<Integer> getEffectMaterials(final String effectId) {
        return Collections.unmodifiableList(effectMaterials.getOrDefault(effectId, List.of()));
    }

    /**
     * Gets the index of a camera in the scene.
     *
     * @param id identifier of the camera in the document.
     * @return index, or {@link #NO_CAMERA} if the camera is not part of the scene.
     */
    int getCameraIndex(final String id) {
        return cameraIndices.getOrDefault(id, NO_CAMERA);
    }

    /**
     * Adds the nodes of the visual scene, or one for each geometry if the document has no scene.
     *
     * @throws GeometryDataException if the scene cannot be built.
     */
    private void buildScene() throws GeometryDataException {
        final var sceneId = model.getSceneId();
        if (sceneId == null) {
            for (final var geometry : model.getGeometries().values()) {
                final var node = sceneBuilder.addNode(geometry.name(), Scene.NO_PARENT, NodeTransform.IDENTITY);
                place(new Placement(node, null, geometry, null, Collections.emptyMap()));
            }
            return;
        }
        final var roots = model.getVisualScenes().get(sceneId);
        if (roots == null) {
            throw missing("visual scene", sceneId);
        }
        for (final var root : roots) {
            visit(root, Scene.NO_PARENT, 0);
        }
    }

    /**
     * Adds a node and what it contains.
     *
     * @param node   node of the document.
     * @param parent index of the parent in the scene, or {@link Scene#NO_PARENT}.
     * @param depth  depth of the node.
     * @throws GeometryDataException if a reference does not exist, there is a cycle, a limit is exceeded, or a camera
     *                               is wrong.
     */
    private void visit(final Node node, final int parent, final int depth) throws GeometryDataException {
        if (depth > COLLADASceneReader.MAX_NODE_DEPTH) {
            throw new GeometryDataException("Nodes are nested deeper than " + COLLADASceneReader.MAX_NODE_DEPTH);
        }
        countVisit();
        final var id = node.id();
        if (id != null && !path.add(id)) {
            throw new GeometryDataException("The node " + id + " contains itself");
        }
        final var name = node.name() != null ? node.name() : id;
        final var index = sceneBuilder.addNode(name, parent, NodeTransform.ofOperations(node.operations()));
        // a repeated identifier only refers to the node that the model keeps
        if (id != null && model.getNodes().get(id) == node) {
            nodeCopies.computeIfAbsent(id, key -> new ArrayList<>()).add(index);
        }
        addCameras(node, index, name);
        for (final var instance : node.instances()) {
            switch (instance.kind()) {
                case GEOMETRY -> {
                    countVisit();
                    place(new Placement(index, node.name(), geometry(instance.target()), null, instance.bindings()));
                }
                case CONTROLLER -> {
                    countVisit();
                    placeController(instance, index, node.name());
                }
                case NODE -> {
                    final var target = model.getNodes().get(instance.target());
                    if (target == null) {
                        throw missing("node", instance.target());
                    }
                    visit(target, index, depth + 1);
                }
                default -> throw new IllegalStateException();
            }
        }
        for (final var child : node.children()) {
            visit(child, index, depth + 1);
        }
        if (id != null) {
            path.remove(id);
        }
    }

    /**
     * Sets the cameras of a node.
     *
     * @param node  node of the document.
     * @param index index of the node in the scene.
     * @param name  name of the node in the scene.
     * @throws GeometryDataException if a camera is wrong or a limit is exceeded.
     */
    private void addCameras(final Node node, final int index, final String name) throws GeometryDataException {
        var cameras = nodeCameras.get(node);
        if (cameras == null) {
            cameras = resolveCameras(node);
            nodeCameras.put(node, cameras);
        }
        for (var i = 0; i < cameras.length; i++) {
            var target = index;
            if (i > 0) {
                countVisit();
                target = sceneBuilder.addNode(name, index, NodeTransform.IDENTITY);
            }
            sceneBuilder.setNodeCamera(target, cameras[i]);
        }
    }

    /**
     * Gets the indices of the cameras of a node, adding to the scene those that are not part of it yet.
     *
     * @param node node of the document.
     * @return indices of the cameras that exist.
     * @throws GeometryDataException if a camera is wrong.
     */
    private int[] resolveCameras(final Node node) throws GeometryDataException {
        final var result = new ArrayList<Integer>();
        for (final var id : node.cameras()) {
            final var camera = model.getCameras().get(id);
            if (camera == null) {
                continue;
            }
            var index = cameraIndices.get(id);
            if (index == null) {
                index = sceneBuilder.addCamera(toSceneCamera(id, camera));
                cameraIndices.put(id, index);
            }
            result.add(index);
        }
        return result.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Adds the instance of a controller, following its sources up to a geometry and composing their bind shapes.
     *
     * @param instance instance of the controller.
     * @param node     index of the node in the scene.
     * @param name     name of the node in the document, or null.
     * @throws GeometryDataException if a reference does not exist or there is a cycle of controllers.
     */
    private void placeController(final NodeInstance instance, final int node, final String name)
            throws GeometryDataException {
        double[] bindShape = null;
        var id = instance.target();
        final var seen = new HashSet<String>();
        var controller = model.getControllers().get(id);
        while (controller != null) {
            if (!seen.add(id)) {
                throw new GeometryDataException("The controller " + id + " refers to itself");
            }
            final var shape = controller.bindShape();
            if (shape != null) {
                bindShape = bindShape == null ? shape : GLTFScene.multiply(bindShape, shape);
            }
            id = controller.source();
            controller = model.getControllers().get(id);
        }
        place(new Placement(node, name, geometry(id), bindShape, instance.bindings()));
    }

    /**
     * Keeps an instance of a geometry, and adds the materials that its chunks use.
     *
     * @param placement instance.
     */
    private void place(final Placement placement) {
        placements.add(placement);
        final var bindings = placement.bindings();
        // all bindings are built in the order of the static reading, so that materials get the same identifiers
        for (final var materialId : bindings.values()) {
            materialBuilder.build(materialId);
        }
        for (final var mesh : placement.geometry().meshes()) {
            for (final var group : mesh.getGroups()) {
                final var materialId = bindings.get(group.key());
                if (materialId != null) {
                    addMaterial(materialId);
                }
            }
        }
    }

    /**
     * Adds a material to the scene, if it exists and has not been added.
     *
     * @param materialId identifier of the material in the document.
     */
    private void addMaterial(final String materialId) {
        final var material = materialBuilder.build(materialId);
        if (material != null && !materialIndices.containsKey(material)) {
            final var index = sceneBuilder.addMaterial(material);
            materialIndices.put(material, index);
            effectMaterials.computeIfAbsent(model.getMaterialEffects().get(materialId), key -> new ArrayList<>())
                    .add(index);
        }
    }

    /**
     * Gets a geometry.
     *
     * @param id identifier.
     * @return geometry.
     * @throws GeometryDataException if it does not exist.
     */
    private Geometry geometry(final String id) throws GeometryDataException {
        final var geometry = model.getGeometries().get(id);
        if (geometry == null) {
            throw missing("geometry", id);
        }
        return geometry;
    }

    /**
     * Counts a visited node or instance.
     *
     * @throws GeometryDataException if there are too many.
     */
    private void countVisit() throws GeometryDataException {
        if (++visits > COLLADASceneReader.MAX_INSTANCES) {
            throw new GeometryDataException(
                    "There are more than " + COLLADASceneReader.MAX_INSTANCES + " nodes and instances");
        }
    }

    /**
     * Converts a camera of the document.
     *
     * @param id     identifier.
     * @param camera camera.
     * @return camera of the scene.
     * @throws GeometryDataException if a value is wrong or missing.
     */
    private static SceneCamera toSceneCamera(final String id, final Camera camera) throws GeometryDataException {
        try {
            return camera.type() == CameraType.PERSPECTIVE ? perspective(id, camera) : orthographic(id, camera);
        } catch (final IllegalArgumentException e) {
            throw new GeometryDataException(WRONG_CAMERA + id + SEPARATOR + e.getMessage(), e);
        }
    }

    /**
     * Converts a perspective camera. A missing far plane is infinite.
     *
     * @param id     identifier.
     * @param camera camera.
     * @return camera of the scene.
     * @throws GeometryDataException    if a value is missing.
     * @throws IllegalArgumentException if a value is wrong.
     */
    private static SceneCamera perspective(final String id, final Camera camera) throws GeometryDataException {
        final var name = camera.name() != null ? camera.name() : id;
        final var near = required(id, camera, Camera.ZNEAR);
        final var far = value(camera, Camera.ZFAR, Double.POSITIVE_INFINITY);
        final var xfov = value(camera, Camera.XFOV, null);
        final var yfov = value(camera, Camera.YFOV, null);
        final var aspectRatio = value(camera, Camera.ASPECT_RATIO, null);
        checkMagnitude(id, Camera.ASPECT_RATIO, aspectRatio);
        if (yfov != null) {
            final var vertical = Math.toRadians(yfov);
            if (xfov != null) {
                final var horizontal = Math.toRadians(xfov);
                if (!(horizontal > 0.0 && horizontal < Math.PI)) {
                    throw wrongValue(id, Camera.XFOV, xfov);
                }
                return SceneCamera.perspective(name, vertical,
                        Math.tan(horizontal / 2.0) / Math.tan(vertical / 2.0), near, far);
            }
            return aspectRatio != null ? SceneCamera.perspective(name, vertical, aspectRatio, near, far)
                    : SceneCamera.perspective(name, vertical, near, far);
        }
        if (xfov == null) {
            throw new GeometryDataException(THE_CAMERA + id + " has no field of view");
        }
        final var horizontal = Math.toRadians(xfov);
        return aspectRatio != null
                ? SceneCamera.perspectiveHorizontal(name, horizontal, aspectRatio, near, far)
                : SceneCamera.perspectiveHorizontal(name, horizontal, near, far);
    }

    /**
     * Converts an orthographic camera, whose magnifications are half extents. A missing one is obtained from the other
     * one and the aspect ratio, which is 1 by default.
     *
     * @param id     identifier.
     * @param camera camera.
     * @return camera of the scene.
     * @throws GeometryDataException    if a value is missing or wrong.
     * @throws IllegalArgumentException if a value is wrong.
     */
    private static SceneCamera orthographic(final String id, final Camera camera) throws GeometryDataException {
        final var name = camera.name() != null ? camera.name() : id;
        final var near = required(id, camera, Camera.ZNEAR);
        final var far = required(id, camera, Camera.ZFAR);
        final var xmag = value(camera, Camera.XMAG, null);
        final var ymag = value(camera, Camera.YMAG, null);
        final var aspectRatio = value(camera, Camera.ASPECT_RATIO, null);
        checkMagnitude(id, Camera.ASPECT_RATIO, aspectRatio);
        if (xmag == null && ymag == null) {
            throw new GeometryDataException(THE_CAMERA + id + " has no magnification");
        }
        final var ratio = aspectRatio != null ? aspectRatio : 1.0;
        final var halfWidth = xmag != null ? xmag : ymag * ratio;
        final var halfHeight = ymag != null ? ymag : xmag / ratio;
        return SceneCamera.orthographic(name, halfWidth, halfHeight, near, far);
    }

    /**
     * Gets an optional value of a camera.
     *
     * @param camera       camera.
     * @param element      name of the element of the value.
     * @param defaultValue value if the camera does not have it.
     * @return value.
     */
    private static Double value(final Camera camera, final String element, final Double defaultValue) {
        final var value = camera.values().get(element);
        return value != null ? Double.valueOf(value.value()) : defaultValue;
    }

    /**
     * Gets a value that a camera must have.
     *
     * @param id      identifier of the camera.
     * @param camera  camera.
     * @param element name of the element of the value.
     * @return value.
     * @throws GeometryDataException if the camera does not have it.
     */
    private static double required(final String id, final Camera camera, final String element)
            throws GeometryDataException {
        final var value = camera.values().get(element);
        if (value == null) {
            throw new GeometryDataException(THE_CAMERA + id + " has no " + element);
        }
        return value.value();
    }

    /**
     * Checks that an optional value is positive and finite, even if it is not used.
     *
     * @param id      identifier of the camera.
     * @param element name of the element of the value.
     * @param value   value, or null.
     * @throws GeometryDataException if it is wrong.
     */
    private static void checkMagnitude(final String id, final String element, final Double value)
            throws GeometryDataException {
        if (value != null && !(value > 0.0 && Double.isFinite(value))) {
            throw wrongValue(id, element, value);
        }
    }

    /**
     * Creates the error of a wrong value of a camera.
     *
     * @param id      identifier of the camera.
     * @param element name of the element of the value.
     * @param value   value.
     * @return exception.
     */
    private static GeometryDataException wrongValue(final String id, final String element, final Double value) {
        return new GeometryDataException(WRONG_CAMERA + id + SEPARATOR + element + " is " + value);
    }

    /**
     * Creates the error of a reference to an element that does not exist.
     *
     * @param kind kind of element.
     * @param id   identifier.
     * @return exception.
     */
    private static GeometryDataException missing(final String kind, final String id) {
        return new GeometryDataException("The " + kind + " " + id + " does not exist");
    }

    /**
     * Instance of a geometry in a node of the scene.
     *
     * @param node      index of the node in the scene.
     * @param name      {@code name} of the node in the document, or null if it has none or there is no node, in which
     *                  case the chunks have the name of the geometry.
     * @param geometry  geometry.
     * @param bindShape matrix in column-major order that is applied to the vertices (the product of the bind shapes of
     *                  the controllers), or null if it is the identity.
     * @param bindings  identifiers of the materials by symbol.
     */
    record Placement(int node, String name, Geometry geometry, double[] bindShape, Map<String, String> bindings) {
    }
}
