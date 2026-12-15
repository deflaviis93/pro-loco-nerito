package it.proloconerito.documenti;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import it.proloconerito.archivio.ArchivioFile;
import it.proloconerito.archivio.ArchivioNonDisponibile;
import it.proloconerito.documenti.DocumentiRepository.Filtro;
import it.proloconerito.archivio.FileRicevuto;
import it.proloconerito.registro.Azione;
import it.proloconerito.registro.CampiCambiati;
import it.proloconerito.registro.Oggetto;
import it.proloconerito.registro.RegistroAttivita;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.web.ErroriDatabase;

/**
 * Documenti dell'associazione: consultazione con DOCUMENTI_LETTURA, caricamento, modifica e
 * archiviazione con DOCUMENTI_CARICA (per URL in SicurezzaConfig); i riservati al direttivo
 * secondo AccessoDocumenti. Un riservato che l'utente non può vedere risponde 404, come se
 * non esistesse.
 */
@Controller
@RequestMapping("/documenti")
public class DocumentiController {

    private final DocumentiRepository documenti;
    private final DocumentiService service;
    private final AccessoDocumenti accesso;
    private final ArchivioFile archivio;
    private final Clock orologio;
    private final RegistroAttivita registro;
    private final TransactionTemplate transazione;

    public DocumentiController(DocumentiRepository documenti, DocumentiService service, AccessoDocumenti accesso,
                               ArchivioFile archivio, Clock orologio, RegistroAttivita registro,
                               TransactionTemplate transazione) {
        this.documenti = documenti;
        this.service = service;
        this.accesso = accesso;
        this.archivio = archivio;
        this.orologio = orologio;
        this.registro = registro;
        this.transazione = transazione;
    }

    @GetMapping
    public String elenco(@RequestParam(required = false) CategoriaDocumento categoria,
                         @RequestParam(required = false) Integer anno,
                         @RequestParam(defaultValue = "false") boolean archiviati,
                         @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        boolean puoCaricare = accesso.puoCaricare(utente);
        boolean riservati = accesso.puoVedereRiservati(utente);
        // Gli archiviati li vede solo chi gestisce i documenti
        boolean conArchiviati = archiviati && puoCaricare;
        List<Documento> elenco = documenti.elenco(new Filtro(categoria, anno, conArchiviati, riservati));

        Map<Integer, List<Documento>> perAnno = new LinkedHashMap<>();
        for (Documento d : elenco) {
            perAnno.computeIfAbsent(d.anno(), a -> new java.util.ArrayList<>()).add(d);
        }
        model.addAttribute("perAnno", perAnno);
        model.addAttribute("totale", elenco.size());
        model.addAttribute("categorie", CategoriaDocumento.values());
        model.addAttribute("anni", documenti.anni(conArchiviati, riservati));
        model.addAttribute("categoria", categoria);
        model.addAttribute("anno", anno);
        model.addAttribute("archiviati", conArchiviati);
        model.addAttribute("puoCaricare", puoCaricare);
        return "documenti/elenco";
    }

    @GetMapping("/{id}")
    public String dettaglio(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        model.addAttribute("d", visibile(id, utente));
        model.addAttribute("puoCaricare", accesso.puoCaricare(utente));
        return "documenti/documento";
    }

