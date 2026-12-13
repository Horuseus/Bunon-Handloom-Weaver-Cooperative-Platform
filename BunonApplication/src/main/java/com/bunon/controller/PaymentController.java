package com.bunon.controller;

import com.bunon.model.Order;
import com.bunon.model.User;
import com.bunon.repository.OrderRepository;
import com.bunon.repository.UserRepository;
import com.bunon.service.PaymentService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;

/**
 * F9: Lets customers view their staged payment plan and pay installments into escrow.
 */
@Controller
public class PaymentController {

    private final PaymentService paymentService;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    public PaymentController(PaymentService paymentService,
                             OrderRepository orderRepository,
                             UserRepository userRepository) {
        this.paymentService = paymentService;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
    }

    // View the full staged payment plan for an order (PaymentPlanPage)
    @GetMapping("/orders/{orderId}/payments")
    public String paymentPlan(@PathVariable Long orderId, Principal principal, Model model) {
        User customer = userRepository.findByEmail(principal.getName()).orElseThrow();
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Order not found."));

        if (!order.getCustomer().getId().equals(customer.getId())) {
            throw new IllegalArgumentException("You do not have access to this order.");
        }

        model.addAttribute("order", order);
        return "payment-plan";
    }

    // Customer pays one stage installment into escrow
    @PostMapping("/payments/{installmentId}/pay")
    public String payStage(@PathVariable Long installmentId,
                           @RequestParam(defaultValue = "plan") String redirectTo,
                           Principal principal,
                           RedirectAttributes redirectAttributes) {
        try {
            Long orderId = paymentService.payInstallment(installmentId, principal.getName());
            redirectAttributes.addFlashAttribute("message", "Stage payment received and held safely in escrow.");
            if ("order".equals(redirectTo)) {
                return "redirect:/orders/" + orderId;
            }
            return "redirect:/orders/" + orderId + "/payments";
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/orders";
        }
    }
}