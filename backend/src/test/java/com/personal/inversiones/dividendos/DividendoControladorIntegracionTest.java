package com.personal.inversiones.dividendos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.personal.inversiones.activos.modelo.Activo;
import com.personal.inversiones.activos.modelo.Moneda;
import com.personal.inversiones.activos.modelo.TipoActivo;
import com.personal.inversiones.activos.repositorio.ActivoRepositorio;
import com.personal.inversiones.compartido.PruebaIntegracion;
import com.personal.inversiones.dividendos.modelo.Dividendo;
import com.personal.inversiones.dividendos.repositorio.DividendoRepositorio;
import com.personal.inversiones.transacciones.repositorio.TransaccionRepositorio;

class DividendoControladorIntegracionTest extends PruebaIntegracion {

	private static final String RUTA = "/api/v1/dividendos";
	private static final String FECHA = "2026-09-26";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ActivoRepositorio activoRepositorio;

	@Autowired
	private DividendoRepositorio dividendoRepositorio;

	@Autowired
	private TransaccionRepositorio transaccionRepositorio;

	@Autowired
	private Clock clock;

	/** Sin transacciones ni referidos: la tenencia no se valida (SPEC 005 §3.2). */
	private Long ivv;

	@BeforeEach
	void crearActivo() {
		ivv = crearActivo("IVV", "iShares Core S&P 500 ETF", TipoActivo.ETF);
	}

	// --- Cálculo del monto neto (SPEC 005 §3.2) ---

	@Test
	void registrarCalculaElMontoNeto() throws Exception {
		registrar("""
				{"activoId": %d, "fechaDividendo": "2026-09-26", "montoBruto": 1.42, "retencion": 0.43,
				 "otrosCargos": 0.00, "comentario": "  Dividendo trimestral  "}
				""".formatted(ivv))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.activoId").value(ivv))
				.andExpect(jsonPath("$.simbolo").value("IVV"))
				.andExpect(jsonPath("$.nombreActivo").value("iShares Core S&P 500 ETF"))
				.andExpect(jsonPath("$.fechaDividendo").value("2026-09-26"))
				.andExpect(jsonPath("$.montoBruto").value(1.42))
				.andExpect(jsonPath("$.retencion").value(0.43))
				.andExpect(jsonPath("$.otrosCargos").value(0.0))
				.andExpect(jsonPath("$.montoNeto").value(0.99))
				.andExpect(jsonPath("$.reinvertido").value(false))
				.andExpect(jsonPath("$.comentario").value("Dividendo trimestral"))
				.andExpect(jsonPath("$.fechaCreacion").doesNotExist())
				.andExpect(jsonPath("$.fechaActualizacion").doesNotExist());

		assertThat(guardado().getMontoNeto()).isEqualByComparingTo("0.99");
	}

	@Test
	void registrarDevuelveLosMontosConDosDecimales() throws Exception {
		registrar(dividendo("10", "3", "0"))
				.andExpect(status().isCreated())
				.andExpect(result -> assertThat(result.getResponse().getContentAsString())
						.contains("\"montoBruto\":10.00", "\"retencion\":3.00", "\"otrosCargos\":0.00",
								"\"montoNeto\":7.00"));
	}

	@Test
	void registrarIgnoraElMontoNetoEnviado() throws Exception {
		registrar("""
				{"activoId": %d, "fechaDividendo": "2026-09-26", "montoBruto": 1.42, "retencion": 0.43,
				 "otrosCargos": 0.00, "montoNeto": 999.99}
				""".formatted(ivv))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.montoNeto").value(0.99));

		assertThat(guardado().getMontoNeto()).isEqualByComparingTo("0.99");
	}

