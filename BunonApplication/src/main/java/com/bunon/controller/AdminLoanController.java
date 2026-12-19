package com.bunon.controller;

import com.bunon.model.LoanApplication;
import com.bunon.service.LoanService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** F12 (admin side): administrators review micro-loan applications. Everything under /admin/** is ADMIN only. */
@Controller
public class AdminLoanController {

    private final LoanService loanService;

    public AdminLoanController(LoanService loanService) {
        this.loanService = loanService;
    }

    @GetMapping("/admin/loans")
    public String queue(Model model) {
        model.addAttribute("pending", loanService.pending());
        model.addAttribute("reviewed", loanService.reviewed());
        return "admin-loans";
    }

    @GetMapping("/admin/loans/{id}")
    public String detail(@PathVariable Long id, Model model, RedirectAttributes ra) {
        try {
            LoanApplication loan = loanService.find(id);
            model.addAttribute("loan", loan);
            model.addAttribute("credit", loanService.evaluate(loan.getWeaver()));
            model.addAttribute("history", loanService.history(loan.getWeaver()));
            return "admin-loan-detail";
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/loans";
        }
    }

    @PostMapping("/admin/loans/{id}/approve")
    public String approve(@PathVariable Long id, @RequestParam(required = false) Integer amount,
                          @RequestParam(required = false) String note, Authentication auth, RedirectAttributes ra) {
        try {
            loanService.approve(id, amount, note, auth.getName());
            ra.addFlashAttribute("message", "Loan approved. The repayment schedule has been created.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/loans/" + id;
    }

    @PostMapping("/admin/loans/{id}/reject")
    public String reject(@PathVariable Long id, @RequestParam String note, Authentication auth, RedirectAttributes ra) {
        try {
            loanService.reject(id, note, auth.getName());
            ra.addFlashAttribute("message", "Application rejected.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/loans/" + id;
    }
}