    /** Il file: aperto nel browser, oppure scaricato con ?scarica. */
    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable long id, @RequestParam(required = false) String scarica,
                                         @AuthenticationPrincipal UtenteAutenticato utente) {
        Documento d = visibile(id, utente);
        InputStream contenuto;
        try {
            contenuto = archivio.apri(d.chiaveFile());
        } catch (ArchivioNonDisponibile e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage(), e);
        }
        var disposizione = (scarica != null ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(d.nomeFile(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.tipoMime()))
                .contentLength(d.dimensione())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposizione.toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(new InputStreamResource(contenuto));
    }

    @GetMapping("/nuovo")
    public String nuovo(@RequestParam(required = false) CategoriaDocumento categoria, Model model) {
        var form = new DocumentoForm();
        form.setCategoria(categoria);
        form.setDataDocumento(LocalDate.now(orologio));
        return mostraForm(model, form, null);
    }

    @PostMapping
    public String carica(@Validated @ModelAttribute("form") DocumentoForm form, BindingResult errori,
                         @RequestParam(required = false) MultipartFile file,
                         @AuthenticationPrincipal UtenteAutenticato utente, Model model, RedirectAttributes redirect) {
        controllaVisibilita(form, utente, errori);
        if (errori.hasErrors()) {
            return mostraForm(model, form, null);
        }
        long id;
        try {
            id = service.carica(form, file, utente.getId());
        } catch (FileRicevuto.NonValido e) {
            model.addAttribute("erroreFile", e.getMessage());
            return mostraForm(model, form, null);
        } catch (ArchivioNonDisponibile e) {
            model.addAttribute("errore", e.getMessage());
            return mostraForm(model, form, null);
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraForm(model, form, null);
        }
        redirect.addFlashAttribute("messaggio", "Documento caricato.");
        return "redirect:/documenti/" + id;
    }

    @GetMapping("/{id}/modifica")
    public String modifica(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        Documento d = visibile(id, utente);
        return mostraForm(model, DocumentoForm.da(d), d);
    }

    @PostMapping("/{id}")
    public String salva(@PathVariable long id, @Validated @ModelAttribute("form") DocumentoForm form,
                        BindingResult errori, @AuthenticationPrincipal UtenteAutenticato utente, Model model,
                        RedirectAttributes redirect) {
        Documento d = visibile(id, utente);
        controllaVisibilita(form, utente, errori);
        if (errori.hasErrors()) {
            return mostraForm(model, form, d);
        }
        CampiCambiati cambiati = CampiCambiati.nuovo()
                .campo("categoria", d.categoria(), form.getCategoria())
                .campo("titolo", d.titolo(), form.getTitolo())
                .campo("data", d.dataDocumento(), form.getDataDocumento())
                .campo("descrizione", d.descrizione(), form.getDescrizione())
                .campo("visibilità", d.visibilita(), form.getVisibilita());
        try {
            transazione.executeWithoutResult(stato -> {
                documenti.aggiorna(id, form);
                if (!cambiati.vuoto()) {
                    registro.annota(utente.getId(), Azione.DOCUMENTO_MODIFICATO, Oggetto.DOCUMENTO, id,
                            cambiati.dettagli());
                }
            });
        } catch (DataAccessException e) {
            model.addAttribute("errore", ErroriDatabase.messaggio(e));
            return mostraForm(model, form, d);
        }
        redirect.addFlashAttribute("messaggio", "Dati salvati.");
        return "redirect:/documenti/" + id;
    }

    @PostMapping("/{id}/archivio")
    public String archivia(@PathVariable long id, @RequestParam boolean archiviato,
                           @AuthenticationPrincipal UtenteAutenticato utente, RedirectAttributes redirect) {
        Documento d = visibile(id, utente);
        if (d.archiviato() != archiviato) {
            transazione.executeWithoutResult(stato -> {
                documenti.impostaArchiviato(id, archiviato);
                registro.annota(utente.getId(),
                        archiviato ? Azione.DOCUMENTO_ARCHIVIATO : Azione.DOCUMENTO_RIPRISTINATO,
                        Oggetto.DOCUMENTO, id);
            });
        }
        redirect.addFlashAttribute("messaggio", archiviato
                ? "Documento archiviato: non compare più nell'elenco dei soci."
                : "Documento ripristinato.");
        return "redirect:/documenti/" + id;
    }

    private void controllaVisibilita(DocumentoForm form, UtenteAutenticato utente, BindingResult errori) {
        if (form.getVisibilita() != null && !accesso.puoImpostare(form.getVisibilita(), utente)) {
            errori.rejectValue("visibilita", "permesso", "Non puoi rendere un documento riservato al direttivo");
        }
    }

    private String mostraForm(Model model, DocumentoForm form, Documento documento) {
        model.addAttribute("form", form);
        model.addAttribute("documento", documento);
        model.addAttribute("categorie", CategoriaDocumento.values());
        model.addAttribute("visibilita", Visibilita.values());
        model.addAttribute("dimensioneMassima", DocumentiService.DIMENSIONE_MASSIMA);
        return "documenti/modifica";
    }

    /** Il documento, se esiste e l'utente lo può vedere; altrimenti 404. */
    private Documento visibile(long id, UtenteAutenticato utente) {
        return documenti.trova(id)
                .filter(d -> accesso.puoVedere(d, utente))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
