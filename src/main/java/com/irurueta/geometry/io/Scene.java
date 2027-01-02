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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;

/**
 * Hierarchy of the nodes of a 3D file, with its animations, cameras, materials, skins and vertex animations.
 * <p>
 * Nodes are numbered from 0 to {@link #getNodeCount()} - 1, and a parent always has a lower index than its children,
 * so that all the nodes can be processed after their parents in a single pass over their indices. The depth of the
 * hierarchy has no limit.
 * <p>
 * Cameras are elements of the scene, which nodes refer to by index, and materials are the instances that the chunks of
 * the file share. Materials are mutable, so the scene keeps a copy of the colours that they have when it is built,
 * which are their rest colours. It also keeps the rest opacity of each material, given by its transparency, which is
 * independent of the alpha of its base colour. The scene never changes a material.
 * <p>
 * Skins are elements of the scene, whose joints and skeleton roots are nodes of the scene referred to by index.
 * <p>
 * A node whose mesh has morph targets has one rest weight per target. Weights belong to the node, not to the mesh. The
 * deltas of the targets are not part of the scene: each chunk has those of its vertices (see
 * {@link DataChunk#getMorphTargets()}), so their memory grows with the vertices of a chunk times its targets. What is
 * read and skipped, and which errors there are, is documented by each reader.
 * <p>
 * A scene is held in the heap, so its memory grows with the number of nodes, cameras, materials, joints of skins and
 * morph weights, and with the number of keyframes of its animations, but not with the number of vertices or faces of
 * the file, which are still read in chunks.
 * <p>
 * The frames of vertex animations are not part of that memory: their {@link VertexFrames} keep them in the heap or
 * elsewhere, such as in a temporary file.
 * <p>
 * The scene owns its vertex animations, so whoever has it, which is the application once a reader has returned it,
 * must call {@link #close()} when it does not need them anymore. Closing it ends the use of every vertex animation, in
 * memory or not, so their frames cannot be read afterwards. Everything else, including the getters of the scene and of
 * its vertex animations, still works. A scene without vertex animations does not need to be closed.
 * <p>
 * Instances are created with a {@link Builder} and are immutable, apart from being closed, hence they can be shared by
 * several threads, except that the materials that {@link #getMaterials()} returns must not be changed while other
 * threads read them.
 */
public final class Scene implements AutoCloseable {

    /**
     * Parent index of a root node.
     */
    public static final int NO_PARENT = -1;

    /**
     * Camera index of a node without a camera.
     */
    public static final int NO_CAMERA = -1;

    /**
     * Number of colours of a material: base, emissive, ambient, diffuse and specular, in this order.
     */
    static final int MATERIAL_COLORS = 5;

    /**
     * Number of values of the colours of a material: 4 of the base colour and 3 of each of the others.
     */
    static final int MATERIAL_COLOR_VALUES = 16;

    /**
     * Position of the base colour (red, green, blue and opacity) in the values of the colours of a material.
     */
    static final int BASE_COLOR_OFFSET = 0;

    /**
     * Position of the emissive colour in the values of the colours of a material.
     */
    static final int EMISSIVE_COLOR_OFFSET = 4;

    /**
     * Position of the ambient colour in the values of the colours of a material.
     */
    static final int AMBIENT_COLOR_OFFSET = 7;

    /**
     * Position of the diffuse colour in the values of the colours of a material.
     */
    static final int DIFFUSE_COLOR_OFFSET = 10;

    /**
     * Position of the specular colour in the values of the colours of a material.
     */
    static final int SPECULAR_COLOR_OFFSET = 13;

    /**
     * Index returned for a material that is not in the scene.
     */
    private static final int NO_MATERIAL = -1;

    /**
     * Maximum value of the components of the ambient, diffuse and specular colours of a material.
     */
    private static final double MAX_COLOR_COMPONENT = 255.0;

    /**
     * Maximum value of the transparency of a material.
     */
    private static final double MAX_TRANSPARENCY = 100.0;

    /**
     * Position of the opacity after that of the red component of the base colour.
     */
    private static final int ALPHA_POSITION = 3;

