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
 * Unit tests for {@link ThreeDSChunk}.
 */
class ThreeDSChunkTest {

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
        final var chunk = new ThreeDSChunk();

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
        final var chunk = new ThreeDSChunk();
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
        final var chunk = new ThreeDSChunk();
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
        final var chunk = new ThreeDSChunk();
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
        final var chunk = new ThreeDSChunk();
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
            final var chunk = ThreeDSChunk.load(reader);

            assertEquals(ThreeDSChunk.M3DMAGIC, chunk.getChunkId());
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
                {"NULL_CHUNK", ThreeDSChunk.NULL_CHUNK, 0x0000},
                {"M3DMAGIC", ThreeDSChunk.M3DMAGIC, 0x4D4D},
                {"SMAGIC", ThreeDSChunk.SMAGIC, 0x2D2D},
                {"LMAGIC", ThreeDSChunk.LMAGIC, 0x2D3D},
                {"MLIBMAGIC", ThreeDSChunk.MLIBMAGIC, 0x3DAA},
                {"MATMAGIC", ThreeDSChunk.MATMAGIC, 0x3DFF},
                {"CMAGIC", ThreeDSChunk.CMAGIC, 0xC23D},
                {"M3D_VERSION", ThreeDSChunk.M3D_VERSION, 0x0002},
                {"M3D_KFVERSION", ThreeDSChunk.M3D_KFVERSION, 0x0005},
                {"COLOR_F", ThreeDSChunk.COLOR_F, 0x0010},
                {"COLOR_24", ThreeDSChunk.COLOR_24, 0x0011},
                {"LIN_COLOR_24", ThreeDSChunk.LIN_COLOR_24, 0x0012},
                {"LIN_COLOR_F", ThreeDSChunk.LIN_COLOR_F, 0x0013},
                {"INT_PERCENTAGE", ThreeDSChunk.INT_PERCENTAGE, 0x0030},
                {"FLOAT_PERCENTAGE", ThreeDSChunk.FLOAT_PERCENTAGE, 0x0031},
                {"MDATA", ThreeDSChunk.MDATA, 0x3D3D},
                {"MESH_VERSION", ThreeDSChunk.MESH_VERSION, 0x3D3E},
                {"MASTER_SCALE", ThreeDSChunk.MASTER_SCALE, 0x0100},
                {"LO_SHADOW_BIAS", ThreeDSChunk.LO_SHADOW_BIAS, 0x1400},
                {"HI_SHADOW_BIAS", ThreeDSChunk.HI_SHADOW_BIAS, 0x1410},
                {"SHADOW_MAP_SIZE", ThreeDSChunk.SHADOW_MAP_SIZE, 0x1420},
                {"SHADOW_SAMPLES", ThreeDSChunk.SHADOW_SAMPLES, 0x1430},
                {"SHADOW_RANGE", ThreeDSChunk.SHADOW_RANGE, 0x1440},
                {"SHADOW_FILTER", ThreeDSChunk.SHADOW_FILTER, 0x1450},
                {"RAY_BIAS", ThreeDSChunk.RAY_BIAS, 0x1460},
                {"O_CONSTS", ThreeDSChunk.O_CONSTS, 0x1500},
                {"AMBIENT_LIGHT", ThreeDSChunk.AMBIENT_LIGHT, 0x2100},
                {"BIT_MAP", ThreeDSChunk.BIT_MAP, 0x1100},
                {"SOLID_BGND", ThreeDSChunk.SOLID_BGND, 0x1200},
                {"V_GRADIENT", ThreeDSChunk.V_GRADIENT, 0x1300},
                {"USE_BIT_MAP", ThreeDSChunk.USE_BIT_MAP, 0x1101},
                {"USE_SOLID_BGND", ThreeDSChunk.USE_SOLID_BGND, 0x1201},
                {"USE_V_GRADIENT", ThreeDSChunk.USE_V_GRADIENT, 0x1301},
                {"FOG", ThreeDSChunk.FOG, 0x2200},
                {"FOG_BGND", ThreeDSChunk.FOG_BGND, 0x2210},
                {"LAYER_FOG", ThreeDSChunk.LAYER_FOG, 0x2302},
                {"DISTANCE_CUE", ThreeDSChunk.DISTANCE_CUE, 0x2300},
                {"DCUE_BGND", ThreeDSChunk.DCUE_BGND, 0x2310},
                {"USE_FOG", ThreeDSChunk.USE_FOG, 0x2201},
                {"USE_LAYER_FOG", ThreeDSChunk.USE_LAYER_FOG, 0x2303},
                {"USE_DISTANCE_CUE", ThreeDSChunk.USE_DISTANCE_CUE, 0x2301},
                {"MAT_ENTRY", ThreeDSChunk.MAT_ENTRY, 0xAFFF},
                {"MAT_NAME", ThreeDSChunk.MAT_NAME, 0xA000},
                {"MAT_AMBIENT", ThreeDSChunk.MAT_AMBIENT, 0xA010},
                {"MAT_DIFFUSE", ThreeDSChunk.MAT_DIFFUSE, 0xA020},
                {"MAT_SPECULAR", ThreeDSChunk.MAT_SPECULAR, 0xA030},
                {"MAT_SHININESS", ThreeDSChunk.MAT_SHININESS, 0xA040},
                {"MAT_SHIN2PCT", ThreeDSChunk.MAT_SHIN2PCT, 0xA041},
                {"MAT_TRANSPARENCY", ThreeDSChunk.MAT_TRANSPARENCY, 0xA050},
                {"MAT_XPFALL", ThreeDSChunk.MAT_XPFALL, 0xA052},
                {"MAT_USE_XPFALL", ThreeDSChunk.MAT_USE_XPFALL, 0xA240},
                {"MAT_REFBLUR", ThreeDSChunk.MAT_REFBLUR, 0xA053},
                {"MAT_SHADING", ThreeDSChunk.MAT_SHADING, 0xA100},
                {"MAT_USE_REFBLUR", ThreeDSChunk.MAT_USE_REFBLUR, 0xA250},
                {"MAT_SELF_ILLUM", ThreeDSChunk.MAT_SELF_ILLUM, 0xA080},
                {"MAT_TWO_SIDE", ThreeDSChunk.MAT_TWO_SIDE, 0xA081},
                {"MAT_DECAL", ThreeDSChunk.MAT_DECAL, 0xA082},
                {"MAT_ADDITIVE", ThreeDSChunk.MAT_ADDITIVE, 0xA083},
                {"MAT_SELF_ILPCT", ThreeDSChunk.MAT_SELF_ILPCT, 0xA084},
                {"MAT_WIRE", ThreeDSChunk.MAT_WIRE, 0xA085},
                {"MAT_FACEMAP", ThreeDSChunk.MAT_FACEMAP, 0xA088},
                {"MAT_PHONGSOFT", ThreeDSChunk.MAT_PHONGSOFT, 0xA08C},
                {"MAT_WIREABS", ThreeDSChunk.MAT_WIREABS, 0xA08E},
                {"MAT_WIRE_SIZE", ThreeDSChunk.MAT_WIRE_SIZE, 0xA087},
                {"MAT_TEXMAP", ThreeDSChunk.MAT_TEXMAP, 0xA200},
                {"MAT_SXP_TEXT_DATA", ThreeDSChunk.MAT_SXP_TEXT_DATA, 0xA320},
                {"MAT_TEXMASK", ThreeDSChunk.MAT_TEXMASK, 0xA33E},
                {"MAT_SXP_TEXTMASK_DATA", ThreeDSChunk.MAT_SXP_TEXTMASK_DATA, 0xA32A},
                {"MAT_TEX2MAP", ThreeDSChunk.MAT_TEX2MAP, 0xA33A},
                {"MAT_SXP_TEXT2_DATA", ThreeDSChunk.MAT_SXP_TEXT2_DATA, 0xA321},
                {"MAT_TEX2MASK", ThreeDSChunk.MAT_TEX2MASK, 0xA340},
                {"MAT_SXP_TEXT2MASK_DATA", ThreeDSChunk.MAT_SXP_TEXT2MASK_DATA, 0xA32C},
                {"MAT_OPACMAP", ThreeDSChunk.MAT_OPACMAP, 0xA210},
                {"MAT_SXP_OPAC_DATA", ThreeDSChunk.MAT_SXP_OPAC_DATA, 0xA322},
                {"MAT_OPACMASK", ThreeDSChunk.MAT_OPACMASK, 0xA342},
                {"MAT_SXP_OPACMASK_DATA", ThreeDSChunk.MAT_SXP_OPACMASK_DATA, 0xA32E},
                {"MAT_BUMPMAP", ThreeDSChunk.MAT_BUMPMAP, 0xA230},
                {"MAT_SXP_BUMP_DATA", ThreeDSChunk.MAT_SXP_BUMP_DATA, 0xA324},
                {"MAT_BUMPMASK", ThreeDSChunk.MAT_BUMPMASK, 0xA344},
                {"MAT_SXP_BUMPMASK_DATA", ThreeDSChunk.MAT_SXP_BUMPMASK_DATA, 0xA330},
                {"MAT_SPECMAP", ThreeDSChunk.MAT_SPECMAP, 0xA204},
                {"MAT_SXP_SPEC_DATA", ThreeDSChunk.MAT_SXP_SPEC_DATA, 0xA325},
                {"MAT_SPECMASK", ThreeDSChunk.MAT_SPECMASK, 0xA348},
                {"MAT_SXP_SPECMASK_DATA", ThreeDSChunk.MAT_SXP_SPECMASK_DATA, 0xA332},
                {"MAT_SHINMAP", ThreeDSChunk.MAT_SHINMAP, 0xA33C},
                {"MAT_SXP_SHIN_DATA", ThreeDSChunk.MAT_SXP_SHIN_DATA, 0xA326},
                {"MAT_SHINMASK", ThreeDSChunk.MAT_SHINMASK, 0xA346},
                {"MAT_SXP_SHINMASK_DATA", ThreeDSChunk.MAT_SXP_SHINMASK_DATA, 0xA334},
                {"MAT_SELFIMAP", ThreeDSChunk.MAT_SELFIMAP, 0xA33D},
                {"MAT_SXP_SELFI_DATA", ThreeDSChunk.MAT_SXP_SELFI_DATA, 0xA328},
                {"MAT_SELFIMASK", ThreeDSChunk.MAT_SELFIMASK, 0xA34A},
                {"MAT_SXP_SELFIMASK_DATA", ThreeDSChunk.MAT_SXP_SELFIMASK_DATA, 0xA336},
                {"MAT_REFLMAP", ThreeDSChunk.MAT_REFLMAP, 0xA220},
                {"MAT_REFLMASK", ThreeDSChunk.MAT_REFLMASK, 0xA34C},
                {"MAT_SXP_REFLMASK_DATA", ThreeDSChunk.MAT_SXP_REFLMASK_DATA, 0xA338},
                {"MAT_ACUBIC", ThreeDSChunk.MAT_ACUBIC, 0xA310},
                {"MAT_MAPNAME", ThreeDSChunk.MAT_MAPNAME, 0xA300},
                {"MAT_MAP_TILING", ThreeDSChunk.MAT_MAP_TILING, 0xA351},
                {"MAT_MAP_TEXBLUR", ThreeDSChunk.MAT_MAP_TEXBLUR, 0xA353},
                {"MAT_MAP_USCALE", ThreeDSChunk.MAT_MAP_USCALE, 0xA354},
                {"MAT_MAP_VSCALE", ThreeDSChunk.MAT_MAP_VSCALE, 0xA356},
                {"MAT_MAP_UOFFSET", ThreeDSChunk.MAT_MAP_UOFFSET, 0xA358},
                {"MAT_MAP_VOFFSET", ThreeDSChunk.MAT_MAP_VOFFSET, 0xA35A},
                {"MAT_MAP_ANG", ThreeDSChunk.MAT_MAP_ANG, 0xA35C},
                {"MAT_MAP_COL1", ThreeDSChunk.MAT_MAP_COL1, 0xA360},
                {"MAT_MAP_COL2", ThreeDSChunk.MAT_MAP_COL2, 0xA362},
                {"MAT_MAP_RCOL", ThreeDSChunk.MAT_MAP_RCOL, 0xA364},
                {"MAT_MAP_GCOL", ThreeDSChunk.MAT_MAP_GCOL, 0xA366},
                {"MAT_MAP_BCOL", ThreeDSChunk.MAT_MAP_BCOL, 0xA368},
                {"NAMED_OBJECT", ThreeDSChunk.NAMED_OBJECT, 0x4000},
                {"N_DIRECT_LIGHT", ThreeDSChunk.N_DIRECT_LIGHT, 0x4600},
                {"DL_OFF", ThreeDSChunk.DL_OFF, 0x4620},
                {"DL_OUTER_RANGE", ThreeDSChunk.DL_OUTER_RANGE, 0x465A},
                {"DL_INNER_RANGE", ThreeDSChunk.DL_INNER_RANGE, 0x4659},
                {"DL_MULTIPLIER", ThreeDSChunk.DL_MULTIPLIER, 0x465B},
                {"DL_EXCLUDE", ThreeDSChunk.DL_EXCLUDE, 0x4654},
                {"DL_ATTENUATE", ThreeDSChunk.DL_ATTENUATE, 0x4625},
                {"DL_SPOTLIGHT", ThreeDSChunk.DL_SPOTLIGHT, 0x4610},
                {"DL_SPOT_ROLL", ThreeDSChunk.DL_SPOT_ROLL, 0x4656},
                {"DL_SHADOWED", ThreeDSChunk.DL_SHADOWED, 0x4630},
                {"DL_LOCAL_SHADOW2", ThreeDSChunk.DL_LOCAL_SHADOW2, 0x4641},
                {"DL_SEE_CONE", ThreeDSChunk.DL_SEE_CONE, 0x4650},
                {"DL_SPOT_RECTANGULAR", ThreeDSChunk.DL_SPOT_RECTANGULAR, 0x4651},
                {"DL_SPOT_ASPECT", ThreeDSChunk.DL_SPOT_ASPECT, 0x4657},
                {"DL_SPOT_PROJECTOR", ThreeDSChunk.DL_SPOT_PROJECTOR, 0x4653},
                {"DL_SPOT_OVERSHOOT", ThreeDSChunk.DL_SPOT_OVERSHOOT, 0x4652},
                {"DL_RAY_BIAS", ThreeDSChunk.DL_RAY_BIAS, 0x4658},
                {"DL_RAYSHAD", ThreeDSChunk.DL_RAYSHAD, 0x4627},
                {"N_CAMERA", ThreeDSChunk.N_CAMERA, 0x4700},
                {"CAM_SEE_CONE", ThreeDSChunk.CAM_SEE_CONE, 0x4710},
                {"CAM_RANGES", ThreeDSChunk.CAM_RANGES, 0x4720},
                {"OBJ_HIDDEN", ThreeDSChunk.OBJ_HIDDEN, 0x4010},
                {"OBJ_VIS_LOFTER", ThreeDSChunk.OBJ_VIS_LOFTER, 0x4011},
                {"OBJ_DOESNT_CAST", ThreeDSChunk.OBJ_DOESNT_CAST, 0x4012},
                {"OBJ_DONT_RCVSHADOW", ThreeDSChunk.OBJ_DONT_RCVSHADOW, 0x4017},
                {"OBJ_MATTE", ThreeDSChunk.OBJ_MATTE, 0x4013},
                {"OBJ_FAST", ThreeDSChunk.OBJ_FAST, 0x4014},
                {"OBJ_PROCEDURAL", ThreeDSChunk.OBJ_PROCEDURAL, 0x4015},
                {"OBJ_FROZEN", ThreeDSChunk.OBJ_FROZEN, 0x4016},
                {"N_TRI_OBJECT", ThreeDSChunk.N_TRI_OBJECT, 0x4100},
                {"POINT_ARRAY", ThreeDSChunk.POINT_ARRAY, 0x4110},
                {"POINT_FLAG_ARRAY", ThreeDSChunk.POINT_FLAG_ARRAY, 0x4111},
                {"FACE_ARRAY", ThreeDSChunk.FACE_ARRAY, 0x4120},
                {"MSH_MAT_GROUP", ThreeDSChunk.MSH_MAT_GROUP, 0x4130},
                {"SMOOTH_GROUP", ThreeDSChunk.SMOOTH_GROUP, 0x4150},
                {"MSH_BOXMAP", ThreeDSChunk.MSH_BOXMAP, 0x4190},
                {"TEX_VERTS", ThreeDSChunk.TEX_VERTS, 0x4140},
                {"MESH_MATRIX", ThreeDSChunk.MESH_MATRIX, 0x4160},
                {"MESH_COLOR", ThreeDSChunk.MESH_COLOR, 0x4165},
                {"MESH_TEXTURE_INFO", ThreeDSChunk.MESH_TEXTURE_INFO, 0x4170},
                {"KFDATA", ThreeDSChunk.KFDATA, 0xB000},
                {"KFHDR", ThreeDSChunk.KFHDR, 0xB00A},
                {"KFSEG", ThreeDSChunk.KFSEG, 0xB008},
                {"KFCURTIME", ThreeDSChunk.KFCURTIME, 0xB009},
                {"AMBIENT_NODE_TAG", ThreeDSChunk.AMBIENT_NODE_TAG, 0xB001},
                {"OBJECT_NODE_TAG", ThreeDSChunk.OBJECT_NODE_TAG, 0xB002},
                {"CAMERA_NODE_TAG", ThreeDSChunk.CAMERA_NODE_TAG, 0xB003},
                {"TARGET_NODE_TAG", ThreeDSChunk.TARGET_NODE_TAG, 0xB004},
                {"LIGHT_NODE_TAG", ThreeDSChunk.LIGHT_NODE_TAG, 0xB005},
                {"L_TARGET_NODE_TAG", ThreeDSChunk.L_TARGET_NODE_TAG, 0xB006},
                {"SPOTLIGHT_NODE_TAG", ThreeDSChunk.SPOTLIGHT_NODE_TAG, 0xB007},
                {"NODE_ID", ThreeDSChunk.NODE_ID, 0xB030},
                {"NODE_HDR", ThreeDSChunk.NODE_HDR, 0xB010},
                {"PIVOT", ThreeDSChunk.PIVOT, 0xB013},
                {"INSTANCE_NAME", ThreeDSChunk.INSTANCE_NAME, 0xB011},
                {"MORPH_SMOOTH", ThreeDSChunk.MORPH_SMOOTH, 0xB015},
                {"BOUNDBOX", ThreeDSChunk.BOUNDBOX, 0xB014},
                {"POS_TRACK_TAG", ThreeDSChunk.POS_TRACK_TAG, 0xB020},
                {"COL_TRACK_TAG", ThreeDSChunk.COL_TRACK_TAG, 0xB025},
                {"ROT_TRACK_TAG", ThreeDSChunk.ROT_TRACK_TAG, 0xB021},
                {"SCL_TRACK_TAG", ThreeDSChunk.SCL_TRACK_TAG, 0xB022},
                {"MORPH_TRACK_TAG", ThreeDSChunk.MORPH_TRACK_TAG, 0xB026},
                {"FOV_TRACK_TAG", ThreeDSChunk.FOV_TRACK_TAG, 0xB023},
                {"ROLL_TRACK_TAG", ThreeDSChunk.ROLL_TRACK_TAG, 0xB024},
                {"HOT_TRACK_TAG", ThreeDSChunk.HOT_TRACK_TAG, 0xB027},
                {"FALL_TRACK_TAG", ThreeDSChunk.FALL_TRACK_TAG, 0xB028},
                {"HIDE_TRACK_TAG", ThreeDSChunk.HIDE_TRACK_TAG, 0xB029},
                {"POLY_2D", ThreeDSChunk.POLY_2D, 0x5000},
                {"SHAPE_OK", ThreeDSChunk.SHAPE_OK, 0x5010},
                {"SHAPE_NOT_OK", ThreeDSChunk.SHAPE_NOT_OK, 0x5011},
                {"SHAPE_HOOK", ThreeDSChunk.SHAPE_HOOK, 0x5020},
                {"PATH_3D", ThreeDSChunk.PATH_3D, 0x6000},
                {"PATH_MATRIX", ThreeDSChunk.PATH_MATRIX, 0x6005},
                {"SHAPE_2D", ThreeDSChunk.SHAPE_2D, 0x6010},
                {"M_SCALE", ThreeDSChunk.M_SCALE, 0x6020},
                {"M_TWIST", ThreeDSChunk.M_TWIST, 0x6030},
                {"M_TEETER", ThreeDSChunk.M_TEETER, 0x6040},
                {"M_FIT", ThreeDSChunk.M_FIT, 0x6050},
                {"M_BEVEL", ThreeDSChunk.M_BEVEL, 0x6060},
                {"XZ_CURVE", ThreeDSChunk.XZ_CURVE, 0x6070},
                {"YZ_CURVE", ThreeDSChunk.YZ_CURVE, 0x6080},
                {"INTERPCT", ThreeDSChunk.INTERPCT, 0x6090},
                {"DEFORM_LIMIT", ThreeDSChunk.DEFORM_LIMIT, 0x60A0},
                {"USE_CONTOUR", ThreeDSChunk.USE_CONTOUR, 0x6100},
                {"USE_TWEEN", ThreeDSChunk.USE_TWEEN, 0x6110},
                {"USE_SCALE", ThreeDSChunk.USE_SCALE, 0x6120},
                {"USE_TWIST", ThreeDSChunk.USE_TWIST, 0x6130},
                {"USE_TEETER", ThreeDSChunk.USE_TEETER, 0x6140},
                {"USE_FIT", ThreeDSChunk.USE_FIT, 0x6150},
                {"USE_BEVEL", ThreeDSChunk.USE_BEVEL, 0x6160},
                {"DEFAULT_VIEW", ThreeDSChunk.DEFAULT_VIEW, 0x3000},
                {"VIEW_TOP", ThreeDSChunk.VIEW_TOP, 0x3010},
                {"VIEW_BOTTOM", ThreeDSChunk.VIEW_BOTTOM, 0x3020},
                {"VIEW_LEFT", ThreeDSChunk.VIEW_LEFT, 0x3030},
                {"VIEW_RIGHT", ThreeDSChunk.VIEW_RIGHT, 0x3040},
                {"VIEW_FRONT", ThreeDSChunk.VIEW_FRONT, 0x3050},
                {"VIEW_BACK", ThreeDSChunk.VIEW_BACK, 0x3060},
                {"VIEW_USER", ThreeDSChunk.VIEW_USER, 0x3070},
                {"VIEW_CAMERA", ThreeDSChunk.VIEW_CAMERA, 0x3080},
                {"VIEW_WINDOW", ThreeDSChunk.VIEW_WINDOW, 0x3090},
                {"VIEWPORT_LAYOUT_OLD", ThreeDSChunk.VIEWPORT_LAYOUT_OLD, 0x7000},
                {"VIEWPORT_DATA_OLD", ThreeDSChunk.VIEWPORT_DATA_OLD, 0x7010},
                {"VIEWPORT_LAYOUT", ThreeDSChunk.VIEWPORT_LAYOUT, 0x7001},
                {"VIEWPORT_DATA", ThreeDSChunk.VIEWPORT_DATA, 0x7011},
                {"VIEWPORT_DATA_3", ThreeDSChunk.VIEWPORT_DATA_3, 0x7012},
                {"VIEWPORT_SIZE", ThreeDSChunk.VIEWPORT_SIZE, 0x7020},
                {"NETWORK_VIEW", ThreeDSChunk.NETWORK_VIEW, 0x7030}
        }).map(Arguments::of);
    }
}
