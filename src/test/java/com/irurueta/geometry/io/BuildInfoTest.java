/*
 * Copyright (C) 2015 Alberto Irurueta Carro (alberto@irurueta.com)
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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link BuildInfo}.
 */
class BuildInfoTest {

    /**
     * Checks that the singleton instance is always the same.
     */
    @Test
    void getInstance_whenCalledTwice_returnsSameInstance() {
        final var info1 = BuildInfo.getInstance();
        final var info2 = BuildInfo.getInstance();

        assertSame(info1, info2);
    }

    /**
     * Checks that the build timestamp is available.
     */
    @Test
    void getBuildTimestamp_whenInstanceObtained_returnsNotNull() {
        assertNotNull(BuildInfo.getInstance().getBuildTimestamp());
    }

    /**
     * Checks that the group id is available.
     */
    @Test
    void getGroupId_whenInstanceObtained_returnsNotNull() {
        assertNotNull(BuildInfo.getInstance().getGroupId());
    }

    /**
     * Checks that the artifact id is available.
     */
    @Test
    void getArtifactId_whenInstanceObtained_returnsNotNull() {
        assertNotNull(BuildInfo.getInstance().getArtifactId());
    }

    /**
     * Checks that the version is available.
     */
    @Test
    void getVersion_whenInstanceObtained_returnsNotNull() {
        assertNotNull(BuildInfo.getInstance().getVersion());
    }
}
