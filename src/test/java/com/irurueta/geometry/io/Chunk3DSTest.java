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

import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link Chunk3DS}.
 */
class Chunk3DSTest {

    /**
     * Minimum random value.
     */
    private static final int MIN_VALUE = 0;

    /**
     * Maximum random value.
     */
    private static final int MAX_VALUE = 1000;

    /**
     * Seed for random generators, so that tests are reproducible.
     */
    private static final long SEED = 123456L;

    /**
     * Value of identifier, size and stream positions when they are not available.
     */
    private static final int UNAVAILABLE = -1;

    /**
     * Name of the file used to test loading.
     */
    private static final String FILE_NAME = "chunk.3ds";

    /**
     * Bytes of a chunk with id 0x4D4D and size 16, both little endian.
     */
    private static final byte[] CHUNK_BYTES = {0x4D, 0x4D, 0x10, 0x00, 0x00, 0x00};

    /**
     * Size of the chunk stored in {@link #CHUNK_BYTES}.
     */
    private static final int CHUNK_SIZE = 16;

    /**
     * Verifies that each constant of the 3DS format has its expected value.
     *
     * @param name     name of the constant (used to identify failures).
     * @param actual   value of the constant.
     * @param expected expected value of the constant.
     */
    @ParameterizedTest(name = "{0} = {2}")
    @MethodSource("expectedConstants")
    void constants_whenAnyChunkType_haveExpectedValue(final String name, final int actual, final int expected) {
        assertEquals(expected, actual, name);
    }

    /**
     * Verifies that a new chunk has no available data.
     */
    @Test
    void constructor_whenDefault_hasNoAvailableData() {
        final var chunk = new Chunk3DS();

        assertEquals(UNAVAILABLE, chunk.getChunkId());
        assertFalse(chunk.isChunkIdAvailable());
        assertEquals(UNAVAILABLE, chunk.getSize());
        assertFalse(chunk.isSizeAvailable());
        assertEquals(UNAVAILABLE, chunk.getStartStreamPosition());
        assertFalse(chunk.isStartStreamPositionAvailable());
        assertEquals(UNAVAILABLE, chunk.getEndStreamPosition());
        assertFalse(chunk.isEndStreamPositionAvailable());
    }

    /**
     * Verifies that a chunk identifier is stored and becomes available.
     */
    @Test
    void setChunkId_whenValue_storesValueAndMakesItAvailable() {
        final var chunk = new Chunk3DS();
        final var id = randomValue();

        chunk.setChunkId(id);

        assertEquals(id, chunk.getChunkId());
        assertTrue(chunk.isChunkIdAvailable());
    }

    /**
     * Verifies that a chunk size is stored and becomes available.
     */
    @Test
    void setSize_whenValue_storesValueAndMakesItAvailable() {
        final var chunk = new Chunk3DS();
        final var size = randomValue();

        chunk.setSize(size);

        assertEquals(size, chunk.getSize());
        assertTrue(chunk.isSizeAvailable());
    }

    /**
     * Verifies that a start stream position is stored and becomes available.
     */
    @Test
    void setStartStreamPosition_whenValue_storesValueAndMakesItAvailable() {
        final var chunk = new Chunk3DS();
        final var pos = randomValue();

        chunk.setStartStreamPosition(pos);

        assertEquals(pos, chunk.getStartStreamPosition());
        assertTrue(chunk.isStartStreamPositionAvailable());
    }

    /**
     * Verifies that an end stream position is stored and becomes available.
     */
    @Test
    void setEndStreamPosition_whenValue_storesValueAndMakesItAvailable() {
        final var chunk = new Chunk3DS();
        final var pos = randomValue();

        chunk.setEndStreamPosition(pos);

        assertEquals(pos, chunk.getEndStreamPosition());
        assertTrue(chunk.isEndStreamPositionAvailable());
    }

