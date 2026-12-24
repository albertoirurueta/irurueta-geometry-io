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

import java.io.IOException;

/**
 * Header of a chunk of a 3D Studio (3DS) file. Every chunk starts with an unsigned 16-bit identifier followed by an
 * unsigned 32-bit size (little endian) that includes the header itself. This class stores the identifier, the size
 * and the stream positions where the chunk starts and ends. Unavailable values are stored as negative numbers.
 */
public class ThreeDSChunk {
    /**
     * Null chunk, used as padding and ignored by readers.
     */
    public static final int NULL_CHUNK = 0x0000;
    /**
     * Main chunk identifier at the start of every 3DS file.
     */
    public static final int M3DMAGIC = 0x4D4D;
    /**
     * Magic number 0x2D2D, one of the identifiers a 3D Studio file can start with.
     */
    public static final int SMAGIC = 0x2D2D;
    /**
     * Magic number 0x2D3D, one of the identifiers a 3D Studio file can start with.
     */
    public static final int LMAGIC = 0x2D3D;
    /**
     * Identifier of a material library (.mli) file.
     */
    public static final int MLIBMAGIC = 0x3DAA;
    /**
     * Magic number 0x3DFF, one of the identifiers a 3D Studio file can start with.
     */
    public static final int MATMAGIC = 0x3DFF;
    /**
     * Identifier of a legacy project (.prj) file.
     */
    public static final int CMAGIC = 0xC23D;
    /**
     * Version number of the 3DS file format used to write the file.
     */
    public static final int M3D_VERSION = 0x0002;
    /**
     * Version number of the keyframer section of the file.
     */
    public static final int M3D_KFVERSION = 0x0005;

    /**
     * Color stored as three floating point RGB components.
     */
    public static final int COLOR_F = 0x0010;
    /**
     * Color stored as three 8-bit RGB components.
     */
    public static final int COLOR_24 = 0x0011;
    /**
     * Gamma corrected (linear) color stored as three 8-bit RGB components.
     */
    public static final int LIN_COLOR_24 = 0x0012;
    /**
     * Gamma corrected (linear) color stored as three floating point RGB components.
     */
    public static final int LIN_COLOR_F = 0x0013;
    /**
     * Percentage stored as a 16-bit integer.
     */
    public static final int INT_PERCENTAGE = 0x0030;
    /**
     * Percentage stored as a floating point value.
     */
    public static final int FLOAT_PERCENTAGE = 0x0031;

    /**
     * Mesh data chunk containing the scene objects, lights, cameras and materials.
     */
    public static final int MDATA = 0x3D3D;
    /**
     * Version of the mesh data section.
     */
    public static final int MESH_VERSION = 0x3D3E;
    /**
     * Master scale factor applied to the whole scene.
     */
    public static final int MASTER_SCALE = 0x0100;
    /**
     * Default bias of low quality shadow maps.
     */
    public static final int LO_SHADOW_BIAS = 0x1400;
    /**
     * Default bias of high quality shadow maps.
     */
    public static final int HI_SHADOW_BIAS = 0x1410;
    /**
     * Default size of shadow maps.
     */
    public static final int SHADOW_MAP_SIZE = 0x1420;
    /**
     * Default number of samples used to filter shadow maps.
     */
    public static final int SHADOW_SAMPLES = 0x1430;
    /**
     * Default range of shadow maps.
     */
    public static final int SHADOW_RANGE = 0x1440;
    /**
     * Default filter applied to shadow maps.
     */
    public static final int SHADOW_FILTER = 0x1450;
    /**
     * Default bias of ray traced shadows.
     */
    public static final int RAY_BIAS = 0x1460;
    /**
     * Default object constants, such as the construction plane position.
     */
    public static final int O_CONSTS = 0x1500;
    /**
     * Color of the scene ambient light.
     */
    public static final int AMBIENT_LIGHT = 0x2100;
    /**
     * Name of the bitmap file used as scene background.
     */
    public static final int BIT_MAP = 0x1100;
    /**
     * Solid color used as scene background.
     */
    public static final int SOLID_BGND = 0x1200;
    /**
     * Vertical gradient used as scene background.
     */
    public static final int V_GRADIENT = 0x1300;
    /**
     * Flag indicating that the scene background is a bitmap.
     */
    public static final int USE_BIT_MAP = 0x1101;
    /**
     * Flag indicating that the scene background is a solid color.
     */
    public static final int USE_SOLID_BGND = 0x1201;
    /**
     * Flag indicating that the scene background is a vertical gradient.
     */
    public static final int USE_V_GRADIENT = 0x1301;
    /**
     * Fog atmosphere settings.
     */
    public static final int FOG = 0x2200;
    /**
     * Fog settings applied to the scene background.
     */
    public static final int FOG_BGND = 0x2210;
    /**
     * Layered fog atmosphere settings.
     */
    public static final int LAYER_FOG = 0x2302;
    /**
     * Distance cue (depth fading) atmosphere settings.
     */
    public static final int DISTANCE_CUE = 0x2300;
    /**
     * Distance cue settings applied to the scene background.
     */
    public static final int DCUE_BGND = 0x2310;
    /**
     * Flag indicating that fog is enabled.
     */
    public static final int USE_FOG = 0x2201;
    /**
     * Flag indicating that layered fog is enabled.
     */
    public static final int USE_LAYER_FOG = 0x2303;
    /**
     * Flag indicating that distance cue is enabled.
     */
    public static final int USE_DISTANCE_CUE = 0x2301;

