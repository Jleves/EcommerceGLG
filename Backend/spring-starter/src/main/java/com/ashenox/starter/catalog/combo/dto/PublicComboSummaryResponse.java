package com.ashenox.starter.catalog.combo.dto;

import java.math.BigDecimal;

public record PublicComboSummaryResponse(Long id, String nombre, BigDecimal precioReferencia,
                                         String primaryThumbnailUrl) {
}
