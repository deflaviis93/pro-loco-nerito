package it.proloconerito.soci;

import java.util.Random;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Soci inventati, con email e codici fiscali unici (i soci non si cancellano). */
@Component
public class SociDiProva {

    private static final Random CASO = new Random();

    private final JdbcClient jdbc;

    SociDiProva(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public String emailNuova() {
        return "socio-" + UUID.randomUUID().toString().substring(0, 8) + "@example.org";
    }

    /** Un codice fiscale ben formato, inventato a caso. */
    public static String codiceFiscale() {
        var sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            sb.append((char) ('A' + CASO.nextInt(26)));
        }
        sb.append(String.format("%02d", CASO.nextInt(100)));
        sb.append("ABCDEHLMPRST".charAt(CASO.nextInt(12)));
        sb.append(String.format("%02d", 1 + CASO.nextInt(28)));
        sb.append((char) ('A' + CASO.nextInt(26)));
        sb.append(String.format("%03d", CASO.nextInt(1000)));
        return sb.append(CodiceFiscale.carattereDiControllo(sb.toString())).toString();
    }

    /** Un socio con email, senza accesso, con i ruoli dati. */
    public long nuovo(String email, String... ruoli) {
        long id = jdbc.sql("""
                INSERT INTO utenti (email, nome, cognome, data_ammissione)
                VALUES (:email, 'Socio', :cognome, current_date - 30)
                RETURNING id
                """)
                .param("email", email)
                .param("cognome", "Di Prova " + UUID.randomUUID().toString().substring(0, 6))
                .query(Long.class)
                .single();
        for (String ruolo : ruoli) {
            jdbc.sql("INSERT INTO utenti_ruoli (utente_id, ruolo_codice) VALUES (:id, :r)")
                    .param("id", id).param("r", ruolo).update();
        }
        return id;
    }

    /** Un socio che ha già una password (hash di "password-socio-prova"). */
    public long conPassword(String email, String hash, String... ruoli) {
        long id = nuovo(email, ruoli);
        jdbc.sql("UPDATE utenti SET password_hash = :h WHERE id = :id").param("h", hash).param("id", id).update();
        return id;
    }

    public long idAmministratore() {
        return jdbc.sql("SELECT id FROM utenti WHERE username = 'Admin-Test'").query(Long.class).single();
    }
}
