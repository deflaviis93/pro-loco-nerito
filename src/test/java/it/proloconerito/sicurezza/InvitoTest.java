package it.proloconerito.sicurezza;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.email.EmailDiProva;
import it.proloconerito.soci.SociDiProva;

/** Dal link dell'invito (o del reset) alla password, fino al login vero. Dati inventati. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, SociDiProva.class})
class InvitoTest {

    private static final String PASSWORD = "una frase lunga di prova";

    @Autowired
    MockMvc mvc;

    @Autowired
    Accessi accessi;

    @Autowired
    SociDiProva prova;

    @Autowired
    EmailDiProva email;

    @Autowired
    JdbcClient jdbc;

    private String invita(String indirizzo) {
        long id = prova.nuovo(indirizzo);
        accessi.invita(id, prova.idAmministratore());
        return email.tokenPer(indirizzo);
    }

    private org.springframework.test.web.servlet.ResultActions scegli(String azione, String token, String password,
                                                                      String conferma) throws Exception {
        return mvc.perform(post("/accesso/" + azione).with(csrf())
                .param("token", token).param("password", password).param("conferma", conferma));
    }

    @Test
    void lInvitatoSceglieLaPasswordEdEntraConLEmailComeSocio() throws Exception {
        String indirizzo = prova.emailNuova();
        String token = invita(indirizzo);

        // Prima di accettare non entra
        mvc.perform(get("/accesso/attiva").param("token", token))
                .andExpect(status().isOk())
                .andExpect(model().attribute("nome", "Socio"));

        scegli("attiva", token, PASSWORD, PASSWORD).andExpect(redirectedUrl("/login"));

        mvc.perform(formLogin().user(indirizzo.toUpperCase()).password(PASSWORD))
                .andExpect(authenticated().withAuthentication(auth -> assertThat(auth.getAuthorities())
                        .extracting(GrantedAuthority::getAuthority)
                        .contains("DOCUMENTI_LETTURA")
                        .doesNotContain("SOCI_LETTURA", "CASSA_LETTURA", "UTENTI_GESTIONE")));

        // Il link vale una volta sola
        scegli("attiva", token, "un'altra password lunga", "un'altra password lunga")
                .andExpect(status().isOk())
                .andExpect(model().attribute("nome", (Object) null));
    }

    @Test
    void passwordCortaODiverseVengonoRifiutate() throws Exception {
        String token = invita(prova.emailNuova());
        scegli("attiva", token, "corta", "corta")
                .andExpect(model().attributeHasFieldErrors("form", "password"));
        scegli("attiva", token, PASSWORD, PASSWORD + "!")
                .andExpect(model().attributeHasFieldErrors("form", "conferma"));
    }

    @Test
    void ilLinkScadutoNonVale() throws Exception {
        String indirizzo = prova.emailNuova();
        String token = invita(indirizzo);
        jdbc.sql("UPDATE token_utente SET scade_il = now() - interval '1 minute' WHERE token_hash = :h")
                .param("h", TokenUtenti.hash(token)).update();

        scegli("attiva", token, PASSWORD, PASSWORD).andExpect(model().attribute("nome", (Object) null));
        mvc.perform(formLogin().user(indirizzo).password(PASSWORD)).andExpect(unauthenticated());
    }

    @Test
    void unNuovoInvitoAnnullaIlPrecedente() throws Exception {
        String indirizzo = prova.emailNuova();
        long id = prova.nuovo(indirizzo);
        accessi.invita(id, prova.idAmministratore());
        String primo = email.tokenPer(indirizzo);
        accessi.invita(id, prova.idAmministratore());
        String secondo = email.tokenPer(indirizzo);

        mvc.perform(get("/accesso/attiva").param("token", primo)).andExpect(model().attribute("nome", (Object) null));
        mvc.perform(get("/accesso/attiva").param("token", secondo)).andExpect(model().attribute("nome", "Socio"));
    }

    @Test
    void ilTokenDiInvitoNonServePerIlResetENonEScrittoInChiaro() throws Exception {
        String token = invita(prova.emailNuova());
        mvc.perform(get("/accesso/reimposta").param("token", token)).andExpect(model().attribute("nome", (Object) null));
        assertThat(jdbc.sql("SELECT count(*) FROM token_utente WHERE token_hash = :t").param("t", token)
                .query(Long.class).single()).isZero();
    }

    @Test
    void conLaPasswordDimenticataArrivaIlLinkPerCambiarla() throws Exception {
        String indirizzo = prova.emailNuova();
        String token = invita(indirizzo);
        scegli("attiva", token, PASSWORD, PASSWORD);

        mvc.perform(post("/accesso/password-dimenticata").with(csrf()).param("email", indirizzo))
                .andExpect(redirectedUrl("/accesso/password-dimenticata"));
        assertThat(email.ultimaPer(indirizzo).testo()).contains("/accesso/reimposta?token=");

        String nuova = "la nuova frase di prova";
        scegli("reimposta", email.tokenPer(indirizzo), nuova, nuova).andExpect(redirectedUrl("/login"));
        mvc.perform(formLogin().user(indirizzo).password(PASSWORD)).andExpect(unauthenticated());
        mvc.perform(formLogin().user(indirizzo).password(nuova)).andExpect(authenticated());
    }

    @Test
    void laPasswordDimenticataNonRivelaChiERegistrato() throws Exception {
        String sconosciuto = prova.emailNuova();
        mvc.perform(post("/accesso/password-dimenticata").with(csrf()).param("email", sconosciuto))
                .andExpect(redirectedUrl("/accesso/password-dimenticata"));
        assertThat(email.nessunaPer(sconosciuto)).isTrue();
    }

    @Test
    void chiEDisabilitatoOCessatoNonEntra() throws Exception {
        String uno = prova.emailNuova();
        scegli("attiva", invita(uno), PASSWORD, PASSWORD);
        String due = prova.emailNuova();
        scegli("attiva", invita(due), PASSWORD, PASSWORD);
        mvc.perform(formLogin().user(uno).password(PASSWORD)).andExpect(authenticated());

        jdbc.sql("UPDATE utenti SET attivo = false WHERE email = :e").param("e", uno).update();
        jdbc.sql("UPDATE utenti SET data_cessazione = current_date WHERE email = :e").param("e", due).update();

        mvc.perform(formLogin().user(uno).password(PASSWORD)).andExpect(unauthenticated());
        mvc.perform(formLogin().user(due).password(PASSWORD)).andExpect(unauthenticated());
    }

    @Test
    void lePagineDiAccessoSonoPubbliche() throws Exception {
        mvc.perform(get("/accesso/password-dimenticata")).andExpect(status().isOk());
        mvc.perform(get("/accesso/attiva").param("token", "inventato")).andExpect(status().isOk());
    }
}
