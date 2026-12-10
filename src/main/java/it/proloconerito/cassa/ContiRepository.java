package it.proloconerito.cassa;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * I conti non si creano né si cancellano dall'app: li crea la migrazione V3. Il saldo di
 * partenza si imposta con CorrezioniPartenzaRepository.
 */
@Repository
public class ContiRepository {

    private static final String SELECT = """
            SELECT c.id, c.codice, c.nome, c.tipo, c.permesso, c.saldo_iniziale, c.data_saldo_iniziale,
                   fn_saldo_conto(c.id) AS saldo,
                   EXISTS (SELECT 1 FROM movimenti m WHERE m.conto_da = c.id OR m.conto_a = c.id) AS ha_registrazioni,
                   EXISTS (SELECT 1 FROM movimenti m WHERE m.conto_da = c.id OR m.conto_a = c.id)
                       OR EXISTS (SELECT 1 FROM correzioni_partenza p WHERE p.conto_id = c.id) AS partenza_impostata
            FROM conti c
            """;

    /** Prima i conti fissi, nell'ordine in cui si usano: cassa, banca. */
    private static final String ORDINE = """
             ORDER BY CASE c.codice WHEN 'CASSA' THEN 1 WHEN 'BANCA' THEN 2 ELSE 3 END,
                      c.nome
            """;

    private final JdbcClient jdbc;

    public ContiRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Conto> tutti() {
        return jdbc.sql(SELECT + ORDINE).query(Conto.class).list();
    }

    public Optional<Conto> trova(long id) {
        return jdbc.sql(SELECT + " WHERE c.id = :id").param("id", id).query(Conto.class).optional();
    }

    public Optional<Conto> perCodice(String codice) {
        return jdbc.sql(SELECT + " WHERE c.codice = :codice").param("codice", codice).query(Conto.class).optional();
    }

    /** L'unica colonna che l'app aggiorna direttamente (V11). */
    public void rinomina(long id, String nome) {
        jdbc.sql("UPDATE conti SET nome = :nome WHERE id = :id").param("nome", nome).param("id", id).update();
    }
}
