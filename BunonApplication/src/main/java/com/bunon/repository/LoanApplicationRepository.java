package com.bunon.repository;

import com.bunon.model.LoanApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface LoanApplicationRepository extends JpaRepository<LoanApplication, Long> {
    List<LoanApplication> findByWeaverIdOrderByIdDesc(Long weaverId);
}
