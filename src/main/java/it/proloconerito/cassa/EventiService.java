package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.stereotype.Service;

/** Bilancio di un evento: quanto si è incassato e speso, in tutto e per voce. */
@Service
public class EventiService {

    private final EventiRepository eventi;

    public EventiService(EventiRepository eventi) {
        this.eventi = eventi;
    }

    public BilancioEvento bilancio(Evento evento) {
        List<EventiRepository.TotaliVoce> voci = eventi.totaliPerVoce(evento.id());
        BigDecimal entrate = voci.stream().map(EventiRepository.TotaliVoce::entrate).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal uscite = voci.stream().map(EventiRepository.TotaliVoce::uscite).reduce(BigDecimal.ZERO, BigDecimal::add);
        var giorni = EstrattoMese.perGiorno(BigDecimal.ZERO, eventi.movimenti(evento.id()));
        return new BilancioEvento(evento, entrate, uscite, voci, giorni);
    }
}
