package com.ashenox.starter.catalog.combo.service;

import com.ashenox.starter.catalog.combo.dto.PublicComboDetailResponse;
import com.ashenox.starter.catalog.combo.dto.PublicComboPageResponse;
import com.ashenox.starter.catalog.combo.dto.PublicComboSummaryResponse;
import com.ashenox.starter.catalog.combo.image.service.ComboImageService;
import com.ashenox.starter.catalog.combo.model.Combo;
import com.ashenox.starter.catalog.combo.model.ComboSku;
import com.ashenox.starter.catalog.combo.model.ComboStatus;
import com.ashenox.starter.catalog.combo.repository.ComboRepository;
import com.ashenox.starter.shared.error.BusinessException;
import com.ashenox.starter.shared.error.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PublicComboService {
    private static final Sort PUBLICATION_ORDER = Sort.by(Sort.Direction.DESC, "lastPublishedAt", "id");

    private final ComboRepository combos;
    private final ComboImageService gallery;

    public PublicComboPageResponse list(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("La página o el tamaño solicitado no es válido.");
        }
        var result = combos.findByEstado(ComboStatus.PUBLISHED, PageRequest.of(page, size, PUBLICATION_ORDER));
        var primaryUrls = gallery.primaryThumbnailUrls(result.getContent().stream().map(Combo::getId).toList());
        var content = result.getContent().stream()
                .map(combo -> new PublicComboSummaryResponse(combo.getId(), combo.getNombre(), combo.getPrecioReferencia(),
                        primaryUrls.get(combo.getId())))
                .toList();
        return new PublicComboPageResponse(content, page, size, result.getTotalElements(), result.getTotalPages());
    }

    public PublicComboDetailResponse get(Long id) {
        Combo combo = combos.findByIdAndEstado(id, ComboStatus.PUBLISHED)
                .orElseThrow(() -> new ResourceNotFoundException("El combo solicitado no existe."));
        return new PublicComboDetailResponse(combo.getId(), combo.getNombre(), combo.getDescripcion(),
                combo.getPrecioReferencia(), combo.getSkus().stream().map(ComboSku::getSku).toList(),
                gallery.listPublished(id));
    }
}
