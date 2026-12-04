package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.sicurezza.UtenteAutenticato;

/** Pagine della cassa: permessi e percorso completo della chiusura serale. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CassaDiProva.class})
class CassaWebTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    CassaDiProva prova;

    @Autowired
    CategorieRepository categorie;

    /** Utente in sessione con i soli permessi indicati (l'id è quello dell'amministratore di prova). */
    private UtenteAutenticato utente(String... permessi) {
        Set<GrantedAuthority> authorities = Arrays.stream(permessi)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toSet());
        return new UtenteAutenticato(prova.idAmministratore(), "prova", "Utente", "Di Prova", null, authorities);
    }

    @Test
    void chiFaSoloLaChiusuraSeraleNonGestisceIConti() throws Exception {
        var serale = user(utente("CASSA_SERALE"));
        mvc.perform(get("/cassa/conti").with(serale)).andExpect(status().isForbidden());
        mvc.perform(post("/cassa/conti").with(serale).with(csrf()).param("nome", "Intruso"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unSocioNonFaLaChiusuraSerale() throws Exception {
        var conti = prova.nuovaCoppia("0");
        mvc.perform(get("/cassa/chiusura/{id}", conti.puntoIncontro()).with(user(utente("DOCUMENTI_LETTURA"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void ilMenuMostraSoloLeVociPermesse() throws Exception {
        mvc.perform(get("/").with(user(utente("CASSA_SERALE"))))
                .andExpect(content().string(containsString("Chiusura serale")))
                .andExpect(content().string(not(containsString("/cassa/conti"))));
    }

    @Test
    void ilTesoriereCreaUnContoEloVedeNellElenco() throws Exception {
        var tesoriere = user(utente("CASSA_SCRITTURA"));
        String nome = "Conto web " + UUID.randomUUID().toString().substring(0, 8);

        mvc.perform(post("/cassa/conti").with(tesoriere).with(csrf())
                        .param("nome", nome)
                        .param("tipo", "CONTANTI")
                        .param("saldoIniziale", "10.00")
                        .param("dataSaldoIniziale", INIZIO.toString())
                        .param("attivo", "true"))
                .andExpect(status().is3xxRedirection());

        mvc.perform(get("/cassa/conti").with(tesoriere))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(nome)));
        mvc.perform(get("/cassa/conti/nuovo").with(tesoriere)).andExpect(status().isOk());
    }

    @Test
    void fondoCassaSenzaContoDiVersamentoNonVaBene() throws Exception {
        mvc.perform(post("/cassa/conti").with(user(utente("CASSA_SCRITTURA"))).with(csrf())
                        .param("nome", "Senza versamento " + UUID.randomUUID())
                        .param("tipo", "CONTANTI")
                        .param("saldoIniziale", "0")
                        .param("dataSaldoIniziale", INIZIO.toString())
                        .param("fondoCassa", "50"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Indica dove si versano i soldi")));
    }

    @Test
    void chiusuraSeraleDalFormAllEsito() throws Exception {
        var conti = prova.nuovaCoppia("50.00");
        var serale = user(utente("CASSA_SERALE"));
        String base = "/cassa/chiusura/" + conti.puntoIncontro();
        String uuid = UUID.randomUUID().toString();

        mvc.perform(get(base).with(serale))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("50,00 €")));

        // Riepilogo con la proposta di versamento (banconote oltre il fondo di 40)
        mvc.perform(dati(post(base + "/riepilogo"), uuid).with(serale))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Conferma la chiusura")))
                .andExpect(content().string(containsString("195,00 €")))
                .andExpect(content().string(containsString("81,60 €")));

        // "Lascia tutto in cassa": niente versamento
        mvc.perform(dati(post(base + "/riepilogo"), uuid).param("lasciaTutto", "1").with(serale))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("276,60 €")));

        // Versamento oltre il contato: si resta sul riepilogo con l'errore
        mvc.perform(dati(post(base + "/riepilogo"), uuid).param("versato", "500").with(serale))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Non si può versare")));

        mvc.perform(dati(post(base + "/conferma"), uuid).param("versato", "185.00").with(serale))
                .andExpect(redirectedUrlPattern("/cassa/chiusura/esito/*"));

        assertThat(prova.saldo(conti.puntoIncontro())).isEqualByComparingTo("91.60");
        assertThat(prova.saldo(conti.tesoriere())).isEqualByComparingTo("185.00");
    }

    @Test
    void dopoLaConfermaSiVedeLEsito() throws Exception {
        var conti = prova.nuovaCoppia("50.00");
        var serale = user(utente("CASSA_SERALE"));
        String uuid = UUID.randomUUID().toString();

        String esito = mvc.perform(dati(post("/cassa/chiusura/" + conti.puntoIncontro() + "/conferma"), uuid)
                        .param("versato", "100").with(serale))
                .andReturn().getResponse().getRedirectedUrl();

        mvc.perform(get(esito).with(serale))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Chiusura registrata")))
                .andExpect(content().string(containsString("Ghiaccio")));
    }

    @Test
    void datiMancantiTornanoAlFormConGliErrori() throws Exception {
        var conti = prova.nuovaCoppia("0");
        mvc.perform(post("/cassa/chiusura/" + conti.puntoIncontro() + "/riepilogo")
                        .with(user(utente("CASSA_SERALE"))).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Inserisci il totale delle banconote")));
    }

    /** Una serata inventata: 235 € in banconote, 41,60 in monete, 6 € di ghiaccio. */
    private MockHttpServletRequestBuilder dati(MockHttpServletRequestBuilder richiesta, String uuid) {
        return richiesta.with(csrf())
                .param("clientUuid", uuid)
                .param("data", INIZIO.plusDays(1).toString())
                .param("banconote", "235.00")
                .param("monete", "41.60")
                .param("spese[0].descrizione", "Ghiaccio")
                .param("spese[0].importo", "6.00")
                .param("spese[0].categoriaId", String.valueOf(categorie.idPerNome(CategorieRepository.SPESA_PREDEFINITA)))
                .param("note", "");
    }
}
