package com.bunon.controller;

import com.bunon.model.Product;
import com.bunon.model.ProductPassport;
import com.bunon.model.Weaver;
import com.bunon.repository.ProductPassportRepository;
import com.bunon.repository.ProductRepository;
import com.bunon.service.CurrentWeaverService;
import com.bunon.service.PassportService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;

/** F3 - QR Product Passport (weaver, loom, materials, finish date, craft seal + tamper-proof history). */
@Controller
public class PassportController {

    public static final List<String> EVENT_TYPES = List.of("YARN_DYED", "WOVEN", "FINISHED", "QUALITY_CHECKED", "PACKED");

    private final ProductRepository productRepository;
    private final ProductPassportRepository passportRepository;
    private final PassportService passportService;
    private final CurrentWeaverService currentWeaver;
    private final String publicUrl;

    public PassportController(ProductRepository productRepository, ProductPassportRepository passportRepository,
                              PassportService passportService, CurrentWeaverService currentWeaver,
                              @Value("${bunon.public-url:}") String publicUrl) {
        this.productRepository = productRepository;
        this.passportRepository = passportRepository;
        this.passportService = passportService;
        this.currentWeaver = currentWeaver;
        this.publicUrl = publicUrl;
    }

    @GetMapping("/passport")
    public String list(Model model) {
        Weaver mine = currentWeaver.getOrNull();
        model.addAttribute("products", mine != null ? productRepository.findByWeaverId(mine.getId())
                : productRepository.findAll(Sort.by(Sort.Direction.DESC, "id")));
        model.addAttribute("myShopOnly", mine != null);
        return "passport-list";
    }

    @GetMapping("/passport/{productId}")
    public String show(@PathVariable Long productId, @RequestParam(defaultValue = "false") boolean manage, Model model) {
        PassportService.PassportView view = passportService.loadPassport(productId);
        Weaver me = currentWeaver.getOrNull();
        boolean isOwner = me != null && view.product().getWeaver().getId().equals(me.getId());

        model.addAttribute("product", view.product());
        model.addAttribute("entries", view.entries());
        model.addAttribute("valid", view.valid());
        model.addAttribute("finishedOn", view.finishedOn());
        model.addAttribute("seal", view.seal());
        model.addAttribute("isOwner", isOwner);
        model.addAttribute("manage", manage && isOwner);
        model.addAttribute("eventTypes", EVENT_TYPES);
        model.addAttribute("passportUrl", passportUrl(productId));
        return "passport";
    }

    @GetMapping("/passport/{productId}/qr.png")
    public ResponseEntity<byte[]> qr(@PathVariable Long productId,
                                     @RequestParam(defaultValue = "false") boolean download) throws Exception {
        byte[] png = passportService.makeQrPng(passportUrl(productId));
        ResponseEntity.BodyBuilder response = ResponseEntity.ok().contentType(MediaType.IMAGE_PNG);
        if (download) {
            response.header("Content-Disposition", "attachment; filename=bunon-passport-" + productId + ".png");
        }
        return response.body(png);
    }

    @PostMapping("/passport/{productId}/entries")
    public String addEntry(@PathVariable Long productId, @RequestParam String eventType,
                           @RequestParam String details, RedirectAttributes ra) {
        Product product = productRepository.findById(productId).orElseThrow();
        currentWeaver.mustOwn(product.getWeaver());
        ProductPassport passport = passportRepository.findByProductId(productId).orElseThrow();
        passportService.addEntry(passport, eventType, details);
        ra.addFlashAttribute("message", "History entry added to the passport.");
        return "redirect:/passport/" + productId + "?manage=true";
    }

    private String passportUrl(Long productId) {
        if (publicUrl != null && !publicUrl.isBlank()) {
            return publicUrl.replaceAll("/+$", "") + "/passport/" + productId;
        }
        return ServletUriComponentsBuilder.fromCurrentContextPath().path("/passport/" + productId).toUriString();
    }
}
