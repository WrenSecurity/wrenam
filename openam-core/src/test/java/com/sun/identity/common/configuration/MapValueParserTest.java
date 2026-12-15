/*
 * The contents of this file are subject to the terms of the Common Development and
 * Distribution License (the License). You may not use this file except in compliance with the
 * License.
 *
 * You can obtain a copy of the License at legal/CDDLv1.1.txt. See the License for the
 * specific language governing permission and limitations under the License.
 *
 * When distributing Covered Software, include this CDDL Header Notice in each file and include
 * the License file at legal/CDDLv1.1.txt. If applicable, add the following below the CDDL
 * Header, with the fields enclosed by brackets [] replaced by your own identifying
 * information: "Portions copyright [year] [name of copyright owner]".
 *
 * Copyright 2026 Wren Security. All rights reserved.
 */
package com.sun.identity.common.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.forgerock.util.Pair;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class MapValueParserTest {

    private final MapValueParser parser = new MapValueParser();

    @DataProvider(name = "entries")
    public Object[][] entries() {
        return new Object[][] {
                {"[key]=value", "key", "value"},
                {" [ key with spaces  ] = value ", "key with spaces", "value"},
                {"[key_and_or_value_contains_=_sign] ==", "key_and_or_value_contains_=_sign", "="},
                {"[key]=", "key", ""}
        };
    }

    @Test(dataProvider = "entries")
    public void shouldParseNameAndValue(String entry, String name, String value) {
        // When
        Pair<String, String> pair = parser.parse(entry);

        // Then
        assertThat(pair.getFirst()).isEqualTo(name);
        assertThat(pair.getSecond()).isEqualTo(value);
    }

    @DataProvider(name = "invalidEntries")
    public Object[][] invalidEntries() {
        return new Object[][] {
                {"[]=value"},
                {"key=value"},
                {"[key[]=value"},
                // Each of these took seconds before the key quantifiers were made possessive.
                {"[" + repeat('a', 100_000)},
                {"[a" + repeat(' ', 100_000) + "x"}
        };
    }

    @Test(dataProvider = "invalidEntries", timeOut = 5_000)
    public void shouldRejectInvalidEntryInLinearTime(String entry) {
        assertThat(parser.parse(entry)).isNull();
    }

    private static String repeat(char c, int count) {
        char[] chars = new char[count];
        Arrays.fill(chars, c);
        return new String(chars);
    }
}
