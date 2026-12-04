package it.proloconerito.cassa;

import java.math.BigDecimal;

/**
 * I numeri di una chiusura serale.
 *
 * <pre>
 * contato  = banconote + monete
 * incasso  = contato - saldo di inizio serata + spese pagate dal cassetto
 *            (se viene negativo: incasso 0 e "differenza" = ammanco)
 * versato  = proposto: banconote oltre il fondo cassa; modificabile, anche 0
 * rimane   = contato - versato   (è il saldo di inizio della serata successiva)
 * </pre>
 */
public record RiepilogoChiusura(
        BigDecimal saldoInizio,
        BigDecimal fondoCassa,
        BigDecimal banconote,
        BigDecimal monete,
        BigDecimal contato,
        BigDecimal spese,
        BigDecimal incasso,
        BigDecimal differenza,
        BigDecimal versatoProposto,
        BigDecimal versato,
        BigDecimal rimaneInCassa) {

    /**
     * @param versatoRichiesto quanto si vuole versare; {@code null} = la proposta
     */
    public static RiepilogoChiusura calcola(BigDecimal saldoInizio, BigDecimal fondoCassa,
                                            BigDecimal banconote, BigDecimal monete,
                                            BigDecimal spese, BigDecimal versatoRichiesto) {
        BigDecimal contato = banconote.add(monete);
        BigDecimal risultato = contato.subtract(saldoInizio).add(spese);
        BigDecimal incasso = risultato.max(BigDecimal.ZERO);
        BigDecimal differenza = risultato.negate().max(BigDecimal.ZERO);
        BigDecimal proposto = banconote.subtract(fondoCassa).max(BigDecimal.ZERO);
        BigDecimal versato = versatoRichiesto != null ? versatoRichiesto : proposto;
        return new RiepilogoChiusura(saldoInizio, fondoCassa, banconote, monete, contato, spese,
                incasso, differenza, proposto, versato, contato.subtract(versato));
    }

    public boolean ammanco() {
        return differenza.signum() > 0;
    }

    public boolean versamentoValido() {
        return versato.signum() >= 0 && versato.compareTo(contato) <= 0;
    }
}
