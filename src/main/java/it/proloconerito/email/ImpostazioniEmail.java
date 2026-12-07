package it.proloconerito.email;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Impostazioni delle email (variabili PROLOCO_EMAIL_*). L'indirizzo dell'app nei link
 * è fisso e non preso dalla richiesta: un'intestazione Host falsa non può
 * dirottare i link di reset della password.
 *
 * @param mittente indirizzo del mittente, es. "Pro Loco Nerito &lt;noreply@...&gt;"
 * @param urlBase  indirizzo pubblico dell'app, senza la barra finale
 */
@ConfigurationProperties("proloco.email")
public record ImpostazioniEmail(String mittente, @DefaultValue("http://localhost:8080") String urlBase) {

    /** urlBase + percorso, es. link("/accesso/attiva?token=..."). */
    public String link(String percorso) {
        String base = urlBase.endsWith("/") ? urlBase.substring(0, urlBase.length() - 1) : urlBase;
        return base + percorso;
    }
}
