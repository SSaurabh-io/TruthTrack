package com.truthtrack.research;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class CrossrefClient {

    private static final String USER_AGENT =
            "TruthTrack/0.1.0 (https://localhost; mailto:truthtrack@local.dev)";
    private final RestClient restClient;

    public CrossrefClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(20));

        this.restClient = RestClient.builder()
                .baseUrl("https://api.crossref.org")
                .defaultHeader("User-Agent", USER_AGENT)
                .requestFactory(requestFactory)
                .build();
    }

    public List<RetrievedSource> search(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        int rows = Math.max(1, Math.min(limit, 5));

        JsonNode root = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/works")
                        .queryParam("query", query.trim())
                        .queryParam("filter", "has-abstract:true")
                        .queryParam("rows", rows)
                        .build())
                .retrieve()
                .body(JsonNode.class);

        if (root == null) {
            return List.of();
        }

        JsonNode items = root.path("message").path("items");
        if (!items.isArray() || items.isEmpty()) {
            return List.of();
        }

        List<RetrievedSource> sources = new ArrayList<>();
        for (JsonNode item : items) {
            String doi = item.path("DOI").asText("").trim();
            String title = firstArrayText(item.path("title"));
            String abstractText = cleanJatsXml(item.path("abstract").asText(""));

            if (doi.isBlank() || title.isBlank() || abstractText.isBlank()) {
                continue;
            }

            String url = "https://doi.org/" + doi;
            String journal = firstArrayText(item.path("container-title"));
            String year = extractYear(item);
            String publisher = buildPublisher(journal, year);

            sources.add(new RetrievedSource(
                    "CROSSREF",
                    "SCIENTIFIC_PAPER",
                    url,
                    url,
                    title,
                    publisher,
                    abstractText
            ));
        }

        return sources;
    }

    private String firstArrayText(JsonNode node) {
        if (node.isArray() && !node.isEmpty()) {
            return cleanJatsXml(node.get(0).asText(""));
        }
        return "";
    }

    private String extractYear(JsonNode item) {
        JsonNode dateParts = item.path("published").path("date-parts");
        if (dateParts.isArray() && !dateParts.isEmpty()) {
            JsonNode firstDate = dateParts.get(0);
            if (firstDate.isArray() && !firstDate.isEmpty()) {
                return firstDate.get(0).asText("").trim();
            }
        }
        return "";
    }

    private String buildPublisher(String journal, String year) {
        if (!journal.isBlank() && !year.isBlank()) {
            return journal + " (" + year + ")";
        }
        if (!journal.isBlank()) {
            return journal;
        }
        return year.isBlank() ? "Crossref" : "Crossref (" + year + ")";
    }

    private String cleanJatsXml(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
