package it.proloconerito.sicurezza;

import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Ruoli e loro assegnazione agli utenti. */
@Repository
public class RuoliRepository {

    /** Un ruolo con i permessi che dà, per spiegarlo nella pagina. */
    public record Ruolo(String codice, String descrizione, String permessi) {
    }

    private final JdbcClient jdbc;

    public RuoliRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Ruolo> tutti() {
        return jdbc.sql("""
                SELECT r.codice, r.descrizione,
                       (SELECT string_agg(rp.permesso_codice, ', ' ORDER BY rp.permesso_codice)
                        FROM ruoli_permessi rp WHERE rp.ruolo_codice = r.codice) AS permessi
                FROM ruoli r
                ORDER BY r.codice = 'SOCIO' DESC, r.codice
                """).query(Ruolo.class).list();
    }

    public Set<String> diUtente(long utenteId) {
        return Set.copyOf(jdbc.sql("SELECT ruolo_codice FROM utenti_ruoli WHERE utente_id = :id")
                .param("id", utenteId).query(String.class).list());
    }

    /** I ruoli danno questo permesso? */
    public boolean danno(Set<String> ruoli, String permesso) {
        if (ruoli.isEmpty()) {
            return false;
        }
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM ruoli_permessi
                               WHERE ruolo_codice IN (:ruoli) AND permesso_codice = :permesso)
                """)
                .param("ruoli", ruoli).param("permesso", permesso).query(Boolean.class).single();
    }

    /** Quanti altri utenti attivi, con password, hanno un ruolo che dà questo permesso. */
    public long altriCon(String permesso, long escluso) {
        return jdbc.sql("""
                SELECT count(DISTINCT u.id)
                FROM utenti u
                JOIN utenti_ruoli ur ON ur.utente_id = u.id
                JOIN ruoli_permessi rp ON rp.ruolo_codice = ur.ruolo_codice
                WHERE rp.permesso_codice = :permesso AND u.id <> :escluso
                  AND u.attivo AND u.password_hash IS NOT NULL
                  AND (u.data_cessazione IS NULL OR u.data_cessazione > current_date)
                """)
                .param("permesso", permesso).param("escluso", escluso).query(Long.class).single();
    }

    /** Sostituisce i ruoli dell'utente. */
    public void imposta(long utenteId, Set<String> ruoli) {
        jdbc.sql("DELETE FROM utenti_ruoli WHERE utente_id = :id").param("id", utenteId).update();
        for (String ruolo : ruoli) {
            jdbc.sql("INSERT INTO utenti_ruoli (utente_id, ruolo_codice) VALUES (:id, :ruolo)")
                    .param("id", utenteId).param("ruolo", ruolo).update();
        }
    }
}
