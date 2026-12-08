
export interface PlanIaResponse {
  id: string;
  nombre: string;
  precio: number;
  moneda: string;
  creditosPorPeriodo: number;
  periodo: string;
}

export interface EstadoSuscripcionIaResponse {
  suscripcionId: string | null;
  plan: string;
  estado: string;
  fechaInicio: string | null;
  fechaFin: string | null;
  tokensAsignados: number;
  tokensConsumidos: number;
  tokensDisponibles: number;
  renovacionAutomatica: boolean;
  puedeUsarIa: boolean;
}

export type MetodoPagoIa =
  | 'TARJETA'
  | 'YAPE'
  | 'PLIN'
  | 'TRANSFERENCIA';

export interface CompraSuscripcionIaRequest {
  metodo: MetodoPagoIa;
}

export interface CompraSuscripcionIaResponse {
  pagoId: string;
  suscripcionId: string;
  referencia: string;
  plan: string;
  monto: number;
  moneda: string;
  estado: string;
  tokensAsignados: number;
  fechaInicio: string;
  fechaFin: string;
}

export interface IaChatRequest {
  pregunta: string;
  cursoId: string | null;
  leccionId: string | null;
  conversacionId: string | null;
}

export interface IaChatResponse {
  respuesta: string;
  conversacionId: string;
  tokensConsumidos: number;
  tokensDisponibles: number;
}

export interface MensajeIa {
  id: string;
  rol: 'usuario' | 'asistente';
  contenido: string;
  fecha: string;
  tokensConsumidos?: number;
}

export interface ConversacionIaResponse {
  id: string;
  titulo: string;
  fechaCreacion: string;
}
export interface MensajeHistorialIaResponse {
  id: string;
  usuarioId: string;
  conversacionId: string;
  cursoId: string | null;
  leccionId: string | null;
  rol: 'USUARIO' | 'ASISTENTE';
  mensaje: string;
  fechaCreacion: string;
}
