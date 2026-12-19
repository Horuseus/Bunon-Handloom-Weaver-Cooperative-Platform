package com.bunon.controller;

import com.bunon.model.GroupBuyPledge;
import com.bunon.model.GroupBuyRequest;
import com.bunon.model.Weaver;
import com.bunon.repository.GroupBuyRequestRepository;
import com.bunon.repository.MaterialRepository;
import com.bunon.service.CurrentWeaverService;
import com.bunon.service.GroupBuyService;
import com.bunon.service.PriceTrackerService;
import com.bunon.service.PriceTrackerService.Trend;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** F11 - Raw Material Group Buying Requests (cooperative members only, see SecurityConfig). */
@Controller
public class GroupBuyController {

    public record RequestRow(GroupBuyRequest request, String savingLabel, GroupBuyPledge mine, boolean organizer) { }

    private final GroupBuyService groupBuyService;
    private final PriceTrackerService trackerService;
    private final GroupBuyRequestRepository requestRepository;
    private final MaterialRepository materialRepository;
    private final CurrentWeaverService currentWeaver;

    public GroupBuyController(GroupBuyService groupBuyService, PriceTrackerService trackerService,
                              GroupBuyRequestRepository requestRepository, MaterialRepository materialRepository,
                              CurrentWeaverService currentWeaver) {
        this.groupBuyService = groupBuyService;
        this.trackerService = trackerService;
        this.requestRepository = requestRepository;
        this.materialRepository = materialRepository;
        this.currentWeaver = currentWeaver;
    }

    @GetMapping("/group-buys")
    public String page(@RequestParam(required = false) Long materialId, Model model) {
        Weaver member = currentWeaver.get();
        Map<Long, Trend> trends = trackerService.trendsByMaterialId();

        List<RequestRow> openRows = new ArrayList<>();
        List<RequestRow> pastRows = new ArrayList<>();
        for (GroupBuyRequest request : requestRepository.findAllByOrderByCreatedOnDesc()) {
            (request.isOpen() ? openRows : pastRows).add(row(request, member, trends.get(request.getMaterial().getId())));
        }

        Double prefillPrice = null;
        if (materialId != null) {
            Trend trend = trends.get(materialId);
            if (trend != null && trend.latest() != null) {
                prefillPrice = trend.latest().getPricePerUnit();
            }
        }

        model.addAttribute("openRows", openRows);
        model.addAttribute("pastRows", pastRows);
        model.addAttribute("suggestions", trackerService.suggestionsFrom(trends));
        model.addAttribute("materials", materialRepository.findAllByOrderByNameAsc());
        model.addAttribute("prefillMaterialId", materialId);
        model.addAttribute("prefillPrice", prefillPrice);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("defaultDeadline", LocalDate.now().plusDays(7));
        return "group-buys";
    }

    @PostMapping("/group-buys")
    public String start(@RequestParam Long materialId, @RequestParam double targetQuantity,
                        @RequestParam double groupPrice, @RequestParam(required = false) String supplier,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate deadline,
                        @RequestParam(required = false) String note, RedirectAttributes ra) {
        try {
            groupBuyService.start(currentWeaver.get(), materialId, targetQuantity, groupPrice, supplier, deadline, note);
            ra.addFlashAttribute("message", "Group buy started. Other cooperative members can now pledge.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/group-buys?materialId=" + materialId;
        }
        return "redirect:/group-buys";
    }

    @PostMapping("/group-buys/{id}/pledge")
    public String pledge(@PathVariable Long id, @RequestParam double quantity, RedirectAttributes ra) {
        return handleAction(() -> groupBuyService.pledge(currentWeaver.get(), id, quantity),
                "Your pledge was saved.", ra);
    }

    @PostMapping("/group-buys/{id}/withdraw")
    public String withdraw(@PathVariable Long id, RedirectAttributes ra) {
        return handleAction(() -> groupBuyService.withdraw(currentWeaver.get(), id),
                "Your pledge was withdrawn.", ra);
    }

    @PostMapping("/group-buys/{id}/order")
    public String placeOrder(@PathVariable Long id, RedirectAttributes ra) {
        return handleAction(() -> groupBuyService.placeOrder(currentWeaver.get(), id),
                "Order placed. Members can now arrange payment and collection with you.", ra);
    }

    @PostMapping("/group-buys/{id}/cancel")
    public String cancel(@PathVariable Long id, RedirectAttributes ra) {
        return handleAction(() -> groupBuyService.cancel(currentWeaver.get(), id),
                "Group buy cancelled.", ra);
    }

    private String handleAction(Runnable action, String successMessage, RedirectAttributes ra) {
        try {
            action.run();
            ra.addFlashAttribute("message", successMessage);
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/group-buys";
    }

    private RequestRow row(GroupBuyRequest request, Weaver member, Trend trend) {
        String saving = null;
        if (trend != null && trend.latest() != null && trend.latest().getPricePerUnit() > request.getGroupPrice()) {
            double latest = trend.latest().getPricePerUnit();
            saving = String.format(Locale.ROOT, "Saves %.1f%% vs latest price", (latest - request.getGroupPrice()) / latest * 100);
        }
        return new RequestRow(request, saving, request.pledgeOf(member.getId()),
                request.getOrganizer().getId().equals(member.getId()));
    }
}
