package it.proloconerito.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import it.proloconerito.TestcontainersConfiguration;

/** CSS, JS e font restano in cache nel browser (niente "salto" dell'aspetto a ogni pagina). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class CacheFileStaticiTest {

    @Autowired
    MockMvc mvc;

    @Test
    void laPaginaDiLoginUsaIndirizziConLImpronta() throws Exception {
        String html = mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).containsPattern("/css/tema-[0-9a-f]{32}\\.css");
        assertThat(html).containsPattern("/fonts/fraunces-latin-[0-9a-f]{32}\\.woff2");
    }

    @Test
    void iFileStaticiSiTengonoInCache() throws Exception {
        String html = mvc.perform(get("/login")).andReturn().getResponse().getContentAsString();
        var trovato = Pattern.compile("/css/tema-[0-9a-f]{32}\\.css").matcher(html);
        assertThat(trovato.find()).isTrue();

        mvc.perform(get(trovato.group()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("max-age=604800")))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.not(containsString("no-store"))))
                // Anche i font citati dentro il CSS hanno l'impronta
                .andExpect(content().string(matchesPattern("(?s).*fonts/plus-jakarta-sans-latin-[0-9a-f]{32}\\.woff2.*")));
    }

    @Test
    void lePagineNonFinisconoInCache() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }
}
