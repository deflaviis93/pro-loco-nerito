package it.proloconerito.cassa;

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
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.web.ErroriDatabase;
import it.proloconerito.web.Formato;

/**
 * Conteggio di chiusura del punto incontro (permesso del conto): form → riepilogo → conferma.
 * Mentre si scrive, HTMX mostra l'incasso risultante; dopo la conferma si propone lo
 * spostamento in cassa delle banconote oltre il fondo.
 */
@Controller
@RequestMapping("/cassa/conti/{id}/conteggio")
public class ConteggioController {

    private final ConteggioService servizio;
    private final ContiRepository conti;
    private final AccessoConti accesso;
    private final Formato formato;

    public ConteggioController(ConteggioService servizio, ContiRepository conti, AccessoConti accesso,
                               Formato formato) {
        this.servizio = servizio;
        this.conti = conti;
        this.accesso = accesso;
        this.formato = formato;
    }

    @GetMapping
    public String form(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Conto conto = contoDaContare(id, utente);
        return mostraForm(model, conto, servizio.nuoviDati(), List.of());
    }

    /** Frammento con l'esito del conteggio, aggiornato mentre si scrivono gli importi. */
    @PostMapping("/anteprima")
    public String anteprima(@PathVariable long id, @ModelAttribute("dati") DatiConteggio dati,
                            @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Conto conto = contoDaContare(id, utente);
        model.addAttribute("c", dati.completo() ? servizio.calcola(conto, dati) : null);
        return "cassa/conteggio :: anteprima";
    }

    /** Primo passo: controlla i dati e mostra il riepilogo di quello che verrà registrato. */
    @PostMapping("/riepilogo")
    public String riepilogo(@PathVariable long id, @Validated @ModelAttribute("dati") DatiConteggio dati,
                            BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Conto conto = contoDaContare(id, utente);
        String errore = controlla(conto, dati, errori, model);
        return errore != null ? errore : mostraRiepilogo(model, conto, dati, null);
    }

    /** Dal riepilogo si torna al form con i dati inseriti. */
    @PostMapping("/modifica")
    public String modifica(@PathVariable long id, @ModelAttribute("dati") DatiConteggio dati,
                           @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        return mostraForm(model, contoDaContare(id, utente), dati, List.of());
    }

    /** Conferma dal riepilogo. */
    @PostMapping
    public String salva(@PathVariable long id, @Validated @ModelAttribute("dati") DatiConteggio dati,
                        BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente, Model model,
                        RedirectAttributes redirect) {
        Conto conto = contoDaContare(id, utente);
        String errore = controlla(conto, dati, errori, model);
        if (errore != null) {
            return errore;
        }
        Conteggio c;
        try {
            c = servizio.registra(id, dati, utente.getId());
        } catch (RegistrazioneNonValida e) {
            return mostraForm(model, conto, dati, List.of(e.getMessage()));
        } catch (DataAccessException e) {
            // Per esempio il saldo è cambiato nel frattempo: riepilogo ricalcolato con i dati aggiornati
            return mostraRiepilogo(model, contoDaContare(id, utente), dati, ErroriDatabase.messaggio(e));
        }

        String esito = c.ammanco()
                ? "Conteggio registrato: mancano " + formato.euro(c.differenza()) + "."
                : "Conteggio registrato: incasso " + formato.euroConSegno(c.incasso()) + ".";
        var cassa = conti.perCodice(Conto.CASSA).filter(Conto::attivo);
        if (c.versamentoProposto().signum() > 0 && cassa.isPresent()) {
            redirect.addFlashAttribute("messaggio", esito + " Ora puoi spostare in cassa le banconote oltre il fondo.");
            return "redirect:/cassa/conti/" + id + "/giroconto?importo=" + c.versamentoProposto().toPlainString()
                    + "&data=" + dati.getData() + "&a=" + cassa.get().id();
        }
        redirect.addFlashAttribute("messaggio", esito);
        return "redirect:/cassa/conti/" + id;
    }

    /** null se i dati vanno bene, altrimenti la vista del form con gli errori. */
    private String controlla(Conto conto, DatiConteggio dati, BindingResult errori, Model model) {
        if (!dati.banconoteValide()) {
            errori.rejectValue("banconote", "multiplo5", ConteggioService.BANCONOTE_NON_VALIDE);
        }
        if (errori.hasErrors()) {
            return mostraForm(model, conto, dati, List.of());
        }
        List<String> problemi = servizio.controlla(conto, dati);
        return problemi.isEmpty() ? null : mostraForm(model, conto, dati, problemi);
    }

    private String mostraRiepilogo(Model model, Conto conto, DatiConteggio dati, String errore) {
        model.addAttribute("conto", conto);
        model.addAttribute("dati", dati);
        model.addAttribute("c", servizio.calcola(conto, dati));
        model.addAttribute("errore", errore);
        return "cassa/conteggio-riepilogo";
    }

    private String mostraForm(Model model, Conto conto, DatiConteggio dati, List<String> problemi) {
        model.addAttribute("conto", conto);
        model.addAttribute("dati", dati);
        model.addAttribute("problemi", problemi);
        model.addAttribute("ultimoConteggio", servizio.ultimo(conto.id()).orElse(null));
        model.addAttribute("c", dati.completo() ? servizio.calcola(conto, dati) : null);
        return "cassa/conteggio";
    }

    private Conto contoDaContare(long id, UtenteAutenticato utente) {
        Conto conto = accesso.daGestire(id, utente);
        if (!conto.conConteggio()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return conto;
    }
}
