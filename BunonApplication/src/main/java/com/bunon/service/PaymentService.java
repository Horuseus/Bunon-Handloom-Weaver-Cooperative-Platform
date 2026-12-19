package com.bunon.service;

import com.bunon.model.*;
import com.bunon.repository.OrderRepository;
import com.bunon.repository.PaymentInstallmentRepository;
import com.bunon.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * F9: Handles creating staged payment plans, holding customer stage payments in escrow,
 * and releasing funds to weavers as milestones are completed.
 */
@Service
public class PaymentService {

    private final PaymentInstallmentRepository installmentRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    public PaymentService(PaymentInstallmentRepository installmentRepository,
                          OrderRepository orderRepository,
                          UserRepository userRepository) {
        this.installmentRepository = installmentRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
    }

    /**
     * Called right after sub.createMilestones() during checkout (or on-demand for older orders).
     * Splits the SubOrder total (items + shipping) into 4 equal installments.
     */
    @Transactional
    public void createPlanForSubOrder(SubOrder sub) {
        List<Milestone> milestones = sub.getMilestones();
        if (milestones.isEmpty()) {
            return;
        }

        double totalToPay = Fmt.round2(sub.getSubtotal() + sub.getShippingFee());
        int count = milestones.size();
        double baseAmount = Fmt.round2(totalToPay / count);
        double allocated = 0.0;

        for (int i = 0; i < count; i++) {
            Milestone m = milestones.get(i);
            // Avoid duplicates if already created
            if (installmentRepository.findByMilestoneId(m.getId()).isPresent()) {
                continue;
            }

            // Put any rounding remainder on the final stage so the 4 parts sum up to the exact total
            double partAmount = (i == count - 1)
                    ? Fmt.round2(totalToPay - allocated)
                    : baseAmount;
            allocated = Fmt.round2(allocated + partAmount);

            // Stage 1 starts as DUE so the customer can fund it immediately; stages 2-4 are UPCOMING
            String initialStatus = (i == 0) ? PaymentInstallment.DUE : PaymentInstallment.UPCOMING;

            // If this is a historical/seeded order where the milestone is already COMPLETED, mark it RELEASED
            if (Milestone.COMPLETED.equals(m.getStatus())) {
                PaymentInstallment doneInst = new PaymentInstallment(m, partAmount, PaymentInstallment.RELEASED);
                doneInst.release();
                installmentRepository.save(doneInst);
            } else {
                installmentRepository.save(new PaymentInstallment(m, partAmount, initialStatus));
            }
        }
    }

    /**
     * Loads all installments for a SubOrder (and auto-generates them if an older seeded order didn't have them yet).
     */
    @Transactional
    public List<PaymentInstallment> getInstallmentsForSubOrder(SubOrder sub) {
        List<PaymentInstallment> list = installmentRepository
                .findByMilestoneSubOrderIdOrderByMilestoneStepOrderAsc(sub.getId());
        if (list.isEmpty() && !sub.getMilestones().isEmpty()) {
            createPlanForSubOrder(sub);
            list = installmentRepository.findByMilestoneSubOrderIdOrderByMilestoneStepOrderAsc(sub.getId());
        }
        return list;
    }

    /**
     * Customer action: Pays a DUE installment so the platform holds it in escrow.
     * If the weaver already finished that stage before payment, it is released immediately.
     */
    @Transactional
    public Long payInstallment(Long installmentId, String customerEmail) {
        User customer = userRepository.findByEmail(customerEmail).orElseThrow();
        PaymentInstallment inst = installmentRepository.findById(installmentId)
                .orElseThrow(() -> new IllegalArgumentException("Payment stage not found."));

        Order order = inst.getMilestone().getSubOrder().getOrder();
        if (order == null || !order.getCustomer().getId().equals(customer.getId())) {
            throw new IllegalArgumentException("You do not have access to this payment.");
        }

        if (PaymentInstallment.HELD.equals(inst.getStatus()) || PaymentInstallment.RELEASED.equals(inst.getStatus())) {
            throw new IllegalArgumentException("This stage has already been paid.");
        }
        if (PaymentInstallment.UPCOMING.equals(inst.getStatus())) {
            throw new IllegalArgumentException("Please pay the earlier production stage first.");
        }

        // If the milestone was already completed by the weaver, release directly; otherwise hold in escrow
        if (Milestone.COMPLETED.equals(inst.getMilestone().getStatus())) {
            inst.release();
        } else {
            inst.hold();
        }
        installmentRepository.save(inst);
        return order.getId();
    }

    /**
     * Weaver hook (called by MilestoneService when a stage is marked COMPLETED):
     * Releases any HELD installment for that milestone and marks the next stage's installment as DUE.
     */
    @Transactional
    public void onMilestoneCompleted(Milestone completedMilestone) {
        SubOrder sub = completedMilestone.getSubOrder();
        List<PaymentInstallment> plan = getInstallmentsForSubOrder(sub);

        for (int i = 0; i < plan.size(); i++) {
            PaymentInstallment current = plan.get(i);
            if (current.getMilestone().getId().equals(completedMilestone.getId())) {
                // Release held funds to the weaver
                if (PaymentInstallment.HELD.equals(current.getStatus())) {
                    current.release();
                    installmentRepository.save(current);
                }
                // Unlock the next stage's installment for the customer to pay
                if (i + 1 < plan.size()) {
                    PaymentInstallment next = plan.get(i + 1);
                    if (PaymentInstallment.UPCOMING.equals(next.getStatus())) {
                        next.setStatus(PaymentInstallment.DUE);
                        installmentRepository.save(next);
                    }
                }
                break;
            }
        }
    }

        /** F18 */
    @Transactional
    public boolean isFullyPaid(SubOrder sub) {
        for (PaymentInstallment inst : getInstallmentsForSubOrder(sub)) {
            if (!PaymentInstallment.HELD.equals(inst.getStatus()) && !PaymentInstallment.RELEASED.equals(inst.getStatus())) {
                return false;
            }
        }
        return true;
    }

    // --- Helper totals used by Thymeleaf templates ---
    public double sumByStatus(List<PaymentInstallment> list, String status) {
        double sum = 0.0;
        for (PaymentInstallment inst : list) {
            if (status.equals(inst.getStatus())) {
                sum += inst.getAmount();
            }
        }
        return Fmt.round2(sum);
    }
}