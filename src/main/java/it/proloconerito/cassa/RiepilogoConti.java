package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * La pagina principale della cassa: i conti che l'utente vede, con il totale
 * e la quota di ciascuno.
 *
 * @param completo l'utente vede tutti i conti: il totale è quello della Pro Loco
 */
public record RiepilogoConti(List<Conto> conti, BigDecimal totale, boolean completo) {

    public static RiepilogoConti di(List<Conto> visibili, int contiInTutto) {
        BigDecimal totale = visibili.stream().map(Conto::saldo).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new RiepilogoConti(visibili, totale, visibili.size() == contiInTutto);
    }

    /** La barra delle quote ha senso solo con saldi non negativi e un totale positivo. */
    public boolean conBarra() {
        return totale.signum() > 0 && conti.stream().allMatch(c -> c.saldo().signum() >= 0);
    }

    /** Quota del conto sul totale, in percentuale (una cifra decimale). */
    public BigDecimal quota(Conto conto) {
        if (totale.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return conto.saldo().multiply(BigDecimal.valueOf(100)).divide(totale, 1, RoundingMode.HALF_UP);
    }
}
