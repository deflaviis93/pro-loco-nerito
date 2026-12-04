package it.proloconerito.cassa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.format.annotation.DateTimeFormat;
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

/**
 * Entrata, spesa o giroconto dalla pagina di un conto: serve il permesso del conto
 * (per i giroconti, quello del conto da cui escono i soldi).
 */
@Controller
@RequestMapping("/cassa/conti/{id}/{tipo:entrata|spesa|giroconto}")
public class MovimentiController {

    private final MovimentiService servizio;
    private final CategorieRepository categorie;
    private final AccessoConti accesso;

    public MovimentiController(MovimentiService servizio, CategorieRepository categorie, AccessoConti accesso) {
        this.servizio = servizio;
        this.categorie = categorie;
        this.accesso = accesso;
    }

    /** importo, data e a: proposte facoltative (per esempio il versamento dopo il conteggio di chiusura). */
    @GetMapping
    public String form(@PathVariable long id, @PathVariable String tipo,
                       @RequestParam(required = false) BigDecimal importo,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data,
                       @RequestParam(name = "a", required = false) Long contoA,
                       @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Conto conto = accesso.daGestire(id, utente);
        TipoMovimento t = tipo(tipo, conto);
        MovimentoForm form = servizio.nuovoForm(conto, t);
        if (importo != null && importo.signum() > 0) {
            form.setImporto(importo);
        }
        if (data != null) {
            form.setData(data);
        }
        if (contoA != null) {
            form.setContoA(contoA);
        }
        return mostraForm(model, conto, t, form, List.of());
    }

    @PostMapping
    public String salva(@PathVariable long id, @PathVariable String tipo,
                        @Validated @ModelAttribute("form") MovimentoForm form, BindingResult errori,
                        @AuthenticationPrincipal UtenteAutenticato utente, Model model,
                        RedirectAttributes redirect) {
        Conto conto = accesso.daGestire(id, utente);
        TipoMovimento t = tipo(tipo, conto);
        if (errori.hasErrors()) {
            return mostraForm(model, conto, t, form, List.of());
        }
        List<String> problemi = servizio.controlla(conto, t, form);
        if (!problemi.isEmpty()) {
            return mostraForm(model, conto, t, form, problemi);
        }
        try {
            servizio.registra(conto, t, form, utente.getId());
        } catch (RegistrazioneNonValida e) {
            return mostraForm(model, conto, t, form, List.of(e.getMessage()));
        } catch (DataAccessException e) {
            return mostraForm(model, conto, t, form, List.of(ErroriDatabase.messaggio(e)));
        }
        redirect.addFlashAttribute("messaggio", t.getConferma());
        return "redirect:/cassa/conti/" + id;
    }

    private String mostraForm(Model model, Conto conto, TipoMovimento tipo, MovimentoForm form,
                              List<String> problemi) {
        model.addAttribute("conto", conto);
        model.addAttribute("tipo", tipo);
        model.addAttribute("form", form);
        model.addAttribute("problemi", problemi);
        model.addAttribute("categorie", categorie.selezionabili(tipo));
        model.addAttribute("destinazioni", tipo == TipoMovimento.GIROCONTO ? servizio.destinazioni(conto) : List.of());
        model.addAttribute("eventi", tipo == TipoMovimento.GIROCONTO ? null : servizio.destinazioni());
        return "cassa/movimento";
    }

    /** Nei conti con conteggio (punto incontro) entrate e spese non esistono: 404. */
    private static TipoMovimento tipo(String percorso, Conto conto) {
        return TipoMovimento.perPercorso(percorso)
                .filter(conto::ammette)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
