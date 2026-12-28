package com.personal.inversiones.dividendos.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * El monto neto no forma parte de la solicitud: lo calcula el backend y, si llega, se ignora.
 * Al construir la solicitud, el comentario se recorta (vacío → null) y {@code reinvertido} ausente
 * equivale a {@code false}. La fecha no futura, el tipo de activo y "retención + otros cargos ≤ bruto"
 * los valida el servicio.
 */
public record CrearDividendoSolicitud(
		@NotNull(message = "Es obligatorio.")
		Long activoId,

		@NotNull(message = "Es obligatorio.")
		LocalDate fechaDividendo,

		@NotNull(message = "Es obligatorio.")
		@DecimalMin(value = "0", inclusive = false, message = "Debe ser mayor que cero.")
		@Digits(integer = 13, fraction = 2, message = "Admite como máximo 2 decimales y 13 dígitos enteros.")
		BigDecimal montoBruto,

		@NotNull(message = "Es obligatorio.")
		@DecimalMin(value = "0", message = "No puede ser negativo.")
		@Digits(integer = 13, fraction = 2, message = "Admite como máximo 2 decimales y 13 dígitos enteros.")
		BigDecimal retencion,

		@NotNull(message = "Es obligatorio.")
		@DecimalMin(value = "0", message = "No puede ser negativo.")
		@Digits(integer = 13, fraction = 2, message = "Admite como máximo 2 decimales y 13 dígitos enteros.")
		BigDecimal otrosCargos,

		Boolean reinvertido,

		@Size(max = 500, message = "Admite como máximo 500 caracteres.")
		String comentario) {

	public CrearDividendoSolicitud {
		reinvertido = reinvertido != null && reinvertido;
		comentario = normalizarTextoOpcional(comentario);
	}

	private static String normalizarTextoOpcional(String texto) {
		if (texto == null) {
			return null;
		}
		String limpio = texto.strip();
		return limpio.isEmpty() ? null : limpio;
	}

}
