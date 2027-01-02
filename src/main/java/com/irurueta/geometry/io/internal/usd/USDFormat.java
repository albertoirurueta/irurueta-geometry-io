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
package com.irurueta.geometry.io.internal.usd;

/**
 * Constants of the USD formats (USDA, USDC and USDZ) shared by the writers and the reader: magic values, extensions,
 * names of prim types, attributes, shader identifiers, tokens and names of the root prim and of the textures folder.
 */
public final class USDFormat {

    /**
     * Text of the first line of a USDA layer, without the version.
     */
    public static final String USDA_MAGIC = "#usda";

    /**
     * Magic at the start of a USDC (crate) file.
     */
    public static final String USDC_MAGIC = "PXR-USDC";

    /**
     * Extension of a text layer, with the dot.
     */
    public static final String EXTENSION_USDA = ".usda";

    /**
     * Extension of a binary layer, with the dot.
     */
    public static final String EXTENSION_USDC = ".usdc";

    /**
     * Extension of a layer whose encoding is given by its contents, with the dot.
     */
    public static final String EXTENSION_USD = ".usd";

    /**
     * Name of the root prim, which is the default prim of the layer.
     */
    public static final String ROOT_PRIM = "Root";

    /**
     * Name of the folder of the textures, inside a package and next to a plain layer.
     */
    public static final String TEXTURES_FOLDER = "textures";

    /**
     * Prim type {@code Xform}.
     */
    public static final String TYPE_XFORM = "Xform";

    /**
     * Prim type {@code Mesh}.
     */
    public static final String TYPE_MESH = "Mesh";

    /**
     * Prim type {@code Points}.
     */
    public static final String TYPE_POINTS = "Points";

    /**
     * Prim type {@code BasisCurves}.
     */
    public static final String TYPE_BASIS_CURVES = "BasisCurves";

    /**
     * Value of {@code kind} of the root prim.
     */
    public static final String KIND_COMPONENT = "component";

    /**
     * Name of the API schema of material bindings.
     */
    public static final String API_MATERIAL_BINDING = "MaterialBindingAPI";

    /**
     * Attribute type {@code token}.
     */
    public static final String TYPE_TOKEN = "token";

    /**
     * Attribute type {@code bool}.
     */
    public static final String TYPE_BOOL = "bool";

    /**
     * Attribute type {@code float[]}.
     */
    public static final String TYPE_FLOAT_ARRAY = "float[]";

    /**
     * Attribute type {@code float2[]}.
     */
    public static final String TYPE_FLOAT2_ARRAY = "float2[]";

    /**
     * Attribute type {@code float3[]}.
     */
    public static final String TYPE_FLOAT3_ARRAY = "float3[]";

    /**
     * Attribute type {@code float4[]}.
     */
    public static final String TYPE_FLOAT4_ARRAY = "float4[]";

    /**
     * Attribute type {@code point3f[]}.
     */
    public static final String TYPE_POINT3F_ARRAY = "point3f[]";

    /**
     * Attribute type {@code normal3f[]}.
     */
    public static final String TYPE_NORMAL3F_ARRAY = "normal3f[]";

    /**
     * Attribute type {@code color3f[]}.
     */
    public static final String TYPE_COLOR3F_ARRAY = "color3f[]";

    /**
     * Attribute type {@code texCoord2f[]}.
     */
    public static final String TYPE_TEXCOORD2F_ARRAY = "texCoord2f[]";

    /**
     * Attribute type {@code matrix4d}.
     */
    public static final String TYPE_MATRIX4D = "matrix4d";

    /**
     * Attribute type {@code token[]}.
     */
    public static final String TYPE_TOKEN_ARRAY = "token[]";

    /**
     * Attribute {@code points}.
     */
    public static final String ATTR_POINTS = "points";

    /**
     * Attribute {@code normals}.
     */
    public static final String ATTR_NORMALS = "normals";

    /**
     * Attribute {@code extent}.
     */
    public static final String ATTR_EXTENT = "extent";

    /**
     * Attribute {@code faceVertexCounts}.
     */
    public static final String ATTR_FACE_VERTEX_COUNTS = "faceVertexCounts";

    /**
     * Attribute {@code faceVertexIndices}.
     */
    public static final String ATTR_FACE_VERTEX_INDICES = "faceVertexIndices";

    /**
     * Attribute {@code curveVertexCounts}.
     */
    public static final String ATTR_CURVE_VERTEX_COUNTS = "curveVertexCounts";

