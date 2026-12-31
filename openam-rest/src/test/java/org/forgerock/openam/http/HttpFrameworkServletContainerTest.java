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

package org.forgerock.openam.http;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.forgerock.http.Handler;
import org.forgerock.http.HttpApplication;
import org.forgerock.http.io.Buffer;
import org.forgerock.http.protocol.Response;
import org.forgerock.http.protocol.Status;
import org.forgerock.http.servlet.HttpFrameworkServlet;
import org.forgerock.util.Factory;
import org.forgerock.util.promise.NeverThrowsException;
import org.forgerock.util.promise.PromiseImpl;
import org.forgerock.util.promise.Promises;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * Verifies that {@link HttpFrameworkServlet}, which serves the REST API, works in a real servlet container.
 */
public class HttpFrameworkServletContainerTest {

    private final HttpClient client = HttpClient.newHttpClient();
    private ExecutorService executor;
    private Tomcat tomcat;

    @BeforeClass
    public void setUp() throws Exception {
        executor = Executors.newSingleThreadExecutor();
        Path baseDirectory = Files.createTempDirectory(Path.of("target"), "tomcat");
        tomcat = new Tomcat();
        tomcat.setBaseDir(baseDirectory.toAbsolutePath().toString());
        tomcat.setPort(0);
        tomcat.getConnector();
        Context context = tomcat.addContext("/test", null);
        context.addServletContainerInitializer((classes, servletContext) -> {
            var servlet = servletContext.addServlet("test", new HttpFrameworkServlet(new TestApplication()));
            servlet.setAsyncSupported(true);
            servlet.addMapping("/json/*");
        }, null);
        tomcat.start();
    }

    @AfterClass(alwaysRun = true)
    public void tearDown() throws Exception {
        if (tomcat != null) {
            tomcat.stop();
            tomcat.destroy();
        }
        executor.shutdownNow();
    }

    @Test
    public void shouldHandleRequest() throws Exception {
        HttpResponse<String> response = send("/json/echo?mode=sync");

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.headers().firstValue("X-Response")).contains("request-header");
        assertThat(response.body()).isEqualTo("POST /test/json/echo?mode=sync body");
    }

    @Test
    public void shouldHandleRequestAsynchronously() throws Exception {
        HttpResponse<String> response = send("/json/echo?mode=async");

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.body()).isEqualTo("POST /test/json/echo?mode=async body");
    }

    private HttpResponse<String> send(String path) throws Exception {
        URI uri = URI.create("http://localhost:" + tomcat.getConnector().getLocalPort() + "/test" + path);
        return client.send(HttpRequest.newBuilder(uri)
                .header("X-Request", "request-header")
                .POST(HttpRequest.BodyPublishers.ofString("body"))
                .build(), BodyHandlers.ofString());
    }

    private final class TestApplication implements HttpApplication {

        @Override
        public Handler start() {
            return (context, request) -> {
                Response response = new Response(Status.CREATED);
                try {
                    response.getHeaders().put("X-Response", request.getHeaders().getFirst("X-Request"));
                    response.setEntity(request.getMethod() + " " + request.getUri().getRawPath() + "?"
                            + request.getUri().getRawQuery() + " " + request.getEntity().getString());
                } catch (Exception e) {
                    return Promises.newResultPromise(new Response(Status.INTERNAL_SERVER_ERROR));
                }
                if ("mode=sync".equals(request.getUri().getRawQuery())) {
                    return Promises.newResultPromise(response);
                }
                PromiseImpl<Response, NeverThrowsException> promise = PromiseImpl.create();
                executor.submit(() -> promise.handleResult(response));
                return promise;
            };
        }

        @Override
        public Factory<Buffer> getBufferFactory() {
            return null;
        }

        @Override
        public void stop() {
        }
    }

}
