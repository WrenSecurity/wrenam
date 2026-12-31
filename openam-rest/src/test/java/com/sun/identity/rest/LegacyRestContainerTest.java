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

package com.sun.identity.rest;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Application;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.catalina.startup.Tomcat;
import org.glassfish.jersey.servlet.ServletContainer;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * Verifies that Jersey, which serves the legacy REST API ({@code /ws/*}), works in a real servlet container.
 */
public class LegacyRestContainerTest {

    private final HttpClient client = HttpClient.newHttpClient();
    private Tomcat tomcat;

    @BeforeClass
    public void setUp() throws Exception {
        Path baseDirectory = Files.createTempDirectory(Path.of("target"), "tomcat");
        tomcat = new Tomcat();
        tomcat.setBaseDir(baseDirectory.toAbsolutePath().toString());
        tomcat.setPort(0);
        tomcat.getConnector();
        tomcat.addContext("/test", null).addServletContainerInitializer((classes, servletContext) -> {
            // Same declaration as in web.xml, only with a different application
            var servlet = servletContext.addServlet("ws", ServletContainer.class);
            servlet.setInitParameter("jakarta.ws.rs.Application", TestApplication.class.getName());
            servlet.addMapping("/ws/*");
        }, null);
        tomcat.start();
    }

    @AfterClass(alwaysRun = true)
    public void tearDown() throws Exception {
        if (tomcat != null) {
            tomcat.stop();
            tomcat.destroy();
        }
    }

    @Test
    public void shouldHandleGetRequest() throws Exception {
        HttpResponse<String> response = client.send(request("/ws/1/echo/name?filter=a&filter=b").build(),
                BodyHandlers.ofString());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).contains("application/json");
        assertThat(response.body()).isEqualTo("GET /test/ws/1/echo/name [a, b]");
    }

    @Test
    public void shouldHandlePostRequest() throws Exception {
        HttpResponse<String> response = client.send(request("/ws/1/echo")
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString("{\"key\":\"value\"}"))
                .build(), BodyHandlers.ofString());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(response.body()).isEqualTo("{\"key\":\"value\"}");
    }

    /**
     * The request has no authenticated user, so the resource responds with an error before it uses any services.
     */
    @Test
    public void shouldInvokeListenerResource() throws Exception {
        HttpResponse<String> response = client.send(request("/ws/1/entitlement/listener")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString("url=test&resources=a&resources=b"))
                .build(), BodyHandlers.ofString());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        assertThat(response.body()).contains("\"statusCode\"");
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(
                URI.create("http://localhost:" + tomcat.getConnector().getLocalPort() + "/test" + path));
    }

    public static final class TestApplication extends Application {

        @Override
        public Set<Class<?>> getClasses() {
            return new HashSet<>(List.of(EchoResource.class, ListenerResource.class));
        }
    }

    @jakarta.ws.rs.Path("/1/echo")
    public static final class EchoResource {

        @GET
        @jakarta.ws.rs.Path("{name}")
        @Produces("application/json")
        public String get(@Context HttpServletRequest request, @PathParam("name") String name,
                @QueryParam("filter") List<String> filters) {
            return request.getMethod() + " " + request.getContextPath() + request.getServletPath() + "/1/echo/"
                    + name + " " + filters;
        }

        @POST
        @Consumes("application/json")
        @Produces("application/json")
        public Response post(String body) {
            return Response.status(201).entity(body).build();
        }
    }

}
