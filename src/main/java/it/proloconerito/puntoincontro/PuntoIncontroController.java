package it.proloconerito.puntoincontro;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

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

import it.proloconerito.cassa.CorrezioniPartenzaRepository;
import it.proloconerito.cassa.PartenzaForm;
import it.proloconerito.cassa.RegistrazioneNonValida;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.web.ErroriDatabase;
import it.proloconerito.web.Formato;

/**
 * Il punto incontro: serate contate mese per mese, contanti di partenza (con lo storico) e
 * conteggio di chiusura (form → riepilogo, dove si sceglie quanto portare in cassa → conferma).
 * Mentre si scrive, HTMX mostra l'incasso risultante.
 */
@Controller
@RequestMapping("/punto-incontro")
public class PuntoIncontroController {

    private final PuntoIncontroService servizio;
    private final CassettiRepository cassetti;
    private final AccessoPuntoIncontro accesso;
    private final Formato formato;
    private final CorrezioniPartenzaRepository correzioni;

    public PuntoIncontroController(PuntoIncontroService servizio, CassettiRepository cassetti,
                                   AccessoPuntoIncontro accesso, Formato formato,
                                   CorrezioniPartenzaRepository correzioni) {
        this.correzioni = correzioni;
        this.servizio = servizio;
        this.cassetti = cassetti;
        this.accesso = accesso;
        this.formato = formato;
    }

    /** Dal menu: il cassetto del punto incontro. */
    @GetMapping
    public String home() {
        Cassetto cassetto = cassetti.perCodice(Cassetto.PUNTO_INCONTRO)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return "redirect:/punto-incontro/" + cassetto.id();
    }

    @GetMapping("/{id}")
    public String scheda(@PathVariable long id, @RequestParam(required = false) String mese,
                         @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Cassetto cassetto = accesso.daVedere(id, utente);
        model.addAttribute("cassetto", cassetto);
        model.addAttribute("puoGestire", accesso.puoGestire(cassetto, utente));
        model.addAttribute("m", servizio.mese(cassetto, mese(mese)));
        return "puntoincontro/cassetto";
    }

    // ----- impostazioni -----

    /** Contanti di partenza: si impostano una volta sola, prima del primo conteggio. */
    @GetMapping("/{id}/partenza")
    public String partenza(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Cassetto cassetto = daImpostare(id, utente);
        return mostraPartenza(model, PartenzaForm.di(cassetto.contantiIniziali(), cassetto.dataInizio()), cassetto);
    }

    @PostMapping("/{id}/partenza")
    public String salvaPartenza(@PathVariable long id, @Validated @ModelAttribute("form") PartenzaForm form,
                                BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente,
                                Model model, RedirectAttributes redirect) {
        Cassetto cassetto = daImpostare(id, utente);
        if (form.getImporto() != null && form.getImporto().signum() < 0) {
            errori.rejectValue("importo", "negativo", "Non può essere negativo");
        }
        if (errori.hasErrors()) {
            return mostraPartenza(model, form, cassetto);
        }
        try {
            correzioni.impostaCassetto(id, form.getImporto(), form.getData(), utente.getId());
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraPartenza(model, form, cassetto);
        }
        redirect.addFlashAttribute("messaggio", "Contanti di partenza salvati.");
        return "redirect:/punto-incontro/" + id;
    }

