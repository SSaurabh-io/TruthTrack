package com.truthtrack.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class LlmRouterService {

    private static final Logger log = LoggerFactory.getLogger(LlmRouterService.class);

    private final GeminiClient geminiClient;
    private final OllamaClient ollamaClient;
    private final String preferredProvider;

    public LlmRouterService(
            GeminiClient geminiClient,
            OllamaClient ollamaClient,
            @Value("${app.ai.provider:auto}") String preferredProvider) {
        this.geminiClient = geminiClient;
        this.ollamaClient = ollamaClient;
        this.preferredProvider = preferredProvider == null ? "auto" : preferredProvider.trim().toLowerCase();
    }

    public String getActiveModel() {
        return useGemini() ? geminiClient.getModel() : ollamaClient.getModel();
    }

    public String chatJson(String systemPrompt, String userPrompt) {
        if (useGemini()) {
            try {
                return geminiClient.chatJson(systemPrompt, userPrompt);
            } catch (Exception ex) {
                log.warn("Gemini call failed ({}); falling back to local Ollama.", ex.getMessage());
            }
        }
        return ollamaClient.chatJson(systemPrompt, userPrompt);
    }

    private boolean useGemini() {
        if ("ollama".equals(preferredProvider)) {
            return false;
        }
        return geminiClient.isConfigured();
    }
}
