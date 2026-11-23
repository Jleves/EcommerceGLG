package com.ashenox.starter.catalog.combo.controller;

import com.ashenox.starter.catalog.combo.dto.PublicComboDetailResponse;
import com.ashenox.starter.catalog.combo.dto.PublicComboPageResponse;
import com.ashenox.starter.catalog.combo.service.PublicComboService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/combos")
@RequiredArgsConstructor
public class PublicComboController {
    private final PublicComboService service;

    @GetMapping
    public PublicComboPageResponse list(@RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return service.list(page, size);
    }

    @GetMapping("/{id}")
    public PublicComboDetailResponse get(@PathVariable Long id) {
        return service.get(id);
    }
}
