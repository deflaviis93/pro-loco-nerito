package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.util.List;

/** Un evento: quanto si è incassato e speso, divisi per voce, e i movimenti per giorno. */
public record BilancioEvento(
        Evento evento,
        BigDecimal entrate,
        BigDecimal uscite,
        List<EventiRepository.TotaliVoce> voci,
        List<EstrattoMese.Giorno> giorni) {

    /** Incassato meno speso: negativo se l'evento è costato più di quanto ha reso. */
    public BigDecimal risultato() {
        return entrate.subtract(uscite);
    }

    public boolean vuoto() {
        return giorni.isEmpty();
    }
}
