package com.ashenox.starter.catalog.combo.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public record ComboPublicationRequest(@NotNull Boolean publicado) {
    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public static ComboPublicationRequest fromJson(@JsonProperty("publicado") JsonNode publicado) {
        Boolean value = publicado != null && publicado.isBoolean() ? publicado.booleanValue() : null;
        return new ComboPublicationRequest(value);
    }
}
