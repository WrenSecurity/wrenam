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
package com.sun.identity.idm.plugins.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.iplanet.sso.SSOToken;
import com.sun.identity.idm.IdType;
import com.sun.identity.idm.RepoSearchResults;
import com.sun.identity.sm.ServiceConfig;
import com.sun.identity.sm.ServiceSchemaManager;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.forgerock.openam.utils.CrestQuery;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class SpecialRepoTest {

    private static final String[] SPECIAL_USERS = {
        "amAdmin", "anonymous", "dsameuser", "amService-URLAccessAgent"
    };

    private SpecialRepo repo;

    @BeforeMethod
    public void setUp() throws Exception {
        ServiceConfig users = mock(ServiceConfig.class);
        when(users.isValid()).thenReturn(true);
        when(users.getSubConfigNames()).thenReturn(new HashSet<>(Arrays.asList(SPECIAL_USERS)));
        when(users.getSubConfigNames("*")).thenReturn(new HashSet<>(Arrays.asList(SPECIAL_USERS)));
        for (String name : SPECIAL_USERS) {
            ServiceConfig user = mock(ServiceConfig.class);
            // ServiceConfig.getAttributes returns a new copy on each call
            when(user.getAttributes()).thenAnswer(invocation -> userAttributes());
            when(users.getSubConfig(name)).thenReturn(user);
        }
        ServiceSchemaManager schema = mock(ServiceSchemaManager.class);
        // Below revision 30 the DN attribute is returned unchanged
        when(schema.getRevisionNumber()).thenReturn(20);

        repo = new SpecialRepo();
        repo.userConfigCache = users;
        repo.ssm = schema;
    }

    @DataProvider
    public Object[][] specialUsers() {
        Object[][] data = new Object[SPECIAL_USERS.length][];
        for (int i = 0; i < SPECIAL_USERS.length; i++) {
            data[i] = new Object[] { SPECIAL_USERS[i] };
        }
        return data;
    }

    @Test(dataProvider = "specialUsers")
    public void getAttributesShouldNotReturnPasswordHash(String name) throws Exception {
        Map attributes = repo.getAttributes(mock(SSOToken.class), IdType.USER, name);

        assertThat(attributes).doesNotContainKey("userPassword").containsKey("inetUserStatus");
    }

    @Test
    public void searchShouldNotReturnPasswordHashes() throws Exception {
        RepoSearchResults results = repo.search(mock(SSOToken.class), IdType.USER, new CrestQuery("*"), 0, 0,
                Collections.emptySet(), true, 0, null, false);

        Map<String, Map> attributes = results.getResultAttributes();
        assertThat(attributes).containsOnlyKeys(SPECIAL_USERS);
        for (Map userAttributes : attributes.values()) {
            assertThat(userAttributes).doesNotContainKey("userPassword").containsKey("inetUserStatus");
        }
    }

    private static Map<String, Set<String>> userAttributes() {
        Map<String, Set<String>> attributes = new HashMap<>();
        attributes.put("userPassword", new HashSet<>(Collections.singleton("DGgRiypghdW9P1ASUjdGxHmfnh0=")));
        attributes.put("inetUserStatus", new HashSet<>(Collections.singleton("Active")));
        return attributes;
    }
}
