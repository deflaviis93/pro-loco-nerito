package it.proloconerito.cassa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.sicurezza.UtenteAutenticato;

/** Scontrini e fatture delle spese: con la spesa o dopo, chi li vede, spese da completare. File inventati. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CassaDiProva.class})
class GiustificativiTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0};
    private static final byte[] PDF = "%PDF-1.4\n% fattura inventata\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    MockMvc mvc;

    @Autowired
    CassaDiProva prova;

    @Autowired
    CategorieRepository categorie;

    @Autowired
    JdbcClient jdbc;

    private UtenteAutenticato utente(String... permessi) {
        Set<GrantedAuthority> authorities = Arrays.stream(permessi)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toSet());
        return new UtenteAutenticato(prova.idAmministratore(), "prova", "Utente", "Di Prova", null, authorities);
    }

    private static MockMultipartFile file(String nome, byte[] contenuto) {
        return new MockMultipartFile("file", nome, "application/octet-stream", contenuto);
    }

    /** Una spesa dal conto, con i file dati (anche nessuno). */
    private MockMultipartHttpServletRequestBuilder spesa(long conto, UUID uuid, MockMultipartFile... file) {
        var richiesta = multipart("/cassa/conti/spesa");
        for (MockMultipartFile f : file) {
            richiesta.file(f);
        }
        richiesta.param("clientUuid", uuid.toString())
                .param("conto", String.valueOf(conto))
                .param("importo", "42.50")
                .param("data", CassaDiProva.INIZIO.plusDays(1).toString())
                .param("categoriaId", String.valueOf(categorie.selezionabili(TipoMovimento.SPESA).getFirst().id()))
                .param("descrizione", "Bolletta luce di prova");
        richiesta.with(csrf()).with(user(utente(CassaDiProva.PERMESSO_CASSA)));
        return richiesta;
    }

    private long movimento(UUID uuid) {
        return jdbc.sql("SELECT id FROM movimenti WHERE client_uuid = :u").param("u", uuid).query(Long.class).single();
    }

    private List<String> pagine(long movimento) {
        return jdbc.sql("""
                SELECT f.tipo_mime FROM giustificativi_file f JOIN giustificativi g ON g.id = f.giustificativo_id
                WHERE g.movimento_id = :m AND g.annullato_il IS NULL ORDER BY g.id, f.pagina
                """).param("m", movimento).query(String.class).list();
    }

    @Test
    void laSpesaSiRegistraConLeFotoDelloScontrino() throws Exception {
        long cassa = prova.nuovaCoppia("100.00").cassa();
        UUID uuid = UUID.randomUUID();
        mvc.perform(spesa(cassa, uuid, file("scontrino.jpg", JPEG), file("fattura.pdf", PDF)))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("messaggio", containsString("Scrivi il numero")));

        long id = movimento(uuid);
        assertThat(pagine(id)).containsExactly("image/jpeg", "application/pdf");

        String pagina = mvc.perform(get("/cassa/movimenti/" + id).with(user(utente("CASSA_LETTURA"))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Bolletta luce di prova")))
                .andExpect(content().string(containsString("2 pagine")))
                .andExpect(content().string(not(containsString("Salva il giustificativo"))))
                .andReturn().getResponse().getContentAsString();
        long fileId = jdbc.sql("""
                SELECT f.id FROM giustificativi_file f JOIN giustificativi g ON g.id = f.giustificativo_id
                WHERE g.movimento_id = :m AND f.pagina = 1
                """).param("m", id).query(Long.class).single();
        assertThat(pagina).contains("/cassa/movimenti/" + id + "/file/" + fileId);
        mvc.perform(get("/cassa/movimenti/" + id + "/file/" + fileId).with(user(utente("CASSA_LETTURA"))))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(JPEG))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void ilCampoDelleFotoHaGliAttributiPerLaCompressione() throws Exception {
        long cassa = prova.nuovaCoppia("100.00").cassa();
        mvc.perform(get("/cassa/conti/spesa").param("conto", String.valueOf(cassa))
                        .with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-giustificativo")))
                .andExpect(content().string(containsString("data-anteprime-di=\"file\"")));
    }

    @Test
    void senzaScontrinoLaSpesaRestaDaCompletareFinoAlMotivo() throws Exception {
        long cassa = prova.nuovaCoppia("100.00").cassa();
        UUID uuid = UUID.randomUUID();
        mvc.perform(spesa(cassa, uuid)).andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("messaggio", "Spesa registrata."));
        long id = movimento(uuid);

        mvc.perform(get("/cassa/conti").with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(content().string(containsString("senza giustificativo")))
                .andExpect(content().string(containsString("/cassa/conti/da-completare")));
        mvc.perform(get("/cassa/conti/da-completare").param("conto", String.valueOf(cassa))
                        .with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(content().string(containsString("/cassa/movimenti/" + id)));

        mvc.perform(post("/cassa/movimenti/" + id + "/motivo").param("motivo", "  Acquisto da un privato ")
                        .with(csrf()).with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(status().is3xxRedirection());
        assertThat(jdbc.sql("SELECT motivo_senza_documento FROM movimenti WHERE id = :id").param("id", id)
                .query(String.class).single()).isEqualTo("Acquisto da un privato");
        mvc.perform(get("/cassa/conti/da-completare").param("conto", String.valueOf(cassa))
                        .with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(content().string(not(containsString("/cassa/movimenti/" + id))));
    }

    @Test
    void loScontrinoSiAggiungeDopoESiPuoTogliere() throws Exception {
        long cassa = prova.nuovaCoppia("100.00").cassa();
        UUID uuid = UUID.randomUUID();
        mvc.perform(spesa(cassa, uuid)).andExpect(status().is3xxRedirection());
        long id = movimento(uuid);

        mvc.perform(multipart("/cassa/movimenti/" + id + "/giustificativi").file(file("foto.jpg", JPEG))
                        .with(csrf()).with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("messaggio", containsString("scrivi il numero")));
        assertThat(pagine(id)).containsExactly("image/jpeg");
        assertThat(jdbc.sql("SELECT count(*) FROM v_uscite_da_completare WHERE id = :id").param("id", id)
                .query(Integer.class).single()).isZero();

        long giustificativo = jdbc.sql("SELECT id FROM giustificativi WHERE movimento_id = :m").param("m", id)
                .query(Long.class).single();
        mvc.perform(post("/cassa/movimenti/" + id + "/giustificativi/" + giustificativo + "/annulla")
                        .with(csrf()).with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(status().is3xxRedirection());
        assertThat(pagine(id)).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM v_uscite_da_completare WHERE id = :id").param("id", id)
                .query(Integer.class).single()).isOne();
    }

    @Test
    void unFileCheNonEFotoNePdfNonRegistraNiente() throws Exception {
        long cassa = prova.nuovaCoppia("100.00").cassa();
        UUID uuid = UUID.randomUUID();
        mvc.perform(spesa(cassa, uuid, file("scontrino.jpg", JPEG), file("virus.pdf", "MZ eseguibile".getBytes())))
                .andExpect(status().isOk())
                .andExpect(model().attribute("problemi", org.hamcrest.Matchers.hasItem(containsString("non è un PDF"))))
                .andExpect(model().attribute("fileDaRiscegliere", true));
        assertThat(jdbc.sql("SELECT count(*) FROM movimenti WHERE client_uuid = :u").param("u", uuid)
                .query(Integer.class).single()).isZero();
    }

    @Test
    void unDoppioInvioNonDuplicaNeSpesaNeScontrino() throws Exception {
        long cassa = prova.nuovaCoppia("100.00").cassa();
        UUID uuid = UUID.randomUUID();
        mvc.perform(spesa(cassa, uuid, file("scontrino.jpg", JPEG))).andExpect(status().is3xxRedirection());
        mvc.perform(spesa(cassa, uuid, file("scontrino.jpg", JPEG))).andExpect(status().is3xxRedirection());
        assertThat(pagine(movimento(uuid))).hasSize(1);
    }

    @Test
    void servonoIPermessiDelConto() throws Exception {
        var coppia = prova.nuovaCoppia("100.00");
        UUID uuid = UUID.randomUUID();
        mvc.perform(spesa(coppia.cassa(), uuid, file("scontrino.jpg", JPEG))).andExpect(status().is3xxRedirection());
        long id = movimento(uuid);
        long fileId = jdbc.sql("""
                SELECT f.id FROM giustificativi_file f JOIN giustificativi g ON g.id = f.giustificativo_id
                WHERE g.movimento_id = :m
                """).param("m", id).query(Long.class).single();

        // Chi gestisce un altro conto non vede né il movimento né lo scontrino
        mvc.perform(get("/cassa/movimenti/" + id).with(user(utente(CassaDiProva.PERMESSO_ALTRO))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/cassa/movimenti/" + id + "/file/" + fileId).with(user(utente(CassaDiProva.PERMESSO_ALTRO))))
                .andExpect(status().isForbidden());
        // Chi consulta e basta non aggiunge, non toglie, non scrive motivi
        mvc.perform(multipart("/cassa/movimenti/" + id + "/giustificativi").file(file("foto.jpg", JPEG))
                        .with(csrf()).with(user(utente("CASSA_LETTURA"))))
                .andExpect(status().isForbidden());
        mvc.perform(post("/cassa/movimenti/" + id + "/motivo").param("motivo", "boh")
                        .with(csrf()).with(user(utente("CASSA_LETTURA"))))
                .andExpect(status().isForbidden());
        // Una pagina di un altro movimento non si apre da qui
        mvc.perform(get("/cassa/movimenti/" + (id + 100000) + "/file/" + fileId).with(user(utente("CASSA_LETTURA"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void iGirocontiNonHannoGiustificativi() throws Exception {
        var coppia = prova.nuovaCoppia("100.00");
        UUID uuid = UUID.randomUUID();
        mvc.perform(post("/cassa/conti/giroconto").with(csrf())
                        .with(user(utente(CassaDiProva.PERMESSO_CASSA)))
                        .param("clientUuid", uuid.toString()).param("importo", "10.00")
                        .param("data", CassaDiProva.INIZIO.plusDays(1).toString())
                        .param("direzione", coppia.cassa() + "-" + coppia.altro()))
                .andExpect(status().is3xxRedirection());
        long id = movimento(uuid);
        mvc.perform(multipart("/cassa/movimenti/" + id + "/giustificativi").file(file("foto.jpg", JPEG))
                        .with(csrf()).with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(status().isBadRequest());
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO giustificativi (movimento_id, caricato_da) VALUES (:m, :u)")
                .param("m", id).param("u", prova.idAmministratore()).update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("giroconto");
    }

    @Test
    void ilDatabaseNonFaCancellareNeCambiareIFile() throws Exception {
        long cassa = prova.nuovaCoppia("100.00").cassa();
        UUID uuid = UUID.randomUUID();
        mvc.perform(spesa(cassa, uuid, file("scontrino.jpg", JPEG))).andExpect(status().is3xxRedirection());
        long id = movimento(uuid);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM giustificativi WHERE movimento_id = :m").param("m", id).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("""
                UPDATE giustificativi_file SET chiave_file = 'giustificativi/altro'
                WHERE giustificativo_id IN (SELECT id FROM giustificativi WHERE movimento_id = :m)
                """).param("m", id).update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void lArchivioMostraGliScontriniDeiContiVisibili() throws Exception {
        var coppia = prova.nuovaCoppia("100.00");
        UUID uuid = UUID.randomUUID();
        mvc.perform(spesa(coppia.cassa(), uuid, file("scontrino.jpg", JPEG), file("retro.pdf", PDF)))
                .andExpect(status().is3xxRedirection());
        long id = movimento(uuid);
        long numero = jdbc.sql("SELECT numero_prog FROM giustificativi WHERE movimento_id = :m").param("m", id)
                .query(Long.class).single();
        String mese = YearMonth.from(CassaDiProva.INIZIO.plusDays(1)).toString();

        mvc.perform(get("/cassa/giustificativi").param("mese", mese).param("conto", String.valueOf(coppia.cassa()))
                        .with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/cassa/movimenti/" + id + "\"")))
                .andExpect(content().string(containsString("N. " + numero)))
                .andExpect(content().string(containsString("Bolletta luce di prova")))
                .andExpect(content().string(containsString("2 pagine")))
                .andExpect(content().string(containsString("/cassa/movimenti/" + id + "/file/")));
        // Tutti i conti, per chi ha la lettura
        mvc.perform(get("/cassa/giustificativi").param("mese", mese).with(user(utente("CASSA_LETTURA"))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/cassa/movimenti/" + id + "\"")));
        // Chi gestisce un altro conto non lo vede, e non può chiedere quel conto
        mvc.perform(get("/cassa/giustificativi").param("mese", mese)
                        .with(user(utente(CassaDiProva.PERMESSO_ALTRO))))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("href=\"/cassa/movimenti/" + id + "\""))));
        mvc.perform(get("/cassa/giustificativi").param("conto", String.valueOf(coppia.cassa()))
                        .with(user(utente(CassaDiProva.PERMESSO_ALTRO))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/cassa/giustificativi").with(user(utente("PUNTO_INCONTRO"))))
                .andExpect(status().isForbidden());

        // Annullato, sparisce
        long giustificativo = jdbc.sql("SELECT id FROM giustificativi WHERE movimento_id = :m").param("m", id)
                .query(Long.class).single();
        mvc.perform(post("/cassa/movimenti/" + id + "/giustificativi/" + giustificativo + "/annulla")
                        .with(csrf()).with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/cassa/giustificativi").param("mese", mese).param("conto", String.valueOf(coppia.cassa()))
                        .with(user(utente(CassaDiProva.PERMESSO_CASSA))))
                .andExpect(content().string(containsString("Nessun giustificativo in questo mese")));
    }
}
