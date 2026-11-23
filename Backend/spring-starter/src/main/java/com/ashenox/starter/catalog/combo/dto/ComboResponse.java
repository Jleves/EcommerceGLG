package com.ashenox.starter.catalog.combo.dto;

import com.ashenox.starter.catalog.combo.model.Combo;
import com.ashenox.starter.catalog.combo.model.ComboSku;
import com.ashenox.starter.catalog.combo.model.ComboStatus;

import java.math.BigDecimal;
import java.util.List;

public record ComboResponse(Long id, String nombre, String descripcion, BigDecimal precioReferencia,
                            List<String> skus, ComboStatus estado) {
    public static ComboResponse from(Combo combo) {
        return new ComboResponse(combo.getId(), combo.getNombre(), combo.getDescripcion(),
                combo.getPrecioReferencia(), combo.getSkus().stream().map(ComboSku::getSku).toList(),
                combo.getEstado());
    }
}
