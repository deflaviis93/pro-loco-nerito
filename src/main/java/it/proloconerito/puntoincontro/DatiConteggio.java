package it.proloconerito.puntoincontro;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Quello che inserisce chi conta i contanti a fine serata. {@code versato}, quanto si
 * porta in cassa, si sceglie nel riepilogo: null finché non si sceglie.
 */
public class DatiConteggio {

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

    @DecimalMin(value = "0.00", message = "Non può essere negativo")
    @Digits(integer = 8, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal versato;

    @Size(max = 500, message = "Al massimo 500 caratteri")
    private String note;

    private static final BigDecimal CINQUE = BigDecimal.valueOf(5);

    /** Le banconote in euro valgono tutte multipli di 5. */
    public boolean banconoteValide() {
        return banconote == null || banconote.remainder(CINQUE).signum() == 0;
    }

    /** Dati sufficienti per calcolare l'incasso. */
    public boolean completo() {
        return banconote != null && monete != null && banconote.signum() >= 0 && monete.signum() >= 0
                && banconoteValide();
    }

    public UUID getClientUuid() { return clientUuid; }
    public void setClientUuid(UUID clientUuid) { this.clientUuid = clientUuid; }
    public LocalDate getData() { return data; }
    public void setData(LocalDate data) { this.data = data; }
    public BigDecimal getBanconote() { return banconote; }
    public void setBanconote(BigDecimal banconote) { this.banconote = banconote; }
    public BigDecimal getMonete() { return monete; }
    public void setMonete(BigDecimal monete) { this.monete = monete; }
    public BigDecimal getVersato() { return versato; }
    public void setVersato(BigDecimal versato) { this.versato = versato; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note == null || note.isBlank() ? null : note.strip(); }
}
