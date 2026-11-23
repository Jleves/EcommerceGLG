package com.ashenox.starter.catalog.combo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@EqualsAndHashCode
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ComboSku {
    @Column(nullable = false, length = 160)
    private String sku;

    @Column(name = "sku_normalizado", nullable = false, length = 320)
    private String skuNormalizado;
}
