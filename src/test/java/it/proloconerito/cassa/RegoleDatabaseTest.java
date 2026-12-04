package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static it.proloconerito.cassa.CassaDiProva.conteggio;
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
 * movimenti e conteggi non si cancellano e non si modificano, si storna;
 * i tre conti fissi ci sono sempre.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CassaDiProva.class})
class RegoleDatabaseTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ConteggioService conteggi;

    @Autowired
    CassaDiProva prova;

    /** Conteggio con incasso: restituisce l'id del conteggio. */
    private long conteggioConIncasso(CassaDiProva.Coppia conti) {
        conteggi.registra(conti.puntoIncontro(), conteggio(INIZIO.plusDays(1), "150.00", "3.00"),
                prova.idAmministratore());
        return jdbc.sql("SELECT id FROM chiusure_cassa WHERE conto_id = :c")
                .param("c", conti.puntoIncontro()).query(Long.class).single();
    }

    private long idMovimento(long chiusuraId) {
        return jdbc.sql("SELECT min(id) FROM movimenti WHERE chiusura_id = :c")
                .param("c", chiusuraId).query(Long.class).single();
    }

    @Test
    void iTreContiFissiCiSonoConIlLoroPermesso() {
        var fissi = jdbc.sql("SELECT codice || ':' || permesso FROM conti WHERE codice IS NOT NULL ORDER BY codice")
                .query(String.class).list();
        assertThat(fissi).containsExactly(
                "BANCA:CONTO_BANCA", "CASSA:CONTO_CASSA", "PUNTO_INCONTRO:CONTO_PUNTO_INCONTRO");
    }

    @Test
    void iContiFissiNonSiDisattivanoNonSiCancellanoENonCambianoCodice() {
        assertThatThrownBy(() -> jdbc.sql("UPDATE conti SET attivo = false WHERE codice = 'CASSA'").update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("UPDATE conti SET codice = 'BANCA' WHERE codice = 'CASSA'").update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("UPDATE conti SET permesso = 'CONTO_BANCA' WHERE codice = 'CASSA'").update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM conti WHERE codice = 'CASSA'").update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void nelPuntoIncontroEntrateEUsciteLeScriveSoloIlConteggio() {
        var conti = prova.nuovaCoppia("50.00");

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO movimenti (data, importo, conto_da, categoria_id, registrato_da)
                SELECT :data, 5, :conto, id, :utente FROM categorie WHERE nome = 'Altre uscite'
                """)
                .param("data", INIZIO.plusDays(1))
                .param("conto", conti.puntoIncontro())
                .param("utente", prova.idAmministratore())
                .update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("solo giroconti");
    }

    @Test
    void movimentiEConteggiNonSiCancellano() {
        long chiusura = conteggioConIncasso(prova.nuovaCoppia("50.00"));
        long movimento = idMovimento(chiusura);

        assertThatThrownBy(() -> jdbc.sql("DELETE FROM movimenti WHERE id = :id").param("id", movimento).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM chiusure_cassa WHERE id = :id").param("id", chiusura).update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void importoEContiNonSiModificanoLaDescrizioneSi() {
        long chiusura = conteggioConIncasso(prova.nuovaCoppia("50.00"));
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
    void unConteggioConSaldoRegistratoSbagliatoVieneRifiutato() {
        var conti = prova.nuovaCoppia("50.00");

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO chiusure_cassa (client_uuid, conto_id, data, saldo_registrato, banconote, monete,
                                            incasso, differenza, registrato_da)
                VALUES (gen_random_uuid(), :conto, :data, 10, 60, 0, 50, 0, :utente)
                """)
                .param("conto", conti.puntoIncontro())
                .param("data", INIZIO.plusDays(1))
                .param("utente", prova.idAmministratore())
                .update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void leBanconoteSonoMultipliDi5AncheNelDatabase() {
        var conti = prova.nuovaCoppia("50.00");

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO chiusure_cassa (client_uuid, conto_id, data, saldo_registrato, banconote, monete,
                                            incasso, differenza, registrato_da)
                VALUES (gen_random_uuid(), :conto, :data, 50, 52, 0, 2, 0, :utente)
                """)
                .param("conto", conti.puntoIncontro())
                .param("data", INIZIO.plusDays(1))
                .param("utente", prova.idAmministratore())
                .update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_chiusure_banconote_multiplo_5");
    }

    @Test
    void unConteggioSenzaIlSuoMovimentoNonQuadra() {
        var conti = prova.nuovaCoppia("50.00");

        // Saldo giusto ma nessun movimento di incasso: il controllo a fine transazione lo rifiuta
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO chiusure_cassa (client_uuid, conto_id, data, saldo_registrato, banconote, monete,
                                            incasso, differenza, registrato_da)
                VALUES (gen_random_uuid(), :conto, :data, 50, 60, 0, 10, 0, :utente)
                """)
                .param("conto", conti.puntoIncontro())
                .param("data", INIZIO.plusDays(1))
                .param("utente", prova.idAmministratore())
                .update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void loStornoDeveEssereLOppostoEsattoDelMovimento() {
        long chiusura = conteggioConIncasso(prova.nuovaCoppia("50.00"));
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
