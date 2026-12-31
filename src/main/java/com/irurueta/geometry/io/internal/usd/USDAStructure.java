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
package com.irurueta.geometry.io.internal.usd;

import java.util.List;
import java.util.Map;

/**
 * What an animated reading of a layer keeps in addition to what a static one does, to build its scene.
 *
 * @param prims               prims that give or animate nodes, in the order of the layer, so parents come before their
 *                            children.
 * @param timeline            times of the layer.
 * @param influencesPerVertex number of joint influences to be kept for each point.
 * @param materials           animated colours by the path of their material, only for the materials of the model that
 *                            animate some.
 */
record USDAStructure(List<USDAPrim> prims, USDATimeline timeline, int influencesPerVertex,
                     Map<String, USDAMaterialBuilder.ColorAnimation> materials) {

    /**
     * Constructor that copies the collections.
     */
    USDAStructure {
        prims = List.copyOf(prims);
        materials = Map.copyOf(materials);
    }
}
