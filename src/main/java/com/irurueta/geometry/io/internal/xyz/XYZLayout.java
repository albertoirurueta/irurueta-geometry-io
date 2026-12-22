/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.xyz;

import com.irurueta.geometry.io.XYZColumn;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Columns of an XYZ / PTS / ASC / TXT text file: each one is an {@link XYZColumn} or the name of an attribute.
 * Besides holding the columns, it detects them from sample lines, reads them from a line of names and tokenizes
 * lines without regular expressions.
 * Local implementation because no irurueta dependency covers text parsing.
 */
public final class XYZLayout {

    /**
     * Maximum number of data lines examined to detect the columns.
     */
    public static final int MAX_SAMPLE_LINES = 64;

    /**
     * Prefix of the name of the attributes of the columns that have no meaning.
     */
    static final String SCALAR_PREFIX = "scalar_";

    /**
     * Prefix of a line comment.
     */
    private static final String COMMENT_HASH = "#";

    /**
     * Prefix of a line comment, also allowed before a line of names.
     */
    private static final String COMMENT_SLASHES = "//";

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Maximum number of digits of a colour component.
     */
    private static final int MAX_COLOR_DIGITS = 3;

    /**
     * Maximum ASCII code.
     */
    private static final int MAX_ASCII = 127;

    /**
     * Number of columns of a plain XYZ record, which is also the index of the first optional column.
     */
    private static final int COLUMNS_XYZ = 3;

    /**
     * Number of columns of the layout {@code x y z intensity}.
     */
    private static final int COLUMNS_INTENSITY = 4;

    /**
     * Number of columns of the layouts with colours or normals.
     */
    private static final int COLUMNS_SIX = 6;

    /**
     * Number of columns of the PTS layout.
     */
    private static final int COLUMNS_PTS = 7;

    /**
     * Number of columns with colours and normals.
     */
    private static final int COLUMNS_NINE = 9;

    /**
     * Number of columns with intensity, colours and normals.
     */
    private static final int COLUMNS_TEN = 10;

    /**
     * Column of each position, {@code null} when the position is an attribute.
     */
    private final XYZColumn[] columns;

    /**
     * Name of the attribute of each position, {@code null} when the position is an {@link XYZColumn}.
     */
    private final String[] attributeNames;

    /**
     * Constructor.
     *
     * @param columns        column of each position or {@code null} for an attribute.
     * @param attributeNames name of each position that is an attribute.
     * @throws IllegalArgumentException if the layout is not valid.
     */
    private XYZLayout(final XYZColumn[] columns, final String[] attributeNames) {
        validate(columns, attributeNames);
        this.columns = columns;
        this.attributeNames = attributeNames;
    }

    /**
     * Creates a layout from explicit columns.
     *
     * @param columns columns of the file, in order.
     * @return the layout.
     * @throws IllegalArgumentException if a column is {@code null} or the layout is not valid.
     */
    public static XYZLayout of(final XYZColumn... columns) {
        if (columns == null) {
            throw new IllegalArgumentException("columns must not be null");
        }
        return new XYZLayout(columns.clone(), new String[columns.length]);
    }

