package com.ashenox.starter.catalog.combo.dto;

import java.util.List;

public record ComboPageResponse(List<ComboResponse> content, int page, int size,
                                long totalElements, int totalPages) {
}
