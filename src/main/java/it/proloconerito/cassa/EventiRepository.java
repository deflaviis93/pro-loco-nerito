package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Eventi, voci e loro bilanci. Entrate e uscite sono i movimenti con l'evento
 * (i giroconti non ne hanno); gli storni, negativi, si sottraggono da soli.
 */
@Repository
public class EventiRepository {

    /** Totali di un evento (o di una voce): entrate e uscite positive. */
    public record Totali(BigDecimal entrate, BigDecimal uscite) {

        public static final Totali ZERO = new Totali(BigDecimal.ZERO, BigDecimal.ZERO);

        public BigDecimal saldo() {
            return entrate.subtract(uscite);
        }
    }

    /** Un evento con i totali di sempre. */
    public record EventoConTotali(Evento evento, Totali totali) {
    }

    /** Totali di una voce in un periodo; {@code voceId} null = movimenti senza voce. */
    public record TotaliVoce(Long voceId, String nome, BigDecimal entrate, BigDecimal uscite) {

        public BigDecimal risultato() {
            return entrate.subtract(uscite);
        }
    }

    private static final String SOMME = """
            COALESCE(sum(m.importo) FILTER (WHERE m.conto_da IS NULL), 0) AS entrate,
            COALESCE(sum(m.importo) FILTER (WHERE m.conto_a  IS NULL), 0) AS uscite
            """;

    private final JdbcClient jdbc;

    public EventiRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Evento> tutti() {
        return jdbc.sql("SELECT * FROM eventi ORDER BY attivo DESC, data_inizio DESC NULLS FIRST, nome")
                .query(Evento.class).list();
    }

    public List<Evento> attivi() {
        return jdbc.sql("SELECT * FROM eventi WHERE attivo ORDER BY nome").query(Evento.class).list();
    }

    public Optional<Evento> trova(long id) {
        return jdbc.sql("SELECT * FROM eventi WHERE id = :id").param("id", id).query(Evento.class).optional();
    }

    public long inserisci(EventoForm form) {
        return jdbc.sql("""
                INSERT INTO eventi (nome, vincolato, data_inizio, data_fine, note)
                VALUES (:nome, :vincolato, :inizio, :fine, :note)
                RETURNING id
                """)
                .param("nome", form.getNome())
                .param("vincolato", form.isVincolato())
                .param("inizio", form.getDataInizio())
                .param("fine", form.getDataFine())
                .param("note", form.getNote())
                .query(Long.class)
                .single();
    }

    public void aggiorna(long id, EventoForm form) {
        jdbc.sql("""
                UPDATE eventi
                   SET nome = :nome, vincolato = :vincolato, data_inizio = :inizio, data_fine = :fine,
                       note = :note, attivo = :attivo
                 WHERE id = :id
                """)
                .param("nome", form.getNome())
                .param("vincolato", form.isVincolato())
                .param("inizio", form.getDataInizio())
                .param("fine", form.getDataFine())
                .param("note", form.getNote())
                .param("attivo", form.isAttivo())
                .param("id", id)
                .update();
    }

    // ----- voci -----

    public List<VoceEvento> voci(long eventoId) {
        return jdbc.sql("SELECT * FROM voci_evento WHERE evento_id = :e ORDER BY attiva DESC, nome")
                .param("e", eventoId).query(VoceEvento.class).list();
    }

    /** Voci attive degli eventi attivi: per scegliere la destinazione di un movimento. */
    public List<VoceEvento> vociAttive() {
        return jdbc.sql("""
                SELECT v.* FROM voci_evento v JOIN eventi e ON e.id = v.evento_id
                WHERE v.attiva AND e.attivo ORDER BY v.nome
                """).query(VoceEvento.class).list();
    }

    public Optional<VoceEvento> voce(long id) {
        return jdbc.sql("SELECT * FROM voci_evento WHERE id = :id").param("id", id).query(VoceEvento.class).optional();
    }

