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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link SfMReader}.
 */
class SfMReaderTest {

    /**
     * Identifier of the first camera.
     */
    private static final long FIRST_ID = 3L;

    /**
     * Identifier of the second camera.
     */
    private static final long SECOND_ID = 7L;

    /**
     * Identifier that no camera has.
     */
    private static final long UNKNOWN_ID = 99L;

    /**
     * Name of the camera model.
     */
    private static final String MODEL = "PINHOLE";

    /**
     * Checks the attribute names.
     */
    @Test
    void constants_whenRead_haveExpectedNames() {
        assertEquals("error", SfMReader.ERROR_ATTRIBUTE);
        assertEquals("track_length", SfMReader.TRACK_LENGTH_ATTRIBUTE);
    }

    /**
     * Checks the constructor with a file.
     *
     * @param dir temporary directory.
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenFileAndListener_hasFile(@TempDir final Path dir) throws Exception {
        final var file = Files.createFile(dir.resolve("model.bin")).toFile();
        final var listener = mock(GeometryReaderListener.class);

        final var withFile = mock(SfMReader.class, withSettings().useConstructor(file)
                .defaultAnswer(CALLS_REAL_METHODS));
        final var withBoth = mock(SfMReader.class, withSettings().useConstructor(file, listener)
                .defaultAnswer(CALLS_REAL_METHODS));
        final var withListener = mock(SfMReader.class, withSettings().useConstructor(listener)
                .defaultAnswer(CALLS_REAL_METHODS));

        assertTrue(withFile.hasFile());
        assertTrue(withBoth.hasFile());
        assertSame(listener, withBoth.getListener());
        assertFalse(withListener.hasFile());
        assertSame(listener, withListener.getListener());
    }

    /**
     * Checks that cameras are read once and cached.
     *
     * @throws Exception never happens.
     */
    @Test
    void getCameras_whenCalledTwice_readsOnceAndIsUnmodifiable() throws Exception {
        final var reader = createReader();

        final var first = reader.getCameras();
        final var second = reader.getCameras();

        assertSame(first, second);
        assertEquals(2, first.size());
        assertFalse(reader.isLocked());
        verify(reader, times(1)).readCameras();
        assertThrows(UnsupportedOperationException.class, () -> first.add(camera(UNKNOWN_ID)));
    }

    /**
     * Checks that a new file discards the cached cameras.
     *
     * @param dir temporary directory.
     * @throws Exception never happens.
     */
    @Test
    void setFile_whenCamerasCached_readsAgain(@TempDir final Path dir) throws Exception {
        final var reader = createReader();
        reader.getCameras();

        reader.setFile(Files.createFile(dir.resolve("other.bin")).toFile());
        reader.getCameras();

        verify(reader, times(2)).readCameras();
    }

    /**
     * Checks that a failure while reading cameras unlocks the loader.
     *
     * @throws Exception never happens.
     */
    @Test
    void getCameras_whenReadFails_unlocksAndThrows() throws Exception {
        final var reader = createReader();
        doThrow(new GeometryDataException("bad")).when(reader).readCameras();

        assertThrows(GeometryDataException.class, reader::getCameras);

        assertFalse(reader.isLocked());
    }

    /**
     * Checks lookup of cameras by identifier.
     *
     * @throws Exception never happens.
     */
    @Test
    void getCamera_whenKnownAndUnknownId_returnsCameraOrNull() throws Exception {
        final var reader = createReader();

        final var camera = reader.getCamera(SECOND_ID);

        assertNotNull(camera);
        assertEquals(SECOND_ID, camera.getId());
        assertNull(reader.getCamera(UNKNOWN_ID));
    }

    /**
     * Checks that a loader without file is not ready.
     *
     * @throws Exception never happens.
     */
    @Test
    void methods_whenNotReady_throwNotReadyException() throws Exception {
        final var reader = createReader();
        doReturn(false).when(reader).isReady();

        assertThrows(NotReadyException.class, reader::getCameras);
        assertThrows(NotReadyException.class, reader::images);
        assertThrows(NotReadyException.class, reader::tracks);
        assertFalse(reader.isLocked());
    }

    /**
     * Checks that the loader is locked while the images iterator is open and released by closing it.
     *
     * @throws Exception never happens.
     */
    @Test
    void images_whenOpen_locksUntilClosed() throws Exception {
        final var reader = createReader();
        final var inner = mock(SfMImageIterator.class);
        final var image = mock(SfMImage.class);
        doReturn(inner).when(reader).openImages();
        when(inner.hasNext()).thenReturn(true);
        when(inner.next()).thenReturn(image);

        final var iterator = reader.images();

        assertTrue(reader.isLocked());
        assertTrue(iterator.hasNext());
        assertSame(image, iterator.next());
        assertThrows(LockedException.class, reader::images);
        assertThrows(LockedException.class, reader::tracks);
        assertThrows(LockedException.class, () -> reader.setFile(null));
        iterator.close();
        assertFalse(reader.isLocked());
        verify(inner).close();
    }

    /**
     * Checks that the loader is locked while the tracks iterator is open and released by closing it.
     *
     * @throws Exception never happens.
     */
    @Test
    void tracks_whenOpen_locksUntilClosed() throws Exception {
        final var reader = createReader();
        final var inner = mock(SfMTrackIterator.class);
        final var track = mock(SfMTrack.class);
        doReturn(inner).when(reader).openTracks();
        when(inner.hasNext()).thenReturn(true);
        when(inner.next()).thenReturn(track);

        final var iterator = reader.tracks();

        assertTrue(reader.isLocked());
        assertTrue(iterator.hasNext());
        assertSame(track, iterator.next());
        assertThrows(LockedException.class, reader::images);
        iterator.close();
        assertFalse(reader.isLocked());
        verify(inner).close();
    }

    /**
     * Checks that the loader is unlocked even if closing the wrapped iterator fails.
     *
     * @throws Exception never happens.
     */
    @Test
    void close_whenWrappedCloseFails_stillUnlocks() throws Exception {
        final var reader = createReader();
        final var inner = mock(SfMImageIterator.class);
        doReturn(inner).when(reader).openImages();
        doThrow(new IOException()).when(inner).close();
        final var iterator = reader.images();

        assertThrows(IOException.class, iterator::close);

        assertFalse(reader.isLocked());
    }

    /**
     * Checks that a failure while opening iterators unlocks the loader.
     *
     * @throws Exception never happens.
     */
    @Test
    void images_whenOpenFails_unlocksAndThrows() throws Exception {
        final var reader = createReader();
        doThrow(new GeometryDataException("bad")).when(reader).openImages();
        doThrow(new IOException()).when(reader).openTracks();

        assertThrows(GeometryDataException.class, reader::images);
        assertFalse(reader.isLocked());
        assertThrows(IOException.class, reader::tracks);
        assertFalse(reader.isLocked());
    }

    /**
     * Creates a loader whose hooks return two cameras.
     *
     * @return loader.
     * @throws Exception never happens.
     */
    private static SfMReader createReader() throws Exception {
        final var reader = mock(SfMReader.class, withSettings().useConstructor()
                .defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(reader).isReady();
        doReturn(List.of(camera(FIRST_ID), camera(SECOND_ID))).when(reader).readCameras();
        return reader;
    }

    /**
     * Creates a camera without intrinsics.
     *
     * @param id identifier.
     * @return camera.
     */
    private static SfMCamera camera(final long id) {
        return new SfMCamera(id, MODEL, 0, 0, null, null, new double[0]);
    }
}
