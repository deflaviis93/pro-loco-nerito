package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Un conto con il suo saldo attuale (dalla funzione fn_saldo_conto del database).
 * I conti sono due, fissi (vedi V3, V5 e V6): {@code codice} li distingue (è null solo
 * per i conti inventati dei test). Chi ha il {@code permesso} gestisce il conto.
 * Il punto incontro non è un conto: è nel package {@code puntoincontro}.
 */
public record Conto(
        long id,
        String codice,
        String nome,
        String tipo,
        String permesso,
        BigDecimal saldoIniziale,
        LocalDate dataSaldoIniziale,
        BigDecimal saldo,
        boolean haRegistrazioni) {

    public static final String CASSA = "CASSA";
    public static final String BANCA = "BANCA";

    /**
     * Colore del conto nei grafici (2, 3; 0 per i conti dei test): segue il conto,
     * non la sua posizione, così non cambia se cambiano i saldi.
     */
    public int serie() {
        if (codice == null) {
            return 0;
        }
        return switch (codice) {
            case CASSA -> 2;
            case BANCA -> 3;
            default -> 0;
        };
    }

    /** Icona Bootstrap del conto. */
    public String icona() {
        return contanti() ? "bi-cash-stack" : "bi-bank";
    }

    public boolean contanti() {
        return "CONTANTI".equals(tipo);
    }
}
