package com.truthtrack.common.config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class CorsConfig {

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origin:http://localhost:5174}") String allowedOrigin) {
        Set<String> origins = new LinkedHashSet<>();
        if (allowedOrigin != null) {
            for (String raw : allowedOrigin.split(",")) {
                String cleaned = raw.trim().replaceAll("/+$", "");
                if (!cleaned.isEmpty()) {
                    origins.add(cleaned);
                }
            }
        }
        origins.add("https://truth-track.vercel.app");
        origins.add("http://localhost:5174");
        origins.add("http://127.0.0.1:5174");

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(new ArrayList<>(origins));
        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }
}