    public void inserisciVoce(long eventoId, String nome) {
        jdbc.sql("INSERT INTO voci_evento (evento_id, nome) VALUES (:e, :nome)")
                .param("e", eventoId).param("nome", nome).update();
    }

    public void attivaVoce(long voceId, boolean attiva) {
        jdbc.sql("UPDATE voci_evento SET attiva = :a WHERE id = :id").param("a", attiva).param("id", voceId).update();
    }

    // ----- bilanci -----

    /** Tutti gli eventi con i totali di sempre. */
    public List<EventoConTotali> conTotali() {
        return tutti().stream().map(e -> new EventoConTotali(e, totali(e.id(), null))).toList();
    }

    /** Totali dell'evento fino alla data indicata compresa (null = fino a oggi e oltre). */
    public Totali totali(long eventoId, LocalDate finoAl) {
        return jdbc.sql("SELECT " + SOMME + " FROM movimenti m WHERE m.evento_id = :e"
                        + " AND (CAST(:fino AS date) IS NULL OR m.data <= :fino)")
                .param("e", eventoId)
                .param("fino", finoAl)
                .query(Totali.class)
                .single();
    }

    /** Totali per voce in un periodo, compresa la riga senza voce se ha movimenti. */
    public List<TotaliVoce> totaliPerVoce(long eventoId, LocalDate da, LocalDate a) {
        return jdbc.sql("""
                SELECT m.voce_id, v.nome,
                """ + SOMME + """
                FROM movimenti m
                LEFT JOIN voci_evento v ON v.id = m.voce_id
                WHERE m.evento_id = :e AND m.data BETWEEN :da AND :a
                GROUP BY m.voce_id, v.nome
                ORDER BY v.nome NULLS LAST
                """)
                .param("e", eventoId)
                .param("da", da)
                .param("a", a)
                .query(TotaliVoce.class)
                .list();
    }

    /** Data del primo movimento dell'evento. */
    public Optional<LocalDate> primoMovimento(long eventoId) {
        return jdbc.sql("SELECT min(data) FROM movimenti WHERE evento_id = :e")
                .param("e", eventoId).query(LocalDate.class).optional();
    }

    public Optional<LocalDate> ultimoMovimento(long eventoId) {
        return jdbc.sql("SELECT max(data) FROM movimenti WHERE evento_id = :e")
                .param("e", eventoId).query(LocalDate.class).optional();
    }

    /**
     * Movimenti dell'evento in un periodo, visti dall'evento: positivi le entrate,
     * negativi le uscite; nel contesto voce e conto.
     */
    public List<MovimentiRepository.RigaMovimento> movimenti(long eventoId, LocalDate da, LocalDate a) {
        return jdbc.sql("""
                SELECT m.id, m.data,
                       CASE WHEN m.conto_da IS NULL THEN m.importo ELSE -m.importo END AS importo,
                       false AS giroconto,
                       m.conto_da IS NULL AS di_entrata,
                       cat.nome AS categoria, m.descrizione,
                       NULL AS altro_conto,
                       concat_ws(' · ', v.nome, c.nome) AS contesto,
                       m.storno_di IS NOT NULL OR EXISTS (SELECT 1 FROM movimenti s WHERE s.storno_di = m.id) AS stornato
                FROM movimenti m
                JOIN conti c ON c.id = COALESCE(m.conto_a, m.conto_da)
                LEFT JOIN categorie cat ON cat.id = m.categoria_id
                LEFT JOIN voci_evento v ON v.id = m.voce_id
                WHERE m.evento_id = :e AND m.data BETWEEN :da AND :a
                ORDER BY m.data, m.id
                """)
                .param("e", eventoId)
                .param("da", da)
                .param("a", a)
                .query(MovimentiRepository.RigaMovimento.class)
                .list();
    }

    /** Soldi vincolati: la somma dei saldi positivi dei fondi vincolati attivi. */
    public BigDecimal vincolati() {
        return attivi().stream()
                .filter(Evento::vincolato)
                .map(e -> totali(e.id(), null).saldo().max(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
