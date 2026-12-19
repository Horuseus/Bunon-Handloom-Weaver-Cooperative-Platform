package com.bunon.config;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Optionally starts the Python FastAPI similarity service when BunonApplication starts
 * and stops it cleanly when the Spring Boot application shuts down.
 */
@Component
public class AiServiceLauncher {

    private static final Logger log = LoggerFactory.getLogger(AiServiceLauncher.class);

    private final boolean enabled;
    private final boolean autoStart;
    private final String serviceUrl;
    private final String adminKey;
    private final String configuredDir;
    private Process process;

    public AiServiceLauncher(@Value("${bunon.similarity.enabled:true}") boolean enabled,
                             @Value("${bunon.similarity.auto-start:true}") boolean autoStart,
                             @Value("${bunon.similarity.url:http://localhost:8000}") String serviceUrl,
                             @Value("${bunon.similarity.admin-key:bunon-admin-health-key}") String adminKey,
                             @Value("${bunon.similarity.dir:}") String configuredDir) {
        this.enabled = enabled;
        this.autoStart = autoStart;
        this.serviceUrl = serviceUrl;
        this.adminKey = adminKey;
        this.configuredDir = configuredDir;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startIfNeeded() {
        if (!enabled || !autoStart) {
            return;
        }
        URI uri = URI.create(serviceUrl);
        String host = uri.getHost() == null ? "127.0.0.1" : uri.getHost();
        int port = uri.getPort() > 0 ? uri.getPort() : 8000;

        if (isPortOpen(host, port)) {
            log.info("AI similarity service is already running on {}:{}.", host, port);
            return;
        }

        Path dir = resolveAiServiceDir();
        if (dir == null) {
            log.warn("Could not find the ai-service folder. Start uvicorn manually or set bunon.similarity.dir.");
            return;
        }

        String python = resolvePythonExecutable(dir);
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    python, "-m", "uvicorn", "main:app", "--host", "127.0.0.1", "--port", String.valueOf(port));
            pb.directory(dir.toFile());
            pb.environment().put("BUNON_ADMIN_KEY", adminKey);
            pb.inheritIO(); // prints FastAPI logs in the same IntelliJ Run console

            this.process = pb.start();
            log.info("Started AI similarity service automatically using {} in {}.", python, dir);
        } catch (IOException e) {
            log.warn("Could not auto-start AI similarity service ({}). Falling back to built-in picture check.", e.getMessage());
        }
    }

    @PreDestroy
    public void stop() {
        if (process != null && process.isAlive()) {
            log.info("Stopping AI similarity service...");
            process.destroy();
            try {
                if (!process.waitFor(5, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
    }

    private Path resolveAiServiceDir() {
        List<Path> candidates = configuredDir != null && !configuredDir.isBlank()
                ? List.of(Path.of(configuredDir))
                : List.of(Path.of("ai-service"), Path.of("..", "ai-service"));
        for (Path p : candidates) {
            Path normalized = p.toAbsolutePath().normalize();
            if (Files.isRegularFile(normalized.resolve("main.py"))) {
                return normalized;
            }
        }
        return null;
    }

    private String resolvePythonExecutable(Path aiDir) {
        List<Path> venvCandidates = List.of(
                aiDir.resolve(".venv/Scripts/python.exe"), // Windows
                aiDir.resolve(".venv/bin/python"),         // Mac / Linux
                aiDir.resolve("venv/Scripts/python.exe"),
                aiDir.resolve("venv/bin/python")
        );
        for (Path p : venvCandidates) {
            if (Files.isExecutable(p)) {
                return p.toString();
            }
        }
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        return windows ? "python" : "python3";
    }

    private boolean isPortOpen(String host, int port) {
        try (Socket ignored = new Socket(host, port)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}