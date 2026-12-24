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
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Function;

/**
 * Scene staged by a reader of {@code AbstractStagedReader}: the meshes that have been staged in temporary files, and
 * the instances of them that the chunks come from, each one with the transform of its node. A mesh can have several
 * instances. Instances own the meshes: {@link #close()} deletes their temporary files.
 */
public final class StagedScene implements AutoCloseable {

    /**
     * Instances of meshes, in the order in which their chunks are returned.
     */
    private final List<Instance<?>> instances = new ArrayList<>();

    /**
     * Materials that declare a diffuse texture by file name.
     */
    private final List<Material> textureMaterials = new ArrayList<>();

    /**
     * Deletes the temporary files of all the meshes. It can be called any number of times.
     */
    @Override
    public void close() {
        final var closed = new IdentityHashMap<StagedMesh<?>, Boolean>();
        for (final var instance : instances) {
            if (closed.put(instance.mesh(), Boolean.TRUE) == null) {
                instance.mesh().close();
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
        instances.add(new Instance<>(mesh, transform, name, materials));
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
     * @param transform global matrix in column-major order, or {@code null} for the identity.
     * @param name      name of the chunks, or {@code null} to keep the one of the mesh.
     * @param materials gives the material of the key of each group, or {@code null}.
     * @param <K>       type of the keys of the groups.
     */
    public record Instance<K>(StagedMesh<K> mesh, double[] transform, String name, Function<K, Material> materials) {
    }
}
