package com.personal.inversiones.dividendos.repositorio;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.personal.inversiones.dividendos.modelo.Dividendo;

public interface DividendoRepositorio extends JpaRepository<Dividendo, Long> {

	boolean existsByActivoId(Long activoId);

	/** Historial completo con su activo, por fecha descendente y, a igual fecha, por id descendente. */
	@Query("""
			SELECT d FROM Dividendo d JOIN FETCH d.activo
			ORDER BY d.fechaDividendo DESC, d.id DESC
			""")
	List<Dividendo> listarConActivo();

	@Query("SELECT d FROM Dividendo d JOIN FETCH d.activo WHERE d.id = :id")
	Optional<Dividendo> buscarConActivo(@Param("id") Long id);

}
