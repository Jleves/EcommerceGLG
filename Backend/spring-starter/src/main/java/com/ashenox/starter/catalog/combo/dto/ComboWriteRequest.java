package com.ashenox.starter.catalog.combo.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record ComboWriteRequest(
        @NotBlank @Size(max = 160) String nombre,
        @NotBlank @Size(max = 1000) String descripcion,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 13, fraction = 2)
        BigDecimal precioReferencia,
        @NotNull @Size(min = 1, max = 5) List<@NotBlank @Size(max = 160) String> skus
) {
}
