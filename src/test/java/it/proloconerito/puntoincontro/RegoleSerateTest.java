package it.proloconerito.puntoincontro;

import static it.proloconerito.puntoincontro.PuntoIncontroDiProva.INIZIO;
import static it.proloconerito.puntoincontro.PuntoIncontroDiProva.conteggio;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import it.proloconerito.TestcontainersConfiguration;

/**
 * Le regole del punto incontro che il database fa rispettare anche all'utente dell'app:
 * le serate non si cancellano e non si modificano (tranne la nota), sono in fila e il
 * versamento corrisponde alla sua entrata in cassa; i contanti di partenza si correggono
 * solo con la funzione che tiene lo storico (V11).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, PuntoIncontroDiProva.class})
class RegoleSerateTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    PuntoIncontroService servizio;

    @Autowired
    PuntoIncontroDiProva prova;

    private long serataRegistrata(long bar) {
        servizio.registra(bar, conteggio(INIZIO.plusDays(1), "150.00", "3.00", "100.00"), prova.idAmministratore());
        return jdbc.sql("SELECT id FROM serate WHERE cassetto_id = :c").param("c", bar).query(Long.class).single();
    }

    /** Inserimento diretto di una serata, senza passare dall'app. */
    private int inserisci(long bar, String inizio, String banconote, String versato, Long movimento) {
        return jdbc.sql("""
                INSERT INTO serate (client_uuid, cassetto_id, data, inizio, banconote, monete, versato,
                                    movimento_id, registrato_da)
                VALUES (gen_random_uuid(), :bar, :data, :inizio, :banconote, 0, :versato, :movimento, :utente)
                """)
                .param("bar", bar)
                .param("data", INIZIO.plusDays(1))
                .param("inizio", new java.math.BigDecimal(inizio))
                .param("banconote", new java.math.BigDecimal(banconote))
                .param("versato", new java.math.BigDecimal(versato))
                .param("movimento", movimento)
                .param("utente", prova.idAmministratore())
                .update();
    }

    @Test
    void ilPuntoIncontroCEConIlSuoPermessoEVersaInCassa() {
        String puntoIncontro = jdbc.sql("""
                SELECT k.permesso || ':' || c.codice FROM cassetti k JOIN conti c ON c.id = k.conto_versamento_id
                WHERE k.codice = 'PUNTO_INCONTRO'
                """).query(String.class).single();
        assertThat(puntoIncontro).isEqualTo("PUNTO_INCONTRO:CASSA");
    }

    @Test
    void leSerateNonSiCancellanoESiCorreggeSoloLaNota() {
        long serata = serataRegistrata(prova.nuovoCassetto("50.00"));

        assertThatThrownBy(() -> jdbc.sql("DELETE FROM serate WHERE id = :id").param("id", serata).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("UPDATE serate SET banconote = 0 WHERE id = :id").param("id", serata).update())
                .isInstanceOf(DataAccessException.class);
        jdbc.sql("UPDATE serate SET note = 'Nota aggiunta' WHERE id = :id").param("id", serata).update();
    }

    @Test
    void lInizioDellaSerataEQuelloCheEraRimasto() {
        long bar = prova.nuovoCassetto("50.00");

        assertThatThrownBy(() -> inserisci(bar, "10.00", "60.00", "0", null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("non coincidono");
        assertThat(inserisci(bar, "50.00", "60.00", "0", null)).isEqualTo(1);
    }

    @Test
    void unVersamentoSenzaLaSuaEntrataVieneRifiutato() {
        long bar = prova.nuovoCassetto("50.00");

        assertThatThrownBy(() -> inserisci(bar, "50.00", "60.00", "20.00", null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_serate_movimento");

        // Entrata con un importo diverso da quello versato
        long movimento = jdbc.sql("""
                INSERT INTO movimenti (data, importo, conto_a, categoria_id, registrato_da)
                SELECT :data, 15, k.conto_versamento_id, cat.id, :utente
                FROM cassetti k, categorie cat WHERE k.id = :bar AND cat.nome = 'Incasso bar'
                RETURNING id
                """)
                .param("data", INIZIO.plusDays(1)).param("bar", bar).param("utente", prova.idAmministratore())
                .query(Long.class).single();
        assertThatThrownBy(() -> inserisci(bar, "50.00", "60.00", "20.00", movimento))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("non corrisponde");
    }

    @Test
    void leBanconoteSonoMultipliDi5AncheNelDatabase() {
        long bar = prova.nuovoCassetto("50.00");

        assertThatThrownBy(() -> inserisci(bar, "50.00", "52.00", "0", null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_serate_banconote_multiplo_5");
    }

    @Test
    void iContantiDiPartenzaSiCorreggonoSoloConIlMotivoELoStorico() {
        long bar = prova.nuovoCassetto("50.00");
        long serata = serataRegistrata(bar);
        String partenza = "SELECT fn_imposta_partenza_cassetto(:id, :importo, :data, :motivo, :utente)";

        // L'app non li cambia direttamente
        assertThatThrownBy(() -> jdbc.sql("UPDATE cassetti SET contanti_iniziali = 60 WHERE id = :id")
                .param("id", bar).update())
                .isInstanceOf(DataAccessException.class);
        // Dopo la prima serata serve il motivo
        assertThatThrownBy(() -> jdbc.sql(partenza).param("id", bar).param("importo", 45).param("data", INIZIO)
                .param("motivo", " ").param("utente", prova.idAmministratore()).query().singleRow())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("motivo");
        // E la data non può venire dopo la prima serata
        assertThatThrownBy(() -> jdbc.sql(partenza).param("id", bar).param("importo", 50)
                .param("data", INIZIO.plusDays(5)).param("motivo", "Data sbagliata")
                .param("utente", prova.idAmministratore()).query().singleRow())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("serate contate dal");

        jdbc.sql(partenza).param("id", bar).param("importo", 45).param("data", INIZIO)
                .param("motivo", "Contanti ricontati").param("utente", prova.idAmministratore()).query().singleRow();

        // Cambiano inizio e incasso della prima serata, non quello che è rimasto
        var dopo = jdbc.sql("SELECT inizio, incasso, resta FROM serate WHERE id = :id").param("id", serata)
                .query().singleRow();
        assertThat((java.math.BigDecimal) dopo.get("inizio")).isEqualByComparingTo("45.00");
        assertThat((java.math.BigDecimal) dopo.get("incasso")).isEqualByComparingTo("108.00");
        assertThat((java.math.BigDecimal) dopo.get("resta")).isEqualByComparingTo("53.00");
        assertThat(jdbc.sql("SELECT motivo FROM correzioni_partenza WHERE cassetto_id = :id").param("id", bar)
                .query(String.class).single()).isEqualTo("Contanti ricontati");

        // Nessuno cambia lo storico o i cassetti
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM correzioni_partenza WHERE cassetto_id = :id")
                .param("id", bar).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM cassetti WHERE id = :id").param("id", bar).update())
                .isInstanceOf(DataAccessException.class);
    }
}
