package com.truthtrack.research;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class EuropePmcClient {

    private static final String USER_AGENT = "TruthTrack/0.1.0 (local evidence research prototype)";
    private final RestClient restClient;

    public EuropePmcClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(15));
        requestFactory.setReadTimeout(Duration.ofSeconds(30));

        this.restClient = RestClient.builder()
                .baseUrl("https://www.ebi.ac.uk")
                .defaultHeader("User-Agent", USER_AGENT)
                .requestFactory(requestFactory)
                .build();
    }

    public List<RetrievedSource> search(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        int pageSize = Math.max(1, Math.min(limit, 5));
        String fullQuery = query.trim() + " AND HAS_ABSTRACT:Y AND SRC:MED";

        JsonNode root = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/europepmc/webservices/rest/search")
                        .queryParam("query", fullQuery)
                        .queryParam("resultType", "core")
                        .queryParam("pageSize", pageSize)
                        .queryParam("format", "json")
                        .build())
                .retrieve()
                .body(JsonNode.class);

        if (root == null) {
            return List.of();
        }

        JsonNode results = root.path("resultList").path("result");
        if (!results.isArray() || results.isEmpty()) {
            return List.of();
        }

        List<RetrievedSource> sources = new ArrayList<>();
        for (JsonNode item : results) {
            String id = item.path("id").asText("").trim();
            String sourceCode = item.path("source").asText("MED").trim();
            String title = cleanText(item.path("title").asText(""));
            String abstractText = cleanText(item.path("abstractText").asText(""));

            if (id.isBlank() || title.isBlank() || abstractText.isBlank()) {
                continue;
            }

            String url = "https://europepmc.org/article/" + sourceCode + "/" + id;
            String journal = item.path("journalTitle").asText("").trim();
            String pubYear = item.path("pubYear").asText("").trim();
            String publisher = buildPublisher(journal, pubYear);

            sources.add(new RetrievedSource(
                    "EUROPE_PMC",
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

    private String cleanText(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String buildPublisher(String journal, String pubYear) {
        if (!journal.isBlank() && !pubYear.isBlank()) {
            return journal + " (" + pubYear + ")";
        }
        if (!journal.isBlank()) {
            return journal;
        }
        return pubYear.isBlank() ? "Europe PMC" : "Europe PMC (" + pubYear + ")";
    }
}
