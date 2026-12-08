package com.nexum.dto;

import java.time.LocalDate;
import java.util.UUID;

public record EstadoSuscripcionIaResponse(
    UUID suscripcionId,
    String plan,
    String estado,
    LocalDate fechaInicio,
    LocalDate fechaFin,
    int tokensAsignados,
    int tokensConsumidos,
    int tokensDisponibles,
    boolean renovacionAutomatica,
    boolean puedeUsarIa
) {
}