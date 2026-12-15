package it.proloconerito.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import it.proloconerito.web.Navigazione.Menu;
import it.proloconerito.web.Navigazione.Voce;

/** Le voci del menu dai permessi: barra in basso (Home + 3) e "Altro", voce della pagina aperta. */
class NavigazioneTest {

    private static final Set<String> TESORIERE = Set.of("CASSA_LETTURA", "CONTO_CASSA", "CONTO_BANCA",
            "PUNTO_INCONTRO", "EVENTI_GESTIONE", "SOCI_LETTURA", "DOCUMENTI_LETTURA", "DOCUMENTI_RISERVATI");

    private static List<String> codici(List<Voce> voci) {
        return voci.stream().map(Voce::codice).toList();
    }

    @Test
    void ilTesoriereHaLaCassaNellaBarraEIlRestoInAltro() {
        Menu menu = Navigazione.menu(TESORIERE, "/");
        assertThat(codici(menu.principali())).containsExactly("home", "conti", "punto-incontro", "eventi");
        assertThat(codici(menu.altre())).containsExactly("soci", "documenti");
        assertThat(menu.attiva()).isEqualTo("home");
        assertThat(menu.altroAttivo()).isFalse();
    }

    @Test
    void ilSocioVedeSoloHomeEDocumenti() {
        Menu menu = Navigazione.menu(Set.of("DOCUMENTI_LETTURA"), "/documenti/3");
        assertThat(codici(menu.principali())).containsExactly("home", "documenti");
        assertThat(menu.altre()).isEmpty();
        assertThat(menu.attiva()).isEqualTo("documenti");
        assertThat(menu.altroAttivo()).isFalse();
    }

    @Test
    void laVoceAttivaSegueLIndirizzo() {
        assertThat(Navigazione.menu(TESORIERE, "/cassa/conti/movimenti").attiva()).isEqualTo("conti");
        assertThat(Navigazione.menu(TESORIERE, "/cassa/movimenti/12").attiva()).isEqualTo("conti");
        assertThat(Navigazione.menu(TESORIERE, "/cassa/giustificativi").attiva()).isEqualTo("conti");
        assertThat(Navigazione.menu(TESORIERE, "/punto-incontro/1/conteggio").attiva()).isEqualTo("punto-incontro");
        assertThat(Navigazione.menu(TESORIERE, "/utenti/4/ruoli").attiva()).isEqualTo("soci");
        // Un prefisso che non è un percorso intero non conta
        assertThat(Navigazione.menu(TESORIERE, "/eventifoo").attiva()).isNull();
    }

    @Test
    void lePagineInAltroIlluminanoAltro() {
        assertThat(Navigazione.menu(TESORIERE, "/soci/4").altroAttivo()).isTrue();
        assertThat(Navigazione.menu(TESORIERE, "/profilo").altroAttivo()).isTrue();
        assertThat(Navigazione.menu(TESORIERE, "/eventi").altroAttivo()).isFalse();
    }
}
