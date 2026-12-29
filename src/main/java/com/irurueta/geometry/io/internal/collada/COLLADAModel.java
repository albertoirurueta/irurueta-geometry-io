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
package com.irurueta.geometry.io.internal.collada;

import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.StagedScene;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structure of a COLLADA document, without its arrays: units, the scene that is used, the libraries of effects,
 * materials, images, controllers and cameras, the geometries (whose arrays are staged in temporary files, see
 * {@link StagedMesh}) and the nodes. It is filled by {@link COLLADASceneReader}, whatever the order of the libraries
 * of the document, and read by it and by {@link COLLADAMaterialBuilder} once the document has been read.
 * <p>
 * Identifiers are stored without the leading {@code #} of a URL fragment. This class is not thread safe.
 */
final class COLLADAModel {

    /**
     * Name of the shading property of ambient colors.
     */
    static final String AMBIENT = "ambient";

    /**
     * Name of the shading property of diffuse colors and textures.
     */
    static final String DIFFUSE = "diffuse";

    /**
     * Name of the shading property of specular colors.
     */
    static final String SPECULAR = "specular";

    /**
     * Name of the shading property of emitted colors.
     */
    static final String EMISSION = "emission";

    /**
     * Name of the shading property of the transparent color.
     */
    static final String TRANSPARENT = "transparent";

    /**
     * Name of the shading property of the specular exponent.
     */
    static final String SHININESS = "shininess";

    /**
     * Name of the shading property of the amount of transparency.
     */
    static final String TRANSPARENCY = "transparency";

    /**
     * Effects by identifier.
     */
    private final Map<String, Effect> effects = new HashMap<>();

    /**
     * Identifier of the effect of each material, by identifier of the material.
     */
    private final Map<String, String> materialEffects = new HashMap<>();

    /**
     * Image references (the text of {@code init_from}) by identifier of the image.
     */
    private final Map<String, String> images = new HashMap<>();

    /**
     * Controllers by identifier.
     */
    private final Map<String, Controller> controllers = new HashMap<>();

    /**
     * Geometries by identifier, in the order of the document.
     */
    private final Map<String, Geometry> geometries = new LinkedHashMap<>();

    /**
     * Nodes that have an identifier, by identifier.
     */
    private final Map<String, Node> nodes = new HashMap<>();

    /**
     * Root nodes of each visual scene, by identifier of the scene.
     */
    private final Map<String, List<Node>> visualScenes = new HashMap<>();

    /**
     * Cameras by identifier, only filled when animated reading is enabled.
     */
    private final Map<String, Camera> cameras = new HashMap<>();

    /**
     * Size of a unit in meters.
     */
    private double metersPerUnit = 1.0;

    /**
     * Up axis: {@code 'X'}, {@code 'Y'} or {@code 'Z'}.
     */
    private char upAxis = 'Y';

    /**
     * Identifier of the visual scene of {@code scene}, or null if the document has no scene.
     */
    private String sceneId;

    /**
     * Constructor.
     */
    COLLADAModel() {
        // nothing to initialise
    }

    /**
     * Gets the size of a unit in meters.
     *
     * @return meters per unit, 1 if the document does not say.
     */
    double getMetersPerUnit() {
        return metersPerUnit;
    }

    /**
     * Sets the size of a unit in meters.
     *
     * @param metersPerUnit meters per unit.
     */
    void setMetersPerUnit(final double metersPerUnit) {
        this.metersPerUnit = metersPerUnit;
    }

    /**
     * Gets the up axis.
     *
     * @return {@code 'X'}, {@code 'Y'} or {@code 'Z'}; {@code 'Y'} if the document does not say.
     */
    char getUpAxis() {
        return upAxis;
    }

    /**
     * Sets the up axis.
     *
     * @param upAxis {@code 'X'}, {@code 'Y'} or {@code 'Z'}.
     */
    void setUpAxis(final char upAxis) {
        this.upAxis = upAxis;
    }

    /**
     * Gets the identifier of the visual scene of the document.
     *
     * @return identifier, or null if the document has no {@code scene} with a visual scene.
     */
    String getSceneId() {
        return sceneId;
    }

    /**
     * Sets the identifier of the visual scene of the document.
     *
     * @param sceneId identifier.
     */
    void setSceneId(final String sceneId) {
        this.sceneId = sceneId;
    }

    /**
     * Gets the effects.
     *
     * @return effects by identifier (modifiable).
     */
    Map<String, Effect> getEffects() {
        return effects;
    }

    /**
     * Gets the materials.
     *
     * @return identifier of the effect of each material, by identifier of the material (modifiable).
     */
    Map<String, String> getMaterialEffects() {
        return materialEffects;
    }

    /**
     * Gets the images.
     *
     * @return references to the file of each image, by identifier of the image (modifiable).
     */
    Map<String, String> getImages() {
        return images;
    }

    /**
     * Gets the controllers.
     *
     * @return controllers by identifier (modifiable).
     */
    Map<String, Controller> getControllers() {
        return controllers;
    }

    /**
     * Gets the geometries.
     *
     * @return geometries by identifier, in document order (modifiable).
     */
    Map<String, Geometry> getGeometries() {
        return geometries;
    }

    /**
     * Gets the nodes that have an identifier, of the libraries of nodes and of the visual scenes.
     *
     * @return nodes by identifier (modifiable).
     */
    Map<String, Node> getNodes() {
        return nodes;
    }

    /**
     * Gets the visual scenes.
     *
     * @return root nodes of each scene, by identifier of the scene (modifiable).
     */
    Map<String, List<Node>> getVisualScenes() {
        return visualScenes;
    }

    /**
     * Gets the cameras.
     *
     * @return cameras by identifier (modifiable).
     */
    Map<String, Camera> getCameras() {
        return cameras;
    }

    /**
     * Closes the staged meshes of all the geometries. It can be called any number of times.
     */
    void closeGeometries() {
        for (final var geometry : geometries.values()) {
            for (final var mesh : geometry.meshes()) {
                mesh.close();
            }
        }
    }

    /**
     * Kind of an instance in a node.
     */
    enum InstanceKind {

        /**
         * {@code instance_geometry}.
         */
        GEOMETRY,

        /**
         * {@code instance_controller}.
         */
        CONTROLLER,

        /**
         * {@code instance_node}.
         */
        NODE
    }

    /**
     * Type of projection of a camera.
     */
    enum CameraType {

        /**
         * {@code perspective}.
         */
        PERSPECTIVE,

        /**
         * {@code orthographic}.
         */
        ORTHOGRAPHIC
    }

    /**
     * Value of a shading property of an effect.
     *
     * @param value   numbers of {@code color} (3 or 4 values) or {@code float} (1 value), or null.
     * @param texture value of the {@code texture} attribute of a {@code texture} element, or null.
     * @param param   value of the {@code ref} attribute of a {@code param} element, or null.
     * @param sid     value of the {@code sid} attribute of the {@code color} or {@code float} element, or null.
     */
    record Property(float[] value, String texture, String param, String sid) {

        /**
         * Creates a property without scoped identifier.
         *
         * @param value   numbers, or null.
         * @param texture value of the {@code texture} attribute, or null.
         * @param param   value of the {@code ref} attribute, or null.
         */
        Property(final float[] value, final String texture, final String param) {
            this(value, texture, param, null);
        }
    }

    /**
     * Parameter of an effect ({@code newparam}).
     *
     * @param value         numbers of a {@code float} or {@code float4}-like parameter, or null.
     * @param surfaceImage  identifier of the image of a surface ({@code init_from}), or null.
     * @param samplerSource name of the surface parameter of a sampler, or null.
     * @param samplerImage  identifier of the image of a sampler of COLLADA 1.5 ({@code instance_image}), or null.
     */
    record Param(float[] value, String surfaceImage, String samplerSource, String samplerImage) {
    }

    /**
     * Effect of the common profile.
     *
     * @param properties shading properties by name: ambient, diffuse, specular, emission, transparent, shininess and
     *                   transparency.
     * @param params     parameters by {@code sid}.
     * @param opaque     value of the {@code opaque} attribute of {@code transparent}, or null.
     */
    record Effect(Map<String, Property> properties, Map<String, Param> params, String opaque) {
    }

    /**
     * Controller (skin or morph).
     *
     * @param source    identifier of the source geometry or controller.
     * @param bindShape bind shape matrix in column-major order, or null if it is the identity.
     */
    record Controller(String source, double[] bindShape) {
    }

    /**
     * Geometry whose mesh is staged.
     *
     * @param name   name, or null.
     * @param meshes staged meshes, whose keys are the symbols of the materials. There are several if the primitives
     *               have different inputs. They are closed by {@link StagedScene} once they are part of it.
     */
    record Geometry(String name, List<StagedMesh<String>> meshes) {
    }

    /**
     * Instance of a geometry, controller or node.
     *
     * @param kind     kind.
     * @param target   identifier of the instanced element.
     * @param bindings identifiers of the materials by symbol, from {@code bind_material}.
     */
    record NodeInstance(InstanceKind kind, String target, Map<String, String> bindings) {
    }

    /**
     * Node of the scene graph.
     *
     * @param id            identifier, or null.
     * @param name          name, or null.
     * @param matrix        local matrix in column-major order, composed from its transformations in order.
     * @param operations    transformations in order, named after their {@code sid}, with angles in radians. It is
     *                      empty unless animated reading is enabled.
     * @param nullRotations values as read (axis and angle in degrees) of the {@code rotate} elements whose axis
     *                      cannot be normalised, by their position in {@code operations}, where they are a rotation of
     *                      0 around X.
     * @param instances     instances of geometries, controllers and nodes.
     * @param cameras       identifiers of the instanced cameras. It is empty unless animated reading is enabled.
     * @param children      child nodes.
     */
    record Node(String id, String name, double[] matrix, List<TransformOperation> operations,
                Map<Integer, double[]> nullRotations, List<NodeInstance> instances, List<String> cameras,
                List<Node> children) {

        /**
         * Copies the collections of what is only kept for an animated reading.
         */
        Node {
            operations = List.copyOf(operations);
            nullRotations = Map.copyOf(nullRotations);
            cameras = List.copyOf(cameras);
        }
    }

    /**
     * Value of a parameter of a camera.
     *
     * @param value number, as read: angles are in degrees.
     * @param sid   value of the {@code sid} attribute, or null.
     */
    record CameraValue(double value, String sid) {
    }

    /**
     * Camera. Its values are not checked.
     *
     * @param name   name, or null.
     * @param type   type of projection.
     * @param values values that the projection has, by the name of their element: {@link #XFOV}, {@link #YFOV},
     *               {@link #XMAG}, {@link #YMAG}, {@link #ASPECT_RATIO}, {@link #ZNEAR} and {@link #ZFAR}.
     */
    record Camera(String name, CameraType type, Map<String, CameraValue> values) {

        /**
         * Name of the element of the horizontal field of view.
         */
        static final String XFOV = "xfov";

        /**
         * Name of the element of the vertical field of view.
         */
        static final String YFOV = "yfov";

        /**
         * Name of the element of the horizontal magnification.
         */
        static final String XMAG = "xmag";

        /**
         * Name of the element of the vertical magnification.
         */
        static final String YMAG = "ymag";

        /**
         * Name of the element of the aspect ratio.
         */
        static final String ASPECT_RATIO = "aspect_ratio";

        /**
         * Name of the element of the near plane.
         */
        static final String ZNEAR = "znear";

        /**
         * Name of the element of the far plane.
         */
        static final String ZFAR = "zfar";

        /**
         * Copies the values.
         */
        Camera {
            values = Map.copyOf(values);
        }
    }
}
