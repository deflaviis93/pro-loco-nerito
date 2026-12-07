-- =====================================================================
--  V8 - "Ricordami" (remember me di Spring Security)
--
--  Tabella con i nomi e le colonne che si aspetta JdbcTokenRepositoryImpl.
--  Una riga per dispositivo: series fissa, token che cambia a ogni uso.
--  username = nome utente per Spring (lo username o, per i soci, l'email):
--  text invece di varchar(64), perché un'email può essere più lunga.
-- =====================================================================

CREATE TABLE persistent_logins (
    username   text        NOT NULL,
    series     varchar(64) PRIMARY KEY,
    token      varchar(64) NOT NULL,
    last_used  timestamp   NOT NULL
);
CREATE INDEX ix_persistent_logins_username ON persistent_logins (username);
