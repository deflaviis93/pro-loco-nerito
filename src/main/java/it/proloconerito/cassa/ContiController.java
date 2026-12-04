package it.proloconerito.cassa;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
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

import it.proloconerito.web.ErroriDatabase;

/** Gestione dei conti (permesso CASSA_SCRITTURA, vedi SicurezzaConfig). */
@Controller
@RequestMapping("/cassa/conti")
public class ContiController {

    private final ContiRepository conti;
    private final Clock orologio;

    public ContiController(ContiRepository conti, Clock orologio) {
        this.conti = conti;
        this.orologio = orologio;
    }

    @GetMapping
    public String elenco(Model model) {
        model.addAttribute("conti", conti.tutti());
        return "cassa/conti";
    }

    @GetMapping("/nuovo")
    public String nuovo(Model model) {
        var form = new ContoForm();
        form.setDataSaldoIniziale(LocalDate.now(orologio));
        return mostraForm(model, form, null);
    }

    @GetMapping("/{id}")
    public String modifica(@PathVariable long id, Model model) {
        Conto conto = trova(id);
        return mostraForm(model, ContoForm.da(conto), conto);
    }

    @PostMapping
    public String crea(@Validated @ModelAttribute("form") ContoForm form, BindingResult errori,
                       Model model, RedirectAttributes redirect) {
        controllaChiusura(form, null, errori);
        if (errori.hasErrors()) {
            return mostraForm(model, form, null);
        }
        try {
            conti.inserisci(form);
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraForm(model, form, null);
        }
        redirect.addFlashAttribute("messaggio", "Conto \"" + form.getNome() + "\" creato.");
        return "redirect:/cassa/conti";
    }

    @PostMapping("/{id}")
    public String salva(@PathVariable long id, @Validated @ModelAttribute("form") ContoForm form,
                        BindingResult errori, Model model, RedirectAttributes redirect) {
        Conto conto = trova(id);
        controllaChiusura(form, id, errori);
        if (errori.hasErrors()) {
            return mostraForm(model, form, conto);
        }
        try {
            conti.aggiorna(id, form);
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraForm(model, form, conto);
        }
        redirect.addFlashAttribute("messaggio", "Conto \"" + form.getNome() + "\" salvato.");
        return "redirect:/cassa/conti";
    }

    /** Fondo cassa e conto di versamento vanno insieme, e solo per i contanti. */
    private static void controllaChiusura(ContoForm form, Long id, BindingResult errori) {
        boolean conFondo = form.getFondoCassa() != null;
        boolean conVersamento = form.getContoVersamentoId() != null;
        if (conFondo && !conVersamento) {
            errori.rejectValue("contoVersamentoId", "obbligatorio",
                    "Indica dove si versano i soldi alla chiusura");
        }
        if (!conFondo && conVersamento) {
            errori.rejectValue("fondoCassa", "obbligatorio", "Indica il fondo cassa (anche 0)");
        }
        if (conFondo && !"CONTANTI".equals(form.getTipo())) {
            errori.rejectValue("fondoCassa", "soloContanti", "La chiusura serale è solo per i conti in contanti");
        }
        if (conVersamento && form.getContoVersamentoId().equals(id)) {
            errori.rejectValue("contoVersamentoId", "stessoConto", "Scegli un conto diverso da questo");
        }
    }

    private String mostraForm(Model model, ContoForm form, Conto conto) {
        model.addAttribute("form", form);
        model.addAttribute("conto", conto);
        model.addAttribute("altriConti", conti.tutti().stream()
                .filter(c -> c.attivo() && (conto == null || c.id() != conto.id()))
                .toList());
        return "cassa/conto";
    }

    private Conto trova(long id) {
        return conti.trova(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
