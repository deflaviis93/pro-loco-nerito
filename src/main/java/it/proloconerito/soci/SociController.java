package it.proloconerito.soci;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.support.TransactionTemplate;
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

import it.proloconerito.email.EmailNonInviata;
import it.proloconerito.registro.Azione;
import it.proloconerito.registro.CampiCambiati;
import it.proloconerito.registro.Oggetto;
import it.proloconerito.registro.RegistroAttivita;
import it.proloconerito.sicurezza.Accessi;
import it.proloconerito.sicurezza.TokenUtenti;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.soci.SociRepository.Filtro;
import it.proloconerito.web.ErroriDatabase;

/**
 * Soci: elenco e dettaglio con SOCI_LETTURA, inserimento e modifica con SOCI_SCRITTURA
 * (permessi per URL in SicurezzaConfig), email e accesso secondo AccessoSoci.
 * I soci non si cancellano: si imposta la data di cessazione.
 */
@Controller
@RequestMapping("/soci")
public class SociController {

    private final SociRepository soci;
    private final AccessoSoci accesso;
    private final Accessi accessi;
    private final TokenUtenti token;
    private final Clock orologio;
    private final RegistroAttivita registro;
    private final TransactionTemplate transazione;

    public SociController(SociRepository soci, AccessoSoci accesso, Accessi accessi, TokenUtenti token,
                          Clock orologio, RegistroAttivita registro, TransactionTemplate transazione) {
        this.soci = soci;
        this.accesso = accesso;
        this.accessi = accessi;
        this.token = token;
        this.orologio = orologio;
        this.registro = registro;
        this.transazione = transazione;
    }

    @GetMapping
    public String elenco(@RequestParam(defaultValue = "SOCI") Filtro filtro, @RequestParam(required = false) String q,
                         @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        model.addAttribute("soci", soci.elenco(filtro, q));
        model.addAttribute("filtro", filtro);
        model.addAttribute("q", q);
        model.addAttribute("puoScrivere", accesso.puoScrivere(utente));
        return "soci/elenco";
    }

    @GetMapping("/{id}")
    public String dettaglio(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Socio socio = trova(id);
        model.addAttribute("s", socio);
        model.addAttribute("puoScrivere", accesso.puoScrivere(utente));
        model.addAttribute("puoGestireAccesso", accesso.puoGestireAccesso(socio, utente) && socio.id() != utente.getId());
        model.addAttribute("puoAssegnareRuoli", accesso.puoAssegnareRuoli(utente));
        return "soci/socio";
    }

    @GetMapping("/nuovo")
    public String nuovo(Model model) {
        var form = new SocioForm();
        form.setDataAmmissione(LocalDate.now(orologio));
        return mostraForm(model, form, null, true);
    }

    @PostMapping
    public String crea(@Validated @ModelAttribute("form") SocioForm form, BindingResult errori,
                       @AuthenticationPrincipal UtenteAutenticato utente, Model model, RedirectAttributes redirect) {
        controlla(form, null, errori);
        if (errori.hasErrors()) {
            return mostraForm(model, form, null, true);
        }
        long id;
        try {
            id = transazione.execute(stato -> {
                long nuovo = soci.inserisci(form);
                registro.annota(utente.getId(), Azione.SOCIO_INSERITO, Oggetto.SOCIO, nuovo);
                return nuovo;
            });
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraForm(model, form, null, true);
        }
        redirect.addFlashAttribute("messaggio", form.getNome() + " " + form.getCognome() + " aggiunto ai soci.");
        return "redirect:/soci/" + id;
    }

    @GetMapping("/{id}/modifica")
    public String modifica(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Socio socio = trova(id);
        return mostraForm(model, SocioForm.da(socio), socio, accesso.puoGestireAccesso(socio, utente));
    }

    @PostMapping("/{id}")
    public String salva(@PathVariable long id, @Validated @ModelAttribute("form") SocioForm form, BindingResult errori,
                        @AuthenticationPrincipal UtenteAutenticato utente, Model model, RedirectAttributes redirect) {
        Socio socio = trova(id);
        boolean puoGestireAccesso = accesso.puoGestireAccesso(socio, utente);
        if (!puoGestireAccesso) {
            if (!Objects.equals(form.getEmail(), socio.email())) {
                errori.rejectValue("email", "protetto", "Solo l'amministratore può cambiare l'email di chi ha un ruolo");
            }
            if (!Objects.equals(form.getDataCessazione(), socio.dataCessazione())) {
                errori.rejectValue("dataCessazione", "protetto",
                        "Solo l'amministratore può impostare la cessazione di chi ha un ruolo");
            }
        }
        controlla(form, id, errori);
        if (errori.hasErrors()) {
            return mostraForm(model, form, socio, puoGestireAccesso);
        }
        // Con un'altra email i link già spediti al vecchio indirizzo e i dispositivi ricordati
        // non devono più valere (prima di salvare: i dispositivi sono legati al vecchio nome)
        if (form.getEmail() == null || !form.getEmail().equalsIgnoreCase(Objects.toString(socio.email(), ""))) {
            token.chiudiTutti(id);
        }
        CampiCambiati cambiati = campiCambiati(socio, form);
        try {
            transazione.executeWithoutResult(stato -> {
                soci.aggiorna(id, form);
                if (!cambiati.vuoto()) {
                    registro.annota(utente.getId(), Azione.SOCIO_MODIFICATO, Oggetto.SOCIO, id, cambiati.dettagli());
                }
            });
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraForm(model, form, socio, puoGestireAccesso);
        }
        redirect.addFlashAttribute("messaggio", "Dati salvati.");
        return "redirect:/soci/" + id;
    }

