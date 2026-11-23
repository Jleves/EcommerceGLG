package com.ashenox.starter.catalog.combo.repository;

import com.ashenox.starter.catalog.combo.model.Combo;
import com.ashenox.starter.catalog.combo.model.ComboStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface ComboRepository extends JpaRepository<Combo, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select combo from Combo combo where combo.id = :id")
    Optional<Combo> lockById(Long id);

    Page<Combo> findByEstado(ComboStatus estado, Pageable pageable);

    Optional<Combo> findByIdAndEstado(Long id, ComboStatus estado);
}
