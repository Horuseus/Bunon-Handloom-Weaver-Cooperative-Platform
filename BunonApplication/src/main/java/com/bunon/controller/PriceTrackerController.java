package com.bunon.controller;

import com.bunon.model.Material;
import com.bunon.model.MaterialPrice;
import com.bunon.model.Weaver;
import com.bunon.repository.GroupBuyRequestRepository;
import com.bunon.repository.MaterialPriceRepository;
import com.bunon.service.CurrentWeaverService;
import com.bunon.service.PriceTrackerService;
import com.bunon.service.PriceTrackerService.Trend;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** F13 - Raw Material Price Tracker (cooperative members only, see SecurityConfig). */
@Controller
public class PriceTrackerController {

    private final PriceTrackerService trackerService;
    private final MaterialPriceRepository priceRepository;
    private final GroupBuyRequestRepository requestRepository;
    private final CurrentWeaverService currentWeaver;

    public PriceTrackerController(PriceTrackerService trackerService, MaterialPriceRepository priceRepository,
                                  GroupBuyRequestRepository requestRepository, CurrentWeaverService currentWeaver) {
        this.trackerService = trackerService;
        this.priceRepository = priceRepository;
        this.requestRepository = requestRepository;
        this.currentWeaver = currentWeaver;
    }

    @GetMapping("/price-tracker")
    public String page(@RequestParam(required = false) Long materialId, Model model) {
        Weaver member = currentWeaver.get();
        Map<Long, Trend> trendsByMaterial = trackerService.trendsByMaterialId();
        List<Trend> trends = List.copyOf(trendsByMaterial.values());
        List<Material> materials = trends.stream().map(Trend::material).toList();

        Trend selectedTrend = materialId != null ? trendsByMaterial.get(materialId) : null;
        if (selectedTrend == null) {
            selectedTrend = trends.stream().filter(t -> t.latest() != null).findFirst().orElse(null);
        }

        if (selectedTrend != null) {
            Material selected = selectedTrend.material();
            List<MaterialPrice> history = priceRepository.findByMaterialIdOrderByRecordedOnDescIdDesc(selected.getId());
            model.addAttribute("selected", selected);
            model.addAttribute("trend", selectedTrend);
            model.addAttribute("history", history);
            model.addAttribute("bars", trackerService.buildBars(history));
            model.addAttribute("suggest", trackerService.suggestsGroupBuy(selectedTrend));
            model.addAttribute("hasActive", trackerService.hasActiveGroupBuy(selected.getId()));
        }

        model.addAttribute("selectedId", selectedTrend == null ? null : selectedTrend.material().getId());
        model.addAttribute("materials", materials);
        model.addAttribute("trends", trends);
        model.addAttribute("dropCount", trends.stream().filter(Trend::drop).count());
        model.addAttribute("openGroupBuys", requestRepository.countOpenGroupBuys());
        model.addAttribute("categories", Material.CATEGORY_LABELS);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("myId", member.getId());
        return "price-tracker";
    }

    @PostMapping("/price-tracker/materials")
    public String addMaterial(@RequestParam String name, @RequestParam String category,
                              @RequestParam String unit, RedirectAttributes ra) {
        try {
            Material material = trackerService.addMaterial(name, category, unit);
            ra.addFlashAttribute("message", "\"" + material.getName() + "\" added. Record its first price below.");
            return "redirect:/price-tracker?materialId=" + material.getId();
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/price-tracker";
        }
    }

    @PostMapping("/price-tracker/prices")
    public String record(@RequestParam Long materialId, @RequestParam double pricePerUnit,
                         @RequestParam(required = false) String supplier,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate recordedOn,
                         RedirectAttributes ra) {
        try {
            trackerService.recordPrice(currentWeaver.get(), materialId, pricePerUnit, supplier, recordedOn);
            ra.addFlashAttribute("message", "Price recorded.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/price-tracker?materialId=" + materialId;
    }

    @PostMapping("/price-tracker/prices/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        try {
            Long materialId = trackerService.deletePrice(currentWeaver.get(), id);
            ra.addFlashAttribute("message", "Price removed.");
            return "redirect:/price-tracker?materialId=" + materialId;
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/price-tracker";
        }
    }
}
