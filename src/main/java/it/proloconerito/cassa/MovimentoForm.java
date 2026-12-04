package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Entrata, spesa o giroconto dalla pagina di un conto. Il client_uuid, generato
 * all'apertura del form, evita i doppioni se si tocca due volte "Salva".
 */
public class MovimentoForm {

    @NotNull
    private UUID clientUuid;

    @NotNull(message = "Indica la data")
    private LocalDate data;

    @NotNull(message = "Inserisci l'importo")
    @DecimalMin(value = "0.01", message = "L'importo deve essere positivo")
    @Digits(integer = 10, fraction = 2, message = "Al massimo due decimali")
    private BigDecimal importo;

    /** Entrate e spese. */
    private Long categoriaId;

    /** Giroconti: il conto che riceve i soldi. */
    private Long contoA;

    @Size(max = 200, message = "Al massimo 200 caratteri")
    private String descrizione;

    public UUID getClientUuid() { return clientUuid; }
    public void setClientUuid(UUID clientUuid) { this.clientUuid = clientUuid; }
    public LocalDate getData() { return data; }
    public void setData(LocalDate data) { this.data = data; }
    public BigDecimal getImporto() { return importo; }
    public void setImporto(BigDecimal importo) { this.importo = importo; }
    public Long getCategoriaId() { return categoriaId; }
    public void setCategoriaId(Long categoriaId) { this.categoriaId = categoriaId; }
    public Long getContoA() { return contoA; }
    public void setContoA(Long contoA) { this.contoA = contoA; }
    public String getDescrizione() { return descrizione; }
    public void setDescrizione(String descrizione) {
        this.descrizione = descrizione == null || descrizione.isBlank() ? null : descrizione.strip();
    }
}
