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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.SceneSkin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link StagedDeformation}.
 */
class StagedDeformationTest {

    /**
     * Checks that no targets means an empty list.
     */
    @Test
    void constructor_whenNoTargets_hasEmptyList() {
        assertTrue(new StagedDeformation(null, null, null).targets().isEmpty());
    }

    /**
     * Checks that the targets are copied.
     */
    @Test
    void constructor_whenTargetsChangeAfterwards_keepsItsOwnCopy() {
        final var targets = new ArrayList<StagedDeformation.Target>();
        targets.add(new StagedDeformation.Target(null, 0.0, null, true));
        final var deformation = new StagedDeformation(null, null, targets);

        targets.clear();

        assertEquals(1, deformation.targets().size());
    }

    /**
     * Checks that a null target is rejected.
     */
    @Test
    void constructor_whenNullTarget_throwsNullPointerException() {
        final List<StagedDeformation.Target> targets = Arrays.asList((StagedDeformation.Target) null);

        assertThrows(NullPointerException.class, () -> new StagedDeformation(null, null, targets));
    }

    /**
     * Checks that a skin and its influences go together.
     */
    @Test
    void constructor_whenOnlySkinOrOnlyInfluences_throwsIllegalArgumentException() {
        final var skin = new SceneSkin(null, new int[]{0}, null, SceneSkin.NO_SKELETON_ROOT);
        final var influences = new StagedDeformation.Influences(null, null, 1);

        assertThrows(IllegalArgumentException.class, () -> new StagedDeformation(skin, null, null));
        assertThrows(IllegalArgumentException.class, () -> new StagedDeformation(null, influences, null));
    }
}