    /**
     * Detects the columns from the sample lines. A line of names before the data sets them. Otherwise they come
     * from the number of columns of the first data line, and from the first {@link #MAX_SAMPLE_LINES} data lines to
     * tell whole colours from decimal normals.
     *
     * @param lines      sample lines of the file.
     * @param separators ASCII separators or {@code null} for the automatic ones.
     * @return the layout.
     * @throws IllegalArgumentException if there is no data line or it has less than 3 columns.
     */
    public static XYZLayout detect(final List<String> lines, final String separators) {
        final var data = new ArrayList<List<String>>();
        for (final var line : lines) {
            if (data.isEmpty() && isNamesLine(line, separators)) {
                return fromNames(line, separators);
            }
            if (isData(line, separators)) {
                data.add(split(line, separators));
                if (data.size() >= MAX_SAMPLE_LINES) {
                    break;
                }
            }
        }
        if (data.isEmpty()) {
            throw new IllegalArgumentException("no data lines");
        }
        final var count = data.getFirst().size();
        return switch (count) {
            case COLUMNS_XYZ -> of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
            case COLUMNS_INTENSITY -> of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.INTENSITY);
            case COLUMNS_SIX -> isWhole(data, COLUMNS_XYZ) ? of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.RED,
                    XYZColumn.GREEN, XYZColumn.BLUE) : of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.NORMAL_X,
                    XYZColumn.NORMAL_Y, XYZColumn.NORMAL_Z);
            case COLUMNS_PTS -> of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.INTENSITY, XYZColumn.RED,
                    XYZColumn.GREEN, XYZColumn.BLUE);
            case COLUMNS_NINE -> isWhole(data, COLUMNS_XYZ) ? of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.RED,
                    XYZColumn.GREEN, XYZColumn.BLUE, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y, XYZColumn.NORMAL_Z)
                    : of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y,
                    XYZColumn.NORMAL_Z, XYZColumn.RED, XYZColumn.GREEN, XYZColumn.BLUE);
            case COLUMNS_TEN -> of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.INTENSITY, XYZColumn.RED,
                    XYZColumn.GREEN, XYZColumn.BLUE, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y, XYZColumn.NORMAL_Z);
            default -> scalars(count);
        };
    }

    /**
     * Splits a line into tokens. Runs of separators count as one and leading or trailing ones are ignored.
     *
     * @param line       line to split.
     * @param separators ASCII separator characters, or {@code null} for the automatic ones (space, tab, comma and
     *                   semicolon).
     * @return the tokens.
     */
    public static List<String> split(final String line, final String separators) {
        final var result = new ArrayList<String>();
        final var length = line.length();
        var start = -1;
        for (var i = 0; i < length; i++) {
            if (isSeparator(line.charAt(i), separators)) {
                if (start >= 0) {
                    result.add(line.substring(start, i));
                    start = -1;
                }
            } else if (start < 0) {
                start = i;
            }
        }
        if (start >= 0) {
            result.add(line.substring(start));
        }
        return result;
    }

    /**
     * Checks that every separator is an ASCII character.
     *
     * @param separators separators to check, {@code null} meaning automatic.
     * @throws IllegalArgumentException if the set is empty or a separator is not ASCII.
     */
    public static void checkSeparators(final String separators) {
        if (separators == null) {
            return;
        }
        if (separators.isEmpty()) {
            throw new IllegalArgumentException("separators must not be empty");
        }
        for (var i = 0; i < separators.length(); i++) {
            if (separators.charAt(i) > MAX_ASCII) {
                throw new IllegalArgumentException("separators must be ASCII");
            }
        }
    }

    /**
     * Indicates whether a line is a comment: it starts with {@code #} or {@code //} and is not a line of names.
     *
     * @param line       line to check.
     * @param separators ASCII separators or {@code null} for the automatic ones.
     * @return true if it is a comment.
     */
    public static boolean isComment(final String line, final String separators) {
        final var trimmed = line.stripLeading();
        return (trimmed.startsWith(COMMENT_HASH) || trimmed.startsWith(COMMENT_SLASHES))
                && !isNamesLine(line, separators);
    }

    /**
     * Indicates whether a line is the point count of a PTS file: a single whole number.
     *
     * @param line       line to check.
     * @param separators ASCII separators or {@code null} for the automatic ones.
     * @return true if it is a point count.
     */
    public static boolean isPointCount(final String line, final String separators) {
        final var tokens = split(line, separators);
        return tokens.size() == 1 && isDigits(tokens.getFirst());
    }

    /**
     * Indicates whether a line holds names of columns: at least 3 tokens, none of them a number, with {@code x},
     * {@code y} and {@code z} among them, optionally after {@code //}.
     *
     * @param line       line to check.
     * @param separators ASCII separators or {@code null} for the automatic ones.
     * @return true if it is a line of names.
     */
    public static boolean isNamesLine(final String line, final String separators) {
        final var tokens = split(stripNamesPrefix(line), separators);
        if (tokens.size() < COLUMNS_XYZ) {
            return false;
        }
        final Set<XYZColumn> found = EnumSet.noneOf(XYZColumn.class);
        for (final var token : tokens) {
            if (isNumber(token)) {
                return false;
            }
            final var column = columnOfName(token);
            if (column != null) {
                found.add(column);
            }
        }
        return found.contains(XYZColumn.X) && found.contains(XYZColumn.Y) && found.contains(XYZColumn.Z);
    }

    /**
     * Gets the number of columns.
     *
     * @return number of columns.
     */
    public int size() {
        return columns.length;
    }

    /**
     * Gets the column of a position.
     *
     * @param index position.
     * @return the column, or {@code null} when the position is an attribute.
     */
    public XYZColumn column(final int index) {
        return columns[index];
    }

    /**
     * Gets the attribute name of a position.
     *
     * @param index position.
     * @return the name, or {@code null} when the position is an {@link XYZColumn}.
     */
    public String attributeName(final int index) {
        return attributeNames[index];
    }

    /**
     * Indicates whether the layout has normals.
     *
     * @return true if it has normals.
     */
    public boolean hasNormals() {
        return indexOf(XYZColumn.NORMAL_X) >= 0;
    }

    /**
     * Indicates whether the layout has colours.
     *
     * @return true if it has colours.
     */
    public boolean hasColors() {
        return indexOf(XYZColumn.RED) >= 0;
    }

    /**
     * Creates a layout where each position is either a column or an attribute.
     *
     * @param columns        column of each position, {@code null} when it is an attribute.
     * @param attributeNames name of each position that is an attribute, {@code null} for the others.
     * @return the layout.
     * @throws IllegalArgumentException if the arrays differ in length, a position is neither or both, or the
     *                                  layout is not valid.
     */
    static XYZLayout ofColumns(final XYZColumn[] columns, final String[] attributeNames) {
        if (columns == null || attributeNames == null || columns.length != attributeNames.length) {
            throw new IllegalArgumentException("columns and attributeNames must have the same length");
        }
        return new XYZLayout(columns.clone(), attributeNames.clone());
    }

    /**
     * Creates a layout from a line of names, such as {@code X,Y,Z,R,G,B} or {@code // x y z intensity}.
     * Names are case-insensitive: {@code x y z}, {@code r/red}, {@code g/green}, {@code b/blue},
     * {@code nx/normal_x} (and y, z) and {@code i/intensity}. Any other name is an attribute with that name.
     *
     * @param line       line of names, optionally after {@code //}.
     * @param separators ASCII separators or {@code null} for the automatic ones.
     * @return the layout.
     * @throws IllegalArgumentException if the line has no names or the layout is not valid.
     */
    static XYZLayout fromNames(final String line, final String separators) {
        final var tokens = split(stripNamesPrefix(line), separators);
        final var count = tokens.size();
        if (count == 0) {
            throw new IllegalArgumentException("line has no names");
        }
        final var columns = new XYZColumn[count];
        final var names = new String[count];
        for (var i = 0; i < count; i++) {
            final var token = tokens.get(i);
            columns[i] = columnOfName(token);
            if (columns[i] == null) {
                names[i] = token;
            }
        }
        return new XYZLayout(columns, names);
    }

    /**
     * Gets the position of a column.
     *
     * @param column column to look for.
     * @return the position or -1 when it is not in the layout.
     */
    int indexOf(final XYZColumn column) {
        for (var i = 0; i < columns.length; i++) {
            if (columns[i] == column) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Creates the layout {@code x y z} followed by attributes named {@code scalar_<n>}.
     *
     * @param count total number of columns.
     * @return the layout.
     * @throws IllegalArgumentException if there are less than 3 columns.
     */
    private static XYZLayout scalars(final int count) {
        if (count < COLUMNS_XYZ) {
            throw new IllegalArgumentException("at least 3 columns are required");
        }
        final var columns = new XYZColumn[count];
        final var names = new String[count];
        columns[0] = XYZColumn.X;
        columns[1] = XYZColumn.Y;
        columns[2] = XYZColumn.Z;
        for (var i = COLUMNS_XYZ; i < count; i++) {
            names[i] = SCALAR_PREFIX + (i - COLUMNS_XYZ);
        }
        return new XYZLayout(columns, names);
    }

    /**
     * Validates the layout.
     *
     * @param columns        column of each position.
     * @param attributeNames attribute name of each position.
     * @throws IllegalArgumentException if the layout is not valid.
     */
    private static void validate(final XYZColumn[] columns, final String[] attributeNames) {
        final Set<XYZColumn> found = EnumSet.noneOf(XYZColumn.class);
        final var names = new HashSet<String>();
        for (var i = 0; i < columns.length; i++) {
            final var column = columns[i];
            final var name = attributeNames[i];
            if ((column == null) == (name == null)) {
                throw new IllegalArgumentException("position " + i + " must be a column or an attribute");
            }
            if (column == null) {
                if (name.isBlank() || !names.add(name)) {
                    throw new IllegalArgumentException("invalid or repeated attribute name at position " + i);
                }
            } else if (column != XYZColumn.SKIP && !found.add(column)) {
                throw new IllegalArgumentException("repeated column " + column);
            }
        }
        if (!found.containsAll(EnumSet.of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z))) {
            throw new IllegalArgumentException("X, Y and Z columns are required");
        }
        checkAllOrNone(found, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y, XYZColumn.NORMAL_Z);
        checkAllOrNone(found, XYZColumn.RED, XYZColumn.GREEN, XYZColumn.BLUE);
    }

    /**
     * Checks that a group of columns is complete or absent.
     *
     * @param found columns of the layout.
     * @param group columns of the group.
     * @throws IllegalArgumentException if only part of the group is present.
     */
    private static void checkAllOrNone(final Set<XYZColumn> found, final XYZColumn... group) {
        var count = 0;
        for (final var column : group) {
            if (found.contains(column)) {
                count++;
            }
        }
        if (count != 0 && count != group.length) {
            throw new IllegalArgumentException("incomplete group of columns: " + group[0]);
        }
    }

    /**
     * Removes the optional {@code //} or {@code #} that precedes a line of names.
     *
     * @param line line.
     * @return the line without the prefix.
     */
    private static String stripNamesPrefix(final String line) {
        final var trimmed = line.stripLeading();
        if (trimmed.startsWith(COMMENT_SLASHES)) {
            return trimmed.substring(COMMENT_SLASHES.length());
        }
        return trimmed.startsWith(COMMENT_HASH) ? trimmed.substring(COMMENT_HASH.length()) : trimmed;
    }

    /**
     * Gets the column of a name.
     *
     * @param name name, in any case.
     * @return the column or {@code null} for an attribute.
     */
    private static XYZColumn columnOfName(final String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "x" -> XYZColumn.X;
            case "y" -> XYZColumn.Y;
            case "z" -> XYZColumn.Z;
            case "r", "red" -> XYZColumn.RED;
            case "g", "green" -> XYZColumn.GREEN;
            case "b", "blue" -> XYZColumn.BLUE;
            case "nx", "normal_x" -> XYZColumn.NORMAL_X;
            case "ny", "normal_y" -> XYZColumn.NORMAL_Y;
            case "nz", "normal_z" -> XYZColumn.NORMAL_Z;
            case "i", "intensity" -> XYZColumn.INTENSITY;
            default -> null;
        };
    }

    /**
     * Indicates whether a line is a data line.
     *
     * @param line       line.
     * @param separators separators.
     * @return true if it is not blank, a comment, a point count or a line of names.
     */
    private static boolean isData(final String line, final String separators) {
        return !line.isBlank() && !isComment(line, separators) && !isPointCount(line, separators)
                && !isNamesLine(line, separators);
    }

    /**
     * Indicates whether three values starting at a position are whole colours in every line.
     *
     * @param data  tokens of the data lines.
     * @param start position of the first value.
     * @return true if all are whole numbers from 0 to 255.
     */
    private static boolean isWhole(final List<List<String>> data, final int start) {
        for (final var tokens : data) {
            for (var i = start; i < start + COLUMNS_XYZ && i < tokens.size(); i++) {
                if (!isWholeColor(tokens.get(i))) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Indicates whether a token is a whole number from 0 to 255.
     *
     * @param token token.
     * @return true if it is.
     */
    private static boolean isWholeColor(final String token) {
        return token.length() <= MAX_COLOR_DIGITS && isDigits(token) && Integer.parseInt(token) <= MAX_COLOR;
    }

    /**
     * Indicates whether a token is made only of decimal digits.
     *
     * @param token token.
     * @return true if it is not empty and has only digits.
     */
    private static boolean isDigits(final String token) {
        if (token.isEmpty()) {
            return false;
        }
        for (var i = 0; i < token.length(); i++) {
            final var c = token.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * Indicates whether a token is a number.
     *
     * @param token token.
     * @return true if it parses as a double.
     */
    private static boolean isNumber(final String token) {
        try {
            Double.parseDouble(token);
            return true;
        } catch (final NumberFormatException e) {
            return false;
        }
    }

    /**
     * Indicates whether a character is a separator.
     *
     * @param c          character.
     * @param separators separators or {@code null} for the automatic ones.
     * @return true if it is a separator.
     */
    private static boolean isSeparator(final char c, final String separators) {
        if (separators == null) {
            return c == ' ' || c == '\t' || c == ',' || c == ';';
        }
        return separators.indexOf(c) >= 0;
    }
}
