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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the joints of skins among the nodes of a {@link COLLADAHierarchy}, without going through all of them for each
 * joint. Nodes must be added in preorder, so that the nodes of each subtree have consecutive indices, and closed once
 * their subtree is complete.
 * <p>
 * A name is first the {@code sid} of a node under the {@code skeleton} elements of the instance (the first of them that
 * has one, or any node of the scene without them), and otherwise its {@code id}. Among several nodes (the copies made
 * by {@code instance_node}), the one that shares the deepest ancestor with the instance is chosen, and the first one in
 * a tie. This class is not thread safe.
 */
final class COLLADAJointFinder {

    /**
     * Index of no node.
     */
    private static final int NONE = -1;

    /**
     * Candidates of a name that no node has.
     */
    private static final int[] NO_CANDIDATES = new int[0];

    /**
     * Index of the parent of each node.
     */
    private final List<Integer> parents = new ArrayList<>();

    /**
     * Index that follows the last node of the subtree of each node.
     */
    private final List<Integer> ends = new ArrayList<>();

    /**
     * Identifier of the node of the document of each node, or null.
     */
    private final List<String> ids = new ArrayList<>();

    /**
     * Indices of the nodes with each identifier, in order.
     */
    private final Map<String, List<Integer>> idNodes = new HashMap<>();

    /**
     * Indices of the nodes with each scoped identifier, in order.
     */
    private final Map<String, List<Integer>> sidNodes = new HashMap<>();

    /**
     * Candidates of each identifier that has been searched.
     */
    private final Map<String, int[]> idCandidates = new HashMap<>();

    /**
     * Candidates of each scoped identifier that has been searched, by the skeletons of the search.
     */
    private final Map<List<String>, Map<String, int[]>> sidCandidates = new HashMap<>();

    /**
     * Adds the next node, whose index is the number of nodes added before it.
     *
     * @param parent index of the parent, or -1 for a root.
     * @param id     identifier that refers to this node, or null.
     * @param sid    scoped identifier, or null.
     */
    void add(final int parent, final String id, final String sid) {
        final var index = parents.size();
        parents.add(parent);
        ends.add(index + 1);
        ids.add(id);
        if (id != null) {
            idNodes.computeIfAbsent(id, key -> new ArrayList<>()).add(index);
        }
        if (sid != null) {
            sidNodes.computeIfAbsent(sid, key -> new ArrayList<>()).add(index);
        }
    }

    /**
     * Ends the subtree of a node, which has all the nodes added after it.
     *
     * @param node index of the node.
     */
    void close(final int node) {
        ends.set(node, parents.size());
    }

    /**
     * Gets the indices of the nodes that have an identifier.
     *
     * @param id identifier.
     * @return indices in order, empty if there is none.
     */
    List<Integer> getNodes(final String id) {
        return idNodes.getOrDefault(id, List.of());
    }

    /**
     * Gets the nodes that a joint name can refer to.
     *
     * @param name      name of the joint.
     * @param byId      true if the name is an identifier, false if it is a scoped identifier or, failing that, an
     *                  identifier.
     * @param skeletons identifiers of the nodes of the {@code skeleton} elements, empty for the whole scene.
     * @return indices of the nodes in order, empty if there is none. It must not be modified.
     */
    int[] candidates(final String name, final boolean byId, final List<String> skeletons) {
        if (!byId && sidNodes.containsKey(name)) {
            final var result = sidCandidates.computeIfAbsent(skeletons, key -> new HashMap<>())
                    .computeIfAbsent(name, key -> underSkeletons(sidNodes.get(key), skeletons));
            if (result.length > 0) {
                return result;
            }
        }
        return idNodes.containsKey(name)
                ? idCandidates.computeIfAbsent(name, key -> toArray(idNodes.get(key))) : NO_CANDIDATES;
    }

    /**
     * Picks the node that shares the deepest ancestor with another one.
     *
     * @param candidates indices of nodes in order, at least one.
     * @param node       index of the other node.
     * @return the first of the candidates that share the deepest ancestor.
     */
    int nearest(final int[] candidates, final int node) {
        final var found = Arrays.binarySearch(candidates, node);
        if (found >= 0) {
            return node;
        }
        // the deepest ancestor is shared with one of the neighbours in preorder
        final var next = -found - 1;
        var ancestor = next > 0 ? commonAncestor(node, candidates[next - 1]) : NONE;
        if (next < candidates.length) {
            ancestor = Math.max(ancestor, commonAncestor(node, candidates[next]));
        }
        final var first = Arrays.binarySearch(candidates, Math.max(ancestor, 0));
        return candidates[first >= 0 ? first : -first - 1];
    }

    /**
     * Gets the closest ancestor of a node (or itself) that has an identifier and contains some other nodes.
     *
     * @param id    identifier.
     * @param nodes indices of the nodes.
     * @param count number of nodes of the array to take into account, at least 1.
     * @return index of the ancestor, or -1 if there is none.
     */
    int commonRoot(final String id, final int[] nodes, final int count) {
        var root = nodes[0];
        while (root != NONE && !id.equals(ids.get(root))) {
            root = parents.get(root);
        }
        for (var i = 1; root != NONE && i < count; i++) {
            if (!contains(root, nodes[i])) {
                return NONE;
            }
        }
        return root;
    }

    /**
     * Keeps the nodes that are under the first skeleton that has any of them.
     *
     * @param nodes     indices of nodes in order.
     * @param skeletons identifiers of the roots of the skeletons, empty for the whole scene.
     * @return indices of the nodes that are kept.
     */
    private int[] underSkeletons(final List<Integer> nodes, final List<String> skeletons) {
        if (skeletons.isEmpty()) {
            return toArray(nodes);
        }
        final var ranks = new HashMap<String, Integer>();
        for (var i = 0; i < skeletons.size(); i++) {
            ranks.putIfAbsent(skeletons.get(i), i);
        }
        final var result = new ArrayList<Integer>();
        var best = Integer.MAX_VALUE;
        for (final var node : nodes) {
            var rank = Integer.MAX_VALUE;
            for (int current = node; current != NONE; current = parents.get(current)) {
                final var id = ids.get(current);
                if (id != null) {
                    rank = Math.min(rank, ranks.getOrDefault(id, Integer.MAX_VALUE));
                }
            }
            if (rank < best) {
                best = rank;
                result.clear();
            }
            if (rank == best && rank != Integer.MAX_VALUE) {
                result.add(node);
            }
        }
        return toArray(result);
    }

    /**
     * Gets the deepest node that contains two nodes.
     *
     * @param node  first node.
     * @param other second node.
     * @return index of the ancestor, or -1 if they are under different roots.
     */
    private int commonAncestor(final int node, final int other) {
        var current = node;
        while (current != NONE && !contains(current, other)) {
            current = parents.get(current);
        }
        return current;
    }

    /**
     * Checks whether a node is in the subtree of another one.
     *
     * @param root root of the subtree.
     * @param node node.
     * @return true if it is the root or one of its descendants.
     */
    private boolean contains(final int root, final int node) {
        return root <= node && node < ends.get(root);
    }

    /**
     * Converts a list of indices to an array.
     *
     * @param nodes indices.
     * @return array.
     */
    private static int[] toArray(final List<Integer> nodes) {
        return nodes.stream().mapToInt(Integer::intValue).toArray();
    }
}
