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
import com.irurueta.geometry.io.internal.core.XmlReaders;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link COLLADAAnimationParser}.
 */
class COLLADAAnimationParserTest {

    /**
     * Name of the root element of the documents.
     */
    private static final String ROOT = "root";

    /**
     * Tolerance of numbers.
     */
    private static final double TOLERANCE = 0.0;

    /**
     * Declared count that is much larger than the arrays.
     */
    private static final int HUGE_COUNT = 2_000_000_000;

    /**
     * Number of values of a list that does not fit in the buffer of the XML reader nor in the initial arrays.
     */
    private static final int MANY_VALUES = 20_000;

    /**
     * Number of values of the sources that are shared by many samplers.
     */
    private static final int SHARED_VALUES = 100_000;

    /**
     * Number of samplers that are within the limit of size of keyframes.
     */
    private static final int FEW_SAMPLERS = 10;

    /**
     * Number of samplers that exceed the limit of size of keyframes.
     */
    private static final int MANY_SAMPLERS = 30;

    /**
     * Position of the last channel of the animation that shares sources.
     */
    private static final int LAST_CHANNEL = 3;

    /**
     * Sources of a complete sampler with two keyframes.
     */
    private static final String SOURCES =
            "<source id='t'><float_array count='2'>0 1</float_array><technique_common>"
                    + "<accessor source='#ta' count='2'><param name='TIME' type='float'/></accessor>"
                    + "</technique_common></source>"
                    + "<source id='o'><float_array count='4'>1 2 3 4</float_array><technique_common>"
                    + "<accessor count='2' stride='2'><param name='X' type='float'/><param name='Y' type='float'/>"
                    + "</accessor></technique_common></source>"
                    + "<source id='i'><Name_array count='2'>LINEAR STEP</Name_array><technique_common>"
                    + "<accessor count='2'><param name='INTERPOLATION' type='name'/></accessor>"
                    + "</technique_common></source>"
                    + "<source id='in'><float_array>5 6 7 8</float_array><technique_common>"
                    + "<accessor count='2' stride='2'/></technique_common></source>"
                    + "<source id='out'><float_array>9 10 11 12</float_array><technique_common>"
                    + "<accessor count='2' stride='2'><param type='float2'/></accessor></technique_common></source>";

    /**
     * A complete sampler.
     */
    private static final String SAMPLER = "<sampler id='s'><input semantic='INPUT' source='#t'/>"
            + "<input semantic='OUTPUT' source='#o'/><input semantic='INTERPOLATION' source='#i'/>"
            + "<input semantic='IN_TANGENT' source='#in'/><input semantic='OUT_TANGENT' source='#out'/>"
            + "<input semantic='CONTINUITY' source='#c'/><input source='#c'/><extra/></sampler>";

