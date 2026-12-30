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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneNode;
import com.irurueta.geometry.io.SceneSkin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Builds the JSON of the nodes, meshes, skins and cameras of a glTF document that stores a {@link Scene}.
 * <p>
 * Node {@code i} of the scene is node {@code i} of the file, and camera and skin {@code i} of the scene are those of the
 * file. The chunks of a node that have the same skin and the same morph targets (number and names) are the primitives
 * of one mesh. The mesh of the first of these groups is placed in the node itself, and each other one in an extra child
 * node with the identity transform. A chunk without node is placed in an extra root node. Extra nodes come after those
 * of the scene.
 * <p>
 * The names of the morph targets of a mesh are written in its {@code extras.targetNames}, and their rest weights in the
 * {@code weights} of the node that places it: those of the node of the scene or, when it has none, the default weights
 * of the targets of the first chunk of the mesh.
 * <p>
 * glTF requires that the joints of a skin have a common root: when they do not, their roots become children of an extra
 * node with the identity transform. It also forbids repeated joints in a skin: each repetition of a node is replaced by
 * an extra child of it with the identity transform, which keeps its pose and its own inverse bind matrix.
 * <p>
 * Chunks are added as their primitives are written; only their JSON is kept. The JSON that is returned does not change
 * between calls, as long as nothing else is added.
 */
public final class GLTFSceneNodes {

    /**
     * Skin or node index of a chunk that does not have one.
     */
    public static final int NONE = -1;

    /**
     * Number of influences of each pair of {@code JOINTS_n} and {@code WEIGHTS_n} attributes.
     */
    public static final int INFLUENCES_PER_SET = 4;

    /**
     * Largest difference with 1 of the sum of the weights of a vertex, for each weight that is not 0, that does not
     * require them to be normalised. It is the tolerance of the Khronos validator, which adds them in single precision.
     */
    private static final double WEIGHT_TOLERANCE = 2e-7;

    /**
     * Largest difference with 1 of the sum of the weights of a vertex that is due to their precision, so normalising
     * them does not lose anything.
     */
    private static final double WEIGHT_LOSS_TOLERANCE = 1e-5;

    /**
     * Largest difference of the last row of an inverse bind matrix with that of an affine transform that is due to
     * precision.
     */
    private static final double AFFINE_TOLERANCE = 1e-6;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Rows of a matrix.
     */
    private static final int ROWS = 4;

    /**
     * Separator of the items of a JSON array or object.
     */
    private static final String COMMA = ",";

    /**
     * Rotation that does not rotate (a, b, c, d), which is not written.
     */
    private static final double[] IDENTITY_ROTATION = {1.0, 0.0, 0.0, 0.0};

    /**
     * Start of a JSON object.
     */
    private static final String OPEN_BRACE = "{";

    /**
     * End of a JSON object.
     */
    private static final String CLOSE_BRACE = "}";

    /**
     * Start of a JSON array.
     */
    private static final String OPEN_BRACKET = "[";

    /**
     * End of a JSON array.
     */
    private static final String CLOSE_BRACKET = "]";

    /**
     * Start of the children of a node.
     */
    private static final String CHILDREN = "\"children\":";

    /**
     * Start of the names of the morph targets of a mesh.
     */
    private static final String TARGET_NAMES = ",\"extras\":{\"targetNames\":";

    /**
     * Start of the name of a JSON object.
     */
    private static final String NAME = "\"name\":";

    /**
     * The scene that is written.
     */
    private final Scene scene;

    /**
     * Rest transform of each node of the scene.
     */
    private final List<GLTFTransforms> transforms = new ArrayList<>();

    /**
     * JSON of the cameras.
     */
    private final List<String> cameras = new ArrayList<>();

    /**
     * Meshes, in the order of the file.
     */
    private final List<Mesh> meshes = new ArrayList<>();

    /**
     * Groups of primitives placed by each node of the scene. The first one is in the node itself.
     */
    private final List<List<Group>> groups = new ArrayList<>();

