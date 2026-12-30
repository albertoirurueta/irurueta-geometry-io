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
package com.irurueta.geometry.io.internal.core;

import java.util.List;

/**
 * Description of the animation data of a chunk stored in a file, without its data. It goes next to the
 * {@link ChunkSplitter.StoredChunk} of the same chunk.
 *
 * @param node         index of the node of the chunk, as given by the file.
 * @param skin         index of the skin of the chunk, as given by the file.
 * @param palette      stored joint palette, whose values are joints of the skin, or null if the stored joint indices
 *                     are joints of the skin. It is kept by reference.
 * @param joints       location of the joint indices, which are unsigned shorts, or null if there are none.
 * @param weights      location of the joint weights, which are floats, or null if there are no joints.
 * @param morphTargets locations of the morph targets, in the order of the weights of the node (never null).
 */
public record StoredAnimation(int node, int skin, int[] palette, ChunkSplitter.StoredArray joints,
                              ChunkSplitter.StoredArray weights,
                              List<ChunkSplitter.StoredMorphTarget> morphTargets) {

    /**
     * Compact constructor that keeps an unmodifiable copy of the morph targets.
     *
     * @throws NullPointerException if the list of morph targets or one of its elements is null.
     */
    public StoredAnimation {
        morphTargets = List.copyOf(morphTargets);
    }
}
