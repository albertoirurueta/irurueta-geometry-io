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

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.collada.COLLADATargetResolver.CameraTarget;
import com.irurueta.geometry.io.internal.collada.COLLADATargetResolver.EffectTarget;
import com.irurueta.geometry.io.internal.collada.COLLADATargetResolver.MorphTarget;
import com.irurueta.geometry.io.internal.collada.COLLADATargetResolver.NodeTarget;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link COLLADATargetResolver}.
 */
class COLLADATargetResolverTest {

    /**
     * Memory limit of the stager.
     */
    private static final long BUFFERED_INTS = 65_536L;

    /**
     * Position of the translation among the operations of the node a.
     */
    private static final int TRANSLATE = 0;

    /**
     * Position of the rotation.
     */
    private static final int ROTATE = 1;

    /**
     * Position of the rotation without axis.
     */
    private static final int NULL_ROTATE = 2;

    /**
     * Position of the scale.
     */
    private static final int SCALE = 3;

    /**
     * Position of the matrix.
     */
    private static final int MATRIX = 4;

    /**
     * Position of the skew.
     */
    private static final int SKEW = 5;

    /**
     * Position of the look-at.
     */
    private static final int LOOK_AT = 6;

    /**
     * Position of the operation whose scoped identifier has a dot.
     */
    private static final int DOTTED = 7;

    /**
     * Position of the third value.
     */
    private static final int Z_POSITION = 2;

    /**
     * Position of the angle of a rotation, or of the alpha of a color.
     */
    private static final int ANGLE_POSITION = 3;

    /**
     * Position of the translation along X of a matrix.
     */
    private static final int TRANSLATION_X = 12;

    /**
     * Position of row 2 of column 1 of a matrix.
     */
    private static final int ROW_TWO_OF_COLUMN_ONE = 6;

    /**
     * Position of the last value of a look-at.
     */
    private static final int LAST_OF_LOOK_AT = 8;

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR = 3;

    /**
     * Number of values of a rotation or a color with alpha.
     */
    private static final int ROTATION = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of values of a skew.
     */
    private static final int SKEW_VALUES = 7;

    /**
     * Number of values of a look-at.
     */
    private static final int LOOK_AT_VALUES = 9;

    /**
     * Document with a target of every kind.
     */
    private static final String DOCUMENT = "<COLLADA xmlns=\"http://www.collada.org/2005/11/COLLADASchema\" "
            + "version=\"1.4.1\"><library_cameras><camera id=\"cam\"><optics><technique_common><perspective>"
            + "<yfov sid=\"fov\">40</yfov><znear sid=\"near.plane\">1</znear><zfar>10</zfar></perspective>"
            + "</technique_common></optics></camera></library_cameras>"
            + "<library_effects><effect id=\"fx\"><profile_COMMON>"
            + "<newparam sid=\"shared\"><float3>1 0 0</float3></newparam>"
            + "<newparam sid=\"unused\"><float>1</float></newparam>"
            + "<newparam sid=\"gloss\"><float>1</float></newparam>"
            + "<newparam sid=\"surface\"><surface type=\"2D\"><init_from>i</init_from></surface></newparam>"
            + "<technique sid=\"common\"><phong>"
            + "<emission><param ref=\"shared\"/></emission>"
            + "<ambient><color sid=\"amb\">0 0 0 1</color></ambient>"
            + "<diffuse><param ref=\"shared\"/></diffuse>"
            + "<specular><color sid=\"spec\">1 1 1</color></specular>"
            + "<shininess><float sid=\"shine\">10</float></shininess>"
            + "<transparent><param ref=\"surface\"/></transparent>"
            + "<transparency><float sid=\"amount\">1</float></transparency>"
            + "</phong></technique></profile_COMMON></effect>"
            + "<effect id=\"fx2\"><profile_COMMON><newparam sid=\"shine\"><float>1</float></newparam>"
            + "<technique sid=\"common\"><phong><shininess><param ref=\"shine\"/></shininess></phong></technique>"
            + "</profile_COMMON></effect></library_effects>"
            + "<library_visual_scenes><visual_scene id=\"vs\">"
            + "<node id=\"a\"><translate sid=\"t\">1 2 3</translate><rotate sid=\"r\">0 0 1 90</rotate>"
            + "<rotate sid=\"null\">0 0 0 90</rotate><scale sid=\"s\">1 1 1</scale>"
            + "<matrix sid=\"m\">1 0 0 0 0 1 0 0 0 0 1 0 0 0 0 1</matrix>"
            + "<skew sid=\"k\">45 0 1 0 1 0 0</skew><lookat sid=\"l\">0 0 5 0 0 0 0 1 0</lookat>"
            + "<translate sid=\"a.b\">0 0 0</translate><translate>0 0 0</translate></node>"
            + "<node id=\"b\"><translate>0 0 0</translate><translate sid=\"t\">0 0 0</translate></node>"
            + "</visual_scene></library_visual_scenes><scene><instance_visual_scene url=\"#vs\"/></scene></COLLADA>";

