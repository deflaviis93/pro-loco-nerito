package it.proloconerito.cassa;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.web.ErroriDatabase;

/** Elenco dei conti, pagina di un conto e sue impostazioni. I permessi sono per conto: vedi AccessoConti. */
@Controller
@RequestMapping("/cassa/conti")
public class ContiController {

    private final ContiRepository conti;
    private final MovimentiRepository movimenti;
    private final AccessoConti accesso;
    private final CalendarioCassa calendario;

    /** Quanti movimenti recenti mostra la pagina dei conti. */
    static final int ULTIMI_MOVIMENTI = 10;

    public ContiController(ContiRepository conti, MovimentiRepository movimenti, AccessoConti accesso,
                           CalendarioCassa calendario) {
        this.conti = conti;
        this.movimenti = movimenti;
        this.accesso = accesso;
        this.calendario = calendario;
    }

    /** I conti visibili con gli ultimi movimenti. Con un solo conto visibile si va dritti al conto. */
    @GetMapping
    public String elenco(@AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        List<Conto> visibili = conti.tutti().stream()
                .filter(c -> accesso.puoVedere(c, utente))
                .toList();
        if (visibili.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (visibili.size() == 1) {
            return "redirect:/cassa/conti/" + visibili.getFirst().id();
        }
        model.addAttribute("conti", visibili);
        model.addAttribute("daCompletare", visibili.stream()
                .collect(Collectors.toMap(Conto::id, c -> movimenti.quantiDaCompletare(c.id()))));
        model.addAttribute("ultimi", movimenti.ultimi(visibili.stream().map(Conto::id).toList(), ULTIMI_MOVIMENTI));
        return "cassa/conti";
    }

    @GetMapping("/{id}")
    public String scheda(@PathVariable long id, @RequestParam(required = false) String mese,
                         @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Conto conto = accesso.daVedere(id, utente);
        model.addAttribute("conto", conto);
        model.addAttribute("puoGestire", accesso.puoGestire(conto, utente));
        model.addAttribute("estratto", estratto(conto, mese));
        model.addAttribute("daCompletare", movimenti.quantiDaCompletare(id));
        return "cassa/conto";
    }

    @GetMapping("/{id}/impostazioni")
    public String impostazioni(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente,
                               Model model) {
        Conto conto = accesso.daGestire(id, utente);
        return mostraImpostazioni(model, ContoForm.da(conto), conto);
    }

    @PostMapping("/{id}/impostazioni")
    public String salvaImpostazioni(@PathVariable long id, @Validated @ModelAttribute("form") ContoForm form,
                                    BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente,
                                    Model model, RedirectAttributes redirect) {
        Conto conto = accesso.daGestire(id, utente);
        if (errori.hasErrors()) {
            return mostraImpostazioni(model, form, conto);
        }
        try {
            conti.aggiorna(id, form);
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraImpostazioni(model, form, conto);
        }
        redirect.addFlashAttribute("messaggio", "Impostazioni salvate.");
        return "redirect:/cassa/conti/" + id;
    }

    /**
     * Movimenti del mese richiesto ("2026-12"); senza mese, o fuori dall'intervallo
     * navigabile (dal mese del saldo iniziale a quello corrente), il mese corrente.
     */
    private EstrattoMese estratto(Conto conto, String mese) {
        YearMonth primo = YearMonth.from(conto.dataSaldoIniziale());
        YearMonth ultimo = YearMonth.from(calendario.oggi());
        if (primo.isAfter(ultimo)) {
            primo = ultimo;
        }
        YearMonth scelto = Mesi.scelto(mese, primo, ultimo);
        LocalDate inizio = scelto.atDay(1);
        return EstrattoMese.costruisci(scelto, movimenti.saldoAl(conto.id(), inizio.minusDays(1)),
                movimenti.traDate(conto.id(), inizio, scelto.atEndOfMonth()), primo, ultimo);
    }

    private String mostraImpostazioni(Model model, ContoForm form, Conto conto) {
        model.addAttribute("form", form);
        model.addAttribute("conto", conto);
        return "cassa/conto-impostazioni";
    }
}
