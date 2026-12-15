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
 * Accumulates the axis aligned bounding box of a set of data chunks.
 */
final class BoundingBox {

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
     * Expands this bounding box so that it contains provided chunk.
     *
     * @param chunk chunk of data to be included.
     */
    void add(final DataChunk chunk) {
        if (chunk.getMinX() < minX) {
            minX = chunk.getMinX();
        }
        if (chunk.getMinY() < minY) {
            minY = chunk.getMinY();
        }
        if (chunk.getMinZ() < minZ) {
            minZ = chunk.getMinZ();
        }

        if (chunk.getMaxX() > maxX) {
            maxX = chunk.getMaxX();
        }
        if (chunk.getMaxY() > maxY) {
            maxY = chunk.getMaxY();
        }
        if (chunk.getMaxZ() > maxZ) {
            maxZ = chunk.getMaxZ();
        }
    }

    /**
     * Gets minimum X coordinate.
     *
     * @return minimum X coordinate.
     */
    float getMinX() {
        return minX;
    }

    /**
     * Gets minimum Y coordinate.
     *
     * @return minimum Y coordinate.
     */
    float getMinY() {
        return minY;
    }

    /**
     * Gets minimum Z coordinate.
     *
     * @return minimum Z coordinate.
     */
    float getMinZ() {
        return minZ;
    }

    /**
     * Gets maximum X coordinate.
     *
     * @return maximum X coordinate.
     */
    float getMaxX() {
        return maxX;
    }

    /**
     * Gets maximum Y coordinate.
     *
     * @return maximum Y coordinate.
     */
    float getMaxY() {
        return maxY;
    }

    /**
     * Gets maximum Z coordinate.
     *
     * @return maximum Z coordinate.
     */
    float getMaxZ() {
        return maxZ;
    }
}
