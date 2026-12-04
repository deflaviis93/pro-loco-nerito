package it.proloconerito.cassa;

import java.math.BigDecimal;

/**
 * I numeri di un conteggio di chiusura del punto incontro.
 *
 * <pre>
 * contato   = banconote + monete
 * risultato = contato - saldo registrato (le spese pagate dal cassetto non si
 *             registrano: l'incasso è al netto)
 *             positivo: incasso; negativo: ammanco ("differenza")
 * proposta  = banconote oltre il fondo cassa, da spostare in cassa
 * </pre>
 *
 * Dopo il conteggio il saldo del conto è esattamente il contato.
 */
public record Conteggio(
        BigDecimal saldoRegistrato,
        BigDecimal fondoCassa,
        BigDecimal banconote,
        BigDecimal monete,
        BigDecimal contato,
        BigDecimal incasso,
        BigDecimal differenza,
        BigDecimal versamentoProposto) {

    public static Conteggio calcola(BigDecimal saldoRegistrato, BigDecimal fondoCassa,
                                    BigDecimal banconote, BigDecimal monete) {
        BigDecimal contato = banconote.add(monete);
        BigDecimal risultato = contato.subtract(saldoRegistrato);
        BigDecimal fondo = fondoCassa == null ? BigDecimal.ZERO : fondoCassa;
        return new Conteggio(saldoRegistrato, fondo, banconote, monete, contato,
                risultato.max(BigDecimal.ZERO),
                risultato.negate().max(BigDecimal.ZERO),
                banconote.subtract(fondo).max(BigDecimal.ZERO));
    }

    public boolean ammanco() {
        return differenza.signum() > 0;
    }
}
