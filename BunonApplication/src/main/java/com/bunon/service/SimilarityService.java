package com.bunon.service;

import com.bunon.model.Design;
import com.bunon.repository.DesignRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** F2 - Design look-alike detection using the external similarity service with a built-in multi-crop hash fallback. */
@Service
public class SimilarityService {

    public static final int HASH_THRESHOLD_PERCENT = 84;
    private static final String DHASH_PREFIX = "dh2:";
    private static final Logger log = LoggerFactory.getLogger(SimilarityService.class);

    public record SimilarDesign(Design design, double percent) { }

    public record Fingerprint(String hash, String flippedHash, String embedding, String model, Map<Long, Double> aiScores) {
        public Fingerprint(String hash, String flippedHash) {
            this(hash, flippedHash, null, null, Map.of());
        }
    }

    public record AnalyseResponse(String model, JsonNode embedding, List<Score> scores) { }

    public record Score(Long id, Double percent) { }

    public record HealthResponse(String status, String model) { }

    public record AiStatus(boolean enabled, boolean online, String model) { }

    private final DesignRepository designRepository;
    private final FileStorageService storage;
    private final boolean enabled;
    private final double aiThreshold;
    private final String adminKey;
    private final RestClient analyseClient;
    private final RestClient healthClient;
    private final ObjectMapper mapper = new ObjectMapper();

    public SimilarityService(DesignRepository designRepository,
                             FileStorageService storage,
                             @Value("${bunon.similarity.enabled:true}") boolean enabled,
                             @Value("${bunon.similarity.url:http://localhost:8000}") String url,
                             @Value("${bunon.similarity.threshold:80}") double aiThreshold,
                             @Value("${bunon.similarity.admin-key:bunon-admin-health-key}") String adminKey) {
        this.designRepository = designRepository;
        this.storage = storage;
        this.enabled = enabled;
        this.aiThreshold = aiThreshold;
        this.adminKey = adminKey;
        String base = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        this.analyseClient = client(base, 2000, 20000);
        this.healthClient = client(base, 1000, 1500);
    }

