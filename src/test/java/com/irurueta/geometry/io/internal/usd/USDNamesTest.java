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

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashSet;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link USDNames}.
 */
class USDNamesTest {

    /**
     * Fallback used in the tests.
     */
    private static final String FALLBACK = "Mesh";

    /**
     * Number of equal names given to check linear time.
     */
    private static final int MANY = 100000;

    /**
     * Maximum time allowed for {@link #MANY} names.
     */
    private static final Duration LIMIT = Duration.ofSeconds(10);

    /**
     * Pattern of a valid identifier.
     */
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /**
     * Checks that a valid name is not changed.
     */
    @Test
    void identifier_whenValid_returnsSame() {
        assertEquals("Cube_1", USDNames.identifier("Cube_1", FALLBACK));
    }

    /**
     * Checks that a null name gives the fallback.
     */
    @Test
    void identifier_whenNull_returnsFallback() {
        assertEquals(FALLBACK, USDNames.identifier(null, FALLBACK));
    }

    /**
     * Checks that an empty name gives the fallback.
     */
    @Test
    void identifier_whenEmpty_returnsFallback() {
        assertEquals(FALLBACK, USDNames.identifier("", FALLBACK));
    }

    /**
     * Checks that a name with only symbols gives the fallback.
     */
    @Test
    void identifier_whenOnlySymbols_returnsFallback() {
        assertEquals(FALLBACK, USDNames.identifier("-- ??", FALLBACK));
    }

    /**
     * Checks that a fallback that is not valid is also converted.
     */
    @Test
    void identifier_whenFallbackStartsWithDigit_prefixesFallback() {
        assertEquals("_3d", USDNames.identifier("", "3d"));
    }

    /**
     * Checks that a name and a fallback that are unusable give an underscore.
     */
    @Test
    void identifier_whenNothingUsable_returnsUnderscore() {
        assertEquals("_", USDNames.identifier("", null));
        assertEquals("_", USDNames.identifier(null, ""));
    }

    /**
     * Checks that a name that starts with a digit is prefixed.
     */
    @Test
    void identifier_whenStartsWithDigit_prefixesUnderscore() {
        assertEquals("_1st", USDNames.identifier("1st", FALLBACK));
    }

    /**
     * Checks that accents are removed.
     */
    @Test
    void identifier_whenAccents_removesAccents() {
        assertEquals("Camara_rapida", USDNames.identifier("Cámara rápida", FALLBACK));
    }

    /**
     * Checks that an emoji is replaced by one underscore.
     */
    @Test
    void identifier_whenEmoji_replacesEachCodePointByUnderscore() {
        assertEquals("a__b", USDNames.identifier("a\uD83D\uDE00\uD83D\uDE80b", FALLBACK));
    }

    /**
     * Checks that spaces and quotes are replaced.
     */
    @Test
    void identifier_whenSpacesAndQuotes_replacesThem() {
        assertEquals("my__mesh_", USDNames.identifier("my \"mesh\"", FALLBACK));
    }

    /**
     * Checks that the result is always a valid identifier.
     */
    @Test
    void identifier_whenArbitraryText_returnsValidIdentifier() {
        for (final var text : new String[]{"ñandú", "日本語a", "/Root/x", "9", "a.b", "\u0000x", "ﬁ"}) {
            assertTrue(IDENTIFIER.matcher(USDNames.identifier(text, FALLBACK)).matches(), text);
        }
    }

    /**
     * Checks the escape of a null text.
     */
    @Test
    void escape_whenNull_returnsEmpty() {
        assertEquals("", USDNames.escape(null));
    }

    /**
     * Checks that quotes, backslashes and common control characters are escaped.
     */
    @Test
    void escape_whenSpecialCharacters_escapesThem() {
        assertEquals("a\\\"b\\\\c\\nd\\re\\tf", USDNames.escape("a\"b\\c\nd\re\tf"));
    }

    /**
     * Checks that other control characters use a hexadecimal escape.
     */
    @Test
    void escape_whenControlCharacters_usesHexadecimal() {
        assertEquals("\\x01\\x1f\\x7f", USDNames.escape("\u0001\u001f\u007f"));
    }

    /**
     * Checks that non ASCII text is kept.
     */
    @Test
    void escape_whenNonAscii_keepsText() {
        assertEquals("áé\uD83D\uDE00", USDNames.escape("áé\uD83D\uDE00"));
    }

    /**
     * Checks that a string is quoted.
     */
    @Test
    void quote_whenText_returnsEscapedBetweenQuotes() {
        assertEquals("\"a\\\"b\"", USDNames.quote("a\"b"));
    }

    /**
     * Checks a simple asset path.
     */
    @Test
    void assetPath_whenNoAt_returnsBetweenAt() {
        assertEquals("@textures/a.png@", USDNames.assetPath("textures/a.png"));
        assertEquals("@@", USDNames.assetPath(null));
    }

    /**
     * Checks an asset path that contains {@code @}.
     */
    @Test
    void assetPath_whenContainsAt_usesTripleDelimiter() {
        assertEquals("@@@a@b@@@", USDNames.assetPath("a@b"));
        assertEquals("@@@a\\@@@b@@@", USDNames.assetPath("a@@@b"));
    }

    /**
     * Checks that the first use of a name is kept and repetitions get a counter.
     */
    @Test
    void next_whenRepeatedNames_addsCounter() {
        final var unique = new USDNames.Unique();

        assertEquals("a", unique.next("a"));
        assertEquals("a_1", unique.next("a"));
        assertEquals("a_2", unique.next("a"));
        assertEquals("b", unique.next("b"));
    }

    /**
     * Checks that a generated name that collides with an existing one is skipped.
     */
    @Test
    void next_whenCounterNameAlreadyUsed_skipsIt() {
        final var unique = new USDNames.Unique();

        assertEquals("a_1", unique.next("a_1"));
        assertEquals("a", unique.next("a"));
        assertEquals("a_2", unique.next("a"));
        assertNotEquals("a_1", unique.next("a"));
    }

    /**
     * Checks the version that converts the identifier.
     */
    @Test
    void next_whenTextWithFallback_returnsUniqueIdentifier() {
        final var unique = new USDNames.Unique();

        assertEquals("Mesh", unique.next("", FALLBACK));
        assertEquals("Mesh_1", unique.next(null, FALLBACK));
        assertEquals("_1a", unique.next("1a", FALLBACK));
    }

    /**
     * Checks that many equal names are given in linear time and are all different.
     */
    @Test
    void next_whenManyEqualNames_isLinearAndUnique() {
        assertTimeoutPreemptively(LIMIT, () -> {
            final var unique = new USDNames.Unique();
            final var names = new HashSet<String>();
            for (var i = 0; i < MANY; i++) {
                names.add(unique.next("same"));
            }
            assertEquals(MANY, names.size());
        });
    }
}