    @PostMapping("/{id}/invito")
    public String invita(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente,
                         RedirectAttributes redirect) {
        Socio socio = daGestire(id, utente);
        if (!socio.invitabile()) {
            redirect.addFlashAttribute("errore", "Si può invitare solo chi ha l'email, non ha ancora una password "
                    + "ed è abilitato.");
            return "redirect:/soci/" + id;
        }
        try {
            accessi.invita(id, utente.getId());
            redirect.addFlashAttribute("messaggio", "Invito inviato a " + socio.email()
                    + ": il link vale " + Accessi.DURATA_INVITO.toDays() + " giorni.");
        } catch (EmailNonInviata e) {
            redirect.addFlashAttribute("errore", e.getMessage());
        }
        return "redirect:/soci/" + id;
    }

    /** Disabilita o riabilita l'accesso all'app. */
    @PostMapping("/{id}/accesso")
    public String abilita(@PathVariable long id, @RequestParam boolean attivo,
                          @AuthenticationPrincipal UtenteAutenticato utente, RedirectAttributes redirect) {
        Socio socio = daGestire(id, utente);
        if (socio.attivo() != attivo) {
            transazione.executeWithoutResult(stato -> {
                soci.impostaAttivo(id, attivo);
                registro.annota(utente.getId(), attivo ? Azione.ACCESSO_ABILITATO : Azione.ACCESSO_DISABILITATO,
                        Oggetto.SOCIO, id);
            });
        }
        if (!attivo) {
            token.chiudiTutti(id);
        }
        redirect.addFlashAttribute("messaggio", attivo ? "Accesso riabilitato." : "Accesso disabilitato.");
        return "redirect:/soci/" + id;
    }

    /** Nomi dei campi cambiati, per il registro: mai i valori. */
    static CampiCambiati campiCambiati(Socio prima, SocioForm dopo) {
        return CampiCambiati.nuovo()
                .campo("nome", prima.nome(), dopo.getNome())
                .campo("cognome", prima.cognome(), dopo.getCognome())
                .campo("email", prima.email() == null ? null : prima.email().toLowerCase(java.util.Locale.ROOT),
                        dopo.getEmail() == null ? null : dopo.getEmail().toLowerCase(java.util.Locale.ROOT))
                .campo("telefono", prima.telefono(), dopo.getTelefono())
                .campo("codice fiscale", prima.codiceFiscale(), dopo.getCodiceFiscale())
                .campo("data di nascita", prima.dataNascita(), dopo.getDataNascita())
                .campo("luogo di nascita", prima.luogoNascita(), dopo.getLuogoNascita())
                .campo("indirizzo", prima.indirizzo(), dopo.getIndirizzo())
                .campo("cap", prima.cap(), dopo.getCap())
                .campo("comune", prima.comune(), dopo.getComune())
                .campo("provincia", prima.provincia(), dopo.getProvincia())
                .campo("data di ammissione", prima.dataAmmissione(), dopo.getDataAmmissione())
                .campo("data di cessazione", prima.dataCessazione(), dopo.getDataCessazione())
                .campo("note", prima.note(), dopo.getNote());
    }

    private void controlla(SocioForm form, Long id, BindingResult errori) {
        if (form.getCodiceFiscale() != null && !errori.hasFieldErrors("codiceFiscale")) {
            if (!CodiceFiscale.valido(form.getCodiceFiscale())) {
                errori.rejectValue("codiceFiscale", "formato", "Codice fiscale non valido");
            } else if (soci.codiceFiscaleUsato(form.getCodiceFiscale(), id)) {
                errori.rejectValue("codiceFiscale", "duplicato", "C'è già un socio con questo codice fiscale");
            }
        }
        if (form.getEmail() != null && !errori.hasFieldErrors("email") && soci.emailUsata(form.getEmail(), id)) {
            errori.rejectValue("email", "duplicato", "C'è già un socio con questa email");
        }
        if (form.getDataAmmissione() != null && form.getDataCessazione() != null
                && form.getDataCessazione().isBefore(form.getDataAmmissione())) {
            errori.rejectValue("dataCessazione", "ordine", "La cessazione non può essere prima dell'ammissione");
        }
    }

    private String mostraForm(Model model, SocioForm form, Socio socio, boolean puoGestireAccesso) {
        model.addAttribute("form", form);
        model.addAttribute("socio", socio);
        model.addAttribute("puoGestireAccesso", puoGestireAccesso);
        return "soci/modifica";
    }

    /** Il socio, se l'utente può gestirne l'accesso (e non è sé stesso); altrimenti 404 o 403. */
    private Socio daGestire(long id, UtenteAutenticato utente) {
        Socio socio = trova(id);
        if (!accesso.puoGestireAccesso(socio, utente) || socio.id() == utente.getId()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return socio;
    }

    private Socio trova(long id) {
        return soci.trova(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
