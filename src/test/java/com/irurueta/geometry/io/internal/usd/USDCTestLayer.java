/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the bytes of a USDC layer for the tests, with what {@code usdcat} cannot write too: wrong trees of prims,
 * array edits or animation blocks.
 */
public final class USDCTestLayer {

    /**
     * Bit of a header of a list operation that says that it is explicit.
     */
    static final int EXPLICIT = 0x01;

    /**
     * Bit of the explicit items of a list operation.
     */
    static final int EXPLICIT_ITEMS = 0x02;

    /**
     * Bit of the added items.
     */
    static final int ADDED = 0x04;

    /**
     * Bit of the deleted items.
     */
    static final int DELETED = 0x08;

    /**
     * Bit of the ordered items.
     */
    static final int ORDERED = 0x10;

    /**
     * Bit of the prepended items.
     */
    static final int PREPENDED = 0x20;

    /**
     * Bit of the appended items.
     */
    static final int APPENDED = 0x40;

    /**
     * Mask of the bits of an inlined value.
     */
    private static final long INT_MASK = 0xFFFFFFFFL;

    /**
     * Jump of a path without child or sibling.
     */
    private static final int JUMP_LEAF = -2;

    /**
     * Tokens.
     */
    private final List<String> tokens = new ArrayList<>(List.of(";-)"));

    /**
     * Tokens of the strings.
     */
    private final List<Integer> strings = new ArrayList<>();

    /**
     * Parent of each path.
     */
    private final List<Integer> parents = new ArrayList<>(List.of(-1));

    /**
     * Element token of each path, negative for properties.
     */
    private final List<Integer> elements = new ArrayList<>(List.of(0));

    /**
     * Paths by their text.
     */
    private final Map<String, Integer> paths = new LinkedHashMap<>(Map.of("/", 0));

    /**
     * Specs: type and fields of each path that has one.
     */
    private final Map<Integer, Spec> specs = new LinkedHashMap<>();

    /**
     * Values that are not inlined, which are written after the header.
     */
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();

    /**
     * Constructor of a layer with only the pseudo-root.
     */
    public USDCTestLayer() {
        specs.put(0, new Spec(USDCStructure.SPEC_PSEUDO_ROOT, new LinkedHashMap<>()));
    }

    /**
     * Adds a spec, and the paths that lead to it. Adding it again replaces its fields.
     *
     * @param path   path, such as {@code /a/b} for a prim or {@code /a/b.c} for a property.
     * @param type   type of the spec.
     * @param fields names and representations of the values, alternated.
     * @return this.
     */
    public USDCTestLayer spec(final String path, final int type, final Object... fields) {
        final var map = new LinkedHashMap<String, Long>();
        for (var i = 0; i < fields.length; i += 2) {
            map.put((String) fields[i], (Long) fields[i + 1]);
        }
        specs.put(path(path), new Spec(type, map));
        return this;
    }

    /**
     * Adds a defined prim, with the fields of its specifier.
     *
     * @param path   path.
     * @param fields other fields.
     * @return this.
     */
    public USDCTestLayer prim(final String path, final Object... fields) {
        final var all = new ArrayList<>(List.<Object>of("specifier", inlined(USDCValueRep.TYPE_SPECIFIER, 0)));
        all.addAll(Arrays.asList(fields));
        return spec(path, USDCStructure.SPEC_PRIM, all.toArray());
    }

    /**
     * Gets the index of a path, which is added with its ancestors.
     *
     * @param path path.
     * @return index.
     */
    public int path(final String path) {
        final var known = paths.get(path);
        if (known != null) {
            return known;
        }
        final var dot = path.lastIndexOf('.');
        final var slash = path.lastIndexOf('/');
        final var property = dot > slash;
        final var split = property ? dot : slash;
        final var parent = split == 0 ? 0 : path(path.substring(0, split));
        final var element = token(path.substring(split + 1));
        final var index = parents.size();
        parents.add(parent);
        elements.add(property ? -element : element);
        paths.put(path, index);
        return index;
    }

    /**
     * Gets the index of a token.
     *
     * @param text token.
     * @return index.
     */
    public int token(final String text) {
        if (!tokens.contains(text)) {
            tokens.add(text);
        }
        return tokens.indexOf(text);
    }

    /**
     * Builds an inlined value.
     *
     * @param type    type.
     * @param payload bits.
     * @return representation.
     */
    public long inlined(final int type, final long payload) {
        return USDCValueRep.of(type, USDCValueRep.INLINED_BIT, payload);
    }

