package it.proloconerito.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.sicurezza.UtenteAutenticato;

/** La Home mostra le azioni rapide e il riepilogo solo a chi ha i permessi; il menu in basso segue i permessi. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class HomeTest {

    @Autowired
    MockMvc mvc;

    private static RequestPostProcessor con(String... permessi) {
        return user(new UtenteAutenticato(1, "prova", "Utente", "Di Prova", null,
                Arrays.stream(permessi).map(SimpleGrantedAuthority::new).collect(Collectors.toSet())));
    }

    @Test
    void ilTesoriereHaLeAzioniRapide() throws Exception {
        mvc.perform(get("/").with(con("CASSA_LETTURA", "CONTO_CASSA", "CONTO_BANCA", "PUNTO_INCONTRO")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Conteggio di chiusura")))
                .andExpect(content().string(containsString("href=\"/cassa/conti/spesa\"")))
                .andExpect(content().string(containsString("href=\"/cassa/conti/entrata\"")))
                .andExpect(content().string(containsString("href=\"/cassa/conti/giroconto\"")))
                .andExpect(content().string(containsString("Totale dei conti")))
                .andExpect(content().string(containsString("barra-basso")));
    }

    @Test
    void chiConsultaVedeIlRiepilogoMaNessunaAzione() throws Exception {
        mvc.perform(get("/").with(con("CASSA_LETTURA", "SOCI_LETTURA", "DOCUMENTI_LETTURA")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Totale dei conti")))
                .andExpect(content().string(not(containsString("Conteggio di chiusura"))))
                .andExpect(content().string(not(containsString("/cassa/conti/spesa"))));
    }

    @Test
    void ilSocioVedeLeSueSezioniENonLaCassa() throws Exception {
        mvc.perform(get("/").with(con("DOCUMENTI_LETTURA")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Totale dei conti"))))
                .andExpect(content().string(not(containsString("/cassa/"))))
                .andExpect(content().string(not(containsString("/punto-incontro"))))
                .andExpect(content().string(containsString("href=\"/documenti\"")));
    }

    @Test
    void laVoceDellaPaginaApertaEStaSegnata() throws Exception {
        mvc.perform(get("/documenti").with(con("DOCUMENTI_LETTURA")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/documenti\"")))
                .andExpect(content().string(containsString("aria-current=\"page\"")));
    }
}
