-- =====================================================================
--  V1 - Utenti, ruoli e permessi
--
--  Nel codice si controllano i PERMESSI (authority di Spring Security),
--  mai i ruoli: i ruoli sono solo gruppi di permessi, modificabili dai dati.
--
--  Il primo amministratore NON è qui: lo crea l'applicazione al primo avvio
--  leggendo le variabili PROLOCO_ADMIN_* (vedi AmministratoreIniziale).
--
--  Placeholder Flyway: ${app_user} = utente Postgres dell'applicazione
-- =====================================================================

CREATE TABLE utenti (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username       text        NOT NULL,
    email          text        NOT NULL,
    nome           text        NOT NULL,
    cognome        text        NOT NULL,
    password_hash  text,                         -- NULL finché l'invito non è accettato
    attivo         boolean     NOT NULL DEFAULT true,
    creato_il      timestamptz NOT NULL DEFAULT now()
);
-- Login e email senza distinzione tra maiuscole e minuscole
CREATE UNIQUE INDEX ux_utenti_username ON utenti (lower(username));
CREATE UNIQUE INDEX ux_utenti_email    ON utenti (lower(email));

CREATE TABLE ruoli (
    codice       text PRIMARY KEY,
    descrizione  text NOT NULL
);

CREATE TABLE permessi (
    codice       text PRIMARY KEY,
    descrizione  text NOT NULL
);

CREATE TABLE ruoli_permessi (
    ruolo_codice    text NOT NULL REFERENCES ruoli(codice) ON DELETE CASCADE,
    permesso_codice text NOT NULL REFERENCES permessi(codice) ON DELETE CASCADE,
    PRIMARY KEY (ruolo_codice, permesso_codice)
);

CREATE TABLE utenti_ruoli (
    utente_id     bigint NOT NULL REFERENCES utenti(id) ON DELETE CASCADE,
    ruolo_codice  text   NOT NULL REFERENCES ruoli(codice),
    PRIMARY KEY (utente_id, ruolo_codice)
);

-- ---------------------------------------------------------------------
--  Dati iniziali (bozza: da far approvare dal direttivo)
-- ---------------------------------------------------------------------

INSERT INTO permessi (codice, descrizione) VALUES
    ('CASSA_LETTURA',     'Consultare saldi, movimenti e rendiconti di cassa'),
    ('CASSA_SCRITTURA',   'Registrare movimenti, giroconti e storni'),
    ('CASSA_SERALE',      'Chiusura serale e saldo del punto incontro'),
    ('SOCI_LETTURA',      'Consultare l''elenco dei soci'),
    ('SOCI_SCRITTURA',    'Gestire soci e tesseramenti'),
    ('DOCUMENTI_LETTURA', 'Consultare documenti e rendiconti approvati'),
    ('DOCUMENTI_CARICA',  'Caricare documenti'),
    ('VERBALI_SCRITTURA', 'Redigere i verbali'),
    ('UTENTI_GESTIONE',   'Gestire utenti e ruoli');

INSERT INTO ruoli (codice, descrizione) VALUES
    ('ADMIN',        'Gestione utenti e ruoli'),
    ('TESORIERE',    'Gestione completa della cassa'),
    ('PRESIDENTE',   'Soci, documenti e verbali'),
    ('SEGRETARIO',   'Soci, documenti e verbali'),
    ('CONSIGLIERE',  'Consultazione completa di cassa e soci'),
    ('CASSA_SERALE', 'Chiusura serale del punto incontro'),
    ('SOCIO',        'Accesso base');

INSERT INTO ruoli_permessi (ruolo_codice, permesso_codice) VALUES
    ('ADMIN',        'UTENTI_GESTIONE'),

    ('TESORIERE',    'CASSA_LETTURA'),
    ('TESORIERE',    'CASSA_SCRITTURA'),
    ('TESORIERE',    'CASSA_SERALE'),
    ('TESORIERE',    'DOCUMENTI_LETTURA'),
    ('TESORIERE',    'DOCUMENTI_CARICA'),

    ('PRESIDENTE',   'CASSA_LETTURA'),
    ('PRESIDENTE',   'SOCI_LETTURA'),
    ('PRESIDENTE',   'SOCI_SCRITTURA'),
    ('PRESIDENTE',   'DOCUMENTI_LETTURA'),
    ('PRESIDENTE',   'DOCUMENTI_CARICA'),
    ('PRESIDENTE',   'VERBALI_SCRITTURA'),

    ('SEGRETARIO',   'CASSA_LETTURA'),
    ('SEGRETARIO',   'SOCI_LETTURA'),
    ('SEGRETARIO',   'SOCI_SCRITTURA'),
    ('SEGRETARIO',   'DOCUMENTI_LETTURA'),
    ('SEGRETARIO',   'DOCUMENTI_CARICA'),
    ('SEGRETARIO',   'VERBALI_SCRITTURA'),

    ('CONSIGLIERE',  'CASSA_LETTURA'),
    ('CONSIGLIERE',  'SOCI_LETTURA'),
    ('CONSIGLIERE',  'DOCUMENTI_LETTURA'),

    ('CASSA_SERALE', 'CASSA_SERALE'),

    ('SOCIO',        'DOCUMENTI_LETTURA');

-- ---------------------------------------------------------------------
--  Permessi dell'utente applicativo
-- ---------------------------------------------------------------------

GRANT USAGE ON SCHEMA public TO ${app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES    IN SCHEMA public TO ${app_user};
GRANT USAGE, SELECT                  ON ALL SEQUENCES IN SCHEMA public TO ${app_user};

-- Lo storico delle migrazioni è affare del solo proprietario
REVOKE ALL ON flyway_schema_history FROM ${app_user};

-- Le tabelle delle migrazioni future ricevono automaticamente i permessi
-- standard: le eccezioni (es. niente DELETE sui movimenti) vanno revocate
-- nella migrazione che crea la tabella
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ${app_user};
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO ${app_user};