    /**
     * Builds a token.
     *
     * @param text token.
     * @return representation.
     */
    public long tokenValue(final String text) {
        return inlined(USDCValueRep.TYPE_TOKEN, token(text));
    }

    /**
     * Builds an inlined string index, of a string or a path expression.
     *
     * @param type type.
     * @param text text.
     * @return representation.
     */
    public long stringValue(final int type, final String text) {
        return inlined(type, string(text));
    }

    /**
     * Builds a variability that is uniform.
     *
     * @return representation.
     */
    public long uniform() {
        return inlined(USDCValueRep.TYPE_VARIABILITY, 1);
    }

    /**
     * Builds a boolean.
     *
     * @param value value.
     * @return representation.
     */
    public long bool(final boolean value) {
        return inlined(USDCValueRep.TYPE_BOOL, value ? 1 : 0);
    }

    /**
     * Builds an integer.
     *
     * @param value value.
     * @return representation.
     */
    public long intValue(final int value) {
        return inlined(USDCValueRep.TYPE_INT, value & INT_MASK);
    }

    /**
     * Builds a float.
     *
     * @param value value.
     * @return representation.
     */
    public long floatValue(final float value) {
        return inlined(USDCValueRep.TYPE_FLOAT, Float.floatToIntBits(value) & INT_MASK);
    }

    /**
     * Builds a double.
     *
     * @param value value.
     * @return representation.
     */
    public long doubleValue(final double value) {
        return outOfLine(USDCValueRep.TYPE_DOUBLE, 0, bytes(Long.BYTES).putDouble(value));
    }

    /**
     * Builds an array of floats.
     *
     * @param values values.
     * @return representation.
     */
    public long floats(final float... values) {
        final var buffer = bytes(Long.BYTES + values.length * Float.BYTES).putLong(values.length);
        for (final var value : values) {
            buffer.putFloat(value);
        }
        return outOfLine(USDCValueRep.TYPE_FLOAT, USDCValueRep.ARRAY_BIT, buffer);
    }

    /**
     * Builds an array of integers.
     *
     * @param values values.
     * @return representation.
     */
    public long ints(final int... values) {
        final var buffer = bytes(Long.BYTES + values.length * Integer.BYTES).putLong(values.length);
        for (final var value : values) {
            buffer.putInt(value);
        }
        return outOfLine(USDCValueRep.TYPE_INT, USDCValueRep.ARRAY_BIT, buffer);
    }

    /**
     * Builds an array of token, string or path expression indexes.
     *
     * @param type   type of the elements.
     * @param values texts.
     * @return representation.
     */
    public long indexes(final int type, final String... values) {
        final var buffer = bytes(Long.BYTES + values.length * Integer.BYTES).putLong(values.length);
        for (final var value : values) {
            buffer.putInt(type == USDCValueRep.TYPE_TOKEN ? token(value) : string(value));
        }
        return outOfLine(type, USDCValueRep.ARRAY_BIT, buffer);
    }

    /**
     * Builds a vector of tokens.
     *
     * @param values tokens.
     * @return representation.
     */
    public long tokenVector(final String... values) {
        final var buffer = bytes(Long.BYTES + values.length * Integer.BYTES).putLong(values.length);
        for (final var value : values) {
            buffer.putInt(token(value));
        }
        return outOfLine(USDCValueRep.TYPE_TOKEN_VECTOR, 0, buffer);
    }

    /**
     * Builds a list operation of paths, with the same paths in each of its lists.
     *
     * @param header  header, with the bits of its lists.
     * @param targets paths of each list.
     * @return representation.
     */
    public long pathList(final int header, final String... targets) {
        final var lists = Integer.bitCount(header & ~EXPLICIT);
        final var buffer = bytes(1 + lists * (Long.BYTES + targets.length * Integer.BYTES)).put((byte) header);
        for (var i = 0; i < lists; i++) {
            buffer.putLong(targets.length);
            for (final var target : targets) {
                buffer.putInt(path(target));
            }
        }
        return outOfLine(USDCValueRep.TYPE_PATH_LIST_OP, 0, buffer);
    }

    /**
     * Builds a dictionary.
     *
     * @param entries keys and representations, alternated.
     * @return representation.
     */
    public long dictionary(final Object... entries) {
        final var count = entries.length / 2;
        final var buffer = bytes(Long.BYTES + count * (Integer.BYTES + 2 * Long.BYTES)).putLong(count);
        for (var i = 0; i < entries.length; i += 2) {
            buffer.putInt(string((String) entries[i])).putLong(Long.BYTES).putLong((Long) entries[i + 1]);
        }
        return outOfLine(USDCValueRep.TYPE_DICTIONARY, 0, buffer);
    }

