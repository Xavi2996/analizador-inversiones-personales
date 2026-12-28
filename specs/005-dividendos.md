# SPEC 005 — Dividendos

> **Estado:** Aprobado
> **Depende de:** SPEC 001, SPEC 004
> **Fecha:** 2026-12-10
> **Objetivo:** Registrar y consultar los dividendos recibidos por acciones y ETF, con el monto neto calculado por el backend, desde una pantalla Dividendos.

## 1. Por qué existe esta spec

Es la FASE 6 de `documentacion/07-hoja-ruta.md`.

Un dividendo es dinero recibido por mantener un activo (01 §6). Es una de las fuentes del efectivo disponible (01 §11.2), que se calcula en la FASE 9. Esta spec solo registra y consulta el dato.

La hoja Dividendos de `referencia/registro_inversiones_v4_1.xlsx` no tiene registros. Solo define la fórmula del neto (`Dividendos!F5`) y el total `Resumen!B10` = 0.

Reutiliza de las SPEC 001 a 004: estructura de errores, `ActivoServicio.buscar`, `ActivoServicio.tieneRegistrosHistoricos`, el `Clock` de negocio, la base de pruebas con Testcontainers, el shell y los estilos globales. La forma del listado (objeto con totales) sigue a Aportes y Referidos.

Esta spec concreta decisiones documentadas (ver §6). La documentación general se actualiza en el paso 1 del plan.

## 2. Alcance

**Incluye:**

- Tabla `dividendo` mediante `V6__crear_tabla_dividendo.sql`.
- Registrar un dividendo (`POST /api/v1/dividendos`) con `montoNeto` calculado en backend.
- Solo activos de tipo `ACCION` o `ETF`.
- Listar dividendos con totales y porcentajes (`GET /api/v1/dividendos`) y consultar uno (`GET /api/v1/dividendos/{id}`).
- Indicador `reinvertido` informativo.
- Bloqueo del símbolo de un activo con dividendos (ampliar `ActivoServicio.tieneRegistrosHistoricos`).
- Pantalla Dividendos: totales, historial (tabla en escritorio, lista en móvil) y formulario lateral de registro.
- Entrada "Dividendos" en la navegación.
- Comparación con la fórmula de la hoja Dividendos del Excel.

**Fuera del alcance (para futuras specs):**

- Efecto del dividendo neto en el efectivo disponible (FASE 9).
- Dividendos en el resumen y en las fotografías (FASE 10 y 11).
- Vincular un dividendo reinvertido con su compra o calcular si la compra está pendiente.
- Crear la compra de reinversión desde el formulario de dividendos.
- Validar que el activo tuviera cantidad en la fecha del dividendo.
- Campo "Fuente / comprobante" del Excel.
- Editar o eliminar dividendos. Depende de la spec de corrección de movimientos históricos.
- Filtros por activo o por fecha y paginación.
- Ayuda contextual y tutorial "Registrar dividendo" (FASE 12).

## 3. Modelo de datos

### 3.1 Migración

`backend/src/main/resources/db/migration/V6__crear_tabla_dividendo.sql`

```sql
CREATE TABLE dividendo (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    activo_id           BIGINT        NOT NULL,
    fecha_dividendo     DATE          NOT NULL,
    monto_bruto         NUMERIC(19,6) NOT NULL,
    retencion           NUMERIC(19,6) NOT NULL DEFAULT 0,
    otros_cargos        NUMERIC(19,6) NOT NULL DEFAULT 0,
    monto_neto          NUMERIC(19,6) NOT NULL,
    reinvertido         BOOLEAN       NOT NULL DEFAULT FALSE,
    comentario          TEXT,
    fecha_creacion      TIMESTAMPTZ   NOT NULL,
    fecha_actualizacion TIMESTAMPTZ   NOT NULL,
    CONSTRAINT fk_dividendo_activo       FOREIGN KEY (activo_id) REFERENCES activo (id),
    CONSTRAINT ck_dividendo_monto_bruto  CHECK (monto_bruto > 0),
    CONSTRAINT ck_dividendo_retencion    CHECK (retencion >= 0),
    CONSTRAINT ck_dividendo_otros_cargos CHECK (otros_cargos >= 0),
    CONSTRAINT ck_dividendo_monto_neto   CHECK (monto_neto = monto_bruto - retencion - otros_cargos),
    CONSTRAINT ck_dividendo_neto_no_neg  CHECK (monto_neto >= 0)
);

CREATE INDEX ix_dividendo_activo_fecha ON dividendo (activo_id, fecha_dividendo);
```

