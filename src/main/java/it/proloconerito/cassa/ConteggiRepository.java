package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Conteggi di chiusura: tabella chiusure_cassa. */
@Repository
public class ConteggiRepository {

    /** Un conteggio salvato. */
    public record ConteggioSalvato(long id, long contoId, LocalDate data, BigDecimal saldoRegistrato,
                                   BigDecimal banconote, BigDecimal monete, BigDecimal contato,
                                   BigDecimal incasso, BigDecimal differenza, String note) {
    }

    private static final String SELECT = """
            SELECT id, conto_id, data, saldo_registrato, banconote, monete, contato, incasso, differenza, note
            FROM chiusure_cassa
            """;

    private final JdbcClient jdbc;

    public ConteggiRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ConteggioSalvato> ultimo(long contoId) {
        return jdbc.sql(SELECT + " WHERE conto_id = :conto ORDER BY data DESC LIMIT 1")
                .param("conto", contoId)
                .query(ConteggioSalvato.class)
                .optional();
    }

    public Optional<ConteggioSalvato> perClientUuid(UUID clientUuid) {
        return jdbc.sql(SELECT + " WHERE client_uuid = :uuid")
                .param("uuid", clientUuid)
                .query(ConteggioSalvato.class)
                .optional();
    }

    public long inserisci(long contoId, DatiConteggio dati, Conteggio c, long utenteId) {
        return jdbc.sql("""
                INSERT INTO chiusure_cassa (client_uuid, conto_id, data, saldo_registrato, banconote, monete,
                                            incasso, differenza, note, registrato_da)
                VALUES (:uuid, :conto, :data, :saldo, :banconote, :monete, :incasso, :differenza, :note, :utente)
                RETURNING id
                """)
                .param("uuid", dati.getClientUuid())
                .param("conto", contoId)
                .param("data", dati.getData())
                .param("saldo", c.saldoRegistrato())
                .param("banconote", c.banconote())
                .param("monete", c.monete())
                .param("incasso", c.incasso())
                .param("differenza", c.differenza())
                .param("note", dati.getNote())
                .param("utente", utenteId)
                .query(Long.class)
                .single();
    }
}
