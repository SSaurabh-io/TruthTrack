package com.truthtrack.research;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class ClinicalTrialsClient {

    private static final String USER_AGENT = "TruthTrack/0.1.0 (local evidence research prototype)";
    private final RestClient restClient;

    public ClinicalTrialsClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(20));

        this.restClient = RestClient.builder()
                .baseUrl("https://clinicaltrials.gov")
                .defaultHeader("User-Agent", USER_AGENT)
                .requestFactory(requestFactory)
                .build();
    }

    public List<RetrievedSource> search(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        int pageSize = Math.max(1, Math.min(limit, 5));

        JsonNode root = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v2/studies")
                        .queryParam("query.term", query.trim())
                        .queryParam("pageSize", pageSize)
                        .build())
                .retrieve()
                .body(JsonNode.class);

        if (root == null) {
            return List.of();
        }

        JsonNode studies = root.path("studies");
        if (!studies.isArray() || studies.isEmpty()) {
            return List.of();
        }

        List<RetrievedSource> sources = new ArrayList<>();
        for (JsonNode study : studies) {
            JsonNode protocol = study.path("protocolSection");
            String nctId = protocol.path("identificationModule").path("nctId").asText("").trim();
            String title = protocol.path("identificationModule").path("briefTitle").asText("").trim();
            String status = protocol.path("statusModule").path("overallStatus").asText("UNKNOWN").trim();
            String summary = protocol.path("descriptionModule").path("briefSummary").asText("")
                    .replaceAll("\\s+", " ")
                    .trim();
            boolean hasResults = study.path("hasResults").asBoolean(false);

            if (nctId.isBlank() || title.isBlank() || summary.isBlank()) {
                continue;
            }

            String url = "https://clinicaltrials.gov/study/" + nctId;
            String publisher = "ClinicalTrials.gov (" + nctId + " · " + status + ")";
            String annotatedText = "[Clinical Trial Registration | " + nctId
                    + " | Status: " + status
                    + " | Results Posted: " + (hasResults ? "Yes" : "No")
                    + "] " + summary;

            sources.add(new RetrievedSource(
                    "CLINICAL_TRIALS",
                    "CLINICAL_TRIAL",
                    url,
                    url,
                    title,
                    publisher,
                    annotatedText
            ));
        }

        return sources;
    }
}