- `monto_bruto > 0` cambia 02 §13 (`>= 0`). Decisión del usuario.
- El tipo de activo (`ACCION`/`ETF`) no se puede validar con un CHECK sobre otra tabla. Lo valida el servicio.
- Las columnas mantienen `NUMERIC(19,6)` de 02 §13, aunque la entrada admite 2 decimales.

### 3.2 Reglas de los datos

**Activo (`activoId`):** obligatorio.

- Si no existe: 404 `ACTIVO_NO_ENCONTRADO` (vía `ActivoServicio.buscar`).
- Si su tipo es `CRIPTOMONEDA`: 400 `DATOS_INVALIDOS`, error en `activoId`: "Solo las acciones y los ETF reciben dividendos."
- No se valida que el activo tenga cantidad en la fecha. Un dividendo puede cobrarse después de vender todo.

**Fecha (`fechaDividendo`):** obligatoria, `AAAA-MM-DD`, no posterior a hoy en `America/Guayaquil` (`Clock` de `ConfiguracionReloj`). Es la fecha en que el dividendo llegó al intermediario.

**Monto bruto (`montoBruto`):** obligatorio, mayor que cero, máximo 2 decimales y 13 dígitos enteros.

**Retención (`retencion`):** obligatoria, mayor o igual a cero, máximo 2 decimales y 13 dígitos enteros.

**Otros cargos (`otrosCargos`):** obligatorio, mayor o igual a cero, máximo 2 decimales y 13 dígitos enteros.

**Retención + otros cargos:** no pueden superar el monto bruto. Si lo superan: 400 `DATOS_INVALIDOS`, error en `montoBruto`: "La retención y los otros cargos no pueden superar el monto bruto." Pueden igualarlo (neto 0.00).

**Monto neto (`montoNeto`):** lo calcula el backend: `montoBruto − retencion − otrosCargos`. No se acepta en la solicitud; si llega, se ignora. Se guarda. No hay redondeo, porque la entrada admite como máximo 2 decimales.

**Reinvertido (`reinvertido`):** booleano opcional. Ausente → `false`. Es informativo:

- No crea ni vincula una compra.
- No cambia ningún cálculo.
- La compra de reinversión se registra aparte en Transacciones (01 §6.4).

**Comentario (`comentario`):** opcional. Se recorta, vacío → `null`, máximo 500 caracteres.

**Inmutabilidad:** en el MVP no hay edición ni eliminación.

**Porcentajes del listado:**

- `porcentajeMontoNeto = totalMontoNeto / totalMontoBruto × 100`, o 0 sin dividendos.
- `porcentajeDescuentos = (totalRetencion + totalOtrosCargos) / totalMontoBruto × 100`, o 0 sin dividendos.
- 2 decimales `HALF_UP`, calculados sobre los totales sin redondear (igual que SPEC 002).
- Cada porcentaje se calcula y redondea por separado. Ninguno se obtiene como complemento del otro y no se ajustan para que sumen 100.
- Con dividendos, la suma de ambos es 100.00 o 100.01. Es 100.01 cuando el porcentaje exacto termina en 5 en el tercer decimal y ambos redondean hacia arriba. Ejemplo: bruto 200.00, retención 199.99, otros cargos 0.00 → neto 0.01; `porcentajeMontoNeto` 0.01 (0.005 %) y `porcentajeDescuentos` 100.00 (99.995 %).

**Formato de respuesta:** montos, totales y porcentajes con escala 2.

### 3.3 Efecto en otros cálculos

- No cambia la cantidad del activo ni la cantidad disponible para vender.
- No cambia `GET /aportes`, `GET /transacciones` ni `GET /referidos`.
- El efecto en el efectivo lo define la spec de Efectivo disponible (FASE 9), con el `montoNeto` guardado.

### 3.4 Backend (`com.personal.inversiones`)

```text
dividendos/
  controlador/DividendoControlador.java
  servicio/DividendoServicio.java            // registrar, listar, obtener
  repositorio/DividendoRepositorio.java      // existsByActivoId
  modelo/Dividendo.java
  dto/CrearDividendoSolicitud.java
  dto/DividendoRespuesta.java
  dto/ListaDividendosRespuesta.java
```

Cambios en código existente:

- `ActivoServicio.tieneRegistrosHistoricos` devuelve `true` también si `DividendoRepositorio.existsByActivoId(id)`.