    /**
     * Verifies that a channel gives the keyframes of its sampler.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getKeyframes_whenSamplerIsComplete_returnsAllArrays() throws Exception {
        final var parser = read("<library_animations><asset/><animation id='a'><asset/>" + SOURCES + SAMPLER
                + "<channel source='#s' target=' node/x '/></animation></library_animations>");
        final var channel = parser.getAnimations().getFirst().channels().getFirst();

        final var keyframes = parser.getKeyframes(channel);

        assertEquals("a", channel.animation());
        assertEquals("node/x", channel.target());
        assertArrayEquals(new double[]{0.0, 1.0}, keyframes.times(), TOLERANCE);
        assertArrayEquals(new double[]{1.0, 2.0, 3.0, 4.0}, keyframes.outputs(), TOLERANCE);
        assertEquals(2, keyframes.stride());
        assertArrayEquals(new String[]{"LINEAR", "STEP"}, keyframes.interpolations());
        assertEquals(2, keyframes.inTangents().stride());
        assertArrayEquals(new double[]{5.0, 6.0, 7.0, 8.0}, keyframes.inTangents().values(), TOLERANCE);
        assertArrayEquals(new double[]{9.0, 10.0, 11.0, 12.0}, keyframes.outTangents().values(), TOLERANCE);
    }

    /**
     * Verifies that the keyframes can be given to the curve builder, and that optional sources can be missing.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getKeyframes_whenSamplerHasOnlyInputAndOutput_returnsNullOptionalData() throws Exception {
        final var parser = read("<library_animations><animation>" + SOURCES
                + "<sampler id='s'><input semantic='INPUT' source='#t'/><input semantic='OUTPUT' source='#o'/>"
                + "</sampler><channel source='#s' target='n/x'/></animation></library_animations>");
        final var channel = parser.getAnimations().getFirst().channels().getFirst();

        final var keyframes = parser.getKeyframes(channel);

        assertEquals("without id", channel.animation());
        assertNull(keyframes.interpolations());
        assertNull(keyframes.inTangents());
        assertNull(keyframes.outTangents());
        assertEquals(2, COLLADACurveBuilder.build(channel.animation(), keyframes.times(), keyframes.outputs(),
                keyframes.stride(), keyframes.interpolations(), keyframes.inTangents(), keyframes.outTangents())
                .getComponentCount());
    }

    /**
     * Verifies that nested animations are kept as a tree, and can be found by id at any depth.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getAnimations_whenAnimationsAreNested_returnsTree() throws Exception {
        final var parser = read("<library_animations><animation id='a' name='first'>"
                + "<animation name='b'><channel source='#s' target='n/x'/></animation>"
                + "<animation id='c'/><extra/></animation></library_animations>"
                + "<library_animations><animation id='d'/></library_animations>");

        final var animations = parser.getAnimations();

        assertEquals(2, animations.size());
        final var first = animations.getFirst();
        assertEquals("first", first.name());
        assertTrue(first.channels().isEmpty());
        assertEquals(2, first.animations().size());
        assertEquals("b", first.animations().getFirst().channels().getFirst().animation());
        assertSame(first, parser.getAnimation("a"));
        assertSame(first.animations().getLast(), parser.getAnimation("c"));
        assertEquals("d", parser.getAnimation("d").id());
    }

    /**
     * Verifies that an animation that does not exist is an error.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getAnimation_whenThereIsNone_throwsGeometryDataException() throws Exception {
        final var parser = read("<library_animations/>");

        assertThrows(GeometryDataException.class, () -> parser.getAnimation("a"));
    }

    /**
     * Verifies that a channel without target is not kept.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getAnimations_whenChannelHasNoTarget_ignoresIt() throws Exception {
        final var parser = read("<library_animations><animation><channel source='#s'/>"
                + "<channel source='#s' target=' '/></animation></library_animations>");

        assertTrue(parser.getAnimations().getFirst().channels().isEmpty());
    }

    /**
     * Verifies that sources and samplers of other animations can be used, and that equal samplers and shared sources
     * give the same arrays.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getKeyframes_whenSourcesAreShared_sharesArrays() throws Exception {
        final var parser = read("<library_animations><animation id='a'>"
                + "<channel source='#s' target='n/x'/><channel source='#s2' target='n/y'/>"
                + "<channel source='#s3' target='n/z'/><channel source='#s' target='m/x'/></animation>"
                + "<animation id='b'>" + SOURCES + SAMPLER
                + "<sampler id='s2'><input semantic='INPUT' source='#t'/><input semantic='OUTPUT' source='#o'/>"
                + "<input semantic='INTERPOLATION' source='#i'/><input semantic='IN_TANGENT' source='#in'/>"
                + "<input semantic='OUT_TANGENT' source='#out'/></sampler>"
                + "<sampler id='s3'><input semantic='INPUT' source='#t'/><input semantic='OUTPUT' source='#in'/>"
                + "<input semantic='INTERPOLATION' source='#i'/></sampler></animation></library_animations>");
        final var channels = parser.getAnimations().getFirst().channels();

        final var first = parser.getKeyframes(channels.get(0));
        final var equal = parser.getKeyframes(channels.get(1));
        final var other = parser.getKeyframes(channels.get(2));

        assertSame(first, equal);
        assertSame(first, parser.getKeyframes(channels.get(LAST_CHANNEL)));
        assertNotSame(first, other);
        assertSame(first.times(), other.times());
        assertSame(first.interpolations(), other.interpolations());
        assertSame(first.inTangents().values(), other.outputs());
    }

    /**
     * Verifies that offset, stride and the number of parameters are used.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getKeyframes_whenAccessorsHaveOffsetAndStride_readsTheirElements() throws Exception {
        final var parser = read(sampling(
                source("t", "float_array", "-1 0 -1 1 -1", "count='2' offset='1' stride='2'", 1)
                        + source("o", "float_array", "-1 1 2 -1 3 4 -1", "count='2' offset='1' stride='3'", 2)
                        + source("i", "Name_array", "X STEP X BEZIER", "count='2' offset='1' stride='2'", 1)));

        final var keyframes = parser.getKeyframes(firstChannel(parser));

        assertArrayEquals(new double[]{0.0, 1.0}, keyframes.times(), TOLERANCE);
        assertArrayEquals(new double[]{1.0, 2.0, 3.0, 4.0}, keyframes.outputs(), TOLERANCE);
        assertArrayEquals(new String[]{"STEP", "BEZIER"}, keyframes.interpolations());
    }

    /**
     * Verifies that an accessor can read the start of an array, and can be empty.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getKeyframes_whenAccessorReadsPartOfArray_returnsThatPart() throws Exception {
        final var parser = read(sampling(source("t", "float_array", "0 1 2", "count='2'", 1)
                + source("o", "float_array", "", "count='0' offset='5'", 1)
                + source("i", "Name_array", "STEP LINEAR STEP", "count='2'", 1)));

        final var keyframes = parser.getKeyframes(firstChannel(parser));

        assertArrayEquals(new double[]{0.0, 1.0}, keyframes.times(), TOLERANCE);
        assertEquals(0, keyframes.outputs().length);
        assertArrayEquals(new String[]{"STEP", "LINEAR"}, keyframes.interpolations());
    }

    /**
     * Verifies the number of values of parameters of each type.
     *
     * @param type   type of the parameter.
     * @param values number of values.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @CsvSource({"float, 1", "float2, 2", "float3, 3", "float4, 4", "float2x2, 4", "float3x3, 9", "float3x4, 12",
            "float4x3, 12", "float4x4, 16"})
    void getKeyframes_whenParameterHasType_readsItsValues(final String type, final int values) throws Exception {
        final var numbers = IntStream.range(0, values).mapToObj(Integer::toString).collect(Collectors.joining(" "));
        final var parser = read(sampling(source("t", "float_array", "0", "count='1'", 1)
                + "<source id='o'><float_array>" + numbers + "</float_array><technique_common><accessor count='1' "
                + "stride='" + values + "'><param type='" + type + "'/></accessor></technique_common></source>"
                + source("i", "Name_array", "STEP", "count='1'", 1)));

        final var keyframes = parser.getKeyframes(firstChannel(parser));

        assertEquals(values, keyframes.stride());
        assertEquals(values, keyframes.outputs().length);
    }

    /**
     * Verifies that long arrays, split by the XML reader, comments and child elements are read.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getKeyframes_whenArraysAreLong_readsAllValues() throws Exception {
        final var numbers = IntStream.range(0, MANY_VALUES).mapToObj(Integer::toString)
                .collect(Collectors.joining("\n"));
        final var interpolations = "LINEAR ".repeat(MANY_VALUES);
        final var parser = read(sampling(
                source("t", "float_array", numbers, "count='" + MANY_VALUES + "'", 1)
                        + source("o", "float_array", "<a/>" + numbers, "count='" + MANY_VALUES + "'", 1)
                        + source("i", "Name_array", "<a/>LIN<!-- c -->" + interpolations.substring(3),
                        "count='" + MANY_VALUES + "'", 1)));

        final var keyframes = parser.getKeyframes(firstChannel(parser));

        assertEquals(MANY_VALUES, keyframes.times().length);
        assertEquals(MANY_VALUES - 1, keyframes.times()[MANY_VALUES - 1], TOLERANCE);
        assertEquals(MANY_VALUES, keyframes.outputs().length);
        assertEquals(MANY_VALUES, keyframes.interpolations().length);
        assertEquals("LINEAR", keyframes.interpolations()[0]);
        assertSame(keyframes.interpolations()[0], keyframes.interpolations()[MANY_VALUES - 1]);
    }

    /**
     * Verifies that a large declared count that is false does not reserve memory, and is an error.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getKeyframes_whenCountIsFalse_throwsGeometryDataException() throws Exception {
        final var parser = read(sampling("<source id='t'><float_array count='" + HUGE_COUNT
                + "'>0 1</float_array><technique_common><accessor count='" + HUGE_COUNT + "' stride='" + HUGE_COUNT
                + "'><param/></accessor></technique_common></source>"));
        final var channel = firstChannel(parser);

        assertThrows(GeometryDataException.class, () -> parser.getKeyframes(channel));
    }

    /**
     * Verifies that wrong sources of times are errors.
     *
     * @param source source of times.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "<source/>",
            "<source id='t'><float_array>0 1</float_array></source>",
            "<source id='t'><float_array>0 1</float_array><technique_common><param/></technique_common></source>",
            "<source id='t'><technique_common><accessor count='2'/></technique_common></source>",
            "<source id='t'><Name_array>0 1</Name_array><technique_common><accessor count='2'/>"
                    + "</technique_common></source>",
            "<source id='t'><float_array>0 1</float_array><technique_common><accessor/></technique_common></source>",
            "<source id='t'><float_array>0 1</float_array><technique_common><accessor count='2' stride='0'/>"
                    + "</technique_common></source>",
            "<source id='t'><float_array>0 1</float_array><technique_common><accessor count='3'/>"
                    + "</technique_common></source>",
            "<source id='t'><float_array>0 1</float_array><technique_common><accessor count='2' offset='1'/>"
                    + "</technique_common></source>",
            "<source id='t'><float_array>0 1</float_array><technique_common><accessor count='2'>"
                    + "<param/><param/></accessor></technique_common></source>",
            "<source id='t'><float_array>0 1 2 3</float_array><technique_common><accessor count='2' stride='2'/>"
                    + "</technique_common></source>"})
    void getKeyframes_whenInputSourceIsWrong_throwsGeometryDataException(final String source) throws Exception {
        final var parser = read(sampling(source + source("o", "float_array", "0 1", "count='2'", 1)
                + source("i", "Name_array", "STEP STEP", "count='2'", 1)));
        final var channel = firstChannel(parser);

        final var exception = assertThrows(GeometryDataException.class, () -> parser.getKeyframes(channel));

        assertTrue(exception.getMessage().startsWith("animation a: "));
    }

    /**
     * Verifies that wrong sources of interpolations are errors.
     *
     * @param source source of interpolations.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "<source id='i'><float_array>0 1</float_array><technique_common><accessor count='2'/>"
                    + "</technique_common></source>",
            "<source id='i'><Name_array>STEP STEP</Name_array></source>",
            "<source id='i'><Name_array>STEP STEP</Name_array><technique_common><accessor count='3'/>"
                    + "</technique_common></source>",
            "<source id='i'><Name_array>STEP STEP</Name_array><technique_common><accessor count='1' stride='2'/>"
                    + "</technique_common></source>"})
    void getKeyframes_whenInterpolationSourceIsWrong_throwsGeometryDataException(final String source)
            throws Exception {
        final var parser = read(sampling(source("t", "float_array", "0 1", "count='2'", 1)
                + source("o", "float_array", "0 1", "count='2'", 1) + source));
        final var channel = firstChannel(parser);

        assertThrows(GeometryDataException.class, () -> parser.getKeyframes(channel));
    }

    /**
     * Verifies that samplers without input or output, and channels without sampler, are errors only when their
     * keyframes are obtained.
     *
     * @param content content of the animation.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "<channel target='n/x'/>",
            "<channel source='#s' target='n/x'/>",
            "<sampler/><channel source='#s' target='n/x'/>",
            "<sampler id='s'><input semantic='INPUT' source='#t'/></sampler><channel source='#s' target='n/x'/>",
            "<sampler id='s'><input semantic='OUTPUT' source='#t'/></sampler><channel source='#s' target='n/x'/>",
            "<sampler id='s'><input semantic='INPUT' source='#t'/><input semantic='OUTPUT' source='#t'/></sampler>"
                    + "<channel source='#s' target='n/x'/>"})
    void getKeyframes_whenReferenceIsMissing_throwsGeometryDataException(final String content) throws Exception {
        final var parser = read("<library_animations><animation id='a'>" + content
                + "</animation></library_animations>");
        final var channel = firstChannel(parser);

        assertThrows(GeometryDataException.class, () -> parser.getKeyframes(channel));
    }

    /**
     * Verifies that references to other documents, malformed numbers and attributes, and too long names are errors.
     *
     * @param content content of the animation.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "<sampler><input semantic='INPUT' source='other.dae#t'/></sampler>",
            "<channel source='other.dae#s' target='n/x'/>",
            "<source><float_array>a</float_array></source>",
            "<source><technique_common><accessor count='-1'/></technique_common></source>",
            "<source><technique_common><accessor offset='a'/></technique_common></source>"})
    void readAnimations_whenContentIsMalformed_throwsGeometryDataException(final String content) {
        final var document = "<library_animations><animation>" + content + "</animation></library_animations>";

        assertThrows(GeometryDataException.class, () -> read(document));
    }

    /**
     * Verifies that a name that is too long is rejected.
     */
    @Test
    void readAnimations_whenNameIsTooLong_throwsGeometryDataException() {
        final var document = "<library_animations><animation><source><Name_array>"
                + "a".repeat(COLLADAAnimationParser.MAX_NAME_LENGTH + 1)
                + "</Name_array></source></animation></library_animations>";

        assertThrows(GeometryDataException.class, () -> read(document));
    }

