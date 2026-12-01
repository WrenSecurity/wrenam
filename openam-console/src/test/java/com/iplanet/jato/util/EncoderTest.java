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
 * Copyright 2023-2026 Wren Security. All rights reserved.
 */
package com.iplanet.jato.util;

import static org.testng.Assert.assertEquals;

import java.io.IOException;
import java.io.InvalidClassException;
import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class EncoderTest {

    @DataProvider(name = "compression")
    public Object[][] compressionToggle() {
       return new Object[][] {
           { false },
           { true },
       };
    }

    @Test(dataProvider = "compression")
    public void testSerialize(boolean compressed) throws ClassNotFoundException, IOException {
        final String value = "HELLO WORLD";

        assertEquals(Encoder.deserialize(Encoder.serialize(value, compressed), compressed), value);
    }

    @Test(dataProvider = "compression")
    public void testSerializeMap(boolean compressed) throws ClassNotFoundException, IOException {
        final HashMap<String, Object> value = new HashMap<>();
        value.put("key", "value");

        assertEquals(Encoder.deserialize(Encoder.serialize(value, compressed), compressed), value);
    }

    @Test(dataProvider = "compression", expectedExceptions = InvalidClassException.class)
    public void testDeserializeRejectsClassOutsideWhitelist(boolean compressed)
            throws ClassNotFoundException, IOException {
        Encoder.deserialize(Encoder.serialize(new NotWhitelisted(), compressed), compressed);
    }

    @Test(expectedExceptions = InvalidClassException.class)
    public void testDeserializeRejectsNestedClassOutsideWhitelist() throws ClassNotFoundException, IOException {
        final Map<String, Object> value = new HashMap<>();
        value.put("key", new NotWhitelisted());

        Encoder.deserialize(Encoder.serialize((Serializable) value, false), false);
    }

    private static class NotWhitelisted implements Serializable {
        private static final long serialVersionUID = 1L;
    }

}
