-- =====================================================================
--  V3 - Conti fissi, permessi per conto, conteggio di chiusura
--
--  - I conti sono tre e ci sono sempre: Cassa (contanti del tesoriere),
--    Conto corrente (banca) e Punto incontro (contanti del bar). I fondi
--    per un evento non sono conti: sono soldi della Pro Loco destinati a
--    uno scopo, si seguiranno con gli eventi.
--  - Ogni conto ha il SUO permesso: chi lo ha registra entrate, spese e
--    giroconti in uscita da quel conto e ne cambia le impostazioni.
--    CASSA_LETTURA resta la consultazione di tutti i conti.
--  - La chiusura serale non è più una procedura a parte: è il conteggio
--    dei contanti del punto incontro. L'app confronta il contato con il
--    saldo registrato e scrive la differenza come incasso netto (o ammanco).
--    Nel punto incontro non si registrano entrate né spese: solo conteggi
--    e giroconti (lo spostamento dei soldi in cassa, o il rifornimento).
--
--  I conti creati prima di questa versione (solo nello staging, con dati
--  inventati) restano, disattivati e rinominati, perché i movimenti non
--  si cancellano.
--
--  Placeholder Flyway: ${app_user} = utente Postgres dell'applicazione
-- =====================================================================

-- ---------------------------------------------------------------------
--  PERMESSI: uno per conto al posto di CASSA_SCRITTURA e CASSA_SERALE
-- ---------------------------------------------------------------------

INSERT INTO permessi (codice, descrizione) VALUES
    ('CONTO_CASSA',          'Gestire la cassa contanti del tesoriere'),
    ('CONTO_BANCA',          'Gestire il conto corrente'),
    ('CONTO_PUNTO_INCONTRO', 'Gestire la cassa del punto incontro (spese, conteggio, versamenti)');

INSERT INTO ruoli_permessi (ruolo_codice, permesso_codice) VALUES
    ('TESORIERE',    'CONTO_CASSA'),
    ('TESORIERE',    'CONTO_BANCA'),
    ('TESORIERE',    'CONTO_PUNTO_INCONTRO'),
    ('CASSA_SERALE', 'CONTO_PUNTO_INCONTRO');

-- ruoli_permessi ha ON DELETE CASCADE
DELETE FROM permessi WHERE codice IN ('CASSA_SCRITTURA', 'CASSA_SERALE');

UPDATE ruoli SET descrizione = 'Cassa del punto incontro' WHERE codice = 'CASSA_SERALE';

-- ---------------------------------------------------------------------
--  CONTI
-- ---------------------------------------------------------------------

DROP VIEW v_saldi;

ALTER TABLE conti
    DROP CONSTRAINT ck_conti_chiusura,
    DROP CONSTRAINT ck_conti_versamento_diverso,
    DROP COLUMN conto_versamento_id,
    -- Identifica i tre conti fissi (NULL per quelli dismessi)
    ADD COLUMN codice   text UNIQUE CHECK (codice IN ('CASSA', 'BANCA', 'PUNTO_INCONTRO')),
    -- Permesso per gestire il conto
    ADD COLUMN permesso text REFERENCES permessi(codice);

-- Conti precedenti: si tengono, ma fuori uso
UPDATE conti
   SET nome = nome || ' (dismesso)',
       attivo = false,
       fondo_cassa = NULL,
       permesso = 'CONTO_CASSA';

ALTER TABLE conti
    ALTER COLUMN permesso SET NOT NULL,
    -- I conti fissi non si disattivano
    ADD CONSTRAINT ck_conti_fissi_attivi CHECK (codice IS NULL OR attivo),
    -- Il conto corrente è l'unico in banca
    ADD CONSTRAINT ck_conti_fissi_tipo
        CHECK (codice IS NULL OR (codice = 'BANCA') = (tipo = 'BANCA'));

-- Il fondo cassa (importo da lasciare nel cassetto) abilita il conteggio di
-- chiusura. Vale 0 finché il tesoriere non lo imposta dall'app.
INSERT INTO conti (codice, nome, tipo, permesso, saldo_iniziale, data_saldo_iniziale, fondo_cassa) VALUES
    ('CASSA',          'Cassa',          'CONTANTI', 'CONTO_CASSA',          0, current_date, NULL),
    ('BANCA',          'Conto corrente', 'BANCA',    'CONTO_BANCA',          0, current_date, NULL),
    ('PUNTO_INCONTRO', 'Punto incontro', 'CONTANTI', 'CONTO_PUNTO_INCONTRO', 0, current_date, 0);

-- L'app non cancella conti
REVOKE DELETE ON conti FROM ${app_user};

-- Codice e permesso di un conto non cambiano
CREATE OR REPLACE FUNCTION fn_conti_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.codice, NEW.permesso) IS DISTINCT FROM (OLD.codice, OLD.permesso) THEN
        RAISE EXCEPTION 'Codice e permesso del conto "%" non si cambiano', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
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

CREATE VIEW v_saldi AS
SELECT c.id, c.codice, c.nome, c.tipo, c.attivo, c.fondo_cassa, fn_saldo_conto(c.id) AS saldo
FROM conti c;

-- ---------------------------------------------------------------------
--  CONTEGGIO DI CHIUSURA (tabella chiusure_cassa)
--    incasso - differenza = contato - saldo registrato prima del conteggio
--    dopo il conteggio il saldo del conto è esattamente il contato
-- ---------------------------------------------------------------------

