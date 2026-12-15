package it.proloconerito.profilo;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import it.proloconerito.registro.Azione;
import it.proloconerito.registro.CampiCambiati;
import it.proloconerito.registro.Oggetto;
import it.proloconerito.registro.RegistroAttivita;
import it.proloconerito.sicurezza.Accessi;
import it.proloconerito.sicurezza.TokenUtenti;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.soci.Socio;
import it.proloconerito.soci.SociRepository;

/**
 * Il profilo di chi è entrato, per tutti: vede i suoi dati, corregge telefono e
 * residenza, cambia la password. Nome, codice fiscale, email e date del libro soci
 * li cambia chi gestisce i soci. Si lavora sempre e solo sull'utente in sessione.
 */
@Controller
@RequestMapping("/profilo")
public class ProfiloController {

    private final SociRepository soci;
    private final Accessi accessi;
    private final TokenUtenti token;
    private final RegistroAttivita registro;
    private final TransactionTemplate transazione;

    public ProfiloController(SociRepository soci, Accessi accessi, TokenUtenti token, RegistroAttivita registro,
                             TransactionTemplate transazione) {
        this.soci = soci;
        this.accessi = accessi;
        this.token = token;
        this.registro = registro;
        this.transazione = transazione;
    }

    @GetMapping
    public String profilo(@AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Socio io = io(utente);
        return mostra(model, io, RecapitiForm.da(io), new CambioPasswordForm());
    }

    @PostMapping("/recapiti")
    public String salvaRecapiti(@AuthenticationPrincipal UtenteAutenticato utente,
                                @Validated @ModelAttribute("recapiti") RecapitiForm form, BindingResult errori,
                                Model model, RedirectAttributes redirect) {
        Socio io = io(utente);
        if (errori.hasErrors()) {
            return mostra(model, io, form, new CambioPasswordForm());
        }
        CampiCambiati cambiati = CampiCambiati.nuovo()
                .campo("telefono", io.telefono(), form.getTelefono())
                .campo("indirizzo", io.indirizzo(), form.getIndirizzo())
                .campo("cap", io.cap(), form.getCap())
                .campo("comune", io.comune(), form.getComune())
                .campo("provincia", io.provincia(), form.getProvincia());
        transazione.executeWithoutResult(stato -> {
            soci.aggiornaRecapiti(io.id(), form.getTelefono(), form.getIndirizzo(), form.getCap(), form.getComune(),
                    form.getProvincia());
            if (!cambiati.vuoto()) {
                registro.annota(io.id(), Azione.RECAPITI_MODIFICATI, Oggetto.SOCIO, io.id(), cambiati.dettagli());
            }
        });
        redirect.addFlashAttribute("messaggio", "Recapiti salvati.");
        return "redirect:/profilo";
    }

    @PostMapping("/password")
    public String cambiaPassword(@AuthenticationPrincipal UtenteAutenticato utente,
                                 @Validated @ModelAttribute("password") CambioPasswordForm form, BindingResult errori,
                                 Model model, RedirectAttributes redirect) {
        Socio io = io(utente);
        String problema = Accessi.problemaPassword(form.getNuova(), form.getConferma());
        if (problema != null) {
            errori.rejectValue(problema.startsWith("Le due") ? "conferma" : "nuova", "password", problema);
        }
        if (!errori.hasErrors() && !accessi.cambiaPassword(io.id(), form.getAttuale(), form.getNuova())) {
            errori.rejectValue("attuale", "sbagliata", "La password attuale non è corretta");
        }
        if (errori.hasErrors()) {
            form.setAttuale(null);
            return mostra(model, io, RecapitiForm.da(io), form);
        }
        redirect.addFlashAttribute("messaggio", "Password cambiata.");
        return "redirect:/profilo";
    }

    /** Esci da tutti i dispositivi: cancella i "ricordami" e chiude questa sessione. */
    @PostMapping("/esci-ovunque")
    public String esciOvunque(@AuthenticationPrincipal UtenteAutenticato utente,
                              jakarta.servlet.http.HttpServletRequest richiesta,
                              jakarta.servlet.http.HttpServletResponse risposta) {
        transazione.executeWithoutResult(stato -> {
            token.dimenticaDispositivi(utente.getId());
            registro.annota(utente.getId(), Azione.DISPOSITIVI_CHIUSI, Oggetto.SOCIO, utente.getId());
        });
        var autenticazione = org.springframework.security.core.context.SecurityContextHolder.getContext()
                .getAuthentication();
        new org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler()
                .logout(richiesta, risposta, autenticazione);
        new org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler("ricordami")
                .logout(richiesta, risposta, autenticazione);
        return "redirect:/login?logout";
    }

    private String mostra(Model model, Socio io, RecapitiForm recapiti, CambioPasswordForm password) {
        model.addAttribute("s", io);
        model.addAttribute("recapiti", recapiti);
        model.addAttribute("password", password);
        return "profilo/profilo";
    }

    private Socio io(UtenteAutenticato utente) {
        return soci.trova(utente.getId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
