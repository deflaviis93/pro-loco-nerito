-- =====================================================================
--  V12 - Ruoli statutari: socio, consigliere, vicepresidente, segretario,
--        tesoriere, presidente, più il ruolo tecnico amministratore.
--
--  Le associazioni ruolo → permesso ripartono da zero. Ogni ruolo è
--  completo da solo: chi è nel direttivo non ha bisogno anche di SOCIO.
--  Cambiano: ADMIN diventa AMMINISTRATORE, CASSA_SERALE sparisce (chi lo
--  aveva diventa SOCIO), VERBALI_SCRITTURA sparisce (tornerà con i verbali).
--
-- =====================================================================

-- Ordine in cui mostrare i ruoli (menu, pagina dei ruoli)
ALTER TABLE ruoli ADD COLUMN ordine smallint NOT NULL DEFAULT 100;

-- ---------------------------------------------------------------------
--  RUOLI
-- ---------------------------------------------------------------------

INSERT INTO ruoli (codice, descrizione) VALUES
    ('AMMINISTRATORE', 'Ruolo tecnico: tutto, compresi utenti e ruoli'),
    ('VICEPRESIDENTE', 'Consultazione di cassa, punto incontro, eventi, soci e documenti');

-- ADMIN → AMMINISTRATORE, CASSA_SERALE → SOCIO
INSERT INTO utenti_ruoli (utente_id, ruolo_codice)
SELECT utente_id, 'AMMINISTRATORE' FROM utenti_ruoli WHERE ruolo_codice = 'ADMIN'
ON CONFLICT DO NOTHING;
INSERT INTO utenti_ruoli (utente_id, ruolo_codice)
SELECT utente_id, 'SOCIO' FROM utenti_ruoli WHERE ruolo_codice = 'CASSA_SERALE'
ON CONFLICT DO NOTHING;
DELETE FROM utenti_ruoli WHERE ruolo_codice IN ('ADMIN', 'CASSA_SERALE');

-- ruoli_permessi ha ON DELETE CASCADE
DELETE FROM ruoli WHERE codice IN ('ADMIN', 'CASSA_SERALE');

UPDATE ruoli r SET descrizione = v.descrizione, ordine = v.ordine
FROM (VALUES
    ('PRESIDENTE',     'Tutto, compresi utenti e ruoli',                                    10),
    ('VICEPRESIDENTE', 'Consultazione di cassa, punto incontro, eventi, soci e documenti',  20),
    ('SEGRETARIO',     'Soci e documenti; consultazione di cassa, punto incontro ed eventi', 30),
    ('TESORIERE',      'Conti, punto incontro ed eventi; consultazione di soci e documenti', 40),
    ('CONSIGLIERE',    'Consultazione di cassa, punto incontro, eventi, soci e documenti',  50),
    ('AMMINISTRATORE', 'Ruolo tecnico: tutto, compresi utenti e ruoli',                     60),
    ('SOCIO',          'Documenti per i soci e il proprio profilo',                         70)
) AS v(codice, descrizione, ordine)
WHERE r.codice = v.codice;

-- ---------------------------------------------------------------------
--  PERMESSI
-- ---------------------------------------------------------------------

DELETE FROM permessi WHERE codice = 'VERBALI_SCRITTURA';

UPDATE permessi p SET descrizione = v.descrizione
FROM (VALUES
    ('CASSA_LETTURA',       'Consultare conti, movimenti, giustificativi, punto incontro ed eventi'),
    ('CONTO_CASSA',         'Registrare entrate, spese e giroconti dalla cassa contanti e impostarla'),
    ('CONTO_BANCA',         'Registrare entrate, spese e giroconti dal conto corrente e impostarlo'),
    ('PUNTO_INCONTRO',      'Conteggio di chiusura e contanti di partenza del punto incontro'),
    ('EVENTI_GESTIONE',     'Creare e modificare eventi e loro voci'),
    ('SOCI_LETTURA',        'Consultare il libro dei soci'),
    ('SOCI_SCRITTURA',      'Inserire, modificare e invitare i soci'),
    ('DOCUMENTI_LETTURA',   'Consultare i documenti per tutti i soci'),
    ('DOCUMENTI_RISERVATI', 'Consultare i documenti riservati al direttivo'),
    ('DOCUMENTI_CARICA',    'Caricare, modificare e archiviare documenti'),
    ('UTENTI_GESTIONE',     'Assegnare i ruoli e gestire l''accesso di chi ha un ruolo')
) AS v(codice, descrizione)
WHERE p.codice = v.codice;

-- ---------------------------------------------------------------------
--  RUOLI → PERMESSI (da zero)
-- ---------------------------------------------------------------------

DELETE FROM ruoli_permessi;

-- Presidente e amministratore: tutti i permessi
INSERT INTO ruoli_permessi (ruolo_codice, permesso_codice)
SELECT r.codice, p.codice
FROM (VALUES ('PRESIDENTE'), ('AMMINISTRATORE')) AS r(codice)
CROSS JOIN permessi p;

INSERT INTO ruoli_permessi (ruolo_codice, permesso_codice) VALUES
    ('TESORIERE', 'CASSA_LETTURA'),
    ('TESORIERE', 'CONTO_CASSA'),
    ('TESORIERE', 'CONTO_BANCA'),
    ('TESORIERE', 'PUNTO_INCONTRO'),
    ('TESORIERE', 'EVENTI_GESTIONE'),
    ('TESORIERE', 'SOCI_LETTURA'),
    ('TESORIERE', 'DOCUMENTI_LETTURA'),
    ('TESORIERE', 'DOCUMENTI_RISERVATI'),

    ('SEGRETARIO', 'SOCI_SCRITTURA'),
    ('SEGRETARIO', 'DOCUMENTI_CARICA'),

    ('SOCIO',     'DOCUMENTI_LETTURA');

-- Vicepresidente, segretario e consigliere: solo consultazione
INSERT INTO ruoli_permessi (ruolo_codice, permesso_codice)
SELECT r.codice, p.codice
FROM (VALUES ('VICEPRESIDENTE'), ('SEGRETARIO'), ('CONSIGLIERE')) AS r(codice)
CROSS JOIN (VALUES ('CASSA_LETTURA'), ('SOCI_LETTURA'),
                   ('DOCUMENTI_LETTURA'), ('DOCUMENTI_RISERVATI')) AS p(codice);