    /**
     * Attribute {@code subdivisionScheme}.
     */
    public static final String ATTR_SUBDIVISION_SCHEME = "subdivisionScheme";

    /**
     * Attribute {@code doubleSided}.
     */
    public static final String ATTR_DOUBLE_SIDED = "doubleSided";

    /**
     * Attribute {@code widths}.
     */
    public static final String ATTR_WIDTHS = "widths";

    /**
     * Attribute {@code type} of curves.
     */
    public static final String ATTR_CURVE_TYPE = "type";

    /**
     * Attribute {@code xformOp:transform}.
     */
    public static final String ATTR_XFORM_OP_TRANSFORM = "xformOp:transform";

    /**
     * Attribute {@code xformOpOrder}.
     */
    public static final String ATTR_XFORM_OP_ORDER = "xformOpOrder";

    /**
     * Prefix of the primvars.
     */
    public static final String PRIMVAR_PREFIX = "primvars:";

    /**
     * Primvar {@code st}, first set of texture coordinates.
     */
    public static final String PRIMVAR_ST = "primvars:st";

    /**
     * Primvar {@code st1}, second set of texture coordinates.
     */
    public static final String PRIMVAR_ST1 = "primvars:st1";

    /**
     * Primvar {@code displayColor}.
     */
    public static final String PRIMVAR_DISPLAY_COLOR = "primvars:displayColor";

    /**
     * Primvar {@code displayOpacity}.
     */
    public static final String PRIMVAR_DISPLAY_OPACITY = "primvars:displayOpacity";

    /**
     * Name of the set of texture coordinates read by a shader, first set.
     */
    public static final String ST = "st";

    /**
     * Name of the set of texture coordinates read by a shader, second set.
     */
    public static final String ST1 = "st1";

    /**
     * Name of the colours as read by a shader.
     */
    public static final String DISPLAY_COLOR = "displayColor";

    /**
     * Name of the primvar of the opacity of the vertices, without namespace.
     */
    public static final String DISPLAY_OPACITY = "displayOpacity";

    /**
     * Interpolation {@code vertex}.
     */
    public static final String INTERPOLATION_VERTEX = "vertex";

    /**
     * Interpolation {@code constant}.
     */
    public static final String INTERPOLATION_CONSTANT = "constant";

    /**
     * Value {@code none} of the subdivision scheme.
     */
    public static final String SUBDIVISION_NONE = "none";

    /**
     * Value {@code linear} of the type of curves.
     */
    public static final String CURVE_LINEAR = "linear";

    /**
     * Relationship {@code material:binding}.
     */
    public static final String REL_MATERIAL_BINDING = "material:binding";

    /**
     * Default value of {@code metersPerUnit}.
     */
    public static final double DEFAULT_METERS_PER_UNIT = 1.0;

    /**
     * Size in bytes of the header of a crate file (magic, version, table of contents offset and reserved bytes).
     */
    public static final int USDC_HEADER_SIZE = 88;

    /**
     * Version of the USDA text format written and read.
     */
    static final String USDA_VERSION = "1.0";

    /**
     * Header of a USDA layer written here.
     */
    static final String USDA_HEADER = USDA_MAGIC + " " + USDA_VERSION;

    /**
     * Major version of the crate file written.
     */
    static final int USDC_VERSION_MAJOR = 0;

    /**
     * Minor version of the crate file written.
     */
    static final int USDC_VERSION_MINOR = 8;

    /**
     * Patch version of the crate file written.
     */
    static final int USDC_VERSION_PATCH = 0;

    /**
     * Alignment in bytes of the data of every file of a USDZ package.
     */
    static final int USDZ_ALIGNMENT = 64;

    /**
     * Extension of a USDZ package, with the dot.
     */
    static final String EXTENSION_USDZ = ".usdz";

    /**
     * Path of the root prim.
     */
    static final String ROOT_PATH = "/" + ROOT_PRIM;

    /**
     * Name of the folder of the materials, a child of the root prim.
     */
    static final String MATERIALS_PRIM = "Materials";

    /**
     * Prim type {@code Scope}.
     */
    static final String TYPE_SCOPE = "Scope";

    /**
     * Prim type {@code Material}.
     */
    static final String TYPE_MATERIAL = "Material";

    /**
     * Prim type {@code Shader}.
     */
    static final String TYPE_SHADER = "Shader";

    /**
     * Specifier {@code def}.
     */
    static final String SPECIFIER_DEF = "def";

    /**
     * Specifier {@code over}.
     */
    static final String SPECIFIER_OVER = "over";

    /**
     * Specifier {@code class}.
     */
    static final String SPECIFIER_CLASS = "class";

