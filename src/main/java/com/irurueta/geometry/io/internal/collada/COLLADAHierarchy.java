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
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Camera;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.CameraType;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Controller;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Geometry;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Node;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.NodeInstance;
import com.irurueta.geometry.io.internal.core.StagedDeformation.Influences;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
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
 *     <li>A chain of controllers can deform with a skin, a morph, or a skin of a morph; the other controllers of the
 *     chain only add their bind shapes. A node with several morphs has an identity child for each one after the first,
 *     which carries its weights.</li>
 *     <li>Skins are added once all the nodes are part of the scene, with the joints that {@link COLLADAJointFinder}
 *     finds. Instances with the same controller and joints share the skin.</li>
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
     * Maximum total number of joints of all skins, so that a small file cannot expand without end. The joints of an
     * instance that have to be searched again, because a name refers to several nodes, count again even if the skin
     * ends up being shared.
     */
    static final int MAX_SKIN_JOINTS = 1_048_576;

    /**
     * Node of a search of joints whose result does not depend on the node of the instance.
     */
    private static final int ANY_NODE = -1;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Distance between two consecutive diagonal elements of a matrix.
     */
    private static final int DIAGONAL_STEP = 5;

    /**
     * Start of the messages of controllers.
     */
    private static final String THE_CONTROLLER = "The controller ";

    /**
     * Part of the messages that introduces a geometry.
     */
    private static final String THE_GEOMETRY = "the geometry ";

    /**
     * End of the messages of elements that do not exist.
     */
    private static final String DOES_NOT_EXIST = " does not exist";

    /**
     * Verb of the messages about numbers of positions.
     */
    private static final String HAS = " has ";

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
     * Index of the nodes of the scene, to find the joints of the skins.
     */
    private final COLLADAJointFinder finder = new COLLADAJointFinder();

    /**
     * Skins of placements that are pending until all the nodes are part of the scene.
     */
    private final List<PendingSkin> pendingSkins = new ArrayList<>();

    /**
     * Indices of the nodes that have morph weights.
     */
    private final Set<Integer> morphedNodes = new HashSet<>();

    /**
     * Indices of the nodes that carry the weights of each morph controller, by identifier.
     */
    private final Map<String, List<Integer>> morphNodes = new HashMap<>();

    /**
     * Targets and weights of each morph controller, by identifier.
     */
    private final Map<String, Morphing> morphings = new HashMap<>();

    /**
     * Pairs of controller and geometry whose numbers of positions have been checked.
     */
    private final Set<List<String>> checkedPositions = new HashSet<>();

    /**
     * Total number of joints of the searches of the skins.
     */
    private long skinJoints;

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
     * Index of the node of the bind shape, or -1 until a skin needs it.
     */
    private int bindShapeNode = -1;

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
        return Collections.unmodifiableList(finder.getNodes(id));
    }

    /**
     * Gets the indices of the nodes of the scene that carry the weights of a morph controller.
     *
     * @param controllerId identifier of the controller.
     * @return indices, empty if the controller is not instanced.
     */
    List<Integer> getMorphNodes(final String controllerId) {
        return Collections.unmodifiableList(morphNodes.getOrDefault(controllerId, List.of()));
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
                final var node = addNode(geometry.name(), Scene.NO_PARENT, NodeTransform.IDENTITY, null, null);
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
        addSkins();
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
        // a repeated identifier only refers to the node that the model keeps
        final var referencedId = id != null && model.getNodes().get(id) == node ? id : null;
        final var index = addNode(name, parent, NodeTransform.ofOperations(node.operations()), referencedId,
                node.sid());
        addCameras(node, index, name);
        for (final var instance : node.instances()) {
            switch (instance.kind()) {
                case GEOMETRY -> {
                    countVisit();
                    place(new Placement(index, node.name(), geometry(instance.target()), null, instance.bindings()));
                }
                case CONTROLLER -> {
                    countVisit();
                    placeController(instance, index, node.name(), name);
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
        finder.close(index);
    }

    /**
     * Adds a node to the scene and to the index of nodes.
     *
     * @param name      name, or null.
     * @param parent    index of the parent, or {@link Scene#NO_PARENT}.
     * @param transform local transform.
     * @param id        identifier that refers to the node, or null.
     * @param sid       scoped identifier, or null.
     * @return index of the node.
     */
    private int addNode(final String name, final int parent, final NodeTransform transform, final String id,
                        final String sid) {
        final var index = sceneBuilder.addNode(name, parent, transform);
        finder.add(parent, id, sid);
        return index;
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
                target = addNode(name, index, NodeTransform.IDENTITY, null, null);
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
     * Adds the instance of a controller, following its sources up to a geometry, composing their bind shapes and
     * finding what deforms it.
     *
     * @param instance  instance of the controller.
     * @param node      index of the node in the scene.
     * @param name      name of the node in the document, or null.
     * @param childName name of the child that is added if the node already has a morph.
     * @throws GeometryDataException if a reference does not exist, there is a cycle of controllers, the chain cannot be
     *                               represented or a number of positions is wrong.
     */
    private void placeController(final NodeInstance instance, final int node, final String name,
                                 final String childName) throws GeometryDataException {
        double[] bindShape = null;
        var id = instance.target();
        String skinId = null;
        Controller skin = null;
        String morphId = null;
        Controller morph = null;
        final var seen = new HashSet<String>();
        var controller = model.getControllers().get(id);
        while (controller != null) {
            if (!seen.add(id)) {
                throw new GeometryDataException(THE_CONTROLLER + id + " refers to itself");
            }
            final var shape = controller.bindShape();
            if (shape != null) {
                bindShape = bindShape == null ? shape : GLTFScene.multiply(bindShape, shape);
            }
            if (controller.skin() != null) {
                checkInnermost(skinId != null ? skinId : morphId, id);
                skinId = id;
                skin = controller;
            }
            if (controller.morph() != null) {
                checkInnermost(morphId, id);
                morphId = id;
                morph = controller;
            }
            id = controller.source();
            controller = model.getControllers().get(id);
        }
        final var geometry = geometry(id);
        if (skin != null && checkedPositions.add(Arrays.asList(skinId, id))) {
            checkPositions(skinId, id, geometry, skin.skin().positionCount(), "the skin");
        }
        final var morphing = morph != null ? morphing(morphId, morph, id, geometry) : null;
        final var target = morphing != null ? morphNode(node, childName, morphId, morphing) : node;
        place(new Placement(target, name, geometry, bindShape, instance.bindings(), null, morphing));
        if (skin != null) {
            pendingSkins.add(new PendingSkin(placements.size() - 1, skinId, skin, instance.skeletons(), node));
        }
    }

    /**
     * Gets the targets and weights of a morph controller, checking the positions of its targets against those of the
     * geometry that it deforms.
     *
     * @param controllerId identifier of the controller.
     * @param controller   controller.
     * @param geometryId   identifier of the geometry.
     * @param geometry     geometry.
     * @return targets and weights.
     * @throws GeometryDataException if a target does not exist or has another number of positions.
     */
    private Morphing morphing(final String controllerId, final Controller controller, final String geometryId,
                              final Geometry geometry) throws GeometryDataException {
        var result = morphings.get(controllerId);
        if (result == null) {
            final var targets = new ArrayList<Geometry>();
            for (final var targetId : controller.morph().targets()) {
                final var target = model.getGeometries().get(targetId);
                if (target == null) {
                    throw new GeometryDataException(THE_CONTROLLER + controllerId + SEPARATOR + THE_GEOMETRY + targetId
                            + DOES_NOT_EXIST);
                }
                targets.add(target);
            }
            result = new Morphing(controller.morph().relative(), controller.morph().weights(), targets);
            morphings.put(controllerId, result);
        }
        if (checkedPositions.add(Arrays.asList(controllerId, geometryId))) {
            final var targetIds = controller.morph().targets();
            for (var i = 0; i < targetIds.size(); i++) {
                checkPositions(controllerId, geometryId, geometry, positionCount(result.targets().get(i)),
                        "the target " + targetIds.get(i));
            }
        }
        return result;
    }

    /**
     * Sets the weights of a morph to a node, or to a new child of it if it already has a morph.
     *
     * @param node         index of the node of the instance.
     * @param childName    name of the child.
     * @param controllerId identifier of the morph controller.
     * @param morphing     targets and weights.
     * @return index of the node that has the weights.
     * @throws GeometryDataException if there are too many nodes.
     */
    private int morphNode(final int node, final String childName, final String controllerId, final Morphing morphing)
            throws GeometryDataException {
        var target = node;
        if (morphedNodes.contains(node)) {
            countVisit();
            target = addNode(childName, node, NodeTransform.IDENTITY, null, null);
        }
        morphedNodes.add(target);
        sceneBuilder.setNodeMorphWeights(target, morphing.weights());
        morphNodes.computeIfAbsent(controllerId, key -> new ArrayList<>()).add(target);
        return target;
    }

    /**
     * Adds the skins of the instances, once all their joints are part of the scene.
     *
     * @throws GeometryDataException if a joint is not in the scene or there are too many joints.
     */
    private void addSkins() throws GeometryDataException {
        final var searches = new HashMap<JointSearch, Integer>();
        final var unambiguous = new HashMap<JointSearch, int[]>();
        final var skins = new HashMap<SkinKey, Integer>();
        final var indexed = new HashMap<Integer, SceneSkin>();
        for (final var pending : pendingSkins) {
            final var skin = pending.controller().skin();
            var search = new JointSearch(pending.controllerId(), pending.skeletons(), ANY_NODE);
            var index = searches.get(search);
            if (index == null) {
                search = new JointSearch(pending.controllerId(), pending.skeletons(), pending.node());
                index = searches.get(search);
            }
            if (index == null) {
                countJoints(pending.controllerId(), skin);
                final var anyNode = new JointSearch(pending.controllerId(), pending.skeletons(), ANY_NODE);
                var joints = unambiguous.get(anyNode);
                if (joints == null) {
                    joints = new int[skin.joints().size()];
                    if (!findJoints(pending, joints)) {
                        unambiguous.put(anyNode, joints);
                    }
                }
                // the result only depends on the node of the instance when a name has several candidates
                if (unambiguous.containsKey(anyNode)) {
                    search = anyNode;
                }
                index = addSkin(pending, joints, skins, indexed);
                searches.put(search, index);
            }
            final var placement = placements.get(pending.placement());
            placements.set(pending.placement(), new Placement(placement.node(), placement.name(),
                    placement.geometry(), placement.bindShape(), placement.bindings(),
                    new Skinning(indexed.get(index), skin.influences()), placement.morphing()));
        }
    }

    /**
     * Counts the joints of a search.
     *
     * @param controllerId identifier of the skin controller.
     * @param skin         skin.
     * @throws GeometryDataException if there are too many joints.
     */
    private void countJoints(final String controllerId, final COLLADAModel.Skin skin) throws GeometryDataException {
        skinJoints += skin.joints().size() + (skin.usesBindShape() ? 1 : 0);
        if (skinJoints > MAX_SKIN_JOINTS) {
            throw new GeometryDataException(THE_CONTROLLER + controllerId + SEPARATOR + "the skins have more than "
                    + MAX_SKIN_JOINTS + " joints");
        }
    }

    /**
     * Finds the nodes of the joints of a skin.
     *
     * @param pending instance of the skin.
     * @param joints  receives the index of the node of each joint.
     * @return true if some name refers to several nodes, so that the result depends on the node of the instance.
     * @throws GeometryDataException if a joint is not in the scene.
     */
    private boolean findJoints(final PendingSkin pending, final int[] joints) throws GeometryDataException {
        final var skin = pending.controller().skin();
        var ambiguous = false;
        for (var i = 0; i < joints.length; i++) {
            final var name = skin.joints().get(i);
            final var candidates = finder.candidates(name, skin.byId(), pending.skeletons());
            if (candidates.length == 0) {
                throw new GeometryDataException(THE_CONTROLLER + pending.controllerId() + SEPARATOR + "the joint "
                        + name + " is not in the scene");
            }
            ambiguous |= candidates.length > 1;
            joints[i] = finder.nearest(candidates, pending.node());
        }
        return ambiguous;
    }

    /**
     * Adds the skin of an instance to the scene, unless there is one with the same controller and joints.
     *
     * @param pending instance of the skin.
     * @param joints  nodes of the joints of the controller.
     * @param skins   indices of the skins of the scene by what identifies them.
     * @param indexed skins of the scene by index, to which the new one is added.
     * @return index of the skin in the scene.
     * @throws GeometryDataException if the node of the bind shape is needed and there are too many nodes.
     */
    private int addSkin(final PendingSkin pending, final int[] joints, final Map<SkinKey, Integer> skins,
                        final Map<Integer, SceneSkin> indexed) throws GeometryDataException {
        final var controller = pending.controller();
        final var skin = controller.skin();
        var root = SceneSkin.NO_SKELETON_ROOT;
        if (pending.skeletons().size() == 1) {
            root = finder.commonRoot(pending.skeletons().getFirst(), joints, joints.length);
        }
        var all = joints;
        if (skin.usesBindShape()) {
            all = Arrays.copyOf(joints, joints.length + 1);
            all[joints.length] = bindShapeNode();
        }
        final var key = new SkinKey(pending.controllerId(), IntBuffer.wrap(all), root);
        final var existing = skins.get(key);
        if (existing != null) {
            return existing;
        }
        final var name = controller.name() != null ? controller.name() : pending.controllerId();
        final var result = new SceneSkin(name, all, inverseBindMatrices(skin, all.length), root);
        final var index = sceneBuilder.addSkin(result);
        skins.put(key, index);
        indexed.put(index, result);
        return index;
    }

    /**
     * Gets the node of the bind shape, which is the joint of the vertices that the specification binds to the bind
     * shape (joint index -1) and of those without weights. It is a root node with the identity as transform, added
     * the first time that a skin needs it, so that those vertices stay in the space of the scene, as the vertices that
     * the joints move do, and do not follow the node of the instance.
     *
     * @return index of the node.
     * @throws GeometryDataException if there are too many nodes and instances.
     */
    private int bindShapeNode() throws GeometryDataException {
        if (bindShapeNode < 0) {
            countVisit();
            bindShapeNode = addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY, null, null);
        }
        return bindShapeNode;
    }

    /**
     * Gets the inverse bind matrices of the skin of a scene: those of the controller followed by the identity of the
     * bind shape, if it is used.
     *
     * @param skin       skin of the controller.
     * @param jointCount number of joints of the skin of the scene.
     * @return 16 values for each joint, or null if all of them are the identity.
     */
    private static double[] inverseBindMatrices(final COLLADAModel.Skin skin, final int jointCount) {
        final var matrices = skin.inverseBindMatrices();
        if (matrices == null) {
            return null;
        }
        final var result = Arrays.copyOf(matrices, jointCount * MATRIX_VALUES);
        for (var start = matrices.length; start < result.length; start += MATRIX_VALUES) {
            for (var diagonal = 0; diagonal < MATRIX_VALUES; diagonal += DIAGONAL_STEP) {
                result[start + diagonal] = 1.0;
            }
        }
        return result;
    }

    /**
     * Checks that there is nothing that deforms above a controller that deforms, other than a skin above a morph.
     *
     * @param outer identifier of the controller above that does not allow it, or null.
     * @param id    identifier of the controller that deforms.
     * @throws GeometryDataException if there is one.
     */
    private static void checkInnermost(final String outer, final String id) throws GeometryDataException {
        if (outer != null) {
            throw new GeometryDataException(THE_CONTROLLER + outer + SEPARATOR + "its source " + id
                    + " also deforms; only a skin of a morph is supported");
        }
    }

    /**
     * Checks the number of positions of a geometry against that of what deforms it.
     *
     * @param controllerId identifier of the controller.
     * @param geometryId   identifier of the geometry.
     * @param geometry     geometry.
     * @param expected     number of positions of what deforms it.
     * @param other        what deforms it, for the message.
     * @throws GeometryDataException if the numbers are different.
     */
    private static void checkPositions(final String controllerId, final String geometryId, final Geometry geometry,
                                       final long expected, final String other) throws GeometryDataException {
        var count = positionCount(geometry);
        for (final var mesh : geometry.meshes()) {
            if (count == expected) {
                count = mesh.getPositions().count();
            }
        }
        if (count != expected) {
            throw new GeometryDataException(THE_CONTROLLER + controllerId + SEPARATOR + THE_GEOMETRY + geometryId
                    + HAS + count + " positions and " + other + HAS + expected);
        }
    }

    /**
     * Gets the number of positions of the {@code vertices} element of a geometry.
     *
     * @param geometry geometry.
     * @return number of positions, 0 if it has none.
     */
    private static long positionCount(final Geometry geometry) {
        final var positions = geometry.stagedPositions();
        return positions != null ? positions.count() : 0;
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
        return new GeometryDataException("The " + kind + " " + id + DOES_NOT_EXIST);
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
     * @param skinning  skin of the instance, or null if it is not skinned.
     * @param morphing  morph of the instance, or null if it is not morphed.
     */
    record Placement(int node, String name, Geometry geometry, double[] bindShape, Map<String, String> bindings,
                     Skinning skinning, Morphing morphing) {

        /**
         * Creates an instance that nothing deforms.
         *
         * @param node      index of the node.
         * @param name      name, or null.
         * @param geometry  geometry.
         * @param bindShape bind shape, or null.
         * @param bindings  identifiers of the materials by symbol.
         */
        Placement(final int node, final String name, final Geometry geometry, final double[] bindShape,
                  final Map<String, String> bindings) {
            this(node, name, geometry, bindShape, bindings, null, null);
        }
    }

    /**
     * Skin of an instance.
     *
     * @param skin       skin of the scene.
     * @param influences joints and weights of each position, whose files belong to the model.
     */
    record Skinning(SceneSkin skin, Influences influences) {
    }

    /**
     * Morph of an instance. Instances of a controller share it.
     *
     * @param relative true if the method is {@code RELATIVE}, false if it is {@code NORMALIZED}.
     * @param weights  weight of each target.
     * @param targets  target geometries.
     */
    record Morphing(boolean relative, double[] weights, List<Geometry> targets) {
    }

    /**
     * Instance of a skin whose joints have not been searched yet.
     *
     * @param placement    index of the placement.
     * @param controllerId identifier of the skin controller.
     * @param controller   skin controller.
     * @param skeletons    identifiers of the nodes of the {@code skeleton} elements.
     * @param node         index of the node of the instance.
     */
    private record PendingSkin(int placement, String controllerId, Controller controller, List<String> skeletons,
                               int node) {
    }

    /**
     * What the result of a search of joints depends on.
     *
     * @param controllerId identifier of the skin controller.
     * @param skeletons    identifiers of the nodes of the {@code skeleton} elements.
     * @param node         index of the node of the instance, or {@link #ANY_NODE}.
     */
    private record JointSearch(String controllerId, List<String> skeletons, int node) {
    }

    /**
     * What identifies a skin of the scene.
     *
     * @param controllerId identifier of the skin controller.
     * @param joints       nodes of the joints.
     * @param skeletonRoot root of the skeleton.
     */
    private record SkinKey(String controllerId, IntBuffer joints, int skeletonRoot) {
    }
}
