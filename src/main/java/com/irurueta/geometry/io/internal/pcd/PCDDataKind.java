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
package com.irurueta.geometry.io.internal.pcd;

/**
 * Way in which the points of a PCD file are stored after the header.
 */
public enum PCDDataKind {

    /**
     * One text line per point.
     */
    ASCII(PCDFormat.DATA_ASCII),

    /**
     * One little endian binary record per point.
     */
    BINARY(PCDFormat.DATA_BINARY),

    /**
     * Two 32-bit sizes and an LZF block with the values of each field together.
     */
    BINARY_COMPRESSED(PCDFormat.DATA_BINARY_COMPRESSED);

    /**
     * Value of the {@code DATA} line.
     */
    private final String keyword;

    /**
     * Constructor.
     *
     * @param keyword value of the {@code DATA} line.
     */
    PCDDataKind(final String keyword) {
        this.keyword = keyword;
    }

    /**
     * Gets the value of the {@code DATA} line.
     *
     * @return keyword of this kind of data.
     */
    String getKeyword() {
        return keyword;
    }

    /**
     * Finds the kind of data of a {@code DATA} line.
     *
     * @param keyword value of the line (case is ignored).
     * @return the kind of data, or null if unknown.
     */
    static PCDDataKind of(final String keyword) {
        for (final var kind : values()) {
            if (kind.keyword.equalsIgnoreCase(keyword)) {
                return kind;
            }
        }
        return null;
    }
}
