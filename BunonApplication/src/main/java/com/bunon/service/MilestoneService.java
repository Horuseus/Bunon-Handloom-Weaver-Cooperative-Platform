package com.bunon.service;

import com.bunon.model.Loom;
import com.bunon.model.Milestone;
import com.bunon.model.SubOrder;
import com.bunon.repository.LoomRepository;
import com.bunon.repository.SubOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** F8: weavers move the stages of their orders forward; customers only read them. */
@Service
public class MilestoneService {

    private final SubOrderRepository subOrderRepository;
    private final LoomRepository loomRepository;
    private final CurrentWeaverService currentWeaver;
    private final PaymentService paymentService;

    public MilestoneService(SubOrderRepository subOrderRepository, LoomRepository loomRepository,
                            CurrentWeaverService currentWeaver, PaymentService paymentService) {
        this.subOrderRepository = subOrderRepository;
        this.loomRepository = loomRepository;
        this.currentWeaver = currentWeaver;
        this.paymentService = paymentService;
    }

    public SubOrder ownedSubOrder(Long id) {
        SubOrder sub = subOrderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("We could not find that order."));
        currentWeaver.mustOwn(sub.getWeaver());
        return sub;
    }

    @Transactional
    public void update(Long subOrderId, Long milestoneId, String status, String note) {
        SubOrder sub = ownedSubOrder(subOrderId);
        Milestone milestone = null;
        for (Milestone m : sub.getMilestones()) {
            if (m.getId().equals(milestoneId)) {
                milestone = m;
            }
        }
        if (milestone == null) {
            throw new IllegalArgumentException("We could not find that stage.");
        }
        if (!Milestone.IN_PROGRESS.equals(status) && !Milestone.COMPLETED.equals(status)) {
            throw new IllegalArgumentException("Please choose a status.");
        }
        if (Milestone.COMPLETED.equals(milestone.getStatus())) {
            throw new IllegalArgumentException(milestone.getStageLabel() + " is already completed.");
        }
        Milestone next = sub.getNextMilestone();
        if (next == null || !next.getId().equals(milestone.getId())) {
            throw new IllegalArgumentException("Please finish the earlier stages first.");
        }
        if (note != null && note.trim().length() > 500) {
            throw new IllegalArgumentException("Please keep the note under 500 characters.");
        }

        milestone.update(status, note);

        if (Milestone.COMPLETED.equals(status)) {
            paymentService.onMilestoneCompleted(milestone);
        }

        if (sub.getNextMilestone() == null) {
            sub.setStatus(SubOrder.COMPLETED);
            sub.setDone(true);
        } else {
            sub.setStatus(SubOrder.IN_PRODUCTION);
        }
        subOrderRepository.save(sub);
    }

    @Transactional
    public void assignLoom(Long subOrderId, Long loomId, int hours) {
        SubOrder sub = ownedSubOrder(subOrderId);
        if (SubOrder.COMPLETED.equals(sub.getStatus())) {
            throw new IllegalArgumentException("This order is already completed.");
        }
        if (hours < 1 || hours > 5000) {
            throw new IllegalArgumentException("Hours must be between 1 and 5000.");
        }
        Loom loom = loomRepository.findById(loomId)
                .orElseThrow(() -> new IllegalArgumentException("We could not find that loom."));
        currentWeaver.mustOwn(loom.getWeaver());
        sub.setLoom(loom);
        sub.setHoursRequired(hours);
        subOrderRepository.save(sub);
    }
}