ALTER TABLE chiusure_cassa
    DROP CONSTRAINT ck_chiusure_conti_tornano,
    DROP CONSTRAINT ck_chiusure_versato,
    DROP COLUMN spese,
    DROP COLUMN versato;

ALTER TABLE chiusure_cassa RENAME COLUMN saldo_inizio TO saldo_registrato;

-- Le chiusure già salvate (staging) avevano anche spese e versamento:
-- NOT VALID = il vincolo si controlla solo sulle righe nuove
ALTER TABLE chiusure_cassa
    ADD CONSTRAINT ck_chiusure_conti_tornano
        CHECK (incasso - differenza = banconote + monete - saldo_registrato) NOT VALID,
    -- Le banconote in euro valgono tutte multipli di 5
    ADD CONSTRAINT ck_chiusure_banconote_multiplo_5
        CHECK (banconote % 5 = 0) NOT VALID;

CREATE OR REPLACE FUNCTION fn_chiusure_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_conto  conti%ROWTYPE;
    v_saldo  numeric;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'I conteggi di chiusura non si cancellano (chiusura %)', OLD.id USING ERRCODE = 'P0001';
    END IF;

    IF TG_OP = 'UPDATE' THEN
        -- Si può solo aggiungere o correggere la nota
        IF ROW(NEW.id, NEW.client_uuid, NEW.conto_id, NEW.data, NEW.saldo_registrato, NEW.banconote,
               NEW.monete, NEW.incasso, NEW.differenza, NEW.registrato_da, NEW.registrato_il)
           IS DISTINCT FROM
           ROW(OLD.id, OLD.client_uuid, OLD.conto_id, OLD.data, OLD.saldo_registrato, OLD.banconote,
               OLD.monete, OLD.incasso, OLD.differenza, OLD.registrato_da, OLD.registrato_il)
        THEN
            RAISE EXCEPTION 'Di un conteggio di chiusura si può modificare solo la nota (chiusura %)', OLD.id
                USING ERRCODE = 'P0001';
        END IF;
        RETURN NEW;
    END IF;

    -- INSERT: il lock sul conto mette in fila i conteggi dello stesso conto
    SELECT * INTO v_conto FROM conti WHERE id = NEW.conto_id FOR UPDATE;

    IF v_conto.fondo_cassa IS NULL OR NOT v_conto.attivo THEN
        RAISE EXCEPTION 'Il conto "%" non prevede il conteggio di chiusura', v_conto.nome USING ERRCODE = 'P0001';
    END IF;
    IF NEW.data < v_conto.data_saldo_iniziale THEN
        RAISE EXCEPTION 'Data anteriore al saldo iniziale del conto "%"', v_conto.nome USING ERRCODE = 'P0001';
    END IF;
    IF EXISTS (SELECT 1 FROM chiusure_cassa WHERE conto_id = NEW.conto_id AND data >= NEW.data) THEN
        RAISE EXCEPTION 'Esiste già un conteggio di "%" in data uguale o successiva al %', v_conto.nome, NEW.data
            USING ERRCODE = 'P0001';
    END IF;

    v_saldo := fn_saldo_conto(NEW.conto_id);
    IF NEW.saldo_registrato <> v_saldo THEN
        RAISE EXCEPTION 'Il saldo registrato (%) è cambiato nel frattempo (%): ricarica la pagina',
            NEW.saldo_registrato, v_saldo USING ERRCODE = 'P0001';
    END IF;

    RETURN NEW;
END;
$$;

-- Nei conti con conteggio (fondo cassa) entrate e uscite le scrive solo il
-- conteggio: a mano si registrano soltanto giroconti (e gli storni)
CREATE FUNCTION fn_movimenti_conti_con_conteggio() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_nome text;
BEGIN
    IF NEW.categoria_id IS NOT NULL AND NEW.chiusura_id IS NULL AND NEW.storno_di IS NULL THEN
        SELECT nome INTO v_nome FROM conti
         WHERE id = COALESCE(NEW.conto_da, NEW.conto_a) AND fondo_cassa IS NOT NULL;
        IF FOUND THEN
            RAISE EXCEPTION 'Nel conto "%" entrate e uscite risultano dal conteggio di chiusura: si registrano solo giroconti', v_nome
                USING ERRCODE = 'P0001';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_movimenti_conti_con_conteggio
    BEFORE INSERT ON movimenti
    FOR EACH ROW EXECUTE FUNCTION fn_movimenti_conti_con_conteggio();

-- A fine transazione: il movimento del conteggio torna con i suoi numeri
-- e nel conto restano esattamente i contanti contati
CREATE OR REPLACE FUNCTION fn_chiusure_quadratura() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_entrate    numeric;
    v_uscite     numeric;
    v_giroconti  numeric;
BEGIN
    SELECT COALESCE(sum(importo) FILTER (WHERE conto_da IS NULL), 0),
           COALESCE(sum(importo) FILTER (WHERE conto_a  IS NULL), 0),
           COALESCE(sum(importo) FILTER (WHERE conto_da IS NOT NULL AND conto_a IS NOT NULL), 0)
      INTO v_entrate, v_uscite, v_giroconti
      FROM movimenti
     WHERE chiusura_id = NEW.id AND storno_di IS NULL;

    IF v_entrate <> NEW.incasso
    OR v_uscite <> NEW.differenza
    OR v_giroconti <> 0
    OR fn_saldo_conto(NEW.conto_id) <> NEW.contato
    THEN
        RAISE EXCEPTION 'Il conteggio % non quadra con i suoi movimenti', NEW.id USING ERRCODE = 'P0001';
    END IF;
    RETURN NULL;
END;
$$;
