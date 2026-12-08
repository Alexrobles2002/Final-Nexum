
import {
  HttpClient,
  HttpErrorResponse
} from '@angular/common/http';

import {
  inject,
  Injectable
} from '@angular/core';

import { Observable } from 'rxjs';

import { API_BASE_URL } from './api.config';

import {
  PlanIaResponse,
  EstadoSuscripcionIaResponse,
  MetodoPagoIa,
  CompraSuscripcionIaRequest,
  CompraSuscripcionIaResponse,
  IaChatRequest,
  IaChatResponse, ConversacionIaResponse, MensajeHistorialIaResponse
} from './nexum-ai.models';

@Injectable({
  providedIn: 'root'
})
export class NexumAiService {

  private readonly http = inject(HttpClient);

  private readonly apiUrl = API_BASE_URL;

  // Consultar los planes de IA disponibles
  obtenerPlanes(): Observable<PlanIaResponse[]> {

    return this.http.get<PlanIaResponse[]>(
      `${this.apiUrl}/planes-ia`
    );

  }

  // Consultar el estado de la suscripción
  consultarMiEstado(): Observable<EstadoSuscripcionIaResponse> {

    return this.http.get<EstadoSuscripcionIaResponse>(
      `${this.apiUrl}/suscripciones-ia/mi-estado`,
      { params: { _t: Date.now().toString() } }
    );

  }

  // Comprar o renovar una suscripción
  comprarSuscripcion(
    metodo: MetodoPagoIa
  ): Observable<CompraSuscripcionIaResponse> {

    const solicitud: CompraSuscripcionIaRequest = {
      metodo
    };

    return this.http.post<CompraSuscripcionIaResponse>(
      `${this.apiUrl}/suscripciones-ia/comprar`,
      solicitud
    );

  }

  // Enviar una pregunta al asistente de IA
  conversar(
    pregunta: string,
    conversacionId: string | null = null,
    cursoId: string | null = null,
    leccionId: string | null = null
  ): Observable<IaChatResponse> {

    const solicitud: IaChatRequest = {
      pregunta: pregunta.trim(),
      cursoId,
      leccionId,
      conversacionId
    };

    return this.http.post<IaChatResponse>(
      `${this.apiUrl}/ia/chat`,
      solicitud
    );

  }

  listarConversaciones(): Observable<ConversacionIaResponse[]> {
    return this.http.get<ConversacionIaResponse[]>(`${this.apiUrl}/historial-ia/conversaciones`, { params: { _t: Date.now().toString() } });
  }
  obtenerMensajes(id: string): Observable<MensajeHistorialIaResponse[]> {
    return this.http.get<MensajeHistorialIaResponse[]>(`${this.apiUrl}/historial-ia/conversaciones/${encodeURIComponent(id)}/mensajes`, { params: { _t: Date.now().toString() } });
  }
  renombrarConversacion(id: string, titulo: string): Observable<unknown> {
    return this.http.patch(`${this.apiUrl}/historial-ia/conversaciones/${encodeURIComponent(id)}`, { titulo });
  }
  eliminarConversacion(id: string): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/historial-ia/conversaciones/${encodeURIComponent(id)}`);
  }

  // Obtener un mensaje de error comprensible
  obtenerMensajeError(error: unknown): string {

    if (!(error instanceof HttpErrorResponse)) {
      return 'Ocurrió un error inesperado.';
    }

    if (error.status === 0) {
      return 'No se pudo conectar con NEXUM. Verifica que el servidor esté disponible.';
    }

    const respuesta = error.error;

    if (typeof respuesta?.message === 'string'
        && respuesta.message.trim()) {
      return respuesta.message;
    }

    if (typeof respuesta?.error === 'string'
        && respuesta.error.trim()) {
      return respuesta.error;
    }

    switch (error.status) {

      case 400:
        return 'La solicitud no es válida.';

      case 401:
        return 'Tu sesión ha expirado. Inicia sesión nuevamente.';

      case 403:
        return 'No tienes acceso a NEXUM AI en este momento.';

      case 404:
        return 'No se encontró el recurso solicitado.';

      case 409:
        return 'La solicitud presenta un conflicto con tu suscripción actual.';

      case 429:
        return 'Demasiadas solicitudes. Inténtalo más tarde.';

      case 502:
        return 'No se pudo obtener una respuesta de la inteligencia artificial.';

      default:
        return 'Ocurrió un error. Inténtalo nuevamente.';

    }

  }

}
