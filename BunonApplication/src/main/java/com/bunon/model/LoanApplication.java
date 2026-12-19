package com.bunon.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.*;

@Entity
public class LoanApplication {

    public static final String ACTIVE = "ACTIVE";
    public static final String REPAID = "REPAID";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private Weaver weaver;

    private String purpose;
    private double amount;
    private int termMonths;
    private double annualRate;
    private double totalPayable;
    private int scoreAtApproval;
    private String status = ACTIVE;
    private LocalDate appliedOn = LocalDate.now();

    @OneToMany(mappedBy = "loan", cascade = CascadeType.ALL)
    @OrderBy("installmentNo")
    private List<RepaymentInstallment> installments = new ArrayList<>();

    public LoanApplication() { }

    public LoanApplication(Weaver weaver, String purpose, double amount, int termMonths, double annualRate, int score) {
        this.weaver = weaver;
        this.purpose = purpose;
        this.amount = amount;
        this.termMonths = termMonths;
        this.annualRate = annualRate;
        this.scoreAtApproval = score;
        this.totalPayable = Math.ceil(amount * (1 + annualRate / 100 * termMonths / 12));
        createSchedule();
    }

    private void createSchedule() {
        double each = Math.floor(totalPayable / termMonths);
        for (int i = 1; i <= termMonths; i++) {
            double due = i == termMonths ? totalPayable - each * (termMonths - 1) : each;
            installments.add(new RepaymentInstallment(this, i, appliedOn.plusMonths(i), due));
        }
    }

    public RepaymentInstallment getNextDue() {
        return installments.stream().filter(i -> !i.isPaid()).findFirst().orElse(null);
    }

    public void refreshStatus() {
        if (getNextDue() == null) status = REPAID;
    }

    public String getOutstandingLabel() {
        return Fmt.taka(installments.stream().filter(i -> !i.isPaid()).mapToDouble(RepaymentInstallment::getAmount).sum());
    }

    public String getAmountLabel() { return Fmt.taka(amount); }
    public String getTotalLabel() { return Fmt.taka(totalPayable); }
    public boolean isActive() { return ACTIVE.equals(status); }
    public Long getId() { return id; }
    public Weaver getWeaver() { return weaver; }
    public String getPurpose() { return purpose; }
    public int getTermMonths() { return termMonths; }
    public double getAnnualRate() { return annualRate; }
    public int getScoreAtApproval() { return scoreAtApproval; }
    public LocalDate getAppliedOn() { return appliedOn; }
    public List<RepaymentInstallment> getInstallments() { return installments; }
}
