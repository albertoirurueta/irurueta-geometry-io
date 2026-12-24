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
package com.irurueta.geometry.io.internal.threemf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.Component;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.Item;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.MeshData;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.ObjectKey;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

/**
 * Flattens the objects of a 3MF file: it returns the meshes that the build items place, each one with its global
 * transform and its name.
 * <p>
 * It only works on the structure of the file ({@link ThreeMFModel} records), never on the data of the meshes. Nested
 * components can describe an exponential number of instances (an object with two components that refer to the same
 * object, repeated for 40 levels, has 2<sup>40</sup> instances), so instances are never kept in a list: the
 * {@link #iterator()} walks the assemblies depth first with an explicit stack, creating each instance when it is asked
 * for, and without recursion, so very deep chains do not overflow the stack. Matrices of irurueta-algebra multiply the
 * transforms, through the product shared with {@link GLTFScene}.
 */
public final class ThreeMFScene implements Iterable<ThreeMFScene.Instance> {

    /**
     * Start of the messages about an object.
     */
    private static final String OBJECT = "Object ";

    /**
     * Message of the exception of an object that does not exist.
     */
    private static final String DOES_NOT_EXIST = " does not exist";

    /**
     * Meshes by object.
     */
    private final Map<ObjectKey, MeshData> meshes;

    /**
     * Components of the assemblies by object.
     */
    private final Map<ObjectKey, List<Component>> assemblies;

    /**
     * Names of the assemblies (an assembly without name is not in the map).
     */
    private final Map<ObjectKey, String> assemblyNames;

    /**
     * Instances of the roots: the build items, or each object that no other refers to with the identity transform.
     */
    private final List<Item> roots;

    /**
     * Total of triangles of each object, with its components counted as many times as they are used.
     */
    private final Map<ObjectKey, Double> triangles = new HashMap<>();

    /**
     * Total of triangles of the scene.
     */
    private final double totalTriangles;

    /**
     * Constructor.
     * <p>
     * All the objects are checked, also those that no item reaches.
     *
     * @param meshes        meshes by object.
     * @param assemblies    components of the assemblies by object.
     * @param assemblyNames names of the assemblies; one without name does not need an entry.
     * @param items         build items. If empty, the objects that no other refers to are used once with the identity.
     * @throws NullPointerException     if any argument is {@code null}.
     * @throws IllegalArgumentException if an object is both a mesh and an assembly.
     * @throws GeometryDataException    if a component or an item refers to an object that does not exist, or the
     *                                  components contain a cycle.
     */
    ThreeMFScene(final Map<ObjectKey, MeshData> meshes, final Map<ObjectKey, List<Component>> assemblies,
                 final Map<ObjectKey, String> assemblyNames, final List<Item> items) throws GeometryDataException {
        this.meshes = Objects.requireNonNull(meshes, "meshes is required");
        this.assemblies = Objects.requireNonNull(assemblies, "assemblies is required");
        this.assemblyNames = Objects.requireNonNull(assemblyNames, "assemblyNames is required");
        Objects.requireNonNull(items, "items is required");
        for (final var key : meshes.keySet()) {
            if (assemblies.containsKey(key)) {
                throw new IllegalArgumentException("object " + key + " is a mesh and an assembly");
            }
        }

        for (final var key : meshes.keySet()) {
            computeTriangles(key);
        }
        for (final var key : assemblies.keySet()) {
            computeTriangles(key);
        }

        if (items.isEmpty()) {
            this.roots = unreferencedObjects();
        } else {
            this.roots = List.copyOf(items);
            for (final var item : items) {
                if (!exists(item.object())) {
                    throw new GeometryDataException("Build item refers to " + item.object() + DOES_NOT_EXIST);
                }
            }
        }

        var total = 0.0;
        for (final var root : roots) {
            total += triangles.get(root.object());
        }
        totalTriangles = total;
    }

    /**
     * Gets a new lazy iterator over the instances of the meshes, depth first, in the order of the items and components.
     *
     * @return the iterator; it does not support removal.
     */
    @Override
    public Iterator<Instance> iterator() {
        return new InstanceIterator();
    }

    /**
     * Gets the total number of triangles of all the instances, to report progress. Each object is computed once, no
     * matter how many times it is used.
     *
     * @return total of triangles (a {@code double}, because the count of nested instances can exceed a {@code long}).
     */
    public double getTotalTriangles() {
        return totalTriangles;
    }

    /**
     * Checks whether an object exists.
     *
     * @param key object to look for.
     * @return {@code true} if it is a mesh or an assembly.
     */
    private boolean exists(final ObjectKey key) {
        return meshes.containsKey(key) || assemblies.containsKey(key);
    }

    /**
     * Gets the objects that no component refers to, with the identity transform.
     *
     * @return the objects, meshes first and in the order of the maps.
     */
    private List<Item> unreferencedObjects() {
        final Set<ObjectKey> referred = new HashSet<>();
        for (final var components : assemblies.values()) {
            for (final var component : components) {
                referred.add(component.object());
            }
        }
        final var result = new ArrayList<Item>();
        for (final var key : meshes.keySet()) {
            if (!referred.contains(key)) {
                result.add(new Item(key, ThreeMFModel.identity()));
            }
        }
        for (final var key : assemblies.keySet()) {
            if (!referred.contains(key)) {
                result.add(new Item(key, ThreeMFModel.identity()));
            }
        }
        return result;
    }

