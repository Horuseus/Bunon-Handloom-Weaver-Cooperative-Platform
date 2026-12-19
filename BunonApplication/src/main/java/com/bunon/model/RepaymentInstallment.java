package com.bunon.model;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
public class RepaymentInstallment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private LoanApplication loan;

    private int installmentNo;
    private LocalDate dueDate;
    private double amount;
    private LocalDate paidOn;

    public RepaymentInstallment() { }

    public RepaymentInstallment(LoanApplication loan, int installmentNo, LocalDate dueDate, double amount) {
        this.loan = loan;
        this.installmentNo = installmentNo;
        this.dueDate = dueDate;
        this.amount = amount;
    }

    public void markPaid() { paidOn = LocalDate.now(); }
    public boolean isPaid() { return paidOn != null; }
    public boolean isLate() { return (isPaid() ? paidOn : LocalDate.now()).isAfter(dueDate); }
    public String getAmountLabel() { return Fmt.taka(amount); }
    public Long getId() { return id; }
    public LoanApplication getLoan() { return loan; }
    public int getInstallmentNo() { return installmentNo; }
    public LocalDate getDueDate() { return dueDate; }
    public double getAmount() { return amount; }
    public LocalDate getPaidOn() { return paidOn; }
}