    /**
     * Nodes after those of the scene, except the common roots of joints.
     */
    private final List<ExtraNode> extraNodes = new ArrayList<>();

    /**
     * JSON of the skins.
     */
    private final List<String> skins = new ArrayList<>();

    /**
     * Sets of roots of the scene that must have a common parent because of a skin.
     */
    private final List<List<Integer>> commonRoots;

    /**
     * Nodes whose visibility is animated.
     */
    private final Set<Integer> animatedVisibility;

    /**
     * Constructor.
     *
     * @param scene scene to be written.
     * @param lost  receives {@link GeometryFeature#SCENE_HIERARCHY} for the transforms that are changed and
     *              {@link GeometryFeature#SCENE_CAMERAS} for the cameras that are changed.
     * @throws IllegalArgumentException if an argument is null.
     */
    public GLTFSceneNodes(final Scene scene, final Set<GeometryFeature> lost) {
        if (scene == null || lost == null) {
            throw new IllegalArgumentException("scene and lost must not be null");
        }
        this.scene = scene;
        for (final var node : scene.getNodes()) {
            final var transform = GLTFTransforms.rest(node.getLocalTransform(), lost);
            if (!isFinite(transform.getTranslation()) || !isFinite(transform.getScale())) {
                lost.add(GeometryFeature.SCENE_HIERARCHY);
            }
            transforms.add(transform);
            groups.add(new ArrayList<>());
        }
        for (final var camera : scene.getCameras()) {
            cameras.add(GLTFCameraWriter.toJson(camera, lost));
        }
        commonRoots = commonRoots(scene);
        animatedVisibility = scene.getAnimations().stream()
                .flatMap(animation -> animation.getChannels().stream())
                .filter(channel -> channel.getProperty() == AnimationChannel.Property.VISIBILITY)
                .map(AnimationChannel::getTargetIndex)
                .collect(Collectors.toSet());
    }

    /**
     * Gets the names and the rest weights of the morph targets of a chunk. The weights are those of its node or, when
     * the chunk has no node or its node has no weights, the default weights of the targets.
     *
     * @param node    index of the node of the chunk, or {@link #NONE}.
     * @param targets morph targets of the chunk.
     * @return names and weights.
     * @throws GeometryDataException if the node has weights and they are not as many as the targets.
     */
    public Morphing morphingOf(final int node, final List<MorphTarget> targets) throws GeometryDataException {
        final var names = targets.stream().map(MorphTarget::getName).toList();
        final var nodeWeights = node == NONE ? null : scene.getNode(node).getMorphWeights();
        if (nodeWeights == null || nodeWeights.length == 0) {
            return new Morphing(names, targets.stream().mapToDouble(MorphTarget::getDefaultWeight).toArray());
        }
        if (nodeWeights.length != targets.size()) {
            throw new GeometryDataException("The node " + node + " has " + nodeWeights.length
                    + " morph weights, but a chunk placed by it has " + targets.size() + " morph targets");
        }
        return new Morphing(names, nodeWeights);
    }

