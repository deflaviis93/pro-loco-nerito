package it.proloconerito.puntoincontro;

import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * I cassetti non si creano né si cancellano dall'app: il punto incontro lo crea la migrazione V5.
 * I contanti di partenza si impostano con CorrezioniPartenzaRepository.
 */
@Repository
public class CassettiRepository {

    private static final String SELECT = """
            SELECT k.id, k.codice, k.nome, k.contanti_iniziali, k.data_inizio,
                   k.conto_versamento_id, c.nome AS conto_versamento, c.data_saldo_iniziale AS inizio_conto_versamento,
                   k.permesso,
                   COALESCE(u.resta, k.contanti_iniziali) AS contanti,
                   u.data AS ultima_serata,
                   u.data IS NOT NULL
                       OR EXISTS (SELECT 1 FROM correzioni_partenza p WHERE p.cassetto_id = k.id) AS partenza_impostata
            FROM cassetti k
            JOIN conti c ON c.id = k.conto_versamento_id
            LEFT JOIN LATERAL (
                SELECT s.resta, s.data FROM serate s WHERE s.cassetto_id = k.id ORDER BY s.data DESC LIMIT 1
            ) u ON true
            """;

    private final JdbcClient jdbc;

    public CassettiRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Cassetto> trova(long id) {
        return jdbc.sql(SELECT + " WHERE k.id = :id").param("id", id).query(Cassetto.class).optional();
    }

    public Optional<Cassetto> perCodice(String codice) {
        return jdbc.sql(SELECT + " WHERE k.codice = :codice").param("codice", codice).query(Cassetto.class).optional();
    }
}
