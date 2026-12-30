package com.marquee.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

//Tests HTML template rendering and conditional error-message display.
class TemplateRendererTest {

    private TemplateRenderer renderer;

    @BeforeEach
    void setUp() {
        renderer = new TemplateRenderer();
    }

    @Test
    void rendersAnErrorMessage() {
        String html = renderer.render(
                "fragments/messages",
                Map.of("message", "No such film exists.")
        );

        assertTrue(html.contains("message-error"), html);
        assertTrue(html.contains("role=\"alert\""), html);
        assertTrue(html.contains("No such film exists."), html);
    }

    @Test
    void doesNotRenderAnErrorMessageWhenMessageIsNull() {
        String html = renderer.render(
                "fragments/messages",
                Collections.singletonMap("message", null)
        );

        assertFalse(html.contains("message-error"), html);
    }

    @Test
    void rendersFilmsPageUsingTheSharedLayout() {
        String html = renderer.render(
                "films",
                Map.of(
                        "pageTitle", "Films | Encore",
                        "errorMessage", "No such film exists."
                )
        );

        assertTrue(html.contains("<title>Films | Encore</title>"), html);
        assertTrue(html.contains("site-header"), html);
        assertTrue(html.contains("main-navigation"), html);
        assertTrue(html.contains("Explore films"), html);
        assertTrue(html.contains("site-footer"), html);
        assertTrue(html.contains("No such film exists."), html);
    }
}