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

package org.forgerock.openam.notifications.websocket;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.forgerock.openam.notifications.ObjectFactory;

/**
 * Object factory registered through {@link java.util.ServiceLoader} that lets tests decide which instances
 * are used by the {@link NotificationsWebSocketConfigurator}.
 */
public final class TestObjectFactory implements ObjectFactory {

    private static final Map<Class<?>, Supplier<?>> SUPPLIERS = new ConcurrentHashMap<>();

    static <T> void register(Class<T> type, Supplier<T> supplier) {
        SUPPLIERS.put(type, supplier);
    }

    static void reset() {
        SUPPLIERS.clear();
    }

    @Override
    public <T> T get(Class<T> type) {
        return type.cast(SUPPLIERS.get(type).get());
    }

}
