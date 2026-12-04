package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static it.proloconerito.cassa.CassaDiProva.dati;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import it.proloconerito.TestcontainersConfiguration;

/**
 * Le regole che il database fa rispettare anche all'utente dell'app (proloco_app):
 * movimenti e chiusure non si cancellano e non si modificano, si storna.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CassaDiProva.class})
class RegoleDatabaseTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ChiusuraService servizio;

    @Autowired
    CassaDiProva prova;

    private long chiusuraConVersamento(CassaDiProva.Coppia conti) {
        return servizio.conferma(conti.puntoIncontro(),
                dati(INIZIO.plusDays(1), "150.00", "3.00", null, List.of()), prova.idAmministratore());
    }

    private long idMovimento(long chiusuraId) {
        return jdbc.sql("SELECT min(id) FROM movimenti WHERE chiusura_id = :c")
                .param("c", chiusuraId).query(Long.class).single();
    }

    @Test
    void movimentiEChiusureNonSiCancellano() {
        long chiusura = chiusuraConVersamento(prova.nuovaCoppia("50.00"));
        long movimento = idMovimento(chiusura);

        assertThatThrownBy(() -> jdbc.sql("DELETE FROM movimenti WHERE id = :id").param("id", movimento).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM chiusure_cassa WHERE id = :id").param("id", chiusura).update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void importoEContiNonSiModificanoLaDescrizioneSi() {
        long chiusura = chiusuraConVersamento(prova.nuovaCoppia("50.00"));
        long movimento = idMovimento(chiusura);

        assertThatThrownBy(() -> jdbc.sql("UPDATE movimenti SET importo = 1 WHERE id = :id")
                .param("id", movimento).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("UPDATE chiusure_cassa SET banconote = 0 WHERE id = :id")
                .param("id", chiusura).update())
                .isInstanceOf(DataAccessException.class);

        jdbc.sql("UPDATE movimenti SET descrizione = 'Corretta' WHERE id = :id").param("id", movimento).update();
        jdbc.sql("UPDATE chiusure_cassa SET note = 'Nota aggiunta' WHERE id = :id").param("id", chiusura).update();
    }

    @Test
    void unaChiusuraConSaldoDiInizioSbagliatoVieneRifiutata() {
        var conti = prova.nuovaCoppia("50.00");

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO chiusure_cassa (client_uuid, conto_id, data, saldo_inizio, banconote, monete,
                                            spese, incasso, differenza, versato, registrato_da)
                VALUES (gen_random_uuid(), :conto, :data, 10, 60, 0, 0, 50, 0, 0, :utente)
                """)
                .param("conto", conti.puntoIncontro())
                .param("data", INIZIO.plusDays(1))
                .param("utente", prova.idAmministratore())
                .update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void loStornoDeveEssereLOppostoEsattoDelMovimento() {
        long chiusura = chiusuraConVersamento(prova.nuovaCoppia("50.00"));
        long movimento = idMovimento(chiusura);
        String storno = """
                INSERT INTO movimenti (data, importo, conto_da, conto_a, categoria_id, descrizione,
                                       storno_di, registrato_da)
                SELECT data, :importo, conto_da, conto_a, categoria_id, 'Storno di prova', id, registrato_da
                FROM movimenti WHERE id = :id
                """;

        assertThatThrownBy(() -> jdbc.sql(storno).param("importo", new BigDecimal("-1.00"))
                .param("id", movimento).update())
                .isInstanceOf(DataAccessException.class);

        BigDecimal importo = jdbc.sql("SELECT importo FROM movimenti WHERE id = :id")
                .param("id", movimento).query(BigDecimal.class).single();
        int righe = jdbc.sql(storno).param("importo", importo.negate()).param("id", movimento).update();
        assertThat(righe).isEqualTo(1);
    }
}