    /**
     * Verifies that animations can be nested up to the limit.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void readAnimations_whenNestingIsAtTheLimit_readsThem() throws Exception {
        final var parser = read(nested(COLLADAAnimationParser.MAX_ANIMATION_DEPTH));

        assertEquals(1, parser.getAnimations().size());
    }

    /**
     * Verifies that animations nested beyond the limit are rejected.
     */
    @Test
    void readAnimations_whenNestingIsTooDeep_throwsGeometryDataException() {
        final var document = nested(COLLADAAnimationParser.MAX_ANIMATION_DEPTH + 1);

        assertThrows(GeometryDataException.class, () -> read(document));
    }

    /**
     * Verifies that keyframes within the limit of size are resolved.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getKeyframes_whenManySamplersAreWithinLimit_returnsThem() throws Exception {
        final var parser = read(manySamplers(FEW_SAMPLERS));

        for (final var channel : parser.getAnimations().getFirst().channels()) {
            assertEquals(SHARED_VALUES, parser.getKeyframes(channel).times().length);
        }
    }

    /**
     * Verifies that many different samplers of the same large sources are rejected.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getKeyframes_whenKeyframesExpandTooMuch_throwsGeometryDataException() throws Exception {
        final var parser = read(manySamplers(MANY_SAMPLERS));
        final var channels = parser.getAnimations().getFirst().channels();

        assertThrows(GeometryDataException.class, () -> {
            for (final var channel : channels) {
                parser.getKeyframes(channel);
            }
        });
    }

    /**
     * Verifies that clips are read with their names, times and animations.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getClips_whenClipsHaveTimesOrNot_returnsThem() throws Exception {
        final var parser = read("<library_animation_clips><asset/>"
                + "<animation_clip id='i' name='walk' start='0.25' end='-1.5'><asset/>"
                + "<instance_animation url='#a'/><instance_animation/><instance_animation url='#b'/>"
                + "</animation_clip><animation_clip id='run'/><animation_clip/></library_animation_clips>");

        final var clips = parser.getClips();

        assertEquals(List.of(
                new COLLADAAnimationParser.Clip("walk", 0.25, -1.5, List.of("a", "b")),
                new COLLADAAnimationParser.Clip("run", 0.0, Double.NaN, List.of()),
                new COLLADAAnimationParser.Clip(null, 0.0, Double.NaN, List.of())), clips);
    }

    /**
     * Verifies that wrong clips are errors.
     *
     * @param clip clip.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "<animation_clip start='a'/>",
            "<animation_clip end='INF'/>",
            "<animation_clip><instance_animation url='other.dae#a'/></animation_clip>"})
    void readClips_whenClipIsWrong_throwsGeometryDataException(final String clip) {
        final var document = "<library_animation_clips>" + clip + "</library_animation_clips>";

        assertThrows(GeometryDataException.class, () -> read(document));
    }

    /**
     * Reads the libraries of a document.
     *
     * @param libraries libraries.
     * @return parser that has read them.
     * @throws IOException           if the document cannot be opened.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if it is not valid.
     */
    private static COLLADAAnimationParser read(final String libraries)
            throws IOException, XMLStreamException, GeometryDataException {
        final var document = "<" + ROOT + ">" + libraries + "</" + ROOT + ">";
        final var xml = XmlReaders.newReader(new ByteArrayInputStream(document.getBytes(StandardCharsets.UTF_8)));
        while (xml.next() != XMLStreamConstants.START_ELEMENT) {
            // move to the root
        }
        final var helpers = new COLLADAXml(xml);
        final var parser = new COLLADAAnimationParser(xml, helpers);
        while (helpers.nextChild()) {
            readLibrary(xml, parser);
        }
        return parser;
    }