    /**
     * Layer metadata {@code defaultPrim}.
     */
    static final String META_DEFAULT_PRIM = "defaultPrim";

    /**
     * Layer metadata {@code metersPerUnit}.
     */
    static final String META_METERS_PER_UNIT = "metersPerUnit";

    /**
     * Layer metadata {@code upAxis}.
     */
    static final String META_UP_AXIS = "upAxis";

    /**
     * Prim metadata {@code kind}.
     */
    static final String META_KIND = "kind";

    /**
     * Prim metadata {@code displayName}.
     */
    static final String META_DISPLAY_NAME = "displayName";

    /**
     * Prim metadata {@code apiSchemas}.
     */
    static final String META_API_SCHEMAS = "apiSchemas";

    /**
     * Attribute type {@code int}.
     */
    static final String TYPE_INT = "int";

    /**
     * Attribute type {@code int[]}.
     */
    static final String TYPE_INT_ARRAY = "int[]";

    /**
     * Attribute type {@code float}.
     */
    static final String TYPE_FLOAT = "float";

    /**
     * Attribute type {@code float2}.
     */
    static final String TYPE_FLOAT2 = "float2";

    /**
     * Attribute type {@code float3}.
     */
    static final String TYPE_FLOAT3 = "float3";

    /**
     * Attribute type {@code color3f}.
     */
    static final String TYPE_COLOR3F = "color3f";

    /**
     * Attribute type {@code asset}.
     */
    static final String TYPE_ASSET = "asset";

    /**
     * Suffix of the metadata {@code interpolation} of a primvar.
     */
    static final String META_INTERPOLATION = "interpolation";

    /**
     * Interpolation {@code faceVarying}.
     */
    static final String INTERPOLATION_FACE_VARYING = "faceVarying";

    /**
     * Interpolation {@code uniform}.
     */
    static final String INTERPOLATION_UNIFORM = "uniform";

    /**
     * Output {@code outputs:surface} of a material.
     */
    static final String OUT_SURFACE = "outputs:surface";

    /**
     * Output {@code outputs:rgb} of a texture.
     */
    static final String OUT_RGB = "outputs:rgb";

    /**
     * Output {@code outputs:r} of a texture.
     */
    static final String OUT_R = "outputs:r";

    /**
     * Output {@code outputs:g} of a texture.
     */
    static final String OUT_G = "outputs:g";

    /**
     * Output {@code outputs:b} of a texture.
     */
    static final String OUT_B = "outputs:b";

    /**
     * Output {@code outputs:a} of a texture.
     */
    static final String OUT_A = "outputs:a";

    /**
     * Output {@code outputs:result} of a primvar reader or a 2D transform.
     */
    static final String OUT_RESULT = "outputs:result";

    /**
     * Prefix of the inputs of a shader.
     */
    static final String INPUTS_PREFIX = "inputs:";

    /**
     * Attribute {@code info:id} of a shader.
     */
    static final String INFO_ID = "info:id";

    /**
     * Shader identifier {@code UsdPreviewSurface}.
     */
    static final String SHADER_PREVIEW_SURFACE = "UsdPreviewSurface";

    /**
     * Shader identifier {@code UsdUVTexture}.
     */
    static final String SHADER_UV_TEXTURE = "UsdUVTexture";

    /**
     * Shader identifier {@code UsdTransform2d}.
     */
    static final String SHADER_TRANSFORM_2D = "UsdTransform2d";

    /**
     * Identifier of the shader that reads a primvar with one float.
     */
    static final String SHADER_PRIMVAR_READER_FLOAT = "UsdPrimvarReader_float";

    /**
     * Shader identifier {@code UsdPrimvarReader_float2}.
     */
    static final String SHADER_PRIMVAR_READER_FLOAT2 = "UsdPrimvarReader_float2";

    /**
     * Shader identifier {@code UsdPrimvarReader_float3}.
     */
    static final String SHADER_PRIMVAR_READER_FLOAT3 = "UsdPrimvarReader_float3";

    /**
     * Input {@code diffuseColor}.
     */
    static final String INPUT_DIFFUSE_COLOR = "diffuseColor";

    /**
     * Input {@code opacity}.
     */
    static final String INPUT_OPACITY = "opacity";

    /**
     * Input {@code opacityThreshold}.
     */
    static final String INPUT_OPACITY_THRESHOLD = "opacityThreshold";

    /**
     * Input {@code metallic}.
     */
    static final String INPUT_METALLIC = "metallic";

