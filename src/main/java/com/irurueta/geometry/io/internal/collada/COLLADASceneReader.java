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

import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.collada.COLLADAHierarchy.Morphing;
import com.irurueta.geometry.io.internal.collada.COLLADAHierarchy.Placement;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Camera;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.CameraType;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.CameraValue;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Controller;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Effect;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Geometry;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.InstanceKind;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Node;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.NodeInstance;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Param;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Property;
import com.irurueta.geometry.io.internal.collada.COLLADASources.IndexSink;
import com.irurueta.geometry.io.internal.collada.COLLADASources.Input;
import com.irurueta.geometry.io.internal.collada.COLLADASources.IntReceiver;
import com.irurueta.geometry.io.internal.collada.COLLADASources.SourceData;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.NumberTokenizer;
import com.irurueta.geometry.io.internal.core.StagedDeformation;
import com.irurueta.geometry.io.internal.core.StagedDeformation.Influences;
import com.irurueta.geometry.io.internal.core.StagedDeformation.Target;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.StagedScene;
import com.irurueta.geometry.io.internal.core.XmlReaders;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads a COLLADA 1.4 or 1.5 document into a {@link StagedScene}, with the scene graph flattened unless animated
 * reading is enabled. The document is read
 * once with StAX, in the order it comes (the libraries can be in any order): the arrays of the geometries are staged in
 * temporary files with {@link MeshStager} as they are read, with {@link NumberTokenizer} so that no text of numbers
 * is held, and the rest (effects, materials, images, controllers and nodes) goes to a {@link COLLADAModel}, which is
 * small. Once the document has ended the nodes are flattened, composing the matrices with
 * {@link GLTFScene#multiply(double[], double[])}, and each instance of a geometry is added to the scene with its
 * transform, name and materials.
 * <p>
 * When animated reading is enabled the nodes are not flattened: {@link COLLADAHierarchy} builds a
 * {@link com.irurueta.geometry.io.Scene} with a node for each visited node, whose transform is the list of its
 * {@link TransformOperation}, named after their {@code sid}, and with the cameras and materials;
 * {@link COLLADAAnimationParser} and {@link COLLADAAnimationBuilder} add the animations and clips; and each instance of
 * a geometry is added with the index of its node and, for a controller, its bind shape as transform.
 * <ul>
 *     <li>Primitives: {@code triangles}, {@code polylist}, {@code polygons} ({@code ph} without its holes),
 *     {@code tristrips}, {@code trifans}, {@code lines} and {@code linestrips}. Every polygon is kept, and
 *     triangulated by the stager.</li>
 *     <li>Inputs: {@code VERTEX} (its {@code POSITION}, and also {@code NORMAL}, {@code TEXCOORD} and
 *     {@code COLOR} if the {@code vertices} element has them), {@code NORMAL}, {@code TEXCOORD} (the lowest
 *     {@code set}, the others are lost) and {@code COLOR}. Accessors can have an {@code offset} and a
 *     {@code stride}, and sources can be shared. Primitives that have different inputs go to different meshes of the
 *     same geometry.</li>
 *     <li>Nodes: {@code matrix}, {@code translate}, {@code rotate}, {@code scale}, {@code skew} and {@code lookat}
 *     composed in order; {@code instance_geometry}; {@code instance_controller}, that gives the source geometry with
 *     its {@code bind_shape_matrix} (in a static reading a skinned or morphed mesh is read in its bind shape);
 *     {@code instance_node};
 *     and {@code bind_material}.</li>
 *     <li>Only the scene of {@code scene} is returned; without it, every geometry is returned once without
 *     transform.</li>
 *     <li>Materials are built by {@link COLLADAMaterialBuilder}.</li>
 * </ul>
 * Lights, physics and splines are skipped. Animations, animation clips, cameras, skin weights and morph targets are
 * skipped without being parsed unless animated reading is enabled, so that a static reading does not fail because of
 * them. In an animated reading, {@link COLLADAControllerParser} reads the joints, weights and targets of the
 * controllers, the positions of the geometries are kept, also of those without primitives, and each instance that is
 * skinned or morphed has a deformation with its skin, influences and targets. In an animated reading, targets that do not exist or are not part of the scene are skipped, and unsupported
 * interpolations, wrong keyframes, values animated twice, animations that cannot be represented and wrong cameras that
 * are used are rejected (see {@link COLLADAAnimationBuilder} and {@link COLLADAHierarchy}). The depth of nodes
 * ({@link #MAX_NODE_DEPTH}) and the number of instances ({@link #MAX_INSTANCES}) have limits, so that a small file
 * cannot expand without end, and a cycle of {@code instance_node} is an error.
 * <p>
 * Instances of this class read one document, and are not thread safe.
 */
public final class COLLADASceneReader {

    /**
     * Maximum depth of nodes, counting both nested nodes and nodes reached by {@code instance_node}.
     */
    static final int MAX_NODE_DEPTH = 256;

    /**
     * Maximum number of visited nodes and instances of geometries when the scene is flattened.
     */
    static final int MAX_INSTANCES = 100_000;

    /**
     * Number of integers read at once from a staged {@code vcount}.
     */
    private static final int WINDOW_INTS = 1024;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR_VALUES = 3;

    /**
     * Number of components of a position, and of a normal.
     */
    private static final int XYZ = 3;

    /**
     * Number of components of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Number of components of a color with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Maximum value of a color component.
     */
    private static final float MAX_COLOR = 255.0f;

    /**
     * Index of the alpha component of a color.
     */
    private static final int ALPHA = 3;

    /**
     * Number of values of a {@code lookat}.
     */
    private static final int LOOKAT_VALUES = 9;

    /**
     * Number of values of a {@code skew}.
     */
    private static final int SKEW_VALUES = 7;

    /**
     * Number of values of a {@code rotate}.
     */
    private static final int ROTATE_VALUES = 4;

    /**
     * Name of the {@code material} element or attribute.
     */
    private static final String MATERIAL = "material";

    /**
     * Start of the messages about a controller.
     */
    private static final String THE_CONTROLLER = "The controller ";

    /**
     * Name of the {@code skin} element.
     */
    private static final String SKIN = "skin";

    /**
     * Name of the {@code geometry} element.
     */
    private static final String GEOMETRY = "geometry";

    /**
     * Name of the {@code vertices} element.
     */
    private static final String VERTICES = "vertices";

    /**
     * Name of the {@code node} element or attribute.
     */
    private static final String NODE = "node";

    /**
     * Name of the {@code newparam} element or attribute.
     */
    private static final String NEW_PARAM = "newparam";

    /**
     * Name of the {@code float} element or attribute.
     */
    private static final String FLOAT = "float";

    /**
     * Name of the {@code texture} element or attribute.
     */
    private static final String TEXTURE = "texture";

    /**
     * Name of the {@code param} element or attribute.
     */
    private static final String PARAM = "param";

    /**
     * Name of the {@code ref} element or attribute.
     */
    private static final String REF = "ref";

    /**
     * Name of the {@code init_from} element or attribute.
     */
    private static final String INIT_FROM = "init_from";

    /**
     * Name of the {@code technique_common} element or attribute.
     */
    private static final String TECHNIQUE_COMMON = "technique_common";

    /**
     * Name of the matrix element of a node.
     */
    private static final String MATRIX_ELEMENT = "matrix";

    /**
     * Name of the translate element of a node.
     */
    private static final String TRANSLATE_ELEMENT = "translate";

    /**
     * Name of the rotate element of a node.
     */
    private static final String ROTATE_ELEMENT = "rotate";

    /**
     * Name of the scale element of a node.
     */
    private static final String SCALE_ELEMENT = "scale";

    /**
     * Name of the skew element of a node.
     */
    private static final String SKEW_ELEMENT = "skew";

    /**
     * Name of the lookat element of a node.
     */
    private static final String LOOKAT_ELEMENT = "lookat";

    /**
     * Name of the {@code input} element or attribute.
     */
    private static final String INPUT = "input";

    /**
     * Name of the {@code p} element or attribute.
     */
    private static final String P = "p";

    /**
     * Name of the attribute of an identifier.
     */
    private static final String ID = "id";

    /**
     * Name of the attribute of a scoped identifier.
     */
    private static final String SID = "sid";

    /**
     * Name of the attribute of a name.
     */
    private static final String NAME = "name";

    /**
     * Name of the attribute of a URL.
     */
    private static final String URL = "url";

    /**
     * Name of the attribute of a source.
     */
    private static final String SOURCE = "source";

    /**
     * Name of the {@code VERTEX} input semantic.
     */
    private static final String VERTEX = "VERTEX";

    /**
     * Name of the {@code TEXCOORD} input semantic.
     */
    private static final String TEXCOORD = "TEXCOORD";

    /**
     * Name of the {@code COLOR} input semantic.
     */
    private static final String COLOR = "COLOR";

    /**
     * Name of the {@code NORMAL} input semantic.
     */
    private static final String NORMAL = "NORMAL";

    /**
     * Name of the {@code POSITION} input semantic.
     */
    private static final String POSITION = "POSITION";

    /**
     * Node of the instances of a static reading, which do not belong to any.
     */
    private static final int NO_NODE = -1;

    /**
     * Identity matrix in column-major order.
     */
    private static final double[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    /**
     * Structure of the document.
     */
    private final COLLADAModel model = new COLLADAModel();

    /**
     * Stager of the meshes, reused for every mesh.
     */
    private final MeshStager<String> stager;

    /**
     * True to keep what an animated reading needs.
     */
    private final boolean animationEnabled;

    /**
     * Number of joint influences of each position of a skin.
     */
    private final int influencesPerVertex;

    /**
     * Reader of the document.
     */
    private XMLStreamReader xml;

    /**
     * Helpers to read the elements of the document.
     */
    private COLLADAXml parser;

    /**
     * Parser of the sources and inputs.
     */
    private COLLADASources sourceParser;

    /**
     * Parser of the animations and clips, or null if animated reading is not enabled.
     */
    private COLLADAAnimationParser animations;

    /**
     * Number of nodes and instances visited while flattening.
     */
    private int visits;

    /**
     * Number of geometries without identifier.
     */
    private int anonymousGeometries;

    /**
     * Constructor.
     *
     * @param maxBufferedInts limit of the memory of the blocks of primitives of each mesh, in integers of 4 bytes.
     * @throws IllegalArgumentException if the limit is not positive.
     */
    public COLLADASceneReader(final long maxBufferedInts) {
        this(maxBufferedInts, false);
    }

    /**
     * Constructor.
     *
     * @param maxBufferedInts  limit of the memory of the blocks of primitives of each mesh, in integers of 4 bytes.
     * @param animationEnabled true to keep the hierarchy of the scene, with its cameras and animations, instead of
     *                         flattening it. The staged meshes are the same in both cases.
     * @throws IllegalArgumentException if the limit is not positive.
     */
    public COLLADASceneReader(final long maxBufferedInts, final boolean animationEnabled) {
        this(maxBufferedInts, animationEnabled, DataChunk.DEFAULT_INFLUENCES_PER_VERTEX);
    }

    /**
     * Constructor.
     *
     * @param maxBufferedInts     limit of the memory of the blocks of primitives of each mesh, in integers of 4 bytes.
     * @param animationEnabled    true to keep the hierarchy of the scene, as in
     *                            {@link #COLLADASceneReader(long, boolean)}.
     * @param influencesPerVertex number of joint influences of each position of a skin, at least 1. It is only used in
     *                            animated reading.
     * @throws IllegalArgumentException if the limit or the number of influences is not positive.
     */
    public COLLADASceneReader(final long maxBufferedInts, final boolean animationEnabled,
                              final int influencesPerVertex) {
        if (influencesPerVertex < DataChunk.MIN_INFLUENCES_PER_VERTEX) {
            throw new IllegalArgumentException("A vertex needs at least one influence: " + influencesPerVertex);
        }
        stager = new MeshStager<>(maxBufferedInts);
        this.animationEnabled = animationEnabled;
        this.influencesPerVertex = influencesPerVertex;
    }

    /**
     * Gets the size of a unit in meters.
     *
     * @return meters per unit, 1 if the document does not say, or before reading.
     */
    public double getMetersPerUnit() {
        return model.getMetersPerUnit();
    }

    /**
     * Gets the up axis.
     *
     * @return {@code 'X'}, {@code 'Y'} or {@code 'Z'}; {@code 'Y'} if the document does not say, or before reading.
     */
    public char getUpAxis() {
        return model.getUpAxis();
    }

    /**
     * Reads a document.
     *
     * @param in stream of the document. Its encoding is detected (UTF-8, UTF-16 and others declared by the document).
     *           It is not closed.
     * @return scene with the staged meshes, which the caller must close. In an animated reading it also has the
     * hierarchy, to whose nodes its instances refer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid XML, is not COLLADA, has a DOCTYPE, refers to
     *                               something that does not exist, has a cycle or exceeds a limit, or if, in an animated
     *                               reading, a camera or an animation is not valid or cannot be represented.
     */
    public StagedScene read(final InputStream in) throws IOException, GeometryDataException {
        final var scene = new StagedScene();
        try {
            xml = XmlReaders.newReader(in);
            parser = new COLLADAXml(xml);
            sourceParser = new COLLADASources(xml, parser);
            animations = animationEnabled ? new COLLADAAnimationParser(xml, parser) : null;
            parseDocument();
            if (animationEnabled) {
                stageHierarchy(scene);
            } else {
                flatten(scene);
            }
            return scene;
        } catch (final XMLStreamException e) {
            abort(scene);
            throw new GeometryDataException("Invalid XML: " + e.getMessage(), e);
        } catch (final UncheckedIOException e) {
            abort(scene);
            throw e.getCause();
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            abort(scene);
            throw e;
        } finally {
            stager.close();
            closeXml();
        }
    }

    /**
     * Gets the structure of the document, without its arrays.
     *
     * @return model, which is empty before reading.
     */
    COLLADAModel getModel() {
        return model;
    }

    /**
     * Reads the whole document into the model.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void parseDocument() throws XMLStreamException, IOException, GeometryDataException {
        var found = false;
        while (!found && xml.hasNext()) {
            found = xml.next() == XMLStreamConstants.START_ELEMENT;
        }
        if (!found || !"COLLADA".equals(xml.getLocalName())) {
            throw new GeometryDataException("The document is not COLLADA");
        }
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case "asset" -> readAsset();
                case "scene" -> readScene();
                case "library_effects" -> readLibrary("effect", this::readEffect);
                case "library_materials" -> readLibrary(MATERIAL, this::readMaterial);
                case "library_images" -> readLibrary("image", this::readImage);
                case "library_controllers" -> readLibrary("controller", this::readController);
                case "library_geometries" -> readLibrary(GEOMETRY, this::readGeometry);
                case "library_cameras" -> readCameras();
                case "library_animations" -> readAnimations();
                case "library_animation_clips" -> readClips();
                case "library_nodes" -> readLibrary(NODE, () -> readNode(0));
                case "library_visual_scenes" -> readLibrary("visual_scene", this::readVisualScene);
                default -> parser.skip();
            }
        }
    }

    /**
     * Reads the children of a library.
     *
     * @param child   name of the elements of the library.
     * @param handler reads one of them, from its start to its end.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readLibrary(final String child, final Handler handler)
            throws XMLStreamException, IOException, GeometryDataException {
        while (parser.nextChild()) {
            if (child.equals(xml.getLocalName())) {
                handler.read();
            } else {
                parser.skip();
            }
        }
    }

    /**
     * Reads the library of cameras, only when animated reading is enabled: a static reading does not use them, so
     * that a wrong camera does not make it fail.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a number of a camera is malformed.
     */
    private void readCameras() throws XMLStreamException, IOException, GeometryDataException {
        if (animationEnabled) {
            readLibrary("camera", this::readCamera);
        } else {
            parser.skip();
        }
    }

    /**
     * Reads a library of animations, only when animated reading is enabled: a static reading does not parse it.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the library is not valid.
     */
    private void readAnimations() throws XMLStreamException, GeometryDataException {
        if (animationEnabled) {
            animations.readAnimations();
        } else {
            parser.skip();
        }
    }

    /**
     * Reads a library of animation clips, only when animated reading is enabled: a static reading does not parse it.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the library is not valid.
     */
    private void readClips() throws XMLStreamException, GeometryDataException {
        if (animationEnabled) {
            animations.readClips();
        } else {
            parser.skip();
        }
    }

    /**
     * Reads a camera: the first projection of the common technique of its optics, which is the same in COLLADA 1.4
     * and 1.5. A camera without identifier or without projection is not kept.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if a number is malformed.
     */
    private void readCamera() throws XMLStreamException, GeometryDataException {
        final var id = xml.getAttributeValue(null, ID);
        final var name = xml.getAttributeValue(null, NAME);
        Camera camera = null;
        while (parser.nextChild()) {
            if (!"optics".equals(xml.getLocalName())) {
                parser.skip();
                continue;
            }
            while (parser.nextChild()) {
                if (!TECHNIQUE_COMMON.equals(xml.getLocalName())) {
                    parser.skip();
                    continue;
                }
                while (parser.nextChild()) {
                    final var type = switch (xml.getLocalName()) {
                        case "perspective" -> CameraType.PERSPECTIVE;
                        case "orthographic" -> CameraType.ORTHOGRAPHIC;
                        default -> null;
                    };
                    if (type == null || camera != null) {
                        parser.skip();
                    } else {
                        camera = new Camera(name, type, readProjection());
                    }
                }
            }
        }
        if (id != null && camera != null) {
            model.getCameras().put(id, camera);
        }
    }

    /**
     * Reads the values of the projection of a camera.
     *
     * @return values by the name of their element.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if a number is malformed.
     */
    private Map<String, CameraValue> readProjection() throws XMLStreamException, GeometryDataException {
        final var values = new HashMap<String, CameraValue>();
        while (parser.nextChild()) {
            final var element = xml.getLocalName();
            switch (element) {
                case Camera.XFOV, Camera.YFOV, Camera.XMAG, Camera.YMAG, Camera.ASPECT_RATIO, Camera.ZNEAR,
                     Camera.ZFAR -> {
                    final var sid = xml.getAttributeValue(null, SID);
                    values.put(element, new CameraValue(parser.readNumbers(1, 1)[0], sid));
                }
                default -> parser.skip();
            }
        }
        return values;
    }

    /**
     * Reads the units and the up axis.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readAsset() throws XMLStreamException, GeometryDataException {
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case "unit" -> {
                    final var meter = xml.getAttributeValue(null, "meter");
                    if (meter != null) {
                        model.setMetersPerUnit(COLLADAXml.parseDouble(meter));
                    }
                    parser.skip();
                }
                case "up_axis" -> {
                    final var text = parser.readString().trim();
                    if (!text.isEmpty()) {
                        model.setUpAxis(Character.toUpperCase(text.charAt(0)));
                    }
                }
                default -> parser.skip();
            }
        }
    }

    /**
     * Reads the {@code scene} element.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readScene() throws XMLStreamException, GeometryDataException {
        while (parser.nextChild()) {
            if ("instance_visual_scene".equals(xml.getLocalName())) {
                model.setSceneId(COLLADAXml.reference(xml.getAttributeValue(null, URL)));
            }
            parser.skip();
        }
    }

    /**
     * Reads a visual scene.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readVisualScene() throws XMLStreamException, IOException, GeometryDataException {
        final var id = xml.getAttributeValue(null, ID);
        final var roots = new ArrayList<Node>();
        while (parser.nextChild()) {
            if (NODE.equals(xml.getLocalName())) {
                roots.add(readNode(0));
            } else {
                parser.skip();
            }
        }
        if (id != null) {
            model.getVisualScenes().put(id, roots);
        }
    }

    /**
     * Reads an effect: its parameters and the shading properties of its common profile.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readEffect() throws XMLStreamException, IOException, GeometryDataException {
        final var id = xml.getAttributeValue(null, ID);
        final var effect = new EffectBuilder();
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case NEW_PARAM -> readParam(effect.params);
                case "profile_COMMON" -> readProfile(effect);
                default -> parser.skip();
            }
        }
        if (id != null) {
            model.getEffects().put(id, new Effect(effect.properties, effect.params, effect.opaque));
        }
    }

    /**
     * Reads the common profile of an effect.
     *
     * @param effect effect being read.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readProfile(final EffectBuilder effect) throws XMLStreamException, GeometryDataException {
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case NEW_PARAM -> readParam(effect.params);
                case "technique" -> {
                    if (effect.shaded) {
                        parser.skip();
                    } else {
                        readTechnique(effect);
                    }
                }
                default -> parser.skip();
            }
        }
    }

    /**
     * Reads a technique, which has the shading model.
     *
     * @param effect effect being read.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readTechnique(final EffectBuilder effect) throws XMLStreamException, GeometryDataException {
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case "phong", "blinn", "lambert", "constant" -> {
                    effect.shaded = true;
                    readShading(effect);
                }
                case NEW_PARAM -> readParam(effect.params);
                default -> parser.skip();
            }
        }
    }

    /**
     * Reads the properties of a shading model.
     *
     * @param effect effect being read.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readShading(final EffectBuilder effect) throws XMLStreamException, GeometryDataException {
        while (parser.nextChild()) {
            final var name = xml.getLocalName();
            switch (name) {
                case COLLADAModel.AMBIENT, COLLADAModel.DIFFUSE, COLLADAModel.SPECULAR, COLLADAModel.EMISSION,
                     COLLADAModel.TRANSPARENT, COLLADAModel.SHININESS, COLLADAModel.TRANSPARENCY -> {
                    if (COLLADAModel.TRANSPARENT.equals(name)) {
                        effect.opaque = xml.getAttributeValue(null, "opaque");
                    }
                    effect.properties.put(name, readProperty());
                }
                default -> parser.skip();
            }
        }
    }

    /**
     * Reads the value of a shading property.
     *
     * @return property.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private Property readProperty() throws XMLStreamException, GeometryDataException {
        float[] value = null;
        String texture = null;
        String param = null;
        String sid = null;
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case "color" -> {
                    sid = xml.getAttributeValue(null, SID);
                    value = toFloats(parser.readNumbers(VECTOR_VALUES, RGBA));
                }
                case FLOAT -> {
                    sid = xml.getAttributeValue(null, SID);
                    value = toFloats(parser.readNumbers(1, 1));
                }
                case TEXTURE -> {
                    texture = xml.getAttributeValue(null, TEXTURE);
                    parser.skip();
                }
                case PARAM -> {
                    param = xml.getAttributeValue(null, REF);
                    parser.skip();
                }
                default -> parser.skip();
            }
        }
        return new Property(value, texture, param, sid);
    }

    /**
     * Reads a parameter of an effect.
     *
     * @param params parameters, by name.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readParam(final Map<String, Param> params) throws XMLStreamException, GeometryDataException {
        final var sid = xml.getAttributeValue(null, SID);
        float[] value = null;
        String surface = null;
        String sampler = null;
        String instanceImage = null;
        while (parser.nextChild()) {
            final var name = xml.getLocalName();
            if (FLOAT.equals(name) || "float2".equals(name) || "float3".equals(name) || "float4".equals(name)) {
                value = toFloats(parser.readNumbers(1, RGBA));
            } else if ("surface".equals(name)) {
                while (parser.nextChild()) {
                    if (INIT_FROM.equals(xml.getLocalName())) {
                        surface = parser.readString().trim();
                    } else {
                        parser.skip();
                    }
                }
            } else if ("sampler2D".equals(name)) {
                while (parser.nextChild()) {
                    final var child = xml.getLocalName();
                    if (SOURCE.equals(child)) {
                        sampler = parser.readString().trim();
                    } else if ("instance_image".equals(child)) {
                        instanceImage = COLLADAXml.reference(xml.getAttributeValue(null, URL));
                        parser.skip();
                    } else {
                        parser.skip();
                    }
                }
            } else {
                parser.skip();
            }
        }
        if (sid != null) {
            params.put(sid, new Param(value, surface, sampler, instanceImage));
        }
    }

    /**
     * Reads a material.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readMaterial() throws XMLStreamException, GeometryDataException {
        final var id = xml.getAttributeValue(null, ID);
        String effect = null;
        while (parser.nextChild()) {
            if ("instance_effect".equals(xml.getLocalName())) {
                effect = COLLADAXml.reference(xml.getAttributeValue(null, URL));
            }
            parser.skip();
        }
        if (id != null && effect != null) {
            model.getMaterialEffects().put(id, effect);
        }
    }

    /**
     * Reads an image.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readImage() throws XMLStreamException, GeometryDataException {
        final var id = xml.getAttributeValue(null, ID);
        String path = null;
        while (parser.nextChild()) {
            if (INIT_FROM.equals(xml.getLocalName())) {
                path = readInitFrom();
            } else {
                parser.skip();
            }
        }
        if (id != null && path != null && !path.isEmpty()) {
            model.getImages().put(id, path);
        }
    }

    /**
     * Reads {@code init_from} of an image, whose text is the path (COLLADA 1.4) or the text of its {@code ref}
     * child (1.5).
     *
     * @return path.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the text is too long.
     */
    private String readInitFrom() throws XMLStreamException, GeometryDataException {
        final var result = new StringBuilder();
        while (xml.hasNext()) {
            final var event = xml.next();
            if (event == XMLStreamConstants.END_ELEMENT) {
                break;
            }
            if (event == XMLStreamConstants.START_ELEMENT) {
                if (REF.equals(xml.getLocalName())) {
                    result.append(parser.readString());
                } else {
                    parser.skip();
                }
            } else if (COLLADAXml.isText(event)) {
                parser.appendText(result);
            }
        }
        return result.toString().trim();
    }

    /**
     * Reads a controller.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readController() throws XMLStreamException, IOException, GeometryDataException {
        final var id = xml.getAttributeValue(null, ID);
        final var controllerName = xml.getAttributeValue(null, NAME);
        while (parser.nextChild()) {
            final var name = xml.getLocalName();
            if (SKIN.equals(name) || "morph".equals(name)) {
                final var controller = readDeformer(id, controllerName, SKIN.equals(name));
                if (id != null) {
                    final var previous = model.getControllers().put(id, controller);
                    if (previous != null) {
                        previous.close();
                    }
                }
            } else {
                parser.skip();
            }
        }
    }

    /**
     * Reads the {@code skin} or {@code morph} of a controller. Only its source and bind shape are read unless animated
     * reading is enabled and the controller can be referenced.
     *
     * @param id   identifier of the controller, or null.
     * @param name name of the controller, or null.
     * @param skin true for a {@code skin}, false for a {@code morph}.
     * @return controller.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the controller cannot be interpreted.
     */
    private Controller readDeformer(final String id, final String name, final boolean skin)
            throws XMLStreamException, IOException, GeometryDataException {
        final var source = COLLADAXml.reference(xml.getAttributeValue(null, SOURCE));
        final var method = xml.getAttributeValue(null, "method");
        final var deforms = animationEnabled && id != null;
        try (var data = deforms
                ? new COLLADAControllerParser(xml, parser, sourceParser, influencesPerVertex) : null) {
            double[] bindShape = null;
            while (parser.nextChild()) {
                if ("bind_shape_matrix".equals(xml.getLocalName())) {
                    bindShape = fromRows(parser.readNumbers(MATRIX_VALUES, MATRIX_VALUES));
                } else if (data != null) {
                    data.readChild();
                } else {
                    parser.skip();
                }
            }
            if (data == null) {
                return new Controller(source, bindShape);
            }
            return skin ? new Controller(source, bindShape, data.skin(), null, name)
                    : new Controller(source, bindShape, null, data.morph(id, method, model), name);
        } catch (final GeometryDataException e) {
            if (!deforms) {
                throw e;
            }
            throw new GeometryDataException(THE_CONTROLLER + id + ": " + e.getMessage(), e);
        }
    }

    /**
     * Reads a node, with its transformations, instances and child nodes.
     *
     * @param depth depth of the node.
     * @return node, which is also stored in the model if it has an identifier.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the nodes are nested too deep or the document cannot be interpreted.
     */
    private Node readNode(final int depth) throws XMLStreamException, IOException, GeometryDataException {
        if (depth > MAX_NODE_DEPTH) {
            throw tooDeep();
        }
        final var id = xml.getAttributeValue(null, ID);
        final var name = xml.getAttributeValue(null, NAME);
        final var scopedId = xml.getAttributeValue(null, SID);
        var matrix = IDENTITY;
        final var operations = new ArrayList<TransformOperation>();
        final var nullRotations = new HashMap<Integer, double[]>();
        final var instances = new ArrayList<NodeInstance>();
        final var cameras = new ArrayList<String>();
        final var children = new ArrayList<Node>();
        while (parser.nextChild()) {
            final var element = xml.getLocalName();
            switch (element) {
                case MATRIX_ELEMENT, TRANSLATE_ELEMENT, ROTATE_ELEMENT, SCALE_ELEMENT, SKEW_ELEMENT, LOOKAT_ELEMENT -> {
                    final var sid = xml.getAttributeValue(null, SID);
                    final var count = valueCount(element);
                    final var values = parser.readNumbers(count, count);
                    final var local = localMatrix(element, values);
                    matrix = GLTFScene.multiply(matrix, local);
                    if (animationEnabled) {
                        if (ROTATE_ELEMENT.equals(element) && !hasAxis(values)) {
                            nullRotations.put(operations.size(), values);
                        }
                        operations.add(operation(element, sid, values, local));
                    }
                }
                case NODE -> children.add(readNode(depth + 1));
                case "instance_geometry" -> instances.add(readInstance(InstanceKind.GEOMETRY));
                case "instance_controller" -> instances.add(readInstance(InstanceKind.CONTROLLER));
                case "instance_node" -> instances.add(readInstance(InstanceKind.NODE));
                case "instance_camera" -> readCameraInstance(cameras);
                default -> parser.skip();
            }
        }
        final var node = new Node(id, name, matrix, operations, nullRotations, instances, cameras, children,
                scopedId);
        if (id != null) {
            model.getNodes().put(id, node);
        }
        return node;
    }

    /**
     * Reads the instance of a camera in a node. It is only kept when animated reading is enabled, and one that does
     * not refer to a camera of this document is ignored, as in a static reading.
     *
     * @param cameras identifiers of the cameras of the node.
     * @throws XMLStreamException if the XML is not valid.
     */
    private void readCameraInstance(final List<String> cameras) throws XMLStreamException {
        final var url = xml.getAttributeValue(null, URL);
        if (animationEnabled && url != null && url.trim().startsWith("#")) {
            cameras.add(url.trim().substring(1));
        }
        parser.skip();
    }

    /**
     * Reads an instance of a geometry, controller or node.
     *
     * @param kind kind of the instance.
     * @return instance.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private NodeInstance readInstance(final InstanceKind kind) throws XMLStreamException, GeometryDataException {
        final var target = COLLADAXml.reference(xml.getAttributeValue(null, URL));
        if (target == null) {
            throw new GeometryDataException("An instance has no url");
        }
        final var bindings = new HashMap<String, String>();
        final var skeletons = new ArrayList<String>();
        while (parser.nextChild()) {
            if ("bind_material".equals(xml.getLocalName())) {
                readBindMaterial(bindings);
            } else if (animationEnabled && kind == InstanceKind.CONTROLLER
                    && "skeleton".equals(xml.getLocalName())) {
                final var skeleton = COLLADAXml.reference(parser.readString());
                if (skeleton != null) {
                    skeletons.add(skeleton);
                }
            } else {
                parser.skip();
            }
        }
        return new NodeInstance(kind, target, bindings, skeletons);
    }

    /**
     * Reads the bindings of materials of an instance.
     *
     * @param bindings identifiers of the materials by symbol.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readBindMaterial(final Map<String, String> bindings) throws XMLStreamException, GeometryDataException {
        while (parser.nextChild()) {
            if (TECHNIQUE_COMMON.equals(xml.getLocalName())) {
                while (parser.nextChild()) {
                    if ("instance_material".equals(xml.getLocalName())) {
                        final var symbol = xml.getAttributeValue(null, "symbol");
                        final var target = COLLADAXml.reference(xml.getAttributeValue(null, "target"));
                        if (symbol != null && target != null) {
                            bindings.put(symbol, target);
                        }
                    }
                    parser.skip();
                }
            } else {
                parser.skip();
            }
        }
    }

    /**
     * Reads a geometry. Its mesh is staged and added to the model.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be interpreted.
     */
    private void readGeometry() throws XMLStreamException, IOException, GeometryDataException {
        final var id = xml.getAttributeValue(null, ID);
        final var attribute = xml.getAttributeValue(null, NAME);
        final var meshes = new ArrayList<StagedMesh<String>>();
        final var key = id != null ? id : "\u0000" + anonymousGeometries++;
        final var name = attribute != null ? attribute : id;
        model.getGeometries().put(key, new Geometry(name, meshes));
        StagedMesh<String> positions = null;
        while (parser.nextChild()) {
            if ("mesh".equals(xml.getLocalName())) {
                try (var context = new MeshContext(meshes)) {
                    context.read();
                    if (positions == null && context.positions != null) {
                        positions = context.positions;
                        model.getGeometries().put(key, new Geometry(name, meshes, positions));
                    } else if (context.positions != null && !meshes.contains(context.positions)) {
                        context.positions.close();
                    }
                }
            } else {
                parser.skip();
            }
        }
    }

    /**
     * Flattens the scene graph into a staged scene.
     *
     * @param scene scene to be filled.
     * @throws GeometryDataException if a reference does not exist, there is a cycle, or a limit is exceeded.
     * @throws IOException           if an I/O error occurs.
     */
    private void flatten(final StagedScene scene) throws GeometryDataException, IOException {
        final var builder = new COLLADAMaterialBuilder(model);
        final var used = new IdentityHashMap<StagedMesh<String>, Boolean>();
        visits = 0;
        final var sceneId = model.getSceneId();
        if (sceneId == null) {
            final var flattening = new Flattening(scene, builder, used);
            for (final var geometry : model.getGeometries().values()) {
                addGeometry(flattening, geometry, null, null, Map.of(), NO_NODE, null);
            }
        } else {
            final var roots = model.getVisualScenes().get(sceneId);
            if (roots == null) {
                throw missing("visual scene", sceneId);
            }
            for (final var root : roots) {
                visit(new Flattening(scene, builder, used), root, IDENTITY, 0, new HashSet<>());
            }
        }
        closeUnused(used, Set.of());
    }

    /**
     * Builds the hierarchy of the scene, with its cameras, materials and animations, and stages the instances of its
     * geometries with their nodes.
     *
     * @param scene scene to be filled.
     * @throws GeometryDataException if a reference does not exist, there is a cycle, a limit is exceeded, or a camera
     *                               or an animation is not valid.
     * @throws IOException           if an I/O error occurs.
     */
    private void stageHierarchy(final StagedScene scene) throws GeometryDataException, IOException {
        final var builder = new COLLADAMaterialBuilder(model);
        final var used = new IdentityHashMap<StagedMesh<String>, Boolean>();
        final var hierarchy = COLLADAHierarchy.build(model, builder);
        COLLADAAnimationBuilder.build(animations, model, hierarchy);
        // the instances refer to the nodes, so the scene is set before the chunks are built
        scene.setScene(hierarchy.getSceneBuilder().build());
        final var flattening = new Flattening(scene, builder, used);
        final var deformers = new Deformers(scene, used);
        for (final var placement : hierarchy.getPlacements()) {
            addGeometry(flattening, placement.geometry(), placement.bindShape(), placement.name(),
                    placement.bindings(), placement.node(), deformers.deformationOf(placement));
        }
        closeUnused(used, deformers.influences);
    }

    /**
     * Deletes the temporary files of the meshes that are not part of the scene, and those of the positions kept apart
     * and of the influences of the skins, which no instance uses.
     *
     * @param used       meshes that are part of the scene.
     * @param influences influences of the skins that are part of the scene.
     * @throws IOException if an I/O error occurs.
     */
    private void closeUnused(final Map<StagedMesh<String>, Boolean> used, final Set<Influences> influences)
            throws IOException {
        for (final var geometry : model.getGeometries().values()) {
            for (final var mesh : geometry.meshes()) {
                if (!used.containsKey(mesh)) {
                    mesh.close();
                }
            }
            final var positions = geometry.positions();
            if (positions != null && !used.containsKey(positions)) {
                positions.close();
            }
        }
        for (final var controller : model.getControllers().values()) {
            if (controller.skin() == null || !influences.contains(controller.skin().influences())) {
                controller.close();
            }
        }
    }

    /**
     * Visits a node and what it contains.
     *
     * @param flattening state of the flattening.
     * @param node       node.
     * @param parent     matrix of the parent node, in column-major order.
     * @param depth      depth of the node.
     * @param path       identifiers of the nodes that are being visited, to find cycles.
     * @throws GeometryDataException if a reference does not exist, there is a cycle, or a limit is exceeded.
     * @throws IOException           if an I/O error occurs.
     */
    private void visit(final Flattening flattening, final Node node, final double[] parent, final int depth,
                       final Set<String> path) throws GeometryDataException, IOException {
        if (depth > MAX_NODE_DEPTH) {
            throw tooDeep();
        }
        countVisit();
        if (node.id() != null && !path.add(node.id())) {
            throw new GeometryDataException("The node " + node.id() + " contains itself");
        }
        final var world = GLTFScene.multiply(parent, node.matrix());
        for (final var instance : node.instances()) {
            switch (instance.kind()) {
                case GEOMETRY -> {
                    countVisit();
                    final var geometry = model.getGeometries().get(instance.target());
                    if (geometry == null) {
                        throw missing(GEOMETRY, instance.target());
                    }
                    addGeometry(flattening, geometry, world, node.name(), instance.bindings(), NO_NODE, null);
                }
                case CONTROLLER -> {
                    countVisit();
                    addController(flattening, instance, world, node.name());
                }
                case NODE -> {
                    final var target = model.getNodes().get(instance.target());
                    if (target == null) {
                        throw missing(NODE, instance.target());
                    }
                    visit(flattening, target, world, depth + 1, path);
                }
                default -> throw new IllegalStateException();
            }
        }
        for (final var child : node.children()) {
            visit(flattening, child, world, depth + 1, path);
        }
        if (node.id() != null) {
            path.remove(node.id());
        }
    }

    /**
     * Adds the geometry of an instance of a controller, with its bind shape.
     *
     * @param flattening state of the flattening.
     * @param instance   instance of the controller.
     * @param world      matrix of the node.
     * @param nodeName   name of the node.
     * @throws GeometryDataException if a reference does not exist or there is a cycle of controllers.
     * @throws IOException           if an I/O error occurs.
     */
    private void addController(final Flattening flattening, final NodeInstance instance, final double[] world,
                               final String nodeName) throws GeometryDataException, IOException {
        var matrix = world;
        var id = instance.target();
        final var seen = new HashSet<String>();
        var controller = model.getControllers().get(id);
        while (controller != null) {
            if (!seen.add(id)) {
                throw new GeometryDataException(THE_CONTROLLER + id + " refers to itself");
            }
            if (controller.bindShape() != null) {
                matrix = GLTFScene.multiply(matrix, controller.bindShape());
            }
            id = controller.source();
            controller = model.getControllers().get(id);
        }
        final var geometry = model.getGeometries().get(id);
        if (geometry == null) {
            throw missing(GEOMETRY, id);
        }
        addGeometry(flattening, geometry, matrix, nodeName, instance.bindings(), NO_NODE, null);
    }

    /**
     * Adds the meshes of an instance of a geometry to the scene.
     *
     * @param flattening scene being filled.
     * @param geometry   geometry.
     * @param transform  matrix that is applied to the data, or null.
     * @param nodeName   name of the node, or null.
     * @param bindings   identifiers of the materials by symbol.
     * @param node       index of the node of the instance in the hierarchy, or -1 if it has none.
     * @param deformation what deforms the instance, or null.
     */
    private static void addGeometry(final Flattening flattening, final Geometry geometry, final double[] transform,
                                    final String nodeName, final Map<String, String> bindings, final int node,
                                    final StagedDeformation deformation) {
        final var resolved = new HashMap<String, Material>();
        for (final var binding : bindings.entrySet()) {
            final var material = flattening.builder.build(binding.getValue());
            if (material != null) {
                resolved.put(binding.getKey(), material);
                if (material.getDiffuseTextureMap() != null) {
                    flattening.scene.addTextureMaterial(material);
                }
            }
        }
        final var name = nodeName != null ? nodeName : geometry.name();
        for (final var mesh : geometry.meshes()) {
            flattening.scene.add(mesh, transform, name, resolved::get, node, deformation);
            flattening.used.put(mesh, Boolean.TRUE);
        }
    }

    /**
     * Counts a visited node or instance.
     *
     * @throws GeometryDataException if there are too many.
     */
    private void countVisit() throws GeometryDataException {
        if (++visits > MAX_INSTANCES) {
            throw new GeometryDataException("There are more than " + MAX_INSTANCES + " nodes and instances");
        }
    }

    /**
     * Deletes the temporary files of a document that could not be read.
     *
     * @param scene scene that was being filled.
     */
    private void abort(final StagedScene scene) {
        scene.close();
        model.closeGeometries();
        model.closeControllers();
    }

    /**
     * Closes the reader of the document.
     */
    private void closeXml() {
        if (xml != null) {
            try {
                xml.close();
            } catch (final XMLStreamException ignored) {
                // nothing can be done
            }
        }
    }

    /**
     * Converts numbers to floats.
     *
     * @param values values.
     * @return floats.
     */
    private static float[] toFloats(final double[] values) {
        final var result = new float[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = (float) values[i];
        }
        return result;
    }

    /**
     * Converts a matrix of 16 values by rows to column-major order.
     *
     * @param rows values by rows.
     * @return values by columns.
     */
    private static double[] fromRows(final double[] rows) {
        final var result = new double[MATRIX_VALUES];
        for (var row = 0; row < MATRIX_SIZE; row++) {
            for (var column = 0; column < MATRIX_SIZE; column++) {
                result[column * MATRIX_SIZE + row] = rows[row * MATRIX_SIZE + column];
            }
        }
        return result;
    }

    /**
     * Creates a translation.
     * <p>
     * It is written here instead of using {@code ProjectiveTransformation3D} (irurueta-geometry) because matrices are
     * composed as column-major {@code double[]} with {@link GLTFScene#multiply}, and setting three elements avoids
     * building a transformation and copying its matrix out.
     *
     * @param v x, y and z.
     * @return matrix in column-major order.
     */
    private static double[] translation(final double[] v) {
        final var result = IDENTITY.clone();
        result[MATRIX_SIZE * VECTOR_VALUES] = v[0];
        result[MATRIX_SIZE * VECTOR_VALUES + 1] = v[1];
        result[MATRIX_SIZE * VECTOR_VALUES + 2] = v[2];
        return result;
    }

    /**
     * Creates a scale.
     * <p>
     * It is written here instead of using {@code ProjectiveTransformation3D} (irurueta-geometry) for the same reason
     * as {@link #translation(double[])}; a different factor per axis would also need {@code AffineParameters3D}.
     *
     * @param v x, y and z factors.
     * @return matrix in column-major order.
     */
    private static double[] scale(final double[] v) {
        final var result = IDENTITY.clone();
        result[0] = v[0];
        result[MATRIX_SIZE + 1] = v[1];
        result[2 * MATRIX_SIZE + 2] = v[2];
        return result;
    }

    /**
     * Creates a rotation.
     *
     * @param v x, y and z of the axis, and angle in degrees.
     * @return matrix in column-major order. It is the identity if the axis is null.
     */
    private static double[] rotation(final double[] v) {
        final var length = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (length == 0.0) {
            return IDENTITY.clone();
        }
        final var axis = new double[]{v[0] / length, v[1] / length, v[2] / length};
        return new Quaternion(axis, Math.toRadians(v[VECTOR_VALUES])).asHomogeneousMatrix().toArray(true);
    }

    /**
     * Creates a skew: a shear along an axis proportional to the distance along another one.
     *
     * @param v angle in degrees, axis of rotation and axis of translation.
     * @return matrix in column-major order. It is the identity if an axis is null.
     */
    private static double[] skew(final double[] v) {
        final var rotate = normalize(v[1], v[2], v[VECTOR_VALUES]);
        final var translate = normalize(v[ROTATE_VALUES], v[ROTATE_VALUES + 1], v[ROTATE_VALUES + 2]);
        if (rotate == null || translate == null) {
            return IDENTITY.clone();
        }
        final var factor = Math.tan(Math.toRadians(v[0]));
        final var rows = IDENTITY.clone();
        for (var row = 0; row < VECTOR_VALUES; row++) {
            for (var column = 0; column < VECTOR_VALUES; column++) {
                rows[row * MATRIX_SIZE + column] += factor * translate[row] * rotate[column];
            }
        }
        return fromRows(rows);
    }

    /**
     * Gets the number of values of a transformation element.
     *
     * @param element name of the element.
     * @return number of values.
     */
    private static int valueCount(final String element) {
        return switch (element) {
            case MATRIX_ELEMENT -> MATRIX_VALUES;
            case ROTATE_ELEMENT -> ROTATE_VALUES;
            case SKEW_ELEMENT -> SKEW_VALUES;
            case LOOKAT_ELEMENT -> LOOKAT_VALUES;
            default -> VECTOR_VALUES;
        };
    }

    /**
     * Computes the matrix of a transformation element.
     *
     * @param element name of the element.
     * @param values  values of the element.
     * @return matrix in column-major order.
     */
    private static double[] localMatrix(final String element, final double[] values) {
        return switch (element) {
            case MATRIX_ELEMENT -> fromRows(values);
            case TRANSLATE_ELEMENT -> translation(values);
            case ROTATE_ELEMENT -> rotation(values);
            case SCALE_ELEMENT -> scale(values);
            case SKEW_ELEMENT -> skew(values);
            default -> lookAt(values);
        };
    }

    /**
     * Creates the operation of a transformation element, with its angles in radians.
     * <p>
     * A rotation whose axis is zero keeps its values, so that an animation of the axis rotates by its angle. One
     * whose axis is not finite, which {@link TransformOperation} rejects, is a rotation of 0 around X. A skew or a look-at with values that are not finite is the matrix of the static reading.
     *
     * @param element name of the element.
     * @param sid     scoped identifier of the element, or null.
     * @param values  values of the element.
     * @param matrix  matrix of the element in column-major order.
     * @return operation.
     */
    private static TransformOperation operation(final String element, final String sid, final double[] values,
                                                final double[] matrix) {
        return switch (element) {
            case TRANSLATE_ELEMENT -> TransformOperation.translation(sid, values[0], values[1], values[2]);
            case SCALE_ELEMENT -> TransformOperation.scale(sid, values[0], values[1], values[2]);
            case ROTATE_ELEMENT -> hasFiniteAxis(values)
                    ? TransformOperation.axisRotation(sid, values[0], values[1], values[2],
                    Math.toRadians(values[VECTOR_VALUES]))
                    : TransformOperation.axisRotation(sid, 1.0, 0.0, 0.0, 0.0);
            case SKEW_ELEMENT -> isFinite(values)
                    ? TransformOperation.skew(sid, Math.toRadians(values[0]),
                    Arrays.copyOfRange(values, 1, 1 + VECTOR_VALUES),
                    Arrays.copyOfRange(values, 1 + VECTOR_VALUES, SKEW_VALUES))
                    : TransformOperation.matrix(sid, matrix);
            case LOOKAT_ELEMENT -> isFinite(values)
                    ? lookAtOperation(sid, values) : TransformOperation.matrix(sid, matrix);
            default -> TransformOperation.matrix(sid, matrix);
        };
    }

    /**
     * Creates the operation of a {@code lookat}.
     *
     * @param sid scoped identifier, or null.
     * @param v   position of the eye, the point of interest and the up vector, all finite.
     * @return operation.
     */
    private static TransformOperation lookAtOperation(final String sid, final double[] v) {
        return TransformOperation.lookAt(sid, Arrays.copyOfRange(v, 0, VECTOR_VALUES),
                Arrays.copyOfRange(v, VECTOR_VALUES, 2 * VECTOR_VALUES),
                Arrays.copyOfRange(v, 2 * VECTOR_VALUES, LOOKAT_VALUES));
    }

    /**
     * Checks whether the axis of a {@code rotate} can be normalised.
     *
     * @param v x, y and z of the axis, and angle.
     * @return true if the length of the axis is finite and not zero.
     */
    private static boolean hasAxis(final double[] v) {
        final var length = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return length != 0.0 && Double.isFinite(length);
    }

    /**
     * Checks whether the axis of a rotation is finite. It may be zero.
     *
     * @param v x, y and z of the axis.
     * @return true if the length of the axis is finite.
     */
    private static boolean hasFiniteAxis(final double[] v) {
        return Double.isFinite(Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
    }

    /**
     * Checks whether all values are finite.
     *
     * @param values values.
     * @return true if none is infinite or NaN.
     */
    private static boolean isFinite(final double[] values) {
        return Arrays.stream(values).allMatch(Double::isFinite);
    }

    /**
     * Creates the matrix of a {@code lookat}: it places an object at the eye, looking along its -Z axis towards the
     * point of interest with +Y up, so that the inverse of the matrix is the viewing matrix.
     *
     * @param v position of the eye, the point of interest and the up vector.
     * @return matrix in column-major order. It is the identity if the vectors are degenerate or not finite.
     */
    private static double[] lookAt(final double[] v) {
        final var result = IDENTITY.clone();
        if (isFinite(v)) {
            lookAtOperation(null, v).getMatrix(result, 0);
        }
        return result;
    }

    /**
     * Normalizes a vector.
     *
     * @param x x.
     * @param y y.
     * @param z z.
     * @return unit vector, or null if its length is 0.
     */
    private static double[] normalize(final double x, final double y, final double z) {
        final var length = Math.sqrt(x * x + y * y + z * z);
        return length == 0.0 || !Double.isFinite(length) ? null : new double[]{x / length, y / length, z / length};
    }

    /**
     * Creates the error of a reference to an element that does not exist.
     *
     * @param kind kind of element.
     * @param id   identifier.
     * @return exception.
     */
    private static GeometryDataException missing(final String kind, final String id) {
        return new GeometryDataException("The " + kind + " " + id + " does not exist");
    }

    /**
     * Creates the error of nodes nested too deep.
     *
     * @return exception.
     */
    private static GeometryDataException tooDeep() {
        return new GeometryDataException("Nodes are nested deeper than " + MAX_NODE_DEPTH);
    }

    /**
     * Converts a color component from 0 to 1 to an integer from 0 to 255.
     *
     * @param value component.
     * @return integer.
     */
    private static int toByte(final float value) {
        return Math.round(Math.max(0.0f, Math.min(1.0f, value)) * MAX_COLOR);
    }

    /**
     * Reads one element of a library.
     */
    @FunctionalInterface
    private interface Handler {

        /**
         * Reads an element, from its start to its end.
         *
         * @throws XMLStreamException    if the XML is not valid.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the document cannot be interpreted.
         */
        void read() throws XMLStreamException, IOException, GeometryDataException;
    }

    /**
     * Type of a primitive element.
     */
    private enum PrimitiveKind {

        /**
         * {@code triangles}.
         */
        TRIANGLES,

        /**
         * {@code polylist}.
         */
        POLYLIST,

        /**
         * {@code polygons}.
         */
        POLYGONS,

        /**
         * {@code tristrips}.
         */
        TRISTRIPS,

        /**
         * {@code trifans}.
         */
        TRIFANS,

        /**
         * {@code lines}.
         */
        LINES,

        /**
         * {@code linestrips}.
         */
        LINESTRIPS;

        /**
         * Finds the kind of an element.
         *
         * @param name name of the element.
         * @return kind, or null if it is not a primitive.
         */
        static PrimitiveKind of(final String name) {
            return switch (name) {
                case "triangles" -> TRIANGLES;
                case "polylist" -> POLYLIST;
                case "polygons" -> POLYGONS;
                case "tristrips" -> TRISTRIPS;
                case "trifans" -> TRIFANS;
                case "lines" -> LINES;
                case "linestrips" -> LINESTRIPS;
                default -> null;
            };
        }
    }

    /**
     * State of the flattening of the scene.
     */
    private static final class Flattening {

        /**
         * Scene being filled.
         */
        private final StagedScene scene;

        /**
         * Builder of materials.
         */
        private final COLLADAMaterialBuilder builder;

        /**
         * Meshes that are part of the scene.
         */
        private final Map<StagedMesh<String>, Boolean> used;

        /**
         * Constructor.
         *
         * @param scene   scene being filled.
         * @param builder builder of materials.
         * @param used    meshes that are part of the scene.
         */
        Flattening(final StagedScene scene, final COLLADAMaterialBuilder builder,
                   final Map<StagedMesh<String>, Boolean> used) {
            this.scene = scene;
            this.builder = builder;
            this.used = used;
        }
    }

    /**
     * Effect being read.
     */
    private static final class EffectBuilder {

        /**
         * Shading properties.
         */
        private final Map<String, Property> properties = new HashMap<>();

        /**
         * Parameters.
         */
        private final Map<String, Param> params = new HashMap<>();

        /**
         * Value of {@code opaque}.
         */
        private String opaque;

        /**
         * True once a shading model has been read.
         */
        private boolean shaded;
    }

    /**
     * Builds what deforms the instances of a hierarchy, and gives the scene the files that the instances use and that
     * no instance mesh owns.
     */
    private static final class Deformers {

        /**
         * Scene being filled.
         */
        private final StagedScene scene;

        /**
         * Meshes that are part of the scene.
         */
        private final Map<StagedMesh<String>, Boolean> used;

        /**
         * Influences of the skins that are part of the scene.
         */
        private final Set<Influences> influences = new HashSet<>();

        /**
         * Targets of each morph, which its instances share.
         */
        private final Map<Morphing, List<Target>> targets = new IdentityHashMap<>();

        /**
         * Constructor.
         *
         * @param scene scene being filled.
         * @param used  meshes that are part of the scene.
         */
        private Deformers(final StagedScene scene, final Map<StagedMesh<String>, Boolean> used) {
            this.scene = scene;
            this.used = used;
        }

        /**
         * Gets what deforms an instance.
         *
         * @param placement instance.
         * @return deformation, or null if nothing deforms it.
         */
        private StagedDeformation deformationOf(final Placement placement) {
            final var skinning = placement.skinning();
            final var morphing = placement.morphing();
            if (skinning == null && morphing == null) {
                return null;
            }
            if (skinning != null && influences.add(skinning.influences())) {
                scene.own(skinning.influences().joints());
                scene.own(skinning.influences().weights());
            }
            return new StagedDeformation(skinning != null ? skinning.skin() : null,
                    skinning != null ? skinning.influences() : null,
                    morphing != null ? targets.computeIfAbsent(morphing, this::targetsOf) : null);
        }

        /**
         * Builds the targets of a morph, whose positions become part of the scene.
         *
         * @param morphing morph.
         * @return targets.
         */
        private List<Target> targetsOf(final Morphing morphing) {
            final var result = new ArrayList<Target>();
            for (var i = 0; i < morphing.targets().size(); i++) {
                final var geometry = morphing.targets().get(i);
                final var positions = geometry.positions();
                // a mesh that is not placed yet would be deleted as unused
                if (positions != null && used.put(positions, Boolean.TRUE) == null) {
                    scene.own(positions);
                }
                result.add(new Target(geometry.name(), morphing.weights()[i], geometry.stagedPositions(),
                        morphing.relative()));
            }
            return List.copyOf(result);
        }
    }

    /**
     * Arrangement of the inputs of a primitive, which defines the mesh that it goes to.
     */
    private static final class Layout {

        /**
         * Source of the positions.
         */
        private SourceData position;

        /**
         * Source of the normals, or null.
         */
        private SourceData normal;

        /**
         * Source of the texture coordinates, or null.
         */
        private SourceData texture;

        /**
         * Source of the colors, or null.
         */
        private SourceData color;

        /**
         * Slot of the normals in a corner.
         */
        private int normalSlot;

        /**
         * Slot of the texture coordinates in a corner.
         */
        private int textureSlot;

        /**
         * Slot of the colors in a corner.
         */
        private int colorSlot;

        /**
         * Number of integers of each vertex of {@code p}.
         */
        private int stride;

        /**
         * Offset in a vertex of {@code p} of each integer of a corner.
         */
        private int[] cornerOffsets;

        /**
         * Checks whether another layout goes to the same mesh.
         *
         * @param other other layout.
         * @return true if they are equivalent.
         */
        boolean matches(final Layout other) {
            return position == other.position && normal == other.normal && texture == other.texture
                    && color == other.color && normalSlot == other.normalSlot && textureSlot == other.textureSlot
                    && colorSlot == other.colorSlot && stride == other.stride
                    && Arrays.equals(cornerOffsets, other.cornerOffsets);
        }
    }

    /**
     * Reads the content of a {@code mesh} element.
     */
    private final class MeshContext implements AutoCloseable {

        /**
         * Meshes of the geometry, filled as they are finished.
         */
        private final List<StagedMesh<String>> meshes;

        /**
         * Sources of the mesh, in order.
         */
        private final List<SourceData> allSources = new ArrayList<>();

        /**
         * Sources by identifier.
         */
        private final Map<String, SourceData> sources = new HashMap<>();

        /**
         * Inputs of each {@code vertices}, by identifier.
         */
        private final Map<String, List<Input>> vertices = new HashMap<>();

        /**
         * Layout of the mesh being filled in the stager, or null.
         */
        private Layout active;

        /**
         * Inputs of the first {@code vertices}, or null.
         */
        private List<Input> firstVertices;

        /**
         * Mesh that holds the positions of the {@code vertices} element, or null. It is only set in an animated
         * reading.
         */
        private StagedMesh<String> positions;

        /**
         * Constructor.
         *
         * @param meshes list of the meshes of the geometry.
         */
        MeshContext(final List<StagedMesh<String>> meshes) {
            this.meshes = meshes;
        }

        /**
         * Deletes the staged sources.
         */
        @Override
        public void close() {
            allSources.forEach(SourceData::close);
        }

        /**
         * Reads the mesh.
         *
         * @throws XMLStreamException    if the XML is not valid.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the mesh cannot be interpreted.
         */
        void read() throws XMLStreamException, IOException, GeometryDataException {
            while (parser.nextChild()) {
                final var name = xml.getLocalName();
                final var kind = PrimitiveKind.of(name);
                if (SOURCE.equals(name)) {
                    readSource();
                } else if (VERTICES.equals(name)) {
                    readVertices();
                } else if (kind != null) {
                    new PrimitiveReader(this, kind, xml.getAttributeValue(null, MATERIAL)).read();
                } else {
                    parser.skip();
                }
            }
            finishActive();
            if (animationEnabled && positions == null) {
                stagePositions();
            }
        }

        /**
         * Finishes the mesh being filled, if any.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if an index is not valid.
         */
        void finishActive() throws IOException, GeometryDataException {
            if (active != null) {
                final var source = active.position;
                active = null;
                final var mesh = stager.endMesh();
                meshes.add(mesh);
                if (animationEnabled && positions == null && source == verticesPositions()) {
                    positions = mesh;
                }
            }
        }

        /**
         * Makes the stager fill the mesh of a layout, continuing the current one if it is the same.
         *
         * @param layout layout.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if a source cannot be read.
         */
        void activate(final Layout layout) throws IOException, GeometryDataException {
            if (active != null && active.matches(layout)) {
                return;
            }
            finishActive();
            stager.beginMesh(null, layout.cornerOffsets.length);
            active = layout;
            if (layout.normal != null) {
                stager.useNormals(layout.normalSlot);
            }
            if (layout.texture != null) {
                stager.useTextureCoordinates(layout.textureSlot);
            }
            final var colorComponents = layout.color != null && layout.color.components() >= RGBA ? RGBA : XYZ;
            if (layout.color != null) {
                stager.useColors(colorComponents, layout.colorSlot);
            }
            COLLADASources.copy(layout.position, XYZ, (v, b) -> stager.addPosition(v[b], v[b + 1], v[b + 2]));
            if (layout.normal != null) {
                COLLADASources.copy(layout.normal, XYZ, (v, b) -> stager.addNormal(v[b], v[b + 1], v[b + 2]));
            }
            if (layout.texture != null) {
                COLLADASources.copy(layout.texture, UV, (v, b) -> stager.addTextureCoordinate(v[b], v[b + 1]));
            }
            if (layout.color != null) {
                COLLADASources.copy(layout.color, colorComponents,
                        (v, b) -> stager.addColor(toByte(v[b]), toByte(v[b + 1]), toByte(v[b + 2]),
                                colorComponents == RGBA ? toByte(v[b + ALPHA]) : (int) MAX_COLOR));
            }
        }

        /**
         * Gets a source.
         *
         * @param id identifier.
         * @return source.
         * @throws GeometryDataException if it does not exist.
         */
        SourceData source(final String id) throws GeometryDataException {
            final var source = sources.get(id);
            if (source == null) {
                throw missing(SOURCE, id);
            }
            return source;
        }

        /**
         * Gets the inputs of a {@code vertices} element.
         *
         * @param id identifier.
         * @return inputs.
         * @throws GeometryDataException if it does not exist.
         */
        List<Input> verticesInputs(final String id) throws GeometryDataException {
            final var inputs = vertices.get(id);
            if (inputs == null) {
                throw missing(VERTICES, id);
            }
            return inputs;
        }

        /**
         * Reads a source and stages its array.
         *
         * @throws XMLStreamException    if the XML is not valid.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the source cannot be interpreted.
         */
        private void readSource() throws XMLStreamException, IOException, GeometryDataException {
            final var data = new SourceData(xml.getAttributeValue(null, ID));
            allSources.add(data);
            sourceParser.readSource(data);
            if (data.id() != null) {
                sources.put(data.id(), data);
            }
        }

        /**
         * Reads a {@code vertices} element.
         *
         * @throws XMLStreamException    if the XML is not valid.
         * @throws GeometryDataException if an input is not valid.
         */
        private void readVertices() throws XMLStreamException, GeometryDataException {
            final var id = xml.getAttributeValue(null, ID);
            final var inputs = new ArrayList<Input>();
            while (parser.nextChild()) {
                if (INPUT.equals(xml.getLocalName())) {
                    inputs.add(sourceParser.readInput());
                }
                parser.skip();
            }
            if (id != null) {
                vertices.put(id, inputs);
            }
            if (firstVertices == null) {
                firstVertices = inputs;
            }
        }

        /**
         * Gets the source of the positions of the first {@code vertices} element.
         *
         * @return source, or null if there is none.
         */
        private SourceData verticesPositions() {
            if (firstVertices == null) {
                return null;
            }
            return firstVertices.stream()
                    .filter(input -> POSITION.equals(input.semantic()))
                    .findFirst()
                    .map(input -> sources.get(input.source()))
                    .orElse(null);
        }

        /**
         * Stages the positions of a mesh whose primitives do not use those of its {@code vertices} element, such as a
         * mesh without primitives, in a mesh without primitives.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the positions cannot be staged.
         */
        private void stagePositions() throws IOException, GeometryDataException {
            final var source = verticesPositions();
            // positions that cannot be read only matter to a controller that uses them, which then has none
            if (source == null || !COLLADASources.hasNumbers(source, XYZ)) {
                return;
            }
            stager.beginMesh(null, 1);
            COLLADASources.copy(source, XYZ, (v, b) -> stager.addPosition(v[b], v[b + 1], v[b + 2]));
            positions = stager.endMesh();
        }
    }

    /**
     * Reads a primitive element and stages its indices.
     */
    private final class PrimitiveReader {

        /**
         * Context of the mesh.
         */
        private final MeshContext context;

        /**
         * Kind of primitive.
         */
        private final PrimitiveKind kind;

        /**
         * Symbol of the material, or null.
         */
        private final String key;

        /**
         * Inputs of the element.
         */
        private final List<Input> inputs = new ArrayList<>();

        /**
         * Layout of the element, once resolved.
         */
        private Layout layout;

        /**
         * Staged {@code vcount}, or null.
         */
        private ChunkStaging vcount;

        /**
         * Number of values of {@code vcount}.
         */
        private long vcountTotal;

        /**
         * Constructor.
         *
         * @param context context of the mesh.
         * @param kind    kind of primitive.
         * @param key     symbol of the material, or null.
         */
        PrimitiveReader(final MeshContext context, final PrimitiveKind kind, final String key) {
            this.context = context;
            this.kind = kind;
            this.key = key;
        }

        /**
         * Reads the element.
         *
         * @throws XMLStreamException    if the XML is not valid.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the element cannot be interpreted.
         */
        void read() throws XMLStreamException, IOException, GeometryDataException {
            try {
                while (parser.nextChild()) {
                    switch (xml.getLocalName()) {
                        case INPUT -> {
                            inputs.add(sourceParser.readInput());
                            parser.skip();
                        }
                        case "vcount" -> readVcount();
                        case P -> readIndices();
                        case "ph" -> readHole();
                        default -> parser.skip();
                    }
                }
            } finally {
                if (vcount != null) {
                    vcount.close();
                }
            }
        }

        /**
         * Stages {@code vcount}.
         *
         * @throws XMLStreamException    if the XML is not valid.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if a value is not valid.
         */
        private void readVcount() throws XMLStreamException, IOException, GeometryDataException {
            if (vcount != null) {
                vcount.close();
            }
            vcount = new ChunkStaging();
            vcount.begin();
            final var sink = new IndexSink(value -> {
                vcount.putInt(value);
                vcountTotal++;
            });
            vcountTotal = 0;
            parser.readText(new NumberTokenizer(sink, false));
            vcount.end();
        }

        /**
         * Reads a {@code ph}: its {@code p} is the outer polygon, and its holes are skipped.
         *
         * @throws XMLStreamException    if the XML is not valid.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the element cannot be interpreted.
         */
        private void readHole() throws XMLStreamException, IOException, GeometryDataException {
            while (parser.nextChild()) {
                if (P.equals(xml.getLocalName())) {
                    readIndices();
                } else {
                    parser.skip();
                }
            }
        }

        /**
         * Reads a {@code p}, whose indices are given to the stager as they are read.
         *
         * @throws XMLStreamException    if the XML is not valid.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the indices are not valid.
         */
        private void readIndices() throws XMLStreamException, IOException, GeometryDataException {
            if (layout == null) {
                layout = resolve();
            }
            context.activate(layout);
            final var primitives = new PrimitiveSink();
            try {
                parser.readText(new NumberTokenizer(new IndexSink(primitives), false));
                primitives.end();
            } finally {
                primitives.close();
            }
        }

        /**
         * Resolves the inputs of the element.
         *
         * @return layout.
         * @throws GeometryDataException if an input refers to something that does not exist.
         */
        private Layout resolve() throws GeometryDataException {
            Input vertex = null;
            var stride = 1;
            for (final var input : inputs) {
                stride = Math.max(stride, input.offset() + 1);
                if (vertex == null && VERTEX.equals(input.semantic())) {
                    vertex = input;
                }
            }
            if (vertex == null) {
                throw new GeometryDataException("A primitive has no VERTEX input");
            }
            final var inVertices = context.verticesInputs(vertex.source());
            final var result = new Layout();
            result.stride = stride;
            final var offsets = new ArrayList<Integer>();
            offsets.add(vertex.offset());

            final var position = find(inVertices, POSITION);
            if (position == null) {
                throw new GeometryDataException("The vertices " + vertex.source() + " have no POSITION");
            }
            result.position = context.source(position.source());
            if (result.position.components() < XYZ) {
                throw new GeometryDataException("The positions of " + position.source()
                        + " have fewer than 3 components");
            }

            final var normal = pick(NORMAL, inVertices, vertex.offset());
            if (normal != null && context.source(normal.source()).components() >= XYZ) {
                result.normal = context.source(normal.source());
                result.normalSlot = slotOf(offsets, normal.offset());
            }
            final var texture = pick(TEXCOORD, inVertices, vertex.offset());
            if (texture != null && context.source(texture.source()).components() >= UV) {
                result.texture = context.source(texture.source());
                result.textureSlot = slotOf(offsets, texture.offset());
            }
            final var color = pick(COLOR, inVertices, vertex.offset());
            if (color != null && context.source(color.source()).components() >= XYZ) {
                result.color = context.source(color.source());
                result.colorSlot = slotOf(offsets, color.offset());
            }
            result.cornerOffsets = offsets.stream().mapToInt(Integer::intValue).toArray();
            return result;
        }

        /**
         * Finds the first input of a semantic.
         *
         * @param list     inputs.
         * @param semantic semantic.
         * @return input, or null.
         */
        private static Input find(final List<Input> list, final String semantic) {
            for (final var input : list) {
                if (semantic.equals(input.semantic())) {
                    return input;
                }
            }
            return null;
        }

        /**
         * Picks the input of a semantic with the lowest set. Inputs of the primitive come before those of the
         * vertices, which are indexed as the positions.
         *
         * @param semantic     semantic.
         * @param inVertices   inputs of the vertices.
         * @param vertexOffset offset of the {@code VERTEX} input.
         * @return input, whose offset is the one that indexes it; or null.
         */
        private Input pick(final String semantic, final List<Input> inVertices, final int vertexOffset) {
            Input best = null;
            for (final var input : inputs) {
                if (semantic.equals(input.semantic()) && (best == null || input.set() < best.set())) {
                    best = input;
                }
            }
            for (final var input : inVertices) {
                if (semantic.equals(input.semantic()) && (best == null || input.set() < best.set())) {
                    best = new Input(input.semantic(), input.source(), vertexOffset, input.set());
                }
            }
            return best;
        }

        /**
         * Gets the slot of an offset, adding it if needed.
         *
         * @param offsets offsets of the slots.
         * @param offset  offset.
         * @return slot.
         */
        private static int slotOf(final List<Integer> offsets, final int offset) {
            final var index = offsets.indexOf(offset);
            if (index >= 0) {
                return index;
            }
            offsets.add(offset);
            return offsets.size() - 1;
        }

        /**
         * Assembles the vertices and corners of the indices of a {@code p}, and stages the primitives.
         */
        private final class PrimitiveSink implements IntReceiver {

            /**
             * Integers of the vertex being read.
             */
            private final int[] vertex = new int[layout.stride];

            /**
             * Integers of the corner being built.
             */
            private final int[] corner = new int[layout.cornerOffsets.length];

            /**
             * Corners of the current primitive.
             */
            private int[] corners = new int[layout.cornerOffsets.length * RGBA];

            /**
             * Previous corners of a strip or fan, and first one of a fan.
             */
            private final int[][] memory = new int[VECTOR_VALUES][layout.cornerOffsets.length];

            /**
             * Output triangle of strips and fans.
             */
            private final int[] triangle = new int[layout.cornerOffsets.length * VECTOR_VALUES];

            /**
             * Number of integers of the vertex that have been read.
             */
            private int filled;

            /**
             * Number of corners of the current primitive.
             */
            private int cornerCount;

            /**
             * Number of corners received by a strip or fan.
             */
            private int seen;

            /**
             * Size of the current polygon of a {@code polylist}, or -1 if there are no more.
             */
            private int size;

            /**
             * Index of the next value of {@code vcount}.
             */
            private long vcountIndex;

            /**
             * Window of values of {@code vcount}.
             */
            private int[] window = new int[0];

            /**
             * Index in {@link #window} of the next value.
             */
            private int windowIndex;

            /**
             * Constructor.
             *
             * @throws IOException           if the staged {@code vcount} cannot be opened.
             * @throws GeometryDataException if a {@code polylist} has no {@code vcount}.
             */
            PrimitiveSink() throws IOException, GeometryDataException {
                if (kind == PrimitiveKind.POLYLIST) {
                    if (vcount == null) {
                        throw new GeometryDataException("A polylist has no vcount");
                    }
                    vcount.openFileAccess();
                    nextSize();
                }
            }

            /**
             * Receives an integer of a vertex.
             *
             * @param value integer.
             * @throws IOException           if an I/O error occurs.
             * @throws GeometryDataException if the primitives are not valid.
             */
            @Override
            public void accept(final int value) throws IOException, GeometryDataException {
                vertex[filled++] = value;
                if (filled == vertex.length) {
                    filled = 0;
                    for (var i = 0; i < corner.length; i++) {
                        corner[i] = vertex[layout.cornerOffsets[i]];
                    }
                    addCorner();
                }
            }

            /**
             * Finishes a {@code p}.
             *
             * @throws IOException           if an I/O error occurs.
             * @throws GeometryDataException if the indices end in the middle of a primitive.
             */
            void end() throws IOException, GeometryDataException {
                if (filled != 0) {
                    throw new GeometryDataException("The indices end in the middle of a vertex");
                }
                switch (kind) {
                    case POLYGONS -> {
                        if (cornerCount >= VECTOR_VALUES) {
                            stager.addPolygon(key, corners, cornerCount);
                        }
                    }
                    case TRIANGLES, LINES -> {
                        if (cornerCount != 0) {
                            throw new GeometryDataException("The indices end in the middle of a primitive");
                        }
                    }
                    case POLYLIST -> {
                        if (cornerCount != 0 || size > 0) {
                            throw new GeometryDataException("The indices do not match vcount");
                        }
                    }
                    default -> {
                        // strips and fans can end anywhere
                    }
                }
            }

            /**
             * Releases the staged {@code vcount} file access.
             */
            void close() {
                if (vcount != null) {
                    vcount.closeFileAccess();
                }
            }

            /**
             * Handles a complete corner.
             *
             * @throws IOException           if an I/O error occurs.
             * @throws GeometryDataException if the primitives are not valid.
             */
            private void addCorner() throws IOException, GeometryDataException {
                switch (kind) {
                    case TRIANGLES -> append(VECTOR_VALUES);
                    case LINES -> append(2);
                    case POLYGONS -> appendGrowing();
                    case POLYLIST -> {
                        if (size < 0) {
                            throw new GeometryDataException("The indices have more polygons than vcount");
                        }
                        appendGrowing();
                        if (cornerCount == size) {
                            stagePolygon();
                            nextSize();
                        }
                    }
                    case TRISTRIPS -> addStripCorner();
                    case TRIFANS -> addFanCorner();
                    case LINESTRIPS -> {
                        if (seen > 0) {
                            System.arraycopy(memory[0], 0, triangle, 0, corner.length);
                            System.arraycopy(corner, 0, triangle, corner.length, corner.length);
                            stager.addLine(key, triangle);
                        }
                        System.arraycopy(corner, 0, memory[0], 0, corner.length);
                        seen++;
                    }
                    default -> throw new IllegalStateException();
                }
            }

            /**
             * Appends a corner to a primitive of a known number of corners, and stages it when it is complete.
             *
             * @param total number of corners of the primitive.
             * @throws IOException if an I/O error occurs.
             */
            private void append(final int total) throws IOException {
                System.arraycopy(corner, 0, corners, cornerCount * corner.length, corner.length);
                cornerCount++;
                if (cornerCount == total) {
                    if (total == 2) {
                        stager.addLine(key, corners);
                    } else {
                        stager.addPolygon(key, corners, total);
                    }
                    cornerCount = 0;
                }
            }

            /**
             * Appends a corner to a polygon of any number of corners.
             *
             * @throws GeometryDataException if the polygon is too large.
             */
            private void appendGrowing() throws GeometryDataException {
                final var needed = (long) (cornerCount + 1) * corner.length;
                if (needed > corners.length) {
                    if (needed > Integer.MAX_VALUE / 2) {
                        throw new GeometryDataException("A polygon has too many corners");
                    }
                    corners = Arrays.copyOf(corners, (int) Math.max(needed, 2L * corners.length));
                }
                System.arraycopy(corner, 0, corners, cornerCount * corner.length, corner.length);
                cornerCount++;
            }

            /**
             * Stages the polygon of a {@code polylist}.
             *
             * @throws IOException if an I/O error occurs.
             */
            private void stagePolygon() throws IOException {
                if (cornerCount >= VECTOR_VALUES) {
                    stager.addPolygon(key, corners, cornerCount);
                } else if (cornerCount == 2) {
                    stager.addLine(key, corners);
                } else if (cornerCount == 1) {
                    stager.addPoint(key, corners);
                }
                cornerCount = 0;
            }

            /**
             * Reads the size of the next polygon of a {@code polylist}, skipping empty ones.
             *
             * @throws IOException           if an I/O error occurs.
             * @throws GeometryDataException if {@code vcount} cannot be read.
             */
            private void nextSize() throws IOException, GeometryDataException {
                do {
                    if (windowIndex == window.length) {
                        final var remaining = vcountTotal - vcountIndex;
                        if (remaining <= 0) {
                            size = -1;
                            return;
                        }
                        final var n = (int) Math.min(WINDOW_INTS, remaining);
                        window = vcount.readInts(vcountIndex * Integer.BYTES, Integer.BYTES, n);
                        windowIndex = 0;
                    }
                    size = window[windowIndex++];
                    vcountIndex++;
                } while (size == 0);
            }

            /**
             * Adds a corner of a triangle strip, with alternating winding.
             *
             * @throws IOException if an I/O error occurs.
             */
            private void addStripCorner() throws IOException {
                if (seen >= 2) {
                    final var older = seen % 2 == 0 ? memory[0] : memory[1];
                    final var newer = seen % 2 == 0 ? memory[1] : memory[0];
                    stageTriangle(older, newer, corner);
                }
                if (seen >= 1) {
                    System.arraycopy(memory[1], 0, memory[0], 0, corner.length);
                }
                System.arraycopy(corner, 0, memory[1], 0, corner.length);
                seen++;
            }

            /**
             * Adds a corner of a triangle fan.
             *
             * @throws IOException if an I/O error occurs.
             */
            private void addFanCorner() throws IOException {
                if (seen == 0) {
                    System.arraycopy(corner, 0, memory[0], 0, corner.length);
                } else {
                    if (seen >= 2) {
                        stageTriangle(memory[0], memory[1], corner);
                    }
                    System.arraycopy(corner, 0, memory[1], 0, corner.length);
                }
                seen++;
            }

            /**
             * Stages a triangle unless two of its corners have the same position.
             *
             * @param a first corner.
             * @param b second corner.
             * @param c third corner.
             * @throws IOException if an I/O error occurs.
             */
            private void stageTriangle(final int[] a, final int[] b, final int[] c) throws IOException {
                if (a[0] == b[0] || b[0] == c[0] || a[0] == c[0]) {
                    return;
                }
                System.arraycopy(a, 0, triangle, 0, a.length);
                System.arraycopy(b, 0, triangle, a.length, a.length);
                System.arraycopy(c, 0, triangle, 2 * a.length, a.length);
                stager.addPolygon(key, triangle, VECTOR_VALUES);
            }
        }
    }
}
