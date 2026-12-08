package com.nexum.service;

import com.nexum.dto.IaHistorialRequest;
import com.nexum.dto.IaHistorialResponse;

import java.util.List;
import java.util.UUID;

public interface IaHistorialService {
    IaHistorialResponse crear(IaHistorialRequest request);
    List<IaHistorialResponse> listar(UUID usuarioId, UUID cursoId, UUID leccionId);
    IaHistorialResponse obtenerPorId(UUID id);
    IaHistorialResponse actualizar(UUID id, IaHistorialRequest request);
    void eliminar(UUID id);
    record ConversacionResponse(UUID id, String titulo, java.time.LocalDateTime fechaCreacion) {}
    List<ConversacionResponse> listarMisConversaciones();
    List<IaHistorialResponse> obtenerMisMensajes(UUID conversacionId);

    record RenombrarRequest(String titulo) {}
    ConversacionResponse renombrarConversacion(UUID id, String titulo);
    void eliminarConversacion(UUID id);
}