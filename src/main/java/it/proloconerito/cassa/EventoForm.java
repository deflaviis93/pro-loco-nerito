package it.proloconerito.cassa;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Creazione e modifica di un evento. */
public class EventoForm {

    @NotBlank(message = "Il nome è obbligatorio")
    @Size(max = 60, message = "Al massimo 60 caratteri")
    private String nome;

    private boolean vincolato;

    private LocalDate dataInizio;

    private LocalDate dataFine;

    @Size(max = 500, message = "Al massimo 500 caratteri")
    private String note;

    private boolean attivo = true;

    public static EventoForm da(Evento e) {
        var form = new EventoForm();
        form.nome = e.nome();
        form.vincolato = e.vincolato();
        form.dataInizio = e.dataInizio();
        form.dataFine = e.dataFine();
        form.note = e.note();
        form.attivo = e.attivo();
        return form;
    }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome == null ? null : nome.strip(); }
    public boolean isVincolato() { return vincolato; }
    public void setVincolato(boolean vincolato) { this.vincolato = vincolato; }
    public LocalDate getDataInizio() { return dataInizio; }
    public void setDataInizio(LocalDate dataInizio) { this.dataInizio = dataInizio; }
    public LocalDate getDataFine() { return dataFine; }
    public void setDataFine(LocalDate dataFine) { this.dataFine = dataFine; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note == null || note.isBlank() ? null : note.strip(); }
    public boolean isAttivo() { return attivo; }
    public void setAttivo(boolean attivo) { this.attivo = attivo; }
}
