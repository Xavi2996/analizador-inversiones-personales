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
    CONSTRAINT fk_dividendo_activo FOREIGN KEY (activo_id) REFERENCES activo (id),
    CONSTRAINT ck_dividendo_monto_bruto CHECK (monto_bruto > 0),
    CONSTRAINT ck_dividendo_retencion CHECK (retencion >= 0),
    CONSTRAINT ck_dividendo_otros_cargos CHECK (otros_cargos >= 0),
    CONSTRAINT ck_dividendo_monto_neto CHECK (monto_neto = monto_bruto - retencion - otros_cargos),
    CONSTRAINT ck_dividendo_neto_no_neg CHECK (monto_neto >= 0)
);

CREATE INDEX ix_dividendo_activo_fecha ON dividendo (activo_id, fecha_dividendo);