    /**
     * Material entry chunk that groups all properties of a material.
     */
    public static final int MAT_ENTRY = 0xAFFF;
    /**
     * Name of a material.
     */
    public static final int MAT_NAME = 0xA000;
    /**
     * Ambient color of a material.
     */
    public static final int MAT_AMBIENT = 0xA010;
    /**
     * Diffuse color of a material.
     */
    public static final int MAT_DIFFUSE = 0xA020;
    /**
     * Specular color of a material.
     */
    public static final int MAT_SPECULAR = 0xA030;
    /**
     * Shininess (specular exponent) of a material.
     */
    public static final int MAT_SHININESS = 0xA040;
    /**
     * Shininess strength of a material.
     */
    public static final int MAT_SHIN2PCT = 0xA041;
    /**
     * Transparency percentage of a material.
     */
    public static final int MAT_TRANSPARENCY = 0xA050;
    /**
     * Transparency falloff percentage of a material.
     */
    public static final int MAT_XPFALL = 0xA052;
    /**
     * Flag indicating that transparency falloff is used by a material.
     */
    public static final int MAT_USE_XPFALL = 0xA240;
    /**
     * Reflection blur percentage of a material.
     */
    public static final int MAT_REFBLUR = 0xA053;
    /**
     * Shading mode of a material (wire, flat, Gouraud, Phong or Metal).
     */
    public static final int MAT_SHADING = 0xA100;
    /**
     * Flag indicating that reflection blur is used by a material.
     */
    public static final int MAT_USE_REFBLUR = 0xA250;
    /**
     * Flag indicating that a material is self illuminated.
     */
    public static final int MAT_SELF_ILLUM = 0xA080;
    /**
     * Flag indicating that a material is rendered on both sides of faces.
     */
    public static final int MAT_TWO_SIDE = 0xA081;
    /**
     * Flag indicating that a material is applied as a decal.
     */
    public static final int MAT_DECAL = 0xA082;
    /**
     * Flag indicating that a material uses additive transparency.
     */
    public static final int MAT_ADDITIVE = 0xA083;
    /**
     * Self illumination percentage of a material.
     */
    public static final int MAT_SELF_ILPCT = 0xA084;
    /**
     * Flag indicating that a material is rendered as a wireframe.
     */
    public static final int MAT_WIRE = 0xA085;
    /**
     * Flag indicating that a material is mapped to each face.
     */
    public static final int MAT_FACEMAP = 0xA088;
    /**
     * Flag indicating that Phong shading is softened for a material.
     */
    public static final int MAT_PHONGSOFT = 0xA08C;
    /**
     * Flag indicating that the wire size of a material is absolute.
     */
    public static final int MAT_WIREABS = 0xA08E;
    /**
     * Wire thickness of a material rendered as wireframe.
     */
    public static final int MAT_WIRE_SIZE = 0xA087;
    /**
     * First texture map of a material.
     */
    public static final int MAT_TEXMAP = 0xA200;
    /**
     * Procedural data of the first texture map.
     */
    public static final int MAT_SXP_TEXT_DATA = 0xA320;
    /**
     * Mask of the first texture map.
     */
    public static final int MAT_TEXMASK = 0xA33E;
    /**
     * Procedural data of the mask of the first texture map.
     */
    public static final int MAT_SXP_TEXTMASK_DATA = 0xA32A;
    /**
     * Second texture map of a material.
     */
    public static final int MAT_TEX2MAP = 0xA33A;
    /**
     * Procedural data of the second texture map.
     */
    public static final int MAT_SXP_TEXT2_DATA = 0xA321;
    /**
     * Mask of the second texture map.
     */
    public static final int MAT_TEX2MASK = 0xA340;
    /**
     * Procedural data of the mask of the second texture map.
     */
    public static final int MAT_SXP_TEXT2MASK_DATA = 0xA32C;
    /**
     * Opacity map of a material.
     */
    public static final int MAT_OPACMAP = 0xA210;
    /**
     * Procedural data of the opacity map.
     */
    public static final int MAT_SXP_OPAC_DATA = 0xA322;
    /**
     * Mask of the opacity map.
     */
    public static final int MAT_OPACMASK = 0xA342;
    /**
     * Procedural data of the mask of the opacity map.
     */
    public static final int MAT_SXP_OPACMASK_DATA = 0xA32E;
    /**
     * Bump map of a material.
     */
    public static final int MAT_BUMPMAP = 0xA230;
    /**
     * Procedural data of the bump map.
     */
    public static final int MAT_SXP_BUMP_DATA = 0xA324;
    /**
     * Mask of the bump map.
     */
    public static final int MAT_BUMPMASK = 0xA344;
    /**
     * Procedural data of the mask of the bump map.
     */
    public static final int MAT_SXP_BUMPMASK_DATA = 0xA330;
    /**
     * Specular map of a material.
     */
    public static final int MAT_SPECMAP = 0xA204;
    /**
     * Procedural data of the specular map.
     */
    public static final int MAT_SXP_SPEC_DATA = 0xA325;
    /**
     * Mask of the specular map.
     */
    public static final int MAT_SPECMASK = 0xA348;
    /**
     * Procedural data of the mask of the specular map.
     */
    public static final int MAT_SXP_SPECMASK_DATA = 0xA332;
    /**
     * Shininess map of a material.
     */
    public static final int MAT_SHINMAP = 0xA33C;
    /**
     * Procedural data of the shininess map.
     */
    public static final int MAT_SXP_SHIN_DATA = 0xA326;
    /**
     * Mask of the shininess map.
     */
    public static final int MAT_SHINMASK = 0xA346;
    /**
     * Procedural data of the mask of the shininess map.
     */
    public static final int MAT_SXP_SHINMASK_DATA = 0xA334;
    /**
     * Self illumination map of a material.
     */
    public static final int MAT_SELFIMAP = 0xA33D;
    /**
     * Procedural data of the self illumination map.
     */
    public static final int MAT_SXP_SELFI_DATA = 0xA328;
    /**
     * Mask of the self illumination map.
     */
    public static final int MAT_SELFIMASK = 0xA34A;
    /**
     * Procedural data of the mask of the self illumination map.
     */
    public static final int MAT_SXP_SELFIMASK_DATA = 0xA336;
    /**
     * Reflection map of a material.
     */
    public static final int MAT_REFLMAP = 0xA220;
    /**
     * Mask of the reflection map.
     */
    public static final int MAT_REFLMASK = 0xA34C;
    /**
     * Procedural data of the mask of the reflection map.
     */
    public static final int MAT_SXP_REFLMASK_DATA = 0xA338;
    /**
     * Automatic cubic reflection map parameters of a material.
     */
    public static final int MAT_ACUBIC = 0xA310;
    /**
     * File name of a texture map.
     */
    public static final int MAT_MAPNAME = 0xA300;
    /**
     * Tiling flags of a texture map.
     */
    public static final int MAT_MAP_TILING = 0xA351;
    /**
     * Blur amount applied to a texture map.
     */
    public static final int MAT_MAP_TEXBLUR = 0xA353;
    /**
     * Scale of a texture map along the U axis.
     */
    public static final int MAT_MAP_USCALE = 0xA354;
    /**
     * Scale of a texture map along the V axis.
     */
    public static final int MAT_MAP_VSCALE = 0xA356;
    /**
     * Offset of a texture map along the U axis.
     */
    public static final int MAT_MAP_UOFFSET = 0xA358;
    /**
     * Offset of a texture map along the V axis.
     */
    public static final int MAT_MAP_VOFFSET = 0xA35A;
    /**
     * Rotation angle of a texture map.
     */
    public static final int MAT_MAP_ANG = 0xA35C;
    /**
     * First color used for tinting a texture map.
     */
    public static final int MAT_MAP_COL1 = 0xA360;
    /**
     * Second color used for tinting a texture map.
     */
    public static final int MAT_MAP_COL2 = 0xA362;
    /**
     * Red channel tint color of a texture map.
     */
    public static final int MAT_MAP_RCOL = 0xA364;
    /**
     * Green channel tint color of a texture map.
     */
    public static final int MAT_MAP_GCOL = 0xA366;
    /**
     * Blue channel tint color of a texture map.
     */
    public static final int MAT_MAP_BCOL = 0xA368;

