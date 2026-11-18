package com.ashenox.starter.metrics.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class SearchTermNormalizer {
    public Optional<String> normalize(String original) {
        if (original == null || original.strip().isEmpty() || original.strip().length() > 160) return Optional.empty();
        String lower = Normalizer.normalize(original.strip(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        StringBuilder result = new StringBuilder();
        lower.codePoints().forEach(cp -> {
            if (cp == 0xF1) result.appendCodePoint(cp);
            else Normalizer.normalize(new String(Character.toChars(cp)), Normalizer.Form.NFD)
                    .codePoints().filter(c -> Character.getType(c) != Character.NON_SPACING_MARK
                            && Character.getType(c) != Character.COMBINING_SPACING_MARK
                            && Character.getType(c) != Character.ENCLOSING_MARK).forEach(result::appendCodePoint);
        });
        String normalized = Normalizer.normalize(result, Normalizer.Form.NFC).replaceAll("(?U)\\s+", " ").strip();
        return normalized.isEmpty() || normalized.codePointCount(0, normalized.length()) > 160
                ? Optional.empty() : Optional.of(normalized);
    }
}
