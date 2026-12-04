package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static it.proloconerito.cassa.CassaDiProva.PERMESSO_CASSA;
import static it.proloconerito.cassa.CassaDiProva.movimento;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import it.proloconerito.TestcontainersConfiguration;

/** Eventi e voci fino al database. Nomi e importi inventati. */
@SpringBootTest
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CassaDiProva.class})
class EventiTest {

    @Autowired
    MovimentiService movimenti;

    @Autowired
    EventiService servizio;

    @Autowired
    EventiRepository eventi;

    @Autowired
    CategorieRepository categorie;

    @Autowired
    CassaDiProva prova;

    @Autowired
    JdbcClient jdbc;

    private long raccolta() {
        return categorie.idObbligatorio("Raccolta fondi");
    }

    private long speseEventi() {
        return categorie.idObbligatorio("Spese per eventi");
    }

    private MovimentoForm conDestinazione(MovimentoForm form, String destinazione) {
        form.setDestinazione(destinazione);
        return form;
    }

    private long cassaConStoria() {
        // Conto aperto un anno fa: si possono registrare movimenti dell'anno scorso
        return prova.nuovoConto("Cassa eventi " + UUID.randomUUID(), PERMESSO_CASSA, "0", null,
                LocalDate.now().minusYears(1).withDayOfYear(1));
    }

    @Test
    void ilFondoVincolatoSiPortaAvantiNegliAnniEHaIlBilancioPerVoce() {
        long cassa = cassaConStoria();
        long natale = prova.nuovoEvento("Natale", true);
        long carretto = prova.nuovaVoce(natale, "Carretto bevande");
        long fuoco = prova.nuovaVoce(natale, "Fuoco");
        long utente = prova.idAmministratore();
        Conto c = prova.conto(cassa);
        LocalDate annoScorso = LocalDate.now().minusYears(1).withMonth(12).withDayOfMonth(20);
        LocalDate oggi = LocalDate.now();

        // L'anno scorso: raccolti 500, spesi 200 per il fuoco → avanzano 300
        movimenti.registra(c, TipoMovimento.ENTRATA, conDestinazione(movimento(annoScorso, "500.00", raccolta(), null, null), "" + natale), utente);
        movimenti.registra(c, TipoMovimento.SPESA, conDestinazione(movimento(annoScorso, "200.00", speseEventi(), null, "Legna"), natale + "-" + fuoco), utente);
        // Quest'anno: carretto incassa 250 e spende 180
        movimenti.registra(c, TipoMovimento.ENTRATA, conDestinazione(movimento(oggi, "250.00", categorie.idObbligatorio("Incasso bar"), null, null), natale + "-" + carretto), utente);
        movimenti.registra(c, TipoMovimento.SPESA, conDestinazione(movimento(oggi, "180.00", categorie.idObbligatorio("Acquisto bevande e snack"), null, null), natale + "-" + carretto), utente);

        var b = servizio.bilancio(eventi.trova(natale).orElseThrow(), null);
        assertThat(b.anno()).isEqualTo(oggi.getYear());
        assertThat(b.riportato()).isEqualByComparingTo("300.00");
        assertThat(b.entrate()).isEqualByComparingTo("250.00");
        assertThat(b.uscite()).isEqualByComparingTo("180.00");
        assertThat(b.saldoFine()).isEqualByComparingTo("370.00");
        assertThat(b.disponibile()).isEqualByComparingTo("550.00");
        assertThat(b.voci()).singleElement().satisfies(v -> {
            assertThat(v.nome()).isEqualTo("Carretto bevande");
            assertThat(v.risultato()).isEqualByComparingTo("70.00");
        });
        assertThat(b.precedente()).isEqualTo(oggi.getYear() - 1);

        var scorso = servizio.bilancio(eventi.trova(natale).orElseThrow(), oggi.getYear() - 1);
        assertThat(scorso.riportato()).isEqualByComparingTo("0");
        assertThat(scorso.voci()).hasSize(2);  // fuoco e "senza voce"
        assertThat(scorso.voci()).anyMatch(v -> v.voceId() == null && v.entrate().compareTo(new java.math.BigDecimal("500")) == 0);

        // Il saldo positivo del fondo vincolato è tra i soldi vincolati
        assertThat(eventi.vincolati()).isGreaterThanOrEqualTo(new java.math.BigDecimal("370.00"));
    }

