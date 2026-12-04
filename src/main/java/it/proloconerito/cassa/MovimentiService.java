package it.proloconerito.cassa;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entrate, spese e giroconti registrati dalla pagina di un conto.
 * Il database ricontrolla coerenza della categoria, conti attivi e date (V2__cassa.sql).
 */
@Service
public class MovimentiService {

    static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MovimentiRepository movimenti;
    private final CategorieRepository categorie;
    private final ContiRepository conti;
    private final CalendarioCassa calendario;
    private final EventiRepository eventi;

    public MovimentiService(MovimentiRepository movimenti, CategorieRepository categorie,
                            ContiRepository conti, CalendarioCassa calendario, EventiRepository eventi) {
        this.movimenti = movimenti;
        this.categorie = categorie;
        this.conti = conti;
        this.calendario = calendario;
        this.eventi = eventi;
    }

    /** Eventi attivi e loro voci, per entrate e spese. */
    public Destinazioni destinazioni() {
        return Destinazioni.di(eventi.attivi(), eventi.vociAttive());
    }

    /** Form vuoto: nuovo identificativo e data proposta; dal punto incontro il giroconto va in cassa. */
    public MovimentoForm nuovoForm(Conto conto, TipoMovimento tipo) {
        var form = new MovimentoForm();
        form.setClientUuid(UUID.randomUUID());
        form.setData(calendario.proposta(conto));
        if (tipo == TipoMovimento.GIROCONTO && conto.conConteggio()) {
            // Dal punto incontro i soldi vanno di solito in cassa
            conti.perCodice(Conto.CASSA).ifPresent(c -> form.setContoA(c.id()));
        }
        return form;
    }

    /** Conti che possono ricevere un giroconto da questo. */
    public List<Conto> destinazioni(Conto conto) {
        return conti.tutti().stream().filter(c -> c.attivo() && c.id() != conto.id()).toList();
    }

    /** Controlli che dipendono dai dati (quelli sui singoli campi sono nelle annotazioni del form). */
    public List<String> controlla(Conto conto, TipoMovimento tipo, MovimentoForm form) {
        List<String> problemi = new ArrayList<>();
        if (!conto.ammette(tipo)) {
            problemi.add("In questo conto entrate e spese risultano dal conteggio di chiusura.");
            return problemi;
        }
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

    @Transactional
    public void registra(Conto conto, TipoMovimento tipo, MovimentoForm form, long utenteId) {
        List<String> problemi = controlla(conto, tipo, form);
        if (!problemi.isEmpty()) {
            throw new RegistrazioneNonValida(String.join(" ", problemi));
        }
        Long contoDa = tipo == TipoMovimento.ENTRATA ? null : conto.id();
        Long contoA = switch (tipo) {
            case ENTRATA -> conto.id();
            case SPESA -> null;
            case GIROCONTO -> form.getContoA();
        };
        Long categoria = tipo == TipoMovimento.GIROCONTO ? null : form.getCategoriaId();
        Long evento = tipo == TipoMovimento.GIROCONTO ? null : form.eventoId();
        Long voce = tipo == TipoMovimento.GIROCONTO ? null : form.voceId();
        movimenti.inserisci(form.getClientUuid(), form.getData(), form.getImporto(), contoDa, contoA,
                categoria, evento, voce, form.getDescrizione(), null, utenteId);
    }
}
