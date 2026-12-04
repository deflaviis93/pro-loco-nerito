package it.proloconerito.cassa;

import java.math.BigDecimal;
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

import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.web.ErroriDatabase;

/**
 * Chiusura serale in tre passi: inserimento → riepilogo → conferma.
 * Form HTML normali (funzionano anche senza JavaScript); permesso CASSA_SERALE.
 */
@Controller
@RequestMapping("/cassa/chiusura")
public class ChiusuraController {

    private final ChiusuraService servizio;
    private final ContiRepository conti;
    private final ChiusureRepository chiusure;
    private final CategorieRepository categorie;

    public ChiusuraController(ChiusuraService servizio, ContiRepository conti,
                              ChiusureRepository chiusure, CategorieRepository categorie) {
        this.servizio = servizio;
        this.conti = conti;
        this.chiusure = chiusure;
        this.categorie = categorie;
    }

    /** Con un solo conto da chiudere (il caso normale) si va dritti al form. */
    @GetMapping
    public String scelta(Model model) {
        List<Conto> daChiudere = conti.conChiusura();
        if (daChiudere.size() == 1) {
            return "redirect:/cassa/chiusura/" + daChiudere.getFirst().id();
        }
        model.addAttribute("conti", daChiudere);
        return "cassa/chiusura-scelta";
    }

    @GetMapping("/{contoId}")
    public String form(@PathVariable long contoId, Model model) {
        Conto conto = contoDaChiudere(contoId);
        return mostraForm(model, conto, servizio.nuoviDati(), List.of());
    }

    /** Torna al form senza controlli: per aggiungere una spesa o per correggere dal riepilogo. */
    @PostMapping("/{contoId}/modifica")
    public String modifica(@PathVariable long contoId, @ModelAttribute("dati") DatiChiusura dati,
                           @RequestParam(required = false) String aggiungiSpesa, Model model) {
        Conto conto = contoDaChiudere(contoId);
        if (aggiungiSpesa != null) {
            servizio.aggiungiRigaSpesa(dati);
        }
        return mostraForm(model, conto, dati, List.of());
    }

    @PostMapping("/{contoId}/riepilogo")
    public String riepilogo(@PathVariable long contoId, @Validated @ModelAttribute("dati") DatiChiusura dati,
                            BindingResult errori, @RequestParam(required = false) String lasciaTutto,
                            Model model) {
        Conto conto = contoDaChiudere(contoId);
        if (lasciaTutto != null) {
            dati.setVersato(BigDecimal.ZERO);
        }
        if (errori.hasErrors()) {
            return mostraForm(model, conto, dati, List.of());
        }
        List<String> problemi = servizio.controlla(conto, dati);
        if (!problemi.isEmpty()) {
            return mostraForm(model, conto, dati, problemi);
        }
        return mostraRiepilogo(model, conto, dati, servizio.problemaVersamento(conto, dati).orElse(null));
    }

    @PostMapping("/{contoId}/conferma")
    public String conferma(@PathVariable long contoId, @Validated @ModelAttribute("dati") DatiChiusura dati,
                           BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente,
                           Model model) {
        Conto conto = contoDaChiudere(contoId);
        if (errori.hasErrors()) {
            return mostraForm(model, conto, dati, List.of());
        }
        try {
            long id = servizio.conferma(contoId, dati, utente.getId());
            return "redirect:/cassa/chiusura/esito/" + id;
        } catch (ChiusuraNonValida e) {
            return mostraRiepilogo(model, conto, dati, e.getMessage());
        } catch (DataAccessException e) {
            // Per esempio il saldo è cambiato nel frattempo: si ricalcola con i dati aggiornati
            return mostraRiepilogo(model, contoDaChiudere(contoId), dati, ErroriDatabase.messaggio(e));
        }
    }

    @GetMapping("/esito/{id}")
    public String esito(@PathVariable long id, Model model) {
        var chiusura = chiusure.trova(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("chiusura", chiusura);
        model.addAttribute("movimenti", chiusure.movimenti(id));
        return "cassa/chiusura-esito";
    }

    private String mostraForm(Model model, Conto conto, DatiChiusura dati, List<String> problemi) {
        if (dati.getSpese().isEmpty()) {
            servizio.aggiungiRigaSpesa(dati);
        }
        model.addAttribute("conto", conto);
        model.addAttribute("dati", dati);
        model.addAttribute("problemi", problemi);
        model.addAttribute("categorie", categorie.usciteSelezionabili());
        model.addAttribute("ultimaChiusura", servizio.ultimaChiusura(conto.id()).orElse(null));
        return "cassa/chiusura";
    }

    private String mostraRiepilogo(Model model, Conto conto, DatiChiusura dati, String errore) {
        RiepilogoChiusura riepilogo = servizio.riepilogo(conto, dati);
        dati.setVersato(riepilogo.versato());
        model.addAttribute("conto", conto);
        model.addAttribute("dati", dati);
        model.addAttribute("r", riepilogo);
        model.addAttribute("errore", errore);
        model.addAttribute("versamentoA", conti.trova(conto.contoVersamentoId()).map(Conto::nome).orElse(""));
        model.addAttribute("nomiCategorie", categorie.usciteSelezionabili().stream()
                .collect(java.util.stream.Collectors.toMap(Categoria::id, Categoria::nome)));
        return "cassa/chiusura-riepilogo";
    }

    private Conto contoDaChiudere(long id) {
        return conti.trova(id)
                .filter(c -> c.attivo() && c.conChiusura())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
