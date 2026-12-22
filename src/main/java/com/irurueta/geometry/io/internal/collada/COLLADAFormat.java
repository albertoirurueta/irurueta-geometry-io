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
package com.irurueta.geometry.io.internal.collada;

import com.irurueta.geometry.io.internal.core.XmlHeads;
import java.util.Arrays;

/**
 * Detects COLLADA documents from their leading bytes.
 */
public final class COLLADAFormat {

    /**
     * Name of the root element of a COLLADA document.
     */
    private static final String ROOT = "COLLADA";

    /**
     * Prevents instantiation.
     */
    private COLLADAFormat() {
    }

    /**
     * Indicates whether leading bytes of a file are those of a COLLADA document: an XML document whose root element is
     * {@code COLLADA}.
     *
     * @param head   leading bytes of the file.
     * @param length number of valid bytes in {@code head}.
     * @return true if the bytes are those of a COLLADA document, false otherwise.
     */
    public static boolean isColladaHead(final byte[] head, final int length) {
        return ROOT.equals(XmlHeads.rootName(Arrays.copyOf(head, length)));
    }
}
