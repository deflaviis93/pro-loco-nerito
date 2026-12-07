-- =====================================================================
--  V10 - Giustificativi delle spese (scontrini, fatture, ricevute)
--
--  Facoltativi: una spesa si registra anche senza, e resta "da completare"
--  finché non si aggiunge un giustificativo o non si scrive il motivo per
--  cui manca (movimenti.motivo_senza_documento).
--
--  Un giustificativo = un documento di carta, con una o più pagine (foto
--  compresse nel browser o PDF), e un numero progressivo da scrivere a
--  penna sull'originale. I file stanno nell'archivio (bucket S3), nel
--  database solo la chiave. Non si cancellano: un giustificativo sbagliato
--  si annulla (resta, nascosto).
--
--  Placeholder Flyway: ${app_user} = utente Postgres dell'applicazione
-- =====================================================================

ALTER TABLE movimenti
    ADD COLUMN motivo_senza_documento text
        CONSTRAINT ck_movimenti_motivo CHECK (length(btrim(motivo_senza_documento)) BETWEEN 1 AND 300);

GRANT UPDATE (motivo_senza_documento) ON movimenti TO ${app_user};

CREATE TABLE giustificativi (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    movimento_id  bigint      NOT NULL REFERENCES movimenti(id),
    -- Da scrivere a penna sulla carta: lega la foto all'originale conservato
    numero_prog   bigint      GENERATED ALWAYS AS IDENTITY UNIQUE,
    caricato_da   bigint      NOT NULL REFERENCES utenti(id),
    caricato_il   timestamptz NOT NULL DEFAULT now(),
    annullato_da  bigint      REFERENCES utenti(id),
    annullato_il  timestamptz,

    CONSTRAINT ck_giustificativi_annullato CHECK ((annullato_da IS NULL) = (annullato_il IS NULL))
);
CREATE INDEX ix_giustificativi_movimento ON giustificativi (movimento_id);

CREATE TABLE giustificativi_file (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    giustificativo_id  bigint NOT NULL REFERENCES giustificativi(id),
    pagina             int    NOT NULL CHECK (pagina >= 1),
    chiave_file        text   NOT NULL UNIQUE,
    nome_file          text   NOT NULL CHECK (length(nome_file) BETWEEN 1 AND 255),
    tipo_mime          text   NOT NULL CHECK (tipo_mime IN ('application/pdf', 'image/jpeg', 'image/png')),
    dimensione         bigint NOT NULL CHECK (dimensione > 0),
    sha256             text   NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),

    CONSTRAINT uq_giustificativi_file_pagina UNIQUE (giustificativo_id, pagina)
);

-- Solo entrate e spese, non giroconti né storni (il giustificativo sta sul movimento originale)
CREATE FUNCTION fn_giustificativi_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_movimento movimenti%ROWTYPE;
BEGIN
    SELECT * INTO v_movimento FROM movimenti WHERE id = NEW.movimento_id;
    IF v_movimento.conto_da IS NOT NULL AND v_movimento.conto_a IS NOT NULL THEN
        RAISE EXCEPTION 'Un giroconto non ha giustificativi' USING ERRCODE = 'P0001';
    END IF;
    IF v_movimento.storno_di IS NOT NULL THEN
        RAISE EXCEPTION 'Il giustificativo va sul movimento originale, non sullo storno' USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_giustificativi_controlli
    BEFORE INSERT ON giustificativi
    FOR EACH ROW EXECUTE FUNCTION fn_giustificativi_controlli();

-- Spese ancora senza giustificativo e senza motivo (escluse quelle stornate)
CREATE VIEW v_uscite_da_completare AS
SELECT m.*
FROM movimenti m
WHERE m.conto_a IS NULL
  AND m.storno_di IS NULL
  AND m.motivo_senza_documento IS NULL
  AND NOT EXISTS (SELECT 1 FROM giustificativi g WHERE g.movimento_id = m.id AND g.annullato_il IS NULL)
  AND NOT EXISTS (SELECT 1 FROM movimenti s WHERE s.storno_di = m.id);

-- Niente cancellazioni né modifiche, tranne l'annullamento
REVOKE DELETE, UPDATE ON giustificativi, giustificativi_file FROM ${app_user};
GRANT UPDATE (annullato_da, annullato_il) ON giustificativi TO ${app_user};
GRANT SELECT ON v_uscite_da_completare TO ${app_user};
