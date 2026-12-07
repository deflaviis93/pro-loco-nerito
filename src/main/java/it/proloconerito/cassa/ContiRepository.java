package it.proloconerito.cassa;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** I conti non si creano né si cancellano dall'app: li crea la migrazione V3. */
@Repository
public class ContiRepository {

    private static final String SELECT = """
            SELECT c.id, c.codice, c.nome, c.tipo, c.permesso, c.saldo_iniziale, c.data_saldo_iniziale,
                   fn_saldo_conto(c.id) AS saldo,
                   EXISTS (SELECT 1 FROM movimenti m WHERE m.conto_da = c.id OR m.conto_a = c.id) AS ha_registrazioni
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

    /** Il database protegge saldo iniziale e data dopo la prima registrazione. */
    public void aggiorna(long id, ContoForm form) {
        jdbc.sql("""
                UPDATE conti
                   SET nome = :nome, saldo_iniziale = :saldoIniziale, data_saldo_iniziale = :dataSaldoIniziale
                 WHERE id = :id
                """)
                .param("nome", form.getNome())
                .param("saldoIniziale", form.getSaldoIniziale())
                .param("dataSaldoIniziale", form.getDataSaldoIniziale())
                .param("id", id)
                .update();
    }
}
