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

    @Transactional
    public void createPlanForSubOrder(SubOrder sub) {
        List<Milestone> milestones = sub.getMilestones();
        if (milestones.isEmpty()) {
            return;
        }

        double totalToPay = Fmt.round2(sub.getSubtotal() + sub.getShippingFee() + sub.getCustomsFee());
        int count = milestones.size();
        double baseAmount = Fmt.round2(totalToPay / count);
        double allocated = 0.0;

        for (int i = 0; i < count; i++) {
            Milestone m = milestones.get(i);
            if (installmentRepository.findByMilestoneId(m.getId()).isPresent()) {
                continue;
            }

            double partAmount = (i == count - 1)
                    ? Fmt.round2(totalToPay - allocated)
                    : baseAmount;
            allocated = Fmt.round2(allocated + partAmount);

            String initialStatus = (i == 0) ? PaymentInstallment.DUE : PaymentInstallment.UPCOMING;

            if (Milestone.COMPLETED.equals(m.getStatus())) {
                PaymentInstallment doneInst = new PaymentInstallment(m, partAmount, PaymentInstallment.RELEASED);
                doneInst.release();
                installmentRepository.save(doneInst);
            } else {
                installmentRepository.save(new PaymentInstallment(m, partAmount, initialStatus));
            }
        }
    }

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

        if (Milestone.COMPLETED.equals(inst.getMilestone().getStatus())) {
            inst.release();
        } else {
            inst.hold();
        }
        installmentRepository.save(inst);
        return order.getId();
    }

    @Transactional
    public void onMilestoneCompleted(Milestone completedMilestone) {
        SubOrder sub = completedMilestone.getSubOrder();
        List<PaymentInstallment> plan = getInstallmentsForSubOrder(sub);

        for (int i = 0; i < plan.size(); i++) {
            PaymentInstallment current = plan.get(i);
            if (current.getMilestone().getId().equals(completedMilestone.getId())) {
                if (PaymentInstallment.HELD.equals(current.getStatus())) {
                    current.release();
                    installmentRepository.save(current);
                }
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

    @Transactional
    public boolean isFullyPaid(SubOrder sub) {
        for (PaymentInstallment inst : getInstallmentsForSubOrder(sub)) {
            if (!PaymentInstallment.HELD.equals(inst.getStatus()) && !PaymentInstallment.RELEASED.equals(inst.getStatus())) {
                return false;
            }
        }
        return true;
    }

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
