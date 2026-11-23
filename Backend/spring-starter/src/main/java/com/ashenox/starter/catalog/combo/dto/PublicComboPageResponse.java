package com.ashenox.starter.catalog.combo.dto;

import java.util.List;

public record PublicComboPageResponse(List<PublicComboSummaryResponse> content, int page, int size,
                                      long totalElements, int totalPages) {
}
