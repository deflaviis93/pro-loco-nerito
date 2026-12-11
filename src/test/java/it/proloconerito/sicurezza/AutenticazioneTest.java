package it.proloconerito.sicurezza;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.logout;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

/** Login con l'amministratore creato all'avvio dai dati di application-test.yaml. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class AutenticazioneTest {

    private static final String PASSWORD = "password-di-prova";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AmministratoreIniziale amministratoreIniziale;

    @Test
    void senzaLoginSiFinisceSullaPaginaDiAccesso() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void paginaDiAccessoRisorseEHealthSonoPubbliche() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk());
        mvc.perform(get("/webjars/bootstrap/dist/css/bootstrap.min.css")).andExpect(status().isOk());
        mvc.perform(get("/css/app.css")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void lAmministratoreEntraConIPermessiDeiSuoiRuoli() throws Exception {
        mvc.perform(formLogin().user("Admin-Test").password(PASSWORD))
                .andExpect(redirectedUrl("/"))
                .andExpect(authenticated().withAuthentication(auth -> assertThat(auth.getAuthorities())
                        .extracting(GrantedAuthority::getAuthority)
                        // AMMINISTRATORE: tutto
                        .contains("UTENTI_GESTIONE", "CASSA_LETTURA", "CONTO_CASSA", "CONTO_BANCA", "PUNTO_INCONTRO",
                                  "EVENTI_GESTIONE", "SOCI_LETTURA", "SOCI_SCRITTURA", "DOCUMENTI_LETTURA",
                                  "DOCUMENTI_RISERVATI", "DOCUMENTI_CARICA")
                        .doesNotContain("VERBALI_SCRITTURA", "CASSA_SCRITTURA", "CASSA_SERALE")));
    }

    @Test
    void ilPrincipalPortaIRuoliDaMostrareNelMenu() throws Exception {
        mvc.perform(formLogin().user("Admin-Test").password(PASSWORD))
                .andExpect(authenticated().withAuthentication(auth -> assertThat(
                        ((UtenteAutenticato) auth.getPrincipal()).getRuoliLeggibili())
                        .isEqualTo("Amministratore")));
        assertThat(UtenteAutenticato.leggibile("VICEPRESIDENTE")).isEqualTo("Vicepresidente");
    }

    @Test
    void siEntraAncheConLEmailESenzaBadareAlleMaiuscole() throws Exception {
        mvc.perform(formLogin().user("ADMIN@test.local").password(PASSWORD))
                .andExpect(authenticated());
        mvc.perform(formLogin().user("admin-test").password(PASSWORD))
                .andExpect(authenticated());
    }

    @Test
    void passwordSbagliataTornaAlLoginConErrore() throws Exception {
        mvc.perform(formLogin().user("Admin-Test").password("sbagliata"))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
    }

    @Test
    void utenteInesistenteTornaAlLoginConErrore() throws Exception {
        mvc.perform(formLogin().user("nessuno").password(PASSWORD))
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
    }

    @Test
    void logoutRiportaAlLogin() throws Exception {
        mvc.perform(logout()).andExpect(redirectedUrl("/login?logout"));
    }

    @Test
    void lAmministratoreVieneCreatoUnaVoltaSola() throws Exception {
        amministratoreIniziale.run(null);

        // Gli altri test aggiungono soci: si conta solo l'amministratore
        long amministratori = jdbc.sql("SELECT count(*) FROM utenti WHERE lower(username) = 'admin-test'")
                .query(Long.class).single();
        assertThat(amministratori).isEqualTo(1);
    }

    @Test
    void laPasswordESalvataComeHashBcrypt() {
        String hash = jdbc.sql("SELECT password_hash FROM utenti WHERE username = 'Admin-Test'")
                .query(String.class).single();
        assertThat(hash).startsWith("{bcrypt}").doesNotContain(PASSWORD);
    }
}
