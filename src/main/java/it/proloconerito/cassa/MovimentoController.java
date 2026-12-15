package it.proloconerito.cassa;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import it.proloconerito.archivio.ArchivioFile;
import it.proloconerito.archivio.ArchivioNonDisponibile;
import it.proloconerito.archivio.FileRicevuto;
import it.proloconerito.cassa.MovimentiRepository.DettaglioMovimento;
import it.proloconerito.registro.Azione;
import it.proloconerito.registro.Oggetto;
import it.proloconerito.registro.RegistroAttivita;
import it.proloconerito.sicurezza.UtenteAutenticato;
import it.proloconerito.web.ErroriDatabase;

/**
 * La pagina di un movimento: dati, giustificativi (aggiunta e annullamento) e motivo per cui una
 * spesa non ha giustificativo. Si vede con la lettura del conto; si modifica con il permesso del
 * conto da cui si registra (quello di uscita, per le entrate quello di arrivo).
 * Le spese ancora da completare sono in /cassa/conti/da-completare (ContiController).
 */
@Controller
@RequestMapping("/cassa")
public class MovimentoController {

    private static final Logger log = LoggerFactory.getLogger(MovimentoController.class);

    private final MovimentiRepository movimenti;
    private final GiustificativiRepository giustificativi;
    private final GiustificativiService servizio;
    private final ContiRepository conti;
    private final AccessoConti accesso;
    private final ArchivioFile archivio;
    private final RegistroAttivita registro;
    private final TransactionTemplate transazione;

    public MovimentoController(MovimentiRepository movimenti, GiustificativiRepository giustificativi,
                               GiustificativiService servizio, ContiRepository conti, AccessoConti accesso,
                               ArchivioFile archivio, RegistroAttivita registro, TransactionTemplate transazione) {
        this.registro = registro;
        this.transazione = transazione;
        this.movimenti = movimenti;
        this.giustificativi = giustificativi;
        this.servizio = servizio;
        this.conti = conti;
        this.accesso = accesso;
        this.archivio = archivio;
    }

    @GetMapping("/movimenti/{id}")
    public String dettaglio(@PathVariable long id, @AuthenticationPrincipal UtenteAutenticato utente, Model model) {
        DettaglioMovimento m = daVedere(id, utente);
        Conto conto = conti.trova(m.contoPrincipaleId()).orElseThrow();
        model.addAttribute("m", m);
        model.addAttribute("conto", conto);
        model.addAttribute("mese", YearMonth.from(m.data()).toString());
        model.addAttribute("giustificativi", giustificativi.diMovimento(id));
        model.addAttribute("puoGestire", accesso.puoGestire(conto, utente));
        model.addAttribute("dimensioneMassima", GiustificativiService.DIMENSIONE_MASSIMA);
        model.addAttribute("pagineMassime", GiustificativiService.PAGINE_MASSIME);
        return "cassa/movimento-dettaglio";
    }

    @PostMapping("/movimenti/{id}/giustificativi")
    public String aggiungi(@PathVariable long id,
                           @RequestParam(name = "file", required = false) List<MultipartFile> file,
                           @AuthenticationPrincipal UtenteAutenticato utente, RedirectAttributes redirect) {
        DettaglioMovimento m = daGestire(id, utente);
        if (!m.ammetteGiustificativi()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        try {
            long numero = servizio.aggiungi(id, file, utente.getId());
            redirect.addFlashAttribute("messaggio",
                    "Giustificativo aggiunto: scrivi il numero " + numero + " sull'originale cartaceo.");
        } catch (FileRicevuto.NonValido | ArchivioNonDisponibile e) {
            redirect.addFlashAttribute("errore", e.getMessage());
        } catch (DataAccessException e) {
            redirect.addFlashAttribute("errore", ErroriDatabase.messaggio(e));
        }
        return "redirect:/cassa/movimenti/" + id;
    }

    @PostMapping("/movimenti/{id}/giustificativi/{giustificativo}/annulla")
    public String annulla(@PathVariable long id, @PathVariable long giustificativo,
                          @AuthenticationPrincipal UtenteAutenticato utente, RedirectAttributes redirect) {
        daGestire(id, utente);
        if (!giustificativi.annulla(id, giustificativo, utente.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        log.info("Giustificativo {} del movimento {} annullato dall'utente {}", giustificativo, id, utente.getId());
        redirect.addFlashAttribute("messaggio", "Giustificativo tolto.");
        return "redirect:/cassa/movimenti/" + id;
    }

    /** Motivo per cui una spesa non ha giustificativo; vuoto lo toglie. */
    @PostMapping("/movimenti/{id}/motivo")
    public String motivo(@PathVariable long id, @RequestParam(required = false) String motivo,
                         @AuthenticationPrincipal UtenteAutenticato utente, RedirectAttributes redirect) {
        DettaglioMovimento m = daGestire(id, utente);
        if (!m.spesa() || m.storno()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String pulito = motivo == null || motivo.isBlank() ? null : motivo.strip();
        if (pulito != null && pulito.length() > 300) {
            redirect.addFlashAttribute("errore", "Il motivo può avere al massimo 300 caratteri.");
            return "redirect:/cassa/movimenti/" + id;
        }
        if (!java.util.Objects.equals(pulito, m.motivoSenzaDocumento())) {
            transazione.executeWithoutResult(stato -> {
                movimenti.impostaMotivoSenzaDocumento(id, pulito);
                registro.annota(utente.getId(), Azione.MOTIVO_SENZA_DOCUMENTO, Oggetto.MOVIMENTO, id,
                        pulito == null ? "tolto" : "impostato");
            });
        }
        redirect.addFlashAttribute("messaggio", pulito == null ? "Motivo tolto." : "Motivo salvato.");
        return "redirect:/cassa/movimenti/" + id;
    }

    /** Una pagina di un giustificativo, da aprire nel browser (o scaricare con ?scarica). */
    @GetMapping("/movimenti/{id}/file/{file}")
    public ResponseEntity<Resource> file(@PathVariable long id, @PathVariable long file,
                                         @RequestParam(required = false) String scarica,
                                         @AuthenticationPrincipal UtenteAutenticato utente) {
        daVedere(id, utente);
        Giustificativo.Pagina pagina = giustificativi.pagina(id, file)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        InputStream contenuto;
        try {
            contenuto = archivio.apri(pagina.chiaveFile());
        } catch (ArchivioNonDisponibile e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage(), e);
        }
        var disposizione = (scarica != null ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(pagina.nomeFile(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(pagina.tipoMime()))
                .contentLength(pagina.dimensione())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposizione.toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(new InputStreamResource(contenuto));
    }

    /** Il movimento, se l'utente può vedere almeno uno dei suoi conti; altrimenti 404 o 403. */
    private DettaglioMovimento daVedere(long id, UtenteAutenticato utente) {
        DettaglioMovimento m = movimenti.dettaglio(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        boolean visibile = Stream.of(m.contoDaId(), m.contoAId())
                .filter(Objects::nonNull)
                .map(c -> conti.trova(c).orElseThrow())
                .anyMatch(c -> accesso.puoVedere(c, utente));
        if (!visibile) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return m;
    }

    /** Il movimento, se l'utente ha il permesso del conto da cui si registra; altrimenti 404 o 403. */
    private DettaglioMovimento daGestire(long id, UtenteAutenticato utente) {
        DettaglioMovimento m = movimenti.dettaglio(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        accesso.daGestire(m.contoPrincipaleId(), utente);
        return m;
    }
}
