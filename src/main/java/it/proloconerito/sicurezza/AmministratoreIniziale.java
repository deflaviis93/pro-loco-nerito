package it.proloconerito.sicurezza;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Al primo avvio, se non esiste ancora nessun utente, crea l'amministratore
 * con i dati di {@link AmministratoreProperties}. Dopo non fa più nulla:
 * le variabili PROLOCO_ADMIN_* si possono (e conviene) togliere.
 */
@Component
public class AmministratoreIniziale implements ApplicationRunner {

    public static final int LUNGHEZZA_MINIMA_PASSWORD = 12;

    private static final Logger log = LoggerFactory.getLogger(AmministratoreIniziale.class);

    private final JdbcClient jdbc;
    private final PasswordEncoder passwordEncoder;
    private final AmministratoreProperties admin;

    public AmministratoreIniziale(JdbcClient jdbc, PasswordEncoder passwordEncoder,
                                  AmministratoreProperties admin) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.admin = admin;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        long utenti = jdbc.sql("SELECT count(*) FROM utenti").query(Long.class).single();
        if (utenti > 0) {
            return;
        }
        if (!admin.completo()) {
            log.warn("Nessun utente nel database: imposta PROLOCO_ADMIN_USERNAME, PROLOCO_ADMIN_EMAIL, "
                    + "PROLOCO_ADMIN_NOME, PROLOCO_ADMIN_COGNOME e PROLOCO_ADMIN_PASSWORD per creare l'amministratore");
            return;
        }
        if (admin.password().length() < LUNGHEZZA_MINIMA_PASSWORD) {
            throw new IllegalStateException(
                    "PROLOCO_ADMIN_PASSWORD deve avere almeno " + LUNGHEZZA_MINIMA_PASSWORD + " caratteri");
        }

        long id = jdbc.sql("""
                INSERT INTO utenti (username, email, nome, cognome, password_hash)
                VALUES (:username, :email, :nome, :cognome, :hash)
                RETURNING id
                """)
                .param("username", admin.username().strip())
                .param("email", admin.email().strip())
                .param("nome", admin.nome().strip())
                .param("cognome", admin.cognome().strip())
                .param("hash", passwordEncoder.encode(admin.password()))
                .query(Long.class)
                .single();

        for (String ruolo : admin.ruoli()) {
            jdbc.sql("INSERT INTO utenti_ruoli (utente_id, ruolo_codice) VALUES (:id, :ruolo)")
                    .param("id", id)
                    .param("ruolo", ruolo.strip())
                    .update();
        }

        log.info("Creato l'amministratore '{}' con i ruoli {}. Ora puoi togliere le variabili PROLOCO_ADMIN_*",
                admin.username(), admin.ruoli());
    }
}
