-- =====================================================================
--  V5 - Il punto incontro esce dalla cassa
--
--  La cassa ha solo due conti: Cassa (contanti del tesoriere) e Conto
--  corrente. Il punto incontro diventa una funzionalità a parte:
--  - il cassetto del bar NON è un conto: i suoi contanti non sono nei saldi.
--    I contanti dati al bar dalla Cassa si registrano come uscita
--    "Fondo cassa punto incontro";
--  - a fine serata si contano banconote e monete (tabella serate): l'incasso
--    della serata è contato - contanti a inizio serata (anche negativo);
--  - chi chiude sceglie quanto portare via: entra nella cassa come entrata
--    "Incasso bar", nello stesso momento in cui si registra il conteggio:
--    è l'unico punto di contatto tra punto incontro e cassa.
--
--  Nello staging (dati inventati) il vecchio conto Punto incontro resta,
--  dismesso, con i suoi movimenti; i vecchi conteggi si eliminano.
--
--  Placeholder Flyway: ${app_user} = utente Postgres dell'applicazione
-- =====================================================================

-- ---------------------------------------------------------------------
--  PERMESSI: PUNTO_INCONTRO al posto di CONTO_PUNTO_INCONTRO
-- ---------------------------------------------------------------------

INSERT INTO permessi (codice, descrizione) VALUES
    ('PUNTO_INCONTRO', 'Gestire il punto incontro: conteggio di chiusura e contanti iniziali');

INSERT INTO ruoli_permessi (ruolo_codice, permesso_codice) VALUES
    ('TESORIERE',    'PUNTO_INCONTRO'),
    ('CASSA_SERALE', 'PUNTO_INCONTRO');

-- ---------------------------------------------------------------------
--  IL VECCHIO CONTO PUNTO INCONTRO: dismesso (i movimenti non si cancellano)
-- ---------------------------------------------------------------------

-- Il trigger impedisce di cambiare codice e permesso: qui serve farlo una volta
ALTER TABLE conti DISABLE TRIGGER trg_conti_controlli;
UPDATE conti
   SET codice = NULL,
       nome = nome || ' (dismesso)',
       attivo = false,
       permesso = 'CONTO_CASSA'
 WHERE codice = 'PUNTO_INCONTRO';
ALTER TABLE conti ENABLE TRIGGER trg_conti_controlli;

-- ruoli_permessi ha ON DELETE CASCADE
DELETE FROM permessi WHERE codice = 'CONTO_PUNTO_INCONTRO';

UPDATE ruoli SET descrizione = 'Conteggio di chiusura del punto incontro' WHERE codice = 'CASSA_SERALE';

-- ---------------------------------------------------------------------
--  VIA I CONTEGGI DAI CONTI
-- ---------------------------------------------------------------------

DROP TRIGGER trg_movimenti_conti_con_conteggio ON movimenti;
DROP FUNCTION fn_movimenti_conti_con_conteggio();

ALTER TABLE movimenti DROP COLUMN chiusura_id;
DROP TABLE chiusure_cassa;
DROP FUNCTION fn_chiusure_controlli();
DROP FUNCTION fn_chiusure_quadratura();

DROP VIEW v_saldi;

ALTER TABLE conti
    DROP COLUMN fondo_cassa,
    DROP CONSTRAINT conti_codice_check,
    ADD CONSTRAINT ck_conti_codice CHECK (codice IN ('CASSA', 'BANCA'));

CREATE VIEW v_saldi AS
SELECT c.id, c.codice, c.nome, c.tipo, c.attivo, fn_saldo_conto(c.id) AS saldo
FROM conti c;

CREATE OR REPLACE FUNCTION fn_conti_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.codice, NEW.permesso) IS DISTINCT FROM (OLD.codice, OLD.permesso) THEN
        RAISE EXCEPTION 'Codice e permesso del conto "%" non si cambiano', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
    IF (NEW.saldo_iniziale, NEW.data_saldo_iniziale, NEW.tipo)
       IS DISTINCT FROM (OLD.saldo_iniziale, OLD.data_saldo_iniziale, OLD.tipo)
       AND EXISTS (SELECT 1 FROM movimenti WHERE conto_da = OLD.id OR conto_a = OLD.id)
    THEN
        RAISE EXCEPTION 'Il conto "%" ha già delle registrazioni: saldo iniziale, data e tipo non si cambiano', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$;

