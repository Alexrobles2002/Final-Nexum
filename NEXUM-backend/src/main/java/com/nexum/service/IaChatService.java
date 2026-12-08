package com.nexum.service;

import com.nexum.dto.IaHistorialRequest;
import com.nexum.entity.ConsumoIa;
import com.nexum.entity.SuscripcionIa;
import com.nexum.repository.ConsumoIaRepository;
import com.nexum.repository.SuscripcionIaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.time.ZoneId;
import com.nexum.dto.IaHistorialResponse;
import com.nexum.entity.IaConversacion;
import com.nexum.entity.IaConversacionContexto;
import com.nexum.entity.IaMensaje;
import com.nexum.exception.RecursoNoEncontradoException;
import com.nexum.exception.SolicitudInvalidaException;
import com.nexum.repository.IaConversacionRepository;
import com.nexum.repository.IaConversacionContextoRepository;
import com.nexum.repository.IaMensajeRepository;
import com.nexum.repository.CursoRepository;
import com.nexum.repository.LeccionRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class IaChatService {

    private final IaHistorialService historialService;
    private final AccesoService accesoService;
    private final IaConversacionRepository conversacionRepository;
    private final IaMensajeRepository mensajeRepository;
    private final IaConversacionContextoRepository contextoRepository;
    private final CursoRepository cursoRepository;
    private final LeccionRepository leccionRepository;
    private final AccesoCursoService accesoCursoService;

    private final GeminiService geminiService;
    private final SuscripcionIaService suscripcionIaService;
    private final SuscripcionIaRepository suscripcionRepository;
    private final ConsumoIaRepository consumoRepository;

    public IaChatService(
            IaHistorialService historialService,
            AccesoService accesoService,
            IaConversacionRepository conversacionRepository,
            IaMensajeRepository mensajeRepository,
            IaConversacionContextoRepository contextoRepository,
            CursoRepository cursoRepository,
            LeccionRepository leccionRepository,
            AccesoCursoService accesoCursoService,
            GeminiService geminiService,
            SuscripcionIaService suscripcionIaService,
            SuscripcionIaRepository suscripcionRepository,
            ConsumoIaRepository consumoRepository) {

        this.historialService = historialService;
        this.accesoService = accesoService;
        this.conversacionRepository = conversacionRepository;
        this.mensajeRepository = mensajeRepository;
        this.contextoRepository = contextoRepository;
        this.cursoRepository = cursoRepository;
        this.leccionRepository = leccionRepository;
        this.accesoCursoService = accesoCursoService;
        this.geminiService = geminiService;
        this.suscripcionIaService = suscripcionIaService;
        this.suscripcionRepository = suscripcionRepository;
        this.consumoRepository = consumoRepository;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> obtenerHistorial(
            UUID conversacionId,
            UUID cursoId,
            UUID leccionId) {

        UUID usuarioId =
                accesoService.obtenerIdUsuarioAutenticado();

        // Validar acceso al curso
        if (cursoId != null) {
            var curso = cursoRepository.findById(cursoId)
                .orElseThrow(() ->
                    new RecursoNoEncontradoException(
                        "Curso no encontrado."));

            accesoCursoService.exigir(curso);
        }

        // Validar acceso a la lección
        if (leccionId != null) {
            var leccion = leccionRepository.findById(leccionId)
                .orElseThrow(() ->
                    new RecursoNoEncontradoException(
                        "Lección no encontrada."));

            var cursoLeccion = leccion.getModulo().getCurso();

            accesoCursoService.exigir(cursoLeccion);

            if (cursoId != null
                    && !cursoId.equals(cursoLeccion.getId())) {

                throw new SolicitudInvalidaException(
                    "La lección no pertenece al curso indicado."
                );
            }
        }

        // Si es una conversación nueva, no hay historial
        if (conversacionId == null) {
            return List.of();
        }

        IaConversacion conversacion =
                conversacionRepository.findById(conversacionId)
                    .orElseThrow(() ->
                        new RecursoNoEncontradoException(
                            "Conversación no encontrada."));

        // Verificar que pertenece al usuario autenticado
        if (!conversacion.getUsuario().getId().equals(usuarioId)) {
            throw new RecursoNoEncontradoException(
                "Conversación no encontrada."
            );
        }

        // Verificar el contexto original
        IaConversacionContexto contexto =
                contextoRepository
                    .findFirstByConversacion_Id(conversacionId)
                    .orElse(null);

        UUID cursoGuardado =
                contexto != null && contexto.getCurso() != null
                    ? contexto.getCurso().getId()
                    : null;

        UUID leccionGuardada =
                contexto != null && contexto.getLeccion() != null
                    ? contexto.getLeccion().getId()
                    : null;

        if (!Objects.equals(cursoGuardado, cursoId)
                || !Objects.equals(leccionGuardada, leccionId)) {

            throw new SolicitudInvalidaException(
                "La conversación pertenece a otro contexto."
            );
        }

        List<IaMensaje> mensajes =
                mensajeRepository
                    .findByConversacion_IdOrderByFechaCreacionAsc(
                        conversacionId
                    );

        List<Map<String, Object>> historial =
                new ArrayList<>();

        // Utilizar como máximo los últimos 20 mensajes
        int inicio = Math.max(0, mensajes.size() - 20);

        for (int i = inicio; i < mensajes.size(); i++) {

            IaMensaje mensaje = mensajes.get(i);

            String rol;

            if ("USUARIO".equalsIgnoreCase(mensaje.getRol())
                    || "user".equalsIgnoreCase(mensaje.getRol())) {

                rol = "user";

            } else if (
                    "ASISTENTE".equalsIgnoreCase(mensaje.getRol())
                    || "assistant".equalsIgnoreCase(mensaje.getRol())) {

                rol = "model";

            } else {
                continue;
            }

            historial.add(
                Map.of(
                    "role", rol,
                    "parts", List.of(
                        Map.of("text", mensaje.getMensaje())
                    )
                )
            );
        }

        return historial;
    }

    @Transactional
    public UUID guardarConversacion(
            String pregunta,
            String respuesta,
            UUID cursoId,
            UUID leccionId,
            UUID conversacionId) {

        UUID usuarioId =
                accesoService.obtenerIdUsuarioAutenticado();

        IaHistorialResponse mensajeUsuario =
                historialService.crear(
                    new IaHistorialRequest(
                        usuarioId,
                        cursoId,
                        leccionId,
                        conversacionId,
                        "USUARIO",
                        pregunta
                    )
                );

        historialService.crear(
            new IaHistorialRequest(
                usuarioId,
                cursoId,
                leccionId,
                mensajeUsuario.conversacionId(),
                "ASISTENTE",
                respuesta
            )
        );

        return mensajeUsuario.conversacionId();
    }

    public record ResultadoChat(
            String respuesta,
            UUID conversacionId,
            int tokensConsumidos,
            int tokensDisponibles) {}

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ResultadoChat conversarConConsumo(
            String email, String pregunta, UUID cursoId,
            UUID leccionId, UUID conversacionId) {

        UUID usuarioId = accesoService.obtenerIdUsuarioAutenticado();
        var estado = suscripcionIaService.validarAccesoIa(email);

        SuscripcionIa suscripcion = suscripcionRepository
            .findByIdForUpdate(estado.suscripcionId())
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.FORBIDDEN, "Suscripción no encontrada."));

        LocalDate hoy = LocalDate.now(ZoneId.of("America/Lima"));
        if (!suscripcion.getUsuario().getId().equals(usuarioId)
                || !"NEXUM AI".equalsIgnoreCase(suscripcion.getPlan().getNombre())
                || !"ACTIVA".equalsIgnoreCase(suscripcion.getEstado())
                || hoy.isBefore(suscripcion.getFechaInicio())
                || suscripcion.getFechaFin() == null
                || !hoy.isBefore(suscripcion.getFechaFin())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "No tienes una suscripción vigente de NEXUM AI.");
        }

        int usados = consumoRepository.sumCreditosUsadosBySuscripcionId(
            suscripcion.getId());
        int saldo = Math.max(0, suscripcion.getCreditosAsignados() - usados);
        if (saldo == 0) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Has agotado los tokens de tu suscripción.");
        }

        var historial = obtenerHistorial(conversacionId, cursoId, leccionId);
        var resultado = geminiService.generarRespuestaConConsumo(
            pregunta.trim(), historial, saldo);

        var mensajeUsuario = historialService.crear(new IaHistorialRequest(
            usuarioId, cursoId, leccionId, conversacionId,
            "USUARIO", pregunta.trim()));
        var mensajeAsistente = historialService.crear(new IaHistorialRequest(
            usuarioId, cursoId, leccionId, mensajeUsuario.conversacionId(),
            "ASISTENTE", resultado.texto()));

        IaMensaje mensaje = mensajeRepository.findById(mensajeAsistente.id())
            .orElseThrow(() -> new IllegalStateException(
                "No se encontró el mensaje generado."));

        consumoRepository.save(ConsumoIa.builder()
            .suscripcion(suscripcion)
            .usuario(suscripcion.getUsuario())
            .mensaje(mensaje)
            .creditosUsados(resultado.tokensTotales())
            .build());

        return new ResultadoChat(resultado.texto(), mensajeUsuario.conversacionId(),
            resultado.tokensTotales(), Math.max(0, saldo - resultado.tokensTotales()));
    }
}