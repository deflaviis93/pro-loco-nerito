-- =====================================================================
--  V7 - Soci e accesso all'app
--
--  Ogni socio è una riga di utenti, anche senza password: l'anagrafica
--  (il libro soci) e l'account stanno insieme. data_ammissione NULL =
--  non è un socio (es. l'amministratore tecnico).
--
--  Si entra con l'email (o con lo username, che resta per l'amministratore
--  iniziale): per i soci lo username non serve. Un socio senza email esiste,
--  ma non può essere invitato.
--
--  token_utente: inviti e reset della password. Si salva solo l'hash
--  (SHA-256) del token: chi legge il database non può usare i link.
--
--  Nessun dato personale qui: i soci li inserisce l'app.
-- =====================================================================

ALTER TABLE utenti
    ALTER COLUMN username DROP NOT NULL,
    ALTER COLUMN email    DROP NOT NULL,
    ADD COLUMN telefono         text,
    ADD COLUMN codice_fiscale   text,
    ADD COLUMN data_nascita     date,
    ADD COLUMN luogo_nascita    text,
    ADD COLUMN indirizzo        text,
    ADD COLUMN cap              text,
    ADD COLUMN comune           text,
    ADD COLUMN provincia        text,
    ADD COLUMN data_ammissione  date,
    ADD COLUMN data_cessazione  date,
    ADD COLUMN note             text,
    -- Chi ha una password deve poter entrare con qualcosa
    ADD CONSTRAINT ck_utenti_credenziali
        CHECK (password_hash IS NULL OR username IS NOT NULL OR email IS NOT NULL),
    ADD CONSTRAINT ck_utenti_cessazione
        CHECK (data_cessazione IS NULL OR data_ammissione IS NULL OR data_cessazione >= data_ammissione),
    ADD CONSTRAINT ck_utenti_codice_fiscale
        CHECK (codice_fiscale IS NULL OR codice_fiscale ~ '^[A-Z0-9]{16}$');

CREATE UNIQUE INDEX ux_utenti_codice_fiscale ON utenti (codice_fiscale);

-- I soci non si cancellano: si imposta la data di cessazione
REVOKE DELETE ON utenti FROM ${app_user};

CREATE TABLE token_utente (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    utente_id   bigint      NOT NULL REFERENCES utenti(id),
    tipo        text        NOT NULL CHECK (tipo IN ('INVITO', 'RESET_PASSWORD')),
    token_hash  text        NOT NULL UNIQUE,
    scade_il    timestamptz NOT NULL,
    usato_il    timestamptz,
    creato_il   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ix_token_utente_utente ON token_utente (utente_id);

-- Anche il tesoriere gestisce i soci (presidente e segretario lo fanno già)
INSERT INTO ruoli_permessi (ruolo_codice, permesso_codice) VALUES
    ('TESORIERE', 'SOCI_LETTURA'),
    ('TESORIERE', 'SOCI_SCRITTURA');
