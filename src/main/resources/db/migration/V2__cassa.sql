-- =====================================================================
--  V2 - Cassa: conti, categorie, movimenti e chiusure serali
--
--  Regole principali (controllate qui nel database, non solo in Java):
--  - i movimenti non si cancellano e non si modificano: si stornano.
--    Lo storno è la copia del movimento con l'importo di segno opposto,
--    così saldi e totali per categoria tornano senza casi particolari;
--  - la categoria è coerente con il tipo di movimento (entrata/uscita);
--  - una chiusura al giorno per conto, in ordine di data, e il saldo di
--    inizio serata deve coincidere con quello risultante dalle registrazioni;
--  - dopo una chiusura nel conto restano esattamente contato - versato.
--
--  Placeholder Flyway: ${app_user} = utente Postgres dell'applicazione
-- =====================================================================

-- ---------------------------------------------------------------------
--  CONTI: dove si trovano fisicamente i soldi
-- ---------------------------------------------------------------------

CREATE TABLE conti (
    id                   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome                 text          NOT NULL UNIQUE,
    tipo                 text          NOT NULL CHECK (tipo IN ('CONTANTI', 'BANCA')),
    saldo_iniziale       numeric(12,2) NOT NULL DEFAULT 0,
    data_saldo_iniziale  date          NOT NULL,
    -- Solo per i conti che si chiudono a fine serata (es. punto incontro):
    -- fondo da lasciare in cassa (proposta) e conto dove si versa il resto
    fondo_cassa          numeric(12,2) CHECK (fondo_cassa >= 0),
    conto_versamento_id  bigint        REFERENCES conti(id),
    attivo               boolean       NOT NULL DEFAULT true,

    CONSTRAINT ck_conti_chiusura
        CHECK ((fondo_cassa IS NULL) = (conto_versamento_id IS NULL)),
    CONSTRAINT ck_conti_chiusura_contanti
        CHECK (fondo_cassa IS NULL OR tipo = 'CONTANTI'),
    CONSTRAINT ck_conti_versamento_diverso
        CHECK (conto_versamento_id IS DISTINCT FROM id)
);

-- ---------------------------------------------------------------------
--  CATEGORIE: di che tipo è l'entrata o l'uscita
-- ---------------------------------------------------------------------

CREATE TABLE categorie (
    id      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome    text    NOT NULL UNIQUE,
    tipo    text    NOT NULL CHECK (tipo IN ('ENTRATA', 'USCITA')),
    attiva  boolean NOT NULL DEFAULT true
);

