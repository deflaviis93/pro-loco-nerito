-- =====================================================================
--  V11 - Saldi di partenza correggibili, con lo storico
--
--  Il saldo di partenza dei conti (saldo_iniziale + data_saldo_iniziale) e i
--  contanti di partenza del cassetto (contanti_iniziali + data_inizio) non
--  sono più bloccati dopo la prima registrazione: si possono correggere, con
--  un motivo, e ogni impostazione o correzione resta in correzioni_partenza.
--
--  L'app non li cambia con un UPDATE (niente permesso sulle colonne): passa
--  dalle funzioni fn_imposta_partenza_conto e fn_imposta_partenza_cassetto,
--  che scrivono anche lo storico. I saldi si ricalcolano da soli (sono
--  calcolati); nel cassetto cambia solo l'inizio (e l'incasso) della prima
--  serata, perché le altre partono da quello che è rimasto la sera prima.
--
--  Restano due regole: la data di partenza non può venire dopo la prima
--  registrazione (o serata), e dopo la prima registrazione il motivo è
--  obbligatorio.
--
--  Placeholder Flyway: ${app_user} = utente Postgres dell'applicazione
-- =====================================================================

CREATE TABLE correzioni_partenza (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    conto_id       bigint        REFERENCES conti(id),
    cassetto_id    bigint        REFERENCES cassetti(id),
    importo_prima  numeric(12,2) NOT NULL,
    importo_dopo   numeric(12,2) NOT NULL,
    data_prima     date          NOT NULL,
    data_dopo      date          NOT NULL,
    motivo         text          CONSTRAINT ck_correzioni_partenza_motivo
                                     CHECK (length(btrim(motivo)) BETWEEN 1 AND 300),
    registrato_da  bigint        NOT NULL REFERENCES utenti(id),
    registrato_il  timestamptz   NOT NULL DEFAULT now(),

    CONSTRAINT ck_correzioni_partenza_di_cosa CHECK (num_nonnulls(conto_id, cassetto_id) = 1)
);
CREATE INDEX ix_correzioni_partenza_conto ON correzioni_partenza (conto_id);
CREATE INDEX ix_correzioni_partenza_cassetto ON correzioni_partenza (cassetto_id);

-- ---------------------------------------------------------------------
--  CONTROLLI (valgono anche per chi aggiorna a mano)
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION fn_conti_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_prima date;
BEGIN
    IF (NEW.codice, NEW.permesso) IS DISTINCT FROM (OLD.codice, OLD.permesso) THEN
        RAISE EXCEPTION 'Codice e permesso del conto "%" non si cambiano', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
    IF NEW.tipo IS DISTINCT FROM OLD.tipo
       AND EXISTS (SELECT 1 FROM movimenti WHERE conto_da = OLD.id OR conto_a = OLD.id)
    THEN
        RAISE EXCEPTION 'Il conto "%" ha già delle registrazioni: il tipo non si cambia', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
    IF NEW.data_saldo_iniziale IS DISTINCT FROM OLD.data_saldo_iniziale THEN
        SELECT min(data) INTO v_prima FROM movimenti WHERE conto_da = OLD.id OR conto_a = OLD.id;
        IF NEW.data_saldo_iniziale > v_prima THEN
            RAISE EXCEPTION 'Il conto "%" ha registrazioni dal %: la data di partenza non può essere successiva',
                OLD.nome, to_char(v_prima, 'DD/MM/YYYY') USING ERRCODE = 'P0001';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION fn_cassetti_controlli() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_prima date;
BEGIN
    IF (NEW.codice, NEW.permesso, NEW.conto_versamento_id)
       IS DISTINCT FROM (OLD.codice, OLD.permesso, OLD.conto_versamento_id) THEN
        RAISE EXCEPTION 'Codice, permesso e conto di versamento di "%" non si cambiano', OLD.nome
            USING ERRCODE = 'P0001';
    END IF;
    IF NEW.data_inizio IS DISTINCT FROM OLD.data_inizio THEN
        SELECT min(data) INTO v_prima FROM serate WHERE cassetto_id = OLD.id;
        IF NEW.data_inizio > v_prima THEN
            RAISE EXCEPTION '"%" ha serate contate dal %: la data di partenza non può essere successiva',
                OLD.nome, to_char(v_prima, 'DD/MM/YYYY') USING ERRCODE = 'P0001';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION fn_serate_controlli() RETURNS trigger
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
        IF ROW(NEW.id, NEW.client_uuid, NEW.cassetto_id, NEW.data, NEW.banconote, NEW.monete,
               NEW.versato, NEW.movimento_id, NEW.registrato_da, NEW.registrato_il)
           IS DISTINCT FROM
           ROW(OLD.id, OLD.client_uuid, OLD.cassetto_id, OLD.data, OLD.banconote, OLD.monete,
               OLD.versato, OLD.movimento_id, OLD.registrato_da, OLD.registrato_il)
        THEN
            RAISE EXCEPTION 'Di una serata si può modificare solo la nota (serata %)', OLD.id
                USING ERRCODE = 'P0001';
        END IF;
        -- V11: l'inizio cambia solo nella prima serata, insieme ai contanti di partenza del cassetto
        -- (fn_imposta_partenza_cassetto); le serate dopo partono da quello che è rimasto e non cambiano
        IF NEW.inizio IS DISTINCT FROM OLD.inizio AND (
               EXISTS (SELECT 1 FROM serate s WHERE s.cassetto_id = OLD.cassetto_id AND s.data < OLD.data)
               OR NEW.inizio IS DISTINCT FROM (SELECT contanti_iniziali FROM cassetti WHERE id = OLD.cassetto_id))
        THEN
            RAISE EXCEPTION 'I contanti di inizio serata si correggono solo dai contanti di partenza del cassetto (serata %)',
                OLD.id USING ERRCODE = 'P0001';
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

