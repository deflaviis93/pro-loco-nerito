package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MovimentiRepository {

    /**
     * Un movimento visto da un conto: importo positivo se entra nel conto, negativo se esce.
     * {@code diEntrata}: entrata (o storno di un'entrata); {@code contesto}: dove si colloca
     * (nei conti evento e voce, negli eventi voce e conto); {@code stornato}: è uno storno o è
     * stato stornato (si mostra barrato); {@code giustificativi}: quanti ne ha (non annullati);
     * {@code daCompletare}: spesa senza giustificativo e senza motivo.
     */
    public record RigaMovimento(long id, LocalDate data, BigDecimal importo, boolean giroconto,
                                boolean diEntrata, String categoria, String descrizione, String altroConto,
                                String contesto, boolean stornato, int giustificativi, boolean daCompletare) {

        /** Riga principale: per i giroconti l'altro conto, altrimenti la descrizione o la categoria. */
        public String titolo() {
            if (giroconto) {
                return (importo.signum() > 0 ? "Da " : "Verso ") + altroConto;
            }
            return descrizione != null ? descrizione : categoria;
        }

        /** Riga secondaria: quello che non è già nel titolo, più il contesto. */
        public String sottotitolo() {
            String primo = giroconto ? descrizione : (descrizione != null ? categoria : null);
            String secondo = contesto == null || contesto.isBlank() ? null : contesto;
            if (primo == null) {
                return secondo;
            }
            return secondo == null ? primo : primo + " · " + secondo;
        }

        public boolean entrata() {
            return !giroconto && diEntrata;
        }

        public boolean uscita() {
            return !giroconto && !diEntrata;
        }
    }

    private final JdbcClient jdbc;

    public MovimentiRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Colonne giustificativi e da_completare di RigaMovimento (alias m per movimenti). */
    static final String COLONNE_GIUSTIFICATIVI = """
            (SELECT count(*) FROM giustificativi g WHERE g.movimento_id = m.id AND g.annullato_il IS NULL)
                AS giustificativi,
            EXISTS (SELECT 1 FROM v_uscite_da_completare u WHERE u.id = m.id) AS da_completare
            """;

    /**
     * Un movimento con tutti i dati per la sua pagina. {@code contoDa}/{@code contoA}: nomi
     * (null se mancano); {@code stornato}: ha uno storno.
     */
    public record DettaglioMovimento(long id, LocalDate data, BigDecimal importo, Long contoDaId, String contoDa,
                                     Long contoAId, String contoA, String categoria, String evento, String voce,
                                     String descrizione, String motivoSenzaDocumento, Long stornoDi,
                                     boolean stornato, String registratoDa, OffsetDateTime registratoIl,
                                     boolean daCompletare) {

        public boolean giroconto() {
            return contoDaId != null && contoAId != null;
        }

        public boolean entrata() {
            return contoDaId == null;
        }

        public boolean spesa() {
            return contoAId == null;
        }

        public boolean storno() {
            return stornoDi != null;
        }

        /** Positivo se entrano soldi (entrata), negativo se escono (spesa); gli storni al contrario. */
        public BigDecimal importoConSegno() {
            return entrata() || giroconto() ? importo : importo.negate();
        }

        /** Il conto da cui si registra il movimento: quello di uscita, per le entrate quello di arrivo. */
        public long contoPrincipaleId() {
            return contoDaId != null ? contoDaId : contoAId;
        }

        /** Si possono allegare giustificativi: entrate e spese, non giroconti né storni. */
        public boolean ammetteGiustificativi() {
            return !giroconto() && !storno();
        }

        public String titolo() {
            if (giroconto()) {
                return "Giroconto";
            }
            return descrizione != null ? descrizione : categoria;
        }
    }

    public Optional<DettaglioMovimento> dettaglio(long id) {
        return jdbc.sql("""
                SELECT m.id, m.data, m.importo, m.conto_da AS conto_da_id, cd.nome AS conto_da,
                       m.conto_a AS conto_a_id, ca.nome AS conto_a, cat.nome AS categoria,
                       ev.nome AS evento, vo.nome AS voce, m.descrizione, m.motivo_senza_documento,
                       m.storno_di, EXISTS (SELECT 1 FROM movimenti s WHERE s.storno_di = m.id) AS stornato,
                       btrim(u.nome || ' ' || u.cognome) AS registrato_da, m.registrato_il,
                       EXISTS (SELECT 1 FROM v_uscite_da_completare d WHERE d.id = m.id) AS da_completare
                FROM movimenti m
                JOIN utenti u ON u.id = m.registrato_da
                LEFT JOIN conti cd ON cd.id = m.conto_da
                LEFT JOIN conti ca ON ca.id = m.conto_a
                LEFT JOIN categorie cat ON cat.id = m.categoria_id
                LEFT JOIN eventi ev ON ev.id = m.evento_id
                LEFT JOIN voci_evento vo ON vo.id = m.voce_id
                WHERE m.id = :id
                """)
                .param("id", id)
                .query(DettaglioMovimento.class)
                .optional();
    }

    /** Motivo per cui una spesa non ha giustificativo (null lo toglie). */
    public void impostaMotivoSenzaDocumento(long id, String motivo) {
        jdbc.sql("UPDATE movimenti SET motivo_senza_documento = :motivo WHERE id = :id")
                .param("motivo", motivo).param("id", id).update();
    }

    /** Le spese del conto ancora senza giustificativo e senza motivo, dalla più recente. */
    public List<RigaMovimento> daCompletare(long contoId) {
        return jdbc.sql("""
                SELECT m.id, m.data, -m.importo AS importo, false AS giroconto, false AS di_entrata,
                       cat.nome AS categoria, m.descrizione, NULL AS altro_conto,
                       concat_ws(' · ', ev.nome, vo.nome) AS contesto, false AS stornato,
                       0 AS giustificativi, true AS da_completare
                FROM v_uscite_da_completare m
                LEFT JOIN categorie cat ON cat.id = m.categoria_id
                LEFT JOIN eventi ev ON ev.id = m.evento_id
                LEFT JOIN voci_evento vo ON vo.id = m.voce_id
                WHERE m.conto_da = :conto
                ORDER BY m.data DESC, m.id DESC
                """)
                .param("conto", contoId)
                .query(RigaMovimento.class)
                .list();
    }

    public int quantiDaCompletare(long contoId) {
        return jdbc.sql("SELECT count(*) FROM v_uscite_da_completare WHERE conto_da = :conto")
                .param("conto", contoId).query(Integer.class).single();
    }

    /**
     * Entrata (contoDa null), uscita (contoA null) o giroconto; restituisce l'id. Un client_uuid
     * già usato (doppio invio dello stesso form) non registra nulla: restituisce vuoto.
     */
    public Optional<Long> inserisci(UUID clientUuid, LocalDate data, BigDecimal importo, Long contoDa, Long contoA,
                             Long categoriaId, Long eventoId, Long voceId, String descrizione, long utenteId) {
        return jdbc.sql("""
                INSERT INTO movimenti (client_uuid, data, importo, conto_da, conto_a, categoria_id, evento_id,
                                       voce_id, descrizione, registrato_da)
                VALUES (:uuid, :data, :importo, :contoDa, :contoA, :categoria, :evento, :voce, :descrizione, :utente)
                ON CONFLICT (client_uuid) DO NOTHING
                RETURNING id
                """)
                .param("uuid", clientUuid != null ? clientUuid : UUID.randomUUID())
                .param("data", data)
                .param("importo", importo)
                .param("contoDa", contoDa)
                .param("contoA", contoA)
                .param("categoria", categoriaId)
                .param("evento", eventoId)
                .param("voce", voceId)
                .param("descrizione", descrizione)
                .param("utente", utenteId)
                .query(Long.class)
                .optional();
    }

    /** I movimenti di un conto con data tra da e a (inclusi), in ordine di registrazione. */
    public List<RigaMovimento> traDate(long contoId, LocalDate da, LocalDate a) {
        return jdbc.sql("""
                SELECT m.id, m.data,
                       CASE WHEN m.conto_a = :conto THEN m.importo ELSE -m.importo END AS importo,
                       (m.conto_da IS NOT NULL AND m.conto_a IS NOT NULL) AS giroconto,
                       m.conto_da IS NULL AS di_entrata,
                       cat.nome AS categoria, m.descrizione,
                       altro.nome AS altro_conto,
                       concat_ws(' · ', ev.nome, vo.nome) AS contesto,
                       m.storno_di IS NOT NULL OR EXISTS (SELECT 1 FROM movimenti s WHERE s.storno_di = m.id) AS stornato,
                """ + COLONNE_GIUSTIFICATIVI + """
                FROM movimenti m
                LEFT JOIN categorie cat ON cat.id = m.categoria_id
                LEFT JOIN conti altro ON altro.id = CASE WHEN m.conto_a = :conto THEN m.conto_da ELSE m.conto_a END
                LEFT JOIN eventi ev ON ev.id = m.evento_id
                LEFT JOIN voci_evento vo ON vo.id = m.voce_id
                WHERE (m.conto_da = :conto OR m.conto_a = :conto)
                  AND m.data BETWEEN :da AND :a
                ORDER BY m.data, m.id
                """)
                .param("conto", contoId)
                .param("da", da)
                .param("a", a)
                .query(RigaMovimento.class)
                .list();
    }

    /**
     * Gli ultimi movimenti dei conti dati, dal più recente. Ognuno è visto dal conto da cui si
     * registra (quello di uscita, per le entrate quello di arrivo); un giroconto in arrivo da un
     * conto non tra quelli dati è visto dal conto di arrivo. Il contesto comincia col conto.
     */
    public List<RigaMovimento> ultimi(List<Long> conti, int quanti) {
        if (conti.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT m.id, m.data,
                       CASE WHEN m.conto_da IN (:conti) THEN -m.importo ELSE m.importo END AS importo,
                       (m.conto_da IS NOT NULL AND m.conto_a IS NOT NULL) AS giroconto,
                       m.conto_da IS NULL AS di_entrata,
                       cat.nome AS categoria, m.descrizione,
                       altro.nome AS altro_conto,
                       concat_ws(' · ', questo.nome, ev.nome, vo.nome) AS contesto,
                       m.storno_di IS NOT NULL OR EXISTS (SELECT 1 FROM movimenti s WHERE s.storno_di = m.id) AS stornato,
                """ + COLONNE_GIUSTIFICATIVI + """
                FROM movimenti m
                JOIN conti questo ON questo.id = CASE WHEN m.conto_da IN (:conti) THEN m.conto_da ELSE m.conto_a END
                LEFT JOIN conti altro ON altro.id = CASE WHEN m.conto_da IN (:conti) THEN m.conto_a ELSE m.conto_da END
                LEFT JOIN categorie cat ON cat.id = m.categoria_id
                LEFT JOIN eventi ev ON ev.id = m.evento_id
                LEFT JOIN voci_evento vo ON vo.id = m.voce_id
                WHERE m.conto_da IN (:conti) OR m.conto_a IN (:conti)
                ORDER BY m.data DESC, m.id DESC
                LIMIT :quanti
                """)
                .param("conti", conti)
                .param("quanti", quanti)
                .query(RigaMovimento.class)
                .list();
    }

    /** Entrata senza evento; restituisce l'id (per esempio l'incasso del bar portato in cassa). */
    public long inserisciEntrata(LocalDate data, BigDecimal importo, long contoA, long categoriaId,
                                 String descrizione, long utenteId) {
        return jdbc.sql("""
                INSERT INTO movimenti (data, importo, conto_a, categoria_id, descrizione, registrato_da)
                VALUES (:data, :importo, :contoA, :categoria, :descrizione, :utente)
                RETURNING id
                """)
                .param("data", data)
                .param("importo", importo)
                .param("contoA", contoA)
                .param("categoria", categoriaId)
                .param("descrizione", descrizione)
                .param("utente", utenteId)
                .query(Long.class)
                .single();
    }

    /** Saldo del conto a fine giornata della data indicata. */
    public BigDecimal saldoAl(long contoId, LocalDate data) {
        return jdbc.sql("""
                SELECT c.saldo_iniziale
                     + COALESCE((SELECT sum(m.importo) FROM movimenti m WHERE m.conto_a  = c.id AND m.data <= :data), 0)
                     - COALESCE((SELECT sum(m.importo) FROM movimenti m WHERE m.conto_da = c.id AND m.data <= :data), 0)
                FROM conti c
                WHERE c.id = :conto
                """)
                .param("conto", contoId)
                .param("data", data)
                .query(BigDecimal.class)
                .single();
    }
}
