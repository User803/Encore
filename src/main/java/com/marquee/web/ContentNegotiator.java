package com.marquee.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// Determines the response representation supported by the server based on the client's Accept header.
public final class ContentNegotiator {

    public enum Representation {
        JSON,
        HTML
    }

    private record MediaRange(String type, String subtype, double quality) {

        // Returns the specificity of the media range.
        private int specificity() {
            if (type.equals("*")) {
                return 0;
            }
            if (subtype.equals("*")) {
                return 1;
            }
            return 2;
        }

        // Checks whether the media range matches a supported media type.
        private boolean matches(String supportedType, String supportedSubtype) {
            return (type.equals("*") || type.equals(supportedType))
                    && (subtype.equals("*") || subtype.equals(supportedSubtype));
        }
    }

    // Selects the preferred supported representation from the Accept header.
    public Optional<Representation> negotiate(String acceptHeader) {
        if (acceptHeader == null || acceptHeader.isBlank()) {
            return Optional.of(Representation.JSON);
        }

        List<MediaRange> mediaRanges = parse(acceptHeader);
        double jsonQuality = qualityFor(mediaRanges, "application", "json");
        double htmlQuality = qualityFor(mediaRanges, "text", "html");

        if (jsonQuality <= 0 && htmlQuality <= 0) {
            return Optional.empty();
        }

        // JSON wins ties to preserve the API's existing default behavior.
        if (jsonQuality >= htmlQuality) {
            return Optional.of(Representation.JSON);
        }

        return Optional.of(Representation.HTML);
    }

    // Parses media types and their quality values from the Accept header.
    private List<MediaRange> parse(String acceptHeader) {
        List<MediaRange> mediaRanges = new ArrayList<>();

        for (String entry : acceptHeader.split(",")) {
            String[] parts = entry.trim().split(";");
            String[] mediaType = parts[0].trim().toLowerCase().split("/", -1);

            if (mediaType.length != 2 || mediaType[0].isBlank() || mediaType[1].isBlank()) {
                continue;
            }

            double quality = 1.0;

            for (int i = 1; i < parts.length; i++) {
                String parameter = parts[i].trim();

                if (parameter.toLowerCase().startsWith("q=")) {
                    try {
                        quality = Double.parseDouble(parameter.substring(2).trim());
                    } catch (NumberFormatException exception) {
                        quality = 0;
                    }
                    break;
                }
            }

            if (quality < 0 || quality > 1 || !Double.isFinite(quality)) {
                quality = 0;
            }

            mediaRanges.add(new MediaRange(mediaType[0], mediaType[1], quality));
        }

        return mediaRanges;
    }

    // Finds the effective quality for a supported media type, using the most specific match.
    private double qualityFor(
            List<MediaRange> mediaRanges,
            String supportedType,
            String supportedSubtype
    ) {
        int highestSpecificity = -1;
        double quality = 0;

        for (MediaRange mediaRange : mediaRanges) {
            if (!mediaRange.matches(supportedType, supportedSubtype)) {
                continue;
            }

            int specificity = mediaRange.specificity();

            if (specificity > highestSpecificity) {
                highestSpecificity = specificity;
                quality = mediaRange.quality();
            } else if (specificity == highestSpecificity) {
                quality = Math.max(quality, mediaRange.quality());
            }
        }

        return quality;
    }
}