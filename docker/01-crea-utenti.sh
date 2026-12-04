#!/bin/bash
# Script di inizializzazione per il container Postgres.
# Montalo in /docker-entrypoint-initdb.d/ : viene eseguito solo
# alla prima creazione del volume dei dati.
#
# Variabili d'ambiente richieste (da .env o secrets, mai nel repository):
#   DB_OWNER_PASSWORD  password del proprietario dello schema (usato da Flyway)
#   DB_APP_PASSWORD    password dell'utente dell'applicazione
set -euo pipefail

psql -v ON_ERROR_STOP=1 \
     --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
     -v owner_pwd="$DB_OWNER_PASSWORD" \
     -v app_pwd="$DB_APP_PASSWORD" <<'EOSQL'
CREATE ROLE proloco_owner LOGIN PASSWORD :'owner_pwd';
CREATE ROLE proloco_app   LOGIN PASSWORD :'app_pwd';

-- Database e schema public appartengono al proprietario: tutte le tabelle saranno sue
ALTER DATABASE :"DBNAME" OWNER TO proloco_owner;
ALTER SCHEMA public OWNER TO proloco_owner;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT CONNECT ON DATABASE :"DBNAME" TO proloco_app;
EOSQL
