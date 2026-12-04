package it.proloconerito.cassa;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.stereotype.Component;

/** Date proposte nei form della cassa. */
@Component
public class CalendarioCassa {

    /** Prima di quest'ora la serata è ancora quella del giorno prima. */
    static final int ORA_CAMBIO_GIORNATA = 6;

    private final Clock orologio;

    public CalendarioCassa(Clock orologio) {
        this.orologio = orologio;
    }

    public LocalDate oggi() {
        return LocalDate.now(orologio);
    }

    /** Data della serata: dopo mezzanotte (fino alle 6) è ancora il giorno prima. */
    public LocalDate serata() {
        LocalDateTime adesso = LocalDateTime.now(orologio);
        LocalDate oggi = adesso.toLocalDate();
        return adesso.getHour() < ORA_CAMBIO_GIORNATA ? oggi.minusDays(1) : oggi;
    }

    /** Per il punto incontro conta la serata, per gli altri conti il giorno. */
    public LocalDate proposta(Conto conto) {
        return conto.conConteggio() ? serata() : oggi();
    }
}
