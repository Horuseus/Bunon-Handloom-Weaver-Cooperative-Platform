package com.bunon.service;

import com.bunon.model.CraftSeal;
import com.bunon.model.PassportEntry;
import com.bunon.model.Product;
import com.bunon.model.ProductPassport;
import com.bunon.repository.CraftSealRepository;
import com.bunon.repository.PassportEntryRepository;
import com.bunon.repository.ProductPassportRepository;
import com.bunon.repository.ProductRepository;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;

/** F3 logic: create passports, assemble verified passport views, add hash-chained history entries, and draw QR codes. */
@Service
public class PassportService {

    public record PassportView(Product product, ProductPassport passport, List<PassportEntry> entries,
                               boolean valid, LocalDate finishedOn, CraftSeal seal) { }

    private final ProductRepository productRepository;
    private final ProductPassportRepository passportRepository;
    private final PassportEntryRepository entryRepository;
    private final CraftSealRepository sealRepository;

    public PassportService(ProductRepository productRepository, ProductPassportRepository passportRepository,
                           PassportEntryRepository entryRepository, CraftSealRepository sealRepository) {
        this.productRepository = productRepository;
        this.passportRepository = passportRepository;
        this.entryRepository = entryRepository;
        this.sealRepository = sealRepository;
    }
    
    public ProductPassport createFor(Product product) {
        ProductPassport passport = passportRepository.save(new ProductPassport(product));
        addEntry(passport, "LISTED", "Listed on Bunon by " + product.getWeaver().getName());
        return passport;
    }

    public PassportView loadPassport(Long productId) {
        Product product = productRepository.findById(productId).orElseThrow();
        ProductPassport passport = passportRepository.findByProductId(productId).orElseThrow();
        List<PassportEntry> entries = entryRepository.findByPassportIdOrderByIdAsc(passport.getId());

        LocalDate finishedOn = entries.stream()
                .filter(e -> "FINISHED".equals(e.getEventType()))
                .reduce((first, second) -> second)
                .map(e -> e.getCreatedAt().toLocalDate())
                .orElse(null);

        CraftSeal seal = sealRepository.findFirstByProductIdAndStatus(productId, "ACTIVE")
                .orElseGet(() -> sealRepository
                        .findFirstByWeaverIdAndProductIsNullAndStatus(product.getWeaver().getId(), "ACTIVE")
                        .orElse(null));

        return new PassportView(product, passport, entries, verifyEntries(entries), finishedOn, seal);
    }

    public PassportEntry addEntry(ProductPassport passport, String eventType, String details) {
        String prevHash = entryRepository.findTopByPassportIdOrderByIdDesc(passport.getId())
                .map(PassportEntry::getHash)
                .orElse("START");
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);

        PassportEntry entry = new PassportEntry(passport, eventType, details, now, prevHash);
        entry.setHash(computeHash(entry));
        return entryRepository.save(entry);
    }

    public boolean verifyChain(Long passportId) {
        return verifyEntries(entryRepository.findByPassportIdOrderByIdAsc(passportId));
    }

    public boolean verifyEntries(List<PassportEntry> entries) {
        String expectedPrev = "START";
        for (PassportEntry entry : entries) {
            if (!expectedPrev.equals(entry.getPrevHash()) || !computeHash(entry).equals(entry.getHash())) {
                return false;
            }
            expectedPrev = entry.getHash();
        }
        return true;
    }

    private String computeHash(PassportEntry e) {
        String data = e.getPrevHash() + "|" + e.getEventType() + "|" + e.getDetails() + "|" + e.getCreatedAt();
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    public byte[] makeQrPng(String text) throws Exception {
        BitMatrix matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 320, 320);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        MatrixToImageWriter.writeToStream(matrix, "PNG", out);
        return out.toByteArray();
    }
}
