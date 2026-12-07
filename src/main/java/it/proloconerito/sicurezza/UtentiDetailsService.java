package it.proloconerito.sicurezza;

import java.util.HashSet;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Carica l'utente dal database: si entra con lo username o con l'email,
 * senza distinzione tra maiuscole e minuscole.
 */
@Service
public class UtentiDetailsService implements UserDetailsService {

    private record RigaUtente(long id, String username, String nome, String cognome, String passwordHash) {
    }

    private final JdbcClient jdbc;

    public UtentiDetailsService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UtenteAutenticato loadUserByUsername(String login) {
        // Utenti disattivati, soci cessati o con invito non ancora accettato: come se non
        // esistessero, così il messaggio di errore non rivela quali account ci sono.
        // I soci non hanno username: per Spring il nome utente è l'email
        RigaUtente utente = jdbc.sql("""
                SELECT id, COALESCE(username, email) AS username, nome, cognome, password_hash
                FROM utenti
                WHERE (lower(username) = lower(:login) OR lower(email) = lower(:login))
                  AND attivo
                  AND password_hash IS NOT NULL
                  AND (data_cessazione IS NULL OR data_cessazione > current_date)
                """)
                .param("login", login.strip())
                .query(RigaUtente.class)
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Utente non trovato"));

        var permessi = new HashSet<GrantedAuthority>(jdbc.sql("""
                SELECT DISTINCT rp.permesso_codice
                FROM utenti_ruoli ur
                JOIN ruoli_permessi rp ON rp.ruolo_codice = ur.ruolo_codice
                WHERE ur.utente_id = :id
                """)
                .param("id", utente.id())
                .query((rs, n) -> new SimpleGrantedAuthority(rs.getString(1)))
                .list());

        // Ordine di importanza per il menu: prima le cariche, poi il resto
        List<String> ruoli = jdbc.sql("""
                SELECT ruolo_codice FROM utenti_ruoli WHERE utente_id = :id
                ORDER BY array_position(ARRAY['PRESIDENTE','SEGRETARIO','TESORIERE','CONSIGLIERE','ADMIN',
                                              'CASSA_SERALE','SOCIO'], ruolo_codice), ruolo_codice
                """)
                .param("id", utente.id())
                .query(String.class)
                .list();

        return new UtenteAutenticato(utente.id(), utente.username(), utente.nome(), utente.cognome(),
                utente.passwordHash(), permessi, ruoli);
    }
}