    /**
     * Named object chunk (mesh, light or camera) of the scene.
     */
    public static final int NAMED_OBJECT = 0x4000;
    /**
     * Directional (omni or spot) light object.
     */
    public static final int N_DIRECT_LIGHT = 0x4600;
    /**
     * Flag indicating that a light is switched off.
     */
    public static final int DL_OFF = 0x4620;
    /**
     * Outer range of a light.
     */
    public static final int DL_OUTER_RANGE = 0x465A;
    /**
     * Inner range of a light.
     */
    public static final int DL_INNER_RANGE = 0x4659;
    /**
     * Intensity multiplier of a light.
     */
    public static final int DL_MULTIPLIER = 0x465B;
    /**
     * List of objects excluded from the effect of a light.
     */
    public static final int DL_EXCLUDE = 0x4654;
    /**
     * Flag indicating that the intensity of a light attenuates with distance.
     */
    public static final int DL_ATTENUATE = 0x4625;
    /**
     * Spotlight parameters (target, hotspot and falloff).
     */
    public static final int DL_SPOTLIGHT = 0x4610;
    /**
     * Roll angle of a spotlight.
     */
    public static final int DL_SPOT_ROLL = 0x4656;
    /**
     * Flag indicating that a light casts shadows.
     */
    public static final int DL_SHADOWED = 0x4630;
    /**
     * Local shadow map parameters of a light.
     */
    public static final int DL_LOCAL_SHADOW2 = 0x4641;
    /**
     * Flag indicating that the cone of a spotlight is visible.
     */
    public static final int DL_SEE_CONE = 0x4650;
    /**
     * Flag indicating that a spotlight has a rectangular cone.
     */
    public static final int DL_SPOT_RECTANGULAR = 0x4651;
    /**
     * Aspect ratio of a rectangular spotlight.
     */
    public static final int DL_SPOT_ASPECT = 0x4657;
    /**
     * Bitmap projected by a spotlight.
     */
    public static final int DL_SPOT_PROJECTOR = 0x4653;
    /**
     * Flag indicating that a spotlight overshoots its cone.
     */
    public static final int DL_SPOT_OVERSHOOT = 0x4652;
    /**
     * Ray traced shadow bias of a light.
     */
    public static final int DL_RAY_BIAS = 0x4658;
    /**
     * Flag indicating that a light uses ray traced shadows.
     */
    public static final int DL_RAYSHAD = 0x4627;
    /**
     * Camera object.
     */
    public static final int N_CAMERA = 0x4700;
    /**
     * Flag indicating that the cone of a camera is visible.
     */
    public static final int CAM_SEE_CONE = 0x4710;
    /**
     * Near and far clipping ranges of a camera.
     */
    public static final int CAM_RANGES = 0x4720;
    /**
     * Flag indicating that an object is hidden.
     */
    public static final int OBJ_HIDDEN = 0x4010;
    /**
     * Flag indicating that an object is visible in the lofter.
     */
    public static final int OBJ_VIS_LOFTER = 0x4011;
    /**
     * Flag indicating that an object does not cast shadows.
     */
    public static final int OBJ_DOESNT_CAST = 0x4012;
    /**
     * Flag indicating that an object does not receive shadows.
     */
    public static final int OBJ_DONT_RCVSHADOW = 0x4017;
    /**
     * Flag indicating that an object is rendered as a matte object.
     */
    public static final int OBJ_MATTE = 0x4013;
    /**
     * Flag indicating that an object is rendered in fast mode.
     */
    public static final int OBJ_FAST = 0x4014;
    /**
     * Flag indicating that an object is procedural.
     */
    public static final int OBJ_PROCEDURAL = 0x4015;
    /**
     * Flag indicating that an object is frozen.
     */
    public static final int OBJ_FROZEN = 0x4016;
    /**
     * Triangular mesh object.
     */
    public static final int N_TRI_OBJECT = 0x4100;
    /**
     * Array of vertex coordinates of a mesh.
     */
    public static final int POINT_ARRAY = 0x4110;
    /**
     * Array of vertex flags of a mesh.
     */
    public static final int POINT_FLAG_ARRAY = 0x4111;
    /**
     * Array of triangular faces (vertex indices) of a mesh.
     */
    public static final int FACE_ARRAY = 0x4120;
    /**
     * Assignment of a material to a group of faces.
     */
    public static final int MSH_MAT_GROUP = 0x4130;
    /**
     * Smoothing group of each face of a mesh.
     */
    public static final int SMOOTH_GROUP = 0x4150;
    /**
     * Box mapping material names of a mesh.
     */
    public static final int MSH_BOXMAP = 0x4190;
    /**
     * Array of texture coordinates of a mesh.
     */
    public static final int TEX_VERTS = 0x4140;
    /**
     * Local transformation matrix of a mesh.
     */
    public static final int MESH_MATRIX = 0x4160;
    /**
     * Color used to display a mesh in the editor.
     */
    public static final int MESH_COLOR = 0x4165;
    /**
     * Texture mapping information of a mesh.
     */
    public static final int MESH_TEXTURE_INFO = 0x4170;