Todo en `BigDecimal`; fechas con `LocalDate.now(clock)`.

### 3.5 Contratos API

| Método | Ruta                      | Éxito | Respuesta                  |
| ------ | ------------------------- | ----- | -------------------------- |
| POST   | `/api/v1/dividendos`      | 201   | `DividendoRespuesta`       |
| GET    | `/api/v1/dividendos`      | 200   | `ListaDividendosRespuesta` |
| GET    | `/api/v1/dividendos/{id}` | 200   | `DividendoRespuesta`       |

No existen `PUT` ni `DELETE`.

**Solicitud `POST`:**

```json
{
  "activoId": 1,
  "fechaDividendo": "2026-09-26",
  "montoBruto": 1.42,
  "retencion": 0.43,
  "otrosCargos": 0.0,
  "reinvertido": false,
  "comentario": "Dividendo trimestral"
}
```

**`DividendoRespuesta`:**

```json
{
  "id": 1,
  "activoId": 1,
  "simbolo": "IVV",
  "nombreActivo": "iShares Core S&P 500 ETF",
  "fechaDividendo": "2026-09-26",
  "montoBruto": 1.42,
  "retencion": 0.43,
  "otrosCargos": 0.0,
  "montoNeto": 0.99,
  "reinvertido": false,
  "comentario": "Dividendo trimestral"
}
```

**`GET /api/v1/dividendos`** (sin filtros). Cambia 04 §12.2 a objeto, como `/aportes` y `/referidos`:

```json
{
  "dividendos": [
    {
      "id": 2,
      "activoId": 1,
      "simbolo": "IVV",
      "nombreActivo": "iShares Core S&P 500 ETF",
      "fechaDividendo": "2026-09-26",
      "montoBruto": 1.42,
      "retencion": 0.43,
      "otrosCargos": 0.0,
      "montoNeto": 0.99,
      "reinvertido": false,
      "comentario": "Dividendo trimestral"
    },
    {
      "id": 1,
      "activoId": 2,
      "simbolo": "VXUS",
      "nombreActivo": "Vanguard Total International Stock ETF",
      "fechaDividendo": "2026-09-25",
      "montoBruto": 0.51,
      "retencion": 0.15,
      "otrosCargos": 0.01,
      "montoNeto": 0.35,
      "reinvertido": true,
      "comentario": "Reinvertir en VXUS"
    }
  ],
  "totalMontoBruto": 1.93,
  "totalRetencion": 0.58,
  "totalOtrosCargos": 0.01,
  "totalMontoNeto": 1.34,
  "porcentajeMontoNeto": 69.43,
  "porcentajeDescuentos": 30.57,
  "conteo": 2
}
```

Sin registros:

```json
{
  "dividendos": [],
  "totalMontoBruto": 0.0,
  "totalRetencion": 0.0,
  "totalOtrosCargos": 0.0,
  "totalMontoNeto": 0.0,
  "porcentajeMontoNeto": 0.0,
  "porcentajeDescuentos": 0.0,
  "conteo": 0
}
```

- `dividendos` ordenados por `fechaDividendo` descendente y, a igual fecha, por `id` descendente.
- Sin datos: lista vacía, totales y porcentajes 0.00 y `conteo` 0.

**Errores** (estructura de 04 §7):

| Caso                                                                                                                                                                            | HTTP | `codigo`                              |
| ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---- | ------------------------------------- |
| Campo obligatorio ausente, bruto ≤ 0, retención u otros cargos negativos, descuentos mayores que el bruto, más de 2 decimales, fecha futura, comentario largo, JSON mal formado | 400  | `DATOS_INVALIDOS` con `erroresCampos` |
| Activo de tipo `CRIPTOMONEDA`                                                                                                                                                   | 400  | `DATOS_INVALIDOS` en `activoId`       |
| `activoId` inexistente                                                                                                                                                          | 404  | `ACTIVO_NO_ENCONTRADO`                |
| `/dividendos/{id}` inexistente                                                                                                                                                  | 404  | `DIVIDENDO_NO_ENCONTRADO` (nuevo)     |
| `PUT`, `DELETE`                                                                                                                                                                 | 405  | `SOLICITUD_INVALIDA`                  |
| Error inesperado                                                                                                                                                                | 500  | `ERROR_INTERNO`                       |

`DIVIDENDO_INVALIDO` queda sin uso (se usa `DATOS_INVALIDOS`, como en las SPEC 001 a 004).

