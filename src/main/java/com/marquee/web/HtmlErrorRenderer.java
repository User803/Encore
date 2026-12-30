package com.marquee.web;

import java.util.Map;
import java.util.Objects;

// Renders reusable HTML error pages using the shared application layout.
public final class HtmlErrorRenderer {

    private final TemplateRenderer templateRenderer;

    public HtmlErrorRenderer(TemplateRenderer templateRenderer) {
        this.templateRenderer = Objects.requireNonNull(
                templateRenderer, "templateRenderer"
        );
    }

    public String render(int statusCode, String message) {
        return templateRenderer.render(
                "error",
                Map.of(
                        "pageTitle", "Error | Encore",
                        "statusCode", statusCode,
                        "errorMessage", message
                )
        );
    }
}