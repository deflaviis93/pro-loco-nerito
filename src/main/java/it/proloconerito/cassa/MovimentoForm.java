package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Entrata, spesa o giroconto: il conto si sceglie nel form. Il client_uuid, generato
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

    /** Il conto da cui si registra: dove entrano i soldi (entrate), da cui escono (spese e giroconti). */
    private Long conto;

    /** Giroconti: il conto che riceve i soldi. */
    private Long contoA;

    @Size(max = 200, message = "Al massimo 200 caratteri")
    private String descrizione;

    /**
     * Entrate e spese: a cosa sono destinati i soldi. Vuoto = fondo generale,
     * "3" = evento 3, "3-7" = voce 7 dell'evento 3.
     */
    private String destinazione;

    public Long eventoId() {
        return parte(0);
    }

    public Long voceId() {
        return parte(1);
    }

    /** La destinazione è vuota o ben scritta. */
    public boolean destinazioneLeggibile() {
        if (destinazione == null || destinazione.isBlank()) {
            return true;
        }
        return destinazione.matches("\\d{1,18}(-\\d{1,18})?");
    }

    /** Giroconti: "da-a" (id dei due conti), scelti insieme nel form. */
    public String getDirezione() {
        return conto != null && contoA != null ? conto + "-" + contoA : null;
    }

    /** Una direzione non leggibile lascia i conti vuoti (il controller chiede di sceglierla). */
    public void setDirezione(String direzione) {
        if (direzione != null && direzione.matches("\\d{1,18}-\\d{1,18}")) {
            String[] parti = direzione.split("-");
            conto = Long.valueOf(parti[0]);
            contoA = Long.valueOf(parti[1]);
        } else {
            conto = null;
            contoA = null;
        }
    }

    private Long parte(int indice) {
        if (destinazione == null || destinazione.isBlank() || !destinazioneLeggibile()) {
            return null;
        }
        String[] parti = destinazione.split("-");
        return indice < parti.length ? Long.valueOf(parti[indice]) : null;
    }

    public UUID getClientUuid() { return clientUuid; }
    public void setClientUuid(UUID clientUuid) { this.clientUuid = clientUuid; }
    public LocalDate getData() { return data; }
    public void setData(LocalDate data) { this.data = data; }
    public BigDecimal getImporto() { return importo; }
    public void setImporto(BigDecimal importo) { this.importo = importo; }
    public Long getCategoriaId() { return categoriaId; }
    public void setCategoriaId(Long categoriaId) { this.categoriaId = categoriaId; }
    public Long getConto() { return conto; }
    public void setConto(Long conto) { this.conto = conto; }
    public Long getContoA() { return contoA; }
    public void setContoA(Long contoA) { this.contoA = contoA; }
    public String getDestinazione() { return destinazione; }
    public void setDestinazione(String destinazione) { this.destinazione = destinazione; }
    public String getDescrizione() { return descrizione; }
    public void setDescrizione(String descrizione) {
        this.descrizione = descrizione == null || descrizione.isBlank() ? null : descrizione.strip();
    }
}