    /**
     * Keyframer data chunk containing the animation of the scene.
     */
    public static final int KFDATA = 0xB000;
    /**
     * Header of the keyframer data.
     */
    public static final int KFHDR = 0xB00A;
    /**
     * Range of frames of the animation segment.
     */
    public static final int KFSEG = 0xB008;
    /**
     * Current frame of the animation.
     */
    public static final int KFCURTIME = 0xB009;
    /**
     * Animation node of the ambient light.
     */
    public static final int AMBIENT_NODE_TAG = 0xB001;
    /**
     * Animation node of a mesh object.
     */
    public static final int OBJECT_NODE_TAG = 0xB002;
    /**
     * Animation node of a camera.
     */
    public static final int CAMERA_NODE_TAG = 0xB003;
    /**
     * Animation node of a camera target.
     */
    public static final int TARGET_NODE_TAG = 0xB004;
    /**
     * Animation node of a light.
     */
    public static final int LIGHT_NODE_TAG = 0xB005;
    /**
     * Animation node of a light target.
     */
    public static final int L_TARGET_NODE_TAG = 0xB006;
    /**
     * Animation node of a spotlight.
     */
    public static final int SPOTLIGHT_NODE_TAG = 0xB007;
    /**
     * Identifier of an animation node.
     */
    public static final int NODE_ID = 0xB030;
    /**
     * Header of an animation node (name, flags and hierarchy parent).
     */
    public static final int NODE_HDR = 0xB010;
    /**
     * Pivot point of an animation node.
     */
    public static final int PIVOT = 0xB013;
    /**
     * Instance name of an object.
     */
    public static final int INSTANCE_NAME = 0xB011;
    /**
     * Morph smoothing angle of an object.
     */
    public static final int MORPH_SMOOTH = 0xB015;
    /**
     * Bounding box of an object.
     */
    public static final int BOUNDBOX = 0xB014;
    /**
     * Position animation track.
     */
    public static final int POS_TRACK_TAG = 0xB020;
    /**
     * Color animation track.
     */
    public static final int COL_TRACK_TAG = 0xB025;
    /**
     * Rotation animation track.
     */
    public static final int ROT_TRACK_TAG = 0xB021;
    /**
     * Scale animation track.
     */
    public static final int SCL_TRACK_TAG = 0xB022;
    /**
     * Morph animation track.
     */
    public static final int MORPH_TRACK_TAG = 0xB026;
    /**
     * Field of view animation track of a camera.
     */
    public static final int FOV_TRACK_TAG = 0xB023;
    /**
     * Roll animation track of a camera or spotlight.
     */
    public static final int ROLL_TRACK_TAG = 0xB024;
    /**
     * Hotspot angle animation track of a spotlight.
     */
    public static final int HOT_TRACK_TAG = 0xB027;
    /**
     * Falloff angle animation track of a spotlight.
     */
    public static final int FALL_TRACK_TAG = 0xB028;
    /**
     * Visibility animation track of an object.
     */
    public static final int HIDE_TRACK_TAG = 0xB029;

