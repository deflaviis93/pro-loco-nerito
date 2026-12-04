package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * La pagina principale della cassa: i conti attivi che l'utente vede, con il totale
 * e la quota di ciascuno, e quelli dismessi a parte.
 *
 * @param completo l'utente vede tutti i conti attivi: il totale è quello della Pro Loco
 */
public record RiepilogoConti(List<Conto> attivi, List<Conto> dismessi, BigDecimal totale, boolean completo) {

    public static RiepilogoConti di(List<Conto> visibili, int attiviInTutto) {
        List<Conto> attivi = visibili.stream().filter(Conto::attivo).toList();
        List<Conto> dismessi = visibili.stream().filter(c -> !c.attivo()).toList();
        BigDecimal totale = attivi.stream().map(Conto::saldo).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new RiepilogoConti(attivi, dismessi, totale, attivi.size() == attiviInTutto);
    }

    /** La barra delle quote ha senso solo con saldi non negativi e un totale positivo. */
    public boolean conBarra() {
        return totale.signum() > 0 && attivi.stream().allMatch(c -> c.saldo().signum() >= 0);
    }

    /** Quota del conto sul totale, in percentuale (una cifra decimale). */
    public BigDecimal quota(Conto conto) {
        if (totale.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return conto.saldo().multiply(BigDecimal.valueOf(100)).divide(totale, 1, RoundingMode.HALF_UP);
    }
}
