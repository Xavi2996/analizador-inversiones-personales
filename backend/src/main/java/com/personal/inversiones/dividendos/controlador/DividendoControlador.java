package com.personal.inversiones.dividendos.controlador;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.personal.inversiones.dividendos.dto.CrearDividendoSolicitud;
import com.personal.inversiones.dividendos.dto.DividendoRespuesta;
import com.personal.inversiones.dividendos.dto.ListaDividendosRespuesta;
import com.personal.inversiones.dividendos.servicio.DividendoServicio;

import jakarta.validation.Valid;

/**
 * En el MVP los dividendos no se editan ni se eliminan: no existen PUT ni DELETE.
 */
@RestController
@RequestMapping("/api/v1/dividendos")
public class DividendoControlador {

	private final DividendoServicio dividendoServicio;

	public DividendoControlador(DividendoServicio dividendoServicio) {
		this.dividendoServicio = dividendoServicio;
	}

	@PostMapping
	public ResponseEntity<DividendoRespuesta> registrar(@Valid @RequestBody CrearDividendoSolicitud solicitud) {
		return ResponseEntity.status(HttpStatus.CREATED).body(dividendoServicio.registrar(solicitud));
	}

	@GetMapping
	public ListaDividendosRespuesta listar() {
		return dividendoServicio.listar();
	}

	@GetMapping("/{id}")
	public DividendoRespuesta obtener(@PathVariable Long id) {
		return dividendoServicio.obtener(id);
	}

}
