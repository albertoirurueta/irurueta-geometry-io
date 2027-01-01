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

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Scenes and chunks with vertex animations, shared by the tests of the writers that report them as lost.
 */
final class VertexAnimationSamples {

    /**
     * Duration of the animation of the scene.
     */
    static final double DURATION = 2.0;

    /**
     * Name of the animations.
     */
    static final String NAME = "wave";

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Prevents instances.
     */
    private VertexAnimationSamples() {
    }

    /**
     * Creates a vertex animation of the positions of one point, with one frame.
     *
     * @return a new animation.
     */
    static VertexAnimation animation() {
        final var frames = mock(VertexFrames.class);
        when(frames.getFrameCount()).thenReturn(1);
        when(frames.getElementCount()).thenReturn(1L);
        when(frames.isInMemory()).thenReturn(true);
        return new VertexAnimation(NAME, new double[]{0.0}, frames, null, null);
    }

    /**
     * Creates a scene with a vertex animation and the animation without channels that gives its duration, as that of a
     * file that only has vertex animations.
     *
     * @param animation vertex animation of the scene.
     * @return a new scene.
     */
    static Scene scene(final VertexAnimation animation) {
        final var builder = new Scene.Builder();
        builder.addVertexAnimation(animation);
        builder.addAnimation(new Animation(NAME, List.of(), DURATION));
        return builder.build();
    }

    /**
     * Binds every vertex of a chunk to the point of an animation.
     *
     * @param chunk     chunk with vertices.
     * @param animation animation.
     * @return the same chunk.
     */
    static DataChunk bind(final DataChunk chunk, final VertexAnimation animation) {
        final var elements = new int[chunk.getVerticesCoordinatesData().length / XYZ];
        chunk.setVertexAnimation(new VertexAnimationBinding(animation, elements, null));
        return chunk;
    }

    /**
     * Creates a chunk with one triangle and no vertex animation.
     *
     * @return a new chunk.
     */
    static DataChunk triangle() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f});
        chunk.setIndicesData(new int[]{0, 1, 2});
        return chunk;
    }
}
