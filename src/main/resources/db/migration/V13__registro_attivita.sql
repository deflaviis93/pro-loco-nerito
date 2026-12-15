-- =====================================================================
--  V13 - Registro delle attività: chi ha fatto cosa, e quando
--
--  Per le operazioni che non lasciano già traccia nelle loro tabelle:
--  soci, accessi, ruoli, eventi e voci, modifiche ai documenti, motivo
--  delle spese senza documento. Movimenti, serate, giustificativi,
--  caricamento dei documenti e saldi di partenza hanno già chi e quando
--  (registrato_da, caricato_da, correzioni_partenza): non si ripetono qui.
--
--  Sola aggiunta: l'app scrive e legge, non modifica né cancella.
--  Nei dettagli solo codici e NOMI dei campi cambiati, mai i valori
--  (niente dati personali copiati qui: restano solo nell'anagrafica).
--  Per ora si consulta solo dal database.
--
--  Placeholder Flyway: ${app_user} = utente Postgres dell'applicazione
-- =====================================================================

CREATE TABLE registro_attivita (
    id          bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    quando      timestamptz NOT NULL DEFAULT now(),
    -- Chi l'ha fatto (per invito accettato e password reimpostata: il titolare del link)
    utente_id   bigint      NOT NULL REFERENCES utenti(id),
    -- Codici dell'app (registro/Azione e registro/Oggetto), es. SOCIO_MODIFICATO su SOCIO 12
    azione      text        NOT NULL CHECK (azione ~ '^[A-Z_]{3,40}$'),
    oggetto     text        NOT NULL CHECK (oggetto ~ '^[A-Z_]{3,40}$'),
    oggetto_id  bigint,
    dettagli    text        CHECK (length(dettagli) <= 1000)
);

CREATE INDEX ix_registro_attivita_oggetto ON registro_attivita (oggetto, oggetto_id);
CREATE INDEX ix_registro_attivita_quando  ON registro_attivita (quando DESC);
CREATE INDEX ix_registro_attivita_utente  ON registro_attivita (utente_id);

REVOKE UPDATE, DELETE, TRUNCATE ON registro_attivita FROM ${app_user};