    /**
     * Adds the primitive of a chunk placed by a node of the scene.
     *
     * @param node      index of the node.
     * @param skin      index of the skin of the primitive, or {@link #NONE} if it has no joints.
     * @param morphing  names and weights of the morph targets of the primitive.
     * @param name      name of the chunk, or null.
     * @param primitive JSON of the primitive.
     * @param lost      receives {@link GeometryFeature#NAMES} if a reader will not give the chunk or its morph targets
     *                  their names, and {@link GeometryFeature#MORPH_TARGETS} if the weights of the chunk are not those
     *                  of its mesh.
     */
    public void addPrimitive(final int node, final int skin, final Morphing morphing, final String name,
                             final String primitive, final Set<GeometryFeature> lost) {
        final var nodeGroups = groups.get(node);
        var group = nodeGroups.stream()
                .filter(g -> g.skin() == skin && g.mesh().morphing.names().equals(morphing.names()))
                .findFirst().orElse(null);
        if (group == null) {
            group = new Group(skin, new Mesh(name, morphing), meshes.size());
            meshes.add(group.mesh());
            if (!nodeGroups.isEmpty()) {
                extraNodes.add(new ExtraNode(node, null, group.meshIndex(), skin, null));
            }
            nodeGroups.add(group);
            checkTargetNames(morphing, lost);
        } else if (!Arrays.equals(group.mesh().morphing.weights(), morphing.weights())) {
            lost.add(GeometryFeature.MORPH_TARGETS);
        }
        group.mesh().primitives.add(primitive);

        // readers give the name of the node or, when it has none, that of the mesh; extra nodes have no name
        final var nodeName = group == nodeGroups.getFirst() ? scene.getNode(node).getName() : null;
        final var readName = nodeName != null && !nodeName.isEmpty() ? nodeName : group.mesh().name;
        if (name != null && !name.equals(readName)) {
            lost.add(GeometryFeature.NAMES);
        }
    }

    /**
     * Adds the primitive of a chunk without node, which gets its own mesh and root node.
     *
     * @param name      name of the chunk, or null.
     * @param morphing  names and weights of the morph targets of the primitive.
     * @param primitive JSON of the primitive.
     * @param matrix    matrix of the node in column-major order, or null for the identity.
     * @param lost      receives {@link GeometryFeature#NAMES} if a reader will not give the morph targets their names.
     */
    public void addRootPrimitive(final String name, final Morphing morphing, final String primitive,
                                 final double[] matrix, final Set<GeometryFeature> lost) {
        final var mesh = new Mesh(name, morphing);
        mesh.primitives.add(primitive);
        extraNodes.add(new ExtraNode(NONE, name, meshes.size(), NONE, matrix == null ? null : matrix.clone()));
        meshes.add(mesh);
        checkTargetNames(morphing, lost);
    }

    /**
     * Checks the nodes of the scene that have morph weights, once all chunks have been added.
     *
     * @param lost receives {@link GeometryFeature#MORPH_TARGETS} if a node has weights but no mesh with morph targets,
     *             so the weights are not written.
     */
    public void checkMorphWeights(final Set<GeometryFeature> lost) {
        for (var i = 0; i < scene.getNodeCount(); i++) {
            if (scene.getNode(i).getMorphTargetCount() > 0 && morphedNodesOf(i).isEmpty()) {
                lost.add(GeometryFeature.MORPH_TARGETS);
            }
        }
    }

    /**
     * Gets the number of skins of the scene.
     *
     * @return number of skins.
     */
    public int getSkinCount() {
        return scene.getSkins().size();
    }

    /**
     * Gets the inverse bind matrices of a skin as they are written, with an exact last row.
     *
     * @param skin index of the skin.
     * @param lost receives {@link GeometryFeature#SKINNING} if a matrix is not affine or does not fit in floats.
     * @return 16 values for each joint, in column-major order.
     */
    public float[] inverseBindMatrices(final int skin, final Set<GeometryFeature> lost) {
        final var source = scene.getSkins().get(skin);
        final var result = new float[source.getJointCount() * MATRIX_LENGTH];
        final var matrix = new double[MATRIX_LENGTH];
        for (var joint = 0; joint < source.getJointCount(); joint++) {
            source.getInverseBindMatrix(joint, matrix, 0);
            for (var i = 0; i < MATRIX_LENGTH; i++) {
                var value = (float) matrix[i];
                if (i % ROWS == ROWS - 1) {
                    value = i == MATRIX_LENGTH - 1 ? 1.0f : 0.0f;
                    if (Math.abs(matrix[i] - value) > AFFINE_TOLERANCE) {
                        lost.add(GeometryFeature.SKINNING);
                    }
                } else if (!Float.isFinite(value)) {
                    value = 0.0f;
                    lost.add(GeometryFeature.SKINNING);
                }
                result[joint * MATRIX_LENGTH + i] = value;
            }
        }
        return result;
    }

