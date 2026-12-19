package com.bunon.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** F12 - a loan waits for the administrator; only an approved loan gets a repayment schedule. */
class LoanApplicationTest {

    private LoanApplication apply(double amount, int months) {
        return new LoanApplication(null, "Yarn and dyes", amount, months, 10, 600);
    }

    @Test
    void newApplicationIsPendingAndHasNoSchedule() {
        LoanApplication loan = apply(6000, 6);
        assertTrue(loan.isPending());
        assertTrue(loan.isOpen());
        assertTrue(loan.getInstallments().isEmpty());
    }

    @Test
    void approvalCreatesTheScheduleThatAddsUpToTheTotal() {
        LoanApplication loan = apply(6000, 6);
        loan.approve(null, 6000, "ok");
        assertTrue(loan.isActive());
        assertEquals(6, loan.getInstallments().size());
        double sum = loan.getInstallments().stream().mapToDouble(RepaymentInstallment::getAmount).sum();
        assertEquals(loan.getTotalPayable(), sum, 0.001);
    }

    @Test
    void approvingALowerAmountRecalculatesTheTotal() {
        LoanApplication loan = apply(6000, 6);
        double estimate = loan.getTotalPayable();
        loan.approve(null, 3000, null);
        assertEquals(3000, loan.getAmount(), 0.001);
        assertEquals(6000, loan.getRequestedAmount(), 0.001);
        assertTrue(loan.getTotalPayable() < estimate);
    }

    @Test
    void rejectedLoanHasNoScheduleAndCannotBeApproved() {
        LoanApplication loan = apply(6000, 6);
        loan.reject(null, "Please finish your open orders first.");
        assertTrue(loan.isRejected());
        assertFalse(loan.isOpen());
        assertTrue(loan.getInstallments().isEmpty());
        assertThrows(IllegalStateException.class, () -> loan.approve(null, 3000, null));
    }

    @Test
    void loanIsRepaidWhenTheLastInstallmentIsPaid() {
        LoanApplication loan = apply(3000, 3);
        loan.approve(null, 3000, null);
        loan.getInstallments().forEach(RepaymentInstallment::markPaid);
        loan.refreshStatus();
        assertTrue(loan.isRepaid());
    }
}