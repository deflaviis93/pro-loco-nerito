package it.proloconerito.documenti;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Dati di un documento (il file, al caricamento, arriva a parte). I campi vuoti diventano null. */
public class DocumentoForm {

    @NotNull(message = "Scegli la categoria")
    private CategoriaDocumento categoria;

    @NotBlank(message = "Il titolo è obbligatorio")
    @Size(max = 200, message = "Al massimo 200 caratteri")
    private String titolo;

    @NotNull(message = "La data è obbligatoria")
    private LocalDate dataDocumento;

    @Size(max = 2000, message = "Al massimo 2000 caratteri")
    private String descrizione;

    @NotNull(message = "Scegli chi può vederlo")
    private Visibilita visibilita = Visibilita.SOCI;

    public static DocumentoForm da(Documento d) {
        var form = new DocumentoForm();
        form.categoria = d.categoria();
        form.titolo = d.titolo();
        form.dataDocumento = d.dataDocumento();
        form.descrizione = d.descrizione();
        form.visibilita = d.visibilita();
        return form;
    }

    private static String pulito(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    public CategoriaDocumento getCategoria() { return categoria; }

    public void setCategoria(CategoriaDocumento categoria) { this.categoria = categoria; }

    public String getTitolo() { return titolo; }

    public void setTitolo(String titolo) { this.titolo = pulito(titolo); }

    public LocalDate getDataDocumento() { return dataDocumento; }

    public void setDataDocumento(LocalDate dataDocumento) { this.dataDocumento = dataDocumento; }

    public String getDescrizione() { return descrizione; }

    public void setDescrizione(String descrizione) { this.descrizione = pulito(descrizione); }

    public Visibilita getVisibilita() { return visibilita; }

    public void setVisibilita(Visibilita visibilita) { this.visibilita = visibilita; }
}
