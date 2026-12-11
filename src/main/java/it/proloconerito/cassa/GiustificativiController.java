package it.proloconerito.cassa;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import it.proloconerito.sicurezza.UtenteAutenticato;

/**
 * Scontrini, fatture e ricevute dei conti che l'utente vede, mese per mese (per data del
 * movimento), anche di un solo conto. Ognuno apre la pagina del suo movimento.
 */
@Controller
public class GiustificativiController {

    private final ContiRepository conti;
    private final GiustificativiRepository giustificativi;
    private final AccessoConti accesso;
    private final CalendarioCassa calendario;

    public GiustificativiController(ContiRepository conti, GiustificativiRepository giustificativi,
                                    AccessoConti accesso, CalendarioCassa calendario) {
        this.conti = conti;
        this.giustificativi = giustificativi;
        this.accesso = accesso;
        this.calendario = calendario;
    }

    @GetMapping("/cassa/giustificativi")
    public String elenco(@RequestParam(required = false) String mese, @RequestParam(required = false) Long conto,
                         @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        List<Conto> visibili = conto != null
                ? List.of(accesso.daVedere(conto, utente))
                : conti.tutti().stream().filter(c -> accesso.puoVedere(c, utente)).toList();
        if (visibili.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        YearMonth ultimo = YearMonth.from(calendario.oggi());
        YearMonth primo = visibili.stream()
                .map(c -> YearMonth.from(c.dataSaldoIniziale()))
                .min(Comparator.naturalOrder())
                .filter(m -> !m.isAfter(ultimo))
                .orElse(ultimo);
        YearMonth scelto = Mesi.scelto(mese, primo, ultimo);
        LocalDate inizio = scelto.atDay(1);
        model.addAttribute("conto", conto != null ? visibili.getFirst() : null);
        model.addAttribute("mese", scelto);
        model.addAttribute("precedente", scelto.isAfter(primo) ? scelto.minusMonths(1) : null);
        model.addAttribute("successivo", scelto.isBefore(ultimo) ? scelto.plusMonths(1) : null);
        model.addAttribute("giustificativi",
                giustificativi.traDate(visibili.stream().map(Conto::id).toList(), inizio, scelto.atEndOfMonth()));
        return "cassa/giustificativi";
    }
}
