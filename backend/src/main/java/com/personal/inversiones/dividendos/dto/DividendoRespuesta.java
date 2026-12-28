package com.personal.inversiones.dividendos.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Dividendo registrado, con el monto neto calculado por el backend (04-contratos-api §12.1).
 */
public record DividendoRespuesta(
		Long id,
		Long activoId,
		String simbolo,
		String nombreActivo,
		LocalDate fechaDividendo,
		BigDecimal montoBruto,
		BigDecimal retencion,
		BigDecimal otrosCargos,
		BigDecimal montoNeto,
		boolean reinvertido,
		String comentario) {
}
