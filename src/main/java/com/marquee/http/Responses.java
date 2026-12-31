package com.marquee.http;

import com.marquee.exceptions.DuplicateGenreException;
import com.marquee.exceptions.FilmNotFoundException;
import com.marquee.exceptions.GenreNotFoundException;
import com.marquee.exceptions.RepositoryException;
import com.marquee.exceptions.ScreeningNotFoundException;
import com.marquee.exceptions.ValidationException;
import com.marquee.web.ContentNegotiator;
import com.marquee.web.HtmlErrorRenderer;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

// Shared response serialization and translation from service exceptions to HTTP.
public final class Responses {

    private static final Logger LOGGER = Logger.getLogger(Responses.class.getName());

    private Responses() {}

    // Sends a JSON response with the specified status code.
    public static void json(HttpExchange exchange, int statusCode, Object body) throws IOException {

        byte[] bytes = Json.stringify(body).getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type", "application/json; charset=utf-8"
        );
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");

        exchange.sendResponseHeaders(statusCode, bytes.length);

        try (var responseBody = exchange.getResponseBody()) {
            responseBody.write(bytes);
        }
    }

    // Sends an HTML response with the specified status code.
    public static void html(HttpExchange exchange, int statusCode, String body) throws IOException {

        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type", "text/html; charset=utf-8"
        );
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");

        exchange.sendResponseHeaders(statusCode, bytes.length);

        try (var responseBody = exchange.getResponseBody()) {
            responseBody.write(bytes);
        }
    }

    // Sends a response without a body.
    public static void noContent(HttpExchange exchange) throws IOException {
        exchange.sendResponseHeaders(204, -1);
        exchange.close();
    }

    // Sends a JSON error response with an optional list of details.
    public static void error(
            HttpExchange exchange,
            int statusCode,
            String message,
            List<String> details) throws IOException {

        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", statusCode);
        error.put("message", message);

        if (details != null && !details.isEmpty()) {
            error.put("details", details);
        }

        json(exchange, statusCode, Map.of("error", error));
    }

    // Sends an error using the representation requested by the client.
    public static void negotiatedError(
            HttpExchange exchange,
            int statusCode,
            String message,
            List<String> details,
            HtmlErrorRenderer htmlErrorRenderer,
            ContentNegotiator contentNegotiator) throws IOException {

        ContentNegotiator.Representation representation =
                contentNegotiator.negotiate(
                        exchange.getRequestHeaders().getFirst("Accept")
                ).orElse(ContentNegotiator.Representation.JSON);

        if (representation == ContentNegotiator.Representation.HTML) {
            html(exchange, statusCode, htmlErrorRenderer.render(statusCode, message));
            return;
        }

        error(exchange, statusCode, message, details);
    }

    // Maps known service exceptions to HTTP responses and logs unexpected failures.
    public static void serviceError(
            HttpExchange exchange,
            RuntimeException exception,
            HtmlErrorRenderer htmlErrorRenderer,
            ContentNegotiator contentNegotiator) throws IOException {

        if (exception instanceof ValidationException validationException) {
            negotiatedError(
                    exchange, 400,
                    validationException.getMessage(),
                    validationException.getDetails(),
                    htmlErrorRenderer, contentNegotiator
            );

        } else if (exception instanceof DuplicateGenreException) {
            negotiatedError(
                    exchange, 409,
                    exception.getMessage(),
                    List.of(),
                    htmlErrorRenderer, contentNegotiator
            );

        } else if (exception instanceof FilmNotFoundException
                || exception instanceof GenreNotFoundException
                || exception instanceof ScreeningNotFoundException) {

            negotiatedError(
                    exchange, 404,
                    exception.getMessage(),
                    List.of(),
                    htmlErrorRenderer, contentNegotiator
            );

        } else if (exception instanceof RepositoryException) {
            LOGGER.log(Level.SEVERE, "Repository operation failed", exception);

            negotiatedError(
                    exchange, 500,
                    "Internal server error",
                    List.of(),
                    htmlErrorRenderer, contentNegotiator
            );

        } else {
            LOGGER.log(Level.SEVERE, "Unexpected request failure", exception);

            negotiatedError(
                    exchange, 500,
                    "Internal server error",
                    List.of(),
                    htmlErrorRenderer, contentNegotiator
            );
        }
    }

    // Preserves the original JSON-only service error handling API.
    public static void serviceError(
            HttpExchange exchange,
            RuntimeException exception) throws IOException {

        if (exception instanceof ValidationException validationException) {
            error(exchange, 400, validationException.getMessage(),
                    validationException.getDetails());

        } else if (exception instanceof DuplicateGenreException) {
            error(exchange, 409, exception.getMessage(), List.of());

        } else if (exception instanceof FilmNotFoundException
                || exception instanceof GenreNotFoundException
                || exception instanceof ScreeningNotFoundException) {
            error(exchange, 404, exception.getMessage(), List.of());

        } else if (exception instanceof RepositoryException) {
            LOGGER.log(Level.SEVERE, "Repository operation failed", exception);
            error(exchange, 500, "Internal server error", List.of());

        } else {
            LOGGER.log(Level.SEVERE, "Unexpected request failure", exception);
            error(exchange, 500, "Internal server error", List.of());
        }
    }
}