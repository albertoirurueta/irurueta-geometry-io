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

import java.util.Locale;

/**
 * Per point values of a LAS file that a reader can expose as extra vertex attributes (and that a writer can store).
 * <p>
 * The name of each attribute is the name of the value in lower case, see {@link #getAttributeName()}. The values are
 * stored as {@code float}, so {@link #GPS_TIME} loses precision.
 */
public enum LASAttribute {

    /**
     * Pulse return magnitude (raw, from 0 to 65535).
     */
    INTENSITY,

    /**
     * Pulse return number of a given output pulse.
     */
    RETURN_NUMBER,

    /**
     * Total number of returns of a given pulse.
     */
    NUMBER_OF_RETURNS,

    /**
     * Classification (5 bits in record formats 0 to 5, 8 bits in formats 6 to 10).
     */
    CLASSIFICATION,

    /**
     * Scan angle in degrees (the rank in record formats 0 to 5, the stored value times 0.006 in formats 6 to 10).
     */
    SCAN_ANGLE,

    /**
     * User data byte.
     */
    USER_DATA,

    /**
     * Identifier of the source of the point (flight line).
     */
    POINT_SOURCE_ID,

    /**
     * GPS time of the point.
     */
    GPS_TIME,

    /**
     * Near infrared channel (record formats 8 and 10).
     */
    NIR,

    /**
     * Classification flags (synthetic, key-point, withheld, overlap; record formats 6 to 10). Off by default.
     */
    CLASSIFICATION_FLAGS,

    /**
     * Scanner channel (record formats 6 to 10). Off by default.
     */
    SCANNER_CHANNEL,

    /**
     * Scan direction flag. Off by default.
     */
    SCAN_DIRECTION,

    /**
     * Edge of flight line flag. Off by default.
     */
    EDGE_OF_FLIGHT_LINE;

    /**
     * Gets the name of the vertex attribute that holds this value: the name of the constant in lower case.
     *
     * @return attribute name.
     */
    public String getAttributeName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