    @Test
    void destinazioniNonValideVengonoRifiutate() {
        var coppia = prova.nuovaCoppia("0");
        Conto cassa = prova.conto(coppia.cassa());
        long natale = prova.nuovoEvento("Natale", true);
        long altro = prova.nuovoEvento("Sagra", false);
        long voceAltro = prova.nuovaVoce(altro, "Stand");

        assertThat(movimenti.controlla(cassa, TipoMovimento.SPESA,
                conDestinazione(movimento(INIZIO.plusDays(1), "5.00", speseEventi(), null, null), natale + "-" + voceAltro)))
                .anyMatch(p -> p.contains("non sono più disponibili"));
        assertThat(movimenti.controlla(cassa, TipoMovimento.GIROCONTO,
                conDestinazione(movimento(INIZIO.plusDays(1), "5.00", null, coppia.puntoIncontro(), null), "" + natale)))
                .anyMatch(p -> p.contains("niente evento"));
        assertThat(movimenti.controlla(cassa, TipoMovimento.SPESA,
                conDestinazione(movimento(INIZIO.plusDays(1), "5.00", speseEventi(), null, null), "boh")))
                .anyMatch(p -> p.contains("destinati"));
    }

    // ----- regole del database -----

    private long spesa(long conto, Long evento, Long voce) {
        return jdbc.sql("""
                INSERT INTO movimenti (data, importo, conto_da, categoria_id, evento_id, voce_id, registrato_da)
                VALUES (:data, 10, :conto, :cat, :evento, :voce, :utente) RETURNING id
                """)
                .param("data", INIZIO.plusDays(1)).param("conto", conto).param("cat", speseEventi())
                .param("evento", evento).param("voce", voce).param("utente", prova.idAmministratore())
                .query(Long.class).single();
    }

    @Test
    void laVoceDeveEssereDellEventoDelMovimento() {
        long cassa = prova.nuovaCoppia("100.00").cassa();
        long natale = prova.nuovoEvento("Natale", true);
        long sagra = prova.nuovoEvento("Sagra", false);
        long stand = prova.nuovaVoce(sagra, "Stand");

        assertThatThrownBy(() -> spesa(cassa, natale, stand)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> spesa(cassa, null, stand)).isInstanceOf(DataAccessException.class);
        spesa(cassa, sagra, stand);
    }

    @Test
    void giroContiSenzaEventoEdEventiArchiviatiNonSiUsano() {
        var coppia = prova.nuovaCoppia("100.00");
        long natale = prova.nuovoEvento("Natale", true);

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO movimenti (data, importo, conto_da, conto_a, evento_id, registrato_da)
                VALUES (:data, 10, :da, :a, :evento, :utente)
                """)
                .param("data", INIZIO.plusDays(1)).param("da", coppia.cassa()).param("a", coppia.puntoIncontro())
                .param("evento", natale).param("utente", prova.idAmministratore()).update())
                .isInstanceOf(DataAccessException.class);

        jdbc.sql("UPDATE eventi SET attivo = false WHERE id = :id").param("id", natale).update();
        assertThatThrownBy(() -> spesa(coppia.cassa(), natale, null))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("archiviato");
    }

    @Test
    void lEventoSiCorreggeMaNonSuGliStorni() {
        long cassa = prova.nuovaCoppia("100.00").cassa();
        long natale = prova.nuovoEvento("Natale", true);
        long sagra = prova.nuovoEvento("Sagra", false);
        long id = spesa(cassa, natale, null);

        // Correzione dell'evento: permessa all'utente dell'app
        jdbc.sql("UPDATE movimenti SET evento_id = :e WHERE id = :id").param("e", sagra).param("id", id).update();

        // Lo storno deve avere lo stesso evento dell'originale
        String storno = """
                INSERT INTO movimenti (data, importo, conto_da, categoria_id, evento_id, storno_di, registrato_da)
                SELECT data, -importo, conto_da, categoria_id, :evento, id, registrato_da FROM movimenti WHERE id = :id
                """;
        assertThatThrownBy(() -> jdbc.sql(storno).param("evento", natale).param("id", id).update())
                .isInstanceOf(DataAccessException.class);
        jdbc.sql(storno).param("evento", sagra).param("id", id).update();

        // Su un movimento stornato l'evento non si cambia più
        assertThatThrownBy(() -> jdbc.sql("UPDATE movimenti SET evento_id = :e WHERE id = :id")
                .param("e", natale).param("id", id).update())
                .isInstanceOf(DataAccessException.class);
        // Eventi e voci non si cancellano
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM eventi WHERE id = :id").param("id", natale).update())
                .isInstanceOf(DataAccessException.class);
    }
}
