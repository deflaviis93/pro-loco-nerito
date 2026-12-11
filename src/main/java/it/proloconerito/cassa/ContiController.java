package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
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
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.web.ErroriDatabase;

/**
 * I conti della Pro Loco visti insieme: totale, ultimi movimenti, elenco mese per mese (anche di un
 * conto solo), spese da completare; e il saldo di partenza di un conto (una volta sola). Entrate, spese e giroconti si
 * registrano da MovimentiController, scegliendo lì il conto. I permessi sono per conto: vedi AccessoConti.
 */
@Controller
@RequestMapping("/cassa/conti")
public class ContiController {

    private final ContiRepository conti;
    private final MovimentiRepository movimenti;
    private final AccessoConti accesso;
    private final CalendarioCassa calendario;
    private final CorrezioniPartenzaRepository correzioni;

    /** Quanti movimenti recenti mostra la pagina dei conti. */
    static final int ULTIMI_MOVIMENTI = 10;

    public ContiController(ContiRepository conti, MovimentiRepository movimenti, AccessoConti accesso,
                           CalendarioCassa calendario, CorrezioniPartenzaRepository correzioni) {
        this.correzioni = correzioni;
        this.conti = conti;
        this.movimenti = movimenti;
        this.accesso = accesso;
        this.calendario = calendario;
    }

    /** Totale e saldo di ogni conto visibile, pulsanti per registrare, ultimi movimenti. */
    @GetMapping
    public String elenco(@AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        List<Conto> visibili = visibili(utente);
        List<Conto> gestibili = accesso.gestibili(utente);
        List<Long> ids = visibili.stream().map(Conto::id).toList();
        model.addAttribute("conti", visibili);
        model.addAttribute("totale", visibili.stream().map(Conto::saldo).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("gestibili", gestibili.stream().map(Conto::id).collect(Collectors.toSet()));
        model.addAttribute("puoRegistrare", !gestibili.isEmpty());
        model.addAttribute("puoGirare", !gestibili.isEmpty() && conti.tutti().size() > 1);
        model.addAttribute("daCompletare", movimenti.quantiDaCompletare(ids));
        // Saldi di partenza mai impostati, per chi li può impostare: la pagina li chiede
        model.addAttribute("daImpostare", gestibili.stream().filter(c -> !c.partenzaImpostata()).toList());
        model.addAttribute("ultimi", movimenti.ultimi(ids, ULTIMI_MOVIMENTI));
        return "cassa/conti";
    }

    /** I movimenti di tutti i conti visibili, o di uno solo (conto), mese per mese. */
    @GetMapping("/movimenti")
    public String movimenti(@RequestParam(required = false) String mese, @RequestParam(required = false) Long conto,
                            @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        List<Conto> visibili = visibili(utente);
        Conto scelto = conto != null ? accesso.daVedere(conto, utente) : null;
        model.addAttribute("conti", visibili);
        model.addAttribute("conto", scelto);
        model.addAttribute("estratto", estratto(scelto != null ? List.of(scelto) : visibili, mese));
        return "cassa/elenco-movimenti";
    }

    /** Le spese ancora senza giustificativo e senza motivo, di tutti i conti visibili o di uno. */
    @GetMapping("/da-completare")
    public String daCompletare(@RequestParam(required = false) Long conto,
                               @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        List<Conto> scelti = conto != null ? List.of(accesso.daVedere(conto, utente)) : visibili(utente);
        model.addAttribute("conto", conto != null ? scelti.getFirst() : null);
        model.addAttribute("movimenti", movimenti.daCompletare(scelti.stream().map(Conto::id).toList()));
        return "cassa/da-completare";
    }

    /** Il vecchio indirizzo della pagina di un conto: ora è l'elenco filtrato. */
    @GetMapping("/{id:\\d+}")
    public String conto(@PathVariable long id, @RequestParam(required = false) String mese,
                        @AuthenticationPrincipal UtenteAutenticato utente) {
        accesso.daVedere(id, utente);
        return UriComponentsBuilder.fromPath("redirect:/cassa/conti/movimenti")
                .queryParam("conto", id)
                .queryParamIfPresent("mese", Optional.ofNullable(mese).filter(m -> m.matches("\\d{4}-\\d{2}")))
                .toUriString();
    }

    /**
     * Saldo di partenza del conto: si imposta una volta sola, prima di cominciare. Dopo la pagina
     * non c'è più (niente correzioni dall'app).
     */
    @GetMapping("/{id:\\d+}/partenza")
    public String partenza(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Conto conto = daImpostare(id, utente);
        return mostraPartenza(model, conto, PartenzaForm.di(conto.saldoIniziale(), conto.dataSaldoIniziale()));
    }

    @PostMapping("/{id:\\d+}/partenza")
    public String salvaPartenza(@PathVariable long id, @Validated @ModelAttribute("form") PartenzaForm form,
                                BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente,
                                Model model, RedirectAttributes redirect) {
        Conto conto = daImpostare(id, utente);
        if (errori.hasErrors()) {
            return mostraPartenza(model, conto, form);
        }
        try {
            correzioni.impostaConto(id, form.getImporto(), form.getData(), utente.getId());
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraPartenza(model, conto, form);
        }
        redirect.addFlashAttribute("messaggio", "Saldo di partenza di " + conto.nome() + " salvato.");
        return "redirect:/cassa/conti";
    }

    /** Il conto da gestire, se il saldo di partenza non è ancora impostato; altrimenti 404. */
    private Conto daImpostare(long id, UtenteAutenticato utente) {
        Conto conto = accesso.daGestire(id, utente);
        if (conto.partenzaImpostata()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return conto;
    }

    /** I conti che l'utente vede; nessuno = 403 (per esempio chi ha solo il punto incontro). */
    private List<Conto> visibili(UtenteAutenticato utente) {
        List<Conto> visibili = accesso.visibili(utente);
        if (visibili.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return visibili;
    }

    /**
     * Movimenti dei conti nel mese richiesto ("2026-12"); senza mese, o fuori dall'intervallo
     * navigabile (dal primo mese con un saldo iniziale a quello corrente), il mese corrente.
     */
    private EstrattoMese estratto(List<Conto> scelti, String mese) {
        YearMonth ultimo = YearMonth.from(calendario.oggi());
        YearMonth primo = scelti.stream()
                .map(c -> YearMonth.from(c.dataSaldoIniziale()))
                .min(Comparator.naturalOrder())
                .filter(m -> !m.isAfter(ultimo))
                .orElse(ultimo);
        YearMonth scelto = Mesi.scelto(mese, primo, ultimo);
        LocalDate inizio = scelto.atDay(1);
        List<Long> ids = scelti.stream().map(Conto::id).toList();
        return EstrattoMese.costruisci(scelto, movimenti.saldoAl(ids, inizio.minusDays(1)),
                movimenti.traDate(ids, inizio, scelto.atEndOfMonth()), primo, ultimo);
    }

    private String mostraPartenza(Model model, Conto conto, PartenzaForm form) {
        model.addAttribute("conto", conto);
        model.addAttribute("form", form);
        return "cassa/conto-partenza";
    }
}
