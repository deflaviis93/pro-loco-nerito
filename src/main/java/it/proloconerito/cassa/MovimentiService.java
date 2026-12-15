package it.proloconerito.cassa;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import it.proloconerito.cassa.GiustificativiRepository.FileCaricato;

/**
 * Entrate, spese e giroconti registrati dalla pagina dei conti.
 * Il database ricontrolla coerenza della categoria e date (V2__cassa.sql, V6).
 * Entrate e spese possono avere subito un giustificativo (foto o PDF, facoltativo).
 */
@Service
public class MovimentiService {

    private static final Logger log = LoggerFactory.getLogger(MovimentiService.class);

    static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MovimentiRepository movimenti;
    private final CategorieRepository categorie;
    private final ContiRepository conti;
    private final CalendarioCassa calendario;
    private final EventiRepository eventi;
    private final GiustificativiService giustificativi;
    private final GiustificativiRepository giustificativiRepository;
    private final TransactionTemplate transazione;

    /**
     * Esito della registrazione.
     *
     * @param movimentoId null se il form era già stato inviato (stesso client_uuid): niente di nuovo
     * @param numeroProg  numero del giustificativo da scrivere sulla carta, null se senza
     */
    public record Esito(Long movimentoId, Long numeroProg) {
    }

    public MovimentiService(MovimentiRepository movimenti, CategorieRepository categorie,
                            ContiRepository conti, CalendarioCassa calendario, EventiRepository eventi,
                            GiustificativiService giustificativi, GiustificativiRepository giustificativiRepository,
                            TransactionTemplate transazione) {
        this.movimenti = movimenti;
        this.categorie = categorie;
        this.conti = conti;
        this.calendario = calendario;
        this.eventi = eventi;
        this.giustificativi = giustificativi;
        this.giustificativiRepository = giustificativiRepository;
        this.transazione = transazione;
    }

    /** Eventi attivi e loro voci, per entrate e spese. */
    public Destinazioni destinazioni() {
        return Destinazioni.di(eventi.attivi(), eventi.vociAttive());
    }

    /** Form vuoto: nuovo identificativo e data di oggi. */
    public MovimentoForm nuovoForm() {
        var form = new MovimentoForm();
        form.setClientUuid(UUID.randomUUID());
        form.setData(calendario.oggi());
        return form;
    }

    /** Un giroconto possibile: da un conto che si gestisce a un altro conto. valore = "da-a". */
    public record Direzione(Conto da, Conto a) {
        public String valore() {
            return da.id() + "-" + a.id();
        }
    }

    /** I giroconti che si possono registrare partendo dai conti dati. */
    public List<Direzione> direzioni(List<Conto> gestibili) {
        return gestibili.stream()
                .flatMap(da -> destinazioni(da).stream().map(a -> new Direzione(da, a)))
                .toList();
    }

    /** Conti che possono ricevere un giroconto da questo. */
    public List<Conto> destinazioni(Conto conto) {
        return conti.tutti().stream().filter(c -> c.id() != conto.id()).toList();
    }

    /** Controlli che dipendono dai dati (quelli sui singoli campi sono nelle annotazioni del form). */
    public List<String> controlla(Conto conto, TipoMovimento tipo, MovimentoForm form) {
        List<String> problemi = new ArrayList<>();
        if (form.getData() != null) {
            if (form.getData().isAfter(calendario.oggi())) {
                problemi.add("La data non può essere nel futuro.");
            }
            if (form.getData().isBefore(conto.dataSaldoIniziale())) {
                problemi.add("La data è anteriore al saldo iniziale del conto ("
                        + DATA.format(conto.dataSaldoIniziale()) + ").");
            }
        }
        problemaDestinazione(tipo, form).ifPresent(problemi::add);
        if (tipo == TipoMovimento.GIROCONTO) {
            boolean valida = form.getContoA() != null
                    && destinazioni(conto).stream().anyMatch(c -> c.id() == form.getContoA());
            if (!valida) {
                problemi.add("Scegli il conto dove vanno i soldi.");
            }
        } else {
            boolean valida = form.getCategoriaId() != null
                    && categorie.selezionabili(tipo).stream().anyMatch(c -> c.id() == form.getCategoriaId());
            if (!valida) {
                problemi.add("Scegli la categoria.");
            }
        }
        return problemi;
    }

