-- =====================================================================
--  V4 - Eventi: a cosa sono destinati i soldi
--
--  Il conto dice DOVE sono i soldi, l'evento A COSA sono destinati.
--  Un movimento senza evento è del fondo generale.
--  - vincolato = true: fondo che si porta avanti negli anni (es. Natale):
--    quello che avanza resta destinato all'evento, si guarda anno per anno;
--  - le voci dividono un evento nelle sue parti (es. carretto bevande,
--    fuoco, addobbi): ogni voce può avere entrate e spese;
--  - la categoria resta quella generale (rendiconto, Modello D).
--  Eventi e voci non si cancellano: si archiviano (attivo = false).
--
--  Placeholder Flyway: ${app_user} = utente Postgres dell'applicazione
-- =====================================================================

INSERT INTO permessi (codice, descrizione) VALUES
    ('EVENTI_GESTIONE', 'Creare e modificare eventi e loro voci');

INSERT INTO ruoli_permessi (ruolo_codice, permesso_codice) VALUES
    ('TESORIERE', 'EVENTI_GESTIONE');

CREATE TABLE eventi (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome         text    NOT NULL UNIQUE,
    vincolato    boolean NOT NULL DEFAULT false,
    data_inizio  date,
    data_fine    date,
    note         text,
    attivo       boolean NOT NULL DEFAULT true,
    CONSTRAINT ck_eventi_date CHECK (data_fine IS NULL OR data_inizio IS NULL OR data_fine >= data_inizio)
);

CREATE TABLE voci_evento (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    evento_id  bigint  NOT NULL REFERENCES eventi(id),
    nome       text    NOT NULL,
    attiva     boolean NOT NULL DEFAULT true,
    CONSTRAINT uq_voci_evento_nome UNIQUE (evento_id, nome),
    -- Per il vincolo composto sui movimenti: la voce è di quell'evento
    CONSTRAINT uq_voci_evento_id UNIQUE (evento_id, id)
);

ALTER TABLE movimenti
    ADD COLUMN evento_id bigint REFERENCES eventi(id),
    ADD COLUMN voce_id   bigint,
    -- La voce appartiene all'evento del movimento (se la voce è NULL non si controlla)
    ADD CONSTRAINT fk_movimenti_voce FOREIGN KEY (evento_id, voce_id) REFERENCES voci_evento(evento_id, id),
    ADD CONSTRAINT ck_mov_voce_con_evento CHECK (voce_id IS NULL OR evento_id IS NOT NULL),
    -- Spostare soldi tra conti non cambia a cosa sono destinati: giroconti senza evento
    ADD CONSTRAINT ck_mov_evento_no_giroconti CHECK (evento_id IS NULL OR categoria_id IS NOT NULL);

CREATE INDEX ix_movimenti_evento ON movimenti(evento_id);

-- Evento e voce: attivi per i nuovi movimenti, uguali all'originale negli storni,
-- correggibili dopo (come la categoria) ma non su storni e movimenti stornati
CREATE FUNCTION fn_movimenti_eventi() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_originale movimenti%ROWTYPE;
BEGIN
    IF TG_OP = 'INSERT' AND NEW.storno_di IS NOT NULL THEN
        SELECT * INTO v_originale FROM movimenti WHERE id = NEW.storno_di;
        IF (NEW.evento_id, NEW.voce_id) IS DISTINCT FROM (v_originale.evento_id, v_originale.voce_id) THEN
            RAISE EXCEPTION 'Lo storno deve avere lo stesso evento e la stessa voce (movimento %)', v_originale.id
                USING ERRCODE = 'P0001';
        END IF;
        RETURN NEW;
    END IF;

    IF TG_OP = 'UPDATE' THEN
        IF (NEW.evento_id, NEW.voce_id) IS NOT DISTINCT FROM (OLD.evento_id, OLD.voce_id) THEN
            RETURN NEW;
        END IF;
        IF OLD.storno_di IS NOT NULL OR EXISTS (SELECT 1 FROM movimenti WHERE storno_di = OLD.id) THEN
            RAISE EXCEPTION 'Evento e voce di un movimento stornato o di uno storno non si cambiano (movimento %)', OLD.id
                USING ERRCODE = 'P0001';
        END IF;
    END IF;

    IF NEW.evento_id IS NOT NULL AND NOT (SELECT attivo FROM eventi WHERE id = NEW.evento_id) THEN
        RAISE EXCEPTION 'L''evento è archiviato' USING ERRCODE = 'P0001';
    END IF;
    IF NEW.voce_id IS NOT NULL AND NOT (SELECT attiva FROM voci_evento WHERE id = NEW.voce_id) THEN
        RAISE EXCEPTION 'La voce dell''evento è archiviata' USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_movimenti_eventi
    BEFORE INSERT OR UPDATE ON movimenti
    FOR EACH ROW EXECUTE FUNCTION fn_movimenti_eventi();

-- ---------------------------------------------------------------------
--  PERMESSI DELL'UTENTE APPLICATIVO
-- ---------------------------------------------------------------------

-- Evento e voce di un movimento si possono correggere (come descrizione e categoria)
GRANT UPDATE (evento_id, voce_id) ON movimenti TO ${app_user};

-- Eventi e voci si archiviano, non si cancellano
REVOKE DELETE ON eventi, voci_evento FROM ${app_user};