### 3.6 Frontend (`frontend/app-inversiones/src/app/`)

```text
dividendos/dividendo.model.ts
dividendos/dividendo.service.ts               // HTTP /api/v1/dividendos
dividendos/dividendos-pagina.component.ts     // totales, historial, estados
dividendos/dividendo-form.component.ts        // formulario lateral (Reactive Forms)
```

- Reutiliza `activos/activo.service.ts` para el selector. El selector solo muestra activos `ACCION` y `ETF`.
- `app.routes.ts` agrega `dividendos`.
- `nucleo/layout/layout.component.ts` agrega "Dividendos" al grupo Registro, después de Referidos.
- Totales: "Neto recibido" (`totalMontoNeto`), "Monto bruto", "Retenciones", "Otros cargos", y la barra "N% llegó como efectivo · M% en retenciones y cargos" con `porcentajeMontoNeto` y `porcentajeDescuentos`.
- Historial en escritorio: Fecha y comentario, Activo, Bruto, Retención, Otros cargos, Neto, Reinvertido. Fila de total con los totales del backend.
- Historial en móvil: lista compacta con los mismos datos.
- Reinvertido en el historial: "No · a efectivo" o "Sí · compra por separado". No se muestra "Compra pendiente".
- Retención y otros cargos se muestran con signo negativo (`−$0.43`) cuando son mayores que cero, como en el prototipo.

## 4. Plan de implementación

1. **Documentación.**
   - `01-modelo-funcional.md` §6: monto neto calculado por el backend; bruto > 0; retención y otros cargos ≥ 0 y su suma no supera el bruto; máximo 2 decimales; solo `ACCION` y `ETF`; fecha no posterior a hoy de negocio; no se valida la tenencia; `reinvertido` informativo; sin edición ni eliminación en el MVP.
   - `02-base-datos.md` §13: identidad, `monto_bruto > 0`, restricciones con nombre, CHECK del neto, índice, comentario de 500 caracteres.
   - `04-contratos-api.md` §12: contratos de esta spec. §20: `DIVIDENDO_NO_ENCONTRADO`.
   - `05-guia-interfaz.md`: nueva sección "Formularios de dividendos" después de §26 (neto como vista previa, recordatorio de compra, selector solo `ACCION`/`ETF`) y "Diferencias conocidas con el prototipo" ("Compra pendiente" pasa a "Sí · compra por separado").
2. **Tabla y modelo.** `V6__crear_tabla_dividendo.sql`, `Dividendo`, `DividendoRepositorio`. Arranca con `ddl-auto=validate`.
3. **Registrar.** `CrearDividendoSolicitud`, `DividendoServicio.registrar`, `POST`. Pruebas de integración: cálculo de `montoNeto`, `montoNeto` enviado ignorado, `reinvertido` ausente → `false`, validaciones de campos, decimales, descuentos mayores que el bruto, neto 0.00, fecha futura, activo inexistente, activo `CRIPTOMONEDA`.
4. **Consultar.** `GET` por id y `GET` lista con totales, porcentajes y conteo. Pruebas: orden, vacío, porcentajes, redondeo independiente de los porcentajes (200.00 / 199.99 / 0.00 → 0.01 y 100.00), 404 `DIVIDENDO_NO_ENCONTRADO`, 405 en `PUT`/`DELETE`.
5. **Bloqueo de símbolo.** Ampliar `tieneRegistrosHistoricos`. Prueba: activo con un dividendo y sin otros registros → cambiar símbolo responde 409 `SIMBOLO_BLOQUEADO`; `simboloEditable` = `false`.
6. **Servicio y modelo frontend.** `dividendo.model.ts`, `dividendo.service.ts`, pruebas Vitest con `HttpTestingController`.
7. **Pantalla (consulta).** Ruta, navegación, totales, tabla en escritorio, lista compacta en móvil, estados de carga, vacío ("No existen dividendos registrados." con "Registrar primer dividendo") y error.
8. **Formulario.** Fecha (hoy), activo (`ACCION`/`ETF`), monto bruto, retención (0.00), otros cargos (0.00), reinvertido, comentario.
   - Vista previa "Monto neto" con el detalle "Calculado · bruto − retención − otros cargos" (solo ayuda visual, no editable).
   - Con reinvertido marcado: texto "Este registro no crea la compra. Regístrala por separado en Transacciones." y enlace "Ir a Transacciones →".
   - Errores de campo visibles.
   - Al guardar: "Dividendo registrado correctamente." o, si es reinvertido, "Dividendo registrado. Recuerda registrar la compra."; limpia y recarga.
