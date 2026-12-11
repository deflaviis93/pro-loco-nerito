package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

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
 * i movimenti non si cancellano e non si modificano, si storna; i due conti fissi
 * ci sono sempre.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CassaDiProva.class})
class RegoleDatabaseTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    CassaDiProva prova;

    /** Un'entrata nella cassa di prova: restituisce l'id del movimento. */
    private long entrata(long conto) {
        return jdbc.sql("""
                INSERT INTO movimenti (data, importo, conto_a, categoria_id, registrato_da)
                SELECT :data, 25, :conto, id, :utente FROM categorie WHERE nome = 'Altre entrate'
                RETURNING id
                """)
                .param("data", INIZIO.plusDays(1))
                .param("conto", conto)
                .param("utente", prova.idAmministratore())
                .query(Long.class)
                .single();
    }

    @Test
    void iDueContiFissiCiSonoConIlLoroPermesso() {
        var fissi = jdbc.sql("SELECT codice || ':' || permesso FROM conti WHERE codice IS NOT NULL ORDER BY codice")
                .query(String.class).list();
        assertThat(fissi).containsExactly("BANCA:CONTO_BANCA", "CASSA:CONTO_CASSA");
    }

    @Test
    void ilPuntoIncontroNonEUnConto() {
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO conti (codice, nome, tipo, permesso, data_saldo_iniziale)
                VALUES ('PUNTO_INCONTRO', 'Bar', 'CONTANTI', 'CONTO_CASSA', current_date)
                """).update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void iContiFissiNonSiCancellanoENonCambianoCodice() {
        assertThatThrownBy(() -> jdbc.sql("UPDATE conti SET codice = 'BANCA' WHERE codice = 'CASSA'").update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("UPDATE conti SET permesso = 'CONTO_BANCA' WHERE codice = 'CASSA'").update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM conti WHERE codice = 'CASSA'").update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void ilSaldoDiPartenzaSiCorreggeSoloConIlMotivoELoStorico() {
        long conto = prova.nuovaCoppia("100.00").cassa();
        entrata(conto);
        String partenza = "SELECT fn_imposta_partenza_conto(:id, :importo, :data, :motivo, :utente)";

        assertThatThrownBy(() -> jdbc.sql("UPDATE conti SET saldo_iniziale = 80 WHERE id = :id")
                .param("id", conto).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql(partenza).param("id", conto).param("importo", 80).param("data", INIZIO)
                .param("motivo", null).param("utente", prova.idAmministratore()).query().singleRow())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("motivo");
        assertThatThrownBy(() -> jdbc.sql(partenza).param("id", conto).param("importo", 100)
                .param("data", INIZIO.plusDays(5)).param("motivo", "Data sbagliata")
                .param("utente", prova.idAmministratore()).query().singleRow())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("registrazioni dal");

        jdbc.sql(partenza).param("id", conto).param("importo", 80).param("data", INIZIO.minusDays(3))
                .param("motivo", "Estratto conto").param("utente", prova.idAmministratore()).query().singleRow();

        // Il saldo si ricalcola: 80 di partenza + 25 di entrata
        assertThat(prova.saldo(conto)).isEqualByComparingTo("105.00");
        assertThat(jdbc.sql("SELECT importo_prima || '>' || importo_dopo FROM correzioni_partenza WHERE conto_id = :id")
                .param("id", conto).query(String.class).single()).isEqualTo("100.00>80.00");
        // Il nome invece l'app lo cambia direttamente
        jdbc.sql("UPDATE conti SET nome = nome || ' rinominato' WHERE id = :id").param("id", conto).update();
    }

    @Test
    void iMovimentiNonSiCancellano() {
        long movimento = entrata(prova.nuovaCoppia("0").cassa());

        assertThatThrownBy(() -> jdbc.sql("DELETE FROM movimenti WHERE id = :id").param("id", movimento).update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void importoEContiNonSiModificanoLaDescrizioneSi() {
        long movimento = entrata(prova.nuovaCoppia("0").cassa());

        assertThatThrownBy(() -> jdbc.sql("UPDATE movimenti SET importo = 1 WHERE id = :id")
                .param("id", movimento).update())
                .isInstanceOf(DataAccessException.class);

        jdbc.sql("UPDATE movimenti SET descrizione = 'Corretta' WHERE id = :id").param("id", movimento).update();
    }

    @Test
    void loStornoDeveEssereLOppostoEsattoDelMovimento() {
        long movimento = entrata(prova.nuovaCoppia("0").cassa());
        String storno = """
                INSERT INTO movimenti (data, importo, conto_da, conto_a, categoria_id, descrizione,
                                       storno_di, registrato_da)
                SELECT data, :importo, conto_da, conto_a, categoria_id, 'Storno di prova', id, registrato_da
                FROM movimenti WHERE id = :id
                """;

        assertThatThrownBy(() -> jdbc.sql(storno).param("importo", new BigDecimal("-1.00"))
                .param("id", movimento).update())
                .isInstanceOf(DataAccessException.class);

        int righe = jdbc.sql(storno).param("importo", new BigDecimal("-25.00")).param("id", movimento).update();
        assertThat(righe).isEqualTo(1);
    }
}
