
package com.nexum.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class GeminiService {

    private final RestClient restClient;

    private static final int MAX_TOKENS_SALIDA = 2048;
    private static final int MIN_TOKENS_SALIDA = 128;

    @Value("${gemini.api.key}")
    private String apiKey;

    @Value("${gemini.api.url}")
    private String apiUrl;

    @Value("${gemini.api.model}")
    private String model;

    public GeminiService() {
        this.restClient = RestClient.create();
    }

    public record RespuestaGemini(
            String texto,
            int tokensEntrada,
            int tokensSalida,
            int tokensTotales
    ) {}

    // Consulta individual sin historial
    public String generarRespuesta(String pregunta) {
        return generarRespuesta(pregunta, List.of());
    }

    // Consulta con memoria conversacional
    public String generarRespuesta(
            String pregunta,
            List<Map<String, Object>> historial) {

        return generarRespuestaConConsumo(
            pregunta, historial
        ).texto();
    }

    // Mantener compatibilidad con métodos anteriores
    public RespuestaGemini generarRespuestaConConsumo(
            String pregunta,
            List<Map<String, Object>> historial) {

        return generarRespuestaConConsumo(
            pregunta,
            historial,
            Integer.MAX_VALUE
        );
    }

    // Nueva consulta con presupuesto de tokens
    public RespuestaGemini generarRespuestaConConsumo(
            String pregunta,
            List<Map<String, Object>> historial,
            int tokensDisponibles) {

        if (tokensDisponibles <= 0) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Has agotado los tokens de tu suscripción."
            );
        }

        String instrucciones = """
                Eres el asistente académico de NEXUM.
                Tu objetivo es ayudar a los estudiantes
                a comprender los temas de sus cursos.

                Responde en español, de forma clara,
                educativa y organizada.

                Utiliza el historial de la conversación
                para comprender las preguntas del estudiante.

                No inventes información.
                Si no conoces una respuesta, indícalo.
                """;

        List<Map<String, Object>> contents =
                new ArrayList<>();

        // Agregar mensajes anteriores
        if (historial != null) {
            contents.addAll(historial);
        }

        // Agregar la nueva pregunta
        contents.add(
            Map.of(
                "role", "user",
                "parts", List.of(
                    Map.of("text", pregunta)
                )
            )
        );

        Map<String, Object> body = new HashMap<>();

        body.put(
            "systemInstruction",
            Map.of(
                "parts", List.of(
                    Map.of("text", instrucciones)
                )
            )
        );

        body.put("contents", contents);

        // Contar tokens antes de generar contenido
        int tokensEntrada = contarTokens(body);

        int presupuestoSalida =
                tokensDisponibles - tokensEntrada;

        // Validar presupuesto mínimo
        if (presupuestoSalida < MIN_TOKENS_SALIDA) {

            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "No tienes suficientes tokens para "
                + "procesar esta consulta."
            );
        }

        // Limitar la generación según el saldo
        int maxTokensSalida = Math.min(
            MAX_TOKENS_SALIDA,
            presupuestoSalida
        );

        body.put(
            "generationConfig",
            Map.of(
                "maxOutputTokens", maxTokensSalida,
                "candidateCount", 1
            )
        );

        // Consultar a Gemini
        Map<?, ?> respuesta = restClient.post()
            .uri(apiUrl + "/models/" + model
                + ":generateContent")
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .body(body)
            .retrieve()
            .body(Map.class);

        if (respuesta == null) {
            throw new IllegalStateException(
                "Gemini no devolvió una respuesta."
            );
        }

        if (respuesta.get("candidates")
                instanceof List<?> candidates
                && !candidates.isEmpty()
                && candidates.get(0)
                    instanceof Map<?, ?> candidate
                && candidate.get("content")
                    instanceof Map<?, ?> content
                && content.get("parts")
                    instanceof List<?> parts) {

            StringBuilder texto = new StringBuilder();

            for (Object item : parts) {

                if (item instanceof Map<?, ?> part
                        && !Boolean.TRUE.equals(
                            part.get("thought")
                        )
                        && part.get("text")
                            instanceof String fragmento) {

                    texto.append(fragmento);
                }
            }

            if (!texto.isEmpty()) {

                if (!(respuesta.get("usageMetadata")
                        instanceof Map<?, ?> uso)
                        || !(uso.get("totalTokenCount")
                            instanceof Number total)
                        || total.intValue() <= 0) {

                    throw new IllegalStateException(
                        "Gemini no devolvió un consumo "
                        + "válido de tokens."
                    );
                }

                int entrada =
                    uso.get("promptTokenCount")
                        instanceof Number n
                            ? n.intValue() : 0;

                int salida =
                    uso.get("candidatesTokenCount")
                        instanceof Number n
                            ? n.intValue() : 0;

                return new RespuestaGemini(
                    texto.toString(),
                    entrada,
                    salida,
                    total.intValue()
                );
            }
        }

        throw new IllegalStateException(
            "Gemini no generó contenido de texto."
        );
    }

    // Contar tokens de entrada mediante Gemini
    private int contarTokens(
            Map<String, Object> solicitud) {

        Map<String, Object> generateRequest =
                new HashMap<>(solicitud);

        generateRequest.put(
            "model",
            "models/" + model
        );

        Map<String, Object> body = Map.of(
            "generateContentRequest",
            generateRequest
        );

        Map<?, ?> respuesta = restClient.post()
            .uri(apiUrl + "/models/" + model
                + ":countTokens")
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .body(body)
            .retrieve()
            .body(Map.class);

        if (respuesta == null
                || !(respuesta.get("totalTokens")
                    instanceof Number total)
                || total.intValue() <= 0) {

            throw new IllegalStateException(
                "No se pudo calcular el consumo "
                + "de tokens de entrada."
            );
        }

        return total.intValue();
    }
}
