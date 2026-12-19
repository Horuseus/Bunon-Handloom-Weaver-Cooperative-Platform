package com.bunon.controller;

import com.bunon.model.*;
import com.bunon.service.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class LoanController {

    private final LoanService loanService;
    private final CurrentWeaverService currentWeaver;

    public LoanController(LoanService loanService, CurrentWeaverService currentWeaver) {
        this.loanService = loanService;
        this.currentWeaver = currentWeaver;
    }

    @GetMapping("/loans")
    public String page(Model model) {
        Weaver weaver = currentWeaver.get();
        model.addAttribute("credit", loanService.evaluate(weaver));
        model.addAttribute("loans", loanService.history(weaver));
        model.addAttribute("terms", LoanService.TERMS);
        model.addAttribute("minAmount", LoanService.MIN_AMOUNT);
        return "loans";
    }

    @PostMapping("/loans")
    public String apply(@RequestParam String purpose, @RequestParam int amount, @RequestParam int months,
                        RedirectAttributes redirect) {
        try {
            LoanApplication loan = loanService.apply(currentWeaver.get(), purpose, amount, months);
            redirect.addFlashAttribute("message", "Your application for " + loan.getRequestedLabel()
                    + " was sent. An administrator will review it and the result will appear below.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/loans";
    }

    @PostMapping("/loans/{id}/pay")
    public String pay(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            loanService.payNext(id, currentWeaver.get());
            redirect.addFlashAttribute("message", "Installment recorded as paid.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/loans";
    }
}
