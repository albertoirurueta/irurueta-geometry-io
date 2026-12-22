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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.DataChunk;

/**
 * Accumulates the axis aligned bounding box of a set of data chunks.
 * <p>
 * This class is kept instead of using {@code Box3D} of irurueta-geometry
 * because it accumulates in place the {@code float} bounds of each
 * {@link DataChunk}, while {@code Box3D} stores {@code double} {@code Point3D}
 * corners, which would require allocating objects for each chunk.
 */
public final class BoundingBox {

    /**
     * Minimum X coordinate.
     */
    private float minX = Float.MAX_VALUE;

    /**
     * Minimum Y coordinate.
     */
    private float minY = Float.MAX_VALUE;

    /**
     * Minimum Z coordinate.
     */
    private float minZ = Float.MAX_VALUE;

    /**
     * Maximum X coordinate.
     */
    private float maxX = -Float.MAX_VALUE;

    /**
     * Maximum Y coordinate.
     */
    private float maxY = -Float.MAX_VALUE;

    /**
     * Maximum Z coordinate.
     */
    private float maxZ = -Float.MAX_VALUE;

    /**
     * Expands this bounding box so that it contains provided chunk. If the
     * chunk has a node transform, the 8 transformed corners of its local box
     * are used.
     *
     * @param chunk chunk of data to be included.
     */
    public void add(final DataChunk chunk) {
        var chunkMinX = chunk.getMinX();
        var chunkMinY = chunk.getMinY();
        var chunkMinZ = chunk.getMinZ();
        var chunkMaxX = chunk.getMaxX();
        var chunkMaxY = chunk.getMaxY();
        var chunkMaxZ = chunk.getMaxZ();
        if (chunk.isTransformAvailable() && chunkMinX <= chunkMaxX) {
            final var box = new ChunkTransformer(chunk.getTransform())
                    .transformBox(chunkMinX, chunkMinY, chunkMinZ, chunkMaxX, chunkMaxY, chunkMaxZ);
            chunkMinX = box[ChunkTransformer.MIN_X];
            chunkMinY = box[ChunkTransformer.MIN_Y];
            chunkMinZ = box[ChunkTransformer.MIN_Z];
            chunkMaxX = box[ChunkTransformer.MAX_X];
            chunkMaxY = box[ChunkTransformer.MAX_Y];
            chunkMaxZ = box[ChunkTransformer.MAX_Z];
        }

        minX = Math.min(minX, chunkMinX);
        minY = Math.min(minY, chunkMinY);
        minZ = Math.min(minZ, chunkMinZ);
        maxX = Math.max(maxX, chunkMaxX);
        maxY = Math.max(maxY, chunkMaxY);
        maxZ = Math.max(maxZ, chunkMaxZ);
    }

    /**
     * Gets minimum X coordinate.
     *
     * @return minimum X coordinate.
     */
    public float getMinX() {
        return minX;
    }

    /**
     * Gets minimum Y coordinate.
     *
     * @return minimum Y coordinate.
     */
    public float getMinY() {
        return minY;
    }

    /**
     * Gets minimum Z coordinate.
     *
     * @return minimum Z coordinate.
     */
    public float getMinZ() {
        return minZ;
    }

    /**
     * Gets maximum X coordinate.
     *
     * @return maximum X coordinate.
     */
    public float getMaxX() {
        return maxX;
    }

    /**
     * Gets maximum Y coordinate.
     *
     * @return maximum Y coordinate.
     */
    public float getMaxY() {
        return maxY;
    }

    /**
     * Gets maximum Z coordinate.
     *
     * @return maximum Z coordinate.
     */
    public float getMaxZ() {
        return maxZ;
    }
}
