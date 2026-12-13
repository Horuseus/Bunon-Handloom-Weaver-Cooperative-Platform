package com.bunon.service;

import com.bunon.model.Fmt;
import com.bunon.model.Loom;
import com.bunon.model.Weaver;
import com.bunon.model.YieldEstimate;
import com.bunon.repository.LoomRepository;
import com.bunon.repository.YieldEstimateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * F15: Business logic for estimating yarn usage, cloth output, and wastage per loom.
 */
@Service
public class YieldService {

    private final YieldEstimateRepository yieldEstimateRepository;
    private final LoomRepository loomRepository;
    private final CurrentWeaverService currentWeaver;

    public YieldService(YieldEstimateRepository yieldEstimateRepository,
                        LoomRepository loomRepository,
                        CurrentWeaverService currentWeaver) {
        this.yieldEstimateRepository = yieldEstimateRepository;
        this.loomRepository = loomRepository;
        this.currentWeaver = currentWeaver;
    }

    // Returns all saved yield estimates for the logged-in weaver
    public List<YieldEstimate> getMyEstimates() {
        Weaver weaver = currentWeaver.get();
        return yieldEstimateRepository.findByLoomWeaverIdOrderByCreatedOnDesc(weaver.getId());
    }

    // Validates inputs, runs the yield calculation, and saves the estimate
    @Transactional
    public YieldEstimate createEstimate(Long loomId, String yarnType, double yarnInput, Double wastagePercent) {
        if (loomId == null) {
            throw new IllegalArgumentException("Please select a loom.");
        }
        if (yarnInput <= 0 || yarnInput > 10000) {
            throw new IllegalArgumentException("Yarn input must be between 0.1 kg and 10,000 kg.");
        }

        Loom loom = loomRepository.findById(loomId)
                .orElseThrow(() -> new IllegalArgumentException("We could not find that loom."));
        currentWeaver.mustOwn(loom.getWeaver());

        // If the weaver leaves wastage blank, suggest a sensible default based on loom type
        double finalWastage;
        if (wastagePercent == null) {
            finalWastage = defaultWastageForLoom(loom.getLoomType());
        } else {
            if (wastagePercent < 0 || wastagePercent > 50) {
                throw new IllegalArgumentException("Wastage percentage must be between 0% and 50%.");
            }
            finalWastage = wastagePercent;
        }

        String cleanYarn = (yarnType == null || yarnType.trim().isEmpty()) ? "Cotton" : yarnType.trim();

        YieldEstimate estimate = new YieldEstimate(loom, cleanYarn, yarnInput, finalWastage);
        estimate.estimate();
        return yieldEstimateRepository.save(estimate);
    }

    // Deletes one saved estimate (only if it belongs to the logged-in weaver)
    @Transactional
    public void deleteEstimate(Long estimateId) {
        YieldEstimate estimate = yieldEstimateRepository.findById(estimateId)
                .orElseThrow(() -> new IllegalArgumentException("Estimate not found."));
        currentWeaver.mustOwn(estimate.getLoom().getWeaver());
        yieldEstimateRepository.delete(estimate);
    }

    // Safety helper called by LoomScheduleController before deleting a Loom in F1
    @Transactional
    public void deleteAllForLoom(Long loomId) {
        List<YieldEstimate> estimates = yieldEstimateRepository.findByLoomId(loomId);
        for (YieldEstimate est : estimates) {
            yieldEstimateRepository.delete(est);
        }
    }

    // Suggests a default wastage % based on the loom's name/type
    private double defaultWastageForLoom(String loomType) {
        if (loomType == null) {
            return 10.0;
        }
        String lower = loomType.toLowerCase();
        if (lower.contains("pit")) {
            return 8.0;
        } else if (lower.contains("jacquard") || lower.contains("jamdani")) {
            return 12.0;
        } else if (lower.contains("chittaranjan") || lower.contains("semi")) {
            return 7.0;
        } else {
            return 10.0;
        }
    }

    // --- Simple loop-based totals for the summary panel ---
    public double totalYarnInput(List<YieldEstimate> list) {
        double total = 0.0;
        for (YieldEstimate est : list) {
            total = total + est.getYarnInput();
        }
        return Fmt.round2(total);
    }

    public double totalExpectedOutput(List<YieldEstimate> list) {
        double total = 0.0;
        for (YieldEstimate est : list) {
            total = total + est.getExpectedOutput();
        }
        return Fmt.round2(total);
    }

    public double averageWastagePercent(List<YieldEstimate> list) {
        if (list.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (YieldEstimate est : list) {
            sum = sum + est.getWastagePercent();
        }
        return Fmt.round2(sum / list.size());
    }
}