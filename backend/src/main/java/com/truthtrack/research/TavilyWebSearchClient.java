package com.truthtrack.research;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class TavilyWebSearchClient {

    private static final List<String> EXCLUDED_DOMAINS = List.of(
            "instagram.com",
            "facebook.com",
            "tiktok.com",
            "x.com",
            "twitter.com",
            "pinterest.com",
            "quora.com",
            "reddit.com",
            "studymoose.com",
            "brainly.in",
            "brainly.com"
    );

    private final RestClient restClient;
    private final String apiKey;

    public TavilyWebSearchClient(@Value("${app.tavily.api-key:}") String apiKey) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(20));

        this.restClient = RestClient.builder()
                .baseUrl("https://api.tavily.com")
                .requestFactory(requestFactory)
                .build();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    public List<RetrievedSource> search(String query, int limit) {
        if (!isConfigured() || query == null || query.isBlank()) {
            return List.of();
        }

        int maxResults = Math.max(1, Math.min(limit, 5));

        Map<String, Object> body = Map.of(
                "api_key", apiKey,
                "query", query.trim(),
                "search_depth", "basic",
                "max_results", maxResults,
                "include_raw_content", false,
                "exclude_domains", EXCLUDED_DOMAINS
        );

        JsonNode root = restClient.post()
                .uri("/search")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);

        if (root == null) {
            return List.of();
        }

        JsonNode results = root.path("results");
        if (!results.isArray() || results.isEmpty()) {
            return List.of();
        }

        List<RetrievedSource> sources = new ArrayList<>();
        for (JsonNode item : results) {
            String url = item.path("url").asText("").trim();
            String title = item.path("title").asText("").trim();
            String content = item.path("content").asText("")
                    .replaceAll("\\s+", " ")
                    .trim();

            if (url.isBlank() || title.isBlank() || content.isBlank()) {
                continue;
            }

            sources.add(new RetrievedSource(
                    "TAVILY_WEB",
                    "WEB",
                    url,
                    url,
                    title,
                    extractDomain(url),
                    content
            ));
        }

        return sources;
    }

    private String extractDomain(String url) {
        try {
            String host = URI.create(url).getHost();
            if (host == null || host.isBlank()) {
                return "Web";
            }
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (Exception ex) {
            return "Web";
        }
    }
}
