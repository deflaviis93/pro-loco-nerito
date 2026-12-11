package it.proloconerito.sicurezza;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import jakarta.servlet.http.Cookie;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.soci.SociDiProva;

/** "Ricordami": si rientra col solo cookie, finché non si esce, si cambia password o si viene disabilitati. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, SociDiProva.class})
class RicordamiTest {

    private static final String PASSWORD = "password di prova del socio";

    @Autowired
    MockMvc mvc;

    @Autowired
    SociDiProva prova;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    Accessi accessi;

    private Cookie entra(String email, boolean ricordami) throws Exception {
        var richiesta = post("/login").with(csrf()).param("username", email).param("password", PASSWORD);
        if (ricordami) {
            richiesta.param("ricordami", "on");
        }
        var risposta = mvc.perform(richiesta).andExpect(redirectedUrl("/")).andReturn().getResponse();
        return risposta.getCookie("ricordami");
    }

    private long socio(String email) {
        return prova.conPassword(email, encoder.encode(PASSWORD), "SOCIO");
    }

    @Test
    void conIlCookieSiRientraSenzaPassword() throws Exception {
        String email = prova.emailNuova();
        socio(email);
        Cookie cookie = entra(email, true);
        assertThat(cookie).isNotNull();
        assertThat(cookie.getMaxAge()).isEqualTo((int) SicurezzaConfig.DURATA_RICORDAMI.toSeconds());
        assertThat(cookie.isHttpOnly()).isTrue();

        // Nuova visita, senza sessione: basta il cookie
        mvc.perform(get("/profilo").cookie(cookie)).andExpect(status().isOk());
    }

    @Test
    void senzaLaSpuntaNienteCookie() throws Exception {
        String email = prova.emailNuova();
        socio(email);
        assertThat(entra(email, false)).isNull();
    }

    @Test
    void chiEDisabilitatoNonRientraColCookie() throws Exception {
        String email = prova.emailNuova();
        long id = socio(email);
        Cookie cookie = entra(email, true);
        jdbc.sql("UPDATE utenti SET attivo = false WHERE id = :id").param("id", id).update();

        mvc.perform(get("/profilo").cookie(cookie)).andExpect(redirectedUrl("/login"));
    }

    @Test
    void cambiandoPasswordSiDimenticanoIDispositivi() throws Exception {
        String email = prova.emailNuova();
        long id = socio(email);
        Cookie cookie = entra(email, true);
        accessi.cambiaPassword(id, PASSWORD, "una nuova frase segreta");

        mvc.perform(get("/profilo").cookie(cookie)).andExpect(redirectedUrl("/login"));
    }

    @Test
    void esciDaTuttiIDispositivi() throws Exception {
        String email = prova.emailNuova();
        socio(email);
        Cookie telefono = entra(email, true);
        Cookie computer = entra(email, true);

        var sessione = mvc.perform(get("/profilo").cookie(computer)).andReturn().getRequest().getSession();
        mvc.perform(post("/profilo/esci-ovunque").with(csrf()).session((org.springframework.mock.web.MockHttpSession) sessione))
                .andExpect(redirectedUrl("/login?logout"));

        mvc.perform(get("/profilo").cookie(telefono)).andExpect(redirectedUrl("/login"));
        assertThat(jdbc.sql("SELECT count(*) FROM persistent_logins WHERE username = :u").param("u", email)
                .query(Long.class).single()).isZero();
    }

    @Test
    void iFileStaticiNonToccanoIlCookie() throws Exception {
        String email = prova.emailNuova();
        socio(email);
        Cookie cookie = entra(email, true);
        // Due richieste in parallelo con lo stesso cookie: i file statici non lo consumano
        mvc.perform(get("/css/app.css").cookie(cookie)).andExpect(status().isOk());
        mvc.perform(get("/profilo").cookie(cookie)).andExpect(status().isOk());
    }
}
