package it.proloconerito.puntoincontro;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/**
 * Impostazioni del punto incontro: contanti iniziali e data, che non si cambiano più
 * dopo la prima serata (lo controlla il database).
 */
public class ImpostazioniForm {

    @NotNull(message = "Indica i contanti nel cassetto (anche 0)")
    @DecimalMin(value = "0.00", message = "Non può essere negativo")
    @Digits(integer = 10, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal contantiIniziali;

    @NotNull(message = "Indica la data")
    private LocalDate dataInizio;

    public static ImpostazioniForm da(Cassetto cassetto) {
        var form = new ImpostazioniForm();
        form.contantiIniziali = cassetto.contantiIniziali();
        form.dataInizio = cassetto.dataInizio();
        return form;
    }

    public BigDecimal getContantiIniziali() { return contantiIniziali; }
    public void setContantiIniziali(BigDecimal contantiIniziali) { this.contantiIniziali = contantiIniziali; }
    public LocalDate getDataInizio() { return dataInizio; }
    public void setDataInizio(LocalDate dataInizio) { this.dataInizio = dataInizio; }
}
