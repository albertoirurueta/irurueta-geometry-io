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
 * Names, namespaces and values of the 3MF format, shared by the writer and the reader.
 */
final class ThreeMFFormat {

    // ---- Namespaces ----

    /**
     * Namespace of the core specification.
     */
    static final String NS_CORE = "http://schemas.microsoft.com/3dmanufacturing/core/2015/02";

    /**
     * Namespace of the materials and properties extension.
     */
    static final String NS_MATERIALS = "http://schemas.microsoft.com/3dmanufacturing/material/2015/02";

    /**
     * Namespace of the production extension.
     */
    static final String NS_PRODUCTION = "http://schemas.microsoft.com/3dmanufacturing/production/2015/06";

    /**
     * Namespace of the relationships parts.
     */
    static final String NS_RELATIONSHIPS = "http://schemas.openxmlformats.org/package/2006/relationships";

    /**
     * Namespace of the content types part.
     */
    static final String NS_CONTENT_TYPES = "http://schemas.openxmlformats.org/package/2006/content-types";

    // ---- Prefixes written ----

    /**
     * Prefix the writer uses for the materials namespace.
     */
    static final String PREFIX_MATERIALS = "m";

    /**
     * Prefix the writer uses for the production namespace.
     */
    static final String PREFIX_PRODUCTION = "p";

    // ---- Relationship and content types ----

    /**
     * Relationship type of the 3D model part.
     */
    static final String REL_TYPE_MODEL = "http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel";

    /**
     * Relationship type of a 3D texture part.
     */
    static final String REL_TYPE_TEXTURE = "http://schemas.microsoft.com/3dmanufacturing/2013/01/3dtexture";

    /**
     * Content type of the 3D model part.
     */
    static final String CONTENT_TYPE_MODEL = "application/vnd.ms-package.3dmanufacturing-3dmodel+xml";

    /**
     * Content type of a relationships part.
     */
    static final String CONTENT_TYPE_RELATIONSHIPS = "application/vnd.openxmlformats-package.relationships+xml";

    /**
     * Content type of PNG images.
     */
    static final String CONTENT_TYPE_PNG = "image/png";

    /**
     * Content type of JPEG images.
     */
    static final String CONTENT_TYPE_JPEG = "image/jpeg";

    // ---- Parts ----

    /**
     * Name of the model part.
     */
    static final String PART_MODEL = "/3D/3dmodel.model";

    /**
     * Name of the ZIP entry of the model part.
     */
    static final String ENTRY_MODEL = "3D/3dmodel.model";

    /**
     * Name of the ZIP entry with the relationships of the model part.
     */
    static final String ENTRY_MODEL_RELS = "3D/_rels/3dmodel.model.rels";

    /**
     * Name of the ZIP entry with the root relationships.
     */
    static final String ENTRY_ROOT_RELS = "_rels/.rels";

    /**
     * Name of the ZIP entry with the content types.
     */
    static final String ENTRY_CONTENT_TYPES = "[Content_Types].xml";

    /**
     * Folder of the ZIP entries of the textures written.
     */
    static final String TEXTURES_FOLDER = "3D/Textures/";

    /**
     * Extension of relationship parts.
     */
    static final String EXTENSION_RELS = "rels";

    /**
     * Extension of PNG images.
     */
    static final String EXTENSION_PNG = "png";

    /**
     * Extension of JPEG images.
     */
    static final String EXTENSION_JPEG = "jpeg";

    // ---- Elements of the model ----

    /**
     * Root element.
     */
    static final String ELEMENT_MODEL = "model";

    /**
     * Metadata element.
     */
    static final String ELEMENT_METADATA = "metadata";

    /**
     * Resources element.
     */
    static final String ELEMENT_RESOURCES = "resources";

    /**
     * Object element.
     */
    static final String ELEMENT_OBJECT = "object";

    /**
     * Mesh element.
     */
    static final String ELEMENT_MESH = "mesh";

    /**
     * Vertices element.
     */
    static final String ELEMENT_VERTICES = "vertices";

    /**
     * Vertex element.
     */
    static final String ELEMENT_VERTEX = "vertex";