    /**
     * Adds the next skin of the scene. It must be called once for each skin, in order.
     *
     * @param inverseBindMatrices accessor with the matrices given by {@link #inverseBindMatrices(int, Set)}.
     * @param lost                receives {@link GeometryFeature#SKINNING} if the skeleton root of the skin cannot be
     *                            written, because it is not an ancestor of all the joints.
     */
    public void addSkin(final int inverseBindMatrices, final Set<GeometryFeature> lost) {
        final var skin = scene.getSkins().get(skins.size());
        final var json = new StringBuilder(OPEN_BRACE);
        if (skin.getName() != null) {
            json.append(NAME).append(GLTFMaterialWriter.quote(skin.getName())).append(',');
        }
        json.append("\"inverseBindMatrices\":").append(inverseBindMatrices);
        final var root = skin.getSkeletonRoot();
        if (root != SceneSkin.NO_SKELETON_ROOT) {
            if (isRootOfJoints(skin, root)) {
                json.append(",\"skeleton\":").append(root);
            } else {
                lost.add(GeometryFeature.SKINNING);
            }
        }
        final var used = new HashSet<Integer>();
        final var joints = new ArrayList<Integer>(skin.getJointCount());
        for (var i = 0; i < skin.getJointCount(); i++) {
            var joint = skin.getJoint(i);
            if (!used.add(joint)) {
                extraNodes.add(new ExtraNode(joint, null, NONE, NONE, null));
                joint = scene.getNodeCount() + extraNodes.size() - 1;
            }
            joints.add(joint);
        }
        json.append(",\"joints\":[").append(joints.stream().map(String::valueOf).collect(Collectors.joining(COMMA)));
        skins.add(json.append(']').append(CLOSE_BRACE).toString());
    }

    /**
     * Gets the nodes of the file that have a mesh with morph targets for a node of the scene, which are the ones whose
     * weights have to be written and animated.
     *
     * @param sceneNode index of the node of the scene.
     * @return indices of nodes of the file, which is empty if there are none.
     */
    public List<Integer> morphedNodesOf(final int sceneNode) {
        final var result = new ArrayList<Integer>();
        final var nodeGroups = groups.get(sceneNode);
        for (var i = 0; i < nodeGroups.size(); i++) {
            final var group = nodeGroups.get(i);
            if (!group.mesh().morphing.names().isEmpty()) {
                result.add(i == 0 ? sceneNode : extraNodeOf(group.meshIndex()));
            }
        }
        return result;
    }

    /**
     * Gets the JSON of the nodes.
     *
     * @return one object for each node.
     */
    public List<String> getNodes() {
        final var count = scene.getNodeCount();
        final var children = new ArrayList<List<Integer>>(count);
        for (final var node : scene.getNodes()) {
            children.add(new ArrayList<>(node.getChildren().stream().map(SceneNode::getIndex).toList()));
        }
        for (var i = 0; i < extraNodes.size(); i++) {
            final var parent = extraNodes.get(i).parent();
            if (parent != NONE) {
                children.get(parent).add(count + i);
            }
        }

        final var result = new ArrayList<String>();
        for (var i = 0; i < count; i++) {
            result.add(sceneNode(i, children.get(i)));
        }
        for (final var extra : extraNodes) {
            result.add(extraNode(extra));
        }
        for (final var roots : commonRoots) {
            result.add(OPEN_BRACE + CHILDREN + array(roots) + CLOSE_BRACE);
        }
        return result;
    }

    /**
     * Gets the nodes at the root of the scene of the file.
     *
     * @return indices of nodes.
     */
    public List<Integer> getRootNodes() {
        final var moved = commonRoots.stream().flatMap(Collection::stream).collect(Collectors.toSet());
        final var result = new ArrayList<Integer>();
        scene.getRootNodes().stream().map(SceneNode::getIndex).filter(i -> !moved.contains(i)).forEach(result::add);
        for (var i = 0; i < extraNodes.size(); i++) {
            if (extraNodes.get(i).parent() == NONE) {
                result.add(scene.getNodeCount() + i);
            }
        }
        for (var i = 0; i < commonRoots.size(); i++) {
            result.add(scene.getNodeCount() + extraNodes.size() + i);
        }
        return result;
    }

