package it.proloconerito.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import it.proloconerito.TestcontainersConfiguration;

/** La fascia "Ambiente di prova" compare solo con il profilo staging. */
class AvvisoAmbienteTest {

    private static final String AVVISO = "Ambiente di prova";

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles({"test", "staging"})
    @Import(TestcontainersConfiguration.class)
    class Staging {

        @Autowired
        MockMvc mvc;

        @Test
        void laPaginaDiAccessoMostraLAvviso() throws Exception {
            mvc.perform(get("/login"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString(AVVISO)));
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @ActiveProfiles("test")
    @Import(TestcontainersConfiguration.class)
    class SenzaStaging {

        @Autowired
        MockMvc mvc;

        @Test
        void laPaginaDiAccessoNonMostraLAvviso() throws Exception {
            mvc.perform(get("/login"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString(AVVISO))));
        }
    }
}
