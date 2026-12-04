package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Impostazioni di un conto. Tipo e codice sono fissi; saldo iniziale e data
 * non si cambiano più dopo la prima registrazione (lo controlla il database).
 */
public class ContoForm {

    @NotBlank(message = "Il nome è obbligatorio")
    @Size(max = 60, message = "Al massimo 60 caratteri")
    private String nome;

    @NotNull(message = "Il saldo iniziale è obbligatorio (anche 0)")
    @Digits(integer = 10, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal saldoIniziale = BigDecimal.ZERO;

    @NotNull(message = "La data del saldo iniziale è obbligatoria")
    private LocalDate dataSaldoIniziale;

    /** Solo per i conti con conteggio di chiusura. */
    @DecimalMin(value = "0.00", message = "Il fondo cassa non può essere negativo")
    @Digits(integer = 10, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal fondoCassa;

    public static ContoForm da(Conto conto) {
        var form = new ContoForm();
        form.nome = conto.nome();
        form.saldoIniziale = conto.saldoIniziale();
        form.dataSaldoIniziale = conto.dataSaldoIniziale();
        form.fondoCassa = conto.fondoCassa();
        return form;
    }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome == null ? null : nome.strip(); }
    public BigDecimal getSaldoIniziale() { return saldoIniziale; }
    public void setSaldoIniziale(BigDecimal saldoIniziale) { this.saldoIniziale = saldoIniziale; }
    public LocalDate getDataSaldoIniziale() { return dataSaldoIniziale; }
    public void setDataSaldoIniziale(LocalDate dataSaldoIniziale) { this.dataSaldoIniziale = dataSaldoIniziale; }
    public BigDecimal getFondoCassa() { return fondoCassa; }
    public void setFondoCassa(BigDecimal fondoCassa) { this.fondoCassa = fondoCassa; }
}
