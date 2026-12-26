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

/**
 * This package contains classes to read, write and convert 3D files:
 * <ul>
 * <li>meshes in OBJ, PLY, STL, OFF, VTK, glTF and GLB, 3MF, USD (USDZ, USDA and USDC layers) and custom binary and JSON
 * formats, and 3DS, COLLADA, DXF and VRML/X3D files, which are only read;</li>
 * <li>Gaussian splats in 3DGS PLY, {@code .splat} and SPZ files;</li>
 * <li>point clouds in XYZ and PTS, PCD, LAS and E57 files;</li>
 * <li>structure-from-motion reconstructions in COLMAP, VisualSfM NVM, Bundler, Meshroom and E57 files.</li>
 * </ul>
 * <p>
 * A file can be read in any of the supported formats using the required GeometryReader implementation. A reader simply
 * allows reading a file iteratively in small chunks.
 * <p>
 * Writer implementations allow reading a 3D file using a GeometryReader and write it to provided output stream using
 * the format implemented by the specific GeometryWriter being used (i.e. JSON, binary, etc.)
 * <p>
 * The chunks of a mesh can be simplified with {@link com.irurueta.geometry.io.ChunkSimplifier}, which reduces the number
 * of triangles.
 * <p>
 * The hierarchy of the nodes of a 3D file is represented by {@link com.irurueta.geometry.io.Scene}, and
 * {@link com.irurueta.geometry.io.ScenePose} gives the matrices of its nodes.
 * <p>
 * The public types of this package are the API of the library. The helpers they use are in the
 * {@code com.irurueta.geometry.io.internal} packages, one for each format and {@code internal.core} for those shared by
 * several formats, which are not part of the public API.
 */
package com.irurueta.geometry.io;
