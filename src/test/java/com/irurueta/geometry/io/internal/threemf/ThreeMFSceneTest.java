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
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.Component;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.Item;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.MeshData;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.ObjectKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ThreeMFScene}.
 */
class ThreeMFSceneTest {

    /**
     * Tolerance of comparisons of values.
     */
    private static final double ABSOLUTE_ERROR = 1e-12;

    /**
     * Part of the root model.
     */
    private static final String ROOT = "";

    /**
     * Part of another model.
     */
    private static final String OTHER_PART = "/3D/other.model";

    /**
     * Triangles of a mesh.
     */
    private static final long TRIANGLES = 5;

    /**
     * Levels of the long chain.
     */
    private static final int CHAIN_LEVELS = 10000;

    /**
     * Levels of doubled components.
     */
    private static final int DOUBLED_LEVELS = 40;

    /**
     * Translation along X used in the transforms.
     */
    private static final double SHIFT = 3.0;

    /**
     * Number of instances expected in the scenes that use it.
     */
    private static final int EXPECTED_INSTANCES = 3;

    /**
     * Scale used in the transforms.
     */
    private static final double SCALE = 2.0;

    /**
     * Meshes of the scene under test.
     */
    private final Map<ObjectKey, MeshData> meshes = new LinkedHashMap<>();

    /**
     * Assemblies of the scene under test.
     */
    private final Map<ObjectKey, List<Component>> assemblies = new LinkedHashMap<>();

    /**
     * Names of the assemblies of the scene under test.
     */
    private final Map<ObjectKey, String> names = new HashMap<>();

