package com.ashenox.starter.catalog.combo.image.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ComboImageOrderRequest(@NotNull List<@NotNull Long> imageIds) {}
