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
package com.sun.identity.sm.jaxrpc;

import static com.sun.identity.sm.jaxrpc.SMSJAXRPCObjectImpl.MAX_TOTAL_LENGTH;
import static com.sun.identity.sm.jaxrpc.SMSJAXRPCObjectImpl.MAX_VALUE_LENGTH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.iplanet.sso.SSOException;
import com.iplanet.sso.SSOToken;
import com.iplanet.sso.SSOTokenManager;
import com.sun.identity.sm.RequiredValueValidator;
import com.sun.identity.sm.SMSException;
import com.sun.identity.sm.ServiceAttributeValidator;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class SMSJAXRPCObjectImplTest {

    private static final String VALID_TOKEN_ID = "valid";

    // Each test uses its own probe class: a static initializer runs only once per JVM.
    private static final AtomicBoolean PROBE_FOR_TOKEN_USED = new AtomicBoolean();

    private static final AtomicBoolean PROBE_FOR_TYPE_USED = new AtomicBoolean();

    private static final AtomicBoolean PROBE_FOR_SIZE_USED = new AtomicBoolean();

    private SMSJAXRPCObjectImpl smsObject;

    @BeforeMethod
    public void setUp() throws Exception {
        SSOTokenManager tokenManager = mock(SSOTokenManager.class);
        doThrow(new SSOException("invalid token")).when(tokenManager).createSSOToken(anyString());
        doReturn(mock(SSOToken.class)).when(tokenManager).createSSOToken(VALID_TOKEN_ID);
        // Skip initialize(), which needs a running server.
        SMSJAXRPCObjectImpl.tokenMgr = tokenManager;
        SMSJAXRPCObjectImpl.initializationError = null;
        SMSJAXRPCObjectImpl.initialized = true;
        smsObject = new SMSJAXRPCObjectImpl();
    }

    @AfterMethod
    public void tearDown() {
        SMSJAXRPCObjectImpl.tokenMgr = null;
        SMSJAXRPCObjectImpl.initialized = false;
    }

    @Test
    public void shouldRejectInvalidTokenBeforeInitializingClass() {
        // Given
        // A class literal loads the class but does not initialize it.
        String className = ProbeForToken.class.getName();

        // When / Then
        assertThatThrownBy(() -> smsObject.validateServiceAttributes("invalid", className, null))
                .isInstanceOf(SSOException.class);
        assertThat(PROBE_FOR_TOKEN_USED).as("ProbeForToken must be neither initialized nor instantiated").isFalse();
    }

    @Test
    public void shouldNotInitializeOrInstantiateNonValidator() {
        // Given
        String className = ProbeForType.class.getName();

        // When / Then
        assertThatThrownBy(() -> smsObject.validateServiceAttributes(VALID_TOKEN_ID, className, null))
                .isInstanceOf(SMSException.class);
        assertThat(PROBE_FOR_TYPE_USED).as("ProbeForType must be neither initialized nor instantiated").isFalse();
    }

    @Test
    public void shouldRejectUnknownClass() {
        assertThatThrownBy(() -> smsObject.validateServiceAttributes(VALID_TOKEN_ID, "com.example.Missing", null))
                .isInstanceOf(SMSException.class);
    }

    @Test
    public void shouldValidateWithValidator() throws Exception {
        // Given
        String className = RequiredValueValidator.class.getName();
        Set<String> values = Collections.singleton("value");

        // When / Then
        assertThat(smsObject.validateServiceAttributes(VALID_TOKEN_ID, className, values)).isTrue();
        assertThat(smsObject.validateServiceAttributes(VALID_TOKEN_ID, className, Collections.emptySet())).isFalse();
    }

    @DataProvider(name = "tooLargeValues")
    public Object[][] tooLargeValues() {
        return new Object[][] {
                {values(1, MAX_VALUE_LENGTH + 1)},
                {values(MAX_TOTAL_LENGTH / MAX_VALUE_LENGTH + 1, MAX_VALUE_LENGTH)}
        };
    }

    @Test(dataProvider = "tooLargeValues")
    public void shouldRejectTooLargeValues(Set<String> values) {
        String className = RequiredValueValidator.class.getName();

        assertThatThrownBy(() -> smsObject.validateServiceAttributes(VALID_TOKEN_ID, className, values))
                .isInstanceOfSatisfying(SMSException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo("sms-validator_values_exceed_limit"));
    }

    @Test
    public void shouldRejectTooLargeValuesBeforeInitializingClass() {
        // Given
        String className = ProbeForSize.class.getName();
        Set<String> values = values(1, MAX_VALUE_LENGTH + 1);

        // When / Then
        assertThatThrownBy(() -> smsObject.validateServiceAttributes(VALID_TOKEN_ID, className, values))
                .isInstanceOfSatisfying(SMSException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo("sms-validator_values_exceed_limit"));
        assertThat(PROBE_FOR_SIZE_USED).as("ProbeForSize must be neither initialized nor instantiated").isFalse();
    }

    @Test
    public void shouldValidateValuesAtLimits() throws Exception {
        String className = RequiredValueValidator.class.getName();
        int totalLimitCount = MAX_TOTAL_LENGTH / MAX_VALUE_LENGTH;

        assertThat(smsObject.validateServiceAttributes(VALID_TOKEN_ID, className,
                values(totalLimitCount, MAX_VALUE_LENGTH))).isTrue();
    }

    @Test
    public void shouldLeaveNullValueToValidator() throws Exception {
        // Given
        String className = RequiredValueValidator.class.getName();
        Set<String> values = new HashSet<>();
        values.add(null);

        // When / Then
        assertThat(smsObject.validateServiceAttributes(VALID_TOKEN_ID, className, values)).isFalse();
    }

    /** Returns {@code count} distinct values of at least {@code length} characters each. */
    private static Set<String> values(int count, int length) {
        Set<String> values = new HashSet<>();
        for (int i = 0; i < count; i++) {
            StringBuilder value = new StringBuilder(Integer.toString(i, Character.MAX_RADIX));
            while (value.length() < length) {
                value.append('x');
            }
            values.add(value.toString());
        }
        return values;
    }

    /** Not a validator. Records any use: a fixed server must not initialize or instantiate it. */
    public static class ProbeForToken {

        static {
            PROBE_FOR_TOKEN_USED.set(true);
        }

        public ProbeForToken() {
            PROBE_FOR_TOKEN_USED.set(true);
        }
    }

    /** A validator. Records any use: values that are too large must be rejected before it is initialized. */
    public static class ProbeForSize implements ServiceAttributeValidator {

        static {
            PROBE_FOR_SIZE_USED.set(true);
        }

        public ProbeForSize() {
            PROBE_FOR_SIZE_USED.set(true);
        }

        @Override
        public boolean validate(Set<String> values) {
            return true;
        }
    }

    /** Not a validator. Records any use: a fixed server must not initialize or instantiate it. */
    public static class ProbeForType {

        static {
            PROBE_FOR_TYPE_USED.set(true);
        }

        public ProbeForType() {
            PROBE_FOR_TYPE_USED.set(true);
        }
    }
}
