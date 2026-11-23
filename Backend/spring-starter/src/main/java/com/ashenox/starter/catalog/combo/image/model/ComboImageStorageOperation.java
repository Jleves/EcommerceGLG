package com.ashenox.starter.catalog.combo.image.model;

import com.ashenox.starter.shared.persistence.EntidadAuditable;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "combo_image_storage_operations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ComboImageStorageOperation extends EntidadAuditable {
    public enum Status { PENDING_UPLOAD, UPLOADED, PUBLISHED, CLEANUP_REQUIRED, RECHECK_UPLOAD, COMPLETE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "combo_id", nullable = false)
    private Long comboId;

    @Column(name = "image_id", nullable = false)
    private Long imageId;

    @Column(nullable = false, length = 36)
    private String revision;

    @Column(name = "thumbnail_key", nullable = false, length = 500)
    private String thumbnailKey;

    @Column(name = "detail_key", nullable = false, length = 500)
    private String detailKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private Status status;

    @Column(name = "uncertain_write", nullable = false)
    private boolean uncertainWrite;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_execution_at")
    private LocalDateTime nextExecutionAt;

    public ComboImageStorageOperation(ComboImage image, LocalDateTime expiresAt) {
        comboId = image.getComboId();
        imageId = image.getId();
        revision = image.getRevision();
        thumbnailKey = image.thumbnailKey();
        detailKey = image.detailKey();
        status = Status.PENDING_UPLOAD;
        uncertainWrite = true;
        nextExecutionAt = expiresAt;
    }

    public boolean isDue(LocalDateTime now) {
        return nextExecutionAt != null && !nextExecutionAt.isAfter(now);
    }

    public boolean hasExpectedKeys() {
        String prefix = ComboImage.storagePrefix(comboId, imageId, revision);
        return thumbnailKey.equals(prefix + "thumb.webp") && detailKey.equals(prefix + "detail.webp");
    }

    public void writesCompleted(boolean uncertainWrite, LocalDateTime expiresAt) {
        this.uncertainWrite = uncertainWrite;
        status = Status.UPLOADED;
        nextExecutionAt = expiresAt;
    }

    public void publish() {
        status = Status.PUBLISHED;
        nextExecutionAt = null;
    }

    public void requireCleanup(LocalDateTime now) {
        status = Status.CLEANUP_REQUIRED;
        nextExecutionAt = now;
    }

    public void cleanupSucceeded(LocalDateTime now) {
        attempts = 0;
        status = uncertainWrite ? Status.RECHECK_UPLOAD : Status.COMPLETE;
        nextExecutionAt = uncertainWrite ? now.plusDays(1) : null;
    }

    public void retryAt(LocalDateTime due) {
        attempts++;
        nextExecutionAt = due;
    }
}
