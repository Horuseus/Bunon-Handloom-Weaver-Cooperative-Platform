package com.bunon.model;

import jakarta.persistence.*;

@Entity
public class CreditScore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne
    private Weaver weaver;

    private int score;
    private int completedOrders;
    private int totalOrders;
    private int onTimePayments;
    private int latePayments;

    public CreditScore() { }

    public CreditScore(Weaver weaver) { this.weaver = weaver; }

    public void recalculate(int completed, int total, int onTime, int late) {
        completedOrders = completed;
        totalOrders = total;
        onTimePayments = onTime;
        latePayments = late;
        int raw = 400 + Math.min(completed, 10) * 25 + (total == 0 ? 0 : completed * 100 / total)
                + Math.min(onTime, 10) * 10 - late * 30;
        score = Math.max(300, Math.min(850, raw));
    }

    public String getRating() {
        return score >= 700 ? "Excellent" : score >= 600 ? "Good" : score >= 500 ? "Fair" : "Starter";
    }

    public double getCreditLimit() {
        return score >= 700 ? 50000 : score >= 600 ? 30000 : score >= 500 ? 15000 : 5000;
    }

    public double getAnnualRate() {
        return score >= 700 ? 8 : score >= 600 ? 9 : score >= 500 ? 11 : 12;
    }

    public String getLimitLabel() { return Fmt.taka(getCreditLimit()); }
    public int getScore() { return score; }
    public int getCompletedOrders() { return completedOrders; }
    public int getTotalOrders() { return totalOrders; }
    public int getOnTimePayments() { return onTimePayments; }
    public int getLatePayments() { return latePayments; }
}