    /**
     * Builds a dictionary whose only entry is the dictionary itself.
     *
     * @return representation.
     */
    public long selfDictionary() {
        final var position = (long) USDFormat.USDC_HEADER_SIZE + data.size();
        final var rep = USDCValueRep.of(USDCValueRep.TYPE_DICTIONARY, 0, position);
        final var buffer = bytes(Long.BYTES + Integer.BYTES + 2 * Long.BYTES).putLong(1).putInt(string("self"))
                .putLong(Long.BYTES).putLong(rep);
        data.writeBytes(buffer.array());
        return rep;
    }

    /**
     * Builds a value that no schema registers.
     *
     * @param nested representation of what it holds.
     * @return representation.
     */
    public long unregistered(final long nested) {
        return outOfLine(USDCValueRep.TYPE_UNREGISTERED_VALUE, 0,
                bytes(2 * Long.BYTES).putLong(Long.BYTES).putLong(nested));
    }

    /**
     * Builds a value that no schema registers whose offset is wrong.
     *
     * @return representation.
     */
    public long unregisteredWithWrongOffset() {
        return outOfLine(USDCValueRep.TYPE_UNREGISTERED_VALUE, 0, bytes(Long.BYTES).putLong(0));
    }

    /**
     * Builds relocates.
     *
     * @param count number of pairs, which are not written.
     * @return representation.
     */
    public long relocates(final int count) {
        return outOfLine(USDCValueRep.TYPE_RELOCATES, 0, bytes(Long.BYTES).putLong(count));
    }

    /**
     * Builds time samples.
     *
     * @param times times.
     * @param reps  representation of each value.
     * @return representation.
     */
    public long timeSamples(final double[] times, final long... reps) {
        final var vector = bytes(Long.BYTES + times.length * Double.BYTES).putLong(times.length);
        for (final var time : times) {
            vector.putDouble(time);
        }
        final var timesRep = outOfLine(USDCValueRep.TYPE_DOUBLE_VECTOR, 0, vector);
        final var buffer = bytes((4 + reps.length) * Long.BYTES).putLong(Long.BYTES).putLong(timesRep)
                .putLong(Long.BYTES).putLong(reps.length);
        for (final var rep : reps) {
            buffer.putLong(rep);
        }
        return outOfLine(USDCValueRep.TYPE_TIME_SAMPLES, 0, buffer);
    }

    /**
     * Builds the layer.
     *
     * @return bytes.
     */
    public byte[] build() {
        // paths are written depth first, with their children in the order in which they were added
        final var order = new ArrayList<Integer>();
        final var jumps = new ArrayList<Integer>();
        write(0, false, order, jumps);

        final var fieldTokens = new ArrayList<Integer>();
        final var fieldValues = new ArrayList<Long>();
        final var fieldSets = new ArrayList<Integer>();
        final var specPaths = new ArrayList<Integer>();
        final var specSets = new ArrayList<Integer>();
        final var specTypes = new ArrayList<Integer>();
        specs.forEach((path, spec) -> {
            specPaths.add(path);
            specSets.add(fieldSets.size());
            specTypes.add(spec.type);
            spec.fields.forEach((name, rep) -> {
                fieldSets.add(fieldTokens.size());
                fieldTokens.add(token(name));
                fieldValues.add(rep);
            });
            fieldSets.add(-1);
        });

        final var text = new StringBuilder();
        tokens.forEach(token -> text.append(token).append('\0'));
        final var tokenBytes = text.toString().getBytes(StandardCharsets.UTF_8);
        final var sections = new LinkedHashMap<String, ByteArrayOutputStream>();
        put(sections, USDCStructure.SECTION_TOKENS, tokens.size(), tokenBytes.length,
                USDCCompression.compressedSize(tokenBytes.length))
                .writeBytes(USDCCompression.compress(tokenBytes, 0, tokenBytes.length));

        final var stringBytes = bytes(strings.size() * Integer.BYTES);
        strings.forEach(stringBytes::putInt);
        put(sections, USDCStructure.SECTION_STRINGS, strings.size()).writeBytes(stringBytes.array());

        final var values = bytes(fieldValues.size() * Long.BYTES);
        fieldValues.forEach(values::putLong);
        final var fields = put(sections, USDCStructure.SECTION_FIELDS, fieldTokens.size());
        integers(fields, fieldTokens);
        fields.writeBytes(bytes(Long.BYTES).putLong(USDCCompression.compressedSize(values.capacity())).array());
        fields.writeBytes(USDCCompression.compress(values.array(), 0, values.capacity()));

        integers(put(sections, USDCStructure.SECTION_FIELDSETS, fieldSets.size()), fieldSets);

        final var pathSection = put(sections, USDCStructure.SECTION_PATHS, parents.size(), order.size());
        integers(pathSection, order);
        integers(pathSection, order.stream().map(elements::get).toList());
        integers(pathSection, jumps);

        final var specSection = put(sections, USDCStructure.SECTION_SPECS, specPaths.size());
        integers(specSection, specPaths);
        integers(specSection, specSets);
        integers(specSection, specTypes);

        final var body = new ByteArrayOutputStream();
        body.writeBytes(data.toByteArray());
        final var toc = new ByteArrayOutputStream();
        toc.writeBytes(bytes(Long.BYTES).putLong(sections.size()).array());
        sections.forEach((name, section) -> {
            toc.writeBytes(Arrays.copyOf(name.getBytes(StandardCharsets.US_ASCII),
                    USDCStructure.SECTION_NAME_BYTES));
            toc.writeBytes(bytes(2 * Long.BYTES).putLong((long) USDFormat.USDC_HEADER_SIZE + body.size())
                    .putLong(section.size()).array());
            body.writeBytes(section.toByteArray());
        });

        final var result = bytes(USDFormat.USDC_HEADER_SIZE + body.size() + toc.size());
        result.put(USDFormat.USDC_MAGIC.getBytes(StandardCharsets.US_ASCII))
                .put(new byte[]{0, 8, 0, 0, 0, 0, 0, 0}).putLong((long) USDFormat.USDC_HEADER_SIZE + body.size())
                .position(USDFormat.USDC_HEADER_SIZE).put(body.toByteArray()).put(toc.toByteArray());
        return result.array();
    }

