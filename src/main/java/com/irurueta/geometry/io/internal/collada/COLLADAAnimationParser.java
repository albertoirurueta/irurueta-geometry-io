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
import com.irurueta.geometry.io.internal.core.NumberTokenizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads the {@code library_animations} and {@code library_animation_clips} of a COLLADA document.
 * <p>
 * Reading only checks the syntax of numbers, names and integer attributes. References and accessors are checked when
 * the keyframes of a channel are obtained with {@link #getKeyframes(Channel)}, so that a wrong channel that animates
 * something that is not modelled does not make a document fail. It must be called once the whole document has been
 * read, because a channel can use samplers and sources of any animation.
 * <p>
 * Memory is proportional to the size of the document: arrays grow with what is read, whatever the declared counts
 * are, the data of a source is extracted only once, equal samplers give the same keyframes, and the total size of
 * the keyframes of all different samplers is limited. Instances of this class are not thread safe.
 */
final class COLLADAAnimationParser {

    /**
     * Maximum depth of nested animations.
     */
    static final int MAX_ANIMATION_DEPTH = 256;

    /**
     * Maximum length of a name of a {@code Name_array}.
     */
    static final int MAX_NAME_LENGTH = 256;

    /**
     * Number of values that keyframes can always have in total, whatever the size of the document.
     */
    static final long MIN_KEYFRAME_VALUES = 1_000_000L;

    /**
     * Number of values that keyframes can have in total for each value read from the document.
     */
    static final long KEYFRAME_VALUES_FACTOR = 16L;

    /**
     * Initial capacity of the arrays that are read.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Maximum length of an array.
     */
    private static final int MAX_ARRAY_LENGTH = Integer.MAX_VALUE - 8;

    /**
     * Number of values of a parameter of type {@code float3}.
     */
    private static final int FLOAT3_SIZE = 3;

    /**
     * Number of values of a parameter of type {@code float4} or {@code float2x2}.
     */
    private static final int FLOAT4_SIZE = 4;

    /**
     * Number of values of a parameter of type {@code float3x3}.
     */
    private static final int FLOAT3X3_SIZE = 9;

    /**
     * Number of values of a parameter of type {@code float3x4} or {@code float4x3}.
     */
    private static final int FLOAT3X4_SIZE = 12;

    /**
     * Number of values of a parameter of type {@code float4x4}.
     */
    private static final int FLOAT4X4_SIZE = 16;

    /**
     * Name of source elements, and of the attribute that refers to one.
     */
    private static final String SOURCE = "source";

    /**
     * Name of the attribute with the identifier.
     */
    private static final String ID = "id";

    /**
     * Name of the attribute with the name.
     */
    private static final String NAME = "name";

    /**
     * Name of animation elements.
     */
    private static final String ANIMATION = "animation";

    /**
     * Start of the messages that identify the animation.
     */
    private static final String ANIMATION_PREFIX = "animation ";

    /**
     * Start of the messages about a source.
     */
    private static final String SOURCE_PREFIX = ": source ";

    /**
     * Reader of the document.
     */
    private final XMLStreamReader xml;

    /**
     * Helpers to read elements.
     */
    private final COLLADAXml parser;

    /**
     * Sources of all animations by identifier.
     */
    private final Map<String, Source> sources = new HashMap<>();

    /**
     * Samplers of all animations by identifier.
     */
    private final Map<String, Sampler> samplers = new HashMap<>();

    /**
     * Animations of the libraries.
     */
    private final List<AnimationNode> animations = new ArrayList<>();

    /**
     * All animations that have an identifier.
     */
    private final Map<String, AnimationNode> animationsById = new HashMap<>();

    /**
     * Clips.
     */
    private final List<Clip> clips = new ArrayList<>();

    /**
     * Distinct names that have been read, so that each one is held only once.
     */
    private final Map<String, String> names = new HashMap<>();

    /**
     * Numbers of the sources that have been extracted with their accessor, by identifier of the source.
     */
    private final Map<String, double[]> numberData = new HashMap<>();

    /**
     * Names of the sources that have been extracted with their accessor, by identifier of the source.
     */
    private final Map<String, String[]> nameData = new HashMap<>();

    /**
     * Keyframes of the samplers that have been resolved.
     */
    private final Map<Sampler, Keyframes> keyframes = new HashMap<>();

    /**
     * Number of numbers and names read.
     */
    private long valuesRead;

    /**
     * Total number of values of the resolved keyframes.
     */
    private long keyframeValues;

    /**
     * Constructor.
     *
     * @param xml    reader of the document.
     * @param parser helpers that use the same reader.
     */
    COLLADAAnimationParser(final XMLStreamReader xml, final COLLADAXml parser) {
        this.xml = xml;
        this.parser = parser;
    }

    /**
     * Reads a {@code library_animations}. The reader must be at its start tag, and is left at its end tag.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if a number or an attribute is malformed, a reference is to another document, a
     *                               name is too long, or animations are nested too deep.
     */
    void readAnimations() throws XMLStreamException, GeometryDataException {
        while (parser.nextChild()) {
            if (ANIMATION.equals(xml.getLocalName())) {
                animations.add(readAnimation(1));
            } else {
                parser.skip();
            }
        }
    }

    /**
     * Reads a {@code library_animation_clips}. The reader must be at its start tag, and is left at its end tag.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the start or end of a clip is not a finite number, or a reference is to
     *                               another document.
     */
    void readClips() throws XMLStreamException, GeometryDataException {
        while (parser.nextChild()) {
            if ("animation_clip".equals(xml.getLocalName())) {
                clips.add(readClip());
            } else {
                parser.skip();
            }
        }
    }

    /**
     * Gets the animations of the libraries, each one with its nested animations.
     *
     * @return animations, in the order of the document.
     */
    List<AnimationNode> getAnimations() {
        return List.copyOf(animations);
    }

    /**
     * Gets the clips.
     *
     * @return clips, in the order of the document.
     */
    List<Clip> getClips() {
        return List.copyOf(clips);
    }

    /**
     * Gets an animation, at any depth, such as one that a clip instances.
     *
     * @param id identifier of the animation.
     * @return the animation.
     * @throws GeometryDataException if there is no animation with that identifier.
     */
    AnimationNode getAnimation(final String id) throws GeometryDataException {
        final var result = animationsById.get(id);
        if (result == null) {
            throw new GeometryDataException("There is no animation with id " + id);
        }
        return result;
    }

    /**
     * Gets the keyframes of the sampler of a channel. Equal samplers give the same instance, and samplers that use
     * the same source share its array, so arrays must not be modified.
     * <p>
     * Numbers of keyframes, tangents and interpolations are not compared, which is done by
     * {@link COLLADACurveBuilder}.
     *
     * @param channel channel.
     * @return the keyframes.
     * @throws GeometryDataException if the sampler or a source does not exist, the sampler has no input or output,
     *                               an accessor is missing or does not fit its array, a source has values of the
     *                               wrong kind, times or interpolations have more than one value per keyframe, or
     *                               the keyframes of all samplers are too large for the size of the document.
     */
    Keyframes getKeyframes(final Channel channel) throws GeometryDataException {
        final var label = ANIMATION_PREFIX + channel.animation();
        final var sampler = channel.sampler() == null ? null : samplers.get(channel.sampler());
        if (sampler == null) {
            throw new GeometryDataException(label + ": there is no sampler " + channel.sampler());
        }
        var result = keyframes.get(sampler);
        if (result == null) {
            result = resolve(label, sampler);
            keyframes.put(sampler, result);
        }
        return result;
    }

    /**
     * Reads an {@code animation} with its sources, samplers, channels and nested animations.
     *
     * @param depth depth of the animation, which is 1 for those of the library.
     * @return the animation.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if it is not valid.
     */
    private AnimationNode readAnimation(final int depth) throws XMLStreamException, GeometryDataException {
        if (depth > MAX_ANIMATION_DEPTH) {
            throw new GeometryDataException("Animations are nested deeper than " + MAX_ANIMATION_DEPTH);
        }
        final var id = xml.getAttributeValue(null, ID);
        final var name = xml.getAttributeValue(null, NAME);
        final var label = label(id, name);
        final var channels = new ArrayList<Channel>();
        final var children = new ArrayList<AnimationNode>();
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case ANIMATION -> children.add(readAnimation(depth + 1));
                case SOURCE -> readSource();
                case "sampler" -> readSampler();
                case "channel" -> readChannel(label, channels);
                default -> parser.skip();
            }
        }
        final var result = new AnimationNode(id, name, channels, children);
        if (id != null) {
            animationsById.put(id, result);
        }
        return result;
    }

    /**
     * Reads a {@code source}. One without identifier cannot be referred to, and is only parsed.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if it is not valid.
     */
    private void readSource() throws XMLStreamException, GeometryDataException {
        final var id = xml.getAttributeValue(null, ID);
        double[] numbers = null;
        String[] sourceNames = null;
        Accessor accessor = null;
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case "float_array" -> numbers = readFloatArray();
                case "Name_array" -> sourceNames = readNameArray();
                case "technique_common" -> accessor = readTechnique(accessor);
                default -> parser.skip();
            }
        }
        if (id != null) {
            sources.put(id, new Source(numbers, sourceNames, accessor));
        }
    }

    /**
     * Reads the numbers of a {@code float_array}.
     *
     * @return the numbers.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if a number is malformed.
     */
    private double[] readFloatArray() throws XMLStreamException, GeometryDataException {
        final var sink = new GrowingSink();
        parser.readText(new NumberTokenizer(sink, false));
        valuesRead += sink.count;
        return Arrays.copyOf(sink.values, sink.count);
    }

    /**
     * Reads the names of a {@code Name_array}, without holding its whole text.
     *
     * @return the names.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if a name is too long.
     */
    private String[] readNameArray() throws XMLStreamException, GeometryDataException {
        final var result = new ArrayList<String>();
        final var token = new StringBuilder();
        while (xml.hasNext()) {
            final var event = xml.next();
            if (event == XMLStreamConstants.END_ELEMENT) {
                break;
            }
            if (event == XMLStreamConstants.START_ELEMENT) {
                parser.skip();
            } else if (COLLADAXml.isText(event)) {
                splitNames(token, result);
            }
        }
        addName(token, result);
        valuesRead += result.size();
        return result.toArray(String[]::new);
    }

    /**
     * Splits the text of the current event into names. A name can continue in the next event.
     *
     * @param token  characters of the name being read.
     * @param result names.
     * @throws GeometryDataException if a name is too long.
     */
    private void splitNames(final StringBuilder token, final List<String> result) throws GeometryDataException {
        final var chars = xml.getTextCharacters();
        final var start = xml.getTextStart();
        final var end = start + xml.getTextLength();
        for (var i = start; i < end; i++) {
            if (chars[i] <= ' ') {
                addName(token, result);
            } else {
                if (token.length() == MAX_NAME_LENGTH) {
                    throw new GeometryDataException("A name is longer than " + MAX_NAME_LENGTH + " characters");
                }
                token.append(chars[i]);
            }
        }
    }

    /**
     * Adds the name being read, if any.
     *
     * @param token  characters of the name, which are removed.
     * @param result names.
     */
    private void addName(final StringBuilder token, final List<String> result) {
        if (!token.isEmpty()) {
            result.add(names.computeIfAbsent(token.toString(), name -> name));
            token.setLength(0);
        }
    }

    /**
     * Reads the accessor of a common technique.
     *
     * @param current accessor read before, or null.
     * @return the accessor, or the current one if there is none.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if an attribute is not a non-negative integer.
     */
    private Accessor readTechnique(final Accessor current) throws XMLStreamException, GeometryDataException {
        var result = current;
        while (parser.nextChild()) {
            if ("accessor".equals(xml.getLocalName())) {
                result = readAccessor();
            } else {
                parser.skip();
            }
        }
        return result;
    }

    /**
     * Reads an {@code accessor}.
     *
     * @return the accessor.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if an attribute is not a non-negative integer.
     */
    private Accessor readAccessor() throws XMLStreamException, GeometryDataException {
        final var count = parser.intAttribute("count", -1);
        final var offset = parser.intAttribute("offset", 0);
        final var stride = parser.intAttribute("stride", 1);
        var components = 0L;
        while (parser.nextChild()) {
            if ("param".equals(xml.getLocalName())) {
                components += sizeOf(xml.getAttributeValue(null, "type"));
            }
            parser.skip();
        }
        return new Accessor(count, offset, stride, components == 0L ? stride : components);
    }

    /**
     * Reads a {@code sampler}. One without identifier cannot be referred to.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if a reference is to another document.
     */
    private void readSampler() throws XMLStreamException, GeometryDataException {
        final var id = xml.getAttributeValue(null, ID);
        String input = null;
        String output = null;
        String interpolation = null;
        String inTangent = null;
        String outTangent = null;
        while (parser.nextChild()) {
            if ("input".equals(xml.getLocalName())) {
                final var semantic = xml.getAttributeValue(null, "semantic");
                final var source = COLLADAXml.reference(xml.getAttributeValue(null, SOURCE));
                switch (semantic == null ? "" : semantic) {
                    case "INPUT" -> input = source;
                    case "OUTPUT" -> output = source;
                    case "INTERPOLATION" -> interpolation = source;
                    case "IN_TANGENT" -> inTangent = source;
                    case "OUT_TANGENT" -> outTangent = source;
                    default -> {
                        // other semantics, such as those of extrapolation, are not used
                    }
                }
            }
            parser.skip();
        }
        if (id != null) {
            samplers.put(id, new Sampler(input, output, interpolation, inTangent, outTangent));
        }
    }

    /**
     * Reads a {@code channel}. One without target animates nothing and is not kept.
     *
     * @param animation label of the animation of the channel.
     * @param channels  channels of the animation.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if the sampler is in another document.
     */
    private void readChannel(final String animation, final List<Channel> channels)
            throws XMLStreamException, GeometryDataException {
        final var sampler = COLLADAXml.reference(xml.getAttributeValue(null, SOURCE));
        final var target = xml.getAttributeValue(null, "target");
        if (target != null && !target.isBlank()) {
            channels.add(new Channel(animation, sampler, target.trim()));
        }
        parser.skip();
    }

    /**
     * Reads an {@code animation_clip}.
     *
     * @return the clip.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if it is not valid.
     */
    private Clip readClip() throws XMLStreamException, GeometryDataException {
        final var name = xml.getAttributeValue(null, NAME);
        final var id = xml.getAttributeValue(null, ID);
        final var start = xml.getAttributeValue(null, "start");
        final var end = xml.getAttributeValue(null, "end");
        final var startTime = start == null ? 0.0 : COLLADAXml.parseDouble(start);
        final var endTime = end == null ? Double.NaN : COLLADAXml.parseDouble(end);
        final var instances = new ArrayList<String>();
        while (parser.nextChild()) {
            if ("instance_animation".equals(xml.getLocalName())) {
                final var url = COLLADAXml.reference(xml.getAttributeValue(null, "url"));
                if (url != null) {
                    instances.add(url);
                }
            }
            parser.skip();
        }
        return new Clip(name == null ? id : name, startTime, endTime, instances);
    }

    /**
     * Obtains the keyframes of a sampler from its sources.
     *
     * @param label   label of the animation, for error messages.
     * @param sampler sampler.
     * @return the keyframes.
     * @throws GeometryDataException if the sources are not valid or keyframes become too large.
     */
    private Keyframes resolve(final String label, final Sampler sampler) throws GeometryDataException {
        if (sampler.input() == null || sampler.output() == null) {
            throw new GeometryDataException(label + ": a sampler needs INPUT and OUTPUT");
        }
        final var times = numbers(label, sampler.input());
        if (accessor(label, sampler.input()).components() != 1L) {
            throw new GeometryDataException(label + SOURCE_PREFIX + sampler.input()
                    + " must have one time per keyframe");
        }
        final var outputs = numbers(label, sampler.output());
        final var stride = (int) accessor(label, sampler.output()).components();
        final var interpolations = sampler.interpolation() == null ? null : names(label, sampler.interpolation());
        final var inTangents = tangents(label, sampler.inTangent());
        final var outTangents = tangents(label, sampler.outTangent());

        keyframeValues += (long) times.length + outputs.length
                + (interpolations == null ? 0 : interpolations.length)
                + (inTangents == null ? 0 : inTangents.values().length)
                + (outTangents == null ? 0 : outTangents.values().length);
        if (keyframeValues > MIN_KEYFRAME_VALUES + KEYFRAME_VALUES_FACTOR * valuesRead) {
            throw new GeometryDataException(label + ": keyframes of all samplers are too large for the document");
        }
        return new Keyframes(times, outputs, stride, interpolations, inTangents, outTangents);
    }

    /**
     * Gets the tangents of a source.
     *
     * @param label label of the animation.
     * @param id    identifier of the source, or null.
     * @return the tangents, or null if there is no source.
     * @throws GeometryDataException if the source is not valid.
     */
    private COLLADACurveBuilder.Tangents tangents(final String label, final String id) throws GeometryDataException {
        if (id == null) {
            return null;
        }
        final var values = numbers(label, id);
        return new COLLADACurveBuilder.Tangents(values, (int) accessor(label, id).components());
    }

    /**
     * Gets a source.
     *
     * @param label label of the animation.
     * @param id    identifier of the source.
     * @return the source.
     * @throws GeometryDataException if it does not exist.
     */
    private Source source(final String label, final String id) throws GeometryDataException {
        final var result = sources.get(id);
        if (result == null) {
            throw new GeometryDataException(label + ": there is no source " + id);
        }
        return result;
    }

    /**
     * Gets the accessor of a source.
     *
     * @param label label of the animation.
     * @param id    identifier of the source.
     * @return the accessor.
     * @throws GeometryDataException if the source or its accessor does not exist.
     */
    private Accessor accessor(final String label, final String id) throws GeometryDataException {
        final var result = source(label, id).accessor();
        if (result == null) {
            throw new GeometryDataException(label + SOURCE_PREFIX + id + " has no accessor");
        }
        return result;
    }

    /**
     * Gets the numbers that the accessor of a source reads.
     *
     * @param label label of the animation.
     * @param id    identifier of the source.
     * @return the numbers, which are those of the array if the accessor reads all of them in order.
     * @throws GeometryDataException if the source is not valid.
     */
    private double[] numbers(final String label, final String id) throws GeometryDataException {
        var result = numberData.get(id);
        if (result != null) {
            return result;
        }
        final var array = source(label, id).numbers();
        final var accessor = accessor(label, id);
        if (array == null) {
            throw new GeometryDataException(label + SOURCE_PREFIX + id + " has no float_array");
        }
        final var size = check(label, id, accessor, array.length);
        final var components = (int) accessor.components();
        if (accessor.offset() == 0 && accessor.stride() == components && array.length == size) {
            result = array;
        } else {
            result = new double[size];
            for (var i = 0; i < accessor.count(); i++) {
                System.arraycopy(array, accessor.offset() + i * accessor.stride(), result, i * components,
                        components);
            }
        }
        numberData.put(id, result);
        return result;
    }

    /**
     * Gets the names that the accessor of a source reads, one for each element.
     *
     * @param label label of the animation.
     * @param id    identifier of the source.
     * @return the names.
     * @throws GeometryDataException if the source is not valid.
     */
    private String[] names(final String label, final String id) throws GeometryDataException {
        var result = nameData.get(id);
        if (result != null) {
            return result;
        }
        final var array = source(label, id).names();
        final var accessor = accessor(label, id);
        if (array == null) {
            throw new GeometryDataException(label + SOURCE_PREFIX + id + " has no Name_array");
        }
        final var size = check(label, id, accessor, array.length);
        if (accessor.components() != 1L) {
            throw new GeometryDataException(label + SOURCE_PREFIX + id + " must have one name per keyframe");
        }
        if (accessor.offset() == 0 && accessor.stride() == 1 && array.length == size) {
            result = array;
        } else {
            result = new String[size];
            for (var i = 0; i < size; i++) {
                result[i] = array[accessor.offset() + i * accessor.stride()];
            }
        }
        nameData.put(id, result);
        return result;
    }

    /**
     * Checks that an accessor fits its array.
     *
     * @param label    label of the animation.
     * @param id       identifier of the source.
     * @param accessor accessor.
     * @param length   length of the array.
     * @return number of values the accessor reads.
     * @throws GeometryDataException if it does not fit.
     */
    private static int check(final String label, final String id, final Accessor accessor, final int length)
            throws GeometryDataException {
        final var count = accessor.count();
        final var stride = accessor.stride();
        final var components = accessor.components();
        if (count < 0 || stride < 1 || components > stride
                || (count > 0 && accessor.offset() + (count - 1L) * stride + components > length)) {
            throw new GeometryDataException(label + SOURCE_PREFIX + id + " has a wrong accessor: count " + count
                    + ", offset " + accessor.offset() + ", stride " + stride + ", values per element " + components
                    + ", array length " + length);
        }
        // not greater than the length of the array, because components is not greater than stride
        return (int) (count * components);
    }

    /**
     * Gets the number of values of a parameter of an accessor.
     *
     * @param type type of the parameter, or null.
     * @return number of values.
     */
    private static int sizeOf(final String type) {
        return switch (type == null ? "" : type) {
            case "float2" -> 2;
            case "float3" -> FLOAT3_SIZE;
            case "float4", "float2x2" -> FLOAT4_SIZE;
            case "float3x3" -> FLOAT3X3_SIZE;
            case "float3x4", "float4x3" -> FLOAT3X4_SIZE;
            case "float4x4" -> FLOAT4X4_SIZE;
            default -> 1;
        };
    }

    /**
     * Gets the text that identifies an animation in messages.
     *
     * @param id   identifier, or null.
     * @param name name, or null.
     * @return identifier, or else name.
     */
    private static String label(final String id, final String name) {
        if (id != null) {
            return id;
        }
        return name != null ? name : "without id";
    }

    /**
     * An animation of the tree.
     *
     * @param id         identifier, or null.
     * @param name       name, or null.
     * @param channels   its own channels.
     * @param animations nested animations.
     */
    record AnimationNode(String id, String name, List<Channel> channels, List<AnimationNode> animations) {

        /**
         * Copies the lists.
         */
        AnimationNode {
            channels = List.copyOf(channels);
            animations = List.copyOf(animations);
        }
    }

    /**
     * A channel of an animation.
     *
     * @param animation identifier of its animation, or else its name, for messages.
     * @param sampler   identifier of the sampler, or null.
     * @param target    target of the channel, as in the document.
     */
    record Channel(String animation, String sampler, String target) {
    }

    /**
     * A clip.
     *
     * @param name       name, or else identifier, or null.
     * @param start      start time in seconds, 0 if it is not given.
     * @param end        end time in seconds, or NaN if it is not given. It can be lower than the start.
     * @param animations identifiers of the instanced animations.
     */
    record Clip(String name, double start, double end, List<String> animations) {

        /**
         * Copies the list.
         */
        Clip {
            animations = List.copyOf(animations);
        }
    }

    /**
     * Keyframes of a sampler, as {@link COLLADACurveBuilder#build} takes them. Arrays are shared and not copied.
     *
     * @param times          times of the keyframes in seconds.
     * @param outputs        values of the keyframes, {@code stride} for each one.
     * @param stride         number of values of each keyframe.
     * @param interpolations name of the interpolation of each keyframe, or null.
     * @param inTangents     incoming tangents, or null.
     * @param outTangents    outgoing tangents, or null.
     */
    record Keyframes(double[] times, double[] outputs, int stride, String[] interpolations,
                     COLLADACurveBuilder.Tangents inTangents, COLLADACurveBuilder.Tangents outTangents) {
    }

    /**
     * Collects numbers in an array that grows with them.
     */
    private static final class GrowingSink implements NumberTokenizer.Sink {

        /**
         * Values.
         */
        private double[] values = new double[INITIAL_CAPACITY];

        /**
         * Number of values received.
         */
        private int count;

        @Override
        public void onLong(final long value) throws GeometryDataException {
            add(value);
        }

        @Override
        public void onDouble(final double value) throws GeometryDataException {
            add(value);
        }

        /**
         * Adds a value.
         *
         * @param value value.
         * @throws GeometryDataException if there are too many values for an array.
         */
        private void add(final double value) throws GeometryDataException {
            if (count == values.length) {
                if (count == MAX_ARRAY_LENGTH) {
                    throw new GeometryDataException("Too many numbers in an array of an animation");
                }
                values = Arrays.copyOf(values, (int) Math.min(MAX_ARRAY_LENGTH, 2L * count));
            }
            values[count++] = value;
        }
    }

    /**
     * A source of data of samplers.
     *
     * @param numbers  numbers of its {@code float_array}, or null.
     * @param names    names of its {@code Name_array}, or null.
     * @param accessor its accessor, or null.
     */
    private record Source(double[] numbers, String[] names, Accessor accessor) {
    }

    /**
     * An accessor of a source.
     *
     * @param count      number of elements, or -1 if it is not given.
     * @param offset     index of the first value.
     * @param stride     number of values from an element to the next.
     * @param components number of values of each element.
     */
    private record Accessor(int count, int offset, int stride, long components) {
    }

    /**
     * Identifiers of the sources of a sampler, each of which can be null.
     *
     * @param input         times.
     * @param output        values.
     * @param interpolation interpolations.
     * @param inTangent     incoming tangents.
     * @param outTangent    outgoing tangents.
     */
    private record Sampler(String input, String output, String interpolation, String inTangent, String outTangent) {
    }
}