    /**
     * End of the message of the error reported for an index that refers to something that has not been added.
     */
    private static final String NOT_ADDED = " has not been added";

    /**
     * Morph weights of a node without morph targets.
     */
    private static final double[] NO_MORPH_WEIGHTS = {};

    /**
     * Nodes sorted by index.
     */
    private final List<SceneNode> nodes;

    /**
     * Nodes without a parent, sorted by index.
     */
    private final List<SceneNode> rootNodes;

    /**
     * Unmodifiable list of animations, in order of addition.
     */
    private final List<Animation> animations;

    /**
     * Unmodifiable list of cameras, in order of addition.
     */
    private final List<SceneCamera> cameras;

    /**
     * Unmodifiable list of materials, in order of addition.
     */
    private final List<Material> materials;

    /**
     * Index of each material, compared by identity.
     */
    private final Map<Material, Integer> materialIndices;

    /**
     * Unmodifiable list of skins, in order of addition.
     */
    private final List<SceneSkin> skins;

    /**
     * Unmodifiable list of vertex animations, in order of addition.
     */
    private final List<VertexAnimation> vertexAnimations;

    /**
     * Rest colours of the materials, {@link #MATERIAL_COLOR_VALUES} values per material.
     */
    private final double[] restColors;

    /**
     * Whether each rest colour is available, {@link #MATERIAL_COLORS} values per material.
     */
    private final boolean[] restColorsAvailable;

    /**
     * Rest opacities of the materials, one value per material.
     */
    private final double[] restOpacities;

    /**
     * Whether each rest opacity is available, one value per material.
     */
    private final boolean[] restOpacitiesAvailable;

    /**
     * Constructor.
     *
     * @param data    data of the nodes sorted by index, where each parent precedes its children.
     * @param builder builder that has the animations, cameras, materials, skins and vertex animations, whose
     *                collections are copied.
     */
    private Scene(final List<NodeData> data, final Builder builder) {
        animations = List.copyOf(builder.animations);
        cameras = List.copyOf(builder.cameras);
        skins = List.copyOf(builder.skins);
        vertexAnimations = List.copyOf(builder.vertexAnimations);
        materials = List.copyOf(builder.materials);
        materialIndices = new IdentityHashMap<>(builder.materialIndices);
        restColors = new double[materials.size() * MATERIAL_COLOR_VALUES];
        restColorsAvailable = new boolean[materials.size() * MATERIAL_COLORS];
        restOpacities = new double[materials.size()];
        restOpacitiesAvailable = new boolean[materials.size()];
        for (var i = 0; i < materials.size(); i++) {
            loadRestColors(i);
        }

        final var count = data.size();
        final var allNodes = new ArrayList<SceneNode>(count);
        final var roots = new ArrayList<SceneNode>();
        final var childrenLists = new ArrayList<List<SceneNode>>(count);
        for (var i = 0; i < count; i++) {
            final var nodeData = data.get(i);
            final var parent = nodeData.parent() == NO_PARENT ? null : allNodes.get(nodeData.parent());
            final var children = new ArrayList<SceneNode>();
            final var camera = nodeData.camera() == NO_CAMERA ? null : cameras.get(nodeData.camera());
            final var node = new SceneNode(i, parent, Collections.unmodifiableList(children), nodeData, camera);
            allNodes.add(node);
            childrenLists.add(children);
            if (parent == null) {
                roots.add(node);
            } else {
                childrenLists.get(nodeData.parent()).add(node);
            }
        }
        nodes = Collections.unmodifiableList(allNodes);
        rootNodes = Collections.unmodifiableList(roots);
    }

    /**
     * Gets the number of nodes.
     *
     * @return number of nodes.
     */
    public int getNodeCount() {
        return nodes.size();
    }

    /**
     * Gets a node.
     *
     * @param index index of the node.
     * @return the node.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    public SceneNode getNode(final int index) {
        if (index < 0 || index >= nodes.size()) {
            throw new IllegalArgumentException("there is no node with index " + index);
        }
        return nodes.get(index);
    }

    /**
     * Gets all the nodes.
     *
     * @return unmodifiable list of nodes sorted by index.
     */
    public List<SceneNode> getNodes() {
        return nodes;
    }

