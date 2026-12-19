package com.bunon.service;

import com.bunon.model.*;
import com.bunon.repository.LedgerEntryRepository;
import com.bunon.repository.RevenueDistributionRepository;
import com.bunon.repository.WeaverRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/** F14 - the cooperative's money book: recording entries and sharing the surplus between members. */
@Service
public class LedgerService {

    public static final int MAX_RESERVE_PERCENT = 50;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999.99");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public record Summary(BigDecimal income, BigDecimal expenses, BigDecimal contributions, BigDecimal distributed,
                          BigDecimal fundBalance, BigDecimal openIncome, BigDecimal openExpenses,
                          BigDecimal openSurplus, int openEntries) {
        public String fundLabel() { return Fmt.taka(fundBalance); }
        public String openIncomeLabel() { return Fmt.taka(openIncome); }
        public String openExpensesLabel() { return Fmt.taka(openExpenses); }
        public String surplusLabel() { return Fmt.taka(openSurplus); }
        public boolean canShare() { return openSurplus.signum() > 0; }
    }

    public record Stake(Weaver member, BigDecimal contributed, String percentLabel, BigDecimal received) {
        public String contributedLabel() { return Fmt.taka(contributed); }
        public String receivedLabel() { return Fmt.taka(received); }
    }

    private final LedgerEntryRepository entryRepository;
    private final RevenueDistributionRepository distributionRepository;
    private final WeaverRepository weaverRepository;

    public LedgerService(LedgerEntryRepository entryRepository, RevenueDistributionRepository distributionRepository,
                         WeaverRepository weaverRepository) {
        this.entryRepository = entryRepository;
        this.distributionRepository = distributionRepository;
        this.weaverRepository = weaverRepository;
    }

    public List<Weaver> members() {
        return weaverRepository.findByUserRoleOrderByNameAsc(Role.COOPERATIVE_MEMBER);
    }

    public BigDecimal parseAmount(String text) {
        BigDecimal amount;
        try {
            amount = new BigDecimal(text == null ? "" : text.trim().replace(",", ""));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Enter the amount as a number, for example 2500 or 2500.50.");
        }
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("The amount must be more than zero.");
        }
        if (amount.scale() > 2) {
            throw new IllegalArgumentException("Use at most two decimal places for the amount.");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new IllegalArgumentException("That amount is too large to record.");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    @Transactional
    public LedgerEntry record(String type, String category, String description, BigDecimal amount, LocalDate date,
                              Long memberId, Weaver recordedBy) {
        if (type == null || !LedgerEntry.TYPE_LABELS.containsKey(type)) {
            throw new IllegalArgumentException("Choose whether this is income, an expense or a member contribution.");
        }
        String cleanCategory = category == null ? "" : category.trim();
        if (cleanCategory.isEmpty() || cleanCategory.length() > 60) {
            throw new IllegalArgumentException("Give the entry a category of up to 60 characters.");
        }
        String cleanDescription = description == null ? "" : description.trim();
        if (cleanDescription.length() > 200) {
            throw new IllegalArgumentException("Keep the note under 200 characters.");
        }
        if (date == null) {
            throw new IllegalArgumentException("Choose the date of the entry.");
        }
        if (date.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("The date cannot be in the future.");
        }

        Weaver member = null;
        if (LedgerEntry.CONTRIBUTION.equals(type)) {
            member = memberId == null ? recordedBy : weaverRepository.findById(memberId).orElse(null);
            if (member == null || member.getUser() == null || member.getUser().getRole() != Role.COOPERATIVE_MEMBER) {
                throw new IllegalArgumentException("A contribution must come from a cooperative member.");
            }
        }
        return entryRepository.save(new LedgerEntry(type, cleanCategory, cleanDescription,
                amount.setScale(2, RoundingMode.HALF_UP), date, member, recordedBy));
    }

    @Transactional
    public void delete(Long entryId, Weaver by) {
        LedgerEntry entry = entryRepository.findById(entryId)
                .orElseThrow(() -> new IllegalArgumentException("That entry no longer exists."));
        if (!entry.getRecordedBy().getId().equals(by.getId())) {
            throw new AccessDeniedException("Only the member who recorded an entry can remove it.");
        }
        if (entry.isSettled()) {
            throw new IllegalArgumentException("This entry is already part of a revenue sharing and cannot be removed.");
        }
        entryRepository.delete(entry);
    }

    public Summary summary() {
        return summary(entryRepository.findAll(), distributionRepository.findAll());
    }

    public Summary summary(List<LedgerEntry> entries, List<RevenueDistribution> distributions) {
        BigDecimal income = BigDecimal.ZERO, expenses = BigDecimal.ZERO, contributions = BigDecimal.ZERO;
        BigDecimal openIncome = BigDecimal.ZERO, openExpenses = BigDecimal.ZERO;
        int open = 0;
        for (LedgerEntry e : entries) {
            boolean isOpen = !e.isSettled();
            if (isOpen) {
                open++;
            }
            switch (e.getType()) {
                case LedgerEntry.INCOME -> {
                    income = income.add(e.getAmount());
                    if (isOpen) openIncome = openIncome.add(e.getAmount());
                }
                case LedgerEntry.EXPENSE -> {
                    expenses = expenses.add(e.getAmount());
                    if (isOpen) openExpenses = openExpenses.add(e.getAmount());
                }
                default -> contributions = contributions.add(e.getAmount());
            }
        }
        BigDecimal distributed = distributions.stream()
                .map(RevenueDistribution::getDistributedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal balance = income.add(contributions).subtract(expenses).subtract(distributed);
        return new Summary(income, expenses, contributions, distributed, balance, openIncome, openExpenses,
                openIncome.subtract(openExpenses), open);
    }

    public Map<Long, BigDecimal> receivedByMember(List<RevenueDistribution> distributions) {
        Map<Long, BigDecimal> totals = new HashMap<>();
        for (RevenueDistribution d : distributions) {
            for (DistributionShare share : d.getShares()) {
                totals.merge(share.getMember().getId(), share.getAmount(), BigDecimal::add);
            }
        }
        return totals;
    }

    public List<Stake> stakes() {
        return stakes(members(), entryRepository.findByType(LedgerEntry.CONTRIBUTION), distributionRepository.findAll());
    }

    public List<Stake> stakes(List<Weaver> members, List<LedgerEntry> entries, List<RevenueDistribution> distributions) {
        Map<Long, BigDecimal> paidIn = contributionsByMember(entries);
        Map<Long, BigDecimal> received = receivedByMember(distributions);
        BigDecimal total = paidIn.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);

        List<Stake> stakes = new ArrayList<>();
        for (Weaver member : members) {
            BigDecimal contributed = paidIn.getOrDefault(member.getId(), BigDecimal.ZERO);
            String percent = total.signum() == 0 ? "-"
                    : contributed.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP).toPlainString() + "%";
            stakes.add(new Stake(member, contributed, percent, received.getOrDefault(member.getId(), BigDecimal.ZERO)));
        }
        return stakes;
    }

    public BigDecimal receivedBy(Weaver member) {
        return receivedByMember(distributionRepository.findAll()).getOrDefault(member.getId(), BigDecimal.ZERO);
    }

    @Transactional
    public RevenueDistribution distribute(int reservePercent, String method, String note, Weaver by) {
        if (reservePercent < 0 || reservePercent > MAX_RESERVE_PERCENT) {
            throw new IllegalArgumentException("The reserve must be between 0% and " + MAX_RESERVE_PERCENT + "%.");
        }
        if (method == null || !RevenueDistribution.METHOD_LABELS.containsKey(method)) {
            throw new IllegalArgumentException("Choose how the revenue should be shared.");
        }
        String cleanNote = note == null ? "" : note.trim();
        if (cleanNote.length() > 300) {
            throw new IllegalArgumentException("Keep the note under 300 characters.");
        }

        List<LedgerEntry> open = entryRepository.findByDistributionIsNull();
        BigDecimal income = BigDecimal.ZERO, expenses = BigDecimal.ZERO;
        LocalDate first = null, last = null;
        for (LedgerEntry e : open) {
            if (LedgerEntry.INCOME.equals(e.getType())) income = income.add(e.getAmount());
            if (LedgerEntry.EXPENSE.equals(e.getType())) expenses = expenses.add(e.getAmount());
            if (first == null || e.getEntryDate().isBefore(first)) first = e.getEntryDate();
            if (last == null || e.getEntryDate().isAfter(last)) last = e.getEntryDate();
        }
        BigDecimal surplus = income.subtract(expenses);
        if (surplus.signum() <= 0) {
            throw new IllegalArgumentException("There is no surplus to share yet: open income must be more than open expenses.");
        }

        BigDecimal reserve = surplus.multiply(BigDecimal.valueOf(reservePercent)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        BigDecimal payout = surplus.subtract(reserve);

        Map<Long, BigDecimal> paidIn = contributionsByMember(entryRepository.findByType(LedgerEntry.CONTRIBUTION));
        List<Weaver> eligible = new ArrayList<>();
        List<BigDecimal> weights = new ArrayList<>();
        for (Weaver member : members()) {
            BigDecimal contributed = paidIn.getOrDefault(member.getId(), BigDecimal.ZERO);
            BigDecimal weight = RevenueDistribution.EQUAL.equals(method) ? BigDecimal.ONE : contributed;
            if (weight.signum() > 0) {
                eligible.add(member);
                weights.add(weight);
            }
        }
        if (eligible.isEmpty()) {
            throw new IllegalArgumentException(RevenueDistribution.EQUAL.equals(method)
                    ? "There are no cooperative members to share with."
                    : "No member contributions are recorded yet, so a contribution-based sharing is not possible.");
        }

        List<BigDecimal> amounts = allocate(payout, weights);
        RevenueDistribution distribution = new RevenueDistribution(first, last, income, expenses, reservePercent,
                reserve, payout, method, cleanNote, by);
        for (int i = 0; i < eligible.size(); i++) {
            if (amounts.get(i).signum() > 0) {
                distribution.getShares().add(new DistributionShare(distribution, eligible.get(i),
                        paidIn.getOrDefault(eligible.get(i).getId(), BigDecimal.ZERO), amounts.get(i)));
            }
        }
        distributionRepository.save(distribution);
        for (LedgerEntry e : open) {
            e.setDistribution(distribution);
        }
        entryRepository.saveAll(open);
        return distribution;
    }

    public static List<BigDecimal> allocate(BigDecimal total, List<BigDecimal> weights) {
        BigDecimal weightSum = weights.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paisa = total.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY);
        long[] base = new long[weights.size()];
        BigDecimal[] remainder = new BigDecimal[weights.size()];
        long assigned = 0;
        for (int i = 0; i < weights.size(); i++) {
            BigDecimal numerator = paisa.multiply(weights.get(i));
            base[i] = numerator.divideToIntegralValue(weightSum).longValueExact();
            remainder[i] = numerator.remainder(weightSum);
            assigned += base[i];
        }
        long left = paisa.longValueExact() - assigned;
        Integer[] order = new Integer[weights.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> remainder[b].compareTo(remainder[a]));
        for (int k = 0; k < left; k++) {
            base[order[k]]++;
        }
        List<BigDecimal> result = new ArrayList<>();
        for (long p : base) {
            result.add(BigDecimal.valueOf(p, 2));
        }
        return result;
    }

    private Map<Long, BigDecimal> contributionsByMember(List<LedgerEntry> entries) {
        Map<Long, BigDecimal> paidIn = new HashMap<>();
        for (LedgerEntry e : entries) {
            if (LedgerEntry.CONTRIBUTION.equals(e.getType()) && e.getMember() != null) {
                paidIn.merge(e.getMember().getId(), e.getAmount(), BigDecimal::add);
            }
        }
        return paidIn;
    }
}
