-- =====================================================================
--  V9 - Documenti dell'associazione (statuto, bilanci, verbali...)
--
--  Nel database solo i dati del documento; il file sta nell'archivio
--  (bucket S3 in staging/produzione, disco in locale) alla chiave
--  chiave_file. Il file non si cambia: per correggerlo si carica un nuovo
--  documento e si archivia il vecchio. I documenti non si cancellano.
--
--  Visibilità: SOCI = chi ha DOCUMENTI_LETTURA; DIRETTIVO = serve anche
--  DOCUMENTI_RISERVATI (verbali del direttivo, bozze...).
--
--  Placeholder Flyway: ${app_user} = utente Postgres dell'applicazione
-- =====================================================================

INSERT INTO permessi (codice, descrizione) VALUES
    ('DOCUMENTI_RISERVATI', 'Consultare i documenti riservati al direttivo');

INSERT INTO ruoli_permessi (ruolo_codice, permesso_codice) VALUES
    ('TESORIERE',   'DOCUMENTI_RISERVATI'),
    ('PRESIDENTE',  'DOCUMENTI_RISERVATI'),
    ('SEGRETARIO',  'DOCUMENTI_RISERVATI'),
    ('CONSIGLIERE', 'DOCUMENTI_RISERVATI');

CREATE TABLE documenti (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    categoria       text        NOT NULL,
    titolo          text        NOT NULL CHECK (length(btrim(titolo)) BETWEEN 1 AND 200),
    data_documento  date        NOT NULL,
    descrizione     text        CHECK (length(descrizione) <= 2000),
    visibilita      text        NOT NULL DEFAULT 'SOCI',
    archiviato      boolean     NOT NULL DEFAULT false,
    -- Il file nell'archivio: non cambia mai (vedi i permessi in fondo)
    chiave_file     text        NOT NULL UNIQUE,
    nome_file       text        NOT NULL CHECK (length(nome_file) BETWEEN 1 AND 255),
    tipo_mime       text        NOT NULL,
    dimensione      bigint      NOT NULL CHECK (dimensione > 0),
    sha256          text        NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    caricato_da     bigint      NOT NULL REFERENCES utenti(id),
    caricato_il     timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT ck_documenti_categoria
        CHECK (categoria IN ('STATUTO', 'BILANCIO', 'VERBALE_ASSEMBLEA', 'VERBALE_DIRETTIVO', 'ALTRO')),
    CONSTRAINT ck_documenti_visibilita CHECK (visibilita IN ('SOCI', 'DIRETTIVO')),
    CONSTRAINT ck_documenti_tipo_mime CHECK (tipo_mime IN ('application/pdf', 'image/jpeg', 'image/png'))
);

CREATE INDEX ix_documenti_data ON documenti (data_documento DESC);

-- Si cambiano solo i dati descrittivi, mai il file; niente cancellazioni
REVOKE DELETE, UPDATE ON documenti FROM ${app_user};
GRANT UPDATE (categoria, titolo, data_documento, descrizione, visibilita, archiviato)
    ON documenti TO ${app_user};
