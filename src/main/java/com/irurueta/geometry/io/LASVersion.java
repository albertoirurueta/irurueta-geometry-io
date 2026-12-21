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
 * LAS versions that can be written.
 */
public enum LASVersion {

    /**
     * LAS 1.2 (record formats 0 to 3): the most compatible one.
     */
    V1_2(1, 2),

    /**
     * LAS 1.4 (record formats 6 to 8): 64-bit counts, 8-bit classes and near infrared.
     */
    V1_4(1, 4);

    /**
     * Major number of the version.
     */
    private final int major;

    /**
     * Minor number of the version.
     */
    private final int minor;

    /**
     * Constructor.
     *
     * @param major major number of the version.
     * @param minor minor number of the version.
     */
    LASVersion(final int major, final int minor) {
        this.major = major;
        this.minor = minor;
    }

    /**
     * Gets the major number of the version.
     *
     * @return major number.
     */
    public int getMajor() {
        return major;
    }

    /**
     * Gets the minor number of the version.
     *
     * @return minor number.
     */
    public int getMinor() {
        return minor;
    }
}
