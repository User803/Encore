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

    @Test
    void ignoresMalformedMediaTypes() {
        assertTrue(negotiator.negotiate("application").isEmpty());
        assertTrue(negotiator.negotiate("/json").isEmpty());
        assertTrue(negotiator.negotiate("application/").isEmpty());
    }

    @Test
    void ignoresMediaRangesThatDoNotMatchSupportedTypes() {
        assertTrue(negotiator.negotiate("application/xml, text/plain").isEmpty());
    }

    @Test
    void ignoresNonQualityParameters() {
        assertEquals(
                Optional.of(ContentNegotiator.Representation.HTML),
                negotiator.negotiate("text/html;charset=UTF-8")
        );
    }

    @Test
    void ignoresInvalidQualityValues() {
        assertTrue(negotiator.negotiate("text/html;q=invalid").isEmpty());
    }

    @Test
    void rejectsQualityValuesOutsideValidRange() {
        assertTrue(negotiator.negotiate("text/html;q=-0.1").isEmpty());
        assertTrue(negotiator.negotiate("text/html;q=1.1").isEmpty());
    }

    @Test
    void rejectsNonFiniteQualityValues() {
        assertTrue(negotiator.negotiate("text/html;q=NaN").isEmpty());
        assertTrue(negotiator.negotiate("text/html;q=Infinity").isEmpty());
    }

    @Test
    void usesHighestQualityForMediaRangesWithEqualSpecificity() {
        assertEquals(
                Optional.of(ContentNegotiator.Representation.HTML),
                negotiator.negotiate("text/html;q=0.2, text/html;q=0.9")
        );
    }
}