-- ---------------------------------------------------------------------
--  CHIUSURE SERALI
--    incasso - differenza = contato - saldo_inizio + spese
--    (differenza > 0 solo se nel cassetto c'è meno del previsto: ammanco)
-- ---------------------------------------------------------------------

CREATE TABLE chiusure_cassa (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    client_uuid    uuid          NOT NULL UNIQUE,   -- dal telefono: un doppio invio non la duplica
    conto_id       bigint        NOT NULL REFERENCES conti(id),
    data           date          NOT NULL,          -- data della serata (dopo mezzanotte resta il giorno prima)
    saldo_inizio   numeric(12,2) NOT NULL,          -- saldo del conto secondo le registrazioni
    banconote      numeric(12,2) NOT NULL CHECK (banconote >= 0),
    monete         numeric(12,2) NOT NULL CHECK (monete >= 0),
    contato        numeric(12,2) GENERATED ALWAYS AS (banconote + monete) STORED,
    spese          numeric(12,2) NOT NULL DEFAULT 0 CHECK (spese >= 0),
    incasso        numeric(12,2) NOT NULL CHECK (incasso >= 0),
    differenza     numeric(12,2) NOT NULL DEFAULT 0 CHECK (differenza >= 0),
    versato        numeric(12,2) NOT NULL DEFAULT 0 CHECK (versato >= 0),
    note           text,
    registrato_da  bigint        NOT NULL REFERENCES utenti(id),
    registrato_il  timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT uq_chiusure_conto_data UNIQUE (conto_id, data),
    CONSTRAINT ck_chiusure_conti_tornano
        CHECK (incasso - differenza = banconote + monete - saldo_inizio + spese),
    CONSTRAINT ck_chiusure_incasso_o_differenza
        CHECK (incasso = 0 OR differenza = 0),
    CONSTRAINT ck_chiusure_versato
        CHECK (versato <= banconote + monete)
);

-- ---------------------------------------------------------------------
--  MOVIMENTI
--    entrata    : conto_da NULL,           conto_a valorizzato, categoria ENTRATA
--    uscita     : conto_da valorizzato,    conto_a NULL,        categoria USCITA
--    giroconto  : entrambi valorizzati,                         categoria NULL
--    storno     : copia del movimento originale con importo negativo
-- ---------------------------------------------------------------------

CREATE TABLE movimenti (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    client_uuid    uuid          NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    data           date          NOT NULL,
    importo        numeric(12,2) NOT NULL,
    conto_da       bigint        REFERENCES conti(id),
    conto_a        bigint        REFERENCES conti(id),
    categoria_id   bigint        REFERENCES categorie(id),
    descrizione    text,
    storno_di      bigint        UNIQUE REFERENCES movimenti(id),
    chiusura_id    bigint        REFERENCES chiusure_cassa(id),
    registrato_da  bigint        NOT NULL REFERENCES utenti(id),
    registrato_il  timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT ck_mov_almeno_un_conto
        CHECK (conto_da IS NOT NULL OR conto_a IS NOT NULL),
    CONSTRAINT ck_mov_conti_diversi
        CHECK (conto_da IS DISTINCT FROM conto_a),
    CONSTRAINT ck_mov_categoria
        CHECK ((conto_da IS NOT NULL AND conto_a IS NOT NULL) = (categoria_id IS NULL)),
    -- Importi negativi solo per gli storni
    CONSTRAINT ck_mov_segno
        CHECK ((importo > 0 AND storno_di IS NULL) OR (importo < 0 AND storno_di IS NOT NULL))
);

CREATE INDEX ix_movimenti_data      ON movimenti(data);
CREATE INDEX ix_movimenti_conto_da  ON movimenti(conto_da);
CREATE INDEX ix_movimenti_conto_a   ON movimenti(conto_a);
CREATE INDEX ix_movimenti_categoria ON movimenti(categoria_id);
CREATE INDEX ix_movimenti_chiusura  ON movimenti(chiusura_id);

-- ---------------------------------------------------------------------
--  SALDI
-- ---------------------------------------------------------------------

-- Saldo attuale di un conto (gli storni, negativi, si sommano da soli)
CREATE FUNCTION fn_saldo_conto(p_conto bigint) RETURNS numeric
LANGUAGE sql STABLE AS $$
    SELECT c.saldo_iniziale
         + COALESCE((SELECT sum(m.importo) FROM movimenti m WHERE m.conto_a  = c.id), 0)
         - COALESCE((SELECT sum(m.importo) FROM movimenti m WHERE m.conto_da = c.id), 0)
    FROM conti c
    WHERE c.id = p_conto
$$;

CREATE VIEW v_saldi AS
SELECT c.id, c.nome, c.tipo, c.attivo, c.fondo_cassa, fn_saldo_conto(c.id) AS saldo
FROM conti c;

-- ---------------------------------------------------------------------
--  CONTROLLI SUI CONTI E SULLE CATEGORIE
-- ---------------------------------------------------------------------

-- Saldo iniziale, data e tipo non si cambiano più dopo la prima registrazione
CREATE FUNCTION fn_conti_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.saldo_iniziale, NEW.data_saldo_iniziale, NEW.tipo)
       IS DISTINCT FROM (OLD.saldo_iniziale, OLD.data_saldo_iniziale, OLD.tipo)
       AND (EXISTS (SELECT 1 FROM movimenti WHERE conto_da = OLD.id OR conto_a = OLD.id)
            OR EXISTS (SELECT 1 FROM chiusure_cassa WHERE conto_id = OLD.id))
    THEN
        RAISE EXCEPTION 'Il conto "%" ha già delle registrazioni: saldo iniziale, data e tipo non si cambiano', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_conti_controlli
    BEFORE UPDATE ON conti
    FOR EACH ROW EXECUTE FUNCTION fn_conti_controlli();

-- Il tipo di una categoria già usata non si cambia
CREATE FUNCTION fn_categorie_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.tipo IS DISTINCT FROM OLD.tipo
       AND EXISTS (SELECT 1 FROM movimenti WHERE categoria_id = OLD.id)
    THEN
        RAISE EXCEPTION 'La categoria "%" è già usata: il tipo non si cambia', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_categorie_controlli
    BEFORE UPDATE ON categorie
    FOR EACH ROW EXECUTE FUNCTION fn_categorie_controlli();

-- ---------------------------------------------------------------------
--  CONTROLLI SUI MOVIMENTI
--    valgono per tutti, anche per il proprietario dello schema
-- ---------------------------------------------------------------------

CREATE FUNCTION fn_movimenti_controlli() RETURNS trigger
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
        -- Si possono correggere solo descrizione e categoria
        IF (NEW.id, NEW.client_uuid, NEW.data, NEW.importo, NEW.conto_da, NEW.conto_a,
            NEW.storno_di, NEW.chiusura_id, NEW.registrato_da, NEW.registrato_il)
           IS DISTINCT FROM
           (OLD.id, OLD.client_uuid, OLD.data, OLD.importo, OLD.conto_da, OLD.conto_a,
            OLD.storno_di, OLD.chiusura_id, OLD.registrato_da, OLD.registrato_il)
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

CREATE TRIGGER trg_movimenti_controlli
    BEFORE INSERT OR UPDATE OR DELETE ON movimenti
    FOR EACH ROW EXECUTE FUNCTION fn_movimenti_controlli();

-- ---------------------------------------------------------------------
--  CONTROLLI SULLE CHIUSURE
-- ---------------------------------------------------------------------

