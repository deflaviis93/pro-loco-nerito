package it.proloconerito.registro;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registro delle attività (tabella registro_attivita, V13): chi ha fatto cosa, e quando.
 * Si annota nella stessa transazione dell'operazione: se l'operazione non va a buon fine,
 * non resta nulla nemmeno qui. La stessa riga va anche nel log dell'app.
 * Nei dettagli niente dati personali né importi: codici, nomi dei campi ({@link CampiCambiati}).
 */
@Component
public class RegistroAttivita {

    private static final Logger log = LoggerFactory.getLogger(RegistroAttivita.class);

    private final JdbcClient jdbc;

    public RegistroAttivita(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Senza una transazione in corso è un errore di programmazione: l'annotazione resterebbe a metà. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void annota(long utenteId, Azione azione, Oggetto oggetto, Long oggettoId, String dettagli) {
        jdbc.sql("""
                INSERT INTO registro_attivita (utente_id, azione, oggetto, oggetto_id, dettagli)
                VALUES (:utente, :azione, :oggetto, :oggettoId, :dettagli)
                """)
                .param("utente", utenteId)
                .param("azione", azione.name())
                .param("oggetto", oggetto.name())
                .param("oggettoId", oggettoId)
                .param("dettagli", dettagli)
                .update();
        if (dettagli == null) {
            log.info("{} {} {} da utente {}", azione, oggetto, oggettoId, utenteId);
        } else {
            log.info("{} {} {} da utente {} ({})", azione, oggetto, oggettoId, utenteId, dettagli);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void annota(long utenteId, Azione azione, Oggetto oggetto, Long oggettoId) {
        annota(utenteId, azione, oggetto, oggettoId, null);
    }
}