-- Come in V2, senza chiusura_id
CREATE OR REPLACE FUNCTION fn_movimenti_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_tipo_categoria text;
    v_originale      movimenti%ROWTYPE;
    v_conto          record;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'I movimenti non si cancellano: registra uno storno (movimento %)', OLD.id
            USING ERRCODE = 'P0001';
    END IF;

    IF TG_OP = 'UPDATE' THEN
        -- Si possono correggere solo descrizione e categoria (ed evento e voce, V4)
        IF (NEW.id, NEW.client_uuid, NEW.data, NEW.importo, NEW.conto_da, NEW.conto_a,
            NEW.storno_di, NEW.registrato_da, NEW.registrato_il)
           IS DISTINCT FROM
           (OLD.id, OLD.client_uuid, OLD.data, OLD.importo, OLD.conto_da, OLD.conto_a,
            OLD.storno_di, OLD.registrato_da, OLD.registrato_il)
        THEN
            RAISE EXCEPTION 'Data, importo e conti di un movimento non si modificano: registra uno storno (movimento %)', OLD.id
                USING ERRCODE = 'P0001';
        END IF;
        IF NEW.categoria_id IS DISTINCT FROM OLD.categoria_id
           AND (OLD.storno_di IS NOT NULL OR EXISTS (SELECT 1 FROM movimenti WHERE storno_di = OLD.id))
        THEN
            RAISE EXCEPTION 'La categoria di un movimento stornato o di uno storno non si cambia (movimento %)', OLD.id
                USING ERRCODE = 'P0001';
        END IF;
    END IF;

    -- Categoria coerente con il tipo di movimento
    IF NEW.categoria_id IS NOT NULL THEN
        SELECT tipo INTO v_tipo_categoria FROM categorie WHERE id = NEW.categoria_id;
        IF (NEW.conto_da IS NULL AND v_tipo_categoria <> 'ENTRATA')
        OR (NEW.conto_a  IS NULL AND v_tipo_categoria <> 'USCITA') THEN
            RAISE EXCEPTION 'La categoria non è coerente con il tipo di movimento (entrata/uscita)'
                USING ERRCODE = 'P0001';
        END IF;
    END IF;

    IF TG_OP = 'INSERT' THEN
        IF NEW.storno_di IS NULL THEN
            -- Conti attivi e data non anteriore al saldo iniziale
            FOR v_conto IN
                SELECT nome, attivo, data_saldo_iniziale FROM conti WHERE id IN (NEW.conto_da, NEW.conto_a)
            LOOP
                IF NOT v_conto.attivo THEN
                    RAISE EXCEPTION 'Il conto "%" non è attivo', v_conto.nome USING ERRCODE = 'P0001';
                END IF;
                IF NEW.data < v_conto.data_saldo_iniziale THEN
                    RAISE EXCEPTION 'Data anteriore al saldo iniziale del conto "%" (%)',
                        v_conto.nome, v_conto.data_saldo_iniziale USING ERRCODE = 'P0001';
                END IF;
            END LOOP;
        ELSE
            -- Lo storno è l'esatto opposto dell'originale
            SELECT * INTO v_originale FROM movimenti WHERE id = NEW.storno_di;
            IF v_originale.storno_di IS NOT NULL THEN
                RAISE EXCEPTION 'Uno storno non si storna (movimento %)', v_originale.id USING ERRCODE = 'P0001';
            END IF;
            IF NEW.importo <> -v_originale.importo
               OR NEW.conto_da     IS DISTINCT FROM v_originale.conto_da
               OR NEW.conto_a      IS DISTINCT FROM v_originale.conto_a
               OR NEW.categoria_id IS DISTINCT FROM v_originale.categoria_id
               OR NEW.data < v_originale.data
            THEN
                RAISE EXCEPTION 'Lo storno deve avere stessi conti e categoria e importo opposto (movimento %)', v_originale.id
                    USING ERRCODE = 'P0001';
            END IF;
        END IF;
    END IF;

    RETURN NEW;
END;
$$;

-- I contanti dati al bar escono dalla cassa
INSERT INTO categorie (nome, tipo) VALUES
    ('Fondo cassa punto incontro', 'USCITA');

