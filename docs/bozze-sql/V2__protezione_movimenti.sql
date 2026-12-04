-- =====================================================================
--  V2 - Protezione dello storico della cassa
--  I movimenti e le chiusure non si cancellano e non si alterano:
--  gli errori si correggono con uno storno.
--
--  Placeholder Flyway: ${app_user} = utente Postgres usato dall'applicazione
--  (spring.flyway.placeholders.app_user)
-- =====================================================================

-- ---------------------------------------------------------------------
--  1. Trigger: vale per TUTTI, anche per il proprietario dello schema.
--     Per un intervento eccezionale il proprietario deve disattivarlo
--     esplicitamente (ALTER TABLE ... DISABLE TRIGGER ...).
-- ---------------------------------------------------------------------

CREATE FUNCTION fn_movimenti_immutabili() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'I movimenti non si cancellano: registra uno storno (movimento %)', OLD.id
            USING ERRCODE = 'P0001';
    END IF;

    -- Campi che definiscono il movimento: non si toccano
    IF NEW.client_uuid            IS DISTINCT FROM OLD.client_uuid
    OR NEW.data                   IS DISTINCT FROM OLD.data
    OR NEW.importo                IS DISTINCT FROM OLD.importo
    OR NEW.conto_da               IS DISTINCT FROM OLD.conto_da
    OR NEW.conto_a                IS DISTINCT FROM OLD.conto_a
    OR NEW.storno_di              IS DISTINCT FROM OLD.storno_di
    OR NEW.registrato_da          IS DISTINCT FROM OLD.registrato_da
    OR NEW.creato_sul_dispositivo IS DISTINCT FROM OLD.creato_sul_dispositivo
    OR NEW.ricevuto_il            IS DISTINCT FROM OLD.ricevuto_il
    THEN
        RAISE EXCEPTION 'Data, importo e conti di un movimento non si modificano: registra uno storno (movimento %)', OLD.id
            USING ERRCODE = 'P0001';
    END IF;

    -- Restano modificabili: descrizione, motivo_senza_documento,
    -- categoria_id ed evento_id (correzione della classificazione)
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_movimenti_immutabili
    BEFORE UPDATE OR DELETE ON movimenti
    FOR EACH ROW EXECUTE FUNCTION fn_movimenti_immutabili();


CREATE FUNCTION fn_chiusure_immutabili() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Le chiusure di cassa non si cancellano (chiusura %)', OLD.id
            USING ERRCODE = 'P0001';
    END IF;

    -- Si può solo aggiungere o correggere la nota
    IF ROW(NEW.id, NEW.data, NEW.conto_id, NEW.banconote, NEW.monete,
           NEW.saldo_calcolato, NEW.registrato_da, NEW.registrato_il)
       IS DISTINCT FROM
       ROW(OLD.id, OLD.data, OLD.conto_id, OLD.banconote, OLD.monete,
           OLD.saldo_calcolato, OLD.registrato_da, OLD.registrato_il)
    THEN
        RAISE EXCEPTION 'Di una chiusura di cassa si può modificare solo la nota (chiusura %)', OLD.id
            USING ERRCODE = 'P0001';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_chiusure_immutabili
    BEFORE UPDATE OR DELETE ON chiusure_cassa
    FOR EACH ROW EXECUTE FUNCTION fn_chiusure_immutabili();

-- ---------------------------------------------------------------------
--  2. Permessi dell'utente applicativo: seconda linea di difesa
-- ---------------------------------------------------------------------

GRANT USAGE ON SCHEMA public TO ${app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES    IN SCHEMA public TO ${app_user};
GRANT USAGE, SELECT                  ON ALL SEQUENCES IN SCHEMA public TO ${app_user};

REVOKE DELETE   ON movimenti, chiusure_cassa FROM ${app_user};
REVOKE TRUNCATE ON ALL TABLES IN SCHEMA public FROM ${app_user};

-- Le tabelle create dalle migrazioni future ricevono automaticamente
-- i permessi standard (le eccezioni vanno revocate nella migrazione)
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ${app_user};
ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO ${app_user};
