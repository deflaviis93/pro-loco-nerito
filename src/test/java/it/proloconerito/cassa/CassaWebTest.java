package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static it.proloconerito.cassa.CassaDiProva.PERMESSO_ALTRO;
import static it.proloconerito.cassa.CassaDiProva.PERMESSO_CASSA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.sicurezza.UtenteAutenticato;

/** Pagine della cassa: conti visti insieme, permessi per conto, movimenti mese per mese, eventi. */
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
    ContiRepository conti;

    @Autowired
    CategorieRepository categorie;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MovimentiRepository movimenti;

    /** Utente in sessione con i soli permessi indicati (l'id è quello dell'amministratore di prova). */
    private UtenteAutenticato utente(String... permessi) {
        Set<GrantedAuthority> authorities = Arrays.stream(permessi)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toSet());
        return new UtenteAutenticato(prova.idAmministratore(), "prova", "Utente", "Di Prova", null, authorities);
    }

    private long fisso(String codice) {
        return conti.perCodice(codice).orElseThrow().id();
    }

    @Test
    void chiGestisceUnSoloContoRegistraSenzaSceglierlo() throws Exception {
        var bancario = user(utente("CONTO_BANCA"));
        long banca = fisso(Conto.BANCA);
        mvc.perform(get("/cassa/conti").with(bancario))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Conto corrente")))
                .andExpect(content().string(not(containsString("Totale"))))
                .andExpect(content().string(containsString("/cassa/conti/spesa")));
        mvc.perform(get("/cassa/conti/spesa").with(bancario))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("type=\"hidden\" id=\"conto\" name=\"conto\" value=\"" + banca + "\"")));
    }

    @Test
    void ilPermessoDiUnContoNonDaAccessoAgliAltri() throws Exception {
        var bancario = user(utente("CONTO_BANCA"));
        long cassa = fisso(Conto.CASSA);
        mvc.perform(get("/cassa/conti/movimenti").param("conto", String.valueOf(cassa)).with(bancario))
                .andExpect(status().isForbidden());
        mvc.perform(get("/cassa/conti/{id}", cassa).with(bancario)).andExpect(status().isForbidden());
        mvc.perform(get("/cassa/conti/{id}/impostazioni", cassa).with(bancario)).andExpect(status().isForbidden());
        mvc.perform(post("/cassa/conti/entrata").with(bancario).with(csrf())
                        .param("conto", String.valueOf(cassa))
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", LocalDate.now().toString())
                        .param("importo", "10"))
                .andExpect(status().isForbidden());
    }

    @Test
    void chiHaSoloIlPuntoIncontroNonVedeIConti() throws Exception {
        var serale = user(utente("PUNTO_INCONTRO"));
        mvc.perform(get("/cassa/conti").with(serale)).andExpect(status().isForbidden());
        mvc.perform(get("/cassa/conti/movimenti").with(serale)).andExpect(status().isForbidden());
        mvc.perform(get("/cassa/conti/spesa").with(serale)).andExpect(status().isForbidden());
        mvc.perform(get("/cassa/conti/{id}", fisso(Conto.CASSA)).with(serale)).andExpect(status().isForbidden());
    }

    @Test
    void conLaSolaLetturaSiVedeMaNonSiRegistra() throws Exception {
        var lettore = user(utente("CASSA_LETTURA"));
        long cassa = fisso(Conto.CASSA);
        mvc.perform(get("/cassa/conti").with(lettore))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Conto corrente")))
                .andExpect(content().string(not(containsString("/cassa/conti/spesa"))))
                .andExpect(content().string(not(containsString("/impostazioni"))));
        mvc.perform(get("/cassa/conti/movimenti").param("conto", String.valueOf(cassa)).with(lettore))
                .andExpect(status().isOk());
        mvc.perform(get("/cassa/conti/spesa").with(lettore)).andExpect(status().isForbidden());
        mvc.perform(post("/cassa/conti/spesa").with(lettore).with(csrf())
                        .param("conto", String.valueOf(cassa)).param("importo", "10"))
                .andExpect(status().isForbidden());
    }

    @Test
    void laPaginaDeiContiMostraIlTotaleEGliUltimiMovimenti() throws Exception {
        var coppia = prova.nuovaCoppia("50.00");
        String descrizione = "Lotteria " + UUID.randomUUID().toString().substring(0, 8);
        mvc.perform(post("/cassa/conti/entrata").with(csrf())
                        .with(user(utente(PERMESSO_CASSA)))
                        .param("conto", String.valueOf(coppia.cassa()))
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("importo", "12.00")
                        .param("data", LocalDate.now().toString())
                        .param("categoriaId", String.valueOf(categorie.selezionabili(TipoMovimento.ENTRATA).getFirst().id()))
                        .param("descrizione", descrizione))
                .andExpect(status().is3xxRedirection());

        mvc.perform(get("/cassa/conti").with(user(utente("CASSA_LETTURA"))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/cassa/conti/movimenti?conto=" + fisso(Conto.BANCA))))
                .andExpect(content().string(containsString("Totale")))
                .andExpect(content().string(containsString("Ultimi movimenti")))
                .andExpect(content().string(containsString(descrizione)))
                .andExpect(content().string(containsString("/cassa/giustificativi")));
        // Chi vede solo alcuni conti non vede i movimenti degli altri
        mvc.perform(get("/cassa/conti").with(user(utente("CONTO_CASSA", "CONTO_BANCA"))))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Cassa di prova"))))
                .andExpect(content().string(not(containsString(descrizione))));
    }

    @Test
    void unGirocontoTraContiVistiInsiemeCompareUnaVoltaSola() {
        var coppia = prova.nuovaCoppia("100.00");
        long giroconto = jdbc.sql("""
                INSERT INTO movimenti (client_uuid, data, importo, conto_da, conto_a, registrato_da)
                VALUES (:u, :d, 30, :da, :a, :utente) RETURNING id
                """)
                .param("u", UUID.randomUUID()).param("d", INIZIO.plusDays(2))
                .param("da", coppia.cassa()).param("a", coppia.altro()).param("utente", prova.idAmministratore())
                .query(Long.class).single();

        var entrambi = movimenti.ultimi(List.of(coppia.cassa(), coppia.altro()), 10);
        assertThat(entrambi).singleElement().satisfies(m -> {
            assertThat(m.id()).isEqualTo(giroconto);
            assertThat(m.interno()).isTrue();
            assertThat(m.importo()).isEqualByComparingTo("30");
            assertThat(m.effetto()).isEqualByComparingTo("0");
            assertThat(m.titolo()).startsWith("Cassa di prova").contains(" → Altro conto di prova");
        });
        // Chi vede solo il conto di arrivo lo vede in arrivo
        assertThat(movimenti.ultimi(List.of(coppia.altro()), 10)).singleElement().satisfies(m -> {
            assertThat(m.interno()).isFalse();
            assertThat(m.importo()).isEqualByComparingTo("30");
            assertThat(m.titolo()).startsWith("Da Cassa di prova");
        });
    }

    @Test
    void ilTesoriereCreaUnEventoConLeVociERegistraUnaSpesa() throws Exception {
        var tesoriere = user(utente("CASSA_LETTURA", "EVENTI_GESTIONE", PERMESSO_CASSA));
        String nome = "Natale " + UUID.randomUUID().toString().substring(0, 8);

        String modifica = mvc.perform(post("/eventi").with(tesoriere).with(csrf())
                        .param("nome", nome))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
        assertThat(modifica).endsWith("/modifica");
        String base = modifica.replace("/modifica", "");
        mvc.perform(post(base + "/voci").with(tesoriere).with(csrf()).param("nome", "Carretto bevande"))
                .andExpect(redirectedUrl(modifica + "#voci"));
        mvc.perform(get(modifica).with(tesoriere))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Carretto bevande")));

        // Nel form della spesa l'evento e la sua voce si scelgono da un menu
        long cassa = prova.nuovoConto("Cassa evento " + UUID.randomUUID(), PERMESSO_CASSA, "100.00");
        long eventoId = Long.parseLong(base.substring(base.lastIndexOf('/') + 1));
        long voceId = jdbc.sql("SELECT id FROM voci_evento WHERE evento_id = :e")
                .param("e", eventoId).query(Long.class).single();
        mvc.perform(get("/cassa/conti/spesa").param("conto", String.valueOf(cassa)).with(tesoriere))
                .andExpect(content().string(containsString("Carretto bevande")))
                .andExpect(content().string(containsString("value=\"" + eventoId + "-" + voceId + "\"")));
        mvc.perform(post("/cassa/conti/spesa").with(tesoriere).with(csrf())
                        .param("conto", String.valueOf(cassa))
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", LocalDate.now().toString())
                        .param("importo", "45.00")
                        .param("categoriaId", String.valueOf(categorie.idObbligatorio("Acquisto bevande e snack")))
                        .param("destinazione", eventoId + "-" + voceId)
                        .param("descrizione", "Vin brulé"))
                .andExpect(redirectedUrl("/cassa/conti"));

        // Pagina dell'evento: voce, movimento con il conto, quanto è costato
        mvc.perform(get(base).with(tesoriere))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Vin brulé")))
                .andExpect(content().string(containsString("Carretto bevande")))
                .andExpect(content().string(containsString("−45,00 €")))
                .andExpect(content().string(containsString("Costo dell&#39;evento")));
        // Nel conto il movimento mostra evento e voce
        mvc.perform(get("/cassa/conti/movimenti").param("conto", String.valueOf(cassa)).with(tesoriere))
                .andExpect(content().string(containsString(nome + " · Carretto bevande")));
        mvc.perform(get("/eventi").with(tesoriere))
                .andExpect(content().string(containsString(nome)));
    }

    @Test
    void gliEventiSiVedonoConLaLetturaESiGestisconoSoloConIlPermesso() throws Exception {
        var lettore = user(utente("CASSA_LETTURA"));
        mvc.perform(get("/eventi").with(lettore)).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/eventi/nuovo"))));
        mvc.perform(get("/eventi/nuovo").with(lettore)).andExpect(status().isForbidden());
        mvc.perform(post("/eventi").with(lettore).with(csrf()).param("nome", "Intruso")).andExpect(status().isForbidden());

        var serale = user(utente("PUNTO_INCONTRO"));
        mvc.perform(get("/eventi").with(serale)).andExpect(status().isForbidden());
        mvc.perform(get("/").with(serale)).andExpect(content().string(not(containsString("/eventi"))));
    }

    @Test
    void ilMenuMostraIContiSoloAChiNeHaIlPermesso() throws Exception {
        mvc.perform(get("/").with(user(utente("CONTO_CASSA"))))
                .andExpect(content().string(containsString("/cassa/conti")));
        // Chi conta le serate vede il punto incontro, non i conti
        mvc.perform(get("/").with(user(utente("PUNTO_INCONTRO"))))
                .andExpect(content().string(containsString("/punto-incontro")))
                .andExpect(content().string(not(containsString("/cassa/conti"))));
        mvc.perform(get("/").with(user(utente("DOCUMENTI_LETTURA"))))
                .andExpect(content().string(not(containsString("/cassa/conti"))));
        mvc.perform(get("/cassa/conti/{id}", fisso(Conto.CASSA)).with(user(utente("DOCUMENTI_LETTURA"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void ilContoCheRiceveIlGirocontoNonServeGestirlo() throws Exception {
        // Chi ha solo il permesso dell'altro conto non può spostare soldi dalla cassa
        var coppia = prova.nuovaCoppia("50.00");
        String direzione = coppia.cassa() + "-" + coppia.altro();
        mvc.perform(post("/cassa/conti/giroconto")
                        .with(user(utente(PERMESSO_ALTRO))).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString())
                        .param("importo", "10.00")
                        .param("direzione", direzione))
                .andExpect(status().isForbidden());
        assertThat(prova.saldo(coppia.cassa())).isEqualByComparingTo("50.00");

        // Con il permesso della cassa sì: il giroconto si vede in tutti e due i conti
        mvc.perform(get("/cassa/conti/giroconto").with(user(utente(PERMESSO_CASSA))))
                .andExpect(content().string(containsString("value=\"" + direzione + "\"")));
        mvc.perform(post("/cassa/conti/giroconto")
                        .with(user(utente(PERMESSO_CASSA))).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString())
                        .param("importo", "10.00")
                        .param("direzione", direzione))
                .andExpect(redirectedUrl("/cassa/conti"));
        assertThat(prova.saldo(coppia.altro())).isEqualByComparingTo("10.00");
        String mese = YearMonth.from(INIZIO.plusDays(1)).toString();
        mvc.perform(get("/cassa/conti/movimenti").param("conto", String.valueOf(coppia.altro())).param("mese", mese)
                        .with(user(utente(PERMESSO_ALTRO))))
                .andExpect(content().string(containsString("Da Cassa di prova")));
        // Visti insieme, una riga sola, da un conto all'altro
        mvc.perform(get("/cassa/conti/movimenti").param("mese", mese)
                        .with(user(utente(PERMESSO_CASSA, PERMESSO_ALTRO))))
                .andExpect(content().string(containsString(" → Altro conto di prova")));
    }

    @Test
    void iMovimentiSiVedonoMesePerMese() throws Exception {
        long cassa = prova.nuovoConto("Cassa del mese " + UUID.randomUUID(), PERMESSO_CASSA, "100.00");
        var cassiere = user(utente(PERMESSO_CASSA));
        String base = "/cassa/conti/movimenti?conto=" + cassa;
        LocalDate giorno = INIZIO.plusDays(1);
        mvc.perform(post("/cassa/conti/spesa").with(cassiere).with(csrf())
                        .param("conto", String.valueOf(cassa))
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", giorno.toString())
                        .param("importo", "12.50")
                        .param("categoriaId", String.valueOf(categorie.idObbligatorio("Materiale di consumo")))
                        .param("descrizione", "Tovaglioli"))
                .andExpect(redirectedUrl("/cassa/conti"));

        mvc.perform(get(base).param("mese", YearMonth.from(giorno).toString()).with(cassiere))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tovaglioli")))
                .andExpect(content().string(containsString("−12,50 €")));
        // Un mese fuori dall'intervallo (o non valido) mostra il mese corrente
        mvc.perform(get(base).param("mese", "1999-01").with(cassiere)).andExpect(status().isOk());
        mvc.perform(get(base).param("mese", "boh").with(cassiere)).andExpect(status().isOk());
        // Il vecchio indirizzo del conto porta all'elenco filtrato
        mvc.perform(get("/cassa/conti/{id}", cassa).param("mese", YearMonth.from(giorno).toString()).with(cassiere))
                .andExpect(redirectedUrl(base + "&mese=" + YearMonth.from(giorno)));
    }

    @Test
    void ilSaldoDiPartenzaSiChiedeESiCorreggeConIlMotivo() throws Exception {
        String permesso = "PROVA_PARTENZA_" + UUID.randomUUID().toString().substring(0, 8);
        long conto = prova.nuovoConto("Conto da avviare " + UUID.randomUUID(), permesso, "0");
        var gestore = user(utente(permesso));
        String impostazioni = "/cassa/conti/" + conto + "/impostazioni";

        // Finché non è impostato la pagina dei conti lo chiede
        mvc.perform(get("/cassa/conti").with(gestore))
                .andExpect(content().string(containsString("Prima di cominciare")))
                .andExpect(content().string(containsString(impostazioni + "#partenza")));
        mvc.perform(post("/cassa/conti/{id}/partenza", conto).with(gestore).with(csrf())
                        .param("importo", "200.00").param("data", INIZIO.toString()))
                .andExpect(redirectedUrl("/cassa/conti"));
        mvc.perform(get("/cassa/conti").with(gestore))
                .andExpect(content().string(not(containsString("Prima di cominciare"))));

        // Dopo una registrazione si corregge solo con il motivo
        mvc.perform(post("/cassa/conti/spesa").with(gestore).with(csrf())
                        .param("conto", String.valueOf(conto))
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString())
                        .param("importo", "20.00")
                        .param("categoriaId", String.valueOf(categorie.idObbligatorio("Materiale di consumo"))))
                .andExpect(redirectedUrl("/cassa/conti"));
        mvc.perform(post("/cassa/conti/{id}/partenza", conto).with(gestore).with(csrf())
                        .param("importo", "250.00").param("data", INIZIO.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("scrivi il motivo")));
        mvc.perform(post("/cassa/conti/{id}/partenza", conto).with(gestore).with(csrf())
                        .param("importo", "250.00").param("data", INIZIO.toString())
                        .param("motivo", "Contanti ricontati"))
                .andExpect(redirectedUrl("/cassa/conti"));
        assertThat(prova.saldo(conto)).isEqualByComparingTo("230.00");
        mvc.perform(get(impostazioni).with(gestore))
                .andExpect(content().string(containsString("Contanti ricontati")))
                .andExpect(content().string(containsString("200,00 €")));
        // Chi non gestisce il conto non lo corregge
        mvc.perform(post("/cassa/conti/{id}/partenza", conto).with(user(utente("CASSA_LETTURA"))).with(csrf())
                        .param("importo", "1").param("data", INIZIO.toString()).param("motivo", "Intruso"))
                .andExpect(status().isForbidden());
    }

    @Test
    void datiMancantiTornanoAlFormConGliErrori() throws Exception {
        long cassa = prova.nuovoConto("Altra cassa " + UUID.randomUUID(), PERMESSO_CASSA, "0");
        mvc.perform(post("/cassa/conti/spesa").with(user(utente(PERMESSO_CASSA))).with(csrf())
                        .param("conto", String.valueOf(cassa))
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString())
                        .param("importo", "5"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Scegli la categoria")));
        // Con più conti il conto va scelto
        mvc.perform(post("/cassa/conti/spesa").with(user(utente(PERMESSO_CASSA))).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString())
                        .param("importo", "5"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Scegli il conto.")));
    }
}
