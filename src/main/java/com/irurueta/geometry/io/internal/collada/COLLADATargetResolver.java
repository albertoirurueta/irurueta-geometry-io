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
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Camera;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Effect;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Node;
import com.irurueta.geometry.io.internal.collada.COLLADAModel.Property;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Resolves the targets of the channels of a COLLADA document: {@code id/sid/sid}, optionally followed by
 * {@code .MEMBER}, {@code (i)} or {@code (i)(j)}. The last scoped identifier is searched in the element of the
 * identifier, whatever the ones in between are: the operations of a node, the parameters and the shading properties of
 * an effect, or the values of a camera. The members are {@code X}, {@code Y}, {@code Z} and {@code ANGLE} of
 * operations of nodes, and {@code R}, {@code G}, {@code B} and {@code A} of colors. {@code (i)(j)} is the element of a
 * matrix in column {@code i} and row {@code j}.
 * <p>
 * The weights of morph controllers have their own syntax, without {@code /}: the identifier of the source of the
 * weights, or of its {@code float_array}, selects all of them, and {@code id(i)} the weight that the accessor of that
 * source has at position {@code i} of the array.
 * <p>
 * Targets that do not exist, or that the scene does not model (lights, shininess, other values of controllers,
 * textures, {@code extra} elements and members that do not fit in the element), are not resolved.
 */
final class COLLADATargetResolver {

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Position of the angle among the values of an axis rotation.
     */
    private static final int ROTATION_ANGLE = 3;

    /**
     * Members of vectors, in the order of their values.
     */
    private static final String VECTOR_MEMBERS = "XYZ";

    /**
     * Members of colors, in the order of their values.
     */
    private static final String COLOR_MEMBERS = "RGBA";

    /**
     * Member of the angle of a rotation or a skew.
     */
    private static final String ANGLE_MEMBER = "ANGLE";

    /**
     * Segment with one or two indices: name, first index and optional second index.
     */
    private static final Pattern INDICES = Pattern.compile("([^()]*)\\((\\d{1,4})\\)(?:\\((\\d{1,4})\\))?");

    /**
     * Identifier of a source of morph weights followed by one index, which fits in an {@code int}.
     */
    private static final Pattern WEIGHT_INDEX = Pattern.compile("(.+)\\((\\d{1,9})\\)");

    /**
     * Shading properties of effects that can be animated.
     */
    private static final List<String> PROPERTIES = List.of(COLLADAModel.AMBIENT, COLLADAModel.DIFFUSE,
            COLLADAModel.SPECULAR, COLLADAModel.EMISSION, COLLADAModel.TRANSPARENT, COLLADAModel.TRANSPARENCY);

    /**
     * Document.
     */
    private final COLLADAModel model;

    /**
     * Constructor.
     *
     * @param model document, read with animated reading enabled.
     */
    COLLADATargetResolver(final COLLADAModel model) {
        this.model = model;
    }

    /**
     * Resolves the target of a channel.
     *
     * @param target value of the {@code target} attribute, or null.
     * @return element and range of its values, or empty if the channel must be skipped.
     */
    Optional<Target> resolve(final String target) {
        if (target == null) {
            return Optional.empty();
        }
        final var text = target.trim();
        final var first = text.indexOf('/');
        if (first < 0) {
            return resolveMorph(text);
        }
        final var id = text.substring(0, first);
        final var selection = Selection.parse(text.substring(text.lastIndexOf('/') + 1));
        if (selection == null) {
            return Optional.empty();
        }

        final var node = model.getNodes().get(id);
        if (node != null) {
            return resolveNode(node, selection);
        }
        final var effect = model.getEffects().get(id);
        if (effect != null) {
            return resolveEffect(id, effect, selection);
        }
        final var camera = model.getCameras().get(id);
        return camera != null ? resolveCamera(id, camera, selection) : Optional.empty();
    }

    /**
     * Resolves the target of the weights of a morph controller.
     *
     * @param text target without {@code /}.
     * @return target, or empty.
     */
    private Optional<Target> resolveMorph(final String text) {
        final var sources = model.getMorphWeightSources();
        final var all = sources.get(text);
        if (all != null) {
            return Optional.of(new MorphTarget(all.controller(), 0, all.count()));
        }
        final var matcher = WEIGHT_INDEX.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        final var source = sources.get(matcher.group(1));
        if (source == null) {
            return Optional.empty();
        }
        final var position = Integer.parseInt(matcher.group(2)) - source.offset();
        if (position < 0 || position % source.stride() != 0 || position / source.stride() >= source.count()) {
            return Optional.empty();
        }
        return Optional.of(new MorphTarget(source.controller(), position / source.stride(), 1));
    }

