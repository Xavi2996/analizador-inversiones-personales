package com.personal.inversiones.dividendos.servicio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.personal.inversiones.activos.modelo.Activo;
import com.personal.inversiones.activos.modelo.TipoActivo;
import com.personal.inversiones.activos.servicio.ActivoServicio;
import com.personal.inversiones.compartido.error.DatosInvalidosExcepcion;
import com.personal.inversiones.compartido.error.ErrorCampo;
import com.personal.inversiones.compartido.error.RecursoNoEncontradoExcepcion;
import com.personal.inversiones.dividendos.dto.CrearDividendoSolicitud;
import com.personal.inversiones.dividendos.dto.DividendoRespuesta;
import com.personal.inversiones.dividendos.dto.ListaDividendosRespuesta;
import com.personal.inversiones.dividendos.modelo.Dividendo;
import com.personal.inversiones.dividendos.repositorio.DividendoRepositorio;

@Service
public class DividendoServicio {

	public static final String DIVIDENDO_NO_ENCONTRADO = "DIVIDENDO_NO_ENCONTRADO";

	/** Montos en USD: se devuelven con 2 decimales. */
	private static final int ESCALA_MONTO = 2;
	private static final int ESCALA_PORCENTAJE = 2;
	private static final BigDecimal CIEN = BigDecimal.valueOf(100);

	private final DividendoRepositorio dividendoRepositorio;
	private final ActivoServicio activoServicio;
	private final Clock clock;

	public DividendoServicio(DividendoRepositorio dividendoRepositorio, ActivoServicio activoServicio, Clock clock) {
		this.dividendoRepositorio = dividendoRepositorio;
		this.activoServicio = activoServicio;
		this.clock = clock;
	}

	/**
	 * Orden de validación: datos de la solicitud (400), activo existente (404) y tipo de activo (400).
	 * No se valida la tenencia: un dividendo puede cobrarse después de vender toda la posición.
	 * {@code reinvertido} es informativo y no crea ninguna compra (SPEC 005 §3.2).
	 */
	@Transactional
	public DividendoRespuesta registrar(CrearDividendoSolicitud solicitud) {
		validar(solicitud);
		Activo activo = activoServicio.buscar(solicitud.activoId());
		validarTipoActivo(activo);
		// Sin redondeo: la entrada admite como máximo 2 decimales. Coincide con ck_dividendo_monto_neto.
		BigDecimal montoNeto = solicitud.montoBruto()
				.subtract(solicitud.retencion())
				.subtract(solicitud.otrosCargos());
		Dividendo dividendo = new Dividendo(activo, solicitud.fechaDividendo(), solicitud.montoBruto(),
				solicitud.retencion(), solicitud.otrosCargos(), montoNeto, solicitud.reinvertido(),
				solicitud.comentario());
		return aRespuesta(dividendoRepositorio.save(dividendo));
	}

	/**
	 * Historial por fecha e id descendentes. Cada porcentaje se calcula y redondea por separado sobre los
	 * totales sin redondear: no se ajustan para sumar 100 (SPEC 005 §3.2).
	 */
	@Transactional(readOnly = true)
	public ListaDividendosRespuesta listar() {
		List<Dividendo> dividendos = dividendoRepositorio.listarConActivo();
		BigDecimal totalMontoBruto = sumar(dividendos, Dividendo::getMontoBruto);
		BigDecimal totalRetencion = sumar(dividendos, Dividendo::getRetencion);
		BigDecimal totalOtrosCargos = sumar(dividendos, Dividendo::getOtrosCargos);
		BigDecimal totalMontoNeto = sumar(dividendos, Dividendo::getMontoNeto);
		return new ListaDividendosRespuesta(
				dividendos.stream().map(DividendoServicio::aRespuesta).toList(),
				monto(totalMontoBruto),
				monto(totalRetencion),
				monto(totalOtrosCargos),
				monto(totalMontoNeto),
				porcentaje(totalMontoNeto, totalMontoBruto),
				porcentaje(totalRetencion.add(totalOtrosCargos), totalMontoBruto),
				dividendos.size());
	}

	@Transactional(readOnly = true)
	public DividendoRespuesta obtener(Long id) {
		return dividendoRepositorio.buscarConActivo(id)
				.map(DividendoServicio::aRespuesta)
				.orElseThrow(() -> new RecursoNoEncontradoExcepcion(DIVIDENDO_NO_ENCONTRADO,
						"No existe el dividendo solicitado."));
	}

	private static BigDecimal sumar(List<Dividendo> dividendos, Function<Dividendo, BigDecimal> valor) {
		return dividendos.stream().map(valor).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	/**
	 * Reglas que Bean Validation no cubre: la fecha depende del reloj de negocio (01-modelo-funcional §17)
	 * y los descuentos se comparan con el monto bruto.
	 */
	private void validar(CrearDividendoSolicitud solicitud) {
		List<ErrorCampo> errores = new ArrayList<>();
		if (solicitud.fechaDividendo().isAfter(LocalDate.now(clock))) {
			errores.add(new ErrorCampo("fechaDividendo", "No puede ser una fecha futura."));
		}
		if (solicitud.retencion().add(solicitud.otrosCargos()).compareTo(solicitud.montoBruto()) > 0) {
			errores.add(new ErrorCampo("montoBruto",
					"La retención y los otros cargos no pueden superar el monto bruto."));
		}
		if (!errores.isEmpty()) {
			throw new DatosInvalidosExcepcion(errores);
		}
	}

	private static void validarTipoActivo(Activo activo) {
		if (activo.getTipoActivo() == TipoActivo.CRIPTOMONEDA) {
			throw new DatosInvalidosExcepcion(
					List.of(new ErrorCampo("activoId", "Solo las acciones y los ETF reciben dividendos.")));
		}
	}

	private static DividendoRespuesta aRespuesta(Dividendo dividendo) {
		Activo activo = dividendo.getActivo();
		return new DividendoRespuesta(
				dividendo.getId(),
				activo.getId(),
				activo.getSimbolo(),
				activo.getNombre(),
				dividendo.getFechaDividendo(),
				monto(dividendo.getMontoBruto()),
				monto(dividendo.getRetencion()),
				monto(dividendo.getOtrosCargos()),
				monto(dividendo.getMontoNeto()),
				dividendo.isReinvertido(),
				dividendo.getComentario());
	}

	/** La entrada admite como máximo 2 decimales, así que cambiar la escala no redondea. */
	private static BigDecimal monto(BigDecimal valor) {
		return valor.setScale(ESCALA_MONTO, RoundingMode.HALF_UP);
	}

	/** {@code parte / total × 100} con 2 decimales HALF_UP; 0 si el total es cero. */
	private static BigDecimal porcentaje(BigDecimal parte, BigDecimal total) {
		if (total.signum() == 0) {
			return BigDecimal.ZERO.setScale(ESCALA_PORCENTAJE);
		}
		return parte.multiply(CIEN).divide(total, ESCALA_PORCENTAJE, RoundingMode.HALF_UP);
	}

}
