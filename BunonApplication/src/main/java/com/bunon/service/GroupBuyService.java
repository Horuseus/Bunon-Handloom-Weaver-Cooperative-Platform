package com.bunon.service;

import com.bunon.model.GroupBuyPledge;
import com.bunon.model.GroupBuyRequest;
import com.bunon.model.Material;
import com.bunon.model.Weaver;
import com.bunon.repository.GroupBuyRequestRepository;
import com.bunon.repository.MaterialRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/** F11 - starting, pledging to, ordering and cancelling group buys. Problems are reported with IllegalArgumentException. */
@Service
public class GroupBuyService {

    private static final double MAX_QUANTITY = 100_000;
    private static final int MAX_DAYS_AHEAD = 90;

    private final GroupBuyRequestRepository requestRepository;
    private final MaterialRepository materialRepository;

    public GroupBuyService(GroupBuyRequestRepository requestRepository, MaterialRepository materialRepository) {
        this.requestRepository = requestRepository;
        this.materialRepository = materialRepository;
    }

    @Transactional
    public GroupBuyRequest start(Weaver organizer, Long materialId, double targetQuantity, double groupPrice,
                                 String supplier, LocalDate deadline, String note) {
        Material material = materialRepository.findById(materialId)
                .orElseThrow(() -> new IllegalArgumentException("Please choose a material."));
        if (!(targetQuantity > 0 && targetQuantity <= MAX_QUANTITY)) {
            throw new IllegalArgumentException("The target quantity must be more than 0 and not above 100,000.");
        }
        if (!(groupPrice > 0 && groupPrice <= PriceTrackerService.MAX_PRICE)) {
            throw new IllegalArgumentException("The group price must be more than 0 and not above 1,000,000.");
        }
        LocalDate today = LocalDate.now();
        if (deadline == null || deadline.isBefore(today) || deadline.isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw new IllegalArgumentException("Choose a deadline between today and " + MAX_DAYS_AHEAD + " days from now.");
        }
        String cleanSupplier = supplier == null ? "" : supplier.trim();
        String cleanNote = note == null ? "" : note.trim();
        if (cleanSupplier.length() > 80) {
            throw new IllegalArgumentException("Please keep the supplier name under 80 characters.");
        }
        if (cleanNote.length() > 500) {
            throw new IllegalArgumentException("Please keep the note under 500 characters.");
        }
        if (requestRepository.hasOpenGroupBuy(materialId)) {
            throw new IllegalArgumentException("There is already an open group buy for " + material.getName() + ". Please join it instead.");
        }
        return requestRepository.save(new GroupBuyRequest(material, organizer, targetQuantity, groupPrice,
                cleanSupplier, deadline, cleanNote));
    }

    @Transactional
    public void pledge(Weaver member, Long requestId, double quantity) {
        GroupBuyRequest request = find(requestId);
        if (!request.isAcceptingPledges()) {
            throw new IllegalArgumentException("This group buy is not taking pledges any more.");
        }
        if (!(quantity > 0 && quantity <= request.getTargetQuantity())) {
            throw new IllegalArgumentException("Your quantity must be more than 0 and not more than the target of "
                    + request.getTargetLabel() + ".");
        }
        GroupBuyPledge existing = request.pledgeOf(member.getId());
        if (existing != null) {
            existing.setQuantity(quantity);
        } else {
            request.getPledges().add(new GroupBuyPledge(request, member, quantity));
        }
        requestRepository.save(request);
    }

    @Transactional
    public void withdraw(Weaver member, Long requestId) {
        GroupBuyRequest request = find(requestId);
        if (!request.isOpen()) {
            throw new IllegalArgumentException("Pledges can only be withdrawn before the order is placed.");
        }
        boolean removed = request.getPledges().removeIf(p -> p.getMember().getId().equals(member.getId()));
        if (!removed) {
            throw new IllegalArgumentException("You have not pledged to this group buy.");
        }
        requestRepository.save(request);
    }

    @Transactional
    public void placeOrder(Weaver by, Long requestId) {
        GroupBuyRequest request = organizerRequest(by, requestId);
        if (!request.isOpen()) {
            throw new IllegalArgumentException("This group buy is already closed.");
        }
        if (!request.isTargetReached()) {
            throw new IllegalArgumentException("The target quantity has not been reached yet. "
                    + request.getRemainingLabel() + " still needed.");
        }
        request.setStatus(GroupBuyRequest.ORDERED);
        request.setOrderedOn(LocalDate.now());
        requestRepository.save(request);
    }

    @Transactional
    public void cancel(Weaver by, Long requestId) {
        GroupBuyRequest request = organizerRequest(by, requestId);
        if (!request.isOpen()) {
            throw new IllegalArgumentException("This group buy is already closed.");
        }
        request.setStatus(GroupBuyRequest.CANCELLED);
        requestRepository.save(request);
    }

    private GroupBuyRequest find(Long id) {
        return requestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("We could not find this group buy."));
    }

    private GroupBuyRequest organizerRequest(Weaver by, Long id) {
        GroupBuyRequest request = find(id);
        if (!request.getOrganizer().getId().equals(by.getId())) {
            throw new AccessDeniedException("Only the organizer can do this.");
        }
        return request;
    }
}
