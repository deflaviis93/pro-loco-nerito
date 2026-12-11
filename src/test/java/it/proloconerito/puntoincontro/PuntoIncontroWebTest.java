package it.proloconerito.puntoincontro;

import static it.proloconerito.puntoincontro.PuntoIncontroDiProva.INIZIO;
import static it.proloconerito.puntoincontro.PuntoIncontroDiProva.PERMESSO_BAR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.YearMonth;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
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
import it.proloconerito.sicurezza.UtenteAutenticato;

/** Pagine del punto incontro: permessi e serata completa dal telefono. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, PuntoIncontroDiProva.class})
class PuntoIncontroWebTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    PuntoIncontroDiProva prova;

    @Autowired
    CassettiRepository cassetti;

    /** Utente in sessione con i soli permessi indicati (l'id è quello dell'amministratore di prova). */
    private UtenteAutenticato utente(String... permessi) {
        Set<GrantedAuthority> authorities = Arrays.stream(permessi)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toSet());
        return new UtenteAutenticato(prova.idAmministratore(), "prova", "Utente", "Di Prova", null, authorities);
    }

    @Test
    void dalMenuSiArrivaAlPuntoIncontro() throws Exception {
        long id = cassetti.perCodice(Cassetto.PUNTO_INCONTRO).orElseThrow().id();
        var serale = user(utente("PUNTO_INCONTRO"));
        mvc.perform(get("/punto-incontro").with(serale)).andExpect(redirectedUrl("/punto-incontro/" + id));
        mvc.perform(get("/punto-incontro/{id}", id).with(serale))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Conteggio di chiusura")));
    }

    @Test
    void conLaSolaLetturaSiVedeMaNonSiConta() throws Exception {
        long bar = prova.nuovoCassetto("50.00");
        var lettore = user(utente("CASSA_LETTURA"));
        mvc.perform(get("/punto-incontro/{id}", bar).with(lettore))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/conteggio"))));
        mvc.perform(get("/punto-incontro/{id}/conteggio", bar).with(lettore)).andExpect(status().isForbidden());
        mvc.perform(get("/punto-incontro/{id}/partenza", bar).with(lettore)).andExpect(status().isForbidden());

        // Il permesso di un conto della cassa non basta
        mvc.perform(get("/punto-incontro/{id}", bar).with(user(utente("CONTO_CASSA")))).andExpect(status().isForbidden());
    }

    @Test
    void serataDalTelefono() throws Exception {
        long bar = prova.nuovoCassetto("44.00");
        var serale = user(utente(PERMESSO_BAR));
        String base = "/punto-incontro/" + bar;
        String serata = INIZIO.plusDays(1).toString();

        // Anteprima HTMX mentre si scrive
        mvc.perform(post(base + "/conteggio/anteprima").with(serale).with(csrf())
                        .param("banconote", "235.00")
                        .param("monete", "41.60"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("+232,60 €")));

        // Riepilogo, dove si sceglie quanto portare in cassa: ancora nulla di registrato
        String uuid = UUID.randomUUID().toString();
        mvc.perform(get(base + "/conteggio").with(serale)).andExpect(status().isOk());
        mvc.perform(post(base + "/conteggio/riepilogo").with(serale).with(csrf())
                        .param("clientUuid", uuid)
                        .param("data", serata)
                        .param("banconote", "235")
                        .param("monete", "41.60")
                        .param("note", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Conferma il conteggio")))
                .andExpect(content().string(containsString("+232,60 €")))
                .andExpect(content().string(containsString("name=\"versato\" value=\"\"")));
        assertThat(prova.saldoVersamento(bar)).isEqualByComparingTo("0");

        // Cambiando l'importo da portare in cassa si aggiorna quello che resta
        mvc.perform(post(base + "/conteggio/resta").with(serale).with(csrf())
                        .param("banconote", "235")
                        .param("monete", "41.60")
                        .param("versato", "200"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("76,60 €")));

        // "Modifica" torna al form con i dati inseriti
        mvc.perform(post(base + "/conteggio/modifica").with(serale).with(csrf())
                        .param("clientUuid", uuid)
                        .param("data", serata)
                        .param("banconote", "235")
                        .param("monete", "41.60"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"41.60\"")));

        // Senza importo si resta sul riepilogo
        mvc.perform(post(base + "/conteggio").with(serale).with(csrf())
                        .param("clientUuid", uuid)
                        .param("data", serata)
                        .param("banconote", "235")
                        .param("monete", "41.60"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Indica quanto porti in cassa")));
        assertThat(prova.saldoVersamento(bar)).isEqualByComparingTo("0");

        // Un importo oltre il contato resta sul riepilogo
        mvc.perform(post(base + "/conteggio").with(serale).with(csrf())
                        .param("clientUuid", uuid)
                        .param("data", serata)
                        .param("banconote", "235")
                        .param("monete", "41.60")
                        .param("versato", "500"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("tutto il contato")));

        // Conferma
        mvc.perform(post(base + "/conteggio").with(serale).with(csrf())
                        .param("clientUuid", uuid)
                        .param("data", serata)
                        .param("banconote", "235.00")
                        .param("monete", "41.60")
                        .param("versato", "195.00")
                        .param("note", ""))
                .andExpect(redirectedUrl(base))
                .andExpect(flash().attribute("messaggio", containsString("restano 81,60 €")));
        assertThat(prova.saldoVersamento(bar)).isEqualByComparingTo("195.00");
        assertThat(prova.cassetto(bar).contanti()).isEqualByComparingTo("81.60");

        // Il mese della serata: una riga con incasso, portato in cassa e quanto resta
        mvc.perform(get(base).param("mese", YearMonth.from(INIZIO.plusDays(1)).toString()).with(serale))
                .andExpect(content().string(containsString("+232,60 €")))
                .andExpect(content().string(containsString("195,00 €")))
                .andExpect(content().string(containsString("81,60 €")));
    }

    @Test
    void leBanconoteDevonoEssereMultipliDi5() throws Exception {
        long bar = prova.nuovoCassetto("0");
        mvc.perform(post("/punto-incontro/{id}/conteggio/riepilogo", bar).with(user(utente(PERMESSO_BAR))).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString())
                        .param("banconote", "52")
                        .param("monete", "1.30"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("multiplo di 5")))
                .andExpect(content().string(not(containsString("Conferma il conteggio"))));
    }

    @Test
    void datiMancantiTornanoAlFormConGliErrori() throws Exception {
        long bar = prova.nuovoCassetto("0");
        mvc.perform(post("/punto-incontro/{id}/conteggio/riepilogo", bar).with(user(utente(PERMESSO_BAR))).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Inserisci il totale delle banconote")));
    }

    @Test
    void iContantiDiPartenzaSiImpostanoUnaVoltaSola() throws Exception {
        long bar = prova.nuovoCassetto("0");
        var serale = user(utente(PERMESSO_BAR));
        mvc.perform(get("/punto-incontro/{id}", bar).with(serale))
                .andExpect(content().string(containsString("Prima del primo conteggio")));
        mvc.perform(post("/punto-incontro/{id}/partenza", bar).with(serale).with(csrf())
                        .param("data", INIZIO.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Indica quanto c&#39;era")));
        mvc.perform(post("/punto-incontro/{id}/partenza", bar).with(serale).with(csrf())
                        .param("importo", "-1")
                        .param("data", INIZIO.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Non può essere negativo")));

        mvc.perform(post("/punto-incontro/{id}/partenza", bar).with(serale).with(csrf())
                        .param("importo", "12.30")
                        .param("data", INIZIO.toString()))
                .andExpect(redirectedUrl("/punto-incontro/" + bar));
        assertThat(prova.cassetto(bar).contanti()).isEqualByComparingTo("12.30");
        mvc.perform(get("/punto-incontro/{id}", bar).with(serale))
                .andExpect(content().string(not(containsString("Prima del primo conteggio"))));
        // Poi non si corregge più dall'app
        mvc.perform(get("/punto-incontro/{id}/partenza", bar).with(serale)).andExpect(status().isNotFound());
        mvc.perform(post("/punto-incontro/{id}/partenza", bar).with(serale).with(csrf())
                        .param("importo", "20").param("data", INIZIO.toString()))
                .andExpect(status().isNotFound());
        assertThat(prova.cassetto(bar).contanti()).isEqualByComparingTo("12.30");
    }
}
