/**
 * Contratos de /api/v1/dividendos (documentacion/04-contratos-api.md §12).
 * El monto neto, los totales, los porcentajes y el conteo los calcula el backend;
 * el frontend solo los muestra.
 */

export interface Dividendo {
  id: number;
  activoId: number;
  simbolo: string;
  nombreActivo: string;
  /** Formato AAAA-MM-DD. */
  fechaDividendo: string;
  montoBruto: number;
  retencion: number;
  otrosCargos: number;
  /** Monto bruto − retención − otros cargos. */
  montoNeto: number;
  /** Informativo: no indica si la compra de reinversión ya está registrada. */
  reinvertido: boolean;
  comentario: string | null;
}

/** Cuerpo de POST /dividendos. No incluye el monto neto: lo calcula el backend. */
export interface CrearDividendo {
  /** Activo de tipo ACCION o ETF. */
  activoId: number;
  /** Formato AAAA-MM-DD. */
  fechaDividendo: string;
  montoBruto: number;
  retencion: number;
  otrosCargos: number;
  /** Ausente equivale a false. */
  reinvertido?: boolean;
  comentario?: string | null;
}

/** Sin dividendos, la lista está vacía y los totales, los porcentajes y el conteo valen 0. */
export interface ListaDividendos {
  /** Ordenados por fecha y, a igual fecha, por id, ambos descendentes (lo garantiza el backend). */
  dividendos: Dividendo[];
  totalMontoBruto: number;
  totalRetencion: number;
  totalOtrosCargos: number;
  totalMontoNeto: number;
  /** Se redondea por separado de `porcentajeDescuentos`: ambos pueden sumar 100.01. */
  porcentajeMontoNeto: number;
  porcentajeDescuentos: number;
  conteo: number;
}
