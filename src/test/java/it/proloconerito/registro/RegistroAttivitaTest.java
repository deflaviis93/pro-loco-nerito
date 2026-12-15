package it.proloconerito.registro;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;

import it.proloconerito.TestcontainersConfiguration;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.soci.SociDiProva;

/** Registro delle attività: chi ha fatto cosa, senza dati personali; e gli accessi nel log. Dati inventati. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, SociDiProva.class})
@ExtendWith(OutputCaptureExtension.class)
class RegistroAttivitaTest {

    record Riga(long utenteId, String azione, String oggetto, Long oggettoId, String dettagli) {
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    SociDiProva prova;

    @Autowired
    RegistroAttivita registro;

    @Autowired
    JdbcClient jdbc;

    private UtenteAutenticato utente(String... permessi) {
        Set<GrantedAuthority> authorities = Arrays.stream(permessi)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toSet());
        return new UtenteAutenticato(prova.idAmministratore(), "prova", "Utente", "Di Prova", null, authorities);
    }

    private List<Riga> righe(String oggetto, long oggettoId) {
        return jdbc.sql("""
                SELECT utente_id, azione, oggetto, oggetto_id, dettagli FROM registro_attivita
                WHERE oggetto = :o AND oggetto_id = :id ORDER BY id
                """).param("o", oggetto).param("id", oggettoId).query(Riga.class).list();
    }

    @Test
    void ilRegistroNonSiModificaNeSiCancella() {
        long id = prova.idAmministratore();
        jdbc.sql("INSERT INTO registro_attivita (utente_id, azione, oggetto) VALUES (:u, 'PROVA', 'PROVA')")
                .param("u", id).update();
        assertThatThrownBy(() -> jdbc.sql("UPDATE registro_attivita SET dettagli = 'x'").update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM registro_attivita").update())
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void senzaTransazioneNonSiAnnota() {
        assertThatThrownBy(() -> registro.annota(prova.idAmministratore(), Azione.SOCIO_INSERITO, Oggetto.SOCIO, 1L))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void inserimentoEModificaDiUnSocioSiAnnotanoSenzaIValori() throws Exception {
        String email = prova.emailNuova();
        mvc.perform(post("/soci").with(csrf()).with(user(utente("SOCI_SCRITTURA")))
                        .param("nome", "Ilaria").param("cognome", "Inventata").param("email", email)
                        .param("dataAmmissione", "2027-01-01"))
                .andExpect(status().is3xxRedirection());
        long id = jdbc.sql("SELECT id FROM utenti WHERE email = :e").param("e", email).query(Long.class).single();

        mvc.perform(post("/soci/" + id).with(csrf()).with(user(utente("SOCI_SCRITTURA")))
                        .param("nome", "Ilaria").param("cognome", "Inventata").param("email", email)
                        .param("dataAmmissione", "2027-01-01").param("telefono", "333 1234567"))
                .andExpect(status().is3xxRedirection());
        // Salvare senza cambiare nulla non lascia righe
        mvc.perform(post("/soci/" + id).with(csrf()).with(user(utente("SOCI_SCRITTURA")))
                        .param("nome", "Ilaria").param("cognome", "Inventata").param("email", email)
                        .param("dataAmmissione", "2027-01-01").param("telefono", "333 1234567"))
                .andExpect(status().is3xxRedirection());

        long admin = prova.idAmministratore();
        assertThat(righe("SOCIO", id)).containsExactly(
                new Riga(admin, "SOCIO_INSERITO", "SOCIO", id, null),
                new Riga(admin, "SOCIO_MODIFICATO", "SOCIO", id, "campi: telefono"));
    }

    @Test
    void operazioneRifiutataNonLasciaRighe() throws Exception {
        String conta = "SELECT count(*) FROM registro_attivita WHERE azione = 'SOCIO_INSERITO'";
        long prima = jdbc.sql(conta).query(Long.class).single();
        // Codice fiscale già usato: il database rifiuta, il modulo torna con l'errore
        String cf = SociDiProva.codiceFiscale();
        long esistente = prova.nuovo(prova.emailNuova());
        jdbc.sql("UPDATE utenti SET codice_fiscale = :cf WHERE id = :id").param("cf", cf).param("id", esistente)
                .update();
        mvc.perform(post("/soci").with(csrf()).with(user(utente("SOCI_SCRITTURA")))
                        .param("nome", "Carla").param("cognome", "Inventata").param("email", prova.emailNuova())
                        .param("codiceFiscale", cf))
                .andExpect(status().isOk());
        assertThat(jdbc.sql(conta).query(Long.class).single()).isEqualTo(prima);
    }

    @Test
    void ruoliEAccessoSiAnnotano() throws Exception {
        long id = prova.nuovo(prova.emailNuova());
        mvc.perform(post("/utenti/" + id + "/ruoli").with(csrf()).with(user(utente("UTENTI_GESTIONE")))
                        .param("ruolo", "SEGRETARIO"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/soci/" + id + "/accesso").with(csrf()).with(user(utente("UTENTI_GESTIONE")))
                        .param("attivo", "false"))
                .andExpect(status().is3xxRedirection());

        assertThat(righe("SOCIO", id)).extracting(Riga::azione, Riga::dettagli).containsExactly(
                org.assertj.core.groups.Tuple.tuple("RUOLI_CAMBIATI", "ruoli: nessuno → SEGRETARIO"),
                org.assertj.core.groups.Tuple.tuple("ACCESSO_DISABILITATO", null));
    }

    @Test
    void creazioneEArchiviazioneDiUnEventoSiAnnotano() throws Exception {
        String nome = "Sagra inventata " + System.nanoTime();
        mvc.perform(post("/eventi").with(csrf()).with(user(utente("EVENTI_GESTIONE"))).param("nome", nome))
                .andExpect(status().is3xxRedirection());
        long id = jdbc.sql("SELECT id FROM eventi WHERE nome = :n").param("n", nome).query(Long.class).single();
        mvc.perform(post("/eventi/" + id).with(csrf()).with(user(utente("EVENTI_GESTIONE")))
                        .param("nome", nome).param("attivo", "false"))
                .andExpect(status().is3xxRedirection());

        assertThat(righe("EVENTO", id)).extracting(Riga::azione, Riga::dettagli).containsExactly(
                org.assertj.core.groups.Tuple.tuple("EVENTO_CREATO", null),
                org.assertj.core.groups.Tuple.tuple("EVENTO_MODIFICATO", "campi: archiviato"));
    }

    @Test
    void gliAccessiFallitiFinisconoNelLogSenzaIlNomeDigitato(CapturedOutput output) throws Exception {
        mvc.perform(formLogin().user("nome-inventato-xyz").password("sbagliata"));
        assertThat(output).contains("Accesso fallito da").doesNotContain("nome-inventato-xyz");
    }

    @Test
    void gliAccessiNegatiFinisconoNelLogConLUtente(CapturedOutput output) throws Exception {
        mvc.perform(get("/utenti/1/ruoli").with(user(utente("SOCI_LETTURA")))).andExpect(status().isForbidden());
        assertThat(output).contains("Accesso negato: GET /utenti/1/ruoli")
                .contains("[" + prova.idAmministratore() + "]");
    }
}
