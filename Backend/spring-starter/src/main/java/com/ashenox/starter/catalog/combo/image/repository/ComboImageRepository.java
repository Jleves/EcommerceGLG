package com.ashenox.starter.catalog.combo.image.repository;

import com.ashenox.starter.catalog.combo.image.model.ComboImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ComboImageRepository extends JpaRepository<ComboImage, Long> {
    long countByComboId(Long comboId);

    List<ComboImage> findByComboIdAndStatusOrderByPositionAsc(Long comboId, ComboImage.Status status);

    Optional<ComboImage> findByIdAndComboId(Long id, Long comboId);

    boolean existsByComboIdAndStatusAndPrimaryTrue(Long comboId, ComboImage.Status status);

    List<ComboImage> findByComboIdInAndStatusAndPrimaryTrue(Collection<Long> comboIds, ComboImage.Status status);

    List<ComboImage> findByComboIdOrderByIdAsc(Long comboId);
}
