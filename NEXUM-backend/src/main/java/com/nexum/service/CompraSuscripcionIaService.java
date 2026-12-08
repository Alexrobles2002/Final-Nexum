
package com.nexum.service;

import com.nexum.entity.*;
import com.nexum.repository.*;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CompraSuscripcionIaService {

    private final AccesoService acceso;
    private final UsuarioRepository usuarioRepository;
    private final PlanIaRepository planRepository;
    private final SuscripcionIaRepository suscripcionRepository;
    private final PagoRepository pagoRepository;
    private final PagoSimuladoService comprobantes;

    @Transactional
    public Map<String, Object> comprar(String metodo) {

        if (acceso.esAdministrador()) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "La suscripcion es para estudiantes"
            );
        }

        UUID usuarioId =
            acceso.obtenerIdUsuarioAutenticado();

        Usuario usuario = usuarioRepository
            .bloquearPorId(usuarioId)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Usuario no encontrado"
            ));

        if (usuario.getDeletedAt() != null
                || !Boolean.TRUE.equals(
                    usuario.getEmailVerificado())) {

            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Debes verificar tu correo antes de comprar"
            );
        }

        PlanIa plan = planRepository
            .findByNombreIgnoreCase("NEXUM AI")
            .filter(p -> Boolean.TRUE.equals(p.getActivo()))
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "El plan NEXUM AI no esta disponible"
            ));

        LocalDate hoy = LocalDate.now(
            ZoneId.of("America/Lima")
        );

        boolean tieneSuscripcion = suscripcionRepository
            .findByUsuario_Id(usuarioId)
            .stream()
            .anyMatch(s ->
                "NEXUM AI".equalsIgnoreCase(
                    s.getPlan().getNombre()
                )
                && "ACTIVA".equalsIgnoreCase(
                    s.getEstado()
                )
                && (s.getFechaFin() == null
                    || hoy.isBefore(s.getFechaFin()))
            );

        if (tieneSuscripcion) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Ya tienes una suscripcion activa"
            );
        }

        if (!"TARJETA".equals(metodo)
                && !"YAPE".equals(metodo)
                && !"PLIN".equals(metodo)
                && !"TRANSFERENCIA".equals(metodo)) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Metodo de pago no valido"
            );
        }

        SuscripcionIa suscripcion =
            SuscripcionIa.builder()
                .usuario(usuario)
                .plan(plan)
                .estado("ACTIVA")
                .fechaInicio(hoy)
                .fechaFin(hoy.plusDays(30))
                .renovacionAutomatica(false)
                .creditosAsignados(
                    plan.getCreditosPorPeriodo()
                )
                .precioCobrado(plan.getPrecio())
                .build();

        suscripcionRepository.saveAndFlush(suscripcion);

        String referencia = "SIM-IA-" + UUID.randomUUID();

        Pago pago = Pago.builder()
            .usuario(usuario)
            .suscripcion(suscripcion)
            .monto(plan.getPrecio())
            .moneda(plan.getMoneda())
            .metodo(metodo)
            .estado("COMPLETADO")
            .concepto("Suscripcion simulada NEXUM AI")
            .referencia(referencia)
            .build();

        pagoRepository.saveAndFlush(pago);

        // Capturar los datos antes de finalizar la transacción.
        String email = usuario.getEmail();
        String monto = pago.getMoneda() + " " + pago.getMonto();
        String tokens = String.valueOf(suscripcion.getCreditosAsignados());
        String inicio = suscripcion.getFechaInicio().toString();
        String fin = suscripcion.getFechaFin().toString();
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
            new org.springframework.transaction.support.TransactionSynchronization() {
                @Override public void afterCommit() {
                    comprobantes.enviarComprobanteIa(email, monto, metodo, referencia, tokens, inicio, fin);
                }
            });

        return Map.of(
            "pagoId", pago.getId(),
            "suscripcionId", suscripcion.getId(),
            "referencia", referencia,
            "plan", plan.getNombre(),
            "monto", plan.getPrecio(),
            "moneda", plan.getMoneda(),
            "estado", "ACTIVA",
            "tokensAsignados", plan.getCreditosPorPeriodo(),
            "fechaInicio", suscripcion.getFechaInicio(),
            "fechaFin", suscripcion.getFechaFin()
        );
    }
}
