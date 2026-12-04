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
public class ChiusureRepository {

    /** Una chiusura salvata, per la pagina di esito. */
    public record Chiusura(long id, long contoId, String conto, LocalDate data, BigDecimal saldoInizio,
                           BigDecimal banconote, BigDecimal monete, BigDecimal contato, BigDecimal spese,
                           BigDecimal incasso, BigDecimal differenza, BigDecimal versato, String note,
                           String registratoDa, OffsetDateTime registratoIl) {

        public BigDecimal rimaneInCassa() {
            return contato.subtract(versato);
        }
    }

    /** Un movimento generato dalla chiusura. */
    public record Movimento(BigDecimal importo, Long contoDa, Long contoA, String categoria,
                            String descrizione, String contoVersamento) {
    }

    private final JdbcClient jdbc;

    public ChiusureRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<LocalDate> ultimaData(long contoId) {
        return jdbc.sql("SELECT max(data) FROM chiusure_cassa WHERE conto_id = :conto")
                .param("conto", contoId)
                .query(LocalDate.class)
                .optional();
    }

    public Optional<Long> idPerClientUuid(UUID clientUuid) {
        return jdbc.sql("SELECT id FROM chiusure_cassa WHERE client_uuid = :uuid")
                .param("uuid", clientUuid)
                .query(Long.class)
                .optional();
    }

    public long inserisci(long contoId, DatiChiusura dati, RiepilogoChiusura r, long utenteId) {
        return jdbc.sql("""
                INSERT INTO chiusure_cassa (client_uuid, conto_id, data, saldo_inizio, banconote, monete,
                                            spese, incasso, differenza, versato, note, registrato_da)
                VALUES (:uuid, :conto, :data, :saldoInizio, :banconote, :monete,
                        :spese, :incasso, :differenza, :versato, :note, :utente)
                RETURNING id
                """)
                .param("uuid", dati.getClientUuid())
                .param("conto", contoId)
                .param("data", dati.getData())
                .param("saldoInizio", r.saldoInizio())
                .param("banconote", r.banconote())
                .param("monete", r.monete())
                .param("spese", r.spese())
                .param("incasso", r.incasso())
                .param("differenza", r.differenza())
                .param("versato", r.versato())
                .param("note", dati.getNote())
                .param("utente", utenteId)
                .query(Long.class)
                .single();
    }

    /** Movimento generato dalla chiusura: entrata (contoDa null), uscita (contoA null) o giroconto. */
    public void inserisciMovimento(long chiusuraId, LocalDate data, BigDecimal importo, Long contoDa,
                                   Long contoA, Long categoriaId, String descrizione, long utenteId) {
        jdbc.sql("""
                INSERT INTO movimenti (data, importo, conto_da, conto_a, categoria_id, descrizione,
                                       chiusura_id, registrato_da)
                VALUES (:data, :importo, :contoDa, :contoA, :categoria, :descrizione, :chiusura, :utente)
                """)
                .param("data", data)
                .param("importo", importo)
                .param("contoDa", contoDa)
                .param("contoA", contoA)
                .param("categoria", categoriaId)
                .param("descrizione", descrizione)
                .param("chiusura", chiusuraId)
                .param("utente", utenteId)
                .update();
    }

    public Optional<Chiusura> trova(long id) {
        return jdbc.sql("""
                SELECT ch.id, ch.conto_id, c.nome AS conto, ch.data, ch.saldo_inizio, ch.banconote, ch.monete,
                       ch.contato, ch.spese, ch.incasso, ch.differenza, ch.versato, ch.note,
                       u.nome || ' ' || u.cognome AS registrato_da, ch.registrato_il
                FROM chiusure_cassa ch
                JOIN conti c ON c.id = ch.conto_id
                JOIN utenti u ON u.id = ch.registrato_da
                WHERE ch.id = :id
                """)
                .param("id", id)
                .query(Chiusura.class)
                .optional();
    }

    public List<Movimento> movimenti(long chiusuraId) {
        return jdbc.sql("""
                SELECT m.importo, m.conto_da, m.conto_a, cat.nome AS categoria, m.descrizione,
                       cv.nome AS conto_versamento
                FROM movimenti m
                LEFT JOIN categorie cat ON cat.id = m.categoria_id
                LEFT JOIN conti cv ON cv.id = m.conto_a AND m.conto_da IS NOT NULL
                WHERE m.chiusura_id = :id
                ORDER BY m.id
                """)
                .param("id", chiusuraId)
                .query(Movimento.class)
                .list();
    }
}
