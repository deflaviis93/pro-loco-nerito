package it.proloconerito.puntoincontro;

import java.math.BigDecimal;

/**
 * I numeri del conteggio di chiusura di una serata.
 *
 * <pre>
 * contato   = banconote + monete
 * incasso   = contato - contanti a inizio serata (negativo se nel cassetto c'è meno:
 *             le spese pagate dal cassetto non si registrano, l'incasso è al netto)
 * resta     = contato - versato (i contanti della serata successiva)
 * </pre>
 * Quanto portare in cassa ({@code versato}) lo sceglie chi chiude.
 */
public record Conteggio(
        BigDecimal inizio,
        BigDecimal banconote,
        BigDecimal monete,
        BigDecimal contato,
        BigDecimal incasso) {

    public static Conteggio calcola(BigDecimal inizio, BigDecimal banconote, BigDecimal monete) {
        BigDecimal contato = banconote.add(monete);
        return new Conteggio(inizio, banconote, monete, contato, contato.subtract(inizio));
    }

    public boolean ammanco() {
        return incasso.signum() < 0;
    }

    /** Quanto resta nel cassetto portandone via {@code versato}. */
    public BigDecimal resta(BigDecimal versato) {
        return contato.subtract(versato == null ? BigDecimal.ZERO : versato);
    }

    /** Si può portare via da zero a tutto il contato. */
    public boolean versamentoValido(BigDecimal versato) {
        return versato != null && versato.signum() >= 0 && versato.compareTo(contato) <= 0;
    }
}
