package it.proloconerito.sicurezza;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Token monouso dei link di invito e di reset della password. Nel database
 * c'è solo l'hash SHA-256: il token in chiaro esiste solo nell'email.
 */
@Repository
public class TokenUtenti {

    public enum Tipo { INVITO, RESET_PASSWORD }

    private static final SecureRandom CASUALE = new SecureRandom();

    private final JdbcClient jdbc;

    public TokenUtenti(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Nuovo token per l'utente; quelli dello stesso tipo ancora validi smettono di funzionare. */
    public String crea(long utenteId, Tipo tipo, Duration durata) {
        jdbc.sql("""
                UPDATE token_utente SET scade_il = now()
                WHERE utente_id = :u AND tipo = :tipo AND usato_il IS NULL AND scade_il > now()
                """)
                .param("u", utenteId).param("tipo", tipo.name()).update();

        byte[] byteCasuali = new byte[32];
        CASUALE.nextBytes(byteCasuali);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(byteCasuali);
        jdbc.sql("""
                INSERT INTO token_utente (utente_id, tipo, token_hash, scade_il)
                VALUES (:u, :tipo, :hash, now() + make_interval(secs => :secondi))
                """)
                .param("u", utenteId).param("tipo", tipo.name()).param("hash", hash(token))
                .param("secondi", durata.toSeconds())
                .update();
        return token;
    }

    /** L'utente del token, se il token è valido (non usato, non scaduto, utente che può entrare). */
    public Optional<Long> utenteValido(String token, Tipo tipo) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return jdbc.sql("""
                SELECT t.utente_id
                FROM token_utente t JOIN utenti u ON u.id = t.utente_id
                WHERE t.token_hash = :hash AND t.tipo = :tipo
                  AND t.usato_il IS NULL AND t.scade_il > now()
                  AND u.attivo AND (u.data_cessazione IS NULL OR u.data_cessazione > current_date)
                """)
                .param("hash", hash(token)).param("tipo", tipo.name())
                .query(Long.class).optional();
    }

    /**
     * Chiude tutti gli accessi in sospeso dell'utente: i link di invito e reset ancora aperti
     * e i dispositivi con "ricordami" (che dovranno rientrare con la password). Si usa quando
     * cambiano password, email o abilitazione.
     */
    public void chiudiTutti(long utenteId) {
        jdbc.sql("UPDATE token_utente SET usato_il = now() WHERE utente_id = :u AND usato_il IS NULL")
                .param("u", utenteId).update();
        dimenticaDispositivi(utenteId);
    }

    /** Cancella i "ricordami" dell'utente (il nome per Spring è lo username o l'email). */
    public void dimenticaDispositivi(long utenteId) {
        jdbc.sql("""
                DELETE FROM persistent_logins
                WHERE username IN (SELECT username FROM utenti WHERE id = :u
                                   UNION SELECT email FROM utenti WHERE id = :u)
                """)
                .param("u", utenteId).update();
    }

    /** C'è un invito ancora valido? */
    public boolean invitoInCorso(long utenteId) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM token_utente
                               WHERE utente_id = :u AND tipo = 'INVITO' AND usato_il IS NULL AND scade_il > now())
                """)
                .param("u", utenteId).query(Boolean.class).single();
    }

    static String hash(String token) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
