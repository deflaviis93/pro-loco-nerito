package it.proloconerito.cassa;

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

import it.proloconerito.registro.Azione;
import it.proloconerito.registro.CampiCambiati;
import it.proloconerito.registro.Oggetto;
import it.proloconerito.registro.RegistroAttivita;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.web.ErroriDatabase;

/**
 * Eventi: consultazione con CASSA_LETTURA o EVENTI_GESTIONE, creazione e modifica
 * (anche delle voci) con EVENTI_GESTIONE. I permessi per URL sono in SicurezzaConfig.
 */
@Controller
@RequestMapping("/eventi")
public class EventiController {

    static final String GESTIONE = "EVENTI_GESTIONE";

    private final EventiRepository eventi;
    private final EventiService servizio;
    private final RegistroAttivita registro;
    private final TransactionTemplate transazione;

    public EventiController(EventiRepository eventi, EventiService servizio, RegistroAttivita registro,
                            TransactionTemplate transazione) {
        this.eventi = eventi;
        this.servizio = servizio;
        this.registro = registro;
        this.transazione = transazione;
    }

    @GetMapping
    public String elenco(@AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        model.addAttribute("eventi", eventi.conTotali());
        model.addAttribute("puoGestire", puoGestire(utente));
        return "eventi/elenco";
    }

    @GetMapping("/{id}")
    public String evento(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        model.addAttribute("b", servizio.bilancio(trova(id)));
        model.addAttribute("puoGestire", puoGestire(utente));
        return "eventi/evento";
    }

    @GetMapping("/nuovo")
    public String nuovo(Model model) {
        return mostraForm(model, new EventoForm(), null);
    }

    @PostMapping
    public String crea(@Validated @ModelAttribute("form") EventoForm form, BindingResult errori,
                       @AuthenticationPrincipal UtenteAutenticato utente, Model model, RedirectAttributes redirect) {
        controllaDate(form, errori);
        if (errori.hasErrors()) {
            return mostraForm(model, form, null);
        }
        long id;
        try {
            id = transazione.execute(stato -> {
                long nuovo = eventi.inserisci(form);
                registro.annota(utente.getId(), Azione.EVENTO_CREATO, Oggetto.EVENTO, nuovo);
                return nuovo;
            });
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraForm(model, form, null);
        }
        redirect.addFlashAttribute("messaggio", "Evento \"" + form.getNome() + "\" creato. Ora aggiungi le sue voci.");
        return "redirect:/eventi/" + id + "/modifica";
    }

    @GetMapping("/{id}/modifica")
    public String modifica(@PathVariable long id, Model model) {
        Evento evento = trova(id);
        return mostraForm(model, EventoForm.da(evento), evento);
    }

    @PostMapping("/{id}")
    public String salva(@PathVariable long id, @Validated @ModelAttribute("form") EventoForm form,
                        BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente, Model model,
                        RedirectAttributes redirect) {
        Evento evento = trova(id);
        controllaDate(form, errori);
        if (errori.hasErrors()) {
            return mostraForm(model, form, evento);
        }
        try {
            CampiCambiati cambiati = CampiCambiati.nuovo()
                    .campo("nome", evento.nome(), form.getNome())
                    .campo("data di inizio", evento.dataInizio(), form.getDataInizio())
                    .campo("data di fine", evento.dataFine(), form.getDataFine())
                    .campo("note", evento.note(), form.getNote())
                    .campo("archiviato", !evento.attivo(), !form.isAttivo());
            transazione.executeWithoutResult(stato -> {
                eventi.aggiorna(id, form);
                if (!cambiati.vuoto()) {
                    registro.annota(utente.getId(), Azione.EVENTO_MODIFICATO, Oggetto.EVENTO, id, cambiati.dettagli());
                }
            });
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraForm(model, form, evento);
        }
        redirect.addFlashAttribute("messaggio", "Evento salvato.");
        return "redirect:/eventi/" + id;
    }

    @PostMapping("/{id}/voci")
    public String nuovaVoce(@PathVariable long id, @RequestParam String nome,
                            @AuthenticationPrincipal UtenteAutenticato utente, RedirectAttributes redirect) {
        trova(id);
        String pulito = nome == null ? "" : nome.strip();
        if (pulito.isEmpty() || pulito.length() > 60) {
            redirect.addFlashAttribute("erroreVoce", "Scrivi il nome della voce (al massimo 60 caratteri).");
        } else {
            try {
                transazione.executeWithoutResult(stato -> registro.annota(utente.getId(), Azione.VOCE_CREATA,
                        Oggetto.VOCE_EVENTO, eventi.inserisciVoce(id, pulito), "evento " + id));
                redirect.addFlashAttribute("messaggio", "Voce \"" + pulito + "\" aggiunta.");
            } catch (DataAccessException e) {
                redirect.addFlashAttribute("erroreVoce", "Esiste già una voce con questo nome.");
            }
        }
        return "redirect:/eventi/" + id + "/modifica#voci";
    }

    /** Archivia (attiva = false) o riattiva una voce: le voci non si cancellano. */
    @PostMapping("/{id}/voci/{voceId}")
    public String attivaVoce(@PathVariable long id, @PathVariable long voceId, @RequestParam boolean attiva,
                             @AuthenticationPrincipal UtenteAutenticato utente) {
        VoceEvento voce = eventi.voce(voceId).filter(v -> v.eventoId() == id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (voce.attiva() != attiva) {
            transazione.executeWithoutResult(stato -> {
                eventi.attivaVoce(voceId, attiva);
                registro.annota(utente.getId(), attiva ? Azione.VOCE_RIATTIVATA : Azione.VOCE_ARCHIVIATA,
                        Oggetto.VOCE_EVENTO, voceId, "evento " + id);
            });
        }
        return "redirect:/eventi/" + id + "/modifica#voci";
    }

    private static void controllaDate(EventoForm form, BindingResult errori) {
        if (form.getDataInizio() != null && form.getDataFine() != null
                && form.getDataFine().isBefore(form.getDataInizio())) {
            errori.rejectValue("dataFine", "ordine", "La fine non può essere prima dell'inizio");
        }
    }

    private String mostraForm(Model model, EventoForm form, Evento evento) {
        model.addAttribute("form", form);
        model.addAttribute("evento", evento);
        if (evento != null) {
            model.addAttribute("voci", eventi.voci(evento.id()));
        }
        return "eventi/modifica";
    }

    private Evento trova(long id) {
        return eventi.trova(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static boolean puoGestire(UtenteAutenticato utente) {
        return utente.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(GESTIONE));
    }
}