    /**
     * Gets the JSON of the meshes.
     *
     * @return one object for each mesh.
     */
    public List<String> getMeshes() {
        return meshes.stream().map(mesh -> OPEN_BRACE
                + (mesh.name != null ? NAME + GLTFMaterialWriter.quote(mesh.name) + COMMA : "")
                + "\"primitives\":[" + String.join(COMMA, mesh.primitives) + ']' + targetNames(mesh.morphing.names())
                + CLOSE_BRACE).toList();
    }

    /**
     * Gets the JSON of the skins that have been added.
     *
     * @return one object for each skin.
     */
    public List<String> getSkins() {
        return List.copyOf(skins);
    }

    /**
     * Gets the JSON of the cameras.
     *
     * @return one object for each camera of the scene.
     */
    public List<String> getCameras() {
        return List.copyOf(cameras);
    }

    /**
     * Gets the extensions that the nodes use.
     *
     * @return names of the extensions.
     */
    public List<String> getExtensionsUsed() {
        return IntStream.range(0, scene.getNodeCount()).anyMatch(this::hasVisibility)
                ? List.of(GLTFFormat.EXT_NODE_VISIBILITY) : List.of();
    }

    /**
     * Gets the influences of the joints of a skinned chunk as glTF stores them, in sets of
     * {@link #INFLUENCES_PER_SET}. Joints are positions in the joints of the skin, so palettes are resolved. The weights
     * of a joint that is repeated in a vertex are added together, joints with weight 0 are joint 0, a vertex without
     * weights gets joint 0 with weight 1, and the weights of a vertex are normalised when their sum is not 1.
     *
     * @param chunk chunk with joint indices and weights, whose joints with a positive weight are joints of its skin.
     * @param lost  receives {@link GeometryFeature#SKINNING} if a weight is negative or not finite, or if the weights
     *              of a vertex do not add up to 1 by more than their precision.
     * @return the influences.
     */
    public static Influences influences(final DataChunk chunk, final Set<GeometryFeature> lost) {
        final var sourceJoints = chunk.getJointIndicesData();
        final var sourceWeights = chunk.getJointWeightsData();
        final var palette = chunk.getJointPalette();
        final var perVertex = chunk.getInfluencesPerVertex();
        final var vertices = sourceJoints.length / perVertex;
        final var sets = (perVertex + INFLUENCES_PER_SET - 1) / INFLUENCES_PER_SET;
        final var size = sets * INFLUENCES_PER_SET;
        final var joints = new short[vertices * size];
        final var weights = new float[vertices * size];
        final var values = new double[perVertex];
        for (var v = 0; v < vertices; v++) {
            final var base = v * size;
            for (var i = 0; i < perVertex; i++) {
                final var source = v * perVertex + i;
                final var weight = sourceWeights[source];
                values[i] = 0.0;
                if (weight > 0.0f && Float.isFinite(weight)) {
                    final var index = Short.toUnsignedInt(sourceJoints[source]);
                    joints[base + i] = (short) (palette != null ? palette[index] : index);
                    values[i] = weight;
                } else if (weight != 0.0f) {
                    lost.add(GeometryFeature.SKINNING);
                }
            }
            merge(joints, base, values);
            store(values, weights, base, lost);
        }
        return new Influences(joints, weights, sets);
    }