    /**
     * Number of weights of the long morph.
     */
    private static final int MANY_WEIGHTS = 40;

    /**
     * Position of the last weight of the long morph.
     */
    private static final int LAST_WEIGHT = 39;

    /**
     * Document with a morph whose weights are read with an offset and a stride, and another one with many weights.
     */
    private static final String MORPH_DOCUMENT = "<COLLADA xmlns=\"http://www.collada.org/2005/11/COLLADASchema\" "
            + "version=\"1.4.1\"><library_controllers><controller id=\"m\"><morph source=\"#g\">"
            + "<source id=\"mt\"><IDREF_array>h h</IDREF_array><technique_common><accessor source=\"#mt-a\" "
            + "count=\"2\"><param type=\"name\"/></accessor></technique_common></source>"
            + "<source id=\"mw\"><float_array id=\"mw-array\">9 0.5 9 0.25 9</float_array><technique_common>"
            + "<accessor source=\"#mw-array\" offset=\"1\" count=\"2\" stride=\"2\"><param type=\"float\"/>"
            + "</accessor></technique_common></source><targets><input semantic=\"MORPH_TARGET\" source=\"#mt\"/>"
            + "<input semantic=\"MORPH_WEIGHT\" source=\"#mw\"/></targets></morph></controller>"
            + "<controller id=\"long\"><morph source=\"#g\"><source id=\"lt\"><IDREF_array>"
            + "h ".repeat(MANY_WEIGHTS) + "</IDREF_array><technique_common><accessor count=\"" + MANY_WEIGHTS
            + "\"><param type=\"name\"/></accessor></technique_common></source><source id=\"weights(all)\">"
            + "<float_array>" + "1 ".repeat(MANY_WEIGHTS) + "</float_array><technique_common><accessor count=\""
            + MANY_WEIGHTS + "\"><param type=\"float\"/></accessor></technique_common></source><targets>"
            + "<input semantic=\"MORPH_TARGET\" source=\"#lt\"/><input semantic=\"MORPH_WEIGHT\" "
            + "source=\"#weights(all)\"/></targets></morph></controller></library_controllers></COLLADA>";

    /**
     * Model of the document.
     */
    private static COLLADAModel model;

    /**
     * Reads the document.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be read.
     */
    @BeforeAll
    static void readDocument() throws IOException, GeometryDataException {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        try (var ignored = reader.read(new ByteArrayInputStream(DOCUMENT.getBytes(StandardCharsets.UTF_8)))) {
            model = reader.getModel();
        }
    }

    /**
     * Verifies that a target of an operation of a node resolves to the selected values of that operation.
     *
     * @param target target of the channel.
     * @param operation position of the operation.
     * @param first first value.
     * @param count number of values.
     */
    @ParameterizedTest
    @MethodSource("nodeTargets")
    void resolve_whenTargetIsAnOperation_givesItsRange(final String target, final int operation, final int first,
                                                       final int count) {
        final var result = (NodeTarget) resolve(target).orElseThrow();

        assertAll(() -> assertSame(model.getNodes().get("a"), result.node()),
                () -> assertEquals(operation, result.operation()),
                () -> assertEquals(first, result.first()),
                () -> assertEquals(count, result.count()));
    }

    /**
     * Verifies that a scoped identifier used in several nodes is searched in the node of the target.
     */
    @Test
    void resolve_whenSidIsRepeatedInNodes_searchesInTheNodeOfTheIdentifier() {
        final var result = (NodeTarget) resolve("b/t").orElseThrow();

        assertAll(() -> assertSame(model.getNodes().get("b"), result.node()),
                () -> assertEquals(1, result.operation()));
    }

