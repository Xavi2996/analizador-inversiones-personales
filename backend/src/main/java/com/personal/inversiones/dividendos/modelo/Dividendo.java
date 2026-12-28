package com.personal.inversiones.dividendos.modelo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import com.personal.inversiones.activos.modelo.Activo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

/**
 * Dinero recibido por mantener un activo (01-modelo-funcional §6).
 * Los valores llegan validados y normalizados desde el servicio, que también calcula el monto neto.
 * El indicador de reinversión es informativo. En el MVP un dividendo no se edita ni se elimina.
 */
@Entity
@Table(name = "dividendo")
public class Dividendo {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "activo_id", nullable = false, updatable = false)
	private Activo activo;

	@Column(name = "fecha_dividendo", nullable = false, updatable = false)
	private LocalDate fechaDividendo;

	@Column(name = "monto_bruto", nullable = false, updatable = false, precision = 19, scale = 6)
	private BigDecimal montoBruto;

	@Column(nullable = false, updatable = false, precision = 19, scale = 6)
	private BigDecimal retencion;

	@Column(name = "otros_cargos", nullable = false, updatable = false, precision = 19, scale = 6)
	private BigDecimal otrosCargos;

	@Column(name = "monto_neto", nullable = false, updatable = false, precision = 19, scale = 6)
	private BigDecimal montoNeto;

	@Column(nullable = false, updatable = false)
	private boolean reinvertido;

	@Column(columnDefinition = "TEXT", updatable = false)
	private String comentario;

	@Column(name = "fecha_creacion", nullable = false, updatable = false)
	private OffsetDateTime fechaCreacion;

	@Column(name = "fecha_actualizacion", nullable = false)
	private OffsetDateTime fechaActualizacion;

	protected Dividendo() {
	}

	public Dividendo(Activo activo, LocalDate fechaDividendo, BigDecimal montoBruto, BigDecimal retencion,
			BigDecimal otrosCargos, BigDecimal montoNeto, boolean reinvertido, String comentario) {
		this.activo = activo;
		this.fechaDividendo = fechaDividendo;
		this.montoBruto = montoBruto;
		this.retencion = retencion;
		this.otrosCargos = otrosCargos;
		this.montoNeto = montoNeto;
		this.reinvertido = reinvertido;
		this.comentario = comentario;
	}

	@PrePersist
	void alCrear() {
		OffsetDateTime ahora = OffsetDateTime.now();
		fechaCreacion = ahora;
		fechaActualizacion = ahora;
	}

	@PreUpdate
	void alActualizar() {
		fechaActualizacion = OffsetDateTime.now();
	}

	public Long getId() {
		return id;
	}

	public Activo getActivo() {
		return activo;
	}

	public LocalDate getFechaDividendo() {
		return fechaDividendo;
	}

	public BigDecimal getMontoBruto() {
		return montoBruto;
	}

	public BigDecimal getRetencion() {
		return retencion;
	}

	public BigDecimal getOtrosCargos() {
		return otrosCargos;
	}

	public BigDecimal getMontoNeto() {
		return montoNeto;
	}

	public boolean isReinvertido() {
		return reinvertido;
	}

	public String getComentario() {
		return comentario;
	}

}
