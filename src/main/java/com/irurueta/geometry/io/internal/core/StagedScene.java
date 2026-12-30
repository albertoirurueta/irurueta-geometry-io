/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Scene;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Function;

/**
 * Scene staged by a reader of {@code AbstractStagedReader}: the meshes that have been staged in temporary files, and
 * the instances of them that the chunks come from, each one with the transform of its node. A mesh can have several
 * instances. Instances own the meshes: {@link #close()} deletes their temporary files. An instance can have a
 * {@link StagedDeformation}, whose files, and any other file that no instance mesh owns, are given to the scene with
 * {@link #own(ChunkStaging)} or {@link #own(StagedMesh)} so that they are deleted too.
 * <p>
 * A scene whose hierarchy is kept also has a {@link Scene}, and its instances refer to a node of it.
 */
public final class StagedScene implements AutoCloseable {

    /**
     * Node index of an instance that does not refer to a node.
     */
    private static final int NO_NODE = -1;

    /**
     * Instances of meshes, in the order in which their chunks are returned.
     */
    private final List<Instance<?>> instances = new ArrayList<>();

    /**
     * Materials that declare a diffuse texture by file name.
     */
    private final List<Material> textureMaterials = new ArrayList<>();

    /**
     * Stagings owned by the scene that are not part of the mesh of an instance.
     */
    private final List<ChunkStaging> ownedStagings = new ArrayList<>();

    /**
     * Meshes owned by the scene that need no instance.
     */
    private final List<StagedMesh<?>> ownedMeshes = new ArrayList<>();

    /**
     * Hierarchy of the nodes that the instances refer to, or null if it is not kept.
     */
    private Scene scene;

    /**
     * Deletes the temporary files of all the meshes of instances and those that the scene owns, each one once. It can
     * be called any number of times.
     */
    @Override
    public void close() {
        final var closed = new IdentityHashMap<Object, Boolean>();
        for (final var instance : instances) {
            if (closed.put(instance.mesh(), Boolean.TRUE) == null) {
                instance.mesh().close();
            }
        }
        for (final var mesh : ownedMeshes) {
            if (closed.put(mesh, Boolean.TRUE) == null) {
                mesh.close();
            }
        }
        for (final var staging : ownedStagings) {
            if (closed.put(staging, Boolean.TRUE) == null) {
                staging.close();
            }
        }
    }

    /**
     * Adds an instance of a mesh.
     *
     * @param mesh      staged mesh. It can be shared by several instances.
     * @param transform 16 values of a global matrix in column-major order, or {@code null} if it is the identity.
     * @param name      name of the chunks, or {@code null} to keep the name of the mesh.
     * @param materials gives the material of the key of each group of the mesh, or {@code null} if it has none.
     * @param <K>       type of the keys of the groups.
     */
    public <K> void add(final StagedMesh<K> mesh, final double[] transform, final String name,
                 final Function<K, Material> materials) {
        add(mesh, transform, name, materials, NO_NODE);
    }

    /**
     * Adds an instance of a mesh that belongs to a node of the hierarchy, which must be set with
     * {@link #setScene(Scene)} before the chunks are built.
     *
     * @param mesh      staged mesh. It can be shared by several instances.
     * @param transform 16 values of a matrix in column-major order that is applied to the data of the mesh, or
     *                  {@code null} if it is the identity. With a node it is not the global matrix of the node, but the
     *                  one from the space of the mesh to that of the node, such as the bind shape of a skin.
     * @param name      name of the chunks, or {@code null} to keep the name of the mesh.
     * @param materials gives the material of the key of each group of the mesh, or {@code null} if it has none.
     * @param node      index of the node in the scene, or -1 if the instance does not belong to a node, in which case
     *                  the transform is the global matrix of the instance.
     * @param <K>       type of the keys of the groups.
     */
    public <K> void add(final StagedMesh<K> mesh, final double[] transform, final String name,
                        final Function<K, Material> materials, final int node) {
        add(mesh, transform, name, materials, node, null);
    }

    /**
     * Adds an instance of a mesh that is deformed by a skin, morph targets or both. The files of the deformation are
     * not owned by the scene unless they are given to it.
     *
     * @param mesh        staged mesh. It can be shared by several instances.
     * @param transform   matrix in column-major order that is applied to the data of the mesh, or {@code null} if it is
     *                    the identity.
     * @param name        name of the chunks, or {@code null} to keep the name of the mesh.
     * @param materials   gives the material of the key of each group of the mesh, or {@code null} if it has none.
     * @param node        index of the node in the scene, or -1 if the instance does not belong to a node.
     * @param deformation what deforms the instance, or {@code null} if nothing does.
     * @param <K>         type of the keys of the groups.
     */
    public <K> void add(final StagedMesh<K> mesh, final double[] transform, final String name,
                        final Function<K, Material> materials, final int node, final StagedDeformation deformation) {
        instances.add(new Instance<>(mesh, transform, name, materials, node, deformation));
    }

    /**
     * Makes the scene own a staging that is not part of the mesh of an instance, so that {@link #close()} deletes it.
     *
     * @param staging staging.
     */
    public void own(final ChunkStaging staging) {
        ownedStagings.add(staging);
    }

    /**
     * Makes the scene own a mesh that needs no instance, so that {@link #close()} deletes its files.
     *
     * @param mesh mesh.
     */
    public void own(final StagedMesh<?> mesh) {
        ownedMeshes.add(mesh);
    }

    /**
     * Gets the hierarchy of the nodes that the instances refer to.
     *
     * @return scene, or null if the hierarchy is not kept.
     */
    public Scene getScene() {
        return scene;
    }

    /**
     * Sets the hierarchy of the nodes that the instances refer to.
     *
     * @param scene scene, or null if the hierarchy is not kept.
     */
    public void setScene(final Scene scene) {
        this.scene = scene;
    }

    /**
     * Registers a material that has a diffuse texture declared by file name.
     *
     * @param material material.
     */
    public void addTextureMaterial(final Material material) {
        if (!textureMaterials.contains(material)) {
            textureMaterials.add(material);
        }
    }

    /**
     * Gets the instances.
     *
     * @return instances, not modifiable.
     */
    public List<Instance<?>> getInstances() {
        return Collections.unmodifiableList(instances);
    }

    /**
     * Gets the materials that declare a diffuse texture by file name.
     *
     * @return materials, not modifiable.
     */
    public List<Material> getTextureMaterials() {
        return Collections.unmodifiableList(textureMaterials);
    }

    /**
     * Instance of a mesh.
     *
     * @param mesh      staged mesh.
     * @param transform matrix in column-major order that is applied to the data, or {@code null} for the identity. It
     *                  is the global matrix of the instance if it has no node.
     * @param name      name of the chunks, or {@code null} to keep the one of the mesh.
     * @param materials gives the material of the key of each group, or {@code null}.
     * @param node      index of the node in the scene, or -1 if there is none.
     * @param deformation what deforms the instance, or {@code null}.
     * @param <K>       type of the keys of the groups.
     */
    public record Instance<K>(StagedMesh<K> mesh, double[] transform, String name, Function<K, Material> materials,
                              int node, StagedDeformation deformation) {
    }
}
