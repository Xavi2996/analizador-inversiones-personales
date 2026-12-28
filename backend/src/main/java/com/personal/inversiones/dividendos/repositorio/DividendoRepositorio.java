package com.personal.inversiones.dividendos.repositorio;

import org.springframework.data.jpa.repository.JpaRepository;

import com.personal.inversiones.dividendos.modelo.Dividendo;

public interface DividendoRepositorio extends JpaRepository<Dividendo, Long> {

	boolean existsByActivoId(Long activoId);

}
