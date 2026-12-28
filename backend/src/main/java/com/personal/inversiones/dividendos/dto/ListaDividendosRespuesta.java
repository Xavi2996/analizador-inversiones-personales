package com.personal.inversiones.dividendos.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Historial de dividendos con los totales y porcentajes calculados por el backend (04-contratos-api §12.2).
 * Sin dividendos, la lista está vacía, los totales y porcentajes valen 0.00 y el conteo 0.
 */
public record ListaDividendosRespuesta(
		List<DividendoRespuesta> dividendos,
		BigDecimal totalMontoBruto,
		BigDecimal totalRetencion,
		BigDecimal totalOtrosCargos,
		BigDecimal totalMontoNeto,
		BigDecimal porcentajeMontoNeto,
		BigDecimal porcentajeDescuentos,
		long conteo) {
}
