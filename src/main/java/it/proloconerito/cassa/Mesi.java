package it.proloconerito.cassa;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;

/** Navigazione per mese delle pagine della cassa. */
final class Mesi {

    private Mesi() {
    }

    /**
     * Il mese richiesto ("2026-12"); senza mese, o fuori dall'intervallo navigabile
     * (da primo a ultimo), l'ultimo. Se primo è dopo ultimo conta solo ultimo.
     */
    static YearMonth scelto(String mese, YearMonth primo, YearMonth ultimo) {
        if (mese == null) {
            return ultimo;
        }
        try {
            YearMonth richiesto = YearMonth.parse(mese);
            if (!richiesto.isBefore(primo) && !richiesto.isAfter(ultimo)) {
                return richiesto;
            }
        } catch (DateTimeParseException e) {
            // mese non valido: si resta sull'ultimo
        }
        return ultimo;
    }
}
