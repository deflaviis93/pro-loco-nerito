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
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import it.proloconerito.archivio.ArchivioNonDisponibile;
import it.proloconerito.archivio.FileRicevuto;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.web.ErroriDatabase;

/**
 * Entrata, spesa o giroconto dalla pagina dei conti: il conto si sceglie nel form, tra quelli di cui
 * l'utente ha il permesso (per i giroconti, quello del conto da cui escono i soldi).
 */
@Controller
@RequestMapping("/cassa/conti/{tipo:entrata|spesa|giroconto}")
public class MovimentiController {

    private final MovimentiService servizio;
    private final CategorieRepository categorie;
    private final AccessoConti accesso;

    public MovimentiController(MovimentiService servizio, CategorieRepository categorie, AccessoConti accesso) {
        this.servizio = servizio;
        this.categorie = categorie;
        this.accesso = accesso;
    }

    /** conto, a, importo e data: proposte facoltative. */
    @GetMapping
    public String form(@PathVariable String tipo,
                       @RequestParam(required = false) Long conto,
                       @RequestParam(name = "a", required = false) Long contoA,
                       @RequestParam(required = false) BigDecimal importo,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data,
                       @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        TipoMovimento t = tipo(tipo);
        List<Conto> gestibili = gestibili(utente);
        MovimentoForm form = servizio.nuovoForm();
        if (importo != null && importo.signum() > 0) {
            form.setImporto(importo);
        }
        if (data != null) {
            form.setData(data);
        }
        if (conto != null && gestibili.stream().anyMatch(c -> c.id() == conto)) {
            form.setConto(conto);
        } else if (gestibili.size() == 1) {
            form.setConto(gestibili.getFirst().id());
        }
        if (t == TipoMovimento.GIROCONTO) {
            List<MovimentiService.Direzione> direzioni = servizio.direzioni(gestibili);
            if (contoA != null) {
                form.setContoA(contoA);
            } else if (direzioni.size() == 1) {
                form.setDirezione(direzioni.getFirst().valore());
            }
        }
        return mostraForm(model, gestibili, t, form, List.of());
    }

    /** file: le pagine del giustificativo (facoltative; le foto arrivano già compresse dal browser). */
    @PostMapping
    public String salva(@PathVariable String tipo,
                        @Validated @ModelAttribute("form") MovimentoForm form, BindingResult errori,
                        @RequestParam(name = "file", required = false) List<MultipartFile> file,
                        @AuthenticationPrincipal UtenteAutenticato utente, Model model,
                        RedirectAttributes redirect) {
        TipoMovimento t = tipo(tipo);
        List<Conto> gestibili = gestibili(utente);
        // Il browser non rimette i file scelti in una pagina ricaricata: va detto
        model.addAttribute("fileDaRiscegliere", !GiustificativiService.scelti(file).isEmpty());
        if (form.getConto() == null) {
            return mostraForm(model, gestibili, t, form, List.of(t == TipoMovimento.GIROCONTO
                    ? "Scegli da quale conto a quale spostare i soldi." : "Scegli il conto."));
        }
        Conto conto = accesso.daGestire(form.getConto(), utente);
        if (errori.hasErrors()) {
            return mostraForm(model, gestibili, t, form, List.of());
        }
        List<String> problemi = servizio.controlla(conto, t, form);
        if (!problemi.isEmpty()) {
            return mostraForm(model, gestibili, t, form, problemi);
        }
        MovimentiService.Esito esito;
        try {
            esito = servizio.registra(conto, t, form, utente.getId(), file);
        } catch (RegistrazioneNonValida | FileRicevuto.NonValido | ArchivioNonDisponibile e) {
            return mostraForm(model, gestibili, t, form, List.of(e.getMessage()));
        } catch (DataAccessException e) {
            return mostraForm(model, gestibili, t, form, List.of(ErroriDatabase.messaggio(e)));
        }
        redirect.addFlashAttribute("messaggio", esito.numeroProg() == null
                ? t.getConferma()
                : t.getConferma() + " Scrivi il numero " + esito.numeroProg() + " sull'originale cartaceo.");
        return "redirect:/cassa/conti";
    }

    /** I conti da cui l'utente può registrare; nessuno = 403. */
    private List<Conto> gestibili(UtenteAutenticato utente) {
        List<Conto> gestibili = accesso.gestibili(utente);
        if (gestibili.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return gestibili;
    }

    private String mostraForm(Model model, List<Conto> gestibili, TipoMovimento tipo, MovimentoForm form,
                              List<String> problemi) {
        model.addAttribute("tipo", tipo);
        model.addAttribute("form", form);
        model.addAttribute("problemi", problemi);
        model.addAttribute("conti", gestibili);
        model.addAttribute("categorie", categorie.selezionabili(tipo));
        model.addAttribute("direzioni", tipo == TipoMovimento.GIROCONTO ? servizio.direzioni(gestibili) : List.of());
        model.addAttribute("eventi", tipo == TipoMovimento.GIROCONTO ? null : servizio.destinazioni());
        model.addAttribute("dimensioneMassima", GiustificativiService.DIMENSIONE_MASSIMA);
        model.addAttribute("pagineMassime", GiustificativiService.PAGINE_MASSIME);
        return "cassa/movimento";
    }

    private static TipoMovimento tipo(String percorso) {
        return TipoMovimento.perPercorso(percorso)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
