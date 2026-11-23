package com.ashenox.starter.catalog.combo.dto;

import com.ashenox.starter.catalog.combo.image.dto.ComboImageResponse;

import java.math.BigDecimal;
import java.util.List;

public record PublicComboDetailResponse(Long id, String nombre, String descripcion, BigDecimal precioReferencia,
                                        List<String> skus, List<ComboImageResponse> images) {
}
