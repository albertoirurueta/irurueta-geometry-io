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
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Morph;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.MorphWeightSource;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Skin;
import com.irurueta.geometry.io.internal.collada.COLLADASources.IndexSink;
import com.irurueta.geometry.io.internal.collada.COLLADASources.Input;
import com.irurueta.geometry.io.internal.collada.COLLADASources.SourceData;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.InfluenceSelector;
import com.irurueta.geometry.io.internal.core.NumberTokenizer;
import com.irurueta.geometry.io.internal.core.StagedDeformation.Influences;
import com.irurueta.geometry.io.internal.core.StagedGather;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads the content of one {@code skin} or {@code morph} element of a COLLADA controller, in an animated reading.
 * <p>
 * The children of the element are given one by one to {@link #readChild()}, except {@code bind_shape_matrix}, and then
 * {@link #skin()} or {@link #morph(String, String, COLLADAModel)} builds the result. The joints, inverse bind matrices
 * and morph weights are held in memory. The joints and weights of the positions are not: {@code vcount} is staged in a
 * temporary file, {@code v} is read as a stream, in blocks of whole positions of a maximum size, the weights of each
 * block are read from their staged source with {@link StagedGather}, whatever the order of their indices, and
 * {@link InfluenceSelector} keeps the influences of each position, which are written to temporary files.
 * <p>
 * The sources of the element have to be before its {@code v}. Closing an instance deletes the temporary files that it
 * still owns. Instances are not thread safe.
 */
final class COLLADAControllerParser implements AutoCloseable {

    /**
     * Maximum number of positions of a block of influences.
     */
    static final int BLOCK_POSITIONS = 4096;

    /**
     * Maximum number of influences of a position, and of a block.
     */
    static final int MAX_POSITION_INFLUENCES = 65_536;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of integers read at once from the staged {@code vcount}.
     */
    private static final int WINDOW_COUNTS = 1024;

    /**
     * Value of a joint index that means the bind shape.
     */
    private static final int BIND_SHAPE_INDEX = -1;

    /**
     * Semantic of the input of the joints.
     */
    private static final String JOINT = "JOINT";

    /**
     * Semantic of the input of the weights.
     */
    private static final String WEIGHT = "WEIGHT";

    /**
     * Semantic of the input of the inverse bind matrices.
     */
    private static final String INV_BIND_MATRIX = "INV_BIND_MATRIX";

    /**
     * Semantic of the input of the targets of a morph.
     */
    private static final String MORPH_TARGET = "MORPH_TARGET";

    /**
     * Semantic of the input of the weights of a morph.
     */
    private static final String MORPH_WEIGHT = "MORPH_WEIGHT";

    /**
     * Method of a morph whose targets are positions.
     */
    private static final String NORMALIZED = "NORMALIZED";

    /**
     * Method of a morph whose targets are deltas.
     */
    private static final String RELATIVE = "RELATIVE";

    /**
     * Start of the messages about counts that differ.
     */
    private static final String THERE_ARE = "There are ";

    /**
     * Name of the {@code input} element.
     */
    private static final String INPUT = "input";

    /**
     * Reader of the document.
     */
    private final XMLStreamReader xml;

    /**
     * Helpers to read elements.
     */
    private final COLLADAXml parser;

    /**
     * Parser of the sources and inputs.
     */
    private final COLLADASources sourceParser;

    /**
     * Number of influences kept for each position.
     */
    private final int influencesPerVertex;

    /**
     * Sources of the element, which are closed with this instance.
     */
    private final List<SourceData> allSources = new ArrayList<>();

    /**
     * Sources by identifier.
     */
    private final Map<String, SourceData> sources = new HashMap<>();

    /**
     * Inputs of {@code joints}, or null.
     */
    private List<Input> jointInputs;

    /**
     * Inputs of {@code vertex_weights}, or null.
     */
    private List<Input> weightInputs;

    /**
     * Inputs of {@code targets}, or null.
     */
    private List<Input> targetInputs;

    /**
     * Names of the joints of {@code vertex_weights}, or null before they are needed.
     */
    private List<String> jointNames;

    /**
     * True if the names of the joints are identifiers.
     */
    private boolean byId;

    /**
     * Value of the {@code count} of {@code vertex_weights}.
     */
    private int declaredPositions;

    /**
     * Staged {@code vcount}, or null.
     */
    private ChunkStaging counts;

    /**
     * Number of values of {@code vcount}.
     */
    private long positionCount;

    /**
     * Staged joints of the positions, or null if they have not been read or they belong to the skin.
     */
    private ChunkStaging joints;

    /**
     * Staged weights of the positions, or null as {@code joints}.
     */
    private ChunkStaging weights;

    /**
     * True if a position has a weight for the bind shape.
     */
    private boolean usesBindShape;

    /**
     * Constructor.
     *
     * @param xml                 reader of the document.
     * @param parser              helpers that use the same reader.
     * @param sourceParser        parser of sources that uses the same reader.
     * @param influencesPerVertex number of influences kept for each position, at least 1.
     */
    COLLADAControllerParser(final XMLStreamReader xml, final COLLADAXml parser, final COLLADASources sourceParser,
                            final int influencesPerVertex) {
        this.xml = xml;
        this.parser = parser;
        this.sourceParser = sourceParser;
        this.influencesPerVertex = influencesPerVertex;
    }

    @Override
    public void close() {
        allSources.forEach(SourceData::close);
        for (final var staging : new ChunkStaging[]{counts, joints, weights}) {
            if (staging != null) {
                staging.close();
            }
        }
    }

    /**
     * Reads the child element at whose start tag the reader is, up to its end. Unknown elements are skipped.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the element cannot be interpreted.
     */
    void readChild() throws XMLStreamException, IOException, GeometryDataException {
        switch (xml.getLocalName()) {
            case "source" -> {
                final var data = new SourceData(xml.getAttributeValue(null, "id"));
                allSources.add(data);
                sourceParser.readControllerSource(data);
                if (data.id() != null) {
                    sources.put(data.id(), data);
                }
            }
            case "joints" -> jointInputs = readInputs();
            case "targets" -> targetInputs = readInputs();
            case "vertex_weights" -> readVertexWeights();
            default -> parser.skip();
        }
    }

    /**
     * Builds the skin, which takes the ownership of the files of the influences.
     *
     * @return skin, or null if the element has neither {@code joints} nor {@code vertex_weights}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an input or source is missing, or the counts or names do not match.
     */
    Skin skin() throws IOException, GeometryDataException {
        if (jointInputs == null && weightInputs == null) {
            return null;
        }
        if (jointInputs == null || weightInputs == null) {
            throw new GeometryDataException("A skin needs joints and vertex_weights");
        }
        final var matrices = inverseBindMatrices();
        final var skin = new Skin(jointNames, byId, matrices,
                new Influences(joints, weights, influencesPerVertex), positionCount, usesBindShape);
        joints = null;
        weights = null;
        return skin;
    }

    /**
     * Builds the morph, and records in the model where its weights are.
     *
     * @param controller identifier of the controller.
     * @param method     value of the {@code method} attribute of the element, or null.
     * @param model      model of the document.
     * @return morph, or null if the element has no targets.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the method is unknown, an input or source is missing, the counts of targets and
     *                               weights differ or a weight is not finite.
     */
    Morph morph(final String controller, final String method, final COLLADAModel model)
            throws IOException, GeometryDataException {
        if (targetInputs == null) {
            return null;
        }
        final var relative = isRelative(method);
        final var targetSource = source(targetInputs, MORPH_TARGET);
        final var weightSource = source(targetInputs, MORPH_WEIGHT);
        final var targets = COLLADASources.names(targetSource);
        final var values = COLLADASources.readDoubles(weightSource, 1);
        if (targets.size() != values.length) {
            throw new GeometryDataException(THERE_ARE + targets.size() + " morph targets and " + values.length
                    + " weights");
        }
        if (targets.isEmpty()) {
            return null;
        }
        checkFinite(values, "morph weight");
        final var location = new MorphWeightSource(controller, weightSource.offset(), weightSource.stride(),
                weightSource.count());
        model.getMorphWeightSources().put(weightSource.id(), location);
        if (weightSource.arrayId() != null) {
            model.getMorphWeightSources().put(weightSource.arrayId(), location);
        }
        return new Morph(relative, targets, values);
    }

    /**
     * Interprets the method of a morph.
     *
     * @param method value of the attribute, or null.
     * @return true if it is {@code RELATIVE}, false if it is {@code NORMALIZED} or not given.
     * @throws GeometryDataException if it is another value.
     */
    private static boolean isRelative(final String method) throws GeometryDataException {
        final var value = method == null ? NORMALIZED : method.trim();
        return switch (value) {
            case NORMALIZED -> false;
            case RELATIVE -> true;
            default -> throw new GeometryDataException("Unknown morph method: " + value);
        };
    }

    /**
     * Checks that all values are finite.
     *
     * @param values values.
     * @param what   what the values are.
     * @throws GeometryDataException if one of them is not.
     */
    private static void checkFinite(final double[] values, final String what) throws GeometryDataException {
        for (final var value : values) {
            if (!Double.isFinite(value)) {
                throw new GeometryDataException("A " + what + " is not finite");
            }
        }
    }

    /**
     * Reads the inputs of the current element, up to its end.
     *
     * @return inputs.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws GeometryDataException if an input is not valid.
     */
    private List<Input> readInputs() throws XMLStreamException, GeometryDataException {
        final var inputs = new ArrayList<Input>();
        while (parser.nextChild()) {
            if (INPUT.equals(xml.getLocalName())) {
                inputs.add(sourceParser.readInput());
            }
            parser.skip();
        }
        return inputs;
    }

    /**
     * Finds the input of a semantic.
     *
     * @param inputs   inputs.
     * @param semantic semantic.
     * @return the first input of the semantic, or null.
     */
    private static Input find(final List<Input> inputs, final String semantic) {
        return inputs.stream().filter(input -> semantic.equals(input.semantic())).findFirst().orElse(null);
    }

    /**
     * Gets the source of the input of a semantic.
     *
     * @param inputs   inputs.
     * @param semantic semantic.
     * @return source.
     * @throws GeometryDataException if there is no such input or its source does not exist.
     */
    private SourceData source(final List<Input> inputs, final String semantic) throws GeometryDataException {
        final var input = find(inputs, semantic);
        if (input == null) {
            throw new GeometryDataException("There is no " + semantic + " input");
        }
        final var source = sources.get(input.source());
        if (source == null) {
            throw new GeometryDataException("The source " + input.source() + " does not exist");
        }
        return source;
    }

    /**
     * Gets the names of the joints of a source.
     *
     * @param source source.
     * @return names.
     * @throws GeometryDataException if there are too many or the source cannot be read.
     */
    private static List<String> readJointNames(final SourceData source) throws GeometryDataException {
        if (source.count() > SceneSkin.MAX_JOINTS) {
            throw tooManyJoints();
        }
        return COLLADASources.names(source);
    }

    /**
     * Creates the error of a skin with too many joints.
     *
     * @return exception.
     */
    private static GeometryDataException tooManyJoints() {
        return new GeometryDataException("A skin has more than " + SceneSkin.MAX_JOINTS + " joints");
    }

    /**
     * Reads the inverse bind matrices in the order of the joints of {@code vertex_weights}.
     *
     * @return 16 values by columns for each joint, or null if there are no matrices.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a source is missing, the counts differ, a joint has no matrix or a value is not
     *                               finite.
     */
    private double[] inverseBindMatrices() throws IOException, GeometryDataException {
        final var nameSource = source(jointInputs, JOINT);
        if (find(jointInputs, INV_BIND_MATRIX) == null) {
            return null;
        }
        final var matrixSource = source(jointInputs, INV_BIND_MATRIX);
        if (matrixSource.count() > SceneSkin.MAX_JOINTS) {
            throw tooManyJoints();
        }
        if (matrixSource.stride() < MATRIX_VALUES) {
            throw new GeometryDataException("The inverse bind matrices need 16 values each");
        }
        final var rows = COLLADASources.readDoubles(matrixSource, MATRIX_VALUES);
        checkFinite(rows, "value of an inverse bind matrix");
        final var sameSource = nameSource == source(weightInputs, JOINT);
        final var names = sameSource ? jointNames : readJointNames(nameSource);
        if (names.size() != matrixSource.count()) {
            throw new GeometryDataException(THERE_ARE + names.size() + " joints and " + matrixSource.count()
                    + " inverse bind matrices");
        }
        final var positions = new HashMap<String, Integer>();
        if (!sameSource) {
            for (var i = 0; i < names.size(); i++) {
                positions.putIfAbsent(names.get(i), i);
            }
        }
        final var result = new double[jointNames.size() * MATRIX_VALUES];
        for (var joint = 0; joint < jointNames.size(); joint++) {
            final var matrix = sameSource ? Integer.valueOf(joint) : positions.get(jointNames.get(joint));
            if (matrix == null) {
                throw new GeometryDataException("The joint " + jointNames.get(joint)
                        + " has no inverse bind matrix");
            }
            for (var row = 0; row < MATRIX_SIZE; row++) {
                for (var column = 0; column < MATRIX_SIZE; column++) {
                    result[joint * MATRIX_VALUES + column * MATRIX_SIZE + row] =
                            rows[matrix * MATRIX_VALUES + row * MATRIX_SIZE + column];
                }
            }
        }
        return result;
    }

    /**
     * Reads {@code vertex_weights}: its inputs, {@code vcount} and {@code v}, and writes the influences.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if it cannot be interpreted.
     */
    private void readVertexWeights() throws XMLStreamException, IOException, GeometryDataException {
        if (weightInputs != null) {
            throw new GeometryDataException("There are several vertex_weights");
        }
        declaredPositions = parser.intAttribute("count", 0);
        weightInputs = new ArrayList<>();
        var read = false;
        while (parser.nextChild()) {
            switch (xml.getLocalName()) {
                case INPUT -> {
                    weightInputs.add(sourceParser.readInput());
                    parser.skip();
                }
                case "vcount" -> readCounts();
                case "v" -> {
                    if (read || counts == null) {
                        throw new GeometryDataException("v needs one vcount before it");
                    }
                    readInfluences(true);
                    read = true;
                }
                default -> parser.skip();
            }
        }
        if (!read) {
            readInfluences(false);
        }
    }

    /**
     * Stages {@code vcount}.
     *
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if it is read twice or a number is not valid.
     */
    private void readCounts() throws XMLStreamException, IOException, GeometryDataException {
        if (counts != null) {
            throw new GeometryDataException("There are several vcount");
        }
        counts = new ChunkStaging();
        counts.begin();
        parser.readText(new NumberTokenizer(new IndexSink(value -> {
            if (value > MAX_POSITION_INFLUENCES) {
                throw new GeometryDataException("A vertex has more than " + MAX_POSITION_INFLUENCES + " influences");
            }
            counts.putInt(value);
            positionCount++;
        }), false));
        counts.end();
    }

    /**
     * Reads the influences of all the positions and writes those that are kept.
     *
     * @param hasValues true if the reader is at the start of {@code v}, false if there is no {@code v}.
     * @throws XMLStreamException    if the XML is not valid.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if {@code v} and {@code vcount} do not match or an index is out of range.
     */
    private void readInfluences(final boolean hasValues)
            throws XMLStreamException, IOException, GeometryDataException {
        if (positionCount != declaredPositions) {
            throw new GeometryDataException("vertex_weights has a count of " + declaredPositions + " and vcount has "
                    + positionCount + " values");
        }
        final var jointSource = source(weightInputs, JOINT);
        final var weightSource = source(weightInputs, WEIGHT);
        jointNames = readJointNames(jointSource);
        byId = jointSource.idReferences();
        if (jointNames.isEmpty()) {
            throw new GeometryDataException("A skin has no joints");
        }
        COLLADASources.checkNumbers(weightSource, 1);

        if (counts == null) {
            counts = new ChunkStaging();
            counts.begin();
            counts.end();
        }
        joints = new ChunkStaging();
        joints.begin();
        weights = new ChunkStaging();
        weights.begin();
        counts.openFileAccess();
        weightSource.staging().openFileAccess();
        try {
            final var block = new Block(weightSource);
            if (hasValues) {
                parser.readText(new NumberTokenizer(block, false));
            }
            block.finish();
        } finally {
            counts.closeFileAccess();
            weightSource.staging().closeFileAccess();
        }
        joints.end();
        weights.end();
    }

    /**
     * Block of positions whose influences are being read, which receives the values of {@code v}.
     */
    private final class Block implements NumberTokenizer.Sink {

        /**
         * Source of the weights.
         */
        private final SourceData weightSource;

        /**
         * Offset of the joint in the values of an influence.
         */
        private final int jointOffset;

        /**
         * Offset of the weight in the values of an influence.
         */
        private final int weightOffset;

        /**
         * Number of values of an influence.
         */
        private final int stride;

        /**
         * Maximum number of positions of the block.
         */
        private final int maxPositions;

        /**
         * Number of influences of each position of the block.
         */
        private final int[] sizes;

        /**
         * Joint of each influence of the block.
         */
        private final int[] blockJoints = new int[MAX_POSITION_INFLUENCES];

        /**
         * Index of the weight of each influence of the block.
         */
        private final int[] weightIndices = new int[MAX_POSITION_INFLUENCES];

        /**
         * Weight of each influence of the block.
         */
        private final float[] blockWeights = new float[MAX_POSITION_INFLUENCES];

        /**
         * Influences kept for the positions of the block.
         */
        private final InfluenceSelector.Target target;

        /**
         * Window of the staged {@code vcount}.
         */
        private int[] window = new int[0];

        /**
         * Number of values of {@code vcount} that have been used.
         */
        private long used;

        /**
         * Position of the next value in the window.
         */
        private int windowPosition;

        /**
         * Number of positions of the block, counting the one being read.
         */
        private int size;

        /**
         * Number of influences of the block that have been read.
         */
        private int total;

        /**
         * Number of influences of the last position that have not been read.
         */
        private int pending;

        /**
         * Number of values of the influence being read.
         */
        private int component;

        /**
         * Joint of the influence being read.
         */
        private int joint;

        /**
         * Index of the weight of the influence being read.
         */
        private int weight;

        /**
         * Constructor.
         *
         * @param weightSource source of the weights, whose file access is open.
         */
        Block(final SourceData weightSource) {
            this.weightSource = weightSource;
            jointOffset = find(weightInputs, JOINT).offset();
            weightOffset = find(weightInputs, WEIGHT).offset();
            stride = weightInputs.stream().mapToInt(Input::offset).max().orElse(0) + 1;
            maxPositions = Math.max(1, Math.min(BLOCK_POSITIONS, MAX_POSITION_INFLUENCES / influencesPerVertex));
            sizes = new int[maxPositions];
            target = new InfluenceSelector.Target(new short[maxPositions * influencesPerVertex],
                    new float[maxPositions * influencesPerVertex], influencesPerVertex);
        }

        @Override
        public void onLong(final long value) throws GeometryDataException {
            try {
                if (component == 0 && pending == 0 && !openPosition()) {
                    throw new GeometryDataException("v has more values than vcount says");
                }
                if (component == jointOffset) {
                    joint = jointIndex(value);
                }
                if (component == weightOffset) {
                    weight = weightIndex(value);
                }
                if (++component == stride) {
                    component = 0;
                    blockJoints[total] = joint;
                    weightIndices[total] = weight;
                    total++;
                    pending--;
                }
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public void onDouble(final double value) throws GeometryDataException {
            throw new GeometryDataException("An index is not an integer: " + value);
        }

        /**
         * Completes the positions once {@code v} has ended.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if values are missing.
         */
        void finish() throws IOException, GeometryDataException {
            if (component != 0 || pending != 0 || openPosition()) {
                throw new GeometryDataException("v has fewer values than vcount says");
            }
            flush();
        }

        /**
         * Checks an index of a joint.
         *
         * @param value index, -1 for the bind shape.
         * @return position of the joint, with the bind shape after the last one.
         * @throws GeometryDataException if it is out of range, or the bind shape is one joint too many.
         */
        private int jointIndex(final long value) throws GeometryDataException {
            if (value < BIND_SHAPE_INDEX || value >= jointNames.size()) {
                throw new GeometryDataException("Joint index out of range: " + value);
            }
            if (value != BIND_SHAPE_INDEX) {
                return (int) value;
            }
            checkRoomForBindShape();
            return jointNames.size();
        }

        /**
         * Checks an index of a weight.
         *
         * @param value index.
         * @return the index.
         * @throws GeometryDataException if it is out of range.
         */
        private int weightIndex(final long value) throws GeometryDataException {
            if (value < 0 || value >= weightSource.count()) {
                throw new GeometryDataException("Weight index out of range: " + value);
            }
            return (int) value;
        }

        /**
         * Checks that the bind shape can be one more joint.
         *
         * @throws GeometryDataException if the skin already has the maximum number of joints.
         */
        private void checkRoomForBindShape() throws GeometryDataException {
            if (jointNames.size() >= SceneSkin.MAX_JOINTS) {
                throw tooManyJoints();
            }
        }

        /**
         * Starts the next position that has influences, completing those that have none. The block is written first
         * when the position does not fit in it.
         *
         * @return false if there are no more positions with influences.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the data cannot be read.
         */
        private boolean openPosition() throws IOException, GeometryDataException {
            while (used < positionCount) {
                final var n = nextSize();
                if (size == maxPositions || total + n > MAX_POSITION_INFLUENCES) {
                    flush();
                }
                sizes[size++] = n;
                if (n > 0) {
                    pending = n;
                    return true;
                }
            }
            return false;
        }

        /**
         * Gets the next value of {@code vcount}.
         *
         * @return number of influences of the next position.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file cannot be read.
         */
        private int nextSize() throws IOException, GeometryDataException {
            if (windowPosition == window.length) {
                window = counts.readInts(used * Integer.BYTES, Integer.BYTES,
                        (int) Math.min(WINDOW_COUNTS, positionCount - used));
                windowPosition = 0;
            }
            used++;
            return window[windowPosition++];
        }

        /**
         * Reads the weights of the block, selects the influences of its positions and writes them.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the weights cannot be read.
         */
        private void flush() throws IOException, GeometryDataException {
            final var weightStaging = weightSource.staging();
            final var weightStride = weightSource.stride();
            // each element is one weight, weightStride floats after the previous one
            StagedGather.gather((long) weightSource.offset() * Float.BYTES, weightIndices, total,
                    weightStride * Float.BYTES, 1, (offset, count) -> {
                        final var read = weightStaging.readFloats(offset, (count - 1) * weightStride + 1);
                        final var values = new float[count];
                        for (var i = 0; i < count; i++) {
                            values[i] = read[i * weightStride];
                        }
                        return values;
                    }, blockWeights);

            var first = 0;
            for (var position = 0; position < size; position++) {
                InfluenceSelector.select(blockJoints, blockWeights, first, sizes[position], target, position);
                applyBindShape(position, first, sizes[position]);
                first += sizes[position];
            }
            final var length = size * influencesPerVertex;
            for (var i = 0; i < length; i++) {
                joints.putShort(target.joints()[i]);
                weights.putFloat(target.weights()[i]);
            }
            size = 0;
            total = 0;
        }

        /**
         * Gives the bind shape to a position without a positive weight, and records whether a position uses it.
         *
         * @param position position of the block.
         * @param first    index of its first influence.
         * @param count    number of its influences.
         * @throws GeometryDataException if the bind shape is needed and is one joint too many.
         */
        private void applyBindShape(final int position, final int first, final int count)
                throws GeometryDataException {
            final var start = position * influencesPerVertex;
            var weighted = false;
            for (var i = first; i < first + count && !weighted; i++) {
                weighted = blockWeights[i] > 0.0f && Float.isFinite(blockWeights[i]);
            }
            if (!weighted) {
                checkRoomForBindShape();
                target.joints()[start] = (short) jointNames.size();
                usesBindShape = true;
                return;
            }
            for (var i = start; i < start + influencesPerVertex; i++) {
                if (target.weights()[i] > 0.0f && Short.toUnsignedInt(target.joints()[i]) == jointNames.size()) {
                    usesBindShape = true;
                }
            }
        }
    }
}
