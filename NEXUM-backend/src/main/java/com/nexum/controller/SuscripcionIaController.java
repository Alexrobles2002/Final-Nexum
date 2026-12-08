
package com.nexum.controller;

import com.nexum.dto.EstadoSuscripcionIaResponse;
import com.nexum.service.SuscripcionIaService;
import com.nexum.service.CompraSuscripcionIaService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/suscripciones-ia")
@RequiredArgsConstructor
public class SuscripcionIaController {

    private final SuscripcionIaService suscripcionService;

    private final CompraSuscripcionIaService compraService;

    @GetMapping("/mi-estado")
    public EstadoSuscripcionIaResponse consultarMiEstado(
            Authentication authentication) {

        return suscripcionService.consultarEstado(
            authentication.getName()
        );
    }

    public record SolicitudCompra(
        @NotNull
        @Pattern(
            regexp = "TARJETA|YAPE|PLIN|TRANSFERENCIA"
        )
        String metodo
    ) {}

    @PostMapping("/comprar")
    public Map<String, Object> comprar(
            @Valid @RequestBody SolicitudCompra solicitud) {

        return compraService.comprar(solicitud.metodo());
    }
}
