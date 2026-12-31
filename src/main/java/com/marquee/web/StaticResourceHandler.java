package com.marquee.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;

public final class StaticResourceHandler implements HttpHandler {

    private static final String RESOURCE_DIRECTORY = "static/";

    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "css", "text/css; charset=UTF-8",
            "js", "text/javascript; charset=UTF-8",
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "svg", "image/svg+xml",
            "ico", "image/x-icon"
    );

    @Override
    public void handle(HttpExchange exchange) throws IOException {

        String method = exchange.getRequestMethod();

        if (!method.equals("GET") && !method.equals("HEAD")) {
            exchange.getResponseHeaders().set("Allow", "GET, HEAD");
            exchange.sendResponseHeaders(405, -1);
            exchange.close();
            return;
        }

        String path = exchange.getRequestURI().getPath();

        if (path.contains("..") || path.contains("\\")) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }

        String resourcePath =
                RESOURCE_DIRECTORY + path.substring("/".length());

        try (InputStream resource = getClass()
                .getClassLoader()
                .getResourceAsStream(resourcePath)) {

            if (resource == null) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }

            byte[] content = resource.readAllBytes();

            exchange.getResponseHeaders().set(
                    "Content-Type",
                    resolveContentType(resourcePath)
            );

            exchange.getResponseHeaders().set(
                    "X-Content-Type-Options",
                    "nosniff"
            );

            if (method.equals("HEAD")) {
                exchange.sendResponseHeaders(200, -1);
            } else {
                exchange.sendResponseHeaders(200, content.length);

                try (var responseBody = exchange.getResponseBody()) {
                    responseBody.write(content);
                }
            }

        } finally {
            exchange.close();
        }
    }

    private String resolveContentType(String resourcePath) {
        int extensionIndex = resourcePath.lastIndexOf('.');

        if (extensionIndex == -1) {
            return "application/octet-stream";
        }

        String extension = resourcePath
                .substring(extensionIndex + 1)
                .toLowerCase(Locale.ROOT);

        return CONTENT_TYPES.getOrDefault(
                extension,
                "application/octet-stream"
        );
    }
}