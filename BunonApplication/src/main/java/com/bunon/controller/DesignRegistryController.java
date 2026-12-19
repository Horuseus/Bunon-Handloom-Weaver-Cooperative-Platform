package com.bunon.controller;

import com.bunon.model.Design;
import com.bunon.model.Product;
import com.bunon.repository.DesignRepository;
import com.bunon.repository.ProductRepository;
import com.bunon.service.CurrentWeaverService;
import com.bunon.service.FileStorageService;
import com.bunon.service.SimilarityService;
import com.bunon.service.SimilarityService.Fingerprint;
import com.bunon.service.SimilarityService.SimilarDesign;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** F2 - Design & Motif Registry (weavers and cooperative members). */
@Controller
public class DesignRegistryController {

    private final DesignRepository designRepository;
    private final ProductRepository productRepository;
    private final SimilarityService similarityService;
    private final FileStorageService storage;
    private final CurrentWeaverService currentWeaver;

    public DesignRegistryController(DesignRepository designRepository, ProductRepository productRepository,
                                    SimilarityService similarityService, FileStorageService storage,
                                    CurrentWeaverService currentWeaver) {
        this.designRepository = designRepository;
        this.productRepository = productRepository;
        this.similarityService = similarityService;
        this.storage = storage;
        this.currentWeaver = currentWeaver;
    }

    @GetMapping("/designs")
    public String page(Model model) {
        fillPage(model);
        return "designs";
    }

    @PostMapping("/designs/check")
    public String check(@RequestParam MultipartFile image, Model model) {
        try {
            Fingerprint fingerprint = similarityService.analyse(image);
            model.addAttribute("checked", true);
            model.addAttribute("matches", similarityService.findSimilar(fingerprint));
        } catch (IOException e) {
            model.addAttribute("error", e.getMessage());
        }
        fillPage(model);
        return "designs";
    }

    @PostMapping("/designs/register")
    public String register(@RequestParam String title, @RequestParam MultipartFile image, RedirectAttributes ra) {
        try {
            Fingerprint fingerprint = similarityService.analyse(image);
            List<SimilarDesign> matches = similarityService.findSimilar(fingerprint);

            if (!matches.isEmpty()) {
                SimilarDesign top = matches.get(0);
                ra.addFlashAttribute("error", "Not registered: this looks " + Math.round(top.percent())
                        + "% like \"" + top.design().getTitle() + "\" by " + top.design().getWeaver().getName()
                        + ", registered on " + top.design().getRegisteredOn().toLocalDate() + ".");
            } else {
                String fileName = storage.save(image);
                Design design = new Design(title, fileName, fingerprint.hash(), fingerprint.embedding(),
                        fingerprint.model(), LocalDateTime.now(), currentWeaver.get());
                designRepository.save(design);
                ra.addFlashAttribute("message", "Design registered and date-stamped.");
            }
        } catch (IOException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/designs";
    }

    @PostMapping("/designs/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        Design design = designRepository.findById(id).orElseThrow();
        currentWeaver.mustOwn(design.getWeaver());

        List<Product> linkedProducts = productRepository.findByDesignId(id);
        for (Product product : linkedProducts) {
            product.setDesign(null);
        }
        productRepository.saveAll(linkedProducts);

        String motifFile = design.getMotifImage();
        designRepository.delete(design);
        storage.delete(motifFile);

        ra.addFlashAttribute("message", linkedProducts.isEmpty()
                ? "Design removed."
                : "Design removed and unlinked from " + linkedProducts.size() + " product(s).");
        return "redirect:/designs";
    }

    private void fillPage(Model model) {
        List<Design> designs = designRepository.findAllByOrderByRegisteredOnDesc();
        Map<Long, Integer> productCounts = new HashMap<>();
        for (Product product : productRepository.findAll()) {
            if (product.getDesign() != null) {
                productCounts.merge(product.getDesign().getId(), 1, Integer::sum);
            }
        }
        model.addAttribute("designs", designs);
        model.addAttribute("productCounts", productCounts);
        model.addAttribute("currentWeaverId", currentWeaver.get().getId());
    }
}
