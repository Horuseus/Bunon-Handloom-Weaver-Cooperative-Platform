package com.bunon.controller;

import com.bunon.model.Loom;
import com.bunon.model.YieldEstimate;
import com.bunon.repository.LoomRepository;
import com.bunon.service.CurrentWeaverService;
import com.bunon.service.YieldService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/**
 * F15: Production Yield Estimator per Loom.
 * Lets weavers calculate expected cloth output and yarn wastage for each of their looms.
 */
@Controller
public class YieldController {

    private final YieldService yieldService;
    private final LoomRepository loomRepository;
    private final CurrentWeaverService currentWeaver;

    public YieldController(YieldService yieldService,
                           LoomRepository loomRepository,
                           CurrentWeaverService currentWeaver) {
        this.yieldService = yieldService;
        this.loomRepository = loomRepository;
        this.currentWeaver = currentWeaver;
    }

    @GetMapping("/yield")
    public String page(Model model) {
        List<Loom> looms = loomRepository.findByWeaverId(currentWeaver.get().getId());
        List<YieldEstimate> estimates = yieldService.getMyEstimates();

        model.addAttribute("looms", looms);
        model.addAttribute("estimates", estimates);
        model.addAttribute("totalYarn", yieldService.totalYarnInput(estimates));
        model.addAttribute("totalOutput", yieldService.totalExpectedOutput(estimates));
        model.addAttribute("avgWastage", yieldService.averageWastagePercent(estimates));
        return "yield-estimator";
    }

    @PostMapping("/yield/estimate")
    public String calculate(@RequestParam Long loomId,
                            @RequestParam String yarnType,
                            @RequestParam double yarnInput,
                            @RequestParam(required = false) Double wastagePercent,
                            RedirectAttributes ra) {
        try {
            YieldEstimate saved = yieldService.createEstimate(loomId, yarnType, yarnInput, wastagePercent);
            ra.addFlashAttribute("message",
                    "Yield estimated: " + saved.getExpectedOutput() + " m cloth (~"
                            + saved.getEstimatedPieces() + " pieces), "
                            + saved.getWastageKg() + " kg wastage.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/yield";
    }

    @PostMapping("/yield/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes ra) {
        try {
            yieldService.deleteEstimate(id);
            ra.addFlashAttribute("message", "Estimate removed.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/yield";
    }
}