    /**
     * Reads one library.
     *
     * @param xml    reader at the start of the library.
     * @param parser parser.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if it is not valid.
     */
    private static void readLibrary(final XMLStreamReader xml, final COLLADAAnimationParser parser)
            throws XMLStreamException, GeometryDataException {
        if ("library_animations".equals(xml.getLocalName())) {
            parser.readAnimations();
        } else {
            parser.readClips();
        }
    }

    /**
     * Gets the first channel of the first animation.
     *
     * @param parser parser.
     * @return the channel.
     */
    private static COLLADAAnimationParser.Channel firstChannel(final COLLADAAnimationParser parser) {
        return parser.getAnimations().getFirst().channels().getFirst();
    }

    /**
     * Creates a source with an accessor of float parameters.
     *
     * @param id         identifier.
     * @param array      name of the element of the array.
     * @param content    content of the array.
     * @param attributes attributes of the accessor.
     * @param params     number of parameters.
     * @return the source.
     */
    private static String source(final String id, final String array, final String content,
                                 final String attributes, final int params) {
        return "<source id='" + id + "'><" + array + ">" + content + "</" + array + "><technique_common><accessor "
                + attributes + ">" + "<param type='float'/>".repeat(params) + "</accessor></technique_common></source>";
    }

    /**
     * Creates an animation with a sampler of the sources {@code t}, {@code o} and {@code i}, and a channel.
     *
     * @param sources sources.
     * @return the library.
     */
    private static String sampling(final String sources) {
        return "<library_animations><animation id='a'>" + sources
                + "<sampler id='s'><input semantic='INPUT' source='#t'/><input semantic='OUTPUT' source='#o'/>"
                + "<input semantic='INTERPOLATION' source='#i'/></sampler><channel source='#s' target='n/x'/>"
                + "</animation></library_animations>";
    }

    /**
     * Creates a library of nested animations.
     *
     * @param depth depth of nesting.
     * @return the library.
     */
    private static String nested(final int depth) {
        return "<library_animations>" + "<animation>".repeat(depth) + "</animation>".repeat(depth)
                + "</library_animations>";
    }

    /**
     * Creates samplers that are different and use the same large sources of times and values.
     *
     * @param count number of samplers.
     * @return the library.
     */
    private static String manySamplers(final int count) {
        final var result = new StringBuilder("<library_animations><animation>")
                .append(source("t", "float_array", "0 ".repeat(SHARED_VALUES),
                        "count='" + SHARED_VALUES + "'", 1));
        for (var i = 0; i < count; i++) {
            result.append(source("u" + i, "float_array", "0", "count='1'", 1))
                    .append("<sampler id='s").append(i).append("'><input semantic='INPUT' source='#t'/>")
                    .append("<input semantic='OUTPUT' source='#t'/><input semantic='IN_TANGENT' source='#u")
                    .append(i).append("'/></sampler><channel source='#s").append(i).append("' target='n/x'/>");
        }
        return result.append("</animation></library_animations>").toString();
    }
}
