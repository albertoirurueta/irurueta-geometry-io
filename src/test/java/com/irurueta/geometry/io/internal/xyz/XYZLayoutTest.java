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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.XYZColumn;
import java.util.List;
import org.junit.jupiter.api.Test;


/**
 * Tests for {@link XYZLayout}.
 */
class XYZLayoutTest {

    /**
     * Name of the first attribute of a layout with extra columns.
     */
    private static final String SCALAR_0 = "scalar_0";

    /**
     * Name of the second attribute of a layout with extra columns.
     */
    private static final String SCALAR_1 = "scalar_1";

    /**
     * Number three.
     */
    private static final int THREE = 3;

    /**
     * Number four.
     */
    private static final int FOUR = 4;

    /**
     * Number six.
     */
    private static final int SIX = 6;

    /**
     * Number of columns of the layout with 5 columns.
     */
    private static final int FIVE = 5;

    /**
     * Number of columns of the layout with 8 columns.
     */
    private static final int EIGHT = 8;

    /**
     * Number of columns of the layout with 9 columns.
     */
    private static final int NINE = 9;

    /**
     * Number of columns of the layout with 10 columns.
     */
    private static final int TEN = 10;

    /**
     * Name of an attribute that has no alias.
     */
    private static final String CUSTOM = "Temperature";

    /**
     * Verifies that three columns are x y z.
     */
    @Test
    void detect_whenThreeColumns_returnsXyz() {
        final var layout = XYZLayout.detect(List.of("1.5 2 3"), null);

        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
    }

