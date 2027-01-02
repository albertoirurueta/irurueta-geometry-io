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

import com.irurueta.geometry.io.GeometryDataException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Parser of the text of a USDA layer that calls a {@link Handler} for what it finds.
 * <p>
 * It reads the subset of USDA that {@link USDALayerWriter} writes and the usual forms around it: the header
 * {@code #usda 1.0}, the metadata of the layer, prims ({@code def}, {@code over}, {@code class}) with their metadata,
 * attributes, connections ({@code .connect}), relationships and children. Numeric arrays are streamed value by value to
 * an {@link ArraySink} and never kept in memory. Other values (scalars, tuples, strings, short arrays and dictionaries)
 * are built in memory, with a limit on the number of elements of an array. The handler can skip the arrays that are not
 * numeric, which are then read without being stored and have no limit.
 * <p>
 * The time samples of an attribute ({@code .timeSamples}) are given to the {@link TimeSampleSink} of the handler, one
 * sample after another. The values of numeric types are streamed as those of numeric arrays, so a sample of any size,
 * such as a frame of the points of a mesh, is never kept in memory by this parser.
 * <p>
 * Values given to the handler are {@code null} ({@code None} or no value), {@link Long} (integer numbers),
 * {@link Double}, {@link String} (strings, tokens and other identifiers), {@link AssetPath}, {@link PrimPath},
 * {@link List} (tuples and arrays) and {@link Map} (dictionaries).
 * <p>
 * Well formed text that is not recognised is skipped, except for the constructs that change what the layer means and
 * are not supported: {@code variantSet}, {@code references}, {@code payload}, {@code inherits}, {@code specializes},
 * {@code subLayers} and variants, which raise a {@link GeometryDataException} that names them. So do the time samples
 * of an attribute that the handler does not accept, and those of a relationship. Which attributes are accepted,
 * skipped and rejected is decided by the handler (see {@link USDASceneReader}).
 */
final class USDAParser {

    /**
     * Maximum number of elements of an array that is built in memory.
     */
    static final int MAX_IN_MEMORY_ELEMENTS = 65_536;

    /**
     * Maximum depth of nested prims.
     */
    static final int MAX_PRIM_DEPTH = 256;

    /**
     * Maximum depth of nested values (tuples, arrays and dictionaries).
     */
    static final int MAX_VALUE_DEPTH = 32;

    /**
     * Receiver that a handler returns to skip the time samples of an attribute. They are read without being stored, so
     * their arrays have no limit of elements, but their text must be well formed.
     */
    static final TimeSampleSink SKIPPED_SAMPLES = new SkippedTimeSampleSink();

    /**
     * Names of metadata that are not supported.
     */
    static final Set<String> UNSUPPORTED_METADATA = Set.of("references", "payload", "inherits", "specializes",
            "subLayers", "variantSets", "variants", USDAParser.VARIANT_SET);

    /**
     * Suffix of the property that holds the connections of an attribute.
     */
    private static final String CONNECT_SUFFIX = "connect";

    /**
     * Suffix of the property that holds the time samples of an attribute.
     */
    private static final String TIME_SAMPLES_SUFFIX = "timeSamples";

    /**
     * Specifier of a prim definition.
     */
    private static final String DEF = "def";

    /**
     * Specifier of a prim override.
     */
    private static final String OVER = "over";

    /**
     * Specifier of a class prim.
     */
    private static final String CLASS = "class";

    /**
     * Keyword of a relationship.
     */
    private static final String REL = "rel";

    /**
     * Text of the quote that surrounds a found token.
     */
    private static final String QUOTE = "'";

    /**
     * Prefix of the message about an unsupported construct.
     */
    private static final String UNSUPPORTED_CONSTRUCT = "Unsupported construct: ";

    /**
     * Message about a missing path.
     */
    private static final String EXPECTED_PATH = "Expected a path";

    /**
     * Prefix of the message about values nested too deep.
     */
    private static final String NESTED_OVER_LIMIT = "Values nested over the limit of ";

    /**
     * List operation that adds.
     */
    private static final String ADD = "add";

    /**
     * List operation that appends.
     */
    private static final String APPEND = "append";

    /**
     * List operation that prepends.
     */
    private static final String PREPEND = "prepend";

    /**
     * List operation that deletes.
     */
    private static final String DELETE = "delete";

    /**
     * Keyword that reorders children or properties.
     */
    private static final String REORDER = "reorder";

    /**
     * Keyword that makes an attribute uniform.
     */
    private static final String UNIFORM = "uniform";

    /**
     * Keyword of a variant set.
     */
    private static final String VARIANT_SET = "variantSet";

    /**
     * Value that means no value.
     */
    private static final String NONE = "None";

    /**
     * Suffix of the type of an array.
     */
    private static final String ARRAY_SUFFIX = "[]";

    /**
     * Words that go before the name of metadata or properties to edit a list.
     */
    private static final Set<String> LIST_OPERATIONS = Set.of(ADD, APPEND, PREPEND, DELETE, REORDER);

    /**
     * Words that can go before the type of an attribute and mean nothing for the reader.
     */
    private static final Set<String> QUALIFIERS = Set.of("custom", "varying", "config", ADD, APPEND, PREPEND,
            DELETE);

    /**
     * Types whose values are numbers or tuples of numbers.
     */
    private static final Pattern NUMERIC_TYPE = Pattern.compile("(?:u?char|u?int(?:64)?|half|float|double|timecode"
            + "|(?:int|uint|float|double|half)[234]|(?:point|normal|vector|color|texCoord)[234][fdh]|quat[fdh]"
            + "|matrix[234]d)");

    /**
     * Tokenizer.
     */
    private final USDATokenizer tokenizer;

    /**
     * Handler called for what is found.
     */
    private final Handler handler;

    /**
     * Constructor.
     *
     * @param input   text of the layer, which is not closed.
     * @param handler handler to call.
     */
    USDAParser(final InputStream input, final Handler handler) {
        this(input, handler, USDATokenizer.DEFAULT_BUFFER_SIZE);
    }

    /**
     * Constructor.
     *
     * @param input      text of the layer, which is not closed.
     * @param handler    handler to call.
     * @param bufferSize size of the buffer of the tokenizer.
     */
    USDAParser(final InputStream input, final Handler handler, final int bufferSize) {
        this.tokenizer = new USDATokenizer(input, bufferSize);
        this.handler = handler;
    }

    /**
     * Parses a text that only has a value, such as the source text that a binary layer keeps for a value that no
     * schema registers.
     *
     * @param source text of the value.
     * @return the value, as {@link #parse()} gives it to the handler.
     * @throws IOException           never, as the text is in memory.
     * @throws GeometryDataException if the text is not a single value or it is over a limit.
     */
    static Object parseSource(final String source) throws IOException, GeometryDataException {
        final var bytes = source.getBytes(StandardCharsets.UTF_8);
        final var parser = new USDAParser(new ByteArrayInputStream(bytes), null);
        final var value = parser.parseValue(0);
        if (parser.tokenizer.peek() != USDATokenizer.Token.END) {
            throw parser.unexpected("the end of the value");
        }
        return value;
    }

    /**
     * Parses the layer.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is not a USDA layer, is malformed, or uses an unsupported construct.
     */
    void parse() throws IOException, GeometryDataException {
        checkHeader(tokenizer.readFirstLine());
        if (isPunctuation('(')) {
            final var metadata = parseMetadata();
            for (final var entry : metadata.entrySet()) {
                handler.layerMetadata(entry.getKey(), entry.getValue());
            }
        }
        while (true) {
            final var kind = tokenizer.peek();
            if (kind == USDATokenizer.Token.END) {
                return;
            }
            if (kind != USDATokenizer.Token.IDENTIFIER) {
                throw unexpected("a prim");
            }
            final var word = tokenizer.getText();
            tokenizer.consume();
            if (isSpecifier(word)) {
                parsePrim(word, 0);
            } else if (REORDER.equals(word)) {
                skipReorder();
            } else {
                throw tokenizer.errorAtToken("Expected a prim but found " + QUOTE + word + QUOTE);
            }
        }
    }

    /**
     * Gets the line being read, to tell where a handler found something it cannot accept.
     *
     * @return line, starting at 1.
     */
    long getLine() {
        return tokenizer.getLine();
    }

    /**
     * Checks whether the values of a type are numbers.
     *
     * @param type type, with {@code []} for arrays.
     * @return true if they are.
     */
    static boolean isNumeric(final String type) {
        final var length = type.endsWith(ARRAY_SUFFIX) ? type.length() - ARRAY_SUFFIX.length() : type.length();
        return NUMERIC_TYPE.matcher(type.substring(0, length)).matches();
    }

    /**
     * Checks the first line.
     *
     * @param header first line.
     * @throws GeometryDataException if it is not the header of a supported layer.
     */
    private void checkHeader(final String header) throws GeometryDataException {
        final var parts = header.trim().split("\\s+");
        if (!parts[0].equals(USDFormat.USDA_MAGIC)) {
            throw tokenizer.errorAtToken("Not a USDA layer: the first line must be " + QUOTE + USDFormat.USDA_HEADER
                    + QUOTE);
        }
        if (parts.length < 2 || !parts[1].equals(USDFormat.USDA_VERSION)) {
            throw tokenizer.errorAtToken("Unsupported USDA version, expected " + USDFormat.USDA_VERSION);
        }
    }

    /**
     * Parses a prim after its specifier.
     *
     * @param specifier specifier.
     * @param depth     depth of the prim.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void parsePrim(final String specifier, final int depth) throws IOException, GeometryDataException {
        if (depth >= MAX_PRIM_DEPTH) {
            throw tokenizer.errorAtToken("Prims nested over the limit of " + MAX_PRIM_DEPTH);
        }
        String typeName = null;
        if (tokenizer.peek() == USDATokenizer.Token.IDENTIFIER) {
            typeName = tokenizer.getText();
            tokenizer.consume();
        }
        final var name = expectString("the name of the prim");
        final var metadata = isPunctuation('(') ? parseMetadata() : new LinkedHashMap<String, Object>();
        expectPunctuation('{');
        handler.beginPrim(specifier, typeName, name, metadata);
        parseBody(depth);
        handler.endPrim();
    }

    /**
     * Parses what is inside a prim until its closing brace.
     *
     * @param depth depth of the prim.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void parseBody(final int depth) throws IOException, GeometryDataException {
        while (true) {
            final var kind = tokenizer.peek();
            if (kind == USDATokenizer.Token.PUNCTUATION && tokenizer.getPunctuation() == '}') {
                tokenizer.consume();
                return;
            }
            if (kind != USDATokenizer.Token.IDENTIFIER) {
                throw unexpected(kind == USDATokenizer.Token.END ? "'}' to close the prim" : "a prim or a property");
            }
            final var word = tokenizer.getText();
            if (isSpecifier(word)) {
                tokenizer.consume();
                parsePrim(word, depth + 1);
            } else if (VARIANT_SET.equals(word)) {
                throw tokenizer.errorAtToken(UNSUPPORTED_CONSTRUCT + VARIANT_SET);
            } else {
                parseProperty();
            }
        }
    }

    /**
     * Parses a relationship or an attribute.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void parseProperty() throws IOException, GeometryDataException {
        var uniform = false;
        var word = expectIdentifier("a property");
        while (true) {
            if (UNIFORM.equals(word)) {
                uniform = true;
            } else if (REORDER.equals(word)) {
                skipReorder();
                return;
            } else if (!QUALIFIERS.contains(word)) {
                break;
            }
            word = expectIdentifier("the type of the property");
        }
        if (REL.equals(word)) {
            parseRelationship();
            return;
        }
        var type = word;
        if (isPunctuation('[')) {
            tokenizer.consume();
            expectPunctuation(']');
            type += ARRAY_SUFFIX;
        }
        final var name = expectIdentifier("the name of the attribute");
        parseAttribute(type, name, uniform);
    }

    /**
     * Parses a relationship after the keyword {@code rel}.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void parseRelationship() throws IOException, GeometryDataException {
        var name = expectIdentifier("the name of the relationship");
        final var dot = name.lastIndexOf('.');
        if (dot >= 0) {
            checkSuffix(name.substring(dot + 1), name.substring(0, dot));
            name = name.substring(0, dot);
        }
        final var targets = new ArrayList<String>();
        if (isPunctuation('=')) {
            tokenizer.consume();
            collectPaths(targets);
        }
        if (isPunctuation('(')) {
            parseMetadata();
        }
        handler.relationship(name, targets);
    }

    /**
     * Parses an attribute after its type and name.
     *
     * @param type    type.
     * @param name    name, possibly with a suffix such as {@code .connect}.
     * @param uniform true if it is uniform.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void parseAttribute(final String type, final String name, final boolean uniform)
            throws IOException, GeometryDataException {
        final var dot = name.lastIndexOf('.');
        if (dot >= 0) {
            final var suffix = name.substring(dot + 1);
            final var attribute = name.substring(0, dot);
            if (TIME_SAMPLES_SUFFIX.equals(suffix)) {
                final var sink = handler.timeSamples(type, attribute, uniform);
                if (sink != null) {
                    parseTimeSamples(type, sink);
                    return;
                }
            }
            checkSuffix(suffix, attribute);
            parseConnection(attribute);
            return;
        }

        if (!isPunctuation('=')) {
            final var metadata = isPunctuation('(') ? parseMetadata() : new LinkedHashMap<String, Object>();
            handler.attribute(type, name, uniform, null, metadata);
            return;
        }
        tokenizer.consume();
        if (type.endsWith(ARRAY_SUFFIX) && isPunctuation('[')) {
            if (isNumeric(type)) {
                final var sink = handler.arrayAttribute(type, name, uniform);
                streamArray(sink, 0);
                final var metadata = isPunctuation('(') ? parseMetadata() : new LinkedHashMap<String, Object>();
                if (sink != null) {
                    sink.end(metadata);
                }
                return;
            }
            if (handler.isArraySkipped(type, name)) {
                skipValue(0);
                if (isPunctuation('(')) {
                    parseMetadata();
                }
                return;
            }
        }
        final var value = parseValue(0);
        final var metadata = isPunctuation('(') ? parseMetadata() : new LinkedHashMap<String, Object>();
        handler.attribute(type, name, uniform, value, metadata);
    }

    /**
     * Parses the dictionary of time samples of an attribute, and the metadata after it.
     *
     * @param type type of the attribute, with {@code []} for arrays.
     * @param sink receiver of the samples.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed or a time is not finite.
     */
    private void parseTimeSamples(final String type, final TimeSampleSink sink)
            throws IOException, GeometryDataException {
        expectPunctuation('=');
        expectPunctuation('{');
        final var array = type.endsWith(ARRAY_SUFFIX);
        final var numeric = isNumeric(type);
        while (!isPunctuation('}')) {
            if (tokenizer.peek() != USDATokenizer.Token.NUMBER) {
                throw unexpected("a time or '}'");
            }
            final var time = tokenizer.getDoubleValue();
            if (!Double.isFinite(time)) {
                throw tokenizer.errorAtToken("The time of a sample is not a finite number");
            }
            tokenizer.consume();
            expectPunctuation(':');
            sink.begin(time);
            if (numeric) {
                parseNumericSample(array, sink);
            } else if (sink == SKIPPED_SAMPLES) {
                skipValue(0);
            } else {
                sink.value(parseValue(0));
            }
            sink.endSample();
            if (!isPunctuation('}')) {
                expectPunctuation(',');
            }
        }
        tokenizer.consume();
        final var metadata = isPunctuation('(') ? parseMetadata() : new LinkedHashMap<String, Object>();
        sink.end(metadata);
    }

    /**
     * Parses the value of a sample of a numeric type, streaming its numbers.
     *
     * @param array true if the type is an array.
     * @param sink  receiver of the value.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void parseNumericSample(final boolean array, final TimeSampleSink sink)
            throws IOException, GeometryDataException {
        final var kind = tokenizer.peek();
        if (kind == USDATokenizer.Token.IDENTIFIER && NONE.equals(tokenizer.getText())) {
            tokenizer.consume();
            sink.value(null);
        } else if (array) {
            if (!isPunctuation('[')) {
                throw unexpected("'[' or " + NONE);
            }
            streamArray(sink, 0);
        } else if (isPunctuation('(')) {
            streamArray(sink, 1);
        } else if (kind == USDATokenizer.Token.NUMBER) {
            streamNumber(sink);
        } else {
            throw unexpected("a number, a tuple or " + NONE);
        }
    }

    /**
     * Parses the targets of a connection.
     *
     * @param name name of the attribute.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void parseConnection(final String name) throws IOException, GeometryDataException {
        final var targets = new ArrayList<String>();
        if (isPunctuation('=')) {
            tokenizer.consume();
            collectPaths(targets);
        }
        if (isPunctuation('(')) {
            parseMetadata();
        }
        for (final var target : targets) {
            handler.connection(name, target);
        }
    }

    /**
     * Checks the suffix of a property name.
     *
     * @param suffix   text after the dot.
     * @param property name of the property without the suffix, which is used in error messages.
     * @throws GeometryDataException if it is not {@code connect}.
     */
    private void checkSuffix(final String suffix, final String property) throws GeometryDataException {
        if (TIME_SAMPLES_SUFFIX.equals(suffix)) {
            throw tokenizer.errorAtToken(UNSUPPORTED_CONSTRUCT + TIME_SAMPLES_SUFFIX + " of " + property);
        }
        if (!CONNECT_SUFFIX.equals(suffix)) {
            throw tokenizer.errorAtToken("Unsupported property suffix: ." + suffix);
        }
    }

    /**
     * Reads {@code None}, a path or an array of paths.
     *
     * @param targets list where the paths are added.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void collectPaths(final List<String> targets) throws IOException, GeometryDataException {
        final var value = parseValue(0);
        if (value instanceof PrimPath path) {
            targets.add(path.path());
        } else if (value instanceof List<?> list) {
            for (final var element : list) {
                if (!(element instanceof PrimPath path)) {
                    throw tokenizer.errorAtToken(EXPECTED_PATH);
                }
                targets.add(path.path());
            }
        } else if (value != null) {
            throw tokenizer.errorAtToken(EXPECTED_PATH);
        }
    }

    /**
     * Skips the rest of a {@code reorder} statement.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void skipReorder() throws IOException, GeometryDataException {
        expectIdentifier("what to reorder");
        expectPunctuation('=');
        parseValue(0);
    }

    /**
     * Parses metadata between parentheses.
     *
     * @return the entries, in order.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed or the metadata is not supported.
     */
    private Map<String, Object> parseMetadata() throws IOException, GeometryDataException {
        expectPunctuation('(');
        final var result = new LinkedHashMap<String, Object>();
        while (true) {
            final var kind = tokenizer.peek();
            if (kind == USDATokenizer.Token.STRING) {
                tokenizer.consume();
            } else if (kind == USDATokenizer.Token.PUNCTUATION && tokenizer.getPunctuation() == ';') {
                tokenizer.consume();
            } else if (kind == USDATokenizer.Token.PUNCTUATION && tokenizer.getPunctuation() == ')') {
                tokenizer.consume();
                return result;
            } else {
                var key = expectIdentifier("the name of the metadata");
                while (LIST_OPERATIONS.contains(key) && tokenizer.peek() == USDATokenizer.Token.IDENTIFIER) {
                    key = tokenizer.getText();
                    tokenizer.consume();
                }
                if (UNSUPPORTED_METADATA.contains(key)) {
                    throw tokenizer.errorAtToken(UNSUPPORTED_CONSTRUCT + key);
                }
                expectPunctuation('=');
                result.put(key, parseValue(0));
            }
        }
    }

    /**
     * Parses a value that is kept in memory.
     *
     * @param depth depth of the value.
     * @return the value.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed or the value is over the limits.
     */
    private Object parseValue(final int depth) throws IOException, GeometryDataException {
        if (depth >= MAX_VALUE_DEPTH) {
            throw tokenizer.errorAtToken(NESTED_OVER_LIMIT + MAX_VALUE_DEPTH);
        }
        final var kind = tokenizer.next();
        switch (kind) {
            case NUMBER:
                return tokenizer.isInteger() ? (Object) tokenizer.getLongValue() : (Object) tokenizer.getDoubleValue();
            case STRING:
                return tokenizer.getText();
            case ASSET:
                return new AssetPath(tokenizer.getText());
            case PATH:
                return new PrimPath(tokenizer.getText());
            case IDENTIFIER:
                return NONE.equals(tokenizer.getText()) ? null : tokenizer.getText();
            case PUNCTUATION:
                return switch (tokenizer.getPunctuation()) {
                    case '(' -> parseList(')', depth);
                    case '[' -> parseList(']', depth);
                    case '{' -> parseDictionary(depth);
                    default -> throw tokenizer.errorAtToken("Unexpected " + QUOTE + tokenizer.getPunctuation() + QUOTE);
                };
            default:
                throw tokenizer.errorAtToken("Unexpected end of the layer");
        }
    }

    /**
     * Parses the elements of a tuple or an array after its opening character.
     *
     * @param close character that closes the list.
     * @param depth depth of the list.
     * @return elements.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed or the list is over the limit.
     */
    private List<Object> parseList(final char close, final int depth) throws IOException, GeometryDataException {
        final var result = new ArrayList<Object>();
        while (true) {
            if (isPunctuation(close)) {
                tokenizer.consume();
                return result;
            }
            if (isPunctuation(',')) {
                tokenizer.consume();
                continue;
            }
            if (result.size() >= MAX_IN_MEMORY_ELEMENTS) {
                throw tokenizer.errorAtToken("Array over the limit of " + MAX_IN_MEMORY_ELEMENTS
                        + " elements kept in memory");
            }
            result.add(parseValue(depth + 1));
        }
    }

    /**
     * Reads a value without storing it. Tuples and arrays have no limit of elements.
     *
     * @param depth depth of the value.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed or the value is nested over the limit.
     */
    private void skipValue(final int depth) throws IOException, GeometryDataException {
        final var tuple = isPunctuation('(');
        if (depth < MAX_VALUE_DEPTH && (tuple || isPunctuation('['))) {
            tokenizer.consume();
            skipList(tuple ? ')' : ']', depth);
        } else {
            parseValue(depth);
        }
    }

    /**
     * Skips the elements of a tuple or an array after its opening character.
     *
     * @param close character that closes the list.
     * @param depth depth of the list.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void skipList(final char close, final int depth) throws IOException, GeometryDataException {
        while (!isPunctuation(close)) {
            if (isPunctuation(',')) {
                tokenizer.consume();
            } else {
                skipValue(depth + 1);
            }
        }
        tokenizer.consume();
    }

    /**
     * Parses a dictionary after its opening brace.
     *
     * @param depth depth of the dictionary.
     * @return entries, in order.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private Map<String, Object> parseDictionary(final int depth) throws IOException, GeometryDataException {
        final var result = new LinkedHashMap<String, Object>();
        while (true) {
            if (isPunctuation('}')) {
                tokenizer.consume();
                return result;
            }
            if (isPunctuation(';')) {
                tokenizer.consume();
                continue;
            }
            expectIdentifier("the type of the entry");
            if (isPunctuation('[')) {
                tokenizer.consume();
                expectPunctuation(']');
            }
            final String key;
            if (tokenizer.peek() == USDATokenizer.Token.STRING) {
                key = tokenizer.getText();
                tokenizer.consume();
            } else {
                key = expectIdentifier("the key of the entry");
            }
            expectPunctuation('=');
            result.put(key, parseValue(depth + 1));
        }
    }

    /**
     * Streams a numeric array to a sink, or skips it.
     *
     * @param sink  sink, or null to skip the values.
     * @param depth depth of the tuple being read, 0 for the array.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void streamArray(final ArraySink sink, final int depth) throws IOException, GeometryDataException {
        if (depth >= MAX_VALUE_DEPTH) {
            throw tokenizer.errorAtToken(NESTED_OVER_LIMIT + MAX_VALUE_DEPTH);
        }
        final var close = depth == 0 ? ']' : ')';
        tokenizer.consume();
        while (true) {
            final var kind = tokenizer.peek();
            if (kind == USDATokenizer.Token.NUMBER) {
                streamNumber(sink);
            } else if (kind == USDATokenizer.Token.PUNCTUATION && tokenizer.getPunctuation() == close) {
                tokenizer.consume();
                return;
            } else if (kind == USDATokenizer.Token.PUNCTUATION && tokenizer.getPunctuation() == ',') {
                tokenizer.consume();
            } else if (kind == USDATokenizer.Token.PUNCTUATION && tokenizer.getPunctuation() == '(') {
                streamArray(sink, depth + 1);
            } else {
                throw unexpected("a number or " + QUOTE + close + QUOTE);
            }
        }
    }

    /**
     * Gives the current number to a sink and consumes it.
     *
     * @param sink sink, or null to skip the number.
     * @throws GeometryDataException if the sink does not accept it.
     */
    private void streamNumber(final ArraySink sink) throws GeometryDataException {
        if (sink != null) {
            if (tokenizer.isInteger()) {
                sink.integer(tokenizer.getLongValue());
            } else {
                sink.number(tokenizer.getDoubleValue());
            }
        }
        tokenizer.consume();
    }

    /**
     * Skips nothing; consumes an identifier that must be next.
     *
     * @param what description of what is expected.
     * @return the identifier.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the next token is not an identifier.
     */
    private String expectIdentifier(final String what) throws IOException, GeometryDataException {
        if (tokenizer.peek() != USDATokenizer.Token.IDENTIFIER) {
            throw unexpected(what);
        }
        final var text = tokenizer.getText();
        tokenizer.consume();
        return text;
    }

    /**
     * Consumes a string that must be next.
     *
     * @param what description of what is expected.
     * @return the string.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the next token is not a string.
     */
    private String expectString(final String what) throws IOException, GeometryDataException {
        if (tokenizer.peek() != USDATokenizer.Token.STRING) {
            throw unexpected(what);
        }
        final var text = tokenizer.getText();
        tokenizer.consume();
        return text;
    }

    /**
     * Consumes a punctuation character that must be next.
     *
     * @param c the character.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the next token is not that character.
     */
    private void expectPunctuation(final char c) throws IOException, GeometryDataException {
        if (!isPunctuation(c)) {
            throw unexpected(QUOTE + c + QUOTE);
        }
        tokenizer.consume();
    }

    /**
     * Checks whether the next token is a punctuation character.
     *
     * @param c the character.
     * @return true if it is.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private boolean isPunctuation(final char c) throws IOException, GeometryDataException {
        return tokenizer.peek() == USDATokenizer.Token.PUNCTUATION && tokenizer.getPunctuation() == c;
    }

    /**
     * Creates the exception of an unexpected token.
     *
     * @param expected description of what was expected.
     * @return exception to throw.
     */
    private GeometryDataException unexpected(final String expected) {
        final var found = switch (tokenizer.currentToken()) {
            case END -> "the end of the layer";
            case PUNCTUATION -> QUOTE + tokenizer.getPunctuation() + QUOTE;
            case NUMBER -> "a number";
            case STRING -> "a string";
            case ASSET -> "an asset path";
            case PATH -> "a path";
            case IDENTIFIER -> QUOTE + tokenizer.getText() + QUOTE;
        };
        return tokenizer.errorAtToken("Expected " + expected + " but found " + found);
    }

    /**
     * Checks whether a word is the specifier of a prim.
     *
     * @param word word.
     * @return true if it is.
     */
    private static boolean isSpecifier(final String word) {
        return DEF.equals(word) || OVER.equals(word) || CLASS.equals(word);
    }

    /**
     * Path to a prim or an asset, to tell it from a string.
     *
     * @param path text of the asset path.
     */
    record AssetPath(String path) {
    }

    /**
     * Path to a prim or a property.
     *
     * @param path text of the path.
     */
    record PrimPath(String path) {
    }

    /**
     * Receiver of the values of a numeric array.
     */
    interface ArraySink {

        /**
         * Receives an integer value.
         *
         * @param value value.
         * @throws GeometryDataException if the value is not acceptable.
         */
        void integer(long value) throws GeometryDataException;

        /**
         * Receives a value that is not an integer ({@code inf}, {@code -inf} and {@code nan} included).
         *
         * @param value value.
         * @throws GeometryDataException if the value is not acceptable.
         */
        void number(double value) throws GeometryDataException;

        /**
         * Receives a value that is not an integer and was stored as a {@code float}, which binary layers do. Text has
         * no such values.
         * <p>
         * By default it is converted to {@code double} through its shortest decimal form, as {@code usdcat} writes it,
         * and given to {@link #number(double)}: the {@code float} nearest to 0.1 is 0.1 in the text of a layer, but
         * 0.10000000149 if it is just widened, so where the scene keeps a {@code double} both layers give the same
         * value. Values that are not finite are widened. Receivers that keep a {@code float} override it to take the
         * value directly, without the cost of the conversion.
         *
         * @param value value.
         * @throws GeometryDataException if the value is not acceptable.
         */
        default void number(final float value) throws GeometryDataException {
            number(Float.isFinite(value) ? Double.parseDouble(Float.toString(value)) : (double) value);
        }

        /**
         * Called when the array and its metadata have been read. The values of tuples arrive flattened.
         *
         * @param metadata metadata of the attribute, which comes after its value in USDA.
         * @throws GeometryDataException if the array is not acceptable.
         */
        void end(Map<String, Object> metadata) throws GeometryDataException;

        /**
         * Tells whether the values are kept in the heap, so that their number must be limited. Receivers that give
         * the values to another one answer what that one answers.
         *
         * @return true if they are. By default it is false.
         */
        default boolean isInHeap() {
            return false;
        }

        /**
         * Tells where the values of the array that has been received were staged, so that other receivers can
         * {@link #reuse} them. Binary layers store equal arrays once, and staging one again for each prim or sample
         * that refers to it would take much more disk than the layer. It is called after the last value and before
         * {@link #end} or the end of the sample.
         *
         * @return what identifies the staged values, whose class tells how they were staged, or null if they are not
         * staged or are too few to be shared. By default it is null.
         */
        default Object staged() {
            return null;
        }

        /**
         * Takes the values of an array that was already staged, instead of receiving them. It is called before any
         * value.
         *
         * @param staged what {@link #staged()} gave, maybe in a receiver of another class, for the same array.
         * @return true if the values have been taken, so none must be given, or false if they must be given. By
         * default it is false.
         */
        default boolean reuse(final Object staged) {
            return false;
        }
    }

    /**
     * Receiver of the time samples of an attribute, one after another and in the order of the text.
     * <p>
     * Each sample starts with {@link #begin} and ends with {@link #endSample}. The numbers of a sample of a numeric
     * type (a scalar, a tuple or an array) arrive flattened through {@link #integer} and {@link #number}. Any other
     * sample, and a blocked one, arrives through {@link #value}. {@link #end} is called once after the last sample.
     */
    interface TimeSampleSink extends ArraySink {

        /**
         * Called when a sample starts.
         *
         * @param time time code of the sample, which is finite.
         * @throws GeometryDataException if the sample is not acceptable.
         */
        void begin(double time) throws GeometryDataException;

        /**
         * Receives a sample that is not made of numbers: a token, a string or another value, or {@code null} for
         * {@code None}.
         *
         * @param value value.
         * @throws GeometryDataException if the value is not acceptable.
         */
        void value(Object value) throws GeometryDataException;

        /**
         * Called when a sample ends.
         *
         * @throws GeometryDataException if the sample is not acceptable.
         */
        void endSample() throws GeometryDataException;
    }

    /**
     * Receiver of what the parser finds.
     */
    interface Handler {

        /**
         * Called for each entry of the metadata of the layer.
         *
         * @param name  name.
         * @param value value.
         * @throws GeometryDataException if it is not acceptable.
         */
        void layerMetadata(String name, Object value) throws GeometryDataException;

        /**
         * Called when a prim starts.
         *
         * @param specifier {@code def}, {@code over} or {@code class}.
         * @param typeName  type of the prim, or null if it has none.
         * @param name      name of the prim.
         * @param metadata  metadata of the prim.
         * @throws GeometryDataException if it is not acceptable.
         */
        void beginPrim(String specifier, String typeName, String name, Map<String, Object> metadata)
                throws GeometryDataException;

        /**
         * Called for an attribute that is not a numeric array.
         *
         * @param type     type, with {@code []} for arrays.
         * @param name     name.
         * @param uniform  true if it is declared {@code uniform}.
         * @param value    value, or null if it has none.
         * @param metadata metadata.
         * @throws GeometryDataException if it is not acceptable.
         */
        void attribute(String type, String name, boolean uniform, Object value, Map<String, Object> metadata)
                throws GeometryDataException;

        /**
         * Called when a numeric array starts.
         *
         * @param type    type, with {@code []}.
         * @param name    name.
         * @param uniform true if it is declared {@code uniform}.
         * @return receiver of the values, or null to skip the array.
         * @throws GeometryDataException if it is not acceptable.
         */
        ArraySink arrayAttribute(String type, String name, boolean uniform) throws GeometryDataException;

        /**
         * Called when the time samples of an attribute start.
         *
         * @param type    type, with {@code []} for arrays.
         * @param name    name of the attribute, without {@code .timeSamples}.
         * @param uniform true if it is declared {@code uniform}.
         * @return receiver of the samples, {@link #SKIPPED_SAMPLES} to skip them, or null if they are not supported.
         * By default it is null.
         * @throws GeometryDataException if they are not acceptable.
         */
        default TimeSampleSink timeSamples(final String type, final String name, final boolean uniform)
                throws GeometryDataException {
            return null;
        }

        /**
         * Tells whether an array that is not numeric is skipped. A skipped array is read without being stored, so it
         * has no limit of elements, and {@link #attribute} is not called for it.
         *
         * @param type type, with {@code []}.
         * @param name name.
         * @return true to skip it. By default it is false.
         * @throws GeometryDataException if it is not acceptable.
         */
        default boolean isArraySkipped(final String type, final String name) throws GeometryDataException {
            return false;
        }

        /**
         * Called for each target of a connection.
         *
         * @param name       name of the attribute.
         * @param targetPath path of the target.
         * @throws GeometryDataException if it is not acceptable.
         */
        void connection(String name, String targetPath) throws GeometryDataException;

        /**
         * Called for a relationship.
         *
         * @param name    name.
         * @param targets paths of the targets, possibly empty.
         * @throws GeometryDataException if it is not acceptable.
         */
        void relationship(String name, List<String> targets) throws GeometryDataException;

        /**
         * Called when a prim ends.
         *
         * @throws GeometryDataException if it is not acceptable.
         */
        void endPrim() throws GeometryDataException;
    }

    /**
     * Receiver that ignores the samples.
     */
    private static final class SkippedTimeSampleSink implements TimeSampleSink {

        /**
         * {@inheritDoc}
         * The data is ignored.
         */
        @Override
        public void begin(final double time) {
            // ignored
        }

        /**
         * {@inheritDoc}
         * The data is ignored.
         */
        @Override
        public void integer(final long value) {
            // ignored
        }

        /**
         * {@inheritDoc}
         * The data is ignored.
         */
        @Override
        public void number(final double value) {
            // ignored
        }

        /**
         * {@inheritDoc}
         * The data is ignored.
         */
        @Override
        public void number(final float value) {
            // ignored, without the cost of the conversion
        }

        /**
         * {@inheritDoc}
         * The data is ignored.
         */
        @Override
        public void value(final Object value) {
            // ignored
        }

        /**
         * {@inheritDoc}
         * The data is ignored.
         */
        @Override
        public void endSample() {
            // ignored
        }

        /**
         * {@inheritDoc}
         * The data is ignored.
         */
        @Override
        public void end(final Map<String, Object> metadata) {
            // ignored
        }
    }
}