	@Test
	void montoNetoPuedeSerCero() throws Exception {
		registrar(dividendo("1.00", "0.70", "0.30"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.montoNeto").value(0.0));
	}

	@Test
	void registrarConDescuentosMayoresQueElBrutoDevuelve400() throws Exception {
		registrar(dividendo("1.00", "0.70", "0.31"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"))
				.andExpect(jsonPath("$.erroresCampos.length()").value(1))
				.andExpect(jsonPath("$.erroresCampos[0].campo").value("montoBruto"))
				.andExpect(jsonPath("$.erroresCampos[0].mensaje")
						.value("La retención y los otros cargos no pueden superar el monto bruto."));
		assertThat(dividendoRepositorio.count()).isZero();
	}

	// --- Reinversión informativa ---

	@Test
	void registrarReinvertidoLoGuardaYNoCreaTransacciones() throws Exception {
		registrar(dividendoConReinvertido("true"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.reinvertido").value(true));

		assertThat(guardado().isReinvertido()).isTrue();
		assertThat(transaccionRepositorio.count()).isZero();
	}

	@Test
	void registrarConReinvertidoNuloEquivaleAFalse() throws Exception {
		registrar(dividendoConReinvertido("null"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.reinvertido").value(false));
	}

	@Test
	void registrarNoCambiaOtrosRecursos() throws Exception {
		enviar("/api/v1/aportes", """
				{"fechaAporte": "2026-09-01", "montoAportado": 250.00, "montoNetoBroker": 243.33}
				""").andExpect(status().isCreated());
		enviar("/api/v1/transacciones", """
				{"activoId": %d, "tipoTransaccion": "COMPRA", "fechaTransaccion": "2026-09-02",
				 "cantidad": 0.1, "precioUnitario": 770, "comision": 0.15}
				""".formatted(ivv)).andExpect(status().isCreated());
		enviar("/api/v1/referidos", """
				{"activoId": %d, "fechaReferido": "2026-09-03", "origen": "Hapi", "cantidad": 0.01,
				 "precioAlRecibir": 770}
				""".formatted(ivv)).andExpect(status().isCreated());
		List<String> rutas = List.of("/api/v1/aportes", "/api/v1/transacciones", "/api/v1/referidos",
				"/api/v1/transacciones/disponible?activoId=" + ivv + "&fecha=2026-09-30");
		List<String> antes = consultar(rutas);

		registrar(dividendoConReinvertido("true")).andExpect(status().isCreated());

		assertThat(consultar(rutas)).isEqualTo(antes);
	}

	// --- Activo ---

	@Test
	void registrarConCriptomonedaDevuelve400() throws Exception {
		Long btc = crearActivo("BTC", "Bitcoin", TipoActivo.CRIPTOMONEDA);
		registrar(dividendo(btc, FECHA, "1.42", "0.43", "0.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"))
				.andExpect(jsonPath("$.erroresCampos.length()").value(1))
				.andExpect(jsonPath("$.erroresCampos[0].campo").value("activoId"))
				.andExpect(jsonPath("$.erroresCampos[0].mensaje")
						.value("Solo las acciones y los ETF reciben dividendos."));
		assertThat(dividendoRepositorio.count()).isZero();
	}

	@Test
	void registrarConAccionEsValido() throws Exception {
		Long msft = crearActivo("MSFT", "Microsoft", TipoActivo.ACCION);
		registrar(dividendo(msft, FECHA, "1.42", "0.43", "0.00"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.simbolo").value("MSFT"));
	}

	@Test
	void registrarConActivoInexistenteDevuelve404() throws Exception {
		registrar(dividendo(999L, FECHA, "1.42", "0.43", "0.00"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("ACTIVO_NO_ENCONTRADO"));
		assertThat(dividendoRepositorio.count()).isZero();
	}

	// --- Validaciones de campos ---

	@Test
	void registrarConMontoBrutoCeroONegativoDevuelve400() throws Exception {
		for (String valor : new String[] { "0", "-1" }) {
			registrar(dividendo(valor, "0", "0"))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"))
					.andExpect(jsonPath("$.erroresCampos.length()").value(1))
					.andExpect(jsonPath("$.erroresCampos[0].campo").value("montoBruto"))
					.andExpect(jsonPath("$.erroresCampos[0].mensaje").value("Debe ser mayor que cero."));
		}
		assertThat(dividendoRepositorio.count()).isZero();
	}

	@Test
	void registrarConDescuentosNegativosDevuelve400() throws Exception {
		registrar(dividendo("1.42", "-0.01", "-0.01"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erroresCampos.length()").value(2))
				.andExpect(jsonPath("$.erroresCampos[*].campo")
						.value(containsInAnyOrder("retencion", "otrosCargos")))
				.andExpect(jsonPath("$.erroresCampos[0].mensaje").value("No puede ser negativo."));
		assertThat(dividendoRepositorio.count()).isZero();
	}

	@Test
	void registrarConTresDecimalesDevuelve400() throws Exception {
		registrar(dividendo("1.421", "0.431", "0.001"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erroresCampos.length()").value(3))
				.andExpect(jsonPath("$.erroresCampos[*].campo")
						.value(containsInAnyOrder("montoBruto", "retencion", "otrosCargos")));
		assertThat(dividendoRepositorio.count()).isZero();
	}

	@Test
	void registrarSinCamposObligatoriosDevuelve400() throws Exception {
		registrar("{}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"))
				.andExpect(jsonPath("$.erroresCampos.length()").value(5))
				.andExpect(jsonPath("$.erroresCampos[*].campo").value(containsInAnyOrder("activoId",
						"fechaDividendo", "montoBruto", "retencion", "otrosCargos")))
				.andExpect(jsonPath("$.erroresCampos[0].mensaje").value("Es obligatorio."));
	}

	@Test
	void registrarConFechaDeHoyEsValido() throws Exception {
		registrar(dividendo(ivv, LocalDate.now(clock).toString(), "1.42", "0.43", "0.00"))
				.andExpect(status().isCreated());
	}

	@Test
	void registrarConFechaFuturaDevuelve400() throws Exception {
		registrar(dividendo(ivv, LocalDate.now(clock).plusDays(1).toString(), "1.42", "0.43", "0.00"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"))
				.andExpect(jsonPath("$.erroresCampos[0].campo").value("fechaDividendo"))
				.andExpect(jsonPath("$.erroresCampos[0].mensaje").value("No puede ser una fecha futura."));
		assertThat(dividendoRepositorio.count()).isZero();
	}

	@Test
	void registrarConComentarioDe501CaracteresDevuelve400() throws Exception {
		registrar(dividendoConComentario("C".repeat(501)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.erroresCampos[0].campo").value("comentario"))
				.andExpect(jsonPath("$.erroresCampos[0].mensaje").value("Admite como máximo 500 caracteres."));
	}

	@Test
	void registrarConComentarioDe500CaracteresEsValido() throws Exception {
		registrar(dividendoConComentario("C".repeat(500))).andExpect(status().isCreated());
	}

	@Test
	void registrarGuardaComentarioVacioComoNull() throws Exception {
		registrar(dividendoConComentario("   "))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.comentario").doesNotExist());
		assertThat(guardado().getComentario()).isNull();
	}

	@Test
	void registrarConJsonMalFormadoDevuelve400() throws Exception {
		registrar("{\"activoId\": ")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));
	}

	// --- Ayudantes ---

	private Long crearActivo(String simbolo, String nombre, TipoActivo tipo) {
		return activoRepositorio.save(new Activo(simbolo, nombre, tipo, Moneda.USD)).getId();
	}

	private Dividendo guardado() {
		return dividendoRepositorio.findAll().getFirst();
	}

	private ResultActions registrar(String json) throws Exception {
		return enviar(RUTA, json);
	}

	private ResultActions enviar(String ruta, String json) throws Exception {
		return mockMvc.perform(
				post(ruta)
						.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private List<String> consultar(List<String> rutas) throws Exception {
		List<String> cuerpos = new ArrayList<>();
		for (String ruta : rutas) {
			cuerpos.add(mockMvc.perform(get(ruta)).andExpect(status().isOk())
					.andReturn().getResponse().getContentAsString());
		}
		return cuerpos;
	}

	private String dividendo(String montoBruto, String retencion, String otrosCargos) {
		return dividendo(ivv, FECHA, montoBruto, retencion, otrosCargos);
	}

	private static String dividendo(Long activoId, String fecha, String montoBruto, String retencion,
			String otrosCargos) {
		return """
				{"activoId": %d, "fechaDividendo": "%s", "montoBruto": %s, "retencion": %s, "otrosCargos": %s}
				""".formatted(activoId, fecha, montoBruto, retencion, otrosCargos);
	}

	private String dividendoConReinvertido(String reinvertido) {
		return """
				{"activoId": %d, "fechaDividendo": "2026-09-26", "montoBruto": 1.42, "retencion": 0.43,
				 "otrosCargos": 0.00, "reinvertido": %s}
				""".formatted(ivv, reinvertido);
	}

	private String dividendoConComentario(String comentario) {
		return """
				{"activoId": %d, "fechaDividendo": "2026-09-26", "montoBruto": 1.42, "retencion": 0.43,
				 "otrosCargos": 0.00, "comentario": "%s"}
				""".formatted(ivv, comentario);
	}

}
