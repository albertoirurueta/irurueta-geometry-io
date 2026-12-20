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
 * Unit of length declared by the {@code unit} attribute of the model element of a 3MF file.
 * <p>
 * Coordinates are never scaled by this library: the unit is only read and written as declared.
 */
public enum ThreeMFUnit {
    /**
     * Micrometers.
     */
    MICRON("micron"),

    /**
     * Millimeters. It is the default unit of the 3MF specification and of the writer.
     */
    MILLIMETER("millimeter"),

    /**
     * Centimeters.
     */
    CENTIMETER("centimeter"),

    /**
     * Inches.
     */
    INCH("inch"),

    /**
     * Feet.
     */
    FOOT("foot"),

    /**
     * Meters.
     */
    METER("meter");

    /**
     * Name of the unit as it is written in a file.
     */
    private final String fileName;

    /**
     * Constructor.
     *
     * @param fileName name of the unit as it is written in a file.
     */
    ThreeMFUnit(final String fileName) {
        this.fileName = fileName;
    }

    /**
     * Gets the name of this unit as it is written in the {@code unit} attribute of a file.
     *
     * @return name of the unit in a file (lower case).
     */
    public String getFileName() {
        return fileName;
    }

    /**
     * Finds a unit by the name used in a file.
     *
     * @param fileName name of the unit in a file. Names are lower case, as the specification defines them.
     * @return the unit with that name, or {@code null} if the name is {@code null} or unknown.
     */
    static ThreeMFUnit fromFileName(final String fileName) {
        for (final var unit : values()) {
            if (unit.fileName.equals(fileName)) {
                return unit;
            }
        }
        return null;
    }
}
