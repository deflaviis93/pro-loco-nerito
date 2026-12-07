package it.proloconerito.soci;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.email.EmailDiProva;
import it.proloconerito.sicurezza.UtenteAutenticato;

/** Elenco, inserimento e modifica dei soci, e chi può toccare email e accesso. Dati inventati. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, SociDiProva.class})
class SociWebTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    SociDiProva prova;

    @Autowired
    SociRepository soci;

    @Autowired
    EmailDiProva email;

    @Autowired
    JdbcClient jdbc;

    private UtenteAutenticato utente(String... permessi) {
        Set<GrantedAuthority> authorities = Arrays.stream(permessi)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toSet());
        return new UtenteAutenticato(prova.idAmministratore(), "prova", "Utente", "Di Prova", null, authorities);
    }

    private static MockHttpServletRequestBuilder nuovoSocio(String nome, String email, String codiceFiscale) {
        return post("/soci").with(csrf())
                .param("nome", nome).param("cognome", "Inventato")
                .param("email", email).param("codiceFiscale", codiceFiscale)
                .param("dataAmmissione", "2027-01-01");
    }

    @Test
    void senzaPermessiNonSiVedonoISoci() throws Exception {
        mvc.perform(get("/soci").with(user(utente("DOCUMENTI_LETTURA")))).andExpect(status().isForbidden());
        mvc.perform(get("/soci/nuovo").with(user(utente("SOCI_LETTURA")))).andExpect(status().isForbidden());
        mvc.perform(nuovoSocio("Aldo", prova.emailNuova(), "").with(user(utente("SOCI_LETTURA"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void conLaLetturaSiConsultanoElencoEDettaglio() throws Exception {
        String indirizzo = prova.emailNuova();
        long id = prova.nuovo(indirizzo);
        mvc.perform(get("/soci").param("q", indirizzo).with(user(utente("SOCI_LETTURA"))))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(indirizzo)))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Nuovo socio"))));
        mvc.perform(get("/soci/" + id).with(user(utente("SOCI_LETTURA"))))
                .andExpect(status().isOk())
                .andExpect(model().attribute("puoGestireAccesso", false));
    }

    @Test
    void siInserisceUnSocioConCodiceFiscaleMaiuscoloEDatiPuliti() throws Exception {
        String indirizzo = prova.emailNuova();
        String cf = SociDiProva.codiceFiscale();
        mvc.perform(nuovoSocio("  Bruna ", indirizzo, cf.toLowerCase()).param("provincia", "te")
                        .with(user(utente("SOCI_SCRITTURA"))))
                .andExpect(status().is3xxRedirection());

        Socio s = soci.elenco(SociRepository.Filtro.SOCI, indirizzo).getFirst();
        assertThat(s.nome()).isEqualTo("Bruna");
        assertThat(s.codiceFiscale()).isEqualTo(cf);
        assertThat(s.provincia()).isEqualTo("TE");
        assertThat(s.telefono()).isNull();
        assertThat(s.statoAccesso()).isEqualTo(StatoAccesso.NESSUNO);
    }

    @Test
    void codiceFiscaleSbagliatoEDuplicatiVengonoRifiutati() throws Exception {
        String cf = SociDiProva.codiceFiscale();
        String indirizzo = prova.emailNuova();
        mvc.perform(nuovoSocio("Carla", indirizzo, cf).with(user(utente("SOCI_SCRITTURA"))))
                .andExpect(status().is3xxRedirection());

        mvc.perform(nuovoSocio("Carla", prova.emailNuova(), "RSSMRA85T10A562T").with(user(utente("SOCI_SCRITTURA"))))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "codiceFiscale"));
        mvc.perform(nuovoSocio("Carla", prova.emailNuova(), cf).with(user(utente("SOCI_SCRITTURA"))))
                .andExpect(model().attributeHasFieldErrors("form", "codiceFiscale"));
        mvc.perform(nuovoSocio("Carla", indirizzo.toUpperCase(), "").with(user(utente("SOCI_SCRITTURA"))))
                .andExpect(model().attributeHasFieldErrors("form", "email"));
        mvc.perform(nuovoSocio("", "non-una-email", "").param("cap", "123").with(user(utente("SOCI_SCRITTURA"))))
                .andExpect(model().attributeHasFieldErrors("form", "nome", "email", "cap"));
    }

    @Test
    void chiGestisceISociNonPuoCambiareLEmailDiChiHaUnRuolo() throws Exception {
        String indirizzo = prova.emailNuova();
        long tesoriere = prova.conPassword(indirizzo, "{noop}x", "TESORIERE");

        mvc.perform(post("/soci/" + tesoriere).with(csrf()).with(user(utente("SOCI_SCRITTURA")))
                        .param("nome", "Socio").param("cognome", "Furbo").param("email", prova.emailNuova()))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "email"));
        mvc.perform(post("/soci/" + tesoriere + "/accesso").with(csrf()).with(user(utente("SOCI_SCRITTURA")))
                        .param("attivo", "false"))
                .andExpect(status().isForbidden());

        // Il resto dell'anagrafica sì
        mvc.perform(post("/soci/" + tesoriere).with(csrf()).with(user(utente("SOCI_SCRITTURA")))
                        .param("nome", "Socio").param("cognome", "Corretto").param("email", indirizzo))
                .andExpect(status().is3xxRedirection());
        assertThat(soci.trova(tesoriere).orElseThrow().cognome()).isEqualTo("Corretto");

        // L'amministratore sì
        String nuovo = prova.emailNuova();
        mvc.perform(post("/soci/" + tesoriere).with(csrf()).with(user(utente("UTENTI_GESTIONE")))
                        .param("nome", "Socio").param("cognome", "Corretto").param("email", nuovo))
                .andExpect(status().is3xxRedirection());
        assertThat(soci.trova(tesoriere).orElseThrow().email()).isEqualTo(nuovo);
    }

    @Test
    void siInvitaUnSocioERiceveIlRuoloSocio() throws Exception {
        String indirizzo = prova.emailNuova();
        long id = prova.nuovo(indirizzo);

        mvc.perform(post("/soci/" + id + "/invito").with(csrf()).with(user(utente("SOCI_SCRITTURA"))))
                .andExpect(status().is3xxRedirection());

        assertThat(email.ultimaPer(indirizzo).testo()).contains("/accesso/attiva?token=");
        Socio s = soci.trova(id).orElseThrow();
        assertThat(s.ruoli()).isEqualTo("SOCIO");
        assertThat(s.statoAccesso()).isEqualTo(StatoAccesso.INVITATO);
    }

    @Test
    void seLEmailNonParteNonRestaNulla() throws Exception {
        String indirizzo = prova.emailNuova();
        long id = prova.nuovo(indirizzo);
        email.guasto(true);
        try {
            mvc.perform(post("/soci/" + id + "/invito").with(csrf()).with(user(utente("SOCI_SCRITTURA"))))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash()
                            .attributeExists("errore"));
        } finally {
            email.guasto(false);
        }
        Socio s = soci.trova(id).orElseThrow();
        assertThat(s.ruoli()).isNull();
        assertThat(s.statoAccesso()).isEqualTo(StatoAccesso.NESSUNO);
    }

    @Test
    void laCessazioneToglieDallElencoDeiSoci() throws Exception {
        String indirizzo = prova.emailNuova();
        long id = prova.nuovo(indirizzo);
        mvc.perform(post("/soci/" + id).with(csrf()).with(user(utente("SOCI_SCRITTURA")))
                        .param("nome", "Socio").param("cognome", "Uscente").param("email", indirizzo)
                        .param("dataAmmissione", "2020-01-01").param("dataCessazione", "2021-01-01"))
                .andExpect(status().is3xxRedirection());

        assertThat(soci.elenco(SociRepository.Filtro.SOCI, indirizzo)).isEmpty();
        assertThat(soci.elenco(SociRepository.Filtro.CESSATI, indirizzo)).hasSize(1);
        // E non si può invitare
        mvc.perform(post("/soci/" + id + "/invito").with(csrf()).with(user(utente("SOCI_SCRITTURA"))));
        assertThat(email.nessunaPer(indirizzo)).isTrue();
    }

    @Test
    void ilSocioNonSiCancella() {
        long id = prova.nuovo(prova.emailNuova());
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                jdbc.sql("DELETE FROM utenti WHERE id = :id").param("id", id).update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
}
