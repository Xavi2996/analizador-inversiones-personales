package com.personal.inversiones.dividendos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

import com.jayway.jsonpath.JsonPath;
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

	// --- Consultar (SPEC 005 §3.5) ---

	@Test
	void listarSinDividendosDevuelveListaVaciaYCeros() throws Exception {
		mockMvc.perform(get(RUTA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.dividendos").isEmpty())
				.andExpect(jsonPath("$.conteo").value(0))
				.andExpect(result -> assertThat(result.getResponse().getContentAsString())
						.contains("\"totalMontoBruto\":0.00", "\"totalRetencion\":0.00",
								"\"totalOtrosCargos\":0.00", "\"totalMontoNeto\":0.00",
								"\"porcentajeMontoNeto\":0.00", "\"porcentajeDescuentos\":0.00"));
	}

	@Test
	void listarCalculaTotalesYPorcentajes() throws Exception {
		Long vxus = crearActivo("VXUS", "Vanguard Total International Stock ETF", TipoActivo.ETF);
		registrar(dividendo(vxus, "2026-09-25", "0.51", "0.15", "0.01")).andExpect(status().isCreated());
		registrar(dividendo(ivv, "2026-09-26", "1.42", "0.43", "0.00")).andExpect(status().isCreated());

		mockMvc.perform(get(RUTA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.dividendos[*].simbolo").value(contains("IVV", "VXUS")))
				.andExpect(jsonPath("$.dividendos[0].montoNeto").value(0.99))
				.andExpect(jsonPath("$.dividendos[1].montoNeto").value(0.35))
				.andExpect(jsonPath("$.dividendos[0].fechaCreacion").doesNotExist())
				.andExpect(jsonPath("$.dividendos[0].fechaActualizacion").doesNotExist())
				.andExpect(jsonPath("$.totalMontoBruto").value(1.93))
				.andExpect(jsonPath("$.totalRetencion").value(0.58))
				.andExpect(jsonPath("$.totalOtrosCargos").value(0.01))
				.andExpect(jsonPath("$.totalMontoNeto").value(1.34))
				.andExpect(jsonPath("$.porcentajeMontoNeto").value(69.43))
				.andExpect(jsonPath("$.porcentajeDescuentos").value(30.57))
				.andExpect(jsonPath("$.conteo").value(2));
	}

	@Test
	void listarOrdenaPorFechaEIdDescendentes() throws Exception {
		Integer primero = idRegistrado(dividendo(ivv, "2026-09-10", "1.00", "0", "0"));
		Integer tercero = idRegistrado(dividendo(ivv, "2026-09-26", "1.00", "0", "0"));
		Integer segundo = idRegistrado(dividendo(ivv, "2026-09-10", "1.00", "0", "0"));

		mockMvc.perform(get(RUTA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.dividendos[*].id").value(contains(tercero, segundo, primero)));
	}

	@Test
	void listarRedondeaCadaPorcentajePorSeparado() throws Exception {
		// 0.005 % → 0.01 y 99.995 % → 100.00: suman 100.01 y no se ajustan.
		registrar(dividendo("200.00", "199.99", "0.00")).andExpect(status().isCreated());

		mockMvc.perform(get(RUTA))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.porcentajeMontoNeto").value(0.01))
				.andExpect(jsonPath("$.porcentajeDescuentos").value(100.0));
	}

	@Test
	void obtenerDevuelveElDividendo() throws Exception {
		Integer id = idRegistrado(dividendoConReinvertido("true"));

		mockMvc.perform(get(RUTA + "/" + id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.activoId").value(ivv))
				.andExpect(jsonPath("$.simbolo").value("IVV"))
				.andExpect(jsonPath("$.nombreActivo").value("iShares Core S&P 500 ETF"))
				.andExpect(jsonPath("$.fechaDividendo").value(FECHA))
				.andExpect(jsonPath("$.montoNeto").value(0.99))
				.andExpect(jsonPath("$.reinvertido").value(true))
				.andExpect(jsonPath("$.fechaCreacion").doesNotExist())
				.andExpect(jsonPath("$.fechaActualizacion").doesNotExist());
	}

	@Test
	void obtenerInexistenteDevuelve404() throws Exception {
		mockMvc.perform(get(RUTA + "/999"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("DIVIDENDO_NO_ENCONTRADO"))
				.andExpect(jsonPath("$.ruta").value(RUTA + "/999"));
	}

	@Test
	void editarOEliminarNoEstanPermitidos() throws Exception {
		Integer id = idRegistrado(dividendo("1.42", "0.43", "0.00"));

		mockMvc.perform(put(RUTA + "/" + id).contentType(MediaType.APPLICATION_JSON)
				.content(dividendo("2.00", "0", "0")))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
		mockMvc.perform(delete(RUTA + "/" + id))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));

		assertThat(dividendoRepositorio.count()).isEqualTo(1);
		assertThat(guardado().getMontoBruto()).isEqualByComparingTo("1.42");
	}

	// --- Bloqueo del símbolo del activo (01-modelo-funcional §2.4) ---

	@Test
	void activoConDividendoYSinOtrosRegistrosBloqueaElSimbolo() throws Exception {
		mockMvc.perform(get("/api/v1/activos/" + ivv))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.simboloEditable").value(true));

		registrar(dividendo("1.42", "0.43", "0.00")).andExpect(status().isCreated());

		mockMvc.perform(get("/api/v1/activos/" + ivv))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.simboloEditable").value(false));
		mockMvc.perform(put("/api/v1/activos/" + ivv).contentType(MediaType.APPLICATION_JSON).content("""
				{"simbolo": "IVVX", "nombre": "iShares Core S&P 500 ETF", "tipoActivo": "ETF", "moneda": "USD"}
				"""))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.codigo").value("SIMBOLO_BLOQUEADO"))
				.andExpect(jsonPath("$.erroresCampos[0].campo").value("simbolo"));

		assertThat(activoRepositorio.findById(ivv).orElseThrow().getSimbolo()).isEqualTo("IVV");
	}

	// --- Ayudantes ---

	private Long crearActivo(String simbolo, String nombre, TipoActivo tipo) {
		return activoRepositorio.save(new Activo(simbolo, nombre, tipo, Moneda.USD)).getId();
	}

	private Dividendo guardado() {
		return dividendoRepositorio.findAll().getFirst();
	}

	private Integer idRegistrado(String json) throws Exception {
		String cuerpo = registrar(json).andExpect(status().isCreated()).andReturn().getResponse()
				.getContentAsString();
		return JsonPath.read(cuerpo, "$.id");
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
