package com.bunon.service;

import com.bunon.model.*;
import com.bunon.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@Transactional
public class LoanService {

    public static final List<Integer> TERMS = List.of(3, 6, 12);
    public static final int MIN_AMOUNT = 1000;

    private final LoanApplicationRepository loans;
    private final CreditScoreRepository scores;
    private final SubOrderRepository subOrders;

    public LoanService(LoanApplicationRepository loans, CreditScoreRepository scores, SubOrderRepository subOrders) {
        this.loans = loans;
        this.scores = scores;
        this.subOrders = subOrders;
    }

    public List<LoanApplication> history(Weaver weaver) {
        return loans.findByWeaverIdOrderByIdDesc(weaver.getId());
    }

    public CreditScore evaluate(Weaver weaver) {
        List<SubOrder> orders = subOrders.findByWeaverIdOrderByIdDesc(weaver.getId()).stream()
                .filter(s -> s.getOrder() != null).toList();
        int completed = (int) orders.stream().filter(s -> SubOrder.COMPLETED.equals(s.getStatus())).count();
        List<RepaymentInstallment> parts = history(weaver).stream().flatMap(l -> l.getInstallments().stream()).toList();
        int onTime = (int) parts.stream().filter(i -> i.isPaid() && !i.isLate()).count();
        int late = (int) parts.stream().filter(RepaymentInstallment::isLate).count();

        CreditScore score = scores.findByWeaverId(weaver.getId()).orElseGet(() -> new CreditScore(weaver));
        score.recalculate(completed, orders.size(), onTime, late);
        return scores.save(score);
    }

    public LoanApplication apply(Weaver weaver, String purpose, int amount, int months) {
        CreditScore score = evaluate(weaver);
        if (history(weaver).stream().anyMatch(LoanApplication::isActive))
            throw new IllegalArgumentException("Please repay your current loan before applying again.");
        if (purpose == null || purpose.isBlank() || purpose.length() > 200)
            throw new IllegalArgumentException("Write the purpose of the loan (up to 200 characters).");
        if (!TERMS.contains(months))
            throw new IllegalArgumentException("Choose 3, 6 or 12 months.");
        if (amount < MIN_AMOUNT || amount > score.getCreditLimit())
            throw new IllegalArgumentException("Amount must be between " + Fmt.taka(MIN_AMOUNT) + " and " + score.getLimitLabel() + ".");
        return loans.save(new LoanApplication(weaver, purpose.trim(), amount, months, score.getAnnualRate(), score.getScore()));
    }

    public void payNext(Long loanId, Weaver weaver) {
        LoanApplication loan = loans.findById(loanId)
                .filter(l -> l.getWeaver().getId().equals(weaver.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Loan not found."));
        RepaymentInstallment next = loan.getNextDue();
        if (next == null) throw new IllegalArgumentException("This loan is already repaid.");
        next.markPaid();
        loan.refreshStatus();
        evaluate(weaver);
    }
}