    /** Evento attivo e voce attiva di quell'evento; nei giroconti nessun evento. */
    private Optional<String> problemaDestinazione(TipoMovimento tipo, MovimentoForm form) {
        if (!form.destinazioneLeggibile()) {
            return Optional.of("Scegli a cosa sono destinati i soldi.");
        }
        Long eventoId = form.eventoId();
        if (eventoId == null) {
            return Optional.empty();
        }
        if (tipo == TipoMovimento.GIROCONTO) {
            return Optional.of("Un giroconto non cambia a cosa sono destinati i soldi: niente evento.");
        }
        boolean eventoValido = eventi.trova(eventoId).filter(Evento::attivo).isPresent();
        Long voceId = form.voceId();
        boolean voceValida = voceId == null || eventi.voce(voceId)
                .filter(v -> v.attiva() && v.eventoId() == eventoId).isPresent();
        return eventoValido && voceValida
                ? Optional.empty()
                : Optional.of("L'evento o la voce scelti non sono più disponibili.");
    }

    public Esito registra(Conto conto, TipoMovimento tipo, MovimentoForm form, long utenteId) {
        return registra(conto, tipo, form, utenteId, List.of());
    }

    /**
     * Registra il movimento e, se ci sono file (non per i giroconti), il suo giustificativo.
     * Le pagine si controllano e si salvano nell'archivio prima; movimento e giustificativo
     * entrano nel database insieme. Se qualcosa va storto, i file salvati si tolgono.
     *
     * @throws it.proloconerito.archivio.FileRicevuto.NonValido se un file non va bene (non si registra niente)
     */
    public Esito registra(Conto conto, TipoMovimento tipo, MovimentoForm form, long utenteId,
                          List<MultipartFile> file) {
        List<String> problemi = controlla(conto, tipo, form);
        if (!problemi.isEmpty()) {
            throw new RegistrazioneNonValida(String.join(" ", problemi));
        }
        List<FileCaricato> pagine = tipo == TipoMovimento.GIROCONTO ? List.of() : giustificativi.salvaNellArchivio(file);
        try {
            Esito esito = transazione.execute(stato -> inserisci(conto, tipo, form, utenteId, pagine));
            if (esito.movimentoId() == null) {
                giustificativi.eliminaDallArchivio(pagine);
                log.info("{} già registrata (stesso modulo inviato due volte): niente di nuovo", tipo);
            } else if (esito.numeroProg() == null) {
                log.info("{} registrata: movimento {}, conto {}, utente {}", tipo, esito.movimentoId(),
                        conto.codice(), utenteId);
            } else {
                log.info("{} registrata: movimento {}, conto {}, utente {}, giustificativo n. {}", tipo,
                        esito.movimentoId(), conto.codice(), utenteId, esito.numeroProg());
            }
            return esito;
        } catch (RuntimeException e) {
            giustificativi.eliminaDallArchivio(pagine);
            throw e;
        }
    }

    private Esito inserisci(Conto conto, TipoMovimento tipo, MovimentoForm form, long utenteId,
                            List<FileCaricato> pagine) {
        Long contoDa = tipo == TipoMovimento.ENTRATA ? null : conto.id();
        Long contoA = switch (tipo) {
            case ENTRATA -> conto.id();
            case SPESA -> null;
            case GIROCONTO -> form.getContoA();
        };
        Long categoria = tipo == TipoMovimento.GIROCONTO ? null : form.getCategoriaId();
        Long evento = tipo == TipoMovimento.GIROCONTO ? null : form.eventoId();
        Long voce = tipo == TipoMovimento.GIROCONTO ? null : form.voceId();
        Optional<Long> id = movimenti.inserisci(form.getClientUuid(), form.getData(), form.getImporto(), contoDa,
                contoA, categoria, evento, voce, form.getDescrizione(), utenteId);
        if (id.isEmpty()) {
            return new Esito(null, null);
        }
        Long numero = pagine.isEmpty() ? null : giustificativiRepository.inserisci(id.get(), utenteId, pagine);
        return new Esito(id.get(), numero);
    }
}
