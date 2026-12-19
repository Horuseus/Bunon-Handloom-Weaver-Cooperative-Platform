package com.bunon.controller;

import com.bunon.service.SimilarityService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class AdminHealthController {

    private final SimilarityService similarityService;

    public AdminHealthController(SimilarityService similarityService) {
        this.similarityService = similarityService;
    }

    @GetMapping("/health")
    public SimilarityService.AiStatus health() {
        return similarityService.status();
    }

    @GetMapping("/admin/auth-check")
    public Map<String, String> authCheck() {
        return Map.of("role", "ADMIN");
    }
}
