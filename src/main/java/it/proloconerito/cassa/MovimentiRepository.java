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
     * Un movimento visto da un insieme di conti: importo positivo se entra nell'insieme, negativo
     * se esce. {@code diEntrata}: entrata (o storno di un'entrata); {@code contesto}: dove si colloca
     * (nei conti conto, evento e voce, negli eventi voce e conto); {@code stornato}: è uno storno o è
     * stato stornato (si mostra barrato); {@code giustificativi}: quanti ne ha (non annullati);
     * {@code daCompletare}: spesa senza giustificativo e senza motivo; {@code interno}: giroconto tra
     * due conti dell'insieme (importo positivo, non cambia il saldo; {@code altroConto} = "Da → A").
     */
    public record RigaMovimento(long id, LocalDate data, BigDecimal importo, boolean giroconto,
                                boolean diEntrata, String categoria, String descrizione, String altroConto,
                                String contesto, boolean stornato, int giustificativi, boolean daCompletare,
                                boolean interno) {

        /** Riga principale: per i giroconti l'altro conto, altrimenti la descrizione o la categoria. */
        public String titolo() {
            if (interno) {
                return altroConto;
            }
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

        /** Quanto cambia il saldo dell'insieme di conti: nulla per i giroconti interni. */
        public BigDecimal effetto() {
            return interno ? BigDecimal.ZERO : importo;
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

    /** Le spese dei conti ancora senza giustificativo e senza motivo, dalla più recente; nel contesto il conto. */
    public List<RigaMovimento> daCompletare(List<Long> conti) {
        if (conti.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT m.id, m.data, -m.importo AS importo, false AS giroconto, false AS di_entrata,
                       cat.nome AS categoria, m.descrizione, NULL AS altro_conto,
                       concat_ws(' · ', c.nome, ev.nome, vo.nome) AS contesto, false AS stornato,
                       0 AS giustificativi, true AS da_completare, false AS interno
                FROM v_uscite_da_completare m
                JOIN conti c ON c.id = m.conto_da
                LEFT JOIN categorie cat ON cat.id = m.categoria_id
                LEFT JOIN eventi ev ON ev.id = m.evento_id
                LEFT JOIN voci_evento vo ON vo.id = m.voce_id
                WHERE m.conto_da IN (:conti)
                ORDER BY m.data DESC, m.id DESC
                """)
                .param("conti", conti)
                .query(RigaMovimento.class)
                .list();
    }

    public int quantiDaCompletare(List<Long> conti) {
        if (conti.isEmpty()) {
            return 0;
        }
        return jdbc.sql("SELECT count(*) FROM v_uscite_da_completare WHERE conto_da IN (:conti)")
                .param("conti", conti).query(Integer.class).single();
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

    /**
     * Righe dei movimenti visti da un insieme di conti (parametro :conti). Il conto si scrive nel
     * contesto delle entrate e delle spese solo se :conNome (quando l'insieme ha più conti).
     */
    private static final String RIGHE = """
            SELECT m.id, m.data,
                   CASE WHEN m.conto_a IN (:conti) THEN m.importo ELSE -m.importo END AS importo,
                   (m.conto_da IS NOT NULL AND m.conto_a IS NOT NULL) AS giroconto,
                   m.conto_da IS NULL AS di_entrata,
                   cat.nome AS categoria, m.descrizione,
                   CASE WHEN m.conto_a IN (:conti) AND m.conto_da IN (:conti) THEN cd.nome || ' → ' || ca.nome
                        WHEN m.conto_a IN (:conti) THEN cd.nome
                        ELSE ca.nome END AS altro_conto,
                   concat_ws(' · ',
                             CASE WHEN :conNome AND (m.conto_da IS NULL OR m.conto_a IS NULL)
                                  THEN COALESCE(ca.nome, cd.nome) END,
                             ev.nome, vo.nome) AS contesto,
                   m.storno_di IS NOT NULL OR EXISTS (SELECT 1 FROM movimenti s WHERE s.storno_di = m.id) AS stornato,
                   COALESCE(m.conto_a IN (:conti) AND m.conto_da IN (:conti), false) AS interno,
            """ + COLONNE_GIUSTIFICATIVI + """
            FROM movimenti m
            LEFT JOIN conti cd ON cd.id = m.conto_da
            LEFT JOIN conti ca ON ca.id = m.conto_a
            LEFT JOIN categorie cat ON cat.id = m.categoria_id
            LEFT JOIN eventi ev ON ev.id = m.evento_id
            LEFT JOIN voci_evento vo ON vo.id = m.voce_id
            WHERE (m.conto_da IN (:conti) OR m.conto_a IN (:conti))
            """;

    /** I movimenti dei conti con data tra da e a (inclusi), in ordine di registrazione. */
    public List<RigaMovimento> traDate(List<Long> conti, LocalDate da, LocalDate a) {
        if (conti.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(RIGHE + """
                  AND m.data BETWEEN :da AND :a
                ORDER BY m.data, m.id
                """)
                .param("conti", conti)
                .param("conNome", conti.size() > 1)
                .param("da", da)
                .param("a", a)
                .query(RigaMovimento.class)
                .list();
    }

    /**
     * Gli ultimi movimenti dei conti dati, dal più recente: un giroconto tra due di questi conti
     * compare una volta sola ("Cassa → Banca").
     */
    public List<RigaMovimento> ultimi(List<Long> conti, int quanti) {
        if (conti.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(RIGHE + """
                ORDER BY m.data DESC, m.id DESC
                LIMIT :quanti
                """)
                .param("conti", conti)
                .param("conNome", conti.size() > 1)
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

    /** Saldo complessivo dei conti a fine giornata della data indicata. */
    public BigDecimal saldoAl(List<Long> conti, LocalDate data) {
        if (conti.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return jdbc.sql("""
                SELECT COALESCE(sum(c.saldo_iniziale
                     + COALESCE((SELECT sum(m.importo) FROM movimenti m WHERE m.conto_a  = c.id AND m.data <= :data), 0)
                     - COALESCE((SELECT sum(m.importo) FROM movimenti m WHERE m.conto_da = c.id AND m.data <= :data), 0)), 0)
                FROM conti c
                WHERE c.id IN (:conti)
                """)
                .param("conti", conti)
                .param("data", data)
                .query(BigDecimal.class)
                .single();
    }
}
