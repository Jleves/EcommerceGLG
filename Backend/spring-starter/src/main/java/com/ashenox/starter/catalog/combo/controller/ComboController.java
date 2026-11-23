package com.ashenox.starter.catalog.combo.controller;

import com.ashenox.starter.catalog.combo.dto.ComboPageResponse;
import com.ashenox.starter.catalog.combo.dto.ComboPublicationRequest;
import com.ashenox.starter.catalog.combo.dto.ComboResponse;
import com.ashenox.starter.catalog.combo.dto.ComboWriteRequest;
import com.ashenox.starter.catalog.combo.service.ComboService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/catalog/combos")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','USER')")
public class ComboController {
    private final ComboService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ComboResponse create(@Valid @RequestBody ComboWriteRequest request) {
        return service.create(request);
    }

    @GetMapping
    public ComboPageResponse list(@RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return service.list(page, size);
    }

    @GetMapping("/{id}")
    public ComboResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    public ComboResponse update(@PathVariable Long id, @Valid @RequestBody ComboWriteRequest request) {
        return service.update(id, request);
    }

    @PutMapping("/{id}/publication")
    public ComboResponse setPublication(@PathVariable Long id, @Valid @RequestBody ComboPublicationRequest request) {
        return service.setPublication(id, request.publicado());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