-- ---------------------------------------------------------------------
--  IMPOSTARE O CORREGGERE (le uniche vie per l'app, con lo storico)
-- ---------------------------------------------------------------------

CREATE FUNCTION fn_imposta_partenza_conto(p_conto bigint, p_importo numeric, p_data date,
                                          p_motivo text, p_utente bigint) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
    v_conto  conti%ROWTYPE;
    v_motivo text := NULLIF(btrim(p_motivo), '');
BEGIN
    SELECT * INTO v_conto FROM conti WHERE id = p_conto FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Conto % inesistente', p_conto USING ERRCODE = 'P0001';
    END IF;
    IF (p_importo, p_data) IS NOT DISTINCT FROM (v_conto.saldo_iniziale, v_conto.data_saldo_iniziale) THEN
        RETURN;
    END IF;
    IF v_motivo IS NULL
       AND EXISTS (SELECT 1 FROM movimenti WHERE conto_da = p_conto OR conto_a = p_conto)
    THEN
        RAISE EXCEPTION 'Il conto "%" ha già delle registrazioni: scrivi il motivo della correzione', v_conto.nome
            USING ERRCODE = 'P0001';
    END IF;
    INSERT INTO correzioni_partenza (conto_id, importo_prima, importo_dopo, data_prima, data_dopo, motivo, registrato_da)
    VALUES (p_conto, v_conto.saldo_iniziale, p_importo, v_conto.data_saldo_iniziale, p_data, v_motivo, p_utente);
    UPDATE conti SET saldo_iniziale = p_importo, data_saldo_iniziale = p_data WHERE id = p_conto;
END;
$$;

CREATE FUNCTION fn_imposta_partenza_cassetto(p_cassetto bigint, p_importo numeric, p_data date,
                                             p_motivo text, p_utente bigint) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
    v_cassetto cassetti%ROWTYPE;
    v_prima    serate%ROWTYPE;
    v_motivo   text := NULLIF(btrim(p_motivo), '');
BEGIN
    SELECT * INTO v_cassetto FROM cassetti WHERE id = p_cassetto FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Cassetto % inesistente', p_cassetto USING ERRCODE = 'P0001';
    END IF;
    IF (p_importo, p_data) IS NOT DISTINCT FROM (v_cassetto.contanti_iniziali, v_cassetto.data_inizio) THEN
        RETURN;
    END IF;
    SELECT * INTO v_prima FROM serate WHERE cassetto_id = p_cassetto ORDER BY data LIMIT 1;
    IF v_motivo IS NULL AND v_prima.id IS NOT NULL THEN
        RAISE EXCEPTION '"%" ha già delle serate contate: scrivi il motivo della correzione', v_cassetto.nome
            USING ERRCODE = 'P0001';
    END IF;
    INSERT INTO correzioni_partenza (cassetto_id, importo_prima, importo_dopo, data_prima, data_dopo, motivo, registrato_da)
    VALUES (p_cassetto, v_cassetto.contanti_iniziali, p_importo, v_cassetto.data_inizio, p_data, v_motivo, p_utente);
    UPDATE cassetti SET contanti_iniziali = p_importo, data_inizio = p_data WHERE id = p_cassetto;
    -- La prima serata è partita da questi contanti: cambiano il suo inizio e il suo incasso
    IF v_prima.id IS NOT NULL THEN
        UPDATE serate SET inizio = p_importo WHERE id = v_prima.id;
    END IF;
END;
$$;

-- ---------------------------------------------------------------------
--  PERMESSI DELL'UTENTE APPLICATIVO
-- ---------------------------------------------------------------------

-- L'app cambia solo il nome: saldi e contanti di partenza passano dalle funzioni. Un permesso
-- UPDATE su una colonna serve comunque, perché i trigger dei movimenti e delle serate (che girano
-- come utente dell'app) bloccano la riga con SELECT ... FOR UPDATE.
REVOKE UPDATE ON conti, cassetti FROM ${app_user};
GRANT UPDATE (nome) ON conti, cassetti TO ${app_user};

-- Lo storico lo scrivono solo le funzioni
REVOKE INSERT, UPDATE, DELETE ON correzioni_partenza FROM ${app_user};
GRANT SELECT ON correzioni_partenza TO ${app_user};

REVOKE EXECUTE ON FUNCTION fn_imposta_partenza_conto(bigint, numeric, date, text, bigint) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION fn_imposta_partenza_cassetto(bigint, numeric, date, text, bigint) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION fn_imposta_partenza_conto(bigint, numeric, date, text, bigint) TO ${app_user};
GRANT EXECUTE ON FUNCTION fn_imposta_partenza_cassetto(bigint, numeric, date, text, bigint) TO ${app_user};
