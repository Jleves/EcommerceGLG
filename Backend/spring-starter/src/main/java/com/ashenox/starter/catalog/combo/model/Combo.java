package com.ashenox.starter.catalog.combo.model;

import com.ashenox.starter.shared.persistence.EntidadAuditable;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "combos")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Combo extends EntidadAuditable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String nombre;

    @Column(nullable = false, length = 1000)
    private String descripcion;

    @Column(name = "precio_referencia", nullable = false, precision = 15, scale = 2)
    private BigDecimal precioReferencia;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 9)
    private ComboStatus estado = ComboStatus.DRAFT;

    @Column(name = "last_published_at")
    private LocalDateTime lastPublishedAt;

    @ElementCollection
    @CollectionTable(name = "combo_skus", joinColumns = @JoinColumn(name = "combo_id", nullable = false))
    @OrderColumn(name = "position", nullable = false)
    @BatchSize(size = 32)
    private List<ComboSku> skus = new ArrayList<>();

    public Combo(String nombre, String descripcion, BigDecimal precioReferencia, List<ComboSku> skus) {
        updateDetails(nombre, descripcion, precioReferencia);
        replaceSkus(skus);
    }

    public void updateDetails(String nombre, String descripcion, BigDecimal precioReferencia) {
        this.nombre = nombre;
        this.descripcion = descripcion;
        this.precioReferencia = precioReferencia;
    }

    public void replaceSkus(List<ComboSku> values) {
        skus.clear();
        skus.addAll(values);
    }

    public void publish(LocalDateTime now) {
        estado = ComboStatus.PUBLISHED;
        lastPublishedAt = now;
    }

    public void pause() {
        estado = ComboStatus.PAUSED;
    }
}