    /**
     * Gets the nodes without a parent.
     *
     * @return unmodifiable list of root nodes sorted by index.
     */
    public List<SceneNode> getRootNodes() {
        return rootNodes;
    }

    /**
     * Gets the animations.
     *
     * @return unmodifiable list of animations in order of addition.
     */
    public List<Animation> getAnimations() {
        return animations;
    }

    /**
     * Gets the cameras.
     *
     * @return unmodifiable list of cameras in order of addition.
     */
    public List<SceneCamera> getCameras() {
        return cameras;
    }

    /**
     * Gets the materials.
     *
     * @return unmodifiable list of materials in order of addition, which are the instances given to the builder.
     */
    public List<Material> getMaterials() {
        return materials;
    }

    /**
     * Gets the skins.
     *
     * @return unmodifiable list of skins in order of addition.
     */
    public List<SceneSkin> getSkins() {
        return skins;
    }

    /**
     * Gets the vertex animations.
     *
     * @return unmodifiable list of vertex animations in order of addition.
     */
    public List<VertexAnimation> getVertexAnimations() {
        return vertexAnimations;
    }

    /**
     * Gets the index of a material, which is compared by identity. It takes constant time.
     *
     * @param material material to look for.
     * @return index of the material in {@link #getMaterials()}, or -1 if it is null or not in the scene.
     */
    public int getMaterialIndex(final Material material) {
        final var index = materialIndices.get(material);
        return index == null ? NO_MATERIAL : index;
    }

