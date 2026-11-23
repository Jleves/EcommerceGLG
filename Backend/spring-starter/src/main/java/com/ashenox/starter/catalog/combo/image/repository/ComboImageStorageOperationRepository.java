package com.ashenox.starter.catalog.combo.image.repository;

import com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ComboImageStorageOperationRepository extends JpaRepository<ComboImageStorageOperation, Long> {
    List<ComboImageStorageOperation> findByStatusInAndNextExecutionAtLessThanEqualOrderByNextExecutionAtAscIdAsc(
            Collection<ComboImageStorageOperation.Status> statuses, LocalDateTime now, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select operation from ComboImageStorageOperation operation where operation.id = :id")
    Optional<ComboImageStorageOperation> lockById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ComboImageStorageOperation> findByComboIdAndImageId(Long comboId, Long imageId);
}
