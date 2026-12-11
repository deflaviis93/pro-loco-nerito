package it.proloconerito.sicurezza;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.soci.SociDiProva;

/** I ruoli li assegna solo chi ha UTENTI_GESTIONE, e qualcuno deve restare a gestirli. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, SociDiProva.class})
class RuoliTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    SociDiProva prova;

    @Autowired
    RuoliRepository ruoli;

    private UtenteAutenticato utente(long id, String... permessi) {
        Set<GrantedAuthority> authorities = Arrays.stream(permessi)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toSet());
        return new UtenteAutenticato(id, "prova", "Utente", "Di Prova", null, authorities);
    }

    @Test
    void chiGestisceISociNonAssegnaRuoli() throws Exception {
        long socio = prova.nuovo(prova.emailNuova(), "SOCIO");
        var segretario = utente(prova.idAmministratore(), "SOCI_LETTURA", "SOCI_SCRITTURA");
        mvc.perform(get("/utenti/" + socio + "/ruoli").with(user(segretario))).andExpect(status().isForbidden());
        mvc.perform(post("/utenti/" + socio + "/ruoli").with(csrf()).with(user(segretario))
                .param("ruolo", "TESORIERE")).andExpect(status().isForbidden());
        assertThat(ruoli.diUtente(socio)).containsExactly("SOCIO");
    }

    @Test
    void lAmministratoreAssegnaIRuoli() throws Exception {
        long socio = prova.nuovo(prova.emailNuova(), "SOCIO");
        var admin = utente(prova.idAmministratore(), "UTENTI_GESTIONE");
        mvc.perform(get("/utenti/" + socio + "/ruoli").with(user(admin))).andExpect(status().isOk());
        mvc.perform(post("/utenti/" + socio + "/ruoli").with(csrf()).with(user(admin))
                        .param("ruolo", "SOCIO").param("ruolo", "CONSIGLIERE"))
                .andExpect(status().is3xxRedirection());
        assertThat(ruoli.diUtente(socio)).containsExactlyInAnyOrder("SOCIO", "CONSIGLIERE");

        mvc.perform(post("/utenti/" + socio + "/ruoli").with(csrf()).with(user(admin)).param("ruolo", "INVENTATO"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void lAmministratoreNonSiToglieDaSoloLaGestione() throws Exception {
        long id = prova.idAmministratore();
        mvc.perform(post("/utenti/" + id + "/ruoli").with(csrf()).with(user(utente(id, "UTENTI_GESTIONE")))
                        .param("ruolo", "TESORIERE"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("errore"));
        assertThat(ruoli.diUtente(id)).contains("AMMINISTRATORE");
    }

    @Test
    void nonSiTogliePerUltimoAdmin() throws Exception {
        // Un altro amministratore (senza password: non conta) prova a togliere AMMINISTRATORE all'unico vero
        long altro = prova.nuovo(prova.emailNuova(), "AMMINISTRATORE");
        long admin = prova.idAmministratore();
        mvc.perform(post("/utenti/" + admin + "/ruoli").with(csrf()).with(user(utente(altro, "UTENTI_GESTIONE")))
                        .param("ruolo", "TESORIERE"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("errore"));
        assertThat(ruoli.diUtente(admin)).contains("AMMINISTRATORE");
    }

    @Test
    void ogniRuoloHaIPermessiDecisi() {
        Set<String> tutti = Set.of("CASSA_LETTURA", "CONTO_CASSA", "CONTO_BANCA", "PUNTO_INCONTRO", "EVENTI_GESTIONE",
                "SOCI_LETTURA", "SOCI_SCRITTURA", "DOCUMENTI_LETTURA", "DOCUMENTI_RISERVATI", "DOCUMENTI_CARICA",
                "UTENTI_GESTIONE");
        Set<String> consultazione = Set.of("CASSA_LETTURA", "SOCI_LETTURA", "DOCUMENTI_LETTURA", "DOCUMENTI_RISERVATI");

        assertThat(permessiDi("AMMINISTRATORE")).isEqualTo(tutti);
        assertThat(permessiDi("PRESIDENTE")).isEqualTo(tutti);
        assertThat(permessiDi("TESORIERE")).containsExactlyInAnyOrder("CASSA_LETTURA", "CONTO_CASSA", "CONTO_BANCA",
                "PUNTO_INCONTRO", "EVENTI_GESTIONE", "SOCI_LETTURA", "DOCUMENTI_LETTURA", "DOCUMENTI_RISERVATI");
        assertThat(permessiDi("VICEPRESIDENTE")).isEqualTo(consultazione);
        assertThat(permessiDi("SEGRETARIO")).containsExactlyInAnyOrder("CASSA_LETTURA", "SOCI_LETTURA",
                "SOCI_SCRITTURA", "DOCUMENTI_LETTURA", "DOCUMENTI_RISERVATI", "DOCUMENTI_CARICA");
        assertThat(permessiDi("CONSIGLIERE")).isEqualTo(consultazione);
        assertThat(permessiDi("SOCIO")).containsExactly("DOCUMENTI_LETTURA");
        assertThat(ruoli.tutti()).extracting(RuoliRepository.Ruolo::codice).containsExactly("PRESIDENTE",
                "VICEPRESIDENTE", "SEGRETARIO", "TESORIERE", "CONSIGLIERE", "AMMINISTRATORE", "SOCIO");
    }

    private Set<String> permessiDi(String ruolo) {
        String elenco = ruoli.tutti().stream().filter(r -> r.codice().equals(ruolo)).findFirst().orElseThrow().permessi();
        return elenco == null ? Set.of() : Set.of(elenco.split(", "));
    }
}
