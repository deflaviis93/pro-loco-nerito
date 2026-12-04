package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Un conto con il suo saldo attuale (dalla funzione fn_saldo_conto del database).
 * I conti sono tre, fissi (vedi V3__conti_fissi.sql): {@code codice} li distingue
 * ed è null solo per i conti dismessi. Chi ha il {@code permesso} gestisce il conto.
 */
public record Conto(
        long id,
        String codice,
        String nome,
        String tipo,
        String permesso,
        BigDecimal saldoIniziale,
        LocalDate dataSaldoIniziale,
        BigDecimal fondoCassa,
        boolean attivo,
        BigDecimal saldo,
        boolean haRegistrazioni) {

    public static final String CASSA = "CASSA";
    public static final String BANCA = "BANCA";
    public static final String PUNTO_INCONTRO = "PUNTO_INCONTRO";

    /** Contanti da contare a fine serata (il punto incontro): ha un fondo cassa. */
    public boolean conConteggio() {
        return fondoCassa != null;
    }

    /** Entrate e spese a mano: non nei conti con conteggio, dove le scrive il conteggio. */
    public boolean ammette(TipoMovimento tipo) {
        return tipo == TipoMovimento.GIROCONTO || !conConteggio();
    }

    /**
     * Colore del conto nei grafici (1, 2, 3; 0 per i conti dismessi): segue il conto,
     * non la sua posizione, così non cambia se cambiano i saldi.
     */
    public int serie() {
        if (codice == null) {
            return 0;
        }
        return switch (codice) {
            case PUNTO_INCONTRO -> 1;
            case CASSA -> 2;
            case BANCA -> 3;
            default -> 0;
        };
    }

    /** Icona Bootstrap del conto. */
    public String icona() {
        if (conConteggio()) {
            return "bi-shop";
        }
        return contanti() ? "bi-cash-stack" : "bi-bank";
    }

    public boolean contanti() {
        return "CONTANTI".equals(tipo);
    }
}
