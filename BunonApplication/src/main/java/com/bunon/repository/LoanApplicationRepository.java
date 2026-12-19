package com.bunon.repository;

import com.bunon.model.LoanApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface LoanApplicationRepository extends JpaRepository<LoanApplication, Long> {
    List<LoanApplication> findByWeaverIdOrderByIdDesc(Long weaverId);

    // F12 admin review
    List<LoanApplication> findByStatusOrderByIdAsc(String status);
    List<LoanApplication> findByStatusNotOrderByIdDesc(String status);
    long countByStatus(String status);
}