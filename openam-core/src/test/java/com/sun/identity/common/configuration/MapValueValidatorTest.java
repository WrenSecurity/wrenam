/*
* The contents of this file are subject to the terms of the Common Development and
* Distribution License (the License). You may not use this file except in compliance with the
* License.
*
* You can obtain a copy of the License at legal/CDDLv1.0.txt. See the License for the
* specific language governing permission and limitations under the License.
*
* When distributing Covered Software, include this CDDL Header Notice in each file and include
* the License file at legal/CDDLv1.0.txt. If applicable, add the following below the CDDL
* Header, with the fields enclosed by brackets [] replaced by your own identifying
* information: "Portions copyright [year] [name of copyright owner]".
*
* Copyright 2016 ForgeRock AS.
* Portions Copyright 2026 Wren Security.
*/
package com.sun.identity.common.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class MapValueValidatorTest {

    private final MapValueValidator validator = new MapValueValidator();

    @DataProvider(name = "data")
    public Object[][] data() {
        return new Object[][] {
                {"[asdf]=ALL", true},
                {"asdf=NONE", false},
                {"asdf=", false},
                {"[asdf]=", true},
                {"[asdf[]=NONE", false},
                {"[asdf]]=NONE", false},
                {"[asdf[asdf]]=NONE", false},
                {"=ALL", false},
                {"[]=ALL", false},
                {"[]=", true},
                {"[key_and_or_value_contains_=_sign] ==", true}
        };
    }

    @Test(dataProvider = "data")
    public void checkCorrectness(String name, boolean expected) {
        //given

        //when
        boolean result = validator.validate(Collections.singleton(name));

        //then
        assertThat(result).isEqualTo(expected);
    }

    @Test
    public void checkSetOnlyContainsOneConfigPerApp() {
        //given
        Set<String> set = new HashSet<>();
        set.add("[asdf]=ALL");
        set.add("[asdf]=NONE");

        //when
        boolean result = validator.validate(set);

        //then
        assertThat(result).isEqualTo(false);
    }

    @Test
    public void checkEmptySetPasses() {
        //given
        Set<String> set = new HashSet<>();

        //when
        boolean result = validator.validate(set);

        //then
        assertThat(result).isEqualTo(true);
    }

    @DataProvider(name = "unclosedKeys")
    public Object[][] unclosedKeys() {
        // Each of these took seconds before the key quantifiers were made possessive.
        return new Object[][] {
                {"[" + repeat('a', 100_000)},
                {"[a" + repeat(' ', 100_000) + "x"},
                {"[" + repeat('a', 100_000) + "["}
        };
    }

    @Test(dataProvider = "unclosedKeys", timeOut = 5_000)
    public void checkUnclosedKeyIsRejectedInLinearTime(String value) {
        //when
        boolean result = validator.validate(Collections.singleton(value));

        //then
        assertThat(result).isFalse();
    }

    private static String repeat(char c, int count) {
        char[] chars = new char[count];
        Arrays.fill(chars, c);
        return new String(chars);
    }
}
