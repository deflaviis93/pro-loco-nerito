package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Saldi di partenza dei conti e contanti di partenza dei cassetti (V11): si impostano solo con le
 * funzioni del database, che ne tengono lo storico. L'app li imposta una volta sola, prima della
 * prima registrazione (o serata): le correzioni, con il motivo, restano possibili solo a mano in SQL.
 */
@Repository
public class CorrezioniPartenzaRepository {

    private final JdbcClient jdbc;

    public CorrezioniPartenzaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Il database controlla la data (non dopo la prima registrazione) e scrive lo storico. */
    public void impostaConto(long contoId, BigDecimal importo, LocalDate data, long utenteId) {
        jdbc.sql("SELECT fn_imposta_partenza_conto(:id, :importo, :data, NULL::text, :utente)")
                .param("id", contoId).param("importo", importo).param("data", data).param("utente", utenteId)
                .query().singleRow();
    }

    /** Come per i conti. */
    public void impostaCassetto(long cassettoId, BigDecimal importo, LocalDate data, long utenteId) {
        jdbc.sql("SELECT fn_imposta_partenza_cassetto(:id, :importo, :data, NULL::text, :utente)")
                .param("id", cassettoId).param("importo", importo).param("data", data).param("utente", utenteId)
                .query().singleRow();
    }
}