    /** Il cassetto da gestire, se i contanti di partenza non sono ancora impostati; altrimenti 404. */
    private Cassetto daImpostare(long id, UtenteAutenticato utente) {
        Cassetto cassetto = accesso.daGestire(id, utente);
        if (cassetto.partenzaImpostata()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return cassetto;
    }

    // ----- conteggio di chiusura -----

    @GetMapping("/{id}/conteggio")
    public String conteggio(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        return mostraForm(model, accesso.daGestire(id, utente), servizio.nuoviDati(), List.of());
    }

    /** Frammento con l'esito del conteggio, aggiornato mentre si scrivono gli importi. */
    @PostMapping("/{id}/conteggio/anteprima")
    public String anteprima(@PathVariable long id, @ModelAttribute("dati") DatiConteggio dati,
                            @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Cassetto cassetto = accesso.daGestire(id, utente);
        model.addAttribute("c", dati.completo() ? servizio.calcola(cassetto, dati) : null);
        return "puntoincontro/conteggio :: anteprima";
    }

    /** Frammento del riepilogo: quanto resta nel cassetto con l'importo che si porta in cassa. */
    @PostMapping("/{id}/conteggio/resta")
    public String resta(@PathVariable long id, @ModelAttribute("dati") DatiConteggio dati,
                        @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Cassetto cassetto = accesso.daGestire(id, utente);
        if (dati.completo()) {
            model.addAttribute("resta", resta(servizio.calcola(cassetto, dati), dati.getVersato()));
        }
        return "puntoincontro/conteggio-riepilogo :: resta";
    }

    /** Primo passo: controlla i conteggi e mostra il riepilogo, dove si sceglie quanto portare in cassa. */
    @PostMapping("/{id}/conteggio/riepilogo")
    public String riepilogo(@PathVariable long id, @Validated @ModelAttribute("dati") DatiConteggio dati,
                            BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Cassetto cassetto = accesso.daGestire(id, utente);
        dati.setVersato(null);  // si sceglie nel riepilogo, sui conteggi (eventualmente modificati)
        String errore = controllaForm(cassetto, dati, errori, model);
        return errore != null ? errore : mostraRiepilogo(model, cassetto, dati, null);
    }

    /** Dal riepilogo si torna al form con i dati inseriti. */
    @PostMapping("/{id}/conteggio/modifica")
    public String modifica(@PathVariable long id, @ModelAttribute("dati") DatiConteggio dati,
                           @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        return mostraForm(model, accesso.daGestire(id, utente), dati, List.of());
    }

    /** Conferma dal riepilogo. */
    @PostMapping("/{id}/conteggio")
    public String salva(@PathVariable long id, @Validated @ModelAttribute("dati") DatiConteggio dati,
                        BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente, Model model,
                        RedirectAttributes redirect) {
        Cassetto cassetto = accesso.daGestire(id, utente);
        if (errori.hasFieldErrors("versato")) {
            return mostraRiepilogo(model, cassetto, dati, PuntoIncontroService.VERSATO_NON_VALIDO);
        }
        if (dati.getVersato() == null && dati.completo()) {
            return mostraRiepilogo(model, cassetto, dati, PuntoIncontroService.VERSATO_MANCANTE);
        }
        String errore = controllaForm(cassetto, dati, errori, model);
        if (errore != null) {
            return errore;
        }
        PuntoIncontroService.Esito esito;
        try {
            esito = servizio.registra(id, dati, utente.getId());
        } catch (RegistrazioneNonValida e) {
            return mostraForm(model, cassetto, dati, List.of(e.getMessage()));
        } catch (DataAccessException e) {
            // Per esempio un altro conteggio salvato nel frattempo: riepilogo ricalcolato
            return mostraRiepilogo(model, accesso.daGestire(id, utente), dati, ErroriDatabase.messaggio(e));
        }

        String messaggio = "Conteggio registrato: incasso " + formato.euroConSegno(esito.incasso()) + ".";
        if (esito.versato().signum() > 0) {
            messaggio += " In " + esito.contoVersamento() + " " + formato.euro(esito.versato()) + ".";
        }
        messaggio += " Nel cassetto restano " + formato.euro(esito.resta()) + ".";
        redirect.addFlashAttribute("messaggio", messaggio);
        return "redirect:/punto-incontro/" + id;
    }

    /**
     * null se i dati vanno bene, altrimenti la vista del form con gli errori. Un importo
     * da portare in cassa non valido riporta al riepilogo, dove si sceglie.
     */
    private String controllaForm(Cassetto cassetto, DatiConteggio dati, BindingResult errori, Model model) {
        if (!dati.banconoteValide()) {
            errori.rejectValue("banconote", "multiplo5", PuntoIncontroService.BANCONOTE_NON_VALIDE);
        }
        if (errori.hasErrors()) {
            return mostraForm(model, cassetto, dati, List.of());
        }
        List<String> problemi = servizio.controlla(cassetto, dati);
        if (problemi.equals(List.of(PuntoIncontroService.VERSATO_NON_VALIDO))) {
            return mostraRiepilogo(model, cassetto, dati, PuntoIncontroService.VERSATO_NON_VALIDO);
        }
        return problemi.isEmpty() ? null : mostraForm(model, cassetto, dati, problemi);
    }

    private String mostraRiepilogo(Model model, Cassetto cassetto, DatiConteggio dati, String errore) {
        Conteggio c = servizio.calcola(cassetto, dati);
        model.addAttribute("cassetto", cassetto);
        model.addAttribute("dati", dati);
        model.addAttribute("c", c);
        model.addAttribute("resta", resta(c, dati.getVersato()));
        model.addAttribute("errore", errore);
        return "puntoincontro/conteggio-riepilogo";
    }

    /** Quanto resta nel cassetto: null se l'importo non è ancora scelto o non è valido. */
    private static BigDecimal resta(Conteggio c, BigDecimal versato) {
        return c.versamentoValido(versato) ? c.resta(versato) : null;
    }

    private String mostraForm(Model model, Cassetto cassetto, DatiConteggio dati, List<String> problemi) {
        model.addAttribute("cassetto", cassetto);
        model.addAttribute("dati", dati);
        model.addAttribute("problemi", problemi);
        model.addAttribute("c", dati.completo() ? servizio.calcola(cassetto, dati) : null);
        return "puntoincontro/conteggio";
    }

    private String mostraPartenza(Model model, PartenzaForm form, Cassetto cassetto) {
        model.addAttribute("form", form);
        model.addAttribute("cassetto", cassetto);
        return "puntoincontro/partenza";
    }

    private static YearMonth mese(String mese) {
        if (mese == null) {
            return null;
        }
        try {
            return YearMonth.parse(mese);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
