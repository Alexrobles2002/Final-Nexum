package com.nexum.controller;

import com.nexum.service.PagoSimuladoService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/checkout-simulado")
public class CheckoutSimuladoController {
    private final PagoSimuladoService servicio;
    public CheckoutSimuladoController(PagoSimuladoService servicio) { this.servicio = servicio; }
    public record Solicitud(@NotNull UUID cursoId,
       @NotNull @Pattern(regexp="TARJETA|YAPE|PLIN|TRANSFERENCIA") String metodo,
       String marca, String ultimosCuatro, String telefono, String banco) {}
    public record Resultado(UUID pagoId, String referencia, String estado, boolean accesoHabilitado, boolean correoEnviado) {}
    @PostMapping("/curso")
    public Resultado pagarCurso(@Valid @RequestBody Solicitud solicitud) { return servicio.pagarCurso(solicitud); }
}