    /**
     * Adds together the weights of the repeated joints of a vertex, and gives joint 0 to the influences without weight.
     *
     * @param joints joints of all vertices.
     * @param base   position of the first joint of the vertex.
     * @param values weights of the vertex.
     */
    private static void merge(final short[] joints, final int base, final double[] values) {
        for (var i = 1; i < values.length; i++) {
            for (var j = 0; j < i && values[i] != 0.0; j++) {
                if (values[j] != 0.0 && joints[base + i] == joints[base + j]) {
                    values[j] += values[i];
                    values[i] = 0.0;
                }
            }
        }
        for (var i = 0; i < values.length; i++) {
            if (values[i] == 0.0) {
                joints[base + i] = 0;
            }
        }
    }

    /**
     * Stores the weights of a vertex, normalising them if needed.
     *
     * @param values  weights of the vertex.
     * @param weights weights of all vertices.
     * @param base    position of the first weight of the vertex.
     * @param lost    receives the feature if normalising changes the weights.
     */
    private static void store(final double[] values, final float[] weights, final int base,
                              final Set<GeometryFeature> lost) {
        var sum = 0.0;
        var stored = 0.0f;
        var tolerance = 0.0;
        // the validator adds one component of every set at a time, in single precision
        for (var component = 0; component < INFLUENCES_PER_SET; component++) {
            for (var i = component; i < values.length; i += INFLUENCES_PER_SET) {
                if (values[i] != 0.0) {
                    sum += values[i];
                    stored += (float) values[i];
                    tolerance += WEIGHT_TOLERANCE;
                }
            }
        }
        if (tolerance == 0.0) {
            weights[base] = 1.0f;
            return;
        }
        final var normalise = !(Math.abs(stored - 1.0) <= tolerance);
        if (Math.abs(sum - 1.0) > WEIGHT_LOSS_TOLERANCE) {
            lost.add(GeometryFeature.SKINNING);
        }
        for (var i = 0; i < values.length; i++) {
            weights[base + i] = (float) (normalise ? values[i] / sum : values[i]);
        }
    }

    /**
     * Indicates whether a node is an ancestor of all the joints of a skin, or one of them and an ancestor of the others.
     *
     * @param skin skin.
     * @param root index of the node.
     * @return true if it is.
     */
    private boolean isRootOfJoints(final SceneSkin skin, final int root) {
        for (var i = 0; i < skin.getJointCount(); i++) {
            var node = scene.getNode(skin.getJoint(i));
            while (node != null && node.getIndex() != root) {
                node = node.getParent();
            }
            if (node == null) {
                return false;
            }
        }
        return true;
    }

    /**
     * Gets the file node of a group placed in an extra node.
     *
     * @param mesh mesh of the group.
     * @return index of the node.
     */
    private int extraNodeOf(final int mesh) {
        var i = 0;
        while (extraNodes.get(i).mesh() != mesh) {
            i++;
        }
        return scene.getNodeCount() + i;
    }

    /**
     * Indicates whether the visibility of a node has to be written.
     *
     * @param index index of the node.
     * @return true if it is hidden or its visibility is animated.
     */
    private boolean hasVisibility(final int index) {
        return !scene.getNode(index).isVisible() || animatedVisibility.contains(index);
    }

    /**
     * Gets the JSON of a node of the scene.
     *
     * @param index    index of the node.
     * @param children its children in the file.
     * @return JSON object.
     */
    private String sceneNode(final int index, final List<Integer> children) {
        final var node = scene.getNode(index);
        final var members = new ArrayList<String>();
        if (node.getName() != null) {
            members.add(NAME + GLTFMaterialWriter.quote(node.getName()));
        }
        if (!children.isEmpty()) {
            members.add(CHILDREN + array(children));
        }
        if (node.getCameraIndex() >= 0) {
            members.add("\"camera\":" + node.getCameraIndex());
        }
        if (!groups.get(index).isEmpty()) {
            final var group = groups.get(index).getFirst();
            addMesh(members, group.meshIndex(), group.skin());
        }
        final var transform = transforms.get(index);
        final var translation = finite(transform.getTranslation());
        if (translation[0] != 0.0 || translation[1] != 0.0 || translation[2] != 0.0) {
            members.add("\"translation\":" + numbers(translation));
        }
        final var q = transform.getRotation();
        if (!Arrays.equals(q, IDENTITY_ROTATION)) {
            // glTF stores the real part last
            final var rotation = new double[q.length];
            System.arraycopy(q, 1, rotation, 0, q.length - 1);
            rotation[q.length - 1] = q[0];
            members.add("\"rotation\":" + numbers(rotation));
        }
        final var scale = finite(transform.getScale());
        if (scale[0] != 1.0 || scale[1] != 1.0 || scale[2] != 1.0) {
            members.add("\"scale\":" + numbers(scale));
        }
        if (hasVisibility(index)) {
            members.add("\"extensions\":{\"" + GLTFFormat.EXT_NODE_VISIBILITY + "\":{\"visible\":"
                    + node.isVisible() + CLOSE_BRACE + CLOSE_BRACE);
        }
        return OPEN_BRACE + String.join(COMMA, members) + CLOSE_BRACE;
    }