    /**
     * Checks that identifier, size and stream positions of a chunk are read from a file.
     *
     * @param dir temporary directory.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void load_whenFileContainsChunkHeader_readsIdSizeAndPositions(@TempDir final File dir) throws IOException {
        final var file = new File(dir, FILE_NAME);
        Files.write(file.toPath(), CHUNK_BYTES);

        try (final var reader = new FileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var chunk = Chunk3DS.load(reader);

            assertEquals(Chunk3DS.M3DMAGIC, chunk.getChunkId());
            assertEquals(CHUNK_SIZE, chunk.getSize());
            assertEquals(0, chunk.getStartStreamPosition());
            assertEquals(CHUNK_SIZE, chunk.getEndStreamPosition());
        }
    }

    /**
     * Generates a random value within the allowed range.
     *
     * @return random value.
     */
    private static int randomValue() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        return randomizer.nextInt(MIN_VALUE, MAX_VALUE);
    }

    /**
     * Table of chunk constants and their expected values.
     *
     * @return stream of (constant name, actual value, expected value).
     */
    private static Stream<Arguments> expectedConstants() {
        return Stream.of(new Object[][] {
                {"NULL_CHUNK", Chunk3DS.NULL_CHUNK, 0x0000},
                {"M3DMAGIC", Chunk3DS.M3DMAGIC, 0x4D4D},
                {"SMAGIC", Chunk3DS.SMAGIC, 0x2D2D},
                {"LMAGIC", Chunk3DS.LMAGIC, 0x2D3D},
                {"MLIBMAGIC", Chunk3DS.MLIBMAGIC, 0x3DAA},
                {"MATMAGIC", Chunk3DS.MATMAGIC, 0x3DFF},
                {"CMAGIC", Chunk3DS.CMAGIC, 0xC23D},
                {"M3D_VERSION", Chunk3DS.M3D_VERSION, 0x0002},
                {"M3D_KFVERSION", Chunk3DS.M3D_KFVERSION, 0x0005},
                {"COLOR_F", Chunk3DS.COLOR_F, 0x0010},
                {"COLOR_24", Chunk3DS.COLOR_24, 0x0011},
                {"LIN_COLOR_24", Chunk3DS.LIN_COLOR_24, 0x0012},
                {"LIN_COLOR_F", Chunk3DS.LIN_COLOR_F, 0x0013},
                {"INT_PERCENTAGE", Chunk3DS.INT_PERCENTAGE, 0x0030},
                {"FLOAT_PERCENTAGE", Chunk3DS.FLOAT_PERCENTAGE, 0x0031},
                {"MDATA", Chunk3DS.MDATA, 0x3D3D},
                {"MESH_VERSION", Chunk3DS.MESH_VERSION, 0x3D3E},
                {"MASTER_SCALE", Chunk3DS.MASTER_SCALE, 0x0100},
                {"LO_SHADOW_BIAS", Chunk3DS.LO_SHADOW_BIAS, 0x1400},
                {"HI_SHADOW_BIAS", Chunk3DS.HI_SHADOW_BIAS, 0x1410},
                {"SHADOW_MAP_SIZE", Chunk3DS.SHADOW_MAP_SIZE, 0x1420},
                {"SHADOW_SAMPLES", Chunk3DS.SHADOW_SAMPLES, 0x1430},
                {"SHADOW_RANGE", Chunk3DS.SHADOW_RANGE, 0x1440},
                {"SHADOW_FILTER", Chunk3DS.SHADOW_FILTER, 0x1450},
                {"RAY_BIAS", Chunk3DS.RAY_BIAS, 0x1460},
                {"O_CONSTS", Chunk3DS.O_CONSTS, 0x1500},
                {"AMBIENT_LIGHT", Chunk3DS.AMBIENT_LIGHT, 0x2100},
                {"BIT_MAP", Chunk3DS.BIT_MAP, 0x1100},
                {"SOLID_BGND", Chunk3DS.SOLID_BGND, 0x1200},
                {"V_GRADIENT", Chunk3DS.V_GRADIENT, 0x1300},
                {"USE_BIT_MAP", Chunk3DS.USE_BIT_MAP, 0x1101},
                {"USE_SOLID_BGND", Chunk3DS.USE_SOLID_BGND, 0x1201},
                {"USE_V_GRADIENT", Chunk3DS.USE_V_GRADIENT, 0x1301},
                {"FOG", Chunk3DS.FOG, 0x2200},
                {"FOG_BGND", Chunk3DS.FOG_BGND, 0x2210},
                {"LAYER_FOG", Chunk3DS.LAYER_FOG, 0x2302},
                {"DISTANCE_CUE", Chunk3DS.DISTANCE_CUE, 0x2300},
                {"DCUE_BGND", Chunk3DS.DCUE_BGND, 0x2310},
                {"USE_FOG", Chunk3DS.USE_FOG, 0x2201},
                {"USE_LAYER_FOG", Chunk3DS.USE_LAYER_FOG, 0x2303},
                {"USE_DISTANCE_CUE", Chunk3DS.USE_DISTANCE_CUE, 0x2301},
                {"MAT_ENTRY", Chunk3DS.MAT_ENTRY, 0xAFFF},
                {"MAT_NAME", Chunk3DS.MAT_NAME, 0xA000},
                {"MAT_AMBIENT", Chunk3DS.MAT_AMBIENT, 0xA010},
                {"MAT_DIFFUSE", Chunk3DS.MAT_DIFFUSE, 0xA020},
                {"MAT_SPECULAR", Chunk3DS.MAT_SPECULAR, 0xA030},
                {"MAT_SHININESS", Chunk3DS.MAT_SHININESS, 0xA040},
                {"MAT_SHIN2PCT", Chunk3DS.MAT_SHIN2PCT, 0xA041},
                {"MAT_TRANSPARENCY", Chunk3DS.MAT_TRANSPARENCY, 0xA050},
                {"MAT_XPFALL", Chunk3DS.MAT_XPFALL, 0xA052},
                {"MAT_USE_XPFALL", Chunk3DS.MAT_USE_XPFALL, 0xA240},
                {"MAT_REFBLUR", Chunk3DS.MAT_REFBLUR, 0xA053},
                {"MAT_SHADING", Chunk3DS.MAT_SHADING, 0xA100},
                {"MAT_USE_REFBLUR", Chunk3DS.MAT_USE_REFBLUR, 0xA250},
                {"MAT_SELF_ILLUM", Chunk3DS.MAT_SELF_ILLUM, 0xA080},
                {"MAT_TWO_SIDE", Chunk3DS.MAT_TWO_SIDE, 0xA081},
                {"MAT_DECAL", Chunk3DS.MAT_DECAL, 0xA082},
                {"MAT_ADDITIVE", Chunk3DS.MAT_ADDITIVE, 0xA083},
                {"MAT_SELF_ILPCT", Chunk3DS.MAT_SELF_ILPCT, 0xA084},
                {"MAT_WIRE", Chunk3DS.MAT_WIRE, 0xA085},
                {"MAT_FACEMAP", Chunk3DS.MAT_FACEMAP, 0xA088},
                {"MAT_PHONGSOFT", Chunk3DS.MAT_PHONGSOFT, 0xA08C},
                {"MAT_WIREABS", Chunk3DS.MAT_WIREABS, 0xA08E},
                {"MAT_WIRE_SIZE", Chunk3DS.MAT_WIRE_SIZE, 0xA087},
                {"MAT_TEXMAP", Chunk3DS.MAT_TEXMAP, 0xA200},
                {"MAT_SXP_TEXT_DATA", Chunk3DS.MAT_SXP_TEXT_DATA, 0xA320},
                {"MAT_TEXMASK", Chunk3DS.MAT_TEXMASK, 0xA33E},
                {"MAT_SXP_TEXTMASK_DATA", Chunk3DS.MAT_SXP_TEXTMASK_DATA, 0xA32A},
                {"MAT_TEX2MAP", Chunk3DS.MAT_TEX2MAP, 0xA33A},
                {"MAT_SXP_TEXT2_DATA", Chunk3DS.MAT_SXP_TEXT2_DATA, 0xA321},
                {"MAT_TEX2MASK", Chunk3DS.MAT_TEX2MASK, 0xA340},
                {"MAT_SXP_TEXT2MASK_DATA", Chunk3DS.MAT_SXP_TEXT2MASK_DATA, 0xA32C},
                {"MAT_OPACMAP", Chunk3DS.MAT_OPACMAP, 0xA210},
                {"MAT_SXP_OPAC_DATA", Chunk3DS.MAT_SXP_OPAC_DATA, 0xA322},
                {"MAT_OPACMASK", Chunk3DS.MAT_OPACMASK, 0xA342},
                {"MAT_SXP_OPACMASK_DATA", Chunk3DS.MAT_SXP_OPACMASK_DATA, 0xA32E},
                {"MAT_BUMPMAP", Chunk3DS.MAT_BUMPMAP, 0xA230},
                {"MAT_SXP_BUMP_DATA", Chunk3DS.MAT_SXP_BUMP_DATA, 0xA324},
                {"MAT_BUMPMASK", Chunk3DS.MAT_BUMPMASK, 0xA344},
                {"MAT_SXP_BUMPMASK_DATA", Chunk3DS.MAT_SXP_BUMPMASK_DATA, 0xA330},
                {"MAT_SPECMAP", Chunk3DS.MAT_SPECMAP, 0xA204},
                {"MAT_SXP_SPEC_DATA", Chunk3DS.MAT_SXP_SPEC_DATA, 0xA325},
                {"MAT_SPECMASK", Chunk3DS.MAT_SPECMASK, 0xA348},
                {"MAT_SXP_SPECMASK_DATA", Chunk3DS.MAT_SXP_SPECMASK_DATA, 0xA332},
                {"MAT_SHINMAP", Chunk3DS.MAT_SHINMAP, 0xA33C},
                {"MAT_SXP_SHIN_DATA", Chunk3DS.MAT_SXP_SHIN_DATA, 0xA326},
                {"MAT_SHINMASK", Chunk3DS.MAT_SHINMASK, 0xA346},
                {"MAT_SXP_SHINMASK_DATA", Chunk3DS.MAT_SXP_SHINMASK_DATA, 0xA334},
                {"MAT_SELFIMAP", Chunk3DS.MAT_SELFIMAP, 0xA33D},
                {"MAT_SXP_SELFI_DATA", Chunk3DS.MAT_SXP_SELFI_DATA, 0xA328},
                {"MAT_SELFIMASK", Chunk3DS.MAT_SELFIMASK, 0xA34A},
                {"MAT_SXP_SELFIMASK_DATA", Chunk3DS.MAT_SXP_SELFIMASK_DATA, 0xA336},
                {"MAT_REFLMAP", Chunk3DS.MAT_REFLMAP, 0xA220},
                {"MAT_REFLMASK", Chunk3DS.MAT_REFLMASK, 0xA34C},
                {"MAT_SXP_REFLMASK_DATA", Chunk3DS.MAT_SXP_REFLMASK_DATA, 0xA338},
                {"MAT_ACUBIC", Chunk3DS.MAT_ACUBIC, 0xA310},
                {"MAT_MAPNAME", Chunk3DS.MAT_MAPNAME, 0xA300},
                {"MAT_MAP_TILING", Chunk3DS.MAT_MAP_TILING, 0xA351},
                {"MAT_MAP_TEXBLUR", Chunk3DS.MAT_MAP_TEXBLUR, 0xA353},
                {"MAT_MAP_USCALE", Chunk3DS.MAT_MAP_USCALE, 0xA354},
                {"MAT_MAP_VSCALE", Chunk3DS.MAT_MAP_VSCALE, 0xA356},
                {"MAT_MAP_UOFFSET", Chunk3DS.MAT_MAP_UOFFSET, 0xA358},
                {"MAT_MAP_VOFFSET", Chunk3DS.MAT_MAP_VOFFSET, 0xA35A},
                {"MAT_MAP_ANG", Chunk3DS.MAT_MAP_ANG, 0xA35C},
                {"MAT_MAP_COL1", Chunk3DS.MAT_MAP_COL1, 0xA360},
                {"MAT_MAP_COL2", Chunk3DS.MAT_MAP_COL2, 0xA362},
                {"MAT_MAP_RCOL", Chunk3DS.MAT_MAP_RCOL, 0xA364},
                {"MAT_MAP_GCOL", Chunk3DS.MAT_MAP_GCOL, 0xA366},
                {"MAT_MAP_BCOL", Chunk3DS.MAT_MAP_BCOL, 0xA368},
                {"NAMED_OBJECT", Chunk3DS.NAMED_OBJECT, 0x4000},
                {"N_DIRECT_LIGHT", Chunk3DS.N_DIRECT_LIGHT, 0x4600},
                {"DL_OFF", Chunk3DS.DL_OFF, 0x4620},
                {"DL_OUTER_RANGE", Chunk3DS.DL_OUTER_RANGE, 0x465A},
                {"DL_INNER_RANGE", Chunk3DS.DL_INNER_RANGE, 0x4659},
                {"DL_MULTIPLIER", Chunk3DS.DL_MULTIPLIER, 0x465B},
                {"DL_EXCLUDE", Chunk3DS.DL_EXCLUDE, 0x4654},
                {"DL_ATTENUATE", Chunk3DS.DL_ATTENUATE, 0x4625},
                {"DL_SPOTLIGHT", Chunk3DS.DL_SPOTLIGHT, 0x4610},
                {"DL_SPOT_ROLL", Chunk3DS.DL_SPOT_ROLL, 0x4656},
                {"DL_SHADOWED", Chunk3DS.DL_SHADOWED, 0x4630},
                {"DL_LOCAL_SHADOW2", Chunk3DS.DL_LOCAL_SHADOW2, 0x4641},
                {"DL_SEE_CONE", Chunk3DS.DL_SEE_CONE, 0x4650},
                {"DL_SPOT_RECTANGULAR", Chunk3DS.DL_SPOT_RECTANGULAR, 0x4651},
                {"DL_SPOT_ASPECT", Chunk3DS.DL_SPOT_ASPECT, 0x4657},
                {"DL_SPOT_PROJECTOR", Chunk3DS.DL_SPOT_PROJECTOR, 0x4653},
                {"DL_SPOT_OVERSHOOT", Chunk3DS.DL_SPOT_OVERSHOOT, 0x4652},
                {"DL_RAY_BIAS", Chunk3DS.DL_RAY_BIAS, 0x4658},
                {"DL_RAYSHAD", Chunk3DS.DL_RAYSHAD, 0x4627},
                {"N_CAMERA", Chunk3DS.N_CAMERA, 0x4700},
                {"CAM_SEE_CONE", Chunk3DS.CAM_SEE_CONE, 0x4710},
                {"CAM_RANGES", Chunk3DS.CAM_RANGES, 0x4720},
                {"OBJ_HIDDEN", Chunk3DS.OBJ_HIDDEN, 0x4010},
                {"OBJ_VIS_LOFTER", Chunk3DS.OBJ_VIS_LOFTER, 0x4011},
                {"OBJ_DOESNT_CAST", Chunk3DS.OBJ_DOESNT_CAST, 0x4012},
                {"OBJ_DONT_RCVSHADOW", Chunk3DS.OBJ_DONT_RCVSHADOW, 0x4017},
                {"OBJ_MATTE", Chunk3DS.OBJ_MATTE, 0x4013},
                {"OBJ_FAST", Chunk3DS.OBJ_FAST, 0x4014},
                {"OBJ_PROCEDURAL", Chunk3DS.OBJ_PROCEDURAL, 0x4015},
                {"OBJ_FROZEN", Chunk3DS.OBJ_FROZEN, 0x4016},
                {"N_TRI_OBJECT", Chunk3DS.N_TRI_OBJECT, 0x4100},
                {"POINT_ARRAY", Chunk3DS.POINT_ARRAY, 0x4110},
                {"POINT_FLAG_ARRAY", Chunk3DS.POINT_FLAG_ARRAY, 0x4111},
                {"FACE_ARRAY", Chunk3DS.FACE_ARRAY, 0x4120},
                {"MSH_MAT_GROUP", Chunk3DS.MSH_MAT_GROUP, 0x4130},
                {"SMOOTH_GROUP", Chunk3DS.SMOOTH_GROUP, 0x4150},
                {"MSH_BOXMAP", Chunk3DS.MSH_BOXMAP, 0x4190},
                {"TEX_VERTS", Chunk3DS.TEX_VERTS, 0x4140},
                {"MESH_MATRIX", Chunk3DS.MESH_MATRIX, 0x4160},
                {"MESH_COLOR", Chunk3DS.MESH_COLOR, 0x4165},
                {"MESH_TEXTURE_INFO", Chunk3DS.MESH_TEXTURE_INFO, 0x4170},
                {"KFDATA", Chunk3DS.KFDATA, 0xB000},
                {"KFHDR", Chunk3DS.KFHDR, 0xB00A},
                {"KFSEG", Chunk3DS.KFSEG, 0xB008},
                {"KFCURTIME", Chunk3DS.KFCURTIME, 0xB009},
                {"AMBIENT_NODE_TAG", Chunk3DS.AMBIENT_NODE_TAG, 0xB001},
                {"OBJECT_NODE_TAG", Chunk3DS.OBJECT_NODE_TAG, 0xB002},
                {"CAMERA_NODE_TAG", Chunk3DS.CAMERA_NODE_TAG, 0xB003},
                {"TARGET_NODE_TAG", Chunk3DS.TARGET_NODE_TAG, 0xB004},
                {"LIGHT_NODE_TAG", Chunk3DS.LIGHT_NODE_TAG, 0xB005},
                {"L_TARGET_NODE_TAG", Chunk3DS.L_TARGET_NODE_TAG, 0xB006},
                {"SPOTLIGHT_NODE_TAG", Chunk3DS.SPOTLIGHT_NODE_TAG, 0xB007},
                {"NODE_ID", Chunk3DS.NODE_ID, 0xB030},
                {"NODE_HDR", Chunk3DS.NODE_HDR, 0xB010},
                {"PIVOT", Chunk3DS.PIVOT, 0xB013},
                {"INSTANCE_NAME", Chunk3DS.INSTANCE_NAME, 0xB011},
                {"MORPH_SMOOTH", Chunk3DS.MORPH_SMOOTH, 0xB015},
                {"BOUNDBOX", Chunk3DS.BOUNDBOX, 0xB014},
                {"POS_TRACK_TAG", Chunk3DS.POS_TRACK_TAG, 0xB020},
                {"COL_TRACK_TAG", Chunk3DS.COL_TRACK_TAG, 0xB025},
                {"ROT_TRACK_TAG", Chunk3DS.ROT_TRACK_TAG, 0xB021},
                {"SCL_TRACK_TAG", Chunk3DS.SCL_TRACK_TAG, 0xB022},
                {"MORPH_TRACK_TAG", Chunk3DS.MORPH_TRACK_TAG, 0xB026},
                {"FOV_TRACK_TAG", Chunk3DS.FOV_TRACK_TAG, 0xB023},
                {"ROLL_TRACK_TAG", Chunk3DS.ROLL_TRACK_TAG, 0xB024},
                {"HOT_TRACK_TAG", Chunk3DS.HOT_TRACK_TAG, 0xB027},
                {"FALL_TRACK_TAG", Chunk3DS.FALL_TRACK_TAG, 0xB028},
                {"HIDE_TRACK_TAG", Chunk3DS.HIDE_TRACK_TAG, 0xB029},
                {"POLY_2D", Chunk3DS.POLY_2D, 0x5000},
                {"SHAPE_OK", Chunk3DS.SHAPE_OK, 0x5010},
                {"SHAPE_NOT_OK", Chunk3DS.SHAPE_NOT_OK, 0x5011},
                {"SHAPE_HOOK", Chunk3DS.SHAPE_HOOK, 0x5020},
                {"PATH_3D", Chunk3DS.PATH_3D, 0x6000},
                {"PATH_MATRIX", Chunk3DS.PATH_MATRIX, 0x6005},
                {"SHAPE_2D", Chunk3DS.SHAPE_2D, 0x6010},
                {"M_SCALE", Chunk3DS.M_SCALE, 0x6020},
                {"M_TWIST", Chunk3DS.M_TWIST, 0x6030},
                {"M_TEETER", Chunk3DS.M_TEETER, 0x6040},
                {"M_FIT", Chunk3DS.M_FIT, 0x6050},
                {"M_BEVEL", Chunk3DS.M_BEVEL, 0x6060},
                {"XZ_CURVE", Chunk3DS.XZ_CURVE, 0x6070},
                {"YZ_CURVE", Chunk3DS.YZ_CURVE, 0x6080},
                {"INTERPCT", Chunk3DS.INTERPCT, 0x6090},
                {"DEFORM_LIMIT", Chunk3DS.DEFORM_LIMIT, 0x60A0},
                {"USE_CONTOUR", Chunk3DS.USE_CONTOUR, 0x6100},
                {"USE_TWEEN", Chunk3DS.USE_TWEEN, 0x6110},
                {"USE_SCALE", Chunk3DS.USE_SCALE, 0x6120},
                {"USE_TWIST", Chunk3DS.USE_TWIST, 0x6130},
                {"USE_TEETER", Chunk3DS.USE_TEETER, 0x6140},
                {"USE_FIT", Chunk3DS.USE_FIT, 0x6150},
                {"USE_BEVEL", Chunk3DS.USE_BEVEL, 0x6160},
                {"DEFAULT_VIEW", Chunk3DS.DEFAULT_VIEW, 0x3000},
                {"VIEW_TOP", Chunk3DS.VIEW_TOP, 0x3010},
                {"VIEW_BOTTOM", Chunk3DS.VIEW_BOTTOM, 0x3020},
                {"VIEW_LEFT", Chunk3DS.VIEW_LEFT, 0x3030},
                {"VIEW_RIGHT", Chunk3DS.VIEW_RIGHT, 0x3040},
                {"VIEW_FRONT", Chunk3DS.VIEW_FRONT, 0x3050},
                {"VIEW_BACK", Chunk3DS.VIEW_BACK, 0x3060},
                {"VIEW_USER", Chunk3DS.VIEW_USER, 0x3070},
                {"VIEW_CAMERA", Chunk3DS.VIEW_CAMERA, 0x3080},
                {"VIEW_WINDOW", Chunk3DS.VIEW_WINDOW, 0x3090},
                {"VIEWPORT_LAYOUT_OLD", Chunk3DS.VIEWPORT_LAYOUT_OLD, 0x7000},
                {"VIEWPORT_DATA_OLD", Chunk3DS.VIEWPORT_DATA_OLD, 0x7010},
                {"VIEWPORT_LAYOUT", Chunk3DS.VIEWPORT_LAYOUT, 0x7001},
                {"VIEWPORT_DATA", Chunk3DS.VIEWPORT_DATA, 0x7011},
                {"VIEWPORT_DATA_3", Chunk3DS.VIEWPORT_DATA_3, 0x7012},
                {"VIEWPORT_SIZE", Chunk3DS.VIEWPORT_SIZE, 0x7020},
                {"NETWORK_VIEW", Chunk3DS.NETWORK_VIEW, 0x7030}
        }).map(Arguments::of);
    }
}
