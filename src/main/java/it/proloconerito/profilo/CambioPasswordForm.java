package it.proloconerito.profilo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import it.proloconerito.sicurezza.AmministratoreIniziale;

/** Cambio della password dal profilo: serve quella attuale. */
public class CambioPasswordForm {

    @NotBlank(message = "Scrivi la password attuale")
    private String attuale;

    @NotBlank(message = "Scegli la nuova password")
    @Size(min = AmministratoreIniziale.LUNGHEZZA_MINIMA_PASSWORD,
          message = "Almeno " + AmministratoreIniziale.LUNGHEZZA_MINIMA_PASSWORD + " caratteri")
    private String nuova;

    private String conferma;

    public String getAttuale() { return attuale; }
    public void setAttuale(String attuale) { this.attuale = attuale; }
    public String getNuova() { return nuova; }
    public void setNuova(String nuova) { this.nuova = nuova; }
    public String getConferma() { return conferma; }
    public void setConferma(String conferma) { this.conferma = conferma; }
}