    /**
     * Gets the JSON of an extra node.
     *
     * @param extra the node.
     * @return JSON object.
     */
    private String extraNode(final ExtraNode extra) {
        final var members = new ArrayList<String>();
        if (extra.name() != null) {
            members.add(NAME + GLTFMaterialWriter.quote(extra.name()));
        }
        if (extra.mesh() != NONE) {
            addMesh(members, extra.mesh(), extra.skin());
        }
        if (extra.matrix() != null) {
            members.add("\"matrix\":" + numbers(extra.matrix()));
        }
        return OPEN_BRACE + String.join(COMMA, members) + CLOSE_BRACE;
    }

    /**
     * Adds the mesh, the skin and the morph weights of a node.
     *
     * @param members members of the node.
     * @param mesh    mesh.
     * @param skin    skin, or {@link #NONE}.
     */
    private void addMesh(final List<String> members, final int mesh, final int skin) {
        members.add("\"mesh\":" + mesh);
        if (skin != NONE) {
            members.add("\"skin\":" + skin);
        }
        final var weights = meshes.get(mesh).morphing.weights();
        if (weights.length > 0) {
            members.add("\"weights\":" + numbers(weights));
        }
    }

    /**
     * Gets the member of a mesh with the names of its morph targets. A target without name is written with an empty one,
     * because readers only take the names when there is one for each target.
     *
     * @param names name of each target.
     * @return the member, preceded by a comma, or an empty string if no target has a name.
     */
    private static String targetNames(final List<String> names) {
        if (names.stream().allMatch(Objects::isNull)) {
            return "";
        }
        return TARGET_NAMES + names.stream()
                .map(name -> GLTFMaterialWriter.quote(Objects.toString(name, "")))
                .collect(Collectors.joining(COMMA, OPEN_BRACKET, CLOSE_BRACKET)) + CLOSE_BRACE;
    }

    /**
     * Checks that the names of the morph targets of a mesh can be written.
     *
     * @param morphing names and weights of the targets.
     * @param lost     receives {@link GeometryFeature#NAMES} if only some targets have a name.
     */
    private static void checkTargetNames(final Morphing morphing, final Set<GeometryFeature> lost) {
        final var names = morphing.names();
        if (names.stream().anyMatch(Objects::isNull) && names.stream().anyMatch(Objects::nonNull)) {
            lost.add(GeometryFeature.NAMES);
        }
    }

    /**
     * Finds the roots of the scene that must share a parent, so that the joints of every skin have a common root.
     *
     * @param scene the scene.
     * @return sets of two or more roots, which do not overlap.
     */
    private static List<List<Integer>> commonRoots(final Scene scene) {
        final var sets = new ArrayList<Set<Integer>>();
        for (final var skin : scene.getSkins()) {
            final var roots = new HashSet<Integer>();
            for (var i = 0; i < skin.getJointCount(); i++) {
                var node = scene.getNode(skin.getJoint(i));
                while (node.getParent() != null) {
                    node = node.getParent();
                }
                roots.add(node.getIndex());
            }
            if (roots.size() > 1) {
                // sets that share a root are one, because a node only has one parent
                for (final var iterator = sets.iterator(); iterator.hasNext(); ) {
                    final var set = iterator.next();
                    if (set.stream().anyMatch(roots::contains)) {
                        roots.addAll(set);
                        iterator.remove();
                    }
                }
                sets.add(roots);
            }
        }
        return sets.stream().map(set -> set.stream().sorted().toList()).toList();
    }

