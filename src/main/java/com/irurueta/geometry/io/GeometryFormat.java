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
package com.irurueta.geometry.io;

/**
 * Enumerator defining supported file formats.
 */
public enum GeometryFormat {
    /**
     * Ply format.
     */
    PLY,

    /**
     * OBJ format.
     */
    OBJ,

    /**
     * STL format.
     */
    STL,

    /**
     * Binary v2 format.
     */
    BINARY2,

    /**
     * Binary v3 format.
     */
    BINARY3,

    /**
     * JSON format, in any of its versions.
     */
    JSON,

    /**
     * glTF 2.0 format, either a {@code .gltf} file or a binary {@code .glb} container.
     */
    GLTF,

    /**
     * 3MF format, a ZIP package with an XML model.
     */
    THREE_MF,

    /**
     * USD format: a layer in text (USDA) or binary (USDC) encoding, plain or inside a USDZ package.
     */
    USDZ,

    /**
     * XYZ format: text with one point per line (also PTS, ASC and TXT files).
     */
    XYZ,

    /**
     * PCD format of the Point Cloud Library (ASCII, binary and binary compressed).
     */
    PCD,

    /**
     * E57 format (ASTM E2807) of 3D imaging data.
     */
    E57,

    /**
     * LAS format (ASPRS) of lidar point clouds.
     */
    LAS,

    /**
     * COLMAP sparse model (cameras, images and points3D, text or binary).
     */
    COLMAP,

    /**
     * VisualSfM NVM file.
     */
    NVM,

    /**
     * Bundler bundle.out file.
     */
    BUNDLER,

    /**
     * Meshroom / AliceVision SfM file (.sfm or .json).
     */
    MESHROOM,

    /**
     * 3DS format of Autodesk 3D Studio (meshes and materials, read only).
     */
    THREE_DS,

    /**
     * OFF format (Object File Format) of meshes, in text and binary encodings.
     */
    OFF,

    /**
     * VTK format of the Visualization Toolkit (legacy and XML polygonal data).
     */
    VTK,

    /**
     * COLLADA format (.dae), an XML interchange format of 3D scenes.
     */
    COLLADA,

    /**
     * DXF format of AutoCAD drawing exchange (text and binary encodings).
     */
    DXF,

    /**
     * VRML and X3D formats of 3D scenes, plain or gzipped.
     */
    X3D,

    /**
     * Gaussian splat format {@code .splat}.
     */
    SPLAT,

    /**
     * Gaussian splat format SPZ (gzipped, compact encoding).
     */
    SPZ
}
