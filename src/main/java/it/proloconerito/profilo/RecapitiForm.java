package it.proloconerito.profilo;

import java.util.Locale;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import it.proloconerito.soci.Socio;

/** I recapiti che ognuno corregge da sé: telefono e residenza. */
public class RecapitiForm {

    @Pattern(regexp = "\\+?[0-9 ]{6,20}", message = "Solo cifre e spazi, eventualmente con il + iniziale")
    private String telefono;

    @Size(max = 120, message = "Al massimo 120 caratteri")
    private String indirizzo;

    @Pattern(regexp = "[0-9]{5}", message = "Il CAP ha 5 cifre")
    private String cap;

    @Size(max = 60, message = "Al massimo 60 caratteri")
    private String comune;

    @Pattern(regexp = "[A-Z]{2}", message = "La sigla della provincia ha 2 lettere")
    private String provincia;

    public static RecapitiForm da(Socio s) {
        var form = new RecapitiForm();
        form.telefono = s.telefono();
        form.indirizzo = s.indirizzo();
        form.cap = s.cap();
        form.comune = s.comune();
        form.provincia = s.provincia();
        return form;
    }

    private static String pulito(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = pulito(telefono); }
    public String getIndirizzo() { return indirizzo; }
    public void setIndirizzo(String indirizzo) { this.indirizzo = pulito(indirizzo); }
    public String getCap() { return cap; }
    public void setCap(String cap) { this.cap = pulito(cap); }
    public String getComune() { return comune; }
    public void setComune(String comune) { this.comune = pulito(comune); }
    public String getProvincia() { return provincia; }
    public void setProvincia(String provincia) {
        String p = pulito(provincia);
        this.provincia = p == null ? null : p.toUpperCase(Locale.ROOT);
    }
}
