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

import com.irurueta.geometry.io.GeometryDataException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Gives the rest weights of the nodes of a glTF document and the morph targets of the primitives that they place,
 * from the data parsed by {@link GLTFDocument#readMeshMorphs()} and {@link GLTFDocument#readNodeAttributes()}. Only
 * the meshes that the scene reaches are validated. No binary data is read: the targets refer to accessors, which
 * {@link GLTFPrimitiveReader} reads.
 * <p>
 * The rest weights of a node are its {@code weights}, else those of its mesh, else zeros, and they are the default
 * weights of the targets of the primitives that the node places. Without nodes there is one element for each mesh.
 */
public final class GLTFMorphReader {

    /**
     * Start of the description of a mesh in the messages.
     */
    private static final String MESH_PREFIX = "meshes[";

    /**
     * Document that describes the meshes and nodes.
     */
    private final GLTFDocument document;

    /**
     * Morph data of each mesh.
     */
    private final List<GLTFDocument.MeshMorphs> morphs;

    /**
     * Attributes of each node.
     */
    private final List<GLTFDocument.NodeAttributes> attributes;

    /**
     * Constructor.
     *
     * @param document   document that describes the meshes and nodes.
     * @param morphs     morph data of each mesh, in the order of the document.
     * @param attributes attributes of each node, in the order of the document; empty when there are no nodes.
     * @throws IllegalArgumentException if an argument is null.
     */
    public GLTFMorphReader(final GLTFDocument document, final List<GLTFDocument.MeshMorphs> morphs,
                           final List<GLTFDocument.NodeAttributes> attributes) {
        if (document == null || morphs == null || attributes == null) {
            throw new IllegalArgumentException("document, morphs and attributes must not be null");
        }
        this.document = document;
        this.morphs = morphs;
        this.attributes = attributes;
    }

    /**
     * Gets the rest weights and the morph targets of each node.
     *
     * @param sceneNodes for each node (or each mesh when there are no nodes), its index in the scene, or
     *                   {@link GLTFScene#NONE} if it is not reached, as {@link GLTFScene.Hierarchy#sceneNodes()}.
     * @return rest weights and morph targets of each node.
     * @throws GeometryDataException if the primitives of a reached mesh have different numbers of targets, or the
     *                               number of weights of the mesh or of a node that places it is not that of the
     *                               targets, or a weight is not finite.
     */
    public Result read(final int[] sceneNodes) throws GeometryDataException {
        final var nodes = document.getNodes();
        final var weights = new ArrayList<double[]>(sceneNodes.length);
        final var morphings = new ArrayList<List<Morphing>>(sceneNodes.length);
        for (var i = 0; i < sceneNodes.length; i++) {
            var mesh = GLTFScene.NONE;
            if (sceneNodes[i] != GLTFScene.NONE) {
                mesh = nodes.isEmpty() ? i : nodes.get(i).mesh();
            }
            if (mesh < 0) {
                weights.add(null);
                morphings.add(List.of());
                continue;
            }

            final var count = targetCount(mesh);
            final var owner = MESH_PREFIX + mesh + "]";
            final var data = morphs.get(mesh);
            final var meshWeights = weightsOf(data.weights(), count, owner);
            final var nodeWeights = nodes.isEmpty() ? null
                    : weightsOf(attributes.get(i).weights(), count, "nodes[" + i + "] of " + owner);
            if (count == 0) {
                weights.add(null);
                morphings.add(Collections.nCopies(data.targets().size(), null));
                continue;
            }
            var rest = nodeWeights != null ? nodeWeights : meshWeights;
            if (rest == null) {
                rest = new double[count];
            }
            weights.add(rest);
            morphings.add(morphingsOf(data, rest));
        }
        return new Result(weights, morphings);
    }

    /**
     * Gets the number of targets of the primitives of a mesh.
     *
     * @param mesh index of the mesh.
     * @return number of targets, which is 0 if it has none.
     * @throws GeometryDataException if its primitives have different numbers of targets.
     */
    private int targetCount(final int mesh) throws GeometryDataException {
        final var primitives = morphs.get(mesh).targets();
        final var count = primitives.isEmpty() ? 0 : primitives.get(0).size();
        if (primitives.stream().anyMatch(targets -> targets.size() != count)) {
            throw new GeometryDataException(MESH_PREFIX + mesh + "] has primitives with different numbers of targets");
        }
        return count;
    }

    /**
     * Converts and checks the weights of a mesh or a node.
     *
     * @param values weights, or null if absent.
     * @param count  number of targets.
     * @param owner  description of the owner of the weights for the messages.
     * @return the weights, or null if absent.
     * @throws GeometryDataException if their number is not that of the targets or one of them is not finite.
     */
    private static double[] weightsOf(final List<Double> values, final int count, final String owner)
            throws GeometryDataException {
        if (values == null) {
            return null;
        }
        if (values.size() != count) {
            throw new GeometryDataException(owner + " has " + values.size() + " weights for " + count + " targets");
        }
        final var result = values.stream().mapToDouble(Double::doubleValue).toArray();
        if (!Arrays.stream(result).allMatch(Double::isFinite)) {
            throw new GeometryDataException(owner + " has weights that are not finite");
        }
        return result;
    }

    /**
     * Gets the morph targets of each primitive of a mesh.
     *
     * @param data    morph data of the mesh.
     * @param weights weight of each target.
     * @return morph targets of each primitive.
     */
    private static List<Morphing> morphingsOf(final GLTFDocument.MeshMorphs data, final double[] weights) {
        // names are only meaningful if there is one for each target
        final var names = data.targetNames() != null && data.targetNames().size() == weights.length
                ? data.targetNames() : null;
        final var result = new ArrayList<Morphing>(data.targets().size());
        for (final var primitive : data.targets()) {
            final var targets = new ArrayList<Target>(primitive.size());
            for (var i = 0; i < weights.length; i++) {
                final Map<String, Integer> accessors = primitive.get(i);
                targets.add(new Target(names == null ? null : names.get(i), weights[i],
                        accessors.getOrDefault(GLTFFormat.ATTRIBUTE_POSITION, GLTFScene.NONE),
                        accessors.getOrDefault(GLTFFormat.ATTRIBUTE_NORMAL, GLTFScene.NONE)));
            }
            result.add(new Morphing(targets));
        }
        return result;
    }

    /**
     * Morph target of a primitive.
     *
     * @param name      name of the target, or null.
     * @param weight    weight of the target in the rest pose.
     * @param positions index of the accessor of the deltas of the positions, or -1.
     * @param normals   index of the accessor of the deltas of the normals, or -1.
     */
    public record Target(String name, double weight, int positions, int normals) {
    }

    /**
     * Morph targets of a primitive placed by a node.
     *
     * @param targets targets, in the order of the weights. It is copied.
     */
    public record Morphing(List<Target> targets) {

        /**
         * Constructor. Collections are copied.
         */
        public Morphing {
            targets = List.copyOf(targets);
        }
    }

    /**
     * Rest weights and morph targets of the nodes. Its lists have one element for each node, or for each mesh when
     * there are no nodes, so they can be indexed with {@link GLTFScene.Instance#node()}.
     *
     * @param weights   rest weights of each node, or null if it is not reached or has no morph targets.
     * @param morphings for each node, the morph targets of each primitive of its mesh, null for a primitive without
     *                  targets. It is empty for a node that is not reached or has no mesh.
     */
    public record Result(List<double[]> weights, List<List<Morphing>> morphings) {

        /**
         * Gets the morph targets of a primitive placed by a node.
         *
         * @param node      index of the node, or of the mesh when there are no nodes.
         * @param primitive index of the primitive in the mesh.
         * @return morph targets, or null if it has none.
         */
        public Morphing morphing(final int node, final int primitive) {
            return morphings.get(node).get(primitive);
        }
    }
}
