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
package com.sun.identity.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class ResourceComparatorValidatorTest {

    private final ResourceComparatorValidator validator = new ResourceComparatorValidator();

    @DataProvider(name = "patterns")
    public Object[][] patterns() {
        return new Object[][] {
                {"*", "-*-", true},
                {"*", "*", false},
                {"*-", "-*", false},
                {"ab", "bc", false},
                {"ab", "ca", false},
                {"*", "-**-", true},
                {"abc", "b", true},
                {"*", "", true}
        };
    }

    @Test(dataProvider = "patterns")
    public void shouldRejectEqualOrOverlappingPatterns(String wildcard, String oneLevelWildcard, boolean expected) {
        assertThat(validate(wildcard, oneLevelWildcard)).isEqualTo(expected);
    }

    @Test
    public void shouldAgreeWithDefinitionForAllShortPatterns() {
        // Given
        List<String> patterns = allStrings("ab*", 3);

        for (String wildcard : patterns) {
            for (String oneLevelWildcard : patterns) {
                // When
                boolean result = validate(wildcard, oneLevelWildcard);

                // Then
                assertThat(result).as("wildcard=%s, oneLevelWildcard=%s", wildcard, oneLevelWildcard)
                        .isEqualTo(isValidByDefinition(wildcard, oneLevelWildcard));
            }
        }
    }

    @DataProvider(name = "longPatterns")
    public Object[][] longPatterns() {
        // Patterns an administrator can set on the server, where the size limits of the JAX-RPC
        // endpoint do not apply. The second pair took seconds with the former cubic overlap check.
        return new Object[][] {
                {repeat('a', 2047) + "c", repeat('a', 1023) + "c", true},
                {repeat('a', 2047) + "b", repeat('a', 2047) + "c", true}
        };
    }

    @Test(dataProvider = "longPatterns", timeOut = 1_000)
    public void shouldValidateLongPatternsQuickly(String wildcard, String oneLevelWildcard, boolean expected) {
        assertThat(validate(wildcard, oneLevelWildcard)).isEqualTo(expected);
    }

    @Test(timeOut = 1_000)
    public void shouldValidateLargestRemoteRequestQuickly() {
        // Given
        // As many values as the JAX-RPC endpoint accepts (2,048 characters each, 64 Ki in total),
        // with patterns that take the overlap check the longest.
        Set<String> values = new HashSet<>();
        String patternStart = repeat('a', 1001);
        for (int i = 10; values.size() < 32; i++) {
            String value = "serviceType=" + i + "|wildcard=" + patternStart + "b"
                    + "|oneLevelWildcard=" + patternStart + "c";
            assertThat(value.length()).isLessThanOrEqualTo(2048);
            values.add(value);
        }

        // When / Then
        assertThat(validator.validate(values)).isTrue();
    }

    private boolean validate(String wildcard, String oneLevelWildcard) {
        return validator.validate(Collections.singleton(
                "serviceType=1|wildcard=" + wildcard + "|oneLevelWildcard=" + oneLevelWildcard));
    }

    /**
     * The rule of the validator, written directly: the patterns must differ, and unless one contains
     * the other, no suffix of one may be a prefix of the other.
     */
    private static boolean isValidByDefinition(String wildcard, String oneLevelWildcard) {
        if (wildcard.equals(oneLevelWildcard)) {
            return false;
        }
        if (wildcard.contains(oneLevelWildcard) || oneLevelWildcard.contains(wildcard)) {
            return true;
        }
        return !overlaps(wildcard, oneLevelWildcard) && !overlaps(oneLevelWildcard, wildcard);
    }

    private static boolean overlaps(String first, String second) {
        for (int i = 0; i < first.length(); i++) {
            if (second.startsWith(first.substring(i))) {
                return true;
            }
        }
        return false;
    }

    private static List<String> allStrings(String alphabet, int maxLength) {
        List<String> result = new ArrayList<>();
        result.add("");
        for (int start = 0; result.get(start).length() < maxLength; start++) {
            for (char c : alphabet.toCharArray()) {
                result.add(result.get(start) + c);
            }
        }
        return result;
    }

    private static String repeat(char c, int count) {
        char[] chars = new char[count];
        Arrays.fill(chars, c);
        return new String(chars);
    }
}
