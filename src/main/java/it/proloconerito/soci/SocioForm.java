package it.proloconerito.soci;

import java.time.LocalDate;
import java.util.Locale;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Inserimento e modifica di un socio. I campi vuoti diventano null. */
public class SocioForm {

    @NotBlank(message = "Il nome è obbligatorio")
    @Size(max = 60, message = "Al massimo 60 caratteri")
    private String nome;

    @NotBlank(message = "Il cognome è obbligatorio")
    @Size(max = 60, message = "Al massimo 60 caratteri")
    private String cognome;

    @Email(message = "Indirizzo email non valido")
    @Size(max = 254, message = "Al massimo 254 caratteri")
    private String email;

    @Pattern(regexp = "\\+?[0-9 ]{6,20}", message = "Solo cifre e spazi, eventualmente con il + iniziale")
    private String telefono;

    private String codiceFiscale;

    @PastOrPresent(message = "La data di nascita non può essere nel futuro")
    private LocalDate dataNascita;

    @Size(max = 60, message = "Al massimo 60 caratteri")
    private String luogoNascita;

    @Size(max = 120, message = "Al massimo 120 caratteri")
    private String indirizzo;

    @Pattern(regexp = "[0-9]{5}", message = "Il CAP ha 5 cifre")
    private String cap;

    @Size(max = 60, message = "Al massimo 60 caratteri")
    private String comune;

    @Pattern(regexp = "[A-Z]{2}", message = "La sigla della provincia ha 2 lettere")
    private String provincia;

    private LocalDate dataAmmissione;

    private LocalDate dataCessazione;

    @Size(max = 500, message = "Al massimo 500 caratteri")
    private String note;

    public static SocioForm da(Socio s) {
        var form = new SocioForm();
        form.nome = s.nome();
        form.cognome = s.cognome();
        form.email = s.email();
        form.telefono = s.telefono();
        form.codiceFiscale = s.codiceFiscale();
        form.dataNascita = s.dataNascita();
        form.luogoNascita = s.luogoNascita();
        form.indirizzo = s.indirizzo();
        form.cap = s.cap();
        form.comune = s.comune();
        form.provincia = s.provincia();
        form.dataAmmissione = s.dataAmmissione();
        form.dataCessazione = s.dataCessazione();
        form.note = s.note();
        return form;
    }

    private static String pulito(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static String maiuscolo(String s) {
        String p = pulito(s);
        return p == null ? null : p.toUpperCase(Locale.ROOT);
    }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = pulito(nome); }
    public String getCognome() { return cognome; }
    public void setCognome(String cognome) { this.cognome = pulito(cognome); }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = pulito(email); }
    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = pulito(telefono); }
    public String getCodiceFiscale() { return codiceFiscale; }
    public void setCodiceFiscale(String codiceFiscale) {
        String p = maiuscolo(codiceFiscale);
        this.codiceFiscale = p == null ? null : p.replace(" ", "");
    }
    public LocalDate getDataNascita() { return dataNascita; }
    public void setDataNascita(LocalDate dataNascita) { this.dataNascita = dataNascita; }
    public String getLuogoNascita() { return luogoNascita; }
    public void setLuogoNascita(String luogoNascita) { this.luogoNascita = pulito(luogoNascita); }
    public String getIndirizzo() { return indirizzo; }
    public void setIndirizzo(String indirizzo) { this.indirizzo = pulito(indirizzo); }
    public String getCap() { return cap; }
    public void setCap(String cap) { this.cap = pulito(cap); }
    public String getComune() { return comune; }
    public void setComune(String comune) { this.comune = pulito(comune); }
    public String getProvincia() { return provincia; }
    public void setProvincia(String provincia) { this.provincia = maiuscolo(provincia); }
    public LocalDate getDataAmmissione() { return dataAmmissione; }
    public void setDataAmmissione(LocalDate dataAmmissione) { this.dataAmmissione = dataAmmissione; }
    public LocalDate getDataCessazione() { return dataCessazione; }
    public void setDataCessazione(LocalDate dataCessazione) { this.dataCessazione = dataCessazione; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = pulito(note); }
}
