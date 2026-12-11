package it.proloconerito.soci;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** I soci sono righe di utenti: anagrafica e stato dell'accesso. */
@Repository
public class SociRepository {

    /** Quali righe mostrare nell'elenco. */
    public enum Filtro { SOCI, CESSATI, TUTTI }

    private static final String SELECT = """
            SELECT u.id, u.username, u.email, u.nome, u.cognome, u.telefono, u.codice_fiscale,
                   u.data_nascita, u.luogo_nascita, u.indirizzo, u.cap, u.comune, u.provincia,
                   u.data_ammissione, u.data_cessazione, u.note, u.attivo,
                   COALESCE(u.data_cessazione <= current_date, false) AS cessato,
                   u.password_hash IS NOT NULL AS ha_password,
                   EXISTS (SELECT 1 FROM token_utente t
                           WHERE t.utente_id = u.id AND t.tipo = 'INVITO'
                             AND t.usato_il IS NULL AND t.scade_il > now()) AS invito_in_corso,
                   (SELECT string_agg(ur.ruolo_codice, ', ' ORDER BY ur.ruolo_codice)
                    FROM utenti_ruoli ur WHERE ur.utente_id = u.id) AS ruoli,
                   EXISTS (SELECT 1 FROM utenti_ruoli ur
                           WHERE ur.utente_id = u.id AND ur.ruolo_codice <> 'SOCIO') AS protetto
            FROM utenti u
            """;

    private final JdbcClient jdbc;

    public SociRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Socio> elenco(Filtro filtro, String cerca) {
        String condizione = switch (filtro) {
            case SOCI -> "u.data_ammissione IS NOT NULL AND (u.data_cessazione IS NULL OR u.data_cessazione > current_date)";
            case CESSATI -> "u.data_cessazione <= current_date";
            case TUTTI -> "true";
        };
        String testo = cerca == null ? "" : cerca.strip();
        return jdbc.sql(SELECT + """
                WHERE %s
                  AND (:testo = ''
                       OR (u.nome || ' ' || u.cognome) ILIKE :simile
                       OR (u.cognome || ' ' || u.nome) ILIKE :simile
                       OR u.email ILIKE :simile
                       OR u.codice_fiscale ILIKE :simile)
                ORDER BY lower(u.cognome), lower(u.nome), u.id
                """.formatted(condizione))
                .param("testo", testo)
                .param("simile", "%" + testo.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%")
                .query(Socio.class)
                .list();
    }

    public Optional<Socio> trova(long id) {
        return jdbc.sql(SELECT + "WHERE u.id = :id").param("id", id).query(Socio.class).optional();
    }

    /** Un altro utente (diverso da {@code escluso}) ha già questa email? */
    public boolean emailUsata(String email, Long escluso) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM utenti WHERE lower(email) = lower(:email) AND id <> :escluso)")
                .param("email", email).param("escluso", escluso == null ? -1 : escluso)
                .query(Boolean.class).single();
    }

    /** Un altro utente (diverso da {@code escluso}) ha già questo codice fiscale? */
    public boolean codiceFiscaleUsato(String codice, Long escluso) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM utenti WHERE codice_fiscale = :cf AND id <> :escluso)")
                .param("cf", codice).param("escluso", escluso == null ? -1 : escluso)
                .query(Boolean.class).single();
    }

    public long inserisci(SocioForm f) {
        return parametri(jdbc.sql("""
                INSERT INTO utenti (email, nome, cognome, telefono, codice_fiscale, data_nascita, luogo_nascita,
                                    indirizzo, cap, comune, provincia, data_ammissione, data_cessazione, note)
                VALUES (:email, :nome, :cognome, :telefono, :cf, :nascita, :luogo,
                        :indirizzo, :cap, :comune, :provincia, :ammissione, :cessazione, :note)
                RETURNING id
                """), f)
                .query(Long.class)
                .single();
    }

    public void aggiorna(long id, SocioForm f) {
        parametri(jdbc.sql("""
                UPDATE utenti
                   SET email = :email, nome = :nome, cognome = :cognome, telefono = :telefono,
                       codice_fiscale = :cf, data_nascita = :nascita, luogo_nascita = :luogo,
                       indirizzo = :indirizzo, cap = :cap, comune = :comune, provincia = :provincia,
                       data_ammissione = :ammissione, data_cessazione = :cessazione, note = :note
                 WHERE id = :id
                """), f)
                .param("id", id)
                .update();
    }

    /** Solo i recapiti: è quello che ognuno può correggere dal proprio profilo. */
    public void aggiornaRecapiti(long id, String telefono, String indirizzo, String cap, String comune,
                                 String provincia) {
        jdbc.sql("""
                UPDATE utenti
                   SET telefono = :telefono, indirizzo = :indirizzo, cap = :cap, comune = :comune,
                       provincia = :provincia
                 WHERE id = :id
                """)
                .param("telefono", telefono).param("indirizzo", indirizzo).param("cap", cap)
                .param("comune", comune).param("provincia", provincia).param("id", id)
                .update();
    }

    /** Abilita o disabilita l'accesso all'app (la riga resta). */
    public void impostaAttivo(long id, boolean attivo) {
        jdbc.sql("UPDATE utenti SET attivo = :attivo WHERE id = :id").param("attivo", attivo).param("id", id).update();
    }

    private static JdbcClient.StatementSpec parametri(JdbcClient.StatementSpec sql, SocioForm f) {
        return sql
                .param("email", f.getEmail())
                .param("nome", f.getNome())
                .param("cognome", f.getCognome())
                .param("telefono", f.getTelefono())
                .param("cf", f.getCodiceFiscale())
                .param("nascita", f.getDataNascita())
                .param("luogo", f.getLuogoNascita())
                .param("indirizzo", f.getIndirizzo())
                .param("cap", f.getCap())
                .param("comune", f.getComune())
                .param("provincia", f.getProvincia())
                .param("ammissione", f.getDataAmmissione())
                .param("cessazione", f.getDataCessazione())
                .param("note", f.getNote());
    }
}