CREATE FUNCTION fn_chiusure_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_conto  conti%ROWTYPE;
    v_saldo  numeric;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Le chiusure non si cancellano (chiusura %)', OLD.id USING ERRCODE = 'P0001';
    END IF;

    IF TG_OP = 'UPDATE' THEN
        -- Si può solo aggiungere o correggere la nota
        IF ROW(NEW.id, NEW.client_uuid, NEW.conto_id, NEW.data, NEW.saldo_inizio, NEW.banconote,
               NEW.monete, NEW.spese, NEW.incasso, NEW.differenza, NEW.versato,
               NEW.registrato_da, NEW.registrato_il)
           IS DISTINCT FROM
           ROW(OLD.id, OLD.client_uuid, OLD.conto_id, OLD.data, OLD.saldo_inizio, OLD.banconote,
               OLD.monete, OLD.spese, OLD.incasso, OLD.differenza, OLD.versato,
               OLD.registrato_da, OLD.registrato_il)
        THEN
            RAISE EXCEPTION 'Di una chiusura si può modificare solo la nota (chiusura %)', OLD.id
                USING ERRCODE = 'P0001';
        END IF;
        RETURN NEW;
    END IF;

    -- INSERT: il lock sul conto mette in fila le chiusure dello stesso conto
    SELECT * INTO v_conto FROM conti WHERE id = NEW.conto_id FOR UPDATE;

    IF v_conto.fondo_cassa IS NULL OR NOT v_conto.attivo THEN
        RAISE EXCEPTION 'Il conto "%" non prevede la chiusura serale', v_conto.nome USING ERRCODE = 'P0001';
    END IF;
    IF NEW.data < v_conto.data_saldo_iniziale THEN
        RAISE EXCEPTION 'Data anteriore al saldo iniziale del conto "%"', v_conto.nome USING ERRCODE = 'P0001';
    END IF;
    IF EXISTS (SELECT 1 FROM chiusure_cassa WHERE conto_id = NEW.conto_id AND data >= NEW.data) THEN
        RAISE EXCEPTION 'Esiste già una chiusura di "%" in data uguale o successiva al %', v_conto.nome, NEW.data
            USING ERRCODE = 'P0001';
    END IF;

    v_saldo := fn_saldo_conto(NEW.conto_id);
    IF NEW.saldo_inizio <> v_saldo THEN
        RAISE EXCEPTION 'Il saldo di inizio serata (%) non coincide con quello registrato (%): ricarica la pagina',
            NEW.saldo_inizio, v_saldo USING ERRCODE = 'P0001';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_chiusure_controlli
    BEFORE INSERT OR UPDATE OR DELETE ON chiusure_cassa
    FOR EACH ROW EXECUTE FUNCTION fn_chiusure_controlli();

-- A fine transazione: i movimenti della chiusura tornano con i suoi numeri
-- e nel conto restano esattamente contato - versato
CREATE FUNCTION fn_chiusure_quadratura() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_entrate    numeric;
    v_uscite     numeric;
    v_giroconti  numeric;
    v_saldo      numeric;
BEGIN
    SELECT COALESCE(sum(importo) FILTER (WHERE conto_da IS NULL), 0),
           COALESCE(sum(importo) FILTER (WHERE conto_a  IS NULL), 0),
           COALESCE(sum(importo) FILTER (WHERE conto_da IS NOT NULL AND conto_a IS NOT NULL), 0)
      INTO v_entrate, v_uscite, v_giroconti
      FROM movimenti
     WHERE chiusura_id = NEW.id AND storno_di IS NULL;

    v_saldo := fn_saldo_conto(NEW.conto_id);

    IF v_entrate <> NEW.incasso
    OR v_uscite <> NEW.spese + NEW.differenza
    OR v_giroconti <> NEW.versato
    OR v_saldo <> NEW.contato - NEW.versato
    THEN
        RAISE EXCEPTION 'La chiusura % non quadra con i suoi movimenti', NEW.id USING ERRCODE = 'P0001';
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER trg_chiusure_quadratura
    AFTER INSERT ON chiusure_cassa
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION fn_chiusure_quadratura();

-- ---------------------------------------------------------------------
--  PERMESSI DELL'UTENTE APPLICATIVO (seconda linea di difesa)
--  V1 ha dato i permessi standard su tutte le tabelle future: qui si tolgono
-- ---------------------------------------------------------------------

REVOKE DELETE, UPDATE ON movimenti, chiusure_cassa FROM ${app_user};
GRANT UPDATE (descrizione, categoria_id) ON movimenti      TO ${app_user};
GRANT UPDATE (note)                      ON chiusure_cassa TO ${app_user};

-- ---------------------------------------------------------------------
--  DATI INIZIALI
--  Le categorie sono generiche. I conti NON sono qui: nomi, saldi iniziali
--  e fondo cassa li inserisce il tesoriere dall'app (repository pubblico).
-- ---------------------------------------------------------------------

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
    ('Differenze di cassa',         'USCITA'),
    ('Altre uscite',                'USCITA');
