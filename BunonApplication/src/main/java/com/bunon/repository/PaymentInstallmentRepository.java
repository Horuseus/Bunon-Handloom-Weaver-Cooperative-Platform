package com.bunon.repository;

import com.bunon.model.PaymentInstallment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentInstallmentRepository extends JpaRepository<PaymentInstallment, Long> {

    // Finds the installment belonging to one specific Milestone
    Optional<PaymentInstallment> findByMilestoneId(Long milestoneId);

    // Finds all 4 installments for a SubOrder, sorted by Milestone step (1 to 4)
    List<PaymentInstallment> findByMilestoneSubOrderIdOrderByMilestoneStepOrderAsc(Long subOrderId);
}