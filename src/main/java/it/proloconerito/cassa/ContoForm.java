package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Dati del form di creazione e modifica di un conto. */
public class ContoForm {

    @NotBlank(message = "Il nome è obbligatorio")
    @Size(max = 60, message = "Al massimo 60 caratteri")
    private String nome;

    @NotNull(message = "Scegli il tipo")
    @Pattern(regexp = "CONTANTI|BANCA", message = "Tipo non valido")
    private String tipo = "CONTANTI";

    @NotNull(message = "Il saldo iniziale è obbligatorio (anche 0)")
    @Digits(integer = 10, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal saldoIniziale = BigDecimal.ZERO;

    @NotNull(message = "La data del saldo iniziale è obbligatoria")
    private LocalDate dataSaldoIniziale;

    @DecimalMin(value = "0.00", message = "Il fondo cassa non può essere negativo")
    @Digits(integer = 10, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal fondoCassa;

    private Long contoVersamentoId;

    private boolean attivo = true;

    public static ContoForm da(Conto conto) {
        var form = new ContoForm();
        form.nome = conto.nome();
        form.tipo = conto.tipo();
        form.saldoIniziale = conto.saldoIniziale();
        form.dataSaldoIniziale = conto.dataSaldoIniziale();
        form.fondoCassa = conto.fondoCassa();
        form.contoVersamentoId = conto.contoVersamentoId();
        form.attivo = conto.attivo();
        return form;
    }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome == null ? null : nome.strip(); }
    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }
    public BigDecimal getSaldoIniziale() { return saldoIniziale; }
    public void setSaldoIniziale(BigDecimal saldoIniziale) { this.saldoIniziale = saldoIniziale; }
    public LocalDate getDataSaldoIniziale() { return dataSaldoIniziale; }
    public void setDataSaldoIniziale(LocalDate dataSaldoIniziale) { this.dataSaldoIniziale = dataSaldoIniziale; }
    public BigDecimal getFondoCassa() { return fondoCassa; }
    public void setFondoCassa(BigDecimal fondoCassa) { this.fondoCassa = fondoCassa; }
    public Long getContoVersamentoId() { return contoVersamentoId; }
    public void setContoVersamentoId(Long contoVersamentoId) { this.contoVersamentoId = contoVersamentoId; }
    public boolean isAttivo() { return attivo; }
    public void setAttivo(boolean attivo) { this.attivo = attivo; }
}
