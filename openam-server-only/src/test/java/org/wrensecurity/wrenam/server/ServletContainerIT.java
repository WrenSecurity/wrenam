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

package org.wrensecurity.wrenam.server;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.Filter;
import jakarta.servlet.Servlet;
import jakarta.websocket.server.ServerContainer;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.EventListener;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.catalina.Container;
import org.apache.catalina.LifecycleState;
import org.apache.catalina.Wrapper;
import org.apache.catalina.core.StandardContext;
import org.apache.catalina.startup.Tomcat;
import org.apache.el.ExpressionFactoryImpl;
import org.apache.jasper.servlet.JspServlet;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.scan.StandardJarScanner;
import org.apache.tomcat.websocket.server.WsServerContainer;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * Verifies that the packaged web application can be started in a Jakarta EE servlet container.
 *
 * <p>The server is not configured, the test only covers the integration with the servlet container.
 */
public class ServletContainerIT {

    private static final String CONTEXT_PATH = "/auth";

    private Tomcat tomcat;
    private StandardContext context;

    @BeforeClass
    public void setUp() throws Exception {
        // User home has to be writable, otherwise the server refuses to redirect to the setup page
        Files.createDirectories(Path.of(System.getProperty("user.home")));
        Path tomcatDirectory = Path.of(System.getProperty("test.tomcat.directory"));
        Files.createDirectories(tomcatDirectory.resolve("webapps"));

        tomcat = new Tomcat();
        tomcat.setBaseDir(tomcatDirectory.toString());
        tomcat.setPort(0);
        tomcat.getConnector();
        context = (StandardContext) tomcat.addWebapp(CONTEXT_PATH, System.getProperty("test.war.file"));
        context.setParentClassLoader(new ContainerClassLoader(getClass().getClassLoader()));
        // Scan only libraries packaged in the WAR file
        ((StandardJarScanner) context.getJarScanner()).setScanClassPath(false);
        context.setFailCtxIfServletStartFails(true);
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
    public void shouldStartWebApplication() {
        assertThat(context.getState()).isEqualTo(LifecycleState.STARTED);
    }

    @Test(dependsOnMethods = "shouldStartWebApplication")
    public void shouldLoadDeclaredComponents() {
        List<String> failures = new ArrayList<>();
        for (Container child : context.findChildren()) {
            String servletClass = ((Wrapper) child).getServletClass();
            if (servletClass != null) { // JSP files have no class
                verifyComponent(servletClass, Servlet.class, failures);
            }
        }
        for (FilterDef filter : context.findFilterDefs()) {
            verifyComponent(filter.getFilterClass(), Filter.class, failures);
        }
        for (String listenerClass : context.findApplicationListeners()) {
            verifyComponent(listenerClass, EventListener.class, failures);
        }
        assertThat(failures).isEmpty();
    }

    @Test(dependsOnMethods = "shouldStartWebApplication")
    public void shouldRegisterNotificationsWebSocket() {
        WsServerContainer container = (WsServerContainer) context.getServletContext()
                .getAttribute(ServerContainer.class.getName());
        assertThat(container.findMapping("/notifications")).isNotNull();
    }

    @Test(dependsOnMethods = "shouldStartWebApplication")
    public void shouldRedirectToSetupPage() throws Exception {
        String baseUrl = "http://localhost:" + tomcat.getConnector().getLocalPort() + CONTEXT_PATH;
        HttpResponse<Void> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/")).build(), BodyHandlers.discarding());
        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).contains(baseUrl + "/config/options.htm");
    }

    /**
     * Load the class and resolve types in its member signatures, without running static initializers.
     */
    private void verifyComponent(String className, Class<?> expectedType, List<String> failures) {
        ClassLoader classLoader = context.getLoader().getClassLoader();
        try {
            Class<?> componentClass = Class.forName(className, false, classLoader);
            if (!expectedType.isAssignableFrom(componentClass)) {
                failures.add(className + " is not " + expectedType.getName());
            }
            for (Class<?> type = componentClass; type != null; type = type.getSuperclass()) {
                type.getDeclaredConstructors();
                type.getDeclaredFields();
                type.getDeclaredMethods();
            }
        } catch (ClassNotFoundException | LinkageError e) {
            failures.add(className + ": " + e);
        }
    }

    /**
     * Class loader that exposes only JDK and Tomcat classes to the web application.
     *
     * <p>All libraries of the web application are also on the test class path. They must not be visible to the web
     * application as they would hide classes missing in the WAR file.
     */
    private static final class ContainerClassLoader extends ClassLoader {

        private static final List<String> LOCATIONS = Stream
                .of(Tomcat.class, JspServlet.class, ExpressionFactoryImpl.class, WsServerContainer.class)
                .map(type -> type.getProtectionDomain().getCodeSource().getLocation().toString())
                .collect(Collectors.toList());

        private final ClassLoader delegate;

        ContainerClassLoader(ClassLoader delegate) {
            super(ClassLoader.getPlatformClassLoader());
            this.delegate = delegate;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (findResource(name.replace('.', '/') + ".class") == null) {
                throw new ClassNotFoundException(name);
            }
            return delegate.loadClass(name);
        }

        @Override
        protected URL findResource(String name) {
            try {
                Enumeration<URL> resources = findResources(name);
                return resources.hasMoreElements() ? resources.nextElement() : null;
            } catch (IOException e) {
                return null;
            }
        }

        @Override
        protected Enumeration<URL> findResources(String name) throws IOException {
            return Collections.enumeration(Collections.list(delegate.getResources(name)).stream()
                    .filter(url -> LOCATIONS.stream().anyMatch(url.toString()::contains))
                    .collect(Collectors.toList()));
        }
    }

}
