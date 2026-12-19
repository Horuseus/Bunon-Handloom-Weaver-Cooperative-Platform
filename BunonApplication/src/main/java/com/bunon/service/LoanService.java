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
    private final UserRepository users;

    public LoanService(LoanApplicationRepository loans, CreditScoreRepository scores, SubOrderRepository subOrders,
                    UserRepository users) {
        this.loans = loans;
        this.scores = scores;
        this.subOrders = subOrders;
        this.users = users;
    }

    public List<LoanApplication> history(Weaver weaver) {
        return loans.findByWeaverIdOrderByIdDesc(weaver.getId());
    }

    public CreditScore evaluate(Weaver weaver) {
        List<SubOrder> orders = subOrders.findByWeaverIdOrderByIdDesc(weaver.getId()).stream()
                .filter(s -> s.getOrder() != null).toList();
                // F18 link
        int completed = (int) orders.stream().filter(s -> SubOrder.DELIVERED.equals(s.getCustomerStatus())).count();
        List<RepaymentInstallment> parts = history(weaver).stream().flatMap(l -> l.getInstallments().stream()).toList();
        int onTime = (int) parts.stream().filter(i -> i.isPaid() && !i.isLate()).count();
        int late = (int) parts.stream().filter(RepaymentInstallment::isLate).count();

        CreditScore score = scores.findByWeaverId(weaver.getId()).orElseGet(() -> new CreditScore(weaver));
        score.recalculate(completed, orders.size(), onTime, late);
        return scores.save(score);
    }

    public LoanApplication apply(Weaver weaver, String purpose, int amount, int months) {
        CreditScore score = evaluate(weaver);
                if (history(weaver).stream().anyMatch(LoanApplication::isOpen))
            throw new IllegalArgumentException("You already have a loan that is waiting for review or still being repaid.");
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
        if (!loan.isActive()) throw new IllegalArgumentException("Only an approved loan can be repaid.");
        RepaymentInstallment next = loan.getNextDue();
        if (next == null) throw new IllegalArgumentException("This loan is already repaid.");
        next.markPaid();
        loan.refreshStatus();
        evaluate(weaver);
    }

        // ---------------- Administrator review (F12) ----------------

    public List<LoanApplication> pending() {
        return loans.findByStatusOrderByIdAsc(LoanApplication.PENDING);
    }

    public List<LoanApplication> reviewed() {
        return loans.findByStatusNotOrderByIdDesc(LoanApplication.PENDING);
    }

    public long pendingCount() {
        return loans.countByStatus(LoanApplication.PENDING);
    }

    public LoanApplication find(Long id) {
        return loans.findById(id).orElseThrow(() -> new IllegalArgumentException("We could not find that loan application."));
    }

    /** Approves the loan. A blank amount means "approve what was asked"; a lower amount is allowed, a higher one is not. */
    public void approve(Long id, Integer approvedAmount, String note, String adminEmail) {
        LoanApplication loan = find(id);
        if (!loan.isPending()) throw new IllegalArgumentException("This application has already been reviewed.");
        int amount = approvedAmount == null ? (int) loan.getRequestedAmount() : approvedAmount;
        if (amount < MIN_AMOUNT || amount > loan.getRequestedAmount())
            throw new IllegalArgumentException("The approved amount must be between " + Fmt.taka(MIN_AMOUNT)
                    + " and the requested " + loan.getRequestedLabel() + ".");
        String text = note == null ? "" : note.trim();
        if (text.length() > 300) throw new IllegalArgumentException("Please keep the note under 300 characters.");
        User admin = users.findByEmail(adminEmail).orElseThrow();
        loan.approve(admin, amount, text.isEmpty() ? null : text);
        loans.save(loan);
    }

    public void reject(Long id, String note, String adminEmail) {
        LoanApplication loan = find(id);
        if (!loan.isPending()) throw new IllegalArgumentException("This application has already been reviewed.");
        String text = note == null ? "" : note.trim();
        if (text.length() < 10 || text.length() > 300)
            throw new IllegalArgumentException("Please tell the weaver why (10 to 300 characters).");
        User admin = users.findByEmail(adminEmail).orElseThrow();
        loan.reject(admin, text);
        loans.save(loan);
    }


}
