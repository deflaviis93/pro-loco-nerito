package it.proloconerito.puntoincontro;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Conteggi di chiusura: tabella serate (non si cancellano, si corregge solo la nota). */
@Repository
public class SerateRepository {

    /** Una serata contata. */
    public record Serata(long id, LocalDate data, BigDecimal inizio, BigDecimal banconote, BigDecimal monete,
                         BigDecimal contato, BigDecimal incasso, BigDecimal versato, BigDecimal resta,
                         String note, String registratoDa) {
    }

    private static final String SELECT = """
            SELECT s.id, s.data, s.inizio, s.banconote, s.monete, s.contato, s.incasso, s.versato, s.resta,
                   s.note, concat_ws(' ', u.nome, u.cognome) AS registrato_da
            FROM serate s
            JOIN utenti u ON u.id = s.registrato_da
            """;

    private final JdbcClient jdbc;

    public SerateRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Serata> perClientUuid(UUID clientUuid) {
        return jdbc.sql(SELECT + " WHERE s.client_uuid = :uuid")
                .param("uuid", clientUuid)
                .query(Serata.class)
                .optional();
    }

    /** Le serate del cassetto tra da e a (incluse), dalla più recente. */
    public List<Serata> traDate(long cassettoId, LocalDate da, LocalDate a) {
        return jdbc.sql(SELECT + " WHERE s.cassetto_id = :cassetto AND s.data BETWEEN :da AND :a ORDER BY s.data DESC")
                .param("cassetto", cassettoId)
                .param("da", da)
                .param("a", a)
                .query(Serata.class)
                .list();
    }

    public void inserisci(long cassettoId, DatiConteggio dati, Conteggio c, BigDecimal versato, Long movimentoId,
                          long utenteId) {
        jdbc.sql("""
                INSERT INTO serate (client_uuid, cassetto_id, data, inizio, banconote, monete, versato,
                                    movimento_id, note, registrato_da)
                VALUES (:uuid, :cassetto, :data, :inizio, :banconote, :monete, :versato, :movimento, :note, :utente)
                """)
                .param("uuid", dati.getClientUuid())
                .param("cassetto", cassettoId)
                .param("data", dati.getData())
                .param("inizio", c.inizio())
                .param("banconote", c.banconote())
                .param("monete", c.monete())
                .param("versato", versato)
                .param("movimento", movimentoId)
                .param("note", dati.getNote())
                .param("utente", utenteId)
                .update();
    }
}