    /**
     * Indicates whether all values are finite.
     *
     * @param values values.
     * @return true if they are.
     */
    private static boolean isFinite(final double[] values) {
        for (final var value : values) {
            if (!Double.isFinite(value)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Replaces values that are not finite by 0, because JSON cannot hold them.
     *
     * @param values values, which are modified.
     * @return the same array.
     */
    private static double[] finite(final double[] values) {
        for (var i = 0; i < values.length; i++) {
            if (!Double.isFinite(values[i])) {
                values[i] = 0.0;
            }
        }
        return values;
    }

    /**
     * Gets a JSON array of indices.
     *
     * @param indices indices.
     * @return the array.
     */
    private static String array(final List<Integer> indices) {
        return indices.stream().map(String::valueOf).collect(Collectors.joining(COMMA, OPEN_BRACKET, CLOSE_BRACKET));
    }

    /**
     * Gets a JSON array of numbers.
     *
     * @param values finite values.
     * @return the array.
     */
    private static String numbers(final double[] values) {
        final var json = new StringBuilder(OPEN_BRACKET);
        for (var i = 0; i < values.length; i++) {
            json.append(i > 0 ? COMMA : "").append(values[i]);
        }
        return json.append(']').toString();
    }

    /**
     * Influences of the joints of the vertices of a chunk, with {@code sets * 4} consecutive values for each vertex.
     * The arrays are kept by reference.
     *
     * @param joints  joint of the skin of each influence, as an unsigned short.
     * @param weights weight of each influence.
     * @param sets    number of pairs of attributes.
     */
    public record Influences(short[] joints, float[] weights, int sets) {
    }

    /**
     * Morph targets of a primitive, without their deltas. The list is copied, and the array is kept by reference.
     *
     * @param names   name of each target, null for those without name.
     * @param weights weight of each target in the rest pose.
     */
    public record Morphing(List<String> names, double[] weights) {

        /**
         * A primitive without morph targets.
         */
        public static final Morphing NONE = new Morphing(List.of(), new double[0]);

        /**
         * Constructor. The names are copied.
         */
        public Morphing {
            names = Collections.unmodifiableList(new ArrayList<>(names));
        }
    }

    /**
     * A mesh of the file.
     */
    private static final class Mesh {

        /**
         * Name, or null.
         */
        private final String name;

        /**
         * Names and rest weights of the morph targets.
         */
        private final Morphing morphing;

        /**
         * JSON of the primitives.
         */
        private final List<String> primitives = new ArrayList<>();

        /**
         * Constructor.
         *
         * @param name     name, or null.
         * @param morphing names and rest weights of the morph targets.
         */
        private Mesh(final String name, final Morphing morphing) {
            this.name = name;
            this.morphing = morphing;
        }
    }

    /**
     * Primitives of a node of the scene that are in the same mesh.
     *
     * @param skin      skin of the primitives, or {@link #NONE}.
     * @param mesh      the mesh.
     * @param meshIndex index of the mesh.
     */
    private record Group(int skin, Mesh mesh, int meshIndex) {
    }

    /**
     * A node that is not in the scene.
     *
     * @param parent node of the scene that is its parent, or {@link #NONE} for a root.
     * @param name   name, or null.
     * @param mesh   mesh.
     * @param skin   skin, or {@link #NONE}.
     * @param matrix matrix in column-major order, or null for the identity.
     */
    private record ExtraNode(int parent, String name, int mesh, int skin, double[] matrix) {
    }
}
