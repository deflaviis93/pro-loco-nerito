package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Saldi di partenza dei conti e contanti di partenza dei cassetti (V11): si impostano e si
 * correggono solo con le funzioni del database, che ne tengono lo storico.
 */
@Repository
public class CorrezioniPartenzaRepository {

    /** Un'impostazione o correzione: motivo null per quelle fatte prima di ogni registrazione. */
    public record Correzione(BigDecimal importoPrima, BigDecimal importoDopo, LocalDate dataPrima,
                             LocalDate dataDopo, String motivo, String registratoDa, OffsetDateTime registratoIl) {

        public boolean dataCambiata() {
            return !dataPrima.equals(dataDopo);
        }

        public boolean importoCambiato() {
            return importoPrima.compareTo(importoDopo) != 0;
        }
    }

    private static final String SELECT = """
            SELECT p.importo_prima, p.importo_dopo, p.data_prima, p.data_dopo, p.motivo,
                   btrim(u.nome || ' ' || u.cognome) AS registrato_da, p.registrato_il
            FROM correzioni_partenza p
            JOIN utenti u ON u.id = p.registrato_da
            """;

    private final JdbcClient jdbc;

    public CorrezioniPartenzaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Il database controlla la data (non dopo la prima registrazione) e il motivo (obbligatorio dopo). */
    public void impostaConto(long contoId, BigDecimal importo, LocalDate data, String motivo, long utenteId) {
        jdbc.sql("SELECT fn_imposta_partenza_conto(:id, :importo, :data, :motivo, :utente)")
                .param("id", contoId).param("importo", importo).param("data", data)
                .param("motivo", motivo).param("utente", utenteId)
                .query().singleRow();
    }

    /** Come per i conti; se ci sono serate cambia anche l'inizio (e l'incasso) della prima. */
    public void impostaCassetto(long cassettoId, BigDecimal importo, LocalDate data, String motivo, long utenteId) {
        jdbc.sql("SELECT fn_imposta_partenza_cassetto(:id, :importo, :data, :motivo, :utente)")
                .param("id", cassettoId).param("importo", importo).param("data", data)
                .param("motivo", motivo).param("utente", utenteId)
                .query().singleRow();
    }

    /** Dalla più recente. */
    public List<Correzione> diConto(long contoId) {
        return jdbc.sql(SELECT + " WHERE p.conto_id = :id ORDER BY p.registrato_il DESC, p.id DESC")
                .param("id", contoId).query(Correzione.class).list();
    }

    /** Dalla più recente. */
    public List<Correzione> diCassetto(long cassettoId) {
        return jdbc.sql(SELECT + " WHERE p.cassetto_id = :id ORDER BY p.registrato_il DESC, p.id DESC")
                .param("id", cassettoId).query(Correzione.class).list();
    }
}
