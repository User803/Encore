package com.marquee.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ContentNegotiatorTest {

    private ContentNegotiator negotiator;

    @BeforeEach
    void setUp() {
        negotiator = new ContentNegotiator();
    }

    @Test
    void missingAcceptHeaderDefaultsToJson() {
        assertEquals(Optional.of(ContentNegotiator.Representation.JSON),
                negotiator.negotiate(null));
    }

    @Test
    void blankAcceptHeaderDefaultsToJson() {
        assertEquals(Optional.of(ContentNegotiator.Representation.JSON),
                negotiator.negotiate(" "));
    }

    @Test
    void selectsJsonWhenJsonIsRequested() {
        assertEquals(Optional.of(ContentNegotiator.Representation.JSON),
                negotiator.negotiate("application/json"));
    }

    @Test
    void selectsHtmlWhenHtmlIsRequested() {
        assertEquals(Optional.of(ContentNegotiator.Representation.HTML),
                negotiator.negotiate("text/html"));
    }

    @Test
    void defaultsToJsonWhenBothRepresentationsHaveEqualQuality() {
        assertEquals(Optional.of(ContentNegotiator.Representation.JSON),
                negotiator.negotiate("text/html, application/json"));
    }

    @Test
    void selectsRepresentationWithHigherQuality() {
        assertEquals(Optional.of(ContentNegotiator.Representation.HTML),
                negotiator.negotiate("application/json;q=0.5, text/html;q=0.9"));
    }

    @Test
    void selectsJsonWhenItHasHigherQuality() {
        assertEquals(Optional.of(ContentNegotiator.Representation.JSON),
                negotiator.negotiate("application/json;q=0.9, text/html;q=0.5"));
    }

    @Test
    void selectsJsonForApplicationWildcard() {
        assertEquals(Optional.of(ContentNegotiator.Representation.JSON),
                negotiator.negotiate("application/*"));
    }

    @Test
    void selectsHtmlForTextWildcard() {
        assertEquals(Optional.of(ContentNegotiator.Representation.HTML),
                negotiator.negotiate("text/*"));
    }

    @Test
    void defaultsToJsonForAnyMediaType() {
        assertEquals(Optional.of(ContentNegotiator.Representation.JSON),
                negotiator.negotiate("*/*"));
    }

    @Test
    void returnsEmptyWhenNoSupportedRepresentationIsAccepted() {
        assertTrue(negotiator.negotiate("image/png").isEmpty());
    }

    @Test
    void rejectsRepresentationWithZeroQuality() {
        assertTrue(negotiator.negotiate("text/html;q=0").isEmpty());
    }

    @Test
    void specificMediaRangeOverridesWildcardQuality() {
        assertEquals(Optional.of(ContentNegotiator.Representation.JSON),
                negotiator.negotiate("text/html;q=0, */*;q=1"));
    }

    @Test
    void ignoresUnsupportedMediaTypesWhenSupportedTypeIsPresent() {
        assertEquals(Optional.of(ContentNegotiator.Representation.HTML),
                negotiator.negotiate("image/png, text/html"));
    }

    @Test
    void handlesCaseInsensitiveMediaTypes() {
        assertEquals(Optional.of(ContentNegotiator.Representation.HTML),
                negotiator.negotiate("TEXT/HTML"));
    }
}