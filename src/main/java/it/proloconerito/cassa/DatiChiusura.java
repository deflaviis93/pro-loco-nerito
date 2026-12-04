package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Quello che inserisce chi chiude la serata. Passa dal form al riepilogo e poi
 * alla conferma: il client_uuid, generato all'apertura del form, rende la
 * conferma idempotente (un doppio tocco su "Conferma" non crea due chiusure).
 */
public class DatiChiusura {

    @NotNull
    private UUID clientUuid;

    @NotNull(message = "Indica la data della serata")
    private LocalDate data;

    @NotNull(message = "Inserisci il totale delle banconote (anche 0)")
    @DecimalMin(value = "0.00", message = "Non può essere negativo")
    @Digits(integer = 8, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal banconote;

    @NotNull(message = "Inserisci il totale delle monete (anche 0)")
    @DecimalMin(value = "0.00", message = "Non può essere negativo")
    @Digits(integer = 8, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal monete;

    private List<@Valid Spesa> spese = new ArrayList<>();

    @DecimalMin(value = "0.00", message = "Non può essere negativo")
    @Digits(integer = 8, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal versato;

    @Size(max = 500, message = "Al massimo 500 caratteri")
    private String note;

    /** Una spesa pagata con i soldi del cassetto durante la serata. */
    public static class Spesa {

        @Size(max = 200, message = "Al massimo 200 caratteri")
        private String descrizione;

        @DecimalMin(value = "0.01", message = "L'importo deve essere positivo")
        @Digits(integer = 8, fraction = 2, message = "Al massimo due decimali")
        private BigDecimal importo;

        private Long categoriaId;

        /** Riga lasciata vuota nel form: si ignora. */
        public boolean vuota() {
            return importo == null && (descrizione == null || descrizione.isBlank());
        }

        public String getDescrizione() { return descrizione; }
        public void setDescrizione(String descrizione) { this.descrizione = descrizione == null ? null : descrizione.strip(); }
        public BigDecimal getImporto() { return importo; }
        public void setImporto(BigDecimal importo) { this.importo = importo; }
        public Long getCategoriaId() { return categoriaId; }
        public void setCategoriaId(Long categoriaId) { this.categoriaId = categoriaId; }
    }

    public BigDecimal totaleSpese() {
        return speseCompilate().stream().map(Spesa::getImporto).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public List<Spesa> speseCompilate() {
        return spese.stream().filter(s -> !s.vuota()).toList();
    }

    public UUID getClientUuid() { return clientUuid; }
    public void setClientUuid(UUID clientUuid) { this.clientUuid = clientUuid; }
    public LocalDate getData() { return data; }
    public void setData(LocalDate data) { this.data = data; }
    public BigDecimal getBanconote() { return banconote; }
    public void setBanconote(BigDecimal banconote) { this.banconote = banconote; }
    public BigDecimal getMonete() { return monete; }
    public void setMonete(BigDecimal monete) { this.monete = monete; }
    public List<Spesa> getSpese() { return spese; }
    public void setSpese(List<Spesa> spese) { this.spese = spese; }
    public BigDecimal getVersato() { return versato; }
    public void setVersato(BigDecimal versato) { this.versato = versato; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note == null || note.isBlank() ? null : note.strip(); }
}