    /**
     * Input {@code roughness}.
     */
    static final String INPUT_ROUGHNESS = "roughness";

    /**
     * Input {@code emissiveColor}.
     */
    static final String INPUT_EMISSIVE_COLOR = "emissiveColor";

    /**
     * Input {@code normal}.
     */
    static final String INPUT_NORMAL = "normal";

    /**
     * Input {@code occlusion}.
     */
    static final String INPUT_OCCLUSION = "occlusion";

    /**
     * Input {@code useSpecularWorkflow}.
     */
    static final String INPUT_USE_SPECULAR_WORKFLOW = "useSpecularWorkflow";

    /**
     * Input {@code file} of a texture.
     */
    static final String INPUT_FILE = "file";

    /**
     * Input {@code st} of a texture.
     */
    static final String INPUT_ST = ST;

    /**
     * Input {@code wrapS} of a texture.
     */
    static final String INPUT_WRAP_S = "wrapS";

    /**
     * Input {@code wrapT} of a texture.
     */
    static final String INPUT_WRAP_T = "wrapT";

    /**
     * Input {@code scale} of a texture or of a 2D transform.
     */
    static final String INPUT_SCALE = "scale";

    /**
     * Input {@code bias} of a texture.
     */
    static final String INPUT_BIAS = "bias";

    /**
     * Input {@code sourceColorSpace} of a texture.
     */
    static final String INPUT_SOURCE_COLOR_SPACE = "sourceColorSpace";

    /**
     * Input {@code rotation} of a 2D transform.
     */
    static final String INPUT_ROTATION = "rotation";

    /**
     * Input {@code translation} of a 2D transform.
     */
    static final String INPUT_TRANSLATION = "translation";

    /**
     * Input {@code in} of a 2D transform.
     */
    static final String INPUT_IN = "in";

    /**
     * Input {@code varname} of a primvar reader.
     */
    static final String INPUT_VARNAME = "varname";

    /**
     * Wrap mode {@code repeat}.
     */
    static final String WRAP_REPEAT = "repeat";

    /**
     * Wrap mode {@code clamp}.
     */
    static final String WRAP_CLAMP = "clamp";

    /**
     * Wrap mode {@code mirror}.
     */
    static final String WRAP_MIRROR = "mirror";

    /**
     * Colour space {@code sRGB}.
     */
    static final String COLOR_SPACE_SRGB = "sRGB";

    /**
     * Colour space {@code raw}.
     */
    static final String COLOR_SPACE_RAW = "raw";

    /**
     * Prim type {@code GeomSubset}.
     */
    static final String TYPE_GEOM_SUBSET = "GeomSubset";

    /**
     * Attribute {@code indices} of a subset.
     */
    static final String ATTR_INDICES = "indices";

    /**
     * Attribute {@code elementType} of a subset.
     */
    static final String ATTR_ELEMENT_TYPE = "elementType";

    /**
     * Attribute {@code familyName} of a subset.
     */
    static final String ATTR_FAMILY_NAME = "familyName";

    /**
     * Attribute {@code orientation} of a mesh.
     */
    static final String ATTR_ORIENTATION = "orientation";

    /**
     * Element type {@code face}, the default of a subset.
     */
    static final String ELEMENT_TYPE_FACE = "face";

    /**
     * Family of the subsets that bind materials.
     */
    static final String FAMILY_MATERIAL_BIND = "materialBind";

    /**
     * Orientation {@code leftHanded}.
     */
    static final String ORIENTATION_LEFT_HANDED = "leftHanded";

    /**
     * Metadata {@code elementSize} of a primvar.
     */
    static final String META_ELEMENT_SIZE = "elementSize";

    /**
     * Primvar {@code normals}, which wins over {@link #ATTR_NORMALS}.
     */
    static final String PRIMVAR_NORMALS = PRIMVAR_PREFIX + ATTR_NORMALS;

    /**
     * Interpolation {@code varying}.
     */
    static final String INTERPOLATION_VARYING = "varying";

    /**
     * Metadata {@code timeCodesPerSecond} of a layer.
     */
    static final String META_TIME_CODES_PER_SECOND = "timeCodesPerSecond";

    /**
     * Metadata {@code framesPerSecond} of a layer.
     */
    static final String META_FRAMES_PER_SECOND = "framesPerSecond";

    /**
     * Metadata {@code startTimeCode} of a layer.
     */
    static final String META_START_TIME_CODE = "startTimeCode";

    /**
     * Metadata {@code endTimeCode} of a layer.
     */
    static final String META_END_TIME_CODE = "endTimeCode";