9. **Comparación con el Excel.** `ComparacionExcelDividendosTest`:
   - Con los activos, aportes, compras y el referido del Excel cargados y sin dividendos: `totalMontoNeto` = 0.00 y `conteo` = 0 (`Resumen!B10`).
   - Un dividendo 1.42 / 0.43 / 0.00 da 0.99, igual que la fórmula `Dividendos!F5`.
   - Un dividendo con retención y otros cargos vacíos en el Excel equivale a 0.00 en la API.

## 5. Criterios de aceptación

**Backend:**

- [ ] `mvn verify` compila y todas las pruebas pasan (Docker en ejecución).
- [ ] Flyway aplica V1–V6 sobre base vacía y Hibernate valida con `ddl-auto=validate`.
- [ ] POST IVV 1.42 / 0.43 / 0.00 → 201 con `montoNeto` 0.99 y `reinvertido` `false`.
- [ ] POST con `montoNeto` en la solicitud no altera el calculado.
- [ ] POST 1.00 / 0.70 / 0.30 → 201 con `montoNeto` 0.00.
- [ ] POST 1.00 / 0.70 / 0.31 → 400 en `montoBruto`.
- [ ] Bruto 0 o negativo → 400 en `montoBruto`. Retención u otros cargos negativos → 400 en su campo.
- [ ] Bruto, retención u otros cargos con 3 decimales → 400 en su campo.
- [ ] Sin `activoId`, `fechaDividendo`, `montoBruto`, `retencion` u `otrosCargos` → 400 con ese campo.
- [ ] Fecha de mañana → 400; hoy (Guayaquil) → 201.
- [ ] `activoId` de un activo `CRIPTOMONEDA` → 400 en `activoId`; de un `ACCION` o `ETF` → 201.
- [ ] `activoId` = 999 → 404 `ACTIVO_NO_ENCONTRADO`.
- [ ] Un activo sin transacciones ni referidos acepta un dividendo (no se valida tenencia).
- [ ] `reinvertido` = `true` se guarda y se devuelve; no crea ninguna transacción.
- [ ] Comentario de 501 caracteres → 400; `"   "` → `null`.
- [ ] `GET /dividendos` ordena por fecha e id descendentes.
- [ ] Con 1.42/0.43/0.00 y 0.51/0.15/0.01: totales 1.93, 0.58, 0.01, 1.34; `porcentajeMontoNeto` 69.43; `porcentajeDescuentos` 30.57; `conteo` 2.
- [ ] Con un único dividendo 200.00 / 199.99 / 0.00: `porcentajeMontoNeto` 0.01 y `porcentajeDescuentos` 100.00 (suma 100.01, sin ajuste).
- [ ] Sin datos → lista vacía, totales y porcentajes 0.00 y `conteo` 0.
- [ ] `GET /dividendos/999` → 404 `DIVIDENDO_NO_ENCONTRADO`. `PUT`/`DELETE` → 405.
- [ ] Un activo con un dividendo y sin otros registros no permite cambiar el símbolo (409 `SIMBOLO_BLOQUEADO`) y responde `simboloEditable` = `false`.
- [ ] Registrar un dividendo no cambia `GET /aportes`, `GET /transacciones`, `GET /referidos` ni `GET /transacciones/disponible`.
- [ ] Ninguna respuesta expone `fechaCreacion`, `fechaActualizacion`, stack traces ni SQL.

**Frontend:**

- [ ] `npm test` pasa.
- [ ] "Dividendos" aparece en la navegación después de Referidos y `/dividendos` abre la pantalla.
- [ ] El selector de activo no muestra criptomonedas.
- [ ] Con 1.42, 0.43 y 0.00 la vista previa muestra $0.99 y no es editable.
- [ ] Marcar reinvertido muestra el recordatorio y el enlace a Transacciones; el mensaje de éxito pide registrar la compra.
- [ ] Totales, porcentajes y conteo son los del backend; el frontend no suma la lista.
- [ ] Un error 400 muestra el mensaje en su campo sin perder lo ingresado.
- [ ] No aparece el texto "Compra pendiente".
- [ ] A 390 px el historial es lista compacta, sin scroll horizontal de página.
- [ ] Montos `$1,234.56`, descuentos con signo `−`, fechas `DD/MM/AAAA`.

