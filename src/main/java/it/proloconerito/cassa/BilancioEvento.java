package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Un evento in un anno: quanto arrivava dagli anni precedenti (per i fondi vincolati),
 * raccolto e speso nell'anno, divisi per voce, e i movimenti per giorno.
 *
 * @param precedente anno precedente navigabile, o null
 * @param successivo anno successivo navigabile, o null
 */
public record BilancioEvento(
        Evento evento,
        int anno,
        Integer precedente,
        Integer successivo,
        BigDecimal riportato,
        BigDecimal entrate,
        BigDecimal uscite,
        List<EventiRepository.TotaliVoce> voci,
        List<EstrattoMese.Giorno> giorni) {

    public BigDecimal saldoFine() {
        return riportato.add(entrate).subtract(uscite);
    }

    /** Quanto si poteva spendere nell'anno: il riportato (se positivo) più il raccolto. */
    public BigDecimal disponibile() {
        return riportato.max(BigDecimal.ZERO).add(entrate);
    }

    /** Percentuale spesa del disponibile (0-100, oltre 100 se si è speso di più). */
    public BigDecimal quotaSpesa() {
        if (disponibile().signum() <= 0) {
            return uscite.signum() > 0 ? BigDecimal.valueOf(100) : BigDecimal.ZERO;
        }
        return uscite.multiply(BigDecimal.valueOf(100)).divide(disponibile(), 1, RoundingMode.HALF_UP);
    }

    /** Si è speso più di quanto disponibile. */
    public boolean sforato() {
        return uscite.compareTo(disponibile()) > 0;
    }

    public boolean vuoto() {
        return giorni.isEmpty();
    }
}
