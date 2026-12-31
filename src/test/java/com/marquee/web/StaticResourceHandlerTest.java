package com.marquee.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.io.OutputStream;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StaticResourceHandlerTest {

    private HttpServer server;
    private ExecutorService executor;
    private HttpClient client;
    private URI baseUri;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        executor = Executors.newVirtualThreadPerTaskExecutor();

        server.createContext("/css/", new StaticResourceHandler());
        server.setExecutor(executor);
        server.start();

        baseUri = URI.create(
                "http://localhost:" + server.getAddress().getPort()
        );

        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
        executor.close();
    }

    @Test
    void servesAnExistingCssResource() throws Exception {
        HttpResponse<String> response = client.send(
                HttpRequest.newBuilder(baseUri.resolve("/css/styles.css"))
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(200, response.statusCode());
        assertEquals(
                "text/css; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElseThrow()
        );
        assertEquals(
                "nosniff",
                response.headers()
                        .firstValue("X-Content-Type-Options")
                        .orElseThrow()
        );
        assertTrue(response.body().contains(":root"), response.body());
    }

    @Test
    void returnsNotFoundWhenResourceDoesNotExist() throws Exception {
        HttpResponse<String> response = client.send(
                HttpRequest.newBuilder(baseUri.resolve("/css/missing.css"))
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(404, response.statusCode());
        assertTrue(response.body().isEmpty());
    }

    @Test
    void rejectsUnsupportedMethods() throws Exception {
        HttpResponse<String> response = client.send(
                HttpRequest.newBuilder(baseUri.resolve("/css/styles.css"))
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(405, response.statusCode());
        assertEquals(
                "GET, HEAD",
                response.headers().firstValue("Allow").orElseThrow()
        );
    }

    @Test
    void servesHeadRequestWithoutResponseBody() throws Exception {
        HttpResponse<String> response = client.send(
                HttpRequest.newBuilder(baseUri.resolve("/css/styles.css"))
                        .method("HEAD", HttpRequest.BodyPublishers.noBody())
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(200, response.statusCode());
        assertTrue(response.body().isEmpty());
        assertEquals(
                "text/css; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElseThrow()
        );
    }

    @Test
    void rejectsPathTraversalAttempts() throws Exception {
        HttpResponse<String> response = client.send(
                HttpRequest.newBuilder(
                        URI.create(baseUri + "/css/../templates/films.html")
                ).GET().build(),
                HttpResponse.BodyHandlers.ofString()
        );

        assertFalse(response.statusCode() == 200);
    }

    @Test
    void rejectsPathsContainingBackslashes() throws Exception {
        StubHttpExchange exchange =
                new StubHttpExchange("GET", "/css/%5Cstyles.css");

        new StaticResourceHandler().handle(exchange);

        assertEquals(404, exchange.getResponseCode());
        assertTrue(exchange.isClosed());
    }

    @Test
    void servesResourceWithoutExtensionUsingDefaultContentType() throws Exception {
        createTestResource("static/css/no-extension", "test");

        StubHttpExchange exchange =
                new StubHttpExchange("GET", "/css/no-extension");

        new StaticResourceHandler().handle(exchange);

        assertEquals(200, exchange.getResponseCode());
        assertEquals(
                "application/octet-stream",
                exchange.getResponseHeaders().getFirst("Content-Type")
        );
    }

    @Test
    void usesDefaultContentTypeForUnsupportedExtensions() throws Exception {
        createTestResource("static/css/unsupported.xyz", "test");

        StubHttpExchange exchange =
                new StubHttpExchange("GET", "/css/unsupported.xyz");

        new StaticResourceHandler().handle(exchange);

        assertEquals(200, exchange.getResponseCode());
        assertEquals(
                "application/octet-stream",
                exchange.getResponseHeaders().getFirst("Content-Type")
        );
    }

    @Test
    void closesExchangeWhenWritingResponseBodyFails() {
        StubHttpExchange exchange =
                new StubHttpExchange("GET", "/css/styles.css") {
                    @Override
                    public OutputStream getResponseBody() {
                        return new OutputStream() {
                            @Override
                            public void write(int value) throws IOException {
                                throw new IOException("Simulated write failure");
                            }
                        };
                    }
                };

        assertThrows(
                IOException.class,
                () -> new StaticResourceHandler().handle(exchange)
        );

        assertTrue(exchange.isClosed());
    }

    private void createTestResource(String resourcePath, String content)
            throws IOException {

        Path resource = Path.of("target", "test-classes", resourcePath);
        Files.createDirectories(resource.getParent());
        Files.writeString(resource, content);
    }
}