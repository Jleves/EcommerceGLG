package com.ashenox.starter.catalog.combo.image.controller;

import com.ashenox.starter.catalog.combo.image.dto.ComboImageOrderRequest;
import com.ashenox.starter.catalog.combo.image.dto.ComboImageResponse;
import com.ashenox.starter.catalog.combo.image.service.ComboImageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/catalog/combos/{comboId}/images")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','USER')")
@RequiredArgsConstructor
public class ComboImageController {
    private final ComboImageService service;

    @GetMapping
    public List<ComboImageResponse> list(@PathVariable Long comboId) {
        return service.list(comboId);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ComboImageResponse upload(@PathVariable Long comboId, @RequestPart("file") MultipartFile file) {
        return service.upload(comboId, file);
    }

    @PutMapping("/{imageId}/primary")
    public ComboImageResponse setPrimary(@PathVariable Long comboId, @PathVariable Long imageId) {
        return service.setPrimary(comboId, imageId);
    }

    @PutMapping("/order")
    public List<ComboImageResponse> reorder(@PathVariable Long comboId,
                                            @Valid @RequestBody ComboImageOrderRequest request) {
        return service.reorder(comboId, request.imageIds());
    }

    @DeleteMapping("/{imageId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long comboId, @PathVariable Long imageId) {
        service.delete(comboId, imageId);
    }
}
