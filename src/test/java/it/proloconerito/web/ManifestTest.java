package it.proloconerito.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import it.proloconerito.TestcontainersConfiguration;

/** L'app è installabile: manifest e icone si scaricano senza login (il browser non manda la sessione). */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ManifestTest {

    @Autowired
    MockMvc mvc;

    @LocalServerPort
    int porta;

    /** Il tipo lo decide Tomcat (MockMvc non lo vede): serve il server vero. */
    @Test
    void ilManifestHaIlSuoTipo() throws Exception {
        var risposta = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/manifest.webmanifest")).build(),
                HttpResponse.BodyHandlers.discarding());
        assertThat(risposta.statusCode()).isEqualTo(200);
        assertThat(risposta.headers().firstValue("Content-Type"))
                .hasValueSatisfying(t -> assertThat(t).startsWith("application/manifest+json"));
    }

    @Test
    void ilManifestEPubblico() throws Exception {
        mvc.perform(get("/manifest.webmanifest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.display").value("standalone"))
                .andExpect(jsonPath("$.start_url").value("/"))
                .andExpect(jsonPath("$.icons[?(@.purpose == 'maskable')]").exists());
    }

    @Test
    void leIconeSonoPubbliche() throws Exception {
        mvc.perform(get("/img/icon-192.png")).andExpect(status().isOk());
        mvc.perform(get("/img/icon-maskable-512.png")).andExpect(status().isOk());
        mvc.perform(get("/img/icon-180.png")).andExpect(status().isOk());
        mvc.perform(get("/fonts/plus-jakarta-sans-latin.woff2")).andExpect(status().isOk());
        mvc.perform(get("/css/tema.css")).andExpect(status().isOk());
    }

    @Test
    void lePagineCollegano() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("rel=\"manifest\" href=\"/manifest.webmanifest\"")))
                .andExpect(content().string(containsString("rel=\"apple-touch-icon\"")));
    }
}
