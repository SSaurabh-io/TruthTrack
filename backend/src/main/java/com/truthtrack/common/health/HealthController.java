package com.truthtrack.common.health;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    @Value("${spring.application.name:TruthTrack API}")
    private String applicationName;

    @Value("${app.version:0.1.0}")
    private String version;

    @GetMapping
    public Map<String, String> health() {
        return Map.of(
                "status", "UP",
                "application", applicationName,
                "version", version
        );
    }
}