    /**
     * Triangles element.
     */
    static final String ELEMENT_TRIANGLES = "triangles";

    /**
     * Triangle element.
     */
    static final String ELEMENT_TRIANGLE = "triangle";

    /**
     * Components element.
     */
    static final String ELEMENT_COMPONENTS = "components";

    /**
     * Component element.
     */
    static final String ELEMENT_COMPONENT = "component";

    /**
     * Build element.
     */
    static final String ELEMENT_BUILD = "build";

    /**
     * Build item element.
     */
    static final String ELEMENT_ITEM = "item";

    /**
     * Base materials element.
     */
    static final String ELEMENT_BASE_MATERIALS = "basematerials";

    /**
     * Base material element.
     */
    static final String ELEMENT_BASE = "base";

    /**
     * Color group element (materials namespace).
     */
    static final String ELEMENT_COLOR_GROUP = "colorgroup";

    /**
     * Color element (materials namespace).
     */
    static final String ELEMENT_COLOR = "color";

    /**
     * 2D texture element (materials namespace).
     */
    static final String ELEMENT_TEXTURE_2D = "texture2d";

    /**
     * 2D texture coordinates group element (materials namespace).
     */
    static final String ELEMENT_TEXTURE_2D_GROUP = "texture2dgroup";

    /**
     * Texture coordinate element (materials namespace).
     */
    static final String ELEMENT_TEX_2_COORD = "tex2coord";

    /**
     * Multiproperties element (materials namespace).
     */
    static final String ELEMENT_MULTI_PROPERTIES = "multiproperties";

    /**
     * Multi element (materials namespace).
     */
    static final String ELEMENT_MULTI = "multi";

    /**
     * Composite materials element (materials namespace).
     */
    static final String ELEMENT_COMPOSITE_MATERIALS = "compositematerials";

    /**
     * Composite element (materials namespace).
     */
    static final String ELEMENT_COMPOSITE = "composite";

    /**
     * Relationships element of a relationships part.
     */
    static final String ELEMENT_RELATIONSHIPS = "Relationships";

    /**
     * Relationship element of a relationships part.
     */
    static final String ELEMENT_RELATIONSHIP = "Relationship";

    /**
     * Types element of the content types part.
     */
    static final String ELEMENT_TYPES = "Types";

    /**
     * Default element of the content types part.
     */
    static final String ELEMENT_DEFAULT = "Default";

    /**
     * Override element of the content types part.
     */
    static final String ELEMENT_OVERRIDE = "Override";

    // ---- Attributes ----

    /**
     * Unit of the model.
     */
    static final String ATTR_UNIT = "unit";

    /**
     * Language of the model (xml namespace).
     */
    static final String ATTR_LANG = "lang";

    /**
     * Prefixes of the extensions required to read the model.
     */
    static final String ATTR_REQUIRED_EXTENSIONS = "requiredextensions";

    /**
     * Name.
     */
    static final String ATTR_NAME = "name";

    /**
     * Identifier of a resource.
     */
    static final String ATTR_ID = "id";

    /**
     * Type of an object.
     */
    static final String ATTR_TYPE = "type";

    /**
     * Identifier of the property resource.
     */
    static final String ATTR_PID = "pid";

    /**
     * Index of the property in its resource.
     */
    static final String ATTR_PINDEX = "pindex";

    /**
     * X coordinate.
     */
    static final String ATTR_X = "x";

    /**
     * Y coordinate.
     */
    static final String ATTR_Y = "y";

    /**
     * Z coordinate.
     */
    static final String ATTR_Z = "z";

    /**
     * First vertex of a triangle.
     */
    static final String ATTR_V1 = "v1";

    /**
     * Second vertex of a triangle.
     */
    static final String ATTR_V2 = "v2";

    /**
     * Third vertex of a triangle.
     */
    static final String ATTR_V3 = "v3";

    /**
     * Property of the first vertex of a triangle.
     */
    static final String ATTR_P1 = "p1";

    /**
     * Property of the second vertex of a triangle.
     */
    static final String ATTR_P2 = "p2";

