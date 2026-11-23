package com.ashenox.starter.catalog.combo.service;

import com.ashenox.starter.catalog.combo.dto.ComboPageResponse;
import com.ashenox.starter.catalog.combo.dto.ComboResponse;
import com.ashenox.starter.catalog.combo.dto.ComboWriteRequest;
import com.ashenox.starter.catalog.combo.image.service.ComboImageService;
import com.ashenox.starter.catalog.combo.model.Combo;
import com.ashenox.starter.catalog.combo.model.ComboSku;
import com.ashenox.starter.catalog.combo.model.ComboStatus;
import com.ashenox.starter.catalog.combo.repository.ComboRepository;
import com.ashenox.starter.shared.error.BusinessException;
import com.ashenox.starter.shared.error.ResourceNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@Validated
@RequiredArgsConstructor
public class ComboService {
    private final ComboRepository combos;
    private final ComboImageService gallery;

    @Transactional
    public ComboResponse create(@NotNull @Valid ComboWriteRequest request) {
        List<ComboSku> skus = normalizeSkus(request.skus());
        Combo combo = new Combo(request.nombre().strip(), request.descripcion().strip(),
                request.precioReferencia().setScale(2), skus);
        return ComboResponse.from(combos.saveAndFlush(combo));
    }

    @Transactional
    public ComboResponse update(Long id, @NotNull @Valid ComboWriteRequest request) {
        List<ComboSku> skus = normalizeSkus(request.skus());
        Combo combo = combos.lockById(id).orElseThrow(ComboService::notFound);
        combo.updateDetails(request.nombre().strip(), request.descripcion().strip(),
                request.precioReferencia().setScale(2));
        if (!combo.getSkus().equals(skus)) {
            // Clear the existing positions before reusing their unique SKU keys.
            combo.replaceSkus(List.of());
            combos.flush();
            combo.replaceSkus(skus);
        }
        combos.flush();
        return ComboResponse.from(combo);
    }

    @Transactional
    public ComboResponse setPublication(Long id, boolean published) {
        Combo combo = combos.lockById(id).orElseThrow(ComboService::notFound);
        if (published && combo.getEstado() != ComboStatus.PUBLISHED) {
            if (!gallery.hasPublishedPrimary(id)) {
                throw new ComboPublicationConflictException("Para publicar el combo se necesita una portada disponible.");
            }
            combo.publish(LocalDateTime.now().truncatedTo(ChronoUnit.MICROS));
        } else if (!published) {
            if (combo.getEstado() == ComboStatus.DRAFT) {
                throw new ComboPublicationConflictException("No se puede pausar un combo en borrador.");
            }
            combo.pause();
        }
        return ComboResponse.from(combo);
    }

    @Transactional
    public void delete(Long id) {
        Combo combo = combos.lockById(id).orElseThrow(ComboService::notFound);
        gallery.removeForDeletion(id);
        combos.delete(combo);
    }

    @Transactional(readOnly = true)
    public ComboResponse get(Long id) {
        return combos.findById(id).map(ComboResponse::from).orElseThrow(ComboService::notFound);
    }

    @Transactional(readOnly = true)
    public ComboPageResponse list(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("La página o el tamaño solicitado no es válido.");
        }
        Page<Combo> result = combos.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
        return new ComboPageResponse(result.getContent().stream().map(ComboResponse::from).toList(),
                page, size, result.getTotalElements(), result.getTotalPages());
    }

    private List<ComboSku> normalizeSkus(List<String> values) {
        List<ComboSku> skus = new ArrayList<>(values.size());
        Set<String> normalized = new HashSet<>();
        for (String value : values) {
            String display = value.strip();
            String key = display.toLowerCase(Locale.ROOT);
            if (!normalized.add(key)) {
                throw new BusinessException("Los SKU del combo no pueden estar repetidos.");
            }
            skus.add(new ComboSku(display, key));
        }
        return skus;
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("El combo solicitado no existe.");
    }
}
