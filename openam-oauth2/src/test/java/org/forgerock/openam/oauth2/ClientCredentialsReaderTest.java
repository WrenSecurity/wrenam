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
package org.forgerock.openam.oauth2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.forgerock.openam.oauth2.OAuth2Constants.JwtProfile.CLIENT_ASSERTION;
import static org.forgerock.openam.oauth2.OAuth2Constants.JwtProfile.CLIENT_ASSERTION_TYPE;
import static org.forgerock.openam.oauth2.OAuth2Constants.JwtProfile.JWT_PROFILE_CLIENT_ASSERTION_TYPE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Date;

import org.forgerock.json.jose.builders.JwtBuilderFactory;
import org.forgerock.json.jose.builders.JwtClaimsSetBuilder;
import org.forgerock.json.jose.jws.JwsAlgorithm;
import org.forgerock.json.jose.jws.SigningManager;
import org.forgerock.oauth2.core.OAuth2Jwt;
import org.forgerock.oauth2.core.OAuth2Request;
import org.forgerock.oauth2.core.exceptions.ClientAuthenticationFailureFactory;
import org.forgerock.oauth2.core.exceptions.InvalidClientException;
import org.forgerock.openidconnect.OpenIdConnectClientRegistration;
import org.forgerock.openidconnect.OpenIdConnectClientRegistrationStore;
import org.restlet.Request;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class ClientCredentialsReaderTest {

    private static final String CLIENT_ID = "client";

    private OpenIdConnectClientRegistrationStore clientRegistrationStore;
    private OpenIdConnectClientRegistration clientRegistration;
    private OAuth2Request request;
    private ClientCredentialsReader reader;

    @BeforeMethod
    public void setUp() throws Exception {
        clientRegistrationStore = mock(OpenIdConnectClientRegistrationStore.class);
        clientRegistration = mock(OpenIdConnectClientRegistration.class);
        given(clientRegistration.getClientId()).willReturn(CLIENT_ID);
        given(clientRegistration.verifyClientAssertion(any(OAuth2Jwt.class))).willReturn(true);
        ClientAuthenticationFailureFactory failureFactory =
                mock(ClientAuthenticationFailureFactory.class, CALLS_REAL_METHODS);
        request = mock(OAuth2Request.class);
        given(request.getRequest()).willReturn(mock(Request.class));
        given(request.getParameter(CLIENT_ASSERTION_TYPE)).willReturn(JWT_PROFILE_CLIENT_ASSERTION_TYPE);
        reader = new ClientCredentialsReader(clientRegistrationStore, failureFactory);
    }

    @Test
    public void shouldAcceptClientAssertionIssuedByItsSubject() throws Exception {
        given(clientRegistrationStore.get(CLIENT_ID, request)).willReturn(clientRegistration);
        givenClientAssertion(new JwtBuilderFactory().claims().iss(CLIENT_ID).sub(CLIENT_ID));

        ClientCredentials credentials = reader.extractCredentials(request, null);

        assertThat(credentials.getClientId()).isEqualTo(CLIENT_ID);
        assertThat(credentials.isAuthenticated()).isTrue();
    }

    @Test
    public void shouldAcceptClientIdParameterOfAssertionSubject() throws Exception {
        given(clientRegistrationStore.get(CLIENT_ID, request)).willReturn(clientRegistration);
        given(request.getParameter(OAuth2Constants.Params.CLIENT_ID)).willReturn(CLIENT_ID);
        givenClientAssertion(new JwtBuilderFactory().claims().iss(CLIENT_ID).sub(CLIENT_ID));

        assertThat(reader.extractCredentials(request, null).getClientId()).isEqualTo(CLIENT_ID);
    }

    @Test(expectedExceptions = InvalidClientException.class)
    public void shouldRejectClientAssertionWhoseSubjectIsNotTheIdOfTheClientFound() throws Exception {
        given(clientRegistration.getClientId()).willReturn("client-2");
        given(clientRegistrationStore.get("client*", request)).willReturn(clientRegistration);
        givenClientAssertion(new JwtBuilderFactory().claims().iss("client*").sub("client*"));

        reader.extractCredentials(request, null);
    }

    @Test(expectedExceptions = InvalidClientException.class)
    public void shouldRejectClientIdParameterOfAnotherClient() throws Exception {
        given(request.getParameter(OAuth2Constants.Params.CLIENT_ID)).willReturn("other");
        givenClientAssertion(new JwtBuilderFactory().claims().iss(CLIENT_ID).sub(CLIENT_ID));

        try {
            reader.extractCredentials(request, null);
        } finally {
            verifyNoInteractions(clientRegistrationStore);
        }
    }

    @Test(expectedExceptions = InvalidClientException.class)
    public void shouldRejectClientAssertionIssuedByAnotherParty() throws Exception {
        givenClientAssertion(new JwtBuilderFactory().claims().iss("other").sub(CLIENT_ID));

        try {
            reader.extractCredentials(request, null);
        } finally {
            verifyNoInteractions(clientRegistrationStore);
        }
    }

    @Test(expectedExceptions = InvalidClientException.class)
    public void shouldRejectClientAssertionWithoutIssuer() throws Exception {
        givenClientAssertion(new JwtBuilderFactory().claims().sub(CLIENT_ID));

        try {
            reader.extractCredentials(request, null);
        } finally {
            verifyNoInteractions(clientRegistrationStore);
        }
    }

    @Test(expectedExceptions = InvalidClientException.class)
    public void shouldRejectClientAssertionWithoutSubject() throws Exception {
        givenClientAssertion(new JwtBuilderFactory().claims().iss(CLIENT_ID));

        try {
            reader.extractCredentials(request, null);
        } finally {
            verifyNoInteractions(clientRegistrationStore);
        }
    }

    private void givenClientAssertion(JwtClaimsSetBuilder claims) {
        long now = System.currentTimeMillis();
        String jwt = new JwtBuilderFactory()
                .jws(new SigningManager().newHmacSigningHandler(
                        "secret-which-is-long-enough-for-hs256".getBytes(StandardCharsets.UTF_8)))
                .headers().alg(JwsAlgorithm.HS256).done()
                .claims(claims.aud(Collections.singletonList("https://am.example.com/oauth2/access_token"))
                        .iat(new Date(now))
                        .exp(new Date(now + 60_000))
                        .build())
                .build();
        given(request.getParameter(CLIENT_ASSERTION)).willReturn(jwt);
    }
}
