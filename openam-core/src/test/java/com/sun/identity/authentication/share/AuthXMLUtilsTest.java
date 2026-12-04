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
package com.sun.identity.authentication.share;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.identity.authentication.spi.DSAMECallbackInterface;
import com.sun.identity.shared.xml.XMLUtils;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.testng.annotations.Test;
import org.w3c.dom.Node;

public class AuthXMLUtilsTest {

    private static final AtomicBoolean NOT_A_CALLBACK_USED = new AtomicBoolean();

    @Test
    public void shouldNotInitializeOrInstantiateNonCallback() {
        // Given
        // A class literal loads the class but does not initialize it.
        Node node = customCallbackNode(NotACallback.class.getName(), "");

        // When
        DSAMECallbackInterface callback = AuthXMLUtils.createCustomCallback(node, null);

        // Then
        assertThat(callback).isNull();
        assertThat(NOT_A_CALLBACK_USED).as("NotACallback must be neither initialized nor instantiated").isFalse();
    }

    @Test
    public void shouldCreateCustomCallbackWithConfiguration() {
        // Given
        Node node = customCallbackNode(TestCallback.class.getName(),
                "<AttributeValuePair><Attribute name=\"color\"></Attribute><Value>blue</Value></AttributeValuePair>");

        // When
        DSAMECallbackInterface callback = AuthXMLUtils.createCustomCallback(node, null);

        // Then
        assertThat(callback).isInstanceOf(TestCallback.class);
        assertThat(callback.getConfig()).isEqualTo(Collections.singletonMap("color", Collections.singleton("blue")));
    }

    private static Node customCallbackNode(String className, String content) {
        String xml = "<CustomCallback className=\"" + className + "\">" + content + "</CustomCallback>";
        return XMLUtils.toDOMDocument(xml, null).getDocumentElement();
    }

    /**
     * Records any use of the class: a fixed server must not initialize or instantiate it.
     */
    public static class NotACallback {

        static {
            NOT_A_CALLBACK_USED.set(true);
        }

        public NotACallback() {
            NOT_A_CALLBACK_USED.set(true);
        }
    }

    /**
     * A legitimate custom callback. Its constructor is package-private, as was allowed before.
     */
    public static class TestCallback implements DSAMECallbackInterface {

        private Map config = new HashMap();

        TestCallback() {
        }

        @Override
        public void setConfig(Map configMap) {
            config = configMap;
        }

        @Override
        public Map getConfig() {
            return config;
        }
    }
}