    /**
     * Property of the third vertex of a triangle.
     */
    static final String ATTR_P3 = "p3";

    /**
     * Identifier of the object that a component or item refers to.
     */
    static final String ATTR_OBJECT_ID = "objectid";

    /**
     * Transform of a component or build item.
     */
    static final String ATTR_TRANSFORM = "transform";

    /**
     * Path of the part of the object (production extension) or of a texture.
     */
    static final String ATTR_PATH = "path";

    /**
     * Universal identifier of an object or item (production extension).
     */
    static final String ATTR_UUID = "UUID";

    /**
     * Display color of a base material.
     */
    static final String ATTR_DISPLAY_COLOR = "displaycolor";

    /**
     * Color of a color element.
     */
    static final String ATTR_COLOR = ELEMENT_COLOR;

    /**
     * Content type of a texture.
     */
    static final String ATTR_CONTENT_TYPE = "contenttype";

    /**
     * Tile style of a texture along U.
     */
    static final String ATTR_TILE_STYLE_U = "tilestyleu";

    /**
     * Tile style of a texture along V.
     */
    static final String ATTR_TILE_STYLE_V = "tilestylev";

    /**
     * Filter of a texture.
     */
    static final String ATTR_FILTER = "filter";

    /**
     * Identifier of the texture of a texture group.
     */
    static final String ATTR_TEX_ID = "texid";

    /**
     * U texture coordinate.
     */
    static final String ATTR_U = "u";

    /**
     * V texture coordinate.
     */
    static final String ATTR_V = "v";

    /**
     * Identifiers of the property resources of multiproperties.
     */
    static final String ATTR_PIDS = "pids";

    /**
     * Property indices of a multi element.
     */
    static final String ATTR_PINDICES = "pindices";

    /**
     * Identifier of the base materials of a composite materials element.
     */
    static final String ATTR_MATID = "matid";

    /**
     * Indices of the materials of a composite materials element.
     */
    static final String ATTR_MATINDICES = "matindices";

    /**
     * Values of a composite or multi element.
     */
    static final String ATTR_VALUES = "values";

    /**
     * Identifier of a relationship.
     */
    static final String ATTR_ID_RELS = "Id";

    /**
     * Target of a relationship.
     */
    static final String ATTR_TARGET = "Target";

    /**
     * Type of a relationship.
     */
    static final String ATTR_TYPE_RELS = "Type";

    /**
     * Extension of a default content type.
     */
    static final String ATTR_EXTENSION = "Extension";

    /**
     * Content type of a default or override entry.
     */
    static final String ATTR_CONTENT_TYPE_TYPES = "ContentType";

    /**
     * Part name of an override entry.
     */
    static final String ATTR_PART_NAME = "PartName";

    // ---- Values ----

    /**
     * Type of the objects that have a mesh or components.
     */
    static final String TYPE_MODEL = ELEMENT_MODEL;

    /**
     * Tile style that repeats the texture.
     */
    static final String TILE_WRAP = "wrap";

    /**
     * Tile style that mirrors the texture.
     */
    static final String TILE_MIRROR = "mirror";

    /**
     * Tile style that clamps the texture to its borders.
     */
    static final String TILE_CLAMP = "clamp";

    /**
     * Tile style read as clamp.
     */
    static final String TILE_NONE = "none";

    /**
     * Default filter of a texture.
     */
    static final String FILTER_AUTO = "auto";

    /**
     * Number of values of a 3MF transform.
     */
    static final int TRANSFORM_VALUES = 12;

    /**
     * Number of values of the internal (column-major) transform.
     */
    static final int MATRIX_VALUES = 16;

    /**
     * Constructor.
     */
    private ThreeMFFormat() {
    }

    /**
     * Finds a unit by the name used in a file.
     *
     * @param fileName name of the unit in a file. Names are lower case, as the specification defines them.
     * @return the unit with that name, or {@code null} if the name is {@code null} or unknown.
     */
    static ThreeMFUnit unitOf(final String fileName) {
        for (final var unit : ThreeMFUnit.values()) {
            if (unit.getFileName().equals(fileName)) {
                return unit;
            }
        }
        return null;
    }
}
