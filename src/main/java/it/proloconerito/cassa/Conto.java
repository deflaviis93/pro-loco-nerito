package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Un conto con il suo saldo attuale (dalla funzione fn_saldo_conto del database).
 * I conti sono due, fissi (vedi V3, V5 e V6): {@code codice} li distingue (è null solo
 * per i conti inventati dei test). Chi ha il {@code permesso} gestisce il conto.
 * Il punto incontro non è un conto: è nel package {@code puntoincontro}.
 *
 * @param partenzaImpostata il saldo di partenza è stato impostato (o il conto ha già registrazioni):
 *                          finché no, la pagina dei conti chiede di farlo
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
        boolean haRegistrazioni,
        boolean partenzaImpostata) {

    public static final String CASSA = "CASSA";
    public static final String BANCA = "BANCA";

    /** Icona Bootstrap del conto. */
    public String icona() {
        return contanti() ? "bi-cash-stack" : "bi-bank";
    }

    public boolean contanti() {
        return "CONTANTI".equals(tipo);
    }
}
