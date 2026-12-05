package com.truthtrack.research;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class WikipediaSearchClient {

    private static final String USER_AGENT = "TruthTrack/0.1.0 (local evidence research prototype)";
    private final RestClient restClient;

    public WikipediaSearchClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(15));

        this.restClient = RestClient.builder()
                .baseUrl("https://en.wikipedia.org")
                .defaultHeader("User-Agent", USER_AGENT)
                .requestFactory(requestFactory)
                .build();
    }

    public List<RetrievedSource> search(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        JsonNode searchRoot = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/w/api.php")
                        .queryParam("action", "query")
                        .queryParam("list", "search")
                        .queryParam("srsearch", query.trim())
                        .queryParam("srlimit", Math.max(1, Math.min(limit, 5)))
                        .queryParam("format", "json")
                        .queryParam("utf8", "1")
                        .build())
                .retrieve()
                .body(JsonNode.class);

        if (searchRoot == null) {
            return List.of();
        }

        JsonNode searchResults = searchRoot.path("query").path("search");
        if (!searchResults.isArray() || searchResults.isEmpty()) {
            return List.of();
        }

        List<String> pageIds = new ArrayList<>();
        for (JsonNode item : searchResults) {
            String pageId = item.path("pageid").asText("");
            if (!pageId.isBlank()) {
                pageIds.add(pageId);
            }
        }

        if (pageIds.isEmpty()) {
            return List.of();
        }

        String joinedIds = pageIds.stream().collect(Collectors.joining("|"));

        JsonNode pagesRoot = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/w/api.php")
                        .queryParam("action", "query")
                        .queryParam("pageids", joinedIds)
                        .queryParam("prop", "extracts|info")
                        .queryParam("exintro", "true")
                        .queryParam("explaintext", "true")
                        .queryParam("inprop", "url")
                        .queryParam("format", "json")
                        .queryParam("utf8", "1")
                        .build())
                .retrieve()
                .body(JsonNode.class);

        if (pagesRoot == null) {
            return List.of();
        }

        JsonNode pagesNode = pagesRoot.path("query").path("pages");
        List<RetrievedSource> sources = new ArrayList<>();

        for (String pageId : pageIds) {
            JsonNode page = pagesNode.path(pageId);
            if (page.isMissingNode() || page.has("missing")) {
                continue;
            }

            String title = page.path("title").asText("").trim();
            String fullUrl = page.path("fullurl").asText("").trim();
            String extract = page.path("extract").asText("").trim();

            if (fullUrl.isBlank() || extract.isBlank()) {
                continue;
            }

            sources.add(new RetrievedSource(
                    "WIKIPEDIA",
                    "WEB",
                    fullUrl,
                    fullUrl,
                    title,
                    "Wikipedia",
                    extract
            ));
        }

        return sources;
    }
}
