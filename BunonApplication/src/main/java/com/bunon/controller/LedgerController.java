package com.bunon.controller;

import com.bunon.model.Fmt;
import com.bunon.model.LedgerEntry;
import com.bunon.model.RevenueDistribution;
import com.bunon.model.Weaver;
import com.bunon.repository.LedgerEntryRepository;
import com.bunon.repository.RevenueDistributionRepository;
import com.bunon.service.CurrentWeaverService;
import com.bunon.service.LedgerService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** F14 - Cooperative Revenue Sharing Ledger (cooperative members only, see SecurityConfig). */
@Controller
public class LedgerController {

    public static final List<String> CATEGORY_HINTS = List.of("Product sales", "Bulk order", "Raw materials",
            "Group buy payment", "Transport", "Workshop rent", "Equipment", "Wages", "Membership fee", "Other");

    public record EntryRow(LedgerEntry entry, boolean canDelete) { }

    private final LedgerService ledgerService;
    private final LedgerEntryRepository entryRepository;
    private final RevenueDistributionRepository distributionRepository;
    private final CurrentWeaverService currentWeaver;

    public LedgerController(LedgerService ledgerService, LedgerEntryRepository entryRepository,
                            RevenueDistributionRepository distributionRepository, CurrentWeaverService currentWeaver) {
        this.ledgerService = ledgerService;
        this.entryRepository = entryRepository;
        this.distributionRepository = distributionRepository;
        this.currentWeaver = currentWeaver;
    }

    @GetMapping("/ledger")
    public String page(Model model) {
        Weaver member = currentWeaver.get();
        List<Weaver> members = ledgerService.members();
        List<LedgerEntry> entries = entryRepository.findAllByOrderByEntryDateDescIdDesc();
        List<RevenueDistribution> distributions = distributionRepository.findAllByOrderByCreatedOnDescIdDesc();
        Map<Long, BigDecimal> receivedByMember = ledgerService.receivedByMember(distributions);

        List<EntryRow> rows = entries.stream()
                .map(e -> new EntryRow(e, !e.isSettled() && e.getRecordedBy().getId().equals(member.getId())))
                .toList();

        model.addAttribute("summary", ledgerService.summary(entries, distributions));
        model.addAttribute("stakes", ledgerService.stakes(members, entries, distributions));
        model.addAttribute("members", members);
        model.addAttribute("rows", rows);
        model.addAttribute("distributions", distributions);
        model.addAttribute("myReceivedLabel", Fmt.taka(receivedByMember.getOrDefault(member.getId(), BigDecimal.ZERO)));
        model.addAttribute("member", member);
        model.addAttribute("typeLabels", LedgerEntry.TYPE_LABELS);
        model.addAttribute("methodLabels", RevenueDistribution.METHOD_LABELS);
        model.addAttribute("categories", CATEGORY_HINTS);
        model.addAttribute("maxReserve", LedgerService.MAX_RESERVE_PERCENT);
        model.addAttribute("today", LocalDate.now());
        return "ledger";
    }

    @PostMapping("/ledger/entries")
    public String addEntry(@RequestParam String type, @RequestParam String category,
                           @RequestParam(required = false) String description, @RequestParam String amount,
                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate entryDate,
                           @RequestParam(required = false) Long memberId, RedirectAttributes redirect) {
        try {
            LedgerEntry entry = ledgerService.record(type, category, description, ledgerService.parseAmount(amount),
                    entryDate, memberId, currentWeaver.get());
            redirect.addFlashAttribute("message", entry.getTypeLabel() + " of " + Fmt.taka(entry.getAmount())
                    + " recorded.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/ledger";
    }

    @PostMapping("/ledger/entries/{id}/delete")
    public String deleteEntry(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            ledgerService.delete(id, currentWeaver.get());
            redirect.addFlashAttribute("message", "Entry removed.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/ledger";
    }

    @PostMapping("/ledger/distributions")
    public String distribute(@RequestParam int reservePercent, @RequestParam String method,
                             @RequestParam(required = false) String note, RedirectAttributes redirect) {
        try {
            RevenueDistribution d = ledgerService.distribute(reservePercent, method, note, currentWeaver.get());
            redirect.addFlashAttribute("message", "Shared " + d.getDistributedLabel() + " between "
                    + d.getShares().size() + " members; " + d.getReserveLabel() + " kept in the fund.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/ledger";
    }
}
