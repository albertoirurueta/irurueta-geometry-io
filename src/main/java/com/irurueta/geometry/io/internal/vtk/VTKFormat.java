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
package com.irurueta.geometry.io.internal.vtk;

/**
 * Detects legacy VTK files from their leading bytes.
 */
public final class VTKFormat {

    /**
     * Start of the first line of a legacy file.
     */
    private static final String LEGACY_HEAD = "# vtk DataFile";

    /**
     * Prevents instantiation.
     */
    private VTKFormat() {
    }

    /**
     * Indicates whether the first bytes of a file are those of a legacy VTK file.
     *
     * @param head   first bytes of the file.
     * @param length number of valid bytes of the head.
     * @return true if the head starts with {@code # vtk DataFile}.
     */
    public static boolean isLegacyHead(final byte[] head, final int length) {
        if (length < LEGACY_HEAD.length() || head.length < LEGACY_HEAD.length()) {
            return false;
        }
        for (var i = 0; i < LEGACY_HEAD.length(); i++) {
            if (head[i] != LEGACY_HEAD.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
