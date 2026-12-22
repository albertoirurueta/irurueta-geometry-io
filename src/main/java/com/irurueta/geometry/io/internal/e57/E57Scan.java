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
package com.irurueta.geometry.io.internal.e57;

import java.util.List;

/**
 * Scan of an E57 file (an element of {@code data3D}).
 * Arrays are kept by reference on purpose. Optional values are null when the file does not give them.
 *
 * @param name            name of the scan.
 * @param guid            globally unique identifier of the scan.
 * @param rotation        quaternion {@code w, x, y, z} of the pose of the scan, or null when there is no pose.
 * @param translation     translation {@code x, y, z} of the pose of the scan, or null when there is no pose.
 * @param bounds          Cartesian bounds {@code xMin, xMax, yMin, yMax, zMin, zMax}.
 * @param colorLimits     limits of the colour {@code redMin, redMax, greenMin, greenMax, blueMin, blueMax}.
 * @param intensityLimits limits of the intensity {@code min, max}.
 * @param fileOffset      physical offset of the binary section of the points.
 * @param recordCount     number of points (records) of the section.
 * @param fields          fields of the prototype of the points, in order.
 */
public record E57Scan(String name, String guid, double[] rotation, double[] translation, double[] bounds,
               double[] colorLimits, double[] intensityLimits, long fileOffset, long recordCount,
               List<E57Field> fields) {

    /**
     * Constructor.
     */
    public E57Scan {
        fields = List.copyOf(fields);
    }
}
