package it.proloconerito.email;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import it.proloconerito.TestcontainersConfiguration;

/** I testi in resources/email diventano email con testo, HTML, pulsante e firma. */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ModelliEmailTest {

    @Autowired
    ModelliEmail modelli;

    @Test
    void lInvitoHaOggettoSegnapostoPulsanteEFirma() {
        Email e = modelli.componi("invito", "socio@example.org", Map.of(
                "nome", "Ada <b>", "email", "socio@example.org", "giorni", "7",
                "link", "https://app.example.org/accesso/attiva?token=abc"));

        assertThat(e.oggetto()).isEqualTo("Il tuo accesso all'app della Pro Loco Nerito");
        assertThat(e.testo())
                .startsWith("Ciao Ada <b>,")
                .contains("Scegli la password:\nhttps://app.example.org/accesso/attiva?token=abc")
                .contains("vale 7 giorni")
                .contains("Pro Loco Nerito APS")
                .doesNotContain("{", "#", "[");
        assertThat(e.html())
                .contains("cid:logo")
                .contains("href=\"https://app.example.org/accesso/attiva?token=abc\"")
                .contains("Ciao Ada &lt;b&gt;,")
                .contains("Pro Loco Nerito APS");
    }

    @Test
    void ancheIlResetSiCompone() {
        Email e = modelli.componi("reimposta", "socio@example.org", Map.of(
                "nome", "Ada", "email", "socio@example.org", "link", "https://x/accesso/reimposta?token=t"));
        assertThat(e.oggetto()).contains("Nuova password");
        assertThat(e.testo()).contains("https://x/accesso/reimposta?token=t").doesNotContain("{");
    }
}
