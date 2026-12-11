package it.proloconerito.documenti;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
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

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.soci.SociDiProva;

/** Consultazione, caricamento e archiviazione dei documenti, e chi vede i riservati. File inventati. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, SociDiProva.class})
class DocumentiWebTest {

    private static final byte[] PDF = "%PDF-1.4\n% documento inventato per i test\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    private static final String[] SOCIO = {"DOCUMENTI_LETTURA"};
    private static final String[] CONSIGLIERE = {"DOCUMENTI_LETTURA", "DOCUMENTI_RISERVATI"};
    private static final String[] SEGRETARIO = {"DOCUMENTI_LETTURA", "DOCUMENTI_RISERVATI", "DOCUMENTI_CARICA"};

    @Autowired
    MockMvc mvc;

    @Autowired
    SociDiProva prova;

    @Autowired
    JdbcClient jdbc;

    private UtenteAutenticato utente(String... permessi) {
        Set<GrantedAuthority> authorities = Arrays.stream(permessi)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toSet());
        return new UtenteAutenticato(prova.idAmministratore(), "prova", "Utente", "Di Prova", null, authorities);
    }

    private static String titolo() {
        return "Documento di prova " + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Carica un documento come segretario e ne restituisce l'id. */
    private long carica(String titolo, String visibilita, byte[] contenuto, String nomeFile) throws Exception {
        String redirect = mvc.perform(multipart("/documenti")
                        .file(new MockMultipartFile("file", nomeFile, "application/pdf", contenuto))
                        .param("titolo", titolo)
                        .param("categoria", "VERBALE_ASSEMBLEA")
                        .param("dataDocumento", "2027-04-30")
                        .param("visibilita", visibilita)
                        .with(csrf()).with(user(utente(SEGRETARIO))))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
        return Long.parseLong(redirect.substring("/documenti/".length()));
    }

    private int quantiConTitolo(String titolo) {
        return jdbc.sql("SELECT count(*) FROM documenti WHERE titolo = :t").param("t", titolo)
                .query(Integer.class).single();
    }

    @Test
    void senzaPermessiNonSiVedonoEnonSiCaricano() throws Exception {
        mvc.perform(get("/documenti").with(user(utente("CASSA_LETTURA")))).andExpect(status().isForbidden());
        mvc.perform(get("/documenti/nuovo").with(user(utente(SOCIO)))).andExpect(status().isForbidden());
        String titolo = titolo();
        mvc.perform(multipart("/documenti")
                        .file(new MockMultipartFile("file", "statuto.pdf", "application/pdf", PDF))
                        .param("titolo", titolo).param("categoria", "STATUTO")
                        .param("dataDocumento", "2027-01-01").param("visibilita", "SOCI")
                        .with(csrf()).with(user(utente(SOCIO))))
                .andExpect(status().isForbidden());
        assertThat(quantiConTitolo(titolo)).isZero();
    }

    @Test
    void siCaricaUnPdfESiApreOSiScarica() throws Exception {
        String titolo = titolo();
        long id = carica(titolo, "SOCI", PDF, "Verbale assemblea.PDF");

        mvc.perform(get("/documenti/" + id).with(user(utente(SOCIO))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(titolo)))
                .andExpect(content().string(not(containsString("Archivia"))));

        mvc.perform(get("/documenti/" + id + "/file").with(user(utente(SOCIO))))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(PDF))
                .andExpect(header().string("Content-Disposition", containsString("inline")))
                .andExpect(header().string("Content-Disposition", containsString("Verbale assemblea.pdf")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));

        mvc.perform(get("/documenti/" + id + "/file").param("scarica", "1").with(user(utente(SOCIO))))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("attachment")));

        var riga = jdbc.sql("SELECT tipo_mime, dimensione, sha256 FROM documenti WHERE id = :id").param("id", id)
                .query().singleRow();
        assertThat(riga.get("tipo_mime")).isEqualTo("application/pdf");
        assertThat(riga.get("dimensione")).isEqualTo((long) PDF.length);
        assertThat((String) riga.get("sha256")).hasSize(64);
    }

    @Test
    void iRiservatiLiVedeSoloIlDirettivo() throws Exception {
        String pubblico = titolo();
        String riservato = titolo();
        carica(pubblico, "SOCI", PDF, "pubblico.pdf");
        long idRiservato = carica(riservato, "DIRETTIVO", PDF, "riservato.pdf");

        mvc.perform(get("/documenti").with(user(utente(SOCIO))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(pubblico)))
                .andExpect(content().string(not(containsString(riservato))));
        // Per chi non può vederlo, il riservato non esiste
        mvc.perform(get("/documenti/" + idRiservato).with(user(utente(SOCIO)))).andExpect(status().isNotFound());
        mvc.perform(get("/documenti/" + idRiservato + "/file").with(user(utente(SOCIO)))).andExpect(status().isNotFound());

        mvc.perform(get("/documenti").with(user(utente(CONSIGLIERE))))
                .andExpect(content().string(containsString(riservato)));
        mvc.perform(get("/documenti/" + idRiservato + "/file").with(user(utente(CONSIGLIERE))))
                .andExpect(status().isOk());
    }

    @Test
    void chiCaricaSenzaIRiservatiNonPuoRendereRiservatoUnDocumento() throws Exception {
        String titolo = titolo();
        mvc.perform(multipart("/documenti")
                        .file(new MockMultipartFile("file", "bozza.pdf", "application/pdf", PDF))
                        .param("titolo", titolo).param("categoria", "ALTRO")
                        .param("dataDocumento", "2027-02-01").param("visibilita", "DIRETTIVO")
                        .with(csrf()).with(user(utente("DOCUMENTI_LETTURA", "DOCUMENTI_CARICA"))))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "visibilita"));
        assertThat(quantiConTitolo(titolo)).isZero();
    }

    @Test
    void siCaricanoSoloPdfEFotoRiconosciutiDalContenuto() throws Exception {
        String titolo = titolo();
        // Si chiama .pdf ma è un testo: conta il contenuto, non il nome
        mvc.perform(multipart("/documenti")
                        .file(new MockMultipartFile("file", "finto.pdf", "application/pdf",
                                "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)))
                        .param("titolo", titolo).param("categoria", "ALTRO")
                        .param("dataDocumento", "2027-02-01").param("visibilita", "SOCI")
                        .with(csrf()).with(user(utente(SEGRETARIO))))
                .andExpect(status().isOk())
                .andExpect(model().attribute("erroreFile", containsString("non è un PDF né una foto")));
        assertThat(quantiConTitolo(titolo)).isZero();

        // Una PNG con il nome sbagliato prende l'estensione giusta
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0};
        long id = carica(titolo(), "SOCI", png, "foto.pdf");
        assertThat(jdbc.sql("SELECT nome_file || ' ' || tipo_mime FROM documenti WHERE id = :id").param("id", id)
                .query(String.class).single()).isEqualTo("foto.png image/png");
    }

    @Test
    void senzaFileOTroppoGrandeNonSiCarica() throws Exception {
        String titolo = titolo();
        mvc.perform(post("/documenti")
                        .param("titolo", titolo).param("categoria", "ALTRO")
                        .param("dataDocumento", "2027-02-01").param("visibilita", "SOCI")
                        .with(csrf()).with(user(utente(SEGRETARIO))))
                .andExpect(status().isOk())
                .andExpect(model().attribute("erroreFile", containsString("Scegli il file")));

        byte[] grande = Arrays.copyOf(PDF, (int) DocumentiService.DIMENSIONE_MASSIMA + 1);
        mvc.perform(multipart("/documenti")
                        .file(new MockMultipartFile("file", "grande.pdf", "application/pdf", grande))
                        .param("titolo", titolo).param("categoria", "ALTRO")
                        .param("dataDocumento", "2027-02-01").param("visibilita", "SOCI")
                        .with(csrf()).with(user(utente(SEGRETARIO))))
                .andExpect(status().isOk())
                .andExpect(model().attribute("erroreFile", containsString("troppo grande")));
        assertThat(quantiConTitolo(titolo)).isZero();
    }

    @Test
    void siModificanoIDatiESiArchivia() throws Exception {
        long id = carica(titolo(), "SOCI", PDF, "verbale.pdf");
        String nuovo = titolo();
        mvc.perform(post("/documenti/" + id).with(csrf()).with(user(utente(SEGRETARIO)))
                        .param("titolo", nuovo).param("categoria", "VERBALE_DIRETTIVO")
                        .param("dataDocumento", "2027-05-02").param("visibilita", "SOCI"))
                .andExpect(status().is3xxRedirection());
        assertThat(jdbc.sql("SELECT categoria FROM documenti WHERE id = :id").param("id", id)
                .query(String.class).single()).isEqualTo("VERBALE_DIRETTIVO");

        mvc.perform(post("/documenti/" + id + "/archivio").param("archiviato", "true")
                        .with(csrf()).with(user(utente(SOCIO))))
                .andExpect(status().isForbidden());
        mvc.perform(post("/documenti/" + id + "/archivio").param("archiviato", "true")
                        .with(csrf()).with(user(utente(SEGRETARIO))))
                .andExpect(status().is3xxRedirection());

        // Archiviato: sparisce dall'elenco, anche se il socio chiede gli archiviati; chi carica li può mostrare
        mvc.perform(get("/documenti").param("archiviati", "true").with(user(utente(SOCIO))))
                .andExpect(content().string(not(containsString(nuovo))));
        mvc.perform(get("/documenti").with(user(utente(SEGRETARIO))))
                .andExpect(content().string(not(containsString(nuovo))));
        mvc.perform(get("/documenti").param("archiviati", "true").with(user(utente(SEGRETARIO))))
                .andExpect(content().string(containsString(nuovo)));
    }

    @Test
    void ilDatabaseNonFaCambiareIlFileNeCancellare() throws Exception {
        long id = carica(titolo(), "SOCI", PDF, "statuto.pdf");
        assertThatThrownBy(() -> jdbc.sql("UPDATE documenti SET chiave_file = 'documenti/altro' WHERE id = :id")
                .param("id", id).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("UPDATE documenti SET sha256 = repeat('0', 64) WHERE id = :id")
                .param("id", id).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM documenti WHERE id = :id").param("id", id).update())
                .isInstanceOf(DataAccessException.class);
    }
}