    /**
     * Two-dimensional polygon shape.
     */
    public static final int POLY_2D = 0x5000;
    /**
     * Flag indicating that a shape is valid for lofting.
     */
    public static final int SHAPE_OK = 0x5010;
    /**
     * Flag indicating that a shape is not valid for lofting.
     */
    public static final int SHAPE_NOT_OK = 0x5011;
    /**
     * Hook (attachment point) of a shape.
     */
    public static final int SHAPE_HOOK = 0x5020;
    /**
     * Three-dimensional loft path.
     */
    public static final int PATH_3D = 0x6000;
    /**
     * Transformation matrix of a loft path.
     */
    public static final int PATH_MATRIX = 0x6005;
    /**
     * Two-dimensional loft shape.
     */
    public static final int SHAPE_2D = 0x6010;
    /**
     * Scale deformation curve of a loft object.
     */
    public static final int M_SCALE = 0x6020;
    /**
     * Twist deformation curve of a loft object.
     */
    public static final int M_TWIST = 0x6030;
    /**
     * Teeter deformation curve of a loft object.
     */
    public static final int M_TEETER = 0x6040;
    /**
     * Fit deformation curve of a loft object.
     */
    public static final int M_FIT = 0x6050;
    /**
     * Bevel deformation curve of a loft object.
     */
    public static final int M_BEVEL = 0x6060;
    /**
     * Deformation curve in the XZ plane.
     */
    public static final int XZ_CURVE = 0x6070;
    /**
     * Deformation curve in the YZ plane.
     */
    public static final int YZ_CURVE = 0x6080;
    /**
     * Percentage of interpolation between loft shapes.
     */
    public static final int INTERPCT = 0x6090;
    /**
     * Limit of the deformation of a loft object.
     */
    public static final int DEFORM_LIMIT = 0x60A0;

