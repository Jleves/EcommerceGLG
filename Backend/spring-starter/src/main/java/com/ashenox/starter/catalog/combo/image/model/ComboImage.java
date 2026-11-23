package com.ashenox.starter.catalog.combo.image.model;

import com.ashenox.starter.shared.persistence.EntidadAuditable;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "combo_images")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ComboImage extends EntidadAuditable {
    public enum Status { PENDING, PUBLISHED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "combo_id", nullable = false)
    private Long comboId;

    @Setter
    @Column(nullable = false)
    private int position;

    @Setter
    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    @Column(nullable = false, length = 36)
    private String revision;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    public ComboImage(Long comboId) {
        this.comboId = comboId;
        revision = UUID.randomUUID().toString();
        status = Status.PENDING;
    }

    public void publish(int position) {
        this.position = position;
        primary = position == 1;
        status = Status.PUBLISHED;
    }

    public String thumbnailKey() {
        return storagePrefix(comboId, id, revision) + "thumb.webp";
    }

    public String detailKey() {
        return storagePrefix(comboId, id, revision) + "detail.webp";
    }

    static String storagePrefix(Long comboId, Long imageId, String revision) {
        return "combos/" + comboId + "/images/" + imageId + "/" + revision + "/";
    }
}
