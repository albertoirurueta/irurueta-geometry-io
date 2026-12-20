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

/**
 * Depth of the colours of a LAS file. LAS stores red, green and blue as 16-bit values, but many files only use the
 * range 0 to 255 in them.
 */
public enum LASColorDepth {

    /**
     * Looks at the first 65 536 points: the values are taken as 8-bit when none exceeds 255, and as 16-bit
     * otherwise.
     */
    AUTO,

    /**
     * Values are 8-bit (0 to 255) and are used as they are.
     */
    BITS_8,

    /**
     * Values are 16-bit (0 to 65535) and are converted to 8 bits.
     */
    BITS_16
}
