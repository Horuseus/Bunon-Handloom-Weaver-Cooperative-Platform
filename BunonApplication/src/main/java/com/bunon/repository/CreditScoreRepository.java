package com.bunon.repository;

import com.bunon.model.CreditScore;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface CreditScoreRepository extends JpaRepository<CreditScore, Long> {
    Optional<CreditScore> findByWeaverId(Long weaverId);
}