    /**
     * Resolves the target of an operation of a node.
     *
     * @param node      node.
     * @param selection scoped identifier and member or indices.
     * @return target, or empty.
     */
    private static Optional<Target> resolveNode(final Node node, final Selection selection) {
        final var operations = node.operations();
        for (var i = 0; i < operations.size(); i++) {
            final var operation = operations.get(i);
            if (selection.sid().equals(operation.getName())) {
                final var index = i;
                return range(operation, selection)
                        .map(range -> new NodeTarget(node, index, range.first(), range.count()));
            }
        }
        return Optional.empty();
    }

    /**
     * Gets the values of an operation that are selected.
     *
     * @param operation operation.
     * @param selection member or indices.
     * @return range, or empty if it does not fit in the operation.
     */
    private static Optional<Range> range(final TransformOperation operation, final Selection selection) {
        final var type = operation.getType();
        final var count = operation.getValues().length;
        if (selection.member() != null) {
            final var position = ANGLE_MEMBER.equals(selection.member())
                    ? angle(type) : vectorPosition(type, selection.member());
            return position < 0 ? Optional.empty() : Optional.of(new Range(position, 1));
        }
        if (selection.first() == null) {
            return Optional.of(new Range(0, count));
        }
        final int first = selection.first();
        if (type == TransformOperation.Type.MATRIX) {
            // only both indices select an element of a matrix, which is stored by columns
            final var second = selection.second();
            return second != null && first < MATRIX_SIZE && second < MATRIX_SIZE
                    ? Optional.of(new Range(first * MATRIX_SIZE + second, 1)) : Optional.empty();
        }
        return selection.second() == null && first < count ? Optional.of(new Range(first, 1)) : Optional.empty();
    }

    /**
     * Gets the position of a member of a vector in an operation.
     *
     * @param type   type of operation.
     * @param member name of the member.
     * @return position, or -1 if the operation does not have it.
     */
    private static int vectorPosition(final TransformOperation.Type type, final String member) {
        return switch (type) {
            case TRANSLATION, SCALE, AXIS_ROTATION -> positionIn(VECTOR_MEMBERS, member);
            default -> -1;
        };
    }

    /**
     * Gets the position of a member among those of a kind of value.
     *
     * @param members names of the members, of one character each.
     * @param member  name of the member.
     * @return position, or -1 if it is not one of them.
     */
    private static int positionIn(final String members, final String member) {
        return member.length() == 1 ? members.indexOf(member) : -1;
    }

    /**
     * Gets the position of the angle of an operation.
     *
     * @param type type of operation.
     * @return position, or -1 if it has no angle.
     */
    private static int angle(final TransformOperation.Type type) {
        return switch (type) {
            case AXIS_ROTATION -> ROTATION_ANGLE;
            case SKEW -> 0;
            default -> -1;
        };
    }

    /**
     * Resolves the target of a parameter or a shading property of an effect.
     *
     * @param id        identifier of the effect.
     * @param effect    effect.
     * @param selection scoped identifier and member or indices.
     * @return target, or empty.
     */
    private static Optional<Target> resolveEffect(final String id, final Effect effect, final Selection selection) {
        final var sid = selection.sid();
        final var names = new ArrayList<String>();
        float[] value = null;
        for (final var name : PROPERTIES) {
            final var property = effect.properties().get(name);
            if (property != null && sid.equals(property.sid()) && property.value() != null) {
                names.add(name);
                value = property.value();
            }
        }
        final var param = effect.params().get(sid);
        if (names.isEmpty() && param != null && param.value() != null) {
            value = param.value();
            for (final var name : PROPERTIES) {
                if (refersTo(effect.properties().get(name), sid)) {
                    names.add(name);
                }
            }
        }
        if (names.isEmpty()) {
            return Optional.empty();
        }
        return componentRange(value.length, selection)
                .map(range -> new EffectTarget(id, names, range.first(), range.count()));
    }

    /**
     * Checks whether the value of a property is that of a parameter.
     *
     * @param property property, or null.
     * @param sid      scoped identifier of the parameter.
     * @return true if it is.
     */
    private static boolean refersTo(final Property property, final String sid) {
        return property != null && property.value() == null && sid.equals(property.param());
    }