    /**
     * Verifies that four columns add the intensity.
     */
    @Test
    void detect_whenFourColumns_returnsIntensity() {
        final var layout = XYZLayout.detect(List.of("1 2 3 4"), null);

        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.INTENSITY);
    }

    /**
     * Verifies that six whole columns are colours.
     */
    @Test
    void detect_whenSixColumnsWhole_returnsColors() {
        final var layout = XYZLayout.detect(List.of("1.5 2.5 3.5 255 0 128", "1 2 3 10 20 30"), null);

        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.RED, XYZColumn.GREEN,
                XYZColumn.BLUE);
        assertTrue(layout.hasColors());
        assertFalse(layout.hasNormals());
    }

    /**
     * Verifies that six columns with a decimal value are normals.
     */
    @Test
    void detect_whenSixColumnsWithDecimal_returnsNormals() {
        final var layout = XYZLayout.detect(List.of("1 2 3 0 0 1", "1 2 3 0.0 0 1"), null);

        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y,
                XYZColumn.NORMAL_Z);
        assertTrue(layout.hasNormals());
    }

    /**
     * Verifies that six columns above 255 are normals.
     */
    @Test
    void detect_whenSixColumnsAbove255_returnsNormals() {
        final var layout = XYZLayout.detect(List.of("1 2 3 256 0 1"), null);

        assertEquals(XYZColumn.NORMAL_X, layout.column(THREE));
    }

    /**
     * Verifies that a value with more than three digits is not a colour.
     */
    @Test
    void detect_whenSixColumnsWithLongNumber_returnsNormals() {
        final var layout = XYZLayout.detect(List.of("1 2 3 0001 0 1"), null);

        assertEquals(XYZColumn.NORMAL_X, layout.column(THREE));
    }

    /**
     * Verifies that seven columns are the PTS layout.
     */
    @Test
    void detect_whenSevenColumns_returnsPts() {
        final var layout = XYZLayout.detect(List.of("1 2 3 500 10 20 30"), null);

        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.INTENSITY, XYZColumn.RED,
                XYZColumn.GREEN, XYZColumn.BLUE);
    }

    /**
     * Verifies that nine columns with whole colours in 4 to 6 are colours then normals.
     */
    @Test
    void detect_whenNineColumnsWhole_returnsColorsThenNormals() {
        final var layout = XYZLayout.detect(List.of("1 2 3 10 20 30 0.0 0.0 1.0"), null);

        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.RED, XYZColumn.GREEN,
                XYZColumn.BLUE, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y, XYZColumn.NORMAL_Z);
    }

    /**
     * Verifies that nine columns without whole values in 4 to 6 are normals then colours.
     */
    @Test
    void detect_whenNineColumnsNotWhole_returnsNormalsThenColors() {
        final var layout = XYZLayout.detect(List.of("1 2 3 0.1 0.2 0.9 10 20 30"), null);

        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y,
                XYZColumn.NORMAL_Z, XYZColumn.RED, XYZColumn.GREEN, XYZColumn.BLUE);
    }

    /**
     * Verifies that ten columns hold intensity, colours and normals.
     */
    @Test
    void detect_whenTenColumns_returnsIntensityColorsNormals() {
        final var layout = XYZLayout.detect(List.of("1 2 3 4 10 20 30 0.0 0.0 1.0"), null);

        assertEquals(TEN, layout.size());
        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.INTENSITY, XYZColumn.RED,
                XYZColumn.GREEN, XYZColumn.BLUE, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y, XYZColumn.NORMAL_Z);
    }

    /**
     * Verifies that other counts give scalar attributes after x y z.
     */
    @Test
    void detect_whenFiveColumns_returnsScalars() {
        final var layout = XYZLayout.detect(List.of("1 2 3 4 5"), null);

        assertEquals(FIVE, layout.size());
        assertEquals(XYZColumn.Z, layout.column(2));
        assertNull(layout.column(THREE));
        assertEquals(SCALAR_0, layout.attributeName(THREE));
        assertEquals(SCALAR_1, layout.attributeName(FOUR));
        assertNull(layout.attributeName(0));
    }

    /**
     * Verifies that eight columns give scalar attributes.
     */
    @Test
    void detect_whenEightColumns_returnsScalars() {
        final var layout = XYZLayout.detect(List.of("1 2 3 4 5 6 7 8"), null);

        assertEquals(EIGHT, layout.size());
        assertEquals("scalar_4", layout.attributeName(EIGHT - 1));
    }

    /**
     * Verifies that comments, blanks, point counts are skipped when detecting.
     */
    @Test
    void detect_whenCommentsBlankAndPointCount_skipsThem() {
        final var layout = XYZLayout.detect(List.of("# comment", "// other", "", "   ", "100", "1,2,3,4"), null);

        assertEquals(XYZColumn.INTENSITY, layout.column(THREE));
        assertEquals(XYZColumn.INTENSITY, layout.column(layout.indexOf(XYZColumn.INTENSITY)));
    }

    /**
     * Verifies that a line of names that starts with a hash sets the columns, without the hash as a column.
     */
    @Test
    void detect_whenNamesLineStartsWithHash_usesNames() {
        final var layout = XYZLayout.detect(List.of("# x y z", "1 2 3"), null);

        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
    }

    /**
     * Verifies that a line of names sets the columns.
     */
    @Test
    void detect_whenNamesLine_usesNames() {
        final var layout = XYZLayout.detect(List.of("// X Y Z R G B", "1 2 3 4 5 6"), null);

        assertEquals(XYZColumn.RED, layout.column(THREE));
    }

    /**
     * Verifies that after the data starts a names line is not used.
     */
    @Test
    void detect_whenNamesLineAfterData_ignoresIt() {
        final var layout = XYZLayout.detect(List.of("1 2 3", "x y z nx ny nz"), null);

        assertEquals(THREE, layout.size());
    }

    /**
     * Verifies that only the first sample lines are examined.
     */
    @Test
    void detect_whenManyLines_examinesOnlyTheFirstOnes() {
        final var lines = new java.util.ArrayList<String>();
        for (var i = 0; i < XYZLayout.MAX_SAMPLE_LINES; i++) {
            lines.add("1 2 3 10 20 30");
        }
        lines.add("1 2 3 0.5 0.5 0.5");

        final var layout = XYZLayout.detect(lines, null);

        assertEquals(XYZColumn.RED, layout.column(THREE));
    }

    /**
     * Verifies that a line with fewer columns than the layout is tolerated when checking colours.
     */
    @Test
    void detect_whenLaterLineIsShort_isTolerated() {
        final var layout = XYZLayout.detect(List.of("1 2 3 10 20 30", "1 2 3 10"), null);

        assertEquals(XYZColumn.RED, layout.column(THREE));
    }

    /**
     * Verifies that there must be data lines.
     */
    @Test
    void detect_whenNoData_throwsIllegalArgumentException() {
        final var lines = List.of("# only comment", "10");

        assertThrows(IllegalArgumentException.class, () -> XYZLayout.detect(lines, null));
    }

    /**
     * Verifies that a data line needs 3 columns.
     */
    @Test
    void detect_whenTwoColumns_throwsIllegalArgumentException() {
        final var lines = List.of("1 2");

        assertThrows(IllegalArgumentException.class, () -> XYZLayout.detect(lines, null));
    }

    /**
     * Verifies the names, their aliases and the case.
     */
    @Test
    void fromNames_whenAliasesAndCase_mapsColumns() {
        final var layout = XYZLayout.fromNames("X,Y,Z,R,Green,BLUE,NX,Normal_Y,nz,I", null);

        assertColumns(layout, XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.RED, XYZColumn.GREEN,
                XYZColumn.BLUE, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y, XYZColumn.NORMAL_Z, XYZColumn.INTENSITY);
    }

    /**
     * Verifies the long names.
     */
    @Test
    void fromNames_whenLongNames_mapsColumns() {
        final var layout = XYZLayout.fromNames("x y z red green blue normal_x ny normal_z intensity", null);

        assertEquals(XYZColumn.RED, layout.column(THREE));
        assertEquals(XYZColumn.NORMAL_X, layout.column(SIX));
        assertEquals(XYZColumn.NORMAL_Z, layout.column(EIGHT));
        assertEquals(XYZColumn.INTENSITY, layout.column(NINE));
    }

    /**
     * Verifies that an unknown name is an attribute with its own name.
     */
    @Test
    void fromNames_whenUnknownName_isAttribute() {
        final var layout = XYZLayout.fromNames("// x y z " + CUSTOM, null);

        assertNull(layout.column(THREE));
        assertEquals(CUSTOM, layout.attributeName(THREE));
    }

    /**
     * Verifies that a line without names is rejected.
     */
    @Test
    void fromNames_whenBlank_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> XYZLayout.fromNames("  // ", null));
    }

    /**
     * Verifies that names must include x y z.
     */
    @Test
    void fromNames_whenNoCoordinates_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> XYZLayout.fromNames("a b c", null));
    }

    /**
     * Verifies that a repeated attribute name is rejected.
     */
    @Test
    void fromNames_whenRepeatedAttribute_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> XYZLayout.fromNames("x y z a a", null));
    }

    /**
     * Verifies that a blank attribute name is rejected.
     */
    @Test
    void of_whenBlankAttribute_throwsIllegalArgumentException() {
        final var columns = new XYZColumn[]{XYZColumn.X, XYZColumn.Y, XYZColumn.Z, null};
        final var names = new String[]{null, null, null, " "};

        assertThrows(IllegalArgumentException.class, () -> XYZLayout.ofColumns(columns, names));
    }

    /**
     * Verifies that explicit columns with skip are accepted and skip may repeat.
     */
    @Test
    void of_whenSkipRepeated_isAccepted() {
        final var layout = XYZLayout.of(XYZColumn.SKIP, XYZColumn.X, XYZColumn.SKIP, XYZColumn.Y, XYZColumn.Z);

        assertEquals(1, layout.indexOf(XYZColumn.X));
        assertEquals(-1, layout.indexOf(XYZColumn.RED));
    }

    /**
     * Verifies that columns and attributes can be mixed.
     */
    @Test
    void of_whenColumnsAndAttributes_isAccepted() {
        final var columns = new XYZColumn[]{XYZColumn.X, XYZColumn.Y, XYZColumn.Z, null};
        final var names = new String[]{null, null, null, CUSTOM};

        final var layout = XYZLayout.ofColumns(columns, names);

        assertEquals(CUSTOM, layout.attributeName(THREE));
    }

    /**
     * Verifies that a missing coordinate is rejected.
     */
    @Test
    void of_whenMissingZ_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> XYZLayout.of(XYZColumn.X, XYZColumn.Y));
    }

    /**
     * Verifies that a repeated column is rejected.
     */
    @Test
    void of_whenRepeatedColumn_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> XYZLayout.of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.X));
    }

    /**
     * Verifies that partial normals are rejected.
     */
    @Test
    void of_whenPartialNormals_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> XYZLayout.of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y));
    }

    /**
     * Verifies that partial colours are rejected.
     */
    @Test
    void of_whenPartialColors_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> XYZLayout.of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.RED));
    }

    /**
     * Verifies that a null column is rejected.
     */
    @Test
    void of_whenNullColumn_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> XYZLayout.of(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, null));
    }

    /**
     * Verifies that null arrays are rejected.
     */
    @Test
    void of_whenNullArrays_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> XYZLayout.of((XYZColumn[]) null));
        assertThrows(IllegalArgumentException.class, () -> XYZLayout.ofColumns(null, new String[0]));
    }

    /**
     * Verifies that arrays of different length are rejected.
     */
    @Test
    void of_whenDifferentLengths_throwsIllegalArgumentException() {
        final var columns = new XYZColumn[]{XYZColumn.X, XYZColumn.Y, XYZColumn.Z};

        assertThrows(IllegalArgumentException.class, () -> XYZLayout.ofColumns(columns, new String[1]));
    }

    /**
     * Verifies that a position with a column and a name is rejected.
     */
    @Test
    void of_whenColumnAndName_throwsIllegalArgumentException() {
        final var columns = new XYZColumn[]{XYZColumn.X, XYZColumn.Y, XYZColumn.Z};
        final var names = new String[]{CUSTOM, null, null};

        assertThrows(IllegalArgumentException.class, () -> XYZLayout.ofColumns(columns, names));
    }

    /**
     * Verifies the automatic separators and runs of them.
     */
    @Test
    void split_whenAutomaticSeparators_splitsRuns() {
        final var tokens = XYZLayout.split("  1 \t 2,,3 ; 4;", null);

        assertEquals(List.of("1", "2", "3", "4"), tokens);
    }

    /**
     * Verifies a line with no tokens.
     */
    @Test
    void split_whenBlank_returnsEmpty() {
        assertTrue(XYZLayout.split("   ", null).isEmpty());
    }

    /**
     * Verifies a given set of separators: other characters are not separators.
     */
    @Test
    void split_whenGivenSeparators_usesOnlyThem() {
        assertEquals(List.of("1 2", "3"), XYZLayout.split("1 2|3", "|"));
        assertEquals(List.of("1", "2", "3"), XYZLayout.split("1;;2:3", ";:"));
        assertEquals(List.of("1,2"), XYZLayout.split("1,2", " "));
    }

    /**
     * Verifies that separators must be ASCII and not empty.
     */
    @Test
    void checkSeparators_whenInvalid_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> XYZLayout.checkSeparators(""));
        assertThrows(IllegalArgumentException.class, () -> XYZLayout.checkSeparators("\u00e9"));
    }

    /**
     * Verifies that valid separators are accepted.
     */
    @Test
    void checkSeparators_whenValid_doesNotThrow() {
        XYZLayout.checkSeparators(null);
        XYZLayout.checkSeparators(" ,");
        assertTrue(true);
    }

    /**
     * Verifies comments.
     */
    @Test
    void isComment_whenStartsWithMarker_returnsTrue() {
        assertTrue(XYZLayout.isComment("# hello", null));
        assertTrue(XYZLayout.isComment("  // hello world", null));
        assertTrue(XYZLayout.isComment("// x y", null));
        assertFalse(XYZLayout.isComment("1 2 3", null));
        assertFalse(XYZLayout.isComment("// x y z", null));
    }

    /**
     * Verifies point count lines.
     */
    @Test
    void isPointCount_whenSingleWholeNumber_returnsTrue() {
        assertTrue(XYZLayout.isPointCount(" 12345 ", null));
        assertFalse(XYZLayout.isPointCount("12.5", null));
        assertFalse(XYZLayout.isPointCount("1 2", null));
        assertFalse(XYZLayout.isPointCount("", null));
        assertFalse(XYZLayout.isPointCount("-3", null));
    }

    /**
     * Verifies names lines.
     */
    @Test
    void isNamesLine_whenNamesOrData_detectsThem() {
        assertTrue(XYZLayout.isNamesLine("X,Y,Z,R,G,B", null));
        assertTrue(XYZLayout.isNamesLine("//x y z", null));
        assertFalse(XYZLayout.isNamesLine("1 2 3", null));
        assertFalse(XYZLayout.isNamesLine("x y", null));
        assertFalse(XYZLayout.isNamesLine("a b c", null));
        assertFalse(XYZLayout.isNamesLine("x y z 1", null));
        assertFalse(XYZLayout.isNamesLine("x x y", null));
    }

    /**
     * Verifies that separators other than the automatic ones are used by the checks.
     */
    @Test
    void isNamesLine_whenGivenSeparator_usesIt() {
        assertTrue(XYZLayout.isNamesLine("x|y|z", "|"));
        assertFalse(XYZLayout.isNamesLine("x|y|z", " "));
    }

    /**
     * Verifies that a layout built from explicit columns does not change when the array changes.
     */
    @Test
    void of_whenArrayModifiedAfterwards_layoutIsUnchanged() {
        final var columns = new XYZColumn[]{XYZColumn.X, XYZColumn.Y, XYZColumn.Z};

        final var layout = XYZLayout.of(columns);
        columns[0] = XYZColumn.SKIP;

        assertEquals(XYZColumn.X, layout.column(0));
    }

    /**
     * Checks the columns of a layout.
     *
     * @param layout   layout to check.
     * @param expected expected columns.
     */
    private static void assertColumns(final XYZLayout layout, final XYZColumn... expected) {
        assertEquals(expected.length, layout.size());
        for (var i = 0; i < expected.length; i++) {
            assertEquals(expected[i], layout.column(i));
        }
    }
}