    /**
     * Verifies that a target in an effect resolves to the shading properties that use the value and the selected
     * components.
     *
     * @param target target of the channel.
     * @param properties names of the properties.
     * @param first first value.
     * @param count number of values.
     */
    @ParameterizedTest
    @MethodSource("effectTargets")
    void resolve_whenTargetIsInAnEffect_givesItsPropertiesAndRange(final String target, final List<String> properties,
                                                                   final int first, final int count) {
        final var result = resolve(target);

        assertEquals(Optional.of(new EffectTarget("fx", properties, first, count)), result);
    }

    /**
     * Verifies that a target in a camera resolves to the element that has the scoped identifier.
     *
     * @param target target of the channel.
     * @param element name of the element.
     */
    @ParameterizedTest
    @MethodSource("cameraTargets")
    void resolve_whenTargetIsInACamera_givesItsElement(final String target, final String element) {
        assertEquals(Optional.of(new CameraTarget("cam", element)), resolve(target));
    }

    /**
     * Verifies that the identifier of the weight source, or of its array, gives all the weights, and an index the
     * weight that the accessor reads from that position.
     *
     * @param target     target of the channel.
     * @param controller identifier of the controller.
     * @param first      first weight.
     * @param count      number of weights.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be read.
     */
    @ParameterizedTest
    @MethodSource("morphTargets")
    void resolve_whenTargetIsAMorphWeight_givesItsRange(final String target, final String controller, final int first,
                                                        final int count)
            throws IOException, GeometryDataException {
        assertEquals(Optional.of(new MorphTarget(controller, first, count)), resolveMorph(target));
    }