    /**
     * Closes every vertex animation, which releases their frames. Calling it more than once has no effect. It does
     * nothing else: a scene without vertex animations is not changed.
     * <p>
     * The temporary file of the frames that {@link USDZReader} reads from disk is deleted when all of them are closed.
     * In Windows it cannot be deleted while it is mapped into memory, which happens when parts of it have been read
     * through a memory map, so it may remain until the virtual machine ends, or later.
     *
     * @throws RuntimeException if closing some frames fails, such as an
     *                          {@link java.io.UncheckedIOException}. All the other vertex animations are closed anyway.
     */
    @Override
    public void close() {
        RuntimeException failure = null;
        for (final var vertexAnimation : vertexAnimations) {
            try {
                vertexAnimation.close();
            } catch (final RuntimeException e) {
                if (failure == null) {
                    failure = e;
                } else if (failure != e) {
                    failure.addSuppressed(e);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    /**
     * Checks that the target of a channel exists and has the property of the channel.
     *
     * @param channel           channel to check.
     * @param nodeCount         number of nodes.
     * @param materialCount     number of materials.
     * @param cameras           cameras sorted by index.
     * @param morphTargetCounts gives the number of morph targets of an existing node. It is only used for channels of
     *                          morph weights.
     * @param restTransforms    gives the rest local transform of an existing node. It is only used for channels of
     *                          operations.
     * @throws IllegalArgumentException if there is no node, material or camera with the index of the target, the
     *                                  property belongs to another type of camera, the number of morph weights of a
     *                                  channel of all of them is not the number of morph targets of its node, the
     *                                  weights of a channel of some of them are not in its node, or the rest transform
     *                                  of the node of a channel of an operation is not a list of operations, does not
     *                                  have that operation or the operation does not have the animated values.
     */
    static void checkTarget(final AnimationChannel channel, final int nodeCount, final int materialCount,
                            final List<SceneCamera> cameras, final IntUnaryOperator morphTargetCounts,
                            final IntFunction<NodeTransform> restTransforms) {
        final var property = channel.getProperty();
        final var target = channel.getTargetIndex();
        final var targetType = property.getTargetType();
        final var count = switch (targetType) {
            case NODE -> nodeCount;
            case MATERIAL -> materialCount;
            case CAMERA -> cameras.size();
        };
        // channels do not allow negative indices
        if (target >= count) {
            throw new IllegalArgumentException("there is no " + targetType + " with index " + target);
        }
        if (targetType == AnimationChannel.TargetType.CAMERA && !hasProperty(cameras.get(target), property)) {
            throw new IllegalArgumentException("the camera " + target + " does not have the property " + property);
        }
        if (property == AnimationChannel.Property.MORPH_WEIGHTS) {
            checkMorphWeightCount(channel, morphTargetCounts.applyAsInt(target));
        } else if (property == AnimationChannel.Property.OPERATION) {
            checkOperation(channel.getTarget(), restTransforms.apply(target));
        }
    }

    /**
     * Copies the rest colours of all the materials, which are those that they had when this scene was built. Colours
     * that are not available are zeros, except the base colour, which is opaque white.
     *
     * @param colors    array of {@link #MATERIAL_COLOR_VALUES} values per material where the colours are copied.
     * @param available array of {@link #MATERIAL_COLORS} values per material where their availability is copied.
     */
    void copyRestColors(final double[] colors, final boolean[] available) {
        System.arraycopy(restColors, 0, colors, 0, restColors.length);
        System.arraycopy(restColorsAvailable, 0, available, 0, restColorsAvailable.length);
    }

    /**
     * Copies the rest opacities of all the materials, which are those that they had when this scene was built. An
     * opacity that is not available, because the material has no transparency, is 1.
     *
     * @param opacities array of one value per material where the opacities are copied.
     * @param available array of one value per material where their availability is copied.
     */
    void copyRestOpacities(final double[] opacities, final boolean[] available) {
        System.arraycopy(restOpacities, 0, opacities, 0, restOpacities.length);
        System.arraycopy(restOpacitiesAvailable, 0, available, 0, restOpacitiesAvailable.length);
    }

    /**
     * Indicates whether a camera has a property, according to its type.
     *
     * @param camera   the camera.
     * @param property a property of cameras.
     * @return true if the camera has the property.
     */
    static boolean hasProperty(final SceneCamera camera, final AnimationChannel.Property property) {
        return switch (property) {
            case VERTICAL_FIELD_OF_VIEW -> camera.getType() == SceneCamera.Type.PERSPECTIVE && !camera.isHorizontal();
            case HORIZONTAL_FIELD_OF_VIEW -> camera.isHorizontal();
            case ASPECT_RATIO -> camera.getType() == SceneCamera.Type.PERSPECTIVE;
            case HALF_WIDTH, HALF_HEIGHT -> camera.getType() == SceneCamera.Type.ORTHOGRAPHIC;
            default -> true;
        };
    }

    /**
     * Checks that a channel of all the morph weights of a node has one weight per morph target of the node, and that
     * the range of one of some of them fits in those targets.
     *
     * @param channel          channel of morph weights.
     * @param morphTargetCount number of morph targets of the animated node.
     * @throws IllegalArgumentException if the numbers differ or the range does not fit.
     */
    private static void checkMorphWeightCount(final AnimationChannel channel, final int morphTargetCount) {
        final var target = channel.getTarget();
        final var partial = target.getComponentCount() != 0;
        final var count = channel.getComponentCount();
        final var first = target.getFirstComponent();
        if (partial ? count > morphTargetCount - first : count != morphTargetCount) {
            throw new IllegalArgumentException("the node " + channel.getTargetIndex() + " has " + morphTargetCount
                    + " morph targets, but a channel animates " + count + " morph weights"
                    + (partial ? " from " + first : ""));
        }
    }

    /**
     * Checks that the operation animated by a channel exists and has the animated values.
     *
     * @param target    target of a channel of an operation.
     * @param transform rest local transform of the animated node.
     * @throws IllegalArgumentException if the transform is not a list of operations, does not have the operation or
     *                                  the operation does not have the animated values.
     */
    private static void checkOperation(final AnimationTarget target, final NodeTransform transform) {
        final var node = target.getIndex();
        if (transform.getType() != NodeTransform.Type.OPERATIONS) {
            throw new IllegalArgumentException("the rest transform of node " + node + " is not a list of operations");
        }
        final var operations = transform.getOperations();
        final var operation = target.getOperation();
        if (operation >= operations.size()) {
            throw new IllegalArgumentException("there is no operation " + operation + " in node " + node);
        }
        final var count = TransformOperation.getValueCount(operations.get(operation).getType());
        if (target.getFirstComponent() + target.getComponentCount() > count) {
            throw new IllegalArgumentException("the operation " + operation + " of node " + node + " has only "
                    + count + " values");
        }
    }

    /**
     * Stores the colours and the opacity that a material has now as its rest ones.
     *
     * @param index index of the material.
     */
    private void loadRestColors(final int index) {
        final var material = materials.get(index);
        final var offset = index * MATERIAL_COLOR_VALUES;
        var flag = index * MATERIAL_COLORS;

        final var base = offset + BASE_COLOR_OFFSET;
        restColorsAvailable[flag] = material.isBaseColorAvailable();
        if (restColorsAvailable[flag]) {
            restColors[base] = material.getBaseColorRed();
            restColors[base + 1] = material.getBaseColorGreen();
            restColors[base + 2] = material.getBaseColorBlue();
            restColors[base + ALPHA_POSITION] = material.getBaseColorAlpha();
        } else {
            Arrays.fill(restColors, base, offset + EMISSIVE_COLOR_OFFSET, 1.0);
        }

        flag++;
        restColorsAvailable[flag] = material.isEmissiveColorAvailable();
        if (restColorsAvailable[flag]) {
            final var emissive = offset + EMISSIVE_COLOR_OFFSET;
            restColors[emissive] = material.getEmissiveColorRed();
            restColors[emissive + 1] = material.getEmissiveColorGreen();
            restColors[emissive + 2] = material.getEmissiveColorBlue();
        }

        flag++;
        restColorsAvailable[flag] = material.isAmbientColorAvailable();
        if (restColorsAvailable[flag]) {
            storeByteColor(offset + AMBIENT_COLOR_OFFSET, material.getAmbientRedColor(),
                    material.getAmbientGreenColor(), material.getAmbientBlueColor());
        }

        flag++;
        restColorsAvailable[flag] = material.isDiffuseColorAvailable();
        if (restColorsAvailable[flag]) {
            storeByteColor(offset + DIFFUSE_COLOR_OFFSET, material.getDiffuseRedColor(),
                    material.getDiffuseGreenColor(), material.getDiffuseBlueColor());
        }

        flag++;
        restColorsAvailable[flag] = material.isSpecularColorAvailable();
        if (restColorsAvailable[flag]) {
            storeByteColor(offset + SPECULAR_COLOR_OFFSET, material.getSpecularRedColor(),
                    material.getSpecularGreenColor(), material.getSpecularBlueColor());
        }


        restOpacitiesAvailable[index] = material.isTransparencyAvailable();
        restOpacities[index] = restOpacitiesAvailable[index]
                ? 1.0 - material.getTransparency() / MAX_TRANSPARENCY : 1.0;
    }

    /**
     * Stores a colour whose components go from 0 to 255 as values divided by 255.
     *
     * @param position position of {@link #restColors} where the red component is stored.
     * @param red      red component.
     * @param green    green component.
     * @param blue     blue component.
     */
    private void storeByteColor(final int position, final short red, final short green, final short blue) {
        restColors[position] = red / MAX_COLOR_COMPONENT;
        restColors[position + 1] = green / MAX_COLOR_COMPONENT;
        restColors[position + 2] = blue / MAX_COLOR_COMPONENT;
    }

    /**
     * Builds a {@link Scene} by adding its nodes, each one after its parent, its cameras, its materials, its skins,
     * each one after the nodes of its joints and of its skeleton root, and its animations, each one after the nodes,
     * materials and cameras that it animates and after the morph weights of those nodes are set. Vertex animations
     * can be added at any time.
     * <p>
     * A builder is not safe for several threads. It can still be used after {@link #build()}, which does not change
     * the scenes already built.
     * Those scenes share the vertex animations added before, so closing one of them closes the vertex animations of the
     * others.
     */
    public static final class Builder {

        /**
         * Data of the nodes added so far, sorted by index.
         */
        private final List<NodeData> data = new ArrayList<>();

        /**
         * Animations added so far, in order of addition.
         */
        private final List<Animation> animations = new ArrayList<>();

        /**
         * Cameras added so far, in order of addition.
         */
        private final List<SceneCamera> cameras = new ArrayList<>();

        /**
         * Materials added so far, in order of addition.
         */
        private final List<Material> materials = new ArrayList<>();

        /**
         * Index of each material added so far, compared by identity.
         */
        private final Map<Material, Integer> materialIndices = new IdentityHashMap<>();

        /**
         * Skins added so far, in order of addition.
         */
        private final List<SceneSkin> skins = new ArrayList<>();

        /**
         * Vertex animations added so far, in order of addition.
         */
        private final List<VertexAnimation> vertexAnimations = new ArrayList<>();

        /**
         * Adds a node.
         *
         * @param name           name of the node, or null if it has none.
         * @param parent         index of the parent, which must have been added already, or {@link Scene#NO_PARENT}
         *                       for a root.
         * @param localTransform local transform of the node, relative to its parent.
         * @return index of the new node.
         * @throws IllegalArgumentException if the parent has not been added or the local transform is null.
         */
        public int addNode(final String name, final int parent, final NodeTransform localTransform) {
            final var index = data.size();
            if (parent != NO_PARENT && (parent < 0 || parent >= index)) {
                throw new IllegalArgumentException("parent " + parent + NOT_ADDED);
            }
            if (localTransform == null) {
                throw new IllegalArgumentException("localTransform must not be null");
            }
            data.add(new NodeData(name, parent, localTransform, NO_CAMERA, true, NO_MORPH_WEIGHTS));
            return index;
        }

        /**
         * Adds an animation.
         *
         * @param animation animation, whose channels must refer to nodes, materials and cameras that have been added
         *                  already.
         * @return index of the new animation.
         * @throws IllegalArgumentException if the animation is null, one of its channels animates a node, material or
         *                                  camera that has not been added, or a property of another type of camera,
         *                                  or a number of morph weights other than the number of morph targets of its
         *                                  node, or morph weights that are not in its node, or an operation or values of it that the local transform of its node
         *                                  does not have.
         */
        public int addAnimation(final Animation animation) {
            if (animation == null) {
                throw new IllegalArgumentException("animation must not be null");
            }
            for (final var channel : animation.getChannels()) {
                checkTarget(channel, data.size(), materials.size(), cameras,
                        node -> data.get(node).morphWeights().length, node -> data.get(node).localTransform());
            }
            final var index = animations.size();
            animations.add(animation);
            return index;
        }

        /**
         * Adds a camera.
         *
         * @param camera the camera.
         * @return index of the new camera.
         * @throws IllegalArgumentException if the camera is null.
         */
        public int addCamera(final SceneCamera camera) {
            if (camera == null) {
                throw new IllegalArgumentException("camera must not be null");
            }
            final var index = cameras.size();
            cameras.add(camera);
            return index;
        }

        /**
         * Adds a material. Its colours are read when the scene is built.
         *
         * @param material the material.
         * @return index of the new material.
         * @throws IllegalArgumentException if the material is null or this instance has been added already.
         */
        public int addMaterial(final Material material) {
            if (material == null) {
                throw new IllegalArgumentException("material must not be null");
            }
            final var index = materials.size();
            if (materialIndices.putIfAbsent(material, index) != null) {
                throw new IllegalArgumentException("the material has been added already");
            }
            materials.add(material);
            return index;
        }

        /**
         * Adds a skin.
         *
         * @param skin skin, whose joints and skeleton root must be nodes that have been added already.
         * @return index of the new skin.
         * @throws IllegalArgumentException if the skin is null, or one of its joints or its skeleton root has not been
         *                                  added.
         */
        public int addSkin(final SceneSkin skin) {
            if (skin == null) {
                throw new IllegalArgumentException("skin must not be null");
            }
            // skins do not allow negative joints
            for (var i = 0; i < skin.getJointCount(); i++) {
                if (skin.getJoint(i) >= data.size()) {
                    throw new IllegalArgumentException("joint node " + skin.getJoint(i) + NOT_ADDED);
                }
            }
            // a skin without a skeleton root has a negative one
            if (skin.getSkeletonRoot() >= data.size()) {
                throw new IllegalArgumentException("skeleton root " + skin.getSkeletonRoot() + NOT_ADDED);
            }
            final var index = skins.size();
            skins.add(skin);
            return index;
        }

        /**
         * Adds a vertex animation, which the scene closes when it is closed.
         *
         * @param vertexAnimation the vertex animation.
         * @return index of the new vertex animation.
         * @throws IllegalArgumentException if the vertex animation is null.
         */
        public int addVertexAnimation(final VertexAnimation vertexAnimation) {
            if (vertexAnimation == null) {
                throw new IllegalArgumentException("vertexAnimation must not be null");
            }
            final var index = vertexAnimations.size();
            vertexAnimations.add(vertexAnimation);
            return index;
        }

        /**
         * Sets the camera of a node.
         *
         * @param node   index of the node.
         * @param camera index of the camera, or {@link Scene#NO_CAMERA} to remove it.
         * @throws IllegalArgumentException if the node or the camera has not been added.
         */
        public void setNodeCamera(final int node, final int camera) {
            final var nodeData = getNodeData(node);
            if (camera != NO_CAMERA && (camera < 0 || camera >= cameras.size())) {
                throw new IllegalArgumentException("camera " + camera + NOT_ADDED);
            }
            data.set(node, new NodeData(nodeData.name(), nodeData.parent(), nodeData.localTransform(), camera,
                    nodeData.visible(), nodeData.morphWeights()));
        }

        /**
         * Sets the visibility of a node in the rest pose.
         *
         * @param node    index of the node.
         * @param visible false to hide the node and its descendants.
         * @throws IllegalArgumentException if the node has not been added.
         */
        public void setNodeVisible(final int node, final boolean visible) {
            final var nodeData = getNodeData(node);
            data.set(node, new NodeData(nodeData.name(), nodeData.parent(), nodeData.localTransform(),
                    nodeData.camera(), visible, nodeData.morphWeights()));
        }

        /**
         * Sets the morph weights of a node in the rest pose, one per morph target of its mesh.
         *
         * @param node    index of the node.
         * @param weights weights, or null or empty if the node has no morph targets. It is copied.
         * @throws IllegalArgumentException if the node has not been added, a weight is not finite, or an animation
         *                                  added already animates all the weights of the node and their number is
         *                                  different, or some weights that would not be in the node.
         */
        public void setNodeMorphWeights(final int node, final double[] weights) {
            final var nodeData = getNodeData(node);
            final var copy = weights == null || weights.length == 0 ? NO_MORPH_WEIGHTS : weights.clone();
            for (final var weight : copy) {
                if (!Double.isFinite(weight)) {
                    throw new IllegalArgumentException("morph weights must be finite");
                }
            }
            for (final var animation : animations) {
                for (final var channel : animation.getChannels()) {
                    if (channel.getProperty() == AnimationChannel.Property.MORPH_WEIGHTS
                            && channel.getTargetIndex() == node) {
                        checkMorphWeightCount(channel, copy.length);
                    }
                }
            }
            data.set(node, new NodeData(nodeData.name(), nodeData.parent(), nodeData.localTransform(),
                    nodeData.camera(), nodeData.visible(), copy));
        }

        /**
         * Builds a scene with the nodes, cameras, materials, skins, animations and vertex animations added so far.
         *
         * @return a new scene.
         */
        public Scene build() {
            return new Scene(data, this);
        }

        /**
         * Gets the data of a node.
         *
         * @param node index of the node.
         * @return data of the node.
         * @throws IllegalArgumentException if the node has not been added.
         */
        private NodeData getNodeData(final int node) {
            if (node < 0 || node >= data.size()) {
                throw new IllegalArgumentException("node " + node + NOT_ADDED);
            }
            return data.get(node);
        }
    }

    /**
     * Data of a node that has not been built yet.
     *
     * @param name           name of the node, or null.
     * @param parent         index of the parent, or {@link Scene#NO_PARENT}.
     * @param localTransform local transform of the node.
     * @param camera         index of the camera of the node, or {@link Scene#NO_CAMERA}.
     * @param visible        visibility of the node in the rest pose.
     * @param morphWeights   morph weights of the node in the rest pose, empty if it has no morph targets. The array is
     *                       never changed.
     */
    record NodeData(String name, int parent, NodeTransform localTransform, int camera, boolean visible,
                    double[] morphWeights) {
    }
}
