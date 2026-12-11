package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/**
 * Saldo di partenza di un conto, o contanti di partenza di un cassetto: quanto c'era il giorno
 * indicato, prima delle registrazioni di quel giorno. Si imposta una volta sola.
 */
public class PartenzaForm {

    @NotNull(message = "Indica quanto c'era (anche 0)")
    @Digits(integer = 10, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal importo;

    @NotNull(message = "Indica il giorno")
    private LocalDate data;

    public static PartenzaForm di(BigDecimal importo, LocalDate data) {
        var form = new PartenzaForm();
        form.importo = importo;
        form.data = data;
        return form;
    }

    public BigDecimal getImporto() { return importo; }
    public void setImporto(BigDecimal importo) { this.importo = importo; }
    public LocalDate getData() { return data; }
    public void setData(LocalDate data) { this.data = data; }
}
