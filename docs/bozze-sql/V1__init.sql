-- =====================================================================
--  Cassa Pro Loco Nerito APS - schema iniziale
--  Flyway: src/main/resources/db/migration/V1__init.sql
-- =====================================================================

-- ---------------------------------------------------------------------
--  UTENTI E SICUREZZA
-- ---------------------------------------------------------------------

CREATE TABLE utenti (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username       text        NOT NULL UNIQUE,
    email          text        NOT NULL UNIQUE,
    nome           text        NOT NULL,
    cognome        text        NOT NULL,
    password_hash  text,                         -- NULL finché l'invito non è accettato
    attivo         boolean     NOT NULL DEFAULT true,
    creato_il      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE ruoli (
    codice       text PRIMARY KEY,
    descrizione  text NOT NULL
);

CREATE TABLE utenti_ruoli (
    utente_id     bigint NOT NULL REFERENCES utenti(id) ON DELETE CASCADE,
    ruolo_codice  text   NOT NULL REFERENCES ruoli(codice),
    PRIMARY KEY (utente_id, ruolo_codice)
);

-- Tabella standard di Spring Security per il remember me (JdbcTokenRepositoryImpl)
CREATE TABLE persistent_logins (
    username   varchar(64) NOT NULL,
    series     varchar(64) PRIMARY KEY,
    token      varchar(64) NOT NULL,
    last_used  timestamp   NOT NULL
);
CREATE INDEX ix_persistent_logins_username ON persistent_logins(username);

-- Inviti e reset password: si salva solo l'hash del token
CREATE TABLE token_utente (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    utente_id   bigint      NOT NULL REFERENCES utenti(id) ON DELETE CASCADE,
    tipo        text        NOT NULL CHECK (tipo IN ('INVITO', 'RESET_PASSWORD')),
    token_hash  text        NOT NULL UNIQUE,
    scade_il    timestamptz NOT NULL,
    usato_il    timestamptz,
    creato_il   timestamptz NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------
--  ANAGRAFICHE DELLA CASSA
-- ---------------------------------------------------------------------

-- Dove sono fisicamente i soldi
CREATE TABLE conti (
    id                   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome                 text          NOT NULL UNIQUE,
    tipo                 text          NOT NULL CHECK (tipo IN ('CONTANTI', 'BANCA')),
    saldo_iniziale       numeric(12,2) NOT NULL DEFAULT 0,
    data_saldo_iniziale  date          NOT NULL,
    attivo               boolean       NOT NULL DEFAULT true
);

-- Di che tipo è l'entrata o l'uscita
CREATE TABLE categorie (
    id      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome    text    NOT NULL UNIQUE,
    tipo    text    NOT NULL CHECK (tipo IN ('ENTRATA', 'USCITA')),
    attiva  boolean NOT NULL DEFAULT true
);

-- A cosa sono destinati i soldi (NULL sul movimento = fondo generale)
CREATE TABLE eventi (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome         text    NOT NULL UNIQUE,
    vincolato    boolean NOT NULL DEFAULT false,  -- true = fondo che si porta avanti negli anni
    data_inizio  date,
    data_fine    date,
    note         text,
    CHECK (data_fine IS NULL OR data_inizio IS NULL OR data_fine >= data_inizio)
);

-- ---------------------------------------------------------------------
--  MOVIMENTI
--    entrata    : conto_da NULL,     conto_a valorizzato, categoria obbligatoria
--    uscita     : conto_da valorizzato, conto_a NULL,     categoria obbligatoria
--    giroconto  : entrambi valorizzati,                   categoria NULL
-- ---------------------------------------------------------------------

CREATE TABLE movimenti (
    id                      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    client_uuid             uuid          NOT NULL UNIQUE,  -- generato dal telefono: niente doppioni
    data                    date          NOT NULL,
    importo                 numeric(12,2) NOT NULL CHECK (importo > 0),
    conto_da                bigint REFERENCES conti(id),
    conto_a                 bigint REFERENCES conti(id),
    categoria_id            bigint REFERENCES categorie(id),
    evento_id               bigint REFERENCES eventi(id),
    descrizione             text,
    motivo_senza_documento  text,                           -- es. "acquisto da privato"
    storno_di               bigint UNIQUE REFERENCES movimenti(id),
    registrato_da           bigint        NOT NULL REFERENCES utenti(id),
    creato_sul_dispositivo  timestamptz,
    ricevuto_il             timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT ck_mov_almeno_un_conto
        CHECK (conto_da IS NOT NULL OR conto_a IS NOT NULL),
    CONSTRAINT ck_mov_conti_diversi
        CHECK (conto_da IS DISTINCT FROM conto_a),
    CONSTRAINT ck_mov_categoria
        CHECK ((conto_da IS NOT NULL AND conto_a IS NOT NULL) = (categoria_id IS NULL)),
    CONSTRAINT ck_mov_storno_diverso
        CHECK (storno_di IS NULL OR storno_di <> id)
);

CREATE INDEX ix_movimenti_data      ON movimenti(data);
CREATE INDEX ix_movimenti_conto_da  ON movimenti(conto_da);
CREATE INDEX ix_movimenti_conto_a   ON movimenti(conto_a);
CREATE INDEX ix_movimenti_categoria ON movimenti(categoria_id);
CREATE INDEX ix_movimenti_evento    ON movimenti(evento_id);

-- ---------------------------------------------------------------------
--  CHIUSURE SERALI (controllo dei contanti contati)
-- ---------------------------------------------------------------------

CREATE TABLE chiusure_cassa (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    data             date          NOT NULL,
    conto_id         bigint        NOT NULL REFERENCES conti(id),
    banconote        numeric(12,2) NOT NULL CHECK (banconote >= 0),
    monete           numeric(12,2) NOT NULL CHECK (monete >= 0),
    contato          numeric(12,2) GENERATED ALWAYS AS (banconote + monete) STORED,
    saldo_calcolato  numeric(12,2) NOT NULL,  -- fotografia del saldo teorico al momento della chiusura
    note             text,
    registrato_da    bigint        NOT NULL REFERENCES utenti(id),
    registrato_il    timestamptz   NOT NULL DEFAULT now(),
    UNIQUE (data, conto_id)
);

-- ---------------------------------------------------------------------
--  GIUSTIFICATIVI (scontrini, fatture, ricevute) e loro file
-- ---------------------------------------------------------------------

CREATE SEQUENCE giustificativi_numero_prog_seq;

CREATE TABLE giustificativi (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    movimento_id  bigint        NOT NULL REFERENCES movimenti(id),
    tipo          text          NOT NULL CHECK (tipo IN ('SCONTRINO', 'FATTURA', 'RICEVUTA', 'ALTRO')),
    numero_prog   bigint        NOT NULL UNIQUE DEFAULT nextval('giustificativi_numero_prog_seq'),  -- da scrivere a penna sulla carta
    data_doc      date          NOT NULL,
    fornitore     text,
    importo       numeric(12,2),
    caricato_da   bigint        NOT NULL REFERENCES utenti(id),
    caricato_il   timestamptz   NOT NULL DEFAULT now()
);
ALTER SEQUENCE giustificativi_numero_prog_seq OWNED BY giustificativi.numero_prog;
CREATE INDEX ix_giustificativi_movimento ON giustificativi(movimento_id);

CREATE TABLE giustificativi_file (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    giustificativo_id  bigint NOT NULL REFERENCES giustificativi(id) ON DELETE CASCADE,
    pagina             int    NOT NULL CHECK (pagina >= 1),
    file_key           text   NOT NULL,   -- es. '2026/12/47_1.webp'
    thumb_key          text,              -- NULL per i PDF
    mime               text   NOT NULL,
    dimensione_bytes   bigint,
    sha256             text   UNIQUE,     -- evita di caricare due volte lo stesso file
    UNIQUE (giustificativo_id, pagina)
);

-- ---------------------------------------------------------------------
--  VISTE
-- ---------------------------------------------------------------------

-- Saldo attuale di ogni conto
CREATE VIEW v_saldi AS
SELECT c.id,
       c.nome,
       c.tipo,
       c.saldo_iniziale
     + COALESCE(SUM(m.importo) FILTER (WHERE m.conto_a  = c.id), 0)
     - COALESCE(SUM(m.importo) FILTER (WHERE m.conto_da = c.id), 0) AS saldo
FROM conti c
LEFT JOIN movimenti m
       ON (m.conto_a = c.id OR m.conto_da = c.id)
      AND m.data >= c.data_saldo_iniziale
GROUP BY c.id;

-- Entrate, uscite e saldo per evento (i giroconti non contano)
CREATE VIEW v_bilancio_eventi AS
SELECT e.id,
       e.nome,
       e.vincolato,
       COALESCE(SUM(m.importo) FILTER (WHERE m.conto_da IS NULL), 0) AS entrate,
       COALESCE(SUM(m.importo) FILTER (WHERE m.conto_a  IS NULL), 0) AS uscite,
       COALESCE(SUM(m.importo) FILTER (WHERE m.conto_da IS NULL), 0)
     - COALESCE(SUM(m.importo) FILTER (WHERE m.conto_a  IS NULL), 0) AS saldo
FROM eventi e
LEFT JOIN movimenti m ON m.evento_id = e.id
GROUP BY e.id;

-- Uscite ancora senza scontrino e senza motivazione
CREATE VIEW v_uscite_da_completare AS
SELECT m.*
FROM movimenti m
WHERE m.conto_a IS NULL
  AND m.storno_di IS NULL
  AND m.motivo_senza_documento IS NULL
  AND NOT EXISTS (SELECT 1 FROM giustificativi g WHERE g.movimento_id = m.id)
  AND NOT EXISTS (SELECT 1 FROM movimenti s WHERE s.storno_di = m.id);

-- ---------------------------------------------------------------------
--  DATI INIZIALI
-- ---------------------------------------------------------------------

INSERT INTO ruoli (codice, descrizione) VALUES
    ('ADMIN',        'Gestione utenti e configurazione'),
    ('TESORIERE',    'Gestione completa della cassa'),
    ('PRESIDENTE',   'Consultazione e gestione cassa'),
    ('SEGRETARIO',   'Consultazione e gestione cassa'),
    ('CASSA_SERALE', 'Chiusura serale del punto incontro'),
    ('SOCIO',        'Accesso base');

INSERT INTO categorie (nome, tipo) VALUES
    ('Incasso bar',                 'ENTRATA'),
    ('Quote associative',           'ENTRATA'),
    ('Raccolta fondi',              'ENTRATA'),
    ('Contributi da enti pubblici', 'ENTRATA'),
    ('Erogazioni liberali',         'ENTRATA'),
    ('Altre entrate',               'ENTRATA'),
    ('Acquisto bevande e snack',    'USCITA'),
    ('Materiale di consumo',        'USCITA'),
    ('Utenze',                      'USCITA'),
    ('Spese bancarie',              'USCITA'),
    ('Spese per eventi',            'USCITA'),
    ('Altre uscite',                'USCITA');
