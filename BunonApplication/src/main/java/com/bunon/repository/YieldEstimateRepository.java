package com.bunon.repository;

import com.bunon.model.YieldEstimate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface YieldEstimateRepository extends JpaRepository<YieldEstimate, Long> {

    // All estimates belonging to a specific weaver's looms, newest first
    List<YieldEstimate> findByLoomWeaverIdOrderByCreatedOnDesc(Long weaverId);

    // All estimates tied to one specific loom (used when deleting a loom in F1)
    List<YieldEstimate> findByLoomId(Long loomId);
}