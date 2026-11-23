package com.ashenox.starter.catalog.combo.image.service;

import com.ashenox.starter.catalog.combo.image.dto.ComboImageResponse;
import com.ashenox.starter.catalog.combo.image.model.ComboImage;
import com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageRepository;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageStorageOperationRepository;
import com.ashenox.starter.catalog.combo.model.Combo;
import com.ashenox.starter.catalog.combo.model.ComboStatus;
import com.ashenox.starter.catalog.combo.repository.ComboRepository;
import com.ashenox.starter.catalog.product.image.service.ImageProcessor;
import com.ashenox.starter.catalog.product.image.service.ImageStorageUnavailableException;
import com.ashenox.starter.catalog.product.image.service.ProductImageUrlService;
import com.ashenox.starter.catalog.product.image.storage.S3ImageStorage;
import com.ashenox.starter.shared.config.AppProperties;
import com.ashenox.starter.shared.error.BusinessException;
import com.ashenox.starter.shared.error.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.ashenox.starter.catalog.combo.image.model.ComboImage.Status.PENDING;
import static com.ashenox.starter.catalog.combo.image.model.ComboImage.Status.PUBLISHED;
import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.PENDING_UPLOAD;
import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.UPLOADED;

@Service
@RequiredArgsConstructor
public class ComboImageService {
    private static final int MAX_IMAGES = 5;

    private final ComboRepository combos;
    private final ComboImageRepository images;
    private final ComboImageStorageOperationRepository operations;
    private final ImageProcessor processor;
    private final S3ImageStorage storage;
    private final ProductImageUrlService urls;
    private final AppProperties properties;
    private final TransactionTemplate transactions;

    @Transactional(readOnly = true)
    public List<ComboImageResponse> list(Long comboId) {
        if (!combos.existsById(comboId)) {
            throw new ResourceNotFoundException("El combo no existe.");
        }
        return listPublished(comboId);
    }

    @Transactional(readOnly = true)
    public List<ComboImageResponse> listPublished(Long comboId) {
        return publishedImages(comboId).stream().map(this::response).toList();
    }

    @Transactional(readOnly = true)
    public boolean hasPublishedPrimary(Long comboId) {
        return images.existsByComboIdAndStatusAndPrimaryTrue(comboId, PUBLISHED);
    }

    @Transactional(readOnly = true)
    public Map<Long, String> primaryThumbnailUrls(List<Long> comboIds) {
        if (comboIds.isEmpty()) {
            return Map.of();
        }
        return images.findByComboIdInAndStatusAndPrimaryTrue(comboIds, PUBLISHED).stream()
                .collect(Collectors.toMap(ComboImage::getComboId, image -> urls.toCloudFrontUrl(image.thumbnailKey())));
    }

    // The caller owns the combo lock and the transaction that deletes the combo.
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeForDeletion(Long comboId) {
        List<ComboImage> gallery = images.findByComboIdOrderByIdAsc(comboId);
        LocalDateTime now = LocalDateTime.now();
        for (ComboImage image : gallery) {
            requireCleanup(image, now);
        }
        images.deleteAll(gallery);
        images.flush();
    }

    // The reservation must commit before contacting S3, even if the caller changes later.
    @Transactional(propagation = Propagation.NEVER)
    public ComboImageResponse upload(Long comboId, MultipartFile file) {
        ImageProcessor.Variants variants = processor.validateAndGenerate(file);
        Long operationId = transactions.execute(status -> reserve(comboId));
        try {
            transactions.executeWithoutResult(status -> writeObjects(operationId, variants));
        } catch (ComboImageConflictException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            try {
                transactions.executeWithoutResult(status -> abandon(comboId, operationId));
            } catch (RuntimeException recoveryFailure) {
                failure.addSuppressed(recoveryFailure);
            }
            throw new ImageStorageUnavailableException(failure);
        }

        try {
            return transactions.execute(status -> publish(comboId, operationId));
        } catch (ComboImageConflictException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            // The persisted operation still identifies both objects if this commit is uncertain.
            throw new ImageStorageUnavailableException(failure);
        }
    }

    @Transactional
    public ComboImageResponse setPrimary(Long comboId, Long imageId) {
        lockCombo(comboId);
        ComboImage selected = publishedImage(comboId, imageId);
        if (!selected.isPrimary()) {
            publishedImages(comboId).stream().filter(ComboImage::isPrimary)
                    .forEach(image -> image.setPrimary(false));
            images.flush();
            selected.setPrimary(true);
        }
        return response(selected);
    }

    @Transactional
    public List<ComboImageResponse> reorder(Long comboId, List<Long> imageIds) {
        lockCombo(comboId);
        var byId = publishedImages(comboId).stream()
                .collect(Collectors.toMap(ComboImage::getId, Function.identity()));
        if (imageIds == null || imageIds.size() != byId.size() || !new HashSet<>(imageIds).equals(byId.keySet())) {
            throw new BusinessException("El orden debe contener todos los IDs de fotos una sola vez.");
        }
        List<ComboImage> ordered = imageIds.stream().map(byId::get).toList();
        assignPositions(ordered);
        return ordered.stream().map(this::response).toList();
    }