    /**
     * Verifies that an index that is not a weight, or an identifier that is not of weights, is not resolved.
     *
     * @param target target of the channel.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "mw(0)", "mw(2)", "mw(5)", "mw-array(4)", "mw(1)(0)", "mw(-1)", "mw(x)", "mw()", "mw.X", "mt", "mt(0)",
            "m", "m(0)", "missing(0)", "weights(all)(40)", "weights(all)(9999999999)", "mw/weights(1)"
    })
    void resolve_whenTargetIsNotAMorphWeight_returnsEmpty(final String target)
            throws IOException, GeometryDataException {
        assertEquals(Optional.empty(), resolveMorph(target));
    }

    /**
     * Verifies that a target that does not exist or cannot be animated is not resolved.
     *
     * @param target target of the channel.
     */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            // no scoped identifier, or not an element with them
            "", "a", "a.X", "light/color", "controller/weights(0)", "vs/t", "./t",
            // scoped identifiers that do not exist
            "a/missing", "fx/missing", "cam/missing", "a/t.Q", "a/",
            // values that are not modelled
            "fx/shine", "fx/common/shine", "fx/gloss", "fx/unused", "fx/surface", "fx2/shine",
            // members and indices that do not fit
            "a/t.ANGLE", "a/t.R", "a/m.X", "a/m.ANGLE", "a/l.X", "a/k.X", "a/t(3)", "a/t(0)(0)", "a/m(0)",
            "a/m(4)(0)", "a/m(0)(4)", "a/t(x)", "a/t(1", "a/t(1)(2)(3)", "a/t(99999999999)",
            "fx/amb.X", "fx/spec.A", "fx/amount.R", "fx/amb(4)", "fx/amb(0)(0)", "fx/amount(1)",
            "cam/fov.X", "cam/fov(1)", "cam/fov(0)(0)", "cam/fov.R"
    })
    void resolve_whenTargetCannotBeAnimated_returnsEmpty(final String target) {
        assertEquals(Optional.empty(), resolve(target));
    }

    /**
     * Targets of morph weights, with the controller and the range.
     *
     * @return arguments.
     */
    private static Stream<Arguments> morphTargets() {
        return Stream.of(
                Arguments.of("mw", "m", 0, 2),
                Arguments.of("mw-array", "m", 0, 2),
                Arguments.of("mw(1)", "m", 0, 1),
                Arguments.of(" mw-array(3) ", "m", 1, 1),
                // an identifier can have parentheses
                Arguments.of("weights(all)", "long", 0, MANY_WEIGHTS),
                Arguments.of("weights(all)(39)", "long", LAST_WEIGHT, 1));
    }

    /**
     * Targets of operations of the node a, with the position of the operation and the range.
     *
     * @return arguments.
     */
    private static Stream<Arguments> nodeTargets() {
        return Stream.of(
                Arguments.of("a/t", TRANSLATE, 0, VECTOR),
                Arguments.of("  a/t  ", TRANSLATE, 0, VECTOR),
                Arguments.of("a/whatever/sids/t", TRANSLATE, 0, VECTOR),
                Arguments.of("a/t.X", TRANSLATE, 0, 1),
                Arguments.of("a/t.Y", TRANSLATE, 1, 1),
                Arguments.of("a/t.Z", TRANSLATE, Z_POSITION, 1),
                Arguments.of("a/t(2)", TRANSLATE, Z_POSITION, 1),
                Arguments.of("a/r", ROTATE, 0, ROTATION),
                Arguments.of("a/r.X", ROTATE, 0, 1),
                Arguments.of("a/r.ANGLE", ROTATE, ANGLE_POSITION, 1),
                Arguments.of("a/r(3)", ROTATE, ANGLE_POSITION, 1),
                Arguments.of("a/null.ANGLE", NULL_ROTATE, ANGLE_POSITION, 1),
                Arguments.of("a/s.Y", SCALE, 1, 1),
                Arguments.of("a/m", MATRIX, 0, MATRIX_VALUES),
                // column 3 and row 0 is the translation along X
                Arguments.of("a/m(3)(0)", MATRIX, TRANSLATION_X, 1),
                Arguments.of("a/m(1)(2)", MATRIX, ROW_TWO_OF_COLUMN_ONE, 1),
                Arguments.of("a/k", SKEW, 0, SKEW_VALUES),
                Arguments.of("a/k.ANGLE", SKEW, 0, 1),
                Arguments.of("a/l", LOOK_AT, 0, LOOK_AT_VALUES),
                Arguments.of("a/l(8)", LOOK_AT, LAST_OF_LOOK_AT, 1),
                Arguments.of("a/a.b", DOTTED, 0, VECTOR),
                Arguments.of("a/a.b.Z", DOTTED, Z_POSITION, 1));
    }

    /**
     * Targets of the effect fx, with the properties and the range.
     *
     * @return arguments.
     */
    private static Stream<Arguments> effectTargets() {
        final var shared = List.of(COLLADAModel.DIFFUSE, COLLADAModel.EMISSION);
        final var ambient = List.of(COLLADAModel.AMBIENT);
        return Stream.of(
                Arguments.of("fx/shared", shared, 0, VECTOR),
                Arguments.of("fx/shared.G", shared, 1, 1),
                Arguments.of("fx/amb", ambient, 0, ROTATION),
                Arguments.of("fx/common/amb.A", ambient, ANGLE_POSITION, 1),
                Arguments.of("fx/amb(2)", ambient, Z_POSITION, 1),
                Arguments.of("fx/spec.B", List.of(COLLADAModel.SPECULAR), Z_POSITION, 1),
                Arguments.of("fx/amount", List.of(COLLADAModel.TRANSPARENCY), 0, 1),
                Arguments.of("fx/amount(0)", List.of(COLLADAModel.TRANSPARENCY), 0, 1));
    }

    /**
     * Targets of the camera, with the name of the element.
     *
     * @return arguments.
     */
    private static Stream<Arguments> cameraTargets() {
        return Stream.of(
                Arguments.of("cam/fov", "yfov"),
                Arguments.of("cam/optics/fov", "yfov"),
                Arguments.of("cam/fov(0)", "yfov"),
                Arguments.of("cam/near.plane", "znear"));
    }

    /**
     * Resolves a target of the document.
     *
     * @param target target.
     * @return result.
     */
    private static Optional<COLLADATargetResolver.Target> resolve(final String target) {
        return new COLLADATargetResolver(model).resolve(target);
    }

    /**
     * Resolves a target of the document with morphs.
     *
     * @param target target.
     * @return result.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be read.
     */
    private static Optional<COLLADATargetResolver.Target> resolveMorph(final String target)
            throws IOException, GeometryDataException {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        try (var ignored = reader.read(new ByteArrayInputStream(MORPH_DOCUMENT.getBytes(StandardCharsets.UTF_8)))) {
            return new COLLADATargetResolver(reader.getModel()).resolve(target);
        }
    }
}
