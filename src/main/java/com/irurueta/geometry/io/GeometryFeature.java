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

/**
 * Features of a mesh that a writer can be unable to hold in its output format. When a chunk has a feature that the
 * output cannot hold, the feature is reported as lost (see {@link GeometryWriter#getLostFeatures()}).
 */
public enum GeometryFeature {
    /**
     * Normals of the vertices.
     */
    NORMALS,

    /**
     * Texture coordinates of the vertices (first set).
     */
    TEXTURE_COORDINATES,

    /**
     * Second set of texture coordinates of the vertices.
     */
    SECOND_TEXTURE_COORDINATES,

    /**
     * Colors of the vertices stored as short values.
     */
    VERTEX_COLORS,

    /**
     * Colors of the vertices stored as float values.
     */
    FLOAT_COLORS,

    /**
     * Alpha component of vertex colors, when it is not fully opaque.
     */
    COLOR_ALPHA,

    /**
     * Chunks made of isolated points.
     */
    POINTS,

    /**
     * Chunks made of line segments.
     */
    LINES,

    /**
     * Names of the chunks.
     */
    NAMES,

    /**
     * Extra named per-vertex attributes.
     */
    EXTRA_ATTRIBUTES,

    /**
     * Transformation of the node containing a chunk.
     */
    TRANSFORMS,

    /**
     * Phong materials: colors, specular coefficient, transparency or illumination.
     */
    MATERIALS,

    /**
     * Names of materials.
     */
    MATERIAL_NAMES,

    /**
     * Physically based rendering (PBR) properties of materials.
     */
    PBR_MATERIALS,

    /**
     * Textures of materials.
     */
    TEXTURES,

    /**
     * Sampling parameters of textures (scale, offset, wrap modes and texture coordinates set).
     */
    TEXTURE_SAMPLING,

    /**
     * Faces of triangles, which point-cloud formats cannot hold.
     */
    TRIANGLES,

    /**
     * Cameras, image poses and observations of a structure-from-motion source, which are those of photographs. The
     * cameras of a scene are {@link #SCENE_CAMERAS}.
     */
    CAMERAS,

    /**
     * Lens distortion that had to be approximated or dropped.
     */
    LENS_DISTORTION,

    /**
     * Hierarchy of the nodes of a scene, with their names, local transformations and visibility. Like the other
     * features of scenes, it is only reported when a scene was set with {@link GeometryWriter#setScene(Scene)}.
     */
    SCENE_HIERARCHY,

    /**
     * Animations of a scene. It is only reported when a scene was set with {@link GeometryWriter#setScene(Scene)}.
     */
    ANIMATIONS,

    /**
     * Skins of a scene, and the joint indices, joint weights and joint palettes of the chunks. It is only reported
     * when a scene was set with {@link GeometryWriter#setScene(Scene)}.
     */
    SKINNING,

    /**
     * Morph targets of the chunks and morph weights of the nodes of a scene. It is only reported when a scene was set
     * with {@link GeometryWriter#setScene(Scene)}.
     */
    MORPH_TARGETS,

    /**
     * Cameras of a scene, which are not those of photographs ({@link #CAMERAS}). It is only reported when a scene was
     * set with {@link GeometryWriter#setScene(Scene)}.
     */
    SCENE_CAMERAS,

    /**
     * Animations of the vertices of a scene. It is only reported when a scene was set with
     * {@link GeometryWriter#setScene(Scene)}.
     * <p>
     * No output format holds them, so every writer reports it, including those that hold scenes, when the scene or a
     * written chunk has one. The chunks are written with their own coordinates and normals, without being animated. An
     * {@link Animation} without channels of such a scene is still stored by {@link BinaryWriter} and
     * {@link JsonWriter}, while {@link GLTFWriter} leaves it out. Chunks simplified by a {@link ChunkSimplifier} no
     * longer have them.
     */
    VERTEX_ANIMATIONS
}
