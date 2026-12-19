package com.bunon.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.*;

/**
 * F12: a weaver's micro-loan. It starts as PENDING and an administrator approves (possibly a smaller amount)
 * or rejects it. Only an approved loan gets a repayment schedule and becomes ACTIVE.
 */
@Entity
public class LoanApplication {

    public static final String PENDING = "PENDING";
    public static final String ACTIVE = "ACTIVE";        // approved and being repaid
    public static final String REPAID = "REPAID";
    public static final String REJECTED = "REJECTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private Weaver weaver;

    private String purpose;
    private double amount;                 // the requested amount, replaced by the approved amount on approval
    private int termMonths;
    private double annualRate;
    private double totalPayable;
    private int scoreAtApproval;           // the weaver's credit score when the application was sent
    private String status = PENDING;
    private LocalDate appliedOn = LocalDate.now();

    // Review (empty on rows created before the admin step existed)
    private Double requestedAmount;
    private LocalDate approvedOn;
    private LocalDate reviewedOn;
    @Column(length = 300)
    private String reviewNote;
    @ManyToOne
    private User reviewedBy;

    @OneToMany(mappedBy = "loan", cascade = CascadeType.ALL)
    @OrderBy("installmentNo")
    private List<RepaymentInstallment> installments = new ArrayList<>();

    public LoanApplication() { }

    public LoanApplication(Weaver weaver, String purpose, double amount, int termMonths, double annualRate, int score) {
        this.weaver = weaver;
        this.purpose = purpose;
        this.amount = amount;
        this.requestedAmount = amount;
        this.termMonths = termMonths;
        this.annualRate = annualRate;
        this.scoreAtApproval = score;
        this.totalPayable = payableFor(amount);     // an estimate until the administrator decides
    }

    private double payableFor(double principal) {
        return Math.ceil(principal * (1 + annualRate / 100 * termMonths / 12));
    }

    /** Administrator approves (the amount may be lower than requested). The repayment schedule starts today. */
    public void approve(User admin, double approvedAmount, String note) {
        if (!PENDING.equals(status)) {
            throw new IllegalStateException("Only a pending application can be approved.");
        }
        this.amount = approvedAmount;
        this.totalPayable = payableFor(approvedAmount);
        this.approvedOn = LocalDate.now();
        this.reviewedOn = approvedOn;
        this.reviewedBy = admin;
        this.reviewNote = note;
        this.status = ACTIVE;
        createSchedule();
    }

    public void reject(User admin, String note) {
        if (!PENDING.equals(status)) {
            throw new IllegalStateException("Only a pending application can be rejected.");
        }
        this.reviewedOn = LocalDate.now();
        this.reviewedBy = admin;
        this.reviewNote = note;
        this.status = REJECTED;
    }

    private void createSchedule() {
        double each = Math.floor(totalPayable / termMonths);
        for (int i = 1; i <= termMonths; i++) {
            double due = i == termMonths ? totalPayable - each * (termMonths - 1) : each;
            installments.add(new RepaymentInstallment(this, i, approvedOn.plusMonths(i), due));
        }
    }

    public RepaymentInstallment getNextDue() {
        return installments.stream().filter(i -> !i.isPaid()).findFirst().orElse(null);
    }

    public void refreshStatus() {
        if (ACTIVE.equals(status) && getNextDue() == null) status = REPAID;
    }

    public String getOutstandingLabel() {
        return Fmt.taka(installments.stream().filter(i -> !i.isPaid()).mapToDouble(RepaymentInstallment::getAmount).sum());
    }

    public String getStatusLabel() {
        return switch (status) {
            case PENDING -> "Waiting for review";
            case ACTIVE -> "Approved";
            case REPAID -> "Repaid";
            case REJECTED -> "Rejected";
            default -> status;
        };
    }

    public double getRequestedAmount() { return requestedAmount != null ? requestedAmount : amount; }
    public String getRequestedLabel() { return Fmt.taka(getRequestedAmount()); }
    public String getAmountLabel() { return Fmt.taka(amount); }
    public String getTotalLabel() { return Fmt.taka(totalPayable); }

    /** A loan that blocks a new application: waiting for review or still being repaid. */
    public boolean isOpen() { return PENDING.equals(status) || ACTIVE.equals(status); }
    public boolean isPending() { return PENDING.equals(status); }
    public boolean isActive() { return ACTIVE.equals(status); }
    public boolean isRejected() { return REJECTED.equals(status); }
    public boolean isRepaid() { return REPAID.equals(status); }

    public Long getId() { return id; }
    public Weaver getWeaver() { return weaver; }
    public String getPurpose() { return purpose; }
    public double getAmount() { return amount; }
    public double getTotalPayable() { return totalPayable; }
    public int getTermMonths() { return termMonths; }
    public double getAnnualRate() { return annualRate; }
    public int getScoreAtApproval() { return scoreAtApproval; }
    public String getStatus() { return status; }
    public LocalDate getAppliedOn() { return appliedOn; }
    public LocalDate getApprovedOn() { return approvedOn; }
    public LocalDate getReviewedOn() { return reviewedOn; }
    public String getReviewNote() { return reviewNote; }
    public User getReviewedBy() { return reviewedBy; }
    public List<RepaymentInstallment> getInstallments() { return installments; }
}