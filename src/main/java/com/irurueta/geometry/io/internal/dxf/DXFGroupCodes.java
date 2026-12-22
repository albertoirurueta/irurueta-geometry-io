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
package com.irurueta.geometry.io.internal.dxf;

/**
 * Group codes of the DXF entities that {@link DXFEntityReader} reads.
 */
final class DXFGroupCodes {

    /**
     * Start of an entity, section, table entry or marker (its value is the type).
     */
    static final int TYPE = 0;

    /**
     * Name of a section, layer, block or inserted block.
     */
    static final int NAME = 2;

    /**
     * Name of the layer of an entity.
     */
    static final int LAYER = 8;

    /**
     * First x coordinate (the others are the following 3 codes).
     */
    static final int X = 10;

    /**
     * First y coordinate.
     */
    static final int Y = 20;

    /**
     * First z coordinate.
     */
    static final int Z = 30;

    /**
     * Distance between the codes of the coordinates of the same axis of different points.
     */
    static final int AXIS_STEP = 10;

    /**
     * Code that ends the codes of the coordinates of a face.
     */
    static final int AXES_END = 40;

    /**
     * X scale of an insert.
     */
    static final int SCALE_X = 41;

    /**
     * Y scale of an insert.
     */
    static final int SCALE_Y = 42;

    /**
     * Z scale of an insert.
     */
    static final int SCALE_Z = 43;

    /**
     * Spacing of the columns of an insert.
     */
    static final int COLUMN_SPACING = 44;

    /**
     * Spacing of the rows of an insert.
     */
    static final int ROW_SPACING = 45;

    /**
     * Rotation of an insert, in degrees.
     */
    static final int ROTATION = 50;

    /**
     * Colour index.
     */
    static final int COLOR = 62;

    /**
     * Flag of the paper space.
     */
    static final int PAPER_SPACE = 67;

    /**
     * Flags of a table entry or polyline, vertex; or number of columns of an insert.
     */
    static final int FLAGS = 70;

    /**
     * First index of a face of a polyface mesh, or number of rows of an insert.
     */
    static final int FACE_1 = 71;

    /**
     * Second index of a face of a polyface mesh.
     */
    static final int FACE_2 = 72;

    /**
     * Third index of a face of a polyface mesh.
     */
    static final int FACE_3 = 73;

    /**
     * Fourth index of a face of a polyface mesh.
     */
    static final int FACE_4 = 74;

    /**
     * Item of the list of faces of a {@code MESH}.
     */
    static final int MESH_FACE_ITEM = 90;

    /**
     * Number of vertices of a {@code MESH}.
     */
    static final int MESH_VERTEX_COUNT = 92;

    /**
     * Number of items of the list of faces of a {@code MESH}.
     */
    static final int MESH_FACE_ITEMS = 93;

    /**
     * X component of the extrusion of an insert.
     */
    static final int EXTRUSION_X = 210;

    /**
     * Y component of the extrusion of an insert.
     */
    static final int EXTRUSION_Y = 220;

    /**
     * Z component of the extrusion of an insert.
     */
    static final int EXTRUSION_Z = 230;

    /**
     * True colour.
     */
    static final int TRUE_COLOR = 420;

    /**
     * Constructor.
     */
    private DXFGroupCodes() {
    }
}