    /**
     * Gets the values of a color or a number that are selected.
     *
     * @param count     number of values: more than one for a color.
     * @param selection member or indices.
     * @return range, or empty if it does not fit.
     */
    private static Optional<Range> componentRange(final int count, final Selection selection) {
        if (selection.member() != null) {
            final var position = positionIn(COLOR_MEMBERS, selection.member());
            return count > 1 && position >= 0 && position < count
                    ? Optional.of(new Range(position, 1)) : Optional.empty();
        }
        if (selection.first() == null) {
            return Optional.of(new Range(0, count));
        }
        return selection.second() == null && selection.first() < count
                ? Optional.of(new Range(selection.first(), 1)) : Optional.empty();
    }

    /**
     * Resolves the target of a value of a camera.
     *
     * @param id        identifier of the camera.
     * @param camera    camera.
     * @param selection scoped identifier and member or indices.
     * @return target, or empty.
     */
    private static Optional<Target> resolveCamera(final String id, final Camera camera, final Selection selection) {
        // a camera value is a single number, which has no members
        if (selection.member() != null || componentRange(1, selection).isEmpty()) {
            return Optional.empty();
        }
        return camera.values().entrySet().stream()
                .filter(entry -> selection.sid().equals(entry.getValue().sid()))
                .map(entry -> (Target) new CameraTarget(id, entry.getKey()))
                .findFirst();
    }

    /**
     * Element that a channel animates.
     */
    sealed interface Target permits NodeTarget, EffectTarget, CameraTarget, MorphTarget {
    }

    /**
     * Values of an operation of a node.
     *
     * @param node      node of the document.
     * @param operation position of the operation in {@link Node#operations()}.
     * @param first     first value, in the order of {@link TransformOperation#getValues()}. Matrices are stored by
     *                  columns, whereas those of the document are written by rows. Angles are in radians in the
     *                  operation, and in degrees in the document.
     * @param count     number of values.
     */
    record NodeTarget(Node node, int operation, int first, int count) implements Target {
    }

    /**
     * Values of a color or number of an effect.
     *
     * @param effect     identifier of the effect.
     * @param properties names of the shading properties that have the value, which are several if a parameter is used
     *                   by several of them.
     * @param first      first component.
     * @param count      number of components.
     */
    record EffectTarget(String effect, List<String> properties, int first, int count) implements Target {

        /**
         * Copies the list.
         */
        EffectTarget {
            properties = List.copyOf(properties);
        }
    }

    /**
     * Value of a camera.
     *
     * @param camera  identifier of the camera.
     * @param element name of the element of the value, as in {@link Camera#values()}.
     */
    record CameraTarget(String camera, String element) implements Target {
    }

    /**
     * Consecutive weights of a morph controller.
     *
     * @param controller identifier of the controller.
     * @param first      first weight.
     * @param count      number of weights.
     */
    record MorphTarget(String controller, int first, int count) implements Target {
    }

    /**
     * Range of values.
     *
     * @param first first value.
     * @param count number of values.
     */
    private record Range(int first, int count) {
    }

    /**
     * Last segment of a target.
     *
     * @param sid    scoped identifier.
     * @param member name of the member, or null.
     * @param first  first index, or null.
     * @param second second index, or null.
     */
    private record Selection(String sid, String member, Integer first, Integer second) {

        /**
         * Parses the last segment of a target.
         *
         * @param segment segment.
         * @return selection, or null if its indices are malformed.
         */
        private static Selection parse(final String segment) {
            if (segment.indexOf('(') >= 0) {
                final var matcher = INDICES.matcher(segment);
                if (!matcher.matches()) {
                    return null;
                }
                final var second = matcher.group(3);
                return new Selection(matcher.group(1), null, Integer.valueOf(matcher.group(2)),
                        second != null ? Integer.valueOf(second) : null);
            }
            final var dot = segment.lastIndexOf('.');
            if (dot >= 0) {
                final var member = segment.substring(dot + 1);
                if (ANGLE_MEMBER.equals(member) || positionIn(VECTOR_MEMBERS, member) >= 0
                        || positionIn(COLOR_MEMBERS, member) >= 0) {
                    return new Selection(segment.substring(0, dot), member, null, null);
                }
            }
            return new Selection(segment, null, null, null);
        }
    }
}