    @Transactional
    public void delete(Long comboId, Long imageId) {
        Combo combo = lockCombo(comboId);
        ComboImage image = publishedImage(comboId, imageId);
        List<ComboImage> remaining = publishedImages(comboId);
        remaining.removeIf(candidate -> candidate.getId().equals(imageId));
        if (combo.getEstado() == ComboStatus.PUBLISHED && remaining.isEmpty()) {
            throw new ComboImageConflictException("Un combo publicado debe conservar al menos una foto.");
        }
        requireCleanup(image, LocalDateTime.now());
        images.delete(image);
        images.flush();
        assignPositions(remaining);
        if (image.isPrimary() && !remaining.isEmpty()) {
            remaining.getFirst().setPrimary(true);
        }
    }

    private void requireCleanup(ComboImage image, LocalDateTime now) {
        var operation = operations.findByComboIdAndImageId(image.getComboId(), image.getId()).orElseThrow();
        operation.requireCleanup(now);
    }

    private Long reserve(Long comboId) {
        lockCombo(comboId);
        if (images.countByComboId(comboId) >= MAX_IMAGES) {
            throw new ComboImageConflictException("El combo ya tiene cinco fotos o cargas pendientes.");
        }
        ComboImage image = images.saveAndFlush(new ComboImage(comboId));
        return operations.save(new ComboImageStorageOperation(image, uploadDeadline())).getId();
    }

    private void writeObjects(Long operationId, ImageProcessor.Variants variants) {
        var operation = lockReservation(operationId, PENDING_UPLOAD);
        if (!operation.hasExpectedKeys()) {
            throw new IllegalStateException("Las claves de la carga no corresponden a la foto del combo.");
        }
        boolean thumbnailUncertain = storage.putAndReportUncertainty(operation.getThumbnailKey(), variants.thumbnail());
        boolean detailUncertain = storage.putAndReportUncertainty(operation.getDetailKey(), variants.detail());
        operation.writesCompleted(thumbnailUncertain || detailUncertain, uploadDeadline());
    }

    private ComboImageResponse publish(Long comboId, Long operationId) {
        combos.lockById(comboId).orElseThrow(ComboImageService::expiredUpload);
        var operation = lockReservation(operationId, UPLOADED);
        ComboImage image = images.findByIdAndComboId(operation.getImageId(), comboId)
                .filter(candidate -> candidate.getStatus() == PENDING
                        && candidate.getRevision().equals(operation.getRevision()))
                .orElseThrow(ComboImageService::expiredUpload);
        image.publish(publishedImages(comboId).size() + 1);
        operation.publish();
        return response(image);
    }

    private void abandon(Long comboId, Long operationId) {
        combos.lockById(comboId);
        var operation = operations.lockById(operationId).orElseThrow();
        if (operation.getStatus() == PENDING_UPLOAD || operation.getStatus() == UPLOADED) {
            operation.requireCleanup(LocalDateTime.now());
            images.findByIdAndComboId(operation.getImageId(), comboId)
                    .filter(image -> image.getStatus() == PENDING && image.getRevision().equals(operation.getRevision()))
                    .ifPresent(images::delete);
        }
    }

    private ComboImageStorageOperation lockReservation(Long operationId, ComboImageStorageOperation.Status expected) {
        return operations.lockById(operationId)
                .filter(operation -> operation.getStatus() == expected && !operation.isDue(LocalDateTime.now()))
                .orElseThrow(ComboImageService::expiredUpload);
    }

    private static ComboImageConflictException expiredUpload() {
        return new ComboImageConflictException("La carga ya no está pendiente. Consultá la galería antes de reintentar.");
    }

    private Combo lockCombo(Long comboId) {
        return combos.lockById(comboId).orElseThrow(() -> new ResourceNotFoundException("El combo no existe."));
    }

    private List<ComboImage> publishedImages(Long comboId) {
        return images.findByComboIdAndStatusOrderByPositionAsc(comboId, PUBLISHED);
    }

    private ComboImage publishedImage(Long comboId, Long imageId) {
        return images.findByIdAndComboId(imageId, comboId)
                .filter(image -> image.getStatus() == PUBLISHED)
                .orElseThrow(() -> new ResourceNotFoundException("La foto no existe."));
    }

    private static void assignPositions(List<ComboImage> ordered) {
        for (int index = 0; index < ordered.size(); index++) {
            ordered.get(index).setPosition(index + 1);
        }
    }

    private LocalDateTime uploadDeadline() {
        return LocalDateTime.now().plus(properties.getImages().getAbandonedUploadGrace());
    }

    private ComboImageResponse response(ComboImage image) {
        return new ComboImageResponse(image.getId(), image.getPosition(), image.isPrimary(),
                urls.toCloudFrontUrl(image.thumbnailKey()), urls.toCloudFrontUrl(image.detailKey()));
    }
}