**Excel** (hoja Dividendos de `referencia/registro_inversiones_v4_1.xlsx`):

- [ ] Con los datos del Excel cargados y sin dividendos: `totalMontoNeto` = 0.00 (`Resumen!B10`) y `conteo` = 0.
- [ ] 1.42 − 0.43 − 0.00 = 0.99, igual que la fórmula `Dividendos!F5`.

## 6. Decisiones

- **Sí:** `montoNeto` = bruto − retención − otros cargos, calculado por backend y guardado con CHECK. Reproduce `Dividendos!F5`. Sigue 04 §12.1.
- **No:** ingresar el neto a mano.
- **Sí:** bruto > 0; retención y otros cargos ≥ 0; su suma no supera el bruto; neto puede ser 0.00. Decisión del usuario.
- **No:** bruto ≥ 0 como dice 02 §13. Un dividendo de 0.00 no aporta nada.
- **Sí:** máximo 2 decimales en los montos, como Aportes. Decisión del usuario.
- **No:** 6 decimales.
- **Sí:** el error de descuentos mayores que el bruto se informa en `montoBruto`. El neto no es un campo de entrada.
- **Sí:** solo activos `ACCION` y `ETF`. Una criptomoneda no paga dividendos. Decisión del usuario.
- **Sí:** el rechazo de una criptomoneda es 400 `DATOS_INVALIDOS` en `activoId`. Decisión del usuario.
- **No:** código nuevo 409 para el tipo de activo.
- **Sí:** no se valida que el activo tuviera cantidad en la fecha. Un dividendo puede cobrarse después de vender todo. Decisión del usuario.
- **Sí:** `reinvertido` es un booleano informativo, opcional y `false` por defecto. Decisión del usuario.
- **No:** vincular el dividendo con su compra ni crear la compra desde el formulario. Contradice 01 §6.4 y requiere edición, que no existe en el MVP.
- **Sí:** el historial muestra "Sí · compra por separado" en lugar de "Compra pendiente". El sistema no sabe si la compra existe. Decisión del usuario.
- **Sí:** `GET /dividendos` sin filtros, con totales, porcentajes y conteo. Decisión del usuario.
- **No:** filtro por activo en esta spec.
- **Sí:** `porcentajeMontoNeto` y `porcentajeDescuentos` los calcula el backend. El prototipo los muestra y el frontend no debe calcularlos (igual que SPEC 002).
- **Sí:** la columna "Fuente / comprobante" del Excel no se guarda; se usa el comentario. Decisión del usuario.
- **Sí:** un dividendo bloquea el símbolo del activo (01 §2.4).
- **Sí:** solo crear y consultar; sin `PUT` ni `DELETE`. Igual que Aportes, Transacciones y Referidos.
- **Sí:** nuevo código `DIVIDENDO_NO_ENCONTRADO`. `DIVIDENDO_INVALIDO` queda sin uso.
- **Sí:** la vista previa del neto en el formulario es solo ayuda visual (05 §24).
- **Sí:** migración `V6__crear_tabla_dividendo.sql` (V1–V5 ya existen).

## 7. Riesgos

| Riesgo                                                         | Mitigación                                                                                         |
| -------------------------------------------------------------- | -------------------------------------------------------------------------------------------------- |
| El Excel no tiene dividendos para comparar                     | Se compara la fórmula y el total vacío. Los casos con datos quedan en pruebas de integración.      |
| El usuario marca reinvertido y olvida registrar la compra      | Recordatorio en el formulario y en el mensaje de éxito. El efectivo lo reflejará en la FASE 9.     |
| Un activo con dividendos cambia luego su tipo a `CRIPTOMONEDA` | La regla se valida solo al registrar. Los dividendos existentes se conservan como hecho histórico. |
| La spec de Efectivo descuenta la reinversión dos veces         | Esta spec deja escrito que `reinvertido` no cambia cálculos; solo cuenta la compra independiente.  |
| Un dividendo mal registrado no se puede corregir               | Fuera de alcance explícito; spec de corrección de movimientos.                                     |

## Lo que **no** entra en esta spec

- Efecto en el efectivo disponible, el resumen y las fotografías.
- Vínculo entre el dividendo reinvertido y su compra.
- Validación de tenencia en la fecha.
- Campo de fuente o comprobante.
- Editar o eliminar dividendos.
- Filtros y paginación.
- Ayuda contextual y tutoriales.

Cada uno de estos puntos, si se aborda, irá en su propia spec o tarea.