    /**
     * Verifies that the transforms are applied from the item to the mesh, and that the name comes from the object.
     */
    @Test
    void iterator_whenNestedTransforms_returnsGlobalMatrixInOrder() throws GeometryDataException {
        final var mesh = key(1);
        final var assembly = key(2);
        meshes.put(mesh, meshData("mesh"));
        assemblies.put(assembly, List.of(new Component(mesh, scale(SCALE))));
        final var scene = scene(List.of(new Item(assembly, translation(SHIFT))));

        final var result = list(scene);

        assertEquals(1, result.size());
        final var expected = ThreeMFModel.identity();
        expected[0] = SCALE;
        expected[5] = SCALE;
        expected[10] = SCALE;
        expected[12] = SHIFT;
        assertArrayEquals(expected, result.get(0).transform(), ABSOLUTE_ERROR);
        assertEquals(mesh, result.get(0).object());
        assertEquals("mesh", result.get(0).name());
        assertEquals(TRIANGLES, scene.getTotalTriangles(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the component transform is applied before that of its parent (the translation is not scaled by
     * the component but the item scales the translation of the component).
     */
    @Test
    void iterator_whenItemScalesAndComponentTranslates_translationIsScaled() throws GeometryDataException {
        final var mesh = key(1);
        final var assembly = key(2);
        meshes.put(mesh, meshData(null));
        assemblies.put(assembly, List.of(new Component(mesh, translation(SHIFT))));

        final var result = list(scene(List.of(new Item(assembly, scale(SCALE)))));

        assertEquals(SCALE * SHIFT, result.get(0).transform()[12], ABSOLUTE_ERROR);
        assertEquals(SCALE, result.get(0).transform()[0], ABSOLUTE_ERROR);
    }

    /**
     * Verifies that a name is inherited from the closest parent with one.
     */
    @Test
    void iterator_whenMeshHasNoName_usesClosestParentName() throws GeometryDataException {
        final var mesh = key(1);
        final var inner = key(2);
        final var outer = key(3);
        meshes.put(mesh, meshData(null));
        assemblies.put(inner, List.of(new Component(mesh, ThreeMFModel.identity())));
        assemblies.put(outer, List.of(new Component(inner, ThreeMFModel.identity())));
        names.put(outer, "outer");

        assertEquals("outer", list(scene(List.of(new Item(outer, ThreeMFModel.identity())))).get(0).name());

        names.put(inner, "inner");
        assertEquals("inner", list(scene(List.of(new Item(outer, ThreeMFModel.identity())))).get(0).name());
    }

    /**
     * Verifies that a nameless chain has no name.
     */
    @Test
    void iterator_whenNobodyHasName_nameIsNull() throws GeometryDataException {
        meshes.put(key(1), meshData(null));

        assertNull(list(scene(List.of())).get(0).name());
    }

    /**
     * Verifies that repeated objects and items give one instance each, in order.
     */
    @Test
    void iterator_whenObjectRepeated_returnsEachInstance() throws GeometryDataException {
        final var mesh = key(1);
        final var assembly = key(2);
        meshes.put(mesh, meshData("m"));
        assemblies.put(assembly, List.of(new Component(mesh, translation(1.0)), new Component(mesh, translation(2.0))));

        final var scene = scene(List.of(new Item(assembly, ThreeMFModel.identity()),
                new Item(mesh, translation(SHIFT))));
        final var result = list(scene);

        assertEquals(EXPECTED_INSTANCES, result.size());
        assertEquals(1.0, result.get(0).transform()[12], ABSOLUTE_ERROR);
        assertEquals(2.0, result.get(1).transform()[12], ABSOLUTE_ERROR);
        assertEquals(SHIFT, result.get(2).transform()[12], ABSOLUTE_ERROR);
        assertEquals(3 * TRIANGLES, scene.getTotalTriangles(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that components can refer to objects of other parts.
     */
    @Test
    void iterator_whenComponentReferencesOtherPart_returnsThatMesh() throws GeometryDataException {
        final var mesh = new ObjectKey(OTHER_PART, 1);
        final var assembly = key(1);
        meshes.put(mesh, meshData("far"));
        assemblies.put(assembly, List.of(new Component(mesh, ThreeMFModel.identity())));

        final var result = list(scene(List.of(new Item(assembly, ThreeMFModel.identity()))));

        assertEquals(1, result.size());
        assertEquals(mesh, result.get(0).object());
        assertEquals("far", result.get(0).name());
    }

    /**
     * Verifies that without items the objects that nobody refers to are returned once with the identity.
     */
    @Test
    void iterator_whenNoItems_returnsUnreferencedObjectsOnce() throws GeometryDataException {
        final var leaf = key(1);
        final var alone = key(2);
        final var assembly = key(3);
        final var emptyAssembly = key(4);
        meshes.put(leaf, meshData("leaf"));
        meshes.put(alone, meshData("alone"));
        assemblies.put(assembly, List.of(new Component(leaf, translation(SHIFT)), new Component(leaf,
                translation(SHIFT))));
        assemblies.put(emptyAssembly, List.of());

        final var scene = scene(List.of());
        final var result = list(scene);

        assertEquals(EXPECTED_INSTANCES, result.size());
        assertEquals(alone, result.get(0).object());
        assertArrayEquals(ThreeMFModel.identity(), result.get(0).transform(), ABSOLUTE_ERROR);
        assertEquals(leaf, result.get(1).object());
        assertEquals(SHIFT, result.get(1).transform()[12], ABSOLUTE_ERROR);
        assertEquals(3 * TRIANGLES, scene.getTotalTriangles(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies the contract of the iterator.
     */
    @Test
    void iterator_whenExhausted_throwsNoSuchElementException() throws GeometryDataException {
        meshes.put(key(1), meshData(null));
        final var iterator = scene(List.of()).iterator();

        assertTrue(iterator.hasNext());
        assertTrue(iterator.hasNext());
        assertEquals(key(1), iterator.next().object());
        assertFalse(iterator.hasNext());
        assertThrows(NoSuchElementException.class, iterator::next);
    }

    /**
     * Verifies that each call of the iterator starts again.
     */
    @Test
    void iterator_whenCalledTwice_returnsSameInstances() throws GeometryDataException {
        meshes.put(key(1), meshData(null));
        final var scene = scene(List.of());

        assertEquals(list(scene).size(), list(scene).size());
    }

    /**
     * Verifies that a cycle is rejected.
     */
    @Test
    void constructor_whenCycle_throwsGeometryDataException() {
        assemblies.put(key(1), List.of(new Component(key(2), ThreeMFModel.identity())));
        assemblies.put(key(2), List.of(new Component(key(1), ThreeMFModel.identity())));

        assertThrows(GeometryDataException.class, () -> scene(List.of(new Item(key(1), ThreeMFModel.identity()))));
    }

    /**
     * Verifies that an object that contains itself is rejected, also without items.
     */
    @Test
    void constructor_whenSelfReference_throwsGeometryDataException() {
        assemblies.put(key(1), List.of(new Component(key(1), ThreeMFModel.identity())));

        assertThrows(GeometryDataException.class, () -> scene(List.of()));
    }

    /**
     * Verifies that a reference to a missing object from a component is rejected.
     */
    @Test
    void constructor_whenComponentReferencesMissingObject_throwsGeometryDataException() {
        assemblies.put(key(1), List.of(new Component(key(9), ThreeMFModel.identity())));

        assertThrows(GeometryDataException.class, () -> scene(List.of()));
    }

    /**
     * Verifies that a reference to a missing object from an item is rejected.
     */
    @Test
    void constructor_whenItemReferencesMissingObject_throwsGeometryDataException() {
        meshes.put(key(1), meshData(null));

        assertThrows(GeometryDataException.class, () -> scene(List.of(new Item(key(9), ThreeMFModel.identity()))));
    }

    /**
     * Verifies that an object cannot be a mesh and an assembly.
     */
    @Test
    void constructor_whenObjectIsMeshAndAssembly_throwsIllegalArgumentException() {
        meshes.put(key(1), meshData(null));
        assemblies.put(key(1), List.of());

        assertThrows(IllegalArgumentException.class, () -> scene(List.of()));
    }

    /**
     * Verifies that null arguments are rejected.
     */
    @Test
    void constructor_whenNullArguments_throwsNullPointerException() {
        final var noMeshes = new HashMap<ObjectKey, MeshData>();
        final var noAssemblies = new HashMap<ObjectKey, List<Component>>();
        final var noNames = new HashMap<ObjectKey, String>();
        final List<Item> noItems = List.of();

        assertThrows(NullPointerException.class, () -> new ThreeMFScene(null, noAssemblies, noNames, noItems));
        assertThrows(NullPointerException.class, () -> new ThreeMFScene(noMeshes, null, noNames, noItems));
        assertThrows(NullPointerException.class, () -> new ThreeMFScene(noMeshes, noAssemblies, null, noItems));
        assertThrows(NullPointerException.class, () -> new ThreeMFScene(noMeshes, noAssemblies, noNames, null));
    }

    /**
     * Verifies that a chain of 10000 levels does not overflow the stack and keeps all the transforms.
     */
    @Test
    void iterator_whenChainOfTenThousandLevels_returnsMeshWithAccumulatedTransform() throws GeometryDataException {
        for (var i = 0; i < CHAIN_LEVELS; i++) {
            assemblies.put(key(i), List.of(new Component(key(i + 1), translation(1.0))));
        }
        meshes.put(key(CHAIN_LEVELS), meshData(null));

        final var scene = scene(List.of(new Item(key(0), ThreeMFModel.identity())));
        final var result = list(scene);

        assertEquals(1, result.size());
        assertEquals(CHAIN_LEVELS, result.get(0).transform()[12], ABSOLUTE_ERROR);
        assertEquals(TRIANGLES, scene.getTotalTriangles(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that 40 levels of doubled components give their first instances at once, and the total of triangles.
     */
    @Test
    void iterator_whenFortyLevelsOfDoubledComponents_returnsFirstInstancesLazily() throws GeometryDataException {
        for (var i = 0; i < DOUBLED_LEVELS; i++) {
            assemblies.put(key(i), List.of(new Component(key(i + 1), translation(1.0)),
                    new Component(key(i + 1), translation(-1.0))));
        }
        meshes.put(key(DOUBLED_LEVELS), meshData(null));

        final var scene = scene(List.of(new Item(key(0), ThreeMFModel.identity())));
        final var iterator = scene.iterator();

        assertTrue(iterator.hasNext());
        final var first = iterator.next();
        final var second = iterator.next();
        assertEquals(DOUBLED_LEVELS, first.transform()[12], ABSOLUTE_ERROR);
        assertEquals(DOUBLED_LEVELS - 2, second.transform()[12], ABSOLUTE_ERROR);
        assertEquals(Math.pow(2.0, DOUBLED_LEVELS) * TRIANGLES, scene.getTotalTriangles(), 1.0);
    }

    /**
     * Creates the scene under test.
     *
     * @param items build items.
     * @return the scene.
     * @throws GeometryDataException if the scene is not valid.
     */
    private ThreeMFScene scene(final List<Item> items) throws GeometryDataException {
        return new ThreeMFScene(meshes, assemblies, names, items);
    }

    /**
     * Collects the instances of a scene.
     *
     * @param scene scene.
     * @return instances.
     */
    private static List<ThreeMFScene.Instance> list(final ThreeMFScene scene) {
        final var result = new ArrayList<ThreeMFScene.Instance>();
        scene.forEach(result::add);
        return result;
    }

    /**
     * Creates a key of the root model.
     *
     * @param id identifier.
     * @return the key.
     */
    private static ObjectKey key(final int id) {
        return new ObjectKey(ROOT, id);
    }

    /**
     * Creates a mesh.
     *
     * @param name name of the mesh, or {@code null}.
     * @return the mesh.
     */
    private static MeshData meshData(final String name) {
        return new MeshData(name, 3, 0, TRIANGLES, 0, ThreeMFModel.NO_PROPERTY, ThreeMFModel.NO_PROPERTY);
    }

    /**
     * Creates a translation along X.
     *
     * @param x translation.
     * @return column-major transform.
     */
    private static double[] translation(final double x) {
        final var result = ThreeMFModel.identity();
        result[12] = x;
        return result;
    }

    /**
     * Creates a uniform scale.
     *
     * @param factor scale.
     * @return column-major transform.
     */
    private static double[] scale(final double factor) {
        final var result = ThreeMFModel.identity();
        result[0] = factor;
        result[5] = factor;
        result[10] = factor;
        return result;
    }
}