    /**
     * Flag indicating that the contour of a loft shape is used.
     */
    public static final int USE_CONTOUR = 0x6100;
    /**
     * Flag indicating that tweening between loft shapes is used.
     */
    public static final int USE_TWEEN = 0x6110;
    /**
     * Flag indicating that the scale deformation is used.
     */
    public static final int USE_SCALE = 0x6120;
    /**
     * Flag indicating that the twist deformation is used.
     */
    public static final int USE_TWIST = 0x6130;
    /**
     * Flag indicating that the teeter deformation is used.
     */
    public static final int USE_TEETER = 0x6140;
    /**
     * Flag indicating that the fit deformation is used.
     */
    public static final int USE_FIT = 0x6150;
    /**
     * Flag indicating that the bevel deformation is used.
     */
    public static final int USE_BEVEL = 0x6160;

    /**
     * Default viewport configuration of the editor.
     */
    public static final int DEFAULT_VIEW = 0x3000;
    /**
     * Top viewport of the editor.
     */
    public static final int VIEW_TOP = 0x3010;
    /**
     * Bottom viewport of the editor.
     */
    public static final int VIEW_BOTTOM = 0x3020;
    /**
     * Left viewport of the editor.
     */
    public static final int VIEW_LEFT = 0x3030;
    /**
     * Right viewport of the editor.
     */
    public static final int VIEW_RIGHT = 0x3040;
    /**
     * Front viewport of the editor.
     */
    public static final int VIEW_FRONT = 0x3050;
    /**
     * Back viewport of the editor.
     */
    public static final int VIEW_BACK = 0x3060;
    /**
     * User (perspective) viewport of the editor.
     */
    public static final int VIEW_USER = 0x3070;
    /**
     * Camera viewport of the editor.
     */
    public static final int VIEW_CAMERA = 0x3080;
    /**
     * Window viewport of the editor.
     */
    public static final int VIEW_WINDOW = 0x3090;