    private static RestClient client(String baseUrl, int connectMillis, int readMillis) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectMillis);
        factory.setReadTimeout(readMillis);
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    public Fingerprint analyse(MultipartFile file) throws IOException {
        byte[] bytes = file.getBytes();
        BufferedImage image = readImage(bytes);
        String hash = makeMultiCropDHash(image);
        String flippedHash = singleDHash(flipHorizontal(image));

        if (!enabled) {
            return new Fingerprint(hash, flippedHash);
        }
        try {
            List<Design> existing = designRepository.findAll();
            AiStatus current = status();
            if (current.online() && current.model() != null) {
                backfillEmbeddings(existing, current.model());
            }
            AnalyseResponse response = askAiService(bytes, candidatesJson(existing));
            if (response == null || response.model() == null || response.embedding() == null
                    || !response.embedding().isArray() || response.embedding().isEmpty()) {
                return new Fingerprint(hash, flippedHash);
            }
            Map<Long, Double> scores = new HashMap<>();
            if (response.scores() != null) {
                for (Score score : response.scores()) {
                    if (score.id() != null && score.percent() != null) {
                        scores.put(score.id(), score.percent());
                    }
                }
            }
            return new Fingerprint(hash, flippedHash, mapper.writeValueAsString(response.embedding()),
                    response.model(), scores);
        } catch (Exception e) {
            log.warn("Similarity service unavailable, using built-in check: {}", e.getMessage());
            return new Fingerprint(hash, flippedHash);
        }
    }

    public List<SimilarDesign> findSimilar(Fingerprint mine) {
        List<SimilarDesign> matches = new ArrayList<>();
        for (Design design : designRepository.findAll()) {
            double best = 0;
            Double ai = mine.aiScores().get(design.getId());
            if (ai != null && ai >= aiThreshold) {
                best = ai;
            }
            double hashScore = compareHash(mine.hash(), mine.flippedHash(), design.getFingerprint());
            if (hashScore >= HASH_THRESHOLD_PERCENT && hashScore > best) {
                best = hashScore;
            }
            if (best > 0) {
                matches.add(new SimilarDesign(design, best));
            }
        }
        matches.sort(Comparator.comparingDouble(SimilarDesign::percent).reversed());
        return matches;
    }

    public AiStatus status() {
        if (!enabled) {
            return new AiStatus(false, false, null);
        }
        try {
            HealthResponse health = healthClient.get().uri("/health")
                    .header("X-Admin-Key", adminKey)
                    .retrieve()
                    .body(HealthResponse.class);
            if (health != null && "ok".equals(health.status())) {
                return new AiStatus(true, true, health.model());
            }
        } catch (Exception e) {
            log.debug("Similarity service health check failed: {}", e.getMessage());
        }
        return new AiStatus(true, false, null);
    }

    private void backfillEmbeddings(List<Design> designs, String activeModel) {
        for (Design design : designs) {
            if (activeModel.equals(design.getEmbeddingModel()) && design.getEmbedding() != null) {
                continue;
            }
            if (design.getMotifImage() == null || design.getMotifImage().isBlank()) {
                continue;
            }
            try {
                Path path = storage.publicPath(design.getMotifImage());
                if (!Files.isRegularFile(path)) {
                    continue;
                }
                byte[] existingBytes = Files.readAllBytes(path);
                AnalyseResponse resp = askAiService(existingBytes, "[]");
                if (resp != null && resp.model() != null && resp.embedding() != null && !resp.embedding().isEmpty()) {
                    design.setEmbedding(mapper.writeValueAsString(resp.embedding()));
                    design.setEmbeddingModel(resp.model());
                    if (!isMultiCropHash(design.getFingerprint())) {
                        design.setFingerprint(makeMultiCropDHash(readImage(existingBytes)));
                    }
                    designRepository.save(design);
                }
            } catch (Exception e) {
                log.warn("Could not backfill embedding for design {}: {}", design.getId(), e.getMessage());
            }
        }
    }

    private AnalyseResponse askAiService(byte[] bytes, String candidatesJson) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("image", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "design";
            }
        });
        body.add("candidates", candidatesJson);
        return analyseClient.post().uri("/analyse")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .body(AnalyseResponse.class);
    }

    private String candidatesJson(List<Design> designs) throws IOException {
        List<Map<String, Object>> candidates = new ArrayList<>();
        for (Design design : designs) {
            if (design.getEmbedding() == null || design.getEmbeddingModel() == null) {
                continue;
            }
            try {
                candidates.add(Map.of("id", design.getId(), "model", design.getEmbeddingModel(),
                        "embedding", mapper.readTree(design.getEmbedding())));
            } catch (IOException e) {
                log.warn("Skipping design {} with an unreadable embedding", design.getId());
            }
        }
        return mapper.writeValueAsString(candidates);
    }

    private BufferedImage readImage(byte[] bytes) throws IOException {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
        if (img == null) {
            throw new IOException("Could not read that picture. Please upload a JPG, PNG or GIF.");
        }
        return img;
    }

    private boolean isMultiCropHash(String fp) {
        return fp != null && fp.startsWith(DHASH_PREFIX);
    }

    private String makeMultiCropDHash(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        List<String> parts = List.of(
                singleDHash(img),
                singleDHash(crop(img, 0.10, 0.10, 0.90, 0.90, w, h)),
                singleDHash(crop(img, 0.00, 0.00, 0.75, 0.75, w, h)),
                singleDHash(crop(img, 0.25, 0.00, 1.00, 0.75, w, h)),
                singleDHash(crop(img, 0.00, 0.25, 0.75, 1.00, w, h)),
                singleDHash(crop(img, 0.25, 0.25, 1.00, 1.00, w, h))
        );
        return DHASH_PREFIX + String.join(",", parts);
    }

    private BufferedImage crop(BufferedImage img, double x0, double y0, double x1, double y1, int w, int h) {
        int left = Math.min(w - 1, Math.max(0, (int) Math.round(w * x0)));
        int top = Math.min(h - 1, Math.max(0, (int) Math.round(h * y0)));
        int cw = Math.max(1, Math.min(w - left, (int) Math.round(w * (x1 - x0))));
        int ch = Math.max(1, Math.min(h - top, (int) Math.round(h * (y1 - y0))));
        return img.getSubimage(left, top, cw, ch);
    }

    private BufferedImage flipHorizontal(BufferedImage img) {
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(img, img.getWidth(), 0, -img.getWidth(), img.getHeight(), null);
        g.dispose();
        return out;
    }

    private String singleDHash(BufferedImage img) {
        BufferedImage small = new BufferedImage(9, 8, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = small.createGraphics();
        g.drawImage(img.getScaledInstance(9, 8, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        g.dispose();

        long bits = 0L;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int left = small.getRaster().getSample(x, y, 0);
                int right = small.getRaster().getSample(x + 1, y, 0);
                bits = (bits << 1) | (left > right ? 1L : 0L);
            }
        }
        return String.format("%016x", bits);
    }

    private double compareHash(String mine, String mineFlipped, String existing) {
        if (!isMultiCropHash(mine) || !isMultiCropHash(existing)) {
            return 0;
        }
        String[] q = mine.substring(DHASH_PREFIX.length()).split(",");
        String[] c = existing.substring(DHASH_PREFIX.length()).split(",");
        double best = 0;
        for (String candView : c) {
            best = Math.max(best, dhashPercent(q[0], candView));
            if (mineFlipped != null) {
                best = Math.max(best, dhashPercent(mineFlipped, candView));
            }
        }
        for (String queryView : q) {
            best = Math.max(best, dhashPercent(queryView, c[0]));
        }
        if (q.length > 1 && c.length > 1) {
            best = Math.max(best, dhashPercent(q[1], c[1]));
        }
        return best;
    }

    private double dhashPercent(String hexA, String hexB) {
        if (hexA.length() != 16 || hexB.length() != 16) {
            return 0;
        }
        long a = Long.parseUnsignedLong(hexA, 16);
        long b = Long.parseUnsignedLong(hexB, 16);
        return 100.0 * (64 - Long.bitCount(a ^ b)) / 64.0;
    }
}
