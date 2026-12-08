
package com.nexum.controller;

import com.nexum.service.IaChatService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/ia/chat")
public class IaChatController {

    private final IaChatService iaChatService;

    public IaChatController(IaChatService iaChatService) {
        this.iaChatService = iaChatService;
    }

    public record ChatRequest(
            String pregunta,
            UUID cursoId,
            UUID leccionId,
            UUID conversacionId
    ) {}

    @PostMapping
    public ResponseEntity<?> conversar(
            @RequestBody ChatRequest solicitud,
            Authentication authentication) {

        // Validar autenticación
        if (authentication == null
                || !authentication.isAuthenticated()) {

            return ResponseEntity.status(401).body(
                Map.of(
                    "error",
                    "Usuario no autenticado."
                )
            );
        }

        String pregunta = solicitud.pregunta();

        // Validar pregunta vacía
        if (pregunta == null || pregunta.isBlank()) {

            return ResponseEntity.badRequest().body(
                Map.of(
                    "error",
                    "La pregunta no puede estar vacía."
                )
            );
        }

        // Validar longitud máxima
        if (pregunta.length() > 2000) {

            return ResponseEntity.badRequest().body(
                Map.of(
                    "error",
                    "La pregunta supera los 2000 caracteres."
                )
            );
        }

        try {

            // Procesar consulta y registrar consumo real
            IaChatService.ResultadoChat resultado =
                iaChatService.conversarConConsumo(
                    authentication.getName(),
                    pregunta.trim(),
                    solicitud.cursoId(),
                    solicitud.leccionId(),
                    solicitud.conversacionId()
                );

            // Devolver respuesta y saldo actualizado
            return ResponseEntity.ok(resultado);

        } catch (RestClientResponseException e) {

            System.err.println(
                "Error HTTP de Gemini: "
                + e.getStatusCode()
            );

            return ResponseEntity.status(502).body(
                Map.of(
                    "error",
                    "No se pudo obtener una respuesta de Gemini."
                )
            );

        } catch (RestClientException e) {

            System.err.println(
                "Error de conexión con Gemini: "
                + e.getClass().getSimpleName()
            );

            return ResponseEntity.status(502).body(
                Map.of(
                    "error",
                    "No se pudo conectar con Gemini."
                )
            );
        }
    }
}
