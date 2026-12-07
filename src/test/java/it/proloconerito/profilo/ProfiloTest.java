package it.proloconerito.profilo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.soci.SociDiProva;
import it.proloconerito.soci.SociRepository;

/** Il profilo: ognuno vede e corregge solo sé stesso. Dati inventati. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, SociDiProva.class})
class ProfiloTest {

    private static final String PASSWORD = "password di prova del socio";

    @Autowired
    MockMvc mvc;

    @Autowired
    SociDiProva prova;

    @Autowired
    SociRepository soci;

    @Autowired
    PasswordEncoder encoder;

    private UtenteAutenticato socio(long id) {
        return new UtenteAutenticato(id, "socio", "Socio", "Di Prova", null,
                Set.of(new SimpleGrantedAuthority("DOCUMENTI_LETTURA")));
    }

    @Test
    void anchelSocioSempliceVedeIlSuoProfilo() throws Exception {
        long id = prova.nuovo(prova.emailNuova(), "SOCIO");
        mvc.perform(get("/profilo").with(user(socio(id))))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("s", "recapiti", "password"));
        mvc.perform(get("/profilo")).andExpect(status().is3xxRedirection());
    }

    @Test
    void siCorreggonoSoloIRecapiti() throws Exception {
        String email = prova.emailNuova();
        long id = prova.nuovo(email, "SOCIO");
        mvc.perform(post("/profilo/recapiti").with(csrf()).with(user(socio(id)))
                        .param("telefono", "333 0000000").param("cap", "00100").param("provincia", "rm")
                        // Campi che qui non si possono cambiare: ignorati
                        .param("email", "altra@example.org").param("nome", "Altro"))
                .andExpect(redirectedUrl("/profilo"));

        var s = soci.trova(id).orElseThrow();
        assertThat(s.telefono()).isEqualTo("333 0000000");
        assertThat(s.provincia()).isEqualTo("RM");
        assertThat(s.email()).isEqualTo(email);
        assertThat(s.nome()).isEqualTo("Socio");

        mvc.perform(post("/profilo/recapiti").with(csrf()).with(user(socio(id))).param("cap", "12"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("recapiti", "cap"));
    }

    @Test
    void siCambiaLaPasswordSoloConQuellaAttuale() throws Exception {
        String email = prova.emailNuova();
        long id = prova.conPassword(email, encoder.encode(PASSWORD), "SOCIO");
        String nuova = "la mia nuova frase segreta";

        mvc.perform(post("/profilo/password").with(csrf()).with(user(socio(id)))
                        .param("attuale", "sbagliata").param("nuova", nuova).param("conferma", nuova))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("password", "attuale"));
        mvc.perform(post("/profilo/password").with(csrf()).with(user(socio(id)))
                        .param("attuale", PASSWORD).param("nuova", "corta").param("conferma", "corta"))
                .andExpect(model().attributeHasFieldErrors("password", "nuova"));
        mvc.perform(post("/profilo/password").with(csrf()).with(user(socio(id)))
                        .param("attuale", PASSWORD).param("nuova", nuova).param("conferma", nuova + "x"))
                .andExpect(model().attributeHasFieldErrors("password", "conferma"));

        mvc.perform(post("/profilo/password").with(csrf()).with(user(socio(id)))
                        .param("attuale", PASSWORD).param("nuova", nuova).param("conferma", nuova))
                .andExpect(redirectedUrl("/profilo"));
        mvc.perform(formLogin().user(email).password(PASSWORD)).andExpect(unauthenticated());
        mvc.perform(formLogin().user(email).password(nuova)).andExpect(authenticated());
    }
}
