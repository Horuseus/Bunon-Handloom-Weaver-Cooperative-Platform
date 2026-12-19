package com.bunon.repository;

import com.bunon.model.Courier;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CourierRepository extends JpaRepository<Courier, Long> {
    List<Courier> findByActiveTrueOrderByNameAsc();
    boolean existsByNameIgnoreCase(String name);
}
