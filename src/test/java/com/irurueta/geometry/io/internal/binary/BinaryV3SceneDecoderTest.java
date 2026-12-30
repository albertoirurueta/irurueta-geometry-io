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
package com.irurueta.geometry.io.internal.binary;

import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneSamples;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link BinaryV3SceneDecoder}, through {@link BinaryV3Decoder#readScene()}.
 * <p>
 * Broken files are made by changing values of valid files written without CRC32. Positions are relative to the
 * section of the scene or of its animation.
 */
class BinaryV3SceneDecoderTest {

    /**
     * Type of a section that does not exist.
     */
    private static final int UNKNOWN_TYPE = 99;

    /**
     * Value that no code has.
     */
    private static final int WRONG_CODE = 100;

    /**
     * Vertical field of view of the camera of the small scenes.
     */
    private static final double FIELD_OF_VIEW = 1.0;

    /**
     * Near distance of the camera of the small scenes.
     */
    private static final double NEAR = 0.5;

    /**
     * Far distance of the camera of the small scenes.
     */
    private static final double FAR = 2.0;

    /**
     * Position of the number of control times in the section of an animation with one unnamed B&eacute;zier channel.
     */
    private static final int CONTROL_TIME_COUNT_POSITION = 48;

    /**
     * Value of each component of the translation operation of the small scenes.
     */
    private static final double TRANSLATION = 2.0;

    /**
     * Folder where generated files are stored.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that a scene is read back with the same structure and poses.
     *
     * @param bigEndian true to write the file in big-endian order.
     * @param crc       true to write CRC32 of the sections.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void readScene_whenFileHasScene_returnsEqualScene(final boolean bigEndian, final boolean crc) throws Exception {
        final var scene = SceneSamples.scene();
        final var content = write(scene, bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN, crc);

        final var actual = read(content);

        SceneSamples.assertSameScene(scene, actual);
        SceneSamples.assertSamePoses(scene, actual);
    }

    /**
     * Checks that the materials of the scene are the instances that chunks refer to.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readScene_whenChunksHaveMaterials_sharesTheInstances() throws Exception {
        final var scene = SceneSamples.scene();
        final var file = Files.write(tempDir.resolve("shared.bin"), write(scene, ByteOrder.LITTLE_ENDIAN, false))
                .toFile();

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = new BinaryV3Decoder(fileAccess, file.length(), progress -> { });
            decoder.readHeader();
            decoder.readMaterials();

            final var actual = decoder.readScene();

            assertSame(actual.getMaterials().getFirst(), decoder.readChunk(0).getMaterial());
        }
    }

    /**
     * Checks that a file without scene gives none.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readScene_whenFileHasNoScene_returnsNull() throws Exception {
        final var content = new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle())
                .build();

        assertNull(read(content));
    }

    /**
     * Checks that an empty scene is read back.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readScene_whenSceneIsEmpty_returnsEmptyScene() throws Exception {
        final var actual = read(write(new Scene.Builder().build(), ByteOrder.LITTLE_ENDIAN, true));

        assertNotNull(actual);
        assertEquals(0, actual.getNodeCount());
        assertEquals(0, actual.getAnimations().size());
    }

    /**
     * Checks that sections of unknown types are skipped.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readScene_whenSectionIsUnknown_skipsIt() throws Exception {
        final var scene = SceneSamples.scene();
        final var content = write(scene, ByteOrder.LITTLE_ENDIAN, false);
        little(content).putInt(entry(content, BinaryV3Format.SECTION_ANIMATION), UNKNOWN_TYPE);

        final var actual = read(content);

        assertEquals(scene.getAnimations().size() - 1, actual.getAnimations().size());
    }

    /**
     * Checks that a second scene is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readScene_whenSceneIsRepeated_throwsGeometryDataException() throws Exception {
        final var content = write(SceneSamples.scene(), ByteOrder.LITTLE_ENDIAN, false);
        little(content).putInt(entry(content, BinaryV3Format.SECTION_ANIMATION), BinaryV3Format.SECTION_SCENE);

        assertThrows(GeometryDataException.class, () -> read(content));
    }

    /**
     * Checks that animations without scene are rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readScene_whenThereAreAnimationsButNoScene_throwsGeometryDataException() throws Exception {
        final var content = write(SceneSamples.scene(), ByteOrder.LITTLE_ENDIAN, false);
        little(content).putInt(entry(content, BinaryV3Format.SECTION_SCENE), UNKNOWN_TYPE);

        assertThrows(GeometryDataException.class, () -> read(content));
    }

    /**
     * Checks that a wrong CRC32 of the section of the scene or of an animation is rejected.
     *
     * @param type type of the section that is corrupted.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"4", "5"})
    void readScene_whenCrcIsWrong_throwsGeometryDataException(final int type) throws Exception {
        final var content = write(SceneSamples.scene(), ByteOrder.LITTLE_ENDIAN, true);
        final var offset = offset(content, type);
        content[offset + Integer.BYTES]++;

        assertThrows(GeometryDataException.class, () -> read(content));
    }

    /**
     * Checks that a section that is shorter than its content is rejected.
     *
     * @param type type of the section that is truncated.
     * @param size size left to the section.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"4,0", "4,8", "4,24", "4,40", "4,200", "4,600", "5,0", "5,8", "5,16", "5,40", "5,64"})
    void readScene_whenSectionIsTruncated_throwsGeometryDataException(final int type, final long size)
            throws Exception {
        final var content = write(SceneSamples.scene(), ByteOrder.LITTLE_ENDIAN, false);
        little(content).putLong(entry(content, type) + BinaryV3Format.ENTRY_SIZE_OFFSET, size);

        assertThrows(GeometryDataException.class, () -> read(content));
    }

    /**
     * Checks that wrong values of the header, the camera and the node of a scene are rejected: header size, numbers
     * of materials, cameras, nodes and skins, type of camera, parent, camera and transform of the node, numbers of
     * operations and weights, and length of the name.
     *
     * @param position position of the value in the section.
     * @param value    wrong value.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"0,8", "0,100000", "4,1", "8,-1", "12,-1", "16,-1", "24,100", "72,5", "76,3", "80,100", "92,-1",
        "92,1000", "96,2147483647", "96,-2"})
    void readScene_whenValueOfSceneIsWrong_throwsGeometryDataException(final int position, final int value)
            throws Exception {
        final var builder = new Scene.Builder();
        builder.addCamera(SceneCamera.perspective(null, FIELD_OF_VIEW, NEAR, FAR));
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);

        assertWrong(builder.build(), BinaryV3Format.SECTION_SCENE, position, value);
    }

    /**
     * Checks that wrong values of a transform operation are rejected: the number of operations, the type of the
     * operation and its number of values.
     *
     * @param position position of the value in the section.
     * @param value    wrong value.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"40,-1", "56,100", "64,-1", "64,2"})
    void readScene_whenValueOfOperationIsWrong_throwsGeometryDataException(final int position, final int value)
            throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT,
                NodeTransform.ofOperations(List.of(
                        TransformOperation.translation(null, TRANSLATION, TRANSLATION, TRANSLATION))));

        assertWrong(builder.build(), BinaryV3Format.SECTION_SCENE, position, value);
    }

    /**
     * Checks that wrong values of a skin are rejected: the number of joints, the skeleton root and a joint.
     *
     * @param position position of the value in the section.
     * @param value    wrong value.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"136,-1", "136,1000000", "136,0", "140,7", "140,-2", "152,9", "152,-1"})
    void readScene_whenValueOfSkinIsWrong_throwsGeometryDataException(final int position, final int value)
            throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addSkin(new SceneSkin(null, new int[]{0}, null, SceneSkin.NO_SKELETON_ROOT));

        assertWrong(builder.build(), BinaryV3Format.SECTION_SCENE, position, value);
    }

    /**
     * Checks that wrong values of an animation are rejected: the sign of the duration, the number of channels, the
     * length of the name, and the property, target, operation, components, interpolation and numbers of keyframes and
     * values of a channel.
     *
     * @param position position of the value in the section.
     * @param value    wrong value.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"4,-1074790400", "8,-1", "8,2", "12,1000", "16,100", "16,16", "20,9", "24,0", "32,2", "36,100",
        "40,0", "40,-1", "40,1", "44,-1", "44,3"})
    void readScene_whenValueOfAnimationIsWrong_throwsGeometryDataException(final int position, final int value)
            throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addAnimation(new Animation(null, List.of(AnimationChannel.linear(
                AnimationTarget.of(AnimationChannel.Property.TRANSLATION, 0), new double[]{0.0, 1.0},
                new double[]{0.0, 0.0, 0.0, 1.0, 1.0, 1.0}))));

        assertWrong(builder.build(), BinaryV3Format.SECTION_ANIMATION, position, value);
    }

    /**
     * Checks that a wrong number of control times of a B&eacute;zier channel is rejected.
     *
     * @param value wrong value.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"-1", "0", "2"})
    void readScene_whenNumberOfControlTimesIsWrong_throwsGeometryDataException(final int value) throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addAnimation(new Animation(null, List.of(AnimationChannel.bezier(
                AnimationTarget.of(AnimationChannel.Property.TRANSLATION, 0), new double[]{0.0, 1.0},
                new double[]{0.0, 0.0, 0.0, 1.0, 1.0, 1.0}, new double[]{0.25}, new double[]{0.0, 0.0, 0.0},
                new double[]{0.75}, new double[]{1.0, 1.0, 1.0}))));

        assertWrong(builder.build(), BinaryV3Format.SECTION_ANIMATION, CONTROL_TIME_COUNT_POSITION, value);
    }

    /**
     * Writes a scene, changes a value of one of its sections and checks that the reading fails.
     *
     * @param scene    scene.
     * @param type     type of the section to change.
     * @param position position of the value in the section.
     * @param value    new value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the unchanged file cannot be written or read.
     */
    private void assertWrong(final Scene scene, final int type, final int position, final int value)
            throws IOException, GeometryDataException {
        final var content = write(scene, ByteOrder.LITTLE_ENDIAN, false);
        assertNotNull(read(content));
        little(content).putInt(offset(content, type) + position, value);

        assertThrows(GeometryDataException.class, () -> read(content));
    }

    /**
     * Writes a file with a scene and, if it is the sample scene, a chunk of it.
     *
     * @param scene scene.
     * @param order byte order.
     * @param crc   true to write CRC32.
     * @return content of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not valid.
     */
    private byte[] write(final Scene scene, final ByteOrder order, final boolean crc)
            throws IOException, GeometryDataException {
        final var file = tempDir.resolve("written.bin").toFile();
        try (final var writer = new BinaryV3Writer(file, order, crc)) {
            writer.setScene(scene, new SceneReferences(scene, null));
            if (!scene.getMaterials().isEmpty()) {
                writer.writeChunk(SceneSamples.rigidChunk(scene));
            }
            writer.finish();
        }
        return Files.readAllBytes(file.toPath());
    }

    /**
     * Reads the scene of a file.
     *
     * @param content content of the file.
     * @return the scene, or null.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is not valid.
     */
    private Scene read(final byte[] content) throws IOException, GeometryDataException {
        final var file = Files.write(tempDir.resolve("read.bin"), content).toFile();
        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = new BinaryV3Decoder(fileAccess, file.length(), progress -> { });
            decoder.readHeader();
            decoder.readMaterials();
            return decoder.readScene();
        }
    }

    /**
     * Gets a little-endian view of the content of a file.
     *
     * @param content content of the file.
     * @return view.
     */
    private static ByteBuffer little(final byte[] content) {
        return ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Gets the position of the first entry of the table of contents of a type, in a little-endian file.
     *
     * @param content content of the file.
     * @param type    type of the section.
     * @return position of the entry.
     */
    private static int entry(final byte[] content, final int type) {
        final var buffer = little(content);
        var position = (int) buffer.getLong(BinaryV3Format.HEADER_TOC_OFFSET_OFFSET);
        while (buffer.getInt(position) != type) {
            position += BinaryV3Format.ENTRY_SIZE;
        }
        return position;
    }

    /**
     * Gets the position of the first section of a type, in a little-endian file.
     *
     * @param content content of the file.
     * @param type    type of the section.
     * @return position of the section.
     */
    private static int offset(final byte[] content, final int type) {
        return (int) little(content).getLong(entry(content, type) + BinaryV3Format.ENTRY_OFFSET_OFFSET);
    }
}
