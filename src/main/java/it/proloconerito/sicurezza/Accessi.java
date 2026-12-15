package it.proloconerito.sicurezza;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import it.proloconerito.email.ImpostazioniEmail;
import it.proloconerito.email.InvioEmail;
import it.proloconerito.email.ModelliEmail;
import it.proloconerito.registro.Azione;
import it.proloconerito.registro.Oggetto;
import it.proloconerito.registro.RegistroAttivita;
import it.proloconerito.sicurezza.TokenUtenti.Tipo;

/**
 * Accesso all'app: invito (link per scegliere la prima password) e reset della
 * password. Stesso meccanismo: token monouso nel link, password scelta da chi lo riceve.
 */
@Service
public class Accessi {

    private static final Logger log = LoggerFactory.getLogger(Accessi.class);

    public static final Duration DURATA_INVITO = Duration.ofDays(7);
    public static final Duration DURATA_RESET = Duration.ofHours(1);

    /** bcrypt usa solo i primi 72 byte: oltre, la password sarebbe tagliata. */
    static final int MASSIMO_BYTE_PASSWORD = 72;

    static final String RUOLO_BASE = "SOCIO";

    private record Destinatario(long id, String email, String nome) {
    }

    private final JdbcClient jdbc;
    private final TokenUtenti token;
    private final PasswordEncoder passwordEncoder;
    private final InvioEmail invioEmail;
    private final ImpostazioniEmail impostazioni;
    private final ModelliEmail modelli;
    private final RegistroAttivita registro;

    public Accessi(JdbcClient jdbc, TokenUtenti token, PasswordEncoder passwordEncoder, InvioEmail invioEmail,
                   ImpostazioniEmail impostazioni, ModelliEmail modelli, RegistroAttivita registro) {
        this.jdbc = jdbc;
        this.token = token;
        this.passwordEncoder = passwordEncoder;
        this.invioEmail = invioEmail;
        this.impostazioni = impostazioni;
        this.modelli = modelli;
        this.registro = registro;
    }

    /**
     * Manda l'invito: chi non ha ruoli riceve SOCIO. I controlli su chi può
     * invitare chi sono nel chiamante (AccessoSoci).
     *
     * @param invitatoDa chi manda l'invito, per il registro delle attività
     * @throws IllegalStateException se l'utente non ha l'email, ha già una password o non può entrare
     * @throws it.proloconerito.email.EmailNonInviata se la spedizione fallisce (non resta nulla: si può riprovare)
     */
    @Transactional
    public void invita(long utenteId, long invitatoDa) {
        Destinatario d = jdbc.sql("""
                SELECT id, email, nome FROM utenti
                WHERE id = :id AND email IS NOT NULL AND password_hash IS NULL
                  AND attivo AND (data_cessazione IS NULL OR data_cessazione > current_date)
                """)
                .param("id", utenteId).query(Destinatario.class).optional()
                .orElseThrow(() -> new IllegalStateException(
                        "Si può invitare solo chi ha l'email, non ha ancora una password ed è abilitato."));

        jdbc.sql("""
                INSERT INTO utenti_ruoli (utente_id, ruolo_codice)
                SELECT :id, :ruolo WHERE NOT EXISTS (SELECT 1 FROM utenti_ruoli WHERE utente_id = :id)
                """)
                .param("id", utenteId).param("ruolo", RUOLO_BASE).update();

        String link = impostazioni.link("/accesso/attiva?token=" + token.crea(utenteId, Tipo.INVITO, DURATA_INVITO));
        invioEmail.invia(modelli.componi("invito", d.email(), Map.of(
                "nome", d.nome(), "email", d.email(), "link", link,
                "giorni", String.valueOf(DURATA_INVITO.toDays()))));
        registro.annota(invitatoDa, Azione.INVITO_INVIATO, Oggetto.SOCIO, utenteId);
    }

    /**
     * Password dimenticata: se l'email è di un utente che può entrare, gli manda il link.
     * Altrimenti non fa nulla, senza dirlo (non si rivela chi è registrato).
     */
    @Transactional
    public void richiediReset(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        Optional<Destinatario> d = jdbc.sql("""
                SELECT id, email, nome FROM utenti
                WHERE lower(email) = lower(:email) AND password_hash IS NOT NULL
                  AND attivo AND (data_cessazione IS NULL OR data_cessazione > current_date)
                """)
                .param("email", email.strip()).query(Destinatario.class).optional();
        if (d.isEmpty()) {
            return;
        }
        String link = impostazioni.link("/accesso/reimposta?token="
                + token.crea(d.get().id(), Tipo.RESET_PASSWORD, DURATA_RESET));
        invioEmail.invia(modelli.componi("reimposta", d.get().email(), Map.of(
                "nome", d.get().nome(), "email", d.get().email(), "link", link)));
        log.info("Link per reimpostare la password inviato all'utente {}", d.get().id());
    }

    /** Il nome di chi ha il token, se è valido: per salutarlo nella pagina. */
    public Optional<String> nomeDelToken(String valore, Tipo tipo) {
        return token.utenteValido(valore, tipo).map(id -> jdbc.sql("SELECT nome FROM utenti WHERE id = :id")
                .param("id", id).query(String.class).single());
    }

    /** Problema della password scelta, o null se va bene. */
    public static String problemaPassword(String password, String conferma) {
        if (password != null && password.getBytes(StandardCharsets.UTF_8).length > MASSIMO_BYTE_PASSWORD) {
            return "Password troppo lunga";
        }
        if (password != null && !password.equals(conferma)) {
            return "Le due password non coincidono";
        }
        return null;
    }

    /**
     * Cambio della password dal profilo, con quella attuale; false se l'attuale è sbagliata.
     * I link di invito o reset ancora aperti smettono di valere.
     */
    @Transactional
    public boolean cambiaPassword(long utenteId, String attuale, String nuova) {
        String hash = jdbc.sql("SELECT password_hash FROM utenti WHERE id = :id")
                .param("id", utenteId).query(String.class).optional().orElse(null);
        if (hash == null || attuale == null || !passwordEncoder.matches(attuale, hash)) {
            return false;
        }
        jdbc.sql("UPDATE utenti SET password_hash = :hash WHERE id = :id")
                .param("hash", passwordEncoder.encode(nuova)).param("id", utenteId).update();
        token.chiudiTutti(utenteId);
        registro.annota(utenteId, Azione.PASSWORD_CAMBIATA, Oggetto.SOCIO, utenteId);
        return true;
    }

    /** Imposta la password con il token; false se il token non è (più) valido. */
    @Transactional
    public boolean impostaPassword(String valore, Tipo tipo, String password) {
        Optional<Long> utente = token.utenteValido(valore, tipo);
        if (utente.isEmpty()) {
            return false;
        }
        jdbc.sql("UPDATE utenti SET password_hash = :hash WHERE id = :id")
                .param("hash", passwordEncoder.encode(password)).param("id", utente.get()).update();
        token.chiudiTutti(utente.get());
        registro.annota(utente.get(), tipo == Tipo.INVITO ? Azione.INVITO_ACCETTATO : Azione.PASSWORD_REIMPOSTATA,
                Oggetto.SOCIO, utente.get());
        return true;
    }

}