    /**
     * Viewport layout of the editor in older file versions.
     */
    public static final int VIEWPORT_LAYOUT_OLD = 0x7000;
    /**
     * Viewport data of the editor in older file versions.
     */
    public static final int VIEWPORT_DATA_OLD = 0x7010;
    /**
     * Viewport layout of the editor.
     */
    public static final int VIEWPORT_LAYOUT = 0x7001;
    /**
     * Viewport data of the editor.
     */
    public static final int VIEWPORT_DATA = 0x7011;
    /**
     * Extended viewport data of the editor.
     */
    public static final int VIEWPORT_DATA_3 = 0x7012;
    /**
     * Size of the viewport of the editor.
     */
    public static final int VIEWPORT_SIZE = 0x7020;
    /**
     * Network view (render farm) configuration.
     */
    public static final int NETWORK_VIEW = 0x7030;

    /**
     * Chunk identifier (unsigned 16-bit value).
     */
    private int chunkId;

    /**
     * Chunk size in bytes, including its header (unsigned 32-bit value).
     */
    private long size;

    /**
     * Position in the stream where this chunk starts.
     */
    private long startStreamPosition;
    /**
     * Position in the stream where this chunk ends.
     */
    private long endStreamPosition;

    /**
     * Constructor. Chunk identifier, size and stream positions are initially unavailable.
     */
    public ThreeDSChunk() {
        chunkId = -1;
        size = startStreamPosition = endStreamPosition = -1;
    }

    /**
     * Gets chunk identifier.
     *
     * @return chunk identifier, or a negative value if not available.
     */
    public int getChunkId() {
        return chunkId;
    }

    /**
     * Sets chunk identifier.
     *
     * @param chunkId chunk identifier.
     */
    public void setChunkId(final int chunkId) {
        this.chunkId = chunkId;
    }

    /**
     * Indicates whether chunk identifier is available.
     *
     * @return true if chunk identifier is available, false otherwise.
     */
    public boolean isChunkIdAvailable() {
        return chunkId >= 0;
    }

    /**
     * Gets chunk size in bytes, including its header.
     *
     * @return chunk size, or a negative value if not available.
     */
    public long getSize() {
        return size;
    }

    /**
     * Sets chunk size in bytes, including its header.
     *
     * @param size chunk size.
     */
    public void setSize(final long size) {
        this.size = size;
    }

    /**
     * Indicates whether chunk size is available.
     *
     * @return true if chunk size is available, false otherwise.
     */
    public boolean isSizeAvailable() {
        return size >= 0;
    }

    /**
     * Gets position in the stream where this chunk starts.
     *
     * @return start position, or a negative value if not available.
     */
    public long getStartStreamPosition() {
        return startStreamPosition;
    }

    /**
     * Sets position in the stream where this chunk starts.
     *
     * @param startStreamPosition start position.
     */
    public void setStartStreamPosition(final long startStreamPosition) {
        this.startStreamPosition = startStreamPosition;
    }

    /**
     * Indicates whether the start position of this chunk is available.
     *
     * @return true if start position is available, false otherwise.
     */
    public boolean isStartStreamPositionAvailable() {
        return startStreamPosition >= 0;
    }

    /**
     * Gets position in the stream where this chunk ends.
     *
     * @return end position, or a negative value if not available.
     */
    public long getEndStreamPosition() {
        return endStreamPosition;
    }

    /**
     * Sets position in the stream where this chunk ends.
     *
     * @param endStreamPosition end position.
     */
    public void setEndStreamPosition(final long endStreamPosition) {
        this.endStreamPosition = endStreamPosition;
    }

    /**
     * Indicates whether the end position of this chunk is available.
     *
     * @return true if end position is available, false otherwise.
     */
    public boolean isEndStreamPositionAvailable() {
        return endStreamPosition >= 0;
    }

    /**
     * Reads a chunk header from the current position of provided file access. The start position is the position of the
     * file access before reading, followed by the identifier (unsigned 16-bit) and the size (unsigned 32-bit), both
     * little endian. The end position is computed as the start position plus the size. The file access is left
     * positioned right after the header.
     *
     * @param fileAccess file access to read the chunk header from.
     * @return header of the chunk read.
     * @throws IOException if an I/O error occurs.
     */
    public static ThreeDSChunk read(final AbstractFileAccess fileAccess) throws IOException {
        final var chunk = new ThreeDSChunk();
        chunk.startStreamPosition = fileAccess.getPosition();
        chunk.chunkId = fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
        chunk.size = fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE);
        chunk.endStreamPosition = chunk.startStreamPosition + chunk.size;

        return chunk;
    }
}
