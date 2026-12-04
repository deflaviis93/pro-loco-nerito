package it.proloconerito.cassa;

import static it.proloconerito.cassa.CassaDiProva.INIZIO;
import static it.proloconerito.cassa.CassaDiProva.PERMESSO_BAR;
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

/** Pagine della cassa: permessi per conto e serata completa dal telefono. */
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
    void chiGestisceSoloIlPuntoIncontroArrivaDrittoAlSuoConto() throws Exception {
        long puntoIncontro = fisso(Conto.PUNTO_INCONTRO);
        mvc.perform(get("/cassa/conti").with(user(utente("CONTO_PUNTO_INCONTRO"))))
                .andExpect(redirectedUrl("/cassa/conti/" + puntoIncontro));
        mvc.perform(get("/cassa/conti/{id}", puntoIncontro).with(user(utente("CONTO_PUNTO_INCONTRO"))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Conteggio di chiusura")));
    }

    @Test
    void ilPermessoDiUnContoNonDaAccessoAgliAltri() throws Exception {
        var serale = user(utente("CONTO_PUNTO_INCONTRO"));
        long cassa = fisso(Conto.CASSA);
        mvc.perform(get("/cassa/conti/{id}", cassa).with(serale)).andExpect(status().isForbidden());
        mvc.perform(get("/cassa/conti/{id}/spesa", cassa).with(serale)).andExpect(status().isForbidden());
        mvc.perform(get("/cassa/conti/{id}/impostazioni", cassa).with(serale)).andExpect(status().isForbidden());
        mvc.perform(post("/cassa/conti/{id}/entrata", fisso(Conto.BANCA)).with(serale).with(csrf())
                        .param("importo", "10"))
                .andExpect(status().isForbidden());
    }

    @Test
    void conLaSolaLetturaSiVedeMaNonSiRegistra() throws Exception {
        var lettore = user(utente("CASSA_LETTURA"));
        long cassa = fisso(Conto.CASSA);
        mvc.perform(get("/cassa/conti").with(lettore))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Conto corrente")));
        mvc.perform(get("/cassa/conti/{id}", cassa).with(lettore))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/spesa"))));
        mvc.perform(post("/cassa/conti/{id}/spesa", cassa).with(lettore).with(csrf()).param("importo", "10"))
                .andExpect(status().isForbidden());
    }

    @Test
    void laPaginaDeiContiMostraIlTotaleELeCard() throws Exception {
        prova.nuovaCoppia("50.00");  // almeno un saldo positivo: c'è la barra delle quote
        mvc.perform(get("/cassa/conti").with(user(utente("CASSA_LETTURA"))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("barra-quote")))
                .andExpect(content().string(containsString("data-etichetta=\"Bar di prova")))
                .andExpect(content().string(containsString("Totale della Pro Loco")))
                .andExpect(content().string(containsString("Punto incontro")))
                .andExpect(content().string(containsString("/cassa/conti/" + fisso(Conto.BANCA))));
        // Chi vede solo alcuni conti vede il totale dei suoi
        mvc.perform(get("/cassa/conti").with(user(utente("CONTO_CASSA", "CONTO_BANCA"))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Totale dei tuoi conti")))
                .andExpect(content().string(not(containsString("/cassa/conti/" + fisso(Conto.PUNTO_INCONTRO) + "\""))));
    }

    @Test
    void ilTesoriereCreaUnEventoConLeVociERegistraUnaSpesa() throws Exception {
        var tesoriere = user(utente("CASSA_LETTURA", "EVENTI_GESTIONE", PERMESSO_CASSA));
        String nome = "Natale " + UUID.randomUUID().toString().substring(0, 8);

        String modifica = mvc.perform(post("/eventi").with(tesoriere).with(csrf())
                        .param("nome", nome).param("vincolato", "true"))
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
        long cassa = prova.nuovoConto("Cassa evento " + UUID.randomUUID(), PERMESSO_CASSA, "100.00", null);
        long eventoId = Long.parseLong(base.substring(base.lastIndexOf('/') + 1));
        long voceId = jdbc.sql("SELECT id FROM voci_evento WHERE evento_id = :e")
                .param("e", eventoId).query(Long.class).single();
        mvc.perform(get("/cassa/conti/{id}/spesa", cassa).with(tesoriere))
                .andExpect(content().string(containsString("Carretto bevande")))
                .andExpect(content().string(containsString("value=\"" + eventoId + "-" + voceId + "\"")));
        mvc.perform(post("/cassa/conti/{id}/spesa", cassa).with(tesoriere).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", LocalDate.now().toString())
                        .param("importo", "45.00")
                        .param("categoriaId", String.valueOf(categorie.idObbligatorio("Acquisto bevande e snack")))
                        .param("destinazione", eventoId + "-" + voceId)
                        .param("descrizione", "Vin brulé"))
                .andExpect(redirectedUrl("/cassa/conti/" + cassa));

        // Pagina dell'evento: voce, movimento con il conto, barra della spesa
        mvc.perform(get(base).with(tesoriere))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Vin brulé")))
                .andExpect(content().string(containsString("Carretto bevande")))
                .andExpect(content().string(containsString("−45,00 €")))
                .andExpect(content().string(containsString("metro-sforato")));
        // Nel conto il movimento mostra evento e voce
        mvc.perform(get("/cassa/conti/{id}", cassa).with(tesoriere))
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

        var serale = user(utente("CONTO_PUNTO_INCONTRO"));
        mvc.perform(get("/eventi").with(serale)).andExpect(status().isForbidden());
        mvc.perform(get("/").with(serale)).andExpect(content().string(not(containsString("/eventi"))));
    }

    @Test
    void ilMenuMostraIContiSoloAChiNeHaIlPermesso() throws Exception {
        mvc.perform(get("/").with(user(utente("CONTO_PUNTO_INCONTRO"))))
                .andExpect(content().string(containsString("/cassa/conti")));
        mvc.perform(get("/").with(user(utente("DOCUMENTI_LETTURA"))))
                .andExpect(content().string(not(containsString("/cassa/conti"))));
        mvc.perform(get("/cassa/conti/{id}", fisso(Conto.CASSA)).with(user(utente("DOCUMENTI_LETTURA"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void ilFondoCassaEObbligatorioSulContoConConteggio() throws Exception {
        long bar = prova.nuovaCoppia("0").puntoIncontro();
        mvc.perform(post("/cassa/conti/{id}/impostazioni", bar).with(user(utente(PERMESSO_BAR))).with(csrf())
                        .param("nome", "Bar rinominato " + UUID.randomUUID())
                        .param("saldoIniziale", "0")
                        .param("dataSaldoIniziale", INIZIO.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Indica il fondo cassa")));

        mvc.perform(post("/cassa/conti/{id}/impostazioni", bar).with(user(utente(PERMESSO_BAR))).with(csrf())
                        .param("nome", "Bar rinominato " + UUID.randomUUID())
                        .param("saldoIniziale", "0")
                        .param("dataSaldoIniziale", INIZIO.toString())
                        .param("fondoCassa", "30"))
                .andExpect(redirectedUrl("/cassa/conti/" + bar));
        assertThat(prova.conto(bar).fondoCassa()).isEqualByComparingTo("30");
    }

    @Test
    void serataDalTelefonoConteggioEVersamentoProposto() throws Exception {
        var coppia = prova.nuovaCoppia("44.00");
        var serale = user(utente(PERMESSO_BAR));
        String base = "/cassa/conti/" + coppia.puntoIncontro();
        String serata = INIZIO.plusDays(1).toString();

        // Nel punto incontro niente entrate e spese a mano
        mvc.perform(get(base).with(serale))
                .andExpect(content().string(containsString("Sposta in cassa")))
                .andExpect(content().string(not(containsString(base + "/spesa"))));
        mvc.perform(get(base + "/spesa").with(serale)).andExpect(status().isNotFound());
        mvc.perform(get(base + "/entrata").with(serale)).andExpect(status().isNotFound());

        // Anteprima HTMX mentre si scrive
        mvc.perform(post(base + "/conteggio/anteprima").with(serale).with(csrf())
                        .param("banconote", "235.00")
                        .param("monete", "41.60"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("+232,60 €")))
                .andExpect(content().string(containsString("195,00 €")));

        // Riepilogo prima di salvare: ancora nulla di registrato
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
                .andExpect(content().string(containsString("Incasso bar")))
                .andExpect(content().string(containsString("+232,60 €")));
        assertThat(prova.saldo(coppia.puntoIncontro())).isEqualByComparingTo("44.00");

        // "Modifica" torna al form con i dati inseriti
        mvc.perform(post(base + "/conteggio/modifica").with(serale).with(csrf())
                        .param("clientUuid", uuid)
                        .param("data", serata)
                        .param("banconote", "235")
                        .param("monete", "41.60"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"41.60\"")));

        // Conferma: si passa al giroconto con il versamento già proposto
        String giroconto = mvc.perform(post(base + "/conteggio").with(serale).with(csrf())
                        .param("clientUuid", uuid)
                        .param("data", serata)
                        .param("banconote", "235.00")
                        .param("monete", "41.60")
                        .param("note", ""))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
        assertThat(giroconto).startsWith(base + "/giroconto?importo=195.00&data=" + serata);
        assertThat(prova.saldo(coppia.puntoIncontro())).isEqualByComparingTo("276.60");

        mvc.perform(get(giroconto).with(serale))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"195.00\"")));
        mvc.perform(post(base + "/giroconto").with(serale).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", serata)
                        .param("importo", "195.00")
                        .param("contoA", String.valueOf(coppia.cassa())))
                .andExpect(redirectedUrl(base));

        assertThat(prova.saldo(coppia.puntoIncontro())).isEqualByComparingTo("81.60");
        assertThat(prova.saldo(coppia.cassa())).isEqualByComparingTo("195.00");
        // Il mese della serata: una riga con incasso, spostamento in cassa e quanto resta
        mvc.perform(get(base).param("mese", YearMonth.from(INIZIO.plusDays(1)).toString()).with(serale))
                .andExpect(content().string(containsString("+232,60 €")))
                .andExpect(content().string(containsString("−195,00 €")))
                .andExpect(content().string(containsString("81,60 €")))
                .andExpect(content().string(containsString("Verso Cassa di prova")));
    }

    @Test
    void ilContoCheRiceveIlGirocontoNonServeGestirlo() throws Exception {
        // Chi ha solo il permesso della cassa di prova non può spostare soldi dal bar
        var coppia = prova.nuovaCoppia("50.00");
        mvc.perform(post("/cassa/conti/{id}/giroconto", coppia.puntoIncontro())
                        .with(user(utente(PERMESSO_CASSA))).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString())
                        .param("importo", "10.00")
                        .param("contoA", String.valueOf(coppia.cassa())))
                .andExpect(status().isForbidden());
        assertThat(prova.saldo(coppia.puntoIncontro())).isEqualByComparingTo("50.00");
    }

    @Test
    void iMovimentiSiVedonoMesePerMese() throws Exception {
        long cassa = prova.nuovoConto("Cassa del mese " + UUID.randomUUID(), PERMESSO_CASSA, "100.00", null);
        var cassiere = user(utente(PERMESSO_CASSA));
        String base = "/cassa/conti/" + cassa;
        LocalDate giorno = INIZIO.plusDays(1);
        mvc.perform(post(base + "/spesa").with(cassiere).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", giorno.toString())
                        .param("importo", "12.50")
                        .param("categoriaId", String.valueOf(categorie.idObbligatorio("Materiale di consumo")))
                        .param("descrizione", "Tovaglioli"))
                .andExpect(redirectedUrl(base));

        mvc.perform(get(base).param("mese", YearMonth.from(giorno).toString()).with(cassiere))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tovaglioli")))
                .andExpect(content().string(containsString("−12,50 €")));
        // Un mese fuori dall'intervallo (o non valido) mostra il mese corrente
        mvc.perform(get(base).param("mese", "1999-01").with(cassiere)).andExpect(status().isOk());
        mvc.perform(get(base).param("mese", "boh").with(cassiere)).andExpect(status().isOk());
    }

    @Test
    void leBanconoteDevonoEssereMultipliDi5() throws Exception {
        long bar = prova.nuovaCoppia("0").puntoIncontro();
        mvc.perform(post("/cassa/conti/{id}/conteggio/riepilogo", bar).with(user(utente(PERMESSO_BAR))).with(csrf())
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
        long bar = prova.nuovaCoppia("0").puntoIncontro();
        mvc.perform(post("/cassa/conti/{id}/conteggio/riepilogo", bar).with(user(utente(PERMESSO_BAR))).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Inserisci il totale delle banconote")));
        long cassa = prova.nuovoConto("Altra cassa " + UUID.randomUUID(), PERMESSO_CASSA, "0", null);
        mvc.perform(post("/cassa/conti/{id}/spesa", cassa).with(user(utente(PERMESSO_CASSA))).with(csrf())
                        .param("clientUuid", UUID.randomUUID().toString())
                        .param("data", INIZIO.plusDays(1).toString())
                        .param("importo", "5"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Scegli la categoria")));
    }
}
