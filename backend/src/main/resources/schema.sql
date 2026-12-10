CREATE TABLE IF NOT EXISTS cuenta (
    id               BIGINT       PRIMARY KEY,
    numero           VARCHAR(14)  NOT NULL UNIQUE,
    cliente_id       VARCHAR(20)  NOT NULL,
    titular          VARCHAR(100) NOT NULL,
    tipo             VARCHAR(20)  NOT NULL,
    saldo            BIGINT       NOT NULL CHECK (saldo >= 0),
    exenta_gmf       BOOLEAN      NOT NULL,
    acumulado_dia    BIGINT       NOT NULL DEFAULT 0 CHECK (acumulado_dia >= 0),
    fecha_acumulado  DATE
);

CREATE TABLE IF NOT EXISTS transferencia (
    id               UUID         PRIMARY KEY,
    cuenta_origen_id BIGINT       NOT NULL REFERENCES cuenta (id),
    cuenta_destino   VARCHAR(14)  NOT NULL,
    banco_destino    CHAR(4)      NOT NULL,
    monto            BIGINT       NOT NULL CHECK (monto > 0),
    gmf              BIGINT       NOT NULL CHECK (gmf >= 0),
    total_debitado   BIGINT       NOT NULL,
    saldo_posterior  BIGINT       NOT NULL,
    descripcion      VARCHAR(40),
    creada_en        TIMESTAMPTZ  NOT NULL,
    cliente_id       VARCHAR(20)  NOT NULL,
    idempotency_key  UUID         NOT NULL,
    hash_solicitud   CHAR(64)     NOT NULL,
    CONSTRAINT uq_transferencia_idempotencia UNIQUE (cliente_id, idempotency_key)
);

-- Soporta la paginación por cursor (keyset): filtra por cuenta y recorre en el
-- mismo orden de la consulta, sin ordenar en memoria ni en disco.
CREATE INDEX IF NOT EXISTS ix_transferencia_cuenta_fecha
    ON transferencia (cuenta_origen_id, creada_en DESC, id DESC);
