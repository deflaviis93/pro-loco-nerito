package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;

/** Bilancio di un evento anno per anno. */
@Service
public class EventiService {

    private final EventiRepository eventi;
    private final CalendarioCassa calendario;

    public EventiService(EventiRepository eventi, CalendarioCassa calendario) {
        this.eventi = eventi;
        this.calendario = calendario;
    }

    /**
     * Anni navigabili: dal primo movimento (o dall'inizio dell'evento) all'anno corrente.
     * Senza anno, o fuori intervallo: l'anno corrente per gli eventi attivi, quello
     * dell'ultimo movimento per gli archiviati.
     */
    public BilancioEvento bilancio(Evento evento, Integer annoRichiesto) {
        int corrente = calendario.oggi().getYear();
        int primo = corrente;
        var primoMovimento = eventi.primoMovimento(evento.id());
        if (primoMovimento.isPresent()) {
            primo = Math.min(primo, primoMovimento.get().getYear());
        }
        if (evento.dataInizio() != null) {
            primo = Math.min(primo, evento.dataInizio().getYear());
        }

        int anno;
        if (annoRichiesto != null && annoRichiesto >= primo && annoRichiesto <= corrente) {
            anno = annoRichiesto;
        } else if (!evento.attivo()) {
            anno = eventi.ultimoMovimento(evento.id()).map(LocalDate::getYear).orElse(corrente);
        } else {
            anno = corrente;
        }

        LocalDate inizio = LocalDate.of(anno, 1, 1);
        LocalDate fine = LocalDate.of(anno, 12, 31);
        BigDecimal riportato = eventi.totali(evento.id(), inizio.minusDays(1)).saldo();
        List<EventiRepository.TotaliVoce> voci = eventi.totaliPerVoce(evento.id(), inizio, fine);
        BigDecimal entrate = voci.stream().map(EventiRepository.TotaliVoce::entrate).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal uscite = voci.stream().map(EventiRepository.TotaliVoce::uscite).reduce(BigDecimal.ZERO, BigDecimal::add);
        var giorni = EstrattoMese.perGiorno(riportato, eventi.movimenti(evento.id(), inizio, fine));

        return new BilancioEvento(evento, anno,
                anno > primo ? anno - 1 : null,
                anno < corrente ? anno + 1 : null,
                riportato, entrate, uscite, voci, giorni);
    }
}
