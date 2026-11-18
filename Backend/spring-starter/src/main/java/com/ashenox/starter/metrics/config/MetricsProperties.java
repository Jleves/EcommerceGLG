package com.ashenox.starter.metrics.config;

import java.util.Base64;
import lombok.Getter;
import lombok.Setter;
import jakarta.validation.constraints.AssertTrue;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Component
@Validated
@Getter
@Setter
@ConfigurationProperties(prefix = "metrics")
public class MetricsProperties {
    private boolean enabled = false;
    private String bootstrapKey = "";

    @AssertTrue(message = "metrics.bootstrap-key debe contener una clave Base64 de 256 bits al habilitar captura")
    public boolean isKeyValid() {
        if (!enabled) return true;
        try { return Base64.getDecoder().decode(bootstrapKey).length == 32; }
        catch (IllegalArgumentException e) { return false; }
    }
}
