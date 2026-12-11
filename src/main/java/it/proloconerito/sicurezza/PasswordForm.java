package it.proloconerito.sicurezza;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Scelta della password, dal link di invito o di reset. */
public class PasswordForm {

    private String token;

    @NotBlank(message = "Scegli una password")
    @Size(min = AmministratoreIniziale.LUNGHEZZA_MINIMA_PASSWORD,
          message = "Almeno " + AmministratoreIniziale.LUNGHEZZA_MINIMA_PASSWORD + " caratteri")
    private String password;

    private String conferma;

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getConferma() { return conferma; }
    public void setConferma(String conferma) { this.conferma = conferma; }
}
