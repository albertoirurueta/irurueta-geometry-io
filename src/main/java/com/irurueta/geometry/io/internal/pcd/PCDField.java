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
 * Field of the records of a PCD file.
 *
 * @param name   name of the field ({@link PCDFormat#FIELD_PADDING} for padding).
 * @param size   size in bytes of each element.
 * @param type   type of the elements: {@code I}, {@code U} or {@code F}.
 * @param count  number of elements of the field.
 * @param offset offset in bytes of the field in a record.
 */
public record PCDField(String name, int size, char type, int count, int offset) {

    /**
     * Gets the size in bytes of the field in a record.
     *
     * @return size of all the elements of the field.
     */
    public int bytes() {
        return size * count;
    }

    /**
     * Indicates whether the field only pads the record.
     *
     * @return true for a padding field.
     */
    public boolean isPadding() {
        return PCDFormat.FIELD_PADDING.equals(name);
    }
}
