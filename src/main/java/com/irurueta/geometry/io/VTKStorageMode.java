/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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
 * Ways in which {@link VTKWriter} stores a mesh. None of them compresses the data.
 */
public enum VTKStorageMode {

    /**
     * Legacy VTK file ({@code .vtk}) with text values.
     */
    LEGACY_ASCII,

    /**
     * Legacy VTK file ({@code .vtk}) with big endian binary values.
     */
    LEGACY_BINARY,

    /**
     * XML PolyData file ({@code .vtp}) with text values.
     */
    XML_ASCII,

    /**
     * XML PolyData file ({@code .vtp}) with little endian binary values encoded in base64 inside each array.
     */
    XML_BASE64,

    /**
     * XML PolyData file ({@code .vtp}) with little endian binary values appended raw after the XML.
     */
    XML_RAW;

    /**
     * Indicates whether this mode writes an XML file.
     *
     * @return true for the XML modes, false for the legacy ones.
     */
    public boolean isXml() {
        return this == XML_ASCII || this == XML_BASE64 || this == XML_RAW;
    }
}