    /**
     * Gets the index of a string, which is added.
     *
     * @param text string.
     * @return index.
     */
    private int string(final String text) {
        strings.add(token(text));
        return strings.size() - 1;
    }

    /**
     * Adds the bytes of a value.
     *
     * @param type   type.
     * @param flags  flags of the representation.
     * @param buffer bytes.
     * @return representation.
     */
    private long outOfLine(final int type, final long flags, final ByteBuffer buffer) {
        final var position = (long) USDFormat.USDC_HEADER_SIZE + data.size();
        data.writeBytes(buffer.array());
        return USDCValueRep.of(type, flags, position);
    }

    /**
     * Adds a path and its descendants to the tree of paths.
     *
     * @param path    path.
     * @param sibling true if it has a following sibling.
     * @param order   paths in the order in which they are written.
     * @param jumps   jump of each one.
     */
    private void write(final int path, final boolean sibling, final List<Integer> order, final List<Integer> jumps) {
        final var children = new ArrayList<Integer>();
        for (var i = 1; i < parents.size(); i++) {
            if (parents.get(i) == path) {
                children.add(i);
            }
        }
        final var entry = order.size();
        order.add(path);
        jumps.add(0);
        for (var i = 0; i < children.size(); i++) {
            write(children.get(i), i < children.size() - 1, order, jumps);
        }
        if (children.isEmpty()) {
            jumps.set(entry, sibling ? 0 : JUMP_LEAF);
        } else {
            jumps.set(entry, sibling ? order.size() - entry : -1);
        }
    }

    /**
     * Creates a little-endian buffer.
     *
     * @param size size.
     * @return buffer.
     */
    private static ByteBuffer bytes(final int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Starts a section with some counts.
     *
     * @param sections sections.
     * @param name     name.
     * @param counts   counts at its start.
     * @return the section.
     */
    private static ByteArrayOutputStream put(final Map<String, ByteArrayOutputStream> sections, final String name,
                                             final long... counts) {
        final var section = new ByteArrayOutputStream();
        for (final var count : counts) {
            section.writeBytes(bytes(Long.BYTES).putLong(count).array());
        }
        sections.put(name, section);
        return section;
    }

    /**
     * Adds a block of compressed integers, preceded by its size.
     *
     * @param section section.
     * @param values  integers.
     */
    private static void integers(final ByteArrayOutputStream section, final List<Integer> values) {
        final var array = values.stream().mapToInt(Integer::intValue).toArray();
        section.writeBytes(bytes(Long.BYTES)
                .putLong(USDCCompression.compressedIntegersSize(array, array.length)).array());
        try {
            USDCCompression.compressIntegers(array, array.length, section);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Spec of a path.
     *
     * @param type   type.
     * @param fields representations by the name of the field.
     */
    private record Spec(int type, Map<String, Long> fields) {
    }
}
