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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.SceneCamera;
import java.util.ArrayList;
import java.util.List;

/**
 * Converts the cameras of a glTF 2.0 asset into the cameras of a {@code Scene}.
 * <p>
 * Angles are in radians and distances in the units of the asset.
 */
public final class GLTFCameraDecoder {

    /**
     * Not instantiable.
     */
    private GLTFCameraDecoder() {
    }

    /**
     * Converts the cameras of a document, keeping their order, so that their indices do not change.
     * <p>
     * A perspective camera without {@code zfar} has an infinite far plane, and one without {@code aspectRatio} has no
     * aspect ratio. The {@code xmag} and {@code ymag} of an orthographic camera are its half width and half height;
     * negative values, which glTF discourages but allows, are replaced by their absolute values.
     *
     * @param cameras cameras of the document.
     * @return cameras of the scene.
     * @throws GeometryDataException if a value is missing or not valid. Its message starts with {@code cameras[i]},
     *                               where {@code i} is the index of the camera.
     */
    public static List<SceneCamera> decode(final List<GLTFDocument.Camera> cameras) throws GeometryDataException {
        final var result = new ArrayList<SceneCamera>(cameras.size());
        for (final var camera : cameras) {
            try {
                result.add(decodeCamera(camera));
            } catch (final IllegalArgumentException e) {
                throw new GeometryDataException(
                        GLTFFormat.KEY_CAMERAS + '[' + result.size() + "]: " + e.getMessage(), e);
            }
        }
        return result;
    }

    /**
     * Converts a camera.
     *
     * @param camera camera of the document, whose type is perspective or orthographic.
     * @return camera of the scene.
     * @throws IllegalArgumentException if a value is missing or not valid.
     */
    private static SceneCamera decodeCamera(final GLTFDocument.Camera camera) {
        if (!GLTFFormat.KEY_PERSPECTIVE.equals(camera.type())) {
            return SceneCamera.orthographic(camera.name(), Math.abs(camera.xmag()), Math.abs(camera.ymag()),
                    camera.znear(), camera.zfar());
        }
        final var far = Double.isNaN(camera.zfar()) ? Double.POSITIVE_INFINITY : camera.zfar();
        if (Double.isNaN(camera.aspectRatio())) {
            return SceneCamera.perspective(camera.name(), camera.yfov(), camera.znear(), far);
        }
        return SceneCamera.perspective(camera.name(), camera.yfov(), camera.aspectRatio(), camera.znear(), far);
    }
}