-- ---------------------------------------------------------------------
--  CASSETTI: dove si contano i contanti a fine serata
--    Oggi uno solo, il punto incontro (codice PUNTO_INCONTRO). La tabella
--    permette altri cassetti (per esempio quelli inventati dei test).
-- ---------------------------------------------------------------------

CREATE TABLE cassetti (
    id                   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codice               text          UNIQUE CHECK (codice IN ('PUNTO_INCONTRO')),
    nome                 text          NOT NULL UNIQUE,
    -- Contanti nel cassetto prima della prima serata contata con l'app
    contanti_iniziali    numeric(12,2) NOT NULL DEFAULT 0 CHECK (contanti_iniziali >= 0),
    data_inizio          date          NOT NULL,
    -- Il conto dove entrano i contanti portati via dal cassetto
    conto_versamento_id  bigint        NOT NULL REFERENCES conti(id),
    -- Chi lo ha conta le serate e cambia le impostazioni
    permesso             text          NOT NULL REFERENCES permessi(codice)
);

-- ---------------------------------------------------------------------
--  SERATE: un conteggio di chiusura per serata, in ordine di data
--    incasso = contato - inizio      (negativo se nel cassetto c'è meno)
--    resta   = contato - versato     (l'inizio della serata successiva)
-- ---------------------------------------------------------------------

CREATE TABLE serate (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    client_uuid    uuid          NOT NULL UNIQUE,   -- dal telefono: un doppio invio non la duplica
    cassetto_id    bigint        NOT NULL REFERENCES cassetti(id),
    data           date          NOT NULL,          -- dopo mezzanotte resta il giorno prima
    inizio         numeric(12,2) NOT NULL,          -- contanti a inizio serata
    banconote      numeric(12,2) NOT NULL CHECK (banconote >= 0),
    monete         numeric(12,2) NOT NULL CHECK (monete >= 0),
    contato        numeric(12,2) GENERATED ALWAYS AS (banconote + monete) STORED,
    incasso        numeric(12,2) GENERATED ALWAYS AS (banconote + monete - inizio) STORED,
    versato        numeric(12,2) NOT NULL DEFAULT 0 CHECK (versato >= 0),
    resta          numeric(12,2) GENERATED ALWAYS AS (banconote + monete - versato) STORED,
    -- L'entrata "Incasso bar" nel conto di versamento (solo se si è versato qualcosa)
    movimento_id   bigint        UNIQUE REFERENCES movimenti(id),
    note           text,
    registrato_da  bigint        NOT NULL REFERENCES utenti(id),
    registrato_il  timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT uq_serate_cassetto_data UNIQUE (cassetto_id, data),
    -- Le banconote in euro valgono tutte multipli di 5
    CONSTRAINT ck_serate_banconote_multiplo_5 CHECK (banconote % 5 = 0),
    CONSTRAINT ck_serate_versato CHECK (versato <= banconote + monete),
    CONSTRAINT ck_serate_movimento CHECK ((versato = 0) = (movimento_id IS NULL))
);

-- Impostazioni del cassetto: contanti iniziali e data non cambiano dopo la prima serata;
-- codice, permesso e conto di versamento non cambiano mai
CREATE FUNCTION fn_cassetti_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.codice, NEW.permesso, NEW.conto_versamento_id)
       IS DISTINCT FROM (OLD.codice, OLD.permesso, OLD.conto_versamento_id) THEN
        RAISE EXCEPTION 'Codice, permesso e conto di versamento di "%" non si cambiano', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
    IF (NEW.contanti_iniziali, NEW.data_inizio) IS DISTINCT FROM (OLD.contanti_iniziali, OLD.data_inizio)
       AND EXISTS (SELECT 1 FROM serate WHERE cassetto_id = OLD.id)
    THEN
        RAISE EXCEPTION '"%" ha già delle serate contate: contanti iniziali e data non si cambiano', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_cassetti_controlli
    BEFORE UPDATE ON cassetti
    FOR EACH ROW EXECUTE FUNCTION fn_cassetti_controlli();

CREATE FUNCTION fn_serate_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_cassetto   cassetti%ROWTYPE;
    v_inizio     numeric;
    v_movimento  movimenti%ROWTYPE;
    v_categoria  text;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'I conteggi delle serate non si cancellano (serata %)', OLD.id USING ERRCODE = 'P0001';
    END IF;

    IF TG_OP = 'UPDATE' THEN
        -- Si può solo aggiungere o correggere la nota
        IF ROW(NEW.id, NEW.client_uuid, NEW.cassetto_id, NEW.data, NEW.inizio, NEW.banconote, NEW.monete,
               NEW.versato, NEW.movimento_id, NEW.registrato_da, NEW.registrato_il)
           IS DISTINCT FROM
           ROW(OLD.id, OLD.client_uuid, OLD.cassetto_id, OLD.data, OLD.inizio, OLD.banconote, OLD.monete,
               OLD.versato, OLD.movimento_id, OLD.registrato_da, OLD.registrato_il)
        THEN
            RAISE EXCEPTION 'Di una serata si può modificare solo la nota (serata %)', OLD.id
                USING ERRCODE = 'P0001';
        END IF;
        RETURN NEW;
    END IF;

    -- INSERT: il lock sul cassetto mette in fila le serate dello stesso cassetto
    SELECT * INTO v_cassetto FROM cassetti WHERE id = NEW.cassetto_id FOR UPDATE;

    IF NEW.data < v_cassetto.data_inizio THEN
        RAISE EXCEPTION 'Data anteriore all''inizio di "%" (%)', v_cassetto.nome, v_cassetto.data_inizio
            USING ERRCODE = 'P0001';
    END IF;
    IF EXISTS (SELECT 1 FROM serate WHERE cassetto_id = NEW.cassetto_id AND data >= NEW.data) THEN
        RAISE EXCEPTION 'Esiste già un conteggio di "%" in data uguale o successiva al %', v_cassetto.nome, NEW.data
            USING ERRCODE = 'P0001';
    END IF;

    -- A inizio serata nel cassetto c'è quello che era rimasto l'ultima volta
    SELECT resta INTO v_inizio FROM serate
     WHERE cassetto_id = NEW.cassetto_id ORDER BY data DESC LIMIT 1;
    v_inizio := COALESCE(v_inizio, v_cassetto.contanti_iniziali);
    IF NEW.inizio <> v_inizio THEN
        RAISE EXCEPTION 'I contanti di inizio serata (%) non coincidono con quelli rimasti (%): ricarica la pagina',
            NEW.inizio, v_inizio USING ERRCODE = 'P0001';
    END IF;

    -- Quello che si porta via entra nel conto di versamento come incasso del bar
    IF NEW.movimento_id IS NOT NULL THEN
        SELECT * INTO v_movimento FROM movimenti WHERE id = NEW.movimento_id;
        SELECT nome INTO v_categoria FROM categorie WHERE id = v_movimento.categoria_id;
        IF v_movimento.conto_da IS NOT NULL
           OR v_movimento.conto_a IS DISTINCT FROM v_cassetto.conto_versamento_id
           OR v_movimento.importo <> NEW.versato
           OR v_movimento.data <> NEW.data
           OR v_movimento.storno_di IS NOT NULL
           OR v_categoria IS DISTINCT FROM 'Incasso bar'
        THEN
            RAISE EXCEPTION 'Il versamento della serata non corrisponde alla sua entrata (movimento %)', NEW.movimento_id
                USING ERRCODE = 'P0001';
        END IF;
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_serate_controlli
    BEFORE INSERT OR UPDATE OR DELETE ON serate
    FOR EACH ROW EXECUTE FUNCTION fn_serate_controlli();

-- ---------------------------------------------------------------------
--  PERMESSI DELL'UTENTE APPLICATIVO
-- ---------------------------------------------------------------------

REVOKE DELETE ON cassetti FROM ${app_user};
REVOKE DELETE, UPDATE ON serate FROM ${app_user};
GRANT UPDATE (note) ON serate TO ${app_user};

-- ---------------------------------------------------------------------
--  IL PUNTO INCONTRO: contanti iniziali e data li imposta il tesoriere
--  dall'app (0 e la data della migrazione finché non li imposta)
-- ---------------------------------------------------------------------

INSERT INTO cassetti (codice, nome, data_inizio, conto_versamento_id, permesso)
SELECT 'PUNTO_INCONTRO', 'Punto incontro', current_date, id, 'PUNTO_INCONTRO'
  FROM conti WHERE codice = 'CASSA';
