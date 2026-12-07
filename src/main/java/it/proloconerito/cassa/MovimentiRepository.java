package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MovimentiRepository {

    /**
     * Un movimento visto da un conto: importo positivo se entra nel conto, negativo se esce.
     * {@code diEntrata}: entrata (o storno di un'entrata); {@code contesto}: dove si colloca
     * (nei conti evento e voce, negli eventi voce e conto); {@code stornato}: è uno storno o è
     * stato stornato (si mostra barrato).
     */
    public record RigaMovimento(long id, LocalDate data, BigDecimal importo, boolean giroconto,
                                boolean diEntrata, String categoria, String descrizione, String altroConto,
                                String contesto, boolean stornato) {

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

    /**
     * Entrata (contoDa null), uscita (contoA null) o giroconto. Un client_uuid già
     * usato (doppio invio dello stesso form) non registra nulla: restituisce false.
     */
    public boolean inserisci(UUID clientUuid, LocalDate data, BigDecimal importo, Long contoDa, Long contoA,
                             Long categoriaId, Long eventoId, Long voceId, String descrizione, long utenteId) {
        return jdbc.sql("""
                INSERT INTO movimenti (client_uuid, data, importo, conto_da, conto_a, categoria_id, evento_id,
                                       voce_id, descrizione, registrato_da)
                VALUES (:uuid, :data, :importo, :contoDa, :contoA, :categoria, :evento, :voce, :descrizione, :utente)
                ON CONFLICT (client_uuid) DO NOTHING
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
                .update() == 1;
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
                       m.storno_di IS NOT NULL OR EXISTS (SELECT 1 FROM movimenti s WHERE s.storno_di = m.id) AS stornato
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
