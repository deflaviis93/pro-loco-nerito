-- =====================================================================
--  V6 - Niente conti dismessi, niente fondi vincolati
--
--  - I conti sono solo Cassa e Conto corrente: il vecchio conto Punto
--    incontro, dismesso in V5, si elimina e con lui la colonna attivo.
--    Per non cambiare i saldi della Cassa e del Conto corrente i giroconti
--    dal vecchio conto diventano entrate "Incasso bar", quelli verso il
--    vecchio conto spese "Fondo cassa punto incontro"; gli altri suoi
--    movimenti (e i loro storni) si eliminano.
--  - Gli eventi servono solo a sapere quanto si è incassato e speso per
--    ciascuno: niente più fondi vincolati portati avanti negli anni.
-- =====================================================================

-- ---------------------------------------------------------------------
--  IL VECCHIO CONTO PUNTO INCONTRO
-- ---------------------------------------------------------------------

-- I movimenti non si modificano né si cancellano: qui serve farlo una volta
ALTER TABLE movimenti DISABLE TRIGGER USER;

CREATE TEMPORARY TABLE conti_dismessi ON COMMIT DROP AS
    SELECT id FROM conti WHERE NOT attivo;

UPDATE movimenti
   SET conto_da = NULL,
       categoria_id = (SELECT id FROM categorie WHERE nome = 'Incasso bar' AND tipo = 'ENTRATA')
 WHERE conto_da IN (SELECT id FROM conti_dismessi)
   AND conto_a IS NOT NULL AND conto_a NOT IN (SELECT id FROM conti_dismessi);

UPDATE movimenti
   SET conto_a = NULL,
       categoria_id = (SELECT id FROM categorie WHERE nome = 'Fondo cassa punto incontro' AND tipo = 'USCITA')
 WHERE conto_a IN (SELECT id FROM conti_dismessi)
   AND conto_da IS NOT NULL AND conto_da NOT IN (SELECT id FROM conti_dismessi);

-- Quello che resta tocca solo conti dismessi (gli storni hanno gli stessi conti
-- dell'originale: si eliminano insieme, nella stessa istruzione)
DELETE FROM movimenti
 WHERE conto_da IN (SELECT id FROM conti_dismessi)
    OR conto_a  IN (SELECT id FROM conti_dismessi);

ALTER TABLE movimenti ENABLE TRIGGER USER;

DELETE FROM conti WHERE id IN (SELECT id FROM conti_dismessi);

-- ---------------------------------------------------------------------
--  CONTI: senza la colonna attivo
-- ---------------------------------------------------------------------

DROP VIEW v_saldi;

ALTER TABLE conti DROP COLUMN attivo;

CREATE VIEW v_saldi AS
SELECT c.id, c.codice, c.nome, c.tipo, fn_saldo_conto(c.id) AS saldo
FROM conti c;

-- Come in V5, senza il controllo sui conti attivi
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
            -- Data non anteriore al saldo iniziale
            FOR v_conto IN
                SELECT nome, data_saldo_iniziale FROM conti WHERE id IN (NEW.conto_da, NEW.conto_a)
            LOOP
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

-- ---------------------------------------------------------------------
--  EVENTI: senza fondi vincolati
-- ---------------------------------------------------------------------

ALTER TABLE eventi DROP COLUMN vincolato;
