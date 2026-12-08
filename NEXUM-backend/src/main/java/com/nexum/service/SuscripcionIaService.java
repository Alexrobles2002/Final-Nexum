package com.nexum.service;

import com.nexum.dto.EstadoSuscripcionIaResponse;
import com.nexum.entity.SuscripcionIa;
import com.nexum.entity.Usuario;
import com.nexum.repository.ConsumoIaRepository;
import com.nexum.repository.SuscripcionIaRepository;
import com.nexum.repository.UsuarioRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SuscripcionIaService {

    private final SuscripcionIaRepository suscripcionRepository;
    private final ConsumoIaRepository consumoRepository;
    private final UsuarioRepository usuarioRepository;

    @Transactional(readOnly = true)
    public EstadoSuscripcionIaResponse consultarEstado(
            String email) {

        Usuario usuario = usuarioRepository
            .findByEmail(email)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Usuario no encontrado"
            ));

        LocalDate hoy = LocalDate.now(
            ZoneId.of("America/Lima")
        );

        List<SuscripcionIa> suscripciones =
            suscripcionRepository
                .findByUsuario_Id(usuario.getId())
                .stream()
                .filter(s -> "NEXUM AI".equalsIgnoreCase(
                    s.getPlan().getNombre()
                ))
                .toList();

        Comparator<SuscripcionIa> orden =
            Comparator.comparing(
                SuscripcionIa::getFechaInicio
            ).thenComparing(
                SuscripcionIa::getCreatedAt
            );

        SuscripcionIa suscripcion = suscripciones.stream()
            .filter(s -> estaVigente(s, hoy))
            .max(orden)
            .orElseGet(() -> suscripciones.stream()
                .max(orden)
                .orElse(null));

        if (suscripcion == null) {
            return new EstadoSuscripcionIaResponse(
                null,
                "NEXUM AI",
                "SIN_SUSCRIPCION",
                null,
                null,
                0,
                0,
                0,
                false,
                false
            );
        }

        int asignados = suscripcion.getCreditosAsignados();

        int consumidos = consumoRepository
            .sumCreditosUsadosBySuscripcionId(
                suscripcion.getId()
            );

        int disponibles = Math.max(
            0, asignados - consumidos
        );

        boolean vigente = estaVigente(suscripcion, hoy);

        String estado = suscripcion.getEstado();

        if (suscripcion.getFechaFin() != null
                && !hoy.isBefore(suscripcion.getFechaFin())) {

            estado = "VENCIDA";

        } else if (vigente && disponibles == 0) {

            estado = "TOKENS_AGOTADOS";

        } else if (vigente) {

            estado = "ACTIVA";
        }

        return new EstadoSuscripcionIaResponse(
            suscripcion.getId(),
            suscripcion.getPlan().getNombre(),
            estado,
            suscripcion.getFechaInicio(),
            suscripcion.getFechaFin(),
            asignados,
            consumidos,
            disponibles,
            Boolean.TRUE.equals(
                suscripcion.getRenovacionAutomatica()
            ),
            vigente && disponibles > 0
        );
    }

    @Transactional(readOnly = true)
    public EstadoSuscripcionIaResponse validarAccesoIa(
            String email) {

        EstadoSuscripcionIaResponse estado =
                consultarEstado(email);

        if (!estado.puedeUsarIa()) {

            String mensaje = switch (estado.estado()) {

                case "SIN_SUSCRIPCION" ->
                    "Debes adquirir una suscripción a NEXUM AI.";

                case "VENCIDA" ->
                    "Tu suscripción ha vencido. Debes renovarla.";

                case "TOKENS_AGOTADOS" ->
                    "Has agotado los tokens de tu suscripción.";

                default ->
                    "No tienes acceso a NEXUM AI.";
            };

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    mensaje
            );
        }

        return estado;
    }


    private boolean estaVigente(
            SuscripcionIa suscripcion,
            LocalDate hoy) {

        return "ACTIVA".equalsIgnoreCase(
                    suscripcion.getEstado()
                )
                && !hoy.isBefore(
                    suscripcion.getFechaInicio()
                )
                && suscripcion.getFechaFin() != null
                && hoy.isBefore(
                    suscripcion.getFechaFin()
                );
    }
}