    /**
     * Type of an array of unsigned integers.
     */
    static final String TYPE_UINT_ARRAY = "uint[]";

    /**
     * Prim type {@code SkelRoot}.
     */
    static final String TYPE_SKEL_ROOT = "SkelRoot";

    /**
     * Prim type {@code Camera}.
     */
    static final String TYPE_CAMERA = "Camera";

    /**
     * Prim type {@code Skeleton}.
     */
    static final String TYPE_SKELETON = "Skeleton";

    /**
     * Prim type {@code SkelAnimation}.
     */
    static final String TYPE_SKEL_ANIMATION = "SkelAnimation";

    /**
     * Prim type {@code BlendShape}.
     */
    static final String TYPE_BLEND_SHAPE = "BlendShape";

    /**
     * Attribute {@code visibility}.
     */
    static final String ATTR_VISIBILITY = "visibility";

    /**
     * Namespace of the properties of UsdSkel.
     */
    static final String SKEL_PREFIX = "skel:";

    /**
     * Namespace of the primvars of UsdSkel.
     */
    static final String PRIMVAR_SKEL_PREFIX = PRIMVAR_PREFIX + SKEL_PREFIX;

    /**
     * Primvar with the joints of the influences.
     */
    static final String PRIMVAR_JOINT_INDICES = PRIMVAR_SKEL_PREFIX + "jointIndices";

    /**
     * Primvar with the weights of the influences.
     */
    static final String PRIMVAR_JOINT_WEIGHTS = PRIMVAR_SKEL_PREFIX + "jointWeights";

    /**
     * Primvar with the geometry bind transform.
     */
    static final String PRIMVAR_GEOM_BIND_TRANSFORM = PRIMVAR_SKEL_PREFIX + "geomBindTransform";

    /**
     * Relationship with the skeleton.
     */
    static final String REL_SKELETON = SKEL_PREFIX + "skeleton";

    /**
     * Relationship with the skeletal animation.
     */
    static final String REL_ANIMATION_SOURCE = SKEL_PREFIX + "animationSource";

    /**
     * Relationship with the blend shapes.
     */
    static final String REL_BLEND_SHAPE_TARGETS = SKEL_PREFIX + "blendShapeTargets";

    /**
     * Attribute {@code joints} of a skeleton or a skeletal animation.
     */
    static final String ATTR_JOINTS = "joints";

    /**
     * Attribute {@code blendShapes} of a skeletal animation.
     */
    static final String ATTR_BLEND_SHAPES = "blendShapes";

    /**
     * Attribute with the joints of a mesh.
     */
    static final String ATTR_SKEL_JOINTS = SKEL_PREFIX + ATTR_JOINTS;

    /**
     * Attribute with the names of the blend shapes of a mesh.
     */
    static final String ATTR_SKEL_BLEND_SHAPES = SKEL_PREFIX + ATTR_BLEND_SHAPES;

    /**
     * Attribute with the skinning method.
     */
    static final String ATTR_SKINNING_METHOD = SKEL_PREFIX + "skinningMethod";

    /**
     * Skinning method that is not supported.
     */
    static final String SKINNING_DUAL_QUATERNION = "dualQuaternion";

    /**
     * Attribute {@code bindTransforms} of a skeleton.
     */
    static final String ATTR_BIND_TRANSFORMS = "bindTransforms";

    /**
     * Attribute {@code restTransforms} of a skeleton.
     */
    static final String ATTR_REST_TRANSFORMS = "restTransforms";

    /**
     * Attribute {@code translations} of a skeletal animation.
     */
    static final String ATTR_TRANSLATIONS = "translations";

    /**
     * Attribute {@code rotations} of a skeletal animation.
     */
    static final String ATTR_ROTATIONS = "rotations";

    /**
     * Attribute {@code scales} of a skeletal animation.
     */
    static final String ATTR_SCALES = "scales";

    /**
     * Attribute {@code blendShapeWeights} of a skeletal animation.
     */
    static final String ATTR_BLEND_SHAPE_WEIGHTS = "blendShapeWeights";

    /**
     * Attribute {@code offsets} of a blend shape.
     */
    static final String ATTR_OFFSETS = "offsets";

    /**
     * Attribute {@code normalOffsets} of a blend shape.
     */
    static final String ATTR_NORMAL_OFFSETS = "normalOffsets";

    /**
     * Attribute {@code pointIndices} of a blend shape.
     */
    static final String ATTR_POINT_INDICES = "pointIndices";

    /**
     * Prevents instantiation.
     */
    private USDFormat() {
    }
}