    /**
     * Computes the triangles of an object and of all the objects that it reaches, once each one, without recursion.
     *
     * @param start object to compute.
     * @throws GeometryDataException if an object that does not exist is referred to, or there is a cycle.
     */
    private void computeTriangles(final ObjectKey start) throws GeometryDataException {
        if (triangles.containsKey(start)) {
            return;
        }
        final var path = new ArrayDeque<ObjectKey>();
        final var positions = new ArrayDeque<Integer>();
        final Set<ObjectKey> onPath = new HashSet<>();
        path.push(start);
        positions.push(0);
        onPath.add(start);

        while (!path.isEmpty()) {
            final var key = path.peek();
            final var mesh = meshes.get(key);
            if (mesh != null) {
                triangles.put(key, (double) mesh.triangleCount());
                path.pop();
                positions.pop();
                onPath.remove(key);
                continue;
            }
            final var components = assemblies.get(key);
            final int index = positions.pop();
            if (index < components.size()) {
                final var child = components.get(index).object();
                positions.push(index + 1);
                if (!exists(child)) {
                    throw new GeometryDataException(OBJECT + key + " refers to " + child + DOES_NOT_EXIST);
                }
                if (onPath.contains(child)) {
                    throw new GeometryDataException(OBJECT + child + " contains itself");
                }
                if (!triangles.containsKey(child)) {
                    path.push(child);
                    positions.push(0);
                    onPath.add(child);
                }
            } else {
                var sum = 0.0;
                for (final var component : components) {
                    sum += triangles.get(component.object());
                }
                triangles.put(key, sum);
                path.pop();
                onPath.remove(key);
            }
        }
    }

    /**
     * Instance of a mesh in the scene.
     *
     * @param object    object that holds the mesh.
     * @param mesh      mesh of the object.
     * @param transform global column-major transform of 16 values; it is a new array that is not shared.
     * @param name      name of the object, or that of the closest parent with one, or {@code null}.
     */
    public record Instance(ObjectKey object, MeshData mesh, double[] transform, String name) {
    }

    /**
     * Position of an object in the walk of the assemblies.
     */
    private static final class Frame {

        /**
         * Object.
         */
        private final ObjectKey key;

        /**
         * Global transform of this occurrence of the object.
         */
        private final double[] transform;

        /**
         * Name of the object or that inherited from its closest parent.
         */
        private final String name;

        /**
         * Components of the object, or {@code null} for a mesh.
         */
        private final List<Component> children;

        /**
         * Index of the next component to visit.
         */
        private int index;

        /**
         * Constructor.
         *
         * @param key       object.
         * @param transform global transform of this occurrence of the object.
         * @param name      name of the object or that inherited from its closest parent.
         * @param children  components of the object, or {@code null} for a mesh.
         */
        private Frame(final ObjectKey key, final double[] transform, final String name,
                      final List<Component> children) {
            this.key = key;
            this.transform = transform;
            this.name = name;
            this.children = children;
        }
    }

    /**
     * Lazy depth-first iterator over the instances.
     */
    private final class InstanceIterator implements Iterator<Instance> {

        /**
         * Occurrences of objects that are being walked, from the root to the current one.
         */
        private final ArrayDeque<Frame> stack = new ArrayDeque<>();

        /**
         * Index of the next root to enter.
         */
        private int nextRoot;

        /**
         * Instance prepared for {@link #next()}, or {@code null} when it has not been computed or there are no more.
         */
        private Instance pending;

        /**
         * Checks whether there are more instances.
         *
         * @return {@code true} if there is another instance.
         */
        @Override
        public boolean hasNext() {
            if (pending == null) {
                pending = advance();
            }
            return pending != null;
        }

        /**
         * Gets the next instance.
         *
         * @return next instance.
         * @throws NoSuchElementException if there are no more instances.
         */
        @Override
        public Instance next() {
            if (!hasNext()) {
                throw new NoSuchElementException();
            }
            final var result = pending;
            pending = null;
            return result;
        }

        /**
         * Walks until the next mesh.
         *
         * @return the next instance, or {@code null} if the walk ended.
         */
        private Instance advance() {
            while (true) {
                final var frame = stack.peek();
                if (frame == null) {
                    if (nextRoot >= roots.size()) {
                        return null;
                    }
                    final var root = roots.get(nextRoot++);
                    stack.push(enter(root.object(), root.transform(), null));
                } else if (frame.children == null) {
                    stack.pop();
                    return new Instance(frame.key, meshes.get(frame.key), frame.transform, frame.name);
                } else if (frame.index < frame.children.size()) {
                    final var component = frame.children.get(frame.index++);
                    final var transform = GLTFScene.multiply(frame.transform, component.transform());
                    stack.push(enter(component.object(), transform, frame.name));
                } else {
                    stack.pop();
                }
            }
        }

        /**
         * Creates the frame of an occurrence of an object.
         *
         * @param key        object.
         * @param transform  global transform.
         * @param parentName name of the closest parent with one, or {@code null}.
         * @return the frame.
         */
        private Frame enter(final ObjectKey key, final double[] transform, final String parentName) {
            final var mesh = meshes.get(key);
            if (mesh != null) {
                return new Frame(key, transform, mesh.name() != null ? mesh.name() : parentName, null);
            }
            final var name = assemblyNames.get(key);
            return new Frame(key, transform, name != null ? name : parentName, assemblies.get(key));
        }
    }
}
