package com.truthtrack.research;

public record RetrievedSource(
        String provider,
        String sourceType,
        String url,
        String canonicalUrl,
        String title,
        String publisher,
        String extractText
) {
}
