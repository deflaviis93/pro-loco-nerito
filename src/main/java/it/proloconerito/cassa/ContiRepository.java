package it.proloconerito.cassa;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ContiRepository {

    private static final String SELECT = """
            SELECT c.id, c.nome, c.tipo, c.saldo_iniziale, c.data_saldo_iniziale, c.fondo_cassa,
                   c.conto_versamento_id, c.attivo, fn_saldo_conto(c.id) AS saldo,
                   (EXISTS (SELECT 1 FROM movimenti m WHERE m.conto_da = c.id OR m.conto_a = c.id)
                    OR EXISTS (SELECT 1 FROM chiusure_cassa ch WHERE ch.conto_id = c.id)) AS ha_registrazioni
            FROM conti c
            """;

    private final JdbcClient jdbc;

    public ContiRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Conto> tutti() {
        return jdbc.sql(SELECT + " ORDER BY c.attivo DESC, c.nome").query(Conto.class).list();
    }

    public Optional<Conto> trova(long id) {
        return jdbc.sql(SELECT + " WHERE c.id = :id").param("id", id).query(Conto.class).optional();
    }

    /** Conti attivi che si chiudono a fine serata. */
    public List<Conto> conChiusura() {
        return jdbc.sql(SELECT + " WHERE c.attivo AND c.fondo_cassa IS NOT NULL ORDER BY c.nome")
                .query(Conto.class).list();
    }

    public long inserisci(ContoForm form) {
        return jdbc.sql("""
                INSERT INTO conti (nome, tipo, saldo_iniziale, data_saldo_iniziale, fondo_cassa,
                                   conto_versamento_id, attivo)
                VALUES (:nome, :tipo, :saldoIniziale, :dataSaldoIniziale, :fondoCassa,
                        :contoVersamentoId, :attivo)
                RETURNING id
                """)
                .paramSource(form)
                .query(Long.class)
                .single();
    }

    /** Saldo iniziale, data e tipo li protegge il database se il conto ha già registrazioni. */
    public void aggiorna(long id, ContoForm form) {
        jdbc.sql("""
                UPDATE conti
                   SET nome = :nome, tipo = :tipo, saldo_iniziale = :saldoIniziale,
                       data_saldo_iniziale = :dataSaldoIniziale, fondo_cassa = :fondoCassa,
                       conto_versamento_id = :contoVersamentoId, attivo = :attivo
                 WHERE id = :id
                """)
                .paramSource(form)
                .param("id", id)
                .update();
    }
}
