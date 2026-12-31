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

import static org.assertj.core.api.Assertions.assertThat;
import static org.forgerock.json.JsonValue.field;
import static org.forgerock.json.JsonValue.json;
import static org.forgerock.json.JsonValue.object;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.websocket.server.WsSci;
import org.forgerock.openam.notifications.Consumer;
import org.forgerock.openam.notifications.NotificationBroker;
import org.forgerock.openam.notifications.Subscription;
import org.forgerock.openam.notifications.Topic;
import org.forgerock.util.time.TimeService;
import org.mockito.ArgumentCaptor;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/**
 * Verifies that {@link NotificationsWebSocket} works when deployed in a real WebSocket container.
 */
public class NotificationsWebSocketContainerTest {

    private static final String SUBPROTOCOL = "v1.notifications.forgerock.org";
    private static final int TIMEOUT_SECONDS = 10;

    private NotificationBroker broker;
    private Subscription subscription;
    private Tomcat tomcat;

    @BeforeMethod
    public void setUp() throws Exception {
        broker = mock(NotificationBroker.class);
        subscription = mock(Subscription.class);
        when(broker.subscribe(any(Consumer.class))).thenReturn(subscription);
        // Mockito caches mock classes with the context class loader, so mocks must not be created in Tomcat threads
        ScheduledExecutorService executorService = mock(ScheduledExecutorService.class);
        TestObjectFactory.register(NotificationsWebSocket.class, () -> new NotificationsWebSocket(broker,
                TimeService.SYSTEM, executorService));

        Path baseDirectory = Files.createTempDirectory(Path.of("target"), "tomcat");
        tomcat = new Tomcat();
        tomcat.setBaseDir(baseDirectory.toAbsolutePath().toString());
        tomcat.setPort(0);
        tomcat.getConnector();
        Context context = tomcat.addContext("", null);
        // Container ignores classes without its own @ServerEndpoint annotation, same as during annotation scanning
        context.addServletContainerInitializer(new WsSci(), Set.of(NotificationsWebSocket.class));
        Tomcat.addServlet(context, "default", "org.apache.catalina.servlets.DefaultServlet");
        context.addServletMappingDecoded("/", "default");
        tomcat.start();
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() throws Exception {
        TestObjectFactory.reset();
        if (tomcat != null) {
            tomcat.stop();
            tomcat.destroy();
        }
    }

    @Test
    public void shouldExchangeMessagesWithClient() throws Exception {
        MessageListener listener = new MessageListener();
        WebSocket client = HttpClient.newHttpClient().newWebSocketBuilder()
                .subprotocols(SUBPROTOCOL)
                .buildAsync(URI.create("ws://localhost:" + tomcat.getConnector().getLocalPort() + "/notifications"),
                        listener)
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(client.getSubprotocol()).isEqualTo(SUBPROTOCOL);

        // Client message is decoded and the response is encoded
        client.sendText("{\"id\": \"1\", \"action\": \"subscribe\", \"topic\": \"test\"}", true)
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(listener.nextMessage())
                .containsEntry("id", "1")
                .containsEntry("topic", "test")
                .containsEntry("message", "subscription registered");
        verify(subscription).bindTo(Topic.of("test"));

        // Notification from the broker is delivered to the client
        ArgumentCaptor<Consumer> consumer = ArgumentCaptor.forClass(Consumer.class);
        verify(broker).subscribe(consumer.capture());
        consumer.getValue().accept(json(object(field("topic", "test"), field("body", "hello"))));
        assertThat(listener.nextMessage()).containsEntry("body", "hello");

        // Invalid message is reported by the error handler
        client.sendText("invalid", true).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(listener.nextMessage()).containsKey("error");

        client.sendClose(WebSocket.NORMAL_CLOSURE, "").get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        verify(subscription, timeout(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS))).close();
    }

    private static final class MessageListener implements WebSocket.Listener {

        private final ObjectMapper mapper = new ObjectMapper();
        private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        private final StringBuilder buffer = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                messages.add(buffer.toString());
                buffer.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> nextMessage() throws Exception {
            String message = messages.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(message).as("message from server").isNotNull();
            return mapper.readValue(message, Map.class);
        }
    }

}
